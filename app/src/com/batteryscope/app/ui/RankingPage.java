package com.batteryscope.app.ui;

import android.animation.ValueAnimator;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batteryscope.app.C;
import com.batteryscope.app.Fmt;
import com.batteryscope.app.Prefs;
import com.batteryscope.app.Ui;
import com.batteryscope.app.core.Shell;
import com.batteryscope.app.data.BaseUsage;
import com.batteryscope.app.data.Repo;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class RankingPage extends Page {

    private static final String[] PERIODS = {"1 天", "7 天", "15 天", "30 天"};
    private static final int[] DAYS = {1, 7, 15, 30};
    private static final String[] DIRS = {"损耗最高", "损耗最少"};
    private static final String[] FILTERS = {"全部", "应用", "系统"};
    private static final int F_ALL = 0, F_APP = 1, F_SYS = 2;

    private Chips periodChips;
    private Chips dirChips;
    private LinearLayout body;

    private int days = 1;
    private boolean top = true;
    private int filter = F_ALL;
    private long lastBuild = 0;
    private String lastSig;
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
        dlp.topMargin = Ui.dp(9);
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
        // 排行数据按采样间隔归因，页面每帧也按同样节奏尝试刷新（内部有节流+签名比对）
        if (!dirty) refresh();
    }

    // ---------------------------------------------------------------- 刷新

    public void refresh() {
        if (body == null) return;
        long now = System.currentTimeMillis();
        // 刷新节流跟随采样间隔：1 秒采样时 2 秒刷新一次，1 分钟采样时 12 秒一次
        long gap = Math.max(2000L, Math.min(12000L, Prefs.interval() * 1000L));
        if (!dirty && now - lastBuild < gap) return;

        List<Repo.DayBar> bars = repo.bars(days);
        double total = repo.sumMah(bars);
        // 1.3：拿上一周期做对比，只有「今天比昨天多还是少」才有判断价值
        List<Repo.DayBar> wide = repo.bars(days * 2);
        double prevTotal = -1;
        if (wide.size() >= days * 2) {
            double p = 0;
            for (int i = 0; i < days; i++) p += wide.get(i).mah;
            prevTotal = p;
        }
        Map<String, Double> comps = repo.compTotals(days);
        boolean baseMode = !Shell.active();
        List<Repo.AppDrain> drains;
        if (baseMode) {
            drains = BaseUsage.available(ctx)
                    ? BaseUsage.ranks(ctx, days, total, top)
                    : new ArrayList<Repo.AppDrain>();
        } else {
            drains = top ? repo.appDrains(days, 40) : repo.appDrainsAsc(days, 40);
        }

        List<Item> items = new ArrayList<>(drains.size());
        for (Repo.AppDrain d : drains) {
            IconLoader.Info info = IconLoader.resolve(ctx, d.uid, d.pkg);
            if (d.uid == BaseUsage.UID_SYSTEM) {
                info.label = "系统与待机";
                info.system = true;
            }
            items.add(new Item(d, info));
        }
        if (baseMode) {
            comps = new java.util.HashMap<>();
            double ratio = BaseUsage.screenOnRatio(ctx, days);
            if (ratio > 0 && total > 0) {
                double onHours = ratio * days * 24.0;
                double screenMah = 900.0 * onHours / 3.85;   // 亮屏按 0.9 W 估
                comps.put("scrn", Math.min(total * 0.85, screenMah));
            }
        }

        String sig = signature(total, comps, items) + "|" + Math.round(prevTotal);
        boolean animate = dirty || lastSig == null;
        if (!dirty && sig.equals(lastSig)) {
            lastBuild = now;
            return;
        }
        dirty = false;
        lastBuild = now;
        lastSig = sig;

        clear(body);

        // ---------------- 汇总英雄卡（1.3 重排：总量 → 对比 → 构成）
        GlassCard sum = card(28, 18);
        sum.strong(true);
        sum.blur(false);
        LinearLayout head = Ui.row(ctx);
        LinearLayout left = Ui.column(ctx);
        left.addView(Ui.tv(ctx, "总损耗", 11.5f, Ui.REG, C.text3));
        TextView tvTotal = Ui.value(ctx, Fmt.mah(total), 33);
        left.addView(tvTotal);
        head.addView(left, Ui.lpw(1));

        LinearLayout right = Ui.column(ctx);
        right.setGravity(Gravity.END);
        TextView period = Ui.tv(ctx, days == 1 ? "今日" : days + " 天", 12, Ui.SEMI, C.accent);
        period.setGravity(Gravity.END);
        period.setPadding(Ui.dp(9), Ui.dp(4), Ui.dp(9), Ui.dp(4));
        period.setBackground(Shapes.round(C.withAlpha(C.accent, C.dark ? 0.20f : 0.10f), 11));
        right.addView(period);
        TextView avg = Ui.tv(ctx, "日均 " + Fmt.mah(total / Math.max(1, days)), 11, Ui.REG, C.text3);
        avg.setGravity(Gravity.END);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(4);
        right.addView(avg, alp);
        head.addView(right);
        sum.addView(head);

        // 较上期：涨了用橙、降了用绿，一眼能看懂趋势
        TextView delta = Ui.tv(ctx, deltaText(total, prevTotal), 11.5f, Ui.SEMI,
                deltaColor(total, prevTotal));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(8);
        sum.addView(delta, dlp);

        double scrn = nz(comps.get("scrn"));
        double cpu = nz(comps.get("cpu"));
        double idle = nz(comps.get("idle"));
        double net = nz(comps.get("wifi")) + nz(comps.get("cell"));
        double other = Math.max(0, total - scrn - cpu - idle - net);

        StackBar stack = new StackBar(ctx);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(9));
        slp.topMargin = Ui.dp(14);
        sum.addView(stack, slp);
        stack.set(new double[]{scrn, cpu, idle, net, other},
                new int[]{
                        C.accent,
                        C.mix(C.accent, C.accentAlt, 0.6f),
                        C.green,
                        C.orange,
                        C.withAlpha(C.text3, 0.5f)
                }, animate, 40);

        LinearLayout l1 = Ui.row(ctx);
        l1.setPadding(0, Ui.dp(12), 0, 0);
        l1.addView(legend("屏幕", scrn, C.accent), Ui.lpw(1));
        l1.addView(legend("处理器", cpu, C.mix(C.accent, C.accentAlt, 0.6f)), Ui.lpw(1));
        l1.addView(legend("待机", idle, C.green), Ui.lpw(1));
        sum.addView(l1);

        LinearLayout l2 = Ui.row(ctx);
        l2.setPadding(0, Ui.dp(9), 0, 0);
        l2.addView(legend("无线", net, C.orange), Ui.lpw(1));
        l2.addView(legend("其他", other, C.withAlpha(C.text3, 0.5f)), Ui.lpw(1));
        l2.addView(legend("合计", total, C.text3), Ui.lpw(1));
        sum.addView(l2);
        bodyAdd(sum, 10);

        if (animate) animateTotal(tvTotal, total);

        if (items.isEmpty()) {
            bodyAdd(emptyCard(), 12);
        } else {
            bodyAdd(filterRow(items), 10);
            List<Item> shown = filtered(items);
            if (shown.size() > 10) shown = shown.subList(0, 10);

            // 1.3：前三名单独做「领奖台」，其余从第 4 名开始列表；最少损耗方向不做领奖台
            int startRank = 1;
            List<Item> listPart = shown;
            if (top && shown.size() >= 4) {
                bodyAdd(podium(shown, total, animate), 10);
                startRank = 4;
                listPart = shown.subList(3, shown.size());
            }

            GlassCard listCard = card(26, 14);
            listCard.blur(false);
            listCard.addView(listHeader(listPart.size(), items.size(),
                    listPart.isEmpty() ? null : listPart.get(0), total, startRank));

            double max = 0;
            for (Item it : shown) max = Math.max(max, it.d.mah);
            int rank = startRank;
            for (int i = 0; i < listPart.size(); i++) {
                Item it = listPart.get(i);
                listCard.addView(rankRow(rank, it, max, total, animate, i * 45));
                if (i < listPart.size() - 1) listCard.addView(listDivider());
                rank++;
            }
            bodyAdd(listCard, 10);
        }

        boolean baseMode2 = !Shell.active();
        TextView note = Ui.tv(ctx, baseMode2
                ? "口径：常规模式按「使用情况访问」里的前台时长，把实测总损耗分摊到各应用，"
                + "分摊总和等于总损耗；没有前台时长的部分归到「系统与待机」。"
                + "这是估算，不是 batterystats 真值；插上 Root / Shizuku 后自动切换成 UID 级实测。"
                : "口径：应用与系统耗电来自系统 batterystats 的 UID 级估算，"
                + "按采样间隔差分累积（1 秒间隔约 5 秒归因一次）；"
                + "总损耗来自电荷计数器差值。共享 UID 自动匹配主包，纯系统 UID 单独归类。",
                11.5f, Ui.REG, C.text3);
        note.setLineSpacing(Ui.dpf(4), 1f);
        bodyAdd(note, 12);
    }

    /** 较上期：同长度窗口对比，降了绿、涨了橙、没有上期数据就如实写 -- */
    private String deltaText(double total, double prev) {
        if (prev <= 0) return "较上期 --  ·  还没有上一周期的数据";
        double pct = (total - prev) / prev * 100.0;
        String arrow = pct <= 0 ? "↓" : "↑";
        return "较上期 " + arrow + String.format(java.util.Locale.US, "%.0f%%", Math.abs(pct))
                + "  ·  上期 " + Fmt.mah(prev);
    }

    private int deltaColor(double total, double prev) {
        if (prev <= 0) return C.text3;
        return total <= prev ? C.green : C.orange;
    }

    /** 前三名领奖台：名次奖章 + 图标 + 名称 + 占比，点一下进单应用明细 */
    private LinearLayout podium(List<Item> shown, double total, boolean animate) {
        GlassCard card = card(26, 16);
        card.blur(false);
        LinearLayout head = Ui.row(ctx);
        head.addView(Ui.tv(ctx, "前三名", 13.5f, Ui.SEMI, C.text));
        head.addView(new View(ctx), Ui.lpw(1));
        head.addView(Ui.tv(ctx, "点应用看 30 天趋势", 10, Ui.REG, C.text3));
        card.addView(head);

        LinearLayout row = Ui.row(ctx);
        row.setPadding(0, Ui.dp(10), 0, 0);
        int[] medal = {C.orange, C.text3, C.mix(C.orange, C.text3, 0.55f)};
        for (int i = 0; i < 3 && i < shown.size(); i++) {
            final Item it = shown.get(i);
            LinearLayout col = Ui.column(ctx);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            col.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));

            TextView rank = Ui.tv(ctx, String.valueOf(i + 1), 10.5f, Ui.SEMI, 0xFFFFFFFF);
            rank.setGravity(Gravity.CENTER);
            rank.setBackground(Shapes.round(medal[i], 12));
            col.addView(rank, new LinearLayout.LayoutParams(Ui.dp(24), Ui.dp(24)));

            ImageView icon = new ImageView(ctx);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            IconLoader.into(icon, it.d.uid, it.d.pkg, Ui.dp(40));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40));
            ilp.topMargin = Ui.dp(7);
            col.addView(icon, ilp);

            TextView name = Ui.tv(ctx, it.info.label, 12, Ui.SEMI, C.text);
            name.setMaxLines(1);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.topMargin = Ui.dp(5);
            col.addView(name, nlp);

            TextView mah = Ui.tv(ctx, Fmt.mah(it.d.mah), 11.5f, Ui.SEMI,
                    i == 0 ? C.orange : C.text2);
            mah.setGravity(Gravity.CENTER);
            col.addView(mah);

            TextView share = Ui.tv(ctx, shareText(it.d.mah, total), 10, Ui.REG, C.text3);
            share.setGravity(Gravity.CENTER);
            col.addView(share);

            col.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    appDetail(it, total);
                }
            });
            row.addView(col, Ui.lpw(1f));
            if (animate) {
                col.setAlpha(0f);
                col.setTranslationY(Ui.dpf(8));
                col.animate().alpha(1f).translationY(0f)
                        .setStartDelay(90 + i * 70)
                        .setDuration(260)
                        .setInterpolator(new DecelerateInterpolator(1.4f))
                        .start();
            }
        }
        card.addView(row);
        return card;
    }

    // ---------------------------------------------------------------- 汇总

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
        r.addView(new View(ctx), Ui.lpw(1));
        c.addView(r);
        TextView val = Ui.tv(ctx, v > 0 ? Fmt.mah(v) : "--", 11.5f, Ui.SEMI, C.text2);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = Ui.dp(3);
        c.addView(val, vlp);
        return c;
    }

    private void animateTotal(final TextView tv, double to) {
        ValueAnimator va = ValueAnimator.ofFloat(0f, (float) to);
        va.setDuration(520);
        va.setInterpolator(new DecelerateInterpolator(1.4f));
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                tv.setText(Fmt.mah((float) a.getAnimatedValue()));
            }
        });
        va.start();
    }

    // ---------------------------------------------------------------- 筛选

    private LinearLayout filterRow(List<Item> items) {
        int app = 0;
        int sys = 0;
        for (Item it : items) {
            if (it.info.system) sys++;
            else app++;
        }
        LinearLayout row = Ui.row(ctx);
        row.addView(filterChip("全部 " + items.size(), filter == F_ALL, F_ALL));
        row.addView(filterChip("应用 " + app, filter == F_APP, F_APP));
        row.addView(filterChip("系统 " + sys, filter == F_SYS, F_SYS));
        return row;
    }

    private TextView filterChip(String text, boolean on, final int which) {
        TextView t = Ui.tv(ctx, text, 11.5f, on ? Ui.SEMI : Ui.REG,
                on ? C.chipOnText : C.text2);
        t.setPadding(Ui.dp(13), Ui.dp(6), Ui.dp(13), Ui.dp(6));
        t.setBackground(Shapes.round(on ? C.chipOn : C.withAlpha(C.track, 0.55f), 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(8);
        t.setLayoutParams(lp);
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (filter == which) return;
                filter = which;
                dirty = true;
                refresh();
            }
        });
        return t;
    }

    private List<Item> filtered(List<Item> all) {
        if (filter == F_ALL) return all;
        List<Item> out = new ArrayList<>();
        for (Item it : all) {
            if (filter == F_APP && !it.info.system) out.add(it);
            if (filter == F_SYS && it.info.system) out.add(it);
        }
        return out;
    }

    // ---------------------------------------------------------------- 列表

    private LinearLayout listHeader(int shown, int all, Item first, double total, int startRank) {
        LinearLayout box = Ui.column(ctx);
        LinearLayout r = Ui.row(ctx);
        r.setPadding(0, 0, 0, Ui.dp(4));
        r.addView(Ui.tv(ctx, startRank > 1 ? "第 " + startRank + " 名起" : "应用与系统",
                14, Ui.SEMI, C.text));
        r.addView(new View(ctx), Ui.lpw(1));
        r.addView(Ui.tv(ctx, shown == all ? "共 " + all + " 项" : "显示 " + shown + " / " + all,
                11.5f, Ui.REG, C.text3));
        box.addView(r);
        if (first != null && total > 0 && top) {
            // 1.1.3：榜首一句话结论，不用再去心算百分比
            String pct = shareText(first.d.mah, total);
            TextView note = Ui.tv(ctx, "榜首 " + first.info.label + " · 占总量 " + pct
                    + " · 点任意一行看单应用 30 天趋势", 10.5f, Ui.REG, C.text3);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(2);
            box.addView(note, lp);
        }
        return box;
    }

    private LinearLayout rankRow(int rank, Item it, double max, double total,
                                 boolean animate, int delay) {
        LinearLayout wrap = Ui.row(ctx);
        wrap.setPadding(Ui.dp(6), Ui.dp(9), Ui.dp(6), Ui.dp(9));
        int hi = top ? C.accent : C.green;
        if (rank == 1) {
            wrap.setBackground(Shapes.round(C.withAlpha(hi, C.dark ? 0.12f : 0.08f), 16));
        }

        TextView idx = Ui.tv(ctx, String.valueOf(rank), 11, Ui.SEMI,
                rank == 1 ? 0xFFFFFFFF : (rank <= 3 ? C.accent : C.text3));
        idx.setGravity(Gravity.CENTER);
        int bg = rank == 1 ? hi : C.withAlpha(rank <= 3 ? C.accent : C.text3,
                C.dark ? 0.14f : 0.10f);
        idx.setBackground(Shapes.round(bg, 10));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(20), Ui.dp(20));
        wrap.addView(idx, ilp);

        ImageView icon = new ImageView(ctx);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        IconLoader.into(icon, it.d.uid, it.d.pkg, Ui.dp(38));
        LinearLayout.LayoutParams iclp = new LinearLayout.LayoutParams(Ui.dp(38), Ui.dp(38));
        iclp.leftMargin = Ui.dp(9);
        wrap.addView(icon, iclp);

        LinearLayout mid = Ui.column(ctx);
        mid.setPadding(Ui.dp(11), 0, 0, 0);

        LinearLayout nameRow = Ui.row(ctx);
        CharSequence label = it.info.label;
        if (it.info.system) {
            String full = it.info.label + "  ·  系统";
            SpannableString ss = new SpannableString(full);
            int from = it.info.label.length();
            ss.setSpan(new ForegroundColorSpan(C.text3), from, full.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ss.setSpan(new RelativeSizeSpan(0.78f), from, full.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            label = ss;
        }
        TextView name = Ui.tv(ctx, label, 13, Ui.SEMI, C.text);
        name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        nameRow.addView(name, Ui.lpw(1));
        TextView mah = Ui.tv(ctx, Fmt.mah(it.d.mah), 12, Ui.SEMI,
                rank == 1 ? (top ? C.orange : C.green) : C.text2);
        mah.setGravity(Gravity.END);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.leftMargin = Ui.dp(8);
        nameRow.addView(mah, mlp);
        mid.addView(nameRow);

        LinearLayout barRow = Ui.row(ctx);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                0, Ui.dp(5));
        blp.weight = 1f;
        blp.topMargin = Ui.dp(8);
        RankBar bar = new RankBar(ctx);
        bar.colors(C.withAlpha(hi, 0.92f), C.accentAlt);
        bar.setFraction(max > 0 ? (float) (it.d.mah / max) : 0f, animate, delay + 60);
        barRow.addView(bar, blp);

        TextView pct = Ui.tv(ctx, shareText(it.d.mah, total),
                10.5f, Ui.REG, C.text3);
        pct.setGravity(Gravity.END);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(Ui.dp(38),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.leftMargin = Ui.dp(8);
        barRow.addView(pct, plp);
        mid.addView(barRow);

        wrap.addView(mid, Ui.lpw(1));

        if (animate) {
            wrap.setAlpha(0f);
            wrap.setTranslationY(Ui.dpf(9));
            wrap.animate().alpha(1f).translationY(0f)
                    .setStartDelay(delay)
                    .setDuration(260)
                    .setInterpolator(new DecelerateInterpolator(1.4f))
                    .start();
        }
        final Item item = it;
        final double tot = total;
        wrap.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                appDetail(item, tot);
            }
        });
        return wrap;
    }

    // ---------------------------------------------------------------- 单应用明细（二级页面）

    private void appDetail(final Item it, final double total) {
        final double[] daily = repo.appDaily(it.d.uid, 30);
        double s7 = 0;
        for (int i = Math.max(0, daily.length - 7); i < daily.length; i++) s7 += daily[i];
        double s30 = 0;
        for (double v : daily) s30 += v;
        final double sum7 = s7;
        final double sum30 = s30;
        final String label = String.valueOf(it.info.label);
        host.openSheet(new Sheet(host, "应用明细", label).body(new Sheet.Body() {
            @Override
            public void build(Sheet s) {
                GlassCard hero = s.card(28, 18);
                hero.strong(true);
                LinearLayout hr = Ui.row(ctx);
                ImageView icon = new ImageView(ctx);
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                IconLoader.into(icon, it.d.uid, it.d.pkg, Ui.dp(46));
                hr.addView(icon, new LinearLayout.LayoutParams(Ui.dp(46), Ui.dp(46)));
                LinearLayout mid = Ui.column(ctx);
                mid.setPadding(Ui.dp(12), 0, 0, 0);
                TextView nm = Ui.tv(ctx, label, 15, Ui.SEMI, C.text);
                nm.setMaxLines(1);
                nm.setEllipsize(TextUtils.TruncateAt.END);
                mid.addView(nm);
                TextView pk = Ui.tv(ctx, (it.d.pkg == null
                ? (it.d.uid == BaseUsage.UID_SYSTEM ? "系统与待机（估算）" : "系统 UID")
                : it.d.pkg), 11, Ui.REG, C.text3);
                pk.setMaxLines(1);
                pk.setEllipsize(TextUtils.TruncateAt.END);
                mid.addView(pk);
                hr.addView(mid, Ui.lpw(1));
                if (it.info.system) hr.addView(s.pill("系统", C.text3));
                hero.addView(hr);

                LinearLayout nums = Ui.row(ctx);
                nums.setPadding(0, Ui.dp(14), 0, 0);
                numCell(nums, "30 天合计", Fmt.mah(sum30));
                numCell(nums, "日均", Fmt.mah(sum30 / 30.0));
                numCell(nums, "占总量", total > 0 ? Math.round(sum30 / total * 100) + "%" : "--");
                hero.addView(nums);
                s.add(hero, 2);

                s.section("近 30 天趋势", "按日");
                GlassCard c = s.card(26, 16);
                BarChart chart = new BarChart(ctx);
                float[] v = new float[30];
                String[] labels = new String[30];
                LocalDate first = LocalDate.now().minusDays(29);
                for (int i = 0; i < 30; i++) {
                    v[i] = (float) daily[i];
                    labels[i] = (i % 5 == 0 || i == 29) ? first.plusDays(i).toString().substring(5) : "";
                }
                chart.setData(v, labels, 29, C.accent);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(130));
                c.addView(chart, clp);
                TextView sub = s.text("近 7 天 " + Fmt.mah(sum7) + " · 日均 " + Fmt.mah(sum7 / 7.0),
                        11.5f, C.text3);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                slp.topMargin = Ui.dp(8);
                c.addView(sub, slp);
                s.add(c, 8);

                s.section("标识", null);
                GlassCard idc = s.card(24, 16);
                idc.addView(s.infoRow("UID", String.valueOf(it.d.uid)));
                idc.addView(s.infoRow("包名", it.d.pkg == null ? "无" : it.d.pkg));
                idc.addView(s.infoRow("类别", it.info.system ? "系统" : "应用"));
                s.add(idc, 8);

                TextView note = s.text("损耗来自系统 batterystats 的 UID 级估算，按采样间隔差分累积；"
                        + "共享 UID 已自动匹配到主包，纯系统 UID 单独归类。", 11.5f, C.text3);
                s.add(note, 12);
            }
        }));
    }

    private void numCell(LinearLayout box, String label, String value) {
        LinearLayout c = Ui.column(ctx);
        c.addView(Ui.value(ctx, value, 15));
        TextView l = Ui.tv(ctx, label, 10.5f, Ui.REG, C.text3);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(1);
        c.addView(l, lp);
        box.addView(c, Ui.lpw(1));
    }

    private View listDivider() {
        View v = new View(ctx);
        v.setBackgroundColor(C.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = Ui.dp(58);
        lp.rightMargin = Ui.dp(6);
        v.setLayoutParams(lp);
        return v;
    }

    // ---------------------------------------------------------------- 空态

    private GlassCard emptyCard() {
        GlassCard card = card(26, 18);
        LinearLayout box = Ui.column(ctx);
        box.setGravity(Gravity.CENTER_HORIZONTAL);

        EmptyArt art = new EmptyArt(ctx);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(Ui.dp(112), Ui.dp(112));
        box.addView(art, alp);

        TextView title = Ui.tv(ctx, "还没有耗电记录", 15, Ui.SEMI, C.text);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(4);
        box.addView(title, tlp);

        TextView hint = Ui.tv(ctx, emptyHint(), 12, Ui.REG, C.text3);
        hint.setGravity(Gravity.CENTER);
        hint.setLineSpacing(Ui.dpf(5), 1f);
        hint.setPadding(Ui.dp(8), Ui.dp(7), Ui.dp(8), Ui.dp(4));
        box.addView(hint);
        card.addView(box);
        return card;
    }

    private String emptyHint() {
        if (!Shell.active()) {
            if (!BaseUsage.available(ctx)) {
                return "常规模式也能出应用排行，只需给一次「使用情况访问」权限：\n"
                        + "设置 → 使用情况访问权限 → 本应用 → 允许。\n"
                        + "授权后按前台时长分摊实测总损耗，不需要 Root。";
            }
            com.batteryscope.app.data.Snap last = repo.lastSample();
            if (last != null && last.charging) {
                return "设备正在充电，系统不累计放电量；\n拔掉充电器、放电几分钟后排行会自动生成。";
            }
            return "已在按前台时长分摊总损耗；\n再攒几分钟放电记录，就能看到应用与系统排行。";
        }
        com.batteryscope.app.data.Snap last = repo.lastSample();
        if (last != null && last.charging) {
            return "设备正在充电，系统不累计放电量；\n拔掉充电器后排行会自动生成。";
        }
        return "采集已就绪：按采样间隔解析系统 batterystats，\n放电数分钟后即可看到应用与系统排行。";
    }

    // ---------------------------------------------------------------- 工具

    private String shareText(double mah, double total) {
        if (total <= 0) return "--";
        double pct = mah / total * 100.0;
        if (pct > 0 && pct < 0.5) return "<1%";
        return Math.round(pct) + "%";
    }

    private void bodyAdd(View v, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(topDp);
        body.addView(v, lp);
    }

    private String signature(double total, Map<String, Double> comps, List<Item> items) {
        StringBuilder sb = new StringBuilder(64);
        sb.append(days).append(top ? 'T' : 'L').append(filter);
        sb.append('|').append(Math.round(total * 10));
        sb.append('|').append(Math.round(nz(comps.get("scrn")) * 10));
        sb.append('|').append(Math.round(nz(comps.get("cpu")) * 10));
        sb.append('|').append(Math.round(nz(comps.get("idle")) * 10));
        sb.append('|').append(Math.round((nz(comps.get("wifi")) + nz(comps.get("cell"))) * 10));
        for (Item it : items) {
            sb.append('|').append(it.d.uid).append(':').append(Math.round(it.d.mah * 10))
                    .append(':').append(it.info.system ? 1 : 0);
        }
        return sb.toString();
    }

    private static double nz(Double d) {
        return d == null ? 0 : d;
    }

    private static final class Item {
        final Repo.AppDrain d;
        final IconLoader.Info info;

        Item(Repo.AppDrain d, IconLoader.Info info) {
            this.d = d;
            this.info = info;
        }
    }
}