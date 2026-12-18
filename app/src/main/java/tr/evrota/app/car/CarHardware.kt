package tr.evrota.app.car

import android.os.Handler
import android.os.Looper
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.hardware.CarHardwareManager
import androidx.car.app.hardware.common.CarValue
import androidx.car.app.hardware.common.OnCarDataAvailableListener
import androidx.car.app.hardware.info.EnergyLevel
import androidx.car.app.hardware.info.Mileage
import androidx.car.app.hardware.info.Speed
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.ParkedOnlyOnClickListener
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import tr.evrota.app.AppState
import tr.evrota.app.CarData
import tr.evrota.app.L
import tr.evrota.app.R

/**
 * Aractan veri okuma (0.63): pil/menzil, hiz, kilometre. Izin verilmemis ya da arac paylasmiyorsa sessizce atlanir.
 * Car App API 3 gerekir; daha eski Android Auto surumlerinde hic baslamaz.
 */
class CarHardware(private val ctx: CarContext) {
    private val main = Handler(Looper.getMainLooper())
    private var running = false
    private val exec = ctx.mainExecutor

    private var firstSoc = true
    private val energy = OnCarDataAvailableListener<EnergyLevel> { d ->
        CarData.energyStatus = d.batteryPercent.status
        if (d.batteryPercent.status == CarValue.STATUS_SUCCESS) CarData.energyAtMs = System.currentTimeMillis()
        CarData.onEnergy(ctx, d.batteryPercent.num(), d.rangeRemainingMeters.num())
        // Ilk basarili okumada arac ekraninda onay: verinin geldigi surucuye de gorunsun
        if (firstSoc && CarData.socFresh()) {
            firstSoc = false
            runCatching { CarToast.makeText(ctx, L("Pil araçtan okunuyor: {0}", tr.evrota.app.pct(CarData.socPct)), CarToast.LENGTH_LONG).show() }
        }
    }
    private val speed = OnCarDataAvailableListener<Speed> { d ->
        CarData.speedStatus = d.rawSpeedMetersPerSecond.status
        val raw = d.rawSpeedMetersPerSecond.num()
        CarData.onSpeed(if (raw.isNaN()) raw else raw * 3.6)
    }
    private val mileage = OnCarDataAvailableListener<Mileage> { d ->
        CarData.mileageStatus = d.odometerMeters.status
        if (d.odometerMeters.status == CarValue.STATUS_SUCCESS) CarData.mileageAtMs = System.currentTimeMillis()
        CarData.onMileage(ctx, d.odometerMeters.num())
    }

    /** Baglantidan 60 sn sonra: izin var ama veri gelmiyorsa hem arac ekraninda hem telefonda uyar. */
    private val verify = Runnable {
        val state = AppState.get(ctx)
        if (state.carEnergy && hasEnergy && CarData.energyStatus != CarValue.STATUS_SUCCESS) {
            val why = if (CarData.energyStatus == CarValue.STATUS_UNIMPLEMENTED)
                L("Araç pil yüzdesini Android Auto'ya vermiyor. Şarjı plan ekranında pil simgesinden gir.")
            else L("Araçtan pil verisi gelmedi. Aracın ayarlarında Android Auto ya da telefonla veri paylaşımı seçeneği varsa açık olsun; telefonda Android Auto ve Rota2Go izinlerini kontrol et.")
            runCatching { CarToast.makeText(ctx, L("Araçtan pil verisi gelmiyor"), CarToast.LENGTH_LONG).show() }
            CarData.notifyPhone(ctx, 2, L("Araçtan pil verisi gelmiyor"), why)
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            CarData.deadReckonTick()
            if (running) main.postDelayed(this, 1_000)
        }
    }

    private var hasEnergy = false
    private var hasMotion = false

