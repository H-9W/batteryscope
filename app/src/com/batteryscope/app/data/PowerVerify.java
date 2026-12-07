package com.batteryscope.app.data;

/**
 * 多核验证：用四路互相独立的通道估算同一个功率，再做两两交叉比对。
 *
 * <p>A 框架服务：BatteryManager 的 CURRENT_NOW（或 CURRENT_AVERAGE）× 框架电压；
 * 框架电流在该机型失真时，退化为框架电荷计数器的短窗积分（标注「积分」）。<br>
 * B 系统节点：sysfs 的 current_now × voltage_now（需要 Root），取近 12 帧均值压噪。<br>
 * C 电荷积分：sysfs charge_counter 的长窗线性回归（≈6 分钟），用累计电荷算平均功率。<br>
 * D 短窗差分：同一个电荷计数器的 60 秒窗口（1.1.3 新增）。C 看长期趋势、D 看眼前变化，
 * 两者对不上就说明这一段时间的电荷曲线不平滑（涓流脉冲 / 拔插瞬间）。</p>
 *
 * <p>判定方式：A/B 是瞬时量，C/D 是净值量；瞬时值只和瞬时值求综合，净值只和净值求综合，
 * 两类之间用量级比对而不是百分比判罚（插 USB 涓流时瞬时功率天然高于净值）。
 * 四路全部参与可信度评分，任意两路重合即认为该时刻功率可信。</p>
 */
public final class PowerVerify {

    public static final int N = 4;
    public static final int A = 0;
    public static final int B = 1;
    public static final int C = 2;
    public static final int D = 3;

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
        public final double[] mw = {Double.NaN, Double.NaN, Double.NaN, Double.NaN};
        /** 各源相对综合值的偏差（%），不可用为 -1 */
        public final int[] dev = {-1, -1, -1, -1};
        /** 两两偏差：A↔B / A↔C / A↔D / B↔C / B↔D / C↔D，不可用为 -1 */
        public final int[] pair = {-1, -1, -1, -1, -1, -1};
        /** 各源读数来源：SRC_DIRECT / SRC_INTEG / SRC_IDLE / SRC_NONE */
        public final int[] src = {SRC_NONE, SRC_NONE, SRC_NONE, SRC_NONE};
        /** 各源的抖动（mW，近 12 帧标准差），<0 表示该类不适用 */
        public final double[] sigma = {-1, -1, -1, -1};
        /** 各源实际用到的窗口（秒），0 表示瞬时不涉及 */
        public final double[] win = {0, 0, 0, 0};
        public double consensus;
        public int confidence;
        public int level = NONE;
        public int windowSec;
        public int count;
        /** 有效源之间的最大跨度（mW），用来判断"三路一致"到底有多一致 */
        public double spread;
        /** C 路状态：0 正常，1 窗口不足，2 窗口内电荷无变化，3 无 Root 通道 */
        public int cReason;
        /** D 路状态：0 正常，1 窗口不足，2 无变化 */
        public int dReason;
        /** 已采集帧数（每帧 4 秒） */
        public int samples;
        /** 历史覆盖秒数，0 表示只有一帧 */
        public long histSec;
        /** 距离上一帧断了多久（秒）；刚打开应用时用来判断数据新鲜度 */
        public double gapSec;
        /** true = 采集不足 6 帧（≈24 秒），此刻只显示「校准中」不下结论 */
        public boolean warming;
        /** 1.2.5：有几对通道落在 15% 以内（0..6），用来判断"到底几路吻合" */
        public int agree;
        /** 1.2.5：只有一路可用时置位，UI 要写明「单源，未交叉验证」 */
        public boolean single;
        /** 1.2.5：认定可信的功率（一致时取吻合通道均值，冲突时取抖动最小的一路） */
        public double trustedMw = Double.NaN;
        /** 1.2.6：A 与 B 两路直读相差 8 倍以上，多半是有一路的电流单位没对上 */
        public boolean unitClash;
        /** 1.2.6：互相吻合的通道最多有几路（0..4），比 agree 更能说明"到底几路在说同一句话" */
        public int groupSize;
        /** 1.2.6：本帧被合理性闸门丢掉的通道（位掩码，1=A 2=B 4=C 8=D） */
        public int rejected;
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
        long prevTs = hHead >= 0 ? hTs[hHead] : 0;
        push(s);
        r.samples = hCount;
        r.gapSec = prevTs > 0 ? (s.ts - prevTs) / 1000.0 : 0;
        if (hCount >= 2) {
            int oldest = (hHead - hCount + 1 + HIST * 2) % HIST;
            r.histSec = (hTs[hHead] - hTs[oldest]) / 1000L;
        }

