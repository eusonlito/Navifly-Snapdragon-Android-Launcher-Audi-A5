package com.lito.a5launcher.adb

import android.annotation.SuppressLint
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

internal const val ADB_CMD_CNXN = 0x4E584E43
internal const val ADB_CMD_AUTH = 0x48545541
internal const val ADB_CMD_STLS = 0x534C5453
internal const val ADB_CMD_OPEN = 0x4E45504F
internal const val ADB_CMD_OKAY = 0x59414B4F
internal const val ADB_CMD_CLSE = 0x45534C43
internal const val ADB_CMD_WRTE = 0x45545257

internal const val ADB_AUTH_TOKEN = 1
internal const val ADB_AUTH_SIGNATURE = 2
internal const val ADB_AUTH_RSAPUBLICKEY = 3

internal const val ADB_PROTOCOL_VERSION = 0x01000001
internal const val ADB_STLS_VERSION = 0x01000000
internal const val ADB_MAX_DATA = 1024 * 1024
internal const val ADB_EXIT_MARKER = "__A5_ADB_EXIT__:"

internal data class AdbPacket(
    val command: Int,
    val arg0: Int,
    val arg1: Int,
    val payload: ByteArray,
) {
    fun encode(): ByteArray {
        val header = ByteBuffer.allocate(24 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(command)
        header.putInt(arg0)
        header.putInt(arg1)
        header.putInt(payload.size)
        header.putInt(computeAdbChecksum(payload))
        header.putInt(command.inv())
        header.put(payload)
        return header.array()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AdbPacket) return false
        return command == other.command &&
            arg0 == other.arg0 &&
            arg1 == other.arg1 &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = command
        result = 31 * result + arg0
        result = 31 * result + arg1
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

internal fun computeAdbChecksum(payload: ByteArray): Int {
    var sum = 0
    for (byte in payload) {
        sum += byte.toInt() and 0xFF
    }
    return sum
}

internal fun normalizeScriptContent(rawScript: String): String =
    rawScript.replace("\r\n", "\n").replace('\r', '\n')

internal fun buildShellScriptCommand(rawScript: String): String {
    val normalized = normalizeScriptContent(rawScript)
    val encoded = Base64.getEncoder().encodeToString(normalized.toByteArray(Charsets.UTF_8))
    return "sh -c \"\$(printf '%s' '$encoded' | base64 -d)\" 2>&1; echo \"$ADB_EXIT_MARKER\$?\""
}

internal fun parseExitMarkerLine(line: String): Int? {
    val trimmed = line.trim()
    if (!trimmed.startsWith(ADB_EXIT_MARKER)) return null
    return trimmed.removePrefix(ADB_EXIT_MARKER).trim().toIntOrNull()
}

internal data class AdbShellResult(
    val banner: String,
    val exitCode: Int?,
    val output: String,
    val usedTls: Boolean,
)

/**
 * Lightweight local ADB client speaking the documented AOSP ADB binary protocol.
 *
 * Supports both:
 * - Plain ADB TCP (`127.0.0.1:5555`, authenticating directly when `ro.secure=0`
 *   or via RSA `AUTH` challenge-response otherwise), and
 * - Android 14 Wireless Debugging TLS 1.3 (`STLS` upgrade with client X.509 cert).
 */
internal class AdbLocalClient(
    private val keyStore: AdbKeyStore,
) {
    fun testConnection(
        host: String,
        port: Int,
    ): AdbShellResult = executeShellCommand(
        host = host,
        port = port,
        command = "id; echo \"$ADB_EXIT_MARKER\$?\"",
        connectTimeoutMs = 4_000,
        readTimeoutMs = 8_000,
    )

    fun executeScript(
        host: String,
        port: Int,
        scriptContent: String,
        onOutputLine: (String) -> Unit = {},
    ): AdbShellResult {
        val normalized = normalizeScriptContent(scriptContent)
        if (normalized.isBlank()) {
            throw IOException("El fichero de comandos está vacío.")
        }
        val base64 = Base64.getEncoder().encodeToString(normalized.toByteArray(Charsets.UTF_8))
        return if (base64.length <= INLINE_BASE64_LIMIT) {
            executeShellCommand(
                host = host,
                port = port,
                command = buildShellScriptCommand(normalized),
                onOutputLine = onOutputLine,
            )
        } else {
            executeChunkedScript(
                host = host,
                port = port,
                base64Script = base64,
                onOutputLine = onOutputLine,
            )
        }
    }

    fun executeShellCommand(
        host: String,
        port: Int,
        command: String,
        connectTimeoutMs: Int = 5_000,
        readTimeoutMs: Int = 30_000,
        onOutputLine: (String) -> Unit = {},
    ): AdbShellResult {
        require(port in 1..65535) { "Puerto ADB inválido: $port" }
        val session = openSession(host, port, connectTimeoutMs, readTimeoutMs)
        return session.use { active ->
            val result = active.runShell(command, onOutputLine)
            AdbShellResult(
                banner = active.banner,
                exitCode = result.first,
                output = result.second,
                usedTls = active.usedTls,
            )
        }
    }

    private fun executeChunkedScript(
        host: String,
        port: Int,
        base64Script: String,
        onOutputLine: (String) -> Unit,
    ): AdbShellResult {
        val session = openSession(host, port, connectTimeoutMs = 5_000, readTimeoutMs = 30_000)
        return session.use { active ->
            val tmpB64 = "/data/local/tmp/a5_adb_cmd.b64"
            val tmpSh = "/data/local/tmp/a5_adb_cmd.sh"
            active.runShell("rm -f $tmpB64 $tmpSh") {}
            var offset = 0
            while (offset < base64Script.length) {
                val end = (offset + CHUNK_SIZE).coerceAtMost(base64Script.length)
                val chunk = base64Script.substring(offset, end)
                active.runShell("printf '%s' '$chunk' >> $tmpB64") {}
                offset = end
            }
            val runCmd =
                "base64 -d $tmpB64 > $tmpSh && sh $tmpSh 2>&1; rc=\$?; rm -f $tmpB64 $tmpSh; echo \"$ADB_EXIT_MARKER\$rc\""
            val (exitCode, output) = active.runShell(runCmd, onOutputLine)
            AdbShellResult(
                banner = active.banner,
                exitCode = exitCode,
                output = output,
                usedTls = active.usedTls,
            )
        }
    }

    private fun openSession(
        host: String,
        port: Int,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
    ): AdbSession {
        val rawSocket = Socket()
        rawSocket.connect(InetSocketAddress(host, port), connectTimeoutMs)
        rawSocket.soTimeout = readTimeoutMs

        var currentSocket: Socket = rawSocket
        var input = DataInputStream(BufferedInputStream(currentSocket.getInputStream()))
        var output: OutputStream = BufferedOutputStream(currentSocket.getOutputStream())
        var usedTls = false

        try {
            writePacket(
                output,
                AdbPacket(
                    command = ADB_CMD_CNXN,
                    arg0 = ADB_PROTOCOL_VERSION,
                    arg1 = ADB_MAX_DATA,
                    payload = "host::features=cmd,stat_v2\u0000".toByteArray(Charsets.UTF_8),
                ),
            )

            var triedSignature = false
            while (true) {
                val packet = readPacket(input)
                when (packet.command) {
                    ADB_CMD_CNXN -> {
                        val banner = packet.payload.toString(Charsets.UTF_8).trimEnd('\u0000')
                        return AdbSession(currentSocket, input, output, banner, usedTls)
                    }
                    ADB_CMD_STLS -> {
                        writePacket(
                            output,
                            AdbPacket(
                                command = ADB_CMD_STLS,
                                arg0 = ADB_STLS_VERSION,
                                arg1 = 0,
                                payload = ByteArray(0),
                            ),
                        )
                        val tlsSocket = upgradeToTls(currentSocket, host, port)
                        currentSocket = tlsSocket
                        input = DataInputStream(BufferedInputStream(tlsSocket.getInputStream()))
                        output = BufferedOutputStream(tlsSocket.getOutputStream())
                        usedTls = true
                    }
                    ADB_CMD_AUTH -> {
                        if (packet.arg0 != ADB_AUTH_TOKEN) {
                            throw IOException("Autenticación ADB inesperada (tipo=${packet.arg0}).")
                        }
                        if (!triedSignature) {
                            triedSignature = true
                            val signed = keyStore.signToken(packet.payload)
                            writePacket(
                                output,
                                AdbPacket(
                                    command = ADB_CMD_AUTH,
                                    arg0 = ADB_AUTH_SIGNATURE,
                                    arg1 = 0,
                                    payload = signed,
                                ),
                            )
                        } else {
                            val pubKey = (keyStore.getAndroidPublicKeyLine() + "\u0000")
                                .toByteArray(Charsets.UTF_8)
                            writePacket(
                                output,
                                AdbPacket(
                                    command = ADB_CMD_AUTH,
                                    arg0 = ADB_AUTH_RSAPUBLICKEY,
                                    arg1 = 0,
                                    payload = pubKey,
                                ),
                            )
                        }
                    }
                    else -> {
                        throw IOException(
                            "Respuesta ADB inesperada durante conexión: 0x${packet.command.toString(16)}",
                        )
                    }
                }
            }
        } catch (e: Exception) {
            runCatching { currentSocket.close() }.let { }
            throw e
        }
    }

    @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
    private fun upgradeToTls(rawSocket: Socket, host: String, port: Int): SSLSocket {
        val keyPair = keyStore.getOrCreateKeyPair()
        val cert = keyStore.getOrCreateCertificate()
        val keyManager = object : X509ExtendedKeyManager() {
            private val alias = "a5-adb"
            override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String> =
                arrayOf(alias)
            override fun chooseClientAlias(
                keyType: Array<out String>?,
                issuers: Array<out Principal>?,
                socket: Socket?,
            ): String = alias
            override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null
            override fun chooseServerAlias(
                keyType: String?,
                issuers: Array<out Principal>?,
                socket: Socket?,
            ): String? = null
            override fun getCertificateChain(alias: String?): Array<X509Certificate> = arrayOf(cert)
            override fun getPrivateKey(alias: String?): PrivateKey = keyPair.private
        }
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val sslContext = SSLContext.getInstance("TLSv1.3")
        sslContext.init(arrayOf<KeyManager>(keyManager), arrayOf<TrustManager>(trustManager), SecureRandom())
        val tlsSocket = sslContext.socketFactory.createSocket(rawSocket, host, port, true) as SSLSocket
        tlsSocket.enabledProtocols = arrayOf("TLSv1.3")
        tlsSocket.startHandshake()
        return tlsSocket
    }

    private class AdbSession(
        private val socket: Socket,
        private val input: DataInputStream,
        private val output: OutputStream,
        val banner: String,
        val usedTls: Boolean,
    ) : AutoCloseable {
        private var nextLocalId = 1

        fun runShell(
            command: String,
            onOutputLine: (String) -> Unit,
        ): Pair<Int?, String> {
            val localId = nextLocalId++
            val destination = "shell:$command\u0000".toByteArray(Charsets.UTF_8)
            writePacket(
                output,
                AdbPacket(
                    command = ADB_CMD_OPEN,
                    arg0 = localId,
                    arg1 = 0,
                    payload = destination,
                ),
            )

            var remoteId = 0
            val pendingLine = StringBuilder()
            val fullOutput = StringBuilder()
            var exitCode: Int? = null

            fun emitCompletedLine(line: String) {
                val parsedExit = parseExitMarkerLine(line)
                if (parsedExit != null) {
                    exitCode = parsedExit
                    return
                }
                if (fullOutput.isNotEmpty()) fullOutput.append('\n')
                fullOutput.append(line)
                onOutputLine(line)
            }

            while (true) {
                val packet = try {
                    readPacket(input)
                } catch (_: EOFException) {
                    break
                }
                when (packet.command) {
                    ADB_CMD_OKAY -> {
                        if (packet.arg1 == localId && remoteId == 0) {
                            remoteId = packet.arg0
                        }
                    }
                    ADB_CMD_WRTE -> {
                        if (packet.arg1 == localId) {
                            if (remoteId == 0) remoteId = packet.arg0
                            writePacket(
                                output,
                                AdbPacket(
                                    command = ADB_CMD_OKAY,
                                    arg0 = localId,
                                    arg1 = remoteId,
                                    payload = ByteArray(0),
                                ),
                            )
                            val chunk = packet.payload
                                .toString(Charsets.UTF_8)
                                .replace("\r\n", "\n")
                                .replace('\r', '\n')
                            for (ch in chunk) {
                                if (ch == '\n') {
                                    emitCompletedLine(pendingLine.toString())
                                    pendingLine.setLength(0)
                                } else {
                                    pendingLine.append(ch)
                                }
                            }
                        }
                    }
                    ADB_CMD_CLSE -> {
                        if (packet.arg1 == localId) {
                            if (remoteId == 0) remoteId = packet.arg0
                            runCatching {
                                writePacket(
                                    output,
                                    AdbPacket(
                                        command = ADB_CMD_CLSE,
                                        arg0 = localId,
                                        arg1 = remoteId,
                                        payload = ByteArray(0),
                                    ),
                                )
                            }.let { }
                            break
                        }
                    }
                }
            }
            if (pendingLine.isNotEmpty()) {
                emitCompletedLine(pendingLine.toString())
            }
            return exitCode to fullOutput.toString()
        }

        override fun close() {
            runCatching { socket.close() }.let { }
        }
    }

    companion object {
        private const val INLINE_BASE64_LIMIT = 4_096
        private const val CHUNK_SIZE = 2_048

        internal fun writePacket(output: OutputStream, packet: AdbPacket) {
            output.write(packet.encode())
            output.flush()
        }

        internal fun readPacket(input: DataInputStream): AdbPacket {
            val headerBytes = ByteArray(24)
            input.readFully(headerBytes)
            val header = ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN)
            val command = header.int
            val arg0 = header.int
            val arg1 = header.int
            val dataLength = header.int
            val dataCrc = header.int
            val magic = header.int
            if (magic != command.inv()) {
                throw IOException("Cabecera ADB corrupta (magic inválido).")
            }
            if (dataLength < 0 || dataLength > ADB_MAX_DATA * 2) {
                throw IOException("Tamaño de paquete ADB inválido: $dataLength")
            }
            val payload = ByteArray(dataLength)
            if (dataLength > 0) {
                input.readFully(payload)
            }
            // Note: TLS ADB sessions may send 0 for data_crc32; verify when non-zero.
            if (dataCrc != 0 && computeAdbChecksum(payload) != dataCrc) {
                throw IOException("Checksum ADB inválido.")
            }
            return AdbPacket(command, arg0, arg1, payload)
        }
    }
}
