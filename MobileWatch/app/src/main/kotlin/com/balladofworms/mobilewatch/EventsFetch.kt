package com.balladofworms.mobilewatch

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * Domain Invasion status per world, from Vana Portal's public API (vana-portal.com,
 * which took over from whereisdi.com). No auth; the endpoint returns a bare JSON array
 * with one record per world. Each record looks like:
 *   { "server_name": "Phoenix",
 *     "location_en": "Escha - Zi'Tah has ended - Next: Escha - Ru'Aun",
 *     "updated_at": "2026-12-15T21:26:49.774Z",
 *     "mireu_death_time": "2026-12-14T17:51:28.4Z", "mireu_last_seen": "...",
 *     "mireu_bonus_active": true, "active": true, "max_age": 900 }
 */
object DomainInvasion {
    private const val API_URL = "https://vana-portal.com/api/v1/di"
    // Vana Portal answers this in ~0.2 s when warm but takes 8-9 s on a cold hit (measured
    // 2026-12-15: 8351 ms, then 161 ms and 257 ms back to back). An 8 s read timeout sat right
    // on that edge and threw SocketTimeoutException; 20 s clears it.
    private const val READ_TIMEOUT_MS = 20_000

    /** Why the last fetch came back empty (HTTP status, exception, or no record for the
     *  world), shown under "No current report" so a failure can be read off the phone. */
    @Volatile var lastError: String? = null
        private set

    /** [location] is the current area and its state; [next] the following area, when the report names one. */
    data class DiInfo(
        val location: String, val next: String?, val updatedEpoch: Long?, val mireuKillEpoch: Long?
    )

    /** Fetch the current DI report for [world], or null on error / no report. Call off the main thread. */
    fun fetch(world: String): DiInfo? {
        val conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000; readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "MobileWatch (FFXI companion)")
        }
        return try {
            lastError = null
            val code = conn.responseCode
            if (code != 200) { lastError = "HTTP $code from vana-portal.com"; return null }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }.trim()
            val data = if (body.startsWith("[")) JSONArray(body)
                       else JSONObject(body).optJSONArray("data")
            if (data == null) { lastError = "unexpected reply: ${body.take(80)}"; return null }
            val target = world.lowercase()
            for (i in 0 until data.length()) {
                val e = data.optJSONObject(i) ?: continue
                if (e.optString("server_name").lowercase() != target) continue
                val raw = e.optString("location_en").trim()
                // "Escha - Zi'Tah has ended - Next: Escha - Ru'Aun": split on the
                // " - Next: " marker only, since area names carry " - " themselves.
                val cut = raw.indexOf(" - Next: ", ignoreCase = true)
                val loc = if (cut >= 0) raw.substring(0, cut).trim() else raw
                val next = if (cut >= 0) raw.substring(cut + 9).trim().ifBlank { null } else null
                return DiInfo(
                    loc.ifBlank { "(unknown)" }, next,
                    parseEpoch(e.optString("updated_at")),
                    parseEpoch(e.optString("mireu_death_time"))
                )
            }
            val names = (0 until data.length()).mapNotNull { data.optJSONObject(it)?.optString("server_name") }
            lastError = "no record for \"$world\" (reply lists: ${names.joinToString(", ")})"
            null
        } catch (e: Exception) {
            lastError = "${e.javaClass.simpleName}: ${e.message}"
            null
        } finally {
            conn.disconnect()
        }
    }

    /** UTC ISO-8601; the fraction varies in length (and may carry a 'Z'), so read the first 19 chars. */
    private fun parseEpoch(s: String?): Long? {
        if (s.isNullOrBlank() || s == "null" || s.length < 19) return null
        return runCatching { LocalDateTime.parse(s.substring(0, 19)).toEpochSecond(ZoneOffset.UTC) }.getOrNull()
    }
}

/**
 * Limbus NM / ??? spawn reports per world, from vana-portal.com's public REST API
 * (the tracker formerly at whereisnm.com, which now answers with an empty list)
 * (no auth). Ported from OmniWatch.
 */
object WhereIsNm {
    // Same server as Domain Invasion, same cold-start delay; see DomainInvasion.READ_TIMEOUT_MS.
    private const val READ_TIMEOUT_MS = 20_000

    private const val API_URL = "https://vana-portal.com/api/v1/reports"

    /** Why the last fetch failed (HTTP status or exception); null when it succeeded,
     *  including a successful reply that simply has no reports for the world. */
    @Volatile var lastError: String? = null
        private set

    data class NmEntry(
        val display: String, val enemy: String, val isQuestion: Boolean,
        val area: String, val minsUpdate: Double?
    )

