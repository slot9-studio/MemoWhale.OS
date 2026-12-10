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

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 圆桌账单（面板五，B4）：每场会问了几次、DS 用几次、补位几次。 */
public class BillActivity extends Activity {

    private SkinPack sp;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        buildUi();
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
        title.setText("圆桌账单");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 2);
        bar.addView(title);
        TextView badge = UiComponents.techBadge(this, sp, "BILL // QUOTA",
                sp.warn, sp.softTint(sp.warn), sp.warn);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.setMargins(dp(10), 0, 0, 0);
        bar.addView(badge, glp);
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sc = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(22));

        TextView intro = new TextView(this);
        intro.setText("每场会议结束后记一次：各家被问了几次、DS 用了几次、补位几次。"
                + "\n（4053 之前的老圆桌没有记录，会显示「没有记录账单」）");
        intro.setTextSize(sp.metaSize);
        intro.setLineSpacing(dp(2), 1f);
        intro.setPadding(0, 0, 0, dp(12));
        UiTheme.applyTypeface(intro, sp, false);
        intro.setTextColor(sp.textMuted);
        box.addView(intro, new LinearLayout.LayoutParams(-1, -2));

        List<MeetingStore.Meeting> all = new MeetingStore(this).load();
        if (all.isEmpty()) {
            TextView e = new TextView(this);
            e.setText("还没有圆桌");
            e.setTextSize(sp.metaSize);
            UiTheme.applyTypeface(e, sp, false);
            e.setTextColor(sp.textMuted);
            e.setPadding(0, dp(16), 0, 0);
            box.addView(e, new LinearLayout.LayoutParams(-1, -2));
        }
        SimpleDateFormat f = new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA);
        for (MeetingStore.Meeting m : all) {
            boolean empty = (m.bill == null || m.bill.trim().isEmpty());
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(PixelArt.pixelCard(this, sp, sp.surface,
                    empty ? sp.borderStrong() : sp.warn, empty ? 0 : sp.accentAlt));
            card.setPadding(dp(12), dp(11), dp(12), dp(11));

            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);

            TextView t = new TextView(this);
            t.setText(CardOps.displayName(m));
            t.setTextSize(sp.bodySize);
            t.setSingleLine(true);
            UiTheme.applyTypeface(t, sp, true);
            t.setTextColor(sp.text);
            head.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView time = new TextView(this);
            time.setText(f.format(new Date(m.created)));
            time.setTextSize(sp.metaSize - 1f);
            time.setSingleLine(true);
            UiTheme.applyTypeface(time, sp, false);
            time.setTextColor(sp.textMuted);
            LinearLayout.LayoutParams tmlp = new LinearLayout.LayoutParams(-2, -2);
            tmlp.setMargins(dp(8), 0, 0, 0);
            head.addView(time, tmlp);
            card.addView(head, new LinearLayout.LayoutParams(-1, -2));

            TextView bill = new TextView(this);
            bill.setText(ExportOps.billHuman(m.bill));
            bill.setTextSize(sp.metaSize);
            bill.setLineSpacing(dp(2), 1f);
            UiTheme.applyTypeface(bill, sp, false);
            bill.setTextColor(empty ? sp.textMuted : sp.warn);
            bill.setPadding(0, dp(8), 0, 0);
            card.addView(bill, new LinearLayout.LayoutParams(-1, -2));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, 0, 0, dp(10));
            box.addView(card, lp);
        }

        sc.addView(box);
        col.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
        col.addView(BottomBar.build(this, BottomBar.TOOLBOX), new LinearLayout.LayoutParams(-1, -2));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        PixelTransition.playIfNeeded(this);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
