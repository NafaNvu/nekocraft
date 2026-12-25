package nafa.nekolabs.mine

import android.content.Context
import org.json.JSONArray
import java.io.File

/** Java dan PHP, diunduh hanya kalau jenis servernya butuh. Dilihat dari rootfs sebagai /runtimes. */
class Runtimes(private val context: Context) {
    val dir = File(context.filesDir, "runtimes")
    var lastJava = 21
        private set

    private fun inside(file: File) = "/runtimes/" + file.relativeTo(dir).path

    private fun find(root: File, path: String) =
        root.walkTopDown().firstOrNull { it.isFile && it.path.endsWith(path) }

    fun javaBinary(major: Int) = find(File(dir, "java-$major"), "/bin/java")?.let { inside(it) }

    fun java(major: Int) {
        lastJava = major
        if (javaBinary(major) != null) return
        Server.log("Mengunduh Java $major (Eclipse Temurin)...")
        unpack(
            "https://api.adoptium.net/v3/binary/latest/$major/ga/linux/aarch64/jre/hotspot/normal/eclipse",
            File(dir, "java-$major"),
        )
        check(javaBinary(major) != null) { "Java $major gagal dipasang" }
    }

    private val phpDir = File(dir, "php")

    private fun phpFile() = find(phpDir, "/bin/php7/bin/php") ?: find(phpDir, "/bin/php")

    fun phpBinary() = phpFile()?.let { inside(it) }

    fun phpNeedsBox64() = File(phpDir, ".x86_64").exists()

    fun php() {
        if (phpBinary() != null) return
        Server.log("Mencari PHP untuk PocketMine...")
        val releases = JSONArray(Net.text("https://api.github.com/repos/axolotl-pm/PHP-Binaries/releases?per_page=30"))
        val assets = (0 until releases.length()).flatMap { r ->
            val release = releases.getJSONObject(r)
            val list = release.getJSONArray("assets")
            (0 until list.length()).map { i ->
                val asset = list.getJSONObject(i)
                Triple(release.getString("tag_name"), asset.getString("name"), asset.getString("browser_download_url"))
            }
        }.filter { (_, name, _) -> "linux" in name.lowercase() && name.endsWith(".tar.gz") && "debug" !in name.lowercase() }
        val arm = assets.filter { (_, name, _) -> "arm64" in name.lowercase() || "aarch64" in name.lowercase() }
        val x86 = assets.filter { (_, name, _) -> "x86_64" in name.lowercase() || "x64" in name.lowercase() }
        val choices = arm.ifEmpty { x86 }
        val pick = choices.firstOrNull { "8.3" in it.first + it.second } ?: choices.firstOrNull()
            ?: error("PHP untuk Linux tidak ditemukan di rilis axolotl-pm")
        Server.log("Mengunduh ${pick.second}")
        unpack(pick.third, phpDir)
        if (arm.isEmpty()) File(phpDir, ".x86_64").writeText("jalan lewat Box64")
        val php = phpFile() ?: error("Binary php tidak ada di arsip")
        // php.ini bawaan butuh lokasi ekstensi sesuai tempat pasang.
        val extensions = phpDir.walkTopDown().firstOrNull { it.name.endsWith(".so") && "/extensions/" in it.path }
        if (extensions != null) {
            File(php.parentFile, "php.ini").appendText("\nextension_dir=${inside(extensions.parentFile!!)}\n")
        }
    }

    private fun unpack(url: String, target: File) {
        val archive = File(context.cacheDir, "runtime.tar.gz")
        try {
            Net.download(url, archive)
            Archive.untar(archive, target)
        } finally {
            archive.delete()
        }
    }
}
