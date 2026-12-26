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

class InboxHost(private val context: Context, val ip: String) : NanoHTTPD(ip, 43871) {
    private val prefs = context.getSharedPreferences("trusted-v1", Context.MODE_PRIVATE)
    private val pairing = InboxPairing(prefs)
    val localName = prefs.getString("name", null) ?: ("jx-" + UUID.randomUUID().toString().take(12) + ".local").also {
        prefs.edit().putString("name", it).apply()
    }
    private val pc=InboxPairing(context.getSharedPreferences("desktop-v1",Context.MODE_PRIVATE))
    @Volatile private var windowEnd=0L
    @Volatile private var pcSecret:String?=null
    private var attempts=0
    @Synchronized fun usbInvitation() = !stopped && hasBrowser() &&
        (hasDesktop() || windowEnd > SystemClock.elapsedRealtime())

    // Ephemeral SDP rendezvous only. Media never enters the HTTPS server.
    private var offerId = ""
    private var offerSdp = ""
    private var answerSdp = ""
    private var offerUntil = 0L

    private fun clearOffer() {
        offerId = ""
        offerSdp = ""
        answerSdp = ""
        offerUntil = 0L
    }

    @Synchronized private fun screenLink(request: IHTTPSession, desktop: Boolean): Response {
        if (stopped || pcSecret == null || !verified) return result("off")
        val data = body(request)
        val id = data.optString("id")
        val now = SystemClock.elapsedRealtime()
        if (now >= offerUntil) clearOffer()
        when (data.optString("action")) {
            "offer" -> {
                if (!desktop || !id.matches(Regex("[a-f0-9]{32}"))) return denied()
                val sdp = data.optString("sdp")
                if (!sdp.startsWith("v=0") || sdp.length > 48000) return denied()
                offerSdp = sdp
                offerId = id
                answerSdp = ""
                offerUntil = now + 30000
            }
            "answer" -> {
                if (desktop || id.isEmpty() || id != offerId || answerSdp.isNotEmpty()) return denied()
                val sdp = data.optString("sdp")
                if (!sdp.startsWith("v=0") || sdp.length > 48000) return denied()
                answerSdp = sdp
            }
            "end" -> if (id == offerId) clearOffer()
            "poll" -> if (desktop && id == offerId && id.isNotEmpty()) offerUntil = now + 30000
            else -> return denied()
        }
        if (offerId.isEmpty()) return result("idle")
        val out = JSONObject().put("id",offerId).put("status",if(answerSdp.isEmpty()) "waiting" else "connected")
        if (desktop && answerSdp.isNotEmpty() && id == offerId && !data.optBoolean("linked")) out.put("sdp",answerSdp)
        if (!desktop && answerSdp.isEmpty() && id != offerId) out.put("sdp",offerSdp)
        return json(out)
    }

