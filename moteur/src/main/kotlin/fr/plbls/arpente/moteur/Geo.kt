package fr.plbls.arpente.moteur

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

const val RAYON_TERRE_M = 6_371_008.8

data class Coordonnees(val latitude: Double, val longitude: Double) {
    fun distanceM(autre: Coordonnees): Double {
        val lat1 = Math.toRadians(latitude)
        val lat2 = Math.toRadians(autre.latitude)
        val dLat = lat2 - lat1
        val dLon = Math.toRadians(autre.longitude - longitude)
        val a = sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLon / 2).pow(2)
        return 2 * RAYON_TERRE_M * asin(min(1.0, sqrt(a)))
    }

    fun decaler(estM: Double, nordM: Double) = Coordonnees(
        latitude + nordM / METRES_PAR_DEGRE,
        longitude + estM / (METRES_PAR_DEGRE * cos(Math.toRadians(latitude))),
    )

    fun ecartEstM(autre: Coordonnees) =
        (autre.longitude - longitude) * METRES_PAR_DEGRE * cos(Math.toRadians(latitude))

    fun ecartNordM(autre: Coordonnees) = (autre.latitude - latitude) * METRES_PAR_DEGRE

    companion object {
        const val METRES_PAR_DEGRE = PI * RAYON_TERRE_M / 180
    }
}

fun altitudeBarometriqueM(hPa: Double) = 44_330.77 * (1 - (hPa / 1013.25).pow(0.190263))
