package fr.plbls.arpente

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import fr.plbls.arpente.moteur.Sport
import fr.plbls.arpente.moteur.gpx
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

const val TYPE_GPX = "application/gpx+xml"

fun nomGpx(sport: Sport, debutMs: Long): String =
    "arpente-${sport.name.lowercase()}-" + DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm", Locale.ROOT)
        .format(Instant.ofEpochMilli(debutMs).atZone(ZoneId.systemDefault())) + ".gpx"

private fun exports(contexte: Context) = File(contexte.cacheDir, "exports")

fun effacerExports(contexte: Context) = exports(contexte).deleteRecursively()

fun ecrireGpx(contexte: Context, id: String, cible: Uri) {
    val contenu = lireGpx(contexte, id).second
    val flux = contexte.contentResolver.openOutputStream(cible, "wt") ?: throw IOException("Destination illisible")
    flux.use { it.write(contenu.toByteArray()) }
}

fun partagerGpx(contexte: Context, id: String): Intent {
    val (nom, contenu) = lireGpx(contexte, id)
    return intentionPartage(contexte, nom, TYPE_GPX) { it.writeText(contenu) }
}

fun partagerBrut(contexte: Context, id: String): Intent =
    intentionPartage(contexte, "arpente-brut-$id.csv", "text/csv") { depot(contexte).copierBrut(id, it) }

private fun intentionPartage(contexte: Context, nom: String, type: String, remplir: (File) -> Unit): Intent {
    effacerExports(contexte)
    val fichier = File(exports(contexte).apply { mkdirs() }, nom)
    remplir(fichier)
    val adresse = FileProvider.getUriForFile(contexte, "${contexte.packageName}.partage", fichier)
    val envoi = Intent(Intent.ACTION_SEND)
        .setType(type)
        .putExtra(Intent.EXTRA_STREAM, adresse)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    envoi.clipData = ClipData.newRawUri(nom, adresse)
    return Intent.createChooser(envoi, null)
}

private fun lireGpx(contexte: Context, id: String): Pair<String, String> {
    val lu = depot(contexte).ouvrir(id) ?: throw IOException("Sortie illisible")
    return nomGpx(lu.sport, lu.debutMs) to gpx("${lu.sport.nom}, ${dateLongue(lu.debutMs)}", lu.moteur.trace)
}
