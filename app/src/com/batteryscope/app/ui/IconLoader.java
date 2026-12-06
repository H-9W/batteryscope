package com.batteryscope.app.ui;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * 应用 / 系统图标加载器。
 *
 * <p>batterystats 只给出 UID，一个 UID 可能挂着几十个包（如 uid 1000 的 system_server、
 * 1002 的蓝牙栈），也有的 UID（0、1010、1013、1021）根本没有包名。这里统一用
 * {@link PackageManager#getPackagesForUid(int)} 找回真实包名，挑出最有代表性的主包，
 * 再按包名取图标；确实没有包名的系统 UID 用专属渐变头像补位，不会出现空白或统一的
 * "AP" 灰块。</p>
 *
 * <p>图标按 UID + 尺寸做 LruCache，绘制与解码放在后台线程，ImageView 先显示占位头像，
 * 真实图标就绪后原地淡入，避免一次刷新十几个图标时主线程掉帧。</p>
 */
public final class IconLoader {

    /** 解析后的展示信息 */
    public static final class Info {
        public final int uid;
        public String pkg;
        public String label;
        public boolean system;

        Info(int uid) {
            this.uid = uid;
        }
    }

    private static final int CACHE_COUNT = 240;
    private static final LruCache<String, Bitmap> CACHE =
            new LruCache<String, Bitmap>(CACHE_COUNT) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return 1;
                }
            };

    private static final Map<String, Info> INFOS = new ConcurrentHashMap<>();

    /** 纯系统 UID（无包名）的友好名称 */
    private static final Map<Integer, String> UID_NAMES = new HashMap<>();

    /** 头像配色：都压得比较深，白字对比度足够 */
    private static final int[] TINTS = {
            0xFF3D6EF2, 0xFF0FBFA0, 0xFFF08030, 0xFF8B6BF0,
            0xFF2FA8E0, 0xFFE05C84, 0xFF12A9BD, 0xFF5C7CFA
    };

    private static final ExecutorService POOL;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static {
        UID_NAMES.put(0, "系统内核");
        UID_NAMES.put(1000, "Android 系统");
        UID_NAMES.put(1001, "电话与基带");
        UID_NAMES.put(1002, "蓝牙");
        UID_NAMES.put(1010, "Wi-Fi 服务");
        UID_NAMES.put(1013, "媒体与音频");
        UID_NAMES.put(1021, "定位服务");
        UID_NAMES.put(2000, "Shell（ADB）");
        UID_NAMES.put(3000, "网络管理");

        POOL = Executors.newFixedThreadPool(2, new ThreadFactory() {
            private int n;

            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "bs-icon-" + (++n));
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            }
        });
    }

    private IconLoader() {
    }

    // ---------------------------------------------------------------- 解析

    /** UID + 可选包名 → 展示用信息（主包、名称、是否系统） */
    public static Info resolve(Context c, int uid, String pkgHint) {
        String hint = pkgHint == null ? "" : pkgHint.trim();
        String key = uid + "|" + hint;
        Info memo = INFOS.get(key);
        if (memo != null) return memo;

        Info in = new Info(uid);
        PackageManager pm = c.getPackageManager();
        List<String> candidates = new ArrayList<>(6);
        if (isPackageName(hint) && !candidates.contains(hint)) candidates.add(hint);
        try {
            String[] ps = pm.getPackagesForUid(uid);
            if (ps != null) {
                for (String p : ps) {
                    if (isPackageName(p) && !candidates.contains(p)) candidates.add(p);
                }
            }
        } catch (Throwable ignored) {
        }

        String best = pick(pm, candidates, hint, uid);
        in.pkg = best;

        ApplicationInfo ai = null;
        if (best != null) {
            try {
                ai = pm.getApplicationInfo(best, 0);
            } catch (Throwable ignored) {
            }
        }

        boolean systemFlags = ai != null
                && (((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0)
                || ((ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0));
        in.system = systemFlags || isSystemUid(uid);

        String name = UID_NAMES.get(uid);
        if (name == null && ai != null) {
            try {
                CharSequence cs = pm.getApplicationLabel(ai);
                if (cs != null && cs.length() > 0) name = cs.toString();
            } catch (Throwable ignored) {
            }
        }
        if (name == null && best != null) {
            name = best.substring(best.lastIndexOf('.') + 1);
        }
        // 1.2.5：还是拿不到名字时，按 Android 的 AID 表给出可读名（Android 系统 / 蓝牙 / 媒体服务…）
        if (name == null || name.length() == 0) {
            String aid = com.batteryscope.app.data.Aid.nameOf(uid);
            if (aid != null) name = aid;
        }
        if (name == null || name.length() == 0) {
            name = in.system ? "系统服务 " + uid : "UID " + uid;
        }
        in.label = name;
        INFOS.put(key, in);
        return in;
    }

    public static String label(Context c, int uid, String pkgHint) {
        return resolve(c, uid, pkgHint).label;
    }

    private static boolean isPackageName(String p) {
        if (p == null || p.length() < 3) return false;
        if (p.startsWith("broadcast") || p.startsWith("wakelock-") || p.indexOf('/') >= 0) return false;
        return p.indexOf('.') > 0;
    }

    /** 0 / 1000~2000 / 3000~9999 是系统与内核 UID；10000 以上才是应用 UID */
    private static boolean isSystemUid(int uid) {
        return uid >= 0 && (uid <= 2000 || (uid >= 3000 && uid < 10000));
    }

    /**
     * 共享 UID 的主包选择：优先能启动的应用（用户真正在用的那个），
     * 其次给 system_server、电话、蓝牙这些多包 UID 固定代表包。
     */
    private static String pick(PackageManager pm, List<String> candidates, String hint, int uid) {
        String best = null;
        int bestScore = Integer.MIN_VALUE;
        for (String p : candidates) {
            ApplicationInfo ai;
            try {
                ai = pm.getApplicationInfo(p, 0);
            } catch (Throwable t) {
                continue;
            }
            boolean sys = ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0)
                    || ((ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0);
            boolean launch = false;
            try {
                launch = pm.getLaunchIntentForPackage(p) != null;
            } catch (Throwable ignored) {
            }
            int score = 0;
            if (launch) score += 130;
            if (p.equals(hint)) score += 35;
            if (!sys) score += 6;
            if (ai.icon != 0) score += 4;
            if (uid == 1000) {
                if ("android".equals(p)) score += 140;
                else if ("com.android.systemui".equals(p)) score += 120;
            } else if (uid == 1001) {
                if ("com.android.phone".equals(p) || "com.android.server.telecom".equals(p)) {
                    score += 110;
                }
            } else if (uid == 1002 && "com.android.bluetooth".equals(p)) {
                score += 110;
            }
            score -= Math.min(8, p.length() / 7);
            if (score > bestScore) {
                bestScore = score;
                best = p;
            }
        }
        return best;
    }

    // ---------------------------------------------------------------- 加载

    /** 异步加载图标：先占位，真实图标解码完成后淡入 */
    public static void into(final ImageView iv, final int uid, final String pkg, final int sizePx) {
        if (iv == null || sizePx <= 0) return;
        final String key = iconKey(uid, pkg, sizePx);
        iv.setTag(key);
        iv.animate().cancel();

        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            iv.setImageBitmap(cached);
            iv.setAlpha(1f);
            return;
        }

        final Context ctx = iv.getContext().getApplicationContext();
        imgPlaceholder(iv, ctx, uid, pkg, sizePx);
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap b = icon(ctx, uid, pkg, sizePx);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!key.equals(iv.getTag())) return;
                        iv.setImageBitmap(b);
                        iv.setAlpha(0.55f);
                        iv.animate().alpha(1f).setDuration(190)
                                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                                .start();
                    }
                });
            }
        });
    }

    public static void imgPlaceholder(ImageView iv, Context c, int uid, String pkg, int sizePx) {
        iv.setImageBitmap(avatar(c, uid, pkg, sizePx));
        iv.setAlpha(1f);
    }

    /** 同步取图标（仅用于需要立即拿到 Bitmap 的场景） */
    public static Bitmap icon(Context c, int uid, String pkg, int sizePx) {
        if (sizePx <= 0) sizePx = Ui.dp(36);
        String key = iconKey(uid, pkg, sizePx);
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;

        Info in = resolve(c, uid, pkg);
        Drawable drawable = null;
        if (in.pkg != null) {
            try {
                PackageManager pm = c.getPackageManager();
                ApplicationInfo ai = pm.getApplicationInfo(in.pkg, 0);
                drawable = pm.getApplicationIcon(ai);
            } catch (Throwable ignored) {
            }
        }
        Bitmap b = drawable != null ? circle(c, drawable, sizePx) : avatar(c, in, sizePx);
        CACHE.put(key, b);
        return b;
    }

    public static Bitmap avatar(Context c, int uid, String pkg, int sizePx) {
        return avatar(c, resolve(c, uid, pkg), sizePx);
    }

    private static Bitmap avatar(Context c, Info in, int sizePx) {
        String key = "avatar|" + in.uid + "|" + in.label + "@" + sizePx;
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;

        Bitmap b = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        float r = sizePx / 2f;

        int tint = tintFor(in);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, sizePx, tint,
                C.mix(tint, 0xFFFFFFFF, C.dark ? 0.16f : 0.30f), Shader.TileMode.CLAMP));
        canvas.drawCircle(r, r, r, p);
        p.setShader(null);

        String glyph = glyph(in.label);
        p.setColor(0xFFFFFFFF);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Ui.SEMI);
        p.setTextSize(sizePx * (glyph.length() > 1 ? 0.26f : 0.40f));
        Paint.FontMetrics fm = p.getFontMetrics();
        float baseline = r - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(glyph, r, baseline, p);

        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(sizePx > 90 ? 2f : 1.2f);
        ring.setColor(C.dark ? 0x24FFFFFF : 0x30FFFFFF);
        canvas.drawCircle(r, r, r - ring.getStrokeWidth() / 2f, ring);

        CACHE.put(key, b);
        return b;
    }

    private static Bitmap circle(Context c, Drawable d, int size) {
        Bitmap raw = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas rc = new Canvas(raw);
        try {
            // 很多 ROM 的图标自带一圈透明留白或圆角方遮罩，放大 1.36 倍后再裁圆，
            // 才能得到真正的圆形轮廓，而不是“圆底上贴一个方块”
            int inset = Math.round(size * 0.18f);
            d.setBounds(-inset, -inset, size + inset, size + inset);
            d.draw(rc);
        } catch (Throwable ignored) {
        }

        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(C.dark ? 0x1AFFFFFF : 0x26FFFFFF);
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, bg);

        // BitmapShader + drawCircle：抗锯齿的圆形裁切，避免遮罩把图标盖成黑块
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new BitmapShader(raw, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, p);
        p.setShader(null);
        raw.recycle();

        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(size > 90 ? 2f : 1.2f);
        ring.setColor(C.dark ? 0x1FFFFFFF : 0x1F0A1020);
        canvas.drawCircle(size / 2f, size / 2f, size / 2f - ring.getStrokeWidth() / 2f, ring);
        return out;
    }

    // ---------------------------------------------------------------- 细节

    private static int tintFor(Info in) {
        int h = (in.uid * 31 + in.label.hashCode()) & 0x7FFFFFFF;
        return TINTS[h % TINTS.length];
    }

    private static String glyph(String label) {
        if (label == null || label.length() == 0) return "?";
        char ch = label.charAt(0);
        if (ch == ' ' && label.length() > 1) ch = label.charAt(1);
        if (ch >= 'a' && ch <= 'z') ch = (char) (ch - 32);
        return String.valueOf(ch);
    }

    private static String iconKey(int uid, String pkg, int size) {
        return "i|" + uid + "|" + (pkg == null ? "" : pkg) + "|" + size;
    }
}
