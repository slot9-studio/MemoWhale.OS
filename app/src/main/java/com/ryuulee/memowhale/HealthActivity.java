package com.ryuulee.memowhale;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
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

/** 数据自检（面板五，B5）：把 store / 画篓子 / 文件夹归属 / AUTO 全扫一遍，只读不改。 */
public class HealthActivity extends Activity {

    private SkinPack sp;
    private LinearLayout listBox;
    private TextView summary;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        buildUi();
        runCheck();
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));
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
        title.setText("自检");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 2);
        bar.addView(title);
        TextView badge = UiComponents.techBadge(this, sp, "HEALTH // READONLY",
                sp.ok, sp.softTint(sp.ok), sp.ok);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.setMargins(dp(10), 0, 0, 0);
        bar.addView(badge, glp);

        Button again = new Button(this);
        again.setText("[ 再查一次 ]");
        again.setAllCaps(false);
        again.setStateListAnimator(null);
        again.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(again, sp, true);
        again.setTextColor(sp.text);
        again.setBackground(PixelArt.pixelButton(this, sp, sp.softTint(sp.accent),
                sp.accent, SkinPack.withAlpha(sp.accent, 0x33), sp.neutralPressed(), true));
        again.setOnClickListener(v -> runCheck());
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-2, dp(34));
        alp.setMargins(dp(8), 0, 0, 0);
        bar.addView(again, alp);
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sc = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(22));

        summary = new TextView(this);
        summary.setTextSize(sp.bodySize);
        UiTheme.applyTypeface(summary, sp, true);
        summary.setPadding(0, 0, 0, dp(12));
        box.addView(summary, new LinearLayout.LayoutParams(-1, -2));

        TextView intro = new TextView(this);
        intro.setText("只读检查：坏的能看出来，但不会改你任何数据。");
        intro.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(intro, sp, false);
        intro.setTextColor(sp.textMuted);
        intro.setPadding(0, 0, 0, dp(10));
        box.addView(intro, new LinearLayout.LayoutParams(-1, -2));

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

    private void runCheck() {
        List<HealthCheck.Item> items = HealthCheck.run(this);
        int ok = 0, warn = 0, fail = 0;
        for (HealthCheck.Item it : items) {
            if (it.level == HealthCheck.FAIL) fail++;
            else if (it.level == HealthCheck.WARN) warn++;
            else ok++;
        }
        if (fail > 0) {
            summary.setText("✕ " + fail + " 项出错 · ⚠ " + warn + " 项注意 · ✓ " + ok + " 项正常");
            summary.setTextColor(sp.err);
        } else if (warn > 0) {
            summary.setText("⚠ " + warn + " 项注意 · ✓ " + ok + " 项正常");
            summary.setTextColor(sp.warn);
        } else {
            summary.setText("✓ 全部 " + ok + " 项正常");
            summary.setTextColor(sp.ok);
        }

        listBox.removeAllViews();
        for (HealthCheck.Item it : items) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            int accent = it.level == HealthCheck.FAIL ? sp.err
                    : it.level == HealthCheck.WARN ? sp.warn : sp.ok;
            card.setBackground(PixelArt.pixelCard(this, sp, sp.surface, accent, 0));
            card.setPadding(dp(12), dp(10), dp(12), dp(10));

            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView mark = UiComponents.techBadge(this, sp,
                    it.level == HealthCheck.FAIL ? "出错" : it.level == HealthCheck.WARN ? "注意" : "正常",
                    accent, sp.softTint(accent), accent);
            head.addView(mark);
            TextView t = new TextView(this);
            t.setText(it.title);
            t.setTextSize(sp.bodySize - 1f);
            UiTheme.applyTypeface(t, sp, true);
            t.setTextColor(sp.text);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
            tlp.setMargins(dp(8), 0, 0, 0);
            head.addView(t, tlp);
            card.addView(head, new LinearLayout.LayoutParams(-1, -2));

            TextView d = new TextView(this);
            d.setText(it.detail);
            d.setTextSize(sp.metaSize);
            UiTheme.applyTypeface(d, sp, false);
            d.setTextColor(sp.textMuted);
            d.setPadding(0, dp(6), 0, 0);
            card.addView(d, new LinearLayout.LayoutParams(-1, -2));

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.setMargins(0, 0, 0, dp(8));
            listBox.addView(card, clp);
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
