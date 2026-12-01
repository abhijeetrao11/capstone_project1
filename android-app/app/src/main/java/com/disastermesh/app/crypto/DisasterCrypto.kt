package com.disastermesh.app.crypto

import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptographic engine for DisasterMesh.
 *
 * Implements:
 * - Hybrid ECIES (Ephemeral EC P-256 ECDH + HKDF-SHA256 + AES-256-GCM) for SOS payloads.
 * - Optional dual-recipient wrapping ("server" + "area") so offline Area Admins can inspect
 *   local BLE alerts while ordinary Emergency User relay devices cannot read payload contents.
 * - ECDSA P-256 (SHA256withECDSA) signatures over canonical SOS metadata + ciphertext hash.
 *
 * Uses standard java.util.Base64 (available since API 26) so the same implementation runs in
 * Android runtime and JVM unit tests without Robolectric.
 */
object DisasterCrypto {

    private const val ENVELOPE_VERSION = 1
    private const val ALGORITHM_NAME = "ECDH-P256-HKDF-SHA256-AES-256-GCM"
    private const val GCM_TAG_BITS = 128
    private const val IV_BYTES = 12
    private const val CEK_BYTES = 32
    private val secureRandom = SecureRandom()

    data class EcKeyPairEncoded(
        val publicKeyBase64: String,
        val privateKeyBase64: String
    )

    data class SosPlaintextPayload(
        val message: String,
        val latitude: Double,
        val longitude: Double,
        val locationAccuracy: Float?,
        val areaCode: String?
    )

