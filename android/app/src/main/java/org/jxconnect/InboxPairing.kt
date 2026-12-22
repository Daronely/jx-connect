package org.jxconnect

import android.content.SharedPreferences
import android.os.SystemClock
import java.security.*
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import org.json.JSONObject

/** A single remembered browser. Android stores only its verification key. */
internal class InboxPairing(private val prefs: SharedPreferences) {
    private val challenges = linkedMapOf<String, Long>()
    private var pending: String? = null
    private var deadline = 0L
    private var saved = prefs.getString("browser", null)
    private fun token() = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })
    private fun decode(key: String) = KeyFactory.getInstance("RSA")
        .generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(key))) as RSAPublicKey

    @Synchronized fun remembered() = saved != null
    @Synchronized fun code(): String? {
        if (SystemClock.elapsedRealtime() >= deadline) pending = null
        return pending?.let { key ->
            MessageDigest.getInstance("SHA-256").digest(Base64.getDecoder().decode(key))
                .take(4).joinToString("") { "%02x".format(it) }
        }
    }
    @Synchronized fun approve(displayed: String): Boolean {
        if (code() != displayed) return false
        if (!prefs.edit().putString("browser", pending).commit()) return false
        saved = pending
        pending = null
        challenges.clear()
        return true
    }
    @Synchronized fun forget() {
        saved = null
        pending = null
        challenges.clear()
        prefs.edit().remove("browser").apply()
    }
    @Synchronized fun offer(key: String): String {
        if (key == saved) return "saved"
        if (saved != null) return "occupied"
        require(key.length <= 420 && decode(key).modulus.bitLength() == 2048)
        pending = key
        deadline = SystemClock.elapsedRealtime() + 120000
        return "pending"
    }
    @Synchronized fun challenge(authority: String): JSONObject {
        val now = SystemClock.elapsedRealtime()
        if (challenges.size >= 16) challenges.remove(challenges.keys.first())
        val value = "JX-Connect/v1|$authority|" + token()
        challenges[value] = now + 30000
        return JSONObject().put("challenge", value)
    }
    @Synchronized fun verify(data: JSONObject, authority: String): Boolean {
        val key = saved ?: return false
        val value = data.getString("challenge")
        val end = challenges.remove(value) ?: return false
        if (SystemClock.elapsedRealtime() >= end || !value.startsWith("JX-Connect/v1|$authority|")) return false
        return Signature.getInstance("SHA256withRSA").run {
            initVerify(decode(key))
            update(value.toByteArray())
            verify(Base64.getDecoder().decode(data.getString("signature")))
        }
    }
}
