package fr.plbls.arpente.moteur

data class PointAltitude(val tempsMs: Long, val altitudeM: Double)

data class Troncon(val debut: PointAltitude, val fin: PointAltitude) {
    val deniveleM get() = fin.altitudeM - debut.altitudeM
    val dureeMs get() = fin.tempsMs - debut.tempsMs
}

internal class Zigzag(var seuilM: Double, private val bandeM: Double) {
    private enum class Sens { INCONNU, MONTEE, DESCENTE }

    private inner class Extremum(tempsMs: Long, var altitudeM: Double, private val signe: Int) {
        private var reperePremierM = altitudeM
        private var premierMs = tempsMs
        private var dernierMs = tempsMs

        val arrivee get() = PointAltitude(premierMs, altitudeM)
        val depart get() = PointAltitude(dernierMs, altitudeM)

        fun observer(tempsMs: Long, altitude: Double) {
            if (signe * (altitude - altitudeM) > 0) altitudeM = altitude
            if (signe * (altitudeM - reperePremierM) > bandeM) {
                reperePremierM = altitudeM
                premierMs = tempsMs
            }
            if (signe * (altitudeM - altitude) <= bandeM) dernierMs = tempsMs
        }

        fun decaler(deltaM: Double) {
            altitudeM += deltaM
            reperePremierM += deltaM
        }
    }

    private var derniereM: Double? = null
    private var sens = Sens.INCONNU
    private var haut: Extremum? = null
    private var bas: Extremum? = null
    private var monteeTermineeM = 0.0
    private var descenteTermineeM = 0.0
    private val _termines = mutableListOf<Troncon>()

    val termines: List<Troncon> get() = _termines
    val monteeM get() = monteeTermineeM + maxOf(0.0, enCours?.deniveleM ?: 0.0)
    val descenteM get() = descenteTermineeM + maxOf(0.0, -(enCours?.deniveleM ?: 0.0))

    val enCours: Troncon?
        get() {
            val h = haut ?: return null
            val b = bas ?: return null
            return when (sens) {
                Sens.INCONNU -> null
                Sens.MONTEE -> Troncon(b.depart, h.arrivee)
                Sens.DESCENTE -> Troncon(h.depart, b.arrivee)
            }
        }

    fun observer(tempsMs: Long, altitudeM: Double) {
        derniereM = altitudeM
        val h = haut ?: Extremum(tempsMs, altitudeM, 1).also { haut = it }
        val b = bas ?: Extremum(tempsMs, altitudeM, -1).also { bas = it }
        if (sens != Sens.DESCENTE) h.observer(tempsMs, altitudeM)
        if (sens != Sens.MONTEE) b.observer(tempsMs, altitudeM)
        when (sens) {
            Sens.INCONNU -> when {
                altitudeM - b.altitudeM >= seuilM -> {
                    sens = Sens.MONTEE
                    haut = Extremum(tempsMs, altitudeM, 1)
                }
                h.altitudeM - altitudeM >= seuilM -> {
                    sens = Sens.DESCENTE
                    bas = Extremum(tempsMs, altitudeM, -1)
                }
            }
            Sens.MONTEE -> if (h.altitudeM - altitudeM >= seuilM) {
                terminer()
                sens = Sens.DESCENTE
                bas = Extremum(tempsMs, altitudeM, -1)
            }
            Sens.DESCENTE -> if (altitudeM - b.altitudeM >= seuilM) {
                terminer()
                sens = Sens.MONTEE
                haut = Extremum(tempsMs, altitudeM, 1)
            }
        }
    }

    fun recaler(altitudeM: Double) {
        val delta = altitudeM - (derniereM ?: return)
        haut?.decaler(delta)
        bas?.decaler(delta)
    }

    private fun terminer() {
        val troncon = enCours ?: return
        _termines += troncon
        if (troncon.deniveleM > 0) monteeTermineeM += troncon.deniveleM else descenteTermineeM -= troncon.deniveleM
    }
}
