package fr.plbls.arpente

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.plbls.arpente.moteur.Bilan
import fr.plbls.arpente.moteur.EtatGps
import fr.plbls.arpente.moteur.PointTrace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun EcranEnregistrement(
    enCours: EnCours,
    surPause: () -> Unit,
    surFin: () -> Unit,
    carte: @Composable (List<PointTrace>, Modifier) -> Unit = { trace, modifier -> Carte(trace, suivre = true, modifier) },
) {
    val b = enCours.bilan
    var confirmation by rememberSaveable { mutableStateOf(false) }
    var surCarte by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp)) {
        if (surCarte) {
            val actuel by rememberUpdatedState(enCours)
            val trace by produceState(emptyList<PointTrace>()) {
                while (true) {
                    value = withContext(Dispatchers.Default) { actuel.trace() }
                    delay(5_000)
                }
            }
            EnTete(enCours, surCarte = true) { surCarte = it }
            carte(trace, Modifier.weight(1f).padding(top = 16.dp))
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                EnTete(enCours, surCarte = false) { surCarte = it }
                val p = principale(b)
                Column(Modifier.padding(vertical = 16.dp).semantics(mergeDescendants = true) {}) {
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
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BoutonContour("Terminer", Modifier.weight(1f)) { confirmation = true }
            BoutonPlein(if (b.enPause) "Reprendre" else "Pause", Modifier.weight(1f), surPause)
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
private fun EnTete(enCours: EnCours, surCarte: Boolean, choisir: (Boolean) -> Unit) = Column {
    Text(
        nomSortie(enCours.bilan.sport, enCours.demo),
        Modifier.padding(top = 16.dp).semantics { heading() },
        style = MaterialTheme.typography.headlineSmall,
    )
    EtatReception(enCours)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
            .padding(4.dp)
            .selectableGroup(),
    ) {
        listOf(false to "Chiffres", true to "Carte").forEach { (valeur, nom) ->
            Text(
                nom,
                Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (valeur == surCarte) MaterialTheme.colorScheme.tertiaryContainer else Color.Transparent)
                    .selectable(valeur == surCarte, role = Role.Tab) { choisir(valeur) }
                    .heightIn(min = 48.dp)
                    .wrapContentHeight(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun EtatReception(enCours: EnCours) {
    val b = enCours.bilan
    val alerte = enCours.avertissement != null || (!b.enPause && b.etatGps == EtatGps.PERDU)
    Surface(
        Modifier.fillMaxWidth().padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = if (alerte) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (alerte) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSecondaryContainer,
        border = if (alerte) contourAlerte() else null,
        shape = MaterialTheme.shapes.medium,
    ) {
        Text(
            texteReception(enCours.avertissement, b),
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

fun texteReception(avertissement: String?, b: Bilan) = when {
    avertissement != null -> avertissement
    b.enPause -> "En pause"
    b.etatGps == EtatGps.RECHERCHE -> "Recherche du GPS. Placez-vous à ciel ouvert."
    b.etatGps == EtatGps.FAIBLE -> "GPS imprécis"
    b.etatGps == EtatGps.BON && b.distanceEstimeeM >= 1 -> "GPS actif. ${distance(b.distanceEstimeeM)} estimés pendant les coupures."
    b.etatGps == EtatGps.BON -> "GPS actif"
    b.altitudeParBarometre -> "GPS perdu. L'altitude et le dénivelé restent mesurés au baromètre."
    else -> "GPS perdu. La mesure reprendra dès son retour."
}
