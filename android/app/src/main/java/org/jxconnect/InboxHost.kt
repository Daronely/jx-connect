package org.jxconnect

import android.content.Context
import android.Manifest
import android.content.pm.PackageManager
import android.telephony.SmsManager
import android.os.SystemClock
import java.io.DataInputStream
import java.util.UUID
import android.provider.Telephony
import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

class InboxHost(private val context: Context, val ip: String) : NanoHTTPD(ip, 0) {
    private val secret = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })
    val link get() = "https://$ip:$listeningPort/#$secret"
    val certificate: ByteArray
    private val page = context.assets.open("inbox.html").bufferedReader().use { it.readText() }

    init {
        val identity = InboxIdentity(context, ip)
        certificate = identity.certificate
        makeSecure(identity.sockets, arrayOf("TLSv1.2"))
    }

    val webLink get() = "https://jx3.ir/connect/#" + link
    private val profile by lazy {
        val rootId = UUID.nameUUIDFromBytes(certificate)
        val data = Base64.getEncoder().encodeToString(certificate)
        """<?xml version="1.0" encoding="UTF-8"?>
        <plist version="1.0"><dict>
        <key>PayloadType</key><string>Configuration</string>
        <key>PayloadVersion</key><integer>1</integer>
        <key>PayloadUUID</key><string>${UUID.randomUUID()}</string>
        <key>PayloadIdentifier</key><string>org.jxconnect.profile.$rootId</string>
        <key>PayloadDisplayName</key><string>JX Connect Wi-Fi</string>
        <key>PayloadContent</key><array><dict>
        <key>PayloadType</key><string>com.apple.security.root</string>
        <key>PayloadVersion</key><integer>1</integer>
        <key>PayloadUUID</key><string>$rootId</string>
        <key>PayloadIdentifier</key><string>org.jxconnect.root.$rootId</string>
        <key>PayloadDisplayName</key><string>JX Connect local inbox</string>
        <key>PayloadCertificateFileName</key><string>JX-Connect.cer</string>
        <key>PayloadContent</key><data>$data</data>
        </dict></array></dict></plist>""".toByteArray()
    }

    private val bootstrap = object : NanoHTTPD(ip, 0) {
        override fun serve(request: IHTTPSession): Response {
            if (request.method == Method.GET && request.uri == "/check") {
                val html = """<!doctype html><html lang="fa" dir="rtl"><meta charset="utf-8">
                    <meta name="viewport" content="width=device-width,initial-scale=1">
                    <style>body{font:18px/1.9 system-ui;margin:2em auto;max-width:28em;padding:1em;color:#142c42}a{display:block;color:white;background:#0963cc;border-radius:20px;text-align:center;padding:12px}</style>
                    <h2>آیفون به اندروید وصل است</h2>
                    <p>اگر گواهی همین گوشی را از قبل فعال کرده‌ای، QR دوم را با دوربین آیفون باز کن.</p>
                    <p>برای نصب اول، بعد از دانلود، اثر انگشت گواهی را با صفحهٔ اندروید مقایسه کن.</p>
                    <a href="/jx.mobileconfig">دانلود پروفایل گواهی</a>
                    <p>در Settings ← General ← About ← Certificate Trust Settings اعتماد به گواهی JX را فعال کن.</p></html>"""
                return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html).apply {
                    addHeader("Cache-Control", "no-store")
                }
            }
            if (request.method == Method.GET && request.uri == "/jx.mobileconfig") {
                return newFixedLengthResponse(Response.Status.OK, "application/x-apple-aspen-config",
                    profile.inputStream(), profile.size.toLong()).apply {
                    addHeader("Cache-Control", "no-store")
                    addHeader("Content-Disposition", "attachment; filename=JX.mobileconfig")
                }
            }
            if (request.method != Method.GET || request.uri != "/jx.cer")
                return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "")
            return newFixedLengthResponse(Response.Status.OK, "application/x-x509-ca-cert",
                certificate.inputStream(), certificate.size.toLong())
        }
    }
    val checkLink get() = "http://$ip:${bootstrap.listeningPort}/check"
    val certificateLink get() = "http://$ip:${bootstrap.listeningPort}/jx.mobileconfig"
    val fingerprint get() = MessageDigest.getInstance("SHA-256").digest(certificate)
        .joinToString(":") { "%02X".format(it) }

    fun open() {
        try {
            start(5000, true)
            bootstrap.start(5000, true)
        } catch (error: Exception) {
            stop()
            throw error
        }
    }

    @Volatile private var enabled = false
    private var stopped = false
    private val requests = mutableSetOf<String>()
    private var lastAttempt = -10000L
    fun repliesEnabled() = enabled && context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    @Synchronized fun allowReplies(value: Boolean) {
        enabled = value && !stopped
    }

    private fun reply(request: IHTTPSession): Response {
        val size = request.headers["content-length"]?.toIntOrNull() ?: 0
        if (size !in 1..4096 || request.headers.containsKey("transfer-encoding")) return result("invalid")
        val bytes = ByteArray(size)
        DataInputStream(request.inputStream).readFully(bytes)
        val data = JSONObject(String(bytes, Charsets.UTF_8))
        return submit(data.getString("id"), data.getString("sender"), data.getString("text"), data.getString("nonce"))
    }

    private fun result(status: String) = newFixedLengthResponse(Response.Status.OK, "application/json",
        JSONObject().put("status", status).toString())

    @Synchronized private fun submit(id: String, sender: String, text: String, nonce: String): Response {
        if (stopped || !repliesEnabled()) return result("disabled")
        if (!sender.matches(Regex("[+]?[0-9]{8,15}")) || text.isBlank() || text.length > 420 ||
            !nonce.matches(Regex("[a-f0-9]{32}"))) return result("invalid")
        val incoming = inbox()
        if ((0 until incoming.length()).none {
                val row = incoming.getJSONObject(it)
                row.getString("id") == id && row.getString("sender") == sender
            }) return result("invalid")
        val now = SystemClock.elapsedRealtime()
        if (now - lastAttempt < 5000 || requests.size >= 100) return result("limited")
        if (!requests.add(nonce)) return result("duplicate")
        lastAttempt = now
        return try {
            val sms = SmsManager.getDefault()
            val parts = sms.divideMessage(text)
            if (parts.size == 1) sms.sendTextMessage(sender, null, text, null, null)
            else sms.sendMultipartTextMessage(sender, null, parts, null, null)
            result("submitted")
        } catch (_: RuntimeException) {
            result("failed")
        }
    }

    override fun stop() {
        synchronized(this) {
            stopped = true
            enabled = false
        }
        bootstrap.stop()
        super.stop()
    }

    override fun serve(request: IHTTPSession): Response {
        val webClient = request.headers["origin"] == "https://jx3.ir" && request.uri in setOf("/inbox", "/reply")
        val response = when {
            webClient && request.method == Method.OPTIONS ->
                newFixedLengthResponse(Response.Status.NO_CONTENT, "text/plain", "")
            webClient && request.uri == "/reply" && request.method == Method.POST &&
                MessageDigest.isEqual(request.headers["authorization"].orEmpty().toByteArray(), "Bearer $secret".toByteArray()) ->
                try { reply(request) } catch (_: Exception) { result("invalid") }
            request.method != Method.GET -> newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, "text/plain", "")
            request.uri == "/" -> newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page)
            request.uri != "/inbox" -> newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "")
            !MessageDigest.isEqual(request.headers["authorization"].orEmpty().toByteArray(), "Bearer $secret".toByteArray()) ->
                newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "")
            else -> try {
                newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", inbox().toString())
            } catch (_: RuntimeException) {
                newFixedLengthResponse(Response.Status.SERVICE_UNAVAILABLE, "text/plain", "")
            }
        }
        if (webClient) {
            response.addHeader("X-JX-Reply", if (repliesEnabled()) "enabled" else "disabled")
            response.addHeader("Access-Control-Expose-Headers", "X-JX-Reply")
            response.addHeader("Access-Control-Allow-Origin", "https://jx3.ir")
            response.addHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
            response.addHeader("Access-Control-Allow-Headers", "Authorization")
            response.addHeader("Access-Control-Allow-Private-Network", "true")
            response.addHeader("Access-Control-Max-Age", "300")
        }
        response.addHeader("Vary", "Origin")
        response.addHeader("Cache-Control", "no-store")
        response.addHeader("X-Frame-Options", "DENY")
        response.addHeader("X-Content-Type-Options", "nosniff")
        response.addHeader("Referrer-Policy", "no-referrer")
        return response
    }

    private fun inbox(): JSONArray {
        val rows = JSONArray()
        val uri = Telephony.Sms.Inbox.CONTENT_URI
        val cursor = context.contentResolver.query(uri, arrayOf("address","date","body","_id"), null, null, "date DESC, _id DESC") ?: error("SMS provider unavailable")
        cursor.use {
            while (rows.length() < 50 && it.moveToNext()) {
                rows.put(JSONObject().put("id", it.getString(3)).put("sender", it.getString(0).orEmpty()).put("date", it.getLong(1)).put("body", it.getString(2).orEmpty()))
            }
        }
        return rows
    }
}
