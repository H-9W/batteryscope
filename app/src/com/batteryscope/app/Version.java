package com.batteryscope.app;

/** 版本信息：应用内「关于 / 版本更新」统一从这里取，避免各处写死对不上 */
public final class Version {

    /** 对外版本号（与 APK versionName 一致） */
    public static final String NAME = "1.2.5";
    /** 版本更新里展示的版本 */
    public static final String TAG = "v1.2.5";
    public static final int CODE = 14;

    /**
     * 当前版本的更新内容（只列这一个版本，条数少、说人话）。
     */
    public static final String[] CHANGES = {
            "多核验证默认开启并更严格：四路独立互校，任两路吻合才判可信；只有一路有数时明确标「单源 · 未交叉验证」，不再拿单路读数冒充验证结果",
            "常规模式更准：估算电压用真实读到的电压做锚点自校准（限幅 ±120 mV）并加温度补偿；电流反推门槛提到 800 µAh、结果走平滑，排行不再每 4 秒跳一个数",
            "识别更多应用：内置系统 UID 名称表（Android 系统 / 蓝牙 / 媒体服务 / 电话 等），无名 UID 不再显示成「UID 1002」；排行单列门槛从 60 秒降到 15 秒、上限从 40 行提到 60 行",
            "更安全：Root / Shizuku 命令加了只读白名单闸门，重定向、写盘、改权限、改系统设置一律拦截；应用不含 INTERNET 权限，数据不出手机",
            "更流畅：5Hz 采样不再每帧都问系统要电池广播（1 秒缓存一次），排行页的使用情况查询加 8 秒缓存，滚动和切页更稳"
    };

    private Version() {
    }
}
