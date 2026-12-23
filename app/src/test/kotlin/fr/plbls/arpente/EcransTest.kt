package fr.plbls.arpente

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import fr.plbls.arpente.moteur.Interruption
import fr.plbls.arpente.moteur.Moteur
import fr.plbls.arpente.moteur.Pause
import fr.plbls.arpente.moteur.PointTrace
import fr.plbls.arpente.moteur.Resume
import fr.plbls.arpente.moteur.SortieInterrompue
import fr.plbls.arpente.moteur.Sport
import fr.plbls.arpente.moteur.TypeSegment
import fr.plbls.arpente.simulateur.Reglages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "fr-w411dp-h891dp-xxhdpi")
class EcransTest {
    @get:Rule
    val regle = createComposeRule()

    private val activites = listOf(
        Resume("3", Sport.SKI, DEBUT_MS, 15_300_000, 41_200.0, 5_200.0, 5_350.0, 11),
        Resume("2", Sport.RANDO, DEBUT_MS - 86_400_000 * 4, 13_400_000, 11_380.0, 1_126.0, 1_026.0, 0),
        Resume("1", Sport.VELO, DEBUT_MS - 86_400_000 * 9, 6_650_000, 42_040.0, 711.0, 680.0, 0),
    )

    private fun afficher(contenu: @Composable () -> Unit) = regle.setContent { ThemeArpente { Surface { contenu() } } }

    private fun capturer(nom: String) =
        regle.onRoot().captureRoboImage("build/captures/$nom.png", RoborazziOptions())

    @Composable
    private fun FausseCarte(trace: List<PointTrace>, modifier: Modifier) =
        Box(modifier.fillMaxWidth().background(Color.LightGray)) { Text("Carte de ${trace.size} points") }

    @Composable
    private fun Accueil(
        liste: List<Resume>? = activites,
        interrompue: SortieInterrompue? = null,
        refus: Refus? = null,
        surDepart: (Sport) -> Unit = {},
        surDemo: ((Sport) -> Unit)? = null,
        surReprise: () -> Unit = {},
        surCloture: (SortieInterrompue) -> Unit = {},
    ) = EcranAccueil(liste, interrompue, refus, surDepart, surDemo, {}, surReprise, surCloture, {}, {}, {})

    @Test
    fun `accueil propose les quatre sports et l'historique`() {
        val choisis = mutableListOf<Sport>()
        afficher { Accueil(surDepart = choisis::add) }
        listOf("Marche", "Randonnée", "Vélo", "Ski").forEach { regle.onAllNodes(hasText(it) and hasClickAction())[0].performClick() }
        assertEquals(Sport.entries.toList(), choisis)
        regle.onNodeWithText("11 descentes").assertIsDisplayed()
        regle.onNodeWithText("11,38 km").assertIsDisplayed()
        capturer("accueil")
    }

    @Test
    fun `la version de test propose une demo par sport`() {
        var demo: Sport? = null
        afficher { Accueil(surDemo = { demo = it }) }
        regle.onNodeWithText("Démo randonnée").performClick()
        assertEquals(Sport.RANDO, demo)
        capturer("accueil_demo")
    }

    @Test
    fun `accueil vide et position refusee`() {
        afficher { Accueil(liste = emptyList(), refus = Refus.PERMISSION) }
        regle.onNodeWithText("Ouvrir les réglages").assertIsDisplayed()
        regle.onNodeWithText("Rien pour l'instant", substring = true).assertIsDisplayed()
        capturer("accueil_refus")
    }

    @Test
    fun `une sortie interrompue se reprend ou se termine`() {
        var reprise = false
        var cloture = false
        afficher { Accueil(interrompue = SortieInterrompue("9", Sport.SKI, DEBUT_MS), surReprise = { reprise = true }, surCloture = { cloture = true }) }
        regle.onNodeWithText("Marche").assertDoesNotExist()
        capturer("interrompue")
        regle.onNodeWithText("Reprendre la sortie").performClick()
        regle.onNodeWithText("La terminer ici").performClick()
        assertTrue(reprise && cloture)
    }

    @Test
    fun `terminer demande une confirmation`() {
        var fini = false
        afficher { EcranEnregistrement(EnCours("1", sortieSimulee(Sport.RANDO, 800).bilan), {}, { fini = true }, { t, m -> FausseCarte(t, m) }) }
        regle.onNodeWithText("Terminer").performClick()
        regle.onNodeWithText("Continuer").performClick()
        assertFalse(fini)
        regle.onNodeWithText("Terminer").performClick()
        regle.onNodeWithText("Oui, terminer").performClick()
        assertTrue(fini)
    }

    @Test
    fun `ski en direct`() {
        afficher { EcranEnregistrement(EnCours("1", sortieSimulee(Sport.SKI, 500).bilan), {}, {}, { t, m -> FausseCarte(t, m) }) }
        regle.onNodeWithText("GPS actif").assertIsDisplayed()
        capturer("ski_direct")
    }

