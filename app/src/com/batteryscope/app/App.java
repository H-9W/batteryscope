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
        C.applyTheme(Prefs.themeMode());
        BatteryReader.startFastSampler(this);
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
