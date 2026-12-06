package com.batteryscope.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

import com.batteryscope.app.Prefs;

public class BackdropView extends View {

    public BackdropView(Context c) {
        super(c);
    }

    public void rebuild() {
        if (getWidth() > 0 && getHeight() > 0) {
            if (Backdrop.shared == null) Backdrop.shared = new Backdrop();
            Backdrop.shared.build(getWidth(), getHeight(), Backdrop.FIXED_STRENGTH);
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuild();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        if (Backdrop.shared == null) Backdrop.shared = new Backdrop();
        Backdrop.shared.build(getWidth(), getHeight(), Backdrop.FIXED_STRENGTH);
        Backdrop.shared.draw(c, getWidth(), getHeight());
    }
}
