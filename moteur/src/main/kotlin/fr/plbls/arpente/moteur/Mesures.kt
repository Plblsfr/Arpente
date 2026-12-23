package fr.plbls.arpente.moteur

enum class Sport(
    val vitesseMaxMs: Double,
    val seuilMouvementMs: Double,
    val accelerationMs2: Double,
    val pedestre: Boolean,
) {
    MARCHE(8.0, 0.5, 0.5, true),
    RANDO(8.0, 0.35, 0.5, true),
    VELO(35.0, 0.9, 1.2, false),
    SKI(45.0, 0.5, 2.0, false),
}

sealed interface Mesure {
    val tempsMs: Long
}

data class PositionGps(
    override val tempsMs: Long,
    val latitude: Double,
    val longitude: Double,
    val precisionM: Double,
    val altitudeM: Double? = null,
    val precisionAltitudeM: Double? = null,
    val vitesseMs: Double? = null,
    val capDeg: Double? = null,
) : Mesure

data class Pression(override val tempsMs: Long, val hPa: Double) : Mesure

data class CompteurPas(override val tempsMs: Long, val cumul: Long) : Mesure

data class Pause(override val tempsMs: Long, val interruption: Boolean = false) : Mesure

data class Reprise(override val tempsMs: Long) : Mesure
