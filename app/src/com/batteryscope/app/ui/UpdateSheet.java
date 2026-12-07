package com.batteryscope.app.ui;

import android.graphics.Color;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.batteryscope.app.C;
import com.batteryscope.app.Prefs;
import com.batteryscope.app.Ui;
import com.batteryscope.app.Version;
import com.batteryscope.app.update.Updater;

import java.io.File;

/**
 * 发现新版本时的应用内更新页（1.3.1）。
 *
 * <p>把「当前 → 最新」摆清楚，更新说明直接取 Release 正文；点「立即更新」后在本页下载、
 * 显示百分比，下载完自动拉起系统安装器。全程留在应用里，不跳浏览器。</p>
 */
public final class UpdateSheet {

    private UpdateSheet() {
    }

    public static void show(final MainActivity host, final Updater.Info info) {
        final Sheet sh = new Sheet(host, "发现新版本 " + info.tag,
                info.newer ? "当前 " + Version.TAG + " · 可升级到 " + info.tag : "当前已是最新版本");

        final TextView status = host == null ? null : Ui.tv(host, "", 12, Ui.REG, C.text2);
        final ProgressBar bar = new ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        if (Build.VERSION.SDK_INT >= 21) {
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(C.accent));
        }
        bar.setVisibility(View.GONE);

        final boolean[] running = new boolean[]{false};
        final boolean[] cancelled = new boolean[]{false};

        sh.body(new Sheet.Body() {
            @Override
            public void build(Sheet s) {
                s.section("版本信息", "GitHub Releases");
                GlassCard c1 = s.card(22, 15);
                c1.addView(s.infoRow("当前版本", Version.TAG + "（versionCode " + Version.CODE + "）"));
                c1.addView(s.infoRow("最新版本", info.tag + (info.title.length() > 0 ? " · " + info.title : "")));
                c1.addView(s.infoRow("安装包", info.apkName + " · " + info.sizeText()));
                c1.addView(s.infoRow("来源", Updater.REPO));
                s.add(c1, 0);

                s.section("更新内容", info.tag);
                GlassCard c2 = s.card(22, 15);
                String notes = info.notes == null ? "" : info.notes.trim();
                if (notes.length() == 0) notes = "这次发布没有写更新说明。";
                if (notes.length() > 1400) notes = notes.substring(0, 1400) + "\n…";
                TextView body = Ui.tv(host, notes, 12, Ui.REG, C.text2);
                body.setLineSpacing(Ui.dpf(5), 1f);
                c2.addView(body);
                s.add(c2, 0);

                s.section("安装", "应用内下载，不跳浏览器");
                GlassCard c3 = s.card(22, 15);
                status.setText("点下面的「立即更新」开始下载，下载完会直接打开系统安装界面。");
                c3.addView(status);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(6));
                blp.topMargin = Ui.dp(10);
                c3.addView(bar, blp);
                s.add(c3, 0);

                s.add(s.text("说明：Android 规定安装新版本必须由系统弹出一次确认，应用不能静默自装；"
                        + "但安装包已经由应用自己下好，不会再让你去仓库里找。", 11, C.text3), 10);

                s.add(s.button("跳过这个版本", false, new Runnable() {
                    @Override
                    public void run() {
                        Prefs.updateSkip(info.tag);
                        sh.close();
                    }
                }), 8);
            }
        });

        host.openSheet(sh);

        sh.pairActions("以后再说", new Runnable() {
            @Override
            public void run() {
                cancelled[0] = true;
                sh.close();
            }
        }, info.newer ? "立即更新" : "关闭", new Runnable() {
            @Override
            public void run() {
                if (!info.newer) {
                    sh.close();
                    return;
                }
                if (running[0]) return;
                if (!Updater.canInstall(host)) {
                    status.setTextColor(0xFFD98324);
                    status.setText("系统还没允许本应用安装应用。点这里去打开「安装未知应用」，回来再点一次立即更新。");
                    status.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            Updater.openInstallSettings(host);
                        }
                    });
                    Updater.openInstallSettings(host);
                    return;
                }
                running[0] = true;
                cancelled[0] = false;
                bar.setVisibility(View.VISIBLE);
                status.setTextColor(C.text2);
                status.setText("正在连接 GitHub…");
                sh.pairActions("取消下载", new Runnable() {
                    @Override
                    public void run() {
                        cancelled[0] = true;
                        status.setText("已取消。安装包没有装到系统里，可以随时回来重下。");
                        bar.setVisibility(View.GONE);
                        running[0] = false;
                        sh.pairActions("以后再说", new Runnable() {
                            @Override
                            public void run() {
                                sh.close();
                            }
                        }, "立即更新", new Runnable() {
                            @Override
                            public void run() {
                                // 取消后重新点主按钮走同一套流程；这里直接复用页脚回调
                                sh.close();
                                host.openUpdate(info);
                            }
                        });
                    }
                }, "正在下载…", new Runnable() {
                    @Override
                    public void run() {
                        // 下载中不再重复触发
                    }
                });

                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            File apk = Updater.download(host, info, new Updater.Progress() {
                                @Override
                                public void onProgress(final int pct, final long done, final long total) {
                                    if (cancelled[0] || host.isFinishing()) return;
                                    host.runOnUiThread(new Runnable() {
                                        @Override
                                        public void run() {
                                            bar.setProgress(pct);
                                            status.setText("正在下载 " + pct + "% · "
                                                    + (done / 1024) + " / " + (total / 1024) + " KB");
                                        }
                                    });
                                }
                            });
                            if (cancelled[0]) {
                                Updater.clearCache(host);
                                return;
                            }
                            host.runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    bar.setProgress(100);
                                    status.setTextColor(C.accent);
                                    status.setText("下载完成，正在打开安装界面…");
                                }
                            });
                            Thread.sleep(260);
                            if (cancelled[0]) return;
                            Updater.install(host, apk);
                        } catch (final Exception e) {
                            host.runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    running[0] = false;
                                    bar.setVisibility(View.GONE);
                                    status.setTextColor(0xFFD9534F);
                                    status.setText("下载失败：" + friendly(e));
                                    sh.pairActions("稍后再试", new Runnable() {
                                        @Override
                                        public void run() {
                                            sh.close();
                                        }
                                    }, "重试", new Runnable() {
                                        @Override
                                        public void run() {
                                            // 重新开一页，避免在旧页面上叠状态
                                            sh.close();
                                            host.openUpdate(info);
                                        }
                                    });
                                }
                            });
                        }
                    }
                }, "update-download").start();
            }
        });
    }

    private static String friendly(Exception e) {
        String m = e.getMessage();
        if (m == null || m.length() == 0) m = e.getClass().getSimpleName();
        if (m.contains("Unable to resolve host") || m.contains("Failed to connect")
                || m.contains("timeout") || m.contains("timed out")) {
            return "连不上 GitHub，检查一下网络（部分网络需要代理）";
        }
        return m;
    }
}
