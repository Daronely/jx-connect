package org.jxconnect;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.util.*;
import java.io.File;
import android.os.Environment;
import org.json.*;

/** Only IDs issued from an explicitly shared directory in this session may be opened. */
final class SharedTree {
    private Uri tree;
    private final Map<String,Uri> files=new HashMap<>();
    private final Map<String,String> children=new HashMap<>();
    private final ArrayList<String> stack=new ArrayList<>();
    private String stamp="";
    synchronized void set(Uri uri){
        root=null;tree=uri;
        files.clear();children.clear();stack.clear();
        stamp=uri==null?"":UUID.randomUUID().toString();
        if(uri!=null)stack.add(DocumentsContract.getTreeDocumentId(uri));
    }
    synchronized String stamp(){return stamp;}
    private File root;
    synchronized void shareStorage(){
        set(null);
        if(!Environment.isExternalStorageManager())return;
        root=Environment.getExternalStorageDirectory();
        stack.add(root.getAbsolutePath());
        stamp=UUID.randomUUID().toString();
    }
    private boolean visible(File f){
        if(root==null||!Environment.isExternalStorageManager())return false;
        try{
            String path=f.getAbsolutePath(), base=root.getAbsolutePath();
            if(!path.equals(f.getCanonicalPath())||!f.canRead())return false;
            if(path.equals(base))return true;
            if(!path.startsWith(base+"/"))return false;
            String relative=path.substring(base.length()+1).toLowerCase(Locale.ROOT)+"/";
            return !relative.startsWith("android/data/")&&!relative.startsWith("android/obb/");
        }catch(Exception e){return false;}
    }
    synchronized Uri file(String id){
        Uri uri=files.get(id);
        if(root==null||uri==null)return uri;
        File f=new File(uri.getPath());
        return visible(f)&&f.isFile()&&f.length()<=64L*1024*1024?uri:null;
    }
    synchronized JSONObject trash(SharingService s,JSONObject d)throws Exception{
        JSONObject out=new JSONObject().put("status","blocked");
        if(root==null||!stamp.equals(d.optString("tree"))||!s.getSharedPreferences("network",0).getBoolean("remoteTrash",false))return out;
        String key=d.getString("id");
        Uri uri=files.get(key);
        if(uri==null)return out;
        File f=new File(uri.getPath());
        if(!visible(f)||!f.isFile())return out;
        Uri collection=android.provider.MediaStore.Files.getContentUri("external_primary");
        ContentResolver r=s.getContentResolver();
        try(Cursor c=r.query(collection,new String[]{"_id"},"_data=?",new String[]{f.getAbsolutePath()},null)){
            if(c==null||!c.moveToFirst())return out;
            android.content.ContentValues v=new android.content.ContentValues();
            v.put("is_trashed",1);
            if(r.update(android.content.ContentUris.withAppendedId(collection,c.getLong(0)),v,"_data=?",new String[]{f.getAbsolutePath()})==1){
                files.remove(key);out.put("status","removed");
            }
        }
        return out;
    }
    synchronized JSONObject browse(ContentResolver resolver,JSONObject data)throws Exception{
        if((root==null&&tree==null)||stamp.isEmpty()||!stamp.equals(data.optString("tree")))return new JSONObject().put("status","expired");
        ArrayList<String> path=new ArrayList<>(stack);
        String action=data.optString("dir");
        if("root".equals(action))path.subList(1,path.size()).clear();
        else if("up".equals(action)){if(path.size()>1)path.remove(path.size()-1);}
        else if(!action.isEmpty()){
            String next=children.get(action);
            if(next==null||path.size()>64)return new JSONObject().put("status","expired");
            path.add(next);
        }
        int offset=Math.max(0,data.optInt("offset"));
        Uri directory=root!=null?null:DocumentsContract.buildChildDocumentsUriUsingTree(tree,path.get(path.size()-1));
        String[] columns={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_SIZE};
        JSONArray rows=new JSONArray();
        boolean more=false;
        Map<String,Uri> nextFiles=new HashMap<>();
        Map<String,String> dirs=new HashMap<>();
        if(root!=null){
            File dir=new File(path.get(path.size()-1));
            String[] names=visible(dir)?dir.list():null;
            if(names==null)return new JSONObject().put("status","expired");
            Arrays.sort(names);
            int index=0;
            for(String name:names){
                File f=new File(dir,name);
                if(!visible(f))continue;
                if(index++<offset)continue;
                if(rows.length()==80){more=true;break;}
                String id=UUID.randomUUID().toString();
                boolean folder=f.isDirectory();
                long size=folder?0:f.length();
                boolean allowed=f.isFile()&&size<=64L*1024*1024;
                if(folder)dirs.put(id,f.getAbsolutePath());
                else if(f.isFile())nextFiles.put(id,Uri.fromFile(f));
                rows.put(new JSONObject().put("id",id).put("name",name).put("trash",!folder).put("folder",folder).put("size",size).put("available",allowed));
            }
        }else try(Cursor c=resolver.query(directory,columns,null,null,null)){
            if(c==null)throw new IllegalStateException();
            if(offset>0)c.moveToPosition(offset-1);
            while(c.moveToNext()){
                if(rows.length()==80){more=true;break;}
                String id=UUID.randomUUID().toString(),doc=c.getString(0);
                boolean folder=Document.MIME_TYPE_DIR.equals(c.getString(2));
                long size=c.isNull(3)?-1:c.getLong(3);
                boolean allowed=size>=0&&size<=64L*1024*1024;
                if(folder)dirs.put(id,doc);
                else if(allowed)nextFiles.put(id,DocumentsContract.buildDocumentUriUsingTree(tree,doc));
                rows.put(new JSONObject().put("id",id).put("name",c.getString(1)).put("folder",folder).put("size",size).put("available",allowed));
            }
        }
        stack.clear();stack.addAll(path);
        if(offset==0||!action.isEmpty()){children.clear();files.clear();}
        children.putAll(dirs);files.putAll(nextFiles);
        return new JSONObject().put("status","ok").put("append",true).put("rows",rows).put("offset",offset).put("more",more).put("depth",stack.size()-1);
    }
}
