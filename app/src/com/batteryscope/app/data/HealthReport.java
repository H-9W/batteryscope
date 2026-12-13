package com.batteryscope.app.data;

import com.batteryscope.app.App;
import com.batteryscope.app.Fmt;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 电池体检（1.4）。
 *
 * <p>1.3 以前的界面一直在回答「现在用了多少瓦」，这一层回答的是另一个问题：
 * <b>这块电池现在是什么状态、还能怎么用得更久</b>。数据全部来自本机已有的东西，
 * 不新开任何采集通道：</p>
 *
 * <ul>
 *   <li><b>容量</b>：内核学习的满充容量 ÷ 出厂设计容量（{@code charge_full / charge_full_design}，
 *       来自 sysfs 采样，随 Snap 一起落库）。</li>
 *   <li><b>循环次数</b>：内核 {@code cycle_count}，读不到就是读不到，不估算。</li>
 *   <li><b>充电温度</b>：近 30 天充电会话里记录的峰值电芯温度（{@code charge.temp_max}）。</li>
 *   <li><b>深度放电</b>：近 7 天 {@code day_stat} 里每天出现过的最低电量（1.4.1 起记录），
 *       落过 10% 以下算一天；这版之前的老日子没有最低值，只能退回当天的收尾电量。</li>
 * </ul>
 *
 * <p>评分只对「有数据」的项加权平均，读不到的项直接不计入权重 —— 不拿默认值凑满分，
 * 也不因为缺一项就把整份体检判成 0 分。四项都没数据时给 {@code score = -1}，
 * 界面如实说「数据还不够」并列出还需要什么。</p>
 */
public final class HealthReport {

    /** 分项等级：好看 / 留意 / 该管 */
    public static final int OK = 0;
    public static final int WARN = 1;
    public static final int BAD = 2;

    /** 一项体检指标 */
    public static final class Factor {
        public final String key;
        public final String name;
        public final String value;
        public final String hint;
        /** 0–100 的分项得分 */
        public final int score;
        /** 加权平均时的权重 */
        public final int weight;
        public final int grade;

        Factor(String key, String name, String value, String hint, int score, int weight, int grade) {
            this.key = key;
            this.name = name;
            this.value = value;
            this.hint = hint;
            this.score = score;
            this.weight = weight;
            this.grade = grade;
        }
    }

    public final List<Factor> factors = new ArrayList<>();

    /** 总分 0–100；-1 表示可用的项不足两项，不给分 */
    public int score = -1;
    /** 总分档位的短标签：状态不错 / 尚可 / 有短板 / 建议重视 / 数据不足 */
    public String label = "数据不足";
    /** 一句话结论 */
    public String verdict = "";
    /** 结论下的补充（几项有数据、最低的是哪项） */
    public String note = "";
    /** 统计口径类的追加说明（例如深度放电里有几天是老数据），没有就为空串 */
    public String noteExtra = "";
    /** 主建议 / 次建议（没有就为空串） */
    public String advice = "";
    public String advice2 = "";

    // ---------------- 容量
    public double fullMah;
    public double designMah;
    /** 容量健康度（%），-1 算不出 */
    public double healthPct = -1;
    /** 电荷计数器比例推定的容量（mAh），0 不可用 */
    public double ccEstMah;
    /** 循环次数，-1 未知 */
    public int cycles = -1;

    // ---------------- 近 7 天用电
    /** 近 7 天里有采样的天数 */
    public int days;
    /** 当天最低电量 ≤10% 的天数（1.4.1：按当天最低值算，不再只看收尾） */
    public int deepDays;
    /** 上面这些天里有几天是老数据、只能按收尾电量判断 */
    public int deepOldDays;
    public double avgDailyMah;
    public double maxDailyMah;
    /** 有数据的天里，平均每天掉几个百分点；-1 算不出 */
    public double avgPctPerDay = -1;
    public String[] chartLabels = new String[0];
    public float[] chartValues = new float[0];

    // ---------------- 近 30 天充电
    public int chargeCount;
    public int fullCount;
    public double avgChargeMah;
    /** 最高峰值温度 ℃，NaN 未记录 */
    public double hottestTemp = Double.NaN;
    /** 平均峰值温度 ℃，NaN 未记录 */
    public double avgPeakTemp = Double.NaN;

    /** 容量这条的可信度（沿用 BatteryAudit 的三档） */
    public int conf = BatteryAudit.CONF_LOW;

    private HealthReport() {
    }

