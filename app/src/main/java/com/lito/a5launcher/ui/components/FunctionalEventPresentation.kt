package com.lito.a5launcher.ui.components

import androidx.annotation.StringRes
import com.lito.a5launcher.R
import com.lito.a5launcher.functional.FunctionalEventCategory
import com.lito.a5launcher.functional.FunctionalEventContextKeys
import com.lito.a5launcher.functional.FunctionalEventType
import com.lito.a5launcher.functional.FunctionalEventTypes

internal object FunctionalEventPresentation {
    @StringRes
    fun categoryLabelRes(category: FunctionalEventCategory): Int = when (category) {
        FunctionalEventCategory.REFUEL_AND_PARTIAL ->
            R.string.functional_logs_category_refuel_legacy
        FunctionalEventCategory.PARTIAL_RESET ->
            R.string.functional_logs_category_refuel_partial
        FunctionalEventCategory.TRIP_SESSION ->
            R.string.functional_logs_category_trip_session
        FunctionalEventCategory.CONSUMPTION_AND_RANGE ->
            R.string.functional_logs_category_consumption_range
        FunctionalEventCategory.GEAR_ESTIMATION ->
            R.string.functional_logs_category_gear_estimation
        FunctionalEventCategory.MAXIMUM_SPEED ->
            R.string.functional_logs_category_maximum_speed
        FunctionalEventCategory.VEHICLE_LIGHTS ->
            R.string.functional_logs_category_vehicle_lights
        FunctionalEventCategory.VEHICLE_STATES ->
            R.string.functional_logs_category_vehicle_states
        FunctionalEventCategory.VEHICLE_CLIMATE ->
            R.string.functional_logs_category_vehicle_climate
        FunctionalEventCategory.MMI_INPUT ->
            R.string.functional_logs_category_mmi_input
        FunctionalEventCategory.BLUETOOTH_AND_SYSTEM ->
            R.string.functional_logs_category_bluetooth_system
    }

    @StringRes
    fun summaryRes(type: FunctionalEventType): Int = when (type) {
        FunctionalEventTypes.PARTIAL_RESET,
        FunctionalEventTypes.REFUEL_CONFIRMED,
        -> R.string.functional_logs_summary_refuel_confirmed
        FunctionalEventTypes.PARTIAL_MAXIMUM_SPEED ->
            R.string.functional_logs_summary_partial_maximum_speed
        FunctionalEventTypes.REFUEL_REJECTED -> R.string.functional_logs_summary_refuel_rejected
        FunctionalEventTypes.TRIP_RESTORED -> R.string.functional_logs_summary_trip_restored
        FunctionalEventTypes.TRIP_RESET -> R.string.functional_logs_summary_trip_reset
        FunctionalEventTypes.CONSUMPTION_CALIBRATED ->
            R.string.functional_logs_summary_consumption_calibrated
        FunctionalEventTypes.FUEL_CORRECTED -> R.string.functional_logs_summary_fuel_corrected
        FunctionalEventTypes.RANGE_REFERENCE_CHANGED ->
            R.string.functional_logs_summary_range_changed
        FunctionalEventTypes.CONSUMPTION_LIMIT_ENTERED ->
            R.string.functional_logs_summary_limit_entered
        FunctionalEventTypes.CONSUMPTION_LIMIT_EXITED ->
            R.string.functional_logs_summary_limit_exited
        FunctionalEventTypes.GEAR_CHANGED -> R.string.functional_logs_summary_gear_changed
        FunctionalEventTypes.GEAR_INCONSISTENCY ->
            R.string.functional_logs_summary_gear_inconsistency
        FunctionalEventTypes.LIGHTS_CHANGED ->
            R.string.functional_logs_summary_lights_changed
        FunctionalEventTypes.TURN_SIGNALS_CHANGED ->
            R.string.functional_logs_summary_turn_signals_changed
        FunctionalEventTypes.DOORS_CHANGED ->
            R.string.functional_logs_summary_doors_changed
        FunctionalEventTypes.VEHICLE_IMMEDIATE_CHANGED ->
            R.string.functional_logs_summary_vehicle_immediate_changed
        FunctionalEventTypes.GEAR_BROADCAST_CHANGED ->
            R.string.functional_logs_summary_gear_broadcast_changed
        FunctionalEventTypes.REVERSE_CAMERA_CHANGED ->
            R.string.functional_logs_summary_reverse_camera_changed
        FunctionalEventTypes.AUXILIARY_RADAR_CHANGED ->
            R.string.functional_logs_summary_auxiliary_radar_changed
        FunctionalEventTypes.RADAR_UPDATED ->
            R.string.functional_logs_summary_radar_updated
        FunctionalEventTypes.WHEEL_TRACK_CHANGED ->
            R.string.functional_logs_summary_wheel_track_changed
        FunctionalEventTypes.OEM_SCREEN_CHANGED ->
            R.string.functional_logs_summary_oem_screen_changed
        FunctionalEventTypes.ATTITUDE_CHANGED ->
            R.string.functional_logs_summary_attitude_changed
        FunctionalEventTypes.VOICE_ALERT_RECEIVED ->
            R.string.functional_logs_summary_voice_alert_received
        FunctionalEventTypes.DIAGNOSIS_RECEIVED ->
            R.string.functional_logs_summary_diagnosis_received
        FunctionalEventTypes.CLIMATE_FRONT_CHANGED ->
            R.string.functional_logs_summary_climate_front_changed
        FunctionalEventTypes.CLIMATE_REAR_CHANGED ->
            R.string.functional_logs_summary_climate_rear_changed
        FunctionalEventTypes.CLIMATE_SUMMARY_CHANGED ->
            R.string.functional_logs_summary_climate_summary_changed
        FunctionalEventTypes.MMI_KEY_EVENT ->
            R.string.functional_logs_summary_mmi_key_event
        FunctionalEventTypes.MMI_FOCUS_MOVED ->
            R.string.functional_logs_summary_mmi_focus_moved
        FunctionalEventTypes.CAN_KEY_PRESSED ->
            R.string.functional_logs_summary_can_key_pressed
        FunctionalEventTypes.BT_STATE_CHANGED ->
            R.string.functional_logs_summary_bt_state_changed
        FunctionalEventTypes.BT_CALL_CHANGED ->
            R.string.functional_logs_summary_bt_call_changed
        FunctionalEventTypes.MCU_VERSION_CHANGED ->
            R.string.functional_logs_summary_mcu_version_changed
        FunctionalEventTypes.MCU_RAW_FRAME ->
            R.string.functional_logs_summary_mcu_raw_frame
        else -> R.string.functional_logs_summary_unknown
    }

