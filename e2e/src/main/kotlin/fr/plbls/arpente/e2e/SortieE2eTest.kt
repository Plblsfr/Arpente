package fr.plbls.arpente.e2e

import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import fr.plbls.arpente.moteur.PositionGps
import fr.plbls.arpente.simulateur.ParcoursTypes
import fr.plbls.arpente.simulateur.Reglages
import fr.plbls.arpente.simulateur.capter
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.regex.Pattern

@RunWith(AndroidJUnit4::class)
class SortieE2eTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val contexte: Context = instrumentation.context
    private val appareil = UiDevice.getInstance(instrumentation)
    private val gps = contexte.getSystemService(LocationManager::class.java)
    private val positions = capter(ParcoursTypes.velo(), Reglages(premierFixS = 0), 0)
        .filterIsInstance<PositionGps>()
        .drop(60)
        .iterator()

    @Before
    fun preparer() {
        shell("settings put global hide_error_dialogs 1")
        appareil.findObject(By.res("android:id/aerr_close"))?.click()
        shell("pm clear $APP")
        buildList {
            add("ACCESS_FINE_LOCATION")
            add("ACCESS_COARSE_LOCATION")
            if (Build.VERSION.SDK_INT >= 29) add("ACTIVITY_RECOGNITION")
            if (Build.VERSION.SDK_INT >= 33) add("POST_NOTIFICATIONS")
        }.forEach { shell("pm grant $APP android.permission.$it") }
        shell("pm grant ${contexte.packageName} android.permission.ACCESS_FINE_LOCATION")
        shell("appops set ${contexte.packageName} android:mock_location allow")
        appareil.wakeUp()
        shell("wm dismiss-keyguard")
        simulerGps()
        ouvrir()
    }

    @After
    fun fermer() {
        shell("am force-stop $APP")
        gps.removeTestProvider(LocationManager.GPS_PROVIDER)
        shell("svc wifi enable")
        shell("svc data enable")
    }

    @Test
    fun uneSortieTraverseLeGpsDuTelephoneEcranEteintEtCoupureComprise() {
        toucher(By.text("Vélo"))
        voir(By.textStartsWith("Recherche du GPS"))
        rouler(15)
        voir(By.textStartsWith("GPS actif"))
        toucher(By.text("Carte"))
        voir(By.desc("Carte de la sortie"))
        rouler(5)
        toucher(By.text("Chiffres"))

        appareil.pressHome()
        appareil.sleep()
        rouler(20)
        appareil.wakeUp()
        shell("wm dismiss-keyguard")
        ouvrir()
        rouler(3)
        voir(By.textStartsWith("GPS actif"))

        Thread.sleep(12_000)
        voir(By.textStartsWith("GPS perdu"))
        positions.asSequence().take(12).forEach { _ -> }
        rouler(8)
        voir(By.textStartsWith("GPS actif"))

        toucher(By.text("Pause"))
        voir(By.text("En pause"))
        toucher(By.text("Reprendre"))
        terminer()
        voir(By.textStartsWith("Une coupure GPS"))
        val distance = metres("Distance")
        assertTrue("distance $distance", distance in 250.0..600.0)
        toucher(By.text("Retour"))
        voir(By.text("Vos sorties"))
        voir(By.textStartsWith("Vélo"))
    }

    @Test
    fun uneSortieInterrompueParUnArretForceReprend() {
        toucher(By.text("Vélo"))
        rouler(20)
        voir(By.textStartsWith("GPS actif"))
        shell("am force-stop $APP")
        ouvrir()
        voir(By.text("Sortie interrompue"))
        toucher(By.text("Reprendre la sortie"))
        rouler(10)
        voir(By.textStartsWith("GPS actif"))
        terminer()
        val distance = metres("Distance")
        assertTrue("distance $distance", distance in 120.0..400.0)
    }

    @Test
    fun uneJourneeDeSkiAccelereeVaJusquAuDetail() {
        toucher(By.textStartsWith("Démo ski"))
        voir(By.textStartsWith("GPS perdu. L'altitude"), 40_000)
        voir(By.textStartsWith("GPS actif"), 20_000)
        toucher(By.text("Carte"))
        voir(By.desc("Carte de la sortie"))
        Thread.sleep(75_000)
        capturer("carte_direct")
        terminer()
        voir(By.textStartsWith("Une coupure GPS"))
        voir(By.desc("Carte de la sortie"))
        Thread.sleep(8_000)
        capturer("carte_detail")
        appareil.findObject(By.scrollable(true)).scrollUntil(
            Direction.DOWN,
            Until.hasObject(By.textStartsWith("Remontée mécanique")),
        )
        voir(By.textStartsWith("Descente"))
        appareil.findObject(By.scrollable(true)).scrollUntil(Direction.DOWN, Until.hasObject(By.text("Partager")))
        toucher(By.text("Partager"))
        voir(By.text(Pattern.compile("arpente-ski-.*\\.gpx")))
        capturer("partage")
        appareil.pressBack()
        voir(By.text("Partager"))
    }

    @Test
    fun laCarteSOuvreEtSeFermeSansArreterLaSortie() {
        toucher(By.textStartsWith("Démo ski"))
        repeat(12) { tour ->
            toucher(By.text("Carte"))
            voir(By.desc("Carte de la sortie"))
            Thread.sleep(tour * 250L)
            toucher(By.text("Chiffres"))
        }
        terminer()
    }

    @Test
    fun laVerificationEssaieLesVraisCapteurs() {
        toucher(By.text("Vérifier le téléphone"))
        voir(By.text("GPS : en cours"))
        rouler(5)
        voir(By.text("GPS : bon"))
        voir(By.textStartsWith("Prêt"))
        capturer("verification")
        toucher(By.text("Retour"))
        voir(By.text("Vos sorties"))
    }

    @Test
    fun laCarteTelechargeeSertSansReseau() {
        toucher(By.text("Vérifier le téléphone"))
        rouler(5)
        voir(By.text("GPS : bon"))
        toucher(By.text("Retour"))
        toucher(By.text("Télécharger une carte"))
        voir(By.desc("Carte à télécharger"))
        Thread.sleep(5_000)
        toucher(By.text("Télécharger cette zone"))
        voir(By.textStartsWith("Une zone prête"), 240_000)
        capturer("carte_telechargee")
        toucher(By.text("Retour"))
        shell("svc wifi disable")
        shell("svc data disable")
        Thread.sleep(5_000)
        toucher(By.text("Vélo"))
        rouler(15)
        toucher(By.text("Carte"))
        voir(By.textStartsWith("Hors connexion"))
        rouler(10)
        capturer("carte_sans_reseau")
        terminer()
    }

    @Test
    fun unPlantageEnArrierePlanRepartOuPrevient() {
        toucher(By.text("Vélo"))
        rouler(10)
        voir(By.textStartsWith("GPS actif"))
        appareil.pressHome()
        shell("am crash $APP")
        val fin = SystemClock.elapsedRealtime() + 90_000
        var notifications = ""
        while (SystemClock.elapsedRealtime() < fin && "s'est interrompue" !in notifications && "Pause" !in notifications) {
            Thread.sleep(5_000)
            notifications = shell("dumpsys notification --noredact").lines().filter { APP in it || "android.t" in it || "actions" in it || "] \"" in it }.joinToString("\n")
        }
        assertTrue(notifications, "s'est interrompue" in notifications || "Pause" in notifications)
        ouvrir()
        try {
            appareil.wait(Until.findObject(By.text("Reprendre la sortie")), 5_000)?.click()
        } catch (_: StaleObjectException) {
        }
        rouler(10)
        voir(By.textStartsWith("GPS actif"))
        terminer()
    }

    private fun simulerGps() {
        try {
            gps.removeTestProvider(LocationManager.GPS_PROVIDER)
        } catch (_: IllegalArgumentException) {
        }
        @Suppress("DEPRECATION")
        gps.addTestProvider(LocationManager.GPS_PROVIDER, false, true, false, false, true, true, true, 1, 1)
        gps.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
    }

    private fun rouler(secondes: Int) = repeat(secondes) {
        val p = positions.next()
        gps.setTestProviderLocation(
            LocationManager.GPS_PROVIDER,
            Location(LocationManager.GPS_PROVIDER).apply {
                latitude = p.latitude
                longitude = p.longitude
                accuracy = p.precisionM.toFloat()
                altitude = p.altitudeM!!
                speed = p.vitesseMs!!.toFloat()
                bearing = (p.capDeg ?: 0.0).toFloat()
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
        Thread.sleep(1_000)
    }

    private fun ouvrir() {
        contexte.startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(APP, "fr.plbls.arpente.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        voir(By.pkg(APP).depth(0))
    }

    private fun terminer() {
        toucher(By.text("Terminer"))
        toucher(By.text("Oui, terminer"))
        voir(By.text("Supprimer"))
    }

    private fun metres(nom: String): Double {
        val bloc = voir(By.text(Pattern.compile("$nom\\b.*", Pattern.DOTALL)))
        val texte = (listOf(bloc.text) + bloc.children.map { it.text } + bloc.parent.children.map { it.text }).joinToString(" ")
        val (nombre, unite) = Regex("([\\d,]+) (km|m)\\b").find(texte)?.destructured ?: throw AssertionError("Pas de mesure dans « $texte »")
        return nombre.replace(',', '.').toDouble() * if (unite == "km") 1_000 else 1
    }

    private fun toucher(cible: BySelector) {
        repeat(5) {
            try {
                return voir(cible).click()
            } catch (_: StaleObjectException) {
                Thread.sleep(200)
            }
        }
        throw AssertionError("Toujours redessiné : $cible")
    }

    private fun voir(cible: BySelector, delaiMs: Long = 10_000): UiObject2 =
        appareil.wait(Until.findObject(cible), delaiMs) ?: run {
            capturer("echec_${System.currentTimeMillis()}")
            throw AssertionError("Introuvable : $cible\n" + ByteArrayOutputStream().also(appareil::dumpWindowHierarchy))
        }

    private fun capturer(nom: String) {
        shell("mkdir -p $CAPTURES")
        shell("screencap -p $CAPTURES/$nom.png")
    }

    private fun shell(commande: String) = appareil.executeShellCommand(commande)

    private companion object {
        const val APP = "fr.plbls.arpente.debug"
        const val CAPTURES = "/data/local/tmp/captures"
    }
}
