package com.batteryscope.app.ui;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batteryscope.app.C;
import com.batteryscope.app.Fmt;
import com.batteryscope.app.Ui;
import com.batteryscope.app.core.Shell;
import com.batteryscope.app.data.Repo;

import java.util.List;
import java.util.Map;

public class RankingPage extends Page {

    private static final String[] PERIODS = {"1 天", "7 天", "15 天", "30 天"};
    private static final int[] DAYS = {1, 7, 15, 30};
    private static final String[] DIRS = {"损耗最高", "损耗最少"};

    private Chips periodChips;
    private Chips dirChips;
    private LinearLayout body;

    private int days = 1;
    private boolean top = true;
    private long lastBuild = 0;
    private boolean dirty = true;

    public RankingPage(MainActivity h) {
        super(h);
    }

    @Override
    public void build() {
        header("耗电排行", "谁在吃掉你的电量");

        LinearLayout chipsRow = Ui.row(ctx);
        periodChips = new Chips(ctx);
        periodChips.setup(PERIODS, 0, new Chips.OnPick() {
            @Override
            public void onPick(int index) {
                days = DAYS[index];
                dirty = true;
                refresh();
            }
        });
        chipsRow.addView(periodChips, Ui.lpw(1));
        add(chipsRow, 2);

        LinearLayout dirRow = Ui.row(ctx);
        dirChips = new Chips(ctx);
        dirChips.setup(DIRS, 0, new Chips.OnPick() {
            @Override
            public void onPick(int index) {
                top = index == 0;
                dirty = true;
                refresh();
            }
        });
        dirRow.addView(dirChips, Ui.lpw(1));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(10);
        col.addView(dirRow, dlp);

        body = Ui.column(ctx);
        add(body, 0);
        refresh();
    }

    @Override
    public void onShow() {
        refresh();
    }

    @Override
    public void onTick() {
    }

