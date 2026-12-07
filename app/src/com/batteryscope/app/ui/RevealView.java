package com.batteryscope.app.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;

/**
 * 换肤揭示层（1.1.3）。
 *
 * 1.1.2 是"旧界面整体淡出"，观感像蒙了一层雾。这里换成以点击位置为圆心的圆形揭示：
 * 旧主题快照铺满全屏，只在圆孔里露出已经重建好的新界面，半径 0 → 全屏扩散，
 * 边缘带一圈同色描边，视觉上是新主题从手指底下"长"出来。
 *
 * 快照是 1/3 分辨率的，放大后略柔，但只存在 420ms，肉眼感知为运动模糊而非画质问题。
 */
public class RevealView extends View {

    private static final long DUR = 420L;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect dst = new Rect();
    private final Rect src = new Rect();
    private final RectF full = new RectF();
    private final Path mask = new Path();
    private final Path hole = new Path();

    private Bitmap shot;      // 旧主题快照（画在圆孔外）
    private Bitmap fresh;     // 新主题快照（画在圆孔内）
    private float cx, cy, maxR, curR;
    private long startAt;
    private boolean running;
    private Runnable done;

    public RevealView(Context c) {
        super(c);
        setClickable(false);
        setFocusable(false);
    }

    /**
     * 1.3.5：新旧两张快照。
     *
     * <p>旧做法只在圆孔里露「活的新界面」—— 于是揭示的每一帧都要把整页玻璃卡片重绘一遍
     * （每张卡还要采样模糊位图），460ms 里掉的帧肉眼可见。现在新界面也先拍成一张快照，
     * 揭示过程只是两次位图绘制，稳定 60fps。</p>
     */
    public void start(Bitmap oldShot, Bitmap newShot, float x, float y, Runnable onDone) {
        shot = oldShot;
        fresh = newShot;
        cx = x;
        cy = y;
        done = onDone;
        running = true;
        startAt = System.currentTimeMillis();
        curR = 0f;
        postOnAnimation(frame);
    }

    /** 动画结束后由宿主移除并回收位图；这里只回调一次 */
    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            invalidate();
            postOnAnimation(this);
        }
    };

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        dst.set(0, 0, w, h);
        full.set(0, 0, w, h);
        maxR = (float) Math.hypot(Math.max(cx, w - cx), Math.max(cy, h - cy)) + Ui.dpf(6);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (shot == null || shot.isRecycled()) {
            finished();
            return;
        }
        if (maxR <= 0) {
            maxR = (float) Math.hypot(Math.max(cx, w - cx), Math.max(cy, h - cy)) + Ui.dpf(6);
            dst.set(0, 0, w, h);
            full.set(0, 0, w, h);
        }
        float t = Math.min(1f, (System.currentTimeMillis() - startAt) / (float) DUR);
        float e = 1f - (float) Math.pow(1f - t, 2.6);       // 先快后慢，接近系统揭示曲线
        curR = maxR * e;

        if (curR < maxR - 0.5f) {
            src.set(0, 0, shot.getWidth(), shot.getHeight());
            dst.set(0, 0, w, h);
            hole.reset();
            hole.addCircle(cx, cy, Math.max(0.5f, curR), Path.Direction.CW);
            // 新主题快照只在圆孔里可见：先画整片旧的，再用圆形裁剪盖上新的一张
            c.drawBitmap(shot, src, dst, paint);
            if (fresh != null && !fresh.isRecycled()) {
                // 1.3.5：不要用 clipPath(Path, Region.Op) —— 硬件加速画布只接受默认的 INTERSECT，
                // 传 REPLACE 在部分 GPU / ROM 上直接抛异常闪退。圆是凸多边形，默认裁剪就够
                boolean saved = false;
                try {
                    c.save();
                    saved = true;
                    c.clipPath(hole);
                    c.drawBitmap(fresh, null, dst, paint);
                } catch (Throwable ignored) {
                    // 万一这台机器连凸路径裁剪都不支持，就整张画上，至少不闪退
                    if (fresh != null && !fresh.isRecycled()) c.drawBitmap(fresh, null, dst, paint);
                } finally {
                    if (saved) c.restore();
                }
            }

            // 圆孔边缘一圈细环，让「新主题长出来」有边界感
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(Ui.dpf(1.4f));
            ring.setColor(C.withAlpha(C.accent, 0.20f * (1f - t)));
            c.drawCircle(cx, cy, curR, ring);

            paint.setAlpha(255);
        } else {
            paint.setAlpha(255);
            finished();
            return;
        }
        if (t >= 1f) finished();
    }

    private void finished() {
        if (!running) return;
        running = false;
        removeCallbacks(frame);
        final Runnable r = done;
        done = null;
        if (r == null) return;
        // 关键：不能在这一帧的 onDraw 里就把位图回收掉 —— 位图此刻还被本帧的
        // 绘制指令引用着，立刻 recycle 会让渲染线程报「trying to use a recycled bitmap」而闪退。
        // 推到下一帧再收，界面已经换完，用户看不到这一帧的差别。
        post(new Runnable() {
            @Override
            public void run() {
                r.run();
            }
        });
    }
}
