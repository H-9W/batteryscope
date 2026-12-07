package com.batteryscope.app.engine;

import android.content.Context;

import com.batteryscope.app.data.Snap;

/**
 * 第三方引擎（第二套，独立实现）。
 *
 * <p>测量原理和自研引擎<b>刻意选得不一样</b>：自研看「此刻的瞬时电流」，
 * 第三方只看「一段时间里电荷到底净流进去多少」—— 对系统电荷计数器做 Theil–Sen
 * （成对斜率的中位数）回归，得到一个不受单帧毛刺影响的平均电流，再乘端电压。</p>
 *
 * <p>两条路径的误差来源几乎不重叠：瞬时法怕坏帧、怕单位错、怕采样抖动；
 * 积分法怕计数器格值粗、怕窗口太短、怕充放电切换的台阶。两边同时说同一个数，
 * 才叫交叉验证；两边打架时，分歧本身就是有用信息。</p>
 *
 * <p>数据只吃系统原始口径（{@code fwCcUah} / 广播电压 / 广播电流），
 * 不读自研引擎加工后的结果，避免「自己验证自己」。</p>
 */
public final class ThirdPartyProvider implements Provider {

    private static final int N = 240;
    private static final long MIN_GAP = 1200L;
    private static final long MIN_SPAN = 45_000L;
    private static final long MAX_SPAN = 480_000L;

    private static final long[] hTs = new long[N];
    private static final long[] hCc = new long[N];
    private static final int[] hVolt = new int[N];
    private static int head = -1;
    private static int count = 0;

    // 1.3.1：回归用的缓冲区改成复用，避免 5Hz 采样下每帧 new 两个数组（GC 一抖，曲线就掉帧）
    private static final int[] idxBuf = new int[N];
    private static final double[] slopeBuf = new double[600];
    private static final long[] stepBuf = new long[N];
    /** 上一次算的是哪一帧；同一帧重复调用直接返回缓存 */
    private static long calcKey = -1;
    private static double calcUa = 0;
    private static int calcSpan = 0;
    private static boolean calcReady = false;
    private static long calcDelta = 0;
    private static long calcStep = 0;
    private static long calcNeed = 0;
    private static int calcSamples = 0;

    private static volatile int lastSpanSec = 0;
    private static volatile String lastMethod = "";
    /** 窗口是否已经铺满：铺满但净流量为 0 属于「有结论的 0」，不是「没数据」 */
    private static volatile boolean lastReady = false;
    private static volatile long lastDelta = 0;
    private static volatile long lastStep = 0;
    private static volatile long lastNeed = 0;
    private static volatile int lastSamples = 0;

    @Override
    public String name() {
        return "第三方引擎";
    }

    @Override
    public String principle() {
        return "电荷积分：对系统电荷计数器做中位斜率回归，算净电流，与瞬时采样完全解耦";
    }

    @Override
    public boolean ready() {
        return count >= 4;
    }

