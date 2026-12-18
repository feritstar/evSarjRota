package tr.evrota.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Cokme kaydi: ucuncu taraf sunucu yok. Yakalanmayan hata telefona dosya olarak yazilir (son 5 kayit saklanir).
 * 0.69: kayit kullanici silmedikce durur; "Telefona kaydet" Indirilenler klasorune yazar (sohbete/e-postaya eklenebilir),
 * "Paylas" metni de ekler (dosya kabul etmeyen uygulamalar icin). Ayarlar'dan da erisilir.
 * Dosyada konum, ad ya da arac bilgisi yoktur: yalniz hata yigini, surum ve cihaz modeli.
 */
object CrashLog {
    private const val KEEP = 5
    private fun dir(ctx: Context) = File(ctx.filesDir, "crash").apply { mkdirs() }
    private fun marker(ctx: Context) = File(dir(ctx), ".yeni")

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                val v = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull()
                val now = java.util.Date()
                val name = "rota2go-cokme-" + java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(now) + ".txt"
                File(dir(app), name).writeText(buildString {
                    append("Rota2Go ").append(v).append('\n')
                    append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
                    append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
                    append("Zaman: ").append(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(now)).append('\n')
                    append("İş parçacığı: ").append(t.name).append("\n\n")
                    append(sw.toString().take(60_000))
                })
                marker(app).writeText(name)
                files(app).drop(KEEP).forEach { it.delete() }
            } catch (_: Throwable) { }
            prev?.uncaughtException(t, e)
        }
    }

    /** Kayitlar, en yenisi once. */
    fun files(ctx: Context): List<File> =
        dir(ctx).listFiles { f -> f.name.startsWith("rota2go-cokme-") }?.sortedByDescending { it.name } ?: emptyList()

    fun latest(ctx: Context): File? = files(ctx).firstOrNull()

    /** Onceki oturum coktu ve henuz sorulmadi. */
    fun pending(ctx: Context): Boolean = marker(ctx).exists() && latest(ctx) != null
    fun seen(ctx: Context) { marker(ctx).delete() }
    fun deleteAll(ctx: Context) { files(ctx).forEach { it.delete() }; seen(ctx) }

    /** Indirilenler klasorune yazar (Android 10+). Eski surumlerde null: dosya secici kullanilir. */
    fun saveToDownloads(ctx: Context, f: File): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, f.name)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(f.readBytes()) } ?: return false
            true
        } catch (e: Exception) { false }
    }

    fun writeTo(ctx: Context, f: File, uri: android.net.Uri): Boolean = try {
        ctx.contentResolver.openOutputStream(uri)?.use { it.write(f.readBytes()) } != null
    } catch (e: Exception) { false }

    fun share(ctx: Context, f: File) {
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
            val i = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                // Dosya eki almayan uygulamalar icin metnin kendisi de
                putExtra(Intent.EXTRA_TEXT, f.readText().take(50_000))
                putExtra(Intent.EXTRA_SUBJECT, "Rota2Go çökme kaydı")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(i, L("Çökme kaydını paylaş")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Toast.makeText(ctx, L("Paylaşılamadı; Telefona kaydet'i dene."), Toast.LENGTH_LONG).show()
        }
    }
}

/** Kaydet: Android 10+ dogrudan Indirilenler, eski surumlerde dosya secici. */
@Composable
private fun rememberSaver(onDone: () -> Unit = {}): (File) -> Unit {
    val ctx = LocalContext.current
    var pendingFile by remember { mutableStateOf<File?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val f = pendingFile
        if (uri != null && f != null) {
            Toast.makeText(ctx, if (CrashLog.writeTo(ctx, f, uri)) L("Kaydedildi") else L("Kaydedilemedi"), Toast.LENGTH_LONG).show()
            onDone()
        }
    }
    return { f ->
        if (CrashLog.saveToDownloads(ctx, f)) {
            Toast.makeText(ctx, L("İndirilenler klasörüne kaydedildi: {0}", f.name), Toast.LENGTH_LONG).show()
            onDone()
        } else { pendingFile = f; picker.launch(f.name) }
    }
}

/** Onceki oturum coktuyse bir kez sorar; kullanici onaylamadan hicbir sey gonderilmez, kayit silinmez. */
@Composable
fun CrashPrompt() {
    val ctx = LocalContext.current
    var show by remember { mutableStateOf(CrashLog.pending(ctx)) }
    val save = rememberSaver()
    if (!show) return
    val f = CrashLog.latest(ctx) ?: return
    val close = { CrashLog.seen(ctx); show = false }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(L("Uygulama geçen sefer kapandı")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(L("Hatanın kaydı telefonunda duruyor. Konum, ad ya da araç bilgisi içermez. Telefona kaydedip istediğin yere ekleyebilir ya da paylaşabilirsin. Kayıt Ayarlar › Çökme kayıtları'nda da durur."))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { save(f) }) { Text(L("Telefona kaydet")) }
                    OutlinedButton(onClick = { CrashLog.share(ctx, f) }) { Text(L("Paylaş")) }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(L("Kapat")) } },
    )
}

/** Ayarlar › Cokme kayitlari. */
@Composable
fun CrashSettings() {
    val ctx = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val save = rememberSaver()
    @Suppress("UNUSED_EXPRESSION") refresh
    val list = CrashLog.files(ctx)
    SectionTitle(L("Çökme kayıtları"))
    if (list.isEmpty()) {
        Text(L("Kayıt yok."), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val f = list.first()
    Text(L("{0} kayıt · son: {1}", list.size, f.name.removePrefix("rota2go-cokme-").removeSuffix(".txt")),
        style = MaterialTheme.typography.bodyMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { save(f) }) { Text(L("Telefona kaydet")) }
        OutlinedButton(onClick = { CrashLog.share(ctx, f) }) { Text(L("Paylaş")) }
        TextButton(onClick = { CrashLog.deleteAll(ctx); refresh++ }) { Text(L("Hepsini sil")) }
    }
}
