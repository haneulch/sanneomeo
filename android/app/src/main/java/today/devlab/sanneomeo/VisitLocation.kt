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

fun Context.hasPreciseLocation() =
    checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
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

@SuppressLint("MissingPermission")
suspend fun Context.foregroundFix(): Location? {
    if (!hasPreciseLocation()) return null
    val manager = getSystemService(LocationManager::class.java)
    val provider = LocationManager.GPS_PROVIDER
    return withTimeoutOrNull(18000) {
        suspendCancellableCoroutine { continuation ->
            val listener =
                object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        val age = SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos
                        if (
                            age in 0..60_000_000_000L &&
                                location.hasAccuracy() &&
                                location.accuracy in 0.01f..100f
                        ) {
                            if (continuation.isActive) {
                                manager.removeUpdates(this)
                                continuation.resume(location)
                            }
                        }
                    }

                    override fun onProviderDisabled(name: String) {
                        if (continuation.isActive) {
                            manager.removeUpdates(this)
                            continuation.resume(null)
                        }
                    }

                    override fun onProviderEnabled(name: String) = Unit

                    @Deprecated("Legacy location callback")
                    override fun onStatusChanged(name: String?, status: Int, extras: Bundle?) = Unit
                }
            try {
                if (!manager.isProviderEnabled(provider)) {
                    continuation.resume(null)
                } else {
                    manager.requestLocationUpdates(
                        provider,
                        500L,
                        0f,
                        listener,
                        Looper.getMainLooper(),
                    )
                    continuation.invokeOnCancellation { manager.removeUpdates(listener) }
                }
            } catch (_: SecurityException) {
                continuation.resume(null)
            } catch (_: IllegalArgumentException) {
                continuation.resume(null)
            }
        }
    }
}
