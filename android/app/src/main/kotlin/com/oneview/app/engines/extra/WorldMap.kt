package com.oneview.app.engines.extra

import com.oneview.app.engines.structured.StructuredParsers.escapeHtml
import java.io.DataInputStream
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow

/**
 * The built-in outline map shown behind tracks and map files: coasts, borders and large cities.
 * Made with Natural Earth (public domain). It works without a connection and has no streets.
 */
internal object WorldMap {
    private class City(val x: Double, val y: Double, val name: String)

    private val land = ArrayList<DoubleArray>()
    private val borders = ArrayList<DoubleArray>()
    private val cities = ArrayList<City>()

    init {
        WorldMap::class.java.getResourceAsStream("/com/oneview/app/world.bin.gz")?.let { raw ->
            DataInputStream(GZIPInputStream(raw).buffered()).use { d ->
                while (true) {
                    val type = d.read()
                    if (type < 0) break
                    val count = d.readUnsignedShort()
                    if (type == 3) { val x = d.readShort() / 100.0; val y = d.readShort() / 100.0; cities.add(City(x, y, String(ByteArray(count).also { d.readFully(it) }, Charsets.UTF_8))) }
                    else (if (type == 1) land else borders).add(DoubleArray(count * 2) { d.readShort() / 100.0 })
                }
            }
        }
    }

    private fun n(v: Double) = String.format(Locale.US, "%.1f", v)

    private fun nice(v: Double): Double { val p = 10.0.pow(Math.floor(Math.log10(v))); return p * (if (v / p >= 5) 5 else if (v / p >= 2) 2 else 1) }

    fun background(west: Double, east: Double, south: Double, north: Double, width: Double, height: Double, x: (Double) -> Double, y: (Double) -> Double): String = buildString {
        // The land continues past the edges, because the screen rarely has the shape of the map.
        val wider = (east - west) * 2; val higher = (north - south) * 2
        append("<rect x=\"${n(-2 * width)}\" y=\"${n(-2 * height)}\" width=\"${n(5 * width)}\" height=\"${n(5 * height)}\" fill=\"#DCEBF7\"/>")
        fun shape(p: DoubleArray, closed: Boolean): String? {
            var l = 999.0; var r = -999.0; var b = 999.0; var t = -999.0
            for (i in p.indices step 2) { l = minOf(l, p[i]); r = maxOf(r, p[i]); b = minOf(b, p[i + 1]); t = maxOf(t, p[i + 1]) }
            if (l > east + wider || r < west - wider || b > north + higher || t < south - higher) return null
            return buildString { for (i in p.indices step 2) append(if (i == 0) "M" else "L").append(n(x(p[i]))).append(' ').append(n(y(p[i + 1]))); if (closed) append('Z') }
        }
        append("<path fill=\"#F5F2E9\" stroke=\"#A8A08A\" stroke-width=\"1.5\" d=\"${land.mapNotNull { shape(it, true) }.joinToString("")}\"/>")
        append("<path stroke=\"#C3BAA3\" stroke-width=\"1.5\" stroke-dasharray=\"6 5\" d=\"${borders.mapNotNull { shape(it, false) }.joinToString("")}\"/>")

        val step = nice(maxOf(east - west, north - south) / 3)
        val places = Math.max(0, -Math.floor(Math.log10(step) + 1e-9).toInt())
        fun degrees(v: Double, plus: String, minus: String) = String.format(Locale.US, "%.${places}f°", Math.abs(v)) + if (Math.abs(v) < step / 100) "" else if (v > 0) plus else minus
        var at = Math.ceil(west / step) * step
        while (at <= east) { append("<path stroke=\"#94A3B8\" stroke-opacity=\"0.4\" stroke-width=\"1\" d=\"M${n(x(at))} ${n(-2 * height)}V${n(3 * height)}\"/><text x=\"${n(x(at) + 4)}\" y=\"18\" font-size=\"16\" font-family=\"sans-serif\" fill=\"#64748B\">${degrees(at, "E", "W")}</text>"); at += step }
        at = Math.ceil(south / step) * step
        while (at <= north) { append("<path stroke=\"#94A3B8\" stroke-opacity=\"0.4\" stroke-width=\"1\" d=\"M${n(-2 * width)} ${n(y(at))}H${n(3 * width)}\"/><text x=\"4\" y=\"${n(y(at) - 4)}\" font-size=\"16\" font-family=\"sans-serif\" fill=\"#64748B\">${degrees(at, "N", "S")}</text>"); at += step }

        val shown = cities.filter { it.x in west..east && it.y in south..north }
        val used = ArrayList<Pair<Double, Double>>()
        for (c in shown) {
            val cx = x(c.x); val cy = y(c.y)
            if (used.any { Math.abs(it.first - cx) < 110 && Math.abs(it.second - cy) < 22 }) continue
            used.add(cx to cy)
            append("<circle cx=\"${n(cx)}\" cy=\"${n(cy)}\" r=\"3.5\" fill=\"#64748B\"/><text x=\"${n(cx + 7)}\" y=\"${n(cy + 6)}\" font-size=\"17\" font-family=\"sans-serif\" fill=\"#64748B\">${escapeHtml(c.name)}</text>")
        }

        val middle = Math.toRadians((south + north) / 2)
        val kilometres = (east - west) * 111.32 * cos(middle)
        val bar = nice(kilometres / 4)
        val length = bar / kilometres * width
        append("<path stroke=\"#334155\" stroke-width=\"3\" d=\"M${n(width - 20 - length)} ${n(height - 18)}h${n(length)}\"/><text x=\"${n(width - 20)}\" y=\"${n(height - 26)}\" text-anchor=\"end\" font-size=\"18\" font-family=\"sans-serif\" fill=\"#334155\">${if (bar >= 1) "${bar.toInt()} km" else "${Math.round(bar * 1000)} m"}</text>")
        if (shown.isEmpty()) {
            // A close-up has no landmarks on such a small map, so say where it is.
            val mx = (west + east) / 2; val my = (south + north) / 2
            fun distance(c: City) = hypot((c.x - mx) * cos(middle), c.y - my) * 111.32
            cities.minByOrNull { distance(it) }?.takeIf { distance(it) < 2000 }?.let { c ->
                val compass = listOf("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west")[Math.floorMod(Math.round(Math.toDegrees(atan2((mx - c.x) * cos(middle), my - c.y)) / 45).toInt(), 8)]
                append("<text x=\"14\" y=\"${n(height - 20)}\" font-size=\"20\" font-family=\"sans-serif\" fill=\"#334155\">${Math.round(distance(c))} km $compass of ${escapeHtml(c.name)}</text>")
            }
        }
    }
}
