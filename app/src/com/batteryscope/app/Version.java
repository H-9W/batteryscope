package com.batteryscope.app;

/** 版本信息：应用内「关于 / 版本更新」统一从这里取，避免各处写死对不上 */
public final class Version {

    /** 对外版本号（与 APK versionName 一致） */
    public static final String NAME = "1.2.4";
    /** 版本更新里展示的版本 */
    public static final String TAG = "v1.2.4";
    public static final int CODE = 13;

    /**
     * 当前版本的更新内容（只列这一个版本，条数少、说人话）。
     */
    public static final String[] CHANGES = {
            "常规模式补齐应用排行：不再要求 Root / Shizuku，给一次「使用情况访问」就按前台时长把实测总损耗分摊到各应用，分摊总和严格等于总损耗",
            "同一套功能两种权限叠加：Root 和 Shizuku 随时可开，开了自动换成 UID 级 batterystats 真值；关掉回落常规估算，两种模式都不缺功能",
            "常规模式新增「系统与待机」一行，把没有前台时长的损耗单独归类，账目对得上，不把待机损耗硬塞给某个 App",
            "排行口径随通道自动切换并写明来源，估算与实测分别标注，避免把估算当实测",
            "延续 1.2.3 的常规模式（电流反推、电压估算、后台保活）与全厂商适配"
    };

    private Version() {
    }
}
