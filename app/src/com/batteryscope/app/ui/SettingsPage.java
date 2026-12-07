package com.batteryscope.app.ui;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.PowerManager;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import com.batteryscope.app.C;
import com.batteryscope.app.Fmt;
import com.batteryscope.app.Prefs;
import com.batteryscope.app.Ui;
import com.batteryscope.app.core.Shell;
import com.batteryscope.app.core.ShizukuBridge;
import com.batteryscope.app.data.BatteryReader;
import com.batteryscope.app.data.Snap;
import com.batteryscope.app.engine.EngineHub;
import com.batteryscope.app.engine.Fusion;
import com.batteryscope.app.engine.Meter;

public class SettingsPage extends Page {

    private LinearLayout actBox;
    private LinearLayout dataBox;
    private LinearLayout engineBox;
    private TextView enginePill, engineSelf, engineThird, engineSelfTag, engineThirdTag,
            engineScore, engineNote;

    private static final String[] INTERVALS = {"1 秒", "5 秒", "10 秒", "1 分钟"};
    private static final int[] INTERVAL_SEC = {1, 5, 10, 60};
    private static final String[] THEMES = {"跟随系统", "浅色", "深色"};

    public SettingsPage(MainActivity h) {
        super(h);
    }

    @Override
    public void build() {
        header("设置", "双引擎检测 · 采样 · 外观 · 数据");

        // ---------------- 双引擎状态（1.3 置顶：先告诉用户「现在是谁在测、准不准」）
        GlassCard hero = card(28, 18);
        hero.strong(true);
        hero.blur(false);
        LinearLayout hr = Ui.row(ctx);
        hr.addView(Ui.tv(ctx, "检测引擎", 15, Ui.SEMI, C.text));
        hr.addView(new View(ctx), Ui.lpw(1));
        enginePill = Ui.tv(ctx, "待采样", 10.5f, Ui.SEMI, C.text3);
        enginePill.setPadding(Ui.dp(9), Ui.dp(4), Ui.dp(9), Ui.dp(4));
        enginePill.setBackground(Shapes.round(C.withAlpha(C.text3, 0.12f), 11));
        hr.addView(enginePill);
        hero.addView(hr);

        LinearLayout cols = Ui.row(ctx);
        cols.setPadding(0, Ui.dp(12), 0, 0);
        LinearLayout c1 = Ui.column(ctx);
        c1.addView(Ui.tv(ctx, "自研引擎", 11, Ui.REG, C.text3));
        engineSelf = Ui.value(ctx, "--", 21);
        c1.addView(engineSelf);
        engineSelfTag = Ui.tv(ctx, "瞬时电流 × 端电压", 9.5f, Ui.REG, C.text3);
        c1.addView(engineSelfTag);
        cols.addView(c1, Ui.lpw(1));

        LinearLayout c2 = Ui.column(ctx);
        c2.setGravity(Gravity.END);
        TextView l2 = Ui.tv(ctx, "第三方引擎", 11, Ui.REG, C.text3);
        l2.setGravity(Gravity.END);
        c2.addView(l2);
        engineThird = Ui.value(ctx, "--", 21);
        engineThird.setGravity(Gravity.END);
        c2.addView(engineThird);
        engineThirdTag = Ui.tv(ctx, "电荷净流量积分", 9.5f, Ui.REG, C.text3);
        engineThirdTag.setGravity(Gravity.END);
        c2.addView(engineThirdTag);
        cols.addView(c2, Ui.lpw(1));
        hero.addView(cols);

        engineScore = Ui.tv(ctx, "一致性 --", 11.5f, Ui.SEMI, C.text3);
        LinearLayout.LayoutParams eslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        eslp.topMargin = Ui.dp(10);
        hero.addView(engineScore, eslp);
        engineNote = Ui.tv(ctx, "两套独立实现同时在测，差值就是可信度", 10.5f, Ui.REG, C.text3);
        engineNote.setLineSpacing(Ui.dpf(3), 1f);
        LinearLayout.LayoutParams enlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        enlp.topMargin = Ui.dp(3);
        hero.addView(engineNote, enlp);
        TextView emore = Ui.tv(ctx, "两套引擎怎么互相验证 ›", 11, Ui.SEMI, C.accent);
        emore.setGravity(Gravity.END);
        LinearLayout.LayoutParams emlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        emlp.topMargin = Ui.dp(8);
        hero.addView(emore, emlp);
        hero.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                engineSheet();
            }
        });
        add(hero, 0);

        // ---------------- 引擎开关
        section("检测引擎", "两套独立实现 · 双向交叉");
        GlassCard eng = card(26, 16);
        engineBox = Ui.column(ctx);
        eng.addView(engineBox);
        add(eng, 0);

        // ---------------- 激活通道
        section("数据通道", "只读命令");
        GlassCard act = card(26, 16);
        actBox = Ui.column(ctx);
        act.addView(actBox);
        add(act, 0);

        // ---------------- 采样与外观
        section("采样与外观", null);
        GlassCard app = card(26, 16);

        app.addView(SettingRow.of(ctx, "采", C.accent, "采样间隔",
                "改完立即重启采样服务，历史数据不受影响", null));
        Chips ic = new Chips(ctx);
        ic.setup(INTERVALS, intervalIndex(), new Chips.OnPick() {
            @Override
            public void onPick(int index) {
                Prefs.interval(INTERVAL_SEC[index]);
                host.restartSampling();
            }
        });
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(38));
        ilp.topMargin = Ui.dp(2);
        app.addView(ic, ilp);

        app.addView(divider());

        app.addView(SettingRow.of(ctx, "主", C.accentAlt, "主题",
                "换肤从你点的位置圆形扩散，不重启界面", null));
        Chips tc = new Chips(ctx);
        tc.setup(THEMES, Prefs.themeMode() + 1, new Chips.OnPick() {
            @Override
            public void onPick(int index) {
                int[] xy = new int[2];
                tc.getLocationInWindow(xy);
                host.applyThemeMode(index - 1,
                        xy[0] + tc.getWidth() / 2f,
                        xy[1] + tc.getHeight() / 2f);
            }
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(38));
        tlp.topMargin = Ui.dp(2);
        app.addView(tc, tlp);

        app.addView(divider());

        Switch sw = new Switch(ctx);
        sw.setChecked(Prefs.overlay());
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean v) {
                host.setOverlay(v);
            }
        });
        app.addView(SettingRow.of(ctx, "浮", C.orange, "桌面悬浮监控",
                "在屏幕边缘显示电量 / 功率 / 温度胶囊", sw));

        app.addView(divider());

        LinearLayout wr = SettingRow.of(ctx, "件", C.accentAlt, "桌面小组件 / 图标",
                "4×2 圆环，或一个随电量变的桌面图标",
                smallButton("放到桌面", true, new Runnable() {
                    @Override
                    public void run() {
                        host.widgetGuide();
                    }
                }));
        wr.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.previewWidget();
            }
        });
        app.addView(wr);
        TextView wstat = Ui.tv(ctx, widgetState(), 10.5f, Ui.REG,
                com.batteryscope.app.svc.WidgetPush.count(ctx) > 0 ? C.green : C.text3);
        LinearLayout.LayoutParams wslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wslp.topMargin = Ui.dp(1);
        wslp.leftMargin = Ui.dp(41);
        app.addView(wstat, wslp);

        app.addView(divider());

        LinearLayout ur = SettingRow.of(ctx, "权", C.green, "使用情况访问权限",
                "用于识别前台应用，把耗电归到正在用的 App",
                smallButton(BatteryReader.hasUsageAccess(ctx) ? "已授权" : "去授权", false,
                        new Runnable() {
                            @Override
                            public void run() {
                                host.openUsageAccess();
                            }
                        }));
        app.addView(ur);
        add(app, 0);

        // ---------------- 数据
        section("数据与导出", null);
        GlassCard dc = card(26, 16);
        dataBox = Ui.column(ctx);
        dc.addView(dataBox);
        LinearLayout btns = Ui.row(ctx);
        TextView exp = smallButton("导出数据", true, new Runnable() {
            @Override
            public void run() {
                ExportPage.open(host);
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
        TextView expHint = Ui.tv(ctx, "「导出数据」里能看到报告包含哪些内容，导出 HTML / CSV / JSON 三种格式，"
                + "还能直接打开上一次导出的报告（应用内查看，不用去下载目录翻），"
                + "导出文件统一在「下载/电量检测导出/」。", 11.5f, Ui.REG, C.text3);
        expHint.setLineSpacing(Ui.dpf(3), 1f);
        LinearLayout.LayoutParams ehlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ehlp.topMargin = Ui.dp(7);
        dc.addView(expHint, ehlp);

        LinearLayout btns2 = Ui.row(ctx);
        TextView bak = smallButton("备份数据", false, new Runnable() {
            @Override
            public void run() {
                host.backupData();
            }
        });
        TextView res = smallButton("恢复数据", false, new Runnable() {
            @Override
            public void run() {
                confirmRestore();
            }
        });
        LinearLayout.LayoutParams e2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        e2.rightMargin = Ui.dp(8);
        btns2.addView(bak, e2);
        btns2.addView(res);
        LinearLayout.LayoutParams bpl2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bpl2.topMargin = Ui.dp(12);
        dc.addView(btns2, bpl2);

        LinearLayout btns3 = Ui.row(ctx);
        TextView cchg = smallButton("清空充电记录", false, new Runnable() {
            @Override
            public void run() {
                confirmClearCharges();
            }
        });
        btns3.addView(cchg);
        LinearLayout.LayoutParams bpl3 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bpl3.topMargin = Ui.dp(8);
        dc.addView(btns3, bpl3);

        TextView bakHint = Ui.tv(ctx, "备份把日/小时汇总、应用排行、组件占比与充电记录写成一份 JSON，"
                + "同样存在「下载/电量检测导出/」；恢复会先清空现有聚合数据再整份导入，"
                + "适合换机或清数据前留底（逐秒原始采样不备份）。"
                + "「清空充电记录」只删充电历史，采样与应用排行不受影响",
                11.5f, Ui.REG, C.text3);
        bakHint.setLineSpacing(Ui.dpf(3), 1f);
        LinearLayout.LayoutParams bhlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bhlp.topMargin = Ui.dp(7);
        dc.addView(bakHint, bhlp);
        add(dc, 0);

        // ---------------- 口径说明（1.2 起术语集中到白话页，这里只留入口）
        section("统计口径", "大白话版");
        GlassCard gdc = card(24, 4);
        LinearLayout gdr = Ui.row(ctx);
        gdr.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(12));
        LinearLayout gdcol = Ui.column(ctx);
        gdcol.addView(Ui.tv(ctx, "数据是怎么来的", 13.5f, Ui.SEMI, C.text));
        gdcol.addView(Ui.tv(ctx, "双引擎、多核验证、容量、健康度、循环次数，全部用大白话讲一遍",
                11, Ui.REG, C.text3));
        gdr.addView(gdcol, Ui.lpw(1));
        gdr.addView(Ui.tv(ctx, "›", 15, Ui.SEMI, C.accent));
        gdr.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                DataGuide.open(host);
            }
        });
        gdc.addView(gdr);
        add(gdc, 8);

        // ---------------- 关于
        section("关于", null);
        GlassCard ac = card(24, 16);

        LinearLayout gr = Ui.row(ctx);
        gr.setPadding(0, Ui.dp(2), 0, Ui.dp(12));
        GitHubIcon gi = new GitHubIcon(ctx);
        gr.addView(gi, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44)));
        LinearLayout gc = Ui.column(ctx);
        gc.setPadding(Ui.dp(12), 0, 0, 0);
        gc.addView(Ui.tv(ctx, "GitHub 仓库", 14, Ui.SEMI, C.text));
        TextView gs = Ui.tv(ctx, "H-9W/batteryscope · 源码 · 版本记录", 11.5f, Ui.REG, C.text3);
        LinearLayout.LayoutParams gslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gslp.topMargin = Ui.dp(2);
        gc.addView(gs, gslp);
        gr.addView(gc, Ui.lpw(1));
        gr.addView(smallButton("打开", false, new Runnable() {
            @Override
            public void run() {
                host.openGitHub();
            }
        }));
        gr.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.openGitHub();
            }
        });
        ac.addView(gr);
        ac.addView(divider());

        ac.addView(infoRow("应用", Ui.value(ctx, "电量检测系统 " + com.batteryscope.app.Version.NAME, 13)));
        ac.addView(infoRow("版本", Ui.value(ctx, com.batteryscope.app.Version.TAG
                + "（versionCode " + com.batteryscope.app.Version.CODE + "）", 13)));
        ac.addView(infoRow("包名", Ui.value(ctx, "com.batteryscope.app", 13)));
        ac.addView(infoRow("通道", Ui.value(ctx, Shell.mode() == Shell.Mode.ROOT ? "Root"
                : (Shell.mode() == Shell.Mode.SHIZUKU ? "Shizuku" : "常规模式"), 13)));
        add(ac, 0);

        // ---------------- 在线更新（1.3.1，1.3.2 加了「上次检查」与「恢复跳过」）
        section("在线更新", "GitHub Releases");
        GlassCard uc = card(24, 16);
        long lastAt = Prefs.updateLastCheck();
        String lastText = lastAt <= 0 ? "还没检查过 · 点这一行取最新正式版" : "上次检查：" + ago(lastAt);
        LinearLayout urow = SettingRow.of(ctx, "升", C.accent, "检查更新",
                "有新版本就在应用内下载并安装，不跳浏览器 · " + lastText,
                SettingRow.value(ctx, com.batteryscope.app.Version.TAG));
        urow.addView(SettingRow.arrow(ctx));
        urow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.checkUpdate(true);
            }
        });
        uc.addView(urow);
        uc.addView(divider());

        Switch uauto = new Switch(ctx);
        uauto.setChecked(Prefs.updateAuto());
        uauto.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean v) {
                Prefs.updateAuto(v);
                host.toast(v ? "启动时会自动检查新版本（6 小时最多一次）" : "已关闭自动检查，仍可手动点「检查更新」");
            }
        });
        uc.addView(SettingRow.of(ctx, "自", C.accentAlt, "启动时自动检查",
                "只在发现新版本时弹页；已跳过的版本不再打扰", uauto));

        final String skip = Prefs.updateSkip();
        if (skip.length() > 0) {
            uc.addView(divider());
            LinearLayout srow = SettingRow.of(ctx, "跳", C.text3, "恢复已跳过的版本",
                    skip + " 已被跳过，不会再自动提醒；点这里恢复", SettingRow.arrow(ctx));
            srow.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Prefs.updateSkip("");
                    host.toast("已恢复 " + skip + " 的更新提醒，下次检查会正常弹出");
                    // 就地反馈：这一行变成只读提示，避免连着点第二次
                    v.setAlpha(0.5f);
                    v.setOnClickListener(null);
                    v.setClickable(false);
                }
            });
            uc.addView(srow);
        }
        add(uc, 0);

        // ---------------- 版本更新（只展示当前版本）
        section("版本更新", null);
        GlassCard hc = card(24, 16);
        LinearLayout vh = Ui.row(ctx);
        TextView vtag = Ui.tv(ctx, com.batteryscope.app.Version.TAG, 15, Ui.SEMI, C.text);
        vh.addView(vtag);
        vh.addView(new View(ctx), Ui.lpw(1));
        TextView vnow = Ui.tv(ctx, "当前版本", 11.5f, Ui.SEMI, C.accent);
        vnow.setPadding(Ui.dp(9), Ui.dp(4), Ui.dp(9), Ui.dp(4));
        vnow.setBackground(Shapes.round(C.withAlpha(C.accent, C.dark ? 0.22f : 0.10f), 11));
        vh.addView(vnow);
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
        rebuildEngine();
        rebuildData();
    }

    @Override
    public void onShow() {
        rebuildActivation();
        rebuildEngine();
        rebuildData();
    }

    // ------------------------------------------------------------ 1.3 双引擎

    private void rebuildEngine() {
        if (engineBox == null) return;
        clear(engineBox);

        Switch dual = new Switch(ctx);
        dual.setChecked(Prefs.dualEngine());
        dual.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean v) {
                Prefs.dualEngine(v);
                EngineHub.reset();
                rebuildEngine();
                host.refreshDashboard();
                host.toast(v ? "双引擎已开启：自研 + 第三方两套独立实现交叉验证"
                        : "第三方引擎已关闭，只保留自研引擎");
            }
        });
        engineBox.addView(SettingRow.of(ctx, "双", C.green, "双引擎交叉检测",
                "自研看瞬时电流，第三方看电荷净流量，两套独立实现互相印证", dual));
        engineBox.addView(divider());

        final TextView val = SettingRow.value(ctx, primaryLabel(Prefs.primaryEngine()));
        val.setTextColor(C.accent);
        LinearLayout pr = SettingRow.of(ctx, "主", C.accent, "主显示引擎",
                "两路一致时按这里选；两路分歧时也优先采纳它", val);
        pr.addView(SettingRow.arrow(ctx));
        pr.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int next = (Prefs.primaryEngine() + 1) % 3;
                Prefs.primaryEngine(next);
                val.setText(primaryLabel(next));
                EngineHub.reset();
                host.refreshDashboard();
                host.toast("主显示引擎：" + primaryLabel(next));
            }
        });
        engineBox.addView(pr);
        engineBox.addView(divider());

        Switch multi = new Switch(ctx);
        multi.setChecked(Prefs.multiCore());
        multi.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean v) {
                Prefs.multiCore(v);
                host.refreshDashboard();
                host.toast(v ? "四路通道互校已开启：至少两路吻合才算可信"
                        : "已关闭，只显示单路原始读数");
            }
        });
        engineBox.addView(SettingRow.of(ctx, "核", C.accentAlt, "四路通道互校",
                "框架 / 节点 / 电荷长窗 / 短窗差分，四路再互校一层", multi));
        engineBox.addView(divider());

        TextView note = Ui.tv(ctx, "第三方引擎不调用 Root / Shizuku，只读系统电荷计数器，"
                + "因此在常规模式下也能参与验证；它需要 45 秒以上窗口才出数，刚打开应用会显示「等待电荷窗口」。",
                11, Ui.REG, C.text3);
        note.setLineSpacing(Ui.dpf(3), 1f);
        engineBox.addView(note);

        refreshEngineHero();
    }

    private void refreshEngineHero() {
        if (enginePill == null) return;
        Snap s = BatteryReader.latest(12000L);
        if (s == null) {
            try {
                s = reader.read(false);
            } catch (Throwable ignored) {
            }
        }
        Fusion.Dual d = s == null ? null : EngineHub.dual(ctx, s);
        int color;
        if (!Prefs.dualEngine()) {
            color = C.text3;
            enginePill.setText("仅自研引擎");
        } else if (d == null || !d.hasPower()) {
            color = C.text3;
            enginePill.setText(d == null ? "待采样" : d.title);
        } else {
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
            enginePill.setText(d.title);
        }
        enginePill.setTextColor(color);
        enginePill.setBackground(Shapes.round(C.withAlpha(color, C.dark ? 0.20f : 0.12f), 11));

        Meter a = d == null ? null : d.self;
        Meter b = d == null ? null : d.third;
        engineSelf.setText(a != null && a.valid() ? Fmt.power(a.watt()) : "--");
        engineThird.setText(!Prefs.dualEngine() ? "已关闭"
                : (b != null && b.valid() ? Fmt.power(b.watt()) : "--"));
        engineSelfTag.setText(a != null && a.method.length() > 0 ? a.method : "瞬时电流 × 端电压");
        engineThirdTag.setText(b != null && b.method.length() > 0 ? b.method : "电荷净流量积分");
        if (d == null) {
            engineScore.setText("一致性 --");
        } else if (d.powerDeltaPct >= 0) {
            engineScore.setText("一致性 Δ" + d.powerDeltaPct + "% · 评分 " + d.score
                    + " · 采纳 " + (d.takenFrom == 0 ? "自研"
                    : (d.takenFrom == 1 ? "第三方" : "两路均值")));
            engineScore.setTextColor(d.verdict == Fusion.AGREE ? C.green
                    : (d.verdict == Fusion.MINOR ? C.orange : C.red));
        } else {
            engineScore.setText("单源 · 未交叉验证");
            engineScore.setTextColor(C.orange);
        }
        engineNote.setText(d == null ? "两套独立实现同时在测，差值就是可信度" : d.detail);
    }

    private static String primaryLabel(int v) {
        if (v == 1) return "自研优先";
        if (v == 2) return "第三方优先";
        return "自动（按评分）";
    }

    private void engineSheet() {
        refreshEngineHero();
        host.openSheet(new Sheet(host, "检测引擎", "自研 + 第三方 · 双重交叉").body(new Sheet.Body() {
            @Override
            public void build(Sheet s) {
                Fusion.Dual d = EngineHub.last();
                GlassCard c = s.card(26, 16);
                LinearLayout top = Ui.row(ctx);
                top.addView(Ui.tv(ctx, d == null ? "待采样" : d.title, 15, Ui.SEMI, C.text));
                top.addView(new View(ctx), Ui.lpw(1));
                top.addView(s.pill(d == null ? "--" : "评分 " + d.score, C.accent));
                c.addView(top);
                c.addView(s.infoRow("自研引擎", d != null && d.self != null && d.self.valid()
                        ? Fmt.power(d.self.watt()) : "--"));
                c.addView(s.infoRow("第三方引擎", d != null && d.third != null && d.third.valid()
                        ? Fmt.power(d.third.watt()) : "--"));
                c.addView(s.infoRow("功率差", d != null && d.powerDeltaPct >= 0
                        ? "Δ" + d.powerDeltaPct + "%" : "--"));
                c.addView(s.infoRow("当前主显示", primaryLabel(Prefs.primaryEngine())));
                s.add(c, 2);

                TextView a = s.text("自研引擎：瞬时电流 × 端电压，5Hz 实时流，单位按物理合理带双向判定。"
                        + "快的代价是怕坏帧。\n\n"
                        + "第三方引擎：只看系统电荷计数器的净流量，做成对斜率的中位数回归，"
                        + "和瞬时采样完全解耦。稳的代价是要等 45 秒以上的窗口。\n\n"
                        + "两套的误差来源几乎不重叠：一边怕坏帧，一边怕窗口。"
                        + "差值 ≤15% 判双源一致、取均值；15–40% 采纳自评更高的一路；"
                        + "超过 40% 明确标分歧，不把两个数悄悄平均掉。", 12, C.text2);
                s.add(a, 10);
            }
        }));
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
        // 1.2.3：常规模式是默认可用状态，不再叫「未激活」——不 Root、不 Shizuku 也能正常统计
        actBox.addView(modeRow("常规模式", "不 Root、不装 Shizuku，用系统电池服务 + 电荷计数器推算；实时功率、损耗、充电记录、导出都可用",
                Shell.mode() == Shell.Mode.NONE, "说明", new Runnable() {
                    @Override
                    public void run() {
                        DataGuide.open(host);
                    }
                }));
        actBox.addView(divider());
        // 1.2.4：想完全回到常规模式时一键锁定，不探测 su / Shizuku，也方便对比两种口径
        actBox.addView(modeRow("锁定常规模式", Prefs.forceBase()
                        ? "已锁定：不调用 su / Shizuku，排行按前台时长分摊实测总损耗"
                        : "锁定后不触发 Root / Shizuku 授权，全部按常规模式估算；随时可解锁",
                Prefs.forceBase(), Prefs.forceBase() ? "解锁" : "锁定", new Runnable() {
                    @Override
                    public void run() {
                        Prefs.forceBase(!Prefs.forceBase());
                        Shell.detect(false);
                        // 1.2.6：锁定后把已经跑起来的实时流也停掉，不然特权会话继续供货，
                        // 常规模式下会混进 Root / Shizuku 的读数
                        if (Prefs.forceBase()) {
                            try {
                                com.batteryscope.app.core.LiveStream.unpin();
                            } catch (Throwable ignored) {
                            }
                        }
                        // 切通道后旧缓存一律作废，避免 B 路拿着上一段通道的旧值冒充本帧数据
                        try {
                            com.batteryscope.app.data.BatteryReader.clearSysCache();
                        } catch (Throwable ignored) {
                        }
                        rebuildActivation();
                        rebuildData();
                        host.toast(Prefs.forceBase() ? "已锁定常规模式" : "已解锁，下次刷新可用增强通道");
                    }
                }));
        actBox.addView(divider());
        actBox.addView(modeRow("Root", "可选增强：读 sysfs 明细，逐应用归因更准",
                Shell.mode() == Shell.Mode.ROOT, "检测并激活", new Runnable() {
                    @Override
                    public void run() {
                        host.activateRoot();
                    }
                }));
        actBox.addView(divider());
        actBox.addView(modeRow("Shizuku", "可选增强：免 root，由系统服务执行只读命令",
                Shell.mode() == Shell.Mode.SHIZUKU, "授权", new Runnable() {
                    @Override
                    public void run() {
                        host.activateShizuku();
                    }
                }));
        actBox.addView(divider());
        actBox.addView(modeRow("后台保活", "把本应用排除在电池优化外，锁屏后采样不会被系统掐断",
                ignoringBattery(), "去设置", new Runnable() {
                    @Override
                    public void run() {
                        requestIgnoreBattery();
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

    /** 是否已在电池优化白名单里（免 Root 时这项决定采样能不能长期跑） */
    private boolean ignoringBattery() {
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(android.content.Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(ctx.getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    /** 先弹系统「允许后台不受限」对话框；厂商 ROM 不支持时退回电池优化列表页 */
    private void requestIgnoreBattery() {
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + ctx.getPackageName()));
            ctx.startActivity(i);
        } catch (Throwable t) {
            try {
                ctx.startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Throwable t2) {
                host.toast("打不开系统设置，请在「设置 → 电池 → 应用耗电管理」里允许后台运行");
            }
        }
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
                        : (ShizukuBridge.classPresent() ? "Shizuku 已内置，未授权" : "常规模式")), 13)));
        if (ShizukuBridge.classPresent()) {
            int sv = ShizukuBridge.serverVersion();
            String why = ShizukuBridge.lastError();
            dataBox.addView(infoRow("Shizuku", Ui.value(ctx,
                    (sv > 0 ? "内置 13.1.5 · 服务端 " + sv : "内置 13.1.5 · 未连接")
                            + (why.length() > 0 ? " · " + why : ""), 13)));
        }
    }

    private String widgetState() {
        int n = com.batteryscope.app.svc.WidgetPush.count(ctx);
        if (n > 0) return "桌面已有 " + n + " 个，服务运行时每 30 秒刷新";
        return "当前桌面还没有添加；点右侧预览后选择「添加到桌面」";
    }

    /** 确认类操作统一走二级页面（1.1.3）：原来用 AlertDialog，深灰底和应用的玻璃风完全两套语言 */
    private void confirmRestore() {
        host.openSheet(new Sheet(host, "恢复备份", "从 JSON 整份导入").body(new Sheet.Body() {
            @Override
            public void build(Sheet s) {
                GlassCard c = s.card(26, 16);
                c.addView(Ui.tv(ctx, "会发生什么", 14, Ui.SEMI, C.text));
                TextView t = s.text("先清空当前的日/小时汇总、应用排行、组件占比与充电记录，"
                        + "再把备份里的数据整份导入。逐秒原始采样不受影响，恢复后所有页面立即刷新。",
                        12, C.text2);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = Ui.dp(7);
                c.addView(t, lp);
                c.addView(s.divider());
                c.addView(s.infoRow("来源", "下载/电量检测导出/ 下的 .json"));
                c.addView(s.infoRow("兼容", "1.1 / 1.1.1 / 1.1.2 / 1.1.3 的备份"));
                s.add(c, 2);
                TextView note = s.text("换机或清数据前留底用。备份不含逐秒原始采样，"
                        + "两天 1 秒采样就是十几万行，而信息已经在日汇总里。", 11.5f, C.text3);
                s.add(note, 12);
                s.pairActions("取消", new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                    }
                }, "选择备份文件", new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                        host.restoreData();
                    }
                });
            }
        }));
    }

    private void confirmClearCharges() {
        int cnt;
        try {
            cnt = repo.chargeCount();
        } catch (Throwable t) {
            cnt = 0;
        }
        final int n = cnt;
        host.openSheet(new Sheet(host, "清空充电记录", "只删充放电历史").body(new Sheet.Body() {
            @Override
            public void build(Sheet s) {
                GlassCard c = s.card(26, 16);
                LinearLayout top = Ui.row(ctx);
                top.addView(Ui.tv(ctx, "保留", 13, Ui.SEMI, C.text));
                top.addView(new View(ctx), Ui.lpw(1));
                top.addView(s.pill("不影响其它数据", C.green));
                c.addView(top);
                TextView keep = s.text("逐秒采样、日/小时汇总、应用排行与组件占比全部保留，"
                        + "首页的今日损耗、排行页的占比都不会变。", 12, C.text2);
                LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                klp.topMargin = Ui.dp(7);
                c.addView(keep, klp);
                c.addView(s.divider());
                c.addView(s.infoRow("将删除", n + " 条已完成记录"));
                c.addView(s.infoRow("正在进行的会话", "保留并继续记录"));
                s.add(c, 2);
                s.pairActions("取消", new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                    }
                }, "清空 " + n + " 条", new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                        host.clearCharges();
                    }
                });
            }
        }));
    }

    private void confirmClear() {
        host.openSheet(new Sheet(host, "清空统计数据", "此操作不可恢复").body(new Sheet.Body() {
            @Override
            public void build(Sheet s) {
                GlassCard c = s.card(26, 16);
                LinearLayout top = Ui.row(ctx);
                top.addView(Ui.tv(ctx, "将删除", 13, Ui.SEMI, C.text));
                top.addView(new View(ctx), Ui.lpw(1));
                top.addView(s.pill("不可恢复", C.red));
                c.addView(top);
                TextView t = s.text("全部采样、日/小时汇总、应用排行、组件占比与充电记录都会被删除，"
                        + "历史排行无法找回。建议先「备份数据」，备份文件留在"
                        + "「下载/电量检测导出/」，随时可以恢复。", 12, C.text2);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = Ui.dp(7);
                c.addView(t, lp);
                s.add(c, 2);
                s.pairActions("先备份再清空", new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                        host.backupData();
                    }
                }, "直接清空", new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                        host.clearData();
                    }
                });
            }
        }));
    }

    /** 「上次检查」用的人话：刚刚 / N 分钟前 / N 小时前 / N 天前 */
    private static String ago(long at) {
        long d = System.currentTimeMillis() - at;
        if (d < 0) d = 0;
        long min = d / 60000L;
        if (min < 1) return "刚刚";
        if (min < 60) return min + " 分钟前";
        long hour = min / 60L;
        if (hour < 24) return hour + " 小时前";
        long day = hour / 24L;
        if (day < 30) return day + " 天前";
        return (day / 30L) + " 个月前";
    }
}