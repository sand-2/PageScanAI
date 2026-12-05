package com.pagescan.ai.hardware

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID
import kotlin.concurrent.thread

class BluetoothSpp {
    companion object { val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB") }
    private var socket: BluetoothSocket? = null
    @Volatile private var listening = false

    fun pairedDevices(): List<BluetoothDevice> = BluetoothAdapter.getDefaultAdapter()?.bondedDevices?.toList().orEmpty()

    fun connect(device: BluetoothDevice, onState: (String) -> Unit, onLine: (String) -> Unit) {
        thread(name = "pagescan-spp-connect") {
            runCatching {
                BluetoothAdapter.getDefaultAdapter()?.cancelDiscovery()
                val connected = device.createRfcommSocketToServiceRecord(SPP_UUID)
                connected.connect()
                socket = connected
                listening = true
                onState("Conectado: ${device.name ?: device.address}")
                val reader = BufferedReader(InputStreamReader(connected.inputStream))
                while (listening) {
                    val line = reader.readLine() ?: break
                    onLine(line.trim())
                }
            }.onFailure { onState("Bluetooth: ${it.message ?: "conexión fallida"}") }
            if (listening) onState("Bluetooth desconectado")
            listening = false
        }
    }

    fun send(command: String) { runCatching { socket?.outputStream?.write("$command\n".toByteArray()) } }
    fun close() { listening = false; runCatching { socket?.close() }; socket = null }
}
