package com.batteryscope.app.ui;

import android.graphics.Color;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;

import java.io.File;

import com.batteryscope.app.C;
import com.batteryscope.app.Ui;

/**
 * 应用内 HTML 报告预览（1.2.1）。
 *
 * <p>以前点「导出 HTML」只会 toast 一句「已保存到下载目录」，用户得自己打开文件管理器去找。
 * 现在导出页里点「查看上一次报告」，直接在应用内三级页面用 WebView 打开 ——
 * 不跳浏览器、不需要存储权限，报告里的主题切换按钮也能用。</p>
 */
public final class HtmlViewer {

    private HtmlViewer() {
    }

    public static void open(final MainActivity host, final File file, String title) {
        if (file == null || !file.exists()) {
            host.openSheet(new Sheet(host, "报告预览", "文件不在了").body(new Sheet.Body() {
                @Override
                public void build(Sheet s) {
                    s.add(s.text("这份报告已经被删除或还没导出过。回到「导出数据」重新导出一份即可。",
                            12, C.text3), 14);
                }
            }));
            return;
        }
        host.openSheet(new Sheet(host, "报告预览", title).body(new Sheet.Body() {
            @Override
            public void build(final Sheet s) {
                FrameLayout box = new FrameLayout(host);
                box.setPadding(Ui.dp(8), Ui.dp(6), Ui.dp(8), 0);
                WebView wv = new WebView(host);
                wv.setBackgroundColor(C.dark ? Color.parseColor("#0E1116") : Color.parseColor("#F5F7FB"));
                WebSettings ws = wv.getSettings();
                ws.setJavaScriptEnabled(true);
                ws.setDomStorageEnabled(true);
                ws.setAllowFileAccess(true);
                ws.setAllowFileAccessFromFileURLs(true);
                ws.setAllowContentAccess(true);
                ws.setLoadWithOverviewMode(true);
                ws.setUseWideViewPort(true);
                ws.setTextZoom(100);
                wv.loadUrl("file://" + file.getAbsolutePath());
                box.addView(wv, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                s.fill(box);
                s.primaryAction("关闭", new Runnable() {
                    @Override
                    public void run() {
                        try {
                            wv.destroy();
                        } catch (Throwable ignored) {
                        }
                        s.close();
                    }
                });
            }
        }));
    }
}
