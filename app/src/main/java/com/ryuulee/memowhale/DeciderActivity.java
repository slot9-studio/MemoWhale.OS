package com.ryuulee.memowhale;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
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

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 面板五工具：随机决定器（权重转盘 / 像素骰子 / 盲抽签筒）。
 *
 * <p>纯离线零权限，自定义选项与权重保存在独立 SharedPreferences（不动任何业务 Store）：
 * <ul>
 *   <li><b>权重转盘</b>：自由增删改选项与权重（1~99），扇区角度严格按权重分配，支持快捷模板、
 *       真实加权随机落点与 60fps 阻尼惯性旋转；</li>
 *   <li><b>像素骰子</b>：D6 / D10 / D20 / D100 / 硬币，支持 1~6 颗齐掷并统计总点数；</li>
 *   <li><b>盲抽签筒</b>：先设定总签数（2~20 支），可自定义签面或按号盲抽，支持不放回/放回两种模式与摇签动画。</li>
 * </ul>
 */
public class DeciderActivity extends Activity {

    private static final String PREF_NAME = "memowhale_decider_v1";
    private static final String KEY_WHEEL_ITEMS = "wheel_items_json";

    private static final int MODE_WHEEL = 0;
    private static final int MODE_DICE = 1;
    private static final int MODE_LOTS = 2;

    private static final int[] SLICE_COLORS = {
        0xFF8B5CF6, 0xFF38BDF8, 0xFFF43F5E, 0xFFF59E0B,
        0xFF10B981, 0xFFEC4899, 0xFF6366F1, 0xFF14B8A6,
        0xFFFB7185, 0xFFA855F7
    };

    private static final class WheelItem {
        String label;
        int weight;
        WheelItem(String label, int weight) {
            this.label = label;
            this.weight = Math.max(1, Math.min(99, weight));
        }
    }

    private SkinPack sp;
    private final Random rnd = new Random();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private int activeMode = MODE_WHEEL;
    private Button tabWheel, tabDice, tabLots;
    private FrameLayout contentHost;

    // ---- 1. 转盘状态 ----
    private final List<WheelItem> wheelItems = new ArrayList<>();
    private WheelCanvasView wheelView;
    private TextView wheelResultView;
    private LinearLayout wheelListBox;
    private Button spinBtn;
    private boolean spinning = false;
    private ValueAnimator spinAnimator;

    // ---- 2. 骰子状态 ----
    private int diceSides = 6;   // 2=硬币, 6, 10, 20, 100
    private int diceCount = 2;   // 1..6
    private final List<Integer> diceValues = new ArrayList<>();
    private DiceStageView diceStage;
    private TextView diceSummaryView;
    private TextView diceCountText;
    private LinearLayout diceSideBar;
    private boolean rollingDice = false;

