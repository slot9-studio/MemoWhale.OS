package com.ryuulee.memowhale;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

/**
 * 圆桌座位视觉槽位：
 * - DLC #1：若当前席位 AI 已配置 8 态微像素表情包（或皮肤包覆写），显示对应状态角色表情 + 阵营微像素底座光环；
 * - 尚无表情包或列表缩略模式（start=-1）时，优雅回退四瓣全息圆环。全面遵循 SkinPack 色板。
 */
public class SectorView extends View {
    private final int start;
    private final int color;
    private final SkinPack skin;
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pxPaint = new Paint();
    private final RectF rect = new RectF();
    private final RectF innerRect = new RectF();
    private final Path diamond = new Path();

    private static final long JELLY_SWITCH_MS = 440L;
    private static final long JELLY_POKE_MS = 340L;
    private static final float JELLY_SWAP_AT = 0.22f;

    private String avatarProvider = "";
    private String avatarState = "";
    private Drawable avatarDrawable;
    private Drawable prevAvatarDrawable;
    private long jellyStartMs = 0L;
    private long jellyDurationMs = JELLY_SWITCH_MS;
    private boolean jellyIsSwitch = false;

    public SectorView(Context c, int startAngle, int color) {
        this(c, startAngle, color, UiTheme.current());
    }

    public SectorView(Context c, int startAngle, int color, SkinPack skin) {
        super(c);
        this.start = startAngle;
        this.color = color;
        this.skin = (skin != null) ? skin : UiTheme.current();

        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeCap(Paint.Cap.BUTT);

        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.BUTT);

        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeCap(Paint.Cap.BUTT);
        trackPaint.setColor(this.skin.border);

        corePaint.setStyle(Paint.Style.FILL);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setColor(this.skin.borderStrong());
        pxPaint.setStyle(Paint.Style.FILL);

