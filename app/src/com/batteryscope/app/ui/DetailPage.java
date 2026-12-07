package com.batteryscope.app.ui;

import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.batteryscope.app.C;
import com.batteryscope.app.Fmt;
import com.batteryscope.app.Ui;
import com.batteryscope.app.core.LiveStream;
import com.batteryscope.app.core.Shell;
import com.batteryscope.app.data.BatteryAudit;
import com.batteryscope.app.data.Repo;
import com.batteryscope.app.data.Snap;
import com.batteryscope.app.engine.EngineHub;
import com.batteryscope.app.engine.Fusion;
import com.batteryscope.app.engine.Meter;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

public class DetailPage extends Page {

    private static final String[] METRICS = {"功率", "电流", "电压"};
    private LiveChart chartP, chartI, chartV;
    private TextView tvNow, tvMax, tvAvg;
    private int metric = 0;
    private boolean liveOn = false;
    private final float[] statBuf = new float[LiveStream.CAP];
    private final long[] statTs = new long[LiveStream.CAP];

    private BatteryInfoCard infoCard;
    private TextView vVolt, vCur, vTemp, vLevel, vFull, vDesign, vHealth, vCycle, vTech, vStatus,
            vSysHealth, tHealthSub, tSysSub, tFullSub, tCycleSub, tAuditVal;
    private BatteryAudit audit;
    private long auditAt;
    private BarChart dayChart;
    private TextView tv30;
    private LinearLayout chargeBox;
    private TextView chargeHead;
    private long lastChargeDraw = 0;

    private long lastRefresh = 0;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean loadingSys;

    public DetailPage(MainActivity h) {
        super(h);
    }

    @Override
    public void build() {
        header("电池详情", "实时曲线 · 电池健康 · 长期损耗");

        // ---------------- 实时曲线（1.3.5：三条线分开画，各自刻度，不再叠在一张图里切来切去）
        GlassCard live = card(28, 18);
        LinearLayout head = Ui.row(ctx);
        head.addView(Ui.tv(ctx, "实时趋势", 15, Ui.SEMI, C.text));
        head.addView(new View(ctx), Ui.lpw(1));
        head.addView(Ui.tv(ctx, "三条曲线 · 各自刻度", 10.5f, Ui.REG, C.text3));
        live.addView(head);

        chartP = new LiveChart(ctx);
        chartP.setMetric(0);
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(108));
        p1.topMargin = Ui.dp(8);
        live.addView(chartP, p1);

