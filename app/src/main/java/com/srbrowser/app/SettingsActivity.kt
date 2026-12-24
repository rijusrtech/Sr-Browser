package com.srbrowser.app

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast
import com.srbrowser.app.data.HistoryManager
import com.srbrowser.app.data.SettingsManager
import com.srbrowser.app.engine.BrowserEngineManager
import com.srbrowser.app.logic.UrlUtils
import com.srbrowser.app.ui.*
import org.mozilla.geckoview.StorageController

class SettingsActivity : ThemedActivity() {
    private lateinit var settings: SettingsManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsManager(this)
        val box = column().apply { setPadding(dp(16), dp(8), dp(16), dp(24)) }
        box.addView(row().apply {
            addView(textButton("←", "ফিরে যান") { finish() })
            addView(label("সেটিংস", 20f))
        })

        heading(box, "সাধারণ")
        entry(box, "হোমপেজ") {
            val input = field("খালি রাখলে SR হোম", settings.homepage)
            AlertDialog.Builder(this).setTitle("হোমপেজ").setView(input)
                .setPositiveButton("সেভ") { _, _ ->
                    val text = input.text.toString().trim()
                    settings.homepage = if (text.isEmpty()) "" else UrlUtils.resolve(text, settings.searchUrl)
                }.setNegativeButton("বাতিল", null).show()
        }
        entry(box, "সার্চ ইঞ্জিন") {
            choose("সার্চ ইঞ্জিন", listOf(
                "Google" to { settings.searchUrl = UrlUtils.GOOGLE },
                "Bing" to { settings.searchUrl = "https://www.bing.com/search?q=%s" },
                "DuckDuckGo" to { settings.searchUrl = "https://duckduckgo.com/?q=%s" },
            ))
        }
        toggle(box, "ডেস্কটপ মোড (বন্ধ করলে মোবাইল মোড)", settings.desktopMode) { settings.desktopMode = it }
        entry(box, "থিম") {
            fun set(value: String) { settings.theme = value; BrowserEngineManager.apply(this); recreate() }
            choose("থিম", listOf("অটোমেটিক" to { set("system") }, "লাইট" to { set("light") }, "ডার্ক" to { set("dark") }))
        }
        toggle(box, "আগের ট্যাব ফিরিয়ে আনুন", settings.restoreTabs) { settings.restoreTabs = it }

        heading(box, "ম্যানেজ")
        listOf(
            "এক্সটেনশন" to "extensions", "Userscripts" to "scripts", "ডাউনলোড" to "downloads",
            "বুকমার্ক" to "bookmarks", "হিস্টরি" to "history",
        ).forEach { (name, mode) ->
            entry(box, name) {
                startActivity(Intent(this, LibraryActivity::class.java).putExtra(LibraryActivity.MODE, mode))
            }
        }

        heading(box, "প্রাইভেসি")
        toggle(box, "হিস্টরি সংরক্ষণ", settings.saveHistory) { settings.saveHistory = it }
        toggle(box, "শুধু HTTPS সংযোগ", settings.httpsOnly) { settings.httpsOnly = it; BrowserEngineManager.apply(this) }
        entry(box, "ব্রাউজিং ডেটা মুছুন") {
            confirm("ডেটা মুছবেন?", "হিস্টরি, কুকি, ক্যাশ, সাইট ডেটা ও সাইটভিত্তিক সেটিং মুছে যাবে।") {
                HistoryManager(this).clear()
                settings.clearSiteSettings()
                BrowserEngineManager.runtime(this).storageController
                    .clearData(StorageController.ClearFlags.ALL)
                    .accept(
                        { Toast.makeText(this, "মোছা হয়েছে", Toast.LENGTH_SHORT).show() },
                        { e -> message("ব্যর্থ", e?.message ?: "") },
                    )
            }
        }

        heading(box, "সম্পর্কে")
        entry(box, "About SR Browser") {
            message(
                "SR Browser ${packageManager.getPackageInfo(packageName, 0).versionName}",
                "Mozilla GeckoView ইঞ্জিনে তৈরি। নিজস্ব কোনো ট্র্যাকিং বা অ্যানালিটিক্স নেই।",
            )
        }
        val root = ScrollView(this).apply { setBackgroundColor(getColor(R.color.background)); addView(box) }
        fitSystemBars(root)
        setContentView(root)
    }

    private fun heading(box: LinearLayout, text: String) {
        box.addView(label(text, 14f).apply { setTextColor(getColor(R.color.accent)); setPadding(0, dp(20), 0, dp(4)) })
    }

    private fun entry(box: LinearLayout, text: String, onClick: () -> Unit) {
        box.addView(label(text).apply { setPadding(0, dp(14), 0, dp(14)); setOnClickListener { onClick() } })
    }

    private fun toggle(box: LinearLayout, text: String, value: Boolean, set: (Boolean) -> Unit) {
        box.addView(Switch(this).apply {
            this.text = text
            textSize = 16f
            setTextColor(getColor(R.color.text))
            isChecked = value
            setPadding(0, dp(14), 0, dp(14))
            setOnCheckedChangeListener { _, on -> set(on) }
        }, LinearLayout.LayoutParams(-1, -2))
    }
}
