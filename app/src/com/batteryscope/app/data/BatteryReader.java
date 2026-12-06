package com.batteryscope.app.data;

import android.app.ActivityManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;

import com.batteryscope.app.core.LiveStream;
import com.batteryscope.app.core.Shell;

import java.util.List;

/** 电池读数：框架通道（免激活）为主，激活后叠加 sysfs 明细 */
public class BatteryReader {

    private final Context ctx;
    private final BatteryManager bm;
    private int cachedUa = 0;
    private int cachedVolt = 0;

    // ---------------- 1.2.3 常规模式：没有 Root / Shizuku 时的推算
    // 电荷计数器（CHARGE_COUNTER）不需要权限就能读，用它的变化率反推电流；
    // 电压拿不到时按锂电池开路电压曲线 + 充电抬升估算，保证功率不是 0 或瞎编。
    private static final int H_N = 24;
    private static final long[] hCc = new long[H_N];
    private static final long[] hTs = new long[H_N];
    private static int hHead = 0;
    private static int hCount = 0;

    private static synchronized void pushCc(long ts, long cc) {
        if (cc <= 0) return;
        // 计数器大幅回跳（换电池 / 校准 / 跨充电态）时清掉平滑值，避免旧值把新读数拖住
        if (hCount > 0) {
            long last = hCc[(hHead - 1 + H_N) % H_N];
            if (last > 0 && Math.abs(cc - last) > 500000L) emaCurUa = 0;
        }
        hCc[hHead] = cc;
        hTs[hHead] = ts;
        hHead = (hHead + 1) % H_N;
        if (hCount < H_N) hCount++;
    }

    /**
     * 用 15–90 秒前的电荷计数器差值算电流（µA）；样本不足或跨充电状态跳变时返回 0。
     * 1.2.5：门槛从 700 提到 800 µAh、窗口下限 8→10 秒（OPPO 的计数器是大粒度跳变，太小会被量化噪声带跑）；
     * 结果再走一次 EMA，避免排行里同一应用每 4 秒跳一个数。
     */
    private static synchronized int estimateCurrentUa(long now, long cc) {
        if (cc <= 0 || hCount < 2) return 0;
        long bestCc = 0;
        long bestTs = 0;
        for (int k = 1; k <= hCount; k++) {
            int idx = (hHead - k + H_N * 2) % H_N;
            long dt = now - hTs[idx];
            if (dt < 10000L) continue;          // 太近，量化误差大
            if (dt > 100000L) break;            // 太旧，窗口过长
            bestCc = hCc[idx];
            bestTs = hTs[idx];
            break;
        }
        if (bestTs <= 0 || bestCc <= 0) return 0;
        long dt = now - bestTs;
        long dCc = Math.abs(cc - bestCc);
        if (dCc < 800) return 0;                // 变化太小，多半是量化噪声
        // µAh/s × 3600 = µA；再按 1 mA 取整，避免读数跳字
        double ua = dCc * 3600.0 / dt;
        if (ua < 3000 || ua > 12000000) return 0;
        int raw = (int) Math.round(ua / 1000.0) * 1000;
        // EMA：新值占 45%，旧值留 55%。只有明显翻倍/腰斩才直接切换，避免把真实变化磨平
        if (emaCurUa > 0 && raw > 0) {
            double ratio = (double) raw / emaCurUa;
            emaCurUa = (ratio > 2.0 || ratio < 0.5) ? raw : (int) Math.round(emaCurUa * 0.55 + raw * 0.45);
        } else {
            emaCurUa = raw;
        }
        return emaCurUa;
    }

    private static volatile int emaCurUa = 0;

    /** 无电压时的锂电池开路电压估算（含充电抬升、实测锚点校准、温度补偿），返回 mV */
    private static int estimateVoltMv(double pct, boolean charging) {
        return estimateVoltMv(pct, charging, 0);
    }

    /**
     * 1.2.5：估算电压不再是死曲线。
     * 只要曾经读到过一次有效实测电压，就用它和曲线的差做锚点校准（限幅 ±120 mV），
     * 同一台机器的电池特性、老化程度会自动被吸收进来；再叠加温度补偿。
     */
    private static int estimateVoltMv(double pct, boolean charging, int tempTenth) {
        double ocv = curveMv(pct, charging);
        ocv += voltCalMv;
        if (tempTenth != 0) {
            double c = tempTenth / 10.0;
            // 低温内阻大、端电压偏低；高温偏高。每 10℃ 约 12 mV，限幅 ±30 mV
            double t = Math.max(-30, Math.min(30, (c - 25) * 1.2));
            ocv += t;
        }
        return (int) Math.round(Math.max(3200, Math.min(4400, ocv)));
    }

