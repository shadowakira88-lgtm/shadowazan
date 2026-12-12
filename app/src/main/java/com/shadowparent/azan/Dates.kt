package com.shadowparent.azan

import android.content.Context
import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.format.DateTimeFormatter
import java.util.Locale

object Dates {
    private val monthsMs = listOf(
        "Muharram", "Safar", "Rabiulawal", "Rabiulakhir", "Jamadilawal", "Jamadilakhir",
        "Rejab", "Syaaban", "Ramadan", "Syawal", "Zulkaedah", "Zulhijjah"
    )
    private val monthsEn = listOf(
        "Muharram", "Safar", "Rabi' al-awwal", "Rabi' al-thani", "Jumada al-awwal", "Jumada al-thani",
        "Rajab", "Sha'ban", "Ramadan", "Shawwal", "Dhu al-Qi'dah", "Dhu al-Hijjah"
    )

    fun gregorian(lang: String, d: LocalDate, short: Boolean = false): String =
        d.format(DateTimeFormatter.ofPattern(if (short) "EEE, d MMM yyyy" else "EEEE, d MMMM yyyy", Locale.forLanguageTag(lang)))

    /** "21 Jamadilakhir 1448H". JAKIM's own Hijri date (yyyy-mm-dd) is used when there is one, otherwise the Umm al-Qura calendar. */
    fun hijri(lang: String, day: Day?, date: LocalDate): String {
        var y = 0; var m = 0; var dd = 0
        val p = day?.hijri?.split("-")
        if (p != null && p.size == 3) {
            y = p[0].toIntOrNull() ?: 0; m = p[1].toIntOrNull() ?: 0; dd = p[2].toIntOrNull() ?: 0
        }
        if (y == 0 || m !in 1..12) {
            val h = HijrahDate.from(date)
            y = h.get(java.time.temporal.ChronoField.YEAR)
            m = h.get(java.time.temporal.ChronoField.MONTH_OF_YEAR)
            dd = h.get(java.time.temporal.ChronoField.DAY_OF_MONTH)
        }
        val names = if (lang == "en") monthsEn else monthsMs
        return "$dd ${names[m - 1]} ${y}H"
    }

    private fun h12(h: Int, m: Int): String {
        val hh = if (h % 12 == 0) 12 else h % 12
        return "%d:%02d %s".format(hh, m, if (h % 24 < 12) "AM" else "PM")
    }
    fun hmShort(sec: Int): String { val h = sec / 3600 % 24; return "%d:%02d".format(if (h % 12 == 0) 12 else h % 12, (sec % 3600) / 60) }
    fun hm(sec: Int): String = h12(sec / 3600 % 24, (sec % 3600) / 60)
    fun hm(ms: Long): String = java.time.Instant.ofEpochMilli(ms).atZone(MYT).let { h12(it.hour, it.minute) }

    fun prayerName(ctx: Context, p: Prayer, date: LocalDate): String =
        if (p == Prayer.DHUHR && date.dayOfWeek == java.time.DayOfWeek.FRIDAY) ctx.getString(R.string.p_jumaat) else ctx.getString(p.labelRes)
}

class NextPrayer(val prayer: Prayer, val timeMs: Long, val date: LocalDate)

/** The next time of the day after [now], looking at today and the days that follow. Null when there is no data. */
fun nextPrayer(ctx: Context, data: PrayerData?, now: Long): NextPrayer? {
    data ?: return null
    for (d in data.days.sortedBy { it.date }) {
        for (p in Prayer.entries) {
            if (p == Prayer.IMSAK && Prefs.mode(ctx, p) == Mode.OFF) continue
            val t = d.millis(p)
            if (t > now) return NextPrayer(p, t, d.date)
        }
    }
    return null
}

/** The latest time that has already passed (today or earlier). Null when there is no data. */
fun lastPrayer(ctx: Context, data: PrayerData?, now: Long): NextPrayer? {
    data ?: return null
    var best: NextPrayer? = null
    for (d in data.days.sortedBy { it.date }) {
        for (p in Prayer.entries) {
            if (p == Prayer.IMSAK && Prefs.mode(ctx, p) == Mode.OFF) continue
            val t = d.millis(p)
            if (t <= now) best = NextPrayer(p, t, d.date) else return best
        }
    }
    return best
}
