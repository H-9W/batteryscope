package com.batteryscope.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;
import com.batteryscope.app.core.LiveStream;

/**
 * 实时波形（1.3.5 推倒重来）。
 *
 * <p>1.3 那版是「仪表盘」思路：左侧三档刻度、底部 −2m/−1m/现在 的裸文字、中间一大片渐变面积、
 * 再加一条均值虚线。元素都在，但读起来要先在图里找数字，一张 132dp 高的卡被刻度吃掉三分之一。</p>
 *
 * <p>1.3.5 换成「示波器读数卡」：</p>
 * <ul>
 *   <li><b>顶部读数带</b>：左边一枚指标色圆点 + 指标名 + 窗口均值，右边是当前值（19dp 粗体）。
 *       看「现在多少」不用再往图里找；</li>
 *   <li><b>纵向刻度栅格</b>：八等分的极淡竖线 + 三条横线，像示波器的方格纸，替代原来左侧 3 个数字；</li>
 *   <li><b>去掉面积填充</b>，改成三层发光描边（外晕 8dp → 中层 3dp → 主线 1.8dp 渐变），
 *       曲线本身就是主体，不被渐变色块抢；</li>
 *   <li><b>峰值胶囊</b>：窗口内最高点上方挂一枚小胶囊「峰 3.2 W」，坡顶在哪一眼看到；</li>
 *   <li><b>底部时间胶囊</b>：−2m / −1m / 现在 做成三枚圆角标签，「现在」用指标色；</li>
 *   <li><b>回看气泡</b>：按住拖动时竖线顶端挂气泡「−1m12s · 3.10 W」，比原来贴在顶部的长句更省地方。</li>
 * </ul>
 *
 * <p>绘制口径没变：单调三次 Hermite 平滑（圆角不过冲）、97 分位裁尖峰、通道断流用平台接上。</p>
 */
public class LiveChart extends View {

    private static final long WINDOW_MS = 120_000L;   // 展示最近 2 分钟
    private static final long BRIDGE_MS = 6000L;      // 超过 6 秒视为通道重连，用平台接上
    private static final long HEAD_MS = 1600L;
    private static final float PAD_L = 7f;
    private static final float PAD_R = 8f;
    private static final float PAD_T = 27f;           // 顶部读数带
    private static final float PAD_B = 19f;           // 底部时间胶囊

    private final float[] vals = new float[LiveStream.CAP];
    private final long[] tss = new long[LiveStream.CAP];
    private final float[] px = new float[LiveStream.CAP];
    private final float[] py = new float[LiveStream.CAP];
    private final float[] disp = new float[LiveStream.CAP];
    private final float[] sortBuf = new float[LiveStream.CAP];
    private final float[] tanBuf = new float[LiveStream.CAP];

    private int metric = 0;                 // 0 功率 1 电流 2 电压
    private int color = C.accent;
    private int count = 0;
    private int lastIdx = 0;
    private long lastDataAt = 0;
    // 按住图表往回看（手指往右拖 = 看更早），松手 3 秒自动回到实时
    private long panMs = 0;
    private boolean dragging = false;
    private float downX = 0f;
    private float plotWCache = 1f;
    private final Runnable backToLive = new Runnable() {
        public void run() {
            if (!dragging && panMs > 0) {
                panMs = 0;
                invalidate();
            }
        }
    };

    private float hiS = 1f;
    private float loS = 0f;
    private long scaleAt = 0;

