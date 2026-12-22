package org.jxconnect;

import org.junit.Test;
import static org.junit.Assert.*;

public class ReplyApprovalTest {
    @Test public void restrictToOriginalOwnerAndConfirmation() {
        ReplyApproval gate = new ReplyApproval();
        ReplyApproval.Draft d = new ReplyApproval.Draft("fixture","draft",0);
        d.prompt=31;
        gate.offer(d);
        assertNull(gate.consume(1,2,1,31,d.nonce,5));
        assertNull(gate.consume(1,1,2,31,d.nonce,6));
        assertNull(gate.consume(1,1,1,32,d.nonce,7));
        assertNull(gate.consume(1,1,1,31,"old",8));
        assertSame(d,gate.consume(1,1,1,31,d.nonce,9));
        assertNull(gate.consume(1,1,1,31,d.nonce,10));
        gate.offer(d);
        assertNull(gate.consume(1,1,1,31,d.nonce,90000));
        gate.offer(d);
        assertSame(d,gate.consume(1,1,1,31,"cancel"+d.nonce,9));
        assertNull(gate.consume(1,1,1,31,d.nonce,10));
    }
    @Test public void noUnknownSenderOrAdvertisingCode() throws Exception {
        org.json.JSONObject book=TelegramSettings.aliases("09120000000=Fixture");
        assertEquals("Fixture",book.getString(TelegramSettings.normalize("+989120000000")));
        assertFalse(book.has(TelegramSettings.normalize("AD")));
        assertFalse(book.has(TelegramSettings.normalize("09120000001")));
        assertThrows(IllegalArgumentException.class,()->TelegramSettings.aliases("1234=Ad"));
        assertThrows(IllegalArgumentException.class,()->TelegramSettings.aliases("09120000000=X\n09120000001=X"));
    }
}
