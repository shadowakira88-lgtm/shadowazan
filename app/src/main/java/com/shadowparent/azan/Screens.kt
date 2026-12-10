package com.shadowparent.azan

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

class AzanState(private val app: Context) {
    var data by mutableStateOf<PrayerData?>(null)
    var loading by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var zone by mutableStateOf(Prefs.zone(app))
    var zoneChosen by mutableStateOf(Prefs.zoneChosen(app))
    var place by mutableStateOf(Prefs.place(app))
    var showZone by mutableStateOf(false)
    val modes = mutableStateMapOf<Prayer, Mode>().apply { Prayer.entries.forEach { put(it, Prefs.mode(app, it)) } }

    fun reload() { data = PrayerStore.load(app)?.takeIf { it.zone == zone } }

    suspend fun refresh(force: Boolean) {
        loading = true
        failed = false
        val ok = withContext(Dispatchers.IO) { try { PrayerRepo.refresh(app, force) } catch (e: Exception) { false } }
        reload()
        failed = !ok
        Scheduler.scheduleAll(app)
        WidgetUi.updateAll(app)
        loading = false
    }

    suspend fun chooseZone(code: String, placeName: String? = null) {
        Prefs.setZone(app, code, placeName)
        zone = code
        place = placeName
        zoneChosen = true
        data = null
        refresh(true)
    }

    fun cycle(p: Prayer) {
        val m = (modes[p] ?: p.defaultMode).next()
        modes[p] = m
        Prefs.setMode(app, p, m)
        Scheduler.scheduleNext(app)
        WidgetUi.updateAll(app)
    }
}

@Composable
fun AzanRoot(onLanguageChanged: () -> Unit) {
    val ctx = LocalContext.current
    val st = remember { AzanState(ctx.applicationContext) }
    var tab by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        st.reload()
        st.refresh(false)
    }
    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Text("🕌") }, label = { Text(stringResource(R.string.tab_times)) })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Text("🧭") }, label = { Text(stringResource(R.string.tab_qibla)) })
                NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Text("⚙️") }, label = { Text(stringResource(R.string.tab_settings)) })
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> HomeScreen(st)
                1 -> QiblaScreen(st.data)
                else -> SettingsScreen(st, onLanguageChanged)
            }
        }
    }
    if (st.showZone) {
        val scope = rememberCoroutineScope()
        ZoneDialog(currentPlace = st.place, currentZone = st.zone, onDismiss = { st.showZone = false }) { p ->
            st.showZone = false
            scope.launch { st.chooseZone(p.code, p.label) }
        }
    }
}

private fun countdown(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60)
}

@Composable
fun HomeScreen(st: AzanState) {
    val ctx = LocalContext.current
    val lang = LocaleHelper.get(ctx)
    val scope = rememberCoroutineScope()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }

    val today = java.time.Instant.ofEpochMilli(now).atZone(MYT).toLocalDate()
    val data = st.data
    val day = data?.day(today)
    // reading the modes here makes the card follow a change of mode
    st.modes.size
    val next = nextPrayer(ctx, data, now)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        UpdateBanner()

        Column {
            Text(Dates.gregorian(lang, today), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(Dates.hijri(lang, day, today), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            Text("📍 " + (st.place ?: Zones.byCode(st.zone).label), style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.clickable { st.showZone = true })
        }

        if (!st.zoneChosen) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.choose_zone_hint))
                    Button(onClick = { st.showZone = true }) { Text(stringResource(R.string.choose_zone)) }
                }
            }
        }

        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F7B5F))
        ) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (next != null) {
                    Text(stringResource(R.string.next_prefix, Dates.prayerName(ctx, next.prayer, next.date)), color = Color.White.copy(alpha = 0.85f))
                    Text(Dates.hm(next.timeMs), color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Bold)
                    Text(countdown(next.timeMs - now), color = Color.White, fontSize = 22.sp)
                } else {
                    Text(
                        if (st.loading) stringResource(R.string.loading) else stringResource(R.string.no_data),
                        color = Color.White, textAlign = TextAlign.Center
                    )
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 4.dp)) {
                Prayer.entries.forEachIndexed { i, p ->
                    if (i > 0) HorizontalDivider()
                    val hot = next != null && next.prayer == p && next.date == today
                    val mode = st.modes[p] ?: p.defaultMode
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            Dates.prayerName(ctx, p, today), Modifier.weight(1f),
                            fontWeight = if (hot) FontWeight.Bold else FontWeight.Normal,
                            color = if (hot) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            if (day != null) Dates.hm(day.t[p.ordinal]) else "--:--", fontSize = 20.sp,
                            fontWeight = if (hot) FontWeight.Bold else FontWeight.Medium,
                            color = if (hot) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                        TextButton(onClick = { st.cycle(p) }) {
                            Text(
                                when (mode) { Mode.SOUND -> "🔊"; Mode.SILENT -> "🔔"; Mode.OFF -> "🚫" },
                                fontSize = 20.sp
                            )
                        }
                    }
                }
            }
        }
        Text(stringResource(R.string.mode_legend), style = MaterialTheme.typography.bodySmall)

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { scope.launch { st.refresh(true) } }, enabled = !st.loading) {
                Text("↻ " + stringResource(if (st.loading) R.string.refreshing else R.string.refresh))
            }
            val last = Prefs.lastRefresh(ctx)
            if (last > 0) Text(stringResource(R.string.widget_updated, Dates.hm(last)), style = MaterialTheme.typography.bodySmall)
        }
        if (st.failed) Text(stringResource(R.string.offline_note), color = Color(0xFFB26A00), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Picker(label: String, value: String, options: List<Pair<String, String>>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                Text(value, Modifier.weight(1f), textAlign = TextAlign.Start, maxLines = 2)
                Text("▾")
            }
            androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (k, text) ->
                    androidx.compose.material3.DropdownMenuItem(text = { Text(text) }, onClick = { open = false; onPick(k) })
                }
            }
        }
    }
}

