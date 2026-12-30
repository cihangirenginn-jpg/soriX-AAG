package com.nxg.openclawproot.assistant

/**
 * Sees our name in the unfinished hearing, once per sentence. That hearing often changes its mind,
 * so the name has to stay for a moment. Pure Kotlin.
 */
class NameWatch {
    private var seen = 0

    fun heard(partial: String): Boolean {
        if (CommandParser.afterWakeWord(partial.replace("[unk]", " ").trim()) == null) { seen = 0; return false }
        return ++seen == STAYS
    }

    private companion object {
        /** Pieces of 0.2 s. */
        const val STAYS = 2
    }
}
