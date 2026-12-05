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
            s.tech = it.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY);
        }
        s.charging = s.status == BatteryManager.BATTERY_STATUS_CHARGING
                || s.status == BatteryManager.BATTERY_STATUS_FULL
                || s.plugged;

        long cc = 0;
        int v = 0;
        try {
            if (bm != null) {
                long c = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
                if (c > 0) cc = c;
                int cur = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                if (cur != Integer.MIN_VALUE) {
                    cachedUa = cur;
                }
                int cap = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                if (cap > 0) s.level = cap;
            }
        } catch (Throwable ignored) {
        }
        s.ccUah = cc;
        s.curUa = cachedUa;
        // 个别 ROM（如 ColorOS）framework 回报的 voltage 是无效小值，做一次合理性校验
        if (s.voltMv < 1000 || s.voltMv > 60000) s.voltMv = 0;
        cachedVolt = s.voltMv;

        // 极少数机型 framework 电流恒为 0，用电压与容量做兜底估算
        double vv = s.voltMv / 1000.0;
        s.powerMw = s.curUa == 0 ? 0 : (int) Math.round(vv * Math.abs(s.curUa) / 1000.0);

        s.screenOn = isScreenOn();
        s.topPkg = topPackage();

        // 复用最近一次 sysfs 读数（15 分钟内有效）
        if (Shell.mode() == Shell.Mode.ROOT && System.currentTimeMillis() - sysAt < 15 * 60 * 1000L) {
            if (sysVoltMv > 0) s.voltMv = sysVoltMv;
            if (sysCurUa != 0 || s.curUa == 0) s.curUa = sysCurUa;
            if (sysTempTenth > 0) s.tempTenth = sysTempTenth;
            if (sysCcUah > 0) s.ccUah = sysCcUah;
            if (sysFullUah > 0) s.fullUah = sysFullUah;
            if (sysDesignUah > 0) s.designUah = sysDesignUah;
            if (sysCycles >= 0) s.cycles = sysCycles;
            if (sysLevelPct > 0) s.level = sysLevelPct;
            if (sysHealth != null) s.sysHealth = sysHealth;
            s.powerMw = (int) Math.round((s.voltMv / 1000.0) * Math.abs(s.curUa) / 1000.0);
        }

        // 激活状态下补充 sysfs 明细（健康度 / 设计容量 / 循环次数）
        if (deep && Shell.mode() == Shell.Mode.ROOT) {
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
                if (sd.capacity > 0) s.level = sd.capacity;
                s.powerMw = (int) Math.round((s.voltMv / 1000.0) * Math.abs(s.curUa) / 1000.0);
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
