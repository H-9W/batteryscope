package com.batteryscope.app.data;

/**
 * 多核验证：用三路互相独立的通道估算同一个功率，再做交叉比对。
 *
 * <p>A 框架服务：BatteryManager 的 CURRENT_NOW（或 CURRENT_AVERAGE）× 框架电压；
 * 框架电流在该机型失真时，退化为框架电荷计数器的短窗积分（标注「积分」）。<br>
 * B 系统节点：sysfs 的 current_now × voltage_now（需要 Root），取近 5 帧中值平滑。<br>
 * C 电荷积分：sysfs charge_counter 的长窗线性回归，用累计电荷算平均功率。</p>
 *
 * <p>三路来自不同接口，任意两路重合即可认为该时刻功率可信；综合值只统计可信源
 * （直读 / 积分），静止零读数与量化噪声不参与判罚，避免长时间停在「数据不足」。</p>
 */
public final class PowerVerify {

    public static final int A = 0;
    public static final int B = 1;
    public static final int C = 2;

    /** 0 通过 / 1 轻微偏差 / 2 偏差偏大 / 3 数据不足 */
    public static final int OK = 0;
    public static final int WARN = 1;
    public static final int BAD = 2;
    public static final int NONE = 3;

    /** 每一路的读数来源 */
    public static final int SRC_NONE = 0;
    public static final int SRC_DIRECT = 1;
    public static final int SRC_INTEG = 2;
    public static final int SRC_IDLE = 3;

    public static final class Result {
        public final double[] mw = {Double.NaN, Double.NaN, Double.NaN};
        /** 各源相对综合值的偏差（%），不可用为 -1 */
        public final int[] dev = {-1, -1, -1};
        /** A↔B / A↔C / B↔C 的偏差（%），不可用为 -1 */
        public final int[] pair = {-1, -1, -1};
        /** 各源读数来源：SRC_DIRECT / SRC_INTEG / SRC_IDLE / SRC_NONE */
        public final int[] src = {SRC_NONE, SRC_NONE, SRC_NONE};
        public double consensus;
        public int confidence;
        public int level = NONE;
        public int windowSec;
        public int count;
        /** C 路状态：0 正常，1 窗口不足，2 窗口内电荷无变化，3 无 Root 通道 */
        public int cReason;
    }

    private static final int HIST = 96;                 // 4 秒 × 96 ≈ 6.4 分钟
    private static final long SAMPLE_MIN_MS = 1500L;

    private static final long[] hTs = new long[HIST];
    private static final long[] hCc = new long[HIST];
    private static final long[] hFwCc = new long[HIST];
    private static final int[] hVolt = new int[HIST];
    private static final int[] hCur = new int[HIST];
    private static final int[] hFwCur = new int[HIST];
    private static final boolean[] hChg = new boolean[HIST];
    private static int hCount;
    private static int hHead = -1;

    private PowerVerify() {
    }

