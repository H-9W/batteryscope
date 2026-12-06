package com.batteryscope.app.core;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import java.util.List;

/**
 * Root 管理器跳转（1.0.3）。
 * 设备已刷 Root（KernelSU / KernelSU Next / SukiSU / Magisk / APatch）但本应用还没被允许时，
 * 点击「检测并激活」要直接把用户带到管理器的超级用户页，而不是只弹一句「未检测到 Root」。
 */
public final class RootManager {

    /** 已适配的管理器：包名 → 超级用户页的 Activity（不确定时留空，用启动入口） */
    private static final String[][] MANAGERS = {
            {"me.weishu.kernelsu", ""},        // KernelSU
            {"com.sukisu.ultra", ""},          // SukiSU Ultra
            {"com.sukisu.legacy", ""},         // SukiSU（旧包名）
            {"com.rifsx.ksu", ""},             // KernelSU Next
            {"com.topjohnwu.magisk", "com.topjohnwu.magisk.ui.MainActivity"},
            {"me.bmax.apatch", ""},
            {"eu.chainfire.supersu", ""},
            {"com.kingroot.kinguser", ""},
    };

    /** 认不出来的管理器，用这些关键词兜底识别 */
    private static final String[] KEYWORDS = {
            "kernelsu", "sukisu", "magisk", "apatch", "supersu", "ksu",
    };

    private RootManager() {
    }

    public static String installedPkg(Activity a) {
        if (a == null) return null;
        try {
            PackageManager pm = a.getPackageManager();
            for (String[] m : MANAGERS) {
                if (pm.getLaunchIntentForPackage(m[0]) != null) return m[0];
            }
            // 兜底：遍历已安装应用，按包名关键词找 Root 管理器（新分支改包名也能认出来）
            List<PackageInfo> all = pm.getInstalledPackages(0);
            if (all != null) {
                for (PackageInfo pi : all) {
                    if (pi == null || pi.packageName == null) continue;
                    String p = pi.packageName.toLowerCase();
                    for (String k : KEYWORDS) {
                        if (p.contains(k) && pm.getLaunchIntentForPackage(pi.packageName) != null) {
                            return pi.packageName;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static String displayName(String pkg) {
        if (pkg == null) return "Root 管理器";
        if (pkg.startsWith("me.weishu")) return "KernelSU";
        if (pkg.startsWith("com.sukisu")) return "SukiSU";
        if (pkg.startsWith("com.rifsx")) return "KernelSU Next";
        if (pkg.startsWith("com.topjohnwu")) return "Magisk";
        if (pkg.startsWith("me.bmax")) return "APatch";
        if (pkg.startsWith("eu.chainfire")) return "SuperSU";
        return "Root 管理器";
    }

    /**
     * 打开管理器到超级用户页。
     * @return 是否成功拉起（没有装任何管理器时返回 false，由调用方给安装引导）
     */
    public static boolean openSuperUser(Activity a) {
        if (a == null) return false;
        String pkg = installedPkg(a);
        if (pkg == null) return false;
        try {
            Intent i = null;
            for (String[] m : MANAGERS) {
                if (pkg.equals(m[0]) && m[1].length() > 0) {
                    i = new Intent();
                    i.setClassName(m[0], m[1]);
                    break;
                }
            }
            if (i == null) i = a.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(i);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
