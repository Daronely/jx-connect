package org.jxconnect;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import android.widget.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;
import static java.nio.charset.StandardCharsets.UTF_8;

final class TelegramSettings {
    private static final String ALIAS = "jx-telegram-v1";
    private static Key key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return store.getKey(ALIAS,null);
        KeyGenerator g = KeyGenerator.getInstance("AES","AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }
    static JSONObject load(SharedPreferences prefs) throws Exception {
        String saved = prefs.getString("config","");
        if (saved.isEmpty()) return new JSONObject();
        String[] parts = saved.split(":");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));
        return new JSONObject(new String(c.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),UTF_8));
    }
    private static String seal(JSONObject config) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,key());
        return Base64.encodeToString(c.getIV(),Base64.NO_WRAP)+":"+
            Base64.encodeToString(c.doFinal(config.toString().getBytes(UTF_8)),Base64.NO_WRAP);
    }
    static String normalize(String number) {
        String n = number.replaceAll("[ ()-]","");
        if (n.matches("(?:0098|\\+98)9[0-9]{9}")) return "0"+n.substring(n.length()-10);
        return n;
    }
    static JSONObject aliases(String input) throws Exception {
        JSONObject out = new JSONObject();
        Set<String> used = new HashSet<>();
        for (String line : input.split("\n")) {
            if (line.trim().isEmpty()) continue;
            String[] pair = line.split("=",2);
            String n = normalize(pair[0].trim());
            if (pair.length != 2 || !n.matches("09[0-9]{9}|\\+[1-9][0-9]{9,14}") || out.has(n))
                throw new IllegalArgumentException();
            String name = pair[1].trim();
            if (!name.matches("[\\p{L}\\p{M} ‌_-]{1,36}") || !used.add(name)) throw new IllegalArgumentException();
            out.put(n,name);
        }
        return out;
    }
    private static EditText field(LinearLayout list,String hint) {
        EditText e = new EditText(list.getContext());
        e.setHint(hint);
        e.setSaveEnabled(false);
        e.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setTextDirection(android.view.View.TEXT_DIRECTION_LTR);
        list.addView(e);
        return e;
    }
    private static CheckBox option(LinearLayout list,String title,boolean enabled) {
        CheckBox b = new CheckBox(list.getContext());
        b.setText(title); b.setChecked(enabled); list.addView(b); return b;
    }
    private static void restart() {
        SharingService active = SharingService.current;
        if (active != null) active.restartBot();
    }
    static void show(Activity a) {
        SharedPreferences prefs = a.getSharedPreferences("telegram",0);
        JSONObject previous;
        try { previous = load(prefs); } catch (Exception e) { previous = new JSONObject(); }
        final JSONObject old = previous;
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(42,8,42,18);
        ScrollView scroller = new ScrollView(a); scroller.addView(list);
        TextView info = new TextView(a);
        info.setText("فقط هنگام اشتراک فعال است. از ربات اختصاصی خودت استفاده کن. نام مستعار انتخابی و متن پاسخ تو از تلگرام عبور می‌کند. ارسال متن اختیاری است. متن از تلگرام و در صورت تنظیم از Worker می‌گذرد. تشخیص محتوای حساس ممکن است خطا کند.\n"+prefs.getString("state",""));
        list.addView(info);
        if (!prefs.contains("owner") && prefs.contains("pair")) {
            TextView code = new TextView(a);
            code.setText("/start "+prefs.getString("pair",""));
            code.setTextDirection(android.view.View.TEXT_DIRECTION_LTR);
            code.setTextIsSelectable(true);
            list.addView(code);
            TextView help = new TextView(a);
            help.setText("اشتراک را روشن کن و دستور بالا را در چت خصوصی ربات بفرست. کد ۱۰ دقیقه اعتبار دارد. برای تمدید دوباره ذخیره کن.");
            list.addView(help);
        }
        EditText token = field(list,old.has("token") ? "برای حفظ توکن خالی بگذار" : "BotFather token");
        token.setInputType(129);
        EditText relay = field(list,"https://name.account.workers.dev");
        relay.setText(old.optString("relay"));
        TextView help = new TextView(a);
        help.setText("بدون آدرس Worker ارتباط مستقیم است. فقط آدرس Worker خودت را وارد کن. نام مستعار دستی اختیاری است. مثال 09xxxxxxxxx=سهیل");
        list.addView(help);
        EditText names = field(list,"شماره=نام مستعار");
        names.setText(old.optString("names"));
        CheckBox sms = option(list,"هشدار پیامک",old.optBoolean("sms",true));
        CheckBox full=option(list,"ارسال متن پیامک به ربات شخصی",old.optBoolean("full"));
        CheckBox loginAlert=option(list,"🔐 هشدار ورود با دکمهٔ باز کردن صندوق محلی (بدون ارسال کد)",old.optBoolean("loginAlert"));
        CheckBox notices=option(list,"ارسال متن اعلان‌های مجاز به تلگرام و امکان پاسخ مستقیم",old.optBoolean("notices"));
        full.setOnCheckedChangeListener((b,on)->{if(on)sms.setChecked(true);});
        sms.setOnCheckedChangeListener((b,on)->{if(!on)full.setChecked(false);});
        TextView detail=new TextView(a);
        detail.setText("اگر ارسال متن خاموش باشد فقط هشدار می‌گیری. پیامک ناشناس فقط نمایش داده می‌شود. برای اعلان‌ها دسترسی سیستم و برنامه‌ها را هم انتخاب کن.");
        list.addView(detail);
        CheckBox calls = option(list,"هشدار تکراری تماس",old.optBoolean("calls"));
        CheckBox lookup = option(list,"نمایش نام مخاطبین گوشی در تلگرام و امکان پاسخ",old.optBoolean("lookup"));
        CheckBox replies = option(list,"پاسخ فقط به مخاطب ذخیره‌شده با تأیید و هزینهٔ پیامک",old.optBoolean("replies"));
        replies.setOnCheckedChangeListener((b,on)->{if(on){sms.setChecked(true);lookup.setChecked(true);}});
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle("تلگرام شخصی").setView(scroller)
            .setNegativeButton("بستن",null).setPositiveButton("ذخیره",null)
            .setNeutralButton("حذف", (d,w)->new AlertDialog.Builder(a).setMessage("اتصال تلگرام و نام‌ها حذف شود؟")
                .setPositiveButton("حذف",(v,k)->{prefs.edit().clear().commit();restart();}).setNegativeButton("لغو",null).show()).create();
        dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        dialog.getButton(-1).setOnClickListener(v->{
            try {
                String t = token.getText().toString().trim();
                String url = relay.getText().toString().trim().replaceAll("/+$","");
                if (t.isEmpty()) t = old.optString("token");
                if (!t.matches("[0-9]{5,15}:[A-Za-z0-9_-]{30,80}")) {token.setError("توکن نامعتبر");return;}
                if (!url.isEmpty() && !url.matches("https://[a-z0-9-]+[.][a-z0-9-]+[.]workers[.]dev")) {relay.setError("آدرس Worker نامعتبر");return;}
                String book = names.getText().toString().trim();
                aliases(book);
                if (replies.isChecked() && (!sms.isChecked() || !lookup.isChecked())) {names.setError("هشدار پیامک و نام مخاطبین گوشی را فعال کن");return;}
                if (!url.equals(old.optString("relay")) && token.getText().length()==0) {token.setError("برای تغییر مسیر، توکن را دوباره وارد کن");return;}
                JSONObject cfg = new JSONObject().put("token",t).put("relay",url).put("names",book)
                    .put("loginAlert",loginAlert.isChecked()).put("full",full.isChecked()).put("notices",notices.isChecked()).put("lookup",lookup.isChecked()).put("sms",sms.isChecked()).put("calls",calls.isChecked()).put("replies",replies.isChecked());
                SharedPreferences.Editor edit = prefs.edit();
                if (!t.equals(old.optString("token")) || !url.equals(old.optString("relay")) || !prefs.contains("owner")) {
                    edit.clear().putString("pair",UUID.randomUUID().toString().replace("-",""))
                        .putLong("expires",System.currentTimeMillis()+600000);
                }
                if (!edit.putString("config",seal(cfg)).commit()) throw new Exception();
                ArrayList<String> permissions = new ArrayList<>();
                if(lookup.isChecked())permissions.add(Manifest.permission.READ_CONTACTS);
                if (sms.isChecked()) permissions.add(Manifest.permission.RECEIVE_SMS);
                if (calls.isChecked()) permissions.add(Manifest.permission.READ_PHONE_STATE);
                if (replies.isChecked()) permissions.add(Manifest.permission.SEND_SMS);
                permissions.removeIf(p->a.checkSelfPermission(p)==0);
                dialog.dismiss();
                restart();
                if (!permissions.isEmpty()) a.requestPermissions(permissions.toArray(new String[0]),9);
                else show(a);
            } catch (IllegalArgumentException e) { names.setError("شماره یا نام تکراری یا نامعتبر است. ارقام انگلیسی وارد کن."); }
            catch (Exception e) { Toast.makeText(a,"ذخیرهٔ امن انجام نشد",Toast.LENGTH_LONG).show(); }
        });
    }
}
