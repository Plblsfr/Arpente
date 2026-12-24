package fr.plbls.arpente.moteur

import fr.plbls.arpente.simulateur.Parcours
import fr.plbls.arpente.simulateur.ParcoursTypes
import fr.plbls.arpente.simulateur.Reglages
import fr.plbls.arpente.simulateur.Traceur
import fr.plbls.arpente.simulateur.capter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import kotlin.math.abs
import kotlin.math.sin

class ParcoursRealistesTest {
    private val debut = 1_766_400_000_000L
    private val graines = 1L..12L
    private val classiques = Sport.entries.associateWith(ParcoursTypes::type)

    private val station = Coordonnees(45.2980, 6.5800)

    private fun jouer(parcours: Parcours, reglages: Reglages, deformer: (Mesure) -> Mesure = { it }): Bilan {
        val moteur = Moteur(parcours.sport, debut)
        capter(parcours, reglages, debut).map(deformer).forEach(moteur::ajouter)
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
    fun `grand froid et forte chaleur ne changent ni l'altitude ni le denivele`() = listOf(-15.0, -5.0, 30.0).flatMap { t ->
        pourChaque(Reglages(temperatureMerC = t)) { p, b ->
            val hautM = p.instants.maxOf { it.altitudeM }
            proche("montée à $t °C", p.monteeM, b.deniveleMonteeM, 0.04, 15.0)
            proche("descente à $t °C", p.descenteM, b.deniveleDescenteM, 0.04, 15.0)
            proche("point haut à $t °C", hautM, b.altitudeMaxM!!, 0.0, 25.0)
            assertEquals(p.nbDescentes, b.descentes.size)
        }
    }

    @Test
    fun `un telepherique sans gps par grand froid donne la bonne altitude en haut`() {
        val p = Traceur(Sport.SKI, station, 1_035.0).arret(900).remontee(2_742.0, 9.0, 0.4, 0.0).arret(3_600).terminer()
        val b = jouer(p, Reglages(temperatureMerC = -10.0, coupures = listOf(900..1_700)))
        proche("altitude", p.instants.last().altitudeM, b.altitudeM!!, 0.0, 15.0)
        proche("montée", 2_742.0, b.deniveleMonteeM, 0.02)
    }

    @TestFactory
    fun `le vent n'invente pas de denivele`() = listOf(0.2, 0.4).flatMap { vent ->
        pourChaque(Reglages(ventHpa = vent), classiques.values) { p, b ->
            proche("montée avec $vent hPa", p.monteeM, b.deniveleMonteeM, 0.07, 25.0)
            proche("descente avec $vent hPa", p.descenteM, b.deniveleDescenteM, 0.07, 25.0)
            assertEquals(p.nbDescentes, b.descentes.size)
        }
    }

    @TestFactory
    fun `une altitude gps qui derive lentement ne fausse pas le denivele`() = graines.map { g ->
        dynamicTest("graine $g") {
            val p = ParcoursTypes.rando()
            val b = jouer(p, Reglages(graine = g)) {
                if (it is PositionGps) it.copy(altitudeM = it.altitudeM!! + 20 * sin((it.tempsMs - debut) / 860_000.0 + g)) else it
            }
            proche("montée", p.monteeM, b.deniveleMonteeM, 0.05, 15.0)
            proche("descente", p.descenteM, b.deniveleDescenteM, 0.05, 15.0)
            proche("altitude", p.instants.last().altitudeM, b.altitudeM!!, 0.0, 30.0)
        }
    }

    @TestFactory
    fun `une montee a peau tres lente compte comme du mouvement`() = listOf(0.45, 0.38, 0.30).flatMap { vitesse ->
        val p = Traceur(Sport.SKI, station, 1_800.0).arret(60)
            .avancer(6_000, vitesse, 0.27, 150.0, lacetsDeg = 60.0, periodeS = 240).arret(600)
            .descente(vitesse * 6_000 * 0.27, 8.0, 0.25, 330.0).arret(30).terminer()
        pourChaque(Reglages(), listOf(p)) { _, b ->
            proche("mouvement à $vitesse m/s", p.dureeMouvementS * 1000.0, b.dureeMouvementMs.toDouble(), 0.04)
            assertEquals(listOf(TypeSegment.MONTEE, TypeSegment.DESCENTE), b.segments.map { it.type })
        }
    }

    @TestFactory
    fun `redescendre en telecabine n'est pas une descente a ski`() = pourChaque(
        Reglages(),
        listOf(
            Traceur(Sport.SKI, station, 1_100.0).arret(60).remontee(900.0, 6.0, 0.35, 160.0).arret(60)
                .descente(300.0, 11.0, 0.26, 340.0).arret(60).remontee(300.0, 5.0, 0.35, 160.0).arret(120)
                .avancer(430, 6.0, -0.35, 340.0, variation = 0.0).arret(60).terminer(),
        ),
    ) { p, b ->
        val attendus = listOf(TypeSegment.REMONTEE_MECANIQUE, TypeSegment.DESCENTE, TypeSegment.REMONTEE_MECANIQUE, TypeSegment.DESCENTE_TRANSPORTEE)
        assertEquals(attendus, b.segments.map { it.type })
        assertEquals(1, b.descentes.size)
        proche("vitesse max", p.vitesseMaxMs, b.vitesseMaxMs, 0.05, 0.4)
        proche("distance hors remontées", 300 / 0.26, b.distanceSansRemonteesM, 0.1, 60.0)
    }

    @TestFactory
    fun `le retour en voiture ne compte ni descente ni vitesse, et se signale`() = graines.map { g ->
        dynamicTest("graine $g") {
            val ski = Traceur(Sport.SKI, station, 2_300.0).arret(60).remontee(500.0, 5.0, 0.35, 160.0).arret(60)
                .descente(500.0, 11.0, 0.26, 340.0).arret(600)
            val skiSeul = ski.terminer()
            val p = ski.avancer(1_200, 16.0, -0.06, 10.0).avancer(300, 14.0, 0.04, 10.0).avancer(300, 14.0, -0.04, 10.0)
                .avancer(900, 33.0, 0.0, 10.0).terminer()
            assertEquals(false, jouer(skiSeul, Reglages(graine = g)).enVehicule)
            val b = jouer(p, Reglages(graine = g))
            assertEquals(1, b.descentes.size)
            proche("vitesse max", skiSeul.vitesseMaxMs, b.vitesseMaxMs, 0.05, 0.4)
            assertEquals(true, b.enVehicule)
        }
    }

    @TestFactory
    fun `une journee normale ne passe jamais pour un trajet en vehicule`() =
        pourChaque(Reglages(), classiques.values + ParcoursTypes.skiDeRando()) { p, _ ->
            val moteur = Moteur(p.sport, debut)
            capter(p, Reglages(), debut).forEach {
                moteur.ajouter(it)
                if (it is PositionGps && (it.tempsMs / 1000) % 60 == 0L) assertEquals(false, moteur.bilan().enVehicule) { "${(it.tempsMs - debut) / 1000} s" }
            }
            assertTrue(moteur.bilan().segments.none { it.type == TypeSegment.DESCENTE_TRANSPORTEE })
        }

    @TestFactory
    fun `une precision mediocre garde la distance, pas la vitesse maximale`() = graines.map { g ->
        dynamicTest("graine $g") {
            val p = classiques.getValue(Sport.SKI)
            fun avec(precisionM: Double) = jouer(p, Reglages(graine = g)) { if (it is PositionGps) it.copy(precisionM = precisionM) else it }
            val moyenne = avec(48.0)
            proche("distance", p.distanceM, moyenne.distanceM, 0.05)
            assertEquals(0.0, moyenne.vitesseMaxMs)
            assertEquals(EtatGps.FAIBLE, moyenne.etatGps)
            val inutilisable = avec(55.0)
            assertEquals(0.0, inutilisable.distanceM)
            assertEquals(1, inutilisable.pertesGps)
            assertEquals(p.nbDescentes, inutilisable.descentes.size)
        }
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
