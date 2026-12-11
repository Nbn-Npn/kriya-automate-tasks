package com.automatetasks.app.runtime.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import com.automatetasks.app.core.model.AutomationRuleAST
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Dynamically registers a lightweight LocationListener only when enabled rules
 * require geofence monitoring, tracking inside/outside transitions.
 */
class GeofenceMonitor(
    private val context: Context,
    private val onRuleGeofenceEntered: (rule: AutomationRuleAST, payload: Map<String, String>) -> Unit,
) {
    private val appContext = context.applicationContext
    private val insideStates = ConcurrentHashMap<String, Boolean>()

    @Volatile
    private var activeRules: List<AutomationRuleAST> = emptyList()

    @Volatile
    private var latestLocation: Location? = null

    @Volatile
    private var isListening = false

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            latestLocation = location
            evaluateTransitions(location)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    fun latestLocationString(): String? = latestLocation?.let { "${it.latitude},${it.longitude}" }

    @Synchronized
    fun syncRules(rules: List<AutomationRuleAST>) {
        val geofenceRules = rules.filter { rule ->
            rule.metadata.isEnabled && (
                rule.constraints.any { it.blockTypeKey == "cnd_geofence_inside" } ||
                    rule.triggers.any { it.blockTypeKey == "trg_geofence_enter" || it.blockTypeKey == "trg_geofence_exit" }
                )
        }
        activeRules = geofenceRules
        if (geofenceRules.isEmpty()) {
            stopListening()
            insideStates.clear()
        } else {
            startListeningIfPermitted()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startListeningIfPermitted() {
        if (isListening) return
        val hasFine = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return

        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        val provider = when {
            hasFine && runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) ->
                LocationManager.GPS_PROVIDER
            runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
                LocationManager.NETWORK_PROVIDER
            else -> LocationManager.PASSIVE_PROVIDER
        }
        runCatching {
            lm.requestLocationUpdates(
                provider,
                60_000L,
                50f,
                locationListener,
                Looper.getMainLooper(),
            )
            isListening = true
            lm.getLastKnownLocation(provider)?.let {
                latestLocation = it
                evaluateTransitions(it)
            }
        }
    }

    @Synchronized
    fun stopListening() {
        if (!isListening) return
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        runCatching { lm?.removeUpdates(locationListener) }
        isListening = false
    }

    internal fun evaluateTransitions(location: Location) {
        evaluateTransitions(location.latitude, location.longitude)
    }

    internal fun evaluateTransitions(currentLat: Double, currentLon: Double) {
        for (rule in activeRules) {
            val geoParams = rule.constraints.firstOrNull { it.blockTypeKey == "cnd_geofence_inside" }?.parameters
                ?: rule.triggers.firstOrNull { it.blockTypeKey == "trg_geofence_enter" || it.blockTypeKey == "trg_geofence_exit" }?.parameters
                ?: continue
            val targetLat = (geoParams["latitude"] ?: geoParams["lat"])?.toDoubleOrNull() ?: continue
            val targetLon = (geoParams["longitude"] ?: geoParams["lon"] ?: geoParams["lng"])?.toDoubleOrNull() ?: continue
            val radius = (geoParams["radiusMeters"] ?: geoParams["radius"])?.toDoubleOrNull()?.coerceAtLeast(1.0) ?: 150.0

            val distance = haversineMeters(currentLat, currentLon, targetLat, targetLon)
            val isInside = distance <= radius
            val wasInside = insideStates.put(rule.ruleId, isInside)
            if (wasInside == false && isInside) {
                onRuleGeofenceEntered(
                    rule,
                    mapOf(
                        "latitude" to currentLat.toString(),
                        "longitude" to currentLon.toString(),
                        "distanceMeters" to distance.toInt().toString(),
                    ),
                )
            }
        }
    }

    companion object {
        fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6_371_000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
            val c = 2 * atan2(sqrt(a), sqrt(1 - a))
            return r * c
        }
    }
}
