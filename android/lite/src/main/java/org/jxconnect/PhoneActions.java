package org.jxconnect;

import android.content.*;
import android.database.Cursor;
import android.media.*;
import android.os.*;
import android.provider.CallLog.Calls;
import org.json.*;
import java.util.*;

final class PhoneActions implements InboxHost.CompanionActions {
    private final SharingService service;
    final LocalTools tools;
    private final SharedPreferences prefs;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private Ringtone tone;
    private boolean closed;
    private long lastRing=-10000;
    PhoneActions(SharingService s){
        service=s;tools=new LocalTools(s);
        prefs=s.getSharedPreferences("network",0);
    }
    private synchronized void quiet(){
        if(tone!=null)tone.stop();
        tone=null;
        timer.removeCallbacksAndMessages(null);
    }
    public synchronized void close(){closed=true;quiet();tools.close();}
    public java.io.InputStream file(String id){return tools.file(id);}
    public synchronized JSONObject handle(String route,JSONObject data){
        try {
            if(closed||service.stopped)return new JSONObject().put("status","off");
            switch(route){
                case "/call":return service.callControl(null);
                case "/tools":return tools.handle(data);
                case "/device":return device();
                case "/history":return history();
                case "/audio":return audio(data);
                case "/notices":return NoticeAccess.list(service);
                case "/notice-action":return new JSONObject().put("status",NoticeAccess.act(service,data.optString("id"),data.optString("action"),data.optString("text")));
            }
        } catch(Exception failure){ /* Never expose provider or notification content. */ }
        return new JSONObject();
    }
    private JSONObject device() throws JSONException {
        JSONObject out=new JSONObject().put("status","ok").put("model",Build.MANUFACTURER+" "+Build.MODEL)
            .put("android",Build.VERSION.RELEASE).put("cores",Runtime.getRuntime().availableProcessors());
        Intent info=service.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if(info!=null){
            int level=info.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),scale=info.getIntExtra(BatteryManager.EXTRA_SCALE,0);
            if(level>=0&&scale>0)out.put("battery",Math.round(level*100f/scale));
            if(info.hasExtra(BatteryManager.EXTRA_TEMPERATURE))out.put("temperature",info.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,0)/10.0);
            out.put("plugged",info.getIntExtra(BatteryManager.EXTRA_PLUGGED,0));
            out.put("charging",info.getIntExtra(BatteryManager.EXTRA_STATUS,0)==BatteryManager.BATTERY_STATUS_CHARGING);
        }
        try{
            float[] values=service.getSystemService(HardwarePropertiesManager.class)
                .getDeviceTemperatures(HardwarePropertiesManager.DEVICE_TEMPERATURE_CPU,HardwarePropertiesManager.TEMPERATURE_CURRENT);
            float max=-100;
            for(float v:values)if(v>max && v<180)max=v;
            if(max>-100)out.put("cpu",Math.round(max*10)/10.0);
        }catch(RuntimeException unavailable){}
        if(Build.VERSION.SDK_INT>=29)out.put("heat",service.getSystemService(PowerManager.class).getCurrentThermalStatus());
        StatFs disk=new StatFs(Environment.getDataDirectory().getPath());
        android.app.ActivityManager.MemoryInfo ram=new android.app.ActivityManager.MemoryInfo();
        service.getSystemService(android.app.ActivityManager.class).getMemoryInfo(ram);
        return out.put("free",disk.getAvailableBytes()).put("total",disk.getTotalBytes()).put("ram",ram.totalMem).put("available",ram.availMem);
    }
    private String contact(String number){
        InboxHost host=service.host;
        if(number==null||number.isEmpty()||host==null||!host.contactsEnabled())return null;
        android.net.Uri uri=android.net.Uri.withAppendedPath(android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI,android.net.Uri.encode(number));
        try(Cursor c=service.getContentResolver().query(uri,new String[]{"display_name","number"},null,null,null)){
            while(c!=null&&c.moveToNext()){
                String candidate=c.getString(1),name=c.getString(0);
                if(name!=null&&!name.trim().isEmpty()&&candidate!=null&&TelegramSettings.normalize(candidate).equals(TelegramSettings.normalize(number)))return name;
            }
        }catch(RuntimeException ignored){}
        return null;
    }
    private JSONObject history() throws JSONException{
        JSONObject out=new JSONObject();
        if(!prefs.getBoolean("history",false)||service.checkSelfPermission(android.Manifest.permission.READ_CALL_LOG)!=0)return out.put("status","off");
        Map<String,String> resolved=new HashMap<>();
        JSONArray rows=new JSONArray();
        try(Cursor c=service.getContentResolver().query(Calls.CONTENT_URI,
            new String[]{Calls.DATE,Calls.TYPE,Calls.DURATION,Calls.NUMBER,Calls.CACHED_NAME,Calls.NUMBER_PRESENTATION},null,null,Calls.DATE+" DESC")){
            if(c==null)return out.put("status","failed");
            while(rows.length()<500 && c.moveToNext()){
                JSONObject row=new JSONObject().put("date",c.getLong(0)).put("type",c.getInt(1)).put("duration",c.getLong(2));
                if(c.getInt(5)==Calls.PRESENTATION_ALLOWED){
                    String number=c.getString(3),name=c.getString(4);
                    if(name==null||name.trim().isEmpty()){
                        if(!resolved.containsKey(number))resolved.put(number,contact(number));
                        name=resolved.get(number);
                    }
                    row.put("number",number).put("name",name);
                }
                rows.put(row);
            }
        }
        return out.put("status","ok").put("rows",rows);
    }
    private JSONObject audio(JSONObject input)throws JSONException{
        JSONObject out=new JSONObject();
        if(!prefs.getBoolean("audio",false)){quiet();return out.put("status","off");}
        AudioManager audio=service.getSystemService(AudioManager.class);
        int[] streams={AudioManager.STREAM_MUSIC,AudioManager.STREAM_RING,AudioManager.STREAM_NOTIFICATION};
        String command=input.optString("command","");
        String state="ok";
        try{
            int value=input.optInt("value",-1);
            switch(command){
                case "":break;
                case "stop":quiet();break;
                case "find":
                    if(SystemClock.elapsedRealtime()-lastRing<3000){state="wait";break;}
                    quiet();
                    lastRing=SystemClock.elapsedRealtime();
                    tone=RingtoneManager.getRingtone(service,RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM));
                    if(tone==null){state="failed";break;}
                    tone.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
                    if(Build.VERSION.SDK_INT>=28)tone.setLooping(true);
                    tone.play();
                    timer.postDelayed(this::quiet,15000);
                    if(!tone.isPlaying())state="failed";
                    break;
                case "mode":
                    if(value<0||value>2)throw new IllegalArgumentException();
                    audio.setRingerMode(value);
                    if(audio.getRingerMode()!=value)state="blocked";
                    break;
                case "volume":
                    int stream=streams[input.getInt("stream")];
                    if(value<0||value>audio.getStreamMaxVolume(stream))throw new IllegalArgumentException();
                    audio.setStreamVolume(stream,value,0);
                    if(audio.getStreamVolume(stream)!=value)state="blocked";
                    break;
                default:state="failed";
            }
        }catch(RuntimeException refused){state="blocked";}
        JSONArray volumes=new JSONArray();
        for(int stream:streams)volumes.put(new JSONObject().put("max",audio.getStreamMaxVolume(stream)).put("value",audio.getStreamVolume(stream)));
        return out.put("status",state).put("mode",audio.getRingerMode()).put("volumes",volumes).put("playing",tone!=null&&tone.isPlaying());
    }
}