    public boolean hasScore() {
        return score >= 0;
    }

    /**
     * 跑一次体检。只读本机缓存与本地库，不发 shell、不阻塞几秒，
     * 但会扫 7 天的日汇总，仍然建议放在后台线程调用。
     */
    public static HealthReport run() {
        HealthReport r = new HealthReport();
        Repo repo = App.repo();

        Snap s = null;
        try {
            s = BatteryReader.latest(180000L);
        } catch (Throwable ignored) {
        }
        if (s == null) {
            try {
                s = repo.lastSample();
            } catch (Throwable ignored) {
            }
        }
        int level = -1;
        if (s != null) {
            if (s.fullUah > 0) r.fullMah = s.fullUah / 1000.0;
            if (s.designUah > 0) r.designMah = s.designUah / 1000.0;
            r.cycles = s.cycles;
            level = (int) Math.round(s.levelPct());
            if (s.ccUah > 0 && level >= 20 && level <= 90) {
                r.ccEstMah = s.ccUah / 1000.0 / (level / 100.0);
            }
        }
        if (r.fullMah > 0 && r.designMah > 0) {
            double ratio = r.fullMah / r.designMah;
            if (ratio >= 0.5 && ratio <= 1.25) r.healthPct = ratio * 100.0;
        }
        // 三档可信度：内核值 + 计数器推定能对上才算高；只取一个就是中
        if (r.healthPct > 0) {
            boolean ccOk = r.ccEstMah > 0
                    && Math.abs(r.ccEstMah - r.fullMah) / r.fullMah <= 0.15;
            r.conf = ccOk ? BatteryAudit.CONF_HIGH : BatteryAudit.CONF_MID;
        } else {
            r.conf = BatteryAudit.CONF_LOW;
        }

        readWeek(r, repo);
        readCharges(r, repo);

        addCapacity(r);
        addCycles(r);
        addTemp(r);
        addDeep(r);

        int wsum = 0;
        int ssum = 0;
        Factor worst = null;
        Factor second = null;
        for (Factor f : r.factors) {
            wsum += f.weight;
            ssum += f.score * f.weight;
            if (worst == null || f.score < worst.score) {
                second = worst;
                worst = f;
            } else if (second == null || f.score < second.score) {
                second = f;
            }
        }
        if (wsum > 0 && r.factors.size() >= 2) {
            r.score = Math.round(ssum / (float) wsum);
        }

        // ---------------- 结论
        if (r.score < 0) {
            r.label = "数据不足";
            r.verdict = r.factors.isEmpty()
                    ? "还没有可以打分的项目，先正常用一天再来看"
                    : "只有一项有数据，先不给总分";
            StringBuilder need = new StringBuilder();
            if (r.healthPct <= 0) need.append("· 容量要 Root / Shizuku 才能读到内核满充容量\n");
            if (r.cycles < 0) need.append("· 循环次数同样来自内核节点\n");
            if (r.chargeCount == 0) need.append("· 充电温度需要至少一次充电记录\n");
            if (r.days < 3) need.append("· 深度放电要看近 7 天里至少 3 天的用电\n");
            r.note = need.length() == 0 ? "已经有的项目都在上面，继续用会补全。"
                    : "还差这些：\n" + need.toString().trim();
            r.advice = "先按平常的方式用一两天：白天正常放电、晚上充一次电，再回来体检。";
        } else {
            if (r.score >= 85) {
                r.label = "状态不错";
                r.verdict = "这块电池目前挺健康，按平常的方式用就行。";
            } else if (r.score >= 70) {
                r.label = "尚可";
                r.verdict = "整体还能用，有一项值得留意。";
            } else if (r.score >= 55) {
                r.label = "有短板";
                r.verdict = "有两项在拖后腿，照下面的建议调一下会好不少。";
            } else {
                r.label = "建议重视";
                r.verdict = "衰减或使用习惯的问题比较明显，建议认真看一下。";
            }
            r.note = r.factors.size() + " 项有数据参与打分，最低的是「"
                    + worst.name + "」" + worst.score + " 分；"
                    + "读不到的项目没有计分，也没有拿默认值补。";
            r.advice = adviceOf(worst);
            if (r.score < 70 && second != null) r.advice2 = adviceOf(second);
        }
        return r;
    }

    // ---------------------------------------------------------------- 取数

