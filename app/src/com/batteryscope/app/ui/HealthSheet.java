package com.batteryscope.app.ui;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batteryscope.app.C;
import com.batteryscope.app.Fmt;
import com.batteryscope.app.Ui;
import com.batteryscope.app.data.HealthReport;

import java.util.Locale;

/**
 * 电池体检（1.4 新增的二级页面）。
 *
 * <p>只做展示，不算数：分数与分项全部来自 {@link HealthReport}，
 * 这一层负责把「为什么是这个分」讲清楚 —— 每项都带原始数值、等级与一句人话解释，
 * 读不到的项目会明确标成「未读到」，不会静默消失。</p>
 */
public final class HealthSheet {

    private HealthSheet() {
    }

    public static void open(final MainActivity host) {
        final LinearLayout[] holder = new LinearLayout[1];
        final Sheet sh = new Sheet(host, "电池体检", "容量 · 循环 · 温度 · 习惯");
        sh.body(new Sheet.Body() {
            @Override
            public void build(Sheet s) {
                LinearLayout root = Ui.column(host);
                holder[0] = root;
                s.add(root, 0);
                showLoading(host, root);
            }
        });
        sh.pairActions("数据怎么来的", new Runnable() {
            @Override
            public void run() {
                sh.closeNow();
                DataGuide.open(host);
            }
        }, "知道了", new Runnable() {
            @Override
            public void run() {
                sh.close();
            }
        });
        host.openSheet(sh);

        load(host, holder[0], sh);
    }

