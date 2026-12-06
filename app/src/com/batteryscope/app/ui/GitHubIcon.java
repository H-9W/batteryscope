package com.batteryscope.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * GitHub 入口图标（1.1.3）。
 *
 * 不再依赖外部 PNG：直接画一枚圆角瓦片 + 白色分支图形，深浅两套配色跟随主题，
 * 尺寸随调用方给的 layout 缩放，任何 dpi 都清晰。
 */
public class GitHubIcon extends View {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tile = new RectF();
    private final Path branch = new Path();
    private int w, h;

    public GitHubIcon(Context c) {
        super(c);
        glyph.setStyle(Paint.Style.STROKE);
        glyph.setStrokeCap(Paint.Cap.ROUND);
        glyph.setStrokeJoin(Paint.Join.ROUND);
        glyph.setColor(0xFFFFFFFF);
    }

    @Override
    protected void onSizeChanged(int width, int height, int ow, int oh) {
        super.onSizeChanged(width, height, ow, oh);
        w = width;
        h = height;
        float pad = Math.min(w, h) * 0.04f;
        tile.set(pad, pad, w - pad, h - pad);
        fill.setShader(new LinearGradient(0, 0, w, h,
                com.batteryscope.app.C.dark ? 0xFF2B3444 : 0xFF1B2230, 0xFF0B0E14,
                Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas c) {
        if (w <= 0 || h <= 0) return;
        float r = Math.min(w, h) * 0.30f;
        c.drawRoundRect(tile, r, r, fill);

        // 白色 git 分支：一条主干 + 一条分叉，末端的三个节点
        float s = Math.min(w, h);
        float cx = w / 2f;
        float cy = h / 2f;
        glyph.setStrokeWidth(s * 0.075f);
        branch.reset();
        float topY = cy - s * 0.20f;
        float botY = cy + s * 0.20f;
        float trunkX = cx - s * 0.13f;
        float branchX = cx + s * 0.13f;
        branch.moveTo(trunkX, topY);
        branch.lineTo(trunkX, botY);
        branch.moveTo(trunkX, topY);
        branch.cubicTo(trunkX, cy - s * 0.02f, branchX, cy - s * 0.10f, branchX, cy + s * 0.02f);
        c.drawPath(branch, glyph);
        glyph.setStyle(Paint.Style.FILL);
        c.drawCircle(trunkX, topY, s * 0.072f, glyph);
        c.drawCircle(trunkX, botY, s * 0.072f, glyph);
        c.drawCircle(branchX, cy + s * 0.02f, s * 0.072f, glyph);
    }
}
