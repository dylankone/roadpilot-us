package com.roadpilot.us.radar

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.roadpilot.us.domain.model.CobraDeviceStatus
import com.roadpilot.us.location.TripTrackingService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Monitors Bluetooth Low Energy (BLE) presence & direct GATT notify characteristics
 * for Cobra RAD 480i / Escort / iRadar detectors, while coexisting cleanly with Drive Smarter.
 */
class CobraBleMonitor(private val context: Context) {

    private val scope = CoroutineScope(Dispatchers.IO)
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? = bluetoothManager?.adapter

    private val _status = MutableStateFlow(CobraDeviceStatus())
    val status: StateFlow<CobraDeviceStatus> = _status.asStateFlow()

    private var activeGatt: BluetoothGatt? = null
    private var scanJob: Job? = null
    private var activeCallback: ScanCallback? = null

    fun refreshBridgeState() {
        val bridgeOn = DriveSmarterBridgeService.isNotificationAccessEnabled(context)
        _status.update { cur ->
            cur.copy(
                bridgeEnabled = bridgeOn,
                statusText = when {
                    cur.isConnected -> "Connected to ${cur.deviceName ?: "Cobra RAD 480i"}"
                    bridgeOn -> "Drive Smarter Bridge active — live alerts plot on map"
                    else -> "Enable Drive Smarter Bridge or scan for Cobra RAD 480i BLE"
                },
            )
        }
    }

    fun hasBlePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= 31) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun scanAndConnect() {
        refreshBridgeState()
        if (!hasBlePermissions()) {
            _status.update { it.copy(statusText = "Grant Bluetooth permissions in Android settings to scan RAD 480i") }
            return
        }
        val btAdapter = adapter
        if (btAdapter == null || !btAdapter.isEnabled) {
            _status.update { it.copy(statusText = "Turn on Bluetooth on your tablet to detect Cobra RAD 480i") }
            return
        }

        // First check bonded devices
        val bondedMatch = runCatching {
            btAdapter.bondedDevices.firstOrNull { isCobraOrDetectorName(it.name) }
        }.getOrNull()

        if (bondedMatch != null) {
            connectToDevice(bondedMatch, rssi = null)
            return
        }

        val scanner = btAdapter.bluetoothLeScanner
        if (scanner == null) {
            _status.update { it.copy(statusText = "BLE scanner unavailable on this device") }
            return
        }

        stopScan()
        _status.update { it.copy(isScanning = true, statusText = "Scanning 12s for Cobra RAD 480i...") }

        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val dev = result.device ?: return
                val name = runCatching { dev.name }.getOrNull().orEmpty()
                if (isCobraOrDetectorName(name)) {
                    stopScan()
                    connectToDevice(dev, result.rssi)
                }
            }

            override fun onScanFailed(errorCode: Int) {
                _status.update { it.copy(isScanning = false, statusText = "BLE scan failed ($errorCode)") }
            }
        }
        activeCallback = cb
        runCatching { scanner.startScan(cb) }.onFailure {
            _status.update { it.copy(isScanning = false, statusText = "Could not start BLE scan") }
            return
        }

        scanJob = scope.launch {
            delay(12_000L)
            stopScan()
            if (!_status.value.isConnected) {
                _status.update {
                    it.copy(
                        isScanning = false,
                        statusText = if (it.bridgeEnabled) {
                            "RAD 480i likely held by Drive Smarter (Bridge active — alerts still sync!)"
                        } else {
                            "RAD 480i not found in 12s. Ensure detector is powered on (or enable Drive Smarter Bridge)."
                        },
                    )
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopScan() {
        scanJob?.cancel()
        activeCallback?.let { cb ->
            runCatching { adapter?.bluetoothLeScanner?.stopScan(cb) }
        }
        activeCallback = null
        _status.update { it.copy(isScanning = false) }
    }

    @SuppressLint("MissingPermission")
    private fun connectToDevice(device: BluetoothDevice, rssi: Int?) {
        val devName = runCatching { device.name }.getOrNull() ?: "Cobra RAD 480i"
        _status.update {
            it.copy(
                deviceName = devName,
                address = device.address,
                rssi = rssi,
                statusText = "Connecting to $devName...",
            )
        }

        activeGatt?.close()
        activeGatt = device.connectGatt(context, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    _status.update {
                        it.copy(
                            isConnected = true,
                            deviceName = devName,
                            address = device.address,
                            statusText = "BLE Connected: $devName (listening for detector events)",
                        )
                    }
                    runCatching { gatt.discoverServices() }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    _status.update {
                        it.copy(
                            isConnected = false,
                            statusText = if (it.bridgeEnabled) {
                                "Drive Smarter Bridge active (RAD 480i handled by Drive Smarter)"
                            } else {
                                "RAD 480i disconnected"
                            },
                        )
                    }
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) return
                val cccdUuid = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
                for (service in gatt.services) {
                    for (ch in service.characteristics) {
                        val props = ch.properties
                        val canNotify = (props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 ||
                            (props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                        if (canNotify) {
                            gatt.setCharacteristicNotification(ch, true)
                            ch.getDescriptor(cccdUuid)?.let { desc ->
                                desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                                runCatching { gatt.writeDescriptor(desc) }
                            }
                        }
                    }
                }
            }

            @Deprecated("Deprecated in Android 13")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                handleGattBytes(characteristic.value)
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
            ) {
                handleGattBytes(value)
            }
        })
    }

    private fun handleGattBytes(bytes: ByteArray?) {
        if (bytes == null || bytes.isEmpty()) return
        val ascii = bytes.decodeToString().replace(Regex("[^\\x20-\\x7E]"), "").trim()
        val hex = bytes.joinToString("") { "%02X".format(it) }
        val desc = if (ascii.length >= 3) ascii else "BLE packet $hex"
        val band = DriveSmarterBridgeService.classifyBandOrType(desc)
        val gps = TripTrackingService.telemetryFlow.value
        DriveSmarterBridgeService.pushAlert(
            source = "Cobra BLE",
            bandOrType = band,
            message = "RAD 480i: $desc",
            lat = gps.lat,
            lon = gps.lon,
        )
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        stopScan()
        activeGatt?.disconnect()
        activeGatt?.close()
        activeGatt = null
        _status.update { it.copy(isConnected = false) }
        refreshBridgeState()
    }

    private fun isCobraOrDetectorName(name: String?): Boolean {
        val n = name?.lowercase().orEmpty()
        return n.contains("cobra") || n.contains("rad") || n.contains("480") || n.contains("iradar") || n.contains("escort")
    }

    fun launchDriveSmarterApp(): Boolean {
        val candidates = listOf("com.drivesmarter.app", "com.cobra.drivesmarter", "com.cobra.iradar")
        for (pkg in candidates) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return true
            }
        }
        return false
    }
}
