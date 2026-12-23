package fr.plbls.arpente.moteur

import fr.plbls.arpente.simulateur.pressionHpa
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Random

class MoteurTest {
    private val depart = Coordonnees(45.3, 6.58)

    private fun fix(s: Int, nordM: Double, vitesse: Double? = null, precision: Double = 4.0, estM: Double = 0.0) =
        depart.decaler(estM, nordM).let {
            PositionGps(s * 1000L, it.latitude, it.longitude, precision, vitesseMs = vitesse, capDeg = vitesse?.let { 0.0 })
        }

    private fun Moteur.rouler(secondes: IntRange, vitesse: Double, origineM: Double = 0.0) =
        secondes.forEach { ajouter(fix(it, origineM + (it - secondes.first) * vitesse, vitesse)) }

    @Test
    fun `un journal vide donne un bilan vide`() {
        val b = Moteur(Sport.RANDO, 0).bilan(5_000)
        assertEquals(EtatGps.RECHERCHE, b.etatGps)
        assertEquals(5_000, b.dureeMs)
        assertEquals(0.0, b.distanceM)
        assertEquals(0.0, b.vitesseMoyenneMs)
        assertNull(b.vitesseMs)
        assertNull(b.altitudeM)
        assertNull(b.altitudeMinM)
    }

    @Test
    fun `l'etat du gps suit la reception`() {
        val m = Moteur(Sport.VELO, 0)
        m.rouler(0..30, 5.0)
        assertEquals(EtatGps.BON, m.bilan(31_000).etatGps)
        m.ajouter(fix(31, 155.0, 5.0, precision = 40.0))
        assertEquals(EtatGps.FAIBLE, m.bilan(31_000).etatGps)
        assertEquals(EtatGps.PERDU, m.bilan(45_000).etatGps)
        assertEquals(1, m.bilan(45_000).pertesGps)
        assertEquals(14_000, m.bilan(45_000).dureeSansGpsMs)
        m.ajouter(fix(60, 300.0, 5.0))
        assertEquals(EtatGps.BON, m.bilan().etatGps)
        assertEquals(1, m.bilan().pertesGps)
        assertEquals(29_000, m.bilan().dureeSansGpsMs)
    }

    @Test
    fun `une pause ne compte ni temps ni distance ni denivele`() {
        val m = Moteur(Sport.VELO, 0)
        (0..100).forEach { m.ajouter(Pression(it * 1000L, pressionHpa(1_000.0))) }
        m.rouler(0..100, 5.0)
        m.ajouter(Pause(100_000))
        m.rouler(101..200, 20.0, 505.0)
        (101..200).forEach { m.ajouter(Pression(it * 1000L, pressionHpa(1_000.0 + it))) }
        assertTrue(m.bilan(150_000).enPause)
        assertEquals(100_000, m.bilan(150_000).dureeMs)
        m.ajouter(Reprise(3_700_000))
        (3_701..3_800).forEach { m.ajouter(Pression(it * 1000L, pressionHpa(1_800.0))) }
        m.rouler(3_701..3_800, 5.0, 9_000.0)
        val b = m.bilan()
        assertEquals(200_000, b.dureeMs)
        assertEquals(995.0, b.distanceM, 15.0)
        assertEquals(0.0, b.deniveleMonteeM, 0.1)
        assertEquals(0, b.pertesGps)
        assertEquals(5.0, b.vitesseMaxMs, 0.1)
        assertEquals(1_800.0, b.altitudeM!!, 1.0)
        assertEquals(1, m.trace.drop(1).count { it.apresCoupure })
    }

    @Test
    fun `pauses et reprises en double sont sans effet`() {
        val m = Moteur(Sport.VELO, 0)
        m.ajouter(Reprise(1_000))
        m.ajouter(Pause(10_000))
        m.ajouter(Pause(20_000))
        m.ajouter(Reprise(30_000))
        m.ajouter(Reprise(40_000))
        assertEquals(20_000 + 10_000, m.bilan(50_000).dureeMs)
    }

    @Test
    fun `une pause pendant une coupure solde la coupure`() {
        val m = Moteur(Sport.VELO, 0)
        m.rouler(0..30, 5.0)
        m.ajouter(Pause(90_000))
        m.ajouter(Reprise(100_000))
        m.rouler(101..110, 5.0, 400.0)
        assertEquals(1, m.bilan().pertesGps)
        assertEquals(60_000, m.bilan().dureeSansGpsMs)
    }

    @Test
    fun `une recherche du gps qui dure compte comme une coupure`() {
        val m = Moteur(Sport.RANDO, 0)
        for (s in 0..7_200) m.ajouter(CompteurPas(s * 1000L, s * 2L))
        val direct = m.bilan()
        assertEquals(EtatGps.RECHERCHE, direct.etatGps)
        assertEquals(1, direct.pertesGps)
        assertEquals(7_200_000, direct.coupureEnCoursMs)
        m.ajouter(Pause(7_200_000))
        val b = m.bilan()
        assertEquals(1, b.pertesGps)
        assertEquals(7_200_000, b.dureeSansGpsMs)
        assertEquals(14_400 * 0.7, b.distanceEstimeeM, 1.0)
        assertEquals(b.distanceEstimeeM, b.distanceM)
        b.kilometres.forEach { assertEquals(720_000.0, it.dureeMs.toDouble(), 8_000.0) }
    }

