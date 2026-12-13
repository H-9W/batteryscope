package com.batteryscope.app;

/** 版本信息：应用内「关于 / 版本更新」统一从这里取，避免各处写死对不上 */
public final class Version {

    /** 对外版本号（与 APK versionName 一致） */
    public static final String NAME = "1.4.1";
    /** 版本更新里展示的版本 */
    public static final String TAG = "v1.4.1";
    public static final int CODE = 24;

    /**
     * 当前版本的更新内容（只列这一个版本，条数少、说人话）。
     */
    public static final String[] CHANGES = {
            "修「深度放电」的老口径：以前只看当天最后一帧电量，白天掉到 5%、晚上充满的日子会被当成没深放；现在按当天出现过的最低电量算，数据表新增 min_pct 列（旧库自动加列，老日子退回收尾电量并标注）",
            "首页体检摘要会自己刷新：以前建页时算一次就定住，充完电回来还是旧分数；现在回到首页超过一分钟就后台重算，慢的那次不会把新结果盖回去",
            "体检页新增「重新体检」按钮：页面开着时刚充完电、刚跨天，点一下就地重算，不用关掉再进",
            "体检页与导出的 HTML 都会写清「深度放电按当天最低电量」这一口径，老数据里按收尾电量判断的那几天会单独注明",
            "备份 / 恢复带上每天的最低电量：换机或恢复备份后体检的深放次数不会丢掉",
            "版本号到 1.4.1（versionCode 24）"
    };

    private Version() {
    }
}
