package fr.plbls.arpente.moteur

import java.io.Closeable
import java.io.File
import java.io.FileOutputStream

class JournalEcriture private constructor(fichier: File) : Closeable {
    private val flux = FileOutputStream(fichier, true)
    private val tampon = StringBuilder()
    private var derniereSynchroMs = Long.MIN_VALUE

    fun ajouter(mesure: Mesure) {
        tampon.append(encoder(mesure)).append('\n')
        val urgente = mesure is Pause || mesure is Reprise
        if (urgente || derniereSynchroMs == Long.MIN_VALUE || mesure.tempsMs - derniereSynchroMs >= SYNCHRO_MS) {
            synchroniser()
            derniereSynchroMs = mesure.tempsMs
        }
    }

    fun synchroniser() {
        if (tampon.isEmpty()) return
        flux.write(tampon.toString().toByteArray())
        tampon.clear()
        flux.fd.sync()
    }

    override fun close() = flux.use { synchroniser() }

    companion object {
        private const val SYNCHRO_MS = 5_000L

        fun creer(fichier: File, sport: Sport, debutMs: Long, demo: Boolean = false): JournalEcriture {
            check(fichier.createNewFile()) { "Le journal ${fichier.name} existe déjà" }
            fichier.writeText("A;1;$sport;$debutMs${if (demo) DEMO else ""}\n")
            return JournalEcriture(fichier)
        }

        fun reprendre(fichier: File): JournalEcriture {
            val finPropre = java.io.RandomAccessFile(fichier, "r").use {
                it.length() == 0L || run { it.seek(it.length() - 1); it.read() == '\n'.code }
            }
            if (!finPropre) fichier.appendText("\n")
            return JournalEcriture(fichier)
        }
    }
}

private const val DEMO = ";DEMO"

class JournalLu(val sport: Sport, val debutMs: Long, val demo: Boolean, val moteur: Moteur, val lignesIgnorees: Int, val derniereMs: Long)

fun lireJournal(fichier: File): JournalLu? = fichier.bufferedReader().use { lecteur ->
    val ligne = lecteur.readLine() ?: return null
    val entete = ligne.removeSuffix(DEMO).split(';')
    if (entete.size != 4 || entete[0] != "A" || entete[1] != "1") return null
    val sport = Sport.entries.find { it.name == entete[2] } ?: return null
    val debutMs = entete[3].toLongOrNull() ?: return null
    val moteur = Moteur(sport, debutMs)
    var ignorees = 0
    var derniereMs = debutMs
    lecteur.forEachLine {
        val mesure = decoder(it)
        if (mesure == null) {
            ignorees++
        } else {
            moteur.ajouter(mesure)
            derniereMs = maxOf(derniereMs, mesure.tempsMs)
        }
    }
    JournalLu(sport, debutMs, ligne.endsWith(DEMO), moteur, ignorees, derniereMs)
}

internal fun encoder(m: Mesure): String = when (m) {
    is PositionGps -> listOf(
        "G", m.tempsMs, m.latitude, m.longitude, m.precisionM,
        m.altitudeM, m.precisionAltitudeM, m.vitesseMs, m.capDeg,
    ).joinToString(";") { it?.toString().orEmpty() } + ";."
    is Pression -> "B;${m.tempsMs};${m.hPa};."
    is CompteurPas -> "S;${m.tempsMs};${m.cumul};."
    is Pause -> if (m.interruption) "P;${m.tempsMs};I;." else "P;${m.tempsMs};."
    is Reprise -> "R;${m.tempsMs};."
}

internal fun decoder(ligne: String): Mesure? {
    val champs = ligne.split(';')
    if (champs.last() != ".") return null
    val tempsMs = champs.getOrNull(1)?.toLongOrNull() ?: return null
    fun reel(i: Int) = champs[i].toDoubleOrNull()?.takeIf { it.isFinite() }
    return when {
        champs[0] == "G" && champs.size == 10 -> PositionGps(
            tempsMs,
            reel(2) ?: return null,
            reel(3) ?: return null,
            reel(4) ?: return null,
            reel(5),
            reel(6),
            reel(7),
            reel(8),
        )
        champs[0] == "B" && champs.size == 4 -> Pression(tempsMs, reel(2) ?: return null)
        champs[0] == "S" && champs.size == 4 -> CompteurPas(tempsMs, champs[2].toLongOrNull() ?: return null)
        champs[0] == "P" && champs.size == 3 -> Pause(tempsMs)
        champs[0] == "P" && champs.size == 4 && champs[2] == "I" -> Pause(tempsMs, interruption = true)
        champs[0] == "R" && champs.size == 3 -> Reprise(tempsMs)
        else -> null
    }
}
