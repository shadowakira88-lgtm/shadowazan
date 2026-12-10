package com.shadowparent.azan

import android.content.Context
import org.json.JSONArray

/** One place name (town or area) and the JAKIM zone it belongs to. */
data class Place(val name: String, val state: String, val code: String) {
    val label: String get() = "$name, $state"
}

object Places {
    private var cache: List<Place>? = null

    /** State name of a zone code (for tie-breaks). */
    fun cache(code: String): String? = cache?.firstOrNull { it.code == code }?.state

    @Synchronized
    fun all(ctx: Context): List<Place> {
        cache?.let { return it }
        val list = ArrayList<Place>()
        try {
            val txt = ctx.applicationContext.assets.open("localities.json").bufferedReader().use { it.readText() }
            val a = JSONArray(txt)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                list.add(Place(o.getString("n"), o.getString("s"), o.getString("c")))
            }
        } catch (e: Exception) { /* fall back to the zone list below */ }
        // every JAKIM zone stays reachable, even if no place name points to it
        val have = list.map { it.code }.toSet()
        Zones.all.filter { it.code !in have }.forEach { list.add(Place(it.area, it.state, it.code)) }
        cache = list
        return list
    }
}

/** Text for the chosen place, or the zone when only a zone is known. */
fun placeLabel(ctx: Context): String = Prefs.place(ctx) ?: Zones.byCode(Prefs.zone(ctx)).label
