package nafa.nekolabs.mine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager

class ServerService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Server.state != Server.State.STOPPED) return START_NOT_STICKY
        val install = intent?.action == ACTION_INSTALL
        startForeground(1, notification(if (install) "Memasang server..." else "Server berjalan"))
        acquireLocks()
        Server.update(if (install) Server.State.INSTALLING else Server.State.RUNNING)
        Thread { work(install) }.start()
        return START_NOT_STICKY
    }

    private fun work(install: Boolean) {
        try {
            val installer = Installer(this)
            installer.prepareRuntime()
            if (install) {
                installer.downloadServer()
                Server.log("Selesai. Tekan Start.")
            } else {
                val process = installer.command().start()
                Server.process = process
                process.inputStream.bufferedReader().forEachLine { Server.log(it) }
                Server.log("Server berhenti (kode ${process.waitFor()}).")
            }
        } catch (e: Exception) {
            Server.log("ERROR: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            Server.process = null
            Server.update(Server.State.STOPPED)
            stopForeground(true)
            stopSelf()
        }
    }

    private fun acquireLocks() {
        wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nekocraft:server").apply { acquire() }
        wifi = applicationContext.getSystemService(WifiManager::class.java)
            .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "nekocraft:server").apply { acquire() }
    }

    override fun onDestroy() {
        Server.process?.destroy()
        wake?.takeIf { it.isHeld }?.release()
        wifi?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    private fun notification(text: String): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("server", "Server", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, "server")
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("Neko Craft")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_INSTALL = "install"
        const val ACTION_START = "start"
    }
}
