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
    private String status = "هر دو گوشی را به یک وای‌فای وصل کن.";
    @Override public void onCreate(Bundle state) { super.onCreate(state); render(true); }
    private void label(String value, int size) {
        TextView text = new TextView(this); text.setText(value); text.setTextSize(size); text.setGravity(Gravity.CENTER); panel.addView(text);
    }
    private void button(String value, Runnable action) {
        Button b = new Button(this); b.setText(value); b.setOnClickListener(v -> action.run()); panel.addView(b);
    }
    private void render(boolean certificate) {
        ScrollView scroll = new ScrollView(this);
        panel = new LinearLayout(this); panel.setOrientation(LinearLayout.VERTICAL); panel.setPadding(24,40,24,24); panel.setGravity(Gravity.CENTER_HORIZONTAL);
        scroll.addView(panel); setContentView(scroll);
        label("صندوق پیامک", 28);
        if (!starting && host == null) alerts();
        if (host == null) {
            label(status, 17);
            if (!starting) button("نمایش پیامک در آیفون", () -> {
                if (checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) startHost();
                else requestPermissions(new String[]{Manifest.permission.READ_SMS}, 1);
            });
            return;
        }
        label(certificate ? "اولین اتصال: گواهی را اسکن و اثر انگشت را پیش از اعتماد بررسی کن." : "QR صندوق را با دوربین آیفون باز کن.", 18);
        try {
            BitMatrix matrix = new MultiFormatWriter().encode(certificate ? host.getCertificateLink() : host.getWebLink(), BarcodeFormat.QR_CODE, 400,400);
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
            label(host.getCertificateLink(), 15);
            label("با دوربین خود آیفون باز کن و در Safari دانلود پروفایل را تأیید کن.", 16);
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
                String ip=null;
                for(Network net:cm.getAllNetworks()){
                    NetworkCapabilities caps=cm.getNetworkCapabilities(net);
                    LinkProperties props=cm.getLinkProperties(net);
                    if(caps==null || props==null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))continue;
                    for(LinkAddress addr:props.getLinkAddresses())if(addr.getAddress() instanceof Inet4Address){ip=addr.getAddress().getHostAddress();break;}
                    if(ip!=null)break;
                }
                if(ip==null)throw new IllegalStateException();
                InboxHost active=new InboxHost(getApplicationContext(),ip);active.open();
                runOnUiThread(()->{if(isDestroyed()||isFinishing()){active.stop();return;}starting=false;host=active;render(true);});
            }catch(Exception failure){runOnUiThread(()->{if(isDestroyed())return;starting=false;status="شروع اتصال ممکن نشد. وای‌فای را بررسی کن.";render(true);});}
        }).start();
    }
    @Override public void onDestroy(){if(host!=null)host.stop();super.onDestroy();}
}
