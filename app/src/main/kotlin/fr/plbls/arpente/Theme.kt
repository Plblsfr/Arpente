package fr.plbls.arpente

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

private val papier = lightColorScheme(
    primary = Color(0xFF101010),
    onPrimary = Color(0xFFFAF6F3),
    secondaryContainer = Color(0xFFF0EAE6),
    onSecondaryContainer = Color(0xFF101010),
    tertiary = Color(0xFFC8607F),
    tertiaryContainer = Color(0xFFF4C7D5),
    onTertiaryContainer = Color(0xFF101010),
    background = Color(0xFFFAF6F3),
    onBackground = Color(0xFF101010),
    surface = Color(0xFFFAF6F3),
    onSurface = Color(0xFF101010),
    onSurfaceVariant = Color(0xFF6B6560),
    surfaceContainerLowest = Color.White,
    surfaceContainerHigh = Color.White,
    outlineVariant = Color(0xFFDFD8D3),
    error = Color(0xFFA83355),
)

private val fusain = darkColorScheme(
    primary = Color(0xFFEDEDED),
    onPrimary = Color(0xFF121212),
    secondaryContainer = Color(0xFF1E1E1E),
    onSecondaryContainer = Color(0xFFEDEDED),
    tertiary = Color(0xFFE07A9A),
    tertiaryContainer = Color(0xFF5B2A3C),
    onTertiaryContainer = Color(0xFFEDEDED),
    background = Color(0xFF121212),
    onBackground = Color(0xFFEDEDED),
    surface = Color(0xFF121212),
    onSurface = Color(0xFFEDEDED),
    onSurfaceVariant = Color(0xFFB8B8B8),
    surfaceContainerLowest = Color(0xFF1C1C1C),
    surfaceContainerHigh = Color(0xFF1C1C1C),
    outlineVariant = Color(0xFF333333),
    error = Color(0xFFF2A6BD),
)

private val bricolage = FontFamily(Font(R.font.bricolage_medium, FontWeight.Medium), Font(R.font.bricolage_bold, FontWeight.Bold))
private val instrument = FontFamily(
    Font(R.font.instrument_regular, FontWeight.Normal),
    Font(R.font.instrument_medium, FontWeight.Medium),
    Font(R.font.instrument_semibold, FontWeight.SemiBold),
)

private fun titre(taille: Int, interligne: Int, graisse: FontWeight) =
    TextStyle(fontFamily = bricolage, fontSize = taille.sp, lineHeight = interligne.sp, fontWeight = graisse, letterSpacing = (-0.03).em)

private fun texte(taille: Int, interligne: Int, graisse: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = instrument, fontSize = taille.sp, lineHeight = interligne.sp, fontWeight = graisse)

private val textes = Typography(
    displayLarge = titre(80, 84, FontWeight.Bold),
    headlineLarge = titre(36, 42, FontWeight.Bold),
    headlineMedium = titre(30, 36, FontWeight.Medium),
    headlineSmall = titre(24, 30, FontWeight.Bold),
    titleLarge = titre(20, 26, FontWeight.Bold),
    titleMedium = texte(17, 24, FontWeight.SemiBold),
    bodyLarge = texte(17, 25),
    bodyMedium = texte(15, 21),
    labelLarge = texte(17, 22, FontWeight.Medium),
)

@Composable
fun ThemeArpente(contenu: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (isSystemInDarkTheme()) fusain else papier,
    typography = textes,
    shapes = Shapes(
        small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(12.dp),
        large = RoundedCornerShape(20.dp),
        extraLarge = RoundedCornerShape(28.dp),
    ),
    content = contenu,
)

@Composable
fun contour() = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)

@Composable
fun contourAlerte() = BorderStroke(1.5.dp, MaterialTheme.colorScheme.tertiary)

@Composable
fun BoutonPlein(texte: String, modifier: Modifier = Modifier, action: () -> Unit) = Button(
    onClick = action,
    modifier = modifier.heightIn(min = 64.dp),
    shape = CircleShape,
    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
) { Text(texte, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelLarge) }

@Composable
fun BoutonContour(texte: String, modifier: Modifier = Modifier, action: () -> Unit) = Button(
    onClick = action,
    modifier = modifier.heightIn(min = 64.dp),
    shape = CircleShape,
    border = contour(),
    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    colors = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ),
) { Text(texte, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelLarge) }

@Composable
fun TitreSurligne(texte: String, surligne: String, modifier: Modifier = Modifier) {
    val rose = MaterialTheme.colorScheme.tertiaryContainer
    val avancee = remember { Animatable(0f) }
    var mise by remember { mutableStateOf<TextLayoutResult?>(null) }
    LaunchedEffect(Unit) { avancee.animateTo(1f, tween(700, 150)) }
    val debut = texte.indexOf(surligne)
    Text(
        texte,
        modifier.semantics { heading() }.drawBehind {
            val m = mise ?: return@drawBehind
            val gauche = m.getBoundingBox(debut)
            val droite = m.getBoundingBox(debut + surligne.length - 1)
            val marge = 4.dp.toPx()
            val hauteur = gauche.height * 0.42f
            drawRoundRect(
                rose,
                Offset(gauche.left - marge, gauche.bottom - hauteur - gauche.height * 0.08f),
                Size((droite.right - gauche.left + 2 * marge) * avancee.value, hauteur),
                CornerRadius(4.dp.toPx()),
            )
        },
        style = MaterialTheme.typography.headlineLarge,
        onTextLayout = { mise = it },
    )
}
