package fr.plbls.arpente

import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.tan

private const val STYLE = "https://raw.githubusercontent.com/Plblsfr/Arpente/main/app/src/main/assets/carte_clair.json"
private const val ZOOM_MIN = 8
private const val ZOOM_MAX = 15
private const val TUILES_MAX = 1_500

data class EtatCartes(
    val zones: Int = 0,
    val octets: Long = 0,
    val pourcent: Int? = null,
    val message: String? = null,
)

fun nombreTuiles(nord: Double, sud: Double, est: Double, ouest: Double): Int = (ZOOM_MIN..ZOOM_MAX).sumOf { z ->
    val n = 1 shl z
    fun x(longitude: Double) = floor((longitude + 180) / 360 * n).toInt()
    fun y(latitude: Double) = floor((1 - asinh(tan(latitude * PI / 180)) / PI) / 2 * n).toInt()
    (x(est) - x(ouest) + 1) * (y(sud) - y(nord) + 1)
}

private val OfflineRegionStatus.fini get() = isComplete && isRequiredResourceCountPrecise

object CartesHorsLigne {
    private val _etat = MutableStateFlow(EtatCartes())
    val etat: StateFlow<EtatCartes> = _etat.asStateFlow()
    private val telechargees = mutableMapOf<Long, OfflineRegionStatus>()
    private val suivies = mutableMapOf<Long, OfflineRegion>()
    private var ouvert = false

    fun ouvrir(contexte: Context) {
        if (ouvert) return
        ouvert = true
        MapLibre.getInstance(contexte)
        OfflineManager.getInstance(contexte).listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) {
                offlineRegions.orEmpty().forEach(::suivre)
            }

            override fun onError(error: String) = echouer(error)
        })
    }

    fun telecharger(contexte: Context, zone: LatLngBounds) {
        val refus = when {
            !enLigne(contexte) -> "Pas de réseau. Connectez-vous pour télécharger la carte."
            nombreTuiles(zone.latitudeNorth, zone.latitudeSouth, zone.longitudeEast, zone.longitudeWest) > TUILES_MAX ->
                "Zone trop grande. Zoomez pour ne garder que votre sortie."
            else -> null
        }
        _etat.value = _etat.value.copy(message = refus, pourcent = if (refus == null) 0 else _etat.value.pourcent)
        if (refus != null) return
        val manager = OfflineManager.getInstance(contexte)
        val style = contexte.assets.open("carte_clair.json").use { it.readBytes() }
        manager.putResourceWithUrl(STYLE, style, 0, 0, "", false)
        manager.createOfflineRegion(
            OfflineTilePyramidRegionDefinition(
                STYLE, zone, ZOOM_MIN.toDouble(), ZOOM_MAX.toDouble(), contexte.resources.displayMetrics.density, false,
            ),
            ByteArray(0),
            object : OfflineManager.CreateOfflineRegionCallback {
                override fun onCreate(offlineRegion: OfflineRegion) = suivre(offlineRegion)
                override fun onError(error: String) = echouer(error)
            },
        )
    }

    fun effacer(contexte: Context) {
        OfflineManager.getInstance(contexte).listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) = offlineRegions.orEmpty().forEach { region ->
                region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                region.setObserver(null)
                region.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                    override fun onDelete() {
                        telechargees -= region.id
                        suivies -= region.id
                        publier(null)
                    }

                    override fun onError(error: String) = echouer(error)
                })
            }

            override fun onError(error: String) = echouer(error)
        })
    }

    private fun suivre(region: OfflineRegion) {
        suivies[region.id] = region
        region.setObserver(object : OfflineRegion.OfflineRegionObserver {
            override fun onStatusChanged(status: OfflineRegionStatus) = noter(region, status)

            override fun onError(error: OfflineRegionError) {
                Log.w("Arpente", "Carte hors connexion : ${error.reason} ${error.message}")
            }

            override fun mapboxTileCountLimitExceeded(limit: Long) = Unit
        })
        region.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
            override fun onStatus(status: OfflineRegionStatus?) {
                if (status == null) return
                noter(region, status)
                if (!status.fini) region.setDownloadState(OfflineRegion.STATE_ACTIVE)
            }

            override fun onError(error: String?) = echouer(error.orEmpty())
        })
    }

    private fun noter(region: OfflineRegion, status: OfflineRegionStatus) {
        telechargees[region.id] = status
        if (status.fini) region.setDownloadState(OfflineRegion.STATE_INACTIVE)
        publier(_etat.value.message)
    }

    private fun publier(message: String?) {
        val restantes = telechargees.values.filterNot { it.fini }
        _etat.value = EtatCartes(
            zones = telechargees.size - restantes.size,
            octets = telechargees.values.sumOf { it.completedResourceSize },
            pourcent = if (restantes.isEmpty()) null else {
                (100 * restantes.sumOf { it.completedResourceCount } / restantes.sumOf { it.requiredResourceCount }.coerceAtLeast(1)).toInt().coerceAtMost(99)
            },
            message = message,
        )
    }

    private fun echouer(erreur: String) {
        Log.w("Arpente", "Carte hors connexion : $erreur")
        _etat.value = _etat.value.copy(message = "Le téléchargement a échoué. Réessayez.", pourcent = null)
    }
}

@Composable
fun EcranCartes(
    etat: EtatCartes,
    surRetour: () -> Unit,
    surTelechargement: () -> Unit,
    surEffacement: () -> Unit,
    carte: @Composable (Modifier) -> Unit,
) = Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp)) {
    TextButton(onClick = surRetour, contentPadding = PaddingValues(end = 20.dp)) { Text("Retour") }
    TitreSurligne("Carte hors connexion", "hors connexion")
    Text(
        "Cadrez la zone de votre sortie, puis téléchargez-la avant de partir.",
        Modifier.padding(top = 8.dp, bottom = 12.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    carte(Modifier.weight(1f))
    Text(
        when {
            etat.message != null -> etat.message
            etat.pourcent != null -> "Téléchargement : ${etat.pourcent} %. Gardez l'application ouverte."
            etat.zones == 0 -> "Aucune zone téléchargée."
            else -> "${if (etat.zones == 1) "Une zone prête" else "${etat.zones} zones prêtes"}, ${etat.octets / 1_000_000} Mo."
        },
        Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyLarge,
    )
    if (etat.zones > 0 || etat.pourcent != null) {
        TextButton(onClick = surEffacement, contentPadding = PaddingValues(end = 20.dp)) {
            Text("Effacer les zones téléchargées", color = MaterialTheme.colorScheme.error)
        }
    }
    BoutonPlein("Télécharger cette zone", Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), surTelechargement)
}
