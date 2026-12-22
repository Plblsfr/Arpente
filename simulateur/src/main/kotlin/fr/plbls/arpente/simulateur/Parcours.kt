package fr.plbls.arpente.simulateur

import fr.plbls.arpente.moteur.Coordonnees
import fr.plbls.arpente.moteur.Sport
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class Instant(
    val seconde: Int,
    val position: Coordonnees,
    val altitudeM: Double,
    val vitesseMs: Double,
    val capDeg: Double,
    val distanceM: Double,
    val pas: Double,
)

class Parcours(val sport: Sport, val instants: List<Instant>, val nbDescentes: Int, val nbRemontees: Int) {
    val dureeS get() = instants.last().seconde
    val distanceM get() = instants.last().distanceM
    val monteeM get() = instants.zipWithNext { a, b -> max(0.0, b.altitudeM - a.altitudeM) }.sum()
    val descenteM get() = instants.zipWithNext { a, b -> max(0.0, a.altitudeM - b.altitudeM) }.sum()
    val vitesseMaxMs get() = instants.maxOf { it.vitesseMs }
    val dureeMouvementS get() = instants.count { it.vitesseMs >= sport.seuilMouvementMs }
    val pas get() = instants.last().pas.toLong()
}

class Traceur(private val sport: Sport, depart: Coordonnees, altitudeM: Double) {
    private var position = depart
    private var altitude = altitudeM
    private var vitesse = 0.0
    private var cap = 0.0
    private var distance = 0.0
    private var pas = 0.0
    private var seconde = 0
    private var descentes = 0
    private var remontees = 0
    private val instants = mutableListOf(Instant(0, position, altitude, 0.0, 0.0, 0.0, 0.0))

    fun arret(dureeS: Int) = apply {
        repeat(dureeS) { avancer(0.0, 0.0, cap) }
    }

    fun avancer(
        dureeS: Int,
        vitesseMs: Double,
        pente: Double,
        capDeg: Double,
        lacetsDeg: Double = 0.0,
        periodeS: Int = 60,
        variation: Double = 0.1,
    ) = apply {
        for (t in 0 until dureeS) {
            val freinage = min(1.0, (dureeS - t) / 6.0)
            val visee = vitesseMs * (1 + variation * sin(t * 0.13)) * freinage
            val virage = lacetsDeg * sin(2 * Math.PI * t / periodeS)
            avancer(visee, pente, capDeg + virage)
        }
    }

    fun remontee(deniveleM: Double, vitesseMs: Double, pente: Double, capDeg: Double) = apply {
        remontees++
        avancer((deniveleM / (vitesseMs * pente)).toInt(), vitesseMs, pente, capDeg, variation = 0.0)
    }

    fun descente(deniveleM: Double, vitesseMs: Double, pente: Double, capDeg: Double, suite: Boolean = false) = apply {
        if (!suite) descentes++
        val but = altitude - deniveleM
        var t = 0
        while (altitude > but) {
            val modulation = 1 + 0.25 * sin(t * 0.05) + 0.1 * sin(t * 0.31)
            val freinage = min(1.0, max(0.15, (altitude - but) / 25))
            avancer(vitesseMs * modulation * freinage, -pente, capDeg + 50 * sin(2 * Math.PI * t / 14))
            t++
        }
    }

    private fun avancer(visee: Double, pente: Double, capDeg: Double) {
        val acceleration = if (sport.pedestre) 1.0 else 2.5
        vitesse += (visee - vitesse).coerceIn(-acceleration, acceleration)
        cap = (capDeg % 360 + 360) % 360
        val angle = Math.toRadians(cap)
        position = position.decaler(vitesse * sin(angle), vitesse * cos(angle))
        altitude += vitesse * pente
        distance += vitesse
        if (sport.pedestre && vitesse > 0.2) pas += vitesse / (0.72 - min(0.2, abs(pente) * 0.5))
        seconde++
        instants += Instant(seconde, position, altitude, vitesse, cap, distance, pas)
    }

    fun terminer() = Parcours(sport, instants.toList(), descentes, remontees)
}

object ParcoursTypes {
    private val VAL_THORENS = Coordonnees(45.2980, 6.5800)
    private val ANNECY = Coordonnees(45.8992, 6.1294)

    fun marche() = Traceur(Sport.MARCHE, ANNECY, 447.0)
        .arret(20)
        .avancer(900, 1.4, 0.0, 40.0, lacetsDeg = 30.0, periodeS = 200)
        .arret(90)
        .avancer(1_200, 1.5, 0.01, 130.0, lacetsDeg = 45.0, periodeS = 150)
        .arret(45)
        .avancer(1_100, 1.35, -0.01, 250.0, lacetsDeg = 20.0, periodeS = 300)
        .terminer()

    fun rando() = Traceur(Sport.RANDO, ANNECY, 950.0)
        .arret(30)
        .avancer(3_600, 0.95, 0.18, 90.0, lacetsDeg = 70.0, periodeS = 120)
        .arret(300)
        .avancer(2_400, 0.8, 0.24, 60.0, lacetsDeg = 80.0, periodeS = 90)
        .arret(1_800)
        .avancer(600, 1.1, -0.05, 200.0, lacetsDeg = 30.0)
        .avancer(400, 0.9, 0.10, 220.0, lacetsDeg = 30.0)
        .avancer(4_200, 1.15, -0.20, 260.0, lacetsDeg = 70.0, periodeS = 110)
        .terminer()

    fun velo() = Traceur(Sport.VELO, ANNECY, 460.0)
        .arret(15)
        .avancer(1_500, 7.5, 0.0, 180.0, lacetsDeg = 25.0, periodeS = 240)
        .arret(40)
        .avancer(2_700, 3.6, 0.07, 110.0, lacetsDeg = 80.0, periodeS = 180)
        .arret(300)
        .avancer(900, 12.5, -0.06, 290.0, lacetsDeg = 70.0, periodeS = 60)
        .avancer(1_200, 8.0, 0.003, 0.0, lacetsDeg = 20.0, periodeS = 200)
        .terminer()

    fun ski() = Traceur(Sport.SKI, VAL_THORENS, 2_300.0)
        .arret(120)
        .remontee(500.0, 5.0, 0.35, 160.0)
        .arret(90)
        .descente(500.0, 11.0, 0.26, 340.0)
        .arret(240)
        .remontee(700.0, 6.0, 0.45, 200.0)
        .arret(60)
        .descente(300.0, 13.0, 0.30, 30.0)
        .arret(200)
        .descente(400.0, 9.0, 0.22, 10.0, suite = true)
        .arret(2_700)
        .remontee(160.0, 2.8, 0.22, 120.0)
        .arret(30)
        .descente(160.0, 8.0, 0.18, 300.0)
        .arret(150)
        .remontee(500.0, 5.0, 0.35, 160.0)
        .arret(90)
        .descente(500.0, 15.0, 0.28, 340.0)
        .arret(60)
        .terminer()

    fun skiDeRando() = Traceur(Sport.SKI, VAL_THORENS, 1_800.0)
        .arret(60)
        .avancer(6_000, 0.75, 0.18, 150.0, lacetsDeg = 60.0, periodeS = 240)
        .arret(900)
        .descente(800.0, 8.0, 0.25, 330.0)
        .arret(30)
        .terminer()

    fun immobile(sport: Sport, dureeS: Int) = Traceur(sport, ANNECY, 450.0).arret(dureeS).terminer()

    fun type(sport: Sport) = when (sport) {
        Sport.MARCHE -> marche()
        Sport.RANDO -> rando()
        Sport.VELO -> velo()
        Sport.SKI -> ski()
    }
}
