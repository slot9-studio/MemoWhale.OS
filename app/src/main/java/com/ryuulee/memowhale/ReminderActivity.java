package com.ryuulee.memowhale;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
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

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 提醒（面板五 · B3 · REMIND.BELL）：
 * 给任意备忘定一个本地时间点，到点走 {@link ReminderScheduler}（非精确闹钟）弹通知，点通知直达那条备忘。
 * 视觉全面接入星夜像素拼布风格（含像素备忘选择弹窗 + 一体化像素日期/时间选择器，告别系统灰底弹窗）。
 */
public class ReminderActivity extends Activity {

    private static final int REQ_NOTIFY = 551;

    private SkinPack sp;
    private LinearLayout listBox;
    private TextView summaryBanner;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);
        buildUi();
        render();
    }

    @Override protected void onResume() {
        super.onResume();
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

        // ---- 顶栏 ----
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(10), dp(10), dp(12), dp(10));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        Button back = new Button(this);
        back.setText("‹ 返回");
        back.setSingleLine(true);
        back.setTextSize(sp.monoSize);
        UiComponents.styleBarButton(back, this, sp, sp.borderStrong(), sp.text);
        back.setPadding(dp(4), 0, dp(4), 0);
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(66), dp(34));
        blp.setMargins(0, 0, dp(8), 0);
        bar.addView(back, blp);

        TextView title = new TextView(this);
        title.setText("提醒");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 2);
        bar.addView(title);

        TextView badge = UiComponents.techBadge(this, sp, "REMIND.BELL",
                0xFFFDE047, 0x33FDE047, 0xFFFDE047);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.setMargins(dp(8), 0, 0, 0);
        bar.addView(badge, glp);

        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        Button add = new Button(this);
        add.setText("＋ 设提醒");
        add.setAllCaps(false);
        add.setSingleLine(true);
        add.setStateListAnimator(null);
        add.setTextSize(12f);
        UiTheme.applyTypeface(add, sp, true);
        add.setTextColor(0xFF0B1120);
        add.setPadding(dp(10), 0, dp(10), 0);
        add.setBackground(PixelArt.pixelCard(this, sp, 0xFF5EEAD4, 0xFFF5F2FF, 0xFFFDE047));
        add.setOnClickListener(v -> pickMemo());
        bar.addView(add, new LinearLayout.LayoutParams(-2, dp(34)));

        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        // ---- 顶部状态摘要条 ----
        summaryBanner = new TextView(this);
        summaryBanner.setTextSize(11.5f);
        summaryBanner.setTextColor(0xFF9AF6E6);
        summaryBanner.setBackgroundColor(0xB8141028);
        summaryBanner.setPadding(dp(14), dp(8), dp(14), dp(8));
        UiTheme.applyTypeface(summaryBanner, sp, true);
        col.addView(summaryBanner, new LinearLayout.LayoutParams(-1, -2));

        // ---- 列表区 ----
        ScrollView sc = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(22));

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(listBox, new LinearLayout.LayoutParams(-1, -2));

        sc.addView(box, new FrameLayout.LayoutParams(-1, -2));
        col.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f));
        col.addView(BottomBar.build(this, BottomBar.TOOLBOX), new LinearLayout.LayoutParams(-1, -2));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        PixelTransition.playIfNeeded(this);
    }

    private void render() {
        if (listBox == null) return;
        listBox.removeAllViews();
        List<ReminderStore.Item> all = ReminderStore.list(this);
        long now = System.currentTimeMillis();
        SimpleDateFormat fmt = new SimpleDateFormat("M月d日 (E) HH:mm", Locale.CHINA);

        int pending = 0;
        for (ReminderStore.Item it : all) {
            if (!it.done && it.at > now) pending++;
        }

        if (all.isEmpty()) {
            summaryBanner.setText("🔔 共 0 条提醒  ·  到点弹出通知，点通知直达那条备忘");
            addEmptyStateCard();
            return;
        }

        summaryBanner.setText("🔔 共 " + all.size() + " 条提醒  ·  ⏳ 未到点 " + pending + " 条  ·  本地存储 reminders.json");

        for (final ReminderStore.Item it : all) {
            boolean active = !it.done && it.at > now;
            int borderCol = active ? 0xFF5EEAD4 : 0xFF475569;
            int glowCol   = active ? 0xFFFDE047 : 0;
            int fillCol   = active ? 0xEE1A1536 : 0xCC131126;

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(PixelArt.pixelCard(this, sp, fillCol, borderCol, glowCol));
            card.setPadding(dp(12), dp(11), dp(12), dp(11));

            // 顶行：时间徽章 + 状态倒计时
            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);

            TextView when = UiComponents.techBadge(this, sp,
                    "⏰ " + fmt.format(new Date(it.at)),
                    active ? 0xFFFDE047 : 0xFF94A3B8,
                    active ? 0x33FDE047 : 0x22475569,
                    active ? 0xFFFDE047 : 0xFF64748B);
            head.addView(when);

            TextView st = new TextView(this);
            st.setText(it.done ? "✅ 已提醒" : (active ? "⏳ " + formatRemaining(it.at - now) : "⌛ 已过点"));
            st.setTextSize(11f);
            st.setGravity(Gravity.END);
            UiTheme.applyTypeface(st, sp, active);
            st.setTextColor(active ? 0xFF5EEAD4 : 0xFF94A3B8);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, -2, 1f);
            slp.setMargins(dp(8), 0, 0, 0);
            head.addView(st, slp);
            card.addView(head, new LinearLayout.LayoutParams(-1, -2));

            // 中行：关联备忘标题
            TextView t = new TextView(this);
            t.setText(it.title == null || it.title.isEmpty() ? "（无标题备忘）" : it.title);
            t.setTextSize(14f);
            t.setMaxLines(2);
            UiTheme.applyTypeface(t, sp, true);
            t.setTextColor(active ? 0xFFF5F2FF : 0xFFCBD5E1);
            t.setPadding(0, dp(8), 0, dp(10));
            card.addView(t, new LinearLayout.LayoutParams(-1, -2));

            // 底行：直达备忘 + 取消提醒 双按钮
            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);

            if (it.memoId > 0) {
                Button open = new Button(this);
                open.setText("📄 查看备忘");
                open.setAllCaps(false);
                open.setSingleLine(true);
                open.setStateListAnimator(null);
                open.setTextSize(11.5f);
                UiTheme.applyTypeface(open, sp, true);
                open.setTextColor(0xFFE0E7FF);
                open.setBackground(PixelArt.pixelCard(this, sp, 0xCC241C47, 0xFFA78BFA, 0));
                open.setOnClickListener(v -> {
                    Intent i = new Intent(ReminderActivity.this, DetailActivity.class);
                    i.putExtra("id", it.memoId);
                    startActivity(i);
                });
                LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, dp(34), 1f);
                olp.setMargins(0, 0, dp(8), 0);
                actions.addView(open, olp);
            }

            Button del = new Button(this);
            del.setText("✕ 取消提醒");
            del.setAllCaps(false);
            del.setSingleLine(true);
            del.setStateListAnimator(null);
            del.setTextSize(11.5f);
            UiTheme.applyTypeface(del, sp, true);
            del.setTextColor(0xFFFDA4AF);
            del.setBackground(PixelArt.pixelCard(this, sp, 0xCC2B1222, 0xFFF43F5E, 0));
            del.setOnClickListener(v -> {
                ReminderScheduler.cancel(this, it.id);
                ReminderStore.remove(this, it.id);
                Toast.makeText(this, "已取消这条提醒", Toast.LENGTH_SHORT).show();
                render();
            });
            actions.addView(del, new LinearLayout.LayoutParams(0, dp(34), 1f));
            card.addView(actions, new LinearLayout.LayoutParams(-1, -2));

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.setMargins(0, 0, 0, dp(10));
            listBox.addView(card, clp);
        }
    }

    private void addEmptyStateCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(PixelArt.pixelCard(this, sp, 0xEE181430, 0xFF5EEAD4, 0xFFF472B6));
        card.setPadding(dp(18), dp(22), dp(18), dp(20));

        TextView icon = new TextView(this);
        icon.setText("🔔");
        icon.setTextSize(32f);
        card.addView(icon);

        TextView heading = new TextView(this);
        heading.setText("暂时还没有定好的闹钟提醒");
        heading.setTextSize(14f);
        heading.setTextColor(0xFFF5F2FF);
        heading.setPadding(0, dp(8), 0, dp(6));
        UiTheme.applyTypeface(heading, sp, true);
        card.addView(heading);

        TextView sub = new TextView(this);
        sub.setText("选一条备忘并挑个时间点，到点会在通知栏响铃提醒；点通知直接打开那条备忘，无需联网也不烧额度。");
        sub.setTextSize(11.5f);
        sub.setLineSpacing(dp(3), 1f);
        sub.setGravity(Gravity.CENTER);
        sub.setTextColor(0xFFA5B4FC);
        sub.setPadding(0, 0, 0, dp(14));
        UiTheme.applyTypeface(sub, sp, false);
        card.addView(sub, new LinearLayout.LayoutParams(-1, -2));

        Button cta = new Button(this);
        cta.setText("🔔 选一条备忘设提醒");
        cta.setAllCaps(false);
        cta.setStateListAnimator(null);
        cta.setTextSize(12.5f);
        UiTheme.applyTypeface(cta, sp, true);
        cta.setTextColor(0xFF0B1120);
        cta.setBackground(PixelArt.pixelCard(this, sp, 0xFF5EEAD4, 0xFFF5F2FF, 0xFFFDE047));
        cta.setOnClickListener(v -> pickMemo());
        card.addView(cta, new LinearLayout.LayoutParams(-1, dp(40)));

        listBox.addView(card, new LinearLayout.LayoutParams(-1, -2));
    }

    /** 第一步：像素涂鸦拼布弹窗选一条备忘（标题统一经 CardOps.displayName）。 */
    private void pickMemo() {
        final List<MemoStore.Memo> memos = new MemoStore(this).load();
        if (memos.isEmpty()) {
            Toast.makeText(this, "还没有备忘，先记一条再来设提醒", Toast.LENGTH_LONG).show();
            return;
        }

        LinearLayout modal = new LinearLayout(this);
        modal.setOrientation(LinearLayout.VERTICAL);
        modal.setBackground(PixelArt.pixelCard(this, sp, 0xF5151029, 0xFF5EEAD4, 0xFFF472B6));
        modal.setPadding(dp(14), dp(14), dp(14), dp(12));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView hTitle = new TextView(this);
        hTitle.setText("📌 给哪条备忘设提醒？");
        hTitle.setTextSize(14f);
        hTitle.setTextColor(0xFFFDE047);
        UiTheme.applyTypeface(hTitle, sp, true);
        header.addView(hTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        header.addView(UiComponents.techBadge(this, sp, "STEP 1/2", 0xFF5EEAD4, 0x335EEAD4, 0xFF5EEAD4));
        modal.addView(header, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sc = new ScrollView(this);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(0, dp(10), 0, dp(4));

        final AlertDialog dlg = buildPixelDialog(modal);

        for (final MemoStore.Memo m : memos) {
            String name = CardOps.displayName(m);
            if (name.length() > 26) name = name.substring(0, 26) + "…";

            TextView row = new TextView(this);
            row.setText("▸ " + name);
            row.setTextSize(12.5f);
            row.setTextColor(0xFFF5F2FF);
            row.setSingleLine(true);
            UiTheme.applyTypeface(row, sp, false);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(PixelArt.pixelCard(this, sp, 0xDD1E183D, 0xFF4C3F82, 0));
            row.setClickable(true);
            row.setOnClickListener(v -> {
                dlg.dismiss();
                pickDateTimePixel(m);
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.setMargins(0, 0, 0, dp(7));
            rows.addView(row, rlp);
        }

        sc.addView(rows, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(-1, Math.min(dp(320), dp(memos.size() * 48 + 20)));
        modal.addView(sc, sclp);

        Button cancel = new Button(this);
        cancel.setText("取消");
        cancel.setAllCaps(false);
        cancel.setStateListAnimator(null);
        cancel.setTextSize(12f);
        UiTheme.applyTypeface(cancel, sp, true);
        cancel.setTextColor(0xFFCBD5E1);
        cancel.setBackground(PixelArt.pixelCard(this, sp, 0xCC1E1B36, 0xFF64748B, 0));
        cancel.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, dp(36));
        clp.setMargins(0, dp(6), 0, 0);
        modal.addView(cancel, clp);

        dlg.show();
    }

    /** 第二步：一体化像素涂鸦拼布日期 & 时间选择器（含快捷预设 + 精准像素步进器）。 */
    private void pickDateTimePixel(final MemoStore.Memo memo) {
        final Calendar cal = Calendar.getInstance();
        cal.add(Calendar.HOUR_OF_DAY, 1);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);

        final int[] dayOffset = { 0 };
        final Calendar todayStart = Calendar.getInstance();
        todayStart.set(Calendar.HOUR_OF_DAY, 0);
        todayStart.set(Calendar.MINUTE, 0);
        todayStart.set(Calendar.SECOND, 0);
        todayStart.set(Calendar.MILLISECOND, 0);
        // 若 +1 小时跨过零点，dayOffset 自动设为 1
        if (cal.get(Calendar.DAY_OF_YEAR) != todayStart.get(Calendar.DAY_OF_YEAR)
                || cal.get(Calendar.YEAR) != todayStart.get(Calendar.YEAR)) {
            dayOffset[0] = 1;
        }
        final int[] hour = { cal.get(Calendar.HOUR_OF_DAY) };
        final int[] minute = { cal.get(Calendar.MINUTE) };

        LinearLayout modal = new LinearLayout(this);
        modal.setOrientation(LinearLayout.VERTICAL);
        modal.setBackground(PixelArt.pixelCard(this, sp, 0xF5151029, 0xFFF472B6, 0xFF5EEAD4));
        modal.setPadding(dp(14), dp(14), dp(14), dp(12));

        // 标题行
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView hTitle = new TextView(this);
        hTitle.setText("⏰ 选择提醒时间");
        hTitle.setTextSize(14.5f);
        hTitle.setTextColor(0xFFFDE047);
        UiTheme.applyTypeface(hTitle, sp, true);
        header.addView(hTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        header.addView(UiComponents.techBadge(this, sp, "STEP 2/2", 0xFFF472B6, 0x33F472B6, 0xFFF472B6));
        modal.addView(header, new LinearLayout.LayoutParams(-1, -2));

        // 目标备忘胶囊
        String memoName = CardOps.displayName(memo);
        if (memoName.length() > 24) memoName = memoName.substring(0, 24) + "…";
        TextView memoPill = new TextView(this);
        memoPill.setText("📌 " + memoName);
        memoPill.setTextSize(11.5f);
        memoPill.setSingleLine(true);
        memoPill.setTextColor(0xFFC4B5FD);
        memoPill.setBackground(PixelArt.pixelCard(this, sp, 0xCC1E183D, 0xFF4C3F82, 0));
        memoPill.setPadding(dp(10), dp(6), dp(10), dp(6));
        UiTheme.applyTypeface(memoPill, sp, false);
        LinearLayout.LayoutParams mplp = new LinearLayout.LayoutParams(-1, -2);
        mplp.setMargins(0, dp(8), 0, dp(10));
        modal.addView(memoPill, mplp);

        final TextView dayLabel = new TextView(this);
        final TextView hourLabel = new TextView(this);
        final TextView minLabel = new TextView(this);
        final TextView previewTv = new TextView(this);

        final Runnable refreshPreview = () -> {
            Calendar target = buildTargetCalendar(todayStart, dayOffset[0], hour[0], minute[0]);
            String prefix = dayOffset[0] == 0 ? "今天" : (dayOffset[0] == 1 ? "明天" : (dayOffset[0] == 2 ? "后天" : "+" + dayOffset[0] + "天"));
            String dateStr = new SimpleDateFormat("M月d日 (E)", Locale.CHINA).format(target.getTime());
            dayLabel.setText(prefix + " · " + dateStr);
            hourLabel.setText(String.format(Locale.US, "%02d 时", hour[0]));
            minLabel.setText(String.format(Locale.US, "%02d 分", minute[0]));

            long diff = target.getTimeInMillis() - System.currentTimeMillis();
            String full = new SimpleDateFormat("M月d日 (E) HH:mm", Locale.CHINA).format(target.getTime());
            if (diff <= 0) {
                previewTv.setText("⚠ " + full + "（已过去，请调晚一点）");
                previewTv.setTextColor(0xFFFDA4AF);
            } else {
                previewTv.setText("✨ 将定于 " + full + "（" + formatRemaining(diff) + "）");
                previewTv.setTextColor(0xFF5EEAD4);
            }
        };

        // 快捷预设行：30分后 / 1小时后 / 今晚21:00 / 明早09:00
        LinearLayout presets = new LinearLayout(this);
        presets.setOrientation(LinearLayout.HORIZONTAL);
        String[] pNames = { "30分后", "1小时后", "今晚21:00", "明早09:00" };
        for (int i = 0; i < pNames.length; i++) {
            final int idx = i;
            TextView chip = new TextView(this);
            chip.setText(pNames[i]);
            chip.setTextSize(10.5f);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            UiTheme.applyTypeface(chip, sp, true);
            chip.setTextColor(0xFF9AF6E6);
            chip.setPadding(dp(4), dp(6), dp(4), dp(6));
            chip.setBackground(PixelArt.pixelCard(this, sp, 0xCC19273D, 0xFF38BDF8, 0));
            chip.setClickable(true);
            chip.setOnClickListener(v -> {
                Calendar nowC = Calendar.getInstance();
                if (idx == 0) {
                    nowC.add(Calendar.MINUTE, 30);
                    applyCalendarToState(todayStart, nowC, dayOffset, hour, minute);
                } else if (idx == 1) {
                    nowC.add(Calendar.HOUR_OF_DAY, 1);
                    applyCalendarToState(todayStart, nowC, dayOffset, hour, minute);
                } else if (idx == 2) {
                    dayOffset[0] = (nowC.get(Calendar.HOUR_OF_DAY) >= 21) ? 1 : 0;
                    hour[0] = 21;
                    minute[0] = 0;
                } else {
                    dayOffset[0] = 1;
                    hour[0] = 9;
                    minute[0] = 0;
                }
                refreshPreview.run();
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i < pNames.length - 1) clp.setMargins(0, 0, dp(5), 0);
            presets.addView(chip, clp);
        }
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(-1, -2);
        prlp.setMargins(0, 0, 0, dp(10));
        modal.addView(presets, prlp);

        // 日期步进条
        modal.addView(buildStepperRow("日期", dayLabel,
                new String[]{ "‹ 前一天", "后一天 ›" },
                new Runnable[]{
                        () -> { if (dayOffset[0] > 0) { dayOffset[0]--; refreshPreview.run(); } },
                        () -> { if (dayOffset[0] < 365) { dayOffset[0]++; refreshPreview.run(); } }
                }));

        // 小时步进条
        modal.addView(buildStepperRow("小时", hourLabel,
                new String[]{ "−1时", "+1时" },
                new Runnable[]{
                        () -> { hour[0] = (hour[0] + 23) % 24; refreshPreview.run(); },
                        () -> { hour[0] = (hour[0] + 1) % 24; refreshPreview.run(); }
                }));

        // 分钟步进条（支持 ±5分 与 ±1分）
        modal.addView(buildFourButtonStepperRow("分钟", minLabel,
                new String[]{ "−5", "−1", "+1", "+5" },
                new Runnable[]{
                        () -> { minute[0] = (minute[0] + 55) % 60; refreshPreview.run(); },
                        () -> { minute[0] = (minute[0] + 59) % 60; refreshPreview.run(); },
                        () -> { minute[0] = (minute[0] + 1) % 60; refreshPreview.run(); },
                        () -> { minute[0] = (minute[0] + 5) % 60; refreshPreview.run(); }
                }));

        // 实时预览条
        previewTv.setTextSize(11.5f);
        previewTv.setGravity(Gravity.CENTER);
        previewTv.setPadding(dp(8), dp(8), dp(8), dp(8));
        previewTv.setBackground(PixelArt.pixelCard(this, sp, 0xCC0F172A, 0xFF334155, 0));
        UiTheme.applyTypeface(previewTv, sp, true);
        LinearLayout.LayoutParams pvlp = new LinearLayout.LayoutParams(-1, -2);
        pvlp.setMargins(0, dp(4), 0, dp(10));
        modal.addView(previewTv, pvlp);

        refreshPreview.run();

        final AlertDialog dlg = buildPixelDialog(modal);

        // 底部双按钮：取消 + 确认设提醒
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);

        Button cancel = new Button(this);
        cancel.setText("取消");
        cancel.setAllCaps(false);
        cancel.setStateListAnimator(null);
        cancel.setTextSize(12f);
        UiTheme.applyTypeface(cancel, sp, true);
        cancel.setTextColor(0xFFCBD5E1);
        cancel.setBackground(PixelArt.pixelCard(this, sp, 0xCC1E1B36, 0xFF64748B, 0));
        cancel.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        clp.setMargins(0, 0, dp(8), 0);
        btns.addView(cancel, clp);

        Button ok = new Button(this);
        ok.setText("🔔 确认设提醒");
        ok.setAllCaps(false);
        ok.setStateListAnimator(null);
        ok.setTextSize(12.5f);
        UiTheme.applyTypeface(ok, sp, true);
        ok.setTextColor(0xFF0B1120);
        ok.setBackground(PixelArt.pixelCard(this, sp, 0xFF5EEAD4, 0xFFF5F2FF, 0xFFFDE047));
        ok.setOnClickListener(v -> {
            Calendar target = buildTargetCalendar(todayStart, dayOffset[0], hour[0], minute[0]);
            long at = target.getTimeInMillis();
            if (at <= System.currentTimeMillis()) {
                Toast.makeText(ReminderActivity.this, "这个时间已经过去了，调晚一点吧", Toast.LENGTH_SHORT).show();
                return;
            }
            dlg.dismiss();
            askNotifyPermissionIfNeeded();
            ReminderStore.Item it = ReminderStore.add(ReminderActivity.this, memo.id, CardOps.displayName(memo), at);
            ReminderScheduler.schedule(ReminderActivity.this, it);
            Toast.makeText(ReminderActivity.this, "已设提醒：" + new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)
                    .format(new Date(at)), Toast.LENGTH_SHORT).show();
            render();
        });
        btns.addView(ok, new LinearLayout.LayoutParams(0, dp(38), 1.4f));

        modal.addView(btns, new LinearLayout.LayoutParams(-1, -2));
        dlg.show();
    }

    private LinearLayout buildStepperRow(String label, TextView valTv, String[] btnTexts, Runnable[] actions) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(PixelArt.pixelCard(this, sp, 0xCC1B1636, 0xFF3E3568, 0));
        row.setPadding(dp(8), dp(6), dp(8), dp(6));

        TextView k = new TextView(this);
        k.setText(label);
        k.setTextSize(11f);
        k.setTextColor(0xFFA5B4FC);
        UiTheme.applyTypeface(k, sp, true);
        row.addView(k, new LinearLayout.LayoutParams(dp(34), -2));

        Button left = miniStepBtn(btnTexts[0], actions[0]);
        row.addView(left, new LinearLayout.LayoutParams(dp(64), dp(32)));

        valTv.setTextSize(12.5f);
        valTv.setGravity(Gravity.CENTER);
        valTv.setTextColor(0xFFF5F2FF);
        UiTheme.applyTypeface(valTv, sp, true);
        row.addView(valTv, new LinearLayout.LayoutParams(0, -2, 1f));

        Button right = miniStepBtn(btnTexts[1], actions[1]);
        row.addView(right, new LinearLayout.LayoutParams(dp(64), dp(32)));

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.setMargins(0, 0, 0, dp(7));
        row.setLayoutParams(rlp);
        return row;
    }

    private LinearLayout buildFourButtonStepperRow(String label, TextView valTv, String[] btnTexts, Runnable[] actions) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(PixelArt.pixelCard(this, sp, 0xCC1B1636, 0xFF3E3568, 0));
        row.setPadding(dp(8), dp(6), dp(8), dp(6));

        TextView k = new TextView(this);
        k.setText(label);
        k.setTextSize(11f);
        k.setTextColor(0xFFA5B4FC);
        UiTheme.applyTypeface(k, sp, true);
        row.addView(k, new LinearLayout.LayoutParams(dp(34), -2));

        LinearLayout.LayoutParams blp0 = new LinearLayout.LayoutParams(dp(38), dp(32));
        blp0.setMargins(0, 0, dp(4), 0);
        row.addView(miniStepBtn(btnTexts[0], actions[0]), blp0);
        row.addView(miniStepBtn(btnTexts[1], actions[1]), new LinearLayout.LayoutParams(dp(38), dp(32)));

        valTv.setTextSize(12.5f);
        valTv.setGravity(Gravity.CENTER);
        valTv.setTextColor(0xFFF5F2FF);
        UiTheme.applyTypeface(valTv, sp, true);
        row.addView(valTv, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(dp(38), dp(32));
        blp2.setMargins(0, 0, dp(4), 0);
        row.addView(miniStepBtn(btnTexts[2], actions[2]), blp2);
        row.addView(miniStepBtn(btnTexts[3], actions[3]), new LinearLayout.LayoutParams(dp(38), dp(32)));

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.setMargins(0, 0, 0, dp(7));
        row.setLayoutParams(rlp);
        return row;
    }

    private Button miniStepBtn(String text, final Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setSingleLine(true);
        b.setStateListAnimator(null);
        b.setTextSize(11f);
        b.setPadding(dp(2), 0, dp(2), 0);
        UiTheme.applyTypeface(b, sp, true);
        b.setTextColor(0xFFF5F2FF);
        b.setBackground(PixelArt.pixelCard(this, sp, 0xCC2A2054, 0xFFA78BFA, 0));
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private AlertDialog buildPixelDialog(View content) {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(12), dp(12), dp(12), dp(12));
        wrap.addView(content, new FrameLayout.LayoutParams(-1, -2));
        AlertDialog dlg = new AlertDialog.Builder(this).setView(wrap).create();
        Window w = dlg.getWindow();
        if (w != null) w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        return dlg;
    }

    private static Calendar buildTargetCalendar(Calendar todayStart, int dayOffset, int hour, int minute) {
        Calendar c = (Calendar) todayStart.clone();
        c.add(Calendar.DAY_OF_YEAR, dayOffset);
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, minute);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    private static void applyCalendarToState(Calendar todayStart, Calendar target,
                                             int[] dayOffset, int[] hour, int[] minute) {
        long diffDays = (target.getTimeInMillis() - todayStart.getTimeInMillis()) / (24L * 3600L * 1000L);
        dayOffset[0] = (int) Math.max(0, diffDays);
        hour[0] = target.get(Calendar.HOUR_OF_DAY);
        minute[0] = target.get(Calendar.MINUTE);
    }

    private static String formatRemaining(long ms) {
        long mins = Math.max(1, ms / 60000L);
        if (mins < 60) return "约 " + mins + " 分钟后";
        long hrs = mins / 60;
        long rem = mins % 60;
        if (hrs < 24) return rem == 0 ? "约 " + hrs + " 小时后" : "约 " + hrs + " 小时 " + rem + " 分后";
        long days = hrs / 24;
        long remH = hrs % 24;
        return remH == 0 ? "约 " + days + " 天后" : "约 " + days + " 天 " + remH + " 小时后";
    }

    private void askNotifyPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
                    requestPermissions(new String[]{ "android.permission.POST_NOTIFICATIONS" }, REQ_NOTIFY);
                }
            } catch (Throwable ignored) { }
        }
    }

    private int dp(int v) {
        return UiTheme.dp(this, v);
    }
}
