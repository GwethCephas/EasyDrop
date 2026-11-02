package com.cephcoding.easydrop.transfer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.transfer.engine.TransferEngine
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

private const val NOTIFICATION_CHANNEL_ID = "transfer_activity"
private const val NOTIFICATION_ID = 1001

private val ACTIVE_STATES = setOf(
    TransferState.CONNECTING,
    TransferState.AWAITING_ACCEPTANCE,
    TransferState.TRANSFERRING,
    TransferState.VERIFYING,
    TransferState.RETRYING
)

/**
 * Thin lifecycle shell — all transfer logic lives in [TransferEngine], which has no Android
 * imports and outlives this service's own lifetime (it's a Koin singleton). This class only
 * promotes an already-running engine to the foreground with a notification and stops itself once
 * nothing needs that anymore; it never drives the engine directly.
 */
class TransferForegroundService : Service() {

    private val engine: TransferEngine by inject()
    private var job: Job? = null
    private val serviceScope = CoroutineScope(SupervisorJob())

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification(emptyList()))
        if (job == null) {
            job = serviceScope.launch {
                engine.transfers.collectLatest { transfers ->
                    val active = transfers.filter { it.state in ACTIVE_STATES }
                    if (active.isEmpty()) {
                        stopSelf()
                    } else {
                        notificationManager().notify(NOTIFICATION_ID, buildNotification(active))
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        job?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.transfer_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        notificationManager().createNotificationChannel(channel)
    }

    private fun buildNotification(active: List<Transfer>): android.app.Notification {
        val title = if (active.isEmpty()) {
            getString(R.string.transfer_notification_title_idle)
        } else {
            resources.getQuantityString(R.plurals.transfer_notification_title_active, active.size, active.size)
        }
        val text = active.firstOrNull()?.let { transfer ->
            getString(R.string.transfer_notification_text, transfer.metadata.fileName)
        }
        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(active.isNotEmpty())
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun notificationManager(): NotificationManager =
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
}
