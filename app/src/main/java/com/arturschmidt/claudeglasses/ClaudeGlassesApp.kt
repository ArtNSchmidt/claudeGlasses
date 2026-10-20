package com.arturschmidt.claudeglasses

import android.app.Application
import android.util.Log
import com.arturschmidt.claudeglasses.assistant.AssistantEngine
import com.meta.wearable.dat.core.Wearables

class ClaudeGlassesApp : Application() {

  lateinit var engine: AssistantEngine
    private set

  override fun onCreate() {
    super.onCreate()

    Wearables.initialize(this).onFailure { error, _ ->
      Log.e(TAG, "Failed to initialize the Device Access Toolkit: " + error.description)
    }

    engine = AssistantEngine(this)
    // The wake-phrase stream is app-scoped and needs no device session, so it goes up now and
    // stays up: "Hey Meta, start Claude" has to work from a cold app.
    engine.listenForWakePhrase()
  }

  private companion object {
    const val TAG = "ClaudeGlassesApp"
  }
}
