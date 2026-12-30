package com.nxg.openclawproot.assistant

import android.content.Context

/** Language of the screens and notifications. Commands and answers are Turkish: the voice models know nothing else. */
object Language {
    private const val PREFS = "assistant_language"
    private const val CODE = "code"
    private val known = setOf("tr", "en")

    fun of(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(CODE, null) ?: "tr"

    fun set(context: Context, code: String) {
        if (code !in known) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(CODE, code).commit()
        AssistantEngine.refreshLanguage(context)
        VoiceService.renameNotice()
    }

    fun text(context: Context, turkish: String, english: String) = if (of(context) == "en") english else turkish
}
