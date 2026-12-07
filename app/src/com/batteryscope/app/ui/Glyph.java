package com.batteryscope.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import com.batteryscope.app.C;

/**
 * 1.3.5：设置页的小图标。
 *
 * <p>1.3.5 之前这里塞的是单个汉字（「引」「通」「样」「警」「数」「关」…），想省事，
 * 结果每台手机的字体回退都不一样，有的机型把汉字压成方块、有的基线偏上，
 * 用户看到的就是「字体错了 / 没对齐」。现在改成自绘矢量图形：位置和粗细都不受字体影响。</p>
 */
public final class Glyph extends View {

    public static final int CHIP = 0;      // 芯片 / 引擎
    public static final int PLUG = 1;      // 数据通道
    public static final int WAVE = 2;      // 采样 / 波形
    public static final int PALETTE = 3;   // 主题
    public static final int BELL = 4;      // 提醒
    public static final int BAT_LOW = 5;
    public static final int BAT_FULL = 6;
    public static final int DB = 7;        // 数据与导出
    public static final int INFO = 8;      // 关于
    public static final int UP = 9;        // 更新
    public static final int SYNC = 10;     // 自动检查
    public static final int SKIP = 11;     // 已跳过的版本
    public static final int BOOK = 12;     // 口径说明
    public static final int LAYERS = 13;   // 悬浮层
    public static final int GRID = 14;     // 小组件
    public static final int SHIELD = 15;   // 权限

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private int type;
    private int color;

