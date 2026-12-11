package it.vincenzo.claudetelefono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AzioniTest {
    private fun f(arg: String, att: Int = 13, max: Int = 25) = Azioni.leggi(arg)!!.second.let { Azioni.indiceFinale(it, att, max) }

    @Test fun assoluto() = assertEquals(8, f("8"))
    @Test fun percento() = assertEquals(5, f("20%"))
    @Test fun menoVentiPercento() = assertEquals(8, f("-20%"))
    @Test fun piuVentiPercento() = assertEquals(18, f("+20%"))
    @Test fun limiti() { assertEquals(25, f("+100%")); assertEquals(0, f("-100%")); assertEquals(25, f("99")) }
    @Test fun conFlusso() = assertEquals("suoneria", Azioni.leggi("suoneria 50%")!!.first)
    @Test fun invalidi() { assertNull(Azioni.leggi("rumore 5")); assertNull(Azioni.leggi("abc")); assertNull(Azioni.leggi("+5")) }
}
