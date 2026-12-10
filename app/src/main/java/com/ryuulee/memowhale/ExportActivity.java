package com.ryuulee.memowhale;

import android.app.Activity;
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

import java.util.List;

/** 导出成文本（面板五，B2）：把一条备忘 / 一场圆桌导出成 .md 到「下载/MemoWhale」。 */
public class ExportActivity extends Activity {

    private SkinPack sp;
    private LinearLayout listBox;
    private TextView status;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        buildUi();
        render();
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
        title.setText("导出文本");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 2);
        bar.addView(title);
        TextView badge = UiComponents.techBadge(this, sp, "EXPORT // MD",
                sp.accentAlt, sp.softTint(sp.accentAlt), sp.accentAlt);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.setMargins(dp(10), 0, 0, 0);
        bar.addView(badge, glp);
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sc = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(22));

        TextView intro = new TextView(this);
        intro.setText("点右边的「导出」把这篇文章存成 .md，落到「下载/MemoWhale」。"
                + "\n备忘导出每一轮原文与回答；圆桌导出主题、追问与结论。");
        intro.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(intro, sp, false);
        intro.setTextColor(sp.textMuted);
        box.addView(intro, new LinearLayout.LayoutParams(-1, -2));

        status = new TextView(this);
        status.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(status, sp, false);
        status.setTextColor(sp.text);
        status.setPadding(0, dp(10), 0, dp(10));
        box.addView(status, new LinearLayout.LayoutParams(-1, -2));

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

    private void render() {
        listBox.removeAllViews();
        List<MemoStore.Memo> memos = new MemoStore(this).load();
        List<MeetingStore.Meeting> circles = new MeetingStore(this).load();

        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(-1, -2);
        headLp.setMargins(0, dp(6), 0, dp(6));

        listBox.addView(UiComponents.sectionHeader(this, sp, "备忘", "MEMO", sp.accentAlt), headLp);
        if (memos.isEmpty()) listBox.addView(emptyLine("还没有备忘"), headLp);
        for (final MemoStore.Memo m : memos) {
            listBox.addView(row("备忘", CardOps.displayName(m), () -> {
                String msg = ExportOps.export(this, CardOps.displayName(m), ExportOps.memoToMarkdown(m));
                status.setText(msg);
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            }), cardLp());
        }

        listBox.addView(UiComponents.sectionHeader(this, sp, "圆桌", "CIRCLE", sp.accent), headLp);
        if (circles.isEmpty()) listBox.addView(emptyLine("还没有圆桌"), headLp);
        for (final MeetingStore.Meeting m : circles) {
            listBox.addView(row("圆桌", CardOps.displayName(m), () -> {
                String msg = ExportOps.export(this, CardOps.displayName(m), ExportOps.circleToMarkdown(m));
                status.setText(msg);
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            }), cardLp());
        }
    }

    private TextView emptyLine(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(t, sp, false);
        t.setTextColor(sp.textMuted);
        t.setPadding(dp(4), dp(2), 0, dp(8));
        return t;
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(8));
        return lp;
    }

    private LinearLayout row(String kind, String title, final Runnable onExport) {
        int accent = "备忘".equals(kind) ? sp.accentAlt : sp.accent;
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.borderStrong(), accent));
        card.setPadding(dp(12), dp(11), dp(12), dp(11));

        TextView t = new TextView(this);
        t.setText((title == null || title.isEmpty()) ? "（无标题）" : title);
        t.setTextSize(sp.metaSize + 1f);
        t.setSingleLine(true);
        UiTheme.applyTypeface(t, sp, false);
        t.setTextColor(sp.text);
        card.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));

        Button b = new Button(this);
        b.setText("导出");
        b.setAllCaps(false);
        b.setSingleLine(true);
        b.setStateListAnimator(null);
        b.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(b, sp, true);
        b.setTextColor(sp.text);
        b.setBackground(PixelArt.pixelButton(this, sp, sp.softTint(accent),
                accent, SkinPack.withAlpha(accent, 0x33), sp.neutralPressed(), true));
        b.setOnClickListener(v -> onExport.run());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(64), dp(34));
        blp.setMargins(dp(10), 0, 0, 0);
        card.addView(b, blp);
        return card;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
