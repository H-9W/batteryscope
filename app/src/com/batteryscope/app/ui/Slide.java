package com.batteryscope.app.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;

/**
 * 自绘滑杆（1.0.3）。
 *
 * 替换设置页里的原生 SeekBar：原生 thumb 在 0% / 100% 两个端点上会被控件边界裁掉一半，
 * 看起来"有一半露在外面"。这里把轨道两端各让出一个 thumb 半径，
 * thumb 圆心只在 [padX, w-padX] 之间移动，任何取值都完整显示在轨道内。
 */
public class Slide extends View {

    public interface Listener {
        void onProgress(int value, boolean fromUser);

        void onCommit(int value);
    }

    private int max = 100;
    private int value = 0;
    private float pos = 0f;          // 0..1 连续位置
    private boolean touching = false;
    private float press = 0f;        // 按下时的缩放系数
    private Listener listener;
    private ValueAnimator anim;

    private final Paint trackP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleTxP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();
    private final RectF bubbleRect = new RectF();
    private Shader fillShader;
    private int shaderW = -1;
    private int shaderH = -1;

    public Slide(Context c) {
        super(c);
        setClickable(true);
        ringP.setStyle(Paint.Style.STROKE);
        ringP.setStrokeWidth(Ui.dpf(1.2f));
        bubbleTxP.setTextAlign(Paint.Align.CENTER);
        bubbleTxP.setTypeface(Ui.SEMI);
    }

    public Slide max(int m) {
        this.max = Math.max(1, m);
        requestLayout();
        return this;
    }

    public Slide listener(Listener l) {
        this.listener = l;
        return this;
    }

    public void setProgress(int v, boolean animate) {
        int nv = Math.max(0, Math.min(max, v));
        value = nv;
        float target = nv / (float) max;
        if (animate) {
            if (anim != null) anim.cancel();
            anim = ValueAnimator.ofFloat(pos, target);
            anim.setDuration(220);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    pos = (float) a.getAnimatedValue();
                    invalidate();
                }
            });
            anim.start();
        } else {
            pos = target;
            invalidate();
        }
    }

    public int progress() {
        return value;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int h = resolveSize(Ui.dp(40), heightSpec);
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), h);
    }

    private float padX() {
        return Ui.dpf(13f);
    }

    private float trackY() {
        return getHeight() * (touching ? 0.60f : 0.52f);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float pad = padX();
        float usable = Math.max(1f, w - pad * 2f);
        float cy = trackY();
        float th = Ui.dpf(6f);

        trackRect.set(pad, cy - th / 2f, w - pad, cy + th / 2f);
        trackP.setColor(C.dark ? 0x2AFFFFFF : 0x1A101828);
        c.drawRoundRect(trackRect, th / 2f, th / 2f, trackP);

        float tx = pad + usable * Ui.clamp(pos, 0f, 1f);
        if (tx > pad + 0.5f) {
            if (fillShader == null || shaderW != w || shaderH != h) {
                shaderW = w;
                shaderH = h;
                fillShader = new LinearGradient(pad, 0, w - pad, 0,
                        C.accent, C.accentAlt, Shader.TileMode.CLAMP);
            }
            fillP.setShader(fillShader);
            RectF fill = new RectF(pad, cy - th / 2f, tx, cy + th / 2f);
            c.drawRoundRect(fill, th / 2f, th / 2f, fillP);
            fillP.setShader(null);
        }

        // thumb：圆心永远落在 [pad, w-pad]，两端都不会被裁掉
        float r = Ui.dpf(10.5f) * (1f + 0.12f * press);
        glowP.setColor(C.withAlpha(C.accent, 0.20f));
        c.drawCircle(tx, cy, r + Ui.dpf(3.5f), glowP);
        thumbP.setShader(new LinearGradient(tx, cy - r, tx, cy + r,
                C.mix(C.accent, 0xFFFFFFFF, 0.35f), C.accent, Shader.TileMode.CLAMP));
        c.drawCircle(tx, cy, r, thumbP);
        thumbP.setShader(null);
        ringP.setColor(C.withAlpha(0xFFFFFFFF, 0.75f));
        c.drawCircle(tx, cy, r - Ui.dpf(1.1f), ringP);

        if (touching) {
            String label = Math.round(Ui.clamp(pos, 0f, 1f) * max) + "%";
            bubbleTxP.setTextSize(Ui.dpf(11.5f));
            bubbleTxP.setColor(0xFFFFFFFF);
            float tw = bubbleTxP.measureText(label);
            float bw = tw + Ui.dpf(16f);
            float bh = Ui.dpf(21f);
            float left = Math.max(Ui.dpf(1f), Math.min(w - bw - Ui.dpf(1f), tx - bw / 2f));
            float bottom = cy - r - Ui.dpf(5f);
            bubbleRect.set(left, bottom - bh, left + bw, bottom);
            bubbleP.setColor(C.withAlpha(C.accent, 0.92f));
            c.drawRoundRect(bubbleRect, bh / 2f, bh / 2f, bubbleP);
            c.drawText(label, bubbleRect.centerX(), bottom - bh / 2f + Ui.dpf(4f), bubbleTxP);
        }
    }

    private float downX = 0f, downY = 0f;
    private boolean dragging = false;

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float pad = padX();
        float usable = Math.max(1f, getWidth() - pad * 2f);
        float slop = Ui.dpf(5);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                touching = true;
                dragging = false;
                setPressed(true);
                downX = e.getX();
                downY = e.getY();
                animatePress(1f);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - downX;
                float dy = e.getY() - downY;
                if (!dragging) {
                    // 横向意图才接管手势，纵向拖动交还给滚动容器（页面依旧能上下滑）
                    if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
                        dragging = true;
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    } else if (Math.abs(dy) > slop) {
                        touching = false;
                        setPressed(false);
                        animatePress(0f);
                        invalidate();
                        return false;
                    }
                }
                if (dragging) updateFromTouch(e.getX(), pad, usable);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                boolean cancel = e.getActionMasked() == MotionEvent.ACTION_CANCEL;
                touching = false;
                setPressed(false);
                animatePress(0f);
                if (!cancel) {
                    // 点按轨道直接跳到该位置，拖动结束按松手位置定值
                    updateFromTouch(e.getX(), pad, usable);
                    if (listener != null) listener.onCommit(value);
                }
                performClick();
                invalidate();
                return true;
            }
        }
        return super.onTouchEvent(e);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private void updateFromTouch(float x, float pad, float usable) {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        float p = Ui.clamp((x - pad) / usable, 0f, 1f);
        pos = p;
        int nv = Math.round(p * max);
        if (nv != value && listener != null) listener.onProgress(nv, true);
        value = nv;
        invalidate();
    }

    private void animatePress(float to) {
        ValueAnimator a = ValueAnimator.ofFloat(press, to);
        a.setDuration(140);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator an) {
                press = (float) an.getAnimatedValue();
                invalidate();
            }
        });
        a.start();
    }
}
