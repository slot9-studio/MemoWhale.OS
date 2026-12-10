package com.ryuulee.memowhale;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.ryuulee.memowhale.ui.PixelArt;
import com.ryuulee.memowhale.ui.PixelTransition;
import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiComponents;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 回收站（面板五的第一个工具）。
 *
 * <p>数据全部来自既有的 {@link TrashStore}：删掉的整条备忘 / 轮次 / 单条回答，24 小时内可捞回来。
 * 恢复语义：
 * <ul>
 *   <li>整条备忘：`store.appendRaw(memoJson)`（与「＋ → 恢复条目」同一条路）</li>
 *   <li>轮次：找回原条目，把这一轮与它连带的回答原样挂回去（靠稳定 rid，不靠位置）</li>
 *   <li>单条回答：找回原条目，把这一条挂回去</li>
 * </ul>
 * 原条目已经不在了的，如实说「无法恢复」，不假装成功。
 */
public class TrashActivity extends Activity {

    private SkinPack sp;
    private TrashStore trash;
    private MemoStore store;
    private LinearLayout listBox;
    private TextView hint;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        trash = new TrashStore(this);
        store = new MemoStore(this);
        sp = UiTheme.current();
        buildUi();
        render();
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));
        if (sp.ambientGlow && sp.ambientGlowAlpha > 0) {
            root.addView(new PixelArt.AmbientNeonGlowView(this, sp), new FrameLayout.LayoutParams(-1, -1));
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // 顶栏：返回 + 标题 + 徽章
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(10), dp(12), dp(14), dp(sp.spaceLg));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        Button back = new Button(this);
        back.setText("‹ 返回");
        back.setAllCaps(false);
        back.setStateListAnimator(null);
        back.setTextSize(sp.bodySize - 1f);
        UiTheme.applyTypeface(back, sp, true);
        back.setTextColor(sp.text);
        back.setBackground(PixelArt.pixelButton(this, sp, sp.inset(), sp.borderStrong(),
                SkinPack.withAlpha(sp.accent, 0x22), sp.neutralPressed(), true));
        back.setPadding(dp(10), 0, dp(10), 0);
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, dp(36));
        blp.setMargins(0, 0, dp(10), 0);
        bar.addView(back, blp);

        bar.addView(new PixelArt.PixelSpriteView(this, PixelArt.SPRITE_TRASH, 2, 0, sp));
        TextView title = new TextView(this);
        title.setText("回收站");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 2);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.setMargins(dp(6), 0, 0, 0);
        bar.addView(title, tlp);

        TextView badge = UiComponents.techBadge(this, sp, "TRASH // 24H",
                sp.accentAlt, sp.softTint(sp.accentAlt), sp.accentAlt);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.setMargins(dp(10), 0, 0, 0);
        bar.addView(badge, glp);

        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        // 内容
        ScrollView sc = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(22));

        hint = new TextView(this);
        hint.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(hint, sp, false);
        hint.setTextColor(sp.textMuted);
        hint.setPadding(0, 0, 0, dp(10));
        box.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(listBox, new LinearLayout.LayoutParams(-1, -2));

        sc.addView(box);
        col.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
        col.addView(BottomBar.build(this, BottomBar.TOOLBOX), new LinearLayout.LayoutParams(-1, -2));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        PixelTransition.playIfNeeded(this);
    }

    /** 重新读回收站并重画。 */
    private void render() {
        List<TrashStore.Item> items = new ArrayList<>(trash.load());
        Collections.sort(items, new Comparator<TrashStore.Item>() {
            @Override public int compare(TrashStore.Item a, TrashStore.Item b) {
                return Long.compare(b.deletedAt, a.deletedAt);   // 新的在上
            }
        });

        listBox.removeAllViews();
        long now = System.currentTimeMillis();
        hint.setText(items.isEmpty()
                ? "24 小时内没有删掉的东西。删掉的备忘 / 轮次 / 回答会先躺在这里。"
                : ("共 " + items.size() + " 条 · 超过 24 小时会自动清掉（点「清除」立刻删）"));

        if (items.isEmpty()) return;

        for (final TrashStore.Item it : items) {
            boolean isMemo = "memo".equals(it.kind);
            boolean isRound = "round".equals(it.kind);
            String kindLabel = isMemo ? "整条备忘" : (isRound ? "轮次" : "单条回答");
            int kindAccent = isMemo ? sp.accentAlt : (isRound ? sp.accent : sp.ok);

            // 轻盈通透的像素卡片（告别沉重双层大按钮堆叠）
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.borderStrong(), kindAccent));
            card.setPadding(dp(16), dp(12), dp(16), dp(12));

            // 1) 顶部元数据行：左分类胶囊 + 右柔和倒计时
            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);

            TextView tag = UiComponents.techBadge(this, sp, kindLabel,
                    kindAccent, sp.softTint(kindAccent), kindAccent);
            tag.setPadding(dp(8), dp(2), dp(8), dp(2));
            head.addView(tag);

            View spc = new View(this);
            head.addView(spc, new LinearLayout.LayoutParams(0, dp(1), 1));

            long left = TrashStore.TTL - (now - it.deletedAt);
            long hours = Math.max(0, left / 3600000L);
            long mins = Math.max(0, (left % 3600000L) / 60000L);
            TextView leftTv = new TextView(this);
            leftTv.setText("剩 " + hours + "h " + mins + "m");
            leftTv.setTextSize(Math.max(10.5f, sp.metaSize - 1f));
            UiTheme.applyTypeface(leftTv, sp, false);
            leftTv.setTextColor(sp.textMuted);
            head.addView(leftTv);
            card.addView(head, new LinearLayout.LayoutParams(-1, -2));

            // 2) 中间内容预览（充足呼吸感）
            TextView txt = new TextView(this);
            txt.setText(previewOf(it));
            txt.setTextSize(sp.bodySize);
            txt.setLineSpacing(dp(3), 1.12f);
            UiTheme.applyTypeface(txt, sp, false);
            txt.setTextColor(sp.text);
            txt.setPadding(0, dp(10), 0, dp(10));
            txt.setMaxLines(3);
            txt.setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(txt, new LinearLayout.LayoutParams(-1, -2));

            // 极细分割线
            View divider = new View(this);
            divider.setBackgroundColor(0x22FFFFFF);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
            dlp.setMargins(0, 0, 0, dp(10));
            card.addView(divider, dlp);

            // 3) 底部单行优雅三键（原页 / 恢复 / 危险红清除，清爽不拥挤）
            LinearLayout btns = new LinearLayout(this);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            btns.setGravity(Gravity.CENTER_VERTICAL);

            Button go = makeCompactTrashBtn("↗ 原页", sp.textSecondary(), sp.inset(), sp.borderStrong());
            go.setOnClickListener(v -> openTarget(it));
            LinearLayout.LayoutParams glp2 = new LinearLayout.LayoutParams(0, dp(34), 1.0f);
            glp2.setMargins(0, 0, dp(8), 0);
            btns.addView(go, glp2);

            Button restore = makeCompactTrashBtn("↺ 恢复", sp.ok, sp.softTint(sp.ok), sp.ok);
            restore.setOnClickListener(v -> doRestore(it));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, dp(34), 1.0f);
            rlp.setMargins(0, 0, dp(8), 0);
            btns.addView(restore, rlp);

            Button purge = makeCompactTrashBtn("✕ 清除", sp.err, sp.softTint(sp.err), sp.err);
            purge.setOnClickListener(v -> confirmPurge(it));
            btns.addView(purge, new LinearLayout.LayoutParams(0, dp(34), 1.0f));

            card.addView(btns, new LinearLayout.LayoutParams(-1, -2));

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.setMargins(0, 0, 0, dp(12));
            listBox.addView(card, clp);
        }
    }

    private Button makeCompactTrashBtn(String label, int textCol, int fillCol, int borderCol) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setSingleLine(true);
        b.setStateListAnimator(null);
        b.setTextSize(Math.max(11f, sp.metaSize - 0.5f));
        UiTheme.applyTypeface(b, sp, true);
        b.setTextColor(textCol);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setBackground(PixelArt.pixelButton(this, sp, fillCol, borderCol,
                SkinPack.withAlpha(borderCol, 0x26), sp.neutralPressed(), true));
        return b;
    }

    private String previewOf(TrashStore.Item it) {
        String t;
        if ("memo".equals(it.kind)) {
            t = it.label;
        } else if ("round".equals(it.kind)) {
            t = it.roundText;
            if (it.answers != null && !it.answers.isEmpty()) t = t + "\n（连带 " + it.answers.size() + " 条回答）";
        } else {
            t = it.answer != null ? it.answer.text : it.label;
        }
        if (t == null) t = "";
        t = t.trim().replace("\n\n", "\n");
        return t.length() > 160 ? t.substring(0, 160) + "…" : t;
    }

    // ---------------- 回到页面 ----------------

    /**
     * 回到这条记录对应的页面：
     * · 轮次 / 单条回答 —— 打开它所属那条备忘的**对话页**（DetailActivity，按 id）
     * · 整条备忘 —— 备忘本体已被删掉，只能回到**备忘列表**（MainActivity）
     * 原条目已经不在了的，如实提示，不打开一个空页面。
     */
    private void openTarget(TrashStore.Item it) {
        if ("memo".equals(it.kind)) {
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }
        boolean exists = false;
        for (MemoStore.Memo m : store.load()) {
            if (m.id == it.memoId) { exists = true; break; }
        }
        if (!exists) {
            toast("这条所属的备忘已经不在了，打不开对话页");
            return;
        }
        Intent i = new Intent(this, DetailActivity.class);
        i.putExtra("id", it.memoId);
        startActivity(i);
    }

    // ---------------- 恢复 ----------------

    private void doRestore(TrashStore.Item it) {
        if ("memo".equals(it.kind)) {
            if (it.memoJson == null || it.memoJson.isEmpty()) { toast("这条记录没有内容，无法恢复"); return; }
            try {
                if (!store.appendRaw(new JSONObject(it.memoJson))) { toast("恢复失败（写盘没成功）"); return; }
                trash.remove(it.id);
                toast("已恢复整条备忘");
                render();
            } catch (Exception e) {
                toast("恢复失败：" + e.getMessage());
            }
            return;
        }

        // 轮次 / 单条回答：必须找回原条目
        List<MemoStore.Memo> memos = store.load();
        MemoStore.Memo memo = null;
        for (MemoStore.Memo m : memos) if (m.id == it.memoId) { memo = m; break; }
        if (memo == null) {
            toast("原条目已经不在了，只剩这一条记录 —— 无法恢复");
            return;
        }

        if ("round".equals(it.kind)) {
            for (MemoStore.Round r : memo.rounds) {
                if (r.rid == it.rid) { toast("这一轮已经在条目里了"); return; }
            }
            MemoStore.Round r = new MemoStore.Round();
            r.rid = it.rid;
            r.text = it.roundText == null ? "" : it.roundText;
            r.created = it.roundCreated;
            memo.rounds.add(r);
            if (it.answers != null) memo.answers.addAll(it.answers);
            if (!store.save(memos)) { toast("恢复失败（写盘没成功）"); return; }
            trash.remove(it.id);
            toast("已恢复这一轮（连带 " + (it.answers == null ? 0 : it.answers.size()) + " 条回答）");
            render();
            return;
        }

        // 单条回答
        if (it.answer == null) { toast("这条记录没有内容，无法恢复"); return; }
        memo.answers.add(it.answer);
        if (!store.save(memos)) { toast("恢复失败（写盘没成功）"); return; }
        trash.remove(it.id);
        toast("已恢复这一条回答");
        render();
    }

    private void confirmPurge(final TrashStore.Item it) {
        UiComponents.dialog(this)
                .setTitle("彻底删除？")
                .setMessage("删掉就找不回来了。")
                .setPositiveButton("删除", (d, w) -> {
                    trash.remove(it.id);
                    toast("已彻底删除");
                    render();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
