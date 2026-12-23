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
import com.meta.wearable.dat.core.Wearables
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Composition root: builds the engine once, for the life of the process. */
open class ClaudeGlassesApp : Application() {

  private val _engine = MutableStateFlow<AssistantEngine?>(null)
  /** Null until [startWearables] has run, which waits for the Bluetooth grant. */
  val engine: StateFlow<AssistantEngine?> = _engine.asStateFlow()

  override fun onCreate() {
    super.onCreate()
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
    // The wake-phrase stream is app-scoped and needs no device session, so it goes up now and
    // stays up: "Hey Meta, start Claude" has to work from a cold app.
    created.listenForWakePhrase()
    _engine.value = created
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
