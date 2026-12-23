package fr.plbls.arpente

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fr.plbls.arpente.moteur.PointTrace
import fr.plbls.arpente.moteur.Segment
import fr.plbls.arpente.moteur.Sport
import fr.plbls.arpente.moteur.TypeSegment
import kotlin.math.max

@Composable
fun EcranSortie(
    sortie: Sortie,
    surRetour: () -> Unit,
    surSuppression: () -> Unit,
    surPartage: () -> Unit,
    surEnregistrement: () -> Unit,
    surEnvoiBrut: () -> Unit,
    carte: @Composable (List<PointTrace>, Modifier) -> Unit = { trace, modifier -> Carte(trace, suivre = false, modifier) },
) {
    val b = sortie.bilan
    var confirmation by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).safeDrawingPadding().padding(horizontal = 20.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = surRetour) { Text("Retour") }
            TextButton(onClick = { confirmation = true }) { Text("Supprimer", color = MaterialTheme.colorScheme.error) }
        }
        TitreSurligne(nomSortie(b.sport, sortie.demo), b.sport.nom, Modifier.padding(top = 8.dp, bottom = 4.dp))
        Text(dateLongue(sortie.debutMs), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

        if (sortie.trace.size > 1) {
            carte(sortie.trace, Modifier.fillMaxWidth().height(380.dp).padding(vertical = 16.dp))
        }
        if (b.pertesGps > 0) TexteCoupures(b.pertesGps, b.dureeSansGpsMs, b.distanceEstimeeM)
        b.interruptions.forEach { TexteDiscret("Sortie interrompue de ${heure(it.debutMs)} à ${heure(it.finMs)} : rien n'a été mesuré.") }
        GrilleStatistiques(statistiquesCompletes(b), Modifier.padding(top = 8.dp))

        if (sortie.trace.count { it.altitudeM != null } > 1) {
            Titre("Profil d'altitude")
            Profil(sortie.trace, Modifier.fillMaxWidth().height(150.dp))
        }
        if (b.segments.isNotEmpty()) {
            Titre("Descentes et montées")
            b.segments.forEach { LigneSegment(it) }
        }
        if (b.sport != Sport.SKI && b.kilometres.isNotEmpty()) {
            Titre("Kilomètre par kilomètre")
            b.kilometres.forEach { LigneSimple("Km ${it.numero}", duree(it.dureeMs)) }
        }
        if (sortie.trace.isNotEmpty()) {
            Titre("Fichier GPX")
            Text(
                "Pour rouvrir la sortie dans une autre application.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BoutonContour("Enregistrer", Modifier.weight(1f), surEnregistrement)
                BoutonPlein("Partager", Modifier.weight(1f), surPartage)
            }
            Titre("Une mesure semble fausse ?")
            Text(
                "L'enregistrement brut permet de rejouer la sortie et de corriger l'application. Il contient votre parcours exact.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BoutonContour("Partager l'enregistrement brut", Modifier.fillMaxWidth().padding(top = 12.dp), surEnvoiBrut)
        }
        Column(Modifier.height(32.dp)) {}
    }

    if (confirmation) {
        AlertDialog(
            onDismissRequest = { confirmation = false },
            title = { Text("Supprimer cette sortie ?") },
            text = { Text("Elle sera effacée du téléphone, sans retour possible.", style = MaterialTheme.typography.bodyLarge) },
            confirmButton = { TextButton(onClick = { confirmation = false; surSuppression() }) { Text("Oui, supprimer") } },
            dismissButton = { TextButton(onClick = { confirmation = false }) { Text("Garder") } },
        )
    }
}

@Composable
private fun TexteCoupures(pertes: Int, dureeMs: Long, estimeeM: Double) = TexteDiscret(
    buildString {
        append(if (pertes == 1) "Une coupure GPS" else "$pertes coupures GPS")
        append(", ${duree(dureeMs)} au total.")
        if (estimeeM >= 1) append(" Sur la distance affichée, ${distance(estimeeM)} sont estimés.")
    },
)

@Composable
private fun TexteDiscret(texte: String) = Text(
    texte,
    Modifier.padding(bottom = 12.dp),
    style = MaterialTheme.typography.bodyLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun Titre(texte: String) = Text(
    texte,
    Modifier.padding(top = 28.dp, bottom = 12.dp).semantics { heading() },
    style = MaterialTheme.typography.headlineSmall,
)

@Composable
private fun LigneSegment(s: Segment) {
    val nom = when (s.type) {
        TypeSegment.DESCENTE -> "Descente"
        TypeSegment.DESCENTE_TRANSPORTEE -> "Descente en télécabine ou en véhicule"
        TypeSegment.REMONTEE_MECANIQUE -> "Remontée mécanique"
        TypeSegment.MONTEE -> "Montée"
    }
    val detail = if (s.type == TypeSegment.DESCENTE) "${duree(s.dureeMs)}, max ${vitesseMax(s.vitesseMaxMs)}" else duree(s.dureeMs)
    LigneSimple(nom, hauteur(s.deniveleM), detail)
}

@Composable
private fun LigneSimple(gauche: String, droite: String, detail: String? = null) = Column {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Column {
            Text(gauche, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(droite, style = MaterialTheme.typography.titleMedium)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun Profil(trace: List<PointTrace>, modifier: Modifier) {
    val couleur = MaterialTheme.colorScheme.primary
    val rose = MaterialTheme.colorScheme.tertiaryContainer
    val points = remember(trace) {
        trace.echantillon(600).mapNotNull { p -> p.altitudeM?.let { (p.tempsMs - trace.first().tempsMs) to it } }
    }
    val bas = points.minOf { it.second }
    val haut = points.maxOf { it.second }
    Canvas(modifier.semantics { contentDescription = "Altitude de ${hauteur(bas)} à ${hauteur(haut)}" }) {
        val amplitude = max(haut - bas, 20.0)
        val duree = max(points.last().first, 1L)
        val ligne = Path()
        points.forEachIndexed { i, (t, a) ->
            val x = size.width * t / duree
            val y = (size.height * (1 - 0.92 * (a - bas) / amplitude)).toFloat() - 2.dp.toPx()
            if (i == 0) ligne.moveTo(x, y) else ligne.lineTo(x, y)
        }
        val aire = Path().apply {
            addPath(ligne)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(aire, rose)
        drawPath(ligne, couleur, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
    }
}

fun List<PointTrace>.echantillon(maximum: Int): List<PointTrace> {
    val pas = size / maximum + 1
    return filterIndexed { i, p -> i % pas == 0 || p.apresCoupure || i == lastIndex || getOrNull(i + 1)?.apresCoupure == true }
}
