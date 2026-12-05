package com.batteryscope.app.ui;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import com.batteryscope.app.C;
import com.batteryscope.app.Prefs;
import com.batteryscope.app.Ui;
import com.batteryscope.app.core.Shell;
import com.batteryscope.app.core.ShizukuBridge;
import com.batteryscope.app.data.BatteryReader;

public class SettingsPage extends Page {

    private LinearLayout actBox;
    private LinearLayout dataBox;
    private TextView blurVal;

    private static final String[] INTERVALS = {"1 秒", "5 秒", "10 秒", "1 分钟"};
    private static final int[] INTERVAL_SEC = {1, 5, 10, 60};
    private static final String[] THEMES = {"跟随系统", "浅色", "深色"};

    public SettingsPage(MainActivity h) {
        super(h);
    }

    @Override
    public void build() {
        header("设置", "激活通道 · 采样 · 外观 · 数据");

        // ---------------- 激活
        section("数据通道", "只读命令");
        GlassCard act = card(26, 16);
        actBox = Ui.column(ctx);
        act.addView(actBox);
        add(act, 0);

        // ---------------- 采样与外观
        section("采样与外观", null);
        GlassCard app = card(26, 16);

        LinearLayout ir = Ui.row(ctx);
        ir.addView(Ui.tv(ctx, "采样间隔", 13, Ui.REG, C.text2));
        View f1 = new View(ctx);
        ir.addView(f1, Ui.lpw(1));
        app.addView(ir);

        Chips ic = new Chips(ctx);
        ic.setup(INTERVALS, intervalIndex(), new Chips.OnPick() {
            @Override
            public void onPick(int index) {
                Prefs.interval(INTERVAL_SEC[index]);
                host.restartSampling();
            }
        });
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(40));
        ilp.topMargin = Ui.dp(8);
        app.addView(ic, ilp);

        app.addView(divider());

        LinearLayout br = Ui.row(ctx);
        br.addView(Ui.tv(ctx, "玻璃模糊强度", 13, Ui.REG, C.text2));
        View f2 = new View(ctx);
        br.addView(f2, Ui.lpw(1));
        blurVal = Ui.tv(ctx, Prefs.blur() + "%", 12.5f, Ui.SEMI, C.accent);
        br.addView(blurVal);
        app.addView(br);

