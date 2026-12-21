package org.jxconnect

import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.security.KeyFactory
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object Wire {
    const val MAX = 65536
    val aad = "JXConnect-v1".toByteArray()
    fun read(input: DataInputStream): JSONObject {
        val n = input.readInt()
        require(n in 1..MAX) { "Invalid frame size" }
        val bytes = ByteArray(n); input.readFully(bytes)
        return JSONObject(String(bytes, Charsets.UTF_8))
    }
    fun write(output: DataOutputStream, obj: JSONObject) {
        val bytes = obj.toString().toByteArray(Charsets.UTF_8)
        require(bytes.size in 1..MAX)
        output.writeInt(bytes.size); output.write(bytes); output.flush()
    }
    fun keyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    fun un64(text: String): ByteArray = Base64.getDecoder().decode(text)
    fun publicRaw(key: KeyPair): ByteArray {
        val encoded = key.public.encoded
        return encoded.copyOfRange(encoded.size - 65, encoded.size)
    }
    fun session(ours: KeyPair, server: ByteArray, client: ByteArray): Session {
        require(server.size == 65 && client.size == 65 && server[0] == 4.toByte() && client[0] == 4.toByte())
        val other = if (publicRaw(ours).contentEquals(server)) client else server
        val prefix = byteArrayOf(0x30,0x59,0x30,0x13,0x06,0x07,0x2a,0x86.toByte(),0x48,0xce.toByte(),0x3d,0x02,0x01,0x06,0x08,0x2a,0x86.toByte(),0x48,0xce.toByte(),0x3d,0x03,0x01,0x07,0x03,0x42,0x00)
        val publicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(prefix + other))
        val ka = KeyAgreement.getInstance("ECDH"); ka.init(ours.private); ka.doPhase(publicKey, true)
        val salt = MessageDigest.getInstance("SHA-256").digest(server + client)
        val prk = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(salt,"HmacSHA256")) }.doFinal(ka.generateSecret())
        val mac = Mac.getInstance("HmacSHA256"); mac.init(SecretKeySpec(prk,"HmacSHA256"))
        val block1 = mac.doFinal(aad + byteArrayOf(1))
        val block2 = mac.doFinal(block1 + aad + byteArrayOf(2))
        val okm = block1 + block2
        val number = ((okm[32].toLong() and 255) shl 24) or ((okm[33].toLong() and 255) shl 16) or ((okm[34].toLong() and 255) shl 8) or (okm[35].toLong() and 255)
        return Session(okm.copyOfRange(0,32), "%06d".format(number % 1000000))
    }
}
class Session(private val key: ByteArray, val code: String) {
    fun seal(type: String, name: String, text: String = "", id: String = UUID.randomUUID().toString()): JSONObject {
        require(type in setOf("message","ping","pong"))
        val packet = JSONObject().put("version",1).put("type",type).put("id",id).put("name",name).put("text",text)
        return sealPacket(packet)
    }
    fun sealPacket(packet: JSONObject): JSONObject {
        require(packet.getInt("version") == 1 && packet.getString("type") in setOf("message","ping","pong","notification"))
        val plain = packet.toString().toByteArray()
        val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key,"AES"), GCMParameterSpec(128,nonce)); cipher.updateAAD(Wire.aad)
        return JSONObject().put("type","sealed").put("nonce",Wire.b64(nonce)).put("ciphertext",Wire.b64(cipher.doFinal(plain)))
    }
    fun open(frame: JSONObject): JSONObject {
        require(frame.getString("type") == "sealed")
        val nonce = Wire.un64(frame.getString("nonce")); require(nonce.size == 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key,"AES"), GCMParameterSpec(128,nonce)); cipher.updateAAD(Wire.aad)
        val packet = JSONObject(String(cipher.doFinal(Wire.un64(frame.getString("ciphertext"))), Charsets.UTF_8))
        require(packet.getInt("version") == 1 && packet.getString("type") in setOf("message","ping","pong","notification"))
        return packet
    }
}
