package vet.buffalo.scanner.connection

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

object BleTagConstants {
    const val DEVICE_NAME = "BUFFALO-SCANNER"

    val BUFFALO_SERVICE_UUID: UUID =
        UUID.fromString("0000ABCD-0000-1000-8000-00805F9B34FB")

    val TAG_CHARACTERISTIC_UUID: UUID =
        UUID.fromString("0000ABCE-0000-1000-8000-00805F9B34FB")

    val STATUS_CHARACTERISTIC_UUID: UUID =
        UUID.fromString("0000ABCF-0000-1000-8000-00805F9B34FB")

    val CCCD_UUID: UUID =
        UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")
}

data class BleAdvertiserState(
    val isAdvertising: Boolean = false,
    val status: String = "Not broadcasting",
    val error: String? = null
)

data class BleTagServerState(
    val isActive: Boolean = false,
    val isConnected: Boolean = false,
    val connectedDeviceName: String? = null,
    val connectedDeviceAddress: String? = null,
    val status: String = "Not started",
    val lastSentTag: String? = null,
    val sentCount: Int = 0,
    val error: String? = null
)

object BlePeripheralPermissionHelper {
    fun requiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE
            )
        } else {
            emptyArray()
        }
    }
}

class BleTagAdvertiser(
    private val context: Context
) {
    companion object {
        private const val TAG = "BleTagAdvertiser"
    }

    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager

    private val bluetoothAdapter: BluetoothAdapter? =
        bluetoothManager.adapter

    private val advertiser
        get() = bluetoothAdapter?.bluetoothLeAdvertiser

    private val _state = MutableStateFlow(BleAdvertiserState())
    val state: StateFlow<BleAdvertiserState> = _state.asStateFlow()

    private var isAdvertisingInternal = false

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            Log.d(TAG, "BLE advertising started")

            isAdvertisingInternal = true

            _state.value = BleAdvertiserState(
                isAdvertising = true,
                status = "Broadcasting BLE scanner signal",
                error = null
            )
        }

        override fun onStartFailure(errorCode: Int) {
            Log.e(TAG, "BLE advertising failed: $errorCode")

            isAdvertisingInternal = false

            _state.value = BleAdvertiserState(
                isAdvertising = false,
                status = "BLE advertising failed",
                error = "Advertise error code: $errorCode"
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        val adapter = bluetoothAdapter

        if (adapter == null) {
            _state.value = BleAdvertiserState(
                isAdvertising = false,
                status = "Bluetooth not supported",
                error = "Bluetooth adapter is null"
            )
            return
        }

        if (!adapter.isEnabled) {
            _state.value = BleAdvertiserState(
                isAdvertising = false,
                status = "Bluetooth is off",
                error = "Turn on Bluetooth first"
            )
            return
        }

        if (!adapter.isMultipleAdvertisementSupported) {
            _state.value = BleAdvertiserState(
                isAdvertising = false,
                status = "BLE advertising not supported",
                error = "This Android device does not support BLE peripheral advertising"
            )
            return
        }

        if (isAdvertisingInternal) return

        adapter.name = BleTagConstants.DEVICE_NAME

        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .setConnectable(true)
            .setTimeout(0)
            .build()

        // Main advertisement: service UUID only.
        // Device name goes in the scan response to avoid exceeding the 31-byte ADV limit
        // ("BUFFALO-SCANNER" = 15 bytes + 128-bit UUID = 18 bytes > 31 bytes if combined).
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(ParcelUuid(BleTagConstants.BUFFALO_SERVICE_UUID))
            .build()

        val scanResponse = AdvertiseData.Builder()
            .setIncludeDeviceName(true)
            .setIncludeTxPowerLevel(true)
            .build()

        _state.value = BleAdvertiserState(
            isAdvertising = false,
            status = "Starting BLE broadcast...",
            error = null
        )

        advertiser?.startAdvertising(
            settings,
            data,
            scanResponse,
            advertiseCallback
        )
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        if (!isAdvertisingInternal) {
            _state.value = BleAdvertiserState(
                isAdvertising = false,
                status = "Not broadcasting",
                error = null
            )
            return
        }

        advertiser?.stopAdvertising(advertiseCallback)
        isAdvertisingInternal = false

        _state.value = BleAdvertiserState(
            isAdvertising = false,
            status = "BLE broadcast stopped",
            error = null
        )
    }
}