    @Test
    fun `le gps absent apres une pause est signale et estime`() {
        fun jouer(pause: Boolean): Bilan {
            val m = Moteur(Sport.SKI, 0)
            var t = 0
            fun tour(gps: Boolean) = repeat(600) {
                t++
                val i = it + 1
                m.ajouter(Pression(t * 1000L, pressionHpa(if (i <= 300) 2_000.0 + i else 2_600.0 - i)))
                if (gps) m.ajouter(fix(t, if (i <= 300) i * 4.0 else 2_400 - i * 4.0, 4.0))
            }
            tour(true)
            if (pause) {
                m.ajouter(Pause(t * 1000L))
                t += 600
                m.ajouter(Reprise(t * 1000L))
            }
            tour(false)
            tour(true)
            return m.bilan()
        }
        val sans = jouer(pause = false)
        val avec = jouer(pause = true)
        assertEquals(2_400.0, avec.distanceEstimeeM, 200.0)
        assertEquals(sans.distanceEstimeeM, avec.distanceEstimeeM, 30.0)
        assertEquals(1, avec.pertesGps)
        assertEquals(600_000.0, avec.dureeSansGpsMs.toDouble(), 2_000.0)
        assertEquals(600_000, avec.dureePausesMs)
    }

    @Test
    fun `une pause remarque un vrai deplacement, pas une mesure isolee`() {
        val m = Moteur(Sport.SKI, 0)
        m.rouler(0..30, 5.0)
        m.ajouter(Pause(31_000))
        for (s in 32..300) {
            m.ajouter(fix(s, if (s % 20 == 0) 5_000.0 else 150.0))
            m.ajouter(Pression(s * 1000L, pressionHpa(if (s % 20 == 0) 2_300.0 else 2_000.0)))
        }
        assertEquals(false, m.bilan().bougeEnPause)
        for (s in 301..320) m.ajouter(Pression(s * 1000L, pressionHpa(2_080.0)))
        assertTrue(m.bilan().bougeEnPause)
        m.ajouter(Reprise(400_000))
        m.ajouter(Pause(401_000))
        for (s in 402..420) m.ajouter(fix(s, 150.0))
        assertEquals(false, m.bilan().bougeEnPause)
        for (s in 421..440) m.ajouter(fix(s, 600.0))
        assertTrue(m.bilan().bougeEnPause)
        assertEquals(39_000, m.bilan(440_000).pauseEnCoursMs)
        assertEquals(369_000 + 39_000, m.bilan(440_000).dureePausesMs)
    }

    @Test
    fun `une ligne droite reguliere est mesuree au metre pres`() {
        val m = Moteur(Sport.VELO, 0)
        m.rouler(0..600, 10.0)
        val b = m.bilan()
        assertEquals(6_000.0, b.distanceM, 10.0)
        assertEquals(6, b.kilometres.size + if (b.distanceM < 6_000) 1 else 0)
        b.kilometres.forEach { assertEquals(100_000.0, it.dureeMs.toDouble(), 1_500.0) }
        assertEquals(36.0, b.vitesseMoyenneMs * 3.6, 0.2)
    }

    @Test
    fun `les kilometres franchis pendant une coupure sont repartis`() {
        val m = Moteur(Sport.VELO, 0)
        m.rouler(0..50, 10.0)
        m.ajouter(fix(350, 3_500.0, 10.0))
        val b = m.bilan()
        assertEquals(listOf(1, 2, 3), b.kilometres.map { it.numero })
        b.kilometres.forEach { assertEquals(100_000.0, it.dureeMs.toDouble(), 2_000.0) }
        assertEquals(3_000.0, b.distanceEstimeeM, 10.0)
    }

    @Test
    fun `un retour gps a une distance impossible n'est pas compte`() {
        val m = Moteur(Sport.RANDO, 0)
        m.rouler(0..60, 1.2)
        m.ajouter(fix(90, 50_000.0, 1.2))
        assertTrue(m.bilan().distanceM < 80)
    }

    @Test
    fun `les pas estiment la distance pendant une coupure en rando`() {
        val m = Moteur(Sport.RANDO, 0)
        for (s in 0..600) {
            m.ajouter(fix(s, s * 1.2, 1.2))
            m.ajouter(CompteurPas(s * 1000L + 1, 1_000L + s * 2))
        }
        for (s in 601..1_200) m.ajouter(CompteurPas(s * 1000L + 1, 1_000L + s * 2))
        m.ajouter(fix(1_201, 730.0, 1.2))
        assertEquals(720.0, m.bilan().distanceEstimeeM, 40.0)
    }

    @Test
    fun `le compteur de pas survit a un redemarrage du telephone`() {
        val m = Moteur(Sport.MARCHE, 0)
        listOf(5_000L, 5_100L, 20L, 70L).forEachIndexed { i, n -> m.ajouter(CompteurPas(i * 1000L, n)) }
        assertEquals(170, m.bilan().pas)
    }

