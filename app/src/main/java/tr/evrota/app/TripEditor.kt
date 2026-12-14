package tr.evrota.app

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import kotlinx.coroutines.launch
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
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
            permMsg = L("Konum izni verilmedi. Başlangıç noktasını aramayla seçebilirsin.")
        }
    }

    SoftCard {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            PlaceRow(R.drawable.ic_trip_origin, L("Nereden"), if (state.originGps) L("Konumum") else state.origin?.label() ?: L("Nereden?")) {
                editing = "origin"
            }
            // Ara noktalar: tutamaktan surukleyerek siralama
            var dragIndex by remember { mutableStateOf(-1) }
            var dragOffset by remember { mutableStateOf(0f) }
            var rowH by remember { mutableStateOf(1f) }
            state.vias.forEachIndexed { i, v ->
                val handle = if (state.vias.size < 2) null else Modifier.pointerInput(state.vias.size) {
                    detectDragGestures(
                        onDragStart = { dragIndex = i; dragOffset = 0f },
                        onDragEnd = { dragIndex = -1; dragOffset = 0f },
                        onDragCancel = { dragIndex = -1; dragOffset = 0f }
                    ) { change, amount ->
                        change.consume()
                        if (dragIndex < 0) return@detectDragGestures
                        dragOffset += amount.y
                        val target = (dragIndex + Math.round(dragOffset / rowH)).coerceIn(0, state.vias.size - 1)
                        if (target != dragIndex) {
                            val l = state.vias.toMutableList()
                            val item = l.removeAt(dragIndex)
                            l.add(target, item)
                            state.vias = l
                            dragOffset -= (target - dragIndex) * rowH
                            dragIndex = target
                            state.result = null
                        }
                    }
                }
                Box(
                    Modifier.onSizeChanged { if (it.height > 0) rowH = it.height.toFloat() }
                        .zIndex(if (i == dragIndex) 1f else 0f)
                        .graphicsLayer { translationY = if (i == dragIndex) dragOffset else 0f }
                ) {
                    PlaceRow(R.drawable.ic_place, L("Ara nokta"), v.label(), dragHandle = handle, onRemove = {
                        state.vias = state.vias.toMutableList().also { it.removeAt(i) }
                        state.result = null
                    }) { editing = "via:${i}" }
                }
            }
            PlaceRow(R.drawable.ic_flag, L("Nereye"), state.destination?.label() ?: L("Nereye?")) { editing = "dest" }
            // Kullanicinin sectigi zorunlu sarj duraklari (Istasyon bul ekranindan)
            state.forcedStations.forEach { fs ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 2.dp)) {
                    Ico(R.drawable.ic_ev_station, size = 18.dp, tint = Brand.green)
                    Text(L("  Şarj durağı: {0}", fs.second), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), maxLines = 1)
                    IconButton(onClick = { state.forcedStations = state.forcedStations - fs; state.result = null }) {
                        Icon(Icons.Filled.Close, contentDescription = L("Kaldır"))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.vias.size < MAX_VIAS) TextButton(onClick = { editing = "via:new" }) { Text(L("+ Ara nokta")) }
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
                ) { Text(L("⇅ Yönü çevir")) }
            }
            permMsg?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Tone.danger) }
        }
    }

    editing?.let { e ->
        val title = when {
            e == "origin" -> L("Nereden?")
            e == "dest" -> L("Nereye?")
            else -> L("Ara nokta")
        }
        PlaceSearchDialog(
            title = title,
            allowGps = e == "origin",
            bias = searchBias(context, state),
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
private fun PlaceRow(icon: Int, label: String, value: String, dragHandle: Modifier? = null, onRemove: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp)
    ) {
        if (dragHandle != null) Ico(R.drawable.ic_drag, size = 22.dp, modifier = dragHandle, desc = L("Sürükle"))
        else Ico(icon, size = 20.dp, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, contentDescription = L("Kaldır")) }
        }
    }
}

