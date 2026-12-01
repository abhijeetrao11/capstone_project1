package com.disastermesh.app

import com.disastermesh.app.ble.BleMeshCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class BleMeshCodecTest {

    @Test
    fun `fragments and reassembles SOS packet across minimum 23-byte ATT MTU`() {
        val packet = BleMeshCodec.SosMeshPacket(
            alertId = UUID.randomUUID().toString(),
            senderId = "dm-origin-node",
            hopCount = 1,
            maxHops = 5,
            createdAt = 1733000000000L,
            expiresAt = 1733086400000L,
            encryptedPayload = "{" + "\"v\":1,\"ciphertext\":\"" + "A".repeat(420) + "\"}",
            senderSignature = "sig-abc-123",
            areaCode = "SECTOR-NORTH"
        )

        val bodyWithCrc = BleMeshCodec.encodeSosPacket(packet)
        val frames = BleMeshCodec.fragment(
            encodedBodyWithCrc = bodyWithCrc,
            packetType = BleMeshCodec.TYPE_SOS_ALERT,
            transferId = 42,
            attMtu = BleMeshCodec.DEFAULT_ATT_MTU
        )

        assertTrue("Minimum MTU should split payload into multiple frames", frames.size > 15)

        val buffer = BleMeshCodec.ReassemblyBuffer()
        var result: BleMeshCodec.DecodedMessage? = null

        // Deliver in reverse order to verify out-of-order reassembly
        for (frame in frames.reversed()) {
            val out = buffer.offerFrame("AA:BB:CC:DD:EE:FF", frame)
            if (out != null) {
                result = out
            }
        }

        assertNotNull(result)
        assertTrue(result is BleMeshCodec.DecodedMessage.Sos)
        val decoded = (result as BleMeshCodec.DecodedMessage.Sos).packet
        assertEquals(packet.alertId, decoded.alertId)
        assertEquals(packet.senderId, decoded.senderId)
        assertEquals(packet.hopCount, decoded.hopCount)
        assertEquals(packet.encryptedPayload, decoded.encryptedPayload)
        assertEquals(0, buffer.pendingTransferCount())
    }

    @Test
    fun `rejects corrupted payload via CRC32 verification`() {
        val ack = BleMeshCodec.AckMeshPacket(
            alertId = UUID.randomUUID().toString(),
            ackStatus = "ACKNOWLEDGED",
            acknowledgedByRole = "AREA_ADMIN",
            acknowledgedAt = 1733000500000L,
            notes = "Help dispatched",
            hopCount = 0,
            maxHops = 5,
            expiresAt = 1733086400000L
        )
        val bodyWithCrc = BleMeshCodec.encodeAckPacket(ack)
        val frames = BleMeshCodec.fragment(
            encodedBodyWithCrc = bodyWithCrc,
            packetType = BleMeshCodec.TYPE_ACK_SYNC,
            transferId = 7,
            attMtu = BleMeshCodec.PREFERRED_ATT_MTU
        )
        assertEquals(1, frames.size)

        val corrupted = frames[0].copyOf()
        corrupted[corrupted.size - 6] = (corrupted[corrupted.size - 6].toInt() xor 0xFF).toByte()

        val buffer = BleMeshCodec.ReassemblyBuffer()
        var threw = false
        try {
            val res = buffer.offerFrame("11:22:33:44:55:66", corrupted)
            assertNull(res)
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Corrupted CRC32 frame must throw", threw)
    }
}
