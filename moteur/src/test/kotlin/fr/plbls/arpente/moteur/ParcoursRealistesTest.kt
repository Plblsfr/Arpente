package fr.plbls.arpente.moteur

import fr.plbls.arpente.simulateur.Parcours
import fr.plbls.arpente.simulateur.ParcoursTypes
import fr.plbls.arpente.simulateur.Reglages
import fr.plbls.arpente.simulateur.capter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import kotlin.math.abs

class ParcoursRealistesTest {
    private val debut = 1_766_400_000_000L
    private val graines = 1L..12L
    private val classiques = Sport.entries.associateWith(ParcoursTypes::type)

    private fun jouer(parcours: Parcours, reglages: Reglages): Bilan {
        val moteur = Moteur(parcours.sport, debut)
        capter(parcours, reglages, debut).forEach(moteur::ajouter)
        return moteur.bilan()
    }

    private fun proche(nom: String, attendu: Double, obtenu: Double, relatif: Double, absolu: Double = 0.0) {
        val tolerance = maxOf(attendu * relatif, absolu)
        assertTrue(abs(attendu - obtenu) <= tolerance) { "$nom : attendu $attendu ± $tolerance, obtenu $obtenu" }
    }

    private fun pourChaque(
        reglages: Reglages,
        parcours: Collection<Parcours> = classiques.values,
        verifier: (Parcours, Bilan) -> Unit,
    ): List<DynamicTest> = parcours.flatMap { p ->
        graines.map { g -> dynamicTest("${p.sport} graine $g") { verifier(p, jouer(p, reglages.copy(graine = g))) } }
    }

    @TestFactory
    fun `ciel degage, tous capteurs`() = pourChaque(Reglages()) { p, b ->
        proche("distance", p.distanceM, b.distanceM, 0.04)
        proche("montée", p.monteeM, b.deniveleMonteeM, 0.05, 15.0)
        proche("descente", p.descenteM, b.deniveleDescenteM, 0.05, 15.0)
        proche("vitesse max", p.vitesseMaxMs, b.vitesseMaxMs, 0.05, 0.4)
        proche("temps en mouvement", p.dureeMouvementS * 1000.0, b.dureeMouvementMs.toDouble(), 0.02)
        proche("durée", p.dureeS * 1000.0, b.dureeMs.toDouble(), 0.001)
        assertEquals(p.nbDescentes, b.descentes.size)
        assertEquals(p.nbRemontees, b.remontees.size)
        assertEquals(0, b.pertesGps)
        assertEquals(0.0, b.distanceEstimeeM)
        assertEquals((b.distanceM / 1000).toInt(), b.kilometres.size)
        if (p.sport.pedestre) proche("pas", p.pas.toDouble(), b.pas!!.toDouble(), 0.001)
    }

    @TestFactory
    fun `gps tres bruite`() = pourChaque(Reglages(bruitGpsM = 8.0, bruitAltitudeGpsM = 15.0)) { p, b ->
        proche("distance", p.distanceM, b.distanceM, 0.05)
        proche("montée", p.monteeM, b.deniveleMonteeM, 0.05, 15.0)
        assertEquals(p.nbDescentes, b.descentes.size)
    }

    @TestFactory
    fun `telephone sans barometre`() = pourChaque(Reglages(barometre = false)) { p, b ->
        proche("distance", p.distanceM, b.distanceM, 0.04)
        proche("montée", p.monteeM, b.deniveleMonteeM, 0.15, 90.0)
        proche("descente", p.descenteM, b.deniveleDescenteM, 0.15, 90.0)
        proche("descentes", p.nbDescentes.toDouble(), b.descentes.size.toDouble(), 0.0, 1.0)
        assertEquals(false, b.altitudeParBarometre)
    }

    @TestFactory
    fun `gps sans vitesse doppler`() = pourChaque(Reglages(doppler = false)) { p, b ->
        proche("distance", p.distanceM, b.distanceM, 0.10)
        proche("vitesse max", p.vitesseMaxMs, b.vitesseMaxMs, 0.10, 1.2)
    }

