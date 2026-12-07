package com.batteryscope.app.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batteryscope.app.C;
import com.batteryscope.app.Fmt;
import com.batteryscope.app.Ui;
import com.batteryscope.app.data.Snap;
import com.batteryscope.app.engine.Fusion;
import com.batteryscope.app.engine.Meter;

/**
 * 电池信息卡（1.3 重构）。
 *
 * <p>旧版是一串 infoRow：电压、电流、温度、容量、健康度平铺，读的人得自己在脑子里拼。
 * 新版把「此刻在发生什么」和「这块电池本身怎么样」分成两层：</p>
 * <ul>
 *   <li>上层三块大数字：电压 / 电流 / 温度，各自标出这一帧来自哪套引擎、是不是估算；</li>
 *   <li>中间一行功率：双引擎交叉采纳后的值 + 这一帧的测量方法；</li>
 *   <li>下层电池档案：容量、健康度、循环、技术、系统状态，每项带一句白话。</li>
 * </ul>
 * <p>数据由 {@link Snap} + {@link Fusion.Dual} 注入，不再由页面自己拼字符串。</p>
 */
public class BatteryInfoCard extends GlassCard {

    public final TextView vVolt, vCur, vTemp, vPower, vLevel, vFull, vDesign,
            vHealth, vCycle, vTech, vStatus, vSysHealth;
    public final TextView tHealthSub, tSysSub, tFullSub, tCycleSub, vSource, vMethod;

    public BatteryInfoCard(Context c) {
        super(c);
        radius(26);
        int p = Ui.dp(16);
        setPadding(p, p, p, p);

        LinearLayout header = Ui.row(c);
        header.addView(Ui.tv(c, "电池信息", 15, Ui.SEMI, C.text));
        header.addView(new View(c), Ui.lpw(1));
        vSource = Ui.tv(c, "等待引擎", 10.5f, Ui.SEMI, C.text3);
        vSource.setPadding(Ui.dp(9), Ui.dp(4), Ui.dp(9), Ui.dp(4));
        vSource.setBackground(Shapes.round(C.withAlpha(C.text3, 0.12f), 11));
        header.addView(vSource);
        addView(header);

        LinearLayout tiles = Ui.row(c);
        tiles.setPadding(0, Ui.dp(12), 0, Ui.dp(4));
        vVolt = tile(tiles, "实时电压", "端电压");
        vCur = tile(tiles, "实时电流", "放电为正");
        vTemp = tile(tiles, "电池温度", "电芯温度");
        addView(tiles);

        vMethod = Ui.tv(c, "--", 10.5f, Ui.REG, C.text3);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = Ui.dp(2);
        addView(vMethod, mlp);

        addView(divider());

        vPower = Ui.value(c, "--", 15);
        addView(row("实时功率", vPower, C.text2));

        vLevel = Ui.value(c, "--", 13);
        addView(row("当前电量", vLevel, C.text2));

        addView(divider());

        vFull = Ui.value(c, "--", 13);
        tFullSub = Ui.tv(c, "现在最多能装多少电", 10.5f, Ui.REG, C.text3);
        addView(subRow("满充容量", tFullSub, vFull));

        vDesign = Ui.value(c, "--", 13);
        addView(row("设计容量", vDesign, C.text2));

        vHealth = Ui.value(c, "--", 13);
        tHealthSub = Ui.tv(c, "满充容量 ÷ 设计容量", 10.5f, Ui.REG, C.text3);
        addView(subRow("容量健康度", tHealthSub, vHealth));

        vSysHealth = Ui.value(c, "--", 13);
        tSysSub = Ui.tv(c, "安全等级，不等于容量", 10.5f, Ui.REG, C.text3);
        addView(subRow("系统状态", tSysSub, vSysHealth));

        vCycle = Ui.value(c, "--", 13);
        tCycleSub = Ui.tv(c, "完整充放一次算一次", 10.5f, Ui.REG, C.text3);
        addView(subRow("循环次数", tCycleSub, vCycle));

        addView(divider());

        vTech = Ui.value(c, "--", 13);
        addView(row("电池技术", vTech, C.text2));
        vStatus = Ui.value(c, "--", 13);
        addView(row("电池状态", vStatus, C.text2));
    }

