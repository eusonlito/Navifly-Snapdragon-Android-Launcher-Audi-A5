package com.lito.a5launcher.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import androidx.core.content.edit
import com.lito.a5launcher.MAX_PLAUSIBLE_LOCATION_SPEED_MPS
import com.lito.a5launcher.geodesicDistanceMetres
import com.lito.a5launcher.normalizeDegrees
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val ACTIVE_LOCATION_MAX_AGE_MS = 30_000L
private const val RECENT_GPS_PRIORITY_MS = 15_000L
internal const val LOCATION_PREFERENCES = "cockpit_map_location"
internal const val LOCATION_PERSIST_INTERVAL_MS = 30_000L
internal const val LOCATION_PERSIST_DISTANCE_METRES = 250.0

internal fun shouldPersistLocation(
    previous: ValidatedLocation?,
    next: ValidatedLocation,
    lastPersistedElapsedMillis: Long?,
    nowElapsedMillis: Long,
): Boolean {
    if (previous == null || lastPersistedElapsedMillis == null) return true
    if (nowElapsedMillis < lastPersistedElapsedMillis) return true
    if (nowElapsedMillis - lastPersistedElapsedMillis >= LOCATION_PERSIST_INTERVAL_MS) return true
    return geodesicDistanceMetres(
        previous.latitude,
        previous.longitude,
        next.latitude,
        next.longitude,
    ) >= LOCATION_PERSIST_DISTANCE_METRES
}

internal enum class LocationProvider { GPS, NETWORK }

internal data class LocationSample(
    val provider: LocationProvider,
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float?,
    val bearing: Float?,
    val speedMps: Float,
    val elapsedRealtimeNanos: Long,
)

internal data class ValidatedLocation(
    val latitude: Double,
    val longitude: Double,
    val bearing: Float,
    val speedMps: Float,
    val acceptedElapsedMillis: Long?,
    val travelBearing: Float? = null,
)

internal data class LocationState(
    val position: ValidatedLocation? = null,
    val lastGpsFixElapsedMillis: Long = 0L,
) {
    fun activePosition(
        nowElapsedMillis: Long,
        maximumAgeMillis: Long = ACTIVE_LOCATION_MAX_AGE_MS,
    ): ValidatedLocation? {
        val acceptedAt = position?.acceptedElapsedMillis ?: return null
        val age = (nowElapsedMillis - acceptedAt).coerceAtLeast(0L)
        return position.takeIf { age <= maximumAgeMillis }
    }

    fun gpsAvailable(nowElapsedMillis: Long): Boolean =
        lastGpsFixElapsedMillis > 0L &&
            nowElapsedMillis - lastGpsFixElapsedMillis <= ACTIVE_LOCATION_MAX_AGE_MS
}

internal enum class LocationRejection { RECENT_GPS, ACCURACY, IMPOSSIBLE_JUMP, INVALID_COORDINATES }

internal sealed interface LocationDecision {
    data class Accepted(val location: ValidatedLocation, val gpsFixElapsedMillis: Long) : LocationDecision
    data class Rejected(val reason: LocationRejection) : LocationDecision
}

/** Slowest speed at which the GPS course is taken as the direction of travel. */
internal const val MIN_COURSE_SPEED_MPS = 2.5f

internal class LocationValidator(private val initialBearing: Float = 0f) {
    private var lastAcceptedSample: LocationSample? = null
    private var lastGpsFixElapsedMillis = 0L
    private var travelBearing: Float? = null

    fun evaluate(sample: LocationSample, nowElapsedMillis: Long): LocationDecision {
        if (!sample.latitude.isFinite() || sample.latitude !in -90.0..90.0 ||
            !sample.longitude.isFinite() || sample.longitude !in -180.0..180.0
        ) {
            return LocationDecision.Rejected(LocationRejection.INVALID_COORDINATES)
        }
        if (
            sample.provider == LocationProvider.NETWORK &&
            lastGpsFixElapsedMillis > 0L &&
            nowElapsedMillis - lastGpsFixElapsedMillis < RECENT_GPS_PRIORITY_MS
        ) {
            return LocationDecision.Rejected(LocationRejection.RECENT_GPS)
        }
        val maximumAccuracy = if (sample.provider == LocationProvider.GPS) 50f else 100f
        if (sample.accuracy != null && sample.accuracy > maximumAccuracy) {
            return LocationDecision.Rejected(LocationRejection.ACCURACY)
        }
        lastAcceptedSample?.let { previous ->
            val elapsedSeconds =
                (sample.elapsedRealtimeNanos - previous.elapsedRealtimeNanos).coerceAtLeast(1L) /
                    1_000_000_000.0
            val impliedSpeed = geodesicDistanceMetres(
                previous.latitude,
                previous.longitude,
                sample.latitude,
                sample.longitude,
            ) / elapsedSeconds
            if (impliedSpeed > MAX_PLAUSIBLE_LOCATION_SPEED_MPS) {
                return LocationDecision.Rejected(LocationRejection.IMPOSSIBLE_JUMP)
            }
        }
        if (
            sample.provider == LocationProvider.GPS &&
            sample.bearing != null &&
            sample.bearing.isFinite() &&
            sample.speedMps >= MIN_COURSE_SPEED_MPS
        ) {
            travelBearing = normalizeDegrees(sample.bearing)
        }
        lastAcceptedSample = sample
        if (sample.provider == LocationProvider.GPS) {
            lastGpsFixElapsedMillis = nowElapsedMillis
        }
        return LocationDecision.Accepted(
            location = ValidatedLocation(
                latitude = sample.latitude,
                longitude = sample.longitude,
                bearing = travelBearing ?: initialBearing,
                speedMps = sample.speedMps,
                acceptedElapsedMillis = sample.elapsedRealtimeNanos
                    .takeIf { it > 0L }
                    ?.div(1_000_000L),
                travelBearing = travelBearing.takeIf { sample.provider == LocationProvider.GPS },
            ),
            gpsFixElapsedMillis = lastGpsFixElapsedMillis,
        )
    }

}

