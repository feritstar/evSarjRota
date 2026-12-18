package tr.evrota.app

import android.app.Application
import android.content.Context
import java.util.Locale

/**
 * Uygulama sureci: dil her seyden once secilir (metinler, motor mesajlari, sesli komutlar).
 * Dil surec boyunca sabittir; Ayarlar'da degisince uygulama yeniden baslatilir.
 */
class RotaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        applyLanguage(this)
        NavTrace.init(this)
    }

    companion object {
        /** "system" (telefon Turkce ise Turkce, degilse Ingilizce), "tr" ya da "en". */
        fun languagePref(ctx: Context): String =
            ctx.getSharedPreferences("evrota", Context.MODE_PRIVATE).getString("lang", "system") ?: "system"

        fun resolve(pref: String): String = when (pref) {
            "tr", "en" -> pref
            else -> if (Locale.getDefault().language == "tr") "tr" else "en"
        }

        fun applyLanguage(ctx: Context) { tr.evrota.engine.I18n.setLang(resolve(languagePref(ctx))) }
    }
}
