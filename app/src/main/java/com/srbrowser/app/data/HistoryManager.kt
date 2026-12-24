package com.srbrowser.app.data

import android.content.ContentValues
import android.content.Context

class HistoryManager(context: Context) {
    private val db = BrowserDatabase.get(context)

    fun add(title: String, url: String) {
        if (!url.startsWith("http")) return
        db.insert("history", ContentValues().apply {
            put("title", title.ifBlank { url }); put("url", url); put("time", System.currentTimeMillis())
        })
    }

    fun search(text: String): List<Visit> {
        val like = "%$text%"
        return db.query(
            "SELECT id,title,url,time FROM history WHERE title LIKE ? OR url LIKE ? ORDER BY time DESC LIMIT 500",
            like, like,
        ) { Visit(it.getLong(0), it.getString(1), it.getString(2), it.getLong(3)) }
    }

    fun remove(id: Long) = db.delete("history", id)
    fun clear() = db.delete("history")
}
