package com.example.builder

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class GeneratedKeystoreResult(
    val keystoreFile: File,
    val alias: String,
    val storeType: String,
    val sha256Fingerprint: String
)

class SigningKeyManager(private val context: Context) {

    val keystoresDir: File
        get() = File(context.filesDir, "keystores").apply { mkdirs() }

    suspend fun generatePkcs12Keystore(
        alias: String,
        storePassword: String,
        keyPassword: String,
        commonName: String,
        organization: String,
        validityYears: Int = 25
    ): Result<GeneratedKeystoreResult> = withContext(Dispatchers.IO) {
        try {
            require(alias.isNotBlank()) { "Key alias cannot be blank" }
            require(storePassword.length >= 6) { "Keystore password must be at least 6 characters" }
            require(keyPassword.length >= 6) { "Key password must be at least 6 characters" }

            val keyPairGen = KeyPairGenerator.getInstance("RSA")
            keyPairGen.initialize(2048, SecureRandom())
            val keyPair = keyPairGen.generateKeyPair()

            val notBefore = Date()
            val notAfter = Date(notBefore.time + validityYears.toLong() * 365L * 24L * 3600L * 1000L)
            val cert = buildSelfSignedX509Certificate(
                publicKey = keyPair.public.encoded,
                privateKey = keyPair.private,
                commonName = commonName.ifBlank { "Nexa Developer" },
                organization = organization.ifBlank { "Nexa Code Studio" },
                notBefore = notBefore,
                notAfter = notAfter
            )

            val ks = KeyStore.getInstance("PKCS12")
            ks.load(null, null)
            ks.setKeyEntry(alias, keyPair.private, keyPassword.toCharArray(), arrayOf(cert))

            val safeAlias = alias.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            val outFile = File(keystoresDir, "${safeAlias}_${System.currentTimeMillis()}.p12")
            FileOutputStream(outFile).use { fos ->
                ks.store(fos, storePassword.toCharArray())
            }

            val sha256 = sha256ColonHex(cert.encoded)
            Result.success(GeneratedKeystoreResult(outFile, alias, "PKCS12", sha256))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun importAndValidateKeystore(
        inputStream: InputStream,
        fileName: String,
        storePassword: String,
        preferredAlias: String?
    ): Result<GeneratedKeystoreResult> = withContext(Dispatchers.IO) {
        try {
            val bytes = inputStream.readBytes()
            val storeType = if (fileName.endsWith(".jks", ignoreCase = true)) "JKS" else "PKCS12"
            val ks = KeyStore.getInstance(storeType)
            ks.load(ByteArrayInputStream(bytes), storePassword.toCharArray())

            val aliases = ks.aliases().toList()
            require(aliases.isNotEmpty()) { "Keystore contains no entries" }
            val alias = if (!preferredAlias.isNullOrBlank() && ks.containsAlias(preferredAlias)) {
                preferredAlias
            } else {
                aliases.first()
            }
            val cert = ks.getCertificate(alias) as? X509Certificate
                ?: throw IllegalStateException("No X509 certificate found for alias '$alias'")

            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
            val dest = File(keystoresDir, "${System.currentTimeMillis()}_$safeName")
            dest.writeBytes(bytes)

            Result.success(
                GeneratedKeystoreResult(
                    keystoreFile = dest,
                    alias = alias,
                    storeType = storeType,
                    sha256Fingerprint = sha256ColonHex(cert.encoded)
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun verifyKeystore(keystoreFile: File, storePassword: String, alias: String): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val type = if (keystoreFile.extension.equals("jks", true)) "JKS" else "PKCS12"
                val ks = KeyStore.getInstance(type)
                FileInputStream(keystoreFile).use { fis -> ks.load(fis, storePassword.toCharArray()) }
                val cert = ks.getCertificate(alias) as? X509Certificate
                    ?: throw IllegalStateException("Alias '$alias' missing")
                Result.success(sha256ColonHex(cert.encoded))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun buildSelfSignedX509Certificate(
        publicKey: ByteArray,
        privateKey: PrivateKey,
        commonName: String,
        organization: String,
        notBefore: Date,
        notAfter: Date
    ): X509Certificate {
        val serial = BigInteger(63, SecureRandom()).abs()
        val sigAlgOid = oid(1, 2, 840, 113549, 1, 1, 11) // sha256WithRSAEncryption
        val algId = seq(sigAlgOid + byteArrayOf(0x05, 0x00))

        val rdnCn = set(seq(oid(2, 5, 4, 3) + utf8String(commonName)))
        val rdnOrg = set(seq(oid(2, 5, 4, 10) + utf8String(organization)))
        val nameSeq = seq(rdnCn + rdnOrg)

        val validity = seq(utcTime(notBefore) + utcTime(notAfter))
        val version = explicitTag(0, derInteger(BigInteger.valueOf(2)))

        val tbs = seq(
            version +
                derInteger(serial) +
                algId +
                nameSeq +
                validity +
                nameSeq +
                publicKey
        )

        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(privateKey)
        signer.update(tbs)
        val sigBytes = signer.sign()
        val bitStringSig = byteArrayOf(0x03) + derLength(sigBytes.size + 1) + byteArrayOf(0x00) + sigBytes

        val fullCert = seq(tbs + algId + bitStringSig)
        val cf = CertificateFactory.getInstance("X.509")
        return cf.generateCertificate(ByteArrayInputStream(fullCert)) as X509Certificate
    }

    private fun sha256ColonHex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(":") { "%02X".format(it) }

    private fun seq(content: ByteArray) = byteArrayOf(0x30) + derLength(content.size) + content
    private fun set(content: ByteArray) = byteArrayOf(0x31) + derLength(content.size) + content
    private fun explicitTag(tagNo: Int, content: ByteArray) =
        byteArrayOf((0xA0 or tagNo).toByte()) + derLength(content.size) + content

    private fun utf8String(s: String): ByteArray {
        val b = s.toByteArray(Charsets.UTF_8)
        return byteArrayOf(0x0C) + derLength(b.size) + b
    }

    private fun derInteger(v: BigInteger): ByteArray {
        val b = v.toByteArray()
        return byteArrayOf(0x02) + derLength(b.size) + b
    }

    private fun utcTime(date: Date): ByteArray {
        val sdf = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val b = sdf.format(date).toByteArray(Charsets.US_ASCII)
        return byteArrayOf(0x17) + derLength(b.size) + b
    }

    private fun oid(vararg parts: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(parts[0] * 40 + parts[1])
        for (i in 2 until parts.size) {
            var v = parts[i]
            val stack = mutableListOf<Int>()
            stack.add(v and 0x7F)
            v = v ushr 7
            while (v > 0) {
                stack.add((v and 0x7F) or 0x80)
                v = v ushr 7
            }
            for (j in stack.indices.reversed()) out.write(stack[j])
        }
        val b = out.toByteArray()
        return byteArrayOf(0x06) + derLength(b.size) + b
    }

    private fun derLength(len: Int): ByteArray = when {
        len < 128 -> byteArrayOf(len.toByte())
        len < 256 -> byteArrayOf(0x81.toByte(), len.toByte())
        len < 65536 -> byteArrayOf(0x82.toByte(), (len shr 8).toByte(), (len and 0xFF).toByte())
        else -> byteArrayOf(0x83.toByte(), (len shr 16).toByte(), (len shr 8).toByte(), (len and 0xFF).toByte())
    }
}
