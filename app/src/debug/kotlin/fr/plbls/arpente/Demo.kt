package fr.plbls.arpente

import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import fr.plbls.arpente.moteur.Mesure
import fr.plbls.arpente.moteur.Sport
import fr.plbls.arpente.simulateur.ParcoursTypes
import fr.plbls.arpente.simulateur.Reglages
import fr.plbls.arpente.simulateur.capter

const val DEMO_DISPONIBLE = true
private const val ACCELERATION = 60

fun capteursDemo(sport: Sport, debutMs: Long): Capteurs? = CapteursDemo(sport, debutMs)

private class CapteursDemo(sport: Sport, private val debutMs: Long) : Capteurs {
    private val mesures = capter(ParcoursTypes.type(sport), Reglages(coupures = listOf(900..1_100)), debutMs)
    private val depuis = SystemClock.elapsedRealtime()
    private val fil = HandlerThread("demo")
    private var suivante = 0

    override fun maintenantMs() =
        minOf(mesures.last().tempsMs, debutMs + (SystemClock.elapsedRealtime() - depuis) * ACCELERATION)

    override fun demarrer(recevoir: (Mesure) -> Unit) {
        fil.start()
        val handler = Handler(fil.looper)
        handler.post(object : Runnable {
            override fun run() {
                val limite = maintenantMs()
                while (suivante < mesures.size && mesures[suivante].tempsMs <= limite) recevoir(mesures[suivante++])
                if (suivante < mesures.size) handler.postDelayed(this, 50)
            }
        })
    }

    override fun arreter() {
        fil.quitSafely()
    }
}
