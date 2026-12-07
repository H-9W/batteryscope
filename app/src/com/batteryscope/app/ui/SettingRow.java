package com.batteryscope.app.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;

/**
 * 设置项行（1.3 新增）。
 *
 * <p>重设计设置页时抽出来的统一构件：左边一枚色块图标，中间标题 + 一句白话说明，
 * 右边放开关 / 状态 / 箭头。之前每一行都是手写的 LinearLayout，间距、字号、
 * 点击热区各不相同，一页里能出现五种「行」。</p>
 */
public final class SettingRow {

    private SettingRow() {
    }

    public static LinearLayout of(Context c, String glyph, int color,
                                  String title, String sub, View trailing) {
        LinearLayout row = Ui.row(c);
        row.setPadding(0, Ui.dp(9), 0, Ui.dp(9));
        // 1.3.5：行高统一。右边挂开关 / 小按钮 / 纯文字时高度会差一截，看着一行高一行矮
        row.setMinimumHeight(Ui.dp(54));

        LinearLayout iconBox = Ui.row(c);
        iconBox.setGravity(Gravity.CENTER);
        iconBox.setBackground(Shapes.round(C.withAlpha(color, C.dark ? 0.22f : 0.12f), 10));
        int g = Glyph.from(glyph);
        if (g >= 0) {
            // 1.3.5：图上不再是单个汉字，避免不同机型的字体回退把图标压歪
            iconBox.addView(new Glyph(c, g, color),
                    new LinearLayout.LayoutParams(Ui.dp(19), Ui.dp(19)));
        } else {
            TextView icon = Ui.tv(c, glyph, 13, Ui.SEMI, color);
            icon.setGravity(Gravity.CENTER);
            icon.setIncludeFontPadding(false);
            iconBox.addView(icon);
        }
        row.addView(iconBox, new LinearLayout.LayoutParams(Ui.dp(30), Ui.dp(30)));

        LinearLayout mid = Ui.column(c);
        mid.setPadding(Ui.dp(11), 0, Ui.dp(8), 0);
        mid.addView(Ui.tv(c, title, 13.5f, Ui.SEMI, C.text));
        if (sub != null && sub.length() > 0) {
            TextView s = Ui.tv(c, sub, 11, Ui.REG, C.text3);
            s.setLineSpacing(Ui.dpf(2.5f), 1f);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = Ui.dp(2);
            mid.addView(s, slp);
        }
        row.addView(mid, Ui.lpw(1f));
        if (trailing != null) row.addView(trailing);
        return row;
    }

    public static TextView value(Context c, String text) {
        TextView t = Ui.tv(c, text, 12, Ui.REG, C.text2);
        t.setGravity(Gravity.END);
        return t;
    }

    public static TextView arrow(Context c) {
        return Ui.tv(c, "›", 15, Ui.SEMI, C.accent);
    }

    public static TextView pill(Context c, String text, int color) {
        TextView t = Ui.tv(c, text, 10.5f, Ui.SEMI, color);
        t.setPadding(Ui.dp(9), Ui.dp(4), Ui.dp(9), Ui.dp(4));
        t.setBackground(Shapes.round(C.withAlpha(color, C.dark ? 0.20f : 0.12f), 11));
        return t;
    }
}
