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
import com.batteryscope.app.Ui;

/** 柱状图：日损耗（30 天）与小时分布（24 段） */
public class BarChart extends View {

    private float[] values = new float[0];
    private String[] labels = new String[0];
    private int highlight = -1;
    private int color = C.accent;
    private float progress = 1f;

    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barHi = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private Shader barSh, hiSh;
    private float shTop = -1, shBottom = -1;
    private int shColor = 0;

    public BarChart(Context c) {
        super(c);
        txt.setTypeface(Ui.REG);
        txt.setTextAlign(Paint.Align.CENTER);
        base.setColor(C.track);
        base.setStrokeWidth(Ui.dpf(1));
    }

    public void setData(float[] v, String[] labels, int highlight, int color) {
        this.values = v == null ? new float[0] : v;
        this.labels = labels == null ? new String[0] : labels;
        this.highlight = highlight;
        this.color = color;
        progress = 0f;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(800);
        a.setInterpolator(new DecelerateInterpolator());
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator an) {
                progress = (float) an.getAnimatedValue();
                invalidate();
            }
        });
        if (isAttachedToWindow()) a.start();
        else progress = 1f;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0 || values.length == 0) return;
        float labelH = Ui.dpf(16);
        float top = Ui.dpf(6);
        float bottom = h - labelH;
        float max = 0.0001f;
        for (float v : values) max = Math.max(max, v);

        int n = values.length;
        float gap = Ui.dpf(n > 20 ? 2.5f : 6f);
        float bw = (w - gap * (n - 1)) / n;
        float minBar = Ui.dpf(3);

        if (barSh == null || shTop != top || shBottom != bottom || shColor != color) {
            shTop = top;
            shBottom = bottom;
            shColor = color;
            barSh = new LinearGradient(0, top, 0, bottom,
                    C.withAlpha(color, 0.95f), C.withAlpha(color, 0.35f), Shader.TileMode.CLAMP);
            hiSh = new LinearGradient(0, top, 0, bottom,
                    C.mix(color, 0xFFFFFFFF, 0.35f), color, Shader.TileMode.CLAMP);
        }
        bar.setShader(barSh);
        barHi.setShader(hiSh);

        c.drawLine(0, bottom, w, bottom, base);

        for (int i = 0; i < n; i++) {
            float bh = (bottom - top) * (values[i] / max) * progress;
            bh = Math.max(values[i] > 0 ? minBar : Ui.dpf(1.5f), bh);
            float left = i * (bw + gap);
            r.set(left, bottom - bh, left + bw, bottom);
            float rad = Math.min(bw / 2f, Ui.dpf(4));
            c.drawRoundRect(r, rad, rad, i == highlight ? barHi : bar);

            if (labels.length > i && labels[i] != null) {
                txt.setColor(i == highlight ? C.text : C.text3);
                txt.setTextSize(Ui.dpf(n > 20 ? 8.5f : 9.5f));
                float half = txt.measureText(labels[i]) / 2f;
                float cx = left + bw / 2f;
                // 首尾标签贴边时向内收，避免被裁掉半个字
                cx = Math.max(half, Math.min(w - half, cx));
                c.drawText(labels[i], cx, h - Ui.dpf(3), txt);
            }
        }
    }
}
