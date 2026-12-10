package com.ryuulee.memowhale;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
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
import android.widget.Toast;

import com.ryuulee.memowhale.ui.FolderUi;
import com.ryuulee.memowhale.ui.PixelArt;
import com.ryuulee.memowhale.ui.PixelTransition;
import com.ryuulee.memowhale.ui.SkinLoader;
import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiComponents;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {

    private final List<MemoStore.Memo> memos = new ArrayList<>();
    /** 最近一次收藏/取消收藏的卡片，用于入位平滑过渡动画。 */
    private long lastStarToggledId = -1L;
    private long lastStarToggledAt = 0L;
    private final List<MemoStore.Memo> visibleMemos = new ArrayList<>();
    private final Set<Long> selectedForDelete = new HashSet<>();
    private Map<Long, FolderStore.Folder> folderMap = new HashMap<>();
    private long activeFolderFilter = FolderUi.FILTER_ALL;
    private MemoStore store;
    private TrashStore trash;
    private MemoAdapter adapter;
    private TextView emptyView;
    private TextView topBadge;
    private LinearLayout folderBarBtn;
    private LinearLayout folderFilterStrip;
    private ListView listView;
    private FolderUi.FolderDesktopOverlay folderDesktopOverlay;
    private FolderUi.DragHostLayout dragHost;
    private Button plusBtn;
    private LinearLayout deleteRow;
    private Button batchDeleteBtn;
    private LinearLayout actionRow;
    private Button actUpBtn;
    private Button actDownBtn;
    private Button actStarBtn;
    private boolean deleteMode = false;
    private long actionSelectedId = -1L;
    private long deleteModeEnteredAt = 0L;
    private Paint grayCardPaint;
    private boolean inFakeOtherworld = false;
    private String renderedSkinId = SkinPack.DEFAULT_ID;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        SkinLoader.restoreSavedIfNeeded(this);
        if (RuoyiTakeover.isActive(this)) {
            inFakeOtherworld = true;
            setContentView(OtherworldFakePages.buildFakeMemos(this));
            PixelTransition.playIfNeeded(this);
            return;
        }
        SkinPack sp = UiTheme.current();
        renderedSkinId = sp.id;
        UiTheme.applySystemBars(this, sp);
        // ★ 隐藏的 WebView 会抢焦点把输入法顶出来，这里默认不弹
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        store = new MemoStore(this);
        trash = new TrashStore(this);

        folderDesktopOverlay = new FolderUi.FolderDesktopOverlay(this, CardOps.KIND_MEMO,
                new FolderUi.DesktopCallbacks() {
                    @Override public List<FolderUi.RootItem> loadRootItems() {
                        List<FolderUi.RootItem> out = new ArrayList<>();
                        for (MemoStore.Memo m : memos) {
                            if (m.folderId <= 0L) {
                                boolean rn = m.customTitle != null && !m.customTitle.trim().isEmpty();
                                out.add(new FolderUi.RootItem(m.id, CardOps.displayName(m), m.folderId, rn));
                            }
                        }
                        return out;
                    }
                    @Override public void onPickFolder(long folderId) {
                        activeFolderFilter = folderId;
                        refresh();
                    }
                    @Override public void onOpenCard(long cardId) {
                        for (MemoStore.Memo m : memos) {
                            if (m.id == cardId) { openMemo(m); return; }
                        }
                    }
                    @Override public void onDataChanged() { refresh(); }
                });

        dragHost = new FolderUi.DragHostLayout(this, CardOps.KIND_MEMO,
                new FolderUi.DragHostCallbacks() {
                    @Override public void onLongPressClick(long cardId) {
                        enterActionMode(cardId);
                    }
                    @Override public void onDragStart(long cardId) {
                        if (actionSelectedId != -1L) exitActionMode();
                        adapter.notifyDataSetChanged();
                    }
                    @Override public boolean onDragReorder(int fromPos, int toPos) {
                        return swapVisibleMemos(fromPos, toPos);
                    }
                    @Override public void onDragEnd(boolean reordered, boolean movedToFolder) {
                        if (reordered) {
                            store.save(memos);
                        }
                        if (movedToFolder || reordered) {
                            refresh();
                        } else {
                            adapter.notifyDataSetChanged();
                        }
                    }
                    @Override public LinearLayout getTopFolderButton() { return folderBarBtn; }
                    @Override public boolean isFolderFilterActive() { return activeFolderFilter != FolderUi.FILTER_ALL; }
                    @Override public ListView getListView() { return listView; }
                }, folderDesktopOverlay);
        folderDesktopOverlay.attachDragHost(dragHost);

        FrameLayout root = dragHost;
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));
        if (sp.ambientGlow && sp.ambientGlowAlpha > 0) {
            root.addView(new PixelArt.AmbientNeonGlowView(this, sp),
                    new FrameLayout.LayoutParams(-1, -1));
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(sp.spaceLg), dp(14), dp(sp.spaceMd), dp(sp.spaceLg));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        PixelArt.PixelSpriteView logo = new PixelArt.PixelSpriteView(this, PixelArt.SPRITE_TAB_MEMO, 2, 0, sp);
        LinearLayout.LayoutParams lgLp = new LinearLayout.LayoutParams(-2, -2);
        lgLp.setMargins(0, 0, dp(sp.spaceSm), 0);
        bar.addView(logo, lgLp);

        TextView title = new TextView(this);
        title.setText("备忘鲸");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 4);
        bar.addView(title);

        topBadge = UiComponents.tutorialBadge(this, sp, TutorialActivity.PAGE_MEMO, sp.accentPink);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.setMargins(dp(8), 0, 0, 0);
        bar.addView(topBadge, blp);

        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));

        folderBarBtn = FolderUi.createTopBarFolderButton(this, sp, false);
        folderBarBtn.setOnClickListener(v -> openFolderBrowser());
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(-2, dp(40));
        flp.setMargins(0, 0, dp(6), 0);
        bar.addView(folderBarBtn, flp);

        // 右上角「＋」：新建备忘 / 删除条目 / 恢复条目；删除模式下切为「完成」退出删除模式
        plusBtn = new Button(this);
        plusBtn.setText("＋");
        plusBtn.setTextSize(sp.titleSize + 3);
        UiComponents.styleBarButton(plusBtn, this, sp, sp.accent, sp.accentAlt);
        plusBtn.setPadding(0, 0, 0, 0);
        plusBtn.setOnClickListener(v -> {
            if (deleteMode) exitDeleteMode();
            else if (actionSelectedId != -1L) exitActionMode();
            else showAddMenu();
        });
        bar.addView(plusBtn, new LinearLayout.LayoutParams(dp(44), dp(40)));

        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        folderFilterStrip = FolderUi.buildFilterStrip(this, sp,
                this::openFolderBrowser,
                () -> {
                    activeFolderFilter = FolderUi.FILTER_ALL;
                    refresh();
                });
        LinearLayout.LayoutParams fslp = new LinearLayout.LayoutParams(-1, -2);
        fslp.setMargins(dp(10), dp(8), dp(10), 0);
        col.addView(folderFilterStrip, fslp);

        ListView lv = new ListView(this);
        listView = lv;
        lv.setDivider(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        lv.setDividerHeight(dp(6));
        lv.setPadding(dp(10), dp(sp.spaceMd), dp(10), dp(215));
        lv.setClipToPadding(false);
        lv.setSelector(android.R.color.transparent);
        adapter = new MemoAdapter();
        lv.setAdapter(adapter);
        col.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1));

        emptyView = new TextView(this);
        emptyView.setText("还没有备忘\n\n点右上角「＋」记一条");
        UiComponents.styleEmptyView(emptyView, this, sp);
        col.addView(emptyView, new LinearLayout.LayoutParams(-1, 0, 1));

        // 删除模式下勾选卡片后冒出的底部批量操作栏（平时隐藏）
        deleteRow = new LinearLayout(this);
        deleteRow.setOrientation(LinearLayout.HORIZONTAL);

        batchDeleteBtn = new Button(this);
        batchDeleteBtn.setText("✕ 删除已选");
        batchDeleteBtn.setTextSize(sp.bodySize + 1);
        UiComponents.styleDangerButton(batchDeleteBtn, this);
        batchDeleteBtn.setOnClickListener(v -> deleteSelectedMemos());
        deleteRow.addView(batchDeleteBtn, new LinearLayout.LayoutParams(0, dp(52), 1.6f));

        Button clearSelBtn = new Button(this);
        clearSelBtn.setText("清空选中");
        clearSelBtn.setTextSize(sp.bodySize);
        UiComponents.styleNeutralButton(clearSelBtn, this, sp);
        clearSelBtn.setOnClickListener(v -> {
            selectedForDelete.clear();
            updateDeleteBar();
            adapter.notifyDataSetChanged();
        });
        LinearLayout.LayoutParams lpClear = new LinearLayout.LayoutParams(0, dp(52), 1f);
        lpClear.setMargins(dp(10), 0, 0, 0);
        deleteRow.addView(clearSelBtn, lpClear);

        FrameLayout.LayoutParams lpDel = new FrameLayout.LayoutParams(-1, dp(52));
        lpDel.gravity = Gravity.BOTTOM;
        lpDel.setMargins(dp(16), 0, dp(16), dp(86));
        root.addView(deleteRow, lpDel);
        deleteRow.setVisibility(View.GONE);

        // 长按卡片进入单条选中编辑态（无右侧红 X）：底部浮出两排像素操作键（排序/收藏/删除/完成 + 移入文件夹/卡片改名）
        actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.VERTICAL);

        LinearLayout actTopRow = new LinearLayout(this);
        actTopRow.setOrientation(LinearLayout.HORIZONTAL);
        actTopRow.setGravity(Gravity.CENTER_VERTICAL);

        actUpBtn = makeActionBtn("▲", sp, true);
        actUpBtn.setOnClickListener(v -> moveActionMemo(-1));
        actTopRow.addView(actUpBtn, new LinearLayout.LayoutParams(0, dp(44), 0.78f));

        actDownBtn = makeActionBtn("▼", sp, true);
        actDownBtn.setOnClickListener(v -> moveActionMemo(1));
        LinearLayout.LayoutParams lpDn = new LinearLayout.LayoutParams(0, dp(44), 0.78f);
        lpDn.setMargins(dp(6), 0, 0, 0);
        actTopRow.addView(actDownBtn, lpDn);

        actStarBtn = makeActionBtn("★ 收藏", sp, false);
        UiComponents.styleAmberButton(actStarBtn, this, sp);
        actStarBtn.setOnClickListener(v -> toggleStarActionMemo());
        LinearLayout.LayoutParams lpSt = new LinearLayout.LayoutParams(0, dp(44), 1.32f);
        lpSt.setMargins(dp(6), 0, 0, 0);
        actTopRow.addView(actStarBtn, lpSt);

        Button actDelBtn = makeActionBtn("删除", sp, false);
        UiComponents.styleDangerButton(actDelBtn, this, sp);
        actDelBtn.setOnClickListener(v -> deleteActionMemo());
        LinearLayout.LayoutParams lpAd = new LinearLayout.LayoutParams(0, dp(44), 0.96f);
        lpAd.setMargins(dp(6), 0, 0, 0);
        actTopRow.addView(actDelBtn, lpAd);

        Button actDoneBtn = makeActionBtn("完成", sp, true);
        actDoneBtn.setOnClickListener(v -> exitActionMode());
        LinearLayout.LayoutParams lpOk = new LinearLayout.LayoutParams(0, dp(44), 0.92f);
        lpOk.setMargins(dp(6), 0, 0, 0);
        actTopRow.addView(actDoneBtn, lpOk);

        actionRow.addView(actTopRow, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout actSubRow = new LinearLayout(this);
        actSubRow.setOrientation(LinearLayout.HORIZONTAL);
        actSubRow.setGravity(Gravity.CENTER_VERTICAL);

        Button actMoveFolderBtn = makeActionBtn("移动到文件夹", sp, false);
        UiComponents.styleCyanButton(actMoveFolderBtn, this, sp);
        actMoveFolderBtn.setOnClickListener(v -> moveActionMemoToFolder());
        actSubRow.addView(actMoveFolderBtn, new LinearLayout.LayoutParams(0, dp(42), 1.25f));

        Button actRenameBtn = makeActionBtn("卡片改名", sp, true);
        actRenameBtn.setOnClickListener(v -> renameActionMemo());
        LinearLayout.LayoutParams lpRn = new LinearLayout.LayoutParams(0, dp(42), 1f);
        lpRn.setMargins(dp(8), 0, 0, 0);
        actSubRow.addView(actRenameBtn, lpRn);

        LinearLayout.LayoutParams lpSub = new LinearLayout.LayoutParams(-1, -2);
        lpSub.setMargins(0, dp(6), 0, 0);
        actionRow.addView(actSubRow, lpSub);

        FrameLayout.LayoutParams lpAct = new FrameLayout.LayoutParams(-1, -2);
        lpAct.gravity = Gravity.BOTTOM;
        lpAct.setMargins(dp(12), 0, dp(12), dp(86));
        root.addView(actionRow, lpAct);
        actionRow.setVisibility(View.GONE);

        // 选中删除时的整体卡片去色灰化画笔（Hardware Layer ColorMatrix）
        grayCardPaint = new Paint();
        ColorMatrix sat = new ColorMatrix();
        sat.setSaturation(0f);
        ColorMatrix dim = new ColorMatrix(new float[]{
                0.68f, 0, 0, 0, 0,
                0, 0.68f, 0, 0, 0,
                0, 0, 0.68f, 0, 0,
                0, 0, 0, 0.88f, 0
        });
        sat.postConcat(dim);
        grayCardPaint.setColorFilter(new ColorMatrixColorFilter(sat));

        // 底部三栏（条目/圆桌/我的）
        LinearLayout nav = BottomBar.build(this, BottomBar.MEMOS);
        FrameLayout.LayoutParams lpNav = new FrameLayout.LayoutParams(-1, -2);
        lpNav.gravity = Gravity.BOTTOM;
        root.addView(nav, lpNav);

        // 电脑桌面式文件夹主页面内嵌浮层（置顶，保障悬停自动打开时不打断触摸流）
        root.addView(folderDesktopOverlay, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
        PixelTransition.playIfNeeded(this);
        // 2026-12-02：新用户第一次打开自动弹一次极简教程（只讲最关键的几步）
        if (!Settings.tutorialSeen(this)) {
            getWindow().getDecorView().postDelayed(() -> {
                try {
                    if (!isFinishing()) TutorialActivity.open(this, TutorialActivity.PAGE_MEMO);
                } catch (Throwable ignored) { }
            }, 900);
        }
        PixelTransition.playSplashIfNeeded(this);

        AiQueue.setHost(OWNER, this::pumpQueue);
    }

    private static final String OWNER = "main";

    @Override
    protected void onResume() {
        super.onResume();
        if (inFakeOtherworld != RuoyiTakeover.isActive(this)) {
            recreate();
            return;
        }
        if (inFakeOtherworld) return;
        if (!UiTheme.current().id.equals(renderedSkinId)) {
            recreate();
            return;
        }
        refresh();
        AiQueue.setHost(OWNER, this::pumpQueue);
        pumpQueue();
    }

    private AiProvider queueAi;

    private void pumpQueue() {
        if (AiQueue.isBusy()) return;
        final AiQueue.Task task = AiQueue.peek();
        if (task == null) return;
        final int myEpoch = AiQueue.epoch();
        AiQueue.setBusy(true);
        android.util.Log.i("AI", "pump start owner=main busy=true rid=" + task.rid
                + " summary=" + task.summary);
        if (queueAi == null) queueAi = Providers.create(Settings.primary(this), this, (FrameLayout) findViewById(android.R.id.content));
        AiQueue.progress("正在问 AI…");
        queueAi.ask(task.prompt, new AiProvider.Cb() {
            @Override public void onStage(int stage) { /* 列表页不画进度条 */ }
            @Override public void onProgress(String s) {
                if (AiQueue.epoch() != myEpoch) return;
                AiQueue.progress(s);
            }
            @Override public void onAnswer(String answer) {
                if (AiQueue.epoch() != myEpoch) {
                    android.util.Log.i("AI", "stale answer dropped (main)");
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
                android.util.Log.i("AI", "answer saved (main) len=" + (answer == null ? -1 : answer.length()));
                refresh();
                AiQueue.done(task.memoId, task.rid);
                pumpQueue();
            }
            @Override public void onNeedLogin() {
                String who = queueAi == null ? "AI" : Settings.label(queueAi.name());
                String why = "还没登录 " + who + "。请到「我的 → 打开 " + who + " 对话页」登录";
                AiQueue.fail(task.memoId, why);
                Toast.makeText(MainActivity.this, why, Toast.LENGTH_LONG).show();
            }
            @Override public void onFail(String why) {
                android.util.Log.i("AI", "fail (main) " + why);
                AiQueue.fail(task.memoId, why);
                Toast.makeText(MainActivity.this, why, Toast.LENGTH_LONG).show();
                pumpQueue();
            }
        });
    }
    @Override
    protected void onPause() {
        super.onPause();
        if (inFakeOtherworld) return;
        AiQueue.clearHost(OWNER);
    }

    private void refresh() {
        memos.clear();
        memos.addAll(store.load());
        rebuildVisibleMemos();
    }

    private void openFolderBrowser() {
        if (deleteMode) exitDeleteMode();
        if (actionSelectedId != -1L) exitActionMode();
        if (folderDesktopOverlay != null) {
            folderDesktopOverlay.setActiveFilterId(activeFolderFilter);
            folderDesktopOverlay.openNormal(-1L);
        }
    }

    private boolean swapVisibleMemos(int fromPos, int toPos) {
        if (fromPos < 0 || toPos < 0 || fromPos >= visibleMemos.size() || toPos >= visibleMemos.size()) {
            return false;
        }
        MemoStore.Memo a = visibleMemos.get(fromPos);
        MemoStore.Memo b = visibleMemos.get(toPos);
        int idxA = memos.indexOf(a);
        int idxB = memos.indexOf(b);
        if (idxA < 0 || idxB < 0) return false;
        visibleMemos.set(fromPos, b);
        visibleMemos.set(toPos, a);
        memos.set(idxA, b);
        memos.set(idxB, a);
        adapter.notifyDataSetChanged();
        return true;
    }

    private void rebuildVisibleMemos() {
        SkinPack sp = UiTheme.current();
        folderMap = FolderUi.loadFolderMap(this);
        if (activeFolderFilter > 0L && !folderMap.containsKey(activeFolderFilter)) {
            activeFolderFilter = FolderUi.FILTER_ALL;
        }
        visibleMemos.clear();
        for (MemoStore.Memo m : memos) {
            if (activeFolderFilter == FolderUi.FILTER_ALL) {
                visibleMemos.add(m);
            } else if (activeFolderFilter == FolderUi.FILTER_UNCLASSIFIED) {
                if (m.folderId <= 0L) visibleMemos.add(m);
            } else {
                if (m.folderId == activeFolderFilter) visibleMemos.add(m);
            }
        }
        // 2026-11-30（用户要求）：收藏优先置顶 —— 先收的排第一，第二个收藏排第二；
        // 其余保持原有顺序（手工调序不受影响）。
        java.util.List<MemoStore.Memo> starred = new ArrayList<>();
        java.util.List<MemoStore.Memo> rest = new ArrayList<>();
        for (MemoStore.Memo m : visibleMemos) {
            if (m.starred) starred.add(m); else rest.add(m);
        }
        java.util.Collections.sort(starred, (x, y) -> Long.compare(y.starredAt, x.starredAt));   // 最近收藏的排最前（用户 11-30 改口）
        visibleMemos.clear();
        visibleMemos.addAll(starred);
        visibleMemos.addAll(rest);

        FolderStore.Folder curFolder = (activeFolderFilter > 0L) ? folderMap.get(activeFolderFilter) : null;
        FolderUi.updateFilterStrip(folderFilterStrip, sp, activeFolderFilter, curFolder, visibleMemos.size());
        FolderUi.styleTopBarFolderButton(folderBarBtn, this, sp, activeFolderFilter != FolderUi.FILTER_ALL);
        if (folderDesktopOverlay != null) {
            folderDesktopOverlay.setActiveFilterId(activeFolderFilter);
        }

        if (visibleMemos.isEmpty()) {
            emptyView.setText(activeFolderFilter == FolderUi.FILTER_ALL
                    ? "还没有备忘\n\n点右上角「＋」记一条"
                    : "这个文件夹里还没有备忘\n\n长按任意备忘可「移动到文件夹」");
            emptyView.setVisibility(View.VISIBLE);
        } else {
            emptyView.setVisibility(View.GONE);
        }
        updateActionBar();
        adapter.notifyDataSetChanged();
    }

    private void manualInput() {
        EditText et = new EditText(this);
        et.setHint("写点什么…");
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        UiComponents.dialog(this)
                .setTitle("记一条")
                .setView(et)
                .setPositiveButton("存下", (d, w) -> addMemo(et.getText().toString()))
                .setNegativeButton("算了", null)
                .show();
    }

    private void addMemo(String text) {
        if (text == null) return;
        String clean = text.replaceAll("[\\p{Punct}\\s。，、？！；：“”‘’（）…—]", "");
        if (clean.isEmpty()) return;
        MemoStore.Round r = new MemoStore.Round();
        r.rid = 1;                       // 第一条永远是编号 1
        r.text = text.trim();
        r.created = System.currentTimeMillis();
        MemoStore.Memo m = new MemoStore.Memo();
        m.id = System.currentTimeMillis();
        m.created = r.created;
        m.nextRid = 2;
        m.rounds.add(r);
        m.scenario = Constraints.nameOf(r.text);
        memos.add(0, m);
        store.save(memos);
        refresh();
    }

    /** 单击直接进详情（以前先弹窗，容易误删 —— 用户 2026-11-08 要求改掉）。 */
    private void openMemo(MemoStore.Memo m) {
        Intent i = new Intent(this, DetailActivity.class);
        i.putExtra("id", m.id);
        startActivity(i);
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

    @Override
    public void onBackPressed() {
        if (inFakeOtherworld) {
            super.onBackPressed();
            return;
        }
        if (folderDesktopOverlay != null && folderDesktopOverlay.isOpen()) {
            folderDesktopOverlay.close();
            return;
        }
        if (deleteMode) {
            exitDeleteMode();
            return;
        }
        if (actionSelectedId != -1L) {
            exitActionMode();
            return;
        }
        if (activeFolderFilter != FolderUi.FILTER_ALL) {
            activeFolderFilter = FolderUi.FILTER_ALL;
            refresh();
            return;
        }
        super.onBackPressed();
    }

    /** 右上角「＋」：新建备忘 / 删除条目 / 恢复条目 */
    private void showAddMenu() {
        String[] items = {"⌨  新建一条备忘", "🗑  删除条目", "♻  恢复条目"};
        UiComponents.dialog(this)
                .setItems(items, (d, which) -> {
                    if (which == 0) manualInput();
                    else if (which == 1) enterDeleteMode();
                    else showRestoreMemos();
                })
                .show();
    }

    /** 进入内联删除模式：所有条目右边缩短一截露出红色 X，且支持点击整张卡片灰化+打巨大红 X 多选。 */
    private void enterDeleteMode() {
        if (memos.isEmpty()) {
            Toast.makeText(this, "还没有条目", Toast.LENGTH_SHORT).show();
            return;
        }
        actionSelectedId = -1L;
        deleteMode = true;
        deleteModeEnteredAt = android.os.SystemClock.uptimeMillis();
        selectedForDelete.clear();
        applyDeleteModeChrome();
        updateDeleteBar();
        updateActionBar();
        adapter.notifyDataSetChanged();
    }

    private void exitDeleteMode() {
        if (!deleteMode) return;
        deleteMode = false;
        selectedForDelete.clear();
        applyDeleteModeChrome();
        updateDeleteBar();
        adapter.notifyDataSetChanged();
    }

    private void enterActionMode(long memoId) {
        if (deleteMode) return;
        actionSelectedId = memoId;
        applyDeleteModeChrome();
        updateActionBar();
        adapter.notifyDataSetChanged();
    }

    private void exitActionMode() {
        if (actionSelectedId == -1L) return;
        actionSelectedId = -1L;
        applyDeleteModeChrome();
        updateActionBar();
        adapter.notifyDataSetChanged();
    }

    private int indexOfActionMemo() {
        if (actionSelectedId == -1L) return -1;
        for (int i = 0; i < memos.size(); i++) {
            if (memos.get(i).id == actionSelectedId) return i;
        }
        return -1;
    }

    private void updateActionBar() {
        int idx = indexOfActionMemo();
        if (deleteMode || idx < 0) {
            actionSelectedId = -1L;
            actionRow.setVisibility(View.GONE);
            return;
        }
        MemoStore.Memo m = memos.get(idx);
        actUpBtn.setEnabled(idx > 0);
        actUpBtn.setAlpha(idx > 0 ? 1f : 0.42f);
        actDownBtn.setEnabled(idx < memos.size() - 1);
        actDownBtn.setAlpha(idx < memos.size() - 1 ? 1f : 0.42f);
        actStarBtn.setText(m.starred ? "☆ 取消" : "★ 收藏");
        actionRow.setVisibility(View.VISIBLE);
    }

    private void moveActionMemo(int delta) {
        int newIdx = MemoStore.moveMemo(memos, actionSelectedId, delta);
        if (newIdx < 0) return;
        store.save(memos);
        rebuildVisibleMemos();
    }

    private void toggleStarActionMemo() {
        int idx = indexOfActionMemo();
        if (idx < 0) return;
        MemoStore.Memo m = memos.get(idx);
        m.starred = !m.starred;
        lastStarToggledId = m.id;
        lastStarToggledAt = android.os.SystemClock.uptimeMillis();
        store.save(memos);
        rebuildVisibleMemos();
    }

    private void moveActionMemoToFolder() {
        int idx = indexOfActionMemo();
        if (idx < 0) return;
        MemoStore.Memo m = memos.get(idx);
        FolderUi.showMoveToFolderDialog(this, CardOps.KIND_MEMO, m.id, m.folderId, () -> {
            exitActionMode();
            refresh();
        });
    }

    private void renameActionMemo() {
        int idx = indexOfActionMemo();
        if (idx < 0) return;
        MemoStore.Memo m = memos.get(idx);
        boolean hasCustom = m.customTitle != null && !m.customTitle.trim().isEmpty();
        FolderUi.showRenameCardDialog(this, CardOps.KIND_MEMO, m.id, CardOps.displayName(m), hasCustom, () -> {
            exitActionMode();
            refresh();
        });
    }

    private void deleteActionMemo() {
        int idx = indexOfActionMemo();
        if (idx < 0) return;
        MemoStore.Memo target = memos.get(idx);
        actionSelectedId = -1L;
        applyDeleteModeChrome();
        updateActionBar();
        deleteSingleMemo(target);
    }

    private void applyDeleteModeChrome() {
        SkinPack sp = UiTheme.current();
        if (deleteMode) {
            if (folderBarBtn != null) folderBarBtn.setVisibility(View.GONE);
            UiComponents.stopTutorialBadgePulse(topBadge);
            topBadge.setText("DELETE // MODE");
            topBadge.setTextColor(sp.err);
            topBadge.setBackground(UiDrawables.pill(this, sp, sp.softTint(sp.err), sp.err));
            topBadge.setPadding(dp(7), dp(3), dp(7), dp(3));
            plusBtn.setText("完成");
            plusBtn.setTextSize(sp.bodySize);
            UiComponents.styleBarButton(plusBtn, this, sp, sp.err, sp.err);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) plusBtn.getLayoutParams();
            lp.width = dp(60);
            plusBtn.setLayoutParams(lp);
        } else if (actionSelectedId != -1L) {
            if (folderBarBtn != null) folderBarBtn.setVisibility(View.GONE);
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
            if (folderBarBtn != null) folderBarBtn.setVisibility(View.VISIBLE);
            UiComponents.refreshTutorialBadge(topBadge, this, sp, TutorialActivity.PAGE_MEMO, sp.accentPink);
            plusBtn.setText("＋");
            plusBtn.setTextSize(sp.titleSize + 3);
            UiComponents.styleBarButton(plusBtn, this, sp, sp.accent, sp.accentAlt);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) plusBtn.getLayoutParams();
            lp.width = dp(44);
            plusBtn.setLayoutParams(lp);
        }
    }

    private void updateDeleteBar() {
        int n = selectedForDelete.size();
        if (deleteMode && n > 0) {
            batchDeleteBtn.setText("✕ 删除已选 (" + n + ")");
            deleteRow.setVisibility(View.VISIBLE);
        } else {
            deleteRow.setVisibility(View.GONE);
        }
    }

    private void toggleSelectForDelete(long memoId) {
        if (selectedForDelete.contains(memoId)) selectedForDelete.remove(memoId);
        else selectedForDelete.add(memoId);
        updateDeleteBar();
        adapter.notifyDataSetChanged();
    }

    /** 右侧红色 X 直接删单条（仍进 24 小时回收站 TrashStore 兜底）。 */
    private void deleteSingleMemo(MemoStore.Memo m) {
        List<MemoStore.Memo> one = new ArrayList<>();
        one.add(m);
        trashAndRemoveMemos(one);
        Toast.makeText(this, "已删 1 条（24小时内可恢复）", Toast.LENGTH_SHORT).show();
    }

    /** 批量删除所有打了巨大红 X 的选中条目（逐条进 24 小时回收站兜底）。 */
    private void deleteSelectedMemos() {
        if (selectedForDelete.isEmpty()) return;
        List<MemoStore.Memo> targets = new ArrayList<>();
        for (MemoStore.Memo m : memos) {
            if (selectedForDelete.contains(m.id)) targets.add(m);
        }
        if (targets.isEmpty()) return;
        int count = targets.size();
        trashAndRemoveMemos(targets);
        Toast.makeText(this, "已删 " + count + " 条（24小时内可恢复）", Toast.LENGTH_SHORT).show();
    }

    /**
     * 清孤儿图片（v1.2）：活备忘引用的 + 回收站里 24 小时内引用的都留下，其余删掉。
     * 放后台线程跑，几百个小文件几毫秒的事。
     */
    private void sweepOrphanImages() {
        new Thread(() -> {
            try {
                java.util.Set<String> keep = new java.util.HashSet<>();
                for (MemoStore.Memo mm : memos) {
                    for (MemoStore.Round r : mm.rounds) {
                        if (r.images != null) keep.addAll(r.images);
                    }
                }
                long now = System.currentTimeMillis();
                for (TrashStore.Item it : trash.load()) {
                    if (it.deletedAt > 0 && now - it.deletedAt > 24L * 3600 * 1000) continue;  // 过期的反正要清
                    String js = it.memoJson;
                    if (js == null) continue;
                    java.util.regex.Matcher mt = java.util.regex.Pattern
                            .compile("\"imgs\"\\s*:\\s*\\[([^\\]]*)\\]").matcher(js);
                    while (mt.find()) {
                        for (String part : mt.group(1).split(",")) {
                            String n = part.trim().replace("\"", "");
                            if (!n.isEmpty()) keep.add(n);
                        }
                    }
                }
                int n = MemoImageStore.sweep(this, keep);
                if (n > 0) android.util.Log.i("AI", "sweep: 清掉孤儿图片 " + n + " 张");
            } catch (Throwable ignored) { }
        }).start();
    }

    private void trashAndRemoveMemos(List<MemoStore.Memo> targets) {
        long baseId = System.currentTimeMillis();
        for (int i = 0; i < targets.size(); i++) {
            MemoStore.Memo m = targets.get(i);
            try {
                TrashStore.Item it = new TrashStore.Item();
                it.id = baseId + i;
                it.memoId = m.id;
                it.deletedAt = baseId;
                it.kind = "memo";
                it.label = m.firstText().replace('\n', ' ');
                it.memoJson = MemoStore.memoToJson(m).toString();
                trash.add(it);
            } catch (Exception e) {
                android.util.Log.i("AI", "trash memo fail " + e);
            }
            selectedForDelete.remove(m.id);
            memos.remove(m);
        }
        store.save(memos);
        if (memos.isEmpty() && deleteMode) {
            exitDeleteMode();
            emptyView.setVisibility(View.VISIBLE);
        } else {
            updateDeleteBar();
            refresh();
        }
    }

    /** ＋ → 恢复条目：列出 24 小时内删掉的整条备忘。 */
    private void showRestoreMemos() {
        final java.util.List<TrashStore.Item> items = new java.util.ArrayList<>();
        for (TrashStore.Item it : trash.load()) if ("memo".equals(it.kind)) items.add(it);
        if (items.isEmpty()) {
            Toast.makeText(this, "24 小时内没有删掉的条目", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] titles = new String[items.size()];
        for (int i = 0; i < items.size(); i++) {
            String t = items.get(i).label.replace('\n', ' ');
            titles[i] = (t.length() > 26 ? t.substring(0, 26) + "…" : t);
        }
        UiComponents.dialog(this)
                .setTitle("恢复哪一条？（24 小时内）")
                .setItems(titles, (d, which) -> {
                    TrashStore.Item it = items.get(which);
                    try {
                        store.appendRaw(new org.json.JSONObject(it.memoJson));
                        trash.remove(it.id);
                        reloadFromDisk();
                        Toast.makeText(this, "已恢复", Toast.LENGTH_SHORT).show();
                    } catch (Exception e) {
                        Toast.makeText(this, "恢复失败：" + e, Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private void reloadFromDisk() {
        refresh();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private class MemoAdapter extends BaseAdapter {
        @Override public int getCount() { return visibleMemos.size(); }
        @Override public Object getItem(int i) { return visibleMemos.get(i); }
        @Override public long getItemId(int i) { return visibleMemos.get(i).id; }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            SkinPack sp = UiTheme.current();
            MemoStore.Memo m = visibleMemos.get(pos);
            boolean hasAi = !m.answers.isEmpty();
            boolean isActionSel = !deleteMode && (actionSelectedId == m.id);
            // 4 套异形轮廓伪随机轮换（相邻不撞款，且单条气泡位置由 m.id 确定性微偏）
            int variant = (pos + (int) ((m.id >>> 20) & 3L)) & 3;
            int jitterSeed = (int) ((m.id * 31L) ^ (pos * 17L));
            int[] slotPalette = { sp.accentAlt, sp.accent, sp.accentPink, sp.ok };
            int accent = slotPalette[pos % slotPalette.length];

            LinearLayout card = new LinearLayout(MainActivity.this);
            card.setOrientation(LinearLayout.VERTICAL);

            if (m.starred) {
                // 收藏尊享卡：「五彩斑斓的黑」静态像素彩虹卡（零杂乱小装饰，干净大气！）
                card.setBackground(PixelArt.pixelStarredRainbowCard(MainActivity.this, sp, isActionSel));
                card.setPadding(dp(18), dp(14), dp(18), dp(14));

                TextView starHeader = new TextView(MainActivity.this);
                starHeader.setText(String.format(Locale.US, "★  STARRED // %02d", pos + 1));
                starHeader.setTextSize(10.5f);
                UiTheme.applyTypeface(starHeader, sp, true);
                starHeader.setTextColor(0xFFFFE2A8);
                starHeader.setSingleLine(true);
                card.addView(starHeader);
            } else {
                card.setBackground(PixelArt.pixelSaveSlot(MainActivity.this, sp,
                        isActionSel ? sp.warn : accent, variant, jitterSeed));
                card.setPadding(dp(12), dp(3), dp(22), dp(22));

                // 顶部凸起卡带耳朵里的 RPG 存档槽编号（SLOT 01 / SAVE #）
                LinearLayout earRow = new LinearLayout(MainActivity.this);
                earRow.setOrientation(LinearLayout.HORIZONTAL);
                earRow.setGravity(Gravity.CENTER_VERTICAL);

                PixelArt.PixelSpriteView slotIcon = new PixelArt.PixelSpriteView(
                        MainActivity.this,
                        hasAi ? PixelArt.SPRITE_MINI_STAR : PixelArt.SPRITE_MINI_DISK,
                        2, 0, sp);
                LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(-2, -2);
                icLp.setMargins(dp(2), 0, dp(6), 0);
                earRow.addView(slotIcon, icLp);

                TextView slotNo = new TextView(MainActivity.this);
                slotNo.setText(String.format(Locale.US, "SLOT %02d", pos + 1));
                slotNo.setTextSize(10.5f);
                UiTheme.applyTypeface(slotNo, sp, true);
                slotNo.setTextColor(isActionSel ? sp.warn : accent);
                slotNo.setSingleLine(true);
                earRow.addView(slotNo);

                if (hasAi) {
                    TextView aiDot = new TextView(MainActivity.this);
                    aiDot.setText(" ★");
                    aiDot.setTextSize(10.5f);
                    UiTheme.applyTypeface(aiDot, sp, true);
                    aiDot.setTextColor(sp.ok);
                    earRow.addView(aiDot);
                }
                card.addView(earRow, new LinearLayout.LayoutParams(-1, dp(20)));
            }

            // 备忘正文区（统一走 CardOps.displayName，局外改名时带克制的 ✎ 标记）
            TextView t = new TextView(MainActivity.this);
            String displayTitle = CardOps.displayName(m);
            boolean hasCustomTitle = m.customTitle != null && !m.customTitle.trim().isEmpty();
            t.setText(hasCustomTitle ? ("✎ " + displayTitle) : displayTitle);
            t.setTextSize(sp.bodySize + 0.5f);
            t.setLineSpacing(dp(Math.max(2, sp.lineSpacing / 2)), 1.20f);
            t.setTextColor(m.starred ? 0xFFF7F7FF : sp.text);
            UiTheme.applyTypeface(t, sp, hasCustomTitle);
            t.setPadding(m.starred ? 0 : dp(8), dp(10), dp(4), dp(8));
            card.addView(t);

            // 若卡片已归入文件夹，展示彩色 8-bit 文件夹小角标（绝不与底部团子头像/情景标签冲突）
            FolderStore.Folder mFolder = (m.folderId > 0L) ? folderMap.get(m.folderId) : null;
            if (mFolder != null) {
                LinearLayout badgeRow = new LinearLayout(MainActivity.this);
                badgeRow.setOrientation(LinearLayout.HORIZONTAL);
                badgeRow.setPadding(m.starred ? 0 : dp(8), 0, dp(8), dp(6));
                badgeRow.addView(FolderUi.createFolderBadge(MainActivity.this, sp, mFolder));
                card.addView(badgeRow);
            }

            // 分割线（收藏卡用极简克制微光细线，普通卡保持 8-bit 虚线）
            View dash = new View(MainActivity.this);
            if (m.starred) {
                dash.setBackgroundColor(0x28FFFFFF);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
                dlp.setMargins(0, dp(2), 0, dp(8));
                card.addView(dash, dlp);
            } else {
                dash.setBackground(PixelArt.pixelDashedLine(MainActivity.this, sp,
                        SkinPack.withAlpha(accent, 0x55)));
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, dp(4));
                dlp.setMargins(dp(8), 0, dp(8), dp(6));
                card.addView(dash, dlp);
            }

            // 底部元数据行（左：时间 / 状态；右：情景标签或圆桌归档 Q 版团子排排坐）
            boolean isCircleArchive = "circle".equals(m.origin);
            LinearLayout meta = new LinearLayout(MainActivity.this);
            meta.setOrientation(LinearLayout.HORIZONTAL);
            meta.setGravity(isCircleArchive ? Gravity.BOTTOM : Gravity.CENTER_VERTICAL);
            meta.setPadding(m.starred ? 0 : dp(8), 0, m.starred ? 0 : dp(8), 0);

            TextView when = new TextView(MainActivity.this);
            StringBuilder sb = new StringBuilder(
                    new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(new Date(m.created)));
            if (isCircleArchive) sb.append("  ·  圆桌归档");
            if (m.rounds.size() > 1) sb.append("  ·  ").append(m.rounds.size()).append(" 轮");
            if (hasAi) sb.append("  ·  AI 已答");
            when.setText(sb.toString());
            when.setTextSize(Math.max(10f, sp.metaSize - 1f));
            UiTheme.applyTypeface(when, sp, false);
            when.setTextColor(m.starred ? 0xFFC5CBE0 : (isCircleArchive ? sp.accentAlt : (hasAi ? sp.ok : sp.textMuted)));
            if (isCircleArchive) when.setPadding(0, 0, dp(6), dp(3));
            meta.addView(when, new LinearLayout.LayoutParams(0, -2, 1));

            if (isCircleArchive) {
                // 圆桌归档卡右下角：MOSS 微像素 Q 版团子头像一字排开
                LinearLayout dangoRow = new LinearLayout(MainActivity.this);
                dangoRow.setOrientation(LinearLayout.HORIZONTAL);
                dangoRow.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

                String rawSeats = (m.seats == null || m.seats.trim().isEmpty())
                        ? "yuanbao,doubao,glm,deepseek" : m.seats;
                String[] parts = rawSeats.split(",");
                int shown = 0;
                for (String seatKey : parts) {
                    String sk = seatKey == null ? "" : seatKey.trim();
                    if (sk.isEmpty()) continue;
                    android.graphics.drawable.Drawable dg = UiDrawables.dangoDrawable(MainActivity.this, sk, sp);
                    if (dg != null) {
                        android.widget.ImageView dv = new android.widget.ImageView(MainActivity.this);
                        dv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
                        dv.setImageDrawable(dg);
                        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(36), dp(36));
                        if (shown > 0) dl.setMargins(dp(4), 0, 0, 0);
                        dangoRow.addView(dv, dl);
                        shown++;
                    }
                }
                meta.addView(dangoRow, new LinearLayout.LayoutParams(-2, -2));
            } else if (!m.scenario.isEmpty() && !m.starred) {
                TextView tag = UiComponents.techBadge(MainActivity.this, sp, m.scenario,
                        accent, sp.softTint(accent), accent);
                meta.addView(tag);
            }
            card.addView(meta);

            if (!deleteMode) {
                boolean isDraggingThis = (dragHost != null && dragHost.getDraggingCardId() == m.id);
                card.setAlpha(isDraggingThis ? 0.25f : 1f);
                card.setOnClickListener(v -> {
                    if (actionSelectedId != -1L) {
                        if (actionSelectedId == m.id) exitActionMode();
                        else enterActionMode(m.id);
                    } else {
                        openMemo(m);
                    }
                });
                card.setOnLongClickListener(v -> {
                    if (dragHost != null) {
                        dragHost.armListCardDrag(m.id, CardOps.displayName(m), m.folderId, pos);
                    } else {
                        enterActionMode(m.id);
                    }
                    return true;
                });

                if (m.id == lastStarToggledId
                        && android.os.SystemClock.uptimeMillis() - lastStarToggledAt < 280L) {
                    card.setTranslationY(m.starred ? dp(18) : -dp(18));
                    card.setScaleX(0.96f);
                    card.setScaleY(0.96f);
                    card.setAlpha(0.55f);
                    card.animate()
                            .translationY(0f).scaleX(1f).scaleY(1f).alpha(1f)
                            .setDuration(210L)
                            .setInterpolator(new android.view.animation.DecelerateInterpolator(2f))
                            .start();
                }
                return card;
            }

            // 删除模式：卡片右边缩短一截，右侧露出独立红色 X 按钮；
            // 点卡片本体 → 整体去色变灰 + 铺满卡片对角的巨大红色 X 标记选中！
            boolean selected = selectedForDelete.contains(m.id);

            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            FrameLayout cardFrame = new FrameLayout(MainActivity.this);
            cardFrame.addView(card, new FrameLayout.LayoutParams(-1, -2));

            if (selected) {
                card.setLayerType(View.LAYER_TYPE_HARDWARE, grayCardPaint);
                HugeRedXOverlayView bigX = new HugeRedXOverlayView(MainActivity.this, sp);
                cardFrame.addView(bigX, new FrameLayout.LayoutParams(-1, -1));
            } else {
                card.setLayerType(View.LAYER_TYPE_NONE, null);
            }

            cardFrame.setOnClickListener(v -> toggleSelectForDelete(m.id));
            row.addView(cardFrame, new LinearLayout.LayoutParams(0, -2, 1f));

            RedXDeleteButton xBtn = new RedXDeleteButton(MainActivity.this, sp);
            xBtn.setContentDescription("删除此条目");
            xBtn.setOnClickListener(v -> deleteSingleMemo(m));
            LinearLayout.LayoutParams xLp = new LinearLayout.LayoutParams(dp(50), dp(54));
            xLp.setMargins(dp(8), 0, dp(2), 0);
            row.addView(xBtn, xLp);

            // 刚切入删除模式时给右侧红 X 一个利落的小滑入反馈
            if (android.os.SystemClock.uptimeMillis() - deleteModeEnteredAt < 220L) {
                xBtn.setTranslationX(dp(22));
                xBtn.setAlpha(0f);
                xBtn.animate().translationX(0f).alpha(1f).setDuration(170L).start();
            }

            return row;
        }
    }

    /** 卡片选中态叠加层：从左上角贯穿到右下角的巨大 8-bit 红色 X（带暗描边与高光芯，灰底上极其醒目）。 */
    private static class HugeRedXOverlayView extends View {
        private final Paint tintPaint = new Paint();
        private final Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint redPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;

        HugeRedXOverlayView(Context ctx, SkinPack sp) {
            super(ctx);
            this.d = ctx.getResources().getDisplayMetrics().density;
            int red = (sp != null && sp.err != 0) ? sp.err : 0xFFFF3355;

            tintPaint.setStyle(Paint.Style.FILL);
            tintPaint.setColor(0x2E1A040A);

            outlinePaint.setStyle(Paint.Style.STROKE);
            outlinePaint.setStrokeCap(Paint.Cap.SQUARE);
            outlinePaint.setColor(0xE01A050A);
            outlinePaint.setStrokeWidth(13f * d);

            redPaint.setStyle(Paint.Style.STROKE);
            redPaint.setStrokeCap(Paint.Cap.SQUARE);
            redPaint.setColor(SkinPack.withAlpha(red, 238));
            redPaint.setStrokeWidth(8.5f * d);

            corePaint.setStyle(Paint.Style.STROKE);
            corePaint.setStrokeCap(Paint.Cap.SQUARE);
            corePaint.setColor(0xD0FF8FA3);
            corePaint.setStrokeWidth(2.5f * d);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 8f || h <= 8f) return;

            canvas.drawRect(0f, 0f, w, h, tintPaint);

            float padX = Math.max(10f * d, w * 0.045f);
            float padY = Math.max(10f * d, h * 0.08f);
            float x1 = padX, y1 = padY;
            float x2 = w - padX, y2 = h - padY;

            // 外描边
            canvas.drawLine(x1, y1, x2, y2, outlinePaint);
            canvas.drawLine(x2, y1, x1, y2, outlinePaint);
            // 巨大红 X 主体
            canvas.drawLine(x1, y1, x2, y2, redPaint);
            canvas.drawLine(x2, y1, x1, y2, redPaint);
            // 中央霓虹红高光芯
            canvas.drawLine(x1, y1, x2, y2, corePaint);
            canvas.drawLine(x2, y1, x1, y2, corePaint);
        }
    }

    /** 删除模式下卡片右侧露出的纯 8-bit 像素风红色 X 快捷单删按钮（整数像素网格，无平滑抗锯齿）。 */
    private static class RedXDeleteButton extends View {
        private static final String[] PIXEL_X = {
                "HH........HH",
                "HRR......RRH",
                ".HRR....RRH.",
                "..HRR..RRH..",
                "...HRRRRH...",
                "....RRRR....",
                "....RRRR....",
                "...HRRRRH...",
                "..HRR..RRH..",
                ".HRR....RRH.",
                "HRR......RRH",
                "RR........RR",
        };

        private final Paint pxPaint = new Paint();
        private final int colBorder;
        private final int colFill;
        private final int colHi;
        private final int colMid;
        private final int colDark;
        private final int colShadow;
        private final float d;

        RedXDeleteButton(Context ctx, SkinPack sp) {
            super(ctx);
            this.d = ctx.getResources().getDisplayMetrics().density;
            int red = (sp != null && sp.err != 0) ? sp.err : 0xFFFF3355;
            setClickable(true);
            pxPaint.setAntiAlias(false);
            pxPaint.setStyle(Paint.Style.FILL);

            this.colBorder = red;
            this.colFill   = 0xEB2A0812;
            this.colMid    = red;
            this.colHi     = SkinPack.blend(red, 0xFFFFE5EC, 0.52f);
            this.colDark   = SkinPack.blend(red, 0xFF140308, 0.55f);
            this.colShadow = 0xE6120207;
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 8 || h <= 8) return;

            int p = Math.max(2, Math.round(2f * d));

            // 1) 8-bit 切角像素按钮外框（无平滑圆角，四角 1 格像素斜切 + 上亮下暗像素斜边）
            pxPaint.setColor(colFill);
            canvas.drawRect(p, p, w - p, h - p, pxPaint);

            // 四条外框像素边（切掉四个角形成经典像素切角）
            pxPaint.setColor(colBorder);
            canvas.drawRect(p, 0, w - p, p, pxPaint);          // 上
            canvas.drawRect(p, h - p, w - p, h, pxPaint);      // 下
            canvas.drawRect(0, p, p, h - p, pxPaint);          // 左
            canvas.drawRect(w - p, p, w, h - p, pxPaint);      // 右
            // 内角衔接像素点
            canvas.drawRect(p, p, p * 2, p * 2, pxPaint);
            canvas.drawRect(w - p * 2, p, w - p, p * 2, pxPaint);
            canvas.drawRect(p, h - p * 2, p * 2, h - p, pxPaint);
            canvas.drawRect(w - p * 2, h - p * 2, w - p, h - p, pxPaint);

            // 内侧 1 格像素高光/阴影斜边（立体街机按键感）
            pxPaint.setColor(SkinPack.withAlpha(colHi, 110));
            canvas.drawRect(p * 2, p, w - p * 2, p * 2, pxPaint);
            canvas.drawRect(p, p * 2, p * 2, h - p * 2, pxPaint);
            pxPaint.setColor(colDark);
            canvas.drawRect(p * 2, h - p * 2, w - p * 2, h - p, pxPaint);
            canvas.drawRect(w - p * 2, p * 2, w - p, h - p * 2, pxPaint);

            // 2) 中央 12x12 阶梯像素红 X（先画 +1,+1 暗影，再画主体与高光像素格）
            int cols = PIXEL_X[0].length();
            int rows = PIXEL_X.length;
            int cell = Math.max(2, Math.min((w - p * 6) / cols, (h - p * 6) / rows));
            int ox = (w - cols * cell) / 2;
            int oy = (h - rows * cell) / 2;

            // 像素投影层
            pxPaint.setColor(colShadow);
            for (int r = 0; r < rows; r++) {
                String line = PIXEL_X[r];
                for (int c = 0; c < cols; c++) {
                    if (line.charAt(c) == '.') continue;
                    int x = ox + c * cell + Math.max(2, cell / 2);
                    int y = oy + r * cell + Math.max(2, cell / 2);
                    canvas.drawRect(x, y, x + cell, y + cell, pxPaint);
                }
            }
            // 主体与左上高光像素层
            for (int r = 0; r < rows; r++) {
                String line = PIXEL_X[r];
                for (int c = 0; c < cols; c++) {
                    char ch = line.charAt(c);
                    if (ch == '.') continue;
                    pxPaint.setColor(ch == 'H' ? colHi : colMid);
                    int x = ox + c * cell;
                    int y = oy + r * cell;
                    canvas.drawRect(x, y, x + cell, y + cell, pxPaint);
                }
            }
        }
    }
}
