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
import com.batteryscope.app.Version;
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
    /** 1.3.5：折叠分组的右侧摘要，改完设置就地更新，不用整页重建 */
    private TextView sumEngine, sumChannel, sumData, sumAlert, sumSample;
    /** 1.3.5：三张二级页入口右侧的摘要，改完设置就地刷新 */
    private TextView alertVal, dataVal, aboutVal, lastEntryVal;
    /** group() 追加的那个卡片的内容容器，后续行直接往里 add */
    private LinearLayout groupBody;

    private static final String[] INTERVALS = {"1 秒", "5 秒", "10 秒", "1 分钟"};
    private static final int[] INTERVAL_SEC = {1, 5, 10, 60};
    /** 1.3.4 电量提醒阈值：低电量提醒的触发线 */
    private static final String[] LOW_LABELS = {"15%", "20%", "25%"};
    private static final int[] LOW_VALUES = {15, 20, 25};
    /** 引擎卡自刷（1.3.5：第三方窗口在后台推进，页面不重建也要能看见） */
    private Runnable heroTick;

    public SettingsPage(MainActivity h) {
        super(h);
    }

    @Override
    public void build() {
        header("设置", "轻点分组展开 · 常用项在前两组");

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

        // ---------------- 引擎开关（1.3.5：折叠组）
        group("引", C.accent, "检测引擎", engineSummary(), true);
        engineBox = Ui.column(ctx);
        groupBody.addView(engineBox);

        // ---------------- 激活通道
        group("通", C.green, "数据通道", channelSummary(), false);
        actBox = Ui.column(ctx);
        groupBody.addView(actBox);

        // ---------------- 采样与外观
        group("样", C.accentAlt, "采样与外观", sampleSummary(), true);
        LinearLayout app = groupBody;

        app.addView(SettingRow.of(ctx, "采", C.accent, "采样间隔",
                "改完立即重启采样服务，历史数据不受影响", null));
        Chips ic = new Chips(ctx);
        ic.setup(INTERVALS, intervalIndex(), new Chips.OnPick() {
            @Override
            public void onPick(int index) {
                Prefs.interval(INTERVAL_SEC[index]);
                host.restartSampling();
                if (sumSample != null) sumSample.setText(sampleSummary());
            }
        });
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(38));
        ilp.topMargin = Ui.dp(2);
        app.addView(ic, ilp);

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

        // ---------------- 电量提醒（1.3.5：整组改成二级页面）
        LinearLayout alertRow = entry("警", C.orange, "电量提醒",
                "低电量与充满时各提醒一次，可以调阈值、单独关掉", alertSummary());
        alertVal = lastEntryVal;
        alertRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                alertSheet();
            }
        });

        // ---------------- 数据与导出（1.3.5：整组改成二级页面）
        LinearLayout dataRow = entry("数", C.accent, "数据与导出",
                "导出 HTML / CSV / JSON、备份恢复、清空数据，全在下一页", dataSummary());
        dataVal = lastEntryVal;
        dataRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dataSheet();
            }
        });

        // ---------------- 关于与更新（1.3.5：整组改成二级页面）
        LinearLayout aboutRow = entry("关", C.accentAlt, "关于与更新",
                "版本说明、在线更新、GitHub、统计口径，全在下一页", aboutSummary());
        aboutVal = lastEntryVal;
        aboutRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                aboutSheet();
            }
        });

        // 页脚一行小字，替代原来「关于」卡片里零散的多行信息
        TextView foot = Ui.tv(ctx, "读数只在本机 SQLite 里 · 网络只用于从 GitHub 取版本信息",
                10.5f, Ui.REG, C.text3);
        foot.setGravity(Gravity.CENTER);
        add(foot, 10);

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
                enginePickSheet();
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
                + "因此在常规模式下也能参与验证；后台也在每 4 秒喂一帧，窗口 45–90 秒自己铺满。"
                + "满电静置时电荷计数器不动，这时会明确给「0 mW · 电荷净流量 0」，"
                + "而不是一直空着等。",
                11, Ui.REG, C.text3);
        note.setLineSpacing(Ui.dpf(3), 1f);
        engineBox.addView(note);

        refreshEngineHero();
        startHeroTicker();
        if (sumEngine != null) {
            sumEngine.setText(Prefs.dualEngine()
                    ? "双引擎 · " + primaryLabel(Prefs.primaryEngine()) : "仅自研");
        }
    }

    /**
     * 引擎卡 3 秒自刷一次：第三方窗口是在后台一直往前走的，页面停着不重建也应该能看到
     * 「窗口 30/45s」变成「0 mW · 电荷净流量 0 · 95s 窗」，而不是定格在打开那一帧。
     */
    private void startHeroTicker() {
        if (heroTick != null) removeCallbacks(heroTick);
        heroTick = new Runnable() {
            @Override
            public void run() {
                if (!isAttachedToWindow() || getWindowVisibility() != VISIBLE) return;
                refreshEngineHero();
                postDelayed(this, 3000L);
            }
        };
        postDelayed(heroTick, 3000L);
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
                : (b != null && b.valid() ? Fmt.power(b.watt())
                : (b != null && b.zeroValid ? "0 mW" : "--")));        engineSelfTag.setText(a != null && a.method.length() > 0 ? a.method : "瞬时电流 × 端电压");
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
        // 第三方还没出数时，把「差多少」说清楚：等窗口铺满，还是在等电荷走一格
        engineNote.setText(d == null ? "两套独立实现同时在测，差值就是可信度"
                : (d.third != null && !d.third.valid() && d.third.note.length() > 0
                ? d.third.note : d.detail));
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
                        ? Fmt.power(d.third.watt())
                        : (d != null && d.third != null && d.third.zeroValid ? "0 mW（净流量 0）" : "--")));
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

    // ------------------------------------------------------------ 1.3.5 二级页

    /** 1.3.5：整组收成一行的入口卡；几何尺寸与折叠分组标题行完全一致，避免一行高一行矮 */
    private LinearLayout entry(String glyph, int color, String title, String sub, String summary) {
        GlassCard c = card(24, 13);
        LinearLayout head = Ui.row(ctx);
        head.setPadding(0, 0, 0, 0);
        LinearLayout iconBox = Ui.row(ctx);
        iconBox.setGravity(Gravity.CENTER);
        iconBox.setBackground(Shapes.round(C.withAlpha(color, C.dark ? 0.22f : 0.12f), 10));
        int g = Glyph.from(glyph);
        if (g >= 0) {
            iconBox.addView(new Glyph(ctx, g, color),
                    new LinearLayout.LayoutParams(Ui.dp(19), Ui.dp(19)));
        } else {
            TextView icon = Ui.tv(ctx, glyph, 13, Ui.SEMI, color);
            icon.setGravity(Gravity.CENTER);
            icon.setIncludeFontPadding(false);
            iconBox.addView(icon);
        }
        head.addView(iconBox, new LinearLayout.LayoutParams(Ui.dp(30), Ui.dp(30)));

        LinearLayout mid = Ui.column(ctx);
        mid.setPadding(Ui.dp(11), 0, Ui.dp(8), 0);
        mid.addView(Ui.tv(ctx, title, 14, Ui.SEMI, C.text));
        head.addView(mid, Ui.lpw(1f));

        TextView val = Ui.tv(ctx, summary, 11, Ui.REG, C.text3);
        val.setGravity(Gravity.END);
        head.addView(val);
        TextView chev = Ui.tv(ctx, "›", 15, Ui.SEMI, C.text3);
        chev.setPadding(Ui.dp(10), 0, 0, 0);
        head.addView(chev);
        c.addView(head);
        add(c, 0);
        lastEntryVal = val;
        return head;
    }

    /** 一行按钮：等宽等高，中间 8dp 间距 */
    private LinearLayout btnRow(TextView... btns) {
        LinearLayout r = Ui.row(ctx);
        for (int i = 0; i < btns.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = Ui.dp(8);
            r.addView(btns[i], lp);
        }
        return r;
    }

    private void refreshEntries() {
        if (alertVal != null) alertVal.setText(alertSummary());
        if (dataVal != null) dataVal.setText(dataSummary());
        if (aboutVal != null) aboutVal.setText(aboutSummary());
    }

    /** 主显示引擎：从「点一下循环切」改成二级页三选一 */
    private void enginePickSheet() {
        host.openSheet(new Sheet(host, "主显示引擎", "首页那个大字取哪一路").body(new Sheet.Body() {
            @Override
            public void build(Sheet s) {
                int cur = Prefs.primaryEngine();
                GlassCard c = s.card(26, 14);
                c.addView(pickRow(s, C.accent, "自动（按评分）",
                        "两路一致就取均值；不一致时采纳当前更可信的一路", cur == 0, 0));
                c.addView(s.divider());
                c.addView(pickRow(s, C.green, "自研优先",
                        "只看瞬时电流 × 端电压。反应最快，坏帧时可能跳一下", cur == 1, 1));
                c.addView(s.divider());
                c.addView(pickRow(s, C.accentAlt, "第三方优先",
                        "只看电荷净流量积分。稳，但刚插拔电源的 45 秒内会显示等待", cur == 2, 2));
                s.add(c, 2);

                TextView note = s.text("这一项只决定「首页、通知栏、小组件显示哪个数」，"
                        + "四路通道与双引擎交叉验证仍在后台照常进行，排行与损耗统计不受影响。"
                        + "拿不准就保持「自动」—— 它会一直挑评分高的那一路。", 12, C.text2);
                s.add(note, 10);

                s.primaryAction("完成", new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                    }
                });
            }
        }));
    }

    /** 二级页里的单选行 */
    private LinearLayout pickRow(final Sheet s, int color, String name, String desc,
                                 boolean active, final int value) {
        LinearLayout r = Ui.row(ctx);
        r.setPadding(0, Ui.dp(11), 0, Ui.dp(11));
        View dot = new View(ctx);
        dot.setBackground(Shapes.round(active ? color : C.withAlpha(C.text3, 0.25f),
                active ? 7 : 5));
        r.addView(dot, new LinearLayout.LayoutParams(Ui.dp(active ? 14 : 10),
                Ui.dp(active ? 14 : 10)));
        LinearLayout mid = Ui.column(ctx);
        mid.setPadding(Ui.dp(11), 0, 0, 0);
        mid.addView(Ui.tv(ctx, name, 13.5f, active ? Ui.SEMI : Ui.REG,
                active ? C.text : C.text2));
        TextView d = Ui.tv(ctx, desc, 11, Ui.REG, C.text3);
        d.setLineSpacing(Ui.dpf(2), 1f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(3);
        mid.addView(d, dlp);
        r.addView(mid, Ui.lpw(1));
        if (active) {
            TextView now = Ui.tv(ctx, "当前", 10.5f, Ui.SEMI, color);
            now.setPadding(Ui.dp(8), Ui.dp(3), Ui.dp(8), Ui.dp(3));
            now.setBackground(Shapes.round(C.withAlpha(color, C.dark ? 0.22f : 0.10f), 10));
            r.addView(now);
        }
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Prefs.primaryEngine() == value) {
                    s.close();
                    return;
                }
                Prefs.primaryEngine(value);
                EngineHub.reset();
                host.refreshDashboard();
                refreshEngineHero();
                rebuildEngine();
                host.toast("主显示引擎：" + primaryLabel(value));
                s.close();
            }
        });
        return r;
    }

    /** 电量提醒二级页 */
    private void alertSheet() {
        host.openSheet(new Sheet(host, "电量提醒", "只发通知，不弹窗、不响铃").body(new Sheet.Body() {
            @Override
            public void build(Sheet s) {
                GlassCard c = s.card(26, 14);
                final LinearLayout body = Ui.column(ctx);
                Switch on = new Switch(ctx);
                on.setChecked(Prefs.alertOn());
                on.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean v) {
                        Prefs.alertOn(v);
                        body.setAlpha(v ? 1f : 0.5f);
                        refreshEntries();
                        host.toast(v ? "已开启：低电量与充到 90% 时各提醒一次"
                                : "已关闭，之后不再发这类通知");
                    }
                });
                c.addView(SettingRow.of(ctx, "警", C.orange, "电量提醒",
                        "掉到阈值或充到 90% 时发一条通知，只提醒、不弹窗", on));
                c.addView(s.divider());

                body.addView(SettingRow.of(ctx, "低", C.orange, "低电量阈值",
                        "掉到这条线以下提醒一次，之后每再降 5% 才提醒；插上电即停止", null));
                Chips low = new Chips(ctx);
                low.setup(LOW_LABELS, lowIndex(), new Chips.OnPick() {
                    @Override
                    public void onPick(int index) {
                        Prefs.alertLow(LOW_VALUES[index]);
                        refreshEntries();
                        host.toast("电量低于 " + LOW_VALUES[index] + "% 时提醒，之后每再降 5% 再说一次");
                    }
                });
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(38));
                llp.topMargin = Ui.dp(2);
                body.addView(low, llp);
                body.addView(s.divider());

                Switch full = new Switch(ctx);
                full.setChecked(Prefs.alertFull());
                full.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean v) {
                        Prefs.alertFull(v);
                        host.toast(v ? "充到 90% 时会提醒「可以拔了」"
                                : "不再提醒充满，充电到 100% 也不会响");
                    }
                });
                body.addView(SettingRow.of(ctx, "满", C.green, "充满提醒",
                        "到 90% 提醒一次可以拔了，别一直挂着涓流", full));
                body.setAlpha(Prefs.alertOn() ? 1f : 0.5f);
                c.addView(body);
                s.add(c, 2);

                TextView note = s.text("关闭总开关只会停掉通知；采样、损耗统计照常进行。"
                        + "通知走独立的「提醒」渠道，不跟常驻的监控通知挤在一起，"
                        + "在系统设置里可以单独关掉它而不影响常驻通知。", 12, C.text2);
                s.add(note, 10);

                s.pairActions("看数据怎么来的", new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                        DataGuide.open(host);
                    }
                }, "完成", new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                    }
                });
            }
        }));
    }

    /** 数据与导出二级页 */
    private void dataSheet() {
        host.openSheet(new Sheet(host, "数据与导出", "都写在本机 · 导出目录固定").body(new Sheet.Body() {
            @Override
            public void build(Sheet s) {
                GlassCard info = s.card(26, 14);
                dataBox = Ui.column(ctx);
                info.addView(dataBox);
                s.add(info, 2);
                rebuildData();

                s.section("导出", "下载/电量检测导出/");
                GlassCard exp = s.card(26, 14);
                exp.addView(Ui.tv(ctx, "三份报告，一个目录", 13.5f, Ui.SEMI, C.text));
                TextView et = s.text("HTML 是一份能直接打开看的图文报告；CSV 给表格软件；"
                        + "JSON 给脚本或别的工具。导完可以在应用内直接打开上一次的报告，"
                        + "不用去文件管理器里翻。", 11.5f, C.text2);
                LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                elp.topMargin = Ui.dp(6);
                exp.addView(et, elp);
                TextView open = smallButton("打开导出页", true, new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                        ExportPage.open(host);
                    }
                });
                LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                olp.topMargin = Ui.dp(9);
                exp.addView(open, olp);
                s.add(exp, 8);

                s.section("备份与恢复", "换机、清数据前留底");
                GlassCard bak = s.card(26, 14);
                TextView bt = s.text("备份把日/小时汇总、应用排行、组件占比与充电记录写成一份 JSON；"
                        + "恢复会先清空现有聚合数据再整份导入。逐秒原始采样不进入备份 —— "
                        + "两天 1 秒采样就是十几万行，信息其实已经在日汇总里了。", 11.5f, C.text2);
                bak.addView(bt);
                LinearLayout bb = Ui.row(ctx);
                TextView b1 = smallButton("备份数据", false, new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                        host.backupData();
                    }
                });
                TextView b2 = smallButton("恢复数据", false, new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                        confirmRestore();
                    }
                });
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.topMargin = Ui.dp(10);
                bak.addView(btnRow(b1, b2), blp);
                s.add(bak, 8);

                s.section("清理", "只删你要删的那一部分");
                GlassCard clr = s.card(26, 14);
                TextView c1 = smallButton("清空充电记录", false, new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                        confirmClearCharges();
                    }
                });
                TextView c2 = smallButton("清空全部统计", false, new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                        confirmClear();
                    }
                });
                clr.addView(btnRow(c1, c2));
                TextView ct = s.text("「清空充电记录」只删充放电历史，逐秒采样、日汇总、应用排行都保留；"
                        + "「清空全部统计」才会把采样与汇总一起清掉，且不可恢复。",
                        11.5f, C.text3);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.topMargin = Ui.dp(8);
                clr.addView(ct, clp);
                s.add(clr, 8);

                s.pairActions("数据是怎么来的", new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                        DataGuide.open(host);
                    }
                }, "完成", new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                    }
                });
            }
        }));
    }

    /** 关于与更新二级页 */
    private void aboutSheet() {
        host.openSheet(new Sheet(host, "关于与更新", Version.TAG + " · 单机 · 不联网存储").body(new Sheet.Body() {
            @Override
            public void build(Sheet s) {
                GlassCard top = s.card(26, 14);
                LinearLayout head = Ui.row(ctx);
                head.addView(Ui.tv(ctx, "电量检测系统", 15, Ui.SEMI, C.text));
                head.addView(new View(ctx), Ui.lpw(1));
                head.addView(s.pill("v" + Version.NAME, C.accent));
                top.addView(head);
                top.addView(s.infoRow("版本", Version.TAG + " · versionCode " + Version.CODE));
                top.addView(s.infoRow("包名", "com.batteryscope.app"));
                top.addView(s.infoRow("数据通道", Shell.mode() == Shell.Mode.ROOT ? "Root"
                        : (Shell.mode() == Shell.Mode.SHIZUKU ? "Shizuku" : "常规模式")));
                top.addView(s.infoRow("系统要求", "Android 8.0 及以上"));
                s.add(top, 2);

                s.section("本版更新", "只列这一版");
                GlassCard log = s.card(26, 14);
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < Version.CHANGES.length; i++) {
                    if (i > 0) sb.append('\n');
                    sb.append("· ").append(Version.CHANGES[i]);
                }
                TextView body = s.text(sb.toString(), 12, C.text2);
                body.setLineSpacing(Ui.dpf(5), 1f);
                log.addView(body);
                s.add(log, 8);

                s.section("在线更新", "从 GitHub 取正式版");
                GlassCard upd = s.card(26, 14);
                long at = Prefs.updateLastCheck();
                LinearLayout check = SettingRow.of(ctx, "升", C.accent, "检查更新",
                        at <= 0 ? "还没检查过 · 点这一行取最新正式版" : "上次检查：" + ago(at),
                        SettingRow.value(ctx, Version.TAG));
                check.addView(SettingRow.arrow(ctx));
                check.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        host.checkUpdate(true);
                    }
                });
                upd.addView(check);
                upd.addView(s.divider());

                Switch auto = new Switch(ctx);
                auto.setChecked(Prefs.updateAuto());
                auto.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean v) {
                        Prefs.updateAuto(v);
                        host.toast(v ? "启动时会自动检查新版本（6 小时最多一次）"
                                : "已关闭自动检查，仍可手动点「检查更新」");
                    }
                });
                upd.addView(SettingRow.of(ctx, "自", C.accentAlt, "启动时自动检查",
                        "只在发现新版本时弹页；已跳过的版本不再打扰", auto));

                final String skip = Prefs.updateSkip();
                if (skip.length() > 0) {
                    upd.addView(s.divider());
                    LinearLayout sr = SettingRow.of(ctx, "跳", C.text3, "恢复已跳过的版本",
                            skip + " 已跳过，不会再自动提醒；点这里恢复", SettingRow.arrow(ctx));
                    sr.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            Prefs.updateSkip("");
                            host.toast("已恢复 " + skip + " 的更新提醒，下次检查会正常弹出");
                            v.setAlpha(0.5f);
                            v.setOnClickListener(null);
                            v.setClickable(false);
                        }
                    });
                    upd.addView(sr);
                }
                upd.addView(s.divider());
                TextView badge = s.text("下载的安装包会先核对签名：只有和已装版本同一个证书才允许覆盖安装，"
                        + "避免装到第三方改过的包。", 11.5f, C.text3);
                upd.addView(badge);
                s.add(upd, 8);

                s.section("源码与口径", "全部读得到");
                GlassCard gh = s.card(26, 14);
                LinearLayout grow = Ui.row(ctx);
                GitHubIcon gi = new GitHubIcon(ctx);
                grow.addView(gi, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40)));
                LinearLayout gc = Ui.column(ctx);
                gc.setPadding(Ui.dp(11), 0, 0, 0);
                gc.addView(Ui.tv(ctx, "GitHub 仓库", 13.5f, Ui.SEMI, C.text));
                gc.addView(Ui.tv(ctx, "H-9W/batteryscope · 源码 · 版本记录", 11, Ui.REG, C.text3));
                grow.addView(gc, Ui.lpw(1));
                grow.addView(SettingRow.arrow(ctx));
                grow.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        host.openGitHub();
                    }
                });
                gh.addView(grow);
                gh.addView(s.divider());
                LinearLayout guide = SettingRow.of(ctx, "释", C.text3, "数据是怎么来的",
                        "双引擎、四路通道、容量、健康度、循环次数，全部用大白话讲一遍",
                        SettingRow.arrow(ctx));
                guide.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        DataGuide.open(host);
                    }
                });
                gh.addView(guide);
                s.add(gh, 8);

                TextView foot = s.text("读数只存在本机 SQLite 里；网络只用于从 GitHub 检查版本与下载安装包。"
                        + "没有任何账号、没有云端同步、不上传使用记录。", 11.5f, C.text3);
                s.add(foot, 10);

                s.primaryAction("完成", new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                    }
                });
            }
        }));
    }

    // ------------------------------------------------------------ 1.3.5 折叠组摘要

    private String engineSummary() {
        return Prefs.dualEngine()
                ? "双引擎 · " + primaryLabel(Prefs.primaryEngine()) : "仅自研";
    }

    private String channelSummary() {
        return Shell.mode() == Shell.Mode.ROOT ? "Root"
                : (Shell.mode() == Shell.Mode.SHIZUKU ? "Shizuku" : "常规模式");
    }

    private String sampleSummary() {
        int iv = Math.max(0, Math.min(INTERVALS.length - 1, intervalIndex()));
        return INTERVALS[iv] + " · 5 Hz 波形";
    }

    private String alertSummary() {
        return Prefs.alertOn() ? Prefs.alertLow() + "% · 开" : "已关闭";
    }

    private String dataSummary() {
        try {
            return repo.countSamples() + " 条记录";
        } catch (Throwable t) {
            return "本地数据";
        }
    }

    private String aboutSummary() {
        long at = Prefs.updateLastCheck();
        return com.batteryscope.app.Version.TAG + " · " + (at <= 0 ? "未检查" : ago(at));
    }

    private int intervalIndex() {        int v = Prefs.interval();
        if (v <= 1) return 0;
        if (v <= 5) return 1;
        if (v <= 10) return 2;
        return 3;
    }

    private int lowIndex() {
        int v = Prefs.alertLow();
        for (int i = 0; i < LOW_VALUES.length; i++) {
            if (v <= LOW_VALUES[i]) return i;
        }
        return LOW_VALUES.length - 1;
    }

    /**
     * 1.3.5：折叠分组。
     *
     * <p>1.3.4 之前设置页是「一节一张卡」从上铺到底，十节连着滚三屏还看不完 —— 一半是说明文字，
     * 一半是三个月才改一次的开关。现在每节压成一行：色块图标 + 标题 + 当前状态摘要 + 展开箭头，
     * 点标题展开正文；默认只展开「检测引擎 / 采样与外观」两组，其余点开再看。</p>
     *
     * <p>调用约定：先 group(...)，再把行 add 到 {@link #groupBody}（同类型的卡片内容容器）。</p>
     */
    private void group(String glyph, int color, String title, String summary, boolean open) {
        GlassCard c = card(24, 13);
        LinearLayout head = Ui.row(ctx);
        head.setPadding(0, 0, 0, 0);
        LinearLayout iconBox = Ui.row(ctx);
        iconBox.setGravity(Gravity.CENTER);
        iconBox.setBackground(Shapes.round(C.withAlpha(color, C.dark ? 0.22f : 0.12f), 10));
        int g = Glyph.from(glyph);
        if (g >= 0) {
            iconBox.addView(new Glyph(ctx, g, color),
                    new LinearLayout.LayoutParams(Ui.dp(19), Ui.dp(19)));
        } else {
            TextView icon = Ui.tv(ctx, glyph, 13, Ui.SEMI, color);
            icon.setGravity(Gravity.CENTER);
            icon.setIncludeFontPadding(false);
            iconBox.addView(icon);
        }
        head.addView(iconBox, new LinearLayout.LayoutParams(Ui.dp(30), Ui.dp(30)));

        LinearLayout mid = Ui.column(ctx);
        mid.setPadding(Ui.dp(11), 0, Ui.dp(8), 0);
        mid.addView(Ui.tv(ctx, title, 14, Ui.SEMI, C.text));
        head.addView(mid, Ui.lpw(1f));

        TextView sum = Ui.tv(ctx, summary == null ? "" : summary, 11, Ui.REG, C.text3);
        sum.setGravity(Gravity.END);
        head.addView(sum);
        TextView chev = Ui.tv(ctx, "›", 15, Ui.SEMI, C.text3);
        chev.setPadding(Ui.dp(10), 0, 0, 0);
        chev.setRotation(open ? 90f : 0f);
        head.addView(chev);
        c.addView(head);

        LinearLayout body = Ui.column(ctx);
        body.setPadding(0, Ui.dp(9), 0, 0);
        body.setVisibility(open ? View.VISIBLE : View.GONE);
        c.addView(body);

        final LinearLayout fb = body;
        head.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean vis = fb.getVisibility() == View.VISIBLE;
                fb.setVisibility(vis ? View.GONE : View.VISIBLE);
                chev.animate().rotation(vis ? 0f : 90f).setDuration(180).start();
            }
        });
        add(c, 0);
        groupBody = body;
        switch (title) {
            case "检测引擎":
                sumEngine = sum;
                break;
            case "数据通道":
                sumChannel = sum;
                break;
            case "数据与导出":
                sumData = sum;
                break;
            case "电量提醒":
                sumAlert = sum;
                break;
            case "采样与外观":
                sumSample = sum;
                break;
            default:
                break;
        }
    }

    private void rebuildActivation() {
        if (actBox == null) return;        clear(actBox);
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
        if (sumChannel != null) {
            sumChannel.setText(Shell.mode() == Shell.Mode.ROOT ? "Root"
                    : (Shell.mode() == Shell.Mode.SHIZUKU ? "Shizuku" : "常规模式"));
        }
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
        t.setSingleLine(true);
        // 1.3.5：同一行里的按钮必须一样高、一样宽、字完整
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            t.setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1,
                    android.util.TypedValue.COMPLEX_UNIT_SP);
        }
        t.setMinHeight(Ui.dp(34));
        t.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(10), Ui.dp(6));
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
        if (sumData != null) sumData.setText(n + " 条记录");
        if (dataVal != null) dataVal.setText(n + " 条记录");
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