@Composable
fun ZoneDialog(currentPlace: String?, currentZone: String, onDismiss: () -> Unit, onPick: (Place) -> Unit) {
    val ctx = LocalContext.current
    val all = remember { Places.all(ctx) }
    val states = remember { all.map { it.state }.distinct() }
    val start = remember { all.firstOrNull { it.label == currentPlace } ?: all.firstOrNull { it.code == currentZone } ?: all.first() }
    var state by remember { mutableStateOf(start.state) }
    var zone by remember { mutableStateOf(start.code) }
    var place by remember { mutableStateOf(start) }
    var q by remember { mutableStateOf("") }

    val zones = all.filter { it.state == state }.map { it.code }.distinct()
    val placesInZone = all.filter { it.state == state && it.code == zone }
    val results = remember(q) {
        val k = q.trim().lowercase()
        if (k.isEmpty()) emptyList() else all.filter { it.name.lowercase().contains(k) || it.code.lowercase().contains(k) || it.state.lowercase().contains(k) }.take(60)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            if (q.isBlank()) TextButton(onClick = { onPick(place) }) { Text(stringResource(R.string.choose_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.choose_zone)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(q, { q = it }, singleLine = true, label = { Text(stringResource(R.string.search)) }, modifier = Modifier.fillMaxWidth())
                if (q.isNotBlank()) {
                    results.forEach { p ->
                        Column(Modifier.fillMaxWidth().clickable { onPick(p) }.padding(vertical = 6.dp)) {
                            Text(p.name, fontWeight = FontWeight.SemiBold)
                            Text(p.state + " · " + p.code, style = MaterialTheme.typography.bodySmall)
                        }
                        HorizontalDivider()
                    }
                } else {
                    Picker(stringResource(R.string.state_label), state, states.map { it to it }) { s ->
                        state = s
                        val z = all.first { it.state == s }.code
                        zone = z
                        place = all.first { it.state == s && it.code == z }
                    }
                    Picker(
                        stringResource(R.string.zone_label), zone + " · " + Zones.byCode(zone).area,
                        zones.map { it to (it + " · " + Zones.byCode(it).area) }
                    ) { z ->
                        zone = z
                        place = all.first { it.state == state && it.code == z }
                    }
                    Picker(stringResource(R.string.place_label), place.name, placesInZone.map { it.name to it.name }) { n ->
                        place = placesInZone.first { it.name == n }
                    }
                }
            }
        }
    )
}

object ThemeState { var mode by mutableStateOf("auto") }

