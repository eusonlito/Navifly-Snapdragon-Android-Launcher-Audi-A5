package com.lito.a5launcher

import com.lito.a5launcher.model.ClimateAirflow
import com.lito.a5launcher.model.ClimateTemperature
import com.lito.a5launcher.model.DoorStatus
import com.lito.a5launcher.model.ParkingRadarState
import com.lito.a5launcher.model.RearClimateState
import com.lito.a5launcher.model.TurnSignalsState
import com.lito.a5launcher.model.VehicleClimateState
import com.lito.a5launcher.model.VehicleImmediateState
import com.lito.a5launcher.model.VehicleLightsState
import com.lito.a5launcher.model.VehicleSummaryState
import kotlin.math.pow

internal fun Double.validMetric(): Double = takeIf { isFinite() && this >= 0.0 } ?: 0.0
internal const val DEFAULT_RANGE_CONSUMPTION_L_PER_100_KM = 6.9
internal const val MAX_DISPLAY_CONSUMPTION = 15.0
internal const val MAX_IDLE_SPEED_KMH = 1

internal fun validVehicleSpeedKmh(speedKmh: Int): Int? =
    speedKmh.takeIf { it in 0..A5_MANUFACTURER_MAX_SPEED_KMH }

internal fun validMaximumSpeedKmh(speedKmh: Int): Int = validVehicleSpeedKmh(speedKmh) ?: 0

internal fun cappedConsumption(consumptionLitresPer100Km: Double): Double =
    consumptionLitresPer100Km.takeIf { it.isFinite() }
        ?.coerceIn(0.0, MAX_DISPLAY_CONSUMPTION) ?: 0.0

internal fun cappedConsumption(fuelLitres: Double, distanceKm: Double): Double =
    if (distanceKm > 0.0) cappedConsumption(fuelLitres / distanceKm * 100.0) else 0.0

data class CoreTelemetry(
    val speed: Int,
    val averageSpeed: Int,
    val rpm: Int,
    val fuelLitres: Int,
    val unverifiedDistanceKm: Int,
    val odometerKm: Int?,
    val outsideTemperatureCelsius: Double,
)

data class DrivingSample(
    val speed: Int,
    val rpm: Int,
    val rawGearType: Int,
)

object TelemetryDecoder {
    fun decodeCore(bytes: ByteArray): CoreTelemetry? {
        if (bytes.size < 20) return null
        val speed = validVehicleSpeedKmh(unsigned16(bytes, 11)) ?: return null
        return CoreTelemetry(
            speed = speed,
            averageSpeed = unsigned16(bytes, 9),
            rpm = unsigned16(bytes, 13),
            fuelLitres = unsigned16(bytes, 15),
            unverifiedDistanceKm = unsigned16(bytes, 5),
            odometerKm = if (bytes.size >= 23) unsigned24(bytes, 20) else null,
            outsideTemperatureCelsius = signed16(bytes, 17) * 0.1,
        )
    }

    fun decodeDoors(bytes: ByteArray): DoorStatus? {
        if (bytes.size < 6) return null
        val flags = bytes[5].toInt() and 0xFF
        return DoorStatus(
            driverOpen = flags and 0x20 != 0,
            passengerOpen = flags and 0x10 != 0,
            rearLeftOpen = flags and 0x80 != 0,
            rearRightOpen = flags and 0x40 != 0,
            hoodOpen = flags and 0x08 != 0,
            trunkOpen = flags and 0x04 != 0,
        )
    }

    /**
     * Decodes `00/A1/10` (`msg 91`) immediate vehicle state from EventCenter.
     * Supports both 8-byte live EventCenter frames and shorter 6-byte replay samples.
     */
    fun decodeImmediateState(bytes: ByteArray): VehicleImmediateState? {
        if (bytes.size < 6) return null
        val b5 = bytes[5].toInt() and 0xFF
        val b6 = if (bytes.size >= 7) bytes[6].toInt() and 0xFF else 0
        return VehicleImmediateState(
            lights = VehicleLightsState(
                position = b5 and 0x01 != 0,
                lowBeam = b5 and 0x10 != 0,
                highBeam = b5 and 0x20 != 0,
                autoHighBeam = b5 and 0x40 != 0,
            ),
            turnSignals = TurnSignalsState(
                left = b6 and 0x08 != 0,
                right = b6 and 0x10 != 0,
            ),
            autoPark = b5 and 0x02 != 0,
            pKey = b5 and 0x04 != 0,
            handbrake = b5 and 0x08 != 0,
            seatbeltRaw = b6 and 0x01 != 0,
            rawGearType = (b6 shr 1) and 0x03,
        )
    }

    /**
     * Decodes EventCenter `msg 96` (10-byte summary: gear, small lights, blinkers, 6-byte attitude).
     */
    fun decodeSummaryState(bytes: ByteArray): VehicleSummaryState? {
        if (bytes.size < 10) return null
        return VehicleSummaryState(
            rawGearType = bytes[0].toInt() and 0xFF,
            smallLight = bytes[1].toInt() != 0,
            leftTurn = bytes[2].toInt() != 0,
            rightTurn = bytes[3].toInt() != 0,
            attitudeHex = formatBytesHex(bytes, startIndex = 4, endIndexExclusive = 10),
        )
    }

    /**
     * Decodes `00/A1/1C` front climate frame delivered via EventCenter broadcasts.
     */
    fun decodeFrontClimateFrame(
        bytes: ByteArray,
        elapsedRealtimeMs: Long = 0L,
    ): VehicleClimateState? {
        if (bytes.size < 10) return null
        if ((bytes[2].toInt() and 0xFF) != 0xA1 || (bytes[4].toInt() and 0xFF) != 0x1C) {
            return null
        }
        val b5 = bytes[5].toInt() and 0xFF
        val b6 = bytes[6].toInt() and 0xFF
        val b7 = bytes[7].toInt() and 0xFF
        val b8 = bytes[8].toInt() and 0xFF
        val b9 = bytes[9].toInt() and 0xFF
        val hasRightFan = bytes.size > 11
        val b10 = if (hasRightFan) bytes[10].toInt() and 0xFF else b9
        val leftFanSpeed = (b9 and 0x0F).coerceAtMost(12)
        val rightFanSpeed = (b10 and 0x0F).coerceAtMost(12)
        return VehicleClimateState(
            available = true,
            powerOn = b5 and 0x80 != 0,
            acOn = b5 and 0x40 != 0,
            recircOn = b5 and 0x20 != 0,
            menuOn = b5 and 0x10 != 0,
            frontDefrost = b5 and 0x08 != 0,
            rearDefrost = b5 and 0x02 != 0,
            sync = b5 and 0x01 != 0,
            eco = b9 and 0x20 != 0,
            leftTemp = decodeClimateTempRaw(b7),
            rightTemp = decodeClimateTempRaw(b8),
            leftAirflow = decodeLeftAirflow(b6),
            rightAirflow = decodeRightAirflow(b6),
            leftFanSpeed = leftFanSpeed,
            leftFanAuto = b9 and 0x10 != 0,
            rightFanSpeed = rightFanSpeed,
            rightFanAuto = if (hasRightFan) b10 and 0x10 != 0 else b9 and 0x10 != 0,
            updatedAtElapsedMs = elapsedRealtimeMs,
        )
    }

    /**
     * Decodes `00/A1/1E` rear climate frame delivered via EventCenter broadcasts.
     */
    fun decodeRearClimateFrame(bytes: ByteArray): RearClimateState? {
        if (bytes.size < 10) return null
        if ((bytes[2].toInt() and 0xFF) != 0xA1 || (bytes[4].toInt() and 0xFF) != 0x1E) {
            return null
        }
        val b5 = bytes[5].toInt() and 0xFF
        val b6 = bytes[6].toInt() and 0xFF
        val b7 = bytes[7].toInt() and 0xFF
        val b8 = bytes[8].toInt() and 0xFF
        val b9 = bytes[9].toInt() and 0xFF
        return RearClimateState(
            powerOn = b5 and 0x80 != 0,
            acOn = b5 and 0x40 != 0,
            recircOn = b5 and 0x20 != 0,
            frontDefrost = b5 and 0x08 != 0,
            rest = b5 and 0x04 != 0,
            rearDefrost = b5 and 0x02 != 0,
            sync = b5 and 0x01 != 0,
            leftTemp = decodeClimateTempRaw(b7),
            rightTemp = decodeClimateTempRaw(b8),
            leftAirflow = decodeLeftAirflow(b6),
            rightAirflow = decodeRightAirflow(b6),
            leftFanSpeed = (b9 ushr 4) and 0x0F,
            rightFanSpeed = b9 and 0x0F,
        )
    }

    private fun decodeLeftAirflow(b6: Int): ClimateAirflow = ClimateAirflow(
        up = b6 and 0x80 != 0,
        front = b6 and 0x40 != 0,
        down = b6 and 0x20 != 0,
        auto = b6 and 0x10 != 0,
    )

    private fun decodeRightAirflow(b6: Int): ClimateAirflow = ClimateAirflow(
        up = b6 and 0x08 != 0,
        front = b6 and 0x04 != 0,
        down = b6 and 0x02 != 0,
        auto = b6 and 0x01 != 0,
    )

