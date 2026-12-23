package fr.plbls.arpente.moteur

import java.io.IOException

class Enregistreur internal constructor(
    val id: String,
    private val depot: Depot,
    private val moteur: Moteur,
    private val journal: JournalEcriture,
    val demo: Boolean,
) {
    var ecritureEnEchec = false
        private set

    @Synchronized
    fun ajouter(mesure: Mesure) {
        moteur.ajouter(mesure)
        ecritureEnEchec = try {
            journal.ajouter(mesure)
            false
        } catch (_: IOException) {
            true
        }
    }

    @Synchronized
    fun bilan(tempsMs: Long) = moteur.bilan(tempsMs)

    @Synchronized
    fun trace() = moteur.trace.toList()

    @Synchronized
    fun terminer(tempsMs: Long) {
        ajouter(Pause(tempsMs))
        try {
            journal.close()
        } catch (_: IOException) {
            ecritureEnEchec = true
        }
        depot.cloturer(id, moteur.bilan(), demo)
    }
}
