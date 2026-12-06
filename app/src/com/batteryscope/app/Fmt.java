package com.batteryscope.app;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class Fmt {

    private static final SimpleDateFormat HM = new SimpleDateFormat("HH:mm", Locale.CHINA);
    private static final SimpleDateFormat DAY = new SimpleDateFormat("MM-dd", Locale.CHINA);
    private static final SimpleDateFormat FULL = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);

    private Fmt() {
    }

    public static String hm(long ts) {
        return HM.format(new Date(ts));
    }

    public static String day(long ts) {
        return DAY.format(new Date(ts));
    }

    public static String full(long ts) {
        return FULL.format(new Date(ts));
    }

    /** 功率：W，保留两位；<1W 时用 mW；<1mW 时用 µW */
    public static String power(double watt) {
        double aw = Math.abs(watt);
        if (aw >= 1.0) return String.format(Locale.US, "%.2f W", aw);
        if (aw >= 0.001) return Math.round(aw * 1000) + " mW";
        return Math.round(aw * 1_000_000) + " µW";
    }

    public static String volt(int mv) {
        if (mv <= 0 || mv > 60000) return "--";
        return String.format(Locale.US, "%.2f V", mv / 1000.0);
    }

    public static String temp(int tenth) {
        return String.format(Locale.US, "%.1f ℃", tenth / 10.0);
    }

    public static String current(int ua) {
        int ma = Math.abs(ua) / 1000;
        if (ma >= 1000) return String.format(Locale.US, "%.2f A", ma / 1000.0);
        return ma + " mA";
    }

    /** 毫安时：>=1000 显示 Ah；不足 1 mAh 保留一位小数，避免排行里全是 0 */
    public static String mah(double mah) {
        double v = Math.abs(mah);
        if (v >= 1000) return String.format(Locale.US, "%.2f Ah", v / 1000.0);
        if (v > 0 && v < 1) return String.format(Locale.US, "%.1f mAh", v);
        return String.format(Locale.US, "%.0f mAh", v);
    }

    public static String dur(long ms) {
        if (ms <= 0) return "--";
        long min = ms / 60000;
        long h = min / 60;
        long m = min % 60;
        if (h > 0) return h + " 小时 " + m + " 分";
        if (min <= 0) return "不足 1 分钟";
        return min + " 分钟";
    }

    public static String pct(double v) {
        if (v >= 10) return String.format(Locale.US, "%.0f%%", v);
        return String.format(Locale.US, "%.1f%%", v);
    }
}
