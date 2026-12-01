package com.disastermesh.app

import com.disastermesh.app.crypto.DisasterCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class DisasterCryptoTest {

    @Test
    fun `encrypts payload with ECIES and AES-256-GCM and blocks unauthorized decryption`() {
        val serverKeys = DisasterCrypto.generateEcP256KeyPair()
        val areaKeys = DisasterCrypto.generateEcP256KeyPair()
        val rogueKeys = DisasterCrypto.generateEcP256KeyPair()

        val alertId = UUID.randomUUID().toString()
        val senderId = "dm-test-001"
        val createdAt = 1733000000000L

        val plaintext = DisasterCrypto.SosPlaintextPayload(
            message = "Emergency! Need immediate medical assistance.",
            latitude = 37.7749,
            longitude = -122.4194,
            locationAccuracy = 7.5f,
            areaCode = "SECTOR-NORTH"
        )

        val envelope = DisasterCrypto.encryptSosPayload(
            payload = plaintext,
            alertId = alertId,
            senderId = senderId,
            createdAtEpochMs = createdAt,
            serverPublicKeyBase64 = serverKeys.publicKeyBase64,
            areaPublicKeyBase64 = areaKeys.publicKeyBase64
        )

        assertFalse(envelope.contains("medical assistance"))
        assertFalse(envelope.contains("37.7749"))

        val decryptedServer = DisasterCrypto.decryptSosPayload(
            envelopeJson = envelope,
            recipientPrivateKeyBase64 = serverKeys.privateKeyBase64,
            keySlot = "server"
        )
        assertEquals(plaintext.message, decryptedServer.message)
        assertEquals(plaintext.latitude, decryptedServer.latitude, 0.0001)

        val decryptedArea = DisasterCrypto.decryptSosPayload(
            envelopeJson = envelope,
            recipientPrivateKeyBase64 = areaKeys.privateKeyBase64,
            keySlot = "area"
        )
        assertEquals(plaintext.message, decryptedArea.message)

        var rogueFailed = false
        try {
            DisasterCrypto.decryptSosPayload(envelope, rogueKeys.privateKeyBase64, "server")
        } catch (_: Exception) {
            rogueFailed = true
        }
        assertTrue("Unauthorized relay key must fail decryption", rogueFailed)
    }

    @Test
    fun `signs and verifies ECDSA P-256 device transcript`() {
        val deviceKeys = DisasterCrypto.generateEcP256KeyPair()
        val transcript = DisasterCrypto.buildSignatureTranscript(
            alertId = UUID.randomUUID().toString(),
            senderId = "dm-node-1",
            createdAtEpochMs = 1733000000000L,
            encryptedPayload = "{\"v\":1}"
        )

        val sig = DisasterCrypto.signTranscript(transcript, deviceKeys.privateKeyBase64)
        assertTrue(DisasterCrypto.verifyTranscript(transcript, sig, deviceKeys.publicKeyBase64))
        assertFalse(DisasterCrypto.verifyTranscript("${transcript}x", sig, deviceKeys.publicKeyBase64))
    }
}
