package com.ryuulee.memowhale.ui;

import android.graphics.Bitmap;
import android.graphics.Typeface;

import org.json.JSONObject;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * 备忘鲸不可变皮肤包值对象（对齐《皮肤包规范 v1.1》契约）。
 *
 * 设计原则：
 * 1. 纯值对象 + 不可变快照：供 UiTheme.current() 与 CircleDetailActivity 会议隔离快照使用；
 * 2. 纯 Java 色值解析与范围钳制（不依赖 android.graphics.Color 静态方法，支持纯 JVM 离线单测）；
 * 3. 局部降级：任何键缺失、格式错误或越界均回退默认值或钳制到安全区间，绝不抛异常崩溃。
 */
public final class SkinPack {

    public static final String DEFAULT_ID = "neon-cat-8bit";
    public static final String MODE_PIXEL = "pixel";
    public static final String MODE_FLAT  = "flat";

    public static final String TRANS_DISSOLVE = "dissolve";
    public static final String TRANS_FADE     = "fade";
    public static final String TRANS_SLIDE    = "slide";
    public static final String TRANS_NONE     = "none";

    public static final String SPLASH_PIXEL_BURST = "pixel_burst";
    public static final String SPLASH_FADE        = "fade";
    public static final String SPLASH_NONE        = "none";

    // ---- Drawable 资源键名常量（对齐规范 §5，无后缀）----
    public static final String RES_ICON_MEMO          = "icon_memo";
    public static final String RES_ICON_MEMO_ACTIVE   = "icon_memo_active";
    public static final String RES_ICON_PRESET        = "icon_preset";
    public static final String RES_ICON_PRESET_ACTIVE = "icon_preset_active";
    public static final String RES_ICON_CIRCLE        = "icon_circle";
    public static final String RES_ICON_CIRCLE_ACTIVE = "icon_circle_active";
    public static final String RES_ICON_MINE          = "icon_mine";
    public static final String RES_ICON_MINE_ACTIVE   = "icon_mine_active";
    public static final String RES_BAR_TOP            = "bar_top";
    public static final String RES_BAR_BOTTOM         = "bar_bottom";
    public static final String RES_CARD_BG            = "card_bg";
    public static final String RES_PAGE_BG            = "page_bg";
    public static final String RES_BANNER_PREFIX      = "banner_";

    // ---- manifest.json 元信息 ----
    public final String id;
    public final String name;
    public final String author;
    public final String version;
    public final String minAppVersion;
    public final String maxAppVersion;
    public final String description;

    // ---- 4.1 基础色板 ----
    public final int page;
    public final int surface;
    public final int surfaceAlt;
    public final int border;
    public final int divider;
    public final int text;
    public final int textMuted;
    public final int textDim;
    public final int accent;
    public final int accentAlt;
    public final int accentPink;
    public final int onAccent;

    // ---- 4.2 四态语义色 ----
    public final int ok;
    public final int warn;
    public final int err;
    public final int info;

    // ---- 4.3 四席颜色（圆桌专用）----
    public final int seatOptimizer;
    public final int seatAnswererA;
    public final int seatAnswererB;
    public final int seatJudge;

    // ---- 4.4 尺寸与字号（已钳制到安全区间）----
    public final int radiusCard;
    public final int radiusButton;
    public final int stroke;
    public final int spaceXs;
    public final int spaceSm;
    public final int spaceMd;
    public final int spaceLg;
    public final int spaceXl;
    public final int titleSize;
    public final int bodySize;
    public final int metaSize;
    public final int monoSize;
    public final int lineSpacing;

    // ---- 4.5 字体、渲染风格与动效 ----
    public final String fontMainPath;
    public final Typeface mainTypeface;
    public final String styleMode;
    public final boolean rainbowSelected;
    public final int scanlineAlpha;
    public final boolean ambientGlow;
    public final int ambientGlowAlpha;
    public final Boolean statusBarLight;
    public final String pageTransition;
    public final int transitionDurationMs;
    public final String splash;
    public final int splashDurationMs;
    public final boolean motionEnable;

    // ---- 5. 可选 drawable 位图覆盖表 ----
    private final Map<String, Bitmap> bitmaps;

    private static volatile SkinPack DEFAULT_INSTANCE;

