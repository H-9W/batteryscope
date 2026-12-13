package com.batteryscope.app.ui;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;

/**
 * 「这些数字是怎么来的」—— 1.2 新增、1.2.1 重排的说明页。
 *
 * <p>重排思路：先给 30 秒版（四路各一句话），再给每一路的「从哪来 / 强在哪 / 弱在哪」，
 * 然后才是电池参数与采集方式。原来一屏接一屏的长段落，很容易看两句就划走。</p>
 */
public final class DataGuide {

    private DataGuide() {
    }

    public static void open(final MainActivity host) {
        host.openSheet(new Sheet(host, "这些数字是怎么来的", "30 秒看懂 · 不用记术语")
                .body(new Sheet.Body() {
                    @Override
                    public void build(final Sheet s) {
                        buildContent(host, s);
                    }
                }));
    }

    private static void buildContent(final MainActivity host, final Sheet s) {
        // ---------------------------------------------------------- 30 秒版
        GlassCard quick = s.card(28, 18);
        quick.strong(true);
        quick.addView(Ui.tv(host, "一句话", 12, Ui.REG, C.text3));
        quick.addView(Ui.value(host, "同一个功率，用四个办法各算一遍", 20));
        TextView qt = s.text("手机里没有一个「绝对准」的功率表，每个来源都有各自的毛病。"
                + "四个一起算，三个对得上就说明这个数是真的；只有一个说得很离谱，那多半是它出错了。",
                12, C.text2);
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qlp.topMargin = Ui.dp(8);
        quick.addView(qt, qlp);
        s.add(quick, 2);

        GlassCard badges = s.card(26, 16);
        badges.addView(quickRow(host, C.accent, "A", "系统自己报的电流", "随时都有，但有的机型报得不准"));
        badges.addView(quickRow(host, C.accentAlt, "B", "直接问电池驱动", "最接近真实，需要 Root / Shizuku"));
        badges.addView(quickRow(host, C.green, "C", "看电量仓掉得多快（几分钟）", "不怕瞬时抖动，要等窗口"));
        badges.addView(quickRow(host, C.orange, "D", "看电量仓掉得多快（1–1.5 分钟）", "反应快，容易被充电脉冲带偏"));
        s.add(badges, 10);

        // ---------------------------------------------------------- 双引擎（1.3）
        s.section("双引擎是什么", "两套独立实现 · 双向交叉");
        GlassCard dual = s.card(26, 16);
        dual.addView(quickRow(host, C.accent, "自研", "瞬时电流 × 端电压",
                "5Hz 实时流，负载一变立刻跟上；怕单帧坏读"));
        dual.addView(quickRow(host, C.green, "第三方", "电荷净流量积分",
                "对系统电荷计数器做成对斜率的中位数回归，和瞬时采样完全解耦；"
                        + "后台持续采样，45–90 秒铺满窗口，净流量为 0 时给 0 而不是空着"));
        TextView dualTxt = s.text("两套实现的误差来源几乎不重叠：一边怕坏帧，一边怕窗口。"
                + "差值 ≤15% 判「双源一致」取均值；15–40% 找出错较少的那一路；"
                + "超过 40% 明确标「两路分歧」，并写明常见原因，不把两个数悄悄平均掉。"
                + "第三方引擎不碰 Root / Shizuku，常规模式下也能参与验证。",
                11.5f, C.text2);
        LinearLayout.LayoutParams dualLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dualLp.topMargin = Ui.dp(7);
        dual.addView(dualTxt, dualLp);
        s.add(dual, 8);

        // ---------------------------------------------------------- 每一路
        s.section("四路分别是什么", "从哪来 · 强在哪 · 弱在哪");
        s.add(srcCard(host, s, C.accent, "A 框架服务",
                "系统电池服务报的电流 × 电压。",
                "不用 Root，所有手机都有；切页、退后台也不会断。",
                "部分厂商系统的电流是糊弄人的，一旦明显离谱会自动改用系统电量仓来算，并标「积分」。"), 8);
        s.add(srcCard(host, s, C.accentAlt, "B 系统节点",
                "直接读电池驱动暴露的 current_now / voltage_now。",
                "最贴近电池真实电流，充电、放电都准。",
                "读数会来回跳，所以取最近十几帧平均；没有 Root 或 Shizuku 时这一路是空的。"), 8);
        s.add(srcCard(host, s, C.green, "C 电荷积分（长窗）",
                "不看电流，看电量仓在最近几分钟里少了多少电，再除以时间。",
                "不怕瞬时抖动，适合看「这一段时间平均用多少」。",
                "要等几分钟才有数；满电静置时电量仓不动，会显示「静止 · 0 W」。"), 8);
        s.add(srcCard(host, s, C.orange, "D 短窗差分",
                "同一个电量仓，只看最近 1–1.5 分钟（最短 20 秒）。",
                "反应快，刚打开游戏、刚插上充电这种突变它能立刻反映出来。",
                "窗口短，容易被充电时的脉冲带偏，所以只当参考。"), 8);

        s.section("什么时候看哪一路", "照这个用就不会纠结");
        GlassCard pick = s.card(26, 16);
        pick.addView(useRow(host, "想知道现在到底用多少电", "看 B；没有 Root 就看 A"));
        pick.addView(useRow(host, "想比较这段时间的平均功耗", "看 C"));
        pick.addView(useRow(host, "刚打开一个大应用，想看它多费电", "看 D 的变化，再用 B 确认"));
        pick.addView(useRow(host, "几路对不上", "先看是不是插着电源：充电时瞬时值天然高于净值"));
        s.add(pick, 8);

        // ---------------------------------------------------------- 首页数字（1.3.5 新增）
        s.section("首页那几个数字", "各算各的，别混着比");
        GlassCard home = s.card(26, 16);
        home.addView(infoBlock(host, s, "当前功率",
                "此刻的瞬时值，5Hz 刷新。看一眼「现在在干什么」用它，别看它的平均值。"));
        home.addView(infoBlock(host, s, "近一分钟 / 均值",
                "最近 60 秒的算术平均。瞬时值会抖，这一行才是「稳定在什么水平」。"));
        home.addView(infoBlock(host, s, "今日损耗",
                "今天零点到现在累计放掉的电荷（mAh），只累加放电段，充电段不算进去。"
                + "所以早上拔电后用一天，晚上这个数就是今天的实际用量。"));
        home.addView(infoBlock(host, s, "预计可用",
                "用今天的平均放电速度反推「还能撑多久」，按 60 秒绝对均值电流算。"
                + "刚插上电、或者今天还没怎么用，这个数会明显偏大 —— 它只是估算，不是承诺。"));
        home.addView(infoBlock(host, s, "排行里的占比",
                "系统记录的每个应用用电，按前台时长与实测总损耗分摊。同一小时里所有应用加起来约等于 100%，"
                + "系统自身与屏幕的耗电单独列在「系统」一项。"));
        s.add(home, 8);

        s.section("三个最容易误会的地方", "对上号就不吵架了");
        GlassCard mis = s.card(26, 16);
        mis.addView(useRow(host, "「功率 0 W，是不是坏了？」",
                "大概率是满电静置：电池没在充也没在放，瞬时电流就是 0，图表会显示「静止」"));
        mis.addView(useRow(host, "「首页 3 W，排行加起来 9 W」",
                "首页是瞬时功率，排行是这一小时累计的电荷量，单位不同；"
                        + "要看同一口径，去详情页看「近一分钟」和今日损耗"));
        mis.addView(useRow(host, "「健康度 83%，系统却说电池良好」",
                "系统状态讲的是充电安不安全，健康度讲的是容量还剩多少，两件事"));
        s.add(mis, 8);

        // ---------------------------------------------------------- 电池参数
        s.section("电池那几行是什么", "最容易看错的地方");
        GlassCard bat = s.card(26, 16);
        bat.addView(infoBlock(host, s, "满充容量", "这块电池现在从 0 充满实际能装多少电。"
                + "是电池芯片每次充放电自己学出来的，不是厂家写死的。"));
        bat.addView(infoBlock(host, s, "设计容量", "出厂标称容量，比如 5.00 Ah，是「新电池该有的样子」。"));
        bat.addView(infoBlock(host, s, "容量健康度", "满充容量 ÷ 设计容量。新电池 5.00 Ah，现在只能装 4.13 Ah，"
                + "就是 83%。数字越低，续航越短。"));
        bat.addView(infoBlock(host, s, "系统状态", "这是安全等级：良好 / 过热 / 过冷 / 电压过高。"
                + "它只看充电安不安全，不代表还剩多少容量 —— 所以「系统说良好」和「健康度 83%」可以同时成立。"));
        bat.addView(infoBlock(host, s, "循环次数", "完整充放一次算一次。565 次大约等于每天一充用一年半。"));
        bat.addView(infoBlock(host, s, "电池技术", "电芯类型，常见 Li-poly（锂聚合物）、Li-ion（锂离子）。"));
        s.add(bat, 8);

        GlassCard audit = s.card(26, 16);
        audit.addView(Ui.tv(host, "为什么还要「电池数据核对」", 13.5f, Ui.SEMI, C.text));
        TextView at = s.text("容量是电池芯片「学」出来的，会漂。所以详情页把三套算法摆在一起："
                + "① 芯片学的满充容量；② 电量仓 ÷ 当前百分比；③ 历次充电「充进去多少 ÷ 涨了几个点」。"
                + "三路接近 → 高可信；只有一路 → 中；互相打架 → 直接告诉你以谁为准。", 11.5f, C.text2);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(6);
        audit.addView(at, alp);
        s.add(audit, 8);

        // ---------------------------------------------------------- 体检评分口径
        s.section("体检分怎么打", "四项加权 · 缺项不计");
        GlassCard hc = s.card(26, 16);
        hc.addView(Ui.tv(host, "只看本机读得到的那几项", 13.5f, Ui.SEMI, C.text));
        TextView ht = s.text("· 容量健康度 40 分：内核满充容量 ÷ 设计容量，超出 50%–125% 的直接不采信。\n"
                + "· 循环次数 20 分：直接读 cycle_count，读不到就不算这一项。\n"
                + "· 充电温度 20 分：近 30 天每次充电的峰值电芯温度，按最热的那次给分。\n"
                + "· 深度放电 20 分：近 7 天每天的最低电量，落到 10% 以下算一天；"
                + "1.4.1 起按当天出现过的最低值判断，不再只看当天收尾电量。\n"
                + "缺项直接不计权重，也不拿默认值补分；可用项少于两项时不给总分，"
                + "只把已有的项列出来并写清还差什么。", 11.5f, C.text2);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = Ui.dp(6);
        hc.addView(ht, hlp);
        s.add(hc, 8);

        // ---------------------------------------------------------- 数据怎么来 + 真实性
        s.section("数据怎么来的", "只读，不联网");
        GlassCard how = s.card(26, 16);
        how.addView(infoBlock(host, s, "系统框架", "Android 的电池广播（电量、电压、温度、充电状态）。不需要 Root。"));
        how.addView(infoBlock(host, s, "电池驱动文件", "电压 / 电流 / 温度 / 满充容量 / 循环次数，应用只读不写。"
                + "需要 Root 或 Shizuku。"));
        how.addView(infoBlock(host, s, "系统用电统计", "系统按应用算的耗电，应用只读这份统计做差，不改系统设置。"));
        how.addView(infoBlock(host, s, "本机数据库", "上面三样存在手机里，只有你点导出 / 备份时才写文件。"));
        s.add(how, 8);

        GlassCard real = s.card(26, 16);
        real.addView(Ui.tv(host, "怎么保证不瞎编", 13.5f, Ui.SEMI, C.text));
        TextView rt = s.text("· 每行都标来源（直读 / 积分 / 分窗 / 静止），不混在一起充数。\n"
                + "· 明显不合理的直接丢：电压 <1 V 或 >60 V、容量比例 <50% 或 >125%、"
                + "单次差分 >5000 mAh、峰值 >30 W 且高于均值 3 倍。\n"
                + "· 读不到就显示「--」或「累积中」，不用 0 或猜的数顶上。\n"
                + "· 关键结论（功率、健康度）都走多路交叉，不看单点。", 11.5f, C.text2);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = Ui.dp(6);
        real.addView(rt, rlp);
        s.add(real, 8);

        s.section("你可以自己验", "三步就够");
        GlassCard chk = s.card(26, 16);
        chk.addView(useRow(host, "① 对比系统设置", "设置 → 电池 → 电池健康 / 更多电池信息，对一下容量与状态"));
        chk.addView(useRow(host, "② 完整充放一次", "从 20% 以下充到 100%，看「容量健康度」和「充电会话推定」是否稳定"));
        chk.addView(useRow(host, "③ 看三路是否一致", "详情页 →「电池数据核对」，三路接近就是高可信"));
        s.add(chk, 8);

        GlassCard foot = s.card(24, 16);
        foot.addView(s.text("这一页只讲人话；具体算法与阈值在 README 的「设计细节」里，"
                + "应用里所有口径都以这一页为准。", 11, C.text3));
        s.add(foot, 10);

        s.pairActions("看首页数字", new Runnable() {
            @Override
            public void run() {
                s.close();
            }
        }, "知道了", new Runnable() {
            @Override
            public void run() {
                s.close();
            }
        });
    }

