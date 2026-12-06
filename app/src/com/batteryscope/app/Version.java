package com.batteryscope.app;

/** 版本信息：应用内「关于 / 版本更新」统一从这里取，避免各处写死对不上 */
public final class Version {

    /** 对外版本号（与 APK versionName 一致） */
    public static final String NAME = "1.0.3";
    /** 版本更新里展示的版本 */
    public static final String TAG = "v1.0.3";
    public static final int CODE = 4;

    /** 当前版本的更新内容（只展示这一个版本） */
    public static final String[] CHANGES = {
            "导出改为 HTML：每次导出生成单文件网页报告，自动存到「下载/电量检测导出/」新文件夹",
            "换肤零掉帧：快照 / 换色 / 重建拆成三帧流水线，重建帧被静态蒙层完全盖住，再 300ms 交叉淡出",
            "环形表盘收口：中心数字、状态与预计可用时间按圆弧弦宽自动缩放裁剪，任何内容都不越出圆环",
            "自绘滑杆替换原生 SeekBar：0% 与 100% 两端的滑块完整显示在轨道内，不再被裁掉一半",
            "实时数据流：常驻 Root / Shizuku 进程 5Hz 直读电流电压，Shizuku 通道改用远程进程替代 binder dump",
            "实时波形：横轴按真实时间滚动，波形持续上下起伏，不再是每秒跳一格的阶梯刷新",
            "采样间隔联动排行：归因节奏跟随采样间隔（1 秒采样约每 5 秒差分一次），设置页切换后即时生效",
            "新增日/小时增量统计表，高频采样下日汇总与小时分布不再丢数据、也不卡顿",
            "Root 未授权时点击「检测并激活」自动跳到 KernelSU / Magisk / APatch 超级用户页去授权",
            "预计可用时间改用一分钟均值电流，并收紧显示上限，时间与功率读数更准"
    };

    private Version() {
    }
}
