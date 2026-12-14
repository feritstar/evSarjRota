package tr.evrota.app

import android.content.Context
import android.content.Intent
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject
import tr.evrota.engine.Guidance
import tr.evrota.engine.Navigator

/**
 * Yol tarifi kaydi: her yolculukta konumlar, alinan tarif, "rotadan cikti" anlari ve anonslar telefona yazilir
 * (satir basina bir JSON). Yalnizca telefonda kalir; kullanici Ayarlar'dan paylasirsa gider. Son 5 yolculuk tutulur.
 * Yanlis yonlendirmeyi bilgisayarda yeniden oynatip nedenini bulmak icin.
 */
object NavTrace {
    private const val KEEP = 5
    private var dir: File? = null
    private var file: File? = null
    private val io = Executors.newSingleThreadExecutor()
    private var appVersion = ""
    private var lastFixMs = 0L

    fun init(ctx: Context) {
        dir = File(ctx.filesDir, "navtrace").apply { mkdirs() }
        appVersion = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
    }

    fun files(): List<File> = dir?.listFiles { f -> f.name.endsWith(".jsonl") }?.sortedByDescending { it.name } ?: emptyList()

    fun start(name: String) {
        val d = dir ?: return
        val f = File(d, SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date()) + ".jsonl")
        file = f
        write(JSONObject().put("k", "start").put("name", name).put("app", appVersion)
            .put("android", android.os.Build.VERSION.RELEASE).put("model", android.os.Build.MODEL))
        io.execute { files().drop(KEEP).forEach { it.delete() } }
    }

    fun stop() { write(JSONObject().put("k", "stop")); file = null }

    /** Konum ve o andaki tarif durumu (en cok saniyede bir; ag konumu "net"). */
    fun fix(lat: Double, lon: Double, acc: Double, spd: Double, brg: Double, coarse: Boolean, st: Navigator.State?) {
        if (file == null) return
        val now = System.currentTimeMillis()
        if (now - lastFixMs < 900) return
        lastFixMs = now
        val o = JSONObject().put("k", "fix").put("la", r6(lat)).put("lo", r6(lon))
        if (!acc.isNaN()) o.put("acc", r1(acc))
        if (!spd.isNaN()) o.put("spd", r1(spd))
        if (!brg.isNaN()) o.put("brg", r1(brg))
        if (coarse) o.put("net", true)
        if (st != null) {
            o.put("along", r3(st.alongKm)).put("lat_m", r1(st.lateralM)).put("next", st.next).put("dnext", r1(st.distToNextM))
            if (st.offRoute) o.put("off", true)
        }
        write(o)
    }

    fun request(pts: List<DoubleArray>, bearing: Double, reason: String) {
        write(JSONObject().put("k", "req").put("why", reason).put("brg", if (bearing.isNaN()) JSONObject.NULL else r1(bearing))
            .put("pts", JSONArray().apply { pts.forEach { put(JSONArray().put(r6(it[0])).put(r6(it[1]))) } }))
    }

    fun route(g: Guidance) {
        val man = JSONArray()
        g.maneuvers.forEach { m ->
            man.put(JSONObject().put("km", r3(m.km)).put("type", m.type).put("street", m.street ?: "")
                .put("la", r6(m.lat)).put("lo", r6(m.lon)).put("txt", Guidance.phrase(m)))
        }
        write(JSONObject().put("k", "route").put("km", r3(g.totalKm)).put("min", r1(g.durationMin))
            .put("poly", tr.evrota.engine.SpeedLimits.request(g.pts).substringAfter("\"encoded_polyline\":\"").substringBefore("\""))
            .put("man", man))
    }

    fun event(kind: String, msg: String = "") { write(JSONObject().put("k", kind).put("msg", msg)) }

    fun speak(lines: List<String>) { if (lines.isNotEmpty()) write(JSONObject().put("k", "say").put("txt", JSONArray(lines))) }

    private fun write(o: JSONObject) {
        val f = file ?: return
        o.put("t", System.currentTimeMillis())
        val line = o.toString()
        io.execute { try { FileWriter(f, true).use { it.append(line).append('\n') } } catch (e: Exception) { } }
    }

    /** Son kaydi paylas (e-posta, WhatsApp, Drive…). */
    fun share(ctx: Context): Boolean {
        val f = files().firstOrNull() ?: return false
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Rota2Go yol tarifi kaydı ${f.nameWithoutExtension}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(i, L("Yol tarifi kaydını paylaş")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    private fun r6(v: Double) = if (v.isNaN()) 0.0 else Math.round(v * 1e6) / 1e6
    private fun r3(v: Double) = if (v.isNaN()) -1.0 else Math.round(v * 1e3) / 1e3
    private fun r1(v: Double) = if (v.isNaN()) -1.0 else Math.round(v * 10) / 10.0
}
