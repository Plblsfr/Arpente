package fr.plbls.arpente

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.view.MotionEvent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import fr.plbls.arpente.moteur.Coordonnees
import fr.plbls.arpente.moteur.PointTrace
import fr.plbls.arpente.moteur.enTroncons
import org.maplibre.geojson.Point
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource

private const val MESURE = "arpente-mesure"
private const val SUPPOSE = "arpente-suppose"
private const val POSITION = "arpente-position"
private const val POINTS_MAX = 10_000

@SuppressLint("ClickableViewAccessibility")
@Composable
fun Carte(
    trace: List<PointTrace>,
    suivre: Boolean,
    modifier: Modifier = Modifier,
    description: String = "Carte de la sortie",
    surCarte: (MapLibreMap) -> Unit = {},
) {
    val contexte = LocalContext.current
    val sombre = isSystemInDarkTheme()
    val couleurTrace = MaterialTheme.colorScheme.error.toArgb()
    val couleurBord = MaterialTheme.colorScheme.surfaceContainerLowest.toArgb()
    val marge = with(LocalDensity.current) { 32.dp.roundToPx() }
    var carte by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var cadree by remember { mutableStateOf(false) }
    val vue = remember {
        MapLibre.getInstance(contexte)
        MapView(contexte, MapLibreMapOptions.createFromAttributes(contexte).textureMode(true)).apply {
            contentDescription = description
            onCreate(null)
            setOnTouchListener { v, e ->
                if (e.actionMasked == MotionEvent.ACTION_DOWN) v.parent.requestDisallowInterceptTouchEvent(true)
                false
            }
            getMapAsync {
                it.uiSettings.isRotateGesturesEnabled = false
                it.uiSettings.isTiltGesturesEnabled = false
                it.uiSettings.isLogoEnabled = false
                it.uiSettings.isAttributionEnabled = false
                surCarte(it)
                carte = it
            }
        }
    }

    val cycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(cycle, vue) {
        val observateur = LifecycleEventObserver { _, evenement ->
            when (evenement) {
                Lifecycle.Event.ON_START -> vue.onStart()
                Lifecycle.Event.ON_RESUME -> vue.onResume()
                Lifecycle.Event.ON_PAUSE -> vue.onPause()
                Lifecycle.Event.ON_STOP -> vue.onStop()
                else -> Unit
            }
        }
        cycle.addObserver(observateur)
        onDispose {
            cycle.removeObserver(observateur)
            if (cycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) vue.onPause()
            if (cycle.currentState.isAtLeast(Lifecycle.State.STARTED)) vue.onStop()
            vue.onDestroy()
        }
    }

    LaunchedEffect(carte, sombre) {
        val c = carte ?: return@LaunchedEffect
        val json = withContext(Dispatchers.IO) {
            contexte.assets.open(if (sombre) "carte_sombre.json" else "carte_clair.json").bufferedReader().use { it.readText() }
        }
        c.setStyle(Style.Builder().fromJson(json)) { charge ->
            charge.poserTrace(couleurTrace, couleurBord)
            style = charge
        }
    }

    LaunchedEffect(style, trace) {
        val pret = style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        val c = carte ?: return@LaunchedEffect
        val derniere = trace.lastOrNull()?.position ?: return@LaunchedEffect
        val (mesure, suppose) = withContext(Dispatchers.Default) {
            val allegee = trace.echantillon(POINTS_MAX)
            geoJson(lignesMesurees(allegee)) to geoJson(lignesSupposees(allegee))
        }
        if (!pret.isFullyLoaded) return@LaunchedEffect
        pret.getSourceAs<GeoJsonSource>(MESURE)?.setGeoJson(mesure)
        pret.getSourceAs<GeoJsonSource>(SUPPOSE)?.setGeoJson(suppose)
        pret.getSourceAs<GeoJsonSource>(POSITION)?.setGeoJson(Point.fromLngLat(derniere.longitude, derniere.latitude))
        if (suivre) {
            val cible = LatLng(derniere.latitude, derniere.longitude)
            if (cadree) c.animateCamera(CameraUpdateFactory.newLatLng(cible)) else c.moveCamera(CameraUpdateFactory.newLatLngZoom(cible, 15.0))
        } else if (!cadree) {
            cadrer(c, trace, marge)
        }
        cadree = true
    }

    Column(modifier) {
        Surface(Modifier.weight(1f).fillMaxWidth(), shape = MaterialTheme.shapes.large, border = contour()) {
            AndroidView({ vue })
        }
        Text(
            if (enLigne(contexte)) "© IGN, Plan IGN" else "Hors connexion, seules les zones vues ou téléchargées s'affichent. © IGN, Plan IGN",
            Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun Style.poserTrace(couleur: Int, bord: Int) {
    addSource(GeoJsonSource(SUPPOSE))
    addSource(GeoJsonSource(MESURE))
    addSource(GeoJsonSource(POSITION))
    fun ligne(id: String, source: String, teinte: Int, largeur: Float) = LineLayer(id, source).withProperties(
        lineColor(teinte), lineWidth(largeur), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
    )
    addLayer(ligne("$SUPPOSE-ligne", SUPPOSE, couleur, 3f).withProperties(lineDasharray(arrayOf(0.5f, 2f))))
    addLayer(ligne("$MESURE-bord", MESURE, bord, 8f))
    addLayer(ligne("$MESURE-ligne", MESURE, couleur, 4.5f))
    addLayer(
        CircleLayer("$POSITION-point", POSITION).withProperties(
            circleRadius(7f), circleColor(couleur), circleStrokeColor(bord), circleStrokeWidth(3f),
        ),
    )
}

private fun cadrer(carte: MapLibreMap, trace: List<PointTrace>, marge: Int) {
    val nord = trace.maxOf { it.position.latitude }
    val sud = trace.minOf { it.position.latitude }
    val est = trace.maxOf { it.position.longitude }
    val ouest = trace.minOf { it.position.longitude }
    if (nord - sud < 0.0005 && est - ouest < 0.0005) carte.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(nord, est), 15.0))
    else carte.moveCamera(CameraUpdateFactory.newLatLngBounds(LatLngBounds.from(nord, est, sud, ouest), marge))
}

fun enLigne(contexte: Context) = contexte.getSystemService(ConnectivityManager::class.java).activeNetwork != null

fun lignesMesurees(trace: List<PointTrace>) = trace.enTroncons().map { t -> t.map { it.position } }.filter { it.size > 1 }

fun lignesSupposees(trace: List<PointTrace>) =
    trace.zipWithNext().filter { it.second.apresCoupure }.map { listOf(it.first.position, it.second.position) }

fun geoJson(lignes: List<List<Coordonnees>>): String = lignes.joinToString(
    ",",
    """{"type":"Feature","properties":{},"geometry":{"type":"MultiLineString","coordinates":[""",
    "]}}",
) { ligne ->
    ligne.joinToString(",", "[", "]") { String.format(Locale.ROOT, "[%.6f,%.6f]", it.longitude, it.latitude) }
}
