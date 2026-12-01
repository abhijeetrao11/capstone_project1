package com.disastermesh.app.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.disastermesh.app.DisasterMeshApplication
import com.disastermesh.app.MainActivity
import com.disastermesh.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground Service keeping DisasterMesh BLE scanning, advertising, and multi-hop
 * store-and-forward relay active while the app is backgrounded.
 *
 * Platform limitation note: Android OS restricts background execution under Doze mode and
 * stops all services if the user explicitly force-stops the application.
 */
class MeshRelayForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var relayLoopJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopRelayAndSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification("BLE Mesh Relay Active — Scanning & Forwarding")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val app = application as DisasterMeshApplication
        val startedRadio = app.bleMeshManager.startMeshRadio()
        app.connectivityMonitor.setRelayServiceActive(startedRadio)

        if (relayLoopJob?.isActive != true) {
            relayLoopJob = serviceScope.launch {
                while (isActive) {
                    app.bleMeshManager.startMeshRadio()
                    app.sosRepository.runBleRelayCycle()
                    app.sosRepository.syncPendingAlerts()
                    delay(RELAY_CYCLE_INTERVAL_MS)
                }
            }
        }

        return START_STICKY
    }

    private fun stopRelayAndSelf() {
        val app = application as DisasterMeshApplication
        relayLoopJob?.cancel()
        app.bleMeshManager.stopMeshRadio()
        app.connectivityMonitor.setRelayServiceActive(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        val app = application as DisasterMeshApplication
        app.bleMeshManager.stopMeshRadio()
        app.connectivityMonitor.setRelayServiceActive(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(text: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, DisasterMeshApplication.RELAY_CHANNEL_ID)
            .setContentTitle("DisasterMesh Relay Active")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    companion object {
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.disastermesh.app.action.START_RELAY"
        const val ACTION_STOP = "com.disastermesh.app.action.STOP_RELAY"
        private const val RELAY_CYCLE_INTERVAL_MS = 12_000L

        fun start(context: Context) {
            val intent = Intent(context, MeshRelayForegroundService::class.java).apply {
                action = ACTION_START
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, MeshRelayForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
