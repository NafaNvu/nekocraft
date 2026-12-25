package nafa.nekolabs.mine

import android.os.Handler
import android.os.Looper

/** Status dan log bersama antara Activity dan Service. */
object Server {
    enum class State { STOPPED, INSTALLING, RUNNING, STOPPING }

    @Volatile var state = State.STOPPED
        private set
    @Volatile var process: Process? = null

    private const val MAX_LINES = 300
    private val lines = ArrayDeque<String>()
    private val main = Handler(Looper.getMainLooper())
    var listener: (() -> Unit)? = null

    fun update(next: State) {
        state = next
        notifyUi()
    }

    fun log(line: String) {
        synchronized(lines) {
            lines.addLast(line.replace(Regex("\u001B\\[[0-9;]*m"), ""))
            while (lines.size > MAX_LINES) lines.removeFirst()
        }
        notifyUi()
    }

    fun text(): String = synchronized(lines) { lines.joinToString("\n") }

    fun send(command: String) {
        val p = process ?: return
        Thread {
            runCatching {
                p.outputStream.write((command + "\n").toByteArray())
                p.outputStream.flush()
            }.onFailure { log("Gagal kirim perintah: ${it.message}") }
        }.start()
    }

    private val redraw = Runnable { listener?.invoke() }

    private fun notifyUi() {
        main.removeCallbacks(redraw)
        main.postDelayed(redraw, 100)
    }
}
