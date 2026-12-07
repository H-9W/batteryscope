package com.batteryscope.app;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import com.batteryscope.app.data.BatteryReader;
import com.batteryscope.app.data.Db;
import com.batteryscope.app.data.Repo;

public class App extends Application {

    private static App inst;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        Prefs.init(this);
        C.applyTheme(0);   // 1.3.5：不再提供主题切换，固定浅色
        BatteryReader.startFastSampler(this);
        // 1.3.1：启动空闲时预热 Shizuku（binder 与权限），首帧采样不用再等
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        com.batteryscope.app.core.ShizukuBridge.warmUp();
                    }
                }, "shizuku-warm").start();
            }
        }, 900);
    }

    public static App ctx() {
        return inst;
    }

    public static Handler main() {
        return MAIN;
    }

    public static Db db() {
        return Db.get(inst);
    }

    public static Repo repo() {
        return Repo.get(inst);
    }
}