/** Yer arama penceresi: yazmayi birakinca (0,6 sn) ve en az 3 harfle Photon'da arar. */
@Composable
fun PlaceSearchDialog(
    title: String,
    allowGps: Boolean,
    bias: Pair<Double, Double>? = null,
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
            // Konuma yakin sonuclar once (sehir ici firma/yer aramasi)
            results = withContext(Dispatchers.IO) { Geocoder.search(query, bias?.first, bias?.second) }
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
                if (r.isEmpty() && local.isEmpty()) error = L("Sonuç bulunamadı. Firma ise Google Haritalar'dan ‘Paylaş → Rota2Go’ ya da ‘Haritadan seç’i dene.")
            } catch (e: Exception) {
                error = L("Adres araması yapılamadı ({0}).", e.message ?: e.javaClass.simpleName)
            } finally { loading = false }
        }
    }
    var picking by remember { mutableStateOf(false) }
    var linkBusy by remember { mutableStateOf(false) }
    // Yapistirilan baglanti/koordinat (Google Haritalar baglantisi, geo:, "39.9, 32.8")
    val isLink = remember(query) { query.contains("http") || query.startsWith("geo:") ||
        Regex("""-?\d{1,2}\.\d{3,},\s*-?\d{1,3}\.\d{3,}""").containsMatchIn(query) }
    fun pickLink() {
        linkBusy = true; error = null
        scope.launch {
            val p = withContext(Dispatchers.IO) { try { SharedPlace.resolve(query) } catch (e: Exception) { null } }
            linkBusy = false
            if (p != null) onPick(p) else error = L("Bağlantıda konum bulunamadı.")
        }
    }
    if (picking) MapPickDialog(bias, onDismiss = { picking = false }) { p -> picking = false; onPick(p) }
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
                    label = { Text(L("Yer, ilçe ya da adres ara")) },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { searchAddress() }),
                    modifier = Modifier.fillMaxWidth()
                )
                if (query.trim().length >= 3) TextButton(onClick = { searchAddress() }) { Text(L("Adres / yer adı olarak ara")) }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Tone.danger) }
                if (linkBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    if (isLink) item { PlaceItem(L("Bağlantıdaki / yazılan konum"), L("Google Haritalar bağlantısı ya da koordinat")) { pickLink() } }
                    if (allowGps && query.isBlank()) {
                        item { PlaceItem(L("Mevcut konum"), L("GPS ile, planlarken alınır"), onGps) }
                    }
                    if (query.isBlank()) item { PlaceItem(L("Haritadan seç"), L("Haritayı kaydırıp noktayı seç")) { picking = true } }
                    if (query.isBlank() && recent.isNotEmpty()) {
                        item { Text(L("Son kullanılanlar"), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp)) }
                        items(recent) { p -> PlaceItem(p.name, p.detail) { onPick(p) } }
                    }
                    items(merged) { p -> PlaceItem(p.name, p.detail) { onPick(p) } }
                    if (query.trim().length >= 2 && merged.isEmpty() && !loading && error == null)
                        item { Text(L("Listede yoksa ‘Adres / yer adı olarak ara’ya dokun. Firma bulunamazsa: Google Haritalar'da bul, ‘Paylaş → Rota2Go’ ya da bağlantıyı buraya yapıştır; veya ‘Haritadan seç’."), style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp)) }
                    if (query.trim().length >= 2 && !isLink) item { PlaceItem(L("Haritadan seç"), L("Aradığın yer listede yoksa")) { picking = true } }
                }
                Text(L("Arama: yerel OSM dizini, Photon, Nominatim · © OpenStreetMap katkıcıları"), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text(L("Vazgeç")) }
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


/** Arama yakinligi: arac konumu, son bilinen konum ya da kalkis noktasi. */
fun searchBias(context: android.content.Context, state: AppState): Pair<Double, Double>? {
    val cl = Journey.carLat; val co = Journey.carLon
    if (cl != null && co != null) return cl to co
    if (hasLocationPermission(context)) try {
        val lm = context.getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager
        @Suppress("MissingPermission")
        val l = listOf(android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        if (l != null) return l.latitude to l.longitude
    } catch (e: Exception) { }
    return state.origin?.let { it.lat to it.lon }
}

/** Haritadan nokta secimi: harita ortasindaki isaret secilir; ad ters aramayla bulunur. */
@Composable
fun MapPickDialog(bias: Pair<Double, Double>?, onDismiss: () -> Unit, onPick: (Place) -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val ref = remember { arrayOfNulls<org.osmdroid.views.MapView>(1) }
    var busy by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.97f).fillMaxHeight(0.9f), shape = MaterialTheme.shapes.large) {
            Column {
                Text(L("Haritayı kaydır, işareti gideceğin yere getir"), style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold, modifier = Modifier.padding(14.dp))
                androidx.compose.foundation.layout.Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    androidx.compose.ui.viewinterop.AndroidView(modifier = Modifier.fillMaxSize(), factory = { ctx ->
                        org.osmdroid.views.MapView(ctx).apply {
                            setTileSource(org.osmdroid.tileprovider.tilesource.TileSourceFactory.MAPNIK)
                            tilesScaleFactor = mapTileScale(ctx)
                            setMultiTouchControls(true)
                            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
                            controller.setZoom(if (bias != null) 16.0 else 6.0)
                            controller.setCenter(org.osmdroid.util.GeoPoint(bias?.first ?: 39.0, bias?.second ?: 35.0))
                            ref[0] = this
                        }
                    })
                    // Ortadaki isaret (ucu tam merkezde)
                    Ico(R.drawable.ic_place, size = 40.dp, tint = Tone.danger, modifier = Modifier.padding(bottom = 40.dp))
                }
                Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = onDismiss) { Text(L("Vazgeç")) }
                    Spacer(Modifier.weight(1f))
                    Button(enabled = !busy, onClick = {
                        val c = ref[0]?.mapCenter ?: return@Button
                        busy = true
                        scope.launch {
                            val p = withContext(Dispatchers.IO) { Geocoder.reverse(c.latitude, c.longitude) }
                            busy = false
                            onPick(p ?: Place(L("Haritadan seçilen nokta"), SharedPlace.coordText(c.latitude, c.longitude), c.latitude, c.longitude))
                        }
                    }) { Text(if (busy) L("Adı bulunuyor…") else L("Bu noktayı seç")) }
                }
            }
        }
    }
}
