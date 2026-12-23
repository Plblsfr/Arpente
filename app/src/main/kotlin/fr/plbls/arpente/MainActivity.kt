package fr.plbls.arpente

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.plbls.arpente.moteur.Bilan
import fr.plbls.arpente.moteur.PointTrace
import fr.plbls.arpente.moteur.Resume
import fr.plbls.arpente.moteur.SortieInterrompue
import fr.plbls.arpente.moteur.Sport
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ThemeArpente {
                Surface { Application() }
            }
        }
    }
}

data class Sortie(val id: String, val debutMs: Long, val bilan: Bilan, val trace: List<PointTrace>, val demo: Boolean = false)

@Composable
private fun Application() {
    val contexte = LocalContext.current
    val portee = rememberCoroutineScope()
    val enCours by ServiceEnregistrement.enCours.collectAsStateWithLifecycle()
    var ouverte by rememberSaveable { mutableStateOf<String?>(null) }
    var terminee by rememberSaveable { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var activites by remember { mutableStateOf<List<Resume>?>(null) }
    var interrompue by remember { mutableStateOf<SortieInterrompue?>(null) }
    var refus by rememberSaveable { mutableStateOf<Refus?>(null) }
    var sportDemande by rememberSaveable { mutableStateOf<Sport?>(null) }

    LaunchedEffect(enCours == null, version) {
        if (enCours != null) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val depot = depot(contexte)
            val liste = depot.activites()
            val coupee = depot.interrompue()
            withContext(Dispatchers.Main) {
                activites = liste
                interrompue = coupee
                terminee?.let { ouverte = it }
                terminee = null
            }
        }
    }

    var demoDemandee by rememberSaveable { mutableStateOf(false) }

    fun lancer(sport: Sport, demo: Boolean) {
        refus = when {
            !positionAutorisee(contexte) -> Refus.PERMISSION
            !demo && !contexte.getSystemService(LocationManager::class.java)
                .isProviderEnabled(LocationManager.GPS_PROVIDER) -> Refus.LOCALISATION_COUPEE
            else -> null
        }
        if (refus == null) ServiceEnregistrement.demarrer(contexte, sport, demo)
    }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        sportDemande?.let { lancer(it, demoDemandee) }
        sportDemande = null
    }

    fun demander(sport: Sport, demo: Boolean) {
        val manquantes = permissionsManquantes(contexte, sport)
        if (manquantes.isEmpty()) {
            lancer(sport, demo)
        } else {
            sportDemande = sport
            demoDemandee = demo
            permissions.launch(manquantes.toTypedArray())
        }
    }

    fun exporter(travail: suspend () -> Unit) {
        portee.launch {
            try {
                travail()
            } catch (e: IOException) {
                Log.w("Arpente", "Export impossible", e)
                Toast.makeText(contexte, "Le fichier n'a pas pu être écrit.", Toast.LENGTH_LONG).show()
            }
        }
    }

    val enregistrerGpx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(TYPE_GPX)) { cible ->
        val sortie = ouverte
        if (cible != null && sortie != null) exporter {
            withContext(Dispatchers.IO) { ecrireGpx(contexte, sortie, cible) }
            Toast.makeText(contexte, "Fichier GPX enregistré.", Toast.LENGTH_SHORT).show()
        }
    }

    var page by rememberSaveable { mutableStateOf<Page?>(null) }
    val reglagesApplication = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", contexte.packageName, null))
    val autorisations = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { reponses ->
        if (reponses.values.any { !it }) contexte.startActivity(reglagesApplication)
    }

    fun remedier(remede: Remede) {
        when (remede) {
            Remede.PERMISSIONS -> {
                val manquantes = permissionsManquantes(contexte, Sport.RANDO)
                if (manquantes.isEmpty()) contexte.startActivity(reglagesApplication)
                else autorisations.launch(manquantes.toTypedArray())
            }
            Remede.LOCALISATION -> contexte.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            Remede.ECONOMISEUR -> contexte.startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
            Remede.BATTERIE -> demanderBatterie(contexte)
        }
    }

    val actif = enCours
    val id = ouverte
    when {
        actif != null -> EcranEnregistrement(
            enCours = actif,
            surPause = {
                if (actif.bilan.enPause) ServiceEnregistrement.continuer(contexte)
                else ServiceEnregistrement.mettreEnPause(contexte)
            },
            surFin = {
                terminee = actif.id
                ServiceEnregistrement.terminer(contexte)
            },
        )
        id != null -> {
            var sortie by remember(id) { mutableStateOf<Sortie?>(null) }
            LaunchedEffect(id) {
                sortie = withContext(Dispatchers.IO) {
                    depot(contexte).ouvrir(id)?.let { Sortie(id, it.debutMs, it.moteur.bilan(), it.moteur.trace, it.demo) }
                }
                if (sortie == null) ouverte = null
            }
            BackHandler { ouverte = null }
            sortie?.let {
                EcranSortie(
                    sortie = it,
                    surRetour = { ouverte = null },
                    surSuppression = {
                        portee.launch {
                            withContext(Dispatchers.IO) {
                                depot(contexte).supprimer(id)
                                effacerExports(contexte)
                            }
                            ouverte = null
                            version++
                        }
                    },
                    surPartage = {
                        exporter { contexte.startActivity(withContext(Dispatchers.IO) { partagerGpx(contexte, id) }) }
                    },
                    surEnvoiBrut = {
                        exporter { contexte.startActivity(withContext(Dispatchers.IO) { partagerBrut(contexte, id) }) }
                    },
                    surEnregistrement = { enregistrerGpx.launch(nomGpx(it.bilan.sport, it.debutMs)) },
                )
            }
        }
        page == Page.VERIFICATION -> {
            BackHandler { page = null }
            Verification(surRetour = { page = null }, surRemede = ::remedier)
        }
        page == Page.CARTES -> {
            BackHandler { page = null }
            Cartes(surRetour = { page = null })
        }
        else -> EcranAccueil(
            activites = activites,
            interrompue = interrompue,
            refus = refus,
            surDepart = { demander(it, demo = false) },
            surDemo = if (DEMO_DISPONIBLE) { sport -> demander(sport, demo = true) } else null,
            surOuverture = { ouverte = it },
            surReprise = {
                refus = if (positionAutorisee(contexte)) null else Refus.PERMISSION
                if (refus == null) ServiceEnregistrement.reprendre(contexte)
            },
            surCloture = { coupee ->
                portee.launch {
                    val fermee = withContext(Dispatchers.IO) { depot(contexte).cloturer(coupee.id) }
                    if (fermee) terminee = coupee.id
                    version++
                }
            },
            surReglages = {
                contexte.startActivity(
                    if (refus == Refus.LOCALISATION_COUPEE) Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                    else reglagesApplication,
                )
                refus = null
            },
            surVerification = { page = Page.VERIFICATION },
            surCartes = { page = Page.CARTES },
        )
    }
}

