package com.ryuulee.memowhale;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.ryuulee.memowhale.ui.PaintCanvasView;
import com.ryuulee.memowhale.ui.PixelArt;
import com.ryuulee.memowhale.ui.PixelCanvasView;
import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiTheme;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * P5 终端桌面 · 双模式全屏画板（自由手绘 ⇄ 一键「像素 ON/OFF」专属像素画工作室）。
 *
 * <p>左上角收起箭头旁配有专属「像素 OFF / 像素 ON」切换键：
 * <ul>
 *   <li><b>像素 OFF（自由手绘模式）</b>：10 工具（含钢笔）+ 6 款笔刷 + 多图层 + 调色上下双滑条（粗细/透明）+ 画纸 + 撤销重做；</li>
 *   <li><b>像素 ON（像素画模式）</b>：整套左侧工具栏切换为像素画专用面板——8 种整数像素工具（点画/橡皮/填色/抖动/直线/矩形/椭圆/吸管）
 *       + 对称镜面 + 网格开关 + 随时可调画布像素尺寸（16×16..128×128 及自定义宽高）+ 像素多图层 + 1~4px 笔尖 + 16 色/HSV 调色 + 撤销重做。</li>
 * </ul>
 */
public class PaintActivity extends Activity {

    public static final String EXTRA_ART_ID = "art_id";

    private static final int[] PALETTE = {
            0xFF56E0FF, 0xFFFF5CA8, 0xFF9B7BFF, 0xFF4CE8B0,
            0xFFFFE066, 0xFFFF8A4C, 0xFFFF4D6D, 0xFF4D96FF,
            0xFFFFFFFF, 0xFF1A1828, 0xFFFFB5D8, 0xFFC5F6FA,
            0xFF8BE9FD, 0xFF6BCB77, 0xFFA66E38, 0xFF8C92AC
    };

    /** 普通画布五档竖画幅/方阵比例预设（16:25 / 9:16 / 3:4 / 1:2 / 1:1）。 */
    private static final int[][] RATIO_PRESETS = {
            { 16, 25 }, { 9, 16 }, { 3, 4 }, { 1, 2 }, { 1, 1 }
    };

