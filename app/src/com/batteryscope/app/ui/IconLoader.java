package com.batteryscope.app.ui;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import java.util.HashMap;
import java.util.Map;

public final class IconLoader {

    private static final Map<String, Bitmap> CACHE = new HashMap<>();

    private IconLoader() {
    }

    public static Bitmap icon(Context c, String pkg, int sizePx) {
        if (pkg == null || pkg.length() == 0) return fallback(c, sizePx);
        String key = pkg + "@" + sizePx;
        Bitmap b = CACHE.get(key);
        if (b != null && !b.isRecycled()) return b;
        try {
            PackageManager pm = c.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            Drawable d = pm.getApplicationIcon(ai);
            b = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(b);
            d.setBounds(0, 0, sizePx, sizePx);
            d.draw(canvas);
            b = circle(b, sizePx);
        } catch (Throwable t) {
            b = fallback(c, sizePx);
        }
        CACHE.put(key, b);
        return b;
    }

    public static String label(Context c, String pkg) {
        if (pkg == null || pkg.length() == 0) return "系统";
        try {
            PackageManager pm = c.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence cs = pm.getApplicationLabel(ai);
            if (cs != null && cs.length() > 0) return cs.toString();
            return pkg.substring(pkg.lastIndexOf('.') + 1);
        } catch (Throwable t) {
            return pkg.substring(pkg.lastIndexOf('.') + 1);
        }
    }

    public static Bitmap fallback(Context c, int sizePx) {
        String key = "fallback@" + sizePx;
        Bitmap b = CACHE.get(key);
        if (b != null) return b;
        b = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(com.batteryscope.app.C.dark ? 0xFF2A3242 : 0xFFD8DEEA);
        canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f, p);
        p.setColor(com.batteryscope.app.C.dark ? 0xFF9AA6BC : 0xFF6A7488);
        p.setTextSize(sizePx * 0.42f);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(com.batteryscope.app.Ui.SEMI);
        canvas.drawText("AP", sizePx / 2f, sizePx / 2f + sizePx * 0.15f, p);
        CACHE.put(key, b);
        return b;
    }

    private static Bitmap circle(Bitmap src, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(size / 2f, size / 2f, size / 2f, p);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_OVER));
        c.drawBitmap(src, new Rect(0, 0, src.getWidth(), src.getHeight()),
                new Rect(0, 0, size, size), p);
        // 圆角裁切
        Bitmap masked = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas mc = new Canvas(masked);
        Paint mp = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.setBitmap(null);
        mc.drawBitmap(out, 0, 0, null);
        mp.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        Paint shape = new Paint(Paint.ANTI_ALIAS_FLAG);
        shape.setColor(0xFF000000);
        mc.drawCircle(size / 2f, size / 2f, size / 2f, shape);
        mc.drawRect(0, 0, size, size, mp);
        return masked;
    }
}
