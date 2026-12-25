package nafa.nekolabs.mine

import android.app.ActivityManager
import android.content.Context

/** Mode untuk HP ber-RAM kecil; bisa diubah di tab Sistem. */
object LowRam {
    fun totalMb(context: Context): Long {
        val info = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
        return info.totalMem / 1_000_000
    }

    fun enabled(context: Context) = context.getSharedPreferences("neko", Context.MODE_PRIVATE)
        .getBoolean("lowRam", totalMb(context) < 2500)

    /** RAM bebas (MB) yang disarankan sebelum Start. Angka Bedrock diukur di CI (puncak ~1,7 GB). */
    fun needMb(software: Software) = when {
        software == Software.BEDROCK -> 1700
        software == Software.POCKETMINE -> 300
        else -> 800
    }
}
