package com.batteryscope.app.core;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

import com.batteryscope.app.Ui;
import com.batteryscope.app.data.Units;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * 实时数据流（1.0.3）。
 *
 * 之前每取一次 sysfs 都要重新拉起一次 su，代价 80~150ms，只能 4~60 秒读一次，
 * 于是图表呈现成"每秒跳一下"的阶梯。这里改成**一条常驻进程**在系统侧跑 while 循环，
 * 每 ~190ms 把电流 / 电压 / 温度 / 电荷计数器打到 stdout，客户端逐行解析：
 *   - Root 通道：su -c '<循环脚本>'
 *   - Shizuku 通道：IShizukuService.newProcess() 起的远程进程（不再每次 binder dump）
 *   - 未激活：退化为框架电池属性 5Hz 采样，界面仍有实时波形
 *
 * 环形缓冲保存最近 ~3 分钟，供实时波形、ETA 估算与验证面板共享，线程安全。
 */
public final class LiveStream {

    /** 环形缓冲容量（5Hz × 204 秒） */
    public static final int CAP = 1024;
    /** 采样间隔（毫秒），约 5Hz */
    private static final long SPAN_MS = 190L;

    private static final Object LOCK = new Object();
    private static final long[] ts = new long[CAP];
    private static final int[] cur = new int[CAP];
    private static final int[] volt = new int[CAP];
    private static final int[] temp = new int[CAP];
    private static final long[] cc = new long[CAP];
    private static final float[] pw = new float[CAP];
    private static int head = 0;
    private static int size = 0;

    private static volatile boolean alive = false;
    private static volatile Thread worker;
    private static volatile Thread fillThread;
    private static volatile Process curProc;
    private static volatile int refs = 0;
    private static volatile Context appCtx;
    private static volatile Runnable onSample;
    private static volatile boolean privileged = false;
    /** 1.3.5：这一帧的电压是按电量估出来的（框架广播给的电压不可用），界面要标「≈」 */
    private static volatile boolean voltEstimated = false;
    /** 1.1.3：前台服务常驻持有。界面切页 / 退到后台只减引用，不销毁常驻进程 */
    private static volatile boolean pinned = false;

    private LiveStream() {
    }

    // ---------------------------------------------------------------- 订阅

    /** 界面需要实时流时调用（引用计数，多次 acquire 只起一个线程） */
    public static synchronized void acquire(Context c) {
        if (c != null) appCtx = c.getApplicationContext();
        refs++;
        ensureWorker();
    }

    /**
     * 常驻持有（1.1.3）。
     *
     * 1.1.2 只有界面在用：切到别的页 / 退到后台 refs 归零就销毁 su 会话，
     * 下次进来重新申请授权，SukiSU 弹一次"已授予超级用户权限"要等好几秒，
     * 这段空窗在波形上就是一条断口。改成前台服务一直开着这条会话，
     * 波形、ETA、多核验证都吃同一份连续数据。
     */
    public static synchronized void pin(Context c) {
        if (c != null) appCtx = c.getApplicationContext();
        pinned = true;
        ensureWorker();
        ensureFill();
    }

    public static synchronized void unpin() {
        pinned = false;
        if (refs == 0) shutdown();
    }

    public static boolean pinned() {
        return pinned;
    }

    /** 是否还有人在用（常驻持有或界面引用） */
    private static boolean want() {
        return pinned || refs > 0;
    }

    public static synchronized void release() {
        refs = Math.max(0, refs - 1);
        if (!want()) shutdown();
    }

    private static void shutdown() {
        // 先杀掉常驻进程，readLine() 才会立刻返回，线程不会卡在阻塞读上
        destroy(curProc);
        curProc = null;
        Thread w = worker;
        worker = null;
        if (w != null) w.interrupt();
        Thread f = fillThread;
        fillThread = null;
        if (f != null) f.interrupt();
    }

