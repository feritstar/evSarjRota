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

    private val energy = OnCarDataAvailableListener<EnergyLevel> { d ->
        CarData.onEnergy(ctx, d.batteryPercent.num(), d.rangeRemainingMeters.num())
    }
    private val speed = OnCarDataAvailableListener<Speed> { d ->
        val raw = d.rawSpeedMetersPerSecond.num()
        CarData.onSpeed(if (raw.isNaN()) raw else raw * 3.6)
    }
    private val mileage = OnCarDataAvailableListener<Mileage> { d -> CarData.onMileage(ctx, d.odometerMeters.num()) }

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
        if (state.carEnergy && CarData.granted(ctx, CarData.PERM_FUEL) && !hasEnergy) {
            runCatching { info.addEnergyLevelListener(exec, energy); hasEnergy = true }
        }
        if (state.carSpeed && !hasMotion) {
            if (CarData.granted(ctx, CarData.PERM_SPEED)) runCatching { info.addSpeedListener(exec, speed); hasMotion = true }
            if (CarData.granted(ctx, CarData.PERM_MILEAGE)) runCatching { info.addMileageListener(exec, mileage); hasMotion = true }
        }
        CarData.connected = hasEnergy || hasMotion
        if (hasMotion && !running) { running = true; main.post(tick) }
    }

    fun stop() {
        running = false
        main.removeCallbacks(tick)
        val info = try { ctx.getCarService(CarHardwareManager::class.java).carInfo } catch (e: Exception) { null }
        if (hasEnergy) runCatching { info?.removeEnergyLevelListener(energy) }
        if (hasMotion) { runCatching { info?.removeSpeedListener(speed) }; runCatching { info?.removeMileageListener(mileage) } }
        hasEnergy = false; hasMotion = false
        CarData.connected = false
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