    fun fetch(world: String): List<WhereIsNm.NmEntry> {
        val conn = (java.net.URL(API_URL).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 8000; readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "MobileWatch (FFXI companion)")
            setRequestProperty("x-client-type", "WhereIsNM-Frontend")
        }
        return try {
            lastError = null
            val code = conn.responseCode
            if (code != 200) { lastError = "HTTP $code from vana-portal.com"; return emptyList() }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val records = extractRecords(body)
            val tgt = world.lowercase()
            val out = ArrayList<NmEntry>()
            for (i in 0 until records.length()) {
                val r = records.optJSONObject(i) ?: continue
                if (r.optString("server").lowercase() != tgt) continue
                if (r.optBoolean("expired", false)) continue
                val display = r.optString("displayName").ifBlank { r.optString("display_name") }.ifBlank { "(unknown spot)" }
                val enemy = r.optString("enemyDisplay").ifBlank { r.optString("enemy_display") }
                    .ifBlank { r.optString("enemyInput") }.ifBlank { "???" }
                val spawn = r.optString("spawnType").ifBlank { r.optString("spawn_type") }.lowercase()
                val area = r.optString("area").lowercase()
                val mu = r.optDouble("minutesSinceUpdate", r.optDouble("minutes_since_update", Double.NaN))
                out.add(NmEntry(display, enemy, spawn == "question", area, if (mu.isNaN()) null else mu))
            }
            val rank = mapOf("apollyon" to 0, "temenos" to 1)
            out.sortedWith(compareBy({ rank[it.area] ?: 9 }, { it.minsUpdate ?: 1e9 }))
        } catch (e: Exception) {
            lastError = "${e.javaClass.simpleName}: ${e.message}"
            emptyList()
        } finally {
            conn.disconnect()
        }
    }

    private fun extractRecords(body: String): org.json.JSONArray {
        val t = body.trim()
        if (t.startsWith("[")) return org.json.JSONArray(t)
        val obj = org.json.JSONObject(t)
        for (k in listOf("reports", "data", "results", "items")) obj.optJSONArray(k)?.let { return it }
        return org.json.JSONArray()
    }
}

/**
 * Official Square Enix events from the PlayOnline FFXI topics RSS feed.
 * Parses each item to title / event-period / short summary / link.
 */
object SeEvents {
    private const val URL = "https://www.playonline.com/pcd2/topics/ff11us/topics.xml"

    data class Event(val title: String, val period: String, val summary: String, val link: String)

    private const val DATE =
        """[A-Z][a-z]+,?\s+[A-Z][a-z]+\s+\d{1,2}(?:,?\s+\d{4})?,?\s+at\s+\d{1,2}:\d{2}\s*[ap]\.?m\.?(?:\s*\([A-Z]+\))?"""
    private val PERIOD_RE = Regex(
        """(?:Event|Campaign|Point\s+distribution|Point\s+exchange|Sale|Discount|Limited\s+Time)\s+Period\s*:?\s*($DATE)\s*to\s*($DATE)""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val PERIOD_RE2 = Regex("""($DATE)\s*to\s*($DATE)""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val LABEL_RE = Regex(
        """(?:Event|Campaign|Point\s+distribution|Point\s+exchange|Sale|Discount|Limited\s+Time)\s+Period\s*:?""",
        RegexOption.IGNORE_CASE
    )

    // Namespace-agnostic: matches <item>, <rss:item>, <entry>, <atom:entry>, ...
    private val ITEM_RE = Regex("""(?is)<(?:\w+:)?(?:item|entry)\b[^>]*>(.*?)</(?:\w+:)?(?:item|entry)>""")

    fun fetch(): List<SeEvents.Event> {
        val conn = (java.net.URL(URL).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 8000; readTimeout = 10000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) MobileWatch/1.0")
            setRequestProperty("Accept", "application/xml, text/xml, application/rss+xml, */*")
        }
        return try {
            if (conn.responseCode != 200) return emptyList()
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val out = ArrayList<Event>()
            val seen = HashSet<String>()
            for (m in ITEM_RE.findAll(body)) {
                val blk = m.groupValues[1]
                val title = htmlToText(tag(blk, "title"))
                if (title.isBlank()) continue
                if (!seen.add(title.take(18).lowercase())) continue   // dedup lifecycle-duplicate titles
                val clean = htmlToText(firstTag(blk, "description", "summary"))
                out.add(Event(title, extractPeriod(clean), extractSummary(clean), getLink(blk)))
            }
            out
        } catch (e: Exception) {
            emptyList()
        } finally {
            conn.disconnect()
        }
    }

    /** Inner text of the first <name>/<ns:name> tag in [block], CDATA-unwrapped. */
    private fun tag(block: String, name: String): String {
        val m = Regex("""(?is)<(?:\w+:)?$name\b[^>]*>(.*?)</(?:\w+:)?$name>""").find(block) ?: return ""
        return m.groupValues[1].trim().removePrefix("<![CDATA[").removeSuffix("]]>").trim()
    }

    private fun firstTag(block: String, vararg names: String): String {
        for (n in names) { val v = tag(block, n); if (v.isNotBlank()) return v }
        return ""
    }

    /** RSS <link>URL</link> text, or Atom <link href="URL"/> attribute. */
    private fun getLink(block: String): String {
        val t = tag(block, "link")
        if (t.isNotBlank()) return t
        val m = Regex("""(?is)<(?:\w+:)?link\b[^>]*\bhref=["']([^"']+)["']""").find(block)
        return m?.groupValues?.get(1) ?: ""
    }

    @Suppress("DEPRECATION")
    private fun htmlToText(html: String): String {
        if (html.isBlank()) return ""
        val text = android.text.Html.fromHtml(html, android.text.Html.FROM_HTML_MODE_LEGACY).toString()
        return text.replace(Regex("""\n{3,}"""), "\n\n").trim()
    }

    private fun extractPeriod(clean: String): String {
        val m = PERIOD_RE.find(clean) ?: PERIOD_RE2.find(clean) ?: return ""
        return "${m.groupValues[1].trim()} to ${m.groupValues[2].trim()}"
    }

    private fun extractSummary(clean: String): String {
        val cut = LABEL_RE.find(clean)?.range?.first ?: -1
        var blurb = if (cut > 0) clean.substring(0, cut).trim() else clean.trim()
        blurb = blurb.replace(Regex("""\n?Read on\s+for details\.?\s*$""", RegexOption.IGNORE_CASE), "").trim()
        if (blurb.length > 300) blurb = blurb.substring(0, 300).trimEnd() + "\u2026"
        return blurb
    }
}
