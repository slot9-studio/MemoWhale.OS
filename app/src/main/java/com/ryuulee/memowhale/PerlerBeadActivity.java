package com.ryuulee.memowhale;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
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

import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * P5 独立工具 · 拼豆图纸生成器（PERLER.PX v2）。
 *
 * <p>基于 CIELAB（D65）人眼感知色距的工艺级拼豆图纸引擎：
 * <ul>
 *   <li>内置 72 色标准拼豆色卡（A01–I08，含完整肤色/动漫发色/灰阶/高饱和色），预计算 Lab 坐标；</li>
 *   <li>支持 3 种采样模式：智能轮廓（保留细线与五官）、平滑均值（适合写真渐变）、像素直取（1:1 像素画）；</li>
 *   <li>感知加权贪心合色（替代粗糙 Top-K 丢色）：优先合并相近色阶、保护眼睛/高光/轮廓点睛色；</li>
 *   <li>内置鲜艳增强、去孤立杂豆（保轮廓去噪）、边缘自动抠底、圆豆/方格预览切换；</li>
 *   <li>支持点击用豆清单高亮同色定位，以及单颗点豆修图 / 橡皮擦 / 撤销；</li>
 *   <li>导出带顶左双标尺坐标、5×5/10×10 粗网格、自动黑白反色色号、2.6mm/5mm 成品尺寸与色卡清单的高清可打印图纸 PNG。</li>
 * </ul>
 */
public class PerlerBeadActivity extends Activity {

    private static final int REQ_PICK_IMAGE = 701;

    private static final int SAMPLE_SMART = 0;
    private static final int SAMPLE_AVG = 1;
    private static final int SAMPLE_NEAREST = 2;

    /** sRGB [0..255] -> 线性光强 [0..1] 预计算查找表，避免内层循环重复 Math.pow。 */
    private static final float[] SRGB_TO_LIN = new float[256];
    static {
        for (int i = 0; i < 256; i++) {
            double c = i / 255.0;
            SRGB_TO_LIN[i] = (float) (c <= 0.04045 ? (c / 12.92) : Math.pow((c + 0.055) / 1.055, 2.4));
        }
    }

    public static final class BeadColor {
        public final String code;
        public final String name;
        public final int argb;
        public final int r, g, b;
        public final float L, a, bb; // CIELAB (D65)
        public final float chroma;

        BeadColor(String code, String name, int argb) {
            this.code = code;
            this.name = name;
            this.argb = argb;
            this.r = Color.red(argb);
            this.g = Color.green(argb);
            this.b = Color.blue(argb);
            float[] lab = new float[3];
            rgbToLab(this.r, this.g, this.b, lab);
            this.L = lab[0];
            this.a = lab[1];
            this.bb = lab[2];
            this.chroma = (float) Math.hypot(this.a, this.bb);
        }
    }

    /** 72 色标准拼豆纯色色卡（A 黑白灰 / B 肤色 / C 红粉 / D 橙黄 / E 棕大地 / F 绿 / G 青蓝 / H 灰蓝靛 / I 紫玫）。 */
    private static final BeadColor[] PALETTE = {
            // A: 黑白灰阶
            new BeadColor("A01", "纯白", 0xFFFAFAFC),
            new BeadColor("A02", "乳白", 0xFFF4EFE4),
            new BeadColor("A03", "浅银灰", 0xFFD4D8E2),
            new BeadColor("A04", "银灰", 0xFFA5AEBE),
            new BeadColor("A05", "中灰", 0xFF767F91),
            new BeadColor("A06", "深灰", 0xFF4B5263),
            new BeadColor("A07", "炭黑", 0xFF282C38),
            new BeadColor("A08", "纯黑", 0xFF121318),

            // B: 肤色与米杏
            new BeadColor("B01", "瓷白肤", 0xFFFFEFE6),
            new BeadColor("B02", "嫩粉肤", 0xFFFFD9CC),
            new BeadColor("B03", "浅桃肤", 0xFFFFC9A9),
            new BeadColor("B04", "暖米肤", 0xFFF5C396),
            new BeadColor("B05", "杏桃肤", 0xFFE8A87C),
            new BeadColor("B06", "蜜茶肤", 0xFFD48E63),
            new BeadColor("B07", "小麦肤", 0xFFB8744B),
            new BeadColor("B08", "焦糖肤", 0xFF965836),

            // C: 红与粉
            new BeadColor("C01", "樱花粉", 0xFFFFCFE0),
            new BeadColor("C02", "草莓粉", 0xFFFF9EBB),
            new BeadColor("C03", "甜心粉", 0xFFFF6699),
            new BeadColor("C04", "玫红", 0xFFD92B75),
            new BeadColor("C05", "珊瑚红", 0xFFFF6B6B),
            new BeadColor("C06", "正红", 0xFFE6323E),
            new BeadColor("C07", "绯红", 0xFFB51B2E),
            new BeadColor("C08", "酒红", 0xFF6E162B),

            // D: 橙与黄
            new BeadColor("D01", "鹅黄", 0xFFFFF5B0),
            new BeadColor("D02", "柠檬黄", 0xFFFFE55C),
            new BeadColor("D03", "蛋黄", 0xFFFFCA28),
            new BeadColor("D04", "金黄", 0xFFF5A623),
            new BeadColor("D05", "浅杏橙", 0xFFFFB56B),
            new BeadColor("D06", "活力橙", 0xFFFF822E),
            new BeadColor("D07", "橘红", 0xFFF44E24),
            new BeadColor("D08", "琥珀金", 0xFFD48926),

            // E: 棕与大地
            new BeadColor("E01", "燕麦米", 0xFFE2D4C0),
            new BeadColor("E02", "奶茶棕", 0xFFC8A986),
            new BeadColor("E03", "焦糖棕", 0xFFB57B4C),
            new BeadColor("E04", "栗子棕", 0xFF8E5434),
            new BeadColor("E05", "咖啡棕", 0xFF6B3E26),
            new BeadColor("E06", "深可可", 0xFF47291C),
            new BeadColor("E07", "暖灰棕", 0xFF8A7A70),
            new BeadColor("E08", "暗棕黑", 0xFF2E1E1A),

            // F: 绿系
            new BeadColor("F01", "嫩芽绿", 0xFFC5ED94),
            new BeadColor("F02", "马卡龙绿", 0xFF9BE6B8),
            new BeadColor("F03", "苹果绿", 0xFF6EC978),
            new BeadColor("F04", "薄荷绿", 0xFF34E0A8),
            new BeadColor("F05", "草绿", 0xFF3DA64C),
            new BeadColor("F06", "翠绿", 0xFF1F8245),
            new BeadColor("F07", "橄榄绿", 0xFF6E7A4B),
            new BeadColor("F08", "墨森绿", 0xFF184A32),

            // G: 青与亮蓝
            new BeadColor("G01", "冰晶青", 0xFFA6F2F4),
            new BeadColor("G02", "霓虹青", 0xFF1CE2F5),
            new BeadColor("G03", "青绿", 0xFF00B4A2),
            new BeadColor("G04", "晴空蓝", 0xFF56B4FF),
            new BeadColor("G05", "矢车菊蓝", 0xFF4C82F7),
            new BeadColor("G06", "钴蓝", 0xFF2457D6),
            new BeadColor("G07", "深海蓝", 0xFF1B3A8A),
            new BeadColor("G08", "午夜蓝", 0xFF141E46),

            // H: 雾蓝与藕粉灰
            new BeadColor("H01", "雾冰蓝", 0xFFC4DCF2),
            new BeadColor("H02", "雾霾蓝", 0xFF7B95B5),
            new BeadColor("H03", "蓝灰", 0xFF4F6482),
            new BeadColor("H04", "靛青", 0xFF28557A),
            new BeadColor("H05", "深青", 0xFF0A6670),
            new BeadColor("H06", "浅藕荷", 0xFFE6C8D6),
            new BeadColor("H07", "丁香粉", 0xFFD98FA2),
            new BeadColor("H08", "烟紫灰", 0xFF7D6B8A),

            // I: 紫与霓虹粉
            new BeadColor("I01", "香芋紫", 0xFFE0CEFF),
            new BeadColor("I02", "薰衣草", 0xFFB892FF),
            new BeadColor("I03", "电光紫", 0xFF8F5BFF),
            new BeadColor("I04", "紫罗兰", 0xFF6B38C2),
            new BeadColor("I05", "葡萄紫", 0xFF552282),
            new BeadColor("I06", "暗夜紫", 0xFF2B164A),
            new BeadColor("I07", "霓虹粉", 0xFFFF4DA6),
            new BeadColor("I08", "梅子紫", 0xFF99337A)
    };

    private static final int[] GRID_PRESETS = { 16, 24, 32, 48, 64, 80 };
    private static final int[] COLOR_LIMITS = { 72, 32, 24, 16, 12, 8 };
    private static final String[] SAMPLE_LABELS = { "智能轮廓", "平滑均值", "像素直取" };

    private SkinPack sp;
    private Bitmap sourceBmp;

    // 算法参数
    private int targetCols = 32;
    private int maxColors = 16;
    private int sampleMode = SAMPLE_SMART;
    private boolean enhanceVivid = true;
    private boolean deSpeckle = true;
    private boolean removeBg = false;

    // 视图与交互状态
    private boolean showGrid = true;
    private boolean showCodes = false;
    /**
     * 豆形：false = 方豆（默认），true = 圆豆孔。
     * ★ 2026-12-02 指挥官反馈：默认开圆豆孔一进去满屏圆点"像克苏鲁"，改成默认方豆。
     */
    private boolean roundBeadStyle = false;
    private boolean editMode = false;
    private int activeBrushIdx = -1;      // >=0 色卡索引，-1 橡皮擦/空豆
    private int highlightPaletteIdx = -1; // >=0 预览高亮同色豆，-1 不高亮