    public Glyph(Context c, int type, int color) {
        super(c);
        this.type = type;
        this.color = color;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    /** 把设置页里原来那一个汉字映射成图形；认不出就返回 -1（调用方继续走文字） */
    public static int from(String g) {
        if (g == null || g.length() != 1) return -1;
        switch (g.charAt(0)) {
            case '引':
            case '双':
            case '核':
            case '主':
                return CHIP;
            case '通':
                return PLUG;
            case '样':
            case '采':
                return WAVE;
            case '色':
                return PALETTE;
            case '警':
                return BELL;
            case '低':
                return BAT_LOW;
            case '满':
                return BAT_FULL;
            case '数':
                return DB;
            case '关':
                return INFO;
            case '升':
                return UP;
            case '自':
                return SYNC;
            case '跳':
                return SKIP;
            case '释':
                return BOOK;
            case '浮':
                return LAYERS;
            case '件':
                return GRID;
            case '权':
                return SHIELD;
            default:
                return -1;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float s = Math.min(w, h) * 0.5f;   // 半径
        p.setColor(color);
        p.setStrokeWidth(Math.max(1.4f, s * 0.22f));
        float x0 = cx - s * 0.62f, x1 = cx + s * 0.62f;
        float y0 = cy - s * 0.62f, y1 = cy + s * 0.62f;
        switch (type) {
            case CHIP: {
                rect.set(x0, y0, x1, y1);
                c.drawRoundRect(rect, s * 0.22f, s * 0.22f, p);
                rect.set(cx - s * 0.22f, cy - s * 0.22f, cx + s * 0.22f, cy + s * 0.22f);
                c.drawRoundRect(rect, s * 0.10f, s * 0.10f, p);
                for (int i = 0; i < 4; i++) {
                    float t = -0.62f + i * 1.24f / 3f;
                    c.drawLine(cx + s * t, y0, cx + s * t, y0 - s * 0.20f, p);
                    c.drawLine(cx + s * t, y1, cx + s * t, y1 + s * 0.20f, p);
                }
                break;
            }
            case PLUG: {
                // 插头：两根针 + 一个圆角壳 + 一段线
                c.drawLine(cx - s * 0.28f, y0, cx - s * 0.28f, y0 + s * 0.42f, p);
                c.drawLine(cx + s * 0.28f, y0, cx + s * 0.28f, y0 + s * 0.42f, p);
                rect.set(cx - s * 0.44f, y0 + s * 0.42f, cx + s * 0.44f, cy + s * 0.18f);
                c.drawRoundRect(rect, s * 0.18f, s * 0.18f, p);
                c.drawLine(cx, cy + s * 0.18f, cx, y1, p);
                break;
            }
            case WAVE: {
                path.reset();
                path.moveTo(x0, cy);
                path.cubicTo(cx - s * 0.34f, cy - s * 0.85f, cx - s * 0.10f, cy + s * 0.85f, cx, cy);
                path.cubicTo(cx + s * 0.10f, cy - s * 0.85f, cx + s * 0.34f, cy + s * 0.85f, x1, cy);
                c.drawPath(path, p);
                break;
            }
            case PALETTE: {
                c.drawCircle(cx, cy, s * 0.66f, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx - s * 0.28f, cy - s * 0.22f, s * 0.10f, p);
                c.drawCircle(cx + s * 0.26f, cy - s * 0.26f, s * 0.10f, p);
                c.drawCircle(cx - s * 0.06f, cy + s * 0.30f, s * 0.10f, p);
                p.setStyle(Paint.Style.STROKE);
                break;
            }
            case BELL: {
                path.reset();
                path.moveTo(cx - s * 0.52f, cy + s * 0.34f);
                path.lineTo(cx - s * 0.34f, cy + s * 0.10f);
                path.lineTo(cx - s * 0.34f, cy - s * 0.26f);
                path.cubicTo(cx - s * 0.34f, cy - s * 0.86f, cx + s * 0.34f, cy - s * 0.86f,
                        cx + s * 0.34f, cy - s * 0.26f);
                path.lineTo(cx + s * 0.34f, cy + s * 0.10f);
                path.lineTo(cx + s * 0.52f, cy + s * 0.34f);
                path.close();
                c.drawPath(path, p);
                c.drawLine(cx - s * 0.16f, cy + s * 0.54f, cx + s * 0.16f, cy + s * 0.54f, p);
                break;
            }
            case BAT_LOW:
            case BAT_FULL: {
                rect.set(x0, cy - s * 0.38f, x1 - s * 0.16f, cy + s * 0.38f);
                c.drawRoundRect(rect, s * 0.14f, s * 0.14f, p);
                c.drawLine(x1 - s * 0.10f, cy - s * 0.14f, x1 - s * 0.10f, cy + s * 0.14f, p);
                p.setStyle(Paint.Style.FILL);
                if (type == BAT_LOW) {
                    rect.set(x0 + s * 0.12f, cy - s * 0.22f, x0 + s * 0.34f, cy + s * 0.22f);
                    c.drawRoundRect(rect, s * 0.05f, s * 0.05f, p);
                } else {
                    rect.set(x0 + s * 0.10f, cy - s * 0.22f, x1 - s * 0.26f, cy + s * 0.22f);
                    c.drawRoundRect(rect, s * 0.05f, s * 0.05f, p);
                }
                p.setStyle(Paint.Style.STROKE);
                break;
            }
            case DB: {
                rect.set(x0, y0 + s * 0.06f, x1, y0 + s * 0.44f);
                c.drawOval(rect, p);
                c.drawLine(x0, y0 + s * 0.25f, x0, y1 - s * 0.20f, p);
                c.drawLine(x1, y0 + s * 0.25f, x1, y1 - s * 0.20f, p);
                path.reset();
                path.moveTo(x0, y1 - s * 0.20f);
                path.quadTo(cx, y1 + s * 0.10f, x1, y1 - s * 0.20f);
                c.drawPath(path, p);
                path.reset();
                path.moveTo(x0, cy + s * 0.04f);
                path.quadTo(cx, cy + s * 0.34f, x1, cy + s * 0.04f);
                c.drawPath(path, p);
                break;
            }
            case INFO: {
                c.drawCircle(cx, cy, s * 0.66f, p);
                c.drawLine(cx, cy - s * 0.06f, cx, cy + s * 0.36f, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy - s * 0.34f, s * 0.08f, p);
                p.setStyle(Paint.Style.STROKE);
                break;
            }
            case UP: {
                c.drawLine(cx, y1, cx, y0 + s * 0.10f, p);
                path.reset();
                path.moveTo(cx - s * 0.32f, y0 + s * 0.42f);
                path.lineTo(cx, y0 + s * 0.06f);
                path.lineTo(cx + s * 0.32f, y0 + s * 0.42f);
                c.drawPath(path, p);
                break;
            }
            case SYNC: {
                rect.set(x0 + s * 0.06f, y0 + s * 0.06f, x1 - s * 0.06f, y1 - s * 0.06f);
                c.drawArc(rect, 40f, 250f, false, p);
                path.reset();
                path.moveTo(x1 - s * 0.30f, y0 + s * 0.04f);
                path.lineTo(x1 - s * 0.04f, y0 + s * 0.16f);
                path.lineTo(x1 - s * 0.24f, y0 + s * 0.40f);
                c.drawPath(path, p);
                break;
            }
            case SKIP: {
                c.drawLine(cx - s * 0.40f, cy + s * 0.40f, cx + s * 0.40f, cy - s * 0.40f, p);
                rect.set(x0, y0, x1, y1);
                c.drawRoundRect(rect, s * 0.16f, s * 0.16f, p);
                break;
            }
            case BOOK: {
                rect.set(x0, y0, cx - s * 0.04f, y1);
                c.drawRoundRect(rect, s * 0.10f, s * 0.10f, p);
                rect.set(cx + s * 0.04f, y0, x1, y1);
                c.drawRoundRect(rect, s * 0.10f, s * 0.10f, p);
                c.drawLine(cx, y0 + s * 0.10f, cx, y1 - s * 0.10f, p);
                break;
            }
            case LAYERS: {
                for (int i = 0; i < 3; i++) {
                    float yy = cy - s * 0.34f + i * s * 0.32f;
                    path.reset();
                    path.moveTo(cx - s * 0.52f, yy);
                    path.lineTo(cx, yy - s * 0.22f);
                    path.lineTo(cx + s * 0.52f, yy);
                    path.lineTo(cx, yy + s * 0.22f);
                    path.close();
                    c.drawPath(path, p);
                }
                break;
            }
            case GRID: {
                for (int i = 0; i < 2; i++) {
                    for (int j = 0; j < 2; j++) {
                        rect.set(cx - s * 0.56f + i * s * 0.60f, cy - s * 0.56f + j * s * 0.60f,
                                cx - s * 0.56f + i * s * 0.60f + s * 0.50f,
                                cy - s * 0.56f + j * s * 0.60f + s * 0.50f);
                        c.drawRoundRect(rect, s * 0.14f, s * 0.14f, p);
                    }
                }
                break;
            }
            case SHIELD: {
                path.reset();
                path.moveTo(cx, y0);
                path.lineTo(x1 - s * 0.06f, y0 + s * 0.20f);
                path.lineTo(x1 - s * 0.16f, y1 - s * 0.24f);
                path.lineTo(cx, y1);
                path.lineTo(x0 + s * 0.16f, y1 - s * 0.24f);
                path.lineTo(x0 + s * 0.06f, y0 + s * 0.20f);
                path.close();
                c.drawPath(path, p);
                break;
            }
            default:
                break;
        }
    }
}
