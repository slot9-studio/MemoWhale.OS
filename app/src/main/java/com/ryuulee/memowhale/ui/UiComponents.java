package com.ryuulee.memowhale.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;

import com.ryuulee.memowhale.RichText;
import com.ryuulee.memowhale.Settings;
import com.ryuulee.memowhale.TutorialActivity;

/**
 * 可复用的皮肤驱动 UI 控件工厂（纯视觉构建，不含业务回调）。
 * 全面遵循 SkinPack 色板、字号、字体与 style.mode ("pixel" | "flat")。
 */
public final class UiComponents {

    private UiComponents() { }

    public static TextView techBadge(Context ctx, String label, int textColor, int bgColor, int borderColor) {
        return techBadge(ctx, UiTheme.current(), label, textColor, bgColor, borderColor);
    }

    public static TextView techBadge(Context ctx, SkinPack sp, String label,
                                     int textColor, int bgColor, int borderColor) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(Math.max(10f, p.metaSize - 1.5f));
        UiTheme.applyTypeface(tv, p, true);
        tv.setTextColor(textColor);
        tv.setBackground(UiDrawables.pill(ctx, p, bgColor, borderColor));
        tv.setPadding(UiTheme.dp(ctx, 7), UiTheme.dp(ctx, 3), UiTheme.dp(ctx, 7), UiTheme.dp(ctx, 3));
        tv.setSingleLine(true);
        return tv;
    }

    /**
     * 顶栏「📖 教程 ▸」专属引导胶囊：
     * - 用户未点过该页教程前：高反差醒目红橙实心底 + 呼吸脉冲外光圈 + 右上角高光红点（省电模式下为静态双圈+红点）；
     * - 用户点过一次后：自动记录并回落为温和低打扰的皮肤配色胶囊。
     */
    public static TextView tutorialBadge(final android.app.Activity act, SkinPack sp,
                                         final String page, final int quietAccent) {
        final SkinPack p = (sp != null) ? sp : UiTheme.current();
        final TextView tv = techBadge(act, p, "📖 教程 ▸", quietAccent, p.softTint(quietAccent), quietAccent);
        refreshTutorialBadge(tv, act, p, page, quietAccent);
        tv.setOnClickListener(v -> {
            Settings.markTutorialPageClicked(act, page);
            refreshTutorialBadge(tv, act, UiTheme.current(), page, quietAccent);
            TutorialActivity.open(act, page);
        });
        return tv;
    }

    public static void refreshTutorialBadge(TextView tv, Context ctx, SkinPack sp,
                                            String page, int quietAccent) {
        if (tv == null || ctx == null) return;
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        stopTutorialBadgePulse(tv);
        tv.setText("📖 教程 ▸");
        boolean clicked = Settings.isTutorialPageClicked(ctx, page);
        if (clicked) {
            tv.setTextColor(quietAccent);
            tv.setBackground(UiDrawables.pill(ctx, p, p.softTint(quietAccent), quietAccent));
            tv.setPadding(UiTheme.dp(ctx, 7), UiTheme.dp(ctx, 3), UiTheme.dp(ctx, 7), UiTheme.dp(ctx, 3));
            return;
        }
        int alertFill = p.isDark() ? 0xFFE63956 : 0xFFD93829;
        int ringCol = p.isDark() ? 0xFFFFD166 : 0xFFE6392E;
        int dotCol = p.isDark() ? 0xFFFFE066 : 0xFFFFB703;
        boolean animate = !Settings.reduceMotion(ctx);
        TutorialPulseDrawable d = new TutorialPulseDrawable(ctx, p, alertFill, ringCol, dotCol);
        tv.setTextColor(0xFFFFFFFF);
        tv.setBackground(d);
        tv.setPadding(UiTheme.dp(ctx, 11), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 6));
        if (animate) {
            android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(0f, 1f);
            va.setDuration(1450L);
            va.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            va.setInterpolator(new android.view.animation.DecelerateInterpolator());
            va.addUpdateListener(anim -> {
                float f = (float) anim.getAnimatedValue();
                d.setPhase(f);
                float breathe = 1f + 0.045f * (float) Math.sin(f * Math.PI);
                tv.setScaleX(breathe);
                tv.setScaleY(breathe);
            });
            tv.setTag(0x54555401, va);
            va.start();
            tv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) { }
                @Override public void onViewDetachedFromWindow(View v) {
                    stopTutorialBadgePulse(tv);
                }
            });
        } else {
            d.setPhase(0.45f);
        }
    }

    public static void stopTutorialBadgePulse(TextView tv) {
        if (tv == null) return;
        Object tag = tv.getTag(0x54555401);
        if (tag instanceof android.animation.ValueAnimator) {
            try { ((android.animation.ValueAnimator) tag).cancel(); } catch (Throwable ignored) { }
        }
        tv.setTag(0x54555401, null);
        tv.setScaleX(1f);
        tv.setScaleY(1f);
    }

    /** 教程未读胶囊背景：实心高反差胶囊 + 外扩脉冲光圈 + 右上角高光提醒点（完全绘制在自身内边距中，绝不被父栏裁切）。 */
    private static final class TutorialPulseDrawable extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint fillP = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint strokeP = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint ringP = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint dotP = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF pillR = new android.graphics.RectF();
        private final android.graphics.RectF ringR = new android.graphics.RectF();
        private final float inset;
        private final float corner;
        private final float dotR;
        private final int ringColor;
        private final int dotColor;
        private float phase = 0f;

        TutorialPulseDrawable(Context ctx, SkinPack p, int fillColor, int ringColor, int dotColor) {
            this.inset = UiTheme.dpf(ctx, 4f);
            this.corner = p.isPixelMode() ? UiTheme.dpf(ctx, 4f) : UiTheme.dpf(ctx, 99f);
            this.dotR = UiTheme.dpf(ctx, 3.6f);
            this.ringColor = ringColor;
            this.dotColor = dotColor;

            fillP.setStyle(android.graphics.Paint.Style.FILL);
            fillP.setColor(fillColor);

            strokeP.setStyle(android.graphics.Paint.Style.STROKE);
            strokeP.setStrokeWidth(UiTheme.dpf(ctx, 1.5f));
            strokeP.setColor(0xEEFFFFFF);

            ringP.setStyle(android.graphics.Paint.Style.STROKE);
            ringP.setStrokeWidth(UiTheme.dpf(ctx, 1.8f));
        }

        void setPhase(float f) {
            this.phase = f;
            invalidateSelf();
        }

        @Override public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            pillR.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);

            // 1) 外扩呼吸脉冲圈（从胶囊边缘柔和扩到外框并淡出）
            float expand = inset * (0.15f + 0.85f * phase);
            int alpha = Math.max(0, Math.min(230, Math.round((1f - phase) * 230f)));
            ringP.setColor(SkinPack.withAlpha(ringColor, alpha));
            ringR.set(pillR.left - expand, pillR.top - expand, pillR.right + expand, pillR.bottom + expand);
            c.drawRoundRect(ringR, corner + expand, corner + expand, ringP);

            // 2) 高对比醒目实心胶囊 + 清晰细亮描边
            c.drawRoundRect(pillR, corner, corner, fillP);
            c.drawRoundRect(pillR, corner, corner, strokeP);

            // 3) 右上角高光提醒圆点（白边包裹，深浅皮肤都一眼锁定）
            float dx = pillR.right - dotR * 0.4f;
            float dy = pillR.top + dotR * 0.4f;
            dotP.setColor(0xFFFFFFFF);
            c.drawCircle(dx, dy, dotR + 1.4f, dotP);
            dotP.setColor(dotColor);
            c.drawCircle(dx, dy, dotR, dotP);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    public static LinearLayout sectionHeader(Context ctx, String title, String tag, int accentColor) {
        return sectionHeader(ctx, UiTheme.current(), title, tag, accentColor);
    }

    public static LinearLayout sectionHeader(Context ctx, SkinPack sp, String title, String tag, int accentColor) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        View bar = new View(ctx);
        bar.setBackgroundColor(accentColor);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(UiTheme.dp(ctx, 3), UiTheme.dp(ctx, 14));
        blp.setMargins(0, 0, UiTheme.dp(ctx, 7), 0);
        row.addView(bar, blp);

        TextView tv = new TextView(ctx);
        tv.setText(title);
        tv.setTextSize(Math.max(12, p.bodySize - 1));
        UiTheme.applyTypeface(tv, p, true);
        tv.setTextColor(p.text);
        row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1));

        if (tag != null && !tag.isEmpty()) {
            TextView code = new TextView(ctx);
            code.setText(tag);
            code.setTextSize(Math.max(10f, p.metaSize - 1.5f));
            UiTheme.applyTypeface(code, p, false);
            code.setTextColor(p.textMuted);
            row.addView(code);
        }
        return row;
    }

    /** 按钮着色辅助（pixel 模式画 8-bit 阶梯像素立体键，flat 模式画平滑圆角按钮）。 */
    public static void styleButton(Button b, Context ctx, int fill, int pressed, int stroke, int textColor) {
        styleButton(b, ctx, UiTheme.current(), fill, pressed, stroke, textColor);
    }

    public static void styleButton(Button b, Context ctx, SkinPack sp,
                                   int fill, int pressed, int stroke, int textColor) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        b.setAllCaps(false);
        if (p.isPixelMode()) {
            UiTheme.applyTypeface(b, p, true);
            b.setBackground(PixelArt.pixelButton(ctx, p, fill, stroke, p.pixelHighlight(), pressed, false));
        } else {
            UiTheme.applyTypeface(b, p, true);
            b.setBackground(UiDrawables.neonButton(ctx, p, fill, pressed, stroke, p.radiusButton));
        }
        b.setStateListAnimator(null);
        ColorStateList csl = new ColorStateList(
                new int[][]{
                        new int[]{ -android.R.attr.state_enabled },
                        new int[]{ }
                },
                new int[]{ p.textMuted, textColor }
        );
        b.setTextColor(csl);
    }

    public static void stylePrimaryButton(Button b, Context ctx) {
        stylePrimaryButton(b, ctx, UiTheme.current());
    }

    public static void stylePrimaryButton(Button b, Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        styleButton(b, ctx, p, p.buttonFill(p.accent), p.buttonPressed(p.accent), p.accent, p.onAccent);
    }

    public static void styleCyanButton(Button b, Context ctx) {
        styleCyanButton(b, ctx, UiTheme.current());
    }

    public static void styleCyanButton(Button b, Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        styleButton(b, ctx, p, p.buttonFill(p.accentAlt), p.buttonPressed(p.accentAlt), p.accentAlt, p.onAccent);
    }

    public static void styleMintButton(Button b, Context ctx) {
        styleMintButton(b, ctx, UiTheme.current());
    }

    public static void styleMintButton(Button b, Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        styleButton(b, ctx, p, p.buttonFill(p.ok), p.buttonPressed(p.ok), p.ok, p.onAccent);
    }

    public static void styleAmberButton(Button b, Context ctx) {
        styleAmberButton(b, ctx, UiTheme.current());
    }

    public static void styleAmberButton(Button b, Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        styleButton(b, ctx, p, p.buttonFill(p.warn), p.buttonPressed(p.warn), p.warn, p.onAccent);
    }

    public static void styleDangerButton(Button b, Context ctx) {
        styleDangerButton(b, ctx, UiTheme.current());
    }

    public static void styleDangerButton(Button b, Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        styleButton(b, ctx, p, p.buttonFill(p.err), p.buttonPressed(p.err), p.err, p.onAccent);
    }

    public static void styleNeutralButton(Button b, Context ctx) {
        styleNeutralButton(b, ctx, UiTheme.current());
    }

    public static void styleNeutralButton(Button b, Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        styleButton(b, ctx, p, p.neutralFill(), p.neutralPressed(), p.borderStrong(), p.text);
    }

    /** 顶部操作按钮（返回 / 关闭 / ＋），自动跟随 pixel/flat 风格。 */
    public static void styleBarButton(Button b, Context ctx, int strokeColor, int textColor) {
        styleBarButton(b, ctx, UiTheme.current(), strokeColor, textColor);
    }

    public static void styleBarButton(Button b, Context ctx, SkinPack sp, int strokeColor, int textColor) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        b.setAllCaps(false);
        UiTheme.applyTypeface(b, p, true);
        b.setTextColor(textColor);
        if (p.isPixelMode()) {
            b.setBackground(PixelArt.pixelButton(ctx, p, p.softTint(strokeColor), strokeColor,
                    p.pixelHighlight(), p.neutralPressed(), false));
        } else {
            b.setBackground(UiDrawables.ghostButton(ctx, p, strokeColor));
        }
        b.setStateListAnimator(null);
        b.setPadding(UiTheme.dp(ctx, 10), 0, UiTheme.dp(ctx, 10), 0);
    }

    /** 输入框统一皮肤样式。 */
    public static void styleEditText(EditText et, Context ctx, int focusStrokeColor) {
        styleEditText(et, ctx, UiTheme.current(), focusStrokeColor);
    }

    public static void styleEditText(EditText et, Context ctx, SkinPack sp, int focusStrokeColor) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        et.setTextColor(p.text);
        et.setHintTextColor(p.textMuted);
        UiTheme.applyTypeface(et, p, false);
        et.setBackground(UiDrawables.inputField(ctx, p, focusStrokeColor));
        et.setPadding(UiTheme.dp(ctx, p.spaceMd), UiTheme.dp(ctx, 10),
                UiTheme.dp(ctx, p.spaceMd), UiTheme.dp(ctx, 10));
    }

    public static void styleProgressBar(ProgressBar pb, Context ctx) {
        styleProgressBar(pb, ctx, UiTheme.current());
    }

    public static void styleProgressBar(ProgressBar pb, Context ctx, SkinPack sp) {
        pb.setProgressDrawable(UiDrawables.arcadeProgress(ctx, sp));
    }

    public static View buildRichTable(Context ctx, RichText.Segment s) {
        return buildRichTable(ctx, UiTheme.current(), s);
    }

    public static View buildRichTable(Context ctx, SkinPack sp, RichText.Segment s) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        TableLayout tl = new TableLayout(ctx);
        tl.setStretchAllColumns(true);
        tl.setShrinkAllColumns(true);
        tl.setBackground(UiDrawables.tableFrame(ctx, p));
        int pad = UiTheme.dp(ctx, 1);
        tl.setPadding(pad, pad, pad, pad);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, UiTheme.dp(ctx, p.spaceSm), 0, UiTheme.dp(ctx, p.spaceSm));
        tl.setLayoutParams(lp);

        tl.addView(tableRow(ctx, p, s.text.split("\u0001", -1), true, 0));
        for (int i = 0; i < s.rows.size(); i++) {
            tl.addView(tableRow(ctx, p, s.rows.get(i), false, i));
        }
        return tl;
    }

    private static TableRow tableRow(Context ctx, SkinPack p, String[] cells, boolean header, int rowIndex) {
        TableRow tr = new TableRow(ctx);
        int bg = header ? p.softTint(p.accent)
                : ((rowIndex % 2 == 0) ? p.surface : p.surfaceAlt);
        tr.setBackgroundColor(bg);
        int padH = UiTheme.dp(ctx, p.spaceSm);
        int padV = UiTheme.dp(ctx, 7);
        for (int i = 0; i < cells.length; i++) {
            String c = cells[i];
            TextView tv = new TextView(ctx);
            tv.setText(RichText.plain(c == null ? "" : c));
            tv.setTextSize(Math.max(11f, p.metaSize + 0.5f));
            tv.setPadding(padH, padV, padH, padV);
            tv.setLineSpacing(UiTheme.dp(ctx, 1), 1.15f);
            tv.setTextColor(header ? p.accentAlt : p.textBody());
            UiTheme.applyTypeface(tv, p, header);
            tv.setTextIsSelectable(true);
            TableRow.LayoutParams clp = new TableRow.LayoutParams(0, -2, 1f);
            clp.setMargins(i == 0 ? 0 : UiTheme.dp(ctx, 1), header ? 0 : UiTheme.dp(ctx, 1), 0, 0);
            tr.addView(tv, clp);
        }
        return tr;
    }

    public static void styleEmptyView(TextView tv, Context ctx) {
        styleEmptyView(tv, ctx, UiTheme.current());
    }

    public static void styleEmptyView(TextView tv, Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        tv.setTextSize(p.bodySize);
        tv.setTextColor(p.textMuted);
        UiTheme.applyTypeface(tv, p, false);
        tv.setLineSpacing(UiTheme.dp(ctx, Math.max(2, p.lineSpacing)), 1.1f);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(UiTheme.dp(ctx, 28), UiTheme.dp(ctx, p.spaceXl),
                UiTheme.dp(ctx, 28), UiTheme.dp(ctx, p.spaceXl));
    }

    public static void styleTopTitle(TextView tv, int sizeSp) {
        styleTopTitle(tv, UiTheme.current(), sizeSp);
    }

    public static void styleTopTitle(TextView tv, SkinPack sp, int sizeSp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        tv.setTextColor(p.text);
        tv.setTextSize(sizeSp > 0 ? sizeSp : p.titleSize);
        UiTheme.applyTypeface(tv, p, true);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
    }

    /**
     * 全站统一的微像素赛博终端弹窗构造器（完全兼容 AlertDialog.Builder 链式调用）。
     * 彻底替换原生灰底弹窗，100% 跨厂商 ROM 一致：深海紫黑微像素阶梯切角窗框 + 顶部彩条 + 赛博输入框 + 像素列表选项 + 像素立体按键。
     */
    public static PixelDialogBuilder dialog(Context ctx) {
        return new PixelDialogBuilder(ctx, UiTheme.current());
    }

    public static final class PixelDialogBuilder {
        private final Context ctx;
        private final SkinPack sp;
        private CharSequence title;
        private CharSequence message;
        private CharSequence[] items;
        private android.content.DialogInterface.OnClickListener itemsListener;
        private CharSequence[] multiItems;
        private boolean[] multiChecked;
        private android.content.DialogInterface.OnMultiChoiceClickListener multiListener;
        private View customView;
        private CharSequence posText;
        private android.content.DialogInterface.OnClickListener posListener;
        private CharSequence negText;
        private android.content.DialogInterface.OnClickListener negListener;
        private CharSequence neuText;
        private android.content.DialogInterface.OnClickListener neuListener;
        private boolean cancelable = true;

        PixelDialogBuilder(Context ctx, SkinPack sp) {
            this.ctx = ctx;
            this.sp = (sp != null) ? sp : UiTheme.current();
        }

        public PixelDialogBuilder setTitle(CharSequence t) { this.title = t; return this; }
        public PixelDialogBuilder setMessage(CharSequence m) { this.message = m; return this; }
        public PixelDialogBuilder setCancelable(boolean c) { this.cancelable = c; return this; }
        public PixelDialogBuilder setView(View v) { this.customView = v; return this; }

        public PixelDialogBuilder setItems(CharSequence[] items, android.content.DialogInterface.OnClickListener l) {
            this.items = items;
            this.itemsListener = l;
            return this;
        }

        public PixelDialogBuilder setMultiChoiceItems(CharSequence[] items, boolean[] checked,
                                                      android.content.DialogInterface.OnMultiChoiceClickListener l) {
            this.multiItems = items;
            this.multiChecked = checked;
            this.multiListener = l;
            return this;
        }

        public PixelDialogBuilder setPositiveButton(CharSequence text, android.content.DialogInterface.OnClickListener l) {
            this.posText = text;
            this.posListener = l;
            return this;
        }

        public PixelDialogBuilder setNegativeButton(CharSequence text, android.content.DialogInterface.OnClickListener l) {
            this.negText = text;
            this.negListener = l;
            return this;
        }

        public PixelDialogBuilder setNeutralButton(CharSequence text, android.content.DialogInterface.OnClickListener l) {
            this.neuText = text;
            this.neuListener = l;
            return this;
        }

        public android.app.Dialog show() {
            final android.app.Dialog dlg = new android.app.Dialog(ctx);
            dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
            dlg.setCancelable(cancelable);
            dlg.setCanceledOnTouchOutside(cancelable);

            LinearLayout panel = new LinearLayout(ctx);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setBackground(new PixelArt.PixelDialogCardDrawable(ctx, sp, sp.accentPink));

            int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
            int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
            int dlgW = Math.min(UiTheme.dp(ctx, 360), Math.round(screenW * 0.90f));
            int earSafePx = Math.max(UiTheme.dp(ctx, 88),
                    Math.min(Math.round(dlgW * 0.44f), UiTheme.dp(ctx, 124)));

            // 顶部左上卡带耳里的像素风短标题（严格限宽在卡带耳内；长标题自动移入主弹窗体内全宽换行，绝不溢出卡带耳）
            LinearLayout topStrip = new LinearLayout(ctx);
            topStrip.setOrientation(LinearLayout.HORIZONTAL);
            topStrip.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams tsLp = new LinearLayout.LayoutParams(-1, -2);
            tsLp.setMargins(UiTheme.dp(ctx, 2), 0, 0, UiTheme.dp(ctx, 12));

            TextView headTitle = new TextView(ctx);
            boolean hasTitle = title != null && title.length() > 0;
            String titleStr = hasTitle ? title.toString().trim() : "";
            headTitle.setTextSize(hasTitle ? (sp.metaSize + 1.0f) : (sp.metaSize + 0.5f));
            headTitle.setTextColor(sp.accentAlt);
            UiTheme.applyPixelFont(headTitle, sp, true);
            headTitle.setSingleLine(true);
            headTitle.setEllipsize(TextUtils.TruncateAt.END);
            headTitle.setMaxWidth(earSafePx);

            boolean titleMovedToBody = false;
            if (!hasTitle) {
                headTitle.setText("▸ MEMO.SYS");
            } else {
                String earCandidate = "▸ " + titleStr;
                float measured = headTitle.getPaint().measureText(earCandidate);
                if (measured <= earSafePx) {
                    headTitle.setText(earCandidate);
                } else {
                    titleMovedToBody = true;
                    String earTag = titleStr.contains("恢复") ? "▸ RESTORE"
                            : (titleStr.contains("归档") ? "▸ ARCHIVE"
                            : (titleStr.contains("删") ? "▸ CONFIRM" : "▸ MEMO.SYS"));
                    headTitle.setText(earTag);
                }
            }
            topStrip.addView(headTitle, new LinearLayout.LayoutParams(-2, -2));
            panel.addView(topStrip, tsLp);

            if (titleMovedToBody) {
                TextView bodyTitle = new TextView(ctx);
                bodyTitle.setText(titleStr);
                bodyTitle.setTextSize(sp.titleSize - 1f);
                bodyTitle.setTextColor(sp.text);
                bodyTitle.setLineSpacing(UiTheme.dp(ctx, 2), 1.15f);
                UiTheme.applyPixelFont(bodyTitle, sp, true);
                LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(-1, -2);
                btLp.setMargins(0, UiTheme.dp(ctx, 2), 0, UiTheme.dp(ctx, 10));
                panel.addView(bodyTitle, btLp);
            }

            // 正文消息（支持长文滚动，正宗中文像素字）
            if (message != null && message.length() > 0) {
                android.widget.ScrollView sv = new android.widget.ScrollView(ctx);
                TextView msg = new TextView(ctx);
                msg.setText(message);
                msg.setTextSize(sp.bodySize);
                msg.setTextColor(sp.textBody());
                msg.setLineSpacing(UiTheme.dp(ctx, 4), 1.22f);
                UiTheme.applyPixelFont(msg, sp, false);
                msg.setTextIsSelectable(true);
                sv.addView(msg, new android.widget.FrameLayout.LayoutParams(-1, -2));
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
                mlp.setMargins(0, 0, 0, UiTheme.dp(ctx, 14));
                panel.addView(sv, mlp);
            }

            // 列表菜单项（手绘微像素斜切异形选项卡 + 手绘微像素图标 + 正宗像素字，彻底干掉土味 Emoji）
            if (items != null && items.length > 0) {
                android.widget.ScrollView sv = new android.widget.ScrollView(ctx);
                LinearLayout listBox = new LinearLayout(ctx);
                listBox.setOrientation(LinearLayout.VERTICAL);
                for (int i = 0; i < items.length; i++) {
                    final int idx = i;
                    String raw = items[i] == null ? "" : items[i].toString();
                    boolean isDanger = raw.contains("删除") || raw.contains("🗑");
                    String[] sprite = pickDialogSprite(raw);
                    String cleanLabel = stripLeadingEmoji(raw);
                    int itemAccent = isDanger ? sp.err
                            : (raw.contains("恢复") ? sp.ok : (i % 2 == 0 ? sp.accentAlt : sp.accent));

                    LinearLayout row = new LinearLayout(ctx);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setBackground(PixelArt.pixelOptionCard(ctx, sp, itemAccent));
                    row.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 11), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 11));

                    if (sprite != null) {
                        PixelArt.PixelSpriteView ic = new PixelArt.PixelSpriteView(ctx, sprite, 2, 0, sp);
                        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(-2, -2);
                        icLp.setMargins(0, 0, UiTheme.dp(ctx, 10), 0);
                        row.addView(ic, icLp);
                    }

                    TextView labelTv = new TextView(ctx);
                    labelTv.setText(cleanLabel);
                    labelTv.setTextSize(sp.bodySize);
                    labelTv.setTextColor(isDanger ? sp.err : sp.text);
                    labelTv.setMaxLines(3);
                    labelTv.setEllipsize(TextUtils.TruncateAt.END);
                    labelTv.setLineSpacing(UiTheme.dp(ctx, 2), 1.15f);
                    UiTheme.applyPixelFont(labelTv, sp, false);
                    LinearLayout.LayoutParams lbLp = new LinearLayout.LayoutParams(0, -2, 1);
                    lbLp.setMargins(0, 0, UiTheme.dp(ctx, 8), 0);
                    row.addView(labelTv, lbLp);

                    TextView arrow = new TextView(ctx);
                    arrow.setText("»");
                    arrow.setTextSize(sp.bodySize + 1f);
                    arrow.setTextColor(SkinPack.withAlpha(itemAccent, 210));
                    UiTheme.applyPixelFont(arrow, sp, true);
                    row.addView(arrow);

                    row.setOnClickListener(v -> {
                        dlg.dismiss();
                        if (itemsListener != null) itemsListener.onClick(dlg, idx);
                    });
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                    rlp.setMargins(0, 0, 0, UiTheme.dp(ctx, 9));
                    listBox.addView(row, rlp);
                }
                sv.addView(listBox, new android.widget.FrameLayout.LayoutParams(-1, -2));
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
                slp.setMargins(0, 0, 0, UiTheme.dp(ctx, 4));
                panel.addView(sv, slp);
                final int maxItemsH = Math.round(screenH * 0.46f);
                sv.post(() -> {
                    if (sv.getHeight() > maxItemsH) {
                        android.view.ViewGroup.LayoutParams lp = sv.getLayoutParams();
                        lp.height = maxItemsH;
                        sv.setLayoutParams(lp);
                    }
                });
            }

            // 多选列表项（微像素 ■ / □ 勾选卡片 + 像素字）
            if (multiItems != null && multiItems.length > 0) {
                android.widget.ScrollView sv = new android.widget.ScrollView(ctx);
                LinearLayout listBox = new LinearLayout(ctx);
                listBox.setOrientation(LinearLayout.VERTICAL);
                for (int i = 0; i < multiItems.length; i++) {
                    final int idx = i;
                    final CharSequence label = multiItems[i];
                    final boolean[] state = (multiChecked != null && idx < multiChecked.length)
                            ? multiChecked : new boolean[multiItems.length];

                    final TextView row = new TextView(ctx);
                    row.setTextSize(sp.bodySize - 0.5f);
                    UiTheme.applyPixelFont(row, sp, false);
                    row.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 10));

                    Runnable syncRow = () -> {
                        boolean on = state[idx];
                        row.setText((on ? "■  " : "□  ") + (label == null ? "" : label));
                        row.setTextColor(on ? sp.accentAlt : sp.textSecondary());
                        row.setBackground(PixelArt.pixelOptionCard(ctx, sp, on ? sp.accentAlt : sp.borderStrong()));
                    };
                    syncRow.run();
                    row.setOnClickListener(v -> {
                        state[idx] = !state[idx];
                        syncRow.run();
                        if (multiListener != null) multiListener.onClick(dlg, idx, state[idx]);
                    });
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                    rlp.setMargins(0, 0, 0, UiTheme.dp(ctx, 8));
                    listBox.addView(row, rlp);
                }
                sv.addView(listBox, new android.widget.FrameLayout.LayoutParams(-1, -2));
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
                slp.setMargins(0, 0, 0, UiTheme.dp(ctx, 10));
                panel.addView(sv, slp);
            }

            // 自定义 View（自动美化其中的 EditText，干掉丑陋白色下划线）
            if (customView != null) {
                styleDialogViewsRecursive(customView, ctx, sp);
                if (customView.getParent() instanceof android.view.ViewGroup) {
                    ((android.view.ViewGroup) customView.getParent()).removeView(customView);
                }
                LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(-1, -2);
                vlp.setMargins(0, 0, 0, UiTheme.dp(ctx, 12));
                panel.addView(customView, vlp);
            }

            // 底部按钮区
            if (posText != null || negText != null || neuText != null) {
                LinearLayout btnRow = new LinearLayout(ctx);
                btnRow.setOrientation(LinearLayout.HORIZONTAL);
                btnRow.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(-1, -2);
                brLp.setMargins(0, UiTheme.dp(ctx, 4), 0, 0);

                if (neuText != null) {
                    Button b = makeDialogButton(ctx, sp, neuText, false, false);
                    b.setOnClickListener(v -> {
                        dlg.dismiss();
                        if (neuListener != null) neuListener.onClick(dlg, android.content.DialogInterface.BUTTON_NEUTRAL);
                    });
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                    lp.setMargins(0, 0, UiTheme.dp(ctx, 8), 0);
                    btnRow.addView(b, lp);
                }

                if (negText != null) {
                    Button b = makeDialogButton(ctx, sp, negText, false, false);
                    b.setOnClickListener(v -> {
                        dlg.dismiss();
                        if (negListener != null) negListener.onClick(dlg, android.content.DialogInterface.BUTTON_NEGATIVE);
                    });
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                    lp.setMargins(0, 0, posText != null ? UiTheme.dp(ctx, 10) : 0, 0);
                    btnRow.addView(b, lp);
                }

                if (posText != null) {
                    String ps = posText.toString();
                    boolean danger = ps.contains("删") || ps.contains("清空");
                    Button b = makeDialogButton(ctx, sp, posText, true, danger);
                    b.setOnClickListener(v -> {
                        dlg.dismiss();
                        if (posListener != null) posListener.onClick(dlg, android.content.DialogInterface.BUTTON_POSITIVE);
                    });
                    btnRow.addView(b, new LinearLayout.LayoutParams(-2, -2));
                }

                panel.addView(btnRow, brLp);
            }

            dlg.setContentView(panel);
            android.view.Window win = dlg.getWindow();
            if (win != null) {
                win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
                win.setLayout(dlgW, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
                android.view.WindowManager.LayoutParams wlp = win.getAttributes();
                wlp.dimAmount = 0.68f;
                win.setAttributes(wlp);
                win.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            }
            dlg.show();
            return dlg;
        }

        private static String[] pickDialogSprite(String text) {
            if (text.contains("文字") || text.contains("新建") || text.contains("⌨")) return PixelArt.SPRITE_DLG_KEY;
            if (text.contains("删除") || text.contains("🗑")) return PixelArt.SPRITE_DLG_TRASH;
            if (text.contains("恢复") || text.contains("♻")) return PixelArt.SPRITE_DLG_RESTORE;
            return null;
        }

        private static String stripLeadingEmoji(String s) {
            if (s == null) return "";
            String out = s.replace("⌨", "").replace("🗑", "").replace("♻", "").trim();
            return out.isEmpty() ? s : out;
        }

        private static Button makeDialogButton(Context ctx, SkinPack sp, CharSequence text,
                                               boolean primary, boolean danger) {
            Button b = new Button(ctx);
            b.setText(text);
            b.setAllCaps(false);
            b.setMinHeight(0);
            b.setMinimumHeight(0);
            b.setMinWidth(UiTheme.dp(ctx, 78));
            b.setTextSize(sp.bodySize - 0.5f);
            UiTheme.applyPixelFont(b, sp, primary);
            if (danger) {
                b.setTextColor(sp.err);
                b.setBackground(PixelArt.pixelOptionCard(ctx, sp, sp.err));
            } else if (primary) {
                b.setTextColor(sp.accentAlt);
                b.setBackground(PixelArt.pixelOptionCard(ctx, sp, sp.accentAlt));
            } else {
                b.setTextColor(sp.textSecondary());
                b.setBackground(PixelArt.pixelOptionCard(ctx, sp, sp.borderStrong()));
            }
            b.setPadding(UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 9), UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 9));
            return b;
        }

        private static void styleDialogViewsRecursive(View v, Context ctx, SkinPack sp) {
            if (v instanceof android.widget.EditText) {
                android.widget.EditText et = (android.widget.EditText) v;
                et.setBackground(PixelArt.pixelInput(ctx, sp, sp.accentAlt));
                et.setTextColor(sp.text);
                et.setHintTextColor(sp.textMuted);
                et.setTextSize(sp.bodySize);
                UiTheme.applyPixelFont(et, sp, false);
                et.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 10));
            } else if (v instanceof android.view.ViewGroup) {
                android.view.ViewGroup vg = (android.view.ViewGroup) v;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    styleDialogViewsRecursive(vg.getChildAt(i), ctx, sp);
                }
            }
        }
    }
}
