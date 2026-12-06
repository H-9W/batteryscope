package com.batteryscope.app;

/** 版本信息：应用内「关于 / 版本更新」统一从这里取，避免各处写死对不上 */
public final class Version {

    /** 对外版本号（与 APK versionName 一致） */
    public static final String NAME = "1.2.2";
    /** 版本更新里展示的版本 */
    public static final String TAG = "v1.2.2";
    public static final int CODE = 11;

    /**
     * 当前版本的更新内容（只列这一个版本，条数少、说人话）。
     */
    public static final String[] CHANGES = {
            "全厂商适配：电池节点不再只认 5 个固定目录，先试常见目录再扫遍整个 power_supply；电压、电流、温度、容量支持多套命名，容量与循环次数还能从 bms 补读",
            "Root 通道加固：Magisk 被系统冻结、su 超时时自动重试并延长等待，减少「明明有 Root 却读不到」",
            "厂商保活提示补齐：三星、魅族、红魔/努比亚、摩托罗拉、索尼、华硕、联想、中兴、传音、Pixel、Nothing 都有对应说明，未识别品牌走通用方案；苹果 iOS 不在支持范围",
            "按需求移除「玻璃模糊强度」设置、滑杆与相关文案，背景玻璃统一为固定强度；偏好与备份里的模糊字段一并删除",
            "上一轮修复保留：二级页底部留白、导出副本写不进时退回缓存、多核验证缺数原因按真实窗口说明"
    };

    private Version() {
    }
}