    /**
     * Parses `msg 95` formatted climate string `"<left>/<right>"` produced by
     * `CarAirStruct.getTempStrValue()`. Returns `null` for empty or uninitialized
     * `"LO/LO"` / `"/"` placeholders unless [allowDefaultLoPair] is true.
     */
    fun decodeClimateSummaryText(
        text: String?,
        allowDefaultLoPair: Boolean = false,
    ): Pair<ClimateTemperature?, ClimateTemperature?>? {
        val trimmed = text?.trim().orEmpty()
        if (trimmed.isEmpty() || '/' !in trimmed) return null
        val parts = trimmed.split('/', limit = 2)
        val left = parseClimateTempToken(parts[0])
        val right = parseClimateTempToken(parts[1])
        if (left == null && right == null) return null
        if (!allowDefaultLoPair && left == ClimateTemperature.Lo && right == ClimateTemperature.Lo) {
            return null
        }
        return left to right
    }

    fun decodeClimateTempRaw(raw: Int): ClimateTemperature? = when (raw and 0xFF) {
        0 -> ClimateTemperature.Lo
        0xFF -> ClimateTemperature.Hi
        in 1..39 -> ClimateTemperature.Celsius((raw and 0xFF) / 2.0 + 15.5)
        else -> null
    }

    /**
     * Decodes the 13-byte `MCU_CAR_CAN_RADAR_INFO` payload broadcast by
     * `CameraUtilXYQ.sendRadarMessage()` when `KESAIWEI_SYS_CAMERA_SELECTION == 3`.
     */
    fun decodeRadarInfoFrame(
        bytes: ByteArray,
        current: ParkingRadarState = ParkingRadarState(),
        elapsedRealtimeMs: Long = 0L,
    ): ParkingRadarState? {
        if (bytes.size < 13) return null
        fun u8(index: Int): Int = bytes[index].toInt() and 0xFF
        return current.copy(
            frontLeftSide = u8(1),
            frontLeft = u8(2),
            frontCenterLeft = u8(3),
            frontCenterRight = u8(4),
            frontRight = u8(5),
            frontRightSide = u8(6),
            rearLeftSide = u8(7),
            rearLeft = u8(8),
            rearCenterLeft = u8(9),
            rearCenterRight = u8(10),
            rearRight = u8(11),
            rearRightSide = u8(12),
            updatedAtElapsedMs = elapsedRealtimeMs,
        )
    }

    /**
     * Decodes `ZXW_CAN_WHEEL_TRACK_EVT_EXTRA` from `CameraUtilXYQ.sendWheelMessage()`.
     * Bit 7 (`0x80`) = left turn, `0` = right turn; low 7 bits = magnitude (`0..38`).
     * Returns signed steps (`-38..+38`, negative = left, positive = right).
     */
    fun decodeWheelTrackSteps(encoded: Int): Int {
        val left = encoded and 0x80 != 0
        val magnitude = (encoded and 0x7F).coerceIn(0, ParkingRadarState.MAX_STEERING_STEPS)
        return if (left) -magnitude else magnitude
    }

    fun formatBytesHex(
        bytes: ByteArray,
        startIndex: Int = 0,
        endIndexExclusive: Int = bytes.size,
    ): String {
        val start = startIndex.coerceIn(0, bytes.size)
        val end = endIndexExclusive.coerceIn(start, bytes.size)
        val chars = CharArray((end - start) * 2)
        for (index in start until end) {
            val value = bytes[index].toInt() and 0xFF
            val out = (index - start) * 2
            chars[out] = HEX_DIGITS[value ushr 4]
            chars[out + 1] = HEX_DIGITS[value and 0x0F]
        }
        return String(chars)
    }

    private fun parseClimateTempToken(token: String): ClimateTemperature? {
        val normalized = token.trim().uppercase(java.util.Locale.US)
        if (normalized.isEmpty()) return null
        if (normalized == "LO") return ClimateTemperature.Lo
        if (normalized == "HI") return ClimateTemperature.Hi
        val fahrenheit = normalized.endsWith("F") || normalized.endsWith("℉")
        val numericText = normalized
            .removeSuffix("℃")
            .removeSuffix("°C")
            .removeSuffix("℉")
            .removeSuffix("°F")
            .removeSuffix("C")
            .removeSuffix("F")
            .replace(',', '.')
            .trim()
        val value = numericText.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
        val celsius = if (fahrenheit) (value - 32.0) / 1.8 else value
        return ClimateTemperature.Celsius(celsius)
    }

    private val HEX_DIGITS = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'A', 'B', 'C', 'D', 'E', 'F',
    )

    private fun unsigned16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or
            (bytes[offset + 1].toInt() and 0xFF)

    private fun unsigned24(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            (bytes[offset + 2].toInt() and 0xFF)

    private fun signed16(bytes: ByteArray, offset: Int): Int =
        unsigned16(bytes, offset).toShort().toInt()
}

class ManualGearEstimator {
    private var displayedGear = "N"
    private var pendingGear: String? = null
    private var pendingSamples = 0
    private var invalidSamples = 0

    fun update(rawGearType: Int, speed: Int, rpm: Int): String {
        when (rawGearType) {
            2, 13 -> return selectImmediately("R")
            1, 3, 14, 15 -> return selectImmediately("N")
        }
        if (rpm < MIN_GEAR_RPM) return selectImmediately("N")

        val candidate = estimateNumericGear(speed, rpm)
        if (candidate == null) {
            pendingGear = null
            pendingSamples = 0
            invalidSamples++
            if (invalidSamples >= INVALID_SAMPLES_BEFORE_NEUTRAL) {
                displayedGear = "N"
            }
            return displayedGear
        }

        invalidSamples = 0
        if (candidate == displayedGear) {
            pendingGear = null
            pendingSamples = 0
            return displayedGear
        }

        if (candidate == pendingGear) {
            pendingSamples++
        } else {
            pendingGear = candidate
            pendingSamples = 1
        }
        if (pendingSamples >= MATCHING_SAMPLES_TO_CHANGE) {
            displayedGear = candidate
            pendingGear = null
            pendingSamples = 0
        }
        return displayedGear
    }

    private fun selectImmediately(gear: String): String {
        displayedGear = gear
        pendingGear = null
        pendingSamples = 0
        invalidSamples = 0
        return gear
    }

    private fun estimateNumericGear(speed: Int, rpm: Int): String? {
        if (speed in 1..MAX_CREEP_SPEED_KMH) return "1"
        if (speed < MIN_ESTIMATION_SPEED_KMH) return null
        val observedRatio = rpm.toDouble() / speed
        var bestIndex = 0
        var bestError = Double.POSITIVE_INFINITY
        for (index in A5_20_TDI_MANUAL_RATIOS.indices) {
            val expected = A5_20_TDI_MANUAL_RATIOS[index]
            val error = kotlin.math.abs(observedRatio - expected) / expected
            if (error < bestError) {
                bestError = error
                bestIndex = index
            }
        }
        return GEAR_LABELS[bestIndex].takeIf { bestError <= MAX_RELATIVE_ERROR }
    }

    fun expectedRatio(gear: String): Double? = gear.toIntOrNull()
        ?.takeIf { it in 1..A5_20_TDI_MANUAL_RATIOS.size }
        ?.let { A5_20_TDI_MANUAL_RATIOS[it - 1] }

    private companion object {
        const val MIN_ESTIMATION_SPEED_KMH = 4
        const val MAX_CREEP_SPEED_KMH = 10
        const val MIN_GEAR_RPM = 900
        const val MAX_RELATIVE_ERROR = .16
        const val MATCHING_SAMPLES_TO_CHANGE = 2
        const val INVALID_SAMPLES_BEFORE_NEUTRAL = 4

        // Expected engine RPM per km/h for the longitudinal Audi 0B1 six-speed
        // manual profile. Gears 1-3 are calibrated from the recorded A5 trip;
        // gears 4-6 follow the 0B1 ratio progression for the 2.0 TDI.
        val A5_20_TDI_MANUAL_RATIOS = doubleArrayOf(115.0, 61.0, 38.5, 29.0, 23.0, 18.2)
        val GEAR_LABELS = arrayOf("1", "2", "3", "4", "5", "6")
    }
}

