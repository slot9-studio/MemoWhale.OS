package com.ryuulee.memowhale.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;

/**
 * 备忘鲸动态皮肤引擎中枢（对齐《皮肤包规范 v1.1》§7）。
 *
 * - 唯一状态源：CURRENT（不可变 SkinPack，默认内置 neon-cat-8bit 银狼 LV.999 暗夜像素风）；
 * - 唯一切肤入口：apply(SkinPack)；会议进行中 / AWAIT_INFO 锁定时拒绝切换；
 * - 会议页隔离：CircleDetailActivity 通过 snapshot() 获取不可变快照，会议中途绝不随外部切肤跳变；
 * - 不承载任何业务逻辑。
 */
public final class UiTheme {

    public static final String[] ROLE_CODES = {
            "OPT-01",
            "SOL-A",
            "SOL-B",
            "JUDGE"
    };

    private static volatile SkinPack current = SkinPack.defaultCyberPixel();
    private static volatile boolean meetingLocked = false;

    private UiTheme() { }

    // ---- 核心生命周期与切肤入口（供若离侧加载器与 UI 侧共同调用）----

    /** 获取当前生效的不可变皮肤包。 */
    public static SkinPack current() {
        SkinPack p = current;
        return p != null ? p : SkinPack.defaultCyberPixel();
    }

    /** 获取当前皮肤的不可变快照（供会议页 onResume 一次性读取，会议期间隔离不重读）。 */
    public static SkinPack snapshot() {
        return current();
    }

    /**
     * 切换皮肤的唯一入口（§7）。
     * - 会议进行中或 AWAIT_INFO 追问暂停中（meetingLocked=true）→ 拒绝切换并返回 false；
     * - pack == null → 自动优雅降级回内置默认皮肤（neon-cat-8bit）。
     */
    public static synchronized boolean apply(SkinPack pack) {
        if (meetingLocked) return false;
        current = (pack != null) ? pack : SkinPack.defaultCyberPixel();
        return true;
    }

    /** 恢复内置默认皮肤（受会议锁保护）。 */
    public static synchronized boolean resetToDefault() {
        return apply(SkinPack.defaultCyberPixel());
    }

    /** 会议进行中 / AWAIT_INFO 期间加锁，离开会议或会议结束后解锁。 */
    public static void setMeetingLocked(boolean locked) {
        meetingLocked = locked;
    }

    public static boolean isMeetingLocked() {
        return meetingLocked;
    }

    // ---- 动态便捷读数（全部实时委托给 current()，零硬编码常量）----

    public static int page()       { return current().page; }
    public static int chrome()     { return current().chrome(); }
    public static int surface()    { return current().surface; }
    public static int surfaceAlt() { return current().surfaceAlt; }
    public static int inset()      { return current().inset(); }
    public static int reader()     { return current().reader(); }
    public static int overlay()    { return current().overlay(); }

    public static int border()       { return current().border; }
    public static int borderStrong() { return current().borderStrong(); }
    public static int borderInput()  { return current().borderInput(); }
    public static int divider()      { return current().divider; }

    public static int text()          { return current().text; }
    public static int textBody()      { return current().textBody(); }
    public static int textSecondary() { return current().textSecondary(); }
    public static int textMuted()     { return current().textMuted; }
    public static int textDim()       { return current().textDim; }

    public static int accent()     { return current().accent; }
    public static int accentAlt()  { return current().accentAlt; }
    public static int accentPink() { return current().accentPink; }
    public static int onAccent()   { return current().onAccent; }

    public static int ok()   { return current().ok; }
    public static int warn() { return current().warn; }
    public static int err()  { return current().err; }
    public static int info() { return current().info; }

    public static int[] roleColors() { return current().roleColors(); }

    public static int roleColor(SkinPack p, int idx) {
        int[] rc = (p != null ? p : current()).roleColors();
        return rc[Math.max(0, Math.min(rc.length - 1, idx))];
    }

