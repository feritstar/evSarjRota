package tr.evrota.app.car

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import tr.evrota.app.Journey
import tr.evrota.app.L

/** Liste gizli: yalnizca harita (istasyon isaretleri haritada kalir). "«" ile listeye donulur. */
class MapOnlyScreen(carContext: CarContext, private val renderer: CarMapRenderer) : Screen(carContext), DefaultLifecycleObserver {
    private val lm = carContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var bearing = Double.NaN
    private val listener = LocationListener { l: Location ->
        if (l.hasBearing() && l.hasSpeed() && l.speed > 2) bearing = l.bearing.toDouble()
        val cl = Journey.carLat; val co = Journey.carLon
        if (Journey.active) renderer.pins = journeyPins(carContext)
        renderer.car = if (Journey.active && cl != null && co != null) doubleArrayOf(cl, co, Journey.carBearing)
            else doubleArrayOf(l.latitude, l.longitude, bearing)
    }

    init { lifecycle.addObserver(this) }

    @SuppressLint("MissingPermission")
    override fun onStart(owner: LifecycleOwner) {
        if (ContextCompat.checkSelfPermission(carContext, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2_000L, 0f, listener, Looper.getMainLooper()) } catch (e: Exception) { }
    }

    override fun onStop(owner: LifecycleOwner) { try { lm.removeUpdates(listener) } catch (e: Exception) { } }

    override fun onGetTemplate(): Template = NavigationTemplate.Builder()
        .setActionStrip(ActionStrip.Builder()
            .addAction(Action.Builder().setTitle(L("« Liste")).setOnClickListener { screenManager.pop() }.build())
            .build())
        .setMapActionStrip(mapStrip(carContext, renderer))
        .build()
}
