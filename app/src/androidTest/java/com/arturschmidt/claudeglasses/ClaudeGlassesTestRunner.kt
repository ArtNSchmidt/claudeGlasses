package com.arturschmidt.claudeglasses

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner

/** Runs the instrumented tests against [TestClaudeGlassesApp] instead of the real Application. */
class ClaudeGlassesTestRunner : AndroidJUnitRunner() {
  override fun newApplication(cl: ClassLoader, className: String, context: Context): Application =
      super.newApplication(cl, TestClaudeGlassesApp::class.java.name, context)
}
