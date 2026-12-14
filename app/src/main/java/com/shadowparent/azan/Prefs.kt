package com.shadowparent.azan

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** What happens when a prayer time comes: azan sound + notification, notification only (silent), or nothing. */
enum class Mode { SOUND, SILENT, OFF;
    fun next(): Mode = when (this) { SOUND -> SILENT; SILENT -> OFF; OFF -> SOUND }
}

enum class Prayer(val key: String, val labelRes: Int) {
    IMSAK("imsak", R.string.p_imsak),
    FAJR("fajr", R.string.p_fajr),
    SYURUK("syuruk", R.string.p_syuruk),
    DHUHR("dhuhr", R.string.p_dhuhr),
    ASR("asr", R.string.p_asr),
    MAGHRIB("maghrib", R.string.p_maghrib),
    ISHA("isha", R.string.p_isha);

    val defaultMode: Mode get() = when (this) {
        IMSAK -> Mode.OFF
        SYURUK -> Mode.SILENT
        else -> Mode.SOUND
    }

    companion object {
        fun fromKey(k: String?): Prayer? = entries.firstOrNull { it.key == k }
    }
}

object Prefs {
    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("azan_prefs", Context.MODE_PRIVATE)

    fun zone(ctx: Context): String = sp(ctx).getString("zone", null) ?: Zones.DEFAULT
    fun zoneChosen(ctx: Context): Boolean = sp(ctx).getString("zone", null) != null
    fun setZone(ctx: Context, code: String, place: String? = null) {
        sp(ctx).edit().putString("zone", code).putString("place", place).apply()
    }
    /** "Sungkai, Perak": the town chosen by the user (null when only a zone was chosen). */
    fun place(ctx: Context): String? = sp(ctx).getString("place", null)

    /** Update the place from GPS when the app opens and on Refresh (default on). */
    fun autoLocation(ctx: Context): Boolean = sp(ctx).getBoolean("auto_loc", true)
    fun setAutoLocation(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("auto_loc", v).apply() }
    fun locAsked(ctx: Context): Boolean = sp(ctx).getBoolean("loc_asked", false)
    fun setLocAsked(ctx: Context) { sp(ctx).edit().putBoolean("loc_asked", true).apply() }

    /** "auto" (follow the phone), "light" or "dark". */
    fun theme(ctx: Context): String = sp(ctx).getString("theme", null) ?: "auto"
    fun setTheme(ctx: Context, v: String) { sp(ctx).edit().putString("theme", v).apply() }

    fun mode(ctx: Context, p: Prayer): Mode =
        try { Mode.valueOf(sp(ctx).getString("mode_" + p.key, null) ?: p.defaultMode.name) } catch (e: Exception) { p.defaultMode }

    fun setMode(ctx: Context, p: Prayer, m: Mode) { sp(ctx).edit().putString("mode_" + p.key, m.name).apply() }

    /** A chosen azan audio file (content uri), or null = the phone's default alarm tone. */
    fun soundUri(ctx: Context): String? = sp(ctx).getString("sound", null)
    fun setSoundUri(ctx: Context, uri: String?) { sp(ctx).edit().putString("sound", uri).apply() }

    /** Fine-tune in minutes per prayer (to match the mosque or another app for your exact place). */
    fun offset(ctx: Context, p: Prayer): Int = sp(ctx).getInt("off_" + p.key, 0)
    fun setOffset(ctx: Context, p: Prayer, m: Int) { sp(ctx).edit().putInt("off_" + p.key, m.coerceIn(-10, 10)).apply() }

    /** Compass correction in degrees, set by the user when the phone sensor reads off. */
    fun qiblaOffset(ctx: Context): Int = sp(ctx).getInt("qibla_off", 0)
    fun setQiblaOffset(ctx: Context, d: Int) { sp(ctx).edit().putInt("qibla_off", d.coerceIn(-90, 90)).apply() }

    fun lastFired(ctx: Context): Long = sp(ctx).getLong("fired", 0L)
    fun setLastFired(ctx: Context, t: Long) { sp(ctx).edit().putLong("fired", t).apply() }

    fun lastRefresh(ctx: Context): Long = sp(ctx).getLong("refreshed", 0L)
    fun setLastRefresh(ctx: Context, t: Long) { sp(ctx).edit().putLong("refreshed", t).apply() }
}

/** In-app language: Bahasa Melayu (default) or English. */
object LocaleHelper {
    fun get(ctx: Context): String =
        ctx.getSharedPreferences("azan_lang", Context.MODE_PRIVATE).getString("lang", "ms") ?: "ms"

    fun set(ctx: Context, lang: String) {
        ctx.getSharedPreferences("azan_lang", Context.MODE_PRIVATE).edit().putString("lang", lang).apply()
    }

    fun wrap(base: Context): Context {
        val locale = Locale.forLanguageTag(get(base))
        Locale.setDefault(locale)
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(locale)
        return base.createConfigurationContext(cfg)
    }
}
