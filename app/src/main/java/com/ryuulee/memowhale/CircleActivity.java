package com.ryuulee.memowhale;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.ryuulee.memowhale.ui.FolderUi;
import com.ryuulee.memowhale.ui.PixelArt;
import com.ryuulee.memowhale.ui.PixelTransition;
import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiComponents;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 圆桌列表：银狼 LV.999 赛博街机统一顶栏、卡片、底部四栏。 */
public class CircleActivity extends Activity {

    private final List<MeetingStore.Meeting> meetings = new ArrayList<>();
    private final List<MeetingStore.Meeting> visibleMeetings = new ArrayList<>();
    private Map<Long, FolderStore.Folder> folderMap = new HashMap<>();
    private long activeFolderFilter = FolderUi.FILTER_ALL;
    private MeetingStore store;
    private MeetingAdapter adapter;
    private TextView empty;
    private LinearLayout folderBarBtn;
    private LinearLayout folderFilterStrip;
    private ListView listView;
    private FolderUi.FolderDesktopOverlay folderDesktopOverlay;
    private FolderUi.DragHostLayout dragHost;

    private boolean inFakeOtherworld = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (RuoyiTakeover.isActive(this)) {
            inFakeOtherworld = true;
            setContentView(OtherworldFakePages.buildFakeCircle(this));
            PixelTransition.playIfNeeded(this);
            return;
        }
        SkinPack sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);
        store = new MeetingStore(this);

        folderDesktopOverlay = new FolderUi.FolderDesktopOverlay(this, CardOps.KIND_CIRCLE,
                new FolderUi.DesktopCallbacks() {
                    @Override public List<FolderUi.RootItem> loadRootItems() {
                        List<FolderUi.RootItem> out = new ArrayList<>();
                        for (MeetingStore.Meeting m : meetings) {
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
                        for (MeetingStore.Meeting m : meetings) {
                            if (m.id == cardId) { open(m); return; }
                        }
                    }
                    @Override public void onDataChanged() { refresh(); }
                });

        dragHost = new FolderUi.DragHostLayout(this, CardOps.KIND_CIRCLE,
                new FolderUi.DragHostCallbacks() {
                    @Override public void onLongPressClick(long cardId) {
                        showCircleCardMenu(cardId);
                    }
                    @Override public void onDragStart(long cardId) {
                        adapter.notifyDataSetChanged();
                    }
                    @Override public boolean onDragReorder(int fromPos, int toPos) {
                        return false;
                    }
                    @Override public void onDragEnd(boolean reordered, boolean movedToFolder) {
                        if (movedToFolder) refresh();
                        else adapter.notifyDataSetChanged();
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
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(sp.spaceLg), dp(14), dp(sp.spaceMd), dp(sp.spaceLg));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        PixelArt.PixelSpriteView logo = new PixelArt.PixelSpriteView(this, PixelArt.SPRITE_TAB_CIRCLE, 2, 0, sp);
        LinearLayout.LayoutParams lgLp = new LinearLayout.LayoutParams(-2, -2);
        lgLp.setMargins(0, 0, dp(sp.spaceSm), 0);
        bar.addView(logo, lgLp);

        TextView title = new TextView(this);
        title.setText("圆桌");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 4);
        bar.addView(title);

        TextView badge = UiComponents.tutorialBadge(this, sp, TutorialActivity.PAGE_CIRCLE, sp.accentAlt);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.setMargins(dp(8), 0, 0, 0);
        bar.addView(badge, blp);

        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));

        folderBarBtn = FolderUi.createTopBarFolderButton(this, sp, false);
        folderBarBtn.setOnClickListener(v -> openFolderBrowser());
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(-2, dp(40));
        flp.setMargins(0, 0, dp(6), 0);
        bar.addView(folderBarBtn, flp);

        Button plus = new Button(this);
        plus.setText("＋");
        plus.setTextSize(sp.titleSize + 3);
        UiComponents.styleBarButton(plus, this, sp, sp.accent, sp.accentAlt);
        plus.setPadding(0, 0, 0, 0);
        plus.setOnClickListener(v -> {
            MeetingStore.Meeting m = store.create();
            open(m);
        });
        bar.addView(plus, new LinearLayout.LayoutParams(dp(44), dp(40)));
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        folderFilterStrip = FolderUi.buildFilterStrip(this, sp,
                this::openFolderBrowser,
                () -> {
                    activeFolderFilter = FolderUi.FILTER_ALL;
                    refresh();
                });
        LinearLayout.LayoutParams fslp = new LinearLayout.LayoutParams(-1, -2);
        fslp.setMargins(dp(sp.spaceMd), dp(8), dp(sp.spaceMd), 0);
        col.addView(folderFilterStrip, fslp);

        ListView lv = new ListView(this);
        listView = lv;
        lv.setDivider(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        lv.setDividerHeight(dp(10));
        lv.setPadding(dp(sp.spaceMd), dp(sp.spaceMd), dp(sp.spaceMd), dp(20));
        lv.setClipToPadding(false);
        lv.setSelector(android.R.color.transparent);
        adapter = new MeetingAdapter();
        lv.setAdapter(adapter);
        col.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1));

        empty = new TextView(this);
        empty.setText("还没有圆桌\n\n点右上角「＋」新建一场四席圆桌");
        UiComponents.styleEmptyView(empty, this, sp);
        col.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));

        col.addView(BottomBar.build(this, BottomBar.CIRCLE),
                new LinearLayout.LayoutParams(-1, -2));
        root.addView(folderDesktopOverlay, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        refresh();
        PixelTransition.playIfNeeded(this);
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
        if (activeFolderFilter != FolderUi.FILTER_ALL) {
            activeFolderFilter = FolderUi.FILTER_ALL;
            refresh();
            return;
        }
        super.onBackPressed();
    }

    private void openFolderBrowser() {
        if (folderDesktopOverlay != null) {
            folderDesktopOverlay.setActiveFilterId(activeFolderFilter);
            folderDesktopOverlay.openNormal(-1L);
        }
    }

    private void showCircleCardMenu(long cardId) {
        for (MeetingStore.Meeting m : meetings) {
            if (m.id != cardId) continue;
            FolderUi.showCircleCardActionSheet(
                    CircleActivity.this,
                    CardOps.displayName(m),
                    () -> showArchiveMenu(m),
                    () -> FolderUi.showMoveToFolderDialog(
                            CircleActivity.this, CardOps.KIND_CIRCLE, m.id, m.folderId, CircleActivity.this::refresh),
                    () -> FolderUi.showRenameCardDialog(
                            CircleActivity.this, CardOps.KIND_CIRCLE, m.id,
                            CardOps.displayName(m),
                            m.customTitle != null && !m.customTitle.trim().isEmpty(),
                            CircleActivity.this::refresh)
            );
            return;
        }
    }

    private void refresh() {
        SkinPack sp = UiTheme.current();
        meetings.clear();
        meetings.addAll(store.load());
        folderMap = FolderUi.loadFolderMap(this);
        if (activeFolderFilter > 0L && !folderMap.containsKey(activeFolderFilter)) {
            activeFolderFilter = FolderUi.FILTER_ALL;
        }
        visibleMeetings.clear();
        for (MeetingStore.Meeting m : meetings) {
            if (activeFolderFilter == FolderUi.FILTER_ALL) {
                visibleMeetings.add(m);
            } else if (activeFolderFilter == FolderUi.FILTER_UNCLASSIFIED) {
                if (m.folderId <= 0L) visibleMeetings.add(m);
            } else {
                if (m.folderId == activeFolderFilter) visibleMeetings.add(m);
            }
        }
        FolderStore.Folder curFolder = (activeFolderFilter > 0L) ? folderMap.get(activeFolderFilter) : null;
        FolderUi.updateFilterStrip(folderFilterStrip, sp, activeFolderFilter, curFolder, visibleMeetings.size());
        FolderUi.styleTopBarFolderButton(folderBarBtn, this, sp, activeFolderFilter != FolderUi.FILTER_ALL);
        if (folderDesktopOverlay != null) {
            folderDesktopOverlay.setActiveFilterId(activeFolderFilter);
        }

        if (visibleMeetings.isEmpty()) {
            empty.setText(activeFolderFilter == FolderUi.FILTER_ALL
                    ? "还没有圆桌\n\n点右上角「＋」新建一场四席圆桌"
                    : "这个文件夹里还没有圆桌\n\n长按任意圆桌卡片可「移动到文件夹」");
            empty.setVisibility(View.VISIBLE);
        } else {
            empty.setVisibility(View.GONE);
        }
        adapter.notifyDataSetChanged();
    }

    private static String stateFingerprint(MeetingStore.Meeting m) {
        String prog = m.progress == null ? "" : m.progress.trim();
        String res = m.result == null ? "" : m.result.trim();
        String stateKey;
        if (!prog.isEmpty() && (prog.contains("AWAIT_INFO") || prog.contains("\"awaitingInfo\":true"))) {
            stateKey = "AWAIT";
        } else if (!prog.isEmpty()) {
            stateKey = "PROG";
        } else if (!res.isEmpty()) {
            stateKey = "DONE";
        } else {
            stateKey = "IDLE";
        }
        return stateKey + ":" + res.length() + ":" + prog.length();
    }

    private boolean isUnreadUpdate(MeetingStore.Meeting m) {
        String fp = stateFingerprint(m);
        if (fp.startsWith("IDLE:")) return false; // 尚未开始的草稿不标 NEW!
        String seen = getSharedPreferences("mw_circle_seen", MODE_PRIVATE)
                .getString("m_" + m.id, "");
        return !fp.equals(seen);
    }

    private void markSeen(MeetingStore.Meeting m) {
        getSharedPreferences("mw_circle_seen", MODE_PRIVATE)
                .edit()
                .putString("m_" + m.id, stateFingerprint(m))
                .apply();
    }

    private void open(MeetingStore.Meeting m) {
        markSeen(m);
        Intent i = new Intent(this, CircleDetailActivity.class);
        i.putExtra(CircleDetailActivity.EXTRA_ID, m.id);
        startActivity(i);
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private class MeetingAdapter extends BaseAdapter {
        @Override public int getCount() { return visibleMeetings.size(); }
        @Override public Object getItem(int i) { return visibleMeetings.get(i); }
        @Override public long getItemId(int i) { return visibleMeetings.get(i).id; }

        @Override public View getView(int pos, View convert, ViewGroup parent) {
            SkinPack sp = UiTheme.current();
            MeetingStore.Meeting m = visibleMeetings.get(pos);

            // 仅基于本地已落盘字段展示状态芯片与充能进度，不改变任何状态机逻辑
            String stateText;
            String energyHint;
            String energyPctLabel;
            int stateColor;
            int stateBg;
            int accentColor;
            float energyProgress;
            int flowStart;
            int flowMid;
            int flowEnd;
            int ringColor;
            int coreColor;
            boolean activeMotion;
            boolean showBeacon;

            String prog = m.progress == null ? "" : m.progress.trim();
            if (!prog.isEmpty() && (prog.contains("AWAIT_INFO") || prog.contains("\"awaitingInfo\":true"))) {
                stateText = "⚡ 等你补充";
                energyHint = "流光充能中";
                energyPctLabel = "64%";
                stateColor = sp.warn;
                stateBg = sp.softTint(sp.warn);
                accentColor = sp.warn;
                energyProgress = 0.64f;
                flowStart = sp.accent;
                flowMid = sp.warn;
                flowEnd = sp.warn;
                ringColor = sp.ok;
                coreColor = sp.ok;
                activeMotion = true;
                showBeacon = true;
            } else if (!prog.isEmpty()) {
                stateText = "▶ 有进度存档";
                energyHint = "存档充能";
                energyPctLabel = "48%";
                stateColor = sp.info;
                stateBg = sp.softTint(sp.info);
                accentColor = sp.info;
                energyProgress = 0.48f;
                flowStart = sp.accent;
                flowMid = sp.info;
                flowEnd = sp.accentAlt;
                ringColor = sp.accentAlt;
                coreColor = sp.info;
                activeMotion = true;
                showBeacon = true;
            } else if (m.result != null && !m.result.trim().isEmpty()) {
                stateText = "● 已出结论";
                energyHint = "共识满格";
                energyPctLabel = "100%";
                stateColor = sp.ok;
                stateBg = sp.softTint(sp.ok);
                accentColor = sp.ok;
                energyProgress = 1.0f;
                flowStart = sp.accent;
                flowMid = sp.accentAlt;
                flowEnd = sp.ok;
                ringColor = sp.ok;
                coreColor = sp.ok;
                activeMotion = true;
                showBeacon = true;
            } else {
                stateText = "○ 待开始";
                energyHint = "待机预热";
                energyPctLabel = "STANDBY";
                stateColor = sp.textMuted;
                stateBg = sp.inset();
                accentColor = sp.accent;
                energyProgress = 0.24f;
                flowStart = sp.borderStrong();
                flowMid = sp.accent;
                flowEnd = sp.accent;
                ringColor = sp.accent;
                coreColor = sp.accent;
                activeMotion = false;
                showBeacon = false;
            }

            // 真·微像素 · 一体成型赛博猫耳水珠晶片卡（带左右散热胡须 + 头顶 6 款随机微像素头饰）
            int ornamentType = (pos + (int) ((m.id >>> 4) & 3L)) % 6;
            FrameLayout itemWrap = new FrameLayout(CircleActivity.this);
            itemWrap.setClipChildren(false);
            itemWrap.setClipToPadding(false);

            LinearLayout card = new LinearLayout(CircleActivity.this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(new PixelArt.CyberCatShardDrawable(
                    CircleActivity.this, sp, accentColor, showBeacon, pos, ornamentType));

            // 1) 顶部元信息行（SESSION ID + 状态徽章）
            LinearLayout metaRow = new LinearLayout(CircleActivity.this);
            metaRow.setOrientation(LinearLayout.HORIZONTAL);
            metaRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView sessionCode = new TextView(CircleActivity.this);
            sessionCode.setText("ROUNDTABLE_" + m.id + "  ·  4 SEATS");
            sessionCode.setTextSize(Math.max(9.5f, sp.metaSize - 1.5f));
            UiTheme.applyTypeface(sessionCode, sp, true);
            sessionCode.setTextColor(accentColor);
            sessionCode.setSingleLine(true);
            sessionCode.setEllipsize(TextUtils.TruncateAt.END);
            metaRow.addView(sessionCode, new LinearLayout.LayoutParams(0, -2, 1));

            TextView pill = UiComponents.techBadge(CircleActivity.this, sp, stateText, stateColor, stateBg, stateColor);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-2, -2);
            plp.setMargins(dp(sp.spaceSm), 0, 0, 0);
            metaRow.addView(pill, plp);
            card.addView(metaRow, new LinearLayout.LayoutParams(-1, -2));

            // 2) 中部主行：左侧全息四席反应堆 + 右侧标题与议题
            LinearLayout bodyRow = new LinearLayout(CircleActivity.this);
            bodyRow.setOrientation(LinearLayout.HORIZONTAL);
            bodyRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(-1, -2);
            bodyLp.setMargins(0, dp(10), 0, 0);

            PixelArt.ArcReactorView reactor = new PixelArt.ArcReactorView(
                    CircleActivity.this, sp, ringColor, coreColor, activeMotion);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(58), dp(58));
            bodyRow.addView(reactor, rlp);

            LinearLayout text = new LinearLayout(CircleActivity.this);
            text.setOrientation(LinearLayout.VERTICAL);
            text.setPadding(dp(12), 0, 0, 0);

            TextView title = new TextView(CircleActivity.this);
            String displayTitle = CardOps.displayName(m);
            boolean hasCustomTitle = m.customTitle != null && !m.customTitle.trim().isEmpty();
            title.setText(hasCustomTitle ? ("✎ " + displayTitle) : displayTitle);
            title.setTextSize(sp.titleSize - 0.5f);
            title.setTextColor(sp.text);
            UiTheme.applyTypeface(title, sp, true);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            text.addView(title, new LinearLayout.LayoutParams(-1, -2));

            if (m.topic != null && !m.topic.trim().isEmpty()) {
                TextView topic = new TextView(CircleActivity.this);
                topic.setText(m.topic.trim());
                topic.setTextSize(sp.monoSize);
                topic.setTextColor(sp.textSecondary());
                UiTheme.applyTypeface(topic, sp, false);
                topic.setMaxLines(2);
                topic.setEllipsize(TextUtils.TruncateAt.END);
                topic.setPadding(0, dp(sp.spaceXs), 0, 0);
                text.addView(topic);
            }

            FolderStore.Folder mFolder = (m.folderId > 0L) ? folderMap.get(m.folderId) : null;
            if (mFolder != null) {
                LinearLayout badgeWrap = new LinearLayout(CircleActivity.this);
                badgeWrap.setOrientation(LinearLayout.HORIZONTAL);
                badgeWrap.setPadding(0, dp(5), 0, 0);
                badgeWrap.addView(FolderUi.createFolderBadge(CircleActivity.this, sp, mFolder));
                text.addView(badgeWrap);
            }

            bodyRow.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
            card.addView(bodyRow, bodyLp);

            // 3) 底部能量行：时间元信息 + 发光微流动 8 格充能管
            LinearLayout energyHead = new LinearLayout(CircleActivity.this);
            energyHead.setOrientation(LinearLayout.HORIZONTAL);
            energyHead.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams ehLp = new LinearLayout.LayoutParams(-1, -2);
            ehLp.setMargins(0, dp(10), 0, dp(4));

            TextView meta = new TextView(CircleActivity.this);
            meta.setText("ENERGY // " + energyHint + " · "
                    + new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(new Date(m.created)));
            meta.setTextSize(Math.max(9.5f, sp.metaSize - 1.5f));
            UiTheme.applyTypeface(meta, sp, false);
            meta.setTextColor(sp.textMuted);
            meta.setSingleLine(true);
            meta.setEllipsize(TextUtils.TruncateAt.END);
            energyHead.addView(meta, new LinearLayout.LayoutParams(0, -2, 1));

            TextView pctView = new TextView(CircleActivity.this);
            pctView.setText(energyPctLabel);
            pctView.setTextSize(Math.max(9.5f, sp.metaSize - 1.5f));
            UiTheme.applyTypeface(pctView, sp, true);
            pctView.setTextColor(accentColor);
            energyHead.addView(pctView, new LinearLayout.LayoutParams(-2, -2));
            card.addView(energyHead, ehLp);

            PixelArt.LiquidFlowGaugeView gauge = new PixelArt.LiquidFlowGaugeView(
                    CircleActivity.this, sp, energyProgress, flowStart, flowMid, flowEnd, activeMotion);
            card.addView(gauge, new LinearLayout.LayoutParams(-1, dp(16)));

            FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(-1, -2);
            cardLp.setMargins(0, dp(2), 0, dp(10));
            itemWrap.addView(card, cardLp);

            // 圆桌状态更新且未点进去看过时，右上猫耳旁显示微微晃动的红色 NEW!
            if (isUnreadUpdate(m)) {
                PixelArt.PixelNewBadgeView newBadge = new PixelArt.PixelNewBadgeView(CircleActivity.this, sp);
                FrameLayout.LayoutParams nbLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
                nbLp.setMargins(0, dp(4), dp(54), 0);
                itemWrap.addView(newBadge, nbLp);
            }

            boolean isDraggingThis = (dragHost != null && dragHost.getDraggingCardId() == m.id);
            itemWrap.setAlpha(isDraggingThis ? 0.25f : 1f);
            itemWrap.setOnClickListener(v -> open(m));
            // 长按松手进菜单 / 长按按住拖移直达顶栏「文件夹」悬停自动展开桌面并归类
            itemWrap.setOnLongClickListener(v -> {
                if (dragHost != null) {
                    dragHost.armListCardDrag(m.id, CardOps.displayName(m), m.folderId, pos);
                } else {
                    showCircleCardMenu(m.id);
                }
                return true;
            });
            return itemWrap;
        }
    }

    /**
     * 长按圆桌卡片 → 归档到备忘（2026-11-27 用户定义）。
     *
     * <p>归档 = **复制一份内容进备忘**，原圆桌一条不动、不删；删不删是用户自己的另一个动作。
     * 卡片靠 `origin="circle"` 认出「这是圆桌来的」，并带上参会 AI 的 seats 好画小人。
     */
    private void showArchiveMenu(final MeetingStore.Meeting m) {
        final MemoStore memoStore = new MemoStore(this);
        final java.util.List<MemoStore.Memo> memos = memoStore.load();
        final boolean done = CircleArchive.alreadyArchived(memos, m.id);
        final boolean hasResult = m.result != null && !m.result.trim().isEmpty();
        UiComponents.dialog(this)
                .setTitle(done ? "再归档一次？" : "归档到备忘？")
                .setMessage(done
                        ? "这场圆桌已经归档过一次了。再归档会多出一条备忘（原圆桌还是不动）。"
                        : ("会把这场圆桌复制成一条备忘：标题继承、第一轮是问题与追问、下面是圆桌输出"
                           + (hasResult ? "。" : "（这场还没跑出结论，归档后只有第一轮。）")
                           + "原圆桌不删。"))
                .setPositiveButton("归档", (d, w) -> {
                    memoStore.save(addArchived(memoStore, memos, CircleArchive.build(m)));
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 追加一条归档备忘并写盘，返回要落盘的列表。 */
    private java.util.List<MemoStore.Memo> addArchived(MemoStore store,
                                                       java.util.List<MemoStore.Memo> memos,
                                                       MemoStore.Memo memo) {
        memos.add(memo);
        boolean ok = store.save(memos);
        Toast.makeText(this, ok ? "已归档到备忘（原圆桌保留）" : "归档失败：写盘没成功",
                Toast.LENGTH_SHORT).show();
        return memos;
    }
}