    public void refresh() {
        if (body == null) return;
        long now = System.currentTimeMillis();
        if (!dirty && now - lastBuild < 15000L) return;
        dirty = false;
        lastBuild = now;
        clear(body);
        if (days < 1) days = 1;

        List<Repo.DayBar> bars = repo.bars(days);
        double total = repo.sumMah(bars);
        List<Repo.AppDrain> apps = top ? repo.appDrains(days, 10) : repo.appDrainsAsc(days, 10);
        Map<String, Double> comps = repo.compTotals(days);

        // ---------------- 汇总卡
        GlassCard sum = card(28, 18);
        sum.strong(true);
        LinearLayout head = Ui.row(ctx);
        LinearLayout left = Ui.column(ctx);
        left.addView(Ui.tv(ctx, "总损耗", 12, Ui.REG, C.text3));
        TextView tvTotal = Ui.value(ctx, Fmt.mah(total), 32);
        left.addView(tvTotal);
        head.addView(left, Ui.lpw(1));

        LinearLayout right = Ui.column(ctx);
        right.setGravity(Gravity.END);
        TextView daysTxt = Ui.tv(ctx, days == 1 ? "今日" : "近 " + days + " 天", 13, Ui.SEMI, C.text);
        daysTxt.setGravity(Gravity.END);
        right.addView(daysTxt);
        TextView avg = Ui.tv(ctx, "日均 " + Fmt.mah(total / days), 11.5f, Ui.REG, C.text3);
        avg.setGravity(Gravity.END);
        right.addView(avg);
        head.addView(right);
        sum.addView(head);

        // 组件占比条
        LinearLayout stack = Ui.row(ctx);
        stack.setBackground(Shapes.round(C.track, 6));
        stack.setClipToOutline(true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(8));
        slp.topMargin = Ui.dp(14);
        sum.addView(stack, slp);

        double scrn = nz(comps.get("scrn"));
        double cpu = nz(comps.get("cpu"));
        double idle = nz(comps.get("idle"));
        double net = nz(comps.get("wifi")) + nz(comps.get("cell"));
        double other = Math.max(0, total - scrn - cpu - idle - net);
        double base = Math.max(1, scrn + cpu + idle + net + other);
        segment(stack, scrn, base, C.accent);
        segment(stack, cpu, base, C.mix(C.accent, C.accentAlt, 0.6f));
        segment(stack, idle, base, C.green);
        segment(stack, net, base, C.orange);
        segment(stack, other, base, C.withAlpha(C.text3, 0.55f));

        LinearLayout legend = Ui.row(ctx);
        legend.setPadding(0, Ui.dp(10), 0, 0);
        legend.addView(legend("屏幕", scrn, C.accent), Ui.lpw(1));
        legend.addView(legend("处理器", cpu, C.mix(C.accent, C.accentAlt, 0.6f)), Ui.lpw(1));
        legend.addView(legend("待机", idle, C.green), Ui.lpw(1));
        legend.addView(legend("无线", net, C.orange), Ui.lpw(1));
        sum.addView(legend);
        bodyAdd(sum, 12);

        // ---------------- 冠军卡
        if (!apps.isEmpty()) {
            Repo.AppDrain first = apps.get(0);
            GlassCard champ = card(26, 16);
            LinearLayout row = Ui.row(ctx);

            ImageView iv = new ImageView(ctx);
            iv.setImageBitmap(IconLoader.icon(ctx, first.pkg, Ui.dp(46)));
            row.addView(iv, new LinearLayout.LayoutParams(Ui.dp(46), Ui.dp(46)));

            LinearLayout mid = Ui.column(ctx);
            mid.setPadding(Ui.dp(12), 0, 0, 0);
            TextView name = Ui.tv(ctx, IconLoader.label(ctx, first.pkg), 15, Ui.SEMI, C.text);
            name.setMaxLines(1);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            mid.addView(name);
            TextView tag = Ui.tv(ctx, top ? "损耗最高" : "损耗最少", 11.5f, Ui.REG, C.text3);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = Ui.dp(2);
            mid.addView(tag, tlp);
            row.addView(mid, Ui.lpw(1));

            LinearLayout rr = Ui.column(ctx);
            rr.setGravity(Gravity.END);
            TextView mah = Ui.tv(ctx, Fmt.mah(first.mah), 16, Ui.SEMI,
                    top ? C.orange : C.green);
            mah.setGravity(Gravity.END);
            rr.addView(mah);
            TextView share = Ui.tv(ctx, total > 0 ? Math.round(first.mah / total * 100) + "% 占比" : "",
                    11.5f, Ui.REG, C.text3);
            share.setGravity(Gravity.END);
            rr.addView(share);
            row.addView(rr);
            champ.addView(row);
            bodyAdd(champ, 10);
        }

        // ---------------- 列表
        GlassCard listCard = card(26, 16);
        if (apps.isEmpty()) {
            TextView t = Ui.tv(ctx, emptyHint(), 12.5f, Ui.REG, C.text3);
            t.setLineSpacing(Ui.dpf(4), 1f);
            t.setPadding(0, Ui.dp(6), 0, Ui.dp(6));
            listCard.addView(t);
        } else {
            double max = 0;
            for (Repo.AppDrain d : apps) max = Math.max(max, d.mah);
            int rank = 1;
            for (Repo.AppDrain d : apps) {
                listCard.addView(rankRow(rank++, d, max, total));
            }
        }
        bodyAdd(listCard, 10);

        TextView note = Ui.tv(ctx, "口径：应用损耗来自系统 batterystats 的估算电量差分；"
                + "总量来自电荷计数器差值（无该节点时按电流积分）。数据自安装/激活后开始累积。",
                11.5f, Ui.REG, C.text3);
        note.setLineSpacing(Ui.dpf(4), 1f);
        bodyAdd(note, 10);
    }

    private void bodyAdd(View v, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(topDp);
        body.addView(v, lp);
    }

