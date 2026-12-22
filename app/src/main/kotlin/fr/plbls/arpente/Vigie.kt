package fr.plbls.arpente

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.app.NotificationCompat

private const val DELAI_MS = 5 * 60_000L
const val CANAL_ALERTE = "alerte"
const val ALERTE_ID = 2
const val SORTIE_INTERROMPUE = "Votre sortie s'est interrompue. Ouvrez Arpente pour la reprendre."

class Vigie : BroadcastReceiver() {
    @SuppressLint("UnsafeProtectedBroadcastReceiver")
    override fun onReceive(contexte: Context, intent: Intent) {
        if (ServiceEnregistrement.enCours.value != null || depot(contexte).interrompue() == null) return
        alerter(contexte, SORTIE_INTERROMPUE)
    }

    companion object {
        private var plantagesSurveilles = false

        fun surveillerPlantages(contexte: Context) {
            if (plantagesSurveilles) return
            plantagesSurveilles = true
            val suivant = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { fil, erreur ->
                try {
                    if (ServiceEnregistrement.enCours.value != null) alerter(contexte, SORTIE_INTERROMPUE)
                } finally {
                    suivant?.uncaughtException(fil, erreur)
                }
            }
        }

        private fun reveil(contexte: Context) =
            PendingIntent.getBroadcast(contexte, 0, Intent(contexte, Vigie::class.java), PendingIntent.FLAG_IMMUTABLE)

        fun armer(contexte: Context) = contexte.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + DELAI_MS, reveil(contexte))

        fun desarmer(contexte: Context) = contexte.getSystemService(AlarmManager::class.java).cancel(reveil(contexte))
    }
}

fun alerter(contexte: Context, texte: String) {
    val notifications = contexte.getSystemService(NotificationManager::class.java)
    notifications.createNotificationChannel(
        NotificationChannel(CANAL_ALERTE, contexte.getString(R.string.canal_alerte), NotificationManager.IMPORTANCE_HIGH),
    )
    notifications.notify(
        ALERTE_ID,
        NotificationCompat.Builder(contexte, CANAL_ALERTE)
            .setSmallIcon(R.drawable.ic_trace)
            .setContentTitle("Attention à votre sortie")
            .setContentText(texte)
            .setStyle(NotificationCompat.BigTextStyle().bigText(texte))
            .setContentIntent(ouvrirApp(contexte))
            .setAutoCancel(true)
            .build(),
    )
}

fun ouvrirApp(contexte: Context): PendingIntent =
    PendingIntent.getActivity(contexte, 0, Intent(contexte, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
