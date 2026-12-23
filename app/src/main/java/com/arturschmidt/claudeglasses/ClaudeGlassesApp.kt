package com.arturschmidt.claudeglasses

import android.app.Application
import android.util.Log
import com.arturschmidt.claudeglasses.assistant.AssistantEngine
import com.arturschmidt.claudeglasses.claude.ClaudeClient
import com.arturschmidt.claudeglasses.claude.Responder
import com.arturschmidt.claudeglasses.claude.ToolRegistry
import com.meta.wearable.dat.core.Wearables

/** Composition root: builds the engine once, for the life of the process. */
open class ClaudeGlassesApp : Application() {

  lateinit var engine: AssistantEngine
    private set

  override fun onCreate() {
    super.onCreate()

    Wearables.initialize(this).onFailure { error, _ ->
      Log.e(TAG, "Failed to initialize the Device Access Toolkit: " + error.description)
    }

    engine = AssistantEngine(this, ::createResponder)
    // The wake-phrase stream is app-scoped and needs no device session, so it goes up now and
    // stays up: "Hey Meta, start Claude" has to work from a cold app.
    engine.listenForWakePhrase()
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