    fun start() {
        if (ctx.carAppApiLevel < 3) return
        val state = AppState.get(ctx)
        val info = try { ctx.getCarService(CarHardwareManager::class.java).carInfo } catch (e: Exception) { return }
        CarData.energyStatus = when { !state.carEnergy -> CarData.OFF; !CarData.granted(ctx, CarData.PERM_FUEL) -> CarData.NO_PERM; else -> CarData.energyStatus }
        CarData.speedStatus = when { !state.carSpeed -> CarData.OFF; !CarData.granted(ctx, CarData.PERM_SPEED) -> CarData.NO_PERM; else -> CarData.speedStatus }
        CarData.mileageStatus = when { !state.carSpeed -> CarData.OFF; !CarData.granted(ctx, CarData.PERM_MILEAGE) -> CarData.NO_PERM; else -> CarData.mileageStatus }
        if (state.carEnergy && CarData.granted(ctx, CarData.PERM_FUEL) && !hasEnergy) {
            runCatching { info.addEnergyLevelListener(exec, energy); hasEnergy = true; CarData.energyStatus = CarData.WAITING }
            main.removeCallbacks(verify); main.postDelayed(verify, 60_000)
        }
        if (state.carSpeed && !hasMotion) {
            if (CarData.granted(ctx, CarData.PERM_SPEED)) runCatching { info.addSpeedListener(exec, speed); hasMotion = true; CarData.speedStatus = CarData.WAITING }
            if (CarData.granted(ctx, CarData.PERM_MILEAGE)) runCatching { info.addMileageListener(exec, mileage); hasMotion = true; CarData.mileageStatus = CarData.WAITING }
        }
        CarData.connected = hasEnergy || hasMotion
        // Baglanti aninda eksik izin: telefonda da uyar (arac ekranindaki soruya ek olarak)
        val missing = CarData.missing(ctx, state)
        if (missing.isNotEmpty() && !warnedMissing) {
            warnedMissing = true
            CarData.notifyPhone(ctx, 1, L("Android Auto bağlandı: araç verisi izni eksik"),
                L("Pil yüzdesini araçtan okuyabilmek için izin gerekiyor. Araç dururken araç ekranındaki soruyu onayla ve telefonda açılan izin penceresinde İzin ver'e dokun. Dokunursan ayarlar açılır."))
        }
        if (hasMotion && !running) { running = true; main.post(tick) }
    }

    private var warnedMissing = false

    fun stop() {
        running = false
        main.removeCallbacks(tick)
        main.removeCallbacks(verify)
        val info = try { ctx.getCarService(CarHardwareManager::class.java).carInfo } catch (e: Exception) { null }
        if (hasEnergy) runCatching { info?.removeEnergyLevelListener(energy) }
        if (hasMotion) { runCatching { info?.removeSpeedListener(speed) }; runCatching { info?.removeMileageListener(mileage) } }
        hasEnergy = false; hasMotion = false
        CarData.connected = false
        CarData.energyStatus = CarData.OFF; CarData.speedStatus = CarData.OFF; CarData.mileageStatus = CarData.OFF
    }

    companion object {
        /** Bu oturumda "Simdi degil" denildi: tekrar sorulmaz. */
        @Volatile var declinedThisSession = false
    }
}

private fun CarValue<Float>.num(): Double {
    val v = value
    return if (status == CarValue.STATUS_SUCCESS && v != null) v.toDouble() else Double.NaN
}

/** Arac ekraninda izin sorusu; asil Android izin penceresi arac dururken telefonda acilir. */
class CarPermissionScreen(carContext: CarContext, private val perms: List<String>, private val onDone: () -> Unit) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val allow = Action.Builder()
            .setTitle(L("Telefonda izin ver"))
            .setOnClickListener(ParkedOnlyOnClickListener.create {
                carContext.requestPermissions(perms) { _, _ -> onDone(); screenManager.pop() }
                CarToast.makeText(carContext, L("İzin penceresi telefonunda açıldı"), CarToast.LENGTH_LONG).show()
            })
            .build()
        val later = Action.Builder()
            .setTitle(L("Şimdi değil"))
            .setOnClickListener { CarHardware.declinedThisSession = true; screenManager.pop() }
            .build()
        val energy = perms.contains(CarData.PERM_FUEL)
        return MessageTemplate.Builder(
            if (energy) L("İzni araç dururken telefonundan verirsin. Araç paylaşmıyorsa elle giriş aynen kalır.")
            else L("Hız ve kilometre, tünelde konumu tahmin etmek ve gerçek tüketimi ölçmek için. İzni araç dururken telefonundan verirsin."))
            .setTitle(if (energy) L("Pil yüzdesi araçtan okunsun mu?") else L("Hız ve kilometre araçtan okunsun mu?"))
            .setHeaderAction(Action.APP_ICON)
            .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_battery)).build())
            .addAction(allow)
            .addAction(later)
            .build()
    }
}
