package com.batteryscope.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;
import com.batteryscope.app.core.LiveStream;

/**
 * 实时波形（1.0.3 重做）。
 *
 * 旧版每 5 秒从数据库取一次点、再重播一次 900ms 的展开动画，看上去是"隔一秒跳一格"。
 * 新版直接吃 LiveStream 的 5Hz 连续样本，横轴按真实时间映射，右端永远贴着"现在"，
 * 每帧把曲线整体左移一点点 —— 视觉上是持续滚动、随电流上下起伏的实时波形。
 */
public class LiveChart extends View {

    private static final long WINDOW_MS = 120_000L;   // 展示最近 2 分钟
    /**
     * 大断档阈值（1.1.3）。正常采样 190ms 一帧；超过 6 秒基本是通道重连。
     * 旧版超过 900ms 就直接断开画笔，于是 su 会话重连的那几秒把曲线切成两簇碎段 ——
     * 现在任何间隔都连成一条线，大断档处先水平"垫"到新样本再继续，是一条平台而不是裂缝。
     */
    private static final long BRIDGE_MS = 6000L;
    /** 右端延伸窗口：这一帧之后的空白最多垫 1.6 秒，再久就说明数据真的断了 */
    private static final long HEAD_MS = 1600L;
    private static final float PAD = 6f;

    private final float[] vals = new float[LiveStream.CAP];
    private final long[] tss = new long[LiveStream.CAP];
    private final float[] px = new float[LiveStream.CAP];
    private final float[] py = new float[LiveStream.CAP];

    private int metric = 0;                 // 0 功率 1 电流 2 电压
    private int color = C.accent;
    private int count = 0;
    private long lastDataAt = 0;

    private float hiS = 1f;                 // 缓变的上限，避免整条曲线随尖峰跳动
    private float loS = 0f;
    private long scaleAt = 0;

    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lineP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgeP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path area = new Path();
    private Shader fillShader;
    private int shaderH = -1;

