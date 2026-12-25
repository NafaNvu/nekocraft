package nafa.nekolabs.mine

import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object Net {
    private fun connect(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000
        c.readTimeout = 60_000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux) NekoCraft (github.com/NafaNvu/nekocraft)")
        check(c.responseCode == 200) { "HTTP ${c.responseCode} dari ${c.url.host}" }
        return c
    }

    fun text(url: String): String = connect(url).inputStream.bufferedReader().use { it.readText() }

    fun download(url: String, target: File) {
        val connection = connect(url)
        val total = connection.contentLengthLong
        connection.inputStream.use { input ->
            target.outputStream().use { out ->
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
                check(total <= 0 || done == total) { "Unduhan terputus" }
            }
        }
    }
}
