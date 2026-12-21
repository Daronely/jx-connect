package org.jxconnect

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import java.net.Inet4Address
import kotlin.concurrent.thread

class InboxActivity : ComponentActivity() {
    private var host by mutableStateOf<InboxHost?>(null)
    private var status by mutableStateOf("هر دو گوشی را به یک وای‌فای وصل کن.")
    private var busy by mutableStateOf(false)
    private val requestSms = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) startInbox() else status = "اجازهٔ خواندن SMS داده نشد. مجوز پیامک را در تنظیمات برنامه بررسی کن."
    }
    private val saveCert = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pkix-cert")) { uri ->
        if (uri != null) host?.let { active ->
            runCatching { requireNotNull(contentResolver.openOutputStream(uri)).use { it.write(active.certificate) } }
                .onFailure { status = "ذخیرهٔ گواهی انجام نشد." }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("صندوق پیامک", style = MaterialTheme.typography.headlineLarge)
                        Text(status)
                        val active = host
                        if (active == null) {
                            Button(enabled = !busy, onClick = {
                                if (checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) startInbox()
                                else requestSms.launch(Manifest.permission.READ_SMS)
                            }) { Text("نمایش پیامک‌ها در آیفون") }
                        } else {
                            Button(onClick = { saveCert.launch("JX-Connect.cer") }) { Text("ذخیرهٔ گواهی این اتصال") }
                            var install by remember(active) { mutableStateOf(true) }
                            Text(if (install) "۱. گواهی را با دوربین آیفون اسکن کن" else "۲. صندوق را با دوربین آیفون باز کن")
                            val url = if (install) active.certificateLink else active.link
                            val qr = remember(url) {
                                val m = MultiFormatWriter().encode(url, BarcodeFormat.QR_CODE, 400, 400)
                                val pixels = IntArray(400 * 400) { if (m[it % 400, it / 400]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
                                Bitmap.createBitmap(pixels,400,400,Bitmap.Config.ARGB_8888).asImageBitmap()
                            }
                            Image(qr, "نشانی خصوصی صندوق پیامک", Modifier.size(260.dp))
                            if (install) Text("اثر انگشت SHA-256 گواهی را پیش از اعتماد روی آیفون مقایسه کن:\n" + active.fingerprint)
                            OutlinedButton(onClick = { install = !install }) { Text(if (install) "گواهی نصب شده؛ نمایش QR صندوق" else "نمایش QR گواهی") }
                            Button(onClick = { active.stop(); host = null; status = "اشتراک پایان یافت." }) { Text("قطع دسترسی") }
                        }
                    }
                }
            }
        }
    }

    private fun startInbox() {
        if (busy || host != null) return
        busy = true
        thread {
            val result = runCatching {
                val networks = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val wifi = networks.allNetworks.first { networks.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
                val ip = networks.getLinkProperties(wifi)?.linkAddresses?.map { it.address }?.filterIsInstance<Inet4Address>()?.firstOrNull()?.hostAddress ?: error("Wi-Fi IPv4 unavailable")
                InboxHost(applicationContext, ip).also { it.open() }
            }
            runOnUiThread {
                busy = false
                if (isDestroyed || isFinishing) result.getOrNull()?.stop()
                else result.onSuccess {
                    host = it
                    status = "بار اول گواهی را نصب کن. برای اتصال‌های بعدی مستقیم QR صندوق را باز کن."
                }.onFailure { status = "شروع اتصال ممکن نشد. اتصال وای‌فای را بررسی کن." }
            }
        }
    }

    override fun onDestroy() { host?.stop(); super.onDestroy() }
}
