package com.batteryscope.app.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.batteryscope.app.C;

/**
 * 汇总卡里的组件占比条：圆角轨道 + 多段颜色，整条从 0 生长到目标比例。
 * 用自绘替代 LinearLayout + weight，避免刷新时反复 requestLayout。
 */
public class StackBar extends View {

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint segPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path clip = new Path();

    private double[] values = new double[0];
    private int[] colors = new int[0];
    private float progress = 1f;
    private ValueAnimator anim;

    public StackBar(Context c) {
        super(c);
        setWillNotDraw(false);
    }

    public void set(double[] values, int[] colors, boolean animate, long delay) {
        this.values = values == null ? new double[0] : values;
        this.colors = colors == null ? new int[0] : colors;
        if (!animate) {
            if (anim != null) anim.cancel();
            progress = 1f;
            invalidate();
            return;
        }
        if (anim != null) anim.cancel();
        progress = 0f;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(560);
        anim.setStartDelay(Math.max(0, delay));
        anim.setInterpolator(new DecelerateInterpolator(1.4f));
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                progress = (float) a.getAnimatedValue();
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
        if (values.length == 0 || progress <= 0f) return;

        double total = 0;
        for (double v : values) total += Math.max(0, v);
        if (total <= 0) return;

        clip.reset();
        clip.addRoundRect(rect, r, r, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clip);

        float x = 0f;
        float shown = w * progress;
        for (int i = 0; i < values.length && i < colors.length; i++) {
            double v = Math.max(0, values[i]);
            if (v <= 0) continue;
            float sw = (float) (shown * v / total);
            if (sw <= 0) continue;
            segPaint.setColor(colors[i]);
            rect.set(x, 0, x + sw, h);
            canvas.drawRect(rect, segPaint);
            x += sw;
        }
        canvas.restoreToCount(save);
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
