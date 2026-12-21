package com.lito.a5launcher

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiInfo
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import java.net.Inet4Address
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class AdbWifiState(
    val hasPermission: Boolean = false,
    val adbWifiEnabled: Boolean = false,
    val connectedSsid: String? = null,
    val localIpAddress: String? = null,
    val trustedSsid: String? = null,
    val endpoint: String? = null,
    val detectedPort: Int? = null,
    val portLookupTimedOut: Boolean = false,
) {
    val connectedToTrustedWifi: Boolean
        get() = !trustedSsid.isNullOrBlank() && connectedSsid == trustedSsid
}

internal fun normalizeWifiSsid(rawSsid: String?): String? {
    val trimmed = rawSsid?.trim()?.removePrefix("\"")?.removeSuffix("\"")?.trim().orEmpty()
    if (trimmed.isEmpty() || trimmed.equals("<unknown ssid>", ignoreCase = true)) {
        return null
    }
    return trimmed
}

internal fun shouldAutoEnableAdbWifi(
    connectedSsid: String?,
    trustedSsid: String?,
    hasPermission: Boolean,
    currentlyEnabled: Boolean,
): Boolean {
    if (!hasPermission || currentlyEnabled) return false
    if (connectedSsid.isNullOrBlank() || trustedSsid.isNullOrBlank()) return false
    return connectedSsid == trustedSsid
}

internal fun parseAdbPort(rawValue: String?): Int? {
    val port = rawValue?.trim()?.toIntOrNull() ?: return null
    return port.takeIf { it in 1..65535 }
}

internal fun formatAdbEndpoint(host: String?, port: Int): String? {
    val cleanHost = host?.trim().orEmpty()
    if (cleanHost.isEmpty() || port !in 1..65535) return null
    return "$cleanHost:$port"
}

internal fun resolveAdbEndpointFromProperties(
    localIp: String?,
    tlsPortRaw: String?,
    tcpPortRaw: String?,
): String? {
    val port = parseAdbPort(tlsPortRaw) ?: parseAdbPort(tcpPortRaw) ?: return null
    return formatAdbEndpoint(localIp, port)
}

internal fun openWirelessDebuggingSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
        putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        } catch (_: Exception) {
            // Settings activity unavailable on this build.
        }
    }
}

/**
 * Monitors Wi-Fi connectivity and automatically enables Android 14 Wireless Debugging
 * (`Settings.Global.adb_wifi_enabled`) whenever the head unit connects to the user's
 * trusted Wi-Fi SSID (requires one-time `WRITE_SECURE_SETTINGS` grant via ADB).
 *
 * Resolves the live `<ip>:<port>` via system properties (`service.adb.tls.port` /
 * `service.adb.tcp.port`) and on-demand mDNS (`_adb-tls-connect._tcp.`) discovery,
 * falling back cleanly to the local IP after a short timeout on phone hotspots that
 * block mDNS multicast reflection.
 */
