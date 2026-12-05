package com.batteryscope.app.svc;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            MonitorService.ensureRunning(context);
        } catch (Throwable ignored) {
        }
    }
}
