package com.arturschmidt.claudeglasses.wearables

import android.content.Context
import android.util.Log
import com.meta.wearable.dat.core.session.DeviceSession
import com.meta.wearable.dat.core.types.DatError
import com.meta.wearable.dat.speech.Speech
import com.meta.wearable.dat.speech.addSpeech
import com.meta.wearable.dat.speech.removeSpeech
import com.meta.wearable.dat.speech.types.SpeechState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * On-glasses speech recognition, reduced to one signal the assistant can act on: a finished
 * question.
 *
 * The SDK marks an utterance final as soon as the wearer pauses, but a spoken question often
 * arrives as several of those ("Me lembra" ... "de comprar cafe" ...). So finals are accumulated
 * and dispatched only after [SILENCE_MS] of real quiet, which is what separates "still talking"
 * from "done".
 */
class SpeechController(
    private val scope: CoroutineScope,
    private val appContext: Context,
) {

  private val _state = MutableStateFlow(SpeechState.STOPPED)
  val state: StateFlow<SpeechState> = _state.asStateFlow()

  private val _partial = MutableStateFlow("")
  /** Live, still-changing text. Drives the phone UI and the barge-in check. */
  val partial: StateFlow<String> = _partial.asStateFlow()

  private val _utterances = MutableSharedFlow<String>(extraBufferCapacity = 4)
  /** Complete questions, one per emission. */
  val utterances: SharedFlow<String> = _utterances.asSharedFlow()

  private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val errors: SharedFlow<String> = _errors.asSharedFlow()

  private val _listeningEnded = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
  /**
   * Fires when the glasses stop recognizing on their own. They cap a speech session (about 60 s
   * on Ray-Ban Meta, seen as "Speech session completed" in the SDK log); after that the microphone
   * is off and no transcription will come, however long the app keeps waiting.
   */
  val listeningEnded: SharedFlow<Unit> = _listeningEnded.asSharedFlow()

  private var speech: Speech? = null
  private val jobs = mutableListOf<Job>()

  private val finals = StringBuilder()
  private var endpointJob: Job? = null

  @Volatile private var muted = false

  /** True once the glasses are listening. Safe to call repeatedly. */
  suspend fun attach(session: DeviceSession): Boolean {
    if (speech != null) return true

    val attached =
        session
            .addSpeech()
            .fold(
                onSuccess = { it },
                onFailure = { error, _ ->
                  report(error, "Não consegui ativar o reconhecimento de voz")
                  null
                }) ?: return false

    // Collectors go up before start() so the first utterance is not lost.
    jobs +=
        scope.launch {
          attached.transcriptions.filterNotNull().collect { result ->
            onResult(result.text, result.isFinal)
          }
        }
    // detach() cancels this collector before stopping, so a STOPPED that reaches it after STARTED
    // came from the glasses, not from us.
    jobs +=
        scope.launch {
          var started = false
          attached.state.collect { state ->
            _state.value = state
            if (state == SpeechState.STARTED) started = true
            if (state == SpeechState.STOPPED && started) {
              started = false
              _listeningEnded.tryEmit(Unit)
            }
          }
        }
    jobs += scope.launch { attached.errors.collect { error -> error?.let { report(it) } } }

    speech = attached
    attached.start().onFailure { error, _ ->
      report(error, "O reconhecimento de voz não iniciou")
    }
    return true
  }

  /**
   * Stops feeding transcripts to the assistant without tearing the capability down.
   *
   * Used while Claude is speaking: the glasses microphone hears the glasses speakers, and without
   * this the assistant would transcribe and then answer its own reply.
   */
  fun setMuted(value: Boolean) {
    muted = value
    if (value) {
      endpointJob?.cancel()
      finals.setLength(0)
      _partial.value = ""
    }
  }

  /**
   * Releases the capability. [session] is null when the device already ended the session: the
   * capability died with it, but the local state still has to go, or the next [attach] would see a
   * leftover [speech] and skip attaching to the new session.
   */
  fun detach(session: DeviceSession?) {
    endpointJob?.cancel()
    endpointJob = null
    jobs.forEach { it.cancel() }
    jobs.clear()
    speech?.stop()
    speech = null
    if (session != null) {
      runCatching { session.removeSpeech() }.onFailure { Log.w(TAG, "removeSpeech failed", it) }
    }
    finals.setLength(0)
    _partial.value = ""
    _state.value = SpeechState.STOPPED
  }

  private fun onResult(text: String, isFinal: Boolean) {
    if (muted || text.isBlank()) return
    if (isFinal) {
      finals.append(text.trim()).append(" ")
      _partial.value = ""
    } else {
      _partial.value = text
    }
    restartEndpointTimer()
  }

  /** Any new speech pushes the dispatch deadline out; silence lets it fire. */
  private fun restartEndpointTimer() {
    endpointJob?.cancel()
    endpointJob =
        scope.launch {
          delay(SILENCE_MS)
          // Fall back to the last partial: on a timeout the glasses sometimes never mark an
          // utterance final, and dropping it would look like the assistant ignored you.
          val question = finals.toString().trim().ifEmpty { _partial.value.trim() }
          finals.setLength(0)
          _partial.value = ""
          if (question.isNotEmpty()) _utterances.emit(question)
        }
  }

  /** Logs the SDK's English description and shows the wearer the localized one. */
  private fun report(error: DatError, prefix: String? = null) {
    Log.w(TAG, listOfNotNull(prefix, error.description).joinToString(": "))
    val shown = error.getLocalizedDescription(appContext)
    _errors.tryEmit(if (prefix == null) shown else "$prefix: $shown")
  }

  private companion object {
    const val TAG = "SpeechController"
    const val SILENCE_MS = 1_100L
  }
}
