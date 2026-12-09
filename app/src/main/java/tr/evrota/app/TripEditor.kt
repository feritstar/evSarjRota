package tr.evrota.app

import kotlinx.coroutines.launch
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Yolculuk karti: nereden, ara noktalar (en fazla 3), nereye. */
@Composable
fun TripCard(state: AppState) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf<String?>(null) }
    var permMsg by remember { mutableStateOf<String?>(null) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) {
            state.originGps = true
            state.result = null
            permMsg = null
        } else {
            permMsg = "Konum izni verilmedi. Başlangıç noktasını aramayla seçebilirsin."
        }
    }

    SoftCard {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            PlaceRow(R.drawable.ic_trip_origin, "Nereden", if (state.originGps) "Konumum" else state.origin?.label() ?: "Seç") {
                editing = "origin"
            }
            state.vias.forEachIndexed { i, v ->
                PlaceRow(R.drawable.ic_place, "Ara nokta", v.label(), onRemove = {
                    state.vias = state.vias.toMutableList().also { it.removeAt(i) }
                    state.result = null
                }) { editing = "via:$i" }
            }
            PlaceRow(R.drawable.ic_flag, "Nereye", state.destination?.label() ?: "Seç") { editing = "dest" }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.vias.size < MAX_VIAS) TextButton(onClick = { editing = "via:new" }) { Text("+ Ara nokta") }
                if (!state.originGps) TextButton(
                    onClick = {
                        val o = state.origin
                        val d = state.destination
                        if (o != null && d != null) {
                            state.origin = d
                            state.destination = o
                            state.vias = state.vias.reversed()
                            state.result = null
                        }
                    }
                ) { Text("⇅ Yönü çevir") }
            }
            permMsg?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Tone.danger) }
        }
    }

    editing?.let { e ->
        val title = when {
            e == "origin" -> "Nereden?"
            e == "dest" -> "Nereye?"
            else -> "Ara nokta"
        }
        PlaceSearchDialog(
            title = title,
            allowGps = e == "origin",
            recent = state.recentPlaces,
            onDismiss = { editing = null },
            onGps = {
                editing = null
                if (hasLocationPermission(context)) {
                    state.originGps = true
                    state.result = null
                } else {
                    permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            },
            onPick = { p ->
                state.rememberPlace(p)
                when {
                    e == "origin" -> { state.originGps = false; state.origin = p }
                    e == "dest" -> state.destination = p
                    e == "via:new" -> state.vias = state.vias + p
                    else -> {
                        val i = e.removePrefix("via:").toIntOrNull()
                        if (i != null && i < state.vias.size) state.vias = state.vias.toMutableList().also { it[i] = p }
                    }
                }
                state.result = null
                editing = null
            }
        )
    }
}

@Composable
private fun PlaceRow(icon: Int, label: String, value: String, onRemove: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp)
    ) {
        Ico(icon, size = 20.dp, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, contentDescription = "Kaldır") }
        }
    }
}

/** Yer arama penceresi: yazmayi birakinca (0,6 sn) ve en az 3 harfle Photon'da arar. */
@Composable
fun PlaceSearchDialog(
    title: String,
    allowGps: Boolean,
    recent: List<Place>,
    onDismiss: () -> Unit,
    onGps: () -> Unit,
    onPick: (Place) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var indexReady by remember { mutableStateOf(PlaceIndex.ready()) }
    LaunchedEffect(Unit) { if (!indexReady) { withContext(Dispatchers.IO) { PlaceIndex.ensure(context) }; indexReady = PlaceIndex.ready() } }

    // 1) Yerel dizin: yazarken aninda (il, ilce, semt, koy)
    val local = remember(query, indexReady) { if (indexReady) PlaceIndex.search(query) else emptyList() }
    // 2) Photon: duraklamada; yanit vermezse sessizce gecilir
    LaunchedEffect(query) {
        error = null
        results = emptyList()
        if (query.trim().length < 3) { loading = false; return@LaunchedEffect }
        delay(700)
        loading = true
        try {
            results = withContext(Dispatchers.IO) { Geocoder.search(query) }
        } catch (e: Exception) {
            results = emptyList()
        } finally {
            loading = false
        }
    }
    // 3) Adres aramasi (Nominatim): yalnizca kullanici isteyince
    fun searchAddress() {
        if (query.trim().length < 3) return
        loading = true
        error = null
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { Geocoder.searchAddress(query) }
                results = r
                if (r.isEmpty() && local.isEmpty()) error = "Sonuç bulunamadı. İl/ilçe adıyla deneyebilirsin."
            } catch (e: Exception) {
                error = "Adres araması yapılamadı (${e.message ?: e.javaClass.simpleName})."
            } finally { loading = false }
        }
    }
    val merged = (local + results.filter { r -> local.none { l -> l.name.equals(r.name, true) &&
        tr.evrota.engine.Geo.distKm(l.lat, l.lon, r.lat, r.lon) < 3 } }).take(12)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.85f),
            shape = MaterialTheme.shapes.large
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Yer, ilçe ya da adres ara") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { searchAddress() }),
                    modifier = Modifier.fillMaxWidth()
                )
                if (query.trim().length >= 3) TextButton(onClick = { searchAddress() }) { Text("Adres / yer adı olarak ara") }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Tone.danger) }
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    if (allowGps && query.isBlank()) {
                        item { PlaceItem("Mevcut konum", "GPS ile, planlarken alınır", onGps) }
                    }
                    if (query.isBlank() && recent.isNotEmpty()) {
                        item { Text("Son kullanılanlar", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp)) }
                        items(recent) { p -> PlaceItem(p.name, p.detail) { onPick(p) } }
                    }
                    items(merged) { p -> PlaceItem(p.name, p.detail) { onPick(p) } }
                    if (query.trim().length >= 2 && merged.isEmpty() && !loading && error == null)
                        item { Text("Listede yoksa ‘Adres / yer adı olarak ara’ya dokun.", style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp)) }
                }
                Text("Arama: yerel OSM dizini, Photon, Nominatim · © OpenStreetMap katkıcıları", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Vazgeç") }
            }
        }
    }
}

@Composable
private fun PlaceItem(name: String, detail: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp)) {
        Text(name, fontWeight = FontWeight.Bold)
        if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall)
    }
    HorizontalDivider()
}
