package com.lito.a5launcher

import android.app.Service
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.database.ContentObserver
import android.database.Cursor
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import com.lito.a5launcher.functional.FunctionalEventCategory
import com.lito.a5launcher.functional.FunctionalEventDraft
import com.lito.a5launcher.functional.FunctionalEventJournal
import com.lito.a5launcher.functional.FunctionalEventPublisher
import com.lito.a5launcher.functional.FunctionalEventSettings
import com.lito.a5launcher.functional.FunctionalEventSource
import com.lito.a5launcher.functional.FunctionalEventTelemetryRecorder
import com.lito.a5launcher.functional.FunctionalEventType
import com.lito.a5launcher.functional.FunctionalEventValue
import com.lito.a5launcher.functional.RawEventStreamRecorder
import com.lito.a5launcher.functional.SharedPreferencesFunctionalEventStore
import com.lito.a5launcher.functional.VehicleTraceRecorder
import com.lito.a5launcher.functional.applyFuelDecisionAndRecordPartialReset
import com.lito.a5launcher.functional.toDiagnosticJson
import com.lito.a5launcher.model.ClimateAirflow
import com.lito.a5launcher.model.ClimateTemperature
import com.lito.a5launcher.model.DoorStatus
import com.lito.a5launcher.model.ParkingRadarState
import com.lito.a5launcher.model.TurnSignalsState
import com.lito.a5launcher.model.VehicleClimateState
import com.lito.a5launcher.model.VehicleImmediateState
import com.lito.a5launcher.model.VehicleLightsState
import com.lito.a5launcher.obd.ObdTelemetryManager
import com.lito.a5launcher.ui.components.FLOATING_HUD_PREF_KEY
import com.lito.a5launcher.ui.components.FloatingCockpitOverlayController
import com.szchoiceway.eventcenter.ICallbackfn
import com.szchoiceway.eventcenter.IEventService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File

private fun JSONObject.longOrNull(key: String): Long? = (opt(key) as? Number)?.toLong()

private const val CURRENT_TRIP_SCHEMA = 6
private const val CURRENT_CONSUMPTION_CALIBRATION_SCHEMA = 3
internal const val STATISTICS_PUBLISH_INTERVAL_MS = 1_000L
internal const val STARTUP_CLIMATE_SUPPRESS_MS = 8_000L
internal const val ENGINE_TRANSITION_CLIMATE_SUPPRESS_MS = 6_000L

internal data class FrontClimateDecision(
    val resolved: VehicleClimateState,
    val suppressPowerOff: Boolean,
    val suppressEngineTransition: Boolean,
    val suppressStoppedHydrationOrPowerOn: Boolean,
    val suppressStartupHydration: Boolean,
    val sameContent: Boolean,
    val openedPanel: Boolean,
)

internal fun mergeFrontClimateFields(
    current: VehicleClimateState,
    incoming: VehicleClimateState,
): VehicleClimateState {
    val mergedLeftTemp = incoming.leftTemp ?: current.leftTemp
    val mergedRightTemp = incoming.rightTemp ?: current.rightTemp
    val incomingLeftAirflowPresent = incoming.leftAirflow.anyDirection
    val mergedLeftAirflow = if (incomingLeftAirflowPresent) incoming.leftAirflow else current.leftAirflow
    val incomingRightAirflowPresent = incoming.rightAirflow.anyDirection
    val mergedRightAirflow = if (incomingRightAirflowPresent) incoming.rightAirflow else current.rightAirflow
    val incomingLeftFanPresent = (incoming.leftFanSpeed ?: 0) > 0 || incoming.leftFanAuto
    val mergedLeftFanSpeed = if (incomingLeftFanPresent) {
        incoming.leftFanSpeed
    } else {
        current.leftFanSpeed ?: incoming.leftFanSpeed
    }
    val mergedLeftFanAuto = if (incomingLeftFanPresent) incoming.leftFanAuto else current.leftFanAuto
    val incomingRightFanPresent = (incoming.rightFanSpeed ?: 0) > 0 || incoming.rightFanAuto
    val mergedRightFanSpeed = if (incomingRightFanPresent) {
        incoming.rightFanSpeed
    } else {
        current.rightFanSpeed ?: incoming.rightFanSpeed
    }
    val mergedRightFanAuto = if (incomingRightFanPresent) incoming.rightFanAuto else current.rightFanAuto
    return incoming.copy(
        leftTemp = mergedLeftTemp,
        rightTemp = mergedRightTemp,
        leftAirflow = mergedLeftAirflow,
        rightAirflow = mergedRightAirflow,
        leftFanSpeed = mergedLeftFanSpeed,
        leftFanAuto = mergedLeftFanAuto,
        rightFanSpeed = mergedRightFanSpeed,
        rightFanAuto = mergedRightFanAuto,
    )
}

internal fun evaluateFrontClimateUpdate(
    current: VehicleClimateState,
    incoming: VehicleClimateState,
    hasHydratedFrontClimate: Boolean,
    elapsedSinceServiceStartMs: Long,
    engineRunning: Boolean = true,
    elapsedSinceEngineTransitionMs: Long = Long.MAX_VALUE,
): FrontClimateDecision {
    val mergedIncoming = mergeFrontClimateFields(current, incoming)
    val suppressPowerOff = !mergedIncoming.powerOn
    val suppressEngineTransition =
        elapsedSinceEngineTransitionMs in 0L until ENGINE_TRANSITION_CLIMATE_SUPPRESS_MS
    val suppressStoppedHydrationOrPowerOn = !engineRunning &&
        (!hasHydratedFrontClimate || !current.powerOn) &&
        mergedIncoming.powerOn
    val suppressStartupHydration = !hasHydratedFrontClimate &&
        elapsedSinceServiceStartMs in 0L until STARTUP_CLIMATE_SUPPRESS_MS &&
        !mergedIncoming.menuOn
    val sameContent = mergedIncoming.sameContentAs(current)
    val suppressed = suppressPowerOff ||
        suppressEngineTransition ||
        suppressStoppedHydrationOrPowerOn ||
        suppressStartupHydration
    val isUserAdjustment = !suppressed &&
        (!hasHydratedFrontClimate || !sameContent || mergedIncoming.menuOn)
    val nextInteractionSequence = if (isUserAdjustment) {
        current.interactionSequence + 1L
    } else {
        current.interactionSequence
    }
    return FrontClimateDecision(
        resolved = mergedIncoming.copy(interactionSequence = nextInteractionSequence),
        suppressPowerOff = suppressPowerOff,
        suppressEngineTransition = suppressEngineTransition,
        suppressStoppedHydrationOrPowerOn = suppressStoppedHydrationOrPowerOn,
        suppressStartupHydration = suppressStartupHydration,
        sameContent = sameContent,
        openedPanel = isUserAdjustment,
    )
}

internal fun resolveFrontClimateUpdate(
    current: VehicleClimateState,
    incoming: VehicleClimateState,
    hasHydratedFrontClimate: Boolean,
    elapsedSinceServiceStartMs: Long,
    engineRunning: Boolean = true,
    elapsedSinceEngineTransitionMs: Long = Long.MAX_VALUE,
): VehicleClimateState = evaluateFrontClimateUpdate(
    current = current,
    incoming = incoming,
    hasHydratedFrontClimate = hasHydratedFrontClimate,
    elapsedSinceServiceStartMs = elapsedSinceServiceStartMs,
    engineRunning = engineRunning,
    elapsedSinceEngineTransitionMs = elapsedSinceEngineTransitionMs,
).resolved

internal fun isCompatibleTripSchema(schema: Int): Boolean =
    schema == CURRENT_TRIP_SCHEMA

internal fun shouldPublishTelemetryStatistics(
    nowElapsedMs: Long,
    lastPublishedAtMs: Long,
    tripStartedChanged: Boolean,
    partialReset: Boolean,
    maximumSpeedChanged: Boolean,
    fuelDecision: ConfirmedFuelLevelChange?,
): Boolean {
    if (lastPublishedAtMs == 0L || nowElapsedMs < lastPublishedAtMs) return true
    if (nowElapsedMs - lastPublishedAtMs >= STATISTICS_PUBLISH_INTERVAL_MS) return true
    if (tripStartedChanged || partialReset || maximumSpeedChanged) return true
    return fuelDecision is ConfirmedFuelLevelChange.Initialized ||
        fuelDecision is ConfirmedFuelLevelChange.Drop ||
        fuelDecision is ConfirmedFuelLevelChange.Refuel ||
        fuelDecision is ConfirmedFuelLevelChange.ConfirmationRequired
}

internal data class ConsumptionCalibrationState(
    val factor: Double = 1.0,
    val anchorFuelLitres: Int? = null,
    val uncalibratedFuelLitres: Double = 0.0,
    val evidenceLitres: Double = 0.0,
)

internal fun restoreConsumptionCalibration(
    storedSchema: Int,
    storedFactor: Double,
    storedAnchorFuelLitres: Int,
    storedUncalibratedFuelLitres: Double,
    storedEvidenceLitres: Double = 0.0,
): ConsumptionCalibrationState {
    if (storedSchema != CURRENT_CONSUMPTION_CALIBRATION_SCHEMA) {
        return ConsumptionCalibrationState()
    }
    return ConsumptionCalibrationState(
        factor = storedFactor.takeIf { it.isFinite() && it > 0.0 } ?: 1.0,
        anchorFuelLitres = storedAnchorFuelLitres.takeIf { it > 0 },
        uncalibratedFuelLitres = storedUncalibratedFuelLitres.validMetric(),
        evidenceLitres = storedEvidenceLitres.validMetric(),
    )
}

internal class ConsumptionCalibrationStore(
    private val preferences: SharedPreferences,
) {
    fun read(): ConsumptionCalibrationState = restoreConsumptionCalibration(
        storedSchema = preferences.getInt(SCHEMA, 0),
        storedFactor = preferences.getNonNegativeDoubleBits(FACTOR_BITS, 1.0),
        storedAnchorFuelLitres = preferences.getInt(ANCHOR_FUEL_LITRES, 0),
        storedUncalibratedFuelLitres = preferences.getNonNegativeDoubleBits(
            UNCALIBRATED_FUEL_BITS,
            0.0,
        ),
        storedEvidenceLitres = preferences.getNonNegativeDoubleBits(EVIDENCE_LITRES_BITS, 0.0),
    )

    fun write(state: ConsumptionCalibrationState) {
        preferences.edit {
            putInt(SCHEMA, CURRENT_CONSUMPTION_CALIBRATION_SCHEMA)
            putLong(FACTOR_BITS, state.factor.toRawBits())
            state.anchorFuelLitres?.let { putInt(ANCHOR_FUEL_LITRES, it) }
                ?: remove(ANCHOR_FUEL_LITRES)
            putLong(UNCALIBRATED_FUEL_BITS, state.uncalibratedFuelLitres.toRawBits())
            putLong(EVIDENCE_LITRES_BITS, state.evidenceLitres.toRawBits())
        }
    }

    private companion object {
        const val SCHEMA = "schema"
        const val FACTOR_BITS = "factor_bits"
        const val ANCHOR_FUEL_LITRES = "anchor_fuel_litres"
        const val UNCALIBRATED_FUEL_BITS = "uncalibrated_fuel_bits"
        const val EVIDENCE_LITRES_BITS = "evidence_litres_bits"
    }
}

internal data class RestoredTripFuel(
    val estimatedLitres: Double,
    val confirmedCanLitres: Double,
    val virtualFuelLitres: Double,
    val uncalibratedFuelLitres: Double,
)

internal fun restoreTripFuelCheckpoint(
    storedFuel: CumulativeFuelUsage,
    storedVirtualFuelLitres: Double,
    storedUncalibratedFuelLitres: Double,
    tripGeneration: Long,
    partialState: DistanceSinceRefuelStatisticsState,
): RestoredTripFuel {
    val partialHighWater = partialState.sourceTripFuelUsage
        ?.takeIf { partialState.sourceTripGeneration == tripGeneration }
    val estimated = maxOf(storedFuel.estimatedLitres, partialHighWater?.estimatedLitres ?: 0.0)
    val confirmed = maxOf(storedFuel.confirmedCanLitres, partialHighWater?.confirmedCanLitres ?: 0.0)
    val recoveredDelta = (estimated - storedFuel.estimatedLitres).coerceAtLeast(0.0)
    return RestoredTripFuel(
        estimatedLitres = estimated,
        confirmedCanLitres = confirmed,
        virtualFuelLitres = (storedVirtualFuelLitres - recoveredDelta).coerceAtLeast(0.0),
        uncalibratedFuelLitres = storedUncalibratedFuelLitres + recoveredDelta,
    )
}

internal fun nextTripGeneration(
    previousGeneration: Long,
    wallClockMs: Long,
    elapsedRealtimeMs: Long,
): Long {
    val candidate = (wallClockMs xor elapsedRealtimeMs).and(Long.MAX_VALUE).coerceAtLeast(1L)
    return if (candidate != previousGeneration) candidate else {
        if (candidate == Long.MAX_VALUE) 1L else candidate + 1L
    }
}

