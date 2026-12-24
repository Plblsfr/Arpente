package fr.plbls.arpente

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import fr.plbls.arpente.moteur.Bilan
import fr.plbls.arpente.moteur.Depot
import fr.plbls.arpente.moteur.Enregistreur
import fr.plbls.arpente.moteur.EtatGps
import fr.plbls.arpente.moteur.Pause
import fr.plbls.arpente.moteur.PointTrace
import fr.plbls.arpente.moteur.Reprise
import fr.plbls.arpente.moteur.Sport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException

class EnCours(
    val id: String,
    val bilan: Bilan,
    val avertissement: String? = null,
    val demo: Boolean = false,
    val trace: () -> List<PointTrace> = { emptyList() },
)

class ServiceEnregistrement : Service() {
    private val minuteur = Handler(Looper.getMainLooper())
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private var enregistreur: Enregistreur? = null
    private var capteurs: Capteurs? = null
    private var verrou: PowerManager.WakeLock? = null
    private var avertissement: String? = null
    private var tics = 0
    private var ticAlerte = 0
    private val tic = object : Runnable {
        override fun run() {
            publier()
            if (tics++ % 60 == 0) Vigie.armer(this@ServiceEnregistrement)
            minuteur.postDelayed(this, 1_000)
        }
    }

