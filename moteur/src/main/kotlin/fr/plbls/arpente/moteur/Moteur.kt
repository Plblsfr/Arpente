package fr.plbls.arpente.moteur

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class Moteur(private val sport: Sport, private val debutMs: Long) {
    private val altitude = SuiviAltitude(sport)
    private val pas = SuiviPas()
    private val filtre = FiltrePosition(sport.accelerationMs2)

    private var horlogeMs = debutMs
    private var pauseDepuisMs: Long? = null
    private var dureePausesMs = 0L
    private var suiviPause = SuiviPause()
    private var interrompu = false
    private val interruptions = mutableListOf<Interruption>()
    private var rechercheDepuisMs = debutMs

    private var brute: PositionGps? = null
    private var attenteDepuisMs: Long? = null
    private var acceptee: PositionGps? = null
    private var ancre: Coordonnees? = null
    private var immobileDepuisMs: Long? = null
    private var rejets = 0
    private var liaisonRompue = false

    private var distanceM = 0.0
    private var distanceEstimeeM = 0.0
    private var dureeMouvementMs = 0L
    private var vitesseMs = 0.0
    private var vitesseMaxMs = 0.0
    private val dernieresVitesses = ArrayDeque<Double>()

    private var pertesGps = 0
    private var dureeSansGpsMs = 0L
    private var repereCoupure = Repere(0, 0.0)

    private val _trace = mutableListOf<PointTrace>()
    private val _kilometres = mutableListOf<Kilometre>()
    private var finDernierKmMs = 0L
    private var vehiculeVuMs: Long? = null
    private val segmentsTermines = mutableListOf<Segment>()
    private var tronconsClasses = 0

    val trace: List<PointTrace> get() = _trace

    private data class Repere(val pas: Long, val deniveleM: Double)

    fun ajouter(mesure: Mesure) {
        when (mesure) {
            is Pause -> if (pauseDepuisMs == null) mettreEnPause(mesure) else horlogeMs = max(horlogeMs, mesure.tempsMs)
            is Reprise -> pauseDepuisMs?.let { reprendre(it, mesure.tempsMs) }
            else -> {
                if (mesure.tempsMs < debutMs) return
                if (pauseDepuisMs != null) return suiviPause.surMesure(mesure)
                horlogeMs = max(horlogeMs, mesure.tempsMs)
                when (mesure) {
                    is PositionGps -> surPosition(mesure)
                    is Pression -> altitude.surPression(mesure)
                    is CompteurPas -> pas.surPas(mesure)
                    is Pause, is Reprise -> Unit
                }
            }
        }
    }

    fun bilan(tempsMs: Long = horlogeMs): Bilan {
        val maintenant = max(tempsMs, horlogeMs)
        val etat = etatGps(maintenant)
        val coupureEnCoursMs = if (pauseDepuisMs == null) dureeCoupureMs(maintenant) else 0
        val pauseEnCoursMs = pauseDepuisMs?.let { maintenant - it } ?: 0
        val segments = if (sport == Sport.SKI) segments() else emptyList()
        return Bilan(
            sport = sport,
            enPause = pauseDepuisMs != null,
            bougeEnPause = pauseDepuisMs != null && suiviPause.bouge,
            pauseEnCoursMs = pauseEnCoursMs,
            dureePausesMs = dureePausesMs + pauseEnCoursMs - interruptions.sumOf { it.finMs - it.debutMs },
            interruptions = interruptions.toList(),
            enVehicule = vehiculeVuMs?.let { maintenant - it < OUBLI_VEHICULE_MS } ?: false,
            etatGps = etat,
            dureeMs = dureeActiveMs(maintenant),
            dureeMouvementMs = dureeMouvementMs,
            distanceM = distanceM,
            distanceEstimeeM = distanceEstimeeM,
            vitesseMs = when {
                pauseDepuisMs != null -> 0.0
                etat == EtatGps.PERDU || etat == EtatGps.RECHERCHE -> null
                else -> vitesseMs
            },
            vitesseMaxMs = segments.filter { it.type == TypeSegment.DESCENTE }.maxOfOrNull { it.vitesseMaxMs } ?: vitesseMaxMs,
            altitudeM = altitude.altitudeM,
            altitudeMinM = altitude.altitudeMinM,
            altitudeMaxM = altitude.altitudeMaxM,
            altitudeParBarometre = altitude.parBarometre,
            deniveleMonteeM = altitude.monteeM,
            deniveleDescenteM = altitude.descenteM,
            vitesseVerticaleMs = if (pauseDepuisMs == null) altitude.vitesseVerticaleMs else 0.0,
            pas = pas.total.takeIf { sport.pedestre },
            cadencePasMin = if (sport.pedestre) pas.cadencePasMin(maintenant) else null,
            coupureEnCoursMs = coupureEnCoursMs,
            pertesGps = pertesGps + if (coupureEnCoursMs > 0) 1 else 0,
            dureeSansGpsMs = dureeSansGpsMs + coupureEnCoursMs,
            kilometres = _kilometres.toList(),
            segments = segments,
        )
    }

    private fun etatGps(maintenant: Long): EtatGps {
        val derniere = acceptee?.takeIf { !liaisonRompue } ?: return EtatGps.RECHERCHE
        return when {
            maintenant - derniere.tempsMs > SEUIL_PERTE_MS -> EtatGps.PERDU
            (brute?.precisionM ?: 0.0) > PRECISION_BONNE_M -> EtatGps.FAIBLE
            else -> EtatGps.BON
        }
    }

    private fun mettreEnPause(pause: Pause) {
        horlogeMs = max(horlogeMs, pause.tempsMs)
        interrompu = pause.interruption
        solderCoupure(horlogeMs)
        pauseDepuisMs = horlogeMs
        suiviPause = SuiviPause()
    }

    private fun reprendre(depuisMs: Long, tempsMs: Long) {
        horlogeMs = max(horlogeMs, tempsMs)
        dureePausesMs += horlogeMs - depuisMs
        if (interrompu) interruptions += Interruption(depuisMs, horlogeMs)
        vehiculeVuMs = null
        pauseDepuisMs = null
        liaisonRompue = true
        rechercheDepuisMs = horlogeMs
        attenteDepuisMs = null
        immobileDepuisMs = null
        dernieresVitesses.clear()
        altitude.surReprise()
        pas.surReprise()
        memoriserRepere()
    }

    private fun dureeCoupureMs(tempsMs: Long): Long {
        val derniere = acceptee?.takeIf { !liaisonRompue }
        val duree = tempsMs - (derniere?.tempsMs ?: rechercheDepuisMs)
        return if (duree > if (derniere == null) RECHERCHE_NORMALE_MS else SEUIL_PERTE_MS) duree else 0
    }

    private fun solderCoupure(tempsMs: Long) {
        val duree = dureeCoupureMs(tempsMs)
        if (duree == 0L) return
        pertesGps++
        dureeSansGpsMs += duree
        crediterDistanceEstimee(distanceSansPosition(duree / 1000.0), duree, tempsMs)
    }

    private fun dureeActiveMs(tempsMs: Long) = (pauseDepuisMs ?: tempsMs) - debutMs - dureePausesMs

    private fun surPosition(recue: PositionGps) {
        val p = recue.copy(
            altitudeM = recue.altitudeM?.takeIf { it.isFinite() },
            precisionAltitudeM = recue.precisionAltitudeM?.takeIf { it.isFinite() },
            vitesseMs = recue.vitesseMs?.takeIf { it in 0.0..VITESSE_CREDIBLE_MS },
            capDeg = recue.capDeg?.takeIf { it in 0.0..360.0 },
        )
        if (p.tempsMs <= (brute?.tempsMs ?: Long.MIN_VALUE)) return
        if (p.latitude !in -90.0..90.0 || p.longitude !in -180.0..180.0) return
        if (!p.precisionM.isFinite() || p.precisionM <= 0) return
        brute = p
        if (p.precisionM > PRECISION_MAX_M) return

        val precedente = acceptee?.takeIf { !liaisonRompue }
        if (precedente == null || p.tempsMs - precedente.tempsMs > SEUIL_PERTE_MS) {
            if (!precisionSuffisante(p)) return
            altitude.surPosition(p, immobile = false)
            if (precedente != null) franchirCoupure(precedente, p) else solderCoupure(p.tempsMs)
            repartirDe(p, coupure = true)
            return
        }
        val immobile = immobileDepuisMs?.let { p.tempsMs - it >= ARRET_FRANC_MS } ?: false
        altitude.surPosition(p, immobile)
        if (!filtre.integrer(p)) {
            if (++rejets < REJETS_MAX) return
            val dt = p.tempsMs - precedente.tempsMs
            val vitesse = vitesseMs
            if (vitesse >= sport.seuilMouvementMs) {
                dureeMouvementMs += dt
                avancer(vitesse * dt / 1000, p.tempsMs, dt)
            }
            repartirDe(p, coupure = true)
            return
        }
        suivre(precedente, p)
    }

    private fun precisionSuffisante(p: PositionGps): Boolean {
        val depuis = attenteDepuisMs ?: p.tempsMs.also { attenteDepuisMs = it }
        val suffisante = p.precisionM <= PRECISION_BONNE_M || p.tempsMs - depuis >= ATTENTE_PRECISION_MS
        if (suffisante) attenteDepuisMs = null
        return suffisante
    }

    private fun suivre(precedente: PositionGps, p: PositionGps) {
        val dt = p.tempsMs - precedente.tempsMs
        rejets = 0
        acceptee = p
        vitesseMs = p.vitesseMs ?: filtre.vitesseMs
        val seuil = if (p.vitesseMs != null) sport.seuilMouvementMs else max(sport.seuilMouvementMs * 1.5, if (sport.pedestre) 0.0 else 1.2)
        val cadence = if (sport.pedestre) pas.cadencePasMin(p.tempsMs) else null
        val enMouvement = when {
            cadence == null -> vitesseMs >= seuil || altitude.grimpe
            cadence >= CADENCE_MARCHE_PAS_MIN -> true
            else -> vitesseMs >= 2 * seuil
        }
        val position = filtre.position
        var depart = ancre ?: position

        if (enMouvement) {
            dureeMouvementMs += dt
            val arret = immobileDepuisMs
            if (arret != null && p.tempsMs - arret >= ARRET_FRANC_MS && depart.distanceM(position) < max(8.0, 2 * p.precisionM)) {
                depart = position
                ancre = position
            }
            immobileDepuisMs = null
        } else if (immobileDepuisMs == null) {
            immobileDepuisMs = p.tempsMs
        }

        val ecart = depart.distanceM(position)
        if (ecart >= if (enMouvement) max(3.0, p.precisionM / 2) else pasImmobile(p)) {
            avancer(ecart, p.tempsMs)
            ancre = position
        }
        noterVitesse(p)
        tracer(p.tempsMs, position, coupure = false)
        memoriserRepere()
    }

    private fun pasImmobile(p: PositionGps) = max(25.0, (if (p.vitesseMs == null) 4 else 5) * p.precisionM)

    private fun noterVitesse(p: PositionGps) {
        if (p.precisionM > PRECISION_BONNE_M || vitesseMs > sport.vitesseMaxMs) {
            dernieresVitesses.clear()
            return
        }
        dernieresVitesses.addLast(vitesseMs)
        if (dernieresVitesses.size > 3) dernieresVitesses.removeFirst()
        if (dernieresVitesses.size == 3) vitesseMaxMs = max(vitesseMaxMs, dernieresVitesses.min())
    }

    private fun franchirCoupure(precedente: PositionGps, p: PositionGps) {
        val duree = p.tempsMs - precedente.tempsMs
        pertesGps++
        dureeSansGpsMs += duree
        val ligne = (ancre ?: return).distanceM(Coordonnees(p.latitude, p.longitude))
        val dureeS = duree / 1000.0
        val minimum = if (duree < COUPURE_LONGUE_MS) max(8.0, 2 * p.precisionM) else max(40.0, 3 * p.precisionM)
        val directe = if (ligne < minimum || ligne / dureeS > sport.vitesseMaxMs) 0.0 else ligne
        crediterDistanceEstimee(max(directe, distanceSansPosition(dureeS)), duree, p.tempsMs)
    }

    private fun crediterDistanceEstimee(estimee: Double, dureeMs: Long, tempsMs: Long) {
        if (estimee * 1000 / dureeMs >= sport.seuilMouvementMs) dureeMouvementMs += dureeMs
        distanceEstimeeM += estimee
        avancer(estimee, tempsMs, dureeMs)
    }

    private fun distanceSansPosition(dureeS: Double): Double {
        val mesuree = distanceM - distanceEstimeeM
        if (sport.pedestre) {
            val pasCoupure = (pas.total ?: 0) - repereCoupure.pas
            if (pasCoupure / dureeS < CADENCE_MIN_PAS_S) return 0.0
            val foulee = if (mesuree > 200 && repereCoupure.pas > 200) mesuree / repereCoupure.pas else FOULEE_DEFAUT_M
            return pasCoupure * foulee.coerceIn(0.4, 1.2)
        }
        if (sport != Sport.SKI || !altitude.parBarometre) return 0.0
        val denivele = altitude.cumulBrutM - repereCoupure.deniveleM
        if (denivele < DENIVELE_COUPURE_MIN_M) return 0.0
        val pente = if (repereCoupure.deniveleM > 200 && mesuree > 1000) repereCoupure.deniveleM / mesuree else PENTE_SKI_DEFAUT
        return min(denivele / pente.coerceIn(0.1, 0.5), sport.vitesseMaxMs * dureeS)
    }

    private fun repartirDe(p: PositionGps, coupure: Boolean) {
        filtre.demarrer(p)
        acceptee = p
        liaisonRompue = false
        rejets = 0
        immobileDepuisMs = null
        dernieresVitesses.clear()
        vitesseMs = p.vitesseMs ?: 0.0
        val position = Coordonnees(p.latitude, p.longitude)
        ancre = position
        tracer(p.tempsMs, position, coupure)
        memoriserRepere()
    }

    private fun memoriserRepere() {
        repereCoupure = Repere(pas.total ?: 0, altitude.cumulBrutM)
    }

    private fun tracer(tempsMs: Long, position: Coordonnees, coupure: Boolean) {
        _trace += PointTrace(tempsMs, position, altitude.altitudeM, vitesseMs, distanceM, coupure)
        if (rouleEnVehicule()) vehiculeVuMs = tempsMs
    }

    private fun rouleEnVehicule(): Boolean {
        if (sport == Sport.VELO) return false
        val fin = _trace.last()
        val debut = _trace[indiceApres(fin.tempsMs - FENETRE_VEHICULE_MS)]
        val dureeMs = fin.tempsMs - debut.tempsMs
        if (dureeMs < FENETRE_VEHICULE_MS * 0.9) return false
        val distance = fin.distanceM - debut.distanceM
        if (sport.pedestre) return distance * 1000 / dureeMs >= VITESSE_VEHICULE_A_PIED_MS
        val denivele = (fin.altitudeM ?: return false) - (debut.altitudeM ?: return false)
        return distance * 1000 / dureeMs >= VITESSE_VEHICULE_MS && abs(denivele) < 0.04 * distance
    }

    private fun avancer(metres: Double, tempsMs: Long, dureeMs: Long = 0) {
        if (metres <= 0) return
        val avant = distanceM
        distanceM += metres
        val finMs = dureeActiveMs(tempsMs)
        val debutPasMs = max(finDernierKmMs, finMs - dureeMs)
        while (distanceM >= (_kilometres.size + 1) * 1000.0) {
            val borne = (_kilometres.size + 1) * 1000.0
            val passageMs = debutPasMs + ((finMs - debutPasMs) * (borne - avant) / metres).toLong()
            _kilometres += Kilometre(_kilometres.size + 1, passageMs - finDernierKmMs)
            finDernierKmMs = passageMs
        }
    }

    private fun segments(): List<Segment> {
        val troncons = altitude.tronconsTermines
        val dernierTraceMs = _trace.lastOrNull()?.tempsMs ?: Long.MIN_VALUE
        while (tronconsClasses < troncons.size && troncons[tronconsClasses].fin.tempsMs < dernierTraceMs) {
            segmentsTermines += segmentsDe(troncons[tronconsClasses++])
        }
        val restants = troncons.drop(tronconsClasses) + listOfNotNull(altitude.tronconEnCours)
        return (segmentsTermines + restants.flatMap(::segmentsDe)).map { it.copy(deniveleM = it.deniveleM * altitude.echelle) }
    }

    private fun segmentsDe(t: Troncon): List<Segment> {
        val entier = segment(t)
        if (t.deniveleM >= 0) return listOf(entier)
        val parties = decouperAuxArrets(t).map(::segment)
        return if (parties.any { it.type == TypeSegment.DESCENTE_TRANSPORTEE }) parties else listOf(entier)
    }

    private fun decouperAuxArrets(t: Troncon): List<Troncon> {
        val points = _trace.subList(indiceApres(t.debut.tempsMs), indiceApres(t.fin.tempsMs + 1))
        val parties = mutableListOf<Troncon>()
        var depart = t.debut
        var i = 0
        for (j in points.indices) {
            while (points[j].distanceM - points[i].distanceM > ARRET_LONG_M) i++
            val suivant = points.getOrNull(j + 1) ?: break
            val fini = suivant.distanceM - points[i].distanceM > ARRET_LONG_M
            if (!fini || points[j].tempsMs - points[i].tempsMs < ARRET_LONG_MS) continue
            val part = (points[i].altitudeM ?: return listOf(t)) - (points.first().altitudeM ?: return listOf(t))
            val altitudeM = t.debut.altitudeM + (part / altitude.echelle).coerceIn(t.deniveleM, 0.0)
            parties += Troncon(depart, PointAltitude(points[i].tempsMs, altitudeM))
            depart = PointAltitude(points[j].tempsMs, altitudeM)
            i = j
        }
        return parties + Troncon(depart, t.fin)
    }

    private fun segment(t: Troncon): Segment {
        val distance = distanceA(t.fin.tempsMs) - distanceA(t.debut.tempsMs)
        val dureeS = max(1.0, t.dureeMs / 1000.0)
        val debut = indiceApres(t.debut.tempsMs)
        val fin = indiceApres(t.fin.tempsMs + 1)
        val type = when {
            t.deniveleM < 0 && transportee(_trace.subList(debut, fin), distance, dureeS, -t.deniveleM) -> TypeSegment.DESCENTE_TRANSPORTEE
            t.deniveleM < 0 -> TypeSegment.DESCENTE
            t.deniveleM / dureeS >= 0.45 || distance / dureeS >= 1.6 -> TypeSegment.REMONTEE_MECANIQUE
            else -> TypeSegment.MONTEE
        }
        var vitesse = 0.0
        for (i in debut + 1 until fin - 1) {
            val soutenue = minOf(_trace[i - 1].vitesseMs, _trace[i].vitesseMs, _trace[i + 1].vitesseMs)
            vitesse = max(vitesse, soutenue)
        }
        return Segment(type, t.debut.tempsMs, t.fin.tempsMs, t.deniveleM, distance, min(vitesse, vitesseMaxMs))
    }

    private fun transportee(points: List<PointTrace>, distance: Double, dureeS: Double, deniveleM: Double): Boolean {
        val vitesses = points.map { it.vitesseMs }.filter { it >= VITESSE_ARRET_MS }.sorted()
        if (dureeS < DUREE_TRANSPORT_MIN_S || vitesses.size < POINTS_TRANSPORT_MIN) return false
        if (distance / dureeS >= VITESSE_ROUTE_MS && deniveleM < PENTE_ROUTE * distance) return true
        val mediane = vitesses[vitesses.size / 2]
        val etendue = vitesses[vitesses.size * 9 / 10] - vitesses[vitesses.size / 10]
        val ligne = points.first().position.distanceM(points.last().position)
        return mediane in VITESSES_CABINE_MS && etendue <= 0.3 * mediane && ligne >= 0.95 * distance
    }

    private fun distanceA(tempsMs: Long): Double {
        val i = indiceApres(tempsMs)
        if (i == _trace.size) return distanceM
        val apres = _trace[i]
        val avant = _trace.getOrNull(i - 1) ?: return 0.0
        val part = (tempsMs - avant.tempsMs).toDouble() / (apres.tempsMs - avant.tempsMs)
        return avant.distanceM + part * (apres.distanceM - avant.distanceM)
    }

    private fun indiceApres(tempsMs: Long): Int {
        val i = _trace.binarySearchBy(tempsMs) { it.tempsMs }
        return if (i >= 0) i else -i - 1
    }

    private companion object {
        const val SEUIL_PERTE_MS = 10_000L
        const val RECHERCHE_NORMALE_MS = 60_000L
        const val COUPURE_LONGUE_MS = 60_000L
        const val VITESSE_CREDIBLE_MS = 150.0
        const val PRECISION_BONNE_M = 20.0
        const val PRECISION_MAX_M = 50.0
        const val ATTENTE_PRECISION_MS = 15_000L
        const val ARRET_FRANC_MS = 10_000L
        const val REJETS_MAX = 4
        const val CADENCE_MARCHE_PAS_MIN = 40.0
        const val CADENCE_MIN_PAS_S = 0.5
        const val FOULEE_DEFAUT_M = 0.7
        const val DENIVELE_COUPURE_MIN_M = 15.0
        const val PENTE_SKI_DEFAUT = 0.25
        const val ARRET_LONG_MS = 180_000L
        const val ARRET_LONG_M = 30.0
        const val DUREE_TRANSPORT_MIN_S = 120.0
        const val POINTS_TRANSPORT_MIN = 60
        const val VITESSE_ARRET_MS = 1.0
        const val VITESSE_ROUTE_MS = 10.0
        const val PENTE_ROUTE = 0.08
        val VITESSES_CABINE_MS = 2.0..8.0
        const val FENETRE_VEHICULE_MS = 180_000L
        const val VITESSE_VEHICULE_MS = 11.0
        const val VITESSE_VEHICULE_A_PIED_MS = 7.0
        const val OUBLI_VEHICULE_MS = 10 * 60_000L
    }
}
