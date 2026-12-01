package com.disastermesh.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.disastermesh.app.ui.MainScreen
import com.disastermesh.app.ui.MainViewModel
import com.disastermesh.app.ui.theme.DisasterMeshTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.fetchGpsLocation()
    }

    private val blePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val allGranted = grants.values.all { it }
        if (allGranted) {
            viewModel.toggleRelayService(true)
        }
        viewModel.refreshConnectivity()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            DisasterMeshTheme {
                val uiState by viewModel.uiState.collectAsState()
                val alerts by viewModel.alerts.collectAsState()

                MainScreen(
                    state = uiState,
                    alerts = alerts,
                    onRequestLocationWithPermissions = { requestLocationAndFetch() },
                    onRequestBleRelayToggle = { enable -> handleBleRelayToggle(enable) },
                    onMessageChange = viewModel::onMessageChanged,
                    onSendSos = viewModel::sendSos,
                    onManualSync = viewModel::triggerManualSync,
                    onAdminLogin = viewModel::loginAsAdmin,
                    onSwitchToEmergencyUser = viewModel::switchToEmergencyUser,
                    onAcknowledgeAlert = viewModel::acknowledgeAlert,
                    onUpdateConfig = viewModel::updateServerConfig
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshConnectivity()
    }

    private fun requestLocationAndFetch() {
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    private fun handleBleRelayToggle(enable: Boolean) {
        if (!enable) {
            viewModel.toggleRelayService(false)
            return
        }

        val required = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            required += Manifest.permission.BLUETOOTH_SCAN
            required += Manifest.permission.BLUETOOTH_ADVERTISE
            required += Manifest.permission.BLUETOOTH_CONNECT
        } else {
            required += Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            required += Manifest.permission.POST_NOTIFICATIONS
        }
        blePermissionLauncher.launch(required.toTypedArray())
    }
}
