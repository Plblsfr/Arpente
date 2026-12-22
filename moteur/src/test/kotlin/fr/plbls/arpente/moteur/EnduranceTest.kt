package fr.plbls.arpente.moteur

import fr.plbls.arpente.simulateur.ParcoursTypes
import fr.plbls.arpente.simulateur.Reglages
import fr.plbls.arpente.simulateur.capter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertTimeout
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.api.function.ThrowingSupplier
import java.io.File
import java.time.Duration
import java.util.Random

class EnduranceTest {
    @TempDir
    lateinit var dossier: File

    private fun journee(sport: Sport, heures: Int): List<Mesure> {
        val tour = capter(ParcoursTypes.type(sport), Reglages(coupures = listOf(900..1_100)), 0)
        val dureeMs = tour.last().tempsMs + 5_000
        val pasParTour = tour.filterIsInstance<CompteurPas>().let { if (it.isEmpty()) 0 else it.last().cumul - it.first().cumul }
        return generateSequence(0L) { it + 1 }.takeWhile { it * dureeMs < heures * 3_600_000L }.flatMap { n ->
            tour.asSequence().map { m ->
                val t = m.tempsMs + n * dureeMs
                when (m) {
                    is PositionGps -> m.copy(tempsMs = t)
                    is Pression -> m.copy(tempsMs = t)
                    is CompteurPas -> m.copy(tempsMs = t, cumul = m.cumul + n * pasParTour)
                    is Pause -> m.copy(tempsMs = t)
                    is Reprise -> m.copy(tempsMs = t)
                }
            }
        }.toList()
    }

    @ParameterizedTest
    @EnumSource(Sport::class)
    fun `douze heures de sortie restent fluides et se relisent a l'identique`(sport: Sport) {
        val mesures = journee(sport, 12)
        val depot = Depot(dossier)
        val enregistreur = depot.demarrer(sport, 0)
        assertTimeout(Duration.ofSeconds(120)) {
            var prochainMs = 0L
            mesures.forEach {
                enregistreur.ajouter(it)
                if (it.tempsMs >= prochainMs) {
                    enregistreur.bilan(it.tempsMs)
                    prochainMs = it.tempsMs + 1_000
                }
            }
        }
        println("$sport : ${mesures.size} mesures")
        val fin = mesures.last().tempsMs
        val direct = enregistreur.bilan(fin)
        enregistreur.terminer(fin)
        val relu = assertTimeout(Duration.ofSeconds(20), ThrowingSupplier { depot.ouvrir("0")!!.moteur.bilan() })
        assertEquals(direct.distanceM, relu.distanceM, 1.0)
        assertEquals(direct.segments.size, relu.segments.size)
        assertTrue(File(dossier, "0.csv").length() < 25_000_000)
    }

    @Test
    fun `des mesures absurdes ne font jamais tomber le moteur`() {
        val extremes = listOf(
            0.0, -1.0, 1e-300, 1e300, -1e300, 90.0, -90.0, 180.0, -180.0,
            Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 45.0, 6.0, 1_013.0,
        )
        repeat(400) { graine ->
            val alea = Random(graine.toLong())
            fun valeur() = if (alea.nextInt(4) == 0) extremes[alea.nextInt(extremes.size)] else 45 + alea.nextGaussian() * 0.01
            fun peutEtre() = if (alea.nextBoolean()) valeur() else null
            val moteur = Moteur(Sport.entries[graine % 4], 1_000_000)
            var temps = 1_000_000L
            repeat(400) {
                temps += alea.nextInt(20_000) - 2_000
                val mesure = when (alea.nextInt(12)) {
                    0 -> Pause(temps)
                    1 -> Reprise(temps)
                    2, 3 -> CompteurPas(temps, alea.nextInt(5_000).toLong() - 100)
                    4, 5, 6 -> Pression(temps, if (alea.nextInt(3) == 0) valeur() else 800 + alea.nextGaussian() * 30)
                    else -> PositionGps(
                        temps, valeur(), if (alea.nextBoolean()) 6 + alea.nextGaussian() * 0.01 else valeur(),
                        if (alea.nextBoolean()) 5.0 else valeur(), peutEtre(), peutEtre(), peutEtre(), peutEtre(),
                    )
                }
                moteur.ajouter(mesure)
                val b = moteur.bilan(temps)
                listOfNotNull(
                    b.distanceM, b.distanceEstimeeM, b.vitesseMs, b.vitesseMaxMs, b.vitesseMoyenneMs,
                    b.altitudeM, b.deniveleMonteeM, b.deniveleDescenteM, b.vitesseVerticaleMs,
                ).forEach { assertTrue(it.isFinite(), "graine $graine, $mesure : $b") }
                assertTrue(b.distanceM >= 0 && b.dureeMs >= 0 && b.dureeMouvementMs >= 0, "graine $graine : $b")
            }
            gpx("x", moteur.trace)
        }
    }

    @Test
    fun `un journal tronque a n'importe quel octet se relit et se reprend`() {
        val depot = Depot(dossier)
        val enregistreur = depot.demarrer(Sport.SKI, 7)
        capter(ParcoursTypes.ski(), Reglages(), 7).take(300).forEach(enregistreur::ajouter)
        enregistreur.ajouter(Pause(400_000))
        val octets = File(dossier, "7.encours").readBytes()
        val entete = octets.indexOf('\n'.code.toByte()) + 1
        for (taille in entete..octets.size step 7) {
            val autre = File(dossier, "t$taille").apply { mkdirs() }
            File(autre, "7.encours").writeBytes(octets.copyOf(taille))
            val repris = Depot(autre).reprendre("7", 500_000)!!
            repris.ajouter(Pression(600_000, 700.0))
            repris.terminer(601_000)
            assertTrue(Depot(autre).ouvrir("7")!!.lignesIgnorees <= 1)
        }
    }
}
