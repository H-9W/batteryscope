package com.batteryscope.app.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class Repo {

    public static class AppDrain {
        public int uid;
        public String pkg;
        public double mah;

        public AppDrain(int uid, String pkg, double mah) {
            this.uid = uid;
            this.pkg = pkg;
            this.mah = mah;
        }
    }

    public static class DayBar {
        public String day;
        public long start;
        public double mah;
        public double pctStart;
        public double pctEnd;
        public double[] hours = new double[24];
        public int samples;
    }

    private static Repo inst;
    private final Db helper;

    private Repo(Context c) {
        helper = Db.get(c);
    }

    public static synchronized Repo get(Context c) {
        if (inst == null) inst = new Repo(c.getApplicationContext());
        return inst;
    }

    // -------------------------------------------------------------- 采样写入

    public void insert(Snap s) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("ts", s.ts);
        v.put("level", s.level);
        v.put("volt", s.voltMv);
        v.put("cur", s.curUa);
        v.put("temp", s.tempTenth);
        v.put("cc", s.ccUah);
        v.put("pw", s.powerMw);
        v.put("chg", s.charging ? 1 : 0);
        v.put("scr", s.screenOn ? 1 : 0);
        v.put("pkg", s.topPkg);
        db.insertWithOnConflict("sample", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        pruneOld(db);
    }

    private void pruneOld(SQLiteDatabase db) {
        long cut = System.currentTimeMillis() - 95L * 24 * 3600 * 1000;
        db.delete("sample", "ts < ?", new String[]{String.valueOf(cut)});
    }

    public Snap lastSample() {
        SQLiteDatabase db = helper.getReadableDatabase();
        Snap s = null;
        Cursor c = db.rawQuery("SELECT ts,level,volt,cur,temp,cc,pw,chg,scr,pkg FROM sample " +
                "ORDER BY ts DESC LIMIT 1", null);
        if (c.moveToFirst()) {
            s = read(c);
        }
        c.close();
        return s;
    }

    private Snap read(Cursor c) {
        Snap s = new Snap();
        s.ts = c.getLong(0);
        s.level = c.getInt(1);
        s.voltMv = c.getInt(2);
        s.curUa = c.getInt(3);
        s.tempTenth = c.getInt(4);
        s.ccUah = c.getLong(5);
        s.powerMw = c.getInt(6);
        s.charging = c.getInt(7) == 1;
        s.screenOn = c.getInt(8) == 1;
        s.topPkg = c.getString(9);
        return s;
    }

    public List<Snap> samples(long from, long to, int limit) {
        List<Snap> out = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT ts,level,volt,cur,temp,cc,pw,chg,scr,pkg FROM sample " +
                "WHERE ts>=? AND ts<=? ORDER BY ts ASC LIMIT " + limit, new String[]{
                String.valueOf(from), String.valueOf(to)});
        while (c.moveToNext()) out.add(read(c));
        c.close();
        return out;
    }

    // ------------------------------------------------------------ 天/小时聚合

    public static String dayString(LocalDate d) {
        return d.toString();
    }

    public long dayStart(LocalDate d) {
        return d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    public DayBar dayBar(LocalDate date) {
        DayBar b = new DayBar();
        b.day = dayString(date);
        b.start = dayStart(date);
        long end = dayStart(date.plusDays(1));
        List<Snap> list = samples(b.start, end - 1, 1440 * 2);
        b.samples = list.size();
        double mah = 0;
        Snap prev = null;
        for (Snap s : list) {
            int hour = (int) ((s.ts - b.start) / 3600000L);
            if (prev != null) {
                long dt = (s.ts - prev.ts);
                if (dt > 0 && dt < 3600_000L * 2) {
                    double d;
                    if (prev.ccUah > 0 && s.ccUah > 0) {
                        d = (prev.ccUah - s.ccUah) / 1000.0;   // µAh → mAh
                    } else {
                        d = Math.abs(s.curUa) * (dt / 1000.0) / 3.6e6;
                    }
                    if (!s.charging && !prev.charging && d > 0 && d < 5000) {
                        mah += d;
                        if (hour >= 0 && hour < 24) b.hours[hour] += d;
                    }
                }
            }
            prev = s;
        }
        b.mah = mah;
        if (!list.isEmpty()) {
            b.pctStart = list.get(0).level;
            b.pctEnd = list.get(list.size() - 1).level;
        }
        return b;
    }

    public List<DayBar> bars(int nDays) {
        List<DayBar> out = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (int i = nDays - 1; i >= 0; i--) {
            out.add(dayBar(today.minusDays(i)));
        }
        return out;
    }

    public double sumMah(List<DayBar> bars) {
        double s = 0;
        for (DayBar b : bars) s += b.mah;
        return s;
    }

    // ------------------------------------------------------------ 应用归因

    public void addDrain(String day, int uid, String pkg, double mah) {
        if (mah <= 0) return;
        SQLiteDatabase db = helper.getWritableDatabase();
        double cur = 0;
        Cursor c = db.rawQuery("SELECT mah FROM drain_daily WHERE day=? AND uid=?",
                new String[]{day, String.valueOf(uid)});
        if (c.moveToFirst()) cur = c.getDouble(0);
        c.close();
        ContentValues v = new ContentValues();
        v.put("day", day);
        v.put("uid", uid);
        v.put("pkg", pkg == null ? "" : pkg);
        v.put("mah", cur + mah);
        db.insertWithOnConflict("drain_daily", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void addComp(String day, String comp, double mah) {
        if (mah <= 0) return;
        SQLiteDatabase db = helper.getWritableDatabase();
        double cur = 0;
        Cursor c = db.rawQuery("SELECT mah FROM comp_daily WHERE day=? AND comp=?",
                new String[]{day, comp});
        if (c.moveToFirst()) cur = c.getDouble(0);
        c.close();
        ContentValues v = new ContentValues();
        v.put("day", day);
        v.put("comp", comp);
        v.put("mah", cur + mah);
        db.insertWithOnConflict("comp_daily", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public List<AppDrain> appDrains(int days, int limit) {
        List<AppDrain> out = new ArrayList<>();
        String from = LocalDate.now().minusDays(days - 1).toString();
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT uid, MAX(pkg), SUM(mah) AS s FROM drain_daily " +
                "WHERE day>=? GROUP BY uid ORDER BY s DESC LIMIT " + limit, new String[]{from});
        while (c.moveToNext()) {
            out.add(new AppDrain(c.getInt(0), c.getString(1), c.getDouble(2)));
        }
        c.close();
        return out;
    }

    public List<AppDrain> appDrainsAsc(int days, int limit) {
        List<AppDrain> out = new ArrayList<>();
        String from = LocalDate.now().minusDays(days - 1).toString();
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT uid, MAX(pkg), SUM(mah) AS s FROM drain_daily " +
                        "WHERE day>=? AND mah>0 GROUP BY uid ORDER BY s ASC LIMIT " + limit,
                new String[]{from});
        while (c.moveToNext()) {
            out.add(new AppDrain(c.getInt(0), c.getString(1), c.getDouble(2)));
        }
        c.close();
        return out;
    }

    public Map<String, Double> compTotals(int days) {
        Map<String, Double> m = new LinkedHashMap<>();
        String from = LocalDate.now().minusDays(days - 1).toString();
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT comp, SUM(mah) AS s FROM comp_daily WHERE day>=? " +
                "GROUP BY comp ORDER BY s DESC", new String[]{from});
        while (c.moveToNext()) m.put(c.getString(0), c.getDouble(1));
        c.close();
        return m;
    }

    public double appTotal(int days) {
        String from = LocalDate.now().minusDays(days - 1).toString();
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT SUM(mah) FROM drain_daily WHERE day>=?", new String[]{from});
        double v = c.moveToFirst() ? c.getDouble(0) : 0;
        c.close();
        return v;
    }

    // ------------------------------------------------------ UID 累计基线

    public double cumOf(int uid) {
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT mah FROM uid_cum WHERE uid=?", new String[]{String.valueOf(uid)});
        double v = c.moveToFirst() ? c.getDouble(0) : -1;
        c.close();
        return v;
    }

    public void setCum(int uid, double mah) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("uid", uid);
        v.put("mah", mah);
        v.put("ts", System.currentTimeMillis());
        db.insertWithOnConflict("uid_cum", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public long countSamples() {
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM sample", null);
        long n = c.moveToFirst() ? c.getLong(0) : 0;
        c.close();
        return n;
    }

    public void clearAll() {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.delete("sample", null, null);
        db.delete("drain_daily", null, null);
        db.delete("comp_daily", null, null);
        db.delete("uid_cum", null, null);
    }
}
