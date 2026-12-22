package fr.plbls.arpente.moteur

import fr.plbls.arpente.simulateur.pressionHpa
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.util.zip.GZIPInputStream

class TracesReellesTest {
    private class Point(val tempsMs: Long, val latitude: Double, val longitude: Double, val altitude: Double?, val vitesse: Double?)

    private fun charger(nom: String): Pair<Sport, List<Point>> {
        val flux = GZIPInputStream(javaClass.getResourceAsStream("/reelles/$nom.csv.gz"))
        val lignes = flux.bufferedReader().readLines()
        return Sport.valueOf(lignes.first()) to lignes.drop(1).map { ligne ->
            val c = ligne.split(';')
            Point(c[0].toLong(), c[1].toDouble(), c[2].toDouble(), c[3].toDoubleOrNull(), c[4].toDoubleOrNull())
        }
    }

    private fun jouer(sport: Sport, points: List<Point>, sansGps: IntRange = IntRange.EMPTY): Bilan {
        val moteur = Moteur(sport, points.first().tempsMs)
        points.forEachIndexed { i, p ->
            p.altitude?.let { moteur.ajouter(Pression(p.tempsMs, pressionHpa(it))) }
            if (i !in sansGps) {
                moteur.ajouter(PositionGps(p.tempsMs + 1, p.latitude, p.longitude, 5.0, p.altitude, 8.0, p.vitesse))
            }
        }
        return moteur.bilan()
    }

    @ParameterizedTest
    @CsvSource(
        "velo_wahoo, 20157.14, 0.02, 10.886",
        "velo_bolt, 18780.47, 0.02, 10.853",
        "course_garmin, 6450.63, 0.02, 4.227",
        "rando_garmin, 4240.89, 0.16, 2.18",
    )
    fun `la distance et la vitesse max rejoignent celles de l'appareil`(nom: String, distance: Double, tolerance: Double, max: Double) {
        val (sport, points) = charger(nom)
        val b = jouer(sport, points)
        assertEquals(distance, b.distanceM, distance * tolerance)
        assertTrue(b.vitesseMaxMs in max * 0.6..max * 1.02) { "max ${b.vitesseMaxMs}" }
    }

    @ParameterizedTest
    @CsvSource("rando_garmin, 303, 311, 40", "course_garmin, 46, 50, 8", "velo_bolt, 8, 7, 8")
    fun `le denivele rejoint celui de l'appareil`(nom: String, montee: Double, descente: Double, tolerance: Double) {
        val (sport, points) = charger(nom)
        val b = jouer(sport, points)
        assertEquals(montee, b.deniveleMonteeM, tolerance)
        assertEquals(descente, b.deniveleDescenteM, tolerance)
    }

    @ParameterizedTest
    @CsvSource("velo_bolt, 0.03", "course_garmin, 0.03", "rando_iphone, 0.08")
    fun `trois minutes de gps effacees changent peu le resultat`(nom: String, tolerance: Double) {
        val (sport, points) = charger(nom)
        val complet = jouer(sport, points)
        val coupe = jouer(sport, points, 600..780)
        assertEquals(complet.distanceM, coupe.distanceM, complet.distanceM * tolerance)
        assertEquals(complet.deniveleMonteeM, coupe.deniveleMonteeM, 0.5)
        assertEquals(complet.pertesGps + 1, coupe.pertesGps)
        assertTrue(coupe.vitesseMaxMs <= complet.vitesseMaxMs + 0.01)
    }
}
