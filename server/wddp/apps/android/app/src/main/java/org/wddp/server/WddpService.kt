package org.wddp.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat

class WddpService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    companion object {
        const val ACTION_START = "org.wddp.server.action.START"
        const val ACTION_STOP = "org.wddp.server.action.STOP"
        const val ACTION_STATE_CHANGED = "org.wddp.server.action.STATE_CHANGED"
        const val EXTRA_PORT = "org.wddp.server.extra.PORT"
        const val DEFAULT_PORT = 8765

        const val CHANNEL_ID = "wddp_discovery_channel"
        const val NOTIFICATION_ID = 9001

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var activePort: Int = DEFAULT_PORT
            private set

        init {
            try {
                System.loadLibrary("wddp_android")
            } catch (e: UnsatisfiedLinkError) {
                System.err.println("WDDP: Failed to load libwddp_android.so: ${e.message}")
            }
        }

        @JvmStatic
        private external fun startServer(dataDir: String, port: Int): Boolean

        @JvmStatic
        private external fun stopServer(): Boolean
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START

        when (action) {
            ACTION_STOP -> {
                stopForegroundServer()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val port = intent?.getIntExtra(EXTRA_PORT, DEFAULT_PORT) ?: DEFAULT_PORT
                activePort = port
                startForegroundServer(port)
                return START_STICKY
            }
            else -> return START_NOT_STICKY
        }
    }

    private fun startForegroundServer(port: Int) {
        val notification = buildForegroundNotification(port)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (!isRunning) {
            try {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                if (wakeLock == null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wddp:discovery_service_wakelock").apply {
                        setReferenceCounted(false)
                        acquire(12 * 60 * 60 * 1000L) // 12 hr safety limit
                    }
                }
            } catch (e: Exception) {
                System.err.println("WDDP: Could not acquire WakeLock: ${e.message}")
            }

            val dataDir = filesDir.absolutePath
            val success = startServer(dataDir, port)
            isRunning = success
            broadcastState()
        }
    }

    private fun stopForegroundServer() {
        try {
            wakeLock?.let {
                if (it.isHeld) it.release()
            }
            wakeLock = null
        } catch (_: Exception) {}

        if (isRunning) {
            stopServer()
            isRunning = false
            broadcastState()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun broadcastState() {
        val intent = Intent(ACTION_STATE_CHANGED).apply {
            putExtra("is_running", isRunning)
            putExtra("port", activePort)
            setPackage(packageName)
        }
        sendBroadcast(intent)
    }

    override fun onDestroy() {
        stopForegroundServer()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "WDDP Discovery Server",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Shows live running state and controls for the WDDP discovery daemon"
                setShowBadge(true)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildForegroundNotification(port: Int): Notification {
        val launchIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // Action: Stop Server
        val stopIntent = Intent(this, WddpService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // Action: Open Web Dashboard in browser
        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("http://127.0.0.1:$port/")).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val browserPendingIntent = PendingIntent.getActivity(
            this,
            2,
            browserIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("WDDP Discovery Server Active")
            .setContentText("Local address: http://127.0.0.1:$port")
            .setSubText("Running")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .addAction(
                android.R.drawable.ic_menu_view,
                "Web Dashboard",
                browserPendingIntent
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop Server",
                stopPendingIntent
            )
            .build()
    }
}
