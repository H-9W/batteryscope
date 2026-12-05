package com.batteryscope.app;

/** 版本信息：应用内「关于 / 版本历史」统一从这里取，避免各处写死对不上 */
public final class Version {

    /** 对外版本号（与 APK versionName 一致） */
    public static final String NAME = "1.0.0";
    /** 版本历史里展示的版本 */
    public static final String TAG = "v1.0";
    public static final int CODE = 1;
    /** 本版本更新时间 */
    public static final String DATE = "2026-12-05";

    public static final String[] CHANGES = {
            "采样间隔改为 1 秒 / 5 秒 / 10 秒 / 1 分钟，按绝对时间对齐，实测偏差 ≤ 2 ms",
            "分段选择器与底部导航栏支持按住滑动切换，高亮块跟随手指",
            "深浅主题就地换肤并交叉淡化，切换不再重启界面",
            "修复浅色主题下卡片与导航栏出现直角阴影的问题",
            "损耗总量取电荷计数器差值，应用排行取系统 batterystats 每 10 分钟差分",
            "Root / Shizuku 双通道激活，悬浮监控胶囊与 CSV 导出"
    };

    private Version() {
    }
}