    @Override
    public Meter measure(Context c, Snap s) {
        if (s == null) return null;
        push(s);

        Meter m = new Meter();
        m.ts = s.ts;
        m.charging = s.charging;
        m.name = name();

        // ---- 电压：优先系统广播原始值；ROM 报无效小值时退回本帧电压快照
        int raw = s.bcastVoltMv;
        if (raw >= 2500 && raw <= 5000) {
            m.voltMv = raw;
            m.voltEst = false;
        } else if (s.voltMv >= 2500 && s.voltMv <= 5000) {
            m.voltMv = s.voltMv;
            m.voltEst = s.voltEst;
            m.note = "广播电压无效，采用系统电压快照";
        } else {
            m.voltMv = 0;
        }
        m.tempTenth = s.tempTenth > 0 ? s.tempTenth : s.bcastTempTenth;

        // ---- 电流：中位斜率回归（净电荷）。
        // 窗口没铺满就不出数 —— 绝不回退到系统瞬时电流，否则「第三方」和自研读的是同一个值，
        // 会假装成「双源一致」，那是最坏的假验证。
        double netUa = theilSenUa(s.ts);
        String method;
        if (netUa != 0) {
            m.curUa = (int) Math.round(netUa / 1000.0) * 1000;
            method = "电荷积分 " + lastSpanSec + "s 窗";
            m.curEst = false;
        } else if (lastReady) {
            // 窗口已经铺满、电荷计数器确实没有净变化：这是一个「0」的结论，
            // 不是「没数据」。满电静置、充电已停都会这样，界面要显示 0 而不是 --。
            m.curUa = 0;
            m.zeroValid = true;
            method = "电荷净流量 0 · " + lastSpanSec + "s 窗";
        } else if (lastSpanSec > 0 && lastNeed > 0 && lastDelta < lastNeed) {
            m.curUa = 0;
            method = "等计数器 " + (lastDelta / 1000) + "/" + (lastNeed / 1000) + " mAh";
        } else {
            m.curUa = 0;
            method = "窗口 " + Math.min(lastSpanSec, 45) + "/45s";
        }
        m.method = method;
        lastMethod = method;

        if (m.hasVolt() && (m.hasCurrent() || m.zeroValid)) {
            double watt = (m.voltMv / 1000.0) * (Math.abs(m.curUa) / 1_000_000.0);
            // 物理闸门：低于 3 mW 或高于 130 W 的，一律是口径错了，不给数
            if (m.zeroValid && m.curUa == 0) {
                m.powerMw = 0;
            } else if (watt >= 0.003 && watt <= 130.0) {
                m.powerMw = (int) Math.round(watt * 1000);
            }
        }
        m.confidence = confidence(m, netUa != 0);
        if (!m.hasCurrent() && !m.zeroValid) {
            m.note = lastSpanSec < 45
                    ? "窗口还没铺满（" + lastSpanSec + "s / 45s，已 " + lastSamples + " 帧）"
                    : "电荷计数器还没有走出足够一格";
        } else if (m.zeroValid) {
            m.note = lastStep <= 0
                    ? "满电静置：电荷计数器这段时间没有净变化，净流量按 0 计"
                    : "满电静置或净流量低于计数器分辨率（Δ" + (lastDelta / 1000)
                    + " mAh / 格 " + (lastStep / 1000) + " mAh）";
        }
        return m;
    }

    private static int confidence(Meter m, boolean byIntegral) {
        int base = byIntegral ? 60 + Math.min(28, lastSpanSec / 8) : 48;
        if (m.voltEst) base -= 16;
        if (!m.hasVolt()) base -= 25;
        return Math.max(5, Math.min(96, base));
    }

    // ------------------------------------------------------------ 历史窗口

    private static synchronized void push(Snap s) {
        long cc = s.fwCcUah > 0 ? s.fwCcUah : s.ccUah;
        if (cc <= 0) return;
        if (head >= 0) {
            if (s.ts - hTs[head] < MIN_GAP) return;
            if (Math.abs(cc - hCc[head]) > 800_000L) {
                count = 0;
                head = -1;
            }
        }
        head = (head + 1) % N;
        hTs[head] = s.ts;
        hCc[head] = cc;
        hVolt[head] = s.voltMv > 0 ? s.voltMv : s.bcastVoltMv;
        if (count < N) count++;
    }

