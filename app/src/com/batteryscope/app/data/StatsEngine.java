package com.batteryscope.app.data;

import com.batteryscope.app.App;
import com.batteryscope.app.Prefs;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * 应用耗电归因：从 batterystats 的累计估算值做差分，写入当天应用/组件耗电。
 *
 * 1.0.3：归因频率改为跟随设置里的采样间隔（选 1 秒就每秒刷新一次排行）。
 * 因为一次 dumpsys 解析要几百毫秒，这里统一放到独立线程跑，
 * 采样主循环只负责"到点了就请求一次"，绝不阻塞采样节拍。
 */
public final class StatsEngine {

    private static final Map<String, Integer> COMP_UID = new HashMap<>();

    static {
        COMP_UID.put("scrn", 900001);
        COMP_UID.put("cpu", 900002);
        COMP_UID.put("idle", 900003);
        COMP_UID.put("wifi", 900004);
        COMP_UID.put("cell", 900005);
        COMP_UID.put("audio", 900006);
        COMP_UID.put("video", 900007);
        COMP_UID.put("camera", 900008);
        COMP_UID.put("gnss", 900009);
        COMP_UID.put("sensors", 900010);
        COMP_UID.put("phone", 900011);
        COMP_UID.put("blue", 900012);
        COMP_UID.put("flashlight", 900013);
        COMP_UID.put("memory", 900014);
        COMP_UID.put("ambi", 900015);
    }

    private static volatile boolean busy = false;
    private static volatile long lastDone = 0;

    private StatsEngine() {
    }

    public static boolean busy() {
        return busy;
    }

    public static long lastDone() {
        return lastDone;
    }

    /** 采样线程按间隔调用；上一轮还没跑完就丢掉这一拍，避免堆积 */
    public static void requestUpdate() {
        if (busy) return;
        busy = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    updateNow();
                } catch (Throwable ignored) {
                } finally {
                    lastDone = System.currentTimeMillis();
                    busy = false;
                }
            }
        }, "bs-stats");
        t.setDaemon(true);
        t.start();
    }

    public static synchronized boolean updateNow() {
        String text = com.batteryscope.app.core.Shell.batteryStatsCsv(20000);
        if (text == null || text.length() < 16) return false;
        BsParser p = BsParser.parse(text);
        if (!p.parsed) return false;
        final Repo repo = App.repo();
        final String day = LocalDate.now().toString();
        // 充电时系统不产生放电量，这一轮只更新基线，避免把充电期间的差值记成耗电
        Snap last = repo.lastSample();
        final boolean charging = last != null && last.charging;
        final int[] n = new int[1];
        // 一次事务写几十个 UID，只落一次盘；1Hz 归因时这点尤其重要
        repo.runInTransaction(new Runnable() {
            @Override
            public void run() {
                for (Map.Entry<Integer, Double> e : p.uidMah.entrySet()) {
                    int uid = e.getKey();
                    double now = e.getValue();
                    double prev = repo.cumOf(uid);
                    if (prev >= 0 && now > prev) {
                        double d = now - prev;
                        // 单次差分超过 5000 mAh 必是系统统计重置或脏数据，丢弃
                        if (!charging && d > 0.0001 && d < 5000) {
                            repo.addDrain(day, uid, p.pkgOf(uid), d);
                            n[0]++;
                        }
                    }
                    repo.setCum(uid, now);
                }
                for (Map.Entry<String, Double> e : p.comps.entrySet()) {
                    Integer id = COMP_UID.get(e.getKey());
                    if (id == null) continue;
                    double now = e.getValue();
                    double prev = repo.cumOf(id);
                    if (prev >= 0 && now > prev) {
                        repo.addComp(day, e.getKey(), now - prev);
                    }
                    repo.setCum(id, now);
                }
            }
        });
        Prefs.lastStats(System.currentTimeMillis());
        return n[0] > 0;
    }
}
