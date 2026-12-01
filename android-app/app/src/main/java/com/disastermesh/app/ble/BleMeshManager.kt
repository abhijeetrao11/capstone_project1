package com.disastermesh.app.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import androidx.core.content.ContextCompat
import com.disastermesh.app.data.local.BluetoothConnectionState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Manages Bluetooth Low Energy discovery, GATT advertising/server, and chunked frame delivery
 * between nearby DisasterMesh Android devices.
 */
class BleMeshManager(
    private val context: Context,
    private val localDeviceId: String,
    private val onDecodedMessage: suspend (sourceAddress: String, message: BleMeshCodec.DecodedMessage) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    private val reassemblyBuffer = BleMeshCodec.ReassemblyBuffer()
    private val transferIdCounter = AtomicInteger(1)
    private val transferMutex = Mutex()

    private var gattServer: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var scanner: BluetoothLeScanner? = null

    private val discoveredPeers = ConcurrentHashMap<String, BluetoothDevice>()
    private val peerLastTxMs = ConcurrentHashMap<String, Long>()

    private val _connectionState = MutableStateFlow(BluetoothConnectionState.NOT_CONNECTED)
    val connectionState: StateFlow<BluetoothConnectionState> = _connectionState.asStateFlow()

    private val _peerCount = MutableStateFlow(0)
    val peerCount: StateFlow<Int> = _peerCount.asStateFlow()

    private var isAdvertising = false
    private var isScanning = false

    fun hasBlePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            hasPerm(Manifest.permission.BLUETOOTH_SCAN) &&
                hasPerm(Manifest.permission.BLUETOOTH_ADVERTISE) &&
                hasPerm(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            hasPerm(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    private fun hasPerm(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun startMeshRadio(): Boolean {
        if (!isBluetoothEnabled() || !hasBlePermissions()) {
            _connectionState.value = BluetoothConnectionState.NOT_CONNECTED
            return false
        }

        startGattServer()
        startAdvertising()
        startScanning()
        updateConnectionState()
        return true
    }

    @SuppressLint("MissingPermission")
    fun stopMeshRadio() {
        try {
            if (isScanning && hasBlePermissions()) {
                scanner?.stopScan(scanCallback)
            }
        } catch (e: Exception) {
            Log.w(TAG, "stopScan failed: ${e.message}")
        }
        isScanning = false

        try {
            if (isAdvertising && hasBlePermissions()) {
                advertiser?.stopAdvertising(advertiseCallback)
            }
        } catch (e: Exception) {
            Log.w(TAG, "stopAdvertising failed: ${e.message}")
        }
        isAdvertising = false

        try {
            gattServer?.close()
        } catch (e: Exception) {
            Log.w(TAG, "gattServer close failed: ${e.message}")
        }
        gattServer = null
        discoveredPeers.clear()
        _peerCount.value = 0
        _connectionState.value = BluetoothConnectionState.NOT_CONNECTED
    }

    @SuppressLint("MissingPermission")
    private fun startGattServer() {
        if (gattServer != null || !hasBlePermissions()) return
        val manager = bluetoothManager ?: return

        val server = manager.openGattServer(context, gattServerCallback) ?: return
        val service = BluetoothGattService(
            BleMeshCodec.SERVICE_UUID,
            BluetoothGattService.SERVICE_TYPE_PRIMARY
        )

        val rxChar = BluetoothGattCharacteristic(
            BleMeshCodec.RX_CHAR_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE or
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            BluetoothGattCharacteristic.PERMISSION_WRITE
        )
        val infoChar = BluetoothGattCharacteristic(
            BleMeshCodec.INFO_CHAR_UUID,
            BluetoothGattCharacteristic.PROPERTY_READ,
            BluetoothGattCharacteristic.PERMISSION_READ
        )
        infoChar.value = "DMESH1:$localDeviceId".toByteArray(Charsets.UTF_8)

        service.addCharacteristic(rxChar)
        service.addCharacteristic(infoChar)
        server.addService(service)
        gattServer = server
    }

    @SuppressLint("MissingPermission")
    private fun startAdvertising() {
        if (isAdvertising || !hasBlePermissions()) return
        val adv = bluetoothAdapter?.bluetoothLeAdvertiser ?: return
        advertiser = adv

        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .setConnectable(true)
            .setTimeout(0)
            .build()

        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(ParcelUuid(BleMeshCodec.SERVICE_UUID))
            .build()

        adv.startAdvertising(settings, data, advertiseCallback)
    }

    @SuppressLint("MissingPermission")
    private fun startScanning() {
        if (isScanning || !hasBlePermissions()) return
        val bleScanner = bluetoothAdapter?.bluetoothLeScanner ?: return
        scanner = bleScanner

        val filter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(BleMeshCodec.SERVICE_UUID))
            .build()

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
            .build()

        bleScanner.startScan(listOf(filter), settings, scanCallback)
        isScanning = true
    }

    private fun updateConnectionState() {
        _connectionState.value = when {
            !isBluetoothEnabled() || !hasBlePermissions() -> BluetoothConnectionState.NOT_CONNECTED
            discoveredPeers.isNotEmpty() -> BluetoothConnectionState.CONNECTED
            isScanning || isAdvertising -> BluetoothConnectionState.DISCOVERING
            else -> BluetoothConnectionState.NOT_CONNECTED
        }
    }

    /**
     * Broadcasts an SOS or ACK packet to discovered DisasterMesh peers using chunked BLE writes.
     */
    suspend fun broadcastPacketToPeers(
        encodedBodyWithCrc: ByteArray,
        packetType: Byte
    ): Int {
        if (!isBluetoothEnabled() || !hasBlePermissions()) return 0
        val peers = discoveredPeers.values.toList()
        if (peers.isEmpty()) return 0

        var deliveredPeers = 0
        for (device in peers) {
            val now = System.currentTimeMillis()
            val lastTx = peerLastTxMs[device.address] ?: 0L
            if (now - lastTx < PEER_TX_COOLDOWN_MS) {
                continue
            }

            val success = sendToPeerWithRetry(device, encodedBodyWithCrc, packetType)
            if (success) {
                peerLastTxMs[device.address] = System.currentTimeMillis()
                deliveredPeers++
            }
        }
        return deliveredPeers
    }

    private suspend fun sendToPeerWithRetry(
        device: BluetoothDevice,
        encodedBodyWithCrc: ByteArray,
        packetType: Byte
    ): Boolean = transferMutex.withLock {
        repeat(2) { attempt ->
            val ok = sendSingleTransfer(device, encodedBodyWithCrc, packetType)
            if (ok) return@withLock true
            Log.w(TAG, "BLE transfer attempt ${attempt + 1} failed for ${device.address}")
        }
        return@withLock false
    }

    @SuppressLint("MissingPermission")
    private suspend fun sendSingleTransfer(
        device: BluetoothDevice,
        encodedBodyWithCrc: ByteArray,
        packetType: Byte
    ): Boolean {
        if (!hasBlePermissions()) return false

        val transferComplete = CompletableDeferred<Boolean>()
        val transferId = transferIdCounter.getAndIncrement() and 0xFFFF
        var negotiatedMtu = BleMeshCodec.DEFAULT_ATT_MTU
        var writeDeferred: CompletableDeferred<Boolean>? = null
        var activeGatt: BluetoothGatt? = null

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    transferComplete.complete(false)
                    return
                }
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    val mtuRequested = gatt.requestMtu(BleMeshCodec.PREFERRED_ATT_MTU)
                    if (!mtuRequested) {
                        gatt.discoverServices()
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    if (!transferComplete.isCompleted) {
                        transferComplete.complete(false)
                    }
                }
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS && mtu >= BleMeshCodec.DEFAULT_ATT_MTU) {
                    negotiatedMtu = mtu
                }
                gatt.discoverServices()
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    transferComplete.complete(false)
                    return
                }
                val service = gatt.getService(BleMeshCodec.SERVICE_UUID)
                val rxChar = service?.getCharacteristic(BleMeshCodec.RX_CHAR_UUID)
                if (rxChar == null) {
                    transferComplete.complete(false)
                    return
                }

                scope.launch {
                    val frames = BleMeshCodec.fragment(
                        encodedBodyWithCrc = encodedBodyWithCrc,
                        packetType = packetType,
                        transferId = transferId,
                        attMtu = negotiatedMtu
                    )
                    for (frame in frames) {
                        val ack = CompletableDeferred<Boolean>()
                        writeDeferred = ack
                        val initiated = writeCharacteristicCompat(gatt, rxChar, frame)
                        if (!initiated) {
                            transferComplete.complete(false)
                            return@launch
                        }
                        val writeOk = withTimeoutOrNull(4_000L) { ack.await() } ?: false
                        if (!writeOk) {
                            transferComplete.complete(false)
                            return@launch
                        }
                    }
                    transferComplete.complete(true)
                }
            }

            override fun onCharacteristicWrite(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int
            ) {
                writeDeferred?.complete(status == BluetoothGatt.GATT_SUCCESS)
            }
        }

        return try {
            activeGatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
            withTimeoutOrNull(20_000L) { transferComplete.await() } ?: false
        } catch (e: Exception) {
            Log.e(TAG, "GATT transfer exception: ${e.message}")
            false
        } finally {
            try {
                activeGatt?.disconnect()
                activeGatt?.close()
            } catch (_: Exception) {
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun writeCharacteristicCompat(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        bytes: ByteArray
    ): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val status = gatt.writeCharacteristic(
                characteristic,
                bytes,
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            )
            status == BluetoothGatt.GATT_SUCCESS || status == 0
        } else {
            @Suppress("DEPRECATION")
            characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            characteristic.value = bytes
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(characteristic)
        }
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
            isAdvertising = true
            updateConnectionState()
        }

        override fun onStartFailure(errorCode: Int) {
            isAdvertising = false
            Log.w(TAG, "BLE advertise failed with code $errorCode")
            updateConnectionState()
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val isNew = discoveredPeers.put(device.address, device) == null
            if (isNew) {
                _peerCount.value = discoveredPeers.size
                updateConnectionState()
            }
        }

        override fun onScanFailed(errorCode: Int) {
            isScanning = false
            Log.w(TAG, "BLE scan failed with code $errorCode")
            updateConnectionState()
        }
    }

    private val gattServerCallback = object : BluetoothGattServerCallback() {
        @SuppressLint("MissingPermission")
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?
        ) {
            if (characteristic.uuid == BleMeshCodec.RX_CHAR_UUID && value != null) {
                try {
                    val decoded = reassemblyBuffer.offerFrame(device.address, value)
                    if (decoded != null) {
                        scope.launch {
                            onDecodedMessage(device.address, decoded)
                        }
                    }
                    if (responseNeeded && hasBlePermissions()) {
                        gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Invalid BLE frame from ${device.address}: ${e.message}")
                    if (responseNeeded && hasBlePermissions()) {
                        gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, 0, null)
                    }
                }
            } else if (responseNeeded && hasBlePermissions()) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED, 0, null)
            }
        }

        @SuppressLint("MissingPermission")
        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (characteristic.uuid == BleMeshCodec.INFO_CHAR_UUID && hasBlePermissions()) {
                val info = "DMESH1:$localDeviceId".toByteArray(Charsets.UTF_8)
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, info)
            }
        }
    }

    companion object {
        private const val TAG = "DisasterBleMesh"
        private const val PEER_TX_COOLDOWN_MS = 4_000L
    }
}
