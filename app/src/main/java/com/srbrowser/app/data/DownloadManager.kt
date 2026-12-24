package com.srbrowser.app.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.widget.Toast
import org.mozilla.geckoview.WebResponse
import java.util.concurrent.Executors

/** Saves GeckoView responses into the public Downloads folder through MediaStore (Android 10+). */
class DownloadManager(context: Context) {
    private val app = context.applicationContext
    private val db = BrowserDatabase.get(app)

    fun all(): List<Download> = db.query(
        "SELECT id,name,mime,uri,size,done,status,source FROM downloads ORDER BY id DESC"
    ) {
        Download(
            it.getLong(0), it.getString(1), it.getString(2), it.getString(3),
            it.getLong(4), it.getLong(5), it.getString(6), it.getString(7),
        )
    }

    private fun toast(text: String) = Handler(Looper.getMainLooper()).post {
        Toast.makeText(app, text, Toast.LENGTH_SHORT).show()
    }

    private fun header(r: WebResponse, name: String) =
        r.headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

    fun save(response: WebResponse) {
        val body = response.body ?: return run { toast("ডাউনলোড করার মতো ডেটা পাওয়া যায়নি") }
        val disposition = header(response, "content-disposition")
        val type = header(response, "content-type")?.substringBefore(';')?.trim()
        val name = URLUtil.guessFileName(response.uri, disposition, type)
        val mime = type
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', ""))
            ?: "application/octet-stream"
        val size = header(response, "content-length")?.toLongOrNull() ?: -1L
        toast("ডাউনলোড শুরু: $name")
        pool.execute {
            var id = -1L
            var uri: Uri? = null
            try {
                uri = app.contentResolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, name)
                        put(MediaStore.Downloads.MIME_TYPE, mime)
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    },
                ) ?: error("ফাইল তৈরি করা যায়নি")
                id = db.insert("downloads", ContentValues().apply {
                    put("name", name); put("mime", mime); put("uri", uri.toString()); put("size", size)
                    put("done", 0L); put("status", RUNNING); put("source", response.uri)
                })
                var done = 0L
                var lastSaved = 0L
                app.contentResolver.openOutputStream(uri)!!.use { out ->
                    body.use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            if (id in cancelled) error("বাতিল করা হয়েছে")
                            out.write(buffer, 0, n)
                            done += n
                            if (done - lastSaved > 512 * 1024) {
                                lastSaved = done
                                db.update("downloads", id, ContentValues().apply { put("done", done) })
                            }
                        }
                    }
                }
                if (size > 0 && done < size && header(response, "content-encoding") == null) error("অসম্পূর্ণ ফাইল")
                app.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
                db.update("downloads", id, ContentValues().apply { put("done", done); put("status", COMPLETE) })
                toast("ডাউনলোড সম্পন্ন: $name")
            } catch (e: Exception) {
                uri?.let { runCatching { app.contentResolver.delete(it, null, null) } }
                if (id >= 0) db.update("downloads", id, ContentValues().apply { put("status", FAILED) })
                toast("ডাউনলোড ব্যর্থ: ${e.message}")
            }
        }
    }

    fun remove(d: Download) {
        cancelled.add(d.id)
        runCatching { app.contentResolver.delete(Uri.parse(d.uri), null, null) }
        db.delete("downloads", d.id)
    }

    companion object {
        const val RUNNING = "চলছে"
        const val COMPLETE = "সম্পন্ন"
        const val FAILED = "ব্যর্থ"
        private val pool = Executors.newFixedThreadPool(3)
        private val cancelled: MutableSet<Long> = java.util.Collections.synchronizedSet(mutableSetOf())

        /** Anything still "running" after a fresh process start was interrupted. */
        fun markInterrupted(context: Context) {
            BrowserDatabase.get(context).writableDatabase.execSQL(
                "UPDATE downloads SET status=? WHERE status=?", arrayOf(FAILED, RUNNING)
            )
        }
    }
}
