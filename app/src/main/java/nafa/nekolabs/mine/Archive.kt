package nafa.nekolabs.mine

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.util.zip.ZipInputStream

object Archive {
    fun unzip(input: InputStream, target: File, accept: (String) -> Boolean = { true }) {
        target.mkdirs()
        val base = target.canonicalPath + File.separator
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val out = File(target, entry.name)
                check(out.canonicalPath.startsWith(base)) { "Path zip tidak aman: ${entry.name}" }
                if (entry.isDirectory) out.mkdirs()
                else if (accept(entry.name)) {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zip.copyTo(it) }
                }
            }
        }
    }

    /** Ekstrak .tar.gz; -o karena Android melarang mengubah pemilik file. */
    fun untar(archive: File, target: File) {
        delete(target)
        target.mkdirs()
        val p = ProcessBuilder("/system/bin/tar", "-xzf", archive.path, "-C", target.path, "-o")
            .redirectErrorStream(true).start()
        val output = p.inputStream.bufferedReader().readText()
        val code = p.waitFor()
        if (code != 0) delete(target)
        check(code == 0) { "Ekstrak gagal: ${output.takeLast(400)}" }
    }

    /** Hapus folder tanpa mengikuti symlink. */
    fun delete(file: File) {
        if (!Files.isSymbolicLink(file.toPath())) file.listFiles()?.forEach { delete(it) }
        file.delete()
    }
}