    private final Paint fieldP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fieldSolidP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint midP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lineP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txtP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint headP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF pillRect = new RectF();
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
        fieldP.setStyle(Paint.Style.STROKE);
        fieldP.setStrokeWidth(Ui.dpf(0.8f));
        fieldP.setPathEffect(new DashPathEffect(new float[]{Ui.dpf(3f), Ui.dpf(5f)}, 0));
        fieldSolidP.setStyle(Paint.Style.STROKE);
        fieldSolidP.setStrokeWidth(Ui.dpf(0.9f));
        glowP.setStyle(Paint.Style.STROKE);
        glowP.setStrokeWidth(Ui.dpf(9f));
        glowP.setStrokeCap(Paint.Cap.ROUND);
        glowP.setStrokeJoin(Paint.Join.ROUND);
        midP.setStyle(Paint.Style.STROKE);
        midP.setStrokeWidth(Ui.dpf(3.4f));
        midP.setStrokeCap(Paint.Cap.ROUND);
        midP.setStrokeJoin(Paint.Join.ROUND);
        lineP.setStyle(Paint.Style.STROKE);
        lineP.setStrokeWidth(Ui.dpf(1.8f));
        lineP.setStrokeCap(Paint.Cap.ROUND);
        lineP.setStrokeJoin(Paint.Join.ROUND);
        txtP.setTypeface(Ui.REG);
        headP.setTypeface(Ui.SEMI);
        labelP.setTypeface(Ui.REG);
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
        float padL = Ui.dpf(PAD_L);
        float padR = Ui.dpf(PAD_R);
        float padT = Ui.dpf(PAD_T);
        float padB = Ui.dpf(PAD_B);
        float plotW = w - padL - padR;
        float plotH = h - padT - padB;
        if (plotW < 10 || plotH < 10) return;

        long now = System.currentTimeMillis();
        count = LiveStream.fill(vals, tss, metric);
        if (count > 0) lastDataAt = tss[count - 1];

        long end = now - panMs;
        long t0 = end - WINDOW_MS;
        int first = 0;
        while (first < count && tss[first] < t0) first++;
        int last = count;
        while (last > first && tss[last - 1] > end) last--;
        int n = last - first;

        drawField(c, padL, padR, padT, plotH, w, h);
        if (n < 2) {
            drawHeader(c, w, padL, padR, Float.NaN, Float.NaN, Float.NaN);
            drawHint(c, w, h, count == 0 ? "正在建立实时数据流…" : "等待波形…");
            return;
        }
        lastIdx = last;
        plotWCache = plotW;

