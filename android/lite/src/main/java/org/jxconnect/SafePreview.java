package org.jxconnect;

import java.util.regex.Pattern;

final class SafePreview {
    private static final Pattern PRIVATE = Pattern.compile(
        "(?:رمز|ورود|تأیید|تایید|کد|بانک|برداشت|واریز|موجودی|گذرواژه|احراز|otp|verification|passcode|password|login|sign.?in|authenticate|security code|one.time|pin code|bank|credit card)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern DIGITS=Pattern.compile("\\p{Nd}(?:[ .-]?\\p{Nd}){3,}");
    static String preview(String text) {
        if(text==null||text.trim().isEmpty())return "متن در دسترس نیست";
        String clean=text.replaceAll("[\\p{Cf}]","");
        if(PRIVATE.matcher(clean).find())return "متن حساس · در صندوق محلی ببین";
        return DIGITS.matcher(clean).replaceAll("••••");
    }
    static boolean sensitive(String text){return text==null||!preview(text).equals(text.replaceAll("[\\p{Cf}]",""));}
    static String smsHeader(String name,boolean reply){
        return "پیامک جدید · "+(name.isEmpty()?"فرستندهٔ ذخیره‌نشده":name)+(reply?"":" · فقط نمایش");
    }
    static boolean canReply(boolean enabled,String contact){
        return enabled && contact!=null&&!contact.trim().isEmpty();
    }
}