    /**
     * Theil–Sen：所有样本对斜率的中位数。抗离群点、抗台阶，
     * 和自研引擎用的最小二乘 / 端点差是两种完全不同的估计方式。
     *
     * @return µA（带符号）；窗口不足或电荷没走出分辨率时返回 0
     */
    private static synchronized double theilSenUa(long now) {
        lastSpanSec = 0;
        lastReady = false;
        lastSamples = count;
        if (count < 4) return 0;
        // 同一帧不重复算：窗口最大 8 分钟、样本间隔 ≥1.2 秒，一帧算一次完全够
        if (calcKey == hTs[head] && calcKey > 0) {
            lastSpanSec = calcSpan;
            lastReady = calcReady;
            lastDelta = calcDelta;
            lastStep = calcStep;
            lastNeed = calcNeed;
            lastSamples = calcSamples;
            return calcUa;
        }
        int m = 0;
        for (int k = 0; k < count; k++) {
            int i = (head - k + N * 2) % N;
            long age = now - hTs[i];
            if (age > MAX_SPAN) break;
            if (age < 1_000L) continue;
            idxBuf[m++] = i;
        }
        int[] idx = idxBuf;
        lastSamples = m;
        if (m < 4) {
            calcKey = hTs[head];
            calcUa = 0;
            calcSpan = 0;
            calcReady = false;
            return 0;
        }
        int newest = idx[0];
        int oldest = idx[m - 1];
        long span = hTs[newest] - hTs[oldest];
        if (span < MIN_SPAN) {
            calcKey = hTs[head];
            calcUa = 0;
            calcSpan = 0;
            calcReady = false;
            lastSpanSec = (int) (span / 1000);
            return 0;
        }
        lastSpanSec = (int) (span / 1000);
        calcSpan = lastSpanSec;

        long step = stepOf(idx, m);
        long delta = Math.abs(hCc[newest] - hCc[oldest]);
        lastDelta = delta;
        lastStep = step;
        // 一格 5 mAh 的机型，1 格变化在 1.5 分钟窗口里已经够算（再长就太慢）；
        // 窗口短则要求 2 格，避免把一跳台阶当成整段斜率。
        long need = span >= 90_000L ? step : 2L * step;
        lastNeed = need;
        calcDelta = delta;
        calcStep = step;
        calcNeed = need;
        calcSamples = m;
        if (step > 0 && delta < need) {
            calcKey = hTs[head];
            calcUa = 0;
            calcReady = false;
            return 0;
        }

        // 上限 32 个样本（均匀抽），两两组合最多 496 个斜率，够稳也不烧 CPU
        int stride = Math.max(1, m / 32);
        double[] slopes = slopeBuf;
        int n = 0;
        for (int i = 0; i < m; i += stride) {
            for (int j = i + 1; j < m; j += stride) {
                long dt = hTs[idx[i]] - hTs[idx[j]];
                if (dt <= 0) continue;
                double q = (double) (hCc[idx[i]] - hCc[idx[j]]);
                // q 单位 µAh，dt 单位 ms：µAh/ms × 3,600,000 = µA
                slopes[n++] = q * 3_600_000.0 / dt;
                if (n >= slopes.length) break;
            }
            if (n >= slopes.length) break;
        }
        if (n < 6) {
            calcKey = hTs[head];
            calcUa = 0;
            calcReady = false;
            return 0;
        }
        java.util.Arrays.sort(slopes, 0, n);
        double med = (n % 2 == 1) ? slopes[n / 2] : (slopes[n / 2 - 1] + slopes[n / 2]) / 2.0;
        calcKey = hTs[head];
        calcReady = true;
        lastReady = true;
        if (Math.abs(med) < 500) {
            calcUa = 0;
            return 0;
        }
        calcUa = med;
        return med;
    }

    /** 计数器典型格值（µAh）：相邻样本差的中位数 */
    private static long stepOf(int[] idx, int m) {
        long[] d = stepBuf;
        int n = 0;
        for (int k = 0; k + 1 < m; k++) {
            long v = Math.abs(hCc[idx[k]] - hCc[idx[k + 1]]);
            if (v > 0) d[n++] = v;
        }
        if (n == 0) return 0;
        java.util.Arrays.sort(d, 0, n);
        return d[n / 2];
    }

    /** 后台采样线程直接喂历史窗口（不经过 measure，避免依赖界面刷新） */
    static synchronized void pushSample(Snap s) {
        push(s);
    }

    public static synchronized void reset() {        head = -1;
        count = 0;
        lastSpanSec = 0;
        lastMethod = "";
        lastReady = false;
        lastDelta = 0;
        lastStep = 0;
        lastNeed = 0;
        lastSamples = 0;
        calcKey = -1;
        calcUa = 0;
        calcSpan = 0;
        calcReady = false;
    }

    public static String lastMethod() {
        return lastMethod;
    }
}
