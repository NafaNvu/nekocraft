package nafa.nekolabs.mine

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : Activity() {
    private lateinit var installer: Installer
    private lateinit var status: TextView
    private lateinit var console: TextView
    private lateinit var scroll: ScrollView
    private lateinit var install: Button
    private lateinit var toggle: Button
    private lateinit var settings: Button
    private lateinit var input: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installer = Installer(this)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            fitsSystemWindows = true
        }
        status = TextView(this).apply { textSize = 16f }
        val type = Spinner(this).apply {
            adapter = ArrayAdapter(
                context, android.R.layout.simple_spinner_dropdown_item, listOf("Bedrock Vanilla"),
            )
        }
        install = button("Pasang") { confirmInstall() }
        toggle = button("Start") { toggleServer() }
        settings = button("Atur") { editSettings() }
        val row = LinearLayout(this)
        listOf(install, toggle, settings).forEach {
            row.addView(it, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        console = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextIsSelectable(true)
        }
        scroll = ScrollView(this).apply { addView(console) }
        input = EditText(this).apply {
            hint = "Perintah server, mis. list"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, _, _ ->
                val command = text.toString().trim().removePrefix("/")
                if (command.isNotEmpty()) Server.send(command)
                text.clear()
                true
            }
        }
        column.addView(status)
        column.addView(type)
        column.addView(row)
        column.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        column.addView(input)
        setContentView(column)
    }

    override fun onResume() {
        super.onResume()
        Server.listener = { render() }
        render()
    }

    override fun onPause() {
        Server.listener = null
        super.onPause()
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { action() }
    }

    private fun supported() = "arm64-v8a" in Build.SUPPORTED_64_BIT_ABIS

    private fun render() {
        val state = Server.state
        val memory = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        val info = when {
            !supported() -> "HP ini tidak mendukung: perlu Android 64-bit (arm64)."
            state == Server.State.RUNNING -> "Berjalan. Gabung dari Wi-Fi yang sama:\n${address()}  port 19132"
            state == Server.State.STOPPING -> "Menghentikan..."
            state == Server.State.INSTALLING -> "Memasang..."
            installer.installed -> "Siap dijalankan."
            else -> "Server belum dipasang."
        }
        status.text = "$info\nRAM: %.1f GB, tersedia %.1f GB".format(memory.totalMem / 1e9, memory.availMem / 1e9)
        val idle = state == Server.State.STOPPED
        install.isEnabled = idle && supported()
        install.text = if (installer.installed) "Update" else "Pasang"
        toggle.isEnabled = supported() &&
            (state == Server.State.RUNNING || state == Server.State.STOPPING || idle && installer.installed)
        toggle.text = when (state) {
            Server.State.RUNNING -> "Stop"
            Server.State.STOPPING -> "Paksa"
            else -> "Start"
        }
        settings.isEnabled = idle && installer.installed
        input.isEnabled = state == Server.State.RUNNING
        console.text = Server.text()
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun address(): String = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && (it.name.startsWith("wlan") || it.name.startsWith("ap")) }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .joinToString { it.hostAddress ?: "" }
    }.getOrDefault("").ifEmpty { "(Wi-Fi/hotspot tidak aktif)" }

    private fun confirmInstall() {
        AlertDialog.Builder(this)
            .setTitle("EULA Minecraft")
            .setMessage(
                "Server resmi diunduh langsung dari Mojang (ratusan MB setelah diekstrak). " +
                    "Dengan lanjut, kamu menyetujui EULA (minecraft.net/eula) dan " +
                    "Kebijakan Privasi Microsoft.",
            )
            .setNegativeButton("Batal", null)
            .setPositiveButton("Setuju") { _, _ -> start(ServerService.ACTION_INSTALL) }
            .show()
    }

    private fun toggleServer() {
        when (Server.state) {
            Server.State.RUNNING -> {
                Server.update(Server.State.STOPPING)
                Server.send("stop")
            }
            Server.State.STOPPING -> Server.process?.destroy()
            else -> start(ServerService.ACTION_START)
        }
    }

    private fun start(action: String) {
        startForegroundService(Intent(this, ServerService::class.java).setAction(action))
    }

    private fun editSettings() {
        val file = File(installer.server, "server.properties")
        val current = Props.read(file)
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 0)
        }
        fun label(text: String) = form.addView(TextView(this).apply { this.text = text })
        fun field(title: String, key: String, number: Boolean = false): EditText {
            label(title)
            return EditText(this).apply {
                setSingleLine()
                if (number) inputType = InputType.TYPE_CLASS_NUMBER
                setText(current[key].orEmpty())
                form.addView(this)
            }
        }
        fun choice(title: String, key: String, options: List<String>): Spinner {
            label(title)
            return Spinner(this).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, options)
                setSelection(options.indexOf(current[key]).coerceAtLeast(0))
                form.addView(this)
            }
        }
        val name = field("Nama server", "server-name")
        val world = field("Nama world", "level-name")
        val mode = choice("Mode", "gamemode", listOf("survival", "creative", "adventure"))
        val difficulty = choice("Kesulitan", "difficulty", listOf("peaceful", "easy", "normal", "hard"))
        val players = field("Maks. pemain", "max-players", number = true)
        val distance = field("Jarak pandang (min. 5)", "view-distance", number = true)
        val allow = CheckBox(this).apply {
            text = "Hanya pemain di allow list"
            isChecked = current["allow-list"] == "true"
            form.addView(this)
        }
        AlertDialog.Builder(this)
            .setTitle("Pengaturan")
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan") { _, _ ->
                fun EditText.clean() = text.toString().replace("\n", " ").trim()
                Props.write(
                    file,
                    mapOf(
                        "server-name" to name.clean().replace(";", "").ifEmpty { "Neko Craft" },
                        "level-name" to world.clean().replace(Regex("[/\\\\.:]"), "").ifEmpty { "world" },
                        "gamemode" to mode.selectedItem.toString(),
                        "difficulty" to difficulty.selectedItem.toString(),
                        "max-players" to (players.clean().toIntOrNull() ?: 4).coerceIn(1, 30).toString(),
                        "view-distance" to (distance.clean().toIntOrNull() ?: 5).coerceIn(5, 32).toString(),
                        "allow-list" to allow.isChecked.toString(),
                    ),
                )
            }
            .show()
    }
}
