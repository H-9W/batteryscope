package com.batteryscope.app.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;

/** 排行空态插画：柔光圆盘里的电池轮廓，内部电量缓慢呼吸 */
public class EmptyArt extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF body = new RectF();
    private final RectF cap = new RectF();
    private final RectF inner = new RectF();

    private float phase;
    private ValueAnimator anim;
    private Shader glow;
    private int glowSize = -1;
    private boolean glowDark;

    public EmptyArt(Context c) {
        super(c);
        setWillNotDraw(false);
        paint.setAntiAlias(true);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getVisibility() == VISIBLE) startPulse();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE) startPulse();
        else stopPulse();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopPulse();
        super.onDetachedFromWindow();
    }

    private void startPulse() {
        if (anim != null) return;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(2600);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setRepeatMode(ValueAnimator.REVERSE);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                phase = (float) a.getAnimatedValue();
                invalidate();
            }
        });
        anim.start();
    }

    private void stopPulse() {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float s = Math.min(w, h);
        float cx = w / 2f;
        float cy = h / 2f;

        // 柔光
        if (glow == null || glowSize != (int) s || glowDark != C.dark) {
            glowSize = (int) s;
            glowDark = C.dark;
            glow = new RadialGradient(cx, cy, s * 0.54f,
                    C.withAlpha(C.accent, C.dark ? 0.24f : 0.17f), 0x00000000,
                    Shader.TileMode.CLAMP);
        }
        paint.setShader(glow);
        canvas.drawCircle(cx, cy, s * 0.54f, paint);
        paint.setShader(null);

        // 玻璃盘
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Ui.dpf(1.2f));
        stroke.setColor(C.dark ? 0x2AFFFFFF : 0x33FFFFFF);
        canvas.drawCircle(cx, cy, s * 0.36f, stroke);
        paint.setColor(C.dark ? 0x0DFFFFFF : 0x12FFFFFF);
        canvas.drawCircle(cx, cy, s * 0.36f, paint);

        float bw = s * 0.34f;
        float bh = s * 0.165f;
        float left = cx - (bw + s * 0.045f) / 2f;
        body.set(left, cy - bh / 2f, left + bw, cy + bh / 2f);
        float r = bh * 0.30f;

        // 电池外壳
        stroke.setStrokeWidth(Ui.dpf(1.7f));
        stroke.setColor(C.withAlpha(C.text, 0.52f));
        canvas.drawRoundRect(body, r, r, stroke);

        // 电池正极
        cap.set(body.right + s * 0.012f, cy - bh * 0.20f,
                body.right + s * 0.038f, cy + bh * 0.20f);
        paint.setColor(C.withAlpha(C.text, 0.30f));
        canvas.drawRoundRect(cap, r * 0.6f, r * 0.6f, paint);

        // 内部电量（呼吸）
        float pad = bh * 0.17f;
        float frac = 0.58f + 0.06f * phase;
        inner.set(body.left + pad, body.top + pad,
                body.left + pad + (body.width() - pad * 2f) * frac, body.bottom - pad);
        paint.setColor(C.withAlpha(C.accent, 0.28f + 0.14f * phase));
        canvas.drawRoundRect(inner, r * 0.65f, r * 0.65f, paint);

        // 几粒上升的能量点
        paint.setColor(C.withAlpha(C.accent, 0.35f - 0.25f * phase));
        canvas.drawCircle(cx - s * 0.16f, cy - s * 0.20f - s * 0.05f * phase, s * 0.012f, paint);
        paint.setColor(C.withAlpha(C.accent, 0.18f + 0.18f * phase));
        canvas.drawCircle(cx + s * 0.17f, cy - s * 0.16f + s * 0.04f * phase, s * 0.009f, paint);
    }
}
