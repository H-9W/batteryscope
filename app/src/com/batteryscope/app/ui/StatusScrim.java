package com.batteryscope.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

/**
 * 状态栏遮罩（1.1.3）。
 *
 * 主页的内容区是整屏滚动的，往上滑时标题会滚出屏幕，卡片文字会跑到状态栏底下，
 * 和系统时间叠在一起（截图里“18:03”压在卡片文字上）。这里在状态栏高度处铺一条
 * 与背景完全同源的色带：直接复用 Backdrop 的整屏绘制结果，只露出最上面那一条，
 * 所以它和背后背景的渐变、光斑严丝合缝，看起来就是内容自然滚到了标题栏下方。
 */
public class StatusScrim extends View {

    public StatusScrim(Context c) {
        super(c);
        setWillNotDraw(false);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        if (Backdrop.shared == null) Backdrop.shared = new Backdrop();
        View root = getRootView();
        int w = root.getWidth() > 0 ? root.getWidth() : getWidth();
        int h = root.getHeight() > 0 ? root.getHeight() : getHeight();
        Backdrop.shared.paintMesh(c, w, h);
    }
}
