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
                if (fwCur != 0) cachedUa = fwCur;
                int cap = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                // ColorOS 的 CAPACITY 可能长期回报 100，只在状态栏电量缺失时才兜底
                if (cap > 0 && (s.level < 0 || s.scale <= 0)) s.level = cap;
            }
        } catch (Throwable ignored) {
        }
        s.ccUah = cc;
        s.fwCcUah = cc;
        s.curUa = cachedUa;
        // 个别 ROM（如 ColorOS）framework 回报的 voltage 是无效小值，做一次合理性校验
        if (s.voltMv < 1000 || s.voltMv > 60000) s.voltMv = 0;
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
        return s;
    }

    // ------------------------------------------------------------ 后台快速采样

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
