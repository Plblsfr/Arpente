package fr.plbls.arpente

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.plbls.arpente.moteur.EtatGps
import fr.plbls.arpente.moteur.PositionGps
import fr.plbls.arpente.moteur.Pression
import fr.plbls.arpente.moteur.Sport
import fr.plbls.arpente.simulateur.ParcoursTypes
import fr.plbls.arpente.simulateur.Reglages
import fr.plbls.arpente.simulateur.capter
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.lang.reflect.Field
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.robolectric.shadows.ShadowPowerManager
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
            try {
                (fil as? android.os.HandlerThread)?.looper?.let { shadowOf(it).idle() }
            } catch (_: IllegalStateException) {
                fil.join(5_000)
            }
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

    @Test
    fun `apres un redemarrage verrouille la vigie previent sans attendre le code`() {
        val utilisateurs = shadowOf(contexte.getSystemService(UserManager::class.java))
        commander("demarrer", Sport.SKI)
        service.destroy()
        utilisateurs.setUserUnlocked(false)
        Vigie().onReceive(contexte, Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED))
        assertNotNull(alerte)

        utilisateurs.setUserUnlocked(true)
        service = Robolectric.buildService(ServiceEnregistrement::class.java).create()
        commander("reprendre")
        commander("terminer")
        utilisateurs.setUserUnlocked(false)
        Vigie().onReceive(contexte, Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED))
        assertNull(alerte)
    }

    @Test
    fun `la vigie se declenche cinq minutes apres la derniere minute vivante`() {
        val alarmes = shadowOf(contexte.getSystemService(AlarmManager::class.java))
        commander("demarrer", Sport.SKI)
        avancer(10 * 60_000)
        val restant = alarmes.scheduledAlarms.single().triggerAtMs - SystemClock.elapsedRealtime()
        assertTrue("$restant", restant in 239_000..300_000)
        assertTrue(alarmes.scheduledAlarms.single().isAllowWhileIdle)
    }

    @Test
    fun `le processeur reste eveille et android sait relancer le service`() {
        assertEquals(Service.START_STICKY, service.get().onStartCommand(intention("demarrer").putExtra("sport", "SKI"), 0, 1))
        val verrou = ShadowPowerManager.getLatestWakeLock()
        assertTrue(verrou.isHeld)
        commander("pause")
        assertTrue(verrou.isHeld)
        commander("terminer")
        assertFalse(verrou.isHeld)
    }

    @Test
    fun `terminer coupe tous les capteurs`() {
        commander("demarrer", Sport.RANDO)
        assertTrue(shadowOf(capteurs).listeners.isNotEmpty())
        assertTrue(shadowOf(gps).getLocationRequests(LocationManager.GPS_PROVIDER).isNotEmpty())
        commander("terminer")
        assertTrue(shadowOf(capteurs).listeners.isEmpty())
        assertTrue(shadowOf(gps).getLocationRequests(LocationManager.GPS_PROVIDER).isEmpty())
    }

    @Test
    fun `a pied les pas du telephone sont comptes`() {
        shadowOf(contexte as Application).grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)
        val podometre = ShadowSensor.newInstance(Sensor.TYPE_STEP_COUNTER)
        shadowOf(capteurs).addSensor(podometre)
        commander("demarrer", Sport.RANDO)
        listOf(41_000f, 41_120f).forEach {
            avancer(60_000)
            shadowOf(capteurs).sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(podometre).setValues(floatArrayOf(it)).build())
            vider()
        }
        avancer(1_000)
        assertEquals(120L, ServiceEnregistrement.enCours.value!!.bilan.pas)
    }

    private fun position(precisionM: Float, avanceMs: Long = 0, completer: Location.() -> Unit = {}) {
        shadowOf(gps).simulateLocation(
            Location(LocationManager.GPS_PROVIDER).apply {
                latitude = 45.9
                longitude = 6.87
                accuracy = precisionM
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() + avanceMs * 1_000_000
                time = System.currentTimeMillis()
                completer()
            },
        )
        vider()
        avancer(1_000)
    }

    @Test
    fun `la precision annoncee par le gps arrive jusqu'a l'ecran`() {
        commander("demarrer", Sport.SKI)
        position(4f)
        assertEquals(EtatGps.BON, ServiceEnregistrement.enCours.value!!.bilan.etatGps)
        position(40f)
        assertEquals(EtatGps.FAIBLE, ServiceEnregistrement.enCours.value!!.bilan.etatGps)
    }

    @Test
    fun `l'altitude est ramenee au niveau de la mer`() {
        commander("demarrer", Sport.VELO)
        repeat(5) { position(4f) { altitude = 1_050.0 } }
        assertEquals(996.0, ServiceEnregistrement.enCours.value!!.bilan.altitudeM!!, 2.0)
    }

    @Test
    fun `une position datee du futur ne bloque pas la sortie`() {
        commander("demarrer", Sport.SKI)
        position(4f, avanceMs = 3_600_000)
        avancer(5_000)
        position(4f)
        val b = ServiceEnregistrement.enCours.value!!.bilan
        assertTrue("${b.dureeMs}", b.dureeMs < 60_000)
        assertEquals(EtatGps.BON, b.etatGps)
    }

    @Test
    fun `un economiseur qui coupe le gps previent`() {
        val energie = shadowOf(contexte.getSystemService(PowerManager::class.java))
        commander("demarrer", Sport.SKI)
        energie.setIsPowerSaveMode(true)
        energie.setLocationPowerSaveMode(PowerManager.LOCATION_MODE_FOREGROUND_ONLY)
        avancer(1_500)
        assertNull(alerte)
        energie.setLocationPowerSaveMode(PowerManager.LOCATION_MODE_GPS_DISABLED_WHEN_SCREEN_OFF)
        avancer(1_500)
        assertTrue(textes().single().startsWith("L'économiseur"))
    }

    private fun Any.champ(nom: String): Field = javaClass.getDeclaredField(nom).apply { isAccessible = true }

    @Test
    fun `un telephone plein previent, puis se tait des que l'ecriture repart`() {
        commander("demarrer", Sport.SKI)
        val enregistreur = service.get().let { it.champ("enregistreur").get(it)!! }
        val journal = enregistreur.champ("journal").get(enregistreur)!!
        val flux = journal.champ("flux")
        val bon = flux.get(journal)
        flux.set(journal, object : FileOutputStream(File(contexte.cacheDir, "plein")) {
            override fun write(octets: ByteArray) = throw IOException("Plus de place")
        })
        jouer(Sport.SKI, 0..10)
        assertEquals(listOf(TELEPHONE_PLEIN), textes())
        assertEquals(TELEPHONE_PLEIN, ServiceEnregistrement.enCours.value!!.avertissement)
        flux.set(journal, bon)
        jouer(Sport.SKI, 11..20)
        assertNull(alerte)
        val attendu = ServiceEnregistrement.enCours.value!!.bilan.distanceM
        commander("terminer")
        assertEquals(attendu, depot(contexte).activites().single().distanceM, 5.0)
    }

    @Test
    fun `un plantage previent tout de suite et laisse android faire son travail`() {
        val avant = Thread.getDefaultUncaughtExceptionHandler()
        try {
            var transmis = 0
            Thread.setDefaultUncaughtExceptionHandler { _, _ -> transmis++ }
            Vigie::class.java.getDeclaredField("plantagesSurveilles").apply { isAccessible = true }.set(null, false)
            service = Robolectric.buildService(ServiceEnregistrement::class.java).create()
            Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), IllegalStateException())
            assertNull(alerte)
            commander("demarrer", Sport.SKI)
            Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), IllegalStateException())
            assertEquals(listOf(SORTIE_INTERROMPUE), textes())
            assertEquals(2, transmis)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(avant)
        }
    }

    @Test
    fun `une reprise refusee par android previent`() {
        commander("demarrer", Sport.SKI)
        service.destroy()
        shadowOf(contexte as Application).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        service = Robolectric.buildService(ServiceEnregistrement::class.java).create()
        service.withIntent(null).startCommand(0, 1)
        assertEquals(listOf(SORTIE_INTERROMPUE), textes())
        assertNotNull(depot(contexte).interrompue())
    }

    @Test
    fun `une demo reste marquee dans la liste`() {
        service.withIntent(intention("demarrer").putExtra("sport", "SKI").putExtra("demo", true)).startCommand(0, 1)
        vider()
        assertTrue(ServiceEnregistrement.enCours.value!!.demo)
        commander("terminer")
        assertTrue(depot(contexte).activites().single().demo)
    }
}
