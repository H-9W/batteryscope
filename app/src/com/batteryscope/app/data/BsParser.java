package com.batteryscope.app.data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 解析 dumpsys batterystats -c 的 checkin CSV。
 * 关心的行：
 *   9,<uid>,l,pwi,uid,<mAh>,...      按 UID 的估算耗电（累计）
 *   9,0,l,pwi,<组件>,<mAh>,...       系统组件耗电（scrn/cpu/idle/wifi/cell…）
 *   9,0,i,uid,<uid>,<包名>           UID ↔ 包名
 *   9,hsp,<序号>,<uid>,"<包名>"      UID ↔ 包名字符串池
 */
public class BsParser {

    public final Map<Integer, Double> uidMah = new HashMap<>();
    public final Map<Integer, String> uidPkg = new HashMap<>();
    public final Map<String, Double> comps = new LinkedHashMap<>();
    public boolean parsed;

    public static BsParser parse(String text) {
        BsParser p = new BsParser();
        if (text == null) return p;
        String[] lines = text.split("\n");
        for (String line : lines) {
            try {
                p.feed(line);
            } catch (Throwable ignored) {
            }
        }
        p.parsed = !p.uidMah.isEmpty() || !p.comps.isEmpty();
        return p;
    }

    private void feed(String line) {
        if (!line.startsWith("9,")) return;
        String[] f = line.split(",", 7);
        if (f.length < 5) return;

        if (f.length > 5 && f[2].equals("l") && f[3].equals("pwi")) {
            String comp = f[4];
            double v = num(f[5]);
            if (comp.equals("uid")) {
                int uid = (int) num(f[1]);
                // 9,uid,l,pwi,uid,mAh,...  这里 f[1] 是该 uid
                putUid(uid, v);
            } else if (!comp.equals("???") && f[1].equals("0")) {
                comps.put(comp, v);
            }
            return;
        }

        if (f[2].equals("i") && f[3].equals("uid") && f.length > 5) {
            int uid = (int) num(f[4]);
            String pkg = f[5].replace("\"", "").trim();
            if (pkg.length() > 0) uidPkg.put(uid, pkg);
            return;
        }

        if (f[1].equals("hsp") && f.length > 5) {
            int uid = (int) num(f[3]);
            String pkg = f[4].replace("\"", "").trim();
            // 只有像包名（含点）的字符串才收录
            if (pkg.indexOf('.') > 0 && !pkg.startsWith("broadcast") && pkg.indexOf('/') < 0) {
                if (!uidPkg.containsKey(uid)) uidPkg.put(uid, pkg);
            }
        }
    }

    private void putUid(int uid, double v) {
        Double old = uidMah.get(uid);
        if (old == null || old < v) uidMah.put(uid, v);
    }

    private static double num(String s) {
        if (s == null || s.length() == 0) return 0;
        try {
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public List<Integer> uids() {
        return new ArrayList<>(uidMah.keySet());
    }

    public String pkgOf(int uid) {
        String p = uidPkg.get(uid);
        if (p == null) {
            p = uidPkg.get(uid / 100); // 部分设备以 appid 记录
        }
        return p;
    }
}
