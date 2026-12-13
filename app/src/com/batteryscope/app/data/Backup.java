package com.batteryscope.app.data;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import com.batteryscope.app.Prefs;
import com.batteryscope.app.Version;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 数据备份与恢复（1.1）。
 *
 * 备份的是"长期有用"的聚合数据：日/小时汇总、应用排行、组件占比、UID 基线、充电记录，
 * 再加上当前偏好。逐秒原始采样不备份 —— 1 秒采样两天就是十几万行，体积大且信息已被日汇总覆盖。
 *
 * 文件落到「下载/电量检测导出/」，与 HTML 报告同一个文件夹，JSON 明文，便于自己查看与迁移。
 */
public final class Backup {

    public static final String FOLDER = "电量检测导出";
    /** 1.1.3 起 schema=2：充电记录多了 plug / volt_avg 两个字段，导入端仍兼容 schema=1 */
    private static final int SCHEMA = 2;

    private Backup() {
    }

    // ---------------------------------------------------------------- 导出

    public static String write(Context c) throws IOException {
        SQLiteDatabase db = Db.get(c).getReadableDatabase();
        JSONObject root = new JSONObject();
        try {
            root.put("app", "电量检测系统");
            root.put("schema", SCHEMA);
            root.put("version", Version.NAME);
            root.put("exported", System.currentTimeMillis());
            root.put("device", Build.MANUFACTURER + " " + Build.MODEL);

            JSONObject p = new JSONObject();
            p.put("interval", Prefs.interval());
            // 1.2.2：模糊强度已固定，不再导出该字段（旧备份里带 blur 也会被忽略）
            p.put("theme", Prefs.themeMode());
            p.put("multiCore", Prefs.multiCore());
            p.put("overlay", Prefs.overlay());
            root.put("prefs", p);

            root.put("day_stat", table(db,
                    "SELECT day,mah,pct_start,pct_end,samples,updated,min_pct FROM day_stat ORDER BY day",
                    new String[]{"day", "mah", "pct_start", "pct_end", "samples", "updated", "min_pct"}));
            root.put("hour_stat", table(db,
                    "SELECT day,hour,mah,samples FROM hour_stat ORDER BY day,hour",
                    new String[]{"day", "hour", "mah", "samples"}));
            root.put("drain_daily", table(db,
                    "SELECT day,uid,pkg,mah FROM drain_daily ORDER BY day",
                    new String[]{"day", "uid", "pkg", "mah"}));
            root.put("comp_daily", table(db,
                    "SELECT day,comp,mah FROM comp_daily ORDER BY day",
                    new String[]{"day", "comp", "mah"}));
            root.put("uid_cum", table(db,
                    "SELECT uid,mah,ts FROM uid_cum",
                    new String[]{"uid", "mah", "ts"}));
            root.put("charge", table(db,
                    "SELECT start_ts,end_ts,pct_start,pct_end,mah,peak_mw,avg_mw,temp_max,temp_min,"
                            + "done,plug,volt_avg FROM charge ORDER BY start_ts",
                    new String[]{"start_ts", "end_ts", "pct_start", "pct_end", "mah", "peak_mw",
                            "avg_mw", "temp_max", "temp_min", "done", "plug", "volt_avg"}));
        } catch (Exception e) {
            throw new IOException("组装备份失败：" + e.getMessage());
        }

        String stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss").format(LocalDateTime.now());
        String name = "电量检测备份-" + stamp + ".json";
        byte[] bytes;
        try {
            bytes = root.toString(2).getBytes(Charset.forName("UTF-8"));
        } catch (Exception e) {
            throw new IOException("序列化备份失败：" + e.getMessage());
        }

        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + File.separator + FOLDER);
            ContentResolver cr = c.getContentResolver();
            Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new IOException("无法在下载目录创建备份文件");
            OutputStream os = cr.openOutputStream(uri);
            if (os == null) throw new IOException("无法写入备份文件");
            os.write(bytes);
            os.flush();
            os.close();
            return "下载/" + FOLDER + "/" + name;
        }
        File dir = new File(c.getExternalFilesDir(null), FOLDER);
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("无法创建目录");
        File f = new File(dir, name);
        FileOutputStream fos = new FileOutputStream(f);
        fos.write(bytes);
        fos.flush();
        fos.close();
        return f.getAbsolutePath();
    }

    private static JSONArray table(SQLiteDatabase db, String sql, String[] keys) throws Exception {
        JSONArray arr = new JSONArray();
        Cursor c = db.rawQuery(sql, null);
        while (c.moveToNext()) {
            JSONObject o = new JSONObject();
            for (int i = 0; i < keys.length; i++) {
                switch (c.getType(i)) {
                    case Cursor.FIELD_TYPE_INTEGER:
                        o.put(keys[i], c.getLong(i));
                        break;
                    case Cursor.FIELD_TYPE_FLOAT:
                        o.put(keys[i], c.getDouble(i));
                        break;
                    case Cursor.FIELD_TYPE_NULL:
                        o.put(keys[i], JSONObject.NULL);
                        break;
                    default:
                        o.put(keys[i], c.getString(i));
                }
            }
            arr.put(o);
        }
        c.close();
        return arr;
    }

    // ---------------------------------------------------------------- 导入

    /** 返回导入了多少行聚合记录 */
    public static int restore(Context c, Uri uri) throws Exception {
        String text = readAll(c, uri);
        JSONObject root = new JSONObject(text);
        if (!"电量检测系统".equals(root.optString("app"))) {
            throw new IOException("不是本应用导出的备份文件");
        }
        int schema = root.optInt("schema", 0);
        if (schema <= 0 || schema > SCHEMA) {
            throw new IOException("备份版本不受支持（schema=" + schema + "）");
        }

        SQLiteDatabase db = Db.get(c).getWritableDatabase();
        int n = 0;
        db.beginTransaction();
        try {
            db.delete("day_stat", null, null);
            db.delete("hour_stat", null, null);
            db.delete("drain_daily", null, null);
            db.delete("comp_daily", null, null);
            db.delete("uid_cum", null, null);
            db.delete("charge", null, null);

            n += insert(db, root.optJSONArray("day_stat"), "day_stat",
                    new String[]{"day", "mah", "pct_start", "pct_end", "samples", "updated", "min_pct"});
            n += insert(db, root.optJSONArray("hour_stat"), "hour_stat",
                    new String[]{"day", "hour", "mah", "samples"});
            n += insert(db, root.optJSONArray("drain_daily"), "drain_daily",
                    new String[]{"day", "uid", "pkg", "mah"});
            n += insert(db, root.optJSONArray("comp_daily"), "comp_daily",
                    new String[]{"day", "comp", "mah"});
            n += insert(db, root.optJSONArray("uid_cum"), "uid_cum",
                    new String[]{"uid", "mah", "ts"});
            n += insert(db, root.optJSONArray("charge"), "charge",
                    new String[]{"start_ts", "end_ts", "pct_start", "pct_end", "mah", "peak_mw",
                            "avg_mw", "temp_max", "temp_min", "done", "plug", "volt_avg"});
            // 导入的是旧版本备份时，峰值可能带着早期算法的毛刺，这里顺手抹平
            db.execSQL("UPDATE charge SET peak_mw=0 WHERE peak_mw<0 OR (peak_mw>0 AND peak_mw>"
                    + "max(" + Repo.PEAK_FLOOR_MW + ",avg_mw*3))");
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return n;
    }

    private static int insert(SQLiteDatabase db, JSONArray arr, String table, String[] keys) {
        if (arr == null) return 0;
        int n = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            ContentValues v = new ContentValues();
            for (String k : keys) {
                if (!o.has(k)) continue;
                Object val = o.opt(k);
                if (val == null || val == JSONObject.NULL) continue;
                if (val instanceof Number) {
                    double d = ((Number) val).doubleValue();
                    // 整型列不能塞 double，按"有没有小数"判断
                    if (d == Math.rint(d) && Math.abs(d) < 9.0e15) {
                        v.put(k, (long) d);
                    } else {
                        v.put(k, d);
                    }
                } else {
                    v.put(k, String.valueOf(val));
                }
            }
            if (v.size() == 0) continue;
            db.insertWithOnConflict(table, null, v, SQLiteDatabase.CONFLICT_REPLACE);
            n++;
        }
        return n;
    }

    private static String readAll(Context c, Uri uri) throws IOException {
        InputStream is = c.getContentResolver().openInputStream(uri);
        if (is == null) throw new IOException("无法读取备份文件");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int r;
        while ((r = is.read(buf)) > 0) bos.write(buf, 0, r);
        is.close();
        return new String(bos.toByteArray(), Charset.forName("UTF-8"));
    }
}
