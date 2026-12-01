package com.disastermesh.app.status

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.disastermesh.app.data.local.InternetAvailability
import com.disastermesh.app.data.local.LocationAvailability
import com.disastermesh.app.data.local.RelayServiceState
import com.disastermesh.app.data.local.ServerAvailability
import com.disastermesh.app.location.LocationHelper
import com.disastermesh.app.network.RetrofitProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Dynamically monitors Internet connectivity, GPS availability, Bluetooth state,
 * Relay Service activity, and Main Admin Server reachability.
 */
class ConnectivityMonitor(
    private val context: Context,
    private val locationHelper: LocationHelper,
    private val retrofitProvider: RetrofitProvider
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _internetState = MutableStateFlow(computeInternetState())
    val internetState: StateFlow<InternetAvailability> = _internetState.asStateFlow()

    private val _gpsState = MutableStateFlow(computeGpsState())
    val gpsState: StateFlow<LocationAvailability> = _gpsState.asStateFlow()

    private val _serverState = MutableStateFlow(ServerAvailability.OFFLINE)
    val serverState: StateFlow<ServerAvailability> = _serverState.asStateFlow()

    private val _relayServiceState = MutableStateFlow(RelayServiceState.INACTIVE)
    val relayServiceState: StateFlow<RelayServiceState> = _relayServiceState.asStateFlow()

    private var onInternetRestoredCallback: (() -> Unit)? = null

    fun setOnInternetRestoredListener(listener: () -> Unit) {
        onInternetRestoredCallback = listener
    }

    fun startMonitoring() {
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        try {
            connectivityManager.registerNetworkCallback(request, networkCallback)
        } catch (_: Exception) {
        }

        val filter = IntentFilter().apply {
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        try {
            context.registerReceiver(systemStateReceiver, filter)
        } catch (_: Exception) {
        }

        refreshAllStatuses()
    }

    fun setRelayServiceActive(active: Boolean) {
        _relayServiceState.value =
            if (active) RelayServiceState.ACTIVE else RelayServiceState.INACTIVE
    }

    fun refreshAllStatuses() {
        _internetState.value = computeInternetState()
        _gpsState.value = computeGpsState()
        checkServerHealthAsync()
    }

    fun checkServerHealthAsync() {
        scope.launch {
            if (_internetState.value == InternetAvailability.DISCONNECTED) {
                _serverState.value = ServerAvailability.OFFLINE
                return@launch
            }
            val online = try {
                val res = retrofitProvider.getApi().getHealth()
                res.isSuccessful && res.body()?.success == true
            } catch (_: Exception) {
                false
            }
            _serverState.value = if (online) ServerAvailability.ONLINE else ServerAvailability.OFFLINE
        }
    }

    private fun computeInternetState(): InternetAvailability {
        val network = connectivityManager.activeNetwork ?: return InternetAvailability.DISCONNECTED
        val caps = connectivityManager.getNetworkCapabilities(network)
            ?: return InternetAvailability.DISCONNECTED
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        return if (hasInternet) InternetAvailability.CONNECTED else InternetAvailability.DISCONNECTED
    }

    private fun computeGpsState(): LocationAvailability {
        return if (locationHelper.isGpsEnabled() && locationHelper.hasLocationPermission()) {
            LocationAvailability.AVAILABLE
        } else {
            LocationAvailability.UNAVAILABLE
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _internetState.value = InternetAvailability.CONNECTED
            checkServerHealthAsync()
            onInternetRestoredCallback?.invoke()
        }

        override fun onLost(network: Network) {
            _internetState.value = computeInternetState()
            if (_internetState.value == InternetAvailability.DISCONNECTED) {
                _serverState.value = ServerAvailability.OFFLINE
            }
        }
    }

    private val systemStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            _gpsState.value = computeGpsState()
        }
    }
}
