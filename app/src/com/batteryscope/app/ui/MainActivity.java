package com.batteryscope.app.ui;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.graphics.Bitmap;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RemoteViews;
import android.widget.TextView;
import android.widget.Toast;

import com.batteryscope.app.App;
import com.batteryscope.app.C;
import com.batteryscope.app.Prefs;
import com.batteryscope.app.Ui;
import com.batteryscope.app.Version;
import com.batteryscope.app.core.Shell;
import com.batteryscope.app.core.RootManager;
import com.batteryscope.app.core.ShizukuBridge;
import com.batteryscope.app.data.Backup;
import com.batteryscope.app.data.DataExport;
import com.batteryscope.app.data.HtmlExport;
import com.batteryscope.app.data.Snap;
import com.batteryscope.app.svc.MonitorService;
import com.batteryscope.app.svc.OverlayCapsule;
import com.batteryscope.app.svc.WidgetPush;

public class MainActivity extends Activity {

    /** 窗口级容器：换肤时只重建里面的 root，快照蒙层始终挂在这一层，不会被一起拆掉 */
    private FrameLayout windowRoot;
    /** 刚跳到 Root 管理器，回来时自动复检一次授权状态 */
    private boolean pendingRootRecheck;
    private FrameLayout root;
    private FrameLayout content;
    private NavBar nav;
    private BackdropView bg;
    private StatusScrim scrim;
    private final Page[] pages = new Page[4];
    private int cur = 0;
    private int topInset = 0, navInset = 0;
    private int uiGen = 0;
    private int restoreScroll = -1, restoreIndex = -1;
    private final Handler main = new Handler(Looper.getMainLooper());

    private int themeGen = 0;
    private RevealView veil;
    private Bitmap veilShot;
    private float veilX = -1f, veilY = -1f;
    /** 当前打开的二级页面（同一时刻最多一个） */
    private Sheet sheet;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (cur < pages.length && pages[cur] != null) pages[cur].onTick();
            main.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        C.applyTheme(0);   // 1.3.5：不再提供主题切换，固定浅色
        windowRoot = new FrameLayout(this);
        setContentView(windowRoot);
        buildUi();
        applySystemBars();

        ShizukuBridge.attachListeners(new Runnable() {
            @Override
            public void run() {
                Shell.detect(false);
                main.post(refreshAll);
            }
        });
        ShizukuBridge.awaitResult(new ShizukuBridge.PermissionCallback() {
            @Override
            public void onResult(boolean granted) {
                Shell.detect(true);
                refreshAll.run();
                toast(granted ? "Shizuku 已授权" : "Shizuku 授权被拒绝");
            }
        });

        new Thread(new Runnable() {
            @Override
            public void run() {
                Shell.detect(false);
                main.post(refreshAll);
            }
        }, "shell-detect").start();