    public static int dp(Context ctx, int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    public static float dpf(Context ctx, float v) {
        return v * ctx.getResources().getDisplayMetrics().density;
    }

    private static volatile Typeface cachedPixelFont;
    private static volatile boolean pixelFontTried = false;

    /** 加载并缓存内置开源中文微像素字体 assets/fonts/pixel_cn.ttf（zpix.ttf）。 */
    public static Typeface pixelTypeface(Context ctx) {
        if (cachedPixelFont != null) return cachedPixelFont;
        if (pixelFontTried || ctx == null) return Typeface.MONOSPACE;
        pixelFontTried = true;
        try {
            cachedPixelFont = Typeface.createFromAsset(ctx.getAssets(), "fonts/pixel_cn.ttf");
            if (cachedPixelFont != null) return cachedPixelFont;
        } catch (Throwable ignored) { }
        return Typeface.MONOSPACE;
    }

    /** 统一字体应用：皮肤包提供 fonts/main.ttf 时优先使用；否则像素模式下默认使用内置 zpix 中文像素字。 */
    public static void applyTypeface(TextView tv, SkinPack p, boolean bold) {
        if (tv == null) return;
        SkinPack sp = (p != null) ? p : current();
        Typeface base = (sp.mainTypeface != null) ? sp.mainTypeface
                : (sp.isPixelMode() ? pixelTypeface(tv.getContext()) : Typeface.DEFAULT);
        tv.setTypeface(base, bold ? Typeface.BOLD : Typeface.NORMAL);
    }

    /** 应用正宗中文微像素字体（弹窗卡片等像素风场景优先使用内置 zpix.ttf，皮肤包自带字体时优先皮肤包）。 */
    public static void applyPixelFont(TextView tv, SkinPack p, boolean bold) {
        if (tv == null) return;
        SkinPack sp = (p != null) ? p : current();
        Typeface base = (sp.mainTypeface != null) ? sp.mainTypeface : pixelTypeface(tv.getContext());
        tv.setTypeface(base, bold ? Typeface.BOLD : Typeface.NORMAL);
    }

    /** 将历史浅色硬编码 hex 安全映射到当前皮肤的高对比语义色（兼容 showRich 签名）。 */
    public static int resolveDarkSafeColor(String colorHex) {
        return resolveSafeColor(colorHex, current());
    }

    public static int resolveSafeColor(String colorHex, SkinPack p) {
        SkinPack sp = (p != null) ? p : current();
        if (colorHex == null || colorHex.trim().isEmpty()) return sp.textBody();
        String s = colorHex.trim().toUpperCase();
        if ("#222233".equals(s) || "#33334A".equals(s) || "#3A3A4A".equals(s)) return sp.textBody();
        if ("#777788".equals(s) || "#888899".equals(s) || "#9999AA".equals(s)) return sp.textMuted;
        if ("#B23A3A".equals(s)) return sp.err;
        if ("#B26A3A".equals(s)) return sp.warn;
        if ("#3F7D6A".equals(s)) return sp.ok;
        return SkinPack.parseHexColor(colorHex, sp.textBody());
    }

    /** 沉浸状态栏与导航栏：自动跟随皮肤 chrome 底色与深浅图标策略。 */
    public static void applySystemBars(Activity act) {
        applySystemBars(act, current());
    }

    public static void applySystemBars(Activity act, SkinPack p) {
        if (act == null) return;
        SkinPack sp = (p != null) ? p : current();
        try {
            Window w = act.getWindow();
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(sp.chrome());
            w.setNavigationBarColor(sp.chrome());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                View decor = w.getDecorView();
                int flags = decor.getSystemUiVisibility();
                if (sp.isStatusBarLight()) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    }
                } else {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    }
                }
                decor.setSystemUiVisibility(flags);
            }
        } catch (Throwable ignored) { }
    }
}
