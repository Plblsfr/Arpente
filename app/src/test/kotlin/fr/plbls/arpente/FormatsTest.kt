package fr.plbls.arpente

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatsTest {
    @Test
    fun `distances`() {
        assertEquals("0 m", distance(0.0))
        assertEquals("999 m", distance(999.9))
        assertEquals("1,00 km", distance(1_000.0))
        assertEquals("42,20 km", distance(42_195.0))
        assertEquals("120,5 km", distance(120_480.0))
    }

    @Test
    fun `durees`() {
        assertEquals("0:00", duree(999))
        assertEquals("59:59", duree(3_599_999))
        assertEquals("1:00:00", duree(3_600_000))
        assertEquals("26:03:04", duree(93_784_000))
    }

    @Test
    fun `vitesses et allures`() {
        assertEquals("36,0 km/h", vitesse(10.0))
        assertEquals("–", vitesse(null))
        assertEquals("12:00 /km", allure(1_000 / 720.0))
        assertEquals("–", allure(0.0))
        assertEquals("360 m/h", ascension(0.1))
        assertEquals("-12 m", hauteur(-12.3))
        assertEquals("2\u202f980 m", hauteur(2_980.2))
    }
}
