package com.lito.a5launcher.obd

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Manages optional Bluetooth OBD2 communication (primarily Vgate iCar Pro BLE 4.0)
 * inside [com.lito.a5launcher.TelemetryService].
 *
 * Strictly zero-impact when disabled or unconfigured: performs no Bluetooth calls
 * or scans until explicitly enabled by the user. When enabled, respects the
 * adapter's auto-sleep by disconnecting shortly after engine shutdown and
 * reconnecting automatically once the engine starts again.
 */
internal class ObdTelemetryManager(
    private val context: Context,
    private val settingsStore: ObdSettingsStore = ObdSettingsStore(
        context.getSharedPreferences(ObdSettingsStore.PREFERENCES_NAME, Context.MODE_PRIVATE),
    ),
    private val elapsedClockMs: () -> Long = SystemClock::elapsedRealtime,
    private val wallClockMs: () -> Long = System::currentTimeMillis,
    private val onDiagnosticEvent: ((String) -> Unit)? = null,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val transportFactory: ((BluetoothAdapter?, BluetoothDevice, ObdTransportType) -> ObdTransport)? = null,
) {

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val logLock = Any()
    private val recentLogs = ArrayDeque<String>(MAX_LOG_LINES)
    private val discoveredMap = LinkedHashMap<String, ObdDiscoveredDevice>()

    @Volatile
    private var settings: ObdSettings = settingsStore.read()

    @Volatile
    private var engineRunning: Boolean = false

    @Volatile
    private var manualConnectRequested: Boolean = false

    @Volatile
    private var activeTransport: ObdTransport? = null

    private var connectionJob: Job? = null
    private var sleepDisconnectJob: Job? = null
    private var scanJob: Job? = null
    private var activeLeScanner: BluetoothLeScanner? = null
    private var activeScanCallback: ScanCallback? = null

    private val _status = MutableStateFlow(buildInitialSnapshot())
    val status: StateFlow<ObdStatusSnapshot> = _status.asStateFlow()

    val currentLiveTelemetry: ObdLiveTelemetry
        get() = _status.value.liveTelemetry

    fun start() {
        refreshPermissionsAndAdapterState()
        if (settings.enabled && settings.isConfigured && settings.autoConnect && engineRunning) {
            ensureConnectionLoop()
        }
    }

    fun stop() {
        stopScan()
        sleepDisconnectJob?.cancel()
        sleepDisconnectJob = null
        cancelConnectionLoop(targetState = if (settings.enabled) ObdConnectionState.DISCONNECTED else ObdConnectionState.DISABLED)
        scope.cancel()
    }

    fun refreshPermissionsAndAdapterState() {
        val adapter = bluetoothAdapter()
        val permissionsOk = hasBluetoothPermissions()
        val btAvailable = adapter != null
        val btEnabled = btAvailable && runCatching { adapter.isEnabled }.getOrDefault(false)
        _status.update { current ->
            val nextState = when {
                !settings.enabled -> ObdConnectionState.DISABLED
                !btAvailable -> ObdConnectionState.BLUETOOTH_UNAVAILABLE
                !permissionsOk -> ObdConnectionState.PERMISSIONS_REQUIRED
                !btEnabled -> ObdConnectionState.BLUETOOTH_UNAVAILABLE
                current.connectionState == ObdConnectionState.PERMISSIONS_REQUIRED ||
                    current.connectionState == ObdConnectionState.BLUETOOTH_UNAVAILABLE ||
                    current.connectionState == ObdConnectionState.DISABLED -> ObdConnectionState.DISCONNECTED
                else -> current.connectionState
            }
            current.copy(
                enabled = settings.enabled,
                configuredDeviceName = settings.deviceName,
                configuredDeviceAddress = settings.deviceAddress,
                preferredTransport = settings.transport,
                autoConnect = settings.autoConnect,
                bluetoothAvailable = btAvailable,
                bluetoothEnabled = btEnabled,
                permissionsGranted = permissionsOk,
                connectionState = nextState,
            )
        }
    }

    fun setEnabled(enabled: Boolean) {
        if (settings.enabled == enabled) {
            refreshPermissionsAndAdapterState()
            return
        }
        settings = settings.copy(enabled = enabled)
        settingsStore.write(settings)
        if (!enabled) {
            manualConnectRequested = false
            stopScan()
            sleepDisconnectJob?.cancel()
            sleepDisconnectJob = null
            cancelConnectionLoop(ObdConnectionState.DISABLED)
            appendLog("OBD2 desactivado (modo consumo estimado CAN)")
            refreshPermissionsAndAdapterState()
        } else {
            appendLog("OBD2 activado")
            refreshPermissionsAndAdapterState()
            if (settings.isConfigured && (engineRunning || settings.autoConnect)) {
                ensureConnectionLoop()
            }
        }
    }

    fun setAutoConnect(autoConnect: Boolean) {
        if (settings.autoConnect == autoConnect) return
        settings = settings.copy(autoConnect = autoConnect)
        settingsStore.write(settings)
        _status.update { it.copy(autoConnect = autoConnect) }
    }

    fun selectDevice(device: ObdDiscoveredDevice) {
        stopScan()
        settings = settings.copy(
            enabled = true,
            deviceAddress = device.address,
            deviceName = device.name,
            transport = device.transport,
        )
        settingsStore.write(settings)
        appendLog("Adaptador guardado: ${device.name} (${device.address}) [${device.transport.name}]")
        refreshPermissionsAndAdapterState()
        manualConnectRequested = true
        restartConnectionLoop()
    }

    fun clearDevice() {
        manualConnectRequested = false
        stopScan()
        sleepDisconnectJob?.cancel()
        sleepDisconnectJob = null
        settings = settings.copy(deviceAddress = null, deviceName = null)
        settingsStore.write(settings)
        cancelConnectionLoop(if (settings.enabled) ObdConnectionState.DISCONNECTED else ObdConnectionState.DISABLED)
        _status.update {
            it.copy(
                configuredDeviceAddress = null,
                configuredDeviceName = null,
                activeTransport = null,
                adapterInfo = ObdAdapterInfo(),
                liveTelemetry = ObdLiveTelemetry(),
                lastError = null,
            )
        }
        appendLog("Adaptador OBD2 olvidado")
    }

    fun connectNow() {
        if (!settings.enabled) {
            settings = settings.copy(enabled = true)
            settingsStore.write(settings)
        }
        refreshPermissionsAndAdapterState()
        if (!settings.isConfigured) {
            appendLog("No hay adaptador OBD2 configurado; inicia una búsqueda primero")
            return
        }
        sleepDisconnectJob?.cancel()
        sleepDisconnectJob = null
        manualConnectRequested = true
        restartConnectionLoop()
    }

    fun disconnectNow() {
        manualConnectRequested = false
        sleepDisconnectJob?.cancel()
        sleepDisconnectJob = null
        cancelConnectionLoop(if (settings.enabled) ObdConnectionState.DISCONNECTED else ObdConnectionState.DISABLED)
        appendLog("Desconexión manual de OBD2")
    }

    fun onEngineStateChanged(running: Boolean) {
        val previous = engineRunning
        engineRunning = running
        if (!settings.enabled || !settings.isConfigured || !settings.autoConnect) return
        if (running) {
            sleepDisconnectJob?.cancel()
            sleepDisconnectJob = null
            if (!previous || connectionJob?.isActive != true) {
                appendLog("Motor en marcha: reconectando OBD2")
                ensureConnectionLoop()
            }
        } else if (previous) {
            sleepDisconnectJob?.cancel()
            sleepDisconnectJob = scope.launch {
                delay(ENGINE_OFF_SLEEP_GRACE_MS)
                if (!engineRunning && !manualConnectRequested) {
                    appendLog("Motor apagado: liberando OBD2 para auto-sleep del adaptador")
                    cancelConnectionLoop(ObdConnectionState.SLEEPING)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan(durationMs: Long = SCAN_DURATION_MS) {
        refreshPermissionsAndAdapterState()
        val adapter = bluetoothAdapter()
        if (adapter == null || !runCatching { adapter.isEnabled }.getOrDefault(false)) {
            appendLog("Bluetooth no disponible o desactivado en Android")
            _status.update { it.copy(connectionState = ObdConnectionState.BLUETOOTH_UNAVAILABLE) }
            return
        }
        if (!hasBluetoothPermissions()) {
            appendLog("Faltan permisos BLUETOOTH_SCAN / BLUETOOTH_CONNECT")
            _status.update { it.copy(connectionState = ObdConnectionState.PERMISSIONS_REQUIRED) }
            return
        }

        stopScan()
        synchronized(discoveredMap) { discoveredMap.clear() }

        // Seed already-bonded devices (useful if the adapter was paired in Classic mode too)
        runCatching {
            adapter.bondedDevices?.forEach { bonded ->
                val name = bonded.name?.trim().orEmpty()
                if (name.isNotEmpty() && ObdKnownProfiles.isRecommendedAdapterName(name)) {
                    val transport = if (name.contains("ios", ignoreCase = true) || name.contains("ble", ignoreCase = true)) {
                        ObdTransportType.BLE
                    } else {
                        ObdTransportType.CLASSIC_SPP
                    }
                    recordDiscoveredDevice(
                        ObdDiscoveredDevice(
                            name = name,
                            address = bonded.address,
                            rssi = null,
                            transport = transport,
                            recommended = true,
                        ),
                    )
                }
            }
        }.let { }

        val scanner = runCatching { adapter.bluetoothLeScanner }.getOrNull()
        if (scanner == null) {
            appendLog("BluetoothLeScanner no disponible; mostrando solo dispositivos emparejados")
            publishDiscoveredDevices(scanning = false)
            return
        }

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device ?: return
                val rawName = result.scanRecord?.deviceName ?: runCatching { device.name }.getOrNull()
                val name = rawName?.trim()?.takeIf { it.isNotEmpty() } ?: return
                val recommended = ObdKnownProfiles.isRecommendedAdapterName(name)
                // Keep list clean: include recommended OBD adapters and named BLE devices
                recordDiscoveredDevice(
                    ObdDiscoveredDevice(
                        name = name,
                        address = device.address,
                        rssi = result.rssi,
                        transport = ObdTransportType.BLE,
                        recommended = recommended,
                    ),
                )
            }

            override fun onScanFailed(errorCode: Int) {
                appendLog("Error de escaneo BLE (código $errorCode)")
                _status.update { it.copy(scanning = false) }
            }
        }

        activeLeScanner = scanner
        activeScanCallback = callback
        _status.update {
            it.copy(
                scanning = true,
                lastError = null,
                connectionState = if (it.connectionState == ObdConnectionState.CONNECTED) {
                    ObdConnectionState.CONNECTED
                } else {
                    ObdConnectionState.SCANNING
                },
            )
        }
        appendLog("Escaneando adaptadores BLE (Vgate iCar Pro / V-LINK)...")

        runCatching {
            val scanSettings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(null, scanSettings, callback)
        }.onFailure { error ->
            appendLog("No se pudo iniciar escaneo BLE: ${error.message}")
            stopScan()
            return
        }

        scanJob = scope.launch {
            delay(durationMs)
            stopScan()
            val count = synchronized(discoveredMap) { discoveredMap.size }
            appendLog("Escaneo finalizado: $count dispositivo(s) encontrado(s)")
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        val scanner = activeLeScanner
        val callback = activeScanCallback
        activeLeScanner = null
        activeScanCallback = null
        if (scanner != null && callback != null && hasBluetoothPermissions()) {
            runCatching { scanner.stopScan(callback) }.let { }
        }
        publishDiscoveredDevices(scanning = false)
        _status.update { current ->
            if (current.connectionState == ObdConnectionState.SCANNING) {
                current.copy(
                    connectionState = if (settings.enabled) {
                        ObdConnectionState.DISCONNECTED
                    } else {
                        ObdConnectionState.DISABLED
                    },
                )
            } else {
                current
            }
        }
    }

    /**
     * Runs a comprehensive one-shot diagnostic probe against the configured adapter
     * and Audi ECU (`ATI`, `AT RV`, `AT DPN`, `01 00..80`, `01 5E`, `01 05`, `01 10`,
     * `01 24`, `01 34`, `01 0B`, `01 04`, and `7E0 / 22 F4 5E`) logging every raw
     * reply so first-day validation in the car captures all ECU capabilities at once.
     */
    fun runDiagnosticProbe() {
        if (!settings.isConfigured) {
            appendLog("Sondeo cancelado: selecciona primero un adaptador OBD2")
            return
        }
        if (!hasBluetoothPermissions()) {
            refreshPermissionsAndAdapterState()
            appendLog("Sondeo cancelado: faltan permisos Bluetooth")
            return
        }
        scope.launch {
            if (_status.value.probing) return@launch
            _status.update { it.copy(probing = true, lastError = null) }
            appendLog("=== INICIO SONDEO ECU OBD2 ===")
            try {
                val existing = activeTransport?.takeIf { it.isConnected }
                if (existing != null) {
                    probeOnTransport(existing)
                } else {
                    val tempTransport = openConfiguredTransport()
                    try {
                        initializeAdapter(tempTransport)
                        probeOnTransport(tempTransport)
                    } finally {
                        tempTransport.close()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                appendLog("Error en sondeo ECU: ${e.message}")
                _status.update { it.copy(lastError = e.message) }
            } finally {
                appendLog("=== FIN SONDEO ECU OBD2 ===")
                _status.update { it.copy(probing = false) }
            }
        }
    }

    private suspend fun probeOnTransport(transport: ObdTransport) {
        val standardProbes = listOf(
            "ATI",
            "ATRV",
            "ATDPN",
            "ATDP",
            "0100",
            "0120",
            "0140",
            "0160",
            "0180",
            "0104",
            "0105",
            "010B",
            "010C",
            "0110",
            "0124",
            "0134",
            "015E",
            "019D",
        )
        for (cmd in standardProbes) {
            val raw = runCatching { transport.transact(cmd, 2_000L) }
                .getOrElse { "ERR: ${it.message}" }
            val compact = ObdProtocolDecoder.cleanLines(raw).joinToString(" | ").ifEmpty { "<vacío>" }
            appendLog("$cmd -> $compact")
        }
        // Probe physical Engine ECU 7E0 UDS F45E (standard ISO 14229 mirror of PID 5E)
        runCatching {
            transport.transact("ATSH7E0", 1_500L)
            val udsRaw = transport.transact("22F45E", 2_000L)
            val udsCompact = ObdProtocolDecoder.cleanLines(udsRaw).joinToString(" | ").ifEmpty { "<vacío>" }
            appendLog("7E0 22F45E -> $udsCompact")
            // Restore default functional OBD-II header
            transport.transact("ATSH7DF", 1_500L)
        }.onFailure { error ->
            appendLog("7E0 UDS probe error: ${error.message}")
            runCatching { transport.transact("ATSH7DF", 1_000L) }.let { }
        }
    }

    private fun ensureConnectionLoop() {
        if (connectionJob?.isActive == true) return
        restartConnectionLoop()
    }

    private fun restartConnectionLoop() {
        cancelConnectionLoop(ObdConnectionState.DISCONNECTED)
        if (!settings.enabled || !settings.isConfigured) return
        connectionJob = scope.launch {
            runConnectionLoop()
        }
    }

    private fun cancelConnectionLoop(targetState: ObdConnectionState) {
        connectionJob?.cancel()
        connectionJob = null
        activeTransport?.close()
        activeTransport = null
        _status.update {
            it.copy(
                connectionState = targetState,
                activeTransport = null,
            )
        }
    }

    private suspend fun runConnectionLoop() {
        var backoffIndex = 0
        while (scope.isActive && settings.enabled && settings.isConfigured) {
            if (!hasBluetoothPermissions()) {
                _status.update { it.copy(connectionState = ObdConnectionState.PERMISSIONS_REQUIRED) }
                return
            }
            val adapter = bluetoothAdapter()
            if (adapter == null || !runCatching { adapter.isEnabled }.getOrDefault(false)) {
                _status.update { it.copy(connectionState = ObdConnectionState.BLUETOOTH_UNAVAILABLE) }
                delay(RECONNECT_BACKOFF_MS.last())
                continue
            }

            var transport: ObdTransport? = null
            try {
                _status.update {
                    it.copy(
                        connectionState = ObdConnectionState.CONNECTING,
                        lastError = null,
                    )
                }
                transport = openConfiguredTransport()
                activeTransport = transport
                _status.update {
                    it.copy(
                        connectionState = ObdConnectionState.INITIALIZING,
                        activeTransport = transport.transportType,
                    )
                }
                val info = initializeAdapter(transport)
                _status.update {
                    it.copy(
                        connectionState = ObdConnectionState.CONNECTED,
                        adapterInfo = info,
                        lastError = null,
                    )
                }
                backoffIndex = 0
                pollLoop(transport, info)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = e.message ?: e::class.java.simpleName
                Log.w(TAG, "OBD2 connection cycle failed: $message")
                appendLog("OBD2 desconectado/error: $message")
                _status.update {
                    it.copy(
                        connectionState = ObdConnectionState.ERROR,
                        activeTransport = null,
                        lastError = message,
                    )
                }
            } finally {
                transport?.close()
                if (activeTransport === transport) {
                    activeTransport = null
                }
            }

            if (!settings.enabled || !settings.isConfigured) break
            if (!engineRunning && !manualConnectRequested && settings.autoConnect) {
                _status.update { it.copy(connectionState = ObdConnectionState.SLEEPING) }
                break
            }
            val waitMs = RECONNECT_BACKOFF_MS[backoffIndex.coerceAtMost(RECONNECT_BACKOFF_MS.lastIndex)]
            backoffIndex++
            delay(waitMs)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun openConfiguredTransport(): ObdTransport {
        val address = settings.deviceAddress ?: error("No OBD2 address configured")
        val adapter = bluetoothAdapter() ?: error("BluetoothAdapter unavailable")
        val device = adapter.getRemoteDevice(address)
        val preferred = settings.transport
        val factory = transportFactory ?: { btAdapter, btDevice, type ->
            when (type) {
                ObdTransportType.BLE -> BleObdTransport(context, btDevice)
                ObdTransportType.CLASSIC_SPP -> ClassicSppObdTransport(btAdapter, btDevice)
            }
        }
        val transport = factory(adapter, device, preferred)
        appendLog("Conectando a ${settings.deviceName ?: address} vía ${preferred.name}...")
        transport.connect(CONNECT_TIMEOUT_MS)
        appendLog("Conectado (${transport.profileName ?: preferred.name})")
        return transport
    }

    private suspend fun initializeAdapter(transport: ObdTransport): ObdAdapterInfo {
        var elmVersion: String? = null
        for (cmd in ObdProtocolDecoder.INIT_COMMANDS_FAST_CAN) {
            val timeout = if (cmd == "ATZ") 2_500L else 1_200L
            val reply = transport.transact(cmd, timeout)
            if (cmd == "ATZ") {
                elmVersion = ObdProtocolDecoder.parseElmVersion(reply)
            }
        }
        if (elmVersion.isNullOrBlank()) {
            elmVersion = ObdProtocolDecoder.parseElmVersion(
                runCatching { transport.transact("ATI", 1_200L) }.getOrDefault(""),
            )
        }

        // Verify CAN 500k lock with 0100; fallback to auto-protocol ATSP0 if needed
        var reply0100 = transport.transact("0100", 2_500L)
        if (ObdProtocolDecoder.parseSupportedPidsBitmap(reply0100, 0x00) == null) {
            appendLog("ATSP6 sin respuesta en 0100; probando protocolo automático ATSP0...")
            transport.transact("ATSP0", 1_200L)
            reply0100 = transport.transact("0100", 4_000L)
        }
        val map01_20 = ObdProtocolDecoder.parseSupportedPidsBitmap(reply0100, 0x00) ?: 0L
        val map21_40 = if ((map01_20 and 1L) != 0L) {
            ObdProtocolDecoder.parseSupportedPidsBitmap(
                runCatching { transport.transact("0120", 1_500L) }.getOrDefault(""),
                0x20,
            ) ?: 0L
        } else {
            0L
        }
        val map41_60 = if ((map21_40 and 1L) != 0L) {
            ObdProtocolDecoder.parseSupportedPidsBitmap(
                runCatching { transport.transact("0140", 1_500L) }.getOrDefault(""),
                0x40,
            ) ?: 0L
        } else {
            0L
        }
        val map61_80 = if ((map41_60 and 1L) != 0L) {
            ObdProtocolDecoder.parseSupportedPidsBitmap(
                runCatching { transport.transact("0160", 1_500L) }.getOrDefault(""),
                0x60,
            ) ?: 0L
        } else {
            0L
        }
        val map81_A0 = if ((map61_80 and 1L) != 0L) {
            ObdProtocolDecoder.parseSupportedPidsBitmap(
                runCatching { transport.transact("0180", 1_500L) }.getOrDefault(""),
                0x80,
            ) ?: 0L
        } else {
            0L
        }

        val protocolDesc = ObdProtocolDecoder.parseProtocolDescription(
            runCatching { transport.transact("ATDP", 1_200L) }.getOrDefault(""),
        )

        // Probe UDS 22F45E on 7E0 only if standard 015E and 019D are not advertised
        var supportsUdsF45E = false
        val preliminary = ObdAdapterInfo(
            elmVersion = elmVersion,
            protocolDescription = protocolDesc,
            supportedPidBitmap01_20 = map01_20,
            supportedPidBitmap21_40 = map21_40,
            supportedPidBitmap41_60 = map41_60,
            supportedPidBitmap61_80 = map61_80,
            supportedPidBitmap81_A0 = map81_A0,
        )
        if (!preliminary.supportsMode01Pid(0x5E) && !preliminary.supportsMode01Pid(0x9D)) {
            runCatching {
                transport.transact("ATSH7E0", 1_200L)
                val udsReply = transport.transact("22F45E", 1_500L)
                supportsUdsF45E = ObdProtocolDecoder.parseUdsFuelRateF45E(udsReply) != null
                transport.transact("ATSH7DF", 1_200L)
            }.onFailure {
                runCatching { transport.transact("ATSH7DF", 1_000L) }.let { }
            }
        }

        val finalInfo = preliminary.copy(supportsUdsF45E = supportsUdsF45E)
        appendLog(
            "ELM=${elmVersion ?: "?"} · Proto=${protocolDesc ?: "?"} · " +
                "5E=${finalInfo.supportsMode01Pid(0x5E)} 9D=${finalInfo.supportsMode01Pid(0x9D)} " +
                "UDS=${supportsUdsF45E} 05=${finalInfo.supportsMode01Pid(0x05)} " +
                "10=${finalInfo.supportsMode01Pid(0x10)} 24=${finalInfo.supportsMode01Pid(0x24)} 34=${finalInfo.supportsMode01Pid(0x34)}",
        )
        return finalInfo
    }

    private suspend fun pollLoop(transport: ObdTransport, info: ObdAdapterInfo) {
        val supports5E = info.supportsMode01Pid(0x5E)
        val supports9D = !supports5E && info.supportsMode01Pid(0x9D)
        val supportsUdsF45E = !supports5E && !supports9D && info.supportsUdsF45E
        val supportsMaf = info.supportsMode01Pid(0x10)
        val lambdaPid = when {
            info.supportsMode01Pid(0x24) -> 0x24
            info.supportsMode01Pid(0x34) -> 0x34
            else -> null
        }
        val supportsCoolant = info.supportsMode01Pid(0x05) || !info.hasAnySupportedPid()
        val supportsLoad = info.supportsMode01Pid(0x04)
        val supportsMap = info.supportsMode01Pid(0x0B)

        var lastSlowPollMs = 0L
        var consecutiveErrors = 0

        while (scope.isActive && transport.isConnected && settings.enabled) {
            // Pause briefly if a manual probe is actively transacting on the same transport
            if (_status.value.probing) {
                delay(250L)
                continue
            }

            val cycleStartMs = elapsedClockMs()
            var anySuccess = false
            var fuelFlow: Double? = null
            var fuelSource = ObdFuelRateSource.NONE
            var maf: Double? = null
            var lambda: Double? = null
            var coolant: Double? = null
            var load: Double? = null
            var mapKpa: Int? = null
            var batteryVolts: Double? = null

            // Fast cycle: authoritative fuel flow
            when {
                supports5E -> {
                    val reply = transport.transact("015E", POLL_TIMEOUT_MS)
                    val parsed = ObdProtocolDecoder.parseFuelRatePid5E(reply)
                    if (parsed != null) {
                        fuelFlow = parsed
                        fuelSource = ObdFuelRateSource.PID_5E_FUEL_RATE
                        anySuccess = true
                    }
                }
                supports9D -> {
                    val reply = transport.transact("019D", POLL_TIMEOUT_MS)
                    val parsed = ObdProtocolDecoder.parseFuelRatePid9D(reply)
                    if (parsed != null) {
                        fuelFlow = parsed
                        fuelSource = ObdFuelRateSource.PID_9D_FUEL_RATE
                        anySuccess = true
                    }
                }
                supportsUdsF45E -> {
                    transport.transact("ATSH7E0", POLL_TIMEOUT_MS)
                    val reply = transport.transact("22F45E", POLL_TIMEOUT_MS)
                    transport.transact("ATSH7DF", POLL_TIMEOUT_MS)
                    val parsed = ObdProtocolDecoder.parseUdsFuelRateF45E(reply)
                    if (parsed != null) {
                        fuelFlow = parsed
                        fuelSource = ObdFuelRateSource.VAG_UDS_FUEL_RATE
                        anySuccess = true
                    }
                }
                supportsMaf && lambdaPid != null -> {
                    val mafReply = transport.transact("0110", POLL_TIMEOUT_MS)
                    maf = ObdProtocolDecoder.parseMafGramsPerSec(mafReply)
                    val lambdaCmd = if (lambdaPid == 0x24) "0124" else "0134"
                    val lambdaReply = transport.transact(lambdaCmd, POLL_TIMEOUT_MS)
                    lambda = ObdProtocolDecoder.parseWidebandLambda(lambdaReply, lambdaPid)
                    if (maf != null || lambda != null) anySuccess = true
                    val computed = ObdProtocolDecoder.dieselFuelFlowFromMafAndLambda(maf, lambda)
                    if (computed != null) {
                        fuelFlow = computed
                        fuelSource = ObdFuelRateSource.MAF_WIDEBAND_LAMBDA
                    }
                }
            }

            // Slow cycle (~every 5 s): coolant, engine load, intake pressure, battery voltage
            val nowMs = elapsedClockMs()
            if (lastSlowPollMs == 0L || nowMs - lastSlowPollMs >= SLOW_POLL_INTERVAL_MS) {
                lastSlowPollMs = nowMs
                if (supportsCoolant) {
                    coolant = ObdProtocolDecoder.parseCoolantTempCelsius(
                        runCatching { transport.transact("0105", POLL_TIMEOUT_MS) }.getOrDefault(""),
                    )
                    if (coolant != null) anySuccess = true
                }
                if (supportsLoad) {
                    load = ObdProtocolDecoder.parseEngineLoadPercent(
                        runCatching { transport.transact("0104", POLL_TIMEOUT_MS) }.getOrDefault(""),
                    )
                    if (load != null) anySuccess = true
                }
                if (supportsMap) {
                    mapKpa = ObdProtocolDecoder.parseIntakeManifoldPressureKpa(
                        runCatching { transport.transact("010B", POLL_TIMEOUT_MS) }.getOrDefault(""),
                    )
                    if (mapKpa != null) anySuccess = true
                }
                if (supportsMaf && maf == null) {
                    maf = ObdProtocolDecoder.parseMafGramsPerSec(
                        runCatching { transport.transact("0110", POLL_TIMEOUT_MS) }.getOrDefault(""),
                    )
                    if (maf != null) anySuccess = true
                }
                batteryVolts = ObdProtocolDecoder.parseBatteryVoltage(
                    runCatching { transport.transact("ATRV", POLL_TIMEOUT_MS) }.getOrDefault(""),
                )
                if (batteryVolts != null) anySuccess = true
            }

            val updatedAt = elapsedClockMs()
            if (anySuccess) {
                consecutiveErrors = 0
                _status.update { current ->
                    val prev = current.liveTelemetry
                    current.copy(
                        pollCount = current.pollCount + 1L,
                        liveTelemetry = prev.copy(
                            fuelFlowLitresPerHour = fuelFlow ?: prev.fuelFlowLitresPerHour,
                            fuelRateSource = if (fuelFlow != null) fuelSource else prev.fuelRateSource,
                            coolantTempCelsius = coolant ?: prev.coolantTempCelsius,
                            engineLoadPercent = load ?: prev.engineLoadPercent,
                            mafGramsPerSec = maf ?: prev.mafGramsPerSec,
                            lambdaEquivalenceRatio = lambda ?: prev.lambdaEquivalenceRatio,
                            intakeManifoldPressureKpa = mapKpa ?: prev.intakeManifoldPressureKpa,
                            batteryVoltageVolts = batteryVolts ?: prev.batteryVoltageVolts,
                            updatedAtElapsedMs = updatedAt,
                            fuelUpdatedAtElapsedMs = if (fuelFlow != null) updatedAt else prev.fuelUpdatedAtElapsedMs,
                            coolantUpdatedAtElapsedMs = if (coolant != null) updatedAt else prev.coolantUpdatedAtElapsedMs,
                        ),
                    )
                }
            } else {
                consecutiveErrors++
                if (consecutiveErrors >= MAX_CONSECUTIVE_EMPTY_POLLS) {
                    throw IllegalStateException("ECU sin respuesta tras $consecutiveErrors ciclos")
                }
            }

            val elapsedCycle = elapsedClockMs() - cycleStartMs
            val sleepMs = (FAST_POLL_INTERVAL_MS - elapsedCycle).coerceAtLeast(MIN_POLL_PAUSE_MS)
            delay(sleepMs)
        }
    }

    private fun recordDiscoveredDevice(device: ObdDiscoveredDevice) {
        synchronized(discoveredMap) {
            val existing = discoveredMap[device.address]
            // Prefer BLE entry if already discovered or update RSSI
            if (existing == null || device.transport == ObdTransportType.BLE) {
                discoveredMap[device.address] = device
            }
        }
        publishDiscoveredDevices(scanning = activeLeScanner != null)
    }

    private fun publishDiscoveredDevices(scanning: Boolean) {
        val sorted = synchronized(discoveredMap) {
            discoveredMap.values.sortedWith(
                compareByDescending<ObdDiscoveredDevice> { it.recommended }
                    .thenByDescending { it.rssi ?: Int.MIN_VALUE }
                    .thenBy { it.name.lowercase() },
            )
        }
        _status.update { it.copy(scanning = scanning, discoveredDevices = sorted) }
    }

    private fun appendLog(line: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(wallClockMs()))
        val formatted = "$stamp $line"
        val snapshot = synchronized(logLock) {
            if (recentLogs.size >= MAX_LOG_LINES) recentLogs.removeFirst()
            recentLogs.addLast(formatted)
            recentLogs.toList()
        }
        _status.update { it.copy(recentLogLines = snapshot) }
        onDiagnosticEvent?.invoke(formatted)
    }

    private fun buildInitialSnapshot(): ObdStatusSnapshot {
        val adapter = bluetoothAdapter()
        val permissionsOk = hasBluetoothPermissions()
        val btAvailable = adapter != null
        val btEnabled = btAvailable && runCatching { adapter.isEnabled }.getOrDefault(false)
        val state = when {
            !settings.enabled -> ObdConnectionState.DISABLED
            !btAvailable || !btEnabled -> ObdConnectionState.BLUETOOTH_UNAVAILABLE
            !permissionsOk -> ObdConnectionState.PERMISSIONS_REQUIRED
            else -> ObdConnectionState.DISCONNECTED
        }
        return ObdStatusSnapshot(
            enabled = settings.enabled,
            connectionState = state,
            configuredDeviceName = settings.deviceName,
            configuredDeviceAddress = settings.deviceAddress,
            preferredTransport = settings.transport,
            autoConnect = settings.autoConnect,
            bluetoothAvailable = btAvailable,
            bluetoothEnabled = btEnabled,
            permissionsGranted = permissionsOk,
        )
    }

    private fun bluetoothAdapter(): BluetoothAdapter? = runCatching {
        context.getSystemService(BluetoothManager::class.java)?.adapter
    }.getOrNull()

    fun hasBluetoothPermissions(): Boolean =
        REQUIRED_PERMISSIONS.all { permission ->
            ContextCompat.checkSelfPermission(context, permission) ==
                PackageManager.PERMISSION_GRANTED
        }

    companion object {
        private const val TAG = "ObdTelemetryManager"
        val REQUIRED_PERMISSIONS: Array<String> = arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
        )
        private const val SCAN_DURATION_MS = 10_000L
        private const val CONNECT_TIMEOUT_MS = 10_000L
        private const val POLL_TIMEOUT_MS = 1_500L
        private const val FAST_POLL_INTERVAL_MS = 450L
        private const val MIN_POLL_PAUSE_MS = 100L
        private const val SLOW_POLL_INTERVAL_MS = 5_000L
        private const val ENGINE_OFF_SLEEP_GRACE_MS = 30_000L
        private const val MAX_CONSECUTIVE_EMPTY_POLLS = 10
        private const val MAX_LOG_LINES = 80
        private val RECONNECT_BACKOFF_MS = longArrayOf(3_000L, 6_000L, 12_000L, 20_000L, 30_000L)
    }
}
