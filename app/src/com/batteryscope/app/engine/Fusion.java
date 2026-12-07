package com.batteryscope.app.engine;

import java.util.Locale;

/**
 * 双引擎融合（1.3）。
 *
 * <p>不是简单取平均，而是先判断「两套独立实现是否互相印证」，再决定采纳谁：</p>
 * <ul>
 *   <li>差值 ≤15%：双源一致，采纳两路均值；电压优先取非估算值。</li>
 *   <li>差值 15–40%：轻微偏差，采纳自评更高的一路。</li>
 *   <li>差值 &gt;40%：分歧，采纳自评更高且非估算的一路，并把分歧原因写给用户看。</li>
 *   <li>只有一路有效：如实标注单源，不拿一路读数冒充「双向验证」。</li>
 * </ul>
 */
public final class Fusion {

    public static final int NONE = 0;
    public static final int SELF_ONLY = 1;
    public static final int THIRD_ONLY = 2;
    public static final int AGREE = 3;
    public static final int MINOR = 4;
    public static final int CLASH = 5;

    public static final class Dual {
        public Meter self;
        public Meter third;
        public int verdict = NONE;
        public int powerDeltaPct = -1;
        public int voltDeltaPct = -1;
        public int finalPowerMw = -1;
        public int finalVoltMv;
        public int finalCurUa;
        public boolean finalVoltEst;
        public boolean finalCurEst;
        public int score;
        /** 两路功率构成的区间（一致时就是误差带） */
        public int loMw = -1;
        public int hiMw = -1;
        public String title = "等待双引擎";
        public String detail = "";
        /** 采纳的那一路（0 自研 / 1 第三方 / -1 无） */
        public int takenFrom = -1;

        public boolean hasPower() {
            return finalPowerMw >= 0;
        }

        public double watt() {
            return finalPowerMw / 1000.0;
        }
    }

    private Fusion() {
    }

    public static Dual combine(Meter self, Meter third) {
        return combine(self, third, 0);
    }

    /** primary：0 自动（按自评）/ 1 自研优先 / 2 第三方优先 */
    public static Dual combine(Meter self, Meter third, int primary) {
        Dual d = new Dual();
        d.self = self;
        d.third = third;
        boolean sv = self != null && self.valid();
        boolean tv = third != null && third.valid();

        if (sv && tv) {
            d.powerDeltaPct = pct(self.powerMw, third.powerMw);
            d.voltDeltaPct = pct(self.voltMv, third.voltMv);
            d.loMw = Math.min(self.powerMw, third.powerMw);
            d.hiMw = Math.max(self.powerMw, third.powerMw);
            if (d.powerDeltaPct <= 15) {
                d.verdict = AGREE;
                d.title = "双源一致";
                d.finalPowerMw = (self.powerMw + third.powerMw) / 2;
                // 一致时电压取非估算的那一路，电流按功率与电压回算（否则会出现「1 W 但 0 mA」）
                Meter vPick = (!self.voltEst && third.voltEst) ? self
                        : ((self.voltEst && !third.voltEst) ? third
                        : (self.confidence >= third.confidence ? self : third));
                d.finalVoltMv = vPick.voltMv;
                d.finalVoltEst = vPick.voltEst;
                d.finalCurEst = self.curEst && third.curEst;
                d.finalCurUa = d.finalVoltMv > 0
                        ? (int) Math.round(d.finalPowerMw * 1_000_000.0 / d.finalVoltMv) : 0;
                d.takenFrom = -1;                d.detail = "自研（瞬时）与第三方（电荷积分）落在 15% 以内，功率取两路均值。"
                        + "电压差 " + d.voltDeltaPct + "%，电流按功率与电压回算。";
                d.score = 100 - Math.max(0, d.powerDeltaPct) - (self.voltEst || third.voltEst ? 6 : 0);
            } else if (d.powerDeltaPct <= 40) {
                d.verdict = MINOR;
                d.title = "轻微偏差";
                adopt(d, self, third, primary);
                d.detail = "两路差 " + d.powerDeltaPct + "%，采纳自评更高的"
                        + (d.takenFrom == 0 ? "自研" : "第三方") + "引擎。";
                d.score = 78 - Math.min(30, d.powerDeltaPct);
            } else {
                d.verdict = CLASH;
                d.title = "两路分歧";
                adopt(d, self, third, primary);
                d.detail = "两路差 " + d.powerDeltaPct + "%，已采纳"
                        + (d.takenFrom == 0 ? "自研" : "第三方") + "引擎；"
                        + "常见原因：ROM 电流单位错、充电时输入侧与电池侧口径不同、或电荷计数器在跳格。";
                d.score = 42 - Math.min(25, d.powerDeltaPct / 2);
            }
            scoreClamp(d);
            return d;
        }

        if (sv) {
            d.verdict = SELF_ONLY;
            d.title = "仅自研引擎";
            adopt(d, self, null, primary);
            d.detail = third == null ? "第三方引擎尚无数据。"
                    : (third.note != null && third.note.length() > 0 ? third.note : "第三方引擎这一帧没有可用读数");
            d.score = 40;
            return d;
        }
        if (tv) {
            d.verdict = THIRD_ONLY;
            d.title = "仅第三方引擎";
            adopt(d, null, third, primary);
            d.detail = "自研引擎这一帧没有可用读数（多为暂时取不到电流），第三方积分仍在工作。";
            d.score = 35;
            return d;
        }
        d.verdict = NONE;
        d.title = "等待读数";
        d.detail = "两套引擎这一刻都还给不出可信读数，界面不编数字。";
        d.score = 0;
        return d;
    }

