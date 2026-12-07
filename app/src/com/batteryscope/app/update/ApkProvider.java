package com.batteryscope.app.update;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * 只读的安装包出口（1.3.1）。
 *
 * <p>Android 7 起 {@code file://} 的 Uri 不能再跨应用传递，而项目不依赖 AndroidX，
 * 所以这里手写一个只有几十行的 ContentProvider：只暴露缓存目录里固定的 {@code update.apk}，
 * 不认任意路径、不允许写入，安装器通过临时授权读取一次即可。</p>
 */
public final class ApkProvider extends ContentProvider {

    public static final String AUTHORITY = "com.batteryscope.app.update";

    public static Uri uri() {
        return new Uri.Builder().scheme("content").authority(AUTHORITY)
                .appendPath(Updater.APK_FILE).build();
    }

    private File apk() {
        return new File(getContext().getCacheDir(), Updater.APK_FILE);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("只读");
        File f = apk();
        if (!f.exists()) throw new FileNotFoundException("安装包还没下载好");
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        File f = apk();
        String[] cols = projection != null ? projection
                : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
            else if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = "BatteryScope.apk";
            else row[i] = null;
        }
        c.addRow(row);
        return c;
    }

    @Override
    public String getType(Uri uri) {
        return Updater.APK_MIME;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        return 0;
    }
}
