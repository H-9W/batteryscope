package com.batteryscope.app.core;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.IBinder;

import java.lang.reflect.Constructor;

import moe.shizuku.server.IShizukuService;
import rikka.shizuku.Shizuku;
import rikka.shizuku.ShizukuRemoteProcess;
import rikka.shizuku.SystemServiceHelper;

/** Shizuku 13.x 客户端封装（rikka.shizuku:api 13.1.5） */
public final class ShizukuBridge {

    public static final int REQ_PERMISSION = 0x5A17;

    /** 设备上可能出现的 Shizuku 管理器包名（含旧版 / 重定向版） */
    private static final String[] MANAGER_PKGS = {
            "moe.shizuku.privileged.api",
            "moe.shizuku.redirect",
            "moe.shizuku.privileged",
    };

    private static boolean binderDead = false;
    private static volatile int permCache = -2;      // -2 未知，转成 cacheAt 计时
    private static volatile long permCacheAt = 0;
    private static IShizukuService svc;
    private static Object svcToken;
    /** 1.3.1：最近一次失败原因，设置页直接显示，不用连 logcat 才看得出来 */
    private static volatile String lastError = "";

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
        long now = System.currentTimeMillis();
        if (now - permCacheAt < 800L) return permCache == PackageManager.PERMISSION_GRANTED;
        boolean ok = false;
        try {
            ok = Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            ok = false;
        }
        permCache = ok ? PackageManager.PERMISSION_GRANTED : PackageManager.PERMISSION_DENIED;
        permCacheAt = now;
        return ok;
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
                    svc = null;
                    svcToken = null;
                    permCacheAt = 0;
                    if (onBinderAlive != null) onBinderAlive.run();
                }
            });
            Shizuku.addBinderDeadListener(new Shizuku.OnBinderDeadListener() {
                @Override
                public void onBinderDead() {
                    binderDead = true;
                    svc = null;
                    svcToken = null;
                    permCacheAt = 0;
                    Shell.setNone("Shizuku 服务已断开");
                }
            });
            Shizuku.addRequestPermissionResultListener(new Shizuku.OnRequestPermissionResultListener() {
                @Override
                public void onRequestPermissionResult(int requestCode, int grantResult) {
                    if (requestCode != REQ_PERMISSION) return;
                    permCacheAt = 0;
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
            return SystemServiceHelper.getSystemService(name);
        } catch (Throwable t) {
            return null;
        }
    }

    public static boolean isBinderDead() {
        return binderDead;
    }

    /**
     * 拿到 Shizuku 服务本体（binder 复用，不再每次 asInterface）。
     * 数据通道优化的关键：所有远程命令都走这一个 binder。
     */
    public static IShizukuService service() {
        try {
            IBinder b = Shizuku.getBinder();
            if (b == null) {
                svc = null;
                svcToken = null;
                return null;
            }
            if (svc != null && svcToken == b && b.isBinderAlive()) return svc;
            svc = IShizukuService.Stub.asInterface(b);
            svcToken = b;
            return svc;
        } catch (Throwable t) {
            svc = null;
            svcToken = null;
            return null;
        }
    }

    /**
     * 用 Shizuku 服务起一个远程进程（本质上是 shell 身份 fork 出来的 sh），
     * 可以像普通 Process 一样流式读取 stdout —— 常驻实时采样、批量只读命令都靠它，
     * 避免每次 dumpsys 都走 binder dump 的整包序列化。
     */
    public static Process newProcess(String[] cmd) {
        // 1.3.1：binder 刚起/刚死的时候偶发拿不到服务，短退避重试两次再放弃，
        // 比让实时流空转一轮（下一帧才发现要重连）快得多
        for (int attempt = 0; attempt < 2; attempt++) {
            Process p = tryNewProcess(cmd);
            if (p != null) return p;
            try {
                Thread.sleep(260L * (attempt + 1));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }

    private static Process tryNewProcess(String[] cmd) {
        try {
            if (!alive()) {
                lastError = "Shizuku 服务未运行";
                return null;
            }
            if (!hasPermission()) {
                lastError = "还没有授予 Shizuku 权限";
                return null;
            }
            IShizukuService s = service();
            if (s == null) {
                lastError = "拿不到 Shizuku 服务句柄";
                return null;
            }
            Object rp = s.newProcess(cmd, null, null);
            if (rp == null) {
                lastError = "远程进程没有创建成功";
                return null;
            }
            Constructor<ShizukuRemoteProcess> ctor =
                    ShizukuRemoteProcess.class.getDeclaredConstructor(
                            Class.forName("moe.shizuku.server.IRemoteProcess"));
            ctor.setAccessible(true);
            lastError = "";
            return ctor.newInstance(rp);
        } catch (Throwable t) {
            lastError = "远程进程异常：" + t.getClass().getSimpleName();
            return null;
        }
    }

    public static String lastError() {
        return lastError;
    }

    /** 服务端版本（Shizuku 管理器那边报的），设置页用来判断是不是老管理器 */
    public static int serverVersion() {
        try {
            return Shizuku.getVersion();
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * 预热：应用启动时摸一次 binder 与权限。
     * 1.3.1 之前第一次采样往往要等半秒（binder 首次 asInterface + 权限查询），
     * 现在放到启动后的空闲帧里先做掉。
     */
    public static void warmUp() {
        if (!classPresent() || !alive()) return;
        hasPermission();
        service();
    }

    /** 打开 Shizuku 管理器（包名按设备实际安装的来，写死一个包名在多数机型上打不开） */
    public static boolean openManager(Activity a) {
        if (a == null) return false;
        try {
            PackageManager pm = a.getPackageManager();
            for (String pkg : MANAGER_PKGS) {
                Intent i = pm.getLaunchIntentForPackage(pkg);
                if (i != null) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    a.startActivity(i);
                    return true;
                }
            }
            Intent market = new Intent(Intent.ACTION_VIEW,
                    android.net.Uri.parse("market://details?id=moe.shizuku.privileged.api"));
            market.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(market);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean managerInstalled(Activity a) {
        try {
            PackageManager pm = a.getPackageManager();
            for (String pkg : MANAGER_PKGS) {
                if (pm.getLaunchIntentForPackage(pkg) != null) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