@Composable
fun SettingsScreen(st: AzanState, onLanguageChanged: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sound by remember { mutableStateOf(Prefs.soundUri(ctx)) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) { }
            Prefs.setSoundUri(ctx, uri.toString())
            sound = uri.toString()
        }
    }

    fun detect() {
        scope.launch {
            Toast.makeText(ctx, ctx.getString(R.string.gps_wait), Toast.LENGTH_SHORT).show()
            val d = Locate.detect(ctx)
            if (d == null) {
                Toast.makeText(ctx, ctx.getString(R.string.gps_none), Toast.LENGTH_LONG).show()
                return@launch
            }
            val p = d.place
            val zone = d.zone
            if (p != null) {
                st.chooseZone(p.code, p.label)
                Toast.makeText(ctx, ctx.getString(R.string.gps_found, p.label), Toast.LENGTH_LONG).show()
            } else if (zone != null && Zones.all.any { it.code == zone }) {
                st.chooseZone(zone, null)
                Toast.makeText(ctx, ctx.getString(R.string.gps_zone_only, zone), Toast.LENGTH_LONG).show()
            } else Toast.makeText(ctx, ctx.getString(R.string.gps_failed), Toast.LENGTH_LONG).show()
        }
    }
    val askLoc = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { detect() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.tab_settings), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.zone), fontWeight = FontWeight.Bold)
                Text((st.place ?: Zones.byCode(st.zone).label) + " (" + st.zone + ")")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { st.showZone = true }) { Text(stringResource(R.string.choose_zone)) }
                    OutlinedButton(onClick = {
                        if (Qibla.hasLocationPermission(ctx)) detect()
                        else askLoc.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                    }) { Text("📍 " + stringResource(R.string.use_gps)) }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.tune_title), fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.tune_hint), style = MaterialTheme.typography.bodySmall)
                var ver by remember { mutableIntStateOf(0) }
                Prayer.entries.forEach { p ->
                    val off = Prefs.offset(ctx, p).also { ver }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Dates.prayerName(ctx, p, java.time.LocalDate.of(2026, 1, 1)), Modifier.weight(1f))
                        fun set(v: Int) {
                            Prefs.setOffset(ctx, p, v); ver++
                            st.reload(); Scheduler.scheduleAll(ctx); WidgetUi.updateAll(ctx)
                        }
                        OutlinedButton(onClick = { set(off - 1) }) { Text("−") }
                        Text(
                            (if (off > 0) "+" else "") + off + " " + stringResource(R.string.minute_short),
                            Modifier.padding(horizontal = 8.dp), fontWeight = if (off != 0) FontWeight.Bold else FontWeight.Normal
                        )
                        OutlinedButton(onClick = { set(off + 1) }) { Text("+") }
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.sound), fontWeight = FontWeight.Bold)
                Text(
                    if (sound == null) stringResource(R.string.sound_default)
                    else stringResource(R.string.sound_file, Uri.parse(sound).lastPathSegment ?: "audio")
                )
                Text(stringResource(R.string.sound_hint), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { pick.launch(arrayOf("audio/*")) }) { Text(stringResource(R.string.sound_pick)) }
                    if (sound != null) OutlinedButton(onClick = { Prefs.setSoundUri(ctx, null); sound = null }) { Text(stringResource(R.string.sound_reset)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        try {
                            ContextCompat.startForegroundService(
                                ctx, Intent(ctx, AzanService::class.java).putExtra("p", Prayer.FAJR.key).putExtra("t", System.currentTimeMillis())
                            )
                        } catch (e: Exception) { }
                    }) { Text("▶ " + stringResource(R.string.sound_test)) }
                    OutlinedButton(onClick = {
                        ctx.startService(Intent(ctx, AzanService::class.java).setAction(AzanService.ACT_STOP))
                    }) { Text("⏹ " + stringResource(R.string.notif_stop)) }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.theme_title), fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("auto" to R.string.theme_auto, "light" to R.string.theme_light, "dark" to R.string.theme_dark).forEach { (k, r) ->
                        FilterChip(selected = ThemeState.mode == k, onClick = { ThemeState.mode = k; Prefs.setTheme(ctx, k) }, label = { Text(stringResource(r)) })
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.language), fontWeight = FontWeight.Bold)
                val cur = LocaleHelper.get(ctx)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = cur == "ms", onClick = { if (cur != "ms") { LocaleHelper.set(ctx, "ms"); onLanguageChanged() } }, label = { Text("Bahasa Melayu") })
                    FilterChip(selected = cur == "en", onClick = { if (cur != "en") { LocaleHelper.set(ctx, "en"); onLanguageChanged() } }, label = { Text("English") })
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.battery_title), fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.battery_hint), style = MaterialTheme.typography.bodySmall)
                val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
                val ignoring = pm.isIgnoringBatteryOptimizations(ctx.packageName)
                if (ignoring) Text("✅ " + stringResource(R.string.battery_ok), color = Color(0xFF2E9E5B))
                else Button(onClick = {
                    try {
                        ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName)))
                    } catch (e: Exception) {
                        try { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (e2: Exception) { }
                    }
                }) { Text(stringResource(R.string.battery_button)) }
            }
        }

        UpdateCard()
        Text(stringResource(R.string.data_source), style = MaterialTheme.typography.bodySmall)
    }
}
