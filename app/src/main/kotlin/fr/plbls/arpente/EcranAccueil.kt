package fr.plbls.arpente

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fr.plbls.arpente.moteur.Resume
import fr.plbls.arpente.moteur.SortieInterrompue
import fr.plbls.arpente.moteur.Sport

@Composable
fun EcranAccueil(
    activites: List<Resume>?,
    interrompue: SortieInterrompue?,
    refus: Refus?,
    surDepart: (Sport) -> Unit,
    surDemo: ((Sport) -> Unit)?,
    surOuverture: (String) -> Unit,
    surReprise: () -> Unit,
    surCloture: (SortieInterrompue) -> Unit,
    surReglages: () -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.asPaddingValues()) {
        item {
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 24.dp, bottom = 28.dp)) {
                when {
                    interrompue != null -> Reprise(interrompue, surReprise, surCloture)
                    else -> Depart(surDepart, surDemo)
                }
                if (refus != null) Explication(refus, surReglages)
            }
        }
        item {
            Text(
                "Vos sorties",
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
        }
        if (activites != null && activites.isEmpty()) {
            item {
                Text(
                    "Rien pour l'instant. Votre première sortie apparaîtra ici dès que vous l'aurez terminée.",
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(activites.orEmpty(), key = { it.id }) { LigneSortie(it, surOuverture) }
    }
}

@Composable
private fun Depart(surDepart: (Sport) -> Unit, surDemo: ((Sport) -> Unit)?) {
    Text("On part pour…", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
    Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Sport.entries.chunked(2).forEach { paire ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                paire.forEach { sport ->
                    Button(
                        onClick = { surDepart(sport) },
                        modifier = Modifier.weight(1f).heightIn(min = 76.dp),
                        shape = MaterialTheme.shapes.extraLarge,
                    ) { Text(sport.nom, style = MaterialTheme.typography.labelLarge) }
                }
            }
        }
    }
    if (surDemo != null) {
        Text(
            "Démo accélérée 60 fois, version de test uniquement",
            Modifier.padding(top = 20.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow {
            Sport.entries.forEach { sport ->
                TextButton(onClick = { surDemo(sport) }, contentPadding = PaddingValues(end = 20.dp)) { Text("Démo ${sport.nom.lowercase()}", style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

@Composable
private fun Reprise(coupee: SortieInterrompue, surReprise: () -> Unit, surCloture: (SortieInterrompue) -> Unit) {
    Text("Sortie interrompue", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
    Text(
        "${coupee.sport.nom}, dernière mesure ${dateLongue(coupee.derniereMs).replaceFirstChar { it.lowercase() }}. Rien n'est perdu.",
        Modifier.padding(top = 8.dp, bottom = 20.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(onClick = surReprise, Modifier.fillMaxWidth().heightIn(min = 64.dp), shape = MaterialTheme.shapes.extraLarge) {
        Text("Reprendre la sortie", style = MaterialTheme.typography.labelLarge)
    }
    TextButton(onClick = { surCloture(coupee) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Text("La terminer ici", style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun Explication(refus: Refus, surReglages: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(top = 20.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                when (refus) {
                    Refus.PERMISSION -> "Arpente a besoin de votre position exacte pour mesurer la sortie. Autorisez-la dans les réglages de l'application."
                    Refus.LOCALISATION_COUPEE -> "La localisation du téléphone est coupée. Activez-la, puis relancez la sortie."
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            TextButton(onClick = surReglages) { Text("Ouvrir les réglages", style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
private fun LigneSortie(r: Resume, surOuverture: (String) -> Unit) {
    Column(Modifier.clickable { surOuverture(r.id) }.padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.sport.nom, style = MaterialTheme.typography.titleMedium)
                Text(
                    dateLongue(r.debutMs),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    if (r.sport == Sport.SKI) descentes(r.nbDescentes) else distance(r.distanceM),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    duree(r.dureeMs),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

fun descentes(n: Int) = if (n < 2) "$n descente" else "$n descentes"
