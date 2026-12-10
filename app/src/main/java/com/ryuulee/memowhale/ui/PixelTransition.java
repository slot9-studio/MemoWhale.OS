package com.ryuulee.memowhale.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * 皮肤驱动的极速 Tab 切换转场引擎（对齐《皮肤包规范 v1.1》§4.5 motion）。
 *
 * - motion.enable=false 或 pageTransition="none" → 立即硬切（零截图、零叠加层，适配低端机与晕动用户）；
 * - "dissolve" → 自主 VSync 极速 8-bit 赛博像素溶解 + 皮肤强调色火花与双色扫描光刀；
 * - "fade"     → 自主 VSync 极速淡出；
 * - "slide"    → 自主 VSync 极速横滑揭幕。
 * 全程非阻塞、不抢焦点、不拦截触摸，免疫系统 animator_duration_scale=0。
 */
public final class PixelTransition {

    public static final String EXTRA_DISSOLVE = "mw_pixel_dissolve";
    private static final long MAX_STALE_MS = 1800L;

    private static Bitmap pendingSnap;
    private static long pendingAt;
    private static String pendingMode = SkinPack.TRANS_DISSOLVE;
    private static long pendingDurationMs = 235L;
    private static boolean splashPlayed = false;

    private PixelTransition() { }

    /**
     * 冷启动可插拔开屏动画（仅进程首次进入主页时播一次，切 Tab 回主页不重复播放）。
     * - motion.splash="pixel_burst"（默认）：全屏随机彩色 8-bit 像素方块瞬间迸发铺满后迅速溶解揭幕；
     * - motion.splash="fade"：皮肤底色极速淡出；
     * - motion.splash="none" 或 motion.enable=false：直接取消跳过。
     */
    public static void playSplashIfNeeded(final Activity act) {
        if (act == null || splashPlayed) return;
        splashPlayed = true;
        Intent it = act.getIntent();
        if (it != null && it.getBooleanExtra(EXTRA_DISSOLVE, false)) return;

        SkinPack sp = UiTheme.current();
        String mode = sp.effectiveSplash();
        long dur = sp.splashDurationMs;
        if (SkinPack.SPLASH_NONE.equals(mode) || dur <= 0) return;

        ViewGroup content = act.findViewById(android.R.id.content);
        if (content == null) return;

        final SplashOverlay overlay = new SplashOverlay(act, sp, mode, dur);
        overlay.setClickable(false);
        overlay.setFocusable(false);
        overlay.setFocusableInTouchMode(false);
        content.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        overlay.bringToFront();
    }

    /** 供测试或预览重置冷启动开屏标记。 */
    public static void resetSplashForTest() {
        splashPlayed = false;
    }

    /** 从当前 Tab 按皮肤 motion 配置切换到目标 Tab。 */
    public static void switchTab(Activity from, Class<?> target, boolean finishCurrent) {
        // 2026-11-29（C3 省电模式）：开了就直接切，跳过转场动画
        if (com.ryuulee.memowhale.Settings.reduceMotion(from)) {
            android.content.Intent i = new android.content.Intent(from, target);
            from.startActivity(i);
            if (finishCurrent) from.finish();
            return;
        }
        if (from == null || target == null) return;
        if (target.isInstance(from)) return;

        SkinPack sp = UiTheme.current();
        String mode = sp.effectiveTransition();
        int dur = sp.transitionDurationMs;
        boolean animate = !SkinPack.TRANS_NONE.equals(mode) && dur > 0;

        if (animate) {
            pendingMode = mode;
            pendingDurationMs = dur;
            captureFastSnap(from, SkinPack.TRANS_DISSOLVE.equals(mode));
        } else {
            clearPending();
        }

        Intent i = new Intent(from, target);
        if (animate) {
            i.putExtra(EXTRA_DISSOLVE, true);
        }
        from.startActivity(i);
        from.overridePendingTransition(0, 0);
        if (finishCurrent) {
            from.finish();
            from.overridePendingTransition(0, 0);
        }
    }