    /** 注入这一帧：三块大数字 + 功率 + 引擎来源 */
    public void bind(Snap s, Fusion.Dual d) {
        if (s == null) return;
        Meter a = d == null ? null : d.self;
        Meter b = d == null ? null : d.third;
        boolean dual = b != null && b.valid() && a != null && a.valid();

        int volt = s.voltMv;
        int cur = s.curUa;
        boolean vEst = s.voltEst;
        boolean cEst = s.curEst;
        if (d != null && d.hasPower()) {
            if (d.finalVoltMv > 0) {
                volt = d.finalVoltMv;
                vEst = d.finalVoltEst;
            }
            cur = d.finalCurUa;
            cEst = d.finalCurEst;
        }
        vVolt.setText((vEst ? "≈" : "") + Fmt.volt(volt));
        vCur.setText((cEst ? "≈" : "") + Fmt.current(cur));
        vTemp.setText(Fmt.temp(s.tempTenth));
        vPower.setText(d != null && d.hasPower() ? Fmt.power(d.watt())
                : (s.powerMw > 0 ? Fmt.power(s.watt()) : "--"));
        vLevel.setText(Math.round(s.levelPct()) + "%");

        if (d == null) {
            vSource.setText("单引擎");
            vSource.setTextColor(C.text3);
            vSource.setBackground(Shapes.round(C.withAlpha(C.text3, 0.12f), 11));
            vMethod.setText("尚未完成双引擎采样");
        } else {
            int color;
            switch (d.verdict) {
                case Fusion.AGREE:
                    color = C.green;
                    break;
                case Fusion.MINOR:
                    color = C.orange;
                    break;
                case Fusion.CLASH:
                    color = C.red;
                    break;
                case Fusion.SELF_ONLY:
                case Fusion.THIRD_ONLY:
                    color = C.orange;
                    break;
                default:
                    color = C.text3;
            }
            vSource.setText(dual ? d.title + " Δ" + d.powerDeltaPct + "%" : d.title);
            vSource.setTextColor(color);
            vSource.setBackground(Shapes.round(C.withAlpha(color, C.dark ? 0.20f : 0.12f), 11));

            StringBuilder sb = new StringBuilder();
            if (a != null) sb.append("自研：").append(a.method);
            if (b != null && b.valid()) sb.append("　第三方：").append(b.method);
            if (d.takenFrom >= 0) {
                sb.append("　采纳：").append(d.takenFrom == 0 ? "自研" : "第三方");
            }
            vMethod.setText(sb.toString());
        }
    }

    // ------------------------------------------------------------ 布局小件

    private TextView tile(LinearLayout box, String label, String sub) {
        LinearLayout col = Ui.column(getContext());
        TextView v = Ui.value(getContext(), "--", 20);
        v.setSingleLine(true);
        v.setAutoSizeTextTypeUniformWithConfiguration(13, 20, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        col.addView(v);
        TextView l = Ui.tv(getContext(), label, 11, Ui.REG, C.text3);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(2);
        col.addView(l, lp);
        TextView s = Ui.tv(getContext(), sub, 9.5f, Ui.REG, C.withAlpha(C.text3, 0.8f));
        col.addView(s);
        box.addView(col, Ui.lpw(1f));
        return v;
    }

    private LinearLayout row(String label, TextView value, int labelColor) {
        LinearLayout r = Ui.row(getContext());
        r.setPadding(0, Ui.dp(7), 0, Ui.dp(7));
        r.addView(Ui.tv(getContext(), label, 13, Ui.REG, labelColor));
        r.addView(new View(getContext()), Ui.lpw(1));
        value.setGravity(Gravity.END);
        r.addView(value);
        return r;
    }

    private LinearLayout subRow(String label, TextView sub, TextView value) {
        LinearLayout r = Ui.row(getContext());
        r.setPadding(0, Ui.dp(6), 0, Ui.dp(6));
        LinearLayout c = Ui.column(getContext());
        c.addView(Ui.tv(getContext(), label, 13, Ui.REG, C.text2));
        c.addView(sub);
        r.addView(c, Ui.lpw(1));
        value.setGravity(Gravity.END);
        r.addView(value);
        return r;
    }

    private View divider() {
        View v = new View(getContext());
        v.setBackgroundColor(C.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.topMargin = Ui.dp(9);
        lp.bottomMargin = Ui.dp(3);
        v.setLayoutParams(lp);
        return v;
    }
}
