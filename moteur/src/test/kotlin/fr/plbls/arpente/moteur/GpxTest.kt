package fr.plbls.arpente.moteur

import fr.plbls.arpente.simulateur.ParcoursTypes
import fr.plbls.arpente.simulateur.Reglages
import fr.plbls.arpente.simulateur.capter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import java.time.Instant
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

class GpxTest {
    private val debut = 1_766_400_000_000L

    private fun lire(xml: String) =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.byteInputStream()).documentElement

    private fun Element.tous(nom: String) = getElementsByTagName(nom).let { l -> List(l.length) { l.item(it) as Element } }

    @Test
    fun `le fichier relu contient toute la trace, coupee aux pertes de gps`() {
        val moteur = Moteur(Sport.SKI, debut)
        capter(ParcoursTypes.ski(), Reglages(coupures = listOf(300..400, 900..1_100)), debut).forEach(moteur::ajouter)
        val racine = lire(gpx("Ski", moteur.trace))
        val points = racine.tous("trkpt")
        assertEquals(3, racine.tous("trkseg").size)
        assertEquals(moteur.trace.size, points.size)
        points.zip(moteur.trace).forEach { (lu, attendu) ->
            assertEquals(attendu.position.latitude, lu.getAttribute("lat").toDouble(), 1e-7)
            assertEquals(attendu.position.longitude, lu.getAttribute("lon").toDouble(), 1e-7)
            assertEquals(attendu.altitudeM!!, lu.tous("ele").single().textContent.toDouble(), 0.06)
            assertEquals(attendu.tempsMs, Instant.parse(lu.tous("time").single().textContent).toEpochMilli())
        }
    }

    @Test
    fun `le nom est echappe et la langue du telephone sans effet`() {
        val langue = Locale.getDefault()
        Locale.setDefault(Locale.FRANCE)
        try {
            val point = PointTrace(debut, Coordonnees(45.5, 6.25), null, 0.0, 0.0, true)
            val racine = lire(gpx("Col <A> & B", listOf(point)))
            assertEquals("Col <A> & B", racine.tous("name").single().textContent)
            assertEquals("45.5000000", racine.tous("trkpt").single().getAttribute("lat"))
            assertEquals(0, racine.tous("ele").size)
        } finally {
            Locale.setDefault(langue)
        }
    }
}
