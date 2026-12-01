package com.disastermesh.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Tracks alert acknowledgements so they can be propagated back across BLE mesh hops
 * to offline originating devices.
 */
@Entity(tableName = "relay_acks")
data class RelayAckEntity(
    @PrimaryKey
    val alertId: String,
    val ackStatus: String,
    val acknowledgedByRole: String,
    val acknowledgedAt: Long,
    val notes: String? = null,
    val hopCount: Int = 0,
    val expiresAt: Long
)
