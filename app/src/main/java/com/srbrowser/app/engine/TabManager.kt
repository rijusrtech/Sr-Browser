package com.srbrowser.app.engine

import android.content.ContentValues
import android.content.Context
import com.srbrowser.app.data.BrowserDatabase
import com.srbrowser.app.data.SavedTab
import com.srbrowser.app.data.SettingsManager
import com.srbrowser.app.logic.UrlUtils
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings

class Tab(var url: String = "", var title: String = "", var state: GeckoSession.SessionState? = null) {
    var session: GeckoSession? = null
    var progress = 100
    var canGoBack = false
    var canGoForward = false
    var lastUsed = 0L
    /** True while the engine still has to open this session itself (window.open, tabs.create). */
    var awaitingEngine = false
}

class TabManager(private val context: Context) {
    private val settings = SettingsManager(context)
    private val db = BrowserDatabase.get(context)
    val tabs = ArrayList<Tab>()
    var index = 0
        private set
    val current: Tab get() = tabs[index]

    /** Sets up delegates on a new session. Provided by the activity. */
    var bind: (Tab, GeckoSession) -> Unit = { _, _ -> }

    fun desktopFor(url: String): Boolean = settings.siteDesktop(UrlUtils.hostOf(url)) ?: settings.desktopMode

    /** Applies the user-agent and viewport together. Returns true if something changed. */
    fun applyMode(session: GeckoSession, desktop: Boolean): Boolean {
        val ua = if (desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        if (session.settings.userAgentMode == ua) return false
        session.settings.setUserAgentMode(ua)
        session.settings.setViewportMode(
            if (desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        )
        return true
    }

    private fun newSession(tab: Tab): GeckoSession {
        val session = GeckoSession()
        applyMode(session, desktopFor(tab.url))
        tab.session = session
        bind(tab, session)
        return session
    }

    /** Opens the session on demand, so restored background tabs cost almost no memory. */
    fun ensureOpen(tab: Tab): GeckoSession {
        tab.session?.let { if (it.isOpen) return it }
        val session = tab.session ?: newSession(tab)
        session.open(BrowserEngineManager.runtime(context))
        val state = tab.state
        if (state != null) session.restoreState(state) else if (tab.url.isNotEmpty()) session.loadUri(tab.url)
        return session
    }

    fun add(url: String = ""): Tab {
        val tab = Tab(url = url)
        tabs.add(tab)
        index = tabs.lastIndex
        return tab
    }

    /** For window.open and tabs.create: the engine wants a session that is not opened yet. */
    fun addForEngine(): GeckoSession {
        val tab = add()
        tab.awaitingEngine = true
        return newSession(tab)
    }

    fun select(i: Int) {
        index = i.coerceIn(0, tabs.lastIndex)
        current.lastUsed = System.currentTimeMillis()
        trim()
    }

    fun close(i: Int) {
        tabs.removeAt(i).session?.close()
        if (tabs.isEmpty()) add()
        if (i < index) index--
        index = index.coerceIn(0, tabs.lastIndex)
    }

    /** Keep at most MAX_LIVE engine sessions; older ones keep only their saved state. */
    private fun trim() {
        val live = tabs.filter { it !== current && it.session?.isOpen == true && it.state != null }
            .sortedByDescending { it.lastUsed }
        live.drop(MAX_LIVE - 1).forEach { it.session?.close(); it.session = null }
    }

    fun save() {
        val w = db.writableDatabase
        w.beginTransaction()
        try {
            w.delete("tabs", null, null)
            tabs.forEachIndexed { i, t ->
                w.insert("tabs", null, ContentValues().apply {
                    put("pos", i); put("url", t.url); put("title", t.title)
                    put("state", t.state?.toString()); put("selected", if (i == index) 1 else 0)
                })
            }
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
        }
    }

    fun restore() {
        if (!settings.restoreTabs) return
        val saved = db.query("SELECT url,title,state,selected FROM tabs ORDER BY pos") {
            SavedTab(it.getString(0), it.getString(1), it.getString(2), it.getInt(3) == 1)
        }
        saved.forEachIndexed { i, s ->
            tabs.add(Tab(s.url, s.title, s.state?.let { GeckoSession.SessionState.fromString(it) }))
            if (s.selected) index = i
        }
    }

    companion object { private const val MAX_LIVE = 4 }
}
