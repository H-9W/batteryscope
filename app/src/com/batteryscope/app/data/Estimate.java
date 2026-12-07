package com.batteryscope.app.data;

import com.batteryscope.app.core.LiveStream;

/**
 * 1.3.4：预计时间的唯一口径。
 *
 * <p>1.3.3 之前这套算法在三个地方各写了一遍（首页表盘、通知栏、今日损耗卡），
 * 通知栏那份还直接用了瞬时电流 —— 这台机型瞬时电流正负来回跳，
 * 同一时刻表盘写「2 小时」、通知栏可能写「11 小时」。抽成一处后，
 * 三个地方都调这里，误差不会再互相打架。</p>
 *
 * <ul>
 *   <li>电流优先取实时流最近 60 秒的绝对值均值，没有流时退回瞬时值的绝对值；</li>
 *   <li>充电：满充容量 − 库仑计数；读不到满充容量就用「库仑计数 ÷ 当前百分比」反推；</li>
 *   <li>放电：库仑计数 ÷ 电流；</li>
 *   <li>算不出来（电流太小、读不到计数器、结果超过 30 / 200 小时）一律返回 -1，由调用方决定怎么说。</li>
 * </ul>
 */
public final class Estimate {

    /** 电流小于这个值就不算什么时间了：0.5 mA 下算出来是几万小时 */
    private static final double MIN_UA = 500.0;

    private Estimate() {
    }

    /** 参与推算的电流（µA，取绝对值）。60 秒均值优先，避免瞬时抖动把 ETA 拉成天文数字 */
    public static double curUa(Snap s) {
        double live = LiveStream.avgAbsCurUa(60000L);
        if (live > 0) return live;
        return Math.abs(s.curUa);
    }

    /** 还要多久充满，毫秒；-1 = 算不出来；0 = 已经满了 */
    public static long chargeMs(Snap s) {
        if (s.status == android.os.BatteryManager.BATTERY_STATUS_FULL) return 0;
        int pct = (int) Math.round(s.levelPct());
        if (pct >= 100) return 0;
        double full = s.fullUah;
        // 有些 ROM 读不到 charge_full / charge_full_design，用「当前库仑 ÷ 当前百分比」反推，
        // 否则满充容量兜底成 0，剩余时间永远是 0
        if (full <= 0 && s.ccUah > 0 && pct >= 5) full = s.ccUah * 100.0 / pct;
        if (full <= 0 || s.ccUah <= 0) return -1;
        double rest = full - s.ccUah;
        if (rest < 1) return -1;
        double iua = curUa(s);
        if (iua < MIN_UA) return -1;
        long ms = (long) (rest / iua * 3600_000L);
        // 充电末端是涓流，估算会飘到几十小时，超过 30 小时就不值得显示
        if (ms > 30L * 3600_000L) return -1;
        return Math.max(60_000L, ms);
    }

    /** 还能用多久，毫秒；-1 = 算不出来 */
    public static long dischargeMs(Snap s) {
        if (s.ccUah <= 0) return -1;
        double iua = curUa(s);
        if (iua < MIN_UA) return -1;
        long ms = (long) (s.ccUah / iua * 3600_000L);
        if (ms <= 0 || ms > 200L * 3600_000L) return -1;
        return Math.max(60_000L, ms);
    }
}