    // ---- 3. 抽签状态 ----
    private int lotTotal = 6;
    private boolean lotNoReplace = true;
    private final List<String> lotAllLabels = new ArrayList<>();
    private final List<String> lotPool = new ArrayList<>();
    private final List<String> lotHistory = new ArrayList<>();
    private LotCylinderView lotView;
    private TextView lotStatusView;
    private TextView lotCountText;
    private TextView lotHistoryView;
    private Button lotModeBtn;
    private boolean shakingLots = false;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);
        loadWheelItems();
        resetLotPool(false);
        buildUi();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (spinAnimator != null) spinAnimator.cancel();
        handler.removeCallbacksAndMessages(null);
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));
        if (sp.ambientGlow && sp.ambientGlowAlpha > 0) {
            root.addView(new PixelArt.AmbientNeonGlowView(this, sp),
                    new FrameLayout.LayoutParams(-1, -1));
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // ---- 顶栏 ----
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
        title.setText("随机决定器");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 2);
        bar.addView(title);

        TextView badge = UiComponents.techBadge(this, sp, "LUCK // RNG",
                sp.ok, sp.softTint(sp.ok), sp.ok);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.setMargins(dp(10), 0, 0, 0);
        bar.addView(badge, glp);
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        // ---- 三模式切换栏（转盘 / 骰子 / 抽签）----
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setPadding(dp(12), dp(10), dp(12), dp(6));

        tabWheel = makeTabBtn("🎡 权重转盘", MODE_WHEEL);
        tabDice = makeTabBtn("🎲 像素骰子", MODE_DICE);
        tabLots = makeTabBtn("🎋 抽签筒", MODE_LOTS);

        LinearLayout.LayoutParams t1 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        t1.setMargins(0, 0, dp(6), 0);
        tabRow.addView(tabWheel, t1);
        LinearLayout.LayoutParams t2 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        t2.setMargins(dp(3), 0, dp(3), 0);
        tabRow.addView(tabDice, t2);
        LinearLayout.LayoutParams t3 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        t3.setMargins(dp(6), 0, 0, 0);
        tabRow.addView(tabLots, t3);
        col.addView(tabRow, new LinearLayout.LayoutParams(-1, -2));

        // ---- 主内容容器 ----
        contentHost = new FrameLayout(this);
        col.addView(contentHost, new LinearLayout.LayoutParams(-1, 0, 1f));

        col.addView(BottomBar.build(this, BottomBar.TOOLBOX), new LinearLayout.LayoutParams(-1, -2));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        PixelTransition.playIfNeeded(this);

        switchMode(MODE_WHEEL);
    }

    private Button makeTabBtn(String text, final int mode) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setSingleLine(true);
        b.setTextSize(sp.metaSize);
        b.setPadding(dp(4), 0, dp(4), 0);
        UiTheme.applyTypeface(b, sp, true);
        b.setOnClickListener(v -> switchMode(mode));
        return b;
    }

    private void switchMode(int mode) {
        activeMode = mode;
        styleTab(tabWheel, mode == MODE_WHEEL, sp.accent);
        styleTab(tabDice, mode == MODE_DICE, sp.accentAlt);
        styleTab(tabLots, mode == MODE_LOTS, sp.ok);

        contentHost.removeAllViews();
        if (mode == MODE_WHEEL) {
            contentHost.addView(buildWheelPage(), new FrameLayout.LayoutParams(-1, -1));
        } else if (mode == MODE_DICE) {
            contentHost.addView(buildDicePage(), new FrameLayout.LayoutParams(-1, -1));
        } else {
            contentHost.addView(buildLotsPage(), new FrameLayout.LayoutParams(-1, -1));
        }
    }

    private void styleTab(Button b, boolean active, int accent) {
        if (b == null) return;
        b.setTextColor(active ? 0xFF0B0A14 : sp.textMuted);
        int bg = active ? accent : sp.inset();
        int bd = active ? accent : sp.borderStrong();
        b.setBackground(PixelArt.pixelButton(this, sp, bg, bd,
                SkinPack.withAlpha(accent, 0x44), sp.neutralPressed(), true));
    }

    // =========================================================================
    // 模式一：权重转盘（自定义选项 & 权重 + 真实加权随机 + 弹性减速旋转）
    // =========================================================================

    private View buildWheelPage() {
        ScrollView sc = new ScrollView(this);
        sc.setClipToPadding(false);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(12), dp(6), dp(12), dp(24));

        // 1) 转盘主舞台卡片
        LinearLayout stageCard = new LinearLayout(this);
        stageCard.setOrientation(LinearLayout.VERTICAL);
        stageCard.setGravity(Gravity.CENTER_HORIZONTAL);
        stageCard.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.borderStrong(), sp.accent));
        stageCard.setPadding(dp(12), dp(12), dp(12), dp(14));

        wheelView = new WheelCanvasView(this);
        wheelView.setItems(wheelItems);
        wheelView.setOnClickListener(v -> startSpin());
        stageCard.addView(wheelView, new LinearLayout.LayoutParams(dp(264), dp(264)));

        wheelResultView = new TextView(this);
        wheelResultView.setText("点击转盘或下方按钮开转！");
        wheelResultView.setTextSize(sp.bodySize + 0.5f);
        wheelResultView.setTextColor(0xFFFFD166);
        wheelResultView.setGravity(Gravity.CENTER);
        UiTheme.applyTypeface(wheelResultView, sp, true);
        wheelResultView.setPadding(dp(8), dp(8), dp(8), dp(8));
        stageCard.addView(wheelResultView, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        actRow.setGravity(Gravity.CENTER_VERTICAL);

        spinBtn = new Button(this);
        spinBtn.setText("✦ 开始旋转");
        spinBtn.setAllCaps(false);
        spinBtn.setStateListAnimator(null);
        spinBtn.setTextSize(sp.bodySize);
        UiComponents.stylePrimaryButton(spinBtn, this, sp);
        spinBtn.setOnClickListener(v -> startSpin());
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, dp(42), 1.4f);
        sLp.setMargins(0, 0, dp(8), 0);
        actRow.addView(spinBtn, sLp);

        Button addBtn = new Button(this);
        addBtn.setText("＋ 加选项");
        addBtn.setAllCaps(false);
        addBtn.setStateListAnimator(null);
        addBtn.setTextSize(sp.metaSize + 0.5f);
        UiComponents.styleCyanButton(addBtn, this, sp);
        addBtn.setOnClickListener(v -> showEditWheelItemDialog(-1));
        actRow.addView(addBtn, new LinearLayout.LayoutParams(0, dp(42), 1f));
        stageCard.addView(actRow, new LinearLayout.LayoutParams(-1, -2));

        page.addView(stageCard, new LinearLayout.LayoutParams(-1, -2));

        // 2) 快捷预设模板条
        LinearLayout tplRow = new LinearLayout(this);
        tplRow.setOrientation(LinearLayout.HORIZONTAL);
        tplRow.setGravity(Gravity.CENTER_VERTICAL);
        tplRow.setPadding(0, dp(10), 0, dp(6));

        TextView tplLbl = new TextView(this);
        tplLbl.setText("模板：");
        tplLbl.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(tplLbl, sp, true);
        tplLbl.setTextColor(sp.textMuted);
        tplRow.addView(tplLbl);

        tplRow.addView(makeSmallChip("吃什么", v -> applyTemplate(0)));
        tplRow.addView(makeSmallChip("摸鱼/干活", v -> applyTemplate(1)));
        tplRow.addView(makeSmallChip("是非题", v -> applyTemplate(2)));
        page.addView(tplRow, new LinearLayout.LayoutParams(-1, -2));

        // 3) 选项与权重列表（点条目改名/权重，右端快捷 - / + 调权重或删）
        LinearLayout listCard = new LinearLayout(this);
        listCard.setOrientation(LinearLayout.VERTICAL);
        listCard.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.borderStrong(), sp.accentAlt));
        listCard.setPadding(dp(12), dp(10), dp(12), dp(10));

        TextView listHead = new TextView(this);
        listHead.setText("选项与权重（点文字改名 · 权重越高扇区越大）");
        listHead.setTextSize(Math.max(10.5f, sp.metaSize - 0.5f));
        UiTheme.applyTypeface(listHead, sp, true);
        listHead.setTextColor(sp.textMuted);
        listHead.setPadding(0, 0, 0, dp(8));
        listCard.addView(listHead);

        wheelListBox = new LinearLayout(this);
        wheelListBox.setOrientation(LinearLayout.VERTICAL);
        listCard.addView(wheelListBox, new LinearLayout.LayoutParams(-1, -2));
        renderWheelItemList();

        LinearLayout.LayoutParams lcLp = new LinearLayout.LayoutParams(-1, -2);
        lcLp.setMargins(0, dp(4), 0, 0);
        page.addView(listCard, lcLp);

        sc.addView(page);
        return sc;
    }

    private Button makeSmallChip(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setSingleLine(true);
        b.setTextSize(Math.max(10.5f, sp.metaSize - 0.5f));
        UiTheme.applyTypeface(b, sp, false);
        b.setTextColor(sp.text);
        b.setBackground(PixelArt.pixelButton(this, sp, sp.inset(), sp.borderStrong(),
                SkinPack.withAlpha(sp.accentAlt, 0x33), sp.neutralPressed(), true));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(10), 0, dp(10), 0);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(30));
        lp.setMargins(dp(6), 0, 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    private void applyTemplate(int tpl) {
        if (spinning) return;
        wheelItems.clear();
        if (tpl == 0) {
            wheelItems.add(new WheelItem("拉面", 3));
            wheelItems.add(new WheelItem("炸鸡", 2));
            wheelItems.add(new WheelItem("麻辣烫", 3));
            wheelItems.add(new WheelItem("汉堡", 2));
            wheelItems.add(new WheelItem("轻食沙拉", 1));
        } else if (tpl == 1) {
            wheelItems.add(new WheelItem("立刻开工", 4));
            wheelItems.add(new WheelItem("先喝奶茶", 2));
            wheelItems.add(new WheelItem("打把舞萌", 2));
            wheelItems.add(new WheelItem("小睡15分", 1));
        } else {
            wheelItems.add(new WheelItem("冲！干了", 1));
            wheelItems.add(new WheelItem("算了下次", 1));
        }
        saveWheelItems();
        refreshWheelUi();
        if (wheelResultView != null) wheelResultView.setText("已载入模板，点转盘开转！");
    }

    private void renderWheelItemList() {
        if (wheelListBox == null) return;
        wheelListBox.removeAllViews();
        int totalW = 0;
        for (WheelItem it : wheelItems) totalW += it.weight;
        if (totalW <= 0) totalW = 1;

        for (int i = 0; i < wheelItems.size(); i++) {
            final int idx = i;
            final WheelItem it = wheelItems.get(i);
            int sliceColor = SLICE_COLORS[i % SLICE_COLORS.length];
            int pct = Math.round(it.weight * 100f / totalW);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundColor(0x66120F24);
            row.setPadding(dp(8), dp(6), dp(6), dp(6));

            // 颜色小方块
            View dot = new View(this);
            dot.setBackgroundColor(sliceColor);
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(12), dp(24));
            dotLp.setMargins(0, 0, dp(8), 0);
            row.addView(dot, dotLp);

            // 选项名 + 概率占比（点击改名/改权重）
            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            TextView lbl = new TextView(this);
            lbl.setText(it.label);
            lbl.setTextSize(sp.bodySize - 0.5f);
            lbl.setTextColor(sp.text);
            lbl.setSingleLine(true);
            lbl.setEllipsize(TextUtils.TruncateAt.END);
            UiTheme.applyTypeface(lbl, sp, true);
            textCol.addView(lbl);

            TextView sub = new TextView(this);
            sub.setText("权重 " + it.weight + " · 约 " + pct + "%");
            sub.setTextSize(Math.max(10f, sp.metaSize - 1.5f));
            sub.setTextColor(sp.textMuted);
            UiTheme.applyTypeface(sub, sp, false);
            textCol.addView(sub);
            textCol.setOnClickListener(v -> {
                if (!spinning) showEditWheelItemDialog(idx);
            });
            row.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1f));

            // 快捷 - / + 权重键 + 删除键
            Button minus = makeTinyStepBtn("－", sp.inset(), sp.borderStrong(), sp.text);
            minus.setOnClickListener(v -> {
                if (spinning) return;
                if (it.weight > 1) {
                    it.weight--;
                    saveWheelItems();
                    refreshWheelUi();
                }
            });
            row.addView(minus, new LinearLayout.LayoutParams(dp(30), dp(30)));

            TextView wNum = new TextView(this);
            wNum.setText(String.valueOf(it.weight));
            wNum.setTextSize(sp.metaSize);
            wNum.setTextColor(0xFFFFD166);
            wNum.setGravity(Gravity.CENTER);
            UiTheme.applyTypeface(wNum, sp, true);
            row.addView(wNum, new LinearLayout.LayoutParams(dp(28), dp(30)));

            Button plus = makeTinyStepBtn("＋", sp.inset(), sp.borderStrong(), sp.accentAlt);
            plus.setOnClickListener(v -> {
                if (spinning) return;
                if (it.weight < 99) {
                    it.weight++;
                    saveWheelItems();
                    refreshWheelUi();
                }
            });
            row.addView(plus, new LinearLayout.LayoutParams(dp(30), dp(30)));

            Button del = makeTinyStepBtn("✕", 0x33FF5C7A, 0xAAFF5C7A, 0xFFFF6B7A);
            del.setOnClickListener(v -> {
                if (spinning) return;
                if (wheelItems.size() <= 2) {
                    if (wheelResultView != null) wheelResultView.setText("至少保留 2 个选项才能转哦～");
                    return;
                }
                wheelItems.remove(idx);
                saveWheelItems();
                refreshWheelUi();
            });
            LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(dp(30), dp(30));
            delLp.setMargins(dp(6), 0, 0, 0);
            row.addView(del, delLp);

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.setMargins(0, 0, 0, dp(6));
            wheelListBox.addView(row, rlp);
        }
    }

    private Button makeTinyStepBtn(String text, int bg, int border, int fg) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setTextSize(13f);
        b.setGravity(Gravity.CENTER);
        UiTheme.applyTypeface(b, sp, true);
        b.setTextColor(fg);
        b.setBackground(PixelArt.pixelButton(this, sp, bg, border,
                SkinPack.withAlpha(border, 0x44), sp.neutralPressed(), true));
        return b;
    }

    private void showEditWheelItemDialog(final int editIdx) {
        boolean isNew = (editIdx < 0 || editIdx >= wheelItems.size());
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(12), dp(18), dp(6));

        final EditText nameEt = new EditText(this);
        nameEt.setHint("选项名字（比如：火锅、打舞萌）");
        nameEt.setSingleLine(true);
        nameEt.setText(isNew ? "" : wheelItems.get(editIdx).label);
        nameEt.setTextSize(sp.bodySize);
        UiTheme.applyTypeface(nameEt, sp, false);
        box.addView(nameEt, new LinearLayout.LayoutParams(-1, -2));

        final EditText weightEt = new EditText(this);
        weightEt.setHint("权重（1~99，数字越大抽中概率越高）");
        weightEt.setSingleLine(true);
        weightEt.setInputType(InputType.TYPE_CLASS_NUMBER);
        weightEt.setText(isNew ? "1" : String.valueOf(wheelItems.get(editIdx).weight));
        weightEt.setTextSize(sp.bodySize);
        UiTheme.applyTypeface(weightEt, sp, false);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, -2);
        wlp.setMargins(0, dp(10), 0, 0);
        box.addView(weightEt, wlp);

        UiComponents.dialog(this)
                .setTitle(isNew ? "添加转盘选项" : "编辑选项与权重")
                .setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("确定", (d, w) -> {
                    String lbl = nameEt.getText() == null ? "" : nameEt.getText().toString().trim();
                    if (lbl.isEmpty()) return;
                    int wt = 1;
                    try {
                        wt = Integer.parseInt(weightEt.getText().toString().trim());
                    } catch (Throwable ignored) { }
                    wt = Math.max(1, Math.min(99, wt));
                    if (isNew) {
                        wheelItems.add(new WheelItem(lbl, wt));
                    } else {
                        wheelItems.get(editIdx).label = lbl;
                        wheelItems.get(editIdx).weight = wt;
                    }
                    saveWheelItems();
                    refreshWheelUi();
                })
                .show();
    }

    private void refreshWheelUi() {
        if (wheelView != null) {
            wheelView.setItems(wheelItems);
            wheelView.invalidate();
        }
        renderWheelItemList();
    }

    private void startSpin() {
        if (spinning || wheelItems.isEmpty() || wheelView == null) return;
        int totalW = 0;
        for (WheelItem it : wheelItems) totalW += it.weight;
        if (totalW <= 0) return;

        // 1) 严格按权重抽中奖扇区
        int r = rnd.nextInt(totalW);
        int winnerIdx = 0;
        int acc = 0;
        for (int i = 0; i < wheelItems.size(); i++) {
            acc += wheelItems.get(i).weight;
            if (r < acc) {
                winnerIdx = i;
                break;
            }
        }

        // 2) 计算该扇区的起始角与跨度（Canvas 0° 在 3 点钟，顶部指针在 270°）
        float startDeg = 0f;
        for (int i = 0; i < winnerIdx; i++) {
            startDeg += 360f * wheelItems.get(i).weight / (float) totalW;
        }
        float sweepDeg = 360f * wheelItems.get(winnerIdx).weight / (float) totalW;
        // 在获奖扇区内部 [18%, 82%] 区间随机停稳，视觉绝不压边线
        float targetLocalDeg = startDeg + sweepDeg * (0.18f + rnd.nextFloat() * 0.64f);
        float desiredMod = ((270f - targetLocalDeg) % 360f + 360f) % 360f;

        float fromAngle = wheelView.getRotationDeg();
        float curMod = ((fromAngle % 360f) + 360f) % 360f;
        float deltaMod = (desiredMod - curMod + 360f) % 360f;
        int extraTurns = 6 + rnd.nextInt(3);
        float toAngle = fromAngle + extraTurns * 360f + deltaMod;

        spinning = true;
        if (spinBtn != null) spinBtn.setText("旋转中…");
        if (wheelResultView != null) wheelResultView.setText("命运齿轮转动中…");

        final int finalWinner = winnerIdx;
        final int finalTotalW = totalW;
        if (spinAnimator != null) spinAnimator.cancel();
        spinAnimator = ValueAnimator.ofFloat(fromAngle, toAngle);
        spinAnimator.setDuration(3300L);
        spinAnimator.setInterpolator(new DecelerateInterpolator(3.0f));
        spinAnimator.addUpdateListener(anim -> {
            float ang = (Float) anim.getAnimatedValue();
            wheelView.setRotationDeg(ang);
            wheelView.setSpinning(true);
        });
        spinAnimator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                spinning = false;
                wheelView.setSpinning(false);
                if (spinBtn != null) spinBtn.setText("✦ 再转一次");
                if (finalWinner >= 0 && finalWinner < wheelItems.size()) {
                    WheelItem win = wheelItems.get(finalWinner);
                    int pct = Math.round(win.weight * 100f / finalTotalW);
                    if (wheelResultView != null) {
                        wheelResultView.setText("★ 选中：「" + win.label + "」 (权重 " + win.weight + " · " + pct + "%)");
                    }
                }
            }
        });
        spinAnimator.start();
    }

    private void loadWheelItems() {
        wheelItems.clear();
        try {
            SharedPreferences prefs = getSharedPreferences(PREF_NAME, MODE_PRIVATE);
            String raw = prefs.getString(KEY_WHEEL_ITEMS, "");
            if (!raw.isEmpty()) {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String lbl = o.optString("label", "").trim();
                    int wt = o.optInt("weight", 1);
                    if (!lbl.isEmpty()) wheelItems.add(new WheelItem(lbl, wt));
                }
            }
        } catch (Throwable ignored) { }

        if (wheelItems.size() < 2) {
            wheelItems.clear();
            wheelItems.add(new WheelItem("拉面", 3));
            wheelItems.add(new WheelItem("炸鸡", 2));
            wheelItems.add(new WheelItem("麻辣烫", 3));
            wheelItems.add(new WheelItem("汉堡", 2));
            wheelItems.add(new WheelItem("轻食沙拉", 1));
        }
    }

    private void saveWheelItems() {
        try {
            JSONArray arr = new JSONArray();
            for (WheelItem it : wheelItems) {
                JSONObject o = new JSONObject();
                o.put("label", it.label);
                o.put("weight", it.weight);
                arr.put(o);
            }
            getSharedPreferences(PREF_NAME, MODE_PRIVATE)
                    .edit()
                    .putString(KEY_WHEEL_ITEMS, arr.toString())
                    .apply();
        } catch (Throwable ignored) { }
    }

    /** 赛博像素风权重转盘自绘控件。 */
    private static class WheelCanvasView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pxPaint = new Paint();
        private final Path pointerPath = new Path();
        private final RectF oval = new RectF();
        private List<WheelItem> items = new ArrayList<>();
        private float rotationDeg = 0f;
        private boolean isSpinning = false;

        WheelCanvasView(Context ctx) {
            super(ctx);
            pxPaint.setAntiAlias(false);
            Typeface pf = UiTheme.pixelTypeface(ctx);
            if (pf != null) {
                paint.setTypeface(pf);
                pxPaint.setTypeface(pf);
            }
        }

        void setItems(List<WheelItem> list) {
            this.items = list;
            invalidate();
        }

        void setRotationDeg(float deg) {
            this.rotationDeg = deg;
            invalidate();
        }

        float getRotationDeg() { return rotationDeg; }

        void setSpinning(boolean s) {
            this.isSpinning = s;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f;
            float cy = h / 2f + 10f;
            float radius = Math.min(w, h) * 0.43f;

            // 外圈赛博跑马灯暗环
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF1A1432);
            c.drawCircle(cx, cy, radius + 16f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4f);
            paint.setColor(0xFFB48CFF);
            c.drawCircle(cx, cy, radius + 15f, paint);

            // 跑马灯 12 颗发光小灯珠
            paint.setStyle(Paint.Style.FILL);
            int bulbCount = 12;
            int chase = isSpinning ? (int) (Math.abs(rotationDeg) / 28f) : 0;
            for (int i = 0; i < bulbCount; i++) {
                double rad = Math.toRadians(i * (360.0 / bulbCount));
                float bx = cx + (float) Math.cos(rad) * (radius + 8f);
                float by = cy + (float) Math.sin(rad) * (radius + 8f);
                boolean lit = ((i + chase) % 2 == 0);
                paint.setColor(lit ? 0xFFFFD166 : 0xFF7CF2D8);
                c.drawRect(bx - 4f, by - 4f, bx + 4f, by + 4f, paint);
            }

            int totalW = 0;
            for (WheelItem it : items) totalW += it.weight;
            if (totalW <= 0) totalW = 1;

            oval.set(cx - radius, cy - radius, cx + radius, cy + radius);
            float curAngle = rotationDeg;

            for (int i = 0; i < items.size(); i++) {
                WheelItem it = items.get(i);
                float sweep = 360f * it.weight / (float) totalW;
                int col = SLICE_COLORS[i % SLICE_COLORS.length];

                paint.setStyle(Paint.Style.FILL);
                paint.setColor(col);
                c.drawArc(oval, curAngle, sweep, true, paint);

                // 扇区暗色分割线
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3f);
                paint.setColor(0xFF0E0B1D);
                c.drawArc(oval, curAngle, sweep, true, paint);

                // 扇区内文字（沿半径居中绘制）
                if (sweep >= 14f) {
                    float midAngle = curAngle + sweep / 2f;
                    c.save();
                    c.rotate(midAngle, cx, cy);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xFFFFFFFF);
                    paint.setTextAlign(Paint.Align.CENTER);
                    float ts = Math.max(20f, Math.min(30f, sweep * 0.42f));
                    paint.setTextSize(ts);
                    String txt = it.label.length() > 5 ? it.label.substring(0, 5) + "…" : it.label;
                    c.drawText(txt, cx + radius * 0.60f, cy + ts * 0.34f, paint);
                    c.restore();
                }
                curAngle += sweep;
            }

            // 中心 SPIN 像素圆钮
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF0E0B1D);
            c.drawCircle(cx, cy, radius * 0.22f + 4f, paint);
            paint.setColor(0xFF281F4A);
            c.drawCircle(cx, cy, radius * 0.22f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3f);
            paint.setColor(0xFF7CF2D8);
            c.drawCircle(cx, cy, radius * 0.22f, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFFFD166);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(24f);
            c.drawText("GO", cx, cy + 9f, paint);

            // 顶部发光金色指针（精确指向 270° 顶缘）
            float tipY = cy - radius + 12f;
            float baseY = cy - radius - 22f;
            pointerPath.reset();
            pointerPath.moveTo(cx, tipY);
            pointerPath.lineTo(cx - 16f, baseY);
            pointerPath.lineTo(cx + 16f, baseY);
            pointerPath.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFFFD166);
            c.drawPath(pointerPath, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3f);
            paint.setColor(0xFF0E0B1D);
            c.drawPath(pointerPath, paint);
            paint.setTextAlign(Paint.Align.LEFT);
        }
    }

    // =========================================================================
    // 模式二：像素骰子（硬币 / D6 / D10 / D20 / D100，支持 1~6 颗齐掷）
    // =========================================================================

    private View buildDicePage() {
        ScrollView sc = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(12), dp(6), dp(12), dp(24));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.borderStrong(), sp.accentAlt));
        card.setPadding(dp(14), dp(14), dp(14), dp(14));

        // 骰子类型选择
        diceSideBar = new LinearLayout(this);
        diceSideBar.setOrientation(LinearLayout.HORIZONTAL);
        diceSideBar.setGravity(Gravity.CENTER_VERTICAL);
        renderDiceSideBar();
        card.addView(diceSideBar, new LinearLayout.LayoutParams(-1, -2));

        // 颗数调节
        LinearLayout cntRow = new LinearLayout(this);
        cntRow.setOrientation(LinearLayout.HORIZONTAL);
        cntRow.setGravity(Gravity.CENTER_VERTICAL);
        cntRow.setPadding(0, dp(12), 0, dp(8));

        TextView cntLbl = new TextView(this);
        cntLbl.setText("投掷数量：");
        cntLbl.setTextSize(sp.bodySize - 0.5f);
        UiTheme.applyTypeface(cntLbl, sp, true);
        cntLbl.setTextColor(sp.text);
        cntRow.addView(cntLbl, new LinearLayout.LayoutParams(0, -2, 1f));

        Button subBtn = makeTinyStepBtn("－", sp.inset(), sp.borderStrong(), sp.text);
        subBtn.setOnClickListener(v -> {
            if (!rollingDice && diceCount > 1) {
                diceCount--;
                updateDiceCountUi();
            }
        });
        cntRow.addView(subBtn, new LinearLayout.LayoutParams(dp(36), dp(34)));

        diceCountText = new TextView(this);
        diceCountText.setText(diceCount + " 颗");
        diceCountText.setTextSize(sp.bodySize);
        diceCountText.setTextColor(0xFFFFD166);
        diceCountText.setGravity(Gravity.CENTER);
        UiTheme.applyTypeface(diceCountText, sp, true);
        cntRow.addView(diceCountText, new LinearLayout.LayoutParams(dp(64), dp(34)));

        Button addBtn = makeTinyStepBtn("＋", sp.inset(), sp.borderStrong(), sp.accentAlt);
        addBtn.setOnClickListener(v -> {
            if (!rollingDice && diceCount < 6) {
                diceCount++;
                updateDiceCountUi();
            }
        });
        cntRow.addView(addBtn, new LinearLayout.LayoutParams(dp(36), dp(34)));
        card.addView(cntRow, new LinearLayout.LayoutParams(-1, -2));

        // 骰子像素舞台
        diceStage = new DiceStageView(this);
        initDicePreview();
        card.addView(diceStage, new LinearLayout.LayoutParams(-1, dp(210)));

        diceSummaryView = new TextView(this);
        diceSummaryView.setText("点击下方掷出像素骰子！");
        diceSummaryView.setTextSize(sp.bodySize + 0.5f);
        diceSummaryView.setTextColor(0xFF7CF2D8);
        diceSummaryView.setGravity(Gravity.CENTER);
        UiTheme.applyTypeface(diceSummaryView, sp, true);
        diceSummaryView.setPadding(0, dp(8), 0, dp(12));
        card.addView(diceSummaryView, new LinearLayout.LayoutParams(-1, -2));

        Button rollBtn = new Button(this);
        rollBtn.setText("🎲 掷骰子！");
        rollBtn.setAllCaps(false);
        rollBtn.setStateListAnimator(null);
        rollBtn.setTextSize(sp.bodySize);
        UiComponents.styleCyanButton(rollBtn, this, sp);
        rollBtn.setOnClickListener(v -> startRollDice());
        card.addView(rollBtn, new LinearLayout.LayoutParams(-1, dp(44)));

        page.addView(card, new LinearLayout.LayoutParams(-1, -2));
        sc.addView(page);
        return sc;
    }

    private void renderDiceSideBar() {
        if (diceSideBar == null) return;
        diceSideBar.removeAllViews();
        int[] sides = { 2, 6, 10, 20, 100 };
        String[] names = { "硬币", "D6", "D10", "D20", "D100" };
        for (int i = 0; i < sides.length; i++) {
            final int s = sides[i];
            boolean sel = (diceSides == s);
            Button b = new Button(this);
            b.setText(names[i]);
            b.setAllCaps(false);
            b.setStateListAnimator(null);
            b.setSingleLine(true);
            b.setTextSize(sp.metaSize);
            b.setPadding(dp(4), 0, dp(4), 0);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            UiTheme.applyTypeface(b, sp, sel);
            b.setTextColor(sel ? 0xFF0B0A14 : sp.text);
            b.setBackground(PixelArt.pixelButton(this, sp,
                    sel ? sp.accentAlt : sp.inset(),
                    sel ? sp.accentAlt : sp.borderStrong(),
                    SkinPack.withAlpha(sp.accentAlt, 0x44), sp.neutralPressed(), true));
            b.setOnClickListener(v -> {
                if (rollingDice) return;
                diceSides = s;
                renderDiceSideBar();
                initDicePreview();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(34), 1f);
            if (i > 0) lp.setMargins(dp(5), 0, 0, 0);
            diceSideBar.addView(b, lp);
        }
    }

    private void updateDiceCountUi() {
        if (diceCountText != null) diceCountText.setText(diceCount + " 颗");
        initDicePreview();
    }

    private void initDicePreview() {
        diceValues.clear();
        for (int i = 0; i < diceCount; i++) diceValues.add(diceSides == 2 ? 1 : diceSides);
        if (diceStage != null) diceStage.setState(diceSides, diceValues, false);
    }

    private void startRollDice() {
        if (rollingDice || diceStage == null) return;
        rollingDice = true;
        if (diceSummaryView != null) diceSummaryView.setText("哗啦哗啦滚动中…");

        final int totalSteps = 10;
        for (int step = 0; step < totalSteps; step++) {
            final boolean last = (step == totalSteps - 1);
            handler.postDelayed(() -> {
                diceValues.clear();
                int sum = 0;
                int heads = 0;
                for (int i = 0; i < diceCount; i++) {
                    int val = 1 + rnd.nextInt(diceSides);
                    diceValues.add(val);
                    sum += val;
                    if (val == 1) heads++;
                }
                if (diceStage != null) diceStage.setState(diceSides, diceValues, !last);
                if (last) {
                    rollingDice = false;
                    if (diceSummaryView != null) {
                        if (diceSides == 2) {
                            diceSummaryView.setText("★ 正面 " + heads + " 枚 · 反面 " + (diceCount - heads) + " 枚");
                        } else {
                            diceSummaryView.setText("★ 总点数：" + sum + "  （" + diceCount + "×D" + diceSides + "）");
                        }
                    }
                }
            }, step * 65L);
        }
    }

    /** 8-bit 像素骰子 / 金币舞台绘制。 */
    private static class DiceStageView extends View {
        private final Paint p = new Paint();
        private int sides = 6;
        private List<Integer> values = new ArrayList<>();
        private boolean tumbling = false;

        DiceStageView(Context ctx) {
            super(ctx);
            p.setAntiAlias(false);
            Typeface pf = UiTheme.pixelTypeface(ctx);
            if (pf != null) p.setTypeface(pf);
        }

        void setState(int sides, List<Integer> vals, boolean tumbling) {
            this.sides = sides;
            this.values = new ArrayList<>(vals);
            this.tumbling = tumbling;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0 || values.isEmpty()) return;
            p.setColor(0xFF120F24);
            c.drawRect(0, 0, w, h, p);

            int n = values.size();
            int cols = (n <= 3) ? n : 3;
            int rows = (n + cols - 1) / cols;
            float cellW = w / (float) cols;
            float cellH = h / (float) rows;
            float sz = Math.min(cellW, cellH) * 0.68f;

            for (int i = 0; i < n; i++) {
                int r = i / cols, col = i % cols;
                float cx = (col + 0.5f) * cellW;
                float cy = (r + 0.5f) * cellH;
                if (tumbling) {
                    cx += ((i % 2 == 0) ? 1 : -1) * 8f;
                    cy += ((i % 3 == 0) ? -7f : 7f);
                }
                int val = values.get(i);
                if (sides == 2) {
                    drawCoin(c, cx, cy, sz * 0.48f, val == 1);
                } else if (sides == 6) {
                    drawD6(c, cx, cy, sz, val);
                } else {
                    drawNumericDie(c, cx, cy, sz, val);
                }
            }
        }

        private void drawCoin(Canvas c, float cx, float cy, float rad, boolean heads) {
            p.setColor(0xFF0B0A14);
            c.drawCircle(cx, cy, rad + 4f, p);
            p.setColor(heads ? 0xFFFFD166 : 0xFF7CF2D8);
            c.drawCircle(cx, cy, rad, p);
            p.setColor(heads ? 0xFFB45309 : 0xFF0F766E);
            c.drawCircle(cx, cy, rad * 0.78f, p);
            p.setColor(0xFFFFFFFF);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(rad * 0.85f);
            c.drawText(heads ? "正" : "反", cx, cy + rad * 0.30f, p);
            p.setTextAlign(Paint.Align.LEFT);
        }

        private void drawD6(Canvas c, float cx, float cy, float sz, int val) {
            float half = sz / 2f;
            p.setColor(0xFF090714);
            c.drawRect(cx - half - 4, cy - half - 4, cx + half + 4, cy + half + 4, p);
            p.setColor(0xFFECE8FF);
            c.drawRect(cx - half, cy - half, cx + half, cy + half, p);
            p.setColor(0xFFB48CFF);
            c.drawRect(cx - half, cy + half - 7, cx + half, cy + half, p);

            float off = sz * 0.25f;
            float pr = Math.max(5f, sz * 0.085f);
            int pipColor = (val == 1 || val == 4) ? 0xFFE11D48 : 0xFF1A1432;
            p.setColor(pipColor);
            if (val == 1 || val == 3 || val == 5) drawPip(c, cx, cy, pr);
            if (val >= 2) { drawPip(c, cx - off, cy - off, pr); drawPip(c, cx + off, cy + off, pr); }
            if (val >= 4) { drawPip(c, cx + off, cy - off, pr); drawPip(c, cx - off, cy + off, pr); }
            if (val == 6) { drawPip(c, cx - off, cy, pr); drawPip(c, cx + off, cy, pr); }
        }

        private void drawPip(Canvas c, float x, float y, float r) {
            c.drawRect(x - r, y - r, x + r, y + r, p);
        }

        private void drawNumericDie(Canvas c, float cx, float cy, float sz, int val) {
            float half = sz / 2f;
            p.setColor(0xFF090714);
            c.drawRect(cx - half - 4, cy - half - 4, cx + half + 4, cy + half + 4, p);
            p.setColor(0xFF281F4A);
            c.drawRect(cx - half, cy - half, cx + half, cy + half, p);
            p.setColor(0xFF7CF2D8);
            c.drawRect(cx - half, cy - half, cx + half, cy - half + 5, p);
            p.setColor(0xFFFFD166);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(sz * 0.44f);
            c.drawText(String.valueOf(val), cx, cy + sz * 0.16f, p);
            p.setTextAlign(Paint.Align.LEFT);
        }
    }

    // =========================================================================
    // 模式三：盲抽签筒（先决定签数 2~20 支 + 自定义签文 + 放回/不放回 + 摇签动画）
    // =========================================================================

    private View buildLotsPage() {
        ScrollView sc = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(12), dp(6), dp(12), dp(24));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.borderStrong(), sp.ok));
        card.setPadding(dp(14), dp(12), dp(14), dp(14));

        // Step 1：先决定总签数（2 ~ 20）
        LinearLayout numRow = new LinearLayout(this);
        numRow.setOrientation(LinearLayout.HORIZONTAL);
        numRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView numLbl = new TextView(this);
        numLbl.setText("总签数：");
        numLbl.setTextSize(sp.bodySize - 0.5f);
        UiTheme.applyTypeface(numLbl, sp, true);
        numLbl.setTextColor(sp.text);
        numRow.addView(numLbl, new LinearLayout.LayoutParams(0, -2, 1f));

        Button minus = makeTinyStepBtn("－", sp.inset(), sp.borderStrong(), sp.text);
        minus.setOnClickListener(v -> {
            if (!shakingLots && lotTotal > 2) {
                lotTotal--;
                resetLotPool(false);
                updateLotsUi();
            }
        });
        numRow.addView(minus, new LinearLayout.LayoutParams(dp(34), dp(34)));

        lotCountText = new TextView(this);
        lotCountText.setText(lotTotal + " 支");
        lotCountText.setTextSize(sp.bodySize);
        lotCountText.setTextColor(0xFFFFD166);
        lotCountText.setGravity(Gravity.CENTER);
        UiTheme.applyTypeface(lotCountText, sp, true);
        numRow.addView(lotCountText, new LinearLayout.LayoutParams(dp(64), dp(34)));

        Button plus = makeTinyStepBtn("＋", sp.inset(), sp.borderStrong(), sp.ok);
        plus.setOnClickListener(v -> {
            if (!shakingLots && lotTotal < 20) {
                lotTotal++;
                resetLotPool(false);
                updateLotsUi();
            }
        });
        numRow.addView(plus, new LinearLayout.LayoutParams(dp(34), dp(34)));
        card.addView(numRow, new LinearLayout.LayoutParams(-1, -2));

        // 快捷签数 + 放回模式 + 自定义签文
        LinearLayout optRow = new LinearLayout(this);
        optRow.setOrientation(LinearLayout.HORIZONTAL);
        optRow.setGravity(Gravity.CENTER_VERTICAL);
        optRow.setPadding(0, dp(8), 0, dp(8));

        lotModeBtn = makeSmallChip(lotNoReplace ? "模式：不放回" : "模式：放回", v -> {
            lotNoReplace = !lotNoReplace;
            if (lotModeBtn != null) lotModeBtn.setText(lotNoReplace ? "模式：不放回" : "模式：放回");
        });
        optRow.addView(lotModeBtn);
        optRow.addView(makeSmallChip("✎ 写签文", v -> showEditLotsDialog()));
        optRow.addView(makeSmallChip("↺ 重装", v -> {
            resetLotPool(true);
            updateLotsUi();
        }));
        card.addView(optRow, new LinearLayout.LayoutParams(-1, -2));

        // 像素竹签筒舞台
        lotView = new LotCylinderView(this);
        lotView.setState(lotPool.size(), lotTotal, "", 0f, false);
        card.addView(lotView, new LinearLayout.LayoutParams(-1, dp(220)));

        lotStatusView = new TextView(this);
        lotStatusView.setText("筒内剩余 " + lotPool.size() + " / " + lotTotal + " 支签");
        lotStatusView.setTextSize(sp.bodySize);
        lotStatusView.setTextColor(0xFFFFD166);
        lotStatusView.setGravity(Gravity.CENTER);
        UiTheme.applyTypeface(lotStatusView, sp, true);
        lotStatusView.setPadding(0, dp(8), 0, dp(10));
        card.addView(lotStatusView, new LinearLayout.LayoutParams(-1, -2));

        Button drawBtn = new Button(this);
        drawBtn.setText("🎋 摇签抽一支！");
        drawBtn.setAllCaps(false);
        drawBtn.setStateListAnimator(null);
        drawBtn.setTextSize(sp.bodySize);
        UiComponents.styleMintButton(drawBtn, this, sp);
        drawBtn.setOnClickListener(v -> startDrawLot());
        card.addView(drawBtn, new LinearLayout.LayoutParams(-1, dp(44)));

        lotHistoryView = new TextView(this);
        lotHistoryView.setTextSize(Math.max(10.5f, sp.metaSize - 0.5f));
        lotHistoryView.setTextColor(sp.textMuted);
        UiTheme.applyTypeface(lotHistoryView, sp, false);
        lotHistoryView.setPadding(0, dp(10), 0, 0);
        card.addView(lotHistoryView, new LinearLayout.LayoutParams(-1, -2));

        page.addView(card, new LinearLayout.LayoutParams(-1, -2));
        updateLotsUi();
        sc.addView(page);
        return sc;
    }

    private void resetLotPool(boolean keepCustomLabels) {
        if (!keepCustomLabels || lotAllLabels.size() != lotTotal) {
            lotAllLabels.clear();
            for (int i = 1; i <= lotTotal; i++) {
                lotAllLabels.add("第 " + i + " 号签");
            }
        }
        lotPool.clear();
        lotPool.addAll(lotAllLabels);
        lotHistory.clear();
    }

    private void showEditLotsDialog() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lotAllLabels.size(); i++) {
            if (i > 0) sb.append("\n");
            sb.append(lotAllLabels.get(i));
        }
        final EditText et = new EditText(this);
        et.setText(sb.toString());
        et.setHint("每行一支签，比如：\n大吉\n中吉\n请喝奶茶\n再来一次");
        et.setMinLines(5);
        et.setMaxLines(10);
        et.setTextSize(sp.bodySize - 0.5f);
        UiTheme.applyTypeface(et, sp, false);
        et.setPadding(dp(12), dp(10), dp(12), dp(10));

        UiComponents.dialog(this)
                .setTitle("自定义每支签内容（每行一支）")
                .setView(et)
                .setNegativeButton("取消", null)
                .setPositiveButton("装进签筒", (d, w) -> {
                    String raw = et.getText() == null ? "" : et.getText().toString();
                    String[] lines = raw.split("\\r?\\n");
                    List<String> next = new ArrayList<>();
                    for (String line : lines) {
                        String t = line.trim();
                        if (!t.isEmpty()) next.add(t);
                    }
                    if (next.size() >= 2) {
                        lotAllLabels.clear();
                        lotAllLabels.addAll(next.subList(0, Math.min(20, next.size())));
                        lotTotal = lotAllLabels.size();
                        resetLotPool(true);
                        updateLotsUi();
                    }
                })
                .show();
    }

    private void updateLotsUi() {
        if (lotCountText != null) lotCountText.setText(lotTotal + " 支");
        if (lotStatusView != null) {
            lotStatusView.setText(lotPool.isEmpty()
                    ? "签筒已抽空，点「↺ 重装」再来一轮！"
                    : ("筒内剩余 " + lotPool.size() + " / " + lotTotal + " 支签"));
        }
        if (lotView != null) {
            lotView.setState(lotPool.size(), lotTotal,
                    lotHistory.isEmpty() ? "" : lotHistory.get(lotHistory.size() - 1),
                    lotHistory.isEmpty() ? 0f : 1f, false);
        }
        if (lotHistoryView != null) {
            if (lotHistory.isEmpty()) {
                lotHistoryView.setText("已抽记录：暂无");
            } else {
                StringBuilder sb = new StringBuilder("已抽顺序：");
                for (int i = 0; i < lotHistory.size(); i++) {
                    if (i > 0) sb.append(" → ");
                    sb.append(lotHistory.get(i));
                }
                lotHistoryView.setText(sb.toString());
            }
        }
    }

    private void startDrawLot() {
        if (shakingLots || lotView == null) return;
        if (lotPool.isEmpty()) {
            resetLotPool(true);
        }
        shakingLots = true;
        if (lotStatusView != null) lotStatusView.setText("摇晃签筒中…");

        int pickIdx = rnd.nextInt(lotPool.size());
        final String picked = lotNoReplace ? lotPool.remove(pickIdx) : lotPool.get(pickIdx);

        for (int s = 0; s < 8; s++) {
            final int step = s;
            handler.postDelayed(() -> {
                if (lotView != null) {
                    lotView.setState(lotPool.size() + (lotNoReplace ? 1 : 0), lotTotal,
                            "", 0f, (step % 2 == 0));
                }
            }, s * 65L);
        }
        handler.postDelayed(() -> {
            shakingLots = false;
            lotHistory.add(picked);
            if (lotView != null) lotView.setState(lotPool.size(), lotTotal, picked, 1f, false);
            if (lotStatusView != null) {
                lotStatusView.setText("★ 抽出：「" + picked + "」 · 余 " + lotPool.size() + " 支");
            }
            if (lotHistoryView != null) {
                StringBuilder sb = new StringBuilder("已抽顺序：");
                for (int i = 0; i < lotHistory.size(); i++) {
                    if (i > 0) sb.append(" → ");
                    sb.append(lotHistory.get(i));
                }
                lotHistoryView.setText(sb.toString());
            }
        }, 560L);
    }

    /** 8-bit 像素竹签筒绘制。 */
    private static class LotCylinderView extends View {
        private final Paint p = new Paint();
        private int remain = 6;
        private int total = 6;
        private String drawnLabel = "";
        private float popProgress = 0f;
        private boolean shakeLeft = false;

        LotCylinderView(Context ctx) {
            super(ctx);
            p.setAntiAlias(false);
            Typeface pf = UiTheme.pixelTypeface(ctx);
            if (pf != null) p.setTypeface(pf);
        }

        void setState(int remain, int total, String drawn, float pop, boolean shakeLeft) {
            this.remain = remain;
            this.total = Math.max(1, total);
            this.drawnLabel = drawn == null ? "" : drawn;
            this.popProgress = pop;
            this.shakeLeft = shakeLeft;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            p.setColor(0xFF120F24);
            c.drawRect(0, 0, w, h, p);

            float cx = w / 2f + (shakeLeft ? -10f : (drawnLabel.isEmpty() ? 0f : 0f));
            float cylW = 148f, cylH = 146f;
            float cylTop = h - cylH - 18f;

            // 签筒里露出的竹签棒
            int visibleSticks = Math.min(10, remain);
            for (int i = 0; i < visibleSticks; i++) {
                float sx = cx - 44f + (visibleSticks == 1 ? 44f : i * (88f / (visibleSticks - 1)));
                float sh = 46f + (i % 3) * 10f;
                p.setColor(0xFF0B0A14);
                c.drawRect(sx - 6, cylTop - sh - 2, sx + 6, cylTop + 6, p);
                p.setColor(0xFFF6D365);
                c.drawRect(sx - 4, cylTop - sh, sx + 4, cylTop + 4, p);
                p.setColor(0xFFFF5C7A);
                c.drawRect(sx - 4, cylTop - sh, sx + 4, cylTop - sh + 9, p);
            }

            // 弹出的中签发光竹签卡
            if (popProgress > 0.01f && !drawnLabel.isEmpty()) {
                float cardW = Math.min(w - 40f, 360f);
                float cardH = 64f;
                float cl = w / 2f - cardW / 2f;
                float ct = 16f;
                p.setColor(0xFF0B0A14);
                c.drawRect(cl - 4, ct - 4, cl + cardW + 4, ct + cardH + 4, p);
                p.setColor(0xFFFFD166);
                c.drawRect(cl - 2, ct - 2, cl + cardW + 2, ct + cardH + 2, p);
                p.setColor(0xFF281F4A);
                c.drawRect(cl, ct, cl + cardW, ct + cardH, p);
                p.setColor(0xFFFFF3B0);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(30f);
                c.drawText("✦ " + drawnLabel + " ✦", w / 2f, ct + 43f, p);
                p.setTextAlign(Paint.Align.LEFT);
            }

            // 8-bit 紫金签筒主体
            p.setColor(0xFF0B0A14);
            c.drawRect(cx - cylW / 2f - 4, cylTop - 4, cx + cylW / 2f + 4, cylTop + cylH + 4, p);
            p.setColor(0xFF3B2866);
            c.drawRect(cx - cylW / 2f, cylTop, cx + cylW / 2f, cylTop + cylH, p);
            // 筒口金边 + 筒底金边
            p.setColor(0xFFFFD166);
            c.drawRect(cx - cylW / 2f - 4, cylTop, cx + cylW / 2f + 4, cylTop + 12f, p);
            c.drawRect(cx - cylW / 2f, cylTop + cylH - 12f, cx + cylW / 2f, cylTop + cylH, p);
            // 筒身「签」字菱形贴纸
            p.setColor(0xFFE11D48);
            c.drawRect(cx - 28f, cylTop + 42f, cx + 28f, cylTop + 100f, p);
            p.setColor(0xFFFFD166);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(36f);
            c.drawText("签", cx, cylTop + 84f, p);
            p.setTextAlign(Paint.Align.LEFT);
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
