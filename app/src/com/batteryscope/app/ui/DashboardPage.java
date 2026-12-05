package com.batteryscope.app.ui;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batteryscope.app.C;
import com.batteryscope.app.Fmt;
import com.batteryscope.app.Ui;
import com.batteryscope.app.core.Shell;
import com.batteryscope.app.data.Repo;
import com.batteryscope.app.data.Snap;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public class DashboardPage extends Page {

    private RingGauge ring;
    private TextView tvState, tvRemain;
    private TextView tvPower, tvVolt, tvTemp, tvCur;
    private TextView tvMah, tvPct, tvRate, emptyHint;
    private TextView tvScrn, tvIdle, tvCpu;
    private BarChart mini;
    private LinearLayout rankBox;
    private LinearLayout sourceBox;

    private long lastAgg = 0;
    private int lastLevel = -1;

    public DashboardPage(MainActivity h) {
        super(h);
    }

    @Override
    public void build() {
        header("电量检测", "实时功耗 · 损耗溯源 · 全厂商适配");

        // ---------------- 主卡：环形电量 + 三项实时指标
        GlassCard hero = card(30, 18);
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

        // ---------------- 今日损耗
        section("今日损耗", LocalDate.now().toString().substring(5));
        GlassCard today = card(26, 18);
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
        add(today, 0);

        // ---------------- 耗电排行预览
        section("耗电排行", "查看全部 ›");
        final GlassCard rank = card(26, 16);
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

    private TextView valueText(float sp) {
        TextView t = Ui.tv(ctx, "--", sp, Ui.SEMI, C.text);
        t.setLetterSpacing(-0.02f);
        return t;
    }

    private LinearLayout metric(String label, TextView val) {
        LinearLayout r = Ui.row(ctx);
        r.setPadding(0, Ui.dp(6), 0, Ui.dp(6));
        TextView l = Ui.tv(ctx, label, 12, Ui.REG, C.text3);
        r.addView(l);
        View f = new View(ctx);
        r.addView(f, Ui.lpw(1));
        val.setGravity(Gravity.END);
        r.addView(val);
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

    // ------------------------------------------------------------- 刷新

    @Override
    public void onTick() {
        refreshLive(false);
        long now = System.currentTimeMillis();
        if (now - lastAgg > 15000L) refreshAgg();
    }

    @Override
    public void onShow() {
        refreshLive(true);
        refreshAgg();
    }

    private void refreshLive(boolean force) {
        Snap s = reader.read(false);
        int lv = (int) Math.round(s.levelPct());
        String state;
        if (s.charging) state = s.status == android.os.BatteryManager.BATTERY_STATUS_FULL ? "已充满" : "充电中";
        else state = "放电中";
        String remain = eta(s);
        ring.setData(lv, s.charging, state, remain);
        tvState.setText(state);
        tvState.setTextColor(s.charging ? C.green : C.accent);
        tvState.setBackground(Shapes.round(C.withAlpha(s.charging ? C.green : C.accent,
                C.dark ? 0.24f : 0.11f), 13));
        tvRemain.setText(Shell.active()
                ? "数据源：" + (Shell.mode() == Shell.Mode.ROOT ? "Root" : "Shizuku")
                : "数据源：系统电池服务");

        tvPower.setText(Fmt.power(s.watt()));
        tvVolt.setText(Fmt.volt(s.voltMv));
        tvTemp.setText(Fmt.temp(s.tempTenth));
        lastLevel = lv;
    }

    private String eta(Snap s) {
        if (s.status == android.os.BatteryManager.BATTERY_STATUS_FULL) return "";
        if (s.ccUah <= 0 || s.curUa == 0) return "剩余时间 --";
        double iua = Math.abs(s.curUa);
        if (s.charging) {
            double fullUah = s.fullUah > 0 ? s.fullUah : (s.ccUah > 0 ? s.ccUah : 0);
            double rest = Math.max(0, fullUah - s.ccUah);
            if (iua < 1000) return "";
            return "预计 " + Fmt.dur((long) (rest / iua * 3600_000L)) + " 充满";
        }
        return "预计可用 " + Fmt.dur((long) (s.ccUah / iua * 3600_000L));
    }

    private void refreshAgg() {
        lastAgg = System.currentTimeMillis();
        Repo.DayBar today = repo.dayBar(LocalDate.now());
        tvMah.setText(Fmt.mah(today.mah));

        double pct = 0;
        if (today.pctStart > 0 && today.pctStart >= today.pctEnd) {
            pct = today.pctStart - today.pctEnd;
        } else {
            pct = today.mah / 40.0;
        }
        tvPct.setText("≈ " + Fmt.pct(pct) + " 电量 · 采样 " + today.samples + " 次");

        long spanMs = Math.max(1, System.currentTimeMillis() - (today.start + 60_000L));
        double hours = spanMs / 3600_000.0;
        double ratePct = today.mah / 40.0 / Math.max(0.2, hours);
        tvRate.setText(String.format(java.util.Locale.US, "%.1f %%/h", ratePct));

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

        buildRankPreview();
        buildSource();
    }

    private String cellText(Map<String, Double> comps, String key) {
        Double v = comps.get(key);
        if (v == null || v <= 0) return "--";
        return Fmt.mah(v);
    }

    private void buildRankPreview() {
        clear(rankBox);
        List<Repo.AppDrain> list = repo.appDrains(1, 3);
        if (list.isEmpty()) {
            TextView t = Ui.tv(ctx, Shell.active()
                    ? "正在采集应用耗电，每 10 分钟差分一次，放电后自动生成排行"
                    : "尚未激活：只能统计总量，激活后可归因到具体应用", 12.5f, Ui.REG, C.text3);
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
            iv.setImageBitmap(IconLoader.icon(ctx, d.pkg, Ui.dp(30)));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(30), Ui.dp(30));
            ilp.leftMargin = Ui.dp(6);
            r.addView(iv, ilp);

            LinearLayout mid = Ui.column(ctx);
            mid.setPadding(Ui.dp(10), 0, Ui.dp(10), 0);
            TextView name = Ui.tv(ctx, IconLoader.label(ctx, d.pkg), 13.5f, Ui.SEMI, C.text);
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
                + "把当天损耗归因到具体应用。未激活时只统计总量与实时功耗。", 12, Ui.REG, C.text2);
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
