package fr.plbls.arpente

import fr.plbls.arpente.moteur.Sport
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private const val ABSENT = "–"

val Sport.nom
    get() = when (this) {
        Sport.MARCHE -> "Marche"
        Sport.RANDO -> "Randonnée"
        Sport.VELO -> "Vélo"
        Sport.SKI -> "Ski"
    }

fun distance(metres: Double) = when {
    metres < 1_000 -> "${metres.toInt()} m"
    metres < 100_000 -> String.format(Locale.FRANCE, "%.2f km", metres / 1_000)
    else -> String.format(Locale.FRANCE, "%.1f km", metres / 1_000)
}

fun duree(ms: Long): String {
    val s = ms / 1_000
    return if (s < 3_600) String.format(Locale.FRANCE, "%d:%02d", s / 60, s % 60)
    else String.format(Locale.FRANCE, "%d:%02d:%02d", s / 3_600, s / 60 % 60, s % 60)
}

fun vitesse(ms: Double?) = if (ms == null) ABSENT else String.format(Locale.FRANCE, "%.1f km/h", ms * 3.6)

fun vitesseMax(ms: Double) = vitesse(ms.takeIf { it > 0 })

fun allure(ms: Double): String {
    if (ms < 0.3) return ABSENT
    val s = (1_000 / ms).roundToInt()
    return String.format(Locale.FRANCE, "%d:%02d /km", s / 60, s % 60)
}

fun entier(valeur: Long): String = String.format(Locale.FRANCE, "%,d", valeur)

fun hauteur(metres: Double?) = if (metres == null) ABSENT else "${entier(metres.roundToLong())} m"

fun ascension(ms: Double) = "${entier((ms * 3_600 / 10).roundToLong() * 10)} m/h"

fun heure(ms: Long): String = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE).format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

fun nomSortie(sport: Sport, demo: Boolean) = if (demo) "${sport.nom}, démo" else sport.nom

fun dateLongue(ms: Long): String = DateTimeFormatter.ofPattern("EEEE d MMMM, HH:mm", Locale.FRANCE)
    .format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))
    .replaceFirstChar { it.titlecase(Locale.FRANCE) }
