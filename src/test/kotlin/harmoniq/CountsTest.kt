package harmoniq

import kotlin.math.abs
import kotlin.test.*

class CountsTest {

    private val c = Counts(mapOf("00" to 60, "11" to 40))

    @Test fun totalYSalidas() {
        assertEquals(100, c.total)
        assertEquals(2, c.outcomes.size)
        assertEquals(2, c.width)
        assertEquals(0, Counts().total)
    }

    @Test fun probabilidades() {
        assertEquals(0.6, c.probability("00"), 1e-12)
        assertEquals(0.4, c.probability("11"), 1e-12)
        assertEquals(0.0, c.probability("01"), 1e-12)
        assertEquals(0.0, Counts().probability("0"), 1e-12)
    }

    @Test fun masProbable() {
        assertEquals("00", c.mostLikely)
        assertNull(Counts().mostLikely)
    }

    @Test fun rankedVaDeMayorAMenor() {
        val r = c.ranked
        assertEquals("00", r[0].first)
        assertEquals(60, r[0].second)
        assertEquals(0.6, r[0].third, 1e-12)
        assertEquals("11", r[1].first)
    }

    @Test fun bitPorIndice() {
        assertEquals(0, c.bit(0, "00"))
        assertEquals(1, c.bit(1, "11"))
        assertNull(c.bit(5, "00"))
    }

    @Test fun marginalColapsaBits() {
        val m = Counts(mapOf("000" to 10, "001" to 20, "100" to 30)).marginal(listOf(0))
        assertEquals(30, m["0"])
        assertEquals(30, m["1"])
    }

    @Test fun valorEsperadoZ() {
        assertEquals(0.2, c.expectationZ(0), 1e-12)
        assertEquals(0.0, Counts().expectationZ(0), 1e-12)
    }

    @Test fun paridad() {
        assertEquals(1.0, c.parity, 1e-12)
        assertEquals(-1.0, Counts(mapOf("01" to 10)).parity, 1e-12)
    }

    @Test fun entropiaEHistograma() {
        assertTrue(abs(Counts(mapOf("0" to 50, "1" to 50)).entropy - 1.0) < 1e-12)
        assertEquals(0.0, Counts(mapOf("0" to 10)).entropy, 1e-12)
        assertTrue(c.histogram().contains("█"))
    }
}
