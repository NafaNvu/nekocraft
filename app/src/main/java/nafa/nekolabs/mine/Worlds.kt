package nafa.nekolabs.mine

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Kelola folder worlds/. Setiap world menyimpan setelannya sendiri di neko.properties. */
class Worlds(private val server: File, private val temp: File) {
    private val dir = File(server, "worlds")
    private val props = File(server, "server.properties")
    private val perWorld = listOf("gamemode", "difficulty", "allow-cheats", "level-seed")

    val active get() = Props.read(props)["level-name"].orEmpty()

    fun list(): List<String> {
        val folders = dir.listFiles()?.filter { it.isDirectory }?.map { it.name }.orEmpty()
        return (folders + active).filter { it.isNotEmpty() }.distinct().sorted()
    }

    fun folder(name: String) = File(dir, name)

    fun size(name: String) = folder(name).walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    fun settings(name: String): Map<String, String> {
        val source = if (name == active) props else File(folder(name), "neko.properties")
        return Props.read(source).filterKeys { it in perWorld }
    }

    fun saveSettings(name: String, values: Map<String, String>) {
        folder(name).mkdirs()
        Props.write(File(folder(name), "neko.properties"), values)
        if (name == active) Props.write(props, values)
    }

    fun select(name: String) {
        val old = active
        if (old.isNotEmpty() && old != name && folder(old).isDirectory) {
            Props.write(File(folder(old), "neko.properties"), settings(old))
        }
        val saved = Props.read(File(folder(name), "neko.properties")).filterKeys { it in perWorld }
        Props.write(props, mapOf("level-seed" to "") + saved + ("level-name" to name))
    }

    /** Folder kosong; server membuat isinya saat pertama kali dijalankan. */
    fun create(input: String, values: Map<String, String>): String {
        val name = unique(input)
        check(folder(name).mkdirs()) { "Gagal membuat folder world" }
        Props.write(File(folder(name), "neko.properties"), values)
        select(name)
        return name
    }

    fun delete(name: String) {
        check(folder(name).deleteRecursively() || !folder(name).exists()) { "Gagal menghapus $name" }
        if (name == active) {
            val next = dir.listFiles()?.firstOrNull { it.isDirectory }?.name ?: "world"
            Props.write(props, mapOf("level-name" to next))
            select(next)
        }
    }

    /** Impor .mcworld / .zip yang berisi level.dat. */
    fun import(input: InputStream, suggested: String): String {
        val work = File(temp, "import").apply { deleteRecursively(); mkdirs() }
        try {
            val base = work.canonicalPath + File.separator
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val out = File(work, entry.name)
                    check(out.canonicalPath.startsWith(base)) { "Path zip tidak aman" }
                    if (entry.isDirectory) out.mkdirs() else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zip.copyTo(it) }
                    }
                }
            }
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
            .first { !folder(it).exists() }
    }
}