    @StringRes
    fun contextLabelRes(key: String): Int? = when (key) {
        "reason" -> R.string.functional_logs_context_reason
        "restored" -> R.string.functional_logs_context_restored
        "speedKmh" -> R.string.functional_logs_context_speed
        FunctionalEventContextKeys.PREVIOUS_MAXIMUM_SPEED_KMH ->
            R.string.functional_logs_context_previous_maximum_speed
        FunctionalEventContextKeys.MAXIMUM_SPEED_KMH ->
            R.string.functional_logs_context_maximum_speed
        "rpm" -> R.string.functional_logs_context_rpm
        FunctionalEventContextKeys.FUEL_BEFORE_LITRES -> R.string.functional_logs_context_fuel_before
        FunctionalEventContextKeys.FUEL_AFTER_LITRES -> R.string.functional_logs_context_fuel_after
        "fuelLitres", "observedFuelLitres" -> R.string.functional_logs_context_fuel
        "previousFuelLitres" -> R.string.functional_logs_context_previous_fuel
        "fuelBaselineLitres", "baselineFuelLitres" ->
            R.string.functional_logs_context_baseline_fuel
        "candidateFuelLitres" -> R.string.functional_logs_context_candidate_fuel
        "increaseLitres" -> R.string.functional_logs_context_increase
        "confirmationSamples" -> R.string.functional_logs_context_confirmation_samples
        "partialBeforeKm" -> R.string.functional_logs_context_partial_before
        "partialAfterKm" -> R.string.functional_logs_context_partial_after
        "partialKm" -> R.string.functional_logs_context_partial
        "storedDistanceKm" -> R.string.functional_logs_context_stored_distance
        "appliedDistanceKm" -> R.string.functional_logs_context_applied_distance
        "storedFuelUsedLitres" -> R.string.functional_logs_context_stored_fuel_used
        "appliedFuelUsedLitres" -> R.string.functional_logs_context_applied_fuel_used
        "previousFactor" -> R.string.functional_logs_context_previous_factor
        "factor" -> R.string.functional_logs_context_factor
        "observedDropLitres" -> R.string.functional_logs_context_observed_drop
        "previousConsumption" -> R.string.functional_logs_context_previous_consumption
        "consumption" -> R.string.functional_logs_context_consumption
        "limited" -> R.string.functional_logs_context_limited
        "rawConsumption" -> R.string.functional_logs_context_raw_consumption
        "previousGear" -> R.string.functional_logs_context_previous_gear
        "gear" -> R.string.functional_logs_context_gear
        "observedRatio" -> R.string.functional_logs_context_observed_ratio
        "expectedRatio" -> R.string.functional_logs_context_expected_ratio
        "origin" -> R.string.functional_logs_context_origin
        "position" -> R.string.functional_logs_context_position_lights
        "lowBeam" -> R.string.functional_logs_context_low_beam
        "highBeam" -> R.string.functional_logs_context_high_beam
        "autoHighBeam" -> R.string.functional_logs_context_auto_high_beam
        "leftTurn" -> R.string.functional_logs_context_left_turn
        "rightTurn" -> R.string.functional_logs_context_right_turn
        "hazard" -> R.string.functional_logs_context_hazard
        "handbrake" -> R.string.functional_logs_context_handbrake
        "autoPark" -> R.string.functional_logs_context_auto_park
        "pKey" -> R.string.functional_logs_context_p_key
        "seatbeltRaw" -> R.string.functional_logs_context_seatbelt_raw
        "rawGearType" -> R.string.functional_logs_context_raw_gear
        "driverOpen" -> R.string.functional_logs_context_driver_open
        "passengerOpen" -> R.string.functional_logs_context_passenger_open
        "rearLeftOpen" -> R.string.functional_logs_context_rear_left_open
        "rearRightOpen" -> R.string.functional_logs_context_rear_right_open
        "hoodOpen" -> R.string.functional_logs_context_hood_open
        "trunkOpen" -> R.string.functional_logs_context_trunk_open
        "active" -> R.string.functional_logs_context_active
        "powerOn" -> R.string.functional_logs_context_power_on
        "acOn" -> R.string.functional_logs_context_ac_on
        "recircOn" -> R.string.functional_logs_context_recirc_on
        "menuOn" -> R.string.functional_logs_context_menu_on
        "frontDefrost" -> R.string.functional_logs_context_front_defrost
        "rearDefrost" -> R.string.functional_logs_context_rear_defrost
        "sync" -> R.string.functional_logs_context_sync
        "eco" -> R.string.functional_logs_context_eco
        "rest" -> R.string.functional_logs_context_rest
        "leftTemp" -> R.string.functional_logs_context_left_temp
        "rightTemp" -> R.string.functional_logs_context_right_temp
        "leftAirflow" -> R.string.functional_logs_context_left_airflow
        "rightAirflow" -> R.string.functional_logs_context_right_airflow
        "leftFanSpeed" -> R.string.functional_logs_context_left_fan_speed
        "leftFanAuto" -> R.string.functional_logs_context_left_fan_auto
        "rightFanSpeed" -> R.string.functional_logs_context_right_fan_speed
        "rightFanAuto" -> R.string.functional_logs_context_right_fan_auto
        "keyCode" -> R.string.functional_logs_context_key_code
        "keyName" -> R.string.functional_logs_context_key_name
        "repeatCount" -> R.string.functional_logs_context_repeat_count
        "rawState" -> R.string.functional_logs_context_raw_state
        "rawHex" -> R.string.functional_logs_context_raw_hex
        "rawText" -> R.string.functional_logs_context_raw_text
        "attitudeHex" -> R.string.functional_logs_context_attitude_hex
        "alertKey" -> R.string.functional_logs_context_alert_key
        "alertValue" -> R.string.functional_logs_context_alert_value
        "detail" -> R.string.functional_logs_context_detail
        "frontSensors" -> R.string.functional_logs_context_front_sensors
        "rearSensors" -> R.string.functional_logs_context_rear_sensors
        "hasObstacle" -> R.string.functional_logs_context_has_obstacle
        "steeringSteps" -> R.string.functional_logs_context_steering_steps
        else -> null
    }

    fun fallbackContextLabel(key: String): String = key
        .replace(Regex("([a-z0-9])([A-Z])"), "$1 $2")
        .replaceFirstChar { it.titlecase() }
}
