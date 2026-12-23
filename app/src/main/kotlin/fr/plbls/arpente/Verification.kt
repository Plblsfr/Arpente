package fr.plbls.arpente

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.location.LocationManager
import android.os.BatteryManager
import android.os.PowerManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fr.plbls.arpente.moteur.CompteurPas
import fr.plbls.arpente.moteur.Pause
import fr.plbls.arpente.moteur.PositionGps
import fr.plbls.arpente.moteur.Pression
import fr.plbls.arpente.moteur.Reprise
import fr.plbls.arpente.moteur.Sport
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

data class EtatTelephone(
    val positionAutorisee: Boolean = true,
    val localisationActive: Boolean = true,
    val notificationsAutorisees: Boolean = true,
    val batterieSansRestriction: Boolean = true,
    val economiseur: Boolean = false,
    val batteriePourcent: Int = 100,
    val espaceLibreMo: Long = 10_000,
    val barometre: Boolean = true,
    val compteurPas: Boolean = true,
    val pasAutorises: Boolean = true,
    val essaiS: Int = 0,
    val precisionM: Double? = null,
    val pressionHpa: Double? = null,
)

enum class Niveau { BON, ATTENTE, CONSEIL, BLOQUANT }

enum class Remede(val libelle: String) {
    PERMISSIONS("Autoriser"),
    LOCALISATION("Activer la localisation"),
    BATTERIE("Lever la restriction"),
    ECONOMISEUR("Ouvrir le réglage"),
}

data class Controle(val nom: String, val niveau: Niveau, val detail: String, val remede: Remede? = null)

private const val PRECISION_MAX_M = 50

fun controler(e: EtatTelephone): List<Controle> = listOf(
    when {
        !e.positionAutorisee ->
            Controle("GPS", Niveau.BLOQUANT, "Arpente n'a pas accès à votre position exacte.", Remede.PERMISSIONS)
        !e.localisationActive ->
            Controle("GPS", Niveau.BLOQUANT, "La localisation du téléphone est coupée.", Remede.LOCALISATION)
        e.precisionM == null && e.essaiS < 60 ->
            Controle("GPS", Niveau.ATTENTE, "Recherche en cours. Placez-vous à ciel ouvert.")
        e.precisionM == null ->
            Controle("GPS", Niveau.BLOQUANT, "Rien reçu depuis ${duree(e.essaiS * 1000L)}. Réessayez dehors, loin des murs.")
        e.precisionM > PRECISION_MAX_M ->
            Controle("GPS", if (e.essaiS < 60) Niveau.ATTENTE else Niveau.BLOQUANT, "Position reçue, mais à ${e.precisionM.roundToInt()} m près : trop vague pour mesurer. Allez dehors, loin des murs.")
        e.precisionM > 20 ->
            Controle("GPS", Niveau.CONSEIL, "Position reçue, à ${e.precisionM.roundToInt()} m près. Elle s'affine dehors.")
        else -> Controle("GPS", Niveau.BON, "Position reçue, à ${e.precisionM.roundToInt()} m près.")
    },
    when {
        !e.barometre ->
            Controle("Baromètre", Niveau.CONSEIL, "Absent de ce téléphone. Le dénivelé viendra du GPS, et rien ne le mesurera pendant une coupure.")
        e.pressionHpa == null && e.essaiS < 10 -> Controle("Baromètre", Niveau.ATTENTE, "Lecture en cours.")
        e.pressionHpa == null -> Controle("Baromètre", Niveau.CONSEIL, "Présent, mais il ne répond pas. Redémarrez le téléphone.")
        else -> Controle("Baromètre", Niveau.BON, "Il répond : ${e.pressionHpa.roundToInt()} hPa.")
    },
    when {
        !e.compteurPas -> Controle("Compteur de pas", Niveau.CONSEIL, "Absent de ce téléphone. Sans effet à vélo et à ski.")
        !e.pasAutorises -> Controle("Compteur de pas", Niveau.CONSEIL, "Pas encore autorisé. Utile à pied quand le GPS se perd.", Remede.PERMISSIONS)
        else -> Controle("Compteur de pas", Niveau.BON, "Présent et autorisé.")
    },
    if (e.batterieSansRestriction) Controle("Arrière-plan", Niveau.BON, "Android laissera Arpente tourner écran éteint.")
    else Controle("Arrière-plan", Niveau.CONSEIL, "Android peut fermer Arpente pour économiser la batterie.", Remede.BATTERIE),
    when {
        e.batteriePourcent < 20 -> Controle("Batterie", Niveau.BLOQUANT, "${e.batteriePourcent} %. Rechargez avant de partir : une sortie la viderait.")
        e.economiseur ->
            Controle("Batterie", Niveau.CONSEIL, "L'économiseur est actif : il peut couper le GPS écran éteint.", Remede.ECONOMISEUR)
        e.batteriePourcent < 50 -> Controle("Batterie", Niveau.CONSEIL, "${e.batteriePourcent} %. Rechargez avant de partir, le froid la vide plus vite.")
        else -> Controle("Batterie", Niveau.BON, "${e.batteriePourcent} %.")
    },
    if (e.notificationsAutorisees) Controle("Notifications", Niveau.BON, "Arpente pourra vous prévenir en cas de problème.")
    else Controle("Notifications", Niveau.CONSEIL, "Bloquées. Arpente ne pourra pas vous prévenir si la sortie s'interrompt.", Remede.PERMISSIONS),
    if (e.espaceLibreMo >= 100) Controle("Espace libre", Niveau.BON, "Largement de quoi enregistrer.")
    else Controle("Espace libre", Niveau.BLOQUANT, "Il reste ${e.espaceLibreMo} Mo. Libérez de la place avant de partir."),
)

