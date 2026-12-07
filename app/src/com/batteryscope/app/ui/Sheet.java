package com.batteryscope.app.ui;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;

/**
 * 二级页面（1.1.3）。
 *
 * 1.1.2 之前，确认框、小组件预览、「全部充电记录」都挂在 AlertDialog 上：
 * 深灰底、系统字体、直角按钮，一看就是「安卓弹窗」，和应用的液态玻璃完全两套语言。
 * 这里把这类界面统一改成盖在主页之上的整屏页面 —— 同样的背景光斑、同样的卡片与按钮，
 * 顶部固定「返回」，内容区滚动，进场从右侧滑入 + 卡片逐条浮起。
 *
 * 一个 Activity 同时只保留一页（打开新的会先关掉旧的），避免叠出多层不好退出。
 */
public class Sheet {

    public interface Body {
        void build(Sheet s);
    }

    private final MainActivity host;
    final FrameLayout layer;
    private final LinearLayout col;
    private final LinearLayout headBox;
    private final ScrollView scroll;
    private final LinearLayout footer;
    private final LinearLayout body;
    private final int topInset;
    private boolean closed;

    public Sheet(MainActivity h, String title, String sub) {
        this.host = h;
        this.topInset = h.statusInset();

        layer = new FrameLayout(h);
        layer.setClickable(true);
        layer.setFocusable(true);

        BackdropView bg = new BackdropView(h);
        layer.addView(bg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout body = Ui.column(h);
        this.body = body;
        layer.addView(body, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---------------- 固定头部：返回 + 标题
        headBox = Ui.column(h);
        int p = Ui.dp(20);
        headBox.setPadding(p, topInset + Ui.dp(10), p, Ui.dp(10));

        LinearLayout hr = Ui.row(h);
        TextView back = new TextView(h);
        back.setText("‹");
        back.setTextSize(20);
        back.setTypeface(Ui.SEMI);
        back.setTextColor(C.text);
        back.setGravity(Gravity.CENTER);
        back.setBackground(Shapes.stroke(C.withAlpha(C.text, C.dark ? 0.10f : 0.06f), 17,
                C.glassBorder, 1));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                close();
            }
        });
        hr.addView(back, new LinearLayout.LayoutParams(Ui.dp(34), Ui.dp(34)));

        LinearLayout titleBox = Ui.column(h);
        titleBox.setPadding(Ui.dp(12), 0, 0, 0);
        TextView t = Ui.tv(h, title, 21, Ui.SEMI, C.text);
        t.setLetterSpacing(-0.01f);
        titleBox.addView(t);
        if (sub != null && sub.length() > 0) {
            TextView s2 = Ui.tv(h, sub, 11.5f, Ui.REG, C.text3);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = Ui.dp(2);
            titleBox.addView(s2, slp);
        }
        hr.addView(titleBox, Ui.lpw(1));
        headBox.addView(hr);
        body.addView(headBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View line = new View(h);
        line.setBackgroundColor(C.divider);
        body.addView(line, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));

