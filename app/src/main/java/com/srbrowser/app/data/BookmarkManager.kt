package com.srbrowser.app.data

import android.content.ContentValues
import android.content.Context

class BookmarkManager(context: Context) {
    private val db = BrowserDatabase.get(context)

    fun all(): List<Bookmark> = db.query("SELECT id,title,url,folder FROM bookmarks ORDER BY folder,title") {
        Bookmark(it.getLong(0), it.getString(1), it.getString(2), it.getString(3))
    }

    private fun values(title: String, url: String, folder: String) = ContentValues().apply {
        put("title", title); put("url", url); put("folder", folder)
    }

    fun add(title: String, url: String, folder: String = "") {
        db.insert("bookmarks", values(title.ifBlank { url }, url, folder))
    }

    fun edit(id: Long, title: String, url: String, folder: String) = db.update("bookmarks", id, values(title, url, folder))
    fun remove(id: Long) = db.delete("bookmarks", id)
}
