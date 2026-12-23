package fr.plbls.arpente.moteur

import fr.plbls.arpente.simulateur.ParcoursTypes
import fr.plbls.arpente.simulateur.Reglages
import fr.plbls.arpente.simulateur.capter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class JournalTest {
    @TempDir
    lateinit var dossier: File

    private val fichier get() = File(dossier, "activite.csv")
    private val debut = 1_766_400_000_000L
    private val mesures = capter(ParcoursTypes.ski(), Reglages(coupures = listOf(500..800)), debut)

    @Test
    fun `chaque type de mesure survit a l'encodage`() {
        listOf(
            PositionGps(1, -45.123456789, 6.5, 3.25, 2_000.125, 4.0, 12.5, 359.9),
            PositionGps(2, 45.0, 6.0, 3.0),
            Pression(3, 756.123),
            CompteurPas(4, 123_456_789_012),
            Pause(5),
            Pause(5, interruption = true),
            Reprise(6),
        ).forEach { assertEquals(it, decoder(encoder(it))) }
    }

    @Test
    fun `les journaux des versions precedentes se relisent`() {
        fichier.writeText("A;1;SKI;$debut\nB;${debut + 1_000};800.0;.\nP;${debut + 60_000};.\n")
        val lu = lireJournal(fichier)!!
        assertEquals(0, lu.lignesIgnorees)
        assertEquals(false, lu.demo)
        assertEquals(60_000, lu.moteur.bilan().dureeMs)
        assertEquals(emptyList<Interruption>(), lu.moteur.bilan().interruptions)
    }

    @Test
    fun `un disque plein garde les mesures et les ecrit des qu'il se libere`() {
        val journal = JournalEcriture.creer(fichier, Sport.SKI, debut)
        val flux = JournalEcriture::class.java.getDeclaredField("flux").apply { isAccessible = true }
        val bon = flux.get(journal)
        flux.set(journal, object : FileOutputStream(fichier, true) {
            override fun write(octets: ByteArray) = throw IOException("Plus de place")
        })
        var refus = 0
        mesures.take(500).forEach { try { journal.ajouter(it) } catch (_: IOException) { refus++ } }
        assertTrue(refus >= 500)
        flux.set(journal, bon)
        mesures.drop(500).forEach(journal::ajouter)
        journal.close()
        val direct = Moteur(Sport.SKI, debut).apply { mesures.forEach(::ajouter) }
        assertEquals(direct.bilan(), lireJournal(fichier)!!.moteur.bilan())
    }

    @Test
    fun `une ligne coupee n'importe ou est rejetee ou intacte`() {
        val mesure = PositionGps(1_766_400_000_000, 45.123456, 6.512345, 3.25, 2_000.125, 4.0, 12.5, 359.9)
        val ligne = encoder(mesure)
        for (i in ligne.indices) assertNull(decoder(ligne.take(i)))
    }

    @Test
    fun `la relecture redonne exactement le bilan en direct`() {
        val direct = Moteur(Sport.SKI, debut)
        JournalEcriture.creer(fichier, Sport.SKI, debut).use { j -> mesures.forEach { j.ajouter(it); direct.ajouter(it) } }
        val lu = lireJournal(fichier)!!
        assertEquals(direct.bilan(), lu.moteur.bilan())
        assertEquals(direct.trace, lu.moteur.trace)
        assertEquals(0, lu.lignesIgnorees)
        assertEquals(mesures.last().tempsMs, lu.derniereMs)
    }

    @Test
    fun `un arret brutal perd au plus cinq secondes et la suite s'enregistre`() {
        val coupe = mesures.size / 2
        val interrompu = JournalEcriture.creer(fichier, Sport.SKI, debut)
        mesures.take(coupe).forEach(interrompu::ajouter)
        val recupere = lireJournal(fichier)!!
        assertTrue(mesures[coupe - 1].tempsMs - recupere.derniereMs <= 5_000)

        fichier.appendText("G;17664000")
        JournalEcriture.reprendre(fichier).use { j -> mesures.drop(coupe).forEach(j::ajouter) }
        val lu = lireJournal(fichier)!!
        val complet = Moteur(Sport.SKI, debut).apply { mesures.forEach(::ajouter) }.bilan()
        val bilan = lu.moteur.bilan()
        assertEquals(1, lu.lignesIgnorees)
        assertEquals(complet.descentes.size, bilan.descentes.size)
        assertEquals(complet.distanceM, bilan.distanceM, complet.distanceM * 0.01)
        assertEquals(complet.deniveleDescenteM, bilan.deniveleDescenteM, 20.0)
    }

    @Test
    fun `un fichier etranger, vide ou d'une version future est refuse`() {
        listOf("", "\n", "bonjour", ";DEMO\n", "A;2;SKI;0\n", "A;1;CURLING;0\n", "A;1;SKI;hier\n").forEach {
            fichier.writeText(it)
            assertNull(lireJournal(fichier))
        }
    }

    @Test
    fun `une activite existante n'est jamais ecrasee`() {
        JournalEcriture.creer(fichier, Sport.VELO, 0).close()
        assertThrows(IllegalStateException::class.java) { JournalEcriture.creer(fichier, Sport.VELO, 0) }
    }
}
