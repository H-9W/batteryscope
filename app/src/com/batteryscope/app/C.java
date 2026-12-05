package com.batteryscope.app;

import android.graphics.Color;

/**
 * 设计令牌：ColorOS 15 的柔和浅色底 + ColorOS 16 的液态玻璃光斑配色。
 * 深浅两套色值集中在此，主题切换时整体重算。
 */
public final class C {

    public static boolean dark;

    // 背景与光斑
    public static int base1, base2;
    public static int blobA, blobB, blobC, blobD;
    public static int blobAlpha;

    // 品牌与语义色
    public static int accent, accentAlt, green, orange, red;

    // 文本
    public static int text, text2, text3;

    // 玻璃材质
    public static int glassFill, glassFillStrong, glassBorder, glassShadow, track, divider, chipOn, chipOnText;

    private C() {
    }

    public static void applyTheme(int mode) {
        // mode: -1 跟随系统 0 浅色 1 深色
        boolean d;
        if (mode == 0) {
            d = false;
        } else if (mode == 1) {
            d = true;
        } else {
            d = (App.ctx().getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        }
        setDark(d);
    }

    public static void setDark(boolean d) {
        dark = d;
        if (!d) {
            base1 = 0xFFF7F8FB;
            base2 = 0xFFEEF1F7;
            blobA = 0xFFC9DDFF;   // 蓝
            blobB = 0xFFC9F0E2;   // 青绿
            blobC = 0xFFFFE2D0;   // 暖橙
            blobD = 0xFFDCD8FF;   // 淡紫
            blobAlpha = 210;

            accent = 0xFF2B62FF;
            accentAlt = 0xFF6C8DFF;
            green = 0xFF11BE9A;
            orange = 0xFFFF8A3D;
            red = 0xFFFF5A5F;

            text = 0xFF0F1115;
            text2 = 0xFF5C6270;
            text3 = 0xFF8A909C;

            glassFill = 0x8CFFFFFF;        // 白 55%
            glassFillStrong = 0xC2FFFFFF;  // 白 76%
            glassBorder = 0xB3FFFFFF;
            glassShadow = 0x26182538;
            track = 0x1F101828;
            divider = 0x14101828;
            chipOn = 0xFF101828;
            chipOnText = 0xFFFFFFFF;
        } else {
            base1 = 0xFF07090D;
            base2 = 0xFF0B0E15;
            blobA = 0xFF12325C;
            blobB = 0xFF0E3A33;
            blobC = 0xFF3A2018;
            blobD = 0xFF241F4D;
            blobAlpha = 230;

            accent = 0xFF5B8CFF;
            accentAlt = 0xFF8AA9FF;
            green = 0xFF2BD9B0;
            orange = 0xFFFFA063;
            red = 0xFFFF7A7E;

            text = 0xFFF3F5FA;
            text2 = 0xFFA9AFC0;
            text3 = 0xFF737A8A;

            glassFill = 0x14FFFFFF;        // 白 8%
            glassFillStrong = 0x24FFFFFF;  // 白 14%
            glassBorder = 0x1FFFFFFF;
            glassShadow = 0x66000000;
            track = 0x26FFFFFF;
            divider = 0x14FFFFFF;
            chipOn = 0xFFEDF1FF;
            chipOnText = 0xFF0B1020;
        }
    }

    public static int withAlpha(int color, float a) {
        int al = (int) (Color.alpha(color) * a);
        if (a > 1f) al = 255;
        return (color & 0x00FFFFFF) | (al << 24);
    }

    public static int mix(int c1, int c2, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int a = (int) (Color.alpha(c1) + (Color.alpha(c2) - Color.alpha(c1)) * t);
        int r = (int) (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * t);
        int g = (int) (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * t);
        int b = (int) (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * t);
        return Color.argb(a, r, g, b);
    }

    /** 电量色：低电红、中段橙、正常品牌蓝、充电绿 */
    public static int levelColor(int level, boolean charging) {
        if (charging) return green;
        if (level <= 15) return red;
        if (level <= 30) return orange;
        return accent;
    }
}
