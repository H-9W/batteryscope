package com.batteryscope.app;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {

    private static SharedPreferences sp;

    public static final String K_THEME = "theme";            // -1 跟随 / 0 浅 / 1 深
    public static final String K_INTERVAL = "interval";      // 采样秒
    public static final String K_BLUR = "blur";              // 模糊强度 0..100
    public static final String K_OVERLAY = "overlay";        // 悬浮胶囊
    public static final String K_MODE = "shell_mode";        // auto / root / shizuku
    public static final String K_SERVICE = "service_on";
    public static final String K_MULTICORE = "multi_core";   // 多核验证（默认开）
    public static final String K_LAST_STATS = "last_stats";  // 上次解析 batterystats 的毫秒

    private Prefs() {
    }

    public static void init(Context c) {
        sp = c.getSharedPreferences("batteryscope", Context.MODE_PRIVATE);
    }

    public static int themeMode() {
        return sp.getInt(K_THEME, -1);
    }

    public static void themeMode(int v) {
        sp.edit().putInt(K_THEME, v).apply();
    }

    public static int interval() {
        return sp.getInt(K_INTERVAL, 60);
    }

    public static void interval(int v) {
        sp.edit().putInt(K_INTERVAL, v).apply();
    }

    public static int blur() {
        return sp.getInt(K_BLUR, 60);
    }

    public static void blur(int v) {
        sp.edit().putInt(K_BLUR, v).apply();
    }

    public static boolean overlay() {
        return sp.getBoolean(K_OVERLAY, false);
    }

    public static void overlay(boolean v) {
        sp.edit().putBoolean(K_OVERLAY, v).apply();
    }

    public static String shellMode() {
        return sp.getString(K_MODE, "auto");
    }

    public static void shellMode(String v) {
        sp.edit().putString(K_MODE, v).apply();
    }

    public static boolean serviceOn() {
        return sp.getBoolean(K_SERVICE, true);
    }

    public static void serviceOn(boolean v) {
        sp.edit().putBoolean(K_SERVICE, v).apply();
    }

    /** 多核验证默认开启，进入应用即生效 */
    public static boolean multiCore() {
        return sp.getBoolean(K_MULTICORE, true);
    }

    public static void multiCore(boolean v) {
        sp.edit().putBoolean(K_MULTICORE, v).apply();
    }

    public static long lastStats() {
        return sp.getLong(K_LAST_STATS, 0L);
    }

    public static void lastStats(long v) {
        sp.edit().putLong(K_LAST_STATS, v).apply();
    }
}
