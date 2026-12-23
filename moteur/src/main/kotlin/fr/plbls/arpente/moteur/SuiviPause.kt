package fr.plbls.arpente.moteur

import kotlin.math.abs

internal class SuiviPause {
    private var altitudeDepart: Double? = null
    private var positionDepart: Coordonnees? = null
    private var pressionsEloignees = 0
    private var positionsEloignees = 0

    var bouge = false
        private set

    fun surMesure(mesure: Mesure) {
        when (mesure) {
            is Pression -> if (mesure.hPa in 300.0..1100.0) {
                val altitude = altitudeBarometriqueM(mesure.hPa)
                val depart = altitudeDepart ?: altitude.also { altitudeDepart = it }
                pressionsEloignees = if (abs(altitude - depart) > ECART_VERTICAL_M) pressionsEloignees + 1 else 0
            }
            is PositionGps -> if (mesure.latitude in -90.0..90.0 && mesure.longitude in -180.0..180.0 && mesure.precisionM <= 20) {
                val position = Coordonnees(mesure.latitude, mesure.longitude)
                val depart = positionDepart ?: position.also { positionDepart = it }
                positionsEloignees = if (position.distanceM(depart) > ECART_HORIZONTAL_M) positionsEloignees + 1 else 0
            }
            is CompteurPas, is Pause, is Reprise -> Unit
        }
        if (pressionsEloignees >= CONFIRMATIONS || positionsEloignees >= CONFIRMATIONS) bouge = true
    }

    private companion object {
        const val ECART_VERTICAL_M = 50.0
        const val ECART_HORIZONTAL_M = 300.0
        const val CONFIRMATIONS = 10
    }
}
