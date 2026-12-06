package com.batteryscope.app.data;

import com.batteryscope.app.App;
import com.batteryscope.app.Fmt;
import com.batteryscope.app.core.Shell;

import java.util.List;
import java.util.Locale;

/**
 * 电池参数核对（1.2）。
 *
 * <p>为什么单独做这一层：1.1.x 的健康度是「满充容量 ÷ 设计容量」直接算出来的，用户在系统里
 * 看到的是「电池状态：良好」，两边对不上就很容易以为应用算错了。其实它们是两件事：</p>
 *
 * <ul>
 *   <li>系统 / 内核的 health 是**安全等级** —— 看电压、温度、充电行为有没有异常，
 *       Good 只代表「现在充电是安全的」，不代表电芯还剩多少容量。</li>
 *   <li>容量健康度是**还能装多少电** —— 满充容量（内核学习到的实际满电容量）÷ 设计容量。</li>
 * </ul>
 *
 * <p>所以这里不只给一个百分比，而是把三路互相独立的容量估算都摆出来，做一次交叉核对：
 * ① 内核学习值 charge_full；② 电荷计数器 ÷ 当前电量（比例推定）；③ 历史充电会话的
 * 「充入 mAh ÷ 涨了几个百分点」。三路能对上就给「可信」；对不上会明确说是哪一路漂移，
 * 而不是含糊地给一个数字。</p>
 */
public final class BatteryAudit {

    public static final int CONF_LOW = 0;
    public static final int CONF_MID = 1;
    public static final int CONF_HIGH = 2;

    /** 内核学习到的满充容量（mAh），0 表示没读到 */
    public double fullMah;
    /** 出厂设计容量（mAh），0 表示没读到 */
    public double designMah;
    /** 容量健康度（%），-1 表示算不出 */
    public double healthPct = -1;
    /** 电荷计数器比例推定的容量（mAh），0 表示不可用 */
    public double ccEstMah;
    /** 充电会话推定的容量（mAh），0 表示样本不足 */
    public double sessionEstMah;
    /** 参与推定的会话条数 */
    public int sessionCount;
    /** 循环次数，-1 未知 */
    public int cycles = -1;
    /** 电池技术，null 未知 */
    public String tech;
    /** 内核 health 原文（Good / Overheat / Cold ...），null 未知 */
    public String sysHealthRaw;
    /** 系统状态中文（良好 / 过热 ...） */
    public String sysHealthText = "未知";
    /** 壳温（℃），NaN 未知 */
    public double tempC = Double.NaN;
    /** 当前电量（%），-1 未知 */
    public int level = -1;

    public int confidence = CONF_LOW;
    /** 一句话结论（大白话） */
    public String verdict = "还没读到足够的电池参数";
    /** 给用户看的补充说明（为什么和系统显示不一样） */
    public String note;

