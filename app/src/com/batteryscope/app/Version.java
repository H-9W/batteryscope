package com.batteryscope.app;

/** 版本信息：应用内「关于 / 版本更新」统一从这里取，避免各处写死对不上 */
public final class Version {

    /** 对外版本号（与 APK versionName 一致） */
    public static final String NAME = "1.3.3";
    /** 版本更新里展示的版本 */
    public static final String TAG = "v1.3.3";
    public static final int CODE = 19;

    /**
     * 当前版本的更新内容（只列这一个版本，条数少、说人话）。
     */
    public static final String[] CHANGES = {
            "实时图能按住往回看了：手指往右拖就退回更早的波形，顶部写着「回看 −1m12s」，右侧一根虚线游标标出那一刻的值；松手 3 秒自己回到实时，拖回最左边也是实时",
            "今日损耗卡多了一句人话：按今天自己的放电速率推算「剩余 62% 约还能用 15h20m」。放电太少（速率低于 0.15 %/h）就不硬算，直接说还没攒够数据",
            "通知栏加上了预计时间：充电写「预计 2 小时 14 分后充满」，放电写「预计还能用 9 小时 30 分」；读不到库仑计数、电流太小或算出来离谱时写「剩余时间待定」，不给天文数字",
            "顺手修了几处小毛病：图表回看时不再画会呼吸的直播点（避免误以为还在实时刷新），拖动时禁止外层滚动抢手势，游标读数与右上角数字保持一致",
            "版本号到 1.3.3（versionCode 19）"
    };

    private Version() {
    }
}
