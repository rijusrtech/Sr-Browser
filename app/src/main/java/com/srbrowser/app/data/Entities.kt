package com.srbrowser.app.data

data class Bookmark(val id: Long, val title: String, val url: String, val folder: String)
data class Visit(val id: Long, val title: String, val url: String, val time: Long)
data class Download(
    val id: Long, val name: String, val mime: String, val uri: String,
    val size: Long, val done: Long, val status: String, val source: String,
)

/** kind: "js", "css" or "compat" (content scripts taken from an unsigned extension package). */
data class Script(
    val id: Long, val name: String, val version: String, val kind: String, val code: String,
    val matches: List<String>, val excludes: List<String>, val sites: List<String>,
    val runAt: String, val enabled: Boolean, val permissions: String,
)

data class SavedTab(val url: String, val title: String, val state: String?, val selected: Boolean)