    /** 在目标 Activity 的 onCreate(setContentView 之后) 调用。 */
    public static void playIfNeeded(final Activity act) {
        if (act == null) return;
        Intent it = act.getIntent();
        if (it == null || !it.getBooleanExtra(EXTRA_DISSOLVE, false)) return;
        it.removeExtra(EXTRA_DISSOLVE);

        SkinPack sp = UiTheme.current();
        String mode = pendingMode;
        long dur = pendingDurationMs;
        if (!sp.motionEnable || SkinPack.TRANS_NONE.equals(sp.effectiveTransition()) || dur <= 0) {
            clearPending();
            return;
        }

        final Bitmap snap = pendingSnap;
        long age = System.currentTimeMillis() - pendingAt;
        pendingSnap = null;
        if (snap == null || snap.isRecycled() || age > MAX_STALE_MS) {
            if (snap != null && !snap.isRecycled()) snap.recycle();
            return;
        }

        ViewGroup content = act.findViewById(android.R.id.content);
        if (content == null) {
            snap.recycle();
            return;
        }

        final TransitionOverlay overlay = new TransitionOverlay(act, snap, sp, mode, dur);
        overlay.setClickable(false);
        overlay.setFocusable(false);
        overlay.setFocusableInTouchMode(false);
        content.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        overlay.bringToFront();
    }

    private static void clearPending() {
        if (pendingSnap != null && !pendingSnap.isRecycled()) {
            pendingSnap.recycle();
        }
        pendingSnap = null;
    }

    private static void captureFastSnap(Activity act, boolean lowResPixel) {
        try {
            clearPending();
            View content = act.findViewById(android.R.id.content);
            if (content == null || content.getWidth() <= 0 || content.getHeight() <= 0) return;
            int w = content.getWidth();
            int h = content.getHeight();
            int div = lowResPixel ? 16 : 4;
            int sw = Math.max(20, Math.min(lowResPixel ? 72 : 270, w / div));
            int sh = Math.max(36, Math.min(lowResPixel ? 160 : 600, h / div));
            Bitmap bmp = Bitmap.createBitmap(sw, sh, Bitmap.Config.RGB_565);
            Canvas c = new Canvas(bmp);
            c.scale(sw / (float) w, sh / (float) h);
            content.draw(c);
            pendingSnap = bmp;
            pendingAt = System.currentTimeMillis();
        } catch (Throwable ignored) {
            pendingSnap = null;
        }
    }

    private static final class TransitionOverlay extends View {
        private static final int COLS = 16;
        private static final int ROWS = 34;

        private Bitmap snap;
        private final SkinPack skin;
        private final String mode;
        private final long durationMs;
        private final float[] thresholds = new float[COLS * ROWS];
        private final int[] sparkColors = new int[COLS * ROWS];
        private final Paint bmpPaint = new Paint();
        private final Paint fxPaint = new Paint();
        private final Rect srcR = new Rect();
        private final Rect dstR = new Rect();
        private float progress = 0f;
        private long startMs = -1L;
        private boolean finished = false;

        private final Runnable frameLoop = new Runnable() {
            @Override public void run() {
                if (finished) return;
                long now = SystemClock.uptimeMillis();
                if (startMs < 0L) {
                    startMs = now;
                    progress = 0.04f;
                    invalidate();
                    postOnAnimation(this);
                    return;
                }
                long elapsed = now - startMs;
                if (elapsed >= durationMs) {
                    finishSelf();
                    return;
                }
                progress = Math.min(1f, elapsed / (float) durationMs);
                invalidate();
                postOnAnimation(this);
            }
        };