        int volt = s.voltMv > 0 ? s.voltMv : lastVolt();
        // 1.2.5：单次读数不可能超过这个量级（放电整机峰值 ~20W；充电按各家快充上限留余量）。
        // 超过即判定为计数器量化跳变/单位错位，宁可这一路空着，也不报一个假数。
        double ceiling = s.charging ? 130000 : 25000;
        // 1.2.6：下限同理。亮屏的手机不可能只消耗十几毫瓦——读数掉到这一档，
        // 说明电流明明是 mA 却被当成了 µA（PLC110 的 current_now=0.6 W 还是对的，
        // 但更小的待机值 8 mA 若被当成 8 µA 就只剩 0.03 W）。宁可这路空着。
        // 充电态的下限要放得很低：97% 涓流充电本来就只有几十毫瓦（实测 4361 mV / 14 mA ≈ 61 mW），
        // 一开始按 100 mW 卡，会把真实读数当坏帧丢掉。
        double floorMw = s.charging ? 8.0 : (s.screenOn ? 15.0 : 5.0);

        // ---------------- B 系统节点：瞬时电流 × 电压，近 12 帧均值压噪（≈45 秒）
        double bMw = Double.NaN;
        double bCur = meanRecent(hCur, 12);
        if (s.sysVoltMv > 0 && bCur != 0) {
            bMw = Math.abs(bCur) / 1000.0 * (s.sysVoltMv / 1000.0);
            if (bMw > 0 && bMw < floorMw) {
                r.rejected |= 2;                 // 量级低得不可能，判为坏读数
                bMw = Double.NaN;
            } else if (bMw > 0 && bMw <= ceiling) {
                r.mw[B] = bMw;
                r.src[B] = SRC_DIRECT;
                r.sigma[B] = sigma(hCur, 12) / 1000.0 * (s.sysVoltMv / 1000.0);
            }
        }

        // ---------------- A 框架服务：优先直读，失真时退化到框架积分
        double aMw = Double.NaN;
        int fwVolt = s.fwVoltMv >= 1000 ? s.fwVoltMv : 0;
        double fwCur = meanRecent(hFwCur, 12);
        if (fwVolt > 0 && fwCur != 0) {
            aMw = Math.abs(fwCur) / 1000.0 * (fwVolt / 1000.0);
            r.sigma[A] = sigma(hFwCur, 12) / 1000.0 * (fwVolt / 1000.0);
        }
        // 失真判据：亮屏设备不可能只消耗十几毫瓦，框架电流落在这一档即视为该机型未实现
        boolean distorted = !Double.isNaN(aMw) && aMw < floorMw;
        if (!Double.isNaN(aMw) && !distorted && aMw <= ceiling) {
            r.mw[A] = aMw;
            r.src[A] = SRC_DIRECT;
        } else {
            if (distorted) r.rejected |= 1;
            double[] ai = integ(hFwCc, s.ts, 120000L, 16000L, 1000L);
            if (ai == null) ai = integ(hFwCc, s.ts, 360000L, 16000L, 1000L);
            // 1.2.5：这里不再回退到 sysfs 的电荷计数器。否则 A 和 C/D 会变成同一条曲线的三个分身，
            // 看上去"三路吻合"，实际只有一路证据，这正是多核验证最该避免的假独立。
            if (ai != null) {
                double v = ai[1] > 0 ? ai[1] : volt;
                double p = 3600.0 * ai[0] * (v / 1000.0);
                if (p <= ceiling) {
                    r.mw[A] = p;
                    r.src[A] = SRC_INTEG;
                    r.win[A] = ai[2];
                    r.windowSec = Math.max(r.windowSec, (int) ai[2]);
                }
            }
        }