    private SkinPack(Builder b) {
        this.id = b.id;
        this.name = b.name;
        this.author = b.author;
        this.version = b.version;
        this.minAppVersion = b.minAppVersion;
        this.maxAppVersion = b.maxAppVersion;
        this.description = b.description;

        this.page = b.page;
        this.surface = b.surface;
        this.surfaceAlt = b.surfaceAlt;
        this.border = b.border;
        this.divider = b.divider;
        this.text = b.text;
        this.textMuted = b.textMuted;
        this.textDim = b.textDim;
        this.accent = b.accent;
        this.accentAlt = b.accentAlt;
        this.accentPink = b.accentPink;
        this.onAccent = b.onAccent;

        this.ok = b.ok;
        this.warn = b.warn;
        this.err = b.err;
        this.info = b.info;

        this.seatOptimizer = b.seatOptimizer;
        this.seatAnswererA = b.seatAnswererA;
        this.seatAnswererB = b.seatAnswererB;
        this.seatJudge = b.seatJudge;

        this.radiusCard = clamp(b.radiusCard, 0, 40);
        this.radiusButton = clamp(b.radiusButton, 0, 40);
        this.stroke = clamp(b.stroke, 0, 8);
        this.spaceXs = clamp(b.spaceXs, 0, 48);
        this.spaceSm = clamp(b.spaceSm, 0, 48);
        this.spaceMd = clamp(b.spaceMd, 0, 48);
        this.spaceLg = clamp(b.spaceLg, 0, 48);
        this.spaceXl = clamp(b.spaceXl, 0, 48);
        this.titleSize = clamp(b.titleSize, 10, 32);
        this.bodySize = clamp(b.bodySize, 10, 32);
        this.metaSize = clamp(b.metaSize, 10, 32);
        this.monoSize = clamp(b.monoSize, 10, 32);
        this.lineSpacing = clamp(b.lineSpacing, 0, 16);

        this.fontMainPath = b.fontMainPath;
        this.mainTypeface = b.mainTypeface;
        this.styleMode = normalizeStyleMode(b.styleMode);
        this.rainbowSelected = b.rainbowSelected;
        this.scanlineAlpha = clamp(b.scanlineAlpha, 0, 255);
        this.ambientGlow = b.ambientGlow;
        this.ambientGlowAlpha = clamp(b.ambientGlowAlpha, 0, 140);
        this.statusBarLight = b.statusBarLight;
        this.pageTransition = normalizeTransition(b.pageTransition);
        this.transitionDurationMs = clamp(b.transitionDurationMs, 0, 1000);
        this.splash = normalizeSplash(b.splash);
        this.splashDurationMs = clamp(b.splashDurationMs, 0, 1500);
        this.motionEnable = b.motionEnable;

        this.bitmaps = b.bitmaps.isEmpty()
                ? Collections.<String, Bitmap>emptyMap()
                : Collections.unmodifiableMap(new HashMap<String, Bitmap>(b.bitmaps));
    }

    /** 内置默认皮肤：银狼 LV.999 暗夜赛博 8-bit 像素风（neon-cat-8bit）。 */
    public static SkinPack defaultCyberPixel() {
        SkinPack inst = DEFAULT_INSTANCE;
        if (inst == null) {
            inst = new Builder().build();
            DEFAULT_INSTANCE = inst;
        }
        return inst;
    }

    /**
     * 从 manifest.json 与 theme.json 容错构造皮肤包（供加载器与离线单测直接调用）。
     * 任意 JSON 为空或语法损坏时自动降级回内置默认值，绝不抛异常。
     */
    public static SkinPack fromJson(String manifestJson, String themeJson) {
        return fromJson(manifestJson, themeJson, null, null);
    }

