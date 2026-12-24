package com.lito.a5launcher.obd

import java.util.UUID

enum class ObdConnectionState {
    DISABLED,
    PERMISSIONS_REQUIRED,
    BLUETOOTH_UNAVAILABLE,
    DISCONNECTED,
    SCANNING,
    CONNECTING,
    INITIALIZING,
    CONNECTED,
    SLEEPING,
    ERROR,
}

enum class ObdTransportType {
    BLE,
    CLASSIC_SPP,
}

enum class ObdFuelRateSource {
    NONE,
    PID_5E_FUEL_RATE,
    PID_9D_FUEL_RATE,
    VAG_UDS_FUEL_RATE,
    MAF_WIDEBAND_LAMBDA,
}

data class ObdDiscoveredDevice(
    val name: String,
    val address: String,
    val rssi: Int?,
    val transport: ObdTransportType,
    val recommended: Boolean,
)

data class ObdAdapterInfo(
    val elmVersion: String? = null,
    val protocolDescription: String? = null,
    val supportedPidBitmap01_20: Long = 0L,
    val supportedPidBitmap21_40: Long = 0L,
    val supportedPidBitmap41_60: Long = 0L,
    val supportedPidBitmap61_80: Long = 0L,
    val supportedPidBitmap81_A0: Long = 0L,
    val supportsUdsF45E: Boolean = false,
) {
    fun supportsMode01Pid(pid: Int): Boolean {
        val (bitmap, base) = when (pid) {
            in 0x01..0x20 -> supportedPidBitmap01_20 to 0x01
            in 0x21..0x40 -> supportedPidBitmap21_40 to 0x21
            in 0x41..0x60 -> supportedPidBitmap41_60 to 0x41
            in 0x61..0x80 -> supportedPidBitmap61_80 to 0x61
            in 0x81..0xA0 -> supportedPidBitmap81_A0 to 0x81
            else -> return false
        }
        val bitIndex = 31 - (pid - base)
        return ((bitmap ushr bitIndex) and 1L) != 0L
    }

    fun hasAnySupportedPid(): Boolean =
        supportedPidBitmap01_20 != 0L ||
            supportedPidBitmap21_40 != 0L ||
            supportedPidBitmap41_60 != 0L ||
            supportedPidBitmap61_80 != 0L ||
            supportedPidBitmap81_A0 != 0L
}

data class ObdLiveTelemetry(
    val fuelFlowLitresPerHour: Double? = null,
    val fuelRateSource: ObdFuelRateSource = ObdFuelRateSource.NONE,
    val coolantTempCelsius: Double? = null,
    val engineLoadPercent: Double? = null,
    val mafGramsPerSec: Double? = null,
    val lambdaEquivalenceRatio: Double? = null,
    val intakeManifoldPressureKpa: Int? = null,
    val batteryVoltageVolts: Double? = null,
    val ecuRpm: Int? = null,
    val updatedAtElapsedMs: Long = 0L,
    val fuelUpdatedAtElapsedMs: Long = 0L,
    val coolantUpdatedAtElapsedMs: Long = 0L,
) {
    fun freshFuelFlowLitresPerHour(
        nowElapsedMs: Long,
        maxAgeMs: Long = DEFAULT_FUEL_FRESHNESS_MS,
    ): Double? {
        val value = fuelFlowLitresPerHour?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
        if (fuelUpdatedAtElapsedMs <= 0L || nowElapsedMs < fuelUpdatedAtElapsedMs) return null
        return value.takeIf { nowElapsedMs - fuelUpdatedAtElapsedMs <= maxAgeMs }
    }

    fun freshCoolantTempCelsius(
        nowElapsedMs: Long,
        maxAgeMs: Long = DEFAULT_COOLANT_FRESHNESS_MS,
    ): Double? {
        val value = coolantTempCelsius?.takeIf { it.isFinite() } ?: return null
        if (coolantUpdatedAtElapsedMs <= 0L || nowElapsedMs < coolantUpdatedAtElapsedMs) return null
        return value.takeIf { nowElapsedMs - coolantUpdatedAtElapsedMs <= maxAgeMs }
    }

    companion object {
        const val DEFAULT_FUEL_FRESHNESS_MS = 3_500L
        const val DEFAULT_COOLANT_FRESHNESS_MS = 15_000L
    }
}

