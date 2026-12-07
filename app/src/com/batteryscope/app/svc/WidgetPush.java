package com.batteryscope.app.svc;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.widget.RemoteViews;

import com.batteryscope.app.C;
import com.batteryscope.app.Prefs;
import com.batteryscope.app.R;
import com.batteryscope.app.Ui;
import com.batteryscope.app.data.BatteryReader;
import com.batteryscope.app.data.Repo;
import com.batteryscope.app.data.Snap;
import com.batteryscope.app.ui.MainActivity;

import java.time.LocalDate;
import java.util.Locale;

/**
 * 桌面小组件（1.1）：4×2，左边圆环电量，右边状态 / 功率与温度 / 今日损耗。
 *
 * 圆环直接画成位图塞进 RemoteViews —— 系统桌面进程不能跑我们的自定义 View，
 * 只能给静态图，所以每次刷新重画一张 88dp 的位图（体积几 KB，代价可以忽略）。
 * 前台服务运行时每 30 秒推一次；服务没开时退回系统默认的 30 分钟节拍。
 */
public final class WidgetPush {

    private WidgetPush() {
    }

    public static ComponentName component(Context c) {
        return new ComponentName(c, WidgetProvider.class);
    }

    public static void refresh(Context c) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(component(c));
            if (ids == null || ids.length == 0) {
                PinShortcut.refreshLabel(c);
                return;
            }
            Snap s = current(c);
            for (int id : ids) m.updateAppWidget(id, build(c, s));
            PinShortcut.refreshLabel(c);
        } catch (Throwable ignored) {
        }
    }

    /** 屏幕上有几只小组件（设置页据此提示"已添加/未添加"） */
    public static int count(Context c) {
        try {
            int[] ids = AppWidgetManager.getInstance(c).getAppWidgetIds(component(c));
            return ids == null ? 0 : ids.length;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 优先用最近 5 分钟内的采样，避免每次刷新都去读一遍 sysfs */
    private static Snap current(Context c) {
        try {
            Snap s = Repo.get(c).lastSample();
            if (s != null && System.currentTimeMillis() - s.ts < 5 * 60 * 1000L) return s;
            Ui.init(c);
            return new BatteryReader(c).read(false);
        } catch (Throwable t) {
            return null;
        }
    }

    public static RemoteViews build(Context c, Snap s) {
        boolean dark = isDark(c);
        Ui.init(c);
        RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget);
        int level = s == null ? 0 : (int) Math.round(s.levelPct());
        boolean charging = s != null && s.charging;
        boolean plugged = s != null && s.plugged;

        rv.setImageViewBitmap(R.id.w_ring, ring(c, level, charging, dark));
        rv.setInt(R.id.w_root, "setBackgroundResource",
                dark ? R.drawable.widget_bg_dark : R.drawable.widget_bg_light);

        int cTitle = dark ? 0xFFF3F5FA : 0xFF0F1115;
        int cSub = dark ? 0xFFA9AFC0 : 0xFF5C6270;
        int cFoot = dark ? 0xFF737A8A : 0xFF8A909C;
        int cGreen = dark ? 0xFF2BD9B0 : 0xFF11BE9A;
        int cBlue = dark ? 0xFF5B8CFF : 0xFF2B62FF;
        int cDim = dark ? 0xFF737A8A : 0xFF8A909C;

        String title, pill, sub, foot;
        int pillColor, pillRes;
        if (s == null) {
            title = "--";
            pill = "待启动";
            pillColor = cDim;
            pillRes = dark ? R.drawable.widget_pill_dim_dark : R.drawable.widget_pill_dim;
            sub = "打开应用后开始采集";
            foot = "电量 · 功率 · 温度";
        } else {
            title = level + "%";
            if (charging) {
                pill = level >= 100 ? "已充满" : "充电中";
                pillColor = cGreen;
                pillRes = dark ? R.drawable.widget_pill_green_dark : R.drawable.widget_pill_green;
            } else if (plugged) {
                pill = "已接入";
                pillColor = cBlue;
                pillRes = dark ? R.drawable.widget_pill_blue_dark : R.drawable.widget_pill_blue;
            } else {
                pill = "放电中";
                pillColor = cBlue;
                pillRes = dark ? R.drawable.widget_pill_blue_dark : R.drawable.widget_pill_blue;
            }
            sub = com.batteryscope.app.Fmt.power(Math.abs(s.watt()))
                    + " · " + String.format(Locale.US, "%.1f℃", s.tempTenth / 10.0);
            double today = 0;
            try {
                today = Repo.get(c).dayBar(LocalDate.now()).mah;
            } catch (Throwable ignored) {
            }
            if (charging) {
                // 充电时"今日损耗"必然接近 0，改成显示这次已经充进去多少
                double cur = 0;
                try {
                    Repo.ChargeRec o = Repo.get(c).openCharge();
                    if (o != null) cur = o.mah;
                } catch (Throwable ignored) {
                }
                foot = cur > 0 ? "本次已充 " + com.batteryscope.app.Fmt.mah(cur)
                        : "正在记录本次充电";
            } else {
                foot = today > 0
                        ? "今日损耗 " + com.batteryscope.app.Fmt.mah(today)
                        : "今日暂无放电";
            }
        }

        rv.setTextViewText(R.id.w_title, title);
        rv.setTextViewText(R.id.w_pill, pill);
        rv.setTextViewText(R.id.w_sub, sub);
        rv.setTextViewText(R.id.w_foot, foot);
        rv.setTextColor(R.id.w_title, cTitle);
        rv.setTextColor(R.id.w_sub, cSub);
        rv.setTextColor(R.id.w_foot, cFoot);
        rv.setTextColor(R.id.w_pill, pillColor);
        rv.setInt(R.id.w_pill, "setBackgroundResource", pillRes);

        Intent i = new Intent(c, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        rv.setOnClickPendingIntent(R.id.w_root, pi);
        return rv;
    }

    private static boolean isDark(Context c) {
        // 1.3.5：主题切换已移除，界面固定浅色，小组件跟着用浅色
        return false;
    }

    // ---------------------------------------------------------------- 画圆环

    private static Bitmap ring(Context c, int level, boolean charging, boolean dark) {
        int dp = Ui.dp(88);
        int px = Math.max(120, dp * 2);
        Bitmap bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        float stroke = px * 0.086f;
        float inset = stroke / 2f + px * 0.06f;
        RectF r = new RectF(inset, inset, px - inset, px - inset);

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);

        int accent = charging ? (dark ? 0xFF2BD9B0 : 0xFF11BE9A)
                : (level <= 15 ? (dark ? 0xFFFF7A7E : 0xFFFF5A5F)
                : (level <= 30 ? (dark ? 0xFFFFA063 : 0xFFFF8A3D)
                : (dark ? 0xFF5B8CFF : 0xFF2B62FF)));

        // 1.3.5：底环加一圈细刻度，读数像仪表盘而不是一根光秃秃的弧
        p.setStrokeWidth(px * 0.006f);
        p.setColor(dark ? 0x33FFFFFF : 0x14101828);
        for (int i = 0; i <= 20; i++) {
            float ang = (float) Math.toRadians(135f + 270f * i / 20f);
            float cos = (float) Math.cos(ang), sin = (float) Math.sin(ang);
            float r1 = px / 2f - (inset + stroke / 2f) + px * 0.012f;
            float r2 = r1 + (i % 5 == 0 ? px * 0.045f : px * 0.024f);
            cv.drawLine(px / 2f + cos * r1, px / 2f + sin * r1,
                    px / 2f + cos * r2, px / 2f + sin * r2, p);
        }

        // 底弧
        p.setStrokeWidth(stroke);
        p.setColor(dark ? 0x2EFFFFFF : 0x18101828);
        cv.drawArc(r, 135f, 270f, false, p);

        // 进度弧：起色 → 强调色，末端再压一层淡光
        float sweep = Math.max(0.6f, 270f * Math.min(100, Math.max(0, level)) / 100f);
        p.setStrokeWidth(stroke);
        p.setColor(C.withAlpha(accent, 0.45f));
        cv.drawArc(r, 135f, sweep, false, p);
        p.setStrokeWidth(stroke * 0.58f);
        p.setColor(accent);
        cv.drawArc(new RectF(r.left + stroke * 0.21f, r.top + stroke * 0.21f,
                r.right - stroke * 0.21f, r.bottom - stroke * 0.21f), 135f, sweep, false, p);

        // 弧末端的光点
        float end = (float) Math.toRadians(135f + sweep);
        float rr = r.width() / 2f - stroke * 0.21f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(C.withAlpha(accent, dark ? 0.22f : 0.16f));
        cv.drawCircle(px / 2f + (float) Math.cos(end) * rr,
                px / 2f + (float) Math.sin(end) * rr, stroke * 0.85f, p);
        p.setColor(accent);
        cv.drawCircle(px / 2f + (float) Math.cos(end) * rr,
                px / 2f + (float) Math.sin(end) * rr, stroke * 0.34f, p);

        // 圆心数字 + %
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setTextAlign(Paint.Align.CENTER);
        t.setColor(dark ? 0xFFF3F5FA : 0xFF0F1115);
        t.setTextSize(px * 0.245f);
        String num = String.valueOf(level);
        String pct = "%";
        float wNum = t.measureText(num);
        t.setTextSize(px * 0.125f);
        float wPct = t.measureText(pct);
        float baseY = px / 2f - (t.descent() + t.ascent()) / 2f;
        float startX = px / 2f - (wNum + wPct * 0.92f) / 2f;
        t.setTextAlign(Paint.Align.LEFT);
        t.setTextSize(px * 0.245f);
        cv.drawText(num, startX, baseY, t);
        t.setTextSize(px * 0.125f);
        t.setColor(dark ? 0xFFA9AFC0 : 0xFF8A909C);
        cv.drawText(pct, startX + wNum + px * 0.005f, baseY - px * 0.012f, t);

        // 充电时在下方补一个闪电，放电时补一行小字说明方向
        Paint g2 = new Paint(Paint.ANTI_ALIAS_FLAG);
        g2.setColor(charging ? accent : (dark ? 0xFF737A8A : 0xFF8A909C));
        if (charging) {
            g2.setStyle(Paint.Style.FILL);
            Path bolt = new Path();
            float bx = px / 2f, by = px * 0.70f, bh = px * 0.10f;
            bolt.moveTo(bx - bh * 0.12f, by - bh);
            bolt.lineTo(bx + bh * 0.55f, by - bh);
            bolt.lineTo(bx + bh * 0.10f, by + bh * 0.10f);
            bolt.lineTo(bx + bh * 0.50f, by + bh * 0.10f);
            bolt.lineTo(bx - bh * 0.45f, by + bh);
            bolt.lineTo(bx - bh * 0.05f, by + bh * 0.15f);
            bolt.lineTo(bx - bh * 0.48f, by + bh * 0.15f);
            bolt.close();
            cv.drawPath(bolt, g2);
        } else {
            g2.setTextAlign(Paint.Align.CENTER);
            g2.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            g2.setTextSize(px * 0.095f);
            cv.drawText(level <= 15 ? "偏低" : "剩余", px / 2f, px * 0.72f, g2);
        }
        return bmp;
    }
}