    public static synchronized Result verify(Snap s) {
        Result r = new Result();
        if (s == null) return r;
        push(s);

        int volt = s.voltMv > 0 ? s.voltMv : lastVolt();

        // ---------------- B 系统节点：瞬时电流 × 电压，近 8 帧均值压噪（≈30 秒）
        double bMw = Double.NaN;
        double bCur = meanRecent(hCur, 12);
        if (s.sysVoltMv > 0 && bCur != 0) {
            bMw = Math.abs(bCur) / 1000.0 * (s.sysVoltMv / 1000.0);
            if (bMw > 0) {
                r.mw[B] = bMw;
                r.src[B] = SRC_DIRECT;
            }
        }

        // ---------------- A 框架服务：优先直读，失真时退化到框架积分
        double aMw = Double.NaN;
        int fwVolt = s.fwVoltMv >= 1000 ? s.fwVoltMv : 0;
        double fwCur = meanRecent(hFwCur, 12);
        if (fwVolt > 0 && fwCur != 0) {
            aMw = Math.abs(fwCur) / 1000.0 * (fwVolt / 1000.0);
        }
        // 失真判据：亮屏设备不可能只消耗十几毫瓦，框架电流落在这一档即视为该机型未实现
        boolean distorted = !Double.isNaN(aMw) && aMw < 15;
        if (!Double.isNaN(aMw) && !distorted) {
            r.mw[A] = aMw;
            r.src[A] = SRC_DIRECT;
        } else {
            double[] ai = integ(hFwCc, s.ts, 120000L, 16000L, 1000L);
            if (ai == null) ai = integ(hFwCc, s.ts, 360000L, 16000L, 1000L);
            if (ai == null && s.ccUah > 0) {
                ai = integ(hCc, s.ts, 360000L, 16000L, 1000L);
            }
            if (ai != null) {
                double v = ai[1] > 0 ? ai[1] : volt;
                r.mw[A] = 3600.0 * ai[0] * (v / 1000.0);
                r.src[A] = SRC_INTEG;
                r.windowSec = Math.max(r.windowSec, (int) ai[2]);
            }
        }

        // ---------------- C 电荷积分：长窗回归，满电静止时输出 0
        double cMw = Double.NaN;
        if (s.ccUah > 0 && hCount >= 2) {
            double[] c = integ(hCc, s.ts, 360000L, 90000L, 3000L);
            if (c == null) c = integ(hCc, s.ts, 600000L, 60000L, 2000L);
            if (c != null) {
                double v = c[1] > 0 ? c[1] : volt;
                cMw = 3600.0 * c[0] * (v / 1000.0);
                r.windowSec = Math.max(r.windowSec, (int) c[2]);
            } else {
                // 计数器在窗口里一步都没动：满电静置时这是有效读数，不是缺数据
                long span = Math.min(s.ts - firstTs(s.ts, 360000L), 360000L);
                if (span >= 60000L) {
                    if (!Double.isNaN(bMw) && bMw < 40) {
                        cMw = 0;
                        r.src[C] = SRC_IDLE;
                        r.windowSec = Math.max(r.windowSec, (int) (span / 1000L));
                    } else {
                        r.cReason = 2;
                    }
                } else {
                    r.cReason = 1;
                }
            }
            if (cMw > 0) r.src[C] = SRC_INTEG;
        } else {
            r.cReason = 3;
        }
        r.mw[C] = Double.isNaN(cMw) ? Double.NaN : cMw;

        // ---------------- 综合值：A/B 是瞬时电流（同一块电量计、不同接口），C 是电荷积分净值
        int n = 0;
        for (int i = 0; i < 3; i++) {
            if (!Double.isNaN(r.mw[i]) && r.mw[i] >= 0) n++;
        }
        r.count = n;
        double instSum = 0;
        int instN = 0;
        for (int i = 0; i < 2; i++) {
            if (r.src[i] == SRC_DIRECT) {
                instSum += r.mw[i];
                instN++;
            }
        }
        double cVal = r.mw[C];
        boolean cOk = r.src[C] == SRC_INTEG;
        if (instN > 0) {
            r.consensus = instSum / instN;
        } else if (cOk) {
            r.consensus = cVal;
        } else if (n > 0) {
            r.consensus = 0;                       // 满电静止：净值就是 0
        } else {
            r.level = NONE;
            return r;
        }
        int trusted = instN + (cOk ? 1 : 0);
        if (trusted < 2) {
            r.level = NONE;
            r.confidence = 0;
            return r;
        }

        int worst = 1;
        for (int i = 0; i < 2; i++) {
            if (r.src[i] != SRC_DIRECT) continue;
            r.dev[i] = devPct(r.mw[i], r.consensus);
            worst = Math.max(worst, r.dev[i]);
        }
        if (cOk) {
            // 瞬时读数在涓流脉冲下本来就会偏离净值，用量级比对而不是百分比判罚
            r.dev[C] = devPct(cVal, r.consensus);
            double lo = Math.min(cVal, r.consensus);
            double hi = Math.max(cVal, r.consensus);
            double ratio = lo < 1 ? 99 : hi / lo;
            int cLevel = ratio <= 1.6 ? 0 : (ratio <= 2.6 ? 25 : 60);
            worst = Math.max(worst, cLevel);
        }
        r.pair[0] = pairPct(r.mw[A], r.mw[B]);
        r.pair[1] = pairPct(r.mw[A], r.mw[C]);
        r.pair[2] = pairPct(r.mw[B], r.mw[C]);
        r.confidence = Math.max(0, Math.min(100, 100 - worst));
        r.level = worst <= 15 ? OK : (worst <= 35 ? WARN : BAD);
        return r;
    }

