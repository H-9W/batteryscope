package com.batteryscope.app.svc;

import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/**
 * 小组件「一键添加」的结果回调（1.1.3）。
 *
 * requestPinAppWidget 的 successCallback 会在用户点「添加」之后回一条广播，
 * 里面带着 EXTRA_APPWIDGET_ID。拿到就立刻推一次数据，并把结果告诉用户 ——
 * 1.1.2 只是发完请求就 toast，用户根本不知道到底加没加上。
 */
public class PinReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent i) {
        if (i == null) return;
        if (PinShortcut.PIN_ACTION.equals(i.getAction())) {
            try {
                Toast.makeText(c.getApplicationContext(), "已放到桌面，图标会显示当前电量",
                        Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {
            }
            try {
                PinShortcut.refreshLabel(c.getApplicationContext());
            } catch (Throwable ignored) {
            }
            return;
        }
        int id = i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1);
        // 先按当前数据画一遍，不等系统 30 分钟的默认节拍
        try {
            WidgetPush.refresh(c.getApplicationContext());
        } catch (Throwable ignored) {
        }
        String msg = id >= 0 ? "小组件已添加到桌面" : "小组件已添加";
        try {
            Toast.makeText(c.getApplicationContext(), msg, Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
        }
    }
}