    private static void readWeek(HealthReport r, Repo repo) {
        List<Repo.DayBar> bars = new ArrayList<>();
        try {
            bars = repo.bars(7);
        } catch (Throwable ignored) {
        }
        float[] vals = new float[7];
        String[] labels = new String[7];
        double sum = 0;
        int n = 0;
        double pctSum = 0;
        int pctN = 0;
        for (int i = 0; i < bars.size() && i < 7; i++) {
            Repo.DayBar b = bars.get(i);
            vals[i] = (float) Math.max(0, b.mah);
            labels[i] = b.day != null && b.day.length() >= 5
                    ? b.day.substring(b.day.length() - 5) : "";
            // 有采样才算「这一天有数据」：升级前的老日子可能只留了电量、没有 mAh
            boolean has = b.samples > 0 && (b.mah > 0 || b.pctStart > 0 || b.pctEnd > 0);
            if (!has) continue;
            n++;
            sum += Math.max(0, b.mah);
            if (b.mah > r.maxDailyMah) r.maxDailyMah = b.mah;
            if (b.pctStart > 0 && b.pctEnd > 0 && b.pctStart >= b.pctEnd) {
                pctSum += b.pctStart - b.pctEnd;
                pctN++;
            }
            if (b.pctMin > 0) {
                // 1.4.1：看当天出现过的最低电量。白天掉到 5%、晚上充满，
                // 以前按收尾电量会算成「没深放」，这正是体检最该抓到的习惯。
                if (b.pctMin <= 10) r.deepDays++;
            } else if (b.pctEnd > 0 && b.pctEnd <= 10) {
                r.deepDays++;
                r.deepOldDays++;
            }
        }
        r.days = n;
        r.avgDailyMah = n > 0 ? sum / n : 0;
        r.avgPctPerDay = pctN > 0 ? pctSum / pctN : -1;
        r.chartLabels = labels;
        r.chartValues = vals;
    }

    private static void readCharges(HealthReport r, Repo repo) {
        List<Repo.ChargeRec> list = new ArrayList<>();
        try {
            list = repo.charges(80);
        } catch (Throwable ignored) {
        }
        long from = System.currentTimeMillis() - 30L * 24 * 3600 * 1000;
        double mahSum = 0;
        int mahN = 0;
        double tMax = -1;
        double tSum = 0;
        int tN = 0;
        for (Repo.ChargeRec c : list) {
            if (c.start < from) continue;
            r.chargeCount++;
            if (c.mah > 0) {
                mahSum += c.mah;
                mahN++;
            }
            if (c.tempMax > 0) {
                if (c.tempMax > tMax) tMax = c.tempMax;
                tSum += c.tempMax;
                tN++;
            }
            if (c.pctEnd >= 95) r.fullCount++;
        }
        r.avgChargeMah = mahN > 0 ? mahSum / mahN : 0;
        if (tN > 0) {
            r.hottestTemp = tMax;
            r.avgPeakTemp = tSum / tN;
        }
    }

    // ---------------------------------------------------------------- 分项

    private static void addCapacity(HealthReport r) {
        if (r.healthPct <= 0) return;
        double h = r.healthPct;
        int sc;
        int g;
        if (h >= 90) {
            sc = 95;
            g = OK;
        } else if (h >= 85) {
            sc = 86;
            g = OK;
        } else if (h >= 80) {
            sc = 76;
            g = WARN;
        } else if (h >= 70) {
            sc = 56;
            g = WARN;
        } else if (h >= 60) {
            sc = 36;
            g = BAD;
        } else {
            sc = 16;
            g = BAD;
        }
        String hint;
        if (h > 100) hint = "内核学习容量高于出厂标称，按满分计；新电池或刚校准完常见";
        else if (h >= 90) hint = "接近新电池，容量几乎没掉";
        else if (h >= 80) hint = "轻度衰减，续航略有缩短，日常够用";
        else if (h >= 70) hint = "明显衰减，重度使用会感觉续航变短";
        else if (h >= 60) hint = "衰减较重，可以开始考虑换电池";
        else hint = "衰减严重，续航会很吃力";
        r.factors.add(new Factor("capacity", "容量健康度",
                Fmt.pct(h) + " · " + Fmt.mah(r.fullMah) + " / " + Fmt.mah(r.designMah),
                "满充容量 ÷ 设计容量；" + hint, sc, 40, g));
    }

