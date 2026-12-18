package com.lito.a5launcher.model

import androidx.compose.runtime.Immutable
import java.util.Locale

@Immutable
data class VehicleLightsState(
    val position: Boolean = false,
    val lowBeam: Boolean = false,
    val highBeam: Boolean = false,
    val autoHighBeam: Boolean = false,
) {
    val anyActive: Boolean
        get() = position || lowBeam || highBeam || autoHighBeam
}

@Immutable
data class TurnSignalsState(
    val left: Boolean = false,
    val right: Boolean = false,
) {
    val hazard: Boolean
        get() = left && right

    val anyActive: Boolean
        get() = left || right
}

@Immutable
data class VehicleImmediateState(
    val lights: VehicleLightsState = VehicleLightsState(),
    val turnSignals: TurnSignalsState = TurnSignalsState(),
    val autoPark: Boolean = false,
    val pKey: Boolean = false,
    val handbrake: Boolean = false,
    val seatbeltRaw: Boolean = false,
    val rawGearType: Int = 0,
)

@Immutable
data class VehicleSummaryState(
    val rawGearType: Int = 0,
    val smallLight: Boolean = false,
    val leftTurn: Boolean = false,
    val rightTurn: Boolean = false,
    val attitudeHex: String = "",
) {
    val hasNonZeroAttitude: Boolean
        get() = attitudeHex.any { it != '0' }
}

@Immutable
sealed interface ClimateTemperature {
    data object Lo : ClimateTemperature
    data object Hi : ClimateTemperature
    data class Celsius(val value: Double) : ClimateTemperature

    fun format(locale: Locale = Locale.getDefault()): String = when (this) {
        Lo -> "LO"
        Hi -> "HI"
        is Celsius -> {
            if (value % 1.0 == 0.0) {
                String.format(locale, "%.0f°", value)
            } else {
                String.format(locale, "%.1f°", value)
            }
        }
    }

    fun logToken(): String = when (this) {
        Lo -> "LO"
        Hi -> "HI"
        is Celsius -> String.format(Locale.US, "%.1fC", value)
    }
}

@Immutable
data class ClimateAirflow(
    val up: Boolean = false,
    val front: Boolean = false,
    val down: Boolean = false,
    val auto: Boolean = false,
) {
    val anyDirection: Boolean
        get() = up || front || down || auto

    fun logToken(): String = buildList {
        if (auto) add("AUTO")
        if (up) add("UP")
        if (front) add("FRONT")
        if (down) add("DOWN")
    }.ifEmpty { listOf("NONE") }.joinToString("+")
}

@Immutable
data class VehicleClimateState(
    val available: Boolean = false,
    val powerOn: Boolean = false,
    val acOn: Boolean = false,
    val recircOn: Boolean = false,
    val menuOn: Boolean = false,
    val frontDefrost: Boolean = false,
    val rearDefrost: Boolean = false,
    val sync: Boolean = false,
    val eco: Boolean = false,
    val leftTemp: ClimateTemperature? = null,
    val rightTemp: ClimateTemperature? = null,
    val leftAirflow: ClimateAirflow = ClimateAirflow(),
    val rightAirflow: ClimateAirflow = ClimateAirflow(),
    val leftFanSpeed: Int? = null,
    val leftFanAuto: Boolean = false,
    val rightFanSpeed: Int? = null,
    val rightFanAuto: Boolean = false,
    val updatedAtElapsedMs: Long = 0L,
    val interactionSequence: Long = 0L,
) {
    fun sameContentAs(other: VehicleClimateState): Boolean =
        available == other.available &&
            powerOn == other.powerOn &&
            acOn == other.acOn &&
            recircOn == other.recircOn &&
            menuOn == other.menuOn &&
            frontDefrost == other.frontDefrost &&
            rearDefrost == other.rearDefrost &&
            sync == other.sync &&
            eco == other.eco &&
            leftTemp == other.leftTemp &&
            rightTemp == other.rightTemp &&
            leftAirflow == other.leftAirflow &&
            rightAirflow == other.rightAirflow &&
            leftFanSpeed == other.leftFanSpeed &&
            leftFanAuto == other.leftFanAuto &&
            rightFanSpeed == other.rightFanSpeed &&
            rightFanAuto == other.rightFanAuto
}

