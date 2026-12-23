package fr.plbls.arpente

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.plbls.arpente.moteur.Bilan
import fr.plbls.arpente.moteur.Sport

data class Statistique(val nom: String, val valeur: String)

fun principale(b: Bilan) = when (b.sport) {
    Sport.MARCHE, Sport.RANDO -> Statistique("Distance", distance(b.distanceM))
    Sport.VELO, Sport.SKI -> Statistique("Vitesse", vitesse(b.vitesseMs))
}

fun statistiquesEnDirect(b: Bilan): List<Statistique> = when (b.sport) {
    Sport.MARCHE -> listOf(
        Statistique("Durée", duree(b.dureeMs)),
        Statistique("Allure moyenne", allure(b.vitesseMoyenneMs)),
        Statistique("Pas", b.pas?.let(::entier) ?: "–"),
        Statistique("Cadence", b.cadencePasMin?.let { "${it.toInt()} pas/min" } ?: "–"),
        Statistique("Montée", hauteur(b.deniveleMonteeM)),
        Statistique("Altitude", hauteur(b.altitudeM)),
    )
    Sport.RANDO -> listOf(
        Statistique("Durée", duree(b.dureeMs)),
        Statistique("Altitude", hauteur(b.altitudeM)),
        Statistique("Montée", hauteur(b.deniveleMonteeM)),
        Statistique("Descente", hauteur(b.deniveleDescenteM)),
        Statistique("Vitesse verticale", ascension(b.vitesseVerticaleMs)),
        Statistique("Pas", b.pas?.let(::entier) ?: "–"),
    )
    Sport.VELO -> listOf(
        Statistique("Distance", distance(b.distanceM)),
        Statistique("Durée", duree(b.dureeMs)),
        Statistique("Moyenne", vitesse(b.vitesseMoyenneMs)),
        Statistique("Maximum", vitesseMax(b.vitesseMaxMs)),
        Statistique("Montée", hauteur(b.deniveleMonteeM)),
        Statistique("Altitude", hauteur(b.altitudeM)),
    )
    Sport.SKI -> listOf(
        Statistique("Descentes", b.descentes.size.toString()),
        Statistique("Dénivelé descendu", hauteur(b.deniveleDescenteM)),
        Statistique("Maximum", vitesseMax(b.vitesseMaxMs)),
        Statistique("Altitude", hauteur(b.altitudeM)),
        Statistique("Distance à ski", distance(b.distanceSansRemonteesM)),
        Statistique("Durée", duree(b.dureeMs)),
    )
}

fun statistiquesCompletes(b: Bilan): List<Statistique> = listOfNotNull(
    Statistique("Distance", distance(b.distanceM)),
    if (b.sport == Sport.SKI) Statistique("Distance à ski", distance(b.distanceSansRemonteesM)) else null,
    Statistique("Durée", duree(b.dureeMs)),
    Statistique("En mouvement", duree(b.dureeMouvementMs)),
    if (b.dureePausesMs >= 60_000) Statistique("En pause", duree(b.dureePausesMs)) else null,
    if (b.sport.pedestre) Statistique("Allure moyenne", allure(b.vitesseMoyenneMs)) else Statistique("Moyenne", vitesse(b.vitesseMoyenneMs)),
    Statistique("Maximum", vitesseMax(b.vitesseMaxMs)),
    Statistique("Montée", hauteur(b.deniveleMonteeM)),
    if (b.sport == Sport.SKI) Statistique("Dont remontées", hauteur(b.deniveleRemonteesM)) else null,
    Statistique("Descente", hauteur(b.deniveleDescenteM)),
    Statistique("Point haut", hauteur(b.altitudeMaxM)),
    Statistique("Point bas", hauteur(b.altitudeMinM)),
    b.pas?.let { Statistique("Pas", entier(it)) },
)

@Composable
fun GrilleStatistiques(
    statistiques: List<Statistique>,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium),
) = Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
    statistiques.chunked(2).forEach { paire ->
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            paire.forEach { s ->
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest, MaterialTheme.shapes.large)
                        .border(contour(), MaterialTheme.shapes.large)
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .semantics(mergeDescendants = true) {},
                ) {
                    Text(s.nom, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(s.valeur, style = style)
                }
            }
            if (paire.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}
