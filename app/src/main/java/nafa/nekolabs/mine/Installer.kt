package nafa.nekolabs.mine

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

class Installer(private val context: Context) {
    val root = File(context.filesDir, "rootfs")
    val proot = File(context.filesDir, "proot")
    val server = File(context.filesDir, "bedrock")
    private val marker = File(context.filesDir, "runtime.version")

    val installed get() = File(server, "bedrock_server").exists()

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
        target.deleteRecursivelyNoFollow()
        target.mkdirs()
        val p = ProcessBuilder("/system/bin/tar", "-xzf", archive.path, "-C", target.path, "-o")
            .redirectErrorStream(true).start()
        val output = p.inputStream.bufferedReader().readText()
        val code = p.waitFor()
        archive.delete()
        check(code == 0) { "Ekstrak $asset gagal: ${output.takeLast(400)}" }
    }

    // rootfs berisi symlink absolut, jadi jangan diikuti saat menghapus.
    private fun File.deleteRecursivelyNoFollow() {
        if (!java.nio.file.Files.isSymbolicLink(toPath())) listFiles()?.forEach { it.deleteRecursivelyNoFollow() }
        delete()
    }

    fun resetRuntime() {
        marker.delete()
    }

    fun downloadServer() {
        Server.log("Mencari versi terbaru di Mojang...")
        val json = open(API).use { it.bufferedReader().readText() }
        val links = JSONObject(json).getJSONObject("result").getJSONArray("links")
        val url = (0 until links.length()).map { links.getJSONObject(it) }
            .first { it.getString("downloadType") == "serverBedrockLinux" }
            .getString("downloadUrl")
        Server.log("Mengunduh ${url.substringAfterLast('/')}")
        val zip = File(context.cacheDir, "bds.zip")
        try {
            val connection = connect(url)
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                zip.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var shown = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        if (done - shown >= 10_000_000) {
                            shown = done
                            Server.log("  ${done / 1_000_000} / ${total / 1_000_000} MB")
                        }
                    }
                }
            }
            Server.log("Mengekstrak server...")
            zip.inputStream().use { extract(it) }
        } finally {
            zip.delete()
        }
    }

    private fun extract(input: InputStream) {
        val fresh = !File(server, "server.properties").exists()
        server.mkdirs()
        val base = server.canonicalPath + File.separator
        val keep = setOf("server.properties", "allowlist.json", "permissions.json")
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val out = File(server, entry.name)
                check(out.canonicalPath.startsWith(base)) { "Path zip tidak aman: ${entry.name}" }
                if (entry.isDirectory) out.mkdirs()
                // Update server tidak menimpa pengaturan pemain.
                else if (entry.name != "bedrock_server_how_to.html" && (entry.name !in keep || !out.exists())) {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zip.copyTo(it) }
                }
            }
        }
        check(File(server, "bedrock_server").setExecutable(true)) { "bedrock_server tidak ada di zip" }
        val props = File(server, "server.properties")
        if (fresh) Props.write(props, Props.lowMemory)
        Props.write(props, mapOf("transport" to "nethernet"))
    }

    private fun connect(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000
        c.readTimeout = 60_000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) NekoCraft")
        check(c.responseCode == 200) { "HTTP ${c.responseCode} dari ${c.url.host}" }
        return c
    }

    private fun open(url: String) = connect(url).inputStream

    fun command(): ProcessBuilder {
        val tmp = File(context.cacheDir, "proot-tmp").apply { mkdirs() }
        val shm = File(context.cacheDir, "shm").apply { mkdirs() }
        val args = mutableListOf(
            File(proot, "proot").path, "--kill-on-exit", "--link2symlink", "-0",
            "-r", root.path, "-b", "/dev", "-b", "/proc", "-b", "/sys",
            "-b", "${shm.path}:/dev/shm", "-b", "${server.path}:/server", "-w", "/server",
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
            "BOX64_LD_LIBRARY_PATH=/server:/usr/lib/box64-x86_64-linux-gnu",
            "/usr/local/bin/box64", "/server/bedrock_server",
        )
        return ProcessBuilder(args).directory(server).redirectErrorStream(true).apply {
            environment().remove("LD_PRELOAD")
            environment()["LD_LIBRARY_PATH"] = proot.path
            environment()["PROOT_LOADER"] = File(proot, "loader").path
            environment()["PROOT_TMP_DIR"] = tmp.path
        }
    }

    private companion object {
        const val API = "https://net-secondary.web.minecraft-services.net/api/v1.0/download/links"
    }
}
