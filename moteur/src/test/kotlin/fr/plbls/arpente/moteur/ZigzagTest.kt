package fr.plbls.arpente.moteur

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ZigzagTest {
    private fun suivre(seuil: Double, vararg altitudes: Double, bande: Double = 0.0) = Zigzag(seuil, bande).apply {
        altitudes.forEachIndexed { i, a -> observer(i * 1000L, a) }
    }

    @Test
    fun `ignore les oscillations sous le seuil`() {
        val z = suivre(3.0, 100.0, 102.0, 100.0, 101.5, 99.5, 101.0)
        assertEquals(0.0, z.monteeM)
        assertEquals(0.0, z.descenteM)
        assertNull(z.enCours)
    }

    @Test
    fun `compte la montee entiere des que le seuil est franchi`() {
        assertEquals(4.0, suivre(3.0, 100.0, 101.0, 102.0, 104.0).monteeM)
    }

    @Test
    fun `decoupe aller et retour aux sommets`() {
        val z = suivre(5.0, 100.0, 150.0, 200.0, 198.0, 120.0, 118.0, 130.0)
        assertEquals(listOf(100.0, -82.0), z.termines.map { it.deniveleM })
        assertEquals(112.0, z.monteeM)
        assertEquals(82.0, z.descenteM)
        assertEquals(12.0, z.enCours!!.deniveleM)
    }

    @Test
    fun `une attente au sommet n'appartient a aucun troncon`() {
        val z = suivre(20.0, 0.0, 50.0, 100.0, 100.5, 100.0, 100.2, 60.0, 0.0, 40.0, bande = 4.0)
        assertEquals(2_000, z.termines[0].fin.tempsMs)
        assertEquals(5_000, z.termines[1].debut.tempsMs)
    }

    @Test
    fun `un recalage preserve le denivele acquis`() {
        val z = suivre(5.0, 100.0, 150.0)
        z.recaler(500.0)
        z.observer(9_000, 500.0)
        z.observer(10_000, 520.0)
        assertEquals(70.0, z.monteeM)
    }
}
