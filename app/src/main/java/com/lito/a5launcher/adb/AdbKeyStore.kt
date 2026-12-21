package com.lito.a5launcher.adb

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Cipher

/**
 * Manages A5 Cockpit's persistent RSA-2048 ADB keypair, Android ADB public-key
 * encoding, AUTH token signing, and a minimal self-signed X.509 v3 certificate
 * for Android 14 Wireless Debugging TLS (`STLS`) sessions.
 */
internal class AdbKeyStore(private val storageDir: File) {
    private val privateKeyFile = File(storageDir, "adb_key.pkcs8")
    private val publicKeyFile = File(storageDir, "adb_key.x509")

    @Volatile
    private var cachedKeyPair: KeyPair? = null

    @Volatile
    private var cachedCertificate: X509Certificate? = null

    @Synchronized
    fun getOrCreateKeyPair(): KeyPair {
        cachedKeyPair?.let { return it }
        val loaded = loadKeyPair()
        if (loaded != null) {
            cachedKeyPair = loaded
            return loaded
        }
        val generated = generateRsa2048KeyPair()
        saveKeyPair(generated)
        cachedKeyPair = generated
        return generated
    }

    @Synchronized
    fun getOrCreateCertificate(): X509Certificate {
        cachedCertificate?.let { return it }
        val cert = buildSelfSignedX509Certificate(getOrCreateKeyPair())
        cachedCertificate = cert
        return cert
    }

    fun getAndroidPublicKeyLine(userHost: String = "a5-cockpit@local"): String =
        encodeAndroidAdbPublicKey(getOrCreateKeyPair().public as RSAPublicKey, userHost)

    fun signToken(token: ByteArray): ByteArray =
        signAdbAuthToken(token, getOrCreateKeyPair())

    private fun loadKeyPair(): KeyPair? = runCatching {
        if (!privateKeyFile.isFile || !publicKeyFile.isFile) return null
        val factory = KeyFactory.getInstance("RSA")
        val priv = factory.generatePrivate(PKCS8EncodedKeySpec(privateKeyFile.readBytes()))
        val pub = factory.generatePublic(X509EncodedKeySpec(publicKeyFile.readBytes()))
        KeyPair(pub, priv)
    }.getOrNull()

    private fun saveKeyPair(keyPair: KeyPair) {
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        privateKeyFile.writeBytes(keyPair.private.encoded)
        publicKeyFile.writeBytes(keyPair.public.encoded)
    }

    companion object {
        private const val RSA_KEY_WORDS = 64 // 2048 bits / 32 bits
        private val SHA1_DIGEST_INFO_PREFIX = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2B, 0x0E,
            0x03, 0x02, 0x1A, 0x05, 0x00, 0x04, 0x14,
        )

        fun generateRsa2048KeyPair(): KeyPair {
            val generator = KeyPairGenerator.getInstance("RSA")
            generator.initialize(2048)
            return generator.generateKeyPair()
        }

        fun signAdbAuthToken(token: ByteArray, keyPair: KeyPair): ByteArray {
            val payload = ByteArray(SHA1_DIGEST_INFO_PREFIX.size + token.size)
            System.arraycopy(SHA1_DIGEST_INFO_PREFIX, 0, payload, 0, SHA1_DIGEST_INFO_PREFIX.size)
            System.arraycopy(token, 0, payload, SHA1_DIGEST_INFO_PREFIX.size, token.size)
            val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            cipher.init(Cipher.ENCRYPT_MODE, keyPair.private)
            return cipher.doFinal(payload)
        }

        /**
         * Encodes a 2048-bit RSA public key in AOSP's 524-byte `RSAPublicKey`
         * binary struct, Base64-encoded with a `user@host` suffix.
         */
        fun encodeAndroidAdbPublicKey(
            publicKey: RSAPublicKey,
            userHost: String = "a5-cockpit@local",
        ): String {
            val r32 = BigInteger.ONE.shiftLeft(32)
            val n = publicKey.modulus
            val r = BigInteger.ONE.shiftLeft(RSA_KEY_WORDS * 32)
            val rr = r.modPow(BigInteger.valueOf(2), n)
            val n0inv = r32.subtract(n.modInverse(r32)).toInt()

            val buffer = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
            buffer.putInt(RSA_KEY_WORDS)
            buffer.putInt(n0inv)
            var nTemp = n
            for (i in 0 until RSA_KEY_WORDS) {
                val (quotient, remainder) = nTemp.divideAndRemainder(r32)
                buffer.putInt(remainder.toInt())
                nTemp = quotient
            }
            var rrTemp = rr
            for (i in 0 until RSA_KEY_WORDS) {
                val (quotient, remainder) = rrTemp.divideAndRemainder(r32)
                buffer.putInt(remainder.toInt())
                rrTemp = quotient
            }
            buffer.putInt(publicKey.publicExponent.toInt())
            val encoded = Base64.getEncoder().encodeToString(buffer.array())
            return "$encoded $userHost"
        }