    private static double curveMv(double pct, boolean charging) {
        double p = Math.max(0, Math.min(100, pct));
        double ocv;
        if (p >= 90) ocv = 4.10 + 0.10 * (p - 90) / 10;
        else if (p >= 70) ocv = 3.94 + 0.16 * (p - 70) / 20;
        else if (p >= 50) ocv = 3.82 + 0.12 * (p - 50) / 20;
        else if (p >= 30) ocv = 3.71 + 0.11 * (p - 30) / 20;
        else if (p >= 10) ocv = 3.55 + 0.16 * (p - 10) / 20;
        else ocv = 3.35 + 0.20 * p / 10;
        if (charging) ocv += 0.12;
        return ocv * 1000.0;
    }

    /** 实测电压相对曲线的偏移（mV），只在拿到有效实测值时更新，限幅防止被坏读数带跑 */
    private static volatile double voltCalMv = 0;

    private static synchronized void learnVoltCal(double pct, boolean charging, int realMv) {
        if (realMv < 3000 || realMv > 4500) return;
        double expect = curveMv(pct, charging);
        double diff = realMv - expect;
        if (Math.abs(diff) > 200) return;                 // 差分太大，多半是瞬时压降，不学
        voltCalMv = Math.max(-120, Math.min(120, voltCalMv * 0.9 + diff * 0.1));
    }

    // sysfs（Root 通道）读到的值缓存，供高频的浅读复用，避免每次拉起 su
    private static volatile int sysVoltMv, sysCurUa, sysTempTenth, sysLevelPct;
    private static volatile long sysCcUah, sysFullUah, sysDesignUah;
    private static volatile int sysCycles = -1;
    private static volatile long sysAt = 0;
    private static volatile String sysHealth;

    public BatteryReader(Context c) {
        this.ctx = c.getApplicationContext();
        this.bm = (BatteryManager) ctx.getSystemService(Context.BATTERY_SERVICE);
    }

    public Snap read() {
        return read(false);
    }

    /** deep=true 时额外读取 sysfs（需激活，耗时较高，仅服务内低频使用） */
    public Snap read(boolean deep) {
        Snap s = new Snap();
        s.ts = System.currentTimeMillis();

        Intent it = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (it != null) {
            s.level = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            s.scale = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            if (s.scale <= 0) s.scale = 100;
            s.status = it.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
            s.health = it.getIntExtra(BatteryManager.EXTRA_HEALTH, 0);
            s.voltMv = it.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
            s.tempTenth = it.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
            s.plugged = it.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            s.plug = it.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            s.tech = it.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY);
        }
        s.charging = s.status == BatteryManager.BATTERY_STATUS_CHARGING
                || s.status == BatteryManager.BATTERY_STATUS_FULL;

