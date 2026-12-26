package de.ladesau.app

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.port.PositionResult
import de.ladesau.domain.port.PositionSource
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds

/** Eigene Position über Android selbst, ohne Google-Bibliothek. */
class AndroidPositionSource(private val context: Context) : PositionSource {
    private val manager = context.getSystemService(LocationManager::class.java)

    override suspend fun currentPosition(): PositionResult {
        val fine = isGranted(ACCESS_FINE_LOCATION)
        if (!fine && !isGranted(ACCESS_COARSE_LOCATION)) return PositionResult.PermissionMissing

        val providers = providers(fine)
        val location = lastKnown(providers, maxAge = 20.seconds)
            ?: withTimeoutOrNull(8.seconds) { fastest(providers) }
            ?: lastKnown(providers, maxAge = 10.minutes)
            ?: return PositionResult.Unavailable
        return PositionResult.Found(GeoPoint(location.latitude, location.longitude))
    }

    private fun isGranted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PERMISSION_GRANTED

    /** Fragt alle gleichzeitig; eine Ortung, die hängt, hält die anderen nicht auf. */
    private suspend fun fastest(providers: List<String>): Location? = channelFlow {
        providers.forEach { provider -> launch { request(provider)?.let { send(it) } } }
    }.firstOrNull()

    /** GPS verlangt die genaue Freigabe. */
    private fun providers(fine: Boolean): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
        if (fine) add(LocationManager.GPS_PROVIDER)
    }.filter { it in manager.allProviders && manager.isProviderEnabled(it) }

    @SuppressLint("MissingPermission") // in currentPosition geprüft
    private fun lastKnown(providers: List<String>, maxAge: Duration): Location? =
        providers.mapNotNull(manager::getLastKnownLocation)
            .minByOrNull { it.age() }
            ?.takeIf { it.age() <= maxAge }

    private fun Location.age(): Duration =
        (SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos).nanoseconds

    @SuppressLint("MissingPermission") // in currentPosition geprüft
    private suspend fun request(provider: String): Location? = suspendCancellableCoroutine { continuation ->
        val cancellation = CancellationSignal()
        continuation.invokeOnCancellation { cancellation.cancel() }
        LocationManagerCompat.getCurrentLocation(
            manager, provider, cancellation, ContextCompat.getMainExecutor(context),
        ) { if (continuation.isActive) continuation.resume(it) }
    }
}
