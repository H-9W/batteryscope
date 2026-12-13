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
        /** 当天出现过的最低电量（1.4.1 起记录；0 表示这天的老数据没记，退回 pctEnd 看） */
        public double pctMin;
        public double[] hours = new double[24];
        public int samples;
    }

    /** 一次充电会话：从插上电源到拔掉；done=0 表示仍在进行 */
    public static class ChargeRec {
        public long id;
        public long start;
        public long end;
        public double pctStart;
        public double pctEnd;
        public double mah;
        public double peakMw;
        public double avgMw;
        public double tempMax;
        public double tempMin;
        public boolean done;
        /** 电源类型（BatteryManager.EXTRA_PLUGGED：1 充电器 / 2 USB / 4 无线 / 8 底座），0 未知 */
        public int plug;
        /** 会话窗口内的平均电压（mV），0 表示没记录 */
        public double voltAvg;

        public long durMs() {
            return end > start ? end - start : 0;
        }

        /** 这一段平均功率折算的每小时充入百分比；算不出返回 -1 */
        public double pctPerHour() {
            if (mah <= 0 || durMs() <= 0) return -1;
            double pctGain = pctEnd - pctStart;
            if (pctGain > 0) return pctGain / (durMs() / 3600000.0);
            // 没跨过整数格时退回"充入量 ÷ 40mAh 一格"
            return (mah / 40.0) / (durMs() / 3600000.0);
        }

        /** 电源类型的中文标签 */
        public String plugLabel() {
            switch (plug) {
                case 1:
                    return "充电器";
                case 2:
                    return "USB";
                case 4:
                    return "无线";
                case 8:
                    return "底座";
                default:
                    return "未记录";
            }
        }
    }

    /** 近 N 天的充电汇总 */
    public static class ChargeSum {
        public int count;
        public double mah;
        public long durMs;
        public double peakMw;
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

    private static final Object INSERT_LOCK = new Object();
    private int insertsSincePruge = 0;

    /**
     * 写一条采样，并顺手把 day_stat / hour_stat 增量累加（同一事务，只落一次盘）。
     * 这样日汇总和小时分布永远是最新的，读的时候不用扫 30 天原始数据。
     */
    public void insert(Snap s) {
        synchronized (INSERT_LOCK) {
            SQLiteDatabase db = helper.getWritableDatabase();
            Snap prev = lastSample();
            db.beginTransaction();
            try {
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
                // 1.2.6：电源类型与「是不是估算出来的」一起落库。
                // 以前导出时这两个字段永远是空的，CSV 里「供电来源」全显示「电池」，
                // 估算值也没法区分，等于把推算结果当实测给了用户。
                v.put("plug", s.plugged ? s.plug : 0);
                v.put("est", (s.curEst ? 1 : 0) | (s.voltEst ? 2 : 0));
                db.insertWithOnConflict("sample", null, v, SQLiteDatabase.CONFLICT_REPLACE);
                accumulate(db, prev, s);
                if (++insertsSincePruge >= 240) {
                    insertsSincePruge = 0;
                    pruneOld(db);
                }
                db.setTransactionSuccessful();
            } catch (Throwable ignored) {
            } finally {
                db.endTransaction();
            }
        }
    }

    /** 差一帧的损耗累加：优先电荷计数器差值，退回电流积分；充电时段不累计 */
    private void accumulate(SQLiteDatabase db, Snap prev, Snap cur) {
        if (prev == null || cur == null) return;
        long dt = cur.ts - prev.ts;
        if (dt <= 0 || dt > 2L * 3600 * 1000) return;
        double d;
        if (prev.ccUah > 0 && cur.ccUah > 0) {
            d = (prev.ccUah - cur.ccUah) / 1000.0;
        } else {
            d = Math.abs(cur.curUa) * (dt / 1000.0) / 3.6e6;
        }
        if (cur.charging || prev.charging || d <= 0 || d > 5000) d = 0;

        java.time.LocalDateTime t = java.time.LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(cur.ts), ZoneId.systemDefault());
        String day = t.toLocalDate().toString();
        int hour = t.getHour();

        Cursor c = db.rawQuery("SELECT mah,samples FROM hour_stat WHERE day=? AND hour=?",
                new String[]{day, String.valueOf(hour)});
        double hm = 0;
        long hs = 0;
        if (c.moveToFirst()) {
            hm = c.getDouble(0);
            hs = c.getLong(1);
        }
        c.close();
        ContentValues hv = new ContentValues();
        hv.put("day", day);
        hv.put("hour", hour);
        hv.put("mah", hm + d);
        hv.put("samples", hs + 1);
        db.insertWithOnConflict("hour_stat", null, hv, SQLiteDatabase.CONFLICT_REPLACE);

        // 用 SELECT * 加列名取值：老库还没有 min_pct 列时也不会整条语句报错，
        // 只是这一项按 0（未记录）处理，日汇总照常累加。
        Cursor d2 = db.rawQuery("SELECT * FROM day_stat WHERE day=?", new String[]{day});
        double dm = 0, ps = -1, pe = 0, pmin = 0;
        long ds = 0;
        if (d2.moveToFirst()) {
            int iMah = d2.getColumnIndex("mah");
            int iPs = d2.getColumnIndex("pct_start");
            int iPe = d2.getColumnIndex("pct_end");
            int iSs = d2.getColumnIndex("samples");
            int iMin = d2.getColumnIndex("min_pct");
            dm = iMah >= 0 ? d2.getDouble(iMah) : 0;
            ps = iPs >= 0 ? d2.getDouble(iPs) : -1;
            pe = iPe >= 0 ? d2.getDouble(iPe) : 0;
            ds = iSs >= 0 ? d2.getLong(iSs) : 0;
            pmin = iMin >= 0 ? d2.getDouble(iMin) : 0;
        }
        d2.close();
        if (ps < 0) ps = prev.levelPct();
        double curPct = cur.levelPct();
        // 当天出现过的最低电量：之前没记过就取当前帧，记过就取更小的那个
        if (curPct > 0) pmin = (pmin > 0 && pmin < curPct) ? pmin : curPct;
        ContentValues dv = new ContentValues();
        dv.put("day", day);
        dv.put("mah", dm + d);
        dv.put("pct_start", ps);
        dv.put("pct_end", curPct);
        dv.put("samples", ds + 1);
        dv.put("min_pct", pmin);
        dv.put("updated", cur.ts);
        db.insertWithOnConflict("day_stat", null, dv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    /** 原始采样保留期：高频采样只留 48 小时，日汇总由 day_stat 长期保留 */
    private void pruneOld(SQLiteDatabase db) {
        long keepMs = com.batteryscope.app.Prefs.interval() <= 5
                ? 48L * 3600 * 1000
                : 95L * 24 * 3600 * 1000;
        long cut = System.currentTimeMillis() - keepMs;
        db.delete("sample", "ts < ?", new String[]{String.valueOf(cut)});
    }

    /** 批量写库用：把多次写包进一个事务，只落一次盘 */
    public void runInTransaction(Runnable r) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            r.run();
            db.setTransactionSuccessful();
        } catch (Throwable ignored) {
        } finally {
            db.endTransaction();
        }
    }

    public Snap lastSample() {
        SQLiteDatabase db = helper.getReadableDatabase();
        Snap s = null;
        Cursor c = db.rawQuery("SELECT ts,level,volt,cur,temp,cc,pw,chg,scr,pkg,plug,est FROM sample " +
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
        // 1.2.6：新增两列。老库升级后这两个字段是 0，读出来就是「未记录」，不会污染历史数据
        s.plug = c.getInt(10);
        s.plugged = s.plug != 0;
        int est = c.getInt(11);
        s.curEst = (est & 1) != 0;
        s.voltEst = (est & 2) != 0;
        return s;
    }

    public List<Snap> samples(long from, long to, int limit) {
        List<Snap> out = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT ts,level,volt,cur,temp,cc,pw,chg,scr,pkg,plug,est FROM sample " +
                "WHERE ts>=? AND ts<=? ORDER BY ts ASC LIMIT " + limit, new String[]{
                String.valueOf(from), String.valueOf(to)});
        while (c.moveToNext()) out.add(read(c));
        c.close();
        return out;
    }

    /** 取最近的 limit 条（倒序），导出报告要的是"最新"而不是"最早" */
    public List<Snap> samplesDesc(long from, long to, int limit) {
        List<Snap> out = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT ts,level,volt,cur,temp,cc,pw,chg,scr,pkg,plug,est FROM sample " +
                "WHERE ts>=? AND ts<=? ORDER BY ts DESC LIMIT " + limit, new String[]{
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
        if (loadDayStat(b, b.day)) return b;
        return dayBarFromRaw(date, b);
    }

    /** 从增量统计表读（1.0.3 之后的数据都走这里，O(24) 而不是 O(86400)） */
    private boolean loadDayStat(DayBar b, String day) {
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT * FROM day_stat WHERE day=?", new String[]{day});
        boolean ok = false;
        if (c.moveToFirst()) {
            int iMin = c.getColumnIndex("min_pct");
            b.mah = c.getDouble(c.getColumnIndex("mah"));
            b.pctStart = c.getDouble(c.getColumnIndex("pct_start"));
            b.pctEnd = c.getDouble(c.getColumnIndex("pct_end"));
            b.samples = c.getInt(c.getColumnIndex("samples"));
            b.pctMin = iMin >= 0 ? c.getDouble(iMin) : 0;
            ok = true;
        }
        c.close();
        if (!ok) return false;
        Cursor h = db.rawQuery("SELECT hour,SUM(mah) FROM hour_stat WHERE day=? GROUP BY hour",
                new String[]{day});
        while (h.moveToNext()) {
            int hr = h.getInt(0);
            if (hr >= 0 && hr < 24) b.hours[hr] = h.getDouble(1);
        }
        h.close();
        return true;
    }

    /** 老数据（升级前没有 day_stat）退回扫原始采样表 */
    private DayBar dayBarFromRaw(LocalDate date, DayBar b) {
        long end = dayStart(date.plusDays(1));
        int perDay = (int) Math.min(20000, 86400L / Math.max(1, com.batteryscope.app.Prefs.interval()) + 64L);
        List<Snap> list = samples(b.start, end - 1, perDay);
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
            double min = 0;
            for (Snap s : list) {
                if (s.level > 0 && (min <= 0 || s.level < min)) min = s.level;
            }
            b.pctMin = min;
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

    /** 单个 UID 的逐日损耗（1.1.3，排行详情页用），index 0 是窗口最早一天 */
    public double[] appDaily(int uid, int days) {
        double[] out = new double[Math.max(1, days)];
        LocalDate from = LocalDate.now().minusDays(days - 1);
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT day, mah FROM drain_daily WHERE uid=? AND day>=?",
                new String[]{String.valueOf(uid), from.toString()});
        while (c.moveToNext()) {
            try {
                int idx = (int) (LocalDate.parse(c.getString(0)).toEpochDay() - from.toEpochDay());
                if (idx >= 0 && idx < out.length) out[idx] = c.getDouble(1);
            } catch (Throwable ignored) {
            }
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

    // ------------------------------------------------------------ 充电会话

    private static final String CHARGE_COLS = "id,start_ts,end_ts,pct_start,pct_end,mah," +
            " peak_mw,avg_mw,temp_max,temp_min,done,plug,volt_avg";

    /**
     * 历史脏峰值的判定门槛：绝对 30 W 起步，且要达到该次平均功率的 3 倍以上。
     * 早期版本用单帧电流算峰值，USB 充电被记成 46 W / 67 W；而稳定快充的峰值与均值接近，
     * 不会因为这条规则被误删。
     */
    public static final double PEAK_FLOOR_MW = 30000;

    /** 某次充电允许的最大峰值 */
    public static double peakLimit(double avgMw) {
        return Math.max(PEAK_FLOOR_MW, avgMw * 3);
    }

    private static ChargeRec readCharge(Cursor c) {
        ChargeRec r = new ChargeRec();
        r.id = c.getLong(0);
        r.start = c.getLong(1);
        r.end = c.getLong(2);
        r.pctStart = c.getDouble(3);
        r.pctEnd = c.getDouble(4);
        r.mah = c.getDouble(5);
        r.peakMw = c.getDouble(6);
        r.avgMw = c.getDouble(7);
        if (r.peakMw < 0 || r.peakMw > peakLimit(r.avgMw)) r.peakMw = 0;
        r.tempMax = c.getDouble(8);
        r.tempMin = c.getDouble(9);
        r.done = c.getInt(10) == 1;
        r.plug = c.getInt(11);
        r.voltAvg = c.getDouble(12);
        return r;
    }

    /** 还没结束的那一次（服务重启 / 崩溃后接着写，不会把一次充电拆成两条） */
    public ChargeRec openCharge() {
        SQLiteDatabase db = helper.getWritableDatabase();
        ChargeRec r = null;
        Cursor c = db.rawQuery("SELECT " + CHARGE_COLS + " FROM charge WHERE done=0 " +
                "ORDER BY start_ts DESC LIMIT 1", null);
        if (c.moveToFirst()) r = readCharge(c);
        c.close();
        return r;
    }

    public long chargeBegin(long ts, double pct, double temp, int plug) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("start_ts", ts);
        v.put("end_ts", ts);
        v.put("pct_start", pct);
        v.put("pct_end", pct);
        v.put("mah", 0);
        v.put("peak_mw", 0);
        v.put("avg_mw", 0);
        v.put("temp_max", temp);
        v.put("temp_min", temp);
        v.put("done", 0);
        v.put("plug", plug);
        v.put("volt_avg", 0);
        return db.insert("charge", null, v);
    }

    public void chargeUpdate(long id, long endTs, double pctEnd, double mah,
                             double peakMw, double avgMw, double tempMax, double tempMin,
                             double voltAvg, boolean done) {
        if (id <= 0) return;
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("end_ts", endTs);
        v.put("pct_end", pctEnd);
        v.put("mah", mah);
        v.put("peak_mw", peakMw);
        v.put("avg_mw", avgMw);
        v.put("temp_max", tempMax);
        v.put("temp_min", tempMin);
        if (voltAvg > 0) v.put("volt_avg", voltAvg);
        v.put("done", done ? 1 : 0);
        db.update("charge", v, "id=?", new String[]{String.valueOf(id)});
    }

    /** 最近 limit 次充电，倒序 */
    public List<ChargeRec> charges(int limit) {
        List<ChargeRec> out = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT " + CHARGE_COLS + " FROM charge ORDER BY start_ts DESC LIMIT "
                + Math.max(1, limit), null);
        while (c.moveToNext()) out.add(readCharge(c));
        c.close();
        return out;
    }

    public ChargeSum chargeSummary(int days) {
        ChargeSum s = new ChargeSum();
        long from = System.currentTimeMillis() - days * 24L * 3600 * 1000;
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT COUNT(*),SUM(mah),SUM(end_ts-start_ts),"
                + "MAX(CASE WHEN peak_mw>0 AND peak_mw<=max(" + PEAK_FLOOR_MW
                + ",avg_mw*3) THEN peak_mw ELSE 0 END) "
                + "FROM charge WHERE start_ts>=? AND mah>0", new String[]{String.valueOf(from)});
        if (c.moveToFirst()) {
            s.count = c.getInt(0);
            s.mah = c.getDouble(1);
            s.durMs = (long) c.getDouble(2);
            s.peakMw = c.getDouble(3);
        }
        c.close();
        return s;
    }

    /** 清理超期充电记录（默认保留一年） */
    public void pruneCharges(long keepMs) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.delete("charge", "start_ts < ?", new String[]{
                String.valueOf(System.currentTimeMillis() - keepMs)});
    }

    /** 已完成的充电条数（详情页判断要不要给「查看全部」入口） */
    public int chargeCount() {
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM charge WHERE done=1 AND mah>0", null);
        int n = 0;
        if (c.moveToFirst()) n = c.getInt(0);
        c.close();
        return n;
    }

    /** 把历史里的异常峰值一次性抹平（恢复备份后也要跑一遍） */
    public void clampChargePeaks() {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.execSQL("UPDATE charge SET peak_mw=0 WHERE peak_mw<0 OR (peak_mw>0 AND peak_mw>"
                + "max(" + PEAK_FLOOR_MW + ",avg_mw*3))");
    }

    /** 只清充电记录，采样与排行不动 */
    public int clearCharges() {
        SQLiteDatabase db = helper.getWritableDatabase();
        return db.delete("charge", null, null);
    }

    public void clearAll() {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.delete("sample", null, null);
        db.delete("drain_daily", null, null);
        db.delete("comp_daily", null, null);
        db.delete("uid_cum", null, null);
        db.delete("day_stat", null, null);
        db.delete("hour_stat", null, null);
        db.delete("charge", null, null);
    }
}
