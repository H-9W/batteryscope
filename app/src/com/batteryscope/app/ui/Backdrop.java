package com.batteryscope.app.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Build;

import com.batteryscope.app.C;
import com.batteryscope.app.Prefs;
import com.batteryscope.app.Ui;

/**
 * 背景：ColorOS 15 的柔和浅底 + ColorOS 16 的多光斑介质。
 * 同时维护一张 1/8 分辨率的模糊副本，供玻璃卡片采样，视觉上是真实高斯模糊。
 */
public class Backdrop {

    public static final int SCALE = 8;
    /** 1.2.2：设置里移除模糊强度选项后，统一用这个强度（≈55%，8px 采样下约 26px 视觉半径） */
    public static final float FIXED_STRENGTH = 0.55f;
    public static Backdrop shared;

    private Bitmap blurred;
    private int w, h;
    private boolean dark;
    private boolean ok;
    /** 1.2.1：上一次的强度，强度变了必须重算（原来只看尺寸/主题，拖滑杆没反应） */
    private float lastStrength = -1f;

    public Bitmap blurred() {
        return blurred;
    }

    /** 模糊副本是否可用于卡片采样（防止异常时整块变灰） */
    public boolean ok() {
        return ok && blurred != null && !blurred.isRecycled();
    }

    public void build(int width, int height, float strength) {
        if (width <= 0 || height <= 0) return;
        if (blurred != null && w == width && h == height && dark == C.dark
                && Math.abs(lastStrength - strength) < 0.04f) return;
        w = width;
        h = height;
        dark = C.dark;
        lastStrength = strength;

        int sw = Math.max(8, width / SCALE);
        int sh = Math.max(8, height / SCALE);
        Bitmap small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(small);
        sc.scale(sw / (float) width, sh / (float) height);
        paintMesh(sc, width, height);

        Bitmap out = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        Canvas oc = new Canvas(out);
        // 1.2.1：半径曲线放平缓。原来是 2..9（放大 8 倍等于 16..72px），
        // 滑到 100% 时整块背景糊成一片；现在 1..6（约 8..48px），中段区分更明显。
        float s = Math.max(0f, Math.min(1f, strength));
        float radius = 1.0f + 5.0f * s * s;
        Blur.boxBlur(small, (int) Math.max(1, Math.round(radius)));
        oc.drawBitmap(small, 0, 0, null);
        small.recycle();
        if (blurred != null) blurred.recycle();
        blurred = out;
        try {
            int px = out.getPixel(sw / 2, sh / 2);
            int rr = (px >> 16) & 0xFF;
            int gg = (px >> 8) & 0xFF;
            int bb = px & 0xFF;
            int al = (px >>> 24) & 0xFF;
            ok = al > 200 && (rr + gg + bb) > 60;
        } catch (Throwable t) {
            ok = false;
        }
    }

    /** 全屏绘制背景（不模糊） */
    public void draw(Canvas c, int width, int height) {
        paintMesh(c, width, height);
        // 顶部微亮 / 底部微暗，让层次更像 ColorOS
        Paint p = new Paint();
        p.setShader(new LinearGradient(0, 0, 0, height,
                C.dark ? 0x22000000 : 0x10FFFFFF, C.dark ? 0x44000000 : 0x18CFD6E4,
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, width, height, p);
    }

    public void paintMesh(Canvas c, int width, int height) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, width * 0.4f, height,
                C.base1, C.base2, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, width, height, p);
        p.setShader(null);

        int a = (int) (C.blobAlpha * 0.80f);   // 1.2.2：模糊强度改为固定
        blob(c, width * 0.10f, -height * 0.03f, width * 0.85f, C.blobA, a);
        blob(c, width * 0.98f, height * 0.08f, width * 0.78f, C.blobB, (int) (a * 0.9f));
        blob(c, width * 0.92f, height * 0.58f, width * 0.8f, C.blobC, (int) (a * 0.72f));
        blob(c, width * -0.02f, height * 0.96f, width * 0.85f, C.blobD, (int) (a * 0.8f));
    }

    private void blob(Canvas c, float cx, float cy, float r, int color, int alpha) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int inner = (color & 0x00FFFFFF) | (Math.min(255, alpha) << 24);
        int outer = (color & 0x00FFFFFF);
        p.setShader(new RadialGradient(cx, cy, r, inner, outer, Shader.TileMode.CLAMP));
        c.drawRect(cx - r, cy - r, cx + r, cy + r, p);
    }
}
