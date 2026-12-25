package nafa.nekolabs.mine

import android.app.ActivityManager
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Jenis server yang bisa dipasang. */
enum class Software(val id: String, val title: String, val javaEdition: Boolean = false) {
    BEDROCK("bedrock", "Bedrock Vanilla (resmi Mojang)"),
    POCKETMINE("pocketmine", "PocketMine-MP (plugin PHP)"),
    NUKKIT("powernukkitx", "PowerNukkitX (plugin Java)"),
    PAPER("paper", "Paper - Java Edition", true),
    VANILLA("java", "Vanilla - Java Edition", true);

    val defaultPort get() = if (javaEdition) 25565 else 19132

    // Bedrock tetap di folder lama supaya world versi 0.2 tidak hilang.
    fun dir(context: Context) =
        File(context.filesDir, if (this == BEDROCK) "bedrock" else "servers/$id")

    fun version(context: Context): String? =
        File(dir(context), VERSION_FILE).takeIf { it.exists() }?.readText()
            ?: if (this == BEDROCK && File(dir(context), "bedrock_server").exists()) "?" else null

    fun installed(context: Context) = version(context) != null

    /** Folder tempat world disimpan. */
    fun worldsDir(context: Context) = if (javaEdition) dir(context) else File(dir(context), "worlds")

    /** Daftar versi, terbaru dulu. */
    fun versions(): List<String> = when (this) {
        BEDROCK -> JSONObject(Net.text(BDS_VERSIONS)).getJSONObject("linux").let { linux ->
            val all = linux.getJSONArray("versions")
            (all.length() - 1 downTo 0).map { all.getString(it) }
        }
        POCKETMINE, NUKKIT -> releases().map { it.getString("tag_name") }
        PAPER -> JSONObject(Net.text(PAPER_API)).getJSONObject("versions").let { groups ->
            groups.keys().asSequence().flatMap { key ->
                val list = groups.getJSONArray(key)
                (0 until list.length()).asSequence().map { list.getString(it) }
            }.toList().sortedWith(Comparator { a, b -> compareVersions(b, a) })
        }
        VANILLA -> mojangVersions().map { it.getString("id") }
    }

    private fun releases(): List<JSONObject> {
        val repo = if (this == POCKETMINE) "axolotl-pm/PocketMine-MP" else "PowerNukkitX/PowerNukkitX"
        val list = JSONArray(Net.text("https://api.github.com/repos/$repo/releases?per_page=100"))
        return (0 until list.length()).map { list.getJSONObject(it) }.filter { asset(it) != null }
    }

    private fun asset(release: JSONObject): String? {
        val suffix = if (this == POCKETMINE) ".phar" else ".jar"
        val assets = release.getJSONArray("assets")
        return (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.getString("name").endsWith(suffix) }
            ?.getString("browser_download_url")
    }

    private fun mojangVersions(): List<JSONObject> {
        val list = JSONObject(Net.text(MOJANG_MANIFEST)).getJSONArray("versions")
        return (0 until list.length()).map { list.getJSONObject(it) }.filter { it.getString("type") == "release" }
    }

    fun install(context: Context, version: String) {
        val dir = dir(context).apply { mkdirs() }
        val fresh = !File(dir, "server.properties").exists()
        Server.log("Memasang $title $version")
        when (this) {
            BEDROCK -> installBedrock(context, version)
            POCKETMINE -> {
                Runtimes(context).php()
                download(release(version), File(dir, "PocketMine-MP.phar"))
            }
            NUKKIT -> {
                Runtimes(context).java(21)
                download(release(version), File(dir, "server.jar"))
            }
            PAPER -> {
                val info = JSONObject(Net.text("$PAPER_API/versions/$version"))
                Runtimes(context).java(
                    info.optJSONObject("version")?.optJSONObject("java")?.optJSONObject("version")
                        ?.optInt("minimum", 21) ?: 21,
                )
                val build = JSONObject(Net.text("$PAPER_API/versions/$version/builds/latest"))
                download(
                    build.getJSONObject("downloads").getJSONObject("server:default").getString("url"),
                    File(dir, "server.jar"),
                )
            }
            VANILLA -> {
                val entry = mojangVersions().first { it.getString("id") == version }
                val info = JSONObject(Net.text(entry.getString("url")))
                Runtimes(context).java(info.optJSONObject("javaVersion")?.optInt("majorVersion", 8) ?: 8)
                val server = info.getJSONObject("downloads").optJSONObject("server")
                    ?: error("Versi $version tidak punya file server")
                download(server.getString("url"), File(dir, "server.jar"))
            }
        }
        // Java dipilih lagi saat Start berdasarkan catatan ini.
        if (javaEdition || this == NUKKIT) {
            File(dir, JAVA_FILE).writeText(Runtimes(context).lastJava.toString())
        }
        if (javaEdition) File(dir, "eula.txt").writeText("eula=true\n")
        if (fresh && this != BEDROCK) Props.write(File(dir, "server.properties"), defaults())
        File(dir, VERSION_FILE).writeText(version)
    }

