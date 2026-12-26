package org.jxconnect;

import android.content.Context;
import android.telecom.*;
import android.os.Bundle;
import java.util.*;
import org.json.*;

final class CallLines {
    private final Context context;
    private final Map<PhoneAccountHandle,String> ids=new HashMap<>();
    private PhoneAccountHandle pending;
    CallLines(Context context){this.context=context;}
    private Map<PhoneAccountHandle,String> active(){
        Map<PhoneAccountHandle,String> found=new LinkedHashMap<>();
        if(context.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE)!=0)return found;
        try{
            TelecomManager tm=context.getSystemService(TelecomManager.class);
            for(PhoneAccountHandle handle:tm.getCallCapablePhoneAccounts()){
                PhoneAccount account=tm.getPhoneAccount(handle);
                if(account==null||!account.isEnabled()||!account.hasCapabilities(PhoneAccount.CAPABILITY_SIM_SUBSCRIPTION)||!account.supportsUriScheme("tel"))continue;
                String label=account.getLabel()==null?"":account.getLabel().toString().trim();
                if(android.os.Build.VERSION.SDK_INT>=30){
                    try{
                        android.telephony.TelephonyManager radio=context.getSystemService(android.telephony.TelephonyManager.class).createForPhoneAccountHandle(handle);
                        if(radio!=null){
                            android.telephony.SubscriptionInfo sub=context.getSystemService(android.telephony.SubscriptionManager.class).getActiveSubscriptionInfo(radio.getSubscriptionId());
                            if(sub!=null&&sub.getSimSlotIndex()>=0)label="SIM "+(sub.getSimSlotIndex()+1)+" · "+label;
                        }
                    }catch(RuntimeException ignored){}
                }
                found.put(handle,label.isEmpty()?"SIM "+(found.size()+1):label);
                ids.computeIfAbsent(handle,k->UUID.randomUUID().toString());
            }
        }catch(RuntimeException unavailable){found.clear();}
        ids.keySet().retainAll(found.keySet());
        return found;
    }
    JSONArray list()throws JSONException{
        JSONArray out=new JSONArray();
        for(Map.Entry<PhoneAccountHandle,String> line:active().entrySet())
            out.put(new JSONObject().put("id",ids.get(line.getKey())).put("label",line.getValue()));
        return out;
    }
    boolean select(String id){
        pending=null;
        Set<PhoneAccountHandle> accounts=active().keySet();
        // Never silently submit an unspecified account on a known dual-SIM phone.
        if(id.isEmpty()){
            if(accounts.size()>1)return false;
            if(accounts.size()==1)pending=accounts.iterator().next();
            return true;
        }
        for(PhoneAccountHandle handle:accounts){
            if(id.equals(ids.get(handle))){pending=handle;return true;}
        }
        return false;
    }
    Bundle consume(){
        Bundle out=new Bundle();
        PhoneAccountHandle handle=pending;pending=null;
        if(handle!=null){
            if(!active().containsKey(handle))return null;
            out.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE,handle);
        }
        return out;
    }
}