class GearTelemetryCoordinator(
    private val estimator: ManualGearEstimator = ManualGearEstimator(),
) {
    private var currentGear = "N"
    private var inconsistent = false

    fun update(sample: DrivingSample): String =
        update(sample.rawGearType, sample.speed, sample.rpm)

    fun update(rawGearType: Int, speed: Int, rpm: Int): String {
        val previous = currentGear
        val next = estimator.update(rawGearType, speed, rpm)
        currentGear = next
        val explicitGear = isExplicitGearType(rawGearType)
        val recognizedInconsistency = !explicitGear &&
            speed >= 4 && rpm >= 900 && next == "N" && previous != "N"
        if (next != "N" || explicitGear) inconsistent = false
        if (recognizedInconsistency) inconsistent = true
        return next
    }

    fun updateDetailed(sample: DrivingSample): GearTelemetryUpdate {
        val previous = currentGear
        val next = estimator.update(sample.rawGearType, sample.speed, sample.rpm)
        currentGear = next
        val ratio = sample.speed.takeIf { it > 0 }?.let { sample.rpm.toDouble() / it }
        val explicitGear = isExplicitGearType(sample.rawGearType)
        val recognizedInconsistency = !explicitGear &&
            sample.speed >= 4 && sample.rpm >= 900 && next == "N" && previous != "N"
        val transition = when {
            recognizedInconsistency && !inconsistent -> GearDecision.Inconsistency(
                previousGear = previous,
                speedKmh = sample.speed,
                rpm = sample.rpm,
                observedRatio = ratio,
                expectedRatio = estimator.expectedRatio(previous),
            )
            next != previous -> GearDecision.Change(
                previousGear = previous,
                gear = next,
                speedKmh = sample.speed,
                rpm = sample.rpm,
                observedRatio = ratio,
                expectedRatio = estimator.expectedRatio(next),
            )
            else -> null
        }
        if (next != "N" || explicitGear) inconsistent = false
        if (recognizedInconsistency) inconsistent = true
        return GearTelemetryUpdate(next, transition)
    }

    private fun isExplicitGearType(rawGearType: Int): Boolean = when (rawGearType) {
        1, 2, 3, 13, 14, 15 -> true
        else -> false
    }
}

data class GearTelemetryUpdate(val gear: String, val transition: GearDecision?)

sealed interface GearDecision {
    data class Change(
        val previousGear: String,
        val gear: String,
        val speedKmh: Int,
        val rpm: Int,
        val observedRatio: Double?,
        val expectedRatio: Double?,
    ) : GearDecision

    data class Inconsistency(
        val previousGear: String,
        val speedKmh: Int,
        val rpm: Int,
        val observedRatio: Double?,
        val expectedRatio: Double?,
    ) : GearDecision
}

object TripConsumptionEstimator {
    fun fuelFlowLitresPerHour(
        speed: Int,
        rpm: Int,
        decelerationFuelCutoff: Boolean = false,
        acOn: Boolean = false,
        outsideTempCelsius: Double? = null,
        coldStartMultiplier: Double = 1.0,
    ): Double {
        if (rpm <= ENGINE_OFF_RPM) return 0.0
        if (decelerationFuelCutoff) return 0.0
        val baseFlowLitresPerHour = if (speed <= MOVING_SPEED_KMH) {
            IDLE_FUEL_FLOW_LPH
        } else {
            val consumptionLitresPer100Km = vehicleCruiseReference(speed, rpm)
                ?: (BASE_CONSUMPTION_L_PER_100_KM + rpm.toDouble() / RPM_REFERENCE)
            maxOf(IDLE_FUEL_FLOW_LPH, consumptionLitresPer100Km * speed / 100.0)
        }
        val warmupScale = coldStartMultiplier.takeIf { it.isFinite() }?.coerceAtLeast(1.0) ?: 1.0
        val acLoadLitresPerHour = if (acOn) {
            acCompressorLoadLitresPerHour(outsideTempCelsius)
        } else {
            0.0
        }
        return baseFlowLitresPerHour * warmupScale + acLoadLitresPerHour
    }

    internal fun acCompressorLoadLitresPerHour(outsideTempCelsius: Double?): Double {
        val temp = outsideTempCelsius?.takeIf { it.isFinite() }
            ?: return DEFAULT_AC_LOAD_LPH
        val coolingFraction = (
            (temp - AC_LOW_LOAD_TEMP_C) / (AC_HIGH_LOAD_TEMP_C - AC_LOW_LOAD_TEMP_C)
            ).coerceIn(0.0, 1.0)
        return MIN_AC_LOAD_LPH + (MAX_AC_LOAD_LPH - MIN_AC_LOAD_LPH) * coolingFraction
    }

    private fun vehicleCruiseReference(speed: Int, rpm: Int): Double? {
        if (speed < REFERENCE_POINTS.first().speedKmh) return null
        val boundedSpeed = speed.coerceAtMost(REFERENCE_POINTS.last().speedKmh)
        val upperIndex = if (boundedSpeed > LAST_REGULAR_REFERENCE_SPEED_KMH) {
            REFERENCE_POINTS.lastIndex
        } else {
            ((boundedSpeed - FIRST_REFERENCE_SPEED_KMH + 9) / 10).coerceAtLeast(1)
        }
        val lower = REFERENCE_POINTS[upperIndex - 1]
        val upper = REFERENCE_POINTS[upperIndex]
        val interpolation = (boundedSpeed - lower.speedKmh).toDouble() /
            (upper.speedKmh - lower.speedKmh)
        val baseConsumption = lower.consumptionLitresPer100Km +
            (upper.consumptionLitresPer100Km - lower.consumptionLitresPer100Km) * interpolation
        val sixthGearRpm = 1_000.0 * speed / SIXTH_GEAR_KMH_PER_1_000_RPM
        val regimeRatio = (rpm / sixthGearRpm).coerceIn(MIN_REGIME_RATIO, MAX_REGIME_RATIO)
        return baseConsumption * regimeRatio.pow(REGIME_EXPONENT)
    }

    private const val ENGINE_OFF_RPM = 500
    private const val MOVING_SPEED_KMH = 1
    private const val IDLE_FUEL_FLOW_LPH = .7
    private const val BASE_CONSUMPTION_L_PER_100_KM = 3.2
    private const val RPM_REFERENCE = 1_800.0
    private const val DEFAULT_AC_LOAD_LPH = .25
    private const val MIN_AC_LOAD_LPH = .15
    private const val MAX_AC_LOAD_LPH = .38
    private const val AC_LOW_LOAD_TEMP_C = 18.0
    private const val AC_HIGH_LOAD_TEMP_C = 32.0
    private const val SIXTH_GEAR_KMH_PER_1_000_RPM = 54.798
    private const val REGIME_EXPONENT = .22
    private const val MIN_REGIME_RATIO = .75
    private const val MAX_REGIME_RATIO = 1.6
    private const val FIRST_REFERENCE_SPEED_KMH = 20
    private const val LAST_REGULAR_REFERENCE_SPEED_KMH = 210
    private val REFERENCE_POINTS = arrayOf(
        ReferencePoint(20, 5.4),
        ReferencePoint(30, 5.2),
        ReferencePoint(40, 4.9),
        ReferencePoint(50, 4.5),
        ReferencePoint(60, 4.2),
        ReferencePoint(70, 4.0),
        ReferencePoint(80, 3.9),
        ReferencePoint(90, 4.0),
        ReferencePoint(100, 4.3),
        ReferencePoint(110, 4.8),
        ReferencePoint(120, 5.6),
        ReferencePoint(130, 6.67),
        ReferencePoint(140, 7.73),
        ReferencePoint(150, 8.8),
        ReferencePoint(160, 10.07),
        ReferencePoint(170, 11.33),
        ReferencePoint(180, 12.6),
        ReferencePoint(190, 14.13),
        ReferencePoint(200, 15.67),
        ReferencePoint(210, 17.2),
        ReferencePoint(A5_MANUFACTURER_MAX_SPEED_KMH, 17.5),
    )

    private data class ReferencePoint(
        val speedKmh: Int,
        val consumptionLitresPer100Km: Double,
    )
}

/**
 * Detects sustained deceleration while engaged in gear (Deceleration Fuel
 * Cut-Off, DFCO), where modern 2.0 TDI injection drops to 0.0 L/h.
 *
 * Requires at least a 2 km/h drop within a short sliding window to ignore
 * integer CAN speed quantization jitter, verifies an in-gear speed/RPM ratio
 * to exclude neutral coasting, and deactivates immediately on any speed rise
 * or once speed holds flat beyond the hold timeout.
 */
internal class DecelerationFuelCutoffDetector {
    private val recentSamples = ArrayDeque<SpeedSample>()
    private var previousSpeedKmh: Int? = null
    private var lastObservationAtMs: Long? = null
    private var lastDropAtMs: Long? = null
    private var active = false

    fun observe(speedKmh: Int, rpm: Int, elapsedRealtimeMs: Long): Boolean {
        val currentSpeed = speedKmh.coerceAtLeast(0)
        val previousTime = lastObservationAtMs
        if (
            previousTime != null &&
            (elapsedRealtimeMs < previousTime ||
                elapsedRealtimeMs - previousTime > MAX_OBSERVATION_GAP_MS)
        ) {
            reset()
        }
        lastObservationAtMs = elapsedRealtimeMs

        val previousSpeed = previousSpeedKmh
        previousSpeedKmh = currentSpeed

        if (!isInGearAboveRecoveryRpm(currentSpeed, rpm)) {
            recentSamples.clear()
            active = false
            lastDropAtMs = null
            return false
        }

        recentSamples.addLast(SpeedSample(elapsedRealtimeMs, currentSpeed))
        while (
            recentSamples.isNotEmpty() &&
            elapsedRealtimeMs - recentSamples.first().elapsedRealtimeMs > DECEL_WINDOW_MS
        ) {
            recentSamples.removeFirst()
        }

        if (previousSpeed != null && currentSpeed > previousSpeed) {
            active = false
            lastDropAtMs = null
            return false
        }

        val recentPeakSpeed = recentSamples.maxOfOrNull { it.speedKmh } ?: currentSpeed
        val isDroppingNow = previousSpeed != null && currentSpeed < previousSpeed
        if (currentSpeed <= recentPeakSpeed - MIN_SPEED_DROP_KMH) {
            if (!active || isDroppingNow) {
                lastDropAtMs = elapsedRealtimeMs
            }
            active = true
        } else if (active && isDroppingNow) {
            lastDropAtMs = elapsedRealtimeMs
        }

        val dropTime = lastDropAtMs
        if (active && (dropTime == null || elapsedRealtimeMs - dropTime > HOLD_TIMEOUT_MS)) {
            active = false
            lastDropAtMs = null
        }
        return active
    }