    fun hasDesktop()=pc.remembered()
    fun desktopCode()=if(windowEnd>SystemClock.elapsedRealtime())pc.code() else null
    @Synchronized fun inviteDesktop(){
        if(!stopped&&hasBrowser()&&!hasDesktop()){
            windowEnd=SystemClock.elapsedRealtime()+120000
            attempts=0
        }
    }
    @Synchronized fun forgetDesktop(){
        clearOffer();windowEnd=0;pcSecret=null;pc.forget()
    }
    @Synchronized fun approveDesktop(code:String):Boolean{
        if(desktopCode()!=code||stopped||!hasBrowser()||!pc.approve(code))return false
        windowEnd=0
        return true
    }
    @Synchronized private fun offerDesktop(request:IHTTPSession):Response {
        if(stopped||!hasBrowser()||pc.remembered()||SystemClock.elapsedRealtime()>=windowEnd||attempts++>=6)return denied()
        val key=body(request).getString("key")
        return json(JSONObject().put("status",pc.offer(key)).put("name",localName))
    }
    @Synchronized private fun resumeDesktop(request:IHTTPSession,authority:String):Response{
        if(stopped||!hasBrowser()||!pc.verify(body(request),authority))return denied()
        if(!verified){
            allowContacts(prefs.getBoolean("contacts",false))
            allowReplies(prefs.getBoolean("send",false))
            galleryAllowed=prefs.getBoolean("media",false)
        }
        val token=pcSecret?:Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })
        pcSecret=token
        return json(JSONObject().put("key",token))
    }
    fun hasBrowser() = pairing.remembered()
    fun pendingCode() = pairing.code()
    interface CompanionActions {
        fun file(id:String):java.io.InputStream?
        fun handle(route:String, data:JSONObject):JSONObject
        fun close()
    }
    @Volatile var actions:CompanionActions?=null
    @Volatile private var verified=false
    fun approvedSession() = (verified||pcSecret!=null) && !stopped
    fun approve(code:String):Boolean {
        if(!pairing.approve(code))return false
        verified=true
        persistAccess()
        return true
    }
    fun persistAccess(){
        if(!hasBrowser())return
        prefs.edit().putBoolean("contacts",contactsAllowed).putBoolean("send",enabled)
            .putBoolean("media",galleryAllowed).apply()
    }
    @Synchronized private fun resumeVerified():Response {
        if(stopped)return denied()
        if(!verified){
            allowContacts(prefs.getBoolean("contacts",false))
            allowReplies(prefs.getBoolean("send",false))
            galleryAllowed=prefs.getBoolean("media",false)
        }
        verified=true
        return json(JSONObject().put("key",secret))
    }
    @Synchronized fun revoke() { stop(); forgetDesktop(); pairing.forget(); prefs.edit().remove("edit").remove("storage").remove("touch").remove("clip").remove("contacts").remove("send").remove("media").apply() }
    @Volatile private var lastRead = -60000L
    fun connected() = SystemClock.elapsedRealtime() - lastRead < 16000
    @Volatile private var contactsAllowed = false
    fun contactsEnabled() = contactsAllowed && context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    fun allowContacts(value: Boolean) { contactsAllowed = value; if(!value) portraits.clear() }

    private val secret = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })
    val link get() = "https://$ip:$listeningPort/#$secret"
    val certificate: ByteArray
    private val page = context.assets.open("inbox.html").bufferedReader().use { it.readText() }

    init {
        val identity = InboxIdentity(context, ip, localName)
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
                    <p id="health">در حال بررسی گواهی…</p>
                    <script>
                    async function check() {
                      const label = document.getElementById("health");
                      try {
                        const reply = await fetch("https://$ip:43871/ping", {cache:"no-store",credentials:"omit",redirect:"error"});
                        if ((await reply.json()).status !== "pong") throw Error();
                        label.textContent = "گواهی معتبر است و اندروید پاسخ داد. نیازی به نصب گواهی نیست.";
                      } catch { label.textContent = "ارتباط امن تأیید نشد. شبکه و اعتماد به گواهی را بررسی کن."; }
                    }
                    document.addEventListener("visibilitychange", () => { if (!document.hidden) check(); });
                    check();
                    </script>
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

    private fun body(request: IHTTPSession): JSONObject {
        val size = request.headers["content-length"]?.toIntOrNull() ?: 0
        val maxSize=if(request.uri in setOf("/tools","/screen-link")&&approvedSession()) 98304 else 4096
        require(size in 1..maxSize && !request.headers.containsKey("transfer-encoding"))
        val bytes = ByteArray(size)
        DataInputStream(request.inputStream).readFully(bytes)
        return JSONObject(String(bytes, Charsets.UTF_8))
    }
    private fun simOptions():String {
        if(!repliesEnabled() || context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=0)return ""
        return try{
            context.getSystemService(android.telephony.SubscriptionManager::class.java).activeSubscriptionInfoList.orEmpty()
                .joinToString(","){ "${it.subscriptionId}:${it.simSlotIndex+1}" }
        }catch(_:RuntimeException){""}
    }
    private fun reply(request: IHTTPSession): Response {
        val data = body(request)
        return submit(data.getString("id"), data.getString("sender"), data.getString("text"), data.getString("nonce"), data.optInt("sim",-1))
    }

    private fun result(status: String) = newFixedLengthResponse(Response.Status.OK, "application/json",
        JSONObject().put("status", status).toString())

    @Synchronized private fun submit(id: String, sender: String, text: String, nonce: String, selected:Int): Response {
        if (stopped || !repliesEnabled()) return result("disabled")
        if (!sender.matches(Regex("[+]?[0-9]{8,15}")) || text.isBlank() || text.length > 420 ||
            !nonce.matches(Regex("[a-f0-9]{32}"))) return result("invalid")
        if (id == "contact") {
            if (!contactsEnabled() || !contacts().let { a -> (0 until a.length()).any { a.getJSONObject(it).getString("number") == sender } })
                return result("invalid")
        } else {
            val incoming = inbox(true)
            if ((0 until incoming.length()).none {
                    val row = incoming.getJSONObject(it)
                    !row.getBoolean("sent") && row.getString("id") == id && row.getString("sender") == sender
                }) return result("invalid")
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastAttempt < 5000 || requests.size >= 100) return result("limited")
        if (!requests.add(nonce)) return result("duplicate")
        lastAttempt = now
        return try {
            val sub=if(selected>=0) selected else context.getSharedPreferences("network",0).getInt("sim",-1)
            val sms = if(sub<0) SmsManager.getDefault() else {
                if(context.getSystemService(android.telephony.SubscriptionManager::class.java).getActiveSubscriptionInfo(sub)==null) return result("failed")
                SmsManager.getSmsManagerForSubscriptionId(sub)
            }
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
            clearOffer()
            enabled = false
        }
        actions?.close()
        bootstrap.stop()
        super.stop()
    }

    private fun json(value: Any) = newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", value.toString())
    private val media = java.util.concurrent.ConcurrentHashMap<String,android.net.Uri>()
    @Volatile var galleryAllowed = false
        @Synchronized set(value) {
            field=value
            if(!value) media.clear()
        }
    @Volatile var ringing = false
    @Synchronized private fun gallery(request:IHTTPSession): Response {
        if (!galleryAllowed) return json(JSONArray())
        val offset=request.parameters["offset"]?.firstOrNull()?.toIntOrNull() ?: 0
        require(offset>=0)
        val out=JSONArray()
        val files=android.provider.MediaStore.Files.getContentUri("external")
        if(offset==0) media.clear()
        context.contentResolver.query(files,arrayOf("_id","media_type"),
            "media_type IN (1,3) AND _size>0",null,"date_added DESC, _id DESC")?.use { cursor ->
            if(cursor.moveToPosition(offset)) do {
                val uri=android.content.ContentUris.withAppendedId(
                    if(cursor.getInt(1)==3) android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    else android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,cursor.getLong(0))
                val id=UUID.randomUUID().toString()
                media[id]=uri
                if(request.parameters.containsKey("details")){
                    out.put(JSONObject().put("id",id).put("video",cursor.getInt(1)==3)
                        .put("trash",android.os.Build.VERSION.SDK_INT>=30 && approvedSession() && actions!=null))
                }else out.put(id)
            } while(out.length()<48 && cursor.moveToNext())
        }
        return json(out)
    }
    private fun mediaResponse(request:IHTTPSession):Response {
        if(!galleryAllowed) return denied()
        val uri = media[request.parameters["id"]?.firstOrNull()] ?: return denied()
        val resolver=context.contentResolver
        val type=resolver.getType(uri) ?: return denied()
        if (!Regex("(image/(jpeg|png|webp|gif|heic|heif)|video/(mp4|webm|quicktime|3gpp))").matches(type)) return denied()
        if (request.parameters.containsKey("thumb") && android.os.Build.VERSION.SDK_INT>=29) {
            val bitmap=resolver.loadThumbnail(uri,android.util.Size(320,320),null)
            val out=java.io.ByteArrayOutputStream()
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,82,out)
            val bytes=out.toByteArray()
            return newFixedLengthResponse(Response.Status.OK,"image/jpeg",bytes.inputStream(),bytes.size.toLong())
        }
        if(request.parameters.containsKey("thumb")) return denied()
        return newChunkedResponse(Response.Status.OK,type,resolver.openInputStream(uri) ?: return denied())
    }
    private fun denied() = newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "")
    override fun serve(request: IHTTPSession): Response {
        val route = request.uri
        val webClient = request.headers["origin"] == "https://jx3.ir" &&
            route in setOf("/screen-link","/pc-offer","/pc-challenge","/pc-resume","/inbox", "/reply", "/pair", "/challenge", "/resume", "/contacts", "/ping", "/gallery", "/media", "/call", "/history", "/device", "/audio", "/notices", "/notice-action", "/tools", "/shared-file", "/portrait")
        val isPc=webClient&&pcSecret?.let { MessageDigest.isEqual(request.headers["authorization"].orEmpty().toByteArray(),"Bearer $it".toByteArray()) }==true
        val authorized = isPc || MessageDigest.isEqual(request.headers["authorization"].orEmpty().toByteArray(), "Bearer $secret".toByteArray())
        val authority = request.headers["host"].orEmpty()
        val knownHost = authority == "$ip:$listeningPort" || authority == "$localName:$listeningPort"
        val response = try { when {
            webClient && request.method == Method.OPTIONS ->
                newFixedLengthResponse(Response.Status.NO_CONTENT, "text/plain", "")
            webClient && knownHost && route=="/pc-offer" && request.method==Method.POST -> offerDesktop(request)
            webClient && knownHost && route=="/pc-challenge" && request.method==Method.GET && pc.remembered() -> json(pc.challenge(authority))
            webClient && knownHost && route=="/pc-resume" && request.method==Method.POST -> resumeDesktop(request,authority)
            route == "/ping" && request.method == Method.GET -> result("pong")
            webClient && knownHost && route == "/challenge" && request.method == Method.GET -> json(pairing.challenge(authority))
            webClient && knownHost && route == "/resume" && request.method == Method.POST ->
                if (pairing.verify(body(request), authority)) resumeVerified() else denied()
            route == "/" && request.method == Method.GET -> newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page)
            !authorized || (isPc&&!knownHost) -> denied()
            !isPc && !verified && pcSecret!=null && route!="/pair" && route!="/inbox" -> denied()
            webClient && knownHost && request.method==Method.POST && route=="/screen-link" -> screenLink(request,isPc)
            webClient && knownHost && approvedSession() && request.method==Method.GET && route=="/shared-file" ->
                actions?.file(request.parameters["id"]?.firstOrNull().orEmpty())?.let {
                    newChunkedResponse(Response.Status.OK,"application/octet-stream",it)
                } ?: denied()
            webClient && knownHost && (verified||isPc) && !stopped && actions!=null &&
                ((request.method==Method.GET && route in setOf("/history","/device","/audio","/notices")) ||
                (request.method==Method.POST && route in setOf("/audio","/notice-action","/tools"))) ->
                json(actions!!.handle(route,if(request.method==Method.POST) body(request) else JSONObject()))
            webClient && knownHost && request.method==Method.GET && route=="/call" ->
                if(approvedSession()&&actions!=null)json(actions!!.handle("/call",JSONObject()))
                else result(if (!context.getSharedPreferences("network",0).getBoolean("callsLocal",false)) "off" else if(ringing) "ringing" else "idle")
            webClient && knownHost && request.method == Method.GET && route == "/gallery" ->
                gallery(request)
            webClient && knownHost && request.method == Method.GET && route == "/media" ->
                mediaResponse(request)
            webClient && route == "/pair" && request.method == Method.POST -> result(pairing.offer(body(request).getString("key")))
            webClient && route == "/reply" && request.method == Method.POST -> reply(request)
            webClient && route == "/contacts" && request.method == Method.GET && contactsEnabled() -> json(contacts(knownHost&&approvedSession()))
            webClient && knownHost && route=="/portrait" && request.method==Method.GET -> portrait(request)
            route == "/inbox" && request.method == Method.GET -> {
                val rows = inbox(webClient && request.headers["x-jx-history"] == "1")
                lastRead = SystemClock.elapsedRealtime()
                json(rows)
            }
            else -> denied()
        } } catch (_: Exception) {
            if (request.method == Method.POST) result("invalid")
            else newFixedLengthResponse(Response.Status.SERVICE_UNAVAILABLE, "text/plain", "")
        }
        if (route == "/ping" && request.headers["origin"] == "http://$ip:${bootstrap.listeningPort}") {
            response.addHeader("Access-Control-Allow-Origin", "http://$ip:${bootstrap.listeningPort}")
        }
        if (webClient) {
            response.addHeader("X-JX-Reply", if (repliesEnabled()) "enabled" else "disabled")
            if (authorized) {
                if(route=="/inbox"){
                    response.addHeader("X-JX-Sims",simOptions())
                    response.addHeader("X-JX-Gallery",if(galleryAllowed)"enabled" else "disabled")
                }
                response.addHeader("X-JX-Local", localName)
                response.addHeader("X-JX-Contacts", if (contactsEnabled()) "enabled" else "disabled")
                response.addHeader("X-JX-Trusted", if (hasBrowser()) "yes" else "no")
            }
            response.addHeader("Access-Control-Expose-Headers", "X-JX-Reply, X-JX-Local, X-JX-Contacts, X-JX-Trusted, X-JX-Sims, X-JX-Gallery")
            response.addHeader("Access-Control-Allow-Origin", "https://jx3.ir")
            response.addHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
            response.addHeader("Access-Control-Allow-Headers", "Authorization, X-JX-History")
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

    private val portraits=java.util.concurrent.ConcurrentHashMap<String,Long>()
    fun issuePortrait(id:Long,photo:Long):String {
        val key="$id-$photo"
        portraits[key]=id
        return key
    }
    private fun portrait(request:IHTTPSession):Response {
        if(!contactsEnabled()||!approvedSession())return denied()
        val id=portraits[request.parameters["id"]?.firstOrNull().orEmpty()]?:return denied()
        val uri=android.content.ContentUris.withAppendedId(android.provider.ContactsContract.Contacts.CONTENT_URI,id)
        val input=android.provider.ContactsContract.Contacts.openContactPhotoInputStream(context.contentResolver,uri,false)?:return denied()
        val bitmap=input.use { android.graphics.BitmapFactory.decodeStream(it) }?:return denied()
        val out=java.io.ByteArrayOutputStream()
        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,85,out)
        bitmap.recycle()
        val data=out.toByteArray()
        return newFixedLengthResponse(Response.Status.OK,"image/jpeg",data.inputStream(),data.size.toLong())
    }
    fun sharedMedia(key:String):android.net.Uri? = if(galleryAllowed&&approvedSession())media[key] else null

    private fun contacts(includePhotos:Boolean=false): JSONArray {
        val phone = android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val list = JSONArray()
        context.contentResolver.query(phone, arrayOf("display_name", "data1","contact_id","photo_id"), null, null, "display_name ASC")?.use {
            while (it.moveToNext() && list.length() < 2000) {
                val number = it.getString(1).orEmpty().replace(Regex("[ ()-]"), "")
                if (number.matches(Regex("[+]?[0-9]{8,15}")))
                {
                    val entry=JSONObject().put("name",it.getString(0).orEmpty()).put("number",number)
                    if(includePhotos&&!it.isNull(3)){
                        val contact=it.getLong(2)
                        val key=contact.toString()+"-"+it.getLong(3)
                        portraits[key]=contact
                        entry.put("photo",key)
                    }
                    list.put(entry)
                }
            }
        }
        return list
    }

    private fun inbox(history: Boolean): JSONArray {
        val rows = JSONArray()
        val uri = if (history) Telephony.Sms.CONTENT_URI else Telephony.Sms.Inbox.CONTENT_URI
        val selection = if (history) "type IN (1,2)" else null
        val cursor = context.contentResolver.query(uri, arrayOf("address","date","body","_id","type"), selection, null, "date DESC, _id DESC") ?: error("SMS provider unavailable")
        cursor.use {
            val limit = if (history) 200 else 50
            while (rows.length() < limit && it.moveToNext()) {
                rows.put(JSONObject().put("id", it.getString(3)).put("sender", it.getString(0).orEmpty())
                    .put("date", it.getLong(1)).put("body", it.getString(2).orEmpty()).put("sent", it.getInt(4) == 2))
            }
        }
        return rows
    }
}