    public static SkinPack fromJson(String manifestJson, String themeJson,
                                    Typeface mainTypeface, Map<String, Bitmap> bitmaps) {
        Builder b = new Builder();

        if (manifestJson != null && !manifestJson.trim().isEmpty()) {
            try {
                JSONObject m = new JSONObject(manifestJson);
                b.id = optNonEmpty(m, "id", b.id);
                b.name = optNonEmpty(m, "name", b.name);
                b.author = optNonEmpty(m, "author", b.author);
                b.version = optNonEmpty(m, "version", b.version);
                b.minAppVersion = optNonEmpty(m, "minAppVersion", b.minAppVersion);
                b.maxAppVersion = optNonEmpty(m, "maxAppVersion", b.maxAppVersion);
                b.description = optNonEmpty(m, "description", b.description);
            } catch (Throwable ignored) { }
        }

        if (themeJson != null && !themeJson.trim().isEmpty()) {
            try {
                JSONObject t = new JSONObject(themeJson);
                b.page       = optColor(t, "page", b.page);
                b.surface    = optColor(t, "surface", b.surface);
                b.surfaceAlt = optColor(t, "surfaceAlt", b.surfaceAlt);
                b.border     = optColor(t, "border", b.border);
                b.divider    = optColor(t, "divider", b.divider);
                b.text       = optColor(t, "text", b.text);
                b.textMuted  = optColor(t, "textMuted", b.textMuted);
                b.textDim    = optColor(t, "textDim", b.textDim);
                b.accent     = optColor(t, "accent", b.accent);
                b.accentAlt  = optColor(t, "accentAlt", b.accentAlt);
                b.accentPink = optColor(t, "accentPink", b.accentPink);
                b.onAccent   = optColor(t, "onAccent", b.onAccent);

                b.ok   = optColor(t, "ok", b.ok);
                b.warn = optColor(t, "warn", b.warn);
                b.err  = optColor(t, "err", b.err);
                b.info = optColor(t, "info", b.info);

                JSONObject seat = t.optJSONObject("seat");
                if (seat != null) {
                    b.seatOptimizer = optColor(seat, "optimizer", b.seatOptimizer);
                    b.seatAnswererA = optColor(seat, "answererA", b.seatAnswererA);
                    b.seatAnswererB = optColor(seat, "answererB", b.seatAnswererB);
                    b.seatJudge     = optColor(seat, "judge", b.seatJudge);
                }

                JSONObject shape = t.optJSONObject("shape");
                if (shape != null) {
                    b.radiusCard   = optInt(shape, "radiusCard", b.radiusCard);
                    b.radiusButton = optInt(shape, "radiusButton", b.radiusButton);
                    b.stroke       = optInt(shape, "stroke", b.stroke);
                }

                JSONObject space = t.optJSONObject("space");
                if (space != null) {
                    b.spaceXs = optInt(space, "xs", b.spaceXs);
                    b.spaceSm = optInt(space, "sm", b.spaceSm);
                    b.spaceMd = optInt(space, "md", b.spaceMd);
                    b.spaceLg = optInt(space, "lg", b.spaceLg);
                    b.spaceXl = optInt(space, "xl", b.spaceXl);
                }

                JSONObject typoObj = t.optJSONObject("typography");
                if (typoObj == null) {
                    // 兼容仅写了旧草案 "text" 对象且未写颜色 "text" 的局部包
                    typoObj = t.optJSONObject("text");
                }
                if (typoObj != null) {
                    b.titleSize   = optInt(typoObj, "titleSize", b.titleSize);
                    b.bodySize    = optInt(typoObj, "bodySize", b.bodySize);
                    b.metaSize    = optInt(typoObj, "metaSize", b.metaSize);
                    b.monoSize    = optInt(typoObj, "monoSize", b.monoSize);
                    b.lineSpacing = optInt(typoObj, "lineSpacing", b.lineSpacing);
                }

                JSONObject font = t.optJSONObject("font");
                if (font != null) {
                    b.fontMainPath = optNonEmpty(font, "main", b.fontMainPath);
                }

                JSONObject style = t.optJSONObject("style");
                if (style != null) {
                    if (style.has("mode") && !style.isNull("mode")) {
                        b.styleMode = style.optString("mode", b.styleMode);
                    }
                    if (style.has("rainbowSelected") && !style.isNull("rainbowSelected")) {
                        b.rainbowSelected = style.optBoolean("rainbowSelected", b.rainbowSelected);
                    }
                    b.scanlineAlpha = optInt(style, "scanlineAlpha", b.scanlineAlpha);
                    if (style.has("ambientGlow") && !style.isNull("ambientGlow")) {
                        b.ambientGlow = style.optBoolean("ambientGlow", b.ambientGlow);
                    }
                    b.ambientGlowAlpha = optInt(style, "ambientGlowAlpha", b.ambientGlowAlpha);
                    if (style.has("statusBarLight") && !style.isNull("statusBarLight")) {
                        b.statusBarLight = style.optBoolean("statusBarLight");
                    }
                }

                JSONObject motion = t.optJSONObject("motion");
                if (motion != null) {
                    if (motion.has("pageTransition") && !motion.isNull("pageTransition")) {
                        b.pageTransition = motion.optString("pageTransition", b.pageTransition);
                    }
                    b.transitionDurationMs = optInt(motion, "durationMs", b.transitionDurationMs);
                    if (motion.has("splash") && !motion.isNull("splash")) {
                        b.splash = motion.optString("splash", b.splash);
                    }
                    b.splashDurationMs = optInt(motion, "splashDurationMs", b.splashDurationMs);
                    if (motion.has("enable") && !motion.isNull("enable")) {
                        b.motionEnable = motion.optBoolean("enable", b.motionEnable);
                    }
                }
            } catch (Throwable ignored) { }
        }

        if (mainTypeface != null) {
            b.mainTypeface = mainTypeface;
        }
        if (bitmaps != null) {
            for (Map.Entry<String, Bitmap> e : bitmaps.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    b.bitmap(e.getKey(), e.getValue());
                }
            }
        }
        return b.build();
    }

    // ---- 语义派生色（由核心色板确定性计算，适配任意深/浅皮肤）----

    public boolean isDark() {
        return luminance(page) < 0.45f;
    }

    public boolean isStatusBarLight() {
        return statusBarLight != null ? statusBarLight : !isDark();
    }

    /** 任意底色上自动推导高对比度前景色（深墨或纯白），保证深浅皮肤按钮文字都清晰。 */
    public static int contrastInk(int bgColor) {
        return luminance(bgColor) > 0.52f ? 0xFF0B0A14 : 0xFFFFFFFF;
    }

    public boolean isPixelMode() {
        return MODE_PIXEL.equals(styleMode);
    }

    public String effectiveTransition() {
        return motionEnable ? pageTransition : TRANS_NONE;
    }

    public String effectiveSplash() {
        return (motionEnable && splashDurationMs > 0) ? splash : SPLASH_NONE;
    }

    /** 顶/底栏底色（比 surface 略沉一层，默认皮肤精确还原 0xFF121022）。 */
    public int chrome() {
        return blend(surface, page, 0.45f);
    }

    /** 输入框/内嵌凹槽底色。 */
    public int inset() {
        return isDark() ? blend(page, surface, 0.28f) : blend(surfaceAlt, page, 0.35f);
    }

    /** 长文护眼阅读底板。 */
    public int reader() {
        return blend(page, surface, 0.60f);
    }

    /** 全屏网页查看层遮罩。 */
    public int overlay() {
        return withAlpha(page, 0xF2);
    }

    /** 强调描边。 */
    public int borderStrong() {
        return blend(border, accent, isDark() ? 0.24f : 0.32f);
    }

    /** 输入框常态描边。 */
    public int borderInput() {
        return blend(border, accent, 0.14f);
    }

    /** 长文正文柔化色（高对比不刺眼）。 */
    public int textBody() {
        return blend(text, textMuted, 0.14f);
    }

    /** 次要正文色。 */
    public int textSecondary() {
        return blend(text, textMuted, 0.52f);
    }

    /** 柔暗/柔浅强调底色（标签、表头、提示面板）。 */
    public int softTint(int color) {
        return blend(surface, color, isDark() ? 0.18f : 0.14f);
    }

    /** 按钮主填充色（从强调色平滑派生，确保与 onAccent 有高对比）。 */
    public int buttonFill(int color) {
        return isDark() ? blend(color, page, 0.36f) : blend(color, 0xFF000000, 0.08f);
    }

    /** 按钮按下色。 */
    public int buttonPressed(int color) {
        return isDark() ? blend(color, page, 0.52f) : blend(color, 0xFF000000, 0.22f);
    }

    /** 中性按钮填充 / 按下 / 禁用底色。 */
    public int neutralFill() {
        return blend(surfaceAlt, border, 0.30f);
    }

    public int neutralPressed() {
        return blend(surfaceAlt, accent, 0.22f);
    }

    public int disabledFill() {
        return blend(surface, page, 0.35f);
    }

    /** 像素按钮 3D 顶边高光 / 底部阴影。 */
    public int pixelHighlight() {
        return isDark() ? 0x44FFFFFF : 0x55FFFFFF;
    }

    public int pixelShadow() {
        return isDark() ? blend(page, 0xFF000000, 0.55f) : withAlpha(border, 0x99);
    }

    /** 四个圆桌席位色数组：[优化者, 回答者A, 回答者B, 审判者]。 */
    public int[] roleColors() {
        return new int[]{ seatOptimizer, seatAnswererA, seatAnswererB, seatJudge };
    }

    /** 获取皮肤包覆盖的位图（不存在或已回收时返回 null，由工厂回退默认图）。 */
    public Bitmap getBitmap(String key) {
        if (key == null) return null;
        Bitmap bmp = bitmaps.get(key);
        if (bmp == null) return null;
        try {
            if (bmp.isRecycled()) return null;
        } catch (Throwable ignored) { }
        return bmp;
    }

    public boolean hasBitmap(String key) {
        return getBitmap(key) != null;
    }

    /** 规范 §3：比较 semver 数值前缀（忽略 -gamma3 / -beta19 等预发布后缀）。 */
    public static int compareAppVersion(String v1, String v2) {
        int[] a = parseSemverCore(v1);
        int[] b = parseSemverCore(v2);
        for (int i = 0; i < 3; i++) {
            if (a[i] != b[i]) return Integer.compare(a[i], b[i]);
        }
        return 0;
    }

    private static int[] parseSemverCore(String v) {
        int[] out = { 0, 0, 0 };
        if (v == null) return out;
        String s = v.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        int dash = s.indexOf('-');
        if (dash >= 0) s = s.substring(0, dash);
        int plus = s.indexOf('+');
        if (plus >= 0) s = s.substring(0, plus);
        String[] parts = s.split("\\.");
        for (int i = 0; i < Math.min(3, parts.length); i++) {
            try {
                out[i] = Integer.parseInt(parts[i].trim());
            } catch (Throwable ignored) { }
        }
        return out;
    }

    // ---- 纯 Java 颜色工具（零 Android Stub 依赖）----

    /** 严格解析 #RRGGBB 或 #AARRGGBB；任何非法字符串均回退 fallback。 */
    public static int parseHexColor(String hex, int fallback) {
        if (hex == null) return fallback;
        String s = hex.trim();
        if (!s.startsWith("#")) return fallback;
        String body = s.substring(1);
        int len = body.length();
        if (len != 6 && len != 8) return fallback;
        for (int i = 0; i < len; i++) {
            char c = body.charAt(i);
            boolean okHex = (c >= '0' && c <= '9')
                    || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F');
            if (!okHex) return fallback;
        }
        try {
            long v = Long.parseLong(body, 16);
            if (len == 6) v |= 0xFF000000L;
            return (int) v;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    public static int withAlpha(int argb, int alpha) {
        return (clamp(alpha, 0, 255) << 24) | (argb & 0x00FFFFFF);
    }

    public static int blend(int c1, int c2, float ratio) {
        float t = Math.max(0f, Math.min(1f, ratio));
        int a1 = (c1 >>> 24) & 0xFF, r1 = (c1 >>> 16) & 0xFF, g1 = (c1 >>> 8) & 0xFF, b1 = c1 & 0xFF;
        int a2 = (c2 >>> 24) & 0xFF, r2 = (c2 >>> 16) & 0xFF, g2 = (c2 >>> 8) & 0xFF, b2 = c2 & 0xFF;
        int a = Math.round(a1 + (a2 - a1) * t);
        int r = Math.round(r1 + (r2 - r1) * t);
        int g = Math.round(g1 + (g2 - g1) * t);
        int b = Math.round(b1 + (b2 - b1) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static float luminance(int argb) {
        float r = ((argb >>> 16) & 0xFF) / 255f;
        float g = ((argb >>> 8) & 0xFF) / 255f;
        float b = (argb & 0xFF) / 255f;
        return 0.2126f * r + 0.7152f * g + 0.0722f * b;
    }

    public static String toHex(int argb) {
        return String.format("#%06X", argb & 0x00FFFFFF);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static String normalizeStyleMode(String mode) {
        if (MODE_FLAT.equalsIgnoreCase(mode)) return MODE_FLAT;
        return MODE_PIXEL;
    }

    private static String normalizeTransition(String tr) {
        if (TRANS_NONE.equalsIgnoreCase(tr)) return TRANS_NONE;
        if (TRANS_FADE.equalsIgnoreCase(tr)) return TRANS_FADE;
        if (TRANS_SLIDE.equalsIgnoreCase(tr)) return TRANS_SLIDE;
        return TRANS_DISSOLVE;
    }

    private static String normalizeSplash(String sp) {
        if (SPLASH_NONE.equalsIgnoreCase(sp)) return SPLASH_NONE;
        if (SPLASH_FADE.equalsIgnoreCase(sp)) return SPLASH_FADE;
        return SPLASH_PIXEL_BURST;
    }

    private static String optNonEmpty(JSONObject obj, String key, String fallback) {
        if (!obj.has(key) || obj.isNull(key)) return fallback;
        String s = obj.optString(key, "").trim();
        return s.isEmpty() ? fallback : s;
    }

    private static int optColor(JSONObject obj, String key, int fallback) {
        if (!obj.has(key) || obj.isNull(key)) return fallback;
        Object raw = obj.opt(key);
        if (!(raw instanceof String)) return fallback;
        return parseHexColor((String) raw, fallback);
    }

    private static int optInt(JSONObject obj, String key, int fallback) {
        if (!obj.has(key) || obj.isNull(key)) return fallback;
        Object raw = obj.opt(key);
        if (raw instanceof Number) return ((Number) raw).intValue();
        if (raw instanceof String) {
            try { return Integer.parseInt(((String) raw).trim()); } catch (Throwable ignored) { }
        }
        return fallback;
    }

    // ---- Builder（供内置默认皮肤与若离侧 SkinLoader 构造）----

    public static final class Builder {
        String id = DEFAULT_ID;
        String name = "霓虹猫猫 8-bit";
        String author = "猫若依";
        String version = "1.0.0";
        String minAppVersion = "3.0.0";
        String maxAppVersion = "3.9.9";
        String description = "暗夜赛博像素风（银狼 LV.999）";

        int page       = 0xFF0B0A14;
        int surface    = 0xFF171529;
        int surfaceAlt = 0xFF1C1933;
        int border     = 0xFF2B2648;
        int divider    = 0xFF231F3D;
        int text       = 0xFFF2F0FF;
        int textMuted  = 0xFF817BA0;
        int textDim    = 0xFF555070;
        int accent     = 0xFFA678FF;
        int accentAlt  = 0xFF00E5FF;
        int accentPink = 0xFFFF47A3;
        int onAccent   = 0xFFF2F0FF;

        int ok   = 0xFF35F2B3;
        int warn = 0xFFFFCE47;
        int err  = 0xFFFF5277;
        int info = 0xFF00E5FF;

        int seatOptimizer = 0xFFA678FF;
        int seatAnswererA = 0xFF00E5FF;
        int seatAnswererB = 0xFFFF47A3;
        int seatJudge     = 0xFFFFCE47;

        int radiusCard   = 8;
        int radiusButton = 6;
        int stroke       = 1;
        int spaceXs      = 4;
        int spaceSm      = 8;
        int spaceMd      = 12;
        int spaceLg      = 16;
        int spaceXl      = 24;
        int titleSize    = 17;
        int bodySize     = 15;
        int metaSize     = 12;
        int monoSize     = 13;
        int lineSpacing  = 4;

        String fontMainPath = null;
        Typeface mainTypeface = null;
        String styleMode = MODE_PIXEL;
        boolean rainbowSelected = true;
        int scanlineAlpha = 26;
        boolean ambientGlow = true;
        int ambientGlowAlpha = 52;
        Boolean statusBarLight = null;
        String pageTransition = TRANS_DISSOLVE;
        int transitionDurationMs = 235;
        String splash = SPLASH_PIXEL_BURST;
        int splashDurationMs = 320;
        boolean motionEnable = true;

        final Map<String, Bitmap> bitmaps = new HashMap<>();

        public Builder() { }

        public Builder(SkinPack base) {
            if (base == null) return;
            this.id = base.id;
            this.name = base.name;
            this.author = base.author;
            this.version = base.version;
            this.minAppVersion = base.minAppVersion;
            this.maxAppVersion = base.maxAppVersion;
            this.description = base.description;

            this.page = base.page;
            this.surface = base.surface;
            this.surfaceAlt = base.surfaceAlt;
            this.border = base.border;
            this.divider = base.divider;
            this.text = base.text;
            this.textMuted = base.textMuted;
            this.textDim = base.textDim;
            this.accent = base.accent;
            this.accentAlt = base.accentAlt;
            this.accentPink = base.accentPink;
            this.onAccent = base.onAccent;

            this.ok = base.ok;
            this.warn = base.warn;
            this.err = base.err;
            this.info = base.info;

            this.seatOptimizer = base.seatOptimizer;
            this.seatAnswererA = base.seatAnswererA;
            this.seatAnswererB = base.seatAnswererB;
            this.seatJudge = base.seatJudge;

            this.radiusCard = base.radiusCard;
            this.radiusButton = base.radiusButton;
            this.stroke = base.stroke;
            this.spaceXs = base.spaceXs;
            this.spaceSm = base.spaceSm;
            this.spaceMd = base.spaceMd;
            this.spaceLg = base.spaceLg;
            this.spaceXl = base.spaceXl;
            this.titleSize = base.titleSize;
            this.bodySize = base.bodySize;
            this.metaSize = base.metaSize;
            this.monoSize = base.monoSize;
            this.lineSpacing = base.lineSpacing;

            this.fontMainPath = base.fontMainPath;
            this.mainTypeface = base.mainTypeface;
            this.styleMode = base.styleMode;
            this.rainbowSelected = base.rainbowSelected;
            this.scanlineAlpha = base.scanlineAlpha;
            this.ambientGlow = base.ambientGlow;
            this.ambientGlowAlpha = base.ambientGlowAlpha;
            this.statusBarLight = base.statusBarLight;
            this.pageTransition = base.pageTransition;
            this.transitionDurationMs = base.transitionDurationMs;
            this.splash = base.splash;
            this.splashDurationMs = base.splashDurationMs;
            this.motionEnable = base.motionEnable;
            this.bitmaps.putAll(base.bitmaps);
        }

        public Builder id(String v) { if (v != null && !v.trim().isEmpty()) this.id = v.trim(); return this; }
        public Builder name(String v) { if (v != null && !v.trim().isEmpty()) this.name = v.trim(); return this; }
        public Builder author(String v) { if (v != null) this.author = v.trim(); return this; }
        public Builder version(String v) { if (v != null) this.version = v.trim(); return this; }
        public Builder description(String v) { if (v != null) this.description = v.trim(); return this; }

        public Builder page(int c) { this.page = c; return this; }
        public Builder surface(int c) { this.surface = c; return this; }
        public Builder surfaceAlt(int c) { this.surfaceAlt = c; return this; }
        public Builder border(int c) { this.border = c; return this; }
        public Builder divider(int c) { this.divider = c; return this; }
        public Builder text(int c) { this.text = c; return this; }
        public Builder textMuted(int c) { this.textMuted = c; return this; }
        public Builder textDim(int c) { this.textDim = c; return this; }
        public Builder accent(int c) { this.accent = c; return this; }
        public Builder accentAlt(int c) { this.accentAlt = c; return this; }
        public Builder accentPink(int c) { this.accentPink = c; return this; }
        public Builder onAccent(int c) { this.onAccent = c; return this; }

        public Builder ok(int c) { this.ok = c; return this; }
        public Builder warn(int c) { this.warn = c; return this; }
        public Builder err(int c) { this.err = c; return this; }
        public Builder info(int c) { this.info = c; return this; }

        public Builder seats(int opt, int a, int b, int j) {
            this.seatOptimizer = opt; this.seatAnswererA = a;
            this.seatAnswererB = b; this.seatJudge = j;
            return this;
        }

        public Builder styleMode(String m) { this.styleMode = m; return this; }
        public Builder rainbowSelected(boolean v) { this.rainbowSelected = v; return this; }
        public Builder scanlineAlpha(int a) { this.scanlineAlpha = a; return this; }
        public Builder ambientGlow(boolean v) { this.ambientGlow = v; return this; }
        public Builder ambientGlowAlpha(int a) { this.ambientGlowAlpha = a; return this; }
        public Builder statusBarLight(Boolean v) { this.statusBarLight = v; return this; }
        public Builder pageTransition(String t) { this.pageTransition = t; return this; }
        public Builder transitionDurationMs(int ms) { this.transitionDurationMs = ms; return this; }
        public Builder splash(String s) { this.splash = s; return this; }
        public Builder splashDurationMs(int ms) { this.splashDurationMs = ms; return this; }
        public Builder motionEnable(boolean v) { this.motionEnable = v; return this; }
        public Builder mainTypeface(Typeface tf) { this.mainTypeface = tf; return this; }

        public Builder bitmap(String key, Bitmap bmp) {
            if (key != null && !key.isEmpty() && bmp != null) {
                this.bitmaps.put(key, bmp);
            }
            return this;
        }

        public SkinPack build() {
            return new SkinPack(this);
        }
    }
}
