package com.batteryscope.app.ui;

import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batteryscope.app.C;
import com.batteryscope.app.Fmt;
import com.batteryscope.app.Ui;
import com.batteryscope.app.core.LiveStream;
import com.batteryscope.app.core.Shell;
import com.batteryscope.app.data.Repo;
import com.batteryscope.app.data.Snap;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

public class DetailPage extends Page {

    private static final String[] METRICS = {"功率", "电流", "电压"};
    private LiveChart chart;
    private TextView tvNow, tvMax, tvAvg;
    private Chips metricChips;
    private int metric = 0;
    private boolean liveOn = false;
    private final float[] statBuf = new float[LiveStream.CAP];
    private final long[] statTs = new long[LiveStream.CAP];

    private TextView vVolt, vCur, vTemp, vLevel, vFull, vDesign, vHealth, vCycle, vTech, vStatus;
    private BarChart dayChart, hourChart;
    private TextView tv30, tv24;

    private long lastRefresh = 0;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean loadingSys;

    public DetailPage(MainActivity h) {
        super(h);
    }

    @Override
    public void build() {
        header("电池详情", "实时曲线 · 电池健康 · 长期损耗");

        // ---------------- 实时曲线
        GlassCard live = card(28, 18);
        LinearLayout head = Ui.row(ctx);
        head.addView(Ui.tv(ctx, "实时趋势", 15, Ui.SEMI, C.text));
        View sp = new View(ctx);
        head.addView(sp, Ui.lpw(1));
        metricChips = new Chips(ctx);
        metricChips.height(34);
        metricChips.setup(METRICS, 0, new Chips.OnPick() {
            @Override
            public void onPick(int index) {
                metric = index;
                chart.setMetric(index);
                refreshStats();
            }
        });
        head.addView(metricChips, new LinearLayout.LayoutParams(Ui.dp(178),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        live.addView(head);

        chart = new LiveChart(ctx);
        chart.setMetric(0);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(132));
        clp.topMargin = Ui.dp(10);
        live.addView(chart, clp);

        LinearLayout stats = Ui.row(ctx);
        stats.setPadding(0, Ui.dp(6), 0, 0);
        tvNow = statCell(stats, "当前");
        tvMax = statCell(stats, "峰值");
        tvAvg = statCell(stats, "平均");
        live.addView(stats);
        add(live, 0);

        // ---------------- 电池参数
        section("电池信息", Shell.active() ? "sysfs 直读" : "框架读数");
        GlassCard info = card(26, 16);
        vVolt = Ui.value(ctx, "--", 13);
        vCur = Ui.value(ctx, "--", 13);
        vTemp = Ui.value(ctx, "--", 13);
        vLevel = Ui.value(ctx, "--", 13);
        vFull = Ui.value(ctx, "--", 13);
        vDesign = Ui.value(ctx, "--", 13);
        vHealth = Ui.value(ctx, "--", 13);
        vCycle = Ui.value(ctx, "--", 13);
        vTech = Ui.value(ctx, "--", 13);
        vStatus = Ui.value(ctx, "--", 13);
        info.addView(infoRow("实时电压", vVolt));
        info.addView(infoRow("实时电流", vCur));
        info.addView(infoRow("电池温度", vTemp));
        info.addView(divider());
        info.addView(infoRow("当前电量", vLevel));
        info.addView(infoRow("满充容量", vFull));
        info.addView(infoRow("设计容量", vDesign));
        info.addView(infoRow("健康度", vHealth));
        info.addView(infoRow("循环次数", vCycle));
        info.addView(divider());
        info.addView(infoRow("电池技术", vTech));
        info.addView(infoRow("充电状态", vStatus));
        add(info, 0);

        // ---------------- 30 天
        section("30 天损耗", "按日");
        GlassCard c30 = card(26, 16);
        tv30 = Ui.tv(ctx, "--", 13, Ui.SEMI, C.text2);
        c30.addView(tv30);
        dayChart = new BarChart(ctx);
        LinearLayout.LayoutParams lp30 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(124));
        lp30.topMargin = Ui.dp(10);
        c30.addView(dayChart, lp30);
        add(c30, 0);

        // ---------------- 小时分布
        section("今日小时分布", "24 段");
        GlassCard c24 = card(26, 16);
        tv24 = Ui.tv(ctx, "--", 13, Ui.SEMI, C.text2);
        c24.addView(tv24);
        hourChart = new BarChart(ctx);
        LinearLayout.LayoutParams lp24 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(110));
        lp24.topMargin = Ui.dp(10);
        c24.addView(hourChart, lp24);
        add(c24, 0);