        if (startAngle >= 0) {
            setOnClickListener(v -> triggerJellyBounce());
        }
    }

    /** 轻戳一下也能触发一次 Q 弹果冻小跳（不切换状态，纯可爱互动）。 */
    public void triggerJellyBounce() {
        if (avatarDrawable == null) return;
        prevAvatarDrawable = null;
        jellyIsSwitch = false;
        jellyDurationMs = JELLY_POKE_MS;
        jellyStartMs = SystemClock.uptimeMillis();
        postInvalidateOnAnimation();
    }

    /** 更新该席位展示的 AI 与 8 态表情（切态时带两段式果冻 Q 弹过渡，无表情包则回退扇形圆盘）。 */
    public void setAvatar(String providerKey, String stateKey) {
        String pk = providerKey == null ? "" : providerKey;
        String sk = stateKey == null ? "" : stateKey;
        if (pk.equals(avatarProvider) && sk.equals(avatarState)) return;
        Drawable oldDrawable = avatarDrawable;
        avatarProvider = pk;
        avatarState = sk;
        avatarDrawable = (start >= 0 && !pk.isEmpty() && !sk.isEmpty())
                ? UiDrawables.seatAvatarDrawable(getContext(), pk, sk, skin)
                : null;
        if (oldDrawable != null && avatarDrawable != null) {
            prevAvatarDrawable = oldDrawable;
            jellyIsSwitch = true;
            jellyDurationMs = JELLY_SWITCH_MS;
            jellyStartMs = SystemClock.uptimeMillis();
            postInvalidateOnAnimation();
        } else {
            prevAvatarDrawable = null;
            jellyStartMs = 0L;
            invalidate();
        }
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        jellyStartMs = 0L;
        prevAvatarDrawable = null;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float size = Math.min(w, h);
        if (size <= 4f) return;

        if (avatarDrawable != null) {
            drawAvatar(canvas, w, h, size);
            return;
        }

        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float ringW = Math.max(4f, size * (start < 0 ? 0.17f : 0.14f));
        float pad = ringW * 0.85f + size * 0.08f;

        rect.set(cx - size * 0.5f + pad, cy - size * 0.5f + pad,
                cx + size * 0.5f - pad, cy + size * 0.5f - pad);

        arcPaint.setStrokeWidth(ringW);
        glowPaint.setStrokeWidth(ringW * 1.65f);
        trackPaint.setStrokeWidth(ringW * 0.65f);
        linePaint.setStrokeWidth(Math.max(1f, size * 0.018f));

        float innerR = (rect.width() * 0.5f) - ringW * 0.72f;
        if (innerR > 2f) {
            corePaint.setColor(skin.inset());
            canvas.drawCircle(cx, cy, innerR, corePaint);
            canvas.drawCircle(cx, cy, innerR, linePaint);
        }

        if (start < 0) {
            int[] colors = skin.roleColors();
            for (int i = 0; i < 4; i++) {
                float a = -90f + i * 90f + 8f;
                glowPaint.setColor(UiDrawables.withAlpha(colors[i], 55));
                canvas.drawArc(rect, a, 74f, false, glowPaint);
                arcPaint.setColor(colors[i]);
                canvas.drawArc(rect, a, 74f, false, arcPaint);
            }
            float dr = Math.max(3f, size * 0.11f);
            diamond.reset();
            diamond.moveTo(cx, cy - dr);
            diamond.lineTo(cx + dr, cy);
            diamond.lineTo(cx, cy + dr);
            diamond.lineTo(cx - dr, cy);
            diamond.close();
            corePaint.setColor(skin.accentAlt);
            canvas.drawPath(diamond, corePaint);
        } else {
            for (int i = 0; i < 4; i++) {
                float a = i * 90f + 8f;
                canvas.drawArc(rect, a, 74f, false, trackPaint);
            }
            glowPaint.setColor(UiDrawables.withAlpha(color, 65));
            canvas.drawArc(rect, start + 8f, 74f, false, glowPaint);
            arcPaint.setColor(color);
            canvas.drawArc(rect, start + 8f, 74f, false, arcPaint);

            float r2 = Math.max(4f, innerR - size * 0.06f);
            innerRect.set(cx - r2, cy - r2, cx + r2, cy + r2);
            linePaint.setColor(UiDrawables.withAlpha(color, 170));
            canvas.drawArc(innerRect, start + 14f, 62f, false, linePaint);
            linePaint.setColor(skin.borderStrong());

            corePaint.setColor(color);
            canvas.drawCircle(cx, cy, Math.max(2.5f, size * 0.055f), corePaint);
        }
    }

    private void drawAvatar(Canvas canvas, float w, float h, float size) {
        boolean isThinking = UiDrawables.SEAT_THINK.equals(avatarState);
        boolean isAwait = UiDrawables.SEAT_AWAIT.equals(avatarState);
        boolean isDone = UiDrawables.SEAT_DONE.equals(avatarState);
        int auraColor = isAwait ? skin.warn : (isDone ? skin.ok : color);

        // 4022：DeepSeek 已升级为 3 头身全身鲸女仆，现与 GLM / Kimi / 千问 / 若依统一 1.5x 放大；
        // 仅胖胖奶龙豆包保持原紧凑甜点比例！
        float d = getResources().getDisplayMetrics().density;
        boolean compact = Providers.DOUBAO.equals(avatarProvider);
        float basePx = Math.min(w, 108f * d);
        float targetSize = compact ? basePx : Math.min(Math.min(w, h) - 2f * d, basePx * 1.50f);
        float pad = 2f * d;
        float boxL = (w - targetSize) * 0.5f + pad;
        float boxB = h - pad;
        float boxT = Math.max(pad, boxB - (targetSize - pad * 2f));
        float boxR = boxL + targetSize - pad * 2f;
        float boxSz = Math.min(boxR - boxL, boxB - boxT);

        // 计算「果冻 Q 弹」实时缩放与位移（脚底居中锚定，面积守恒压扁→瞬间换图→弹性回弹）
        float scaleX = 1f;
        float scaleY = 1f;
        float hopY = 0f;
        Drawable drawTarget = avatarDrawable;
        boolean animRunning = false;
        if (jellyStartMs > 0L) {
            long elapsed = SystemClock.uptimeMillis() - jellyStartMs;
            if (elapsed >= 0L && elapsed < jellyDurationMs) {
                animRunning = true;
                float u = (float) elapsed / (float) jellyDurationMs;
                if (jellyIsSwitch) {
                    if (u <= JELLY_SWAP_AT) {
                        // Phase 1：旧状态先蓄力压扁成 Q 弹布丁
                        float p = u / JELLY_SWAP_AT;
                        float s = (float) Math.sin(p * Math.PI * 0.5);
                        scaleX = 1f + 0.22f * s;
                        scaleY = 1f - 0.22f * s;
                        if (prevAvatarDrawable != null) drawTarget = prevAvatarDrawable;
                    } else {
                        // Phase 2：压扁瞬间切换新状态，向上弹高并阻尼果冻回弹
                        float q = (u - JELLY_SWAP_AT) / (1f - JELLY_SWAP_AT);
                        float env = (float) Math.pow(1.0 - q, 1.45);
                        float stretch = (float) (-Math.cos(q * Math.PI * 3.0) * 0.23 * env);
                        scaleY = 1f + stretch;
                        scaleX = 1f - stretch * 0.90f;
                        if (q < 0.48f) {
                            hopY = -(float) (Math.sin((q / 0.48f) * Math.PI) * 5.0 * d);
                        }
                    }
                } else {
                    // 轻戳一下的果冻小晃动
                    float env = (float) Math.pow(1.0 - u, 1.5);
                    float stretch = (float) (-Math.sin(u * Math.PI * 2.5) * 0.16 * env);
                    scaleY = 1f + stretch;
                    scaleX = 1f - stretch * 0.90f;
                    if (u > 0.18f && u < 0.58f) {
                        hopY = -(float) (Math.sin(((u - 0.18f) / 0.40f) * Math.PI) * 3.5 * d);
                    }
                }
            } else {
                jellyStartMs = 0L;
                prevAvatarDrawable = null;
            }
        }

        if (isThinking || isAwait) {
            pxPaint.setColor(SkinPack.withAlpha(auraColor, 26));
            canvas.drawRect(boxL, boxT, boxR, boxB, pxPaint);
        }

        // 底部柔和脚底光带（随果冻横向压扁联动微胀，稳稳托住角色又不遮挡背景图腾）
        corePaint.setColor(UiDrawables.withAlpha(auraColor, isThinking ? 86 : (isAwait ? 72 : 42)));
        float ovalHalfW = boxSz * 0.36f * (0.5f + 0.5f * scaleX);
        float ovalCx = (boxL + boxR) * 0.5f;
        rect.set(ovalCx - ovalHalfW, boxB - boxSz * 0.16f, ovalCx + ovalHalfW, boxB - boxSz * 0.02f);
        canvas.drawOval(rect, corePaint);

        // 2) 四角微像素定位角标（思考中加粗提亮）
        float corner = Math.max(4f, 5.5f * d);
        float stroke = Math.max(1.5f, (isThinking || isAwait ? 2.2f : 1.4f) * d);
        pxPaint.setColor(UiDrawables.withAlpha(auraColor, isThinking || isAwait ? 245 : 155));
        // 左上
        canvas.drawRect(boxL, boxT, boxL + corner, boxT + stroke, pxPaint);
        canvas.drawRect(boxL, boxT, boxL + stroke, boxT + corner, pxPaint);
        // 右上
        canvas.drawRect(boxR - corner, boxT, boxR, boxT + stroke, pxPaint);
        canvas.drawRect(boxR - stroke, boxT, boxR, boxT + corner, pxPaint);
        // 左下
        canvas.drawRect(boxL, boxB - stroke, boxL + corner, boxB, pxPaint);
        canvas.drawRect(boxL, boxB - corner, boxL + stroke, boxB, pxPaint);
        // 右下
        canvas.drawRect(boxR - corner, boxB - stroke, boxR, boxB, pxPaint);
        canvas.drawRect(boxR - stroke, boxB - corner, boxR, boxB, pxPaint);

        // 3) 清晰绘制微像素角色表情（按目标尺寸贴底居中 + 脚底锚定果冻 Q 弹形变）
        int inset = Math.round(compact ? 3f * d : 1.5f * d);
        int dl = Math.round(boxL) + inset;
        int dt = Math.round(boxT) + inset;
        int dr = Math.round(boxR) - inset;
        int db = Math.round(boxB) - Math.round(1.5f * d);
        if (dr > dl && db > dt && drawTarget != null) {
            if (animRunning) {
                float pivotX = (dl + dr) * 0.5f;
                float pivotY = db;
                canvas.save();
                canvas.translate(0f, hopY);
                canvas.scale(scaleX, scaleY, pivotX, pivotY);
                drawTarget.setBounds(dl, dt, dr, db);
                drawTarget.draw(canvas);
                canvas.restore();
                postInvalidateOnAnimation();
            } else {
                drawTarget.setBounds(dl, dt, dr, db);
                drawTarget.draw(canvas);
            }
        }
    }

    @Override protected void onMeasure(int w, int h) {
        int mw = MeasureSpec.getSize(w);
        int mh = MeasureSpec.getSize(h);
        if (start < 0) {
            int size = Math.min(mw, mh);
            setMeasuredDimension(size, size);
        } else {
            setMeasuredDimension(mw, mh);
        }
    }
}
