package fr.plbls.arpente

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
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
import fr.plbls.arpente.moteur.Resume
import fr.plbls.arpente.moteur.SortieInterrompue
import fr.plbls.arpente.moteur.Sport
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
    private fun Accueil(
        liste: List<Resume>? = activites,
        interrompue: SortieInterrompue? = null,
        refus: Refus? = null,
        surDepart: (Sport) -> Unit = {},
        surDemo: ((Sport) -> Unit)? = null,
        surReprise: () -> Unit = {},
        surCloture: (SortieInterrompue) -> Unit = {},
    ) = EcranAccueil(liste, interrompue, refus, surDepart, surDemo, {}, surReprise, surCloture, {})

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
        afficher { EcranEnregistrement(EnCours("1", sortieSimulee(Sport.RANDO, 800).bilan, false), {}, { fini = true }) }
        regle.onNodeWithText("Terminer").performClick()
        regle.onNodeWithText("Continuer").performClick()
        assertFalse(fini)
        regle.onNodeWithText("Terminer").performClick()
        regle.onNodeWithText("Oui, terminer").performClick()
        assertTrue(fini)
    }

    @Test
    fun `ski en direct`() {
        afficher { EcranEnregistrement(EnCours("1", sortieSimulee(Sport.SKI, 500).bilan, false), {}, {}) }
        regle.onNodeWithText("GPS actif").assertIsDisplayed()
        capturer("ski_direct")
    }

    @Test
    fun `gps perdu en ski`() {
        val sortie = sortieSimulee(Sport.SKI, 1_000)
        afficher { EcranEnregistrement(EnCours("1", sortie.bilan, false), {}, {}) }
        regle.onNodeWithText("GPS perdu", substring = true).assertIsDisplayed()
        regle.onNodeWithText("–").assertIsDisplayed()
        capturer("ski_gps_perdu")
    }

    @Test
    @Config(qualifiers = "fr-w411dp-h891dp-night-xxhdpi")
    fun `rando de nuit et memoire pleine`() {
        afficher { EcranEnregistrement(EnCours("1", sortieSimulee(Sport.RANDO, 3_000).bilan, true), {}, {}) }
        regle.onNodeWithText("Le téléphone est plein", substring = true).assertIsDisplayed()
        capturer("rando_nuit")
    }

    @Test
    @Config(qualifiers = "fr-w320dp-h568dp-xhdpi", fontScale = 1.5f)
    fun `petit ecran et grande police`() {
        afficher { EcranEnregistrement(EnCours("1", sortieSimulee(Sport.VELO, 3_000).bilan, false), {}, {}) }
        regle.onNodeWithText("Terminer").assertIsDisplayed()
        regle.onNodeWithText("Altitude").performScrollTo().assertIsDisplayed()
        capturer("petit_ecran")
    }

    @Test
    @Config(qualifiers = "fr-w411dp-h2600dp-xhdpi")
    fun `detail d'une journee de ski`() {
        afficher { EcranSortie(sortieSimulee(Sport.SKI), {}, {}) }
        regle.onNodeWithText("Une coupure GPS", substring = true).assertIsDisplayed()
        capturer("detail_ski")
    }

    @Test
    @Config(qualifiers = "fr-w411dp-h2600dp-xhdpi")
    fun `detail d'une rando et suppression confirmee`() {
        var supprimee = false
        afficher { EcranSortie(sortieSimulee(Sport.RANDO), {}, { supprimee = true }) }
        regle.onNodeWithText("Km 11").performScrollTo().assertIsDisplayed()
        capturer("detail_rando")
        regle.onNodeWithText("Supprimer").performScrollTo().performClick()
        assertFalse(supprimee)
        regle.onNodeWithText("Oui, supprimer").performClick()
        assertTrue(supprimee)
    }

    @Test
    fun `une sortie sans aucune position s'affiche`() {
        val vide = sortieSimulee(Sport.VELO, 3, Reglages(barometre = false))
        afficher { EcranSortie(vide, {}, {}) }
        regle.onNodeWithText("Vélo").assertIsDisplayed()
    }
}
