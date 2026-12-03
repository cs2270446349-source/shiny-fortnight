package com.example.ninebotblereader

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.UUID

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private var scannerCallback: ScanCallback? = null
    private var gatt: BluetoothGatt? = null
    private val found = linkedMapOf<String, BluetoothDevice>()
    private val requestCode = 42
    private val cccd = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 24, 20, 16)
        }
        val title = TextView(this).apply { text = "Ninebot BLE Reader 1.1"; textSize = 23f }
        val scan = Button(this).apply {
            text = "扫描附近 BLE 设备"
            setOnClickListener { checkAndScan() }
        }
        status = TextView(this).apply {
            textSize = 14f
            text = "先扫描附近设备，再点击九号车辆进行连接。连接后可查看 GATT 服务和特征值。"
            setPadding(0, 12, 0, 12)
        }
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(list) }
        root.addView(title)
        root.addView(scan)
        root.addView(status)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun checkAndScan() {
        val missing = requiredPermissions().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), requestCode) else startScan()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == this.requestCode && grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) startScan()
        else status.text = "权限未授予。请在系统设置中允许附近设备/蓝牙权限。"
    }

    @Suppress("MissingPermission")
    private fun startScan() {
        val adapter = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (adapter == null) { status.text = "此手机不支持蓝牙"; return }
        if (!adapter.isEnabled) { status.text = "请先打开手机蓝牙"; return }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) { status.text = "BLE 扫描器不可用"; return }
        scannerCallback?.let { runCatching { scanner.stopScan(it) } }
        found.clear()
        list.removeAllViews()
        status.text = "扫描已启动，持续 20 秒。请唤醒车辆并靠近手机……"
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device
                val name = result.scanRecord?.deviceName ?: runCatching { device.name }.getOrNull() ?: "(无名称设备)"
                val old = found[device.address]
                found[device.address] = device
                runOnUiThread {
                    status.text = "正在扫描……已发现 ${found.size} 台设备。点击目标车辆连接。"
                    if (old == null) {
                        val b = Button(this@MainActivity).apply {
                            text = "$name\n${device.address}    RSSI ${result.rssi} dBm"
                            setOnClickListener { connect(device, name) }
                        }
                        list.addView(b)
                    }
                }
            }
            override fun onScanFailed(errorCode: Int) {
                runOnUiThread { status.text = "扫描启动/执行失败，Android 错误码：$errorCode" }
            }
        }
        scannerCallback = callback
        try {
            scanner.startScan(callback)
            status.postDelayed({
                runCatching { scanner.stopScan(callback) }
                status.text = "扫描结束：发现 ${found.size} 台设备。点击设备条目即可连接并读取 GATT 服务。"
            }, 20_000)
        } catch (e: Exception) {
            status.text = "启动扫描异常：${e.javaClass.simpleName}: ${e.message}"
        }
    }

    @Suppress("MissingPermission")
    private fun connect(device: BluetoothDevice, name: String) {
        gatt?.close()
        list.removeAllViews()
        status.text = "正在连接 $name（${device.address}）……"
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, statusCode: Int, newState: Int) {
                runOnUiThread {
                    if (statusCode != BluetoothGatt.GATT_SUCCESS) {
                        status.text = "连接状态错误：status=$statusCode，state=$newState"
                        return@runOnUiThread
                    }
                    if (newState == BluetoothProfile.STATE_CONNECTED) {
                        status.text = "已连接，正在发现 GATT 服务……"
                        try {
                            val started = g.discoverServices()
                            if (!started) status.text = "已连接，但 discoverServices() 未能启动。请断开后重试。"
                        } catch (e: Exception) {
                            status.text = "发现服务异常：${e.message}"
                        }
                    } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                        status.text = "蓝牙已断开（status=$statusCode）。车辆可能休眠或拒绝连接。"
                    }
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
                runOnUiThread {
                    if (statusCode != BluetoothGatt.GATT_SUCCESS) {
                        status.text = "服务发现失败，GATT 状态码：$statusCode"
                        return@runOnUiThread
                    }
                    val services = g.services
                    status.text = "服务发现完成：共 ${services.size} 个 Service。点击特征值可读取或订阅通知。"
                    list.removeAllViews()
                    for (service in services) {
                        val heading = TextView(this@MainActivity).apply {
                            text = "\nService\n${service.uuid}"
                            textSize = 16f
                            setPadding(0, 12, 0, 4)
                        }
                        list.addView(heading)
                        for (ch in service.characteristics) {
                            val props = buildList {
                                val p = ch.properties
                                if (p and BluetoothGattCharacteristic.PROPERTY_READ != 0) add("READ")
                                if (p and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) add("WRITE")
                                if (p and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) add("WRITE_NO_RESPONSE")
                                if (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) add("NOTIFY")
                                if (p and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) add("INDICATE")
                            }.joinToString(" / ").ifEmpty { "无常见属性" }
                            val b = Button(this@MainActivity).apply {
                                text = "${ch.uuid}\n$props"
                                textSize = 12f
                                setOnClickListener { inspectCharacteristic(g, ch) }
                            }
                            list.addView(b)
                        }
                    }
                    if (services.isEmpty()) {
                        list.addView(TextView(this@MainActivity).apply { text = "没有发现任何服务。请确认车辆保持唤醒，并尝试重新连接。" })
                    }
                }
            }

            override fun onCharacteristicRead(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, statusCode: Int) {
                val bytes = characteristic.value ?: byteArrayOf()
                runOnUiThread {
                    status.text = if (statusCode == BluetoothGatt.GATT_SUCCESS)
                        "读取成功 ${characteristic.uuid}\nHEX: ${bytes.toHex()}\nASCII: ${bytes.toAscii()}"
                    else "读取失败：GATT 状态码 $statusCode"
                }
            }

            override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                val bytes = characteristic.value ?: byteArrayOf()
                runOnUiThread { status.text = "收到 Notify ${characteristic.uuid}\nHEX: ${bytes.toHex()}" }
            }

            override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, statusCode: Int) {
                runOnUiThread { status.text = if (statusCode == BluetoothGatt.GATT_SUCCESS) "Notify/Indicate 已启用：${descriptor.characteristic.uuid}" else "订阅失败：$statusCode" }
            }
        }
        try {
            gatt = if (Build.VERSION.SDK_INT >= 23) device.connectGatt(this, false, callback, BluetoothDevice.TRANSPORT_LE)
                   else device.connectGatt(this, false, callback)
        } catch (e: Exception) {
            status.text = "连接异常：${e.javaClass.simpleName}: ${e.message}"
        }
    }

    @Suppress("MissingPermission", "DEPRECATION")
    private fun inspectCharacteristic(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
        val p = ch.properties
        if (p and BluetoothGattCharacteristic.PROPERTY_READ != 0) {
            status.text = "正在读取 ${ch.uuid}……"
            val started = g.readCharacteristic(ch)
            if (!started) status.text = "读取请求未能启动。"
        } else if (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0 || p and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) {
            val enabled = g.setCharacteristicNotification(ch, true)
            val descriptor = ch.getDescriptor(cccd)
            if (enabled && descriptor != null) {
                descriptor.value = if (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0)
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                val started = g.writeDescriptor(descriptor)
                status.text = if (started) "正在启用 Notify/Indicate……" else "订阅请求未能启动。"
            } else status.text = "此特征值不支持标准 CCCD 订阅。"
        } else {
            status.text = "此特征值没有 READ / NOTIFY / INDICATE 属性。\nUUID: ${ch.uuid}\n属性位：${ch.properties}"
        }
    }

    private fun ByteArray.toHex(): String = joinToString(" ") { "%02X".format(it) }
    private fun ByteArray.toAscii(): String = joinToString("") { b -> if (b.toInt() in 32..126) b.toInt().toChar().toString() else "." }

    override fun onDestroy() {
        super.onDestroy()
        scannerCallback?.let { cb ->
            @Suppress("MissingPermission")
            runCatching { (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter?.bluetoothLeScanner?.stopScan(cb) }
        }
        gatt?.close()
        gatt = null
    }
}