    private void segment(LinearLayout stack, double v, double base, int color) {
        if (v <= 0) return;
        View s = new View(ctx);
        s.setBackgroundColor(C.withAlpha(color, 0.9f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT);
        lp.weight = (float) Math.max(0.001, v);
        stack.addView(s, lp);
    }

    private LinearLayout legend(String label, double v, int color) {
        LinearLayout c = Ui.column(ctx);
        LinearLayout r = Ui.row(ctx);
        View dot = new View(ctx);
        dot.setBackground(Shapes.round(color, 3));
        r.addView(dot, new LinearLayout.LayoutParams(Ui.dp(7), Ui.dp(7)));
        TextView l = Ui.tv(ctx, label, 11, Ui.REG, C.text3);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(5);
        r.addView(l, lp);
        c.addView(r);
        TextView val = Ui.tv(ctx, v > 0 ? Fmt.mah(v) : "--", 11.5f, Ui.SEMI, C.text2);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = Ui.dp(2);
        c.addView(val, vlp);
        return c;
    }

    private LinearLayout rankRow(int rank, Repo.AppDrain d, double max, double total) {
        LinearLayout wrap = Ui.row(ctx);
        wrap.setPadding(0, Ui.dp(9), 0, Ui.dp(9));

        TextView idx = Ui.tv(ctx, String.valueOf(rank), 13, Ui.SEMI,
                rank <= 3 ? C.accent : C.text3);
        wrap.addView(idx, new LinearLayout.LayoutParams(Ui.dp(20), ViewGroup.LayoutParams.WRAP_CONTENT));

        ImageView iv = new ImageView(ctx);
        iv.setImageBitmap(IconLoader.icon(ctx, d.pkg, Ui.dp(34)));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(34), Ui.dp(34));
        ilp.leftMargin = Ui.dp(4);
        wrap.addView(iv, ilp);

        LinearLayout mid = Ui.column(ctx);
        mid.setPadding(Ui.dp(11), 0, Ui.dp(8), 0);

        LinearLayout nameRow = Ui.row(ctx);
        TextView name = Ui.tv(ctx, IconLoader.label(ctx, d.pkg), 13.5f, Ui.SEMI, C.text);
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nameRow.addView(name, Ui.lpw(1));
        TextView mah = Ui.tv(ctx, Fmt.mah(d.mah), 12, Ui.SEMI,
                rank == 1 ? C.orange : C.text2);
        nameRow.addView(mah);
        mid.addView(nameRow);

        // 进度条
        LinearLayout bar = Ui.row(ctx);
        bar.setBackground(Shapes.round(C.track, 4));
        bar.setClipToOutline(true);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(5));
        blp.topMargin = Ui.dp(7);
        mid.addView(bar, blp);
        View fill = new View(ctx);
        fill.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{C.withAlpha(C.accent, 0.85f), C.accentAlt}));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT);
        flp.weight = (float) Math.max(0.01, max > 0 ? d.mah / max : 0);
        bar.addView(fill, flp);
        View rest = new View(ctx);
        bar.addView(rest, Ui.lpw(1));

        wrap.addView(mid, Ui.lpw(1));

        TextView pct = Ui.tv(ctx, total > 0 ? Math.round(d.mah / total * 100) + "%" : "",
                11.5f, Ui.REG, C.text3);
        pct.setGravity(Gravity.END);
        wrap.addView(pct);
        return wrap;
    }

    private String emptyHint() {
        if (!Shell.active()) {
            return "暂无应用耗电记录。\n激活 Root 或 Shizuku 后，每 10 分钟采集一次系统耗电归因，"
                    + "数据随使用时间累积。";
        }
        com.batteryscope.app.data.Snap last = repo.lastSample();
        if (last != null && last.charging) {
            return "暂无应用耗电记录。\n设备当前处于充电状态，系统不累计放电量；"
                    + "拔掉充电器后，损耗与应用排行立即开始累积。";
        }
        return "暂无应用耗电记录。\n采集已就绪，损耗按电荷计数器差值、应用按系统估算每 10 分钟差分累积，"
                + "放电数分钟后即可看到数据。";
    }

    private static double nz(Double d) {
        return d == null ? 0 : d;
    }
}
