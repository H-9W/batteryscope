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
import com.batteryscope.app.engine.EngineHub;

import java.util.List;

/** 电池读数：框架通道（免激活）为主，激活后叠加 sysfs 明细 */
public class BatteryReader {

    private final Context ctx;
    private final BatteryManager bm;
    /** 上一帧有效电流；1.2.6 起带时效，超时就作废，不再无限期沿用 */
    private int cachedUa = 0;
    private long cachedUaAt = 0;
    private static final long CACHED_UA_TTL = 15000L;

    // ---------------- 1.2.3 常规模式：没有 Root / Shizuku 时的推算
    // 电荷计数器（CHARGE_COUNTER）不需要权限就能读，用它的变化率反推电流；
    // 电压拿不到时按锂电池开路电压曲线 + 充电抬升估算，保证功率不是 0 或瞎编。
    //
    // 1.2.6：窗口从 96 秒拉到 10 分钟。OPPO 这类机型的计数器一格是 5 mAh，
    // 150 mA 的放电要 120 秒才跳一格，96 秒的窗口永远等不到一格变化，
    // 结果就是电流长期一个数不动。窗口拉长后才有足够的差值可用。
    private static final int H_N = 160;
    private static final long PUSH_MIN_GAP = 1500L;
    private static final long[] hCc = new long[H_N];
    private static final long[] hTs = new long[H_N];
    private static int hHead = 0;
    private static int hCount = 0;

    private static synchronized void pushCc(long ts, long cc) {
        if (cc <= 0) return;
        if (hCount > 0) {
            int prev = (hHead - 1 + H_N) % H_N;
            long last = hCc[prev];
            // 计数器大幅回跳（换电池 / 校准 / 跨充电态）时清掉平滑值，避免旧值把新读数拖住
            if (last > 0 && Math.abs(cc - last) > 500000L) emaCurUa = 0;
            // 高频重复读（界面刷新 1 秒一次）不占窗口，否则 10 分钟历史会被挤掉
            if (ts - hTs[prev] < PUSH_MIN_GAP) return;
        }
        hCc[hHead] = cc;
        hTs[hHead] = ts;
        hHead = (hHead + 1) % H_N;
        if (hCount < H_N) hCount++;
    }

    /** 计数器格值（µAh）：相邻样本差的中位数。用它当噪声门槛，比写死的 800 更贴合机型 */
    private static synchronized long stepUah() {
        int n = Math.min(hCount - 1, 40);
        if (n < 4) return 0;
        long[] d = new long[n];
        int k = 0;
        for (int i = 0; i < n; i++) {
            int idx = (hHead - 1 - i + H_N * 2) % H_N;
            int prev = (idx - 1 + H_N) % H_N;
            long v = Math.abs(hCc[idx] - hCc[prev]);
            if (v > 0) d[k++] = v;
        }
        if (k < 4) return 0;
        java.util.Arrays.sort(d, 0, k);
        return d[k / 2];
    }

