package today.devlab.sanneomeo

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

fun Context.hasLocationPermission(precise: Boolean) =
    checkSelfPermission(if (precise) Manifest.permission.ACCESS_FINE_LOCATION else Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

@Suppress("DEPRECATION")
internal fun Location.observation() =
    VisitObservation(
        latitude,
        longitude,
        accuracy.toDouble(),
        elapsedRealtimeNanos,
        time,
        provider == LocationManager.GPS_PROVIDER,
        if (Build.VERSION.SDK_INT >= 31) isMock else isFromMockProvider,
    )

data class VisitObservation(
    val lat: Double,
    val lng: Double,
    val accuracy: Double,
    val elapsedNanos: Long,
    val time: Long,
    val gps: Boolean,
    val mock: Boolean,
) {
    fun validFor(m: JSONObject, now: Long): Boolean =
        elapsedNanos > 0 &&
            now >= elapsedNanos &&
            TrailGps.valid(
                lat,
                lng,
                m.optDouble("lat"),
                m.optDouble("lng"),
                accuracy,
                (now - elapsedNanos) / 1_000_000,
                gps,
                mock,
            )

    fun payload() =
        JSONObject()
            .put("lat", lat)
            .put("lng", lng)
            .put("accuracy", accuracy)
            .put("time", time)
            .put("mock", mock)
            .put("provider", if (gps) "gps" else "unknown")
}

private fun Location.usableFor(precise: Boolean): Boolean {
    val age = SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos
    return age in 0..60_000_000_000L && latitude in -90.0..90.0 && longitude in -180.0..180.0 &&
        (!precise || (provider == LocationManager.GPS_PROVIDER && hasAccuracy() && accuracy in 0.01f..100f))
}

@SuppressLint("MissingPermission")
suspend fun Context.foregroundFix(precise: Boolean): Location? {
    if (!hasLocationPermission(precise)) return null
    val manager = getSystemService(LocationManager::class.java)
    val providers = buildList {
        if (hasLocationPermission(true)) add(LocationManager.GPS_PROVIDER)
        if (!precise) add(LocationManager.NETWORK_PROVIDER)
    }.filter { manager.isProviderEnabled(it) }
    if (providers.isEmpty()) return null
    return withTimeoutOrNull(18000) {
        try {
            val recent = providers.mapNotNull(manager::getLastKnownLocation)
                .filter { it.usableFor(precise) }.maxByOrNull { it.elapsedRealtimeNanos }
            if (recent != null) return@withTimeoutOrNull recent
            suspendCancellableCoroutine { continuation ->
                val enabled = providers.toMutableSet()
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        if (continuation.isActive && location.usableFor(precise)) {
                            manager.removeUpdates(this)
                            continuation.resume(location)
                        }
                    }

                    override fun onProviderDisabled(name: String) {
                        enabled.remove(name)
                        if (enabled.isEmpty() && continuation.isActive) {
                            manager.removeUpdates(this)
                            continuation.resume(null)
                        }
                    }

                    override fun onProviderEnabled(name: String) = Unit

                    @Deprecated("Legacy location callback")
                    override fun onStatusChanged(name: String?, status: Int, extras: Bundle?) = Unit
                }
                try {
                    for (provider in providers) {
                        manager.requestLocationUpdates(provider, 500L, 0f, listener, Looper.getMainLooper())
                    }
                } catch (e: RuntimeException) {
                    manager.removeUpdates(listener)
                    throw e
                }
                continuation.invokeOnCancellation { manager.removeUpdates(listener) }
            }
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
