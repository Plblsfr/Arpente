package fr.plbls.arpente.moteur

import kotlin.math.max

internal class CalageAltitude {
    private var referenceM = 0.0
    private var dernierMs: Long? = null
    private var decalageM = 0.0
    private var ecartEchelle = 0.0
    private var varDecalage = VARIANCE_DECALAGE_INITIALE
    private var covariance = 0.0
    private var varEchelle = ECHELLE_ECART_TYPE * ECHELLE_ECART_TYPE

    val echelle get() = 1 + ecartEchelle.coerceIn(-ECART_ECHELLE_MAX, ECART_ECHELLE_MAX)

    fun corriger(barometreM: Double) = referenceM + decalageM + echelle * (barometreM - referenceM)

    fun observer(tempsMs: Long, barometreM: Double, gpsM: Double, precisionM: Double) {
        val precedent = dernierMs
        if (precedent == null) referenceM = barometreM
        dernierMs = tempsMs
        val dt = max(0.001, (tempsMs - (precedent ?: tempsMs)) / 1000.0)
        varDecalage += DERIVE_METEO_M2_S * dt
        val x = barometreM - referenceM
        val bruit = precisionM * precisionM * max(1.0, CORRELATION_GPS_S / max(1.0, dt))
        val decalageX = varDecalage + covariance * x
        val echelleX = covariance + varEchelle * x
        val variance = decalageX + echelleX * x + bruit
        val innovation = gpsM - (barometreM + decalageM + ecartEchelle * x)
        decalageM += decalageX / variance * innovation
        ecartEchelle += echelleX / variance * innovation
        varDecalage -= decalageX * decalageX / variance
        covariance -= decalageX * echelleX / variance
        varEchelle -= echelleX * echelleX / variance
    }

    private companion object {
        const val VARIANCE_DECALAGE_INITIALE = 1e6
        const val ECHELLE_ECART_TYPE = 0.05
        const val ECART_ECHELLE_MAX = 0.12
        const val DERIVE_METEO_M2_S = 0.03
        const val CORRELATION_GPS_S = 300.0
    }
}
