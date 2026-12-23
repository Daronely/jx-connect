package org.jxconnect;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.util.*;
import org.json.*;

/** Only IDs issued from a user-selected SAF tree in this session may be opened. */
final class SharedTree {
    private Uri tree;
    private final Map<String,Uri> files=new HashMap<>();
    private final Map<String,String> children=new HashMap<>();
    private final ArrayList<String> stack=new ArrayList<>();
    private String stamp="";
    synchronized void set(Uri uri){
        tree=uri;
        files.clear();children.clear();stack.clear();
        stamp=uri==null?"":UUID.randomUUID().toString();
        if(uri!=null)stack.add(DocumentsContract.getTreeDocumentId(uri));
    }
    synchronized String stamp(){return stamp;}
    synchronized Uri file(String id){return files.get(id);}
    synchronized JSONObject browse(ContentResolver resolver,JSONObject data)throws Exception{
        if(tree==null||!stamp.equals(data.optString("tree")))return new JSONObject().put("status","expired");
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
        Uri directory=DocumentsContract.buildChildDocumentsUriUsingTree(tree,path.get(path.size()-1));
        String[] columns={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_SIZE};
        JSONArray rows=new JSONArray();
        boolean more=false;
        Map<String,Uri> nextFiles=new HashMap<>();
        Map<String,String> dirs=new HashMap<>();
        try(Cursor c=resolver.query(directory,columns,null,null,null)){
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
        stack.clear();stack.addAll(path);children.clear();children.putAll(dirs);
        files.clear();files.putAll(nextFiles);
        return new JSONObject().put("status","ok").put("rows",rows).put("offset",offset).put("more",more).put("depth",stack.size()-1);
    }
}
