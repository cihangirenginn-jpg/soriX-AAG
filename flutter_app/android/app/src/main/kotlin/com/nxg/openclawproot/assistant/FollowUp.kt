package com.nxg.openclawproot.assistant

/**
 * How long the next command may come without the wake word. Opened by an answer of ours, held open
 * while we speak, and a sentence that began in time may be finished. All times are in milliseconds.
 */
class FollowUp {
    companion object {
        const val OPEN_MS = 15_000L
        /** A sentence needs a pause before the recogniser hands it over. */
        private const val FINISH_MS = 3_000L
        /** A television never pauses. It must not hold the window open for ever. */
        private const val MOST_MS = 8_000L

        private val ENDS = setOf("tamam", "tamamdir", "yeter", "yeterli", "bu kadar", "tamam yeter", "sus", "dur", "tamam dur", "dinleme", "beni dinleme")

        /** "Tamam": the user is done with us. */
        fun ends(text: String) = CommandParser.fold(text) in ENDS

        private val LEAVES = setOf("kapat", "kapa", "bunu kapat", "burayi kapat", "sunu kapat", "kapat bunu")

        /** "Kapat" and nothing more: away with whatever is on the screen. */
        fun leaves(text: String) = CommandParser.fold(text) in LEAVES

        /**
         * Nobody called us, so this may be talk in the room. Looking something up on the internet
         * would send that talk away, and restarting would interrupt the phone.
         */
        fun allows(steps: List<LocalTask>) = steps.isNotEmpty() && steps.none {
            it is LocalTask.Web && Catalog.entries.values.none { e -> e.kind == 'W' && e.run == it.text } ||
                it is LocalTask.Device && it.command.needsConfirmation ||
                // "Gecen yaz" and "annemi ara dedim" are everyday words. They must not end up in a text field.
                it is LocalTask.Type || it is LocalTask.Search || it is LocalTask.Dial ||
                // "Nasilsin" was probably said to somebody else.
                it is LocalTask.Run && Catalog.entries[it.id]?.kind == 'A'
        }

        /** "Kapiyi ac" is no app. Answering "yok" to people talking to each other would be a nuisance. */
        fun failsSilently(steps: List<LocalTask>) = steps.any { it is LocalTask.OpenApp || it is LocalTask.Tap }
    }

    private var until = 0L
    private var limit = 0L

    @Synchronized fun open(now: Long) { until = now + OPEN_MS; limit = until + MOST_MS }
    @Synchronized fun close() { until = 0L }
    @Synchronized fun isOpen(now: Long) = now < until

    /** Our own answer is still being spoken. The user gets the whole time after it. */
    @Synchronized fun speaking(now: Long) { if (now < until) open(now) }

    /** Somebody is in the middle of a sentence. */
    @Synchronized fun hearing(now: Long) {
        if (now < until) until = maxOf(until, minOf(limit, now + FINISH_MS))
    }
}