@SuppressLint("UsableSpace")
private fun lireEtat(contexte: Context): EtatTelephone {
    val energie = contexte.getSystemService(PowerManager::class.java)
    val capteurs = contexte.getSystemService(SensorManager::class.java)
    return EtatTelephone(
        positionAutorisee = positionAutorisee(contexte),
        localisationActive = contexte.getSystemService(LocationManager::class.java).isProviderEnabled(LocationManager.GPS_PROVIDER),
        notificationsAutorisees = contexte.getSystemService(NotificationManager::class.java).areNotificationsEnabled(),
        batterieSansRestriction = energie.isIgnoringBatteryOptimizations(contexte.packageName),
        economiseur = energie.isPowerSaveMode,
        batteriePourcent = contexte.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),
        espaceLibreMo = contexte.filesDir.usableSpace / 1_000_000,
        barometre = capteurs.getDefaultSensor(Sensor.TYPE_PRESSURE) != null,
        compteurPas = capteurs.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null,
        pasAutorises = pasAutorises(contexte),
    )
}

@SuppressLint("MissingPermission")
@Composable
fun Verification(surRetour: () -> Unit, surRemede: (Remede) -> Unit) {
    val contexte = LocalContext.current
    var position by remember { mutableStateOf<PositionGps?>(null) }
    var pression by remember { mutableStateOf<Pression?>(null) }
    val etat by produceState(lireEtat(contexte)) {
        var essaiS = 0
        while (true) {
            value = lireEtat(contexte).copy(essaiS = essaiS, precisionM = position?.precisionM, pressionHpa = pression?.hPa)
            delay(1_000)
            essaiS = if (value.positionAutorisee && value.localisationActive) essaiS + 1 else 0
        }
    }
    DisposableEffect(etat.positionAutorisee) {
        val capteurs = if (etat.positionAutorisee) CapteursAndroid(contexte, Sport.RANDO, Horloge(0)) else null
        capteurs?.demarrer {
            when (it) {
                is PositionGps -> position = it
                is Pression -> pression = it
                is CompteurPas, is Pause, is Reprise -> Unit
            }
        }
        onDispose { capteurs?.arreter() }
    }
    EcranVerification(controler(etat), surRetour, surRemede)
}

@Composable
fun EcranVerification(controles: List<Controle>, surRetour: () -> Unit, surRemede: (Remede) -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).safeDrawingPadding().padding(horizontal = 20.dp),
) {
    TextButton(onClick = surRetour, contentPadding = PaddingValues(end = 20.dp)) { Text("Retour") }
    val pire = controles.maxOf { it.niveau }
    when (pire) {
        Niveau.BLOQUANT -> TitreSurligne("Pas encore prêt", "Pas encore")
        Niveau.ATTENTE -> TitreSurligne("On vérifie…", "vérifie")
        Niveau.CONSEIL -> TitreSurligne("Prêt, avec des réserves", "réserves")
        Niveau.BON -> TitreSurligne("Prêt à partir", "Prêt")
    }
    Text(
        "Ces essais utilisent les vrais capteurs du téléphone.",
        Modifier.padding(top = 8.dp, bottom = 20.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Column(Modifier.padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        controles.sortedByDescending { it.niveau }.forEach { LigneControle(it, surRemede) }
    }
}

@Composable
private fun LigneControle(c: Controle, surRemede: (Remede) -> Unit) = Column(
    Modifier
        .fillMaxWidth()
        .background(MaterialTheme.colorScheme.surfaceContainerLowest, MaterialTheme.shapes.large)
        .border(if (c.niveau == Niveau.BLOQUANT) contourAlerte() else contour(), MaterialTheme.shapes.large)
        .padding(horizontal = 16.dp, vertical = 12.dp),
) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(
            when (c.niveau) {
                Niveau.BON -> "${c.nom} : bon"
                Niveau.ATTENTE -> "${c.nom} : en cours"
                Niveau.CONSEIL -> "${c.nom} : à savoir"
                Niveau.BLOQUANT -> "${c.nom} : à régler"
            },
            style = MaterialTheme.typography.titleMedium,
            color = if (c.niveau == Niveau.BLOQUANT) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        Text(c.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (c.remede != null) {
        TextButton(onClick = { surRemede(c.remede) }, contentPadding = PaddingValues(end = 20.dp)) {
            Text(c.remede.libelle, style = MaterialTheme.typography.labelLarge)
        }
    }
}