    // 图纸数据
    private int gridW, gridH;
    private int[] autoGrid; // 自动生成的基准图纸，用于“重置修图”
    private int[] beadGrid; // 当前显示/编辑中的图纸，-1 = 空豆/透明
    private final List<BeadStat> stats = new ArrayList<>();
    private final Deque<EditStep> undoStack = new ArrayDeque<>();
    private static final int MAX_UNDO = 80;

    // UI 控件引用
    private PerlerPreviewView previewView;
    private TextView metaTv;
    private TextView editStatusTv;
    private LinearLayout bomList;
    private final List<Button> sizeBtns = new ArrayList<>();
    private final List<Button> limitBtns = new ArrayList<>();
    private final List<Button> sampleBtns = new ArrayList<>();
    private Button enhanceBtn, despeckleBtn, removeBgBtn;
    private Button gridToggleBtn, codeToggleBtn, styleToggleBtn;
    private Button editModeBtn, eraserBtn, undoBtn, resetEditBtn;

    private static final class BeadStat {
        final int paletteIdx;
        final int count;
        BeadStat(int paletteIdx, int count) {
            this.paletteIdx = paletteIdx;
            this.count = count;
        }
    }

    private static final class EditStep {
        final int cellIndex;
        final int oldPaletteIdx;
        EditStep(int cellIndex, int oldPaletteIdx) {
            this.cellIndex = cellIndex;
            this.oldPaletteIdx = oldPaletteIdx;
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);
        buildUi();
        // 默认加载 24x24 异色瞳星空猫若依示例，开箱即看真实拼豆质感
        sourceBmp = createSampleBitmap();
        targetCols = 24;
        sampleMode = SAMPLE_NEAREST;
        syncOptionButtons();
        recomputeBeads();
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));
        if (sp.ambientGlow && sp.ambientGlowAlpha > 0) {
            root.addView(new PixelArt.AmbientNeonGlowView(this, sp), new FrameLayout.LayoutParams(-1, -1));
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // 顶栏
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(12), dp(12), dp(12), dp(12));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        Button back = new Button(this);
        back.setText("‹ 返回");
        back.setTextSize(sp.monoSize);
        UiComponents.styleBarButton(back, this, sp, sp.borderStrong(), sp.text);
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(dp(72), dp(36)));

        TextView title = new TextView(this);
        title.setText("拼豆图纸");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 1);
        title.setPadding(dp(10), 0, dp(8), 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        Button pickBtn = new Button(this);
        pickBtn.setText("导入图片");
        pickBtn.setTextSize(Math.max(11f, sp.metaSize + 0.5f));
        UiComponents.stylePrimaryButton(pickBtn, this, sp);
        pickBtn.setPadding(dp(10), 0, dp(10), 0);
        pickBtn.setOnClickListener(v -> openImagePicker());
        bar.addView(pickBtn, new LinearLayout.LayoutParams(-2, dp(36)));

        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12), dp(10), dp(12), dp(26));

        // 1) 拼豆预览画板
        FrameLayout previewBox = new FrameLayout(this);
        previewBox.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.accentAlt, sp.accentAlt));
        previewBox.setPadding(dp(8), dp(8), dp(8), dp(8));
        previewView = new PerlerPreviewView(this);
        int pvH = Math.min(dp(350), Math.round(getResources().getDisplayMetrics().heightPixels * 0.42f));
        previewBox.addView(previewView, new FrameLayout.LayoutParams(-1, pvH));
        body.addView(previewBox, new LinearLayout.LayoutParams(-1, -2));

        metaTv = new TextView(this);
        metaTv.setTextSize(Math.max(10.5f, sp.metaSize));
        UiTheme.applyTypeface(metaTv, sp, true);
        metaTv.setTextColor(sp.accentAlt);
        metaTv.setPadding(dp(4), dp(8), dp(4), dp(4));
        body.addView(metaTv);

        // 1.5) 单颗精修快捷栏
        LinearLayout editBar = new LinearLayout(this);
        editBar.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams eblp = new LinearLayout.LayoutParams(-1, -2);
        eblp.setMargins(0, dp(4), 0, dp(4));

        editModeBtn = new Button(this);
        editModeBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        editModeBtn.setPadding(0, 0, 0, 0);
        editModeBtn.setOnClickListener(v -> {
            editMode = !editMode;
            if (editMode && activeBrushIdx < 0 && !stats.isEmpty()) {
                activeBrushIdx = stats.get(0).paletteIdx;
            }
            syncOptionButtons();
            refreshEditStatus();
            previewView.invalidate();
        });
        editBar.addView(editModeBtn, makeRowLp(1.25f, 0));

        eraserBtn = new Button(this);
        eraserBtn.setText("空豆橡皮");
        eraserBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        eraserBtn.setPadding(0, 0, 0, 0);
        eraserBtn.setOnClickListener(v -> {
            editMode = true;
            activeBrushIdx = -1;
            highlightPaletteIdx = -1;
            syncOptionButtons();
            refreshEditStatus();
            rebuildBomViews();
            previewView.invalidate();
        });
        editBar.addView(eraserBtn, makeRowLp(1f, dp(5)));

        undoBtn = new Button(this);
        undoBtn.setText("↩ 撤销");
        undoBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        undoBtn.setPadding(0, 0, 0, 0);
        undoBtn.setOnClickListener(v -> undoLastEdit());
        editBar.addView(undoBtn, makeRowLp(0.85f, dp(5)));

        resetEditBtn = new Button(this);
        resetEditBtn.setText("重置修图");
        resetEditBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        resetEditBtn.setPadding(0, 0, 0, 0);
        resetEditBtn.setOnClickListener(v -> resetManualEdits());
        editBar.addView(resetEditBtn, makeRowLp(0.95f, dp(5)));

        body.addView(editBar, eblp);

        editStatusTv = new TextView(this);
        editStatusTv.setTextSize(Math.max(10f, sp.metaSize - 0.5f));
        UiTheme.applyTypeface(editStatusTv, sp, false);
        editStatusTv.setTextColor(sp.textMuted);
        editStatusTv.setPadding(dp(4), dp(2), dp(4), dp(8));
        body.addView(editStatusTv);

        // 2) 参数控制台
        LinearLayout ctrlCard = new LinearLayout(this);
        ctrlCard.setOrientation(LinearLayout.VERTICAL);
        ctrlCard.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.borderStrong(), sp.accent));
        ctrlCard.setPadding(dp(12), dp(10), dp(12), dp(12));

        // 2.1 分辨率
        ctrlCard.addView(UiComponents.sectionHeader(this, sp, "拼豆宽度（格数）", "自动锁定原图比例", sp.accentAlt));
        LinearLayout sizeRow = new LinearLayout(this);
        sizeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(-1, -2);
        srlp.setMargins(0, dp(7), 0, dp(10));
        sizeBtns.clear();
        for (int i = 0; i < GRID_PRESETS.length; i++) {
            final int sz = GRID_PRESETS[i];
            Button b = new Button(this);
            b.setText(sz + "");
            b.setTextSize(Math.max(10.5f, sp.metaSize));
            b.setPadding(0, 0, 0, 0);
            b.setOnClickListener(v -> {
                targetCols = sz;
                syncOptionButtons();
                recomputeBeads();
            });
            sizeBtns.add(b);
            sizeRow.addView(b, makeRowLp(1f, i > 0 ? dp(4) : 0));
        }
        ctrlCard.addView(sizeRow, srlp);

        // 2.2 最大用色数
        ctrlCard.addView(UiComponents.sectionHeader(this, sp, "最大用色数（Lab 感知合色）", "自动保眼保轮廓", sp.accentPink));
        LinearLayout limitRow = new LinearLayout(this);
        limitRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lrlp = new LinearLayout.LayoutParams(-1, -2);
        lrlp.setMargins(0, dp(7), 0, dp(10));
        limitBtns.clear();
        for (int i = 0; i < COLOR_LIMITS.length; i++) {
            final int lim = COLOR_LIMITS[i];
            Button b = new Button(this);
            b.setText(lim == 72 ? "72色" : (lim + "色"));
            b.setTextSize(Math.max(10f, sp.metaSize - 0.5f));
            b.setPadding(0, 0, 0, 0);
            b.setOnClickListener(v -> {
                maxColors = lim;
                syncOptionButtons();
                recomputeBeads();
            });
            limitBtns.add(b);
            limitRow.addView(b, makeRowLp(1f, i > 0 ? dp(4) : 0));
        }
        ctrlCard.addView(limitRow, lrlp);

        // 2.3 采样模式
        ctrlCard.addView(UiComponents.sectionHeader(this, sp, "采样引擎与画面净化", "立绘推智能轮廓", sp.ok));
        LinearLayout sampleRow = new LinearLayout(this);
        sampleRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams smrlp = new LinearLayout.LayoutParams(-1, -2);
        smrlp.setMargins(0, dp(7), 0, dp(6));
        sampleBtns.clear();
        for (int i = 0; i < SAMPLE_LABELS.length; i++) {
            final int m = i;
            Button b = new Button(this);
            b.setText(SAMPLE_LABELS[i]);
            b.setTextSize(Math.max(10.5f, sp.metaSize));
            b.setPadding(0, 0, 0, 0);
            b.setOnClickListener(v -> {
                sampleMode = m;
                syncOptionButtons();
                recomputeBeads();
            });
            sampleBtns.add(b);
            sampleRow.addView(b, makeRowLp(1f, i > 0 ? dp(5) : 0));
        }
        ctrlCard.addView(sampleRow, smrlp);

        // 2.4 算法开关行：鲜艳增强 / 去杂豆 / 自动抠底
        LinearLayout procRow = new LinearLayout(this);
        procRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(-1, -2);
        prlp.setMargins(0, 0, 0, dp(10));

        enhanceBtn = new Button(this);
        enhanceBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        enhanceBtn.setPadding(0, 0, 0, 0);
        enhanceBtn.setOnClickListener(v -> {
            enhanceVivid = !enhanceVivid;
            syncOptionButtons();
            recomputeBeads();
        });
        procRow.addView(enhanceBtn, makeRowLp(1f, 0));

        despeckleBtn = new Button(this);
        despeckleBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        despeckleBtn.setPadding(0, 0, 0, 0);
        despeckleBtn.setOnClickListener(v -> {
            deSpeckle = !deSpeckle;
            syncOptionButtons();
            recomputeBeads();
        });
        procRow.addView(despeckleBtn, makeRowLp(1f, dp(5)));

        removeBgBtn = new Button(this);
        removeBgBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        removeBgBtn.setPadding(0, 0, 0, 0);
        removeBgBtn.setOnClickListener(v -> {
            removeBg = !removeBg;
            syncOptionButtons();
            recomputeBeads();
        });
        procRow.addView(removeBgBtn, makeRowLp(1f, dp(5)));

        ctrlCard.addView(procRow, prlp);

        // 2.5 显示与导出行
        LinearLayout toggleRow = new LinearLayout(this);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);

        gridToggleBtn = new Button(this);
        gridToggleBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        gridToggleBtn.setPadding(0, 0, 0, 0);
        gridToggleBtn.setOnClickListener(v -> {
            showGrid = !showGrid;
            syncOptionButtons();
            previewView.invalidate();
        });
        toggleRow.addView(gridToggleBtn, makeRowLp(0.95f, 0));

        codeToggleBtn = new Button(this);
        codeToggleBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        codeToggleBtn.setPadding(0, 0, 0, 0);
        codeToggleBtn.setOnClickListener(v -> {
            showCodes = !showCodes;
            syncOptionButtons();
            previewView.invalidate();
        });
        toggleRow.addView(codeToggleBtn, makeRowLp(0.95f, dp(5)));

        styleToggleBtn = new Button(this);
        styleToggleBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        styleToggleBtn.setPadding(0, 0, 0, 0);
        styleToggleBtn.setOnClickListener(v -> {
            roundBeadStyle = !roundBeadStyle;
            syncOptionButtons();
            rebuildBomViews();
            previewView.invalidate();
        });
        toggleRow.addView(styleToggleBtn, makeRowLp(0.95f, dp(5)));

        Button exportBtn = new Button(this);
        exportBtn.setText("导出高清图纸");
        exportBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        exportBtn.setPadding(0, 0, 0, 0);
        UiComponents.styleMintButton(exportBtn, this, sp);
        exportBtn.setOnClickListener(v -> exportBlueprintToGallery());
        toggleRow.addView(exportBtn, makeRowLp(1.25f, dp(5)));

        ctrlCard.addView(toggleRow);
        body.addView(ctrlCard, new LinearLayout.LayoutParams(-1, -2));

        // 3) 用豆色号统计清单（可点选高亮 / 选画笔）
        LinearLayout bomCard = new LinearLayout(this);
        bomCard.setOrientation(LinearLayout.VERTICAL);
        bomCard.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.borderStrong(), sp.ok));
        bomCard.setPadding(dp(12), dp(10), dp(12), dp(12));
        LinearLayout.LayoutParams bclp = new LinearLayout.LayoutParams(-1, -2);
        bclp.setMargins(0, dp(10), 0, 0);
        bomCard.addView(UiComponents.sectionHeader(this, sp, "用豆清单（点色块可定位 / 当画笔）", "72色标准码", sp.ok));

        bomList = new LinearLayout(this);
        bomList.setOrientation(LinearLayout.VERTICAL);
        bomList.setPadding(0, dp(8), 0, 0);
        bomCard.addView(bomList);
        body.addView(bomCard, bclp);

        sv.addView(body, new ViewGroup.LayoutParams(-1, -2));
        col.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        syncOptionButtons();
        refreshEditStatus();
        PixelTransition.playIfNeeded(this);
    }

    private LinearLayout.LayoutParams makeRowLp(float weight, int leftMarginPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(34), weight);
        if (leftMarginPx > 0) lp.setMargins(leftMarginPx, 0, 0, 0);
        return lp;
    }

    private void syncOptionButtons() {
        for (int i = 0; i < GRID_PRESETS.length; i++) {
            if (GRID_PRESETS[i] == targetCols) UiComponents.styleCyanButton(sizeBtns.get(i), this, sp);
            else UiComponents.styleNeutralButton(sizeBtns.get(i), this, sp);
        }
        for (int i = 0; i < COLOR_LIMITS.length; i++) {
            if (COLOR_LIMITS[i] == maxColors) UiComponents.stylePrimaryButton(limitBtns.get(i), this, sp);
            else UiComponents.styleNeutralButton(limitBtns.get(i), this, sp);
        }
        for (int i = 0; i < SAMPLE_LABELS.length; i++) {
            if (i == sampleMode) UiComponents.styleMintButton(sampleBtns.get(i), this, sp);
            else UiComponents.styleNeutralButton(sampleBtns.get(i), this, sp);
        }

        enhanceBtn.setText(enhanceVivid ? "鲜艳 ON" : "鲜艳 OFF");
        if (enhanceVivid) UiComponents.styleAmberButton(enhanceBtn, this, sp);
        else UiComponents.styleNeutralButton(enhanceBtn, this, sp);

        despeckleBtn.setText(deSpeckle ? "去杂豆 ON" : "去杂豆 OFF");
        if (deSpeckle) UiComponents.styleCyanButton(despeckleBtn, this, sp);
        else UiComponents.styleNeutralButton(despeckleBtn, this, sp);

        removeBgBtn.setText(removeBg ? "自动抠底 ON" : "自动抠底 OFF");
        if (removeBg) UiComponents.stylePrimaryButton(removeBgBtn, this, sp);
        else UiComponents.styleNeutralButton(removeBgBtn, this, sp);

        gridToggleBtn.setText(showGrid ? "网格 ON" : "网格 OFF");
        if (showGrid) UiComponents.styleCyanButton(gridToggleBtn, this, sp);
        else UiComponents.styleNeutralButton(gridToggleBtn, this, sp);

        codeToggleBtn.setText(showCodes ? "色号 ON" : "色号 OFF");
        if (showCodes) UiComponents.styleAmberButton(codeToggleBtn, this, sp);
        else UiComponents.styleNeutralButton(codeToggleBtn, this, sp);

        styleToggleBtn.setText(roundBeadStyle ? "圆豆孔" : "方豆");
        if (roundBeadStyle) UiComponents.stylePrimaryButton(styleToggleBtn, this, sp);
        else UiComponents.styleNeutralButton(styleToggleBtn, this, sp);

        editModeBtn.setText(editMode ? "✏ 点豆修图 ON" : "👁 预览模式");
        if (editMode) UiComponents.styleAmberButton(editModeBtn, this, sp);
        else UiComponents.styleNeutralButton(editModeBtn, this, sp);

        if (editMode && activeBrushIdx < 0) UiComponents.stylePrimaryButton(eraserBtn, this, sp);
        else UiComponents.styleNeutralButton(eraserBtn, this, sp);

        UiComponents.styleNeutralButton(undoBtn, this, sp);
        UiComponents.styleNeutralButton(resetEditBtn, this, sp);
    }

    private void refreshEditStatus() {
        if (editMode) {
            if (activeBrushIdx >= 0 && activeBrushIdx < PALETTE.length) {
                BeadColor bc = PALETTE[activeBrushIdx];
                editStatusTv.setText("修图中：点击/滑动图纸填入 [" + bc.code + " " + bc.name + "]（下方点清单可换色）");
                editStatusTv.setTextColor(sp.warn);
            } else {
                editStatusTv.setText("修图中：当前为 [空豆橡皮]，点击/滑动图纸擦除杂豆");
                editStatusTv.setTextColor(sp.accentPink);
            }
        } else if (highlightPaletteIdx >= 0 && highlightPaletteIdx < PALETTE.length) {
            BeadColor bc = PALETTE[highlightPaletteIdx];
            editStatusTv.setText("定位高亮中：仅凸显 [" + bc.code + " " + bc.name + "]（再点一次取消高亮）");
            editStatusTv.setTextColor(sp.ok);
        } else {
            editStatusTv.setText("提示：点下方色卡可单独高亮该色方便拼豆；开启「点豆修图」可逐颗精修");
            editStatusTv.setTextColor(sp.textMuted);
        }
    }

    private void openImagePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try {
            startActivityForResult(intent, REQ_PICK_IMAGE);
        } catch (Throwable t) {
            Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
            fallback.setType("image/*");
            startActivityForResult(fallback, REQ_PICK_IMAGE);
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PICK_IMAGE && res == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                Bitmap decoded = decodeScaledUri(uri, 1024);
                if (decoded != null) {
                    if (sourceBmp != null && !sourceBmp.isRecycled()) {
                        sourceBmp.recycle();
                    }
                    sourceBmp = decoded;
                    // 导入照片/插画时默认切回智能轮廓 + 32格（如果当前是默认小示例状态）
                    if (sampleMode == SAMPLE_NEAREST && decoded.getWidth() > 96 && decoded.getHeight() > 96) {
                        sampleMode = SAMPLE_SMART;
                        if (targetCols < 32) targetCols = 32;
                        syncOptionButtons();
                    }
                    recomputeBeads();
                    Toast.makeText(this, "已按 CIELAB 感知引擎生成拼豆图纸", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "读取图片失败", Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable t) {
                Toast.makeText(this, "导入失败：" + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }
    }

    /** 读取相册图片并自动修正 EXIF 方向，支持最大 1024px 清晰采样。 */
    private Bitmap decodeScaledUri(Uri uri, int maxSide) throws Exception {
        int exifOrientation = ExifInterface.ORIENTATION_NORMAL;
        try (InputStream exifIn = getContentResolver().openInputStream(uri)) {
            if (exifIn != null) {
                ExifInterface exif = new ExifInterface(exifIn);
                exifOrientation = exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            }
        } catch (Throwable ignored) {
            // 非 JPEG 或无 EXIF 时直接按正常方向处理
        }

        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(is, null, bounds);
        }
        int w = bounds.outWidth, h = bounds.outHeight;
        if (w <= 0 || h <= 0) return null;

        int sample = 1;
        while (w / sample > maxSide * 2 || h / sample > maxSide * 2) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap raw;
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            raw = BitmapFactory.decodeStream(is, null, opts);
        }
        if (raw == null) return null;

        Matrix m = buildExifMatrix(exifOrientation);
        float scale = Math.min(1f, (float) maxSide / Math.max(raw.getWidth(), raw.getHeight()));
        if (m.isIdentity() && scale >= 0.999f) {
            return raw;
        }
        if (scale < 0.999f) {
            m.postScale(scale, scale);
        }
        Bitmap transformed = Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), m, true);
        if (transformed != raw) {
            raw.recycle();
        }
        return transformed;
    }

    private static Matrix buildExifMatrix(int orientation) {
        Matrix m = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90:
                m.postRotate(90f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                m.postRotate(180f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                m.postRotate(270f);
                break;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                m.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                m.postScale(1f, -1f);
                break;
            case ExifInterface.ORIENTATION_TRANSPOSE:
                m.postRotate(90f);
                m.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_TRANSVERSE:
                m.postRotate(270f);
                m.postScale(-1f, 1f);
                break;
            default:
                break;
        }
        return m;
    }

    /**
     * 核心拼豆图纸引擎：
     * 1) 智能轮廓 / 平滑均值 / 像素直取采样 + 可选鲜艳增强
     * 2) CIELAB (D65) 感知量化至 72 色标准色卡
     * 3) 可选边缘泛洪自动抠底
     * 4) 感知加权贪心合色（保留眼睛/高光/深色轮廓）
     * 5) 可选保轮廓去孤立杂豆（2 轮形态学净化）
     */
    private void recomputeBeads() {
        if (sourceBmp == null || sourceBmp.isRecycled()) return;
        int sw = sourceBmp.getWidth();
        int sh = sourceBmp.getHeight();
        if (sw <= 0 || sh <= 0) return;

        gridW = targetCols;
        gridH = Math.max(8, Math.min(96, Math.round((float) targetCols * sh / sw)));
        int totalCells = gridW * gridH;

        int[] srcPixels = new int[sw * sh];
        sourceBmp.getPixels(srcPixels, 0, sw, 0, 0, sw, sh);

        int[] grid = new int[totalCells];
        Arrays.fill(grid, -1);

        // 记录每个格子的真实 Lab（供自动抠底与精准匹配使用）
        float[] cellL = new float[totalCells];
        float[] cellA = new float[totalCells];
        float[] cellB = new float[totalCells];
        boolean[] valid = new boolean[totalCells];
        float[] tmpLab = new float[3];

        for (int gy = 0; gy < gridH; gy++) {
            int y0 = gy * sh / gridH;
            int y1 = Math.max(y0 + 1, (gy + 1) * sh / gridH);
            if (y1 > sh) y1 = sh;
            int cy = Math.min(sh - 1, (y0 + y1) / 2);

            for (int gx = 0; gx < gridW; gx++) {
                int x0 = gx * sw / gridW;
                int x1 = Math.max(x0 + 1, (gx + 1) * sw / gridW);
                if (x1 > sw) x1 = sw;
                int cx = Math.min(sw - 1, (x0 + x1) / 2);

                int idx = gy * gridW + gx;
                int sampledRgb = sampleCell(srcPixels, sw, x0, y0, x1, y1, cx, cy);
                if (sampledRgb == 0) {
                    grid[idx] = -1;
                    continue;
                }

                int r = Color.red(sampledRgb);
                int g = Color.green(sampledRgb);
                int b = Color.blue(sampledRgb);
                if (enhanceVivid && sampleMode != SAMPLE_NEAREST) {
                    int enhanced = applyVividEnhance(r, g, b);
                    r = Color.red(enhanced);
                    g = Color.green(enhanced);
                    b = Color.blue(enhanced);
                }

                rgbToLab(r, g, b, tmpLab);
                cellL[idx] = tmpLab[0];
                cellA[idx] = tmpLab[1];
                cellB[idx] = tmpLab[2];
                valid[idx] = true;
                grid[idx] = nearestPaletteLab(tmpLab[0], tmpLab[1], tmpLab[2], null);
            }
        }

        // 可选：边缘泛洪自动抠底（把四边连通的纯色/浅色背景设为透明空豆）
        if (removeBg) {
            removeBorderBackground(grid, valid, cellL, cellA, cellB, gridW, gridH);
        }

        // 可选：先轻度去孤立杂豆（在合色前消除 1 颗级边缘噪点，避免杂色挤占用色名额）
        if (deSpeckle) {
            despeckleGrid(grid, gridW, gridH, 24f);
        }

        // 感知加权贪心合色：将用色数优雅收敛至 maxColors
        if (maxColors < PALETTE.length) {
            reduceColorsPerceptual(grid, maxColors);
        }

        // 合色后再跑一轮精细去杂豆，保证拼豆成品干净利落
        if (deSpeckle) {
            despeckleGrid(grid, gridW, gridH, 28f);
        }

        autoGrid = grid.clone();
        beadGrid = grid;
        undoStack.clear();
        highlightPaletteIdx = -1;

        recalculateStatsAndUi();
    }

    /** 对单个拼豆格进行采样，返回 0 表示透明空豆，否则返回不透明 RGB。 */
    private int sampleCell(int[] px, int sw, int x0, int y0, int x1, int y1, int cx, int cy) {
        if (sampleMode == SAMPLE_NEAREST) {
            int p = px[cy * sw + cx];
            return Color.alpha(p) < 128 ? 0 : (p | 0xFF000000);
        }

        int total = (x1 - x0) * (y1 - y0);
        int opaqueCount = 0;
        long sr = 0, sg = 0, sb = 0;
        long sumLum = 0;

        for (int y = y0; y < y1; y++) {
            int row = y * sw;
            for (int x = x0; x < x1; x++) {
                int p = px[row + x];
                if (Color.alpha(p) >= 128) {
                    int r = Color.red(p), g = Color.green(p), b = Color.blue(p);
                    sr += r;
                    sg += g;
                    sb += b;
                    sumLum += (r * 299 + g * 587 + b * 114) / 1000;
                    opaqueCount++;
                }
            }
        }
        if (opaqueCount * 10 < total * 4 || opaqueCount == 0) {
            return 0;
        }

        int meanR = (int) (sr / opaqueCount);
        int meanG = (int) (sg / opaqueCount);
        int meanB = (int) (sb / opaqueCount);
        if (sampleMode == SAMPLE_AVG || opaqueCount <= 2) {
            return Color.rgb(meanR, meanG, meanB);
        }

        // SAMPLE_SMART：检测深色描边与清晰主色，避免细线被均值冲成灰泥
        int meanLum = (int) (sumLum / opaqueCount);
        long darkR = 0, darkG = 0, darkB = 0, darkLumSum = 0;
        int darkCnt = 0;

        long bodyR = 0, bodyG = 0, bodyB = 0;
        int bodyW = 0;

        float midX = (x0 + x1 - 1) * 0.5f;
        float midY = (y0 + y1 - 1) * 0.5f;
        float halfSpan = Math.max(1f, Math.max(x1 - x0, y1 - y0) * 0.5f);

        for (int y = y0; y < y1; y++) {
            int row = y * sw;
            for (int x = x0; x < x1; x++) {
                int p = px[row + x];
                if (Color.alpha(p) < 128) continue;
                int r = Color.red(p), g = Color.green(p), b = Color.blue(p);
                int lum = (r * 299 + g * 587 + b * 114) / 1000;

                // 深色轮廓像素检测
                if (lum < meanLum - 48 && lum < 110) {
                    darkR += r;
                    darkG += g;
                    darkB += b;
                    darkLumSum += lum;
                    darkCnt++;
                }

                // 中心加权 + 抗锯齿离群抑制
                int dr = r - meanR, dg = g - meanG, db = b - meanB;
                int distSq = dr * dr + dg * dg + db * db;
                int w = (distSq < 6400) ? 3 : 1; // 贴近主体的像素权重更高
                float dCenter = Math.max(Math.abs(x - midX), Math.abs(y - midY)) / halfSpan;
                if (dCenter < 0.55f) w += 2;
                bodyR += (long) r * w;
                bodyG += (long) g * w;
                bodyB += (long) b * w;
                bodyW += w;
            }
        }

        // 若格内存在占比 ≥22% 且亮度明显低于主体的深色轮廓线，直接保线！
        if (darkCnt > 0 && darkCnt * 100 >= opaqueCount * 22) {
            int darkLum = (int) (darkLumSum / darkCnt);
            if (meanLum - darkLum >= 58) {
                return Color.rgb((int) (darkR / darkCnt), (int) (darkG / darkCnt), (int) (darkB / darkCnt));
            }
        }

        if (bodyW > 0) {
            return Color.rgb((int) (bodyR / bodyW), (int) (bodyG / bodyW), (int) (bodyB / bodyW));
        }
        return Color.rgb(meanR, meanG, meanB);
    }

    /** 轻度对比度与饱和度增强，让成品拼豆色彩更通透不发灰。 */
    private static int applyVividEnhance(int r, int g, int b) {
        // 1) 轻度对比度 1.07x
        float fr = clamp255((r - 128f) * 1.07f + 128f);
        float fg = clamp255((g - 128f) * 1.07f + 128f);
        float fb = clamp255((b - 128f) * 1.07f + 128f);
        // 2) 饱和度 1.14x（绕亮度轴拉伸，中性灰基本不受影响）
        float lum = fr * 0.299f + fg * 0.587f + fb * 0.114f;
        float sat = 1.14f;
        int nr = Math.round(clamp255(lum + (fr - lum) * sat));
        int ng = Math.round(clamp255(lum + (fg - lum) * sat));
        int nb = Math.round(clamp255(lum + (fb - lum) * sat));
        return Color.rgb(nr, ng, nb);
    }

    private static float clamp255(float v) {
        return v < 0f ? 0f : (v > 255f ? 255f : v);
    }

    /** 边缘泛洪自动抠底：以画布四边多数色为背景种子，在 Lab ΔE <= 16 内泛洪移除背景。 */
    private static void removeBorderBackground(int[] grid, boolean[] valid,
                                               float[] cellL, float[] cellA, float[] cellB,
                                               int w, int h) {
        Map<Integer, Integer> borderFreq = new HashMap<>();
        for (int x = 0; x < w; x++) {
            countBorderCell(grid[x], borderFreq);
            countBorderCell(grid[(h - 1) * w + x], borderFreq);
        }
        for (int y = 1; y < h - 1; y++) {
            countBorderCell(grid[y * w], borderFreq);
            countBorderCell(grid[y * w + (w - 1)], borderFreq);
        }
        if (borderFreq.isEmpty()) return;

        int seedPalette = -1, bestFreq = 0;
        for (Map.Entry<Integer, Integer> e : borderFreq.entrySet()) {
            if (e.getValue() > bestFreq) {
                bestFreq = e.getValue();
                seedPalette = e.getKey();
            }
        }
        if (seedPalette < 0) return;

        // 计算边缘种子格的平均 Lab
        float sumL = 0, sumA = 0, sumB = 0;
        int cnt = 0;
        boolean[] visited = new boolean[w * h];
        ArrayDeque<Integer> q = new ArrayDeque<>();

        for (int x = 0; x < w; x++) {
            int top = x;
            int bot = (h - 1) * w + x;
            if (grid[top] == seedPalette) {
                sumL += cellL[top]; sumA += cellA[top]; sumB += cellB[top]; cnt++;
            }
            if (grid[bot] == seedPalette) {
                sumL += cellL[bot]; sumA += cellA[bot]; sumB += cellB[bot]; cnt++;
            }
        }
        for (int y = 1; y < h - 1; y++) {
            int l = y * w;
            int r = y * w + (w - 1);
            if (grid[l] == seedPalette) {
                sumL += cellL[l]; sumA += cellA[l]; sumB += cellB[l]; cnt++;
            }
            if (grid[r] == seedPalette) {
                sumL += cellL[r]; sumA += cellA[r]; sumB += cellB[r]; cnt++;
            }
        }
        if (cnt == 0) return;
        float bgL = sumL / cnt, bgA = sumA / cnt, bgB = sumB / cnt;
        float threshSq = 16.5f * 16.5f;

        // 从四边所有接近背景的格子发起 BFS
        for (int x = 0; x < w; x++) {
            tryEnqueueBg(x, grid, valid, cellL, cellA, cellB, bgL, bgA, bgB, threshSq, visited, q);
            tryEnqueueBg((h - 1) * w + x, grid, valid, cellL, cellA, cellB, bgL, bgA, bgB, threshSq, visited, q);
        }
        for (int y = 1; y < h - 1; y++) {
            tryEnqueueBg(y * w, grid, valid, cellL, cellA, cellB, bgL, bgA, bgB, threshSq, visited, q);
            tryEnqueueBg(y * w + (w - 1), grid, valid, cellL, cellA, cellB, bgL, bgA, bgB, threshSq, visited, q);
        }

        int removed = 0;
        int maxRemove = (w * h * 85) / 100; // 安全阀：防止纯色图被抠空
        int[] dx = { -1, 1, 0, 0 };
        int[] dy = { 0, 0, -1, 1 };

        while (!q.isEmpty() && removed < maxRemove) {
            int cur = q.poll();
            grid[cur] = -1;
            removed++;
            int cx = cur % w, cy = cur / w;
            for (int d = 0; d < 4; d++) {
                int nx = cx + dx[d], ny = cy + dy[d];
                if (nx < 0 || nx >= w || ny < 0 || ny >= h) continue;
                int ni = ny * w + nx;
                if (visited[ni] || !valid[ni] || grid[ni] < 0) continue;
                float dSq = labDistSq(cellL[ni], cellA[ni], cellB[ni], bgL, bgA, bgB);
                if (dSq <= threshSq) {
                    visited[ni] = true;
                    q.add(ni);
                }
            }
        }
    }

    private static void countBorderCell(int pIdx, Map<Integer, Integer> map) {
        if (pIdx >= 0) map.put(pIdx, map.getOrDefault(pIdx, 0) + 1);
    }

    private static void tryEnqueueBg(int idx, int[] grid, boolean[] valid,
                                     float[] cellL, float[] cellA, float[] cellB,
                                     float bgL, float bgA, float bgB, float threshSq,
                                     boolean[] visited, ArrayDeque<Integer> q) {
        if (visited[idx] || !valid[idx] || grid[idx] < 0) return;
        if (labDistSq(cellL[idx], cellA[idx], cellB[idx], bgL, bgA, bgB) <= threshSq) {
            visited[idx] = true;
            q.add(idx);
        }
    }

    /**
     * 感知加权贪心合色：
     * 每次迭代将“视觉损失最小”的一组色合并入最相近的现存色，
     * 同时对高对比度暗轮廓、高光及高饱和点睛色提供保护系数，绝不盲目丢掉眼睛和关键细节。
     */
    private static void reduceColorsPerceptual(int[] grid, int limit) {
        int nPal = PALETTE.length;
        int[] counts = new int[nPal];
        int activeCount = 0;
        for (int p : grid) {
            if (p >= 0) {
                if (counts[p] == 0) activeCount++;
                counts[p]++;
            }
        }
        if (activeCount <= limit) return;

        int[] remap = new int[nPal];
        for (int i = 0; i < nPal; i++) remap[i] = i;

        // 预计算每对色卡间的感知色距平方
        float[][] pairDistSq = new float[nPal][nPal];
        for (int i = 0; i < nPal; i++) {
            BeadColor a = PALETTE[i];
            for (int j = i + 1; j < nPal; j++) {
                BeadColor b = PALETTE[j];
                float d = labDistSq(a.L, a.a, a.bb, b.L, b.a, b.bb);
                pairDistSq[i][j] = d;
                pairDistSq[j][i] = d;
            }
        }

        while (activeCount > limit) {
            int bestSrc = -1;
            int bestDst = -1;
            float bestCost = Float.MAX_VALUE;

            for (int i = 0; i < nPal; i++) {
                if (counts[i] <= 0) continue;
                // 找到当前所有现存色中与 i 最接近的替代色 j
                int nearJ = -1;
                float minD = Float.MAX_VALUE;
                for (int j = 0; j < nPal; j++) {
                    if (j == i || counts[j] <= 0) continue;
                    float d = pairDistSq[i][j];
                    if (d < minD) {
                        minD = d;
                        nearJ = j;
                    }
                }
                if (nearJ < 0) continue;

                // 点睛保护：极暗轮廓/纯白高光/鲜明高饱和色若与最近替代色差异较大，提高合并代价
                BeadColor bc = PALETTE[i];
                float salience = 1.0f;
                if (bc.L < 22f || bc.L > 93f) salience = 1.85f;
                else if (bc.chroma > 48f && minD > 180f) salience = 1.55f;

                float cost = counts[i] * minD * salience;
                if (cost < bestCost) {
                    bestCost = cost;
                    bestSrc = i;
                    bestDst = nearJ;
                }
            }

            if (bestSrc < 0 || bestDst < 0) break;

            // 将 bestSrc 全部并入 bestDst
            counts[bestDst] += counts[bestSrc];
            counts[bestSrc] = 0;
            activeCount--;
            for (int k = 0; k < nPal; k++) {
                if (remap[k] == bestSrc) remap[k] = bestDst;
            }
        }

        for (int i = 0; i < grid.length; i++) {
            int p = grid[i];
            if (p >= 0) grid[i] = remap[p];
        }
    }

    /**
     * 保轮廓去孤立杂豆：
     * 仅消除与四周四邻域都不相同的 1 颗级杂色噪点；若噪点与周围主导色 ΔE 过大（如瞳孔/高光），自动保留！
     */
    private static void despeckleGrid(int[] grid, int w, int h, float maxDeltaE) {
        if (w < 3 || h < 3) return;
        float maxDistSq = maxDeltaE * maxDeltaE;
        int[] next = grid.clone();
        int[] nbr = new int[8];

        for (int y = 1; y < h - 1; y++) {
            for (int x = 1; x < w - 1; x++) {
                int idx = y * w + x;
                int cur = grid[idx];

                int up = grid[(y - 1) * w + x];
                int dn = grid[(y + 1) * w + x];
                int lt = grid[y * w + (x - 1)];
                int rt = grid[y * w + (x + 1)];

                // 只要和上下左右任一邻居同色，就属于连通色块而非孤立杂豆
                if (cur == up || cur == dn || cur == lt || cur == rt) continue;

                nbr[0] = up; nbr[1] = dn; nbr[2] = lt; nbr[3] = rt;
                nbr[4] = grid[(y - 1) * w + (x - 1)];
                nbr[5] = grid[(y - 1) * w + (x + 1)];
                nbr[6] = grid[(y + 1) * w + (x - 1)];
                nbr[7] = grid[(y + 1) * w + (x + 1)];

                // 统计 8 邻域里最多的颜色（含空豆 -1）
                int dom = cur, domCnt = 0;
                for (int i = 0; i < 8; i++) {
                    int c = nbr[i];
                    int cnt = 0;
                    for (int j = 0; j < 8; j++) if (nbr[j] == c) cnt++;
                    if (cnt > domCnt) {
                        domCnt = cnt;
                        dom = c;
                    }
                }

                if (dom == cur) continue;
                if (dom < 0) {
                    // 孤悬在透明背景外的 1 颗飞豆（≥6 个空邻居）直接清除
                    if (domCnt >= 6) next[idx] = -1;
                } else if (cur < 0) {
                    // 实体内部的 1 颗意外针孔（≥6 个同色实豆包围）自动补平
                    if (domCnt >= 6) next[idx] = dom;
                } else if (domCnt >= 5 || (up == dn && up == lt && up == rt)) {
                    BeadColor bcCur = PALETTE[cur];
                    BeadColor bcDom = PALETTE[dom];
                    float dSq = labDistSq(bcCur.L, bcCur.a, bcCur.bb, bcDom.L, bcDom.a, bcDom.bb);
                    if (dSq <= maxDistSq) {
                        next[idx] = dom;
                    }
                }
            }
        }
        System.arraycopy(next, 0, grid, 0, grid.length);
    }

    private void recalculateStatsAndUi() {
        Map<Integer, Integer> finalCounts = new HashMap<>();
        int totalBeads = 0;
        if (beadGrid != null) {
            for (int p : beadGrid) {
                if (p >= 0) {
                    finalCounts.put(p, finalCounts.getOrDefault(p, 0) + 1);
                    totalBeads++;
                }
            }
        }

        stats.clear();
        for (Map.Entry<Integer, Integer> e : finalCounts.entrySet()) {
            stats.add(new BeadStat(e.getKey(), e.getValue()));
        }
        Collections.sort(stats, new Comparator<BeadStat>() {
            @Override
            public int compare(BeadStat a, BeadStat b) {
                return Integer.compare(b.count, a.count);
            }
        });

        // 计算 2.6mm 迷你豆与 5mm 标准豆实际成品尺寸（厘米）
        float miniW = gridW * 0.26f;
        float miniH = gridH * 0.26f;
        float stdW = gridW * 0.50f;
        float stdH = gridH * 0.50f;

        metaTv.setText(String.format(Locale.CHINA,
                "%d×%d 格 · 共 %d 颗 · %d 色  |  2.6mm 约 %.1f×%.1fcm · 5mm 约 %.1f×%.1fcm",
                gridW, gridH, totalBeads, stats.size(), miniW, miniH, stdW, stdH));

        rebuildBomViews();
        refreshEditStatus();
        previewView.invalidate();
    }

    private void rebuildBomViews() {
        bomList.removeAllViews();
        if (stats.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("暂无有效豆粒（可关闭自动抠底或重新导入图片）");
            empty.setTextColor(sp.textMuted);
            empty.setTextSize(sp.metaSize);
            bomList.addView(empty);
            return;
        }

        int total = 0;
        for (BeadStat st : stats) total += st.count;

        for (int i = 0; i < stats.size(); i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.setMargins(0, 0, 0, dp(6));

            row.addView(makeBomChip(stats.get(i), total), makeRowLp(1f, 0));
            if (i + 1 < stats.size()) {
                row.addView(makeBomChip(stats.get(i + 1), total), makeRowLp(1f, dp(6)));
            } else {
                row.addView(new View(this), makeRowLp(1f, dp(6)));
            }
            bomList.addView(row, rlp);
        }
    }

    private View makeBomChip(final BeadStat st, int totalBeads) {
        BeadColor bc = PALETTE[st.paletteIdx];
        boolean isSelected = editMode
                ? (activeBrushIdx == st.paletteIdx)
                : (highlightPaletteIdx == st.paletteIdx);

        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(8), dp(6), dp(8), dp(6));
        int borderCol = isSelected ? sp.warn : sp.border;
        int accentCol = isSelected ? sp.warn : bc.argb;
        chip.setBackground(PixelArt.pixelCard(this, sp, sp.surfaceAlt, borderCol, accentCol));

        View swatch = new View(this);
        GradientDrawable swBg = new GradientDrawable();
        swBg.setShape(roundBeadStyle ? GradientDrawable.OVAL : GradientDrawable.RECTANGLE);
        swBg.setColor(bc.argb);
        swBg.setStroke(dp(1), isLight(bc.argb) ? 0xFF64748B : 0xFFFFFFFF);
        swatch.setBackground(swBg);
        LinearLayout.LayoutParams swlp = new LinearLayout.LayoutParams(dp(18), dp(18));
        swlp.setMargins(0, 0, dp(7), 0);
        chip.addView(swatch, swlp);

        TextView label = new TextView(this);
        label.setText(bc.code + " " + bc.name);
        label.setTextSize(Math.max(10.5f, sp.metaSize));
        label.setTextColor(isSelected ? sp.warn : sp.text);
        label.setSingleLine(true);
        UiTheme.applyTypeface(label, sp, isSelected);
        chip.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));

        int pct = totalBeads > 0 ? Math.max(1, Math.round(st.count * 100f / totalBeads)) : 0;
        TextView cnt = new TextView(this);
        cnt.setText("×" + st.count);
        cnt.setTextSize(Math.max(10.5f, sp.metaSize));
        cnt.setTextColor(isSelected ? sp.warn : sp.accentAlt);
        UiTheme.applyTypeface(cnt, sp, true);
        chip.addView(cnt);

        chip.setOnClickListener(v -> {
            if (editMode) {
                activeBrushIdx = st.paletteIdx;
                highlightPaletteIdx = -1;
            } else {
                highlightPaletteIdx = (highlightPaletteIdx == st.paletteIdx) ? -1 : st.paletteIdx;
                activeBrushIdx = st.paletteIdx;
            }
            syncOptionButtons();
            refreshEditStatus();
            rebuildBomViews();
            previewView.invalidate();
        });
        chip.setContentDescription(bc.code + " " + bc.name + " " + st.count + "颗 占比" + pct + "%");
        return chip;
    }

    private void applyManualEdit(int gx, int gy) {
        if (beadGrid == null || gx < 0 || gx >= gridW || gy < 0 || gy >= gridH) return;
        int idx = gy * gridW + gx;
        int oldVal = beadGrid[idx];
        if (oldVal == activeBrushIdx) return;

        if (undoStack.size() >= MAX_UNDO) {
            undoStack.removeLast();
        }
        undoStack.push(new EditStep(idx, oldVal));
        beadGrid[idx] = activeBrushIdx;
        recalculateStatsAndUi();
    }

    private void undoLastEdit() {
        if (undoStack.isEmpty() || beadGrid == null) {
            Toast.makeText(this, "没有可撤销的修图步骤", Toast.LENGTH_SHORT).show();
            return;
        }
        EditStep step = undoStack.pop();
        if (step.cellIndex >= 0 && step.cellIndex < beadGrid.length) {
            beadGrid[step.cellIndex] = step.oldPaletteIdx;
            recalculateStatsAndUi();
        }
    }

    private void resetManualEdits() {
        if (autoGrid == null) return;
        beadGrid = autoGrid.clone();
        undoStack.clear();
        recalculateStatsAndUi();
        Toast.makeText(this, "已恢复自动生成的原始图纸", Toast.LENGTH_SHORT).show();
    }

    /** 精准 sRGB -> CIE XYZ (D65) -> CIELAB 转换。 */
    private static void rgbToLab(int r, int g, int b, float[] out) {
        float rl = SRGB_TO_LIN[r & 0xFF];
        float gl = SRGB_TO_LIN[g & 0xFF];
        float bl = SRGB_TO_LIN[b & 0xFF];

        // D65 归一化白点 (Xn=0.95047, Yn=1.00000, Zn=1.08883)
        double x = (rl * 0.4124564 + gl * 0.3575761 + bl * 0.1804375) / 0.95047;
        double y = (rl * 0.2126729 + gl * 0.7151522 + bl * 0.0721750);
        double z = (rl * 0.0193339 + gl * 0.1191920 + bl * 0.9503041) / 1.08883;

        double fx = labPivot(x);
        double fy = labPivot(y);
        double fz = labPivot(z);

        out[0] = (float) (116.0 * fy - 16.0);
        out[1] = (float) (500.0 * (fx - fy));
        out[2] = (float) (200.0 * (fy - fz));
    }

    private static double labPivot(double t) {
        return t > 0.008856 ? Math.cbrt(t) : (7.787 * t + 16.0 / 116.0);
    }

    /** 明度略微加权的 CIELAB 距离平方，防止浅色肤色/高光与浅灰互相串色。 */
    private static float labDistSq(float l1, float a1, float b1, float l2, float a2, float b2) {
        float dl = l1 - l2;
        float da = a1 - a2;
        float db = b1 - b2;
        return 1.15f * dl * dl + da * da + db * db;
    }

    private static int nearestPaletteLab(float L, float a, float b, boolean[] allowed) {
        int best = 0;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i < PALETTE.length; i++) {
            if (allowed != null && !allowed[i]) continue;
            BeadColor bc = PALETTE[i];
            float d = labDistSq(L, a, b, bc.L, bc.a, bc.bb);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    /**
     * 导出专业可打印高清拼豆图纸 PNG 到相册：
     * - 柔和护眼浅纸底（屏幕看清晰、打印不费墨）
     * - 顶部列标尺 (1..W) + 左侧行标尺 (1..H)，每 5 格蓝色加粗，每 10 格深蓝标示
     * - 1 格细线 + 5×5 中粗线 + 10×10 蓝色大格线
     * - 每颗豆居中标清高反差色号（支持圆豆孔/方格样式）
     * - 底部汇总：2.6mm/5mm 尺寸预估 + 3 列对齐色卡（色块 + 色号 + 中文名 + 颗数）
     */
    private void exportBlueprintToGallery() {
        if (beadGrid == null || gridW <= 0 || gridH <= 0) return;

        // 动态计算单格像素，既保证高清字迹清晰，又避免 80×96 爆内存
        int cellPx = Math.max(24, Math.min(44, 1800 / Math.max(gridW, gridH)));
        int pad = 42;
        int headerH = 112;
        int rulerSize = Math.max(30, Math.round(cellPx * 0.95f));

        int boardW = gridW * cellPx;
        int boardH = gridH * cellPx;
        int totalW = Math.max(960, pad * 2 + rulerSize + boardW + 18);
        int boardLeft = (totalW - (rulerSize + boardW)) / 2 + rulerSize;
        int boardTop = pad + headerH + rulerSize;

        int legendCols = totalW >= 1280 ? 4 : 3;
        int legendRows = Math.max(1, (stats.size() + legendCols - 1) / legendCols);
        int legendRowH = 48;
        int legendH = 72 + legendRows * legendRowH + 28;
        int totalH = boardTop + boardH + 34 + legendH + pad;

        Bitmap out;
        try {
            out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError oom) {
            Toast.makeText(this, "图纸分辨率过高，请适当减小格数后重试", Toast.LENGTH_LONG).show();
            return;
        }

        Canvas cv = new Canvas(out);
        cv.drawColor(0xFFF8FAFC); // 清爽打印纸白底

        Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint strokeP = new Paint(Paint.ANTI_ALIAS_FLAG);
        strokeP.setStyle(Paint.Style.STROKE);

        Paint titleP = new Paint(Paint.ANTI_ALIAS_FLAG);
        titleP.setColor(0xFF0F172A);
        titleP.setTextSize(34f);
        titleP.setFakeBoldText(true);

        Paint subP = new Paint(Paint.ANTI_ALIAS_FLAG);
        subP.setColor(0xFF475569);
        subP.setTextSize(21f);

        int totalBeads = 0;
        for (BeadStat st : stats) totalBeads += st.count;

        // 顶部标题与尺寸信息
        cv.drawText("备忘鲸 · 拼豆图纸", pad, pad + 38, titleP);
        String meta1 = String.format(Locale.CHINA,
                "%d×%d 格  |  共 %d 颗  |  %d 种色号", gridW, gridH, totalBeads, stats.size());
        String meta2 = String.format(Locale.CHINA,
                "2.6mm 迷你豆成品约 %.1f×%.1f cm   ·   5.0mm 标准豆成品约 %.1f×%.1f cm",
                gridW * 0.26f, gridH * 0.26f, gridW * 0.50f, gridH * 0.50f);
        cv.drawText(meta1, pad, pad + 72, subP);
        cv.drawText(meta2, pad, pad + 100, subP);

        // 标尺数字画笔
        Paint rulerP = new Paint(Paint.ANTI_ALIAS_FLAG);
        rulerP.setTextAlign(Paint.Align.CENTER);
        rulerP.setTextSize(Math.max(11f, cellPx * 0.36f));

        // 顶部列标尺 (1..gridW)
        for (int x = 0; x < gridW; x++) {
            int num = x + 1;
            if (num % 10 == 0) {
                rulerP.setColor(0xFF1D4ED8);
                rulerP.setFakeBoldText(true);
            } else if (num % 5 == 0) {
                rulerP.setColor(0xFF0284C7);
                rulerP.setFakeBoldText(true);
            } else {
                rulerP.setColor(0xFF64748B);
                rulerP.setFakeBoldText(false);
            }
            float cx = boardLeft + x * cellPx + cellPx * 0.5f;
            float cy = boardTop - rulerSize * 0.28f;
            cv.drawText(String.valueOf(num), cx, cy, rulerP);
        }

        // 左侧行标尺 (1..gridH)
        rulerP.setTextAlign(Paint.Align.RIGHT);
        for (int y = 0; y < gridH; y++) {
            int num = y + 1;
            if (num % 10 == 0) {
                rulerP.setColor(0xFF1D4ED8);
                rulerP.setFakeBoldText(true);
            } else if (num % 5 == 0) {
                rulerP.setColor(0xFF0284C7);
                rulerP.setFakeBoldText(true);
            } else {
                rulerP.setColor(0xFF64748B);
                rulerP.setFakeBoldText(false);
            }
            float rx = boardLeft - 8f;
            float ry = boardTop + y * cellPx + cellPx * 0.65f;
            cv.drawText(String.valueOf(num), rx, ry, rulerP);
        }

        // 拼豆盘底色
        fillP.setColor(0xFFE2E8F0);
        cv.drawRect(boardLeft, boardTop, boardLeft + boardW, boardTop + boardH, fillP);

        // 逐格绘制拼豆与色号
        Paint codeP = new Paint(Paint.ANTI_ALIAS_FLAG);
        codeP.setTextAlign(Paint.Align.CENTER);
        codeP.setFakeBoldText(true);
        codeP.setTextSize(Math.max(9.5f, cellPx * 0.32f));

        Paint beadRingP = new Paint(Paint.ANTI_ALIAS_FLAG);
        beadRingP.setStyle(Paint.Style.STROKE);
        beadRingP.setStrokeWidth(Math.max(1f, cellPx * 0.05f));

        for (int y = 0; y < gridH; y++) {
            for (int x = 0; x < gridW; x++) {
                int idx = beadGrid[y * gridW + x];
                float rx = boardLeft + x * cellPx;
                float ry = boardTop + y * cellPx;
                if (idx < 0) {
                    fillP.setColor(((x + y) & 1) == 0 ? 0xFFF1F5F9 : 0xFFE2E8F0);
                    cv.drawRect(rx, ry, rx + cellPx, ry + cellPx, fillP);
                    continue;
                }
                BeadColor bc = PALETTE[idx];
                if (roundBeadStyle) {
                    fillP.setColor(0xFFF8FAFC);
                    cv.drawRect(rx, ry, rx + cellPx, ry + cellPx, fillP);
                    float cx = rx + cellPx * 0.5f;
                    float cy = ry + cellPx * 0.5f;
                    float rad = cellPx * 0.45f;
                    fillP.setColor(bc.argb);
                    cv.drawCircle(cx, cy, rad, fillP);
                    beadRingP.setColor(isLight(bc.argb) ? 0x33334155 : 0x26FFFFFF);
                    cv.drawCircle(cx, cy, rad, beadRingP);
                } else {
                    fillP.setColor(bc.argb);
                    cv.drawRect(rx, ry, rx + cellPx, ry + cellPx, fillP);
                }
                codeP.setColor(isLight(bc.argb) ? 0xFF0F172A : 0xFFFFFFFF);
                cv.drawText(bc.code, rx + cellPx * 0.5f, ry + cellPx * 0.63f, codeP);
            }
        }

        // 三级网格线：1格浅灰 / 5格深灰 / 10格亮蓝
        Paint grid1P = new Paint();
        grid1P.setColor(0x8894A3B8);
        grid1P.setStrokeWidth(1f);

        Paint grid5P = new Paint();
        grid5P.setColor(0xCC334155);
        grid5P.setStrokeWidth(2.2f);

        Paint grid10P = new Paint();
        grid10P.setColor(0xEE0284C7);
        grid10P.setStrokeWidth(3.0f);

        for (int x = 0; x <= gridW; x++) {
            float px = boardLeft + x * cellPx;
            Paint gp = (x % 10 == 0) ? grid10P : ((x % 5 == 0) ? grid5P : grid1P);
            cv.drawLine(px, boardTop, px, boardTop + boardH, gp);
        }
        for (int y = 0; y <= gridH; y++) {
            float py = boardTop + y * cellPx;
            Paint gp = (y % 10 == 0) ? grid10P : ((y % 5 == 0) ? grid5P : grid1P);
            cv.drawLine(boardLeft, py, boardLeft + boardW, py, gp);
        }

        // 底部色卡用豆清单
        int ly = boardTop + boardH + 46;
        Paint secP = new Paint(Paint.ANTI_ALIAS_FLAG);
        secP.setColor(0xFF0F172A);
        secP.setTextSize(25f);
        secP.setFakeBoldText(true);
        cv.drawText("用豆色卡清单（按用量降序 · 72色标准码）", pad, ly, secP);

        Paint divP = new Paint();
        divP.setColor(0xFFCBD5E1);
        divP.setStrokeWidth(2f);
        cv.drawLine(pad, ly + 14, totalW - pad, ly + 14, divP);

        Paint codeLegendP = new Paint(Paint.ANTI_ALIAS_FLAG);
        codeLegendP.setColor(0xFF0F172A);
        codeLegendP.setTextSize(20f);
        codeLegendP.setFakeBoldText(true);

        Paint cntLegendP = new Paint(Paint.ANTI_ALIAS_FLAG);
        cntLegendP.setColor(0xFF0284C7);
        cntLegendP.setTextSize(20f);
        cntLegendP.setFakeBoldText(true);
        cntLegendP.setTextAlign(Paint.Align.RIGHT);

        int colW = (totalW - pad * 2) / legendCols;
        strokeP.setColor(0xFF64748B);
        strokeP.setStrokeWidth(1.5f);

        for (int i = 0; i < stats.size(); i++) {
            BeadStat st = stats.get(i);
            BeadColor bc = PALETTE[st.paletteIdx];
            int cx = pad + (i % legendCols) * colW;
            int cy = ly + 34 + (i / legendCols) * legendRowH;

            RectF cardR = new RectF(cx, cy, cx + colW - 14, cy + 38);
            fillP.setColor(0xFFFFFFFF);
            cv.drawRoundRect(cardR, 6f, 6f, fillP);
            strokeP.setColor(0xFFE2E8F0);
            cv.drawRoundRect(cardR, 6f, 6f, strokeP);

            // 色块（圆豆或方格）
            fillP.setColor(bc.argb);
            if (roundBeadStyle) {
                cv.drawCircle(cx + 20, cy + 19, 12f, fillP);
                strokeP.setColor(isLight(bc.argb) ? 0xFF64748B : 0x330F172A);
                cv.drawCircle(cx + 20, cy + 19, 12f, strokeP);
            } else {
                cv.drawRect(cx + 9, cy + 8, cx + 31, cy + 30, fillP);
                strokeP.setColor(isLight(bc.argb) ? 0xFF64748B : 0x330F172A);
                cv.drawRect(cx + 9, cy + 8, cx + 31, cy + 30, strokeP);
            }

            cv.drawText(bc.code + " " + bc.name, cx + 40, cy + 26, codeLegendP);
            cv.drawText("×" + st.count, cx + colW - 24, cy + 26, cntLegendP);
        }

        String name = "拼豆图纸_" + gridW + "x" + gridH + "_" + stats.size() + "色_"
                + (System.currentTimeMillis() % 10000);
        String saved = PaintStore.saveToGallery(this, out, name);
        out.recycle();
        Toast.makeText(this,
                saved != null ? ("高清图纸已导出至相册：" + saved) : "导出失败：相册写盘出错",
                Toast.LENGTH_LONG).show();
    }

    private static boolean isLight(int argb) {
        int r = Color.red(argb), g = Color.green(argb), b = Color.blue(argb);
        return (r * 299 + g * 587 + b * 114) > 152000;
    }

    /** 内置 24×24 异色瞳星空猫若依像素示例（自带透明留白，打开即可体验拼豆工艺效果）。 */
    private static Bitmap createSampleBitmap() {
        String[] art = {
                "........................",
                "....KK............KK....",
                "...KVVKK........KKVVK...",
                "...KVPPVK......KVPPVK...",
                "...KVPPVVKKKKKKVVPPVK...",
                "...KVVVVVVVVVVVVVVVVK...",
                "..KVVVLLVVVVVVVVLLVVVK..",
                "..KVVVVVVVVVVVVVVVVVVK..",
                "..KVVVWWWWWWWWWWWWVVVK..",
                "..KVVWWWKWWWWWWKWWWVVK..",
                ".KVVWWWKVKWWWWKCKWWWVVK.",
                ".KVVWWWKVKWWWWKCKWWWVVK.",
                ".KVVWWWWWWWWWWWWWWWWVVK.",
                ".KVVWWPPWWWPWWWWPPWWVVK.",
                "..KVVWWWWWWWWWWWWWWVVK..",
                "..KVVVWWWWWWWWWWWWVVVK..",
                "...KVVVVCCCCCCCCVVVVK...",
                "...KVVVCCYYYYYYCCVVVK...",
                "....KVVCCYYCCYYCCVVK....",
                "....KVVCCCCCCCCCCVVK....",
                ".....KVVVVKKKKVVVVK.....",
                "......KVVVK..KVVVK......",
                ".......KKK....KKK.......",
                "........................"
        };
        Bitmap bmp = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < 24; y++) {
            for (int x = 0; x < 24; x++) {
                char c = art[y].charAt(x);
                int col = 0x00000000;
                if (c == 'K') col = 0xFF282C38;      // 炭黑描边
                else if (c == 'V') col = 0xFF8F5BFF; // 电光紫发
                else if (c == 'L') col = 0xFFE0CEFF; // 香芋高光
                else if (c == 'P') col = 0xFFFF9EBB; // 草莓粉耳/腮红
                else if (c == 'W') col = 0xFFFFEFE6; // 瓷白肤
                else if (c == 'C') col = 0xFF1CE2F5; // 霓虹青右瞳/领结
                else if (c == 'Y') col = 0xFFFFCA28; // 蛋黄铃铛
                bmp.setPixel(x, y, col);
            }
        }
        return bmp;
    }

    private final class PerlerPreviewView extends View {
        private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint holeP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint gridP = new Paint();
        private final Paint major5P = new Paint();
        private final Paint major10P = new Paint();
        private final Paint codeP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dimP = new Paint();

        private float lastCell, lastOx, lastOy;

        PerlerPreviewView(Context ctx) {
            super(ctx);
            ringP.setStyle(Paint.Style.STROKE);
            gridP.setColor(0x55000000);
            gridP.setStrokeWidth(1f);
            major5P.setColor(0xAA00E5FF);
            major5P.setStrokeWidth(1.8f);
            major10P.setColor(0xDDFFCA28);
            major10P.setStrokeWidth(2.4f);
            codeP.setTextAlign(Paint.Align.CENTER);
            codeP.setFakeBoldText(true);
            dimP.setColor(0xBA0B0F1A);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (!editMode || beadGrid == null || gridW <= 0 || gridH <= 0 || lastCell <= 0f) {
                return super.onTouchEvent(event);
            }
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                int gx = (int) Math.floor((event.getX() - lastOx) / lastCell);
                int gy = (int) Math.floor((event.getY() - lastOy) / lastCell);
                if (gx >= 0 && gx < gridW && gy >= 0 && gy < gridH) {
                    applyManualEdit(gx, gy);
                }
                return true;
            }
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (beadGrid == null || gridW <= 0 || gridH <= 0) return;
            int vw = getWidth(), vh = getHeight();
            if (vw <= 0 || vh <= 0) return;

            float cell = Math.min((float) vw / gridW, (float) vh / gridH);
            float bw = cell * gridW;
            float bh = cell * gridH;
            float ox = (vw - bw) / 2f;
            float oy = (vh - bh) / 2f;
            lastCell = cell;
            lastOx = ox;
            lastOy = oy;

            codeP.setTextSize(Math.max(8f, cell * 0.34f));
            ringP.setStrokeWidth(Math.max(1f, cell * 0.06f));

            for (int y = 0; y < gridH; y++) {
                for (int x = 0; x < gridW; x++) {
                    int idx = beadGrid[y * gridW + x];
                    float rx = ox + x * cell;
                    float ry = oy + y * cell;

                    if (idx < 0) {
                        fillP.setAntiAlias(false);
                        fillP.setColor(((x + y) & 1) == 0 ? 0xFF23203A : 0xFF1A182D);
                        canvas.drawRect(rx, ry, rx + cell, ry + cell, fillP);
                    } else {
                        BeadColor bc = PALETTE[idx];
                        if (roundBeadStyle && cell >= 7f) {
                            fillP.setAntiAlias(false);
                            fillP.setColor(0xFF141322);
                            canvas.drawRect(rx, ry, rx + cell, ry + cell, fillP);

                            float cx = rx + cell * 0.5f;
                            float cy = ry + cell * 0.5f;
                            float rad = cell * 0.45f;
                            fillP.setAntiAlias(true);
                            fillP.setColor(bc.argb);
                            canvas.drawCircle(cx, cy, rad, fillP);

                            if (!showCodes && cell >= 12f) {
                                holeP.setColor(isLight(bc.argb) ? 0x33000000 : 0x33FFFFFF);
                                canvas.drawCircle(cx, cy, Math.max(1.4f, cell * 0.14f), holeP);
                            }
                            ringP.setColor(isLight(bc.argb) ? 0x2A000000 : 0x26FFFFFF);
                            canvas.drawCircle(cx, cy, rad, ringP);
                        } else {
                            fillP.setAntiAlias(false);
                            fillP.setColor(bc.argb);
                            canvas.drawRect(rx, ry, rx + cell, ry + cell, fillP);
                            if (!showCodes && cell >= 16f) {
                                holeP.setColor(isLight(bc.argb) ? 0x26000000 : 0x22FFFFFF);
                                float hr = Math.max(1.5f, cell * 0.14f);
                                canvas.drawRect(rx + cell / 2f - hr, ry + cell / 2f - hr,
                                        rx + cell / 2f + hr, ry + cell / 2f + hr, holeP);
                            }
                        }

                        // 若启用了清单单色定位高亮，压暗其他非目标颜色
                        if (highlightPaletteIdx >= 0 && idx != highlightPaletteIdx) {
                            canvas.drawRect(rx, ry, rx + cell, ry + cell, dimP);
                        } else if (highlightPaletteIdx >= 0) {
                            ringP.setColor(0xFFFFCA28);
                            canvas.drawRect(rx + 1f, ry + 1f, rx + cell - 1f, ry + cell - 1f, ringP);
                        }

                        if (showCodes && cell >= 15f && (highlightPaletteIdx < 0 || idx == highlightPaletteIdx)) {
                            codeP.setColor(isLight(bc.argb) ? 0xFF121218 : 0xFFFFFFFF);
                            canvas.drawText(bc.code, rx + cell / 2f, ry + cell * 0.65f, codeP);
                        }
                    }
                }
            }

            if (showGrid) {
                for (int x = 0; x <= gridW; x++) {
                    float px = ox + x * cell;
                    Paint gp = (x % 10 == 0) ? major10P : ((x % 5 == 0) ? major5P : gridP);
                    canvas.drawLine(px, oy, px, oy + bh, gp);
                }
                for (int y = 0; y <= gridH; y++) {
                    float py = oy + y * cell;
                    Paint gp = (y % 10 == 0) ? major10P : ((y % 5 == 0) ? major5P : gridP);
                    canvas.drawLine(ox, py, ox + bw, py, gp);
                }
            }
        }
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
}
