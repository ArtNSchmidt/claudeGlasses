package com.arturschmidt.claudeglasses.wearables

import android.util.Log
import com.meta.wearable.dat.core.selectors.AutoDeviceSelector
import com.meta.wearable.dat.core.voiceinvocations.VoiceInvocationsStream
import com.meta.wearable.dat.core.voiceinvocations.startVoiceInvocationsStream
import com.meta.wearable.dat.core.voiceinvocations.types.actions.LaunchApp
import com.meta.wearable.dat.core.Wearables
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Receives "Hey Meta, start Claude".
 *
 * This is a Wearables-level stream, not a session capability: it works with no device session
 * running, which is the point - the phrase is what wakes everything else up.
 *
 * The invocation carries no transcript of its own. It means "the wearer wants you", nothing
 * more; the actual question arrives afterwards through [SpeechController].
 */
class VoiceInvocationController(
    private val scope: CoroutineScope,
    private val onWake: () -> Unit,
) {

  private var stream: VoiceInvocationsStream? = null
  private val jobs = mutableListOf<Job>()

  /** App-scoped and started once. The factory starts the stream itself. */
  fun start() {
    if (stream != null) return
    val started = Wearables.startVoiceInvocationsStream(AutoDeviceSelector())
    stream = started

    jobs +=
        scope.launch {
          started.invocations.collect { invocation ->
            when (invocation) {
              is LaunchApp -> {
                onWake()
                // Exactly once, always. An unanswered invocation leaves Meta AI waiting and
                // shows the wearer a fallback UI.
                invocation.responseHandle.sendSuccess(actionOutput = null)
              }
              else -> Log.d(TAG, "Ignoring unsupported invocation: " + invocation)
            }
          }
        }
    jobs += scope.launch { started.errors.collect { Log.w(TAG, it.description) } }
  }

  /** Terminal. The stream cannot be restarted afterwards. */
  fun close() {
    jobs.forEach { it.cancel() }
    jobs.clear()
    stream?.close()
    stream = null
  }

  private companion object {
    const val TAG = "VoiceInvocations"
  }
}
