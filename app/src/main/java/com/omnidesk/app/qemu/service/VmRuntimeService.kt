package com.omnidesk.app.qemu.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.omnidesk.app.OmniDeskApp
import com.omnidesk.app.MainActivity
import com.omnidesk.app.R

/**
 * Keeps active VM sessions alive with a persistent notification and Stop action.
 * Always calls ServiceCompat.startForeground() synchronously in onStartCommand()
 * whenever started via startForegroundService() so Android never throws
 * ForegroundServiceDidNotStartInTimeException.
 */
class VmRuntimeService : Service() {

    private var isInForeground = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val vmName = intent?.getStringExtra(EXTRA_VM_NAME) ?: "Virtual Machine"
        val specs = intent?.getStringExtra(EXTRA_VM_SPECS) ?: "Session active"

        if (action == ACTION_STOP) {
            if (!isInForeground) {
                promoteToForeground(vmName, "Stopping…")
            }
            runCatching { (application as? OmniDeskApp)?.processManager?.stopVm(fromService = true) }
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            isInForeground = false
            stopSelf()
            return START_NOT_STICKY
        }

        // Always promote immediately to satisfy Android's startForegroundService() contract
        promoteToForeground(vmName, specs)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (isInForeground) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            isInForeground = false
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun promoteToForeground(vmName: String, specs: String) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        val notification = buildNotification(vmName, specs)
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            isInForeground = true
        } catch (t: Throwable) {
            // Fallback to no-type call only if the device rejects the type flag
            runCatching {
                startForeground(NOTIFICATION_ID, notification)
                isInForeground = true
            }
        }
    }

    private fun buildNotification(vmName: String, specs: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, VmRuntimeService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.omnidesk.app.R.drawable.ic_stat_desk)
            .setContentTitle("OmniDesk: $vmName")
            .setContentText(specs)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop VM", stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = getString(R.string.notification_channel_desc)
                }
                val nm = getSystemService(NotificationManager::class.java)
                nm?.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "omnidesk_vm_runtime"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.omnidesk.app.qemu.action.START"
        const val ACTION_STOP = "com.omnidesk.app.qemu.action.STOP"
        const val EXTRA_VM_NAME = "vm_name"
        const val EXTRA_VM_SPECS = "vm_specs"
    }
}
