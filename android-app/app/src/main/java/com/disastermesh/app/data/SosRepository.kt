package com.disastermesh.app.data

import android.util.Log
import com.disastermesh.app.ble.BleMeshCodec
import com.disastermesh.app.ble.BleMeshManager
import com.disastermesh.app.ble.MeshForwardingPolicy
import com.disastermesh.app.crypto.DisasterCrypto
import com.disastermesh.app.data.local.AcknowledgementStatus
import com.disastermesh.app.data.local.DeliveryStatus
import com.disastermesh.app.data.local.RelayAckEntity
import com.disastermesh.app.data.local.SecurePrefs
import com.disastermesh.app.data.local.SeenPacketEntity
import com.disastermesh.app.data.local.SosAlertEntity
import com.disastermesh.app.data.local.SosDao
import com.disastermesh.app.data.local.UserRole
import com.disastermesh.app.location.GpsCoordinates
import com.disastermesh.app.network.AcknowledgeRequest
import com.disastermesh.app.network.DeviceRegisterRequest
import com.disastermesh.app.network.LoginRequest
import com.disastermesh.app.network.RetrofitProvider
import com.disastermesh.app.network.SosSubmitRequest
import com.disastermesh.app.network.SyncUploadRequest
import com.disastermesh.app.status.ConnectivityMonitor
import com.disastermesh.app.util.SosValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

sealed interface SosSubmissionResult {
    data class SentOnline(val alertId: String) : SosSubmissionResult
    data class QueuedOffline(val alertId: String, val reason: String) : SosSubmissionResult
    data class ValidationError(val message: String) : SosSubmissionResult
}

