package fr.plbls.arpente.moteur

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

internal class FiltrePosition(private val accelerationMs2: Double) {
    private var origine = Coordonnees(0.0, 0.0)
    private var tempsMs = 0L
    private var est = 0.0
    private var nord = 0.0
    private var vEst = 0.0
    private var vNord = 0.0
    private var varPos = 0.0
    private var cov = 0.0
    private var varVit = 0.0

    val vitesseMs get() = hypot(vEst, vNord)
    val position get() = origine.decaler(est, nord)

    fun demarrer(p: PositionGps) {
        origine = Coordonnees(p.latitude, p.longitude)
        tempsMs = p.tempsMs
        est = 0.0
        nord = 0.0
        vEst = 0.0
        vNord = 0.0
        varPos = variance(p)
        cov = 0.0
        varVit = VARIANCE_VITESSE_INITIALE
        corrigerVitesse(p)
    }

    fun integrer(p: PositionGps): Boolean {
        predire((p.tempsMs - tempsMs) / 1000.0)
        tempsMs = p.tempsMs
        val mesure = Coordonnees(p.latitude, p.longitude)
        val ecartEst = origine.ecartEstM(mesure) - est
        val ecartNord = origine.ecartNordM(mesure) - nord
        val variance = varPos + variance(p)
        if ((ecartEst * ecartEst + ecartNord * ecartNord) / variance > ECART_MAX_CARRE) return false
        val gainPos = varPos / variance
        val gainVit = cov / variance
        est += gainPos * ecartEst
        nord += gainPos * ecartNord
        vEst += gainVit * ecartEst
        vNord += gainVit * ecartNord
        varVit -= gainVit * cov
        cov *= 1 - gainPos
        varPos *= 1 - gainPos
        corrigerVitesse(p)
        return true
    }

    private fun predire(dt: Double) {
        val q = accelerationMs2 * accelerationMs2
        est += vEst * dt
        nord += vNord * dt
        varPos += 2 * dt * cov + dt * dt * varVit + q * dt * dt * dt / 3
        cov += dt * varVit + q * dt * dt / 2
        varVit += q * dt
    }

    private fun corrigerVitesse(p: PositionGps) {
        val vitesse = p.vitesseMs ?: return
        val cap = Math.toRadians(p.capDeg ?: return)
        val ecartEst = vitesse * sin(cap) - vEst
        val ecartNord = vitesse * cos(cap) - vNord
        val variance = varVit + VARIANCE_DOPPLER
        val gainPos = cov / variance
        val gainVit = varVit / variance
        est += gainPos * ecartEst
        nord += gainPos * ecartNord
        vEst += gainVit * ecartEst
        vNord += gainVit * ecartNord
        varPos -= gainPos * cov
        cov *= 1 - gainVit
        varVit *= 1 - gainVit
    }

    private fun variance(p: PositionGps) = (p.precisionM / 1.5).let { it * it }

    private companion object {
        const val VARIANCE_VITESSE_INITIALE = 100.0
        const val VARIANCE_DOPPLER = 0.25
        const val ECART_MAX_CARRE = 25.0
    }
}
