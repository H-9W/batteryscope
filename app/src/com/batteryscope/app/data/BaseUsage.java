package com.batteryscope.app.data;

import android.app.usage.UsageEvents;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.pm.PackageManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 1.2.4 常规模式的应用归因：只用系统「使用情况访问」权限，不需要 Root / Shizuku。
 *
 * 做法：按前台时长把「实测总损耗」分摊到各应用，分摊总和严格等于总损耗（不会凭空多出/少掉电量），
 * 结果一律视为估算。没有前台的系统与待机部分单列一行，保证账目对得上。
 *
 * 与 Root 模式的关系：有 batterystats 时仍用原来的 UID 级差分（真值优先），本类只在常规模式兜底。
 */
public class BaseUsage {

    /** 系统与待机这一行的伪 UID，和 batterystats 的组件 UID 段错开 */
    public static final int UID_SYSTEM = Aid.SYSTEM_IDLE;

    /** 前台不足这个时长不单列，归到系统与待机（1.2.5 从 60 秒降到 15 秒，让小应用也能露头） */
    private static final long MIN_FOREGROUND_MS = 15_000L;

    /** 最多列多少行，1.2.5 从 40 提到 60，长尾应用更容易被看到 */
    private static final int MAX_ROWS = 60;

    /** 结果缓存：排行页每次刷新都查 UsageStats 太贵，8 秒内复用 */
    private static List<Repo.AppDrain> cache;
    private static long cacheAt;
    private static int cacheDays = -1;
    private static double cacheTotal = -1;
    private static boolean cacheTop;

    private BaseUsage() {
    }

    public static boolean available(Context ctx) {
        return BatteryReader.hasUsageAccess(ctx);
    }

    /**
     * 按前台时长分摊总损耗。totalMah 必须来自电荷计数器/电量变化的实测值。
     * 返回的列表已按 mah 降序（top=true）或升序，且总和 == totalMah。
     */
    public static synchronized List<Repo.AppDrain> ranks(Context ctx, int days, double totalMah, boolean top) {
        long now = System.currentTimeMillis();
        if (cache != null && cacheDays == days && cacheTop == top
                && Math.abs(cacheTotal - totalMah) < 0.05 && now - cacheAt < 8000L) {
            return new ArrayList<>(cache);
        }
        List<Repo.AppDrain> out = build(ctx, days, totalMah, top);
        cache = new ArrayList<>(out);
        cacheAt = now;
        cacheDays = days;
        cacheTotal = totalMah;
        cacheTop = top;
        return out;
    }

    private static List<Repo.AppDrain> build(Context ctx, int days, double totalMah, boolean top) {
        List<Repo.AppDrain> out = new ArrayList<>();
        if (totalMah <= 0) return out;

        long end = System.currentTimeMillis();
        long start = end - Math.max(1, days) * 86_400_000L;

        Map<String, Long> fg = foregroundByPackage(ctx, start, end);
        long sumFg = 0;
        for (long v : fg.values()) sumFg += v;
        if (sumFg <= 0) return out;

        // 前台时长占比 → 电量；系统与待机保留 12%，避免把待机损耗硬塞给某个 App
        double appPool = totalMah * 0.88;
        double sysMah = totalMah - appPool;

        PackageManager pm = ctx.getPackageManager();
        for (Map.Entry<String, Long> e : fg.entrySet()) {
            long ms = e.getValue();
            if (ms < MIN_FOREGROUND_MS) {
                sysMah += appPool * ms / sumFg;
                continue;
            }
            int uid;
            try {
                uid = pm.getPackageUid(e.getKey(), 0);
            } catch (Throwable t) {
                uid = -1;
            }
            double mah = appPool * ms / sumFg;
            out.add(new Repo.AppDrain(uid, e.getKey(), mah));
        }
        if (sysMah > 0.05) out.add(new Repo.AppDrain(UID_SYSTEM, null, sysMah));

        // 按电量排序，再按方向截断；系统与待机永远跟着排
        Collections.sort(out, new java.util.Comparator<Repo.AppDrain>() {
            @Override
            public int compare(Repo.AppDrain a, Repo.AppDrain b) {
                return Double.compare(b.mah, a.mah);
            }
        });
        if (!top) Collections.reverse(out);
        if (out.size() > MAX_ROWS) {
            // 截断时把剩下的并进系统行，保证总和不变
            double cut = 0;
            for (int i = MAX_ROWS; i < out.size(); i++) cut += out.get(i).mah;
            out = new ArrayList<>(out.subList(0, MAX_ROWS));
            if (cut > 0) {
                boolean merged = false;
                for (Repo.AppDrain d : out) {
                    if (d.uid == UID_SYSTEM) {
                        d.mah += cut;
                        merged = true;
                        break;
                    }
                }
                if (!merged) out.add(new Repo.AppDrain(UID_SYSTEM, null, cut));
            }
        }
        return out;
    }

    /** 屏幕亮屏时长占比（0–1），用于概览里的组件估算；拿不到就返回 -1 */
    public static double screenOnRatio(Context ctx, int days) {
        try {
            UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return -1;
            long end = System.currentTimeMillis();
            long start = end - Math.max(1, days) * 86_400_000L;
            UsageEvents ev = usm.queryEvents(start, end);
            if (ev == null) return -1;
            UsageEvents.Event e = new UsageEvents.Event();
            long lastOn = -1, onTotal = 0;
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                int type = e.getEventType();
                if (type == UsageEvents.Event.SCREEN_INTERACTIVE) {
                    lastOn = e.getTimeStamp();
                } else if (type == UsageEvents.Event.SCREEN_NON_INTERACTIVE && lastOn > 0) {
                    onTotal += Math.max(0, e.getTimeStamp() - lastOn);
                    lastOn = -1;
                }
            }
            if (lastOn > 0) onTotal += Math.max(0, end - lastOn);
            long span = end - start;
            if (span <= 0) return -1;
            return Math.min(1, (double) onTotal / span);
        } catch (Throwable t) {
            return -1;
        }
    }

    private static Map<String, Long> foregroundByPackage(Context ctx, long start, long end) {
        Map<String, Long> fg = new HashMap<>();
        try {
            UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return fg;
            List<UsageStats> list = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end);
            if (list == null) return fg;
            for (UsageStats u : list) {
                if (u == null || u.getPackageName() == null) continue;
                if (u.getTotalTimeInForeground() <= 0) continue;
                if (u.getPackageName().equals(ctx.getPackageName())) continue;
                Long old = fg.get(u.getPackageName());
                fg.put(u.getPackageName(), (old == null ? 0 : old) + u.getTotalTimeInForeground());
            }
        } catch (Throwable ignored) {
        }
        return fg;
    }
}
