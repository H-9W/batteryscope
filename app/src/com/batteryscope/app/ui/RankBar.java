package com.batteryscope.app.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.batteryscope.app.C;

/** 排行列表里的细进度条：圆角轨道 + 渐变填充，刷新时从 0 长到目标值 */
public class RankBar extends View {

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private float target;
    private float value;
    private int c1 = C.accent;
    private int c2 = C.accentAlt;
    private Shader shader;
    private int shaderW = -1;
    private ValueAnimator anim;

    public RankBar(Context c) {
        super(c);
        setWillNotDraw(false);
        trackPaint.setColor(C.track);
    }

    public RankBar colors(int from, int to) {
        c1 = from;
        c2 = to;
        shader = null;
        shaderW = -1;
        invalidate();
        return this;
    }

    public void setFraction(float v, boolean animate, long delay) {
        target = Math.max(0f, Math.min(1f, v));
        if (!animate) {
            if (anim != null) anim.cancel();
            value = target;
            invalidate();
            return;
        }
        if (anim != null) anim.cancel();
        value = 0f;
        anim = ValueAnimator.ofFloat(0f, target);
        anim.setDuration(480);
        anim.setStartDelay(Math.max(0, delay));
        anim.setInterpolator(new DecelerateInterpolator(1.5f));
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                value = (float) a.getAnimatedValue();
                invalidate();
            }
        });
        anim.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float r = h / 2f;
        rect.set(0, 0, w, h);
        trackPaint.setColor(C.track);
        canvas.drawRoundRect(rect, r, r, trackPaint);

        if (value <= 0f) return;
        if (shader == null || shaderW != w) {
            shaderW = w;
            shader = new LinearGradient(0, 0, w, 0, c1, c2, Shader.TileMode.CLAMP);
        }
        fillPaint.setShader(shader);
        float fw = Math.max(h, w * value);
        rect.set(0, 0, fw, h);
        canvas.drawRoundRect(rect, r, r, fillPaint);
        fillPaint.setShader(null);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        super.onDetachedFromWindow();
    }
}
