package com.batteryscope.app.data;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

public class Db extends SQLiteOpenHelper {

    private static final String NAME = "batteryscope.db";
    private static final int VERSION = 1;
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
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS sample");
        db.execSQL("DROP TABLE IF EXISTS drain_daily");
        db.execSQL("DROP TABLE IF EXISTS comp_daily");
        db.execSQL("DROP TABLE IF EXISTS uid_cum");
        db.execSQL("DROP TABLE IF EXISTS meta");
        onCreate(db);
    }
}