    @Test
    fun `la carte en direct suit la trace et rend les chiffres`() {
        val sortie = sortieSimulee(Sport.SKI, 500)
        var trace = sortie.trace.take(10)
        afficher { EcranEnregistrement(EnCours("1", sortie.bilan) { trace }, {}, {}, { t, m -> FausseCarte(t, m) }) }
        regle.onNodeWithText("Carte").performClick()
        regle.waitUntil(5_000) { regle.onAllNodes(hasText("Carte de 10 points")).fetchSemanticsNodes().isNotEmpty() }
        trace = sortie.trace
        regle.mainClock.advanceTimeBy(5_100)
        regle.waitUntil(5_000) { regle.onAllNodes(hasText("Carte de ${sortie.trace.size} points")).fetchSemanticsNodes().isNotEmpty() }
        regle.onNodeWithText("Terminer").assertIsDisplayed()
        capturer("ski_carte")
        regle.onNodeWithText("Chiffres").performClick()
        regle.onNodeWithText("Vitesse").assertIsDisplayed()
    }

    @Test
    fun `gps perdu en ski`() {
        val sortie = sortieSimulee(Sport.SKI, 1_000)
        afficher { EcranEnregistrement(EnCours("1", sortie.bilan), {}, {}, { t, m -> FausseCarte(t, m) }) }
        regle.onNodeWithText("GPS perdu", substring = true).assertIsDisplayed()
        regle.onNodeWithText("–").assertIsDisplayed()
        capturer("ski_gps_perdu")
    }

    @Test
    @Config(qualifiers = "fr-w411dp-h891dp-night-xxhdpi")
    fun `rando de nuit et memoire pleine`() {
        afficher { EcranEnregistrement(EnCours("1", sortieSimulee(Sport.RANDO, 3_000).bilan, TELEPHONE_PLEIN), {}, {}, { t, m -> FausseCarte(t, m) }) }
        regle.onNodeWithText("Le téléphone est plein", substring = true).assertIsDisplayed()
        capturer("rando_nuit")
    }

    @Test
    @Config(qualifiers = "fr-w320dp-h568dp-xhdpi", fontScale = 1.5f)
    fun `petit ecran et grande police`() {
        afficher { EcranEnregistrement(EnCours("1", sortieSimulee(Sport.VELO, 3_000).bilan), {}, {}, { t, m -> FausseCarte(t, m) }) }
        regle.onNodeWithText("Terminer").assertIsDisplayed()
        regle.onNodeWithText("Altitude").performScrollTo().assertIsDisplayed()
        capturer("petit_ecran")
    }

    @Test
    @Config(qualifiers = "fr-w411dp-h2600dp-xhdpi")
    fun `detail d'une journee de ski`() {
        afficher { EcranSortie(sortieSimulee(Sport.SKI), {}, {}, {}, {}, {}, { t, m -> FausseCarte(t, m) }) }
        regle.onNodeWithText("Une coupure GPS", substring = true).assertIsDisplayed()
        capturer("detail_ski")
    }

    @Test
    @Config(qualifiers = "fr-w411dp-h2600dp-xhdpi")
    fun `detail d'une rando et suppression confirmee`() {
        var supprimee = false
        var partage = false
        var enregistre = false
        var brut = false
        afficher { EcranSortie(sortieSimulee(Sport.RANDO), {}, { supprimee = true }, { partage = true }, { enregistre = true }, { brut = true }, { t, m -> FausseCarte(t, m) }) }
        regle.onNodeWithText("Km 11").performScrollTo().assertIsDisplayed()
        capturer("detail_rando")
        regle.onNodeWithText("Partager").performScrollTo().performClick()
        regle.onNodeWithText("Enregistrer").performScrollTo().performClick()
        regle.onNodeWithText("Partager l'enregistrement brut").performScrollTo().performClick()
        assertTrue(partage && enregistre && brut)
        regle.onNodeWithText("Supprimer").performScrollTo().performClick()
        assertFalse(supprimee)
        regle.onNodeWithText("Oui, supprimer").performClick()
        assertTrue(supprimee)
    }

