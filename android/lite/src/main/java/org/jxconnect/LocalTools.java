package org.jxconnect;

import android.app.*;
import android.content.*;
import android.hardware.camera2.*;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.telecom.TelecomManager;
import org.json.*;
import java.util.*;

final class LocalTools {
    private final SharingService service;
    private final SharedPreferences prefs;
    final String session=UUID.randomUUID().toString();
    private final Map<String,Uri> files=new LinkedHashMap<>();
    private JSONArray listing=new JSONArray();
    final ContactBook directory=new ContactBook();
    final SharedTree tree=new SharedTree();
    final CallLines lines;
    volatile String note="",androidClip="";
    private boolean restored;
    private String torchId, ticket, phone;
    private long expires,lastCall=-30000,lastPrompt=-3000;
    private int calls;
    private boolean closed;
    LocalTools(SharingService s){service=s;lines=new CallLines(s);prefs=s.getSharedPreferences("network",0);}
    static LocalTools active(){
        SharingService s=SharingService.current;
        InboxHost h=s==null?null:s.host;
        if(h==null||s.stopped||!h.approvedSession()||!(h.getActions() instanceof PhoneActions))return null;
        return ((PhoneActions)h.getActions()).tools;
    }
    private static JSONObject result(String state)throws JSONException{return new JSONObject().put("status",state);}
    private boolean permitted(String key,String permission){
        return prefs.getBoolean(key,false)&&service.checkSelfPermission(permission)==0;
    }
    synchronized void select(List<Uri> selection){
        if(closed)return;
        files.clear();listing=new JSONArray();
        for(Uri uri:selection){
            if(!"content".equals(uri.getScheme())||files.size()>=30)continue;
            try(android.database.Cursor c=service.getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){
                if(c==null||!c.moveToFirst()||c.isNull(1))continue;
                long size=c.getLong(1);
                if(size<0||size>64L*1024*1024)continue;
                String id=UUID.randomUUID().toString();
                listing.put(new JSONObject().put("id",id).put("name",c.getString(0)).put("size",size));
                files.put(id,uri);
            }catch(Exception ignored){}
        }
    }
    synchronized int count(){return files.size();}
    java.io.InputStream file(String id){
        Uri uri;
        synchronized(this){uri=files.get(id);}
        if(uri==null)uri=tree.file(id);
        if(uri==null||this!=active())return null;
        try{
            java.io.InputStream stream=service.getContentResolver().openInputStream(uri);
            if(stream==null)return null;
            return new java.io.FilterInputStream(stream){
                private long remaining=64L*1024*1024;
                @Override public int read(byte[] b,int off,int len)throws java.io.IOException{
                    synchronized(LocalTools.this){if(closed||(!files.containsKey(id)&&tree.file(id)==null)||remaining==0)return -1;}
                    int n=super.read(b,off,(int)Math.min(remaining,len));
                    if(n>0)remaining-=n;
                    return n;
                }
            };
        }catch(Exception e){return null;}
    }
    private void torch(boolean on)throws Exception{
        CameraManager cameras=service.getSystemService(CameraManager.class);
        if(!on){
            if(torchId!=null)cameras.setTorchMode(torchId,false);
            torchId=null;return;
        }
        for(String id:cameras.getCameraIdList()){
            CameraCharacteristics c=cameras.getCameraCharacteristics(id);
            if(Boolean.TRUE.equals(c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)) &&
                    Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(c.get(CameraCharacteristics.LENS_FACING))){
                cameras.setTorchMode(id,true);torchId=id;return;
            }
        }
        throw new IllegalStateException();
    }
    private JSONObject settings(String op)throws Exception{
        long now=SystemClock.elapsedRealtime();
        if(now-lastPrompt<3000)return result("wait");
        NotificationManager m=service.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("controls","درخواست آیفون",NotificationManager.IMPORTANCE_HIGH));
        if(!m.areNotificationsEnabled()||m.getNotificationChannel("controls").getImportance()==0)return result("blocked");
        boolean wifi=op.equals("wifi"),screen=op.equals("screen"),camera=op.equals("cameraStart");
        Intent intent=camera?new Intent(service,CameraShare.class).putExtra("session",session):screen?new Intent(service,ScreenConsent.class).putExtra("session",session):
            new Intent(wifi?Settings.ACTION_WIFI_SETTINGS:Settings.ACTION_BLUETOOTH_SETTINGS);
        PendingIntent open=PendingIntent.getActivity(service,75,intent,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        m.notify(75,new Notification.Builder(service,"controls").setContentTitle("JX Connect")
            .setContentText(camera?"برای شروع دوربین زنده و اجازهٔ عکس گرفتن لمس کن":screen?"برای تأیید اشتراک صفحه لمس کن":wifi?"برای تنظیم وای‌فای لمس کن":"برای تنظیم بلوتوث لمس کن")
            .setSmallIcon(android.R.drawable.ic_menu_preferences).setAutoCancel(true)
            .setTimeoutAfter(45000).setContentIntent(open).build());
        lastPrompt=now;return result("prompt");
    }
    // Only act on a session-issued gallery ID. Never fall back to permanent deletion.
    private String trashRequest="",trashItem="",trashState="expired";
    private long trashUntil;
    synchronized Uri consumeTrash(String request){
        if(closed||!trashRequest.equals(request)||!"prompt".equals(trashState)||SystemClock.elapsedRealtime()>trashUntil)return null;
        trashState="waiting";
        InboxHost host=service.host;
        return host==null?null:host.sharedMedia(trashItem);
    }
    synchronized void trashResult(String request,boolean accepted){
        if(trashRequest.equals(request))trashState=accepted?"removed":"cancelled";
    }
    private JSONObject trash(JSONObject data)throws Exception{
        long now=SystemClock.elapsedRealtime();
        if(data.has("request")){
            if(!trashRequest.equals(data.optString("request"))||now>trashUntil)return result("expired");
            return result(trashState);
        }
        String id=data.getString("id");
        InboxHost host=service.host;
        if(Build.VERSION.SDK_INT<30||host==null||host.sharedMedia(id)==null)return result("off");
        boolean direct=prefs.getBoolean("remoteTrash",false);
        boolean manage=Build.VERSION.SDK_INT>=31&&android.provider.MediaStore.canManageMedia(service);
        if(direct&&(Environment.isExternalStorageManager()||manage)){
            android.content.ContentValues changes=new android.content.ContentValues();
            changes.put(android.provider.MediaStore.MediaColumns.IS_TRASHED,1);
            Uri target=host.sharedMedia(id);
            if(target==null)return result("expired");
            try{
                int count=service.getContentResolver().update(target,changes,null,null);
                if(count==1)return result("removed");
            }catch(SecurityException denied){ /* MediaStore consent below */ }
        }
        if(now-lastPrompt<3000)return result("wait");
        lastPrompt=now;
        trashRequest=UUID.randomUUID().toString();trashItem=id;trashUntil=now+90000;trashState="prompt";
        Intent i=new Intent(service,TrashConsent.class).putExtra("session",session).putExtra("request",trashRequest);
        SmsInboxActivity activity=SmsInboxActivity.foreground;
        if(activity!=null){
            activity.runOnUiThread(()->{
                try{activity.startActivity(i);}catch(RuntimeException e){trashResult(i.getStringExtra("request"),false);}
            });
            return result("prompt").put("request",trashRequest);
        }
        NotificationManager m=service.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("controls","درخواست آیفون",NotificationManager.IMPORTANCE_HIGH));
        if(!m.areNotificationsEnabled()||m.getNotificationChannel("controls").getImportance()==0)return result("blocked");
        PendingIntent open=PendingIntent.getActivity(service,81,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_CANCEL_CURRENT);
        m.notify(81,new Notification.Builder(service,"controls").setContentTitle("JX Connect")
                .setContentText("برای بررسی انتقال یک مورد به سطل زباله لمس کن")
                .setSmallIcon(android.R.drawable.ic_menu_delete).setAutoCancel(true).setTimeoutAfter(90000).setContentIntent(open).build());
        return result("prompt").put("request",trashRequest);
    }
    synchronized JSONObject handle(JSONObject d)throws Exception{
        if(closed||service.stopped)return result("off");
        String op=d.optString("op");
        long now=SystemClock.elapsedRealtime();
        boolean dial=permitted("dial",android.Manifest.permission.CALL_PHONE);
        boolean flash=permitted("flash",android.Manifest.permission.CAMERA);
        boolean controls=prefs.getBoolean("controls",false);
        switch(op){
            case "touch":return result(RemoteTouch.send(session,d)?"submitted":"blocked");
            case "fileTrash":return tree.trash(service,d);
            case "directory":case "editContact":case "deleteContact":return directory.handle(service,d);
            case "callControl":return service.callControl(d);
            case "trash":return trash(d);
            case "browse":return tree.browse(service.getContentResolver(),d);
            case "cameraStart":
                if(Build.VERSION.SDK_INT<29||service.checkSelfPermission(android.Manifest.permission.CAMERA)!=0)return result("permission");
                return settings(op);
            case "camera":return CameraShare.command(this,d.optString("command"));
            case "voiceVolume":
                if(!prefs.getBoolean("audio",false)||service.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE)!=0||
                    service.getSystemService(android.telephony.TelephonyManager.class).getCallState()!=2)return result("off");
                android.media.AudioManager mixer=service.getSystemService(android.media.AudioManager.class);
                int delta=d.optInt("delta");
                if(delta!=1&&delta!=-1)return result("invalid");
                mixer.adjustStreamVolume(android.media.AudioManager.STREAM_VOICE_CALL,delta,0);
                return result("ok").put("level",mixer.getStreamVolume(0)).put("max",mixer.getStreamMaxVolume(0));
            case "screen":return settings(op);
            case "lines":return result("ok").put("lines",dial?lines.list():new JSONArray()).put("dial",dial);
            case "prepare":
                phone=null;ticket=null;
                if(!dial)return result("off");
                String number=d.getString("number");
                if(!number.matches("[+]?[0-9]{8,15}"))return result("invalid");
                if(!lines.select(d.optString("line")))return result("unavailable");
                phone=number;ticket=UUID.randomUUID().toString();expires=now+45000;
                return result("ok").put("ticket",ticket);
            case "dial":
                if(!dial||ticket==null||!ticket.equals(d.optString("ticket"))||now>=expires)return result("off");
                ticket=null;
                if(now-lastCall<15000||calls>=30)return result("wait");
                TelecomManager tm=service.getSystemService(TelecomManager.class);
                if(tm==null||android.telephony.PhoneNumberUtils.isEmergencyNumber(phone))return result("blocked");
                Bundle extras=lines.consume();
                if(extras==null)return result("unavailable");
                calls++;lastCall=now;
                tm.placeCall(Uri.fromParts("tel",phone,null),extras);
                return result("submitted");
            case "wifi":case "bluetooth":
                return controls?settings(op):result("off");
            case "torch":
                if(!flash)return result("off");
                torch(d.getBoolean("on"));break;
            case "write":
                if(!prefs.getBoolean("notes",false))return result("off");
                if(d.getString("text").length()>900)return result("invalid");
                note=d.getString("text");break;
            case "frame":return MirrorService.frame(session,d.optBoolean("interactive"));
            case "stopScreen":MirrorService.finish(session);break;
            case "list":break;
            default:return result("invalid");
        }
        if(!restored&&Build.VERSION.SDK_INT>=30&&service.host!=null&&service.host.approvedSession()){
            restored=true;
            if(tree.stamp().isEmpty()&&service.getSharedPreferences("trusted-v1",0).getBoolean("storage",false)&&Environment.isExternalStorageManager())tree.shareStorage();
        }
        boolean notes=prefs.getBoolean("notes",false);
        return result("ok").put("dial",dial).put("controls",controls).put("flash",flash)
            .put("androidClip",notes&&service.getSharedPreferences("trusted-v1",0).getBoolean("clip",false)?androidClip:"").put("notes",notes).put("text",notes?note:"").put("files",listing).put("tree",tree.stamp())
            .put("screen",MirrorService.running(session));
    }
    synchronized void close(){
        closed=true;tree.set(null);files.clear();note="";androidClip="";ticket=null;phone=null;
        MirrorService.finish(session);
        service.getSystemService(NotificationManager.class).cancel(75);
        service.getSystemService(NotificationManager.class).cancel(81);
        try{torch(false);}catch(Exception ignored){}
    }
}