    override fun onCreate() = Vigie.surveillerPlantages(applicationContext)

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DEMARRER -> demarrer(Sport.valueOf(intent.getStringExtra(EXTRA_SPORT)!!), intent.getBooleanExtra(EXTRA_DEMO, false))
            null, ACTION_REPRENDRE -> reprendre()
            ACTION_PAUSE -> capteurs?.let { enregistreur?.ajouter(Pause(it.maintenantMs())) }
            ACTION_CONTINUER -> capteurs?.let { enregistreur?.ajouter(Reprise(it.maintenantMs())) }
            ACTION_TERMINER -> terminer()
        }
        if (enregistreur == null) stopSelf() else publier()
        return START_STICKY
    }

    private fun demarrer(sport: Sport, demo: Boolean) {
        if (!passerAuPremierPlan() || enregistreur != null) return
        val horloge = Horloge(0)
        val debutMs = horloge.maintenantMs()
        val simulateur = if (demo) capteursDemo(sport, debutMs) else null
        try {
            lancer(
                depot(this).demarrer(sport, debutMs, demo = simulateur != null),
                simulateur ?: CapteursAndroid(this, sport, horloge),
            )
        } catch (e: IOException) {
            Log.e(TAG, "Création du journal impossible", e)
            alerter(this, "Impossible d'écrire sur le téléphone. Libérez de l'espace puis relancez la sortie.")
        }
    }

    private fun reprendre() {
        if (enregistreur != null) {
            passerAuPremierPlan()
            return
        }
        val interrompue = depot(this).interrompue() ?: return
        if (!passerAuPremierPlan()) {
            alerter(this, SORTIE_INTERROMPUE)
            return
        }
        val horloge = Horloge(interrompue.derniereMs)
        val repris = depot(this).reprendre(interrompue.id, horloge.maintenantMs()) ?: return
        lancer(repris, CapteursAndroid(this, interrompue.sport, horloge))
    }

    private fun passerAuPremierPlan(): Boolean = try {
        check(positionAutorisee(this))
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(null), type)
        true
    } catch (e: SecurityException) {
        Log.w(TAG, "Premier plan refusé", e)
        false
    } catch (e: IllegalStateException) {
        Log.w(TAG, "Premier plan refusé", e)
        false
    }

    @SuppressLint("WakelockTimeout")
    private fun lancer(nouvel: Enregistreur, source: Capteurs) {
        enregistreur = nouvel
        capteurs = source
        verrou = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "arpente:enregistrement")
            .apply { acquire() }
        source.demarrer(nouvel::ajouter)
        notifications.cancel(ALERTE_ID)
        tics = 0
        minuteur.post(tic)
    }

    private fun terminer() {
        val actif = enregistreur ?: return
        val finMs = capteurs!!.maintenantMs()
        Vigie.desarmer(this)
        notifications.cancel(ALERTE_ID)
        relacher()
        try {
            actif.terminer(finMs)
        } catch (e: IOException) {
            Log.e(TAG, "Clôture impossible", e)
        }
        _enCours.value = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun relacher() {
        minuteur.removeCallbacks(tic)
        capteurs?.arreter()
        verrou?.release()
        enregistreur = null
        capteurs = null
        verrou = null
        avertissement = null
    }

    override fun onDestroy() {
        relacher()
        _enCours.value = null
    }

    private fun publier() {
        val actif = enregistreur ?: return
        val bilan = actif.bilan(capteurs!!.maintenantMs())
        val probleme = if (actif.ecritureEnEchec) TELEPHONE_PLEIN else capteurs!!.avertissement() ?: silence(bilan)
        if (probleme == null) {
            if (avertissement != null) notifications.cancel(ALERTE_ID)
        } else if (probleme != avertissement || tics - ticAlerte >= RAPPEL_S) {
            alerter(this, probleme)
            ticAlerte = tics
        }
        avertissement = probleme
        _enCours.value = EnCours(actif.id, bilan, probleme, actif.demo, actif::trace)
        notifications.notify(NOTIFICATION_ID, notification(bilan))
    }

    private fun notification(bilan: Bilan?): Notification {
        notifications.createNotificationChannel(
            NotificationChannel(CANAL, getString(R.string.canal_enregistrement), NotificationManager.IMPORTANCE_LOW),
        )
        val constructeur = NotificationCompat.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(getColor(R.color.balise))
            .setContentIntent(ouvrirApp(this))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (bilan == null) return constructeur.setContentTitle("Démarrage de la sortie").build()
        val etat = when {
            bilan.enPause -> "En pause"
            bilan.etatGps == EtatGps.PERDU -> "GPS perdu, la sortie continue"
            bilan.etatGps == EtatGps.RECHERCHE -> "Recherche du GPS"
            else -> bilan.sport.nom
        }
        val action = if (bilan.enPause) "Reprendre" to ACTION_CONTINUER else "Pause" to ACTION_PAUSE
        return constructeur
            .setContentTitle("${distance(bilan.distanceM)} · ${duree(bilan.dureeMs)}")
            .setContentText(etat)
            .addAction(0, action.first, commande(action.second))
            .build()
    }

    private fun commande(action: String) =
        PendingIntent.getService(this, action.hashCode(), intention(this, action), PendingIntent.FLAG_IMMUTABLE)

    companion object {
        private const val TAG = "Arpente"
        private const val CANAL = "enregistrement"
        private const val NOTIFICATION_ID = 1
        private const val EXTRA_SPORT = "sport"
        private const val EXTRA_DEMO = "demo"
        private const val ACTION_DEMARRER = "demarrer"
        private const val ACTION_REPRENDRE = "reprendre"
        private const val ACTION_PAUSE = "pause"
        private const val ACTION_CONTINUER = "continuer"
        private const val ACTION_TERMINER = "terminer"

        private val _enCours = MutableStateFlow<EnCours?>(null)
        val enCours: StateFlow<EnCours?> = _enCours.asStateFlow()

        private fun intention(contexte: Context, action: String) =
            Intent(contexte, ServiceEnregistrement::class.java).setAction(action)

        fun demarrer(contexte: Context, sport: Sport, demo: Boolean = false) = ContextCompat.startForegroundService(
            contexte,
            intention(contexte, ACTION_DEMARRER).putExtra(EXTRA_SPORT, sport.name).putExtra(EXTRA_DEMO, demo),
        )

        fun reprendre(contexte: Context) =
            ContextCompat.startForegroundService(contexte, intention(contexte, ACTION_REPRENDRE))

        fun mettreEnPause(contexte: Context) = contexte.startService(intention(contexte, ACTION_PAUSE))
        fun continuer(contexte: Context) = contexte.startService(intention(contexte, ACTION_CONTINUER))
        fun terminer(contexte: Context) = contexte.startService(intention(contexte, ACTION_TERMINER))
    }
}

private const val RAPPEL_S = 30 * 60
private const val SANS_POSITION_MS = 5 * 60_000L
private const val PAUSE_LONGUE_MS = 30 * 60_000L

fun silence(b: Bilan) = when {
    b.bougeEnPause -> "Vous avancez, mais la sortie est en pause. Touchez « Reprendre » pour qu'elle compte."
    b.pauseEnCoursMs >= PAUSE_LONGUE_MS -> "La sortie est en pause depuis plus de 30 minutes. Rien n'est mesuré."
    b.coupureEnCoursMs >= SANS_POSITION_MS -> "Aucune position GPS depuis plus de 5 minutes. Vérifiez que le téléphone capte le ciel."
    b.enVehicule -> "Vous semblez être en véhicule. Si la sortie est finie, touchez « Terminer »."
    else -> null
}

const val TELEPHONE_PLEIN = "Le téléphone est plein : la sortie n'est plus sauvegardée. Libérez de l'espace."

fun depot(contexte: Context) = Depot(File(contexte.filesDir, "activites"))
