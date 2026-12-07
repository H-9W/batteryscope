package com.batteryscope.app.svc;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import com.batteryscope.app.App;
import com.batteryscope.app.Fmt;
import com.batteryscope.app.Prefs;
import com.batteryscope.app.R;
import com.batteryscope.app.Ui;
import com.batteryscope.app.core.Shell;
import com.batteryscope.app.core.LiveStream;
import com.batteryscope.app.data.BatteryReader;
import com.batteryscope.app.data.ChargeTracker;
import com.batteryscope.app.data.Estimate;
import com.batteryscope.app.data.Repo;
import com.batteryscope.app.data.Snap;
import com.batteryscope.app.data.StatsEngine;
import com.batteryscope.app.ui.MainActivity;

public class MonitorService extends Service {

    public static final int NOTIFY_ID = 1001;
    /** 1.3.4：电量提醒用单独的条件与 ID，不覆盖常驻采样通知 */
    public static final int NOTIFY_ALERT = 1002;
    private static final String CH = "monitor";
    private static final String CH_ALERT = "alert";

    private Handler h;
    private BatteryReader reader;
    private volatile Snap last;
    private Thread worker;
    private volatile boolean running = true;
    /** 充电会话跟踪：插拔一次记一条，详情页的「充电记录」全靠它 */
    private final ChargeTracker tracker = new ChargeTracker();
    private long lastWidget = 0;
    /** 1.3.4 提醒状态：上次因低电量提醒时的电量、本轮充电是否已报过「可以拔了」 */
    private int lowMark = 0;
    private boolean fullMark = false;
    private long lastAlertAt = 0;

