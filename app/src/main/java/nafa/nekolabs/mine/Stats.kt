package nafa.nekolabs.mine

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.system.Os
import android.system.OsConstants
import java.io.File

/** Informasi perangkat dan pemakaian proses server (hanya proses milik aplikasi ini). */
class Stats(private val context: Context) {
    private var lastTicks = 0L
    private var lastAt = 0L
    private val cores = File("/sys/devices/system/cpu").list()
        ?.count { it.matches(Regex("cpu\\d+")) } ?: Runtime.getRuntime().availableProcessors()

    private fun read(path: String) = runCatching { File(path).readText().trim() }.getOrNull()
    private fun gb(bytes: Long) = "%.1f GB".format(bytes / 1e9)

    fun device(): List<Pair<String, String>> {
        val soc = if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE
        val max = (0 until cores).mapNotNull {
            read("/sys/devices/system/cpu/cpu$it/cpufreq/cpuinfo_max_freq")?.toLongOrNull()
        }.maxOrNull()
        return listOf(
            "Perangkat" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "Chipset" to soc,
            "CPU" to "$cores inti" + (max?.let { ", maks %.2f GHz".format(it / 1e6) } ?: ""),
            "Arsitektur" to Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
        )
    }

    fun memory(): ActivityManager.MemoryInfo = ActivityManager.MemoryInfo().also {
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(it)
    }

    fun live(): List<Pair<String, String>> {
        val memory = memory()
        val disk = StatFs(context.filesDir.path)
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val heat = (battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
        val plugged = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val frequency = (0 until cores).mapNotNull {
            read("/sys/devices/system/cpu/cpu$it/cpufreq/scaling_cur_freq")?.toLongOrNull()
        }
        val list = mutableListOf(
            "RAM terpakai" to "${gb(memory.totalMem - memory.availMem)} dari ${gb(memory.totalMem)}",
            "Penyimpanan kosong" to "${gb(disk.availableBytes)} dari ${gb(disk.totalBytes)}",
            "Baterai" to "$level% ${if (plugged) "(mengisi)" else ""}",
            "Suhu baterai" to "%.1f °C".format(heat),
        )
        if (frequency.isNotEmpty()) list += "Frekuensi CPU" to "%.2f GHz rata-rata".format(frequency.average() / 1e6)
        if (Build.VERSION.SDK_INT >= 29) {
            val status = context.getSystemService(PowerManager::class.java).currentThermalStatus
            list += "Status panas" to listOf("normal", "hangat", "sedang", "berat", "kritis", "darurat", "mati")
                .getOrElse(status) { "?" }
        }
        return list
    }

    /** RAM dan CPU proses anak (proot + box64). */
    fun server(): List<Pair<String, String>> {
        var rss = 0L
        var ticks = 0L
        var count = 0
        File("/proc").listFiles()?.forEach { dir ->
            if (dir.name.toIntOrNull() == null) return@forEach
            val command = read("${dir.path}/cmdline") ?: return@forEach
            if (dir.name.toInt() == android.os.Process.myPid() || command.startsWith(context.packageName)) return@forEach
            count++
            rss += read("${dir.path}/status")?.lineSequence()?.firstOrNull { it.startsWith("VmRSS:") }
                ?.filter { it.isDigit() }?.toLongOrNull() ?: 0L
            // utime dan stime, dihitung setelah nama proses dalam kurung.
            val fields = read("${dir.path}/stat")?.substringAfterLast(')')?.trim()?.split(' ')
            ticks += (fields?.getOrNull(11)?.toLongOrNull() ?: 0) + (fields?.getOrNull(12)?.toLongOrNull() ?: 0)
        }
        val now = System.nanoTime()
        val hz = Os.sysconf(OsConstants._SC_CLK_TCK)
        val cpu = if (lastAt > 0 && ticks >= lastTicks) {
            (ticks - lastTicks) * 1e11 / hz / (now - lastAt) / cores
        } else 0.0
        lastTicks = ticks
        lastAt = now
        val uptime = (System.currentTimeMillis() - Server.startedAt) / 1000
        if (count == 0) return listOf("Server" to "tidak berjalan")
        return listOf(
            "Lama berjalan" to "%d:%02d:%02d".format(uptime / 3600, uptime / 60 % 60, uptime % 60),
            "RAM server" to "${rss / 1024} MB",
            "CPU server" to "%.0f%% dari semua inti".format(cpu),
            "Proses" to count.toString(),
        )
    }
}