    // ---------------------------------------------------------------- 小部件

    private static View quickRow(MainActivity host, int color, String letter, String what, String why) {
        LinearLayout r = Ui.row(host);
        r.setPadding(0, Ui.dp(7), 0, Ui.dp(7));
        TextView chip = Ui.tv(host, letter, 12, Ui.SEMI, 0xFFFFFFFF);
        chip.setGravity(Gravity.CENTER);
        chip.setBackground(Shapes.gradient(color, C.withAlpha(color, 0.75f), 9,
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT));
        r.addView(chip, new LinearLayout.LayoutParams(Ui.dp(26), Ui.dp(26)));
        LinearLayout mid = Ui.column(host);
        mid.setPadding(Ui.dp(10), 0, 0, 0);
        mid.addView(Ui.tv(host, what, 12.5f, Ui.SEMI, C.text));
        mid.addView(Ui.tv(host, why, 10.5f, Ui.REG, C.text3));
        r.addView(mid, Ui.lpw(1));
        return r;
    }

    private static View srcCard(MainActivity host, Sheet s, int color, String title,
                                String from, String good, String bad) {
        GlassCard card = s.card(26, 16);
        LinearLayout h = Ui.row(host);
        TextView chip = Ui.tv(host, title.substring(0, 1), 11, Ui.SEMI, 0xFFFFFFFF);
        chip.setGravity(Gravity.CENTER);
        chip.setBackground(Shapes.round(color, 9));
        h.addView(chip, new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
        TextView t = Ui.tv(host, title, 13.5f, Ui.SEMI, C.text);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = Ui.dp(8);
        h.addView(t, tlp);
        card.addView(h);
        card.addView(tagLine(host, "从哪来", from));
        card.addView(tagLine(host, "强在哪", good));
        card.addView(tagLine(host, "弱在哪", bad));
        return card;
    }

    private static View tagLine(MainActivity host, String tag, String text) {
        LinearLayout r = Ui.row(host);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(6);
        r.setLayoutParams(lp);
        TextView t = Ui.tv(host, tag, 10.5f, Ui.SEMI, C.text3);
        r.addView(t, new LinearLayout.LayoutParams(Ui.dp(46),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView v = Ui.tv(host, text, 11.5f, Ui.REG, C.text2);
        v.setLineSpacing(Ui.dpf(2), 1f);
        r.addView(v, Ui.lpw(1));
        return r;
    }

    private static View useRow(MainActivity host, String when, String how) {
        LinearLayout box = Ui.column(host);
        box.setPadding(0, Ui.dp(7), 0, Ui.dp(7));
        box.addView(Ui.tv(host, when, 12.5f, Ui.SEMI, C.text));
        TextView h = Ui.tv(host, how, 11, Ui.REG, C.text3);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(2);
        box.addView(h, lp);
        return box;
    }

    private static View infoBlock(MainActivity host, Sheet s, String title, String desc) {
        LinearLayout col = Ui.column(host);
        col.setPadding(0, Ui.dp(9), 0, 0);
        col.addView(Ui.tv(host, title, 13, Ui.SEMI, C.text));
        TextView d = s.text(desc, 11.5f, C.text2);
        d.setGravity(Gravity.START);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(3);
        col.addView(d, tlp);
        return col;
    }
}
