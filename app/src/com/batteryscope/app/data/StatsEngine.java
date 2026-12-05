package com.batteryscope.app.data;

import com.batteryscope.app.App;
import com.batteryscope.app.Prefs;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * 应用耗电归因：从 batterystats 的累计估算值做差分，写入当天应用/组件耗电。
 * 每 10 分钟一次即可，无需高频。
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

    private StatsEngine() {
    }

    public static synchronized boolean updateNow() {
        String text = com.batteryscope.app.core.Shell.batteryStatsCsv(20000);
        if (text == null || text.length() < 16) return false;
        BsParser p = BsParser.parse(text);
        if (!p.parsed) return false;
        Repo repo = App.repo();
        String day = LocalDate.now().toString();
        int n = 0;
        for (Map.Entry<Integer, Double> e : p.uidMah.entrySet()) {
            int uid = e.getKey();
            double now = e.getValue();
            double prev = repo.cumOf(uid);
            if (prev >= 0 && now > prev) {
                double d = now - prev;
                if (d > 0.0001) {
                    repo.addDrain(day, uid, p.pkgOf(uid), d);
                    n++;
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
        Prefs.lastStats(System.currentTimeMillis());
        return n > 0;
    }
}
