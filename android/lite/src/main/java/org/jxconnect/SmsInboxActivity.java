package org.jxconnect;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.Intent;
import java.io.OutputStream;
import android.graphics.Bitmap;
import android.net.*;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/** Small standalone APK entry point sharing the same TLS server and web inbox as the Compose app. */
public final class SmsInboxActivity extends Activity {
    private InboxHost host;
    private LinearLayout panel;
    private long requested;
    private boolean starting, dark, watching;

    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private TextView connection;

    private String shownCode;
    private android.content.SharedPreferences settings() { return getSharedPreferences("network", MODE_PRIVATE); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void stopHost() {
        watching = starting = false;
        SharingService active = SharingService.current;
        if (active != null) active.shutdown();
        stopService(new Intent(this,SharingService.class));
        host = null;
    }
    private void disconnect(boolean forget) {
        settings().edit().remove("auto").apply();
        if(forget)getSharedPreferences("desktop-v1",0).edit().clear().apply();
        if(forget)trust().edit().remove("storage").remove("edit").remove("clip").remove("touch").apply();
        if(forget)settings().edit().remove("remoteTrash").remove("callControl").remove("dial").remove("flash").remove("notes").remove("controls").apply();
        if (forget && host != null) host.revoke();
        if(forget || host==null || !host.hasBrowser())java.util.Arrays.fill(grantsNext,false);
        stopHost();
        status = forget ? "دسترسی ذخیره‌شده حذف شد." : "اشتراک پایان یافت.";
        render(true);
    }
    private TextView botLine;
    private boolean options;
    private final boolean[] grantsNext=new boolean[3];
    private void applyAccess(){
        if(host==null){
            android.content.SharedPreferences saved=getSharedPreferences("trusted-v1",0);
            if(saved.contains("browser"))saved.edit().putBoolean("contacts",grantsNext[0])
                .putBoolean("send",grantsNext[1]).putBoolean("media",grantsNext[2]).apply();
            return;
        }
        host.allowContacts(grantsNext[0]);
        host.allowReplies(grantsNext[1]);
        host.setGalleryAllowed(grantsNext[2]);
        host.persistAccess();
    }
    private boolean listenerAllowed(){
        return getSystemService(android.app.NotificationManager.class).isNotificationListenerAccessGranted(
            new android.content.ComponentName(this,NoticeAccess.class));
    }
    private String shownPermissions="";
    private String permissionState(){
        StringBuilder v=new StringBuilder();
        for(String permission:new String[]{Manifest.permission.READ_SMS,Manifest.permission.READ_CONTACTS,Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG,Manifest.permission.SEND_SMS,Manifest.permission.READ_PHONE_STATE,Manifest.permission.ANSWER_PHONE_CALLS,
            Manifest.permission.CALL_PHONE,Manifest.permission.CAMERA,Manifest.permission.READ_MEDIA_IMAGES,Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,Manifest.permission.READ_EXTERNAL_STORAGE})
            v.append(granted(permission)?'1':'0');
        return v.append(listenerAllowed()).append(NoticeAccess.connected()).append(RemoteTouch.ready())
          .append(android.os.Build.VERSION.SDK_INT>=30&&android.os.Environment.isExternalStorageManager())
          .append(android.os.Build.VERSION.SDK_INT>=31&&android.provider.MediaStore.canManageMedia(this))
          .append(LocalTools.active()!=null).toString();
    }
    private void syncPermissions(){
        if(foreground==this&&!shownPermissions.equals(permissionState()))render(showingCertificate);
    }
    private boolean showingCertificate;
    private String shownDesktop;
    private void access(int i,String name,String... permissions){
        boolean granted=false;
        for(String perm:permissions)if(granted(perm))granted=true;
        final boolean enabled=granted&&grantsNext[i];
        button((enabled?"✓  ":"○  ")+name+(granted&&!enabled?" · مجوز سیستم فعال":!granted&&grantsNext[i]?" · مجوز لازم است":""),()->{
            if(enabled){grantsNext[i]=false;applyAccess();render(false);return;}
            new android.app.AlertDialog.Builder(this).setTitle(name)
              .setMessage("این دسترسی برای آیفون ذخیره‌شده در اتصال‌های بعدی هم فعال بماند؟ ارسال پیامک هزینه دارد.")
              .setNegativeButton("لغو",null).setPositiveButton("فعال کن",(d,w)->requestPermissions(permissions,20+i)).show();
        });
    }
    private void chooseSim(){
        if(checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=0){
            requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE},24);return;
        }
        try{
            java.util.List<android.telephony.SubscriptionInfo> sims=getSystemService(android.telephony.SubscriptionManager.class).getActiveSubscriptionInfoList();
            java.util.ArrayList<String> labels=new java.util.ArrayList<>();
            java.util.ArrayList<Integer> ids=new java.util.ArrayList<>();
            labels.add("پیش‌فرض اندروید");ids.add(-1);
            if(sims!=null)for(android.telephony.SubscriptionInfo sim:sims){
                labels.add("سیم "+(sim.getSimSlotIndex()+1)+" · "+sim.getCarrierName());
                ids.add(sim.getSubscriptionId());
            }
            new android.app.AlertDialog.Builder(this).setTitle("ارسال از آیفون و تلگرام")
              .setSingleChoiceItems(labels.toArray(new String[0]),ids.indexOf(settings().getInt("sim",-1)),(d,n)->{
                settings().edit().putInt("sim",ids.get(n)).putString("simLabel",labels.get(n)).apply();
                d.dismiss();render(false);
              }).show();
        }catch(RuntimeException e){Toast.makeText(this,"فهرست سیم‌کارت در دسترس نیست",Toast.LENGTH_LONG).show();}
    }
    private void setAllNotices(boolean on){
        settings().edit().putBoolean("allNotices",on).apply();
        NoticeAccess.clear();
        render(false);
    }
    private void chooseApps(){
        android.content.pm.PackageManager pm=getPackageManager();
        java.util.Map<String,String> labels=new java.util.TreeMap<>();
        for(android.content.pm.ResolveInfo app:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){
            String pkg=app.activityInfo.packageName;
            if(!pkg.equals(getPackageName()))labels.put(pkg,app.loadLabel(pm).toString());
        }
        java.util.List<String> keys=new java.util.ArrayList<>(labels.keySet());
        keys.sort((x,y)->labels.get(x).compareToIgnoreCase(labels.get(y)));
        java.util.Set<String> selected=new java.util.HashSet<>(settings().getStringSet("apps",java.util.Collections.emptySet()));
        boolean[] checked=new boolean[keys.size()];
        String[] names=new String[keys.size()];
        for(int i=0;i<keys.size();i++){checked[i]=selected.contains(keys.get(i));names[i]=labels.get(keys.get(i));}
        new android.app.AlertDialog.Builder(this).setTitle("اعلان‌های قابل اشتراک")
          .setMultiChoiceItems(names,checked,(d,i,on)->{if(on)selected.add(keys.get(i));else selected.remove(keys.get(i));})
          .setPositiveButton("ذخیره",(d,w)->{
              settings().edit().putStringSet("apps",selected).apply();
              NoticeAccess.clear();render(false);
          }).setNegativeButton("لغو",null).show();
    }
    private android.content.SharedPreferences trust(){return getSharedPreferences("trusted-v1",0);}
    private boolean granted(String permission){return checkSelfPermission(permission)==0;}
    private void requestAll(){
        new android.app.AlertDialog.Builder(this).setTitle("فعال‌سازی دسترسی‌ها")
            .setMessage("خواندن و ارسال پیامک، مخاطبین، عکس و فیلم، سابقه و کنترل تماس، چراغ و اعلان‌های برنامه درخواست می‌شوند. ارسال پیامک و تماس ممکن است هزینه داشته باشد. دسترسی ویژه، ویرایش، لمس و تلگرام جداگانه‌اند.")
            .setNegativeButton("لغو",null).setPositiveButton("ادامه",(d,w)->{
                java.util.List<String> list=new java.util.ArrayList<>(java.util.Arrays.asList(
                  Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.SEND_SMS,
                  Manifest.permission.READ_CONTACTS,Manifest.permission.READ_CALL_LOG,Manifest.permission.READ_PHONE_STATE,
                  Manifest.permission.ANSWER_PHONE_CALLS,Manifest.permission.CALL_PHONE,Manifest.permission.CAMERA));
                if(android.os.Build.VERSION.SDK_INT>=33)Collections.addAll(list,Manifest.permission.POST_NOTIFICATIONS,Manifest.permission.READ_MEDIA_IMAGES,Manifest.permission.READ_MEDIA_VIDEO);
                else list.add(Manifest.permission.READ_EXTERNAL_STORAGE);
                if(android.os.Build.VERSION.SDK_INT>=34)list.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);
                requestPermissions(list.toArray(new String[0]),51);
            }).show();
    }
    private void finishPermissions(){
        grantsNext[0]=granted(Manifest.permission.READ_CONTACTS);
        grantsNext[1]=granted(Manifest.permission.SEND_SMS);
        grantsNext[2]=android.os.Build.VERSION.SDK_INT>=33?granted(Manifest.permission.READ_MEDIA_IMAGES)||granted(Manifest.permission.READ_MEDIA_VIDEO)||
            (android.os.Build.VERSION.SDK_INT>=34&&granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)):granted(Manifest.permission.READ_EXTERNAL_STORAGE);
        applyAccess();
        settings().edit().putBoolean("flash",granted(Manifest.permission.CAMERA)).putBoolean("dial",granted(Manifest.permission.CALL_PHONE))
            .putBoolean("history",granted(Manifest.permission.READ_CALL_LOG)).putBoolean("callControl",granted(Manifest.permission.ANSWER_PHONE_CALLS))
            .putBoolean("audio",true).putBoolean("controls",true).apply();
        options=true;setCall(granted(Manifest.permission.READ_PHONE_STATE));
        Toast.makeText(this,"موارد مجاز فعال شدند؛ دسترسی‌های ویژه را جداگانه بررسی کن.",Toast.LENGTH_LONG).show();
    }
    private long lastClip;
    private final android.content.ClipboardManager.OnPrimaryClipChangedListener clipListener=this::readClip;
    private void readClip(){
        LocalTools t=LocalTools.active();
        if(t==null||!hasWindowFocus()||!settings().getBoolean("notes",false)||!trust().getBoolean("clip",false))return;
        try{
            android.content.ClipboardManager cm=getSystemService(android.content.ClipboardManager.class);
            android.content.ClipDescription desc=cm.getPrimaryClipDescription();
            if(desc==null||desc.getTimestamp()<=lastClip||!desc.hasMimeType("text/*")||
               (desc.getExtras()!=null&&desc.getExtras().getBoolean("android.content.extra.IS_SENSITIVE")))return;
            android.content.ClipData clip=cm.getPrimaryClip();
            if(clip==null||clip.getItemCount()==0)return;
            CharSequence text=clip.getItemAt(0).getText();
            lastClip=desc.getTimestamp();
            if(text!=null&&text.length()<=900&&LocalTools.active()==t)t.androidClip=text.toString();
        }catch(RuntimeException ignored){}
    }
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus)readClip();}
    private void preferences(){

        label("آیفون من",19);
        boolean saved=getSharedPreferences("trusted-v1",0).contains("browser");
        label((saved?"یک دستگاه ذخیره شده":"بدون دستگاه ذخیره‌شده")+(host!=null && host.connected()?"  ·  متصل":"  ·  آفلاین"),16);
        if(saved)button("حذف آیفون و قطع دسترسی",()->new android.app.AlertDialog.Builder(this)
          .setMessage("دسترسی قبلی لغو شود؟ گواهی باقی می‌ماند.").setNegativeButton("لغو",null)
          .setPositiveButton("حذف",(d,w)->{options=false;
            if(host==null)getSharedPreferences("trusted-v1",0).edit().remove("browser").remove("contacts").remove("send").remove("media").apply();
            disconnect(true);}).show());
        label("دسترسی‌های آیفون ذخیره‌شده",19);
        access(0,"نمایش مخاطبین",Manifest.permission.READ_CONTACTS);
        access(1,"ارسال پیامک",Manifest.permission.SEND_SMS);
        access(2,"گالری عکس و فیلم",android.os.Build.VERSION.SDK_INT>=34?
          new String[]{Manifest.permission.READ_MEDIA_IMAGES,Manifest.permission.READ_MEDIA_VIDEO,Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED}:
          android.os.Build.VERSION.SDK_INT>=33?new String[]{Manifest.permission.READ_MEDIA_IMAGES,Manifest.permission.READ_MEDIA_VIDEO}:
          new String[]{Manifest.permission.READ_EXTERNAL_STORAGE});
        if(android.os.Build.VERSION.SDK_INT>=30){
            boolean direct=settings().getBoolean("remoteTrash",false);
            button((direct?"✓ ":"○ ")+"انتقال به سطل زباله فقط با تأیید آیفون",()->{
                settings().edit().putBoolean("remoteTrash",!direct).apply();render(false);
            });
            if(direct){
                label("دسترسی همهٔ فایل‌ها امکان تغییر مستقیم رسانه را می‌دهد. در صورت محدودیت سیستم، درخواست اندروید نمایش داده می‌شود. این مجوز به‌تنهایی مرور پوشه‌ها را فعال نمی‌کند.",14);
            }
        }
        boolean edit=trust().getBoolean("edit",false)&&granted(Manifest.permission.WRITE_CONTACTS);
        button((edit?"✓ ":"○ ")+"ویرایش و حذف مخاطبین از آیفون",()->{
            if(edit){trust().edit().remove("edit").apply();render(false);}
            else requestPermissions(new String[]{Manifest.permission.WRITE_CONTACTS},52);
        });
        if(android.os.Build.VERSION.SDK_INT>=34){
            boolean touch=trust().getBoolean("touch",false)&&RemoteTouch.ready();
            button((touch?"✓ ":"○ ")+"لمس از آیفون هنگام اشتراک کل صفحه",()->{
                if(touch){trust().edit().remove("touch").apply();render(false);return;}
                new android.app.AlertDialog.Builder(this).setTitle("کنترل لمسی")
                  .setMessage("هنگام پخش زنده، آیفون می‌تواند روی اندروید لمس و حرکت کند. فقط برای گوشی خودت روشن کن. توقف اشتراک، کنترل را قطع می‌کند.")
                  .setNegativeButton("لغو",null).setPositiveButton("فعال کن",(d,w)->{
                      trust().edit().putBoolean("touch",true).apply();
                      if(!RemoteTouch.ready())startActivityForResult(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS),43);
                      else render(false);
                  }).show();
            });
        }
        label("گوشی و اعلان‌ها",19);
        if(android.os.Build.VERSION.SDK_INT>=30){
            boolean files=android.os.Environment.isExternalStorageManager();
            button((files?"✓ ":"○ ")+"مدیریت فایل‌ها"+(files&&trust().getBoolean("storage",false)?" · ماندگار":""),
                ()->specialAccess(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION));
        }
        if(android.os.Build.VERSION.SDK_INT>=31)
            button((android.provider.MediaStore.canManageMedia(this)?"✓ ":"○ ")+"مدیریت رسانه",
                ()->specialAccess(android.provider.Settings.ACTION_REQUEST_MANAGE_MEDIA));
        boolean history=settings().getBoolean("history",false)&&checkSelfPermission(Manifest.permission.READ_CALL_LOG)==0;
        button((history?"✓ ":"○ ")+"۵۰۰ تماس اخیر",()->{
            if(history){settings().edit().putBoolean("history",false).apply();render(false);}
            else requestPermissions(new String[]{Manifest.permission.READ_CALL_LOG},25);
        });
        boolean audio=settings().getBoolean("audio",false);
        button((audio?"✓ ":"○ ")+"کنترل صدا و زنگ پیدا کردن گوشی",()->{
            settings().edit().putBoolean("audio",!audio).apply();
            if(audio && host!=null && host.getActions()!=null)host.getActions().handle("/audio",new org.json.JSONObject());
            render(false);
        });
        button((listenerAllowed()?"✓ ":"○ ")+"دسترسی اعلان‌ها"+(listenerAllowed()?(NoticeAccess.connected()?" · متصل":" · در انتظار سرویس"):""),()->startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        boolean all=settings().getBoolean("allNotices",false);
        button((all?"✓ ":"○ ")+"اعلان همهٔ برنامه‌ها",()->{
            if(all){setAllNotices(false);return;}
            new android.app.AlertDialog.Builder(this).setTitle("همهٔ برنامه‌ها")
              .setMessage("اعلان‌های فعلی و آیندهٔ برنامه‌ها برای آیفون تأییدشده قابل مشاهده می‌شوند. اگر ارسال اعلان تلگرام را روشن کرده‌ای، متن اعلان‌های جدید از مسیر ربات نیز می‌گذرد.")
              .setPositiveButton("فعال کن",(d,w)->setAllNotices(true)).setNegativeButton("لغو",null).show();
        });
        if(!all)button("انتخاب برنامه‌های اعلان · "+settings().getStringSet("apps",java.util.Collections.emptySet()).size(),this::chooseApps);
        label("برای دیدن اعلان‌ها، مجوز سیستم و همهٔ برنامه‌ها یا فهرست انتخابی را فعال کن. پاسخ و حذف روی اندروید اعمال می‌شود.",14);
        toolsPanel();
        label("پیامک و تماس",19);
        button("ارسال با "+settings().getString("simLabel","پیش‌فرض اندروید"),this::chooseSim);
        boolean local=settings().getBoolean("callsLocal",false)&&granted(Manifest.permission.READ_PHONE_STATE);
        button((local?"✓ ":"○ ")+"هشدار تماس روی آیفون",()->{
            if(!local)requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE},23);
            else setCall(false);
        });
        if(local){
            boolean control=settings().getBoolean("callControl",false)&&checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS)==0;
            button((control?"✓ ":"○ ")+"پاسخ، رد و قطع تماس از آیفون · صدا روی اندروید",()->{
                if(!control)requestPermissions(new String[]{Manifest.permission.ANSWER_PHONE_CALLS},41);
                else{settings().edit().remove("remoteTrash").remove("callControl").apply();render(false);}
            });
        }
        botLine=new TextView(this);
        botLine.setTextColor(dark?0xffc7dcff:0xff254676);
        panel.addView(botLine);
        button("تنظیمات تلگرام",this::telegram);
        if(host==null && !watching)alerts();
        boolean auto=settings().getBoolean("auto",false);
        button((auto?"✓ ":"○ ")+"شروع خودکار برای آیفون ذخیره‌شده",()->{
            settings().edit().putBoolean("auto",!auto).apply();render(false);});
    }
    private void specialAccess(String action){
        try{startActivityForResult(new Intent(action,android.net.Uri.parse("package:"+getPackageName())),43);}
        catch(RuntimeException e){android.widget.Toast.makeText(this,"این تنظیم در دستگاه موجود نیست",1).show();}
    }
    @Override protected void onResume(){super.onResume();foreground=this;syncPermissions();getSystemService(android.content.ClipboardManager.class).addPrimaryClipChangedListener(clipListener);}
    @Override protected void onPause(){foreground=null;getSystemService(android.content.ClipboardManager.class).removePrimaryClipChangedListener(clipListener);super.onPause();}
    static volatile SmsInboxActivity foreground;
    private void setCall(boolean on){
        settings().edit().putBoolean("callsLocal",on).apply();
        SharingService active=SharingService.current;
        if(active!=null)active.monitorCalls();
        render(false);
    }
    @Override public void onBackPressed(){
        if(options){options=false;render(false);}else super.onBackPressed();
    }
    private boolean wasConnected, fresh;
    private void tick() {
        syncPermissions();
        SharingService service = SharingService.current;
        InboxHost active = service == null ? null : service.host;
        if (active != host || (starting && android.os.SystemClock.elapsedRealtime()-requested>4800)
            || (watching && !starting && service == null)) {
            if(host!=null)java.util.Arrays.fill(grantsNext,false);
            if(active!=null && active.hasBrowser()){
                android.content.SharedPreferences saved=getSharedPreferences("trusted-v1",0);
                grantsNext[0]=saved.getBoolean("contacts",false);grantsNext[1]=saved.getBoolean("send",false);grantsNext[2]=saved.getBoolean("media",false);
            }
            host = active;
            if(host!=null){
                grantsNext[0]|=host.contactsEnabled();grantsNext[1]|=host.repliesEnabled();grantsNext[2]|=host.getGalleryAllowed();
                applyAccess();
            }
            wasConnected=false;
            starting = false;
            watching = service != null;
            if (service != null) router = service.router;
            status = watching ? "در انتظار شبکه؛ اشتراک در پس‌زمینه روشن است." : "اشتراک متوقف شد.";
            render(host == null || (!fresh && !host.hasBrowser()));
            if(host!=null) fresh=false;
        }
        if (host != null) {
            LocalTools local=LocalTools.active();
            if(local!=null&&displayedScreen!=MirrorService.running(local.session))render(false);
            if (host.connected() != wasConnected) { wasConnected=host.connected(); render(false); }
            if (botLine!=null && service!=null) botLine.setText("تلگرام   ·   "+(service.bot==null?"غیرفعال":service.bot.check));
            if (!java.util.Objects.equals(shownDesktop,host.desktopCode())||!java.util.Objects.equals(shownCode,host.pendingCode())) render(false);
            if(connection!=null)connection.setText(host.connected() ? "●  صندوق متصل است" : "○  آمادهٔ اتصال آیفون");
        }
        handler.postDelayed(this::tick,900);
    }

    private String pendingKey;
    private void alerts() {
        android.content.SharedPreferences prefs = getSharedPreferences("alerts", MODE_PRIVATE);
        if (prefs.contains("key")) {
            if (checkSelfPermission(Manifest.permission.RECEIVE_SMS) != PackageManager.PERMISSION_GRANTED) {
                button("بازگرداندن مجوز هشدار ایمیلی", () -> {
                    pendingKey = prefs.getString("key",null);
                    requestPermissions(new String[]{Manifest.permission.RECEIVE_SMS},3);
                });
                return;
            }
            int last = prefs.getInt("last", -1);
            label(last == -1 ? "هشدار ایمیلی فعال است" : last == 202 ? "آخرین هشدار به سرور ایمیل سپرده شد" :
                last == 429 ? "هشدارهای نزدیک به هم ادغام شدند" : "ارسال آخرین هشدار ناموفق بود", 15);
            button("خاموش کردن هشدار ایمیلی", () -> {
                new android.app.AlertDialog.Builder(this).setMessage("کد ذخیره‌شده پاک شود؟ برای فعال‌سازی دوباره به کد نیاز داری.")
                    .setNegativeButton("لغو",null).setPositiveButton("خاموش", (d,w) -> {
                        prefs.edit().clear().apply();
                        render(true);
                    }).show();
            });
            return;
        }
        button("فعال‌سازی هشدار ایمیلی", () -> {
            EditText field = new EditText(this);
            field.setInputType(129);
            field.setHint("کد خصوصی هشدار");
            new android.app.AlertDialog.Builder(this).setTitle("هشدار ایمیلی")
                .setMessage("با دریافت هر پیامک، حتی پس از قطع اشتراک، فقط خبر رسیدن پیام از اینترنت ارسال می‌شود. برای توقف، هشدار را خاموش کن.")
                .setView(field).setNegativeButton("لغو", null)
                .setPositiveButton("فعال‌سازی", (dialog, which) -> {
                    String value = field.getText().toString().trim();
                    if (!value.matches("[a-f0-9]{40}")) {
                        Toast.makeText(this, "کد معتبر نیست", Toast.LENGTH_LONG).show();
                        return;
                    }
                    pendingKey = value;
                    if (checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED) enableAlerts();
                    else requestPermissions(new String[]{Manifest.permission.RECEIVE_SMS}, 3);
                }).show();
        });
    }
    private void enableAlerts() {
        if (pendingKey == null) return;
        getSharedPreferences("alerts", MODE_PRIVATE).edit().putString("key", pendingKey).apply();
        pendingKey = null;
        render(true);
    }
    private String router;
    private String status = "آیفون به کدام شبکه وصل است؟";

    private void chooseRouter() {
        Set<String> suggestions = new LinkedHashSet<>();
        try {
            for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                String name = network.getName();
                if (!name.matches("(?i)(ap|wlan|swlan|softap|wifi|bridge|br|wl|hotspot).*")) continue;
                for (InetAddress addr : Collections.list(network.getInetAddresses())) {
                    if (addr instanceof Inet4Address && addr.isSiteLocalAddress()) suggestions.add(addr.getHostAddress());
                }
            }
        } catch (Exception ignored) {
            // Some devices hide tethering interfaces. The Router field still works.
        }
        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.VERTICAL);
        choices.setPadding(36, 12, 36, 12);
        EditText field = new EditText(this);
        field.setHint("Router IPv4");
        field.setText(settings().getString("router",""));
        field.setTextDirection(android.view.View.TEXT_DIRECTION_LTR);
        field.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        field.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789.۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩"));
        choices.addView(field);
        for (String address : suggestions) {
            Button option = new Button(this);
            option.setText(address);
            option.setOnClickListener(v -> field.setText(address));
            choices.addView(option);
        }
        new android.app.AlertDialog.Builder(this).setTitle("هات‌اسپات اندروید")
            .setMessage("در آیفون Settings → Wi-Fi → ⓘ را باز کن. عدد Router را انتخاب یا وارد کن. از IP Address آیفون استفاده نکن.")
            .setView(choices).setNegativeButton("لغو", null)
            .setPositiveButton("اتصال", (dialog, which) -> {
                String ip = HotspotAddress.parse(field.getText().toString());
                if (ip == null) {
                    status = "آدرس خصوصی Router را دوباره بررسی کن.";
                    render(true);
                } else begin(ip);
            }).show();
    }

    private void begin(String address) {
        router = address;
        if (checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) startHost();
        else requestPermissions(new String[]{Manifest.permission.READ_SMS}, 1);
    }
    @Override public void onCreate(Bundle state) { super.onCreate(state);
        dark = (getResources().getConfiguration().uiMode & 48) == 32;
        getWindow().getDecorView().setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        android.content.SharedPreferences saved=getSharedPreferences("trusted-v1",0);
        if(saved.contains("browser")){
            grantsNext[0]=saved.getBoolean("contacts",false);grantsNext[1]=saved.getBoolean("send",false);grantsNext[2]=saved.getBoolean("media",false);
        }
        render(true);
        if (SharingService.current != null) {
            watching = true;
            status = "در انتظار شبکه…";
            render(true);
        }
        if (SharingService.current == null && settings().getBoolean("auto",false) && getSharedPreferences("trusted-v1",MODE_PRIVATE).contains("browser")
                && checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
            watching = true;
            router = settings().getBoolean("mode",false) ? settings().getString("router",null) : null;
            startHost();
        }
        tick(); }
    private void label(String value, int size) {
        TextView text = new TextView(this); text.setText(value); text.setTextSize(size); text.setGravity(Gravity.CENTER);
        text.setTextColor(dark ? 0xffe6efff : 0xff173153);
        text.setPadding(dp(6),dp(6),dp(6),dp(6));
        if(size>=19){
            text.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            text.setGravity(Gravity.START);
            text.setPadding(dp(8),dp(19),dp(8),dp(6));
            text.setTextColor(dark?0xff93d7ff:0xff244777);
        }else if(size<=14){
            text.setGravity(Gravity.START);text.setTextColor(dark?0xffabc2de:0xff506580);
        }
        panel.addView(text,-1,-2);
    }
    private void button(String value, Runnable action) {
        Button b = new Button(this); b.setText(value); b.setOnClickListener(v -> action.run());
        b.setAllCaps(false); b.setTextSize(15);
        b.setTextColor(dark ? 0xffc7e1ff : 0xff1157a7);
        boolean primary=value.startsWith("شروع با")||value.startsWith("دسترسی‌ها")||value.startsWith("تأیید ماندگار");
        boolean enabled=value.startsWith("✓");
        boolean danger=value.startsWith("قطع")||value.startsWith("حذف")||value.startsWith("توقف");
        b.setGravity(primary?Gravity.CENTER:Gravity.START|Gravity.CENTER_VERTICAL);
        b.setPadding(dp(18),dp(12),dp(18),dp(12));b.setMinHeight(dp(52));
        b.setBackgroundTintList(null);
        if(primary)b.setTextColor(0xffffffff);
        else if(enabled)b.setTextColor(dark?0xff6ee7c5:0xff006954);
        else if(danger)b.setTextColor(dark?0xffff99aa:0xffb12343);
        android.graphics.drawable.GradientDrawable surface = new android.graphics.drawable.GradientDrawable();
        surface.setCornerRadius(dp(18)); surface.setColor(dark ? 0xff213651 : 0xffffffff);
        if(enabled)surface.setColor(dark?0xff123934:0xffe3faf3);
        if(primary)surface.setColors(new int[]{0xff1762df,0xff3946c7});
        else surface.setStroke(dp(1),enabled?0x6606b188:0x183784bf);
        surface.setOrientation(android.graphics.drawable.GradientDrawable.Orientation.TL_BR);
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x334bafff),surface,null));
        b.setStateListAnimator(null);b.setElevation(dp(1));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1,-2);
        params.setMargins(0,dp(5),0,dp(5));
        panel.addView(b,params);
    }
    private void pairTiles(int first,int iconA,int iconB){
        LinearLayout row=new LinearLayout(this);
        for(int i=0;i<2;i++){
            Button b=(Button)panel.getChildAt(first);
            panel.removeViewAt(first);
            android.graphics.drawable.Drawable icon=getDrawable(i==0?iconA:iconB).mutate();
            icon.setTint(dark?0xff83ceff:0xff1762ce);icon.setBounds(0,0,dp(24),dp(24));
            b.setCompoundDrawables(null,icon,null,null);b.setCompoundDrawablePadding(dp(5));
            b.setGravity(Gravity.CENTER);b.setTextSize(14);b.setPadding(dp(6),dp(10),dp(6),dp(10));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);
            lp.setMargins(dp(3),dp(4),dp(3),dp(4));row.addView(b,lp);
        }
        panel.addView(row,first,new LinearLayout.LayoutParams(-1,-2));
    }
    private void render(boolean certificate) {
        showingCertificate=certificate;
        shownPermissions=permissionState();
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        if(android.os.Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            scroll.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets safe=insets.getInsets(android.view.WindowInsets.Type.systemBars()|
                    android.view.WindowInsets.Type.displayCutout()|android.view.WindowInsets.Type.ime());
                v.setPadding(safe.left,safe.top,safe.right,safe.bottom);
                return insets;
            });
            scroll.setClipToPadding(true);
        }
        panel = new LinearLayout(this); panel.setOrientation(LinearLayout.VERTICAL); panel.setPadding(dp(16),dp(12),dp(16),dp(24)); panel.setGravity(Gravity.CENTER_HORIZONTAL);
        android.view.View previous=getWindow().getDecorView().findViewWithTag("jx-options");
        int position=previous==null?0:previous.getScrollY();
        if(options)scroll.setTag("jx-options");
        scroll.addView(panel); setContentView(scroll);
        if(options&&position>0)scroll.post(()->scroll.scrollTo(0,position));
        scroll.setBackgroundColor(dark ? 0xff101b2c : 0xffeef4fc);
        TextView title=new TextView(this);
        title.setText(options?"تنظیمات":"JX Connect");
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TR_BL,
            dark?new int[]{0xff103b64,0xff1e2763}:new int[]{0xff0958c5,0xff3731a1});
        bg.setCornerRadius(dp(26));title.setBackground(bg);
        android.text.SpannableString summary=new android.text.SpannableString(title.getText()+"\n"+
            (options?"مجوزها و ابزارهای گوشی":host==null?"شبکهٔ محلی   /   "+android.os.Build.MODEL:
            host.connected()?"●   آیفون متصل است":"○   منتظر آیفون"));
        summary.setSpan(new android.text.style.RelativeSizeSpan(.52f),title.length()+1,summary.length(),0);
        summary.setSpan(new android.text.style.ForegroundColorSpan(0xffbce6ff),title.length()+1,summary.length(),0);
        title.setText(summary);
        android.graphics.drawable.Drawable brand=getDrawable(org.jxconnect.inbox.R.mipmap.launcher);
        brand.setBounds(0,0,dp(50),dp(50));title.setCompoundDrawablePadding(dp(12));
        title.setCompoundDrawablesRelative(brand,null,null,null);
        title.setTextSize(27);title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setTextColor(0xffffffff);
        title.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        title.setPadding(dp(20),dp(12),dp(20),dp(12));
        panel.addView(title,-1,-2);
        panel.setAlpha(.85f);panel.animate().alpha(1f).setDuration(160).start();
        button("همهٔ دسترسی‌ها",this::requestAll);
        button(options?"بازگشت به اتصال":"تنظیمات",()->{options=!options;render(false);});
        pairTiles(1,android.R.drawable.ic_lock_lock,options?android.R.drawable.ic_menu_revert:android.R.drawable.ic_menu_preferences);
        shownDesktop=host==null?null:host.desktopCode();
        shownCode = host==null?null:host.pendingCode();
        if(options){preferences();return;}

        if (watching && host == null && !starting) button("پایان انتظار", () -> disconnect(false));


        if (watching && host == null && !starting) { label(status,16); return; }
        if (host == null) {
            label(status, 17);
            if (!starting) {
                if (settings().contains("mode")) button("شروع با شبکهٔ قبلی", () ->
                    begin(settings().getBoolean("mode", false) ? settings().getString("router", null) : null));
                button("هات‌اسپات همین گوشی", this::chooseRouter);
                button("وای‌فای مشترک با مودم", () -> begin(null));
            }
            return;
        }
        botLine=null;

        connection = new TextView(this);
        connection.setTextColor(dark ? 0xff79e6c6 : 0xff00765d);
        connection.setText(host.connected() ? "●  صندوق متصل است" : "○  آمادهٔ اتصال آیفون");
        if(!host.connected())panel.addView(connection);
        if(host.hasBrowser()){
            InboxHost target=host;
            if(shownDesktop!=null){
                String expected=shownDesktop;
                button("تأیید ویندوز · "+expected,()->new android.app.AlertDialog.Builder(this)
                    .setTitle(expected).setMessage("کد را با JX Connect ویندوز مقایسه کن. رایانه به ابزارهای فعال همین گوشی دسترسی خواهد داشت.")
                    .setNegativeButton("رد",(d,w)->{target.forgetDesktop();render(false);})
                    .setPositiveButton("تأیید رایانه",(d,w)->{if(target==host)target.approveDesktop(expected);render(false);}).show());
            }else if(host.hasDesktop())button("قطع دسترسی رایانهٔ ذخیره‌شده",()->{target.forgetDesktop();render(false);});
            else button("اتصال ویندوز",()->{
                target.inviteDesktop();
                new android.app.AlertDialog.Builder(this).setTitle("اتصال رایانه · دو دقیقه")
                  .setMessage("با کابل، در نصاب ویندوز «اتصال با USB» را بزن. برای اتصال دستی، روی ویندوز نشانی زیر را باز کن، گواهی را با اثر انگشت مقایسه کن و فقط در صورت تطابق اعتماد کن. سپس IP را در برنامه وارد کن.\n"+
                    target.getCheckLink().replace("/check","/jx.cer")+"\nSHA-256\n"+target.getFingerprint()+"\nIP   "+target.getIp())
                  .setPositiveButton("بستن",null).show();
            });
        }
        if(LocalTools.active()!=null){
            label("دسترسی سریع",19);
            shareShortcuts();
        }
        shownCode = host.pendingCode();
        if (shownCode != null) {
            String code = shownCode;
            button("تأیید ماندگار آیفون  ·  " + code, () ->
                new android.app.AlertDialog.Builder(this).setTitle(code)
                  .setMessage("فقط اگر این کد روی آیفون خودت دیده می‌شود تأیید کن. این آیفون در اشتراک‌های بعدی هم صندوق را می‌خواند.")
                  .setNegativeButton("لغو",null).setPositiveButton("کد یکسان است", (d,w) -> {
                      if (host != null && !host.approve(code)) Toast.makeText(this,"کد منقضی شد",Toast.LENGTH_LONG).show();
                      render(false);
                  }).show());
        }
        label((router == null ? "Wi-Fi   " : "Router   ") + host.getIp(), 17);
        if (certificate || (!host.hasBrowser() && !host.connected())) label(certificate ? "کد را با دوربین آیفون باز کن تا اتصال بررسی شود." : "QR صندوق را با دوربین آیفون باز کن.", 18);
        if (!certificate && host.hasBrowser()) {
            label("آیفون ذخیره شده است. برنامه را روی آیفون باز کن.",16);
            button("QR جدید برای اتصال دوباره یا تعویض آیفون",()->{
                InboxHost expected=host;
                new android.app.AlertDialog.Builder(this).setTitle("تعویض آیفون؟")
                  .setMessage("دسترسی قبلی و مجوزهای این نشست قطع می‌شوند. گواهی و تنظیمات تلگرام می‌مانند.")
                  .setNegativeButton("لغو",null).setPositiveButton("ساخت QR",(d,w)->{
                    SharingService s=SharingService.current;
                    if(s!=null && s.host==expected){fresh=true;s.replacePhone(expected);}
                  }).show();
            });
        } else if (certificate || !host.connected()) try {
            BitMatrix matrix = new MultiFormatWriter().encode(certificate ? host.getCheckLink() : host.getWebLink(), BarcodeFormat.QR_CODE, 400,400);
            int[] pixels = new int[160000];
            for(int i=0;i<pixels.length;i++) pixels[i]=matrix.get(i%400,i/400)?0xff000000:0xffffffff;
            ImageView image = new ImageView(this);
            image.setImageBitmap(Bitmap.createBitmap(pixels,400,400,Bitmap.Config.ARGB_8888));
            int side = Math.min(getResources().getDisplayMetrics().widthPixels - 60,
                (int)(310 * getResources().getDisplayMetrics().density));
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            panel.addView(image, side, side);
        } catch(Exception failure) { label("نمایش QR ممکن نشد.",16); }
        if (certificate) {
            label(host.getCheckLink(), 15);
            label("اگر قبلاً به همین گواهی اعتماد کرده‌ای، مستقیم کد دوم را باز کن.", 16);
        }
        if (certificate) button("ذخیرهٔ گواهی برای انتقال دستی", () -> {
            Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/pkix-cert")
                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, "JX-Connect.cer");
            startActivityForResult(save, 2);
        });
        if(certificate) label("SHA-256\n"+host.getFingerprint(),14);
        button(certificate?"گواهی نصب شده؛ نمایش QR صندوق":"نمایش QR گواهی",()->render(!certificate));
        button("قطع دسترسی",()->disconnect(false));
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if(request==43){render(false);return;}
        if(request==42){
            LocalTools tools=LocalTools.active();
            if(tools!=null&&tools.session.equals(pendingSession)&&android.os.Environment.isExternalStorageManager())tools.tree.shareStorage();
            pendingSession=null;render(false);return;
        }
        if(request==35){
            LocalTools tools=LocalTools.active();
            if(tools!=null&&tools.session.equals(pendingSession)&&result==RESULT_OK&&data!=null&&data.getData()!=null&&android.provider.DocumentsContract.isTreeUri(data.getData())){
                trust().edit().remove("storage").apply();tools.tree.set(data.getData());
                pendingSession=null;render(false);
            }
            return;
        }
        if(request==33||request==34){
            LocalTools tools=LocalTools.active();
            if(result!=RESULT_OK||data==null||tools==null||!tools.session.equals(pendingSession))return;
            pendingSession=null;
            if(request==34){
                startForegroundService(new Intent(this,MirrorService.class).putExtra("consent",data).putExtra("session",tools.session));
                handler.postDelayed(()->render(false),900);
            }else{
                java.util.List<Uri> uris=new java.util.ArrayList<>();
                if(data.getData()!=null)uris.add(data.getData());
                android.content.ClipData clips=data.getClipData();
                if(clips!=null)for(int i=0;i<Math.min(30,clips.getItemCount());i++){
                    Uri u=clips.getItemAt(i).getUri();if(u!=null)uris.add(u);
                }
                new Thread(()->{
                    tools.select(uris);
                    runOnUiThread(()->{
                        if(isFinishing()||isDestroyed())return;
                        Toast.makeText(this,tools.count()+" فایل · حداکثر ۳۰ فایل، هرکدام تا ۶۴ مگابایت",Toast.LENGTH_LONG).show();
                        render(false);
                    });
                }).start();
            }
            return;
        }

        if(request != 2 || result != RESULT_OK || data == null || data.getData() == null || host == null) return;
        try(OutputStream stream = getContentResolver().openOutputStream(data.getData())) {
            if(stream == null) throw new java.io.IOException();
            stream.write(host.getCertificate());
        } catch(Exception error) { Toast.makeText(this, "ذخیرهٔ گواهی انجام نشد.", Toast.LENGTH_LONG).show(); }
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grants) {
        super.onRequestPermissionsResult(code,permissions,grants);
        if (code == 8) { launchSharing(); return; }
        if (code == 9) {
            SharingService service = SharingService.current;
            if (service != null) service.restartBot();
            telegram();
            return;
        }
        if(code==51){finishPermissions();return;}
        if(code==52){trust().edit().putBoolean("edit",granted(Manifest.permission.WRITE_CONTACTS)).apply();render(false);return;}
        if(code==41){
            settings().edit().putBoolean("callControl",grants.length>0&&grants[0]==0).apply();
            render(false);return;
        }
        if(code==36){render(false);return;}
        if(code==31||code==32){
            settings().edit().putBoolean(code==31?"dial":"flash",grants.length>0&&grants[0]==0).apply();
            render(false);return;
        }
        if(code==25){
            boolean allowed=checkSelfPermission(Manifest.permission.READ_CALL_LOG)==0;
            settings().edit().putBoolean("history",allowed).apply();
            if(!allowed)Toast.makeText(this,"اندروید دسترسی به تاریخچه را نداد.",Toast.LENGTH_LONG).show();
            render(false);return;
        }
        if(code>=20 && code<=24){
            boolean ok=false;
            for(int g:grants)if(g==0)ok=true;
            if(code==24){if(ok)chooseSim();return;}
            if(code==23){setCall(ok);return;}
            grantsNext[code-20]=ok;
            applyAccess();render(false);return;
        }
        if (code == 3) {
            if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) enableAlerts();
            else { pendingKey = null; Toast.makeText(this, "مجوز دریافت پیامک داده نشد", Toast.LENGTH_LONG).show(); }
            return;
        }
        if(code==1 && grants.length>0 && grants[0]==PackageManager.PERMISSION_GRANTED) startHost();
        else {status="اجازهٔ خواندن پیامک داده نشد."; render(true);}
    }
    private String pendingSession;
    private boolean displayedScreen;
    private void toolsPanel(){
        label("تماس و ابزارهای آیفون",19);
        boolean dial=settings().getBoolean("dial",false)&&checkSelfPermission(Manifest.permission.CALL_PHONE)==0;
        button((dial?"✓ ":"○ ")+"تماس از آیفون با سیم‌کارت اندروید",()->{
            if(dial){settings().edit().putBoolean("dial",false).apply();render(false);return;}
            new android.app.AlertDialog.Builder(this).setTitle("اجازهٔ تماس هزینه‌دار")
                .setMessage("آیفون تأییدشده می‌تواند با تأیید روی آیفون، از این گوشی تماس بگیرد. صدای تماس روی اندروید می‌ماند.")
                .setPositiveButton("اجازه می‌دهم",(d,w)->requestPermissions(new String[]{Manifest.permission.CALL_PHONE},31))
                .setNegativeButton("لغو",null).show();
        });
        boolean flash=settings().getBoolean("flash",false)&&checkSelfPermission(Manifest.permission.CAMERA)==0;
        button((flash?"✓ ":"○ ")+"چراغ‌قوه از آیفون",()->{
            if(flash){
                LocalTools t=LocalTools.active();
                try{if(t!=null)t.handle(new org.json.JSONObject().put("op","torch").put("on",false));}catch(Exception ignored){}
                settings().edit().putBoolean("flash",false).apply();render(false);
            }else requestPermissions(new String[]{Manifest.permission.CAMERA},32);
        });
        boolean controls=settings().getBoolean("controls",false);
        button((controls?"✓ ":"○ ")+"درخواست تنظیمات وای‌فای و بلوتوث",()->{
            settings().edit().putBoolean("controls",!controls).apply();render(false);
        });
        if(dial && checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=0)
            button("اجازهٔ نمایش خط‌های تماس در آیفون",()->requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE},36));
        shareShortcuts();
    }
    private void shareShortcuts(){
        LocalTools tools=LocalTools.active();
        if(tools==null){label("برای اشتراک صفحه، فایل و متن ابتدا آیفون ذخیره‌شده را وصل کن.",14);return;}
        boolean notes=settings().getBoolean("notes",false);
        int first=panel.getChildCount();
        if(notes)noteButton(tools);
        else button("فعال‌سازی متن مشترک",()->{settings().edit().putBoolean("notes",true).apply();render(false);});
        boolean screen=MirrorService.running(tools.session);
        displayedScreen=screen;
        button(screen?"توقف اشتراک صفحه":"نمایش صفحهٔ اندروید روی آیفون",()->{
            if(screen){MirrorService.finish(tools.session);render(false);return;}
            pendingSession=tools.session;
            startActivityForResult(getSystemService(android.media.projection.MediaProjectionManager.class).createScreenCaptureIntent(),34);
        });
        pairTiles(first,android.R.drawable.ic_menu_edit,android.R.drawable.ic_menu_view);
        label("دیدن صفحه با مجوز هر بار اندروید است. پس از یک دقیقه بدون درخواست یا هنگام قفل متوقف می‌شود.",14);
        first=panel.getChildCount();
        if(android.os.Build.VERSION.SDK_INT>=30)button("مرور حافظهٔ مشترک تا پایان نشست",()->
            new android.app.AlertDialog.Builder(this).setTitle("دسترسی به همهٔ فایل‌ها")
            .setMessage("این مجوز در اندروید می‌ماند. آیفون تأییدشده تا توقف اشتراک می‌تواند پوشه‌ها و فایل‌های حافظهٔ مشترک را بخواند. برای دسترسی محدود، یک پوشه انتخاب کن.")
            .setNegativeButton("لغو",null).setPositiveButton("اشتراک در این نشست",(dialog,which)->{
                if(tools!=LocalTools.active())return;
                if(android.os.Environment.isExternalStorageManager()){tools.tree.shareStorage();render(false);return;}
                pendingSession=tools.session;
                try{startActivityForResult(new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,android.net.Uri.parse("package:"+getPackageName())),42);}
                catch(RuntimeException e){pendingSession=null;android.widget.Toast.makeText(this,"از انتخاب پوشه استفاده کن",1).show();}
            }).show());
        button(tools.tree.stamp().isEmpty()?"اشتراک پوشه با آیفون":"تغییر پوشهٔ مشترک",()->{
            pendingSession=tools.session;
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION),35);
        });
        if(android.os.Build.VERSION.SDK_INT>=30)pairTiles(first,android.R.drawable.ic_menu_save,android.R.drawable.ic_menu_agenda);
        if(android.os.Build.VERSION.SDK_INT>=30&&android.os.Environment.isExternalStorageManager()){
            boolean persistent=trust().getBoolean("storage",false);
            button((persistent?"✓ ":"○ ")+"اشتراک حافظه در اتصال‌های بعدی",()->{
                trust().edit().putBoolean("storage",!persistent).apply();
                if(persistent)tools.tree.set(null);else tools.tree.shareStorage();
                render(false);
            });
        }
        if(!tools.tree.stamp().isEmpty()||trust().getBoolean("storage",false))button("توقف اشتراک پوشه",()->{
            trust().edit().remove("storage").apply();tools.tree.set(null);render(false);
        });
        button("انتخاب فایل برای آیفون · "+tools.count(),()->{
            pendingSession=tools.session;
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true),33);
        });
        if(tools.count()>0)button("لغو اشتراک فایل‌ها",()->{tools.select(Collections.emptyList());render(false);});
        button((notes?"✓ ":"○ ")+"متن و لینک مشترک",()->{
            settings().edit().putBoolean("notes",!notes).apply();
            synchronized(tools){tools.note="";tools.androidClip="";}
            render(false);
        });
        if(notes){
            boolean automatic=trust().getBoolean("clip",false);
            button((automatic?"✓ ":"○ ")+"دریافت آخرین کپی هنگام بازگشت به JX",()->{
                trust().edit().putBoolean("clip",!automatic).apply();readClip();render(false);
            });
        }
    }
    private void noteButton(LocalTools tools){
        button("مشاهده، چسباندن یا کپی متن",()->{
            EditText field=new EditText(this);
            field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(900)});
            synchronized(tools){field.setText(tools.note);}
            android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle("متن مشترک · این نشست").setView(field)
                .setPositiveButton("اشتراک",(d,w)->{synchronized(tools){if(LocalTools.active()==tools)tools.note=field.getText().toString();}})
                .setNeutralButton("کپی",(d,w)->getSystemService(android.content.ClipboardManager.class)
                    .setPrimaryClip(android.content.ClipData.newPlainText("JX",field.getText().toString())))
                .setNegativeButton("لغو",null).create();
            dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
            dialog.show();
        });
    }
    private void telegram() { TelegramSettings.show(this); }
    private void startHost() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != 0
            && !settings().contains("asked")) {
            settings().edit().putBoolean("asked",true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},8);
        } else launchSharing();
    }
    private void launchSharing() {
        starting = watching = true;
        requested = android.os.SystemClock.elapsedRealtime();
        status = "در حال شروع اشتراک در پس‌زمینه…";
        try { startForegroundService(new Intent(this,SharingService.class).putExtra("router",router)); }
        catch (RuntimeException e) { starting = watching = false; status = "شروع سرویس ممکن نشد. برنامه را باز نگه دار و دوباره امتحان کن."; }
        render(true);
    }
    @Override public void onDestroy() { handler.removeCallbacksAndMessages(null); super.onDestroy(); }
}
