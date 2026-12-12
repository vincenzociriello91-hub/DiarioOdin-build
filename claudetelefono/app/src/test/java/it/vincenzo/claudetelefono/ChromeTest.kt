package it.vincenzo.claudetelefono

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChromeTest {
    @Test fun soloReteLocale() {
        assertTrue(Chrome.paginaLocale("http://192.168.1.5/"))
        assertTrue(Chrome.paginaLocale("https://10.0.0.1:8443/x"))
        assertTrue(Chrome.paginaLocale("http://172.20.1.1/"))
        assertFalse(Chrome.paginaLocale("https://banca.example.com/"))
        assertFalse(Chrome.paginaLocale("http://192.168.1.5.evil.com/"))
        assertFalse(Chrome.paginaLocale("http://172.40.1.1/"))
    }
    @Test fun vietaPasswordECookie() {
        assertTrue(Chrome.espressioneVietata("document.querySelector('#login_pwd').value"))
        assertTrue(Chrome.espressioneVietata("document.COOKIE"))
        assertFalse(Chrome.espressioneVietata("document.title"))
    }
    @Test fun frameERilettura() {
        val corto = "ciao"
        val f = Chrome.frame(corto, byteArrayOf(1, 2, 3, 4))
        // il server risponde senza maschera: rifaccio la stessa cosa senza maschera
        val d = corto.toByteArray()
        assertEquals(corto, Chrome.leggiMessaggio(ByteArrayInputStream(byteArrayOf(0x81.toByte(), d.size.toByte()) + d)))
        assertEquals(0x81.toByte(), f[0]); assertEquals((0x80 or 4).toByte(), f[1])
        val lungo = "x".repeat(300)
        val dl = lungo.toByteArray()
        assertEquals(lungo, Chrome.leggiMessaggio(ByteArrayInputStream(byteArrayOf(0x81.toByte(), 126, (dl.size shr 8).toByte(), dl.size.toByte()) + dl)))
    }
}
