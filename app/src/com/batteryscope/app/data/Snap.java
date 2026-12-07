package com.batteryscope.app.data;

/** 一次电池读数。单位：电压 mV、电流 µA（放电为正）、温度 0.1℃、电荷 µAh、功率 mW */
public class Snap {
    public long ts;
    public int level;
    public int scale = 100;
    public int status;
    public int health;
    public int voltMv;
    public int curUa;
    public int tempTenth;
    public long ccUah;
    public int powerMw;
    public boolean charging;
    public boolean plugged;
    /** 电源类型（BatteryManager.EXTRA_PLUGGED）：1 充电器 / 2 USB / 4 无线 / 8 底座，0 未插 */
    public int plug;
    public boolean screenOn;
    public String topPkg;

    // 多核验证：保留每一路原始读数，避免被后读的通道相互覆盖
    // A 框架服务：BatteryManager CURRENT_NOW × 系统上报电压
    public int fwVoltMv;
    public int fwCurUa;
    public int fwPowerMw;
    /** A 路的框架电荷计数器（BatteryManager.CHARGE_COUNTER），框架电流失真时用它做积分 */
    public long fwCcUah;
    // B 系统节点：sysfs current_now × voltage_now（需要 Root）
    public int sysVoltMv;
    public int sysCurUa;
    public int sysPowerMw;

    // 仅在激活（Root）时通过 sysfs 读取
    public long fullUah;
    public long designUah;
    public int cycles = -1;
    public String tech;
    public String sysHealth;

    // 1.2.3：常规模式（无 Root / 无 Shizuku）下这两个值可能来自推算，界面上标「估算」
    public boolean voltEst;
    public boolean curEst;

    // 1.3：交给第三方引擎的「系统原始口径」，不经过自研引擎的清洗与换算。
    // 第三方引擎要独立复算，就必须拿到原始广播值，而不是我们加工过的结果。
    public int bcastVoltMv;
    public int bcastTempTenth;
    public int bcastCurRaw;

    public double levelPct() {
        return scale <= 1 ? level : level * 100.0 / scale;
    }

    public double watt() {
        return powerMw / 1000.0;
    }
}
