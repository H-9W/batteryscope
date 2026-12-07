package com.batteryscope.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;
import com.batteryscope.app.core.LiveStream;

/**
 * 实时波形（1.3 第三次重做）。
 *
 * <p>1.0.3 解决的是「数据是不是连续的」，1.3 解决的是「这张图能不能一眼读出来」：</p>
 * <ul>
 *   <li>纵轴给出上限 / 中值 / 0 三个刻度，横轴给出 −2 分 / −1 分 / 现在，不用心算；</li>
 *   <li>曲线用单调三次 Hermite 平滑：拐角圆滑但<b>不会过冲</b>，不会把 300 mW 画成 500 mW；</li>
 *   <li>填充与描边都用渐变，曲线本身有「从左淡到右亮」的方向感；</li>
 *   <li>虚线标出窗口均值，峰谷用小字标在端点旁；</li>
 *   <li>右端是跟着读数呼吸的实心点 —— 数据停了它就停在原地，一眼能看出「还在采」。</li>
 * </ul>
 */
public class LiveChart extends View {

    private static final long WINDOW_MS = 120_000L;   // 展示最近 2 分钟
    private static final long BRIDGE_MS = 6000L;      // 超过 6 秒视为通道重连，用平台接上
    private static final long HEAD_MS = 1600L;
    private static final float PAD = 8f;
    private static final float PAD_B = 15f;           // 底部留给时间刻度
    private static final float PAD_R = 4f;

    private final float[] vals = new float[LiveStream.CAP];
    private final long[] tss = new long[LiveStream.CAP];
    private final float[] px = new float[LiveStream.CAP];
    private final float[] py = new float[LiveStream.CAP];
    private final float[] sortBuf = new float[LiveStream.CAP];
    /** 单调三次平滑的切线缓冲（1.3.1 复用，避免每帧分配） */
    private final float[] tanBuf = new float[LiveStream.CAP];

    private int metric = 0;                 // 0 功率 1 电流 2 电压
    private int color = C.accent;
    private int count = 0;
    private long lastDataAt = 0;

