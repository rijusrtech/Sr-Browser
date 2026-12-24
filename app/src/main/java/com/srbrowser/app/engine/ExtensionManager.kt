package com.srbrowser.app.engine

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.net.Uri
import android.util.Log
import com.srbrowser.app.data.SettingsManager
import com.srbrowser.app.data.UserScriptManager
import com.srbrowser.app.logic.ImportException
import com.srbrowser.app.logic.UrlUtils
import com.srbrowser.app.logic.ZipReader
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import java.io.ByteArrayInputStream
import java.io.File
import java.lang.ref.WeakReference

/** Engine extensions (signed packages), the bundled helper, and the unsigned "compatibility mode". */
class ExtensionManager(private val context: Context, private val runtime: GeckoRuntime) {
    private val controller get() = runtime.webExtensionController
    private val scripts = UserScriptManager(context)
    private val settings = SettingsManager(context)

    /** The activity used to show the permission prompt. */
    var activity = WeakReference<Activity>(null)
    var openTab: ((String?) -> GeckoSession?)? = null
    var showPopup: ((GeckoSession) -> Unit)? = null
    val actions = LinkedHashMap<String, Pair<String, WebExtension.Action>>()

    init {
        controller.setPromptDelegate(object : WebExtensionController.PromptDelegate {
            override fun onInstallPromptRequest(
                extension: WebExtension, permissions: Array<String>,
                origins: Array<String>, dataCollectionPermissions: Array<String>,
            ): GeckoResult<WebExtension.PermissionPromptResponse> {
                val result = GeckoResult<WebExtension.PermissionPromptResponse>()
                fun answer(ok: Boolean) { result.complete(WebExtension.PermissionPromptResponse(ok, false, false)) }
                val screen = activity.get()
                if (screen == null || screen.isFinishing) {
                    answer(false)
                } else {
                    val list = (permissions.toList() + origins.toList()).joinToString("\n• ")
                    AlertDialog.Builder(screen)
                        .setTitle("${extension.metaData.name ?: extension.id} ইনস্টল করবেন?")
                        .setMessage("চাওয়া অনুমতি:\n• ${list.ifEmpty { "কোনোটি নয়" }}")
                        .setPositiveButton("অনুমতি দিন") { _, _ -> answer(true) }
                        .setNegativeButton("বাতিল") { _, _ -> answer(false) }
                        .setOnCancelListener { answer(false) }
                        .show()
                }
                return result
            }
        })
        installHelper()
        list { it.forEach(::attach) }
    }

    private fun installHelper() {
        controller.ensureBuiltIn("resource://android/assets/sr-helper/", HELPER_ID).accept({ helper ->
            helper?.setMessageDelegate(object : WebExtension.MessageDelegate {
                override fun onMessage(
                    nativeApp: String, message: Any, sender: WebExtension.MessageSender,
                ): GeckoResult<Any>? {
                    val json = message as? JSONObject ?: return null
                    val url = json.optString("url")
                    return when (json.optString("type")) {
                        "match" -> GeckoResult.fromValue(JSONObject().put("items", scripts.itemsFor(url)) as Any)
                        "icon" -> {
                            val icon = json.optString("icon")
                            if (icon.startsWith("http")) settings.setIcon(UrlUtils.hostOf(url), icon)
                            GeckoResult.fromValue(JSONObject() as Any)
                        }
                        else -> null
                    }
                }
            }, "browser")
        }, { e -> Log.e("SRBrowser", "helper install failed", e) })
    }

    fun list(done: (List<WebExtension>) -> Unit) {
        controller.list().accept(
            { all -> done(all.orEmpty().filter { it.id != HELPER_ID }) },
            { done(emptyList()) },
        )
    }

    private fun attach(extension: WebExtension) {
        val label = extension.metaData.name ?: extension.id
        extension.setActionDelegate(object : WebExtension.ActionDelegate {
            override fun onBrowserAction(e: WebExtension, session: GeckoSession?, action: WebExtension.Action) {
                if (session == null) actions[e.id] = label to action
            }
            override fun onPageAction(e: WebExtension, session: GeckoSession?, action: WebExtension.Action) {
                if (session == null) actions[e.id] = label to action
            }
            override fun onTogglePopup(e: WebExtension, action: WebExtension.Action) = popup()
            override fun onOpenPopup(e: WebExtension, action: WebExtension.Action) = popup()
        })
        extension.setTabDelegate(object : WebExtension.TabDelegate {
            override fun onNewTab(
                source: WebExtension, createDetails: WebExtension.CreateTabDetails,
            ): GeckoResult<GeckoSession>? = openTab?.invoke(null)?.let { GeckoResult.fromValue(it) }

            override fun onOpenOptionsPage(source: WebExtension) {
                source.metaData.optionsPageUrl?.let { openTab?.invoke(it) }
            }
        })
    }

    private fun popup(): GeckoResult<GeckoSession>? {
        val show = showPopup ?: return null
        val session = GeckoSession()
        session.open(runtime)
        show(session)
        return GeckoResult.fromValue(session)
    }

