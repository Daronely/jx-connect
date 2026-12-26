package org.jxconnect;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.MediaStore;
import java.util.Collections;

public final class TrashConsent extends Activity {
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        if(saved!=null)return;
        try{
            LocalTools t=LocalTools.active();
            if(android.os.Build.VERSION.SDK_INT<30||t==null||!t.session.equals(getIntent().getStringExtra("session"))) {finish();return;}
            android.net.Uri uri=t.consumeTrash(getIntent().getStringExtra("request"));
            if(uri==null){finish();return;}
            startIntentSenderForResult(MediaStore.createTrashRequest(getContentResolver(),Collections.singletonList(uri),true).getIntentSender(),81,null,0,0,0);
        }catch(Exception denied){finish();}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        LocalTools t=LocalTools.active();
        if(t!=null&&t.session.equals(getIntent().getStringExtra("session")))t.trashResult(getIntent().getStringExtra("request"),result==RESULT_OK);
        finish();
    }
}
