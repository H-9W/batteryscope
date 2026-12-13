package com.batteryscope.app.ui;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batteryscope.app.C;
import com.batteryscope.app.Fmt;
import com.batteryscope.app.Prefs;
import com.batteryscope.app.Ui;
import com.batteryscope.app.core.LiveStream;
import com.batteryscope.app.core.Shell;
import com.batteryscope.app.data.BatteryReader;
import com.batteryscope.app.data.Estimate;
import com.batteryscope.app.data.HealthReport;
import com.batteryscope.app.data.PowerVerify;
import com.batteryscope.app.data.Repo;
import com.batteryscope.app.data.Snap;
import com.batteryscope.app.engine.EngineHub;
import com.batteryscope.app.engine.Fusion;
import com.batteryscope.app.engine.Meter;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public class DashboardPage extends Page {

    private RingGauge ring;
    private TextView tvState, tvRemain;
    private String tvStateSignature = "";
    private TextView tvPower, tvVolt, tvTemp, tvCur;
    private TextView tvMah, tvPct, tvRate, emptyHint, tvCompare;
    private TextView tvScrn, tvIdle, tvCpu, tvDayEta;
    /** 1.4 电池体检入口卡的摘要（后台算，算完再填，首屏不等它） */
    private TextView tvHealthEntry;
    /** 体检摘要上次发起 / 上次真正填上内容的时间，用来去抖和防旧结果覆盖新结果 */
    private long lastHealthAt;
    private long lastShownHealthAt;
    private BarChart mini;
    private LinearLayout rankBox;
    private LinearLayout sourceBox;

    // 多核验证卡
    private GlassCard verifyCard;
    private TextView verifyStatus, verifyConsensus, verifyConfidence, verifyPairs, verifyNote;
    private final TextView[] verifyValue = new TextView[PowerVerify.N];
    private final TextView[] verifyDev = new TextView[PowerVerify.N];
    private final TextView[] verifyTag = new TextView[PowerVerify.N];
    private long lastVerifyAt = 0;
    private PowerVerify.Result lastVerify;

    // 1.3：双引擎（自研 + 第三方）
    private GlassCard dualCard;
    private TextView dualPill, dualPower, dualConsistency, dualSelfVal, dualThirdVal, dualSelfTag, dualThirdTag, dualNote;
    private Fusion.Dual dual;
    private long dualAt = 0;

    private long lastAgg = 0;
    private int lastLevel = -1;

    // ---------------- 1.3.2：近一分钟功率窗口（首页第二张卡）
    private static final int WIN_N = 260;              // 5 Hz × 60 s 留点余量
    private static final long WIN_MS = 60000L;
    private final long[] winTs = new long[WIN_N];
    private final int[] winMw = new int[WIN_N];
    private int winAt = 0;
    private boolean winFull = false;
    private TextView winAvg, winMax, winMin, winNote, winNow;
    private String winSignature = "";

    public DashboardPage(MainActivity h) {
        super(h);
    }

    @Override
    public void build() {
        header("电量检测", "实时功耗 · 损耗溯源 · 全厂商适配");

        // ---------------- 主卡：环形电量 + 三项实时指标
        GlassCard hero = card(30, 18);
        hero.blur(false);
        hero.strong(true);
        LinearLayout hr = Ui.row(ctx);
        hr.setGravity(Gravity.CENTER_VERTICAL);
        ring = new RingGauge(ctx);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(Ui.dp(158), Ui.dp(158));
        hr.addView(ring, rlp);

        LinearLayout meter = Ui.column(ctx);
        meter.setPadding(Ui.dp(14), 0, 0, 0);
        tvPower = valueText(21);
        tvVolt = valueText(21);
        tvTemp = valueText(21);
        tvCur = valueText(21);
        meter.addView(metric("功率", tvPower));
        meter.addView(metric("电压", tvVolt));
        meter.addView(metric("温度", tvTemp));
        hr.addView(meter, Ui.lpw(1f));
        hero.addView(hr);

        LinearLayout st = Ui.row(ctx);
        st.setPadding(0, Ui.dp(12), 0, 0);
        tvState = pillText("等待数据");
        st.addView(tvState);
        View sp = new View(ctx);
        st.addView(sp, Ui.lpw(1));
        tvRemain = Ui.tv(ctx, "--", 11.5f, Ui.REG, C.text3);
        st.addView(tvRemain);
        hero.addView(st);
        add(hero, 0);
        buildWindowCard();
        buildDualCard();
        buildVerifyCard();

        // ---------------- 今日损耗
        section("今日损耗", LocalDate.now().toString().substring(5));
        GlassCard today = card(26, 18);
        today.blur(false);
        LinearLayout tr = Ui.row(ctx);
        LinearLayout left = Ui.column(ctx);
        tvMah = Ui.value(ctx, "0 mAh", 34);
        left.addView(tvMah);
        tvPct = Ui.tv(ctx, "≈ 0% 电量", 12.5f, Ui.REG, C.text2);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pl.topMargin = Ui.dp(3);
        left.addView(tvPct, pl);
        tr.addView(left, Ui.lpw(1));

        LinearLayout right = Ui.column(ctx);
        right.setGravity(Gravity.END);
        tvRate = Ui.tv(ctx, "0.0 %/h", 17, Ui.SEMI, C.accent);
        tvRate.setGravity(Gravity.END);
        right.addView(tvRate);
        TextView rl = Ui.tv(ctx, "损耗速率", 11.5f, Ui.REG, C.text3);
        rl.setGravity(Gravity.END);
        right.addView(rl);
        tr.addView(right);
        today.addView(tr);

        mini = new BarChart(ctx);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(62));
        mlp.topMargin = Ui.dp(10);
        today.addView(mini, mlp);

        emptyHint = Ui.tv(ctx, "正在持续采样，放电后自动累计损耗", 11.5f, Ui.REG, C.text3);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.topMargin = Ui.dp(2);
        today.addView(emptyHint, elp);

        LinearLayout comp = Ui.row(ctx);
        comp.setPadding(0, Ui.dp(10), 0, 0);
        tvScrn = compCell(comp, "屏幕");
        tvCpu = compCell(comp, "处理器");
        tvIdle = compCell(comp, "待机");
        today.addView(comp);

        // 1.1.3：和昨天比一比，否则"今天 0.00 mAh"看不出是省电还是没数据
        tvCompare = Ui.tv(ctx, "较昨日 --", 11, Ui.REG, C.text3);
        LinearLayout.LayoutParams cmpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cmpLp.topMargin = Ui.dp(9);
        today.addView(tvCompare, cmpLp);

        // 1.3.3：按今天自己的速率，把「剩下的电还能撑多久」算给用户看
        tvDayEta = Ui.tv(ctx, "按今日速率推算：--", 11.5f, Ui.REG, C.text2);
        LinearLayout.LayoutParams etaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        etaLp.topMargin = Ui.dp(4);
        today.addView(tvDayEta, etaLp);

        today.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                lossDetail();
            }
        });
        add(today, 0);

        // ---------------- 电池体检（1.4）：从「现在多少瓦」延伸到「这块电池还能怎么用」
        section("电池体检", "四项打分 ›");
        GlassCard health = card(26, 16);
        health.blur(false);
        LinearLayout hrow = Ui.row(ctx);
        LinearLayout hcol = Ui.column(ctx);
        hcol.addView(Ui.tv(ctx, "容量 · 循环 · 充电温度 · 深度放电", 13, Ui.SEMI, C.text));
        tvHealthEntry = Ui.tv(ctx, "正在读本机电池档案…", 11.5f, Ui.REG, C.text3);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = Ui.dp(3);
        hcol.addView(tvHealthEntry, hlp);
        hrow.addView(hcol, Ui.lpw(1));
        hrow.addView(Ui.tv(ctx, "›", 18, Ui.SEMI, C.text3));
        health.addView(hrow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        health.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HealthSheet.open(host);
            }
        });
        add(health, 0);
        loadHealthEntry();

        // ---------------- 耗电排行预览
        section("耗电排行", "查看全部 ›");
        final GlassCard rank = card(26, 16);
        rank.blur(false);
        rankBox = Ui.column(ctx);
        rank.addView(rankBox);
        rank.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.switchTo(1);
            }
        });
        add(rank, 0);

        // ---------------- 激活提示
        sourceBox = Ui.column(ctx);
        sourceBox.setOrientation(LinearLayout.VERTICAL);
        sourceBox.addView(Ui.spacer(ctx, 8));
        col.addView(sourceBox);

        refreshLive(true);
        refreshAgg();
    }

    // ------------------------------------------------------------ 近一分钟功率窗口（1.3.2）

    private void buildWindowCard() {
        section("近一分钟", "5 Hz 功率窗口");
        GlassCard wc = card(26, 16);
        wc.blur(false);

        LinearLayout row = Ui.row(ctx);
        winAvg = windowCell(row, "平均");
        winMax = windowCell(row, "峰值");
        winMin = windowCell(row, "谷值");
        wc.addView(row);

        winNow = Ui.tv(ctx, "正在攒样本…", 11.5f, Ui.REG, C.text3);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = Ui.dp(9);
        wc.addView(winNow, nlp);

        winNote = Ui.tv(ctx, "这里的三个数只统计最近 60 秒、且只算有效读数；"
                + "充放电状态切换时会重新开始算，不与「今日损耗」混在一起。", 11, Ui.REG, C.text3);
        winNote.setLineSpacing(Ui.dpf(4), 1f);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.topMargin = Ui.dp(6);
        wc.addView(winNote, wlp);
        add(wc, 10);
    }

    private TextView windowCell(LinearLayout box, String label) {
        LinearLayout c = Ui.column(ctx);
        TextView v = Ui.tv(ctx, "--", 17, Ui.SEMI, C.text);
        v.setLetterSpacing(-0.02f);
        v.setSingleLine(true);
        c.addView(v);
        TextView l = Ui.tv(ctx, label, 11, Ui.REG, C.text3);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(2);
        c.addView(l, lp);
        box.addView(c, Ui.lpw(1));
        return v;
    }

    /** 每帧把当前采纳功率塞进 60 秒窗口；<=0 的坏帧不记，避免把均值拉低 */
    private void pushWindow(int mw) {
        if (mw <= 0) return;
        winTs[winAt] = System.currentTimeMillis();
        winMw[winAt] = mw;
        winAt = (winAt + 1) % WIN_N;
        if (winAt == 0) winFull = true;
        refreshWindow();
    }

    private void refreshWindow() {
        long now = System.currentTimeMillis();
        int n = 0, sum = 0, max = 0, min = Integer.MAX_VALUE;
        int total = winFull ? WIN_N : winAt;
        for (int k = 0; k < total; k++) {
            if (now - winTs[k] > WIN_MS) continue;   // 只统计最近 60 秒
            int v = winMw[k];
            if (v <= 0) continue;
            n++;
            sum += v;
            if (v > max) max = v;
            if (v < min) min = v;
        }
        String avgS = n == 0 ? "--" : Fmt.power((sum / (double) n) / 1000.0);
        String maxS = n == 0 ? "--" : Fmt.power(max / 1000.0);
        String minS = n == 0 ? "--" : Fmt.power(min / 1000.0);
        String nowS = n == 0 ? "正在攒样本…"
                : "当前 " + Fmt.power(winMw[(winAt + WIN_N - 1) % WIN_N] / 1000.0)
                + " · 近 60 秒 " + n + " 个有效读数";
        String sig = avgS + "|" + maxS + "|" + minS + "|" + nowS;
        if (sig.equals(winSignature)) return;         // 数值没变就别再排一次布局
        winSignature = sig;
        set(winAvg, avgS);
        set(winMax, maxS);
        set(winMin, minS);
        set(winNow, nowS);
    }

    /** 文本没变就不 setText —— 5 Hz 刷新下大部分帧的读数是重复的，跳过能省掉整轮 layout */
    private void set(TextView t, String s) {
        if (t == null || s == null) return;
        CharSequence cur = t.getText();
        if (cur != null && cur.toString().equals(s)) return;
        t.setText(s);
    }

    private TextView valueText(float sp) {
        TextView t = Ui.tv(ctx, "--", sp, Ui.SEMI, C.text);
        t.setLetterSpacing(-0.02f);
        // 1.2.5：窄屏（424dp 级）上「≈999 mW」会把最后一位挤出卡片被裁掉，
        // 改成单行 + 自动缩字，宁可小一号也要完整显示单位。
        t.setSingleLine(true);
        t.setAutoSizeTextTypeUniformWithConfiguration(13, (int) sp, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        return t;
    }

    private LinearLayout metric(String label, TextView val) {
        LinearLayout r = Ui.row(ctx);
        r.setPadding(0, Ui.dp(6), 0, Ui.dp(6));
        TextView l = Ui.tv(ctx, label, 12, Ui.REG, C.text3);
        l.setPadding(0, 0, Ui.dp(12), 0);
        r.addView(l);
        View f = new View(ctx);
        r.addView(f, new LinearLayout.LayoutParams(Ui.dp(8), 1));
        val.setGravity(Gravity.END);
        // 数值拿走剩余宽度（右对齐），这样自动缩字才有边界可比
        r.addView(val, Ui.lpw(1f));
        return r;
    }

    private TextView pillText(String s) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(11.5f);
        t.setTypeface(Ui.SEMI);
        t.setTextColor(C.accent);
        t.setPadding(Ui.dp(10), Ui.dp(5), Ui.dp(10), Ui.dp(5));
        t.setBackground(Shapes.round(C.withAlpha(C.accent, C.dark ? 0.24f : 0.11f), 13));
        return t;
    }

    private TextView compCell(LinearLayout box, String label) {
        LinearLayout c = Ui.column(ctx);
        TextView v = Ui.tv(ctx, "--", 14, Ui.SEMI, C.text);
        TextView l = Ui.tv(ctx, label, 11, Ui.REG, C.text3);
        c.addView(v);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(1);
        c.addView(l, lp);
        box.addView(c, Ui.lpw(1));
        return v;
    }

    // ------------------------------------------------------------- 双引擎检测（1.3）

    private void buildDualCard() {
        dualCard = card(26, 16);
        dualCard.blur(false);
        dualCard.strong(true);

        LinearLayout hr = Ui.row(ctx);
        hr.addView(Ui.tv(ctx, "双引擎检测", 14, Ui.SEMI, C.text));
        hr.addView(new View(ctx), Ui.lpw(1));
        dualPill = Ui.tv(ctx, "待采样", 10.5f, Ui.SEMI, C.text3);
        dualPill.setPadding(Ui.dp(9), Ui.dp(4), Ui.dp(9), Ui.dp(4));
        dualPill.setBackground(Shapes.round(C.withAlpha(C.text3, 0.12f), 11));
        hr.addView(dualPill);
        dualCard.addView(hr);

        LinearLayout mr = Ui.row(ctx);
        LinearLayout mc = Ui.column(ctx);
        LinearLayout lab = Ui.row(ctx);
        lab.addView(Ui.tv(ctx, "交叉采纳功率", 11, Ui.REG, C.text3));
        lab.addView(new View(ctx), Ui.lpw(1));
        mc.addView(lab);
        dualPower = Ui.value(ctx, "--", 23);
        mc.addView(dualPower);
        mr.addView(mc, Ui.lpw(1));
        dualConsistency = Ui.tv(ctx, "一致性 --", 11.5f, Ui.REG, C.text3);
        dualConsistency.setGravity(Gravity.END);
        mr.addView(dualConsistency);
        LinearLayout.LayoutParams mrlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mrlp.topMargin = Ui.dp(9);
        dualCard.addView(mr, mrlp);

        dualCard.addView(divider());

        int[] dots = {C.accent, C.green};
        String[] names = {"自研引擎", "第三方引擎"};
        TextView[] vals = new TextView[2];
        TextView[] tags = new TextView[2];
        for (int i = 0; i < 2; i++) {
            LinearLayout r = Ui.row(ctx);
            r.setPadding(0, Ui.dp(7), 0, Ui.dp(7));
            View dot = new View(ctx);
            dot.setBackground(Shapes.round(dots[i], 3));
            r.addView(dot, new LinearLayout.LayoutParams(Ui.dp(7), Ui.dp(7)));
            TextView nm = Ui.tv(ctx, names[i], 12, Ui.SEMI, C.text2);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.leftMargin = Ui.dp(7);
            r.addView(nm, nlp);
            tags[i] = Ui.tv(ctx, i == 0 ? "瞬时" : "积分", 9.5f, Ui.REG, C.text3);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.leftMargin = Ui.dp(6);
            r.addView(tags[i], tlp);
            r.addView(new View(ctx), Ui.lpw(1));
            vals[i] = Ui.tv(ctx, "--", 13, Ui.SEMI, C.text);
            vals[i].setGravity(Gravity.END);
            r.addView(vals[i]);
            dualCard.addView(r);
        }
        dualSelfVal = vals[0];
        dualThirdVal = vals[1];
        dualSelfTag = tags[0];
        dualThirdTag = tags[1];

        dualNote = Ui.tv(ctx, "两套独立实现同时测量：自研看瞬时电流，第三方只看电荷净流量",
                10.5f, Ui.REG, C.text3);
        dualNote.setLineSpacing(Ui.dpf(3), 1f);
        LinearLayout.LayoutParams nlp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp2.topMargin = Ui.dp(7);
        dualCard.addView(dualNote, nlp2);

        TextView more = Ui.tv(ctx, "两套引擎怎么互相验证 ›", 11, Ui.SEMI, C.accent);
        more.setGravity(Gravity.END);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = Ui.dp(8);
        dualCard.addView(more, mlp);
        dualCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dualDetail();
            }
        });
        add(dualCard, 10);
    }

    private void refreshDual(Snap s) {
        if (dualCard == null) return;
        dualCard.setVisibility(Prefs.dualEngine() ? View.VISIBLE : View.GONE);
        Fusion.Dual d = EngineHub.dual(ctx, s);
        dual = d;
        dualAt = System.currentTimeMillis();
        if (d == null) return;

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
        dualPill.setText(d.title);
        dualPill.setTextColor(color);
        dualPill.setBackground(Shapes.round(C.withAlpha(color, C.dark ? 0.20f : 0.12f), 11));

        dualPower.setText(d.hasPower() ? (d.finalVoltEst || d.finalCurEst ? "≈" : "")
                + Fmt.power(d.watt()) : "--");
        if (!Prefs.dualEngine()) {
            dualConsistency.setText("双引擎已关闭");
            dualConsistency.setTextColor(C.text3);
        } else if (d.verdict == Fusion.AGREE || d.verdict == Fusion.MINOR || d.verdict == Fusion.CLASH) {
            dualConsistency.setText("Δ" + d.powerDeltaPct + "% · 评分 " + d.score);
            dualConsistency.setTextColor(d.verdict == Fusion.AGREE ? C.green
                    : (d.verdict == Fusion.MINOR ? C.orange : C.red));
        } else {
            dualConsistency.setText("单源 · 未交叉验证");
            dualConsistency.setTextColor(C.orange);
        }

        Meter a = d.self;
        Meter b = d.third;
        dualSelfVal.setText(a != null && a.valid() ? (a.voltEst || a.curEst ? "≈" : "")
                + Fmt.power(a.watt()) : "--");
        dualThirdVal.setText(b != null && b.valid() ? (b.voltEst || b.curEst ? "≈" : "")
                + Fmt.power(b.watt()) : "--");
        dualSelfTag.setText(a != null && a.method.length() > 0 ? a.method : "瞬时");
        dualThirdTag.setText(b != null && b.method.length() > 0 ? b.method : "积分");
        dualNote.setText(d.detail);
    }

    private void dualDetail() {
        host.openSheet(new Sheet(host, "双引擎检测", "两套独立实现互相验证").body(new Sheet.Body() {
            @Override
            public void build(Sheet s) {
                final Fusion.Dual d = dual;
                GlassCard c = s.card(26, 16);
                LinearLayout top = Ui.row(ctx);
                top.addView(Ui.tv(ctx, d == null ? "待采样" : d.title, 15, Ui.SEMI, C.text));
                top.addView(new View(ctx), Ui.lpw(1));
                top.addView(s.pill(d == null ? "--" : "评分 " + d.score, C.accent));
                c.addView(top);

                TextView t = s.text(d == null
                        ? "这一秒还没有凑齐两套引擎的读数。"
                        : d.detail, 12, C.text2);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = Ui.dp(7);
                c.addView(t, lp);
                c.addView(s.divider());
                c.addView(s.infoRow("采纳功率", d != null && d.hasPower()
                        ? Fmt.power(d.watt()) : "--"));
                c.addView(s.infoRow("自研引擎", d != null && d.self != null && d.self.valid()
                        ? Fmt.power(d.self.watt()) : "--"));
                c.addView(s.infoRow("第三方引擎", d != null && d.third != null && d.third.valid()
                        ? Fmt.power(d.third.watt()) : "--"));
                c.addView(s.infoRow("功率差", d != null && d.powerDeltaPct >= 0
                        ? "Δ" + d.powerDeltaPct + "%" : "--"));
                s.add(c, 2);

                GlassCard p1 = s.card(24, 16);
                p1.addView(Ui.tv(ctx, "自研引擎", 13.5f, Ui.SEMI, C.accent));
                TextView a = s.text("测量：瞬时电流 × 端电压。5Hz 实时流，负载一变立刻跟得上。"
                        + "单位由「按两种单位各算一次功率、看哪个落在物理合理带」双向判定，"
                        + "并记住这台机器的习惯。短处是瞬时量天生带抖动、怕单帧坏读。",
                        12, C.text2);
                LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                alp.topMargin = Ui.dp(6);
                p1.addView(a, alp);
                s.add(p1, 10);

                GlassCard p2 = s.card(24, 16);
                p2.addView(Ui.tv(ctx, "第三方引擎", 13.5f, Ui.SEMI, C.green));
                TextView b = s.text("测量：电荷净流量。对系统电荷计数器做成对斜率的中位数回归，"
                        + "算出这段时间的平均电流，再乘电压 —— 和瞬时采样完全解耦，"
                        + "不受单帧毛刺、单位错位影响。短处是计数器一格 5 mAh 的机型要等窗口，"
                        + "充放电切换那一下会有台阶。",
                        12, C.text2);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.topMargin = Ui.dp(6);
                p2.addView(b, blp);
                s.add(p2, 10);

                TextView note = s.text("两套引擎的误差来源几乎不重叠：一边怕坏帧，一边怕窗口。"
                        + "差值 ≤15% 判为双源一致、取均值；15–40% 采纳自评更高的一路；"
                        + "超过 40% 明确标分歧，不会把两个数悄悄平均成一个好看的数。",
                        11.5f, C.text3);
                s.add(note, 12);
            }
        }));
    }

    // ------------------------------------------------------------- 多核验证

    private static final String[] VERIFY_NAMES = {"A 框架服务", "B 系统节点", "C 电荷积分", "D 短窗差分"};

    private void buildVerifyCard() {
        verifyCard = card(26, 16);
        verifyCard.blur(false);
        LinearLayout hr = Ui.row(ctx);
        hr.addView(Ui.tv(ctx, "四路通道交叉", 14, Ui.SEMI, C.text));
        hr.addView(new View(ctx), Ui.lpw(1));
        verifyStatus = Ui.tv(ctx, "采样中", 10.5f, Ui.SEMI, C.text3);
        verifyStatus.setPadding(Ui.dp(9), Ui.dp(4), Ui.dp(9), Ui.dp(4));
        verifyStatus.setBackground(Shapes.round(C.withAlpha(C.text3, 0.12f), 11));
        hr.addView(verifyStatus);
        verifyCard.addView(hr);

        LinearLayout cr = Ui.row(ctx);
        cr.setPadding(0, Ui.dp(11), 0, 0);
        LinearLayout cl = Ui.column(ctx);
        cl.addView(Ui.tv(ctx, "电池侧功率", 11, Ui.REG, C.text3));
        verifyConsensus = Ui.value(ctx, "--", 21);
        cl.addView(verifyConsensus);
        cr.addView(cl, Ui.lpw(1));
        verifyConfidence = Ui.tv(ctx, "一致性 --", 11.5f, Ui.REG, C.text3);
        verifyConfidence.setGravity(Gravity.END);
        cr.addView(verifyConfidence);
        verifyCard.addView(cr);

        int[] colors = {C.accent, C.accentAlt, C.green, C.mix(C.orange, C.accent, 0.3f)};
        for (int i = 0; i < PowerVerify.N; i++) {
            LinearLayout r = Ui.row(ctx);
            r.setPadding(0, Ui.dp(8), 0, 0);
            View dot = new View(ctx);
            dot.setBackground(Shapes.round(colors[i], 3));
            r.addView(dot, new LinearLayout.LayoutParams(Ui.dp(6), Ui.dp(6)));
            TextView nm = Ui.tv(ctx, VERIFY_NAMES[i], 11.5f, Ui.REG, C.text2);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.leftMargin = Ui.dp(7);
            r.addView(nm, nlp);
            verifyTag[i] = Ui.tv(ctx, "", 9.5f, Ui.REG, C.text3);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.leftMargin = Ui.dp(5);
            r.addView(verifyTag[i], tlp);
            r.addView(new View(ctx), Ui.lpw(1));
            verifyValue[i] = Ui.tv(ctx, "--", 12, Ui.SEMI, C.text);
            verifyValue[i].setGravity(Gravity.END);
            r.addView(verifyValue[i]);
            verifyDev[i] = Ui.tv(ctx, "--", 10.5f, Ui.REG, C.text3);
            verifyDev[i].setGravity(Gravity.END);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(46),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = Ui.dp(6);
            r.addView(verifyDev[i], dlp);
            verifyCard.addView(r);
        }

        verifyPairs = Ui.tv(ctx, "A↔B --   ·   A↔C --   ·   B↔C --", 10.5f, Ui.REG, C.text3);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = Ui.dp(10);
        verifyCard.addView(verifyPairs, plp);

        verifyNote = Ui.tv(ctx, "四路独立读数分别求综合值；偏差越小，当前功率越可信", 10.5f, Ui.REG, C.text3);
        LinearLayout.LayoutParams nlp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp2.topMargin = Ui.dp(4);
        verifyCard.addView(verifyNote, nlp2);

        TextView more = Ui.tv(ctx, "查看交叉矩阵 ›", 11, Ui.SEMI, C.accent);
        more.setGravity(Gravity.END);
        LinearLayout.LayoutParams mlp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp2.topMargin = Ui.dp(8);
        verifyCard.addView(more, mlp2);
        verifyCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                verifyDetail();
            }
        });

        add(verifyCard, 10);
    }

    private void refreshVerify(Snap s) {
        if (verifyCard == null) return;
        boolean on = Prefs.multiCore();
        int want = on ? View.VISIBLE : View.GONE;
        if (verifyCard.getVisibility() != want) verifyCard.setVisibility(want);
        if (!on) return;

        PowerVerify.Result r = PowerVerify.verify(s);
        lastVerify = r;
        lastVerifyAt = System.currentTimeMillis();
        int trusted = 0;
        for (int i = 0; i < PowerVerify.N; i++) {
            if (r.src[i] == PowerVerify.SRC_DIRECT || r.src[i] == PowerVerify.SRC_INTEG) trusted++;
        }
        int color;
        String label;
        if (r.warming) {
            color = C.text3;
            label = "校准中";
        } else if (trusted == 0) {
            color = C.text3;
            label = r.count > 0 ? "满电静止" : "等待读数";
        } else if (trusted == 1) {
            color = C.orange;
            label = "单路采样";
        } else {
            switch (r.level) {
                case PowerVerify.OK:
                    color = C.green;
                    // 1.2.5：不再只看"有几路"，而是看"有几对真的吻合"
                    label = r.agree >= 3 ? "多路吻合" : "双源一致";
                    break;
                case PowerVerify.WARN:
                    color = C.orange;
                    label = "轻微偏差";
                    break;
                case PowerVerify.BAD:
                    color = C.red;
                    label = "偏差偏大";
                    break;
                default:
                    color = C.text3;
                    label = "采样中";
            }
        }
        if (!label.equals(verifyStatus.getText().toString())) {
            verifyStatus.setText(label);
            verifyStatus.setTextColor(color);
            verifyStatus.setBackground(Shapes.round(C.withAlpha(color, C.dark ? 0.20f : 0.12f), 11));
        }
        verifyConsensus.setText(r.count > 0 ? Fmt.power(r.consensus / 1000.0) : "--");
        if (r.warming) {
            int sec = r.samples * 4;
            verifyConfidence.setText("已采集 " + sec + " 秒 / 24 秒");
            verifyConfidence.setTextColor(C.text3);
        } else if (trusted >= 2) {
            verifyConfidence.setText("一致 " + r.agree + " 对 · " + r.confidence + "%");
            verifyConfidence.setTextColor(r.level == PowerVerify.BAD ? C.orange : C.text3);
        } else {
            verifyConfidence.setText("单源 " + trusted + " / " + PowerVerify.N + " · 未交叉验证");
            verifyConfidence.setTextColor(C.orange);
        }

        for (int i = 0; i < PowerVerify.N; i++) {
            switch (r.src[i]) {
                case PowerVerify.SRC_DIRECT:
                    verifyTag[i].setText("直读");
                    break;
                case PowerVerify.SRC_INTEG:
                    verifyTag[i].setText(i == PowerVerify.A ? "积分"
                            : (r.win[i] > 0 ? (r.win[i] >= 60
                            ? Math.round(r.win[i] / 60f) + "分窗" : Math.round(r.win[i]) + "s窗") : "积分"));
                    break;
                case PowerVerify.SRC_IDLE:
                    verifyTag[i].setText("静止");
                    break;
                default:
                    verifyTag[i].setText("");
            }
            if (!Double.isNaN(r.mw[i])) {
                verifyValue[i].setText(Fmt.power(r.mw[i] / 1000.0));
                verifyValue[i].setTextColor(C.text);
                int d = r.dev[i];
                if (r.src[i] == PowerVerify.SRC_IDLE) {
                    verifyDev[i].setText("≈0");
                    verifyDev[i].setTextColor(C.text3);
                } else if (trusted < 2) {
                    verifyDev[i].setText("基准");
                    verifyDev[i].setTextColor(C.text3);
                } else {
                    verifyDev[i].setText(d >= 0 ? "Δ" + d + "%" : "--");
                    // C/D 是净值，和瞬时值不按同一把尺判罚，阈值放宽
                    int g = i >= 2 ? 60 : 15;
                    int o = i >= 2 ? 110 : 35;
                    verifyDev[i].setTextColor(d < 0 ? C.text3
                            : (d <= g ? C.green : (d <= o ? C.orange : C.red)));
                }
            } else {
                verifyValue[i].setText("--");
                verifyValue[i].setTextColor(C.text3);
                String why;
                // 1.2.5：Shizuku 通了但节点读不到时，说"需 Root"是错的，如实说明没取到
                String noNode = Shell.mode() == Shell.Mode.NONE ? "需 Root"
                        : (Shell.mode() == Shell.Mode.SHIZUKU ? "节点未取到" : "无读数");
                if (i == PowerVerify.B) {
                    why = noNode;
                } else if (i == PowerVerify.C) {
                    why = r.cReason == 4 ? "计数器跳变" : (r.cReason == 3 ? noNode : "累积中");
                } else if (i == PowerVerify.D) {
                    why = r.dReason == 3 ? "计数器跳变" : (r.dReason == 2 ? noNode : "累积中");
                } else {
                    why = "累积中";
                }
                verifyDev[i].setText(why);
                verifyDev[i].setTextColor(C.text3);
            }
        }

        verifyPairs.setText("A↔B " + pairText(r.pair[0])
                + "  ·  A↔C " + pairText(r.pair[1])
                + "  ·  A↔D " + pairText(r.pair[2])
                + "\nB↔C " + pairText(r.pair[3])
                + "  ·  B↔D " + pairText(r.pair[4])
                + "  ·  C↔D " + pairText(r.pair[5]));
        String note;
        if (r.warming) {
            note = "正在校准：已采集 " + (r.samples * 4) + " 秒（样本 " + r.samples
                    + " 帧），满 24 秒后自动开始四路交叉比对";
        } else if (trusted >= 2) {
            note = "A/B 为瞬时电流（45 秒均值），C 为长窗净值"
                    + (r.win[PowerVerify.C] > 0 ? "（" + Math.round(r.win[PowerVerify.C]) + " 秒）" : "")
                    + "，D 为短窗差分"
                    + (r.win[PowerVerify.D] > 0 ? "（" + Math.round(r.win[PowerVerify.D]) + " 秒）" : "")
                    + "；插 USB 涓流时瞬时值高于净值属正常";
            if (r.histSec > 0 && r.histSec < 45) {
                note = note + "；历史仅 " + r.histSec + " 秒，比满 45 秒时略低一档";
            }
        } else if (trusted == 1) {
            note = "正在累积样本：A 路积分与 C/D 路回归需要 20~90 秒窗口，随后自动开始交叉比对";
        } else if (r.count > 0) {
            note = "满电静止：电荷计数器无变化，0 mW 为真实读数";
        } else {
            note = "等待首帧读数；B 路需要 Root，A 路需要框架电流或电荷计数器";
        }
        verifyNote.setText(note);
    }

    /** 交叉矩阵二级页面：四路数值、窗口、抖动与 6 组两两偏差一次摊开 */
    private void verifyDetail() {
        final PowerVerify.Result r = lastVerify;
        host.openSheet(new Sheet(host, "多核验证", "四路独立通道 · 两两交叉比对")
                .body(new Sheet.Body() {
                    @Override
                    public void build(Sheet s) {
                        if (r == null) {
                            s.add(s.text("还没有读数，回到概览页等一两秒再打开。", 12, C.text3), 14);
                            return;
                        }
                        GlassCard hero = s.card(28, 18);
                        hero.strong(true);
                        hero.addView(Ui.tv(ctx, "电池侧功率（综合值）", 12, Ui.REG, C.text3));
                        LinearLayout vv = Ui.row(ctx);
                        vv.addView(Ui.value(ctx, r.count > 0 ? Fmt.power(r.consensus / 1000.0) : "--", 30),
                                Ui.lpw(1));
                        int pillColor = r.warming ? C.text3
                                : (r.level == PowerVerify.BAD ? C.orange
                                : (r.level == PowerVerify.OK ? C.green : C.text3));
                        String pillText = r.warming ? "校准中" : "一致性 " + r.confidence + "%";
                        vv.addView(s.pill(pillText, pillColor));
                        hero.addView(vv);
                        TextView sub = s.text("有效源 " + r.count + " / " + PowerVerify.N
                                + " · 最大跨度 " + Fmt.power(r.spread / 1000.0)
                                + "\n样本 " + r.samples + " 帧 · 历史覆盖 " + r.histSec + " 秒", 11.5f, C.text3);
                        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        slp.topMargin = Ui.dp(3);
                        hero.addView(sub, slp);

                        // 1.2.1：校准阶段给一条进度条，不再只写一句「不足 24 秒」
                        if (r.warming) {
                            int done = Math.min(6, Math.max(0, r.samples));
                            LinearLayout bar = Ui.row(ctx);
                            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(5));
                            blp.topMargin = Ui.dp(10);
                            bar.setBackground(Shapes.round(C.withAlpha(C.text3, 0.22f), 3));
                            View fill = new View(ctx);
                            fill.setBackground(Shapes.round(C.accent, 3));
                            bar.addView(fill, new LinearLayout.LayoutParams(0, Ui.dp(5),
                                    Math.max(0.02f, done / 6f)));
                            hero.addView(bar, blp);
                            if (done < 6) {
                                TextView cd = s.text("校准中 · 还差约 " + (24 - done * 4)
                                        + " 秒出结论（要连续 24 秒才够判断）", 10.5f, C.text3);
                                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.WRAP_CONTENT);
                                clp.topMargin = Ui.dp(6);
                                hero.addView(cd, clp);
                            } else {
                                TextView cd = s.text("样本够了，但历史覆盖还不足 45 秒：这一轮先看量级，"
                                        + "结论要等后台采样攒够", 10.5f, C.text3);
                                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.WRAP_CONTENT);
                                clp.topMargin = Ui.dp(6);
                                hero.addView(cd, clp);
                            }
                        }
                        s.add(hero, 2);

                        // 1.2.1：第一次进来的人不知道该看哪一行，这里给三句读法
                        GlassCard how = s.card(26, 16);
                        how.addView(Ui.tv(ctx, "这一页怎么读", 13.5f, Ui.SEMI, C.text));
                        how.addView(Ui.tv(ctx, "① 先看上面的综合值 —— 几路对得上，它就是结论", 11.5f,
                                Ui.REG, C.text2));
                        how.addView(Ui.tv(ctx, "② 再看四路读数，谁的抖动小、窗口长，就更可信", 11.5f,
                                Ui.REG, C.text2));
                        how.addView(Ui.tv(ctx, "③ 最后看两两偏差：绿色（≤15%）说明两路说的是同一件事", 11.5f,
                                Ui.REG, C.text2));
                        s.add(how, 8);

                        s.section("四路读数", "窗口 · 抖动 · 偏差");
                        GlassCard list = s.card(24, 16);
                        for (int i = 0; i < PowerVerify.N; i++) {
                            if (i > 0) list.addView(s.divider());
                            LinearLayout row = Ui.row(ctx);
                            row.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
                            View dot = new View(ctx);
                            dot.setBackground(Shapes.round(i == 0 ? C.accent
                                    : (i == 1 ? C.accentAlt : (i == 2 ? C.green : C.orange)), 4));
                            row.addView(dot, new LinearLayout.LayoutParams(Ui.dp(8), Ui.dp(8)));
                            LinearLayout mid = Ui.column(ctx);
                            mid.setPadding(Ui.dp(9), 0, 0, 0);
                            mid.addView(Ui.tv(ctx, VERIFY_NAMES[i], 12.5f, Ui.SEMI, C.text));
                            String detail;
                            if (srcName(r.src[i]).length() > 0) {
                                detail = srcName(r.src[i]);
                                if (r.win[i] > 0) detail += " · " + Math.round(r.win[i]) + "s 窗口";
                                if (r.sigma[i] > 0) detail += " · 抖动 ±" + Fmt.power(r.sigma[i] / 1000.0);
                            } else {
                                // 1.2.1：这一路为什么没有数，直接写出来，别只留一个「累积中」
                                if (i == PowerVerify.B) {
                                    detail = Shell.mode() == Shell.Mode.ROOT
                                            ? "读不到电池节点，换一次 Root 授权后再试"
                                            : "需要 Root 或 Shizuku 才能读电池节点";
                                } else if (i == PowerVerify.C) {
                                    detail = "窗口要 3–10 分钟，先把 A/B 看着，攒够自动出数";
                                } else if (i == PowerVerify.D) {
                                    detail = "窗口要 90 秒（至少 20 秒），正在攒样本";
                                } else {
                                    detail = "累积中";
                                }
                            }
                            mid.addView(Ui.tv(ctx, detail, 10.5f, Ui.REG, C.text3));
                            row.addView(mid, Ui.lpw(1));
                            TextView val = Ui.tv(ctx, Double.isNaN(r.mw[i]) ? "--"
                                    : Fmt.power(r.mw[i] / 1000.0), 12.5f, Ui.SEMI,
                                    Double.isNaN(r.mw[i]) ? C.text3 : C.text);
                            val.setGravity(Gravity.END);
                            row.addView(val);
                            list.addView(row);
                        }
                        s.add(list, 8);

                        s.section("两两偏差", "越小越可信");
                        GlassCard pairs = s.card(24, 16);
                        pairRow(pairs, "A 框架 ↔ B 节点", r.pair[0]);
                        pairRow(pairs, "A 框架 ↔ C 长窗", r.pair[1]);
                        pairRow(pairs, "A 框架 ↔ D 短窗", r.pair[2]);
                        pairRow(pairs, "B 节点 ↔ C 长窗", r.pair[3]);
                        pairRow(pairs, "B 节点 ↔ D 短窗", r.pair[4]);
                        pairRow(pairs, "C 长窗 ↔ D 短窗", r.pair[5]);
                        s.add(pairs, 8);

                        TextView note = s.text("瞬时（A/B）与净值（C/D）不是同一个物理量："
                                + "前者是「此刻流过的电流」，后者是「这段时间累计搬进去多少电荷」。"
                                + "充电末期是脉冲式涓流，瞬时值会明显高于净值，所以两类之间只看量级。"
                                + "C 与 D 用同一份计数器、不同窗口，两者不一致说明电荷曲线不平滑。",
                                11.5f, C.text3);
                        s.add(note, 12);

                        s.pairActions("A/B/C/D 是什么", new Runnable() {
                            @Override
                            public void run() {
                                s.close();
                                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                DataGuide.open(host);
                                            }
                                        }, 260);
                            }
                        }, "刷新一次", new Runnable() {
                            @Override
                            public void run() {
                                refreshLive(true);
                                s.close();
                            }
                        });
                    }
                }));
    }

    private String srcName(int src) {
        switch (src) {
            case PowerVerify.SRC_DIRECT:
                return "直读";
            case PowerVerify.SRC_INTEG:
                return "积分";
            case PowerVerify.SRC_IDLE:
                return "静止";
            default:
                return "";
        }
    }

    private void pairRow(LinearLayout box, String name, int pct) {
        LinearLayout r = Ui.row(host);
        r.setPadding(0, Ui.dp(6), 0, Ui.dp(6));
        r.addView(Ui.tv(host, name, 12, Ui.REG, C.text2));
        r.addView(new View(host), Ui.lpw(1));
        int color = pct < 0 ? C.text3 : (pct <= 15 ? C.green : (pct <= 35 ? C.orange : C.red));
        TextView v = Ui.tv(host, pct < 0 ? "--" : "Δ" + pct + "%", 12.5f, Ui.SEMI, color);
        v.setGravity(Gravity.END);
        r.addView(v);
        box.addView(r);
    }

    private String pairText(int pct) {
        return pct < 0 ? "--" : pct + "%";
    }

    // ------------------------------------------------------------- 刷新

    @Override
    public void onTick() {
        refreshLive(false);
        long now = System.currentTimeMillis();
        if (now - lastAgg > 15000L) refreshAgg();
    }

    @Override
    public void onShow() {
        liveStart();
        refreshLive(true);
        refreshAgg();
        // 1.4.1：体检摘要在建页时算一次就定住了，充完电回来还是旧分数。
        // 每次回到首页超过一分钟就重算一次，后台线程算，不卡切换。
        if (System.currentTimeMillis() - lastHealthAt > 60000L) loadHealthEntry();
    }

    @Override
    public void onHide() {
        liveEnd();
    }

    private boolean liveOn = false;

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

    private void refreshLive(boolean force) {
        // 优先用后台采样线程的快照，界面线程不做 su 读取，避免切页卡顿
        Snap s = BatteryReader.latest(9000L);
        if (s == null) s = reader.read(false);
        int lv = (int) Math.round(s.levelPct());
        boolean full = s.status == android.os.BatteryManager.BATTERY_STATUS_FULL && lv >= 99;
        String state;
        if (full) state = "已充满";
        else if (s.charging || s.plugged) state = "充电中";
        else state = "放电中";
        String remain = eta(s);
        ring.setData(lv, s.charging || s.plugged, state, remain);
        set(tvState, state);
        if (!state.equals(tvStateSignature)) {
            tvStateSignature = state;
            tvState.setTextColor(s.charging ? C.green : C.accent);
            tvState.setBackground(Shapes.round(C.withAlpha(s.charging ? C.green : C.accent,
                    C.dark ? 0.24f : 0.11f), 13));
        }
        set(tvRemain, Shell.active()
                ? "数据源：" + (Shell.mode() == Shell.Mode.ROOT ? "Root" : "Shizuku")
                : "数据源：常规模式" + ((s.voltEst || s.curEst) ? " · 含估算" : ""));

        // 1.3：先跑双引擎，主界面显示「交叉采纳」后的值，而不是单路自研结果
        refreshDual(s);
        Fusion.Dual d = dual;
        boolean hasDual = Prefs.dualEngine() && d != null && d.hasPower();
        int baseMw = hasDual ? d.finalPowerMw : s.powerMw;
        boolean est = hasDual ? (d.finalVoltEst || d.finalCurEst) : (s.voltEst || s.curEst);
        int baseVolt = hasDual && d.finalVoltMv > 0 ? d.finalVoltMv : s.voltMv;
        boolean voltEst = hasDual && d.finalVoltMv > 0 ? d.finalVoltEst : s.voltEst;

        if (baseMw == 0 && s.curUa == 0) {
            set(tvPower, "--");
        } else {
            set(tvPower, (est ? "≈" : "") + Fmt.power(baseMw / 1000.0));
        }
        set(tvVolt, (voltEst ? "≈" : "") + Fmt.volt(baseVolt));
        set(tvTemp, Fmt.temp(s.tempTenth));
        // 实时流在跑的时候用最近 3 秒均值，读数比 4 秒快照更贴近"此刻"。
        // 双引擎一致时与交叉采纳值再平均一次，既保留实时手感、又不脱离校验结果。
        float livePw = LiveStream.avgPowerMw(3000L);
        if (livePw > 0) {
            int shown = (int) livePw;
            if (hasDual && (d.verdict == Fusion.AGREE || d.verdict == Fusion.SELF_ONLY)) {
                shown = (int) Math.round((baseMw + livePw) / 2.0);
            }
            set(tvPower, Fmt.power(shown / 1000.0));
        }
        // 1.2.4：充电时整机功率不可能只有几十毫瓦，这种小值来自坏电流/坏单位，宁可显示 -- 也不报错数
        if (s.charging && baseMw < 50 && livePw < 50) set(tvPower, "--");
        long liveAt = LiveStream.lastTs();
        if (System.currentTimeMillis() - liveAt < 6000L) {
            int lv2 = LiveStream.lastVoltMv();
            int lt = LiveStream.lastTempTenth();
            if (lv2 > 0) set(tvVolt, Fmt.volt(lv2));
            if (lt > 0) set(tvTemp, Fmt.temp(lt));
        }
        // 1.3.2：把这一帧采纳的功率记进 60 秒窗口（坏帧不记）
        int winMw = livePw > 0 ? (int) livePw : baseMw;
        if (s.charging && winMw < 50) winMw = 0;
        pushWindow(winMw);
        lastLevel = lv;
        refreshVerify(s);
    }

    /** 紧凑时长：20h28m 这种写法比"20 小时 28 分"窄一半，才塞得进环形表盘 */
    private String shortDur(long ms) {
        if (ms <= 0) return "--";
        long min = Math.round(ms / 60000.0);
        if (min < 1) min = 1;
        if (min < 60) return min + "m";
        long h = min / 60;
        long m = min % 60;
        if (h >= 48) return (h / 24) + "天" + (h % 24) + "h";
        return m == 0 ? h + "h" : h + "h" + m + "m";
    }

    private String eta(Snap s) {
        // 1.3.4：口径统一搬到 Estimate，首页 / 通知栏 / 提醒三处不再各算各的
        int pct = s.scale > 0 ? Math.round(s.level * 100f / s.scale) : s.level;
        if (s.status == android.os.BatteryManager.BATTERY_STATUS_FULL || pct >= 100) return "";
        if (s.charging) {
            long ms = Estimate.chargeMs(s);
            return ms <= 0 ? "" : "≈" + shortDur(ms) + " 充满";
        }
        long ms = Estimate.dischargeMs(s);
        return ms <= 0 ? "可用时间 --" : "≈" + shortDur(ms) + " 可用";
    }

    private void refreshAgg() {
        lastAgg = System.currentTimeMillis();
        Repo.DayBar today = repo.dayBar(LocalDate.now());
        tvMah.setText(Fmt.mah(today.mah));

        // 百分比一律按「损耗量 ÷ 40 mAh」折算：起止电量差里混着充电回升，
        // 拿它当损耗会出现「0 mAh 却掉了 54%」的矛盾读数，所以只在明细页单独展示起止电量
        double pct = today.mah / 40.0;
        tvPct.setText("≈ " + Fmt.pct(pct) + " 电量（40 mAh ≈ 1%） · 采样 " + today.samples + " 次");

        long spanMs = Math.max(1, System.currentTimeMillis() - (today.start + 60_000L));
        double hours = spanMs / 3600_000.0;
        double ratePct = today.mah / 40.0 / Math.max(0.2, hours);
        tvRate.setText(String.format(java.util.Locale.US, "%.1f %%/h", ratePct));

        // 1.3.3：今日速率换算剩余可用时间；速率太小（刚开机/待机）就不硬算
        try {
            Snap now = BatteryReader.latest(9000L);
            int lv = now == null ? lastLevel : (int) Math.round(now.levelPct());
            if (ratePct >= 0.15 && lv > 0 && lv < 100) {
                long ms = (long) (lv / ratePct * 3600_000.0);
                set(tvDayEta, "按今日速率 " + String.format(java.util.Locale.US, "%.1f %%/h", ratePct)
                        + " 推算，剩余 " + lv + "% 约还能用 " + shortDur(ms) + "（估个大概）");
            } else {
                set(tvDayEta, "按今日速率推算：今日放电还太少，等攒够数据再算");
            }
        } catch (Throwable ignored) {
        }

        float[] bars = new float[24];
        for (int i = 0; i < 24; i++) bars[i] = (float) today.hours[i];
        String[] labels = new String[24];
        for (int i = 0; i < 24; i++) {
            labels[i] = (i % 6 == 0) ? String.valueOf(i) : "";
        }
        int hourNow = (int) Math.min(23,
                Math.max(0, (System.currentTimeMillis() - today.start) / 3600000L));
        mini.setData(bars, labels, Math.min(23, hourNow),
                C.mix(C.accent, C.accentAlt, 0.2f));
        emptyHint.setVisibility(today.mah <= 0.01 ? View.VISIBLE : View.GONE);
        if (today.mah <= 0.01) {
            Snap last = reader.read(false);
            emptyHint.setText(last != null && last.charging
                    ? "设备正在充电，系统不累计放电量；拔掉充电器后自动累计"
                    : "正在持续采样，放电后自动累计损耗");
        }

        Map<String, Double> comps = repo.compTotals(1);
        tvScrn.setText(cellText(comps, "scrn"));
        tvCpu.setText(cellText(comps, "cpu"));
        tvIdle.setText(cellText(comps, "idle"));

        // 与昨天同一时段对比：拿昨天的日汇总做基准，比"环比昨天整天"更接近体感
        Repo.DayBar y = repo.dayBar(LocalDate.now().minusDays(1));
        if (tvCompare != null) {
            if (today.mah <= 0.01 && y.mah <= 0.01) {
                tvCompare.setText("较昨日 --（两天都没有放电记录）");
                tvCompare.setTextColor(C.text3);
            } else if (y.mah <= 0.01) {
                tvCompare.setText("昨日无放电记录，暂无可比基准");
                tvCompare.setTextColor(C.text3);
            } else {
                double delta = (today.mah - y.mah) / y.mah * 100.0;
                String sign = delta > 0 ? "+" : "";
                tvCompare.setText("较昨日 " + sign + Math.round(delta) + "%"
                        + "（昨日 " + Fmt.mah(y.mah) + "）");
                tvCompare.setTextColor(Math.abs(delta) < 5 ? C.text3
                        : (delta > 0 ? C.orange : C.green));
            }
        }

        buildRankPreview();
        buildSource();
    }

    /** 今日损耗明细（二级页面）：24 小时柱、组件占比、与昨天/近 7 天对比 */
    void lossDetail() {
        final Repo.DayBar today = repo.dayBar(LocalDate.now());
        final Repo.DayBar y = repo.dayBar(LocalDate.now().minusDays(1));
        final List<Repo.DayBar> bars = repo.bars(7);
        final Map<String, Double> comps = repo.compTotals(1);
        host.openSheet(new Sheet(host, "今日损耗", LocalDate.now().toString().substring(5)
                + " · 点按可在二级页面看清每一小时").body(new Sheet.Body() {
            @Override
            public void build(Sheet s) {
                GlassCard hero = s.card(28, 18);
                hero.strong(true);
                hero.addView(Ui.tv(ctx, "今日累计", 12, Ui.REG, C.text3));
                hero.addView(Ui.value(ctx, Fmt.mah(today.mah), 30));
                TextView pct = s.text("≈ " + Fmt.pct(today.mah / 40.0) + " 电量 · 采样 "
                        + today.samples + " 次", 11.5f, C.text3);
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                plp.topMargin = Ui.dp(3);
                hero.addView(pct, plp);
                s.add(hero, 2);

                s.section("逐小时", "0–23 时");
                GlassCard chartCard = s.card(26, 16);
                BarChart chart = new BarChart(ctx);
                float[] hv = new float[24];
                String[] hl = new String[24];
                for (int i = 0; i < 24; i++) {
                    hv[i] = (float) today.hours[i];
                    hl[i] = (i % 3 == 0) ? String.valueOf(i) : "";
                }
                chart.setData(hv, hl, -1, C.accent);
                chartCard.addView(chart, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(170)));
                int peakHour = 0;
                for (int i = 1; i < 24; i++) {
                    if (today.hours[i] > today.hours[peakHour]) peakHour = i;
                }
                TextView peak = s.text(today.mah > 0
                        ? "峰值时段 " + peakHour + ":00–" + (peakHour + 1 > 23 ? 24 : peakHour + 1)
                        + ":00 · " + Fmt.mah(today.hours[peakHour])
                        : "今天还没有产生放电记录", 11.5f, C.text3);
                LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                klp.topMargin = Ui.dp(8);
                chartCard.addView(peak, klp);
                s.add(chartCard, 8);

                s.section("对比", null);
                GlassCard cmp = s.card(24, 16);
                cmp.addView(s.infoRow("昨日", Fmt.mah(y.mah)));
                double d7 = 0;
                for (Repo.DayBar b : bars) d7 += b.mah;
                cmp.addView(s.infoRow("近 7 天日均", Fmt.mah(d7 / Math.max(1, bars.size()))));
                cmp.addView(s.infoRow("今日速率", String.format(java.util.Locale.US, "%.1f %%/h",
                        today.mah / 40.0 / Math.max(0.2,
                                (System.currentTimeMillis() - (today.start + 60_000L)) / 3600000.0))));
                cmp.addView(s.infoRow("起止电量", Fmt.pct(today.pctStart) + " → " + Fmt.pct(today.pctEnd)));
                // 对账：24 根柱子加起来必须等于上面的今日累计，否则说明有样本落到了但没进小时桶
                double hSum = 0;
                for (int i = 0; i < 24; i++) hSum += today.hours[i];
                double gap = Math.abs(hSum - today.mah);
                TextView rec = s.text("小时合计 " + Fmt.mah(hSum) + " · 今日累计 " + Fmt.mah(today.mah)
                        + (gap <= 0.5 ? "  →  对得上" : "  →  差 " + Fmt.mah(gap) + "（可能刚好跨天）"),
                        11, gap <= 0.5 ? C.green : C.orange);
                LinearLayout.LayoutParams rclp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rclp.topMargin = Ui.dp(7);
                cmp.addView(rec, rclp);
                s.add(cmp, 8);

                s.section("组件占比", "今日");
                GlassCard comp = s.card(24, 16);
                if (comps.isEmpty()) {
                    comp.addView(s.text("尚未读取系统 batterystats（需要 Root 或 Shizuku）。"
                            + "常规模式下只统计总量与实时功耗。", 11.5f, C.text3));
                } else {
                    for (Map.Entry<String, Double> e : comps.entrySet()) {
                        comp.addView(s.infoRow(compLabel(e.getKey()), Fmt.mah(e.getValue())));
                    }
                }
                s.add(comp, 8);

                TextView note = s.text("这就电池自己的记账器掉了多少电，掉了多少记多少；充电的时候不掉电，所以不累计。"
                        + "一直插着电源的话，今日损耗会一直是 0，这是正常现象，不是没记录。"
                        + "下面每小时一根柱子，柱子的高度就是那一个小时用掉的电。", 11.5f, C.text3);
                s.add(note, 12);
            }
        }));
    }

    private static String compLabel(String key) {
        if (key == null) return "";
        switch (key) {
            case "scrn":
                return "屏幕";
            case "cpu":
                return "处理器";
            case "idle":
                return "待机";
            case "wifi":
                return "Wi-Fi";
            case "cell":
                return "移动数据";
            case "audio":
                return "音频";
            case "camera":
                return "相机";
            case "other":
            case "rest":
                return "其他";
            default:
                return "其他";
        }
    }

    private String cellText(Map<String, Double> comps, String key) {
        Double v = comps.get(key);
        if (v == null || v <= 0) return "--";
        return Fmt.mah(v);
    }

    /**
     * 体检摘要放后台算：要扫 7 天日汇总 + 30 天充电记录，
     * 放在首页 build 里会拖慢首屏；先显示「正在读…」，算完再填。
     */
    private void loadHealthEntry() {
        final long askedAt = System.currentTimeMillis();
        lastHealthAt = askedAt;
        new Thread(new Runnable() {
            @Override
            public void run() {
                String line;
                try {
                    line = HealthReport.run().entryLine();
                } catch (Throwable t) {
                    line = "体检数据读取失败，点开可以重试";
                }
                final String text = line;
                host.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        // 慢的那次别把新的覆盖回去
                        if (tvHealthEntry != null && askedAt >= lastShownHealthAt) {
                            lastShownHealthAt = askedAt;
                            tvHealthEntry.setText(text);
                        }
                    }
                });
            }
        }, "health-entry").start();
    }

    private void buildRankPreview() {        clear(rankBox);
        List<Repo.AppDrain> list = repo.appDrains(1, 3);
        if (list.isEmpty()) {
            TextView t = Ui.tv(ctx, Shell.active()
                    ? "正在采集应用耗电，每 10 分钟差分一次，放电后自动生成排行"
                    : "常规模式：只统计总量；启用 Root / Shizuku 后可归因到具体应用", 12.5f, Ui.REG, C.text3);
            t.setPadding(0, Ui.dp(8), 0, Ui.dp(4));
            rankBox.addView(t);
            return;
        }
        double max = 0;
        for (Repo.AppDrain d : list) max = Math.max(max, d.mah);
        int rank = 1;
        for (Repo.AppDrain d : list) {
            LinearLayout r = Ui.row(ctx);
            r.setPadding(0, Ui.dp(8), 0, Ui.dp(8));

            TextView idx = Ui.tv(ctx, String.valueOf(rank), 13, Ui.SEMI,
                    rank == 1 ? C.accent : C.text3);
            r.addView(idx, new LinearLayout.LayoutParams(Ui.dp(18),
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            android.widget.ImageView iv = new android.widget.ImageView(ctx);
            IconLoader.into(iv, d.uid, d.pkg, Ui.dp(30));
            iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(30), Ui.dp(30));
            ilp.leftMargin = Ui.dp(6);
            r.addView(iv, ilp);

            LinearLayout mid = Ui.column(ctx);
            mid.setPadding(Ui.dp(10), 0, Ui.dp(10), 0);
            TextView name = Ui.tv(ctx, IconLoader.label(ctx, d.uid, d.pkg), 13.5f, Ui.SEMI, C.text);
            name.setMaxLines(1);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            mid.addView(name);
            TextView sub = Ui.tv(ctx, Fmt.mah(d.mah), 11.5f, Ui.REG, C.text3);
            mid.addView(sub);
            r.addView(mid, Ui.lpw(1));

            TextView pct = Ui.tv(ctx, max > 0 ? Math.round(d.mah / max * 100) + "%" : "", 12.5f,
                    Ui.SEMI, C.text2);
            r.addView(pct);

            rankBox.addView(r);
            rank++;
        }
    }

    private void buildSource() {
        clear(sourceBox);
        if (Shell.active()) {
            TextView t = pill("通道：" + (Shell.mode() == Shell.Mode.ROOT ? "Root" : "Shizuku") + " · " + Shell.note(), C.green);
            LinearLayout wrap = Ui.row(ctx);
            wrap.setPadding(0, Ui.dp(12), 0, 0);
            wrap.addView(t);
            sourceBox.addView(wrap);
            return;
        }
        GlassCard c = card(24, 16);
        TextView title = Ui.tv(ctx, "激活后可读取应用级耗电", 14, Ui.SEMI, C.text);
        c.addView(title);
        TextView sub = Ui.tv(ctx, "通过 Root 或 Shizuku 读取系统 batterystats，"
                + "把当天损耗归因到具体应用。常规模式下只统计总量与实时功耗。", 12, Ui.REG, C.text2);
        sub.setLineSpacing(Ui.dpf(3), 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(6);
        c.addView(sub, lp);
        TextView btn = new TextView(ctx);
        btn.setText("前往设置激活");
        btn.setTextSize(12.5f);
        btn.setTypeface(Ui.SEMI);
        btn.setTextColor(0xFFFFFFFF);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(Ui.dp(14), Ui.dp(9), Ui.dp(14), Ui.dp(9));
        btn.setBackground(Shapes.gradient(C.accent, C.accentAlt, 18,
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT));
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.switchTo(3);
            }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(12);
        c.addView(btn, blp);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(10);
        sourceBox.addView(c, clp);
    }
}
