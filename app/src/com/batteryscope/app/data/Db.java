package com.batteryscope.app.data;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

public class Db extends SQLiteOpenHelper {

    private static final String NAME = "batteryscope.db";
    private static final int VERSION = 2;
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
                " cur INTEGER, temp INTEGER, cc INTEGER, pw INTEGER, chg INTEGER, scr INTEGER, pkg TEXT)");
        db.execSQL("CREATE TABLE drain_daily(day TEXT, uid INTEGER, pkg TEXT, mah REAL," +
                " PRIMARY KEY(day, uid))");
        db.execSQL("CREATE TABLE comp_daily(day TEXT, comp TEXT, mah REAL, PRIMARY KEY(day, comp))");
        db.execSQL("CREATE TABLE uid_cum(uid INTEGER PRIMARY KEY, mah REAL, ts INTEGER)");
        db.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)");
        db.execSQL("CREATE INDEX idx_sample_ts ON sample(ts)");
        createStats(db);
    }

    /**
     * 1.0.3 新增的增量统计表：
     * day_stat / hour_stat 由每次采样直接累加，日汇总与小时分布不必再扫全表。
     * 否则 1 秒采样时一天 8.6 万行，30 天窗口的聚合会慢到无法在 UI 线程跑。
     */
    private void createStats(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS day_stat(day TEXT PRIMARY KEY, mah REAL," +
                " pct_start REAL, pct_end REAL, samples INTEGER, updated INTEGER)");
        db.execSQL("CREATE TABLE IF NOT EXISTS hour_stat(day TEXT, hour INTEGER, mah REAL," +
                " samples INTEGER, PRIMARY KEY(day, hour))");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            // 只加表，不动已有采样数据；历史日汇总在缺行时自动退回扫原始表
            createStats(db);
            return;
        }
        db.execSQL("DROP TABLE IF EXISTS sample");
        db.execSQL("DROP TABLE IF EXISTS drain_daily");
        db.execSQL("DROP TABLE IF EXISTS comp_daily");
        db.execSQL("DROP TABLE IF EXISTS uid_cum");
        db.execSQL("DROP TABLE IF EXISTS meta");
        db.execSQL("DROP TABLE IF EXISTS day_stat");
        db.execSQL("DROP TABLE IF EXISTS hour_stat");
        onCreate(db);
    }
}
