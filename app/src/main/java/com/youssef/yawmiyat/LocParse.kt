package com.youssef.yawmiyat

import java.net.URLDecoder

/** Turns typed or pasted text (name, "lat, lon", geo: / OSM / Google Maps links)
 *  into a label plus optional coordinates. Works fully offline. */
object LocParse {
    class Result(val label: String, val lat: Double?, val lon: Double?, val unresolvedLink: Boolean = false)

    private const val N = "(-?\\d{1,3}(?:\\.\\d+)?)"
    private val pair = Regex("$N\\s*[,;\\s]\\s*$N")

    private fun norm(s: String): String {
        val sb = StringBuilder()
        for (ch in s) sb.append(when (ch) {
            in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
            in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
            '\u066B' -> '.'
            '\u060C', '\u061B' -> ','
            else -> ch
        })
        return sb.toString().trim()
    }

    private fun ok(la: Double, lo: Double) = la in -90.0..90.0 && lo in -180.0..180.0
    private fun dec(s: String) = try { URLDecoder.decode(s, "UTF-8") } catch (_: Exception) { s }
    private fun fmt(la: Double, lo: Double) = String.format(java.util.Locale.US, "%.5f, %.5f", la, lo)

    fun parse(raw: String): Result {
        val t = norm(raw)
        if (t.isEmpty()) return Result("", null, null)
        val isUrl = Regex("^(https?://|geo:)", RegexOption.IGNORE_CASE).containsMatchIn(t) || Regex("(google\\.[a-z.]+/maps|goo\\.gl|openstreetmap\\.org)").containsMatchIn(t)
        if (isUrl) {
            val u = dec(t)
            var la: Double? = null; var lo: Double? = null
            fun take(m: MatchResult?) { if (m != null && la == null) {
                val a = m.groupValues[1].toDouble(); val b = m.groupValues[2].toDouble()
                if (ok(a, b)) { la = a; lo = b } } }
            take(Regex("!3d$N!4d$N").find(u))
            take(Regex("[?&]mlat=$N&mlon=$N").find(u))
            take(Regex("@$N,$N").find(u))
            take(Regex("#map=\\d+/$N/$N").find(u))
            take(Regex("^geo:$N,$N").find(u))
            take(Regex("[?&](?:q|ll|query|destination|daddr|center)=$N,\\s*$N").find(u))
            take(Regex("[?&](?:q|query)=[^&]*?\\(?$N,\\s*$N").find(u))
            var name = ""
            Regex("geo:[^?]*\\?q=[^(]*\\(([^)]+)\\)").find(u)?.let { name = it.groupValues[1] }
            if (name.isEmpty()) Regex("/place/([^/@?]+)").find(u)?.let { name = it.groupValues[1].replace('+', ' ') }
            if (name.isEmpty() && la == null) Regex("[?&](?:q|query)=([^&]+)").find(u)?.let { name = it.groupValues[1].replace('+', ' ') }
            if (la != null) return Result(name.trim().ifEmpty { fmt(la!!, lo!!) }, la, lo)
            if (name.isNotBlank() && !Regex("^$N,").containsMatchIn(name)) return Result(name.trim(), null, null)
            return Result("", null, null, unresolvedLink = true)
        }
        val m = pair.find(t)
        if (m != null) {
            val a = m.groupValues[1].toDouble(); val b = m.groupValues[2].toDouble()
            if (ok(a, b) && (m.groupValues[1].contains('.') || m.groupValues[2].contains('.'))) {
                val rest = (t.substring(0, m.range.first) + " " + t.substring(m.range.last + 1))
                    .replace(Regex("[()\\[\\]:]"), " ").trim().replace(Regex("\\s+"), " ")
                return Result(rest.ifEmpty { fmt(a, b) }, a, b)
            }
        }
        return Result(t, null, null)
    }
}
