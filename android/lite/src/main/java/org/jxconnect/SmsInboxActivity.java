package org.jxconnect;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.Intent;
import java.io.OutputStream;
import android.graphics.Bitmap;
import android.net.*;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/** Small standalone APK entry point sharing the same TLS server and web inbox as the Compose app. */
public final class SmsInboxActivity extends Activity {
    private InboxHost host;
    private LinearLayout panel;
    private boolean starting;
    private String pendingKey;
    private void alerts() {
        android.content.SharedPreferences prefs = getSharedPreferences("alerts", MODE_PRIVATE);
        if (prefs.contains("key")) {
            int last = prefs.getInt("last", -1);
            label(last == -1 ? "هشدار ایمیلی فعال است" : last == 202 ? "آخرین هشدار به سرور ایمیل سپرده شد" :
                last == 429 ? "هشدارهای نزدیک به هم ادغام شدند" : "ارسال آخرین هشدار ناموفق بود", 15);
            button("خاموش کردن هشدار ایمیلی", () -> {
                prefs.edit().clear().apply();
                render(true);
            });
            return;
        }
        button("فعال‌سازی هشدار ایمیلی", () -> {
            EditText field = new EditText(this);
            field.setInputType(129);
            field.setHint("کد خصوصی هشدار");
            new android.app.AlertDialog.Builder(this).setTitle("هشدار ایمیلی")
                .setMessage("با دریافت هر پیامک، حتی پس از قطع اشتراک، فقط خبر رسیدن پیام از اینترنت ارسال می‌شود. برای توقف، هشدار را خاموش کن.")
                .setView(field).setNegativeButton("لغو", null)
                .setPositiveButton("فعال‌سازی", (dialog, which) -> {
                    String value = field.getText().toString().trim();
                    if (!value.matches("[a-f0-9]{40}")) {
                        Toast.makeText(this, "کد معتبر نیست", Toast.LENGTH_LONG).show();
                        return;
                    }
                    pendingKey = value;
                    if (checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED) enableAlerts();
                    else requestPermissions(new String[]{Manifest.permission.RECEIVE_SMS}, 3);
                }).show();
        });
    }
    private void enableAlerts() {
        if (pendingKey == null) return;
        getSharedPreferences("alerts", MODE_PRIVATE).edit().putString("key", pendingKey).apply();
        pendingKey = null;
        render(true);
    }
    private String router;
    private String status = "آیفون به کدام شبکه وصل است؟";

