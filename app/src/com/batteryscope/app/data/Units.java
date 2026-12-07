package com.batteryscope.app.data;

/**
 * 1.2.6：电流单位自适应。
 *
 * <p>Android 电源 HAL 规范里 {@code current_now} / {@code CURRENT_NOW} 的单位是 <b>µA</b>，
 * 但实测不少 ROM（ColorOS / MIUI 的部分机型、部分 MTK 平台的节点）直接给 <b>mA</b>。
 * 1.2.3–1.2.5 用的是「绝对值小于 20000 就当成 mA 乘 1000」这一条单向规则，它有两个致命缺陷：</p>
 *
 * <ul>
 *   <li><b>假高</b>：待机放电本来只有 8 mA = 8000 µA，绝对值小于 20000，被当成 mA
 *       乘成 8000000 µA = 8 A，功率直接算出 30 W。用户看到的就是「功率一直很高」。</li>
 *   <li><b>假低</b>：有的 ROM 放电时给 -150（单位 mA），换算是对的；但同一台机器充电时给
 *       -150000（单位 µA），两条路径用同一把尺子就会有一路错。</li>
 * </ul>
 *
 * <p>这里改成<b>双向物理校验</b>：同一个原始值按两种单位各算一次功率，用「整机功率的物理合理带」
 * 判断哪个更站得住脚；两种都说得通时沿用这个通道上次选定的单位（避免帧间单位来回跳，
 * 那会把曲线抖成锯齿）；两种都说不通时取更接近合理带中心的那一个，并记住结论。</p>
 */
public final class Units {

    /** µA 假定 */
    public static final int AS_UA = 1;
    /** mA 假定（换算成 µA 时乘 1000） */
    public static final int AS_MA = 1000;

    /** 各通道上次选定的单位（key: fw / sys / live / base），带时间戳 */
    private static final java.util.concurrent.ConcurrentHashMap<String, long[]> LEARN =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final long LEARN_TTL = 5L * 60 * 1000;

    private Units() {
    }

    /**
     * 把一路原始电流统一成 µA（保留符号）。
     *
     * @param key      通道标识，用于记住这台机器这个通道用的是哪种单位
     * @param raw      原始读数（可能已经是 µA，也可能是 mA）
     * @param voltMv   同一时刻的电压（用于算功率合理带），0 表示未知
     * @param screenOn 当时是否亮屏（亮屏整机功率下限高得多，判据更准）
     * @param charging 是否在充电
     */
    public static int toMicroAmp(String key, long raw, int voltMv, boolean screenOn, boolean charging) {
        if (raw == 0) return 0;
        long abs = Math.abs(raw);

        // 硬边界一：超过 20000 只可能是 µA。20 A 的整机电流不存在（120 W 快充也就 12 A 上下）。
        if (abs >= 20000L) {
            learn(key, AS_UA);
            return clampRaw(raw);
        }
        // 硬边界二：小于 100 只可能是 mA。整机 0.1 mA 在物理上不可能（屏幕背光一项就几十 mA）。
        if (abs < 100L && voltMv > 0) {
            learn(key, AS_MA);
            return clampRaw(raw * 1000L);
        }

        // 中间区间（100..19999）：两种单位都可能自重。用功率合理带双向校验。
        int learned = learnedOf(key);
        if (voltMv <= 0) {
            // 没有电压无从校验，沿用学习值；没有学习值就按 HAL 规范当 µA
            return clampRaw(learned == AS_MA ? raw * 1000L : raw);
        }
        double v = voltMv / 1000.0;
        double pUa = v * abs / 1e6;          // W，若原值真是 µA
        double pMa = v * abs / 1e3;          // W，若原值真是 mA

        double lo = bandLow(screenOn, charging);
        double hi = bandHigh(screenOn, charging);
        boolean okUa = pUa >= lo && pUa <= hi;
        boolean okMa = pMa >= lo && pMa <= hi;

        if (okUa && !okMa) {
            learn(key, AS_UA);
            return clampRaw(raw);
        }
        if (okMa && !okUa) {
            learn(key, AS_MA);
            return clampRaw(raw * 1000L);
        }
        if (learned != 0) {
            return clampRaw(learned == AS_MA ? raw * 1000L : raw);
        }
        // 两种都说不通（例如刚开屏那一瞬）：取对数上更靠近带中心的那一个，并记住
        double mid = Math.sqrt(Math.max(lo, 1e-6) * hi);
        double dUa = Math.abs(Math.log(Math.max(pUa, 1e-9) / mid));
        double dMa = Math.abs(Math.log(Math.max(pMa, 1e-9) / mid));
        int pick = dUa <= dMa ? AS_UA : AS_MA;
        learn(key, pick);
        return clampRaw(pick == AS_MA ? raw * 1000L : raw);
    }

