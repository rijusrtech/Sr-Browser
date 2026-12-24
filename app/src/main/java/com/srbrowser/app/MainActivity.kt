package com.srbrowser.app

import android.app.AlertDialog
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Toast
import com.srbrowser.app.data.BookmarkManager
import com.srbrowser.app.data.DownloadManager
import com.srbrowser.app.data.HistoryManager
import com.srbrowser.app.data.SettingsManager
import com.srbrowser.app.engine.BrowserEngineManager
import com.srbrowser.app.engine.ExtensionManager
import com.srbrowser.app.engine.Tab
import com.srbrowser.app.engine.TabManager
import com.srbrowser.app.logic.UrlUtils
import com.srbrowser.app.ui.*
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.BasicSelectionActionDelegate
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse

class MainActivity : ThemedActivity() {
    private lateinit var settings: SettingsManager
    private lateinit var tabs: TabManager
    private lateinit var extensions: ExtensionManager
    private lateinit var prompts: Prompts
    private lateinit var address: EditText
    private lateinit var progress: ProgressBar
    private lateinit var geckoView: GeckoView
    private lateinit var home: View
    private lateinit var tabButton: android.widget.Button
    private lateinit var toolbars: List<View>
    private var fullScreen = false
    private var appliedTheme = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsManager(this)
        appliedTheme = settings.theme
        try {
            extensions = BrowserEngineManager.extensions(this)
        } catch (e: Throwable) {
            setContentView(label("ব্রাউজার ইঞ্জিন চালু করা যায়নি:\n${e.message}").apply { setPadding(48, 96, 48, 48) })
            return
        }
        prompts = Prompts(this)
        tabs = TabManager(applicationContext)
        tabs.bind = ::bind
        buildUi()
        tabs.restore()
        if (tabs.tabs.isEmpty()) tabs.add(settings.homepage)
        show(tabs.index)
        handleIntent(intent)
    }

    // ---------- layout ----------

    private fun buildUi() {
        val root = column().apply { setBackgroundColor(getColor(R.color.background)) }

        address = field("Google-এ খুঁজুন বা ঠিকানা লিখুন").apply {
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_GO
            setSelectAllOnFocus(true)
            setOnEditorActionListener { v, _, _ -> open(v.text.toString()); true }
        }
        val top = row().apply {
            addView(address, LinearLayout.LayoutParams(0, -2, 1f))
            addView(textButton("⟳", "রিফ্রেশ") {
                val t = tabs.current
                if (t.progress < 100) t.session?.stop() else t.session?.reload()
            })
            addView(textButton("＋", "নতুন ট্যাব") { newTab() })
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)

        geckoView = GeckoView(this)
        home = buildHome()
        val content = FrameLayout(this).apply {
            addView(geckoView)
            addView(home)
        }

        tabButton = textButton("1", "ট্যাব তালিকা") { showTabs() }
        val bottom = row().apply {
            fun slot(v: View) = addView(v, LinearLayout.LayoutParams(0, dp(48), 1f))
            slot(textButton("◀", "পিছনে") { tabs.current.session?.goBack() })
            slot(textButton("▶", "সামনে") { tabs.current.session?.goForward() })
            slot(textButton("⌂", "হোম") { goHome() })
            slot(tabButton)
            slot(textButton("☰", "মেনু") { showMenu() })
        }
        toolbars = listOf(top, progress, bottom)

        root.addView(top)
        root.addView(progress, LinearLayout.LayoutParams(-1, dp(3)))
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(bottom)
        fitSystemBars(root)
        setContentView(root)
    }

    private fun buildHome(): View {
        val search = field("Google Search").apply {
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setBackgroundResource(R.drawable.search_bg)
            setPadding(dp(20), dp(14), dp(20), dp(14))
            setOnEditorActionListener { v, _, _ -> open(v.text.toString()); v.text = ""; true }
        }
        val box = column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(32), dp(24), dp(24))
            addView(ImageView(context).apply {
                setImageResource(R.drawable.sr_logo)
                adjustViewBounds = true
                contentDescription = getString(R.string.app_name)
            }, LinearLayout.LayoutParams(dp(160), dp(160)))
            addView(label(getString(R.string.app_name), 24f).apply { setPadding(0, dp(12), 0, dp(20)) })
            addView(search, LinearLayout.LayoutParams(-1, -2))
        }
        val shortcuts = listOf<Pair<String, () -> Unit>>(
            "🧩 এক্সটেনশন" to { library("extensions") },
            "★ বুকমার্ক" to { library("bookmarks") },
            "⬇ ডাউনলোড" to { library("downloads") },
            "🕘 হিস্টরি" to { library("history") },
            "📜 স্ক্রিপ্ট" to { library("scripts") },
            "⚙ সেটিংস" to { startActivity(Intent(this, SettingsActivity::class.java)) },
        )
        shortcuts.chunked(3).forEach { group ->
            box.addView(row().apply {
                group.forEach { (name, action) ->
                    addView(textButton(name, onClick = action), LinearLayout.LayoutParams(0, dp(56), 1f))
                }
            }, LinearLayout.LayoutParams(-1, -2))
        }
        return ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(getColor(R.color.background))
            addView(box)
        }
    }

    // ---------- tabs ----------

    private fun show(i: Int) {
        tabs.tabs.getOrNull(tabs.index)?.session?.let {
            BrowserEngineManager.runtime(this).webExtensionController.setTabActive(it, false)
        }
        geckoView.releaseSession()
        tabs.select(i)
        val tab = tabs.current
        if (tab.url.isNotEmpty() || tab.session != null) attach(tab)
        refresh()
    }

    private fun attach(tab: Tab, attempt: Int = 0) {
        // A session the engine asked for must not be opened by the app.
        if (tab.awaitingEngine) {
            if (tab.session?.isOpen == true) {
                tab.awaitingEngine = false
            } else {
                if (attempt < 100) geckoView.postDelayed({ if (isCurrent(tab)) attach(tab, attempt + 1) }, 50)
                return
            }
        }
        val session = tabs.ensureOpen(tab)
        geckoView.releaseSession()
        geckoView.setSession(session)
        session.setActive(true)
        BrowserEngineManager.runtime(this).webExtensionController.setTabActive(session, true)
    }

    private fun newTab(url: String = settings.homepage) {
        tabs.add(url)
        show(tabs.tabs.lastIndex)
    }

    private fun open(text: String) {
        val url = UrlUtils.resolve(text, settings.searchUrl)
        if (url.isEmpty()) return
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(address.windowToken, 0)
        address.clearFocus()
        val tab = tabs.current
        val wasOpen = tab.session?.isOpen == true
        tab.url = url
        tab.state = null
        val session = tabs.ensureOpen(tab)
        tabs.applyMode(session, tabs.desktopFor(url))
        // A newly opened session already loads tab.url.
        if (wasOpen) session.loadUri(url)
        attach(tab)
        refresh()
    }

    private fun goHome() {
        if (settings.homepage.isNotEmpty()) return open(settings.homepage)
        val tab = tabs.current
        geckoView.releaseSession()
        tab.session?.close()
        tab.session = null
        tab.url = ""; tab.title = ""; tab.state = null
        tab.canGoBack = false; tab.canGoForward = false; tab.progress = 100
        refresh()
    }

    private fun refresh() {
        val tab = tabs.current
        home.visibility = if (tab.url.isEmpty() || tab.url == "about:blank") View.VISIBLE else View.GONE
        if (!address.hasFocus()) address.setText(if (tab.url == "about:blank") "" else tab.url)
        progress.progress = tab.progress
        progress.visibility = if (tab.progress < 100) View.VISIBLE else View.INVISIBLE
        tabButton.text = "▢ ${tabs.tabs.size}"
    }

    private fun showTabs() {
        val dialog = Dialog(this, android.R.style.Theme_DeviceDefault_DayNight)
        val list = column().apply { setBackgroundColor(getColor(R.color.background)) }
        list.addView(textButton("＋ নতুন ট্যাব") { dialog.dismiss(); newTab() })
        tabs.tabs.forEachIndexed { i, tab ->
            val icon = ImageView(this)
            loadIcon(tab.url, icon)
            list.addView(row().apply {
                setPadding(dp(12), dp(6), dp(4), dp(6))
                addView(icon, LinearLayout.LayoutParams(dp(24), dp(24)))
                addView(label((if (i == tabs.index) "● " else "") + tab.title.ifBlank { tab.url.ifBlank { "হোম" } }).apply {
                    maxLines = 2
                    setPadding(dp(12), dp(10), 0, dp(10))
                    setOnClickListener { dialog.dismiss(); show(i) }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(textButton("✕", "ট্যাব বন্ধ করুন") {
                    geckoView.releaseSession()
                    tabs.close(i)
                    dialog.dismiss()
                    show(tabs.index)
                    showTabs()
                })
            })
        }
        val root = ScrollView(this).apply { addView(list) }
        fitSystemBars(root)
        dialog.setContentView(root)
        dialog.show()
    }

    private fun loadIcon(pageUrl: String, target: ImageView) {
        val icon = settings.iconFor(UrlUtils.hostOf(pageUrl)) ?: return
        GeckoWebExecutor(BrowserEngineManager.runtime(this)).fetch(WebRequest(icon)).accept({ response ->
            val body = response?.body ?: return@accept
            Thread {
                val drawable = runCatching { body.use { BitmapDrawable.createFromStream(it, "icon") } }.getOrNull()
                if (drawable != null) target.post { target.setImageDrawable(drawable) }
            }.start()
        }, { })
    }

    // ---------- session delegates ----------

    private fun isCurrent(tab: Tab) = tabs.tabs.getOrNull(tabs.index) === tab

    private fun bind(tab: Tab, session: GeckoSession) {
        session.selectionActionDelegate = BasicSelectionActionDelegate(this)
        session.promptDelegate = prompts

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession, url: String?,
                perms: List<GeckoSession.PermissionDelegate.ContentPermission>, hasUserGesture: Boolean,
            ) {
                tab.url = url ?: ""
                if (isCurrent(tab)) refresh()
            }
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) { tab.canGoBack = canGoBack }
            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) { tab.canGoForward = canGoForward }

            override fun onLoadRequest(
                session: GeckoSession, request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny>? {
                // Per-site mode: switch the user agent and load again with it.
                if (request.uri.startsWith("http") && tabs.applyMode(session, tabs.desktopFor(request.uri))) {
                    session.loadUri(request.uri)
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                return null
            }

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
                val created = tabs.addForEngine()
                tabs.current.url = uri
                // The engine opens the session after we return it, then we attach it to the view.
                geckoView.post { show(tabs.index) }
                return GeckoResult.fromValue(created)
            }

            override fun onLoadError(session: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String> {
                val reason = when (error.category) {
                    WebRequestError.ERROR_CATEGORY_NETWORK -> "ইন্টারনেট সংযোগ পরীক্ষা করুন"
                    WebRequestError.ERROR_CATEGORY_SECURITY -> "সাইটের নিরাপত্তা সার্টিফিকেটে সমস্যা"
                    WebRequestError.ERROR_CATEGORY_URI -> "ঠিকানাটি সঠিক নয়"
                    WebRequestError.ERROR_CATEGORY_SAFEBROWSING -> "সাইটটি ক্ষতিকর হিসেবে চিহ্নিত"
                    else -> "পেজটি লোড করা যায়নি"
                }
                val html = "<meta name=viewport content='width=device-width'>" +
                    "<body style='font-family:sans-serif;padding:32px'><h2>$reason</h2><p>কোড: ${error.code}</p>"
                return GeckoResult.fromValue("data:text/html;charset=utf-8," + android.net.Uri.encode(html))
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) { update(5) }
            override fun onProgressChange(session: GeckoSession, progress: Int) { update(progress) }
            override fun onPageStop(session: GeckoSession, success: Boolean) {
                update(100)
                if (success && settings.saveHistory) HistoryManager(applicationContext).add(tab.title, tab.url)
            }
            override fun onSessionStateChange(session: GeckoSession, sessionState: GeckoSession.SessionState) {
                tab.state = sessionState
            }
            private fun update(value: Int) {
                tab.progress = value
                if (isCurrent(tab)) refresh()
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) { tab.title = title ?: "" }
            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                confirm("ডাউনলোড করবেন?", response.uri.take(300)) {
                    DownloadManager(applicationContext).save(response)
                }
            }
            override fun onContextMenu(
                session: GeckoSession, screenX: Int, screenY: Int,
                element: GeckoSession.ContentDelegate.ContextElement,
            ) {
                val items = mutableListOf<Pair<String, () -> Unit>>()
                element.linkUri?.let { link ->
                    items.add("নতুন ট্যাবে খুলুন" to { newTab(link) })
                    items.add("লিংক কপি" to { copy(link) })
                    items.add("লিংক ডাউনলোড" to { fetchAndSave(link) })
                }
                val image = element.srcUri
                if (image != null && element.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE) {
                    items.add("ছবি ডাউনলোড" to { fetchAndSave(image) })
                }
                if (items.isNotEmpty()) choose((element.linkUri ?: image ?: "").take(80), items)
            }
            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) { setFullScreen(fullScreen) }
            override fun onCrash(session: GeckoSession) { recover(tab) }
            override fun onKill(session: GeckoSession) { recover(tab) }
        }
    }

    private fun recover(tab: Tab) {
        if (isCurrent(tab)) geckoView.releaseSession()
        tab.session?.close()
        tab.session = null
        tab.progress = 100
        if (isCurrent(tab) && !isFinishing) {
            attach(tab)
            Toast.makeText(this, "ট্যাবটি আবার চালু করা হয়েছে", Toast.LENGTH_SHORT).show()
        }
    }

    private fun fetchAndSave(url: String) {
        GeckoWebExecutor(BrowserEngineManager.runtime(this)).fetch(WebRequest(url)).accept(
            { response -> response?.let { DownloadManager(applicationContext).save(it) } },
            { e -> message("ডাউনলোড ব্যর্থ", e?.message ?: url) },
        )
    }

    private fun copy(text: String) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("URL", text))
    }

    private fun setFullScreen(on: Boolean) {
        fullScreen = on
        toolbars.forEach { it.visibility = if (on) View.GONE else View.VISIBLE }
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            if (on) View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY else 0
    }

    // ---------- menu ----------

    private fun library(mode: String) {
        startActivityForResult(
            Intent(this, LibraryActivity::class.java).putExtra(LibraryActivity.MODE, mode), REQUEST_LIBRARY
        )
    }

    private fun showMenu() {
        val tab = tabs.current
        val host = UrlUtils.hostOf(tab.url)
        val items = mutableListOf<Pair<String, () -> Unit>>()
        if (tab.url.startsWith("http")) {
            items.add("★ বুকমার্ক যোগ করুন" to {
                BookmarkManager(this).add(tab.title, tab.url)
                Toast.makeText(this, "বুকমার্ক হয়েছে", Toast.LENGTH_SHORT).show()
            })
            val desktop = tabs.desktopFor(tab.url)
            items.add((if (desktop) "📱 এই সাইটে মোবাইল মোড" else "🖥 এই সাইটে ডেস্কটপ মোড") to {
                settings.setSiteDesktop(host, !desktop)
                applyModeAndReload()
            })
            items.add("URL কপি" to { copy(tab.url) })
            items.add("শেয়ার" to {
                startActivity(Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tab.url), null
                ))
            })
        }
        items.add((if (settings.desktopMode) "🖥 ডেস্কটপ মোড: চালু" else "🖥 ডেস্কটপ মোড: বন্ধ") to {
            settings.desktopMode = !settings.desktopMode
            if (host.isNotEmpty()) settings.setSiteDesktop(host, null)
            applyModeAndReload()
        })
        extensions.actions.values.forEach { (name, action) -> items.add("🧩 $name" to { action.click() }) }
        items.add("🧩 এক্সটেনশন" to { library("extensions") })
        items.add("📜 Userscripts ও CSS" to { library("scripts") })
        items.add("★ বুকমার্ক" to { library("bookmarks") })
        items.add("🕘 হিস্টরি" to { library("history") })
        items.add("⬇ ডাউনলোড" to { library("downloads") })
        items.add("⚙ সেটিংস" to { startActivity(Intent(this, SettingsActivity::class.java)) })
        choose("SR Browser", items)
    }

    private fun applyModeAndReload() {
        val tab = tabs.current
        val session = tab.session ?: return
        if (tabs.applyMode(session, tabs.desktopFor(tab.url))) session.reload()
    }

    private fun showPopup(popup: GeckoSession) {
        val view = GeckoView(this)
        view.setSession(popup)
        val frame = FrameLayout(this).apply { addView(view, FrameLayout.LayoutParams(-1, dp(480))) }
        AlertDialog.Builder(this).setView(frame).setPositiveButton("বন্ধ", null)
            .setOnDismissListener { view.releaseSession(); popup.close() }.show()
    }

    // ---------- lifecycle ----------

    override fun onResume() {
        super.onResume()
        if (!::tabs.isInitialized) return
        if (appliedTheme != settings.theme) return recreate()
        extensions.activity = java.lang.ref.WeakReference(this)
        extensions.openTab = { url ->
            if (url == null) {
                val session = tabs.addForEngine()
                geckoView.post { show(tabs.index) }
                session
            } else {
                newTab(url)
                null
            }
        }
        extensions.showPopup = ::showPopup
        applyModeAndReload()
    }

    override fun onStop() {
        super.onStop()
        if (::tabs.isInitialized) tabs.save()
    }

    override fun onDestroy() {
        if (::tabs.isInitialized) {
            extensions.openTab = null
            extensions.showPopup = null
            geckoView.releaseSession()
            tabs.tabs.forEach { it.session?.close() }
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (::tabs.isInitialized) handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        val url = intent.data?.toString() ?: return
        if (intent.action == Intent.ACTION_VIEW && url.startsWith("http")) {
            newTab(url)
            intent.data = null
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == Prompts.REQUEST_FILE) prompts.onFileResult(data)
        if (requestCode == REQUEST_LIBRARY && resultCode == RESULT_OK) {
            data?.getStringExtra(LibraryActivity.URL)?.let { open(it) }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && ::tabs.isInitialized) {
            val tab = tabs.current
            if (fullScreen) { tab.session?.exitFullScreen(); return true }
            if (tab.canGoBack) { tab.session?.goBack(); return true }
            if (tabs.tabs.size > 1) {
                geckoView.releaseSession()
                tabs.close(tabs.index)
                show(tabs.index)
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    companion object { private const val REQUEST_LIBRARY = 7 }
}
