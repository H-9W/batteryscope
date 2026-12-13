package com.batteryscope.app.data;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

public class Db extends SQLiteOpenHelper {

    private static final String NAME = "batteryscope.db";
    private static final int VERSION = 7;
    private static Db inst;

    public static synchronized Db get(Context c) {
        if (inst == null) inst = new Db(c.getApplicationContext());
        return inst;
    }

    private Db(Context c) {
        super(c, NAME, null, VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE sample(ts INTEGER PRIMARY KEY, level INTEGER, volt INTEGER," +
                " cur INTEGER, temp INTEGER, cc INTEGER, pw INTEGER, chg INTEGER, scr INTEGER, pkg TEXT," +
                " plug INTEGER DEFAULT 0, est INTEGER DEFAULT 0)");
        db.execSQL("CREATE TABLE drain_daily(day TEXT, uid INTEGER, pkg TEXT, mah REAL," +
                " PRIMARY KEY(day, uid))");
        db.execSQL("CREATE TABLE comp_daily(day TEXT, comp TEXT, mah REAL, PRIMARY KEY(day, comp))");
        db.execSQL("CREATE TABLE uid_cum(uid INTEGER PRIMARY KEY, mah REAL, ts INTEGER)");
        db.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)");
        db.execSQL("CREATE INDEX idx_sample_ts ON sample(ts)");
        createStats(db);
        createCharge(db);
    }

    /**
     * 1.0.3 新增的增量统计表：
     * day_stat / hour_stat 由每次采样直接累加，日汇总与小时分布不必再扫全表。
     * 否则 1 秒采样时一天 8.6 万行，30 天窗口的聚合会慢到无法在 UI 线程跑。
     */
    private void createStats(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS day_stat(day TEXT PRIMARY KEY, mah REAL," +
                " pct_start REAL, pct_end REAL, samples INTEGER, updated INTEGER," +
                " min_pct REAL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS hour_stat(day TEXT, hour INTEGER, mah REAL," +
                " samples INTEGER, PRIMARY KEY(day, hour))");
    }

    /**
     * 1.1 新增的充电会话表：插上电源到拔掉算一次。
     * 原始采样在高频模式下只留 48 小时，充电历史必须单独落表才能长期保留。
     */
    private void createCharge(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS charge(id INTEGER PRIMARY KEY AUTOINCREMENT," +
                " start_ts INTEGER, end_ts INTEGER, pct_start REAL, pct_end REAL, mah REAL," +
                " peak_mw REAL, avg_mw REAL, temp_max REAL, temp_min REAL, done INTEGER," +
                " plug INTEGER DEFAULT 0, volt_avg REAL DEFAULT 0)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_charge_start ON charge(start_ts)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // 升级只加表/加列，不动已有采样与排行数据；缺行的日汇总会自动退回扫原始表
        if (oldVersion < 2) createStats(db);
        if (oldVersion < 3) createCharge(db);
        if (oldVersion < 4) clampPeaks(db);
        if (oldVersion < 5) addChargeDetail(db);
        if (oldVersion < 6) addSampleMeta(db);
        if (oldVersion < 7) addDayMin(db);
    }

    /**
     * 1.4.1：day_stat 补一列「当天最低电量」。
     *
     * <p>原来只有 pct_start / pct_end，体检里的「深度放电」只能看当天结束时的电量：
     * 白天掉到 5%、晚上充满的日子会被算成「没深放」。这一列记的是当天出现过的最低值，
     * 与收尾电量无关。老数据补 0（未知），读取时退回 pct_end，不会把历史算错成 0 次。</p>
     */
    private void addDayMin(SQLiteDatabase db) {
        try {
            db.execSQL("ALTER TABLE day_stat ADD COLUMN min_pct REAL DEFAULT 0");
        } catch (Throwable ignored) {
        }
    }

    /**
     * 1.2.6 数据升级：采样表补上「电源类型」与「是否估算」两列。
     * 导出 CSV / JSON 时才能如实写出这一条是实测还是推算，而不是把估算值混在实测里。
     * 老数据补 0（未记录），读取时按「未知」处理。
     */
    private void addSampleMeta(SQLiteDatabase db) {
        try {
            db.execSQL("ALTER TABLE sample ADD COLUMN plug INTEGER DEFAULT 0");
        } catch (Throwable ignored) {
        }
        try {
            db.execSQL("ALTER TABLE sample ADD COLUMN est INTEGER DEFAULT 0");
        } catch (Throwable ignored) {
        }
    }

    /**
     * 1.1.3 数据升级：充电记录多了「电源类型」与「窗口平均电压」两列。
     * 电源类型区分 USB / 充电器 / 无线 / 底座，平均电压用来判断这一路电源到底给了多少伏；
     * 老记录补 0（未知），读取时按 0 处理成「未记录」，不会把历史数据弄脏。
     */
    private void addChargeDetail(SQLiteDatabase db) {
        try {
            db.execSQL("ALTER TABLE charge ADD COLUMN plug INTEGER DEFAULT 0");
        } catch (Throwable ignored) {
        }
        try {
            db.execSQL("ALTER TABLE charge ADD COLUMN volt_avg REAL DEFAULT 0");
        } catch (Throwable ignored) {
        }
    }

    /**
     * 1.1.2 数据修正：1.1/1.1.1 早期版本用单帧电流算峰值，偶发毛刺会把一次 USB 充电
     * 记成 46 W 甚至 67 W。超过 30 W 且高于该次均值 3 倍的峰值一律按"没测到"处理，
     * 避免详情页与近 30 天汇总长期显示一个假峰值；稳定快充的峰值贴近均值，不会被误删。
     */
    private void clampPeaks(SQLiteDatabase db) {
        db.execSQL("UPDATE charge SET peak_mw=0 WHERE peak_mw<0 OR (peak_mw>0 AND peak_mw>"
                + "max(" + Repo.PEAK_FLOOR_MW + ",avg_mw*3))");
    }
}
