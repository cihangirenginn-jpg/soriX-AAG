package com.nxg.openclawproot.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KinTest {
    /** Ideas the night school really had. */
    @Test fun `ideas the words rule out`() {
        for ((a, b) in listOf("harflerin boyutunu küçült" to "yazıları büyüt", "ekranın ışığını azalt" to "parlaklığı artır", "yazıları daha da büyüt" to "yazıları küçült",
            "banka uygulamasını aç" to "uygulama mağazasını aç", "şuradaki uygulamayı aç" to "uygulama mağazasını aç")) assertTrue("$a / $b", Kin.astray(a, b))
        for ((a, b) in listOf("harflerin boyutu gözümü yoruyor" to "yazıları büyüt", "play store uygulamasını aç" to "uygulama mağazasını aç", "yeni bir uygulama indirmek istiyorum" to "uygulama mağazasını aç",
            "fotoğraf uygulamasını aç" to "kamerayı aç", "yazıların boyutunu büyüt" to "yazıları büyüt", "ses çok kısık" to "sesi yükselt")) assertFalse("$a / $b", Kin.astray(a, b))
    }

    @Test fun `opposites`() {
        for ((a, b) in listOf("toplantıya giriyorum" to "toplantıya girmiyorum", "eve geldim" to "eve gelmedim", "eve geldim" to "eve geldim mi", "eve geldim" to "evden geldim",
            "film izliyoruz" to "film izlemiyoruz", "yolumu görüyorum" to "yolumu göremiyorum")) { println("$a / $b"); assertTrue("$a / $b", Kin.against(a, b)); assertFalse(Kin.related(a, b)); assertFalse(Kin.same(a, b)) }
    }
}
