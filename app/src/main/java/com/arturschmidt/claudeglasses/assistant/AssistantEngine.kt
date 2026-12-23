package com.arturschmidt.claudeglasses.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Base64
import android.util.Log
import androidx.core.content.ContextCompat
import com.arturschmidt.claudeglasses.audio.SentenceChunker
import com.arturschmidt.claudeglasses.audio.Speaker
import com.arturschmidt.claudeglasses.claude.Conversation
import com.arturschmidt.claudeglasses.claude.Responder
import com.arturschmidt.claudeglasses.wearables.EyesController
import com.arturschmidt.claudeglasses.wearables.PermissionCheck
import com.arturschmidt.claudeglasses.wearables.SpeechController
import com.arturschmidt.claudeglasses.wearables.VoiceInvocationController
import com.arturschmidt.claudeglasses.wearables.WearablesController
import com.meta.wearable.dat.core.types.Permission
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Where the assistant is in a turn. Drives both the phone UI and what input is accepted. */
enum class AssistantPhase {
  /** Not listening. The wearer has to say the wake phrase again. */
  IDLE,
  /** Bringing the session and the glasses microphone up. */
  CONNECTING,
  /** Microphone live, waiting for a question. */
  LISTENING,
  /** Question sent, reply not started. */
  THINKING,
  /** Reply playing through the glasses speakers. */
  SPEAKING,
}

/** One line of the on-phone transcript. */
data class Exchange(val fromWearer: Boolean, val text: String, val sawPhoto: Boolean = false)

/**
 * The assistant itself: wake phrase in, spoken answer out.
 *
 * Lives for the life of the process rather than the Activity, because the whole point is to work
 * with the phone in a pocket and the screen off.
 */
