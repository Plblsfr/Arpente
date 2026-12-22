package fr.plbls.arpente.moteur

internal class SuiviPas {
    private var dernier: CompteurPas? = null
    private val recents = ArrayDeque<Pair<Long, Long>>()

    var total: Long? = null
        private set

    fun surPas(p: CompteurPas) {
        val precedent = dernier
        if (precedent != null && p.tempsMs <= precedent.tempsMs) return
        dernier = p
        val ajout = when {
            precedent == null -> 0
            p.cumul >= precedent.cumul -> p.cumul - precedent.cumul
            else -> p.cumul
        }
        val nouveau = (total ?: 0) + ajout
        total = nouveau
        recents.addLast(p.tempsMs to nouveau)
        while (p.tempsMs - recents.first().first > FENETRE_MS) recents.removeFirst()
    }

    fun surReprise() {
        dernier = null
        recents.clear()
    }

    fun cadencePasMin(tempsMs: Long): Double? {
        val debut = recents.firstOrNull() ?: return null
        val fin = recents.last()
        if (tempsMs - fin.first > 5_000) return 0.0
        val duree = fin.first - debut.first
        return if (duree < 5_000) null else (fin.second - debut.second) * 60_000.0 / duree
    }

    private companion object {
        const val FENETRE_MS = 20_000L
    }
}