        TransitionOverlay(Context ctx, Bitmap snap, SkinPack skin, String mode, long durationMs) {
            super(ctx);
            this.snap = snap;
            this.skin = skin;
            this.mode = mode;
            this.durationMs = Math.max(32L, durationMs);
            boolean pixel = SkinPack.TRANS_DISSOLVE.equals(mode);
            bmpPaint.setAntiAlias(!pixel);
            bmpPaint.setFilterBitmap(!pixel);
            fxPaint.setAntiAlias(false);
            fxPaint.setStyle(Paint.Style.FILL);

            // 柔和暗调赛博色板（避免高饱和强闪烁刺眼）
            int[] palette = {
                    SkinPack.blend(skin.surface, skin.accentAlt, 0.35f),
                    SkinPack.blend(skin.surface, skin.accent, 0.40f),
                    SkinPack.blend(skin.surfaceAlt, skin.accentPink, 0.28f),
                    SkinPack.blend(skin.surface, skin.ok, 0.28f)
            };
            int seed = (int) (System.nanoTime() & 0x7fffffff);
            for (int r = 0; r < ROWS; r++) {
                float wave = (r / (float) ROWS) * 0.16f;
                for (int c = 0; c < COLS; c++) {
                    seed = (seed * 1103515245 + 12345) & 0x7fffffff;
                    float rnd = ((seed >> 8) & 0xFFFF) / 65535.0f;
                    thresholds[r * COLS + c] = 0.04f + (rnd * 0.50f + wave);
                    sparkColors[r * COLS + c] = palette[(seed >> 4) & 3];
                }
            }
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (!finished) {
                startMs = -1L;
                postOnAnimation(frameLoop);
            }
        }

        @Override protected void onDetachedFromWindow() {
            removeCallbacks(frameLoop);
            release();
            super.onDetachedFromWindow();
        }

        private void finishSelf() {
            if (finished) return;
            finished = true;
            removeCallbacks(frameLoop);
            try {
                if (getParent() instanceof ViewGroup) {
                    ((ViewGroup) getParent()).removeView(this);
                }
            } catch (Throwable ignored) { }
            release();
        }

        private void release() {
            if (snap != null && !snap.isRecycled()) snap.recycle();
            snap = null;
        }

        @Override protected void onDraw(Canvas canvas) {
            if (snap == null || snap.isRecycled() || finished) return;
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;

            if (SkinPack.TRANS_FADE.equals(mode)) {
                bmpPaint.setAlpha(Math.max(0, Math.min(255, Math.round(255 * (1f - progress)))));
                dstR.set(0, 0, w, h);
                canvas.drawBitmap(snap, null, dstR, bmpPaint);
                return;
            }
            if (SkinPack.TRANS_SLIDE.equals(mode)) {
                int offX = Math.round(-w * progress);
                bmpPaint.setAlpha(Math.max(40, Math.round(255 * (1f - progress * 0.4f))));
                dstR.set(offX, 0, offX + w, h);
                canvas.drawBitmap(snap, null, dstR, bmpPaint);
                return;
            }

            // 默认：极速轻柔微像素溶解（去白闪、去剧烈抖动、ease-out 零粘滞）
            float eased = 1f - (1f - progress) * (1f - progress);
            int bw = snap.getWidth(), bh = snap.getHeight();
            float cellW = w / (float) COLS;
            float cellH = h / (float) ROWS;
            float srcCellW = bw / (float) COLS;
            float srcCellH = bh / (float) ROWS;

            final float sparkBand = 0.11f;
            for (int r = 0; r < ROWS; r++) {
                int dy0 = Math.round(r * cellH);
                int dy1 = Math.round((r + 1) * cellH);
                int sy0 = Math.min(bh - 1, Math.round(r * srcCellH));
                int sy1 = Math.max(sy0 + 1, Math.min(bh, Math.round((r + 1) * srcCellH)));

                for (int c = 0; c < COLS; c++) {
                    int idx = r * COLS + c;
                    float th = thresholds[idx];
                    if (eased >= th + sparkBand) continue;
                    int dx0 = Math.round(c * cellW);
                    int dx1 = Math.round((c + 1) * cellW);

                    if (eased < th) {
                        int sx0 = Math.min(bw - 1, Math.round(c * srcCellW));
                        int sx1 = Math.max(sx0 + 1, Math.min(bw, Math.round((c + 1) * srcCellW)));
                        srcR.set(sx0, sy0, sx1, sy1);
                        dstR.set(dx0, dy0, dx1, dy1);
                        canvas.drawBitmap(snap, srcR, dstR, bmpPaint);
                    } else {
                        float local = (eased - th) / sparkBand;
                        int inset = Math.round(cellW * 0.30f * local);
                        int alpha = Math.max(18, Math.round(115 * (1f - local)));
                        fxPaint.setColor(SkinPack.withAlpha(sparkColors[idx], alpha));
                        canvas.drawRect(dx0 + inset, dy0 + inset, dx1 - inset, dy1 - inset, fxPaint);
                    }
                }
            }

            // 克制的细微青色扫描微光
            if (eased > 0.05f && eased < 0.88f) {
                int scanY = Math.round(eased * h);
                int thk = Math.max(2, UiTheme.dp(getContext(), 1));
                fxPaint.setColor(SkinPack.withAlpha(skin.accentAlt, 0x55));
                canvas.drawRect(0, scanY, w, scanY + thk, fxPaint);
            }
        }
    }