class AssistantEngine(
    private val appContext: Context,
    responderFactory: () -> Responder,
) {

  private val scope = CoroutineScope(SupervisorJob())

  private val wearables = WearablesController(scope, appContext)
  private val speech = SpeechController(scope, appContext)
  private val eyes = EyesController(scope)
  private val speaker = Speaker(appContext)
  private val conversation = Conversation()
  // Lazy so a missing key surfaces as a spoken error on the first question rather than as a
  // crash at process start, when nobody is looking at the phone.
  private val responder by lazy(responderFactory)

  private val voice = VoiceInvocationController(scope) { wake() }

  private val _phase = MutableStateFlow(AssistantPhase.IDLE)
  val phase: StateFlow<AssistantPhase> = _phase.asStateFlow()

  private val _transcript = MutableStateFlow<List<Exchange>>(emptyList())
  val transcript: StateFlow<List<Exchange>> = _transcript.asStateFlow()

  private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 8)
  val errors: SharedFlow<String> = _errors.asSharedFlow()

  private val _missingPermission = MutableStateFlow<Permission?>(null)
  /** Set when a turn could not run for want of a Meta AI permission. The UI prompts for it. */
  val missingPermission: StateFlow<Permission?> = _missingPermission.asStateFlow()

  val registrationState = wearables.registrationState
  val devices = wearables.devices
  val sessionState = wearables.sessionState
  val partialTranscript = speech.partial
  val glassesUpdateRequired = wearables.glassesUpdateRequired

  private var turnJob: Job? = null
  /** Set when the glasses stop listening mid-reply; the turn then ends in sleep, not LISTENING. */
  @Volatile private var glassesStoppedListening = false
  private var sleepJob: Job? = null

  init {
    scope.launch { speech.utterances.collect { onQuestion(it) } }
    scope.launch { speech.errors.collect { _errors.emit(it) } }
    scope.launch { wearables.errors.collect { _errors.emit(it) } }
    scope.launch { wearables.sessionLost.collect { onSessionLost() } }
    scope.launch { speech.listeningEnded.collect { onListeningEnded() } }
  }

  /** Call once the SDK is initialized. Safe to call again. */
  fun listenForWakePhrase() = voice.start()

  fun startRegistration(activity: android.app.Activity) = wearables.startRegistration(activity)

  fun openGlassesAppUpdate(activity: android.app.Activity) = wearables.openGlassesAppUpdate(activity)

  /** Clears the pending-permission prompt once [permission] is known to be granted. */
  fun onPermissionGranted(permission: Permission) {
    if (_missingPermission.value == permission) _missingPermission.value = null
  }

  /**
   * Wakes the assistant: from the wake phrase, or from the button on the phone.
   *
   * Starting the foreground service here is allowed because every caller runs with the app in the
   * foreground - a voice invocation foregrounds the Activity before the stream delivers it.
   */
  fun wake() {
    sleepJob?.cancel()

    // Barge-in: the wearer talking over a reply means they want the next thing, not this one.
    if (_phase.value == AssistantPhase.SPEAKING || _phase.value == AssistantPhase.THINKING) {
      turnJob?.cancel()
      speaker.stop()
    }
    if (_phase.value == AssistantPhase.CONNECTING || _phase.value == AssistantPhase.LISTENING) {
      return
    }

    if (!hasBluetoothPermission()) {
      // Starting the connectedDevice service without this grant throws on Android 14+.
      _errors.tryEmit("Permita o acesso a dispositivos próximos (Bluetooth) ao abrir o app.")
      return
    }

    AssistantService.start(appContext)
    scope.launch {
      _phase.value = AssistantPhase.CONNECTING
      val session = wearables.awaitStartedSession()
      if (session == null) {
        _phase.value = AssistantPhase.IDLE
        return@launch
      }

      // Only now: the SDK reads grants off the glasses, so with no session up the check fails
      // instead of answering, and that failure used to read as "missing microphone permission".
      if (!ensureGranted(Permission.MICROPHONE, "microfone")) {
        sleep()
        return@launch
      }

      speaker.warmUp()
      if (!speech.attach(session)) {
        _phase.value = AssistantPhase.IDLE
        return@launch
      }

      glassesStoppedListening = false
      speech.setMuted(false)
      _phase.value = AssistantPhase.LISTENING
      armSleepTimer()
    }
  }

  /** Stops listening and lets the session go. The wake phrase brings it all back. */
  fun sleep() {
    sleepJob?.cancel()
    turnJob?.cancel()
    speaker.stop()
    scope.launch {
      speech.detach(wearables.session.value)
      eyes.release()
      wearables.stopSession()
      _phase.value = AssistantPhase.IDLE
      AssistantService.stop(appContext)
    }
  }

  /**
   * The glasses dropped the session mid-conversation. Go idle so the wake phrase starts clean.
   * While CONNECTING, [wake] already handles the failure itself.
   */
  private suspend fun onSessionLost() {
    if (_phase.value == AssistantPhase.IDLE || _phase.value == AssistantPhase.CONNECTING) return
    _errors.emit("A conexão com os óculos caiu. Diga \"Hey Meta, start Claude\" para recomeçar.")
    sleep()
  }

  /**
   * The glasses ended speech recognition on their own. Staying in LISTENING would be a lie: the
   * microphone is off, no question can arrive, and the wake phrase would be ignored because the
   * engine believes it is already awake. So go to sleep - right away, or once the reply in flight
   * has been spoken.
   */
  private fun onListeningEnded() {
    when (_phase.value) {
      AssistantPhase.LISTENING -> sleep()
      AssistantPhase.THINKING,
      AssistantPhase.SPEAKING -> glassesStoppedListening = true
      AssistantPhase.IDLE,
      AssistantPhase.CONNECTING -> Unit
    }
  }

  fun clearConversation() {
    conversation.clear()
    _transcript.value = emptyList()
  }

  /**
   * Runs one turn.
   *
   * Only ever reached from the utterance collector, and the microphone is muted for the whole
   * reply, so a question cannot arrive while Claude is speaking. Interrupting a reply by voice
   * means saying the wake phrase again, which lands in [wake].
   */
  private fun onQuestion(question: String) {
    sleepJob?.cancel()

    if (UtteranceClassifier.isDismissal(question)) {
      append(Exchange(fromWearer = true, text = question))
      sleep()
      return
    }

    turnJob?.cancel()
    turnJob =
        scope.launch {
          try {
            _phase.value = AssistantPhase.THINKING
            // The glasses microphone picks up the glasses speakers. Without this the assistant
            // transcribes its own reply and answers itself.
            speech.setMuted(true)

            val wantedPhoto = UtteranceClassifier.wantsToSee(question)
            val photo = if (wantedPhoto) capturePhoto() else null
            append(Exchange(fromWearer = true, text = question, sawPhoto = photo != null))

            if (photo == null) {
              // Say so, or Claude tells the wearer to ask for a photo they just asked for.
              conversation.addUserText(
                  if (wantedPhoto) "$question\n\n$PHOTO_FAILED_NOTE" else question)
            } else {
              conversation.addUserTextWithImage(
                  question, Base64.encodeToString(photo, Base64.NO_WRAP))
            }

            val chunker = SentenceChunker()
            val spoken =
                try {
                  responder.reply(conversation) { delta ->
                    chunker.push(delta).forEach { chunk ->
                      _phase.value = AssistantPhase.SPEAKING
                      speaker.enqueue(chunk)
                    }
                  }
                } catch (cancellation: CancellationException) {
                  // Barge-in, not a failure. Rethrow so the coroutine actually dies instead of
                  // speaking an apology nobody asked for.
                  throw cancellation
                } catch (error: Throwable) {
                  Log.e(TAG, "Claude call failed", error)
                  _errors.emit(error.message ?: "A chamada ao Claude falhou.")
                  // Take the whole turn back: leaving the failed question in would send it again
                  // with the next one, and if the API rejected its content (an unreadable image)
                  // every later request would fail the same way.
                  conversation.removeLastTurn()
                  speaker.enqueue("Desculpa, não consegui responder agora.")
                  ""
                }

            chunker.flush()?.let { tail ->
              _phase.value = AssistantPhase.SPEAKING
              speaker.enqueue(tail)
            }
            if (spoken.isNotBlank()) append(Exchange(fromWearer = false, text = spoken))

            awaitSilence()
            if (glassesStoppedListening) {
              sleep()
            } else {
              _phase.value = AssistantPhase.LISTENING
              armSleepTimer()
            }
          } finally {
            // Also runs when the turn is cancelled mid-reply; without it the microphone would
            // stay muted and the assistant would go deaf until the next wake.
            speech.setMuted(false)
          }
        }
  }

  /**
   * False only when Meta AI answers that [permission] is not granted; that raises the "Conceder"
   * card. A check that cannot be read is not a refusal, so the turn goes ahead: if the grant really
   * is missing, adding the capability fails with the SDK's own message.
   */
  private suspend fun ensureGranted(permission: Permission, label: String): Boolean =
      when (val check = wearables.checkPermission(permission)) {
        PermissionCheck.Granted -> {
          onPermissionGranted(permission)
          true
        }
        PermissionCheck.NotGranted -> {
          _missingPermission.value = permission
          _errors.emit("Falta a permissão de $label no app Meta AI.")
          false
        }
        is PermissionCheck.Failed -> {
          Log.w(TAG, "Could not read the $label grant, trying anyway: ${check.reason}")
          true
        }
      }

  private fun hasBluetoothPermission(): Boolean =
      ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) ==
          PackageManager.PERMISSION_GRANTED

  private suspend fun capturePhoto(): ByteArray? {
    if (!ensureGranted(Permission.CAMERA, "câmera")) return null
    val session = wearables.session.value ?: return null
    return eyes.capture(session)
  }

  /** Blocks until the queue drains, with a ceiling so a stuck engine cannot wedge the turn. */
  private suspend fun awaitSilence() {
    withTimeoutOrNull(MAX_SPEECH_MS) { speaker.isSpeaking.first { !it } }
  }

  private fun armSleepTimer() {
    sleepJob?.cancel()
    sleepJob =
        scope.launch {
          delay(FOLLOW_UP_WINDOW_MS)
          // Going fully idle rather than listening forever: an always-open microphone would
          // send every overheard conversation to the API, and drain the glasses besides.
          sleep()
        }
  }

  private fun append(exchange: Exchange) {
    _transcript.value = (_transcript.value + exchange).takeLast(MAX_TRANSCRIPT_LINES)
  }

  private companion object {
    const val TAG = "AssistantEngine"

    /** How long the microphone stays open after a reply, for follow-ups. */
    const val FOLLOW_UP_WINDOW_MS = 25_000L
    const val MAX_SPEECH_MS = 90_000L
    const val MAX_TRANSCRIPT_LINES = 40

    const val PHOTO_FAILED_NOTE = "(Os óculos tentaram tirar a foto, mas ela não chegou.)"
  }
}
