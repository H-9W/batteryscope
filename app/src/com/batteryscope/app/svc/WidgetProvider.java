package com.batteryscope.app.svc;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;

/** 桌面小组件入口：系统刷新、添加、改尺寸时都只是让 WidgetPush 重画一遍 */
public class WidgetProvider extends AppWidgetProvider {

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        WidgetPush.refresh(c);
    }

    @Override
    public void onEnabled(Context c) {
        WidgetPush.refresh(c);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) {
        WidgetPush.refresh(c);
    }
}
