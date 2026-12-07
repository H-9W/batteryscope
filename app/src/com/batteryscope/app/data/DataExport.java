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
import java.util.Locale;
import java.util.Map;

/**
 * 1.2.6：导出的统一入口。
 *
 * <p>1.2.5 及以前只有一种导出：给人看的 HTML 报告。想拿原始数据做二次分析（Excel、脚本）
 * 就得自己从报告里抄，很不方便。这里补上两种：</p>
 *
 * <ul>
 *   <li><b>CSV</b>：一行一条采样，列是电量、电压、电流、功率、温度、状态、前台应用等，
 *   带 UTF-8 BOM，Windows 上用 Excel 直接双击打开不乱码。</li>
 *   <li><b>JSON</b>：带汇总与明细的结构化数据，给脚本或自己做图表用。</li>
 * </ul>
 *
 * <p>三种格式都落到同一个文件夹「下载/电量检测导出/」，文件名带日期时间与格式后缀，
 * 互不覆盖。全部为只读导出，不修改任何已采集的数据。</p>
 */
public final class DataExport {

    public static final String KIND_HTML = "html";
    public static final String KIND_CSV = "csv";
    public static final String KIND_JSON = "json";

    private static final String FOLDER = "电量检测导出";
    /** CSV 最多导这么多行，避免一份文件几百兆 */
    private static final int CSV_ROWS = 20000;
    /** JSON 明细最多这么多条 */
    private static final int JSON_ROWS = 5000;

    private DataExport() {
    }

    /** 按 kind 导出，返回用户可见的位置描述 */
    public static String write(Context c, String kind) throws IOException {
        if (KIND_CSV.equals(kind)) return writeCsv(c);
        if (KIND_JSON.equals(kind)) return writeJson(c);
        return HtmlExport.write(c);
    }

    // ---------------------------------------------------------------- CSV

