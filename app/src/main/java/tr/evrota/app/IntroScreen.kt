package tr.evrota.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Ilk acilis tanitimi (0.63): alti sayfa (son sayfa istege bagli arac verisi), sonra mevcut profil ekrani.
 * "Gec" her sayfadan profile atlar. Son sayfa Android'in konum penceresinden once nedenini anlatir.
 * Android Auto'da tanitim yok: ilk kurulum telefonda yapilir.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IntroScreen(state: AppState, onDone: () -> Unit) {
    val pages = 6
    val pager = rememberPagerState { pages }
    val scope = rememberCoroutineScope()
    // Konum izninden sonra arac verisi sayfasi; arac izinlerinden sonra profil
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        scope.launch { pager.animateScrollToPage(pages - 1) }
    }
    val carPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onDone() }
    val cs = MaterialTheme.colorScheme
    val page = pager.currentPage
    // Plan uyarisi 4. sayfada okundu: ayrica acilir pencere gosterilmez
    if (page >= 3) state.disclaimerSeen = true

    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).semantics { contentDescription = L("Adım {0} / {1}", page + 1, pages) },
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(pages) { i ->
                    Box(Modifier.height(6.dp).width(if (i == page) 22.dp else 6.dp).background(
                        if (i == page) cs.primary else cs.outlineVariant, RoundedCornerShape(50)))
                }
            }
            if (page < pages - 1) TextButton(onClick = onDone) { Text(L("Geç"), color = cs.onSurfaceVariant) }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { p ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)) {
                when (p) {
                    0 -> PageWelcome()
                    1 -> PagePlan()
                    2 -> PageMap()
                    3 -> PageRoad()
                    4 -> PageLocation()
                    else -> PageCarData(state)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (page > 0) OutlinedButton(onClick = { scope.launch { pager.animateScrollToPage(page - 1) } },
                modifier = Modifier.size(56.dp), shape = RoundedCornerShape(50),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                Text("←", style = MaterialTheme.typography.titleLarge)
            }
            val label = when (page) { 0 -> L("Başlayalım"); 4 -> L("İzin ver, devam et"); pages - 1 -> L("Seçtiklerime izin ver"); else -> L("Devam") }
            GradientButton(label, onClick = {
                when (page) {
                    4 -> perm.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
                    pages - 1 -> {
                        val want = CarData.wanted(state)
                        if (want.isEmpty()) onDone() else carPerm.launch(want.toTypedArray())
                    }
                    else -> scope.launch { pager.animateScrollToPage(page + 1) }
                }
            }, modifier = Modifier.weight(1f), height = 56.dp)
        }
        if (page == 4) TextButton(onClick = { scope.launch { pager.animateScrollToPage(pages - 1) } },
            modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
            Text(L("Şimdi değil, adresi elle yazarım"), color = cs.onSurfaceVariant)
        }
        if (page == pages - 1) TextButton(onClick = { state.carEnergy = false; state.carSpeed = false; onDone() },
            modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
            Text(L("Android Auto kullanmıyorum"), color = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Panel(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(modifier.fillMaxWidth().background(cs.surfaceContainer, RoundedCornerShape(20.dp))
        .border(1.dp, cs.outlineVariant, RoundedCornerShape(20.dp))) { content() }
}

@Composable
private fun Feature(@DrawableRes icon: Int, title: String, sub: String) {
    val cs = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(44.dp).background(cs.surfaceContainerHighest, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Ico(icon, tint = cs.primary, size = 22.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun PageWelcome() {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Ico(R.drawable.ic_bolt, tint = cs.primary, size = 26.dp)
        Text("Rota2Go", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
    Panel(Modifier.height(260.dp)) {
        val line = cs.outlineVariant; val acc = cs.primary; val stop = Color(PIN_SAME); val bg = cs.surface
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = L("İki şarj duraklı örnek rota") }) {
            val w = size.width; val h = size.height
            fun pt(x: Float, y: Float) = Offset(w * x, h * y)
            val path = Path().apply {
                moveTo(w * .12f, h * .2f)
                cubicTo(w * .35f, h * .23f, w * .32f, h * .5f, w * .49f, h * .57f)
                cubicTo(w * .66f, h * .64f, w * .78f, h * .75f, w * .87f, h * .85f)
            }
            drawPath(path, line, style = Stroke(w * .04f, cap = StrokeCap.Round))
            drawPath(path, acc, style = Stroke(w * .015f, cap = StrokeCap.Round))
            drawCircle(bg, w * .026f, pt(.12f, .2f)); drawCircle(acc, w * .026f, pt(.12f, .2f), style = Stroke(w * .012f))
            drawCircle(acc, w * .032f, pt(.87f, .85f))
            drawCircle(stop, w * .04f, pt(.38f, .4f)); drawCircle(stop, w * .04f, pt(.68f, .69f))
        }
        Text(L("Örnek: %20 → %80 · 24 dk"), Modifier.align(Alignment.TopEnd).padding(14.dp)
            .background(cs.surfaceContainerHighest, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge)
    }
    Title(L("Şarjı düşünme, yola odaklan"))
    Body(L("Rota2Go aracına, pil durumuna ve yola göre nerede, ne kadar şarj edeceğini önceden planlar. Lisanslı tüm işletmecilerin istasyonları EPDK verisiyle haritada."))
}

@Composable
private fun PagePlan() {
    Title(L("Planı dört şeye bakarak yapar"))
    Panel {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Feature(R.drawable.ic_battery, L("Aracın ve pilin"), L("Model, batarya ve soket tipine göre tüketim. Şarj oranını pil simgesini kaydırarak girersin."))
            Feature(R.drawable.ic_mountain, L("Yol, rakım ve ücretli kesimler"), L("Yokuşlar, otoyol hızı ve köprü-otoyol geçişleri hesaba katılır."))
            Feature(R.drawable.ic_thermo, L("Yolculuk günü hava"), L("Soğuk ve sıcak menzili değiştirir; tahmin varsa geçiş saatlerine göre kullanılır."))
            Feature(R.drawable.ic_battery_charging, L("Varışta güvenli pay"), L("Her durağa ve varışa senin seçtiğin yedek şarjla ulaşacak şekilde planlanır."))
        }
    }
}

@Composable
private fun PageMap() {
    val cs = MaterialTheme.colorScheme
    Title(L("Hangi istasyon senin tarafında?"))
    Panel(Modifier.height(140.dp)) {
        val road = cs.outlineVariant; val acc = cs.primary; val ring = cs.surface
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            val path = Path().apply { moveTo(-10f, h * .63f); cubicTo(w * .26f, h * .53f, w * .58f, h * .4f, w + 10f, h * .27f) }
            drawPath(path, road, style = Stroke(h * .15f))
            drawPath(path, acc, style = Stroke(h * .03f))
            listOf(Triple(.32f, .7f, PIN_SAME), Triple(.6f, .29f, PIN_OPPOSITE), Triple(.78f, .48f, PIN_SAME), Triple(.17f, .27f, PIN_OFF)).forEach {
                drawCircle(ring, h * .085f, Offset(w * it.first, h * it.second))
                drawCircle(Color(it.third), h * .062f, Offset(w * it.first, h * it.second))
            }
        }
    }
    Panel {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            PinRow(Color(PIN_SAME), false, L("Gittiğin yönde"), L("Yoldan çıkmadan girebileceğin istasyon"))
            PinRow(Color(PIN_OPPOSITE), false, L("Karşı yönde"), L("Ulaşmak için dönüş gerekir; plana alınmaz"))
            PinRow(Color(PIN_OFF), false, L("Yoldan uzakta"), L("5 km içinde ama otoyol dışında"))
            PinRow(Color(PIN_SAME), true, L("Halka"), L("Planlı rotada durak olmayan koridor istasyonu"))
        }
    }
}

@Composable
private fun PinRow(color: Color, hollow: Boolean, title: String, sub: String) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.heightIn(min = 52.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(28.dp).background(if (hollow) cs.surfaceContainer else color, CircleShape).border(4.dp, color, CircleShape))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun PageRoad() {
    Title(L("Yolda da yanında"))
    Panel {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Feature(R.drawable.ic_car, L("Android Auto"), L("Telefonu bağla; duraklar, istasyon listesi ve yol tarifi araç ekranında."))
            Feature(R.drawable.ic_navigate, L("Sesli yönlendirme"), L("Dönüşler ve yaklaşan şarj durağı sesle bildirilir."))
            Feature(R.drawable.ic_alt_route, L("Durağı kaçırırsan"), L("Plan bulunduğun yerden yeniden kurulur; menzilinde kalan istasyonlar gösterilir."))
            Feature(R.drawable.ic_shield, L("Plan bir tahmindir"), L("İstasyonun o an çalışıp çalışmadığı bilinmez. Yola çıkmadan ve her durakta operatör uygulamasından kontrol et."))
        }
    }
}

@Composable
private fun PageLocation() {
    val cs = MaterialTheme.colorScheme
    Panel(Modifier.height(180.dp)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Ico(R.drawable.ic_my_location, tint = cs.primary, size = 96.dp) }
    }
    Title(L("Konumunu kullanmamız gerekiyor"))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(
            L("Başlangıç noktanı ve yolda nerede olduğunu bulmak için"),
            L("Yol tarifi sırasında, ekran kapalıyken de (bildirimde görünür)"),
            L("Hesap açman gerekmez; konum yalnız rota ve yol tarifi için kullanılır"),
        ).forEach {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("✓", color = Tone.success, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
                Text(it, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun PageCarData(state: AppState) {
    val cs = MaterialTheme.colorScheme
    Panel(Modifier.height(110.dp)) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            Ico(R.drawable.ic_share, tint = cs.onSurface, size = 40.dp)
            Text("→", color = cs.primary, style = MaterialTheme.typography.headlineMedium)
            Ico(R.drawable.ic_car, tint = cs.onSurface, size = 52.dp)
        }
    }
    Title(L("Pili araçtan okuyalım mı?"))
    Panel {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CarToggle(state.carEnergy, { state.carEnergy = it }, L("Pil yüzdesi ve kalan menzil"),
                L("Şarjı elle girmen gerekmez; plan yolda gerçek pile göre kendini düzeltir."), L("Önerilen · Araç enerji verisi izni"))
            androidx.compose.material3.HorizontalDivider(color = cs.outlineVariant)
            CarToggle(state.carSpeed, { state.carSpeed = it }, L("Hız ve kilometre sayacı"),
                L("Tünelde GPS kesilince konumu tahmin eder, gerçek tüketimi (kWh/100 km) ölçer."), L("İki izin: araç hızı, kilometre"))
        }
    }
    Text(L("Her araç bu veriyi paylaşmaz; paylaşmazsa uygulama bugünkü gibi elle girişle çalışır. Veri yalnız Android Auto bağlıyken okunur, telefonda kalır. Ayarlar › Araç verisi'nden istediğin an kapatırsın."),
        style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
}

@Composable
private fun CarToggle(on: Boolean, set: (Boolean) -> Unit, title: String, sub: String, tag: String) {
    val cs = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            Text(tag, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
        androidx.compose.material3.Switch(checked = on, onCheckedChange = set)
    }
}
