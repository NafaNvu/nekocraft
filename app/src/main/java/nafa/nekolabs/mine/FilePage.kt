package nafa.nekolabs.mine

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

/** File manager untuk folder server yang dipilih. Tidak bisa keluar dari folder itu. */
class FilePage(private val activity: Activity) {
    private var root = Software.selected(activity).dir(activity)
    private var current = root
    private var exporting: File? = null
    private val path: TextView
    private val list: LinearLayout
    val view: View

    init {
        val page = activity.column()
        path = activity.label("/", 13f, Palette.muted)
        page.addView(path)
        page.row(
            activity.button("↑ Naik") { if (current != root) open(current.parentFile ?: root) },
            activity.button("+ Baru") { create() },
            activity.button("Unggah", Palette.green) {
                if (writable()) activity.startActivityForResult(
                    Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),
                    UPLOAD,
                )
            },
        )
        list = activity.column().apply { setPadding(0, activity.dp(8), 0, 0) }
        page.addView(ScrollView(activity).apply { addView(list) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        view = page
    }

    fun refresh() {
        val server = Software.selected(activity).dir(activity)
        if (server != root || !current.isDirectory) {
            root = server
            current = server
        }
        open(current)
    }

    private fun open(folder: File) {
        current = folder
        path.text = "/" + if (folder == root) "" else folder.relativeTo(root).path
        list.removeAllViews()
        val files = folder.listFiles().orEmpty().sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
        if (files.isEmpty()) list.addView(activity.label("Folder kosong", color = Palette.muted))
        files.take(500).forEach { file ->
            val size = if (file.isDirectory) "folder" else "%.1f KB".format(file.length() / 1e3)
            val item = activity.label("${if (file.isDirectory) "📁" else "📄"}  ${file.name}\n$size").apply {
                gravity = Gravity.CENTER_VERTICAL
                background = activity.shape(Palette.card, 10)
                setPadding(activity.dp(12), activity.dp(8), activity.dp(12), activity.dp(8))
                setOnClickListener { if (file.isDirectory) open(file) else actions(file) }
                setOnLongClickListener {
                    actions(file)
                    true
                }
            }
            list.addView(item, LinearLayout.LayoutParams(MATCH_PARENT, -2).apply { bottomMargin = activity.dp(6) })
        }
        if (files.size > 500) list.addView(activity.label("... ${files.size - 500} lainnya", color = Palette.muted))
    }

    private fun writable(): Boolean {
        if (Server.state == Server.State.STOPPED) return true
        toast("Stop server dulu untuk mengubah file")
        return false
    }

    private fun actions(file: File) {
        val options = mutableListOf<Pair<String, () -> Unit>>()
        if (file.isFile) {
            options += "Edit teks" to { edit(file) }
            options += "Simpan ke HP" to { export(file) }
            if (file.extension.lowercase() in setOf("zip", "mcpack", "mcaddon", "mcworld")) {
                options += "Ekstrak di sini" to { extract(file) }
            }
        }
        options += "Ganti nama" to {
            if (writable()) ask("Ganti nama", file.name) { name ->
                check(file.renameTo(child(file.parentFile!!, name))) { "Gagal ganti nama" }
            }
        }
        options += "Hapus" to {
            if (writable()) AlertDialog.Builder(activity)
                .setTitle("Hapus ${file.name}?")
                .setMessage("Tidak bisa dikembalikan.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Hapus") { _, _ ->
                    Archive.delete(file)
                    open(current)
                }
                .show()
        }
        AlertDialog.Builder(activity)
            .setTitle(file.name)
            .setItems(options.map { it.first }.toTypedArray()) { _, i -> options[i].second() }
            .show()
    }

    private fun child(folder: File, name: String): File {
        check(name.isNotBlank() && '/' !in name && name != "." && name != "..") { "Nama tidak valid" }
        val file = File(folder, name)
        check(!file.exists()) { "$name sudah ada" }
        return file
    }

    private fun create() {
        if (!writable()) return
        AlertDialog.Builder(activity)
            .setItems(arrayOf("Folder baru", "File baru")) { _, i ->
                ask(if (i == 0) "Nama folder" else "Nama file", "") { name ->
                    val file = child(current.apply { mkdirs() }, name)
                    check(if (i == 0) file.mkdir() else file.createNewFile()) { "Gagal membuat" }
                }
            }
            .show()
    }

    private fun ask(title: String, value: String, run: (String) -> Unit) {
        val input = EditText(activity).apply {
            setSingleLine()
            setText(value)
        }
        AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(input)
            .setNegativeButton("Batal", null)
            .setPositiveButton("OK") { _, _ ->
                runCatching { run(input.text.toString().trim()) }.onFailure { toast(it.message ?: "Gagal") }
                open(current)
            }
            .show()
    }

    private fun edit(file: File) {
        if (file.length() > 200_000) return toast("File terlalu besar untuk diedit")
        val bytes = file.readBytes()
        if (bytes.contains(0)) return toast("Ini bukan file teks")
        val input = EditText(activity).apply {
            setText(String(bytes))
            textSize = 12f
            typeface = android.graphics.Typeface.MONOSPACE
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        AlertDialog.Builder(activity)
            .setTitle(file.name)
            .setView(ScrollView(activity).apply { addView(input) })
            .setNegativeButton("Tutup", null)
            .setPositiveButton("Simpan") { _, _ ->
                if (writable()) runCatching { file.writeText(input.text.toString()) }
                    .onFailure { toast(it.message ?: "Gagal") }
            }
            .show()
    }

    private fun extract(file: File) {
        if (!writable()) return
        val target = File(file.parentFile, file.nameWithoutExtension)
        if (target.exists()) return toast("Folder ${target.name} sudah ada")
        background("Diekstrak ke ${target.name}") { Archive.unzip(file.inputStream(), target) }
    }

    private fun export(file: File) {
        exporting = file
        activity.startActivityForResult(
            Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, file.name),
            SAVE,
        )
    }

    fun result(requestCode: Int, uri: Uri) {
        val resolver = activity.contentResolver
        if (requestCode == SAVE) {
            val file = exporting ?: return
            background("Disimpan") {
                resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            }
        } else if (requestCode == UPLOAD && writable()) {
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
                ?.replace('/', '_') ?: "file"
            val folder = current
            background("$name diunggah") {
                folder.mkdirs()
                val target = child(folder, name)
                resolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
            }
        }
    }

    private fun background(success: String, work: () -> Unit) {
        Thread {
            val result = runCatching(work)
            activity.runOnUiThread {
                if (!activity.isDestroyed) {
                    toast(result.fold({ success }, { it.message ?: "Gagal" }))
                    open(current)
                }
            }
        }.start()
    }

    private fun toast(message: String) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()

    companion object {
        const val UPLOAD = 20
        const val SAVE = 21
    }
}
