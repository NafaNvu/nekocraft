package nafa.nekolabs.mine

import android.content.Context
import java.io.File

class Installer(private val context: Context) {
    val root = File(context.filesDir, "rootfs")
    val proot = File(context.filesDir, "proot")
    private val marker = File(context.filesDir, "runtime.version")

    /** Ekstrak Box64 + Ubuntu + proot dari APK (diulang setiap aplikasi diperbarui). */
    fun prepareRuntime() {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
        if (marker.exists() && marker.readText() == version) return
        Server.log("Menyiapkan runtime...")
        unpack("rootfs.bin", root)
        unpack("proot.bin", proot)
        File(root, "etc/resolv.conf").apply { delete(); writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n") }
        File(root, "etc/hosts").writeText("127.0.0.1 localhost\n::1 localhost\n")
        marker.writeText(version)
    }

    private fun unpack(asset: String, target: File) {
        val archive = File(context.cacheDir, asset)
        context.assets.open(asset).use { input -> archive.outputStream().use { input.copyTo(it) } }
        try {
            Archive.untar(archive, target)
        } finally {
            archive.delete()
        }
    }

    fun resetRuntime() {
        marker.delete()
    }

    fun command(software: Software): ProcessBuilder {
        val server = software.dir(context)
        val runtimes = Runtimes(context).dir.apply { mkdirs() }
        val tmp = File(context.cacheDir, "proot-tmp").apply { mkdirs() }
        val shm = File(context.cacheDir, "shm").apply { mkdirs() }
        val args = mutableListOf(
            File(proot, "proot").path, "--kill-on-exit", "--link2symlink", "-0",
            "-r", root.path, "-b", "/dev", "-b", "/proc", "-b", "/sys",
            "-b", "${shm.path}:/dev/shm", "-b", "${server.path}:/server", "-b", "${runtimes.path}:/runtimes", "-w", "/server",
        )
        // Android membatasi /proc/stat; beri isi tiruan jika tidak bisa dibaca.
        if (runCatching { File("/proc/stat").readText() }.isFailure) {
            val stat = File(context.filesDir, "stat")
            val cpus = (0 until Runtime.getRuntime().availableProcessors())
                .joinToString("") { "cpu$it 1 0 1 1 0 0 0 0 0 0\n" }
            stat.writeText("cpu 8 0 8 8 0 0 0 0 0 0\n${cpus}btime 0\n")
            args += listOf("-b", "${stat.path}:/proc/stat")
        }
        args += listOf(
            "/usr/bin/env", "-i", "HOME=/root", "PATH=/usr/local/bin:/usr/bin:/bin", "LANG=C.UTF-8", "BOX64_LOG=0", "BOX64_NOBANNER=1",
            // Tanpa tiga flag ini BDS crash di Box64 (diuji di .github/workflows/smoke.yml).
            "BOX64_DYNAREC_STRONGMEM=1", "BOX64_DYNAREC_BIGBLOCK=0", "BOX64_DYNAREC_SAFEFLAGS=2",
            // Library milik PHP didahulukan dari cadangan di rootfs.
            "BOX64_LD_LIBRARY_PATH=/server:/runtimes/php/bin/php7/lib:/usr/lib/box64-x86_64-linux-gnu",
        )
        // PocketMine: pakai OpenSSL x86_64 asli. BDS tidak perlu.
        if (software == Software.POCKETMINE) args += "BOX64_EMULATED_LIBS=libssl.so.3:libcrypto.so.3"
        args += software.command(context)
        return ProcessBuilder(args).directory(server).redirectErrorStream(true).apply {
            environment().remove("LD_PRELOAD")
            environment()["LD_LIBRARY_PATH"] = proot.path
            environment()["PROOT_LOADER"] = File(proot, "loader").path
            environment()["PROOT_TMP_DIR"] = tmp.path
        }
    }

}
