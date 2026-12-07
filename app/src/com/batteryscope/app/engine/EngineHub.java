package com.batteryscope.app.engine;

import android.content.Context;

import com.batteryscope.app.Prefs;
import com.batteryscope.app.data.Snap;

/**
 * 双引擎调度中心（1.3）。
 *
 * <p>一次采样同时喂给两套引擎，拿到两份独立读数，再交给 {@link Fusion} 判定。
 * 结果按「同一帧 + 800ms」缓存，首页 1 秒一跳、详情页 1 秒一跳都不会重复计算。</p>
 *
 * <p>想接真正的商业 SDK 时，只要实现 {@link Provider} 并在这里注册，
 * 融合规则与界面全部复用 —— 这也是 1.3 把检测逻辑从 UI 里抽出来的原因。</p>
 */
public final class EngineHub {

    private static final Provider SELF = new SelfProvider();
    private static final Provider THIRD = new ThirdPartyProvider();

    private static Snap lastSnap;
    private static long lastAt;
    private static Fusion.Dual last;

    private EngineHub() {
    }

    public static Provider self() {
        return SELF;
    }

    public static Provider third() {
        return THIRD;
    }

    /** 双引擎是否启用（设置页可关，关掉后只用自研引擎） */
    public static boolean dualOn() {
        return Prefs.dualEngine();
    }

    /**
     * 计算（或复用）这一帧的双引擎结果。
     *
     * @param s 已经由 BatteryReader 读好的一帧；传 null 直接返回上一次结果
     */
    public static Fusion.Dual dual(Context c, Snap s) {
        if (s == null) return last;
        long now = System.currentTimeMillis();
        if (s == lastSnap && last != null && now - lastAt < 800L) return last;
        Meter a = SELF.measure(c, s);
        Meter b = dualOn() ? THIRD.measure(c, s) : null;
        int primary = Prefs.primaryEngine();
        Fusion.Dual d = Fusion.combine(a, b, primary);
        // 主引擎选择：即使两路一致，也按用户指定的那一路显示（一致性徽章照常给）
        if (d.verdict == Fusion.AGREE) {
            if (primary == 1 && a != null && a.valid()) {
                d.finalPowerMw = a.powerMw;
                d.finalVoltMv = a.voltMv;
                d.finalCurUa = a.curUa;
                d.finalVoltEst = a.voltEst;
                d.finalCurEst = a.curEst;
                d.takenFrom = 0;
                d.detail = d.detail + " 当前按设置优先采纳自研引擎的瞬时值。";
            } else if (primary == 2 && b != null && b.valid()) {
                d.finalPowerMw = b.powerMw;
                d.finalVoltMv = b.voltMv;
                d.finalCurUa = b.curUa;
                d.finalVoltEst = b.voltEst;
                d.finalCurEst = b.curEst;
                d.takenFrom = 1;
                d.detail = d.detail + " 当前按设置优先采纳第三方引擎的积分值。";
            }
        }
        lastSnap = s;
        lastAt = now;
        last = d;
        return d;
    }

    public static Fusion.Dual last() {
        return last;
    }

    public static void reset() {
        ThirdPartyProvider.reset();
        lastSnap = null;
        last = null;
        lastAt = 0;
    }

    /**
     * 只把这一帧喂给第三方引擎的历史窗口，不做融合。
     *
     * <p>1.3.5：第三方引擎以前只在界面刷新时才 push，页面一关、屏幕一黑就不再积累样本，
     * 45 秒窗口永远铺不满 —— 表现就是设置页一直「等待电荷窗口」。后台快速采样线程
     * 每 4 秒调一次这里，窗口就能自己走完。</p>
     */
    public static void feed(Snap s) {
        if (s == null || !dualOn()) return;
        ((ThirdPartyProvider) THIRD).pushSample(s);
    }

    /** 供设置页显示状态 */
    public static String stateText() {
        if (!dualOn()) return "仅自研引擎";
        Fusion.Dual d = last;
        if (d == null) return "双引擎待采样";
        return d.title + (d.hasPower() ? " · Δ" + d.powerDeltaPct + "%" : "");
    }
}
