package com.batteryscope.app.data;

import java.util.HashMap;
import java.util.Map;

/**
 * 1.2.5：把裸 UID 变成人看得懂的名字，并把包名做得更"像应用"。
 *
 * <p>没有 Root / Shizuku 时，常规模式只能拿到前台时长，共享 UID 的系统组件一多，
 * 排行里就会出现一堆「UID 1000」「UID 1002」。这里按 Android 的 AID 表给它们安上名字，
 * 归类也更准确：电话、蓝牙、媒体、传感器各归各的，不再统统算成"系统"。</p>
 */
public final class Aid {

    /** 系统与待机（常规模式分摊出来的那一行） */
    public static final int SYSTEM_IDLE = 900099;

    private static final Map<Integer, String> NAMES = new HashMap<>();

    static {
        NAMES.put(1000, "Android 系统");
        NAMES.put(1001, "电话 / 短信");
        NAMES.put(1002, "蓝牙");
        NAMES.put(1003, "图形 / Shell");
        NAMES.put(1004, "输入法框架");
        NAMES.put(1005, "NFC");
        NAMES.put(1006, "耳机键");
        NAMES.put(1007, "日志");
        NAMES.put(1008, "通知服务");
        NAMES.put(1009, "Wi-Fi 热点");
        NAMES.put(1010, "Wi-Fi");
        NAMES.put(1011, "系统更新");
        NAMES.put(1012, "定位 / GPS");
        NAMES.put(1013, "媒体服务");
        NAMES.put(1014, "拨号");
        NAMES.put(1015, "VPN");
        NAMES.put(1016, "密钥库");
        NAMES.put(1017, "状态栏");
        NAMES.put(1019, "近场通信");
        NAMES.put(1020, "外置存储");
        NAMES.put(1021, "屏幕投影");
        NAMES.put(1022, "音频");
        NAMES.put(1023, "媒体存储");
        NAMES.put(1024, "相机");
        NAMES.put(1026, "网络诊断");
        NAMES.put(1027, "Wi-Fi 服务");
        NAMES.put(1030, "打印");
        NAMES.put(1032, "设备管理");
        NAMES.put(1034, "运营商服务");
        NAMES.put(1036, "移动网络");
        NAMES.put(1037, "系统界面");
        NAMES.put(1038, "前台服务管理");
        NAMES.put(1039, "Telecom");
        NAMES.put(1040, "媒体会话");
        NAMES.put(1041, "音频路由");
        NAMES.put(1045, "权限管理");
        NAMES.put(1047, "姿态 / 传感器");
        NAMES.put(1049, "三方应用服务");
        NAMES.put(1051, "通话管理");
        NAMES.put(1052, "蓝牙管理");
        NAMES.put(1054, "DRM");
        NAMES.put(1055, "网络日志");
        NAMES.put(1056, "网络统计");
        NAMES.put(1057, "下载服务");
        NAMES.put(1059, "Wi-Fi 直连");
        NAMES.put(1061, "动作识别");
        NAMES.put(1063, "低功耗蓝牙");
        NAMES.put(1064, "Telephony 内部");
        NAMES.put(1065, "网络策略");
        NAMES.put(1066, "OTA 升级");
        NAMES.put(1067, "遥测");
        NAMES.put(1068, "硬件服务");
        NAMES.put(1069, "输入事件");
        NAMES.put(1070, "媒体投影");
        NAMES.put(1071, "包管理");
        NAMES.put(1072, "电池服务");
        NAMES.put(1073, "厂商驱动");
        NAMES.put(1074, "热管理");
        NAMES.put(1075, "加速传感器");
        NAMES.put(1076, "网络服务");
        NAMES.put(2000, "ADB / Shell");
        NAMES.put(9999, "未分配");
    }

    private Aid() {
    }

    /** 纯系统 UID 的可读名称；不是已知系统 UID 返回 null */
    public static String nameOf(int uid) {
        if (uid == SYSTEM_IDLE) return "系统与待机";
        String n = NAMES.get(uid);
        if (n != null) return n;
        // 10000 以上是真正的第三方应用 UID，129000 段是系统应用区
        if (uid >= 130000 && uid < 200000) return "系统应用";
        return null;
    }

    /** 系统 UID 归类：省电统计里这些本来就不该算到某个 App 头上 */
    public static boolean isSystemUid(int uid) {
        return (uid > 0 && uid < 10000) || (uid >= 130000 && uid < 200000) || uid == SYSTEM_IDLE;
    }

    /**
     * 包名美化：com.example.music → music、com.miui.securitycenter → securitycenter。
     * 只在拿不到应用名时兜底，别把正经 label 覆盖掉。
     */
    public static String shortOf(String pkg) {
        if (pkg == null || pkg.length() == 0) return "";
        int i = pkg.lastIndexOf('.');
        return i >= 0 && i + 1 < pkg.length() ? pkg.substring(i + 1) : pkg;
    }
}