        /**
         * Builds a standards-compliant DER-encoded self-signed X.509 v3 certificate
         * using only JDK crypto primitives (zero external dependencies).
         */
        fun buildSelfSignedX509Certificate(
            keyPair: KeyPair,
            commonName: String = "A5Cockpit",
            nowMillis: Long = System.currentTimeMillis(),
        ): X509Certificate {
            val oidSha256WithRsa = derOid(1, 2, 840, 113549, 1, 1, 11)
            val oidCommonName = derOid(2, 5, 4, 3)

            val algorithmIdentifier = derSequence(oidSha256WithRsa, derNull())
            val cnAttribute = derSequence(oidCommonName, derUtf8String(commonName))
            val name = derSequence(derSet(cnAttribute))

            val notBefore = formatGeneralizedTime(nowMillis - 86_400_000L)
            val notAfter = formatGeneralizedTime(nowMillis + 3650L * 86_400_000L)
            val validity = derSequence(
                derGeneralizedTime(notBefore),
                derGeneralizedTime(notAfter),
            )

            val version = derExplicitTag(0, derInteger(BigInteger.valueOf(2))) // v3
            val serial = derInteger(BigInteger.valueOf((nowMillis and 0x7FFF_FFFF_FFFF_FFFFL).coerceAtLeast(1L)))
            val subjectPublicKeyInfo = keyPair.public.encoded

            val tbsCertificate = derSequence(
                version,
                serial,
                algorithmIdentifier,
                name,
                validity,
                name,
                subjectPublicKeyInfo,
            )

            val signer = Signature.getInstance("SHA256withRSA")
            signer.initSign(keyPair.private)
            signer.update(tbsCertificate)
            val signatureBytes = signer.sign()

            val certificateDer = derSequence(
                tbsCertificate,
                algorithmIdentifier,
                derBitString(signatureBytes),
            )

            val factory = CertificateFactory.getInstance("X.509")
            return factory.generateCertificate(ByteArrayInputStream(certificateDer)) as X509Certificate
        }

        private fun formatGeneralizedTime(epochMillis: Long): String {
            val formatter = SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US)
            formatter.timeZone = TimeZone.getTimeZone("UTC")
            return formatter.format(Date(epochMillis))
        }

        private fun derTag(tag: Int, content: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(tag)
            val len = content.size
            when {
                len < 0x80 -> out.write(len)
                len <= 0xFF -> {
                    out.write(0x81)
                    out.write(len)
                }
                len <= 0xFFFF -> {
                    out.write(0x82)
                    out.write((len shr 8) and 0xFF)
                    out.write(len and 0xFF)
                }
                else -> {
                    out.write(0x83)
                    out.write((len shr 16) and 0xFF)
                    out.write((len shr 8) and 0xFF)
                    out.write(len and 0xFF)
                }
            }
            out.write(content)
            return out.toByteArray()
        }

        private fun derSequence(vararg items: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            items.forEach { out.write(it) }
            return derTag(0x30, out.toByteArray())
        }

        private fun derSet(vararg items: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            items.forEach { out.write(it) }
            return derTag(0x31, out.toByteArray())
        }

        private fun derExplicitTag(tagNumber: Int, content: ByteArray): ByteArray =
            derTag(0xA0 or tagNumber, content)

        private fun derInteger(value: BigInteger): ByteArray =
            derTag(0x02, value.toByteArray())

        private fun derBitString(bytes: ByteArray): ByteArray {
            val padded = ByteArray(bytes.size + 1)
            padded[0] = 0x00 // 0 unused bits
            System.arraycopy(bytes, 0, padded, 1, bytes.size)
            return derTag(0x03, padded)
        }

        private fun derNull(): ByteArray = byteArrayOf(0x05, 0x00)

        private fun derUtf8String(text: String): ByteArray =
            derTag(0x0C, text.toByteArray(Charsets.UTF_8))

        private fun derGeneralizedTime(text: String): ByteArray =
            derTag(0x18, text.toByteArray(Charsets.US_ASCII))

        private fun derOid(vararg arcs: Int): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(arcs[0] * 40 + arcs[1])
            for (i in 2 until arcs.size) {
                var value = arcs[i]
                val encoded = ByteArray(5)
                var pos = encoded.size
                encoded[--pos] = (value and 0x7F).toByte()
                value = value ushr 7
                while (value > 0) {
                    encoded[--pos] = ((value and 0x7F) or 0x80).toByte()
                    value = value ushr 7
                }
                out.write(encoded, pos, encoded.size - pos)
            }
            return derTag(0x06, out.toByteArray())
        }
    }
}