    public static String writeCsv(Context c) throws IOException {
        Repo repo = App.repo();
        long now = System.currentTimeMillis();
        List<Snap> rows = repo.samplesDesc(now - 30L * 24 * 3600 * 1000, now, CSV_ROWS);
        StringBuilder sb = new StringBuilder(64 * 1024 + rows.size() * 96);
        sb.append("时间,时间戳(毫秒),电量(%),电压(V),电流(mA),功率(W),温度(℃),")
                .append("充电状态,供电来源,屏幕,前台应用,电流为估算,电荷计数器(mAh),电池健康\n");
        for (Snap s : rows) {
            sb.append(csv(Fmt.full(s.ts))).append(',')
                    .append(s.ts).append(',')
                    .append(String.format(Locale.US, "%.0f", s.levelPct())).append(',')
                    .append(String.format(Locale.US, "%.3f", s.voltMv / 1000.0)).append(',')
                    .append(String.format(Locale.US, "%.1f", s.curUa / 1000.0)).append(',')
                    .append(String.format(Locale.US, "%.3f", s.watt())).append(',')
                    .append(String.format(Locale.US, "%.1f", s.tempTenth / 10.0)).append(',')
                    .append(s.charging ? "充电" : "放电").append(',')
                    .append(csv(plugName(s))).append(',')
                    .append(s.screenOn ? "亮屏" : "息屏").append(',')
                    .append(csv(s.topPkg == null ? "" : s.topPkg)).append(',')
                    .append(s.curEst ? "是" : "否").append(',')
                    .append(String.format(Locale.US, "%.1f", s.ccUah / 1000.0)).append(',')
                    .append(csv(s.sysHealth == null ? "" : s.sysHealth)).append('\n');
        }
        byte[] body = sb.toString().getBytes(Charset.forName("UTF-8"));
        // Excel 在 Windows 上默认按 BOM 判编码，带上之后中文表头不会变乱码
        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] bytes = new byte[bom.length + body.length];
        System.arraycopy(bom, 0, bytes, 0, bom.length);
        System.arraycopy(body, 0, bytes, bom.length, body.length);
        return save(c, "电量检测-" + stamp() + ".csv", "text/csv", bytes);
    }

    // ---------------------------------------------------------------- JSON

    public static String writeJson(Context c) throws IOException {
        Repo repo = App.repo();
        long now = System.currentTimeMillis();
        List<Snap> rows = repo.samplesDesc(now - 30L * 24 * 3600 * 1000, now, JSON_ROWS);
        List<Repo.DayBar> bars = repo.bars(30);
        List<Repo.AppDrain> apps = repo.appDrains(30, 100);
        Map<String, Double> comps = repo.compTotals(30);
        List<Repo.ChargeRec> charges = repo.charges(30);
        Repo.DayBar today = repo.dayBar(LocalDate.now());
        Repo.ChargeSum sum = repo.chargeSummary(30);
        long total = repo.countSamples();

        double t30 = 0, t7 = 0;
        for (int i = 0; i < bars.size(); i++) {
            t30 += bars.get(i).mah;
            if (i >= bars.size() - 7) t7 += bars.get(i).mah;
        }

        StringBuilder sb = new StringBuilder(64 * 1024 + rows.size() * 140);
        sb.append("{\n");
        sb.append("  \"app\": \"电量检测系统\",\n");
        sb.append("  \"version\": \"").append(esc(Version.NAME)).append("\",\n");
        sb.append("  \"exportedAt\": ").append(now).append(",\n");
        sb.append("  \"exportedText\": \"").append(esc(Fmt.full(now))).append("\",\n");
        sb.append("  \"device\": \"").append(esc(Build.MANUFACTURER + " " + Build.MODEL)).append("\",\n");
        sb.append("  \"android\": \"").append(esc(Build.VERSION.RELEASE)).append("\",\n");
        sb.append("  \"channel\": \"").append(esc(channelName())).append("\",\n");
        // 1.3：把检测引擎的配置一并写进文件头，拿到 JSON 的人才知道这些数出自哪套引擎
        sb.append("  \"engines\": {\"dual\": ").append(com.batteryscope.app.Prefs.dualEngine())
                .append(", \"primary\": \"")
                .append(esc(com.batteryscope.app.Prefs.primaryEngine() == 1 ? "self"
                        : (com.batteryscope.app.Prefs.primaryEngine() == 2 ? "third" : "auto")))
                .append("\", \"self\": \"instant\", \"third\": \"coulomb-integral\"},\n");
        sb.append("  \"units\": {\"volt\": \"mV\", \"current\": \"uA\", \"power\": \"mW\", ")
                .append("\"charge\": \"uAh\", \"temp\": \"0.1C\"},\n");

        sb.append("  \"summary\": {\n");
        sb.append("    \"todayMah\": ").append(num(today == null ? 0 : today.mah)).append(",\n");
        sb.append("    \"last7Mah\": ").append(num(t7)).append(",\n");
        sb.append("    \"last30Mah\": ").append(num(t30)).append(",\n");
        sb.append("    \"chargeCount30\": ").append(sum.count).append(",\n");
        sb.append("    \"chargeMah30\": ").append(num(sum.mah)).append(",\n");
        sb.append("    \"samplesTotal\": ").append(total).append(",\n");
        sb.append("    \"samplesInFile\": ").append(rows.size()).append('\n');
        sb.append("  },\n");

        sb.append("  \"days\": [");
        for (int i = 0; i < bars.size(); i++) {
            Repo.DayBar b = bars.get(i);
            if (i > 0) sb.append(',');
            sb.append("\n    {\"day\": \"").append(esc(b.day)).append("\", \"mah\": ").append(num(b.mah))
                    .append(", \"samples\": ").append(b.samples)
                    .append(", \"pctStart\": ").append(num(b.pctStart))
                    .append(", \"pctEnd\": ").append(num(b.pctEnd))
                    .append(", \"hours\": [");
            for (int h = 0; h < 24; h++) {
                if (h > 0) sb.append(',');
                sb.append(num(b.hours[h]));
            }
            sb.append("]}");
        }
        sb.append("\n  ],\n");

        sb.append("  \"apps\": [");
        for (int i = 0; i < apps.size(); i++) {
            Repo.AppDrain a = apps.get(i);
            if (i > 0) sb.append(',');
            sb.append("\n    {\"pkg\": \"").append(esc(a.pkg == null ? "" : a.pkg))
                    .append("\", \"uid\": ").append(a.uid)
                    .append(", \"mah\": ").append(num(a.mah)).append('}');
        }
        sb.append("\n  ],\n");

        sb.append("  \"components\": {");
        boolean first = true;
        for (Map.Entry<String, Double> e : comps.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append("\n    \"").append(esc(e.getKey())).append("\": ").append(num(e.getValue()));
        }
        sb.append("\n  },\n");

        sb.append("  \"charges\": [");
        for (int i = 0; i < charges.size(); i++) {
            Repo.ChargeRec r = charges.get(i);
            if (i > 0) sb.append(',');
            sb.append("\n    {\"start\": ").append(r.start)
                    .append(", \"startText\": \"").append(esc(Fmt.full(r.start))).append("\"")
                    .append(", \"done\": ").append(r.done)
                    .append(", \"mah\": ").append(num(r.mah))
                    .append(", \"avgMw\": ").append(num(r.avgMw))
                    .append(", \"peakMw\": ").append(num(r.peakMw))
                    .append(", \"tempMax\": ").append(num(r.tempMax))
                    .append(", \"durMs\": ").append(r.durMs())
                    .append(", \"pctStart\": ").append(num(r.pctStart))
                    .append(", \"pctEnd\": ").append(num(r.pctEnd))
                    .append(", \"plug\": \"").append(esc(r.plugLabel())).append("\"}");
        }
        sb.append("\n  ],\n");

        sb.append("  \"samples\": [");
        for (int i = 0; i < rows.size(); i++) {
            Snap s = rows.get(i);
            if (i > 0) sb.append(',');
            sb.append("\n    {\"ts\": ").append(s.ts)
                    .append(", \"level\": ").append(num(s.levelPct()))
                    .append(", \"voltMv\": ").append(s.voltMv)
                    .append(", \"curUa\": ").append(s.curUa)
                    .append(", \"powerMw\": ").append(s.powerMw)
                    .append(", \"tempTenth\": ").append(s.tempTenth)
                    .append(", \"charging\": ").append(s.charging)
                    .append(", \"plugged\": ").append(s.plugged)
                    .append(", \"screenOn\": ").append(s.screenOn)
                    .append(", \"ccUah\": ").append(s.ccUah)
                    .append(", \"curEst\": ").append(s.curEst)
                    .append(", \"voltEst\": ").append(s.voltEst)
                    .append(", \"topPkg\": \"").append(esc(s.topPkg == null ? "" : s.topPkg))
                    .append("\"}");
        }
        sb.append("\n  ]\n}\n");

        return save(c, "电量检测-" + stamp() + ".json", "application/json",
                sb.toString().getBytes(Charset.forName("UTF-8")));
    }

    // ---------------------------------------------------------------- 落盘

    private static String stamp() {
        return DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm").format(LocalDateTime.now());
    }

    /** 写进「下载/电量检测导出/」；SDK < 29 退到应用外部目录 */
    private static String save(Context c, String name, String mime, byte[] bytes) throws IOException {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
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

    private static String plugName(Snap s) {
        if (!s.plugged) return "电池";
        switch (s.plug) {
            case 1:
                return "交流电";
            case 2:
                return "USB";
            case 4:
                return "无线";
            case 8:
                return "底座";
            default:
                return "其他";
        }
    }

    private static String csv(String v) {
        if (v == null) return "";
        boolean need = v.indexOf(',') >= 0 || v.indexOf('"') >= 0
                || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0;
        if (!need) return v;
        return '"' + v.replace("\"", "\"\"") + '"';
    }

    /** 数字字段：NaN / 无穷大一律写 0，JSON 不接受 NaN */
    private static String num(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "0";
        return String.format(Locale.US, "%.3f", v);
    }

    private static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '"':
                    b.append("\\\"");
                    break;
                case '\\':
                    b.append("\\\\");
                    break;
                case '\n':
                    b.append("\\n");
                    break;
                case '\r':
                    b.append("\\r");
                    break;
                case '\t':
                    b.append("\\t");
                    break;
                default:
                    if (ch < 0x20) b.append(String.format(Locale.US, "\\u%04x", (int) ch));
                    else b.append(ch);
            }
        }
        return b.toString();
    }

    private static String channelName() {
        try {
            if (Shell.mode() == Shell.Mode.ROOT) return "Root";
            if (Shell.mode() == Shell.Mode.SHIZUKU) return "Shizuku";
        } catch (Throwable ignored) {
        }
        return "系统电池服务";
    }

    /** 导出后记录一次（供页面显示「最近一次导出」） */
    public static void noteLast(Context c, String name, long at, long size) {
        try {
            Prefs.lastHtml(name, at, size);
        } catch (Throwable ignored) {
        }
    }
}