    fun isActive(): Boolean = active

    fun reset() {
        recentSamples.clear()
        previousSpeedKmh = null
        lastObservationAtMs = null
        lastDropAtMs = null
        active = false
    }

    private fun isInGearAboveRecoveryRpm(speedKmh: Int, rpm: Int): Boolean {
        if (speedKmh < MIN_DFCO_SPEED_KMH || rpm < MIN_DFCO_RPM) return false
        val kmhPer1000Rpm = speedKmh * 1_000.0 / rpm
        return kmhPer1000Rpm in MIN_IN_GEAR_KMH_PER_1000_RPM..MAX_IN_GEAR_KMH_PER_1000_RPM
    }

    private data class SpeedSample(
        val elapsedRealtimeMs: Long,
        val speedKmh: Int,
    )

    private companion object {
        const val MIN_DFCO_SPEED_KMH = 15
        const val MIN_DFCO_RPM = 1_250
        const val MIN_IN_GEAR_KMH_PER_1000_RPM = 7.0
        const val MAX_IN_GEAR_KMH_PER_1000_RPM = 62.0
        const val MIN_SPEED_DROP_KMH = 2
        const val DECEL_WINDOW_MS = 1_500L
        const val HOLD_TIMEOUT_MS = 1_500L
        const val MAX_OBSERVATION_GAP_MS = 2_000L
    }
}

/**
 * Estimates cold-start fuel enrichment from soak time before startup,
 * ambient temperature, and accumulated engine-running time in the current trip.
 */
internal object ColdStartWarmupModel {
    fun coldStartFractionFromSoak(soakMs: Long?): Double {
        val elapsed = soakMs ?: return 1.0
        if (elapsed <= WARM_SOAK_MS) return 0.0
        if (elapsed >= COLD_SOAK_MS) return 1.0
        return (elapsed - WARM_SOAK_MS).toDouble() / (COLD_SOAK_MS - WARM_SOAK_MS)
    }

    fun multiplier(
        outsideTempCelsius: Double?,
        engineRunningElapsedMs: Long,
        initialColdnessFraction: Double,
    ): Double {
        val coldness = initialColdnessFraction.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0)
            ?: return 1.0
        if (coldness <= 0.0) return 1.0
        val temp = outsideTempCelsius?.takeIf { it.isFinite() } ?: return 1.0
        val remaining = (
            1.0 - engineRunningElapsedMs.coerceAtLeast(0L).toDouble() / WARMUP_DURATION_MS
            ).coerceIn(0.0, 1.0)
        if (remaining <= 0.0) return 1.0
        val ambientColdFactor = (
            (WARM_AMBIENT_TEMP_C - temp) / (WARM_AMBIENT_TEMP_C - COLD_AMBIENT_TEMP_C)
            ).coerceIn(0.0, 1.0)
        val maxBonus = MIN_COLD_START_BONUS +
            (MAX_COLD_START_BONUS - MIN_COLD_START_BONUS) * ambientColdFactor
        return 1.0 + maxBonus * coldness * remaining * remaining
    }

    /**
     * When real ECU coolant temperature is available from OBD2 (PID 01 05),
     * replaces the blind warm-up timer with the actual thermal state of the engine.
     */
    fun multiplierFromCoolantTemp(coolantTempCelsius: Double?): Double? {
        val coolant = coolantTempCelsius?.takeIf { it.isFinite() } ?: return null
        if (coolant >= WARM_COOLANT_TEMP_C) return 1.0
        val coldFraction = (
            (WARM_COOLANT_TEMP_C - coolant) / (WARM_COOLANT_TEMP_C - COLD_COOLANT_TEMP_C)
            ).coerceIn(0.0, 1.0)
        return 1.0 + MAX_COOLANT_COLD_BONUS * coldFraction
    }

    private const val WARM_SOAK_MS = 15 * 60_000L
    private const val COLD_SOAK_MS = 90 * 60_000L
    private const val WARMUP_DURATION_MS = 8 * 60_000L
    private const val COLD_AMBIENT_TEMP_C = 5.0
    private const val WARM_AMBIENT_TEMP_C = 25.0
    private const val MIN_COLD_START_BONUS = .08
    private const val MAX_COLD_START_BONUS = .22
    private const val COLD_COOLANT_TEMP_C = 20.0
    private const val WARM_COOLANT_TEMP_C = 80.0
    private const val MAX_COOLANT_COLD_BONUS = .20
}

/**
 * Adds a conservative share of the energy needed to regain speed. A small
 * hysteresis prevents integer CAN speed jitter from charging it repeatedly.
 */
class PositiveAccelerationFuelEstimator {
    private var referenceSpeedKmh: Int? = null

    fun observe(speedKmh: Int): Double {
        val current = speedKmh.coerceAtLeast(0)
        val reference = referenceSpeedKmh
        if (reference == null) {
            referenceSpeedKmh = current
            return 0.0
        }
        if (current <= reference - SPEED_DROP_TO_RESET_KMH) {
            referenceSpeedKmh = current
            return 0.0
        }
        if (current <= reference) return 0.0
        referenceSpeedKmh = current
        val fromMetresPerSecond = reference / 3.6
        val toMetresPerSecond = current / 3.6
        val kineticEnergyJoules = VEHICLE_MASS_KG *
            (toMetresPerSecond * toMetresPerSecond -
                fromMetresPerSecond * fromMetresPerSecond) / 2.0
        return kineticEnergyJoules /
            (DIESEL_ENERGY_JOULES_PER_LITRE * DRIVETRAIN_EFFICIENCY) *
            ACCELERATION_ENERGY_ATTRIBUTION
    }

    private companion object {
        const val SPEED_DROP_TO_RESET_KMH = 4
        const val VEHICLE_MASS_KG = 1_600.0
        const val DIESEL_ENERGY_JOULES_PER_LITRE = 35_800_000.0
        const val DRIVETRAIN_EFFICIENCY = .30
        const val ACCELERATION_ENERGY_ATTRIBUTION = .20
    }
}

data class FuelDistanceSegment(
    val distanceKm: Double,
    val fuelLitres: Double,
)

data class RecentConsumptionState(
    val completedSegments: List<FuelDistanceSegment> = emptyList(),
    val currentDistanceKm: Double = 0.0,
    val currentFuelLitres: Double = 0.0,
)

fun RecentConsumptionState.encode(): String {
    val segments = completedSegments.joinToString(";") { "${it.distanceKm},${it.fuelLitres}" }
    return "$segments|$currentDistanceKm,$currentFuelLitres"
}

fun decodeRecentConsumptionState(encoded: String?): RecentConsumptionState {
    if (encoded.isNullOrBlank()) return RecentConsumptionState()
    val sections = encoded.split('|', limit = 2)
    val completed = sections.firstOrNull().orEmpty().split(';').mapNotNull { value ->
        if (value.isBlank()) return@mapNotNull null
        val fields = value.split(',', limit = 2)
        val distance = fields.getOrNull(0)?.toDoubleOrNull()
        val fuel = fields.getOrNull(1)?.toDoubleOrNull()
        if (distance == null || fuel == null || !distance.isFinite() || !fuel.isFinite() ||
            distance < 0.0 || fuel < 0.0
        ) null else FuelDistanceSegment(distance, fuel)
    }
    val current = sections.getOrNull(1).orEmpty().split(',', limit = 2)
    return RecentConsumptionState(
        completedSegments = completed,
        currentDistanceKm = current.getOrNull(0)?.toDoubleOrNull()?.takeIf {
            it.isFinite() && it >= 0.0
        } ?: 0.0,
        currentFuelLitres = current.getOrNull(1)?.toDoubleOrNull()?.takeIf {
            it.isFinite() && it >= 0.0
        } ?: 0.0,
    )
}

class RecentConsumptionTracker(initialState: RecentConsumptionState = RecentConsumptionState()) {
    private val completedSegments = ArrayDeque<FuelDistanceSegment>()
    private var currentDistanceKm = initialState.currentDistanceKm.validMetric()
    private var currentFuelLitres = initialState.currentFuelLitres.validMetric()
    private var completedDistanceKm = 0.0
    private var completedFuelLitres = 0.0

    init {
        initialState.completedSegments.forEach { segment ->
            val distance = segment.distanceKm.validMetric()
            val fuel = segment.fuelLitres.validMetric()
            if (distance > 0.0 || fuel > 0.0) addCompleted(FuelDistanceSegment(distance, fuel))
        }
        trimToWindow()
    }

