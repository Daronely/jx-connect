package org.jxconnect

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.content.Intent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color as UiColor
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.NetworkInterface
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    private var server: ServerSocket? = null
    private var socket: Socket? = null
    private var output: DataOutputStream? = null
    private var session: Session? = null
    private var confirmLatch = CountDownLatch(1)
    private var remoteReady = false
    private var localReady = false
    private var state by mutableStateOf("Idle")
    private var code by mutableStateOf("")
    private var qr by mutableStateOf<Bitmap?>(null)
    private var log = mutableStateListOf<String>()
    private var draft by mutableStateOf("")
    private var deviceName by mutableStateOf(android.os.Build.MODEL ?: "Android")
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); ForwardingListener.onEvent = { category, source, title, body -> sendNotification(category, source, title, body) }; setContent { Screen() } }
    private fun address(): String? = NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }.firstOrNull { !it.isLoopbackAddress && it is java.net.Inet4Address && it.isSiteLocalAddress }?.hostAddress
    private fun start() {
        stop(); log.clear(); code = ""; remoteReady = false; localReady = false; confirmLatch = CountDownLatch(1)
        val host = address() ?: run { state = "Connect to Wi-Fi first"; return }
        val pair = Wire.keyPair()
        try {
            server = ServerSocket(0)
            val payload = JSONObject().put("version",1).put("host",host).put("port",server!!.localPort).put("publicKey",Wire.b64(Wire.publicRaw(pair))).put("name",deviceName).toString()
            val matrix = MultiFormatWriter().encode(payload,BarcodeFormat.QR_CODE,512,512)
            qr = Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888).also { bitmap -> for (x in 0 until 512) for (y in 0 until 512) bitmap.setPixel(x,y,if (matrix[x,y]) Color.BLACK else Color.WHITE) }
            state = "Waiting for iPhone at $host"
            thread { try {
                val peer = server!!.accept(); socket = peer; peer.soTimeout = 30000
                val input = DataInputStream(peer.getInputStream()); output = DataOutputStream(peer.getOutputStream())
                val hello = Wire.read(input); require(hello.getString("type") == "hello" && hello.getInt("version") == 1)
                val clientKey = Wire.un64(hello.getString("publicKey"))
                session = Wire.session(pair,Wire.publicRaw(pair),clientKey)
                code = session!!.code; state = "Compare code on both devices"
                confirmLatch.await(); if (peer.isClosed) return@thread
                Wire.write(output!!, JSONObject().put("type","ready")); localReady = true
                while (!peer.isClosed) {
                    val frame = Wire.read(input)
                    if (!remoteReady) { require(frame.getString("type") == "ready"); remoteReady = true; state = "Connected"; peer.soTimeout = 0; continue }
                    val packet = session!!.open(frame)
                    when (packet.getString("type")) {
                        "message" -> log.add("iPhone: ${packet.getString("text")}")
                        "ping" -> send("pong", "", packet.getString("id"))
                        "pong" -> log.add("Ping reply received")
                    }
                }
            } catch (e: Exception) { state = "Disconnected: ${e.message ?: "connection closed"}" } finally { closeConnection() } }
        } catch (e: Exception) { state = "Start failed: ${e.message}" }
    }
    private fun send(type: String, text: String = "", id: String? = null) {
        if (!localReady || !remoteReady) return
        try { synchronized(this) { Wire.write(output!!, if (id == null) session!!.seal(type,deviceName,text) else session!!.seal(type,deviceName,text,id)) }; if (type == "message") log.add("You: $text") } catch (e: Exception) { state = "Send failed: ${e.message}"; closeConnection() }
    }
    private fun sendNotification(category: String, source: String, title: String, body: String) {
        if (!localReady || !remoteReady) return
        try {
            val packet = JSONObject().put("version", 1).put("type", "notification").put("id", java.util.UUID.randomUUID().toString()).put("name", deviceName).put("category", category).put("source", source).put("title", title).put("text", body)
            synchronized(this) { Wire.write(output!!, session!!.sealPacket(packet)) }
            log.add("Forwarded $category: $title")
        } catch (e: Exception) { state = "Forwarding failed: ${e.message}"; closeConnection() }
    }
    private fun closeConnection() { try { socket?.close() } catch (_: Exception) {}; socket = null; output = null; session = null; localReady = false; remoteReady = false }
    private fun stop() { confirmLatch.countDown(); closeConnection(); try { server?.close() } catch (_: Exception) {}; server = null; qr = null; state = "Idle" }
    override fun onDestroy() { ForwardingListener.onEvent = null; stop(); super.onDestroy() }
    @Composable private fun Screen() {
        MaterialTheme(colorScheme = darkColorScheme(primary = UiColor(0xFF81E6D9), surface = UiColor(0xFF17212B), background = UiColor(0xFF0B1118))) {
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("JX Connect", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
                Text("Android ↔ iPhone · Local Wi-Fi", style = MaterialTheme.typography.bodyMedium)
                Card(shape = RoundedCornerShape(20.dp)) { Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("THIS DEVICE", style = MaterialTheme.typography.labelMedium)
                    OutlinedTextField(deviceName,{ deviceName = it.take(128) },label={ Text("Device name") }, singleLine=true, modifier=Modifier.fillMaxWidth())
                    Text(state)
                    Text("Calls and messages: Android notification access required", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick={ startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Grant notification access") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button(onClick={ start() }) { Text("Start pairing") }; OutlinedButton(onClick={ stop() }) { Text("Disconnect") } }
                } }
                qr?.let { bitmap -> Card(shape=RoundedCornerShape(20.dp)) { Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment=Alignment.CenterHorizontally) { Text("Scan with iPhone"); Image(bitmap.asImageBitmap(),null,Modifier.size(220.dp)); Text("Keep this code private") } } }
                if (code.isNotEmpty() && !localReady) Card { Column(Modifier.fillMaxWidth().padding(16.dp)) { Text("Compare on both devices",style=MaterialTheme.typography.titleMedium); Text(code,style=MaterialTheme.typography.headlineMedium); Button(onClick={ confirmLatch.countDown() }) { Text("Codes match") } } }
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { Button(enabled=localReady && remoteReady,onClick={send("ping")}) { Text("Ping") }; Text(if (localReady && remoteReady) "Encrypted session active" else "Awaiting connection",modifier=Modifier.align(Alignment.CenterVertically)) }
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { OutlinedTextField(draft,{draft=it.take(4096)},label={Text("Test message")},modifier=Modifier.weight(1f)); Button(enabled=localReady && remoteReady && draft.isNotBlank(),onClick={send("message",draft);draft=""},modifier=Modifier.align(Alignment.CenterVertically)) { Text("Send") } }
                LazyColumn { items(log.toList()) { Text(it,Modifier.padding(vertical=4.dp)) } }
            }
        }
    }
}
