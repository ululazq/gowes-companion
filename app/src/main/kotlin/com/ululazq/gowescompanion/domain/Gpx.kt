package com.ululazq.gowescompanion.domain

import java.io.InputStream
import java.io.StringReader
import java.time.Instant
import java.util.Locale
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

data class GpxRoute(val name: String?, val points: List<GeoPoint>)

object Gpx {
    /** Null berarti file tidak bisa dibaca sebagai GPX atau tidak berisi jalur. */
    fun read(input: InputStream): GpxRoute? {
        val handler = Handler()
        try {
            SAXParserFactory.newInstance().newSAXParser().parse(input, handler)
        } catch (_: SAXException) {
            return null
        }
        val points = handler.track.ifEmpty { handler.route }
        return if (points.size < 2) null else GpxRoute(handler.name ?: handler.fileName, points)
    }

    /** Ketinggian tidak ditulis karena angka GPS HP kasar. Strava dan Komoot menghitungnya sendiri dari peta. */
    fun write(name: String, points: List<TracePoint>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        append("""<gpx version="1.1" creator="Gowes Companion" xmlns="http://www.topografix.com/GPX/1/1" """)
        append("""xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1">""").append('\n')
        points.firstOrNull()?.let { append("<metadata><time>${timeOf(it)}</time></metadata>\n") }
        append("<trk><name>${escape(name)}</name><type>cycling</type>\n")
        RideTrace.segments(points).forEach { segment ->
            append("<trkseg>\n")
            segment.forEach { p ->
                append(String.format(Locale.ROOT, "<trkpt lat=\"%.5f\" lon=\"%.5f\">", p.lat, p.lon))
                append("<time>${timeOf(p)}</time>")
                p.hr?.let {
                    append("<extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>$it</gpxtpx:hr></gpxtpx:TrackPointExtension></extensions>")
                }
                append("</trkpt>\n")
            }
            append("</trkseg>\n")
        }
        append("</trk>\n</gpx>\n")
    }

    private fun timeOf(point: TracePoint) = Instant.ofEpochMilli(point.at).toString()

    private fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private class Handler : DefaultHandler() {
        val track = mutableListOf<GeoPoint>()
        val route = mutableListOf<GeoPoint>()
        var name: String? = null
        var fileName: String? = null

        private val path = ArrayDeque<String>()
        private val text = StringBuilder()
        private var lat: Double? = null
        private var lon: Double? = null
        private var elevation: Double? = null

        /** File GPX tidak butuh entitas dari luar, jadi rujukannya diabaikan. */
        override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))

        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
            val tag = tagOf(localName, qName)
            path.addLast(tag)
            text.clear()
            if (tag == "trkpt" || tag == "rtept") {
                lat = attributes.getValue("lat")?.toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
                lon = attributes.getValue("lon")?.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
                elevation = null
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            text.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val tag = path.removeLast()
            val parent = path.lastOrNull()
            val value = text.toString().trim()
            when {
                tag == "ele" && (parent == "trkpt" || parent == "rtept") -> elevation = value.toDoubleOrNull()?.takeIf { it.isFinite() }
                tag == "name" && (parent == "trk" || parent == "rte") -> if (name == null) name = value.ifEmpty { null }
                tag == "name" && parent == "metadata" -> fileName = value.ifEmpty { null }
                tag == "trkpt" -> addTo(track)
                tag == "rtept" -> addTo(route)
            }
            text.clear()
        }

        private fun addTo(target: MutableList<GeoPoint>) {
            target += GeoPoint(lat ?: return, lon ?: return, elevation)
        }

        private fun tagOf(localName: String?, qName: String?) =
            localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty().substringAfter(':')
    }
}