    /**
     * 可插拔彩色像素方块开屏覆盖层（自主 VSync 时钟，非阻塞、不抢焦点、播完自毁）。
     */
    private static final class SplashOverlay extends View {
        private static final int COLS = 15;
        private static final int ROWS = 32;

        private final SkinPack skin;
        private final String mode;
        private final long durationMs;
        private final float[] appearAt = new float[COLS * ROWS];
        private final float[] vanishAt = new float[COLS * ROWS];
        private final int[] cellColors = new int[COLS * ROWS];
        private final boolean[] hasCoreFlash = new boolean[COLS * ROWS];
        private final Paint paint = new Paint();
        private float progress = 0f;
        private long startMs = -1L;
        private boolean finished = false;

        private final Runnable frameLoop = new Runnable() {
            @Override public void run() {
                if (finished) return;
                long now = SystemClock.uptimeMillis();
                if (startMs < 0L) {
                    startMs = now;
                    progress = 0.02f;
                    invalidate();
                    postOnAnimation(this);
                    return;
                }
                long elapsed = now - startMs;
                if (elapsed >= durationMs) {
                    finishSelf();
                    return;
                }
                progress = Math.min(1f, elapsed / (float) durationMs);
                invalidate();
                postOnAnimation(this);
            }
        };

        SplashOverlay(Context ctx, SkinPack skin, String mode, long durationMs) {
            super(ctx);
            this.skin = skin;
            this.mode = mode;
            this.durationMs = Math.max(60L, durationMs);
            paint.setAntiAlias(false);
            paint.setStyle(Paint.Style.FILL);

            int[] vivid = {
                    SkinPack.blend(skin.surface, skin.accent, 0.45f),
                    SkinPack.blend(skin.surface, skin.accentAlt, 0.42f),
                    SkinPack.blend(skin.surface, skin.accentPink, 0.36f),
                    SkinPack.blend(skin.surface, skin.ok, 0.36f),
                    SkinPack.blend(skin.surfaceAlt, skin.accent, 0.30f),
                    SkinPack.blend(skin.page, skin.accentAlt, 0.22f)
            };
            int seed = (int) (System.nanoTime() & 0x7fffffff);
            for (int r = 0; r < ROWS; r++) {
                float rowBias = (r / (float) ROWS) * 0.16f;
                for (int c = 0; c < COLS; c++) {
                    int idx = r * COLS + c;
                    seed = (seed * 1103515245 + 12345) & 0x7fffffff;
                    float r1 = ((seed >> 8) & 0xFFFF) / 65535.0f;
                    seed = (seed * 1103515245 + 12345) & 0x7fffffff;
                    float r2 = ((seed >> 8) & 0xFFFF) / 65535.0f;

                    // 前 22% 随机极速迸发铺满，26%..96% 随机分批溶解散开
                    appearAt[idx] = r1 * 0.20f;
                    vanishAt[idx] = 0.28f + r2 * 0.52f + rowBias;
                    cellColors[idx] = vivid[(seed >> 4) % vivid.length];
                    hasCoreFlash[idx] = ((seed >> 12) & 3) == 0;
                }
            }
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (!finished) {
                startMs = -1L;
                postOnAnimation(frameLoop);
            }
        }

