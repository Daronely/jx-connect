package org.jxconnect;

import java.util.regex.Pattern;

final class SafePreview {
    private static final Pattern PRIVATE = Pattern.compile(
        "(?:رمز|ورود|تأیید|تایید|کد|بانک|برداشت|واریز|موجودی|گذرواژه|احراز|otp|verification|passcode|password|login|sign.?in|authenticate|security code|one.time|pin code|bank|credit card|(?:\\p{Nd}[ .-]?){4,})",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    static boolean sensitive(String text){
        return text==null || PRIVATE.matcher(text.replaceAll("[\\p{Cf}]","")).find();
    }
}