private enum class Page { VERIFICATION, CARTES }

@SuppressLint("BatteryLife")
private fun demanderBatterie(contexte: Context) = contexte.startActivity(
    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", contexte.packageName, null)),
)

@SuppressLint("MissingPermission")
@Composable
private fun Cartes(surRetour: () -> Unit) {
    val contexte = LocalContext.current
    val etat by CartesHorsLigne.etat.collectAsStateWithLifecycle()
    var carte by remember { mutableStateOf<MapLibreMap?>(null) }
    LaunchedEffect(Unit) { CartesHorsLigne.ouvrir(contexte) }
    EcranCartes(
        etat = etat,
        surRetour = surRetour,
        surTelechargement = { carte?.let { CartesHorsLigne.telecharger(contexte, it.projection.visibleRegion.latLngBounds) } },
        surEffacement = { CartesHorsLigne.effacer(contexte) },
    ) { modifier ->
        Carte(emptyList(), suivre = false, modifier, description = "Carte à télécharger") {
            carte = it
            val ici = if (positionAutorisee(contexte)) {
                contexte.getSystemService(LocationManager::class.java).getLastKnownLocation(LocationManager.GPS_PROVIDER)
            } else null
            it.moveCamera(
                if (ici != null) CameraUpdateFactory.newLatLngZoom(LatLng(ici.latitude, ici.longitude), 11.5)
                else CameraUpdateFactory.newLatLngZoom(LatLng(46.5, 2.5), 4.5),
            )
        }
    }
}

enum class Refus { PERMISSION, LOCALISATION_COUPEE }

private fun permissionsManquantes(contexte: Context, sport: Sport) = buildList {
    add(Manifest.permission.ACCESS_COARSE_LOCATION)
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    if (sport.pedestre && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(Manifest.permission.ACTIVITY_RECOGNITION)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
}.filterNot { autorise(contexte, it) }
