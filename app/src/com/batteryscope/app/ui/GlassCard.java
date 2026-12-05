package com.batteryscope.app.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.widget.LinearLayout;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;

/** 液态玻璃容器：背景模糊采样 + 半透明填充 + 镜面描边（全部走圆角路径，不裁切） */
public class GlassCard extends LinearLayout {

    private float radiusDp = 26f;
    private boolean strong = false;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF inset = new RectF();
    private final RectF glowRect = new RectF();
    private final int[] loc = new int[2];

    // 模糊采样着色器缓存（避免每帧重建对象导致掉帧）
    private BitmapShader shader;
    private Bitmap shaderBitmap;
    private final Matrix shaderMatrix = new Matrix();

    public GlassCard(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setWillNotDraw(false);
        int pad = Ui.dp(16);
        setPadding(pad, pad, pad, pad);
    }

    public GlassCard radius(float dp) {
        radiusDp = dp;
        invalidate();
        return this;
    }

    public GlassCard strong(boolean s) {
        strong = s;
        invalidate();
        return this;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int wd = getWidth();
        int ht = getHeight();
        if (wd <= 0 || ht <= 0) return;
        float r = Ui.dpf(radiusDp);
        inset.set(Ui.dpf(3), Ui.dpf(3), wd - Ui.dpf(3), ht - Ui.dpf(3));

        // 1) 背景模糊采样：直接用圆角矩形绘制，天然圆角，不会出现直角块
        Bitmap b = (Backdrop.shared == null || !Backdrop.shared.ok()) ? null : Backdrop.shared.blurred();
        if (b != null) {
            if (shaderBitmap != b || shader == null) {
                shaderBitmap = b;
                shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            }
            getLocationInWindow(loc);
            shaderMatrix.setScale(Backdrop.SCALE, Backdrop.SCALE);
            shaderMatrix.postTranslate(-loc[0], -loc[1]);
            shader.setLocalMatrix(shaderMatrix);
            bmpPaint.setShader(shader);
            canvas.drawRoundRect(inset, r, r, bmpPaint);
            bmpPaint.setShader(null);
        }

        // 2) 玻璃染色层
        fill.setColor(strong ? C.glassFillStrong : C.glassFill);
        canvas.drawRoundRect(inset, r, r, fill);

        // 3) 顶部柔光（同样走圆角矩形，避免裁切出直角）
        glowRect.set(inset.left, inset.top, inset.right, inset.top + ht * 0.55f);
        glow.setShader(new LinearGradient(0, inset.top, 0, glowRect.bottom,
                C.dark ? 0x22FFFFFF : 0x33FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(glowRect, r, r, glow);
        glow.setShader(null);

        // 4) 镜面描边：上亮下暗
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Ui.dpf(1.1f));
        stroke.setShader(new LinearGradient(0, 0, wd * 0.7f, ht,
                C.dark ? 0x33FFFFFF : 0x66FFFFFF, C.dark ? 0x0DFFFFFF : 0x1AFFFFFF,
                Shader.TileMode.CLAMP));
        canvas.drawRoundRect(inset, r, r, stroke);
        stroke.setShader(null);
    }
}