    /** 读一次：慢变量来自 sysfs 缓存，会话样本来自本地库，都不阻塞 UI 线程 */
    public static BatteryAudit run() {
        BatteryAudit a = new BatteryAudit();
        Snap s = BatteryReader.latest(60000L);

        Shell.SysData d = Shell.peekSysfsDetail();
        // peek 只读缓存：首次进入（服务还没读过）时缓存是空，这里主动读一次，
        // 否则满充容量 / 循环次数会一直显示「--」，明明有 Root 却像没权限
        if (d == null || !d.ok) {
            try {
                d = Shell.readSysfsDetail();
            } catch (Throwable ignored) {
            }
        }
        if (d != null && d.ok) {
            a.fullMah = d.fullUah / 1000.0;
            a.designMah = d.designUah / 1000.0;
            a.cycles = d.cycles;
            a.sysHealthRaw = d.health;
        }
        if (s != null) {
            if (a.fullMah <= 0) a.fullMah = s.fullUah / 1000.0;
            if (a.designMah <= 0) a.designMah = s.designUah / 1000.0;
            if (a.cycles < 0) a.cycles = s.cycles;
            if (a.sysHealthRaw == null) a.sysHealthRaw = s.sysHealth;
            if (a.tech == null) a.tech = s.tech;
            a.level = (int) Math.round(s.levelPct());
            if (s.tempTenth > 0) a.tempC = s.tempTenth / 10.0;
        }
        // 框架广播兜底：技术类型与安全等级这两项即使没有 sysfs 也能从 sticky intent 拿到
        try {
            android.content.Intent it = App.ctx().registerReceiver(null,
                    new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
            if (it != null) {
                if (a.tech == null) {
                    a.tech = it.getStringExtra(android.os.BatteryManager.EXTRA_TECHNOLOGY);
                }
                if (a.sysHealthRaw == null) {
                    int h = it.getIntExtra(android.os.BatteryManager.EXTRA_HEALTH, -1);
                    if (h > 0) a.sysHealthRaw = healthText(h);
                }
            }
        } catch (Throwable ignored) {
        }

        // ① 内核学习值 ÷ 设计容量 —— 主判据，但要先做合理性校验
        if (a.fullMah > 0 && a.designMah > 0) {
            double ratio = a.fullMah / a.designMah;
            if (ratio >= 0.5 && ratio <= 1.25) {
                a.healthPct = ratio * 100.0;
            }
        }

        // ② 电荷计数器 ÷ 当前电量：反映的是最后一次校准后的计数器，长期会漂
        if (s != null && s.ccUah > 0 && a.level >= 20 && a.level <= 90) {
            a.ccEstMah = s.ccUah / 1000.0 / (a.level / 100.0);
        }

        // ③ 充电会话推定：只取「涨幅 ≥ 10 个百分点、充入 ≥ 300 mAh」的完整记录
        try {
            Repo repo = App.repo();
            List<Repo.ChargeRec> list = repo.charges(30);
            double sum = 0;
            int n = 0;
            for (Repo.ChargeRec r : list) {
                if (!r.done || r.mah < 300) continue;
                double gain = r.pctEnd - r.pctStart;
                if (gain < 10) continue;
                double est = r.mah / (gain / 100.0);
                if (est < 100 || est > 12000) continue;
                sum += est;
                n++;
            }
            if (n > 0) {
                a.sessionEstMah = sum / n;
                a.sessionCount = n;
            }
        } catch (Throwable ignored) {
        }

        a.sysHealthText = healthText(a.sysHealthRaw);

        // ---------------- 结论：三路能对上才算「可信」
        if (a.healthPct < 0) {
            a.confidence = CONF_LOW;
            a.verdict = a.fullMah > 0
                    ? "满充容量或设计容量读数异常，这次不显示百分比"
                    : "还没读到满充容量，激活 Root / Shizuku 后才有";
            return a;
        }
        boolean sessionOk = a.sessionEstMah > 0
                && Math.abs(a.sessionEstMah - a.fullMah) / a.fullMah <= 0.15;
        boolean ccOk = a.ccEstMah > 0
                && Math.abs(a.ccEstMah - a.fullMah) / a.fullMah <= 0.15;
        if (sessionOk && ccOk) {
            a.confidence = CONF_HIGH;
            a.verdict = "三路估算一致，容量健康度可信";
        } else if (sessionOk || ccOk) {
            a.confidence = CONF_MID;
            a.verdict = "两路估算一致，容量健康度基本可信";
        } else if (a.sessionEstMah > 0 || a.ccEstMah > 0) {
            a.confidence = CONF_LOW;
            a.verdict = "估算之间有偏差，以「满充容量 ÷ 设计容量」为准";
        } else {
            a.confidence = CONF_MID;
            a.verdict = "暂只有内核学习值，多充放几次后可以做交叉核对";
        }

        a.note = "系统里的「电池状态：" + a.sysHealthText + "」是安全等级 —— 看电压、温度、充电"
                + "有没有异常，并不代表电芯还剩多少容量。容量健康度看的是「现在还能装多少电」，"
                + "两者结论本来就可能不一样，不是谁算错了。";
        return a;
    }

    /** 内核 health 枚举的中文（kernel 里是字符串，框架里是数字） */
    public static String healthText(String raw) {
        if (raw == null || raw.length() == 0) return "未知";
        String v = raw.trim();
        if ("Good".equalsIgnoreCase(v)) return "良好";
        if ("Overheat".equalsIgnoreCase(v)) return "过热";
        if ("Cold".equalsIgnoreCase(v)) return "过冷";
        if ("Over voltage".equalsIgnoreCase(v)) return "电压过高";
        if ("Dead".equalsIgnoreCase(v)) return "已失效";
        if ("Unspecified failure".equalsIgnoreCase(v)) return "故障";
        return v;
    }

    /** 框架 health 数字 → 中文（没有 sysfs 时的兜底） */
    public static String healthText(int code) {
        switch (code) {
            case 2:
                return "良好";
            case 3:
                return "过热";
            case 4:
                return "已失效";
            case 5:
                return "电压过高";
            case 6:
                return "故障";
            case 7:
                return "过冷";
            default:
                return "未知";
        }
    }

    // ---------------------------------------------------------------- 展示工具

    public String fullText() {
        return fullMah > 0 ? Fmt.mah(fullMah) : "--";
    }

    public String designText() {
        return designMah > 0 ? Fmt.mah(designMah) : "--";
    }

    public String healthText2() {
        if (healthPct < 0) return "--";
        return String.format(Locale.US, "%.0f%%", healthPct);
    }

    /** 健康度一句话分级，纯大白话 */
    public String healthGrade() {
        if (healthPct < 0) return "暂无数据";
        if (healthPct >= 90) return "接近新电池";
        if (healthPct >= 80) return "轻度衰减，日常够用";
        if (healthPct >= 70) return "明显衰减，续航会变短";
        if (healthPct >= 60) return "衰减较重，建议考虑换电池";
        return "衰减严重，尽快换电池";
    }

    public String cycleText() {
        return cycles >= 0 ? cycles + " 次" : "无该节点";
    }

    public String techText() {
        return tech == null || tech.length() == 0 ? "未知" : tech;
    }

    public String confText() {
        switch (confidence) {
            case CONF_HIGH:
                return "高（三路一致）";
            case CONF_MID:
                return "中（两路或单路）";
            default:
                return "低（读数存疑）";
        }
    }
}
