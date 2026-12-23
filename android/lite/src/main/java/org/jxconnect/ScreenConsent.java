package org.jxconnect;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;

/** Only launched by tapping the notification, never by a network request alone. */
public final class ScreenConsent extends Activity {
    private LocalTools session(){
        LocalTools t=LocalTools.active();
        return t!=null&&t.session.equals(getIntent().getStringExtra("session"))?t:null;
    }
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        LocalTools tools=session();
        if(tools==null||MirrorService.running(tools.session)){finish();return;}
        if(state==null)startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(),34);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        LocalTools tools=session();
        if(request==34&&result==RESULT_OK&&data!=null&&tools!=null){
            startForegroundService(new Intent(this,MirrorService.class).putExtra("consent",data).putExtra("session",tools.session));
        }
        finish();
    }
}
