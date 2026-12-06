package com.batteryscope.app.svc;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.os.Build;

import com.batteryscope.app.R;
import com.batteryscope.app.data.Repo;
import com.batteryscope.app.data.Snap;
import com.batteryscope.app.ui.MainActivity;

import java.util.Collections;
import java.util.List;

/**
 * 「放到桌面」的备用通道（1.2）。
 *
 * <p>1.1.3 已经证明：HyperOS / MIUI 的桌面在「添加小部件」入口里只给小米应用商店的推荐画廊，
 * 第三方 widget provider 注册得再正确也进不去，requestPinAppWidget 更是返回 true 却什么都不弹。
 * 所以这一版补一条一定能落地的路：<b>动态桌面快捷方式</b>。系统桌面普遍支持
 * {@code requestPinShortcut}，用户点确认后桌面上会出现本应用图标，图标下面的文字随电量更新
 * （如「电量 56%」），点按直接进概览页 —— 对用户来说，这就是「桌面上有一个能看电量的东西」。</p>
 */
public final class PinShortcut {

    public static final String ID = "battery_dock";
    public static final String PIN_ACTION = "com.batteryscope.app.PIN_SHORTCUT";

    private PinShortcut() {
    }

    public static boolean supported(Context c) {
        if (Build.VERSION.SDK_INT < 26) return false;
        try {
            ShortcutManager sm = (ShortcutManager) c.getSystemService(Context.SHORTCUT_SERVICE);
            return sm != null && sm.isRequestPinShortcutSupported();
        } catch (Throwable t) {
            return false;
        }
    }

    private static String label(Context c) {
        int pct;
        try {
            Snap s = Repo.get(c).lastSample();
            pct = s != null ? (int) Math.round(s.levelPct()) : -1;
        } catch (Throwable t) {
            pct = -1;
        }
        return pct >= 0 ? "电量 " + pct + "%" : "电量检测";
    }

    /** 组装快捷方式（图标沿用应用图标，标题带当前电量） */
    public static ShortcutInfo info(Context c, String label) {
        Intent launch = new Intent(c, MainActivity.class);
        launch.setAction(Intent.ACTION_MAIN);
        launch.addCategory(Intent.CATEGORY_LAUNCHER);
        launch.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return new ShortcutInfo.Builder(c, ID)
                .setShortLabel(label)
                .setLongLabel("电量检测系统 · 实时功率与耗电排行")
                .setIcon(Icon.createWithResource(c, R.mipmap.ic_launcher))
                .setIntent(launch)
                .build();
    }

    /** 让快捷方式先成为「已存在的动态快捷方式」，否则 requestPinShortcut 会失败 */
    private static boolean ensure(Context c) {
        try {
            ShortcutManager sm = (ShortcutManager) c.getSystemService(Context.SHORTCUT_SERVICE);
            if (sm == null) return false;
            ShortcutInfo si = info(c, label(c));
            List<ShortcutInfo> cur = sm.getDynamicShortcuts();
            boolean exists = false;
            if (cur != null) {
                for (ShortcutInfo s : cur) {
                    if (ID.equals(s.getId())) exists = true;
                }
            }
            if (exists) {
                sm.updateShortcuts(Collections.singletonList(si));
            } else {
                sm.setDynamicShortcuts(Collections.singletonList(si));
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 请求把快捷方式固定到桌面。
     *
     * @return true = 系统已受理（会弹「添加到桌面」确认框）；false = 这条 ROM 不支持
     */
    public static boolean request(Context c) {
        if (!supported(c)) return false;
        try {
            ShortcutManager sm = (ShortcutManager) c.getSystemService(Context.SHORTCUT_SERVICE);
            if (sm == null || !ensure(c)) return false;
            Intent cb = new Intent(c, PinReceiver.class).setAction(PIN_ACTION);
            PendingIntent pi = PendingIntent.getBroadcast(c, 1, cb,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            return sm.requestPinShortcut(info(c, label(c)), pi.getIntentSender());
        } catch (Throwable t) {
            return false;
        }
    }

    /** 1.2.1：桌面图标到底固定上没有，给设置页一个确定的状态 */
    public static boolean pinned(Context c) {
        if (Build.VERSION.SDK_INT < 26) return false;
        try {
            ShortcutManager sm = (ShortcutManager) c.getSystemService(Context.SHORTCUT_SERVICE);
            if (sm == null) return false;
            for (ShortcutInfo s : sm.getPinnedShortcuts()) {
                if (ID.equals(s.getId())) return true;
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 电量变化时刷新桌面图标标题（无需重新固定，桌面会自动更新） */
    public static void refreshLabel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            ShortcutManager sm = (ShortcutManager) c.getSystemService(Context.SHORTCUT_SERVICE);
            if (sm == null) return;
            List<ShortcutInfo> cur = sm.getDynamicShortcuts();
            if (cur == null || cur.isEmpty()) return;
            String l = label(c);
            for (ShortcutInfo s : cur) {
                if (ID.equals(s.getId())) {
                    if (!l.contentEquals(s.getShortLabel())) {
                        sm.updateShortcuts(Collections.singletonList(info(c, l)));
                    }
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