@Immutable
data class RearClimateState(
    val powerOn: Boolean = false,
    val acOn: Boolean = false,
    val recircOn: Boolean = false,
    val frontDefrost: Boolean = false,
    val rest: Boolean = false,
    val rearDefrost: Boolean = false,
    val sync: Boolean = false,
    val leftTemp: ClimateTemperature? = null,
    val rightTemp: ClimateTemperature? = null,
    val leftAirflow: ClimateAirflow = ClimateAirflow(),
    val rightAirflow: ClimateAirflow = ClimateAirflow(),
    val leftFanSpeed: Int = 0,
    val rightFanSpeed: Int = 0,
)

@Immutable
data class ParkingRadarState(
    val reverseActive: Boolean = false,
    val auxiliaryActive: Boolean = false,
    val frontLeftSide: Int = CLEAR_VALUE,
    val frontLeft: Int = CLEAR_VALUE,
    val frontCenterLeft: Int = CLEAR_VALUE,
    val frontCenterRight: Int = CLEAR_VALUE,
    val frontRight: Int = CLEAR_VALUE,
    val frontRightSide: Int = CLEAR_VALUE,
    val rearLeftSide: Int = CLEAR_VALUE,
    val rearLeft: Int = CLEAR_VALUE,
    val rearCenterLeft: Int = CLEAR_VALUE,
    val rearCenterRight: Int = CLEAR_VALUE,
    val rearRight: Int = CLEAR_VALUE,
    val rearRightSide: Int = CLEAR_VALUE,
    val steeringAngleSteps: Int = 0,
    val updatedAtElapsedMs: Long = 0L,
) {
    val frontSensors: IntArray
        get() = intArrayOf(frontLeft, frontCenterLeft, frontCenterRight, frontRight)

    val rearSensors: IntArray
        get() = intArrayOf(rearLeft, rearCenterLeft, rearCenterRight, rearRight)

    val hasAnyObstacle: Boolean
        get() = isObstacle(frontLeftSide) || isObstacle(frontLeft) ||
            isObstacle(frontCenterLeft) || isObstacle(frontCenterRight) ||
            isObstacle(frontRight) || isObstacle(frontRightSide) ||
            isObstacle(rearLeftSide) || isObstacle(rearLeft) ||
            isObstacle(rearCenterLeft) || isObstacle(rearCenterRight) ||
            isObstacle(rearRight) || isObstacle(rearRightSide)

    val shouldDisplay: Boolean
        get() = reverseActive || auxiliaryActive

    fun sameSensorsAs(other: ParkingRadarState): Boolean =
        frontLeftSide == other.frontLeftSide &&
            frontLeft == other.frontLeft &&
            frontCenterLeft == other.frontCenterLeft &&
            frontCenterRight == other.frontCenterRight &&
            frontRight == other.frontRight &&
            frontRightSide == other.frontRightSide &&
            rearLeftSide == other.rearLeftSide &&
            rearLeft == other.rearLeft &&
            rearCenterLeft == other.rearCenterLeft &&
            rearCenterRight == other.rearCenterRight &&
            rearRight == other.rearRight &&
            rearRightSide == other.rearRightSide

    companion object {
        /**
         * `CameraUtilXYQ.radarData(255)` returns `(255 * 160) / 253 = 161` when no
         * obstacle is detected; valid readings span `1..159` (closer = smaller).
         */
        const val MAX_RANGE_CM = 160
        const val CLEAR_VALUE = 161
        const val CLEAR_THRESHOLD = 158
        const val MAX_PROXIMITY_LEVEL = 6
        const val MAX_STEERING_STEPS = 38

        fun isObstacle(value: Int): Boolean = value in 1 until CLEAR_THRESHOLD

        /**
         * Maps `CameraUtilXYQ` scaled distance (`1..157`, smaller = closer) to
         * `1..6` proximity rings (`6` = closest danger, `0` = clear).
         */
        fun proximityLevel(value: Int): Int {
            if (!isObstacle(value)) return 0
            return when {
                value <= 26 -> 6
                value <= 52 -> 5
                value <= 78 -> 4
                value <= 104 -> 3
                value <= 130 -> 2
                else -> 1
            }
        }
    }
}
