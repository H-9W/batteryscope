package com.batteryscope.app.engine;

/**
 * 1.3 统一读数对象：不管哪一套检测引擎，都只吐这一种结构。
 *
 * <p>老架构里功率、电流、电压散落在 Snap 的十几个字段上，谁能改、谁后写全靠约定，
 * 于是出现过「估算出新电压、功率还挂在旧值上」这种事。新架构把一次测量收成一个
 * 不可变语义的值对象：谁算出来的、算得准不准、哪些字段是估算，全部写在对象里。</p>
 */
public final class Meter {

    public long ts;
    public int voltMv;
    public int curUa;
    public int tempTenth;
    /** 功率 mW；-1 表示这套引擎这一刻给不出可信值 */
    public int powerMw = -1;
    public boolean voltEst;
    public boolean curEst;
    public boolean charging;
    /** 这套引擎对这一帧的自评（0..100），用于冲突时决定采纳谁 */
    public int confidence;
    /** 引擎名，直接展示给用户 */
    public String name = "";
    /** 这一帧是怎么来的（"瞬时直读" / "电荷积分 90s 窗" …） */
    public String method = "";
    /** 1.3.5：窗口铺满、电荷计数器确实没净变化 —— 「0」是一个结论，不是缺数据 */
    public boolean zeroValid;
    /** 引擎自己标出的异常/降级原因，可为空 */
    public String note = "";

    public boolean hasVolt() {
        return voltMv >= 2500 && voltMv <= 5000;
    }

    public boolean hasCurrent() {
        return curUa != 0 && Math.abs(curUa) <= 12000000;
    }

    public boolean valid() {
        return hasVolt() && hasCurrent() && powerMw >= 0;
    }

    /** 功率 W（展示用） */
    public double watt() {
        return powerMw / 1000.0;
    }
}
