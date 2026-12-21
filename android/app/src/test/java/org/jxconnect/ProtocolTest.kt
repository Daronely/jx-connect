package org.jxconnect

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.ByteArrayOutputStream

class ProtocolTest {
    @Test fun frameRoundTripAndSizeLimit() {
        val bytes = ByteArrayOutputStream()
        Wire.write(DataOutputStream(bytes), org.json.JSONObject().put("type", "ready"))
        assertEquals("ready", Wire.read(DataInputStream(ByteArrayInputStream(bytes.toByteArray()))).getString("type"))
        val oversized = ByteArrayOutputStream().also { DataOutputStream(it).writeInt(Wire.MAX + 1) }
        try { Wire.read(DataInputStream(ByteArrayInputStream(oversized.toByteArray()))); fail("Expected size rejection") } catch (_: IllegalArgumentException) { }
    }
    @Test fun bothPeersDeriveSameKeyAndCode() {
        val android = Wire.keyPair(); val iphone = Wire.keyPair()
        val server = Wire.publicRaw(android); val client = Wire.publicRaw(iphone)
        val a = Wire.session(android, server, client)
        val b = Wire.session(iphone, server, client)
        assertEquals(a.code, b.code)
        val frame = a.seal("message", "Android", "hello")
        assertEquals("hello", b.open(frame).getString("text"))
    }
    @Test fun tamperingFailsAuthentication() {
        val a = Wire.keyPair(); val b = Wire.keyPair()
        val sender = Wire.session(a, Wire.publicRaw(a), Wire.publicRaw(b))
        val receiver = Wire.session(b, Wire.publicRaw(a), Wire.publicRaw(b))
        val frame = sender.seal("message", "Android", "secret")
        val bytes = Wire.un64(frame.getString("ciphertext")); bytes[0] = (bytes[0].toInt() xor 1).toByte()
        frame.put("ciphertext", Wire.b64(bytes))
        try { receiver.open(frame); fail("Expected authentication failure") } catch (_: javax.crypto.AEADBadTagException) { }
    }
}
