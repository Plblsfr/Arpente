package fr.plbls.arpente

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fr.plbls.arpente.moteur.Bilan
import fr.plbls.arpente.moteur.EtatGps

@Composable
fun EcranEnregistrement(enCours: EnCours, surPause: () -> Unit, surFin: () -> Unit) {
    val b = enCours.bilan
    var confirmation by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(b.sport.nom, Modifier.padding(top = 20.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            EtatReception(enCours)
            val p = principale(b)
            Column(Modifier.padding(top = 20.dp, bottom = 20.dp).semantics(mergeDescendants = true) {}) {
                Text(p.nom, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row {
                    Text(p.valeur.substringBefore(' '), Modifier.alignByBaseline(), style = MaterialTheme.typography.displayLarge)
                    Text(
                        p.valeur.substringAfter(' ', ""),
                        Modifier.alignByBaseline().padding(start = 8.dp),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                }
            }
            GrilleStatistiques(statistiquesEnDirect(b), style = MaterialTheme.typography.headlineMedium)
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { confirmation = true },
                modifier = Modifier.weight(1f).heightIn(min = 72.dp),
                shape = MaterialTheme.shapes.extraLarge,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                contentPadding = PaddingValues(8.dp),
            ) { Text("Terminer", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelLarge) }
            Button(
                onClick = surPause,
                modifier = Modifier.weight(1f).heightIn(min = 72.dp),
                shape = MaterialTheme.shapes.extraLarge,
                contentPadding = PaddingValues(8.dp),
            ) { Text(if (b.enPause) "Reprendre" else "Pause", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelLarge) }
        }
    }

    if (confirmation) {
        AlertDialog(
            onDismissRequest = { confirmation = false },
            title = { Text("Terminer la sortie ?") },
            text = { Text("Elle sera enregistrée et ne pourra plus être reprise.", style = MaterialTheme.typography.bodyLarge) },
            confirmButton = {
                TextButton(onClick = { confirmation = false; surFin() }) { Text("Oui, terminer") }
            },
            dismissButton = { TextButton(onClick = { confirmation = false }) { Text("Continuer") } },
        )
    }
}

@Composable
private fun EtatReception(enCours: EnCours) {
    val b = enCours.bilan
    val alerte = enCours.ecritureEnEchec || (!b.enPause && b.etatGps == EtatGps.PERDU)
    Surface(
        Modifier.fillMaxWidth().padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = if (alerte) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Text(
            texteReception(enCours.ecritureEnEchec, b),
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

fun texteReception(ecritureEnEchec: Boolean, b: Bilan) = when {
    ecritureEnEchec -> "Le téléphone est plein : la sortie n'est plus sauvegardée. Libérez de l'espace."
    b.enPause -> "En pause"
    b.etatGps == EtatGps.RECHERCHE -> "Recherche du GPS. Placez-vous à ciel ouvert."
    b.etatGps == EtatGps.FAIBLE -> "GPS imprécis"
    b.etatGps == EtatGps.BON -> "GPS actif"
    b.altitudeParBarometre -> "GPS perdu. L'altitude et le dénivelé restent mesurés au baromètre."
    else -> "GPS perdu. La mesure reprendra dès son retour."
}
