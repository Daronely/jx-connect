package org.jxconnect;

import org.junit.Test;
import static org.junit.Assert.*;

public class SafePreviewTest {
    @Test public void restrictSensitiveContent(){
        assertTrue(SafePreview.sensitive("رمز یکبار مصرف"));
        assertTrue(SafePreview.sensitive("Login confirmation"));
        assertTrue(SafePreview.sensitive("۴ ۵ ۶ ۷"));
        assertTrue(SafePreview.sensitive("12-34-56"));
        assertFalse(SafePreview.sensitive("ساعت ۱۰ می‌بینمت"));
    }
}
