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
    public boolean screenOn;
    public String topPkg;

    // 仅在激活（Root）时通过 sysfs 读取
    public long fullUah;
    public long designUah;
    public int cycles = -1;
    public String tech;
    public String sysHealth;

    public double levelPct() {
        return scale <= 1 ? level : level * 100.0 / scale;
    }

    public double watt() {
        return powerMw / 1000.0;
    }
}
