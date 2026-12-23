package com.arturschmidt.claudeglasses

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.arturschmidt.claudeglasses.assistant.AssistantEngine
import com.arturschmidt.claudeglasses.claude.ClaudeClient
import com.arturschmidt.claudeglasses.claude.Responder
import com.arturschmidt.claudeglasses.claude.ToolRegistry
import com.arturschmidt.claudeglasses.history.ConversationArchive
import com.meta.wearable.dat.core.Wearables
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Composition root: builds the engine once, for the life of the process. */
open class ClaudeGlassesApp : Application() {

  private val _engine = MutableStateFlow<AssistantEngine?>(null)
  /** Null until [startWearables] has run, which waits for the Bluetooth grant. */
  val engine: StateFlow<AssistantEngine?> = _engine.asStateFlow()

  /** Past conversations, on the phone. Ready before anything else, the UI reads it at once. */
  lateinit var archive: ConversationArchive
    private set

  private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onCreate() {
    super.onCreate()
    archive = ConversationArchive(File(filesDir, "conversations.json"))
    // A conversation the previous process was still in goes to the history; each start is fresh.
    archive.recoverInterrupted()
    // On a fresh install the grant is not there yet; MainActivity asks for it and then calls
    // startWearables(). Every later cold start, including one from "Hey Meta", starts here.
    if (hasBluetoothPermission()) startWearables()
  }

  fun hasBluetoothPermission(): Boolean =
      ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) ==
          PackageManager.PERMISSION_GRANTED

  /**
   * Initializes the DAT SDK and builds the engine, once. Safe to call again.
   *
   * CUIDADO: must not run before BLUETOOTH_CONNECT is granted. Initialization is when the SDK looks
   * for paired glasses; without the grant that lookup throws, is never repeated, and every session
   * then fails with "no eligible device" until the process restarts.
   */
  @Synchronized
  fun startWearables() {
    if (_engine.value != null) return

    Wearables.initialize(this).onFailure { error, _ ->
      Log.e(TAG, "Failed to initialize the Device Access Toolkit: " + error.description)
    }

    val created = AssistantEngine(this, ::createResponder)
    // Written as it grows, so nothing is lost if Android kills the app with the screen off.
    ioScope.launch { created.transcript.collect { archive.saveCurrent(it) } }
    // The wake-phrase stream is app-scoped and needs no device session, so it goes up now and
    // stays up: "Hey Meta, start Claude" has to work from a cold app.
    created.listenForWakePhrase()
    _engine.value = created
  }

  /** Files the current conversation in the history and starts a blank one. */
  fun newConversation() {
    val engine = _engine.value ?: return
    archive.saveCurrent(engine.transcript.value)
    archive.archiveCurrent()
    engine.clearConversation()
  }

  /**
   * Called on the first question, not at startup, so a missing key is reported then. Instrumented
   * tests override this with a fake that needs no network.
   */
  protected open fun createResponder(): Responder {
    check(BuildConfig.ANTHROPIC_API_KEY.isNotBlank()) {
      "anthropic_api_key não está em local.properties"
    }
    return ClaudeClient(BuildConfig.ANTHROPIC_API_KEY, ToolRegistry(enabled = false))
  }

  private companion object {
    const val TAG = "ClaudeGlassesApp"
  }
}
