package com.lito.a5launcher.adb

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbLocalClientTest {
    @Test
    fun `AdbPacket round-trips cleanly with checksum and magic`() {
        val payload = "host::features=cmd\u0000".toByteArray(Charsets.UTF_8)
        val original = AdbPacket(ADB_CMD_CNXN, ADB_PROTOCOL_VERSION, ADB_MAX_DATA, payload)
        val out = ByteArrayOutputStream()
        AdbLocalClient.writePacket(out, original)

        val decoded = AdbLocalClient.readPacket(DataInputStream(ByteArrayInputStream(out.toByteArray())))
        assertEquals(original, decoded)
        assertArrayEquals(payload, decoded.payload)
    }

    @Test
    fun `buildShellScriptCommand normalizes CRLF and base64-encodes script safely`() {
        val script = "#!/system/bin/sh\r\necho \"hola 'mundo'\"\r\nid\r\n"
        val cmd = buildShellScriptCommand(script)
        assertTrue(cmd.contains("base64 -d"))
        assertTrue(cmd.contains(ADB_EXIT_MARKER))

        val b64 = cmd.substringAfter("printf '%s' '").substringBefore("'")
        val decoded = String(Base64.getDecoder().decode(b64), Charsets.UTF_8)
        assertEquals("#!/system/bin/sh\necho \"hola 'mundo'\"\nid\n", decoded)
    }

    @Test
    fun `parseExitMarkerLine parses exit code and ignores normal lines`() {
        assertEquals(0, parseExitMarkerLine("${ADB_EXIT_MARKER}0"))
        assertEquals(127, parseExitMarkerLine("  ${ADB_EXIT_MARKER}127  "))
        assertNull(parseExitMarkerLine("uid=0(root)"))
        assertNull(parseExitMarkerLine(""))
    }

    @Test
    fun `AdbKeyStore generates valid Android public key, signature, and self-signed X509 cert`() {
        val keyPair = AdbKeyStore.generateRsa2048KeyPair()
        val pubLine = AdbKeyStore.encodeAndroidAdbPublicKey(keyPair.public as RSAPublicKey)
        assertTrue(pubLine.endsWith(" a5-cockpit@local"))
        val rawStruct = Base64.getDecoder().decode(pubLine.substringBefore(' '))
        assertEquals(524, rawStruct.size)

        val sig = AdbKeyStore.signAdbAuthToken(ByteArray(20) { it.toByte() }, keyPair)
        assertEquals(256, sig.size)

        val cert = AdbKeyStore.buildSelfSignedX509Certificate(keyPair)
        assertNotNull(cert)
        cert.verify(keyPair.public)
        assertTrue(cert.subjectX500Principal.name.contains("CN=A5Cockpit"))
    }
}
