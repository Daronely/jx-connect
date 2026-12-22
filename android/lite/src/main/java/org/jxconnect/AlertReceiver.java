package org.jxconnect;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;

public final class AlertReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (!Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())) return;
        SharingService active = SharingService.current;
        TelegramBridge bot = active == null ? null : active.bot;
        if (bot != null) {
            android.telephony.SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(intent);
            if (parts.length > 0 && parts[0] != null) {
                String sender=parts[0].getOriginatingAddress();
                StringBuilder body=new StringBuilder();
                for(android.telephony.SmsMessage part:parts){
                    if(part==null||!java.util.Objects.equals(sender,part.getOriginatingAddress()))continue;
                    if(part.getMessageBody()!=null)body.append(part.getMessageBody());
                }
                bot.sms(sender,body.toString());
            }
        }
        String token = context.getSharedPreferences("alerts", Context.MODE_PRIVATE).getString("key", "");
        if (token.isEmpty()) return;
        PendingResult pending = goAsync();
        new Thread(() -> {
            HttpsURLConnection http = null;
            try {
                http = (HttpsURLConnection) new URL("https://jx3.ir/connect/alert.php").openConnection();
                http.setInstanceFollowRedirects(false);
                http.setRequestMethod("POST");
                http.setConnectTimeout(3500);
                http.setReadTimeout(4000);
                http.setRequestProperty("X-JX-Alert", token);
                http.setDoOutput(true);
                http.setFixedLengthStreamingMode(0);
                http.getOutputStream().close();
                int result = http.getResponseCode();
                record(context, result);
            } catch (Exception ignored) {
                record(context, 0);
            } finally {
                if (http != null) http.disconnect();
                pending.finish();
            }
        }).start();
    }

    private static void record(Context context, int result) {
        context.getSharedPreferences("alerts", Context.MODE_PRIVATE).edit().putInt("last", result).apply();
    }
}
