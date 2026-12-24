package com.srbrowser.app.engine

import android.content.Context
import com.srbrowser.app.data.DownloadManager
import com.srbrowser.app.data.SettingsManager
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings

/** One GeckoRuntime per process. */
object BrowserEngineManager {
    private var runtime: GeckoRuntime? = null
    private var extensions: ExtensionManager? = null

    fun runtime(context: Context): GeckoRuntime = runtime ?: run {
        val app = context.applicationContext
        DownloadManager.markInterrupted(app)
        val created = GeckoRuntime.create(app, GeckoRuntimeSettings.Builder().consoleOutput(false).build())
        runtime = created
        apply(app)
        created
    }

    fun extensions(context: Context): ExtensionManager =
        extensions ?: ExtensionManager(context.applicationContext, runtime(context)).also { extensions = it }

    fun apply(context: Context) {
        val s = SettingsManager(context)
        val settings = runtime?.settings ?: return
        settings.setPreferredColorScheme(
            when (s.theme) {
                "dark" -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
                "light" -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
                else -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
            }
        )
        settings.setAllowInsecureConnections(
            if (s.httpsOnly) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.ALLOW_ALL
        )
    }
}