    private void chooseRouter() {
        Set<String> suggestions = new LinkedHashSet<>();
        try {
            for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                String name = network.getName();
                if (!name.matches("(?i)(ap|wlan|swlan|softap|wifi|bridge|br|wl|hotspot).*")) continue;
                for (InetAddress addr : Collections.list(network.getInetAddresses())) {
                    if (addr instanceof Inet4Address && addr.isSiteLocalAddress()) suggestions.add(addr.getHostAddress());
                }
            }
        } catch (Exception ignored) {
            // Some devices hide tethering interfaces. The Router field still works.
        }
        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.VERTICAL);
        choices.setPadding(36, 12, 36, 12);
        EditText field = new EditText(this);
        field.setHint("Router IPv4");
        field.setTextDirection(android.view.View.TEXT_DIRECTION_LTR);
        field.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        field.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789.۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩"));
        choices.addView(field);
        for (String address : suggestions) {
            Button option = new Button(this);
            option.setText(address);
            option.setOnClickListener(v -> field.setText(address));
            choices.addView(option);
        }
        new android.app.AlertDialog.Builder(this).setTitle("هات‌اسپات اندروید")
            .setMessage("در آیفون Settings → Wi-Fi → ⓘ را باز کن. عدد Router را انتخاب یا وارد کن. از IP Address آیفون استفاده نکن.")
            .setView(choices).setNegativeButton("لغو", null)
            .setPositiveButton("اتصال", (dialog, which) -> {
                String ip = HotspotAddress.parse(field.getText().toString());
                if (ip == null) {
                    status = "آدرس خصوصی Router را دوباره بررسی کن.";
                    render(true);
                } else begin(ip);
            }).show();
    }

    private void begin(String address) {
        router = address;
        if (checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) startHost();
        else requestPermissions(new String[]{Manifest.permission.READ_SMS}, 1);
    }
    @Override public void onCreate(Bundle state) { dark = (getResources().getConfiguration().uiMode & 48) == 32;
        setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state); render(true); }
    private boolean dark, advanced;
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private void card(TextView view, boolean action) {
        android.graphics.drawable.GradientDrawable surface = new android.graphics.drawable.GradientDrawable();
        surface.setCornerRadius(dp(19));
        surface.setColor(action ? (dark ? 0xffb0ceff : 0xff155abd) : (dark ? 0xff202d40 : 0xffffffff));
        view.setTextColor(action ? (dark ? 0xff062c60 : 0xffffffff) : (dark ? 0xffedf4ff : 0xff132c48));
        view.setBackground(surface);
        view.setPadding(dp(14),dp(10),dp(14),dp(10));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1,-2);
        params.setMargins(0,dp(5),0,dp(5));
        panel.addView(view,params);
    }
    private void label(String value, int size) {
        TextView text = new TextView(this); text.setText(value); text.setTextSize(size); text.setGravity(Gravity.CENTER); card(text,false);
    }
    private void button(String value, Runnable action) {
        Button b = new Button(this); b.setText(value); b.setOnClickListener(v -> action.run()); card(b,true);
    }
    private void render(boolean certificate) {
        ScrollView scroll = new ScrollView(this);
        panel = new LinearLayout(this); panel.setOrientation(LinearLayout.VERTICAL); panel.setPadding(24,40,24,24); panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        panel.setPadding(dp(18),dp(42),dp(18),dp(48));
        scroll.setBackgroundColor(dark ? 0xff101825 : 0xffeff4fc);
        panel.setAlpha(0.6f);
        panel.animate().alpha(1f).setDuration(160).start();
        scroll.addView(panel); setContentView(scroll);
        label("صندوق پیامک", 28);
        label((host != null ? "🟢 اشتراک فعال" : starting ? "در حال اتصال" : "اشتراک خاموش") +
            (checkSelfPermission(Manifest.permission.READ_SMS)==0 ? "  ·  خواندن مجاز" : "  ·  نیاز به مجوز پیامک"),15);
        if (host == null) {
            label(status, 17);
            if (!starting) {
                button("هات‌اسپات همین گوشی", this::chooseRouter);
                button("وای‌فای مشترک با مودم", () -> begin(null));
                button(advanced ? "بستن تنظیمات" : "تنظیمات پیشرفته و هشدار ایمیلی", () -> { advanced=!advanced; render(true); });
                if (advanced) alerts();
            }
            return;
        }
        label((router == null ? "Wi-Fi   " : "Router   ") + host.getIp(), 17);
        label(certificate ? "کد را با دوربین آیفون باز کن تا اتصال بررسی شود." : "QR صندوق را با دوربین آیفون باز کن.", 18);
        try {
            BitMatrix matrix = new MultiFormatWriter().encode(certificate ? host.getCheckLink() : host.getWebLink(), BarcodeFormat.QR_CODE, 400,400);
            int[] pixels = new int[160000];
            for(int i=0;i<pixels.length;i++) pixels[i]=matrix.get(i%400,i/400)?0xff000000:0xffffffff;
            ImageView image = new ImageView(this);
            image.setImageBitmap(Bitmap.createBitmap(pixels,400,400,Bitmap.Config.ARGB_8888));
            int side = Math.min(getResources().getDisplayMetrics().widthPixels - 60,
                (int)(310 * getResources().getDisplayMetrics().density));
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            panel.addView(image, side, side);
        } catch(Exception failure) { label("نمایش QR ممکن نشد.",16); }
        if (certificate) {
            label(host.getCheckLink(), 15);
            label("اگر قبلاً به همین گواهی اعتماد کرده‌ای، مستقیم کد دوم را باز کن.", 16);
        }
        if (certificate) button("ذخیرهٔ گواهی برای انتقال دستی", () -> {
            Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/pkix-cert")
                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, "JX-Connect.cer");
            startActivityForResult(save, 2);
        });
        if(certificate) label("SHA-256\n"+host.getFingerprint(),14);
        button(certificate?"گواهی نصب شده؛ نمایش QR صندوق":"نمایش QR گواهی",()->render(!certificate));
        if (!certificate) {
            button(host.repliesEnabled() ? "غیرفعال کردن پاسخ" : "اجازهٔ پاسخ از آیفون", () -> {
                if (host.repliesEnabled()) {
                    host.allowReplies(false);
                    render(false);
                    return;
                }
                new android.app.AlertDialog.Builder(this).setTitle("پاسخ در این اتصال")
                    .setMessage("دارندهٔ این QR می‌تواند از سیم‌کارت پیش‌فرض به شماره‌های صندوق پاسخ بدهد. هزینهٔ پیامک با شماست.")
                    .setNegativeButton("لغو", null)
                    .setPositiveButton("اجازه می‌دهم", (dialog, which) -> {
                        if (checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
                            host.allowReplies(true);
                            render(false);
                        } else requestPermissions(new String[]{Manifest.permission.SEND_SMS}, 4);
                    }).show();
            });
        }
        if (!certificate) {
            button(host.getContacts() ? "قطع اشتراک مخاطبین" : "اشتراک مخاطبین در این نشست", () -> {
                if (!host.getContacts() && checkSelfPermission(Manifest.permission.READ_CONTACTS)!=0)
                    requestPermissions(new String[]{Manifest.permission.READ_CONTACTS},5);
                else { host.setContacts(!host.getContacts()); render(false); }
            });
            if (host.repliesEnabled()) button(host.getCompose() ? "توقف ارسال به شمارهٔ جدید" : "ارسال به شمارهٔ جدید", () -> {
                if (host.getCompose()) {host.setCompose(false); render(false); return;}
                new android.app.AlertDialog.Builder(this).setTitle("ارسال پیامک با هزینهٔ شما")
                    .setMessage("در این نشست، دستگاه‌های متصل می‌توانند با سیم‌کارت پیش‌فرض به هر شمارهٔ مجاز پیامک بفرستند.")
                    .setNegativeButton("لغو",null).setPositiveButton("فعال کن",(d,w)->{host.setCompose(true); render(false);}).show();
            });
            button(host.getEnrolling() ? "لغو ثبت آیفون" : "اجازهٔ ثبت یک آیفون برای اتصال خودکار", () -> {
                host.setEnrolling(!host.getEnrolling());
                render(false);
            });
            label("برای ثبت، در تنظیمات آیفون ذخیره را بزن. فقط دارندهٔ کد دوم را ثبت کن. ثبت جدید جایگزین قبلی می‌شود.",14);
            button("لغو اعتماد و پایان نشست", () -> { host.revoke(); host.stop(); host=null; status="اعتماد لغو شد."; render(true); });
        }
        button("قطع دسترسی",()->{host.stop();host=null;status="اشتراک پایان یافت.";render(true);});
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if(request != 2 || result != RESULT_OK || data == null || data.getData() == null || host == null) return;
        try(OutputStream stream = getContentResolver().openOutputStream(data.getData())) {
            if(stream == null) throw new java.io.IOException();
            stream.write(host.getCertificate());
        } catch(Exception error) { Toast.makeText(this, "ذخیرهٔ گواهی انجام نشد.", Toast.LENGTH_LONG).show(); }
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grants) {
        super.onRequestPermissionsResult(code,permissions,grants);
        if (code == 5 && host != null) {
            host.setContacts(grants.length > 0 && grants[0]==0);
            render(false);
            return;
        }
        if (code == 4 && host != null) {
            host.allowReplies(grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED);
            render(false);
            if (!host.repliesEnabled()) Toast.makeText(this, "اجازهٔ ارسال پیامک داده نشد", Toast.LENGTH_LONG).show();
            return;
        }
        if (code == 3) {
            if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) enableAlerts();
            else { pendingKey = null; Toast.makeText(this, "مجوز دریافت پیامک داده نشد", Toast.LENGTH_LONG).show(); }
            return;
        }
        if(code==1 && grants.length>0 && grants[0]==PackageManager.PERMISSION_GRANTED) startHost();
        else {status="اجازهٔ خواندن پیامک داده نشد."; render(true);}
    }
    private void startHost() {
        starting=true;status="در حال راه‌اندازی…";render(true);
        new Thread(()->{
            try {
                ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
                String ip=router;
                if (ip == null) for(Network net:cm.getAllNetworks()){
                    NetworkCapabilities caps=cm.getNetworkCapabilities(net);
                    LinkProperties props=cm.getLinkProperties(net);
                    if(caps==null || props==null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))continue;
                    for(LinkAddress addr:props.getLinkAddresses())if(addr.getAddress() instanceof Inet4Address && addr.getAddress().isSiteLocalAddress()){ip=addr.getAddress().getHostAddress();break;}
                    if(ip!=null)break;
                }
                if(ip==null)throw new IllegalStateException();
                InboxHost active=new InboxHost(getApplicationContext(),ip);active.open();
                runOnUiThread(()->{if(isDestroyed()||isFinishing()){active.stop();return;}starting=false;host=active;render(true);});
            }catch(Exception failure){runOnUiThread(()->{if(isDestroyed())return;starting=false;status = router == null ? "اتصال به مودم را بررسی کن یا هات‌اسپات را انتخاب کن." : "روی این آدرس اتصال برقرار نشد. هات‌اسپات و عدد Router آیفون را بررسی کن.";render(true);});}
        }).start();
    }
    @Override public void onDestroy(){if(host!=null)host.stop();super.onDestroy();}
}
