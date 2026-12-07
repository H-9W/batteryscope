package com.batteryscope.app.ui;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batteryscope.app.App;
import com.batteryscope.app.C;
import com.batteryscope.app.Fmt;
import com.batteryscope.app.Prefs;
import com.batteryscope.app.Ui;
import com.batteryscope.app.data.HtmlExport;
import com.batteryscope.app.data.Repo;

import java.io.File;
import java.util.List;
import java.util.Locale;

/**
 * 设置页 →「导出数据」（1.2.1 新增的二级页面）。
 *
 * <p>把原来藏在「数据」卡里的一个「导出 HTML」按钮拆成三步讲清楚：
 * 这份报告里到底有什么（带真实条数）、现在导出一份、以及回看上一条导出的报告。
 * 回看直接在应用内三级页面打开 WebView，不用去文件管理器里翻下载目录。</p>
 */
public final class ExportPage {

    private ExportPage() {
    }

    public static void open(final MainActivity host) {
        host.openSheet(new Sheet(host, "导出数据", "报告内容 · 导出 · 回看上一次")
                .body(new Sheet.Body() {
                    @Override
                    public void build(final Sheet s) {
                        fill(host, s);
                    }
                }));
    }

    private static void fill(final MainActivity host, final Sheet s) {
        Repo repo = App.repo();
        int appCount = 0;
        try {
            List<Repo.AppDrain> apps = repo.appDrains(30, 200);
            appCount = apps == null ? 0 : apps.size();
        } catch (Throwable ignored) {
        }
        long samples = 0;
        int charges = 0;
        try {
            samples = repo.countSamples();
            charges = repo.chargeCount();
        } catch (Throwable ignored) {
        }

        GlassCard hero = s.card(28, 18);
        hero.strong(true);
        hero.addView(Ui.tv(host, "三种格式 · 都在同一个文件夹", 12, Ui.REG, C.text3));
        hero.addView(Ui.value(host, "想怎么看，就怎么导", 26));
        TextView t = s.text("文件都存在「下载/电量检测导出/」，文件名带日期时间；"
                + "三种格式互不覆盖，随时可以再导一份。", 11.5f, C.text2);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(6);
        hero.addView(t, lp);
        s.add(hero, 2);

        s.section("报告里有什么", "按当前数据统计");
        GlassCard list = s.card(26, 16);
        list.addView(row(host, "概览指标", "电量 · 功率 · 温度 · 健康度 · 数据来源"));
        list.addView(row(host, "数据质量", "覆盖度 · 断档 · 连续重复读数 · 量级异常"));
        list.addView(row(host, "功率走势", "最近 120 条采样的曲线"));
        list.addView(row(host, "今日逐小时", "0–23 时每小时的损耗柱"));
        list.addView(row(host, "近 30 天损耗", "30 根柱子 + 合计与日均"));
        list.addView(row(host, "组件占比", "屏幕 / 处理器 / 待机 / 无线"));
        list.addView(row(host, "应用排行", appCount + " 个应用 · 可搜索"));
        list.addView(row(host, "充电记录", charges + " 条 · 含合计与单次明细"));
        list.addView(row(host, "采样明细", samples + " 条历史中取最近 2000 条 · 默认折叠"));
        s.add(list, 8);

        // ---------------- 1.2.6：三种格式
        s.section("导出", "选一种，点一下就开始");
        s.add(fmtCard(host, s, "HTML 报告", "给人看的一份完整报告",
                "自带柱图、占比、排行、数据质量自检，应用内就能直接打开，发给别人也能看。",
                "导出 HTML", true, com.batteryscope.app.data.DataExport.KIND_HTML), 6);
        s.add(fmtCard(host, s, "CSV 表格", "给 Excel / WPS 用",
                "一行一条采样，列是电量、电压、电流、功率、温度、状态、前台应用，"
                        + "带 UTF-8 编码，电脑上双击打开不乱码。",
                "导出 CSV", false, com.batteryscope.app.data.DataExport.KIND_CSV), 6);
        s.add(fmtCard(host, s, "JSON 数据", "给脚本 / 自己做图表",
                "结构化数据：汇总、每日损耗、应用排行、组件占比、充电记录、采样明细，"
                        + "单位在文件头写明。",
                "导出 JSON", false, com.batteryscope.app.data.DataExport.KIND_JSON), 8);

        // ---------------- 上一次报告
        s.section("上一次报告", "应用内直接看");
        GlassCard last = s.card(26, 16);
        final File file = HtmlExport.lastFile(host);
        String name = HtmlExport.lastName();
        if (name == null || name.length() == 0 || file == null) {
            last.addView(s.text("还没有导出过 HTML 报告。导出后会在这里显示文件名、时间和大小，"
                    + "点「查看」就能在应用内打开，不用去下载目录里找。", 11.5f, C.text3));
        } else {
            last.addView(Ui.tv(host, name, 13.5f, Ui.SEMI, C.text));
            long at = Prefs.lastHtmlAt();
            long size = Prefs.lastHtmlSize();
            TextView meta = s.text(Fmt.full(at) + " · "
                    + String.format(Locale.US, "%.0f KB", size / 1024.0), 11, C.text3);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mlp.topMargin = Ui.dp(3);
            last.addView(meta, mlp);
            LinearLayout row = Ui.row(host);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = Ui.dp(10);
            TextView view = s.button("查看报告", true, new Runnable() {
                @Override
                public void run() {
                    s.close();
                    host.openHtml(file, name);
                }
            });
            TextView clear = s.button("清除记录", false, new Runnable() {
                @Override
                public void run() {
                    HtmlExport.clearLast(host);
                    s.close();
                    host.toast("已清除上一次报告（下载目录里的文件还在）");
                    open(host);
                }
            });
            LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            a.rightMargin = Ui.dp(8);
            row.addView(view, a);
            row.addView(clear, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            last.addView(row, rlp);
            TextView note = s.text("「清除记录」只删应用内这份预览副本和上面的记录，"
                    + "已经导出到「下载/电量检测导出/」的文件不会被动。", 10.5f, C.text3);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.topMargin = Ui.dp(8);
            last.addView(note, nlp);
        }
        s.add(last, 10);

        GlassCard tip = s.card(24, 16);
        tip.addView(Ui.tv(host, "三种格式怎么选", 13, Ui.SEMI, C.text));
        TextView tt = s.text("看结论用 HTML；自己算账用 CSV；交给程序用 JSON。"
                + "「备份数据」是另一回事——那是给应用自己恢复用的整库快照，换手机时用它。",
                11.5f, C.text2);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(6);
        tip.addView(tt, tlp);
        s.add(tip, 10);

        s.primaryAction("返回设置", new Runnable() {
            @Override
            public void run() {
                s.close();
            }
        });
    }

    /** 1.2.6：一种格式一张小卡（标题 + 说明 + 一个按钮） */
    private static GlassCard fmtCard(final MainActivity host, final Sheet s,
                                     String title, String tag, String desc,
                                     String btn, boolean primary, final String kind) {
        GlassCard card = s.card(24, 16);
        LinearLayout head = Ui.row(host);
        head.addView(Ui.tv(host, title, 13.5f, Ui.SEMI, C.text),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView badge = Ui.tv(host, tag, 10.5f, Ui.REG, C.text3);
        head.addView(badge);
        card.addView(head);
        TextView dt = s.text(desc, 11.5f, C.text2);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(5);
        card.addView(dt, dlp);
        card.addView(s.button(btn, primary, new Runnable() {
            @Override
            public void run() {
                host.exportDataThen(kind, new Runnable() {
                    @Override
                    public void run() {
                        if (com.batteryscope.app.data.DataExport.KIND_HTML.equals(kind)) {
                            s.close();
                            host.toast("报告已生成，可在「上一次报告」里查看");
                            open(host);
                        }
                    }
                });
            }
        }), btnLp());
        return card;
    }

    private static LinearLayout.LayoutParams btnLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(10);
        return lp;
    }

    private static View row(final MainActivity host, String title, String sub) {
        LinearLayout box = Ui.column(host);
        box.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
        box.addView(Ui.tv(host, title, 13, Ui.SEMI, C.text));
        TextView s2 = Ui.tv(host, sub, 11, Ui.REG, C.text3);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(2);
        box.addView(s2, lp);
        return box;
    }
}
