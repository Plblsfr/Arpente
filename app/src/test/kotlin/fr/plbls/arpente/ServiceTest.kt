package fr.plbls.arpente

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.plbls.arpente.moteur.EtatGps
import fr.plbls.arpente.moteur.PositionGps
import fr.plbls.arpente.moteur.Pression
import fr.plbls.arpente.moteur.Sport
import fr.plbls.arpente.simulateur.ParcoursTypes
import fr.plbls.arpente.simulateur.Reglages
import fr.plbls.arpente.simulateur.capter
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSensor

@RunWith(AndroidJUnit4::class)
class ServiceTest {
    private val contexte: Context = ApplicationProvider.getApplicationContext()
    private val gps = contexte.getSystemService(LocationManager::class.java)
    private val capteurs = contexte.getSystemService(SensorManager::class.java)
    private val barometre: Sensor = ShadowSensor.newInstance(Sensor.TYPE_PRESSURE)
    private lateinit var service: ServiceController<ServiceEnregistrement>

    @Before
    fun preparer() {
        autoriser()
        shadowOf(gps).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        shadowOf(capteurs).addSensor(barometre)
        service = Robolectric.buildService(ServiceEnregistrement::class.java).create()
    }

    @After
    fun fermer() {
        service.destroy()
    }

    private fun autoriser() = shadowOf(contexte as Application)
        .grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

    private fun intention(action: String) = Intent(contexte, ServiceEnregistrement::class.java).setAction(action)

    private fun commander(action: String, sport: Sport? = null) {
        service.withIntent(intention(action).apply { sport?.let { putExtra("sport", it.name) } }).startCommand(0, 1)
        vider()
    }

    private fun vider() {
        ShadowLooper.shadowMainLooper().idle()
        Thread.getAllStackTraces().keys.filter { it.name == "capteurs" && it.isAlive }.forEach { fil ->
            (fil as? android.os.HandlerThread)?.looper?.let { shadowOf(it).idle() }
        }
    }

