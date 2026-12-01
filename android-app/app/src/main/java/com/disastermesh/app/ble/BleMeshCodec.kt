package com.disastermesh.app.ble

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.zip.CRC32

/**
 * Documented DisasterMesh BLE Mesh Frame & Packet Codec (DMESH1).
 *
 * Frame layout (10-byte header + chunk payload):
 * - Byte 0..1 : Magic 'D' (0x44), 'M' (0x4D)
 * - Byte 2    : Protocol Version (0x01)
 * - Byte 3    : Packet Type (0x01 = SOS_ALERT, 0x02 = ACK_SYNC)
 * - Byte 4..5 : Transfer ID (unsigned 16-bit big-endian)
 * - Byte 6..7 : Chunk Index (unsigned 16-bit big-endian, 0-based)
 * - Byte 8..9 : Total Chunks (unsigned 16-bit big-endian, >= 1)
 * - Byte 10.. : Chunk bytes
 *
 * Reassembled body = UTF-8 JSON MeshPacket + 4-byte CRC32 (big-endian).
 */
object BleMeshCodec {

    val SERVICE_UUID: UUID = UUID.fromString("7D2EA001-5F3B-4A1E-9C4D-102030405001")
    val RX_CHAR_UUID: UUID = UUID.fromString("7D2EA002-5F3B-4A1E-9C4D-102030405001")
    val INFO_CHAR_UUID: UUID = UUID.fromString("7D2EA003-5F3B-4A1E-9C4D-102030405001")

    const val MAGIC_0: Byte = 0x44 // 'D'
    const val MAGIC_1: Byte = 0x4D // 'M'
    const val PROTOCOL_VERSION: Byte = 0x01
    const val HEADER_SIZE = 10
    const val DEFAULT_ATT_MTU = 23
    const val PREFERRED_ATT_MTU = 512

    const val TYPE_SOS_ALERT: Byte = 0x01
    const val TYPE_ACK_SYNC: Byte = 0x02

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    data class SosMeshPacket(
        val alertId: String,
        val senderId: String,
        val hopCount: Int,
        val maxHops: Int = 5,
        val createdAt: Long,
        val expiresAt: Long,
        val encryptedPayload: String,
        val senderSignature: String? = null,
        val areaCode: String? = null
    )

    @Serializable
    data class AckMeshPacket(
        val alertId: String,
        val ackStatus: String,
        val acknowledgedByRole: String,
        val acknowledgedAt: Long,
        val notes: String? = null,
        val hopCount: Int = 0,
        val maxHops: Int = 5,
        val expiresAt: Long
    )

    sealed interface DecodedMessage {
        data class Sos(val packet: SosMeshPacket) : DecodedMessage
        data class Ack(val packet: AckMeshPacket) : DecodedMessage
    }

    data class FrameHeader(
        val version: Byte,
        val packetType: Byte,
        val transferId: Int,
        val chunkIndex: Int,
        val totalChunks: Int,
        val payload: ByteArray
    )

    fun encodeSosPacket(packet: SosMeshPacket): ByteArray {
        val body = json.encodeToString(packet).toByteArray(Charsets.UTF_8)
        return appendCrc32(body)
    }

    fun encodeAckPacket(packet: AckMeshPacket): ByteArray {
        val body = json.encodeToString(packet).toByteArray(Charsets.UTF_8)
        return appendCrc32(body)
    }

    fun decodeMessage(packetType: Byte, bodyWithCrc: ByteArray): DecodedMessage {
        val verifiedJsonBytes = verifyAndStripCrc32(bodyWithCrc)
        val jsonStr = String(verifiedJsonBytes, Charsets.UTF_8)
        return when (packetType) {
            TYPE_SOS_ALERT -> DecodedMessage.Sos(json.decodeFromString<SosMeshPacket>(jsonStr))
            TYPE_ACK_SYNC -> DecodedMessage.Ack(json.decodeFromString<AckMeshPacket>(jsonStr))
            else -> throw IllegalArgumentException("Unknown BLE packet type: $packetType")
        }
    }

    fun fragment(
        encodedBodyWithCrc: ByteArray,
        packetType: Byte,
        transferId: Int,
        attMtu: Int = DEFAULT_ATT_MTU
    ): List<ByteArray> {
        val effectiveAttPayload = (attMtu - 3).coerceAtLeast(20)
        val maxChunkPayload = (effectiveAttPayload - HEADER_SIZE).coerceAtLeast(10)
        val totalChunks = ((encodedBodyWithCrc.size + maxChunkPayload - 1) / maxChunkPayload).coerceAtLeast(1)
        require(totalChunks <= 65535) { "Payload exceeds BLE frame chunk limit" }

        val frames = ArrayList<ByteArray>(totalChunks)
        for (chunkIndex in 0 until totalChunks) {
            val start = chunkIndex * maxChunkPayload
            val end = minOf(start + maxChunkPayload, encodedBodyWithCrc.size)
            val chunkLen = end - start

            val buffer = ByteBuffer.allocate(HEADER_SIZE + chunkLen).order(ByteOrder.BIG_ENDIAN)
            buffer.put(MAGIC_0)
            buffer.put(MAGIC_1)
            buffer.put(PROTOCOL_VERSION)
            buffer.put(packetType)
            buffer.putShort((transferId and 0xFFFF).toShort())
            buffer.putShort((chunkIndex and 0xFFFF).toShort())
            buffer.putShort((totalChunks and 0xFFFF).toShort())
            buffer.put(encodedBodyWithCrc, start, chunkLen)
            frames.add(buffer.array())
        }
        return frames
    }

