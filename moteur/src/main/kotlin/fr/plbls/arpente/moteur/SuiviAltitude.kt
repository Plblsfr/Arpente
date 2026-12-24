package fr.plbls.arpente.moteur

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

internal class SuiviAltitude(sport: Sport) {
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
    private val calage = CalageAltitude()

    private val fenetreGps = ArrayDeque<Double>()
    private var gps: PointAltitude? = null

    private val etendueBaro = Etendue()
    private val etendueGps = Etendue()
    private val recentes = ArrayDeque<PointAltitude>()

    private val dernieresFines = ArrayDeque<PointAltitude>()
    private var varianceAgitation = 0.0
    private var nbAgitations = 0

    private val seuilCalmeM = if (sport == Sport.SKI) SEUIL_BARO_SKI_M else SEUIL_BARO_M
    private val finsBarometre = Zigzag(seuilCalmeM, 0.5)
    private val grands = Zigzag(SEUIL_TRONCON_M, 4.0)
    private val finsGps = Zigzag(SEUIL_GPS_M, 0.5)

    val echelle get() = calage.echelle
    val cumulBrutM get() = finsBarometre.monteeM + finsBarometre.descenteM + finsGps.monteeM + finsGps.descenteM
    val monteeM get() = echelle * finsBarometre.monteeM + finsGps.monteeM
    val descenteM get() = echelle * finsBarometre.descenteM + finsGps.descenteM
    val tronconsTermines get() = grands.termines
    val tronconEnCours get() = grands.enCours
    val parBarometre get() = source == Source.BAROMETRE

    val altitudeM: Double?
        get() = courante?.let { if (source == Source.BAROMETRE) calage.corriger(it.altitudeM) else it.altitudeM }

    val altitudeMinM get() = listOfNotNull(calage.corriger(etendueBaro.min), etendueGps.min).min().fini()
    val altitudeMaxM get() = listOfNotNull(calage.corriger(etendueBaro.max), etendueGps.max).max().fini()

    val grimpe get() = parBarometre && gainDepuis(20_000) >= 0.8 && gainDepuis(FENETRE_MS) in 6.0..60.0

    private fun gainDepuis(ms: Long): Double {
        val fin = recentes.lastOrNull() ?: return 0.0
        return fin.altitudeM - recentes.first { fin.tempsMs - it.tempsMs <= ms }.altitudeM
    }

    val vitesseVerticaleMs: Double
        get() {
            val fin = recentes.lastOrNull() ?: return 0.0
            val debut = recentes.first { fin.tempsMs - it.tempsMs <= 30_000 }
            val duree = fin.tempsMs - debut.tempsMs
            return if (duree < 5_000) 0.0 else (if (parBarometre) echelle else 1.0) * (fin.altitudeM - debut.altitudeM) * 1000 / duree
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
            calage.observer(p.tempsMs, b.altitudeM, altitude, max(5.0, p.precisionAltitudeM ?: 10.0))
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
        if (nouvelle != source || reprise) {
            fenetreFine.clear()
            dernieresFines.clear()
        }
        val fine = if (nouvelle == Source.BAROMETRE) fenetreFine.glisser(point.altitudeM, 9) else point.altitudeM
        if (nouvelle == Source.BAROMETRE) adapterAuVent(PointAltitude(point.tempsMs, fine))
        if (nouvelle != source || reprise) {
            fins.recaler(fine)
            grands.recaler(point.altitudeM)
            recentes.clear()
        }
        grands.seuilM = if (nouvelle == Source.BAROMETRE) max(SEUIL_TRONCON_M, 1.5 * finsBarometre.seuilM) else SEUIL_TRONCON_GPS_M
        reprise = false
        source = nouvelle
        courante = point
        fins.observer(point.tempsMs, fine)
        grands.observer(point.tempsMs, point.altitudeM)
        recentes.addLast(point)
        while (point.tempsMs - recentes.first().tempsMs > FENETRE_MS) recentes.removeFirst()
    }

    private fun adapterAuVent(fine: PointAltitude) {
        dernieresFines.addLast(fine)
        while (fine.tempsMs - dernieresFines.first().tempsMs > 2 * ECART_AGITATION_MS) dernieresFines.removeFirst()
        if (fine.tempsMs - dernieresFines.first().tempsMs < 2 * ECART_AGITATION_MS - 5_000) return
        val milieu = dernieresFines.first { fine.tempsMs - it.tempsMs <= ECART_AGITATION_MS }
        val courbure = fine.altitudeM - 2 * milieu.altitudeM + dernieresFines.first().altitudeM
        varianceAgitation += (courbure * courbure - varianceAgitation) / min(++nbAgitations, MEMOIRE_AGITATION)
        finsBarometre.seuilM = (AGITATION_VERS_SEUIL * sqrt(varianceAgitation)).coerceIn(seuilCalmeM, SEUIL_BARO_VENT_M)
    }

    private fun Double.fini() = takeIf { it.isFinite() }

    private companion object {
        const val SEUIL_BARO_M = 3.0
        const val SEUIL_BARO_SKI_M = 8.0
        const val AGITATION_VERS_SEUIL = 5.0
        const val SEUIL_BARO_VENT_M = 30.0
        const val ECART_AGITATION_MS = 10_000L
        const val MEMOIRE_AGITATION = 300
        const val SEUIL_GPS_M = 12.0
        const val SEUIL_TRONCON_M = 25.0
        const val SEUIL_TRONCON_GPS_M = 40.0
        const val VITESSE_VERTICALE_MAX_MS = 20.0
        const val LISSAGE_GPS_S = 15.0
        const val DELAI_BARO_MS = 30_000L
        const val FENETRE_MS = 120_000L
    }
}

internal fun ArrayDeque<Double>.glisser(valeur: Double, taille: Int): Double {
    addLast(valeur)
    if (size > taille) removeFirst()
    return sorted()[size / 2]
}