    fun add(distanceKm: Double, fuelLitres: Double) {
        currentDistanceKm += distanceKm.validMetric()
        currentFuelLitres += fuelLitres.validMetric()
        if (currentDistanceKm >= SEGMENT_DISTANCE_KM) {
            addCompleted(FuelDistanceSegment(currentDistanceKm, currentFuelLitres))
            currentDistanceKm = 0.0
            currentFuelLitres = 0.0
            trimToWindow()
        }
    }

    fun averageConsumption(): Double {
        val distance = completedDistanceKm + currentDistanceKm
        val fuel = completedFuelLitres + currentFuelLitres
        return if (distance > 0.0) fuel / distance * 100.0 else 0.0
    }

    fun distanceKm(): Double = completedDistanceKm + currentDistanceKm

    fun state(): RecentConsumptionState = RecentConsumptionState(
        completedSegments = completedSegments.toList(),
        currentDistanceKm = currentDistanceKm,
        currentFuelLitres = currentFuelLitres,
    )

    private fun trimToWindow() {
        var totalDistance = completedDistanceKm + currentDistanceKm
        while (completedSegments.isNotEmpty() && totalDistance > WINDOW_DISTANCE_KM) {
            val overflow = totalDistance - WINDOW_DISTANCE_KM
            val first = completedSegments.removeFirst()
            completedDistanceKm -= first.distanceKm
            completedFuelLitres -= first.fuelLitres
            if (first.distanceKm > overflow) {
                val retainedRatio = (first.distanceKm - overflow) / first.distanceKm
                val retained = FuelDistanceSegment(
                    distanceKm = first.distanceKm - overflow,
                    fuelLitres = first.fuelLitres * retainedRatio,
                )
                completedSegments.addFirst(retained)
                completedDistanceKm += retained.distanceKm
                completedFuelLitres += retained.fuelLitres
                totalDistance = WINDOW_DISTANCE_KM
            } else {
                totalDistance -= first.distanceKm
            }
        }
    }

    private fun addCompleted(segment: FuelDistanceSegment) {
        completedSegments.addLast(segment)
        completedDistanceKm += segment.distanceKm
        completedFuelLitres += segment.fuelLitres
    }

    private companion object {
        const val SEGMENT_DISTANCE_KM = .25
        const val WINDOW_DISTANCE_KM = 20.0
    }
}

data class RangeConsumptionState(
    val learnedConsumption: Double = DEFAULT_RANGE_CONSUMPTION_L_PER_100_KM,
    val pendingSegmentDistanceKm: Double = 0.0,
    val pendingSegmentFuelLitres: Double = 0.0,
)

/**
 * Keeps distance-to-empty independent from the volatile consumption average at
 * the start of a journey. The learned baseline changes only after a meaningful
 * driven distance, while the latest 20 km gain influence progressively.
 */
class RangeConsumptionEstimator(
    initialState: RangeConsumptionState = RangeConsumptionState(),
    baselineConsumption: Double? = null,
) {
    private var learnedConsumption = initialState.learnedConsumption
        .takeIf { it.isFinite() }
        ?.coerceIn(MIN_CONSUMPTION, MAX_CONSUMPTION)
        ?: DEFAULT_CONSUMPTION
    private var pendingSegmentDistanceKm = initialState.pendingSegmentDistanceKm.validMetric()
    private var pendingSegmentFuelLitres = initialState.pendingSegmentFuelLitres.validMetric()
    private val baselineConsumption = baselineConsumption
        ?.takeIf { it.isFinite() }
        ?.coerceIn(MIN_CONSUMPTION, MAX_CONSUMPTION)
        ?: learnedConsumption

    fun add(distanceKm: Double, fuelLitres: Double): List<Pair<Double, Double>> {
        var changes: MutableList<Pair<Double, Double>>? = null
        var remainingDistanceKm = distanceKm.validMetric()
        var remainingFuelLitres = fuelLitres.validMetric()
        if (remainingDistanceKm <= 0.0) {
            pendingSegmentFuelLitres += remainingFuelLitres
            return emptyList()
        }

        while (remainingDistanceKm > 0.0) {
            val distanceToBoundary = LEARNING_SEGMENT_KM - pendingSegmentDistanceKm
            val segmentDistance = minOf(remainingDistanceKm, distanceToBoundary)
            val segmentFuel = remainingFuelLitres * segmentDistance / remainingDistanceKm
            pendingSegmentDistanceKm += segmentDistance
            pendingSegmentFuelLitres += segmentFuel
            remainingDistanceKm -= segmentDistance
            remainingFuelLitres = (remainingFuelLitres - segmentFuel).coerceAtLeast(0.0)

            if (pendingSegmentDistanceKm >= LEARNING_SEGMENT_KM) {
                learnCompletedSegment()?.let { change ->
                    val target = changes ?: mutableListOf<Pair<Double, Double>>().also {
                        changes = it
                    }
                    target += change
                }
            }
        }
        return changes.orEmpty()
    }

    fun estimate(recentConsumption: Double, recentDistanceKm: Double): Double {
        val recent = recentConsumption.takeIf { it.isFinite() && it > 0.0 }
            ?.coerceIn(MIN_CONSUMPTION, MAX_CONSUMPTION)
            ?: return baselineConsumption
        val progress = (recentDistanceKm.validMetric() / FULL_RECENT_INFLUENCE_KM).coerceIn(0.0, 1.0)
        val recentWeight = progress * if (recent >= baselineConsumption) {
            MAX_RECENT_WEIGHT
        } else {
            MAX_RECENT_DOWNWARD_WEIGHT
        }
        return (baselineConsumption * (1.0 - recentWeight) + recent * recentWeight)
            .coerceIn(MIN_CONSUMPTION, MAX_CONSUMPTION)
    }

    fun baselineConsumption(): Double = baselineConsumption

    fun state(): RangeConsumptionState = RangeConsumptionState(
        learnedConsumption = learnedConsumption,
        pendingSegmentDistanceKm = pendingSegmentDistanceKm,
        pendingSegmentFuelLitres = pendingSegmentFuelLitres,
    )

    private fun learnCompletedSegment(): Pair<Double, Double>? {
        val previous = learnedConsumption
        val observed = (pendingSegmentFuelLitres / pendingSegmentDistanceKm * 100.0)
            .takeIf { it.isFinite() }
            ?.coerceIn(MIN_CONSUMPTION, MAX_CONSUMPTION)
            ?: learnedConsumption
        learnedConsumption = (
            learnedConsumption * (1.0 - LEARNING_WEIGHT) + observed * LEARNING_WEIGHT
            ).coerceIn(MIN_CONSUMPTION, MAX_CONSUMPTION)
        pendingSegmentDistanceKm = 0.0
        pendingSegmentFuelLitres = 0.0
        return (previous to learnedConsumption).takeIf {
            kotlin.math.abs(it.second - it.first) >= MATERIAL_LEARNING_CHANGE
        }
    }

    private companion object {
        const val DEFAULT_CONSUMPTION = DEFAULT_RANGE_CONSUMPTION_L_PER_100_KM
        const val MIN_CONSUMPTION = 4.5
        const val MAX_CONSUMPTION = 15.0
        const val LEARNING_SEGMENT_KM = 1.0
        const val LEARNING_WEIGHT = .1
        const val FULL_RECENT_INFLUENCE_KM = 10.0
        const val MAX_RECENT_WEIGHT = .6
        const val MAX_RECENT_DOWNWARD_WEIGHT = .25
        const val MATERIAL_LEARNING_CHANGE = .001
    }
}

class TripDistanceAccumulator(initialDistanceKm: Double = 0.0) {
    private var lastElapsedRealtimeMs: Long? = null
    private var previousSpeedKmh = 0
    private var distanceKm = initialDistanceKm.coerceAtLeast(0.0)

    fun advance(speedKmh: Int, elapsedRealtimeMs: Long): Double {
        val previousElapsed = lastElapsedRealtimeMs
        if (previousElapsed != null && elapsedRealtimeMs >= previousElapsed) {
            val elapsedMs = elapsedRealtimeMs - previousElapsed
            distanceKm += previousSpeedKmh * elapsedMs / 3_600_000.0
        }
        lastElapsedRealtimeMs = elapsedRealtimeMs
        previousSpeedKmh = validVehicleSpeedKmh(speedKmh) ?: 0
        return distanceKm
    }
}

data class TripMetricsSnapshot(
    val startedAtElapsedMs: Long?,
    val elapsedMs: Long,
    val distanceKm: Double,
    val averageConsumption: Double,
    val recentConsumption: Double,
    val fuelUsedLitres: Double,
    val confirmedCanFuelUsedLitres: Double,
    val observedCanConsumption: Double,
    val virtualFuelLitres: Double,
    val estimatedRangeKm: Int,
    val movingElapsedMs: Long,
    val maximumSpeedKmh: Int,
    val initialObservedFuelLitres: Int?,
    val currentObservedFuelLitres: Int?,
) {
    val statistics: JourneyStatisticsSnapshot
        get() = journeyStatistics(
            elapsedMs = elapsedMs,
            movingElapsedMs = movingElapsedMs,
            distanceKm = distanceKm,
            maximumSpeedKmh = maximumSpeedKmh,
            fuelUsedLitres = fuelUsedLitres,
            confirmedCanFuelUsedLitres = confirmedCanFuelUsedLitres,
            calculatedConsumption = averageConsumption,
            observedCanConsumption = observedCanConsumption,
            initialObservedFuelLitres = initialObservedFuelLitres,
            currentObservedFuelLitres = currentObservedFuelLitres,
        )
}

