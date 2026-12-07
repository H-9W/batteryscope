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
import com.batteryscope.app.data.Repo;
import com.batteryscope.app.data.Snap;
import com.batteryscope.app.data.StatsEngine;
import com.batteryscope.app.ui.MainActivity;

public class MonitorService extends Service {

    public static final int NOTIFY_ID = 1001;
    private static final String CH = "monitor";

    private Handler h;
    private BatteryReader reader;
    private volatile Snap last;
    private Thread worker;
    private volatile boolean running = true;
    /** 充电会话跟踪：插拔一次记一条，详情页的「充电记录」全靠它 */
    private final ChargeTracker tracker = new ChargeTracker();
    private long lastWidget = 0;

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
     * 1.3.3：通知栏里的「还剩多久」。
     *
     * <p>口径和首页表盘一致：充电用「满充容量 − 库仑计数 ÷ 电流」，放电用「库仑计数 ÷ 电流」，
     * 电流取绝对值（这台机型瞬时电流会正负跳）。读不到计数器、或电流太小 / 时间离谱时返回空串，
     * 宁可不写，也不给一个天文数字。</p>
     */
    private static String etaLine(Snap s) {
        try {
            if (s.status == android.os.BatteryManager.BATTERY_STATUS_FULL) return "已充满";
            int pct = (int) Math.round(s.levelPct());
            double iua = Math.abs(s.curUa);
            if (iua < 500) return "剩余时间待定";
            if (s.charging) {
                double full = s.fullUah;
                if (full <= 0 && s.ccUah > 0 && pct >= 5) full = s.ccUah * 100.0 / pct;
                if (full <= 0 || s.ccUah <= 0) return "剩余时间待定";
                double rest = full - s.ccUah;
                if (rest < 1) return "剩余时间待定";
                long ms = (long) (rest / iua * 3600_000L);
                if (ms > 30L * 3600_000L) return "剩余时间待定";
                return "预计 " + Fmt.dur(ms) + "后充满";
            }
            if (s.ccUah <= 0) return "剩余时间待定";
            long ms = (long) (s.ccUah / iua * 3600_000L);
            if (ms <= 0 || ms > 200L * 3600_000L) return "剩余时间待定";
            return "预计还能用 " + Fmt.dur(ms);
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