        // ---------------- 内容
        scroll = new ScrollView(h);
        scroll.setFillViewport(false);   // 内容不足一屏时不要强行拉满，否则分节标题会被顶到屏幕中间
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(ScrollView.OVER_SCROLL_NEVER);
        col = Ui.column(h);
        col.setGravity(Gravity.TOP);
        col.setPadding(p, Ui.dp(8), p, Ui.dp(88));
        col.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0);
        slp.weight = 1f;
        body.addView(scroll, slp);

        // ---------------- 底部主操作（可选）
        // 底部要躲开手势条 / 导航栏：按钮贴到屏幕最下沿时，点击会被系统当成上滑或返回手势，
        // 用户点了「立即更新」反而弹出通知栏。
        footer = Ui.row(h);
        footer.setPadding(p, Ui.dp(8), p, h.navInset() + Ui.dp(14));
        footer.setVisibility(View.GONE);
        body.addView(footer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    // ------------------------------------------------------------ 内容构建

    public Sheet body(final Sheet.Body b) {
        if (b != null) {
            try {
                b.build(this);
            } catch (Throwable t) {
                // 构建失败也要留下可见的错误，而不是静默的半页空白
                android.util.Log.e("BatteryScope", "sheet build failed", t);
                TextView err = text("这一段内容没能渲染出来：" + t, 12, C.text3);
                add(err, 12);
            }
        }
        return this;
    }

    /**
     * 用一块固定高度、自己滚动的视图（例如 WebView）替换正文滚动区。
     *
     * <p>HTML 报告预览不能塞进外层 ScrollView：WebView 自己就会滚，两层嵌套会互相抢手势，
     * 而且报告很长时外层也会跟着被拉高。这里把正文滚动区隐藏，换成 weight=1 的视图。</p>
     */
    public void fill(View v) {
        scroll.setVisibility(View.GONE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0);
        lp.weight = 1f;
        int idx = body.indexOfChild(footer);
        body.addView(v, idx < 0 ? body.getChildCount() : idx, lp);
    }

    public void add(View v, int topDp) {        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(topDp);
        lp.weight = 0f;            // 明确不参与剩余空间分配，否则会被拉成整屏高
        lp.gravity = Gravity.TOP;
        col.addView(v, lp);
    }

    public void section(String title, String right) {
        LinearLayout r = Ui.row(host);
        r.addView(Ui.tv(host, title, 13.5f, Ui.SEMI, C.text2));
        r.addView(new View(host), Ui.lpw(1));
        if (right != null) r.addView(Ui.tv(host, right, 11.5f, Ui.REG, C.text3));
        add(r, 16);
    }

    public GlassCard card(float radius, float pad) {
        GlassCard g = new GlassCard(host);
        g.radius(radius);
        int p = Ui.dp(pad);
        g.setPadding(p, p, p, p);
        return g;
    }

    public TextView text(String s, float sp, int color) {
        TextView t = Ui.tv(host, s, sp, Ui.REG, color);
        t.setLineSpacing(Ui.dpf(4), 1f);
        return t;
    }

    public View divider() {
        View v = new View(host);
        v.setBackgroundColor(C.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.topMargin = Ui.dp(10);
        lp.bottomMargin = Ui.dp(4);
        v.setLayoutParams(lp);
        return v;
    }

    public TextView button(String label, boolean primary, final Runnable r) {
        TextView t = new TextView(host);
        t.setText(label);
        t.setTextSize(13);
        t.setTypeface(Ui.SEMI);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        // 1.3.5：二级页底部两个按钮等宽，长标签（「看数据怎么来的」）在窄屏上会自动缩字号，
        // 不再被裁成「看数据怎么…」或半个字
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            t.setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1,
                    android.util.TypedValue.COMPLEX_UNIT_SP);
        }
        t.setPadding(Ui.dp(14), Ui.dp(11), Ui.dp(14), Ui.dp(11));
        t.setMinHeight(Ui.dp(42));
        if (primary) {
            t.setTextColor(0xFFFFFFFF);
            t.setBackground(Shapes.gradient(C.accent, C.accentAlt, 18,
                    android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT));
        } else {
            t.setTextColor(C.accent);
            t.setBackground(Shapes.stroke(C.withAlpha(C.accent, 0.15f), 18,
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

    /** 底部固定主按钮：确认类页面不用把按钮滚到底才点得到 */
    public void primaryAction(String label, final Runnable r) {
        footer.removeAllViews();
        footer.setVisibility(View.VISIBLE);
        footer.addView(button(label, true, r), Ui.lpw(1));
        col.setPadding(Ui.dp(20), Ui.dp(8), Ui.dp(20), Ui.dp(8));
    }

    public void pairActions(String secondaryLabel, final Runnable sr,
                            String primaryLabel, final Runnable pr) {
        footer.removeAllViews();
        footer.setVisibility(View.VISIBLE);
        // 两个按钮必须严格等宽：靠中间一枚 9dp 的占位撑开间距，
        // 而不是给其中一个加 margin（那样两个按钮会差 9dp，看着一大一小）
        TextView a = button(secondaryLabel, false, sr);
        TextView b = button(primaryLabel, true, pr);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        // 占位撑间距的 View 必须给死高度：给 WRAP_CONTENT 时它会被父行拉成整屏高，
        // 底部按钮行于是吃掉全部纵向空间，正文滚动区被挤成 0 —— 二级页看着就是空白。
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(Ui.dp(9), Math.max(1, Ui.dp(1)));
        footer.addView(a, lp);
        footer.addView(new View(host), sp);
        footer.addView(b, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    /** 左标题 + 右说明的信息行（二级页面里的轻量排版） */
    public LinearLayout infoRow(String title, String value) {
        LinearLayout r = Ui.row(host);
        r.setPadding(0, Ui.dp(7), 0, Ui.dp(7));
        r.addView(Ui.tv(host, title, 12.5f, Ui.REG, C.text2));
        r.addView(new View(host), Ui.lpw(1));
        TextView v = Ui.tv(host, value, 12.5f, Ui.SEMI, C.text);
        v.setGravity(Gravity.END);
        r.addView(v);
        return r;
    }

    public TextView pill(String s, int color) {
        TextView t = new TextView(host);
        t.setText(s);
        t.setTextSize(10.5f);
        t.setTypeface(Ui.SEMI);
        t.setTextColor(color);
        t.setPadding(Ui.dp(9), Ui.dp(4), Ui.dp(9), Ui.dp(4));
        t.setBackground(Shapes.round(C.withAlpha(color, C.dark ? 0.20f : 0.12f), 11));
        return t;
    }

    // ------------------------------------------------------------ 进出场

    void enter() {
        layer.setAlpha(0f);
        layer.post(new Runnable() {
            @Override
            public void run() {
                int w = layer.getWidth() > 0 ? layer.getWidth() : Ui.dp(320);
                layer.setTranslationX(w * 0.18f);
                layer.animate().translationX(0f).alpha(1f).setDuration(300)
                        .setInterpolator(new DecelerateInterpolator(1.7f)).start();
                int n = Math.min(col.getChildCount(), 7);
                for (int i = 0; i < col.getChildCount(); i++) {
                    View c = col.getChildAt(i);
                    c.setAlpha(0f);
                    c.setTranslationY(Ui.dpf(10));
                    c.animate().alpha(1f).translationY(0f)
                            .setStartDelay(60 + Math.min(i, n) * 45)
                            .setDuration(300)
                            .setInterpolator(new DecelerateInterpolator(1.4f)).start();
                }
            }
        });
    }

    void exit(final boolean immediate) {
        if (closed) return;
        closed = true;
        if (immediate) {
            host.detachSheet(this);
            return;
        }
        layer.animate().cancel();
        int w = layer.getWidth() > 0 ? layer.getWidth() : Ui.dp(320);
        layer.animate().translationX(w * 0.22f).alpha(0f).setDuration(230)
                .setInterpolator(new DecelerateInterpolator(1.4f))
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        host.detachSheet(Sheet.this);
                    }
                }).start();
    }

    public void close() {
        exit(false);
    }

    /** 立刻移除（换肤 / 崩溃兜底） */
    public void closeNow() {
        exit(true);
    }

    public boolean isClosed() {
        return closed;
    }
}
