package fr.plbls.arpente.moteur

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

internal class SuiviAltitude {
    private enum class Source { BAROMETRE, GPS }

    private class Etendue {
        var min = Double.POSITIVE_INFINITY
        var max = Double.NEGATIVE_INFINITY
        fun observer(valeur: Double) {
            min = min(min, valeur)
            max = max(max, valeur)
        }
    }

    private var source: Source? = null
    private var courante: PointAltitude? = null
    private var reprise = false

    private val fenetreBaro = ArrayDeque<Double>()
    private val fenetreFine = ArrayDeque<Double>()
    private var baro: PointAltitude? = null
    private var sautsAbsorbesM = 0.0
    private var calageM = 0.0
    private var nbCalages = 0

    private val fenetreGps = ArrayDeque<Double>()
    private var gps: PointAltitude? = null

    private val etendueBaro = Etendue()
    private val etendueGps = Etendue()
    private val recentes = ArrayDeque<PointAltitude>()

    private val finsBarometre = Zigzag(SEUIL_BARO_M, 0.5)
    private val grands = Zigzag(SEUIL_TRONCON_M, 4.0)
    private val finsGps = Zigzag(SEUIL_GPS_M, 0.5)

    val monteeM get() = finsBarometre.monteeM + finsGps.monteeM
    val descenteM get() = finsBarometre.descenteM + finsGps.descenteM
    val tronconsTermines get() = grands.termines
    val tronconEnCours get() = grands.enCours
    val parBarometre get() = source == Source.BAROMETRE

    val altitudeM: Double?
        get() = courante?.let { if (source == Source.BAROMETRE) baroCaleeM(it.altitudeM) else it.altitudeM }

    val altitudeMinM get() = listOfNotNull(baroCaleeM(etendueBaro.min), etendueGps.min).min().fini()
    val altitudeMaxM get() = listOfNotNull(baroCaleeM(etendueBaro.max), etendueGps.max).max().fini()

    val vitesseVerticaleMs: Double
        get() {
            val debut = recentes.firstOrNull() ?: return 0.0
            val fin = recentes.last()
            val duree = fin.tempsMs - debut.tempsMs
            return if (duree < 5_000) 0.0 else (fin.altitudeM - debut.altitudeM) * 1000 / duree
        }

    fun surPression(p: Pression) {
        if (p.hPa !in 300.0..1100.0) return
        val precedente = baro
        if (precedente != null && p.tempsMs <= precedente.tempsMs) return
        if (precedente != null && p.tempsMs - precedente.tempsMs > 10_000) fenetreBaro.clear()
        val brute = fenetreBaro.glisser(altitudeBarometriqueM(p.hPa), 5)
        if (precedente != null) {
            val dt = max(1.0, (p.tempsMs - precedente.tempsMs) / 1000.0)
            val ecart = brute + sautsAbsorbesM - precedente.altitudeM
            if (abs(ecart) / dt > VITESSE_VERTICALE_MAX_MS) sautsAbsorbesM -= ecart
        }
        val point = PointAltitude(p.tempsMs, brute + sautsAbsorbesM)
        baro = point
        etendueBaro.observer(point.altitudeM)
        publier(point, Source.BAROMETRE)
    }

    fun surPosition(p: PositionGps, immobile: Boolean) {
        val altitude = p.altitudeM ?: return
        if (altitude !in -500.0..9_000.0 || (p.precisionAltitudeM ?: 0.0) > 30) return
        val precedente = gps
        val brute = fenetreGps.glisser(altitude, 9)
        val dt = precedente?.let { (p.tempsMs - it.tempsMs) / 1000.0 } ?: 0.0
        val lissee = if (precedente == null || dt > 60) brute
        else precedente.altitudeM + (1 - exp(-dt / LISSAGE_GPS_S)) * (brute - precedente.altitudeM)
        val point = PointAltitude(p.tempsMs, lissee)
        gps = point

        val b = baro
        if (b != null && abs(p.tempsMs - b.tempsMs) < DELAI_BARO_MS) {
            val ecart = altitude - b.altitudeM
            if (nbCalages < 30 || abs(ecart - calageM) < 100) {
                nbCalages++
                calageM += (ecart - calageM) / min(nbCalages, 600)
            }
        } else {
            etendueGps.observer(lissee)
            finsGps.seuilM = max(SEUIL_GPS_M, 2.5 * (p.precisionAltitudeM ?: 0.0))
            if (immobile && source == Source.GPS) reprise = true else publier(point, Source.GPS)
        }
    }

    fun surReprise() {
        reprise = true
        recentes.clear()
        gps = null
        fenetreGps.clear()
        fenetreBaro.clear()
    }

    private fun publier(point: PointAltitude, nouvelle: Source) {
        val fins = if (nouvelle == Source.BAROMETRE) finsBarometre else finsGps
        if (nouvelle != source || reprise) fenetreFine.clear()
        val fine = if (nouvelle == Source.BAROMETRE) fenetreFine.glisser(point.altitudeM, 9) else point.altitudeM
        if (nouvelle != source || reprise) {
            fins.recaler(fine)
            grands.recaler(point.altitudeM)
            recentes.clear()
        }
        grands.seuilM = if (nouvelle == Source.BAROMETRE) SEUIL_TRONCON_M else SEUIL_TRONCON_GPS_M
        reprise = false
        source = nouvelle
        courante = point
        fins.observer(point.tempsMs, fine)
        grands.observer(point.tempsMs, point.altitudeM)
        recentes.addLast(point)
        while (point.tempsMs - recentes.first().tempsMs > 30_000) recentes.removeFirst()
    }

    private fun baroCaleeM(altitude: Double) = if (nbCalages == 0) altitude else altitude + calageM

    private fun Double.fini() = takeIf { it.isFinite() }

    private companion object {
        const val SEUIL_BARO_M = 3.0
        const val SEUIL_GPS_M = 12.0
        const val SEUIL_TRONCON_M = 25.0
        const val SEUIL_TRONCON_GPS_M = 40.0
        const val VITESSE_VERTICALE_MAX_MS = 20.0
        const val LISSAGE_GPS_S = 15.0
        const val DELAI_BARO_MS = 30_000L
    }
}

internal fun ArrayDeque<Double>.glisser(valeur: Double, taille: Int): Double {
    addLast(valeur)
    if (size > taille) removeFirst()
    return sorted()[size / 2]
}
