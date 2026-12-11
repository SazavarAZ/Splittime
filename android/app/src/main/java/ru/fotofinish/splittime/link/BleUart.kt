package ru.fotofinish.splittime.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.os.Handler
import android.os.Looper
import ru.fotofinish.splittime.protocol.BleLink
import java.util.UUID

/**
 * Тот же BLE-UART, что iPhone: HM-10 (FFE1), Nordic UART, Microchip, затем любой канал записи.
 * Имя `FotoFinish-Bridge` — это мост. Любое другое имя с каналом записи — датчик напрямую.
 */
class BleUart(
    context: Context,
    private val listener: (BridgeLink.Event) -> Unit,
) {
    private val app = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val adapter = (app.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    @Volatile var ready: Boolean = false
        private set
    @Volatile var bridge: Boolean = false
        private set
    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
    private val seen = ArrayList<String>()
    private var scan: ScanCallback? = null

    @SuppressLint("MissingPermission")
    fun scan() {
        close()
        val scanner = adapter?.bluetoothLeScanner
        if (adapter == null || !adapter.isEnabled || scanner == null) {
            listener(BridgeLink.Event.Failed("Bluetooth выключен"))
            return
        }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.device.name ?: return
                if (seen.none { it.equals(name, true) }) seen += name
                if (name.contains("FotoFinish", true)) {
                    stopScan()
                    connect(result.device)
                }
            }
        }
        scan = callback
        try {
            scanner.startScan(callback)
        } catch (e: SecurityException) {
            listener(BridgeLink.Event.Failed(e.message ?: "нет разрешения Bluetooth"))
            return
        }
        handler.postDelayed({
            if (ready || gatt != null) return@postDelayed
            stopScan()
            if (BleLink.fallBackToWifi(true, false, seen)) {
                listener(BridgeLink.Event.Failed("По Bluetooth мост не найден — пробую Wi-Fi"))
            }
        }, BleLink.SCAN_MS)
    }

    @SuppressLint("MissingPermission")
    private fun connect(device: BluetoothDevice) {
        bridge = BleLink.isBridge(device.name)
        try {
            gatt = device.connectGatt(app, false, callback)
        } catch (e: SecurityException) {
            listener(BridgeLink.Event.Failed(e.message ?: "нет разрешения Bluetooth"))
        }
    }

    @SuppressLint("MissingPermission")
    fun send(bytes: ByteArray) {
        val g = gatt ?: return
        val ch = writeChar ?: return
        ch.writeType = writeType
        ch.value = bytes
        try {
            g.writeCharacteristic(ch)
        } catch (_: SecurityException) {
        }
    }

    @SuppressLint("MissingPermission")
    fun close() {
        stopScan()
        ready = false
        writeChar = null
        try {
            gatt?.close()
        } catch (_: SecurityException) {
        }
        gatt = null
    }

    @SuppressLint("MissingPermission")
    private fun stopScan() {
        val callback = scan ?: return
        scan = null
        try {
            adapter?.bluetoothLeScanner?.stopScan(callback)
        } catch (_: SecurityException) {
        }
    }

    private val callback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                try {
                    gatt.discoverServices()
                } catch (_: SecurityException) {
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                val was = ready
                ready = false
                if (was) listener(BridgeLink.Event.Closed)
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            val ignored = setOf(
                uuid("00001800-0000-1000-8000-00805f9b34fb"),
                uuid("00001801-0000-1000-8000-00805f9b34fb"),
                uuid("0000180a-0000-1000-8000-00805f9b34fb"),
            )
            val chars = gatt.services.filter { it.uuid !in ignored }.flatMap { it.characteristics }
            fun writable(ch: BluetoothGattCharacteristic) =
                ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0 ||
                    ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0
            val chosenId = BleLink.pickWrite(chars.filter(::writable).map { it.uuid.toString() })
            val chosen = chars.firstOrNull { it.uuid.toString().equals(chosenId, true) }
            if (chosen == null) {
                listener(BridgeLink.Event.Failed("У устройства нет канала для записи команд"))
                close()
                return
            }
            writeChar = chosen
            writeType = if (chosen.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            }
            chars.filter {
                it.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0 ||
                    it.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0
            }.forEach { ch ->
                gatt.setCharacteristicNotification(ch, true)
            }
            ready = true
            listener(BridgeLink.Event.Ready)
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            val value = characteristic.value ?: return
            if (value.isNotEmpty()) listener(BridgeLink.Event.Bytes(value))
        }
    }

    private fun uuid(text: String) = UUID.fromString(text)
}
