package com.batteryscope.app.ui;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;

/**
 * 「这些数字是怎么来的」—— 1.2 新增的说明页。
 *
 * <p>多核验证、健康度、循环次数这些东西，原来只在设置页的“统计口径”里塞了几行术语，
 * 普通用户看不懂，也分不清「系统说电池良好」和「应用说健康度 83%」到底谁对。
 * 这一页全部用大白话：每一路数据是干什么的、怎么拿到的、为什么会不一样、
 * 怎么自己验证一遍。</p>
 */
public final class DataGuide {

    private DataGuide() {
    }

    /** 在宿主上打开说明页 */
    public static void open(final MainActivity host) {
        host.openSheet(new Sheet(host, "这些数字是怎么来的", "多核验证 · 电池参数 · 采集方式")
                .body(new Sheet.Body() {
                    @Override
                    public void build(final Sheet s) {
                        buildContent(host, s);
                    }
                }));
    }

    private static void buildContent(final MainActivity host, final Sheet s) {
        // ---------------------------------------------------------- 开场
        GlassCard intro = s.card(26, 16);
        intro.addView(Ui.tv(host, "先说清楚：这个应用在看三件事", 14, Ui.SEMI, C.text));
        TextView t = s.text("① 现在正在用多少电（功率 / 电压 / 电流，每秒更新）；\n"
                + "② 这块电池现在还能装多少电（容量、健康度、循环次数）；\n"
                + "③ 这些电被谁用掉了（应用排行、屏幕 / 处理器等分项）。\n"
                + "下面按这三件事分别说，尽量不用术语。", 12, C.text2);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(8);
        intro.addView(t, lp);
        s.add(intro, 2);

        // ---------------------------------------------------------- 多核验证
        s.section("多核验证是干什么的", "四路互相核对");
        GlassCard why = s.card(26, 16);
        why.addView(Ui.tv(host, "一句话：怕一路读数不准，所以用四个独立来源算同一个功率", 13.5f,
                Ui.SEMI, C.text));
        TextView w = s.text("手机里没有一个「绝对正确」的功率表。系统自己报的电流、电池驱动给的电流、"
                + "电池电量仓掉电的速度，都是估算，各有各的毛病。四个来源一起算，"
                + "如果三个都指向 1.1 W，那就基本可以确定是 1.1 W；如果只有一个说 3 W，"
                + "那多半是这一路出问题了 —— 这就是「一致性」分数的意义。", 12, C.text2);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.topMargin = Ui.dp(8);
        why.addView(w, wlp);
        s.add(why, 2);

        GlassCard src = s.card(26, 16);
        src.addView(Ui.tv(host, "四路分别是什么", 14, Ui.SEMI, C.text));
        src.addView(srcRow(host, s, C.accent, "A 框架服务",
                "系统自己报的电流 × 电压。随时都有，但有些机型（尤其厂商定制系统）报的电流是糊弄人的，"
                        + "所以这一路一旦明显离谱，会自动改用系统电量仓来算，并标注「积分」。"));

        src.addView(srcRow(host, s, C.accentAlt, "B 系统节点",
                "直接问电池驱动要 current_now / voltage_now，最接近电池真实情况。"
                        + "需要 Root 或 Shizuku；缺点是读数本身在跳，所以取最近十几帧的平均。"));

        src.addView(srcRow(host, s, C.green, "C 电荷积分（长窗）",
                "不算电流，改看「电量仓」在最近几分钟里掉了多少电，再除以时间。"
                        + "好处是不怕瞬时抖动；坏处是要等几分钟才有一个数，适合看整体水平。"));

        src.addView(srcRow(host, s, C.orange, "D 短窗差分",
                "同一个电量仓，只看最近一分钟。反应快，能抓到「刚打开游戏」这种突变；"
                        + "但也更容易被充电时的脉冲带偏。"));
        s.add(src, 10);

        GlassCard diff = s.card(26, 16);
        diff.addView(Ui.tv(host, "为什么四个数会对不上", 14, Ui.SEMI, C.text));
        TextView d = s.text("· 瞬时 vs 净值：A、B 量的是「此刻流过的电流」，C、D 量的是"
                + "「这段时间搬进去多少电」。插着 USB 涓流充电时，前者天然高于后者，这属于正常。\n"
                + "· 电量仓有量化台阶：电池按 1 mAh 一格记账，短窗口里可能一格都没动，"
                + "这时 C、D 会显示「累积中」，不是坏了。\n"
                + "· 计数器会漂：电量仓的「满电量」是内核自己学的，用久了会偏；"
                + "所以应用同时保留「满充容量」与「会话实测」两套数据互相验。", 12, C.text2);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(8);
        diff.addView(d, dlp);
        s.add(diff, 10);

        // ---------------------------------------------------------- 电池参数
        s.section("电池那几行参数是什么", "健康度为什么会和系统不一样");
        GlassCard bat = s.card(26, 16);
        bat.addView(infoBlock(host, s, "满充容量", "这块电池现在从 0 充满，实际能装进去多少电。"
                + "这个数是电池管理芯片根据每次充放电自己学出来的，不是厂家写死的。"));
        bat.addView(infoBlock(host, s, "设计容量", "出厂标称的容量，比如 5.00 Ah。它是「新电池应该有的样子」。"));
        bat.addView(infoBlock(host, s, "健康度", "满充容量 ÷ 设计容量。比如 4.13 ÷ 5.00 ≈ 83%，"
                + "意思是新电池能装 5 Ah，现在只装得下 4.13 Ah。数字越低，续航越短。"));
        bat.addView(infoBlock(host, s, "循环次数", "完整充放一次算一次（比如从 0 到 100 再回到 0）。"
                + "565 次大约相当于每天一充用一年半。"));
        bat.addView(infoBlock(host, s, "电池技术", "电芯类型，常见的是 Li-poly（锂聚合物）、Li-ion（锂离子）。"));
        bat.addView(infoBlock(host, s, "电池状态", "这是**安全等级**：良好 / 过热 / 过冷 / 电压过高。"
                + "它看的是现在充电安不安全，不代表电芯还剩多少容量。"
                + "所以「系统显示良好」和「健康度 83%」可以同时成立，并不矛盾。"));
        s.add(bat, 10);

        GlassCard hw = s.card(26, 16);
        hw.addView(Ui.tv(host, "那到底以哪个为准？", 14, Ui.SEMI, C.text));
        TextView h = s.text("看容量衰减，以「健康度」为准；看充电安全，以「电池状态」为准。"
                + "应用里点「电池数据核对」，会把三套独立算法都摆出来：\n"
                + "① 内核学习到的满充容量；\n"
                + "② 电量仓 ÷ 当前百分比（比例推定）；\n"
                + "③ 历史充电会话「充进去多少 mAh ÷ 涨了几个百分点」。\n"
                + "三路接近就标「高可信」；只有一路可用就标「中」；互相打架会直接说明以谁为准，"
                + "不会含糊地丢一个百分比给你。", 12, C.text2);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = Ui.dp(8);
        hw.addView(h, hlp);
        s.add(hw, 10);

        // ---------------------------------------------------------- 采集与真实性
        s.section("数据是怎么拿到的", "只读，不联网");
        GlassCard how = s.card(26, 16);
        how.addView(infoBlock(host, s, "系统框架", "Android 的 BatteryManager / 电量广播。不需要 Root，"
                + "所有手机都有，但精度取决于厂商实现。"));
        how.addView(infoBlock(host, s, "系统文件（sysfs）", "电池驱动直接暴露的数值，比如电压、电流、温度、"
                + "满充容量、循环次数。需要 Root 或 Shizuku，应用只读不写。"));
        how.addView(infoBlock(host, s, "系统用电统计（batterystats）", "系统自己按应用算的耗电。"
                + "应用只读取这份统计做差，不修改系统设置。"));
        how.addView(infoBlock(host, s, "本机数据库", "上面三样拿到的数据存在手机里，"
                + "只在你点「导出 / 备份」时才写文件，没有任何联网行为。"));
        s.add(how, 10);

        GlassCard real = s.card(26, 16);
        real.addView(Ui.tv(host, "怎么保证数字不瞎编", 14, Ui.SEMI, C.text));
        TextView r = s.text("· 每行数据都标了来源（框架 / 直读 / 积分 / 分窗），不混在一起充数。\n"
                + "· 明显不合理的读数直接丢掉：电压低于 1 V 或高于 60 V、容量比例小于 50% 或大于 125%、"
                + "单次差分超过 5000 mAh、峰值功率超过 30 W 且高于均值 3 倍。\n"
                + "· 读不到就显示「--」或「累积中」，不会用 0 或猜测值代替。\n"
                + "· 关键结论（健康度、功率）都用多路交叉，不是单点读数。", 12, C.text2);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = Ui.dp(8);
        real.addView(r, rlp);
        s.add(real, 10);

        // ---------------------------------------------------------- 自己验证
        s.section("你可以自己验证", "四个办法");
        GlassCard chk = s.card(26, 16);
        chk.addView(infoBlock(host, s, "① 对比系统设置", "设置 → 电池 → 电池健康 / 更多电池信息，"
                + "看系统给的容量与状态，和这里对一下。"));
        chk.addView(infoBlock(host, s, "② 完整充放一次", "从 20% 以下充到 100%，再看健康度和"
                + "「充电会话推定容量」是否稳定；连续几次都稳定，说明读数可信。"));
        chk.addView(infoBlock(host, s, "③ 看三路是否一致", "详情页 →「电池数据核对」，"
                + "三路估算接近就是高可信。"));
        chk.addView(infoBlock(host, s, "④ 换一个工具对照", "任何能读 sysfs 的工具看 charge_full / "
                + "charge_full_design，应该和这里显示的一致。"));
        s.add(chk, 10);

        // ---------------------------------------------------------- 收尾
        GlassCard end = s.card(26, 16);
        TextView e = s.text("还有哪里看不懂，直接在应用里点「数据是怎么来的」重看这一页；"
                + "所有口径都以这一页为准，设置页只放简版。", 11.5f, C.text3);
        end.addView(e);
        s.add(end, 12);

        s.primaryAction("知道了", new Runnable() {
            @Override
            public void run() {
                s.close();
            }
        });
    }

    private static View srcRow(MainActivity host, Sheet s, int color, String title, String desc) {
        LinearLayout box = Ui.row(host);
        box.setPadding(0, Ui.dp(9), 0, 0);
        View dot = new View(host);
        dot.setBackground(Shapes.round(color, 5));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(9), Ui.dp(9));
        dlp.topMargin = Ui.dp(4);
        dlp.rightMargin = Ui.dp(9);
        box.addView(dot, dlp);
        LinearLayout col = Ui.column(host);
        col.addView(Ui.tv(host, title, 13, Ui.SEMI, C.text));
        TextView d = s.text(desc, 11.5f, C.text2);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(3);
        col.addView(d, tlp);
        box.addView(col, Ui.lpw(1));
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
