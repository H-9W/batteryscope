package com.batteryscope.app.data;

/**
 * 充电会话跟踪（1.1）。
 *
 * 判断依据是「电源是否插着」：插上开始记一次，拔掉结束一次。
 * 期间累计充入电量，优先用系统电荷计数器（charge_counter）的差值，
 * 读不到该节点的机器退化为电流积分；功率峰值/均值、温度区间也一并记下。
 *
 * 会话落库不靠内存：每 15 秒写一次半成品行，服务被杀 / 手机重启后再启动时
 * 会接着补完同一条记录（超过 10 小时则截断，避免"插着电放一整天"被算成一次充电）。
 */
public final class ChargeTracker {

    /** 单次会话上限：10 小时 */
    private static final long MAX_SESSION = 10L * 3600 * 1000;
    /** 半成品落库间隔 */
    private static final long SAVE_GAP = 15000L;
    /** 峰值上限：超过 150 W 的读数在手机上不可能是真的 */
    private static final double PEAK_CAP = 150000;

    private long id = -1;
    private long start;
    private long lastTs;
    private long lastSave;
    private long ccStart;
    private double pctStart;
    private double tempMax;
    private double tempMin;
    private double sumWdt;      // W·ms
    private long dtSum;         // ms
    private double peakMw;
    private double mahCc;       // 电荷计数器差值
    private double mahInt;      // 电流积分
    /** 窗口平均电压（mV）：用来判断这一路电源实际给了多少伏，同一次会话里按时间加权 */
    private double voltSum;
    private long voltDt;
    /** 最近 7 帧功率，峰值取它们的中位数：真实的充电功率是平的，单帧毛刺不该成为"峰值" */
    private final double[] recentMw = new double[7];
    private int recentIdx;

    private static double temp(Snap s) {
        return s.tempTenth / 10.0;
    }

    public synchronized void onSample(Repo repo, Snap s) {
        long now = s.ts > 0 ? s.ts : System.currentTimeMillis();

        if (!s.plugged) {
            if (id > 0) close(repo, now, s);
            return;
        }

        if (id <= 0) {
            Repo.ChargeRec open = repo.openCharge();
            if (open != null && now - open.start < MAX_SESSION) {
                // 服务重启：接着写原来那条，不把一次充电拆成两段
                id = open.id;
                start = open.start;
                pctStart = open.pctStart;
                tempMax = Math.max(open.tempMax, temp(s));
                tempMin = open.tempMin > 0 ? Math.min(open.tempMin, temp(s)) : temp(s);
                double resumedLimit = Repo.peakLimit(open.avgMw);
                peakMw = (open.peakMw < 0 || open.peakMw > resumedLimit) ? 0 : open.peakMw;
                mahCc = open.mah;
                ccStart = s.ccUah;
                lastTs = now;
                lastSave = now;
                return;
            }
            if (open != null) close(repo, open.end > open.start ? open.end : now, s);
            id = repo.chargeBegin(now, s.levelPct(), temp(s), s.plug);
            start = now;
            lastTs = now;
            lastSave = 0;
            pctStart = s.levelPct();
            tempMax = temp(s);
            tempMin = temp(s);
            sumWdt = 0;
            dtSum = 0;
            peakMw = 0;
            mahCc = 0;
            mahInt = 0;
            voltSum = 0;
            voltDt = 0;
            recentIdx = 0;
            for (int i = 0; i < recentMw.length; i++) recentMw[i] = 0;
            ccStart = s.ccUah;
            return;
        }

        long dt = now - lastTs;
        if (dt > 0 && dt <= 10 * 60 * 1000L) {
            double w = Math.abs(s.watt());
            if (w > 0 && w < 150) {
                sumWdt += w * dt;
                dtSum += dt;
                updatePeak(w * 1000);
            }
            double ma = Math.abs(s.curUa) / 1000.0;
            if (ma > 0 && ma < 20000) mahInt += ma * dt / 3600000.0;
            if (s.voltMv > 1000) {
                voltSum += s.voltMv * (double) dt;
                voltDt += dt;
            }
        }
        lastTs = now;

        double t = temp(s);
        if (t > 0) {
            if (t > tempMax) tempMax = t;
            if (tempMin <= 0 || t < tempMin) tempMin = t;
        }
        if (ccStart > 0 && s.ccUah > 0) {
            double d = (s.ccUah - ccStart) / 1000.0;
            if (d > 0 && d < 50000) mahCc = d;
        }

        if (now - lastSave >= SAVE_GAP || s.levelPct() >= 100) {
            save(repo, now, s);
            lastSave = now;
        }
        if (now - start > MAX_SESSION) close(repo, now, s);
    }

    /** 服务结束前把半成品写盘，下次启动接着算 */
    public synchronized void flush(Repo repo, Snap last) {
        if (id <= 0 || last == null) return;
        save(repo, System.currentTimeMillis(), last);
    }

    private double mah() {
        return Math.max(mahCc, mahInt);
    }

    /** 只有"最近 7 帧的中位数"才算峰值：系统偶发一两帧电流毛刺不会把峰值抬到几十瓦 */
    private void updatePeak(double mw) {
        recentMw[recentIdx % recentMw.length] = mw;
        recentIdx++;
        double[] buf = new double[recentMw.length];
        int n = 0;
        for (double v : recentMw) {
            if (v > 0) buf[n++] = v;
        }
        if (n < 3) return;
        java.util.Arrays.sort(buf, 0, n);
        double median = buf[n / 2];
        if (median > peakMw && median < PEAK_CAP) peakMw = median;
    }

    private double avgMw() {
        return dtSum > 0 ? sumWdt / dtSum * 1000.0 : 0;
    }

    /** 峰值写入前统一过一遍门槛：超过 30 W 又远高于本次均值的一律按没测到 */
    private double peakForSave() {
        double lim = Repo.peakLimit(avgMw());
        return peakMw > lim ? 0 : peakMw;
    }

    private void save(Repo repo, long now, Snap s) {
        repo.chargeUpdate(id, now, s.levelPct(), mah(), peakForSave(), avgMw(),
                tempMax, tempMin <= 0 ? temp(s) : tempMin, avgVoltMv(), false);
    }

    private void close(Repo repo, long now, Snap s) {
        if (id <= 0) return;
        repo.chargeUpdate(id, now, s.levelPct(), mah(), peakForSave(), avgMw(),
                tempMax, tempMin <= 0 ? temp(s) : tempMin, avgVoltMv(), true);
        id = -1;
    }

    /** 时间加权的窗口电压（mV），没采到返回 0 */
    private double avgVoltMv() {
        return voltDt > 0 ? voltSum / voltDt : 0;
    }

    public synchronized boolean active() {
        return id > 0;
    }

    public synchronized long startedAt() {
        return id > 0 ? start : 0;
    }
}
