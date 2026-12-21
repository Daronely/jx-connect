package org.jxconnect

import android.content.Context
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

    private val bootstrap = object : NanoHTTPD(ip, 0) {
        override fun serve(request: IHTTPSession): Response {
            if (request.method != Method.GET || request.uri != "/jx.cer")
                return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "")
            return newFixedLengthResponse(Response.Status.OK, "application/x-x509-ca-cert",
                certificate.inputStream(), certificate.size.toLong())
        }
    }
    val certificateLink get() = "http://$ip:${bootstrap.listeningPort}/jx.cer"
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

    override fun stop() {
        bootstrap.stop()
        super.stop()
    }

    override fun serve(request: IHTTPSession): Response {
        val webClient = request.headers["origin"] == "https://jx3.ir" && request.uri == "/inbox"
        val response = when {
            webClient && request.method == Method.OPTIONS ->
                newFixedLengthResponse(Response.Status.NO_CONTENT, "text/plain", "")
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
            response.addHeader("Access-Control-Allow-Origin", "https://jx3.ir")
            response.addHeader("Access-Control-Allow-Methods", "GET, OPTIONS")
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