    @Test
    fun `un saut de pression ne cree pas de denivele`() {
        val m = Moteur(Sport.SKI, 0)
        for (s in 0..300) m.ajouter(Pression(s * 1000L, pressionHpa(2_000.0) - if (s in 100..200) 8.0 else 0.0))
        assertEquals(0.0, m.bilan().deniveleMonteeM, 1.0)
        assertEquals(0.0, m.bilan().deniveleDescenteM, 1.0)
        assertTrue(m.bilan().segments.isEmpty())
    }

    @Test
    fun `la panne du barometre en route bascule sur le gps`() {
        val m = Moteur(Sport.RANDO, 0)
        for (s in 0..2_000) {
            val altitude = 1_000.0 + s * 0.2
            if (s < 1_000) m.ajouter(Pression(s * 1000L, pressionHpa(altitude + 70)))
            m.ajouter(fix(s, s * 1.0, 1.0).copy(tempsMs = s * 1000L + 1, altitudeM = altitude, precisionAltitudeM = 3.0))
        }
        val b = m.bilan()
        assertEquals(400.0, b.deniveleMonteeM, 25.0)
        assertEquals(0.0, b.deniveleDescenteM, 1.0)
        assertEquals(1_400.0, b.altitudeMaxM!!, 10.0)
    }

    @Test
    fun `le barometre est cale sur l'altitude gps`() {
        val m = Moteur(Sport.RANDO, 0)
        for (s in 0..300) {
            m.ajouter(Pression(s * 1000L, pressionHpa(1_250.0)))
            m.ajouter(fix(s, 0.0, 0.0).copy(altitudeM = 1_180.0, precisionAltitudeM = 5.0))
        }
        assertEquals(1_180.0, m.bilan().altitudeM!!, 0.5)
        assertEquals(1_180.0, m.bilan().altitudeMaxM!!, 0.5)
    }

    @Test
    fun `une pointe isolee de vitesse est ignoree`() {
        val m = Moteur(Sport.SKI, 0)
        m.rouler(0..60, 10.0)
        m.ajouter(fix(61, 610.0, 38.0))
        m.ajouter(fix(62, 620.0, 10.0))
        assertEquals(10.0, m.bilan().vitesseMaxMs, 0.1)
    }

    @Test
    fun `mesures en double, en retard ou absurdes sont ignorees`() {
        val propre = Moteur(Sport.VELO, 0).apply { rouler(0..100, 5.0) }
        val sale = Moteur(Sport.VELO, 0)
        for (s in 0..100) {
            sale.ajouter(fix(s, s * 5.0, 5.0))
            sale.ajouter(fix(s, s * 5.0, 5.0))
            sale.ajouter(fix(s - 5, 9_999.0, 5.0))
            sale.ajouter(PositionGps(s * 1000L + 1, Double.NaN, 6.0, 4.0))
            sale.ajouter(PositionGps(s * 1000L + 2, 45.0, 6.0, 0.0))
            sale.ajouter(PositionGps(s * 1000L + 3, 145.0, 6.0, 3.0))
            sale.ajouter(Pression(s * 1000L, 0.0))
        }
        assertEquals(propre.bilan().distanceM, sale.bilan().distanceM, 1e-6)
        assertNull(sale.bilan().altitudeM)
    }

    @Test
    fun `des donnees aleatoires ne cassent jamais les invariants`() {
        for (graine in 1L..40L) {
            val alea = Random(graine)
            val m = Moteur(Sport.entries[alea.nextInt(4)], 0)
            var temps = 0L
            var distance = 0.0
            repeat(2_000) {
                temps += alea.nextInt(30_000) - 2_000
                m.ajouter(
                    when (alea.nextInt(12)) {
                        0 -> Pause(temps)
                        1 -> Reprise(temps)
                        in 2..4 -> Pression(temps, 500 + alea.nextDouble() * 600)
                        in 5..6 -> CompteurPas(temps, alea.nextInt(100_000).toLong())
                        else -> fix(0, alea.nextGaussian() * 3_000, abs(alea) * 20, 1 + abs(alea) * 60, alea.nextGaussian() * 3_000)
                            .copy(tempsMs = temps, altitudeM = alea.nextGaussian() * 3_000)
                    },
                )
                val b = m.bilan()
                assertTrue(b.distanceM.isFinite() && b.distanceM >= distance)
                assertTrue(b.distanceEstimeeM <= b.distanceM + 1e-6)
                assertTrue(b.dureeMs >= 0 && b.dureeMouvementMs in 0..b.dureeMs) { "mouvement ${b.dureeMouvementMs} / ${b.dureeMs}" }
                assertTrue(b.deniveleMonteeM >= 0 && b.deniveleDescenteM >= 0)
                assertTrue(b.vitesseMaxMs <= 45)
                assertTrue(b.segments.all { it.dureeMs >= 0 && it.distanceM >= 0 })
                assertTrue(b.kilometres.all { it.dureeMs >= 0 })
                distance = b.distanceM
            }
        }
    }

    private fun abs(alea: Random) = alea.nextDouble()
}