        MonitorService.ensureRunning(this);
        requestNotify();
        switchTo(0);
        schedulePrebuild();
    }

    // ------------------------------------------------------------- UI 搭建

    private void buildUi() {
        root = new FrameLayout(this);
        bg = new BackdropView(this);
        root.addView(bg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        content = new FrameLayout(this);
        root.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 状态栏色带：主页内容整屏滚动，上滑时别让卡片文字和系统时间叠在一起
        scrim = new StatusScrim(this);
        FrameLayout.LayoutParams slp0 = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0);
        slp0.gravity = android.view.Gravity.TOP;
        root.addView(scrim, slp0);

        nav = new NavBar(this);
        FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(58));
        nlp.gravity = android.view.Gravity.BOTTOM;
        nlp.leftMargin = Ui.dp(24);
        nlp.rightMargin = Ui.dp(24);
        nlp.bottomMargin = Ui.dp(18);
        root.addView(nav, nlp);
        nav.setCallback(new NavBar.OnTab() {
            @Override
            public void onTab(int index) {
                switchTo(index);
            }
        });

        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top, bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets i = insets.getInsets(
                            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    top = i.top;
                    bottom = i.bottom;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                if (top != topInset || bottom != navInset) {
                    topInset = top;
                    navInset = bottom;
                    applyInsets();
                }
                return insets;
            }
        });

        if (windowRoot != null) {
            windowRoot.addView(root, 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            // 快照蒙层必须始终压在 root 之上
            if (veil != null && veil.getParent() == null) {
                windowRoot.addView(veil, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
        }
    }

    private void applyInsets() {
        final FrameLayout.LayoutParams nlp = (FrameLayout.LayoutParams) nav.getLayoutParams();
        nlp.bottomMargin = navInset + Ui.dp(12);
        nav.setLayoutParams(nlp);
        final int top = topInset;
        final int bottom = navInset;
        if (scrim != null) {
            FrameLayout.LayoutParams slp = (FrameLayout.LayoutParams) scrim.getLayoutParams();
            slp.height = top;
            scrim.setLayoutParams(slp);
            scrim.setVisibility(top > 0 ? View.VISIBLE : View.GONE);
        }
        root.post(new Runnable() {
            @Override
            public void run() {
                for (Page p : pages) {
                    if (p != null) p.applyInsets(top + Ui.dp(8), bottom);
                }
            }
        });
    }

    private void applySystemBars() {
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController ic = getWindow().getInsetsController();
            if (ic != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                ic.setSystemBarsAppearance(C.dark ? 0 : mask, mask);
            }
        } else {
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (!C.dark) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    // ------------------------------------------------------------- 页面切换

    public void switchTo(int index) {
        switchTo(index, true);
    }

    public void switchTo(int index, boolean animate) {
        if (index < 0 || index >= 4) return;
        final Page target = ensurePage(index);
        if (target == null) return;

        // 取消所有进行中的动画，避免快速连点时出现叠加抖动
        for (Page p : pages) {
            if (p != null) {
                p.animate().cancel();
                p.setTranslationY(0f);
                p.setAlpha(1f);
                if (p != target) p.setVisibility(View.GONE);
            }
        }
        // 上一页释放实时流等常驻资源
        if (cur != index && pages[cur] != null && pages[cur] != target) {
            pages[cur].onHide();
        }

        int scroll = (restoreIndex == index && restoreScroll >= 0) ? restoreScroll : 0;
        restoreIndex = -1;
        restoreScroll = -1;

        target.setVisibility(View.VISIBLE);
        content.bringChildToFront(target);
        target.scrollTo(0, scroll);
        if (animate) {
            target.setAlpha(0f);
            target.setTranslationY(Ui.dpf(12));
            target.animate().alpha(1f).translationY(0f).setDuration(220)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
        } else {
            target.setAlpha(1f);
            target.setTranslationY(0f);
        }

        cur = index;
        nav.setSelected(index, true);

        // 数据刷新放到转场之后，避免首帧被数据库查询阻塞
        final int scrollKeep = scroll;
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (cur != index || target.getVisibility() != View.VISIBLE) return;
                // 布局完成后把滚动位置补一次，换肤不会跳回顶部
                if (scrollKeep > 0) target.scrollTo(0, scrollKeep);
                target.onShow();
            }
        }, animate ? 240 : 60);
        if (scrollKeep > 0) {
            main.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (cur == index) target.scrollTo(0, scrollKeep);
                }
            }, animate ? 430 : 120);
        }
    }

    private Page ensurePage(int index) {
        if (pages[index] != null) return pages[index];
        Page p;
        switch (index) {
            case 1:
                p = new RankingPage(this);
                break;
            case 2:
                p = new DetailPage(this);
                break;
            case 3:
                p = new SettingsPage(this);
                break;
            default:
                p = new DashboardPage(this);
        }
        pages[index] = p;
        p.build();
        p.applyInsets(topInset + Ui.dp(8), navInset);
        p.setVisibility(View.GONE);
        content.addView(p, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return p;
    }

    /** 空闲时预建其余页面，之后切页零构建成本（放到换肤/转场之后，别和动画抢帧） */
    private void schedulePrebuild() {
        final int gen = uiGen;
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (gen != uiGen) return;
                for (int i = 0; i < 4; i++) {
                    if (pages[i] == null) {
                        ensurePage(i);
                        main.postDelayed(this, 1400);
                        return;
                    }
                }
            }
        }, 2600);
    }

    private final Runnable refreshAll = new Runnable() {
        @Override
        public void run() {
            for (Page p : pages) {
                if (p != null) {
                    p.invalidate();
                    if (p == pages[cur]) p.onShow();
                }
            }
            if (pages[3] != null) pages[3].onShow();
        }
    };

    // ------------------------------------------------------------- 生命周期

    @Override
    protected void onResume() {
        super.onResume();
        main.removeCallbacks(ticker);
        main.postDelayed(ticker, 1000);
        if (pages[cur] != null) pages[cur].onShow();
        // 应用在前台时不显示悬浮胶囊，避免遮挡页面内容
        OverlayCapsule.hide(this);
        // 1.3.1：每次启动悄悄检查一次 GitHub（6 小时内不重复），有新版本才弹页
        if (!autoProbeDone) {
            autoProbeDone = true;
            long last = Prefs.updateLastCheck();
            if (Prefs.updateAuto() && System.currentTimeMillis() - last > UPDATE_EVERY) {
                main.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (!isFinishing() && sheet == null) checkUpdate(false);
                    }
                }, 2600);
            }
        }
        // 刚从 Root 管理器返回：后台悄悄再验一次，授权成功就直接把状态刷成「已连接」
        if (pendingRootRecheck) {
            pendingRootRecheck = false;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final boolean ok = Shell.testRoot();
                    if (!ok) return;
                    Shell.detect(false);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            refreshAll.run();
                            toast("Root 通道已就绪");
                        }
                    });
                }
            }, "root-recheck").start();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        main.removeCallbacks(ticker);
        // 退到后台就停掉实时流，别让常驻进程在后面空转耗电
        if (pages[cur] != null) pages[cur].onHide();
        if (Prefs.overlay() && Settings.canDrawOverlays(this)
                && !isFinishing()) {
            OverlayCapsule.show(getApplicationContext());
        }
    }

    // ------------------------------------------------------------- 交互能力

    /**
     * 换肤（1.0.3 重写）。
     *
     * 旧版在点击那一帧里同时做：整树快照 + 重建整棵视图树 + 叠蒙层淡出，三件事压在同一帧，
     * 必然掉帧。现在拆成三帧流水线，每帧只干一件事，且重建那一帧被静态蒙层完全遮住：
     *   帧 1：只拍快照（1/3 分辨率 RGB_565），旧界面原样显示，用户感觉不到
     *   帧 2：换配色
     *   帧 3：重建视图树（这帧再慢也被蒙层盖住），下一帧才开始 300ms 交叉淡出
     */
    public void applyThemeMode(final int mode) {
        applyThemeMode(mode, -1f, -1f);
    }

    /**
     * 换肤（1.0.3 重写；1.1.3 换成圆形揭示）。
     *
     * 旧版在点击那一帧里同时做：整树快照 + 重建整棵视图树 + 叠蒙层淡出，三件事压在同一帧，
     * 必然掉帧。现在拆成三帧流水线，每帧只干一件事，且重建那一帧被静态蒙层完全遮住：
     *   帧 1：只拍快照（1/3 分辨率 RGB_565），旧界面原样显示，用户感觉不到
     *   帧 2：换配色
     *   帧 3：重建视图树（这帧再慢也被蒙层盖住），下一帧从点击位置开始圆形揭示
     */
    public void applyThemeMode(final int mode, final float tapX, final float tapY) {
        if (Prefs.themeMode() == mode) {
            C.applyTheme(mode);
            return;
        }
        final int keep = cur;
        final int keepScroll = pages[cur] != null ? pages[cur].getScrollY() : 0;
        final int gen = ++themeGen;
        // 二级页面用的是换肤前的快照，颜色对不上，直接收起
        if (sheet != null) sheet.closeNow();
        veilX = tapX > 0 ? tapX : -1f;
        veilY = tapY > 0 ? tapY : -1f;

        postFrame(new Runnable() {
            @Override
            public void run() {
                if (gen != themeGen) return;
                Bitmap shot = snapshot();
                if (shot != null) attachVeil(shot);
                Prefs.themeMode(mode);
                C.applyTheme(mode);
                postFrame(new Runnable() {
                    @Override
                    public void run() {
                        if (gen != themeGen) return;
                        rebuildUi(keep, keepScroll);
                        // 等重建这一帧真正画出来，再开始揭示，避免"新旧同屏"
                        postFrame(new Runnable() {
                            @Override
                            public void run() {
                                if (gen != themeGen) return;
                                revealVeil();
                            }
                        });
                    }
                });
            }
        });
    }

    /** 下一帧回调（Handler 没有 postOnAnimation，统一走 Choreographer，帧首执行） */
    private void postFrame(final Runnable r) {
        android.view.Choreographer.getInstance().postFrameCallback(
                new android.view.Choreographer.FrameCallback() {
                    @Override
                    public void doFrame(long frameTimeNanos) {
                        r.run();
                    }
                });
    }

    /** 就地换肤：重建视图树而不是 recreate Activity，切换更跟手 */
    private void rebuildUi(int keepIndex, int keepScroll) {
        main.removeCallbacks(ticker);
        uiGen++;
        FrameLayout old = root;
        for (int i = 0; i < pages.length; i++) pages[i] = null;
        buildUi();
        if (old != null && old != root && old.getParent() == windowRoot) {
            windowRoot.removeView(old);
        }
        applySystemBars();
        if (bg != null) bg.rebuild();
        // 新窗口根的 insets 还没派发，这一帧先把导航栏/页面内边距按已知值补上
        if (topInset > 0 || navInset > 0) applyInsets();

        restoreIndex = keepIndex;
        restoreScroll = keepScroll;
        switchTo(keepIndex, false);

        schedulePrebuild();
        main.postDelayed(ticker, 900);
    }

    // ------------------------------------------------------------- 换肤揭示层

    private void attachVeil(Bitmap shot) {
        purgeVeils();
        RevealView v = new RevealView(this);
        v.setTag("theme-veil");
        if (windowRoot != null) {
            windowRoot.addView(v, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        veil = v;
        veilShot = shot;
    }

    private void revealVeil() {
        final RevealView v = veil;
        final Bitmap shot = veilShot;
        veil = null;
        veilShot = null;
        if (v == null) {
            recycle(shot);
            return;
        }
        // 1.3.5：新界面也拍一张。揭示期间只画两张位图，底层不再重绘玻璃卡片，卡顿消失
        Bitmap fresh = snapshot(false);
        float w = v.getWidth() > 0 ? v.getWidth() : windowRoot.getWidth();
        float h = v.getHeight() > 0 ? v.getHeight() : windowRoot.getHeight();
        final float cx = veilX > 0 ? Math.min(veilX, w) : w * 0.5f;
        final float cy = veilY > 0 ? Math.min(veilY, h) : h * 0.55f;
        v.start(shot, fresh, cx, cy, new Runnable() {
            @Override
            public void run() {
                dropVeil(v);
                recycle(shot);
                recycle(fresh);
            }
        });
        // 兜底：动画被打断（退到后台 / 被新换肤取消）也要移除，否则会挡住整个界面
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                dropVeil(v);
                recycle(shot);
                recycle(fresh);
            }
        }, 1200);
    }

    private void dropVeil(View v) {
        try {
            if (v.getParent() instanceof ViewGroup) {
                ((ViewGroup) v.getParent()).removeView(v);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void recycle(Bitmap b) {
        try {
            if (b != null && !b.isRecycled()) b.recycle();
        } catch (Throwable ignored) {
        }
    }

    /** 清掉可能残留的换肤快照层，避免盖住新界面 */
    private void purgeVeils() {
        FrameLayout host = windowRoot != null ? windowRoot : root;
        if (host == null) return;
        for (int i = host.getChildCount() - 1; i >= 0; i--) {
            View v = host.getChildAt(i);
            if ("theme-veil".equals(v.getTag())) {
                dropVeil(v);
            }
        }
    }

    private Bitmap snapshot() {
        return snapshot(true);
    }

    /** purge=true 时先收起揭示层；给「新界面」拍快照时必须传 false，否则会把正在播的揭示层一起删掉 */
    private Bitmap snapshot(boolean purge) {
        if (purge) purgeVeils();
        try {
            int w = root != null ? root.getWidth() : 0;
            int h = root != null ? root.getHeight() : 0;
            if (w <= 0 || h <= 0) return null;
            // 1/3 分辨率足够做 300ms 的交叉淡出，绘制量只有全图的 1/9
            int bw = Math.max(8, w / 3);
            int bh = Math.max(8, h / 3);
            Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.RGB_565);
            android.graphics.Canvas c = new android.graphics.Canvas(bmp);
            c.scale(bw / (float) w, bh / (float) h);
            root.draw(c);
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }

    public void refreshBackdrop() {
        bg.rebuild();
        for (Page p : pages) if (p != null) p.invalidate();
    }

    /** 设置项（如多核验证开关）变化后，立刻刷新概览页 */
    public void refreshDashboard() {
        if (pages[0] != null) pages[0].onShow();
    }

    /** 1.2.1：详情页的「今日逐小时」不再自己画，统一跳到概览页的同一份明细里看 */
    public void openLossDetail() {
        if (pages[0] instanceof DashboardPage) {
            ((DashboardPage) pages[0]).lossDetail();
        }
    }

    public void restartSampling() {
        MonitorService.stop(this);
        MonitorService.ensureRunning(this);
        toast("采样间隔已更新");
    }

    public void activateRoot() {
        toast("正在检测 Root 授权…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean ok = Shell.testRoot();
                Shell.detect(false);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        refreshAll.run();
                        if (ok) {
                            toast("Root 通道已就绪");
                            return;
                        }
                        // 设备上有 Root 但本应用没被允许：直接把用户带到管理器的超级用户页
                        String pkg = RootManager.installedPkg(MainActivity.this);
                        if (pkg != null) {
                            boolean jumped = RootManager.openSuperUser(MainActivity.this);
                            if (jumped) pendingRootRecheck = true;
                            toast(jumped
                                    ? "已打开 " + RootManager.displayName(pkg)
                                    + "，请在「超级用户」里给「电量检测系统」打开开关"
                                    : "请打开 " + RootManager.displayName(pkg)
                                    + " 的「超级用户」页给本应用授权");
                        } else if (Shell.hasSuBinary() || Shell.hasRootBackend()) {
                            toast("已刷 Root 但没装管理器：请安装 KernelSU / SukiSU / Magisk 后在「超级用户」里允许本应用");
                        } else {
                            toast("未检测到 Root：需要先刷 Root（KernelSU / SukiSU / Magisk / APatch）并授权本应用");
                        }
                    }
                });
            }
        }, "root-detect").start();
    }

    public void activateShizuku() {
        if (!ShizukuBridge.classPresent()) {
            toast("未内置 Shizuku 组件");
            return;
        }
        if (!ShizukuBridge.alive()) {
            toast("请先安装并启动 Shizuku 应用");
            ShizukuBridge.openManager(this);
            return;
        }
        if (ShizukuBridge.hasPermission()) {
            Shell.detect(true);
            refreshAll.run();
            toast("Shizuku 已授权");
            return;
        }
        toast("请在 Shizuku 弹窗中允许授权");
        ShizukuBridge.requestPermission();
    }

    public void setOverlay(boolean on) {
        Prefs.overlay(on);
        if (!on) {
            OverlayCapsule.hide(this);
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            toast("请授予悬浮窗权限");
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Throwable t) {
                toast("无法打开悬浮窗权限页");
            }
            return;
        }
        OverlayCapsule.hide(this);
        toast("悬浮监控已开启，回到桌面后显示");
    }

    public void openUsageAccess() {
        try {
            startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
        } catch (Throwable t) {
            toast("无法打开使用情况页");
        }
    }

    public void exportHtml() {
        exportHtmlThen(null);
    }

    /** 导出完成后回调（导出数据页用来自动刷新「上一次报告」） */
    public void exportHtmlThen(final Runnable done) {
        exportDataThen(DataExport.KIND_HTML, done);
    }

    /** 1.2.6：HTML / CSV / JSON 三种导出走同一条后台链路，失败原因原样回显 */
    public void exportDataThen(final String kind, final Runnable done) {
        String label = DataExport.KIND_CSV.equals(kind) ? "CSV"
                : (DataExport.KIND_JSON.equals(kind) ? "JSON" : "HTML");
        toast("正在导出 " + label + "…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String path;
                try {
                    long t0 = System.currentTimeMillis();
                    path = DataExport.write(MainActivity.this, kind);
                    long cost = System.currentTimeMillis() - t0;
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            toast("已导出 " + label + "：" + path
                                    + (cost > 1200 ? "（" + (cost / 1000) + " 秒）" : ""));
                            if (done != null) done.run();
                        }
                    });
                } catch (Throwable t) {
                    final String msg = t.getMessage() == null ? t.toString() : t.getMessage();
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            toast("导出失败：" + msg);
                        }
                    });
                }
            }
        }, "data-export").start();
    }

    /** 应用内打开导出的 HTML（三级页面，WebView），不跳系统浏览器 */
    public void openHtml(java.io.File file, String title) {
        HtmlViewer.open(this, file, title);
    }

    public void clearData() {
        App.repo().clearAll();
        refreshAll.run();
        toast("数据已清空");
    }

    /** 只清充电会话表，采样与排行保留 */
    public void clearCharges() {
        int n = App.repo().clearCharges();
        refreshAll.run();
        toast(n > 0 ? "已清空 " + n + " 条充电记录" : "没有充电记录可清");
    }

    // ------------------------------------------------------------- 备份 / 恢复

    private static final int REQ_RESTORE = 4001;

    public void backupData() {
        toast("正在备份数据…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final String path = Backup.write(MainActivity.this);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            toast("已备份：" + path);
                        }
                    });
                } catch (final Throwable t) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            toast("备份失败：" + (t.getMessage() == null ? t.toString() : t.getMessage()));
                        }
                    });
                }
            }
        }, "backup").start();
    }

    public void restoreData() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/json", "text/plain", "application/octet-stream"});
        try {
            startActivityForResult(i, REQ_RESTORE);
        } catch (Throwable t) {
            toast("无法打开文件选择器");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_RESTORE || res != RESULT_OK || data == null || data.getData() == null) return;
        restoreFrom(data.getData());
    }

    /** 恢复入口：SAF 选中的文件和「自检」用的本地文件都走这一条 */
    public void restoreFrom(final Uri uri) {
        toast("正在恢复数据…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final int n = Backup.restore(MainActivity.this, uri);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            refreshAll.run();
                            if (pages[2] != null) pages[2].onShow();
                            toast("已恢复 " + n + " 条记录");
                        }
                    });
                } catch (final Throwable t) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            toast("恢复失败：" + (t.getMessage() == null ? t.toString() : t.getMessage()));
                        }
                    });
                }
            }
        }, "restore").start();
    }

    // ------------------------------------------------------------- 二级页面

    /** 打开二级页面（覆盖在主页与底部导航之上，自带返回） */
    public void openSheet(Sheet s) {
        if (s == null) return;
        if (sheet != null && sheet != s) sheet.closeNow();
        sheet = s;
        if (windowRoot != null) {
            windowRoot.addView(s.layer, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        s.enter();
    }

    void detachSheet(Sheet s) {
        try {
            if (s.layer.getParent() instanceof ViewGroup) {
                ((ViewGroup) s.layer.getParent()).removeView(s.layer);
            }
        } catch (Throwable ignored) {
        }
        if (sheet == s) sheet = null;
    }

    public boolean sheetOpen() {
        return sheet != null;
    }

    @Override
    public void onBackPressed() {
        if (sheet != null) {
            sheet.close();
            return;
        }
        super.onBackPressed();
    }

    /** 打开 GitHub 仓库（设置页的图标入口） */
    public static final String REPO_URL = "https://github.com/H-9W/batteryscope";

    // ------------------------------------------------------------ 在线更新（1.3.1）

    private boolean updateChecking;
    private boolean autoProbeDone;
    private static final long UPDATE_EVERY = 6L * 60 * 60 * 1000;   // 自动检查间隔：6 小时

    /** 打开更新页（下载 / 安装都在这一页里完成） */
    public void openUpdate(com.batteryscope.app.update.Updater.Info info) {
        UpdateSheet.show(this, info);
    }

    /**
     * 检查新版本。
     *
     * @param manual 用户主动点的：失败会明确提示，成功没有新版本也会 toast；
     *               自动检查则安静失败，只在真的发现新版本时弹页
     */
    public void checkUpdate(final boolean manual) {
        if (updateChecking) {
            if (manual) toast("正在检查，稍等一下");
            return;
        }
        updateChecking = true;
        if (manual) toast("正在检查新版本…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final com.batteryscope.app.update.Updater.Info info =
                            com.batteryscope.app.update.Updater.latest();
                    Prefs.updateLastCheck(System.currentTimeMillis());
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            updateChecking = false;
                            if (info.newer) {
                                if (manual || !info.tag.equals(Prefs.updateSkip())) {
                                    openUpdate(info);
                                }
                            } else if (manual) {
                                toast("已是最新版本（" + Version.TAG + "）");
                            }
                        }
                    });
                } catch (final Exception e) {
                    android.util.Log.w("BatteryScope", "update check failed: " + e, e);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            updateChecking = false;
                            if (manual) updateFailed(e);
                        }
                    });
                }
            }
        }, "update-check").start();
    }

    /** 检查失败：说清楚是哪一步失败，并给一个重试按钮 */
    private void updateFailed(Exception e) {
        final String reason = UpdateSheet.friendly(e);
        Sheet s = new Sheet(this, "检查更新失败", "这一步只读取版本号，不会下载任何东西");
        s.body(new Sheet.Body() {
            @Override
            public void build(Sheet sh) {
                GlassCard c = sh.card(24, 16);
                c.addView(Ui.tv(this_ctx(), reason, 13, Ui.SEMI, C.text));
                c.addView(sh.infoRow("当前版本", Version.TAG + "（versionCode " + Version.CODE + "）"));
                c.addView(sh.infoRow("接口", "api.github.com · " + com.batteryscope.app.update.Updater.REPO));
                sh.add(c, 4);
                sh.add(sh.text("也可以直接去仓库的 Releases 页面下载安装包，效果一样。", 12, C.text3), 12);
            }
        });
        s.pairActions("打开仓库", new Runnable() {
            @Override
            public void run() {
                openGitHub();
            }
        }, "重试", new Runnable() {
            @Override
            public void run() {
                closeSheetQuiet();
                checkUpdate(true);
            }
        });
        openSheet(s);
    }

    private void closeSheetQuiet() {
        if (sheet != null) sheet.closeNow();
    }

    public void openGitHub() {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(REPO_URL));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            // 没有浏览器就退到应用内的链接页，别让用户点了没反应
            githubSheet();
            toast("未找到浏览器，已显示仓库地址");
        }
    }

    /** 仓库信息页：链接、版本、说明，点按可复制地址 */
    public void githubSheet() {
        openSheet(new Sheet(this, "GitHub 仓库", "源码 · 版本 · 更新日志").body(new Sheet.Body() {
            @Override
            public void build(Sheet s) {
                GlassCard c = s.card(26, 16);
                LinearLayout top = Ui.row(this_ctx());
                top.addView(Ui.tv(this_ctx(), "batteryscope", 15, Ui.SEMI, C.text));
                top.addView(new View(this_ctx()), Ui.lpw(1));
                top.addView(s.pill("开源", C.green));
                c.addView(top);
                TextView url = s.text(REPO_URL, 12.5f, C.accent);
                LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                ulp.topMargin = Ui.dp(8);
                c.addView(url, ulp);
                c.addView(s.divider());
                c.addView(s.infoRow("当前版本", Version.TAG + "（versionCode " + Version.CODE + "）"));
                c.addView(s.infoRow("包名", "com.batteryscope.app"));
                c.addView(s.infoRow("构建方式", "纯 Java + aapt2 / javac / d8 / apksigner"));
                s.add(c, 2);

                TextView note = s.text("仓库包含全部源码、构建脚本与版本记录。"
                        + "应用内的「版本更新」只列当前版本的增量，完整历史在仓库的 README 与 CHANGELOG 里。",
                        12, C.text3);
                s.add(note, 12);

                GlassCard tip = s.card(24, 16);
                tip.addView(Ui.tv(this_ctx(), "复制仓库地址", 13, Ui.SEMI, C.text));
                TextView sub = s.text("点下面的按钮把链接复制到剪贴板，粘到浏览器或 GitHub App 里打开。",
                        11.5f, C.text3);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                slp.topMargin = Ui.dp(4);
                tip.addView(sub, slp);
                s.add(tip, 10);

                s.primaryAction("复制链接", new Runnable() {
                    @Override
                    public void run() {
                        try {
                            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                                    getSystemService(Context.CLIPBOARD_SERVICE);
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("GitHub", REPO_URL));
                            toast("已复制：" + REPO_URL);
                        } catch (Throwable t) {
                            toast(REPO_URL);
                        }
                    }
                });
            }
        }));
    }

    private Context this_ctx() {
        return this;
    }

    // ------------------------------------------------------------- 桌面小组件

    /** 系统是否支持「一键添加到桌面」 */
    public boolean pinSupported() {
        try {
            return Build.VERSION.SDK_INT >= 26
                    && AppWidgetManager.getInstance(this).isRequestPinAppWidgetSupported();
        } catch (Throwable t) {
            return false;
        }
    }

    public void addWidget() {
        final int before = WidgetPush.count(this);
        if (!pinSupported()) {
            widgetGuide();
            return;
        }
        ComponentName cn = WidgetPush.component(this);
        try {
            Intent cbIntent = new Intent(this, com.batteryscope.app.svc.PinReceiver.class);
            cbIntent.setAction("com.batteryscope.app.PIN_RESULT");
            PendingIntent cb = PendingIntent.getBroadcast(this, 0, cbIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            boolean ok = AppWidgetManager.getInstance(this).requestPinAppWidget(cn, null, cb);
            if (!ok) {
                widgetGuide();
                return;
            }
            toast("已请求添加，请在系统弹窗里点「添加」");
            // ROM 不弹窗（返回 true 却没反应）时，4 秒后核对一次数量，失败就换一条能落地的路
            main.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (WidgetPush.count(MainActivity.this) <= before) {
                        if (addShortcut()) {
                            toast("已请求把桌面图标放上去，点系统弹窗里的「添加」即可");
                        } else {
                            widgetGuide();
                        }
                    }
                }
            }, 4200);
        } catch (Throwable t) {
            widgetGuide();
        }
    }

    /**
     * 1.2 新增：把「电量 xx%」动态快捷方式固定到桌面。
     *
     * <p>小组件在部分 ROM 上根本没有入口（1.1.3 已两次实证），快捷方式则是系统级能力，
     * 桌面支持率高得多；固定之后图标标题会随电量刷新。</p>
     */
    public boolean addShortcut() {
        return com.batteryscope.app.svc.PinShortcut.request(this);
    }

    /** 所有「放到桌面」的备选路径集中在这一个页面，措辞不再解释系统限制，只讲怎么放上去 */
    public void widgetGuide() {
        final int widgetCount = WidgetPush.count(this);
        final boolean iconPinned = com.batteryscope.app.svc.PinShortcut.pinned(this);
        openSheet(new Sheet(this, "桌面小组件 / 桌面图标",
                "小组件 " + widgetCount + " 个 · 图标" + (iconPinned ? "已固定" : "未固定"))
                .body(new Sheet.Body() {
            @Override
            public void build(final Sheet s) {
                // 1.2.1：先把「现在桌面上有什么」说清楚，再谈怎么加
                GlassCard status = s.card(26, 16);
                status.addView(Ui.tv(this_ctx(), "当前状态", 13.5f, Ui.SEMI, C.text));
                status.addView(s.infoRow("桌面小组件", widgetCount > 0 ? widgetCount + " 个" : "还没有"));
                status.addView(s.infoRow("桌面图标", iconPinned ? "已固定" : "还没有"));
                status.addView(Ui.tv(this_ctx(), "两种都是一样的数据，只是放在桌面上的样子不同；"
                        + "有小组件就不必再放图标。", 10.5f, Ui.REG, C.text3));
                s.add(status, 2);

                GlassCard intro = s.card(26, 16);
                intro.addView(Ui.tv(this_ctx(), "三种放法，总有一种能用", 14, Ui.SEMI, C.text));
                TextView it = s.text("这台手机的「添加小部件」入口只显示小米应用商店的推荐，"
                        + "第三方小部件进不去，所以下面不再只给一种办法。", 11.5f, C.text2);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                ilp.topMargin = Ui.dp(7);
                intro.addView(it, ilp);
                s.add(intro, 8);

                // ① 桌面快捷方式
                GlassCard c1 = s.card(26, 16);
                LinearLayout h1 = Ui.row(this_ctx());
                h1.addView(Ui.tv(this_ctx(), "① 桌面快捷方式", 13.5f, Ui.SEMI, C.text));
                h1.addView(new View(this_ctx()), Ui.lpw(1));
                h1.addView(s.pill("推荐", C.green));
                c1.addView(h1);
                TextView d1 = s.text("确认后桌面上出现一个「电量 56%」的图标，电量变了图标标题也跟着变，"
                        + "点一下直接进概览页。这是系统级能力，绝大多数桌面都支持。", 11.5f, C.text2);
                LinearLayout.LayoutParams d1lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                d1lp.topMargin = Ui.dp(6);
                c1.addView(d1, d1lp);
                c1.addView(s.button("放到桌面", true, new Runnable() {
                    @Override
                    public void run() {
                        closeSheetTop();
                        if (addShortcut()) {
                            toast("已请求，点系统弹窗里的「添加」即可");
                        } else {
                            toast("这条系统路径也不可用，请用第 ② 或第 ③ 种");
                        }
                    }
                }), new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                s.add(c1, 10);

                // ② 系统小部件
                GlassCard c2 = s.card(26, 16);
                c2.addView(Ui.tv(this_ctx(), "② 系统小部件（4×2 圆环）", 13.5f, Ui.SEMI, C.text));
                c2.addView(stepRow(s, "1", "回到桌面，双指捏合或长按空白处", "进入桌面编辑状态"));
                c2.addView(stepRow(s, "2", "点「小部件 / 添加小部件」", "在列表里找「电量圆环」或本应用"));
                c2.addView(stepRow(s, "3", "按住 4×2 圆环拖到桌面", "松手即添加，点按进入应用"));
                c2.addView(s.button("再试一次一键添加", false, new Runnable() {
                    @Override
                    public void run() {
                        closeSheetTop();
                        addWidget();
                    }
                }), new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                s.add(c2, 10);

                // ③ 悬浮胶囊
                GlassCard c3 = s.card(26, 16);
                c3.addView(Ui.tv(this_ctx(), "③ 悬浮胶囊（不占桌面）", 13.5f, Ui.SEMI, C.text));
                TextView d3 = s.text("在屏幕边缘浮一个小胶囊，实时显示电量和功率，"
                        + "不需要桌面留位置，也不需要系统小部件权限。", 11.5f, C.text2);
                LinearLayout.LayoutParams d3lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                d3lp.topMargin = Ui.dp(6);
                c3.addView(d3, d3lp);
                c3.addView(s.button("开启悬浮胶囊", false, new Runnable() {
                    @Override
                    public void run() {
                        closeSheetTop();
                        setOverlay(true);
                    }
                }), new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                s.add(c3, 10);

                // 1.2.1：已经放上去之后，最常问的是「怎么让它立刻更新」，给两个刷新入口
                GlassCard refresh = s.card(26, 16);
                refresh.addView(Ui.tv(this_ctx(), "已经放上去了，想立刻更新", 13.5f, Ui.SEMI, C.text));
                refresh.addView(Ui.tv(this_ctx(), "小组件每分钟自己刷新一次；图标标题在电量变化时自动变。"
                        + "等不及可以手动点一下：", 11.5f, Ui.REG, C.text3));
                LinearLayout rb = Ui.row(this_ctx());
                LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rblp.topMargin = Ui.dp(8);
                rb.addView(s.button("刷新图标标题", false, new Runnable() {
                    @Override
                    public void run() {
                        com.batteryscope.app.svc.PinShortcut.refreshLabel(MainActivity.this);
                        toast("图标标题已刷新");
                    }
                }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                View gap = new View(this_ctx());
                rb.addView(gap, new LinearLayout.LayoutParams(Ui.dp(8),
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                rb.addView(s.button("立即刷新小组件", false, new Runnable() {
                    @Override
                    public void run() {
                        WidgetPush.refresh(MainActivity.this);
                        toast("已推送一次刷新");
                    }
                }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                refresh.addView(rb, rblp);
                s.add(refresh, 10);

                TextView foot = s.text("第 ② 种如果列表里始终没有本应用，说明该 ROM 在桌面侧过滤了第三方小部件 ——"
                        + "这不是应用没装好，用第 ① 种一样能在桌面看到电量。", 11, C.text3);
                s.add(foot, 10);

                s.primaryAction("知道了", new Runnable() {
                    @Override
                    public void run() {
                        s.close();
                    }
                });
            }
        }));
    }

    private void closeSheetTop() {
        if (sheet != null) sheet.closeNow();
    }

    private View stepRow(Sheet s, String no, String title, String sub) {
        LinearLayout r = Ui.row(this);
        r.setPadding(0, Ui.dp(9), 0, Ui.dp(9));
        TextView n = Ui.tv(this, no, 11, Ui.SEMI, 0xFFFFFFFF);
        n.setGravity(android.view.Gravity.CENTER);
        n.setBackground(Shapes.gradient(C.accent, C.accentAlt, 11,
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT));
        r.addView(n, new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
        LinearLayout mid = Ui.column(this);
        mid.setPadding(Ui.dp(10), 0, 0, 0);
        mid.addView(Ui.tv(this, title, 13, Ui.SEMI, C.text));
        TextView sb = Ui.tv(this, sub, 11, Ui.REG, C.text3);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(2);
        mid.addView(sb, slp);
        r.addView(mid, Ui.lpw(1));
        return r;
    }

    /** 设置页的小组件预览：路由到二级页面，改用应用自己的玻璃卡片与按钮 */
    public void previewWidget() {
        Snap s0 = null;
        try {
            s0 = App.repo().lastSample();
        } catch (Throwable ignored) {
        }
        final RemoteViews rv = WidgetPush.build(this, s0);
        final int have = WidgetPush.count(this);
        openSheet(new Sheet(this, "桌面小组件", "4×2 · 圆环电量 · 点按进应用").body(new Sheet.Body() {
            @Override
            public void build(Sheet s) {
                GlassCard pv = s.card(26, 16);
                LinearLayout holder = Ui.column(this_ctx());
                holder.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
                try {
                    View v = rv.apply(this_ctx(), null);
                    holder.addView(v, new LinearLayout.LayoutParams(Ui.dp(300), Ui.dp(132)));
                } catch (Throwable t) {
                    holder.addView(Ui.tv(this_ctx(), "预览渲染失败，桌面仍可正常显示", 12, Ui.REG, C.text3));
                }
                pv.addView(holder);
                TextView cap = s.text("以上与桌面实际显示一致：同一份 RemoteViews、同一套圆角与配色，"
                        + "深色模式会自动换成深色底。", 11.5f, C.text3);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.topMargin = Ui.dp(10);
                pv.addView(cap, clp);
                s.add(pv, 2);

                s.section("状态", null);
                GlassCard st = s.card(24, 16);
                st.addView(s.infoRow("桌面已有", have + " 个"));
                st.addView(s.infoRow("尺寸", "4×2（可横向拉伸）"));
                st.addView(s.infoRow("刷新", "服务运行时 30 秒一次"));
                st.addView(s.infoRow("点按", "打开应用概览页"));
                s.add(st, 8);

                TextView hint = s.text("系统支持时会弹出「添加到桌面」确认框；"
                        + "部分 ROM 会静默拦截这个请求，那就走手动添加的分步引导。", 11.5f, C.text3);
                s.add(hint, 12);

                s.pairActions("添加失败？看引导", new Runnable() {
                    @Override
                    public void run() {
                        closeSheetTop();
                        widgetGuide();
                    }
                }, "添加到桌面", new Runnable() {
                    @Override
                    public void run() {
                        closeSheetTop();
                        addWidget();
                    }
                });
            }
        }));
    }


    /**
     * 按厂商给「怎么激活、怎么保活」的提示。
     *
     * <p>1.2.2：从只覆盖米 OV 华四家，扩到主流 Android 全厂商（三星、魅族、努比亚/红魔、
     * 摩托罗拉、索尼、华硕、联想、中兴、传音、Pixel、Nothing 等），未知品牌走通用说明。
     * 苹果 iOS 不在支持范围（本应用是 Android APK）。</p>
     */
    public String vendorHint() {
        String brand = (Build.MANUFACTURER + "/" + Build.BRAND + "/" + Build.DEVICE).toLowerCase();
        String base = "先用 Root（Magisk/KernelSU 弹窗允许）或 Shizuku（安装后启动服务并授权）激活；"
                + "常规模式下也能查看实时电量、功率、电压、温度与总损耗。";

        if (brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco")) {
            return base + "\nMIUI/HyperOS：开发者选项里必须打开「USB 调试（安全设置）」，否则 Shizuku 起不来；"
                    + "并在「应用管理 → 电量检测系统」允许自启动、关闭省电策略限制。";
        }
        if (brand.contains("oppo") || brand.contains("oneplus") || brand.contains("realme")
                || brand.contains("oplus")) {
            return base + "\nColorOS / realme UI / OxygenOS：开发者选项打开「USB 调试」与「禁止权限监控」；"
                    + "后台保活请在「电池 → 应用耗电管理」允许自启动与后台运行。";
        }
        if (brand.contains("huawei") || brand.contains("honor")) {
            return base + "\n华为/荣耀（EMUI / MagicOS）：应用启动管理设为手动，允许自启动、关联启动与后台活动；"
                    + "开发者选项需开「USB 调试」与「仅充电模式下允许 ADB 调试」。";
        }
        if (brand.contains("vivo") || brand.contains("iqoo")) {
            return base + "\nOriginOS / iQOO：i 管家 → 应用管理 → 权限管理，允许自启动与后台高耗电；"
                    + "开发者选项开启「USB 调试（安全设置）」。";
        }
        if (brand.contains("samsung")) {
            return base + "\nOne UI：设置 → 电池 → 后台使用限制，把本应用加入「从不休眠」；"
                    + "开发者选项打开「USB 调试」，Knox 机型需先允许 ADB。";
        }
        if (brand.contains("meizu")) {
            return base + "\nFlyme：手机管家 → 权限管理，允许后台运行与自启动；开发者选项打开「USB 调试」。";
        }
        if (brand.contains("nubia") || brand.contains("redmagic") || brand.contains("zte")) {
            return base + "\nMyOS / RedMagic OS：设置 → 电量管理，关闭对本应用的智能省电；"
                    + "需要在「开发者选项 → USB 调试」中允许调试授权。";
        }
        if (brand.contains("motorola") || brand.contains("lenovo")) {
            return base + "\nMy UX / ZUI：设置 → 电池 → 应用电池优化，选「不优化」；开发者选项打开「USB 调试」。";
        }
        if (brand.contains("sony")) {
            return base + "\nXperia：设置 → 电池 → 省电优化，把本应用排除；开发者选项打开「USB 调试」。";
        }
        if (brand.contains("asus")) {
            return base + "\nROG UI / ZenUI：设置 → 电池 → 后台管理，选「允许后台运行」；开发者选项打开「USB 调试」。";
        }
        if (brand.contains("tecno") || brand.contains("infinix") || brand.contains("itel")
                || brand.contains("transsion")) {
            return base + "\nHiOS / XOS：设置 → 应用管理 → 本应用 → 省电策略选「无限制」；开发者选项打开「USB 调试」。";
        }
        if (brand.contains("google") || brand.contains("pixel") || brand.contains("nothing")) {
            return base + "\n原生 Android：无需额外保活设置；开发者选项打开「USB 调试」即可，"
                    + "Root 需自行刷入 Magisk / KernelSU。";
        }
        return base + "\n通用 Android：开发者选项打开「USB 调试」，在电池设置里允许本应用后台运行；"
                + "若 dumpsys 明细被系统裁剪，应用排行会退化为粗略归因，总量与实时功耗不受影响。";
    }

    public int statusInset() {
        return topInset;
    }

    /** 底部导航 / 手势条的高度，二级页面的按钮要避开这一条 */
    public int navInset() {
        return navInset;
    }

    // ------------------------------------------------------------- 杂项

    private void requestNotify() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 100);
        }
    }

    public void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
