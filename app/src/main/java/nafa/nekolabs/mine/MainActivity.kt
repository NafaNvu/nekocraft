package nafa.nekolabs.mine

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : Activity() {
    private lateinit var installer: Installer
    private lateinit var files: FilePage
    private var software = Software.BEDROCK
    private val worlds
        get() = Worlds(
            software.dir(this), cacheDir, software.worldsDir(this),
            software.javaEdition, software != Software.POCKETMINE,
        )
    private val installed get() = software.installed(this)
    private lateinit var stats: Stats

    private lateinit var status: TextView
    private lateinit var scene: Scene
    private lateinit var type: Spinner
    private lateinit var address: TextView
    private lateinit var install: TextView
    private lateinit var toggle: TextView
    private lateinit var restart: TextView
    private lateinit var console: TextView
    private lateinit var consoleScroll: ScrollView
    private lateinit var input: EditText
    private lateinit var worldList: LinearLayout
    private lateinit var liveBox: LinearLayout
    private lateinit var serverBox: LinearLayout
    private val quick = mutableListOf<TextView>()
    private val pages = mutableListOf<View>()
    private val tabs = mutableListOf<TextView>()
    private var page = 0
    private var exporting = ""
    private var lastState: Server.State? = null

    private val handler = Handler(Looper.getMainLooper())
    // Hanya berjalan saat aplikasi terlihat.
    private val monitor = object : Runnable {
        override fun run() {
            if (page == SYSTEM) refreshSystem()
            handler.postDelayed(this, 2000)
        }
    }

    private val idle get() = Server.state == Server.State.STOPPED
    private fun effectsOn() =
        getSharedPreferences("neko", MODE_PRIVATE).getBoolean("effects", !LowRam.enabled(this))

    private fun supported() = "arm64-v8a" in Build.SUPPORTED_64_BIT_ABIS

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installer = Installer(this)
        software = Software.selected(this)
        files = FilePage(this)
        stats = Stats(this)
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = Palette.card

        val root = column().apply {
            background = Blocks.background(context)
            fitsSystemWindows = true
        }
        scene = Scene(this).apply { effects = effectsOn() }
        root.addView(scene, LinearLayout.LayoutParams(MATCH_PARENT, dp(112)).apply { bottomMargin = dp(8) })

        val content = FrameLayout(this)
        listOf(serverPage(), worldPage(), systemPage(), settingsPage(), files.view).forEach {
            it.setPadding(dp(12), 0, dp(12), 0)
            content.addView(it)
            pages += it
        }
        root.addView(content, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        val bar = LinearLayout(this).apply { setBackgroundColor(Palette.card) }
        listOf("Server", "Dunia", "Sistem", "Atur", "File").forEachIndexed { i, name ->
            val tab = label(name, 13f, Palette.muted, true).apply {
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                gravity = Gravity.CENTER
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    show(i)
                }
            }
            tabs += tab
            bar.addView(tab, LinearLayout.LayoutParams(0, dp(52), 1f))
        }
        root.addView(bar)
        setContentView(root)
        show(savedInstanceState?.getInt("page") ?: SERVER)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("page", page)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        Server.listener = { render() }
        lastState = null
        render()
        handler.post(monitor)
    }

    override fun onPause() {
        Server.listener = null
        handler.removeCallbacks(monitor)
        super.onPause()
    }

    private fun show(index: Int) {
        page = index
        pages.forEachIndexed { i, view -> view.visibility = if (i == index) View.VISIBLE else View.GONE }
        tabs.forEachIndexed { i, tab ->
            tab.setTextColor(if (i == index) Palette.text else Palette.muted)
            tab.background = shape(if (i == index) Palette.green else Palette.card)
        }
        when (index) {
            SERVER -> render()
            WORLDS -> refreshWorlds()
            SYSTEM -> refreshSystem()
            FILES -> files.refresh()
        }
    }

    // ---------- Server ----------

    private fun serverPage(): View {
        val root = column()
        val top = root.card()
        status = label("", 18f, bold = true)
        address = label("", 13f, Palette.muted).apply { setTextIsSelectable(true) }
        top.addView(status)
        top.addView(address)
        type = Spinner(this).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, Software.entries.map { it.title })
            setSelection(software.ordinal)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val picked = Software.entries[position]
                    if (picked == software || !idle) return
                    software = picked
                    getSharedPreferences("neko", MODE_PRIVATE).edit().putString("type", picked.id).apply()
                    lastState = null
                    render()
                }
            }
        }
        top.addView(type)
        toggle = button("Start", Palette.green) { toggleServer() }
        restart = button("Restart") { Server.stop(restart = true) }
        install = button("Pasang") { pickVersion() }
        top.row(toggle, restart, install)

        val commands = LinearLayout(this)
        listOf("Pemain" to "list", "Siang" to "time set day", "Cerah" to "weather clear", "Simpan" to "save hold")
            .forEach { (name, command) ->
                val chip = button(name) {
                    Server.send(command)
                    // Lepas lagi supaya server tetap menyimpan otomatis.
                    if (command == "save hold") handler.postDelayed({ Server.send("save resume") }, 3000)
                }
                quick += chip
                commands.addView(chip, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            }
        root.addView(commands)

        console = label("", 11f, Palette.text).apply {
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        consoleScroll = ScrollView(this).apply {
            background = shape(Palette.card)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            addView(console)
        }
        root.addView(consoleScroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = dp(8) })
        input = EditText(this).apply {
            hint = "Perintah server, mis. gamemode creative @a"
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, _, _ ->
                val command = text.toString().trim().removePrefix("/")
                if (command.isNotEmpty()) Server.send(command)
                text.clear()
                true
            }
        }
        root.addView(input)
        return root
    }

    private fun render() {
        val state = Server.state
        val (title, color) = when {
            !supported() -> "Perlu Android 64-bit (arm64)" to Palette.red
            state == Server.State.RUNNING -> "● Berjalan" to Palette.green
            state == Server.State.STOPPING -> "● Menghentikan..." to Palette.amber
            state == Server.State.INSTALLING -> "● Memasang..." to Palette.amber
            installed -> "○ Siap dijalankan" to Palette.text
            else -> "○ Server belum dipasang" to Palette.muted
        }
        status.text = title
        status.setTextColor(color)
        scene.running = state == Server.State.RUNNING
        install.text = if (installed) "Versi" else "Pasang"
        type.isEnabled = idle
        install.enable(idle && supported())
        restart.enable(state == Server.State.RUNNING)
        toggle.enable(supported() && (state == Server.State.RUNNING || state == Server.State.STOPPING || idle && installed))
        toggle.text = when (state) {
            Server.State.RUNNING -> "Stop"
            Server.State.STOPPING -> "Paksa"
            else -> "Start"
        }
        quick.forEach { it.enable(state == Server.State.RUNNING) }
        input.isEnabled = state == Server.State.RUNNING

        if (state != lastState) {
            lastState = state
            address.text = if (state == Server.State.RUNNING) {
                "Gabung dari Wi-Fi yang sama: ${ip()}, port ${properties()["server-port"] ?: software.defaultPort}"
            } else if (installed) "Versi ${software.version(this)} · world: ${worlds.active}" else "Tekan Pasang untuk memilih versi."
            if (page == WORLDS) refreshWorlds()
        }
        if (page == SERVER) {
            console.text = Server.text()
            consoleScroll.post { consoleScroll.fullScroll(ScrollView.FOCUS_DOWN) }
        }
    }

    private fun ip(): String = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && (it.name.startsWith("wlan") || it.name.startsWith("ap")) }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .joinToString { it.hostAddress ?: "" }
    }.getOrDefault("").ifEmpty { "(Wi-Fi/hotspot tidak aktif)" }

    private fun pickVersion() {
        val target = software
        toast("Mengambil daftar versi...")
        background({ target.versions() }) { versions ->
            if (software != target || !idle) return@background
            val items = listOf("✎ Ketik versi manual") + versions
            AlertDialog.Builder(this)
                .setTitle("Pilih versi")
                .setItems(items.toTypedArray()) { _, i ->
                    if (i > 0) confirmInstall(versions[i - 1]) else {
                        val form = column()
                        val input = form.field("Versi", versions.firstOrNull().orEmpty())
                        dialog("Versi manual", form, "Lanjut") { confirmInstall(input.clean()) }
                    }
                }
                .setNegativeButton("Batal", null)
                .show()
        }
    }

    private fun confirmInstall(version: String) {
        val rules = when {
            software == Software.BEDROCK || software.javaEdition ->
                "Dengan lanjut, kamu menyetujui EULA Minecraft (minecraft.net/eula)."
            else -> "Ini server buatan komunitas, bukan dari Mojang."
        }
        val downgrade = if (installed) {
            "\n\nGanti ke versi lebih lama bisa merusak world. Ekspor world dulu di tab Dunia."
        } else ""
        confirm("Pasang $version", rules + downgrade, "Pasang") {
            startForegroundService(
                Intent(this, ServerService::class.java).setAction(ServerService.ACTION_INSTALL)
                    .putExtra(ServerService.EXTRA_VERSION, version),
            )
        }
    }

    private fun toggleServer() {
        when (Server.state) {
            Server.State.RUNNING -> Server.stop()
            Server.State.STOPPING -> Server.process?.destroy()
            else -> {
                val free = stats.memory().availMem / 1_000_000
                val need = LowRam.needMb(software)
                val small = software == Software.BEDROCK && LowRam.totalMb(this) < 2500
                if (free >= need && !small) start(ServerService.ACTION_START) else confirm(
                    "RAM bebas $free MB",
                    "${software.title} disarankan punya sekitar $need MB bebas. " +
                        (if (small) "Di HP ini kemungkinan besar dimatikan Android; pakai PocketMine-MP. " else "") +
                        "Tutup aplikasi lain dulu.",
                    "Tetap jalankan",
                ) { start(ServerService.ACTION_START) }
            }
        }
    }

    private fun start(action: String) {
        startForegroundService(Intent(this, ServerService::class.java).setAction(action))
    }

    // ---------- Dunia ----------

    private fun worldPage(): View {
        val root = column()
        root.row(
            button("+ World baru", Palette.green) { newWorld() },
            button("Impor world") {
                if (ready()) startActivityForResult(
                    Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),
                    IMPORT,
                )
            },
        )
        worldList = column().apply { setPadding(0, dp(10), 0, 0) }
        root.addView(ScrollView(this).apply { addView(worldList) })
        return root
    }

    /** World hanya boleh diubah saat server mati. */
    private fun ready(): Boolean {
        val message = when {
            !installed -> "Pasang server dulu"
            !idle -> "Stop server dulu"
            else -> return true
        }
        toast(message)
        return false
    }

    private fun refreshWorlds() {
        worldList.removeAllViews()
        if (!installed) {
            worldList.card().addView(label("Pasang server dulu untuk mengelola world."))
            return
        }
        val active = worlds.active
        worlds.list().forEach { name ->
            val box = worldList.card()
            box.addView(label(name, 16f, bold = true))
            val info = label(if (name == active) "Aktif" else "Tersimpan", 12f,
                if (name == active) Palette.green else Palette.muted)
            box.addView(info)
            background({ worlds.size(name) }) { info.text = "${info.text} · %.1f MB".format(it / 1e6) }
            val use = button("Pakai") {
                if (ready()) {
                    worlds.select(name)
                    lastState = null
                    refreshWorlds()
                }
            }.apply { enable(name != active && idle) }
            val edit = button("Atur") { if (ready()) worldSettings(name) }.apply { enable(idle) }
            val export = button("Ekspor") {
                if (ready()) {
                    exporting = name
                    startActivityForResult(
                        Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, "$name.${if (software.javaEdition) "zip" else "mcworld"}"),
                        EXPORT,
                    )
                }
            }.apply { enable(idle) }
            val delete = button("Hapus") {
                if (ready()) confirm("Hapus $name?", "World ini hilang permanen. Ekspor dulu kalau masih perlu.", "Hapus") {
                    background({ worlds.delete(name) }) { refreshWorlds() }
                }
            }.apply {
                setTextColor(Palette.red)
                enable(idle)
            }
            box.row(use, edit, export, delete)
        }
    }

    private fun worldForm(form: LinearLayout, current: Map<String, String>): () -> Map<String, String> {
        val mode = form.choice("Mode", listOf("survival", "creative", "adventure"), current["gamemode"])
        val difficulty = form.choice("Kesulitan", listOf("peaceful", "easy", "normal", "hard"), current["difficulty"] ?: "easy")
        val cheats = form.check("Izinkan cheat", current["allow-cheats"] == "true")
        return {
            mapOf(
                "gamemode" to mode.selectedItem.toString(),
                "difficulty" to difficulty.selectedItem.toString(),
                "allow-cheats" to cheats.isChecked.toString(),
            )
        }
    }

    private fun newWorld() {
        if (!ready()) return
        val form = column()
        val name = form.field("Nama world", "World Baru")
        val seed = form.field("Seed (boleh kosong)", "")
        val values = worldForm(form, emptyMap())
        dialog("World baru", form, "Buat") {
            val created = worlds.create(name.clean(), values() + ("level-seed" to seed.clean()))
            toast("$created dibuat saat server dijalankan")
            lastState = null
            refreshWorlds()
        }
    }

    private fun worldSettings(name: String) {
        val form = column()
        val values = worldForm(form, worlds.settings(name))
        dialog(name, form, "Simpan") { worlds.saveSettings(name, values()) }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        if (requestCode == FilePage.UPLOAD || requestCode == FilePage.SAVE) return files.result(requestCode, uri)
        if (!ready()) return
        toast("Memproses...")
        if (requestCode == IMPORT) {
            background({
                contentResolver.openInputStream(uri)!!.use { worlds.import(it, fileName(uri)) }
            }) {
                toast("World $it ditambahkan")
                refreshWorlds()
            }
        } else if (requestCode == EXPORT) {
            val name = exporting.ifEmpty { return }
            background({ contentResolver.openOutputStream(uri)!!.use { worlds.export(name, it) } }) {
                toast("$name diekspor")
            }
        }
    }

    private fun fileName(uri: Uri): String = contentResolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
        ?.substringBeforeLast('.') ?: "world"

    // ---------- Sistem ----------

    @SuppressLint("BatteryLife")
    private fun systemPage(): View {
        val root = column()
        serverBox = root.card("PROSES SERVER").let { card -> column().also { card.addView(it) } }
        liveBox = root.card("HARDWARE SAAT INI").let { card -> column().also { card.addView(it) } }
        root.card("PERANGKAT").pairs(stats.device())

        val manager = root.card("MANAJER SISTEM")
        val prefs = getSharedPreferences("neko", MODE_PRIVATE)
        val low = manager.check("Mode RAM kecil (HP 1-2 GB)", LowRam.enabled(this))
        low.setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean("lowRam", on).apply() }
        val fx = manager.check("Efek animasi", effectsOn())
        fx.setOnCheckedChangeListener { _, on ->
            prefs.edit().putBoolean("effects", on).apply()
            scene.effects = on
        }
        val auto = manager.check("Nyalakan ulang otomatis kalau server crash", prefs.getBoolean("autoRestart", false))
        auto.setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean("autoRestart", on).apply() }
        manager.row(
            button("Izinkan jalan di latar") {
                if (getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) {
                    toast("Sudah diizinkan")
                } else startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")),
                )
            },
            button("Paksa stop") {
                if (Server.state == Server.State.RUNNING || Server.state == Server.State.STOPPING) {
                    confirm("Paksa stop?", "Perubahan world yang belum tersimpan bisa hilang.", "Paksa") {
                        Server.stopRequested = true
                        Server.restartRequested = false
                        Server.process?.destroy()
                    }
                } else toast("Server tidak berjalan")
            },
        )
        manager.row(
            button("Bersihkan log & cache") {
                Server.clearLog()
                if (idle) background({ cacheDir.listFiles()?.forEach { it.deleteRecursively() } }) { toast("Dibersihkan") }
            },
            button("Reset runtime") {
                if (idle) {
                    installer.resetRuntime()
                    toast("Runtime disiapkan ulang saat Start. World tidak terhapus.")
                } else toast("Stop server dulu")
            },
        )
        return ScrollView(this).apply { addView(root) }
    }

    private fun refreshSystem() {
        serverBox.removeAllViews()
        serverBox.pairs(stats.server())
        liveBox.removeAllViews()
        val memory = stats.memory()
        liveBox.addView(
            BlockBar(this, 1f - memory.availMem.toFloat() / memory.totalMem),
            LinearLayout.LayoutParams(MATCH_PARENT, dp(14)).apply { topMargin = dp(8) },
        )
        liveBox.pairs(stats.live())
    }

    // ---------- Atur ----------

    private fun properties() = Props.read(File(software.dir(this), "server.properties"))

    private fun settingsPage(): View {
        val root = column()
        val card = root.card("PENGATURAN SERVER")
        card.addView(label("Berlaku saat server dinyalakan berikutnya.", 13f, Palette.muted))
        card.row(button("Pengaturan umum", Palette.green) { if (ready()) commonSettings() })
        card.row(button("Semua pengaturan (server.properties)") { if (ready()) allSettings() })
        val info = root.card("TENTANG")
        info.addView(label("Menutup aplikasi tidak mematikan server. Hentikan lewat tombol Stop atau notifikasi.", 13f))
        return ScrollView(this).apply { addView(root) }
    }

    private fun commonSettings() {
        val current = properties()
        val bedrock = software == Software.BEDROCK
        val nameKey = if (bedrock) "server-name" else "motd"
        val form = column()
        val name = form.field("Nama server", current[nameKey].orEmpty())
        val players = form.field("Maks. pemain", current["max-players"].orEmpty(), number = true)
        val distance = form.field("Jarak pandang (kecil = ringan)", current["view-distance"].orEmpty(), number = true)
        val port = form.field("Port", current["server-port"] ?: software.defaultPort.toString(), number = true)
        val allowKey = if (bedrock) "allow-list" else "white-list"
        val allow = form.check("Hanya pemain di daftar izin", current[allowKey] == "true" || current[allowKey] == "on")
        val onlineKey = if (software == Software.POCKETMINE) "xbox-auth" else "online-mode"
        val online = form.check(
            if (software.javaEdition) "Wajib akun Minecraft asli" else "Wajib akun Xbox",
            current[onlineKey] != "false" && current[onlineKey] != "off",
        )
        dialog("Pengaturan umum", form, "Simpan") {
            Props.write(
                File(software.dir(this), "server.properties"),
                mapOf(
                    nameKey to name.clean().replace(";", "").ifEmpty { "Neko Craft" },
                    "max-players" to (players.clean().toIntOrNull() ?: 4).coerceIn(1, 30).toString(),
                    "view-distance" to (distance.clean().toIntOrNull() ?: 5).coerceIn(3, 32).toString(),
                    "server-port" to (port.clean().toIntOrNull() ?: software.defaultPort).coerceIn(1024, 65535).toString(),
                    // BDS menolak jalan kalau allow list aktif tanpa autentikasi online.
                    allowKey to (allow.isChecked && (online.isChecked || !bedrock)).toString(),
                    onlineKey to online.isChecked.toString(),
                ),
            )
        }
    }

    private fun allSettings() {
        // level-name diatur lewat tab Dunia; transport wajib nethernet.
        val entries = properties().filterKeys { it != "level-name" && it != "transport" }.toList()
        AlertDialog.Builder(this)
            .setTitle("Semua pengaturan")
            .setItems(entries.map { "${it.first} = ${it.second}" }.toTypedArray()) { _, i ->
                val (key, value) = entries[i]
                val form = column()
                val edit = form.field(key, value)
                dialog("Ubah", form, "Simpan") {
                    Props.write(File(software.dir(this), "server.properties"), mapOf(key to edit.clean()))
                    allSettings()
                }
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    // ---------- Pembantu ----------

    private fun EditText.clean() = text.toString().replace("\n", " ").trim()

    private fun LinearLayout.field(title: String, value: String, number: Boolean = false): EditText {
        addView(label(title, 12f, Palette.muted))
        return EditText(context).also {
            it.setSingleLine()
            if (number) it.inputType = InputType.TYPE_CLASS_NUMBER
            it.setText(value)
            addView(it)
        }
    }

    private fun LinearLayout.choice(title: String, options: List<String>, value: String?): Spinner {
        addView(label(title, 12f, Palette.muted))
        return Spinner(context).also {
            it.adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, options)
            it.setSelection(options.indexOf(value).coerceAtLeast(0))
            addView(it)
        }
    }

    private fun LinearLayout.check(title: String, value: Boolean) = CheckBox(context).also {
        it.text = title
        it.setTextColor(Palette.text)
        it.isChecked = value
        addView(it)
    }

    private fun dialog(title: String, form: LinearLayout, action: String, run: () -> Unit) {
        form.setPadding(dp(20), dp(8), dp(20), 0)
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton("Batal", null)
            .setPositiveButton(action) { _, _ ->
                runCatching(run).onFailure { toast(it.message ?: "Gagal") }
            }
            .show()
    }

    private fun confirm(title: String, message: String, action: String, run: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton("Batal", null)
            .setPositiveButton(action) { _, _ -> run() }
            .show()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun <T> background(work: () -> T, done: (T) -> Unit) {
        Thread {
            val result = runCatching(work)
            runOnUiThread {
                if (!isDestroyed) result.fold(done) { toast(it.message ?: "Gagal") }
            }
        }.start()
    }

    private companion object {
        const val SERVER = 0
        const val WORLDS = 1
        const val SYSTEM = 2
        const val FILES = 4
        const val IMPORT = 10
        const val EXPORT = 11
    }
}
