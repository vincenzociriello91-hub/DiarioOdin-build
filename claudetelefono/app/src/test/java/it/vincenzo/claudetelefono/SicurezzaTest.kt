package it.vincenzo.claudetelefono

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SicurezzaTest {
    @Test fun comandiInnocui() {
        listOf("getprop ro.product.model", "dumpsys battery", "am force-stop com.x", "pm trim-caches 999G")
            .forEach { assertFalse(it, Sicurezza.irreversibile(it)) }
    }

    @Test fun comandiIrreversibili() {
        listOf("pm clear com.x", "rm -rf /sdcard/x", "reboot", "pm uninstall com.x", "echo a > /sdcard/f", "settings put global adb_enabled 0")
            .forEach { assertTrue(it, Sicurezza.irreversibile(it)) }
    }
}
