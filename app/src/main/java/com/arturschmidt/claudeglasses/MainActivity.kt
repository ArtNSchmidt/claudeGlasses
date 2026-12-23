package com.arturschmidt.claudeglasses

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.arturschmidt.claudeglasses.assistant.AssistantEngine
import com.arturschmidt.claudeglasses.ui.AssistantScreen
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.types.PermissionStatus
import com.meta.wearable.dat.core.voiceinvocations.isVoiceInvocationsIntent

/**
 * The phone side of the assistant: a status panel and the setup buttons.
 *
 * Day to day the wearer never opens this. It exists to register with Meta AI, to grant device
 * permissions, and to see what the glasses heard when something goes wrong.
 */
class MainActivity : ComponentActivity() {

  private val engine: AssistantEngine
    get() = (application as ClaudeGlassesApp).engine

  private val devicePermissionLauncher =
      registerForActivityResult(Wearables.RequestPermissionContract()) { result ->
        result.onSuccess { status ->
          if (status == PermissionStatus.Granted) engine.wake()
        }
      }

  private val notificationLauncher =
      registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

  // The notification prompt waits for this one, so the two system dialogs never stack.
  private val bluetoothLauncher =
      registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        requestNotificationPermission()
      }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    WindowCompat.setDecorFitsSystemWindows(window, false)

    requestBluetoothPermission()

    setContent {
      AssistantScreen(
          engine = engine,
          onRegister = { engine.startRegistration(this) },
          onRequestPermission = { permission -> devicePermissionLauncher.launch(permission) },
      )
    }

    handleLaunch(intent)
  }

  /**
   * BLUETOOTH_CONNECT is what lets the DAT SDK reach the glasses, and on Android 14+ it is also the
   * runtime grant the connectedDevice foreground service requires: without it startForeground
   * throws and the first wake would crash the app.
   */
  private fun requestBluetoothPermission() {
    if (isGranted(Manifest.permission.BLUETOOTH_CONNECT)) {
      requestNotificationPermission()
    } else {
      bluetoothLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
    }
  }

  private fun requestNotificationPermission() {
    if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !isGranted(Manifest.permission.POST_NOTIFICATIONS)
    ) {
      notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
  }

  private fun isGranted(permission: String): Boolean =
      ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

  /** A warm launch from "Hey Meta" arrives here, not in onCreate. */
  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleLaunch(intent)
  }

  private fun handleLaunch(intent: Intent?) {
    // Only the SDK can tell a genuine Meta AI voice launch from any other intent; checking
    // extras by hand is explicitly not supported.
    if (intent != null && isVoiceInvocationsIntent(intent)) {
      engine.wake()
    }
  }
}