internal class LocationRepository(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(LOCATION_PREFERENCES, Context.MODE_PRIVATE)
    private val initialPosition = if (preferences.contains("latitude")) {
        ValidatedLocation(
            latitude = Double.fromBits(preferences.getLong("latitude", 0L)),
            longitude = Double.fromBits(preferences.getLong("longitude", 0L)),
            bearing = preferences.getFloat("bearing", 0f),
            speedMps = 0f,
            acceptedElapsedMillis = null,
        )
    } else {
        null
    }
    private val validator = LocationValidator(initialPosition?.bearing ?: 0f)
    private val _state = MutableStateFlow(LocationState(position = initialPosition))
    val state: StateFlow<LocationState> = _state.asStateFlow()
    private val observers = linkedSetOf<(String) -> Unit>()
    private var manager: LocationManager? = null
    private var listener: LocationListener? = null
    private var lastPersistedLocation: ValidatedLocation? = initialPosition
    private var lastPersistedElapsedMillis: Long? = null
    private var hasUnpersistedLocation = false

    @SuppressLint("MissingPermission")
    fun start(diagnostic: (String) -> Unit = {}): () -> Unit {
        observers += diagnostic
        if (listener == null) {
            val locationManager = appContext.getSystemService(LocationManager::class.java)
            if (locationManager != null) {
                val createdListener = LocationListener(::accept)
                manager = locationManager
                listener = createdListener
                runCatching {
                    val availableProviders = availableLocationProviders(locationManager.allProviders)
                    if (_state.value.position == null) {
                        availableProviders.mapNotNull(locationManager::getLastKnownLocation)
                            .maxByOrNull(Location::getElapsedRealtimeNanos)
                            ?.let(::accept)
                    }
                    availableProviders.forEach {
                        locationManager.requestLocationUpdates(it, 1_000L, 2f, createdListener)
                    }
                }.onFailure {
                    emit("GPS REGISTRO ERROR | ${it.message.orEmpty()}")
                    stop(diagnostic)
                }
            }
        }
        return { stop(diagnostic) }
    }

    private fun stop(diagnostic: (String) -> Unit) {
        observers -= diagnostic
        if (observers.isNotEmpty()) return
        listener?.let { current ->
            try {
                manager?.removeUpdates(current)
            } catch (_: Throwable) {
                // Ignore provider teardown errors.
            }
        }
        listener = null
        manager = null
        if (hasUnpersistedLocation) {
            _state.value.position?.let { persistLocation(it, android.os.SystemClock.elapsedRealtime()) }
        }
    }

    private fun accept(location: Location) {
        val provider = if (location.provider == LocationManager.GPS_PROVIDER) {
            LocationProvider.GPS
        } else {
            LocationProvider.NETWORK
        }
        val sample = LocationSample(
            provider = provider,
            latitude = location.latitude,
            longitude = location.longitude,
            accuracy = location.accuracy.takeIf { location.hasAccuracy() },
            bearing = location.bearing.takeIf { location.hasBearing() },
            speedMps = location.speed.takeIf { location.hasSpeed() } ?: 0f,
            elapsedRealtimeNanos = location.elapsedRealtimeNanos,
        )
        val nowElapsedMillis = android.os.SystemClock.elapsedRealtime()
        when (val decision = validator.evaluate(sample, nowElapsedMillis)) {
            is LocationDecision.Accepted -> {
                _state.value = LocationState(decision.location, decision.gpsFixElapsedMillis)
                if (shouldPersistLocation(
                        previous = lastPersistedLocation,
                        next = decision.location,
                        lastPersistedElapsedMillis = lastPersistedElapsedMillis,
                        nowElapsedMillis = nowElapsedMillis,
                    )
                ) {
                    persistLocation(decision.location, nowElapsedMillis)
                } else {
                    hasUnpersistedLocation = true
                }
                emit(
                    "GPS MUESTRA ACEPTADA | proveedor=${location.provider}" +
                        " | lat=${location.latitude} | lon=${location.longitude}" +
                        " | precisión=${location.accuracy}m | velocidad=${decision.location.speedMps}m/s" +
                        " | rumbo=${decision.location.bearing}"
                )
            }
            is LocationDecision.Rejected -> emit(
                "GPS MUESTRA RECHAZADA | proveedor=${location.provider} | motivo=${decision.reason.name}"
            )
        }
    }

    private fun persistLocation(location: ValidatedLocation, nowElapsedMillis: Long) {
        preferences.edit {
            putLong("latitude", location.latitude.toBits())
            putLong("longitude", location.longitude.toBits())
            putFloat("bearing", location.bearing)
        }
        lastPersistedLocation = location
        lastPersistedElapsedMillis = nowElapsedMillis
        hasUnpersistedLocation = false
    }

    private fun emit(message: String) = observers.forEach { it(message) }
}

internal fun availableLocationProviders(allProviders: Collection<String>): List<String> =
    listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        .filter(allProviders::contains)
