package com.shadowparent.azan

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** A location listener that also works on older Android versions (no default methods there). */
class SimpleLoc(private val cb: (Location) -> Unit) : LocationListener {
    override fun onLocationChanged(location: Location) = cb(location)
    @Deprecated("old api")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
}

class Detected(val place: Place?, val zone: String?, val location: Location)

object Locate {
    /** A fresh GPS / network fix (up to 15 s), else the last known position. */
    @SuppressLint("MissingPermission")
    suspend fun fresh(ctx: Context): Location? {
        if (!Qibla.hasLocationPermission(ctx)) return null
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter {
            try { lm.isProviderEnabled(it) } catch (e: Exception) { false }
        }
        var l: SimpleLoc? = null
        val got = try {
            withTimeoutOrNull(15_000L) {
                suspendCancellableCoroutine<Location?> { cont ->
                    val listener = SimpleLoc { loc -> if (cont.isActive) cont.resumeWith(Result.success(loc)) }
                    l = listener
                    if (providers.isEmpty()) cont.resumeWith(Result.success(null))
                    providers.forEach {
                        try { lm.requestLocationUpdates(it, 0L, 0f, listener, Looper.getMainLooper()) } catch (e: Exception) { }
                    }
                }
            }
        } catch (e: Exception) { null }
        l?.let { try { lm.removeUpdates(it) } catch (e: Exception) { } }
        return got ?: Qibla.lastKnown(ctx)
    }

    private fun norm(s: String): String {
        var t = s.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9 ]"), " ")
        t = t.replace("tanjong", "tanjung").replace("sungei", "sungai").replace(Regex("\\bsg\\b"), "sungai")
        t = t.replace(Regex("^(daerah|mukim|bandar|pekan|kampung|kg|taman)\\s+"), "")
        return t.replace(Regex("\\s+"), " ").trim()
    }

    private fun pick(list: List<Place>, zoneHint: String?): Place {
        val st = zoneHint?.let { h -> Places.cache(h) }
        return list.firstOrNull { it.code == zoneHint } ?: list.firstOrNull { it.state == st } ?: list.first()
    }

    /** Match the names a geocoder gave (most specific first) against the place list. */
    fun match(ctx: Context, names: List<String>, lines: List<String>, zoneHint: String?): Place? {
        val places = Places.all(ctx)
        for (n in names) {
            val k = norm(n)
            if (k.isEmpty()) continue
            val c = places.filter { norm(it.name) == k }
            if (c.isNotEmpty()) return pick(c, zoneHint)
        }
        val text = " " + lines.joinToString(" ") { norm(it) } + " "
        val found = places.filter { val k = norm(it.name); k.length >= 4 && text.contains(" $k ") }
            .sortedByDescending { it.name.length }
        if (found.isNotEmpty()) return pick(found, zoneHint)
        return null
    }

    @Suppress("DEPRECATION")
    private fun geocode(ctx: Context, loc: Location): Pair<List<String>, List<String>> {
        if (!Geocoder.isPresent()) return Pair(emptyList(), emptyList())
        val list = try { Geocoder(ctx, Locale("ms", "MY")).getFromLocation(loc.latitude, loc.longitude, 5) } catch (e: Exception) { null }
            ?: return Pair(emptyList(), emptyList())
        val names = ArrayList<String>()
        val lines = ArrayList<String>()
        list.forEach { a ->
            listOf(a.subLocality, a.locality, a.subAdminArea).forEach { if (!it.isNullOrBlank()) names.add(it) }
            for (i in 0..a.maxAddressLineIndex) lines.add(a.getAddressLine(i))
        }
        return Pair(names, lines)
    }

    /** Find the town the phone is in and its JAKIM zone. */
    suspend fun detect(ctx: Context): Detected? {
        val loc = fresh(ctx) ?: return null
        val hint = withContext(Dispatchers.IO) { Net.zoneAt(loc.latitude, loc.longitude) }
        var (names, lines) = withContext(Dispatchers.IO) { geocode(ctx, loc) }
        var p = match(ctx, names, lines, hint)
        if (p == null) {
            val r = withContext(Dispatchers.IO) { try { Net.reverse(loc.latitude, loc.longitude) } catch (e: Exception) { Pair(emptyList<String>(), emptyList<String>()) } }
            p = match(ctx, r.first, r.second, hint)
        }
        return Detected(p, hint ?: p?.code, loc)
    }
}
