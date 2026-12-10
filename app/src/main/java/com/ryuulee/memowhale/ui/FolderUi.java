package com.ryuulee.memowhale.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.ryuulee.memowhale.CardOps;
import com.ryuulee.memowhale.FolderStore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 收藏夹 / 文件夹分类统一视觉与交互层（P1+P2 纯 UI + 8-bit 像素美术，只调用 FolderStore / CardOps）。
 *
 * 包含：
 * 1. 8-bit 像素文件夹图标（可自由换 8 色实心版 + 张嘴吸附态 + 「未分类」虚线半透明版）；
 * 2. 文件夹手动换色（SharedPreferences 持久化，0 修改 FolderStore）；
 * 3. 电脑桌面风格「文件夹主页面」内嵌浮层（FolderDesktopOverlay：上区文件夹网格 + 下区根目录条目图标，
 *    支持把条目图标拖进任意文件夹，悬停子文件夹绝不误开子页）；
 * 4. 全屏连续拖拽引擎（DragHostLayout：长按松手进底部工具栏 / 长按按住拖移自动隐藏工具栏，
 *    列表内上下拖拽换序 + 拖到顶栏「文件夹」悬停 500ms 自动展开文件夹主页面、
 *    卡片无缝缩成浮动条目图标继续拖入目标文件夹松手归类）。
 */
public final class FolderUi {

    public static final long FILTER_ALL = -1L;
    public static final long FILTER_UNCLASSIFIED = 0L;

    private static final String PREF_COLORS = "mw_folder_colors";
    private static final long HOVER_OPEN_DELAY_MS = 500L;

    /** 8 组赛博像素文件夹预设色板（支持用户手动换色，也作缺省确定性映射）。 */
    public static final int[] FOLDER_PALETTE = {
            0xFF00E5FF, // 霓虹青
            0xFFFF4FA3, // 骇客粉
            0xFF9B6DFF, // 电光紫
            0xFF2EE8A5, // 矩阵薄荷
            0xFFFFB84D, // 琥珀金
            0xFFFF6B6B, // 珊瑚脉冲
            0xFF4DA6FF, // 赛博蓝
            0xFFFFE45E  // 星光黄
    };

    private FolderUi() { }

    public interface OnFolderPicked {
        void onPick(long folderId);
    }

    public interface OnFolderCreated {
        void onCreated(FolderStore.Folder folder);
    }

    /** 桌面视图根目录条目简要数据（供 MainActivity / CircleActivity 传入，不耦合 Store 实现）。 */
    public static final class RootItem {
        public final long id;
        public final String title;
        public final long folderId;
        public final boolean renamed;

        public RootItem(long id, String title, long folderId, boolean renamed) {
            this.id = id;
            this.title = title == null ? "" : title;
            this.folderId = folderId;
            this.renamed = renamed;
        }
    }

    public interface DesktopCallbacks {
        List<RootItem> loadRootItems();
        void onPickFolder(long folderId);
        void onOpenCard(long cardId);
        void onDataChanged();
    }

    // ---------------- 文件夹颜色存取（0 改 FolderStore，独立持久化） ----------------

