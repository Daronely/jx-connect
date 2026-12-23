package org.jxconnect;

import android.Manifest;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.telephony.*;
import org.json.*;
import java.io.*;
import java.net.URL;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Private bot for a single owner. Incoming content forwarding requires explicit opt-in. */
final class TelegramBridge {
    private final SharingService service;
    private final SharedPreferences prefs;
    private final JSONObject config, names;
    private final ScheduledExecutorService poll = Executors.newSingleThreadScheduledExecutor();
    private final ScheduledExecutorService events = Executors.newSingleThreadScheduledExecutor();
    private final Map<Long,String> targets = new ConcurrentHashMap<>();
    private final PhoneStateListener listener;
    private volatile long owner, ring;
    private volatile boolean closed;
    private volatile HttpsURLConnection polling;
    volatile String check = "در حال بررسی دریافت…";
    private boolean tested, attempted;
    private long offset, lastSend = -10000;
    private int count,pendingSim;
    private final ReplyApproval approval = new ReplyApproval();

    TelegramBridge(SharingService s) throws Exception {
        service=s;
        prefs=s.getSharedPreferences("telegram",0);
        config=TelegramSettings.load(prefs);
        names=TelegramSettings.aliases(config.getString("names"));
        owner=prefs.getLong("owner",0);
        offset=prefs.getLong("offset",0);
        listener=new PhoneStateListener() {
            @Override public void onCallStateChanged(int state,String ignored) {
                if (closed) return;
                if (state!=TelephonyManager.CALL_STATE_RINGING) { ring=0; return; }
                if (owner==0 || ring!=0) return;
                long id=SystemClock.elapsedRealtime();
                ring=id;
                events.execute(()->callAlert(id,0,0));
            }
        };
        if (config.optBoolean("calls") && s.checkSelfPermission(Manifest.permission.READ_PHONE_STATE)==0) {
            try { s.getSystemService(TelephonyManager.class).listen(listener,PhoneStateListener.LISTEN_CALL_STATE); }
            catch (RuntimeException unavailable) { state("هشدار تماس در دسترس نیست"); }
        }
        poll.execute(this::updates);
    }
    void close() {
        closed=true;
        try { service.getSystemService(TelephonyManager.class).listen(listener,PhoneStateListener.LISTEN_NONE); }
        catch (RuntimeException ignored) {}
        poll.shutdownNow(); events.shutdownNow();
        if (polling!=null) polling.disconnect();
        targets.clear();
        approval.clear();
    }
    private void state(String value) {
        if (!closed && !value.equals(prefs.getString("state",""))) prefs.edit().putString("state",value).apply();
    }
    private Object api(String method,JSONObject data) throws Exception {
        if (closed) throw new IOException();
        String relay=config.getString("relay"), token=config.getString("token");
        String base=relay.isEmpty() ? "https://api.telegram.org/bot"+token : relay;
        HttpsURLConnection c=(HttpsURLConnection)new URL(base+"/"+method).openConnection();
        boolean reading=method.equals("getUpdates");
        if (reading) polling=c;
        try {
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setConnectTimeout(6000); c.setReadTimeout(reading?32000:8000);
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setRequestProperty("Content-Type","application/json");
            if (!relay.isEmpty()) c.setRequestProperty("Authorization","Bearer "+token);
            try (OutputStream out=c.getOutputStream()) { out.write(data.toString().getBytes(UTF_8)); }
            if (c.getResponseCode()!=200) throw new IOException();
            try (BufferedReader in=new BufferedReader(new InputStreamReader(c.getInputStream(),UTF_8))) {
                StringBuilder body=new StringBuilder();
                char[] buf=new char[4096]; int size;
                while ((size=in.read(buf))!=-1) {
                    body.append(buf,0,size);
                    if (body.length()>524288) throw new IOException();
                }
                JSONObject result=new JSONObject(body.toString());
                if (closed || !result.optBoolean("ok")) throw new IOException();
                return result.get("result");
            }
        } finally { c.disconnect(); if (reading) polling=null; }
    }
    private long message(String text,JSONObject markup) throws Exception {
        if (owner==0) throw new IOException();
        JSONObject body=new JSONObject().put("link_preview_options",new JSONObject().put("is_disabled",true)).put("chat_id",owner).put("text",text).put("protect_content",true);
        if (markup!=null) body.put("reply_markup",markup);
        return ((JSONObject)api("sendMessage",body)).getLong("message_id");
    }
    private void loginAlert() throws Exception {
        JSONObject button=new JSONObject().put("text","📬  باز کردن صندوق محلی").put("url","https://jx3.ir/connect/");
        JSONObject keyboard=new JSONObject().put("inline_keyboard",new JSONArray().put(new JSONArray().put(button)));
        message("🔐  پیام احراز هویت رسید\n\nبرای مشاهده و کپی، صندوق را روی آیفون متصل باز کن.",keyboard);
    }
    private void callAlert(long id,int round,long prior) {
        if(closed)return;
        if(ring!=id || round>=5){
            if(prior==0) delayedCall(id,0);
            return;
        }
        long latest=prior;
        try {
            latest=message("📞 تماس ورودی روی اندروید",null);
            if (prior!=0) api("deleteMessage",new JSONObject().put("link_preview_options",new JSONObject().put("is_disabled",true)).put("chat_id",owner).put("message_id",prior));
        } catch (Exception failed) { state("هشدار تماس کامل نشد"); }
        long next=latest;
        if (!closed) events.schedule(()->callAlert(id,round+1,next),7,TimeUnit.SECONDS);
    }
    private void delayedCall(long id,int attempt){
        if(closed || attempt>=5 || SystemClock.elapsedRealtime()-id>180000)return;
        try{ message("تماس ورودی روی اندروید ثبت شد · هشدار با تأخیر",null); }
        catch(Exception unavailable){if(!closed)events.schedule(()->delayedCall(id,attempt+1),15,TimeUnit.SECONDS);}
    }
    private String label(String n){

        if(!config.optBoolean("lookup") || service.checkSelfPermission(Manifest.permission.READ_CONTACTS)!=0)return "";
        android.net.Uri uri=android.net.Uri.withAppendedPath(android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI,android.net.Uri.encode(n));
        try(android.database.Cursor c=service.getContentResolver().query(uri,new String[]{"display_name","number"},null,null,null)){
            while(c!=null && c.moveToNext()){
                String display=c.getString(0), number=c.getString(1);
                if(number!=null && n.equals(TelegramSettings.normalize(number)) && display!=null && !display.trim().isEmpty())
                {
                    String cleaned=display.replaceAll("[\\p{Cntrl}\\p{Cf}]"," ").trim();
                    return names.optString(n,cleaned.substring(0,Math.min(60,cleaned.length())));
                }
            }
        }catch(RuntimeException ignored){}
        return "";
    }
    void notice(JSONObject item){
        if(closed || owner==0 || !config.optBoolean("notices"))return;
        String body=item.optString("title")+"\n"+item.optString("body");
        if(body.trim().isEmpty())return;
        events.execute(()->{
            try{
                if(closed)return;
                String text=SafePreview.preview(body);
                if(config.optBoolean("loginAlert")&&SafePreview.login(body)){loginAlert();return;}
                String heading="🔔  اعلان جدید  ·  "+SafePreview.preview(item.optString("app"))+"\n\n";
                for(int at=0;at<text.length();){
                    int end=Math.min(text.length(),at+3400);
                    if(end<text.length()&&Character.isHighSurrogate(text.charAt(end-1)))end--;
                    long id=message(heading+text.substring(at,end),null);
                    at=end;
                    if(item.optBoolean("reply"))track(id,"app:"+item.getString("id"));
                }
            }catch(Exception e){state("ارسال اعلان انجام نشد");}
        });
    }
    private void track(long id,String destination){
        if(targets.size()>=200)targets.remove(Collections.min(targets.keySet()));
        targets.put(id,destination);
    }
    void sms(String sender,String body) {
        if (closed || owner==0 || !config.optBoolean("sms")) return;
        if(config.optBoolean("loginAlert")&&SafePreview.login(body)){
            try{events.execute(()->{try{if(!closed)loginAlert();}catch(Exception e){state("هشدار ورود ارسال نشد");}});}
            catch(RejectedExecutionException ignored){}
            return;
        }
        String n=TelegramSettings.normalize(sender==null?"":sender);
        String approved=n.matches("09[0-9]{9}|[+][1-9][0-9]{9,14}")?n:"";
        String content=config.optBoolean("full")?SafePreview.preview(body):"ارسال متن در تنظیمات تلگرام خاموش است";
        try{events.execute(()->alert(approved,content,0));}catch(RejectedExecutionException stopped){}
    }
    private void alert(String approved,String content,int retry) {
        if (closed) return;
        try {
            String name=approved.isEmpty()?"":label(approved);
            boolean reply=SafePreview.canReply(config.optBoolean("replies"),name);
            String heading=SafePreview.smsHeader(name,reply);
            int at=0;
            do {
                int end=Math.min(content.length(),at+3700);
                if(end<content.length()&&Character.isHighSurrogate(content.charAt(end-1)))end--;
                long id=message(heading+(content.isEmpty()?"":"\n"+content.substring(at,end)),null);
                if(reply)track(id,approved);
                at=end;
            }while(at<content.length());
            state("هشدار پیامک به تلگرام رسید");
        } catch (Exception failed) {
            state("خطا در تحویل هشدار پیامک");
            if (!closed && retry<4) events.schedule(()->alert(approved,content,retry+1),5L<<retry,TimeUnit.SECONDS);
        }
    }
    private void updates() {
        if (closed) return;
        int delay=1;
        try {
            approval.expire(SystemClock.elapsedRealtime());
            JSONArray updates=(JSONArray)api("getUpdates",new JSONObject().put("offset",offset).put("limit",10)
                .put("timeout",tested || owner==0 ? 20 : 0).put("allowed_updates",new JSONArray().put("message").put("callback_query")));
            if (!attempted && owner!=0) {
                attempted=tested=true;
                check="دریافت برقرار · بررسی ارسال…";
                events.execute(()->{
                    try {
                        message("✅  JX Connect متصل شد.\nمتن پیامک "+(config.optBoolean("sms")&&config.optBoolean("full")?"روشن":"خاموش")+"\nمتن اعلان "+(config.optBoolean("notices")?"روشن":"خاموش"),null);
                        check="✓ دریافت و ارسال تأیید شد";
                    } catch(Exception e) { check="دریافت برقرار · ارسال تأیید نشد"; }
                });
            } else if (check.startsWith("دریافت ناموفق") && owner!=0) check="دریافت برقرار · بررسی دوباره با شروع بعدی"; else if (owner==0) check="دریافت برقرار · منتظر کد خصوصی";
            for (int i=0;i<updates.length() && !closed;i++) {
                JSONObject u=updates.getJSONObject(i);
                long id=u.getLong("update_id");
                if (id<offset) continue;
                if (!prefs.edit().putLong("offset",id+1).commit()) throw new IOException();
                offset=id+1;
                if (u.has("message")) incoming(u.getJSONObject("message"));
                else if (u.has("callback_query")) confirm(u.getJSONObject("callback_query"));
            }
            if (config.optBoolean("sms") && service.checkSelfPermission(Manifest.permission.RECEIVE_SMS)!=0)
                state("دسترسی دریافت پیامک داده نشده است");
            else if (config.optBoolean("calls") && service.checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=0)
                state("دسترسی وضعیت تماس داده نشده است");
            else if (owner==0) state("منتظر دستور شروع در چت خصوصی");
            else if (!prefs.contains("state") || prefs.getString("state","").startsWith("بررسی")) state("تلگرام متصل است");
        } catch (Exception failed) { tested=true; check="دریافت ناموفق · تنظیمات را بررسی کن"; state("بررسی اینترنت، توکن، آدرس Worker و غیرفعال بودن webhook لازم است"); delay=8; }
        if (!closed) poll.schedule(this::updates,delay,TimeUnit.SECONDS);
    }
    private void incoming(JSONObject m) throws Exception {
        JSONObject chat=m.getJSONObject("chat");
        long uid=m.getJSONObject("from").getLong("id");
        if (uid<=0 || !chat.optString("type").equals("private") || chat.getLong("id")!=uid || closed) return;
        String text=m.optString("text","").trim();
        if (owner==0) {
            if (!prefs.contains("pair") || System.currentTimeMillis()>=prefs.getLong("expires",0)
                || !text.equals("/start "+prefs.getString("pair",""))) return;
            if (!prefs.edit().putLong("owner",uid).remove("pair").remove("expires").commit()) return;
            owner=uid;
            state("تلگرام متصل است");
            message("✅ این چت به JX Connect متصل شد.",null);
            return;
        }
        if (uid!=owner || text.isEmpty() || text.startsWith("/") || text.length()>420) return;
        JSONObject previous=m.optJSONObject("reply_to_message");
        if (previous==null) return;
        String n=targets.get(previous.optLong("message_id"));
        boolean app=n!=null && n.startsWith("app:");
        if(!config.optBoolean(app?"notices":"replies"))return;
        if (!app && (n==null || label(n).isEmpty())) { message("برای این اعلان پاسخ مجاز نیست یا نشست پایان یافته است.",null); return; }
        if (Math.abs(System.currentTimeMillis()/1000-m.optLong("date"))>300) return;
        ReplyApproval.Draft d=new ReplyApproval.Draft(n,text,SystemClock.elapsedRealtime());
        JSONArray buttons=new JSONArray().put(new JSONObject().put("text",app?"↩ ارسال پاسخ":"💬 ارسال پیامک").put("callback_data",d.nonce))
            .put(new JSONObject().put("text","لغو").put("callback_data","cancel"+d.nonce));
        String target=app?"اعلان":label(n);
        if(target.isEmpty())target="فرستندهٔ ناشناس همین اعلان";
        pendingSim=service.getSharedPreferences("network",0).getInt("sim",-1);
        d.prompt=message(app?"پاسخ به همین اعلان؟\n"+text:"ارسال به "+target+" با "+service.getSharedPreferences("network",0).getString("simLabel","پیش‌فرض اندروید")+"؟ هزینه دارد.\n"+text,
            new JSONObject().put("inline_keyboard",new JSONArray().put(buttons)));
        approval.offer(d);
    }
    private void confirm(JSONObject q) throws Exception {
        JSONObject m=q.optJSONObject("message");
        if (m==null || closed) return;
        String data=q.optString("data");
        long now=SystemClock.elapsedRealtime();
        ReplyApproval.Draft d=approval.consume(owner,q.getJSONObject("from").getLong("id"),
            m.getJSONObject("chat").getLong("id"),m.getLong("message_id"),data,now);
        if (d==null) return;
        String status="لغو شد";
        if (data.equals(d.nonce)) {
            if(d.number.startsWith("app:")){
                status=NoticeAccess.act(service,d.number.substring(4),"reply",d.text).equals("submitted")?"پاسخ به برنامه سپرده شد.":"اعلان منقضی یا پاسخ ناموفق بود.";
            } else if (closed || label(d.number).isEmpty() || pendingSim!=service.getSharedPreferences("network",0).getInt("sim",-1) || now-lastSend<5000 || count>=100 ||
                service.checkSelfPermission(Manifest.permission.SEND_SMS)!=0) status="ارسال نشد. مجوز، زمان یا محدودیت ارسال را بررسی کن.";
            else {
                lastSend=now; count++;
                try {
                    if(pendingSim>=0 && service.getSystemService(SubscriptionManager.class).getActiveSubscriptionInfo(pendingSim)==null)throw new IllegalStateException();
                    SmsManager sms=pendingSim<0?SmsManager.getDefault():SmsManager.getSmsManagerForSubscriptionId(pendingSim);
                    ArrayList<String> parts=sms.divideMessage(d.text);
                    if (parts.size()==1) sms.sendTextMessage(d.number,null,d.text,null,null);
                    else sms.sendMultipartTextMessage(d.number,null,parts,null,null);
                    status="به اندروید سپرده شد. تحویل تأیید نشده است.";
                } catch (RuntimeException failed) { status="نتیجه نامشخص است. ارسالی‌های اندروید را بررسی کن."; }
            }
        }
        api("answerCallbackQuery",new JSONObject().put("callback_query_id",q.getString("id")).put("text",status));
        message(status,null);
    }
}