    fun parseFrame(frame: ByteArray): FrameHeader {
        require(frame.size > HEADER_SIZE) { "BLE frame too short: ${frame.size}" }
        require(frame[0] == MAGIC_0 && frame[1] == MAGIC_1) { "Invalid BLE frame magic" }
        val version = frame[2]
        require(version == PROTOCOL_VERSION) { "Unsupported BLE protocol version: $version" }

        val buffer = ByteBuffer.wrap(frame).order(ByteOrder.BIG_ENDIAN)
        buffer.position(3)
        val packetType = buffer.get()
        val transferId = buffer.getShort().toInt() and 0xFFFF
        val chunkIndex = buffer.getShort().toInt() and 0xFFFF
        val totalChunks = buffer.getShort().toInt() and 0xFFFF

        require(totalChunks >= 1 && chunkIndex < totalChunks) {
            "Invalid chunk index $chunkIndex / $totalChunks"
        }

        val payload = ByteArray(frame.size - HEADER_SIZE)
        buffer.get(payload)
        return FrameHeader(
            version = version,
            packetType = packetType,
            transferId = transferId,
            chunkIndex = chunkIndex,
            totalChunks = totalChunks,
            payload = payload
        )
    }

    private fun appendCrc32(data: ByteArray): ByteArray {
        val crc = CRC32().apply { update(data) }.value
        return ByteBuffer.allocate(data.size + 4)
            .order(ByteOrder.BIG_ENDIAN)
            .put(data)
            .putInt(crc.toInt())
            .array()
    }

    private fun verifyAndStripCrc32(dataWithCrc: ByteArray): ByteArray {
        require(dataWithCrc.size > 4) { "Reassembled BLE payload missing CRC32" }
        val payloadLen = dataWithCrc.size - 4
        val payload = dataWithCrc.copyOfRange(0, payloadLen)
        val expectedCrc = ByteBuffer.wrap(dataWithCrc, payloadLen, 4)
            .order(ByteOrder.BIG_ENDIAN)
            .getInt()
            .toLong() and 0xFFFFFFFFL
        val actualCrc = CRC32().apply { update(payload) }.value
        require(actualCrc == expectedCrc) {
            "CRC32 mismatch on reassembled BLE payload (expected=$expectedCrc, actual=$actualCrc)"
        }
        return payload
    }

    /**
     * Stateful chunk reassembler keyed by (sourceAddress, transferId).
     */
    class ReassemblyBuffer(private val timeoutMs: Long = 30_000L) {
        private data class TransferKey(val sourceKey: String, val transferId: Int)
        private class PendingTransfer(
            val packetType: Byte,
            val totalChunks: Int,
            val createdAtMs: Long
        ) {
            val chunks: Array<ByteArray?> = arrayOfNulls(totalChunks)
            var receivedCount: Int = 0
        }

        private val pending = LinkedHashMap<TransferKey, PendingTransfer>()

        @Synchronized
        fun offerFrame(
            sourceKey: String,
            frameBytes: ByteArray,
            nowMs: Long = System.currentTimeMillis()
        ): DecodedMessage? {
            evictExpired(nowMs)
            val header = parseFrame(frameBytes)
            val key = TransferKey(sourceKey, header.transferId)

            val transfer = pending.getOrPut(key) {
                PendingTransfer(header.packetType, header.totalChunks, nowMs)
            }

            if (transfer.totalChunks != header.totalChunks || transfer.packetType != header.packetType) {
                pending.remove(key)
                return null
            }

            if (transfer.chunks[header.chunkIndex] == null) {
                transfer.chunks[header.chunkIndex] = header.payload
                transfer.receivedCount++
            }

            if (transfer.receivedCount == transfer.totalChunks) {
                pending.remove(key)
                val totalBytes = transfer.chunks.sumOf { it?.size ?: 0 }
                val combined = ByteArray(totalBytes)
                var offset = 0
                for (chunk in transfer.chunks) {
                    val bytes = chunk ?: return null
                    System.arraycopy(bytes, 0, combined, offset, bytes.size)
                    offset += bytes.size
                }
                return decodeMessage(transfer.packetType, combined)
            }

            return null
        }

        @Synchronized
        fun pendingTransferCount(): Int = pending.size

        private fun evictExpired(nowMs: Long) {
            val iterator = pending.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (nowMs - entry.value.createdAtMs > timeoutMs) {
                    iterator.remove()
                }
            }
        }
    }
}

/**
 * Multi-hop store-and-forward loop prevention & hop limit enforcement.
 */
object MeshForwardingPolicy {
    enum class Decision {
        ACCEPT_AND_FORWARD,
        ACCEPT_TERMINAL_HOP,
        DROP_DUPLICATE,
        DROP_EXPIRED,
        DROP_HOP_LIMIT
    }

    data class Evaluation(
        val decision: Decision,
        val storedHopCount: Int
    )

    fun evaluateIncomingSos(
        packet: BleMeshCodec.SosMeshPacket,
        alreadySeen: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): Evaluation {
        if (packet.expiresAt <= nowMs) {
            return Evaluation(Decision.DROP_EXPIRED, packet.hopCount)
        }
        if (alreadySeen) {
            return Evaluation(Decision.DROP_DUPLICATE, packet.hopCount)
        }
        if (packet.hopCount > packet.maxHops) {
            return Evaluation(Decision.DROP_HOP_LIMIT, packet.hopCount)
        }
        val nextHop = packet.hopCount + 1
        return if (nextHop < packet.maxHops) {
            Evaluation(Decision.ACCEPT_AND_FORWARD, nextHop)
        } else {
            Evaluation(Decision.ACCEPT_TERMINAL_HOP, nextHop)
        }
    }
}
