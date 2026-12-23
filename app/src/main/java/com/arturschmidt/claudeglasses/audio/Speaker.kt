package com.arturschmidt.claudeglasses.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Speaks Claude's replies out loud.
 *
 * Output lands on the glasses through the ordinary Bluetooth A2DP media route: as long as the
 * glasses are the active media device, USAGE_MEDIA audio plays in the temples. Deliberately does
 * not touch [AudioManager.setMode] — switching to MODE_IN_COMMUNICATION forces the HFP profile,
 * and HFP and A2DP are mutually exclusive, so it would drop output to 16 kHz mono voice.
 */
class Speaker(private val context: Context) {

  private val _state = MutableStateFlow(false)
  /** True while an utterance is actually being rendered. */
  val isSpeaking: StateFlow<Boolean> = _state.asStateFlow()

  private val utteranceCounter = AtomicLong(0)
  /**
   * Utterances queued and not yet finished. TextToSpeech.isSpeaking() can still read true inside
   * the last onDone callback, which left this stuck at "speaking" and held the turn open until the
   * 90 s ceiling; counting our own utterances does not have that race.
   */
  private val pending = AtomicInteger(0)
  private var tts: TextToSpeech? = null

  /** Idempotent. Resolves once the engine is usable, or false if it never initializes. */
  suspend fun warmUp(): Boolean {
    tts?.let {
      return true
    }
    // The init callback can fire synchronously from inside the constructor, before the
    // assignment below completes — so resume with the status only and read `created`
    // afterwards, once suspendCancellableCoroutine's block has finished running.
    var created: TextToSpeech? = null
    val initialized =
        suspendCancellableCoroutine<Boolean> { continuation ->
          created =
              TextToSpeech(context) { status ->
                if (continuation.isActive) continuation.resume(status == TextToSpeech.SUCCESS)
              }
        }
    val engine = created
    if (!initialized || engine == null) {
      created?.shutdown()
      Log.e(TAG, "TextToSpeech failed to initialize")
      return false
    }

    engine.setAudioAttributes(
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build())

    val preferred = Locale.forLanguageTag(VOICE_LOCALE)
    when (engine.setLanguage(preferred)) {
      TextToSpeech.LANG_MISSING_DATA,
      TextToSpeech.LANG_NOT_SUPPORTED ->
          Log.w(TAG, "No $VOICE_LOCALE voice installed; falling back to the device default")
      else -> Unit
    }

    engine.setOnUtteranceProgressListener(
        object : UtteranceProgressListener() {
          override fun onStart(utteranceId: String?) {
            _state.value = true
          }

          override fun onDone(utteranceId: String?) = finished()

          @Deprecated("Required by the base class", ReplaceWith(""))
          override fun onError(utteranceId: String?) = finished()

          override fun onError(utteranceId: String?, errorCode: Int) {
            Log.w(TAG, "TTS error $errorCode on $utteranceId")
            finished()
          }

          override fun onStop(utteranceId: String?, interrupted: Boolean) = finished()
        })

    tts = engine
    return true
  }

  /** Queues a chunk behind whatever is already speaking. */
  fun enqueue(text: String) {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return
    val engine = tts
    if (engine == null) {
      Log.w(TAG, "enqueue before warmUp; dropping \"$trimmed\"")
      return
    }
    pending.incrementAndGet()
    _state.value = true
    val queued =
        engine.speak(
            trimmed, TextToSpeech.QUEUE_ADD, null, "claude-${utteranceCounter.incrementAndGet()}")
    if (queued != TextToSpeech.SUCCESS) finished()
  }

  /** Cuts off the current reply — used for barge-in when the wearer starts talking again. */
  fun stop() {
    tts?.stop()
    pending.set(0)
    _state.value = false
  }

  private fun finished() {
    _state.value = pending.updateAndGet { (it - 1).coerceAtLeast(0) } > 0
  }

  /**
   * Whether media output is currently going to a Bluetooth A2DP sink. Not proof that the sink is
   * the glasses specifically, but a false here means the reply is coming out of the phone.
   */
  fun isRoutedToBluetooth(): Boolean {
    val audioManager = context.getSystemService(AudioManager::class.java) ?: return false
    return audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { device ->
      device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
    }
  }

  fun release() {
    tts?.stop()
    tts?.shutdown()
    tts = null
    pending.set(0)
    _state.value = false
  }

  private companion object {
    const val TAG = "Speaker"
    const val VOICE_LOCALE = "pt-BR"
  }
}
