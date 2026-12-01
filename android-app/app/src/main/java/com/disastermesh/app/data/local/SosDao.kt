package com.disastermesh.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SosDao {

    @Query("SELECT * FROM sos_alerts ORDER BY createdTimestamp DESC")
    fun observeAllAlerts(): Flow<List<SosAlertEntity>>

    @Query("SELECT * FROM sos_alerts WHERE isOwnAlert = 1 ORDER BY createdTimestamp DESC")
    fun observeOwnAlerts(): Flow<List<SosAlertEntity>>

    @Query("SELECT * FROM sos_alerts WHERE alertId = :alertId LIMIT 1")
    suspend fun getById(alertId: String): SosAlertEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAlertIgnore(alert: SosAlertEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAlert(alert: SosAlertEntity)

    @Query(
        """
        SELECT * FROM sos_alerts
        WHERE needsUpload = 1
          AND expirationTimestamp > :nowMs
        ORDER BY createdTimestamp ASC
        """
    )
    suspend fun getAlertsNeedingUpload(nowMs: Long): List<SosAlertEntity>

    @Query(
        """
        SELECT * FROM sos_alerts
        WHERE deliveryStatus IN ('QUEUED', 'MESH_FORWARDED')
          AND acknowledgementStatus = 'PENDING'
          AND hopCount < maxHops
          AND expirationTimestamp > :nowMs
        ORDER BY createdTimestamp ASC
        """
    )
    suspend fun getAlertsForBleRelay(nowMs: Long): List<SosAlertEntity>

    @Query(
        """
        UPDATE sos_alerts
        SET deliveryStatus = :deliveryStatus,
            needsUpload = :needsUpload,
            retryCount = retryCount + 1
        WHERE alertId = :alertId
        """
    )
    suspend fun updateUploadResult(
        alertId: String,
        deliveryStatus: DeliveryStatus,
        needsUpload: Boolean
    )

    @Query(
        """
        UPDATE sos_alerts
        SET lastForwardAttemptAt = :attemptAtMs,
            deliveryStatus = CASE
                WHEN deliveryStatus = 'QUEUED' THEN 'MESH_FORWARDED'
                ELSE deliveryStatus
            END
        WHERE alertId = :alertId
        """
    )
    suspend fun markRelayAttempted(alertId: String, attemptAtMs: Long)

    @Query(
        """
        UPDATE sos_alerts
        SET acknowledgementStatus = :ackStatus,
            deliveryStatus = 'ACKNOWLEDGED',
            acknowledgementNotes = :notes,
            acknowledgedByRole = :acknowledgedByRole
        WHERE alertId = :alertId
        """
    )
    suspend fun markAcknowledged(
        alertId: String,
        ackStatus: AcknowledgementStatus,
        notes: String?,
        acknowledgedByRole: String?
    )

    @Query(
        """
        UPDATE sos_alerts
        SET deliveryStatus = 'EXPIRED'
        WHERE expirationTimestamp <= :nowMs
          AND acknowledgementStatus = 'PENDING'
          AND deliveryStatus != 'EXPIRED'
        """
    )
    suspend fun expireOldAlerts(nowMs: Long): Int

    // Seen packet deduplication
    @Query("SELECT * FROM seen_packets WHERE alertId = :alertId LIMIT 1")
    suspend fun getSeenPacket(alertId: String): SeenPacketEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSeenPacket(packet: SeenPacketEntity)

    @Query("DELETE FROM seen_packets WHERE expiresAt <= :nowMs")
    suspend fun purgeExpiredSeenPackets(nowMs: Long)

    // Relay acknowledgements
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRelayAck(ack: RelayAckEntity)

    @Query("SELECT * FROM relay_acks WHERE expiresAt > :nowMs AND hopCount < 5")
    suspend fun getActiveRelayAcks(nowMs: Long): List<RelayAckEntity>
}
