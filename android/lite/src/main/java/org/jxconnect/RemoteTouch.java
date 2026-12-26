package org.jxconnect;

import android.accessibilityservice.*;
import android.app.KeyguardManager;
import android.graphics.*;
import android.os.*;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import org.json.JSONObject;

/** No window tree, no event capture. Only one user gesture per live frame ticket. */
public final class RemoteTouch extends AccessibilityService {
    private static volatile RemoteTouch instance;
    public void onAccessibilityEvent(AccessibilityEvent event){}
    public void onInterrupt(){}
    @Override protected void onServiceConnected(){instance=this;}
    @Override public void onDestroy(){if(instance==this)instance=null;super.onDestroy();}
    static boolean ready(){return instance!=null&&Build.VERSION.SDK_INT>=34;}
    static boolean send(String session,JSONObject d)throws Exception{
        RemoteTouch service=instance;
        if(!ready()||service==null||!MirrorService.consume(session,d.getString("ticket")))return false;
        Rect bounds=service.getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
        Path path=new Path();
        float[] values=new float[4];
        String[] names={"x","y","toX","toY"};
        for(int i=0;i<4;i++){
            double n=d.getDouble(names[i]);
            if(!(n>=0&&n<=1))return false;
            values[i]=(float)n*((i%2==0?bounds.width():bounds.height())-1);
        }
        path.moveTo(values[0],values[1]);
        path.lineTo(values[2],values[3]);
        long duration=Math.max(50,Math.min(900,d.getInt("duration")));
        if(!MirrorService.controllable(session,bounds)||service.getSystemService(KeyguardManager.class).isKeyguardLocked())return false;
        return service.dispatchGesture(new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path,0,duration)).build(),null,null);
    }
}