    @Override
    public void onCreate() {
        super.onCreate();
        Ui.init(this);
        h = new Handler(Looper.getMainLooper());
        reader = new BatteryReader(this);
        createChannel();
        // 每次服务起来顺手抹一遍历史异常峰值：老版本写进去的 46 W / 67 W 不该一直留着
        try {
            App.repo().clampChargePeaks();
        } catch (Throwable ignored) {
        }
        // 1.1.3：实时流由前台服务常驻持有，切页 / 退回桌面都不再反复重开 su 会话
        // 1.2.6：锁定常规模式时不拉这条流，否则用户以为已经回到常规模式，
        // 实际后台仍在跑 su / Shizuku 会话。
        try {
            if (Shell.active()) LiveStream.pin(this);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startAsForeground();
        if (worker == null || !worker.isAlive()) {
            running = true;
            worker = new Thread(new Runnable() {
                @Override
                public void run() {
                    loop();
                }
            }, "bs-monitor");
            worker.setDaemon(true);
            worker.start();
        }
        return START_STICKY;
    }

    private void startAsForeground() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CH);
        } else {
            b = new Notification.Builder(this);
        }
        Intent i = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        b.setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("电量检测系统")
                .setContentText("正在采集电量与功耗数据")
                .setContentIntent(pi)
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        Notification n = b.build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFY_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFY_ID, n);
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            NotificationChannel c = new NotificationChannel(CH, "电池监控", NotificationManager.IMPORTANCE_MIN);
            c.setShowBadge(false);
            c.setDescription("实时采集电量、功率、电压与温度");
            nm.createNotificationChannel(c);
            // 1.3.4：提醒要能弹出并响一下，单独一个渠道，用户也能在系统设置里单独静音它
            NotificationChannel a = new NotificationChannel(CH_ALERT, "电量提醒",
                    NotificationManager.IMPORTANCE_DEFAULT);
            a.setShowBadge(true);
            a.setDescription("电量低于阈值或充到 90% 时提醒一次");
            nm.createNotificationChannel(a);
        }
    }

    private void loop() {
        long lastStats = Prefs.lastStats();
        long lastNotify = 0;
        long lastDeep = 0;
        long next = System.currentTimeMillis();
        while (running) {
            int sec = Math.max(1, Prefs.interval());
            next += sec * 1000L;
            try {
                long now0 = System.currentTimeMillis();
                // 深度读取（sysfs 明细）按时间节流；有实时流时明细已由流补齐，不必再起进程
                boolean deep = Shell.active() && (now0 - lastDeep > 300000L);
                if (deep) lastDeep = now0;
                Snap s = reader.read(deep);
                last = s;
                App.repo().insert(s);
                tracker.onSample(App.repo(), s);

                long now = System.currentTimeMillis();
                // 通知栏最多 5 秒刷新一次，避免 1 秒采样时频繁推通知抢占渲染
                if (now - lastNotify > 5000L) {
                    updateNotification(s);
                    lastNotify = now;
                }
                // 1.3.4：低电量 / 充满提醒（自己算时机，不受 5 秒刷新节流影响）
                maybeAlert(s);
                // 桌面小组件在服务运行期间每 30 秒刷新一次，不靠系统 30 分钟的默认节拍
                if (now - lastWidget > 30000L) {
                    lastWidget = now;
                    WidgetPush.refresh(getApplicationContext());
                }

                boolean active = Shell.active();
                // 归因节奏跟随采样间隔，但给 batterystats 的 dump 留 5 秒冷却：
                // 一次 dump 要 200~400ms 系统 CPU，1 秒一次会把 system_server 顶到 30%，
                // 反而造成掉帧和额外耗电；采样本身仍然是 1 秒一条，不受影响
                long gap = Math.max(1000L, sec * 1000L);
                long statsGap = Math.max(5000L, gap);
                if (active && now - lastStats >= statsGap) {
                    StatsEngine.requestUpdate();
                    lastStats = now;
                }
                if (!active && now - Shell.lastDetect() > 30 * 60 * 1000L) {
                    Shell.detect(false);
                }
            } catch (Throwable ignored) {
            }
            // 按绝对时间对齐，避免"读数耗时"累积成采样漂移
            long wait = next - System.currentTimeMillis();
            while (running && wait > 0) {
                try {
                    Thread.sleep(Math.min(200L, wait));
                } catch (InterruptedException e) {
                    return;
                }
                wait = next - System.currentTimeMillis();
            }
            if (wait < -2000L) next = System.currentTimeMillis();
        }
    }

    private void updateNotification(Snap s) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, CH) : new Notification.Builder(this);
            Intent i = new Intent(this, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(this, 0, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            // 1.3.2：通知栏不再是干巴巴一个功率 —— 第一行给状态与三条读数，
            // 展开还能看到电压 / 电流 / 数据源，OS 里瞄一眼就知道手机在充还是在跑。
            int pct = (int) Math.round(s.levelPct());
            String state = s.status == android.os.BatteryManager.BATTERY_STATUS_FULL && pct >= 99
                    ? "已充满"
                    : (s.charging || s.plugged ? "充电中" : "放电中");
            String line1 = pct + "% · " + Fmt.power(s.watt()) + " · " + Fmt.temp(s.tempTenth);
            String source = Shell.active()
                    ? (Shell.mode() == Shell.Mode.ROOT ? "Root" : "Shizuku")
                    : "常规模式" + ((s.voltEst || s.curEst) ? "（含估算）" : "");
            String detail = "功率 " + Fmt.power(s.watt())
                    + "　电压 " + Fmt.volt(s.voltMv)
                    + "　温度 " + Fmt.temp(s.tempTenth)
                    + "\n电流 " + Fmt.current(s.curUa)
                    + "　数据源 " + source
                    + "\n" + etaLine(s)
                    + " · 采样间隔 " + Prefs.interval() + " 秒 · 前台服务常驻中";

            b.setSmallIcon(R.drawable.ic_notify)
                    .setContentTitle(state + " · 电量检测系统")
                    .setContentText(line1)
                    .setStyle(new Notification.BigTextStyle().bigText(
                            line1 + "\n" + detail))
                    .setContentIntent(pi)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setCategory(Notification.CATEGORY_SERVICE);
            nm.notify(NOTIFY_ID, b.build());
        } catch (Throwable ignored) {
        }
    }

    public static Snap lastSnap() {
        return null;
    }

    /**
     * 1.3.4：低电量 / 充满提醒。
     *
     * <p>只在「插着电」和「在用电池」两种状态下各管一件事：</p>
     * <ul>
     *   <li>放电：电量掉到阈值以下提醒一次；之后每再降 5% 才再说一次，避免 19%↔18% 来回跳就狂响；</li>
     *   <li>充电：到 90% 提醒一次「可以拔了」，掉回 88% 以下才重新武装，充满后再插拔也不会重复轰炸；</li>
     *   <li>插上电立刻把低电量标记清掉，所以第二天再掉到 20% 就是新的一轮；</li>
     *   <li>两次提醒之间留 10 分钟冷却，兜住「插拔切换瞬间状态来回抖」的边界情况。</li>
     * </ul>
     */
    private void maybeAlert(Snap s) {
        try {
            if (!Prefs.alertOn()) return;
            int pct = (int) Math.round(s.levelPct());
            boolean plugged = s.charging || s.plugged;
            if (plugged) {
                lowMark = 0;
                if (pct < 88) fullMark = false;
                if (Prefs.alertFull() && pct >= 90 && !fullMark) {
                    fullMark = true;
                    alert("已充到 " + pct + "% · 可以拔了",
                            "继续插着就进涓流充电了",
                            "已经充到 " + pct + "%。长期挂满电会让电池一直绷在高电压，"
                                    + "拔掉后放电到 80% 左右再充，对循环寿命更友好。");
                }
                return;
            }
            fullMark = false;
            int th = Prefs.alertLow();
            if (pct > th) {
                // 回升到阈值以上（换了块电池 / 刚开机读到旧值）就重新武装
                if (pct > th + 3) lowMark = 0;
                return;
            }
            if (lowMark != 0 && pct > lowMark - 5) return;
            lowMark = pct;
            long ms = Estimate.dischargeMs(s);
            String eta = ms > 0 ? "按当前电流估算还能用 " + Fmt.dur(ms) + "。" : "";
            alert("电量偏低 · " + pct + "%",
                    eta.length() > 0 ? eta + "建议先找个充电器" : "电量见底，建议马上充电",
                    eta + "电量低于 " + th + "% 后每再降 5% 会再提醒一次，"
                            + "插上电就停止；不想收这类提醒可以在「设置 → 电量提醒」关掉。");
        } catch (Throwable ignored) {
        }
    }

    private void alert(String title, String text, String big) {
        long now = System.currentTimeMillis();
        if (now - lastAlertAt < 10L * 60_000L) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 24 && !nm.areNotificationsEnabled()) return;
        lastAlertAt = now;
        try {
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, CH_ALERT) : new Notification.Builder(this);
            Intent i = new Intent(this, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(this, 1, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            b.setSmallIcon(R.drawable.ic_notify)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(big))
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .setCategory(Notification.CATEGORY_STATUS);
            nm.notify(NOTIFY_ALERT, b.build());
        } catch (Throwable ignored) {
        }
    }

    /**
     * 1.3.4：通知栏的「还剩多久」，口径全部来自 {@link Estimate}。
     *
     * <p>1.3.3 这里是自己抄了一遍公式、还用了瞬时电流 —— 瞬时电流正负跳，
     * 同一时刻表盘和通知栏会写出两个不同的时间。现在统一走 Estimate（60 秒均值 + 合理带）。</p>
     */
    private static String etaLine(Snap s) {
        try {
            if (s.status == android.os.BatteryManager.BATTERY_STATUS_FULL) return "已充满";
            if (s.charging) {
                long ms = Estimate.chargeMs(s);
                return ms > 0 ? "预计 " + Fmt.dur(ms) + "后充满" : "剩余时间待定";
            }
            long ms = Estimate.dischargeMs(s);
            return ms > 0 ? "预计还能用 " + Fmt.dur(ms) : "剩余时间待定";
        } catch (Throwable t) {
            return "剩余时间待定";
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        try {
            // 把进行中的充电会话写盘，下次启动接着算
            tracker.flush(App.repo(), last);
        } catch (Throwable ignored) {
        }
        try {
            LiveStream.unpin();
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    public static void ensureRunning(Context c) {
        if (!Prefs.serviceOn()) return;
        try {
            Intent i = new Intent(c, MonitorService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                c.startForegroundService(i);
            } else {
                c.startService(i);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void stop(Context c) {
        try {
            c.stopService(new Intent(c, MonitorService.class));
        } catch (Throwable ignored) {
        }
    }

    public static Repo repo() {
        return App.repo();
    }
}
