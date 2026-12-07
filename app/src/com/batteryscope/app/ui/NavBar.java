package com.batteryscope.app.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;

/** 悬浮玻璃导航栏：底部胶囊 + 滑动高亮块 */
public class NavBar extends View {

    public interface OnTab {
        void onTab(int index);
    }

    private static final String[] LABELS = {"概览", "排行", "详情", "设置"};
    private int selected = 0;
    private float indicator = 0f;
    private OnTab cb;
    private boolean dragging = false;
    private float downX = 0f;
    private int downIndex = 0;
    private ValueAnimator anim;

    private final Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint softShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hi = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();

    public NavBar(Context c) {
        super(c);
        setWillNotDraw(false);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(Ui.dpf(1));
        iconP.setStyle(Paint.Style.STROKE);
        iconP.setStrokeCap(Paint.Cap.ROUND);
        textP.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        textP.setTextAlign(Paint.Align.CENTER);
        // 阴影走系统 elevation：按圆角轮廓绘制，能画到视图外，不会像自绘阴影那样被裁成直角块
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                float m = Ui.dpf(2);
                float r = (v.getHeight() - m * 2) / 2f;
                o.setRoundRect((int) m, (int) m,
                        (int) (v.getWidth() - m), (int) (v.getHeight() - m), Math.max(0f, r));
            }
        });
        // 不用投影：任何投影在部分机型上都会被裁成直角块，改用描边 + 渐变提亮做出层次
        setElevation(0f);
    }

    public void setCallback(OnTab cb) {
        this.cb = cb;
    }

    public void setSelected(int i, boolean animate) {
        selected = i;
        if (anim != null) anim.cancel();
        if (animate) {
            anim = ValueAnimator.ofFloat(indicator, i);
            anim.setDuration(240);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator an) {
                    indicator = (float) an.getAnimatedValue();
                    invalidate();
                }
            });
            anim.start();
        } else {
            indicator = i;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float margin = Ui.dpf(2);
        float r = (h - margin * 2) / 2f;
        rect.set(margin, margin, w - margin, h - margin);

        // 玻璃底（阴影由 elevation 按圆角轮廓绘制）
        pill.setColor(C.dark ? 0xE6141820 : 0xF2FFFFFF);
        c.drawRoundRect(rect, r, r, pill);

        Shader sh = new LinearGradient(0, 0, 0, h,
                C.dark ? 0x1AFFFFFF : 0xD9FFFFFF, C.dark ? 0x08FFFFFF : 0x80FFFFFF,
                Shader.TileMode.CLAMP);
        pill.setShader(sh);
        c.drawRoundRect(rect, r, r, pill);
        pill.setShader(null);

        border.setColor(C.glassBorder);
        c.drawRoundRect(rect, r, r, border);

        // 高亮块
        float itemW = (w - margin * 2) / LABELS.length;
        float cx = margin + itemW * (indicator + 0.5f);
        RectF hrect = new RectF(cx - itemW * 0.5f + Ui.dpf(3), margin + Ui.dpf(4),
                cx + itemW * 0.5f - Ui.dpf(3), h - margin - Ui.dpf(4));
        hi.setShader(new LinearGradient(0, hrect.top, 0, hrect.bottom,
                C.withAlpha(C.accent, C.dark ? 0.34f : 0.16f),
                C.withAlpha(C.accent, C.dark ? 0.12f : 0.05f), Shader.TileMode.CLAMP));
        c.drawRoundRect(hrect, hrect.height() / 2f, hrect.height() / 2f, hi);
        hi.setShader(null);

        // 图标与文字
        for (int i = 0; i < LABELS.length; i++) {
            float ix = margin + itemW * (i + 0.5f);
            boolean on = Math.abs(indicator - i) < 0.4f;
            int col = on ? C.accent : C.text3;
            float alpha = on ? 1f : 0.85f;
            iconP.setColor(C.withAlpha(col, alpha));
            iconP.setStrokeWidth(Ui.dpf(1.9f));
            drawIcon(c, i, ix, h * 0.40f, Ui.dpf(9.5f));

            textP.setColor(C.withAlpha(on ? C.accent : C.text3, on ? 1f : 0.9f));
            textP.setTextSize(Ui.dpf(9.5f));
            c.drawText(LABELS[i], ix, h - Ui.dpf(9), textP);
            if (on) {
                glow.setColor(C.withAlpha(C.accent, 0.9f));
            }
        }
    }

    private void drawIcon(Canvas c, int i, float cx, float cy, float s) {
        path.reset();
        switch (i) {
            case 0: // 概览：圆弧仪表
                c.drawCircle(cx, cy, s, iconP);
                iconP.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy + s * 0.15f, s * 0.42f, iconP);
                iconP.setStyle(Paint.Style.STROKE);
                break;
            case 1: // 排行：柱
                float bw = s * 0.42f;
                RectF r1 = new RectF(cx - s + bw / 2, cy + s * 0.35f, cx - s + bw * 1.5f, cy + s);
                RectF r2 = new RectF(cx - bw / 2, cy - s * 0.15f, cx + bw / 2, cy + s);
                RectF r3 = new RectF(cx + s - bw * 1.5f, cy - s * 0.62f, cx + s - bw / 2, cy + s);
                c.drawRoundRect(r1, bw / 2, bw / 2, iconP);
                c.drawRoundRect(r2, bw / 2, bw / 2, iconP);
                c.drawRoundRect(r3, bw / 2, bw / 2, iconP);
                break;
            case 2: // 详情：折线
                path.moveTo(cx - s, cy + s * 0.5f);
                path.lineTo(cx - s * 0.25f, cy - s * 0.55f);
                path.lineTo(cx + s * 0.2f, cy + s * 0.35f);
                path.lineTo(cx + s, cy - s * 0.7f);
                c.drawPath(path, iconP);
                iconP.setStyle(Paint.Style.FILL);
                c.drawCircle(cx + s, cy - s * 0.7f, Ui.dpf(1.8f), iconP);
                iconP.setStyle(Paint.Style.STROKE);
                break;
            default: // 设置：齿轮
                c.drawCircle(cx, cy, s * 0.62f, iconP);
                for (int k = 0; k < 8; k++) {
                    float a = (float) (Math.PI * 2 * k / 8);
                    float rr1 = s * 0.78f;
                    float rr2 = s * 1.02f;
                    c.drawLine(cx + (float) Math.cos(a) * rr1, cy + (float) Math.sin(a) * rr1,
                            cx + (float) Math.cos(a) * rr2, cy + (float) Math.sin(a) * rr2, iconP);
                }
                break;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int w = getWidth();
        float margin = Ui.dpf(2);
        float itemW = (w - margin * 2) / LABELS.length;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // 1.3.5：按下时不再把高亮块拽到手指底下 —— 原来点一下没滑动就松手，
                // 高亮块会先「往左飘」再弹回原位，看着像导航栏在乱跳
                if (anim != null) anim.cancel();
                dragging = false;
                downX = e.getX();
                downIndex = selected;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) {
                    // 横向意图明确才接管，避免轻点 / 纵向滑动时误移动高亮块
                    if (Math.abs(e.getX() - downX) > Ui.dpf(6)) {
                        dragging = true;
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    } else {
                        return true;
                    }
                }
                indicator = clampPos((e.getX() - margin) / itemW - 0.5f);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP: {
                int target = dragging
                        ? Math.max(0, Math.min(LABELS.length - 1, Math.round(indicator)))
                        : Math.max(0, Math.min(LABELS.length - 1,
                        (int) Math.floor((e.getX() - margin) / itemW)));
                dragging = false;
                setSelected(target, true);
                if (target != downIndex && cb != null) cb.onTab(target);
                performClick();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                setSelected(selected, true);
                return true;
        }
        return super.onTouchEvent(e);
    }

    private float clampPos(float p) {
        return Math.max(0f, Math.min(LABELS.length - 1, p));
    }
}