data class TripSessionState(
    val startedAtElapsedMs: Long? = null,
    val distanceKm: Double = 0.0,
    val fuelUsedLitres: Double = 0.0,
    val confirmedCanFuelUsedLitres: Double = 0.0,
    val virtualFuelLitres: Double = 0.0,
    val calibrationFactor: Double = 1.0,
    val lastFuelLitres: Int? = null,
    val calibrationAnchorFuelLitres: Int? = null,
    val uncalibratedFuelSinceAnchorLitres: Double = 0.0,
    val calibrationEvidenceLitres: Double = 0.0,
    val recentConsumptionState: RecentConsumptionState = RecentConsumptionState(),
    val rangeConsumptionState: RangeConsumptionState = RangeConsumptionState(),
    val rangeBaselineConsumption: Double? = null,
    val movingElapsedMs: Long = 0L,
    val maximumSpeedKmh: Int = 0,
    val initialObservedFuelLitres: Int? = null,
    val currentObservedFuelLitres: Int? = null,
    val engineRunningElapsedMs: Long = 0L,
    val coldStartFraction: Double = 0.0,
)

/**
 * Keeps short-lived tank movement out of consumption calibration. A different
 * integer fuel level only becomes trustworthy after it remains unchanged for
 * both a minimum time and a minimum driven distance. Any rebound restarts the
 * candidate window, while the last stable level remains the reference.
 */
internal class CalibrationFuelLevelStabilizer(
    initialStableFuelLitres: Int? = null,
    private val requiredStableMs: Long = REQUIRED_STABLE_MS,
    private val requiredStableDistanceKm: Double = REQUIRED_STABLE_DISTANCE_KM,
    private val maximumObservationGapMs: Long = MAXIMUM_OBSERVATION_GAP_MS,
) {
    private var stableFuelLitres = initialStableFuelLitres?.takeIf { it > 0 }
    private var candidateFuelLitres: Int? = null
    private var candidateStartedAtMs = 0L
    private var candidateStartedAtDistanceKm = 0.0
    private var lastObservationAtMs: Long? = null

    fun observe(fuelLitres: Int, elapsedRealtimeMs: Long, distanceKm: Double): Int? {
        if (fuelLitres <= 0) {
            invalidateObservation()
            return stableFuelLitres
        }
        val previousObservationAtMs = lastObservationAtMs
        lastObservationAtMs = elapsedRealtimeMs
        if (
            previousObservationAtMs != null &&
            (elapsedRealtimeMs < previousObservationAtMs ||
                elapsedRealtimeMs - previousObservationAtMs > maximumObservationGapMs)
        ) {
            clearCandidate()
        }
        if (fuelLitres == stableFuelLitres) {
            clearCandidate()
            return stableFuelLitres
        }
        if (
            candidateFuelLitres != fuelLitres ||
            elapsedRealtimeMs < candidateStartedAtMs ||
            distanceKm < candidateStartedAtDistanceKm
        ) {
            candidateFuelLitres = fuelLitres
            candidateStartedAtMs = elapsedRealtimeMs
            candidateStartedAtDistanceKm = distanceKm
            return stableFuelLitres
        }
        val stableLongEnough = elapsedRealtimeMs - candidateStartedAtMs >= requiredStableMs
        val stableFarEnough = distanceKm - candidateStartedAtDistanceKm >= requiredStableDistanceKm
        if (stableLongEnough && stableFarEnough) {
            stableFuelLitres = fuelLitres
            clearCandidate()
        }
        return stableFuelLitres
    }

    fun reset(stableFuelLitres: Int? = null) {
        this.stableFuelLitres = stableFuelLitres?.takeIf { it > 0 }
        lastObservationAtMs = null
        clearCandidate()
    }

    fun invalidateObservation() {
        lastObservationAtMs = null
        clearCandidate()
    }

    private fun clearCandidate() {
        candidateFuelLitres = null
        candidateStartedAtMs = 0L
        candidateStartedAtDistanceKm = 0.0
    }

    private companion object {
        const val REQUIRED_STABLE_MS = 120_000L
        const val REQUIRED_STABLE_DISTANCE_KM = 2.0
        const val MAXIMUM_OBSERVATION_GAP_MS = 20_000L
    }
}

