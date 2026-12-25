package nafa.nekolabs.mine

import android.os.Handler
import android.os.Looper

/** Status dan log bersama antara Activity dan Service. */
object Server {
    enum class State { STOPPED, INSTALLING, RUNNING, STOPPING }

    @Volatile var state = State.STOPPED
        private set
    @Volatile var process: Process? = null
    @Volatile var stopRequested = false
    @Volatile var restartRequested = false
    @Volatile var startedAt = 0L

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

    /** Minta server berhenti baik-baik (world tersimpan). */
    fun stop(restart: Boolean = false) {
        if (state != State.RUNNING) return
        stopRequested = true
        restartRequested = restart
        update(State.STOPPING)
        send("stop")
    }

    fun clearLog() {
        synchronized(lines) { lines.clear() }
        notifyUi()
    }

    fun send(command: String) {
        val p = process ?: return
        Thread {
            runCatching {
                p.outputStream.write((command + "\n").toByteArray())
                p.outputStream.flush()
            }.onFailure { log("Gagal kirim perintah: ${it.message}") }
        }.start()
    }

    private val pending = java.util.concurrent.atomic.AtomicBoolean()
    private val redraw = Runnable {
        pending.set(false)
        listener?.invoke()
    }

    private fun notifyUi() {
        // Tidak ada kerja UI kalau aplikasi sedang ditutup; batasi 4x/detik kalau terbuka.
        if (listener != null && pending.compareAndSet(false, true)) main.postDelayed(redraw, 250)
    }
}
