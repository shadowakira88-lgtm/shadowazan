package com.shadowparent.azan

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneId

val MYT: ZoneId = ZoneId.of("Asia/Kuala_Lumpur")

/** One day of prayer times. [t] = seconds after midnight in the order of [Prayer.entries]. */
class Day(val date: LocalDate, val hijri: String, val t: IntArray) {
    fun millis(p: Prayer): Long = date.atStartOfDay(MYT).toInstant().toEpochMilli() + t[p.ordinal] * 1000L
}

class PrayerData(val zone: String, val bearing: Double, val days: List<Day>) {
    fun day(d: LocalDate): Day? = days.firstOrNull { it.date == d }
}

/** The month tables from JAKIM are kept on the phone, so the times and the alarms work without internet. */
object PrayerStore {
    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, "times.json")

    @Synchronized
    fun load(ctx: Context): PrayerData? = try {
        val f = file(ctx)
        if (!f.exists()) null else {
            val o = JSONObject(f.readText())
            val a = o.getJSONArray("days")
            val days = (0 until a.length()).map {
                val d = a.getJSONObject(it)
                val ta = d.getJSONArray("t")
                Day(LocalDate.parse(d.getString("d")), d.optString("h"), IntArray(ta.length()) { i ->
                    ta.getInt(i) + (Prayer.entries.getOrNull(i)?.let { p -> Prefs.offset(ctx, p) } ?: 0) * 60
                })
            }
            PrayerData(o.getString("zone"), o.optDouble("bearing", Double.NaN), days)
        }
    } catch (e: Exception) { null }

    @Synchronized
    fun save(ctx: Context, data: PrayerData) {
        val a = JSONArray()
        data.days.sortedBy { it.date }.forEach {
            a.put(JSONObject().put("d", it.date.toString()).put("h", it.hijri).put("t", JSONArray(it.t.toList())))
        }
        val o = JSONObject().put("zone", data.zone).put("days", a)
        if (!data.bearing.isNaN()) o.put("bearing", data.bearing)
        file(ctx).writeText(o.toString())
    }
}

object Net {
    private val monthNames = listOf("jan", "feb", "mac", "apr", "mei", "jun", "jul", "ogo", "sep", "okt", "nov", "dis")
    private const val BASE = "https://www.e-solat.gov.my/index.php?r=esolatApi/TakwimSolat"

    class Fetched(val days: List<Day>, val bearing: Double)

    private fun parseDate(s: String): LocalDate? {
        val p = s.split("-")
        if (p.size != 3) return null
        val m = monthNames.indexOf(p[1].lowercase()) + 1
        if (m == 0) return null
        return LocalDate.of(p[2].toInt(), m, p[0].toInt())
    }

    private fun secs(s: String): Int {
        val p = s.split(":")
        return p[0].toInt() * 3600 + p[1].toInt() * 60 + (p.getOrNull(2)?.toIntOrNull() ?: 0)
    }

    private fun parseBearing(s: String): Double {
        // "291&#176; 7&#8242; 23&#8243;" -> degrees, minutes, seconds
        val n = Regex("\\d+(?:\\.\\d+)?").findAll(s.replace(Regex("&#\\d+;"), " ")).map { it.value.toDouble() }.toList()
        if (n.isEmpty()) return Double.NaN
        return n[0] + (n.getOrElse(1) { 0.0 } / 60.0) + (n.getOrElse(2) { 0.0 } / 3600.0)
    }

    private fun parse(body: String): Fetched? {
        val o = JSONObject(body)
        val a = o.optJSONArray("prayerTime") ?: return null
        val days = ArrayList<Day>()
        for (i in 0 until a.length()) {
            val d = a.getJSONObject(i)
            val date = parseDate(d.optString("date")) ?: continue
            val t = intArrayOf(
                secs(d.getString("imsak")), secs(d.getString("fajr")), secs(d.getString("syuruk")),
                secs(d.getString("dhuhr")), secs(d.getString("asr")), secs(d.getString("maghrib")), secs(d.getString("isha"))
            )
            days += Day(date, d.optString("hijri"), t)
        }
        if (days.isEmpty()) return null
        return Fetched(days, parseBearing(o.optString("bearing")))
    }

    private fun call(url: String, post: String?): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "ShadowAzan")
        try {
            if (post != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                c.outputStream.use { it.write(post.toByteArray()) }
            }
            if (c.responseCode != 200) throw IllegalStateException("http_${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    /** The current month. */
    fun month(zone: String): Fetched? = parse(call("$BASE&period=month&zone=$zone", null))

    /** A date range, used to get next month a few days early. */
    fun range(zone: String, from: LocalDate, to: LocalDate): Fetched? =
        parse(call("$BASE&period=duration&zone=$zone", "datestart=$from&dateend=$to"))

    /** Place names around a position from OpenStreetMap: (specific names first, address lines). */
    fun reverse(lat: Double, lon: Double): Pair<List<String>, List<String>> {
        val o = JSONObject(call("https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=16&addressdetails=1&accept-language=ms&lat=$lat&lon=$lon", null))
        val a = o.optJSONObject("address") ?: return Pair(emptyList(), emptyList())
        val names = listOf("neighbourhood", "suburb", "quarter", "village", "town", "city_district", "city", "municipality", "county", "state_district")
            .mapNotNull { a.optString(it).ifBlank { null } }
        return Pair(names, listOf(o.optString("display_name")))
    }

    /** Zone for a GPS position (waktusolat.app maps coordinates to the JAKIM zone). */
    fun zoneAt(lat: Double, lon: Double): String? = try {
        JSONObject(call("https://api.waktusolat.app/zones/$lat/$lon", null)).optString("zone").ifBlank { null }
    } catch (e: Exception) { null }
}

object PrayerRepo {
    /**
     * Keeps about 7 days of times ahead. Returns true when the data on the phone is good for today.
     * Blocking: call from a background thread.
     */
    @Synchronized
    fun refresh(ctx: Context, force: Boolean): Boolean {
        val zone = Prefs.zone(ctx)
        var data = PrayerStore.load(ctx)
        if (data != null && data.zone != zone) data = null
        val today = LocalDate.now(MYT)
        val have = data?.days?.map { it.date }?.toSet() ?: emptySet()
        val need = force || data == null || today !in have || (1..6).any { today.plusDays(it.toLong()) !in have }
        if (!need) return true
        val merged = HashMap<LocalDate, Day>()
        data?.days?.forEach { if (!it.date.isBefore(today.minusDays(1))) merged[it.date] = it }
        var bearing = data?.bearing ?: Double.NaN
        var ok = false
        try {
            Net.month(zone)?.let { f ->
                f.days.forEach { merged[it.date] = it }
                if (!f.bearing.isNaN()) bearing = f.bearing
                ok = true
            }
        } catch (e: Exception) { /* offline: keep what we have */ }
        // next month, when the current one runs out within a week
        val last = merged.keys.maxOrNull()
        if (ok && (last == null || last.isBefore(today.plusDays(7)))) {
            try {
                val first = (last ?: today).plusDays(1)
                Net.range(zone, first, first.plusMonths(1).withDayOfMonth(1).minusDays(1))?.days?.forEach { merged[it.date] = it }
            } catch (e: Exception) { /* later */ }
        }
        if (merged.isNotEmpty()) {
            PrayerStore.save(ctx, PrayerData(zone, bearing, merged.values.toList()))
            if (ok) Prefs.setLastRefresh(ctx, System.currentTimeMillis())
        }
        return merged.containsKey(today)
    }
}
