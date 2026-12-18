package tr.evrota.app

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Cokme kaydi (0.62): ucuncu taraf sunucu yok. Yakalanmayan hata telefona bir dosya olarak yazilir;
 * sonraki acilista kullaniciya sorulur, isterse paylasim menusuyle (e-posta, WhatsApp…) kendisi gonderir.
 * Dosyada konum, ad ya da arac bilgisi yoktur: yalniz hata yigini, surum ve cihaz modeli.
 */
object CrashLog {
    private fun dir(ctx: Context) = File(ctx.filesDir, "crash").apply { mkdirs() }
    private fun file(ctx: Context) = File(dir(ctx), "son-cokme.txt")

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                val v = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull()
                file(app).writeText(buildString {
                    append("Rota2Go ").append(v).append('\n')
                    append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
                    append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
                    append("Zaman: ").append(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())).append('\n')
                    append("İş parçacığı: ").append(t.name).append("\n\n")
                    append(sw.toString().take(60_000))
                })
            } catch (_: Throwable) { }
            prev?.uncaughtException(t, e)
        }
    }

    fun pending(ctx: Context): Boolean = file(ctx).exists()
    fun discard(ctx: Context) { file(ctx).delete() }

    fun share(ctx: Context) {
        val f = file(ctx)
        if (!f.exists()) return
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Rota2Go çökme kaydı")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(i, L("Çökme kaydını paylaş")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Onceki oturum coktuyse bir kez sorar; kullanici onaylamadan hicbir sey gonderilmez. */
@Composable
fun CrashPrompt() {
    val ctx = LocalContext.current
    var show by remember { mutableStateOf(CrashLog.pending(ctx)) }
    if (!show) return
    AlertDialog(
        onDismissRequest = { show = false },
        title = { Text(L("Uygulama geçen sefer kapandı")) },
        text = { Text(L("Hatanın kaydı telefonunda duruyor. Konum, ad ya da araç bilgisi içermez. Geliştiriciye göndermek ister misin? Paylaşım menüsünden e-posta ya da mesajla sen gönderirsin.")) },
        confirmButton = { TextButton(onClick = { CrashLog.share(ctx); CrashLog.discard(ctx); show = false }) { Text(L("Gönder")) } },
        dismissButton = { TextButton(onClick = { CrashLog.discard(ctx); show = false }) { Text(L("Silme, geç")) } },
    )
}
