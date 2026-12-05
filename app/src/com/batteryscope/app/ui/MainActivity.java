package com.batteryscope.app.ui;

import android.Manifest;
import android.app.Activity;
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
import android.widget.Toast;

import com.batteryscope.app.App;
import com.batteryscope.app.C;
import com.batteryscope.app.Prefs;
import com.batteryscope.app.Ui;
import com.batteryscope.app.core.Shell;
import com.batteryscope.app.core.ShizukuBridge;
import com.batteryscope.app.data.CsvExport;
import com.batteryscope.app.svc.MonitorService;
import com.batteryscope.app.svc.OverlayCapsule;

public class MainActivity extends Activity {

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

        setContentView(root);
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

        int scroll = (restoreIndex == index && restoreScroll >= 0) ? restoreScroll : 0;
        restoreIndex = -1;
        restoreScroll = -1;

        target.setVisibility(View.VISIBLE);
        content.bringChildToFront(target);
        target.scrollTo(0, scroll);
        target.setAlpha(0f);
        target.setTranslationY(Ui.dpf(12));
        target.animate().alpha(1f).translationY(0f).setDuration(220)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();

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
        }, 240);
        if (scrollKeep > 0) {
            main.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (cur == index) target.scrollTo(0, scrollKeep);
                }
            }, 430);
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

    /** 空闲时预建其余页面，之后切页零构建成本 */
    private void schedulePrebuild() {
        final int gen = uiGen;
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (gen != uiGen) return;
                for (int i = 0; i < 4; i++) {
                    if (pages[i] == null) {
                        ensurePage(i);
                        main.postDelayed(this, 800);
                        return;
                    }
                }
            }
        }, 1100);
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
    }

    @Override
    protected void onPause() {
        super.onPause();
        main.removeCallbacks(ticker);
        if (Prefs.overlay() && Settings.canDrawOverlays(this)
                && !isFinishing()) {
            OverlayCapsule.show(getApplicationContext());
        }
    }

    // ------------------------------------------------------------- 交互能力

    public void applyThemeMode(int mode) {
        int old = Prefs.themeMode();
        if (old == mode) {
            C.applyTheme(mode);
            return;
        }
        // 先拍旧界面的快照（此时还是旧配色），再换色重建
        Bitmap shot = snapshot();
        Prefs.themeMode(mode);
        C.applyTheme(mode);
        rebuildUi(shot);
    }

    /** 就地换肤：重建视图树而不是 recreate Activity，切换更跟手 */
    private void rebuildUi(Bitmap shot) {
        main.removeCallbacks(ticker);
        uiGen++;
        int keepIndex = cur;
        int keepScroll = (pages[cur] != null) ? pages[cur].getScrollY() : 0;

        for (int i = 0; i < pages.length; i++) pages[i] = null;
        buildUi();
        applySystemBars();
        if (bg != null) bg.rebuild();
        if (topInset > 0 || navInset > 0) applyInsets();

        restoreIndex = keepIndex;
        restoreScroll = keepScroll;
        switchTo(keepIndex);

        if (shot != null) {
            final ImageView veil = new ImageView(this);
            veil.setScaleType(ImageView.ScaleType.FIT_XY);
            veil.setImageBitmap(shot);
            veil.setTag("theme-veil");
            final FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            root.addView(veil, vlp);
            veil.animate().alpha(0f).setDuration(280)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            dropVeil(root, veil);
                        }
                    }).start();
            // 兜底：动画被打断（退到后台/被新转场取消）也一定要移除，否则会挡住整个界面
            main.postDelayed(new Runnable() {
                @Override
                public void run() {
                    dropVeil(root, veil);
                }
            }, 420);
        } else {
            root.setAlpha(0f);
            root.animate().alpha(1f).setDuration(200).start();
        }
        schedulePrebuild();
        main.postDelayed(ticker, 700);
    }

    private static void dropVeil(FrameLayout parent, ImageView veil) {
        try {
            veil.animate().cancel();
            if (veil.getParent() == parent) parent.removeView(veil);
            veil.setImageDrawable(null);
        } catch (Throwable ignored) {
        }
    }

    /** 清掉可能残留的换肤快照层，避免盖住新界面 */
    private void purgeVeils() {
        if (root == null) return;
        for (int i = root.getChildCount() - 1; i >= 0; i--) {
            View v = root.getChildAt(i);
            if (v instanceof ImageView && "theme-veil".equals(v.getTag())) {
                dropVeil(root, (ImageView) v);
            }
        }
    }

    private Bitmap snapshot() {
        purgeVeils();
        try {
            int w = root.getWidth(), h = root.getHeight();
            if (w <= 0 || h <= 0) return null;
            Bitmap bmp = Bitmap.createBitmap(w / 2, h / 2, Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(bmp);
            c.scale(0.5f, 0.5f);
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
                        toast(ok ? "Root 通道已就绪" : "未获得 Root 授权，请确认 Magisk/KernelSU 已允许本应用");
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

    public void exportCsv() {
        toast("正在导出…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String path;
                try {
                    path = CsvExport.write(MainActivity.this);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            toast("已导出：" + path);
                        }
                    });
                } catch (Throwable t) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            toast("导出失败：" + t.getMessage());
                        }
                    });
                }
            }
        }, "csv").start();
    }

    public void clearData() {
        App.repo().clearAll();
        refreshAll.run();
        toast("数据已清空");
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
