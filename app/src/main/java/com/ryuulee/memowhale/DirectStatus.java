package com.ryuulee.memowhale;

/**
 * 直连能力表（纯逻辑，不依赖 Android，可离线测）。
 *
 * <p>「我的」页那块 DIRECT.STATUS 面板只认这里，不要在 UI 里自己写 if/else 或硬编码中文。
 *
 * <p>2026-11-25 用户拍板：豆包保持走网页、不再动；千问没有直连实现 ⇒ 面板如实显示「未开通」，
 * 点它的测试按钮弹「前面的道路以后再来探索吧」。
 */
public final class DirectStatus {

    /** 有直连实现，且当前启用直连。 */
    public static final int READY = 0;
    /** 有直连实现，但当前走网页（豆包就是这一档，用户要求不动）。 */
    public static final int WEB_ONLY = 1;
    /** 压根没有直连实现（千问）。 */
    public static final int NOT_IMPLEMENTED = 2;

    /** 面板要显示的六家，顺序固定；与 Settings.ORDER 一致（有测试盯着）。 */
    private static final String[] FAMILIES = {
            Providers.DEEPSEEK, Providers.GLM, Providers.KIMI,
            Providers.DOUBAO, Providers.YUANBAO, Providers.QWEN
    };

    private DirectStatus() { }

    public static String[] families() { return FAMILIES.clone(); }

    /** 这家有没有直连实现。未知 key 一律 false（负控制）。 */
    public static boolean hasDirect(String key) {
        if (key == null) return false;
        switch (key) {
            case Providers.DEEPSEEK:
            case Providers.GLM:
            case Providers.KIMI:
            case Providers.DOUBAO:
            case Providers.YUANBAO:
                return true;
            default:
                return false;
        }
    }

    public static int state(String key, boolean directEnabled) {
        if (!hasDirect(key)) return NOT_IMPLEMENTED;
        return directEnabled ? READY : WEB_ONLY;
    }

    /** 没有直连的那家，点测试按钮要弹的那句话（全 App 只此一处）。 */
    public static String notImplementedLine() {
        return "前面的道路以后再来探索吧";
    }
}