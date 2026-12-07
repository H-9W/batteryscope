package com.batteryscope.app.engine;

import android.content.Context;

import com.batteryscope.app.core.Shell;
import com.batteryscope.app.data.Snap;

/**
 * 自研引擎（第一套）。
 *
 * <p>测量原理：取「瞬间电流 × 端电压」。数据来自框架 BatteryManager 与系统节点，
 * 单位判定走 {@code Units} 的双向物理校验，最终由 {@code BatteryReader} 汇总成这一帧。</p>
 *
 * <p>它的长处是快：5Hz 实时流、负载一变立刻跟得上；短处是瞬时量天生带抖动，
 * 遇到 ROM 把电流单位报错时只能靠物理合理带纠正。</p>
 */
public final class SelfProvider implements Provider {

    @Override
    public String name() {
        return "自研引擎";
    }

    @Override
    public String principle() {
        return "瞬时功率：电流 × 端电压，5Hz 实时流，单位按物理合理带双向判定";
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public Meter measure(Context c, Snap s) {
        if (s == null) return null;
        Meter m = new Meter();
        m.ts = s.ts;
        m.voltMv = s.voltMv;
        m.curUa = s.curUa;
        m.tempTenth = s.tempTenth;
        m.powerMw = s.powerMw >= 0 ? s.powerMw : (s.voltMv > 0 && s.curUa != 0 ? 0 : -1);
        m.voltEst = s.voltEst;
        m.curEst = s.curEst;
        m.charging = s.charging;
        m.name = name();
        m.method = s.curEst ? "瞬时 · 反推电流" : (Shell.active() ? "瞬时 · 系统节点" : "瞬时 · 框架");
        int conf = 92;
        if (s.voltEst) conf -= 22;
        if (s.curEst) conf -= 30;
        if (!Shell.active()) conf -= 6;
        m.confidence = Math.max(15, Math.min(100, conf));
        if (s.voltEst && s.curEst) m.note = "电压与电流均为推算";
        else if (s.voltEst) m.note = "电压为曲线推算";
        else if (s.curEst) m.note = "电流由电荷计数器反推";
        return m;
    }
}