class TripSessionTracker(
    initialState: TripSessionState = TripSessionState(),
    private val refuelDetector: ConfirmedRefuelDetector? =
        ConfirmedRefuelDetector(initialState.lastFuelLitres),
) {
    private var startedAtElapsedMs = initialState.startedAtElapsedMs?.takeIf { it >= 0L }
    private var lastElapsedRealtimeMs: Long? = null
    private var speedKmh = 0
    private var rpm = 0
    private var lastTelemetryElapsedMs: Long? = null
    private var distanceKm = initialState.distanceKm.validMetric()
    private var fuelUsedLitres = initialState.fuelUsedLitres.validMetric()
    private var confirmedCanFuelUsedLitres = initialState.confirmedCanFuelUsedLitres.validMetric()
    private var virtualFuelLitres = initialState.virtualFuelLitres.validMetric()
    private var calibrationFactor = initialState.calibrationFactor
        .takeIf { it.isFinite() }?.coerceIn(MIN_CALIBRATION_FACTOR, MAX_CALIBRATION_FACTOR) ?: 1.0
    private var lastFuelLitres = initialState.lastFuelLitres?.takeIf { it > 0 }
    private var calibrationAnchorFuelLitres = initialState.calibrationAnchorFuelLitres?.takeIf { it > 0 }
    private var uncalibratedFuelSinceAnchorLitres = initialState.uncalibratedFuelSinceAnchorLitres.validMetric()
    private var calibrationEvidenceLitres = initialState.calibrationEvidenceLitres.validMetric()
    private val calibrationFuelLevelStabilizer = CalibrationFuelLevelStabilizer(
        initialState.calibrationAnchorFuelLitres,
    )
    private val accelerationFuelEstimator = PositiveAccelerationFuelEstimator()
    private val decelerationFuelCutoffDetector = DecelerationFuelCutoffDetector()
    private val recentConsumption = RecentConsumptionTracker(initialState.recentConsumptionState)
    private val rangeEstimator = RangeConsumptionEstimator(
        initialState.rangeConsumptionState,
        initialState.rangeBaselineConsumption,
    )
    private var persistenceVersion = 0L
    private var movingElapsedMs = initialState.movingElapsedMs.coerceAtLeast(0L)
    private var engineRunningElapsedMs = initialState.engineRunningElapsedMs.coerceAtLeast(0L)
    private val coldStartFraction = initialState.coldStartFraction
        .takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
    private var acOn = false
    private var outsideTempCelsius: Double? = null
    private var obdFuelFlowLitresPerHour: Double? = null
    private var obdCoolantTempCelsius: Double? = null
    private var maximumSpeedKmh = validMaximumSpeedKmh(initialState.maximumSpeedKmh)
    private var initialObservedFuelLitres = initialState.initialObservedFuelLitres
        ?.takeIf { it > 0 }
    private var currentObservedFuelLitres = initialState.currentObservedFuelLitres
        ?.takeIf { it > 0 }

    @Synchronized
    fun onTelemetry(
        speedKmh: Int,
        rpm: Int,
        fuelLitres: Int,
        elapsedRealtimeMs: Long,
        acOn: Boolean = false,
        outsideTempCelsius: Double? = null,
        obdFuelFlowLitresPerHour: Double? = null,
        obdCoolantTempCelsius: Double? = null,
    ): TripMetricsSnapshot {
        val fuelDecision = refuelDetector?.observeDetailed(speedKmh, fuelLitres)
        return onTelemetryWithFuelDecision(
            speedKmh = speedKmh,
            rpm = rpm,
            fuelLitres = fuelLitres,
            elapsedRealtimeMs = elapsedRealtimeMs,
            fuelDecision = fuelDecision,
            acOn = acOn,
            outsideTempCelsius = outsideTempCelsius,
            obdFuelFlowLitresPerHour = obdFuelFlowLitresPerHour,
            obdCoolantTempCelsius = obdCoolantTempCelsius,
        )
    }

    @Synchronized
    fun onTelemetryWithFuelDecision(
        speedKmh: Int,
        rpm: Int,
        fuelLitres: Int,
        elapsedRealtimeMs: Long,
        fuelDecision: ConfirmedFuelLevelChange?,
        acOn: Boolean = false,
        outsideTempCelsius: Double? = null,
        obdFuelFlowLitresPerHour: Double? = null,
        obdCoolantTempCelsius: Double? = null,
    ): TripMetricsSnapshot {
        advanceTo(elapsedRealtimeMs)
        val nextSpeedKmh = validVehicleSpeedKmh(speedKmh) ?: 0
        val nextRpm = rpm.coerceAtLeast(0)
        val validObdFuel = obdFuelFlowLitresPerHour?.takeIf { it.isFinite() && it >= 0.0 }
        val accelerationFuel = accelerationFuelEstimator.observe(nextSpeedKmh)
        if (validObdFuel == null) {
            addAccelerationFuel(accelerationFuel)
        }
        decelerationFuelCutoffDetector.observe(nextSpeedKmh, nextRpm, elapsedRealtimeMs)
        this.speedKmh = nextSpeedKmh
        this.rpm = nextRpm
        this.acOn = acOn
        this.outsideTempCelsius = outsideTempCelsius?.takeIf { it.isFinite() }
        this.obdFuelFlowLitresPerHour = validObdFuel
        this.obdCoolantTempCelsius = obdCoolantTempCelsius?.takeIf { it.isFinite() }
        maximumSpeedKmh = maxOf(maximumSpeedKmh, this.speedKmh)
        lastTelemetryElapsedMs = elapsedRealtimeMs
        if (startedAtElapsedMs == null && this.speedKmh > 0) {
            startedAtElapsedMs = elapsedRealtimeMs
            persistenceVersion++
        }
        observeFuelLevel(fuelLitres, elapsedRealtimeMs, fuelDecision)
        return snapshot(elapsedRealtimeMs)
    }

    @Synchronized
    fun onTick(elapsedRealtimeMs: Long): TripMetricsSnapshot {
        advanceTo(elapsedRealtimeMs)
        return snapshot(elapsedRealtimeMs)
    }

    private fun advanceTo(elapsedRealtimeMs: Long) {
        val previousElapsed = lastElapsedRealtimeMs
        lastElapsedRealtimeMs = elapsedRealtimeMs
        if (previousElapsed == null || elapsedRealtimeMs < previousElapsed) return
        val telemetryExpiresAt = lastTelemetryElapsedMs?.plus(TELEMETRY_FRESHNESS_MS) ?: return
        val effectiveEnd = minOf(elapsedRealtimeMs, telemetryExpiresAt)
        val elapsedMs = (effectiveEnd - previousElapsed)
            .coerceIn(0L, MAX_INTEGRATION_INTERVAL_MS)
        if (elapsedMs <= 0L) return

        val elapsedHours = elapsedMs / 3_600_000.0
        if (speedKmh > MAX_IDLE_SPEED_KMH) movingElapsedMs += elapsedMs
        val warmupMultiplier = ColdStartWarmupModel.multiplierFromCoolantTemp(obdCoolantTempCelsius)
            ?: ColdStartWarmupModel.multiplier(
                outsideTempCelsius = outsideTempCelsius,
                engineRunningElapsedMs = engineRunningElapsedMs,
                initialColdnessFraction = coldStartFraction,
            )
        if (rpm > ENGINE_RUNNING_RPM_THRESHOLD) engineRunningElapsedMs += elapsedMs
        val distanceDeltaKm = speedKmh * elapsedHours
        val measuredObdFlow = obdFuelFlowLitresPerHour
        distanceKm += distanceDeltaKm
        if (measuredObdFlow != null) {
            val ecuFuelDelta = if (rpm <= ENGINE_RUNNING_RPM_THRESHOLD) {
                0.0
            } else {
                measuredObdFlow * elapsedHours
            }
            recordMeasuredFuel(
                measuredFuelLitres = ecuFuelDelta,
                distanceKm = distanceDeltaKm,
                countsTowardDistanceConsumption = speedKmh > MAX_IDLE_SPEED_KMH,
            )
        } else {
            val rawFuelDelta = TripConsumptionEstimator.fuelFlowLitresPerHour(
                speed = speedKmh,
                rpm = rpm,
                decelerationFuelCutoff = decelerationFuelCutoffDetector.isActive(),
                acOn = acOn,
                outsideTempCelsius = outsideTempCelsius,
                coldStartMultiplier = warmupMultiplier,
            ) * elapsedHours
            recordEstimatedFuel(
                rawFuelLitres = rawFuelDelta,
                distanceKm = distanceDeltaKm,
                countsTowardDistanceConsumption = speedKmh > MAX_IDLE_SPEED_KMH,
            )
        }
    }

    private fun addAccelerationFuel(rawFuelLitres: Double) {
        if (rawFuelLitres <= 0.0) return
        recordEstimatedFuel(rawFuelLitres, 0.0, countsTowardDistanceConsumption = true)
    }

    private fun recordMeasuredFuel(
        measuredFuelLitres: Double,
        distanceKm: Double,
        countsTowardDistanceConsumption: Boolean,
    ) {
        val validFuelLitres = measuredFuelLitres.validMetric()
        fuelUsedLitres += validFuelLitres
        if (virtualFuelLitres > 0.0) {
            virtualFuelLitres = (virtualFuelLitres - validFuelLitres).coerceAtLeast(0.0)
        }
        val distanceFuelLitres = validFuelLitres.takeIf {
            countsTowardDistanceConsumption
        } ?: 0.0
        recentConsumption.add(distanceKm, distanceFuelLitres)
        rangeEstimator.add(distanceKm, distanceFuelLitres)
        if (distanceKm > 0.0 || validFuelLitres > 0.0) persistenceVersion++
    }

    private fun recordEstimatedFuel(
        rawFuelLitres: Double,
        distanceKm: Double,
        countsTowardDistanceConsumption: Boolean,
    ) {
        val validRawFuelLitres = rawFuelLitres.validMetric()
        val calibratedFuelLitres = validRawFuelLitres * calibrationFactor
        fuelUsedLitres += calibratedFuelLitres
        if (calibrationAnchorFuelLitres != null) {
            uncalibratedFuelSinceAnchorLitres += validRawFuelLitres
        }
        if (virtualFuelLitres > 0.0) {
            virtualFuelLitres = (virtualFuelLitres - calibratedFuelLitres).coerceAtLeast(0.0)
        }
        val distanceFuelLitres = calibratedFuelLitres.takeIf {
            countsTowardDistanceConsumption
        } ?: 0.0
        recentConsumption.add(distanceKm, distanceFuelLitres)
        rangeEstimator.add(distanceKm, distanceFuelLitres)
        if (distanceKm > 0.0 || validRawFuelLitres > 0.0) persistenceVersion++
    }

    private fun observeFuelLevel(
        fuelLitres: Int,
        elapsedRealtimeMs: Long,
        fuelLevelChange: ConfirmedFuelLevelChange?,
    ) {
        if (fuelLitres <= 0) {
            calibrationFuelLevelStabilizer.invalidateObservation()
            return
        }
        val observedFuelBaselineBeforeUpdate = initialObservedFuelLitres
        var changed = false
        if (initialObservedFuelLitres == null) {
            initialObservedFuelLitres = fuelLitres
            changed = true
        }
        if (currentObservedFuelLitres != fuelLitres) {
            currentObservedFuelLitres = fuelLitres
            changed = true
        }
        if (virtualFuelLitres <= 0.0) {
            virtualFuelLitres = fuelLitres.toDouble()
            changed = true
        }
        if (calibrationAnchorFuelLitres == null) {
            calibrationAnchorFuelLitres = fuelLitres
            changed = true
        }

        var stableCalibrationFuelLitres = if (isCalibrationFuelLevel(fuelLitres)) {
            calibrationFuelLevelStabilizer.observe(fuelLitres, elapsedRealtimeMs, distanceKm)
        } else {
            calibrationFuelLevelStabilizer.reset()
            null
        }

        when (fuelLevelChange) {
            ConfirmedFuelLevelChange.Initialized -> {
                lastFuelLitres = fuelLitres
                changed = true
            }
            is ConfirmedFuelLevelChange.Drop -> {
                confirmedCanFuelUsedLitres += fuelLevelChange.litres
                lastFuelLitres = lastFuelLitres?.minus(fuelLevelChange.litres)
                changed = true
            }
            is ConfirmedFuelLevelChange.Refuel -> {
                // Keep the raw Trip fuel accounting continuous across refuelling.
                // Partial statistics reset separately to the new tank level.
                initialObservedFuelLitres = preservedObservedFuelBaseline(
                    observedFuelBaselineBeforeUpdate,
                    fuelLevelChange,
                )
                virtualFuelLitres = fuelLevelChange.fuelLitres.toDouble()
                lastFuelLitres = fuelLevelChange.fuelLitres
                calibrationFuelLevelStabilizer.reset(fuelLevelChange.fuelLitres)
                stableCalibrationFuelLitres = fuelLevelChange.fuelLitres
                changed = true
            }
            is ConfirmedFuelLevelChange.ConfirmationRequired,
            is ConfirmedFuelLevelChange.Rejected -> Unit
            null -> Unit
        }
        refuelDetector?.baselineFuelLitres()?.let { lastFuelLitres = it }
        changed = updateConsumptionCalibration(stableCalibrationFuelLitres) || changed
        if (changed) persistenceVersion++
    }

    private fun updateConsumptionCalibration(confirmedFuelLitres: Int?): Boolean {
        if (confirmedFuelLitres == null || !isCalibrationFuelLevel(confirmedFuelLitres)) {
            val changed = calibrationAnchorFuelLitres != null ||
                uncalibratedFuelSinceAnchorLitres > 0.0
            calibrationAnchorFuelLitres = null
            uncalibratedFuelSinceAnchorLitres = 0.0
            return changed
        }

        val anchor = calibrationAnchorFuelLitres
        if (anchor == null || !isCalibrationFuelLevel(anchor) || anchor < confirmedFuelLitres) {
            calibrationAnchorFuelLitres = confirmedFuelLitres
            uncalibratedFuelSinceAnchorLitres = 0.0
            return true
        }

        val observedDrop = anchor - confirmedFuelLitres
        if (observedDrop < CALIBRATION_DROP_LITRES || uncalibratedFuelSinceAnchorLitres <= 0.0) {
            return false
        }

        val observedFactor = (observedDrop / uncalibratedFuelSinceAnchorLitres)
            .coerceIn(MIN_CALIBRATION_FACTOR, MAX_CALIBRATION_FACTOR)
        val evidenceWeight = (observedDrop / (calibrationEvidenceLitres + observedDrop))
            .coerceIn(MIN_CALIBRATION_ADJUSTMENT_WEIGHT, MAX_CALIBRATION_ADJUSTMENT_WEIGHT)
        val weightedFactor = calibrationFactor +
            (observedFactor - calibrationFactor) * evidenceWeight
        val maximumStep = calibrationFactor * MAX_CALIBRATION_RELATIVE_STEP
        calibrationFactor = weightedFactor
            .coerceIn(calibrationFactor - maximumStep, calibrationFactor + maximumStep)
            .coerceIn(MIN_CALIBRATION_FACTOR, MAX_CALIBRATION_FACTOR)
        calibrationEvidenceLitres = (calibrationEvidenceLitres + observedDrop)
            .coerceAtMost(MAX_CALIBRATION_EVIDENCE_LITRES)
        virtualFuelLitres +=
            (confirmedFuelLitres - virtualFuelLitres) * VIRTUAL_FUEL_CORRECTION_WEIGHT
        calibrationAnchorFuelLitres = confirmedFuelLitres
        uncalibratedFuelSinceAnchorLitres = 0.0
        return true
    }

    private fun isCalibrationFuelLevel(fuelLitres: Int): Boolean {
        val margin = A5_FUEL_TANK_CAPACITY_LITRES * CALIBRATION_TANK_MARGIN_FRACTION
        return fuelLitres > margin && fuelLitres < A5_FUEL_TANK_CAPACITY_LITRES - margin
    }

    private fun snapshot(elapsedRealtimeMs: Long): TripMetricsSnapshot {
        val start = startedAtElapsedMs?.takeIf { it <= elapsedRealtimeMs }
        val tripConsumption = cappedConsumption(fuelUsedLitres, distanceKm)
        val recent = cappedConsumption(recentConsumption.averageConsumption())
        val rangeConsumptionEstimate = rangeEstimator.estimate(
            recentConsumption = recent,
            recentDistanceKm = recentConsumption.distanceKm(),
        )
        return TripMetricsSnapshot(
            startedAtElapsedMs = start,
            elapsedMs = start?.let { elapsedRealtimeMs - it } ?: 0L,
            distanceKm = distanceKm,
            averageConsumption = tripConsumption,
            recentConsumption = recent,
            fuelUsedLitres = fuelUsedLitres,
            confirmedCanFuelUsedLitres = confirmedCanFuelUsedLitres,
            observedCanConsumption = if (distanceKm > 0.0) {
                (confirmedCanFuelUsedLitres / distanceKm * 100.0).validMetric()
            } else 0.0,
            virtualFuelLitres = virtualFuelLitres,
            estimatedRangeKm = if (virtualFuelLitres > 0.0) {
                kotlin.math.round(virtualFuelLitres / rangeConsumptionEstimate * 100.0).toInt()
            } else 0,
            movingElapsedMs = movingElapsedMs,
            maximumSpeedKmh = maximumSpeedKmh,
            initialObservedFuelLitres = initialObservedFuelLitres,
            currentObservedFuelLitres = currentObservedFuelLitres,
        )
    }

    @Synchronized
    fun persistenceVersion(): Long = persistenceVersion

    @Synchronized
    fun state(): TripSessionState = TripSessionState(
        startedAtElapsedMs = startedAtElapsedMs,
        distanceKm = distanceKm,
        fuelUsedLitres = fuelUsedLitres,
        confirmedCanFuelUsedLitres = confirmedCanFuelUsedLitres,
        virtualFuelLitres = virtualFuelLitres,
        calibrationFactor = calibrationFactor,
        lastFuelLitres = lastFuelLitres,
        calibrationAnchorFuelLitres = calibrationAnchorFuelLitres,
        uncalibratedFuelSinceAnchorLitres = uncalibratedFuelSinceAnchorLitres,
        calibrationEvidenceLitres = calibrationEvidenceLitres,
        recentConsumptionState = recentConsumption.state(),
        rangeConsumptionState = rangeEstimator.state(),
        rangeBaselineConsumption = rangeEstimator.baselineConsumption(),
        movingElapsedMs = movingElapsedMs,
        maximumSpeedKmh = maximumSpeedKmh,
        initialObservedFuelLitres = initialObservedFuelLitres,
        currentObservedFuelLitres = currentObservedFuelLitres,
        engineRunningElapsedMs = engineRunningElapsedMs,
        coldStartFraction = coldStartFraction,
    )

    private companion object {
        const val MAX_INTEGRATION_INTERVAL_MS = 30_000L
        const val TELEMETRY_FRESHNESS_MS = 2_000L
        const val ENGINE_RUNNING_RPM_THRESHOLD = 500
        const val CALIBRATION_DROP_LITRES = 4
        const val MIN_CALIBRATION_FACTOR = .7
        const val MAX_CALIBRATION_FACTOR = 1.8
        const val MIN_CALIBRATION_ADJUSTMENT_WEIGHT = .08
        const val MAX_CALIBRATION_ADJUSTMENT_WEIGHT = .30
        const val MAX_CALIBRATION_RELATIVE_STEP = .10
        const val MAX_CALIBRATION_EVIDENCE_LITRES = 30.0
        const val CALIBRATION_TANK_MARGIN_FRACTION = .05
        const val VIRTUAL_FUEL_CORRECTION_WEIGHT = .2
    }
}