    /**
     * 用电荷计数器差值反推电流（µA）。
     *
     * <p>1.2.6 改动：旧实现只取「第一个 dt ≥ 10 秒」的样本就 break，窗口实际上只有 10–14 秒，
     * 跨不过 OPPO 的 5 mAh 格值，于是每帧都算不出结果、只能沿用旧缓存 → 电流长期不动。
     * 现在把整个 20 秒–10 分钟的历史都扫一遍，挑<b>差值够一格、且距现在最近</b>的那个样本，
     * 既保证有有效差值，又保证读数尽量新。门槛用计数器实际格值，不再写死。</p>
     */
    private static synchronized int estimateCurrentUa(long now, long cc) {
        if (cc <= 0 || hCount < 2) return 0;
        long step = stepUah();
        long thresh = Math.max(600L, step > 0 ? (long) (step * 0.7) : 600L);
        long bestTs = 0;
        long bestCc = 0;
        long bestDt = Long.MAX_VALUE;
        for (int k = 1; k < hCount; k++) {
            int idx = (hHead - k + H_N * 2) % H_N;
            long dt = now - hTs[idx];
            if (dt < 20000L) continue;            // 太近，量化误差大
            if (dt > 600000L) break;              // 超过 10 分钟，太旧
            long dCc = Math.abs(cc - hCc[idx]);
            if (dCc < thresh) continue;           // 不足一格，没有信息量
            if (dt < bestDt) {                    // 同样有效时，越新越好
                bestDt = dt;
                bestTs = hTs[idx];
                bestCc = hCc[idx];
            }
        }
        if (bestTs <= 0 || bestCc <= 0) return 0;
        long dt = now - bestTs;
        long dCc = Math.abs(cc - bestCc);
        // µAh/s × 3600 = µA；再按 1 mA 取整，避免读数跳字
        double ua = dCc * 3600.0 / dt;
        if (ua < 3000 || ua > 12000000) return 0;
        int raw = (int) Math.round(ua / 1000.0) * 1000;
        // EMA：新值占 50%，旧值留 50%。只有明显翻倍/腰斩才直接切换，避免把真实变化磨平
        if (emaCurUa > 0 && raw > 0) {
            double ratio = (double) raw / emaCurUa;
            emaCurUa = (ratio > 1.8 || ratio < 0.55) ? raw : (int) Math.round(emaCurUa * 0.5 + raw * 0.5);
        } else {
            emaCurUa = raw;
        }
        return emaCurUa;
    }

    private static volatile int emaCurUa = 0;

    /** 无电压时的锂电池开路电压估算（含充电抬升、实测锚点校准、温度补偿），返回 mV */
    private static int estimateVoltMv(double pct, boolean charging) {
        return estimateVoltMv(pct, charging, 0, 0);
    }

    /** 电池内阻（欧姆）。手机电池包 80–150 mΩ 是常见区间，取中间值 */
    private static final double R_OHM = 0.11;

