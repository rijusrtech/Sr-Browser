package com.srbrowser.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.Configuration
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.srbrowser.app.R
import com.srbrowser.app.data.SettingsManager

/** Every activity extends this so the chosen theme (light, dark, system) applies everywhere. */
open class ThemedActivity : Activity() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        val theme = SettingsManager(base).theme
        if (theme == "system") return
        val config = Configuration(base.resources.configuration)
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            if (theme == "dark") Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        applyOverrideConfiguration(config)
    }

    /** Android 15+ draws edge to edge; pad the root so bars do not cover content. */
    fun fitSystemBars(root: View) {
        root.setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION")
            v.setPadding(
                insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                insets.systemWindowInsetRight, insets.systemWindowInsetBottom,
            )
            insets
        }
    }
}

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
fun Context.row() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun Context.label(text: String, size: Float = 16f) = TextView(this).apply {
    this.text = text
    textSize = size
    setTextColor(getColor(R.color.text))
}

fun Context.textButton(text: String, description: String = text, onClick: () -> Unit) =
    Button(this, null, android.R.attr.borderlessButtonStyle).apply {
        this.text = text
        contentDescription = description
        isAllCaps = false
        setTextColor(getColor(R.color.accent))
        minWidth = dp(44)
        minimumWidth = dp(44)
        setPadding(dp(8), 0, dp(8), 0)
        setOnClickListener { onClick() }
    }

fun Context.field(hintText: String, value: String = "", multiline: Boolean = false) = EditText(this).apply {
    hint = hintText
    inputType = InputType.TYPE_CLASS_TEXT or
        if (multiline) InputType.TYPE_TEXT_FLAG_MULTI_LINE else InputType.TYPE_TEXT_VARIATION_URI
    setText(value)
}

fun Activity.message(title: String, text: String) {
    AlertDialog.Builder(this).setTitle(title).setMessage(text).setPositiveButton("ঠিক আছে", null).show()
}

fun Activity.confirm(title: String, text: String, ok: () -> Unit) {
    AlertDialog.Builder(this).setTitle(title).setMessage(text)
        .setPositiveButton("হ্যাঁ") { _, _ -> ok() }.setNegativeButton("না", null).show()
}

fun Activity.choose(title: String, items: List<Pair<String, () -> Unit>>) {
    AlertDialog.Builder(this).setTitle(title)
        .setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second() }.show()
}
