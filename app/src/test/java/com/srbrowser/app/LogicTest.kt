package com.srbrowser.app

import com.srbrowser.app.logic.ImportException
import com.srbrowser.app.logic.UrlMatcher
import com.srbrowser.app.logic.UrlUtils
import com.srbrowser.app.logic.UserScriptParser
import com.srbrowser.app.logic.ZipReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LogicTest {
    private fun zip(vararg names: String): ByteArrayInputStream {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            names.forEach { z.putNextEntry(ZipEntry(it)); z.write("{}".toByteArray()); z.closeEntry() }
        }
        return ByteArrayInputStream(out.toByteArray())
    }

    @Test fun addressBar() {
        assertEquals("https://example.com", UrlUtils.resolve("example.com"))
        assertEquals("http://a.b/c", UrlUtils.resolve("http://a.b/c"))
        assertEquals("https://192.168.0.1:8080/x", UrlUtils.resolve("192.168.0.1:8080/x"))
        assertEquals("https://www.google.com/search?q=hello+world", UrlUtils.resolve("hello world"))
        assertTrue(UrlUtils.resolve("javascript:alert(1)").startsWith("https://www.google.com/search"))
    }

    @Test fun matching() {
        val p = listOf("*://*.example.com/*")
        assertTrue(UrlMatcher.matches("https://example.com/", p))
        assertTrue(UrlMatcher.matches("https://m.example.com/a?b=1", p))
        assertFalse(UrlMatcher.matches("https://evil.com/?u=.example.com/", p))
        assertFalse(UrlMatcher.matches("https://notexample.com/", p))
        assertFalse(UrlMatcher.matches("moz-extension://abc/x", listOf("<all_urls>")))
        assertTrue(UrlMatcher.matches("https://site.org/page", listOf("https://site.org/*")))
        assertTrue(UrlMatcher.matches("https://site.org/page", listOf("/site\\.org/")))
    }

    @Test fun userScriptHeader() {
        val source = """
            // ==UserScript==
            // @name Test
            // @match https://example.com/*
            // @exclude https://example.com/private*
            // @run-at document-start
            // @grant none
            // ==/UserScript==
            alert(1)
        """.trimIndent()
        val meta = UserScriptParser.parse(source, "x.js")
        assertEquals("Test", meta.name)
        assertEquals(listOf("https://example.com/*"), meta.matches)
        assertEquals("document_start", meta.runAt)
        assertTrue(meta.grants.isEmpty())
    }

    @Test fun zipSafety() {
        assertThrows(ImportException::class.java) { ZipReader.read(zip("../evil.js")) }
        assertThrows(ImportException::class.java) { ZipReader.read(ByteArrayInputStream("nope".toByteArray())) }
        assertEquals("ext/", ZipReader.manifestPrefix(ZipReader.read(zip("ext/manifest.json", "ext/a.js"))))
        assertThrows(ImportException::class.java) { ZipReader.manifestPrefix(ZipReader.read(zip("a.js"))) }
    }
}