    /** 后台算，算完就地替换内容；不关页面、不闪一下 */
    private static void load(final MainActivity host, final LinearLayout root, final Sheet sh) {
        if (root == null) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final HealthReport r;
                try {
                    r = HealthReport.run();
                } catch (Throwable t) {
                    host.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (sh.isClosed() || root.getParent() == null) return;
                            root.removeAllViews();
                            root.addView(errorCard(host, "体检没跑完：" + t), lp());
                        }
                    });
                    return;
                }
                host.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (sh.isClosed() || root.getParent() == null) return;
                        root.removeAllViews();
                        build(host, root, r, sh);
                    }
                });
            }
        }, "health-report").start();
    }

    private static void showLoading(MainActivity host, LinearLayout root) {
        GlassCard card = new GlassCard(host);
        card.radius(28);
        int p = Ui.dp(18);
        card.setPadding(p, p, p, p);
        TextView t = Ui.tv(host, "正在读本机数据…", 13.5f, Ui.SEMI, C.text);
        card.addView(t);
        TextView s = Ui.tv(host, "容量与循环次数来自内核节点，温度和放电来自本机采样库；"
                + "读不到的项目会直接标「未读到」，不会拿默认值补。", 11.5f, Ui.REG, C.text3);
        s.setLineSpacing(Ui.dpf(4), 1f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(6);
        card.addView(s, slp);
        root.addView(card, lp());
    }

    private static void build(final MainActivity host, final LinearLayout root,
                              HealthReport r, final Sheet sh) {
        root.addView(hero(host, r), lp());
        if (!r.factors.isEmpty()) {
            section(host, root, "分项明细", r.factors.size() + " 项有数据");
            root.addView(factorCard(host, r), lp());
        }
        if (r.days > 0) {
            section(host, root, "近 7 天用电", "有数据的 " + r.days + " 天");
            root.addView(weekCard(host, r), lp());
        }
        if (r.chargeCount > 0) {
            section(host, root, "近 30 天充电", r.chargeCount + " 次");
            root.addView(chargeCard(host, r), lp());
        }
        if (r.advice.length() > 0) {
            section(host, root, "建议", null);
            root.addView(adviceCard(host, r), lp());
        }
        root.addView(howCard(host), lp());
        root.addView(againButton(host, root, sh), lp());
    }

    /** 1.4.1：页面开着的时候数据会变（刚充完电、跨了一天），给一个就地重算的按钮 */
    private static View againButton(final MainActivity host, final LinearLayout root, final Sheet sh) {
        TextView again = Ui.tv(host, "重新体检", 12.5f, Ui.SEMI, C.accent);
        again.setGravity(Gravity.CENTER);
        int v = Ui.dp(12);
        again.setPadding(v, v, v, v);
        again.setBackground(Shapes.stroke(C.withAlpha(C.accent, 0.06f), 18,
                C.withAlpha(C.accent, 0.35f), 1));
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (sh.isClosed() || root.getParent() == null) return;
                root.removeAllViews();
                showLoading(host, root);
                load(host, root, sh);
            }
        });
        return again;
    }

    // ---------------------------------------------------------------- 各块

    private static View hero(MainActivity host, HealthReport r) {
        GlassCard card = new GlassCard(host);
        card.radius(30);
        card.strong(true);
        card.blur(false);
        int p = Ui.dp(18);
        card.setPadding(p, p, p, p);

        LinearLayout top = Ui.row(host);
        LinearLayout left = Ui.column(host);
        LinearLayout numRow = Ui.row(host);
        TextView num = Ui.tv(host, r.hasScore() ? String.valueOf(r.score) : "—", 46, Ui.BOLD, C.text);
        num.setIncludeFontPadding(false);
        numRow.addView(num);
        TextView unit = Ui.tv(host, r.hasScore() ? " 分" : "", 13, Ui.SEMI, C.text3);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ulp.leftMargin = Ui.dp(3);
        ulp.bottomMargin = Ui.dp(9);
        ulp.gravity = Gravity.BOTTOM;
        numRow.addView(unit, ulp);
        left.addView(numRow);
        TextView sub = Ui.tv(host, r.hasScore() ? gradeLine(r) : "可打分的项目还不够", 11.5f, Ui.REG, C.text3);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(1);
        left.addView(sub, slp);
        top.addView(left, Ui.lpw(1));

        TextView pill = new TextView(host);
        pill.setText(r.label);
        pill.setTextSize(10.5f);
        pill.setTypeface(Ui.SEMI);
        int pc = r.hasScore() ? scoreColor(r.score) : C.text3;
        pill.setTextColor(pc);
        pill.setPadding(Ui.dp(10), Ui.dp(4), Ui.dp(10), Ui.dp(4));
        pill.setBackground(Shapes.round(C.withAlpha(pc, 0.13f), 11));
        top.addView(pill);
        card.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView verdict = Ui.tv(host, r.verdict, 13.5f, Ui.SEMI, C.text);
        verdict.setLineSpacing(Ui.dpf(4), 1f);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = Ui.dp(12);
        card.addView(verdict, vlp);

        if (r.note.length() > 0) {
            TextView note = Ui.tv(host, r.note, 11.5f, Ui.REG, C.text2);
            note.setLineSpacing(Ui.dpf(4), 1f);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.topMargin = Ui.dp(6);
            card.addView(note, nlp);
        }
        if (r.noteExtra.length() > 0) {
            TextView ex = Ui.tv(host, r.noteExtra, 10.5f, Ui.REG, C.text3);
            ex.setLineSpacing(Ui.dpf(4), 1f);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.topMargin = Ui.dp(5);
            card.addView(ex, elp);
        }

        TextView conf = Ui.tv(host, "容量可信度 " + r.confText()
                + " · " + "数据全部来自本机，不上传", 10.5f, Ui.REG, C.text3);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(8);
        card.addView(conf, clp);
        return card;
    }

    private static View factorCard(MainActivity host, HealthReport r) {
        GlassCard card = new GlassCard(host);
        card.radius(26);
        int p = Ui.dp(16);
        card.setPadding(p, p, p, p);
        boolean first = true;
        for (HealthReport.Factor f : r.factors) {
            if (!first) card.addView(divider(host));
            first = false;

            LinearLayout row = Ui.row(host);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setPadding(0, Ui.dp(6), 0, 0);
            row.addView(Ui.tv(host, f.name, 13, Ui.SEMI, C.text));
            row.addView(new View(host), Ui.lpw(1));
            TextView pill = new TextView(host);
            pill.setText(HealthReport.gradeText(f.grade));
            pill.setTextSize(10);
            pill.setTypeface(Ui.SEMI);
            int gc = gradeColor(f.grade);
            pill.setTextColor(gc);
            pill.setPadding(Ui.dp(8), Ui.dp(3), Ui.dp(8), Ui.dp(3));
            pill.setBackground(Shapes.round(C.withAlpha(gc, 0.13f), 10));
            row.addView(pill);
            TextView sc = Ui.tv(host, f.score + " 分", 11.5f, Ui.SEMI, C.text3);
            LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sclp.leftMargin = Ui.dp(8);
            row.addView(sc, sclp);
            card.addView(row);

            TextView value = Ui.tv(host, f.value, 12.5f, Ui.SEMI, C.text2);
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vlp.topMargin = Ui.dp(3);
            card.addView(value, vlp);

            card.addView(bar(host, f.score, gradeColor(f.grade)));

            TextView hint = Ui.tv(host, f.hint, 11, Ui.REG, C.text3);
            hint.setLineSpacing(Ui.dpf(3), 1f);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = Ui.dp(3);
            hlp.bottomMargin = Ui.dp(6);
            card.addView(hint, hlp);
        }
        // 读不到的项目也要占一行：不解释就消失，用户会以为是应用算错了
        if (!has(r, "capacity")) {
            card.addView(missing(host, "容量健康度", "未读到",
                    "需要内核的 charge_full / charge_full_design，激活 Root / Shizuku 后才有"));
        }
        if (!has(r, "cycles")) {
            card.addView(missing(host, "循环次数", "未读到",
                    "内核没有 cycle_count 节点的机型读不到，这一项不估算"));
        }
        if (!has(r, "temp")) {
            card.addView(missing(host, "充电温度", "还没有充电记录",
                    "插着电充一次，峰值温度就会记下来"));
        }
        if (!has(r, "deep")) {
            card.addView(missing(host, "深度放电", r.days > 0 ? "只有 " + r.days + " 天数据" : "还没有用电数据",
                    "至少要有 3 天的收尾电量才能判断习惯"));
        }
        return card;
    }

    private static boolean has(HealthReport r, String key) {
        for (HealthReport.Factor f : r.factors) {
            if (f.key.equals(key)) return true;
        }
        return false;
    }

    /** 「未读到」的一行：灰字，不计分，但把原因写清楚 */
    private static View missing(MainActivity host, String name, String value, String hint) {
        LinearLayout box = Ui.column(host);
        box.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.setPadding(0, Ui.dp(7), 0, Ui.dp(7));
        LinearLayout row = Ui.row(host);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(Ui.tv(host, name, 13, Ui.SEMI, C.text2));
        row.addView(new View(host), Ui.lpw(1));
        TextView pill = new TextView(host);
        pill.setText("未计分");
        pill.setTextSize(10);
        pill.setTypeface(Ui.SEMI);
        pill.setTextColor(C.text3);
        pill.setPadding(Ui.dp(8), Ui.dp(3), Ui.dp(8), Ui.dp(3));
        pill.setBackground(Shapes.round(C.withAlpha(C.text3, 0.10f), 10));
        row.addView(pill);
        box.addView(row);
        TextView v = Ui.tv(host, value, 12, Ui.REG, C.text3);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = Ui.dp(2);
        box.addView(v, vlp);
        TextView h = Ui.tv(host, hint, 10.5f, Ui.REG, C.text3);
        h.setLineSpacing(Ui.dpf(3), 1f);
        LinearLayout.LayoutParams hlp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp2.topMargin = Ui.dp(1);
        box.addView(h, hlp2);
        return box;
    }

    private static View bar(MainActivity host, int score, int color) {
        LinearLayout track = Ui.row(host);
        track.setBackground(Shapes.round(C.track, 2));
        int s = Math.max(0, Math.min(100, score));
        View fill = new View(host);
        fill.setBackground(Shapes.round(C.withAlpha(color, 0.85f), 2));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, s));
        track.addView(fill, flp);
        if (s < 100) {
            track.addView(new View(host), new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 100 - s));
        }
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(4));
        tlp.topMargin = Ui.dp(6);
        track.setLayoutParams(tlp);
        return track;
    }

    private static View weekCard(MainActivity host, HealthReport r) {
        GlassCard card = new GlassCard(host);
        card.radius(26);
        int p = Ui.dp(16);
        card.setPadding(p, p, p, p);

        if (r.chartValues != null && r.chartValues.length > 0 && maxOf(r.chartValues) > 0) {
            BarChart chart = new BarChart(host);
            chart.setData(r.chartValues, r.chartLabels, -1, C.accent);
            LinearLayout.LayoutParams chp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(66));
            card.addView(chart, chp);
        }

        card.addView(kv(host, "日均放电", Fmt.mah(r.avgDailyMah)));
        card.addView(kv(host, "最高一天", Fmt.mah(r.maxDailyMah)));
        card.addView(kv(host, "平均每天掉电", r.avgPctPerDay >= 0
                ? String.format(Locale.US, "%.1f %%", r.avgPctPerDay) + "（按有数据的天算）"
                : "--"));
        TextView foot = Ui.tv(host, "只统计放电时段；插着电的日子不参与「每天掉电」。", 10.5f, Ui.REG, C.text3);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = Ui.dp(6);
        card.addView(foot, flp);
        return card;
    }

    private static View chargeCard(MainActivity host, HealthReport r) {
        GlassCard card = new GlassCard(host);
        card.radius(26);
        int p = Ui.dp(16);
        card.setPadding(p, p, p, p);
        card.addView(kv(host, "充电次数", r.chargeCount + " 次"));
        card.addView(kv(host, "平均每次充入", r.avgChargeMah > 0 ? Fmt.mah(r.avgChargeMah) : "--"));
        card.addView(kv(host, "充到 95% 以上", r.fullCount + " 次"));
        card.addView(kv(host, "峰值温度", Double.isNaN(r.hottestTemp)
                ? "未记录"
                : String.format(Locale.US, "%.1f ℃", r.hottestTemp)));
        return card;
    }

    private static View adviceCard(MainActivity host, HealthReport r) {
        GlassCard card = new GlassCard(host);
        card.radius(26);
        int p = Ui.dp(16);
        card.setPadding(p, p, p, p);
        card.addView(bullet(host, "1", r.advice));
        if (r.advice2.length() > 0) card.addView(bullet(host, "2", r.advice2));
        return card;
    }

    private static View bullet(MainActivity host, String idx, String text) {
        LinearLayout row = Ui.row(host);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setPadding(0, Ui.dp(4), 0, Ui.dp(4));
        TextView n = Ui.tv(host, idx, 11, Ui.SEMI, C.accent);
        n.setGravity(Gravity.CENTER);
        n.setBackground(Shapes.round(C.withAlpha(C.accent, 0.12f), 9));
        row.addView(n, new LinearLayout.LayoutParams(Ui.dp(18), Ui.dp(18)));
        TextView t = Ui.tv(host, text, 12.5f, Ui.REG, C.text2);
        t.setLineSpacing(Ui.dpf(4), 1f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(10);
        row.addView(t, tlp);
        return row;
    }

    private static View howCard(MainActivity host) {
        GlassCard card = new GlassCard(host);
        card.radius(22);
        int p = Ui.dp(15);
        card.setPadding(p, p, p, p);
        TextView t = Ui.tv(host, "分数怎么来的", 12.5f, Ui.SEMI, C.text2);
        card.addView(t);
        TextView s = Ui.tv(host,
                "容量 40 分权重、循环 20、充电温度 20、深度放电 20；"
                        + "每项先按档位给分，再按权重加权平均。"
                        + "读不到的项目直接不计权重，也不补默认分 —— 所以「四项只有两项有数据」时，"
                        + "总分只代表这两项。容量是内核满充容量 ÷ 设计容量，循环次数读 cycle_count，"
                        + "温度与放电来自本机采样与充电记录，全部留在本机。"
                        + "深度放电按当天记录到的最低电量算（1.4.1 起），"
                        + "不再只看当天最后一帧 —— 白天放空、晚上充满也会被算进去。",
                11, Ui.REG, C.text3);
        s.setLineSpacing(Ui.dpf(4), 1f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(5);
        card.addView(s, slp);
        return card;
    }

    private static View errorCard(MainActivity host, String msg) {
        GlassCard card = new GlassCard(host);
        card.radius(24);
        int p = Ui.dp(16);
        card.setPadding(p, p, p, p);
        TextView t = Ui.tv(host, msg, 12, Ui.REG, C.text3);
        t.setLineSpacing(Ui.dpf(4), 1f);
        card.addView(t);
        return card;
    }

    // ---------------------------------------------------------------- 小工具

    private static String gradeLine(HealthReport r) {
        if (r.healthPct > 0) return "容量 " + Fmt.pct(r.healthPct) + " · 可信度 " + r.confText();
        if (r.cycles > 0) return "循环 " + r.cycles + " 次 · 可信度 " + r.confText();
        return "没读到容量与循环，按用电与充电习惯打分";
    }

    private static int scoreColor(int score) {
        if (score >= 85) return C.green;
        if (score >= 70) return C.accent;
        if (score >= 55) return C.orange;
        return C.red;
    }

    private static int gradeColor(int grade) {
        switch (grade) {
            case HealthReport.OK:
                return C.green;
            case HealthReport.WARN:
                return C.orange;
            default:
                return C.red;
        }
    }

    private static TextView kv(MainActivity host, String k, String v) {
        TextView t = Ui.tv(host, k + "　" + v, 12, Ui.REG, C.text2);
        t.setPadding(0, Ui.dp(5), 0, Ui.dp(5));
        t.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return t;
    }

    private static View divider(MainActivity host) {
        View v = new View(host);
        v.setBackgroundColor(C.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.topMargin = Ui.dp(8);
        v.setLayoutParams(lp);
        return v;
    }

    private static void section(MainActivity host, LinearLayout root, String title, String right) {
        LinearLayout r = Ui.row(host);
        r.addView(Ui.tv(host, title, 13.5f, Ui.SEMI, C.text2));
        r.addView(new View(host), Ui.lpw(1));
        if (right != null && right.length() > 0) {
            r.addView(Ui.tv(host, right, 11.5f, Ui.REG, C.text3));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(16);
        root.addView(r, lp);
    }

    private static LinearLayout.LayoutParams lp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(10);
        return lp;
    }

    private static float maxOf(float[] v) {
        float m = 0;
        for (float f : v) m = Math.max(m, f);
        return m;
    }
}