    @TestFactory
    fun `coupures gps de plusieurs minutes`() =
        pourChaque(Reglages(coupures = listOf(700..1_100, 2_000..2_600))) { p, b ->
            proche("distance", p.distanceM, b.distanceM, 0.12)
            proche("montée", p.monteeM, b.deniveleMonteeM, 0.05, 20.0)
            proche("descente", p.descenteM, b.deniveleDescenteM, 0.05, 20.0)
            assertEquals(p.nbDescentes, b.descentes.size)
            assertEquals(p.nbRemontees, b.remontees.size)
            assertEquals(2, b.pertesGps)
            proche("durée sans GPS", 1_003_000.0, b.dureeSansGpsMs.toDouble(), 0.03)
            assertTrue(b.distanceEstimeeM > 0)
            assertTrue(b.vitesseMaxMs <= p.vitesseMaxMs * 1.1 + 0.4)
        }

    @TestFactory
    fun `micro-coupures repetees en foret ou sous telesiege`() =
        pourChaque(Reglages(coupures = (300..3_000 step 90).map { it..it + 20 })) { p, b ->
            proche("distance", p.distanceM, b.distanceM, 0.12)
            proche("montée", p.monteeM, b.deniveleMonteeM, 0.05, 15.0)
            assertEquals(p.nbDescentes, b.descentes.size)
            assertTrue(b.pertesGps in 25..31) { "${b.pertesGps} pertes" }
        }

    @TestFactory
    fun `reflexions sur les parois`() =
        pourChaque(Reglages(multitrajets = listOf(500..530, 1_500..1_520, 2_400..2_402))) { p, b ->
            proche("distance", p.distanceM, b.distanceM, 0.05)
            proche("vitesse max", p.vitesseMaxMs, b.vitesseMaxMs, 0.05, 0.4)
        }

    @TestFactory
    fun `telephone immobile pendant une heure`() = pourChaque(
        Reglages(),
        listOf(ParcoursTypes.immobile(Sport.RANDO, 3_600), ParcoursTypes.immobile(Sport.SKI, 3_600)),
    ) { _, b ->
        assertTrue(b.distanceM < 60) { "distance fantôme ${b.distanceM}" }
        assertTrue(b.deniveleMonteeM < 20) { "montée fantôme ${b.deniveleMonteeM}" }
        assertTrue(b.dureeMouvementMs < 120_000) { "mouvement fantôme ${b.dureeMouvementMs}" }
        assertTrue(b.segments.isEmpty())
    }

    @TestFactory
    fun `ski de rando distingue la montee a peau d'une remontee mecanique`() =
        pourChaque(Reglages(), listOf(ParcoursTypes.skiDeRando())) { p, b ->
            assertEquals(listOf(TypeSegment.MONTEE, TypeSegment.DESCENTE), b.segments.map { it.type })
            assertEquals(0.0, b.deniveleRemonteesM)
            proche("dénivelé descente", p.descenteM, -b.descentes.single().deniveleM, 0.05)
        }

    @TestFactory
    fun `journee de ski sans aucun gps apres le depart`(): List<DynamicTest> {
        val ski = classiques.getValue(Sport.SKI)
        return pourChaque(Reglages(coupures = listOf(60..ski.dureeS)), listOf(ski)) { p, b ->
            assertEquals(EtatGps.PERDU, b.etatGps)
            assertEquals(null, b.vitesseMs)
            assertEquals(p.nbDescentes, b.descentes.size)
            assertEquals(p.nbRemontees, b.remontees.size)
            proche("montée", p.monteeM, b.deniveleMonteeM, 0.05, 20.0)
            proche("descente", p.descenteM, b.deniveleDescenteM, 0.05, 20.0)
        }
    }

    @Test
    fun `boucle de ski complete sans gps revenue au point de depart`() {
        val ski = classiques.getValue(Sport.SKI)
        val b = jouer(ski, Reglages(coupures = listOf(100..700)))
        val vraie = ski.instants[700].distanceM - ski.instants[100].distanceM
        assertTrue(b.distanceEstimeeM in vraie * 0.6..vraie * 1.4) { "estimée ${b.distanceEstimeeM}, vraie $vraie" }
    }

    @TestFactory
    fun `une heure au refuge sans gps n'ajoute pas de distance`() = graines.map { g ->
        dynamicTest("graine $g") {
            val immobile = ParcoursTypes.immobile(Sport.RANDO, 4_000)
            val b = jouer(immobile, Reglages(graine = g, coupures = listOf(200..3_800)))
            assertTrue(b.distanceEstimeeM < 1) { "estimée ${b.distanceEstimeeM}" }
        }
    }
}
