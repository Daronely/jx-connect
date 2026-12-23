package org.jxconnect;

import org.junit.Test;
import static org.junit.Assert.*;

public class SafePreviewTest {
    @Test public void unknownAndPrivacy(){
        assertFalse(SafePreview.canReply(true,""));
        assertFalse(SafePreview.canReply(false,"Test"));
        assertTrue(SafePreview.canReply(true,"Test"));
        assertTrue(SafePreview.smsHeader("",false).contains("فقط نمایش"));
        assertEquals("سفارش •••• رسید",SafePreview.preview("سفارش ۱۲۳۴ رسید"));
        assertEquals("سلام",SafePreview.preview("سلام"));
        assertFalse(SafePreview.preview("OTP 123456").contains("123456"));
    }
    @Test public void restrictSensitiveContent(){
        assertTrue(SafePreview.login("رمز یکبار مصرف"));
        assertTrue(SafePreview.login("Verification code"));
        assertFalse(SafePreview.login("کدام روز؟"));
        assertEquals("کدام روز؟",SafePreview.preview("کدام روز؟"));
        assertTrue(SafePreview.sensitive("رمز یکبار مصرف"));
        assertTrue(SafePreview.sensitive("Login confirmation"));
        assertTrue(SafePreview.sensitive("۴ ۵ ۶ ۷"));
        assertTrue(SafePreview.sensitive("12-34-56"));
        assertFalse(SafePreview.sensitive("ساعت ۱۰ می‌بینمت"));
    }
}
