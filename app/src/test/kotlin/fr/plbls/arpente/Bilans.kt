package fr.plbls.arpente

import fr.plbls.arpente.moteur.Moteur
import fr.plbls.arpente.moteur.Sport
import fr.plbls.arpente.simulateur.ParcoursTypes
import fr.plbls.arpente.simulateur.Reglages
import fr.plbls.arpente.simulateur.capter

const val DEBUT_MS = 1_766_400_000_000L

fun sortieSimulee(sport: Sport, jusquaS: Int = Int.MAX_VALUE, reglages: Reglages = Reglages(coupures = listOf(900..1_100))): Sortie {
    val moteur = Moteur(sport, DEBUT_MS)
    capter(ParcoursTypes.type(sport), reglages, DEBUT_MS)
        .takeWhile { it.tempsMs - DEBUT_MS <= jusquaS * 1000L }
        .forEach(moteur::ajouter)
    return Sortie("1", DEBUT_MS, moteur.bilan(), moteur.trace)
}