internal enum class TripRestoreReason(val code: String) {
    SAME_BOOT("SAME_BOOT"),
    NEW_BOOT("NEW_BOOT"),
    INCOMPATIBLE_SCHEMA("INCOMPATIBLE_SCHEMA"),
    INVALID_ELAPSED_STATE("INVALID_ELAPSED_STATE"),
    BOOT_COUNT_UNAVAILABLE("BOOT_COUNT_UNAVAILABLE"),
}

internal data class TripRestoreDecision(
    val reason: TripRestoreReason,
    val restoreTripAccumulators: Boolean,
    val startedAtElapsedMs: Long?,
    val fuelBaselineLitres: Int?,
)

internal fun decideTripRestoration(
    currentBootCount: Int,
    storedBootCount: Int,
    storedSchema: Int,
    startedAtElapsedMs: Long,
    nowElapsedMs: Long,
    durableFuelBaseline: Int?,
): TripRestoreDecision {
    val reason = when {
        currentBootCount < 0 -> TripRestoreReason.BOOT_COUNT_UNAVAILABLE
        !isCompatibleTripSchema(storedSchema) -> TripRestoreReason.INCOMPATIBLE_SCHEMA
        storedBootCount != currentBootCount -> TripRestoreReason.NEW_BOOT
        startedAtElapsedMs !in -1L..nowElapsedMs -> TripRestoreReason.INVALID_ELAPSED_STATE
        else -> TripRestoreReason.SAME_BOOT
    }
    val restore = reason == TripRestoreReason.SAME_BOOT
    return TripRestoreDecision(
        reason = reason,
        restoreTripAccumulators = restore,
        startedAtElapsedMs = startedAtElapsedMs.takeIf { restore && it >= 0L },
        fuelBaselineLitres = durableFuelBaseline?.takeIf { it > 0 },
    )
}

private fun SharedPreferences.getNonNegativeDoubleBits(key: String, fallback: Double): Double =
    Double.fromBits(getLong(key, fallback.toRawBits()))
        .takeIf { it.isFinite() && it >= 0.0 } ?: fallback

@OptIn(ExperimentalCoroutinesApi::class)
class TelemetryService : Service() {

    companion object {
        private const val TAG = "TelemetryService"
        private const val PROVIDER_URI = "content://com.szchoiceway.eventcenter.SysVarProvider/SysVar"
        private const val KESAIWEI_RECORD_PARK = "KESAIWEI_RECORD_PARK"
        private const val KESAIWEI_RECORD_BELT = "KESAIWEI_RECORD_BELT"
        private const val KSW_DATA_SMALL_LIGHT_ON = "KSW_DATA_SMALL_LIGHT_ON"
        private const val REPLAY_ASSET = "telemetry-replay.jsonl"
        private const val REPLAY_LOOP_PAUSE_MS = 2_000L
        private const val TELEMETRY_CHANNEL_ID = "vehicle_telemetry"
        private const val TELEMETRY_NOTIFICATION_ID = 2001
        private const val TRIP_PREFS = "current_boot_trip"
        private const val TRIP_SCHEMA = "schema"
        private const val TRIP_BOOT_COUNT = "boot_count"
        private const val TRIP_GENERATION = "generation"
        private const val TRIP_STARTED_AT = "started_at_elapsed_ms"
        private const val TRIP_STARTED_AT_EPOCH_MS = "started_at_epoch_ms"
        private const val TRIP_UPDATED_AT_EPOCH_MS = "updated_at_epoch_ms"
        private const val TRIP_ELAPSED_MS = "elapsed_ms"
        private const val TRIP_DISTANCE_BITS = "distance_bits"
        private const val TRIP_FUEL_USED_BITS = "fuel_used_bits"
        private const val TRIP_CONFIRMED_CAN_FUEL_USED_BITS = "confirmed_can_fuel_used_bits"
        private const val TRIP_VIRTUAL_FUEL_BITS = "virtual_fuel_bits"
        private const val TRIP_LAST_FUEL_LITRES = "last_fuel_litres"
        private const val TRIP_RECENT_CONSUMPTION = "recent_consumption"
        private const val TRIP_RANGE_BASELINE_BITS = "range_baseline_bits"
        private const val TRIP_MOVING_ELAPSED_MS = "moving_elapsed_ms"
        private const val TRIP_ENGINE_RUNNING_ELAPSED_MS = "engine_running_elapsed_ms"
        private const val TRIP_COLD_START_FRACTION_BITS = "cold_start_fraction_bits"
        private const val TRIP_MAXIMUM_SPEED_KMH = "maximum_speed_kmh"
        private const val TRIP_INITIAL_OBSERVED_FUEL_LITRES = "initial_observed_fuel_litres"
        private const val TRIP_CURRENT_OBSERVED_FUEL_LITRES = "current_observed_fuel_litres"
        private const val RANGE_PREFS = "range_consumption_model"
        private const val RANGE_SCHEMA = "schema"
        private const val CURRENT_RANGE_SCHEMA = 3
        private const val RANGE_LEARNED_CONSUMPTION_BITS = "learned_consumption_bits"
        private const val RANGE_PENDING_DISTANCE_BITS = "pending_distance_bits"
        private const val RANGE_PENDING_FUEL_BITS = "pending_fuel_bits"
        private const val FUNCTIONAL_EVENT_PREFS = "functional_event_settings"
        private const val CONSUMPTION_CALIBRATION_PREFS = "consumption_calibration"
        private const val CLIMATE_CACHE_PREFS = "climate_last_known"
        private const val CLIMATE_LEFT_TEMP = "left_temp"
        private const val CLIMATE_RIGHT_TEMP = "right_temp"
        private const val CLIMATE_LEFT_AIRFLOW = "left_airflow"
        private const val CLIMATE_RIGHT_AIRFLOW = "right_airflow"
        private const val CLIMATE_LEFT_FAN_SPEED = "left_fan_speed"
        private const val CLIMATE_LEFT_FAN_AUTO = "left_fan_auto"
        private const val CLIMATE_RIGHT_FAN_SPEED = "right_fan_speed"
        private const val CLIMATE_RIGHT_FAN_AUTO = "right_fan_auto"
        private val visibleMainActivities = linkedSetOf<String>()
        private val visibleSplitActivities = linkedSetOf<String>()
        private val launcherVisibleFlow = MutableStateFlow(true)
        private val splitCockpitVisibleFlow = MutableStateFlow(false)
        private val floatingHudEnabledFlow = MutableStateFlow(true)
        private val overlayPermissionRefreshFlow = MutableStateFlow(0L)

        fun setLauncherVisible(
            activityKey: String,
            visible: Boolean,
            splitCockpit: Boolean = false,
        ) {
            synchronized(visibleMainActivities) {
                val target = if (splitCockpit) visibleSplitActivities else visibleMainActivities
                if (visible) {
                    target.add(activityKey)
                } else {
                    target.remove(activityKey)
                }
                launcherVisibleFlow.value =
                    visibleMainActivities.isNotEmpty() || visibleSplitActivities.isNotEmpty()
                splitCockpitVisibleFlow.value =
                    visibleSplitActivities.isNotEmpty() && visibleMainActivities.isEmpty()
            }
            overlayPermissionRefreshFlow.value += 1L
        }

        fun setFloatingHudEnabled(enabled: Boolean) {
            floatingHudEnabledFlow.value = enabled
            overlayPermissionRefreshFlow.value += 1L
        }

        fun refreshOverlayPermission() {
            overlayPermissionRefreshFlow.value += 1L
        }
    }

    private var floatingOverlayController: FloatingCockpitOverlayController? = null

