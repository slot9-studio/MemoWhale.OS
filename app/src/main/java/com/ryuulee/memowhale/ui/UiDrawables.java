package com.ryuulee.memowhale.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;

import com.ryuulee.memowhale.Providers;
import com.ryuulee.memowhale.R;

/**
 * 纯原生 Android 视觉图元与资源覆盖工厂（对齐《皮肤包规范 v1.1》§5/§7）。
 *
 * 所有 Activity 均通过本工厂与 PixelArt 获取背景/图标/横幅，不再直接引用 R.drawable.* 或硬编码色值；
 * 自动支持 SkinPack 中的 drawable 覆盖图与 style.mode ("pixel" | "flat") 双形态切换。
 */
public final class UiDrawables {

    private UiDrawables() { }

    /** 按皮肤当前配置取颜色透明度（纯 Java 实现，支持 JVM 单测）。 */
    public static int withAlpha(int color, int alpha) {
        return SkinPack.withAlpha(color, alpha);
    }

    // ---- 卡片与容器 ----

    public static Drawable cyberCard(Context ctx, int fillColor, int borderColor,
                                     int cornerColor, int leftAccentColor, int topAccentColor) {
        return cyberCard(ctx, UiTheme.current(), fillColor, borderColor, cornerColor, leftAccentColor, topAccentColor);
    }