internal class AdbWifiAutoController(
    private val context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
    private val nsdManager = context.getSystemService(NsdManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val nsdExecutor = Executors.newSingleThreadExecutor()

    private val _state = MutableStateFlow(AdbWifiState())
    val state: StateFlow<AdbWifiState> = _state.asStateFlow()

    @Volatile private var activeWifiNetwork: Network? = null
    @Volatile private var latestSsid: String? = null
    @Volatile private var latestIp: String? = null
    @Volatile private var latestEndpoint: String? = null
    @Volatile private var latestPort: Int? = null
    @Volatile private var portLookupTimedOut = false
    private var networkCallbackRegistered = false
    private var settingsObserverRegistered = false
    private var nsdDiscoveryActive = false
    private val nsdLock = Any()
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val serviceCallbacks = LinkedHashMap<String, NsdManager.ServiceInfoCallback>()
    private val scheduledProbes = mutableListOf<Runnable>()

    private val networkCallback = object : ConnectivityManager.NetworkCallback(
        FLAG_INCLUDE_LOCATION_INFO,
    ) {
        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            if (!networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return
            activeWifiNetwork = network
            val wifiInfo = networkCapabilities.transportInfo as? WifiInfo
            latestSsid = normalizeWifiSsid(wifiInfo?.ssid)
            latestIp = readLocalIpv4(network)
            tryReadEndpointFromSystemProperties()
            refreshAndMaybeAutoEnable()
        }

        override fun onLost(network: Network) {
            if (activeWifiNetwork == network) {
                activeWifiNetwork = null
                latestSsid = null
                latestIp = null
                latestEndpoint = null
                latestPort = null
                portLookupTimedOut = false
                publishState()
            }
        }
    }

    private val adbWifiObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            val enabled = readAdbWifiEnabled()
            if (!enabled) {
                latestEndpoint = null
                latestPort = null
                portLookupTimedOut = false
                cancelScheduledProbes()
            }
            publishState()
            if (nsdDiscoveryActive && enabled) {
                restartEndpointDiscovery()
            }
        }
    }

    fun start() {
        readInitialActiveWifi()
        runCatching {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            connectivityManager?.registerNetworkCallback(request, networkCallback)
            networkCallbackRegistered = true
        }.onFailure {
            Log.w(TAG, "Wi-Fi callback registration failed: ${it.message}")
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.Global.getUriFor(SETTING_ADB_WIFI_ENABLED),
                false,
                adbWifiObserver,
            )
            settingsObserverRegistered = true
        }.onFailure {
            Log.w(TAG, "ADB Wi-Fi observer registration failed: ${it.message}")
        }
        refreshAndMaybeAutoEnable()
    }

    fun refresh() {
        readInitialActiveWifi()
        if (readAdbWifiEnabled()) {
            tryReadEndpointFromSystemProperties()
        }
        refreshAndMaybeAutoEnable()
    }

    fun setAdbWifiEnabled(enabled: Boolean): Boolean {
        if (!hasWriteSecureSettingsPermission()) {
            publishState()
            return false
        }
        val written = runCatching {
            Settings.Global.putInt(
                context.contentResolver,
                SETTING_ADB_WIFI_ENABLED,
                if (enabled) 1 else 0,
            )
        }.onFailure {
            Log.w(TAG, "Failed to update adb_wifi_enabled=$enabled: ${it.message}")
        }.getOrDefault(false)
        if (!enabled) {
            latestEndpoint = null
            latestPort = null
            portLookupTimedOut = false
            cancelScheduledProbes()
        }
        publishState()
        if (enabled && nsdDiscoveryActive) {
            restartEndpointDiscovery()
        }
        return written
    }

    fun saveCurrentWifiAsTrusted(): Boolean {
        readInitialActiveWifi()
        val ssid = latestSsid ?: return false
        prefs.edit { putString(PREF_TRUSTED_SSID, ssid) }
        refreshAndMaybeAutoEnable()
        return true
    }

    fun clearTrustedWifi() {
        prefs.edit { remove(PREF_TRUSTED_SSID) }
        publishState()
    }

    fun startEndpointDiscovery() {
        if (nsdDiscoveryActive) return
        nsdDiscoveryActive = true
        if (readAdbWifiEnabled()) {
            portLookupTimedOut = false
            beginEndpointDiscovery()
        }
    }

    fun stopEndpointDiscovery() {
        nsdDiscoveryActive = false
        cancelScheduledProbes()
        teardownNsdDiscovery()
    }

    fun close() {
        stopEndpointDiscovery()
        if (networkCallbackRegistered) {
            networkCallbackRegistered = false
            runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }.let { }
        }
        if (settingsObserverRegistered) {
            settingsObserverRegistered = false
            runCatching { context.contentResolver.unregisterContentObserver(adbWifiObserver) }.let { }
        }
        nsdExecutor.shutdownNow()
    }

    private fun refreshAndMaybeAutoEnable() {
        val hasPerm = hasWriteSecureSettingsPermission()
        val enabled = readAdbWifiEnabled()
        val trusted = readTrustedSsid()
        if (
            shouldAutoEnableAdbWifi(
                connectedSsid = latestSsid,
                trustedSsid = trusted,
                hasPermission = hasPerm,
                currentlyEnabled = enabled,
            )
        ) {
            Log.i(TAG, "Trusted Wi-Fi '$trusted' connected; enabling ADB Wi-Fi automatically.")
            setAdbWifiEnabled(true)
            return
        }
        publishState()
    }

    private fun publishState() {
        val enabled = readAdbWifiEnabled()
        _state.value = AdbWifiState(
            hasPermission = hasWriteSecureSettingsPermission(),
            adbWifiEnabled = enabled,
            connectedSsid = latestSsid,
            localIpAddress = latestIp,
            trustedSsid = readTrustedSsid(),
            endpoint = if (enabled) latestEndpoint else null,
            detectedPort = if (enabled) latestPort else null,
            portLookupTimedOut = enabled && latestEndpoint == null && portLookupTimedOut,
        )
    }

    private fun hasWriteSecureSettingsPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_SECURE_SETTINGS,
        ) == PackageManager.PERMISSION_GRANTED

    private fun readAdbWifiEnabled(): Boolean = runCatching {
        Settings.Global.getInt(context.contentResolver, SETTING_ADB_WIFI_ENABLED, 0) == 1
    }.getOrDefault(false)

    private fun readTrustedSsid(): String? =
        normalizeWifiSsid(prefs.getString(PREF_TRUSTED_SSID, null))

    private fun readInitialActiveWifi() {
        val cm = connectivityManager ?: return
        val active = activeWifiNetwork ?: cm.activeNetwork ?: return
        val caps = cm.getNetworkCapabilities(active) ?: return
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return
        activeWifiNetwork = active
        val wifiInfo = caps.transportInfo as? WifiInfo
        normalizeWifiSsid(wifiInfo?.ssid)?.let { latestSsid = it }
        readLocalIpv4(active)?.let { latestIp = it }
    }

    private fun readLocalIpv4(network: Network): String? = runCatching {
        connectivityManager?.getLinkProperties(network)
            ?.linkAddresses
            ?.firstOrNull { addr ->
                val host = addr.address
                host is Inet4Address && !host.isLoopbackAddress
            }
            ?.address
            ?.hostAddress
    }.getOrNull()

    @SuppressLint("PrivateApi")
    private fun readSystemProperty(key: String): String? = runCatching {
        val clazz = Class.forName("android.os.SystemProperties")
        val getter = clazz.getMethod("get", String::class.java, String::class.java)
        getter.invoke(null, key, "") as? String
    }.getOrNull()

    private fun tryReadEndpointFromSystemProperties(): Boolean {
        val port = parseAdbPort(readSystemProperty(PROP_ADB_TLS_PORT))
            ?: parseAdbPort(readSystemProperty(PROP_ADB_TCP_PORT))
            ?: return false
        latestPort = port
        val endpoint = formatAdbEndpoint(latestIp, port)
        if (endpoint != null) {
            latestEndpoint = endpoint
        }
        portLookupTimedOut = false
        publishState()
        return true
    }

    private fun restartEndpointDiscovery() {
        cancelScheduledProbes()
        teardownNsdDiscovery()
        portLookupTimedOut = false
        if (nsdDiscoveryActive && readAdbWifiEnabled()) {
            beginEndpointDiscovery()
        }
    }

    private fun beginEndpointDiscovery() {
        publishState()
        if (tryReadEndpointFromSystemProperties()) return
        schedulePropertyProbesAndTimeout()
        beginNsdDiscovery()
    }

    private fun schedulePropertyProbesAndTimeout() {
        cancelScheduledProbes()
        synchronized(scheduledProbes) {
            PROPERTY_PROBE_DELAYS_MS.forEach { delayMs ->
                val probe = Runnable {
                    if (!nsdDiscoveryActive || !readAdbWifiEnabled() || latestEndpoint != null) return@Runnable
                    tryReadEndpointFromSystemProperties()
                }
                scheduledProbes.add(probe)
                mainHandler.postDelayed(probe, delayMs)
            }
            val timeout = Runnable {
                if (!nsdDiscoveryActive || !readAdbWifiEnabled()) return@Runnable
                if (latestEndpoint == null && !tryReadEndpointFromSystemProperties()) {
                    portLookupTimedOut = true
                    publishState()
                }
            }
            scheduledProbes.add(timeout)
            mainHandler.postDelayed(timeout, PORT_LOOKUP_TIMEOUT_MS)
        }
    }

    private fun cancelScheduledProbes() {
        synchronized(scheduledProbes) {
            scheduledProbes.forEach { mainHandler.removeCallbacks(it) }
            scheduledProbes.clear()
        }
    }

    private fun beginNsdDiscovery() {
        val manager = nsdManager ?: return
        val listener = synchronized(nsdLock) {
            if (discoveryListener != null) return
            object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) = Unit

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    val key = serviceInfo.serviceName ?: return
                    val infoCallback = synchronized(nsdLock) {
                        if (!nsdDiscoveryActive || serviceCallbacks.containsKey(key)) return
                        val cb = object : NsdManager.ServiceInfoCallback {
                            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit

                            override fun onServiceUpdated(resolved: NsdServiceInfo) {
                                val port = resolved.port
                                if (port <= 0) return
                                val localIp = latestIp
                                val ipv4Hosts = resolved.hostAddresses
                                    .filterIsInstance<Inet4Address>()
                                    .mapNotNull { it.hostAddress }
                                val matchedHost = when {
                                    localIp != null && ipv4Hosts.contains(localIp) -> localIp
                                    localIp == null -> ipv4Hosts.firstOrNull()
                                    ipv4Hosts.isEmpty() -> localIp
                                    else -> null
                                }
                                formatAdbEndpoint(matchedHost, port)?.let { endpoint ->
                                    latestPort = port
                                    latestEndpoint = endpoint
                                    portLookupTimedOut = false
                                    publishState()
                                }
                            }

                            override fun onServiceLost() {
                                latestEndpoint = null
                                publishState()
                            }

                            override fun onServiceInfoCallbackUnregistered() = Unit
                        }
                        serviceCallbacks[key] = cb
                        cb
                    }
                    runCatching {
                        manager.registerServiceInfoCallback(serviceInfo, nsdExecutor, infoCallback)
                    }.onFailure {
                        synchronized(nsdLock) { serviceCallbacks.remove(key) }
                    }
                }

                override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                    val key = serviceInfo.serviceName ?: return
                    val removed = synchronized(nsdLock) {
                        val cb = serviceCallbacks.remove(key)
                        cb to serviceCallbacks.isEmpty()
                    }
                    removed.first?.let { cb ->
                        runCatching { manager.unregisterServiceInfoCallback(cb) }.let { }
                    }
                    if (removed.second) {
                        latestEndpoint = null
                        publishState()
                    }
                }

                override fun onDiscoveryStopped(serviceType: String) = Unit

                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    Log.w(TAG, "NSD start failed: $errorCode")
                    synchronized(nsdLock) { discoveryListener = null }
                }

                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                    synchronized(nsdLock) { discoveryListener = null }
                }
            }.also { discoveryListener = it }
        }
        runCatching {
            manager.discoverServices(
                ADB_TLS_SERVICE_TYPE,
                NsdManager.PROTOCOL_DNS_SD,
                listener,
            )
        }.onFailure {
            Log.w(TAG, "NSD discoverServices failed: ${it.message}")
            synchronized(nsdLock) { discoveryListener = null }
        }
    }

    private fun teardownNsdDiscovery() {
        val manager = nsdManager ?: return
        val toUnregister = synchronized(nsdLock) {
            val listener = discoveryListener
            discoveryListener = null
            val callbacks = serviceCallbacks.values.toList()
            serviceCallbacks.clear()
            listener to callbacks
        }
        toUnregister.first?.let { listener ->
            runCatching { manager.stopServiceDiscovery(listener) }.let { }
        }
        toUnregister.second.forEach { cb ->
            runCatching { manager.unregisterServiceInfoCallback(cb) }.let { }
        }
    }

    private companion object {
        const val TAG = "AdbWifiAutoController"
        const val PREFS_NAME = "launcher_settings"
        const val PREF_TRUSTED_SSID = "adb_wifi_trusted_ssid"
        const val SETTING_ADB_WIFI_ENABLED = "adb_wifi_enabled"
        const val ADB_TLS_SERVICE_TYPE = "_adb-tls-connect._tcp."
        const val PROP_ADB_TLS_PORT = "service.adb.tls.port"
        const val PROP_ADB_TCP_PORT = "service.adb.tcp.port"
        val PROPERTY_PROBE_DELAYS_MS = longArrayOf(500L, 1_500L, 3_000L)
        const val PORT_LOOKUP_TIMEOUT_MS = 4_000L
    }
}
