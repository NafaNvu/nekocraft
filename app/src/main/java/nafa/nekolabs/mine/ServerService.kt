package nafa.nekolabs.mine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager

class ServerService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Server.stop()
            return START_NOT_STICKY
        }
        if (Server.state != Server.State.STOPPED) return START_NOT_STICKY
        val install = intent?.action == ACTION_INSTALL
        startForeground(1, notification(if (install) "Memasang server..." else "Server berjalan", !install))
        acquireLocks()
        Server.stopRequested = false
        Server.restartRequested = false
        Server.update(if (install) Server.State.INSTALLING else Server.State.RUNNING)
        val software = Software.selected(this)
        val version = intent?.getStringExtra(EXTRA_VERSION).orEmpty()
        Thread { work(install, software, version) }.start()
        return START_NOT_STICKY
    }

    private fun work(install: Boolean, software: Software, version: String) {
        try {
            val installer = Installer(this)
            installer.prepareRuntime()
            if (install) {
                software.install(this, version)
                Server.log("Selesai. Tekan Start.")
            } else {
                run(installer, software)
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

    private fun run(installer: Installer, software: Software) {
        var crashes = 0
        while (true) {
            Server.startedAt = System.currentTimeMillis()
            if (LowRam.enabled(this)) {
                // Mengurangi beban CPU dan data chunk; pengaturan lain milik pemain tidak disentuh.
                val light = mutableMapOf("view-distance" to "5")
                if (software == Software.BEDROCK) light += mapOf("tick-distance" to "4", "max-threads" to "1")
                if (software.javaEdition) light += "simulation-distance" to "3"
                Props.write(java.io.File(software.dir(this), "server.properties"), light)
            }
            val process = installer.command(software).start()
            Server.process = process
            process.inputStream.bufferedReader().forEachLine { Server.log(it) }
            val code = process.waitFor()
            Server.log("Server berhenti (kode $code).")
            val auto = getSharedPreferences("neko", MODE_PRIVATE).getBoolean("autoRestart", false)
            // Crash beruntun dibatasi 3 kali; jalan lebih dari 5 menit menghitung ulang.
            if (System.currentTimeMillis() - Server.startedAt > 300_000) crashes = 0
            val retry = !Server.stopRequested && code != 0 && auto && ++crashes <= 3
            if (!retry && !Server.restartRequested) return
            Server.log("Menyalakan ulang...")
            Server.stopRequested = false
            Server.restartRequested = false
            Server.update(Server.State.RUNNING)
            Thread.sleep(3000)
            if (Server.stopRequested) return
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

    private fun notification(text: String, stoppable: Boolean): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("server", "Server", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = Notification.Builder(this, "server")
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Neko Craft")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
        if (stoppable) {
            val stop = PendingIntent.getService(
                this, 1, Intent(this, ServerService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(Notification.Action.Builder(null as Icon?, "Stop", stop).build())
        }
        return builder.build()
    }

    companion object {
        const val ACTION_INSTALL = "install"
        const val ACTION_START = "start"
        const val ACTION_STOP = "stop"
        const val EXTRA_VERSION = "version"
    }
}
