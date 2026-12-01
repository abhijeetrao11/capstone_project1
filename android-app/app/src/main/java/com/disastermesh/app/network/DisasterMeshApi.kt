package com.disastermesh.app.network

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface DisasterMeshApi {

    @GET("api/health")
    suspend fun getHealth(): Response<ApiResponse<HealthData>>

    @GET("api/crypto/public-key")
    suspend fun getPublicCryptoConfig(): Response<ApiResponse<CryptoConfigData>>

    @POST("api/devices/register")
    suspend fun registerDevice(
        @Header("Authorization") bearerAuth: String? = null,
        @Body request: DeviceRegisterRequest
    ): Response<ApiResponse<DeviceRegisterData>>

    @POST("api/auth/login")
    suspend fun login(
        @Body request: LoginRequest
    ): Response<ApiResponse<LoginData>>

    @POST("api/sos")
    suspend fun submitSos(
        @Header("Authorization") bearerAuth: String,
        @Body request: SosSubmitRequest
    ): Response<ApiResponse<SosSubmitData>>

    @GET("api/alerts")
    suspend fun getAlerts(
        @Header("Authorization") bearerAuth: String,
        @Query("limit") limit: Int = 50
    ): Response<ApiResponse<AlertsListData>>

    @POST("api/alerts/{id}/acknowledge")
    suspend fun acknowledgeAlert(
        @Header("Authorization") bearerAuth: String,
        @Path("id") alertId: String,
        @Body request: AcknowledgeRequest
    ): Response<ApiResponse<AcknowledgeData>>

    @POST("api/sync")
    suspend fun syncAlerts(
        @Header("Authorization") bearerAuth: String,
        @Body request: SyncUploadRequest
    ): Response<ApiResponse<SyncUploadData>>

    @GET("api/sync/pending")
    suspend fun getPendingSync(
        @Header("Authorization") bearerAuth: String,
        @Query("deviceId") deviceId: String
    ): Response<ApiResponse<PendingSyncData>>
}