class BleTagServer(
    private val context: Context
) {
    companion object {
        private const val TAG = "BleTagServer"
    }

    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager

    private var gattServer: BluetoothGattServer? = null

    private var tagCharacteristic: BluetoothGattCharacteristic? = null
    private var statusCharacteristic: BluetoothGattCharacteristic? = null

    private val connectedDevices = mutableSetOf<BluetoothDevice>()
    private val subscribedDevices = mutableSetOf<BluetoothDevice>()

    private val _state = MutableStateFlow(BleTagServerState())
    val state: StateFlow<BleTagServerState> = _state.asStateFlow()

    private var lastTag: String = ""
    private var sentCountInternal = 0

    private val gattServerCallback = object : BluetoothGattServerCallback() {

        override fun onConnectionStateChange(
            device: BluetoothDevice,
            status: Int,
            newState: Int
        ) {
            val deviceName = getSafeDeviceName(device)

            if (status != BluetoothGatt.GATT_SUCCESS) {
                connectedDevices.remove(device)
                subscribedDevices.remove(device)

                _state.value = _state.value.copy(
                    isConnected = connectedDevices.isNotEmpty(),
                    connectedDeviceName = null,
                    connectedDeviceAddress = null,
                    status = "BLE connection error",
                    error = "GATT error: $status"
                )
                return
            }

            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connectedDevices.add(device)

                    _state.value = _state.value.copy(
                        isConnected = true,
                        connectedDeviceName = deviceName,
                        connectedDeviceAddress = device.address,
                        status = "Tablet connected: $deviceName",
                        error = null
                    )
                }

                BluetoothProfile.STATE_DISCONNECTED -> {
                    connectedDevices.remove(device)
                    subscribedDevices.remove(device)

                    _state.value = _state.value.copy(
                        isConnected = connectedDevices.isNotEmpty(),
                        connectedDeviceName = connectedDevices.firstOrNull()?.let {
                            getSafeDeviceName(it)
                        },
                        connectedDeviceAddress = connectedDevices.firstOrNull()?.address,
                        status = if (connectedDevices.isEmpty()) {
                            "Waiting for tablet connection"
                        } else {
                            "Tablet disconnected, other device still connected"
                        }
                    )
                }
            }
        }

        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic
        ) {
            val responseBytes = when (characteristic.uuid) {
                BleTagConstants.TAG_CHARACTERISTIC_UUID -> {
                    lastTag.toByteArray(Charsets.UTF_8)
                }

                BleTagConstants.STATUS_CHARACTERISTIC_UUID -> {
                    _state.value.status.toByteArray(Charsets.UTF_8)
                }

                else -> {
                    ByteArray(0)
                }
            }

            val slicedBytes =
                if (offset >= responseBytes.size) {
                    ByteArray(0)
                } else {
                    responseBytes.copyOfRange(offset, responseBytes.size)
                }

            gattServer?.sendResponse(
                device,
                requestId,
                BluetoothGatt.GATT_SUCCESS,
                offset,
                slicedBytes
            )
        }

        override fun onDescriptorReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            descriptor: BluetoothGattDescriptor
        ) {
            if (descriptor.uuid == BleTagConstants.CCCD_UUID) {
                val value =
                    if (subscribedDevices.contains(device)) {
                        BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    } else {
                        BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
                    }

                gattServer?.sendResponse(
                    device,
                    requestId,
                    BluetoothGatt.GATT_SUCCESS,
                    offset,
                    value
                )
            } else {
                gattServer?.sendResponse(
                    device,
                    requestId,
                    BluetoothGatt.GATT_FAILURE,
                    offset,
                    null
                )
            }
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray
        ) {
            if (descriptor.uuid == BleTagConstants.CCCD_UUID) {
                val enableNotifications =
                    value.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)

                if (enableNotifications) {
                    subscribedDevices.add(device)

                    _state.value = _state.value.copy(
                        status = "Tablet subscribed for tag notifications"
                    )

                    if (lastTag.isNotBlank()) {
                        sendTag(lastTag)
                    }
                } else {
                    subscribedDevices.remove(device)

                    _state.value = _state.value.copy(
                        status = "Tablet unsubscribed from tag notifications"
                    )
                }

                if (responseNeeded) {
                    gattServer?.sendResponse(
                        device,
                        requestId,
                        BluetoothGatt.GATT_SUCCESS,
                        offset,
                        value
                    )
                }
            } else {
                if (responseNeeded) {
                    gattServer?.sendResponse(
                        device,
                        requestId,
                        BluetoothGatt.GATT_FAILURE,
                        offset,
                        null
                    )
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (gattServer != null) return

        val bluetoothAdapter = bluetoothManager.adapter

        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled) {
            _state.value = BleTagServerState(
                isActive = false,
                isConnected = false,
                status = "Bluetooth is off",
                error = "Turn on Bluetooth first"
            )
            return
        }

        gattServer = bluetoothManager.openGattServer(
            context,
            gattServerCallback
        )

        if (gattServer == null) {
            _state.value = BleTagServerState(
                isActive = false,
                isConnected = false,
                status = "Failed to start BLE GATT server",
                error = "openGattServer returned null"
            )
            return
        }

        val service = BluetoothGattService(
            BleTagConstants.BUFFALO_SERVICE_UUID,
            BluetoothGattService.SERVICE_TYPE_PRIMARY
        )

        tagCharacteristic = BluetoothGattCharacteristic(
            BleTagConstants.TAG_CHARACTERISTIC_UUID,
            BluetoothGattCharacteristic.PROPERTY_READ or
                    BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ
        ).apply {
            addDescriptor(
                BluetoothGattDescriptor(
                    BleTagConstants.CCCD_UUID,
                    BluetoothGattDescriptor.PERMISSION_READ or
                            BluetoothGattDescriptor.PERMISSION_WRITE
                )
            )
        }

        statusCharacteristic = BluetoothGattCharacteristic(
            BleTagConstants.STATUS_CHARACTERISTIC_UUID,
            BluetoothGattCharacteristic.PROPERTY_READ or
                    BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ
        ).apply {
            addDescriptor(
                BluetoothGattDescriptor(
                    BleTagConstants.CCCD_UUID,
                    BluetoothGattDescriptor.PERMISSION_READ or
                            BluetoothGattDescriptor.PERMISSION_WRITE
                )
            )
        }

        service.addCharacteristic(tagCharacteristic)
        service.addCharacteristic(statusCharacteristic)

        val added = gattServer?.addService(service) == true

        if (!added) {
            _state.value = BleTagServerState(
                isActive = false,
                isConnected = false,
                status = "Failed to add BLE service",
                error = "Could not add Buffalo BLE service"
            )
            return
        }

        _state.value = BleTagServerState(
            isActive = true,
            isConnected = false,
            status = "BLE tag server active. Waiting for tablet...",
            error = null
        )
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        connectedDevices.clear()
        subscribedDevices.clear()

        tagCharacteristic = null
        statusCharacteristic = null

        gattServer?.close()
        gattServer = null

        _state.value = BleTagServerState(
            isActive = false,
            isConnected = false,
            status = "BLE tag server stopped",
            error = null
        )
    }

    @SuppressLint("MissingPermission")
    fun sendTag(tagId: String): Boolean {
        val server = gattServer
        val characteristic = tagCharacteristic

        if (server == null || characteristic == null) {
            _state.value = _state.value.copy(
                error = "Cannot send tag. BLE server is not active."
            )
            return false
        }

        if (tagId.isBlank()) {
            _state.value = _state.value.copy(
                error = "Cannot send empty tag"
            )
            return false
        }

        val payload = tagId.trim().toByteArray(Charsets.UTF_8)

        if (payload.size > 20) {
            _state.value = _state.value.copy(
                error = "Tag payload is too long for default BLE MTU: ${payload.size} bytes"
            )
            return false
        }

        lastTag = tagId.trim()

        @Suppress("DEPRECATION")
        characteristic.value = payload

        if (subscribedDevices.isEmpty()) {
            _state.value = _state.value.copy(
                lastSentTag = lastTag,
                status = "Tag saved but no tablet subscribed yet",
                error = null
            )
            return false
        }

        var successCount = 0

        subscribedDevices.forEach { device ->
            val ok =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val result = server.notifyCharacteristicChanged(
                        device,
                        characteristic,
                        false,
                        payload
                    )

                    result == BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    server.notifyCharacteristicChanged(
                        device,
                        characteristic,
                        false
                    )
                }

            if (ok) successCount++
        }

        sentCountInternal += successCount

        _state.value = _state.value.copy(
            lastSentTag = lastTag,
            sentCount = sentCountInternal,
            status = "Sent tag to tablet: $lastTag",
            error = null
        )

        return successCount > 0
    }

    @SuppressLint("MissingPermission")
    fun sendStatus(message: String): Boolean {
        val server = gattServer
        val characteristic = statusCharacteristic

        if (server == null || characteristic == null) {
            return false
        }

        val payload = message.toByteArray(Charsets.UTF_8)
        @Suppress("DEPRECATION")
        characteristic.value = payload

        subscribedDevices.forEach { device ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                server.notifyCharacteristicChanged(
                    device,
                    characteristic,
                    false,
                    payload
                )
            } else {
                @Suppress("DEPRECATION")
                server.notifyCharacteristicChanged(
                    device,
                    characteristic,
                    false
                )
            }
        }

        _state.value = _state.value.copy(
            status = message
        )

        return true
    }

    @SuppressLint("MissingPermission")
    private fun getSafeDeviceName(device: BluetoothDevice): String {
        return try {
            device.name ?: "Tablet"
        } catch (e: SecurityException) {
            "Tablet"
        }
    }
}

class BleTagPeripheralController(
    context: Context
) {
    private val advertiser = BleTagAdvertiser(context)
    private val server = BleTagServer(context)

    val advertiserState: StateFlow<BleAdvertiserState> =
        advertiser.state

    val serverState: StateFlow<BleTagServerState> =
        server.state

    fun start() {
        server.start()
        advertiser.start()
    }

    fun stop() {
        advertiser.stop()
        server.stop()
    }

    fun sendTag(tagId: String): Boolean {
        return server.sendTag(tagId)
    }

    fun sendStatus(message: String): Boolean {
        return server.sendStatus(message)
    }
}