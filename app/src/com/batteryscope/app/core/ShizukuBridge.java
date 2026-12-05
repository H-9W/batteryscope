package com.batteryscope.app.core;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.IBinder;

import rikka.shizuku.Shizuku;
import rikka.shizuku.SystemServiceHelper;

/** Shizuku 13.x 客户端封装（rikka.shizuku:api 13.1.5） */
public final class ShizukuBridge {

    public static final int REQ_PERMISSION = 0x5A17;

    private static boolean binderDead = false;

    private ShizukuBridge() {
    }

    public static boolean classPresent() {
        try {
            Class.forName("rikka.shizuku.Shizuku");
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean alive() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    public static int version() {
        try {
            return Shizuku.getVersion();
        } catch (Throwable t) {
            return 0;
        }
    }

    public static boolean hasPermission() {
        try {
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean shouldShowRationale() {
        try {
            return Shizuku.shouldShowRequestPermissionRationale();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean requestPermission() {
        try {
            Shizuku.requestPermission(REQ_PERMISSION);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public interface PermissionCallback {
        void onResult(boolean granted);
    }

    private static PermissionCallback pending;

    public static void awaitResult(PermissionCallback cb) {
        pending = cb;
    }

    public static void attachListeners(final Runnable onBinderAlive) {
        try {
            Shizuku.addBinderReceivedListenerSticky(new Shizuku.OnBinderReceivedListener() {
                @Override
                public void onBinderReceived() {
                    binderDead = false;
                    if (onBinderAlive != null) onBinderAlive.run();
                }
            });
            Shizuku.addBinderDeadListener(new Shizuku.OnBinderDeadListener() {
                @Override
                public void onBinderDead() {
                    binderDead = true;
                    Shell.setNone("Shizuku 服务已断开");
                }
            });
            Shizuku.addRequestPermissionResultListener(new Shizuku.OnRequestPermissionResultListener() {
                @Override
                public void onRequestPermissionResult(int requestCode, int grantResult) {
                    if (requestCode != REQ_PERMISSION) return;
                    boolean granted = grantResult == PackageManager.PERMISSION_GRANTED;
                    PermissionCallback cb = pending;
                    pending = null;
                    if (cb != null) cb.onResult(granted);
                }
            });
        } catch (Throwable ignored) {
        }
    }

    public static IBinder systemService(String name) {
        try {
            if (!alive() || !hasPermission()) return null;
            IBinder b = SystemServiceHelper.getSystemService(name);
            if (b == null) return null;
            return b;
        } catch (Throwable t) {
            return null;
        }
    }

    public static boolean isBinderDead() {
        return binderDead;
    }

    public static void openManager(Activity a) {
        try {
            android.content.Intent i = a.getPackageManager()
                    .getLaunchIntentForPackage("moe.shizuku.redirect");
            if (i != null) a.startActivity(i);
        } catch (Throwable ignored) {
        }
    }
}