    fun generateEcP256KeyPair(): EcKeyPairEncoded {
        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        val kp: KeyPair = generator.generateKeyPair()
        val pubB64 = Base64.getEncoder().encodeToString(kp.public.encoded)
        val privB64 = Base64.getEncoder().encodeToString(kp.private.encoded)
        return EcKeyPairEncoded(pubB64, privB64)
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(input.toByteArray(StandardCharsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun encryptSosPayload(
        payload: SosPlaintextPayload,
        alertId: String,
        senderId: String,
        createdAtEpochMs: Long,
        serverPublicKeyBase64: String,
        areaPublicKeyBase64: String? = null
    ): String {
        require(serverPublicKeyBase64.isNotBlank()) {
            "Server public key is required to encrypt SOS payload."
        }

        val cek = ByteArray(CEK_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }

        val jsonPlaintext = JSONObject().apply {
            put("message", payload.message)
            put("latitude", payload.latitude)
            put("longitude", payload.longitude)
            if (payload.locationAccuracy != null) {
                put("locationAccuracy", payload.locationAccuracy.toDouble())
            }
            if (!payload.areaCode.isNullOrBlank()) {
                put("areaCode", payload.areaCode)
            }
        }.toString()

        val aad = buildPayloadAad(alertId, senderId, createdAtEpochMs)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(cek, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        cipher.updateAAD(aad)
        val ciphertextWithTag = cipher.doFinal(jsonPlaintext.toByteArray(StandardCharsets.UTF_8))

        val wrappedKeys = JSONObject().apply {
            put("server", wrapContentKey(cek, serverPublicKeyBase64, alertId, "server"))
            if (!areaPublicKeyBase64.isNullOrBlank()) {
                put("area", wrapContentKey(cek, areaPublicKeyBase64, alertId, "area"))
            }
        }

        return JSONObject().apply {
            put("v", ENVELOPE_VERSION)
            put("alg", ALGORITHM_NAME)
            put("alertId", alertId)
            put("senderId", senderId)
            put("createdAt", createdAtEpochMs)
            put("iv", Base64.getEncoder().encodeToString(iv))
            put("ciphertext", Base64.getEncoder().encodeToString(ciphertextWithTag))
            put("wrappedKeys", wrappedKeys)
        }.toString()
    }

    fun decryptSosPayload(
        envelopeJson: String,
        recipientPrivateKeyBase64: String,
        keySlot: String = "area"
    ): SosPlaintextPayload {
        val envelope = JSONObject(envelopeJson)
        val version = envelope.getInt("v")
        require(version == ENVELOPE_VERSION) { "Unsupported envelope version: $version" }

        val alertId = envelope.getString("alertId")
        val senderId = envelope.getString("senderId")
        val createdAt = envelope.getLong("createdAt")
        val wrappedKeys = envelope.getJSONObject("wrappedKeys")
        require(wrappedKeys.has(keySlot)) { "Missing wrapped key slot: $keySlot" }

        val slot = wrappedKeys.getJSONObject(keySlot)
        val cek = unwrapContentKey(slot, recipientPrivateKeyBase64, alertId, keySlot)

        val iv = Base64.getDecoder().decode(envelope.getString("iv"))
        val ciphertextWithTag = Base64.getDecoder().decode(envelope.getString("ciphertext"))
        val aad = buildPayloadAad(alertId, senderId, createdAt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(cek, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        cipher.updateAAD(aad)
        val plaintextBytes = cipher.doFinal(ciphertextWithTag)
        val obj = JSONObject(String(plaintextBytes, StandardCharsets.UTF_8))

        return SosPlaintextPayload(
            message = obj.getString("message"),
            latitude = obj.getDouble("latitude"),
            longitude = obj.getDouble("longitude"),
            locationAccuracy = if (obj.has("locationAccuracy") && !obj.isNull("locationAccuracy")) {
                obj.getDouble("locationAccuracy").toFloat()
            } else {
                null
            },
            areaCode = if (obj.has("areaCode") && !obj.isNull("areaCode")) {
                obj.getString("areaCode")
            } else {
                null
            }
        )
    }

    fun buildSignatureTranscript(
        alertId: String,
        senderId: String,
        createdAtEpochMs: Long,
        encryptedPayload: String
    ): String {
        return "$alertId|$senderId|$createdAtEpochMs|${sha256Hex(encryptedPayload)}"
    }

    fun signTranscript(transcript: String, privateKeyBase64: String): String {
        val privKey = decodePrivateKey(privateKeyBase64)
        val signature = Signature.getInstance("SHA256withECDSA")
        signature.initSign(privKey)
        signature.update(transcript.toByteArray(StandardCharsets.UTF_8))
        return Base64.getEncoder().encodeToString(signature.sign())
    }

    fun verifyTranscript(
        transcript: String,
        signatureBase64: String,
        publicKeyBase64: String
    ): Boolean {
        return try {
            val pubKey = decodePublicKey(publicKeyBase64)
            val signature = Signature.getInstance("SHA256withECDSA")
            signature.initVerify(pubKey)
            signature.update(transcript.toByteArray(StandardCharsets.UTF_8))
            signature.verify(Base64.getDecoder().decode(signatureBase64))
        } catch (_: Exception) {
            false
        }
    }

    private fun wrapContentKey(
        cek: ByteArray,
        recipientPublicKeyBase64: String,
        alertId: String,
        target: String
    ): JSONObject {
        val recipientPub = decodePublicKey(recipientPublicKeyBase64)
        val ephGenerator = KeyPairGenerator.getInstance("EC")
        ephGenerator.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        val ephKeyPair = ephGenerator.generateKeyPair()

        val keyAgreement = KeyAgreement.getInstance("ECDH")
        keyAgreement.init(ephKeyPair.private)
        keyAgreement.doPhase(recipientPub, true)
        val sharedSecret = keyAgreement.generateSecret()

        val wrapKey = deriveWrapKey(sharedSecret, alertId, target)
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val aad = "wrap|$target|$alertId".toByteArray(StandardCharsets.UTF_8)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(wrapKey, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        cipher.updateAAD(aad)
        val wrappedWithTag = cipher.doFinal(cek)

        return JSONObject().apply {
            put("ephemeralPublicKey", Base64.getEncoder().encodeToString(ephKeyPair.public.encoded))
            put("iv", Base64.getEncoder().encodeToString(iv))
            put("wrappedKey", Base64.getEncoder().encodeToString(wrappedWithTag))
        }
    }

    private fun unwrapContentKey(
        slot: JSONObject,
        recipientPrivateKeyBase64: String,
        alertId: String,
        target: String
    ): ByteArray {
        val recipientPriv = decodePrivateKey(recipientPrivateKeyBase64)
        val ephPub = decodePublicKey(slot.getString("ephemeralPublicKey"))

        val keyAgreement = KeyAgreement.getInstance("ECDH")
        keyAgreement.init(recipientPriv)
        keyAgreement.doPhase(ephPub, true)
        val sharedSecret = keyAgreement.generateSecret()

        val wrapKey = deriveWrapKey(sharedSecret, alertId, target)
        val iv = Base64.getDecoder().decode(slot.getString("iv"))
        val wrappedWithTag = Base64.getDecoder().decode(slot.getString("wrappedKey"))
        val aad = "wrap|$target|$alertId".toByteArray(StandardCharsets.UTF_8)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(wrapKey, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        cipher.updateAAD(aad)
        return cipher.doFinal(wrappedWithTag)
    }

    private fun deriveWrapKey(sharedSecret: ByteArray, alertId: String, target: String): ByteArray {
        val salt = alertId.toByteArray(StandardCharsets.UTF_8)
        val info = "DisasterMesh-KeyWrap-$target".toByteArray(StandardCharsets.UTF_8)
        return hkdfSha256(sharedSecret, salt, info, 32)
    }

    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        val effectiveSalt = if (salt.isEmpty()) ByteArray(32) else salt
        mac.init(SecretKeySpec(effectiveSalt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)

        val okm = ByteArray(length)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < length) {
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            val toCopy = minOf(t.size, length - offset)
            System.arraycopy(t, 0, okm, offset, toCopy)
            offset += toCopy
            counter++
        }
        return okm
    }

    private fun buildPayloadAad(alertId: String, senderId: String, createdAtEpochMs: Long): ByteArray {
        return "v$ENVELOPE_VERSION|$alertId|$senderId|$createdAtEpochMs".toByteArray(StandardCharsets.UTF_8)
    }

    private fun decodePublicKey(base64: String): PublicKey {
        val bytes = Base64.getDecoder().decode(base64)
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
    }

    private fun decodePrivateKey(base64: String): PrivateKey {
        val bytes = Base64.getDecoder().decode(base64)
        return KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(bytes))
    }
}
