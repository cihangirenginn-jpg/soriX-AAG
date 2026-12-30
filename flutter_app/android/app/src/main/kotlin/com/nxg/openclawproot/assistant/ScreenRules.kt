package com.nxg.openclawproot.assistant

/**
 * What the model may never touch and what needs the user's tap first. Enforced here, in
 * code, because text on the screen could try to talk the model into something.
 */
object ScreenRules {
    private val blockedParts = listOf(
        "bank", "garanti", "ziraat", "isbank", "yapikredi", "akbank", "finans", "papara", "ininal", "paypal",
        "wallet", "crypto", "binance", "coinbase", "metamask", "authenticator", "keepass", "bitwarden", "lastpass",
        "onepassword", "dashlane", "magisk", "kernelsu", "permissioncontroller", "packageinstaller", "vending.billing",
        "ykb", "iscep", "kuveytturk", "paribu", "btcturk", "edevlet", "turkiye.gov.tr", "enpara", "vakif", "hsbc", "tosla"
    )
    private val blockedExact = setOf(
        "com.nxg.openclawproot", "com.android.systemui", "com.teb", "com.beemdevelopment.aegis"
    )
    /** Words in the visible name of an app, for packages whose id says nothing. */
    private val blockedNames = listOf(
        "banka", "bank", "bankacilik", "cuzdan", "wallet", "authenticator", "papara", "paribu", "binance", "magisk"
    )

    /** What a button can say after a verb: Sil, Silinsin, Siliniz, Silmek, Siliyorum... */
    private const val FORMS =
        "(y?[iu]n([iu]z)?|[iu]?[ln]?s[iu]n(ler|lar)?|[iu][ln]s[iu]n|m[ea]k|m[ea]y[ei]|y?[ea]y[iu]m|y?[ea]l[iu]m|[iu]?yorum)?"
    private val riskyVerb = Regex(
        "(sil|gonder|yolla|ilet|kaldir|onayla|paylas|yayinla|sifirla|bicimlendir|yukle|engelle|bagisla|temizle|bosalt|" +
            "ode|etkinlestir|guncelle|imzala|aktar)$FORMS|" +
            // The last vowel changes here: onayla, onayliyorum.
            "(onayl|yoll|yayinl|sifirl|engell|bagisl|temizl|guncell|imzal)[iu]yorum"
    )
    private val riskyNoun = Regex(
        "satin|odeme(yi|ye|ni|nizi|yle)?|siparis(i|ini|inizi)?|abone(lik|ligi|ligini)?|havale(yi)?|transfer(i)?|onay(i)?|" +
            "cagri(yi)?|bagis"
    )
    private val riskyEnglish = setOf(
        "send", "submit", "delete", "remove", "buy", "pay", "purchase", "checkout", "order", "confirm", "share", "post",
        "publish", "subscribe", "uninstall", "install", "reset", "format", "erase", "call", "dial", "block", "donate",
        "accept", "allow", "clear", "disable", "enable", "transfer"
    )
    private val riskyPhrases = Regex(
        "\\b(kabul (et|ed)|izin ver(in|iyorum|ilsin)?\\b|cikis yap|oturumu kapat|sign out|log out|hesap olustur|kaydol|" +
            "sign up|(hemen|simdi) al\\b|hesab\\w* (kapat|dondur)|zorla durdur|devre disi|force stop|^update\\b|" +
            "goruntulu ara(ma|yin)?\\b)"
    )
    /** Harmless although it contains one of the words above. */
    private val harmless = Regex("\\b(order by|aramayi temizle|clear (search|text|query)|izin verme)\\b")
    /** "Sesli arama" is a call here and a voice search everywhere else. */
    private val callApps = listOf("dialer", "contacts", "whatsapp", "telegram", "messag", "viber", "signal", "skype",
        "instagram", "facebook", "discord", "orca")
    private val priceOnly = Regex("(tl|₺|\\$|€)?\\s*\\d[\\d.,]*\\s*(tl|₺|\\$|€)?", RegexOption.IGNORE_CASE)

    /** The developer's name of a control that also has a readable label. Only the clear ones count. */
    private val riskyIds = setOf(
        "send", "delete", "remove", "buy", "pay", "purchase", "checkout", "uninstall", "erase", "gonder", "sil", "submit"
    )
    /** Also used for titles and lists, such as post_title. Only a button makes them a command. */
    private val riskyButtonIds = setOf("confirm", "order", "call", "post", "accept", "allow", "install", "share")
    private val buttonIds = setOf("btn", "button", "fab")
    private val secretStems = listOf("sifre", "parola", "password", "passcode", "cvv", "cvc")
    private val secretWords = setOf("pin", "iban", "otp", "tckn", "pwd")
    private val secretPhrases = listOf(
        "kart numara", "kart no", "card number", "kimlik no", "kimlik numara", "dogrulama kod", "verification code",
        "guvenlik kod", "security code", "sms kod", "onay kod", "haneli kod", "digit code", "one time", "tek kullanimlik",
        "son kullanma", "expiry", "expiration", "seed phrase", "recovery", "kurtarma"
    )
    private val callWords = setOf("ara", "arama", "cevir", "call", "dial")
    private val searchWords = setOf("ara", "arama", "arayin", "search", "url", "query", "adres", "adresi")

    private val agreeWords = setOf("tamam", "evet", "ok", "yes", "devam", "continue", "bitti", "done", "tamamla", "onayla")
    private val riskyStems = listOf(
        "sil", "gonder", "kaldir", "satin", "odeme", "sifirla", "bicimlendir", "paylas", "siparis", "yukle", "devre",
        "abone", "havale", "transfer", "izin", "delete", "remove", "send", "pay", "purchase", "reset", "erase",
        "uninstall", "install", "order", "subscri", "disable", "allow"
    )
    private const val DIALOG_TEXTS = 15
    private const val BUTTON_WORDS = 8

