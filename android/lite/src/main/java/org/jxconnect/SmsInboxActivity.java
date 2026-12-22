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
    private long opened;
    private boolean starting, dark, watching;
    private final LocalDiscovery discovery = new LocalDiscovery();
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private TextView connection;

    private String shownCode;
    private android.content.SharedPreferences settings() { return getSharedPreferences("network", MODE_PRIVATE); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void stopHost() {
        watching = false;
        discovery.stop();
        if (host != null) host.stop();
        host = null;
    }
    private void disconnect(boolean forget) {
        settings().edit().remove("auto").apply();
        if (forget && host != null) host.revoke();
        stopHost();
        status = forget ? "دسترسی ذخیره‌شده حذف شد." : "اشتراک پایان یافت.";
        render(true);
    }
    private void tick() {
        if (host != null) {
            String code = host.pendingCode();
            if (!java.util.Objects.equals(shownCode, code)) render(false);
            connection.setText(host.connected() ? "●  صندوق متصل است" : "○  آمادهٔ اتصال آیفون");
            try {
                if (System.currentTimeMillis() - opened > 20L * 86400000 || NetworkInterface.getByInetAddress(InetAddress.getByName(host.getIp())) == null) {
                    stopHost();
                    watching = true;
                    status = "در انتظار بازگشت شبکه…";
                    render(true);
                }
            } catch (Exception ignored) {}
        } else if (watching && !starting) {
            if (router != null) {
                String candidate = null;
                try {
                    for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                        if (!network.getName().equals(settings().getString("iface",""))) continue;
                        for (InetAddress a : Collections.list(network.getInetAddresses()))
                            if (a instanceof Inet4Address && a.isSiteLocalAddress()) candidate = a.getHostAddress();
                    }
                } catch (Exception ignored) {}
                if (candidate != null) router = candidate;
            }
            startHost();
        }
        handler.postDelayed(this::tick, watching && host == null ? 8000 : 2500);
    }

    private String pendingKey;
    private void alerts() {
        android.content.SharedPreferences prefs = getSharedPreferences("alerts", MODE_PRIVATE);
        if (prefs.contains("key")) {
            if (checkSelfPermission(Manifest.permission.RECEIVE_SMS) != PackageManager.PERMISSION_GRANTED) {
                button("بازگرداندن مجوز هشدار ایمیلی", () -> {
                    pendingKey = prefs.getString("key",null);
                    requestPermissions(new String[]{Manifest.permission.RECEIVE_SMS},3);
                });
                return;
            }
            int last = prefs.getInt("last", -1);
            label(last == -1 ? "هشدار ایمیلی فعال است" : last == 202 ? "آخرین هشدار به سرور ایمیل سپرده شد" :
                last == 429 ? "هشدارهای نزدیک به هم ادغام شدند" : "ارسال آخرین هشدار ناموفق بود", 15);
            button("خاموش کردن هشدار ایمیلی", () -> {
                new android.app.AlertDialog.Builder(this).setMessage("کد ذخیره‌شده پاک شود؟ برای فعال‌سازی دوباره به کد نیاز داری.")
                    .setNegativeButton("لغو",null).setPositiveButton("خاموش", (d,w) -> {
                        prefs.edit().clear().apply();
                        render(true);
                    }).show();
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
        field.setText(settings().getString("router",""));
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
    @Override public void onCreate(Bundle state) { super.onCreate(state);
        dark = (getResources().getConfiguration().uiMode & 48) == 32;
        getWindow().getDecorView().setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        render(true);
        if (settings().getBoolean("auto",false) && getSharedPreferences("trusted-v1",MODE_PRIVATE).contains("browser")
                && checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
            watching = true;
            router = settings().getBoolean("mode",false) ? settings().getString("router",null) : null;
        }
        tick(); }
    private void label(String value, int size) {
        TextView text = new TextView(this); text.setText(value); text.setTextSize(size); text.setGravity(Gravity.CENTER);
        text.setTextColor(dark ? 0xffe6efff : 0xff173153);
        text.setPadding(dp(6),dp(6),dp(6),dp(6));
        if (size >= 23) text.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        panel.addView(text);
    }
    private void button(String value, Runnable action) {
        Button b = new Button(this); b.setText(value); b.setOnClickListener(v -> action.run());
        b.setAllCaps(false); b.setTextSize(15);
        b.setTextColor(dark ? 0xffc7e1ff : 0xff1157a7);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(dark ? 0xff213651 : 0xffffffff));
        android.graphics.drawable.GradientDrawable surface = new android.graphics.drawable.GradientDrawable();
        surface.setCornerRadius(dp(18)); surface.setColor(dark ? 0xff213651 : 0xffffffff);
        b.setBackground(surface);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1,-2);
        params.setMargins(0,dp(5),0,dp(5));
        panel.addView(b,params);
    }
    private void render(boolean certificate) {
        ScrollView scroll = new ScrollView(this);
        panel = new LinearLayout(this); panel.setOrientation(LinearLayout.VERTICAL); panel.setPadding(dp(20),dp(28),dp(20),dp(32)); panel.setGravity(Gravity.CENTER_HORIZONTAL);
        scroll.addView(panel); setContentView(scroll);
        scroll.setBackgroundColor(dark ? 0xff101b2c : 0xffeef4fc);
        label("JX Connect", 26);
        shownCode = null;
        if (watching && host == null && !starting) button("پایان انتظار", () -> disconnect(false));
        if (!starting && host == null) alerts();
        if (host == null) {
            label(status, 17);
            if (!starting) {
                if (settings().contains("mode")) button("شروع با شبکهٔ قبلی", () ->
                    begin(settings().getBoolean("mode", false) ? settings().getString("router", null) : null));
                button("هات‌اسپات همین گوشی", this::chooseRouter);
                button("وای‌فای مشترک با مودم", () -> begin(null));
            }
            return;
        }
        connection = new TextView(this);
        connection.setTextColor(dark ? 0xff79e6c6 : 0xff00765d);
        connection.setText(host.connected() ? "●  صندوق متصل است" : "○  آمادهٔ اتصال آیفون");
        panel.addView(connection);
        shownCode = host.pendingCode();
        if (shownCode != null) {
            String code = shownCode;
            button("تأیید ماندگار آیفون  ·  " + code, () ->
                new android.app.AlertDialog.Builder(this).setTitle(code)
                  .setMessage("فقط اگر این کد روی آیفون خودت دیده می‌شود تأیید کن. این آیفون در اشتراک‌های بعدی هم صندوق را می‌خواند.")
                  .setNegativeButton("لغو",null).setPositiveButton("کد یکسان است", (d,w) -> {
                      if (host != null && !host.approve(code)) Toast.makeText(this,"کد منقضی شد",Toast.LENGTH_LONG).show();
                      render(false);
                  }).show());
        }
        label((router == null ? "Wi-Fi   " : "Router   ") + host.getIp(), 17);
        if (certificate || !host.hasBrowser()) label(certificate ? "کد را با دوربین آیفون باز کن تا اتصال بررسی شود." : "QR صندوق را با دوربین آیفون باز کن.", 18);
        if (!certificate && host.hasBrowser()) {
            label("آیفون ذخیره شده است. برنامه را روی آیفون باز کن.",16);
            boolean auto = settings().getBoolean("auto",false);
            button(auto ? "خاموش کردن شروع خودکار" : "شروع خودکار اشتراک با باز شدن برنامه", () -> {
                settings().edit().putBoolean("auto",!auto).apply();
                render(false);
            });
            button("حذف آیفون و قطع دسترسی", () -> new android.app.AlertDialog.Builder(this)
                .setMessage("برای اتصال بعدی اسکن دوباره لازم است.").setNegativeButton("لغو",null)
                .setPositiveButton("حذف", (d,w) -> disconnect(true)).show());
        } else try {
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
                    .setMessage("دارندهٔ این QR می‌تواند از سیم‌کارت پیش‌فرض به شماره‌های تاریخچه و در صورت اجازه، مخاطبین پیام بفرستد. هزینهٔ پیامک با شماست.")
                    .setNegativeButton("لغو", null)
                    .setPositiveButton("اجازه می‌دهم", (dialog, which) -> {
                        if (host == null) return;
                        if (checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
                            host.allowReplies(true);
                            render(false);
                        } else requestPermissions(new String[]{Manifest.permission.SEND_SMS}, 4);
                    }).show();
            });
        }
        if (!certificate) button(host.contactsEnabled() ? "قطع اشتراک مخاطبین" : "اشتراک مخاطبین با آیفون", () -> {
            if (host.contactsEnabled()) { host.allowContacts(false); render(false); return; }
            new android.app.AlertDialog.Builder(this).setMessage("نام و شمارهٔ مخاطبین اندروید در این اتصال برای آیفون قابل خواندن می‌شود. در صورت فعال بودن ارسال، پیام جدید هم مجاز است.")
              .setNegativeButton("لغو",null).setPositiveButton("اجازه", (d,w) -> {
                if (host == null) return;
                if (checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                    host.allowContacts(true); render(false);
                } else requestPermissions(new String[]{Manifest.permission.READ_CONTACTS},5);
              }).show();
        });
        button("قطع دسترسی",()->disconnect(false));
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
        if (code == 5 || code == 4) {
            if (host == null) return;
            if (code == 5) { host.allowContacts(grants.length > 0 && grants[0] == 0); render(false); return; }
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
                runOnUiThread(()->{if(isDestroyed()||isFinishing()){active.stop();return;}starting=false;host=active;watching=true;opened=System.currentTimeMillis();
                    android.content.SharedPreferences.Editor edit = settings().edit().putBoolean("mode",router != null);
                    if (router != null) {
                        edit.putString("router",router);
                        try { edit.putString("iface",NetworkInterface.getByInetAddress(InetAddress.getByName(router)).getName()); }
                        catch(Exception ignored) { edit.remove("iface"); }
                    }
                    edit.apply();
                    discovery.start(getApplicationContext(),active);
                    render(!active.hasBrowser());});
            }catch(Exception failure){runOnUiThread(()->{if(isDestroyed())return;starting=false;status = router == null ? "اتصال به مودم را بررسی کن یا هات‌اسپات را انتخاب کن." : "روی این آدرس اتصال برقرار نشد. هات‌اسپات و عدد Router آیفون را بررسی کن.";render(true);});}
        }).start();
    }
    @Override public void onDestroy(){handler.removeCallbacksAndMessages(null);discovery.destroy();if(host!=null)host.stop();super.onDestroy();}
}
