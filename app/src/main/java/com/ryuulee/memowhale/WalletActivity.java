package com.ryuulee.memowhale;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.ryuulee.memowhale.ui.PixelArt;
import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiComponents;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 钱包（2026-12-10 指挥官要求）：
 * <ul>
 *   <li>只记金额，不分类、不备注；</li>
 *   <li>配额口径可切 <b>日 / 周 / 月</b>，三者各存一份配额；</li>
 *   <li>周视图默认显示当前自然周（周一起），点某天看那天的明细；</li>
 *   <li>月视图给一张日历，格子上带当日花费，点进去看某一天。</li>
 * </ul>
 */
public class WalletActivity extends Activity {

    private SkinPack sp;
    private WalletStore store;

    private LinearLayout summaryBox;
    private LinearLayout periodBox;
    private LinearLayout listBox;
    private TextView periodTitle;

    /** 当前正在看的那一天（0 点时间戳），列表显示这一天的记录。 */
    private long selectedDay = WalletStore.dayStart(System.currentTimeMillis());
    /** 月视图当前翻到的那一月（1 号 0 点）。 */
    private long calendarMonth = WalletStore.monthStart(System.currentTimeMillis());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        store = new WalletStore(this);
        buildUi();
        refresh();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    // ---------------------------------------------------------------- 骨架

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // 顶栏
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
        title.setText("钱包");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 2);
        bar.addView(title);

        TextView badge = UiComponents.techBadge(this, sp, "WALLET // 记账",
                sp.ok, sp.softTint(sp.ok), sp.ok);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.setMargins(dp(10), 0, 0, 0);
        bar.addView(badge, glp);

        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));

        Button budgetBtn = new Button(this);
        budgetBtn.setText("配额");
        budgetBtn.setAllCaps(false);
        budgetBtn.setStateListAnimator(null);
        budgetBtn.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(budgetBtn, sp, true);
        budgetBtn.setTextColor(sp.text);
        budgetBtn.setBackground(PixelArt.pixelButton(this, sp, sp.inset(), sp.borderStrong(),
                SkinPack.withAlpha(sp.accentAlt, 0x22), sp.neutralPressed(), true));
        budgetBtn.setOnClickListener(v -> askBudget());
        bar.addView(budgetBtn, new LinearLayout.LayoutParams(-2, dp(34)));
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sc = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(14));

        summaryBox = new LinearLayout(this);
        summaryBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(summaryBox, new LinearLayout.LayoutParams(-1, -2));

        periodTitle = new TextView(this);
        periodTitle.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(periodTitle, sp, true);
        periodTitle.setTextColor(sp.textMuted);
        periodTitle.setPadding(dp(2), dp(14), dp(2), dp(6));
        box.addView(periodTitle);

        periodBox = new LinearLayout(this);
        periodBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(periodBox, new LinearLayout.LayoutParams(-1, -2));

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, -2);
        llp.setMargins(0, dp(10), 0, dp(8));
        box.addView(listBox, llp);

        sc.addView(box, new LinearLayout.LayoutParams(-1, -2));
        col.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f));

        // 底部
        LinearLayout bottom = new LinearLayout(this);
        bottom.setPadding(dp(14), dp(8), dp(14), dp(16));
        bottom.setBackgroundColor(SkinPack.withAlpha(sp.surfaceAlt, sp.isDark() ? 0xEE : 0xF7));
        Button add = new Button(this);
        add.setText("＋ 记一笔");
        add.setAllCaps(false);
        add.setStateListAnimator(null);
        add.setTextSize(sp.bodySize);
        UiTheme.applyTypeface(add, sp, true);
        add.setTextColor(sp.onAccent);
        add.setBackground(PixelArt.pixelButton(this, sp, sp.accent, sp.borderStrong(),
                SkinPack.withAlpha(sp.accent, 0x33), sp.neutralPressed(), true));
        add.setOnClickListener(v -> askAmount(null));
        bottom.addView(add, new LinearLayout.LayoutParams(-1, dp(46)));
        col.addView(bottom, new LinearLayout.LayoutParams(-1, -2));

        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
    }

    // ---------------------------------------------------------------- 刷新

    private void refresh() {
        WalletStore.Data d = store.load();
        long now = System.currentTimeMillis();
        // 不限制往未来翻（2026-12-10 指挥官要求：要能看明年）

        refreshSummary(d, now);
        refreshPeriod(d, now);
        refreshList(d);
    }

    private void refreshSummary(WalletStore.Data d, long now) {
        summaryBox.removeAllViews();
        boolean week = WalletStore.MODE_WEEK.equals(d.mode);
        boolean month = WalletStore.MODE_MONTH.equals(d.mode);

        double spent;
        long from;
        if (week) { from = WalletStore.weekStart(now); spent = WalletStore.sum(d.items, from, from + 7L * 86400000L); }
        else if (month) { from = WalletStore.monthStart(now); spent = WalletStore.sum(d.items, from, now + 1); }
        else { from = WalletStore.dayStart(now); spent = WalletStore.sum(d.items, from, from + 86400000L); }

        double budget = d.budget();
        double left = budget - spent;
        String label = week ? "本周" : (month ? "本月" : "今日");

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(PixelArt.pixelCard(this, sp, sp.surface,
                sp.borderStrong(), left >= 0 ? sp.ok : sp.warn));
        card.setPadding(dp(sp.spaceLg), dp(12), dp(sp.spaceLg), dp(12));

        // 口径切换：日 / 周 / 月
        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        modeRow.setGravity(Gravity.CENTER_VERTICAL);
        String[][] modes = {{WalletStore.MODE_DAY, "日"}, {WalletStore.MODE_WEEK, "周"}, {WalletStore.MODE_MONTH, "月"}};
        for (String[] m : modes) {
            final String key = m[0];
            boolean on = key.equals(d.mode);
            Button b = new Button(this);
            b.setText(m[1]);
            b.setAllCaps(false);
            b.setStateListAnimator(null);
            b.setTextSize(sp.metaSize);
            UiTheme.applyTypeface(b, sp, true);
            b.setTextColor(on ? sp.onAccent : sp.text);
            b.setBackground(PixelArt.pixelButton(this, sp,
                    on ? sp.accent : sp.inset(), sp.borderStrong(),
                    SkinPack.withAlpha(sp.accent, on ? 0x55 : 0x18), sp.neutralPressed(), true));
            b.setOnClickListener(v -> {
                store.setMode(key);
                refresh();
            });
            // 2026-12-10 指挥官反馈"按钮有点挤"：加宽、加大间距，并去掉 Button 默认内边距
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setPadding(0, 0, 0, 0);
            b.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(dp(66), dp(34));
            bl.setMargins(0, 0, dp(8), 0);
            modeRow.addView(b, bl);
        }
        TextView hint = new TextView(this);
        hint.setText(week ? "自然周（周一起）" : (month ? "自然月" : "自然日"));
        hint.setTextSize(sp.metaSize - 1f);
        UiTheme.applyTypeface(hint, sp, false);
        hint.setTextColor(sp.textMuted);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(0, -2, 1f);
        modeRow.addView(hint, hlp);
        card.addView(modeRow);

        TextView big = new TextView(this);
        big.setText(String.format(Locale.CHINA, "%s ¥%.2f", label, spent));
        big.setTextSize(sp.titleSize);
        UiTheme.applyTypeface(big, sp, true);
        big.setTextColor(sp.text);
        big.setPadding(0, dp(6), 0, 0);
        card.addView(big);

        TextView sub = new TextView(this);
        if (left >= 0) {
            sub.setText(String.format(Locale.CHINA, "配额 ¥%.2f · 还剩 ¥%.2f", budget, left));
        } else {
            sub.setText(String.format(Locale.CHINA, "配额 ¥%.2f · 超支 ¥%.2f", budget, -left));
        }
        sub.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(sub, sp, false);
        sub.setTextColor(left >= 0 ? sp.textMuted : sp.warn);
        card.addView(sub);

        LinearLayout barRow = new LinearLayout(this);
        barRow.setOrientation(LinearLayout.HORIZONTAL);
        barRow.setBackgroundColor(SkinPack.withAlpha(left >= 0 ? sp.ok : sp.warn, 0x33));
        LinearLayout.LayoutParams brl = new LinearLayout.LayoutParams(-1, dp(8));
        brl.setMargins(0, dp(8), 0, 0);
        View done = new View(this);
        done.setBackgroundColor(left >= 0 ? sp.ok : sp.warn);
        float ratio = (float) Math.min(1.0, budget <= 0 ? 1 : spent / budget);
        barRow.addView(done, new LinearLayout.LayoutParams(0, dp(8), Math.max(0.001f, ratio)));
        View rest = new View(this);
        barRow.addView(rest, new LinearLayout.LayoutParams(0, dp(8), Math.max(0.001f, 1 - ratio)));
        card.addView(barRow, brl);

        summaryBox.addView(card, new LinearLayout.LayoutParams(-1, -2));
    }

    /** 周：当前自然周 7 天条；月：日历；日：不显示。 */
    private void refreshPeriod(WalletStore.Data d, long now) {
        periodBox.removeAllViews();
        boolean week = WalletStore.MODE_WEEK.equals(d.mode);
        boolean month = WalletStore.MODE_MONTH.equals(d.mode);
        if (!week && !month) {
            periodTitle.setVisibility(View.GONE);
            return;
        }
        periodTitle.setVisibility(View.VISIBLE);

        if (week) {
            long ws = WalletStore.weekStart(now);
            periodTitle.setText("本周（周一起）· 点某天看当天明细");
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            String[] names = {"一", "二", "三", "四", "五", "六", "日"};
            for (int i = 0; i < 7; i++) {
                long day = ws + i * 86400000L;
                row.addView(dayCell(day, names[i], d), new LinearLayout.LayoutParams(0, -2, 1f));
            }
            periodBox.addView(row, new LinearLayout.LayoutParams(-1, -2));
            return;
        }

        // 月历
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(calendarMonth);
        final int monthIdx = c.get(Calendar.MONTH);
        final int year = c.get(Calendar.YEAR);
        periodTitle.setText(String.format(Locale.CHINA, "%d 年 %d 月 · 点某天看当天明细", year, monthIdx + 1));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        String[] names = {"一", "二", "三", "四", "五", "六", "日"};
        for (String n : names) {
            TextView t = new TextView(this);
            t.setText(n);
            t.setTextSize(sp.metaSize - 1f);
            t.setGravity(Gravity.CENTER);
            UiTheme.applyTypeface(t, sp, false);
            t.setTextColor(sp.textMuted);
            head.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        periodBox.addView(head, new LinearLayout.LayoutParams(-1, -2));

        int daysInMonth = c.getActualMaximum(Calendar.DAY_OF_MONTH);
        int firstDow = c.get(Calendar.DAY_OF_WEEK);              // 周日=1
        int offset = (firstDow == Calendar.SUNDAY) ? 6 : firstDow - Calendar.MONDAY;

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < offset; i++) row.addView(new View(this), new LinearLayout.LayoutParams(0, dp(1), 1f));

        for (int day = 1; day <= daysInMonth; day++) {
            long t = calendarMonth + (day - 1) * 86400000L;
            row.addView(monthCell(t, day, d), new LinearLayout.LayoutParams(0, -2, 1f));
            if ((offset + day) % 7 == 0 || day == daysInMonth) {
                int rem = (offset + day) % 7;
                if (rem != 0) {
                    for (int pad = rem; pad < 7; pad++) {
                        row.addView(new View(this), new LinearLayout.LayoutParams(0, dp(1), 1f));
                    }
                }
                periodBox.addView(row, new LinearLayout.LayoutParams(-1, -2));
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
            }
        }

        // 翻月
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        Button prev = smallBtn("‹ 上月", v -> { calendarMonth = shiftMonth(calendarMonth, -1); refresh(); });
        Button next = smallBtn("下月 ›", v -> { calendarMonth = shiftMonth(calendarMonth, 1); refresh(); });
        nav.addView(prev, new LinearLayout.LayoutParams(0, dp(34), 1f));
        View gap = new View(this);
        nav.addView(gap, new LinearLayout.LayoutParams(dp(8), 1));
        nav.addView(next, new LinearLayout.LayoutParams(0, dp(34), 1f));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, -2);
        nlp.setMargins(0, dp(8), 0, 0);
        periodBox.addView(nav, nlp);
    }

    private Button smallBtn(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(b, sp, true);
        b.setTextColor(sp.text);
        b.setBackground(PixelArt.pixelButton(this, sp, sp.inset(), sp.borderStrong(),
                SkinPack.withAlpha(sp.accentAlt, 0x22), sp.neutralPressed(), true));
        b.setOnClickListener(l);
        return b;
    }

    private long shiftMonth(long monthMillis, int delta) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(monthMillis);
        c.add(Calendar.MONTH, delta);
        c.set(Calendar.DAY_OF_MONTH, 1);
        return WalletStore.monthStart(c.getTimeInMillis());
    }

    /** 周视图的一格：周X + 当日金额。 */
    private View dayCell(final long day, String name, WalletStore.Data d) {
        boolean on = WalletStore.dayStart(day) == selectedDay;
        double v = WalletStore.daySum(d.items, day);

        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(dp(2), dp(6), dp(2), dp(6));
        cell.setBackground(PixelArt.pixelCard(this, sp, on ? sp.surfaceAlt : sp.surface,
                sp.borderStrong(), on ? sp.accent : sp.accentAlt));
        cell.setClickable(true);
        cell.setOnClickListener(v1 -> { selectedDay = WalletStore.dayStart(day); refresh(); });

        TextView t = new TextView(this);
        t.setText(name);
        t.setTextSize(sp.metaSize - 1f);
        t.setGravity(Gravity.CENTER);
        UiTheme.applyTypeface(t, sp, true);
        t.setTextColor(on ? sp.accent : sp.textMuted);
        cell.addView(t);

        TextView a = new TextView(this);
        a.setText(v > 0 ? fmtShort(v) : "·");
        a.setTextSize(sp.metaSize - 1.5f);
        a.setGravity(Gravity.CENTER);
        UiTheme.applyTypeface(a, sp, false);
        a.setTextColor(v > 0 ? sp.text : sp.textMuted);
        cell.addView(a);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(1), 0, dp(1), 0);
        cell.setLayoutParams(lp);
        return cell;
    }

    /** 月历的一格：日号 + 当日金额。 */
    private View monthCell(final long day, int dayNum, WalletStore.Data d) {
        boolean on = WalletStore.dayStart(day) == selectedDay;
        double v = WalletStore.daySum(d.items, day);
        boolean over = v > 0 && v > d.budgetDaily && WalletStore.MODE_MONTH.equals(d.mode);

        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(dp(1), dp(4), dp(1), dp(4));
        cell.setBackgroundColor(on ? SkinPack.withAlpha(sp.accent, 0x33) : 0x00000000);
        cell.setClickable(true);
        cell.setOnClickListener(v1 -> { selectedDay = WalletStore.dayStart(day); refresh(); });

        TextView t = new TextView(this);
        t.setText(String.valueOf(dayNum));
        t.setTextSize(sp.metaSize - 1f);
        t.setGravity(Gravity.CENTER);
        UiTheme.applyTypeface(t, sp, on);
        t.setTextColor(on ? sp.accent : sp.text);
        cell.addView(t);

        TextView a = new TextView(this);
        a.setText(v > 0 ? fmtShort(v) : "");
        a.setTextSize(8.5f);
        a.setGravity(Gravity.CENTER);
        UiTheme.applyTypeface(a, sp, false);
        a.setTextColor(over ? sp.warn : sp.textMuted);
        cell.addView(a);
        return cell;
    }

    /** 列表：始终显示 selectedDay 那天的记录。 */
    private void refreshList(WalletStore.Data d) {
        listBox.removeAllViews();
        List<WalletStore.Item> dayItems = new ArrayList<>();
        for (WalletStore.Item it : d.items) {
            if (WalletStore.dayStart(it.at) == selectedDay) dayItems.add(it);
        }
        dayItems.sort((a, b) -> Long.compare(b.at, a.at));

        SimpleDateFormat hdr = new SimpleDateFormat("M月d日 EEEE", Locale.CHINA);
        boolean isToday = selectedDay == WalletStore.dayStart(System.currentTimeMillis());
        TextView h = new TextView(this);
        h.setText(String.format(Locale.CHINA, "%s%s · ¥%.2f",
                hdr.format(new Date(selectedDay)), isToday ? "（今天）" : "", WalletStore.daySum(d.items, selectedDay)));
        h.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(h, sp, true);
        h.setTextColor(sp.textMuted);
        h.setPadding(dp(2), dp(4), dp(2), dp(6));
        listBox.addView(h);

        if (dayItems.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("这天还没有记录。点下面「＋ 记一笔」，只填金额就行。");
            empty.setTextSize(sp.metaSize);
            UiTheme.applyTypeface(empty, sp, false);
            empty.setTextColor(sp.textMuted);
            empty.setPadding(dp(4), dp(6), dp(4), dp(6));
            listBox.addView(empty);
            return;
        }

        SimpleDateFormat tm = new SimpleDateFormat("HH:mm", Locale.CHINA);
        for (final WalletStore.Item it : dayItems) {
            LinearLayout rowItem = new LinearLayout(this);
            rowItem.setOrientation(LinearLayout.HORIZONTAL);
            rowItem.setGravity(Gravity.CENTER_VERTICAL);
            rowItem.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.borderStrong(), sp.accentAlt));
            rowItem.setPadding(dp(sp.spaceLg), dp(10), dp(sp.spaceLg), dp(10));
            rowItem.setClickable(true);
            rowItem.setLongClickable(true);
            rowItem.setOnLongClickListener(v -> { askItemActions(it); return true; });

            TextView t = new TextView(this);
            t.setText(tm.format(new Date(it.at)));
            t.setTextSize(sp.metaSize);
            UiTheme.applyTypeface(t, sp, false);
            t.setTextColor(sp.textMuted);
            rowItem.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView amt = new TextView(this);
            amt.setText(String.format(Locale.CHINA, "− ¥%.2f", it.amount));
            amt.setTextSize(sp.bodySize);
            UiTheme.applyTypeface(amt, sp, true);
            amt.setTextColor(sp.text);
            rowItem.addView(amt);

            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1, -2);
            ilp.setMargins(0, 0, 0, dp(6));
            listBox.addView(rowItem, ilp);
        }
    }

    // ---------------------------------------------------------------- 交互

    private void askAmount(final WalletStore.Item it) {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        et.setText(it == null ? "" : String.format(Locale.CHINA, "%.2f", it.amount));
        et.setHint("多少钱？");
        et.setTextSize(sp.bodySize);
        UiTheme.applyTypeface(et, sp, false);
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        UiComponents.dialog(this)
                .setTitle(it == null ? "记一笔" : "改金额")
                .setView(et)
                .setNegativeButton("算了", null)
                .setPositiveButton("记下", (dlg, w) -> {
                    double v = parseAmount(et.getText() == null ? "" : et.getText().toString());
                    if (!(v > 0)) {
                        Toast.makeText(this, "金额要是正数", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    boolean ok = (it == null) ? store.add(v) : store.updateAmount(it.id, v);
                    if (!ok) Toast.makeText(this, "没存上，再试一次", Toast.LENGTH_SHORT).show();
                    if (it == null) selectedDay = WalletStore.dayStart(System.currentTimeMillis());
                    refresh();
                })
                .show();
    }

    private void askItemActions(final WalletStore.Item it) {
        UiComponents.dialog(this)
                .setTitle(String.format(Locale.CHINA, "¥%.2f", it.amount))
                .setItems(new String[]{"改金额", "删掉"}, (dlg, which) -> {
                    if (which == 0) askAmount(it);
                    else store.remove(it.id);
                    refresh();
                })
                .show();
    }

    private void askBudget() {
        final WalletStore.Data d = store.load();
        String unit = WalletStore.MODE_WEEK.equals(d.mode) ? "周"
                : (WalletStore.MODE_MONTH.equals(d.mode) ? "月" : "日");
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        et.setText(String.format(Locale.CHINA, "%.2f", d.budget()));
        et.setTextSize(sp.bodySize);
        UiTheme.applyTypeface(et, sp, false);
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        UiComponents.dialog(this)
                .setTitle("每" + unit + "配额")
                .setView(et)
                .setNegativeButton("不改", null)
                .setPositiveButton("保存", (dlg, w) -> {
                    double v = parseAmount(et.getText() == null ? "" : et.getText().toString());
                    if (!(v > 0)) {
                        Toast.makeText(this, "配额要是正数", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    store.setBudget(v);
                    refresh();
                })
                .show();
    }

    /** 小格子里显示金额：整数就不带小数，否则留一位（12.5 不能显示成 13）。 */
    private static String fmtShort(double v) {
        if (Math.abs(v - Math.round(v)) < 0.05) return String.format(Locale.CHINA, "%.0f", v);
        return String.format(Locale.CHINA, "%.1f", v);
    }

    private static double parseAmount(String s) {
        try {
            return Double.parseDouble(s.trim().replace("¥", "").replace(",", ""));
        } catch (Throwable t) {
            return -1;
        }
    }
}
