package com.batteryscope.app.ui;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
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
import android.widget.Toast;

import com.batteryscope.app.App;
import com.batteryscope.app.C;
import com.batteryscope.app.Prefs;
import com.batteryscope.app.Ui;
import com.batteryscope.app.core.Shell;
import com.batteryscope.app.core.RootManager;
import com.batteryscope.app.core.ShizukuBridge;
import com.batteryscope.app.data.Backup;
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
    private final Page[] pages = new Page[4];
    private int cur = 0;
    private int topInset = 0, navInset = 0;
    private int uiGen = 0;
    private int restoreScroll = -1, restoreIndex = -1;
    private final Handler main = new Handler(Looper.getMainLooper());

    private int themeGen = 0;
    private ImageView veil;
    private Bitmap veilShot;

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
        C.applyTheme(Prefs.themeMode());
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
        if (Prefs.themeMode() == mode) {
            C.applyTheme(mode);
            return;
        }
        final int keep = cur;
        final int keepScroll = pages[cur] != null ? pages[cur].getScrollY() : 0;
        final int gen = ++themeGen;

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
                        // 等重建这一帧真正画出来，再开始淡出，避免"新旧同屏"
                        postFrame(new Runnable() {
                            @Override
                            public void run() {
                                if (gen != themeGen) return;
                                fadeVeil();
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

    // ------------------------------------------------------------- 换肤蒙层

    private void attachVeil(Bitmap shot) {
        purgeVeils();
        ImageView v = new ImageView(this);
        v.setScaleType(ImageView.ScaleType.FIT_XY);
        v.setImageBitmap(shot);
        v.setTag("theme-veil");
        v.setClickable(false);
        v.setFocusable(false);
        // 静态位图 + 硬件层：淡出只是贴图透明度变化，不参与重绘
        v.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        if (windowRoot != null) {
            windowRoot.addView(v, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        veil = v;
        veilShot = shot;
    }

    private void fadeVeil() {
        final ImageView v = veil;
        final Bitmap shot = veilShot;
        veil = null;
        veilShot = null;
        if (v == null) {
            recycle(shot);
            return;
        }
        v.animate().alpha(0f).setDuration(300)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.1f))
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        dropVeil(v);
                        recycle(shot);
                    }
                }).start();
        // 兜底：动画被打断（退到后台 / 被新换肤取消）也要移除，否则会挡住整个界面
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                dropVeil(v);
                recycle(shot);
            }
        }, 700);
    }

    private void dropVeil(ImageView v) {
        try {
            v.animate().cancel();
            if (v.getParent() instanceof ViewGroup) {
                ((ViewGroup) v.getParent()).removeView(v);
            }
            v.setImageDrawable(null);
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
            if (v instanceof ImageView && "theme-veil".equals(v.getTag())) {
                dropVeil((ImageView) v);
            }
        }
    }

    private Bitmap snapshot() {
        purgeVeils();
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
        toast("正在导出 HTML…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String path;
                try {
                    path = HtmlExport.write(MainActivity.this);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            toast("已导出：" + path);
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
        }, "html-export").start();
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

    // ------------------------------------------------------------- 桌面小组件

    public void addWidget() {
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        if (Build.VERSION.SDK_INT < 26 || !m.isRequestPinAppWidgetSupported()) {
            toast("请长按桌面 →「小部件」→ 电量圆环 拖到桌面");
            return;
        }
        ComponentName cn = WidgetPush.component(this);
        try {
            boolean ok = m.requestPinAppWidget(cn, null, null);
            toast(ok ? "请在系统弹窗里确认添加" : "请长按桌面 →「小部件」→ 电量圆环 拖到桌面");
        } catch (Throwable t) {
            toast("请长按桌面 →「小部件」→ 电量圆环 拖到桌面");
        }
    }

    /** 设置页的小组件预览：把 RemoteViews 在本机渲染出来看一眼，确认和桌面一致 */
    public void previewWidget() {
        Snap s = null;
        try {
            s = App.repo().lastSample();
        } catch (Throwable ignored) {
        }
        RemoteViews rv = WidgetPush.build(this, s);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(16);
        wrap.setPadding(pad, pad, pad, pad);
        try {
            View v = rv.apply(this, null);
            wrap.addView(v, new LinearLayout.LayoutParams(Ui.dp(320), Ui.dp(132)));
        } catch (Throwable t) {
            wrap.addView(Ui.tv(this, "预览失败", 13, Ui.REG, C.text2));
        }
        new AlertDialog.Builder(this)
                .setTitle("桌面小组件预览")
                .setView(wrap)
                .setNegativeButton("关闭", null)
                .setPositiveButton("添加到桌面", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        addWidget();
                    }
                }).show();
    }

    public String vendorHint() {
        String brand = (Build.MANUFACTURER + "/" + Build.BRAND).toLowerCase();
        String base = "先用 Root（Magisk/KernelSU 弹窗允许）或 Shizuku（安装后启动服务并授权）激活；"
                + "未激活时也能查看实时电量、功率、电压、温度与总损耗。";
        if (brand.contains("oppo") || brand.contains("oneplus") || brand.contains("realme")
                || brand.contains("oplus")) {
            return base + "\nColorOS/realme UI：设置 → 关于本机 → 版本信息，连点版本号开启开发者模式；"
                    + "在「其他设置 → 开发者选项」打开「USB 调试」与「禁止权限监控」。"
                    + "后台保活请在「电池 → 应用耗电管理」中允许自启动与后台运行。";
        }
        if (brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco")) {
            return base + "\nMIUI/HyperOS：开发者选项里必须打开「USB 调试（安全设置）」，否则 Shizuku 起不来；"
                    + "并在「应用管理 → 电量检测系统」允许自启动、关闭省电策略限制。";
        }
        if (brand.contains("vivo") || brand.contains("iqoo")) {
            return base + "\niQOO/vivo：i 管家 → 应用管理 → 权限管理，允许自启动与后台高耗电；"
                    + "开发者选项开启「USB 调试（安全设置）」。";
        }
        if (brand.contains("huawei") || brand.contains("honor")) {
            return base + "\n华为/荣耀：应用启动管理中设为手动管理，允许自启动、关联启动与后台活动；"
                    + "开发者选项需开启「USB 调试」与「仅充电模式下允许 ADB 调试」。";
        }
        return base + "\n若 dumpsys 明细被系统裁剪，应用排行会退化为粗略归因，总量与实时功耗不受影响。";
    }

    public int statusInset() {
        return topInset;
    }

    // ------------------------------------------------------------- 杂项

    private void requestNotify() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 100);
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