        chartI = new LiveChart(ctx);
        chartI.setMetric(1);
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(96));
        p2.topMargin = Ui.dp(14);
        live.addView(chartI, p2);

        chartV = new LiveChart(ctx);
        chartV.setMetric(2);
        LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(84));
        p3.topMargin = Ui.dp(14);
        live.addView(chartV, p3);
        add(live, 0);

        // ---------------- 电池参数（1.3：整块换成 BatteryInfoCard 新架构）
        infoCard = new BatteryInfoCard(ctx);
        infoCard.blur(false);
        vVolt = infoCard.vVolt;
        vCur = infoCard.vCur;
        vTemp = infoCard.vTemp;
        vLevel = infoCard.vLevel;
        vFull = infoCard.vFull;
        vDesign = infoCard.vDesign;
        vHealth = infoCard.vHealth;
        vCycle = infoCard.vCycle;
        vTech = infoCard.vTech;
        vStatus = infoCard.vStatus;
        vSysHealth = infoCard.vSysHealth;
        tHealthSub = infoCard.tHealthSub;
        tSysSub = infoCard.tSysSub;
        tFullSub = infoCard.tFullSub;
        tCycleSub = infoCard.tCycleSub;
        add(infoCard, 0);

        // 三路交叉核对入口（1.2 新增：健康度不再只给一个裸数字）
        GlassCard auditCard = card(24, 4);
        LinearLayout auditRow = Ui.row(ctx);
        auditRow.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(12));
        auditRow.addView(Ui.tv(ctx, "电池数据核对", 13.5f, Ui.SEMI, C.text));
        View af = new View(ctx);
        auditRow.addView(af, Ui.lpw(1));
        tAuditVal = Ui.tv(ctx, "三路交叉验证", 12.5f, Ui.SEMI, C.accent);
        auditRow.addView(tAuditVal);
        auditRow.addView(Ui.tv(ctx, " ›", 14, Ui.SEMI, C.accent));
        auditCard.addView(auditRow);
        auditRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                auditSheet();
            }
        });
        add(auditCard, 8);

        // ---------------- 充电记录
        section("充电记录", "插拔一次记一条");
        GlassCard chg = card(26, 16);
        chargeHead = Ui.tv(ctx, "--", 13, Ui.SEMI, C.text2);
        chg.addView(chargeHead);
        chargeBox = Ui.column(ctx);
        LinearLayout.LayoutParams cbl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbl.topMargin = Ui.dp(4);
        chg.addView(chargeBox, cbl);
        add(chg, 0);

        // ---------------- 30 天
        section("30 天损耗", "按日");
        GlassCard c30 = card(26, 16);
        tv30 = Ui.tv(ctx, "--", 13, Ui.SEMI, C.text2);
        c30.addView(tv30);
        dayChart = new BarChart(ctx);
        LinearLayout.LayoutParams lp30 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(124));
        lp30.topMargin = Ui.dp(10);
        c30.addView(dayChart, lp30);
        add(c30, 0);

        // ---------------- 今日逐小时：不再和概览页重复画一遍图，只留一个入口
        // 1.2.1：概览页「今日损耗」里已经有 24 段小时图 + 与今日累计的对账，
        // 详情页原来又画一份，同一份数据两处维护、两处不一致时还会互相打脸。
        GlassCard hourLink = card(24, 4);
        LinearLayout hrow = Ui.row(ctx);
        hrow.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(12));
        LinearLayout hcol = Ui.column(ctx);
        hcol.addView(Ui.tv(ctx, "今日逐小时", 13.5f, Ui.SEMI, C.text));
        hcol.addView(Ui.tv(ctx, "24 段 · 含小时合计对账", 10.5f, Ui.REG, C.text3));
        hrow.addView(hcol, Ui.lpw(1));
        hrow.addView(Ui.tv(ctx, "去概览看 ›", 12.5f, Ui.SEMI, C.accent));
        hourLink.addView(hrow);
        hrow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.openLossDetail();
            }
        });
        add(hourLink, 8);

        refresh(false);
    }

    private TextView statCell(LinearLayout box, String label) {
        LinearLayout c = Ui.column(ctx);
        c.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        // 1.3.5：三格读数原来贴着左边缘起排，看着像整行往左飘；现在每格内部居中
        TextView v = Ui.tv(ctx, "--", 15, Ui.SEMI, C.text);
        v.setGravity(android.view.Gravity.CENTER);
        TextView l = Ui.tv(ctx, label, 11, Ui.REG, C.text3);
        l.setGravity(android.view.Gravity.CENTER);
        c.addView(v, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(1);
        c.addView(l, lp);
        box.addView(c, Ui.lpw(1));
        return v;
    }

    @Override
    public void onShow() {
        liveStart();
        refresh(false);
    }

    @Override
    public void onHide() {
        liveEnd();
    }

    private void liveStart() {
        if (liveOn) return;
        liveOn = true;
        LiveStream.acquire(ctx);
    }

    private void liveEnd() {
        if (!liveOn) return;
        liveOn = false;
        LiveStream.release();
    }

    @Override
    public void onTick() {
        refreshStats();
        if (System.currentTimeMillis() - lastRefresh > 5000) refresh(false);
    }

    public void refresh(boolean force) {
        lastRefresh = System.currentTimeMillis();
        refreshStats();

        Snap s = reader.read(false);
        // 1.3：电池信息整块由 BatteryInfoCard 渲染，双引擎结果一并注入
        Fusion.Dual d = EngineHub.dual(ctx, s);
        if (infoCard != null) infoCard.bind(s, d);
        vTech.setText(s.tech == null ? "锂离子" : s.tech);
        vStatus.setText(statusText(s.status, s.plugged));

        loadSys(s);
        drawDays();
        drawCharges();
    }

    // ------------------------------------------------------------ 充电记录

    /**
     * 一次充电 = 插上电源到拔掉。正在充的那次实时显示（时长 / 充入 / 均值 / 峰值 / 温度），
     * 历史按倒序取最近几条，末尾给近 30 天汇总。
     */
    private void drawCharges() {
        if (chargeBox == null) return;
        lastChargeDraw = System.currentTimeMillis();
        clear(chargeBox);

        List<Repo.ChargeRec> all = repo.charges(60);
        Repo.ChargeRec open = null;
        for (Repo.ChargeRec r : all) {
            if (!r.done) {
                open = r;
                break;
            }
        }
        int total = 0;
        try {
            total = repo.chargeCount();
        } catch (Throwable ignored) {
        }
        Repo.ChargeSum sum = repo.chargeSummary(30);

        if (open != null) {
            long dur = System.currentTimeMillis() - open.start;
            LinearLayout box = Ui.column(ctx);
            box.setBackground(Shapes.round(C.withAlpha(C.green, C.dark ? 0.14f : 0.09f), 18));
            int p = Ui.dp(12);
            box.setPadding(p, p, p, p);

            LinearLayout top = Ui.row(ctx);
            TextView dot = new TextView(ctx);
            dot.setText("●");
            dot.setTextSize(9);
            dot.setTextColor(C.green);
            top.addView(dot);
            TextView t = Ui.tv(ctx, "本次充电 " + Fmt.dur(dur), 13, Ui.SEMI, C.text);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.leftMargin = Ui.dp(6);
            top.addView(t, tlp);
            top.addView(new View(ctx), Ui.lpw(1));
            top.addView(Ui.tv(ctx, Fmt.hm(open.start) + " 起", 11.5f, Ui.REG, C.text3));
            box.addView(top);

            LinearLayout stats = Ui.row(ctx);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = Ui.dp(10);
            bigStat(stats, "充入", open.mah > 0 ? Fmt.mah(open.mah) : "--");
            bigStat(stats, "平均", open.avgMw > 0 ? Fmt.power(open.avgMw / 1000.0) : "--");
            bigStat(stats, "峰值", open.peakMw > 0 ? Fmt.power(open.peakMw / 1000.0) : "--");
            bigStat(stats, "最高温", open.tempMax > 0
                    ? String.format(Locale.US, "%.1f℃", open.tempMax) : "--");
            box.addView(stats, slp);

            TextView lv = Ui.tv(ctx, Math.round(open.pctStart) + "% → " + Math.round(open.pctEnd) + "%",
                    11.5f, Ui.REG, C.text3);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.topMargin = Ui.dp(6);
            box.addView(lv, llp);

            // 1.1.3：补上电源类型、平均电压与每小时充入速度
            StringBuilder extra = new StringBuilder("电源 ").append(open.plugLabel());
            if (open.voltAvg > 0) {
                extra.append(String.format(Locale.US, " · %.2f V", open.voltAvg / 1000.0));
            }
            double rate = open.pctPerHour();
            if (rate > 0) extra.append(String.format(Locale.US, " · %.0f%%/h", rate));
            TextView ex = Ui.tv(ctx, extra.toString(), 11, Ui.REG, C.text3);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.topMargin = Ui.dp(2);
            box.addView(ex, elp);
            chargeBox.addView(box);
        }

        int shown = 0;
        for (Repo.ChargeRec r : all) {
            if (!r.done || r.mah <= 0 || shown >= 6) continue;
            chargeBox.addView(chargeRow(r));
            shown++;
        }
        if (total > shown) {
            chargeBox.addView(moreRow(total));
        }

        if (open == null && shown == 0) {
            TextView empty = Ui.tv(ctx, "还没有充电记录。插上电源后自动开始记录，拔掉即生成一条完整的"
                    + "充电记录（充入电量、时长、平均/峰值功率、温度区间）。", 12, Ui.REG, C.text3);
            empty.setLineSpacing(Ui.dpf(4), 1f);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.topMargin = Ui.dp(6);
            chargeBox.addView(empty, elp);
        }

        if (sum.count > 0) {
            String head = "近 30 天 " + sum.count + " 次 · 合计 " + Fmt.mah(sum.mah)
                    + " · 平均 " + Fmt.dur(sum.durMs / Math.max(1, sum.count));
            if (sum.peakMw > 0) head += " · 峰值 " + Fmt.power(sum.peakMw / 1000.0);
            chargeHead.setText(head);
        } else {
            chargeHead.setText("插拔一次记一条，长期保留在本地");
        }
    }

    private void bigStat(LinearLayout box, String label, String value) {
        LinearLayout c = Ui.column(ctx);
        c.addView(Ui.tv(ctx, value, 13, Ui.SEMI, C.text));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(1);
        c.addView(Ui.tv(ctx, label, 10.5f, Ui.REG, C.text3), lp);
        box.addView(c, Ui.lpw(1));
    }

    private View chargeRow(final Repo.ChargeRec r) {
        LinearLayout row = Ui.row(ctx);
        row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));

        LinearLayout mid = Ui.column(ctx);
        String day = Fmt.day(r.start);
        String range = (isToday(r.start) ? "" : day + " ") + Fmt.hm(r.start) + "–" + Fmt.hm(r.end);
        mid.addView(Ui.tv(ctx, range, 12.5f, Ui.SEMI, C.text));
        String sub = Math.round(r.pctStart) + "% → " + Math.round(r.pctEnd) + "% · "
                + Fmt.dur(r.durMs());
        if (r.avgMw > 0) sub += " · 均 " + Fmt.power(r.avgMw / 1000.0);
        if (r.tempMax > 0) sub += " · " + String.format(Locale.US, "%.1f℃", r.tempMax);
        TextView s = Ui.tv(ctx, sub, 11, Ui.REG, C.text3);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(2);
        mid.addView(s, slp);
        row.addView(mid, Ui.lpw(1));

        LinearLayout right = Ui.column(ctx);
        right.setGravity(Gravity.END);
        TextView mah = Ui.tv(ctx, "+" + Fmt.mah(r.mah), 13, Ui.SEMI, C.green);
        mah.setGravity(Gravity.END);
        right.addView(mah);
        double rate = r.pctPerHour();
        if (rate > 0) {
            TextView rt = Ui.tv(ctx, String.format(Locale.US, "%.0f%%/h", rate), 10, Ui.REG, C.text3);
            rt.setGravity(Gravity.END);
            right.addView(rt);
        }
        row.addView(right);

        LinearLayout wrap = Ui.column(ctx);
        wrap.addView(row);
        View div = new View(ctx);
        div.setBackgroundColor(C.divider);
        wrap.addView(div, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));

        wrap.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                chargeDetail(r);
            }
        });
        return wrap;
    }

    /** 历史超过 6 条时的入口，点开是完整的二级页面 */
    private View moreRow(final int total) {
        TextView t = Ui.tv(ctx, "查看全部 " + total + " 条充电记录 ›", 12.5f, Ui.SEMI, C.accent);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(11), 0, Ui.dp(3));
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAllCharges();
            }
        });
        return t;
    }

    /** 全部充电记录：改成二级页面（1.1.3），按天分组，可滚动，样式与应用一致 */
    private void showAllCharges() {
        final List<Repo.ChargeRec> all = repo.charges(400);
        final Repo.ChargeSum sum30 = repo.chargeSummary(30);
        host.openSheet(new Sheet(host, "全部充电记录", "按天分组 · 点开看单次明细")
                .body(new Sheet.Body() {
                    @Override
                    public void build(Sheet s) {
                        int n = 0;
                        double mah = 0;
                        for (Repo.ChargeRec r : all) {
                            if (r.done && r.mah > 0) {
                                n++;
                                mah += r.mah;
                            }
                        }
                        GlassCard c = s.card(28, 18);
                        c.strong(true);
                        c.addView(Ui.tv(ctx, "合计", 12, Ui.REG, C.text3));
                        c.addView(Ui.value(ctx, Fmt.mah(mah), 30));
                        TextView sub = Ui.tv(ctx, n + " 次 · 平均 "
                                + Fmt.mah(n > 0 ? mah / n : 0) + " · 近 30 天 "
                                + sum30.count + " 次", 11.5f, Ui.REG, C.text3);
                        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        slp.topMargin = Ui.dp(3);
                        c.addView(sub, slp);
                        s.add(c, 2);

                        if (n == 0) {
                            TextView empty = s.text("还没有已完成的充电记录。插上电源开始记录，"
                                    + "拔掉即生成一条完整记录。", 12, C.text3);
                            s.add(empty, 14);
                            return;
                        }

                        String lastDay = null;
                        GlassCard list = s.card(26, 12);
                        int shown = 0;
                        for (Repo.ChargeRec r : all) {
                            if (!r.done || r.mah <= 0) continue;
                            String d = Fmt.day(r.start);
                            if (lastDay == null || !lastDay.equals(d)) {
                                if (shown > 0) list.addView(s.divider());
                                TextView dh = Ui.tv(ctx, isToday(r.start) ? "今天 " + d : d,
                                        11.5f, Ui.SEMI, C.text3);
                                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                                        ViewGroup.LayoutParams.WRAP_CONTENT,
                                        ViewGroup.LayoutParams.WRAP_CONTENT);
                                dlp.topMargin = Ui.dp(6);
                                dlp.bottomMargin = Ui.dp(2);
                                list.addView(dh, dlp);
                                lastDay = d;
                            }
                            list.addView(chargeRow(r));
                            shown++;
                        }
                        s.add(list, 12);
                    }
                }));
    }

    /** 单次充电明细：一个新的二级页面，把这次会话的所有字段摊开 */
    private void chargeDetail(final Repo.ChargeRec r) {
        host.openSheet(new Sheet(host, "充电明细",
                Fmt.full(r.start) + " 起").body(new Sheet.Body() {
            @Override
            public void build(Sheet s) {
                GlassCard hero = s.card(28, 18);
                hero.strong(true);
                LinearLayout top = Ui.row(ctx);
                top.addView(Ui.tv(ctx, "充入电量", 12, Ui.REG, C.text3));
                top.addView(new View(ctx), Ui.lpw(1));
                top.addView(s.pill(r.plugLabel(), r.plug > 0 ? C.accent : C.text3));
                hero.addView(top);
                LinearLayout vv = Ui.row(ctx);
                vv.addView(Ui.value(ctx, "+" + Fmt.mah(r.mah), 32), Ui.lpw(1));
                TextView rate = Ui.tv(ctx, r.pctPerHour() > 0
                        ? String.format(Locale.US, "%.0f%%/h", r.pctPerHour()) : "--", 15, Ui.SEMI, C.accent);
                rate.setGravity(Gravity.END);
                vv.addView(rate);
                hero.addView(vv);
                TextView range = Ui.tv(ctx, Math.round(r.pctStart) + "% → " + Math.round(r.pctEnd)
                        + "%   ·   " + Fmt.dur(r.durMs()), 11.5f, Ui.REG, C.text2);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = Ui.dp(4);
                hero.addView(range, rlp);
                s.add(hero, 2);

                s.section("功率", null);
                GlassCard p = s.card(24, 16);
                p.addView(s.infoRow("平均功率", r.avgMw > 0 ? Fmt.power(r.avgMw / 1000.0) : "--"));
                p.addView(s.infoRow("峰值功率", r.peakMw > 0 ? Fmt.power(r.peakMw / 1000.0) : "--"));
                p.addView(s.infoRow("平均电压", r.voltAvg > 0
                        ? String.format(Locale.US, "%.2f V", r.voltAvg / 1000.0) : "--"));
                s.add(p, 8);

                s.section("时间与温度", null);
                GlassCard t = s.card(24, 16);
                t.addView(s.infoRow("开始", Fmt.full(r.start)));
                t.addView(s.infoRow("结束", r.done ? Fmt.full(r.end) : "仍在充电"));
                t.addView(s.infoRow("时长", Fmt.dur(r.durMs())));
                t.addView(s.infoRow("最高温度", r.tempMax > 0
                        ? String.format(Locale.US, "%.1f ℃", r.tempMax) : "--"));
                t.addView(s.infoRow("最低温度", r.tempMin > 0
                        ? String.format(Locale.US, "%.1f ℃", r.tempMin) : "--"));
                s.add(t, 8);

                TextView note = s.text("充入电量优先取电荷计数器差值，读不到该节点的机器按电流积分；"
                        + "单次超过 10 小时按截断处理，峰值超过均值 3 倍且高于 30 W 的读数按毛刺丢弃。",
                        11.5f, C.text3);
                s.add(note, 12);
            }
        }));
    }

    private static boolean isToday(long ts) {
        java.util.Calendar a = java.util.Calendar.getInstance();
        java.util.Calendar b = java.util.Calendar.getInstance();
        a.setTimeInMillis(ts);
        b.setTimeInMillis(System.currentTimeMillis());
        return a.get(java.util.Calendar.YEAR) == b.get(java.util.Calendar.YEAR)
                && a.get(java.util.Calendar.DAY_OF_YEAR) == b.get(java.util.Calendar.DAY_OF_YEAR);
    }

    /**
     * 电池参数统一走 BatteryAudit：满充/设计/健康度/循环/技术/系统状态一次算完，
     * 慢变量 10 分钟内不重复读，避免每 5 秒起一次 root 进程。
     */
    private void loadSys(final Snap s) {
        if (loadingSys) return;
        if (audit != null && System.currentTimeMillis() - auditAt < 60000) {
            applyAudit(audit);
            return;
        }
        loadingSys = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final BatteryAudit a;
                try {
                    a = BatteryAudit.run();
                } catch (Throwable t) {
                    loadingSys = false;
                    return;
                }
                auditAt = System.currentTimeMillis();
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        loadingSys = false;
                        audit = a;
                        applyAudit(a);
                    }
                });
            }
        }, "detail-audit").start();
    }

    /** 把核对结果铺到电池信息区（含每行的白话副标题） */
    private void applyAudit(BatteryAudit a) {
        vFull.setText(a.fullText());
        vDesign.setText(a.designText());
        vHealth.setText(a.healthText2());
        tHealthSub.setText(a.healthPct < 0 ? "读不到满充容量" : a.healthGrade());
        vSysHealth.setText(a.sysHealthText);
        tSysSub.setText("安全等级，不等于容量");
        vCycle.setText(a.cycleText());
        tCycleSub.setText(a.cycles > 0
                ? (a.cycles >= 500 ? "用得比较久了" : "正常范围")
                : "完整充放一次算一次");
        vTech.setText(a.techText());
        tFullSub.setText(a.healthPct < 0 ? "现在最多能装多少电" : "现在最多能装 " + a.healthText2());
        tAuditVal.setText(a.confText());
        tAuditVal.setTextColor(a.confidence == BatteryAudit.CONF_LOW ? C.orange : C.accent);
    }

    /** 「电池数据核对」二级页面：三路估算摆在一起，外加为什么要三路 */
    private void auditSheet() {
        final BatteryAudit a = audit;
        if (a == null) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final BatteryAudit r;
                    try {
                        r = BatteryAudit.run();
                    } catch (Throwable t) {
                        return;
                    }
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            audit = r;
                            auditAt = System.currentTimeMillis();
                            showAuditSheet(r);
                        }
                    });
                }
            }, "audit-sheet").start();
            return;
        }
        showAuditSheet(a);
    }

    private void showAuditSheet(final BatteryAudit a) {
        host.openSheet(new Sheet(host, "电池数据核对", "三路交叉 · 以容量为准").body(new Sheet.Body() {
            @Override
            public void build(final Sheet s) {
                GlassCard hero = s.card(28, 18);
                hero.strong(true);
                LinearLayout top = Ui.row(ctx);
                top.addView(Ui.tv(ctx, "容量健康度", 12, Ui.REG, C.text3));
                top.addView(new View(ctx), Ui.lpw(1));
                top.addView(s.pill(a.confText(), a.confidence == BatteryAudit.CONF_LOW ? C.orange : C.accent));
                hero.addView(top);
                LinearLayout vv = Ui.row(ctx);
                vv.addView(Ui.value(ctx, a.healthText2(), 34), Ui.lpw(1));
                TextView grade = Ui.tv(ctx, a.healthGrade(), 13, Ui.SEMI,
                        a.healthPct >= 85 ? C.green : (a.healthPct >= 70 ? C.orange : C.red));
                grade.setGravity(Gravity.END);
                vv.addView(grade);
                hero.addView(vv);
                TextView range = Ui.tv(ctx, a.fullText() + " / " + a.designText()
                        + "   ·   " + a.cycleText(), 11.5f, Ui.REG, C.text2);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = Ui.dp(5);
                hero.addView(range, rlp);
                s.add(hero, 2);

                s.section("三路估算", "互相独立的算法");
                GlassCard paths = s.card(26, 16);
                paths.addView(s.infoRow("① 内核学习值", a.fullText()));
                paths.addView(subLine(s, "电池管理芯片按每次充放电学出来的满充容量，最接近真实"));
                paths.addView(s.infoRow("② 电量仓比例推定", a.ccEstMah > 0 ? Fmt.mah(a.ccEstMah) : "不可用"));
                paths.addView(subLine(s, "电荷计数器 ÷ 当前电量。只在 20%–90% 之间采用，"
                        + "长期不校准会漂，所以当参考"));
                paths.addView(s.infoRow("③ 充电会话推定",
                        a.sessionEstMah > 0 ? Fmt.mah(a.sessionEstMah) : "样本不足"));
                paths.addView(subLine(s, a.sessionCount > 0
                        ? "取 " + a.sessionCount + " 次「涨幅 ≥10%、充入 ≥300 mAh」的完整会话"
                        : "多充放几次、每次跨 10 个百分点以上就会自动累积"));
                s.add(paths, 10);

                s.section("结论", null);
                GlassCard con = s.card(26, 16);
                TextView v = s.text(a.verdict, 13, C.text);
                v.setTypeface(Ui.SEMI);
                con.addView(v);
                TextView n = s.text(a.note, 11.5f, C.text2);
                LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                nlp.topMargin = Ui.dp(8);
                con.addView(n, nlp);
                s.add(con, 8);

                s.primaryAction("这些数字是怎么来的", new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                        main.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                DataGuide.open(host);
                            }
                        }, 260);
                    }
                });
            }
        }));
    }

    private TextView subLine(Sheet s, String text) {
        TextView t = s.text(text, 10.5f, C.text3);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(3);
        t.setLayoutParams(lp);
        return t;
    }

    /** 标题 + 一行白话副标题 + 右侧数值 */
    private LinearLayout subRow(String title, TextView sub, TextView value) {
        LinearLayout r = Ui.row(ctx);
        r.setPadding(0, Ui.dp(7), 0, Ui.dp(7));
        LinearLayout col = Ui.column(ctx);
        col.addView(Ui.tv(ctx, title, 13, Ui.REG, C.text2));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(1);
        col.addView(sub, slp);
        r.addView(col, Ui.lpw(1));
        value.setTextSize(13);
        value.setTypeface(Ui.SEMI);
        value.setTextColor(C.text);
        r.addView(value, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return r;
    }

    private String statusText(int status, boolean plugged) {
        if (status == android.os.BatteryManager.BATTERY_STATUS_CHARGING) return "充电中";
        if (status == android.os.BatteryManager.BATTERY_STATUS_FULL) return "已充满";
        if (status == android.os.BatteryManager.BATTERY_STATUS_DISCHARGING) return plugged ? "已接入电源" : "放电中";
        return plugged ? "已接入电源" : "未充电";
    }

    /** 当前 / 峰值 / 平均都取自实时流缓冲，1Hz 刷新，和曲线同一个数据源 */
    private void refreshStats() {
        // 1.3.5：三条曲线各自在头部显示当前值，这里不再维护底部三格；旧字段为空时直接跳过
        if (tvNow == null) return;
        int n = LiveStream.fill(statBuf, statTs, metric);
        if (n < 2) {
            return;
        }
        float last = statBuf[n - 1];
        double sum = 0;
        int m = 0;
        float[] pos = new float[n];
        for (int i = 0; i < n; i++) {
            if (statBuf[i] > 0) {
                pos[m++] = statBuf[i];
                sum += statBuf[i];
            }
        }
        if (m == 0) {
            return;
        }
        // 1.3：先按中位数识别「坏帧尖峰」，峰值只在正常量级里取。
        // 一帧单位错位能把峰值顶到 34 W，而真实充电只有 1 W —— 这种数不该进统计。
        java.util.Arrays.sort(pos, 0, m);
        float med = pos[m / 2];
        float cap = metric == 0 ? Math.max(med * 4f, med + 3000f)
                : (metric == 1 ? Math.max(med * 4f, med + 1500f) : med + 500f);
        float peak = 0f;
        for (int i = 0; i < m; i++) {
            if (pos[i] <= cap) peak = Math.max(peak, pos[i]);
        }
        if (peak <= 0) peak = med;
        tvNow.setText(fmtMetric(last));
        tvMax.setText(fmtMetric(peak));
        tvAvg.setText(fmtMetric((float) (sum / m)));
    }

    private String fmtMetric(float x) {
        if (metric == 0) return Fmt.power(x / 1000.0);
        if (metric == 1) return Math.round(x) + " mA";
        return String.format(Locale.US, com.batteryscope.app.core.LiveStream.voltEstimated()
                ? "≈%.2f V" : "%.2f V", x);
    }

    private void drawDays() {
        List<Repo.DayBar> bars = repo.bars(30);
        float[] v = new float[bars.size()];
        String[] labels = new String[bars.size()];
        for (int i = 0; i < bars.size(); i++) {
            v[i] = (float) bars.get(i).mah;
            Repo.DayBar b = bars.get(i);
            labels[i] = (i % 5 == 0 || i == bars.size() - 1) ? b.day.substring(5) : "";
        }
        dayChart.setData(v, labels, bars.size() - 1, C.accent);
        tv30.setText("合计 " + Fmt.mah(repo.sumMah(bars)) + " · 日均 "
                + Fmt.mah(repo.sumMah(bars) / 30.0));
    }
}
