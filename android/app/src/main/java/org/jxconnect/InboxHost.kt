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

class InboxHost(private val context: Context, val ip: String) : NanoHTTPD(ip, 48761) {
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
        if (!enabled) compose = false
    }

    private val devices = context.getSharedPreferences("trustedPhone", Context.MODE_PRIVATE)
    @Volatile private var resumed: String? = null
    @Volatile var contacts = false
    @Volatile var compose = false
    @Volatile var enrolling = false
    private var challenge = ""
    private var expires = 0L
    fun remembered() = devices.contains("public")
    @Synchronized fun revoke() {
        devices.edit().clear().apply()
        resumed = null
        challenge = ""
        enrolling = false
    }
    private fun random() = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })
    private fun publicKey(value: String) = java.security.KeyFactory.getInstance("RSA")
        .generatePublic(java.security.spec.X509EncodedKeySpec(Base64.getDecoder().decode(value)))
    private fun json(data: Any) = newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", data.toString())
    private fun denied() = newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "")
    private fun authorized(request: IHTTPSession, key: String?) = key != null &&
        MessageDigest.isEqual(request.headers["authorization"].orEmpty().toByteArray(), "Bearer $key".toByteArray())
    private fun readBody(request: IHTTPSession): JSONObject {
        val size = request.headers["content-length"]?.toIntOrNull() ?: 0
        if (size !in 1..4096 || request.headers.containsKey("transfer-encoding")) error("size")
        val bytes = ByteArray(size)
        DataInputStream(request.inputStream).readFully(bytes)
        return JSONObject(String(bytes, Charsets.UTF_8))
    }

    @Synchronized private fun pairing(path: String, data: JSONObject, qr: Boolean): Response {
        if (stopped) return denied()
        if (path == "/remember") {
            if (!qr || !enrolling) return denied()
            val key = data.getString("key")
            if ((publicKey(key) as java.security.interfaces.RSAPublicKey).modulus.bitLength() != 2048) return denied()
            revoke()
            devices.edit().putString("public", key).apply()
            return result("saved")
        }
        val key = devices.getString("public", null) ?: return denied()
        if (path == "/challenge") {
            challenge = "JX-connect-v1:$ip:$listeningPort:" + random()
            expires = SystemClock.elapsedRealtime() + 30000
            return json(JSONObject().put("challenge", challenge))
        }
        val value = challenge
        challenge = ""
        if (value.isEmpty() || SystemClock.elapsedRealtime() >= expires) return denied()
        val signature = java.security.Signature.getInstance("SHA256withRSA")
        signature.initVerify(publicKey(key))
        signature.update(value.toByteArray())
        if (!signature.verify(Base64.getDecoder().decode(data.getString("signature")))) return denied()
        resumed = random()
        return json(JSONObject().put("key", resumed))
    }

    private fun canReadContacts() = contacts && context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    private fun page(request: IHTTPSession, phone: Boolean): JSONArray {
        val before = request.parameters["before"]?.firstOrNull()?.toLong() ?: Long.MAX_VALUE
        val rows = JSONArray()
        val uri = if (phone) android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI else Telephony.Sms.CONTENT_URI
        val columns = if (phone) arrayOf("_id","display_name","data1") else arrayOf("_id","address","date","body","type")
        val where = if (phone) "_id < ?" else "_id < ? AND type IN (1,2)"
        context.contentResolver.query(uri, columns, where, arrayOf(before.toString()), "_id DESC")!!.use {
            while (rows.length() < 200 && it.moveToNext()) {
                val row = JSONObject().put("id", it.getString(0))
                if (phone) row.put("name", it.getString(1).orEmpty()).put("number", it.getString(2).orEmpty())
                else row.put("sender", it.getString(1).orEmpty()).put("date", it.getLong(2))
                    .put("body", it.getString(3).orEmpty()).put("sent", it.getInt(4) == 2)
                rows.put(row)
            }
        }
        return rows
    }

    private fun result(status: String) = newFixedLengthResponse(Response.Status.OK, "application/json",
        JSONObject().put("status", status).toString())

    @Synchronized private fun submit(id: String, sender: String, text: String, nonce: String, fresh: Boolean, request: IHTTPSession): Response {
        if (!authorized(request, secret) && !authorized(request, resumed)) return denied()
        if (stopped || !repliesEnabled()) return result("disabled")
        if (!sender.matches(Regex("[+]?[0-9]{8,15}")) || text.isBlank() || text.length > 420 ||
            !nonce.matches(Regex("[a-f0-9]{32}"))) return result("invalid")
        if (fresh) {
            if (!compose) return result("disabled")
        } else {
            if (id.toLongOrNull() == null) return result("invalid")
            context.contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI, arrayOf("address"), "_id = ?", arrayOf(id), null).use {
                if (it == null || !it.moveToFirst() || it.getString(0) != sender) return result("invalid")
            }
        }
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
        val path = request.uri
        val webClient = request.headers["origin"] == "https://jx3.ir" &&
            path in setOf("/inbox", "/history", "/contacts", "/reply", "/send", "/remember", "/challenge", "/resume")
        val qr = authorized(request, secret)
        val response = try {
            when {
                webClient && request.method == Method.OPTIONS ->
                    newFixedLengthResponse(Response.Status.NO_CONTENT, "text/plain", "")
                request.method == Method.GET && path == "/" -> newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page)
                webClient && request.method == Method.POST && path in setOf("/remember","/challenge","/resume") ->
                    pairing(path, readBody(request), qr)
                !qr && !authorized(request, resumed) -> denied()
                webClient && request.method == Method.POST && path in setOf("/reply","/send") -> {
                    val data = readBody(request)
                    submit(data.optString("id"), data.getString("sender"), data.getString("text"),
                        data.getString("nonce"), path == "/send", request)
                }
                request.method != Method.GET -> denied()
                path == "/inbox" -> json(inbox())
                webClient && path == "/history" -> json(page(request, false))
                webClient && path == "/contacts" && canReadContacts() -> json(page(request, true))
                else -> denied()
            }
        } catch (_: Exception) {
            newFixedLengthResponse(Response.Status.SERVICE_UNAVAILABLE, "text/plain", "")
        }
        if (webClient) {
            response.addHeader("X-JX-Reply", if (repliesEnabled()) "enabled" else "disabled")
            if (qr || authorized(request, resumed)) {
                response.addHeader("X-JX-Device", java.net.URLEncoder.encode(android.os.Build.MODEL, "UTF-8"))
                response.addHeader("X-JX-Options", "history," + (if (compose && repliesEnabled()) "send," else "") +
                    (if (canReadContacts()) "contacts," else "") + (if (qr && enrolling) "remember" else ""))
            }
            response.addHeader("Access-Control-Expose-Headers", "X-JX-Reply, X-JX-Options, X-JX-Device")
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