    private fun avancer(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun jouer(sport: Sport, secondes: IntRange, coupures: List<IntRange> = emptyList()) {
        val parcours = capter(ParcoursTypes.type(sport), Reglages(coupures = coupures, premierFixS = 0), 0)
        var horlogeMs = secondes.first * 1000L
        parcours.filter { it.tempsMs in secondes.first * 1000L..secondes.last * 1000L }.forEach { m ->
            avancer(m.tempsMs - horlogeMs)
            horlogeMs = m.tempsMs
            when (m) {
                is PositionGps -> shadowOf(gps).simulateLocation(
                    Location(LocationManager.GPS_PROVIDER).apply {
                        latitude = m.latitude
                        longitude = m.longitude
                        accuracy = m.precisionM.toFloat()
                        m.altitudeM?.let { altitude = it }
                        m.vitesseMs?.let { speed = it.toFloat() }
                        m.capDeg?.let { bearing = it.toFloat() }
                        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                        time = System.currentTimeMillis()
                    },
                )
                is Pression -> shadowOf(capteurs).sendSensorEventToListeners(
                    SensorEventBuilder.newBuilder().setSensor(barometre).setValues(floatArrayOf(m.hPa.toFloat())).build(),
                )
                else -> Unit
            }
            vider()
        }
        avancer(1_000)
    }

    @Test
    fun `une sortie a ski traverse les vrais services android jusqu'au disque`() {
        commander("demarrer", Sport.SKI)
        jouer(Sport.SKI, 0..700, listOf(200..260))
        val b = ServiceEnregistrement.enCours.value!!.bilan
        assertEquals(EtatGps.BON, b.etatGps)
        assertEquals(1, b.pertesGps)
        assertTrue(b.altitudeParBarometre)
        assertEquals(500.0, b.deniveleMonteeM, 30.0)
        assertEquals(1, b.descentes.size)
        commander("terminer")
        assertNull(ServiceEnregistrement.enCours.value)
        val resume = depot(contexte).activites().single()
        assertEquals(1, resume.nbDescentes)
        assertEquals(b.distanceM, resume.distanceM, 50.0)
        assertNull(depot(contexte).interrompue())
    }

    @Test
    fun `pause et reprise par les actions`() {
        commander("demarrer", Sport.VELO)
        jouer(Sport.VELO, 0..60)
        commander("pause")
        val enPause = ServiceEnregistrement.enCours.value!!.bilan
        assertTrue(enPause.enPause)
        avancer(600_000)
        assertEquals(enPause.dureeMs, ServiceEnregistrement.enCours.value!!.bilan.dureeMs)
        commander("continuer")
        avancer(10_000)
        assertEquals(enPause.dureeMs + 10_000.0, ServiceEnregistrement.enCours.value!!.bilan.dureeMs.toDouble(), 1_100.0)
    }

    @Test
    fun `android relance le service apres l'avoir tue`() {
        commander("demarrer", Sport.VELO)
        jouer(Sport.VELO, 0..120)
        val avant = ServiceEnregistrement.enCours.value!!
        service.destroy()
        assertNull(ServiceEnregistrement.enCours.value)
        assertNotNull(depot(contexte).interrompue())

        service = Robolectric.buildService(ServiceEnregistrement::class.java).create()
        service.withIntent(null).startCommand(0, 1)
        vider()
        jouer(Sport.VELO, 150..300)
        val apres = ServiceEnregistrement.enCours.value!!
        assertEquals(avant.id, apres.id)
        assertTrue(apres.bilan.distanceM > avant.bilan.distanceM + 500)
        assertTrue(apres.bilan.dureeMs > avant.bilan.dureeMs)
    }

    @Test
    fun `sans permission de position rien ne demarre`() {
        shadowOf(contexte as Application).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        commander("demarrer", Sport.RANDO)
        assertNull(ServiceEnregistrement.enCours.value)
        assertNull(depot(contexte).interrompue())
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
    }

    @Test
    fun `une relance sans sortie interrompue s'arrete d'elle-meme`() {
        service.withIntent(null).startCommand(0, 1)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
    }

    @Test
    fun `demarrer deux fois garde la premiere sortie`() {
        commander("demarrer", Sport.SKI)
        val id = ServiceEnregistrement.enCours.value!!.id
        avancer(5_000)
        commander("demarrer", Sport.VELO)
        assertEquals(id, ServiceEnregistrement.enCours.value!!.id)
        assertEquals(Sport.SKI, ServiceEnregistrement.enCours.value!!.bilan.sport)
    }

    private val alerte get() = shadowOf(contexte.getSystemService(NotificationManager::class.java)).getNotification(ALERTE_ID)

    @Test
    fun `couper la localisation previent, la remettre efface l'alerte`() {
        commander("demarrer", Sport.SKI)
        assertNull(alerte)
        shadowOf(gps).setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        avancer(1_500)
        assertNotNull(alerte)
        assertTrue(ServiceEnregistrement.enCours.value!!.avertissement!!.startsWith("La localisation"))
        shadowOf(gps).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        avancer(1_500)
        assertNull(alerte)
        assertNull(ServiceEnregistrement.enCours.value!!.avertissement)
    }

    private fun textes() = shadowOf(contexte.getSystemService(NotificationManager::class.java)).allNotifications
        .filter { it.channelId == CANAL_ALERTE }.map { it.extras.getCharSequence("android.text").toString() }

    @Test
    fun `cinq minutes sans aucune position alertent, puis rappellent toutes les trente minutes`() {
        commander("demarrer", Sport.SKI)
        avancer(4 * 60_000)
        assertNull(alerte)
        avancer(61_000)
        assertTrue(textes().single().startsWith("Aucune position GPS"))
        contexte.getSystemService(NotificationManager::class.java).cancel(ALERTE_ID)
        avancer(29 * 60_000)
        assertNull(alerte)
        avancer(61_000)
        assertNotNull(alerte)
        jouer(Sport.SKI, 0..5)
        assertNull(alerte)
    }

    @Test
    fun `une pause oubliee alerte des que le skieur repart`() {
        commander("demarrer", Sport.SKI)
        jouer(Sport.SKI, 0..100)
        commander("pause")
        jouer(Sport.SKI, 101..125)
        assertNull(alerte)
        jouer(Sport.SKI, 126..250)
        assertTrue(textes().single().startsWith("Vous avancez"))
        commander("continuer")
        assertNull(alerte)
    }

    @Test
    fun `une pause immobile alerte au bout de trente minutes`() {
        commander("demarrer", Sport.SKI)
        jouer(Sport.SKI, 0..30)
        commander("pause")
        avancer(29 * 60_000)
        assertNull(alerte)
        avancer(2 * 60_000)
        assertTrue(textes().single().contains("en pause depuis plus de 30 minutes"))
    }

    @Test
    fun `la vigie previent si la sortie est morte, et se tait sinon`() {
        val alarmes = shadowOf(contexte.getSystemService(AlarmManager::class.java))
        commander("demarrer", Sport.SKI)
        jouer(Sport.SKI, 0..20)
        assertEquals(1, alarmes.scheduledAlarms.size)
        Vigie().onReceive(contexte, Intent())
        assertNull(alerte)

        service.destroy()
        assertEquals(1, alarmes.scheduledAlarms.size)
        Vigie().onReceive(contexte, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNotNull(alerte)

        service = Robolectric.buildService(ServiceEnregistrement::class.java).create()
        commander("reprendre")
        assertNull(alerte)
        commander("terminer")
        assertEquals(0, alarmes.scheduledAlarms.size)
        Vigie().onReceive(contexte, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNull(alerte)
    }
}
