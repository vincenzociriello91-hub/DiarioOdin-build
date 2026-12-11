package it.vincenzo.claudetelefono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaluteTest {
    private val batteria = "  AC powered: false\n  USB powered: false\n  Wireless powered: false\n  level: 12\n  temperature: 462\n/dev/block/dm-9  115000000 70000000 2500000 97% /data\n"

    @Test fun analizzaMisura() {
        val m = Salute.analizza(batteria)
        assertEquals(12, m.livello); assertEquals(462, m.tempDecimi); assertFalse(m.inCarica); assertEquals(2500000L, m.liberoKb)
    }

    @Test fun problemiTuttiETre() {
        assertEquals(3, Salute.problemi(Salute.analizza(batteria)).size)
    }

    @Test fun inCaricaNonAllarma() {
        val m = Salute.analizza(batteria.replace("AC powered: false", "AC powered: true"))
        assertTrue(Salute.problemi(m).none { it.startsWith("batteria_bassa") })
    }

    @Test fun cpuSoloAppUtenteNonProtette() {
        val t = "  33% 32227/com.anthropic.claude: 23% user\n  45% 111/com.foo.gioco: 40% user\n  50% 1681/system_server: 3% user\n  60% 5/com.mybank.app: 1% user\n  41% 9/com.google.android.gms: 1% user\n"
        assertEquals(listOf("com.foo.gioco"), Salute.cpuAlta(t))
    }

    @Test fun proposteNonApplicate() {
        assertEquals(2, Salute.proposte(600000, 0).size)
        assertTrue(Salute.proposte(60000, 1).isEmpty())
    }
}