    private fun release(version: String) =
        asset(releases().first { it.getString("tag_name") == version }) ?: error("File rilis tidak ada")

    private fun defaults(): Map<String, String> {
        val common = mapOf(
            "server-port" to defaultPort.toString(), "max-players" to "4", "view-distance" to "5",
            "level-name" to "world", "gamemode" to "survival", "difficulty" to "easy", "motd" to "Neko Craft",
        )
        return if (javaEdition) common + ("simulation-distance" to "4") else common
    }

    private fun download(url: String, target: File) {
        val part = File(target.path + ".part")
        Net.download(url, part)
        check(part.renameTo(target)) { "Gagal menyimpan ${target.name}" }
    }

    private fun installBedrock(context: Context, version: String) {
        check(version.matches(Regex("\\d+(\\.\\d+){2,3}"))) { "Format versi salah: $version" }
        val preview = runCatching {
            val linux = JSONObject(Net.text(BDS_VERSIONS)).getJSONObject("linux")
            val list = linux.getJSONArray("versions")
            (0 until list.length()).none { list.getString(it) == version }
        }.getOrDefault(false)
        val folder = if (preview) "bin-linux-preview" else "bin-linux"
        val zip = File(context.cacheDir, "bds.zip")
        try {
            Net.download(
                "https://www.minecraft.net/bedrockdedicatedserver/$folder/bedrock-server-$version.zip", zip,
            )
            Server.log("Mengekstrak server...")
            val dir = dir(context)
            val fresh = !File(dir, "server.properties").exists()
            Archive.unzip(zip.inputStream(), dir) { name ->
                name != "bedrock_server_how_to.html" &&
                    (name !in setOf("server.properties", "allowlist.json", "permissions.json") ||
                        !File(dir, name).exists())
            }
            check(File(dir, "bedrock_server").setExecutable(true)) { "bedrock_server tidak ada di zip" }
            val props = File(dir, "server.properties")
            if (fresh) Props.write(props, Props.lowMemory)
            Props.write(props, mapOf("transport" to "nethernet"))
        } finally {
            zip.delete()
        }
    }

    /** Perintah yang dijalankan di dalam rootfs, dengan /server sebagai folder kerja. */
    fun command(context: Context): List<String> {
        val runtimes = Runtimes(context)
        val box = "/usr/local/bin/box64"
        return when (this) {
            BEDROCK -> listOf(box, "/server/bedrock_server")
            POCKETMINE -> {
                val php = runtimes.phpBinary() ?: error("PHP belum ada, pasang ulang PocketMine")
                val run = listOf(php, "/server/PocketMine-MP.phar", "--no-wizard", "--enable-ansi=false")
                // PocketMine menerima setelan pocketmine.yml lewat argumen.
                val light = if (LowRam.enabled(context)) {
                    listOf("--settings.async-workers=1", "--chunk-ticking.tick-radius=2")
                } else emptyList()
                (if (runtimes.phpNeedsBox64()) listOf(box) + run else run) + light
            }
            else -> {
                val major = File(dir(context), JAVA_FILE).takeIf { it.exists() }?.readText()?.toIntOrNull() ?: 21
                val java = runtimes.javaBinary(major) ?: error("Java $major belum ada, pasang ulang server")
                val memory = ActivityManager.MemoryInfo().also {
                    context.getSystemService(ActivityManager::class.java).getMemoryInfo(it)
                }
                // Seperempat RAM HP, antara 384 MB dan 2 GB.
                val heap = if (LowRam.enabled(context)) 256 else (memory.totalMem / 4 / 1_048_576).coerceIn(384, 2048)
                val args = mutableListOf(java, "-Xms128M", "-Xmx${heap}M", "-XX:+UseSerialGC")
                if (this == NUKKIT) args += listOf("--add-opens", "java.base/java.lang=ALL-UNNAMED")
                args += listOf("-jar", "/server/server.jar")
                if (javaEdition) args += "nogui"
                args
            }
        }
    }

    companion object {
        private const val VERSION_FILE = ".neko-version"
        private const val JAVA_FILE = ".neko-java"
        private const val BDS_VERSIONS = "https://raw.githubusercontent.com/Bedrock-OSS/BDS-Versions/main/versions.json"
        private const val PAPER_API = "https://fill.papermc.io/v3/projects/paper"
        private const val MOJANG_MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"

        fun selected(context: Context): Software {
            val id = context.getSharedPreferences("neko", Context.MODE_PRIVATE).getString("type", null)
            return entries.firstOrNull { it.id == id } ?: BEDROCK
        }

        fun compareVersions(a: String, b: String): Int {
            val x = a.split('.', '-').map { it.toIntOrNull() ?: -1 }
            val y = b.split('.', '-').map { it.toIntOrNull() ?: -1 }
            for (i in 0 until maxOf(x.size, y.size)) {
                val result = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
                if (result != 0) return result
            }
            return 0
        }
    }
}