internal fun journeyStatistics(
    elapsedMs: Long,
    movingElapsedMs: Long,
    distanceKm: Double,
    maximumSpeedKmh: Int,
    fuelUsedLitres: Double,
    confirmedCanFuelUsedLitres: Double,
    calculatedConsumption: Double = cappedConsumption(fuelUsedLitres, distanceKm),
    observedCanConsumption: Double = if (distanceKm > 0.0) {
        confirmedCanFuelUsedLitres.validMetric() / distanceKm.validMetric() * 100.0
    } else 0.0,
    initialObservedFuelLitres: Int? = null,
    currentObservedFuelLitres: Int? = null,
): JourneyStatisticsSnapshot {
    val safeDistanceKm = distanceKm.validMetric()
    val safeElapsedMs = elapsedMs.coerceAtLeast(0L)
    val safeMovingElapsedMs = movingElapsedMs.coerceAtLeast(0L)
    return JourneyStatisticsSnapshot(
        elapsedMs = safeElapsedMs,
        movingElapsedMs = safeMovingElapsedMs,
        distanceKm = safeDistanceKm,
        maximumSpeedKmh = validMaximumSpeedKmh(maximumSpeedKmh),
        averageSpeedKmh = if (safeElapsedMs > 0L) {
            safeDistanceKm / (safeElapsedMs / 3_600_000.0)
        } else 0.0,
        movingAverageSpeedKmh = if (safeMovingElapsedMs > 0L) {
            safeDistanceKm / (safeMovingElapsedMs / 3_600_000.0)
        } else 0.0,
        calculatedConsumption = calculatedConsumption.validMetric(),
        observedCanConsumption = observedCanConsumption.validMetric(),
        fuelUsedLitres = fuelUsedLitres.validMetric(),
        confirmedCanFuelUsedLitres = confirmedCanFuelUsedLitres.validMetric(),
        observedFuelSpentLitres = observedFuelSpent(
            initialObservedFuelLitres,
            currentObservedFuelLitres,
            confirmedCanFuelUsedLitres,
        ),
    )
}

internal fun observedFuelSpent(
    initialFuelLitres: Int?,
    currentFuelLitres: Int?,
    confirmedCanFuelUsedLitres: Double = 0.0,
): Double? {
    val directDifference = initialFuelLitres?.takeIf { it > 0 }?.let { initial ->
        currentFuelLitres?.takeIf { it > 0 }?.let { current ->
            (initial - current).coerceAtLeast(0).toDouble()
        }
    }
    val confirmedConsumption = confirmedCanFuelUsedLitres.validMetric()
    if (directDifference == null && confirmedConsumption == 0.0) return null
    return maxOf(directDifference ?: 0.0, confirmedConsumption)
}

internal fun preservedObservedFuelBaseline(
    initialFuelLitres: Int?,
    refuel: ConfirmedFuelLevelChange.Refuel,
): Int = initialFuelLitres?.plus(
    (refuel.fuelLitres - refuel.baselineFuelLitres).coerceAtLeast(0),
) ?: refuel.fuelLitres