    private val binder = LocalBinder()
    // EventCenter sends related fields as an ordered stream. A single worker
    // preserves callback order while SupervisorJob prevents one malformed event
    // from cancelling telemetry for the remainder of the process.
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default.limitedParallelism(1)
    )

    // Granular StateFlows to minimize recomposition in Compose (60 fps requirement)
    private val _speedFlow = MutableStateFlow(0)
    val speedFlow: StateFlow<Int> = _speedFlow.asStateFlow()

    private val _rpmFlow = MutableStateFlow(0)
    val rpmFlow: StateFlow<Int> = _rpmFlow.asStateFlow()

    private val _doorStatusFlow = MutableStateFlow(DoorStatus())
    val doorStatusFlow: StateFlow<DoorStatus> = _doorStatusFlow.asStateFlow()

    private val _fuelFlow = MutableStateFlow(0)
    val fuelFlow: StateFlow<Int> = _fuelFlow.asStateFlow()

    private val _mileageFlow = MutableStateFlow(0)
    val mileageFlow: StateFlow<Int> = _mileageFlow.asStateFlow()

    private val _rangeFlow = MutableStateFlow(0) // Unknown until validated CAN data arrives
    val rangeFlow: StateFlow<Int> = _rangeFlow.asStateFlow()

    private val _outsideTempFlow = MutableStateFlow(Double.NaN)
    val outsideTempFlow: StateFlow<Double> = _outsideTempFlow.asStateFlow()

    private val _seatbeltFlow = MutableStateFlow(true)
    val seatbeltFlow: StateFlow<Boolean> = _seatbeltFlow.asStateFlow()

    private val _parkingBrakeFlow = MutableStateFlow(false)
    val parkingBrakeFlow: StateFlow<Boolean> = _parkingBrakeFlow.asStateFlow()

    private val _lightsOnFlow = MutableStateFlow<Boolean?>(null)
    val lightsOnFlow: StateFlow<Boolean?> = _lightsOnFlow.asStateFlow()

    private val _vehicleLightsFlow = MutableStateFlow(VehicleLightsState())
    val vehicleLightsFlow: StateFlow<VehicleLightsState> = _vehicleLightsFlow.asStateFlow()

    private val _turnSignalsFlow = MutableStateFlow(TurnSignalsState())
    val turnSignalsFlow: StateFlow<TurnSignalsState> = _turnSignalsFlow.asStateFlow()

    private val _climateFlow = MutableStateFlow(VehicleClimateState())
    val climateFlow: StateFlow<VehicleClimateState> = _climateFlow.asStateFlow()

    private val _parkingRadarFlow = MutableStateFlow(ParkingRadarState())
    val parkingRadarFlow: StateFlow<ParkingRadarState> = _parkingRadarFlow.asStateFlow()

    private var rawGearType = 0
    private val _calculatedGearFlow = MutableStateFlow("—")
    val calculatedGearFlow: StateFlow<String> = _calculatedGearFlow.asStateFlow()

    private val _tripStatisticsFlow = MutableStateFlow(JourneyStatisticsSnapshot())
    val tripStatisticsFlow: StateFlow<JourneyStatisticsSnapshot> = _tripStatisticsFlow.asStateFlow()

    private val _partialStatisticsFlow = MutableStateFlow(JourneyStatisticsSnapshot())
    val partialStatisticsFlow: StateFlow<JourneyStatisticsSnapshot> =
        _partialStatisticsFlow.asStateFlow()

    private val _totalStatisticsFlow = MutableStateFlow(JourneyStatisticsSnapshot())
    val totalStatisticsFlow: StateFlow<JourneyStatisticsSnapshot> = _totalStatisticsFlow.asStateFlow()

    private val _pendingRefuelConfirmationFlow =
        MutableStateFlow<PendingRefuelConfirmation?>(null)
    val pendingRefuelConfirmationFlow: StateFlow<PendingRefuelConfirmation?> =
        _pendingRefuelConfirmationFlow.asStateFlow()

    private val _journeyHistoryFlow = MutableStateFlow(JourneyHistorySnapshot())
    val journeyHistoryFlow: StateFlow<JourneyHistorySnapshot> = _journeyHistoryFlow.asStateFlow()

    // Remote IPC Service
    private var mEvtService: IEventService? = null
    private var isBound = false
    private var eventConnectionJob: Job? = null
    private val reconnectPolicy = EventServiceReconnectPolicy()
    private var replayJob: Job? = null
    private var tripMetricsJob: Job? = null
    private lateinit var tripSession: TripSessionTracker
    private lateinit var distanceSinceRefuelTracker: DistanceSinceRefuelTracker
    private lateinit var totalStatisticsTracker: DistanceSinceRefuelTracker
    private lateinit var confirmedRefuelDetector: ConfirmedRefuelDetector
    private val coreTelemetryMutex = Mutex()
    private var latestCoreTelemetry: CoreTelemetry? = null
    private val gearTelemetryCoordinator = GearTelemetryCoordinator()
    lateinit var functionalEventJournal: FunctionalEventJournal
        private set
    lateinit var functionalEventSettings: FunctionalEventSettings
        private set
    internal lateinit var rawEventStreamRecorder: RawEventStreamRecorder
        private set
    internal lateinit var adbWifiAutoController: AdbWifiAutoController
        private set
    internal lateinit var obdTelemetryManager: ObdTelemetryManager
        private set
    private lateinit var functionalEventTelemetryRecorder: FunctionalEventTelemetryRecorder
    private lateinit var vehicleTraceRecorder: VehicleTraceRecorder
    private lateinit var functionalEventPublisher: FunctionalEventPublisher
    @Volatile private var lastSummaryClimateText: String? = null
    @Volatile private var lastSummaryBytes: ByteArray? = null
    private var lastTracedDoors: DoorStatus? = null
    private var lastTracedImmediateState: VehicleImmediateState? = null
    private var lastTracedLights: VehicleLightsState? = null
    private var lastTracedTurnSignals: TurnSignalsState? = null
    private var lastTracedAttitudeHex: String? = null
    private var lastTracedFrontClimateHex: String? = null
    private var lastTracedRearClimateHex: String? = null
    private var lastTracedRadarHex: String? = null
    private var lastTracedWheelTrackSteps: Int? = null
    private var serviceCreatedAtElapsedMs: Long = 0L
    private var hasHydratedFrontClimate = false
    @Volatile private var lastObservedEngineRunning = false
    @Volatile private var lastEngineTransitionElapsedMs: Long = Long.MIN_VALUE
    private var eventCenterReceiverRegistered = false
    private val eventCenterBroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val snapshot = Intent(intent)
            val receivedAt = SystemClock.elapsedRealtime()
            scope.launch {
                handleEventCenterBroadcast(action, snapshot, receivedAt)
            }
        }
    }
    private val tripPreferences by lazy {
        getSharedPreferences(TRIP_PREFS, Context.MODE_PRIVATE)
    }
    private val refuelStore by lazy {
        DistanceSinceRefuelStore(
            getSharedPreferences(DistanceSinceRefuelStore.PREFERENCES_NAME, Context.MODE_PRIVATE),
        )
    }
    private val rangePreferences by lazy {
        getSharedPreferences(RANGE_PREFS, Context.MODE_PRIVATE)
    }
    private val totalStatisticsStore by lazy {
        DistanceSinceRefuelStore(getSharedPreferences("total_statistics", Context.MODE_PRIVATE))
    }
    private val consumptionCalibrationStore by lazy {
        ConsumptionCalibrationStore(
            getSharedPreferences(CONSUMPTION_CALIBRATION_PREFS, Context.MODE_PRIVATE),
        )
    }
    private val journeyHistoryManager by lazy {
        JourneyHistoryManager(
            JourneyHistoryStore(File(filesDir, JourneyHistoryStore.DIRECTORY_NAME)),
            getSharedPreferences(JourneyHistoryManager.PREFERENCES_NAME, Context.MODE_PRIVATE),
        )
    }
    private var currentBootCount = -1
    private var currentTripGeneration = 0L
    private var tripStartedAtEpochMs = 0L
    private var lastStatisticsPublishedAtMs = 0L
    private var lastPublishedTripStartedAtMs: Long? = null
    private var lastPersistedTripVersion = -1L
    private var lastPersistedTripElapsedMs = -1L
    private var lastPersistedRecentConsumption: RecentConsumptionState? = null
    private var lastPersistedRefuelSnapshot: DistanceSinceRefuelPersistenceSnapshot? = null
    private var lastPersistedTotalSnapshot: DistanceSinceRefuelPersistenceSnapshot? = null
    private var lastPersistedRangeState: RangeConsumptionState? = null
    private var lastPersistedCalibrationState = ConsumptionCalibrationState()
    @Volatile private var shuttingDown = false
    @Volatile private var replayActive = false
    private val providerObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scope.launch { updateVitalsFromProvider() }
        }
    }

    private val mSerCon = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            Log.i(TAG, "Connected to EventService IPC!")
            mEvtService = IEventService.Stub.asInterface(service)
            try {
                requireNotNull(mEvtService) { "EventService returned a null binder interface" }
                    .setDashBoardCallback(mDashBoardCallback)
                reconnectPolicy.reset()
                eventConnectionJob?.cancel()
                eventConnectionJob = null
                stopTelemetryReplay()
                Log.i(TAG, "DashBoardCallback successfully registered.")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to set dashboard callback: ${e.message}", e)
                handleEventServiceFailure()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            Log.i(TAG, "EventService disconnected.")
            handleEventServiceFailure()
        }

        override fun onBindingDied(name: ComponentName?) {
            onServiceDisconnected(name)
        }

        override fun onNullBinding(name: ComponentName?) {
            onServiceDisconnected(name)
        }
    }

    private val mDashBoardCallback = object : ICallbackfn.Stub() {
        override fun notifyEvt(msg_what: Int, arg1: Int, arg2: Int, bArr: ByteArray?, str: String?) {
            if (::rawEventStreamRecorder.isInitialized && rawEventStreamRecorder.isRecording) {
                val rawHex = bArr?.let(TelemetryDecoder::formatBytesHex)
                val decodedSummary = if (msg_what == 90 && bArr != null) {
                    TelemetryDecoder.decodeCore(bArr)?.let { core ->
                        "spd=${core.speed} rpm=${core.rpm} fuel=${core.fuelLitres}L temp=${core.outsideTemperatureCelsius}"
                    }
                } else {
                    null
                }
                rawEventStreamRecorder.recordAidlEvent(
                    msgWhat = msg_what,
                    arg1 = arg1,
                    arg2 = arg2,
                    rawHex = rawHex,
                    str = str,
                    decodedSummary = decodedSummary,
                )
            }
            // Fast-path dedup for 10 Hz summary frames before allocating a coroutine.
            val payloadBytes: ByteArray? = when (msg_what) {
                90, 93 -> if (bArr == null) return else bArr
                91 -> bArr
                95 -> {
                    val normalized = str?.trim().orEmpty()
                    if (normalized.isEmpty() || normalized == lastSummaryClimateText) return
                    lastSummaryClimateText = normalized
                    null
                }
                96 -> {
                    if (bArr == null || bArr.size < 10) return
                    val previous = lastSummaryBytes
                    if (previous != null && previous.contentEquals(bArr)) return
                    bArr.copyOf().also { lastSummaryBytes = it }
                }
                else -> return
            }
            val eventSource = if (replayActive) {
                FunctionalEventSource.REPLAY
            } else {
                FunctionalEventSource.EVENT_CENTER
            }
            // Process decoding strictly on Dispatchers.Default (Background) to maintain 60 FPS
            scope.launch {
                when (msg_what) {
                    90 -> coreTelemetryMutex.withLock { // Core Telemetry
                        TelemetryDecoder.decodeCore(payloadBytes!!)?.let { telemetry ->
                            latestCoreTelemetry = telemetry
                            rawGearType = try {
                                mEvtService?.getGearType() ?: rawGearType
                            } catch (e: Exception) {
                                Log.e(TAG, "Error calling getGearType(): ${e.message}")
                                rawGearType
                            }

                            _speedFlow.value = telemetry.speed
                            if (telemetry.speed > 25 && _parkingRadarFlow.value.shouldDisplay) {
                                _parkingRadarFlow.value = _parkingRadarFlow.value.copy(
                                    reverseActive = false,
                                    auxiliaryActive = false,
                                )
                            }
                            val now = SystemClock.elapsedRealtime()
                            _rpmFlow.value = telemetry.rpm
                            val engineRunningNow = telemetry.rpm > 0
                            if (engineRunningNow != lastObservedEngineRunning) {
                                val previousEngineRunning = lastObservedEngineRunning
                                lastObservedEngineRunning = engineRunningNow
                                lastEngineTransitionElapsedMs = now
                                if (::rawEventStreamRecorder.isInitialized && rawEventStreamRecorder.isRecording) {
                                    rawEventStreamRecorder.recordEngineTransition(
                                        fromRunning = previousEngineRunning,
                                        toRunning = engineRunningNow,
                                        rpm = telemetry.rpm,
                                        speed = telemetry.speed,
                                        elapsedMs = now,
                                    )
                                }
                                if (::obdTelemetryManager.isInitialized) {
                                    obdTelemetryManager.onEngineStateChanged(engineRunningNow)
                                }
                            }
                            _fuelFlow.value = telemetry.fuelLitres
                            _calculatedGearFlow.value = gearTelemetryCoordinator.update(
                                rawGearType = rawGearType,
                                speed = telemetry.speed,
                                rpm = telemetry.rpm,
                            )
                            val pendingBefore = confirmedRefuelDetector.pendingConfirmation
                            val fuelDecision = confirmedRefuelDetector.observeDetailed(
                                telemetry.speed,
                                telemetry.fuelLitres,
                            )
                            _pendingRefuelConfirmationFlow.value =
                                confirmedRefuelDetector.readyConfirmation
                            val confirmedRefuel = (fuelDecision as? ConfirmedFuelLevelChange.Refuel)
                                ?.let { decision ->
                                    decision to distanceSinceRefuelTracker.distanceKm()
                                }
                            val obdLive = if (::obdTelemetryManager.isInitialized) {
                                obdTelemetryManager.currentLiveTelemetry
                            } else {
                                null
                            }
                            val tripMetrics = tripSession.onTelemetryWithFuelDecision(
                                speedKmh = telemetry.speed,
                                rpm = telemetry.rpm,
                                fuelLitres = telemetry.fuelLitres,
                                elapsedRealtimeMs = now,
                                fuelDecision = fuelDecision,
                                acOn = isClimateAcActive(),
                                outsideTempCelsius = telemetry.outsideTemperatureCelsius,
                                obdFuelFlowLitresPerHour = obdLive?.freshFuelFlowLitresPerHour(now),
                                obdCoolantTempCelsius = obdLive?.freshCoolantTempCelsius(now),
                            )
                            _rangeFlow.value = authoritativeRangeKm(tripMetrics)
                            val tripFuelUsage = CumulativeFuelUsage(
                                tripMetrics.fuelUsedLitres,
                                tripMetrics.confirmedCanFuelUsedLitres,
                            )
                            val partialUpdate = applyFuelDecisionAndRecordPartialReset(
                                confirmedRefuel = confirmedRefuel,
                                applyFuelDecision = {
                                    distanceSinceRefuelTracker.advanceWithFuelDecision(
                                        telemetry.speed,
                                        telemetry.fuelLitres,
                                        now,
                                        fuelDecision,
                                        tripFuelUsage,
                                        currentTripGeneration,
                                    )
                                },
                                partialAfterKm = DistanceSinceRefuelSnapshot::distanceKm,
                                recordPartialReset = { decision, partialBefore, partialAfter ->
                                    functionalEventTelemetryRecorder.recordPartialReset(
                                        decision,
                                        partialBefore,
                                        partialAfter,
                                        telemetry,
                                        eventSource,
                                    )
                                },
                            )
                            partialUpdate.maximumSpeedChange?.let { maximum ->
                                functionalEventTelemetryRecorder.recordPartialMaximumSpeed(
                                    maximumSpeedChange = maximum,
                                    partialKm = partialUpdate.distanceKm,
                                    telemetry = telemetry,
                                    source = eventSource,
                                )
                            }
                            val totalUpdate = totalStatisticsTracker.advanceWithFuelDecision(
                                telemetry.speed,
                                telemetry.fuelLitres,
                                now,
                                fuelDecision,
                                tripFuelUsage,
                                currentTripGeneration,
                                resetStatisticsOnRefuel = false,
                            )
                            if (shouldPublishTelemetryStatistics(
                                    nowElapsedMs = now,
                                    lastPublishedAtMs = lastStatisticsPublishedAtMs,
                                    tripStartedChanged =
                                        tripMetrics.startedAtElapsedMs != lastPublishedTripStartedAtMs,
                                    partialReset = partialUpdate.statisticsReset,
                                    maximumSpeedChanged = partialUpdate.maximumSpeedChange != null,
                                    fuelDecision = fuelDecision,
                                )
                            ) {
                                _tripStatisticsFlow.value = tripMetrics.statistics
                                _partialStatisticsFlow.value = partialUpdate.statistics
                                _totalStatisticsFlow.value = totalUpdate.statistics
                                lastStatisticsPublishedAtMs = now
                                lastPublishedTripStartedAtMs = tripMetrics.startedAtElapsedMs
                            }
                            val pendingChanged = pendingBefore !=
                                confirmedRefuelDetector.pendingConfirmation
                            if (pendingChanged ||
                                fuelDecision is ConfirmedFuelLevelChange.Initialized ||
                                fuelDecision is ConfirmedFuelLevelChange.Drop ||
                                fuelDecision is ConfirmedFuelLevelChange.Refuel ||
                                fuelDecision is ConfirmedFuelLevelChange.ConfirmationRequired
                            ) {
                                persistDistanceSinceRefuel(
                                    synchronously = pendingChanged,
                                )
                                persistTripSession(now = now)
                            }
                            telemetry.odometerKm?.takeIf { it > 0 }?.let {
                                _mileageFlow.value = it
                            }
                            _outsideTempFlow.value = telemetry.outsideTemperatureCelsius
                        }
                    }
                    93 -> { // Door Status
                        TelemetryDecoder.decodeDoors(payloadBytes!!)?.let { doors ->
                            _doorStatusFlow.value = doors
                            if (doors != lastTracedDoors) {
                                lastTracedDoors = doors
                                vehicleTraceRecorder.recordDoorsChanged(doors, eventSource)
                            }
                        }
                    }
                    91 -> { // Immediate vehicle state (00/A1/10): lights, blinkers, handbrake, belt, gear
                        if (payloadBytes != null) {
                            TelemetryDecoder.decodeImmediateState(payloadBytes)?.let { state ->
                                applyImmediateVehicleState(
                                    state = state,
                                    rawHex = TelemetryDecoder.formatBytesHex(payloadBytes),
                                    source = eventSource,
                                )
                            }
                        }
                        if (!replayActive) {
                            updateVitalsFromProvider()
                        }
                    }
                    95 -> { // Passive climate summary from 10 Hz 00/A1/19 (never opens the climate overlay)
                        val summaryText = str?.trim().orEmpty()
                        val parsed = TelemetryDecoder.decodeClimateSummaryText(
                            summaryText,
                            allowDefaultLoPair = _climateFlow.value.available,
                        )
                        if (parsed != null && !hasHydratedFrontClimate) {
                            val current = _climateFlow.value
                            val updated = current.copy(
                                available = true,
                                powerOn = if (current.available) current.powerOn else true,
                                leftTemp = parsed.first ?: current.leftTemp,
                                rightTemp = parsed.second ?: current.rightTemp,
                                updatedAtElapsedMs = SystemClock.elapsedRealtime(),
                            )
                            if (!updated.sameContentAs(current)) {
                                _climateFlow.value = updated
                            }
                        }
                        vehicleTraceRecorder.recordClimateSummary(
                            rawText = summaryText,
                            left = parsed?.first,
                            right = parsed?.second,
                            source = eventSource,
                        )
                    }
                    96 -> { // 10-byte summary: gear, small lights, blinkers, 6-byte attitude
                        TelemetryDecoder.decodeSummaryState(payloadBytes!!)?.let { summary ->
                            applySummaryVehicleState(summary, eventSource)
                        }
                    }
                }
            }
        }
    }

    inner class LocalBinder : Binder() {
        fun getService(): TelemetryService = this@TelemetryService
    }

    fun confirmPendingRefuel() = resolvePendingRefuel(resetPartialStatistics = true)

    fun keepPartialAfterRefuel() = resolvePendingRefuel(resetPartialStatistics = false)

    private fun resolvePendingRefuel(resetPartialStatistics: Boolean) {
        scope.launch {
            coreTelemetryMutex.withLock {
                val decision = confirmedRefuelDetector.confirmPendingRefuel() ?: return@withLock
                _pendingRefuelConfirmationFlow.value = null
                applyResolvedFuelDecision(
                    decision = decision,
                    resetPartialStatistics = resetPartialStatistics,
                )
            }
        }
    }

    fun resetPartialStatistics() {
        scope.launch {
            coreTelemetryMutex.withLock {
                val now = SystemClock.elapsedRealtime()
                closeCurrentPartial(System.currentTimeMillis())
                val tripMetrics = tripSession.onTick(now)
                val fuelLitres = _fuelFlow.value.takeIf { it > 0 }
                fuelLitres?.let(confirmedRefuelDetector::adoptFuelLevel)
                publishTripMetrics(tripMetrics, now)
                publishDistanceSinceRefuel(
                    distanceSinceRefuelTracker.resetManually(
                        fuelLitres = fuelLitres,
                        elapsedRealtimeMs = now,
                        tripFuelUsage = CumulativeFuelUsage(
                            tripMetrics.fuelUsedLitres,
                            tripMetrics.confirmedCanFuelUsedLitres,
                        ),
                        tripGeneration = currentTripGeneration,
                    ),
                )
                persistDistanceSinceRefuel(synchronously = true)
            }
        }
    }

    fun setJourneyHistoryEnabled(enabled: Boolean) {
        scope.launch(Dispatchers.IO) {
            publishJourneyHistory(journeyHistoryManager.setEnabled(enabled))
        }
    }

    fun deleteJourneyHistoryRecord(id: String) {
        scope.launch(Dispatchers.IO) {
            publishJourneyHistory(journeyHistoryManager.delete(id))
        }
    }

    fun clearJourneyHistory() {
        scope.launch(Dispatchers.IO) {
            publishJourneyHistory(journeyHistoryManager.deleteAll())
        }
    }

    private fun publishJourneyHistory(snapshot: JourneyHistorySnapshot = journeyHistoryManager.snapshot()) {
        _journeyHistoryFlow.value = snapshot.copy(
            tripStartedAtEpochMs = tripStartedAtEpochMs.takeIf { it > 0L },
            partialStartedAtEpochMs = journeyHistoryManager.partialStartedAtEpochMs(),
        )
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        serviceCreatedAtElapsedMs = SystemClock.elapsedRealtime()
        Log.i(TAG, "Creating TelemetryService...")
        startAsForegroundService()
        restoreLastKnownClimateSeed()
        initializeFunctionalEvents()
        adbWifiAutoController = AdbWifiAutoController(this).also { it.start() }
        obdTelemetryManager = ObdTelemetryManager(
            context = applicationContext,
            onDiagnosticEvent = { message ->
                if (::rawEventStreamRecorder.isInitialized && rawEventStreamRecorder.isRecording) {
                    rawEventStreamRecorder.recordBroadcastEvent(
                        action = "OBD2_DIAGNOSTIC",
                        extras = mapOf("message" to message),
                    )
                }
            },
        ).also { it.start() }
        val refuelState = refuelStore.read()
        confirmedRefuelDetector = ConfirmedRefuelDetector(
            refuelState.lastFuelLitres,
            refuelState.pendingRefuelConfirmation,
        )
        restoreTripSession(refuelState)
        restoreDistanceSinceRefuel(refuelState)
        val totalState = totalStatisticsStore.read()
        totalStatisticsTracker = DistanceSinceRefuelTracker(
            totalState.distanceKm,
            totalState.lastFuelLitres,
            totalState.statisticsState,
            refuelDetector = null,
        )
        val createdAt = SystemClock.elapsedRealtime()
        publishTripMetrics(tripSession.onTick(createdAt), createdAt)
        journeyHistoryManager.initializePartial(
            System.currentTimeMillis() - refuelState.statisticsState.elapsedMs.coerceAtLeast(0L),
        )
        scope.launch(Dispatchers.IO) { publishJourneyHistory() }
        persistTripSession(now = createdAt, force = true)
        startTripMetrics()
        runCatching {
            contentResolver.registerContentObserver(
                PROVIDER_URI.toUri(),
                true,
                providerObserver,
            )
        }.onFailure {
            Log.w(TAG, "SysVar observer unavailable: ${it.message}")
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                eventCenterBroadcastReceiver,
                EventCenterContracts.createBroadcastFilter(),
                ContextCompat.RECEIVER_EXPORTED,
            )
            eventCenterReceiverRegistered = true
        }.onFailure {
            Log.w(TAG, "EventCenter broadcast receiver unavailable: ${it.message}")
        }
        startEventServiceConnection(initialDelayMs = 0L)
        floatingHudEnabledFlow.value = getSharedPreferences("launcher_settings", MODE_PRIVATE)
            .getBoolean(FLOATING_HUD_PREF_KEY, true)
        floatingOverlayController = FloatingCockpitOverlayController(
            context = this,
            launcherVisibleFlow = launcherVisibleFlow,
            splitCockpitVisibleFlow = splitCockpitVisibleFlow,
            hudEnabledFlow = floatingHudEnabledFlow,
            permissionRefreshFlow = overlayPermissionRefreshFlow,
            rpmFlow = rpmFlow,
            gearFlow = calculatedGearFlow,
            outsideTempFlow = outsideTempFlow,
            fuelFlow = fuelFlow,
            rangeFlow = rangeFlow,
            mileageFlow = mileageFlow,
            tripStatisticsFlow = tripStatisticsFlow,
            partialStatisticsFlow = partialStatisticsFlow,
            doorStatusFlow = doorStatusFlow,
            seatbeltFlow = seatbeltFlow,
            parkingBrakeFlow = parkingBrakeFlow,
            lightsOnFlow = lightsOnFlow,
            vehicleLightsFlow = vehicleLightsFlow,
            climateFlow = climateFlow,
            parkingRadarFlow = parkingRadarFlow,
            onClimateOverlayVisibility = ::recordClimateOverlayVisibility,
        ).also { controller ->
            controller.start()
        }
        // The provider does not exist in the emulator. The capture did not store
        // its belt value, so replay starts with the belt buckled.
        if (BuildConfig.TELEMETRY_REPLAY_ENABLED && !isBound) {
            _seatbeltFlow.value = true
        } else {
            scope.launch { updateVitalsFromProvider() }
        }
    }

    override fun onDestroy() {
        Log.i(TAG, "Destroying TelemetryService...")
        shuttingDown = true
        floatingOverlayController?.destroy()
        floatingOverlayController = null
        eventConnectionJob?.cancel()
        eventConnectionJob = null
        tripMetricsJob?.cancel()
        tripMetricsJob = null
        val destroyedAt = SystemClock.elapsedRealtime()
        refreshTripAndPartial(destroyedAt)
        persistTripSession(now = destroyedAt, force = true)
        persistDistanceSinceRefuel(synchronously = true)
        runCatching { contentResolver.unregisterContentObserver(providerObserver) }.let { }
        if (eventCenterReceiverRegistered) {
            eventCenterReceiverRegistered = false
            runCatching { unregisterReceiver(eventCenterBroadcastReceiver) }.let { }
        }
        stopTelemetryReplay()
        unbindEventService()
        scope.cancel()
        if (::functionalEventJournal.isInitialized) {
            runCatching { functionalEventJournal.close() }.let { }
        }
        if (::rawEventStreamRecorder.isInitialized) {
            runCatching { rawEventStreamRecorder.close() }.let { }
        }
        if (::adbWifiAutoController.isInitialized) {
            runCatching { adbWifiAutoController.close() }.let { }
        }
        if (::obdTelemetryManager.isInitialized) {
            runCatching { obdTelemetryManager.stop() }.let { }
        }
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    private fun startAsForegroundService() {
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(
            NotificationChannel(
                TELEMETRY_CHANNEL_ID,
                getString(R.string.telemetry_notification_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
        )
        val openLauncher = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, TELEMETRY_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.telemetry_notification_title))
            .setContentText(getString(R.string.telemetry_notification_text))
            .setContentIntent(openLauncher)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
        startForeground(TELEMETRY_NOTIFICATION_ID, notification)
    }

    private fun initializeFunctionalEvents() {
        functionalEventSettings = FunctionalEventSettings(
            SharedPreferencesFunctionalEventStore(
                getSharedPreferences(FUNCTIONAL_EVENT_PREFS, Context.MODE_PRIVATE),
            ),
        )
        functionalEventJournal = FunctionalEventJournal(
            File(filesDir, FunctionalEventJournal.DIRECTORY_NAME),
        )
        functionalEventPublisher = FunctionalEventPublisher(
            functionalEventSettings,
            functionalEventJournal::append,
        )
        functionalEventTelemetryRecorder = FunctionalEventTelemetryRecorder {
                category, type, context, source ->
            publishFunctionalEvent(category, type, context, source = source)
        }
        vehicleTraceRecorder = VehicleTraceRecorder { category, type, context, source ->
            publishFunctionalEvent(category, type, context, source = source)
        }
        rawEventStreamRecorder = RawEventStreamRecorder(File(filesDir, "raw_stream"))
    }

    private fun buildRawStreamSessionContext(): JSONObject {
        val now = SystemClock.elapsedRealtime()
        val lastTransition = lastEngineTransitionElapsedMs
        return JSONObject().apply {
            put("version", BuildConfig.VERSION_NAME)
            put("rpm", _rpmFlow.value)
            put("speed", _speedFlow.value)
            put("gear", _calculatedGearFlow.value)
            put("raw_gear_type", rawGearType)
            put("engine_running", lastObservedEngineRunning)
            put(
                "elapsed_since_engine_transition_ms",
                if (lastTransition == Long.MIN_VALUE) -1L else (now - lastTransition).coerceAtLeast(0L),
            )
            put("elapsed_since_service_start_ms", (now - serviceCreatedAtElapsedMs).coerceAtLeast(0L))
            put("has_hydrated_front_climate", hasHydratedFrontClimate)
            put("launcher_visible", launcherVisibleFlow.value)
            put("floating_hud_enabled", floatingHudEnabledFlow.value)
            put("event_service_bound", mEvtService != null)
            put("replay_active", replayActive)
            put("climate", _climateFlow.value.toDiagnosticJson())
        }
    }

    internal fun startRawEventStream() {
        if (!::rawEventStreamRecorder.isInitialized) return
        rawEventStreamRecorder.start(buildRawStreamSessionContext())
    }

    internal fun stopRawEventStream() {
        if (!::rawEventStreamRecorder.isInitialized) return
        rawEventStreamRecorder.stop(buildRawStreamSessionContext())
    }

    internal fun recordClimateOverlayVisibility(
        surface: String,
        visible: Boolean,
        sequence: Long,
        powerOn: Boolean,
        reason: String,
    ) {
        if (!::rawEventStreamRecorder.isInitialized || !rawEventStreamRecorder.isRecording) return
        rawEventStreamRecorder.recordClimateOverlayVisibility(
            surface = surface,
            visible = visible,
            sequence = sequence,
            powerOn = powerOn,
            reason = reason,
        )
    }

    private fun recordRawBroadcast(action: String, intent: Intent, receivedAtMs: Long) {
        val rawHex: String? = when (action) {
            EventCenterContracts.ACTION_SEND_MCU_DATA ->
                intent.getByteArrayExtra(EventCenterContracts.EXTRA_MCU_DATA)
                    ?.let(TelemetryDecoder::formatBytesHex)
            EventCenterContracts.ACTION_SEND_AIR_DATA ->
                intent.getByteArrayExtra(EventCenterContracts.EXTRA_AIR_DATA)
                    ?.let(TelemetryDecoder::formatBytesHex)
            EventCenterContracts.ACTION_RADAR_INFO ->
                intent.getByteArrayExtra(EventCenterContracts.EXTRA_RADAR_DATA)
                    ?.let(TelemetryDecoder::formatBytesHex)
            else -> null
        }
        val extras = linkedMapOf<String, Any?>()
        val extraKeys = intent.extras?.keySet()?.sorted().orEmpty()
        if (extraKeys.isNotEmpty()) {
            extras["keys"] = extraKeys.joinToString(",")
        }
        when (action) {
            EventCenterContracts.ACTION_CAN_KEY_EVT -> {
                val code = intent.getIntExtra(EventCenterContracts.EXTRA_CAN_KEY_CODE, -1)
                if (code >= 0) {
                    extras["code"] = code
                    extras["name"] = EventCenterContracts.mcuCanKeyName(code)
                }
            }
            EventCenterContracts.ACTION_MMI_FOCUS_MOVE -> {
                val code = intent.getIntExtra(EventCenterContracts.EXTRA_MMI_FOCUS_MOVE, -1)
                if (code >= 0) {
                    extras["code"] = code
                    extras["direction"] = EventCenterContracts.mmiFocusMoveName(code)
                }
            }
            EventCenterContracts.ACTION_GEAR_TYPE_CHANGE -> {
                val gear = intent.getIntExtra(EventCenterContracts.EXTRA_GEAR_TYPE, -1)
                if (gear >= 0) extras["gear"] = gear
            }
            EventCenterContracts.ACTION_AUXILIARY_RADAR -> {
                extras["state"] = intent.getIntExtra(EventCenterContracts.EXTRA_AUXILIARY_RADAR_STATE, 0)
            }
            EventCenterContracts.ACTION_WHEEL_TRACK -> {
                val encoded = intent.getIntExtra(EventCenterContracts.EXTRA_WHEEL_TRACK, -1)
                if (encoded >= 0) extras["encoded"] = encoded
            }
            EventCenterContracts.ACTION_BT_STATE -> {
                val raw = intent.getIntExtra(EventCenterContracts.EXTRA_BT_STATE, -1)
                if (raw >= 0) extras["bt_state"] = raw
            }
            EventCenterContracts.ACTION_BT_PHONE_CALL -> {
                val raw = intent.getIntExtra(EventCenterContracts.EXTRA_BT_PHONE_CALL, -1)
                if (raw >= 0) extras["call_state"] = raw
            }
            EventCenterContracts.ACTION_AUTO_PARK_STATUS -> {
                extras["auto_park"] = intent.getBooleanExtra(
                    EventCenterContracts.EXTRA_AUTO_PARK_STATUS,
                    false,
                )
            }
            EventCenterContracts.ACTION_TXZ_VOICE_ALERT -> {
                extras["alert_key"] = intent.getStringExtra(EventCenterContracts.EXTRA_TXZ_VOICE_KEY)
                extras["alert_value"] = intent.getIntExtra(EventCenterContracts.EXTRA_TXZ_VOICE_VALUE, 0)
            }
        }
        rawEventStreamRecorder.recordBroadcastEvent(
            action = action,
            rawHex = rawHex,
            extras = extras,
            elapsedMs = receivedAtMs,
        )
    }

    fun recordMmiKeyEvent(keyCode: Int, keyName: String, repeatCount: Int) {
        if (!::functionalEventSettings.isInitialized || !::vehicleTraceRecorder.isInitialized) return
        if (!functionalEventSettings.snapshot().captures(FunctionalEventCategory.MMI_INPUT)) return
        val source = if (replayActive) {
            FunctionalEventSource.REPLAY
        } else {
            FunctionalEventSource.EVENT_CENTER
        }
        scope.launch {
            vehicleTraceRecorder.recordMmiKeyEvent(keyCode, keyName, repeatCount, source)
        }
    }

    private fun applyImmediateVehicleState(
        state: VehicleImmediateState,
        rawHex: String,
        source: FunctionalEventSource,
    ) {
        if (replayActive) {
            _parkingBrakeFlow.value = state.handbrake
        }
        if (state.lights != _vehicleLightsFlow.value) {
            _vehicleLightsFlow.value = state.lights
        }
        if (!replayActive) {
            _lightsOnFlow.value = state.lights.anyActive
        }
        if (state.turnSignals != _turnSignalsFlow.value) {
            _turnSignalsFlow.value = state.turnSignals
        }
        if (state.lights != lastTracedLights) {
            lastTracedLights = state.lights
            vehicleTraceRecorder.recordLightsChanged(state.lights, origin = "msg91", source = source)
        }
        if (state.turnSignals != lastTracedTurnSignals) {
            lastTracedTurnSignals = state.turnSignals
            vehicleTraceRecorder.recordTurnSignalsChanged(
                state.turnSignals,
                origin = "msg91",
                source = source,
            )
        }
        if (state != lastTracedImmediateState) {
            lastTracedImmediateState = state
            vehicleTraceRecorder.recordImmediateVehicleState(state, rawHex, source)
        }
    }

    private fun applySummaryVehicleState(
        summary: com.lito.a5launcher.model.VehicleSummaryState,
        source: FunctionalEventSource,
    ) {
        val currentLights = _vehicleLightsFlow.value
        val updatedLights = currentLights.copy(position = summary.smallLight)
        if (updatedLights != currentLights) {
            _vehicleLightsFlow.value = updatedLights
            if (!replayActive) {
                _lightsOnFlow.value = updatedLights.anyActive
            }
            if (updatedLights != lastTracedLights) {
                lastTracedLights = updatedLights
                vehicleTraceRecorder.recordLightsChanged(
                    updatedLights,
                    origin = "msg96",
                    source = source,
                )
            }
        }
        val signals = TurnSignalsState(left = summary.leftTurn, right = summary.rightTurn)
        if (signals != _turnSignalsFlow.value) {
            _turnSignalsFlow.value = signals
        }
        if (signals != lastTracedTurnSignals) {
            lastTracedTurnSignals = signals
            vehicleTraceRecorder.recordTurnSignalsChanged(signals, origin = "msg96", source = source)
        }
        if (summary.hasNonZeroAttitude && summary.attitudeHex != lastTracedAttitudeHex) {
            lastTracedAttitudeHex = summary.attitudeHex
            vehicleTraceRecorder.recordAttitude(summary, source)
        }
    }

    private fun handleEventCenterBroadcast(action: String, intent: Intent, receivedAtMs: Long) {
        if (::rawEventStreamRecorder.isInitialized && rawEventStreamRecorder.isRecording) {
            recordRawBroadcast(action, intent, receivedAtMs)
        }
        val source = FunctionalEventSource.EVENT_CENTER
        when (action) {
            EventCenterContracts.ACTION_SEND_MCU_DATA,
            EventCenterContracts.ACTION_SEND_AIR_DATA,
            -> {
                val extraKey = if (action == EventCenterContracts.ACTION_SEND_AIR_DATA) {
                    EventCenterContracts.EXTRA_AIR_DATA
                } else {
                    EventCenterContracts.EXTRA_MCU_DATA
                }
                val bytes = intent.getByteArrayExtra(extraKey) ?: return
                val rawHex = TelemetryDecoder.formatBytesHex(bytes)
                val front = TelemetryDecoder.decodeFrontClimateFrame(bytes, receivedAtMs)
                if (front != null) {
                    val current = _climateFlow.value
                    val lastTransitionMs = lastEngineTransitionElapsedMs
                    val elapsedSinceEngineTransitionMs = if (lastTransitionMs == Long.MIN_VALUE) {
                        Long.MAX_VALUE
                    } else {
                        (receivedAtMs - lastTransitionMs).coerceAtLeast(0L)
                    }
                    val hadHydratedBefore = hasHydratedFrontClimate
                    val elapsedSinceServiceStartMs =
                        (receivedAtMs - serviceCreatedAtElapsedMs).coerceAtLeast(0L)
                    val engineRunningNow = lastObservedEngineRunning
                    val currentRpm = _rpmFlow.value
                    val decision = evaluateFrontClimateUpdate(
                        current = current,
                        incoming = front,
                        hasHydratedFrontClimate = hadHydratedBefore,
                        elapsedSinceServiceStartMs = elapsedSinceServiceStartMs,
                        engineRunning = engineRunningNow,
                        elapsedSinceEngineTransitionMs = elapsedSinceEngineTransitionMs,
                    )
                    val resolved = decision.resolved
                    hasHydratedFrontClimate = true
                    if (::rawEventStreamRecorder.isInitialized && rawEventStreamRecorder.isRecording) {
                        rawEventStreamRecorder.recordClimateDecision(
                            action = action,
                            rawHex = rawHex,
                            previous = current,
                            incoming = front,
                            resolved = resolved,
                            hasHydratedBefore = hadHydratedBefore,
                            elapsedSinceServiceStartMs = elapsedSinceServiceStartMs,
                            engineRunning = engineRunningNow,
                            currentRpm = currentRpm,
                            elapsedSinceEngineTransitionMs = elapsedSinceEngineTransitionMs,
                            suppressPowerOff = decision.suppressPowerOff,
                            suppressEngineTransition = decision.suppressEngineTransition,
                            suppressStoppedHydrationOrPowerOn = decision.suppressStoppedHydrationOrPowerOn,
                            suppressStartupHydration = decision.suppressStartupHydration,
                            sameContent = decision.sameContent,
                            openedPanel = decision.openedPanel,
                            elapsedMs = receivedAtMs,
                        )
                    }
                    if (
                        !resolved.sameContentAs(current) ||
                        resolved.interactionSequence != current.interactionSequence
                    ) {
                        _climateFlow.value = resolved
                        persistLastKnownClimateSeed(resolved)
                    }
                    if (rawHex != lastTracedFrontClimateHex) {
                        lastTracedFrontClimateHex = rawHex
                        vehicleTraceRecorder.recordFrontClimate(resolved, rawHex, source)
                    }
                    return
                }
                val rear = TelemetryDecoder.decodeRearClimateFrame(bytes)
                if (rear != null) {
                    if (rawHex != lastTracedRearClimateHex) {
                        lastTracedRearClimateHex = rawHex
                        vehicleTraceRecorder.recordRearClimate(rear, rawHex, source)
                    }
                    return
                }
                vehicleTraceRecorder.recordRawMcuFrame(action, rawHex, source)
            }
            EventCenterContracts.ACTION_CAN_KEY_EVT -> {
                val code = intent.getIntExtra(EventCenterContracts.EXTRA_CAN_KEY_CODE, -1)
                if (code >= 0) {
                    vehicleTraceRecorder.recordCanKey(
                        code = code,
                        keyName = EventCenterContracts.mcuCanKeyName(code),
                        source = source,
                    )
                }
            }
            EventCenterContracts.ACTION_MMI_FOCUS_MOVE -> {
                val code = intent.getIntExtra(EventCenterContracts.EXTRA_MMI_FOCUS_MOVE, -1)
                if (code >= 0) {
                    vehicleTraceRecorder.recordMmiFocusMove(
                        code = code,
                        direction = EventCenterContracts.mmiFocusMoveName(code),
                        source = source,
                    )
                }
            }
            EventCenterContracts.ACTION_GEAR_TYPE_CHANGE -> {
                val gear = intent.getIntExtra(EventCenterContracts.EXTRA_GEAR_TYPE, -1)
                if (gear >= 0) {
                    rawGearType = gear
                    val isReverse = gear == 3
                    val currentRadar = _parkingRadarFlow.value
                    if (currentRadar.reverseActive != isReverse) {
                        _parkingRadarFlow.value = currentRadar.copy(
                            reverseActive = isReverse,
                            updatedAtElapsedMs = receivedAtMs,
                        )
                    }
                    vehicleTraceRecorder.recordGearBroadcast(gear, source)
                }
            }
            EventCenterContracts.ACTION_BACKCAR_START -> {
                _parkingRadarFlow.value = _parkingRadarFlow.value.copy(
                    reverseActive = true,
                    updatedAtElapsedMs = receivedAtMs,
                )
                vehicleTraceRecorder.recordReverseCamera(active = true, source = source)
            }
            EventCenterContracts.ACTION_BACKCAR_END -> {
                _parkingRadarFlow.value = _parkingRadarFlow.value.copy(
                    reverseActive = false,
                    updatedAtElapsedMs = receivedAtMs,
                )
                vehicleTraceRecorder.recordReverseCamera(active = false, source = source)
            }
            EventCenterContracts.ACTION_ENTER_REVERSE_IMAGE -> {
                _parkingRadarFlow.value = _parkingRadarFlow.value.copy(
                    reverseActive = true,
                    updatedAtElapsedMs = receivedAtMs,
                )
                vehicleTraceRecorder.recordReverseCamera(active = true, source = source)
            }
            EventCenterContracts.ACTION_EXIT_REVERSE_IMAGE -> {
                _parkingRadarFlow.value = _parkingRadarFlow.value.copy(
                    reverseActive = false,
                    updatedAtElapsedMs = receivedAtMs,
                )
                vehicleTraceRecorder.recordReverseCamera(active = false, source = source)
            }
            EventCenterContracts.ACTION_AUXILIARY_RADAR -> {
                val active = intent.getIntExtra(
                    EventCenterContracts.EXTRA_AUXILIARY_RADAR_STATE,
                    0,
                ) != 0
                val current = _parkingRadarFlow.value
                if (current.auxiliaryActive != active) {
                    _parkingRadarFlow.value = current.copy(
                        auxiliaryActive = active,
                        updatedAtElapsedMs = receivedAtMs,
                    )
                    vehicleTraceRecorder.recordAuxiliaryRadar(active = active, source = source)
                }
            }
            EventCenterContracts.ACTION_RADAR_INFO -> {
                val bytes = intent.getByteArrayExtra(EventCenterContracts.EXTRA_RADAR_DATA) ?: return
                val current = _parkingRadarFlow.value
                val decoded = TelemetryDecoder.decodeRadarInfoFrame(
                    bytes = bytes,
                    current = current,
                    elapsedRealtimeMs = receivedAtMs,
                ) ?: return
                if (!decoded.sameSensorsAs(current)) {
                    _parkingRadarFlow.value = decoded
                }
                val rawHex = TelemetryDecoder.formatBytesHex(bytes)
                if (rawHex != lastTracedRadarHex) {
                    lastTracedRadarHex = rawHex
                    vehicleTraceRecorder.recordRadarInfo(decoded, rawHex, source)
                }
            }
            EventCenterContracts.ACTION_WHEEL_TRACK -> {
                val encoded = intent.getIntExtra(EventCenterContracts.EXTRA_WHEEL_TRACK, -1)
                if (encoded < 0) return
                val steps = TelemetryDecoder.decodeWheelTrackSteps(encoded)
                val current = _parkingRadarFlow.value
                if (current.steeringAngleSteps != steps) {
                    _parkingRadarFlow.value = current.copy(
                        steeringAngleSteps = steps,
                        updatedAtElapsedMs = receivedAtMs,
                    )
                }
                if (steps != lastTracedWheelTrackSteps) {
                    lastTracedWheelTrackSteps = steps
                    vehicleTraceRecorder.recordWheelTrack(steps, encoded, source)
                }
            }
            EventCenterContracts.ACTION_ORIGINAL_START ->
                vehicleTraceRecorder.recordOemScreen(active = true, source = source)
            EventCenterContracts.ACTION_ORIGINAL_END ->
                vehicleTraceRecorder.recordOemScreen(active = false, source = source)
            EventCenterContracts.ACTION_BT_STATE -> {
                val raw = intent.getIntExtra(EventCenterContracts.EXTRA_BT_STATE, -1)
                if (raw >= 0) {
                    vehicleTraceRecorder.recordBluetoothState(
                        connected = raw > 0,
                        rawState = raw,
                        source = source,
                    )
                }
            }
            EventCenterContracts.ACTION_BT_PHONE_CALL -> {
                val raw = intent.getIntExtra(EventCenterContracts.EXTRA_BT_PHONE_CALL, -1)
                if (raw >= 0) {
                    vehicleTraceRecorder.recordBluetoothCall(
                        active = raw > 0,
                        rawState = raw,
                        source = source,
                    )
                }
            }
            EventCenterContracts.ACTION_AUTO_PARK_STATUS -> {
                val active = intent.getBooleanExtra(EventCenterContracts.EXTRA_AUTO_PARK_STATUS, false)
                vehicleTraceRecorder.recordVoiceAlert(
                    alertKey = "autoPark",
                    alertValue = if (active) 1 else 0,
                    source = source,
                )
            }
            EventCenterContracts.ACTION_CAN_VER_CHANGE ->
                vehicleTraceRecorder.recordMcuVersionChange(source)
            EventCenterContracts.ACTION_TXZ_VOICE_ALERT -> {
                val key = intent.getStringExtra(EventCenterContracts.EXTRA_TXZ_VOICE_KEY)
                    ?.takeIf { it.isNotBlank() } ?: "unknown"
                val value = intent.getIntExtra(EventCenterContracts.EXTRA_TXZ_VOICE_VALUE, 0)
                vehicleTraceRecorder.recordVoiceAlert(key, value, source)
            }
            EventCenterContracts.ACTION_DIAGNOSIS_MESSAGE -> {
                val detail = intent.extras?.keySet()?.sorted()?.joinToString(",")
                    ?.ifEmpty { "empty" } ?: "empty"
                vehicleTraceRecorder.recordDiagnosis(detail, source)
            }
        }
    }

    private fun restoreTripSession(refuelState: PersistedRefuelState) {
        currentBootCount = runCatching {
            Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT)
        }.getOrDefault(-1)
        val now = SystemClock.elapsedRealtime()
        val epochNow = System.currentTimeMillis()
        val storedSchema = tripPreferences.getInt(TRIP_SCHEMA, 0)
        val storedBootCount = tripPreferences.getInt(TRIP_BOOT_COUNT, -1)
        val storedGeneration = tripPreferences.getLong(TRIP_GENERATION, 0L)
        if (
            currentBootCount >= 0 &&
            storedBootCount >= 0 &&
            currentBootCount != storedBootCount &&
            isCompatibleTripSchema(storedSchema)
        ) {
            closeStoredTrip(storedGeneration)
        }
        val restoreDecision = decideTripRestoration(
            currentBootCount = currentBootCount,
            storedBootCount = storedBootCount,
            storedSchema = storedSchema,
            startedAtElapsedMs = tripPreferences.getLong(TRIP_STARTED_AT, -1L),
            nowElapsedMs = now,
            durableFuelBaseline = refuelState.lastFuelLitres,
        )
        val sameBoot = restoreDecision.restoreTripAccumulators
        val calibrationState = consumptionCalibrationStore.read()
        lastPersistedCalibrationState = calibrationState
        currentTripGeneration = storedGeneration.takeIf { sameBoot && it > 0L }
            ?: nextTripGeneration(storedGeneration, epochNow, now)
        tripStartedAtEpochMs = if (sameBoot) {
            tripPreferences.getLong(TRIP_STARTED_AT_EPOCH_MS, 0L).takeIf { it > 0L }
                ?: epochNow
        } else epochNow
        fun restoredDouble(key: String, fallback: Double = 0.0): Double =
            if (sameBoot) tripPreferences.getNonNegativeDoubleBits(key, fallback) else fallback
        val previousUpdatedAtEpochMs = tripPreferences.getLong(TRIP_UPDATED_AT_EPOCH_MS, 0L)
        val soakMs = previousUpdatedAtEpochMs
            .takeIf { it in 1L..epochNow }
            ?.let { epochNow - it }
        val coldStartFraction = if (sameBoot) {
            tripPreferences.getNonNegativeDoubleBits(TRIP_COLD_START_FRACTION_BITS, 0.0)
                .coerceIn(0.0, 1.0)
        } else {
            ColdStartWarmupModel.coldStartFractionFromSoak(soakMs)
        }
        val rangeConsumptionState = restoreRangeConsumptionState()
        lastPersistedRangeState = rangeConsumptionState
        val recoveredFuel = restoreTripFuelCheckpoint(
            storedFuel = CumulativeFuelUsage(
                estimatedLitres = restoredDouble(TRIP_FUEL_USED_BITS),
                confirmedCanLitres = restoredDouble(TRIP_CONFIRMED_CAN_FUEL_USED_BITS),
            ),
            storedVirtualFuelLitres = restoredDouble(TRIP_VIRTUAL_FUEL_BITS),
            storedUncalibratedFuelLitres = calibrationState.uncalibratedFuelLitres,
            tripGeneration = currentTripGeneration,
            partialState = refuelState.statisticsState,
        )
        tripSession = TripSessionTracker(
            TripSessionState(
                startedAtElapsedMs = restoreDecision.startedAtElapsedMs,
                distanceKm = restoredDouble(TRIP_DISTANCE_BITS),
                fuelUsedLitres = recoveredFuel.estimatedLitres,
                confirmedCanFuelUsedLitres = recoveredFuel.confirmedCanLitres,
                virtualFuelLitres = recoveredFuel.virtualFuelLitres,
                calibrationFactor = calibrationState.factor,
                lastFuelLitres = restoreDecision.fuelBaselineLitres,
                calibrationAnchorFuelLitres = calibrationState.anchorFuelLitres,
                uncalibratedFuelSinceAnchorLitres = recoveredFuel.uncalibratedFuelLitres,
                calibrationEvidenceLitres = calibrationState.evidenceLitres,
                recentConsumptionState = if (sameBoot) {
                    decodeRecentConsumptionState(tripPreferences.getString(TRIP_RECENT_CONSUMPTION, null))
                } else RecentConsumptionState(),
                rangeConsumptionState = rangeConsumptionState,
                rangeBaselineConsumption = if (sameBoot) {
                    tripPreferences.getNonNegativeDoubleBits(
                        TRIP_RANGE_BASELINE_BITS,
                        DEFAULT_RANGE_CONSUMPTION_L_PER_100_KM,
                    )
                } else null,
                movingElapsedMs = if (sameBoot) {
                    tripPreferences.getLong(TRIP_MOVING_ELAPSED_MS, 0L).coerceAtLeast(0L)
                } else 0L,
                engineRunningElapsedMs = if (sameBoot) {
                    tripPreferences.getLong(TRIP_ENGINE_RUNNING_ELAPSED_MS, 0L).coerceAtLeast(0L)
                } else 0L,
                coldStartFraction = coldStartFraction,
                maximumSpeedKmh = if (sameBoot) {
                    validMaximumSpeedKmh(tripPreferences.getInt(TRIP_MAXIMUM_SPEED_KMH, 0))
                } else 0,
                initialObservedFuelLitres = if (sameBoot) {
                    tripPreferences.getInt(TRIP_INITIAL_OBSERVED_FUEL_LITRES, 0)
                        .takeIf { it > 0 }
                } else null,
                currentObservedFuelLitres = if (sameBoot) {
                    tripPreferences.getInt(TRIP_CURRENT_OBSERVED_FUEL_LITRES, 0)
                        .takeIf { it > 0 }
                } else null,
            ),
            refuelDetector = null,
        )
        publishTripMetrics(tripSession.onTelemetryWithFuelDecision(0, 0, 0, now, null))
    }

    private fun startTripMetrics() {
        tripMetricsJob?.cancel()
        tripMetricsJob = scope.launch {
            var persistenceTicks = 0
            while (isActive) {
                delay(1_000L)
                coreTelemetryMutex.withLock {
                    val now = SystemClock.elapsedRealtime()
                    refreshTripAndPartial(now)
                    persistenceTicks++
                    if (persistenceTicks >= 10) {
                        persistTripSession(now = now)
                        persistDistanceSinceRefuel()
                        persistenceTicks = 0
                    }
                }
            }
        }
    }

    private fun publishTripMetrics(
        metrics: TripMetricsSnapshot,
        now: Long = SystemClock.elapsedRealtime(),
        updateTotal: Boolean = true,
    ) {
        _tripStatisticsFlow.value = metrics.statistics
        _rangeFlow.value = authoritativeRangeKm(metrics)
        lastStatisticsPublishedAtMs = now
        lastPublishedTripStartedAtMs = metrics.startedAtElapsedMs
        if (updateTotal && ::totalStatisticsTracker.isInitialized) {
            _totalStatisticsFlow.value = totalStatisticsTracker.onTick(
                now,
                CumulativeFuelUsage(metrics.fuelUsedLitres, metrics.confirmedCanFuelUsedLitres),
                currentTripGeneration,
            ).statistics
        }
    }

    private fun advanceTotalStatistics(
        telemetry: CoreTelemetry,
        now: Long,
        decision: ConfirmedFuelLevelChange?,
        tripMetrics: TripMetricsSnapshot,
    ) {
        _totalStatisticsFlow.value = totalStatisticsTracker.advanceWithFuelDecision(
            telemetry.speed,
            telemetry.fuelLitres,
            now,
            decision,
            CumulativeFuelUsage(
                tripMetrics.fuelUsedLitres,
                tripMetrics.confirmedCanFuelUsedLitres,
            ),
            currentTripGeneration,
            resetStatisticsOnRefuel = false,
        ).statistics
    }

    private fun refreshTripAndPartial(now: Long) {
        if (!::tripSession.isInitialized || !::distanceSinceRefuelTracker.isInitialized) return
        val tripMetrics = tripSession.onTick(now)
        publishTripMetrics(tripMetrics, now)
        publishDistanceSinceRefuel(
            distanceSinceRefuelTracker.onTick(
                elapsedRealtimeMs = now,
                tripFuelUsage = CumulativeFuelUsage(
                    tripMetrics.fuelUsedLitres,
                    tripMetrics.confirmedCanFuelUsedLitres,
                ),
                tripGeneration = currentTripGeneration,
            ),
        )
    }

    private fun publishFunctionalEvent(
        category: FunctionalEventCategory,
        type: FunctionalEventType,
        context: Map<String, FunctionalEventValue>,
        elapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
        source: FunctionalEventSource = if (replayActive) {
            FunctionalEventSource.REPLAY
        } else {
            FunctionalEventSource.EVENT_CENTER
        },
    ) {
        if (!::functionalEventPublisher.isInitialized) return
        runCatching {
            functionalEventPublisher.publish(
                FunctionalEventDraft(
                    bootSession = currentBootCount,
                    capturedAtEpochMs = System.currentTimeMillis(),
                    capturedAtElapsedMs = elapsedRealtimeMs,
                    source = source,
                    category = category,
                    type = type,
                    context = context,
                ),
            )
        }.onFailure { Log.w(TAG, "Functional event journal unavailable: ${it.message}") }
    }

    private fun restoreDistanceSinceRefuel(state: PersistedRefuelState) {
        distanceSinceRefuelTracker = DistanceSinceRefuelTracker(
            state.distanceKm,
            state.lastFuelLitres,
            state.statisticsState,
            refuelDetector = null,
        )
        publishDistanceSinceRefuel(
            distanceSinceRefuelTracker.onTick(SystemClock.elapsedRealtime())
        )
    }

    private fun publishDistanceSinceRefuel(snapshot: DistanceSinceRefuelSnapshot) {
        _partialStatisticsFlow.value = snapshot.statistics
    }

    private fun applyResolvedFuelDecision(
        decision: ConfirmedFuelLevelChange,
        fuelLitres: Int = (decision as? ConfirmedFuelLevelChange.Refuel)?.fuelLitres
            ?: _fuelFlow.value,
        resetPartialStatistics: Boolean = true,
    ) {
        val now = SystemClock.elapsedRealtime()
        val source = if (replayActive) {
            FunctionalEventSource.REPLAY
        } else {
            FunctionalEventSource.EVENT_CENTER
        }
        val telemetry = latestCoreTelemetry?.copy(fuelLitres = fuelLitres) ?: CoreTelemetry(
            speed = _speedFlow.value,
            averageSpeed = 0,
            rpm = _rpmFlow.value,
            fuelLitres = fuelLitres,
            unverifiedDistanceKm = 0,
            odometerKm = _mileageFlow.value.takeIf { it > 0 },
            outsideTemperatureCelsius = _outsideTempFlow.value,
        )
        val partialBeforeKm = distanceSinceRefuelTracker.distanceKm()
        if (decision is ConfirmedFuelLevelChange.Refuel && resetPartialStatistics) {
            closeCurrentPartial(System.currentTimeMillis())
        }
        val obdLive = if (::obdTelemetryManager.isInitialized) {
            obdTelemetryManager.currentLiveTelemetry
        } else {
            null
        }
        val tripMetrics = tripSession.onTelemetryWithFuelDecision(
            speedKmh = telemetry.speed,
            rpm = telemetry.rpm,
            fuelLitres = fuelLitres,
            elapsedRealtimeMs = now,
            fuelDecision = decision,
            acOn = isClimateAcActive(),
            outsideTempCelsius = telemetry.outsideTemperatureCelsius,
            obdFuelFlowLitresPerHour = obdLive?.freshFuelFlowLitresPerHour(now),
            obdCoolantTempCelsius = obdLive?.freshCoolantTempCelsius(now),
        )
        publishTripMetrics(tripMetrics, now, updateTotal = false)
        val partialUpdate = distanceSinceRefuelTracker.advanceWithFuelDecision(
            telemetry.speed,
            fuelLitres,
            now,
            decision,
            CumulativeFuelUsage(
                tripMetrics.fuelUsedLitres,
                tripMetrics.confirmedCanFuelUsedLitres,
            ),
            currentTripGeneration,
            resetStatisticsOnRefuel = resetPartialStatistics,
        )
        if (decision is ConfirmedFuelLevelChange.Refuel && resetPartialStatistics) {
            functionalEventTelemetryRecorder.recordPartialReset(
                decision,
                partialBeforeKm,
                partialUpdate.distanceKm,
                telemetry,
                source,
            )
        }
        publishDistanceSinceRefuel(partialUpdate)
        advanceTotalStatistics(telemetry, now, decision, tripMetrics)
        persistTripSession(now = now)
        persistDistanceSinceRefuel(synchronously = true)
    }

    private fun persistDistanceSinceRefuel(synchronously: Boolean = false) {
        if (!::distanceSinceRefuelTracker.isInitialized) return
        val refuelSnapshot = distanceSinceRefuelTracker.persistenceSnapshot().copy(
            pendingRefuelConfirmation = confirmedRefuelDetector.pendingConfirmation,
        )
        if (synchronously || refuelSnapshot != lastPersistedRefuelSnapshot) {
            refuelStore.write(refuelSnapshot, synchronously = synchronously)
            lastPersistedRefuelSnapshot = refuelSnapshot
        }
        if (::totalStatisticsTracker.isInitialized) {
            val totalSnapshot = totalStatisticsTracker.persistenceSnapshot()
            if (synchronously || totalSnapshot != lastPersistedTotalSnapshot) {
                totalStatisticsStore.write(totalSnapshot, synchronously = synchronously)
                lastPersistedTotalSnapshot = totalSnapshot
            }
        }
    }

    private fun persistTripSession(
        now: Long = SystemClock.elapsedRealtime(),
        force: Boolean = false,
    ) {
        if (!::tripSession.isInitialized) return
        val version = tripSession.persistenceVersion()
        val state = tripSession.state()
        val elapsedMs = state.startedAtElapsedMs
            ?.takeIf { it <= now }
            ?.let { now - it }
            ?: 0L
        if (currentBootCount >= 0 &&
            (force || version != lastPersistedTripVersion || elapsedMs != lastPersistedTripElapsedMs)
        ) {
            val encodeRecentConsumption = force ||
                state.recentConsumptionState != lastPersistedRecentConsumption
            tripPreferences.edit {
                putInt(TRIP_SCHEMA, CURRENT_TRIP_SCHEMA)
                putInt(TRIP_BOOT_COUNT, currentBootCount)
                putLong(TRIP_GENERATION, currentTripGeneration)
                putLong(TRIP_STARTED_AT, state.startedAtElapsedMs ?: -1L)
                putLong(TRIP_STARTED_AT_EPOCH_MS, tripStartedAtEpochMs)
                putLong(TRIP_UPDATED_AT_EPOCH_MS, System.currentTimeMillis())
                putLong(TRIP_ELAPSED_MS, elapsedMs)
                putLong(TRIP_DISTANCE_BITS, state.distanceKm.toRawBits())
                putLong(TRIP_FUEL_USED_BITS, state.fuelUsedLitres.toRawBits())
                putLong(
                    TRIP_CONFIRMED_CAN_FUEL_USED_BITS,
                    state.confirmedCanFuelUsedLitres.toRawBits(),
                )
                putLong(TRIP_VIRTUAL_FUEL_BITS, state.virtualFuelLitres.toRawBits())
                state.lastFuelLitres?.let { putInt(TRIP_LAST_FUEL_LITRES, it) }
                if (encodeRecentConsumption) {
                    putString(TRIP_RECENT_CONSUMPTION, state.recentConsumptionState.encode())
                }
                putLong(
                    TRIP_RANGE_BASELINE_BITS,
                    (state.rangeBaselineConsumption ?: DEFAULT_RANGE_CONSUMPTION_L_PER_100_KM)
                        .toRawBits(),
                )
                putLong(TRIP_MOVING_ELAPSED_MS, state.movingElapsedMs)
                putLong(TRIP_ENGINE_RUNNING_ELAPSED_MS, state.engineRunningElapsedMs)
                putLong(TRIP_COLD_START_FRACTION_BITS, state.coldStartFraction.toRawBits())
                putInt(TRIP_MAXIMUM_SPEED_KMH, state.maximumSpeedKmh)
                state.initialObservedFuelLitres?.let {
                    putInt(TRIP_INITIAL_OBSERVED_FUEL_LITRES, it)
                } ?: remove(TRIP_INITIAL_OBSERVED_FUEL_LITRES)
                state.currentObservedFuelLitres?.let {
                    putInt(TRIP_CURRENT_OBSERVED_FUEL_LITRES, it)
                } ?: remove(TRIP_CURRENT_OBSERVED_FUEL_LITRES)
            }
            lastPersistedTripVersion = version
            lastPersistedTripElapsedMs = elapsedMs
            if (encodeRecentConsumption) {
                lastPersistedRecentConsumption = state.recentConsumptionState
            }
        }
        if (state.rangeConsumptionState != lastPersistedRangeState) {
            persistRangeConsumptionState(state.rangeConsumptionState)
            lastPersistedRangeState = state.rangeConsumptionState
        }
        val calibrationState = ConsumptionCalibrationState(
            factor = state.calibrationFactor,
            anchorFuelLitres = state.calibrationAnchorFuelLitres,
            uncalibratedFuelLitres = state.uncalibratedFuelSinceAnchorLitres,
            evidenceLitres = state.calibrationEvidenceLitres,
        )
        if (calibrationState != lastPersistedCalibrationState) {
            consumptionCalibrationStore.write(calibrationState)
            lastPersistedCalibrationState = calibrationState
        }
    }

    private fun closeStoredTrip(generation: Long) {
        val startedAt = tripPreferences.getLong(TRIP_STARTED_AT_EPOCH_MS, 0L)
        val endedAt = tripPreferences.getLong(TRIP_UPDATED_AT_EPOCH_MS, 0L)
        if (startedAt <= 0L || endedAt < startedAt) return
        val statistics = journeyStatistics(
            elapsedMs = tripPreferences.getLong(TRIP_ELAPSED_MS, 0L),
            movingElapsedMs = tripPreferences.getLong(TRIP_MOVING_ELAPSED_MS, 0L),
            distanceKm = tripPreferences.getNonNegativeDoubleBits(TRIP_DISTANCE_BITS, 0.0),
            maximumSpeedKmh = tripPreferences.getInt(TRIP_MAXIMUM_SPEED_KMH, 0),
            fuelUsedLitres = tripPreferences.getNonNegativeDoubleBits(TRIP_FUEL_USED_BITS, 0.0),
            confirmedCanFuelUsedLitres = tripPreferences.getNonNegativeDoubleBits(
                TRIP_CONFIRMED_CAN_FUEL_USED_BITS,
                0.0,
            ),
            initialObservedFuelLitres = tripPreferences.getInt(
                TRIP_INITIAL_OBSERVED_FUEL_LITRES,
                0,
            ).takeIf { it > 0 },
            currentObservedFuelLitres = tripPreferences.getInt(
                TRIP_CURRENT_OBSERVED_FUEL_LITRES,
                0,
            ).takeIf { it > 0 },
        )
        journeyHistoryManager.closeTrip(generation, startedAt, endedAt, statistics)
    }

    private fun closeCurrentPartial(endedAtEpochMs: Long) {
        val latestPartial = distanceSinceRefuelTracker
            .onTick(SystemClock.elapsedRealtime())
            .statistics
        journeyHistoryManager.closePartial(latestPartial, endedAtEpochMs)
        scope.launch(Dispatchers.IO) { publishJourneyHistory() }
    }

    private fun isClimateAcActive(): Boolean =
        _climateFlow.value.let { it.available && it.powerOn && it.acOn }

    private fun restoreRangeConsumptionState(): RangeConsumptionState {
        if (rangePreferences.getInt(RANGE_SCHEMA, 0) != CURRENT_RANGE_SCHEMA) {
            return RangeConsumptionState()
        }
        return RangeConsumptionState(
            learnedConsumption = rangePreferences.getNonNegativeDoubleBits(
                RANGE_LEARNED_CONSUMPTION_BITS,
                DEFAULT_RANGE_CONSUMPTION_L_PER_100_KM,
            ),
            pendingSegmentDistanceKm = rangePreferences.getNonNegativeDoubleBits(
                RANGE_PENDING_DISTANCE_BITS,
                0.0,
            ),
            pendingSegmentFuelLitres = rangePreferences.getNonNegativeDoubleBits(
                RANGE_PENDING_FUEL_BITS,
                0.0,
            ),
        )
    }

    private fun persistRangeConsumptionState(state: RangeConsumptionState) {
        rangePreferences.edit {
            putInt(RANGE_SCHEMA, CURRENT_RANGE_SCHEMA)
            putLong(RANGE_LEARNED_CONSUMPTION_BITS, state.learnedConsumption.toRawBits())
            putLong(RANGE_PENDING_DISTANCE_BITS, state.pendingSegmentDistanceKm.toRawBits())
            putLong(RANGE_PENDING_FUEL_BITS, state.pendingSegmentFuelLitres.toRawBits())
        }
    }

    private fun startEventServiceConnection(initialDelayMs: Long) {
        if (shuttingDown || mEvtService != null || eventConnectionJob?.isActive == true) return
        eventConnectionJob = scope.launch {
            if (initialDelayMs > 0L) delay(initialDelayMs)
            while (isActive && !shuttingDown && mEvtService == null) {
                disconnectEventService()
                if (attemptEventServiceBind()) return@launch
                if (BuildConfig.TELEMETRY_REPLAY_ENABLED) startTelemetryReplay()
                delay(reconnectPolicy.nextDelayMs())
            }
        }
    }

    private fun attemptEventServiceBind(): Boolean = try {
        val bindIntent = Intent("com.szchoiceway.eventcenter.EventService").apply {
            setPackage("com.szchoiceway.eventcenter")
        }
        isBound = bindService(bindIntent, mSerCon, Context.BIND_AUTO_CREATE)
        Log.i(TAG, "Binding attempt to EventService: $isBound")
        isBound
    } catch (e: Exception) {
        Log.e(TAG, "Error binding to EventService: ${e.message}", e)
        isBound = false
        false
    }

    private fun handleEventServiceFailure() {
        if (shuttingDown) return
        eventConnectionJob?.cancel()
        eventConnectionJob = null
        disconnectEventService()
        if (BuildConfig.TELEMETRY_REPLAY_ENABLED) startTelemetryReplay()
        startEventServiceConnection(initialDelayMs = reconnectPolicy.nextDelayMs())
    }

    private fun startTelemetryReplay() {
        if (replayJob?.isActive == true || mEvtService != null) return

        replayJob = scope.launch {
            replayActive = true
            Log.i(TAG, "Starting real-trip telemetry replay from $REPLAY_ASSET")

            val records = try {
                assets.open(REPLAY_ASSET).bufferedReader().useLines { lines ->
                    lines.mapNotNull(::parseReplayRecord).toList()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Telemetry replay failed: ${e.message}", e)
                replayActive = false
                return@launch
            }
            val timeline = ReplayTimeline.from(records.asSequence().map(ReplayRecord::timestamp))
            if (timeline == null) {
                Log.e(TAG, "Telemetry replay failed: incomplete timing timeline")
                replayActive = false
                return@launch
            }

            while (isActive && mEvtService == null) {
                var replayedEvents = 0

                try {
                    val cycleStartedAt = SystemClock.elapsedRealtime()
                    for (record in records) {
                        val payload = record.payload ?: continue
                        val targetOffset = timeline.offsetMillis(record.timestamp) ?: continue
                        val remainingDelay = targetOffset -
                            (SystemClock.elapsedRealtime() - cycleStartedAt)
                        if (remainingDelay > 0L) delay(remainingDelay)
                        if (!isActive || mEvtService != null) break

                        when (payload) {
                            is ReplayPayload.Aidl -> mDashBoardCallback.notifyEvt(
                                payload.message,
                                payload.arg1,
                                payload.arg2,
                                hexToByteArray(payload.bytesHex),
                                payload.text,
                            )
                            is ReplayPayload.Provider -> when (payload.key) {
                                KESAIWEI_RECORD_BELT -> _seatbeltFlow.value = payload.enabled
                                KESAIWEI_RECORD_PARK -> _parkingBrakeFlow.value = payload.enabled
                                KSW_DATA_SMALL_LIGHT_ON -> {
                                    val updatedLights = _vehicleLightsFlow.value.copy(
                                        position = payload.enabled,
                                    )
                                    _vehicleLightsFlow.value = updatedLights
                                    _lightsOnFlow.value = updatedLights.anyActive
                                }
                            }
                        }
                        replayedEvents++
                    }
                    val remainingCycle = timeline.durationMillis -
                        (SystemClock.elapsedRealtime() - cycleStartedAt)
                    if (remainingCycle > 0L) delay(remainingCycle)
                    Log.i(TAG, "Telemetry replay completed: $replayedEvents callbacks")
                } catch (e: Exception) {
                    Log.e(TAG, "Telemetry replay failed: ${e.message}", e)
                    break
                }

                if (isActive && mEvtService == null) {
                    delay(REPLAY_LOOP_PAUSE_MS)
                }
            }
            replayActive = false
        }
    }

    private data class ReplayRecord(
        val timestamp: ReplayTimestamp,
        val payload: ReplayPayload?,
    )

    private sealed interface ReplayPayload {
        data class Aidl(
            val message: Int,
            val arg1: Int,
            val arg2: Int,
            val bytesHex: String,
            val text: String,
        ) : ReplayPayload

        data class Provider(val key: String, val enabled: Boolean) : ReplayPayload
    }

    private fun parseReplayRecord(line: String): ReplayRecord? {
        val json = runCatching { JSONObject(line) }.getOrNull() ?: return null
        val source = json.optString("source")
        val providerKey = json.optString("key")
        val isAidl = source == "AIDL_CALLBACK"
        val isRelevantProviderState =
            (source == "SYSVAR_INITIAL" || source == "SYSVAR_CHANGE") &&
                (providerKey == KESAIWEI_RECORD_BELT ||
                    providerKey == KESAIWEI_RECORD_PARK ||
                    providerKey == KSW_DATA_SMALL_LIGHT_ON)
        val contributesToTimeline = isAidl || isRelevantProviderState || source == "GPS_LOCATION"
        if (!contributesToTimeline) return null
        return ReplayRecord(
            timestamp = ReplayTimestamp(
                timestampMillis = json.longOrNull("timestamp"),
                elapsedRealtimeNanos = json.longOrNull("elapsed_realtime_nanos"),
            ),
            payload = when {
                isAidl -> ReplayPayload.Aidl(
                    message = json.optInt("msg_what"),
                    arg1 = json.optInt("arg1"),
                    arg2 = json.optInt("arg2"),
                    bytesHex = json.optString("bytes_hex"),
                    text = json.optString("str"),
                )
                isRelevantProviderState -> ReplayPayload.Provider(
                    key = providerKey,
                    enabled = json.optString("value") == "1",
                )
                else -> null
            },
        )
    }

    private fun stopTelemetryReplay() {
        replayJob?.cancel()
        replayJob = null
        replayActive = false
    }

    private fun hexToByteArray(hex: String): ByteArray {
        if (hex.length % 2 != 0) return byteArrayOf()
        return ByteArray(hex.length / 2) { index ->
            hex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }

    private fun unbindEventService() {
        eventConnectionJob?.cancel()
        eventConnectionJob = null
        disconnectEventService()
    }

    private fun disconnectEventService() {
        val wasBound = isBound
        isBound = false
        mEvtService = null
        if (!wasBound) return
        try {
            unbindService(mSerCon)
            Log.i(TAG, "Unbound from EventService.")
        } catch (e: Exception) {
            Log.e(TAG, "Error unbinding from EventService: ${e.message}")
        }
    }

    private fun updateVitalsFromProvider() {
        val parkingBrake = getRecordBooleanOrNull(KESAIWEI_RECORD_PARK)
        val seatbelt = getRecordBooleanOrNull(KESAIWEI_RECORD_BELT)
        val lightsOn = getRecordBooleanOrNull(KSW_DATA_SMALL_LIGHT_ON)
        _parkingBrakeFlow.value = parkingBrake ?: _parkingBrakeFlow.value
        _seatbeltFlow.value = seatbelt ?: _seatbeltFlow.value
        if (lightsOn != null) {
            val updatedLights = _vehicleLightsFlow.value.copy(position = lightsOn)
            if (updatedLights != _vehicleLightsFlow.value) {
                _vehicleLightsFlow.value = updatedLights
                if (updatedLights != lastTracedLights) {
                    lastTracedLights = updatedLights
                    vehicleTraceRecorder.recordLightsChanged(
                        updatedLights,
                        origin = "sysvar",
                        source = FunctionalEventSource.EVENT_CENTER,
                    )
                }
            }
            _lightsOnFlow.value = updatedLights.anyActive
        }
        Log.d(
            TAG,
            "Vitals updated: Handbrake=$parkingBrake, Seatbelt=$seatbelt, Lights=$lightsOn",
        )
    }

    private fun getRecordBooleanOrNull(key: String): Boolean? {
        val uri = PROVIDER_URI.toUri()
        var cursor: Cursor? = null
        return try {
            cursor = contentResolver.query(uri, null, "keyname=?", arrayOf(key), null)
            if (cursor != null && cursor.count > 0 && cursor.moveToNext()) {
                val valueIndex = cursor.getColumnIndex("keyvalue")
                cursor.getString(valueIndex).toIntOrNull()?.let { it == 1 }
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying ContentProvider for key $key: ${e.message}")
            null
        } finally {
            cursor?.close()
        }
    }

    private fun restoreLastKnownClimateSeed() {
        val prefs = getSharedPreferences(CLIMATE_CACHE_PREFS, MODE_PRIVATE)
        val leftTemp = decodeCachedClimateTemp(prefs.getString(CLIMATE_LEFT_TEMP, null))
        val rightTemp = decodeCachedClimateTemp(prefs.getString(CLIMATE_RIGHT_TEMP, null))
        val leftAirflow = decodeCachedClimateAirflow(prefs.getInt(CLIMATE_LEFT_AIRFLOW, 0))
        val rightAirflow = decodeCachedClimateAirflow(prefs.getInt(CLIMATE_RIGHT_AIRFLOW, 0))
        val leftFanSpeed = prefs.getInt(CLIMATE_LEFT_FAN_SPEED, -1).takeIf { it > 0 }
        val leftFanAuto = prefs.getBoolean(CLIMATE_LEFT_FAN_AUTO, false)
        val rightFanSpeed = prefs.getInt(CLIMATE_RIGHT_FAN_SPEED, -1).takeIf { it > 0 }
        val rightFanAuto = prefs.getBoolean(CLIMATE_RIGHT_FAN_AUTO, false)
        if (
            leftTemp != null ||
            rightTemp != null ||
            leftAirflow.anyDirection ||
            rightAirflow.anyDirection ||
            leftFanSpeed != null ||
            leftFanAuto ||
            rightFanSpeed != null ||
            rightFanAuto
        ) {
            _climateFlow.value = VehicleClimateState(
                available = false,
                powerOn = false,
                leftTemp = leftTemp,
                rightTemp = rightTemp,
                leftAirflow = leftAirflow,
                rightAirflow = rightAirflow,
                leftFanSpeed = leftFanSpeed,
                leftFanAuto = leftFanAuto,
                rightFanSpeed = rightFanSpeed,
                rightFanAuto = rightFanAuto,
                interactionSequence = 0L,
            )
        }
    }

    private fun persistLastKnownClimateSeed(climate: VehicleClimateState) {
        val prefs = getSharedPreferences(CLIMATE_CACHE_PREFS, MODE_PRIVATE)
        prefs.edit {
            encodeCachedClimateTemp(climate.leftTemp)?.let { putString(CLIMATE_LEFT_TEMP, it) }
            encodeCachedClimateTemp(climate.rightTemp)?.let { putString(CLIMATE_RIGHT_TEMP, it) }
            if (climate.leftAirflow.anyDirection) {
                putInt(CLIMATE_LEFT_AIRFLOW, encodeCachedClimateAirflow(climate.leftAirflow))
            }
            if (climate.rightAirflow.anyDirection) {
                putInt(CLIMATE_RIGHT_AIRFLOW, encodeCachedClimateAirflow(climate.rightAirflow))
            }
            if ((climate.leftFanSpeed ?: 0) > 0 || climate.leftFanAuto) {
                putInt(CLIMATE_LEFT_FAN_SPEED, climate.leftFanSpeed ?: 0)
                putBoolean(CLIMATE_LEFT_FAN_AUTO, climate.leftFanAuto)
            }
            if ((climate.rightFanSpeed ?: 0) > 0 || climate.rightFanAuto) {
                putInt(CLIMATE_RIGHT_FAN_SPEED, climate.rightFanSpeed ?: 0)
                putBoolean(CLIMATE_RIGHT_FAN_AUTO, climate.rightFanAuto)
            }
        }
    }

    private fun encodeCachedClimateTemp(temp: ClimateTemperature?): String? = when (temp) {
        null -> null
        ClimateTemperature.Lo -> "LO"
        ClimateTemperature.Hi -> "HI"
        is ClimateTemperature.Celsius -> temp.value.toString()
    }

    private fun decodeCachedClimateTemp(raw: String?): ClimateTemperature? = when (raw) {
        null -> null
        "LO" -> ClimateTemperature.Lo
        "HI" -> ClimateTemperature.Hi
        else -> raw.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { ClimateTemperature.Celsius(it) }
    }

    private fun encodeCachedClimateAirflow(airflow: ClimateAirflow): Int {
        var mask = 0
        if (airflow.up) mask = mask or 0x08
        if (airflow.front) mask = mask or 0x04
        if (airflow.down) mask = mask or 0x02
        if (airflow.auto) mask = mask or 0x01
        return mask
    }

    private fun decodeCachedClimateAirflow(mask: Int): ClimateAirflow = ClimateAirflow(
        up = mask and 0x08 != 0,
        front = mask and 0x04 != 0,
        down = mask and 0x02 != 0,
        auto = mask and 0x01 != 0,
    )

}
