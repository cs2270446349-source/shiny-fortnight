package com.example.ninebotblereader

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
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

class MainActivity : Activity() {
    private lateinit var output: TextView
    private var scannerCallback: ScanCallback? = null
    private val requestCode = 42

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 32, 24, 24) }
        val title = TextView(this).apply { text = "Ninebot BLE Reader"; textSize = 24f }
        val scan = Button(this).apply { text = "扫描附近蓝牙设备"; setOnClickListener { checkAndScan() } }
        output = TextView(this).apply { textSize = 15f; text = "点击扫描，查看设备名称、MAC 地址和 RSSI。\n\n说明：此工具只读取 BLE 广播信息，不会自动提取九号 App 私有凭证。" }
        root.addView(title)
        root.addView(scan)
        val scroll = ScrollView(this).apply { addView(output) }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun checkAndScan() {
        val needed = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing = needed.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), requestCode) else startScan()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == this.requestCode && grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) startScan()
        else Toast.makeText(this, "需要蓝牙扫描权限", Toast.LENGTH_LONG).show()
    }

    @Suppress("MissingPermission")
    private fun startScan() {
        val manager = getSystemService(BLUETOOTH_SERVICE) as BluetoothManager
        val adapter: BluetoothAdapter = manager.adapter ?: run { output.text = "设备不支持蓝牙"; return }
        if (!adapter.isEnabled) { output.text = "请先打开手机蓝牙"; return }
        val scanner = adapter.bluetoothLeScanner ?: run { output.text = "BLE 扫描器不可用"; return }
        val found = linkedMapOf<String, String>()
        output.text = "正在扫描 12 秒…\n"
        scannerCallback?.let { runCatching { scanner.stopScan(it) } }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device
                val name = runCatching { device.name }.getOrNull() ?: result.scanRecord?.deviceName ?: "(未知设备)"
                found[device.address] = "$name\n${device.address}   RSSI: ${result.rssi} dBm"
                runOnUiThread { output.text = "扫描中…\n\n" + found.values.joinToString("\n\n") }
            }
            override fun onScanFailed(errorCode: Int) { runOnUiThread { output.text = "扫描失败，错误码：$errorCode" } }
        }
        scannerCallback = callback
        scanner.startScan(callback)
        output.postDelayed({ runCatching { scanner.stopScan(callback) }; output.text = "扫描完成，共发现 ${found.size} 台设备。\n\n" + found.values.joinToString("\n\n") }, 12_000)
    }
}
