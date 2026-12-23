package fr.plbls.arpente

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.plbls.arpente.moteur.Coordonnees
import fr.plbls.arpente.moteur.PointTrace
import fr.plbls.arpente.moteur.Sport
import fr.plbls.arpente.moteur.lireJournal
import fr.plbls.arpente.simulateur.ParcoursTypes
import fr.plbls.arpente.simulateur.Reglages
import fr.plbls.arpente.simulateur.capter
import java.io.File
import java.io.IOException
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExportTest {
    private val contexte = ApplicationProvider.getApplicationContext<Context>()

    private fun point(latitude: Double, coupure: Boolean) =
        PointTrace(DEBUT_MS, Coordonnees(latitude, 6.5), 1_800.0, 3.0, 0.0, coupure)

    @Test
    fun `une sortie enregistree se partage et s'ecrit en gpx`() {
        val enregistreur = depot(contexte).demarrer(Sport.SKI, DEBUT_MS)
        capter(ParcoursTypes.ski(), Reglages(coupures = listOf(300..400)), DEBUT_MS).take(3_000).forEach(enregistreur::ajouter)
        enregistreur.terminer(DEBUT_MS + 1_000_000)

        val choix = partagerGpx(contexte, enregistreur.id)
        val envoi = IntentCompat.getParcelableExtra(choix, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(TYPE_GPX, envoi.type)
        val adresse = IntentCompat.getParcelableExtra(envoi, Intent.EXTRA_STREAM, Uri::class.java)!!
        val partage = contexte.contentResolver.openInputStream(adresse)!!.reader().readText()
        assertTrue(partage.contains("<trkpt"))
        assertEquals(2, partage.split("<trkseg>").size - 1)

        val cible = File(contexte.cacheDir, "copie.gpx")
        ecrireGpx(contexte, enregistreur.id, Uri.fromFile(cible))
        assertEquals(partage, cible.readText())

        val brut = IntentCompat.getParcelableExtra(partagerBrut(contexte, enregistreur.id), Intent.EXTRA_INTENT, Intent::class.java)!!
        val flux = contexte.contentResolver.openInputStream(IntentCompat.getParcelableExtra(brut, Intent.EXTRA_STREAM, Uri::class.java)!!)!!
        val copie = File(contexte.cacheDir, "copie.csv").apply { writeBytes(flux.readBytes()) }
        assertEquals(depot(contexte).ouvrir(enregistreur.id)!!.moteur.bilan(), lireJournal(copie)!!.moteur.bilan())
    }

    @Test(expected = IOException::class)
    fun `une sortie introuvable est signalee`() {
        partagerGpx(contexte, "404")
    }

    @Test
    fun `le nom du fichier donne le sport et la date`() {
        val fuseau = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"))
        try {
            assertEquals("arpente-ski-2025-12-22-1140.gpx", nomGpx(Sport.SKI, DEBUT_MS))
        } finally {
            TimeZone.setDefault(fuseau)
        }
    }

    @Test
    fun `le nombre de tuiles d'une zone reste raisonnable`() {
        assertTrue(nombreTuiles(45.35, 45.25, 6.65, 6.50) in 200..400)
        assertTrue(nombreTuiles(51.0, 42.0, 8.0, -5.0) > 100_000)
    }

    @Test
    fun `la carte separe ce qui est mesure de ce qui est suppose`() {
        val trace = listOf(point(45.1, true), point(45.2, false), point(45.3, true), point(45.4, false))
        assertEquals(listOf(listOf(45.1, 45.2), listOf(45.3, 45.4)), lignesMesurees(trace).map { l -> l.map { it.latitude } })
        assertEquals(listOf(listOf(45.2, 45.3)), lignesSupposees(trace).map { l -> l.map { it.latitude } })
        assertEquals(
            """{"type":"Feature","properties":{},"geometry":{"type":"MultiLineString","coordinates":[[[6.500000,45.200000],[6.500000,45.300000]]]}}""",
            geoJson(lignesSupposees(trace)),
        )
    }
}
