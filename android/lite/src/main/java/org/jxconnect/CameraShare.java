package org.jxconnect;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.hardware.Camera;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.json.JSONObject;

/** Camera is open only while this explicitly launched, visible activity is resumed. */
@SuppressWarnings("deprecation")
public final class CameraShare extends Activity implements SurfaceHolder.Callback {
    private static volatile CameraShare current;
    private LocalTools owner;
    private SurfaceHolder surface;
    private volatile Camera camera;
    private int facing,rotation;
    private volatile boolean busy;
    private volatile byte[] latest;
    private volatile String state="starting";
    private volatile long last;
    private final Handler main=new Handler(Looper.getMainLooper());
    private boolean active(){
        return owner!=null&&owner==LocalTools.active()&&current==this&&!isFinishing()&&
            !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        owner=LocalTools.active();
        if(Build.VERSION.SDK_INT<29||owner==null||!owner.session.equals(getIntent().getStringExtra("session"))||
            checkSelfPermission(android.Manifest.permission.CAMERA)!=0){finish();return;}
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE|WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout column=new LinearLayout(this);column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(20,100,20,100);column.setBackgroundColor(0xff0c1d37);
        TextView title=new TextView(this);title.setText("دوربین زنده برای دستگاه‌های متصل");title.setTextColor(Color.WHITE);title.setTextSize(19);
        column.addView(title);
        SurfaceView view=new SurfaceView(this);surface=view.getHolder();surface.addCallback(this);
        column.addView(view,new LinearLayout.LayoutParams(-1,0,1));
        Button stop=new Button(this);stop.setText("پایان اشتراک دوربین");stop.setOnClickListener(v->finish());column.addView(stop);
        setContentView(column);
    }
    @Override protected void onResume(){super.onResume();if(owner!=null){current=this;last=SystemClock.elapsedRealtime();check();}}
    private void check(){if(!active()||SystemClock.elapsedRealtime()-last>45000)finish();else main.postDelayed(this::check,1000);}
    private void release(){
        latest=null;
        if(camera!=null){camera.setPreviewCallback(null);camera.release();camera=null;}
    }
    @Override protected void onPause(){if(current==this)current=null;main.removeCallbacksAndMessages(null);release();finish();super.onPause();}
    public void surfaceCreated(SurfaceHolder h){open();}
    public void surfaceChanged(SurfaceHolder h,int f,int w,int t){}
    public void surfaceDestroyed(SurfaceHolder h){release();}
    private long lastPreview;
    private void open(){
        release();
        try{
            int id=0;
            Camera.CameraInfo info=new Camera.CameraInfo();
            for(;id<Camera.getNumberOfCameras();id++){Camera.getCameraInfo(id,info);if(info.facing==facing)break;}
            if(id==Camera.getNumberOfCameras()){if(facing==1){facing=0;open();return;}finish();return;}
            rotation=info.orientation;
            camera=Camera.open(id);
            camera.setDisplayOrientation(facing==0?rotation:(360-rotation)%360);
            Camera.Parameters params=camera.getParameters();
            Camera.Size best=null;
            for(Camera.Size size:params.getSupportedPreviewSizes())
                if(best==null||Math.abs(size.width-720)<Math.abs(best.width-720))best=size;
            params.setPreviewSize(best.width,best.height);params.setRotation(rotation);
            params.setPreviewFormat(ImageFormat.NV21);
            camera.setParameters(params);camera.setPreviewDisplay(surface);
            final int w=best.width,h=best.height;
            camera.setPreviewCallback((bytes,c)->{
                long now=SystemClock.elapsedRealtime();
                if(bytes==null||now-lastPreview<300||c!=camera)return;
                lastPreview=now;
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                if(new YuvImage(bytes,ImageFormat.NV21,w,h,null).compressToJpeg(new Rect(0,0,w,h),72,out))latest=out.toByteArray();
            });
            camera.startPreview();state="live";
        }catch(Exception e){finish();}
    }
    private void shoot(){
        try{
            camera.takePicture(null,null,(bytes,c)->{
                if(c!=camera||!active()){busy=false;return;}
                try{c.startPreview();}catch(RuntimeException e){finish();}
                new Thread(()->{
                    ContentResolver resolver=getContentResolver();
                    ContentValues v=new ContentValues();v.put("_display_name","JX-"+System.currentTimeMillis()+".jpg");
                    v.put("mime_type","image/jpeg");v.put("relative_path","Pictures/JX Connect");v.put("is_pending",1);
                    android.net.Uri uri=null;
                    try{
                        uri=resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,v);
                        try(OutputStream out=resolver.openOutputStream(uri)){out.write(bytes);}
                        v.clear();v.put("is_pending",0);
                        if(resolver.update(uri,v,null,null)!=1)throw new IOException();
                        state="saved";
                    }catch(Exception e){state="failed";if(uri!=null)try{resolver.delete(uri,null,null);}catch(Exception ignored){}}
                    finally{busy=false;}
                }).start();
            });
        }catch(Exception e){state="failed";busy=false;}
    }
    static JSONObject command(LocalTools t,String command)throws Exception{
        CameraShare s=current;
        JSONObject out=new JSONObject().put("status","off");
        if(s==null||t!=s.owner||!s.active())return out;
        s.last=SystemClock.elapsedRealtime();
        if(command.equals("stop"))s.runOnUiThread(s::finish);
        else if(!s.busy&&s.camera!=null&&(command.equals("flip")||command.equals("take"))){
            s.busy=true;s.state="pending";
            s.runOnUiThread(()->{
                if(!s.active()){s.busy=false;return;}
                if(command.equals("take"))s.shoot();
                else{s.facing=1-s.facing;s.open();s.busy=false;}
            });
        }
        byte[] bytes=s.latest;
        if(bytes!=null)out.put("jpeg",android.util.Base64.encodeToString(bytes,2));
        return out.put("status",s.state).put("rotation",s.rotation);
    }
}
