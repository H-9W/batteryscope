package com.batteryscope.app.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;
import com.batteryscope.app.data.BatteryReader;
import com.batteryscope.app.data.Repo;

public abstract class Page extends ScrollView {

    protected final MainActivity host;
    protected final Context ctx;
    protected final LinearLayout col;
    protected final Repo repo;
    protected final BatteryReader reader;
    protected int topInset;
    protected int bottomInset;

    public Page(MainActivity h) {
        super(h);
        this.host = h;
        this.ctx = h;
        this.repo = com.batteryscope.app.App.repo();
        this.reader = new BatteryReader(h);
        setFillViewport(true);
        setClipToPadding(false);
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        col = new LinearLayout(h);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addView(col, lp);
    }

    public abstract void build();

    public void applyInsets(int top, int bottom) {
        topInset = top;
        bottomInset = bottom;
        setPadding(Ui.dp(20), top + Ui.dp(6), Ui.dp(20), bottom + Ui.dp(112));
    }

    public void onTick() {
    }

    public void onShow() {
    }

    /** 页面被切走时调用（释放实时流等常驻资源，避免后台空跑） */
    public void onHide() {
    }

    // ------------------------------------------------------------ 布局辅助

    protected void header(String title, String sub) {
        LinearLayout box = Ui.column(ctx);
        TextView t = Ui.title(ctx, title);
        t.setLetterSpacing(-0.01f);
        box.addView(t);
        TextView s = Ui.sub(ctx, sub);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(2);
        box.addView(s, lp);
        col.addView(box);
        spacer(Ui.dp(16));
    }

    protected void section(String title, String right) {
        LinearLayout r = Ui.row(ctx);
        TextView t = Ui.tv(ctx, title, 15, Typeface.create("sans-serif-medium", Typeface.NORMAL), C.text);
        r.addView(t);
        View fill = new View(ctx);
        r.addView(fill, Ui.lpw(1));
        if (right != null) r.addView(Ui.tv(ctx, right, 12, Ui.REG, C.text3));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(20);
        lp.bottomMargin = Ui.dp(10);
        col.addView(r, lp);
    }

    protected void spacer(int dp) {
        col.addView(Ui.spacer(ctx, dp));
    }

    protected GlassCard card(float radius, float pad) {
        GlassCard g = new GlassCard(ctx);
        g.radius(radius);
        int p = Ui.dp(pad);
        g.setPadding(p, p, p, p);
        return g;
    }

    protected void add(View v, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(topDp);
        col.addView(v, lp);
    }

    protected void addFull(View v, int topDp, int hDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(hDp));
        lp.topMargin = Ui.dp(topDp);
        col.addView(v, lp);
    }

    /** 左标题 + 右数值的信息行 */
    protected LinearLayout infoRow(String title, TextView value) {
        LinearLayout r = Ui.row(ctx);
        r.setPadding(0, Ui.dp(7), 0, Ui.dp(7));
        r.addView(Ui.tv(ctx, title, 13, Ui.REG, C.text2));
        View f = new View(ctx);
        r.addView(f, Ui.lpw(1));
        value.setTextSize(13);
        value.setTypeface(Ui.SEMI);
        value.setTextColor(C.text);
        r.addView(value, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return r;
    }

    protected TextView pill(String text, int color) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextSize(11);
        t.setTypeface(Ui.SEMI);
        t.setTextColor(color);
        t.setPadding(Ui.dp(9), Ui.dp(4), Ui.dp(9), Ui.dp(4));
        t.setBackground(Shapes.round(C.withAlpha(color, 0.14f), 12));
        return t;
    }

    protected View divider() {
        View v = new View(ctx);
        v.setBackgroundColor(C.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.topMargin = Ui.dp(10);
        lp.bottomMargin = Ui.dp(4);
        v.setLayoutParams(lp);
        return v;
    }

    protected void clear(LinearLayout box) {
        box.removeAllViews();
    }

    protected static void forceMeasure(TextView t) {
        t.setGravity(Gravity.START);
    }
}
