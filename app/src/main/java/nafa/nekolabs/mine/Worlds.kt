package nafa.nekolabs.mine

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Kelola folder worlds/. Setiap world menyimpan setelannya sendiri di neko.properties. */
class Worlds(
    private val server: File,
    private val temp: File,
    private val dir: File = File(server, "worlds"),
    private val javaEdition: Boolean = false,
    private val makeFolder: Boolean = true,
) {
    // Setelan per world disimpan di luar folder world.
    private fun meta(name: String) = File(server, ".neko-worlds/$name.properties").apply { parentFile?.mkdirs() }

    private fun stored(name: String) =
        meta(name).takeIf { it.exists() } ?: File(folder(name), "neko.properties")

    private val props = File(server, "server.properties")
    private val perWorld = listOf("gamemode", "difficulty", "allow-cheats", "level-seed")

    val active get() = Props.read(props)["level-name"].orEmpty()

    fun list(): List<String> {
        val pending = File(server, ".neko-worlds").list()?.map { it.removeSuffix(".properties") }.orEmpty()
        val folders = dir.listFiles()
            // Java menyimpan world di akar server, jadi hanya folder berisi level.dat.
            ?.filter { it.isDirectory && (!javaEdition || File(it, "level.dat").exists()) }
            ?.map { it.name }.orEmpty() + pending
        return (folders + active).filter { it.isNotEmpty() }.distinct().sorted()
    }

    fun folder(name: String) = File(dir, name)

    fun size(name: String) = folder(name).walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    fun settings(name: String): Map<String, String> {
        val source = if (name == active) props else stored(name)
        return Props.read(source).filterKeys { it in perWorld }
    }

    fun saveSettings(name: String, values: Map<String, String>) {
        Props.write(meta(name), values)
        if (name == active) Props.write(props, values)
    }

    fun select(name: String) {
        val old = active
        if (old.isNotEmpty() && old != name && folder(old).isDirectory) {
            Props.write(meta(old), settings(old))
        }
        val saved = Props.read(stored(name)).filterKeys { it in perWorld }
        Props.write(props, mapOf("level-seed" to "") + saved + ("level-name" to name))
    }

    /** Folder kosong; server membuat isinya saat pertama kali dijalankan. */
    fun create(input: String, values: Map<String, String>): String {
        val name = unique(input)
        if (makeFolder) check(folder(name).mkdirs()) { "Gagal membuat folder world" }
        Props.write(meta(name), values)
        select(name)
        return name
    }

    fun delete(name: String) {
        val targets = if (javaEdition) listOf(name, "${name}_nether", "${name}_the_end") else listOf(name)
        targets.forEach { Archive.delete(folder(it)) }
        check(!folder(name).exists()) { "Gagal menghapus $name" }
        meta(name).delete()
        if (name == active) {
            val next = list().firstOrNull { it != name } ?: "world"
            Props.write(props, mapOf("level-name" to next))
            select(next)
        }
    }

    /** Impor .mcworld / .zip yang berisi level.dat. */
    fun import(input: InputStream, suggested: String): String {
        val work = File(temp, "import").apply { deleteRecursively(); mkdirs() }
        try {
            Archive.unzip(input, work)
            val root = work.walkTopDown().firstOrNull { it.name == "level.dat" }?.parentFile
                ?: error("Bukan file world (level.dat tidak ada)")
            val title = File(root, "levelname.txt").takeIf { it.exists() }?.readText()
            val name = unique(title?.takeIf { it.isNotBlank() } ?: suggested)
            dir.mkdirs()
            check(root.copyRecursively(folder(name))) { "Gagal menyalin world" }
            return name
        } finally {
            work.deleteRecursively()
        }
    }

    fun export(name: String, output: OutputStream) {
        val root = folder(name)
        check(File(root, "level.dat").exists()) { "World belum dibuat server, jalankan dulu sekali" }
        ZipOutputStream(output.buffered()).use { zip ->
            root.walkTopDown().filter { it.isFile }.forEach { file ->
                zip.putNextEntry(ZipEntry(file.relativeTo(root).invariantSeparatorsPath))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    private fun unique(input: String): String {
        val clean = input.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().take(40).ifEmpty { "world" }
        return generateSequence(1) { it + 1 }
            .map { if (it == 1) clean else "$clean $it" }
            .first { !folder(it).exists() && !meta(it).exists() }
    }
}
