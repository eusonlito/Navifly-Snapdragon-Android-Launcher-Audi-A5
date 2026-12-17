package com.lito.a5launcher.functional

enum class FunctionalEventCategory(val code: String) {
    REFUEL_AND_PARTIAL("refuel-partial"),
    PARTIAL_RESET("partial-reset"),
    TRIP_SESSION("trip-session"),
    CONSUMPTION_AND_RANGE("consumption-range"),
    GEAR_ESTIMATION("gear-estimation"),
    MAXIMUM_SPEED("maximum-speed"),
    VEHICLE_LIGHTS("vehicle-lights"),
    VEHICLE_STATES("vehicle-states"),
    VEHICLE_CLIMATE("vehicle-climate"),
    MMI_INPUT("mmi-input"),
    BLUETOOTH_AND_SYSTEM("bluetooth-system");

    companion object {
        val captureOptions = listOf(
            PARTIAL_RESET,
            MAXIMUM_SPEED,
            VEHICLE_LIGHTS,
            VEHICLE_STATES,
            VEHICLE_CLIMATE,
            MMI_INPUT,
            BLUETOOTH_AND_SYSTEM,
        )

        fun fromCode(code: String): FunctionalEventCategory? = entries.firstOrNull { it.code == code }
    }
}

enum class FunctionalEventSource(val code: String) {
    EVENT_CENTER("eventcenter"),
    REPLAY("replay");

    companion object {
        fun fromCode(code: String): FunctionalEventSource? = entries.firstOrNull { it.code == code }
    }
}

@JvmInline
value class FunctionalEventType(val code: String) {
    init {
        require(code.length in 1..MAX_CODE_LENGTH && code.matches(CODE_PATTERN)) {
            "Invalid functional event type: $code"
        }
    }

    private companion object {
        const val MAX_CODE_LENGTH = 128
        val CODE_PATTERN = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")
    }
}

object FunctionalEventTypes {
    val PARTIAL_RESET = FunctionalEventType("partial.reset")
    val PARTIAL_MAXIMUM_SPEED = FunctionalEventType("partial.maximum-speed")
    val REFUEL_CONFIRMED = FunctionalEventType("refuel.confirmed")
    val REFUEL_REJECTED = FunctionalEventType("refuel.rejected")
    val TRIP_RESTORED = FunctionalEventType("trip.restored")
    val TRIP_RESET = FunctionalEventType("trip.reset")
    val CONSUMPTION_CALIBRATED = FunctionalEventType("consumption.calibrated")
    val FUEL_CORRECTED = FunctionalEventType("consumption.fuel-corrected")
    val RANGE_REFERENCE_CHANGED = FunctionalEventType("range.reference-changed")
    val CONSUMPTION_LIMIT_ENTERED = FunctionalEventType("consumption.limit-entered")
    val CONSUMPTION_LIMIT_EXITED = FunctionalEventType("consumption.limit-exited")
    val GEAR_CHANGED = FunctionalEventType("gear.changed")
    val GEAR_INCONSISTENCY = FunctionalEventType("gear.inconsistency")
    val LIGHTS_CHANGED = FunctionalEventType("vehicle.lights-changed")
    val TURN_SIGNALS_CHANGED = FunctionalEventType("vehicle.turn-signals-changed")
    val DOORS_CHANGED = FunctionalEventType("vehicle.doors-changed")
    val VEHICLE_IMMEDIATE_CHANGED = FunctionalEventType("vehicle.immediate-changed")
    val GEAR_BROADCAST_CHANGED = FunctionalEventType("vehicle.gear-broadcast")
    val REVERSE_CAMERA_CHANGED = FunctionalEventType("vehicle.reverse-camera")
    val AUXILIARY_RADAR_CHANGED = FunctionalEventType("vehicle.auxiliary-radar")
    val RADAR_UPDATED = FunctionalEventType("vehicle.radar-updated")
    val WHEEL_TRACK_CHANGED = FunctionalEventType("vehicle.wheel-track")
    val OEM_SCREEN_CHANGED = FunctionalEventType("vehicle.oem-screen")
    val ATTITUDE_CHANGED = FunctionalEventType("vehicle.attitude-changed")
    val VOICE_ALERT_RECEIVED = FunctionalEventType("vehicle.voice-alert")
    val DIAGNOSIS_RECEIVED = FunctionalEventType("vehicle.diagnosis")
    val CLIMATE_FRONT_CHANGED = FunctionalEventType("climate.front-changed")
    val CLIMATE_REAR_CHANGED = FunctionalEventType("climate.rear-changed")
    val CLIMATE_SUMMARY_CHANGED = FunctionalEventType("climate.summary-changed")
    val MMI_KEY_EVENT = FunctionalEventType("mmi.key-event")
    val MMI_FOCUS_MOVED = FunctionalEventType("mmi.focus-moved")
    val CAN_KEY_PRESSED = FunctionalEventType("mmi.can-key")
    val BT_STATE_CHANGED = FunctionalEventType("system.bt-state")
    val BT_CALL_CHANGED = FunctionalEventType("system.bt-call")
    val MCU_VERSION_CHANGED = FunctionalEventType("system.mcu-version")
    val MCU_RAW_FRAME = FunctionalEventType("system.mcu-raw-frame")
}

object FunctionalEventContextKeys {
    const val FUEL_BEFORE_LITRES = "fuelBeforeLitres"
    const val FUEL_AFTER_LITRES = "fuelAfterLitres"
    const val PREVIOUS_MAXIMUM_SPEED_KMH = "previousMaximumSpeedKmh"
    const val MAXIMUM_SPEED_KMH = "maximumSpeedKmh"
}

sealed interface FunctionalEventValue {
    data class Text(val value: String) : FunctionalEventValue
    data class Integer(val value: Long) : FunctionalEventValue
    data class Decimal(val value: Double) : FunctionalEventValue {
        init { require(value.isFinite()) }
    }
    data class Flag(val value: Boolean) : FunctionalEventValue
}

data class FunctionalEvent(
    val sequence: Long,
    val bootSession: Int,
    val capturedAtEpochMs: Long,
    val capturedAtElapsedMs: Long,
    val source: FunctionalEventSource,
    val category: FunctionalEventCategory,
    val type: FunctionalEventType,
    val context: Map<String, FunctionalEventValue>,
) {
    init {
        require(sequence > 0)
        require(capturedAtElapsedMs >= 0)
        require(context.keys.all { it.matches(CONTEXT_KEY_PATTERN) })
    }

    private companion object {
        val CONTEXT_KEY_PATTERN = Regex("[A-Za-z][A-Za-z0-9_.-]*")
    }
}

data class FunctionalEventDraft(
    val bootSession: Int,
    val capturedAtEpochMs: Long,
    val capturedAtElapsedMs: Long,
    val source: FunctionalEventSource,
    val category: FunctionalEventCategory,
    val type: FunctionalEventType,
    val context: Map<String, FunctionalEventValue>,
) {
    fun withSequence(sequence: Long): FunctionalEvent = FunctionalEvent(
        sequence = sequence,
        bootSession = bootSession,
        capturedAtEpochMs = capturedAtEpochMs,
        capturedAtElapsedMs = capturedAtElapsedMs,
        source = source,
        category = category,
        type = type,
        context = context,
    )
}