        @Override protected void onDetachedFromWindow() {
            removeCallbacks(frameLoop);
            finished = true;
            super.onDetachedFromWindow();
        }

        private void finishSelf() {
            if (finished) return;
            finished = true;
            removeCallbacks(frameLoop);
            try {
                if (getParent() instanceof ViewGroup) {
                    ((ViewGroup) getParent()).removeView(this);
                }
            } catch (Throwable ignored) { }
        }

        @Override protected void onDraw(Canvas canvas) {
            if (finished) return;
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;

            if (SkinPack.SPLASH_FADE.equals(mode)) {
                int a = Math.max(0, Math.min(255, Math.round(255 * (1f - progress))));
                paint.setColor(SkinPack.withAlpha(skin.page, a));
                canvas.drawRect(0, 0, w, h, paint);
                return;
            }

            // 背景暗幕在前 40% 托底，随后迅速退场露出真实主页
            if (progress < 0.45f) {
                float bgAlphaRatio = progress < 0.22f ? 1f : (1f - (progress - 0.22f) / 0.23f);
                paint.setColor(SkinPack.withAlpha(skin.page, Math.round(245 * bgAlphaRatio)));
                canvas.drawRect(0, 0, w, h, paint);
            }

            float cellW = w / (float) COLS;
            float cellH = h / (float) ROWS;
            int glitchShift = (progress > 0.12f && progress < 0.72f) ? Math.round(cellW * 0.35f) : 0;
            int gRowA = ((int) (progress * ROWS * 1.8f)) % ROWS;
            int gRowB = (gRowA + 13) % ROWS;

            final float fadeBand = 0.16f;
            for (int r = 0; r < ROWS; r++) {
                int y0 = Math.round(r * cellH);
                int y1 = Math.round((r + 1) * cellH);
                int rowOff = (r == gRowA) ? glitchShift : ((r == gRowB) ? -glitchShift : 0);

                for (int c = 0; c < COLS; c++) {
                    int idx = r * COLS + c;
                    if (progress < appearAt[idx]) continue;
                    float vAt = vanishAt[idx];
                    if (progress >= vAt + fadeBand) continue;

                    int x0 = Math.round(c * cellW) + rowOff;
                    int x1 = Math.round((c + 1) * cellW) + rowOff;

                    if (progress < vAt) {
                        // 柔和暗调像素块（去刺眼白闪）
                        int pad = Math.max(1, Math.round(cellW * 0.05f));
                        paint.setColor(SkinPack.withAlpha(cellColors[idx], 0xD4));
                        canvas.drawRect(x0 + pad, y0 + pad, x1 - pad, y1 - pad, paint);
                    } else {
                        // 溶解缩小淡出
                        float local = (progress - vAt) / fadeBand;
                        int inset = Math.round(cellW * 0.36f * local);
                        int a = Math.max(16, Math.round(180 * (1f - local)));
                        paint.setColor(SkinPack.withAlpha(cellColors[idx], a));
                        canvas.drawRect(x0 + inset, y0 + inset, x1 - inset, y1 - inset, paint);
                    }
                }
            }

            // 柔和青色扫描微光掠过
            if (progress > 0.12f && progress < 0.90f) {
                int scanY = Math.round(((progress - 0.12f) / 0.78f) * h);
                int thk = Math.max(2, UiTheme.dp(getContext(), 1));
                paint.setColor(SkinPack.withAlpha(skin.accentAlt, 0x66));
                canvas.drawRect(0, scanY, w, scanY + thk, paint);
            }
        }
    }
}