    /**
     * 1.2.6：估算电压不再只跟着整数百分比走。
     *
     * <p>旧实现只有 {@code curveMv(pct)}，1% 之内一个数都不变，常规模式下电压长时间钉死在
     * 同一个值（3.82 V 这种）——用户看到的现象就是「电压一直不动」。</p>
     *
     * <p>真实端电压 = 开路电压 − I·R（放电）/ + I·R（充电）。把电流带进来之后，
     * 电压会随负载连续变化：刷视频、开游戏时低几十毫伏，息屏时回升，曲线才像真的。</p>
     */
    private static int estimateVoltMv(double pct, boolean charging, int tempTenth, int curUa) {
        double ocv = curveMv(pct, charging);
        ocv += voltCalMv;
        if (tempTenth != 0) {
            double c = tempTenth / 10.0;
            // 低温内阻大、端电压偏低；高温偏高。每 10℃ 约 12 mV，限幅 ±30 mV
            double t = Math.max(-30, Math.min(30, (c - 25) * 1.2));
            ocv += t;
        }
        double i = Math.abs(curUa) / 1e6;                 // A
        double drop = i * R_OHM * 1000.0;                 // mV
        if (drop > 260) drop = 260;                       // 再大就不是压降，是读数坏了
        ocv += charging ? drop * 0.6 : -drop;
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

    /**
     * 1.2.6：清空 sysfs 缓存。切换通道（锁定 / 解锁常规模式）时必须调一次，
     * 否则 75 秒内还会拿上一段特权通道的旧值当这一帧的读数，多核验证的 B 路
     * 也会凭空出现一份"来源已不存在"的数据。
     */
    public static void clearSysCache() {
        sysAt = 0;
        sysVoltMv = 0;
        sysCurUa = 0;
        sysTempTenth = 0;
        sysLevelPct = 0;
        sysCcUah = 0;
        sysFullUah = 0;
        sysDesignUah = 0;
        sysCycles = -1;
        sysHealth = null;
        Units.reset();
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
            // 1.3：原样留存系统广播口径，第三方引擎要拿它独立复算，不能吃我们加工过的值
            s.bcastVoltMv = s.voltMv;
            s.bcastTempTenth = s.tempTenth;
        }
        s.charging = s.status == BatteryManager.BATTERY_STATUS_CHARGING
                || s.status == BatteryManager.BATTERY_STATUS_FULL;

        long cc = 0;
        int fwCur = 0;
        boolean fwGotCur = false;
        s.screenOn = isScreenOn();
        // 电压先做合理性校验，判电流单位时要用它算功率合理带
        int voltForCheck = Units.voltPlausible(s.voltMv) ? s.voltMv : 3900;
        try {
            if (bm != null) {
                long c = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
                if (c > 0) cc = c;
                int cur = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                if (cur == Integer.MIN_VALUE || cur == 0) {
                    // 个别 ROM 只实现平均电流属性
                    int avg = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE);
                    if (avg != Integer.MIN_VALUE) cur = avg;
                }
                if (cur != Integer.MIN_VALUE) {
                    s.bcastCurRaw = cur;
                    // 1.2.6：单位交给 Units 双向物理校验。
                    // 1.2.3–1.2.5 的「充电态 + 小于 20000 就当 mA」在待机 8 mA 时会放大成 8 A（≈30 W 假高），
                    // 放电态又完全不换算（-150 mA 当 150 µA = 0.15 mA 假低），两个方向都错。
                    int ua = Units.toMicroAmp("fw", cur, voltForCheck, s.screenOn, s.charging);
                    if (ua != 0) {
                        fwCur = ua;
                        fwGotCur = true;
                    }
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
        // 1.2.6：框架没给电流时，用电荷计数器变化率反推（20 秒–10 分钟窗口，门槛按计数器实际格值）
        if (!fwGotCur && cc > 0) {
            int est = estimateCurrentUa(s.ts, cc);
            if (est != 0) {
                fwCur = est;
                fwGotCur = true;
                s.curEst = true;
            }
        }
        if (fwGotCur) {
            cachedUa = fwCur;
            cachedUaAt = s.ts;
        } else if (cachedUa != 0 && s.ts - cachedUaAt > CACHED_UA_TTL) {
            // 1.2.6：旧实现无条件沿用 cachedUa，某帧拿不到电流就无限期沿用几十轮前的值，
            // 界面表现为「电流一动不动」。超过 15 秒没有新读数就作废，宁可显示「无读数」也不显示假数
            cachedUa = 0;
        }
        s.curUa = cachedUa;
        // 个别 ROM（如 ColorOS）framework 回报的 voltage 是无效小值，做一次合理性校验
        boolean voltReal = Units.voltPlausible(s.voltMv);
        if (!voltReal) s.voltMv = 0;
        // 1.2.5：拿到有效实测电压就顺手校准估算曲线，之后估算会更贴近这台机器的电池
        if (voltReal && s.level > 0) learnVoltCal(s.levelPct(), s.charging, s.voltMv);
        // 1.2.6：电压拿不到时按电量 + 充电状态 + 负载压降估算，
        // 不再是「只随整数百分比变」的死值，会随电流连续起伏
        if (s.voltMv == 0 && s.level > 0) {
            s.voltMv = estimateVoltMv(s.levelPct(), s.charging, s.tempTenth, s.curUa);
            s.voltEst = true;
        }

        // 极少数机型 framework 电流恒为 0，用电压与容量做兜底估算
        s.fwVoltMv = s.voltMv;
        s.fwCurUa = fwCur;                 // 0 表示本帧框架没有给出可用电流
        s.fwPowerMw = mw(s.fwVoltMv, s.fwCurUa);
        s.powerMw = s.fwPowerMw;

        s.topPkg = topPackage();

        // 实时流在跑：直接用 5Hz 的最新读数，比 75 秒缓存准得多，也不用起进程
        // 1.2.6：锁定常规模式后不能再吃这条流的数。以前锁定只改了 Shell.mode，
        // 已经跑起来的 su / Shizuku 会话还在供货，界面照样显示「Shizuku 通道的数据」，
        // 多核验证还会拿它当 B 路，等于在常规模式里混进了特权数据。
        boolean liveVolt = false, liveCur = false;
        if (Shell.active() && LiveStream.alive()) {
            int lv = LiveStream.lastVoltMv();
            int lc = LiveStream.lastCurUa();
            long lcc = LiveStream.lastCcUah();
            int lt = LiveStream.lastTempTenth();
            if (Units.voltPlausible(lv)) {
                s.voltMv = lv;
                s.sysVoltMv = lv;
                sysVoltMv = lv;
                liveVolt = true;
                s.voltEst = false;                // 拿到真实电压了，别再标「≈」
            }
            if (lc != 0) {
                s.curUa = lc;
                s.sysCurUa = lc;
                sysCurUa = lc;
                liveCur = true;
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
            s.powerMw = mw(s.voltMv, s.curUa);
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
        // 1.2.6：实时流已经给了这一帧的新值，缓存就不许再覆盖回去 —— 旧实现会无条件把
        // 刚拿到的新电流换回 75 秒前的旧值，表现同样是「数值不动」。
        if (Shell.mode() != Shell.Mode.NONE && System.currentTimeMillis() - sysAt < 75 * 1000L) {
            if (sysVoltMv > 0) {
                s.sysVoltMv = sysVoltMv;
                if (!liveVolt) {
                    s.voltMv = sysVoltMv;
                    s.voltEst = false;
                }
            }
            if (sysCurUa != 0) {
                s.sysCurUa = sysCurUa;
                // 1.2.6：充电时优先用系统节点的电流。实测有些 ROM（OPPO/ColorOS 类）在充电态下
                // 让框架 CURRENT_NOW 报的是「输入侧电流」，比真正进电池的电流大一个量级
                // （97% 涓流时框架报 400 mA，节点是 14 mA）。主界面显示电池侧才说得过去。
                if (!liveCur || s.charging) s.curUa = sysCurUa;
            }
            s.sysPowerMw = mw(s.sysVoltMv, s.sysCurUa);
            if (sysTempTenth > 0) s.tempTenth = sysTempTenth;
            if (sysCcUah > 0) s.ccUah = sysCcUah;
            if (sysFullUah > 0) s.fullUah = sysFullUah;
            if (sysDesignUah > 0) s.designUah = sysDesignUah;
            if (sysCycles >= 0) s.cycles = sysCycles;
            if (sysLevelPct > 0 && s.level <= 0) s.level = sysLevelPct;
            if (sysHealth != null) s.sysHealth = sysHealth;
            s.powerMw = mw(s.voltMv, s.curUa);
        }

        // 1.2.6：以前这里只认 Root，Shizuku 模式永远拿不到系统节点，多核验证的 B 路只能空着标
        // 「节点未取到」。Shizuku 同样能读 sysfs（只读白名单已放行），这里一并放开。
        // 另外实时流没跑时，B 路的数值只能靠一次 cat 拿回来；服务每 5 分钟才深读一次，
        // 中间 4 分多钟 B 会一直是空的。这里补一条 20 秒的自限流刷新，既不频繁起进程，
        // 也不让 B 路长时间缺席。
        boolean wantSys = deep || (System.currentTimeMillis() - sysAt > 20000L);
        if (wantSys && Shell.active() && !LiveStream.alive()) {
            Shell.SysData sd = Shell.readSysfs();
            if (sd.ok) {
                if (sd.voltMv > 0) {
                    s.voltMv = sd.voltMv;
                    s.voltEst = false;
                }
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
                s.powerMw = mw(s.voltMv, s.curUa);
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
            }
        }
        // 1.2.6：功率统一在最后一处算，且只认本帧最终的电压和电流。
        // 之前各分支各算一遍，估算出新电压后功率还挂在旧值上，读数就「不动」了。
        s.powerMw = mw(s.voltMv, s.curUa);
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
                        // 1.3.5：第三方引擎的电荷窗口靠这里喂，否则只有界面刷新时才采样，
                        // 页面一关窗口就永远铺不满（一直「等待电荷窗口」）
                        try {
                            EngineHub.feed(s);
                        } catch (Throwable ignored) {
                        }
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
