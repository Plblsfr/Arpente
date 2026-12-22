package fr.plbls.arpente.moteur

import java.time.Instant
import java.util.Locale

fun gpx(nom: String, trace: List<PointTrace>): String = buildString {
    append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
    append("<gpx version=\"1.1\" creator=\"Arpente\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
    append("  <trk>\n    <name>${echapper(nom)}</name>\n")
    trace.enTroncons().forEach { troncon ->
        append("    <trkseg>\n")
        troncon.forEach { p ->
            append(String.format(Locale.ROOT, "      <trkpt lat=\"%.7f\" lon=\"%.7f\">", p.position.latitude, p.position.longitude))
            p.altitudeM?.let { append(String.format(Locale.ROOT, "<ele>%.1f</ele>", it)) }
            append("<time>${Instant.ofEpochMilli(p.tempsMs)}</time></trkpt>\n")
        }
        append("    </trkseg>\n")
    }
    append("  </trk>\n</gpx>\n")
}

fun List<PointTrace>.enTroncons(): List<List<PointTrace>> {
    val troncons = mutableListOf<MutableList<PointTrace>>()
    forEach { p ->
        if (troncons.isEmpty() || p.apresCoupure) troncons += mutableListOf<PointTrace>()
        troncons.last() += p
    }
    return troncons
}

private fun echapper(texte: String) = texte.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