class SosRepository(
    private val sosDao: SosDao,
    private val securePrefs: SecurePrefs,
    private val retrofitProvider: RetrofitProvider,
    private val connectivityMonitor: ConnectivityMonitor
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private var bleMeshManager: BleMeshManager? = null

    fun attachBleMeshManager(manager: BleMeshManager) {
        bleMeshManager = manager
    }

    fun observeVisibleAlerts(): Flow<List<SosAlertEntity>> {
        return sosDao.observeAllAlerts().map { list ->
            val role = securePrefs.userRole
            if (role == UserRole.EMERGENCY_USER) {
                list.filter { it.isOwnAlert }
            } else {
                list
            }
        }
    }

    fun observeAllStoredPacketsCount(): Flow<Int> {
        return sosDao.observeAllAlerts().map { it.size }
    }

    suspend fun createAndSendSos(
        rawMessage: String,
        gpsCoordinates: GpsCoordinates?
    ): SosSubmissionResult {
        val validation = SosValidator.validateMessage(rawMessage)
        if (!validation.isValid) {
            return SosSubmissionResult.ValidationError(
                validation.errorMessage ?: "Invalid SOS message."
            )
        }

        val coords = gpsCoordinates ?: return SosSubmissionResult.ValidationError(
            "GPS coordinates not captured yet. Tap 'Get GPS Location' first."
        )

        val serverPubKey = resolveServerPublicKey()
            ?: return SosSubmissionResult.ValidationError(
                "Server encryption public key is not provisioned yet. Connect once to initialize keys."
            )

        val alertId = SosValidator.generateAlertId()
        val deviceId = securePrefs.getOrCreateDeviceId()
        val keyPair = securePrefs.getOrCreateDeviceKeyPair()
        val createdAt = System.currentTimeMillis()
        val expiresAt = createdAt + ALERT_TTL_MS
        val trimmedMessage = rawMessage.trim()
        val areaCode = securePrefs.areaCode

        val encryptedPayload = DisasterCrypto.encryptSosPayload(
            payload = DisasterCrypto.SosPlaintextPayload(
                message = trimmedMessage,
                latitude = coords.latitude,
                longitude = coords.longitude,
                locationAccuracy = coords.accuracyMeters,
                areaCode = areaCode
            ),
            alertId = alertId,
            senderId = deviceId,
            createdAtEpochMs = createdAt,
            serverPublicKeyBase64 = serverPubKey,
            areaPublicKeyBase64 = securePrefs.areaPublicKey
        )

        val transcript = DisasterCrypto.buildSignatureTranscript(
            alertId = alertId,
            senderId = deviceId,
            createdAtEpochMs = createdAt,
            encryptedPayload = encryptedPayload
        )
        val signature = DisasterCrypto.signTranscript(transcript, keyPair.privateKeyBase64)

        val entity = SosAlertEntity(
            alertId = alertId,
            senderId = deviceId,
            isOwnAlert = true,
            messagePreview = trimmedMessage,
            encryptedPayload = encryptedPayload,
            senderSignature = signature,
            latitude = coords.latitude,
            longitude = coords.longitude,
            locationAccuracy = coords.accuracyMeters,
            areaCode = areaCode,
            createdTimestamp = createdAt,
            receivedTimestamp = createdAt,
            expirationTimestamp = expiresAt,
            hopCount = 0,
            maxHops = DEFAULT_MAX_HOPS,
            deliveryStatus = DeliveryStatus.QUEUED,
            acknowledgementStatus = AcknowledgementStatus.PENDING,
            needsUpload = true
        )

        // Persist immediately in Room (never deleted on upload failure)
        sosDao.upsertAlert(entity)
        sosDao.upsertSeenPacket(
            SeenPacketEntity(
                alertId = alertId,
                firstSeenAt = createdAt,
                expiresAt = expiresAt,
                lastForwardedHop = 0
            )
        )

        // Attempt online delivery first
        val uploadedOnline = trySendSingleOnline(entity)
        if (uploadedOnline) {
            return SosSubmissionResult.SentOnline(alertId)
        }

        // Offline fallback: transmit over BLE mesh to nearby peers
        val relayedCount = transmitAlertOverBle(entity)
        val reason = if (relayedCount > 0) {
            "Internet unavailable. Saved offline and transmitted to $relayedCount nearby BLE peer(s)."
        } else {
            "Internet unavailable. Saved in Room queue; will relay via BLE & sync when connected."
        }
        return SosSubmissionResult.QueuedOffline(alertId, reason)
    }

    suspend fun handleIncomingBleMessage(
        sourceAddress: String,
        decoded: BleMeshCodec.DecodedMessage
    ) {
        when (decoded) {
            is BleMeshCodec.DecodedMessage.Sos -> handleIncomingSosPacket(sourceAddress, decoded.packet)
            is BleMeshCodec.DecodedMessage.Ack -> handleIncomingAckPacket(decoded.packet)
        }
    }

    private suspend fun handleIncomingSosPacket(
        sourceAddress: String,
        packet: BleMeshCodec.SosMeshPacket
    ) {
        val now = System.currentTimeMillis()
        val seen = sosDao.getSeenPacket(packet.alertId)
        val evaluation = MeshForwardingPolicy.evaluateIncomingSos(
            packet = packet,
            alreadySeen = seen != null,
            nowMs = now
        )

        if (evaluation.decision == MeshForwardingPolicy.Decision.DROP_DUPLICATE ||
            evaluation.decision == MeshForwardingPolicy.Decision.DROP_EXPIRED ||
            evaluation.decision == MeshForwardingPolicy.Decision.DROP_HOP_LIMIT
        ) {
            return
        }

        sosDao.upsertSeenPacket(
            SeenPacketEntity(
                alertId = packet.alertId,
                firstSeenAt = now,
                expiresAt = packet.expiresAt,
                lastForwardedHop = evaluation.storedHopCount
            )
        )

        // Ordinary relay nodes CANNOT read encrypted SOS content; Area/Main Admins with areaPrivateKey can.
        var messagePreview = "[Encrypted SOS - Relay Packet]"
        var lat = 0.0
        var lng = 0.0
        var accuracy: Float? = null
        val areaPrivKey = securePrefs.areaPrivateKey
        if (!areaPrivKey.isNullOrBlank() && securePrefs.userRole != UserRole.EMERGENCY_USER) {
            try {
                val decrypted = DisasterCrypto.decryptSosPayload(
                    envelopeJson = packet.encryptedPayload,
                    recipientPrivateKeyBase64 = areaPrivKey,
                    keySlot = "area"
                )
                messagePreview = decrypted.message
                lat = decrypted.latitude
                lng = decrypted.longitude
                accuracy = decrypted.locationAccuracy
            } catch (_: Exception) {
                // Keep encrypted placeholder if area key doesn't match
            }
        }

        val entity = SosAlertEntity(
            alertId = packet.alertId,
            senderId = packet.senderId,
            relayedByDeviceId = sourceAddress,
            isOwnAlert = false,
            messagePreview = messagePreview,
            encryptedPayload = packet.encryptedPayload,
            senderSignature = packet.senderSignature,
            latitude = lat,
            longitude = lng,
            locationAccuracy = accuracy,
            areaCode = packet.areaCode,
            createdTimestamp = packet.createdAt,
            receivedTimestamp = now,
            expirationTimestamp = packet.expiresAt,
            hopCount = evaluation.storedHopCount,
            maxHops = packet.maxHops,
            deliveryStatus = DeliveryStatus.MESH_FORWARDED,
            acknowledgementStatus = AcknowledgementStatus.PENDING,
            needsUpload = true
        )

        sosDao.insertAlertIgnore(entity)

        if (evaluation.decision == MeshForwardingPolicy.Decision.ACCEPT_AND_FORWARD) {
            transmitAlertOverBle(entity)
        }

        // If this node has internet, sync immediately to the Main Admin Server
        scope.launch {
            syncPendingAlerts()
        }
    }

    private suspend fun handleIncomingAckPacket(ack: BleMeshCodec.AckMeshPacket) {
        val now = System.currentTimeMillis()
        if (ack.expiresAt <= now) return

        val existingLocal = sosDao.getById(ack.alertId)
        if (existingLocal != null && existingLocal.acknowledgementStatus == AcknowledgementStatus.PENDING) {
            sosDao.markAcknowledged(
                alertId = ack.alertId,
                ackStatus = AcknowledgementStatus.fromApi(ack.ackStatus),
                notes = ack.notes,
                acknowledgedByRole = ack.acknowledgedByRole
            )
        }

        val nextHop = ack.hopCount + 1
        if (nextHop < ack.maxHops) {
            val forwardedAck = ack.copy(hopCount = nextHop)
            sosDao.upsertRelayAck(
                RelayAckEntity(
                    alertId = ack.alertId,
                    ackStatus = ack.ackStatus,
                    acknowledgedByRole = ack.acknowledgedByRole,
                    acknowledgedAt = ack.acknowledgedAt,
                    notes = ack.notes,
                    hopCount = nextHop,
                    expiresAt = ack.expiresAt
                )
            )
            val bytes = BleMeshCodec.encodeAckPacket(forwardedAck)
            bleMeshManager?.broadcastPacketToPeers(bytes, BleMeshCodec.TYPE_ACK_SYNC)
        }
    }

    suspend fun runBleRelayCycle(): Int {
        val now = System.currentTimeMillis()
        sosDao.expireOldAlerts(now)
        sosDao.purgeExpiredSeenPackets(now)

        val alerts = sosDao.getAlertsForBleRelay(now)
        var forwarded = 0
        for (alert in alerts) {
            if (now - alert.lastForwardAttemptAt < RELAY_RETRY_INTERVAL_MS) continue
            val count = transmitAlertOverBle(alert)
            if (count > 0) forwarded++
        }

        val acks = sosDao.getActiveRelayAcks(now)
        for (ack in acks) {
            val bytes = BleMeshCodec.encodeAckPacket(
                BleMeshCodec.AckMeshPacket(
                    alertId = ack.alertId,
                    ackStatus = ack.ackStatus,
                    acknowledgedByRole = ack.acknowledgedByRole,
                    acknowledgedAt = ack.acknowledgedAt,
                    notes = ack.notes,
                    hopCount = ack.hopCount,
                    expiresAt = ack.expiresAt
                )
            )
            bleMeshManager?.broadcastPacketToPeers(bytes, BleMeshCodec.TYPE_ACK_SYNC)
        }
        return forwarded
    }

    private suspend fun transmitAlertOverBle(alert: SosAlertEntity): Int {
        val manager = bleMeshManager ?: return 0
        val packet = BleMeshCodec.SosMeshPacket(
            alertId = alert.alertId,
            senderId = alert.senderId,
            hopCount = alert.hopCount,
            maxHops = alert.maxHops,
            createdAt = alert.createdTimestamp,
            expiresAt = alert.expirationTimestamp,
            encryptedPayload = alert.encryptedPayload,
            senderSignature = alert.senderSignature,
            areaCode = alert.areaCode
        )
        val encoded = BleMeshCodec.encodeSosPacket(packet)
        val sentPeers = manager.broadcastPacketToPeers(encoded, BleMeshCodec.TYPE_SOS_ALERT)
        if (sentPeers > 0) {
            sosDao.markRelayAttempted(alert.alertId, System.currentTimeMillis())
        }
        return sentPeers
    }

    suspend fun syncPendingAlerts(): Boolean = syncMutex.withLock {
        val now = System.currentTimeMillis()
        sosDao.expireOldAlerts(now)

        val token = ensureDeviceAuthToken() ?: return@withLock false
        val api = retrofitProvider.getApi()
        val deviceId = securePrefs.getOrCreateDeviceId()

        val pending = sosDao.getAlertsNeedingUpload(now)
        if (pending.isNotEmpty()) {
            try {
                val payload = SyncUploadRequest(
                    deviceId = deviceId,
                    alerts = pending.map { alert ->
                        SosSubmitRequest(
                            alertId = alert.alertId,
                            senderId = alert.senderId,
                            relayedByDeviceId = if (alert.senderId != deviceId) deviceId else null,
                            encryptedPayload = alert.encryptedPayload,
                            senderSignature = alert.senderSignature,
                            areaCode = alert.areaCode,
                            createdTimestamp = alert.createdTimestamp,
                            hopCount = alert.hopCount,
                            deliveryStatus = alert.deliveryStatus.name,
                            expirationTimestamp = alert.expirationTimestamp
                        )
                    }
                )
                val res = api.syncAlerts("Bearer $token", payload)
                if (res.isSuccessful && res.body()?.success == true) {
                    val data = res.body()?.data
                    data?.results?.forEach { r ->
                        val status = DeliveryStatus.fromApi(r.deliveryStatus)
                        sosDao.updateUploadResult(r.alertId, status, needsUpload = false)
                    }
                    applyServerAcknowledgements(data?.acknowledgedAlerts.orEmpty())
                }
            } catch (e: Exception) {
                Log.w(TAG, "Sync upload failed: ${e.message}")
            }
        }

        // Pull pending acknowledgements & latest public keys
        try {
            val pendingRes = api.getPendingSync("Bearer $token", deviceId)
            if (pendingRes.isSuccessful && pendingRes.body()?.success == true) {
                val data = pendingRes.body()?.data
                data?.crypto?.let { crypto ->
                    securePrefs.serverPublicKey = crypto.serverPublicKey
                    securePrefs.areaPublicKey = crypto.areaPublicKey
                }
                applyServerAcknowledgements(data?.acknowledgedAlerts.orEmpty())
            }
        } catch (e: Exception) {
            Log.w(TAG, "Pending sync poll failed: ${e.message}")
        }

        // If authenticated as Area/Main Admin, pull sector/global alerts
        val userJwt = securePrefs.userJwt
        if (!userJwt.isNullOrBlank() && securePrefs.userRole != UserRole.EMERGENCY_USER) {
            try {
                val alertsRes = api.getAlerts("Bearer $userJwt", limit = 50)
                if (alertsRes.isSuccessful && alertsRes.body()?.success == true) {
                    alertsRes.body()?.data?.alerts?.forEach { dto ->
                        val createdMs = runCatching { Instant.parse(dto.createdTimestamp).toEpochMilli() }
                            .getOrDefault(System.currentTimeMillis())
                        val receivedMs = runCatching { Instant.parse(dto.receivedTimestamp).toEpochMilli() }
                            .getOrDefault(createdMs)
                        val expiresMs = runCatching { Instant.parse(dto.expirationTimestamp).toEpochMilli() }
                            .getOrDefault(createdMs + ALERT_TTL_MS)

                        val existing = sosDao.getById(dto.alertId)
                        sosDao.upsertAlert(
                            SosAlertEntity(
                                alertId = dto.alertId,
                                senderId = dto.senderId,
                                relayedByDeviceId = dto.relayedByDeviceId,
                                isOwnAlert = existing?.isOwnAlert ?: (dto.senderId == deviceId),
                                messagePreview = dto.message,
                                encryptedPayload = dto.encryptedPayload,
                                senderSignature = existing?.senderSignature,
                                latitude = dto.latitude,
                                longitude = dto.longitude,
                                locationAccuracy = dto.locationAccuracy,
                                areaCode = dto.areaCode,
                                createdTimestamp = createdMs,
                                receivedTimestamp = receivedMs,
                                expirationTimestamp = expiresMs,
                                hopCount = dto.hopCount,
                                deliveryStatus = DeliveryStatus.fromApi(dto.deliveryStatus),
                                acknowledgementStatus = AcknowledgementStatus.fromApi(dto.acknowledgementStatus),
                                needsUpload = false
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Admin alert refresh failed: ${e.message}")
            }
        }

        connectivityMonitor.checkServerHealthAsync()
        return@withLock true
    }

    private suspend fun applyServerAcknowledgements(
        acks: List<com.disastermesh.app.network.AcknowledgedAlertSummaryDto>
    ) {
        val now = System.currentTimeMillis()
        for (ack in acks) {
            val latest = ack.acknowledgements.firstOrNull()
            sosDao.markAcknowledged(
                alertId = ack.alertId,
                ackStatus = AcknowledgementStatus.fromApi(ack.acknowledgementStatus),
                notes = latest?.notes,
                acknowledgedByRole = latest?.acknowledgedByRole
            )
            sosDao.upsertRelayAck(
                RelayAckEntity(
                    alertId = ack.alertId,
                    ackStatus = ack.acknowledgementStatus,
                    acknowledgedByRole = latest?.acknowledgedByRole ?: "ADMIN",
                    acknowledgedAt = now,
                    notes = latest?.notes,
                    hopCount = 0,
                    expiresAt = now + ALERT_TTL_MS
                )
            )
        }
    }

    private suspend fun trySendSingleOnline(entity: SosAlertEntity): Boolean {
        val token = ensureDeviceAuthToken() ?: return false
        return try {
            val req = SosSubmitRequest(
                alertId = entity.alertId,
                senderId = entity.senderId,
                encryptedPayload = entity.encryptedPayload,
                senderSignature = entity.senderSignature,
                areaCode = entity.areaCode,
                createdTimestamp = entity.createdTimestamp,
                hopCount = entity.hopCount,
                deliveryStatus = "SENT_ONLINE",
                expirationTimestamp = entity.expirationTimestamp
            )
            val res = retrofitProvider.getApi().submitSos("Bearer $token", req)
            if (res.isSuccessful && res.body()?.success == true) {
                sosDao.updateUploadResult(
                    alertId = entity.alertId,
                    deliveryStatus = DeliveryStatus.DELIVERED,
                    needsUpload = false
                )
                true
            } else {
                false
            }
        } catch (e: Exception) {
            Log.w(TAG, "Online SOS submit failed, keeping in Room: ${e.message}")
            false
        }
    }

    private suspend fun resolveServerPublicKey(): String? {
        val current = securePrefs.serverPublicKey
        if (current.isNotBlank()) return current
        return try {
            val res = retrofitProvider.getApi().getPublicCryptoConfig()
            val data = res.body()?.data
            if (res.isSuccessful && data != null) {
                securePrefs.serverPublicKey = data.serverPublicKey
                securePrefs.areaPublicKey = data.areaPublicKey
                data.serverPublicKey
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun ensureDeviceAuthToken(): String? {
        val existing = securePrefs.deviceToken
        if (!existing.isNullOrBlank()) return existing

        return try {
            val keyPair = securePrefs.getOrCreateDeviceKeyPair()
            val userJwt = securePrefs.userJwt
            val role = if (securePrefs.userRole == UserRole.AREA_ADMIN) {
                "AREA_ADMIN"
            } else {
                "EMERGENCY_USER"
            }

            val res = retrofitProvider.getApi().registerDevice(
                bearerAuth = userJwt?.let { "Bearer $it" },
                request = DeviceRegisterRequest(
                    deviceId = securePrefs.getOrCreateDeviceId(),
                    deviceName = securePrefs.getDeviceName(),
                    publicKey = keyPair.publicKeyBase64,
                    role = role,
                    areaCode = securePrefs.areaCode
                )
            )
            val data = res.body()?.data
            if (res.isSuccessful && data != null) {
                securePrefs.deviceToken = data.deviceToken
                securePrefs.serverPublicKey = data.crypto.serverPublicKey
                securePrefs.areaPublicKey = data.crypto.areaPublicKey
                data.deviceToken
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Device registration deferred (offline): ${e.message}")
            null
        }
    }

    suspend fun loginAdmin(email: String, password: String): Result<UserRole> {
        return try {
            val res = retrofitProvider.getApi().login(LoginRequest(email.trim(), password))
            val body = res.body()
            if (res.isSuccessful && body?.success == true && body.data != null) {
                val data = body.data
                val role = UserRole.fromApi(data.user.role)
                securePrefs.userJwt = data.token
                securePrefs.userRole = role
                securePrefs.userName = data.user.name
                securePrefs.areaCode = data.user.areaCode
                securePrefs.serverPublicKey = data.crypto.serverPublicKey
                securePrefs.areaPublicKey = data.crypto.areaPublicKey
                securePrefs.areaPrivateKey = data.crypto.areaPrivateKey
                securePrefs.deviceToken = null // Force re-registration with new role
                ensureDeviceAuthToken()
                syncPendingAlerts()
                Result.success(role)
            } else {
                Result.failure(Exception(body?.error?.message ?: "Authentication failed"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun switchToEmergencyUserRole() {
        securePrefs.clearAdminSession()
        securePrefs.deviceToken = null
    }

    suspend fun acknowledgeAlertAsAdmin(alertId: String, notes: String?): Result<Unit> {
        val jwt = securePrefs.userJwt
            ?: return Result.failure(Exception("Admin authentication required"))
        return try {
            val res = retrofitProvider.getApi().acknowledgeAlert(
                bearerAuth = "Bearer $jwt",
                alertId = alertId,
                request = AcknowledgeRequest(notes = notes, status = "ACKNOWLEDGED")
            )
            if (res.isSuccessful && res.body()?.success == true) {
                val roleName = securePrefs.userRole.apiValue
                sosDao.markAcknowledged(
                    alertId = alertId,
                    ackStatus = AcknowledgementStatus.ACKNOWLEDGED,
                    notes = notes,
                    acknowledgedByRole = roleName
                )
                val now = System.currentTimeMillis()
                val ackPacket = BleMeshCodec.AckMeshPacket(
                    alertId = alertId,
                    ackStatus = "ACKNOWLEDGED",
                    acknowledgedByRole = roleName,
                    acknowledgedAt = now,
                    notes = notes,
                    hopCount = 0,
                    expiresAt = now + ALERT_TTL_MS
                )
                bleMeshManager?.broadcastPacketToPeers(
                    BleMeshCodec.encodeAckPacket(ackPacket),
                    BleMeshCodec.TYPE_ACK_SYNC
                )
                Result.success(Unit)
            } else {
                Result.failure(Exception(res.body()?.error?.message ?: "Acknowledgement failed"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        private const val TAG = "SosRepository"
        private const val DEFAULT_MAX_HOPS = 5
        private const val ALERT_TTL_MS = 24 * 60 * 60 * 1000L
        private const val RELAY_RETRY_INTERVAL_MS = 15_000L
    }
}
