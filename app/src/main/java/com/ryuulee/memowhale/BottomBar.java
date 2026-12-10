package com.ryuulee.memowhale;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ryuulee.memowhale.ui.PixelArt;
import com.ryuulee.memowhale.ui.PixelTransition;
import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

/**
 * 底部五栏：备忘 / 预设 / 圆桌 / 我的 / 工具。
 *
 * <p><b>2026-11-27 用户要求（面板五 = 试验场兼工具台）</b>：面板五先做成一个可见的「工具」tab 方便调试，
 * 将来要改成「点画面里的某个神秘元素才跳进来」。所以**入口只在这一处**：
 * 换入口时只改这里的目标/触发点，{@link ToolboxActivity} 页面本身一行都不用动。
 */
public final class BottomBar {

    public static final String MEMOS = "memos";
    public static final String PRESET = "preset";
    public static final String CIRCLE = "circle";
    public static final String MINE = "mine";
    /** 面板五：试验场兼工具台（入口以后会换成神秘元素）。 */
    public static final String TOOLBOX = "toolbox";

    private BottomBar() { }

    public static LinearLayout build(final Activity act, final String current) {
        SkinPack sp = UiTheme.current();
        boolean cursed = RuoyiTakeover.isActive(act);
        LinearLayout bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        if (cursed) {
            bar.setBackgroundColor(0xF5120207);
        } else {
            bar.setBackground(UiDrawables.bottomBar(act, sp));
        }
        bar.setPadding(dp(act, 6), dp(act, 7), dp(act, 6), dp(act, 6));
        bar.setGravity(Gravity.CENTER);

        bar.addView(tab(act, sp, "备忘", MEMOS, "memo", PixelArt.SPRITE_TAB_MEMO, current, cursed));
        bar.addView(tab(act, sp, "预设", PRESET, "preset", PixelArt.SPRITE_TAB_PRESET, current, cursed));
        bar.addView(tab(act, sp, "圆桌", CIRCLE, "circle", PixelArt.SPRITE_TAB_CIRCLE, current, cursed));
        bar.addView(tab(act, sp, "我的", MINE, "mine", PixelArt.SPRITE_TAB_MINE, current, cursed));
        bar.addView(tab(act, sp, "工具", TOOLBOX, "tool", PixelArt.SPRITE_TAB_TOOL, current, cursed));
        return bar;
    }

    private static View tab(final Activity act, SkinPack sp, String text, final String key,
                            String iconKey, String[] sprite, String current, boolean cursed) {
        boolean on = key.equals(current);

        LinearLayout cell = new LinearLayout(act);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setClickable(true);
        cell.setFocusable(true);
        cell.setContentDescription(text);
        cell.setPadding(dp(act, 2), dp(act, 5), dp(act, 2), dp(act, 4));
        if (on) {
            if (cursed) {
                cell.setBackground(PixelArt.pixelCard(act, sp, 0xEE26050F, 0xFFFF1E42, 0xFFDC2626));
            } else {
                cell.setBackground(UiDrawables.bottomTab(act, sp, true));
            }
        }

        View icon = UiDrawables.createTabIconView(act, iconKey, sprite, on, sp);
        cell.addView(icon);

        TextView lbl = new TextView(act);
        lbl.setText(on ? ("▸" + text) : text);
        lbl.setTextSize(Math.max(10.5f, sp.metaSize - 0.5f));
        lbl.setGravity(Gravity.CENTER);
        UiTheme.applyTypeface(lbl, sp, on);
        lbl.setTextColor(cursed ? (on ? 0xFFFF4D6D : 0x99B94A60) : (on ? sp.accentAlt : sp.textMuted));
        lbl.setPadding(0, dp(act, 3), 0, 0);
        lbl.setSingleLine(true);
        cell.addView(lbl, new LinearLayout.LayoutParams(-2, -2));

        cell.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Class<?> target = MEMOS.equals(key) ? MainActivity.class
                        : PRESET.equals(key) ? PresetActivity.class
                        : CIRCLE.equals(key) ? CircleActivity.class
                        : TOOLBOX.equals(key) ? ToolboxActivity.class
                        : MineActivity.class;
                // 保持原有栈清理逻辑：从主页切走就关掉，避免越堆越多
                boolean shouldFinish = !MEMOS.equals(key) || !(act instanceof MainActivity);
                PixelTransition.switchTab(act, target, shouldFinish);
            }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(act, 54), 1);
        lp.setMargins(dp(act, 2), 0, dp(act, 2), 0);
        cell.setLayoutParams(lp);
        return cell;
    }

    static int dp(Activity a, int v) {
        return (int) (v * a.getResources().getDisplayMetrics().density);
    }
}