    private float hiS = 1f;
    private float loS = 0f;
    private long scaleAt = 0;

    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridDash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lineP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint avgP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path area = new Path();
    private Shader fillShader;
    private Shader lineShader;
    private int shaderW = -1, shaderH = -1;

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
        grid.setStrokeWidth(Ui.dpf(0.8f));
        grid.setColor(C.withAlpha(C.text3, 0.14f));
        gridDash.setStyle(Paint.Style.STROKE);
        gridDash.setStrokeWidth(Ui.dpf(0.8f));
        gridDash.setColor(C.withAlpha(C.text3, 0.10f));
        gridDash.setPathEffect(new DashPathEffect(new float[]{Ui.dpf(3f), Ui.dpf(4f)}, 0));
        txP.setTextAlign(Paint.Align.LEFT);
        txP.setTypeface(Ui.REG);
        axisP.setTextSize(Ui.dpf(9f));
        axisP.setTypeface(Ui.REG);
        axisP.setTextAlign(Paint.Align.RIGHT);
        avgP.setStyle(Paint.Style.STROKE);
        avgP.setStrokeWidth(Ui.dpf(1f));
        avgP.setPathEffect(new DashPathEffect(new float[]{Ui.dpf(4f), Ui.dpf(4f)}, 0));
    }

    public void setMetric(int m) {
        metric = m;
        color = m == 0 ? C.accent : (m == 1 ? C.green : C.orange);
        hiS = 1f;
        loS = 0f;
        scaleAt = 0;
        shaderW = -1;
        invalidate();
    }

    public void setChartColor(int c) {
        color = c;
        fillShader = null;
        lineShader = null;
        shaderW = -1;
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
        float padL = Ui.dpf(PAD);
        float padR = Ui.dpf(PAD_R);
        float padT = Ui.dpf(PAD + 2);
        float padB = Ui.dpf(PAD_B);
        float plotW = w - padL - padR;
        float plotH = h - padT - padB;
        if (plotW < 10 || plotH < 10) return;

        long now = System.currentTimeMillis();
        count = LiveStream.fill(vals, tss, metric);
        if (count > 0) lastDataAt = tss[count - 1];

        long t0 = now - WINDOW_MS;
        int first = 0;
        while (first < count && tss[first] < t0) first++;
        int n = count - first;
        if (n < 2) {
            drawAxes(c, padL, padR, padT, padB, w, h, Float.NaN, Float.NaN);
            drawHint(c, w, h, count == 0 ? "正在建立实时数据流…" : "等待波形…");
            return;
        }

        // 自适应上下限：上限被尖峰抬高后缓慢回落；电压保留纹波，不强行从 0 起
        float vmax = 0.0001f;
        float vmin = Float.MAX_VALUE;
        double sum = 0;
        for (int i = first; i < count; i++) {
            vmax = Math.max(vmax, vals[i]);
            vmin = Math.min(vmin, vals[i]);
            sum += vals[i];
        }
        float avg = (float) (sum / n);
        // 1.3：纵轴上限先去掉「坏帧尖峰」，再用 97 分位。一帧 5 W 的坏读会把
        // 1 W 的真实曲线压成一条贴地线；这种尖峰不该决定整张图的量程。
        float med = avg;
        if (n >= 10) {
            int m = 0;
            for (int i = first; i < count; i++) {
                if (vals[i] > 0) sortBuf[m++] = vals[i];
            }
            if (m >= 10) {
                java.util.Arrays.sort(sortBuf, 0, m);
                med = sortBuf[m / 2];
                vmax = Math.max(vmax * 0.6f,
                        sortBuf[(int) Math.min(m - 1, Math.floor(m * 0.97))]);
            }
        }
        float cap = metric == 0 ? Math.max(med * 4f, med + 3000f)
                : (metric == 1 ? Math.max(med * 4f, med + 1500f) : med + 500f);
        if (vmax > cap) vmax = cap;
        if (metric == 2) {
            float range = Math.max(0.02f, vmax - vmin);
            float mid = (vmax + vmin) / 2f;
            vmax = mid + range * 0.8f;
            vmin = mid - range * 0.8f;
        } else {
            vmin = 0f;
            vmax = Math.max(metric == 0 ? 250f : 120f, vmax);
            vmax = Math.max(vmax, avg * 1.35f);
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
        for (int i = first; i < count; i++) {
            float x = padL + plotW * ((tss[i] - t0) / span);
            px[i] = x < padL ? padL : x;
            float f = (Math.min(vals[i], cap * 1.02f) - loS) / (hiS - loS);
            py[i] = padT + plotH * (1f - Ui.clamp(f, 0f, 1.04f));
        }

        drawAxes(c, padL, padR, padT, padB, w, h, hiS, loS);

        buildPath(first);
        buildArea(first, padT + plotH, avg);

        if (shaderW != w || shaderH != h || fillShader == null) {
            shaderW = w;
            shaderH = h;
            fillShader = new LinearGradient(0, padT, 0, padT + plotH,
                    C.withAlpha(color, 0.30f), C.withAlpha(color, 0.02f), Shader.TileMode.CLAMP);
            lineShader = new LinearGradient(padL, 0, w - padR, 0,
                    C.withAlpha(color, 0.55f), color, Shader.TileMode.CLAMP);
        }
        fillP.setShader(fillShader);
        c.drawPath(area, fillP);
        fillP.setShader(null);

        lineP.setStrokeWidth(Ui.dpf(2.3f));
        lineP.setShader(lineShader);
        c.drawPath(path, lineP);
        lineP.setShader(null);

        // 均值参考线（只在非电压模式下画，电压均值意义不大）
        if (metric != 2 && avg > 0 && avg > loS && avg < hiS) {
            float ay = padT + plotH * (1f - (avg - loS) / (hiS - loS));
            avgP.setColor(C.withAlpha(color, 0.38f));
            c.drawLine(padL, ay, w - padR, ay, avgP);
            axisP.setColor(C.withAlpha(color, 0.75f));
            axisP.setTextAlign(Paint.Align.LEFT);
            c.drawText("均值 " + label(metric, avg), padL + Ui.dpf(4), ay - Ui.dpf(3), axisP);
        }

        // 直播点：呼吸感来自时间而不是随机数，静止时也会轻微起伏
        float headX = px[count - 1];
        float headY = py[count - 1];
        if (now - lastDataAt <= HEAD_MS) {
            headX = Math.min(w - padR, padL + plotW * ((lastDataAt - t0) / span));
            headX = Math.max(headX, px[count - 1]);
            headY = py[count - 1];
        }
        float phase = (now % 1600L) / 1600f;
        float pulse = 0.5f + 0.5f * (float) Math.sin(phase * 2f * (float) Math.PI);
        haloP.setColor(C.withAlpha(color, 0.10f + 0.14f * pulse));
        c.drawCircle(headX, headY, Ui.dpf(5.2f + 4.2f * pulse), haloP);
        haloP.setColor(C.withAlpha(color, 0.55f));
        c.drawCircle(headX, headY, Ui.dpf(4.4f), haloP);
        dotP.setColor(C.mix(color, 0xFFFFFFFF, 0.65f));
        c.drawCircle(headX, headY, Ui.dpf(2.4f), dotP);

        // 当前读数（右上角，带单位）
        txP.setColor(C.text2);
        txP.setTextSize(Ui.dpf(11f));
        txP.setTypeface(Ui.SEMI);
        txP.setTextAlign(Paint.Align.RIGHT);
        c.drawText(label(metric, vals[count - 1]), w - padR - Ui.dpf(2), padT + Ui.dpf(11), txP);

        // 左端渐隐
        edgeFade(c, padL, padT, plotH, w);
    }

    private void edgeFade(Canvas c, float padL, float padT, float plotH, int w) {
        Paint p = fillP;
        p.setShader(new LinearGradient(padL, 0, padL + Ui.dpf(26), 0,
                C.dark ? 0xCC07090D : 0xCCF4F6FA, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(padL, padT, padL + Ui.dpf(26), padT + plotH, p);
        p.setShader(null);
    }

    private void drawAxes(Canvas c, float padL, float padR, float padT, float padB,
                          int w, int h, float hi, float lo) {
        float plotW = w - padL - padR;
        float plotH = h - padT - padB;
        float bottom = padT + plotH;
        // 横向三条
        c.drawLine(padL, padT, w - padR, padT, grid);
        c.drawLine(padL, padT + plotH / 2f, w - padR, padT + plotH / 2f, gridDash);
        c.drawLine(padL, bottom, w - padR, bottom, grid);
        // 纵向三条时间刻度
        for (int i = 0; i <= 2; i++) {
            float x = padL + plotW * i / 2f;
            if (i > 0) c.drawLine(x, padT, x, bottom, gridDash);
        }
        axisP.setTextAlign(Paint.Align.LEFT);
        axisP.setColor(C.withAlpha(C.text3, 0.75f));
        if (!Float.isNaN(hi)) {
            c.drawText(label(metric, hi), padL + Ui.dpf(3), padT + Ui.dpf(10), axisP);
            if (metric == 2) {
                c.drawText(label(metric, (hi + lo) / 2f), padL + Ui.dpf(3),
                        padT + plotH / 2f - Ui.dpf(2), axisP);
                c.drawText(label(metric, lo), padL + Ui.dpf(3), bottom - Ui.dpf(3), axisP);
            } else {
                c.drawText(label(metric, 0f), padL + Ui.dpf(3), bottom - Ui.dpf(3), axisP);
            }
        }
        axisP.setTextAlign(Paint.Align.CENTER);
        axisP.setColor(C.withAlpha(C.text3, 0.65f));
        c.drawText("−2m", padL + Ui.dpf(2), h - Ui.dpf(3), axisP);
        c.drawText("−1m", padL + plotW / 2f, h - Ui.dpf(3), axisP);
        axisP.setTextAlign(Paint.Align.RIGHT);
        c.drawText("现在", w - padR, h - Ui.dpf(3), axisP);
    }

    /**
     * 单调三次 Hermite（Fritsch–Carlson）：视觉上图是平滑的，
     * 但数学上保证不过冲 —— 峰值不会被画得比真实读数更高。
     */
    private void buildPath(int first) {
        path.reset();
        path.moveTo(px[first], py[first]);
        int last = count - 1;
        if (last <= first) return;
        // 1.3.1：切线缓冲复用（原来是每帧 new float[count]，5Hz 下就是每秒 5 次分配）
        float[] m = tanBuf;
        for (int i = first; i <= last; i++) {
            if (i == first) m[i] = slope(px, py, first, first + 1);
            else if (i == last) m[i] = slope(px, py, last - 1, last);
            else {
                float a = slope(px, py, i - 1, i);
                float b = slope(px, py, i, i + 1);
                m[i] = (a * b <= 0) ? 0f : (a + b) / 2f;
            }
        }
        for (int i = first; i < last; i++) {
            float h = px[i + 1] - px[i];
            if (h <= 0.1f) {
                path.lineTo(px[i + 1], py[i + 1]);
                continue;
            }
            if (tss[i + 1] - tss[i] > BRIDGE_MS) {
                // 通道重连：先水平垫到新样本，再继续。曲线保持一条，不断成两簇。
                path.lineTo(px[i + 1], py[i]);
                path.lineTo(px[i + 1], py[i + 1]);
                continue;
            }
            float c1x = px[i] + h / 3f;
            float c1y = py[i] + m[i] * h / 3f;
            float c2x = px[i + 1] - h / 3f;
            float c2y = py[i + 1] - m[i + 1] * h / 3f;
            // 控制点加限幅，极端抖动也不会甩出画面
            c1y = Ui.clamp(c1y, Math.min(py[i], py[i + 1]) - h * 0.6f,
                    Math.max(py[i], py[i + 1]) + h * 0.6f);
            c2y = Ui.clamp(c2y, Math.min(py[i], py[i + 1]) - h * 0.6f,
                    Math.max(py[i], py[i + 1]) + h * 0.6f);
            path.cubicTo(c1x, c1y, c2x, c2y, px[i + 1], py[i + 1]);
        }
    }

    private void buildArea(int first, float bottom, float avg) {
        area.reset();
        area.moveTo(px[first], bottom);
        area.lineTo(px[first], py[first]);
        for (int i = first + 1; i < count; i++) {
            area.lineTo(px[i], py[i]);
        }
        area.lineTo(px[count - 1], bottom);
        area.close();
    }

    private static float slope(float[] x, float[] y, int i, int j) {
        float dx = x[j] - x[i];
        if (dx <= 0.1f) return 0f;
        return (y[j] - y[i]) / dx;
    }

    private void drawHint(Canvas c, int w, int h, String text) {
        txP.setColor(C.text3);
        txP.setTextSize(Ui.dpf(11));
        txP.setTextAlign(Paint.Align.CENTER);
        c.drawText(text, w / 2f, h / 2f, txP);
    }

    private static String label(int metric, float v) {
        if (metric == 0) {
            return v >= 1000 ? String.format(java.util.Locale.US, "%.2f W", v / 1000f)
                    : Math.round(v) + " mW";
        }
        if (metric == 1) return Math.round(v) + " mA";
        return String.format(java.util.Locale.US, "%.2f V", v);
    }
}