    @Test
    fun `une pause oubliee se voit pendant et apres la sortie`() {
        val moteur = Moteur(Sport.SKI, 0)
        moteur.ajouter(Pause(600_000))
        val bilan = moteur.bilan(3 * 3_600_000)
        var fini by mutableStateOf(false)
        afficher {
            if (fini) EcranSortie(Sortie("1", 0, bilan, emptyList()), {}, {}, {}, {}, {}, { t, m -> FausseCarte(t, m) })
            else EcranEnregistrement(EnCours("1", bilan, silence(bilan)), {}, {}, { t, m -> FausseCarte(t, m) })
        }
        regle.onNodeWithText("en pause depuis plus de 30 minutes", substring = true).assertIsDisplayed()
        capturer("pause_oubliee")
        fini = true
        regle.onNodeWithText("Une coupure GPS, 10:00 au total.").assertIsDisplayed()
        regle.onNodeWithText("2:50:00").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "fr-w411dp-h2600dp-xhdpi")
    fun `une demo interrompue avec un retour en telecabine dit tout au detail`() {
        val sortie = sortieSimulee(Sport.SKI)
        val b = sortie.bilan
        val heureMs = 3_600_000L
        val bilan = b.copy(
            segments = b.segments.map { if (it == b.descentes.last()) it.copy(type = TypeSegment.DESCENTE_TRANSPORTEE) else it },
            interruptions = listOf(Interruption(DEBUT_MS + heureMs, DEBUT_MS + 2 * heureMs)),
        )
        afficher { EcranSortie(sortie.copy(bilan = bilan, demo = true), {}, {}, {}, {}, {}, { t, m -> FausseCarte(t, m) }) }
        regle.onNodeWithText("Ski, démo").assertIsDisplayed()
        regle.onNodeWithText("Descente en télécabine ou en véhicule").performScrollTo().assertIsDisplayed()
        regle.onNodeWithText("Sortie interrompue de ${heure(DEBUT_MS + heureMs)} à ${heure(DEBUT_MS + 2 * heureMs)} : rien n'a été mesuré.").assertExists()
        regle.onNodeWithText(distance(bilan.distanceSansRemonteesM)).assertExists()
        capturer("detail_demo")
    }

    @Test
    fun `une vitesse jamais mesuree ne vaut pas zero`() {
        val bilan = sortieSimulee(Sport.SKI, 500).bilan.copy(vitesseMaxMs = 0.0, enVehicule = true, distanceEstimeeM = 1_240.0)
        assertEquals("–", statistiquesEnDirect(bilan).single { it.nom == "Maximum" }.valeur)
        assertEquals("–", statistiquesCompletes(bilan).single { it.nom == "Maximum" }.valeur)
        assertTrue(silence(bilan)!!.startsWith("Vous semblez être en véhicule"))
        assertEquals("GPS actif. 1,24 km estimés pendant les coupures.", texteReception(null, bilan))
    }

    @Test
    fun `une sortie sans aucune position s'affiche`() {
        val vide = sortieSimulee(Sport.VELO, 3, Reglages(barometre = false))
        afficher { EcranSortie(vide, {}, {}, {}, {}, {}, { t, m -> FausseCarte(t, m) }) }
        regle.onNodeWithText("Vélo").assertIsDisplayed()
        regle.onNodeWithText("Partager").assertDoesNotExist()
        regle.onNodeWithText("Carte de", substring = true).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "fr-w411dp-h1200dp-xhdpi")
    fun `verification qui bloque puis qui rassure`() {
        val remedes = mutableListOf<Remede>()
        var etat by mutableStateOf(EtatTelephone(localisationActive = false, batterieSansRestriction = false, barometre = false))
        afficher { EcranVerification(controler(etat), {}, remedes::add) }
        regle.onNodeWithText("Pas encore prêt").assertIsDisplayed()
        regle.onNodeWithText("Activer la localisation").performClick()
        regle.onNodeWithText("Lever la restriction").performClick()
        assertEquals(listOf(Remede.LOCALISATION, Remede.BATTERIE), remedes)
        capturer("verification_bloque")
        etat = EtatTelephone(precisionM = 4.2, notificationsAutorisees = false, essaiS = 10)
        regle.onNodeWithText("Prêt, avec des réserves").assertIsDisplayed()
        regle.onNodeWithText("Prêt à partir").assertDoesNotExist()
        capturer("verification_reserves")
        etat = EtatTelephone(precisionM = 4.2, pressionHpa = 768.0)
        regle.onNodeWithText("Prêt à partir").assertIsDisplayed()
        regle.onNodeWithText("Position reçue, à 4 m près.").assertIsDisplayed()
        capturer("verification_prete")
    }

    @Test
    fun `la carte hors connexion annonce son avancement`() {
        var etat by mutableStateOf(EtatCartes())
        var demandes = 0
        afficher { EcranCartes(etat, {}, { demandes++ }, {}) { FausseCarte(emptyList(), it) } }
        regle.onNodeWithText("Télécharger cette zone").performClick()
        assertEquals(1, demandes)
        etat = EtatCartes(pourcent = 42)
        regle.onNodeWithText("42 %", substring = true).assertIsDisplayed()
        etat = EtatCartes(zones = 1, octets = 38_000_000)
        regle.onNodeWithText("Une zone prête, 38 Mo.").assertIsDisplayed()
        capturer("cartes")
    }
}
