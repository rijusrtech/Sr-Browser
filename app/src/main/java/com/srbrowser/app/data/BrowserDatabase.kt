package com.srbrowser.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class BrowserDatabase private constructor(context: Context) : SQLiteOpenHelper(context, "sr.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE bookmarks(id INTEGER PRIMARY KEY, title TEXT, url TEXT UNIQUE, folder TEXT)")
        db.execSQL("CREATE TABLE history(id INTEGER PRIMARY KEY, title TEXT, url TEXT, time INTEGER)")
        db.execSQL(
            "CREATE TABLE downloads(id INTEGER PRIMARY KEY, name TEXT, mime TEXT, uri TEXT, " +
                "size INTEGER, done INTEGER, status TEXT, source TEXT)"
        )
        db.execSQL(
            "CREATE TABLE scripts(id INTEGER PRIMARY KEY, name TEXT, version TEXT, kind TEXT, code TEXT, " +
                "matches TEXT, excludes TEXT, sites TEXT, runAt TEXT, enabled INTEGER, permissions TEXT)"
        )
        db.execSQL("CREATE TABLE tabs(pos INTEGER PRIMARY KEY, url TEXT, title TEXT, state TEXT, selected INTEGER)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun <T> query(sql: String, vararg args: String, map: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, args).use { c ->
            val list = ArrayList<T>()
            while (c.moveToNext()) list.add(map(c))
            list
        }

    fun insert(table: String, values: ContentValues): Long =
        writableDatabase.insertWithOnConflict(table, null, values, SQLiteDatabase.CONFLICT_REPLACE)

    fun update(table: String, id: Long, values: ContentValues) {
        writableDatabase.update(table, values, "id=?", arrayOf(id.toString()))
    }

    fun delete(table: String, id: Long? = null) {
        writableDatabase.delete(table, if (id == null) null else "id=?", id?.let { arrayOf(it.toString()) })
    }

    companion object {
        @Volatile private var instance: BrowserDatabase? = null
        fun get(context: Context): BrowserDatabase = instance ?: synchronized(this) {
            instance ?: BrowserDatabase(context.applicationContext).also { instance = it }
        }
    }
}
