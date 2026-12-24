package fr.plbls.arpente.simulateur

import fr.plbls.arpente.moteur.CompteurPas
import fr.plbls.arpente.moteur.Mesure
import fr.plbls.arpente.moteur.PositionGps
import fr.plbls.arpente.moteur.Pression
import java.util.Random
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

data class Reglages(
    val graine: Long = 1,
    val coupures: List<IntRange> = emptyList(),
    val multitrajets: List<IntRange> = emptyList(),
    val multitrajetM: Double = 150.0,
    val barometre: Boolean = true,
    val doppler: Boolean = true,
    val compteurPas: Boolean = true,
    val bruitGpsM: Double = 3.0,
    val bruitAltitudeGpsM: Double = 8.0,
    val deriveMeteoHpaParHeure: Double = 0.4,
    val rafales: Boolean = true,
    val ventHpa: Double = 0.0,
    val temperatureMerC: Double = 15.0,
    val premierFixS: Int = 8,
)

fun capter(parcours: Parcours, reglages: Reglages, debutMs: Long): List<Mesure> {
    val alea = Random(reglages.graine)
    val est = GaussMarkov(alea, reglages.bruitGpsM, 60.0)
    val nord = GaussMarkov(alea, reglages.bruitGpsM, 60.0)
    val vertical = GaussMarkov(alea, reglages.bruitAltitudeGpsM, 90.0)
    val vent = GaussMarkov(Random(reglages.graine + 1_000), reglages.ventHpa, 10.0)
    val pasInitiaux = 41_250L
    val mesures = mutableListOf<Mesure>()
    var retourGps = reglages.premierFixS
    var pressionRafale = 0.0

    for (i in parcours.instants) {
        val tempsMs = debutMs + i.seconde * 1000L
        est.suivant()
        nord.suivant()
        vertical.suivant()
        vent.suivant()

        if (reglages.barometre) {
            if (reglages.rafales && alea.nextDouble() < 0.002) pressionRafale = -0.6
            else if (alea.nextDouble() < 0.5) pressionRafale = 0.0
            val hPa = pressionHpa(i.altitudeM, reglages.temperatureMerC) +
                reglages.deriveMeteoHpaParHeure * i.seconde / 3600 +
                alea.nextGaussian() * 0.03 + pressionRafale + vent.valeur
            mesures += Pression(tempsMs + 40, hPa)
        }
        if (reglages.compteurPas && parcours.sport.pedestre) {
            mesures += CompteurPas(tempsMs + 60, pasInitiaux + i.pas.toLong())
        }

        if (reglages.coupures.any { i.seconde in it }) {
            retourGps = i.seconde + 1
            continue
        }
        if (i.seconde < reglages.premierFixS) continue
        val depuisRetour = i.seconde - retourGps
        val degradation = 1 + 6 * exp(-depuisRetour / 5.0)
        val multitrajet = if (reglages.multitrajets.any { i.seconde in it }) reglages.multitrajetM else 0.0
        val position = i.position.decaler(
            est.valeur * degradation + alea.nextGaussian() * 0.6 + multitrajet,
            nord.valeur * degradation + alea.nextGaussian() * 0.6,
        )
        val arrete = i.vitesseMs < 0.2
        mesures += PositionGps(
            tempsMs = tempsMs + alea.nextInt(30),
            latitude = position.latitude,
            longitude = position.longitude,
            precisionM = max(2.0, reglages.bruitGpsM * 1.5 * degradation * (0.8 + 0.4 * alea.nextDouble())),
            altitudeM = i.altitudeM + vertical.valeur + alea.nextGaussian(),
            precisionAltitudeM = reglages.bruitAltitudeGpsM * 1.2,
            vitesseMs = if (reglages.doppler) abs(i.vitesseMs + alea.nextGaussian() * 0.15) else null,
            capDeg = if (!reglages.doppler || arrete) null
            else ((i.capDeg + alea.nextGaussian() * 40 / max(1.0, i.vitesseMs)) % 360 + 360) % 360,
        )
    }
    return mesures.sortedBy { it.tempsMs }
}

fun pressionHpa(altitudeM: Double, temperatureMerC: Double = 15.0): Double {
    val gradient = 0.0065
    return 1013.25 * (1 - gradient * altitudeM / (temperatureMerC + 273.15)).pow(9.80665 / (287.05 * gradient))
}

private class GaussMarkov(private val alea: Random, private val ecartType: Double, constanteS: Double) {
    private val memoire = exp(-1 / constanteS)
    private val innovation = ecartType * sqrt(1 - memoire * memoire)
    var valeur = alea.nextGaussian() * ecartType
        private set

    fun suivant() {
        valeur = memoire * valeur + innovation * alea.nextGaussian()
    }
}