data class ObdSettings(
    val enabled: Boolean = false,
    val deviceAddress: String? = null,
    val deviceName: String? = null,
    val transport: ObdTransportType = ObdTransportType.BLE,
    val autoConnect: Boolean = true,
) {
    val isConfigured: Boolean
        get() = !deviceAddress.isNullOrBlank()
}

data class ObdStatusSnapshot(
    val enabled: Boolean = false,
    val connectionState: ObdConnectionState = ObdConnectionState.DISABLED,
    val configuredDeviceName: String? = null,
    val configuredDeviceAddress: String? = null,
    val preferredTransport: ObdTransportType = ObdTransportType.BLE,
    val activeTransport: ObdTransportType? = null,
    val autoConnect: Boolean = true,
    val bluetoothAvailable: Boolean = true,
    val bluetoothEnabled: Boolean = false,
    val permissionsGranted: Boolean = false,
    val scanning: Boolean = false,
    val probing: Boolean = false,
    val discoveredDevices: List<ObdDiscoveredDevice> = emptyList(),
    val adapterInfo: ObdAdapterInfo = ObdAdapterInfo(),
    val liveTelemetry: ObdLiveTelemetry = ObdLiveTelemetry(),
    val pollCount: Long = 0L,
    val lastError: String? = null,
    val recentLogLines: List<String> = emptyList(),
) {
    val isConfigured: Boolean
        get() = !configuredDeviceAddress.isNullOrBlank()
}

internal data class ObdGattProfile(
    val name: String,
    val serviceUuid: UUID,
    val notifyCharacteristicUuid: UUID,
    val writeCharacteristicUuid: UUID,
)

internal object ObdKnownProfiles {
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    val CLASSIC_SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")

    /**
     * Ordered GATT profiles supported by Vgate iCar Pro BLE 4.0 and compatible
     * ELM327 BLE adapters. `18f0/2af0/2af1` is the primary Vgate iCar Pro pipe.
     */
    val BLE_PROFILES: List<ObdGattProfile> = listOf(
        ObdGattProfile(
            name = "Vgate iCar Pro (18F0)",
            serviceUuid = UUID.fromString("000018f0-0000-1000-8000-00805f9b34fb"),
            notifyCharacteristicUuid = UUID.fromString("00002af0-0000-1000-8000-00805f9b34fb"),
            writeCharacteristicUuid = UUID.fromString("00002af1-0000-1000-8000-00805f9b34fb"),
        ),
        ObdGattProfile(
            name = "Vgate / ELM BLE (FFF0)",
            serviceUuid = UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb"),
            notifyCharacteristicUuid = UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb"),
            writeCharacteristicUuid = UUID.fromString("0000fff2-0000-1000-8000-00805f9b34fb"),
        ),
        ObdGattProfile(
            name = "ELM327 Dual-Mode BLE (E781)",
            serviceUuid = UUID.fromString("e7810a71-73ae-499d-8c15-faa9aef0c3f2"),
            notifyCharacteristicUuid = UUID.fromString("bef8d6c9-9c21-4c9e-b632-bd58c1009f9f"),
            writeCharacteristicUuid = UUID.fromString("bef8d6c9-9c21-4c9e-b632-bd58c1009f9f"),
        ),
    )

    private val RECOMMENDED_NAME_KEYWORDS = listOf(
        "ios-vlink",
        "android-vlink",
        "v-link",
        "vlink",
        "vgate",
        "icar",
        "obdii",
        "obd2",
        "obdlink",
        "elm327",
    )

    fun isRecommendedAdapterName(name: String?): Boolean {
        val normalized = name?.trim()?.lowercase() ?: return false
        if (normalized.isEmpty()) return false
        return RECOMMENDED_NAME_KEYWORDS.any { normalized.contains(it) }
    }
}