    private static void adopt(Dual d, Meter self, Meter third, int primary) {
        Meter pick;
        if (self != null && third != null) {
            if (primary == 1 && self.valid()) {
                d.takenFrom = 0;
                pick = self;
                d.finalPowerMw = pick.powerMw;
                d.finalVoltMv = pick.voltMv;
                d.finalCurUa = pick.curUa;
                d.finalVoltEst = pick.voltEst;
                d.finalCurEst = pick.curEst;
                return;
            }
            if (primary == 2 && third.valid()) {
                d.takenFrom = 1;
                pick = third;
                d.finalPowerMw = pick.powerMw;
                d.finalVoltMv = pick.voltMv;
                d.finalCurUa = pick.curUa;
                d.finalVoltEst = pick.voltEst;
                d.finalCurEst = pick.curEst;
                return;
            }
            int cs = self.confidence + (self.curEst ? -8 : 0);
            int ct = third.confidence + (third.curEst ? -8 : 0);
            pick = cs >= ct ? self : third;
            d.takenFrom = cs >= ct ? 0 : 1;
        } else if (self != null) {
            pick = self;
            d.takenFrom = 0;
        } else {
            pick = third;
            d.takenFrom = 1;
        }
        if (pick == null) return;
        d.finalPowerMw = pick.powerMw;
        d.finalVoltMv = pick.voltMv;
        d.finalCurUa = pick.curUa;
        d.finalVoltEst = pick.voltEst;
        d.finalCurEst = pick.curEst;
    }

    private static void scoreClamp(Dual d) {
        if (d.finalPowerMw >= 0 && d.finalVoltMv > 0) {
            d.finalCurUa = (int) Math.round(d.finalPowerMw * 1_000_000.0 / d.finalVoltMv);
        }
    }

    private static int pct(int a, int b) {
        double diff = Math.abs(a - b);
        double base = Math.max(25.0, (a + b) / 2.0);
        return (int) Math.round(diff / base * 100);
    }

    /** 给 UI 的一句话结论 */
    public static String summary(Dual d) {
        if (d == null) return "等待双引擎";
        if (!d.hasPower()) return d.title;
        String p = String.format(Locale.US, "%.0f mW", d.finalPowerMw);
        return d.title + " · " + p;
    }
}