        refresh(false);
    }

    private TextView statCell(LinearLayout box, String label) {
        LinearLayout c = Ui.column(ctx);
        TextView v = Ui.tv(ctx, "--", 15, Ui.SEMI, C.text);
        TextView l = Ui.tv(ctx, label, 11, Ui.REG, C.text3);
        c.addView(v);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(1);
        c.addView(l, lp);
        box.addView(c, Ui.lpw(1));
        return v;
    }

    @Override
    public void onShow() {
        liveStart();
        refresh(false);
    }

    @Override
    public void onHide() {
        liveEnd();
    }

    private void liveStart() {
        if (liveOn) return;
        liveOn = true;
        LiveStream.acquire(ctx);
    }

    private void liveEnd() {
        if (!liveOn) return;
        liveOn = false;
        LiveStream.release();
    }

    @Override
    public void onTick() {
        refreshStats();
        if (System.currentTimeMillis() - lastRefresh > 5000) refresh(false);
    }

    public void refresh(boolean force) {
        lastRefresh = System.currentTimeMillis();
        refreshStats();

        Snap s = reader.read(false);
        vVolt.setText(Fmt.volt(s.voltMv));
        vCur.setText(Fmt.current(s.curUa));
        vTemp.setText(Fmt.temp(s.tempTenth));
        vLevel.setText(Math.round(s.levelPct()) + "%");
        vTech.setText(s.tech == null ? "锂离子" : s.tech);
        vStatus.setText(statusText(s.status, s.plugged));

        loadSys(s);
        drawDays();
    }

    private void loadSys(final Snap s) {
        if (!Shell.active() || loadingSys) return;
        loadingSys = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                // 容量/循环这类慢变量 10 分钟读一次就够，不必每 5 秒再起进程
                Shell.SysData sd = Shell.readSysfsDetail();
                final Shell.SysData f = sd;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        loadingSys = false;
                        if (!f.ok) return;
                        vFull.setText(f.fullUah > 0 ? Fmt.mah(f.fullUah / 1000.0) : "--");
                        vDesign.setText(f.designUah > 0 ? Fmt.mah(f.designUah / 1000.0) : "--");
                        if (f.fullUah > 0 && f.designUah > 0) {
                            double h = f.fullUah * 100.0 / f.designUah;
                            vHealth.setText(String.format(Locale.US, "%.1f%%", h));
                        } else {
                            vHealth.setText("需 Root 读取");
                        }
                        vCycle.setText(f.cycles >= 0 ? f.cycles + " 次" : "无该节点");
                    }
                });
            }
        }, "detail-sysfs").start();
    }

    private String statusText(int status, boolean plugged) {
        if (status == android.os.BatteryManager.BATTERY_STATUS_CHARGING) return "充电中";
        if (status == android.os.BatteryManager.BATTERY_STATUS_FULL) return "已充满";
        if (status == android.os.BatteryManager.BATTERY_STATUS_DISCHARGING) return plugged ? "已接入电源" : "放电中";
        return plugged ? "已接入电源" : "未充电";
    }

    /** 当前 / 峰值 / 平均都取自实时流缓冲，1Hz 刷新，和曲线同一个数据源 */
    private void refreshStats() {
        int n = LiveStream.fill(statBuf, statTs, metric);
        if (n < 2) {
            return;
        }
        float last = statBuf[n - 1];
        float max = 0f;
        double sum = 0;
        for (int i = 0; i < n; i++) {
            max = Math.max(max, statBuf[i]);
            sum += statBuf[i];
        }
        tvNow.setText(fmtMetric(last));
        tvMax.setText(fmtMetric(max));
        tvAvg.setText(fmtMetric((float) (sum / n)));
    }

    private String fmtMetric(float x) {
        if (metric == 0) return Fmt.power(x / 1000.0);
        if (metric == 1) return Math.round(x) + " mA";
        return String.format(Locale.US, "%.2f V", x);
    }

    private void drawDays() {
        List<Repo.DayBar> bars = repo.bars(30);
        float[] v = new float[bars.size()];
        String[] labels = new String[bars.size()];
        for (int i = 0; i < bars.size(); i++) {
            v[i] = (float) bars.get(i).mah;
            Repo.DayBar b = bars.get(i);
            labels[i] = (i % 5 == 0 || i == bars.size() - 1) ? b.day.substring(5) : "";
        }
        dayChart.setData(v, labels, bars.size() - 1, C.accent);
        tv30.setText("合计 " + Fmt.mah(repo.sumMah(bars)) + " · 日均 "
                + Fmt.mah(repo.sumMah(bars) / 30.0));

        Repo.DayBar today = repo.dayBar(LocalDate.now());
        float[] hv = new float[24];
        String[] hl = new String[24];
        for (int i = 0; i < 24; i++) {
            hv[i] = (float) today.hours[i];
            hl[i] = (i % 6 == 0) ? String.valueOf(i) : "";
        }
        hourChart.setData(hv, hl, -1, C.mix(C.green, C.accent, 0.35f));
        tv24.setText("今日 " + Fmt.mah(today.mah) + " · 采样 " + today.samples + " 次");
    }
}