        // ---------------- C 电荷积分：长窗回归，满电静止时输出 0
        double cMw = Double.NaN;
        if (s.ccUah > 0 && hCount >= 2) {
            double[] c = integ(hCc, s.ts, 360000L, 90000L, 3000L);
            if (c == null) c = integ(hCc, s.ts, 600000L, 60000L, 2000L);
            if (c != null) {
                double v = c[1] > 0 ? c[1] : volt;
                double p = 3600.0 * c[0] * (v / 1000.0);
                if (p <= ceiling) {
                    cMw = p;
                    r.win[C] = c[2];
                    r.windowSec = Math.max(r.windowSec, (int) c[2]);
                } else {
                    r.cReason = 4;   // 量级不合常理：判为计数器跳变
                }
            } else {
                // 计数器在窗口里一步都没动：满电静置时这是有效读数，不是缺数据
                long span = Math.min(s.ts - firstTs(s.ts, 360000L), 360000L);
                if (span >= 60000L) {
                    if (!Double.isNaN(bMw) && bMw < 40) {
                        cMw = 0;
                        r.src[C] = SRC_IDLE;
                        r.win[C] = span / 1000.0;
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

        // ---------------- D 短期差分（1.1.3）：同一个计数器，只看最近 60 秒
        double dMw = Double.NaN;
        if (s.ccUah > 0 && hCount >= 2) {
            double[] d = integ(hCc, s.ts, 90000L, 20000L, 1000L);
            if (d == null) d = integ(hCc, s.ts, 180000L, 30000L, 2000L);
            if (d != null) {
                double v = d[1] > 0 ? d[1] : volt;
                double p = 3600.0 * d[0] * (v / 1000.0);
                if (p <= ceiling) {
                    dMw = p;
                    r.win[D] = d[2];
                    r.src[D] = SRC_INTEG;
                } else {
                    r.dReason = 3;   // 量级不合常理：判为计数器跳变
                }
            } else {
                r.dReason = s.ccUah > 0 ? 1 : 2;
            }
        } else {
            r.dReason = 2;
        }
        r.mw[D] = Double.isNaN(dMw) ? Double.NaN : dMw;

        // ---------------- 综合值：瞬时与净值分开平均，避免两类量互相拉扯
        int valid = 0;
        for (int i = 0; i < N; i++) {
            if (!Double.isNaN(r.mw[i]) && r.mw[i] >= 0) valid++;
        }
        r.count = valid;

        double instSum = 0;
        int instN = 0;
        for (int i = 0; i < 2; i++) {
            if (r.src[i] == SRC_DIRECT) {
                instSum += r.mw[i];
                instN++;
            }
        }
        double integSum = 0;
        int integN = 0;
        for (int i = 2; i < N; i++) {
            if (r.src[i] == SRC_INTEG) {
                integSum += r.mw[i];
                integN++;
            }
        }
        if (instN > 0) {
            // 按抖动加权：读数跳得厉害的那一路少给权重，避免它把综合值拽偏
            double wSum = 0;
            double wVal = 0;
            for (int i = 0; i < 2; i++) {
                if (r.src[i] != SRC_DIRECT) continue;
                double m = r.mw[i];
                double sg = r.sigma[i] > 0 ? r.sigma[i] : 0;
                double w = 1.0 / (1.0 + sg / Math.max(50.0, m));
                wSum += w;
                wVal += w * m;
            }
            r.consensus = wSum > 0 ? wVal / wSum : instSum / instN;
        } else if (integN > 0) {
            r.consensus = integSum / integN;
        } else if (valid > 0) {
            r.consensus = 0;                       // 满电静止：净值就是 0
        } else {
            r.level = NONE;
            return r;
        }

        int trusted = instN + integN;
        if (trusted < 2) {
            r.level = NONE;
            r.confidence = 0;
            r.single = trusted == 1;
            r.trustedMw = singleValue(r);
            return r;
        }

        double lo = Double.MAX_VALUE;
        double hi = 0;
        int worst = 1;
        for (int i = 0; i < 2; i++) {
            if (r.src[i] != SRC_DIRECT) continue;
            r.dev[i] = devPct(r.mw[i], r.consensus);
            worst = Math.max(worst, r.dev[i]);
            lo = Math.min(lo, r.mw[i]);
            hi = Math.max(hi, r.mw[i]);
        }
        for (int i = 2; i < N; i++) {
            if (r.src[i] != SRC_INTEG) continue;
            double v = r.mw[i];
            r.dev[i] = devPct(v, r.consensus);
            double mn = Math.min(v, r.consensus);
            double mx = Math.max(v, r.consensus);
            double ratio = mn < 1 ? 99 : mx / mn;
            int lv = ratio <= 1.6 ? 0 : (ratio <= 2.6 ? 25 : 60);
            worst = Math.max(worst, lv);
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        r.spread = hi >= lo ? hi - lo : 0;

        r.pair[0] = pairPct(r.mw[A], r.mw[B]);
        r.pair[1] = pairPct(r.mw[A], r.mw[C]);
        r.pair[2] = pairPct(r.mw[A], r.mw[D]);
        r.pair[3] = pairPct(r.mw[B], r.mw[C]);
        r.pair[4] = pairPct(r.mw[B], r.mw[D]);
        r.pair[5] = pairPct(r.mw[C], r.mw[D]);

        // 1.2.6：A / B 两路都是直读同一个物理量，相差 100 倍以上一定是单位错位
        // （µA 与 mA 之间正好差 1000 倍）。8 倍的差别不是单位问题，更像「输入侧电流 vs
        // 电池侧电流」这种统计口径差异（充电时常见），所以门槛定在 100 倍，避免误导。
        if (r.src[A] == SRC_DIRECT && r.src[B] == SRC_DIRECT && r.mw[A] > 0 && r.mw[B] > 0) {
            double ratio = Math.max(r.mw[A], r.mw[B]) / Math.min(r.mw[A], r.mw[B]);
            r.unitClash = ratio >= 100.0;
        }

        // 抖动过大同样扣分：均值对得上但读数来回跳，说明这一路的物理量不可靠
        double jitter = 0;
        for (int i = 0; i < 2; i++) {
            if (r.sigma[i] > 0 && r.consensus > 20) {
                jitter = Math.max(jitter, r.sigma[i] / r.consensus * 100.0);
            }
        }
        int jitterPenalty = jitter >= 40 ? 20 : (jitter >= 20 ? 8 : 0);
        // 1.2.6：两路直读差 8 倍以上，说明单位错位，这一帧的"一致程度"不能当真
        int clashPenalty = r.unitClash ? 25 : 0;
        // 窗口没铺满 45 秒 / 距离上一帧断得太久，扣分但照常出数，由 UI 标注原因
        int windowPenalty = r.histSec > 0 && r.histSec < 45 ? 15 : 0;
        int stalePenalty = r.gapSec > 30 ? 10 : 0;

        r.confidence = Math.max(0, Math.min(100,
                100 - worst - jitterPenalty - windowPenalty - stalePenalty - clashPenalty));
        // 1.2.5：数一下到底有几对通道吻合。任两路 ≤15% 才算真正交叉验证过，
        // 只有一路可用时不能叫"多核通过"，必须如实标成单源。
        int agree = 0;
        for (int i = 0; i < r.pair.length; i++) {
            if (r.pair[i] >= 0 && r.pair[i] <= 15) agree++;
        }
        r.agree = agree;
        r.single = trusted <= 1;
        // 可信值：有吻合对就只在吻合的那几路里取平均，冲突时退回抖动最小的一路
        r.trustedMw = pickTrusted(r);
        // 采集不足 6 帧（≈24 秒）时窗口还没铺开：数值照给，但只报「校准中」、不给分数
        if (r.samples < 6) {
            r.warming = true;
            r.level = NONE;
            r.confidence = 0;
            return r;
        }
        // 没有任何一对吻合时，无论百分比算出来多少，都不能标成通过
        if (agree == 0 && worst <= 15) worst = 20;
        r.level = worst <= 15 ? OK : (worst <= 35 ? WARN : BAD);
        return r;
    }

    /**
     * 1.2.5 可信值：优先只采纳互相吻合的那几条通道，冲突时退回抖动最小的一路。
     * 目的不是让数字好看，而是「有多少证据说多少话」。
     */
    private static double pickTrusted(Result r) {
        boolean[] ok = new boolean[N];
        int n = 0;
        for (int i = 0; i < N; i++) {
            if (r.src[i] == SRC_NONE || Double.isNaN(r.mw[i])) continue;
            ok[i] = true;
            n++;
        }
        r.groupSize = n;
        if (n == 0) return Double.NaN;
        if (n == 1) return firstValid(r);
        // 1.2.6：先在四路里找「互相两两吻合」的最大一组，只有组内成员才参与取平均。
        // 旧做法是拿综合值当参照、偏差 15% 以内的都算，可综合值本身就被偏得厉害的那一路
        // 拉过去了——一路假高会把整组带偏。现在改成找闭包：组里任意两路都必须对得上。
        int bestMask = 0;
        int bestSize = 0;
        double bestSpread = Double.MAX_VALUE;
        for (int mask = 1; mask < (1 << N); mask++) {
            int size = Integer.bitCount(mask);
            if (size < 2) continue;
            if (size < bestSize) continue;
            if (!mutuallyAgree(r, ok, mask)) continue;
            double spread = spreadOf(r, mask);
            if (size > bestSize || spread < bestSpread) {
                bestMask = mask;
                bestSize = size;
                bestSpread = spread;
            }
        }
        if (bestSize >= 2) {
            double sum = 0;
            int c = 0;
            for (int i = 0; i < N; i++) {
                if ((bestMask & (1 << i)) != 0) {
                    sum += r.mw[i];
                    c++;
                }
            }
            r.groupSize = bestSize;
            return sum / c;
        }
        // 没有任何两路吻合：取抖动最小的一路（都不抖动就取最小的值，宁可保守）
        int best = -1;
        double bestSigma = Double.MAX_VALUE;
        for (int i = 0; i < N; i++) {
            if (!ok[i]) continue;
            double sg = r.sigma[i] >= 0 ? r.sigma[i] : 1e9;
            if (sg < bestSigma) {
                bestSigma = sg;
                best = i;
            }
        }
        r.groupSize = 1;
        return best >= 0 ? r.mw[best] : r.consensus;
    }

    /** 组内任意两路都必须落在 15% / 25 mW 以内 */
    private static boolean mutuallyAgree(Result r, boolean[] ok, int mask) {
        for (int i = 0; i < N; i++) {
            if ((mask & (1 << i)) == 0) continue;
            if (!ok[i]) return false;
            for (int j = i + 1; j < N; j++) {
                if ((mask & (1 << j)) == 0) continue;
                int p = pairPct(r.mw[i], r.mw[j]);
                if (p < 0 || p > 15) return false;
            }
        }
        return true;
    }

    private static double spreadOf(Result r, int mask) {
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (int i = 0; i < N; i++) {
            if ((mask & (1 << i)) == 0) continue;
            lo = Math.min(lo, r.mw[i]);
            hi = Math.max(hi, r.mw[i]);
        }
        return hi - lo;
    }

    private static double firstValid(Result r) {
        for (int i = 0; i < N; i++) {
            if (r.src[i] != SRC_NONE && !Double.isNaN(r.mw[i])) return r.mw[i];
        }
        return Double.NaN;
    }

    private static double singleValue(Result r) {
        double v = firstValid(r);
        return Double.isNaN(v) ? 0 : v;
    }

    private static int devPct(double v, double ref) {        double diff = Math.abs(v - ref);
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
        hFwCc[hHead] = s.fwCcUah;                                       // 框架自己的电荷计数器（没有就留 0，不借用 sysfs 的）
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
        // 1.2.5：计数器是按格跳的（有的机型一格 1 mAh，有的 10 mAh）。
        // 窗口里连两格都没走过时，算出来的斜率只是"格子台阶"的斜率，不是真实功率——
        // 这种读数会让 24 秒短窗算出好几瓦的假功率，宁可这路空着。
        long step = stepOf(q, idx, m);
        if (step > 0 && absDelta < 3.0 * step) return null;
        double v = nv > 0 ? (double) sumV / nv : 0;
        return new double[]{Math.abs(slope), v, span / 1000.0};
    }

    /** 计数器的典型跳变格（µAh）：取相邻样本差的中位数，能滤掉 ±1 的电气抖动 */
    private static long stepOf(long[] q, int[] idx, int m) {
        long[] d = new long[m];
        int n = 0;
        for (int k = 0; k + 1 < m; k++) {
            long v = Math.abs(q[idx[k]] - q[idx[k + 1]]);
            if (v > 0) d[n++] = v;
        }
        if (n == 0) return 0;
        java.util.Arrays.sort(d, 0, n);
        return d[n / 2];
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

    /** 近 n 帧有符号电流的标准差（µA），用来量化这一路的抖动 */
    private static double sigma(int[] a, int n) {
        double sum = 0;
        double sq = 0;
        int c = 0;
        for (int k = 0; k < hCount && c < n; k++) {
            int i = (hHead - k + HIST * 2) % HIST;
            if (a[i] == 0) continue;
            sum += a[i];
            sq += (double) a[i] * a[i];
            c++;
        }
        if (c < 3) return 0;
        double mean = sum / c;
        double var = sq / c - mean * mean;
        return var <= 0 ? 0 : Math.sqrt(var);
    }

    private static double median(double[] v, int n) {
        double[] a = new double[n];
        System.arraycopy(v, 0, a, 0, n);
        java.util.Arrays.sort(a);
        if (n % 2 == 1) return a[n / 2];
        return (a[n / 2 - 1] + a[n / 2]) / 2.0;
    }
}
