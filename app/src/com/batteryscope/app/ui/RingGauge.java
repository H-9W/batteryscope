package com.batteryscope.app.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;

public class RingGauge extends View {

    private float shown = 0f;
    private float target = 0f;
    private int level = 0;
    private boolean charging;
    private String stateText = "";
    private String subText = "";
    private ValueAnimator anim;

    private final Paint trackP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint numP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unitP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stateP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcRect = new RectF();
    private Shader sweep;
    private int sweepCol = Integer.MIN_VALUE;

    private static final float START = 135f;
    private static final float SWEEP = 270f;

    public RingGauge(Context c) {
        super(c);
        trackP.setStyle(Paint.Style.STROKE);
        trackP.setStrokeCap(Paint.Cap.ROUND);
        arcP.setStyle(Paint.Style.STROKE);
        arcP.setStrokeCap(Paint.Cap.ROUND);
        tickP.setStyle(Paint.Style.STROKE);
        numP.setTypeface(Ui.SEMI);
        numP.setLetterSpacing(-0.03f);
        unitP.setTypeface(Ui.SEMI);
        stateP.setTypeface(Ui.REG);
        subP.setTypeface(Ui.REG);
    }

    public void setData(int level, boolean charging, String state, String sub) {
        this.level = level;
        this.charging = charging;
        this.stateText = state == null ? "" : state;
        this.subText = sub == null ? "" : sub;
        float t = Math.max(0, Math.min(100, level));
        if (Math.abs(t - target) < 0.01f) {
            shown = t;
            target = t;
            invalidate();
            return;
        }
        target = t;
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(shown, target);
        anim.setDuration(700);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                shown = (float) a.getAnimatedValue();
                invalidate();
            }
        });
        anim.start();
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        int size = Math.min(w, h);
        float stroke = Ui.dpf(15);
        float pad = stroke / 2 + Ui.dpf(6);
        arcRect.set((w - size) / 2f + pad, (h - size) / 2f + pad,
                (w + size) / 2f - pad, (h + size) / 2f - pad);

        trackP.setStrokeWidth(stroke);
        trackP.setColor(C.track);
        c.drawArc(arcRect, START, SWEEP, false, trackP);

        // 刻度
        tickP.setStrokeWidth(Ui.dpf(1.4f));
        tickP.setColor(C.withAlpha(C.text3, 0.30f));
        for (int i = 0; i <= 20; i++) {
            float ang = (float) Math.toRadians(START + SWEEP * i / 20f);
            float cx = arcRect.centerX();
            float cy = arcRect.centerY();
            float r1 = arcRect.width() / 2f - stroke / 2 - Ui.dpf(4);
            float r2 = r1 - Ui.dpf(i % 5 == 0 ? 5 : 3);
            c.drawLine(cx + (float) Math.cos(ang) * r1, cy + (float) Math.sin(ang) * r1,
                    cx + (float) Math.cos(ang) * r2, cy + (float) Math.sin(ang) * r2, tickP);
        }

        int col = C.levelColor(level, charging);
        if (sweep == null || sweepCol != col) {
            sweepCol = col;
            sweep = new SweepGradient(arcRect.centerX(), arcRect.centerY(),
                    new int[]{C.mix(col, 0xFFFFFFFF, 0.25f), col, C.accentAlt, col},
                    new float[]{0f, 0.35f, 0.7f, 1f});
        }
        arcP.setShader(sweep);
        arcP.setStrokeWidth(stroke);
        c.drawArc(arcRect, START, SWEEP * (shown / 100f), false, arcP);
        arcP.setShader(null);

        // 中心百分数（整体水平居中）
        float cx = w / 2f;
        float cy = h / 2f;
        // 内圈半径：任何文字都必须落在这个圆里，绝不压到圆弧
        float rIn = arcRect.width() / 2f - stroke / 2f - Ui.dpf(5);
        numP.setColor(C.text);
        numP.setTextSize(Ui.dpf(46));
        numP.setTextAlign(Paint.Align.LEFT);
        String numTxt = String.valueOf(Math.round(shown));
        float unitSz = Ui.dpf(19);
        unitP.setColor(C.mix(C.text, C.text3, 0.35f));
        unitP.setTextSize(unitSz);
        unitP.setTextAlign(Paint.Align.LEFT);
        // 数字 + 单位整体宽度按圆心处的弦宽约束，四位数电量也不会顶到环上
        float maxCenter = chord(cx, cy, rIn, cy + Ui.dpf(4)) * 0.94f;
        float numSz = Ui.dpf(46);
        float gap = Ui.dpf(2);
        float total;
        while (true) {
            numP.setTextSize(numSz);
            float numW = numP.measureText(numTxt);
            float unitW = unitP.measureText("%");
            total = numW + gap + unitW;
            if (total <= maxCenter || numSz <= Ui.dpf(24)) break;
            numSz -= Ui.dpf(1.2f);
            unitP.setTextSize(Math.max(Ui.dpf(11), unitSz * numSz / Ui.dpf(46)));
        }
        float numW = numP.measureText(numTxt);
        float unitW = unitP.measureText("%");
        float baseY = cy + Ui.dpf(4);
        float startX = cx - (numW + gap + unitW) / 2f;
        c.drawText(numTxt, startX, baseY, numP);
        c.drawText("%", startX + numW + gap, baseY, unitP);

        // 状态行：按所在行（基线）的弦宽裁剪
        stateP.setColor(C.mix(col, C.text, 0.25f));
        float stateBase = baseY + Ui.dpf(25);
        drawFit(c, stateText, stateP, Ui.dpf(12.5f), Ui.dpf(9.5f), cx, stateBase,
                chord(cx, cy, rIn, stateBase) * 0.94f, Ui.REG);

        // 预计时间：同样按弦宽缩放 + 省略，永远收在圆内
        if (subText.length() > 0) {
            subP.setColor(C.text3);
            float subBase = baseY + Ui.dpf(42);
            drawFit(c, subText, subP, Ui.dpf(11), Ui.dpf(8), cx, subBase,
                    chord(cx, cy, rIn, subBase) * 0.94f, Ui.REG);
        }
    }

    /**
     * 圆心 (cx,cy)、半径 r 的圆在 y 处的弦长（左右各留一点余量由调用方乘系数）。
     * 越靠下弦越短，所以副文案的字号/截断必须按它来算。
     */
    private float chord(float cx, float cy, float r, float y) {
        float dy = Math.abs(y - cy);
        if (dy >= r) return Ui.dpf(8);
        return 2f * (float) Math.sqrt(r * r - dy * dy);
    }

    /** 在给定宽度内居中绘制：先等比缩小字号，仍然放不下再省略 */
    private void drawFit(Canvas c, String text, Paint p, float size, float minSize,
                         float cx, float baseline, float maxW, Typeface tf) {
        if (text == null || text.length() == 0) return;
        p.setTypeface(tf);
        p.setTextAlign(Paint.Align.CENTER);
        float sz = size;
        p.setTextSize(sz);
        float tw = p.measureText(text);
        if (tw > maxW) {
            sz = Math.max(minSize, sz * maxW / tw);
            p.setTextSize(sz);
        }
        String draw = text;
        if (p.measureText(draw) > maxW) {
            while (draw.length() > 1 && p.measureText(draw + "…") > maxW) {
                draw = draw.substring(0, draw.length() - 1);
            }
            draw = draw + "…";
        }
        c.drawText(draw, cx, baseline, p);
    }
}
