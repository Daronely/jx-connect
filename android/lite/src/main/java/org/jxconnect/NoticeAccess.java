package org.jxconnect;

import android.app.Notification;
import android.app.RemoteInput;
import android.content.*;
import android.os.Bundle;
import android.service.notification.*;
import org.json.*;
import java.util.*;

public final class NoticeAccess extends NotificationListenerService {
    private static volatile NoticeAccess live;
    static boolean connected(){return live!=null;}
    private static final Map<String,String> ids=new LinkedHashMap<>();
    private static final Set<String> used=new HashSet<>();
    private static long last;
    @Override public void onListenerConnected(){live=this;}
    @Override public void onListenerDisconnected(){if(live==this)live=null;clear();}
    @Override public void onDestroy(){onListenerDisconnected();super.onDestroy();}
    static synchronized void clear(){ids.clear();used.clear();}
    private static String key(StatusBarNotification sb){return sb.getKey()+"|"+sb.getPostTime();}
    private static synchronized String id(StatusBarNotification sb){
        String k=key(sb);
        if(!ids.containsKey(k)){
            if(ids.size()>=300)used.remove(ids.remove(ids.keySet().iterator().next()));
            ids.put(k,UUID.randomUUID().toString());
        }
        return ids.get(k);
    }
    private static boolean allowed(Context c,StatusBarNotification sb){
        String p=sb.getPackageName();
        Notification n=sb.getNotification();
        SharedPreferences prefs=c.getSharedPreferences("network",0);
        return sb.getUser().equals(android.os.Process.myUserHandle()) && !p.equals(c.getPackageName())
            && n.visibility!=Notification.VISIBILITY_SECRET
            && (n.flags&Notification.FLAG_GROUP_SUMMARY)==0
            && (prefs.getBoolean("allNotices",false)||prefs.getStringSet("apps",Collections.emptySet()).contains(p));
    }
    private static String text(Bundle e,String field){
        CharSequence value=e.getCharSequence(field);
        return value==null?"":value.subSequence(0,Math.min(value.length(),3500)).toString();
    }
    private static boolean inline(Notification.Action action){
        if(action==null||action.actionIntent==null||action.getRemoteInputs()==null)return false;
        for(RemoteInput r:action.getRemoteInputs())if(r.getAllowFreeFormInput())return true;
        return false;
    }
    private static Notification.Action action(Notification n,String type){
        if(n.actions!=null)for(Notification.Action a:n.actions){
            if(a==null||a.actionIntent==null)continue;
            if(android.os.Build.VERSION.SDK_INT>=31 && a.isAuthenticationRequired())continue;
            int semantic=android.os.Build.VERSION.SDK_INT>=28?a.getSemanticAction():0;
            if(type.equals("reply") && inline(a) && (semantic==0||semantic==Notification.Action.SEMANTIC_ACTION_REPLY))return a;
            if(type.equals("read") && semantic==Notification.Action.SEMANTIC_ACTION_MARK_AS_READ)return a;
        }
        return null;
    }
    private static JSONObject row(NoticeAccess c,StatusBarNotification sb)throws Exception{
        Notification n=sb.getNotification();
        String title=text(n.extras,Notification.EXTRA_TITLE), body=text(n.extras,Notification.EXTRA_BIG_TEXT);
        if(body.isEmpty())body=text(n.extras,Notification.EXTRA_TEXT);
        if(body.isEmpty()){
            CharSequence[] lines=n.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
            if(lines!=null){
                String joined=android.text.TextUtils.join("\n",lines);
                body=joined.substring(0,Math.min(joined.length(),3500));
            }
        }
        String app=sb.getPackageName();
        try{app=c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(app,0)).toString();}catch(Exception ignored){}
        return new JSONObject().put("id",id(sb)).put("app",app).put("title",title).put("body",body)
            .put("date",sb.getPostTime()).put("clear",sb.isClearable())
            .put("read",action(n,"read")!=null).put("reply",action(n,"reply")!=null);
    }
    private static String icon(Context c,String pkg){
        try{
            android.graphics.drawable.Drawable drawable=c.getPackageManager().getApplicationIcon(pkg);
            android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(64,64,android.graphics.Bitmap.Config.ARGB_8888);
            drawable.setBounds(0,0,64,64);
            drawable.draw(new android.graphics.Canvas(image));
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
            image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);
            image.recycle();
            return android.util.Base64.encodeToString(out.toByteArray(),android.util.Base64.NO_WRAP);
        }catch(Exception ignored){return "";}
    }
    static JSONObject list(SharingService s)throws Exception{
        NoticeAccess listener=live;
        if(listener==null)return new JSONObject().put("status","off");
        JSONArray array=new JSONArray();
        Map<String,String> icons=new HashMap<>();
        StatusBarNotification[] all=listener.getActiveNotifications();
        if(all==null)return new JSONObject().put("status","off");
        Arrays.sort(all,(x,y)->Long.compare(y.getPostTime(),x.getPostTime()));
        for(StatusBarNotification sb:all)if(allowed(s,sb)){
            String pkg=sb.getPackageName();
            array.put(row(listener,sb).put("icon",icons.computeIfAbsent(pkg,key->icon(listener,key))));
            if(array.length()>=60)break;
        }
        return new JSONObject().put("status","ok").put("rows",array);
    }
    static synchronized String act(SharingService s,String id,String type,String value){
        NoticeAccess listener=live;
        long now=android.os.SystemClock.elapsedRealtime();
        if(listener==null||s.stopped||used.contains(id)||now-last<1000)return "expired";
        try{
            for(StatusBarNotification sb:listener.getActiveNotifications()){
                if(!id.equals(ids.get(key(sb)))||!allowed(s,sb))continue;
                if(type.equals("clear")&&sb.isClearable()){
                    listener.cancelNotification(sb.getKey());return "submitted";
                }
                Notification.Action a=action(sb.getNotification(),type);
                if(a==null)return "expired";
                Intent fill=new Intent();
                if(type.equals("reply")){
                    if(value.trim().isEmpty()||value.length()>420)return "invalid";
                    Bundle values=new Bundle();
                    for(RemoteInput r:a.getRemoteInputs())if(r.getAllowFreeFormInput()){
                        values.putCharSequence(r.getResultKey(),value);break;
                    }
                    RemoteInput.addResultsToIntent(a.getRemoteInputs(),fill,values);
                }
                last=now;used.add(id);
                a.actionIntent.send(listener,0,fill);
                return "submitted";
            }
        }catch(Exception ignored){return "failed";}
        return "expired";
    }
    @Override public void onNotificationPosted(StatusBarNotification sb){
        SharingService s=SharingService.current;
        if(s==null||s.stopped||s.bot==null||!allowed(s,sb))return;
        String p=sb.getPackageName();
        if(sb.isOngoing()||p.startsWith("org.telegram.")||p.equals("org.thunderdog.challegram")||p.equals("android")||p.equals("com.android.systemui")||p.equals(android.provider.Telephony.Sms.getDefaultSmsPackage(this)))return;
        try{s.bot.notice(row(this,sb));}catch(Exception ignored){}
    }
}
