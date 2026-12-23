package fr.plbls.arpente.moteur

import java.io.File
import java.io.IOException

data class Resume(
    val id: String,
    val sport: Sport,
    val debutMs: Long,
    val dureeMs: Long,
    val distanceM: Double,
    val deniveleMonteeM: Double,
    val deniveleDescenteM: Double,
    val nbDescentes: Int,
    val demo: Boolean = false,
)

data class SortieInterrompue(val id: String, val sport: Sport, val derniereMs: Long)

class Depot(private val dossier: File) {
    init {
        dossier.mkdirs()
    }

    fun demarrer(sport: Sport, debutMs: Long, demo: Boolean = false): Enregistreur {
        val id = debutMs.toString()
        val journal = JournalEcriture.creer(enCours(id), sport, debutMs, demo)
        return Enregistreur(id, this, Moteur(sport, debutMs), journal, demo)
    }

    fun interrompue(): SortieInterrompue? = fichiersEnCours().firstNotNullOfOrNull { fichier ->
        lireJournal(fichier)?.let { SortieInterrompue(fichier.nameWithoutExtension, it.sport, it.derniereMs) }
    }

    fun reprendre(id: String, maintenantMs: Long): Enregistreur? {
        val fichier = enCours(id)
        val lu = lireJournal(fichier) ?: return null
        val enregistreur = Enregistreur(id, this, lu.moteur, JournalEcriture.reprendre(fichier), lu.demo)
        if (maintenantMs - lu.derniereMs > REPRISE_DIRECTE_MS && !lu.moteur.bilan().enPause) {
            enregistreur.ajouter(Pause(lu.derniereMs, interruption = true))
            enregistreur.ajouter(Reprise(maintenantMs))
        }
        return enregistreur
    }

    fun cloturer(id: String): Boolean {
        val lu = lireJournal(enCours(id)) ?: return false
        enregistrerResume(resumer(id, lu.debutMs, lu.moteur.bilan(), lu.demo))
        return enCours(id).renameTo(termine(id))
    }

    fun activites(): List<Resume> = dossier.listFiles { f -> f.extension == "csv" }.orEmpty()
        .sortedByDescending { it.nameWithoutExtension.toLongOrNull() ?: 0 }
        .mapNotNull { fichier ->
            val id = fichier.nameWithoutExtension
            lireResume(id) ?: lireJournal(fichier)?.let { lu ->
                resumer(id, lu.debutMs, lu.moteur.bilan(), lu.demo).also(::enregistrerResume)
            }
        }

    fun ouvrir(id: String): JournalLu? = termine(id).takeIf { it.exists() }?.let(::lireJournal)

    fun copierBrut(id: String, cible: File) {
        termine(id).copyTo(cible, overwrite = true)
    }

    fun supprimer(id: String) {
        termine(id).delete()
        resume(id).delete()
    }

    internal fun cloturer(id: String, bilan: Bilan, demo: Boolean) {
        enregistrerResume(resumer(id, id.toLong(), bilan, demo))
        if (!enCours(id).renameTo(termine(id))) throw IOException("Impossible de clôturer la sortie $id")
    }

    private fun fichiersEnCours() = dossier.listFiles { f -> f.extension == "encours" }.orEmpty().sortedDescending()

    private fun resumer(id: String, debutMs: Long, b: Bilan, demo: Boolean) = Resume(
        id, b.sport, debutMs, b.dureeMs, b.distanceM, b.deniveleMonteeM, b.deniveleDescenteM, b.descentes.size, demo,
    )

    private fun enregistrerResume(r: Resume) {
        val ligne = listOf(
            r.sport, r.debutMs, r.dureeMs, r.distanceM, r.deniveleMonteeM, r.deniveleDescenteM, r.nbDescentes, r.demo, ".",
        ).joinToString(";")
        try {
            resume(r.id).writeText(ligne)
        } catch (_: IOException) {
            resume(r.id).delete()
        }
    }

    private fun lireResume(id: String): Resume? {
        val champs = resume(id).takeIf { it.exists() }?.readText()?.split(';') ?: return null
        if (champs.size != 9 || champs[8] != ".") return null
        return Resume(
            id,
            Sport.entries.find { it.name == champs[0] } ?: return null,
            champs[1].toLongOrNull() ?: return null,
            champs[2].toLongOrNull() ?: return null,
            champs[3].toDoubleOrNull() ?: return null,
            champs[4].toDoubleOrNull() ?: return null,
            champs[5].toDoubleOrNull() ?: return null,
            champs[6].toIntOrNull() ?: return null,
            champs[7].toBoolean(),
        )
    }

    private fun enCours(id: String) = File(dossier, "$id.encours")
    private fun termine(id: String) = File(dossier, "$id.csv")
    private fun resume(id: String) = File(dossier, "$id.resume")

    private companion object {
        const val REPRISE_DIRECTE_MS = 30 * 60_000L
    }
}
