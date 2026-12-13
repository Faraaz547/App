package app.dualmind.personal;

import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

public class PhotoProvider extends ContentProvider {
    static final String AUTHORITY = "app.dualmind.personal.camera";

    static File file(Context ctx, Uri uri) {
        String name = uri.getLastPathSegment();
        if (name == null || !name.matches("shot-[a-f0-9-]+\\.jpg")) throw new SecurityException();
        return new File(ctx.getCacheDir(), name);
    }

    public boolean onCreate() { return true; }
    public String getType(Uri uri) { return "image/jpeg"; }
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(file(getContext(),uri), ParcelFileDescriptor.parseMode(mode));
    }
    public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
        File f = file(getContext(),uri);
        MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        c.addRow(new Object[]{f.getName(), f.length()});
        return c;
    }
    public Uri insert(Uri uri, ContentValues v) { throw new UnsupportedOperationException(); }
    public int delete(Uri uri,String s,String[] a) { throw new UnsupportedOperationException(); }
    public int update(Uri uri,ContentValues v,String s,String[] a) { throw new UnsupportedOperationException(); }
}
