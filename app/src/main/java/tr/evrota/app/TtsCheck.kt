package tr.evrota.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

/**
 * Sesli komut on kontrolu: telefonun ses motoru uygulama dilinde konusabiliyor mu? Konusamiyorsa
 * acilir pencere (ses paketini indir / Google ses motoru / sonra). Sesli komutlar aciksa uygulama
 * acilisinda ve her one donuste (paket indirilip gelinince pencere kendiliginden kapanir) kontrol edilir.
 */
object TtsCheck {
    const val GOOGLE_TTS = "com.google.android.tts"

    data class Problem(val engine: String?, val noEngine: Boolean)

    /** Sonuc ana is parciginda: null = sorun yok. */
    fun check(ctx: Context, done: (Problem?) -> Unit) {
        var t: TextToSpeech? = null
        t = TextToSpeech(ctx.applicationContext, TextToSpeech.OnInitListener init@{ st ->
            val tt = t ?: return@init
            val p = if (st != TextToSpeech.SUCCESS) Problem(null, true) else {
                val r = try { tt.isLanguageAvailable(tr.evrota.engine.I18n.locale()) } catch (e: Exception) { TextToSpeech.LANG_NOT_SUPPORTED }
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) Problem(tt.defaultEngine, false) else null
            }
            try { tt.shutdown() } catch (e: Exception) { }
            done(p)
        })
    }

    fun installed(ctx: Context, pkg: String) = try { ctx.packageManager.getPackageInfo(pkg, 0); true } catch (e: Exception) { false }

    fun engineLabel(ctx: Context, pkg: String?): String = pkg?.let {
        try { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(it, 0)).toString() } catch (e: Exception) { it }
    } ?: L("ses motoru")

    private fun start(ctx: Context, i: Intent): Boolean = try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }
        catch (e: ActivityNotFoundException) { false } catch (e: SecurityException) { false }

    /** Ses motorunun dil paketi indirme ekrani; olmazsa telefonun metin okuma ayarlari. */
    fun openInstall(ctx: Context, engine: String?) {
        val i = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply { engine?.let { setPackage(it) } }
        if (!start(ctx, i)) openSettings(ctx)
    }

    fun openSettings(ctx: Context) {
        if (!start(ctx, Intent("com.android.settings.TTS_SETTINGS"))) start(ctx, Intent(android.provider.Settings.ACTION_SETTINGS))
    }

    /** Google ses motoru: yoksa Play Store, varsa motor secimi icin metin okuma ayarlari. */
    fun openGoogle(ctx: Context) {
        if (installed(ctx, GOOGLE_TTS)) openSettings(ctx)
        else if (!start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$GOOGLE_TTS"))))
            start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$GOOGLE_TTS")))
    }
}

/** Uygulama kokunde: sesli komut aciksa kontrol et, sorun varsa pencere. */
@Composable
fun TtsProblemHost(state: AppState) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(state.voiceGuidance) {
        if (!state.voiceGuidance) { state.ttsProblem = null; return@LaunchedEffect }
        // Her one donuste yeniden: kullanici paketi indirip donunce pencere kapanir
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            TtsCheck.check(ctx) { p ->
                state.ttsProblem = p
                if (p == null) state.ttsDismissed = false
            }
        }
    }
    val p = state.ttsProblem ?: return
    if (state.ttsDismissed) return
    val engine = TtsCheck.engineLabel(ctx, p.engine)
    val google = p.engine == TtsCheck.GOOGLE_TTS
    AlertDialog(
        onDismissRequest = { state.ttsDismissed = true },
        icon = { Ico(R.drawable.ic_report, size = 28.dp) },
        title = { Text(L("Sesli komutlar çalışmayacak")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (p.noEngine) L("Telefonda çalışan bir metin okuma (ses) motoru bulunamadı. Yol tarifi ekranda görünür ama sesli komut duyulmaz.")
                    else L("Telefonun ses motoru ({0}) bu dilde konuşamıyor: ses paketi yüklü değil. Yol tarifi ekranda görünür ama sesli komut duyulmaz.", engine),
                    style = MaterialTheme.typography.bodyMedium)
                if (!p.noEngine) Button(onClick = { TtsCheck.openInstall(ctx, p.engine) }, modifier = Modifier.fillMaxWidth()) {
                    Text(L("Ses paketini indir"))
                }
                if (!google) OutlinedButton(onClick = { TtsCheck.openGoogle(ctx) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (TtsCheck.installed(ctx, TtsCheck.GOOGLE_TTS)) L("Google ses motorunu seç") else L("Google ses motorunu yükle"))
                }
                Text(L("İndirip uygulamaya dönünce bu pencere kendiliğinden kapanır. Google ses motoru Türkçeyi destekler; Samsung motorunda Türkçe paketi olmayabilir."),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { state.ttsDismissed = true }) { Text(L("Daha sonra")) } }
    )
}
