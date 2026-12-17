package com.lito.a5launcher.functional

import com.lito.a5launcher.model.ClimateTemperature
import com.lito.a5launcher.model.DoorStatus
import com.lito.a5launcher.model.ParkingRadarState
import com.lito.a5launcher.model.RearClimateState
import com.lito.a5launcher.model.TurnSignalsState
import com.lito.a5launcher.model.VehicleClimateState
import com.lito.a5launcher.model.VehicleImmediateState
import com.lito.a5launcher.model.VehicleLightsState
import com.lito.a5launcher.model.VehicleSummaryState

/**
 * Formats and records EventCenter vehicle, climate, MMI, and system traces into
 * the generic functional event journal. Callers check whether capture is enabled
 * or rely on [FunctionalEventPublisher] to discard disabled categories cheaply.
 */
internal class VehicleTraceRecorder(
    private val publish: (
        FunctionalEventCategory,
        FunctionalEventType,
        Map<String, FunctionalEventValue>,
        FunctionalEventSource,
    ) -> Unit,
) {
    fun recordLightsChanged(
        lights: VehicleLightsState,
        origin: String,
        source: FunctionalEventSource,
    ) {
        publish(
            FunctionalEventCategory.VEHICLE_LIGHTS,
            FunctionalEventTypes.LIGHTS_CHANGED,
            mapOf(
                "origin" to origin.text(),
                "position" to lights.position.flag(),
                "lowBeam" to lights.lowBeam.flag(),
                "highBeam" to lights.highBeam.flag(),
                "autoHighBeam" to lights.autoHighBeam.flag(),
            ),
            source,
        )
    }

    fun recordTurnSignalsChanged(
        signals: TurnSignalsState,
        origin: String,
        source: FunctionalEventSource,
    ) {
        publish(
            FunctionalEventCategory.VEHICLE_LIGHTS,
            FunctionalEventTypes.TURN_SIGNALS_CHANGED,
            mapOf(
                "origin" to origin.text(),
                "leftTurn" to signals.left.flag(),
                "rightTurn" to signals.right.flag(),
                "hazard" to signals.hazard.flag(),
            ),
            source,
        )
    }

    fun recordDoorsChanged(doors: DoorStatus, source: FunctionalEventSource) {
        publish(
            FunctionalEventCategory.VEHICLE_STATES,
            FunctionalEventTypes.DOORS_CHANGED,
            mapOf(
                "driverOpen" to doors.driverOpen.flag(),
                "passengerOpen" to doors.passengerOpen.flag(),
                "rearLeftOpen" to doors.rearLeftOpen.flag(),
                "rearRightOpen" to doors.rearRightOpen.flag(),
                "hoodOpen" to doors.hoodOpen.flag(),
                "trunkOpen" to doors.trunkOpen.flag(),
            ),
            source,
        )
    }

    fun recordImmediateVehicleState(
        state: VehicleImmediateState,
        rawHex: String,
        source: FunctionalEventSource,
    ) {
        publish(
            FunctionalEventCategory.VEHICLE_STATES,
            FunctionalEventTypes.VEHICLE_IMMEDIATE_CHANGED,
            mapOf(
                "handbrake" to state.handbrake.flag(),
                "autoPark" to state.autoPark.flag(),
                "pKey" to state.pKey.flag(),
                "seatbeltRaw" to state.seatbeltRaw.flag(),
                "rawGearType" to state.rawGearType.integer(),
                "rawHex" to rawHex.text(),
            ),
            source,
        )
    }

    fun recordGearBroadcast(rawGearType: Int, source: FunctionalEventSource) {
        publish(
            FunctionalEventCategory.VEHICLE_STATES,
            FunctionalEventTypes.GEAR_BROADCAST_CHANGED,
            mapOf("rawGearType" to rawGearType.integer()),
            source,
        )
    }

    fun recordReverseCamera(active: Boolean, source: FunctionalEventSource) {
        publish(
            FunctionalEventCategory.VEHICLE_STATES,
            FunctionalEventTypes.REVERSE_CAMERA_CHANGED,
            mapOf("active" to active.flag()),
            source,
        )
    }

    fun recordAuxiliaryRadar(active: Boolean, source: FunctionalEventSource) {
        publish(
            FunctionalEventCategory.VEHICLE_STATES,
            FunctionalEventTypes.AUXILIARY_RADAR_CHANGED,
            mapOf("active" to active.flag()),
            source,
        )
    }

    fun recordRadarInfo(
        radar: ParkingRadarState,
        rawHex: String,
        source: FunctionalEventSource,
    ) {
        publish(
            FunctionalEventCategory.VEHICLE_STATES,
            FunctionalEventTypes.RADAR_UPDATED,
            mapOf(
                "frontSensors" to radar.frontSensors.joinToString(",").text(),
                "rearSensors" to radar.rearSensors.joinToString(",").text(),
                "hasObstacle" to radar.hasAnyObstacle.flag(),
                "rawHex" to rawHex.text(),
            ),
            source,
        )
    }

    fun recordWheelTrack(steps: Int, rawEncoded: Int, source: FunctionalEventSource) {
        publish(
            FunctionalEventCategory.VEHICLE_STATES,
            FunctionalEventTypes.WHEEL_TRACK_CHANGED,
            mapOf(
                "steeringSteps" to steps.integer(),
                "rawState" to rawEncoded.integer(),
            ),
            source,
        )
    }

    fun recordOemScreen(active: Boolean, source: FunctionalEventSource) {
        publish(
            FunctionalEventCategory.VEHICLE_STATES,
            FunctionalEventTypes.OEM_SCREEN_CHANGED,
            mapOf("active" to active.flag()),
            source,
        )
    }

    fun recordAttitude(summary: VehicleSummaryState, source: FunctionalEventSource) {
        publish(
            FunctionalEventCategory.VEHICLE_STATES,
            FunctionalEventTypes.ATTITUDE_CHANGED,
            mapOf(
                "rawGearType" to summary.rawGearType.integer(),
                "attitudeHex" to summary.attitudeHex.text(),
            ),
            source,
        )
    }

    fun recordVoiceAlert(alertKey: String, alertValue: Int, source: FunctionalEventSource) {
        publish(
            FunctionalEventCategory.VEHICLE_STATES,
            FunctionalEventTypes.VOICE_ALERT_RECEIVED,
            mapOf(
                "alertKey" to alertKey.text(),
                "alertValue" to alertValue.integer(),
            ),
            source,
        )
    }

    fun recordDiagnosis(summary: String, source: FunctionalEventSource) {
        publish(
            FunctionalEventCategory.VEHICLE_STATES,
            FunctionalEventTypes.DIAGNOSIS_RECEIVED,
            mapOf("detail" to summary.text()),
            source,
        )
    }

    fun recordFrontClimate(
        climate: VehicleClimateState,
        rawHex: String,
        source: FunctionalEventSource,
    ) {
        val context = buildMap {
            put("powerOn", climate.powerOn.flag())
            put("acOn", climate.acOn.flag())
            put("recircOn", climate.recircOn.flag())
            put("menuOn", climate.menuOn.flag())
            put("frontDefrost", climate.frontDefrost.flag())
            put("rearDefrost", climate.rearDefrost.flag())
            put("sync", climate.sync.flag())
            put("eco", climate.eco.flag())
            climate.leftTemp?.let { put("leftTemp", it.logToken().text()) }
            climate.rightTemp?.let { put("rightTemp", it.logToken().text()) }
            put("leftAirflow", climate.leftAirflow.logToken().text())
            put("rightAirflow", climate.rightAirflow.logToken().text())
            climate.leftFanSpeed?.let { put("leftFanSpeed", it.integer()) }
            put("leftFanAuto", climate.leftFanAuto.flag())
            climate.rightFanSpeed?.let { put("rightFanSpeed", it.integer()) }
            put("rightFanAuto", climate.rightFanAuto.flag())
            put("rawHex", rawHex.text())
        }
        publish(
            FunctionalEventCategory.VEHICLE_CLIMATE,
            FunctionalEventTypes.CLIMATE_FRONT_CHANGED,
            context,
            source,
        )
    }

    fun recordRearClimate(
        rear: RearClimateState,
        rawHex: String,
        source: FunctionalEventSource,
    ) {
        val context = buildMap {
            put("powerOn", rear.powerOn.flag())
            put("acOn", rear.acOn.flag())
            put("recircOn", rear.recircOn.flag())
            put("sync", rear.sync.flag())
            put("rest", rear.rest.flag())
            rear.leftTemp?.let { put("leftTemp", it.logToken().text()) }
            rear.rightTemp?.let { put("rightTemp", it.logToken().text()) }
            put("leftAirflow", rear.leftAirflow.logToken().text())
            put("rightAirflow", rear.rightAirflow.logToken().text())
            put("leftFanSpeed", rear.leftFanSpeed.integer())
            put("rightFanSpeed", rear.rightFanSpeed.integer())
            put("rawHex", rawHex.text())
        }
        publish(
            FunctionalEventCategory.VEHICLE_CLIMATE,
            FunctionalEventTypes.CLIMATE_REAR_CHANGED,
            context,
            source,
        )
    }

    fun recordClimateSummary(
        rawText: String,
        left: ClimateTemperature?,
        right: ClimateTemperature?,
        source: FunctionalEventSource,
    ) {
        val context = buildMap {
            put("rawText", rawText.text())
            left?.let { put("leftTemp", it.logToken().text()) }
            right?.let { put("rightTemp", it.logToken().text()) }
        }
        publish(
            FunctionalEventCategory.VEHICLE_CLIMATE,
            FunctionalEventTypes.CLIMATE_SUMMARY_CHANGED,
            context,
            source,
        )
    }

    fun recordMmiKeyEvent(
        keyCode: Int,
        keyName: String,
        repeatCount: Int,
        source: FunctionalEventSource,
    ) {
        publish(
            FunctionalEventCategory.MMI_INPUT,
            FunctionalEventTypes.MMI_KEY_EVENT,
            mapOf(
                "keyCode" to keyCode.integer(),
                "keyName" to keyName.text(),
                "repeatCount" to repeatCount.integer(),
            ),
            source,
        )
    }

    fun recordMmiFocusMove(code: Int, direction: String, source: FunctionalEventSource) {
        publish(
            FunctionalEventCategory.MMI_INPUT,
            FunctionalEventTypes.MMI_FOCUS_MOVED,
            mapOf(
                "keyCode" to code.integer(),
                "keyName" to direction.text(),
            ),
            source,
        )
    }

    fun recordCanKey(code: Int, keyName: String, source: FunctionalEventSource) {
        publish(
            FunctionalEventCategory.MMI_INPUT,
            FunctionalEventTypes.CAN_KEY_PRESSED,
            mapOf(
                "keyCode" to code.integer(),
                "keyName" to keyName.text(),
            ),
            source,
        )
    }

    fun recordBluetoothState(connected: Boolean, rawState: Int, source: FunctionalEventSource) {
        publish(
            FunctionalEventCategory.BLUETOOTH_AND_SYSTEM,
            FunctionalEventTypes.BT_STATE_CHANGED,
            mapOf(
                "active" to connected.flag(),
                "rawState" to rawState.integer(),
            ),
            source,
        )
    }

    fun recordBluetoothCall(active: Boolean, rawState: Int, source: FunctionalEventSource) {
        publish(
            FunctionalEventCategory.BLUETOOTH_AND_SYSTEM,
            FunctionalEventTypes.BT_CALL_CHANGED,
            mapOf(
                "active" to active.flag(),
                "rawState" to rawState.integer(),
            ),
            source,
        )
    }

    fun recordMcuVersionChange(source: FunctionalEventSource) {
        publish(
            FunctionalEventCategory.BLUETOOTH_AND_SYSTEM,
            FunctionalEventTypes.MCU_VERSION_CHANGED,
            emptyMap(),
            source,
        )
    }

    fun recordRawMcuFrame(action: String, rawHex: String, source: FunctionalEventSource) {
        publish(
            FunctionalEventCategory.BLUETOOTH_AND_SYSTEM,
            FunctionalEventTypes.MCU_RAW_FRAME,
            mapOf(
                "origin" to action.text(),
                "rawHex" to rawHex.text(),
            ),
            source,
        )
    }

    private fun Boolean.flag(): FunctionalEventValue = FunctionalEventValue.Flag(this)
    private fun Int.integer(): FunctionalEventValue = FunctionalEventValue.Integer(toLong())
    private fun String.text(): FunctionalEventValue = FunctionalEventValue.Text(this)
}