    /** A bare site such as "www.trthaber.com". It has no room for data, unlike a path or a subdomain. */
    private val plainSite = Regex(
        "(https?://)?(www\\.|m\\.|tr\\.|en\\.)?[a-z0-9-]{1,30}(\\.[a-z]{2,10}|\\.(com|org|net|gov|edu|co|bel|k12|gen)\\.[a-z]{2})/?",
        RegexOption.IGNORE_CASE
    )
    private const val HOST = "([a-z0-9-]+\\.)+[a-z]{2,}|\\d+(\\.\\d+){3}|localhost"
    /** One word that a browser opens instead of searching for it. */
    private val address = Regex("[a-z][a-z0-9+-]*:\\S+|\\S*[^\\s.]\\.\\p{L}{2,}\\S*|($HOST)([:/?#]\\S*)?", RegexOption.IGNORE_CASE)
    /** The same inside a longer text, where a dot alone means nothing: "Node.js nedir". */
    private val addressPart = Regex("\\S*://\\S*|($HOST)[:/?#]\\S+", RegexOption.IGNORE_CASE)
    private val scheme = Regex("(javascript|data|intent|file|content|view-source):.*", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    fun words(text: String): List<String> =
        CommandParser.fold(text.replace(Regex("([a-z])([A-Z])"), "$1 $2")).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

    fun blockedApp(pkg: String, name: String = ""): Boolean = pkg in blockedExact ||
        blockedParts.any { pkg.lowercase().contains(it) } || words(name).any { w -> blockedNames.any(w::startsWith) }

    /** A bank or payment site in a browser. [address] is what the browser's own address bar shows. */
    fun blockedSite(address: String): Boolean {
        val host = address.trim().lowercase().substringAfter("://").substringBefore('/').substringBefore('?')
        if (!host.contains('.') || host.contains(' ')) return false
        return blockedParts.any(host::contains) || host.split('.', '-').any { it in setOf("pay", "odeme", "payment", "checkout", "teb") }
    }

    fun secretField(vararg hints: String): Boolean = hints.any { hint ->
        val w = words(hint)
        w.any { it in secretWords || secretStems.any(it::startsWith) } ||
            w.joinToString(" ").let { s -> secretPhrases.any(s::contains) }
    }

    fun searchField(vararg hints: String): Boolean = hints.any { h -> words(h).any { it in searchWords } }

    /** Whether [text] in a search or address field could carry private data to a site. */
    fun addressWithData(text: String): Boolean {
        val parts = text.trim().split(Regex("\\s+"))
        if (scheme.matches(text.trim())) return true
        return if (parts.size == 1) address.matches(parts[0]) && !plainSite.matches(parts[0]) else parts.any(addressPart::matches)
    }

    /** Whether a control outside the web page shows the address of the page. */
    fun addressBar(viewId: String): Boolean = words(viewId).any { it in setOf("url", "omnibox", "omnibar", "addressbar", "address", "location", "toolbarurl") }

    private fun riskyWords(w: List<String>): Boolean {
        // Only the harmless words themselves are excused, not everything beside them.
        val s = harmless.replace(w.joinToString(" "), " ").trim()
        return s.split(Regex("\\s+")).any { it in riskyEnglish || riskyVerb.matches(it) || riskyNoun.matches(it) } ||
            riskyPhrases.containsMatchIn(s)
    }

    /** [viewId] is the developer's name of the control: often the only label of an icon. */
    fun riskyTap(pkg: String, label: String, viewId: String, isSwitch: Boolean): Boolean {
        if (label.isBlank() && viewId.isBlank()) return true // Nobody can tell what this does.
        // A settings switch can turn off a protection.
        if (isSwitch && pkg.contains("settings")) return true
        val w = words(label)
        val dialer = pkg.contains("dialer") || pkg.contains("contacts")
        if (dialer && (w.any { it in callWords } || label.count { it.isDigit() } >= 7)) return true
        if (label.any { it in "₺$€" || it == 'T' || it == 't' } && priceOnly.matches(label.trim())) return true
        // A long text is content, for example a message in a list, so only its beginning can be a command.
        if (riskyWords(if (w.size <= BUTTON_WORDS) w else w.take(1))) return true
        if (w.size <= BUTTON_WORDS && w.joinToString(" ").contains("sesli ara") && callApps.any(pkg::contains)) return true
        val id = words(viewId)
        return if (label.isBlank()) riskyWords(id)
            else id.any { it in riskyIds } || id.any { it in riskyButtonIds } && id.any { it in buttonIds } ||
                "confirm" in id && id.any { it in setOf("order", "payment", "transfer") }
    }

    /** "Tamam" under a question such as "Silinsin mi?". [texts] is everything on the screen. */
    fun agreesToRisk(label: String, texts: List<String>): Boolean {
        if (words(label).let { w -> w.size > 3 || w.none { it in agreeWords } }) return false
        // On a full page only a question counts, or every page that mentions deleting would ask.
        return texts.filter { texts.size <= DIALOG_TEXTS || it.contains('?') }
            .any { t -> words(t).any { w -> riskyStems.any(w::startsWith) } }
    }

    /** The names most like [wanted], so the model can correct itself without seeing every app. */
    fun closest(wanted: String, names: List<String>, count: Int = 6): List<String> {
        fun pairs(s: String) = words(s).joinToString(" ").windowed(2).toSet()
        val target = pairs(wanted)
        return names.map { it to pairs(it).intersect(target).size }.filter { it.second * 3 >= target.size && it.second > 0 }
            .sortedByDescending { it.second }.take(count).map { it.first }
    }
}
