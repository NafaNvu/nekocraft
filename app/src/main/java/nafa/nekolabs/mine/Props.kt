package nafa.nekolabs.mine

import java.io.File

/** Baca/ubah server.properties tanpa menghapus komentar dan baris lain. */
object Props {
    fun read(file: File): Map<String, String> =
        if (!file.exists()) emptyMap() else file.readLines()
            .filter { !it.startsWith("#") && '=' in it }
            .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }

    fun write(file: File, changes: Map<String, String>) {
        val left = changes.toMutableMap()
        val out = (if (file.exists()) file.readLines() else emptyList()).map { line ->
            val key = line.substringBefore('=').trim()
            val value = if (!line.startsWith("#") && '=' in line) left.remove(key) else null
            if (value != null) "$key=$value" else line
        }
        file.writeText((out + left.map { "${it.key}=${it.value}" }).joinToString("\n") + "\n")
    }

    /** Dipakai sekali saat instalasi pertama: hemat RAM untuk HP 2 GB. */
    val lowMemory = mapOf(
        "server-name" to "Neko Craft",
        "max-players" to "4",
        "view-distance" to "5",
        "tick-distance" to "4",
        "max-threads" to "2",
        "player-idle-timeout" to "10",
        "allow-list" to "false",
        "client-side-chunk-generation-enabled" to "true",
    )
}
