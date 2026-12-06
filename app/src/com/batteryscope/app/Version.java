package com.batteryscope.app;

/** 版本信息：应用内「关于 / 版本更新」统一从这里取，避免各处写死对不上 */
public final class Version {

    /** 对外版本号（与 APK versionName 一致） */
    public static final String NAME = "1.1.2";
    /** 版本更新里展示的版本 */
    public static final String TAG = "v1.1.2";
    public static final int CODE = 7;

    /** 当前版本的更新内容（只展示这一个版本） */
    public static final String[] CHANGES = {
            "修正历史充电峰值：早期版本用单帧电流计算，偶发毛刺把一次 USB 充电记成 46 W / 67 W，"
                    + "升级时把「超过 30 W 且高于该次均值 3 倍」的异常值统一抹掉，详情页与近 30 天汇总不再出现假峰值",
            "「查看全部 N 条充电记录」：详情页仍默认列最近 6 条，超出部分点开是完整列表，可滚动回看长期记录",
            "设置 → 数据新增「清空充电记录」：只删插拔生成的充电历史，逐秒采样、日汇总与应用排行都保留",
            "桌面小组件充电时不再显示「今日暂无放电」，改为「本次已充 xx mAh」/「正在记录本次充电」",
            "备份文件名精确到秒（原来到分钟，同一分钟内连点两次会覆盖前一份）",
            "从旧备份恢复时同样过滤异常峰值，恢复完看到的就是干净数据",
            "数据库升到 v4，只为执行一次峰值修正，不动采样、排行与充电条数"
    };

    private Version() {
    }
}
