package fr.plbls.arpente

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationCompat
import androidx.core.location.altitude.AltitudeConverterCompat
import fr.plbls.arpente.moteur.CompteurPas
import fr.plbls.arpente.moteur.Mesure
import fr.plbls.arpente.moteur.PositionGps
import fr.plbls.arpente.moteur.Pression
import fr.plbls.arpente.moteur.Sport
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

interface Capteurs {
    fun demarrer(recevoir: (Mesure) -> Unit)
    fun arreter()
    fun maintenantMs(): Long
    fun avertissement(): String? = null
}

class Horloge(plancherMs: Long) {
    private val decalageMs = max(System.currentTimeMillis(), plancherMs + 1) - SystemClock.elapsedRealtime()

    fun maintenantMs() = SystemClock.elapsedRealtime() + decalageMs
    fun convertir(elapsedNanos: Long) = elapsedNanos / 1_000_000 + decalageMs
}

class CapteursAndroid(private val contexte: Context, private val sport: Sport, private val horloge: Horloge) :
    Capteurs, SensorEventListener, LocationListener {
    private val gps = contexte.getSystemService(LocationManager::class.java)
    private val capteurs = contexte.getSystemService(SensorManager::class.java)
    private val fil = HandlerThread("capteurs")
    private var recevoir: (Mesure) -> Unit = {}
    private var sommePression = 0.0
    private var nbPressions = 0
    private var debutPressionsMs = 0L

    override fun maintenantMs() = horloge.maintenantMs()

    @SuppressLint("MissingPermission")
    override fun demarrer(recevoir: (Mesure) -> Unit) {
        this.recevoir = recevoir
        fil.start()
        gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, this, fil.looper)
        val handler = Handler(fil.looper)
        capteurs.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let {
            capteurs.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, 0, handler)
        }
        if (sport.pedestre && pasAutorises(contexte)) {
            capteurs.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)?.let {
                capteurs.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, 0, handler)
            }
        }
    }

    override fun avertissement(): String? {
        val energie = contexte.getSystemService(PowerManager::class.java)
        return when {
            !gps.isProviderEnabled(LocationManager.GPS_PROVIDER) ->
                "La localisation du téléphone est coupée. Réactivez-la pour continuer à mesurer."
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && energie.isPowerSaveMode &&
                energie.locationPowerSaveMode != PowerManager.LOCATION_MODE_NO_CHANGE &&
                energie.locationPowerSaveMode != PowerManager.LOCATION_MODE_FOREGROUND_ONLY ->
                "L'économiseur de batterie peut couper le GPS écran éteint. Désactivez-le, ou gardez l'écran allumé."
            else -> null
        }
    }

    override fun arreter() {
        gps.removeUpdates(this)
        capteurs.unregisterListener(this)
        fil.quitSafely()
    }

    override fun onLocationChanged(position: Location) {
        try {
            AltitudeConverterCompat.addMslAltitudeToLocation(contexte, position)
        } catch (_: IOException) {
        } catch (_: IllegalArgumentException) {
        }
        val fiable = !position.hasSpeedAccuracy() || position.speedAccuracyMetersPerSecond < 3
        recevoir(
            PositionGps(
                tempsMs = min(horloge.convertir(position.elapsedRealtimeNanos), horloge.maintenantMs()),
                latitude = position.latitude,
                longitude = position.longitude,
                precisionM = if (position.hasAccuracy()) position.accuracy.toDouble() else 100.0,
                altitudeM = when {
                    LocationCompat.hasMslAltitude(position) -> LocationCompat.getMslAltitudeMeters(position)
                    position.hasAltitude() -> position.altitude
                    else -> null
                },
                precisionAltitudeM = if (position.hasVerticalAccuracy()) position.verticalAccuracyMeters.toDouble() else null,
                vitesseMs = if (position.hasSpeed() && fiable) position.speed.toDouble() else null,
                capDeg = if (position.hasBearing()) position.bearing.toDouble() else null,
            ),
        )
    }

    override fun onSensorChanged(evenement: SensorEvent) {
        val tempsMs = horloge.maintenantMs()
        when (evenement.sensor.type) {
            Sensor.TYPE_STEP_COUNTER -> recevoir(CompteurPas(tempsMs, evenement.values[0].toLong()))
            Sensor.TYPE_PRESSURE -> {
                if (nbPressions == 0) debutPressionsMs = tempsMs
                sommePression += evenement.values[0]
                nbPressions++
                if (tempsMs - debutPressionsMs >= 900) {
                    recevoir(Pression(tempsMs, sommePression / nbPressions))
                    sommePression = 0.0
                    nbPressions = 0
                }
            }
        }
    }

    override fun onAccuracyChanged(capteur: Sensor, precision: Int) = Unit
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) = Unit

    @Deprecated("Appelé par Android 9 et antérieurs")
    override fun onStatusChanged(provider: String, status: Int, extras: Bundle) = Unit
}

fun autorise(contexte: Context, permission: String) =
    ContextCompat.checkSelfPermission(contexte, permission) == PackageManager.PERMISSION_GRANTED

fun positionAutorisee(contexte: Context) = autorise(contexte, Manifest.permission.ACCESS_FINE_LOCATION)

fun pasAutorises(contexte: Context) =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || autorise(contexte, Manifest.permission.ACTIVITY_RECOGNITION)
