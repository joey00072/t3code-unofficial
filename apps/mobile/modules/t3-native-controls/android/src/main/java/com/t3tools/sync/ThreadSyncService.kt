package com.t3tools.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred

/** Keeps the existing app process and its subscriptions alive during an app switch. */
class ThreadSyncService : Service() {
  companion object {
    const val WINDOW_MS = 30 * 60 * 1000L
    private const val CHANNEL = "thread-sync"
    private var title: String? = null
    private var pending: ((Deferred<Unit>) -> Unit)? = null
    private var requested = false

    fun configure(context: Context, notificationTitle: String?) {
      title = notificationTitle
      if (title == null) stop(context)
    }

    // Request the service at pause while the activity is still visible. A later JS callback
    // can arrive after Android has already forbidden foreground service starts.
    fun start(context: Context, onStarted: (Deferred<Unit>) -> Unit = {}) {
      if (title == null || requested) return
      pending = onStarted
      requested = try {
        context.startService(Intent(context, ThreadSyncService::class.java)) != null
      } catch (error: SecurityException) {
        Log.w("ThreadSync", "Background sync is not permitted", error)
        false
      } catch (error: IllegalStateException) {
        Log.w("ThreadSync", "Android declined background sync", error)
        false
      }
      if (!requested) pending = null
    }

    fun stop(context: Context) {
      if (!requested) return
      requested = false
      pending = null
      context.stopService(Intent(context, ThreadSyncService::class.java))
    }
  }

  private val handler = Handler(Looper.getMainLooper())
  private val end = CompletableDeferred<Unit>()

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val label = title
    val start = pending
    pending = null
    if (label == null || !requested) {
      stopSelf(startId)
    } else if (start != null) {
      promote(label, start)
    }
    return START_NOT_STICKY
  }

  private fun promote(label: String, start: (Deferred<Unit>) -> Unit) {
    try {
      val builder = if (Build.VERSION.SDK_INT >= 26) {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
          NotificationChannel(CHANNEL, label, NotificationManager.IMPORTANCE_LOW)
        )
        Notification.Builder(this, CHANNEL)
      } else {
        @Suppress("DEPRECATION")
        Notification.Builder(this)
      }
      builder.setContentTitle(label)
        .setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
      packageManager.getLaunchIntentForPackage(packageName)?.let {
        builder.setContentIntent(
          PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        )
      }
      startForeground(7312, builder.build())
      start(end)
      handler.postDelayed({ stopSelf() }, WINDOW_MS)
    } catch (error: IllegalStateException) {
      Log.w("ThreadSync", "Could not keep the connection active", error)
      stopSelf()
    } catch (error: SecurityException) {
      Log.w("ThreadSync", "Foreground service unavailable", error)
      stopSelf()
    }
  }

  override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

  override fun onDestroy() {
    if (pending == null) requested = false
    handler.removeCallbacksAndMessages(null)
    end.complete(Unit)
    super.onDestroy()
  }
}
