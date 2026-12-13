package tr.evrota.app.car

import tr.evrota.app.L
import android.os.Handler
import android.os.Looper
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import tr.evrota.app.AppState
import tr.evrota.app.Journey
import tr.evrota.app.Nav
import tr.evrota.app.Place
import tr.evrota.app.RouteRepository
import tr.evrota.app.TripRecord
import tr.evrota.app.hasLocationPermission
import tr.evrota.app.runPlan

/** Arac ekranindan yolculuk baslatma: plan (ya da yalniz rota) hazirlanir, yol tarifi bu yolculuk icin acilir. */
object CarStarter {
    private val scope = MainScope()
    @Volatile var running = false
        private set

    /** Hedef: kayitli yolculuk (state alanlarinda) planli/serbest, ya da secilen istasyona serbest surus. */
    sealed class Goal {
        object Planned : Goal()
        object Free : Goal()
        data class Station(val lat: Double, val lon: Double, val name: String) : Goal()
    }

    fun start(ctx: CarContext, goal: Goal, soc: Int, done: (String?) -> Unit) {
        if (running) return
        val state = AppState.get(ctx)
        if (!hasLocationPermission(ctx)) { done(L("Telefonda Rota2Go'yu açıp konum iznini ver.")); return }
        running = true
        scope.launch {
            val err: String? = try {
                if (Journey.active) Journey.end(ctx, state)
                state.startSoc = soc.toFloat()
                if (goal is Goal.Station) {
                    state.originGps = true
                    state.vias = emptyList()
                    state.destination = Place(goal.name, "", goal.lat, goal.lon)
                }
                state.freeMode = goal !is Goal.Planned
                runPlan(state, ctx)
                when {
                    state.planError != null -> state.planError
                    state.result == null -> L("Plan hazırlanamadı.")
                    goal is Goal.Planned && state.result?.feasible != true -> L("Bu şarjla güvenli plan çıkmadı; telefonda ayrıntıya bak.")
                    else -> {
                        Nav.forceOnce = true
                        if (goal is Goal.Planned) Journey.start(ctx, state) else Journey.startFree(ctx, state)
                        null
                    }
                }
            } catch (e: Exception) { e.message ?: L("Başlatılamadı") }
            running = false
            done(err)
        }
    }
}

/** Kayitli yolculuklar: son yolculuk ve gecmis. Ustteki dugme planli / serbest secer. */
class StartScreen(carContext: CarContext) : Screen(carContext) {
    private var free = false

    override fun onGetTemplate(): Template {
        val state = AppState.get(carContext)
        val list = ItemList.Builder().setNoItemsMessage(L("Kayıtlı yolculuk yok. Telefonda bir rota planla."))
        val seen = HashSet<String>()
        val dest = state.destination
        if (dest != null) {
            val pts = (listOfNotNull(if (state.originGps) Place(L("Mevcut konum"), "", 0.0, 0.0) else state.origin) + state.vias + dest)
            seen += RouteRepository.tripName(pts)
            list.addItem(Row.Builder().setTitle(L("Son yolculuk")).addText(RouteRepository.tripName(pts))
                .setOnClickListener { screenManager.push(SocScreen(carContext, if (free) CarStarter.Goal.Free else CarStarter.Goal.Planned)) }
                .setBrowsable(true).build())
        }
        state.history.filter { seen.add(RouteRepository.tripName(it.points)) }.take(5).forEach { r: TripRecord ->
            list.addItem(Row.Builder().setTitle(RouteRepository.tripName(r.points))
                .addText(String.format(tr.evrota.app.TR, L("%.0f km · %s"), r.km, r.vehicleName))
                .setOnClickListener {
                    state.loadTrip(r)
                    screenManager.push(SocScreen(carContext, if (free) CarStarter.Goal.Free else CarStarter.Goal.Planned))
                }.setBrowsable(true).build())
        }
        return ListTemplate.Builder()
            .setTitle(if (free) L("Serbest sürüş başlat") else L("Planlı yolculuk başlat"))
            .setHeaderAction(Action.BACK)
            .setActionStrip(ActionStrip.Builder().addAction(
                Action.Builder().setTitle(if (free) L("Planlı") else L("Serbest")).setOnClickListener { free = !free; invalidate() }.build()
            ).build())
            .setSingleList(list.build())
            .build()
    }
}

/** Baslangic sarji secimi; secilince plan hazirlanir (bu ekranda yukleniyor gosterilir), olunca ana ekrana donulur. */
class SocScreen(carContext: CarContext, private val goal: CarStarter.Goal) : Screen(carContext) {
    private val main = Handler(Looper.getMainLooper())
    private var busy = false
    private val poll = object : Runnable {
        override fun run() { if (busy) { invalidate(); main.postDelayed(this, 700) } }
    }

    override fun onGetTemplate(): Template {
        val state = AppState.get(carContext)
        val title = if (goal is CarStarter.Goal.Station) L("Şarj kaç? · {0}", goal.name) else L("Şu anki şarj kaç?")
        if (busy) return ListTemplate.Builder().setTitle(state.busyText.ifBlank { L("Hazırlanıyor…") }).setHeaderAction(Action.BACK)
            .setLoading(true).build()
        val limit = try {
            carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        } catch (e: Exception) { 6 }
        val values = if (limit >= 8) listOf(100, 90, 80, 70, 60, 50, 40, 30) else listOf(100, 80, 60, 50, 40, 30)
        val list = ItemList.Builder()
        values.take(maxOf(1, limit)).forEach { v ->
            list.addItem(Row.Builder().setTitle(tr.evrota.app.pct(v.toDouble())).setOnClickListener {
                busy = true; invalidate(); main.post(poll)
                CarStarter.start(carContext, goal, v) { err ->
                    busy = false
                    if (err != null) { CarToast.makeText(carContext, err, CarToast.LENGTH_LONG).show(); invalidate() }
                    else screenManager.popToRoot()
                }
            }.build())
        }
        return ListTemplate.Builder().setTitle(title).setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }
}
