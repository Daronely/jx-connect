package org.jxconnect;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import org.json.*;
import java.io.ByteArrayOutputStream;

/** Visible, one-consent projection. Only the latest frame lives in memory. */
public final class MirrorService extends Service {
    private static volatile MirrorService current;
    private volatile String session;
    private volatile byte[] latest;
    private volatile boolean interactive;
    private volatile long demand;
    private volatile int screenW,screenH;
    private String ticket="",previous="";
    private long issued;
    static boolean controllable(String key,Rect bounds){
        MirrorService s=current;
        return s!=null&&key.equals(s.session)&&s.screenW==bounds.width()&&s.screenH==bounds.height()&&
            s.getSharedPreferences("trusted-v1",0).getBoolean("touch",false)&&RemoteTouch.ready();
    }
    static synchronized boolean consume(String key,String value){
        MirrorService s=current;
        if(s==null||!key.equals(s.session)||value.isEmpty()||SystemClock.elapsedRealtime()-s.issued>3000||
            !(value.equals(s.ticket)||value.equals(s.previous)))return false;
        s.previous=s.ticket="";return true;
    }
    private long captured;
    private Handler frames;
    private boolean scheduled;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private HandlerThread worker;
    private final Handler main=new Handler(Looper.getMainLooper());
    public IBinder onBind(Intent intent){return null;}
    static boolean running(String key){
        MirrorService s=current;
        return s!=null&&key.equals(s.session);
    }
    static void finish(String key){
        MirrorService s=current;
        if(s!=null&&key.equals(s.session)){s.session=null;s.stopSelf();}
    }
    static synchronized JSONObject frame(String key,boolean interactive)throws JSONException{
        MirrorService s=current;
        if(s==null||!key.equals(s.session))return new JSONObject().put("status","off");
        s.interactive=interactive;
        s.demand=SystemClock.elapsedRealtime();
        byte[] bytes=s.latest;
        if(bytes==null)return new JSONObject().put("status","waiting");
        JSONObject result=new JSONObject();
        if(RemoteTouch.ready()&&controllable(key,s.getSystemService(android.view.WindowManager.class).getMaximumWindowMetrics().getBounds())){
            s.previous=s.ticket;s.ticket=java.util.UUID.randomUUID().toString();s.issued=s.demand;
            result.put("ticket",s.ticket);
        }
        return result.put("status","ok").put("jpeg",android.util.Base64.encodeToString(bytes,android.util.Base64.NO_WRAP));
    }
    private void check(){
        LocalTools tools=LocalTools.active();
        if(tools==null||!tools.session.equals(session)||SystemClock.elapsedRealtime()-demand>60000||
                getSystemService(KeyguardManager.class).isKeyguardLocked()){stopSelf();return;}
        main.postDelayed(this::check,1500);
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        LocalTools tools=LocalTools.active();
        if(intent==null||"stop".equals(intent.getAction())||tools==null||!tools.session.equals(intent.getStringExtra("session"))){
            stopSelf();return START_NOT_STICKY;
        }
        if(current!=null)return START_NOT_STICKY;
        try{
            PendingIntent stop=PendingIntent.getService(this,76,new Intent(this,MirrorService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
            Notification n=new Notification.Builder(this,"sharing").setContentTitle("صفحه برای آیفون به اشتراک گذاشته شده")
                .setSmallIcon(android.R.drawable.ic_menu_view).setContentIntent(stop).setContentText("برای توقف لمس کن")
                .setOngoing(true).addAction(new Notification.Action.Builder(null,"توقف",stop).build()).build();
            if(Build.VERSION.SDK_INT>=29)startForeground(76,n,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            else startForeground(76,n);
            session=tools.session;
            Intent consent=intent.getParcelableExtra("consent");
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK,consent);
            projection.registerCallback(new MediaProjection.Callback(){
                @Override public void onCapturedContentResize(int w,int h){screenW=w;screenH=h;}
                @Override public void onStop(){session=null;stopSelf();}
            },main);
            android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();metrics.setTo(getResources().getDisplayMetrics());
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Rect bounds=getSystemService(android.view.WindowManager.class).getMaximumWindowMetrics().getBounds();
                metrics.widthPixels=bounds.width();metrics.heightPixels=bounds.height();
            }
            float ratio=Math.min(1f,1600f/Math.max(metrics.widthPixels,metrics.heightPixels));
            int w=Math.round(metrics.widthPixels*ratio),h=Math.round(metrics.heightPixels*ratio);
            worker=new HandlerThread("preview");worker.start();
            reader=ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,2);
            frames=new Handler(worker.getLooper());
            reader.setOnImageAvailableListener(source->{
                if(scheduled||session==null)return;
                scheduled=true;
                frames.postDelayed(()->{scheduled=false;capture(source);},Math.max(0,(interactive?115:265)-(SystemClock.elapsedRealtime()-captured)));
            },frames);
            display=projection.createVirtualDisplay("JX",w,h,metrics.densityDpi,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,null);
            if(display==null)throw new IllegalStateException();
            demand=SystemClock.elapsedRealtime();current=this;check();
        }catch(Exception e){stopSelf();}
        return START_NOT_STICKY;
    }
    private void capture(ImageReader source){
        try(Image image=source.acquireLatestImage()){
            long now=SystemClock.elapsedRealtime();
            if(image==null||session==null)return;
            captured=now;
            Image.Plane p=image.getPlanes()[0];
            int stride=p.getRowStride()/p.getPixelStride();
            Bitmap padded=Bitmap.createBitmap(stride,image.getHeight(),Bitmap.Config.ARGB_8888);
            padded.copyPixelsFromBuffer(p.getBuffer());
            Bitmap view=Bitmap.createBitmap(padded,0,0,image.getWidth(),image.getHeight());
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            if(view.compress(Bitmap.CompressFormat.JPEG,interactive?76:89,out))latest=out.toByteArray();
            if(view!=padded)view.recycle();
            padded.recycle();
        }catch(RuntimeException ignored){}
    }
    @Override public void onDestroy(){
        session=null;if(current==this)current=null;
        main.removeCallbacksAndMessages(null);
        if(display!=null)display.release();
        if(frames!=null)frames.removeCallbacksAndMessages(null);
        if(reader!=null)reader.close();
        if(worker!=null)worker.quitSafely();
        if(projection!=null)projection.stop();
        latest=null;super.onDestroy();
    }
}
