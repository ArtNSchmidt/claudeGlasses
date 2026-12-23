package com.arturschmidt.claudeglasses

import android.Manifest
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.arturschmidt.claudeglasses.assistant.AssistantEngine
import com.arturschmidt.claudeglasses.assistant.AssistantPhase
import com.arturschmidt.claudeglasses.assistant.Exchange
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.PermissionStatus
import com.meta.wearable.dat.mockdevice.MockDeviceKit
import com.meta.wearable.dat.mockdevice.api.GlassesModel
import com.meta.wearable.dat.mockdevice.api.MockDeviceKitConfig
import com.meta.wearable.dat.mockdevice.api.MockDeviceKitInterface
import com.meta.wearable.dat.mockdevice.api.MockGlasses
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * The whole path a question takes - session, on-glasses speech, endpointing, engine, reply,
 * transcript - against MockDeviceKit's simulated Ray-Ban Meta. Only Claude is faked.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AssistantEndToEndTest {

  // Granted before the Activity starts, so no system dialog covers it.
  @get:Rule
  val rules: RuleChain =
      RuleChain.outerRule(
              GrantPermissionRule.grant(
                  Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.POST_NOTIFICATIONS))
          .around(ActivityScenarioRule(MainActivity::class.java))

  private val app: ClaudeGlassesApp = ApplicationProvider.getApplicationContext()
  // MainActivity starts it once the Bluetooth grant (applied by the rule above) is in place.
  private val engine: AssistantEngine
    get() = checkNotNull(app.engine.value) { "engine not started: Bluetooth grant missing?" }
  private val glasses: MockGlasses
    get() = pairedGlasses!!

  /** What the app reported to the phone UI during the test; printed when a wait times out. */
  private val appErrors: MutableList<String> = Collections.synchronizedList(mutableListOf())
  private var errorCollector: Job? = null

  @Before
  fun putTheGlassesOn() {
    errorCollector =
        CoroutineScope(Dispatchers.Default).launch { engine.errors.collect { appErrors += it } }
    pairGlassesOnce()
    glasses.powerOn()
    glasses.unfold()
    glasses.don()
  }

  @After
  fun takeTheGlassesOff() {
    // sleep() finishes asynchronously; the next test must start from a really idle engine.
    engine.sleep()
    runBlocking { awaitPhase(AssistantPhase.IDLE) }
    engine.clearConversation()
    errorCollector?.cancel()
  }

  @Test
  fun aSpokenQuestionIsAnsweredInTheTranscript(): Unit = runBlocking {
    wakeAndAwaitListening()

    ask("Qual é a capital da França?")

    awaitTranscript { it == Exchange(fromWearer = false, text = CannedResponder.ANSWER) }
    awaitPhase(AssistantPhase.LISTENING)
  }

  @Test
  fun aThankYouPutsTheAssistantToSleep(): Unit = runBlocking {
    wakeAndAwaitListening()

    ask("Valeu, Claude")

    awaitPhase(AssistantPhase.IDLE)
    assertTrue(engine.transcript.value.none { !it.fromWearer })
  }

  @Test
  fun afterTheGlassesDropTheSessionTheNextWakeListensAgain(): Unit = runBlocking {
    wakeAndAwaitListening()

    glasses.powerOff()
    awaitPhase(AssistantPhase.IDLE)

    glasses.powerOn()
    glasses.unfold()
    glasses.don()
    wakeAndAwaitListening()
    ask("Qual é a capital da França?")

    awaitTranscript { it == Exchange(fromWearer = false, text = CannedResponder.ANSWER) }
  }

  private suspend fun wakeAndAwaitListening() {
    engine.wake()
    awaitPhase(AssistantPhase.LISTENING)
    // LISTENING means start() was called; the simulated recognizer may still be spinning up.
    within("the simulated glasses to start listening") {
      while (!glasses.services.speech.isListening) delay(POLL_MS)
    }
  }

  private fun ask(question: String) {
    glasses.services.speech.simulateTranscription(question, true, 0.9f)
  }

  private suspend fun awaitPhase(phase: AssistantPhase) {
    within("phase $phase") { engine.phase.first { it == phase } }
  }

  private suspend fun awaitTranscript(match: (Exchange) -> Boolean) {
    within("the expected transcript line") {
      engine.transcript.first { lines -> lines.any(match) }
    }
  }

  /** Runs [block] with a timeout and, if it expires, fails with the state that explains why. */
  private suspend fun within(waitingFor: String, block: suspend () -> Unit) {
    withTimeoutOrNull(TIMEOUT_MS) { block() } ?: fail(
        "Timed out waiting for $waitingFor. " +
            "phase=${engine.phase.value}, " +
            "glassesListening=${glasses.services.speech.isListening}, " +
            "transcript=${engine.transcript.value}, " +
            "appErrors=${appErrors.toList()}")
  }

  private companion object {
    const val TIMEOUT_MS = 30_000L
    const val POLL_MS = 100L

    private var pairedGlasses: MockGlasses? = null

    /**
     * The kit is enabled and the glasses paired once per process, never disabled in between:
     * after disable() and enable() in the same process the SDK's permission check fails, and
     * every later wake() reports a missing microphone permission.
     */
    fun pairGlassesOnce() {
      if (pairedGlasses != null) return
      val kit: MockDeviceKitInterface =
          MockDeviceKit.getInstance(ApplicationProvider.getApplicationContext())
      kit.enable(MockDeviceKitConfig(initiallyRegistered = true, initialPermissionsGranted = true))
      kit.permissions.set(Permission.MICROPHONE, PermissionStatus.Granted)
      kit.permissions.set(Permission.CAMERA, PermissionStatus.Granted)
      pairedGlasses = kit.pairGlasses(GlassesModel.RAYBAN_META).getOrThrow()
    }
  }
}
