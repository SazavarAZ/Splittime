package ru.fotofinish.splittime.link

import android.annotation.SuppressLint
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
    private val onDevices: () -> Unit = {},
    private val listener: (BridgeLink.Event) -> Unit,
) {
    /** Устройство из поиска, как `DiscoveredDevice` на iPhone. */
    data class Found(val address: String, val name: String?, val rssi: Int)

    /** Найденные устройства: сначала с именем, затем по силе сигнала. */
    @Volatile var found: List<Found> = emptyList()
        private set
    val scanning: Boolean get() = scan != null
    val enabled: Boolean get() = adapter?.isEnabled == true
    val supported: Boolean get() = adapter != null
    @Volatile var deviceName: String? = null
        private set
    private var chunk = DEFAULT_CHUNK
    private val outbox = ArrayDeque<ByteArray>()
    private var writing = false
    private var pendingNotify = ArrayDeque<BluetoothGattDescriptor>()
    private var devicesPosted = false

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

    /** Ищет мост и подключается к нему сам; `preferred` — адрес последнего выбранного устройства. */
    fun scan(preferred: String? = null) = search(auto = true, preferred)

    /** Только список найденных: подключение — по нажатию на строку. */
    fun discover() = search(auto = false, preferred = null)

    @SuppressLint("MissingPermission")
    private fun search(auto: Boolean, preferred: String?) {
        close()
        seen.clear()
        found = emptyList()
        val scanner = adapter?.bluetoothLeScanner
        if (adapter == null || !adapter.isEnabled || scanner == null) {
            listener(BridgeLink.Event.Failed("Bluetooth выключен"))
            return
        }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = try {
                    result.scanRecord?.deviceName ?: result.device.name
                } catch (_: SecurityException) {
                    null
                }
                note(Found(result.device.address, name, if (result.rssi == 127) -100 else result.rssi))
                if (auto && result.device.address == preferred) {
                    stopScan()
                    connect(result.device, name)
                    return
                }
                if (name == null) return
                if (seen.none { it.equals(name, true) }) seen += name
                if (auto && preferred == null && name.contains("FotoFinish", true)) {
                    stopScan()
                    connect(result.device, name)
                }
            }
        }
        scan = callback
        try {
            scanner.startScan(callback)
        } catch (e: SecurityException) {
            scan = null
            listener(BridgeLink.Event.Failed("нет разрешения Bluetooth"))
            return
        }
        onDevices()
        handler.postDelayed({
            // Таймер прежнего поиска новый поиск не трогает.
            if (scan !== callback) return@postDelayed
            stopScan()
            onDevices()
            if (auto && BleLink.fallBackToWifi(true, false, seen)) {
                listener(BridgeLink.Event.Failed("По Bluetooth мост не найден — пробую Wi-Fi"))
            } else if (auto) {
                // Иначе «Подключение…» висело бы вечно: после отказа связь повторит поиск сама.
                listener(BridgeLink.Event.Failed("выбранное устройство не найдено"))
            }
        }, BleLink.SCAN_MS)
    }

    /** Обновление списка — не чаще двух раз в секунду: рядом бывают десятки устройств. */
    private fun note(device: Found) {
        val before = found.firstOrNull { it.address == device.address }
        val kept = if (device.name == null && before?.name != null) device.copy(name = before.name) else device
        found = (found.filter { it.address != device.address } + kept)
            .sortedWith(compareByDescending<Found> { it.name != null }.thenByDescending { it.rssi })
        if (devicesPosted) return
        devicesPosted = true
        handler.postDelayed({
            devicesPosted = false
            onDevices()
        }, 500)
    }

    /** Нажатие на устройство в списке. */
    fun connectTo(address: String) {
        val name = found.firstOrNull { it.address == address }?.name
        close()
        val device = try {
            adapter?.getRemoteDevice(address)
        } catch (_: IllegalArgumentException) {
            null
        }
        if (device == null || !enabled) {
            listener(BridgeLink.Event.Failed("Bluetooth выключен"))
            return
        }
        connect(device, name)
    }

    @SuppressLint("MissingPermission")
    private fun connect(device: BluetoothDevice, name: String?) {
        bridge = BleLink.isBridge(name)
        deviceName = name
        try {
            gatt = device.connectGatt(app, false, callback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: SecurityException) {
            listener(BridgeLink.Event.Failed(e.message ?: "нет разрешения Bluetooth"))
        }
    }

    /**
     * Android принимает следующую запись только после ответа на предыдущую и не длиннее MTU − 3,
     * поэтому команды идут очередью и по частям. На iPhone это делает система.
     */
    fun send(bytes: ByteArray) {
        handler.post {
            if (writeChar == null) return@post
            var at = 0
            while (at < bytes.size) {
                val end = minOf(at + chunk, bytes.size)
                outbox.addLast(bytes.copyOfRange(at, end))
                at = end
            }
            writeNext()
        }
    }

    @SuppressLint("MissingPermission")
    private fun writeNext() {
        if (writing) return
        val g = gatt ?: return
        val ch = writeChar ?: return
        val bytes = outbox.removeFirstOrNull() ?: return
        ch.writeType = writeType
        ch.value = bytes
        try {
            writing = g.writeCharacteristic(ch)
            if (!writing) {
                outbox.addFirst(bytes)
                handler.postDelayed({ writeNext() }, 30)
            }
        } catch (_: SecurityException) {
        }
    }

    @SuppressLint("MissingPermission")
    fun close() {
        stopScan()
        ready = false
        writeChar = null
        outbox.clear()
        writing = false
        pendingNotify.clear()
        chunk = DEFAULT_CHUNK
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
                    // Без этого команда длиннее 20 байт не пройдёт целиком.
                    if (!gatt.requestMtu(247)) gatt.discoverServices()
                } catch (_: SecurityException) {
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                val was = ready
                ready = false
                handler.post {
                    if (this@BleUart.gatt !== gatt) return@post
                    close()
                    listener(if (was) BridgeLink.Event.Closed else BridgeLink.Event.Failed("не удалось подключиться по Bluetooth"))
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) chunk = (mtu - 3).coerceAtLeast(DEFAULT_CHUNK)
            if (writeChar == null) {
                try {
                    gatt.discoverServices()
                } catch (_: SecurityException) {
                }
            }
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            handler.post {
                writing = false
                writeNext()
            }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            handler.post { subscribeNext(gatt) }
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
            val wanted = ArrayDeque<BluetoothGattDescriptor>()
            chars.filter {
                it.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0 ||
                    it.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0
            }.forEach { ch ->
                gatt.setCharacteristicNotification(ch, true)
                ch.getDescriptor(uuid("00002902-0000-1000-8000-00805f9b34fb"))?.let { d ->
                    d.value = if (ch.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) {
                        BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    } else {
                        BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                    }
                    wanted += d
                }
            }
            handler.post {
                pendingNotify = wanted
                subscribeNext(gatt)
            }
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            val value = characteristic.value ?: return
            if (value.isNotEmpty()) listener(BridgeLink.Event.Bytes(value))
        }
    }

    /** Подписка на ответы: без записи в 0x2902 устройство ничего не присылает. Связь готова после последней. */
    @SuppressLint("MissingPermission")
    private fun subscribeNext(g: BluetoothGatt) {
        if (gatt !== g || ready) return
        while (true) {
            val next = pendingNotify.removeFirstOrNull() ?: break
            try {
                if (g.writeDescriptor(next)) return
            } catch (_: SecurityException) {
            }
        }
        ready = true
        listener(BridgeLink.Event.Ready)
    }

    private companion object {
        const val DEFAULT_CHUNK = 20
    }

    private fun uuid(text: String) = UUID.fromString(text)
}
