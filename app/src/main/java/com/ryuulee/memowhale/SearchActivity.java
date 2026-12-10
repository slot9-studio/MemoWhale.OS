package com.ryuulee.memowhale;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ryuulee.memowhale.ui.PixelArt;
import com.ryuulee.memowhale.ui.PixelTransition;
import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiComponents;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

import java.util.List;

/** 搜索（面板五）。→ SearchOps 负责找，这里负责输入与结果。 */
public class SearchActivity extends Activity {

    private SkinPack sp;
    private EditText input;
    private LinearLayout resultBox;
    private TextView hint;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        buildUi();
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));
        if (sp.ambientGlow && sp.ambientGlowAlpha > 0) {
            root.addView(new PixelArt.AmbientNeonGlowView(this, sp), new FrameLayout.LayoutParams(-1, -1));
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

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
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, dp(36));
        blp.setMargins(0, 0, dp(10), 0);
        bar.addView(back, blp);

        TextView title = new TextView(this);
        title.setText("搜索");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 2);
        bar.addView(title);
        TextView badge = UiComponents.techBadge(this, sp, "SEARCH // LOCAL",
                sp.accentAlt, sp.softTint(sp.accentAlt), sp.accentAlt);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.setMargins(dp(10), 0, 0, 0);
        bar.addView(badge, glp);
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout pad = new LinearLayout(this);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setPadding(dp(14), dp(12), dp(14), dp(8));

        input = new EditText(this);
        input.setHint("搜备忘、圆桌（标题 / 提问 / 回答 / 结论）");
        input.setSingleLine(true);
        input.setTextSize(sp.bodySize);
        UiTheme.applyTypeface(input, sp, false);
        input.setTextColor(sp.text);
        UiComponents.styleEditText(input, this, sp.accent);
        input.setPadding(dp(10), dp(8), dp(10), dp(8));
        pad.addView(input, new LinearLayout.LayoutParams(-1, dp(46)));

        hint = new TextView(this);
        hint.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(hint, sp, false);
        hint.setTextColor(sp.textMuted);
        hint.setPadding(0, dp(8), 0, 0);
        hint.setText("输入就开始搜（纯本地，不走网络）");
        pad.addView(hint, new LinearLayout.LayoutParams(-1, -2));
        col.addView(pad, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sc = new ScrollView(this);
        resultBox = new LinearLayout(this);
        resultBox.setOrientation(LinearLayout.VERTICAL);
        resultBox.setPadding(dp(14), dp(4), dp(14), dp(22));
        sc.addView(resultBox);
        col.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
        col.addView(BottomBar.build(this, BottomBar.TOOLBOX), new LinearLayout.LayoutParams(-1, -2));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        PixelTransition.playIfNeeded(this);

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { render(s.toString()); }
        });
        render("");
        input.requestFocus();
    }

    private void render(String q) {
        resultBox.removeAllViews();
        if (q == null || q.trim().isEmpty()) {
            hint.setText("输入就开始搜（纯本地，不走网络）");
            return;
        }
        List<SearchOps.Hit> hits = SearchOps.search(this, q);
        hint.setText("命中 " + hits.size() + " 条");
        if (hits.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("没找到。换个词试试？");
            empty.setTextSize(sp.metaSize);
            UiTheme.applyTypeface(empty, sp, false);
            empty.setTextColor(sp.textMuted);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(30), 0, 0);
            resultBox.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        for (final SearchOps.Hit h : hits) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.borderStrong(), sp.accentAlt));
            card.setPadding(dp(12), dp(10), dp(12), dp(10));
            card.setClickable(true);
            card.setFocusable(true);

            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView kindTag = UiComponents.techBadge(this, sp,
                    "memo".equals(h.kind) ? "备忘" : "圆桌",
                    sp.accentAlt, sp.softTint(sp.accentAlt), sp.accentAlt);
            head.addView(kindTag);
            TextView whereTag = UiComponents.techBadge(this, sp, h.where,
                    sp.textMuted, sp.softTint(sp.textMuted), sp.borderStrong());
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-2, -2);
            wlp.setMargins(dp(6), 0, 0, 0);
            head.addView(whereTag, wlp);
            card.addView(head, new LinearLayout.LayoutParams(-1, -2));

            TextView t = new TextView(this);
            t.setText(h.title);
            t.setTextSize(sp.bodySize);
            UiTheme.applyTypeface(t, sp, true);
            t.setTextColor(sp.text);
            t.setPadding(0, dp(7), 0, dp(3));
            card.addView(t, new LinearLayout.LayoutParams(-1, -2));

            TextView s = new TextView(this);
            s.setText(h.snippet);
            s.setTextSize(sp.metaSize);
            UiTheme.applyTypeface(s, sp, false);
            s.setTextColor(sp.textMuted);
            card.addView(s, new LinearLayout.LayoutParams(-1, -2));

            card.setOnClickListener(v -> {
                if ("memo".equals(h.kind)) {
                    Intent i = new Intent(this, DetailActivity.class);
                    i.putExtra("id", h.id);
                    startActivity(i);
                } else {
                    Intent i = new Intent(this, CircleDetailActivity.class);
                    i.putExtra(CircleDetailActivity.EXTRA_ID, h.id);
                    startActivity(i);
                }
            });

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.setMargins(0, 0, 0, dp(10));
            resultBox.addView(card, clp);
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
