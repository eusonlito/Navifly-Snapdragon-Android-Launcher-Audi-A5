package com.lito.a5launcher.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.content.Context
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal interface ObdTransport {
    val transportType: ObdTransportType
    val profileName: String?
    val isConnected: Boolean

    suspend fun connect(timeoutMs: Long = 10_000L)
    suspend fun transact(command: String, timeoutMs: Long = 2_000L): String
    fun close()
}

/**
 * BLE GATT transport tailored to the Vgate iCar Pro BLE 4.0 (`18f0/2af0/2af1`)
 * with automatic fallback to `fff0/fff1/fff2`, `e7810a71/...`, or any generic
 * vendor Notify+Write pair discovered on the peripheral.
 */
@SuppressLint("MissingPermission")
internal class BleObdTransport(
    private val context: Context,
    private val device: BluetoothDevice,
) : ObdTransport {

    override val transportType: ObdTransportType = ObdTransportType.BLE

    @Volatile
    override var profileName: String? = null
        private set

    private val connectedFlag = AtomicBoolean(false)
    override val isConnected: Boolean
        get() = connectedFlag.get()

    private val transactionMutex = Mutex()
    private val responseLock = Any()
    private val responseBuffer = StringBuilder()

    @Volatile
    private var gatt: BluetoothGatt? = null

    @Volatile
    private var writeCharacteristic: BluetoothGattCharacteristic? = null

    @Volatile
    private var notifyCharacteristic: BluetoothGattCharacteristic? = null

    @Volatile
    private var maxChunkBytes: Int = DEFAULT_CHUNK_BYTES

    @Volatile
    private var connectDeferred: CompletableDeferred<Unit>? = null

    @Volatile
    private var servicesDeferred: CompletableDeferred<Unit>? = null

    @Volatile
    private var descriptorDeferred: CompletableDeferred<Unit>? = null

    @Volatile
    private var writeDeferred: CompletableDeferred<Unit>? = null

    @Volatile
    private var promptDeferred: CompletableDeferred<String>? = null

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                connectedFlag.set(true)
                connectDeferred?.complete(Unit)
            } else {
                connectedFlag.set(false)
                val failure = IOException("BLE disconnected (status=$status, state=$newState)")
                connectDeferred?.completeExceptionally(failure)
                servicesDeferred?.completeExceptionally(failure)
                descriptorDeferred?.completeExceptionally(failure)
                writeDeferred?.completeExceptionally(failure)
                synchronized(responseLock) {
                    promptDeferred?.completeExceptionally(failure)
                    promptDeferred = null
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS && mtu >= 23) {
                maxChunkBytes = (mtu - 3).coerceIn(DEFAULT_CHUNK_BYTES, 180)
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                servicesDeferred?.complete(Unit)
            } else {
                servicesDeferred?.completeExceptionally(
                    IOException("BLE service discovery failed (status=$status)"),
                )
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                descriptorDeferred?.complete(Unit)
            } else {
                descriptorDeferred?.completeExceptionally(
                    IOException("BLE notification enable failed (status=$status)"),
                )
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                writeDeferred?.complete(Unit)
            } else {
                writeDeferred?.completeExceptionally(
                    IOException("BLE write failed (status=$status)"),
                )
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            handleIncomingChunk(value)
        }
    }

    override suspend fun connect(timeoutMs: Long) {
        withTimeout(timeoutMs) {
            val connWaiter = CompletableDeferred<Unit>().also { connectDeferred = it }
            val activeGatt = device.connectGatt(
                context,
                false,
                gattCallback,
                BluetoothDevice.TRANSPORT_LE,
            ) ?: throw IOException("connectGatt returned null")
            gatt = activeGatt
            connWaiter.await()

            // Request larger MTU opportunistically; never fail if peripheral keeps 23 bytes.
            runCatching { activeGatt.requestMtu(REQUESTED_MTU) }.let { }

            val discoveryWaiter = CompletableDeferred<Unit>().also { servicesDeferred = it }
            if (!activeGatt.discoverServices()) {
                throw IOException("discoverServices() returned false")
            }
            discoveryWaiter.await()

            val (matchedName, notifyChar, writeChar) = resolveCharacteristics(activeGatt)
                ?: throw IOException("No compatible OBD2 BLE GATT service found")
            profileName = matchedName
            notifyCharacteristic = notifyChar
            writeCharacteristic = writeChar

            if (!activeGatt.setCharacteristicNotification(notifyChar, true)) {
                throw IOException("setCharacteristicNotification() returned false")
            }
            val cccd = notifyChar.getDescriptor(ObdKnownProfiles.CCCD_UUID)
            if (cccd != null) {
                val enableValue = if (
                    (notifyChar.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                ) {
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                } else {
                    BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                }
                val descWaiter = CompletableDeferred<Unit>().also { descriptorDeferred = it }
                val writeStatus = activeGatt.writeDescriptor(cccd, enableValue)
                if (writeStatus != BluetoothGatt.GATT_SUCCESS) {
                    throw IOException("writeDescriptor() returned $writeStatus")
                }
                descWaiter.await()
            }
        }
    }

    override suspend fun transact(command: String, timeoutMs: Long): String =
        transactionMutex.withLock {
            val activeGatt = gatt
            val txChar = writeCharacteristic
            if (!isConnected || activeGatt == null || txChar == null) {
                throw IOException("BLE OBD2 transport is not connected")
            }
            val payload = (command.trim() + "\r").toByteArray(StandardCharsets.US_ASCII)
            val waiter = CompletableDeferred<String>()
            synchronized(responseLock) {
                responseBuffer.setLength(0)
                promptDeferred = waiter
            }
            val writeType = if (
                (txChar.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
            ) {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            }
            try {
                withTimeout(timeoutMs) {
                    var offset = 0
                    while (offset < payload.size) {
                        val end = minOf(offset + maxChunkBytes, payload.size)
                        val chunk = payload.copyOfRange(offset, end)
                        val chunkWaiter = CompletableDeferred<Unit>().also { writeDeferred = it }
                        val status = activeGatt.writeCharacteristic(txChar, chunk, writeType)
                        if (status != BluetoothGatt.GATT_SUCCESS) {
                            throw IOException("writeCharacteristic() returned $status")
                        }
                        chunkWaiter.await()
                        offset = end
                    }
                    waiter.await()
                }
            } finally {
                synchronized(responseLock) {
                    if (promptDeferred === waiter) {
                        promptDeferred = null
                    }
                }
            }
        }

    override fun close() {
        connectedFlag.set(false)
        val active = gatt
        gatt = null
        writeCharacteristic = null
        notifyCharacteristic = null
        synchronized(responseLock) {
            promptDeferred?.cancel()
            promptDeferred = null
            responseBuffer.setLength(0)
        }
        runCatching { active?.disconnect() }.let { }
        runCatching { active?.close() }.let { }
    }

    private fun handleIncomingChunk(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val text = String(bytes, StandardCharsets.US_ASCII)
        synchronized(responseLock) {
            responseBuffer.append(text)
            val promptIndex = responseBuffer.indexOf('>')
            if (promptIndex >= 0) {
                val complete = responseBuffer.substring(0, promptIndex)
                responseBuffer.delete(0, promptIndex + 1)
                promptDeferred?.complete(complete)
                promptDeferred = null
            }
        }
    }

    private fun resolveCharacteristics(
        gatt: BluetoothGatt,
    ): Triple<String, BluetoothGattCharacteristic, BluetoothGattCharacteristic>? {
        for (profile in ObdKnownProfiles.BLE_PROFILES) {
            val service = gatt.getService(profile.serviceUuid) ?: continue
            val notifyChar = service.getCharacteristic(profile.notifyCharacteristicUuid) ?: continue
            val writeChar = service.getCharacteristic(profile.writeCharacteristicUuid) ?: continue
            return Triple(profile.name, notifyChar, writeChar)
        }
        // Generic vendor fallback: ignore standard GAP/GATT/DeviceInfo services (0x1800..0x180F)
        for (service in gatt.services) {
            val uuidLower = service.uuid.toString().lowercase()
            if (uuidLower.startsWith("0000180") && uuidLower.endsWith("-0000-1000-8000-00805f9b34fb")) {
                continue
            }
            val notifyChar = service.characteristics.firstOrNull { char ->
                (char.properties and (
                    BluetoothGattCharacteristic.PROPERTY_NOTIFY or
                        BluetoothGattCharacteristic.PROPERTY_INDICATE
                    )) != 0
            }
            val writeChar = service.characteristics.firstOrNull { char ->
                (char.properties and (
                    BluetoothGattCharacteristic.PROPERTY_WRITE or
                        BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                    )) != 0
            }
            if (notifyChar != null && writeChar != null) {
                return Triple("BLE GATT (${service.uuid.toString().take(8)})", notifyChar, writeChar)
            }
        }
        return null
    }

    private companion object {
        const val REQUESTED_MTU = 185
        const val DEFAULT_CHUNK_BYTES = 20
    }
}

/**
 * Classic Bluetooth RFCOMM SPP fallback transport (e.g. `Android-Vlink` mode
 * on Vgate iCar Pro or other Classic BT ELM327 adapters).
 */
@SuppressLint("MissingPermission")
internal class ClassicSppObdTransport(
    private val adapter: BluetoothAdapter?,
    private val device: BluetoothDevice,
) : ObdTransport {

    override val transportType: ObdTransportType = ObdTransportType.CLASSIC_SPP
    override val profileName: String = "Bluetooth Classic SPP"

    private val connectedFlag = AtomicBoolean(false)
    override val isConnected: Boolean
        get() = connectedFlag.get()

    private val transactionMutex = Mutex()

    @Volatile
    private var socket: BluetoothSocket? = null

    @Volatile
    private var input: InputStream? = null

    @Volatile
    private var output: OutputStream? = null

    override suspend fun connect(timeoutMs: Long) {
        withContext(Dispatchers.IO) {
            withTimeout(timeoutMs) {
                runCatching { adapter?.cancelDiscovery() }.let { }
                val opened = runCatching {
                    device.createInsecureRfcommSocketToServiceRecord(
                        ObdKnownProfiles.CLASSIC_SPP_UUID,
                    ).apply { connect() }
                }.getOrElse {
                    device.createRfcommSocketToServiceRecord(
                        ObdKnownProfiles.CLASSIC_SPP_UUID,
                    ).apply { connect() }
                }
                socket = opened
                input = opened.inputStream
                output = opened.outputStream
                connectedFlag.set(true)
            }
        }
    }

    override suspend fun transact(command: String, timeoutMs: Long): String =
        transactionMutex.withLock {
            withContext(Dispatchers.IO) {
                val outStream = output
                val inStream = input
                if (!isConnected || outStream == null || inStream == null) {
                    throw IOException("Classic SPP OBD2 transport is not connected")
                }
                withTimeout(timeoutMs) {
                    // Drain stale bytes if any
                    while (inStream.available() > 0) {
                        inStream.read()
                    }
                    val bytes = (command.trim() + "\r").toByteArray(StandardCharsets.US_ASCII)
                    outStream.write(bytes)
                    outStream.flush()
                    val buffer = StringBuilder()
                    val readChunk = ByteArray(128)
                    val deadlineMs = System.currentTimeMillis() + timeoutMs
                    while (System.currentTimeMillis() < deadlineMs) {
                        if (inStream.available() > 0) {
                            val count = inStream.read(readChunk)
                            if (count < 0) throw IOException("OBD2 SPP stream closed")
                            val piece = String(readChunk, 0, count, StandardCharsets.US_ASCII)
                            buffer.append(piece)
                            val promptIndex = buffer.indexOf('>')
                            if (promptIndex >= 0) {
                                return@withTimeout buffer.substring(0, promptIndex)
                            }
                        } else {
                            Thread.sleep(10L)
                        }
                    }
                    throw IOException("Timeout waiting for ELM327 prompt on '$command'")
                }
            }
        }

    override fun close() {
        connectedFlag.set(false)
        runCatching { input?.close() }.let { }
        runCatching { output?.close() }.let { }
        runCatching { socket?.close() }.let { }
        input = null
        output = null
        socket = null
    }
}
