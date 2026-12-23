package com.arturschmidt.claudeglasses.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import android.app.Service
import com.arturschmidt.claudeglasses.MainActivity
import com.arturschmidt.claudeglasses.R

/**
 * Keeps the process alive while a conversation is in flight.
 *
 * Holds no state of its own - [AssistantEngine] owns all of it. This exists purely so Android
 * does not freeze or kill the app the moment the screen goes off, which is the normal case:
 * the wearer is talking to their glasses with the phone in a pocket.
 */
class AssistantService : Service() {

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    ServiceCompat.startForeground(
        this,
        NOTIFICATION_ID,
        buildNotification(),
        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
    )
    // Not sticky: if Android kills the process, a restarted service would show "Claude está
    // ouvindo" with nothing listening. The wake phrase starts it again when it is needed.
    return START_NOT_STICKY
  }

  private fun buildNotification(): Notification {
    val manager = getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(
        NotificationChannel(
                CHANNEL_ID,
                getString(R.string.assistant_channel_name),
                NotificationManager.IMPORTANCE_LOW)
            .apply { setShowBadge(false) })

    val open =
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    return NotificationCompat.Builder(this, CHANNEL_ID)
        .setContentTitle("Claude está ouvindo")
        .setContentText("Fale pelos óculos. Toque para abrir.")
        .setSmallIcon(android.R.drawable.ic_btn_speak_now)
        .setOngoing(true)
        .setContentIntent(open)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .build()
  }

  companion object {
    private const val CHANNEL_ID = "assistant"
    private const val NOTIFICATION_ID = 1

    fun start(context: Context) {
      context.startForegroundService(Intent(context, AssistantService::class.java))
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, AssistantService::class.java))
    }
  }
}
