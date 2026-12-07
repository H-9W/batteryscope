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
import com.batteryscope.app.Prefs;
import com.batteryscope.app.Ui;
import com.batteryscope.app.core.Shell;
import com.batteryscope.app.core.ShizukuBridge;
import com.batteryscope.app.data.BatteryReader;

public class SettingsPage extends Page {

    private LinearLayout actBox;
    private LinearLayout dataBox;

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

        // 1.2.2：按需求移除「玻璃模糊强度」设置，改为固定强度（GlassCard/Backdrop 用常量），
        // 界面不再暴露这一项，也不再写 blur 偏好。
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
                // 1.1.3：把点击位置传给宿主，换肤改成从这一处圆形扩散
                int[] xy = new int[2];
                tc.getLocationInWindow(xy);
                host.applyThemeMode(index - 1,
                        xy[0] + tc.getWidth() / 2f,
                        xy[1] + tc.getHeight() / 2f);
            }
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(40));
        tlp.topMargin = Ui.dp(8);
        app.addView(tc, tlp);

        app.addView(divider());

        LinearLayout mr = Ui.row(ctx);
        LinearLayout mc = Ui.column(ctx);
        mc.addView(Ui.tv(ctx, "多核验证", 13, Ui.SEMI, C.text));
        TextView msub = Ui.tv(ctx, "默认开启 · 框架 / 系统节点 / 电荷长窗 / 短窗差分四路独立互校，"
                + "任两路吻合才判可信，单源会明确标注", 11.5f, Ui.REG, C.text3);
        mc.addView(msub);
        mr.addView(mc, Ui.lpw(1));
        Switch msw = new Switch(ctx);
        msw.setChecked(Prefs.multiCore());
        msw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean v) {
                Prefs.multiCore(v);
                host.refreshDashboard();
                android.widget.Toast.makeText(ctx, v
                                ? "多核验证已开启：功率要至少两路吻合才算可信"
                                : "多核验证已关闭：只显示单路原始读数",
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        mr.addView(msw);
        app.addView(mr);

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

        LinearLayout wr = Ui.row(ctx);
        LinearLayout wc = Ui.column(ctx);
        wc.addView(Ui.tv(ctx, "桌面小组件 / 桌面图标", 13, Ui.SEMI, C.text));
        TextView wsub = Ui.tv(ctx, "4×2 圆环，或一个随电量变的桌面图标", 11.5f, Ui.REG, C.text3);
        wc.addView(wsub);
        wr.addView(wc, Ui.lpw(1));
        wr.addView(smallButton("放到桌面", true, new Runnable() {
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
        TextView wstat = Ui.tv(ctx, widgetState(), 11, Ui.REG,
                com.batteryscope.app.svc.WidgetPush.count(ctx) > 0 ? C.green : C.text3);
        LinearLayout.LayoutParams wslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wslp.topMargin = Ui.dp(6);
        app.addView(wstat, wslp);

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
                + "适合换机或清数据前留底（逐秒原始采样不备份，两天十几万行且信息已在日汇总里）。"
                + "「清空充电记录」只删充电历史，采样与应用排行不受影响",
                11.5f, Ui.REG, C.text3);
        bakHint.setLineSpacing(Ui.dpf(3), 1f);
        LinearLayout.LayoutParams bhlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bhlp.topMargin = Ui.dp(7);
        dc.addView(bakHint, bhlp);
        add(dc, 0);

        // ---------------- 口径说明
        section("统计口径", "大白话版");
        GlassCard sc = card(24, 16);
        TextView s1 = Ui.tv(ctx, "· 「今日损耗」怎么算：直接看电池自己的电量记账器掉了多少电，"
                + "掉了多少就记多少；没有这个记账器的机型，改用「电流 × 时间」估出来，误差会大一些。\n"
                + "· 实时功率：电压 × 电流。充电时算「进电池的功率」，放电时算「正在用掉的功率」。\n"
                + "· 应用排行：系统每隔几秒记一次每个 App 用了多少电，我们把两次的差额攒起来，"
                + "按天记账；1 / 7 / 15 / 30 天就是把对应天数的数加起来。\n"
                + "· 屏幕 / 处理器 / 待机 / 无线：这四项直接抄系统的分项统计，不是我们自己算的。\n"
                + "· 充电记录：插上电源开始记，拔掉就结束；如果一直插着超过 10 小时会截断，"
                + "免得把睡觉时间都算成充电。\n"
                + "· 容量健康度：满充容量 ÷ 设计容量，需要 Root 或 Shizuku 才读得到；"
                + "三路核对结果在详情页「电池数据核对」里。\n"
                + "· 全程只读，不改系统任何设置，也不上传任何数据。", 12, Ui.REG, C.text2);
        s1.setLineSpacing(Ui.dpf(5), 1f);
        sc.addView(s1);
        add(sc, 0);

        // 1.2：所有术语集中到一个白话页面，这里只放入口
        GlassCard gdc = card(24, 4);
        LinearLayout gdr = Ui.row(ctx);
        gdr.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(12));
        LinearLayout gdcol = Ui.column(ctx);
        gdcol.addView(Ui.tv(ctx, "数据是怎么来的", 13.5f, Ui.SEMI, C.text));
        gdcol.addView(Ui.tv(ctx, "多核验证、容量、健康度、循环次数，全部用大白话讲一遍",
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

        // 1.1.3：GitHub 图标入口，点图标或整行都会跳到仓库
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
}
