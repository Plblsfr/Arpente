package fr.plbls.arpente.moteur

enum class EtatGps { RECHERCHE, BON, FAIBLE, PERDU }

enum class TypeSegment { DESCENTE, DESCENTE_TRANSPORTEE, REMONTEE_MECANIQUE, MONTEE }

data class Segment(
    val type: TypeSegment,
    val debutMs: Long,
    val finMs: Long,
    val deniveleM: Double,
    val distanceM: Double,
    val vitesseMaxMs: Double,
) {
    val dureeMs get() = finMs - debutMs
}

data class Interruption(val debutMs: Long, val finMs: Long)

data class Kilometre(val numero: Int, val dureeMs: Long)

data class PointTrace(
    val tempsMs: Long,
    val position: Coordonnees,
    val altitudeM: Double?,
    val vitesseMs: Double,
    val distanceM: Double,
    val apresCoupure: Boolean,
)

data class Bilan(
    val sport: Sport,
    val enPause: Boolean,
    val bougeEnPause: Boolean,
    val pauseEnCoursMs: Long,
    val dureePausesMs: Long,
    val interruptions: List<Interruption>,
    val enVehicule: Boolean,
    val etatGps: EtatGps,
    val dureeMs: Long,
    val dureeMouvementMs: Long,
    val distanceM: Double,
    val distanceEstimeeM: Double,
    val vitesseMs: Double?,
    val vitesseMaxMs: Double,
    val altitudeM: Double?,
    val altitudeMinM: Double?,
    val altitudeMaxM: Double?,
    val altitudeParBarometre: Boolean,
    val deniveleMonteeM: Double,
    val deniveleDescenteM: Double,
    val vitesseVerticaleMs: Double,
    val pas: Long?,
    val cadencePasMin: Double?,
    val coupureEnCoursMs: Long,
    val pertesGps: Int,
    val dureeSansGpsMs: Long,
    val kilometres: List<Kilometre>,
    val segments: List<Segment>,
) {
    val vitesseMoyenneMs get() = if (dureeMouvementMs == 0L) 0.0 else distanceM * 1000 / dureeMouvementMs
    val descentes get() = segments.filter { it.type == TypeSegment.DESCENTE }
    val remontees get() = segments.filter { it.type == TypeSegment.REMONTEE_MECANIQUE }
    val distanceSansRemonteesM
        get() = distanceM - segments
            .filter { it.type == TypeSegment.REMONTEE_MECANIQUE || it.type == TypeSegment.DESCENTE_TRANSPORTEE }
            .sumOf { it.distanceM }
    val deniveleRemonteesM get() = remontees.sumOf { it.deniveleM }
}
