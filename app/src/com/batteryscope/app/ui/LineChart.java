package com.batteryscope.app.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;

/** 面积折线图（功率 / 电流 / 电压趋势） */
public class LineChart extends View {

    private float[] values = new float[0];
    private int color = C.accent;
    private float progress = 1f;
    private boolean animate = true;
    private int unitScale = 1;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);

    public LineChart(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        grid.setStyle(Paint.Style.STROKE);
        grid.setColor(C.divider);
        grid.setStrokeWidth(Ui.dpf(1));
    }

    public void setData(float[] v, int color) {
        this.values = v == null ? new float[0] : v;
        this.color = color;
        progress = animate ? 0f : 1f;
        if (animate) {
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(900);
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
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float pad = Ui.dpf(6);

        for (int i = 0; i <= 2; i++) {
            float y = pad + (h - pad * 2) * i / 2f;
            c.drawLine(pad, y, w - pad, y, grid);
        }
        if (values.length < 2) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(C.text3);
            p.setTextSize(Ui.dpf(11));
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.REG);
            c.drawText("等待数据…", w / 2f, h / 2f, p);
            return;
        }

        float max = 0.0001f;
        for (float v : values) max = Math.max(max, v);
        if (max < 0.01f) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(C.text3);
            p.setTextSize(Ui.dpf(11));
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.REG);
            c.drawText("读数为 0，等待采集变化…", w / 2f, h / 2f, p);
            return;
        }
        Path path = new Path();
        Path area = new Path();
        float stepX = (w - pad * 2) / (values.length - 1);
        int count = Math.max(2, (int) (values.length * progress));
        for (int i = 0; i < count; i++) {
            float x = pad + stepX * i;
            float y = pad + (h - pad * 2) * (1f - values[i] / max);
            if (i == 0) {
                path.moveTo(x, y);
                area.moveTo(x, h - pad);
                area.lineTo(x, y);
            } else {
                float px = pad + stepX * (i - 1);
                float py = pad + (h - pad * 2) * (1f - values[i - 1] / max);
                float mx = (px + x) / 2f;
                path.cubicTo(mx, py, mx, y, x, y);
                area.cubicTo(mx, py, mx, y, x, y);
            }
        }
        if (count > 1) {
            float lastX = pad + stepX * (count - 1);
            area.lineTo(lastX, h - pad);
            area.close();
            fillP.setShader(new LinearGradient(0, 0, 0, h,
                    C.withAlpha(color, 0.30f), C.withAlpha(color, 0.02f), Shader.TileMode.CLAMP));
            c.drawPath(area, fillP);
            line.setStrokeWidth(Ui.dpf(2.4f));
            line.setColor(color);
            c.drawPath(path, line);

            dot.setColor(C.mix(color, 0xFFFFFFFF, 0.55f));
            halo.setColor(C.withAlpha(color, 0.22f));
            c.drawCircle(lastX, 0, 0, dot); // 占位避免空 Paint
            float ly = pad + (h - pad * 2) * (1f - values[count - 1] / max);
            c.drawCircle(lastX, ly, Ui.dpf(5.5f), halo);
            c.drawCircle(lastX, ly, Ui.dpf(2.6f), dot);
        }
    }
}
