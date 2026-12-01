package com.disastermesh.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Tracks seen packet IDs to enforce deduplication and prevent infinite BLE forwarding loops.
 */
@Entity(tableName = "seen_packets")
data class SeenPacketEntity(
    @PrimaryKey
    val alertId: String,
    val firstSeenAt: Long,
    val expiresAt: Long,
    val lastForwardedHop: Int
)
