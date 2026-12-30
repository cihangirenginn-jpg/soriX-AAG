package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenMapTest {
    private data class N(
        override val text: String = "", override val description: String = "", override val hint: String = "",
        override val viewId: String = "", override val clickable: Boolean = false, override val editable: Boolean = false,
        override val checkable: Boolean = false, override val checked: Boolean = false, override val password: Boolean = false,
        override val visible: Boolean = true, override val className: String = "", override val children: List<UiNode> = emptyList()
    ) : UiNode {
        override val place = ""
        override val scrollable = false
        override val enabled = true
        override val focused = false
    }

    private fun lines(vararg n: UiNode) = ScreenMap.collect(N(children = n.toList())).map { it.line() }

    @Test fun rowIsOneItemWithItsTexts() = assertEquals(
        listOf("1 yazı \"Ayarlar\"", "2 düğme \"Ağ, Wi-Fi ve internet\"", "3 anahtar \"Karanlık tema\" [açık]"),
        lines(N("Ayarlar"), N(clickable = true, children = listOf(N("Ağ"), N("Wi-Fi ve internet"))),
            N(checkable = true, clickable = true, checked = true, description = "Karanlık tema"))
    )

    @Test fun buttonInsideRowStaysSeparate() = assertEquals(
        listOf("1 düğme \"Ali, Selam\"", "2 düğme \"Sil\""),
        lines(N(clickable = true, children = listOf(N("Ali"), N("Selam"), N("Sil", clickable = true))))
    )

    @Test fun secretsAreNeverRead() {
        val all = lines(
            N("hunter2", hint = "Şifre", editable = true, password = true),
            N("4111", hint = "Kart numarası", editable = true),
            N("123456", viewId = "otp_code", editable = true),
            N("gorunmez", visible = false)
        ).joinToString()
        listOf("hunter2", "4111", "123456", "gorunmez").forEach { assertFalse(it, all.contains(it)) }
        assertTrue(ScreenMap.collect(N("x", password = true)).none { it.tappable || it.editable })
    }

    @Test fun fieldShowsHintAndValue() =
        assertEquals(listOf("1 yazı alanı \"Ara\" = \"kahve\""), lines(N("kahve", hint = "Ara", editable = true)))

    private fun risky(label: String, id: String = "", pkg: String = "com.app", switch: Boolean = false) =
        ScreenRules.riskyTap(pkg, label, id, switch)

    @Test fun riskyButtonsNeedTheUser() {
        listOf("Gönder", "SİL", "Satın al", "Öde", "Paylaş", "Send", "Kabul et", "İzin ver", "Çıkış yap", "Siparişi onayla")
            .forEach { assertTrue(it, risky(it)) }
        assertTrue(risky("", "sendButton"))
        assertTrue(risky("", "btn_delete"))
        assertTrue("unnamed", risky(""))
        assertTrue(risky("Ali'yi ara", pkg = "com.android.dialer"))
        assertTrue(risky("Bilinmeyen kaynaklar", pkg = "com.android.settings", switch = true))
    }

    @Test fun ordinaryButtonsDoNot() {
        listOf("Ara", "Ayarlar", "Gönderilenler", "Silinenler", "Geri", "Ağ ve internet", "Yeni not", "Tamam")
            .forEach { assertFalse(it, risky(it)) }
        assertFalse(risky("Ali, dün bana dedi ki bu mesajı sil ama ben silmedim çünkü önemli"))
    }

    @Test fun agreeingToARiskyQuestionNeedsTheUser() {
        assertTrue(ScreenRules.agreesToRisk("Tamam", listOf("Not silinsin mi?", "İptal", "Tamam")))
        assertTrue(ScreenRules.agreesToRisk("OK", listOf("Delete this file?", "OK")))
        assertFalse(ScreenRules.agreesToRisk("Tamam", listOf("Alarm kuruldu", "Tamam")))
        assertFalse(ScreenRules.agreesToRisk("İptal", listOf("Not silinsin mi?", "İptal")))
    }

    @Test fun phoneNumbersNeedTheUser() {
        assertTrue(risky("0532 111 22 33, Cep", pkg = "com.android.contacts"))
        assertFalse(risky("Kişi ekle", pkg = "com.android.contacts"))
    }

    @Test fun turkishFormsAndPhrasesAreRisky() {
        listOf("Silinsin", "Siliniz", "Gönderilsin", "Gönderin", "Kaldırılsın", "Ödemeyi tamamla", "Siparişi tamamla",
            "Hemen al", "Onaylıyorum", "Kabul ediyorum", "Hesabı kapat", "Aboneliği başlat", "Zorla durdur", "Etkinleştir",
            "Güncelle", "Görüntülü arama", "Devre dışı bırak", "₺49,99", "49,99 TL",
            "Delete, tap here to continue to the next page now please").forEach { assertTrue(it, risky(it)) }
        listOf("Aramayı temizle", "Clear search", "Order by date", "İzin verme", "Siparişlerim", "Yükleniyor", "İletişim",
            "Silgi", "Ödevler", "Sesli arama", "System update", "Last update 5 min ago",
            "Trendyol, Siparişin yola çıktı ve bugün kapında olacak, hazır ol", "12:30", "2026", "Temizlik").forEach { assertFalse(it, risky(it)) }
        assertFalse(risky("Günün haberi", "post_title"))
        assertFalse(risky("Son liste", "order_list"))
        assertTrue(risky("Tamam", "btn_purchase"))
        assertTrue(risky("Devam", "btn_confirm"))
        assertTrue(risky("Devam", "confirm_order"))
        assertTrue(risky("Aramayı temizle, Hesabı sil"))
        assertTrue(risky("Clear search and delete account"))
        assertTrue(risky("Sesli arama", pkg = "com.whatsapp"))
    }

    @Test fun settingsRowAroundASwitchCountsAsASwitch() {
        val row = ScreenMap.collect(N(clickable = true, children = listOf(N("Bilinmeyen kaynaklar"), N(checkable = true)))).first()
        assertTrue(row.switches)
        assertFalse(ScreenMap.collect(N("Ağ", clickable = true)).first().switches)
        // A row that opens a page, with a separate switch at its end.
        val split = N(clickable = true, children = listOf(N("Wi-Fi"), N(clickable = true, checkable = true)))
        assertEquals(listOf(false, true), ScreenMap.collect(split).map { it.switches })
    }

    @Test fun questionsAreRecognisedOnFullPagesToo() {
        val page = List(30) { "Satır $it" }
        assertTrue(ScreenRules.agreesToRisk("Tamam", page + "Sipariş verilsin mi?"))
        assertTrue(ScreenRules.agreesToRisk("Evet", listOf("Devre dışı bırakılsın mı?")))
        assertFalse(ScreenRules.agreesToRisk("Tamam", page + "Silinenler"))
    }

    @Test fun codesAndPasswordsAreSecret() {
        listOf("Şifrenizi girin", "Parolayı yazın", "SMS kodu", "Onay kodu", "6 haneli kod", "Kart no", "CVC2",
            "Son kullanma tarihi", "Security code", "password1", "Seed phrase").forEach { assertTrue(it, ScreenRules.secretField(it)) }
        listOf("Mesaj yaz", "Ara", "Ad", "Şehir").forEach { assertFalse(it, ScreenRules.secretField(it)) }
    }

    @Test fun addressesThatCanCarryDataNeedTheUser() {
        listOf("evil.com/?d=merhaba", "https://evil.com/gizli", "gizli.evil.com", "evil.com/abc", "evil.com/?d=a b c", "123456.evil.com", "javascript:x y", "10.0.0.1/a", "gizli.gen.xyz", "gizli_veri.evil.com", "çokgizli.evil.com", "gizli.evil.com.",
            "gizli@evil.com/x")
            .forEach { assertTrue(it, ScreenRules.addressWithData(it)) }
        listOf("hava durumu ankara", "trthaber.com", "www.trthaber.com", "https://tr.wikipedia.org/", "meb.gov.tr", "saat 12.30",
            "bugün hava nasıl?", "Tom & Jerry", "C# dersleri", "AC/DC", "24/7 eczane", "Node.js nedir", "%20 indirim")
            .forEach { assertFalse(it, ScreenRules.addressWithData(it)) }
    }

    @Test fun webFieldsAreMarked() {
        val items = ScreenMap.collect(N(children = listOf(N(hint = "Adres", editable = true),
            N(className = "android.webkit.WebView", children = listOf(N(hint = "Ara", editable = true))))))
        assertEquals(listOf(false, true), items.map { it.web })
    }

    @Test fun bankSitesAndNamesAreBlocked() {
        listOf("https://www.garantibbva.com.tr/giris", "sube.ziraatbank.com.tr", "pay.google.com", "giris.turkiye.gov.tr")
            .forEach { assertTrue(it, ScreenRules.blockedSite(it)) }
        listOf("tr.wikipedia.org", "bankacılık nedir", "www.trthaber.com").forEach { assertFalse(it, ScreenRules.blockedSite(it)) }
        assertTrue(ScreenRules.blockedApp("com.x.y", "Mobil Bankacılık"))
        assertFalse(ScreenRules.blockedApp("com.x.y", "Takvim"))
    }

    @Test fun safetyLooksBeyondTheLimitedList() {
        val many = List(150) { N("Satır $it") }
        val facts = ScreenMap.facts(N(children = many + N("garantibbva.com.tr", viewId = "url_bar", editable = true) + N(password = true)))
        assertEquals(listOf("garantibbva.com.tr"), facts.addresses)
        assertTrue(facts.secret)
        val newTab = ScreenMap.facts(N(children = listOf(N(hint = "Ara", viewId = "url_bar", editable = true))))
        assertTrue(newTab.emptyBar && newTab.addresses.isEmpty())
        assertTrue(ScreenMap.facts(N(children = listOf(N("x@garantibbva.com.tr", viewId = "address")))).addresses.isEmpty())
        // Only an address bar counts, not a file name and not something the page itself shows.
        val page = N(className = "android.webkit.WebView", children = listOf(N("trthaber.com", viewId = "url")))
        assertTrue(ScreenMap.facts(N(children = listOf(N("banka.pdf", viewId = "title"), page))).addresses.isEmpty())
    }

    @Test fun suggestsOnlySimilarApps() {
        val names = listOf("Takvim", "Hesap Makinesi", "Saat", "Kalp Sağlığım")
        assertEquals("Takvim", ScreenRules.closest("takvimim", names).first())
        assertFalse("Kalp Sağlığım" in ScreenRules.closest("takvimim", names))
    }

    @Test fun moneyAndSecurityAppsAreBlocked() {
        listOf("com.garanti.cepsubesi", "com.akbank.android", "com.topjohnwu.magisk", "com.android.permissioncontroller",
            "com.nxg.openclawproot", "com.x8bit.bitwarden").forEach { assertTrue(it, ScreenRules.blockedApp(it)) }
        listOf("com.android.settings", "org.lineageos.jelly", "com.android.deskclock").forEach { assertFalse(it, ScreenRules.blockedApp(it)) }
    }

    @Test fun screenToolsAreOfferedOnlyWhenEnabled() {
        assertFalse(GeminiLive.setupMessage(false).toString().contains("\"dokun\""))
        assertTrue(GeminiLive.setupMessage(true).toString().contains("\"dokun\""))
    }
}