    private SkinPack sp;
    private PaintCanvasView freeCanvas;
    private PixelCanvasView pixelCanvas;
    private boolean pixelMode = false;
    private String editingArtId = null;
    /** 这张画的 AUTO 快照 id（与正式画分开存；「画N-AUTO」）。 */
    private String autoArtId = null;
    /** 画号（「画1」「画2」…），第一次保存/AUTO 时分配。 */
    private int serial = 0;
    private Button saveBtn;
    /** 这次打开的是 AUTO 临时存档：只读，只能「存为正式画」。 */
    private boolean readOnlyAuto = false;
    /** AUTO 快照间隔：30 秒（用户 2026-11-27 定的频次）。 */
    private static final long AUTO_INTERVAL_MS = 30_000L;
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());

    private ScrollView leftRailWrap;
    private LinearLayout freeRail;
    private LinearLayout pixelRail;
    private Button collapseBtn;
    private Button pixelModeBtn;
    private boolean railExpanded = true;

    // 自由手绘模式控件
    private final Map<PaintCanvasView.Tool, Button> freeToolButtons = new EnumMap<>(PaintCanvasView.Tool.class);
    private Button brushStyleBtn;
    private Button freeSizeBtn;
    private Button freeLayersBtn;
    private SeekBar sizeSeekBar;
    private TextView sizeLabel;
    private View sizeDot;
    private boolean syncingSliders = false;
    private final View[] freeColorSwatches = new View[PALETTE.length];
    private View freeCurrentSwatch;
    private SeekBar opacitySeekBar;
    private TextView opacityLabel;
    private Button paperBtn;
    private Button freeUndoBtn;
    private Button freeRedoBtn;

    /** 像素画模式笔尖格数（同时联动改变 128×128 画布显示的格子大小）。 */
    private static final int[] PIXEL_BRUSH_SIZES = { 1, 2, 3, 4, 8, 16 };

    // 像素画模式专属控件（像素画固定 128×128 整数底，选对应 px 自动联动格子大小）
    private final Map<PixelCanvasView.Tool, Button> pixelToolButtons = new EnumMap<>(PixelCanvasView.Tool.class);
    private Button pxSymBtn;
    private Button pxGridBtn;
    private Button pxLayersBtn;
    private final Button[] pxBrushSizeBtns = new Button[PIXEL_BRUSH_SIZES.length];
    private final View[] pxColorSwatches = new View[PALETTE.length];
    private View pxCurrentSwatch;
    private Button pxUndoBtn;
    private Button pxRedoBtn;

    // 公共右下角 HUD
    private TextView hudBadge;
    private Button resetZoomBtn;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sp = UiTheme.current();
        buildUi();
        String artId = getIntent() != null ? getIntent().getStringExtra(EXTRA_ART_ID) : null;
        if (artId != null && !artId.isEmpty()) {
            loadExistingArtwork(artId);
        }
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0A0914);

        // 0a) 自由手绘画布
        freeCanvas = new PaintCanvasView(this);
        freeCanvas.setListener(new PaintCanvasView.Listener() {
            @Override public void onStateChanged() { syncControlStates(); }
            @Override public void onColorPicked(int color) {
                Toast.makeText(PaintActivity.this,
                        String.format("已吸色 #%06X", color & 0xFFFFFF), Toast.LENGTH_SHORT).show();
                freeCanvas.setTool(PaintCanvasView.Tool.PEN);
            }
        });
        root.addView(freeCanvas, new FrameLayout.LayoutParams(-1, -1));

        // 0b) 像素画专属画布（默认隐藏，点左上角「像素 ON」一键切换，双画布独立互不破坏）
        pixelCanvas = new PixelCanvasView(this);
        pixelCanvas.setVisibility(View.GONE);
        pixelCanvas.setListener(new PixelCanvasView.Listener() {
            @Override public void onStateChanged() { syncControlStates(); }
            @Override public void onColorPicked(int color) {
                Toast.makeText(PaintActivity.this,
                        String.format("已吸像素色 #%06X", color & 0xFFFFFF), Toast.LENGTH_SHORT).show();
                pixelCanvas.setTool(PixelCanvasView.Tool.PENCIL);
            }
        });
        root.addView(pixelCanvas, new FrameLayout.LayoutParams(-1, -1));

        // 1) 左上角双键组：收起箭头 + 特殊「像素 OFF / ON」切换键
        LinearLayout topLeft = new LinearLayout(this);
        topLeft.setOrientation(LinearLayout.HORIZONTAL);
        topLeft.setGravity(Gravity.CENTER_VERTICAL);

        collapseBtn = new Button(this);
        collapseBtn.setAllCaps(false);
        collapseBtn.setStateListAnimator(null);
        collapseBtn.setPadding(0, 0, 0, 0);
        collapseBtn.setText("◀");
        collapseBtn.setTextSize(15f);
        UiTheme.applyTypeface(collapseBtn, sp, true);
        collapseBtn.setTextColor(sp.accentAlt);
        collapseBtn.setContentDescription("收起工具栏");
        collapseBtn.setBackground(PixelArt.pixelButton(this, sp,
                0xE0141226, sp.accentAlt, 0x3356E0FF, sp.neutralPressed(), true));
        collapseBtn.setOnClickListener(v -> toggleRail());
        topLeft.addView(collapseBtn, new LinearLayout.LayoutParams(dp(44), dp(40)));

        pixelModeBtn = new Button(this);
        pixelModeBtn.setAllCaps(false);
        pixelModeBtn.setStateListAnimator(null);
        pixelModeBtn.setTextSize(11.5f);
        pixelModeBtn.setSingleLine(true);
        pixelModeBtn.setPadding(dp(11), 0, dp(11), 0);
        UiTheme.applyTypeface(pixelModeBtn, sp, true);
        pixelModeBtn.setContentDescription("像素模式开关");
        pixelModeBtn.setOnClickListener(v -> togglePixelMode());
        LinearLayout.LayoutParams pmbLp = new LinearLayout.LayoutParams(-2, dp(40));
        pmbLp.setMargins(dp(8), 0, 0, 0);
        topLeft.addView(pixelModeBtn, pmbLp);

        FrameLayout.LayoutParams tllp = new FrameLayout.LayoutParams(-2, -2);
        tllp.gravity = Gravity.TOP | Gravity.START;
        tllp.setMargins(dp(10), dp(12), 0, 0);
        root.addView(topLeft, tllp);

        // 2) 左侧悬浮功能栏（内含两套独立面板，按像素 ON/OFF 无缝切换）
        leftRailWrap = new ScrollView(this);
        leftRailWrap.setVerticalScrollBarEnabled(false);
        leftRailWrap.setOverScrollMode(View.OVER_SCROLL_NEVER);
        leftRailWrap.setBackground(PixelArt.pixelCard(this, sp,
                0xE8141226, SkinPack.withAlpha(sp.accent, 0xCC), sp.accentAlt));
        leftRailWrap.setPadding(dp(5), dp(6), dp(5), dp(6));

        FrameLayout railHost = new FrameLayout(this);
        freeRail = buildFreehandRail();
        pixelRail = buildPixelArtRail();
        pixelRail.setVisibility(View.GONE);
        railHost.addView(freeRail, new FrameLayout.LayoutParams(-1, -2));
        railHost.addView(pixelRail, new FrameLayout.LayoutParams(-1, -2));
        leftRailWrap.addView(railHost, new ScrollView.LayoutParams(-1, -2));

        FrameLayout.LayoutParams railLp = new FrameLayout.LayoutParams(dp(92), -2);
        railLp.gravity = Gravity.TOP | Gravity.START;
        railLp.setMargins(dp(10), dp(58), 0, dp(12));
        root.addView(leftRailWrap, railLp);

        // 3) 右上角操作组：「✓ 保存」（默认进画篓子草稿）+「✕ 退出」
        LinearLayout topRight = new LinearLayout(this);
        topRight.setOrientation(LinearLayout.HORIZONTAL);
        topRight.setGravity(Gravity.CENTER_VERTICAL);

        saveBtn = new Button(this);
        saveBtn.setAllCaps(false);
        saveBtn.setStateListAnimator(null);
        saveBtn.setText("✓ 保存");
        saveBtn.setTextSize(12f);
        UiTheme.applyTypeface(saveBtn, sp, true);
        saveBtn.setTextColor(sp.ok);
        saveBtn.setPadding(dp(12), 0, dp(12), 0);
        saveBtn.setBackground(PixelArt.pixelButton(this, sp,
                0xE0102822, sp.ok, 0x334CE8B0, sp.neutralPressed(), true));
        saveBtn.setOnClickListener(v -> saveCurrentArtwork());
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(-2, dp(40));
        svLp.setMargins(0, 0, dp(8), 0);
        topRight.addView(saveBtn, svLp);

        Button exitBtn = new Button(this);
        exitBtn.setAllCaps(false);
        exitBtn.setStateListAnimator(null);
        exitBtn.setText("✕ 退出");
        exitBtn.setTextSize(12f);
        UiTheme.applyTypeface(exitBtn, sp, true);
        exitBtn.setTextColor(sp.err);
        exitBtn.setPadding(dp(12), 0, dp(12), 0);
        exitBtn.setBackground(PixelArt.pixelButton(this, sp,
                0xE0261224, sp.err, 0x33FF4D6D, sp.neutralPressed(), true));
        exitBtn.setOnClickListener(v -> handleExit());
        topRight.addView(exitBtn, new LinearLayout.LayoutParams(-2, dp(40)));

        FrameLayout.LayoutParams exLp = new FrameLayout.LayoutParams(-2, -2);
        exLp.gravity = Gravity.TOP | Gravity.END;
        exLp.setMargins(0, dp(12), dp(12), 0);
        root.addView(topRight, exLp);

        // 4) 右下角轻巧状态角标 + 缩放复位键
        LinearLayout hudRow = new LinearLayout(this);
        hudRow.setOrientation(LinearLayout.HORIZONTAL);
        hudRow.setGravity(Gravity.CENTER_VERTICAL);

        resetZoomBtn = makeActionBtn("100%", sp.accentAlt, 0xDD141226, sp.accentAlt, v -> {
            if (pixelMode) pixelCanvas.resetViewport();
            else freeCanvas.resetViewport();
        });
        resetZoomBtn.setPadding(dp(8), 0, dp(8), 0);
        resetZoomBtn.setVisibility(View.GONE);
        LinearLayout.LayoutParams rzLp = new LinearLayout.LayoutParams(-2, dp(28));
        rzLp.setMargins(0, 0, dp(6), 0);
        hudRow.addView(resetZoomBtn, rzLp);

        hudBadge = new TextView(this);
        hudBadge.setTextSize(10f);
        UiTheme.applyTypeface(hudBadge, sp, true);
        hudBadge.setTextColor(0xDDF0F4FF);
        hudBadge.setPadding(dp(9), dp(5), dp(9), dp(5));
        GradientDrawable hudBg = new GradientDrawable();
        hudBg.setColor(0xC8141226);
        hudBg.setStroke(dp(1), 0x6656E0FF);
        hudBg.setCornerRadius(dp(3));
        hudBadge.setBackground(hudBg);
        hudRow.addView(hudBadge);

        FrameLayout.LayoutParams hudLp = new FrameLayout.LayoutParams(-2, -2);
        hudLp.gravity = Gravity.BOTTOM | Gravity.END;
        hudLp.setMargins(0, 0, dp(12), dp(14));
        root.addView(hudRow, hudLp);

        setContentView(root);
        syncControlStates();
        applyReadOnlyIfNeeded();
    }

    /** 构建「像素 OFF」自由手绘模式左侧工具栏。 */
    private LinearLayout buildFreehandRail() {
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);

        rail.addView(makeSectionHeader("工具"));
        PaintCanvasView.Tool[] allTools = PaintCanvasView.Tool.values();
        for (int i = 0; i < allTools.length; i += 2) {
            LinearLayout trow = new LinearLayout(this);
            trow.setOrientation(LinearLayout.HORIZONTAL);
            trow.setGravity(Gravity.CENTER);
            for (int j = 0; j < 2 && i + j < allTools.length; j++) {
                final PaintCanvasView.Tool t = allTools[i + j];
                Button tb = makeRailToolBtn(t.icon, t.label, v -> freeCanvas.setTool(t));
                freeToolButtons.put(t, tb);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, dp(36), 1f);
                if (j == 0) tlp.setMargins(0, 0, dp(3), 0);
                trow.addView(tb, tlp);
            }
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(dp(80), -2);
            rowLp.setMargins(0, 0, 0, dp(3));
            rail.addView(trow, rowLp);
        }

        brushStyleBtn = makeActionBtn("笔刷·圆头", sp.accentAlt, 0xCC1B1836, sp.accentAlt,
                v -> openBrushStyleDialog());
        brushStyleBtn.setContentDescription("笔刷样式");
        LinearLayout.LayoutParams bslp = new LinearLayout.LayoutParams(dp(80), dp(26));
        bslp.setMargins(0, dp(2), 0, dp(3));
        rail.addView(brushStyleBtn, bslp);

        // 普通画布专属「尺寸」按钮（五档比例 + 中心焦点手动改尺寸）
        freeSizeBtn = makeActionBtn("尺寸", 0xFFFFE066, 0xCC2A2318, 0xFFFFE066,
                v -> openFreeCanvasSizeDialog());
        freeSizeBtn.setContentDescription("画布尺寸");
        LinearLayout.LayoutParams fszLp = new LinearLayout.LayoutParams(dp(80), dp(26));
        fszLp.setMargins(0, 0, 0, dp(3));
        rail.addView(freeSizeBtn, fszLp);

        freeLayersBtn = makeActionBtn("图层 1/1", sp.ok, sp.softTint(sp.ok), sp.ok,
                v -> openFreeLayersDialog());
        freeLayersBtn.setContentDescription("图层");
        LinearLayout.LayoutParams lylp = new LinearLayout.LayoutParams(dp(80), dp(26));
        lylp.setMargins(0, 0, 0, dp(2));
        rail.addView(freeLayersBtn, lylp);

        rail.addView(makeDivider());

        // 调色上方滑条：粗细
        LinearLayout sizeHead = new LinearLayout(this);
        sizeHead.setOrientation(LinearLayout.HORIZONTAL);
        sizeHead.setGravity(Gravity.CENTER_VERTICAL);
        sizeDot = new View(this);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(10), dp(10));
        dotLp.setMargins(dp(2), 0, dp(4), 0);
        sizeHead.addView(sizeDot, dotLp);

        sizeLabel = new TextView(this);
        sizeLabel.setTextSize(9.5f);
        sizeLabel.setTextColor(sp.textSecondary());
        UiTheme.applyTypeface(sizeLabel, sp, true);
        sizeHead.addView(sizeLabel);
        rail.addView(sizeHead, new LinearLayout.LayoutParams(dp(80), -2));

        sizeSeekBar = new SeekBar(this);
        sizeSeekBar.setMax(58);
        sizeSeekBar.setProgress(10);
        sizeSeekBar.setContentDescription("粗细滑条");
        sizeSeekBar.setPadding(dp(6), dp(2), dp(6), dp(2));
        sizeSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!syncingSliders && fromUser) freeCanvas.setStrokeWidth(progress + 2f);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { }
            @Override public void onStopTrackingTouch(SeekBar sb) { }
        });
        LinearLayout.LayoutParams szBarLp = new LinearLayout.LayoutParams(dp(84), dp(24));
        szBarLp.setMargins(0, 0, 0, dp(4));
        rail.addView(sizeSeekBar, szBarLp);

        // 调色区
        rail.addView(makeSectionHeader("调色"));
        freeCurrentSwatch = new View(this);
        freeCurrentSwatch.setContentDescription("自定义调色");
        freeCurrentSwatch.setOnClickListener(v -> openCustomColorDialog());
        LinearLayout.LayoutParams cslp = new LinearLayout.LayoutParams(dp(78), dp(18));
        cslp.setMargins(0, 0, 0, dp(4));
        rail.addView(freeCurrentSwatch, cslp);
        appendPaletteGrid(rail, freeColorSwatches, false);

        // 调色下方滑条：透明度
        opacityLabel = new TextView(this);
        opacityLabel.setTextSize(9.5f);
        opacityLabel.setTextColor(sp.textSecondary());
        UiTheme.applyTypeface(opacityLabel, sp, true);
        opacityLabel.setGravity(Gravity.START);
        opacityLabel.setPadding(dp(2), dp(4), 0, 0);
        rail.addView(opacityLabel, new LinearLayout.LayoutParams(dp(80), -2));

        opacitySeekBar = new SeekBar(this);
        opacitySeekBar.setMax(90);
        opacitySeekBar.setProgress(90);
        opacitySeekBar.setContentDescription("透明度滑条");
        opacitySeekBar.setPadding(dp(6), dp(2), dp(6), dp(2));
        opacitySeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!syncingSliders && fromUser) freeCanvas.setOpacityPercent(progress + 10);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { }
            @Override public void onStopTrackingTouch(SeekBar sb) { }
        });
        LinearLayout.LayoutParams opBarLp = new LinearLayout.LayoutParams(dp(84), dp(24));
        opBarLp.setMargins(0, 0, 0, dp(2));
        rail.addView(opacitySeekBar, opBarLp);

        rail.addView(makeDivider());

        // 底部画纸 + 操作
        rail.addView(makeSectionHeader("画纸"));
        paperBtn = makeActionBtn("夜纸", sp.accentAlt, sp.softTint(sp.accentAlt), sp.accentAlt,
                v -> freeCanvas.cyclePaperMode());
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(80), dp(28));
        plp.setMargins(0, 0, 0, dp(4));
        rail.addView(paperBtn, plp);

        LinearLayout urRow = new LinearLayout(this);
        urRow.setOrientation(LinearLayout.HORIZONTAL);
        freeUndoBtn = makeActionBtn("↶", sp.text, 0xCC1E1A38, sp.borderStrong(), v -> freeCanvas.undo());
        freeUndoBtn.setContentDescription("撤销");
        freeRedoBtn = makeActionBtn("↷", sp.text, 0xCC1E1A38, sp.borderStrong(), v -> freeCanvas.redo());
        freeRedoBtn.setContentDescription("重做");
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(0, dp(28), 1f);
        ulp.setMargins(0, 0, dp(3), 0);
        urRow.addView(freeUndoBtn, ulp);
        urRow.addView(freeRedoBtn, new LinearLayout.LayoutParams(0, dp(28), 1f));
        LinearLayout.LayoutParams urLp = new LinearLayout.LayoutParams(dp(80), -2);
        urLp.setMargins(0, 0, 0, dp(3));
        rail.addView(urRow, urLp);

        Button clearBtn = makeActionBtn("清空本层", sp.err, sp.softTint(sp.err), sp.err, v -> confirmClear());
        LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(dp(80), dp(28));
        clrLp.setMargins(0, 0, 0, dp(2));
        rail.addView(clearBtn, clrLp);

        return rail;
    }

    /** 构建「像素 ON」专属像素画工作室左侧工具栏（Aseprite 风格核心套件）。 */
    private LinearLayout buildPixelArtRail() {
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);

        rail.addView(makeSectionHeader("像素工具"));
        PixelCanvasView.Tool[] pxTools = PixelCanvasView.Tool.values();
        for (int i = 0; i < pxTools.length; i += 2) {
            LinearLayout trow = new LinearLayout(this);
            trow.setOrientation(LinearLayout.HORIZONTAL);
            trow.setGravity(Gravity.CENTER);
            for (int j = 0; j < 2 && i + j < pxTools.length; j++) {
                final PixelCanvasView.Tool t = pxTools[i + j];
                Button tb = makeRailToolBtn(t.icon, t.label, v -> pixelCanvas.setTool(t));
                pixelToolButtons.put(t, tb);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, dp(36), 1f);
                if (j == 0) tlp.setMargins(0, 0, dp(3), 0);
                trow.addView(tb, tlp);
            }
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(dp(80), -2);
            rowLp.setMargins(0, 0, 0, dp(3));
            rail.addView(trow, rowLp);
        }

        // 像素专属功能区：对称镜面 / 网格线 / 像素图层（像素画锁定整数网格，不开放尺寸调整）
        pxSymBtn = makeActionBtn("对称:关", sp.accentPink, 0xCC26162E, sp.accentPink,
                v -> pixelCanvas.cycleSymmetry());
        pxSymBtn.setContentDescription("像素对称镜面");
        LinearLayout.LayoutParams symlp = new LinearLayout.LayoutParams(dp(80), dp(28));
        symlp.setMargins(0, dp(2), 0, dp(3));
        rail.addView(pxSymBtn, symlp);

        pxGridBtn = makeActionBtn("网格:开", sp.accentAlt, 0xCC162436, sp.accentAlt,
                v -> pixelCanvas.toggleGrid());
        pxGridBtn.setContentDescription("像素网格开关");
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(80), dp(28));
        glp.setMargins(0, 0, 0, dp(3));
        rail.addView(pxGridBtn, glp);

        pxLayersBtn = makeActionBtn("像素层 1/1", sp.ok, sp.softTint(sp.ok), sp.ok,
                v -> openPixelLayersDialog());
        pxLayersBtn.setContentDescription("像素图层");
        LinearLayout.LayoutParams lylp = new LinearLayout.LayoutParams(dp(80), dp(28));
        lylp.setMargins(0, 0, 0, dp(2));
        rail.addView(pxLayersBtn, lylp);

        rail.addView(makeDivider());

        // 像素笔尖与联动格子大小（1px / 2px / 3px / 4px / 8px / 16px，2×3 紧凑直选）
        rail.addView(makeSectionHeader("笔尖/格子"));
        for (int r = 0; r < 2; r++) {
            LinearLayout szRow = new LinearLayout(this);
            szRow.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 3; c++) {
                final int idx = r * 3 + c;
                final int sz = PIXEL_BRUSH_SIZES[idx];
                Button b = makeActionBtn(sz + "px", sp.text, 0xCC1D1A36, sp.borderStrong(),
                        v -> pixelCanvas.setBrushSize(sz));
                b.setTextSize(8.5f);
                b.setContentDescription("像素笔尖" + sz);
                pxBrushSizeBtns[idx] = b;
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(23), 1f);
                if (c < 2) blp.setMargins(0, 0, dp(2), 0);
                szRow.addView(b, blp);
            }
            LinearLayout.LayoutParams szRowLp = new LinearLayout.LayoutParams(dp(80), -2);
            szRowLp.setMargins(0, 0, 0, r == 0 ? dp(2) : dp(4));
            rail.addView(szRow, szRowLp);
        }

        // 调色区
        rail.addView(makeSectionHeader("像素调色"));
        pxCurrentSwatch = new View(this);
        pxCurrentSwatch.setContentDescription("像素自定义调色");
        pxCurrentSwatch.setOnClickListener(v -> openCustomColorDialog());
        LinearLayout.LayoutParams cslp = new LinearLayout.LayoutParams(dp(78), dp(18));
        cslp.setMargins(0, 0, 0, dp(4));
        rail.addView(pxCurrentSwatch, cslp);
        appendPaletteGrid(rail, pxColorSwatches, true);

        rail.addView(makeDivider());

        // 底部撤销 / 重做 / 清空本层
        LinearLayout urRow = new LinearLayout(this);
        urRow.setOrientation(LinearLayout.HORIZONTAL);
        pxUndoBtn = makeActionBtn("↶", sp.text, 0xCC1E1A38, sp.borderStrong(), v -> pixelCanvas.undo());
        pxUndoBtn.setContentDescription("像素撤销");
        pxRedoBtn = makeActionBtn("↷", sp.text, 0xCC1E1A38, sp.borderStrong(), v -> pixelCanvas.redo());
        pxRedoBtn.setContentDescription("像素重做");
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(0, dp(28), 1f);
        ulp.setMargins(0, 0, dp(3), 0);
        urRow.addView(pxUndoBtn, ulp);
        urRow.addView(pxRedoBtn, new LinearLayout.LayoutParams(0, dp(28), 1f));
        LinearLayout.LayoutParams urLp = new LinearLayout.LayoutParams(dp(80), -2);
        urLp.setMargins(0, 0, 0, dp(3));
        rail.addView(urRow, urLp);

        Button clearBtn = makeActionBtn("清空本层", sp.err, sp.softTint(sp.err), sp.err, v -> confirmClear());
        LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(dp(80), dp(28));
        clrLp.setMargins(0, 0, 0, dp(2));
        rail.addView(clearBtn, clrLp);

        return rail;
    }

    private void appendPaletteGrid(LinearLayout rail, View[] targetSwatches, final boolean forPixel) {
        for (int i = 0; i < PALETTE.length; i += 4) {
            LinearLayout crow = new LinearLayout(this);
            crow.setOrientation(LinearLayout.HORIZONTAL);
            crow.setGravity(Gravity.CENTER);
            for (int j = 0; j < 4 && i + j < PALETTE.length; j++) {
                final int idx = i + j;
                final int col = PALETTE[idx];
                View sw = new View(this);
                sw.setContentDescription((forPixel ? "像素颜色" : "颜色") + String.format("%02d", idx + 1));
                sw.setOnClickListener(v -> {
                    if (forPixel) {
                        pixelCanvas.setBrushColor(col);
                        if (pixelCanvas.getTool() == PixelCanvasView.Tool.ERASER
                                || pixelCanvas.getTool() == PixelCanvasView.Tool.EYEDROPPER) {
                            pixelCanvas.setTool(PixelCanvasView.Tool.PENCIL);
                        }
                    } else {
                        freeCanvas.setBrushColor(col);
                        if (freeCanvas.getTool() == PaintCanvasView.Tool.ERASER
                                || freeCanvas.getTool() == PaintCanvasView.Tool.EYEDROPPER) {
                            freeCanvas.setTool(PaintCanvasView.Tool.PEN);
                        }
                    }
                });
                targetSwatches[idx] = sw;
                LinearLayout.LayoutParams swlp = new LinearLayout.LayoutParams(dp(18), dp(18));
                if (j < 3) swlp.setMargins(0, 0, dp(2), 0);
                crow.addView(sw, swlp);
            }
            LinearLayout.LayoutParams crlp = new LinearLayout.LayoutParams(-2, -2);
            crlp.setMargins(0, 0, 0, dp(2));
            rail.addView(crow, crlp);
        }
    }

    private void togglePixelMode() {
        pixelMode = !pixelMode;
        freeCanvas.setVisibility(pixelMode ? View.GONE : View.VISIBLE);
        pixelCanvas.setVisibility(pixelMode ? View.VISIBLE : View.GONE);
        freeRail.setVisibility(pixelMode ? View.GONE : View.VISIBLE);
        pixelRail.setVisibility(pixelMode ? View.VISIBLE : View.GONE);
        leftRailWrap.scrollTo(0, 0);
        syncControlStates();
    }

    private void toggleRail() {
        railExpanded = !railExpanded;
        if (railExpanded) {
            leftRailWrap.setVisibility(View.VISIBLE);
            leftRailWrap.setAlpha(0f);
            leftRailWrap.setTranslationX(-dp(28));
            leftRailWrap.animate().alpha(1f).translationX(0f).setDuration(160).start();
            collapseBtn.setText("◀");
            collapseBtn.setContentDescription("收起工具栏");
        } else {
            leftRailWrap.animate().alpha(0f).translationX(-dp(28)).setDuration(140)
                    .withEndAction(() -> {
                        if (!railExpanded) leftRailWrap.setVisibility(View.GONE);
                    }).start();
            collapseBtn.setText("☰");
            collapseBtn.setContentDescription("展开工具栏");
        }
    }

    private void syncControlStates() {
        // 顶部「像素 ON / OFF」开关高亮状态
        if (pixelMode) {
            pixelModeBtn.setText("▦ 像素 ON");
            pixelModeBtn.setTextColor(0xFF0A1418);
            pixelModeBtn.setBackground(PixelArt.pixelButton(this, sp,
                    0xFF4CE8B0, 0xFFFFFFFF, 0x44FFFFFF, sp.neutralPressed(), true));
        } else {
            pixelModeBtn.setText("▦ 像素 OFF");
            pixelModeBtn.setTextColor(sp.textSecondary());
            pixelModeBtn.setBackground(PixelArt.pixelButton(this, sp,
                    0xE016142A, sp.borderStrong(), 0x22FFFFFF, sp.neutralPressed(), true));
        }

        // ---- 同步自由手绘控件 ----
        PaintCanvasView.Tool fActive = freeCanvas.getTool();
        for (Map.Entry<PaintCanvasView.Tool, Button> e : freeToolButtons.entrySet()) {
            boolean sel = e.getKey() == fActive;
            Button b = e.getValue();
            b.setTextColor(sel ? 0xFF0C1020 : sp.text);
            b.setBackground(PixelArt.pixelButton(this, sp,
                    sel ? sp.accentAlt : 0xCC1D1A36,
                    sel ? 0xFFFFFFFF : sp.borderStrong(),
                    sel ? 0x44FFFFFF : 0x20FFFFFF, sp.neutralPressed(), true));
        }
        brushStyleBtn.setText("笔刷·" + freeCanvas.getBrushStyle().label);
        freeSizeBtn.setText("尺寸");
        List<PaintCanvasView.Layer> fLayers = freeCanvas.getLayers();
        PaintCanvasView.Layer fActL = freeCanvas.getActiveLayer();
        freeLayersBtn.setText(fActL != null
                ? ("图层 " + (freeCanvas.getActiveLayerIndex() + 1) + "/" + fLayers.size())
                : "图层 1/1");

        int fCol = freeCanvas.getBrushColor();
        int swInt = Math.round(freeCanvas.getStrokeWidth());
        int opPct = freeCanvas.getOpacityPercent();

        syncingSliders = true;
        sizeSeekBar.setProgress(Math.max(0, Math.min(58, swInt - 2)));
        opacitySeekBar.setProgress(Math.max(0, Math.min(90, opPct - 10)));
        syncingSliders = false;

        sizeLabel.setText("粗细 " + swInt + "px");
        opacityLabel.setText("透明 " + opPct + "%");

        int dotPx = dp(Math.max(5, Math.min(13, Math.round(swInt * 0.25f + 4))));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dotPx, dotPx);
        dlp.setMargins(dp(2), 0, dp(4), 0);
        sizeDot.setLayoutParams(dlp);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(fActive == PaintCanvasView.Tool.ERASER ? 0xFFE2E8F0 : fCol);
        dotBg.setStroke(dp(1), 0xAAFFFFFF);
        sizeDot.setBackground(dotBg);

        GradientDrawable fSwBg = new GradientDrawable();
        fSwBg.setColor(((Math.round(opPct * 2.55f) & 0xFF) << 24) | (fCol & 0xFFFFFF));
        fSwBg.setStroke(dp(2), 0xFFFFFFFF);
        freeCurrentSwatch.setBackground(fSwBg);
        refreshSwatchGrid(freeColorSwatches, fCol);

        paperBtn.setText(freeCanvas.getPaperMode().label);
        freeUndoBtn.setEnabled(freeCanvas.canUndo());
        freeUndoBtn.setAlpha(freeCanvas.canUndo() ? 1f : 0.38f);
        freeRedoBtn.setEnabled(freeCanvas.canRedo());
        freeRedoBtn.setAlpha(freeCanvas.canRedo() ? 1f : 0.38f);

        // ---- 同步像素画模式控件 ----
        PixelCanvasView.Tool pActive = pixelCanvas.getTool();
        for (Map.Entry<PixelCanvasView.Tool, Button> e : pixelToolButtons.entrySet()) {
            boolean sel = e.getKey() == pActive;
            Button b = e.getValue();
            b.setTextColor(sel ? 0xFF0A1418 : sp.text);
            b.setBackground(PixelArt.pixelButton(this, sp,
                    sel ? 0xFF4CE8B0 : 0xCC1D1A36,
                    sel ? 0xFFFFFFFF : sp.borderStrong(),
                    sel ? 0x44FFFFFF : 0x20FFFFFF, sp.neutralPressed(), true));
        }

        PixelCanvasView.Symmetry sym = pixelCanvas.getSymmetry();
        pxSymBtn.setText(sym.label);
        boolean symOn = sym != PixelCanvasView.Symmetry.NONE;
        pxSymBtn.setTextColor(symOn ? 0xFF1A0918 : sp.accentPink);
        pxSymBtn.setBackground(PixelArt.pixelButton(this, sp,
                symOn ? sp.accentPink : 0xCC26162E,
                symOn ? 0xFFFFFFFF : sp.accentPink,
                0x26FF5CA8, sp.neutralPressed(), true));

        boolean gOn = pixelCanvas.isShowGrid();
        pxGridBtn.setText(gOn ? "网格:开" : "网格:关");
        pxGridBtn.setTextColor(gOn ? sp.accentAlt : sp.textMuted);

        List<PixelCanvasView.PixelLayer> pLayers = pixelCanvas.getLayers();
        pxLayersBtn.setText("层 " + (pixelCanvas.getActiveLayerIndex() + 1) + "/" + pLayers.size());

        int pSz = pixelCanvas.getBrushSize();
        for (int i = 0; i < PIXEL_BRUSH_SIZES.length; i++) {
            boolean sel = PIXEL_BRUSH_SIZES[i] == pSz;
            pxBrushSizeBtns[i].setTextColor(sel ? 0xFF0A1418 : sp.textSecondary());
            pxBrushSizeBtns[i].setBackground(PixelArt.pixelButton(this, sp,
                    sel ? sp.accentAlt : 0xCC1D1A36,
                    sel ? 0xFFFFFFFF : sp.borderStrong(),
                    0x20FFFFFF, sp.neutralPressed(), true));
        }

        int pCol = pixelCanvas.getBrushColor();
        GradientDrawable pSwBg = new GradientDrawable();
        pSwBg.setColor(pCol);
        pSwBg.setStroke(dp(2), 0xFFFFFFFF);
        pxCurrentSwatch.setBackground(pSwBg);
        refreshSwatchGrid(pxColorSwatches, pCol);

        pxUndoBtn.setEnabled(pixelCanvas.canUndo());
        pxUndoBtn.setAlpha(pixelCanvas.canUndo() ? 1f : 0.38f);
        pxRedoBtn.setEnabled(pixelCanvas.canRedo());
        pxRedoBtn.setAlpha(pixelCanvas.canRedo() ? 1f : 0.38f);

        // ---- 右下角状态栏 ----
        if (pixelMode) {
            PixelCanvasView.PixelLayer pl = pixelCanvas.getActiveLayer();
            String ltag = pl != null ? (" · " + pl.name) : "";
            int effGrid = pixelCanvas.getGridWidth() / Math.max(1, pSz);
            hudBadge.setText("像素 128×128 · " + pSz + "px(" + effGrid + "格) · " + pActive.label + ltag);
            if (pixelCanvas.isTransformed()) {
                resetZoomBtn.setText(Math.round(pixelCanvas.getZoomScale() * 100f) + "%");
                resetZoomBtn.setVisibility(View.VISIBLE);
            } else {
                resetZoomBtn.setVisibility(View.GONE);
            }
        } else {
            String toolDesc = fActive == PaintCanvasView.Tool.PEN
                    ? ("画笔(" + freeCanvas.getBrushStyle().label + ")")
                    : fActive.label;
            String ltag = fActL != null ? (" · " + fActL.name) : "";
            hudBadge.setText(toolDesc + " · " + freeCanvas.getCanvasWidth() + "×" + freeCanvas.getCanvasHeight()
                    + " · " + swInt + "px · " + opPct + "%" + ltag);
            if (freeCanvas.isTransformed()) {
                resetZoomBtn.setText(Math.round(freeCanvas.getRelativeZoomPercent()) + "%");
                resetZoomBtn.setVisibility(View.VISIBLE);
            } else {
                resetZoomBtn.setVisibility(View.GONE);
            }
        }
    }

    private void refreshSwatchGrid(View[] swatches, int activeCol) {
        for (int i = 0; i < PALETTE.length; i++) {
            boolean sel = (PALETTE[i] & 0xFFFFFF) == (activeCol & 0xFFFFFF);
            GradientDrawable gd = new GradientDrawable();
            gd.setColor(PALETTE[i]);
            gd.setStroke(dp(sel ? 2 : 1), sel ? 0xFFFFFFFF : 0x55FFFFFF);
            swatches[i].setBackground(gd);
        }
    }

    // =========================================================================
    // 彩色涂鸦拼布像素弹窗系列
    // =========================================================================

    private Dialog buildDoodleDialog(String titleText, View bodyView,
                                     String primaryLabel, int primaryAccent, final Runnable onPrimary,
                                     String closeLabel) {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout frame = new LinearLayout(this);
        frame.setOrientation(LinearLayout.VERTICAL);
        frame.setBackground(PixelArt.paintDoodleDialogFrame(this, sp));
        frame.setPadding(dp(20), dp(18), dp(20), dp(18));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int[] dots = { 0xFFFF6CB2, 0xFFFFE066, 0xFF4CE8FF };
        for (int dc : dots) {
            View sq = new View(this);
            sq.setBackgroundColor(dc);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(7), dp(7));
            slp.setMargins(0, 0, dp(4), 0);
            header.addView(sq, slp);
        }
        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextSize(14.5f);
        title.setTextColor(0xFFF6F7FF);
        UiTheme.applyTypeface(title, sp, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
        tlp.setMargins(dp(4), 0, 0, 0);
        header.addView(title, tlp);
        frame.addView(header, new LinearLayout.LayoutParams(-1, -2));

        View dash = new View(this);
        dash.setBackground(PixelArt.pixelDashedLine(this, sp, 0x6656E0FF));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, dp(4));
        dlp.setMargins(0, dp(10), 0, dp(10));
        frame.addView(dash, dlp);

        frame.addView(bodyView, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(-1, -2);
        flp.setMargins(0, dp(10), 0, 0);

        Button closeBtn = makeActionBtn(closeLabel, sp.textSecondary(), 0xEE1E1A38, sp.borderStrong(),
                v -> dlg.dismiss());
        closeBtn.setPadding(dp(16), 0, dp(16), 0);
        footer.addView(closeBtn, new LinearLayout.LayoutParams(-2, dp(34)));

        if (primaryLabel != null && onPrimary != null) {
            Button okBtn = makeActionBtn(primaryLabel, primaryAccent,
                    sp.softTint(primaryAccent), primaryAccent, v -> {
                        onPrimary.run();
                        dlg.dismiss();
                    });
            okBtn.setPadding(dp(16), 0, dp(16), 0);
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-2, dp(34));
            olp.setMargins(dp(10), 0, 0, 0);
            footer.addView(okBtn, olp);
        }
        frame.addView(footer, flp);

        dlg.setContentView(frame);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.88f);
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = 0.62f;
            w.setAttributes(lp);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        return dlg;
    }

    /** 普通画布尺寸调节弹窗（5 档竖幅/方阵比例 + 自由手动输入宽高，以中心为绝对焦点原分辨率扩裁）。 */
    private void openFreeCanvasSizeDialog() {
        final int curW = freeCanvas.getCanvasWidth();
        final int curH = freeCanvas.getCanvasHeight();
        final int maxW = Math.min(PaintCanvasView.MAX_CANVAS_SIDE, curW * 2);
        final int maxH = Math.min(PaintCanvasView.MAX_CANVAS_SIDE, curH * 2);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        TextView curBadge = new TextView(this);
        curBadge.setText("当前：" + curW + " × " + curH + " px   (单次上限 " + maxW + "×" + maxH + ")");
        curBadge.setGravity(Gravity.CENTER);
        curBadge.setTextSize(12f);
        curBadge.setTextColor(0xFFFFE066);
        UiTheme.applyTypeface(curBadge, sp, true);
        curBadge.setPadding(0, dp(2), 0, dp(6));
        box.addView(curBadge);

        TextView ruleNote = new TextView(this);
        ruleNote.setText("以画布中心为绝对焦点等像素扩裁（绝不拉伸变形）；切换比例仅扩短边、保留完整原画。");
        ruleNote.setTextSize(10.5f);
        ruleNote.setTextColor(sp.textSecondary());
        UiTheme.applyTypeface(ruleNote, sp, false);
        ruleNote.setPadding(0, 0, 0, dp(8));
        box.addView(ruleNote);

        // 手动输入宽高区
        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);

        final EditText wInput = makeSizeInput(curW, "宽W输入框");
        final EditText hInput = makeSizeInput(curH, "高H输入框");

        TextView wLbl = new TextView(this);
        wLbl.setText("宽 ");
        wLbl.setTextSize(12f);
        wLbl.setTextColor(sp.textSecondary());
        UiTheme.applyTypeface(wLbl, sp, true);
        inputRow.addView(wLbl);
        inputRow.addView(wInput, new LinearLayout.LayoutParams(0, dp(36), 1f));

        TextView xLbl = new TextView(this);
        xLbl.setText("  ×  高 ");
        xLbl.setTextSize(12f);
        xLbl.setTextColor(sp.textSecondary());
        UiTheme.applyTypeface(xLbl, sp, true);
        inputRow.addView(xLbl);
        inputRow.addView(hInput, new LinearLayout.LayoutParams(0, dp(36), 1f));

        LinearLayout.LayoutParams irLp = new LinearLayout.LayoutParams(-1, -2);
        irLp.setMargins(0, 0, 0, dp(10));
        box.addView(inputRow, irLp);

        // 5 档比例预设：16:25 / 9:16 / 3:4 / 1:2 / 1:1
        TextView ratioHdr = new TextView(this);
        ratioHdr.setText("快捷画幅比例（点击自动按当前尺寸中心扩展）：");
        ratioHdr.setTextSize(10.5f);
        ratioHdr.setTextColor(sp.textSecondary());
        UiTheme.applyTypeface(ratioHdr, sp, false);
        ratioHdr.setPadding(0, 0, 0, dp(6));
        box.addView(ratioHdr);

        LinearLayout rRow1 = new LinearLayout(this);
        rRow1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout rRow2 = new LinearLayout(this);
        rRow2.setOrientation(LinearLayout.HORIZONTAL);

        for (int i = 0; i < RATIO_PRESETS.length; i++) {
            final int rw = RATIO_PRESETS[i][0];
            final int rh = RATIO_PRESETS[i][1];
            final int[] target = freeCanvas.computeRatioTargetSize(rw, rh);
            String label = rw + ":" + rh;
            Button rb = makeActionBtn(label, sp.accentAlt, 0xEE1A1732, sp.accentAlt, v -> {
                wInput.setText(String.valueOf(target[0]));
                hInput.setText(String.valueOf(target[1]));
            });
            rb.setTextSize(11f);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, dp(34), 1f);
            rlp.setMargins(dp(3), 0, dp(3), 0);
            if (i < 3) rRow1.addView(rb, rlp);
            else rRow2.addView(rb, rlp);
        }
        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(-1, -2);
        r1Lp.setMargins(0, 0, 0, dp(6));
        box.addView(rRow1, r1Lp);
        box.addView(rRow2, new LinearLayout.LayoutParams(-1, -2));

        buildDoodleDialog("画布尺寸（中心扩裁）", box, "应用尺寸", 0xFF4CE8B0, () -> {
            int reqW = parseIntOr(wInput.getText().toString(), curW);
            int reqH = parseIntOr(hInput.getText().toString(), curH);
            int[] clamped = freeCanvas.clampSingleStepSize(reqW, reqH);
            boolean hitCap = clamped[0] != reqW || clamped[1] != reqH;
            freeCanvas.resizeCanvasCentered(clamped[0], clamped[1]);
            String msg = "画布已调整为 " + clamped[0] + "×" + clamped[1];
            if (hitCap) msg += "（单次最多扩至 2 倍）";
            Toast.makeText(PaintActivity.this, msg, Toast.LENGTH_SHORT).show();
        }, "取消").show();
    }

    private EditText makeSizeInput(int initVal, String desc) {
        EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setSingleLine(true);
        et.setGravity(Gravity.CENTER);
        et.setText(String.valueOf(initVal));
        et.setTextSize(13f);
        et.setTextColor(0xFFF6F7FF);
        UiTheme.applyTypeface(et, sp, true);
        et.setContentDescription(desc);
        et.setPadding(dp(6), dp(2), dp(6), dp(2));
        et.setBackground(PixelArt.pixelCard(this, sp, 0xEE141128, sp.accentAlt, sp.accentAlt));
        return et;
    }

    private static int parseIntOr(String s, int fallback) {
        try {
            return Integer.parseInt(s == null ? "" : s.trim());
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private SeekBar addBoundSliderRow(LinearLayout parent, String label, int max, int init, final IntConsumer onChange) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(12f);
        tv.setTextColor(sp.textSecondary());
        UiTheme.applyTypeface(tv, sp, true);
        row.addView(tv, new LinearLayout.LayoutParams(dp(56), -2));

        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(Math.max(0, Math.min(max, init)));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (fromUser) onChange.accept(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        row.addView(sb, new LinearLayout.LayoutParams(0, -2, 1f));
        parent.addView(row);
        return sb;
    }

    private void openBrushStyleDialog() {
        final PaintCanvasView.BrushStyle[] styles = PaintCanvasView.BrushStyle.values();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        final Dialog[] dlgRef = new Dialog[1];
        PaintCanvasView.BrushStyle current = freeCanvas.getBrushStyle();
        int[] rowAccents = { 0xFF4CE8FF, 0xFFFFE066, 0xFFFF6CB2, 0xFF4CE8B0, 0xFF66B2FF, 0xFFA882FF };

        for (int i = 0; i < styles.length; i++) {
            final PaintCanvasView.BrushStyle s = styles[i];
            int accent = rowAccents[i % rowAccents.length];
            boolean sel = s == current && freeCanvas.getTool() == PaintCanvasView.Tool.PEN;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            row.setBackground(PixelArt.pixelCard(this, sp,
                    sel ? 0xFF1F2B46 : 0xEE18152D,
                    sel ? accent : sp.borderStrong(), accent));
            row.setOnClickListener(v -> {
                freeCanvas.setBrushStyle(s);
                if (dlgRef[0] != null) dlgRef[0].dismiss();
            });

            BrushSampleView sample = new BrushSampleView(this, s, accent);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(44), dp(24));
            slp.setMargins(0, 0, dp(10), 0);
            row.addView(sample, slp);

            LinearLayout txtCol = new LinearLayout(this);
            txtCol.setOrientation(LinearLayout.VERTICAL);
            TextView name = new TextView(this);
            name.setText((sel ? "▸ " : "") + s.label);
            name.setTextSize(13f);
            name.setTextColor(sel ? accent : sp.text);
            UiTheme.applyTypeface(name, sp, true);
            txtCol.addView(name);

            TextView desc = new TextView(this);
            desc.setText(s.desc);
            desc.setTextSize(10.5f);
            desc.setTextColor(sp.textSecondary());
            UiTheme.applyTypeface(desc, sp, false);
            txtCol.addView(desc);

            row.addView(txtCol, new LinearLayout.LayoutParams(0, -2, 1f));

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.setMargins(0, 0, 0, dp(6));
            box.addView(row, rlp);
        }

        dlgRef[0] = buildDoodleDialog("画笔样式 · 笔刷盒", box, null, 0, null, "关闭");
        dlgRef[0].show();
    }

    private static final class BrushSampleView extends View {
        private final PaintCanvasView.BrushStyle style;
        private final int color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        BrushSampleView(Activity ctx, PaintCanvasView.BrushStyle style, int color) {
            super(ctx);
            this.style = style;
            this.color = color;
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cy = h * 0.52f;
            p.reset();
            p.setAntiAlias(true);
            if (style == PaintCanvasView.BrushStyle.ROUND) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(h * 0.24f);
                p.setColor(color);
                Path path = new Path();
                path.moveTo(w * 0.1f, cy + h * 0.14f);
                path.quadTo(w * 0.5f, cy - h * 0.34f, w * 0.9f, cy + h * 0.10f);
                c.drawPath(path, p);
            } else if (style == PaintCanvasView.BrushStyle.FLAT) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(color);
                Path ribbon = new Path();
                ribbon.moveTo(w * 0.12f, h * 0.68f);
                ribbon.lineTo(w * 0.24f, h * 0.32f);
                ribbon.lineTo(w * 0.88f, h * 0.28f);
                ribbon.lineTo(w * 0.76f, h * 0.64f);
                ribbon.close();
                c.drawPath(ribbon, p);
            } else if (style == PaintCanvasView.BrushStyle.AIRBRUSH) {
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 42; i++) {
                    int hash = (i * 0x9E3779B1) & 0x7fffffff;
                    float x = w * (0.12f + (hash % 76) / 100f);
                    float dy = (((hash >> 8) % 100) / 100f - 0.5f) * h * 0.72f;
                    int a = Math.max(40, 200 - (int) (Math.abs(dy) / (h * 0.4f) * 140));
                    p.setColor((a << 24) | (color & 0xFFFFFF));
                    c.drawCircle(x, cy + dy, Math.max(1.5f, h * 0.08f), p);
                }
            } else if (style == PaintCanvasView.BrushStyle.CRAYON) {
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 36; i++) {
                    int hash = (i * 1103515245 + 12345) & 0x7fffffff;
                    float x = w * (0.10f + (i / 36f) * 0.80f);
                    float dy = (((hash >> 6) % 100) / 100f - 0.5f) * h * 0.36f;
                    p.setColor(((160 + (hash % 90)) << 24) | (color & 0xFFFFFF));
                    float s = Math.max(2f, h * 0.14f);
                    c.drawRect(x, cy + dy - s * 0.5f, x + s, cy + dy + s * 0.5f, p);
                }
            } else if (style == PaintCanvasView.BrushStyle.WATERCOLOR) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setColor((0x55 << 24) | (color & 0xFFFFFF));
                p.setStrokeWidth(h * 0.52f);
                c.drawLine(w * 0.14f, cy, w * 0.86f, cy, p);
                p.setColor((0xA8 << 24) | (color & 0xFFFFFF));
                p.setStrokeWidth(h * 0.30f);
                c.drawLine(w * 0.16f, cy, w * 0.84f, cy, p);
            } else if (style == PaintCanvasView.BrushStyle.STARDUST) {
                p.setStyle(Paint.Style.FILL);
                float[][] pts = { {0.22f, 0.55f, 0.28f}, {0.52f, 0.38f, 0.34f}, {0.80f, 0.60f, 0.24f} };
                for (float[] pt : pts) {
                    float sx = w * pt[0], sy = h * pt[1], r = h * pt[2];
                    Path st = new Path();
                    st.moveTo(sx, sy - r);
                    st.lineTo(sx + r * 0.28f, sy - r * 0.28f);
                    st.lineTo(sx + r, sy);
                    st.lineTo(sx + r * 0.28f, sy + r * 0.28f);
                    st.lineTo(sx, sy + r);
                    st.lineTo(sx - r * 0.28f, sy + r * 0.28f);
                    st.lineTo(sx - r, sy);
                    st.lineTo(sx - r * 0.28f, sy - r * 0.28f);
                    st.close();
                    p.setColor(color);
                    c.drawPath(st, p);
                    p.setColor(0xEEFFFFFF);
                    c.drawCircle(sx, sy, Math.max(1.5f, r * 0.22f), p);
                }
            }
        }
    }

    private void openFreeLayersDialog() {
        final LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        Runnable[] rebuildRef = new Runnable[1];
        rebuildRef[0] = () -> {
            wrap.removeAllViews();
            List<PaintCanvasView.Layer> list = freeCanvas.getLayers();
            int activeIdx = freeCanvas.getActiveLayerIndex();
            for (int i = list.size() - 1; i >= 0; i--) {
                final int idx = i;
                final PaintCanvasView.Layer l = list.get(i);
                wrap.addView(buildLayerRow(l.name, l.bitmap, l.visible, idx == activeIdx,
                        freeCanvas.getPaperMode().bgColor, false,
                        idx < list.size() - 1, idx > 0, list.size() > 1,
                        () -> { freeCanvas.selectLayer(idx); rebuildRef[0].run(); },
                        () -> { freeCanvas.toggleLayerVisible(idx); rebuildRef[0].run(); },
                        () -> { freeCanvas.moveLayer(idx, idx + 1); rebuildRef[0].run(); },
                        () -> { freeCanvas.moveLayer(idx, idx - 1); rebuildRef[0].run(); },
                        () -> { freeCanvas.deleteLayer(idx); rebuildRef[0].run(); }));
            }
            addNewLayerButton(wrap, list.size() < PaintCanvasView.MAX_LAYERS, PaintCanvasView.MAX_LAYERS,
                    () -> { freeCanvas.addLayer(); rebuildRef[0].run(); });
        };
        rebuildRef[0].run();
        buildDoodleDialog("图层管理（最多 " + PaintCanvasView.MAX_LAYERS + " 层）",
                wrap, null, 0, null, "完成").show();
    }

    private void openPixelLayersDialog() {
        final LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        Runnable[] rebuildRef = new Runnable[1];
        rebuildRef[0] = () -> {
            wrap.removeAllViews();
            List<PixelCanvasView.PixelLayer> list = pixelCanvas.getLayers();
            int activeIdx = pixelCanvas.getActiveLayerIndex();
            for (int i = list.size() - 1; i >= 0; i--) {
                final int idx = i;
                final PixelCanvasView.PixelLayer l = list.get(i);
                wrap.addView(buildLayerRow(l.name, l.bitmap, l.visible, idx == activeIdx,
                        0xFF19162E, true,
                        idx < list.size() - 1, idx > 0, list.size() > 1,
                        () -> { pixelCanvas.selectLayer(idx); rebuildRef[0].run(); },
                        () -> { pixelCanvas.toggleLayerVisible(idx); rebuildRef[0].run(); },
                        () -> { pixelCanvas.moveLayer(idx, idx + 1); rebuildRef[0].run(); },
                        () -> { pixelCanvas.moveLayer(idx, idx - 1); rebuildRef[0].run(); },
                        () -> { pixelCanvas.deleteLayer(idx); rebuildRef[0].run(); }));
            }
            addNewLayerButton(wrap, list.size() < PixelCanvasView.MAX_LAYERS, PixelCanvasView.MAX_LAYERS,
                    () -> { pixelCanvas.addLayer(); rebuildRef[0].run(); });
        };
        rebuildRef[0].run();
        buildDoodleDialog("像素图层（最多 " + PixelCanvasView.MAX_LAYERS + " 层）",
                wrap, null, 0, null, "完成").show();
    }

    private View buildLayerRow(String layerName, Bitmap bmp, boolean visible, boolean isSel,
                               int thumbBg, boolean nearestThumb,
                               boolean canUp, boolean canDn, boolean canDel,
                               Runnable onSelect, Runnable onVis, Runnable onUp, Runnable onDn, Runnable onDel) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), dp(7), dp(8), dp(7));
        row.setBackground(PixelArt.pixelCard(this, sp,
                isSel ? 0xFF1D2A42 : 0xEE171429,
                isSel ? sp.accentAlt : sp.borderStrong(),
                isSel ? sp.accentAlt : sp.accent));
        row.setOnClickListener(v -> onSelect.run());

        ImageView thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
        thumb.setBackgroundColor(thumbBg);
        if (nearestThumb && bmp != null) {
            BitmapDrawable bd = new BitmapDrawable(getResources(), bmp);
            bd.setFilterBitmap(false);
            bd.setAntiAlias(false);
            thumb.setImageDrawable(bd);
        } else {
            thumb.setImageBitmap(bmp);
        }
        thumb.setAlpha(visible ? 1f : 0.3f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(34), dp(38));
        tlp.setMargins(0, 0, dp(10), 0);
        row.addView(thumb, tlp);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText(layerName + (isSel ? "  ● 当前" : ""));
        title.setTextSize(12.5f);
        title.setTextColor(isSel ? sp.accentAlt : sp.text);
        UiTheme.applyTypeface(title, sp, true);
        info.addView(title);

        TextView sub = new TextView(this);
        sub.setText(visible ? "可见" : "已隐藏");
        sub.setTextSize(10f);
        sub.setTextColor(visible ? sp.ok : sp.textMuted);
        UiTheme.applyTypeface(sub, sp, false);
        info.addView(sub);
        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

        Button visBtn = makeActionBtn(visible ? "显" : "隐",
                visible ? sp.ok : sp.textMuted,
                0xCC1E1A38, visible ? sp.ok : sp.borderStrong(), v -> onVis.run());
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(dp(34), dp(30));
        vlp.setMargins(dp(4), 0, 0, 0);
        row.addView(visBtn, vlp);

        Button upBtn = makeActionBtn("↑", sp.text, 0xCC1E1A38, sp.borderStrong(), v -> onUp.run());
        upBtn.setEnabled(canUp);
        upBtn.setAlpha(canUp ? 1f : 0.32f);
        LinearLayout.LayoutParams uplp = new LinearLayout.LayoutParams(dp(30), dp(30));
        uplp.setMargins(dp(4), 0, 0, 0);
        row.addView(upBtn, uplp);

        Button dnBtn = makeActionBtn("↓", sp.text, 0xCC1E1A38, sp.borderStrong(), v -> onDn.run());
        dnBtn.setEnabled(canDn);
        dnBtn.setAlpha(canDn ? 1f : 0.32f);
        LinearLayout.LayoutParams dnlp = new LinearLayout.LayoutParams(dp(30), dp(30));
        dnlp.setMargins(dp(4), 0, 0, 0);
        row.addView(dnBtn, dnlp);

        Button delBtn = makeActionBtn("✕", sp.err, sp.softTint(sp.err), sp.err, v -> onDel.run());
        delBtn.setEnabled(canDel);
        delBtn.setAlpha(canDel ? 1f : 0.3f);
        LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(dp(30), dp(30));
        delLp.setMargins(dp(4), 0, 0, 0);
        row.addView(delBtn, delLp);

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.setMargins(0, 0, 0, dp(6));
        row.setLayoutParams(rlp);
        return row;
    }

    private void addNewLayerButton(LinearLayout wrap, boolean canAdd, int max, Runnable onAdd) {
        Button addBtn = makeActionBtn(canAdd ? "＋ 新建图层" : "已达图层上限 (" + max + ")",
                canAdd ? sp.accentAlt : sp.textMuted,
                canAdd ? sp.softTint(sp.accentAlt) : 0xCC1A1730,
                canAdd ? sp.accentAlt : sp.borderStrong(),
                v -> onAdd.run());
        addBtn.setEnabled(canAdd);
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(-1, dp(36));
        addLp.setMargins(0, dp(4), 0, 0);
        wrap.addView(addBtn, addLp);
    }

    private void openCustomColorDialog() {
        final float[] hsv = new float[3];
        Color.colorToHSV(pixelMode ? pixelCanvas.getBrushColor() : freeCanvas.getBrushColor(), hsv);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        final View preview = new View(this);
        final TextView hexTv = new TextView(this);
        hexTv.setGravity(Gravity.CENTER);
        hexTv.setTextSize(13f);
        hexTv.setTextColor(sp.text);
        UiTheme.applyTypeface(hexTv, sp, true);
        hexTv.setPadding(0, dp(6), 0, dp(10));

        Runnable refreshPreview = () -> {
            int c = Color.HSVToColor(hsv);
            GradientDrawable gd = new GradientDrawable();
            gd.setColor(c);
            gd.setStroke(dp(2), 0xFFFFFFFF);
            preview.setBackground(gd);
            hexTv.setText(String.format("#%06X", c & 0xFFFFFF));
        };

        box.addView(preview, new LinearLayout.LayoutParams(-1, dp(42)));
        box.addView(hexTv);

        addBoundSliderRow(box, "色相 H", 360, Math.round(hsv[0]), v -> {
            hsv[0] = v;
            refreshPreview.run();
        });
        addBoundSliderRow(box, "饱和 S", 100, Math.round(hsv[1] * 100f), v -> {
            hsv[1] = v / 100f;
            refreshPreview.run();
        });
        addBoundSliderRow(box, "明度 V", 100, Math.round(hsv[2] * 100f), v -> {
            hsv[2] = v / 100f;
            refreshPreview.run();
        });
        refreshPreview.run();

        buildDoodleDialog("自定义调色盘", box, "应用颜色", sp.accentAlt, () -> {
            int chosen = Color.HSVToColor(hsv);
            if (pixelMode) {
                pixelCanvas.setBrushColor(chosen);
                if (pixelCanvas.getTool() == PixelCanvasView.Tool.ERASER
                        || pixelCanvas.getTool() == PixelCanvasView.Tool.EYEDROPPER) {
                    pixelCanvas.setTool(PixelCanvasView.Tool.PENCIL);
                }
            } else {
                freeCanvas.setBrushColor(chosen);
                if (freeCanvas.getTool() == PaintCanvasView.Tool.ERASER
                        || freeCanvas.getTool() == PaintCanvasView.Tool.EYEDROPPER) {
                    freeCanvas.setTool(PaintCanvasView.Tool.PEN);
                }
            }
        }, "取消").show();
    }

    private interface IntConsumer { void accept(int v); }

    private void confirmClear() {
        String name;
        if (pixelMode) {
            PixelCanvasView.PixelLayer pl = pixelCanvas.getActiveLayer();
            name = pl != null ? pl.name : "当前像素层";
        } else {
            PaintCanvasView.Layer fl = freeCanvas.getActiveLayer();
            name = fl != null ? fl.name : "当前图层";
        }
        TextView msg = new TextView(this);
        msg.setText("仅清空当前选中图层（点「撤销」仍可立刻找回）。");
        msg.setTextSize(13f);
        msg.setTextColor(sp.textSecondary());
        UiTheme.applyTypeface(msg, sp, false);
        msg.setPadding(dp(4), dp(4), dp(4), dp(8));
        buildDoodleDialog("清空 " + name + "？", msg, "清空", sp.err, () -> {
            if (pixelMode) pixelCanvas.clearActiveLayer();
            else freeCanvas.clearActiveLayer();
        }, "取消").show();
    }

    /** 从画篓子打开已有画作，无损恢复全部透明图层、画布尺寸、画纸与模式。 */
    private void loadExistingArtwork(String artId) {
        android.util.Log.i("Paint", "loadExisting artId=[" + artId + "]");
        PaintStore.ArtEntry e = PaintStore.findById(this, artId);
        android.util.Log.i("Paint", "loadExisting found=" + (e != null) + " auto=" + (e != null && e.auto));
        if (e == null) return;
        editingArtId = e.id;
        serial = e.serial;
        readOnlyAuto = e.auto;
        autoArtId = null;
        for (PaintStore.ArtEntry a : PaintStore.listAll(this)) {
            if (a.auto && a.serial == serial) { autoArtId = a.id; break; }
        }
        if (e.pixelMode) {
            if (!pixelMode) togglePixelMode();
            java.util.List<PixelCanvasView.PixelLayer> loaded = new java.util.ArrayList<>();
            for (PaintStore.LayerMeta lm : e.layers) {
                Bitmap b = PaintStore.loadLayerBitmap(this, e.id, lm.fileName);
                loaded.add(PixelCanvasView.createLoadedLayer(lm.id, lm.name, lm.visible, b, e.width, e.height));
                if (b != null && !b.isRecycled()) b.recycle();
            }
            pixelCanvas.loadArtwork(e.width, e.height, loaded, e.activeLayerIndex);
        } else {
            if (pixelMode) togglePixelMode();
            PaintCanvasView.PaperMode pm = PaintCanvasView.PaperMode.DARK;
            try { pm = PaintCanvasView.PaperMode.valueOf(e.paperMode); } catch (Throwable ignored) { }
            java.util.List<PaintCanvasView.Layer> loaded = new java.util.ArrayList<>();
            for (PaintStore.LayerMeta lm : e.layers) {
                Bitmap b = PaintStore.loadLayerBitmap(this, e.id, lm.fileName);
                loaded.add(PaintCanvasView.createLoadedLayer(lm.id, lm.name, lm.visible, b, e.width, e.height));
                if (b != null && !b.isRecycled()) b.recycle();
            }
            freeCanvas.loadArtwork(e.width, e.height, pm, loaded, e.activeLayerIndex);
        }
        syncControlStates();
            applyReadOnlyIfNeeded();   // 加载完才知道是不是 AUTO
    }

    /** 一张画当前的全部可存内容（正式保存与 AUTO 快照共用）。 */
    private static final class Snapshot {
        int w, h, activeIdx;
        String paper;
        Bitmap thumb;
        java.util.List<PaintStore.LayerSaveData> layers;
    }

    private Snapshot grabSnapshot() {
        Snapshot sp2 = new Snapshot();
        sp2.layers = new java.util.ArrayList<>();
        if (pixelMode) {
            sp2.w = pixelCanvas.getGridWidth();
            sp2.h = pixelCanvas.getGridHeight();
            sp2.activeIdx = pixelCanvas.getActiveLayerIndex();
            sp2.paper = "DARK";
            sp2.thumb = pixelCanvas.exportCompositeBitmap(2);
            for (PixelCanvasView.PixelLayer l : pixelCanvas.getLayers()) {
                sp2.layers.add(new PaintStore.LayerSaveData(l.id, l.name, l.visible, l.bitmap));
            }
        } else {
            sp2.w = freeCanvas.getCanvasWidth();
            sp2.h = freeCanvas.getCanvasHeight();
            sp2.activeIdx = freeCanvas.getActiveLayerIndex();
            sp2.paper = freeCanvas.getPaperMode().name();
            Bitmap full = freeCanvas.exportCompositeBitmap();
            float scale = Math.min(1f, 360f / Math.max(sp2.w, sp2.h));
            sp2.thumb = (scale < 0.99f && full != null)
                    ? Bitmap.createScaledBitmap(full, Math.max(1, Math.round(sp2.w * scale)),
                    Math.max(1, Math.round(sp2.h * scale)), true)
                    : full;
            if (sp2.thumb != full && full != null && !full.isRecycled()) full.recycle();
            for (PaintCanvasView.Layer l : freeCanvas.getLayers()) {
                sp2.layers.add(new PaintStore.LayerSaveData(l.id, l.name, l.visible, l.bitmap));
            }
        }
        return sp2;
    }

    /** 正式保存（点「✓ 保存」）。新画叫「画N」，已有的画保留现名；不弹改名。 */
    private void saveCurrentArtwork() {
        if (serial <= 0) serial = PaintStore.nextSerial(this);
        Snapshot sn = grabSnapshot();
        PaintStore.ArtEntry saved = PaintStore.saveArtworkWithSerial(
                this, editingArtId, serial, pixelMode, sn.w, sn.h, sn.paper, sn.thumb,
                sn.layers, sn.activeIdx);
        if (sn.thumb != null && !sn.thumb.isRecycled()) sn.thumb.recycle();
        if (saved == null) {
            // 2026-11-27：原来写盘失败会静默吞掉（甚至崩），用户以为存上了。现在如实说。
            Toast.makeText(this, "保存失败：写盘没成功（存储满了或被系统拒了），画还在，再试一次",
                    Toast.LENGTH_LONG).show();
            return;
        }
        editingArtId = saved.id;
        if (saved.serial > 0) serial = saved.serial;
        if (pixelMode) pixelCanvas.markSaved();
        else freeCanvas.markSaved();
        String bucketCn = PaintStore.BUCKET_FINAL.equals(saved.bucket) ? "成品" : "草稿";
        Toast.makeText(this, "已保存到画篓子 · " + bucketCn + "（" + saved.title + "）",
                Toast.LENGTH_SHORT).show();
    }

    /**
     * AUTO 定时快照（30 秒一次；切后台/按 HOME 也存一次）。
     *
     * <p>用户 2026-11-27 的规矩：AUTO **与正式画分开**，名字「画N-AUTO」；正式保存不会覆盖它。
     * 所以这里**不调 markSaved()** —— 画布仍然是"有未保存改动"，正式保存那一步不受影响。
     */
    private void saveAutoSnapshot() {
        if (serial <= 0) serial = PaintStore.nextSerial(this);
        Snapshot sn = grabSnapshot();
        PaintStore.ArtEntry saved = PaintStore.saveAutoSnapshot(
                this, autoArtId, serial, pixelMode, sn.w, sn.h, sn.paper, sn.thumb,
                sn.layers, sn.activeIdx);
        if (sn.thumb != null && !sn.thumb.isRecycled()) sn.thumb.recycle();
        if (saved != null) {
            autoArtId = saved.id;
            android.util.Log.i("Paint", "AUTO saved id=" + saved.id + " title=" + saved.title);
        } else {
            android.util.Log.i("Paint", "AUTO save failed");
        }
    }

    @Override protected void onResume() {
        super.onResume();
        ui.removeCallbacks(autoTicker);
        ui.postDelayed(autoTicker, AUTO_INTERVAL_MS);
    }

    /** 每 30 秒一次 AUTO 快照（只在有未保存改动时写）。 */
    private final Runnable autoTicker = new Runnable() {
        @Override public void run() {
            if (isFinishing()) return;
        ui.removeCallbacks(autoTicker);
            boolean dirty = (freeCanvas != null && freeCanvas.hasContent())
                    || (pixelCanvas != null && pixelCanvas.hasContent());
            if (dirty) saveAutoSnapshot();
            ui.postDelayed(this, AUTO_INTERVAL_MS);
        }
    };

    /**
     * 大退/切后台自动存草稿（2026-11-27 用户问："大退软件能自动保存吗？"）。
     *
     * <p>能救的：从最近任务划掉、切到别的 App、锁屏 —— 这些都会走 onPause。
     * <p>救不了的：系统强杀、断电、崩溃 —— 强杀不给回调，任何 App 都做不到。
     * <p>**显式点「退出」时不会自动存**（isFinishing()==true），因为那时用户已经明确选择"不保存"。
     */
    @Override protected void onPause() {
        super.onPause();
        if (isFinishing()) return;
        boolean dirty = (freeCanvas != null && freeCanvas.hasContent())
                || (pixelCanvas != null && pixelCanvas.hasContent());
        if (!dirty) return;
        try {
            saveAutoSnapshot();        // 2026-11-27：切后台/划掉存 AUTO，不覆盖正式画
            android.util.Log.i("Paint", "onPause AUTO ok artId=" + autoArtId);
        } catch (Throwable t) {
            android.util.Log.i("Paint", "onPause AUTO failed: " + t);
        }
    }

    /**
     * AUTO 临时存档只读（2026-11-27 用户定义）：
     * 能看不能画；按「存为正式画」把它转正成同画号的正式画，转正后 AUTO 被删掉，不留子孙。
     */
    private void applyReadOnlyIfNeeded() {
        android.util.Log.i("Paint", "readOnlyCheck readOnly=" + readOnlyAuto
                + " editingArtId=" + editingArtId + " serial=" + serial);
        if (!readOnlyAuto) return;
        android.view.View.OnTouchListener swallow = (v, ev) -> true;   // 吃掉画布上的手指
        if (freeCanvas != null) freeCanvas.setOnTouchListener(swallow);
        if (pixelCanvas != null) pixelCanvas.setOnTouchListener(swallow);
        ui.removeCallbacks(autoTicker);      // 只读不该再产生新的 AUTO
        saveBtn.setText("存为正式画");
        saveBtn.setOnClickListener(v -> promoteMyAuto(false));
        Toast.makeText(this, "这是 AUTO 临时存档（只读）。点「存为正式画」把它转正。",
                Toast.LENGTH_LONG).show();
    }

    /** AUTO → 正式画。先探一次；若正式画更新，弹警告让用户决定。 */
    private void promoteMyAuto(boolean force) {
        int r = PaintStore.promoteAuto(this, editingArtId, force);
        if (r == PaintStore.PROMOTE_OK) {
            Toast.makeText(this, "已转正为正式画，AUTO 已清理", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        if (r == PaintStore.PROMOTE_NEWER) {
            TextView msg = new TextView(this);
            msg.setText("「画" + serial + "」的更新时间比这份 AUTO 更晚。\n"
                    + "转正会用 AUTO 的内容覆盖它，确定吗？");
            msg.setTextSize(13f);
            msg.setTextColor(sp.textSecondary());
            UiTheme.applyTypeface(msg, sp, false);
            msg.setPadding(dp(4), dp(4), dp(4), dp(8));
            buildDoodleDialog("覆盖更新的那幅画？", msg, "覆盖", sp.err,
                    () -> promoteMyAuto(true), "取消").show();
            return;
        }
        Toast.makeText(this, "转正失败：写盘没成功，AUTO 还在，再试一次", Toast.LENGTH_LONG).show();
    }

    private void handleExit() {
        if (!freeCanvas.hasContent() && !pixelCanvas.hasContent()) {
            finish();
            return;
        }
        TextView msg = new TextView(this);
        msg.setText("当前画作暂未保存，确认返回工具桌面吗？");
        msg.setTextSize(13f);
        msg.setTextColor(sp.textSecondary());
        UiTheme.applyTypeface(msg, sp, false);
        msg.setPadding(dp(4), dp(4), dp(4), dp(8));
        buildDoodleDialog("离开画板？", msg, "退出画板", sp.err, this::finish, "继续画").show();
    }

    @Override public void onBackPressed() {
        handleExit();
    }

    private TextView makeSectionHeader(String txt) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextSize(9f);
        tv.setTextColor(sp.textMuted);
        UiTheme.applyTypeface(tv, sp, true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, dp(1), 0, dp(3));
        return tv;
    }

    private View makeDivider() {
        View v = new View(this);
        v.setBackgroundColor(0x33FFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(64), Math.max(1, dp(1)));
        lp.setMargins(0, dp(4), 0, dp(4));
        v.setLayoutParams(lp);
        return v;
    }

    private Button makeRailToolBtn(String icon, String label, View.OnClickListener onClick) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setText(icon + "\n" + label);
        b.setTextSize(9.5f);
        b.setLineSpacing(dp(1), 0.96f);
        UiTheme.applyTypeface(b, sp, true);
        b.setPadding(0, dp(1), 0, dp(1));
        b.setContentDescription(label);
        b.setOnClickListener(onClick);
        return b;
    }

    private Button makeActionBtn(String text, int textCol, int fillCol, int borderCol, View.OnClickListener onClick) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setText(text);
        b.setTextSize(10f);
        b.setSingleLine(true);
        b.setTextColor(textCol);
        UiTheme.applyTypeface(b, sp, true);
        b.setPadding(dp(2), 0, dp(2), 0);
        b.setBackground(PixelArt.pixelButton(this, sp,
                fillCol, borderCol, SkinPack.withAlpha(borderCol, 0x26), sp.neutralPressed(), true));
        b.setOnClickListener(onClick);
        return b;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
