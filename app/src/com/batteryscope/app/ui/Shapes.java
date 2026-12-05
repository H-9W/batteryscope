package com.batteryscope.app.ui;

import android.graphics.drawable.GradientDrawable;

import com.batteryscope.app.Ui;

public final class Shapes {

    private Shapes() {
    }

    public static GradientDrawable round(int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadius(Ui.dpf(radiusDp));
        return d;
    }

    public static GradientDrawable stroke(int fill, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable d = round(fill, radiusDp);
        d.setStroke(Ui.dp(strokeDp), strokeColor);
        return d;
    }

    public static GradientDrawable gradient(int c1, int c2, float radiusDp,
                                           GradientDrawable.Orientation o) {
        GradientDrawable d = new GradientDrawable(o, new int[]{c1, c2});
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(Ui.dpf(radiusDp));
        return d;
    }
}