    fun setEnabled(extension: WebExtension, enabled: Boolean, done: () -> Unit) {
        val source = WebExtensionController.EnableSource.USER
        val result = if (enabled) controller.enable(extension, source) else controller.disable(extension, source)
        if (!enabled) actions.remove(extension.id)
        result.accept({ it?.let(::attach); done() }, { done() })
    }

    fun uninstall(extension: WebExtension, done: () -> Unit) {
        actions.remove(extension.id)
        controller.uninstall(extension).accept({ done() }, { done() })
    }

    /** Reads an extension ZIP/XPI, validates it, then asks the engine to install it unchanged. */
    fun importPackage(bytes: ByteArray, done: (String) -> Unit) {
        val files: Map<String, ByteArray>
        val prefix: String
        val manifest: JSONObject
        try {
            files = ZipReader.read(ByteArrayInputStream(bytes))
            prefix = ZipReader.manifestPrefix(files)
            manifest = JSONObject(String(files.getValue("${prefix}manifest.json")))
            validate(manifest)
        } catch (e: ImportException) {
            return done(e.message ?: "ফাইল পড়া যায়নি")
        } catch (e: Exception) {
            return done("manifest.json সঠিক JSON নয়: ${e.message}")
        }
        val signed = files.keys.any { it.startsWith("META-INF/") && it.endsWith(".rsa") }
        if (!signed || prefix.isNotEmpty()) return done(offerCompat(files, prefix, manifest))

        val file = File(context.cacheDir, "import.xpi")
        file.writeBytes(bytes)
        controller.install(Uri.fromFile(file).toString()).accept({ installed ->
            file.delete()
            installed?.let(::attach)
            done("ইনস্টল হয়েছে: ${installed?.metaData?.name}")
        }, { error ->
            file.delete()
            val code = (error as? WebExtension.InstallException)?.code
            done(
                when (code) {
                    WebExtension.InstallException.ErrorCodes.ERROR_SIGNEDSTATE_REQUIRED ->
                        offerCompat(files, prefix, manifest)
                    WebExtension.InstallException.ErrorCodes.ERROR_USER_CANCELED -> "ইনস্টল বাতিল হয়েছে"
                    WebExtension.InstallException.ErrorCodes.ERROR_INCOMPATIBLE -> "এই এক্সটেনশন এই ইঞ্জিনের সাথে মেলে না"
                    WebExtension.InstallException.ErrorCodes.ERROR_CORRUPT_FILE -> "ফাইলটি নষ্ট"
                    else -> "ইঞ্জিন ইনস্টল করতে পারেনি (কোড $code)"
                }
            )
        })
    }

    private fun validate(m: JSONObject) {
        if (m.optInt("manifest_version") !in 2..3) throw ImportException("manifest_version অবশ্যই ২ বা ৩ হতে হবে")
        if (m.optString("name").isBlank() || m.optString("version").isBlank()) {
            throw ImportException("manifest.json-এ name অথবা version নেই")
        }
    }

    /** Unsigned package: keep only content_scripts (JS and CSS). No background, popup or chrome.* APIs. */
    private fun offerCompat(files: Map<String, ByteArray>, prefix: String, manifest: JSONObject): String {
        val blocks = manifest.optJSONArray("content_scripts")
            ?: return "প্যাকেজটি সাইন করা নয় এবং এতে content_scripts নেই, তাই চালানো সম্ভব নয়"
        val parts = JSONArray()
        val allMatches = LinkedHashSet<String>()
        for (i in 0 until blocks.length()) {
            val block = blocks.getJSONObject(i)
            val matches = block.optJSONArray("matches") ?: continue
            for (j in 0 until matches.length()) allMatches.add(matches.getString(j))
            for (kind in listOf("css", "js")) {
                val names = block.optJSONArray(kind) ?: continue
                val code = StringBuilder()
                for (j in 0 until names.length()) {
                    val name = prefix + names.getString(j).removePrefix("/")
                    val data = files[name] ?: return "manifest-এ উল্লেখ করা ফাইল নেই: ${names.getString(j)}"
                    code.append(String(data)).append('\n')
                }
                if (kind == "js") code.append(";void 0;")
                parts.put(
                    JSONObject().put("kind", kind).put("code", code.toString())
                        .put("runAt", block.optString("run_at", "document_idle"))
                        .put("matches", matches)
                        .put("excludes", block.optJSONArray("exclude_matches") ?: JSONArray())
                )
            }
        }
        if (parts.length() == 0) return "চালানোর মতো কোনো content script পাওয়া যায়নি"
        val requested = manifest.optJSONArray("permissions")?.let { p -> List(p.length()) { p.optString(it) } }
        scripts.add(
            manifest.getString("name"), manifest.getString("version"), "compat", parts.toString(),
            allMatches.toList(), emptyList(), "document_idle",
            "সামঞ্জস্য মোড: শুধু content script/CSS চলবে। background, popup, storage ও chrome.* API চলবে না।\n" +
                "manifest-এর অনুমতি: ${requested?.joinToString() ?: "নেই"}",
        )
        return "সাইন না করা প্যাকেজ: সামঞ্জস্য মোডে যোগ হয়েছে (বন্ধ অবস্থায়)। " +
            "Userscripts তালিকায় গিয়ে সাইট অনুমতি দিন।"
    }

    companion object {
        const val HELPER_ID = "helper@srbrowser.app"
    }
}
