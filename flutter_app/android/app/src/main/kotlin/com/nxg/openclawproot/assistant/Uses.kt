package com.nxg.openclawproot.assistant

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/** What one uses a phone for, whatever the app for it is called on this phone. */
enum class Use(val label: String, val category: String?, val web: String?, vararg val spoken: String) {
    PHONE("Telefon", null, null, "telefon uygulamasını aç", "telefon rehberinden ara", "birini arayacağım", "arama yap"),
    MAIL("E-posta", "android.intent.category.APP_EMAIL", null, "e-posta uygulamasını aç", "e-postaları aç", "maillerimi aç", "mail kutumu aç", "postalarımı aç"),
    STORE("Uygulama mağazası", "android.intent.category.APP_MARKET", null, "uygulama mağazasını aç", "mağazayı aç", "uygulama yükle", "oyun indir", "uygulama indir"),
    MAP("Harita", "android.intent.category.APP_MAPS", "harita", "haritayı aç", "haritaları aç", "harita aç", "haritayı göster"),
    WAY("Yol tarifi", "android.intent.category.APP_MAPS", "yol tarifi", "yol tarifi al", "yol tarifi ver", "yol tarifi"),
    VIDEO("Komik videolar", null, "komik videolar", "komik video izle", "komik video aç", "video izle"),
    TRANSLATE("Çeviri", null, "çeviri", "çeviri yap", "çeviriyi aç", "çeviri aç");

    companion object {
        private val names by lazy { entries.flatMap { u -> u.spoken.map { CommandParser.fold(it) to u } }.toMap() }
        fun of(said: String): Use? = names[CommandParser.fold(said)]

        /** Only fixed words ever go to the internet from here, never what was said. */
        fun open(context: Context, use: Use): ActionResult {
            val from = ScreenService.instance ?: context.takeIf { AssistantEngine.uiVisible } ?: return ActionResult(false, "Ekran kontrolü kapalı. soriX-AAG'de parmak simgesinden aç.")
            fun start(i: Intent) = try { from.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: ActivityNotFoundException) { false }
            val app = if (use == PHONE) Intent(Intent.ACTION_DIAL) else use.category?.let { Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, it) }
            if (app != null && start(app)) return ActionResult(true, "${use.label} açıldı")
            if (use.web != null && start(Intent(Intent.ACTION_VIEW, Uri.parse("https://duckduckgo.com/?q=" + Uri.encode(use.web))))) return ActionResult(true, "${use.label} internette açıldı")
            return ActionResult(false, "Bu telefonda ${use.label.lowercase(java.util.Locale("tr"))} uygulaması yok")
        }
    }
}
