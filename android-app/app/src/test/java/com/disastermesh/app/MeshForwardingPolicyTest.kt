package com.disastermesh.app

import com.disastermesh.app.ble.BleMeshCodec
import com.disastermesh.app.ble.MeshForwardingPolicy
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

class MeshForwardingPolicyTest {

    private fun samplePacket(hopCount: Int, maxHops: Int = 5, expiresAt: Long = 2000L) =
        BleMeshCodec.SosMeshPacket(
            alertId = UUID.randomUUID().toString(),
            senderId = "dm-a",
            hopCount = hopCount,
            maxHops = maxHops,
            createdAt = 1000L,
            expiresAt = expiresAt,
            encryptedPayload = "{\"v\":1}"
        )

    @Test
    fun `simulates multi-hop forwarding up to maxHops`() {
        val now = 1500L
        // Device A (hop 0) -> Device B receives -> increments to 1 and forwards
        val hopB = MeshForwardingPolicy.evaluateIncomingSos(samplePacket(hopCount = 0, maxHops = 3), false, now)
        assertEquals(MeshForwardingPolicy.Decision.ACCEPT_AND_FORWARD, hopB.decision)
        assertEquals(1, hopB.storedHopCount)

        // Device B (hop 1) -> Device C receives -> increments to 2 and forwards
        val hopC = MeshForwardingPolicy.evaluateIncomingSos(samplePacket(hopCount = 1, maxHops = 3), false, now)
        assertEquals(MeshForwardingPolicy.Decision.ACCEPT_AND_FORWARD, hopC.decision)
        assertEquals(2, hopC.storedHopCount)

        // Device C (hop 2) -> Device D receives -> terminal hop 3, stores locally, stops forwarding
        val hopD = MeshForwardingPolicy.evaluateIncomingSos(samplePacket(hopCount = 2, maxHops = 3), false, now)
        assertEquals(MeshForwardingPolicy.Decision.ACCEPT_TERMINAL_HOP, hopD.decision)
        assertEquals(3, hopD.storedHopCount)
    }

    @Test
    fun `drops duplicate, expired, and over-limit packets`() {
        val now = 5000L

        val dup = MeshForwardingPolicy.evaluateIncomingSos(samplePacket(hopCount = 1, expiresAt = 9000L), true, now)
        assertEquals(MeshForwardingPolicy.Decision.DROP_DUPLICATE, dup.decision)

        val expired = MeshForwardingPolicy.evaluateIncomingSos(samplePacket(hopCount = 1, expiresAt = 4000L), false, now)
        assertEquals(MeshForwardingPolicy.Decision.DROP_EXPIRED, expired.decision)

        val overLimit = MeshForwardingPolicy.evaluateIncomingSos(samplePacket(hopCount = 6, maxHops = 5, expiresAt = 9000L), false, now)
        assertEquals(MeshForwardingPolicy.Decision.DROP_HOP_LIMIT, overLimit.decision)
    }
}
