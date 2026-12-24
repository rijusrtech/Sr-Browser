package com.srbrowser.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.widget.EditText
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate

/** JavaScript dialogs, <select> lists and file uploads. */
class Prompts(private val activity: Activity) : PromptDelegate {
    private var pendingFile: Pair<PromptDelegate.FilePrompt, GeckoResult<PromptDelegate.PromptResponse>>? = null

    private fun ask(
        build: (AlertDialog.Builder, (PromptDelegate.PromptResponse) -> Unit) -> Unit,
        dismiss: () -> PromptDelegate.PromptResponse,
    ): GeckoResult<PromptDelegate.PromptResponse> {
        val result = GeckoResult<PromptDelegate.PromptResponse>()
        var answered = false
        val answer = { r: PromptDelegate.PromptResponse -> answered = true; result.complete(r) }
        val builder = AlertDialog.Builder(activity)
        build(builder, answer)
        builder.setOnDismissListener { if (!answered) answer(dismiss()) }.show()
        return result
    }

    override fun onAlertPrompt(session: GeckoSession, prompt: PromptDelegate.AlertPrompt) =
        ask({ b, answer ->
            b.setMessage(prompt.message).setPositiveButton("OK") { _, _ -> answer(prompt.dismiss()) }
        }, { prompt.dismiss() })

    override fun onButtonPrompt(session: GeckoSession, prompt: PromptDelegate.ButtonPrompt) =
        ask({ b, answer ->
            b.setMessage(prompt.message)
                .setPositiveButton("OK") { _, _ -> answer(prompt.confirm(PromptDelegate.ButtonPrompt.Type.POSITIVE)) }
                .setNegativeButton("Cancel") { _, _ -> answer(prompt.confirm(PromptDelegate.ButtonPrompt.Type.NEGATIVE)) }
        }, { prompt.dismiss() })

    override fun onTextPrompt(session: GeckoSession, prompt: PromptDelegate.TextPrompt) =
        ask({ b, answer ->
            val input = EditText(activity).apply { setText(prompt.defaultValue) }
            b.setMessage(prompt.message).setView(input)
                .setPositiveButton("OK") { _, _ -> answer(prompt.confirm(input.text.toString())) }
                .setNegativeButton("Cancel", null)
        }, { prompt.dismiss() })

    override fun onChoicePrompt(session: GeckoSession, prompt: PromptDelegate.ChoicePrompt) =
        ask({ b, answer ->
            val flat = prompt.choices.flatMap { c -> c.items?.toList() ?: listOf(c) }
                .filter { !it.separator && !it.disabled }
            val names = flat.map { it.label }.toTypedArray()
            if (prompt.type == PromptDelegate.ChoicePrompt.Type.MULTIPLE) {
                val checked = BooleanArray(flat.size) { flat[it].selected }
                b.setMultiChoiceItems(names, checked) { _, i, on -> checked[i] = on }
                    .setPositiveButton("OK") { _, _ ->
                        answer(prompt.confirm(flat.filterIndexed { i, _ -> checked[i] }.map { it.id }.toTypedArray()))
                    }
            } else {
                b.setItems(names) { _, i -> answer(prompt.confirm(flat[i].id)) }
            }
        }, { prompt.dismiss() })

    override fun onFilePrompt(
        session: GeckoSession, prompt: PromptDelegate.FilePrompt,
    ): GeckoResult<PromptDelegate.PromptResponse> {
        val result = GeckoResult<PromptDelegate.PromptResponse>()
        pendingFile?.let { it.second.complete(it.first.dismiss()) }
        pendingFile = prompt to result
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, prompt.type == PromptDelegate.FilePrompt.Type.MULTIPLE)
        activity.startActivityForResult(intent, REQUEST_FILE)
        return result
    }

    fun onFileResult(data: Intent?) {
        val (prompt, result) = pendingFile ?: return
        pendingFile = null
        val clip = data?.clipData
        val uris: List<Uri> = if (clip != null) List(clip.itemCount) { clip.getItemAt(it).uri }
        else listOfNotNull(data?.data)
        result.complete(
            when {
                uris.isEmpty() -> prompt.dismiss()
                prompt.type == PromptDelegate.FilePrompt.Type.MULTIPLE -> prompt.confirm(activity, uris.toTypedArray())
                else -> prompt.confirm(activity, uris[0])
            }
        )
    }

    companion object { const val REQUEST_FILE = 41 }
}
