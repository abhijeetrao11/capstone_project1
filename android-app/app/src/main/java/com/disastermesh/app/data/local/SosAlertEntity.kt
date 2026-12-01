package com.disastermesh.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sos_alerts")
data class SosAlertEntity(
    @PrimaryKey
    val alertId: String,
    val senderId: String,
    val relayedByDeviceId: String? = null,
    val isOwnAlert: Boolean,
    val messagePreview: String,
    val encryptedPayload: String,
    val senderSignature: String? = null,
    val latitude: Double,
    val longitude: Double,
    val locationAccuracy: Float? = null,
    val areaCode: String? = null,
    val createdTimestamp: Long,
    val receivedTimestamp: Long,
    val expirationTimestamp: Long,
    val hopCount: Int = 0,
    val maxHops: Int = 5,
    val deliveryStatus: DeliveryStatus = DeliveryStatus.QUEUED,
    val acknowledgementStatus: AcknowledgementStatus = AcknowledgementStatus.PENDING,
    val acknowledgementNotes: String? = null,
    val acknowledgedByRole: String? = null,
    val needsUpload: Boolean = true,
    val retryCount: Int = 0,
    val lastForwardAttemptAt: Long = 0L
)
