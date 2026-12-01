package com.disastermesh.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.disastermesh.app.DisasterMeshApplication
import com.disastermesh.app.data.SosSubmissionResult
import com.disastermesh.app.data.local.BluetoothConnectionState
import com.disastermesh.app.data.local.InternetAvailability
import com.disastermesh.app.data.local.LocationAvailability
import com.disastermesh.app.data.local.RelayServiceState
import com.disastermesh.app.data.local.ServerAvailability
import com.disastermesh.app.data.local.SosAlertEntity
import com.disastermesh.app.data.local.UserRole
import com.disastermesh.app.location.GpsCoordinates
import com.disastermesh.app.location.LocationResult
import com.disastermesh.app.service.MeshRelayForegroundService
import com.disastermesh.app.util.SosValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainUiState(
    val deviceId: String = "",
    val currentRole: UserRole = UserRole.EMERGENCY_USER,
    val userName: String? = null,
    val areaCode: String? = null,
    val apiBaseUrl: String = "",
    val bluetoothState: BluetoothConnectionState = BluetoothConnectionState.NOT_CONNECTED,
    val blePeerCount: Int = 0,
    val gpsState: LocationAvailability = LocationAvailability.UNAVAILABLE,
    val serverState: ServerAvailability = ServerAvailability.OFFLINE,
    val relayServiceState: RelayServiceState = RelayServiceState.INACTIVE,
    val internetState: InternetAvailability = InternetAvailability.DISCONNECTED,
    val capturedGps: GpsCoordinates? = null,
    val gpsFeedback: String? = null,
    val isFetchingGps: Boolean = false,
    val messageInput: String = "",
    val wordCount: Int = 0,
    val isSubmittingSos: Boolean = false,
    val statusBanner: String? = null,
    val isErrorBanner: Boolean = false,
    val storedPacketCount: Int = 0
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as DisasterMeshApplication
    private val prefs = app.securePrefs
    private val repository = app.sosRepository
    private val locationHelper = app.locationHelper
    private val connectivityMonitor = app.connectivityMonitor
    private val bleManager = app.bleMeshManager

    private val _localState = MutableStateFlow(
        MainUiState(
            deviceId = prefs.getOrCreateDeviceId(),
            currentRole = prefs.userRole,
            userName = prefs.userName,
            areaCode = prefs.areaCode,
            apiBaseUrl = prefs.apiBaseUrl
        )
    )

    val uiState: StateFlow<MainUiState> = combine(
        _localState,
        bleManager.connectionState,
        bleManager.peerCount,
        connectivityMonitor.gpsState,
        connectivityMonitor.serverState,
        connectivityMonitor.relayServiceState,
        connectivityMonitor.internetState,
        repository.observeAllStoredPacketsCount()
    ) { values ->
        val local = values[0] as MainUiState
        val bt = values[1] as BluetoothConnectionState
        val peers = values[2] as Int
        val gps = values[3] as LocationAvailability
        val server = values[4] as ServerAvailability
        val relay = values[5] as RelayServiceState
        val internet = values[6] as InternetAvailability
        val totalPackets = values[7] as Int

        local.copy(
            bluetoothState = bt,
            blePeerCount = peers,
            gpsState = gps,
            serverState = server,
            relayServiceState = relay,
            internetState = internet,
            storedPacketCount = totalPackets
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = _localState.value
    )

    val alerts: StateFlow<List<SosAlertEntity>> = repository.observeVisibleAlerts()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    fun onMessageChanged(newText: String) {
        _localState.update {
            it.copy(
                messageInput = newText,
                wordCount = SosValidator.countWords(newText)
            )
        }
    }

    fun fetchGpsLocation() {
        viewModelScope.launch {
            _localState.update { it.copy(isFetchingGps = true, gpsFeedback = "Acquiring GPS fix...") }
            when (val result = locationHelper.getBestCurrentLocation()) {
                is LocationResult.Success -> {
                    connectivityMonitor.refreshAllStatuses()
                    val acc = result.coordinates.accuracyMeters?.let { "±${it.toInt()}m" } ?: "N/A"
                    _localState.update {
                        it.copy(
                            isFetchingGps = false,
                            capturedGps = result.coordinates,
                            gpsFeedback = "GPS locked ($acc)"
                        )
                    }
                }
                LocationResult.PermissionDenied -> {
                    connectivityMonitor.refreshAllStatuses()
                    _localState.update {
                        it.copy(
                            isFetchingGps = false,
                            gpsFeedback = "Location permission denied. Enable location access to attach GPS."
                        )
                    }
                }
                LocationResult.GpsUnavailable -> {
                    connectivityMonitor.refreshAllStatuses()
                    _localState.update {
                        it.copy(
                            isFetchingGps = false,
                            gpsFeedback = "GPS provider is turned off. Please enable device Location."
                        )
                    }
                }
                is LocationResult.Error -> {
                    _localState.update {
                        it.copy(
                            isFetchingGps = false,
                            gpsFeedback = result.message
                        )
                    }
                }
            }
        }
    }

    fun sendSos() {
        val snapshot = _localState.value
        viewModelScope.launch {
            _localState.update { it.copy(isSubmittingSos = true, statusBanner = null) }

            // Attempt automatic GPS capture if not captured yet
            var coords = snapshot.capturedGps
            if (coords == null && locationHelper.hasLocationPermission() && locationHelper.isGpsEnabled()) {
                val locResult = locationHelper.getBestCurrentLocation()
                if (locResult is LocationResult.Success) {
                    coords = locResult.coordinates
                    _localState.update { it.copy(capturedGps = coords) }
                }
            }

            when (val result = repository.createAndSendSos(snapshot.messageInput, coords)) {
                is SosSubmissionResult.SentOnline -> {
                    _localState.update {
                        it.copy(
                            isSubmittingSos = false,
                            messageInput = "",
                            wordCount = 0,
                            statusBanner = "SOS ${result.alertId.take(8)} delivered to Main Admin server.",
                            isErrorBanner = false
                        )
                    }
                }
                is SosSubmissionResult.QueuedOffline -> {
                    _localState.update {
                        it.copy(
                            isSubmittingSos = false,
                            messageInput = "",
                            wordCount = 0,
                            statusBanner = result.reason,
                            isErrorBanner = false
                        )
                    }
                }
                is SosSubmissionResult.ValidationError -> {
                    _localState.update {
                        it.copy(
                            isSubmittingSos = false,
                            statusBanner = result.message,
                            isErrorBanner = true
                        )
                    }
                }
            }
        }
    }

    fun toggleRelayService(enable: Boolean) {
        if (enable) {
            MeshRelayForegroundService.start(app)
        } else {
            MeshRelayForegroundService.stop(app)
        }
    }

    fun triggerManualSync() {
        viewModelScope.launch {
            connectivityMonitor.refreshAllStatuses()
            val ok = repository.syncPendingAlerts()
            _localState.update {
                it.copy(
                    statusBanner = if (ok) {
                        "Synchronisation completed with Main Admin server."
                    } else {
                        "Server unreachable. Pending alerts remain safely queued in Room."
                    },
                    isErrorBanner = !ok
                )
            }
        }
    }

    fun loginAsAdmin(email: String, password: String, onDone: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            val result = repository.loginAdmin(email, password)
            result.fold(
                onSuccess = { role ->
                    _localState.update {
                        it.copy(
                            currentRole = role,
                            userName = prefs.userName,
                            areaCode = prefs.areaCode,
                            statusBanner = "Authenticated as ${role.displayName}.",
                            isErrorBanner = false
                        )
                    }
                    onDone(true, null)
                },
                onFailure = { err ->
                    onDone(false, err.message ?: "Login failed")
                }
            )
        }
    }

    fun switchToEmergencyUser() {
        repository.switchToEmergencyUserRole()
        _localState.update {
            it.copy(
                currentRole = UserRole.EMERGENCY_USER,
                userName = null,
                statusBanner = "Switched to Emergency User role.",
                isErrorBanner = false
            )
        }
    }

    fun acknowledgeAlert(alertId: String) {
        viewModelScope.launch {
            val result = repository.acknowledgeAlertAsAdmin(
                alertId = alertId,
                notes = "Acknowledged from mobile unit ${prefs.getOrCreateDeviceId()}"
            )
            _localState.update {
                if (result.isSuccess) {
                    it.copy(statusBanner = "Alert acknowledged and queued for mesh ACK.", isErrorBanner = false)
                } else {
                    it.copy(
                        statusBanner = result.exceptionOrNull()?.message ?: "Failed to acknowledge",
                        isErrorBanner = true
                    )
                }
            }
        }
    }

    fun updateServerConfig(newUrl: String, areaCode: String) {
        if (newUrl.isNotBlank()) {
            prefs.apiBaseUrl = newUrl.trim()
        }
        prefs.areaCode = areaCode.ifBlank { null }
        _localState.update {
            it.copy(
                apiBaseUrl = prefs.apiBaseUrl,
                areaCode = prefs.areaCode,
                statusBanner = "Endpoint updated to ${prefs.apiBaseUrl}",
                isErrorBanner = false
            )
        }
        connectivityMonitor.refreshAllStatuses()
    }

    fun refreshConnectivity() {
        connectivityMonitor.refreshAllStatuses()
    }
}
