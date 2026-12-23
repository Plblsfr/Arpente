package fr.plbls.arpente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VerificationTest {
    private val pret = EtatTelephone(precisionM = 4.0, pressionHpa = 768.0)

    private fun niveau(nom: String, e: EtatTelephone) = controler(e).single { it.nom == nom }.niveau

    @Test
    fun `un telephone en ordre n'a que des controles bons`() =
        assertTrue(controler(pret).all { it.niveau == Niveau.BON })

    @Test
    fun `ce qui empeche d'enregistrer bloque, le reste se signale`() {
        assertEquals(Niveau.BLOQUANT, niveau("GPS", pret.copy(positionAutorisee = false)))
        assertEquals(Niveau.BLOQUANT, niveau("GPS", pret.copy(localisationActive = false)))
        assertEquals(Niveau.BLOQUANT, niveau("GPS", pret.copy(precisionM = 80.0, essaiS = 60)))
        assertEquals(Niveau.BLOQUANT, niveau("Batterie", pret.copy(batteriePourcent = 19, economiseur = true)))
        assertEquals(Niveau.BLOQUANT, niveau("Espace libre", pret.copy(espaceLibreMo = 99)))
        val gene = pret.copy(
            notificationsAutorisees = false, batterieSansRestriction = false, economiseur = true, batteriePourcent = 20,
            barometre = false, compteurPas = false, pasAutorises = false, precisionM = 45.0,
        )
        assertTrue(controler(gene).none { it.niveau == Niveau.BLOQUANT })
    }

    @Test
    fun `l'essai du gps attend une minute avant de bloquer`() {
        assertEquals(Niveau.ATTENTE, niveau("GPS", pret.copy(precisionM = null, essaiS = 59)))
        assertEquals(Niveau.ATTENTE, niveau("GPS", pret.copy(precisionM = 80.0, essaiS = 59)))
        assertEquals(Niveau.BLOQUANT, niveau("GPS", pret.copy(precisionM = null, essaiS = 60)))
        assertEquals(Niveau.CONSEIL, niveau("Baromètre", pret.copy(pressionHpa = null, essaiS = 10)))
    }
}