        long cc = 0;
        int v = 0;
        int fwCur = 0;
        try {
            if (bm != null) {
                long c = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
                if (c > 0) cc = c;
                int cur = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                if (cur != Integer.MIN_VALUE && cur != 0) {
                    fwCur = cur;
                } else {
                    // 个别 ROM 只实现平均电流属性
                    int avg = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE);
                    if (avg != Integer.MIN_VALUE && avg != 0) fwCur = avg;
                }
                if (fwCur != 0) {
                    // 1.2.3：个别 ROM（实测 ColorOS）把 framework 电流按 mA 上报，91% 充电时只给 210，
                    // 直接当 µA 会得到 0.2 mA → 1 mW 这种不可能的值。充电态下小于 20 mA 一律按 mA 解释。
                    if (s.charging && Math.abs(fwCur) < 20000) fwCur *= 1000;
                    cachedUa = fwCur;
                }
                int cap = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                // ColorOS 的 CAPACITY 可能长期回报 100，只在状态栏电量缺失时才兜底
                if (cap > 0 && (s.level < 0 || s.scale <= 0)) s.level = cap;
            }
        } catch (Throwable ignored) {
        }
        s.ccUah = cc;
        s.fwCcUah = cc;
        pushCc(s.ts, cc);
        // 1.2.3 常规模式：框架电流恒为 0 时，用电荷计数器变化率反推（15–90 秒窗口）
        if (fwCur == 0 && cc > 0) {
            int est = estimateCurrentUa(s.ts, cc);
            if (est != 0) {
                fwCur = est;
                s.curEst = true;
                cachedUa = est;
            }
        }
        s.curUa = cachedUa;
        // 个别 ROM（如 ColorOS）framework 回报的 voltage 是无效小值，做一次合理性校验
        boolean voltReal = s.voltMv >= 1000 && s.voltMv <= 60000;
        if (!voltReal) s.voltMv = 0;
        // 1.2.5：拿到有效实测电压就顺手校准估算曲线，之后估算会更贴近这台机器的电池
        if (voltReal && s.level > 0) learnVoltCal(s.levelPct(), s.charging, s.voltMv);
        // 1.2.3：电压拿不到时按电量与充电状态估算，避免功率被 0 卡死
        if (s.voltMv == 0 && s.level > 0) {
            s.voltMv = estimateVoltMv(s.levelPct(), s.charging, s.tempTenth);
            s.voltEst = true;
        }
        cachedVolt = s.voltMv;

        // 极少数机型 framework 电流恒为 0，用电压与容量做兜底估算
        s.fwVoltMv = s.voltMv;
        s.fwCurUa = fwCur;                 // 0 表示本帧框架没有给出可用电流
        s.fwPowerMw = mw(s.fwVoltMv, s.fwCurUa);
        s.powerMw = s.fwPowerMw;

        s.screenOn = isScreenOn();
        s.topPkg = topPackage();

        // 实时流在跑：直接用 5Hz 的最新读数，比 75 秒缓存准得多，也不用起进程
        if (LiveStream.alive()) {
            int lv = LiveStream.lastVoltMv();
            int lc = LiveStream.lastCurUa();
            long lcc = LiveStream.lastCcUah();
            int lt = LiveStream.lastTempTenth();
            if (lv > 0) {
                s.voltMv = lv;
                s.sysVoltMv = lv;
                sysVoltMv = lv;
            }
            if (lc != 0) {
                s.curUa = lc;
                s.sysCurUa = lc;
                sysCurUa = lc;
            }
            if (lcc > 0) {
                s.ccUah = lcc;
                sysCcUah = lcc;
            }
            if (lt > 0) {
                s.tempTenth = lt;
                sysTempTenth = lt;
            }
            s.sysPowerMw = mw(s.sysVoltMv, s.sysCurUa);
            s.powerMw = s.sysPowerMw > 0 ? s.sysPowerMw : mw(s.voltMv, s.curUa);
            sysAt = System.currentTimeMillis();
        }

        // 慢变量（满充容量 / 设计容量 / 循环）用 10 分钟缓存，UI 线程直接取不阻塞
        Shell.SysData det = Shell.peekSysfsDetail();
        if (det != null) {
            if (det.fullUah > 0) s.fullUah = det.fullUah;
            if (det.designUah > 0) s.designUah = det.designUah;
            if (det.cycles >= 0) s.cycles = det.cycles;
        }

        // 复用最近一次 sysfs 读数（75 秒内有效；服务每 5 分钟会深度刷新一次）
        if (Shell.mode() == Shell.Mode.ROOT && System.currentTimeMillis() - sysAt < 75 * 1000L) {
            s.sysVoltMv = sysVoltMv;
            s.sysCurUa = sysCurUa;
            s.sysPowerMw = mw(s.sysVoltMv, s.sysCurUa);
            if (sysVoltMv > 0) s.voltMv = sysVoltMv;
            if (sysCurUa != 0 || s.curUa == 0) s.curUa = sysCurUa;
            if (sysTempTenth > 0) s.tempTenth = sysTempTenth;
            if (sysCcUah > 0) s.ccUah = sysCcUah;
            if (sysFullUah > 0) s.fullUah = sysFullUah;
            if (sysDesignUah > 0) s.designUah = sysDesignUah;
            if (sysCycles >= 0) s.cycles = sysCycles;
            if (sysLevelPct > 0 && s.level <= 0) s.level = sysLevelPct;
            if (sysHealth != null) s.sysHealth = sysHealth;
            s.powerMw = s.sysPowerMw > 0 ? s.sysPowerMw : mw(s.voltMv, s.curUa);
        }

        // 激活状态下补充 sysfs 明细（健康度 / 设计容量 / 循环次数）
        if (deep && Shell.mode() == Shell.Mode.ROOT && !LiveStream.alive()) {
            Shell.SysData sd = Shell.readSysfs();
            if (sd.ok) {
                if (sd.voltMv > 0) s.voltMv = sd.voltMv;
                if (sd.curUa != 0 || s.curUa == 0) s.curUa = sd.curUa;
                if (sd.tempTenth > 0) s.tempTenth = sd.tempTenth;
                if (sd.ccUah > 0) s.ccUah = sd.ccUah;
                s.fullUah = sd.fullUah;
                s.designUah = sd.designUah;
                s.cycles = sd.cycles;
                s.sysHealth = sd.health;
                s.sysVoltMv = sd.voltMv;
                s.sysCurUa = sd.curUa;
                s.sysPowerMw = mw(s.sysVoltMv, s.sysCurUa);
                if (sd.capacity > 0 && s.level <= 0) s.level = sd.capacity;
                s.powerMw = s.sysPowerMw > 0 ? s.sysPowerMw : mw(s.voltMv, s.curUa);
                sysVoltMv = sd.voltMv;
                sysCurUa = sd.curUa;
                sysTempTenth = sd.tempTenth;
                sysCcUah = sd.ccUah;
                sysFullUah = sd.fullUah;
                sysDesignUah = sd.designUah;
                sysCycles = sd.cycles;
                sysLevelPct = sd.capacity;
                sysHealth = sd.health;
                sysAt = System.currentTimeMillis();
            }
        }
        // 1.2.3：根通道/系统仓都可能晚到一步，最后再用最终 cc 补一次电流估算
        if (s.curUa == 0 && s.ccUah > 0) {
            pushCc(s.ts, s.ccUah);
            int est = estimateCurrentUa(s.ts, s.ccUah);
            if (est != 0) {
                s.curUa = est;
                s.curEst = true;
                if (s.voltMv > 0) s.powerMw = mw(s.voltMv, est);
            }
        }
        return s;
    }

    private static volatile Snap fastSnap;
    private static volatile long fastAt;
    private static Thread fastThread;

    /**
     * 启动常驻采样线程：每 4 秒在后台做一次深度读取（含 sysfs），把快照放进静态缓存。
     * 界面线程只读缓存，不再在 UI 线程里拉起 su，切页与滚动不会因为等待 IO 掉帧。
     */
    public static synchronized void startFastSampler(Context c) {
        if (fastThread != null && fastThread.isAlive()) return;
        final Context app = c.getApplicationContext();
        fastThread = new Thread(new Runnable() {
            @Override
            public void run() {
                BatteryReader r = new BatteryReader(app);
                long lastDetail = 0;
                while (true) {
                    try {
                        Snap s = r.read(Shell.active());
                        fastSnap = s;
                        fastAt = System.currentTimeMillis();
                        // 每 10 分钟在后台把健康度/设计容量这类慢变量刷新一次（缓存供 UI 直读）
                        if (Shell.active() && System.currentTimeMillis() - lastDetail > 600000L) {
                            lastDetail = System.currentTimeMillis();
                            Shell.readSysfsDetail();
                        }
                    } catch (Throwable ignored) {
                    }
                    try {
                        Thread.sleep(4000L);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        }, "bs-fast-sample");
        fastThread.setDaemon(true);
        fastThread.start();
    }

    /** 取最近一次后台快照；超过 maxAgeMs 未更新则返回 null */
    public static Snap latest(long maxAgeMs) {
        Snap s = fastSnap;
        if (s == null) return null;
        if (System.currentTimeMillis() - fastAt > maxAgeMs) return null;
        return s;
    }

    /** 电压 mV × 电流 µA → 功率 mW（取绝对值） */
    private static int mw(int voltMv, int curUa) {
        if (voltMv <= 0 || curUa == 0) return 0;
        double v = voltMv / 1000.0;
        double i = Math.abs(curUa) / 1000.0;   // µA → mA
        return (int) Math.round(v * i);
    }

    private boolean isScreenOn() {
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isInteractive();
        } catch (Throwable t) {
            return true;
        }
    }

    private static volatile String cachedTopPkg;
    private static volatile long cachedTopAt = 0;

    @SuppressWarnings("deprecation")
    private String topPackage() {
        long now0 = System.currentTimeMillis();
        if (now0 - cachedTopAt < 10000L) return cachedTopPkg;
        String best = null;
        try {
            UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm != null) {
                long now = System.currentTimeMillis();
                List<UsageStats> list = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 1000L * 60 * 60 * 12, now);
                long bestTs = 0;
                if (list != null) {
                    for (UsageStats u : list) {
                        if (u.getLastTimeUsed() > bestTs) {
                            bestTs = u.getLastTimeUsed();
                            best = u.getPackageName();
                        }
                    }
                }
                if (best != null && now - bestTs > 1000L * 60 * 30) best = null;
            }
        } catch (Throwable ignored) {
        }
        cachedTopPkg = best;
        cachedTopAt = now0;
        return best;
    }

    public static boolean hasUsageAccess(Context c) {
        try {
            android.app.AppOpsManager aom = (android.app.AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            int mode = aom.unsafeCheckOpNoThrow("android:get_usage_stats",
                    android.os.Process.myUid(), c.getPackageName());
            return mode == android.app.AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) {
            return Build.VERSION.SDK_INT < 21;
        }
    }

    public static boolean isSystemBatteryService(ActivityManager am) {
        return am != null;
    }
}
