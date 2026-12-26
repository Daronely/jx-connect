package org.jxconnect;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;
import android.util.Base64;

/** Public bootstrap material only. The shell still needs a live invitation. */
public final class UsbInvite extends ContentProvider {
    public boolean onCreate() { return true; }

    public Cursor query(Uri uri, String[] projection, String where, String[] args, String sort) {
        if (Binder.getCallingUid() != 2000 || !"/info".equals(uri.getPath()))
            throw new SecurityException("USB shell only");
        MatrixCursor rows = new MatrixCursor(new String[]{"address", "ca"});
        SharingService service = SharingService.current;
        InboxHost host = service == null ? null : service.host;
        if (host != null && host.usbInvitation())
            rows.addRow(new Object[]{host.getIp(), Base64.encodeToString(host.getCertificate(), Base64.NO_WRAP)});
        return rows;
    }

    public String getType(Uri uri) { return null; }
    public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    public int update(Uri uri, ContentValues values, String where, String[] args) { throw new UnsupportedOperationException(); }
    public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
}