    private static int devPct(double v, double ref) {
        double diff = Math.abs(v - ref);
        if (diff < 25) return 0;
        return (int) Math.round(diff / Math.max(25, ref) * 100);
    }

    public static synchronized void reset() {
        hCount = 0;
        hHead = -1;
    }

    // ---------------------------------------------------------------- 历史窗口

    private static void push(Snap s) {
        if (hHead >= 0 && s.ts - hTs[hHead] < SAMPLE_MIN_MS) return;   // 同一帧不重复入队
        hHead = (hHead + 1) % HIST;
        hTs[hHead] = s.ts;
        hCc[hHead] = s.ccUah;
        hFwCc[hHead] = s.fwCcUah > 0 ? s.fwCcUah : s.ccUah;            // 框架电荷计数器（与 sysfs 同量纲）
        hVolt[hHead] = s.voltMv;
        hCur[hHead] = s.sysCurUa;
        hFwCur[hHead] = s.fwCurUa;
        hChg[hHead] = s.charging;
        if (hCount < HIST) hCount++;
    }

    private static int lastVolt() {
        for (int k = 0; k < hCount; k++) {
            int i = (hHead - k + HIST * 2) % HIST;
            if (hVolt[i] > 0) return hVolt[i];
        }
        return 0;
    }

    private static long firstTs(long now, long maxSpan) {
        long best = now;
        for (int k = 1; k < hCount; k++) {
            int i = (hHead - k + HIST * 2) % HIST;
            if (now - hTs[i] > maxSpan) break;
            best = hTs[i];
        }
        return best;
    }

    /**
     * 电荷量对时间的线性回归（最小二乘），抗 1 mAh 量化台阶。
     *
     * @return {|斜率| µAh/ms, 窗口平均电压 mV, 窗口秒数}；样本不足或变化量低于分辨率时返回 null
     */
    private static double[] integ(long[] q, long now, long maxSpan, long minSpan, long minDelta) {
        int[] idx = new int[HIST];
        int m = 0;
        for (int k = 0; k < hCount; k++) {
            int i = (hHead - k + HIST * 2) % HIST;
            if (q[i] <= 0) continue;
            if (now - hTs[i] > maxSpan) break;
            if (m >= HIST) break;
            idx[m++] = i;
        }
        if (m < 3) return null;
        int newest = idx[0];
        int oldest = idx[m - 1];
        long t0 = hTs[oldest];
        long span = hTs[newest] - t0;
        if (span < minSpan) return null;
        double dq = q[newest] - q[oldest];
        double q0 = q[oldest];
        double sxy = 0, sxx = 0;
        long sumV = 0;
        int nv = 0;
        for (int k = 0; k < m; k++) {
            int i = idx[k];
            double dt = hTs[i] - t0;
            sxy += dt * (q[i] - q0);
            sxx += dt * dt;
            if (hVolt[i] > 0) {
                sumV += hVolt[i];
                nv++;
            }
        }
        if (sxx <= 0) return null;
        double slope = sxy / sxx;                            // µAh / ms（带符号）
        double absDelta = Math.max(Math.abs(dq), Math.abs(slope) * span);
        if (absDelta < minDelta) return null;
        double v = nv > 0 ? (double) sumV / nv : 0;
        return new double[]{Math.abs(slope), v, span / 1000.0};
    }

    private static int pairPct(double a, double b) {
        if (Double.isNaN(a) || Double.isNaN(b)) return -1;
        double diff = Math.abs(a - b);
        if (diff < 25) return 0;
        double base = Math.max(25, (a + b) / 2.0);
        return (int) Math.round(diff / base * 100);
    }

    /** 近 n 帧有符号电流的均值（跳过框架没给值的 0 帧） */
    private static double meanRecent(int[] a, int n) {
        double sum = 0;
        int c = 0;
        for (int k = 0; k < hCount && c < n; k++) {
            int i = (hHead - k + HIST * 2) % HIST;
            if (a[i] == 0) continue;
            sum += a[i];
            c++;
        }
        return c == 0 ? 0 : sum / c;
    }

    private static double median(double[] v, int n) {
        double[] a = new double[n];
        System.arraycopy(v, 0, a, 0, n);
        java.util.Arrays.sort(a);
        if (n % 2 == 1) return a[n / 2];
        return (a[n / 2 - 1] + a[n / 2]) / 2.0;
    }
}