    public static Drawable cyberCard(Context ctx, SkinPack sp, int fillColor, int borderColor,
                                     int cornerColor, int leftAccentColor, int topAccentColor) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        return new CyberCardDrawable(ctx, p, fillColor, borderColor, cornerColor,
                leftAccentColor, topAccentColor, p.radiusCard);
    }

    public static Drawable card(Context ctx) {
        return card(ctx, UiTheme.current());
    }

    public static Drawable card(Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (p.isPixelMode()) {
            return PixelArt.pixelCard(ctx, p, p.surface, p.borderStrong(), 0);
        }
        return cyberCard(ctx, p, p.surface, p.border, 0, 0, 0);
    }

    public static Drawable accentLeftCard(Context ctx, int fillColor, int accentColor) {
        return accentLeftCard(ctx, UiTheme.current(), fillColor, accentColor);
    }

    public static Drawable accentLeftCard(Context ctx, SkinPack sp, int fillColor, int accentColor) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (p.isPixelMode()) {
            return PixelArt.pixelCard(ctx, p, fillColor, p.borderStrong(), accentColor);
        }
        return cyberCard(ctx, p, fillColor, p.border, 0, accentColor, 0);
    }

    public static Drawable accentTopCard(Context ctx, int fillColor, int borderColor,
                                         int accentColor, boolean corners) {
        return accentTopCard(ctx, UiTheme.current(), fillColor, borderColor, accentColor, corners);
    }

    public static Drawable accentTopCard(Context ctx, SkinPack sp, int fillColor, int borderColor,
                                         int accentColor, boolean corners) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        return cyberCard(ctx, p, fillColor, borderColor, (corners && p.isPixelMode()) ? accentColor : 0, 0, accentColor);
    }

    public static Drawable readerCard(Context ctx) {
        return readerCard(ctx, UiTheme.current());
    }

    public static Drawable readerCard(Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        return cyberCard(ctx, p, p.reader(), p.border, 0, 0, p.borderStrong());
    }

    // ---- 顶栏 / 底栏 / Tab ----

    public static Drawable topBar(Context ctx) {
        return topBar(ctx, UiTheme.current());
    }

    public static Drawable topBar(Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        Bitmap override = p.getBitmap(SkinPack.RES_BAR_TOP);
        if (override != null) {
            return new CoverBitmapDrawable(override, !p.isPixelMode(), 1);
        }
        if (p.isPixelMode()) {
            return PixelArt.pixelTopBar(ctx, p);
        }
        return new BarLineDrawable(ctx, p.chrome(), true,
                new int[]{ p.accent, p.accentAlt, p.accentPink }, Math.max(1, p.stroke));
    }

    public static Drawable bottomBar(Context ctx) {
        return bottomBar(ctx, UiTheme.current());
    }

    public static Drawable bottomBar(Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        Bitmap override = p.getBitmap(SkinPack.RES_BAR_BOTTOM);
        if (override != null) {
            return new CoverBitmapDrawable(override, !p.isPixelMode(), -1);
        }
        if (p.isPixelMode()) {
            return PixelArt.pixelBottomBar(ctx, p);
        }
        return new BarLineDrawable(ctx, p.chrome(), false,
                new int[]{ p.accent, p.accentAlt, p.accent }, Math.max(1, p.stroke));
    }

    public static Drawable bottomTab(Context ctx, boolean selected) {
        return bottomTab(ctx, UiTheme.current(), selected);
    }

    public static Drawable bottomTab(Context ctx, SkinPack sp, boolean selected) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (!selected) return new GradientDrawable();
        if (p.isPixelMode()) {
            return PixelArt.pixelBottomTabSelected(ctx, p);
        }
        return new SelectedTabDrawable(ctx, p);
    }

    /**
     * 底栏 Tab 图标工厂（对齐规范 §5）：
     * 优先使用皮肤包里的 icon_<tab>_active.png（选中态）或 icon_<tab>.png（未选中/染色选中）；
     * 若未提供则自动回退内置手绘 8-bit 像素图标。
     */
    public static View createTabIconView(Context ctx, String tabKey, String[] fallbackSprite,
                                         boolean active, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        String baseKey = "icon_" + tabKey;
        Bitmap activeBmp = active ? p.getBitmap(baseKey + "_active") : null;
        Bitmap baseBmp = p.getBitmap(baseKey);
        if (activeBmp != null || baseBmp != null) {
            ImageView iv = new ImageView(ctx);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            Bitmap chosen = (activeBmp != null) ? activeBmp : baseBmp;
            BitmapDrawable bd = new BitmapDrawable(ctx.getResources(), chosen);
            bd.setFilterBitmap(!p.isPixelMode());
            bd.setAntiAlias(!p.isPixelMode());
            if (activeBmp == null) {
                bd.setColorFilter(new PorterDuffColorFilter(
                        active ? p.accentAlt : p.textMuted, PorterDuff.Mode.SRC_IN));
            }
            iv.setImageDrawable(bd);
            int sz = UiTheme.dp(ctx, 20);
            iv.setMinimumWidth(sz);
            iv.setMinimumHeight(sz);
            return iv;
        }
        int tint = active ? 0 : p.textMuted;
        return new PixelArt.PixelSpriteView(ctx, fallbackSprite, 2, tint, p);
    }

    /**
     * 6 家 AI 专属横幅贴图工厂（对齐规范 §5 / §7，集中收口全部 R.drawable.gate_* 引用）：
     * 优先使用皮肤包 drawable/banner_<provider>.png，缺图自动回退内置贴图。
     */
    public static Drawable providerBannerDrawable(Context ctx, String providerKey, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        Bitmap override = p.getBitmap(SkinPack.RES_BANNER_PREFIX + providerKey);
        Bitmap bmp = override;
        if (bmp == null) {
            int resId = builtInBannerResId(providerKey);
            if (resId != 0) {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inScaled = false;
                bmp = BitmapFactory.decodeResource(ctx.getResources(), resId, opts);
            }
        }
        if (bmp == null) {
            return neonButton(ctx, p, p.surface, p.surfaceAlt, p.borderStrong(), p.radiusButton);
        }
        BitmapDrawable bd = new BitmapDrawable(ctx.getResources(), bmp);
        bd.setFilterBitmap(!p.isPixelMode());
        bd.setAntiAlias(!p.isPixelMode());
        return bd;
    }

    private static int builtInBannerResId(String key) {
        if (Providers.DEEPSEEK.equals(key)) return R.drawable.gate_deepseek;
        if (Providers.GLM.equals(key))      return R.drawable.gate_glm;
        if (Providers.KIMI.equals(key))     return R.drawable.gate_kimi;
        if (Providers.DOUBAO.equals(key))   return R.drawable.gate_doubao;
        if (Providers.YUANBAO.equals(key))  return R.drawable.gate_yuanbao;
        if (Providers.QWEN.equals(key))     return R.drawable.gate_qwen;
        return 0;
    }

    // ---- DLC #1：圆桌 AI 8 态微像素表情包工厂（支持皮肤包覆写 + 动态按名加载内置 PNG） ----

    public static final String SEAT_IDLE_OPT   = "idle_opt";
    public static final String SEAT_IDLE_A     = "idle_a";
    public static final String SEAT_IDLE_B     = "idle_b";
    public static final String SEAT_IDLE_JUDGE = "idle_judge";
    public static final String SEAT_LISTEN     = "listen";
    public static final String SEAT_THINK      = "think";
    public static final String SEAT_AWAIT      = "await";
    public static final String SEAT_DONE       = "done";

    private static final java.util.Map<String, Bitmap> SEAT_AVATAR_CACHE = new java.util.HashMap<>();
    private static final java.util.Map<String, Bitmap> SEAT_BG_CACHE = new java.util.HashMap<>();
    private static Bitmap STARRED_RAINBOW_BG;

    /** 切换里世界人物接管或一键恢复时清理缓存（不主动 recycle，防止仍在屏上的 View 崩溃）。 */
    public static void clearCharacterCaches() {
        synchronized (SEAT_AVATAR_CACHE) {
            SEAT_AVATAR_CACHE.clear();
        }
        synchronized (SEAT_BG_CACHE) {
            SEAT_BG_CACHE.clear();
        }
    }

    /** 加载圆桌归档备忘用的 32x32 Q 版微像素团子头像（元宝自动复用千问团子，关双线性滤波）。 */
    public static Drawable dangoDrawable(Context ctx, String providerKey, SkinPack sp) {
        if (ctx == null || providerKey == null || providerKey.trim().isEmpty()) return null;
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        String key = providerKey.trim();
        String artKey = Providers.YUANBAO.equals(key) ? Providers.QWEN : key;
        String resName = "dango_" + artKey;
        Bitmap bmp = p.getBitmap(resName);
        if (bmp == null) bmp = loadNoDpiCached(ctx, resName);
        if (bmp == null) return null;
        BitmapDrawable bd = new BitmapDrawable(ctx.getResources(), bmp);
        bd.setFilterBitmap(!p.isPixelMode());
        bd.setAntiAlias(!p.isPixelMode());
        return bd;
    }

    /** 加载面板五终端 OS 桌面 32x32 像素图标（os_icon_<key>.png，找不到自动回退 os_icon_app）。 */
    public static Drawable osDesktopIconDrawable(Context ctx, String iconKey, SkinPack sp) {
        if (ctx == null) return null;
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        String k = (iconKey == null || iconKey.trim().isEmpty()) ? "app" : iconKey.trim();
        Bitmap bmp = p.getBitmap("os_icon_" + k);
        if (bmp == null) bmp = loadNoDpiCached(ctx, "os_icon_" + k);
        if (bmp == null && !"app".equals(k)) bmp = p.getBitmap("os_icon_app");
        if (bmp == null && !"app".equals(k)) bmp = loadNoDpiCached(ctx, "os_icon_app");
        if (bmp == null) return null;
        BitmapDrawable bd = new BitmapDrawable(ctx.getResources(), bmp);
        bd.setFilterBitmap(!p.isPixelMode());
        bd.setAntiAlias(!p.isPixelMode());
        return bd;
    }

    private static Bitmap loadNoDpiCached(Context ctx, String resName) {
        synchronized (SEAT_AVATAR_CACHE) {
            Bitmap bmp = SEAT_AVATAR_CACHE.get(resName);
            if (bmp == null || bmp.isRecycled()) {
                int resId = ctx.getResources().getIdentifier(resName, "drawable", ctx.getPackageName());
                if (resId != 0) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inScaled = false;
                    bmp = BitmapFactory.decodeResource(ctx.getResources(), resId, opts);
                    if (bmp != null) SEAT_AVATAR_CACHE.put(resName, bmp);
                }
            }
            return (bmp != null && !bmp.isRecycled()) ? bmp : null;
        }
    }

    /** 加载 Python 生成的微像素「五彩斑斓的黑」收藏卡底纹（无双线性滤波，保持清晰像素织纹）。 */
    public static Bitmap starredRainbowBgBitmap(Context ctx) {
        if (ctx == null) return null;
        synchronized (SEAT_BG_CACHE) {
            if (STARRED_RAINBOW_BG == null || STARRED_RAINBOW_BG.isRecycled()) {
                int resId = ctx.getResources().getIdentifier("card_starred_rainbow", "drawable", ctx.getPackageName());
                if (resId != 0) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inScaled = false;
                    STARRED_RAINBOW_BG = BitmapFactory.decodeResource(ctx.getResources(), resId, opts);
                }
            }
            return (STARRED_RAINBOW_BG != null && !STARRED_RAINBOW_BG.isRecycled()) ? STARRED_RAINBOW_BG : null;
        }
    }

    /**
     * 加载指定 AI 的高分微像素席位大背景图腾（优先皮肤包 drawable/seat_bg_<provider>.png，
     * 其次内置 res/drawable-nodpi/seat_bg_<provider>.png；元宝无独立官方形象时默认借用千问代班立绘与背景；
     * 暂无高分图时返回 null，由调用方回退内置图腾）。
     */
    public static Bitmap seatBgBitmap(Context ctx, String providerKey, SkinPack sp) {
        if (ctx == null || providerKey == null || providerKey.isEmpty()) return null;
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        String directName = "seat_bg_" + providerKey;
        Bitmap bmp = p.getBitmap(directName);
        if (bmp != null && !bmp.isRecycled()) return bmp;
        String artKey = Providers.YUANBAO.equals(providerKey) ? Providers.QWEN : providerKey;
        String resName = "seat_bg_" + artKey;
        if (!resName.equals(directName)) {
            bmp = p.getBitmap(resName);
            if (bmp != null && !bmp.isRecycled()) return bmp;
        }
        synchronized (SEAT_BG_CACHE) {
            bmp = SEAT_BG_CACHE.get(resName);
            if (bmp == null || bmp.isRecycled()) {
                int resId = ctx.getResources().getIdentifier(resName, "drawable", ctx.getPackageName());
                if (resId != 0) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inScaled = false;
                    bmp = BitmapFactory.decodeResource(ctx.getResources(), resId, opts);
                    if (bmp != null) SEAT_BG_CACHE.put(resName, bmp);
                }
            }
        }
        return (bmp != null && !bmp.isRecycled()) ? bmp : null;
    }

    public static String seatIdleStateFor(int seatIndex) {
        switch (seatIndex) {
            case 0:  return SEAT_IDLE_OPT;
            case 1:  return SEAT_IDLE_A;
            case 2:  return SEAT_IDLE_B;
            default: return SEAT_IDLE_JUDGE;
        }
    }

    /**
     * 加载指定 AI 在指定状态下的微像素表情贴图（优先皮肤包 drawable/seat_<provider>_<state>.png，
     * 其次内置 res/drawable-nodpi/seat_<provider>_<state>.png；元宝无独立官方形象时默认借用千问代班立绘；
     * 暂无该家表情包时返回 null，由调用方回退雷达圆盘）。
     */
    public static Drawable seatAvatarDrawable(Context ctx, String providerKey, String stateKey, SkinPack sp) {
        if (ctx == null || providerKey == null || providerKey.isEmpty()
                || stateKey == null || stateKey.isEmpty()) {
            return null;
        }
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        String directName = "seat_" + providerKey + "_" + stateKey;
        Bitmap bmp = p.getBitmap(directName);
        String artKey = Providers.YUANBAO.equals(providerKey) ? Providers.QWEN : providerKey;
        String resName = "seat_" + artKey + "_" + stateKey;
        if (bmp == null && !resName.equals(directName)) {
            bmp = p.getBitmap(resName);
        }
        if (bmp == null) {
            synchronized (SEAT_AVATAR_CACHE) {
                bmp = SEAT_AVATAR_CACHE.get(resName);
                if (bmp == null || bmp.isRecycled()) {
                    int resId = ctx.getResources().getIdentifier(resName, "drawable", ctx.getPackageName());
                    if (resId != 0) {
                        BitmapFactory.Options opts = new BitmapFactory.Options();
                        opts.inScaled = false;
                        bmp = BitmapFactory.decodeResource(ctx.getResources(), resId, opts);
                        if (bmp != null) SEAT_AVATAR_CACHE.put(resName, bmp);
                    }
                }
            }
        }
        if (bmp == null || bmp.isRecycled()) return null;
        BitmapDrawable bd = new BitmapDrawable(ctx.getResources(), bmp);
        bd.setFilterBitmap(!p.isPixelMode());
        bd.setAntiAlias(!p.isPixelMode());
        return bd;
    }

    // ---- 按钮 / 输入框 / 标签 / Spinner / 进度条 ----

    public static Drawable neonButton(Context ctx, int fillColor, int pressedColor, int strokeColor) {
        SkinPack p = UiTheme.current();
        return neonButton(ctx, p, fillColor, pressedColor, strokeColor, p.radiusButton);
    }

    public static Drawable neonButton(Context ctx, SkinPack sp, int fillColor, int pressedColor,
                                      int strokeColor, int radiusDp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        float r = UiTheme.dpf(ctx, radiusDp);
        int sw = Math.max(1, UiTheme.dp(ctx, Math.max(1, p.stroke)));

        GradientDrawable normal = new GradientDrawable();
        normal.setColor(fillColor);
        normal.setCornerRadius(r);
        normal.setStroke(sw, strokeColor);

        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(pressedColor);
        pressed.setCornerRadius(r);
        pressed.setStroke(Math.max(sw + 1, UiTheme.dp(ctx, Math.max(2, p.stroke + 1))), strokeColor);

        GradientDrawable disabled = new GradientDrawable();
        disabled.setColor(p.disabledFill());
        disabled.setCornerRadius(r);
        disabled.setStroke(sw, p.border);

        StateListDrawable st = new StateListDrawable();
        st.addState(new int[]{ -android.R.attr.state_enabled }, disabled);
        st.addState(new int[]{ android.R.attr.state_pressed }, pressed);
        st.addState(new int[]{ }, normal);
        return st;
    }

    public static Drawable ghostButton(Context ctx, int strokeColor) {
        return ghostButton(ctx, UiTheme.current(), strokeColor);
    }

    public static Drawable ghostButton(Context ctx, SkinPack sp, int strokeColor) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        return neonButton(ctx, p, 0x00000000, p.softTint(p.accent), strokeColor, p.radiusButton);
    }

    public static Drawable inputField(Context ctx, int focusStrokeColor) {
        return inputField(ctx, UiTheme.current(), focusStrokeColor);
    }

    public static Drawable inputField(Context ctx, SkinPack sp, int focusStrokeColor) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (p.isPixelMode()) {
            return PixelArt.pixelInput(ctx, p, focusStrokeColor);
        }
        float r = UiTheme.dpf(ctx, p.radiusButton);
        int sw = Math.max(1, UiTheme.dp(ctx, Math.max(1, p.stroke)));
        int swFocus = Math.max(2, UiTheme.dp(ctx, Math.max(2, p.stroke + 1)));

        GradientDrawable disabled = new GradientDrawable();
        disabled.setColor(p.disabledFill());
        disabled.setCornerRadius(r);
        disabled.setStroke(sw, p.divider);

        GradientDrawable focused = new GradientDrawable();
        focused.setColor(p.inset());
        focused.setCornerRadius(r);
        focused.setStroke(swFocus, focusStrokeColor);

        GradientDrawable normal = new GradientDrawable();
        normal.setColor(p.inset());
        normal.setCornerRadius(r);
        normal.setStroke(sw, p.borderInput());

        StateListDrawable st = new StateListDrawable();
        st.addState(new int[]{ -android.R.attr.state_enabled }, disabled);
        st.addState(new int[]{ android.R.attr.state_focused }, focused);
        st.addState(new int[]{ }, normal);
        return st;
    }

    public static Drawable pill(Context ctx, int fillColor, int strokeColor) {
        return pill(ctx, UiTheme.current(), fillColor, strokeColor);
    }

    public static Drawable pill(Context ctx, SkinPack sp, int fillColor, int strokeColor) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (p.isPixelMode()) {
            return PixelArt.pixelTag(ctx, p, fillColor, strokeColor);
        }
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(UiTheme.dpf(ctx, Math.min(p.radiusButton, 12)));
        gd.setStroke(Math.max(1, UiTheme.dp(ctx, Math.max(1, p.stroke))), strokeColor);
        return gd;
    }

    public static Drawable spinnerBox(Context ctx, int accentColor) {
        return spinnerBox(ctx, UiTheme.current(), accentColor);
    }

    public static Drawable spinnerBox(Context ctx, SkinPack sp, int accentColor) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (p.isPixelMode()) {
            return PixelArt.pixelSpinnerBox(ctx, p, accentColor);
        }
        return new SpinnerBoxDrawable(ctx, p, accentColor);
    }

    public static Drawable tableFrame(Context ctx) {
        return tableFrame(ctx, UiTheme.current());
    }

    public static Drawable tableFrame(Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(p.inset());
        gd.setCornerRadius(UiTheme.dpf(ctx, p.isPixelMode() ? 0 : Math.min(p.radiusButton, 8)));
        gd.setStroke(Math.max(1, UiTheme.dp(ctx, Math.max(1, p.stroke))), p.borderStrong());
        return gd;
    }

    public static Drawable arcadeProgress(Context ctx) {
        return arcadeProgress(ctx, UiTheme.current());
    }

    public static Drawable arcadeProgress(Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (p.isPixelMode()) {
            return PixelArt.pixelProgressDrawable(ctx, p);
        }
        float r = UiTheme.dpf(ctx, Math.min(p.radiusButton, 8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.inset());
        bg.setCornerRadius(r);
        bg.setStroke(Math.max(1, UiTheme.dp(ctx, Math.max(1, p.stroke))), p.borderStrong());

        GradientDrawable fill = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{ p.accent, p.accentAlt, p.ok });
        fill.setCornerRadius(r);
        ClipDrawable progress = new ClipDrawable(fill, Gravity.START, ClipDrawable.HORIZONTAL);

        LayerDrawable ld = new LayerDrawable(new Drawable[]{ bg, progress });
        ld.setId(0, android.R.id.background);
        ld.setId(1, android.R.id.progress);
        return ld;
    }

    // ---------- 内部轻量 Drawable ----------

    private static final class CoverBitmapDrawable extends Drawable {
        private final Bitmap bmp;
        private final Paint paint = new Paint();
        private final int vAlign; // -1=top, 0=center, 1=bottom
        private final Rect src = new Rect();

        CoverBitmapDrawable(Bitmap bmp, boolean smooth, int vAlign) {
            this.bmp = bmp;
            this.vAlign = vAlign;
            paint.setAntiAlias(smooth);
            paint.setFilterBitmap(smooth);
        }

        @Override public void draw(Canvas c) {
            if (bmp == null || bmp.isRecycled()) return;
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            int bw = bmp.getWidth(), bh = bmp.getHeight();
            if (bw <= 0 || bh <= 0) return;
            float scale = Math.max((float) b.width() / bw, (float) b.height() / bh);
            int cw = Math.max(1, Math.min(bw, Math.round(b.width() / scale)));
            int ch = Math.max(1, Math.min(bh, Math.round(b.height() / scale)));
            int sx = Math.max(0, (bw - cw) / 2);
            int sy = (vAlign < 0) ? 0 : (vAlign > 0 ? Math.max(0, bh - ch) : Math.max(0, (bh - ch) / 2));
            src.set(sx, sy, Math.min(bw, sx + cw), Math.min(bh, sy + ch));
            c.drawBitmap(bmp, src, b, paint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class CyberCardDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cornerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bgBmpPaint = new Paint();
        private final Bitmap cardBg;
        private final RectF rect = new RectF();
        private final Path clipPath = new Path();
        private final float radius;
        private final float strokeW;
        private final float cornerLen;
        private final float accentThick;
        private final int cornerColor;
        private final int leftAccent;
        private final int topAccent;

        CyberCardDrawable(Context ctx, SkinPack p, int fillColor, int borderColor, int cornerColor,
                          int leftAccent, int topAccent, int radiusDp) {
            this.radius = UiTheme.dpf(ctx, radiusDp);
            this.strokeW = Math.max(1f, UiTheme.dpf(ctx, Math.max(1, p.stroke)));
            this.cornerLen = UiTheme.dpf(ctx, 6.5f);
            this.accentThick = UiTheme.dpf(ctx, 2.5f);
            this.cornerColor = cornerColor;
            this.leftAccent = leftAccent;
            this.topAccent = topAccent;
            this.cardBg = p.getBitmap(SkinPack.RES_CARD_BG);
            bgBmpPaint.setAntiAlias(!p.isPixelMode());
            bgBmpPaint.setFilterBitmap(!p.isPixelMode());

            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(fillColor);

            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(strokeW);
            borderPaint.setColor(borderColor);

            cornerPaint.setStyle(Paint.Style.STROKE);
            cornerPaint.setStrokeWidth(Math.max(1.5f, UiTheme.dpf(ctx, 1.5f)));
            cornerPaint.setStrokeCap(Paint.Cap.SQUARE);
            cornerPaint.setColor(cornerColor);

            accentPaint.setStyle(Paint.Style.FILL);
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            float half = strokeW * 0.5f;
            rect.set(b.left + half, b.top + half, b.right - half, b.bottom - half);

            c.drawRoundRect(rect, radius, radius, fillPaint);
            if (cardBg != null && !cardBg.isRecycled()) {
                int sc = c.save();
                clipPath.reset();
                clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW);
                c.clipPath(clipPath);
                c.drawBitmap(cardBg, null, b, bgBmpPaint);
                c.restoreToCount(sc);
            }
            c.drawRoundRect(rect, radius, radius, borderPaint);

            if (topAccent != 0) {
                accentPaint.setColor(topAccent);
                float inset = Math.max(radius * 0.6f, strokeW);
                c.drawRect(rect.left + inset, rect.top, rect.right - inset, rect.top + accentThick, accentPaint);
            }
            if (leftAccent != 0) {
                accentPaint.setColor(leftAccent);
                float inset = Math.max(radius * 0.6f, strokeW);
                c.drawRect(rect.left, rect.top + inset, rect.left + accentThick, rect.bottom - inset, accentPaint);
            }
            if (cornerColor != 0 && b.width() > cornerLen * 4 && b.height() > cornerLen * 3) {
                float pad = strokeW + 1f;
                float l = b.left + pad, t = b.top + pad, r = b.right - pad, bt = b.bottom - pad;
                c.drawLine(l, t, l + cornerLen, t, cornerPaint);
                c.drawLine(l, t, l, t + cornerLen, cornerPaint);
                c.drawLine(r - cornerLen, bt, r, bt, cornerPaint);
                c.drawLine(r, bt - cornerLen, r, bt, cornerPaint);
            }
        }

        @Override public void setAlpha(int alpha) { fillPaint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { fillPaint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class BarLineDrawable extends Drawable {
        private final Paint bgPaint = new Paint();
        private final Paint linePaint = new Paint();
        private final boolean bottomLine;
        private final int[] gradColors;
        private final float lineH;
        private int lastW = -1;

        BarLineDrawable(Context ctx, int bgColor, boolean bottomLine, int[] gradColors, float lineDp) {
            this.bgPaint.setColor(bgColor);
            this.bottomLine = bottomLine;
            this.gradColors = gradColors;
            this.lineH = Math.max(1.5f, UiTheme.dpf(ctx, lineDp));
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            c.drawRect(b, bgPaint);
            if (lastW != b.width()) {
                lastW = b.width();
                linePaint.setShader(new LinearGradient(b.left, 0, b.right, 0,
                        gradColors, null, Shader.TileMode.CLAMP));
            }
            if (bottomLine) {
                c.drawRect(b.left, b.bottom - lineH, b.right, b.bottom, linePaint);
            } else {
                c.drawRect(b.left, b.top, b.right, b.top + lineH, linePaint);
            }
        }

        @Override public void setAlpha(int alpha) { bgPaint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { bgPaint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    private static final class SelectedTabDrawable extends Drawable {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float padX, barH, r, insetX, insetY;

        SelectedTabDrawable(Context ctx, SkinPack p) {
            bgPaint.setColor(p.softTint(p.accent));
            barPaint.setColor(p.accentAlt);
            padX = UiTheme.dpf(ctx, 12f);
            barH = UiTheme.dpf(ctx, 2.5f);
            r = UiTheme.dpf(ctx, Math.min(p.radiusButton, 10));
            insetX = UiTheme.dpf(ctx, 4f);
            insetY = UiTheme.dpf(ctx, 2f);
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            RectF box = new RectF(b.left + insetX, b.top + insetY, b.right - insetX, b.bottom - insetY);
            c.drawRoundRect(box, r, r, bgPaint);
            c.drawRoundRect(new RectF(b.left + padX, b.top + 1f, b.right - padX, b.top + 1f + barH),
                    barH, barH, barPaint);
        }

        @Override public void setAlpha(int alpha) { bgPaint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { bgPaint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class SpinnerBoxDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path arrow = new android.graphics.Path();
        private final RectF rect = new RectF();
        private final float radius, strokeW, arrowSize, arrowPadRight;

        SpinnerBoxDrawable(Context ctx, SkinPack p, int accentColor) {
            radius = UiTheme.dpf(ctx, p.radiusButton);
            strokeW = Math.max(1f, UiTheme.dpf(ctx, Math.max(1, p.stroke)));
            arrowSize = UiTheme.dpf(ctx, 4.5f);
            arrowPadRight = UiTheme.dpf(ctx, 12f);

            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(p.inset());

            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(strokeW);
            strokePaint.setColor(withAlpha(accentColor, 170));

            arrowPaint.setStyle(Paint.Style.FILL);
            arrowPaint.setColor(accentColor);
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            float half = strokeW * 0.5f;
            rect.set(b.left + half, b.top + half, b.right - half, b.bottom - half);
            c.drawRoundRect(rect, radius, radius, fillPaint);
            c.drawRoundRect(rect, radius, radius, strokePaint);

            float cx = b.right - arrowPadRight;
            float cy = b.exactCenterY();
            arrow.reset();
            arrow.moveTo(cx - arrowSize, cy - arrowSize * 0.45f);
            arrow.lineTo(cx + arrowSize, cy - arrowSize * 0.45f);
            arrow.lineTo(cx, cy + arrowSize * 0.7f);
            arrow.close();
            c.drawPath(arrow, arrowPaint);
        }

        @Override public void setAlpha(int alpha) { fillPaint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { fillPaint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