    private boolean running = false;

    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            invalidate();
            postOnAnimation(this);
        }
    };

    public LiveChart(Context c) {
        super(c);
        lineP.setStyle(Paint.Style.STROKE);
        lineP.setStrokeCap(Paint.Cap.ROUND);
        lineP.setStrokeJoin(Paint.Join.ROUND);
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(Ui.dpf(1f));
        grid.setColor(C.divider);
        txP.setTextAlign(Paint.Align.LEFT);
        txP.setTypeface(Ui.REG);
    }

    public void setMetric(int m) {
        metric = m;
        color = m == 0 ? C.accent : (m == 1 ? C.green : C.orange);
        hiS = 1f;
        loS = 0f;
        scaleAt = 0;
        invalidate();
    }

    public void setChartColor(int c) {
        color = c;
        fillShader = null;
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        start();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) start();
        else stop();
    }

    private void start() {
        if (running) return;
        running = true;
        postOnAnimation(frame);
    }

    private void stop() {
        running = false;
        removeCallbacks(frame);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float pad = Ui.dpf(PAD);

        for (int i = 0; i <= 2; i++) {
            float y = pad + (h - pad * 2) * i / 2f;
            c.drawLine(pad, y, w - pad, y, grid);
        }

        long now = System.currentTimeMillis();
        count = LiveStream.fill(vals, tss, metric);
        if (count > 0) lastDataAt = tss[count - 1];

        long t0 = now - WINDOW_MS;
        int first = 0;
        while (first < count && tss[first] < t0) first++;
        int n = count - first;
        if (n < 2) {
            drawHint(c, w, h, count == 0 ? "正在建立实时数据流…" : "等待波形…");
            return;
        }

        // 自适应上下限：上限被尖峰抬高后缓慢回落，下限只对电压用（区间太小会看不见纹波）
        float vmax = 0.0001f;
        float vmin = Float.MAX_VALUE;
        for (int i = first; i < count; i++) {
            vmax = Math.max(vmax, vals[i]);
            vmin = Math.min(vmin, vals[i]);
        }
        if (metric == 2) {
            float range = Math.max(0.02f, vmax - vmin);
            float mid = (vmax + vmin) / 2f;
            vmax = mid + range * 0.75f;
            vmin = mid - range * 0.75f;
        } else {
            vmin = 0f;
            vmax = Math.max(metric == 0 ? 250f : 120f, vmax);
        }
        float dt = scaleAt == 0 ? 0f : Math.min(4000f, now - scaleAt);
        if (scaleAt == 0 || hiS <= loS) {
            hiS = vmax;
            loS = vmin;
        } else {
            if (vmax >= hiS) hiS = vmax;
            else hiS -= (hiS - vmax) * (1f - (float) Math.exp(-dt / 2000.0));
            if (vmin <= loS) loS = vmin;
            else loS += (vmin - loS) * (1f - (float) Math.exp(-dt / 2000.0));
        }
        scaleAt = now;
        if (hiS - loS < 0.0001f) hiS = loS + 1f;

        float span = (float) (now - t0);
        float x0 = pad;
        float bw = w - pad * 2;
        float bh = h - pad * 2;

        for (int i = first; i < count; i++) {
            long t = tss[i];
            float x = x0 + bw * ((t - t0) / span);
            if (x < x0) x = x0;
            px[i] = x;
            float v = vals[i];
            float f = (v - loS) / (hiS - loS);
            py[i] = pad + bh * (1f - Ui.clamp(f, 0f, 1.02f));
        }

        path.reset();
        area.reset();
        path.moveTo(px[first], py[first]);
        area.moveTo(px[first], h - pad);
        area.lineTo(px[first], py[first]);

        // 用中点二次曲线连接，5Hz 的抖动保留下来，拐角却是圆滑的
        float prevX = px[first];
        float prevY = py[first];
        for (int i = first + 1; i < count; i++) {
            if (tss[i] - tss[i - 1] > BRIDGE_MS) {
                // 通道重连造成的大空洞：先沿上一个值水平延到新样本的横坐标，再接着画。
                // 这样曲线是一条带平台的连续线，永远不会出现"断开的两簇"。
                path.lineTo(px[i], prevY);
                area.lineTo(px[i], prevY);
                path.lineTo(px[i], py[i]);
                area.lineTo(px[i], py[i]);
                prevX = px[i];
                prevY = py[i];
                continue;
            }
            float mx = (prevX + px[i]) / 2f;
            float my = (prevY + py[i]) / 2f;
            path.quadTo(prevX, prevY, mx, my);
            area.quadTo(prevX, prevY, mx, my);
            prevX = px[i];
            prevY = py[i];
        }
        path.lineTo(prevX, prevY);
        area.lineTo(prevX, prevY);

        // 端点延伸到"现在"，波形右端始终贴住当前时刻（刚断档时不延伸，避免凭空拉线）
        float headX = x0 + bw * ((lastDataAt - t0) / span);
        headX = Math.min(w - pad, Math.max(headX, prevX));
        float headY = py[count - 1];
        if (now - lastDataAt <= HEAD_MS && headX > prevX + 0.5f) {
            path.lineTo(headX, headY);
            area.lineTo(headX, headY);
        } else {
            headX = prevX;
        }
        area.lineTo(headX, h - pad);
        area.close();

        if (fillShader == null || shaderH != h) {
            shaderH = h;
            fillShader = new LinearGradient(0, pad, 0, h - pad,
                    C.withAlpha(color, 0.26f), C.withAlpha(color, 0.015f), Shader.TileMode.CLAMP);
        }
        fillP.setShader(fillShader);
        c.drawPath(area, fillP);
        fillP.setShader(null);

        lineP.setStrokeWidth(Ui.dpf(2.2f));
        lineP.setColor(color);
        c.drawPath(path, lineP);

        haloP.setColor(C.withAlpha(color, 0.22f));
        dotP.setColor(C.mix(color, 0xFFFFFFFF, 0.55f));
        c.drawCircle(headX, headY, Ui.dpf(5.5f), haloP);
        c.drawCircle(headX, headY, Ui.dpf(2.6f), dotP);

        // 右上角当前读数
        txP.setColor(C.text3);
        txP.setTextSize(Ui.dpf(10.5f));
        txP.setTextAlign(Paint.Align.RIGHT);
        c.drawText(label(metric, vals[count - 1]), w - pad - Ui.dpf(2), pad + Ui.dpf(11), txP);

        // 左端渐隐，暗示数据还在往前流
        edgeP.setShader(new LinearGradient(x0, 0, x0 + Ui.dpf(22), 0,
                C.dark ? 0xCC0A0C12 : 0xCCF4F6FA, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(x0, pad, x0 + Ui.dpf(22), h - pad, edgeP);
        edgeP.setShader(null);
    }

    private void drawHint(Canvas c, int w, int h, String text) {
        txP.setColor(C.text3);
        txP.setTextSize(Ui.dpf(11));
        txP.setTextAlign(Paint.Align.CENTER);
        c.drawText(text, w / 2f, h / 2f, txP);
    }

    private static String label(int metric, float v) {
        if (metric == 0) return Math.round(v) + " mW";
        if (metric == 1) return Math.round(v) + " mA";
        return String.format(java.util.Locale.US, "%.2f V", v);
    }
}
