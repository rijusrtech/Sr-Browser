package com.srbrowser.app

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import com.srbrowser.app.data.*
import com.srbrowser.app.engine.BrowserEngineManager
import com.srbrowser.app.engine.ExtensionManager
import com.srbrowser.app.logic.UrlMatcher
import com.srbrowser.app.logic.UserScriptParser
import com.srbrowser.app.ui.*
import org.json.JSONObject
import org.mozilla.geckoview.WebExtension
import java.text.DateFormat
import java.util.Date

/** One screen for bookmarks, history, downloads, extensions and userscripts. */
class LibraryActivity : ThemedActivity() {
    private lateinit var mode: String
    private lateinit var list: LinearLayout
    private lateinit var extensions: ExtensionManager
    private val scripts by lazy { UserScriptManager(this) }
    private val handler = Handler(Looper.getMainLooper())
    private var query = ""
    private val ticker = Runnable { if (mode == "downloads") reload() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = intent.getStringExtra(MODE) ?: "bookmarks"
        extensions = BrowserEngineManager.extensions(this)
        val root = column().apply { setBackgroundColor(getColor(R.color.background)) }
        val title = mapOf(
            "bookmarks" to "বুকমার্ক", "history" to "হিস্টরি", "downloads" to "ডাউনলোড",
            "extensions" to "এক্সটেনশন", "scripts" to "Userscripts ও CSS",
        )[mode]
        root.addView(row().apply {
            addView(textButton("←", "ফিরে যান") { finish() })
            addView(label(title ?: "", 20f), LinearLayout.LayoutParams(0, -2, 1f))
            if (mode == "extensions" || mode == "scripts") addView(textButton("＋ ইমপোর্ট") { pickFile() })
            if (mode == "history") addView(textButton("সব মুছুন") {
                confirm("হিস্টরি", "সব হিস্টরি মুছবেন?") { HistoryManager(this@LibraryActivity).clear(); reload() }
            })
        })
        if (mode == "history") {
            root.addView(field("হিস্টরি খুঁজুন").apply {
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                    override fun afterTextChanged(s: Editable?) { query = s.toString(); reload() }
                })
            })
        }
        list = column()
        root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        fitSystemBars(root)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        extensions.activity = java.lang.ref.WeakReference(this)
        reload()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    private fun openUrl(url: String) {
        setResult(RESULT_OK, Intent().putExtra(URL, url))
        finish()
    }

    private fun item(title: String, detail: String, onClick: () -> Unit) = column().apply {
        setPadding(dp(16), dp(10), dp(16), dp(10))
        addView(label(title).apply { maxLines = 2 })
        addView(label(detail, 12f).apply { alpha = 0.7f; maxLines = 3 })
        setOnClickListener { onClick() }
        list.addView(this)
    }

    private fun empty(text: String) {
        if (list.childCount == 0) list.addView(label(text).apply { setPadding(dp(24), dp(24), dp(24), dp(24)) })
    }

    private fun reload() {
        list.removeAllViews()
        when (mode) {
            "bookmarks" -> bookmarks()
            "history" -> history()
            "downloads" -> downloads()
            "extensions" -> extensionList()
            "scripts" -> { scripts.all().forEach(::scriptRow); empty("এখনো কিছু ইমপোর্ট করা হয়নি") }
        }
    }

    private fun bookmarks() {
        val manager = BookmarkManager(this)
        val settings = SettingsManager(this)
        manager.all().forEach { b ->
            val icon = settings.iconFor(com.srbrowser.app.logic.UrlUtils.hostOf(b.url))
            val folder = if (b.folder.isEmpty()) "" else "📁 ${b.folder} / "
            item(folder + b.title, b.url) {
                choose(b.title, listOf(
                    "খুলুন" to { openUrl(b.url) },
                    "সম্পাদনা" to { editBookmark(b) },
                    "মুছুন" to { manager.remove(b.id); reload() },
                ))
            }.also { view -> if (icon != null) loadIcon(icon, view) }
        }
        empty("কোনো বুকমার্ক নেই")
    }

    private fun loadIcon(url: String, parent: LinearLayout) {
        org.mozilla.geckoview.GeckoWebExecutor(BrowserEngineManager.runtime(this))
            .fetch(org.mozilla.geckoview.WebRequest(url)).accept({ response ->
                val body = response?.body ?: return@accept
                Thread {
                    val d = runCatching { body.use { android.graphics.drawable.Drawable.createFromStream(it, "i") } }.getOrNull()
                    if (d != null) parent.post {
                        parent.addView(ImageView(this).apply { setImageDrawable(d) }, 0, LinearLayout.LayoutParams(dp(24), dp(24)))
                    }
                }.start()
            }, { })
    }

    private fun editBookmark(b: Bookmark) {
        val title = field("নাম", b.title)
        val url = field("URL", b.url)
        val folder = field("ফোল্ডার (ঐচ্ছিক)", b.folder)
        val box = column().apply { setPadding(dp(20), 0, dp(20), 0); addView(title); addView(url); addView(folder) }
        AlertDialog.Builder(this).setTitle("বুকমার্ক সম্পাদনা").setView(box)
            .setPositiveButton("সেভ") { _, _ ->
                BookmarkManager(this).edit(b.id, title.text.toString(), url.text.toString(), folder.text.toString().trim())
                reload()
            }.setNegativeButton("বাতিল", null).show()
    }

    private fun history() {
        val manager = HistoryManager(this)
        val format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        manager.search(query).forEach { v ->
            item(v.title, "${format.format(Date(v.time))}\n${v.url}") {
                choose(v.title, listOf(
                    "খুলুন" to { openUrl(v.url) },
                    "মুছুন" to { manager.remove(v.id); reload() },
                ))
            }
        }
        empty("কোনো হিস্টরি নেই")
    }

    private fun size(bytes: Long) = android.text.format.Formatter.formatShortFileSize(this, bytes)

    private fun downloads() {
        val manager = DownloadManager(this)
        val all = manager.all()
        all.forEach { d ->
            val progress = when {
                d.status != DownloadManager.RUNNING -> size(d.done)
                d.size > 0 -> "${d.done * 100 / d.size}% (${size(d.done)} / ${size(d.size)})"
                else -> size(d.done)
            }
            item(d.name, "${d.status} · $progress") {
                val actions = mutableListOf<Pair<String, () -> Unit>>()
                if (d.status == DownloadManager.COMPLETE) {
                    actions.add("খুলুন" to { view(d, Intent.ACTION_VIEW) })
                    actions.add("শেয়ার" to { view(d, Intent.ACTION_SEND) })
                }
                if (d.status == DownloadManager.FAILED) actions.add("উৎস পেজ থেকে আবার চেষ্টা" to { openUrl(d.source) })
                actions.add("ফাইলসহ মুছুন" to { manager.remove(d); reload() })
                choose(d.name, actions)
            }
        }
        empty("কোনো ডাউনলোড নেই")
        handler.removeCallbacks(ticker)
        if (all.any { it.status == DownloadManager.RUNNING }) handler.postDelayed(ticker, 1000)
    }

    private fun view(d: Download, action: String) {
        val uri = Uri.parse(d.uri)
        val intent = Intent(action).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (action == Intent.ACTION_SEND) intent.setType(d.mime).putExtra(Intent.EXTRA_STREAM, uri)
        else intent.setDataAndType(uri, d.mime)
        try {
            startActivity(Intent.createChooser(intent, d.name))
        } catch (e: Exception) {
            message("খোলা যায়নি", e.message ?: "")
        }
    }

    // ---------- extensions ----------

    private fun extensionList() {
        extensions.list { installed ->
            list.removeAllViews()
            installed.forEach(::extensionRow)
            scripts.all().filter { it.kind == "compat" }.forEach(::scriptRow)
            empty("কোনো এক্সটেনশন নেই। সাইন করা .xpi/.zip ইমপোর্ট করুন।")
        }
    }

    private fun extensionRow(e: WebExtension) {
        val meta = e.metaData
        val icon = ImageView(this)
        meta.icon.getBitmap(96).accept({ icon.setImageBitmap(it) }, { })
        val toggle = Switch(this).apply {
            isChecked = meta.enabled
            setOnCheckedChangeListener { _, on -> extensions.setEnabled(e, on) { reload() } }
        }
        list.addView(row().apply {
            setPadding(dp(16), dp(10), dp(8), dp(10))
            addView(icon, LinearLayout.LayoutParams(dp(36), dp(36)))
            addView(column().apply {
                setPadding(dp(12), 0, 0, 0)
                addView(label(meta.name ?: e.id))
                addView(label("v${meta.version} · WebExtension · ${if (meta.enabled) "চালু" else "বন্ধ"}", 12f))
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(toggle)
        })
        list.addView(row().apply {
            addView(textButton("অনুমতি") {
                val all = meta.requiredPermissions.toList() + meta.requiredOrigins.toList()
                message("অনুমতি", all.joinToString("\n").ifEmpty { "কোনোটি নয়" })
            })
            addView(textButton("কনফিগার") {
                val page = meta.optionsPageUrl
                if (page == null) message("কনফিগার", "এই এক্সটেনশনের কোনো অপশন পেজ নেই") else openUrl(page)
            })
            addView(textButton("রিমুভ") {
                confirm("রিমুভ", "${meta.name} মুছবেন?") { extensions.uninstall(e) { reload() } }
            })
        })
    }

    // ---------- userscripts and CSS ----------

    private fun scriptRow(s: Script) {
        val type = when (s.kind) { "css" -> "CSS"; "js" -> "Userscript"; else -> "সামঞ্জস্য মোড" }
        val toggle = Switch(this).apply {
            isChecked = s.enabled
            setOnCheckedChangeListener { button, on ->
                if (on && s.sites.isEmpty()) {
                    button.isChecked = false
                    configureSites(s)
                } else {
                    scripts.setEnabled(s.id, on)
                }
            }
        }
        list.addView(row().apply {
            setPadding(dp(16), dp(10), dp(8), 0)
            addView(column().apply {
                addView(label(s.name))
                addView(label("v${s.version} · $type · ${s.sites.joinToString().ifEmpty { "অনুমতি দেওয়া হয়নি" }}", 12f))
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(toggle)
        })
        list.addView(row().apply {
            addView(textButton("সাইট অনুমতি") { configureSites(s) })
            addView(textButton("বিস্তারিত") {
                message(s.name, "চায়:\n${s.matches.joinToString("\n").ifEmpty { "(উল্লেখ নেই)" }}\n\n${s.permissions}\n\n" +
                    s.code.take(3000))
            })
            addView(textButton("রিমুভ") {
                confirm("রিমুভ", "${s.name} মুছবেন?") { scripts.remove(s.id); reload() }
            })
        })
    }

    private fun configureSites(s: Script) {
        val suggested = s.sites.ifEmpty { s.matches }.joinToString("\n")
        val input = field("যেমন: https://example.com/*", suggested, multiline = true)
        AlertDialog.Builder(this)
            .setTitle("কোন সাইটে চলবে? (প্রতি লাইনে একটি)")
            .setMessage("অনুমতি দেওয়া সাইটে এই কোড পেজের সব তথ্য দেখতে ও বদলাতে পারে। বিশ্বস্ত ফাইলই চালু করুন।")
            .setView(input)
            .setPositiveButton("অনুমতি দিন") { _, _ ->
                scripts.allow(s.id, input.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() })
                reload()
            }
            .setNegativeButton("বাতিল") { _, _ -> reload() }
            .show()
    }

    // ---------- import ----------

    private fun pickFile() {
        startActivityForResult(
            Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQUEST_IMPORT
        )
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (requestCode != REQUEST_IMPORT || resultCode != RESULT_OK) return
        try {
            val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "file"
            val bytes = contentResolver.openInputStream(uri)!!.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > 25 * 1024 * 1024) error("ফাইল ২৫ MB-এর বেশি")
                }
                out.toByteArray()
            }
            import(name, bytes)
        } catch (e: Exception) {
            message("ইমপোর্ট ব্যর্থ", e.message ?: "ফাইল পড়া যায়নি")
        }
    }

    private fun import(name: String, bytes: ByteArray) {
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext == "zip" || ext == "xpi") {
            extensions.importPackage(bytes) { result -> message("ইমপোর্ট", result); reload() }
            return
        }
        val text = String(bytes)
        when {
            ext == "js" -> preview(name, text) { scripts.addUserScript(text, name) }
            ext == "css" -> preview(name, text) {
                scripts.add(name, "1.0", "css", text, emptyList(), emptyList(), "document_start", "")
            }
            ext == "txt" && UserScriptParser.hasHeader(text) -> preview(name, text) { scripts.addUserScript(text, name) }
            ext == "json" || ext == "txt" -> importJson(text)
            else -> message("অসমর্থিত", "শুধু ZIP, XPI, JS, TXT, JSON ও CSS ইমপোর্ট করা যায়")
        }
    }

    /** Shows the content first. Importing still leaves the script disabled until sites are approved. */
    private fun preview(name: String, text: String, save: () -> Long) {
        AlertDialog.Builder(this).setTitle(name).setMessage(text.take(4000))
            .setPositiveButton("ইমপোর্ট") { _, _ ->
                val id = save()
                reload()
                scripts.get(id)?.let(::configureSites)
            }.setNegativeButton("বাতিল", null).show()
    }

    /** JSON is only ever read as data. Format: {"type":"sr-config","settings":{},"stylesheets":[],"userscriptSettings":[]} */
    private fun importJson(text: String) {
        val json = try {
            JSONObject(text)
        } catch (e: Exception) {
            return message("ভুল JSON", "${e.message}\n(TXT হলে ==UserScript== হেডার অথবা সঠিক কনফিগ লাগবে)")
        }
        if (json.has("manifest_version")) {
            return message(
                "Extension manifest: ${json.optString("name")} ${json.optString("version")}",
                "শুধু manifest.json দিয়ে এক্সটেনশন চলে না। সব ফাইলসহ ZIP ইমপোর্ট করুন।",
            )
        }
        if (json.optString("type") != "sr-config") {
            return message("অচেনা গঠন", "\"type\": \"sr-config\" পাওয়া যায়নি। README দেখুন।")
        }
        confirm("কনফিগ ইমপোর্ট", text.take(2000)) {
            try {
                json.optJSONObject("settings")?.let { s ->
                    val settings = SettingsManager(this)
                    if (s.has("desktopMode")) settings.desktopMode = s.getBoolean("desktopMode")
                    if (s.has("theme") && s.getString("theme") in listOf("system", "light", "dark")) {
                        settings.theme = s.getString("theme")
                    }
                    BrowserEngineManager.apply(this)
                }
                json.optJSONArray("stylesheets")?.let { a ->
                    for (i in 0 until a.length()) {
                        val s = a.getJSONObject(i)
                        val m = s.getJSONArray("matches")
                        scripts.add(
                            s.getString("name"), "1.0", "css", s.getString("css"),
                            List(m.length()) { m.getString(it) }, emptyList(), "document_start", "",
                        )
                    }
                }
                json.optJSONArray("userscriptSettings")?.let { a ->
                    for (i in 0 until a.length()) {
                        val s = a.getJSONObject(i)
                        val sites = s.getJSONArray("sites")
                        val list = List(sites.length()) { sites.getString(it) }
                        scripts.all().filter { it.name == s.getString("name") }.forEach { script ->
                            // A config file can narrow access but never grant sites the script did not ask for.
                            val safe = list.filter { site ->
                                script.matches.isEmpty() || site in script.matches ||
                                    UrlMatcher.matches(site.replace("*", "x"), script.matches)
                            }
                            scripts.allow(script.id, safe)
                        }
                    }
                }
                message("সম্পন্ন", "কনফিগ ইমপোর্ট হয়েছে")
                reload()
            } catch (e: Exception) {
                message("কনফিগে ভুল", e.message ?: "")
            }
        }
    }

    companion object {
        const val MODE = "mode"
        const val URL = "url"
        private const val REQUEST_IMPORT = 9
    }
}
