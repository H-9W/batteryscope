package com.batteryscope.app.svc;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import com.batteryscope.app.C;
import com.batteryscope.app.Fmt;
import com.batteryscope.app.Ui;
import com.batteryscope.app.data.BatteryReader;
import com.batteryscope.app.data.Snap;
import com.batteryscope.app.ui.MainActivity;

/** 桌面悬浮监控胶囊：电量 / 功率 / 温度，可拖动，点击进入应用 */
public final class OverlayCapsule {

    private static CapsuleView view;
    private static WindowManager wm;
    private static WindowManager.LayoutParams lp;

    private OverlayCapsule() {
    }

    public static void show(Context a) {
        if (view != null) {
            updateNow();
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(a)) return;
        wm = (WindowManager) a.getApplicationContext().getSystemService(Context.WINDOW_SERVICE);
        view = new CapsuleView(a);
        int screenW = a.getResources().getDisplayMetrics().widthPixels;
        lp = new WindowManager.LayoutParams(
                Ui.dp(178), Ui.dp(46),
                Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                android.graphics.PixelFormat.TRANSLUCENT);
        lp.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
        lp.x = Math.max(Ui.dp(8), screenW - Ui.dp(178) - Ui.dp(14));
        lp.y = Ui.dp(92);
        view.setAlpha(0.98f);
        try {
            wm.addView(view, lp);
        } catch (Throwable t) {
            view = null;
        }
        drag();
    }

    public static void hide(Context c) {
        if (view == null || wm == null) return;
        try {
            wm.removeView(view);
        } catch (Throwable ignored) {
        }
        view.stop();
        view = null;
    }

    public static void update(Snap s) {
        if (view != null) view.bind(s);
    }

    private static void updateNow() {
        if (view != null) view.tickOnce();
    }

    private static void drag() {
        if (view == null) return;
        view.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private int startX, startY;
            private long downT;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = lp.x;
                        startY = lp.y;
                        downT = System.currentTimeMillis();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - downX;
                        float dy = e.getRawY() - downY;
                        if (Math.abs(dx) > Ui.dp(4) || Math.abs(dy) > Ui.dp(4)) moved = true;
                        lp.x = startX + (int) dx;
                        lp.y = startY + (int) dy;
                        try {
                            wm.updateViewLayout(view, lp);
                        } catch (Throwable ignored) {
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved && System.currentTimeMillis() - downT < 400) {
                            try {
                                Context c = view.getContext();
                                Intent i = new Intent(c, MainActivity.class);
                                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                c.startActivity(i);
                            } catch (Throwable ignored) {
                            }
                        }
                        return true;
                }
                return false;
            }
        });
    }

    /** 胶囊本体 */
    static class CapsuleView extends View {
        private final BatteryReader reader;
        private final Handler h = new Handler(Looper.getMainLooper());
        private String line1 = "--";
        private String line2 = "";
        private int level = 0;
        private boolean charging;

        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint t1 = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint t2 = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        private final Runnable loop = new Runnable() {
            @Override
            public void run() {
                tickOnce();
                h.postDelayed(this, 5000);
            }
        };

        CapsuleView(Context c) {
            super(c);
            reader = new BatteryReader(c);
            t1.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            t2.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            border.setStyle(Paint.Style.STROKE);
            border.setStrokeWidth(Ui.dpf(1));
            h.post(loop);
        }

        void stop() {
            h.removeCallbacks(loop);
        }

        void tickOnce() {
            Snap s = reader.read(false);
            bind(s);
        }

        void bind(Snap s) {
            level = (int) Math.round(s.levelPct());
            charging = s.charging;
            line1 = level + "%";
            line2 = Fmt.power(s.watt()) + " · " + Fmt.temp(s.tempTenth).replace(" ℃", "℃");
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth();
            int h = getHeight();
            r.set(Ui.dpf(1), Ui.dpf(1), w - Ui.dpf(1), h - Ui.dpf(1));
            float rad = h / 2f;

            bg.setColor(C.dark ? 0xE6141820 : 0xE6FFFFFF);
            bg.setShadowLayer(Ui.dpf(12), 0, Ui.dpf(4), C.glassShadow);
            c.drawRoundRect(r, rad, rad, bg);
            bg.clearShadowLayer();

            bg.setShader(new LinearGradient(0, 0, w, h,
                    C.dark ? 0x1AFFFFFF : 0x38FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, bg);
            bg.setShader(null);

            border.setColor(C.glassBorder);
            c.drawRoundRect(r, rad, rad, border);

            int col = C.levelColor(level, charging);
            dot.setColor(col);
            c.drawCircle(Ui.dpf(18), h / 2f, Ui.dpf(4), dot);

            t1.setColor(C.text);
            t1.setTextSize(Ui.dpf(16));
            c.drawText(line1, Ui.dpf(29), h / 2f + Ui.dpf(6), t1);

            t2.setColor(C.text2);
            t2.setTextSize(Ui.dpf(10.5f));
            float x = Ui.dpf(29) + t1.measureText(line1) + Ui.dpf(7);
            float avail = w - x - Ui.dpf(12);
            String l2 = line2;
            if (t2.measureText(l2) > avail) {
                int cut = l2.lastIndexOf('·');
                if (cut > 0) l2 = l2.substring(0, cut).trim();
            }
            c.drawText(l2, x, h / 2f + Ui.dpf(5), t2);
        }
    }
}