    /** 整机功率合理带的上下限（W） */
    private static double bandLow(boolean screenOn, boolean charging) {
        if (charging) return 0.3;           // 充电中不可能只有几十毫瓦
        return screenOn ? 0.15 : 0.004;     // 亮屏至少一百多毫瓦；息屏待机 4 mW 起
    }

    private static double bandHigh(boolean screenOn, boolean charging) {
        if (charging) return 130.0;         // 各家私有快充上限留足余量
        return screenOn ? 22.0 : 8.0;       // 息屏不该出现 8 W 以上的整机功耗
    }

    /** 物理上限兜底：单路超过 12 A 一律判为坏读数（返回 0，由上层标「无读数」） */
    private static int clampRaw(long ua) {
        if (Math.abs(ua) > 12_000_000L) return 0;
        return (int) ua;
    }

    private static void learn(String key, int unit) {
        if (key == null) return;
        LEARN.put(key, new long[]{unit, System.currentTimeMillis()});
    }

    private static int learnedOf(String key) {
        if (key == null) return 0;
        long[] v = LEARN.get(key);
        if (v == null) return 0;
        if (System.currentTimeMillis() - v[1] > LEARN_TTL) return 0;   // 换机/重启后失效
        return (int) v[0];
    }

    /** 清空学习结果（通道切换时调用，避免把 Root 通道的单位套到框架通道上） */
    public static void reset() {
        LEARN.clear();
    }

    /**
     * 电压合理性：锂电池端电压的物理范围。
     * 3.0 V 以下多半是坏读数或占位 0，4.5 V 以上只有极少数高压电芯，超出就判为无效。
     */
    public static boolean voltPlausible(int mv) {
        return mv >= 3000 && mv <= 4500;
    }

    /**
     * 1.3.5：有的 ROM（实测这代 OnePlus）框架广播里的 EXTRA_VOLTAGE 直接给 4 mV，
     * 于是电压永远是 0，功率 = V×I 也就永远是 0。真值读不到时按开路电压曲线估一个，
     * 界面上会带「≈」，不冒充实测。
     */
    private static final int[] OCV_LEVEL = {0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100};
    private static final int[] OCV_MV = {3300, 3500, 3650, 3710, 3780, 3830,
            3900, 3970, 4050, 4150, 4330};

    public static int estimateVoltMv(int level, boolean charging) {
        int lv = Math.max(0, Math.min(100, level));
        int mv = 3830;
        for (int i = 1; i < OCV_LEVEL.length; i++) {
            if (lv <= OCV_LEVEL[i]) {
                int a = OCV_LEVEL[i - 1], b = OCV_LEVEL[i];
                int va = OCV_MV[i - 1], vb = OCV_MV[i];
                float t = b == a ? 0f : (lv - a) / (float) (b - a);
                mv = (int) (va + (vb - va) * t);
                break;
            }
        }
        // 充电时端电压比开路电压高一档，估个 +0.1 V 的量级
        if (charging) mv += 100;
        return mv;
    }
}