    private static void ensureWorker() {
        if (worker != null && worker.isAlive()) return;
        final Context app = appCtx;
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                loop(app);
            }
        }, "bs-live-stream");
        worker.setDaemon(true);
        worker.start();
    }

    /**
     * 断档补齐线程：特权通道读不动（su 进程假死 / 管理器正在弹授权）时，
     * 用框架电池属性把这段时间续上，图表不会出现整段空白；持续 7 秒没新样本就强制重连。
     */
    private static void ensureFill() {
        if (fillThread != null && fillThread.isAlive()) return;
        final Context app = appCtx;
        fillThread = new Thread(new Runnable() {
            @Override
            public void run() {
                FrameworkSampler fs = new FrameworkSampler(app);
                while (want()) {
                    try {
                        long ts = lastTs();
                        long now = System.currentTimeMillis();
                        // 1.3.5：从来没有样本来过（常规模式 / 特权通道还没建起来）也要先喂一帧，
                        // 否则 lastTs()==0 时这里永远不采样，图表一直停在「正在建立实时数据流…」
                        if (ts <= 0 || now - ts > 2400L) {
                            fs.sample();
                            if (ts > 0 && now - ts > 7000L) {
                                // 假死：销毁后 readLine 立刻返回，循环会自动重开一条会话
                                destroy(curProc);
                                curProc = null;
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    sleep(900L);
                }
            }
        }, "bs-live-fill");
        fillThread.setDaemon(true);
        fillThread.start();
    }

    public static boolean alive() {
        return alive;
    }

    /** 当前是否走特权通道（Root / Shizuku），false 表示框架兜底 */
    public static boolean privileged() {
        return privileged;
    }

    /** 每来一帧回调一次（在后台线程，调用方需自行切主线程） */
    public static void setOnSample(Runnable r) {
        onSample = r;
    }

    /** 当前电压是否来自估算（不是实测），界面据此加「≈」 */
    public static boolean voltEstimated() {
        return voltEstimated;
    }

    // ---------------------------------------------------------------- 读取

    public static int size() {
        synchronized (LOCK) {
            return size;
        }
    }

    public static long lastTs() {
        synchronized (LOCK) {
            return size == 0 ? 0 : ts[(head - 1 + CAP) % CAP];
        }
    }

    public static int lastCurUa() {
        synchronized (LOCK) {
            return size == 0 ? 0 : cur[(head - 1 + CAP) % CAP];
        }
    }

    public static int lastVoltMv() {
        synchronized (LOCK) {
            return size == 0 ? 0 : volt[(head - 1 + CAP) % CAP];
        }
    }

    public static int lastTempTenth() {
        synchronized (LOCK) {
            return size == 0 ? 0 : temp[(head - 1 + CAP) % CAP];
        }
    }

    public static long lastCcUah() {
        synchronized (LOCK) {
            return size == 0 ? 0 : cc[(head - 1 + CAP) % CAP];
        }
    }

    public static float lastPowerMw() {
        synchronized (LOCK) {
            return size == 0 ? 0f : pw[(head - 1 + CAP) % CAP];
        }
    }

    /** 最近 windowMs 内的平均功率（mW），样本不足返回 -1 */
    public static float avgPowerMw(long windowMs) {
        synchronized (LOCK) {
            if (size == 0) return -1f;
            long since = System.currentTimeMillis() - windowMs;
            double sum = 0;
            int n = 0;
            for (int i = 0; i < size; i++) {
                int idx = (head - size + i + CAP * 2) % CAP;
                if (ts[idx] >= since) {
                    sum += pw[idx];
                    n++;
                }
            }
            return n == 0 ? -1f : (float) (sum / n);
        }
    }

    /** 最近 windowMs 内的平均电流绝对值（µA），样本不足返回 -1 */
    public static float avgAbsCurUa(long windowMs) {
        synchronized (LOCK) {
            if (size == 0) return -1f;
            long since = System.currentTimeMillis() - windowMs;
            double sum = 0;
            int n = 0;
            for (int i = 0; i < size; i++) {
                int idx = (head - size + i + CAP * 2) % CAP;
                if (ts[idx] >= since) {
                    sum += Math.abs(cur[idx]);
                    n++;
                }
            }
            return n == 0 ? -1f : (float) (sum / n);
        }
    }

    /**
     * 取最近一段序列写入调用方复用的数组（不分配内存，供 onDraw 逐帧调用）。
     *
     * @param metric 0=功率(mW) 1=电流(mA，取绝对值) 2=电压(V)
     * @return 实际写入的样本数，out[0] 最旧、out[cnt-1] 最新
     */
    public static int fill(float[] out, long[] tsOut, int metric) {
        synchronized (LOCK) {
            int cnt = Math.min(size, out.length);
            for (int i = 0; i < cnt; i++) {
                int idx = (head - cnt + i + CAP * 2) % CAP;
                if (tsOut != null) tsOut[i] = ts[idx];
                if (metric == 0) out[i] = pw[idx];
                else if (metric == 1) out[i] = Math.abs(cur[idx]) / 1000f;
                else out[i] = volt[idx] / 1000f;
            }
            return cnt;
        }
    }

    // ---------------------------------------------------------------- 写入

    private static void append(int curUa, int voltMv, int tempTenth, long ccUah) {
        if (voltMv <= 0 && curUa == 0) return;
        float mw = 0f;
        if (voltMv > 0) {
            mw = (float) ((voltMv / 1000.0) * (Math.abs(curUa) / 1000.0));
        }
        synchronized (LOCK) {
            int i = head;
            ts[i] = System.currentTimeMillis();
            cur[i] = curUa;
            volt[i] = voltMv;
            temp[i] = tempTenth;
            cc[i] = ccUah;
            pw[i] = mw;
            head = (head + 1) % CAP;
            if (size < CAP) size++;
        }
        Runnable r = onSample;
        if (r != null) {
            try {
                r.run();
            } catch (Throwable ignored) {
            }
        }
    }

    // ---------------------------------------------------------------- 采样循环

    private static void loop(Context app) {
        boolean first = true;
        while (want()) {
            Process p = null;
            BufferedReader br = null;
            try {
                if (Shell.active()) {
                    p = openPrivileged();
                }
                if (p != null) {
                    curProc = p;
                    privileged = true;
                    br = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"), 64);
                    alive = true;
                    if (first) {
                        first = false;
                        // 先给界面一个"通道已建立"的即时反馈
                        append(0, 0, 0, 0);
                    }
                    String line;
                    while (want() && (line = br.readLine()) != null) {
                        if (!parse(line)) continue;
                    }
                } else {
                    privileged = false;
                    alive = true;
                    FrameworkSampler fs = new FrameworkSampler(app);
                    while (want()) {
                        fs.sample();
                        sleep(SPAN_MS);
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                alive = false;
                curProc = null;
                closeQuietly(br);
                destroy(p);
            }
            if (want()) sleep(900L);   // 通道断开后短暂退避再重连
        }
        alive = false;
    }

    private static Process openPrivileged() {
        String script = script(Shell.sysDir());
        try {
            if (Shell.mode() == Shell.Mode.SHIZUKU) {
                return ShizukuBridge.newProcess(new String[]{"/system/bin/sh", "-c", script});
            }
            return Runtime.getRuntime().exec(new String[]{"su", "-c", script});
        } catch (Throwable t) {
            return null;
        }
    }

    /** 常驻循环脚本：read 内建命令直接读节点，不 fork，5Hz 的 CPU 占用可以忽略 */
    private static String script(String dir) {
        StringBuilder sb = new StringBuilder(256);
        sb.append("D=").append(dir).append('\n');
        sb.append("while :; do\n");
        sb.append("read c < $D/current_now 2>/dev/null\n");
        sb.append("read v < $D/voltage_now 2>/dev/null\n");
        sb.append("read t < $D/temp 2>/dev/null\n");
        sb.append("read g < $D/charge_counter 2>/dev/null\n");
        // 1.2.6：把 status 一起带回来。1.2.5 及以前没有这个字段，判单位时只能靠猜，
        // 结果「放电 8 mA」会被误当成 mA 乘成 8 A。这里有充电状态，判据才站得住。
        sb.append("read s < $D/status 2>/dev/null\n");
        sb.append("printf '%s|%s|%s|%s|%s\\n' \"$c\" \"$v\" \"$t\" \"$g\" \"$s\"\n");
        sb.append("sleep 0.19\n");
        sb.append("done\n");
        return sb.toString();
    }

    private static boolean parse(String line) {
        if (line == null) return false;
        int a = line.indexOf('|');
        if (a <= 0) return false;
        int b = line.indexOf('|', a + 1);
        int c = b < 0 ? -1 : line.indexOf('|', b + 1);
        if (b < 0 || c < 0) return false;
        int d = line.indexOf('|', c + 1);
        try {
            long curRaw = Long.parseLong(line.substring(0, a).trim());
            long voltRaw = Long.parseLong(line.substring(a + 1, b).trim());
            long tempRaw = Long.parseLong(line.substring(b + 1, c).trim());
            String rest = d < 0 ? line.substring(c + 1).trim() : line.substring(c + 1, d).trim();
            long ccRaw = 0;
            try {
                ccRaw = Long.parseLong(rest);
            } catch (NumberFormatException ignored) {
            }
            String status = d < 0 ? null : line.substring(d + 1).trim();
            boolean charging = status != null
                    && (status.contains("harg") || status.contains("ull"));
            // 电压：µV（百万级）或 mV 都能认；超出锂电池物理范围的一律当没读到
            int voltMv = (int) (voltRaw > 10000 ? voltRaw / 1000L : voltRaw);
            if (!Units.voltPlausible(voltMv)) voltMv = 0;
            int tempTenth = (int) (tempRaw >= 100 ? tempRaw : tempRaw * 10L);
            // 1.2.6：单位不再靠「小于 20000 就乘 1000」，改走双向物理校验
            refreshScreen();
            int curUa = Units.toMicroAmp("live", curRaw, voltMv, screenNow, charging);
            append(curUa, voltMv, tempTenth, ccRaw);
            voltEstimated = false;
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 亮屏状态（1 秒缓存，判单位时只当参考，不必每帧查系统） */
    private static void refreshScreen() {
        long now = System.currentTimeMillis();
        if (now - screenAt < 1000L) return;
        screenAt = now;
        try {
            if (appCtx != null) {
                android.os.PowerManager pm = (android.os.PowerManager)
                        appCtx.getSystemService(Context.POWER_SERVICE);
                screenNow = pm == null || pm.isInteractive();
            }
        } catch (Throwable ignored) {
        }
    }

    private static volatile long screenAt = 0;
    private static volatile boolean screenNow = true;

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void closeQuietly(java.io.Closeable c) {
        try {
            if (c != null) c.close();
        } catch (Throwable ignored) {
        }
    }

    private static void destroy(Process p) {
        try {
            if (p != null) p.destroy();
        } catch (Throwable ignored) {
        }
    }

    /** 未激活通道时的框架采样（5Hz，仅电压/温度/电流属性，成本极低） */
    private static final class FrameworkSampler {
        private final Context ctx;
        private final BatteryManager bm;
        private final android.os.PowerManager pm;
        private Intent lastIntent;
        private long lastAt;
        private long lastScreenAt;
        private boolean screenOn = true;
        private int lastUa = 0;

        FrameworkSampler(Context c) {
            this.ctx = c;
            this.bm = (BatteryManager) c.getSystemService(Context.BATTERY_SERVICE);
            this.pm = (android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE);
        }

        void sample() {
            int voltMv = 0;
            int tempTenth = 0;
            boolean charging = false;
            int estimateLevel = 50;
            boolean voltEst = false;
            try {
                // 1.2.5：电池广播每秒最多取一次。5Hz 每帧都问一次系统太浪费，
                // 电压/温度本来就只有 1Hz 级的变化，缓存不影响精度。
                long now = System.currentTimeMillis();
                if (lastIntent == null || now - lastAt > 1000L) {
                    lastIntent = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                    lastAt = now;
                }
                if (lastIntent != null) {
                    voltMv = lastIntent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
                    tempTenth = lastIntent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
                    int st = lastIntent.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
                    charging = st == BatteryManager.BATTERY_STATUS_CHARGING
                            || st == BatteryManager.BATTERY_STATUS_FULL;
                    int lv = lastIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                    int sc = lastIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                    if (lv >= 0 && sc > 0) estimateLevel = (int) (lv * 100L / sc);
                }
            } catch (Throwable ignored) {
            }
            if (!Units.voltPlausible(voltMv)) {
                voltMv = Units.estimateVoltMv(estimateLevel, charging);
                voltEst = true;
            }
            // 1.2.6：亮屏状态每秒查一次，判电流单位时要用
            long now = System.currentTimeMillis();
            if (now - lastScreenAt > 1000L) {
                lastScreenAt = now;
                try {
                    screenOn = pm == null || pm.isInteractive();
                } catch (Throwable ignored) {
                }
            }
            int curUa = 0;
            long cc = 0;
            try {
                if (bm != null) {
                    int v = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                    if (v == Integer.MIN_VALUE || v == 0) {
                        int avg = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE);
                        if (avg != Integer.MIN_VALUE) v = avg;
                    }
                    // 1.2.6：不再「小于 20000 就乘 1000」。待机 8 mA 会被那条规则放大成 8 A，
                    // 界面上的表现就是功率长期挂在几十瓦。
                    curUa = Units.toMicroAmp("fw", v, voltMv, screenOn, charging);
                    cc = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
                }
            } catch (Throwable ignored) {
            }
            // 1.3.5：框架的 CURRENT_NOW 会偶发返回 0 或几毫安的垃圾值，直接记下去会在曲线上
            // 扎出一串假尖底，看上去就是「一直在同一个数上下乱跳」。小于 3 mA 当没读到，沿用上一帧。
            if (Math.abs(curUa) < 3000) curUa = lastUa;
            else lastUa = curUa;
            append(curUa, voltMv, tempTenth, cc);
            voltEstimated = voltEst;
        }
    }

    /** 供界面判断 dp 参考值（避免依赖 Ui.init 时机） */
    public static float dp(float v) {
        return Ui.dpf(v);
    }
}
