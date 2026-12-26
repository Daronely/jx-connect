package org.jxconnect;

import android.Manifest;
import android.content.*;
import android.database.Cursor;
import android.provider.ContactsContract;
import android.provider.ContactsContract.*;
import android.provider.ContactsContract.CommonDataKinds.*;
import java.util.*;
import org.json.*;

/** The client can only modify a listed, unmerged and unchanged contact. */
final class ContactBook {
    private final Map<String,long[]> issued=new HashMap<>();
    private JSONObject status(String value)throws JSONException{return new JSONObject().put("status",value);}
    JSONObject handle(SharingService s,JSONObject d)throws Exception{
        if(s.host==null||!s.host.contactsEnabled()||!s.host.approvedSession())return status("off");
        boolean edit=s.getSharedPreferences("trusted-v1",0).getBoolean("edit",false)&&s.checkSelfPermission(Manifest.permission.WRITE_CONTACTS)==0;
        ContentResolver resolver=s.getContentResolver();
        String op=d.getString("op");
        if("directory".equals(op)){
            int offset=Math.max(0,d.optInt("offset"));
            if(offset==0)issued.clear();
            JSONArray rows=new JSONArray();
            boolean more=false;
            try(Cursor c=resolver.query(Contacts.CONTENT_URI,new String[]{Contacts._ID,Contacts.DISPLAY_NAME,Contacts.PHOTO_ID},null,null,Contacts.SORT_KEY_PRIMARY+", _id")){
                if(c==null)return status("failed");
                if(offset>0)c.moveToPosition(offset-1);
                while(c.moveToNext()){
                    if(rows.length()==60){more=true;break;}
                    long id=c.getLong(0);
                    JSONObject item=new JSONObject().put("name",c.getString(1));
                    if(!c.isNull(2))item.put("photo",s.host.issuePortrait(id,c.getLong(2)));
                    String token=UUID.randomUUID().toString();
                    long raw=-1,version=-1,phone=-1;int count=0;
                    try(Cursor r=resolver.query(RawContacts.CONTENT_URI,new String[]{"_id","version"},"contact_id=? AND deleted=0",new String[]{""+id},null)){
                        if(r!=null&&r.getCount()==1&&r.moveToFirst()){raw=r.getLong(0);version=r.getLong(1);}
                    }
                    JSONArray numbers=new JSONArray();
                    try(Cursor p=resolver.query(Phone.CONTENT_URI,new String[]{"_id","data1"},"contact_id=?",new String[]{""+id},"is_super_primary DESC, _id")){
                        if(p!=null)while(p.moveToNext()){
                            if(count++==0)phone=p.getLong(0);
                            numbers.put(p.getString(1));
                        }
                    }
                    item.put("numbers",numbers);
                    if(edit&&raw>0){
                        issued.put(token,new long[]{id,raw,version,phone,count});
                        item.put("key",token);
                    }
                    rows.put(item);
                }
            }
            return status("ok").put("rows",rows).put("more",more).put("edit",edit);
        }
        if(!edit)return status("off");
        long[] row=issued.remove(d.getString("key"));
        if(row==null)return status("expired");
        ArrayList<ContentProviderOperation> ops=new ArrayList<>();
        String raw=""+row[1];
        ops.add(ContentProviderOperation.newAssertQuery(RawContacts.CONTENT_URI)
            .withSelection("_id=? AND contact_id=? AND version=? AND deleted=0",new String[]{raw,""+row[0],""+row[2]}).withExpectedCount(1).build());
        if("deleteContact".equals(op)){
            ops.add(ContentProviderOperation.newDelete(ContentUris.withAppendedId(RawContacts.CONTENT_URI,row[1])).withExpectedCount(1).build());
        }else{
            if(d.has("name")){
                String name=d.getString("name").trim();
                if(name.isEmpty()||name.length()>120)return status("invalid");
                change(resolver,ops,raw,StructuredName.CONTENT_ITEM_TYPE,StructuredName.DISPLAY_NAME,name,null);
            }
            if(d.has("number")){
                String number=d.getString("number");
                if(row[4]>1||!number.matches("[+]?[0-9]{3,15}"))return status("invalid");
                change(resolver,ops,raw,Phone.CONTENT_ITEM_TYPE,Phone.NUMBER,number,row[3]>0?row[3]:null);
            }
            if(d.has("image")){
                byte[] jpeg=android.util.Base64.decode(d.getString("image"),0);
                android.graphics.BitmapFactory.Options o=new android.graphics.BitmapFactory.Options();o.inJustDecodeBounds=true;
                android.graphics.BitmapFactory.decodeByteArray(jpeg,0,jpeg.length,o);
                if(!"image/jpeg".equals(o.outMimeType)||o.outWidth>480||o.outHeight>480||o.outWidth<1||o.outHeight<1)return status("invalid");
                change(resolver,ops,raw,Photo.CONTENT_ITEM_TYPE,Photo.PHOTO,jpeg,null);
            }
        }
        if(ops.size()<2)return status("invalid");
        resolver.applyBatch(ContactsContract.AUTHORITY,ops);
        return status("ok");
    }
    private void change(ContentResolver r,ArrayList<ContentProviderOperation> ops,String raw,String type,String column,Object value,Long id){
        if(id==null)try(Cursor c=r.query(Data.CONTENT_URI,new String[]{"_id"},"raw_contact_id=? AND mimetype=?",new String[]{raw,type},"_id")){
            if(c!=null&&c.moveToFirst())id=c.getLong(0);
        }
        ContentProviderOperation.Builder op=id==null?ContentProviderOperation.newInsert(Data.CONTENT_URI)
            .withValue(Data.RAW_CONTACT_ID,raw).withValue(Data.MIMETYPE,type):
            ContentProviderOperation.newUpdate(ContentUris.withAppendedId(Data.CONTENT_URI,id)).withExpectedCount(1);
        ops.add(op.withValue(column,value).build());
    }
}
