package com.batteryscope.app.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;

/**
 * 分段选择器（1 秒 / 5 秒 / 10 秒 / 1 分钟、1/7/15/30 天…）。
 * 交互与底部导航栏一致：按住即可滑动，高亮块跟随手指移动，松手落到最近一项。
 */
public class Chips extends View {

    public interface OnPick {
        void onPick(int index);
    }

    private String[] items = new String[0];
    private int selected = 0;
    private float pos = 0f;          // 高亮块位置，单位=项
    private boolean dragging = false;
    private float downX = 0f, downY = 0f;
    private OnPick cb;
    private int heightDp = 38;
    private ValueAnimator anim;

    private final Paint trackFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hiFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF hiRect = new RectF();

    public Chips(Context c) {
        super(c);
        setWillNotDraw(false);
        setClickable(true);
        trackStroke.setStyle(Paint.Style.STROKE);
        trackStroke.setStrokeWidth(Ui.dpf(0.8f));
        textP.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        textP.setTextAlign(Paint.Align.CENTER);
    }

    public Chips height(int dp) {
        heightDp = dp;
        requestLayout();
        return this;
    }

    public Chips setup(String[] labels, int initial, OnPick cb) {
        this.items = labels;
        this.cb = cb;
        this.selected = Math.max(0, Math.min(labels.length - 1, initial));
        this.pos = this.selected;
        StringBuilder cd = new StringBuilder();
        for (int i = 0; i < labels.length; i++) {
            if (i > 0) cd.append('、');
            cd.append(labels[i]);
        }
        setContentDescription(cd.toString());
        requestLayout();
        invalidate();
        return this;
    }

    public Chips setup(String[] labels, int initial) {
        return setup(labels, initial, null);
    }

    public void setSelected(int idx) {
        if (items.length == 0) return;
        selected = Math.max(0, Math.min(items.length - 1, idx));
        animateTo(selected, 240);
    }

    public int selected() {
        return selected;
    }

    // ------------------------------------------------------------ 测量与绘制

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int h = resolveSize(Ui.dp(heightDp), heightSpec);
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), h);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0 || items.length == 0) return;
        float margin = Ui.dpf(1);
        float r = (h - margin * 2) / 2f;
        rect.set(margin, margin, w - margin, h - margin);

        trackFill.setColor(C.dark ? 0x14FFFFFF : 0x12001028);
        c.drawRoundRect(rect, r, r, trackFill);
        trackStroke.setColor(C.glassBorder);
        c.drawRoundRect(rect, r, r, trackStroke);

        float itemW = (w - margin * 2) / items.length;
        float gap = Ui.dpf(2.5f);
        float cx = margin + itemW * (pos + 0.5f);
        // 高亮块夹在轨道内：首项/末项的高亮左右都留 gap，不会被裁掉或压到描边上
        float halfW = itemW * 0.5f - gap;
        float left = Ui.clamp(cx - halfW, margin + gap, w - margin - gap - halfW * 2f);
        hiRect.set(left, margin + gap, left + halfW * 2f, h - margin - gap);
        float hr = Math.min(hiRect.height() / 2f, halfW);
        hiFill.setColor(C.withAlpha(C.accent, C.dark ? 0.34f : 0.14f));
        c.drawRoundRect(hiRect, hr, hr, hiFill);

        float cy = h / 2f;
        textP.setTextSize(Ui.dpf(12.5f));
        float limit = itemW - Ui.dpf(8);
        if (textP.measureText("30 天") > limit) textP.setTextSize(Ui.dpf(11.5f));
        // 先定字号再算基线，文字才会真正垂直居中（否则首帧会偏上）
        // 中文没有下伸部，按 ascent 取中点做视觉居中，比 font box 中点更贴中心
        float baseline = cy - textP.ascent() / 2f;
        for (int i = 0; i < items.length; i++) {
            float tx = margin + itemW * (i + 0.5f);
            float d = Math.min(1f, Math.abs(pos - i));
            textP.setColor(C.mix(C.accent, C.text2, d));
            c.drawText(items[i], tx, baseline, textP);
        }
    }

    // ------------------------------------------------------------ 触摸交互

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (items.length == 0) return false;
        float slop = Ui.dpf(4);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                if (anim != null) anim.cancel();
                dragging = false;
                downX = e.getX();
                downY = e.getY();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - downX;
                float dy = e.getY() - downY;
                if (!dragging) {
                    // 横向意图才接管手势，纵向拖动交还给滚动容器，页面依旧能上下滑
                    if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
                        dragging = true;
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    } else if (Math.abs(dy) > slop) {
                        return false;
                    }
                }
                if (dragging) {
                    pos = clampPos(indexAt(e.getX()));
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (dragging) {
                    dragging = false;
                    commit(Math.round(pos));
                } else {
                    // 轻点也生效：落到点中的那一项
                    commit((int) Math.floor(indexAt(e.getX()) + 0.5f));
                }
                performClick();
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                // 被滚动容器接管：高亮块回到原位，不误改选择
                dragging = false;
                animateTo(selected, 180);
                return true;
            }
        }
        return super.onTouchEvent(e);
    }

    private void commit(int rawIndex) {
        int target = Math.max(0, Math.min(items.length - 1, rawIndex));
        animateTo(target, 200);
        if (target != selected) {
            selected = target;
            if (cb != null) cb.onPick(target);
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private float clampPos(float p) {
        return Math.max(0f, Math.min(items.length - 1, p));
    }

    /** 手指 X 坐标换算成“项”坐标：0 对应第一项中心，1 对应第二项中心 */
    private float indexAt(float x) {
        float margin = Ui.dpf(1);
        float itemW = (getWidth() - margin * 2) / items.length;
        if (itemW <= 0) return 0f;
        return (x - margin) / itemW - 0.5f;
    }

    private void animateTo(final float target, int dur) {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(pos, target);
        anim.setDuration(dur);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                pos = (float) a.getAnimatedValue();
                invalidate();
            }
        });
        anim.start();
    }
}
