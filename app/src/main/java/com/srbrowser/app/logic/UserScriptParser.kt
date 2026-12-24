package com.srbrowser.app.logic

data class ScriptMeta(
    val name: String,
    val version: String,
    val matches: List<String>,
    val excludes: List<String>,
    val runAt: String,
    val grants: List<String>,
    val requires: List<String>,
)

object UserScriptParser {
    fun hasHeader(source: String) = source.contains("==UserScript==") && source.contains("==/UserScript==")

    fun parse(source: String, fallbackName: String): ScriptMeta {
        val values = mutableMapOf<String, MutableList<String>>()
        var inside = false
        val line = Regex("^\\s*//\\s*@([\\w:-]+)\\s*(.*)$")
        for (l in source.lineSequence()) {
            if (l.contains("==/UserScript==")) break
            if (l.contains("==UserScript==")) { inside = true; continue }
            if (!inside) continue
            val m = line.find(l) ?: continue
            values.getOrPut(m.groupValues[1]) { mutableListOf() }.add(m.groupValues[2].trim())
        }
        val runAt = when (values["run-at"]?.firstOrNull()) {
            "document-start" -> "document_start"
            "document-end" -> "document_end"
            else -> "document_idle"
        }
        return ScriptMeta(
            name = values["name"]?.firstOrNull()?.ifBlank { null } ?: fallbackName,
            version = values["version"]?.firstOrNull() ?: "1.0",
            matches = values["match"].orEmpty() + values["include"].orEmpty(),
            excludes = values["exclude"].orEmpty() + values["exclude-match"].orEmpty(),
            runAt = runAt,
            grants = values["grant"].orEmpty().filter { it != "none" },
            requires = values["require"].orEmpty(),
        )
    }
}