    private static void addCycles(HealthReport r) {
        if (r.cycles <= 0) return;
        int c = r.cycles;
        int sc;
        int g;
        if (c <= 300) {
            sc = 95;
            g = OK;
        } else if (c <= 500) {
            sc = 86;
            g = OK;
        } else if (c <= 700) {
            sc = 64;
            g = WARN;
        } else if (c <= 900) {
            sc = 40;
            g = BAD;
        } else {
            sc = 22;
            g = BAD;
        }
        r.factors.add(new Factor("cycles", "循环次数", c + " 次",
                "完整充放一次记一次；手机电池一般 800 次后剩 80% 容量", sc, 20, g));
    }

    private static void addTemp(HealthReport r) {
        if (Double.isNaN(r.hottestTemp) || r.hottestTemp <= 0) return;
        double t = r.hottestTemp;
        int sc;
        int g;
        if (t <= 38) {
            sc = 95;
            g = OK;
        } else if (t <= 41) {
            sc = 80;
            g = OK;
        } else if (t <= 44) {
            sc = 55;
            g = WARN;
        } else {
            sc = 30;
            g = BAD;
        }
        String hint = t <= 38 ? "充电时电芯温度控制得不错"
                : (t <= 44 ? "偏热，长期高温会加速老化" : "过烫，充电环境需要改善");
        String value = String.format(Locale.US, "最高 %.1f ℃", t);
        if (!Double.isNaN(r.avgPeakTemp)) {
            value += String.format(Locale.US, " · 平均峰值 %.1f ℃", r.avgPeakTemp);
        }
        r.factors.add(new Factor("temp", "充电温度", value, hint, sc, 20, g));
    }

    private static void addDeep(HealthReport r) {
        // 少于 3 天不下结论：一两天里恰好放到 10% 不能说明习惯问题
        if (r.days < 3) return;
        int d = r.deepDays;
        int sc;
        int g;
        if (d == 0) {
            sc = 95;
            g = OK;
        } else if (d == 1) {
            sc = 80;
            g = OK;
        } else if (d <= 3) {
            sc = 58;
            g = WARN;
        } else {
            sc = 30;
            g = BAD;
        }
        r.factors.add(new Factor("deep", "深度放电",
                "近 7 天 " + d + " / " + r.days + " 天最低电量到过 10% 以下",
                d == 0 ? "没有把电放空过，这个习惯对电芯友好"
                        : "经常放到很低会加速容量衰减，20%–80% 区间最舒服",
                sc, 20, g));
        if (r.deepOldDays > 0 && d > 0) {
            // 老数据只能按收尾电量看，数字可能偏小，界面上说清楚来源
            r.noteExtra = "深度放电里有 " + r.deepOldDays
                    + " 天是 1.4.1 之前的数据，只记了当天收尾电量，可能少算了中途放空的天数。";
        }
    }

    private static String adviceOf(Factor f) {
        if (f == null) return "";
        if ("capacity".equals(f.key)) {
            return f.grade == BAD
                    ? "容量衰减比较明显：把充电上限控制在 80%–90%、别长期插着满电，重度使用可以去做一次官方电池检测。"
                    : "容量还有不少余量：日常保持 20%–80% 区间、避免长时间满电插着，能把这个数字维持更久。";
        }
        if ("cycles".equals(f.key)) {
            return "循环次数属于正常老化：它只增不减，能做的是别在高温下充电、别长期满电静置。";
        }
        if ("temp".equals(f.key)) {
            return "充电时温度偏高：拿掉厚壳、别放在被子或枕头下充，也别边充边跑大型游戏。";
        }
        if ("deep".equals(f.key)) {
            return "有几天放到了 10% 以下：尽量在 20% 左右就充，别等自动关机，电芯会更耐用。";
        }
        return "";
    }

    // ---------------------------------------------------------------- 展示

    /** 首页入口卡上那一行字 */
    public String entryLine() {
        if (score < 0) {
            return factors.isEmpty() ? "还没有数据 · 先用一天再来" : "数据还不够 · 只有一项";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(score).append(" 分 · ").append(label);
        if (healthPct > 0) sb.append(" · 容量 ").append(Fmt.pct(healthPct));
        else if (cycles > 0) sb.append(" · 循环 ").append(cycles).append(" 次");
        return sb.toString();
    }

    public String confText() {
        switch (conf) {
            case BatteryAudit.CONF_HIGH:
                return "高";
            case BatteryAudit.CONF_MID:
                return "中";
            default:
                return "低";
        }
    }

    /** 分项等级的中文短标签 */
    public static String gradeText(int grade) {
        switch (grade) {
            case OK:
                return "正常";
            case WARN:
                return "留意";
            default:
                return "该管";
        }
    }
}
