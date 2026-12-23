package fr.plbls.arpente.moteur

import fr.plbls.arpente.simulateur.ParcoursTypes
import fr.plbls.arpente.simulateur.Reglages
import fr.plbls.arpente.simulateur.capter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class DepotTest {
    @TempDir
    lateinit var dossier: File

    private val debut = 1_766_400_000_000L
    private val mesures = capter(ParcoursTypes.ski(), Reglages(), debut)
    private val depot get() = Depot(dossier)

    @Test
    fun `une sortie terminee apparait dans la liste avec son bilan`() {
        val e = depot.demarrer(Sport.SKI, debut)
        mesures.forEach(e::ajouter)
        assertTrue(depot.activites().isEmpty())
        e.terminer(mesures.last().tempsMs)
        val resume = depot.activites().single()
        val bilan = depot.ouvrir(resume.id)!!.moteur.bilan()
        assertEquals(4, resume.nbDescentes)
        assertEquals(bilan.distanceM, resume.distanceM)
        assertEquals(bilan.dureeMs, resume.dureeMs)
        assertEquals(debut, resume.debutMs)
        assertNull(depot.interrompue())
    }

    @Test
    fun `un resume perdu ou abime est recalcule`() {
        val e = depot.demarrer(Sport.SKI, debut)
        mesures.forEach(e::ajouter)
        e.terminer(mesures.last().tempsMs)
        val attendu = depot.activites()
        val fichier = File(dossier, "$debut.resume")
        fichier.writeText("SKI;17")
        assertEquals(attendu, depot.activites())
        fichier.delete()
        assertEquals(attendu, depot.activites())
        assertTrue(fichier.exists())
    }

    @Test
    fun `une sortie interrompue reprend apres une courte absence`() {
        val coupe = mesures.indexOfFirst { it.tempsMs > debut + 1_000_000 }
        depot.demarrer(Sport.SKI, debut).also { e -> mesures.take(coupe).forEach(e::ajouter) }
        val interrompue = depot.interrompue()!!
        val suite = mesures.dropWhile { it.tempsMs < interrompue.derniereMs + 300_000 }
        val e = depot.reprendre(interrompue.id, suite.first().tempsMs)!!
        suite.forEach(e::ajouter)
        e.terminer(mesures.last().tempsMs)
        val bilan = depot.ouvrir(interrompue.id)!!.moteur.bilan()
        assertEquals(1, bilan.pertesGps)
        assertEquals((mesures.last().tempsMs - debut).toDouble(), bilan.dureeMs.toDouble(), 1.0)
        assertEquals(4, bilan.descentes.size)
    }

    @Test
    fun `une sortie de demo reste reconnaissable, meme resume perdu`() {
        depot.demarrer(Sport.SKI, debut, demo = true).also { e -> mesures.take(500).forEach(e::ajouter) }
        depot.cloturer("$debut")
        assertTrue(depot.activites().single().demo)
        File(dossier, "$debut.resume").delete()
        assertTrue(depot.activites().single().demo)
        assertTrue(depot.ouvrir("$debut")!!.demo)
    }

    @Test
    fun `jusqu'a trente minutes d'absence la sortie continue, au dela elle s'interrompt`() {
        depot.demarrer(Sport.SKI, debut).also { e -> mesures.take(2_000).forEach(e::ajouter) }
        val derniere = depot.interrompue()!!.derniereMs
        val octets = File(dossier, "$debut.encours").readBytes()
        val courte = depot.reprendre("$debut", derniere + 30 * 60_000)!!.bilan(derniere + 30 * 60_000)
        assertEquals(1, courte.pertesGps)
        assertEquals(emptyList<Interruption>(), courte.interruptions)
        File(dossier, "$debut.encours").writeBytes(octets)
        val reprise = derniere + 30 * 60_000 + 1
        val e = depot.reprendre("$debut", reprise)!!
        assertEquals(listOf(Interruption(derniere, reprise)), e.bilan(reprise).interruptions)
        assertEquals(0, e.bilan(reprise).dureePausesMs)
        e.terminer(reprise + 1_000)
        assertEquals(listOf(Interruption(derniere, reprise)), depot.ouvrir("$debut")!!.moteur.bilan().interruptions)
    }

    @Test
    fun `une longue absence ne compte pas dans la duree`() {
        depot.demarrer(Sport.SKI, debut).also { e -> mesures.take(2_000).forEach(e::ajouter) }
        val interrompue = depot.interrompue()!!
        val avant = interrompue.derniereMs - debut
        val e = depot.reprendre(interrompue.id, debut + 86_400_000)!!
        assertEquals(avant + 5_000, e.bilan(debut + 86_405_000).dureeMs)
        assertEquals(0, e.bilan(debut + 86_405_000).pertesGps)
    }

    @Test
    fun `une sortie interrompue peut etre cloturee telle quelle`() {
        depot.demarrer(Sport.SKI, debut).also { e -> mesures.take(3_000).forEach(e::ajouter) }
        assertTrue(depot.cloturer(depot.interrompue()!!.id))
        assertNull(depot.interrompue())
        assertEquals(1, depot.activites().size)
    }

    @Test
    fun `un journal illisible ne bloque ni la liste ni la reprise`() {
        File(dossier, "1.csv").writeText("n'importe quoi")
        File(dossier, "2.encours").writeText("")
        assertTrue(depot.activites().isEmpty())
        assertNull(depot.interrompue())
        assertNull(depot.reprendre("2", 0))
        assertFalse(depot.cloturer("2"))
    }

    @Test
    fun `supprimer efface la sortie et son resume`() {
        depot.demarrer(Sport.VELO, debut).terminer(debut + 1_000)
        assertNotNull(depot.ouvrir("$debut"))
        depot.supprimer("$debut")
        assertTrue(depot.activites().isEmpty())
        assertTrue(dossier.listFiles()!!.isEmpty())
    }

    @Test
    fun `terminer pendant une pause ne rallonge pas la sortie`() {
        val e = depot.demarrer(Sport.VELO, debut)
        e.ajouter(Pause(debut + 10_000))
        e.terminer(debut + 60_000)
        assertEquals(10_000, depot.activites().single().dureeMs)
    }
}
