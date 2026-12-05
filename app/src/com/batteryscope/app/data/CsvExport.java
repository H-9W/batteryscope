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

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 导出 CSV（采样明细 / 日汇总 / 应用排行 / 组件） */
public final class CsvExport {

    private CsvExport() {
    }

    public static String write(Context c) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("电量检测系统 数据导出\n");
        sb.append("导出时间,").append(Fmt.full(System.currentTimeMillis())).append('\n');
        sb.append("数据通道,").append(com.batteryscope.app.core.Shell.mode()).append('\n');
        sb.append('\n');

        sb.append("### 采样明细\n");
        sb.append("时间,电量%,电压mV,电流mA,温度℃,功率mW,状态,屏幕,前台应用\n");
        long now = System.currentTimeMillis();
        List<Snap> list = App.repo().samples(now - 30L * 24 * 3600 * 1000, now, 50000);
        for (Snap s : list) {
            sb.append(Fmt.full(s.ts)).append(',')
                    .append(String.format(java.util.Locale.US, "%.1f", s.levelPct())).append(',')
                    .append(s.voltMv).append(',')
                    .append(s.curUa / 1000).append(',')
                    .append(String.format(java.util.Locale.US, "%.1f", s.tempTenth / 10.0)).append(',')
                    .append(s.powerMw).append(',')
                    .append(s.charging ? "充电" : "放电").append(',')
                    .append(s.screenOn ? "亮屏" : "息屏").append(',')
                    .append(s.topPkg == null ? "" : s.topPkg).append('\n');
        }
        sb.append('\n');

        sb.append("### 日汇总\n");
        sb.append("日期,损耗mAh,起始电量%,结束电量%,采样数\n");
        List<Repo.DayBar> bars = App.repo().bars(30);
        for (Repo.DayBar b : bars) {
            sb.append(b.day).append(',')
                    .append(String.format(java.util.Locale.US, "%.1f", b.mah)).append(',')
                    .append(String.format(java.util.Locale.US, "%.0f", b.pctStart)).append(',')
                    .append(String.format(java.util.Locale.US, "%.0f", b.pctEnd)).append(',')
                    .append(b.samples).append('\n');
        }
        sb.append('\n');

        sb.append("### 应用排行（近 30 天）\n");
        sb.append("UID,包名,损耗mAh\n");
        List<Repo.AppDrain> apps = App.repo().appDrains(30, 200);
        for (Repo.AppDrain a : apps) {
            sb.append(a.uid).append(',').append(a.pkg).append(',')
                    .append(String.format(java.util.Locale.US, "%.2f", a.mah)).append('\n');
        }
        sb.append('\n');

        sb.append("### 组件汇总（近 30 天）\n");
        sb.append("组件,损耗mAh\n");
        Map<String, Double> comps = App.repo().compTotals(30);
        for (Map.Entry<String, Double> e : comps.entrySet()) {
            sb.append(e.getKey()).append(',')
                    .append(String.format(java.util.Locale.US, "%.2f", e.getValue())).append('\n');
        }

        String name = "电量检测-" + LocalDate.now() + ".csv";
        String text = sb.toString();
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME, name);
            v.put(MediaStore.Downloads.MIME_TYPE, "text/csv");
            v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            ContentResolver cr = c.getContentResolver();
            Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new IOException("无法创建下载文件");
            OutputStream os = cr.openOutputStream(uri);
            os.write(text.getBytes(Charset.forName("UTF-8")));
            os.close();
            return "下载/" + name;
        }
        File dir = c.getExternalFilesDir(null);
        File f = new File(dir, name);
        FileOutputStream fos = new FileOutputStream(f);
        fos.write(text.getBytes(Charset.forName("UTF-8")));
        fos.close();
        return f.getAbsolutePath();
    }
}
