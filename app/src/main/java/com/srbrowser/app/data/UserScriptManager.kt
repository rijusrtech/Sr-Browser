package com.srbrowser.app.data

import android.content.ContentValues
import android.content.Context
import com.srbrowser.app.logic.UrlMatcher
import com.srbrowser.app.logic.UserScriptParser
import org.json.JSONArray
import org.json.JSONObject

class UserScriptManager(context: Context) {
    private val db = BrowserDatabase.get(context)

    private fun lines(s: String) = s.split('\n').map { it.trim() }.filter { it.isNotEmpty() }

    fun all(): List<Script> = db.query(
        "SELECT id,name,version,kind,code,matches,excludes,sites,runAt,enabled,permissions FROM scripts ORDER BY name"
    ) {
        Script(
            it.getLong(0), it.getString(1), it.getString(2), it.getString(3), it.getString(4),
            lines(it.getString(5)), lines(it.getString(6)), lines(it.getString(7)),
            it.getString(8), it.getInt(9) == 1, it.getString(10),
        )
    }

    /** New entries are always disabled with no allowed sites until the user approves them. */
    fun add(
        name: String, version: String, kind: String, code: String, matches: List<String>,
        excludes: List<String>, runAt: String, permissions: String,
    ): Long = db.insert("scripts", ContentValues().apply {
        put("name", name); put("version", version); put("kind", kind); put("code", code)
        put("matches", matches.joinToString("\n")); put("excludes", excludes.joinToString("\n"))
        put("sites", ""); put("runAt", runAt); put("enabled", 0); put("permissions", permissions)
    })

    fun addUserScript(source: String, fileName: String): Long {
        val m = UserScriptParser.parse(source, fileName)
        val notes = buildList {
            if (m.grants.isNotEmpty()) add("GM API সমর্থিত নয় (GM_addStyle ও GM_info ছাড়া): ${m.grants.joinToString()}")
            if (m.requires.isNotEmpty()) add("@require সমর্থিত নয়: ${m.requires.joinToString()}")
        }.joinToString("\n")
        return add(m.name, m.version, "js", source, m.matches, m.excludes, m.runAt, notes)
    }

    fun get(id: Long) = all().firstOrNull { it.id == id }

    fun setEnabled(id: Long, enabled: Boolean) =
        db.update("scripts", id, ContentValues().apply { put("enabled", if (enabled) 1 else 0) })

    fun allow(id: Long, sites: List<String>) = db.update("scripts", id, ContentValues().apply {
        put("sites", sites.joinToString("\n")); put("enabled", if (sites.isEmpty()) 0 else 1)
    })

    fun remove(id: Long) = db.delete("scripts", id)

    /** Code to run for a page. A script runs only if its own rules AND the user's allowed sites match. */
    fun itemsFor(url: String): JSONArray {
        val out = JSONArray()
        for (s in all()) {
            if (!s.enabled || !UrlMatcher.matches(url, s.sites)) continue
            if (s.matches.isNotEmpty() && !UrlMatcher.matches(url, s.matches)) continue
            if (UrlMatcher.matches(url, s.excludes)) continue
            if (s.kind == "compat") {
                val parts = JSONArray(s.code)
                for (i in 0 until parts.length()) {
                    val p = parts.getJSONObject(i)
                    val match = strings(p.optJSONArray("matches"))
                    if (!UrlMatcher.matches(url, match)) continue
                    if (UrlMatcher.matches(url, strings(p.optJSONArray("excludes")))) continue
                    out.put(item(p.getString("kind"), p.getString("code"), p.getString("runAt"), s.name))
                }
            } else {
                val code = if (s.kind == "js") wrap(s) else s.code
                out.put(item(s.kind, code, s.runAt, s.name))
            }
        }
        return out
    }

    private fun item(kind: String, code: String, runAt: String, name: String) =
        JSONObject().put("kind", kind).put("code", code).put("runAt", runAt).put("name", name)

    private fun strings(a: JSONArray?) = if (a == null) emptyList() else List(a.length()) { a.getString(it) }

    private fun wrap(s: Script): String {
        val info = JSONObject().put("script", JSONObject().put("name", s.name).put("version", s.version))
        return "(function(){const GM_info=$info;" +
            "const GM_addStyle=(c)=>{const e=document.createElement('style');e.textContent=c;" +
            "(document.head||document.documentElement).appendChild(e);return e;};" +
            "const unsafeWindow=window.wrappedJSObject||window;\n" +
            "try{\n${s.code}\n}catch(e){console.error('SR userscript',GM_info.script.name,e);}})();void 0;"
    }
}
