package com.ryuulee.memowhale;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.ryuulee.memowhale.ui.PixelArt;
import com.ryuulee.memowhale.ui.PixelTransition;
import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiComponents;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

import java.util.ArrayList;
import java.util.List;

/**
 * 「预设」tab（底部第二个）—— 日常备忘的快捷入口。
 *
 * 用户走一遍（他给的场景）：
 *   打开 App → 点「预设」→ 点「外出携带物品」→ 打一行字 → 收工。
 *   **不用点加号**，加号只用于"新建一个预设"这种低频动作。
 *
 * ⚠️ 这个 tab 跟圆桌的系统情景**没有任何关系**：这里的东西永远不进 `Constraints`。
 */
public class PresetActivity extends Activity {

    private final List<PresetStore.Preset> shown = new ArrayList<>();
    private PresetStore store;
    private PresetStore.Data data;
    private PresetAdapter adapter;
    private TextView empty;
    private TextView topBadge;
    private Button plusBtn;
    private LinearLayout actionRow;
    private Button actUpBtn;
    private Button actDownBtn;
    private Button actStarBtn;
    private long actionSelectedId = -1L;
    private boolean inFakeOtherworld = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (RuoyiTakeover.isActive(this)) {
            inFakeOtherworld = true;
            setContentView(OtherworldFakePages.buildFakePresets(this));
            PixelTransition.playIfNeeded(this);
            return;
        }
        SkinPack sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);
        store = new PresetStore(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));
        if (sp.ambientGlow && sp.ambientGlowAlpha > 0) {
            root.addView(new PixelArt.AmbientNeonGlowView(this, sp),
                    new FrameLayout.LayoutParams(-1, -1));
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // 顶栏：标题 + 「＋」新建预设（低频，收在右上角）
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(sp.spaceLg), dp(14), dp(sp.spaceMd), dp(sp.spaceLg));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        PixelArt.PixelSpriteView logo = new PixelArt.PixelSpriteView(this, PixelArt.SPRITE_TAB_PRESET, 2, 0, sp);
        LinearLayout.LayoutParams lgLp = new LinearLayout.LayoutParams(-2, -2);
        lgLp.setMargins(0, 0, dp(sp.spaceSm), 0);
        bar.addView(logo, lgLp);

        TextView title = new TextView(this);
        title.setText("预设");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 4);
        bar.addView(title);

        topBadge = UiComponents.tutorialBadge(this, sp, TutorialActivity.PAGE_PRESET, sp.ok);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.setMargins(dp(8), 0, 0, 0);
        bar.addView(topBadge, blp);

        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));

        plusBtn = new Button(this);
        plusBtn.setText("＋");
        plusBtn.setTextSize(sp.titleSize + 3);
        UiComponents.styleBarButton(plusBtn, this, sp, sp.accent, sp.accentAlt);
        plusBtn.setPadding(0, 0, 0, 0);
        plusBtn.setOnClickListener(v -> {
            if (actionSelectedId != -1L) exitActionMode();
            else askNew();
        });
        bar.addView(plusBtn, new LinearLayout.LayoutParams(dp(44), dp(40)));
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        ListView lv = new ListView(this);
        lv.setDivider(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        lv.setDividerHeight(dp(10));
        lv.setPadding(dp(sp.spaceMd), dp(sp.spaceMd), dp(sp.spaceMd), dp(90));
        lv.setClipToPadding(false);
        lv.setSelector(android.R.color.transparent);
        adapter = new PresetAdapter();
        lv.setAdapter(adapter);
        col.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1));

        empty = new TextView(this);
        empty.setText("还没有预设\n\n点右上角「＋」建一个，比如「出门带的药」");
        UiComponents.styleEmptyView(empty, this, sp);
        col.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));

        col.addView(BottomBar.build(this, BottomBar.PRESET),
                new LinearLayout.LayoutParams(-1, -2));

        // 长按预设卡片弹出的底部操作选单（无右侧红 X）：上移 / 下移 / 收藏 / 删除 / 完成
        actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);

        actUpBtn = makeActionBtn("▲", sp, true);
        actUpBtn.setOnClickListener(v -> moveSelected(-1));
        actionRow.addView(actUpBtn, new LinearLayout.LayoutParams(0, dp(48), 0.78f));

        actDownBtn = makeActionBtn("▼", sp, true);
        actDownBtn.setOnClickListener(v -> moveSelected(1));
        LinearLayout.LayoutParams lpDn = new LinearLayout.LayoutParams(0, dp(48), 0.78f);
        lpDn.setMargins(dp(6), 0, 0, 0);
        actionRow.addView(actDownBtn, lpDn);

        actStarBtn = makeActionBtn("★ 收藏", sp, false);
        UiComponents.styleAmberButton(actStarBtn, this, sp);
        actStarBtn.setOnClickListener(v -> toggleStarSelected());
        LinearLayout.LayoutParams lpSt = new LinearLayout.LayoutParams(0, dp(48), 1.32f);
        lpSt.setMargins(dp(6), 0, 0, 0);
        actionRow.addView(actStarBtn, lpSt);

        Button actDelBtn = makeActionBtn("删除", sp, false);
        UiComponents.styleDangerButton(actDelBtn, this, sp);
        actDelBtn.setOnClickListener(v -> deleteSelected());
        LinearLayout.LayoutParams lpAd = new LinearLayout.LayoutParams(0, dp(48), 0.96f);
        lpAd.setMargins(dp(6), 0, 0, 0);
        actionRow.addView(actDelBtn, lpAd);

        Button actDoneBtn = makeActionBtn("完成", sp, true);
        actDoneBtn.setOnClickListener(v -> exitActionMode());
        LinearLayout.LayoutParams lpOk = new LinearLayout.LayoutParams(0, dp(48), 0.92f);
        lpOk.setMargins(dp(6), 0, 0, 0);
        actionRow.addView(actDoneBtn, lpOk);

        FrameLayout.LayoutParams lpAct = new FrameLayout.LayoutParams(-1, dp(48));
        lpAct.gravity = Gravity.BOTTOM;
        lpAct.setMargins(dp(12), 0, dp(12), dp(86));
        root.addView(actionRow, lpAct);
        actionRow.setVisibility(View.GONE);

        setContentView(root);
        refresh();
        PixelTransition.playIfNeeded(this);
    }

    private Button makeActionBtn(String text, SkinPack sp, boolean neutral) {
        Button b = new Button(this);
        b.setText(text);
        b.setSingleLine(true);
        b.setTextSize(Math.max(11f, sp.metaSize));
        b.setPadding(dp(4), 0, dp(4), 0);
        if (neutral) UiComponents.styleNeutralButton(b, this, sp);
        return b;
    }

    @Override public void onBackPressed() {
        if (inFakeOtherworld) {
            super.onBackPressed();
            return;
        }
        if (actionSelectedId != -1L) {
            exitActionMode();
            return;
        }
        super.onBackPressed();
    }

    @Override protected void onResume() {
        super.onResume();
        if (inFakeOtherworld != RuoyiTakeover.isActive(this)) {
            recreate();
            return;
        }
        if (inFakeOtherworld) return;
        refresh();
    }

    private void refresh() {
        data = store.load();
        shown.clear();
        shown.addAll(data.presets);
        // 用户手动调过顺序则按手动顺序，否则按使用频次自动浮顶
        PresetStore.sortForDisplay(data, shown);
        updateActionBar();
        adapter.notifyDataSetChanged();
        boolean none = shown.isEmpty();
        empty.setVisibility(none ? View.VISIBLE : View.GONE);
    }

    private void enterActionMode(long pid) {
        actionSelectedId = pid;
        applyActionChrome();
        updateActionBar();
        adapter.notifyDataSetChanged();
    }

    private void exitActionMode() {
        if (actionSelectedId == -1L) return;
        actionSelectedId = -1L;
        applyActionChrome();
        updateActionBar();
        adapter.notifyDataSetChanged();
    }

    private int indexOfSelected() {
        if (actionSelectedId == -1L) return -1;
        for (int i = 0; i < shown.size(); i++) {
            if (shown.get(i).id == actionSelectedId) return i;
        }
        return -1;
    }

    private void applyActionChrome() {
        SkinPack sp = UiTheme.current();
        if (actionSelectedId != -1L) {
            UiComponents.stopTutorialBadgePulse(topBadge);
            topBadge.setText("EDIT // ITEM");
            topBadge.setTextColor(sp.warn);
            topBadge.setBackground(UiDrawables.pill(this, sp, sp.softTint(sp.warn), sp.warn));
            topBadge.setPadding(dp(7), dp(3), dp(7), dp(3));
            plusBtn.setText("完成");
            plusBtn.setTextSize(sp.bodySize);
            UiComponents.styleBarButton(plusBtn, this, sp, sp.warn, sp.warn);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) plusBtn.getLayoutParams();
            lp.width = dp(60);
            plusBtn.setLayoutParams(lp);
        } else {
            UiComponents.refreshTutorialBadge(topBadge, this, sp, TutorialActivity.PAGE_PRESET, sp.ok);
            plusBtn.setText("＋");
            plusBtn.setTextSize(sp.titleSize + 3);
            UiComponents.styleBarButton(plusBtn, this, sp, sp.accent, sp.accentAlt);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) plusBtn.getLayoutParams();
            lp.width = dp(44);
            plusBtn.setLayoutParams(lp);
        }
    }

    private void updateActionBar() {
        int idx = indexOfSelected();
        if (idx < 0) {
            if (actionSelectedId != -1L) {
                actionSelectedId = -1L;
                applyActionChrome();
            }
            actionRow.setVisibility(View.GONE);
            return;
        }
        PresetStore.Preset p = shown.get(idx);
        actUpBtn.setEnabled(idx > 0);
        actUpBtn.setAlpha(idx > 0 ? 1f : 0.42f);
        actDownBtn.setEnabled(idx < shown.size() - 1);
        actDownBtn.setAlpha(idx < shown.size() - 1 ? 1f : 0.42f);
        actStarBtn.setText(p.starred ? "☆ 取消" : "★ 收藏");
        actionRow.setVisibility(View.VISIBLE);
    }

    private void moveSelected(int delta) {
        if (actionSelectedId == -1L) return;
        if (store.move(actionSelectedId, delta)) {
            refresh();
        }
    }

    private void toggleStarSelected() {
        if (actionSelectedId == -1L) return;
        if (store.toggleStar(actionSelectedId)) {
            refresh();
        }
    }

    private void deleteSelected() {
        int idx = indexOfSelected();
        if (idx < 0) return;
        final PresetStore.Preset p = shown.get(idx);
        int n = PresetStore.countOf(data, p.id);
        if (n == 0) {
            actionSelectedId = -1L;
            applyActionChrome();
            store.remove(p.id);
            refresh();
        } else {
            askDelete(p);
        }
    }

    /** 新建预设：只问名字，说明可以后补（少一步是一步）。 */
    private void askNew() {
        final EditText input = new EditText(this);
        input.setHint("预设名字，比如「出门带的药」");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setPadding(dp(20), dp(10), dp(20), dp(10));

        UiComponents.dialog(this)
                .setTitle("新建预设")
                .setView(input)
                .setNegativeButton("取消", null)
                .setPositiveButton("建", (d, w) -> {
                    store.create(input.getText().toString(), "");
                    refresh();
                })
                .show();
    }

    private void open(PresetStore.Preset p) {
        Intent i = new Intent(this, PresetDetailActivity.class);
        i.putExtra(PresetDetailActivity.EXTRA_ID, p.id);
        startActivity(i);
    }

    private void askDelete(final PresetStore.Preset p) {
        int n = PresetStore.countOf(data, p.id);
        UiComponents.dialog(this)
                .setTitle("删掉「" + p.name + "」？")
                .setMessage(n > 0 ? "它下面的 " + n + " 条记录会一起删掉，不能恢复。" : "这个预设还没有记录。")
                .setNegativeButton("不删", null)
                .setPositiveButton("删掉", (d, w) -> {
                    store.remove(p.id);
                    refresh();
                })
                .show();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private class PresetAdapter extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return shown.get(i).id; }

        @Override public View getView(int pos, View convert, ViewGroup parent) {
            SkinPack sp = UiTheme.current();
            final PresetStore.Preset p = shown.get(pos);
            int n = PresetStore.countOf(data, p.id);
            String latest = PresetStore.latestOf(data, p.id);
            boolean isActionSel = (actionSelectedId == p.id);

            LinearLayout card = new LinearLayout(PresetActivity.this);
            card.setOrientation(LinearLayout.VERTICAL);
            if (p.starred) {
                // 收藏尊享卡：「五彩斑斓的黑」静态像素彩虹卡（零杂乱小装饰，干净大气）
                card.setBackground(PixelArt.pixelStarredRainbowCard(PresetActivity.this, sp, isActionSel));
                card.setPadding(dp(18), dp(15), dp(18), dp(15));
            } else {
                int accent = isActionSel ? sp.warn : (n > 0 ? sp.ok : sp.accent);
                int borderCol = isActionSel ? sp.warn : sp.borderStrong();
                card.setBackground(PixelArt.pixelCard(PresetActivity.this, sp,
                        sp.surface, borderCol, accent));
                card.setPadding(dp(18), dp(14), dp(sp.spaceLg), dp(15));
            }

            LinearLayout head = new LinearLayout(PresetActivity.this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);

            TextView name = new TextView(PresetActivity.this);
            name.setText(p.starred ? ("★ " + p.name) : p.name);
            name.setTextSize(sp.titleSize - 0.5f);
            name.setTextColor(p.starred ? 0xFFFFF2CF : sp.text);
            UiTheme.applyTypeface(name, sp, true);
            head.addView(name, new LinearLayout.LayoutParams(0, -2, 1));

            if (!p.starred) {
                TextView countPill = UiComponents.techBadge(PresetActivity.this, sp,
                        n == 0 ? "0 LOG" : (n + " LOGS"),
                        n > 0 ? sp.ok : sp.textMuted,
                        n > 0 ? sp.softTint(sp.ok) : sp.inset(),
                        n > 0 ? sp.ok : sp.borderStrong());
                head.addView(countPill);
            } else if (n > 0) {
                TextView countTxt = new TextView(PresetActivity.this);
                countTxt.setText(n + " LOGS");
                countTxt.setTextSize(Math.max(10f, sp.metaSize - 1f));
                countTxt.setTextColor(0xFFFFE2A8);
                UiTheme.applyTypeface(countTxt, sp, true);
                head.addView(countTxt);
            }
            card.addView(head);

            if (p.desc != null && !p.desc.isEmpty()) {
                TextView desc = new TextView(PresetActivity.this);
                desc.setText(p.desc);
                desc.setTextSize(sp.metaSize + 0.5f);
                desc.setTextColor(p.starred ? 0xFFD9DDF2 : sp.textSecondary());
                UiTheme.applyTypeface(desc, sp, false);
                desc.setPadding(0, dp(5), 0, 0);
                card.addView(desc);
            }

            TextView meta = new TextView(PresetActivity.this);
            meta.setText(n == 0
                    ? "还没记过 · 点进来直接写"
                    : ("我记过 " + n + " 条" + (latest.isEmpty() ? "" : " · 最近：" + latest)));
            meta.setTextSize(Math.max(10f, sp.metaSize - 0.5f));
            meta.setTextColor(p.starred ? 0xFFAAB4D2 : sp.textMuted);
            UiTheme.applyTypeface(meta, sp, false);
            meta.setPadding(0, dp(6), 0, 0);
            meta.setSingleLine(true);
            meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(meta);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, 0, 0, dp(10));
            card.setLayoutParams(lp);

            card.setOnClickListener(v -> {
                if (actionSelectedId != -1L) {
                    if (actionSelectedId == p.id) exitActionMode();
                    else enterActionMode(p.id);
                } else {
                    open(p);
                }
            });
            card.setOnLongClickListener(v -> {
                enterActionMode(p.id);
                return true;
            });
            return card;
        }
    }
}