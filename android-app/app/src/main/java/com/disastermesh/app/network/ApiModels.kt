package com.disastermesh.app.network

import kotlinx.serialization.Serializable

@Serializable
data class ApiResponse<T>(
    val success: Boolean,
    val data: T? = null,
    val error: ApiError? = null
)

@Serializable
data class ApiError(
    val code: String? = null,
    val message: String
)

@Serializable
data class HealthData(
    val status: String,
    val service: String? = null,
    val database: String? = null,
    val serverTime: String? = null
)

@Serializable
data class CryptoConfigData(
    val algorithm: String? = null,
    val serverPublicKey: String,
    val areaPublicKey: String? = null,
    val areaPrivateKey: String? = null
)

@Serializable
data class DeviceRegisterRequest(
    val deviceId: String,
    val deviceName: String,
    val publicKey: String,
    val role: String = "EMERGENCY_USER",
    val areaCode: String? = null
)

@Serializable
data class DeviceDto(
    val id: String,
    val deviceId: String,
    val deviceName: String,
    val role: String,
    val areaCode: String? = null,
    val isAuthorized: Boolean = true
)

@Serializable
data class DeviceRegisterData(
    val device: DeviceDto,
    val deviceToken: String,
    val crypto: CryptoConfigData
)

@Serializable
data class LoginRequest(
    val email: String,
    val password: String
)

@Serializable
data class UserDto(
    val id: String,
    val email: String,
    val name: String,
    val role: String,
    val areaCode: String? = null
)

@Serializable
data class LoginData(
    val token: String,
    val user: UserDto,
    val crypto: CryptoConfigData
)

@Serializable
data class SosSubmitRequest(
    val alertId: String,
    val senderId: String,
    val relayedByDeviceId: String? = null,
    val encryptedPayload: String,
    val senderSignature: String? = null,
    val areaCode: String? = null,
    val createdTimestamp: Long,
    val hopCount: Int = 0,
    val deliveryStatus: String = "SENT_ONLINE",
    val expirationTimestamp: Long? = null
)

@Serializable
data class SosAlertDto(
    val id: String,
    val alertId: String,
    val senderId: String,
    val relayedByDeviceId: String? = null,
    val encryptedPayload: String,
    val message: String,
    val latitude: Double,
    val longitude: Double,
    val locationAccuracy: Float? = null,
    val areaCode: String? = null,
    val createdTimestamp: String,
    val receivedTimestamp: String,
    val hopCount: Int = 0,
    val deliveryStatus: String,
    val acknowledgementStatus: String,
    val expirationTimestamp: String
)

@Serializable
data class SosSubmitData(
    val alert: SosAlertDto,
    val duplicate: Boolean = false
)

@Serializable
data class AlertsListData(
    val alerts: List<SosAlertDto> = emptyList()
)

@Serializable
data class AcknowledgeRequest(
    val notes: String? = null,
    val status: String = "ACKNOWLEDGED"
)

@Serializable
data class AcknowledgementRecordDto(
    val id: String? = null,
    val acknowledgedAt: String? = null,
    val acknowledgedByRole: String? = null,
    val notes: String? = null
)

@Serializable
data class AcknowledgeData(
    val alert: SosAlertDto,
    val acknowledgement: AcknowledgementRecordDto? = null
)

@Serializable
data class SyncUploadRequest(
    val deviceId: String,
    val alerts: List<SosSubmitRequest>
)

@Serializable
data class SyncAlertResultDto(
    val alertId: String,
    val duplicate: Boolean = false,
    val deliveryStatus: String,
    val acknowledgementStatus: String
)

@Serializable
data class AcknowledgedAlertSummaryDto(
    val alertId: String,
    val acknowledgementStatus: String,
    val deliveryStatus: String,
    val acknowledgements: List<AcknowledgementRecordDto> = emptyList()
)

@Serializable
data class SyncUploadData(
    val deviceId: String,
    val uploadedCount: Int = 0,
    val duplicatesSkipped: Int = 0,
    val results: List<SyncAlertResultDto> = emptyList(),
    val acknowledgedAlerts: List<AcknowledgedAlertSummaryDto> = emptyList()
)

@Serializable
data class PendingSyncData(
    val serverTime: String,
    val acknowledgedAlerts: List<AcknowledgedAlertSummaryDto> = emptyList(),
    val expiredAlertIds: List<String> = emptyList(),
    val crypto: CryptoConfigData? = null
)
