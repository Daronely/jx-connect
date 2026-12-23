package org.jxconnect;

import java.util.regex.Pattern;

final class SafePreview {
    private static final Pattern PRIVATE = Pattern.compile(
        "(?:رمز|ورود|تأیید|تایید|کد(?!ام)|بانک|برداشت|واریز|موجودی|گذرواژه|احراز|otp|verification|passcode|password|login|sign.?in|authenticate|security code|one.time|pin code|bank|credit card)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern DIGITS=Pattern.compile("\\p{Nd}(?:[ .-]?\\p{Nd}){3,}");
    private static final Pattern LOGIN=Pattern.compile("رمز|ورود|یکبار|تأیید|تایید|گذرواژه|احراز|کد امنیتی|otp|verification|passcode|password|login|sign.?in|security code|one.time|pin code",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    static boolean login(String text){
        return text!=null&&LOGIN.matcher(text.replaceAll("[\\p{Cf}]","")).find();
    }
    static String preview(String text) {
        if(text==null||text.trim().isEmpty())return "متن در دسترس نیست";
        String clean=text.replaceAll("[\\p{Cf}]","");
        if(PRIVATE.matcher(clean).find())return "متن حساس · در صندوق محلی ببین";
        return DIGITS.matcher(clean).replaceAll("••••");
    }
    static boolean sensitive(String text){return text==null||!preview(text).equals(text.replaceAll("[\\p{Cf}]",""));}
    static String smsHeader(String name,boolean reply){
        return "💬  پیامک جدید\n"+(name.isEmpty()?"👤  شمارهٔ ناشناس":"👤  "+name)+(reply?"  ·  ↩ پاسخ":"  ·  فقط نمایش")+"\n";
    }
    static boolean canReply(boolean enabled,String contact){
        return enabled && contact!=null&&!contact.trim().isEmpty();
    }
}
