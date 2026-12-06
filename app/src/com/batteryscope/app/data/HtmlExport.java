package com.batteryscope.app.data;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import com.batteryscope.app.App;
import com.batteryscope.app.Fmt;
import com.batteryscope.app.Prefs;
import com.batteryscope.app.Version;
import com.batteryscope.app.core.Shell;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * 导出 HTML 报告（1.0.3，替代 1.0.2 的 CSV）。
 *
 * 每次导出都落到「下载/电量检测导出/」这个独立文件夹里，文件名带日期与时间，
 * 生成单个自包含 HTML（无外链、无网络依赖），手机浏览器直接打开即可：
 * 概览指标、30 天损耗柱状图、组件占比、应用排行（带搜索）、采样明细。
 */
public final class HtmlExport {

    /** 新文件夹：下载目录下的独立子目录 */
    private static final String FOLDER = "电量检测导出";
    /** 采样明细最多写这么多行，避免 HTML 变成几十兆 */
    private static final int MAX_ROWS = 2000;
    /** 应用内预览用的副本文件名（与导出到下载目录的那份内容完全一致） */
    private static final String LAST_FILE = "last_report.html";

    private HtmlExport() {
    }

    public static String write(Context c) throws IOException {
        Repo repo = App.repo();
        long now = System.currentTimeMillis();
        // 报告要的是"最近"的明细，取倒序前 MAX_ROWS 条，避免 1 秒采样时拿到一个月前的数据
        List<Snap> recent = repo.samplesDesc(now - 30L * 24 * 3600 * 1000, now, MAX_ROWS);
        long totalSamples = repo.countSamples();
        List<Repo.DayBar> bars = repo.bars(30);
        List<Repo.AppDrain> apps = repo.appDrains(30, 200);
        Map<String, Double> comps = repo.compTotals(30);
        // 1.1.3：报告里补上充电历史与今日小时分布，单文件就能看完全部维度
        List<Repo.ChargeRec> charges = repo.charges(60);
        Repo.DayBar today = repo.dayBar(LocalDate.now());
        Repo.ChargeSum chgSum = repo.chargeSummary(30);

        String html = build(recent, totalSamples, bars, apps, comps, charges, today, chgSum, now);

        String stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm").format(LocalDateTime.now());
        String name = "电量检测-" + stamp + ".html";
        byte[] bytes = html.getBytes(Charset.forName("UTF-8"));

        // 1.2.1：在应用私有目录留一份完全相同的副本，供应用内二级页直接预览。
        // filesDir 被外部/root 改过属主时写不进去，退回 cacheDir，别让「上次报告」静默消失。
        try {
            File cache = cacheFile(c);
            FileOutputStream cf = new FileOutputStream(cache);
            cf.write(bytes);
            cf.flush();
            cf.close();
            Prefs.lastHtml(name, now, bytes.length);
        } catch (Throwable ignored) {
        }
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "text/html");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + File.separator + FOLDER);
            ContentResolver cr = c.getContentResolver();
            Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new IOException("无法在下载目录创建文件");
            OutputStream os = cr.openOutputStream(uri);
            if (os == null) throw new IOException("无法写入导出文件");
            os.write(bytes);
            os.flush();
            os.close();
            return "下载/" + FOLDER + "/" + name;
        }
        File dir = new File(c.getExternalFilesDir(null), FOLDER);
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("无法创建目录");
        File f = new File(dir, name);
        FileOutputStream fos = new FileOutputStream(f);
        fos.write(bytes);
        fos.flush();
        fos.close();
        return f.getAbsolutePath();
    }

    // ---------------------------------------------------------------- 生成

    private static String build(List<Snap> samples, long totalSamples, List<Repo.DayBar> bars,
                                List<Repo.AppDrain> apps, Map<String, Double> comps,
                                List<Repo.ChargeRec> charges, Repo.DayBar today,
                                Repo.ChargeSum chgSum, long now) {
        double todayMah = today == null ? 0 : today.mah;
        double total30 = 0;
        double total7 = 0;
        for (int i = 0; i < bars.size(); i++) {
            total30 += bars.get(i).mah;
            if (i >= bars.size() - 7) total7 += bars.get(i).mah;
        }
        double maxDay = 0.001;
        for (Repo.DayBar b : bars) maxDay = Math.max(maxDay, b.mah);
        double maxApp = 0.001;
        for (Repo.AppDrain a : apps) maxApp = Math.max(maxApp, a.mah);

        String model = Build.MANUFACTURER + " " + Build.MODEL;
        StringBuilder sb = new StringBuilder(512 * 1024);
        sb.append("<!DOCTYPE html>\n<html lang=\"zh-CN\">\n<head>\n");
        sb.append("<meta charset=\"utf-8\">\n");
        sb.append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">\n");
        sb.append("<title>电量检测系统 · 数据导出 ").append(esc(Fmt.full(now))).append("</title>\n");
        sb.append("<style>\n").append(CSS).append("</style>\n</head>\n<body>\n");
        sb.append("<button id=\"themeBtn\" class=\"theme-btn\" onclick=\"cycleTheme()\">主题：跟随</button>\n");

        // 顶部
        sb.append("<header class=\"hero\">\n");
        sb.append("<div class=\"badge\">电量检测系统 v").append(esc(Version.NAME)).append("</div>\n");
        sb.append("<h1>电量与功耗数据导出</h1>\n");
        sb.append("<p class=\"muted\">生成时间 ").append(esc(Fmt.full(now)))
                .append(" · 设备 ").append(esc(model))
                .append(" · 数据通道 ").append(esc(channelName()))
                .append(" · Android ").append(esc(Build.VERSION.RELEASE)).append("</p>\n");
        sb.append("</header>\n");

        // KPI
        sb.append("<section class=\"kpis\">\n");
        kpi(sb, "今日损耗", Fmt.mah(todayMah), "电荷计数器差值");
        kpi(sb, "近 7 天", Fmt.mah(total7), "日均 " + Fmt.mah(total7 / 7.0));
        kpi(sb, "近 30 天", Fmt.mah(total30), "日均 " + Fmt.mah(total30 / 30.0));
        kpi(sb, "充电（近 30 天）", chgSum.count + " 次", "合计充入 " + Fmt.mah(chgSum.mah));
        kpi(sb, "采样记录", String.valueOf(totalSamples), "全库累计，每 " + intervalSec() + " 秒一条");
        sb.append("</section>\n");

        // 今日逐小时
        sb.append("<section class=\"card\">\n<h2>今日逐小时</h2>\n");
        if (today == null || todayMah <= 0.01) {
            sb.append("<p class=\"muted\">今天还没有产生放电记录。设备插着电源时系统不累计放电量。</p>\n");
        } else {
            double hourMax = 0.001;
            for (int i = 0; i < 24; i++) hourMax = Math.max(hourMax, today.hours[i]);
            sb.append("<div class=\"bars hbars\">\n");
            for (int i = 0; i < 24; i++) {
                int hh = (int) Math.max(2, Math.round(today.hours[i] / hourMax * 100));
                sb.append("<div class=\"bar-wrap\" title=\"")
                        .append(i).append(":00 ").append(esc(Fmt.mah(today.hours[i]))).append("\">");
                sb.append("<div class=\"bar\" style=\"height:").append(hh).append("%\"></div>");
                sb.append("<span class=\"bar-x\">").append(i % 3 == 0 ? String.valueOf(i) : "")
                        .append("</span></div>\n");
            }
            sb.append("</div>\n");
            sb.append("<p class=\"muted\">采样 ").append(today.samples).append(" 次 · 起止电量 ")
                    .append(Math.round(today.pctStart)).append("% → ")
                    .append(Math.round(today.pctEnd)).append("%</p>\n");
        }
        sb.append("</section>\n");

        // 30 天柱状图
        sb.append("<section class=\"card\">\n<h2>近 30 天损耗</h2>\n");
        if (bars.isEmpty()) {
            sb.append("<p class=\"muted\">暂无日汇总数据</p>\n");
        } else {
            sb.append("<div class=\"bars\">\n");
            for (int i = 0; i < bars.size(); i++) {
                Repo.DayBar b = bars.get(i);
                int h = (int) Math.max(2, Math.round(b.mah / maxDay * 100));
                String day = b.day.length() >= 10 ? b.day.substring(5) : b.day;
                sb.append("<div class=\"bar-wrap\" title=\"").append(esc(b.day)).append(' ')
                        .append(esc(Fmt.mah(b.mah))).append("\">");
                sb.append("<div class=\"bar").append(i == bars.size() - 1 ? " now" : "")
                        .append("\" style=\"height:").append(h).append("%\"></div>");
                sb.append("<span class=\"bar-x\">").append(esc(i % 5 == 0 || i == bars.size() - 1 ? day : ""))
                        .append("</span>");
                sb.append("</div>\n");
            }
            sb.append("</div>\n");
        }
        sb.append("</section>\n");

        // 组件占比
        sb.append("<section class=\"card\">\n<h2>组件占比</h2>\n");
        if (comps.isEmpty()) {
            sb.append("<p class=\"muted\">暂无组件归因数据（需要 Root 或 Shizuku 读取 batterystats）</p>\n");
        } else {
            double compMax = 0.001;
            double sum = 0;
            for (Double v : comps.values()) {
                compMax = Math.max(compMax, v);
                sum += v;
            }
            for (Map.Entry<String, Double> e : comps.entrySet()) {
                int w = (int) Math.max(1, Math.round(e.getValue() / compMax * 100));
                sb.append("<div class=\"row\"><span class=\"row-name\">").append(esc(compName(e.getKey())))
                        .append("</span><span class=\"row-bar\"><i style=\"width:").append(w)
                        .append("%\"></i></span><span class=\"row-val\">")
                        .append(esc(Fmt.mah(e.getValue()))).append("</span>")
                        .append("<span class=\"row-pct\">")
                        .append(sum > 0 ? Math.round(e.getValue() / sum * 100) + "%" : "--")
                        .append("</span></div>\n");
            }
        }
        sb.append("</section>\n");

        // 充电记录
        sb.append("<section class=\"card\">\n<h2>充电记录（最近 ").append(charges.size())
                .append(" 次）</h2>\n");
        int done = 0;
        for (Repo.ChargeRec r : charges) if (r.done && r.mah > 0) done++;
        if (done == 0) {
            sb.append("<p class=\"muted\">还没有已完成的充电记录。插上电源开始记录，拔掉即生成一条。</p>\n");
        } else {
            sb.append("<div class=\"table-scroll\"><table><thead><tr><th>开始</th><th>时长</th>")
                    .append("<th class=\"num\">电量</th><th class=\"num\">充入</th>")
                    .append("<th class=\"num\">均功率</th><th class=\"num\">峰值</th>")
                    .append("<th class=\"num\">最高温</th><th>电源</th></tr></thead><tbody>\n");
            for (Repo.ChargeRec r : charges) {
                if (!r.done || r.mah <= 0) continue;
                sb.append("<tr><td class=\"mono\">").append(esc(Fmt.full(r.start)))
                        .append("</td><td>").append(esc(Fmt.dur(r.durMs())))
                        .append("</td><td class=\"num\">").append(Math.round(r.pctStart)).append("%→")
                        .append(Math.round(r.pctEnd)).append('%')
                        .append("</td><td class=\"num\">").append(esc(Fmt.mah(r.mah)))
                        .append("</td><td class=\"num\">")
                        .append(r.avgMw > 0 ? esc(Fmt.power(r.avgMw / 1000.0)) : "--")
                        .append("</td><td class=\"num\">")
                        .append(r.peakMw > 0 ? esc(Fmt.power(r.peakMw / 1000.0)) : "--")
                        .append("</td><td class=\"num\">")
                        .append(r.tempMax > 0
                                ? String.format(java.util.Locale.US, "%.1f℃", r.tempMax) : "--")
                        .append("</td><td>").append(esc(r.plugLabel())).append("</td></tr>\n");
            }
            sb.append("</tbody></table></div>\n");
        }
        sb.append("</section>\n");

        // 应用排行
        sb.append("<section class=\"card\">\n<h2>应用排行（近 30 天）</h2>\n");
        if (apps.isEmpty()) {
            sb.append("<p class=\"muted\">暂无应用归因数据</p>\n");
        } else {
            sb.append("<input id=\"q\" class=\"search\" placeholder=\"搜索包名或 UID…\" ")
                    .append("oninput=\"filterRows()\">\n");
            sb.append("<table id=\"appTable\"><thead><tr><th>#</th><th>包名</th><th>UID</th>")
                    .append("<th class=\"num\">损耗</th><th>占比</th></tr></thead><tbody>\n");
            for (int i = 0; i < apps.size(); i++) {
                Repo.AppDrain a = apps.get(i);
                int w = (int) Math.max(1, Math.round(a.mah / maxApp * 100));
                sb.append("<tr data-k=\"").append(esc((a.pkg == null ? "" : a.pkg).toLowerCase()))
                        .append(' ').append(a.uid).append("\"><td class=\"rank\">").append(i + 1)
                        .append("</td><td class=\"pkg\">").append(esc(a.pkg)).append("</td><td class=\"uid\">")
                        .append(a.uid).append("</td><td class=\"num\">").append(esc(Fmt.mah(a.mah)))
                        .append("</td><td><span class=\"mini\"><i style=\"width:").append(w)
                        .append("%\"></i></span></td></tr>\n");
            }
            sb.append("</tbody></table>\n");
        }
        sb.append("</section>\n");

        // 采样明细（倒序，最多 MAX_ROWS 行）——1.1.3 改成默认折叠，报告拉开时先看结论
        sb.append("<section class=\"card\">\n");
        sb.append("<details><summary>采样明细 <span class=\"muted\">（全库 ")
                .append(totalSamples).append(" 条，这里展示最近 ")
                .append(samples.size()).append(" 条）</span></summary>\n");
        if (samples.isEmpty()) {
            sb.append("<p class=\"muted\">暂无采样数据</p>\n");
        } else {
            sb.append("<div class=\"table-scroll\"><table><thead><tr><th>时间</th><th class=\"num\">电量</th>")
                    .append("<th class=\"num\">电压</th><th class=\"num\">电流</th><th class=\"num\">温度</th>")
                    .append("<th class=\"num\">功率</th><th>状态</th><th>屏幕</th><th>前台应用</th>")
                    .append("</tr></thead><tbody>\n");
            int from = 0;
            for (int i = from; i < samples.size(); i++) {
                Snap s = samples.get(i);
                sb.append("<tr><td class=\"mono\">").append(esc(Fmt.full(s.ts)))
                        .append("</td><td class=\"num\">").append(Math.round(s.levelPct())).append('%')
                        .append("</td><td class=\"num\">").append(esc(Fmt.volt(s.voltMv)))
                        .append("</td><td class=\"num\">").append(esc(Fmt.current(s.curUa)))
                        .append("</td><td class=\"num\">").append(esc(Fmt.temp(s.tempTenth)))
                        .append("</td><td class=\"num\">").append(esc(Fmt.power(s.watt())))
                        .append("</td><td>").append(s.charging ? "充电" : "放电")
                        .append("</td><td>").append(s.screenOn ? "亮屏" : "息屏")
                        .append("</td><td class=\"mono\">").append(esc(s.topPkg == null ? "" : s.topPkg))
                        .append("</td></tr>\n");
            }
            sb.append("</tbody></table></div>\n");
        }
        sb.append("</details>\n</section>\n");

        sb.append("<footer><p>统计口径：损耗量取电荷计数器（charge_counter）差值的绝对值，无该节点时按电流积分累加；")
                .append("应用与系统耗电来自系统 batterystats 的 UID 级估算，按采样间隔做差分累积；")
                .append("充电时段不计入耗电量。全部命令均为只读。</p>")
                .append("<p class=\"muted\">由 电量检测系统 v").append(esc(Version.NAME))
                .append(" 于 ").append(esc(Fmt.full(now))).append(" 生成 · 单文件离线可读</p></footer>\n");

        sb.append("<script>\n").append(JS).append("\n</script>\n</body>\n</html>\n");
        return sb.toString();
    }

    private static void kpi(StringBuilder sb, String label, String value, String sub) {
        sb.append("<div class=\"kpi\"><span class=\"kpi-label\">").append(esc(label))
                .append("</span><span class=\"kpi-value\">").append(esc(value))
                .append("</span><span class=\"kpi-sub\">").append(esc(sub)).append("</span></div>\n");
    }

    private static String channelName() {
        try {
            if (Shell.mode() == Shell.Mode.ROOT) return "Root";
            if (Shell.mode() == Shell.Mode.SHIZUKU) return "Shizuku";
        } catch (Throwable ignored) {
        }
        return "系统电池服务";
    }

    private static int intervalSec() {
        try {
            return com.batteryscope.app.Prefs.interval();
        } catch (Throwable t) {
            return 60;
        }
    }

    private static String compName(String key) {
        if (key == null) return "";
        switch (key) {
            case "scrn":
                return "屏幕";
            case "cpu":
                return "处理器";
            case "idle":
                return "待机";
            case "wifi":
                return "Wi-Fi";
            case "cell":
                return "移动数据";
            case "audio":
                return "音频";
            case "video":
                return "视频";
            case "camera":
                return "相机";
            case "gnss":
                return "定位";
            case "sensors":
                return "传感器";
            case "phone":
                return "通话";
            case "blue":
                return "蓝牙";
            case "flashlight":
                return "手电筒";
            case "memory":
                return "内存";
            case "other":
            case "rest":
                return "其他";
            default:
                return "其他";
        }
    }

    /** HTML 转义，避免包名/应用名里的 & < > 破坏文档结构 */
    private static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&':
                    b.append("&amp;");
                    break;
                case '<':
                    b.append("&lt;");
                    break;
                case '>':
                    b.append("&gt;");
                    break;
                case '"':
                    b.append("&quot;");
                    break;
                case '\'':
                    b.append("&#39;");
                    break;
                default:
                    b.append(c);
            }
        }
        return b.toString();
    }

    private static final String CSS =
            ":root{--bg:#f4f6fa;--card:#ffffff;--txt:#0f1115;--txt2:#5c6270;--txt3:#8a909c;"
                    + "--line:#e6e9f0;--accent:#2b62ff;--accent2:#6c8dff;--bar:#2b62ff;--track:#eef1f7}\n"
                    + "@media (prefers-color-scheme:dark){:root{--bg:#07090d;--card:#11141b;--txt:#f3f5fa;"
                    + "--txt2:#a9afc0;--txt3:#737a8a;--line:#1f232c;--accent:#5b8cff;--accent2:#8aa9ff;"
                    + "--bar:#5b8cff;--track:#1a1e26}}\n"
                    + "*{box-sizing:border-box}body{margin:0;padding:24px 16px 48px;background:var(--bg);"
                    + "color:var(--txt);font:14px/1.6 -apple-system,'Segoe UI',Roboto,'PingFang SC',sans-serif}\n"
                    + ".wrap{max-width:960px;margin:0 auto}\n"
                    + "header.hero{padding:8px 4px 20px}h1{font-size:26px;margin:10px 0 6px;letter-spacing:-.5px}\n"
                    + ".badge{display:inline-block;padding:3px 10px;border-radius:10px;background:rgba(43,98,255,.12);"
                    + "color:var(--accent);font-size:12px;font-weight:600}\n"
                    + ".muted{color:var(--txt3);font-size:12.5px;margin:6px 0}\n"
                    + ".kpis{display:grid;grid-template-columns:repeat(auto-fit,minmax(150px,1fr));gap:10px;"
                    + "margin-bottom:14px}\n"
                    + ".kpi{background:var(--card);border:1px solid var(--line);border-radius:16px;padding:14px}\n"
                    + ".kpi-label{display:block;color:var(--txt3);font-size:12px}\n"
                    + ".kpi-value{display:block;font-size:22px;font-weight:600;letter-spacing:-.4px;margin:2px 0}\n"
                    + ".kpi-sub{display:block;color:var(--txt3);font-size:11.5px}\n"
                    + ".card{background:var(--card);border:1px solid var(--line);border-radius:18px;padding:16px;"
                    + "margin:12px 0}\n"
                    + "h2{font-size:16px;margin:0 0 12px}\n"
                    + ".bars{display:flex;align-items:flex-end;gap:3px;height:150px;padding-top:6px}\n"
                    + ".bar-wrap{flex:1;display:flex;flex-direction:column;justify-content:flex-end;"
                    + "align-items:center;height:100%}\n"
                    + ".bar{width:100%;max-width:16px;border-radius:5px 5px 2px 2px;"
                    + "background:linear-gradient(180deg,var(--accent2),var(--accent));opacity:.85}\n"
                    + ".bar.now{opacity:1;box-shadow:0 0 0 2px rgba(43,98,255,.18)}\n"
                    + ".bar-x{font-size:9.5px;color:var(--txt3);height:14px;white-space:nowrap}\n"
                    + ".row{display:grid;grid-template-columns:88px 1fr 82px 44px;align-items:center;gap:8px;"
                    + "padding:5px 0}\n"
                    + ".row-name{font-size:12.5px;color:var(--txt2)}\n"
                    + ".row-bar{height:6px;border-radius:3px;background:var(--track);overflow:hidden}\n"
                    + ".row-bar i{display:block;height:100%;border-radius:3px;"
                    + "background:linear-gradient(90deg,var(--accent),var(--accent2))}\n"
                    + ".row-val,.row-pct{font-size:12px;text-align:right;font-variant-numeric:tabular-nums}\n"
                    + ".row-pct{color:var(--txt3)}\n"
                    + ".search{width:100%;padding:9px 12px;border-radius:12px;border:1px solid var(--line);"
                    + "background:var(--bg);color:var(--txt);font-size:13px;margin-bottom:10px;outline:none}\n"
                    + "table{width:100%;border-collapse:collapse;font-size:12.5px}\n"
                    + "th{text-align:left;color:var(--txt3);font-weight:500;padding:7px 8px;"
                    + "border-bottom:1px solid var(--line);white-space:nowrap}\n"
                    + "td{padding:8px;border-bottom:1px solid var(--line);vertical-align:middle}\n"
                    + "td.num,th.num{text-align:right;font-variant-numeric:tabular-nums}\n"
                    + ".rank{color:var(--accent);font-weight:600;width:28px}\n"
                    + ".pkg{font-weight:500}.uid{color:var(--txt3);font-size:11.5px;width:64px}\n"
                    + ".mono{font-family:ui-monospace,SFMono-Regular,Menlo,monospace;font-size:11.5px;"
                    + "color:var(--txt2)}\n"
                    + ".mini{display:block;height:5px;width:90px;border-radius:3px;background:var(--track);"
                    + "overflow:hidden}.mini i{display:block;height:100%;"
                    + "background:linear-gradient(90deg,var(--accent),var(--accent2))}\n"
                    + ".table-scroll{max-height:460px;overflow:auto;border-radius:12px}\n"
                    + ".hbars{height:110px}\n"
                    + ".hbars .bar{max-width:20px}\n"
                    + "details summary{cursor:pointer;font-size:15px;font-weight:600;padding:4px 0 10px;"
                    + "color:var(--txt);list-style:none}\n"
                    + "details summary::-webkit-details-marker{display:none}\n"
                    + "details summary::before{content:'▸ ';color:var(--accent)}\n"
                    + "details[open] summary::before{content:'▾ '}\n"
                    + "details summary .muted{font-weight:400}\n"
                    + ".theme-btn{position:fixed;right:14px;top:14px;z-index:9;padding:6px 12px;"
                    + "border-radius:12px;border:1px solid var(--line);background:var(--card);"
                    + "color:var(--txt2);font-size:12px;cursor:pointer}\n"
                    + "[data-theme=light]{--bg:#f4f6fa;--card:#ffffff;--txt:#0f1115;--txt2:#5c6270;"
                    + "--txt3:#8a909c;--line:#e6e9f0;--accent:#2b62ff;--accent2:#6c8dff;"
                    + "--bar:#2b62ff;--track:#eef1f7}\n"
                    + "[data-theme=dark]{--bg:#07090d;--card:#11141b;--txt:#f3f5fa;--txt2:#a9afc0;"
                    + "--txt3:#737a8a;--line:#1f232c;--accent:#5b8cff;--accent2:#8aa9ff;"
                    + "--bar:#5b8cff;--track:#1a1e26}\n"
                    + "footer{margin-top:18px;padding:14px 4px;border-top:1px solid var(--line);"
                    + "color:var(--txt2);font-size:12px}\n"
                    + "@media print{.card,.kpi{border-color:#ddd;box-shadow:none}body{background:#fff}"
                    + ".search,.theme-btn{display:none}}";

    private static final String JS =
            "function filterRows(){var q=(document.getElementById('q').value||'').toLowerCase();"
                    + "var rows=document.querySelectorAll('#appTable tbody tr');"
                    + "for(var i=0;i<rows.length;i++){var k=rows[i].getAttribute('data-k')||'';"
                    + "rows[i].style.display=(!q||k.indexOf(q)>=0)?'':'none';}}\n"
                    + "function applyTheme(){var t=localStorage.getItem('bs-theme')||'auto';"
                    + "var b=document.getElementById('themeBtn');"
                    + "if(t==='auto'){document.documentElement.removeAttribute('data-theme');"
                    + "b.textContent='主题：跟随';}else{document.documentElement.setAttribute('data-theme',t);"
                    + "b.textContent='主题：'+(t==='dark'?'深色':'浅色');}}\n"
                    + "function cycleTheme(){var m=['auto','light','dark'];"
                    + "var cur=localStorage.getItem('bs-theme')||'auto';"
                    + "cur=m[(m.indexOf(cur)+1)%3];localStorage.setItem('bs-theme',cur);applyTheme();}\n"
                    + "applyTheme();";

    // ---------------------------------------------------------- 上次导出的报告（1.2.1）

    /** 优先 filesDir；该目录不可写（所有权异常）时退回 cacheDir */
    private static File cacheFile(Context c) {
        File f = new File(c.getFilesDir(), LAST_FILE);
        File dir = f.getParentFile();
        if (dir != null && dir.exists() && dir.canWrite()) return f;
        return new File(c.getCacheDir(), LAST_FILE);
    }

    /** 应用内预览副本；没有导出过时返回 null */
    public static File lastFile(Context c) {
        try {
            File f = cacheFile(c);
            if (f.exists() && f.length() > 0) return f;
            File alt = new File(c.getCacheDir(), LAST_FILE);
            if (!alt.equals(f) && alt.exists() && alt.length() > 0) return alt;
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 上次导出的文件名（用户看到的那份，落在「下载/电量检测导出/」） */
    public static String lastName() {
        return Prefs.lastHtmlName();
    }

    /** 清除「上次报告」：删掉应用内副本与记录，不动下载目录里已经导出的文件 */
    public static void clearLast(Context c) {
        try {
            File f = new File(c.getFilesDir(), LAST_FILE);
            if (f.exists()) f.delete();
        } catch (Throwable ignored) {
        }
        try {
            File f = new File(c.getCacheDir(), LAST_FILE);
            if (f.exists()) f.delete();
        } catch (Throwable ignored) {
        }
        Prefs.clearLastHtml();
    }
}
