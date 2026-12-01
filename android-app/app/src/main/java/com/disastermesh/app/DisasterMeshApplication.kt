package com.disastermesh.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.disastermesh.app.ble.BleMeshManager
import com.disastermesh.app.data.SosRepository
import com.disastermesh.app.data.local.DisasterMeshDatabase
import com.disastermesh.app.data.local.SecurePrefs
import com.disastermesh.app.location.LocationHelper
import com.disastermesh.app.network.RetrofitProvider
import com.disastermesh.app.status.ConnectivityMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DisasterMeshApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var securePrefs: SecurePrefs
        private set
    lateinit var database: DisasterMeshDatabase
        private set
    lateinit var retrofitProvider: RetrofitProvider
        private set
    lateinit var locationHelper: LocationHelper
        private set
    lateinit var connectivityMonitor: ConnectivityMonitor
        private set
    lateinit var sosRepository: SosRepository
        private set
    lateinit var bleMeshManager: BleMeshManager
        private set

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        securePrefs = SecurePrefs(this)
        database = DisasterMeshDatabase.getInstance(this)
        retrofitProvider = RetrofitProvider(securePrefs)
        locationHelper = LocationHelper(this)
        connectivityMonitor = ConnectivityMonitor(this, locationHelper, retrofitProvider)

        sosRepository = SosRepository(
            sosDao = database.sosDao(),
            securePrefs = securePrefs,
            retrofitProvider = retrofitProvider,
            connectivityMonitor = connectivityMonitor
        )

        bleMeshManager = BleMeshManager(
            context = this,
            localDeviceId = securePrefs.getOrCreateDeviceId(),
            onDecodedMessage = { sourceAddress, decoded ->
                sosRepository.handleIncomingBleMessage(sourceAddress, decoded)
            }
        )
        sosRepository.attachBleMeshManager(bleMeshManager)

        connectivityMonitor.setOnInternetRestoredListener {
            appScope.launch {
                sosRepository.syncPendingAlerts()
            }
        }
        connectivityMonitor.startMonitoring()

        appScope.launch {
            sosRepository.ensureDeviceAuthToken()
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            RELAY_CHANNEL_ID,
            getString(R.string.relay_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.relay_channel_description)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val RELAY_CHANNEL_ID = "disastermesh_ble_relay"
    }
}
