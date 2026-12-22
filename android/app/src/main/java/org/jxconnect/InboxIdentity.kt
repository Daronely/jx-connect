package org.jxconnect

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.*
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.math.BigInteger
import java.security.*
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import javax.net.ssl.*

internal class InboxIdentity(context: Context, ip: String, localName: String) {
    val certificate: ByteArray
    val sockets: SSLServerSocketFactory

    init {
        val alias = "jx-inbox-root-v1"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val prefs = context.getSharedPreferences("inbox-public-identity", Context.MODE_PRIVATE)
        val factory = CertificateFactory.getInstance("X.509")
        val existing = prefs.getString("root", null)?.let {
            factory.generateCertificate(Base64.decode(it, Base64.DEFAULT).inputStream()) as X509Certificate
        }
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        val random = SecureRandom()
        val issuer = X500Name("CN=JX Connect local inbox")
        val root = if (existing != null && store.containsAlias(alias) && existing.notAfter.time > now + day) existing else {
            if (store.containsAlias(alias)) store.deleteEntry(alias)
            val generator = KeyPairGenerator.getInstance("EC", "AndroidKeyStore")
            generator.initialize(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_SHA256).build())
            val pair = generator.generateKeyPair()
            val builder = JcaX509v3CertificateBuilder(issuer, BigInteger(128, random), Date(now-day), Date(now+365*day), issuer, pair.public)
            builder.addExtension(Extension.basicConstraints, true, BasicConstraints(0))
            builder.addExtension(Extension.keyUsage, true, KeyUsage(KeyUsage.keyCertSign))
            val encoded = builder.build(JcaContentSignerBuilder("SHA256withECDSA").build(pair.private)).encoded
            prefs.edit().putString("root", Base64.encodeToString(encoded, Base64.NO_WRAP)).apply()
            factory.generateCertificate(encoded.inputStream()) as X509Certificate
        }
        certificate = root.encoded
        val leafKeys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val builder = JcaX509v3CertificateBuilder(issuer, BigInteger(128, random), Date(now-60000), Date(minOf(now+30*day, root.notAfter.time)), X500Name("CN=JX Connect"), leafKeys.public)
        builder.addExtension(Extension.subjectAlternativeName, false, GeneralNames(arrayOf(GeneralName(GeneralName.iPAddress, ip), GeneralName(GeneralName.dNSName, localName))))
        builder.addExtension(Extension.extendedKeyUsage, false, ExtendedKeyUsage(KeyPurposeId.id_kp_serverAuth))
        builder.addExtension(Extension.keyUsage, true, KeyUsage(KeyUsage.digitalSignature))
        val encoded = builder.build(JcaContentSignerBuilder("SHA256withECDSA").build(store.getKey(alias, null) as PrivateKey)).encoded
        val leaf = factory.generateCertificate(encoded.inputStream())
        val keys = KeyStore.getInstance("PKCS12").apply {
            load(null)
            setKeyEntry("inbox", leafKeys.private, charArrayOf(), arrayOf(leaf, root))
        }
        val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys, charArrayOf()) }
        sockets = SSLContext.getInstance("TLS").apply { init(managers.keyManagers, null, random) }.serverSocketFactory
    }
}
