package com.ryuulee.memowhale;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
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
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 一条备忘的详情：多轮、复制、修改、删除、追加。 */
public class DetailActivity extends Activity {

    private MemoStore store;
    private TrashStore trash;
    private List<MemoStore.Memo> all;
    private MemoStore.Memo memo;
    private LinearLayout roundsBox;
    private LinearLayout root;
    /** v1.2：这一轮"待加入"的图片文件名（选完图、还没点加上之前挂在这里）。 */
    private final List<String> pendingImages = new ArrayList<>();
    private LinearLayout pendingStrip;
    private static final int REQ_PICK_IMAGE = 7701;
    private AlertDialog progress;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        SkinPack sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);
        // ★ 隐藏的 WebView 会抢焦点把输入法顶出来，这里默认不弹
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        long id = getIntent().getLongExtra("id", 0);
        store = new MemoStore(this);
        trash = new TrashStore(this);
        all = store.load();
        for (MemoStore.Memo m : all) if (m.id == id) memo = m;
        if (memo == null) { finish(); return; }

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));

        // 顶栏
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(sp.spaceMd), dp(sp.spaceMd), dp(sp.spaceMd), dp(14));
        bar.setGravity(Gravity.CENTER_VERTICAL);
        Button back = new Button(this);
        back.setText("‹ 返回");
        back.setTextSize(sp.monoSize);
        UiComponents.styleBarButton(back, this, sp, sp.borderStrong(), sp.text);
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(dp(74), dp(36)));

        TextView title = new TextView(this);
        title.setText(memo.firstText());
        UiComponents.styleTopTitle(title, sp, sp.titleSize - 1);
        title.setPadding(dp(10), 0, dp(10), 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));

        // 恢复：24 小时内删掉的东西可以从这里找回来
        Button undo = new Button(this);
        undo.setText("恢复");
        undo.setTextSize(sp.monoSize);
        UiComponents.styleBarButton(undo, this, sp, sp.ok, sp.ok);
        undo.setOnClickListener(v -> showRestore());
        bar.addView(undo, new LinearLayout.LayoutParams(dp(68), dp(36)));

        root.addView(bar);

        ScrollView scroll = new ScrollView(this);
        roundsBox = new LinearLayout(this);
        roundsBox.setOrientation(LinearLayout.VERTICAL);
        roundsBox.setPadding(dp(sp.spaceMd), dp(sp.spaceMd), dp(sp.spaceMd), dp(14));
        scroll.addView(roundsBox, new FrameLayout.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        // 底部：全宽追加信息
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setBackground(UiDrawables.bottomBar(this, sp));
        bottom.setPadding(dp(sp.spaceMd), dp(sp.spaceMd), dp(sp.spaceMd), dp(10));

        Button append = new Button(this);
        append.setText("＋ 追加信息");
        append.setTextSize(sp.bodySize);
        UiComponents.styleMintButton(append, this, sp);
        append.setOnClickListener(v -> appendRound(null));
        Button pick = new Button(this);
        pick.setText("＋ 图片");
        pick.setTextSize(sp.metaSize);
        pick.setAllCaps(false);
        pick.setStateListAnimator(null);
        UiComponents.styleBarButton(pick, this, sp, sp.accentAlt, sp.text);
        pick.setOnClickListener(v -> pickImage());
        LinearLayout.LayoutParams pickLp = new LinearLayout.LayoutParams(dp(104), dp(48));
        pickLp.setMargins(0, 0, dp(8), 0);
        bottom.addView(pick, pickLp);
        bottom.addView(append, new LinearLayout.LayoutParams(0, dp(48), 1f));

        root.addView(bottom);
        setContentView(root);
        render();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private static final String OWNER = "detail";

    @Override
    protected void onResume() {
        super.onResume();
        reload();                                   // 把在列表页跑出来的答案读回来
        AiQueue.setHost(OWNER, this::pumpQueueLocal); // 详情页自己接管队列（以前没登记 → 任务没人跑）
        pumpQueueLocal();
    }

    @Override
    protected void onPause() {
        super.onPause();
        AiQueue.clearHost(OWNER);
    }

    /** 从文件重读：列表页/后台把答案写进 memos.json 了，本页的内存副本是旧的。 */
    private void reload() {
        long id = memo == null ? 0 : memo.id;
        all = store.load();
        memo = null;
        for (MemoStore.Memo m : all) if (m.id == id) memo = m;
        if (memo == null) { finish(); return; }
        render();
    }

    /** 2026-11-30（用户要求）：详情页每条轮次下面的按钮行默认收起，点「▾」才展开。 */
    private final java.util.Set<Long> openActions = new java.util.HashSet<>();

    private void render() {
        SkinPack sp = UiTheme.current();
        roundsBox.removeAllViews();
        for (int i = 0; i < memo.rounds.size(); i++) {
            final int idx = i;
            MemoStore.Round r = memo.rounds.get(i);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(PixelArt.pixelCard(this, sp, sp.surface,
                    sp.borderStrong(), sp.accent));
            card.setPadding(dp(sp.spaceLg), dp(sp.spaceMd), dp(14), dp(13));

            TextView head = new TextView(this);
            head.setText("第 " + (i + 1) + " 轮 · "
                    + new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(new Date(r.created))
                    + "  ·  #" + r.rid);      // 编号永久不变，删除也不回收
            head.setTextSize(Math.max(10f, sp.metaSize - 1f));
            UiTheme.applyTypeface(head, UiTheme.current(), false);
            head.setTextColor(sp.textMuted);

            // 这一轮在问的时候，右边露一条进度条（三段：发送 / 等回答 / 完成）
            LinearLayout headRow = new LinearLayout(this);
            headRow.setOrientation(LinearLayout.HORIZONTAL);
            headRow.setGravity(Gravity.CENTER_VERTICAL);
            headRow.addView(head, new LinearLayout.LayoutParams(0, -2, 1));

            final long ridForToggle = r.rid;
            final boolean actsOpen = openActions.contains(ridForToggle);
            Button chev = new Button(this);
            chev.setText(actsOpen ? "▴ 收起" : "⋯ 操作");
            chev.setAllCaps(false);
            chev.setStateListAnimator(null);
            chev.setSingleLine(true);
            chev.setTextSize(Math.max(10.5f, sp.metaSize - 0.5f));
            UiTheme.applyTypeface(chev, sp, actsOpen);
            chev.setTextColor(actsOpen ? SkinPack.contrastInk(sp.accentAlt) : sp.accentAlt);
            int chevBg = actsOpen ? sp.accentAlt : sp.inset();
            int chevBorder = actsOpen ? sp.accentAlt : SkinPack.withAlpha(sp.accentAlt, 0x99);
            chev.setBackground(PixelArt.pixelButton(this, sp, chevBg, chevBorder,
                    SkinPack.withAlpha(sp.accentAlt, 0x44), sp.neutralPressed(), true));
            chev.setMinWidth(0);
            chev.setMinimumWidth(0);
            chev.setMinHeight(0);
            chev.setMinimumHeight(0);
            chev.setPadding(dp(10), 0, dp(10), 0);
            chev.setOnClickListener(v -> {
                if (!openActions.remove(ridForToggle)) openActions.add(ridForToggle);
                render();
            });
            LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(-2, dp(28));
            chevLp.setMargins(dp(8), 0, 0, 0);
            headRow.addView(chev, chevLp);
            // ★ 2026-11-09：只有"队头正在跑的就是这一轮"才画。
            //   原来只判 stageMap 有没有值，而 stageMap 只在 onAnswer 里清 ——
            //   失败 / 超时 / 要登录那三条路都不清，进度条会永远钉在那一轮上。
            Integer stage = stageMap.get(r.rid);
            AiQueue.Task running = AiQueue.peek();
            boolean isCurrent = running != null && running.rid == r.rid;
            if (stage != null && !isCurrent) {
                stageMap.remove(r.rid);      // 顺手把脏数据擦掉
                stage = null;
            }
            if (stage != null) {
                android.widget.ProgressBar pb = new android.widget.ProgressBar(this, null,
                        android.R.attr.progressBarStyleHorizontal);
                pb.setMax(3);
                pb.setProgress(stage);
                pb.setIndeterminate(false);
                UiComponents.styleProgressBar(pb, this, sp);
                LinearLayout.LayoutParams lpPb = new LinearLayout.LayoutParams(dp(86), dp(8));
                lpPb.setMargins(dp(sp.spaceSm), 0, 0, 0);
                headRow.addView(pb, lpPb);
                TextView pct = new TextView(this);
                pct.setText(" " + (stage * 100 / 3) + "%");
                pct.setTextSize(Math.max(10f, sp.metaSize - 1.5f));
                UiTheme.applyTypeface(pct, UiTheme.current(), true);
                pct.setTextColor(sp.accentAlt);
                headRow.addView(pct);
            }
            card.addView(headRow);

            // v1.2：图片先占两行高，图下面另起一行是文字（指挥官原话）
            if (r.images != null && !r.images.isEmpty()) {
                LinearLayout imgRow = new LinearLayout(this);
                imgRow.setOrientation(LinearLayout.HORIZONTAL);
                imgRow.setPadding(0, dp(6), 0, dp(4));
                for (final String name : r.images) {
                    android.widget.ImageView iv = new android.widget.ImageView(this);
                    android.graphics.Bitmap bmp = MemoImageStore.load(this, name, dp(160));
                    if (bmp != null) {
                        iv.setImageBitmap(bmp);
                        iv.setAdjustViewBounds(true);
                        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
                    } else {
                        iv.setBackgroundColor(sp.surfaceAlt);
                    }
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-2, dp(72));   // 2026-12-03：原来 40 太小，放大到 72
                    ilp.setMargins(0, 0, dp(8), 0);
                    iv.setOnClickListener(v -> {
                        android.content.Intent it = new android.content.Intent(DetailActivity.this, ImageViewActivity.class);
                        it.putExtra(ImageViewActivity.EXTRA_NAME, name);
                        startActivity(it);
                    });
                    imgRow.addView(iv, ilp);
                }
                card.addView(imgRow);
            }
            final TextView body = new TextView(this);
            body.setText(r.text);
            body.setTextSize(sp.bodySize);
            body.setLineSpacing(dp(Math.max(2, sp.lineSpacing / 2)), 1.2f);
            body.setTextColor(sp.text);
            UiTheme.applyTypeface(body, sp, false);
            body.setPadding(0, dp(6), 0, dp(sp.spaceSm));
            card.addView(body);

            // 本轮的操作按钮区：默认收着（点右上角「⋯ 操作」才展开），两排像素键宽窄屏都不挤
            boolean hasAnswer = !answerFor(r.rid).isEmpty();
            if (actsOpen) {
                LinearLayout actionsWrap = new LinearLayout(this);
                actionsWrap.setOrientation(LinearLayout.VERTICAL);
                actionsWrap.setPadding(0, dp(4), 0, dp(8));

                View topDiv = new View(this);
                topDiv.setBackgroundColor(SkinPack.withAlpha(sp.accent, 0x3A));
                LinearLayout.LayoutParams tdLp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
                tdLp.setMargins(0, 0, 0, dp(8));
                actionsWrap.addView(topDiv, tdLp);

                LinearLayout rowAi = new LinearLayout(this);
                rowAi.setOrientation(LinearLayout.HORIZONTAL);
                rowAi.setPadding(0, 0, 0, dp(6));
                rowAi.addView(smallBtn(sp, hasAnswer ? "咨询全部" : "问 AI", TONE_PRIMARY, v -> consultAll(idx)));
                rowAi.addView(smallBtn(sp, "咨询部分", TONE_OK, v -> consultPartial(idx)));
                actionsWrap.addView(rowAi);

                LinearLayout rowEdit = new LinearLayout(this);
                rowEdit.setOrientation(LinearLayout.HORIZONTAL);
                rowEdit.addView(smallBtn(sp, "复制", TONE_NEUTRAL, v -> copy(r.text)));
                rowEdit.addView(smallBtn(sp, "修改", TONE_NEUTRAL, v -> editRound(idx)));
                rowEdit.addView(smallBtn(sp, "删除", TONE_DANGER, v -> deleteRound(idx)));
                actionsWrap.addView(rowEdit);

                actionsWrap.setAlpha(0.15f);
                actionsWrap.animate().alpha(1f).setDuration(140L).start();
                card.addView(actionsWrap);
            }

            // 回答块：回答 / 总结 两种视图，可切换
            final long ridx = r.rid;
            final List<MemoStore.Answer> normals = normalOf(ridx);
            final List<MemoStore.Answer> sums = summaryOf(ridx);
            if (!normals.isEmpty() || !sums.isEmpty()) {
                int m = modeOf(ridx, normals.isEmpty() ? 1 : 0);
                List<MemoStore.Answer> pool = (m == 1) ? sums : normals;
                if (pool.isEmpty()) {                       // 当前视图被删空了 → 自动切到另一边
                    m = 1 - m;
                    pool = (m == 1) ? sums : normals;
                }
                if (!pool.isEmpty()) {
                    final int fm = m;
                    final List<MemoStore.Answer> flist = pool;
                    final int sel = selIndex(ridx, fm, flist.size());
                    final MemoStore.Answer cur = flist.get(sel);

                    LinearLayout ansBox = new LinearLayout(this);
                    ansBox.setOrientation(LinearLayout.VERTICAL);
                    ansBox.setBackground(UiDrawables.readerCard(this, sp));
                    ansBox.setPadding(dp(sp.spaceMd), dp(10), dp(sp.spaceMd), dp(10));

                    // 视图切换：这一行常驻（用户 2026-11-08 要求），
                    // 因为「展开/收起」要跟它放一起，而不是混到底部的复制/删除里。
                    final boolean both = !normals.isEmpty() && !sums.isEmpty();
                    final long expKey = selKey(ridx, fm);
                    final boolean open = expanded.contains(expKey);
                    final Button[] arrRef = new Button[1];
                    {
                        LinearLayout tabs = new LinearLayout(this);
                        tabs.setOrientation(LinearLayout.HORIZONTAL);
                        tabs.setGravity(Gravity.CENTER_VERTICAL);
                        tabs.setPadding(0, 0, 0, dp(sp.spaceXs));

                        String aLbl = (fm == 0 && normals.size() > 1)
                                ? ((sel + 1) + "/" + normals.size())
                                : String.valueOf(normals.size());
                        String sLbl = (fm == 1 && sums.size() > 1)
                                ? ((sel + 1) + "/" + sums.size())
                                : String.valueOf(sums.size());
                        tabs.addView(modeTab(sp, "回答", aLbl, fm == 0, false,
                                normals.isEmpty() ? null : v -> { setMode(ridx, 0); render(); }));
                        tabs.addView(modeTab(sp, "总结", sLbl, fm == 1, true,
                                sums.isEmpty() ? null : v -> { setMode(ridx, 1); render(); }));

                        View spacer = new View(this);
                        tabs.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));   // 把右边的推到最右

                        if (flist.size() > 1) {
                            tabs.addView(smallBtn(sp, "◀", TONE_NEUTRAL,
                                    v -> { shiftSel(ridx, fm, -1, flist.size()); render(); }));
                            tabs.addView(smallBtn(sp, "▶", TONE_NEUTRAL,
                                    v -> { shiftSel(ridx, fm, 1, flist.size()); render(); }));
                        }
                        // 展开/收起全文胶囊：与右上角「⋯ 操作」明确区分，各管各的
                        Button arr = new Button(this);
                        arr.setText(open ? "收起 ⌃" : "全文 ⌄");
                        arr.setAllCaps(false);
                        arr.setStateListAnimator(null);
                        arr.setSingleLine(true);
                        arr.setTextSize(Math.max(10.5f, sp.metaSize - 0.5f));
                        UiTheme.applyTypeface(arr, sp, true);
                        arr.setTextColor(open ? sp.textMuted : sp.ok);
                        int arrBorder = open ? sp.borderStrong() : SkinPack.withAlpha(sp.ok, 0xAA);
                        int arrBg = open ? sp.inset() : sp.softTint(sp.ok);
                        arr.setBackground(PixelArt.pixelButton(this, sp, arrBg, arrBorder,
                                SkinPack.withAlpha(sp.ok, 0x33), sp.neutralPressed(), true));
                        arr.setOnClickListener(v -> {
                            if (open) expanded.remove(expKey); else expanded.add(expKey);
                            render();
                        });
                        // 2026-11-30：文字本来就装得下两行时隐藏，测量超过 2 行再露
                        arr.setVisibility(android.view.View.GONE);
                        arrRef[0] = arr;
                        arr.setMinWidth(0);
                        arr.setMinimumWidth(0);
                        arr.setMinHeight(0);
                        arr.setMinimumHeight(0);
                        LinearLayout.LayoutParams lpArr = new LinearLayout.LayoutParams(-2, dp(32));
                        lpArr.setMargins(dp(sp.spaceXs), 0, 0, 0);
                        arr.setLayoutParams(lpArr);
                        arr.setPadding(dp(10), 0, dp(10), 0);
                        tabs.addView(arr);
                        ansBox.addView(tabs);
                    }

                    TextView a = new TextView(this);
                    a.setText(cur.text);
                    a.setTextSize(sp.monoSize + 0.5f);
                    a.setTextColor(sp.textBody());
                    UiTheme.applyTypeface(a, sp, false);
                    a.setLineSpacing(dp(Math.max(2, sp.lineSpacing)), 1.2f);
                    a.setPadding(0, dp(6), 0, 0);
                    // 默认折叠成两行，点 tab 行右边的「⌄」再看全（回答长的太占屏）
                    if (!open) {
                        a.setMaxLines(2);
                        a.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    }
                    ansBox.addView(a);

                    final TextView bodyForMeasure = a;
                    final boolean wasOpen = open;
                    a.post(() -> {
                        // 用真实宽度排一次版：正文是否需要 > 2 行
                        int wrapW = bodyForMeasure.getWidth() - bodyForMeasure.getPaddingLeft()
                                - bodyForMeasure.getPaddingRight();
                        if (wrapW <= 0) wrapW = getResources().getDisplayMetrics().widthPixels - dp(72);
                        // 用 Paint.breakText 自己折行数（不依赖 StaticLayout.Builder，省得跟 SDK 版本较劲）
                        String full = cur.text == null ? "" : cur.text;
                        android.text.TextPaint tp = bodyForMeasure.getPaint();
                        int lines = 0;
                        int start = 0;
                        while (start < full.length() && lines <= 2) {
                            int n = tp.breakText(full, start, full.length(), true, wrapW, null);
                            if (n <= 0) break;
                            start += n;
                            lines++;
                        }
                        boolean needsMore = lines > 2;
                        if (arrRef[0] != null) {
                            arrRef[0].setVisibility(needsMore || wasOpen
                                    ? android.view.View.VISIBLE : android.view.View.GONE);
                        }
                    });

                    if (actsOpen) {
                        View ansDiv = new View(this);
                        ansDiv.setBackgroundColor(SkinPack.withAlpha(sp.borderStrong(), 0x88));
                        LinearLayout.LayoutParams adLp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
                        adLp.setMargins(0, dp(8), 0, dp(6));
                        ansBox.addView(ansDiv, adLp);

                        LinearLayout ansActions = new LinearLayout(this);
                        ansActions.setOrientation(LinearLayout.HORIZONTAL);
                        ansActions.addView(smallBtn(sp, "复制这条", TONE_NEUTRAL, v -> copy(cur.text)));
                        ansActions.addView(smallBtn(sp, "删除这条", TONE_DANGER, v -> deleteAnswerObj(ridx, cur)));
                        ansActions.addView(smallBtn(sp, "⋯ 溯源", TONE_OK, v -> showTrace(cur)));
                        if (normals.size() + sums.size() >= 2) {
                            ansActions.addView(smallBtn(sp, "总结…", TONE_OK, v -> summarize(ridx)));
                        }
                        ansActions.setAlpha(0.15f);
                        ansActions.animate().alpha(1f).setDuration(140L).start();
                        ansBox.addView(ansActions);
                    }

                    card.addView(ansBox);
                }
            }

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, 0, 0, dp(10));
            roundsBox.addView(card, lp);
        }
    }

    private interface Cb { void run(View v); }

    private static final int TONE_NEUTRAL = 0;
    private static final int TONE_PRIMARY = 1;
    private static final int TONE_OK      = 2;
    private static final int TONE_DANGER  = 3;

    /** 视图切换按钮：选中的皮肤强调实底 + ●，未选的暗槽描边 + ○；cb 为 null 表示这一栏还没有内容。 */
    private Button modeTab(SkinPack sp, String name, String label, boolean active, boolean isMint, final Cb cb) {
        Button bt = new Button(this);
        boolean usable = cb != null;
        bt.setText((active ? "● " : "○ ") + name + " " + label);
        bt.setTextSize(sp.metaSize + 0.5f);
        bt.setAllCaps(false);
        bt.setStateListAnimator(null);
        UiTheme.applyTypeface(bt, sp, active);
        if (!usable) {                       // 空的那一栏：灰掉、点不动，但位置留着
            bt.setTextColor(sp.textDim);
            bt.setBackground(UiDrawables.pill(this, sp, sp.inset(), sp.border));
            bt.setEnabled(false);
        } else if (active) {
            if (isMint) UiComponents.styleMintButton(bt, this, sp);
            else UiComponents.stylePrimaryButton(bt, this, sp);
            bt.setOnClickListener(v -> cb.run(v));
        } else {
            int accent = isMint ? sp.ok : sp.accent;
            int soft = sp.softTint(accent);
            UiComponents.styleButton(bt, this, sp, sp.inset(), soft,
                    UiDrawables.withAlpha(accent, 140), accent);
            bt.setOnClickListener(v -> cb.run(v));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(36));
        lp.setMargins(0, 0, dp(sp.spaceSm), 0);
        bt.setLayoutParams(lp);
        bt.setPadding(dp(sp.spaceMd), 0, dp(sp.spaceMd), 0);
        return bt;
    }

    private Button smallBtn(SkinPack sp, String text, int tone, final Cb cb) {
        Button bt = new Button(this);
        bt.setText(text);
        bt.setTextSize(sp.metaSize);
        if (tone == TONE_PRIMARY) {
            UiComponents.stylePrimaryButton(bt, this, sp);
        } else if (tone == TONE_OK) {
            UiComponents.styleMintButton(bt, this, sp);
        } else if (tone == TONE_DANGER) {
            UiComponents.styleDangerButton(bt, this, sp);
        } else {
            UiComponents.styleNeutralButton(bt, this, sp);
        }
        bt.setOnClickListener(v -> cb.run(v));
        bt.setMinWidth(0);
        bt.setMinimumWidth(0);
        bt.setMinHeight(0);
        bt.setMinimumHeight(0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(34));
        lp.setMargins(0, 0, dp(5), 0);
        bt.setLayoutParams(lp);
        bt.setPadding(dp(9), 0, dp(9), 0);
        return bt;
    }

    private AiProvider queueAi;
    /** 每一轮的进度阶段：1=正在发送 2=已发出等回答 3=完成 */
    private final java.util.Map<Long, Integer> stageMap = new java.util.HashMap<>();

    private void pumpQueueLocal() {
        if (AiQueue.isBusy()) { android.util.Log.i("AI", "pump skip busy"); return; }
        final AiQueue.Task task = AiQueue.peek();
        if (task == null) return;
        final int myEpoch = AiQueue.epoch();
        AiQueue.setBusy(true);
        android.util.Log.i("AI", "pump start owner=detail rid=" + task.rid + " summary=" + task.summary);
        if (queueAi == null) queueAi = Providers.create(Settings.primary(this), this, (android.widget.FrameLayout) findViewById(android.R.id.content));
        AiQueue.progress("正在问 AI…");
        // v1.2：有图就走带图通道；当前这家不能看图就**明说**，不静默吞图
        final java.util.List<java.io.File> taskImages = new java.util.ArrayList<>();
        if (task.imageNames != null) {
            for (String n : task.imageNames) {
                java.io.File f = MemoImageStore.file(this, n);
                if (f.exists() && f.length() > 0) taskImages.add(f);
            }
        }
        if (!taskImages.isEmpty() && !queueAi.supportsImages()) {
            /*
             * ★ 2026-12-03 指挥官定的规则：
             *   当前 AI 不是元宝/DS 且这一问带图 ⇒ 明确告诉他"图发不出去，请切到能看图的 AI"，
             *   给两个选择：知道了（不发）/ 仍要发送（只发文字，图留在这条备忘里）。
             *   ★ 绝不静默吞图。
             */
            AiQueue.setBusy(false);
            AiQueue.progress("");
            StringBuilder who = new StringBuilder();
            for (String n : Providers.imageCapableLabels()) {
                if (who.length() > 0) who.append(" / ");
                who.append(n);
            }
            UiComponents.dialog(this)
                    .setTitle("这个 AI 看不了图")
                    .setMessage("图片无法发送至 " + Settings.label(Settings.primary(this)) + "。\n\n"
                            + "请切换到以下 AI：" + (who.length() == 0 ? "（暂无）" : who.toString())
                            + "\n\n或者只发文字 —— 图片仍然留在这条备忘里。")
                    .setPositiveButton("仍要发送", (d, w) -> {
                        AiQueue.Task t2 = AiQueue.peek();
                        if (t2 != null) t2.imageNames = new java.util.ArrayList<>();
                        pumpQueueLocal();
                    })
                    .setNegativeButton("知道了", (d, w) -> {
                        AiQueue.next();
                        render();
                    })
                    .show();
            return;
        }
        final AiProvider.Cb taskCb = new AiProvider.Cb() {
            @Override public void onProgress(String s) {
                if (AiQueue.epoch() != myEpoch) return;
                AiQueue.progress(s);
            }
            @Override public void onStage(int stage) {
                if (AiQueue.epoch() != myEpoch) return;
                stageMap.put(task.rid, stage);       // 1/2/3 → 33% / 66% / 100%
                render();
            }
            @Override public void onAnswer(String answer) {
                if (AiQueue.epoch() != myEpoch) {
                    android.util.Log.i("AI", "stale answer dropped (detail)");
                    return;
                }
                List<MemoStore.Memo> list = store.load();
                for (MemoStore.Memo m : list) {
                    if (m.id != task.memoId) continue;
                    m.answers.add(MemoStore.make(task.rid, answer, task.summary,
                            task.srcLabels, task.srcIds, task.refLabels, task.refRids,
                            queueAi == null ? "" : queueAi.name(), task.theme, task.ctx));
                    break;
                }
                store.save(list);
                stageMap.remove(task.rid);
                android.util.Log.i("AI", "answer saved (detail) summary=" + task.summary
                        + " len=" + (answer == null ? -1 : answer.length()));
                AiQueue.done(task.memoId, task.rid);
                reload();                                   // 重新读文件（内含 render）
                // 新答案进来就切到它 —— 用户刚点的"再问/总结"，默认要看到新东西
                int mv = task.summary ? 1 : 0;
                modeMap.put(task.rid, mv);
                int cnt = task.summary ? summaryOf(task.rid).size() : normalOf(task.rid).size();
                selMap.put(selKey(task.rid, mv), Math.max(0, cnt - 1));
                render();
                pumpQueueLocal();
            }
            @Override public void onNeedLogin() {
                String who = queueAi == null ? "AI" : Settings.label(queueAi.name());
                stageMap.remove(task.rid);      // ★ 同上
                String why = "还没登录 " + who + "。请到「我的 → 打开 " + who + " 对话页」登录";
                AiQueue.fail(task.memoId, why);
                Toast.makeText(DetailActivity.this, why, Toast.LENGTH_LONG).show();
                render();
            }
            @Override public void onFail(String why) {
                android.util.Log.i("AI", "fail (detail) " + why);
                stageMap.remove(task.rid);      // ★ 不清就会留一条永久进度条
                AiQueue.fail(task.memoId, why);
                Toast.makeText(DetailActivity.this, why, Toast.LENGTH_LONG).show();
                render();
                pumpQueueLocal();
            }
        };
        if (taskImages.isEmpty()) queueAi.ask(task.prompt, taskCb);
        else queueAi.ask(task.prompt, taskImages, taskCb);
    }
    // 选择游标：按"轮次编号 + 视图(0=回答 / 1=总结)"分开存，两种视图各记各的位置
    private final java.util.Map<Long, Integer> selMap = new java.util.HashMap<>();
    private final java.util.Map<Long, Integer> modeMap = new java.util.HashMap<>();
    /** 哪些回答被展开了（默认折叠） */
    private final java.util.Set<Long> expanded = new java.util.HashSet<>();

    private long selKey(long rid, int mode) { return rid * 10 + mode; }

    private int modeOf(long rid, int dflt) {
        Integer v = modeMap.get(rid);
        if (v == null) { modeMap.put(rid, dflt); return dflt; }
        return v;
    }

    private void setMode(long rid, int mode) {
        modeMap.put(rid, mode);
        selMap.remove(selKey(rid, mode));   // 切过去先看最新那条
    }

    private int selIndex(long rid, int mode, int total) {
        if (total <= 0) return 0;
        Integer v = selMap.get(selKey(rid, mode));
        int idx = v == null ? total - 1 : v;
        if (idx >= total) idx = total - 1;
        if (idx < 0) idx = 0;
        selMap.put(selKey(rid, mode), idx);
        return idx;
    }

    private void shiftSel(long rid, int mode, int delta, int total) {
        if (total <= 0) return;
        int cur = selIndex(rid, mode, total);
        int next = cur + delta;
        if (next < 0) next = total - 1;
        if (next >= total) next = 0;
        selMap.put(selKey(rid, mode), next);
    }

    private List<MemoStore.Answer> normalOf(long rid) {
        List<MemoStore.Answer> out = new ArrayList<>();
        for (MemoStore.Answer a : memo.answers) if (a.rid == rid && !a.summary) out.add(a);
        return out;
    }

    private List<MemoStore.Answer> summaryOf(long rid) {
        List<MemoStore.Answer> out = new ArrayList<>();
        for (MemoStore.Answer a : memo.answers) if (a.rid == rid && a.summary) out.add(a);
        return out;
    }

    private void deleteAnswerObj(final long rid, final MemoStore.Answer target) {
        UiComponents.dialog(this)
                .setTitle("删除这条？")
                .setMessage((target.summary ? "这是一条总结。" : "这是一条回答。")
                        + "\n24 小时内可以点右上角「恢复」找回来。")
                .setPositiveButton("删掉", (d2, w) -> {
                    TrashStore.Item it = new TrashStore.Item();
                    it.id = System.currentTimeMillis();
                    it.memoId = memo.id;
                    it.deletedAt = it.id;
                    it.kind = "answer";
                    it.answer = target;
                    it.rid = rid;
                    it.label = (target.summary ? "总结" : "回答") + "（编号 " + rid + "）· "
                            + shortText(target.text, 16);
                    trash.add(it);

                    for (int i = 0; i < memo.answers.size(); i++) {
                        if (memo.answers.get(i) == target) { memo.answers.remove(i); break; }
                    }
                    selMap.clear();
                    store.save(all);
                    render();
                })
                .setNegativeButton("算了", null)
                .show();
    }

    private void copy(String s) {
        ClipboardManager cb = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cb.setPrimaryClip(ClipData.newPlainText("memo", s));
        Toast.makeText(this, "已复制", Toast.LENGTH_SHORT).show();
    }

    private String answerFor(long rid) {
        List<MemoStore.Answer> l = normalOf(rid);
        return l.isEmpty() ? "" : l.get(l.size() - 1).text;
    }

    /** 修改这一轮：文字能改，图也能增删（2026-12-03 指挥官要求）。 */
    private void editRound(final int idx) {
        final MemoStore.Round r = memo.rounds.get(idx);
        final java.util.List<String> working = new ArrayList<>(r.images);
        final java.util.List<String> removed = new ArrayList<>();

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(8), dp(12), dp(8));

        EditText et = new EditText(this);
        et.setText(r.text);
        et.setHint("文字（只有图也可以留空）");
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        box.addView(et, new LinearLayout.LayoutParams(-1, -2));

        final LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(0, dp(8), 0, 0);
        box.addView(strip, new LinearLayout.LayoutParams(-1, -2));

        final android.widget.Button addImg = new android.widget.Button(this);
        addImg.setText("＋ 加一张图");
        addImg.setAllCaps(false);
        addImg.setStateListAnimator(null);
        UiComponents.styleMintButton(addImg, this, UiTheme.current());
        box.addView(addImg, new LinearLayout.LayoutParams(-1, dp(40)));

        final Runnable refresh = new Runnable() {
            @Override public void run() {
                strip.removeAllViews();
                SkinPack th = UiTheme.current();
                for (final String n : new ArrayList<>(working)) {
                    android.widget.ImageView iv = new android.widget.ImageView(DetailActivity.this);
                    android.graphics.Bitmap bmp = MemoImageStore.load(DetailActivity.this, n, dp(160));
                    if (bmp != null) { iv.setImageBitmap(bmp); iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER); }
                    LinearLayout cell = new LinearLayout(DetailActivity.this);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.addView(iv, new LinearLayout.LayoutParams(dp(56), dp(56)));
                    TextView del = new TextView(DetailActivity.this);
                    del.setText("✕");
                    del.setTextSize(th.metaSize);
                    del.setGravity(android.view.Gravity.CENTER);
                    del.setTextColor(0xFFFF6B9A);
                    del.setOnClickListener(v -> { working.remove(n); removed.add(n); run(); });
                    cell.addView(del, new LinearLayout.LayoutParams(dp(56), dp(24)));
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
                    clp.setMargins(0, 0, dp(8), 0);
                    strip.addView(cell, clp);
                }
                if (working.isEmpty()) {
                    TextView none = new TextView(DetailActivity.this);
                    none.setText("这一轮没有图片");
                    none.setTextSize(th.metaSize);
                    none.setTextColor(th.textMuted);
                    strip.addView(none);
                }
            }
        };
        refresh.run();

        addImg.setOnClickListener(v -> {
            editTargetRound = r;               // 选图后回填到这一轮
            editTargetWorking = working;
            editTargetRefresh = refresh;
            editTargetRemoved = removed;
            pickImagesForEdit();
        });

        UiComponents.dialog(this)
                .setTitle("修改第 " + (idx + 1) + " 轮")
                .setView(box)
                .setPositiveButton("保存", (d, w) -> {
                    String s = et.getText().toString().trim();
                    if (s.isEmpty() && working.isEmpty()) return;
                    r.text = s;
                    r.images.clear();
                    r.images.addAll(working);
                    for (String n : removed) {
                        if (!r.images.contains(n) && !hasImageElsewhere(n)) MemoImageStore.delete(this, n);
                    }
                    store.save(all);
                    render();
                })
                .setNegativeButton("算了", null)
                .show();
    }

    /** 这张图还有没有别的轮次在用（别删别人正在用的）。 */
    private boolean hasImageElsewhere(String name) {
        for (MemoStore.Round rr : memo.rounds) {
            if (rr.images != null && rr.images.contains(name)) return true;
        }
        return false;
    }

    // ---- 修改流程里的选图（回填给 editRound）----
    private MemoStore.Round editTargetRound;
    private java.util.List<String> editTargetWorking;
    private java.util.List<String> editTargetRemoved;
    private Runnable editTargetRefresh;
    private static final int REQ_EDIT_IMAGE = 7702;

    private void pickImagesForEdit() {
        try {
            android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(android.content.Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            i.putExtra(android.content.Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(i, REQ_EDIT_IMAGE);
        } catch (Throwable t) {
            Toast.makeText(this, "打不开相册：" + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    /** 删掉这些轮次时，把没人再用的图片文件也清掉（v1.2，别让图永远占着空间）。 */
    private void cleanupImagesOf(java.util.List<MemoStore.Round> rounds) {
        java.util.List<String> candidates = new ArrayList<>();
        for (MemoStore.Round r : rounds) {
            if (r.images == null) continue;
            for (String n : r.images) if (!candidates.contains(n)) candidates.add(n);
        }
        if (candidates.isEmpty()) return;
        // 这些轮次即将被移除，所以在"剩下的轮次"里查有没有别人还在用
        for (String n : candidates) {
            boolean used = false;
            for (MemoStore.Round rr : memo.rounds) {
                if (rounds.contains(rr)) continue;
                if (rr.images != null && rr.images.contains(n)) { used = true; break; }
            }
            if (!used) MemoImageStore.delete(this, n);
        }
    }

    private void deleteRound(final int idx) {
        UiComponents.dialog(this)
                .setTitle("删除第 " + (idx + 1) + " 轮？")
                .setMessage("这一轮的内容和它的回答都会删掉。\n24 小时内可以点右上角「恢复」找回来。")
                .setPositiveButton("删掉", (d, w) -> {
                    MemoStore.Round r = memo.rounds.get(idx);
                    java.util.List<MemoStore.Round> gone = new ArrayList<>();
                    gone.add(r);
                    cleanupImagesOf(gone);      // v1.2：这一轮的图没别人用就删文件
                    // 先放进回收站（连它下面所有回答/总结）
                    TrashStore.Item it = new TrashStore.Item();
                    it.id = System.currentTimeMillis();
                    it.memoId = memo.id;
                    it.deletedAt = it.id;
                    it.kind = "round";
                    it.rid = r.rid;                       // 编号永久保留，删了也不回收
                    it.roundText = r.text;
                    it.roundCreated = r.created;
                    it.label = "编号 " + r.rid + " · " + shortText(r.text, 18);
                    for (MemoStore.Answer a : memo.answers) {
                        if (a.rid == r.rid) it.answers.add(a);
                    }
                    trash.add(it);

                    memo.rounds.remove(idx);
                    List<MemoStore.Answer> keep = new ArrayList<>();
                    for (MemoStore.Answer a : memo.answers) {
                        if (a.rid == r.rid) continue;         // 这一轮的回答一起走
                        keep.add(a);                          // 别的轮次编号不变，不用挪
                    }
                    memo.answers.clear();
                    memo.answers.addAll(keep);
                    store.save(all);
                    selMap.clear();
                    modeMap.clear();
                    render();
                })
                .setNegativeButton("算了", null)
                .show();
    }

    /** 右上角「恢复」：列出这个备忘 24 小时内删掉的东西，按编号排序。 */
    private void showRestore() {
        final List<TrashStore.Item> items = trash.forMemo(memo.id);
        if (items.isEmpty()) {
            Toast.makeText(this, "最近 24 小时没有删掉的东西", Toast.LENGTH_SHORT).show();
            return;
        }
        // 排序：先轮次（按编号升序），再回答（按编号升序、同轮按删除时间）
        java.util.Collections.sort(items, new java.util.Comparator<TrashStore.Item>() {
            @Override public int compare(TrashStore.Item a, TrashStore.Item b) {
                boolean ra = "round".equals(a.kind), rb = "round".equals(b.kind);
                if (ra != rb) return ra ? -1 : 1;
                if (a.rid != b.rid) return Long.compare(a.rid, b.rid);
                return Long.compare(a.deletedAt, b.deletedAt);
            }
        });
        String[] labels = new String[items.size()];
        for (int i = 0; i < items.size(); i++) {
            TrashStore.Item it = items.get(i);
            String extra = "round".equals(it.kind)
                    ? ("（含 " + it.answers.size() + " 条回答）")
                    : "";
            labels[i] = it.label + extra;
        }
        UiComponents.dialog(this)
                .setTitle("恢复 · 24 小时内 · 按编号排序")
                .setItems(labels, (d, which) -> restoreItem(items.get(which)))
                .setNegativeButton("关闭", null)
                .show();
    }

    private void restoreItem(final TrashStore.Item it) {
        if ("round".equals(it.kind)) {
            MemoStore.Round r = new MemoStore.Round();
            r.rid = it.rid;                            // 原编号原样还回去
            r.text = it.roundText;
            r.created = it.roundCreated;
            memo.insertByRid(r);                       // 按编号自动插回正确位置
            for (MemoStore.Answer a : it.answers) {
                a.rid = it.rid;
                memo.answers.add(a);
            }
            memo.sortAnswers();
        } else if (it.answer != null) {
            memo.answers.add(it.answer);
            memo.sortAnswers();
        }
        store.save(all);
        trash.remove(it.id);
        selMap.clear();
        modeMap.clear();
        reload();
        Toast.makeText(this, "已恢复", Toast.LENGTH_SHORT).show();
    }

    private String shortText(String s, int n) {
        String t = s == null ? "" : s.replace('\n', ' ').trim();
        return t.length() > n ? t.substring(0, n) + "…" : t;
    }

    /** 选图（SAF，不需要权限）。选完在后台落盘，再开"追加信息"让人同时写文字。 */
    private void pickImage() {
        try {
            android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(android.content.Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            i.putExtra(android.content.Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(i, REQ_PICK_IMAGE);
        } catch (Throwable t) {
            Toast.makeText(this, "打不开相册：" + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;

        // 修改流程：选完图回填到编辑中的那一轮
        if (req == REQ_EDIT_IMAGE) {
            final java.util.List<android.net.Uri> uris2 = new ArrayList<>();
            android.content.ClipData clip2 = data.getClipData();
            if (clip2 != null) {
                for (int k = 0; k < clip2.getItemCount(); k++) uris2.add(clip2.getItemAt(k).getUri());
            } else if (data.getData() != null) uris2.add(data.getData());
            if (uris2.isEmpty()) return;
            new Thread(() -> {
                final java.util.List<String> saved = new ArrayList<>();
                for (android.net.Uri u : uris2) {
                    String n = MemoImageStore.save(DetailActivity.this, u);
                    if (n != null) saved.add(n);
                }
                runOnUiThread(() -> {
                    if (editTargetWorking != null) {
                        editTargetWorking.addAll(saved);
                        if (editTargetRefresh != null) editTargetRefresh.run();
                    }
                });
            }).start();
            return;
        }

        if (req != REQ_PICK_IMAGE) return;
        final java.util.List<android.net.Uri> uris = new ArrayList<>();
        android.content.ClipData clip = data.getClipData();
        if (clip != null) {
            for (int k = 0; k < clip.getItemCount(); k++) uris.add(clip.getItemAt(k).getUri());
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (uris.isEmpty()) return;
        Toast.makeText(this, "正在处理图片…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            final java.util.List<String> saved = new ArrayList<>();
            for (android.net.Uri u : uris) {
                String n = MemoImageStore.save(DetailActivity.this, u);
                if (n != null) saved.add(n);
            }
            runOnUiThread(() -> {
                if (saved.isEmpty()) {
                    Toast.makeText(DetailActivity.this, "这张图读不出来，换一张试试", Toast.LENGTH_SHORT).show();
                    return;
                }
                pendingImages.addAll(saved);
                refreshPendingStrip();
                appendRound(null);           // 直接接着写文字：图文同一轮
            });
        }).start();
    }

    /** 底部缩略图条：已选、还没加进去的图片（两行高）；不选图时它不占位置。 */
    private void refreshPendingStrip() {
        if (pendingStrip == null) {
            pendingStrip = new LinearLayout(this);
            pendingStrip.setOrientation(LinearLayout.HORIZONTAL);
            pendingStrip.setPadding(dp(4), dp(4), dp(4), dp(4));
            // 挂在滚动区和底部栏之间（不占位置时就隐藏）
            if (root != null) {
                int idx = Math.max(0, root.getChildCount() - 1);
                root.addView(pendingStrip, idx, new LinearLayout.LayoutParams(-1, -2));
            }
        }
        pendingStrip.removeAllViews();
        if (pendingImages.isEmpty()) {
            pendingStrip.setVisibility(android.view.View.GONE);
            return;
        }
        pendingStrip.setVisibility(android.view.View.VISIBLE);
        int h = dp(40);                          // ★ 两行高
        SkinPack theme = UiTheme.current();
        for (final String n : new ArrayList<>(pendingImages)) {
            TextView chip = new TextView(this);
            chip.setText("🖼");
            chip.setTextSize(theme.metaSize);
            chip.setGravity(android.view.Gravity.CENTER);
            chip.setBackground(UiDrawables.card(this, theme));
            chip.setPadding(dp(6), 0, dp(6), 0);
            chip.setOnClickListener(v -> {
                pendingImages.remove(n);
                MemoImageStore.delete(DetailActivity.this, n);
                refreshPendingStrip();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(56), h);
            lp.setMargins(0, 0, dp(6), 0);
            pendingStrip.addView(chip, lp);
        }
    }

    private void appendRound(String preset) {
        EditText et = new EditText(this);
        if (!pendingImages.isEmpty()) et.setHint("给这张图配一句话（不写也行，点「加上」就只存图）");
        et.setHint("补充什么？比如：我用的是华为平板");
        et.setText(preset == null ? "" : preset);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        UiComponents.dialog(this)
                .setTitle("追加信息")
                .setView(et)
                .setPositiveButton("加上", (d, w) -> addRound(et.getText().toString()))
                .setNegativeButton("算了", null)
                .show();
    }

    private void addRound(String s) {
        String text = s == null ? "" : s.trim();
        // v1.2：图文可以同时加；也可以只有图没有字
        if (text.isEmpty() && pendingImages.isEmpty()) return;
        MemoStore.Round r = new MemoStore.Round();
        r.rid = memo.allocateRid();      // 新编号只看"用过的最大号"，删掉的号不回收
        r.text = text;
        r.images.addAll(pendingImages);
        pendingImages.clear();
        if (pendingStrip != null) refreshPendingStrip();
        r.created = System.currentTimeMillis();
        memo.rounds.add(r);
        memo.rounds.sort((a, b) -> Long.compare(a.rid, b.rid));
        store.save(all);
        render();
    }

    // ---------- 问 AI ----------

    /** 咨询全部：把到这一轮为止的所有轮次一起问（天然带上下文，不需要主题）。 */
    private void consultAll(int pos) {
        List<Integer> picks = new ArrayList<>();
        for (int i = 0; i <= pos && i < memo.rounds.size(); i++) picks.add(i);
        enqueueAsk(picks, false, true);
    }

    /** 咨询部分：勾轮次 + 两个开关（携带主题 / 携带上下文）。 */
    private void consultPartial(final int pos) {
        if (memo.rounds.isEmpty()) return;
        final int n = memo.rounds.size();
        final int THEME = n, CTX = n + 1;                 // 两个选项行在列表末尾
        final String[] items = new String[n + 2];
        final boolean[] checked = new boolean[n + 2];
        for (int i = 0; i < n; i++) {
            MemoStore.Round r = memo.rounds.get(i);
            items[i] = "第 " + (i + 1) + " 轮 · 编号" + r.rid + "：" + shortText(r.text, 16);
            checked[i] = i <= pos;
        }
        items[THEME] = "＋ 携带主题：" + shortText(memo.firstText(), 14);
        items[CTX] = "＋ 携带上下文：带上选中各轮的回答和总结";
        checked[THEME] = true;
        checked[CTX] = false;

        UiComponents.dialog(this)
                .setTitle("咨询部分")
                .setMultiChoiceItems(items, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("去问", (d, w) -> {
                    List<Integer> picks = new ArrayList<>();
                    for (int i = 0; i < n; i++) if (checked[i]) picks.add(i);
                    if (picks.isEmpty()) {
                        Toast.makeText(this, "至少要勾一轮", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    enqueueAsk(picks, checked[THEME], checked[CTX]);
                })
                .setNegativeButton("算了", null)
                .show();
    }

    private void enqueueAsk(List<Integer> picks, boolean withTheme, boolean withContext) {
        if (picks.isEmpty()) return;
        List<String> texts = new ArrayList<>();
        List<String> answers = new ArrayList<>();
        List<String> summaries = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        List<Long> rids = new ArrayList<>();
        List<String> imgs = new ArrayList<>();
        for (int pos : picks) {
            MemoStore.Round r = memo.rounds.get(pos);
            if (r.images != null) for (String n : r.images) if (!imgs.contains(n)) imgs.add(n);
            texts.add(r.text);
            List<MemoStore.Answer> na = normalOf(r.rid);
            List<MemoStore.Answer> su = summaryOf(r.rid);
            answers.add(na.isEmpty() ? "" : na.get(na.size() - 1).text);
            summaries.add(su.isEmpty() ? "" : su.get(su.size() - 1).text);
            labels.add("第 " + (pos + 1) + " 轮");
            rids.add(r.rid);
        }
        MemoStore.Round target = memo.rounds.get(picks.get(picks.size() - 1));

        AiQueue.Task t = new AiQueue.Task();
        t.memoId = memo.id;
        t.rid = target.rid;
        t.prompt = Constraints.buildConsult(memo.firstText(), labels, texts,
                answers, summaries, withTheme, withContext);
        t.refLabels = labels;
        t.refRids = rids;
        t.theme = withTheme;
        t.ctx = withContext;
        t.imageNames = imgs;                 // v1.2：这几轮里的图一起发
        android.util.Log.i("AI", "consult rid=" + target.rid + " rounds=" + picks
                + " imgs=" + imgs.size()
                + " theme=" + withTheme + " ctx=" + withContext);
        android.util.Log.i("PROMPT", t.prompt);      // 把实际发出去的全文留档，方便核对
        AiQueue.enqueue(t);
        Toast.makeText(this, "已加入队列（" + picks.size() + " 轮"
                + (withTheme ? " · 带主题" : "") + (withContext ? " · 带上下文" : "") + "）",
                Toast.LENGTH_SHORT).show();
    }

    /** 总结：先弹框让你勾选要合并哪几条，再交给 AI 综合。 */
    private void summarize(final long rid) {
        final List<MemoStore.Answer> pool = new ArrayList<>();
        for (MemoStore.Answer a : memo.answers) if (a.rid == rid) pool.add(a);
        if (pool.size() < 2) {
            Toast.makeText(this, "至少要有两条才值得总结", Toast.LENGTH_SHORT).show();
            return;
        }

        final String[] items = new String[pool.size()];
        final String[] tags = new String[pool.size()];
        final boolean[] checked = new boolean[pool.size()];
        int nAns = 0, nSum = 0;
        for (int i = 0; i < pool.size(); i++) {
            MemoStore.Answer a = pool.get(i);
            String tag = a.summary ? ("总结" + (++nSum)) : ("回答" + (++nAns));
            tags[i] = tag;
            String head = a.text.replace('\n', ' ');
            if (head.length() > 32) head = head.substring(0, 32) + "…";
            items[i] = tag + "：" + head;
            checked[i] = !a.summary;        // 默认勾普通回答，不勾已有总结
        }

        UiComponents.dialog(this)
                .setTitle("选哪几条去总结")
                .setMultiChoiceItems(items, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("总结", (d, w) -> {
                    List<String> picks = new ArrayList<>();
                    List<String> labels = new ArrayList<>();
                    List<Long> ids = new ArrayList<>();
                    for (int i = 0; i < pool.size(); i++) {
                        if (!checked[i]) continue;
                        picks.add(pool.get(i).text);
                        labels.add(tags[i]);
                        ids.add(pool.get(i).created);
                    }
                    if (picks.size() < 2) {
                        Toast.makeText(this, "至少要勾两条", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    enqueueSummary(rid, picks, labels, ids);
                })
                .setNegativeButton("算了", null)
                .show();
    }

    private void enqueueSummary(long rid, List<String> picks, List<String> labels, List<Long> ids) {
        MemoStore.Round src = memo.byRid(rid);
        StringBuilder sb = new StringBuilder();
        sb.append("你在帮我解决这件事：")
          .append(src == null ? "" : src.text).append("\n\n");
        sb.append("之前给过 ").append(picks.size()).append(" 个回答：\n");
        for (int i = 0; i < picks.size(); i++) {
            sb.append("\n回答").append(i + 1).append("：").append(picks.get(i)).append("\n");
        }
        sb.append("\n请把这几个回答综合成一份更靠谱的结论：");
        sb.append("保留一致的部分，去掉互相矛盾里不可靠的那个，");
        sb.append("补上漏掉的关键步骤。说人话，别用专业词，直接给能照做的做法。");

        AiQueue.Task t = new AiQueue.Task();
        t.memoId = memo.id;
        t.rid = rid;
        t.prompt = sb.toString();
        t.summary = true;
        t.srcLabels = labels;
        t.srcIds = ids;
        android.util.Log.i("AI", "summary clicked rid=" + rid + " picked=" + picks.size()
                + " labels=" + labels);
        AiQueue.enqueue(t);
        Toast.makeText(this, "已加入队列（总结 " + picks.size() + " 条）", Toast.LENGTH_SHORT).show();
    }

    /** 点「⋯ 溯源」：这一条是基于哪几轮问的；总结再加一段"由哪几条合成"。 */
    private void showTrace(final MemoStore.Answer ans) {
        final List<String> items = new ArrayList<>();
        final List<MemoStore.Answer> jumpToAnswer = new ArrayList<>();

        // 谁答的 + 提问时带了什么（用户 2026-11-08 要求这里更详细）
        items.add("AI：" + (ans.ai == null || ans.ai.isEmpty()
                ? "早期版本（没记录）" : Settings.label(ans.ai)));
        jumpToAnswer.add(null);
        items.add("携带主题：" + (ans.withTheme ? "是" : "否")
                + "    携带上下文：" + (ans.withCtx ? "是" : "否"));
        jumpToAnswer.add(null);

        for (MemoStore.Answer.Ref ref : ans.refs) {
            MemoStore.Round r = memo.byRid(ref.rid);
            if (r == null) {
                items.add("轮次 " + ref.label + "（已删除）");
            } else {
                items.add("轮次 " + ref.label + "： " + shortText(r.text, 22));
            }
            jumpToAnswer.add(null);
        }
        for (MemoStore.Answer.Src s : ans.srcs) {
            MemoStore.Answer hit = null;
            for (MemoStore.Answer a : memo.answers) {
                if (a.created == s.id) { hit = a; break; }
            }
            if (hit == null) {
                items.add("合成来源 " + s.label + "（已删除）");
            } else {
                items.add("合成来源 " + s.label + "： " + shortText(hit.text, 22));
            }
            jumpToAnswer.add(hit);
        }

        if (items.isEmpty()) {
            Toast.makeText(this, "这条没有记录来源（老版本生成的）", Toast.LENGTH_SHORT).show();
            return;
        }
        UiComponents.dialog(this)
                .setTitle(ans.summary ? "这条总结是怎么来的" : "这条回答是基于哪几轮")
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    MemoStore.Answer hit = jumpToAnswer.get(which);
                    if (hit == null) return;            // 轮次那一行只用来"看"，不跳
                    jumpTo(hit);
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    /** 跳到某条答案所在的视图和位置。 */
    private void jumpTo(MemoStore.Answer target) {
        int mode = target.summary ? 1 : 0;
        List<MemoStore.Answer> list = target.summary ? summaryOf(target.rid) : normalOf(target.rid);
        int idx = list.indexOf(target);
        if (idx < 0) return;
        modeMap.put(target.rid, mode);
        selMap.put(selKey(target.rid, mode), idx);
        render();
    }

    private String lastAnswer(long rid) {
        List<MemoStore.Answer> l = normalOf(rid);     // 多轮追问带的是"普通回答"，不带总结
        if (l.isEmpty()) l = summaryOf(rid);
        return l.isEmpty() ? "" : l.get(l.size() - 1).text;
    }
}