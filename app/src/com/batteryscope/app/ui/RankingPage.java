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
import com.batteryscope.app.data.Repo;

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
        Map<String, Double> comps = repo.compTotals(days);
        List<Repo.AppDrain> drains = top ? repo.appDrains(days, 40) : repo.appDrainsAsc(days, 40);

        List<Item> items = new ArrayList<>(drains.size());
        for (Repo.AppDrain d : drains) {
            items.add(new Item(d, IconLoader.resolve(ctx, d.uid, d.pkg)));
        }

        String sig = signature(total, comps, items);
        // 只有用户主动切换（dirty）或首次进入才播放入场动画；
        // 数据自己刷新时就地更新数字，不再每秒让整列重新"跳"一遍
        boolean animate = dirty || lastSig == null;
        if (!dirty && sig.equals(lastSig)) {
            lastBuild = now;
            return;
        }
        dirty = false;
        lastBuild = now;
        lastSig = sig;

        clear(body);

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
        TextView avg = Ui.tv(ctx, "日均 " + Fmt.mah(total / Math.max(1, days)), 11.5f, Ui.REG, C.text3);
        avg.setGravity(Gravity.END);
        right.addView(avg);
        head.addView(right);
        sum.addView(head);

        double scrn = nz(comps.get("scrn"));
        double cpu = nz(comps.get("cpu"));
        double idle = nz(comps.get("idle"));
        double net = nz(comps.get("wifi")) + nz(comps.get("cell"));
        double other = Math.max(0, total - scrn - cpu - idle - net);

        StackBar stack = new StackBar(ctx);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(8));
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

        LinearLayout legendTop = Ui.row(ctx);
        legendTop.setPadding(0, Ui.dp(11), 0, 0);
        LinearLayout legendBottom = Ui.row(ctx);
        legendBottom.setPadding(0, Ui.dp(7), 0, 0);
        legendTop.addView(legend("屏幕", scrn, C.accent), Ui.lpw(1));
        legendTop.addView(legend("处理器", cpu, C.mix(C.accent, C.accentAlt, 0.6f)), Ui.lpw(1));
        legendBottom.addView(legend("待机", idle, C.green), Ui.lpw(1));
        legendBottom.addView(legend("无线", net, C.orange), Ui.lpw(1));
        LinearLayout legendLast = Ui.row(ctx);
        legendLast.setPadding(0, Ui.dp(7), 0, 0);
        legendLast.addView(legend("其他", other, C.withAlpha(C.text3, 0.5f)), Ui.lpw(1));
        legendLast.addView(new View(ctx), Ui.lpw(1));
        sum.addView(legendTop);
        sum.addView(legendBottom);
        sum.addView(legendLast);
        bodyAdd(sum, 12);

        if (animate) animateTotal(tvTotal, total);

        if (items.isEmpty()) {
            bodyAdd(emptyCard(), 12);
        } else {
            bodyAdd(filterRow(items), 12);
            List<Item> shown = filtered(items);
            if (top) shown = shown.size() > 10 ? shown.subList(0, 10) : shown;
            else shown = shown.size() > 10 ? shown.subList(0, 10) : shown;

            GlassCard listCard = card(26, 14);
            listCard.blur(false);
            listCard.addView(listHeader(shown.size(), items.size()));

            double max = 0;
            for (Item it : shown) max = Math.max(max, it.d.mah);
            int rank = 1;
            for (int i = 0; i < shown.size(); i++) {
                Item it = shown.get(i);
                listCard.addView(rankRow(rank, it, max, total, animate, i * 45));
                if (i < shown.size() - 1) listCard.addView(listDivider());
                rank++;
            }
            bodyAdd(listCard, 10);
        }

        TextView note = Ui.tv(ctx, "口径：应用与系统耗电来自系统 batterystats 的 UID 级估算，"
                + "按采样间隔差分累积（1 秒间隔约 5 秒归因一次）；"
                + "总损耗来自电荷计数器差值。共享 UID 自动匹配主包，纯系统 UID 单独归类。",
                11.5f, Ui.REG, C.text3);
        note.setLineSpacing(Ui.dpf(4), 1f);
        bodyAdd(note, 12);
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

    private LinearLayout listHeader(int shown, int all) {
        LinearLayout r = Ui.row(ctx);
        r.setPadding(0, 0, 0, Ui.dp(5));
        r.addView(Ui.tv(ctx, "应用与系统", 14, Ui.SEMI, C.text));
        r.addView(new View(ctx), Ui.lpw(1));
        r.addView(Ui.tv(ctx, shown == all ? "共 " + all + " 项" : "显示 " + shown + " / " + all,
                11.5f, Ui.REG, C.text3));
        return r;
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
        return wrap;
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
            return "激活 Root 或 Shizuku 后，才能按 UID 读取系统耗电归因。\n"
                    + "未激活时仍可查看实时功率、电压与总损耗。";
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
