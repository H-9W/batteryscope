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
    // 1.2.1：上一次导出的报告（应用内留一份副本，方便直接打开看，不用去文件管理器找）
    public static final String K_LAST_HTML_NAME = "last_html_name";
    public static final String K_LAST_HTML_AT = "last_html_at";
    public static final String K_LAST_HTML_SIZE = "last_html_size";
    // 1.2.4：手动锁定常规模式——不调用 su / Shizuku，方便对比与省电，也方便验证常规链路
    public static final String K_FORCE_BASE = "force_base";
    // 1.3：双引擎检测（自研 + 第三方），以及采纳哪一路做主显示
    public static final String K_DUAL = "dual_engine";
    public static final String K_PRIMARY = "primary_engine";
    // 1.3.1：在线更新（GitHub Releases）—— 自动检查开关、上次检查时间、跳过的版本
    public static final String K_UPD_AUTO = "update_auto";
    public static final String K_UPD_AT = "update_last_check";
    public static final String K_UPD_SKIP = "update_skip_tag";
    // 1.3.4：电量提醒 —— 低电量阈值、充满提醒、开关（提醒时机由服务自己算，不落盘）
    public static final String K_ALERT = "alert_on";
    public static final String K_ALERT_LOW = "alert_low";
    public static final String K_ALERT_FULL = "alert_full";

    private Prefs() {
    }

    public static void init(Context c) {
        sp = c.getSharedPreferences("batteryscope", Context.MODE_PRIVATE);
    }

    public static int themeMode() {
        // 1.3.5 修复：老版本里主题存的是 0/1/2，新版本用 -1/0/1。
        // 直接拿老值去索引长度为 3 的文案数组会越界闪退（切主题时重建设置页就会崩），这里统一收敛。
        int v = sp.getInt(K_THEME, -1);
        return v > 1 ? 1 : (v < -1 ? -1 : v);
    }

    public static void themeMode(int v) {
        sp.edit().putInt(K_THEME, v > 1 ? 1 : (v < -1 ? -1 : v)).apply();
    }

    public static int interval() {
        return sp.getInt(K_INTERVAL, 60);
    }

    public static void interval(int v) {
        sp.edit().putInt(K_INTERVAL, v).apply();
    }

    // 1.2.2：模糊强度已从设置移除，固定为 Backdrop.FIXED_STRENGTH，不再读写该键。

    public static boolean overlay() {
        return sp.getBoolean(K_OVERLAY, false);
    }

    public static boolean forceBase() {
        return sp.getBoolean(K_FORCE_BASE, false);
    }

    public static void forceBase(boolean v) {
        sp.edit().putBoolean(K_FORCE_BASE, v).apply();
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

    // ---------------------------------------------------------- 1.3 双引擎

    /** 第三方引擎默认开启：两套独立实现互校，关掉后只用自研引擎 */
    public static boolean dualEngine() {
        return sp.getBoolean(K_DUAL, true);
    }

    public static void dualEngine(boolean v) {
        sp.edit().putBoolean(K_DUAL, v).apply();
    }

    /** 0 自动（按自评）/ 1 自研优先 / 2 第三方优先 */
    public static int primaryEngine() {
        return sp.getInt(K_PRIMARY, 0);
    }

    public static void primaryEngine(int v) {
        sp.edit().putInt(K_PRIMARY, v).apply();
    }

    // ---------------------------------------------------------- 1.3.1 在线更新

    /** 启动后自动检查 GitHub 新版本，默认开 */
    public static boolean updateAuto() {
        return sp.getBoolean(K_UPD_AUTO, true);
    }

    public static void updateAuto(boolean v) {
        sp.edit().putBoolean(K_UPD_AUTO, v).apply();
    }

    public static long updateLastCheck() {
        return sp.getLong(K_UPD_AT, 0L);
    }

    public static void updateLastCheck(long v) {
        sp.edit().putLong(K_UPD_AT, v).apply();
    }

    /** 用户点了「跳过这个版本」，同一个 tag 不再自动弹窗 */
    public static String updateSkip() {
        return sp.getString(K_UPD_SKIP, "");
    }

    public static void updateSkip(String tag) {
        sp.edit().putString(K_UPD_SKIP, tag == null ? "" : tag).apply();
    }

    public static long lastStats() {
        return sp.getLong(K_LAST_STATS, 0L);
    }

    public static void lastStats(long v) {
        sp.edit().putLong(K_LAST_STATS, v).apply();
    }

    // ---------------------------------------------------------- 1.3.4 电量提醒

    /** 电量提醒总开关，默认开 */
    public static boolean alertOn() {
        return sp.getBoolean(K_ALERT, true);
    }

    public static void alertOn(boolean v) {
        sp.edit().putBoolean(K_ALERT, v).apply();
    }

    /** 低电量阈值（%），默认 20 */
    public static int alertLow() {
        return sp.getInt(K_ALERT_LOW, 20);
    }

    public static void alertLow(int v) {
        sp.edit().putInt(K_ALERT_LOW, v).apply();
    }

    /** 充到 90% 时提醒一次「可以拔了」，默认开 */
    public static boolean alertFull() {
        return sp.getBoolean(K_ALERT_FULL, true);
    }

    public static void alertFull(boolean v) {
        sp.edit().putBoolean(K_ALERT_FULL, v).apply();
    }

    // ---------------------------------------------------------- 上次导出的报告

    public static void lastHtml(String name, long at, long size) {
        sp.edit().putString(K_LAST_HTML_NAME, name)
                .putLong(K_LAST_HTML_AT, at)
                .putLong(K_LAST_HTML_SIZE, size)
                .apply();
    }

    public static String lastHtmlName() {
        return sp.getString(K_LAST_HTML_NAME, "");
    }

    public static long lastHtmlAt() {
        return sp.getLong(K_LAST_HTML_AT, 0L);
    }

    public static long lastHtmlSize() {
        return sp.getLong(K_LAST_HTML_SIZE, 0L);
    }

    public static void clearLastHtml() {
        sp.edit().remove(K_LAST_HTML_NAME).remove(K_LAST_HTML_AT).remove(K_LAST_HTML_SIZE).apply();
    }
}
