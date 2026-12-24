package com.srbrowser.app.data

import android.content.Context
import com.srbrowser.app.logic.UrlUtils

class SettingsManager(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var homepage: String
        get() = prefs.getString("homepage", "") ?: ""
        set(v) = prefs.edit().putString("homepage", v).apply()
    var searchUrl: String
        get() = prefs.getString("search", UrlUtils.GOOGLE) ?: UrlUtils.GOOGLE
        set(v) = prefs.edit().putString("search", v).apply()
    var desktopMode: Boolean
        get() = prefs.getBoolean("desktop", true)
        set(v) = prefs.edit().putBoolean("desktop", v).apply()
    /** "system", "light" or "dark" */
    var theme: String
        get() = prefs.getString("theme", "system") ?: "system"
        set(v) = prefs.edit().putString("theme", v).apply()
    var httpsOnly: Boolean
        get() = prefs.getBoolean("httpsOnly", false)
        set(v) = prefs.edit().putBoolean("httpsOnly", v).apply()
    var saveHistory: Boolean
        get() = prefs.getBoolean("saveHistory", true)
        set(v) = prefs.edit().putBoolean("saveHistory", v).apply()
    var restoreTabs: Boolean
        get() = prefs.getBoolean("restoreTabs", true)
        set(v) = prefs.edit().putBoolean("restoreTabs", v).apply()

    /** Per-site override of desktop mode; null means "follow the global setting". */
    fun siteDesktop(host: String): Boolean? =
        if (prefs.contains("site:$host")) prefs.getBoolean("site:$host", true) else null

    fun setSiteDesktop(host: String, value: Boolean?) {
        val e = prefs.edit()
        if (value == null) e.remove("site:$host") else e.putBoolean("site:$host", value)
        e.apply()
    }

    fun clearSiteSettings() {
        val e = prefs.edit()
        prefs.all.keys.filter { it.startsWith("site:") }.forEach { e.remove(it) }
        e.apply()
    }

    fun iconFor(host: String): String? = prefs.getString("icon:$host", null)
    fun setIcon(host: String, url: String) = prefs.edit().putString("icon:$host", url).apply()
}