        float vmax = 0.0001f;
        float vmin = Float.MAX_VALUE;
        double sum = 0;
        for (int i = first; i < last; i++) {
            vmax = Math.max(vmax, vals[i]);
            vmin = Math.min(vmin, vals[i]);
            sum += vals[i];
        }
        float avg = (float) (sum / n);
        float med = avg;
        if (n >= 10) {
            int m = 0;
            for (int i = first; i < last; i++) {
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
                : (metric == 1 ? Math.max(med * 4f, med + 1500f) : med + 0.5f);
        if (vmax > cap) vmax = cap;
        if (metric == 2) {
            float range = Math.max(0.02f, vmax - vmin);
            float mid = (vmax + vmin) / 2f;
            vmax = mid + range * 0.8f;
            vmin = mid - range * 0.8f;
        } else {
            vmin = 0f;
            // LiveStream.fill：功率 mW、电流 mA、电压 V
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

        float span = (float) (end - t0);
        // 1.3.5：5 点滑动平均后再画 —— 5Hz 原始电流单帧噪声大，直接连起来是一团毛刺，
        // 平滑后三条曲线才「分得开」。头部大字仍用最后一条原始值，不瞒着用户。
        for (int i = first; i < last; i++) {
            float s = 0f;
            int k = 0;
            for (int j = Math.max(first, i - 2); j <= Math.min(last - 1, i + 2); j++) {
                if (vals[j] > 0f) {
                    s += vals[j];
                    k++;
                }
            }
            disp[i] = k > 0 ? s / k : vals[i];
        }
        for (int i = first; i < last; i++) {
            float x = padL + plotW * ((tss[i] - t0) / span);
            px[i] = x < padL ? padL : x;
            float f = (Math.min(disp[i], cap * 1.02f) - loS) / (hiS - loS);
            py[i] = padT + plotH * (1f - Ui.clamp(f, 0f, 1.04f));
        }

        buildPath(first, last);

        if (shaderW != w || shaderH != h || lineShader == null) {
            shaderW = w;
            shaderH = h;
            lineShader = new LinearGradient(padL, 0, w - padR, 0,
                    C.withAlpha(color, 0.45f), color, Shader.TileMode.CLAMP);
        }
        // 三层发光：外晕 → 中层 → 主线，画面深处像有一条透光的带子
        glowP.setColor(C.withAlpha(color, 0.10f));
        glowP.setShader(null);
        c.drawPath(path, glowP);
        midP.setColor(C.withAlpha(color, 0.28f));
        c.drawPath(path, midP);
        lineP.setShader(lineShader);
        c.drawPath(path, lineP);
        lineP.setShader(null);

        int headIdx = last - 1;
        drawHeader(c, w, padL, padR, vals[headIdx], avg, vmax);

        // 峰值胶囊：只在「明显高于均值」且上方真有空间时挂，避免压住读数带和曲线
        if (metric != 2 && n >= 10 && vmax > avg * 1.35f) {
            int peakIdx = first;
            for (int i = first; i < last; i++) if (disp[i] > disp[peakIdx]) peakIdx = i;
            if (py[peakIdx] > padT + Ui.dpf(26)) {
                drawPeakChip(c, padL, plotW, padT, disp[peakIdx], px[peakIdx], py[peakIdx]);
            }
        }

        drawTimePills(c, padL, padR, h, w);

        float headX = px[headIdx];
        float headY = py[headIdx];
        if (panMs <= 0 && now - lastDataAt <= HEAD_MS) {
            headX = Math.min(w - padR, padL + plotW * ((lastDataAt - t0) / span));
            headX = Math.max(headX, px[headIdx]);
            headY = py[headIdx];
        }
        if (panMs > 0) {
            // 回看：竖线 + 气泡，气泡里同时写「退了多久」和「那一刻的值」
            fieldP.setColor(C.withAlpha(color, 0.45f));
            fieldP.setPathEffect(new DashPathEffect(new float[]{Ui.dpf(3f), Ui.dpf(4f)}, 0));
            c.drawLine(px[headIdx], padT, px[headIdx], padT + plotH, fieldP);
            fieldP.setPathEffect(new DashPathEffect(new float[]{Ui.dpf(3f), Ui.dpf(5f)}, 0));
            haloP.setColor(C.withAlpha(color, 0.55f));
            c.drawCircle(headX, headY, Ui.dpf(4.2f), haloP);
            dotP.setColor(C.mix(color, 0xFFFFFFFF, 0.68f));
            c.drawCircle(headX, headY, Ui.dpf(2.3f), dotP);
            drawBubble(c, padL, padR, padT, px[headIdx] - padL, w,
                    "−" + shortAgo(panMs) + " · " + label(metric, vals[headIdx]));
        } else {
            float phase = (now % 1600L) / 1600f;
            float pulse = 0.5f + 0.5f * (float) Math.sin(phase * 2f * (float) Math.PI);
            haloP.setColor(C.withAlpha(color, 0.09f + 0.13f * pulse));
            c.drawCircle(headX, headY, Ui.dpf(5.6f + 4.4f * pulse), haloP);
            haloP.setColor(C.withAlpha(color, 0.16f));
            c.drawCircle(headX, headY, Ui.dpf(7f), haloP);
            dotP.setColor(C.mix(color, 0xFFFFFFFF, 0.7f));
            c.drawCircle(headX, headY, Ui.dpf(2.4f), dotP);
        }
    }

    // ------------------------------------------------------------ 读数带

    /**
     * 顶部读数带：左边指标圆点 + 指标名，右边当前值。
     * 值为 NaN 时（还没数据）只画左边。均值挪到脚注由 DetailPage 显示，这里不再堆字。
     */
    private void drawHeader(Canvas c, int w, float padL, float padR,
                            float now, float avg, float peak) {
        float cy = Ui.dpf(10.5f);
        dotP.setColor(C.withAlpha(color, 0.85f));
        c.drawCircle(padL + Ui.dpf(3.4f), cy - Ui.dpf(0.6f), Ui.dpf(3.4f), dotP);

        labelP.setTypeface(Ui.SEMI);
        labelP.setTextSize(Ui.dpf(10.5f));
        labelP.setTextAlign(Paint.Align.LEFT);
        labelP.setColor(C.text2);
        c.drawText(metricName(metric), padL + Ui.dpf(11f), cy + Ui.dpf(3f), labelP);

        if (Float.isNaN(now)) return;
        headP.setTypeface(Ui.SEMI);
        headP.setTextSize(Ui.dpf(17.5f));
        headP.setTextAlign(Paint.Align.RIGHT);
        headP.setColor(C.text);
        c.drawText(label(metric, now), w - padR, cy + Ui.dpf(6f), headP);
    }

    /** 峰值小胶囊：贴在坡顶上方，左右夹在绘图区内 */
    private void drawPeakChip(Canvas c, float padL, float plotW, float padT,
                              float peak, float x, float y) {
        String text = "峰 " + label(metric, peak);
        labelP.setTypeface(Ui.REG);
        labelP.setTextSize(Ui.dpf(9.2f));
        float tw = labelP.measureText(text);
        float ph = Ui.dpf(14f);
        float pw = tw + Ui.dpf(12f);
        float cx = Ui.clamp(x, padL + pw / 2f, padL + plotW - pw / 2f);
        float top = Math.max(padT + Ui.dpf(2f), y - Ui.dpf(10f) - ph);
        pillRect.set(cx - pw / 2f, top, cx + pw / 2f, top + ph);
        pillP.setColor(C.withAlpha(color, C.dark ? 0.20f : 0.13f));
        c.drawRoundRect(pillRect, ph / 2f, ph / 2f, pillP);
        labelP.setTextAlign(Paint.Align.CENTER);
        labelP.setColor(C.withAlpha(color, 0.95f));
        c.drawText(text, cx, top + ph / 2f - (labelP.ascent() + labelP.descent()) / 2f, labelP);
    }

    /** 回看气泡（挂在游标竖线顶上，靠近边缘时夹进画面） */
    private void drawBubble(Canvas c, float padL, float padR, float padT,
                            float dxFromLeft, int w, String text) {
        labelP.setTypeface(Ui.SEMI);
        labelP.setTextSize(Ui.dpf(9.2f));
        float tw = labelP.measureText(text);
        float ph = Ui.dpf(15f);
        float pw = tw + Ui.dpf(13f);
        float cx = Ui.clamp(padL + dxFromLeft, padL + pw / 2f, w - padR - pw / 2f);
        pillRect.set(cx - pw / 2f, padT + Ui.dpf(3f), cx + pw / 2f, padT + Ui.dpf(3f) + ph);
        pillP.setColor(C.withAlpha(color, C.dark ? 0.26f : 0.16f));
        c.drawRoundRect(pillRect, ph / 2f, ph / 2f, pillP);
        labelP.setTextAlign(Paint.Align.CENTER);
        labelP.setColor(C.text);
        c.drawText(text, cx, padT + Ui.dpf(3f) + ph / 2f
                - (labelP.ascent() + labelP.descent()) / 2f, labelP);
    }

    // ------------------------------------------------------------ 栅格 / 时间轴

    /** 示波器底纹：两条极淡横虚线 + 一条基线，去掉八条竖线（竖线一多整块就像 Excel） */
    private void drawField(Canvas c, float padL, float padR, float padT,
                           float plotH, int w, int h) {
        float bottom = padT + plotH;
        fieldP.setColor(C.withAlpha(C.text3, 0.07f));
        fieldP.setPathEffect(new DashPathEffect(new float[]{Ui.dpf(3f), Ui.dpf(5f)}, 0));
        for (int i = 1; i <= 2; i++) {
            float y = padT + plotH * i / 3f;
            c.drawLine(padL, y, w - padR, y, fieldP);
        }
        fieldSolidP.setPathEffect(null);
        fieldSolidP.setColor(C.withAlpha(C.text3, 0.24f));
        c.drawLine(padL, bottom, w - padR, bottom, fieldSolidP);
    }

    private void drawTimePills(Canvas c, float padL, float padR, int h, int w) {
        float cy = h - Ui.dpf(8.5f);
        labelP.setTypeface(Ui.REG);
        labelP.setTextSize(Ui.dpf(9.2f));
        labelP.setColor(C.withAlpha(C.text3, 0.8f));
        labelP.setTextAlign(Paint.Align.LEFT);
        c.drawText("−2m", padL, cy, labelP);
        labelP.setTextAlign(Paint.Align.CENTER);
        c.drawText("−1m", padL + (w - padL - padR) / 2f, cy, labelP);
        labelP.setTextAlign(Paint.Align.RIGHT);
        labelP.setTypeface(Ui.SEMI);
        labelP.setColor(panMs > 0 ? C.withAlpha(color, 0.95f) : color);
        c.drawText(panMs > 0 ? "回看中" : "现在", w - padR, cy, labelP);
    }

    private void drawHint(Canvas c, int w, int h, String text) {
        txtP.setColor(C.text3);
        txtP.setTextSize(Ui.dpf(11));
        txtP.setTextAlign(Paint.Align.CENTER);
        c.drawText(text, w / 2f, h / 2f, txtP);
    }

    // ------------------------------------------------------------ 曲线

    /**
     * 单调三次 Hermite（Fritsch–Carlson）：视觉上图是平滑的，
     * 但数学上保证不过冲 —— 峰值不会被画得比真实读数更高。
     */
    private void buildPath(int first, int last) {
        path.reset();
        path.moveTo(px[first], py[first]);
        if (last - 1 <= first) return;
        float[] m = tanBuf;
        int end = last - 1;
        for (int i = first; i < last; i++) {
            if (i == first) m[i] = slope(px, py, first, first + 1);
            else if (i == end) m[i] = slope(px, py, end - 1, end);
            else {
                float a = slope(px, py, i - 1, i);
                float b = slope(px, py, i, i + 1);
                m[i] = (a * b <= 0) ? 0f : (a + b) / 2f;
            }
        }
        for (int i = first; i < end; i++) {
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
            c1y = Ui.clamp(c1y, Math.min(py[i], py[i + 1]) - h * 0.6f,
                    Math.max(py[i], py[i + 1]) + h * 0.6f);
            c2y = Ui.clamp(c2y, Math.min(py[i], py[i + 1]) - h * 0.6f,
                    Math.max(py[i], py[i + 1]) + h * 0.6f);
            path.cubicTo(c1x, c1y, c2x, c2y, px[i + 1], py[i + 1]);
        }
    }

    private static float slope(float[] x, float[] y, int i, int j) {
        float dx = x[j] - x[i];
        if (dx <= 0.1f) return 0f;
        return (y[j] - y[i]) / dx;
    }

    /**
     * 按住图表往回看：手指往右拖 → 窗口整体往左挪；松手 3 秒归位。
     * 拖动期间禁止父 ScrollView 抢手势，否则纵向滑动会把页面滚走。
     */
    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                dragging = true;
                downX = e.getX();
                removeCallbacks(backToLive);
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case android.view.MotionEvent.ACTION_MOVE: {
                if (!dragging) return false;
                float dx = e.getX() - downX;
                downX = e.getX();
                panMs += (long) (dx / Math.max(1f, plotWCache) * WINDOW_MS);
                if (panMs < 0) panMs = 0;
                if (panMs > 90_000L) panMs = 90_000L;
                invalidate();
                return true;
            }
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL:
                dragging = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (panMs > 0) postDelayed(backToLive, 3000L);
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    /** 「回看 −72 秒」里的时长：超过 1 分钟写成 1m12s */
    private static String shortAgo(long ms) {
        long s = ms / 1000L;
        if (s < 60) return s + "s";
        return (s / 60) + "m" + (s % 60) + "s";
    }

    private static String metricName(int metric) {
        if (metric == 1) return "电流";
        if (metric == 2) return "电压";
        return "功率";
    }

    private static String label(int metric, float v) {
        if (metric == 0) {
            return v >= 1000 ? String.format(java.util.Locale.US, "%.2f W", v / 1000f)
                    : Math.round(v) + " mW";
        }
        if (metric == 1) return Math.round(v) + " mA";
        return String.format(java.util.Locale.US, LiveStream.voltEstimated() ? "≈%.2f V" : "%.2f V", v);
    }
}