    public static void saveFolderColor(Context ctx, long folderId, int argb) {
        if (ctx == null || folderId <= 0L) return;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_COLORS, Context.MODE_PRIVATE);
        sp.edit().putInt("c_" + folderId, argb).apply();
    }

    public static void clearFolderColor(Context ctx, long folderId) {
        if (ctx == null || folderId <= 0L) return;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_COLORS, Context.MODE_PRIVATE);
        sp.edit().remove("c_" + folderId).apply();
    }

    /** 解析文件夹主色调：优先用户自定义选色 -> Folder.color -> 确定性赛博色板。 */
    public static int resolveColor(Context ctx, FolderStore.Folder f, SkinPack sp) {
        if (f == null) {
            return (sp != null) ? sp.textMuted : 0xFF8A94B8;
        }
        if (ctx != null && f.id > 0L) {
            SharedPreferences prefs = ctx.getSharedPreferences(PREF_COLORS, Context.MODE_PRIVATE);
            String key = "c_" + f.id;
            if (prefs.contains(key)) {
                return prefs.getInt(key, FOLDER_PALETTE[0]);
            }
        }
        if (f.color != null) {
            String raw = f.color.trim();
            if (raw.startsWith("#") && (raw.length() == 7 || raw.length() == 9)) {
                try {
                    return Color.parseColor(raw);
                } catch (Exception ignored) { }
            }
        }
        int idx = (int) (Math.abs(f.id) % FOLDER_PALETTE.length);
        return FOLDER_PALETTE[idx];
    }

    /** 兼容旧 2 参重载。 */
    public static int resolveColor(FolderStore.Folder f, SkinPack sp) {
        return resolveColor(null, f, sp);
    }

    /** 批量加载 id -> Folder 映射表，供列表 Adapter O(1) 查询，避免滚动时重复读盘。 */
    public static Map<Long, FolderStore.Folder> loadFolderMap(Context ctx) {
        Map<Long, FolderStore.Folder> map = new HashMap<>();
        for (FolderStore.Folder f : FolderStore.list(ctx)) {
            map.put(f.id, f);
        }
        return map;
    }

    // ---------------- 顶栏按钮 / 卡片角标 / 筛选条 ----------------

    /** 构造顶栏「文件夹」像素按钮（左侧迷你像素文件夹 + 「文件夹」文字，支持悬停张嘴发光态）。 */
    public static LinearLayout createTopBarFolderButton(Context ctx, SkinPack sp, boolean active) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        int stroke = active ? p.accentAlt : p.accent;
        int fill = active ? p.softTint(p.accentAlt) : p.softTint(p.accent);

        LinearLayout btn = new LinearLayout(ctx);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setContentDescription("文件夹");
        if (p.isPixelMode()) {
            btn.setBackground(PixelArt.pixelButton(ctx, p, fill, stroke, p.pixelHighlight(), p.neutralPressed(), false));
        } else {
            btn.setBackground(UiDrawables.ghostButton(ctx, p, stroke));
        }
        btn.setPadding(UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 9), 0);

        PixelFolderIconView icon = new PixelFolderIconView(ctx, p, active ? p.accentAlt : p.accent, false);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 14));
        ilp.setMargins(0, 0, UiTheme.dp(ctx, 4), 0);
        btn.addView(icon, ilp);

        TextView tv = new TextView(ctx);
        tv.setText("文件夹");
        tv.setSingleLine(true);
        tv.setTextSize(Math.max(11f, p.metaSize + 0.5f));
        UiTheme.applyTypeface(tv, p, true);
        tv.setTextColor(active ? p.accentAlt : p.text);
        btn.addView(tv);
        return btn;
    }

    /** 更新顶栏「文件夹」按钮的筛选激活态（避免重建布局）。 */
    public static void styleTopBarFolderButton(LinearLayout btn, Context ctx, SkinPack sp, boolean active) {
        styleTopBarFolderButton(btn, ctx, sp, active, false);
    }

    /** 更新顶栏「文件夹」按钮状态，hoverOpen=true 时呈现霓虹青发光张嘴吸附态。 */
    public static void styleTopBarFolderButton(LinearLayout btn, Context ctx, SkinPack sp,
                                               boolean active, boolean hoverOpen) {
        if (btn == null) return;
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        int stroke = hoverOpen ? p.ok : (active ? p.accentAlt : p.accent);
        int fill = hoverOpen ? SkinPack.withAlpha(p.ok, 88)
                : (active ? p.softTint(p.accentAlt) : p.softTint(p.accent));
        if (p.isPixelMode()) {
            btn.setBackground(PixelArt.pixelButton(ctx, p, fill, stroke, p.pixelHighlight(), p.neutralPressed(), hoverOpen));
        } else {
            btn.setBackground(UiDrawables.ghostButton(ctx, p, stroke));
        }
        if (btn.getChildCount() >= 2) {
            View v0 = btn.getChildAt(0);
            if (v0 instanceof PixelFolderIconView) {
                PixelFolderIconView fv = (PixelFolderIconView) v0;
                fv.setFolderStyle(hoverOpen ? p.ok : (active ? p.accentAlt : p.accent), false);
                fv.setOpenMouth(hoverOpen);
            }
            View v1 = btn.getChildAt(1);
            if (v1 instanceof TextView) {
                ((TextView) v1).setTextColor(hoverOpen ? p.ok : (active ? p.accentAlt : p.text));
            }
        }
        btn.setScaleX(hoverOpen ? 1.07f : 1f);
        btn.setScaleY(hoverOpen ? 1.07f : 1f);
    }

    /** 卡片上的轻量文件夹角标（8-bit 彩色像素文件夹 + 短名称）。 */
    public static LinearLayout createFolderBadge(Context ctx, SkinPack sp, FolderStore.Folder folder) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        int col = resolveColor(ctx, folder, p);

        LinearLayout pill = new LinearLayout(ctx);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(UiDrawables.pill(ctx, p, p.softTint(col), col));
        pill.setPadding(UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 2), UiTheme.dp(ctx, 7), UiTheme.dp(ctx, 2));

        PixelFolderIconView mini = new PixelFolderIconView(ctx, p, col, false);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 10));
        mlp.setMargins(0, 0, UiTheme.dp(ctx, 4), 0);
        pill.addView(mini, mlp);

        TextView tv = new TextView(ctx);
        String name = (folder != null && folder.name != null) ? folder.name : "";
        tv.setText(name);
        tv.setSingleLine(true);
        tv.setMaxEms(8);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setTextSize(Math.max(10f, p.metaSize - 1.5f));
        UiTheme.applyTypeface(tv, p, true);
        tv.setTextColor(col);
        pill.addView(tv);
        return pill;
    }

    /** 页面顶部「当前筛选文件夹」条（仅在筛选单个文件夹或未分类时显示）。 */
    public static LinearLayout buildFilterStrip(Context ctx, SkinPack sp,
                                                Runnable onSwitch, Runnable onClear) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 7), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 7));
        bar.setBackground(PixelArt.pixelCard(ctx, p, p.surfaceAlt, p.accentAlt, p.accentAlt));
        bar.setVisibility(View.GONE);

        PixelFolderIconView icon = new PixelFolderIconView(ctx, p, p.accentAlt, false);
        icon.setTag("filter_icon");
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(UiTheme.dp(ctx, 20), UiTheme.dp(ctx, 17));
        ilp.setMargins(0, 0, UiTheme.dp(ctx, 8), 0);
        bar.addView(icon, ilp);

        TextView label = new TextView(ctx);
        label.setTag("filter_label");
        label.setTextSize(Math.max(12f, p.metaSize + 1f));
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        UiTheme.applyTypeface(label, p, true);
        label.setTextColor(p.text);
        bar.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));

        Button swBtn = new Button(ctx);
        swBtn.setText("切换");
        swBtn.setTextSize(Math.max(11f, p.metaSize));
        UiComponents.styleNeutralButton(swBtn, ctx, p);
        swBtn.setPadding(UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 8), 0);
        swBtn.setOnClickListener(v -> { if (onSwitch != null) onSwitch.run(); });
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(-2, UiTheme.dp(ctx, 30));
        swLp.setMargins(UiTheme.dp(ctx, 6), 0, 0, 0);
        bar.addView(swBtn, swLp);

        Button allBtn = new Button(ctx);
        allBtn.setText("全部");
        allBtn.setTextSize(Math.max(11f, p.metaSize));
        UiComponents.styleCyanButton(allBtn, ctx, p);
        allBtn.setPadding(UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 8), 0);
        allBtn.setOnClickListener(v -> { if (onClear != null) onClear.run(); });
        LinearLayout.LayoutParams allLp = new LinearLayout.LayoutParams(-2, UiTheme.dp(ctx, 30));
        allLp.setMargins(UiTheme.dp(ctx, 6), 0, 0, 0);
        bar.addView(allBtn, allLp);

        return bar;
    }

    /** 刷新顶部筛选条内容与可见性。 */
    public static void updateFilterStrip(LinearLayout strip, SkinPack sp,
                                         long activeFilterId, FolderStore.Folder folder, int count) {
        if (strip == null) return;
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (activeFilterId == FILTER_ALL) {
            strip.setVisibility(View.GONE);
            return;
        }
        strip.setVisibility(View.VISIBLE);
        boolean isUnclassified = (activeFilterId == FILTER_UNCLASSIFIED || folder == null);
        int col = isUnclassified ? p.textMuted : resolveColor(strip.getContext(), folder, p);
        strip.setBackground(PixelArt.pixelCard(strip.getContext(), p, p.surfaceAlt, col, col));

        View iv = strip.findViewWithTag("filter_icon");
        if (iv instanceof PixelFolderIconView) {
            ((PixelFolderIconView) iv).setFolderStyle(col, isUnclassified);
        }
        View lv = strip.findViewWithTag("filter_label");
        if (lv instanceof TextView) {
            String title = isUnclassified ? "未分类" : folder.name;
            ((TextView) lv).setText(title + " (" + count + ")");
        }
    }

    // ---------------- 连续手势拖拽宿主（全屏单 Window，悬停开文件夹不中断触摸） ----------------

    public interface DragHostCallbacks {
        /** 长按后未拖拽直接松手 → 进入既有底部操作栏 / 圆桌长按菜单。 */
        void onLongPressClick(long cardId);
        /** 拖拽正式启动（进入按住拖拽态，隐藏底部工具栏）。 */
        void onDragStart(long cardId);
        /** 列表内上下拖拽交换位置（若该页支持排序则返回 true）。 */
        boolean onDragReorder(int fromPos, int toPos);
        /** 列表拖拽结束（用于写盘或恢复卡片透明度）。 */
        void onDragEnd(boolean reordered, boolean movedToFolder);
        /** 当前页顶栏「文件夹」按钮，用于悬停吸附与自动展开文件夹主页面。 */
        LinearLayout getTopFolderButton();
        /** 当前页筛选态，用于退出悬停后还原顶栏按钮外观。 */
        boolean isFolderFilterActive();
        /** 当前 ListView（用于上下换位与自动滚动）。 */
        ListView getListView();
    }

    /**
     * 挂载在 Activity 根部的连续拖拽宿主容器：
     * - 未拖拽时 100% 透传给子控件；
     * - 卡片触发 onLongClick 后进入 ARMED 态；若手指不动直接松手 → 触发常规长按工具栏；
     * - 若按住后移动超过 touchSlop → 接管全屏触摸流，列表内上下换序，拖到顶栏「文件夹」悬停 500ms
     *   自动展开 FolderDesktopOverlay 并将卡片缩为紧凑条目图标，继续拖到目标文件夹松手即归类（绝不误开子页）。
     */
    public static final class DragHostLayout extends FrameLayout {
        private static final int STATE_IDLE = 0;
        private static final int STATE_ARMED = 1;
        private static final int STATE_DRAGGING_LIST = 2;
        private static final int STATE_DRAGGING_DESKTOP = 3;

        private final Activity act;
        private final String kind;
        private final DragHostCallbacks callbacks;
        private final FolderDesktopOverlay desktopOverlay;
        private final int touchSlop;
        private final Handler handler = new Handler(Looper.getMainLooper());

        private int state = STATE_IDLE;
        private long dragCardId = -1L;
        private String dragTitle = "";
        private long dragSourceFolderId = 0L;
        private int dragListPos = -1;
        private boolean didReorder = false;
        private boolean startedInsideDesktop = false;

        private float lastRawX, lastRawY;
        private float armRawX, armRawY;
        private boolean hoveringTopFolder = false;
        private long hoveredDesktopFolderId = -1L;

        private View floatingView;
        private boolean floatingIsChip = false;
        private final int[] tmpLoc = new int[2];

        private final Runnable hoverOpenTask = new Runnable() {
            @Override
            public void run() {
                if (state != STATE_DRAGGING_LIST || !hoveringTopFolder) return;
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                hoveringTopFolder = false;
                LinearLayout topBtn = callbacks.getTopFolderButton();
                if (topBtn != null) {
                    styleTopBarFolderButton(topBtn, act, UiTheme.current(),
                            callbacks.isFolderFilterActive(), false);
                }
                state = STATE_DRAGGING_DESKTOP;
                desktopOverlay.openForDrag(dragCardId);
                morphFloatingToIconChip(lastRawX, lastRawY);
                updateDesktopHover(lastRawX, lastRawY);
            }
        };

        private final Runnable autoScrollTask = new Runnable() {
            @Override
            public void run() {
                if (state != STATE_DRAGGING_LIST) return;
                ListView lv = callbacks.getListView();
                if (lv == null) return;
                lv.getLocationOnScreen(tmpLoc);
                int top = tmpLoc[1];
                int bot = top + lv.getHeight();
                int edge = UiTheme.dp(act, 68);
                int delta = 0;
                if (lastRawY > top && lastRawY < top + edge) {
                    delta = -UiTheme.dp(act, 10);
                } else if (lastRawY < bot && lastRawY > bot - edge) {
                    delta = UiTheme.dp(act, 10);
                }
                if (delta != 0) {
                    lv.scrollListBy(delta);
                    tryListReorder(lastRawY);
                    handler.postDelayed(this, 32L);
                }
            }
        };

        public DragHostLayout(Activity act, String kind, DragHostCallbacks callbacks,
                              FolderDesktopOverlay desktopOverlay) {
            super(act);
            this.act = act;
            this.kind = kind;
            this.callbacks = callbacks;
            this.desktopOverlay = desktopOverlay;
            this.touchSlop = Math.max(UiTheme.dp(act, 8), ViewConfiguration.get(act).getScaledTouchSlop());
        }

        public long getDraggingCardId() {
            return (state == STATE_DRAGGING_LIST || state == STATE_DRAGGING_DESKTOP) ? dragCardId : -1L;
        }

        /** 由列表卡片的 onLongClick 调用：先进入 ARMED，按住不动松手=弹工具栏，继续拖=真拖拽。 */
        public void armListCardDrag(long cardId, String title, long currentFolderId, int listPos) {
            if (state != STATE_IDLE) return;
            state = STATE_ARMED;
            dragCardId = cardId;
            dragTitle = title == null ? "" : title;
            dragSourceFolderId = currentFolderId;
            dragListPos = listPos;
            didReorder = false;
            startedInsideDesktop = false;
            armRawX = lastRawX;
            armRawY = lastRawY;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        }

        /** 由 FolderDesktopOverlay 根目录条目图标长按触发：直接以紧凑图标浮起拖入上方文件夹。 */
        public void startDesktopIconDrag(long cardId, String title, long currentFolderId) {
            if (state != STATE_IDLE) return;
            state = STATE_DRAGGING_DESKTOP;
            dragCardId = cardId;
            dragTitle = title == null ? "" : title;
            dragSourceFolderId = currentFolderId;
            dragListPos = -1;
            didReorder = false;
            startedInsideDesktop = true;
            hoveredDesktopFolderId = -1L;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            desktopOverlay.setDraggingMode(true, dragCardId);
            sendCancelToChildren();
            morphFloatingToIconChip(lastRawX, lastRawY);
            updateDesktopHover(lastRawX, lastRawY);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            lastRawX = ev.getRawX();
            lastRawY = ev.getRawY();
            int action = ev.getActionMasked();

            if (state == STATE_IDLE) {
                return super.dispatchTouchEvent(ev);
            }

            if (state == STATE_ARMED) {
                if (action == MotionEvent.ACTION_MOVE) {
                    float dx = lastRawX - armRawX;
                    float dy = lastRawY - armRawY;
                    if (dx * dx + dy * dy > touchSlop * touchSlop) {
                        enterListDragging();
                        handleListDragMove(lastRawX, lastRawY);
                    }
                    return true;
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    long id = dragCardId;
                    resetDragState();
                    if (action == MotionEvent.ACTION_UP) {
                        callbacks.onLongPressClick(id);
                    }
                    return true;
                }
                return true;
            }

            if (state == STATE_DRAGGING_LIST) {
                if (action == MotionEvent.ACTION_MOVE) {
                    handleListDragMove(lastRawX, lastRawY);
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    finishListDrag(action == MotionEvent.ACTION_UP);
                }
                return true;
            }

            if (state == STATE_DRAGGING_DESKTOP) {
                if (action == MotionEvent.ACTION_MOVE) {
                    moveFloatingTo(lastRawX, lastRawY);
                    updateDesktopHover(lastRawX, lastRawY);
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    finishDesktopDrag(action == MotionEvent.ACTION_UP);
                }
                return true;
            }

            return super.dispatchTouchEvent(ev);
        }

        private void enterListDragging() {
            state = STATE_DRAGGING_LIST;
            sendCancelToChildren();
            callbacks.onDragStart(dragCardId);
            showFloatingCardGhost(lastRawX, lastRawY);
        }

        private void sendCancelToChildren() {
            long now = SystemClock.uptimeMillis();
            MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
        }

        private void handleListDragMove(float rawX, float rawY) {
            moveFloatingTo(rawX, rawY);
            LinearLayout topBtn = callbacks.getTopFolderButton();
            boolean onFolderBtn = isPointInsideView(topBtn, rawX, rawY, UiTheme.dp(act, 14));

            if (onFolderBtn) {
                handler.removeCallbacks(autoScrollTask);
                if (!hoveringTopFolder) {
                    hoveringTopFolder = true;
                    styleTopBarFolderButton(topBtn, act, UiTheme.current(),
                            callbacks.isFolderFilterActive(), true);
                    handler.removeCallbacks(hoverOpenTask);
                    handler.postDelayed(hoverOpenTask, HOVER_OPEN_DELAY_MS);
                }
                return;
            }

            if (hoveringTopFolder) {
                hoveringTopFolder = false;
                handler.removeCallbacks(hoverOpenTask);
                if (topBtn != null) {
                    styleTopBarFolderButton(topBtn, act, UiTheme.current(),
                            callbacks.isFolderFilterActive(), false);
                }
            }

            tryListReorder(rawY);
            handler.removeCallbacks(autoScrollTask);
            handler.postDelayed(autoScrollTask, 45L);
        }

        private void tryListReorder(float rawY) {
            ListView lv = callbacks.getListView();
            if (lv == null || dragListPos < 0) return;
            lv.getLocationOnScreen(tmpLoc);
            int localY = Math.round(rawY) - tmpLoc[1];
            int localX = lv.getWidth() / 2;
            int targetPos = lv.pointToPosition(localX, localY);
            if (targetPos != ListView.INVALID_POSITION && targetPos != dragListPos) {
                if (callbacks.onDragReorder(dragListPos, targetPos)) {
                    dragListPos = targetPos;
                    didReorder = true;
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
            }
        }

        private void finishListDrag(boolean commit) {
            handler.removeCallbacks(hoverOpenTask);
            handler.removeCallbacks(autoScrollTask);
            LinearLayout topBtn = callbacks.getTopFolderButton();
            boolean droppedOnTopFolder = commit && hoveringTopFolder;
            if (topBtn != null) {
                styleTopBarFolderButton(topBtn, act, UiTheme.current(),
                        callbacks.isFolderFilterActive(), false);
            }
            long id = dragCardId;
            long srcFolder = dragSourceFolderId;
            boolean reordered = didReorder;
            removeFloatingView();
            resetDragState();

            if (droppedOnTopFolder) {
                // 直接拖到顶栏文件夹图标后立刻松手：若原在子夹先回根目录，并打开电脑桌面式文件夹主页面供继续拖进文件夹 1 / 2
                if (srcFolder > 0L) {
                    CardOps.moveToFolder(act, kind, id, 0L);
                    Toast.makeText(act, "已放入文件夹主页面，可继续拖进子文件夹", Toast.LENGTH_SHORT).show();
                }
                callbacks.onDragEnd(false, srcFolder > 0L);
                desktopOverlay.openNormal(id);
            } else {
                callbacks.onDragEnd(reordered, false);
            }
        }

        private void updateDesktopHover(float rawX, float rawY) {
            long hit = desktopOverlay.hitTestFolder(rawX, rawY);
            if (hit != hoveredDesktopFolderId) {
                hoveredDesktopFolderId = hit;
                desktopOverlay.setHoveredFolder(hit);
                if (hit >= 0L) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
            }
        }

        private void finishDesktopDrag(boolean commit) {
            long id = dragCardId;
            long targetFolder = commit ? hoveredDesktopFolderId : -1L;
            boolean fromDesktop = startedInsideDesktop;
            removeFloatingView();
            desktopOverlay.setHoveredFolder(-1L);
            desktopOverlay.setDraggingMode(false, -1L);
            resetDragState();

            boolean moved = false;
            if (targetFolder >= 0L && id > 0L) {
                CardOps.moveToFolder(act, kind, id, targetFolder);
                moved = true;
                if (targetFolder == 0L) {
                    Toast.makeText(act, "已移回「未分类」", Toast.LENGTH_SHORT).show();
                } else {
                    FolderStore.Folder f = FolderStore.findById(act, targetFolder);
                    String fname = (f != null) ? f.name : "文件夹";
                    Toast.makeText(act, "已移入「" + fname + "」", Toast.LENGTH_SHORT).show();
                }
            }

            if (fromDesktop) {
                callbacks.onDragEnd(false, moved);
                desktopOverlay.refreshContent();
            } else {
                desktopOverlay.close();
                callbacks.onDragEnd(false, moved);
            }
        }

        private void showFloatingCardGhost(float rawX, float rawY) {
            removeFloatingView();
            SkinPack sp = UiTheme.current();
            LinearLayout ghost = new LinearLayout(act);
            ghost.setOrientation(LinearLayout.HORIZONTAL);
            ghost.setGravity(Gravity.CENTER_VERTICAL);
            ghost.setBackground(PixelArt.pixelCard(act, sp,
                    SkinPack.withAlpha(sp.surfaceAlt, 238), sp.accentAlt, sp.accentAlt));
            ghost.setPadding(UiTheme.dp(act, 14), UiTheme.dp(act, 11), UiTheme.dp(act, 14), UiTheme.dp(act, 11));
            ghost.setElevation(UiTheme.dp(act, 10));

            PixelArt.PixelSpriteView ic = new PixelArt.PixelSpriteView(act,
                    CardOps.KIND_CIRCLE.equals(kind) ? PixelArt.SPRITE_TAB_CIRCLE : PixelArt.SPRITE_TAB_MEMO,
                    2, 0, sp);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-2, -2);
            ilp.setMargins(0, 0, UiTheme.dp(act, 8), 0);
            ghost.addView(ic, ilp);

            TextView tv = new TextView(act);
            tv.setText(dragTitle);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setTextSize(sp.bodySize);
            UiTheme.applyTypeface(tv, sp, true);
            tv.setTextColor(sp.text);
            ghost.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView hint = new TextView(act);
            hint.setText("拖拽中");
            hint.setTextSize(Math.max(10f, sp.metaSize - 1f));
            UiTheme.applyTypeface(hint, sp, true);
            hint.setTextColor(sp.accentAlt);
            ghost.addView(hint);

            int w = Math.round(getWidth() * 0.80f);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, -2);
            floatingView = ghost;
            floatingIsChip = false;
            addView(ghost, lp);
            ghost.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            moveFloatingTo(rawX, rawY);
        }

        /** 悬停打开文件夹主页面后，浮动条缩成紧凑的「桌面文件图标」跟着手指走，方便精准拖进文件夹 1 / 2。 */
        private void morphFloatingToIconChip(float rawX, float rawY) {
            removeFloatingView();
            SkinPack sp = UiTheme.current();
            LinearLayout chip = new LinearLayout(act);
            chip.setOrientation(LinearLayout.VERTICAL);
            chip.setGravity(Gravity.CENTER_HORIZONTAL);
            chip.setBackground(PixelArt.pixelCard(act, sp,
                    SkinPack.withAlpha(sp.surface, 242), sp.ok, sp.ok));
            chip.setPadding(UiTheme.dp(act, 10), UiTheme.dp(act, 8), UiTheme.dp(act, 10), UiTheme.dp(act, 8));
            chip.setElevation(UiTheme.dp(act, 14));

            PixelArt.PixelSpriteView ic = new PixelArt.PixelSpriteView(act,
                    CardOps.KIND_CIRCLE.equals(kind) ? PixelArt.SPRITE_TAB_CIRCLE : PixelArt.SPRITE_TAB_MEMO,
                    3, 0, sp);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-2, -2);
            ilp.setMargins(0, 0, 0, UiTheme.dp(act, 4));
            chip.addView(ic, ilp);

            TextView tv = new TextView(act);
            tv.setText(dragTitle);
            tv.setSingleLine(true);
            tv.setMaxEms(7);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setTextSize(Math.max(10.5f, sp.metaSize));
            UiTheme.applyTypeface(tv, sp, true);
            tv.setTextColor(sp.ok);
            chip.addView(tv);

            int w = UiTheme.dp(act, 102);
            chip.setAlpha(0.92f);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, -2);
            floatingView = chip;
            floatingIsChip = true;
            addView(chip, lp);
            chip.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            moveFloatingTo(rawX, rawY);
        }

        private void moveFloatingTo(float rawX, float rawY) {
            if (floatingView == null) return;
            getLocationOnScreen(tmpLoc);
            int w = floatingView.getMeasuredWidth();
            int h = floatingView.getMeasuredHeight();
            float localX = Math.max(UiTheme.dp(act, 4),
                    Math.min(getWidth() - w - UiTheme.dp(act, 4), rawX - tmpLoc[0] - w / 2f));
            float rawTop = floatingIsChip
                    ? (rawY - tmpLoc[1] - h - UiTheme.dp(act, 14))
                    : (rawY - tmpLoc[1] - h / 2f);
            float localY = Math.max(UiTheme.dp(act, 4),
                    Math.min(getHeight() - h - UiTheme.dp(act, 4), rawTop));
            floatingView.setTranslationX(localX);
            floatingView.setTranslationY(localY);
        }

        private void removeFloatingView() {
            if (floatingView != null) {
                removeView(floatingView);
                floatingView = null;
            }
        }

        private void resetDragState() {
            state = STATE_IDLE;
            dragCardId = -1L;
            dragTitle = "";
            dragSourceFolderId = 0L;
            dragListPos = -1;
            didReorder = false;
            startedInsideDesktop = false;
            hoveringTopFolder = false;
            hoveredDesktopFolderId = -1L;
        }

        private boolean isPointInsideView(View v, float rawX, float rawY, int slopPx) {
            if (v == null || v.getVisibility() != View.VISIBLE) return false;
            v.getLocationOnScreen(tmpLoc);
            return rawX >= tmpLoc[0] - slopPx
                    && rawX <= tmpLoc[0] + v.getWidth() + slopPx
                    && rawY >= tmpLoc[1] - slopPx
                    && rawY <= tmpLoc[1] + v.getHeight() + slopPx;
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            handler.removeCallbacksAndMessages(null);
        }
    }

    // ---------------- 电脑桌面式「文件夹主页面」内嵌浮层 ----------------

    /**
     * 内嵌在 Activity 根部的电脑桌面式「文件夹主页面」：
     * - 上区：两列 8-bit 像素文件夹（文件夹 1 / 文件夹 2 / … + 未分类），支持换色/改名/排序/删除；
     * - 下区：根目录条目图标区（未分类条目），长按任意条目图标即可直接拖进上方任意文件夹；
     * - 拖拽悬停到任意子文件夹时只亮起「张嘴吸附态」，绝不自动打开子页面，松手即归类。
     */
    public static final class FolderDesktopOverlay extends FrameLayout {

        private static final class DropTarget {
            final long folderId;
            final FrameLayout box;
            final PixelFolderIconView icon;
            final int baseColor;
            final boolean unclassified;
            final boolean selected;

            DropTarget(long folderId, FrameLayout box, PixelFolderIconView icon,
                       int baseColor, boolean unclassified, boolean selected) {
                this.folderId = folderId;
                this.box = box;
                this.icon = icon;
                this.baseColor = baseColor;
                this.unclassified = unclassified;
                this.selected = selected;
            }
        }

        private final Activity act;
        private final String kind;
        private final DesktopCallbacks callbacks;
        private final List<DropTarget> dropTargets = new ArrayList<>();
        private final int[] tmpLoc = new int[2];

        private DragHostLayout dragHost;
        private long activeFilterId = FILTER_ALL;
        private boolean draggingMode = false;
        private long highlightCardId = -1L;
        private long hoveredFolderId = -1L;

        private TextView headerTitle;
        private Button newBtn;
        private Button closeBtn;
        private LinearLayout gridHost;
        private TextView footerHint;

        public FolderDesktopOverlay(Activity act, String kind, DesktopCallbacks callbacks) {
            super(act);
            this.act = act;
            this.kind = kind;
            this.callbacks = callbacks;
            setVisibility(View.GONE);
            setClickable(true);
            setFocusable(true);
            setBackgroundColor(0xBC060812);
            setOnClickListener(v -> {
                if (!draggingMode) close();
            });
            buildShell();
        }

        public void attachDragHost(DragHostLayout host) {
            this.dragHost = host;
        }

        public boolean isOpen() {
            return getVisibility() == View.VISIBLE;
        }

        public void setActiveFilterId(long filterId) {
            this.activeFilterId = filterId;
        }

        public void openNormal(long highlightId) {
            this.draggingMode = false;
            this.highlightCardId = highlightId;
            this.hoveredFolderId = -1L;
            setVisibility(View.VISIBLE);
            refreshContent();
        }

        public void openForDrag(long draggingCardId) {
            this.draggingMode = true;
            this.highlightCardId = draggingCardId;
            this.hoveredFolderId = -1L;
            setVisibility(View.VISIBLE);
            refreshContent();
        }

        public void setDraggingMode(boolean dragging, long draggingCardId) {
            this.draggingMode = dragging;
            this.highlightCardId = draggingCardId;
            updateHeaderForMode();
        }

        public void close() {
            this.draggingMode = false;
            this.hoveredFolderId = -1L;
            this.highlightCardId = -1L;
            setVisibility(View.GONE);
        }

        private void buildShell() {
            SkinPack sp = UiTheme.current();
            LinearLayout shell = new LinearLayout(act);
            shell.setOrientation(LinearLayout.VERTICAL);
            shell.setClickable(true);
            shell.setBackground(PixelArt.pixelCard(act, sp, sp.surface, sp.accentAlt, sp.accent));
            shell.setPadding(UiTheme.dp(act, 14), UiTheme.dp(act, 14), UiTheme.dp(act, 14), UiTheme.dp(act, 12));

            LinearLayout header = new LinearLayout(act);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);

            headerTitle = new TextView(act);
            headerTitle.setTextSize(sp.titleSize);
            UiTheme.applyTypeface(headerTitle, sp, true);
            headerTitle.setTextColor(sp.text);
            header.addView(headerTitle, new LinearLayout.LayoutParams(0, -2, 1f));

            newBtn = new Button(act);
            newBtn.setText("＋ 新建");
            newBtn.setTextSize(Math.max(11f, sp.metaSize + 0.5f));
            UiComponents.stylePrimaryButton(newBtn, act, sp);
            newBtn.setPadding(UiTheme.dp(act, 10), 0, UiTheme.dp(act, 10), 0);
            newBtn.setOnClickListener(v -> showCreateFolderDialog(act, created -> {
                refreshContent();
                if (callbacks != null) callbacks.onDataChanged();
            }));
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-2, UiTheme.dp(act, 34));
            nlp.setMargins(0, 0, UiTheme.dp(act, 6), 0);
            header.addView(newBtn, nlp);

            closeBtn = new Button(act);
            closeBtn.setText("×");
            closeBtn.setTextSize(sp.titleSize);
            UiComponents.styleNeutralButton(closeBtn, act, sp);
            closeBtn.setPadding(0, 0, 0, 0);
            closeBtn.setOnClickListener(v -> close());
            header.addView(closeBtn, new LinearLayout.LayoutParams(UiTheme.dp(act, 34), UiTheme.dp(act, 34)));

            shell.addView(header);

            ScrollView sv = new ScrollView(act);
            gridHost = new LinearLayout(act);
            gridHost.setOrientation(LinearLayout.VERTICAL);
            gridHost.setPadding(0, UiTheme.dp(act, 10), 0, UiTheme.dp(act, 6));
            sv.addView(gridHost, new ViewGroup.LayoutParams(-1, -2));
            LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(-1, 0, 1f);
            svLp.setMargins(0, UiTheme.dp(act, 4), 0, UiTheme.dp(act, 6));
            shell.addView(sv, svLp);

            footerHint = new TextView(act);
            footerHint.setTextSize(Math.max(10f, sp.metaSize - 1f));
            UiTheme.applyTypeface(footerHint, sp, false);
            footerHint.setTextColor(sp.textMuted);
            footerHint.setGravity(Gravity.CENTER);
            shell.addView(footerHint);

            int width = Math.round(act.getResources().getDisplayMetrics().widthPixels * 0.93f);
            int height = Math.round(act.getResources().getDisplayMetrics().heightPixels * 0.80f);
            FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(width, height, Gravity.CENTER);
            addView(shell, slp);
            updateHeaderForMode();
        }

        private void updateHeaderForMode() {
            SkinPack sp = UiTheme.current();
            if (draggingMode) {
                headerTitle.setText("松手放入目标文件夹");
                headerTitle.setTextColor(sp.ok);
                newBtn.setVisibility(View.GONE);
                closeBtn.setVisibility(View.GONE);
                footerHint.setText("拖到目标文件夹松手即归类 · 悬停不会误开子页");
            } else {
                headerTitle.setText(CardOps.KIND_CIRCLE.equals(kind) ? "圆桌文件夹" : "备忘文件夹");
                headerTitle.setTextColor(sp.text);
                newBtn.setVisibility(View.VISIBLE);
                closeBtn.setVisibility(View.VISIBLE);
                footerHint.setText("点夹筛选 · 长按或「···」换色/改名/删夹 · 长按下区图标拖进夹");
            }
        }

        public void refreshContent() {
            SkinPack sp = UiTheme.current();
            updateHeaderForMode();
            gridHost.removeAllViews();
            dropTargets.clear();

            List<FolderStore.Folder> allFolders = FolderStore.list(act);
            int unclassCount = CardOps.countIn(act, kind, 0L);

            int totalCount = unclassCount;
            List<FolderStore.Folder> shownFolders = new ArrayList<>();
            for (FolderStore.Folder f : allFolders) {
                int here = CardOps.countIn(act, kind, f.id);
                totalCount += here;
                boolean usedHere = here > 0;
                boolean emptyBoth = (here == 0)
                        && (CardOps.countIn(act, CardOps.KIND_MEMO, f.id) == 0)
                        && (CardOps.countIn(act, CardOps.KIND_CIRCLE, f.id) == 0);
                // 拖拽中允许投递到全部全局文件夹；平时按决定二只展示本页用得上的 + 空夹
                if (draggingMode || usedHere || emptyBoth) {
                    shownFolders.add(f);
                }
            }

            // 顶部「全部卡片」横条（非拖拽态展示）
            if (!draggingMode) {
                LinearLayout allBar = new LinearLayout(act);
                allBar.setOrientation(LinearLayout.HORIZONTAL);
                allBar.setGravity(Gravity.CENTER_VERTICAL);
                boolean isAll = (activeFilterId == FILTER_ALL);
                allBar.setBackground(PixelArt.pixelCard(act, sp,
                        isAll ? sp.softTint(sp.accentAlt) : sp.surfaceAlt,
                        isAll ? sp.accentAlt : sp.borderStrong(),
                        isAll ? sp.accentAlt : 0));
                allBar.setPadding(UiTheme.dp(act, 12), UiTheme.dp(act, 9), UiTheme.dp(act, 12), UiTheme.dp(act, 9));
                TextView allTxt = new TextView(act);
                allTxt.setText("全部卡片 (" + totalCount + ")");
                allTxt.setTextSize(sp.bodySize);
                UiTheme.applyTypeface(allTxt, sp, true);
                allTxt.setTextColor(isAll ? sp.accentAlt : sp.text);
                allBar.addView(allTxt, new LinearLayout.LayoutParams(0, -2, 1f));
                if (isAll) {
                    TextView cur = new TextView(act);
                    cur.setText("当前");
                    cur.setTextSize(Math.max(10f, sp.metaSize - 1f));
                    UiTheme.applyTypeface(cur, sp, true);
                    cur.setTextColor(sp.accentAlt);
                    allBar.addView(cur);
                }
                allBar.setOnClickListener(v -> {
                    close();
                    if (callbacks != null) callbacks.onPickFolder(FILTER_ALL);
                });
                LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(-1, -2);
                abLp.setMargins(0, 0, 0, UiTheme.dp(act, 10));
                gridHost.addView(allBar, abLp);
            }

            // 1) 上区：文件夹两列网格（未分类 + 全部真实文件夹）
            List<View> tiles = new ArrayList<>();
            tiles.add(buildDesktopFolderTile(sp, null, unclassCount, false,
                    activeFilterId == FILTER_UNCLASSIFIED));
            for (FolderStore.Folder f : shownFolders) {
                int c = CardOps.countIn(act, kind, f.id);
                boolean emptyBoth = (c == 0)
                        && (CardOps.countIn(act, CardOps.KIND_MEMO, f.id) == 0)
                        && (CardOps.countIn(act, CardOps.KIND_CIRCLE, f.id) == 0);
                tiles.add(buildDesktopFolderTile(sp, f, c, emptyBoth, activeFilterId == f.id));
            }
            appendTwoColumnGrid(tiles, UiTheme.dp(act, 10));

            // 2) 下区：电脑桌面式根目录未分类条目图标区（可长按图标直接拖进上方任意文件夹）
            List<RootItem> rootItems = (callbacks != null) ? callbacks.loadRootItems() : null;
            if (rootItems != null && !rootItems.isEmpty()) {
                LinearLayout sec = UiComponents.sectionHeader(act, sp,
                        "根目录条目（未分类 · " + rootItems.size() + "）",
                        "长按图标拖入文件夹", sp.accentAlt);
                LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(-1, -2);
                secLp.setMargins(0, UiTheme.dp(act, 6), 0, UiTheme.dp(act, 8));
                gridHost.addView(sec, secLp);

                List<View> itemChips = new ArrayList<>();
                for (RootItem it : rootItems) {
                    itemChips.add(buildRootItemIconTile(sp, it));
                }
                appendTwoColumnGrid(itemChips, UiTheme.dp(act, 8));
            }
        }

        private void appendTwoColumnGrid(List<View> tiles, int rowGapPx) {
            for (int i = 0; i < tiles.size(); i += 2) {
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, -2, 1f);
                leftLp.setMargins(0, 0, UiTheme.dp(act, 6), 0);
                row.addView(tiles.get(i), leftLp);

                if (i + 1 < tiles.size()) {
                    LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, -2, 1f);
                    rightLp.setMargins(UiTheme.dp(act, 6), 0, 0, 0);
                    row.addView(tiles.get(i + 1), rightLp);
                } else {
                    View spacer = new View(act);
                    LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, 1, 1f);
                    rightLp.setMargins(UiTheme.dp(act, 6), 0, 0, 0);
                    row.addView(spacer, rightLp);
                }
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                rlp.setMargins(0, 0, 0, rowGapPx);
                gridHost.addView(row, rlp);
            }
        }

        private View buildDesktopFolderTile(SkinPack sp, FolderStore.Folder folder,
                                            int count, boolean emptyBoth, boolean selected) {
            boolean isUnclassified = (folder == null);
            long fid = isUnclassified ? 0L : folder.id;
            int col = isUnclassified ? sp.textMuted : resolveColor(act, folder, sp);

            FrameLayout box = new FrameLayout(act);
            box.setBackground(PixelArt.pixelCard(act, sp,
                    selected ? sp.softTint(col) : sp.surfaceAlt,
                    selected ? col : sp.borderStrong(),
                    selected ? col : 0));
            box.setPadding(UiTheme.dp(act, 10), UiTheme.dp(act, 12), UiTheme.dp(act, 10), UiTheme.dp(act, 10));

            LinearLayout inner = new LinearLayout(act);
            inner.setOrientation(LinearLayout.VERTICAL);
            inner.setGravity(Gravity.CENTER_HORIZONTAL);

            PixelFolderIconView icon = new PixelFolderIconView(act, sp, col, isUnclassified);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(UiTheme.dp(act, 44), UiTheme.dp(act, 36));
            ilp.setMargins(0, UiTheme.dp(act, 2), 0, UiTheme.dp(act, 8));
            inner.addView(icon, ilp);

            TextView nameTv = new TextView(act);
            nameTv.setText(isUnclassified ? "未分类" : folder.name);
            nameTv.setTextSize(sp.bodySize);
            nameTv.setSingleLine(true);
            nameTv.setEllipsize(TextUtils.TruncateAt.END);
            UiTheme.applyTypeface(nameTv, sp, true);
            nameTv.setTextColor(selected ? col : sp.text);
            nameTv.setGravity(Gravity.CENTER);
            inner.addView(nameTv);

            TextView countTv = new TextView(act);
            countTv.setText((emptyBoth && !isUnclassified) ? "(空)" : ("(" + count + ")"));
            countTv.setTextSize(Math.max(10f, sp.metaSize - 0.5f));
            UiTheme.applyTypeface(countTv, sp, false);
            countTv.setTextColor(sp.textMuted);
            countTv.setGravity(Gravity.CENTER);
            countTv.setPadding(0, UiTheme.dp(act, 3), 0, 0);
            inner.addView(countTv, new LinearLayout.LayoutParams(-1, -2));

            box.addView(inner, new FrameLayout.LayoutParams(-1, -2));

            if (!isUnclassified && !draggingMode) {
                TextView more = new TextView(act);
                more.setText("···");
                more.setContentDescription("管理文件夹 " + folder.name);
                more.setTextSize(12f);
                UiTheme.applyTypeface(more, sp, true);
                more.setTextColor(sp.textMuted);
                more.setPadding(UiTheme.dp(act, 6), UiTheme.dp(act, 2), UiTheme.dp(act, 4), UiTheme.dp(act, 6));
                more.setOnClickListener(v -> showFolderManageSheet(act, folder, () -> {
                    refreshContent();
                    if (callbacks != null) callbacks.onDataChanged();
                }));
                box.addView(more, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END));
            }

            box.setOnClickListener(v -> {
                if (draggingMode) return;
                close();
                if (callbacks != null) callbacks.onPickFolder(fid);
            });
            if (!isUnclassified) {
                box.setOnLongClickListener(v -> {
                    if (draggingMode) return true;
                    showFolderManageSheet(act, folder, () -> {
                        refreshContent();
                        if (callbacks != null) callbacks.onDataChanged();
                    });
                    return true;
                });
            }

            dropTargets.add(new DropTarget(fid, box, icon, col, isUnclassified, selected));
            return box;
        }

        private View buildRootItemIconTile(SkinPack sp, RootItem item) {
            boolean hl = (item.id == highlightCardId);
            LinearLayout tile = new LinearLayout(act);
            tile.setOrientation(LinearLayout.HORIZONTAL);
            tile.setGravity(Gravity.CENTER_VERTICAL);
            tile.setBackground(PixelArt.pixelCard(act, sp,
                    hl ? sp.softTint(sp.accentAlt) : sp.surfaceAlt,
                    hl ? sp.accentAlt : sp.borderStrong(),
                    hl ? sp.accentAlt : 0));
            tile.setPadding(UiTheme.dp(act, 8), UiTheme.dp(act, 8), UiTheme.dp(act, 8), UiTheme.dp(act, 8));
            tile.setContentDescription("条目图标 " + item.title);

            PixelArt.PixelSpriteView ic = new PixelArt.PixelSpriteView(act,
                    CardOps.KIND_CIRCLE.equals(kind) ? PixelArt.SPRITE_TAB_CIRCLE : PixelArt.SPRITE_TAB_MEMO,
                    2, 0, sp);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-2, -2);
            ilp.setMargins(0, 0, UiTheme.dp(act, 7), 0);
            tile.addView(ic, ilp);

            TextView tv = new TextView(act);
            tv.setText(item.renamed ? ("✎ " + item.title) : item.title);
            tv.setTextSize(Math.max(11f, sp.metaSize + 0.5f));
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            UiTheme.applyTypeface(tv, sp, hl);
            tv.setTextColor(hl ? sp.accentAlt : sp.text);
            tile.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));

            tile.setOnClickListener(v -> {
                if (draggingMode) return;
                close();
                if (callbacks != null) callbacks.onOpenCard(item.id);
            });
            tile.setOnLongClickListener(v -> {
                if (dragHost != null) {
                    dragHost.startDesktopIconDrag(item.id, item.title, item.folderId);
                }
                return true;
            });
            return tile;
        }

        public long hitTestFolder(float rawX, float rawY) {
            int pad = UiTheme.dp(act, 4);
            for (DropTarget dt : dropTargets) {
                if (!dt.box.isShown()) continue;
                dt.box.getLocationOnScreen(tmpLoc);
                if (rawX >= tmpLoc[0] - pad && rawX <= tmpLoc[0] + dt.box.getWidth() + pad
                        && rawY >= tmpLoc[1] - pad && rawY <= tmpLoc[1] + dt.box.getHeight() + pad) {
                    return dt.folderId;
                }
            }
            return -1L;
        }

        /** 悬停目标文件夹时亮起「张嘴/发光」吸附态，绝不打开子页面。 */
        public void setHoveredFolder(long folderId) {
            this.hoveredFolderId = folderId;
            SkinPack sp = UiTheme.current();
            for (DropTarget dt : dropTargets) {
                boolean hover = (folderId >= 0L && dt.folderId == folderId);
                int col = hover ? (dt.unclassified ? sp.accentAlt : dt.baseColor) : dt.baseColor;
                dt.box.setBackground(PixelArt.pixelCard(act, sp,
                        hover ? SkinPack.withAlpha(col, 82)
                                : (dt.selected ? sp.softTint(col) : sp.surfaceAlt),
                        hover ? col : (dt.selected ? col : sp.borderStrong()),
                        hover ? col : (dt.selected ? col : 0)));
                dt.box.setScaleX(hover ? 1.05f : 1f);
                dt.box.setScaleY(hover ? 1.05f : 1f);
                dt.icon.setOpenMouth(hover);
            }
        }
    }

    // ---------------- 文件夹管理菜单（含 8 色选色板）/ 移动抽屉 / 改名弹窗 ----------------

    /** 文件夹管理菜单：换色板 / 改名 / 上移 / 下移 / 删除（绝不对「未分类」弹出）。 */
    public static void showFolderManageSheet(Activity act, FolderStore.Folder folder, Runnable onChanged) {
        if (folder == null) return;
        SkinPack sp = UiTheme.current();
        final int[] curColor = { resolveColor(act, folder, sp) };
        Dialog dlg = createCyberDialog(act, Gravity.BOTTOM);

        LinearLayout sheet = new LinearLayout(act);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(PixelArt.pixelCard(act, sp, sp.surface, curColor[0], curColor[0]));
        sheet.setPadding(UiTheme.dp(act, 16), UiTheme.dp(act, 14), UiTheme.dp(act, 16), UiTheme.dp(act, 16));

        LinearLayout hdr = new LinearLayout(act);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        PixelFolderIconView hdrIcon = new PixelFolderIconView(act, sp, curColor[0], false);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(UiTheme.dp(act, 26), UiTheme.dp(act, 22));
        ilp.setMargins(0, 0, UiTheme.dp(act, 8), 0);
        hdr.addView(hdrIcon, ilp);

        TextView tv = new TextView(act);
        tv.setText("管理文件夹 · " + folder.name);
        tv.setTextSize(sp.titleSize - 1);
        UiTheme.applyTypeface(tv, sp, true);
        tv.setTextColor(sp.text);
        hdr.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
        sheet.addView(hdr);

        // 8 色像素换色条
        TextView colLabel = new TextView(act);
        colLabel.setText("文件夹配色");
        colLabel.setTextSize(Math.max(10.5f, sp.metaSize));
        UiTheme.applyTypeface(colLabel, sp, false);
        colLabel.setTextColor(sp.textMuted);
        colLabel.setPadding(0, UiTheme.dp(act, 10), 0, UiTheme.dp(act, 6));
        sheet.addView(colLabel);

        LinearLayout colorRow = buildColorSwatchRow(act, sp, curColor[0], picked -> {
            curColor[0] = picked;
            saveFolderColor(act, folder.id, picked);
            hdrIcon.setFolderStyle(picked, false);
            sheet.setBackground(PixelArt.pixelCard(act, sp, sp.surface, picked, picked));
            Toast.makeText(act, "已更换文件夹颜色", Toast.LENGTH_SHORT).show();
            if (onChanged != null) onChanged.run();
        });
        sheet.addView(colorRow);

        addSheetButton(act, sp, sheet, "改名", false, () -> {
            dlg.dismiss();
            showRenameFolderDialog(act, folder, onChanged);
        });

        LinearLayout moveRow = new LinearLayout(act);
        moveRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mrlp = new LinearLayout.LayoutParams(-1, -2);
        mrlp.setMargins(0, UiTheme.dp(act, 8), 0, 0);

        Button upBtn = new Button(act);
        upBtn.setText("▲ 上移");
        upBtn.setTextSize(sp.bodySize);
        UiComponents.styleNeutralButton(upBtn, act, sp);
        upBtn.setOnClickListener(v -> {
            boolean ok = FolderStore.move(act, folder.id, -1);
            dlg.dismiss();
            if (ok) {
                if (onChanged != null) onChanged.run();
            } else {
                Toast.makeText(act, "已在最前", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(0, UiTheme.dp(act, 42), 1f);
        uLp.setMargins(0, 0, UiTheme.dp(act, 6), 0);
        moveRow.addView(upBtn, uLp);

        Button downBtn = new Button(act);
        downBtn.setText("▼ 下移");
        downBtn.setTextSize(sp.bodySize);
        UiComponents.styleNeutralButton(downBtn, act, sp);
        downBtn.setOnClickListener(v -> {
            boolean ok = FolderStore.move(act, folder.id, +1);
            dlg.dismiss();
            if (ok) {
                if (onChanged != null) onChanged.run();
            } else {
                Toast.makeText(act, "已在最后", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(0, UiTheme.dp(act, 42), 1f);
        dLp.setMargins(UiTheme.dp(act, 6), 0, 0, 0);
        moveRow.addView(downBtn, dLp);
        sheet.addView(moveRow, mrlp);

        addSheetButton(act, sp, sheet, "删除文件夹", true, () -> {
            dlg.dismiss();
            showDeleteFolderConfirm(act, folder, onChanged);
        });

        addSheetButton(act, sp, sheet, "取消", false, dlg::dismiss);

        int width = Math.round(act.getResources().getDisplayMetrics().widthPixels * 0.94f);
        dlg.setContentView(sheet, new ViewGroup.LayoutParams(width, -2));
        dlg.show();
    }

    private interface OnColorPicked {
        void onPick(int argb);
    }

    private static LinearLayout buildColorSwatchRow(Context ctx, SkinPack sp, int initialColor,
                                                    OnColorPicked onPick) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        final int[] selected = { initialColor };
        final List<FrameLayout> cells = new ArrayList<>();

        Runnable syncBorders = () -> {
            for (int i = 0; i < cells.size(); i++) {
                int c = FOLDER_PALETTE[i];
                boolean on = (c == selected[0]);
                cells.get(i).setBackground(PixelArt.pixelCard(ctx, sp,
                        on ? SkinPack.withAlpha(c, 92) : sp.surfaceAlt,
                        on ? 0xFFFFFFFF : c,
                        0));
            }
        };

        for (int i = 0; i < FOLDER_PALETTE.length; i++) {
            final int col = FOLDER_PALETTE[i];
            final int idx = i;
            FrameLayout cell = new FrameLayout(ctx);
            cell.setContentDescription("文件夹颜色 " + (idx + 1));
            cell.setPadding(UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 5));

            PixelFolderIconView mini = new PixelFolderIconView(ctx, sp, col, false);
            cell.addView(mini, new FrameLayout.LayoutParams(UiTheme.dp(ctx, 22), UiTheme.dp(ctx, 19), Gravity.CENTER));
            cell.setOnClickListener(v -> {
                selected[0] = col;
                syncBorders.run();
                if (onPick != null) onPick.onPick(col);
            });
            cells.add(cell);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, UiTheme.dp(ctx, 34), 1f);
            if (i > 0) clp.setMargins(UiTheme.dp(ctx, 4), 0, 0, 0);
            row.addView(cell, clp);
        }
        syncBorders.run();
        return row;
    }

    /** 删除文件夹二次确认（明确承诺：卡片回到「未分类」，不会删卡片）。 */
    private static void showDeleteFolderConfirm(Activity act, FolderStore.Folder folder, Runnable onChanged) {
        SkinPack sp = UiTheme.current();
        Dialog dlg = createCyberDialog(act, Gravity.CENTER);

        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(PixelArt.pixelCard(act, sp, sp.surface, sp.err, sp.err));
        box.setPadding(UiTheme.dp(act, 16), UiTheme.dp(act, 16), UiTheme.dp(act, 16), UiTheme.dp(act, 14));

        TextView title = new TextView(act);
        title.setText("删除文件夹「" + folder.name + "」？");
        title.setTextSize(sp.titleSize);
        UiTheme.applyTypeface(title, sp, true);
        title.setTextColor(sp.err);
        box.addView(title);

        TextView body = new TextView(act);
        body.setText("文件夹里的卡片会回到「未分类」，不会删卡片。");
        body.setTextSize(sp.bodySize);
        UiTheme.applyTypeface(body, sp, false);
        body.setTextColor(sp.text);
        body.setPadding(0, UiTheme.dp(act, 10), 0, UiTheme.dp(act, 14));
        body.setLineSpacing(UiTheme.dp(act, 2), 1.15f);
        box.addView(body);

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);

        Button cancel = new Button(act);
        cancel.setText("取消");
        cancel.setTextSize(sp.bodySize);
        UiComponents.styleNeutralButton(cancel, act, sp);
        cancel.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, UiTheme.dp(act, 42), 1f);
        cLp.setMargins(0, 0, UiTheme.dp(act, 6), 0);
        row.addView(cancel, cLp);

        Button del = new Button(act);
        del.setText("确认删除");
        del.setTextSize(sp.bodySize);
        UiComponents.styleDangerButton(del, act, sp);
        del.setOnClickListener(v -> {
            int moved = CardOps.deleteFolder(act, folder.id);
            dlg.dismiss();
            if (moved >= 0) {
                clearFolderColor(act, folder.id);
                Toast.makeText(act,
                        moved > 0 ? ("已删除，共 " + moved + " 张卡片回到「未分类」") : "已删除文件夹",
                        Toast.LENGTH_SHORT).show();
                if (onChanged != null) onChanged.run();
            } else {
                Toast.makeText(act, "删除失败", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(0, UiTheme.dp(act, 42), 1f);
        dLp.setMargins(UiTheme.dp(act, 6), 0, 0, 0);
        row.addView(del, dLp);

        box.addView(row);

        int width = Math.round(act.getResources().getDisplayMetrics().widthPixels * 0.88f);
        dlg.setContentView(box, new ViewGroup.LayoutParams(width, -2));
        dlg.show();
    }

    /** 新建文件夹像素弹窗（支持建夹时一并挑选配色）。 */
    public static void showCreateFolderDialog(Activity act, OnFolderCreated cb) {
        SkinPack sp = UiTheme.current();
        final int[] pickedColor = { FOLDER_PALETTE[0] };
        Dialog dlg = createCyberDialog(act, Gravity.CENTER);

        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(PixelArt.pixelCard(act, sp, sp.surface, sp.accentAlt, sp.accent));
        box.setPadding(UiTheme.dp(act, 16), UiTheme.dp(act, 16), UiTheme.dp(act, 16), UiTheme.dp(act, 14));

        TextView title = new TextView(act);
        title.setText("新建文件夹");
        title.setTextSize(sp.titleSize);
        UiTheme.applyTypeface(title, sp, true);
        title.setTextColor(sp.text);
        box.addView(title);

        TextView sub = new TextView(act);
        sub.setText("输入名称并挑选喜欢的像素文件夹配色");
        sub.setTextSize(Math.max(10.5f, sp.metaSize));
        UiTheme.applyTypeface(sub, sp, false);
        sub.setTextColor(sp.textMuted);
        sub.setPadding(0, UiTheme.dp(act, 4), 0, UiTheme.dp(act, 10));
        box.addView(sub);

        EditText et = new EditText(act);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setSingleLine(true);
        et.setHint("如：学习、灵感、项目…");
        UiComponents.styleEditText(et, act, sp, sp.accentAlt);
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(-1, -2);
        etLp.setMargins(0, 0, 0, UiTheme.dp(act, 10));
        box.addView(et, etLp);

        LinearLayout colorRow = buildColorSwatchRow(act, sp, pickedColor[0], c -> pickedColor[0] = c);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(-1, -2);
        crLp.setMargins(0, 0, 0, UiTheme.dp(act, 12));
        box.addView(colorRow, crLp);

        LinearLayout btnRow = new LinearLayout(act);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);

        Button cancelBtn = new Button(act);
        cancelBtn.setText("取消");
        cancelBtn.setTextSize(sp.bodySize);
        UiComponents.styleNeutralButton(cancelBtn, act, sp);
        cancelBtn.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, UiTheme.dp(act, 40), 1f);
        clp.setMargins(0, 0, UiTheme.dp(act, 6), 0);
        btnRow.addView(cancelBtn, clp);

        Button okBtn = new Button(act);
        okBtn.setText("保存");
        okBtn.setTextSize(sp.bodySize);
        UiComponents.stylePrimaryButton(okBtn, act, sp);
        okBtn.setOnClickListener(v -> {
            FolderStore.Folder created = FolderStore.create(act, et.getText().toString());
            if (created == null) {
                Toast.makeText(act, "名字不能为空", Toast.LENGTH_SHORT).show();
                return;
            }
            saveFolderColor(act, created.id, pickedColor[0]);
            dlg.dismiss();
            Toast.makeText(act, "已新建「" + created.name + "」", Toast.LENGTH_SHORT).show();
            if (cb != null) cb.onCreated(created);
        });
        btnRow.addView(okBtn, new LinearLayout.LayoutParams(0, UiTheme.dp(act, 40), 1f));
        box.addView(btnRow);

        int width = Math.round(act.getResources().getDisplayMetrics().widthPixels * 0.90f);
        dlg.setContentView(box, new ViewGroup.LayoutParams(width, -2));
        if (dlg.getWindow() != null) {
            dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        dlg.show();
    }

    /** 文件夹改名像素弹窗。 */
    private static void showRenameFolderDialog(Activity act, FolderStore.Folder folder, Runnable onChanged) {
        showTextInputDialog(act, "文件夹改名", "输入新的文件夹名称", folder.name, false,
                text -> {
                    boolean ok = FolderStore.rename(act, folder.id, text);
                    if (!ok) {
                        Toast.makeText(act, "名字不能为空", Toast.LENGTH_SHORT).show();
                        return false;
                    }
                    Toast.makeText(act, "已改名为「" + text.trim() + "」", Toast.LENGTH_SHORT).show();
                    if (onChanged != null) onChanged.run();
                    return true;
                }, null);
    }

    /**
     * 底部「移动到文件夹」抽屉：列出「未分类」+ 全部全局文件夹（含本页计数、当前所在标记）+「＋ 新建并移入」。
     */
    public static void showMoveToFolderDialog(Activity act, String kind, long cardId,
                                              long currentFolderId, Runnable onMoved) {
        SkinPack sp = UiTheme.current();
        Dialog dlg = createCyberDialog(act, Gravity.BOTTOM);

        LinearLayout sheet = new LinearLayout(act);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(PixelArt.pixelCard(act, sp, sp.surface, sp.accentAlt, sp.accentAlt));
        sheet.setPadding(UiTheme.dp(act, 14), UiTheme.dp(act, 14), UiTheme.dp(act, 14), UiTheme.dp(act, 14));

        LinearLayout header = new LinearLayout(act);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(act);
        title.setText("移动到文件夹");
        title.setTextSize(sp.titleSize);
        UiTheme.applyTypeface(title, sp, true);
        title.setTextColor(sp.text);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        Button newAndMove = new Button(act);
        newAndMove.setText("＋ 新建并移入");
        newAndMove.setTextSize(Math.max(11f, sp.metaSize + 0.5f));
        UiComponents.stylePrimaryButton(newAndMove, act, sp);
        newAndMove.setPadding(UiTheme.dp(act, 10), 0, UiTheme.dp(act, 10), 0);
        newAndMove.setOnClickListener(v -> showCreateFolderDialog(act, created -> {
            CardOps.moveToFolder(act, kind, cardId, created.id);
            dlg.dismiss();
            Toast.makeText(act, "已移入「" + created.name + "」", Toast.LENGTH_SHORT).show();
            if (onMoved != null) onMoved.run();
        }));
        header.addView(newAndMove, new LinearLayout.LayoutParams(-2, UiTheme.dp(act, 34)));
        sheet.addView(header);

        ScrollView sv = new ScrollView(act);
        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, UiTheme.dp(act, 10), 0, UiTheme.dp(act, 6));
        sv.addView(list, new ViewGroup.LayoutParams(-1, -2));

        int unclassN = CardOps.countIn(act, kind, 0L);
        list.addView(buildMoveRow(act, sp, null, unclassN, currentFolderId == 0L, () -> {
            CardOps.moveToFolder(act, kind, cardId, 0L);
            dlg.dismiss();
            Toast.makeText(act, "已移回「未分类」", Toast.LENGTH_SHORT).show();
            if (onMoved != null) onMoved.run();
        }));

        for (FolderStore.Folder f : FolderStore.list(act)) {
            int n = CardOps.countIn(act, kind, f.id);
            list.addView(buildMoveRow(act, sp, f, n, currentFolderId == f.id, () -> {
                CardOps.moveToFolder(act, kind, cardId, f.id);
                dlg.dismiss();
                Toast.makeText(act, "已移入「" + f.name + "」", Toast.LENGTH_SHORT).show();
                if (onMoved != null) onMoved.run();
            }));
        }

        int maxListH = Math.round(act.getResources().getDisplayMetrics().heightPixels * 0.48f);
        sheet.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        sv.post(() -> {
            if (sv.getHeight() > maxListH) {
                ViewGroup.LayoutParams lp = sv.getLayoutParams();
                lp.height = maxListH;
                sv.setLayoutParams(lp);
            }
        });

        addSheetButton(act, sp, sheet, "取消", false, dlg::dismiss);

        int width = Math.round(act.getResources().getDisplayMetrics().widthPixels * 0.94f);
        dlg.setContentView(sheet, new ViewGroup.LayoutParams(width, -2));
        dlg.show();
    }

    private static View buildMoveRow(Context ctx, SkinPack sp, FolderStore.Folder folder,
                                     int count, boolean isCurrent, Runnable onClick) {
        boolean isUnclass = (folder == null);
        int col = isUnclass ? sp.textMuted : resolveColor(ctx, folder, sp);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(PixelArt.pixelCard(ctx, sp,
                isCurrent ? sp.softTint(col) : sp.surfaceAlt,
                isCurrent ? col : sp.borderStrong(),
                isCurrent ? col : 0));
        row.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 10));

        PixelFolderIconView icon = new PixelFolderIconView(ctx, sp, col, isUnclass);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(UiTheme.dp(ctx, 24), UiTheme.dp(ctx, 20));
        ilp.setMargins(0, 0, UiTheme.dp(ctx, 10), 0);
        row.addView(icon, ilp);

        TextView name = new TextView(ctx);
        name.setText((isUnclass ? "未分类" : folder.name) + " (" + count + ")");
        name.setTextSize(sp.bodySize);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        UiTheme.applyTypeface(name, sp, isCurrent);
        name.setTextColor(isCurrent ? col : sp.text);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));

        if (isCurrent) {
            TextView cur = new TextView(ctx);
            cur.setText("当前");
            cur.setTextSize(Math.max(10f, sp.metaSize - 1f));
            UiTheme.applyTypeface(cur, sp, true);
            cur.setTextColor(col);
            row.addView(cur);
        }

        row.setOnClickListener(v -> { if (onClick != null) onClick.run(); });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.setMargins(0, 0, 0, UiTheme.dp(ctx, 8));
        row.setLayoutParams(rlp);
        return row;
    }

    /** 卡片局外改名弹窗：只写 customTitle，绝不动首轮正文/圆桌话题，支持清空恢复原名。 */
    public static void showRenameCardDialog(Activity act, String kind, long cardId,
                                            String currentDisplayName, boolean hasCustomTitle,
                                            Runnable onRenamed) {
        showTextInputDialog(act, "卡片改名", "只改卡片标题，不改动内容（留空可恢复原名）",
                currentDisplayName == null ? "" : currentDisplayName, hasCustomTitle,
                text -> {
                    String trimmed = (text == null) ? "" : text.trim();
                    boolean ok = CardOps.renameCard(act, kind, cardId, trimmed);
                    if (ok) {
                        Toast.makeText(act, trimmed.isEmpty() ? "已恢复原名" : "已改名", Toast.LENGTH_SHORT).show();
                        if (onRenamed != null) onRenamed.run();
                    }
                    return true;
                },
                () -> {
                    boolean ok = CardOps.renameCard(act, kind, cardId, "");
                    if (ok) {
                        Toast.makeText(act, "已恢复原名", Toast.LENGTH_SHORT).show();
                        if (onRenamed != null) onRenamed.run();
                    }
                });
    }

    /** 圆桌卡片长按菜单：归档到备忘 / 移动到文件夹 / 卡片改名。 */
    public static void showCircleCardActionSheet(Activity act, String displayTitle,
                                                 Runnable onArchive, Runnable onMove, Runnable onRename) {
        SkinPack sp = UiTheme.current();
        Dialog dlg = createCyberDialog(act, Gravity.BOTTOM);

        LinearLayout sheet = new LinearLayout(act);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(PixelArt.pixelCard(act, sp, sp.surface, sp.accent, sp.accent));
        sheet.setPadding(UiTheme.dp(act, 16), UiTheme.dp(act, 14), UiTheme.dp(act, 16), UiTheme.dp(act, 16));

        TextView title = new TextView(act);
        title.setText(displayTitle == null ? "" : displayTitle);
        title.setTextSize(sp.titleSize - 1);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        UiTheme.applyTypeface(title, sp, true);
        title.setTextColor(sp.text);
        title.setPadding(0, 0, 0, UiTheme.dp(act, 4));
        sheet.addView(title);

        addSheetButton(act, sp, sheet, "归档到备忘", false, () -> {
            dlg.dismiss();
            if (onArchive != null) onArchive.run();
        });
        addSheetButton(act, sp, sheet, "移动到文件夹", false, () -> {
            dlg.dismiss();
            if (onMove != null) onMove.run();
        });
        addSheetButton(act, sp, sheet, "卡片改名", false, () -> {
            dlg.dismiss();
            if (onRename != null) onRename.run();
        });
        addSheetButton(act, sp, sheet, "取消", false, dlg::dismiss);

        int width = Math.round(act.getResources().getDisplayMetrics().widthPixels * 0.94f);
        dlg.setContentView(sheet, new ViewGroup.LayoutParams(width, -2));
        dlg.show();
    }

    private interface TextConfirm {
        boolean onConfirm(String text);
    }

    private static void showTextInputDialog(Activity act, String titleText, String hintText,
                                            String initialValue, boolean showRestore,
                                            TextConfirm onConfirm, Runnable onRestore) {
        SkinPack sp = UiTheme.current();
        Dialog dlg = createCyberDialog(act, Gravity.CENTER);

        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(PixelArt.pixelCard(act, sp, sp.surface, sp.accentAlt, sp.accent));
        box.setPadding(UiTheme.dp(act, 16), UiTheme.dp(act, 16), UiTheme.dp(act, 16), UiTheme.dp(act, 14));

        TextView title = new TextView(act);
        title.setText(titleText);
        title.setTextSize(sp.titleSize);
        UiTheme.applyTypeface(title, sp, true);
        title.setTextColor(sp.text);
        box.addView(title);

        TextView sub = new TextView(act);
        sub.setText(hintText);
        sub.setTextSize(Math.max(10.5f, sp.metaSize));
        UiTheme.applyTypeface(sub, sp, false);
        sub.setTextColor(sp.textMuted);
        sub.setPadding(0, UiTheme.dp(act, 4), 0, UiTheme.dp(act, 10));
        box.addView(sub);

        EditText et = new EditText(act);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setSingleLine(true);
        et.setText(initialValue);
        et.setSelection(et.getText().length());
        et.setHint("输入名称…");
        UiComponents.styleEditText(et, act, sp, sp.accentAlt);
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(-1, -2);
        etLp.setMargins(0, 0, 0, UiTheme.dp(act, 12));
        box.addView(et, etLp);

        LinearLayout btnRow = new LinearLayout(act);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);

        if (showRestore && onRestore != null) {
            Button restBtn = new Button(act);
            restBtn.setText("恢复原名");
            restBtn.setTextSize(Math.max(11f, sp.metaSize + 0.5f));
            UiComponents.styleAmberButton(restBtn, act, sp);
            restBtn.setOnClickListener(v -> {
                dlg.dismiss();
                onRestore.run();
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, UiTheme.dp(act, 40), 1f);
            rlp.setMargins(0, 0, UiTheme.dp(act, 6), 0);
            btnRow.addView(restBtn, rlp);
        }

        Button cancelBtn = new Button(act);
        cancelBtn.setText("取消");
        cancelBtn.setTextSize(sp.bodySize);
        UiComponents.styleNeutralButton(cancelBtn, act, sp);
        cancelBtn.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, UiTheme.dp(act, 40), 1f);
        clp.setMargins(0, 0, UiTheme.dp(act, 6), 0);
        btnRow.addView(cancelBtn, clp);

        Button okBtn = new Button(act);
        okBtn.setText("保存");
        okBtn.setTextSize(sp.bodySize);
        UiComponents.stylePrimaryButton(okBtn, act, sp);
        okBtn.setOnClickListener(v -> {
            if (onConfirm == null || onConfirm.onConfirm(et.getText().toString())) {
                dlg.dismiss();
            }
        });
        btnRow.addView(okBtn, new LinearLayout.LayoutParams(0, UiTheme.dp(act, 40), 1f));

        box.addView(btnRow);

        int width = Math.round(act.getResources().getDisplayMetrics().widthPixels * 0.88f);
        dlg.setContentView(box, new ViewGroup.LayoutParams(width, -2));
        if (dlg.getWindow() != null) {
            dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        dlg.show();
    }

    private static void addSheetButton(Context ctx, SkinPack sp, LinearLayout parent,
                                       String text, boolean danger, Runnable onClick) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setTextSize(sp.bodySize);
        if (danger) {
            UiComponents.styleDangerButton(b, ctx, sp);
        } else {
            UiComponents.styleNeutralButton(b, ctx, sp);
        }
        b.setOnClickListener(v -> { if (onClick != null) onClick.run(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, UiTheme.dp(ctx, 42));
        lp.setMargins(0, UiTheme.dp(ctx, 8), 0, 0);
        parent.addView(b, lp);
    }

    private static Dialog createCyberDialog(Activity act, int gravity) {
        Dialog dlg = new Dialog(act);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setCancelable(true);
        dlg.setCanceledOnTouchOutside(true);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(gravity);
            WindowManager.LayoutParams lp = w.getAttributes();
            if (gravity == Gravity.BOTTOM) {
                lp.y = UiTheme.dp(act, 14);
            }
            w.setAttributes(lp);
        }
        return dlg;
    }

    // ---------------- 8-bit 像素文件夹图标（实心 / 张嘴吸附 / 虚线未分类） ----------------

    /**
     * 8-bit 像素文件夹图标（16x13 整数像素格，关闭抗锯齿）。
     * - solid 模式：带顶耳折角、左上高光、主体赛博着色与底部暗影；
     * - openMouth 模式：拖拽悬停时的「张嘴/发光」吸附态，前盖外掀露出高亮光缝；
     * - unclassified 模式：半透明虚线框像素文件夹，一眼区分「未分类」。
     */
    public static final class PixelFolderIconView extends View {
        // '.' 透明  'K' 外描边  'H' 高光  'M' 主体  'D' 暗影  'A' 标签亮边  'W' 张嘴霓虹光芯
        private static final String[] SOLID_FOLDER = {
                "..KKKKKK........",
                ".KHHHHHHK.......",
                "KHMMMMMMKKKKKKK.",
                "KAAAAAAAAAAAAAAK",
                "KHMMMMMMMMMMMMDK",
                "KHMMMMMMMMMMMMDK",
                "KHMMHHMMMMMMMMDK",
                "KHMMMMMMMMMMMMDK",
                "KHMMMMMMMMMMMMDK",
                "KHMMMMMMMMMMMMDK",
                "KHDDDDDDDDDDDDDK",
                ".KKKKKKKKKKKKKK.",
                "................"
        };

        // 拖拽悬停吸附态：前盖倾斜掀开 + 内部霓虹亮槽
        private static final String[] OPEN_FOLDER = {
                "..KKKKKK........",
                ".KHHHHHHKKKKKK..",
                "KHMMMMMMMWWWWWK.",
                "KWWWWWWWWWWWWWWK",
                ".KKKKKKKKKKKKKKK",
                "KHHHHHHHHHHHHHHK",
                "KHMMMMMMMMMMMMDK",
                "KHMMHHMMMMMMMMDK",
                "KHMMMMMMMMMMMMDK",
                ".KHMMMMMMMMMMDK.",
                ".KHDDDDDDDDDDDK.",
                "..KKKKKKKKKKKK..",
                "................"
        };

        // 未分类：虚线描边 + 淡半透明内填
        private static final String[] DASHED_FOLDER = {
                "..K.K.K.........",
                ".K.....K........",
                "K.......K.K.K.K.",
                "..FFFFFFFFFFFF.K",
                "K.FFFFFFFFFFFF..",
                "..FFFFFFFFFFFF.K",
                "K.FFFFK..KFFFF..",
                "..FFFFFFFFFFFF.K",
                "K.FFFFFFFFFFFF..",
                "..FFFFFFFFFFFF.K",
                "K.FFFFFFFFFFFF..",
                "..K.K.K.K.K.K...",
                "................"
        };

        private final Paint paint = new Paint();
        private SkinPack sp;
        private int baseColor;
        private boolean unclassified;
        private boolean openMouth;

        public PixelFolderIconView(Context ctx, SkinPack sp, int color, boolean unclassified) {
            super(ctx);
            this.sp = (sp != null) ? sp : UiTheme.current();
            this.baseColor = color;
            this.unclassified = unclassified;
            paint.setAntiAlias(false);
            paint.setStyle(Paint.Style.FILL);
        }

        public void setFolderStyle(int color, boolean unclassified) {
            this.baseColor = color;
            this.unclassified = unclassified;
            invalidate();
        }

        public void setOpenMouth(boolean open) {
            if (this.openMouth != open) {
                this.openMouth = open;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            String[] grid = openMouth ? OPEN_FOLDER : (unclassified ? DASHED_FOLDER : SOLID_FOLDER);
            int rows = grid.length;
            int cols = grid[0].length();
            int cell = Math.max(1, Math.min(w / cols, h / rows));
            int ox = (w - cols * cell) / 2;
            int oy = (h - rows * cell) / 2;

            int colK = (unclassified && !openMouth)
                    ? SkinPack.withAlpha(baseColor, 185)
                    : SkinPack.blend(baseColor, 0xFF0A0D18, 0.78f);
            int colH = SkinPack.blend(baseColor, 0xFFFFFFFF, 0.48f);
            int colA = SkinPack.blend(baseColor, 0xFFFFFFFF, 0.24f);
            int colM = baseColor;
            int colD = SkinPack.blend(baseColor, 0xFF0B0E1A, 0.42f);
            int colF = SkinPack.withAlpha(baseColor, 46);
            int colW = SkinPack.blend(baseColor, 0xFFFFFFFF, 0.78f);

            for (int r = 0; r < rows; r++) {
                String line = grid[r];
                for (int c = 0; c < cols; c++) {
                    char ch = line.charAt(c);
                    if (ch == '.') continue;
                    switch (ch) {
                        case 'K': paint.setColor(colK); break;
                        case 'H': paint.setColor(colH); break;
                        case 'A': paint.setColor(colA); break;
                        case 'M': paint.setColor(colM); break;
                        case 'D': paint.setColor(colD); break;
                        case 'F': paint.setColor(colF); break;
                        case 'W': paint.setColor(colW); break;
                        default: continue;
                    }
                    int x = ox + c * cell;
                    int y = oy + r * cell;
                    canvas.drawRect(x, y, x + cell, y + cell, paint);
                }
            }
        }
    }
}