        SeekBar sb = new SeekBar(ctx);
        sb.setMax(100);
        sb.setProgress(Prefs.blur());
        sb.setPadding(0, Ui.dp(6), 0, 0);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                blurVal.setText(p + "%");
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                Prefs.blur(seekBar.getProgress());
                host.refreshBackdrop();
            }
        });
        app.addView(sb);

        app.addView(divider());

        LinearLayout tr = Ui.row(ctx);
        tr.addView(Ui.tv(ctx, "主题", 13, Ui.REG, C.text2));
        View f3 = new View(ctx);
        tr.addView(f3, Ui.lpw(1));
        app.addView(tr);
        Chips tc = new Chips(ctx);
        tc.setup(THEMES, Prefs.themeMode() + 1, new Chips.OnPick() {
            @Override
            public void onPick(int index) {
                host.applyThemeMode(index - 1);
            }
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(40));
        tlp.topMargin = Ui.dp(8);
        app.addView(tc, tlp);

        app.addView(divider());

        LinearLayout or = Ui.row(ctx);
        LinearLayout oc = Ui.column(ctx);
        oc.addView(Ui.tv(ctx, "桌面悬浮监控", 13, Ui.SEMI, C.text));
        TextView osub = Ui.tv(ctx, "在屏幕边缘显示电量 / 功率 / 温度胶囊", 11.5f, Ui.REG, C.text3);
        oc.addView(osub);
        or.addView(oc, Ui.lpw(1));
        Switch sw = new Switch(ctx);
        sw.setChecked(Prefs.overlay());
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean v) {
                host.setOverlay(v);
            }
        });
        or.addView(sw);
        app.addView(or);

        app.addView(divider());

        LinearLayout ur = Ui.row(ctx);
        LinearLayout uc = Ui.column(ctx);
        uc.addView(Ui.tv(ctx, "使用情况访问权限", 13, Ui.SEMI, C.text));
        TextView usub = Ui.tv(ctx, "用于识别前台应用，把耗电归到正在用的 App", 11.5f, Ui.REG, C.text3);
        uc.addView(usub);
        ur.addView(uc, Ui.lpw(1));
        TextView ubtn = smallButton(BatteryReader.hasUsageAccess(ctx) ? "已授权" : "去授权", false,
                new Runnable() {
                    @Override
                    public void run() {
                        host.openUsageAccess();
                    }
                });
        ur.addView(ubtn);
        app.addView(ur);
        add(app, 10);

        // ---------------- 数据
        section("数据", null);
        GlassCard dc = card(26, 16);
        dataBox = Ui.column(ctx);
        dc.addView(dataBox);
        LinearLayout btns = Ui.row(ctx);
        TextView exp = smallButton("导出 CSV", true, new Runnable() {
            @Override
            public void run() {
                host.exportCsv();
            }
        });
        TextView clr = smallButton("清空数据", false, new Runnable() {
            @Override
            public void run() {
                confirmClear();
            }
        });
        LinearLayout.LayoutParams e1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        e1.rightMargin = Ui.dp(8);
        btns.addView(exp, e1);
        btns.addView(clr);
        LinearLayout.LayoutParams bpl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bpl.topMargin = Ui.dp(8);
        dc.addView(btns, bpl);
        add(dc, 0);

        // ---------------- 口径说明
        section("统计口径", null);
        GlassCard sc = card(24, 16);
        TextView s1 = Ui.tv(ctx, "· 损耗量：优先取电荷计数器（charge_counter）差值的绝对值；"
                + "无该节点时按电流积分累加。\n"
                + "· 实时功率：电压 × 电流，按充放电状态展示，充电时符号为负。\n"
                + "· 应用排行：读取系统 batterystats 中按 UID 的估算耗电，每 10 分钟做一次差分，"
                + "按日累积；1/7/15/30 天为窗口求和。\n"
                + "· 组件占比：屏幕、处理器、待机、无线（Wi-Fi+数据）来自同一份系统数据。\n"
                + "· 电池健康：满充容量 / 设计容量，需要 Root 读取 sysfs。\n"
                + "· 所有命令均为只读（dumpsys / cat），不修改系统任何设置。", 12, Ui.REG, C.text2);
        s1.setLineSpacing(Ui.dpf(5), 1f);
        sc.addView(s1);
        add(sc, 0);

        // ---------------- 关于
        section("关于", null);
        GlassCard ac = card(24, 16);
        ac.addView(infoRow("应用", Ui.value(ctx, "电量检测系统 " + com.batteryscope.app.Version.NAME, 13)));
        ac.addView(infoRow("版本", Ui.value(ctx, com.batteryscope.app.Version.TAG
                + "（versionCode " + com.batteryscope.app.Version.CODE + "）", 13)));
        ac.addView(infoRow("更新时间", Ui.value(ctx, com.batteryscope.app.Version.DATE, 13)));
        ac.addView(infoRow("包名", Ui.value(ctx, "com.batteryscope.app", 13)));
        ac.addView(infoRow("通道", Ui.value(ctx, Shell.mode() == Shell.Mode.ROOT ? "Root"
                : (Shell.mode() == Shell.Mode.SHIZUKU ? "Shizuku" : "未激活"), 13)));
        add(ac, 0);

        // ---------------- 版本历史
        section("版本历史", null);
        GlassCard hc = card(24, 16);
        LinearLayout vh = Ui.row(ctx);
        TextView vtag = Ui.tv(ctx, com.batteryscope.app.Version.TAG, 15, Ui.SEMI, C.text);
        vh.addView(vtag);
        vh.addView(new View(ctx), Ui.lpw(1));
        TextView vdate = Ui.tv(ctx, com.batteryscope.app.Version.DATE + " 更新", 12, Ui.REG, C.text3);
        vh.addView(vdate);
        hc.addView(vh);

        StringBuilder vlog = new StringBuilder();
        for (int i = 0; i < com.batteryscope.app.Version.CHANGES.length; i++) {
            if (i > 0) vlog.append('\n');
            vlog.append("· ").append(com.batteryscope.app.Version.CHANGES[i]);
        }
        TextView vbody = Ui.tv(ctx, vlog.toString(), 12, Ui.REG, C.text2);
        vbody.setLineSpacing(Ui.dpf(5), 1f);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = Ui.dp(8);
        hc.addView(vbody, vlp);
        add(hc, 0);

        rebuildActivation();
        rebuildData();
    }

    @Override
    public void onShow() {
        rebuildActivation();
        rebuildData();
    }

    private int intervalIndex() {
        int v = Prefs.interval();
        if (v <= 1) return 0;
        if (v <= 5) return 1;
        if (v <= 10) return 2;
        return 3;
    }

    private void rebuildActivation() {
        if (actBox == null) return;
        clear(actBox);
        actBox.addView(modeRow("Root", "su 授权后可读全部 sysfs 与 batterystats",
                Shell.mode() == Shell.Mode.ROOT, "检测并激活", new Runnable() {
                    @Override
                    public void run() {
                        host.activateRoot();
                    }
                }));
        actBox.addView(divider());
        actBox.addView(modeRow("Shizuku", "免 root，需要安装 Shizuku 并由系统服务执行只读命令",
                Shell.mode() == Shell.Mode.SHIZUKU, "授权", new Runnable() {
                    @Override
                    public void run() {
                        host.activateShizuku();
                    }
                }));

        TextView note = Ui.tv(ctx, "当前：" + Shell.note(), 11.5f, Ui.REG,
                Shell.active() ? C.green : C.orange);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = Ui.dp(8);
        actBox.addView(note, nlp);

        TextView vendor = Ui.tv(ctx, host.vendorHint(), 11.5f, Ui.REG, C.text3);
        vendor.setLineSpacing(Ui.dpf(4), 1f);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = Ui.dp(6);
        actBox.addView(vendor, vlp);
    }

    private LinearLayout modeRow(String name, String sub, boolean active, String btn, final Runnable r) {
        LinearLayout row = Ui.row(ctx);
        row.setPadding(0, Ui.dp(9), 0, Ui.dp(9));

        View dot = new View(ctx);
        dot.setBackground(Shapes.round(active ? C.green : C.withAlpha(C.text3, 0.45f), 4));
        row.addView(dot, new LinearLayout.LayoutParams(Ui.dp(8), Ui.dp(8)));

        LinearLayout mid = Ui.column(ctx);
        mid.setPadding(Ui.dp(10), 0, Ui.dp(8), 0);
        mid.addView(Ui.tv(ctx, name, 14, Ui.SEMI, C.text));
        TextView s = Ui.tv(ctx, sub, 11.5f, Ui.REG, C.text3);
        s.setLineSpacing(Ui.dpf(3), 1f);
        mid.addView(s);
        row.addView(mid, Ui.lpw(1));

        row.addView(smallButton(active ? "已连接" : btn, !active, r));
        return row;
    }

    private TextView smallButton(String text, boolean primary, final Runnable r) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextSize(11.5f);
        t.setTypeface(Ui.SEMI);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(12), Ui.dp(7), Ui.dp(12), Ui.dp(7));
        if (primary) {
            t.setTextColor(0xFFFFFFFF);
            t.setBackground(Shapes.gradient(C.accent, C.accentAlt, 16,
                    android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT));
        } else {
            t.setTextColor(C.accent);
            t.setBackground(Shapes.stroke(C.withAlpha(C.accent, 0.16f), 16,
                    C.withAlpha(C.accent, 0.3f), 1));
        }
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (r != null) r.run();
            }
        });
        return t;
    }

    private void rebuildData() {
        if (dataBox == null) return;
        clear(dataBox);
        long n = repo.countSamples();
        dataBox.addView(infoRow("采样记录", Ui.value(ctx, n + " 条", 13)));
        dataBox.addView(infoRow("归因记录",
                Ui.value(ctx, repo.appTotal(30) > 0 ? "已采集" : "暂无", 13)));
        dataBox.addView(infoRow("数据通道", Ui.value(ctx,
                Shell.mode() == Shell.Mode.ROOT ? "Root"
                        : (Shell.mode() == Shell.Mode.SHIZUKU ? "Shizuku"
                        : (ShizukuBridge.classPresent() ? "Shizuku 已内置，未授权" : "未激活")), 13)));
    }

    private void confirmClear() {
        new AlertDialog.Builder(ctx)
                .setTitle("清空统计数据")
                .setMessage("将删除全部采样、应用耗电与组件记录，历史排行不可恢复。")
                .setNegativeButton("取消", null)
                .setPositiveButton("清空", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        host.clearData();
                    }
                }).show();
    }
}
