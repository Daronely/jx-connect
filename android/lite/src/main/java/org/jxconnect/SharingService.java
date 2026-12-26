package org.jxconnect;

import android.app.*;
import android.content.*;
import android.net.*;
import android.os.*;
import java.net.*;
import java.util.Collections;
import java.util.concurrent.*;

/** The server belongs to one visible sharing session, never to the activity. */
public final class SharingService extends Service {
    static volatile SharingService current;
    volatile InboxHost host;
    volatile boolean stopped;
    private PowerManager.WakeLock wake;
    private final LocalDiscovery discovery = new LocalDiscovery();
    private final ScheduledExecutorService network = Executors.newSingleThreadScheduledExecutor();
    private long opened;
    String router;
    private String iface;
    volatile TelegramBridge bot;

    public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        SharedPreferences prefs = getSharedPreferences("network",0);
        if (intent == null && !prefs.contains("running")) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && "stop".equals(intent.getAction())) {
            getSharedPreferences("network",0).edit().remove("auto").apply();
            shutdown();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (current == this) return START_STICKY;
        router = intent == null ? prefs.getString("running","") : intent.getStringExtra("router");
        if ("".equals(router)) router=null;
        if (router != null && router.equals(prefs.getString("router",""))) iface = prefs.getString("iface",null);
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("sharing","اشتراک محلی",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this,0,new Intent(this,SmsInboxActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this,1,new Intent(this,SharingService.class)
            .setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        startForeground(71,new Notification.Builder(this,"sharing")
            .setSmallIcon(android.R.drawable.stat_notify_chat).setContentTitle("JX Connect")
            .setContentText("اشتراک محلی روشن است · برای تنظیمات لمس کن")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(new Notification.Action.Builder(null,"توقف",stop).build()).build());
        wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"jxconnect:sharing");
        wake.acquire();
        prefs.edit().putString("running",router==null?"":router).apply();
        current = this;
        monitorCalls();
        restartBot();
        network.scheduleWithFixedDelay(this::maintain,0,6,TimeUnit.SECONDS);
        return START_STICKY;
    }
    private android.telephony.PhoneStateListener calls;
    private volatile boolean ringing;
    private int callState;
    private String callToken="";
    private synchronized void updateCall(int state){
        if(callState!=state){
            callState=state;
            callToken=state==0?"":java.util.UUID.randomUUID().toString();
        }
    }
    synchronized org.json.JSONObject callControl(org.json.JSONObject data)throws Exception{
        org.json.JSONObject result=new org.json.JSONObject();
        android.content.SharedPreferences p=getSharedPreferences("network",0);
        if(stopped||!p.getBoolean("callsLocal",false)||checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE)!=0)
            return result.put("status","off");
        boolean allowed=!callToken.isEmpty()&&p.getBoolean("callControl",false)&&checkSelfPermission(android.Manifest.permission.ANSWER_PHONE_CALLS)==0;
        if(data==null){
            if(allowed)result.put("token",callToken);
            return result.put("status",callState==1?"ringing":callState==2?"active":"idle");
        }
        result.put("status","blocked");
        if(!allowed||!callToken.equals(data.optString("token"))||
            getSystemService(android.telephony.TelephonyManager.class).getCallState()!=callState)return result;
        String action=data.optString("action");
        android.telecom.TelecomManager telecom=getSystemService(android.telecom.TelecomManager.class);
        callToken=java.util.UUID.randomUUID().toString();
        if(callState==1&&"answer".equals(action))telecom.acceptRingingCall();
        else if(android.os.Build.VERSION.SDK_INT>=28&&((callState==1&&"reject".equals(action))||(callState==2&&"end".equals(action)))){
            if(!telecom.endCall())return result;
        }else return result;
        return result.put("status","submitted");
    }
    void monitorCalls(){
        updateCall(0);
        android.telephony.TelephonyManager tm=getSystemService(android.telephony.TelephonyManager.class);
        ringing=false;
        if(host!=null)host.setRinging(false);
        try{
            if(calls!=null)tm.listen(calls,0);
            calls=null;
            if(stopped || !getSharedPreferences("network",0).getBoolean("callsLocal",false) ||
                checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE)!=0)return;
            calls=new android.telephony.PhoneStateListener(){
                public void onCallStateChanged(int state,String number){
                    if(stopped || this!=calls)return;
                    updateCall(state);
                    ringing=state==android.telephony.TelephonyManager.CALL_STATE_RINGING;
                    InboxHost currentHost=host;
                    if(currentHost!=null)currentHost.setRinging(ringing);
                }
            };
            tm.listen(calls,android.telephony.PhoneStateListener.LISTEN_CALL_STATE);
        }catch(RuntimeException failure){getSharedPreferences("network",0).edit().putBoolean("callsLocal",false).apply();}
    }
    void restartBot() {
        if (bot != null) bot.close();
        bot = null;
        if (!stopped && getSharedPreferences("telegram",0).contains("config")) {
            try { bot = new TelegramBridge(this); }
            catch (Exception e) { getSharedPreferences("telegram",0).edit().putString("state","تنظیمات تلگرام را دوباره ثبت کن").apply(); }
        }
    }
    private String address() throws Exception {
        if (router != null) {
            if (iface == null) return router;
            NetworkInterface net = NetworkInterface.getByName(iface);
            if (net != null) for (InetAddress a : Collections.list(net.getInetAddresses()))
                if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
            return null;
        }
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities c = cm.getNetworkCapabilities(n);
            LinkProperties props = cm.getLinkProperties(n);
            if (props == null || c == null || c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                || !c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
            for (LinkAddress l : props.getLinkAddresses()) {
                InetAddress a = l.getAddress();
                if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
            }
        }
        return null;
    }
    void replacePhone(InboxHost expected) {
        network.execute(() -> {
            synchronized(this) {
                if (stopped || host != expected) return;
                host = null;
                discovery.stop();
                expected.revoke();
            }
            maintain();
        });
    }
    private void maintain() {
        try {
            String ip = address();
            if (stopped) return;
            InboxHost old = host;
            if (old != null && old.getIp().equals(ip) && SystemClock.elapsedRealtime()-opened < 20L*86400000) return;
            synchronized (this) {
                if (stopped) return;
                if (old != null) { host = null; discovery.stop(); old.stop(); }
            }
            if (ip == null) return;
            NetworkInterface nic = NetworkInterface.getByInetAddress(InetAddress.getByName(ip));
            if (nic == null || !nic.isUp() || nic.isPointToPoint()) return;
            InboxHost active = new InboxHost(getApplicationContext(),ip);
            active.setActions(new PhoneActions(this));
            active.open();
            synchronized (this) {
                if (stopped) { active.stop(); return; }
                SharedPreferences.Editor edit = getSharedPreferences("network",0).edit().putBoolean("mode",router!=null);
                if (router != null) {
                    iface = nic.getName();
                    edit.putString("router",ip).putString("running",ip).putString("iface",iface);
                }
                edit.apply();
                opened = SystemClock.elapsedRealtime();
                host = active;
                active.setRinging(ringing);
                discovery.start(getApplicationContext(),active);
            }
        } catch (Exception unavailable) {
            // Retry while the user keeps sharing enabled. No sensitive network logs.
        }
    }
    synchronized void shutdown() {
        if (stopped) return;
        stopped = true;
        monitorCalls();
        getSharedPreferences("network",0).edit().remove("running").apply();
        if (current == this) current = null;
        if (bot != null) bot.close();
        NoticeAccess.clear();
        network.shutdownNow();
        discovery.destroy();
        if (host != null) host.stop();
        host = null;
        if (wake != null && wake.isHeld()) wake.release();
        stopForeground(STOP_FOREGROUND_REMOVE);
    }
    @Override public void onDestroy() { shutdown(); super.onDestroy(); }
}
