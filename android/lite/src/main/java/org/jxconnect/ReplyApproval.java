package org.jxconnect;

import java.util.UUID;

/** One single-use Telegram confirmation per running session. */
final class ReplyApproval {
    static final class Draft {
        final String nonce = UUID.randomUUID().toString();
        final String number,text;
        final long expires;
        long prompt;
        Draft(String number,String text,long now) {
            this.number=number;
            this.text=text;
            expires=now+90000;
        }
    }
    private Draft pending;
    synchronized void offer(Draft draft) { pending=draft; }
    synchronized void clear() { pending=null; }
    synchronized void expire(long now) {
        if (pending!=null && now>=pending.expires) clear();
    }
    synchronized Draft consume(long owner,long from,long chat,long prompt,String data,long now) {
        expire(now);
        Draft d=pending;
        if (owner<=0 || owner!=from || owner!=chat || d==null || prompt!=d.prompt) return null;
        if (!data.equals(d.nonce) && !data.equals("cancel"+d.nonce)) return null;
        clear();
        return d;
    }
}
