package com.ryuulee.memowhale.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/**
 * 备忘鲸独立画板引擎 v3（默认 9:16 竖画幅 + 3 倍灰色不可编辑待定区 + 以绝对中心为焦点的等像素尺寸扩裁）。
 *
 * <p>画布尺寸规范：
 * <ul>
 *   <li>画布外围始终环绕一片长宽均为当前画布 {@code 3×} 的灰色不可编辑待定区（范围 {@code [-W, -H, 2W, 2H]}）；</li>
 *   <li>单次调整尺寸长宽最多扩大至当前尺寸的 {@code 2×}（面积 {@code 4×}），绝不做缩放重采样；</li>
 *   <li>切换比例预设（16:25 / 9:16 / 3:4 / 1:2 / 1:1）时只扩短边不裁画面，手动输小尺寸时以中心为焦点原分辨率居中裁切。</li>
 * </ul>
 */
public class PaintCanvasView extends View {

    public enum Tool {
        PEN("画笔", "✎"),
        FOUNTAIN("钢笔", "✒"),
        PIXEL("像素", "▦"),
        GLOW("荧光", "✦"),
        LINE("直线", "╱"),
        RECT("矩形", "▭"),
        CIRCLE("圆形", "◯"),
        FILL("填色", "▧"),
        EYEDROPPER("吸管", "◎"),
        ERASER("橡皮", "⌫");

        public final String label;
        public final String icon;
        Tool(String label, String icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    public enum BrushStyle {
        ROUND("圆头", "顺滑圆润基础画笔"),
        FLAT("扁头", "40° 斜切马克笔 / 书法扁头"),
        AIRBRUSH("喷枪", "柔和雾化颗粒喷雾"),
        CRAYON("蜡笔", "干擦粗糙肌理蜡笔"),
        WATERCOLOR("水彩", "清透水彩叠色笔触"),
        STARDUST("星尘", "赛博四角星光撒花笔刷");

        public final String label;
        public final String desc;
        BrushStyle(String label, String desc) {
            this.label = label;
            this.desc = desc;
        }
    }

    public enum PaperMode {
        DARK("夜纸", 0xFF141224, false),
        WHITE("白纸", 0xFFFAF8F5, false),
        CREAM("米纸", 0xFFF3EBD6, false),
        GRID("网格", 0xFF151329, true);

        public final String label;
        public final int bgColor;
        public final boolean showGrid;
        PaperMode(String label, int bgColor, boolean showGrid) {
            this.label = label;
            this.bgColor = bgColor;
            this.showGrid = showGrid;
        }

        public PaperMode next() {
            PaperMode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }
    }

    public static final class Layer {
        public final int id;
        public String name;
        public boolean visible = true;
        public Bitmap bitmap;
        public Canvas canvas;

        Layer(int id, String name, int w, int h) {
            this.id = id;
            this.name = name;
            this.bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            this.canvas = new Canvas(this.bitmap);
        }
    }

    public interface Listener {
        void onStateChanged();
        void onColorPicked(int color);
    }

    private static final class UndoPatch {
        final int layerId;
        final int x, y, w, h;
        final int[] before;
        final int[] after;

        UndoPatch(int layerId, int x, int y, int w, int h, int[] before, int[] after) {
            this.layerId = layerId;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.before = before;
            this.after = after;
        }

        long byteSize() {
            return (long) (before.length + after.length) * 4L;
        }
    }

    public static final int DEFAULT_WIDTH = 720;
    public static final int DEFAULT_HEIGHT = 1280; // 默认 9:16 竖画幅
    public static final int MIN_CANVAS_SIDE = 64;
    public static final int MAX_CANVAS_SIDE = 2560;
    public static final int MAX_LAYERS = 5;

    private static final int MAX_UNDO_STEPS = 25;
    private static final long MAX_UNDO_BYTES = 36L * 1024L * 1024L;
    private static final float MIN_REL_ZOOM = 0.30f;
    private static final float MAX_REL_ZOOM = 6.0f;

    private int canvasW = DEFAULT_WIDTH;
    private int canvasH = DEFAULT_HEIGHT;
    private int nextLayerId = 1;
    private final List<Layer> layers = new ArrayList<>();
    private int activeLayerIndex = 0;

    private Bitmap strokeBitmap;
    private Canvas strokeCanvas;
    private Bitmap beforeSnapshot;
    private Canvas beforeCanvas;

    private Tool tool = Tool.PEN;
    private BrushStyle brushStyle = BrushStyle.ROUND;
    private PaperMode paperMode = PaperMode.DARK;
    private int brushColor = 0xFF56E0FF;
    private float strokeWidth = 12f;
    private int brushAlpha = 255;
    private boolean hasDrawnAnything = false;

    private final Paint drawPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pixelPaint = new Paint(0);
    private final Paint eraserPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bmpPaint = new Paint(0);
    private final Paint compositeAlphaPaint = new Paint(0);
    private final Paint gridPaint = new Paint(0);
    private final Paint pasteboardPaint = new Paint(0);
    private final Paint pasteboardBorderPaint = new Paint(0);
    private final Paint maxExpandGuidePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint canvasShadowPaint = new Paint(0);
    private final Paint canvasBorderPaint = new Paint(0);
    private final Random rng = new Random();

    private final Path activePath = new Path();
    private boolean drawingActive = false;
    private boolean strokeMoved = false;
    private boolean usesTempStrokeLayer = false;
    private float startX, startY, lastX, lastY, curX, curY;
    private float fountainPrevW = 10f;
    private long lastMoveMs = 0L;
    private float dirtyMinX, dirtyMinY, dirtyMaxX, dirtyMaxY;

    // 视口适配基准（fitScale 令当前画布四周露出灰色待定区）+ 相对双指缩放与平移
    private float fitScale = 1f;
    private float fitPanX = 0f, fitPanY = 0f;
    private float viewScale = 1f;
    private float panX = 0f, panY = 0f;
    private final Matrix viewMatrix = new Matrix();
    private final Matrix invMatrix = new Matrix();
    private boolean gesturing = false;
    private float prevDist = 1f;
    private float prevMidX = 0f, prevMidY = 0f;
    private boolean viewportInitialized = false;

    private final Deque<UndoPatch> undoStack = new ArrayDeque<>();
    private final Deque<UndoPatch> redoStack = new ArrayDeque<>();
    private long undoBytes = 0L;

    private Listener listener;

    public PaintCanvasView(Context ctx) {
        super(ctx);
        drawPaint.setStyle(Paint.Style.STROKE);
        drawPaint.setStrokeCap(Paint.Cap.ROUND);
        drawPaint.setStrokeJoin(Paint.Join.ROUND);

        pixelPaint.setStyle(Paint.Style.FILL);
        pixelPaint.setAntiAlias(false);
        pixelPaint.setFilterBitmap(false);

        eraserPaint.setStyle(Paint.Style.STROKE);
        eraserPaint.setStrokeCap(Paint.Cap.ROUND);
        eraserPaint.setStrokeJoin(Paint.Join.ROUND);
        eraserPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));

        bmpPaint.setFilterBitmap(false);
        bmpPaint.setAntiAlias(false);

        compositeAlphaPaint.setFilterBitmap(false);
        compositeAlphaPaint.setAntiAlias(false);

        gridPaint.setColor(0x2867E8F9);
        gridPaint.setStrokeWidth(1f);

        // 3× 灰色不可编辑待定区材质
        pasteboardPaint.setColor(0xFF2B2D38);
        pasteboardBorderPaint.setStyle(Paint.Style.STROKE);
        pasteboardBorderPaint.setColor(0x558A90A8);
        pasteboardBorderPaint.setStrokeWidth(2f);

        // 2× 单次最大扩边虚线参考框
        maxExpandGuidePaint.setStyle(Paint.Style.STROKE);
        maxExpandGuidePaint.setColor(0x389CA3BC);
        maxExpandGuidePaint.setStrokeWidth(1.5f);
        maxExpandGuidePaint.setPathEffect(new DashPathEffect(new float[]{ 12f, 10f }, 0f));

        canvasShadowPaint.setColor(0x6606060E);
        canvasBorderPaint.setStyle(Paint.Style.STROKE);
        canvasBorderPaint.setColor(0xCC56E0FF);
        canvasBorderPaint.setStrokeWidth(2.5f);

        initBitmaps(canvasW, canvasH);
    }

    private void initBitmaps(int w, int h) {
        layers.clear();
        nextLayerId = 1;
        strokeBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        strokeCanvas = new Canvas(strokeBitmap);
        beforeSnapshot = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        beforeCanvas = new Canvas(beforeSnapshot);
        int id = nextLayerId++;
        layers.add(new Layer(id, "图层 " + id, w, h));
        activeLayerIndex = 0;
    }

    public void setListener(Listener l) { this.listener = l; }

    public int getCanvasWidth() { return canvasW; }
    public int getCanvasHeight() { return canvasH; }

    /**
     * 按指挥官比例规则计算目标宽高：以中心为焦点、只扩短边、绝不裁切原画，
     * 同时受「单次长宽最多扩大 1 倍（2×）」与硬件安全上限约束。
     */
    public int[] computeRatioTargetSize(int rw, int rh) {
        int newW, newH;
        if ((long) canvasW * rh <= (long) canvasH * rw) {
            newH = canvasH;
            newW = Math.round(canvasH * (float) rw / (float) rh);
        } else {
            newW = canvasW;
            newH = Math.round(canvasW * (float) rh / (float) rw);
        }
        return clampSingleStepSize(newW, newH);
    }

    /** 单次调尺寸范围：最小 64px，最大不超过当前长宽的 2 倍（面积 4 倍）且不超过硬件安全上限。 */
    public int[] clampSingleStepSize(int reqW, int reqH) {
        int maxW = Math.min(MAX_CANVAS_SIDE, canvasW * 2);
        int maxH = Math.min(MAX_CANVAS_SIDE, canvasH * 2);
        int w = Math.max(MIN_CANVAS_SIDE, Math.min(maxW, reqW));
        int h = Math.max(MIN_CANVAS_SIDE, Math.min(maxH, reqH));
        return new int[]{ w, h };
    }

    /**
     * 以画布绝对中心为焦点调整画布尺寸（1:1 原分辨率扩边或居中裁切，绝不缩放像素）。
     */
    public boolean resizeCanvasCentered(int reqW, int reqH) {
        int[] clamped = clampSingleStepSize(reqW, reqH);
        int newW = clamped[0], newH = clamped[1];
        if (newW == canvasW && newH == canvasH) return false;

        int ox = (newW - canvasW) / 2;
        int oy = (newH - canvasH) / 2;

        for (Layer l : layers) {
            Bitmap next = Bitmap.createBitmap(newW, newH, Bitmap.Config.ARGB_8888);
            Canvas nc = new Canvas(next);
            nc.drawBitmap(l.bitmap, ox, oy, bmpPaint);
            l.bitmap.recycle();
            l.bitmap = next;
            l.canvas = nc;
        }

        if (strokeBitmap != null && !strokeBitmap.isRecycled()) strokeBitmap.recycle();
        if (beforeSnapshot != null && !beforeSnapshot.isRecycled()) beforeSnapshot.recycle();
        strokeBitmap = Bitmap.createBitmap(newW, newH, Bitmap.Config.ARGB_8888);
        strokeCanvas = new Canvas(strokeBitmap);
        beforeSnapshot = Bitmap.createBitmap(newW, newH, Bitmap.Config.ARGB_8888);
        beforeCanvas = new Canvas(beforeSnapshot);

        canvasW = newW;
        canvasH = newH;

        undoStack.clear();
        redoStack.clear();
        undoBytes = 0L;

        computeFitTransform();
        resetViewport();
        invalidate();
        notifyState();
        return true;
    }

    public Tool getTool() { return tool; }
    public void setTool(Tool t) {
        if (t != null && t != tool) {
            tool = t;
            notifyState();
        }
    }

    public BrushStyle getBrushStyle() { return brushStyle; }
    public void setBrushStyle(BrushStyle s) {
        if (s != null) {
            brushStyle = s;
            if (tool != Tool.PEN) tool = Tool.PEN;
            notifyState();
        }
    }

    public PaperMode getPaperMode() { return paperMode; }
    public void cyclePaperMode() {
        paperMode = paperMode.next();
        invalidate();
        notifyState();
    }

    public int getBrushColor() { return brushColor; }
    public void setBrushColor(int color) {
        brushColor = (color & 0x00FFFFFF) | 0xFF000000;
        notifyState();
    }

    public float getStrokeWidth() { return strokeWidth; }
    public void setStrokeWidth(float w) {
        strokeWidth = Math.max(2f, Math.min(60f, w));
        notifyState();
    }

    public int getOpacityPercent() {
        return Math.max(10, Math.min(100, Math.round(brushAlpha * 100f / 255f)));
    }

    public void setOpacityPercent(int pct) {
        int clamped = Math.max(10, Math.min(100, pct));
        brushAlpha = Math.max(26, Math.min(255, Math.round(clamped * 255f / 100f)));
        notifyState();
    }

    // ---- 图层管理 ----

    public List<Layer> getLayers() { return layers; }
    public int getActiveLayerIndex() { return activeLayerIndex; }

    public Layer getActiveLayer() {
        if (layers.isEmpty()) return null;
        if (activeLayerIndex < 0 || activeLayerIndex >= layers.size()) {
            activeLayerIndex = layers.size() - 1;
        }
        return layers.get(activeLayerIndex);
    }

    public boolean addLayer() {
        if (layers.size() >= MAX_LAYERS) return false;
        int id = nextLayerId++;
        Layer l = new Layer(id, "图层 " + id, canvasW, canvasH);
        int insertAt = Math.min(layers.size(), activeLayerIndex + 1);
        layers.add(insertAt, l);
        activeLayerIndex = insertAt;
        invalidate();
        notifyState();
        return true;
    }

    public void selectLayer(int index) {
        if (index >= 0 && index < layers.size()) {
            activeLayerIndex = index;
            notifyState();
        }
    }

    public void toggleLayerVisible(int index) {
        if (index >= 0 && index < layers.size()) {
            layers.get(index).visible = !layers.get(index).visible;
            invalidate();
            notifyState();
        }
    }

    public boolean moveLayer(int fromIndex, int toIndex) {
        if (fromIndex < 0 || fromIndex >= layers.size()
                || toIndex < 0 || toIndex >= layers.size()
                || fromIndex == toIndex) return false;
        Layer moved = layers.remove(fromIndex);
        layers.add(toIndex, moved);
        if (activeLayerIndex == fromIndex) activeLayerIndex = toIndex;
        else if (fromIndex < activeLayerIndex && toIndex >= activeLayerIndex) activeLayerIndex--;
        else if (fromIndex > activeLayerIndex && toIndex <= activeLayerIndex) activeLayerIndex++;
        invalidate();
        notifyState();
        return true;
    }

    public boolean deleteLayer(int index) {
        if (layers.size() <= 1 || index < 0 || index >= layers.size()) return false;
        Layer removed = layers.remove(index);
        if (removed.bitmap != null && !removed.bitmap.isRecycled()) removed.bitmap.recycle();
        if (activeLayerIndex >= layers.size()) activeLayerIndex = layers.size() - 1;
        else if (index < activeLayerIndex) activeLayerIndex--;
        invalidate();
        notifyState();
        return true;
    }

    private Layer findLayerById(int id) {
        for (Layer l : layers) {
            if (l.id == id) return l;
        }
        return null;
    }

    // ---- 视口适配与缩放 ----

    public float getRelativeZoomPercent() {
        if (fitScale <= 0.001f) return 100f;
        return (viewScale / fitScale) * 100f;
    }

    public boolean isTransformed() {
        return Math.abs(viewScale - fitScale) > fitScale * 0.03f
                || Math.abs(panX - fitPanX) > 4f
                || Math.abs(panY - fitPanY) > 4f;
    }

    private void computeFitTransform() {
        int vw = getWidth(), vh = getHeight();
        if (vw <= 0 || vh <= 0) return;
        float d = getResources().getDisplayMetrics().density;
        // 留出四周清晰可见的灰色不可编辑待定区，并自然避开左侧工具栏中心
        float padL = 108f * d;
        float padR = 26f * d;
        float padT = 76f * d;
        float padB = 64f * d;
        float availW = Math.max(120f, vw - padL - padR);
        float availH = Math.max(120f, vh - padT - padB);
        fitScale = Math.min(availW / canvasW, availH / canvasH) * 0.90f;
        fitPanX = padL + (availW - canvasW * fitScale) * 0.5f;
        fitPanY = padT + (availH - canvasH * fitScale) * 0.5f;
    }

    public void resetViewport() {
        computeFitTransform();
        viewScale = fitScale;
        panX = fitPanX;
        panY = fitPanY;
        rebuildMatrix();
        invalidate();
        notifyState();
    }

    public boolean canUndo() { return !undoStack.isEmpty(); }
    public boolean canRedo() { return !redoStack.isEmpty(); }
    public boolean hasContent() { return hasDrawnAnything; }
    public void markSaved() { hasDrawnAnything = false; }

    /** 从画篓子无损恢复普通画布的全部透明图层、尺寸与画纸底色。 */
    public void loadArtwork(int w, int h, PaperMode pm, List<Layer> loaded, int activeIdx) {
        int cw = Math.max(MIN_CANVAS_SIDE, Math.min(MAX_CANVAS_SIDE, w));
        int ch = Math.max(MIN_CANVAS_SIDE, Math.min(MAX_CANVAS_SIDE, h));
        for (Layer old : layers) {
            if (old.bitmap != null && !old.bitmap.isRecycled()) old.bitmap.recycle();
        }
        layers.clear();
        if (strokeBitmap != null && !strokeBitmap.isRecycled()) strokeBitmap.recycle();
        if (beforeSnapshot != null && !beforeSnapshot.isRecycled()) beforeSnapshot.recycle();

        canvasW = cw;
        canvasH = ch;
        strokeBitmap = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888);
        strokeCanvas = new Canvas(strokeBitmap);
        beforeSnapshot = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888);
        beforeCanvas = new Canvas(beforeSnapshot);

        if (pm != null) paperMode = pm;
        int maxId = 0;
        if (loaded != null && !loaded.isEmpty()) {
            for (Layer l : loaded) {
                layers.add(l);
                if (l.id > maxId) maxId = l.id;
            }
        } else {
            maxId = 1;
            layers.add(new Layer(1, "图层 1", cw, ch));
        }
        nextLayerId = maxId + 1;
        activeLayerIndex = Math.max(0, Math.min(layers.size() - 1, activeIdx));
        undoStack.clear();
        redoStack.clear();
        undoBytes = 0L;
        hasDrawnAnything = false;
        computeFitTransform();
        resetViewport();
        invalidate();
        notifyState();
    }

    /** 构造携带已有 Bitmap 的图层对象（供 PaintStore 加载恢复）。 */
    public static Layer createLoadedLayer(int id, String name, boolean visible, Bitmap bmp, int w, int h) {
        Layer l = new Layer(id, name, w, h);
        l.visible = visible;
        if (bmp != null) {
            l.canvas.drawBitmap(bmp, 0, 0, null);
        }
        return l;
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;
        computeFitTransform();
        if (!viewportInitialized) {
            viewportInitialized = true;
            viewScale = fitScale;
            panX = fitPanX;
            panY = fitPanY;
            rebuildMatrix();
            notifyState();
        }
    }

    private void rebuildMatrix() {
        viewMatrix.reset();
        viewMatrix.postScale(viewScale, viewScale);
        viewMatrix.postTranslate(panX, panY);
        viewMatrix.invert(invMatrix);
    }

    private float[] screenToCanvas(float sx, float sy) {
        float[] pt = new float[]{ sx, sy };
        invMatrix.mapPoints(pt);
        return pt;
    }

    @Override protected void onDraw(Canvas canvas) {
        // 3× 待定区更外围的深空底色
        canvas.drawColor(0xFF0E0D16);
        if (layers.isEmpty()) return;

        canvas.save();
        canvas.concat(viewMatrix);

        // 1) 始终存在的 3× 灰色不可编辑待定区（长宽各为当前画布 3 倍，与画布绝对同心）
        float pbL = -canvasW;
        float pbT = -canvasH;
        float pbR = canvasW * 2f;
        float pbB = canvasH * 2f;
        canvas.drawRect(pbL, pbT, pbR, pbB, pasteboardPaint);

        // 3× 灰色区域外框线
        pasteboardBorderPaint.setStrokeWidth(Math.max(1.5f, 2f / viewScale));
        canvas.drawRect(pbL, pbT, pbR, pbB, pasteboardBorderPaint);

        // 2× 单次最大扩边参考虚线（提示用户一次最多能扩到这里：面积 4 倍）
        maxExpandGuidePaint.setStrokeWidth(Math.max(1f, 1.5f / viewScale));
        canvas.drawRect(-canvasW * 0.5f, -canvasH * 0.5f, canvasW * 1.5f, canvasH * 1.5f, maxExpandGuidePaint);

        // 2) 可编辑画布柔和阴影
        float sh = Math.max(4f, 8f / viewScale);
        canvas.drawRect(sh, sh, canvasW + sh, canvasH + sh, canvasShadowPaint);

        // 3) 严格裁剪到可编辑画布 [0, 0, canvasW, canvasH] 内绘制纸张、图层与实时笔画（灰色区绝不可画）
        canvas.save();
        canvas.clipRect(0, 0, canvasW, canvasH);

        Paint bg = new Paint();
        bg.setColor(paperMode.bgColor);
        canvas.drawRect(0, 0, canvasW, canvasH, bg);

        if (paperMode.showGrid) {
            int step = 32;
            gridPaint.setStrokeWidth(Math.max(0.8f, 1f / viewScale));
            for (int x = step; x < canvasW; x += step) canvas.drawLine(x, 0, x, canvasH, gridPaint);
            for (int y = step; y < canvasH; y += step) canvas.drawLine(0, y, canvasW, y, gridPaint);
        }

        for (int i = 0; i < layers.size(); i++) {
            Layer layer = layers.get(i);
            if (!layer.visible) continue;
            canvas.drawBitmap(layer.bitmap, 0, 0, bmpPaint);
            if (drawingActive && i == activeLayerIndex) {
                drawActivePreview(canvas);
            }
        }
        canvas.restore();

        // 4) 可编辑画布清晰边界框
        canvasBorderPaint.setStrokeWidth(Math.max(1.5f, 2.2f / viewScale));
        canvas.drawRect(0, 0, canvasW, canvasH, canvasBorderPaint);

        canvas.restore();
    }

    private void drawActivePreview(Canvas canvas) {
        if (usesTempStrokeLayer) {
            compositeAlphaPaint.setAlpha(effectiveStrokeAlpha());
            canvas.drawBitmap(strokeBitmap, 0, 0, compositeAlphaPaint);
        } else if (tool == Tool.PEN && brushStyle == BrushStyle.ROUND) {
            configPenPaint(drawPaint, withAlpha(brushColor, brushAlpha), strokeWidth);
            canvas.drawPath(activePath, drawPaint);
        } else if (tool == Tool.PEN && brushStyle == BrushStyle.WATERCOLOR) {
            drawWatercolorPath(canvas, activePath, brushColor, strokeWidth, brushAlpha);
        } else if (tool == Tool.GLOW) {
            drawGlowPath(canvas, activePath, brushColor, strokeWidth, brushAlpha);
        } else if (tool == Tool.LINE) {
            configPenPaint(drawPaint, withAlpha(brushColor, brushAlpha), strokeWidth);
            canvas.drawLine(startX, startY, curX, curY, drawPaint);
        } else if (tool == Tool.RECT) {
            configPenPaint(drawPaint, withAlpha(brushColor, brushAlpha), strokeWidth);
            canvas.drawRect(Math.min(startX, curX), Math.min(startY, curY),
                    Math.max(startX, curX), Math.max(startY, curY), drawPaint);
        } else if (tool == Tool.CIRCLE) {
            configPenPaint(drawPaint, withAlpha(brushColor, brushAlpha), strokeWidth);
            canvas.drawOval(new RectF(Math.min(startX, curX), Math.min(startY, curY),
                    Math.max(startX, curX), Math.max(startY, curY)), drawPaint);
        }
    }

    private int effectiveStrokeAlpha() {
        if (tool == Tool.PEN && brushStyle == BrushStyle.WATERCOLOR) {
            return Math.max(24, Math.round(brushAlpha * 0.62f));
        }
        return brushAlpha;
    }

    private static int withAlpha(int rgb, int a) {
        return ((a & 0xFF) << 24) | (rgb & 0x00FFFFFF);
    }

    private void configPenPaint(Paint p, int color, float width) {
        p.reset();
        p.setAntiAlias(true);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(color);
        p.setStrokeWidth(width);
    }

    private void drawWatercolorPath(Canvas c, Path path, int color, float width, int alpha) {
        int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
        float af = alpha / 255f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);

        p.setColor(Color.argb(Math.max(12, Math.round(52 * af)), r, g, b));
        p.setStrokeWidth(width * 1.38f);
        c.drawPath(path, p);

        p.setColor(Color.argb(Math.max(18, Math.round(112 * af)), r, g, b));
        p.setStrokeWidth(width * 1.0f);
        c.drawPath(path, p);
    }

    private void drawGlowPath(Canvas c, Path path, int color, float width, int alpha) {
        int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
        float af = alpha / 255f;
        int coreR = Math.min(255, r + (255 - r) * 65 / 100);
        int coreG = Math.min(255, g + (255 - g) * 65 / 100);
        int coreB = Math.min(255, b + (255 - b) * 65 / 100);

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);

        p.setColor(Color.argb(Math.round(42 * af), r, g, b));
        p.setStrokeWidth(width * 2.5f);
        c.drawPath(path, p);

        p.setColor(Color.argb(Math.round(95 * af), r, g, b));
        p.setStrokeWidth(width * 1.55f);
        c.drawPath(path, p);

        p.setColor(Color.argb(Math.round(245 * af), coreR, coreG, coreB));
        p.setStrokeWidth(Math.max(2f, width * 0.72f));
        c.drawPath(path, p);
    }

    private void stampFountainSegment(float x0, float y0, float x1, float y1, long dtMs) {
        float dist = (float) Math.hypot(x1 - x0, y1 - y0);
        float vel = dist / Math.max(1f, (float) dtMs);
        float factor = 1.18f - Math.min(0.76f, vel * 0.28f);
        float targetW = Math.max(1.8f, strokeWidth * factor);
        float w0 = fountainPrevW;
        float w1 = w0 * 0.62f + targetW * 0.38f;
        fountainPrevW = w1;

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(brushColor);

        int steps = Math.max(1, (int) Math.ceil(dist / Math.max(1.2f, Math.min(w0, w1) * 0.25f)));
        for (int i = 0; i <= steps; i++) {
            float t = (float) i / steps;
            float px = x0 + (x1 - x0) * t;
            float py = y0 + (y1 - y0) * t;
            float r = (w0 + (w1 - w0) * t) * 0.5f;
            strokeCanvas.drawCircle(px, py, r, p);
        }
        float pad = Math.max(w0, w1) + 4f;
        expandDirty(Math.min(x0, x1) - pad, Math.min(y0, y1) - pad, Math.max(x0, x1) + pad, Math.max(y0, y1) + pad);
    }

    private void stampStyledBrushSegment(float x0, float y0, float x1, float y1) {
        float dist = (float) Math.hypot(x1 - x0, y1 - y0);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        if (brushStyle == BrushStyle.FLAT) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(brushColor);
            float halfLen = Math.max(4f, strokeWidth * 0.72f);
            float halfThick = Math.max(1.5f, strokeWidth * 0.22f);
            int steps = Math.max(1, (int) Math.ceil(dist / 2.0f));
            for (int i = 0; i <= steps; i++) {
                float t = (float) i / steps;
                float px = x0 + (x1 - x0) * t;
                float py = y0 + (y1 - y0) * t;
                strokeCanvas.save();
                strokeCanvas.translate(px, py);
                strokeCanvas.rotate(-38f);
                strokeCanvas.drawRect(-halfLen, -halfThick, halfLen, halfThick, p);
                strokeCanvas.restore();
            }
            expandDirty(Math.min(x0, x1) - halfLen, Math.min(y0, y1) - halfLen,
                    Math.max(x0, x1) + halfLen, Math.max(y0, y1) + halfLen);
        } else if (brushStyle == BrushStyle.AIRBRUSH) {
            float radius = Math.max(8f, strokeWidth * 1.35f);
            int steps = Math.max(1, (int) Math.ceil(dist / Math.max(4f, radius * 0.35f)));
            int dotsPerStep = Math.max(10, Math.round(strokeWidth * 1.4f));
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i <= steps; i++) {
                float t = (float) i / steps;
                float cx = x0 + (x1 - x0) * t;
                float cy = y0 + (y1 - y0) * t;
                for (int d = 0; d < dotsPerStep; d++) {
                    double ang = rng.nextDouble() * Math.PI * 2.0;
                    float rf = (float) (rng.nextDouble() * rng.nextDouble()) * radius;
                    float dx = (float) (Math.cos(ang) * rf);
                    float dy = (float) (Math.sin(ang) * rf);
                    int a = Math.max(16, Math.round((1f - rf / radius) * 115f));
                    p.setColor(withAlpha(brushColor, a));
                    strokeCanvas.drawCircle(cx + dx, cy + dy, Math.max(1.2f, strokeWidth * 0.09f), p);
                }
            }
            expandDirty(Math.min(x0, x1) - radius - 4f, Math.min(y0, y1) - radius - 4f,
                    Math.max(x0, x1) + radius + 4f, Math.max(y0, y1) + radius + 4f);
        } else if (brushStyle == BrushStyle.CRAYON) {
            float r = Math.max(3f, strokeWidth * 0.55f);
            int steps = Math.max(1, (int) Math.ceil(dist / Math.max(2f, r * 0.35f)));
            int grains = Math.max(8, Math.round(strokeWidth * 1.1f));
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i <= steps; i++) {
                float t = (float) i / steps;
                float cx = x0 + (x1 - x0) * t;
                float cy = y0 + (y1 - y0) * t;
                for (int g = 0; g < grains; g++) {
                    float ox = (rng.nextFloat() * 2f - 1f) * r;
                    float oy = (rng.nextFloat() * 2f - 1f) * r;
                    if (ox * ox + oy * oy > r * r) continue;
                    int gx = Math.round(cx + ox), gy = Math.round(cy + oy);
                    if (((gx * 17 ^ gy * 31) & 7) < 2) continue;
                    int a = 145 + rng.nextInt(100);
                    p.setColor(withAlpha(brushColor, a));
                    float gs = Math.max(1.4f, strokeWidth * 0.14f);
                    strokeCanvas.drawRect(gx, gy, gx + gs, gy + gs, p);
                }
            }
            expandDirty(Math.min(x0, x1) - r - 4f, Math.min(y0, y1) - r - 4f,
                    Math.max(x0, x1) + r + 4f, Math.max(y0, y1) + r + 4f);
        } else if (brushStyle == BrushStyle.STARDUST) {
            float spread = Math.max(10f, strokeWidth * 1.4f);
            int steps = Math.max(1, (int) Math.ceil(dist / Math.max(14f, strokeWidth * 1.15f)));
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i <= steps; i++) {
                float t = (float) i / steps;
                float cx = x0 + (x1 - x0) * t + (rng.nextFloat() * 2f - 1f) * spread * 0.7f;
                float cy = y0 + (y1 - y0) * t + (rng.nextFloat() * 2f - 1f) * spread * 0.7f;
                float sr = Math.max(4f, strokeWidth * (0.45f + rng.nextFloat() * 0.55f));
                drawFourPointStar(strokeCanvas, cx, cy, sr, brushColor);
                p.setColor(0xEEFFFFFF);
                for (int k = 0; k < 2; k++) {
                    float sx = cx + (rng.nextFloat() * 2f - 1f) * spread;
                    float sy = cy + (rng.nextFloat() * 2f - 1f) * spread;
                    strokeCanvas.drawCircle(sx, sy, Math.max(1.5f, strokeWidth * 0.12f), p);
                }
            }
            expandDirty(Math.min(x0, x1) - spread * 2f, Math.min(y0, y1) - spread * 2f,
                    Math.max(x0, x1) + spread * 2f, Math.max(y0, y1) + spread * 2f);
        }
    }

    private void drawFourPointStar(Canvas c, float cx, float cy, float r, int color) {
        Path star = new Path();
        float inner = r * 0.28f;
        star.moveTo(cx, cy - r);
        star.lineTo(cx + inner, cy - inner);
        star.lineTo(cx + r, cy);
        star.lineTo(cx + inner, cy + inner);
        star.lineTo(cx, cy + r);
        star.lineTo(cx - inner, cy + inner);
        star.lineTo(cx - r, cy);
        star.lineTo(cx - inner, cy - inner);
        star.close();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        c.drawPath(star, p);
        p.setColor(0xDDFFFFFF);
        c.drawCircle(cx, cy, Math.max(1.5f, r * 0.22f), p);
    }

    private void drawPixelSegmentToTemp(float x0, float y0, float x1, float y1) {
        int cell = Math.max(8, Math.round(strokeWidth));
        pixelPaint.setColor(brushColor);
        float dist = (float) Math.hypot(x1 - x0, y1 - y0);
        int steps = Math.max(1, (int) Math.ceil(dist / Math.max(1f, cell * 0.45f)));
        for (int i = 0; i <= steps; i++) {
            float t = steps == 0 ? 0f : (float) i / steps;
            float px = x0 + (x1 - x0) * t;
            float py = y0 + (y1 - y0) * t;
            int gx = ((int) Math.floor(px / cell)) * cell;
            int gy = ((int) Math.floor(py / cell)) * cell;
            strokeCanvas.drawRect(gx, gy, gx + cell, gy + cell, pixelPaint);
            expandDirty(gx, gy, gx + cell, gy + cell);
        }
    }

    private boolean needsTempLayer() {
        if (tool == Tool.FOUNTAIN || tool == Tool.PIXEL) return true;
        return tool == Tool.PEN && brushStyle != BrushStyle.ROUND && brushStyle != BrushStyle.WATERCOLOR;
    }

    private void expandDirty(float x1, float y1, float x2, float y2) {
        if (x1 < dirtyMinX) dirtyMinX = x1;
        if (y1 < dirtyMinY) dirtyMinY = y1;
        if (x2 > dirtyMaxX) dirtyMaxX = x2;
        if (y2 > dirtyMaxY) dirtyMaxY = y2;
    }

    private void captureBeforeSnapshot(Layer layer) {
        if (layer == null || beforeCanvas == null) return;
        beforeSnapshot.eraseColor(0);
        beforeCanvas.drawBitmap(layer.bitmap, 0, 0, null);
    }

    private void restoreFromBeforeSnapshot(Layer layer) {
        if (layer == null) return;
        layer.bitmap.eraseColor(0);
        layer.canvas.drawBitmap(beforeSnapshot, 0, 0, null);
    }

    @Override public boolean onTouchEvent(MotionEvent ev) {
        Layer active = getActiveLayer();
        if (active == null) return false;
        int action = ev.getActionMasked();

        // 双指在画布或灰色待定区任意位置均可流畅缩放与平移
        if (action == MotionEvent.ACTION_POINTER_DOWN && ev.getPointerCount() == 2) {
            if (drawingActive) {
                if (tool == Tool.ERASER) restoreFromBeforeSnapshot(active);
                if (usesTempStrokeLayer && strokeBitmap != null) strokeBitmap.eraseColor(0);
                drawingActive = false;
                activePath.reset();
            }
            gesturing = true;
            prevDist = fingerDist(ev);
            prevMidX = (ev.getX(0) + ev.getX(1)) * 0.5f;
            prevMidY = (ev.getY(0) + ev.getY(1)) * 0.5f;
            invalidate();
            return true;
        }

        if (gesturing) {
            if (action == MotionEvent.ACTION_MOVE && ev.getPointerCount() >= 2) {
                float d = fingerDist(ev);
                float mx = (ev.getX(0) + ev.getX(1)) * 0.5f;
                float my = (ev.getY(0) + ev.getY(1)) * 0.5f;
                if (prevDist > 10f && d > 10f) {
                    float factor = d / prevDist;
                    float minS = fitScale * MIN_REL_ZOOM;
                    float maxS = fitScale * MAX_REL_ZOOM;
                    float newScale = Math.max(minS, Math.min(maxS, viewScale * factor));
                    float realFactor = newScale / viewScale;
                    panX = mx - (mx - panX) * realFactor + (mx - prevMidX);
                    panY = my - (my - panY) * realFactor + (my - prevMidY);
                    viewScale = newScale;
                    rebuildMatrix();
                    invalidate();
                    notifyState();
                }
                prevDist = d;
                prevMidX = mx;
                prevMidY = my;
            } else if (action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (ev.getPointerCount() <= 2 && action != MotionEvent.ACTION_MOVE) gesturing = false;
            }
            return true;
        }

        float[] pt = screenToCanvas(ev.getX(), ev.getY());
        float cx = pt[0], cy = pt[1];

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                // 灰色待定区域不可编辑：落笔点必须在当前画布 [0..canvasW, 0..canvasH] 内
                if (cx < 0 || cy < 0 || cx >= canvasW || cy >= canvasH) return true;
                if (tool == Tool.EYEDROPPER) {
                    pickColorAt(cx, cy);
                    return true;
                }
                if (!active.visible) return true;
                if (tool == Tool.FILL) {
                    performFloodFill(active, Math.round(cx), Math.round(cy));
                    return true;
                }
                captureBeforeSnapshot(active);
                drawingActive = true;
                strokeMoved = false;
                usesTempStrokeLayer = needsTempLayer();
                if (usesTempStrokeLayer) strokeBitmap.eraseColor(0);

                startX = lastX = curX = cx;
                startY = lastY = curY = cy;
                dirtyMinX = dirtyMaxX = cx;
                dirtyMinY = dirtyMaxY = cy;
                lastMoveMs = ev.getEventTime();
                fountainPrevW = strokeWidth * 0.85f;
                activePath.reset();
                activePath.moveTo(cx, cy);

                if (tool == Tool.PIXEL) {
                    drawPixelSegmentToTemp(cx, cy, cx, cy);
                } else if (tool == Tool.FOUNTAIN) {
                    stampFountainSegment(cx, cy, cx, cy, 16);
                } else if (tool == Tool.PEN && usesTempStrokeLayer) {
                    stampStyledBrushSegment(cx, cy, cx, cy);
                } else if (tool == Tool.ERASER) {
                    eraserPaint.setStrokeWidth(Math.max(10f, strokeWidth * 1.4f));
                    active.canvas.drawPoint(cx, cy, eraserPaint);
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (!drawingActive) return true;
                if (Math.hypot(cx - startX, cy - startY) > 2f) strokeMoved = true;
                curX = cx;
                curY = cy;
                long nowMs = ev.getEventTime();
                long dt = Math.max(1L, nowMs - lastMoveMs);
                lastMoveMs = nowMs;

                if (tool == Tool.FOUNTAIN) {
                    stampFountainSegment(lastX, lastY, cx, cy, dt);
                    lastX = cx;
                    lastY = cy;
                } else if (tool == Tool.PEN && usesTempStrokeLayer) {
                    stampStyledBrushSegment(lastX, lastY, cx, cy);
                    lastX = cx;
                    lastY = cy;
                } else if (tool == Tool.PEN || tool == Tool.GLOW) {
                    float midX = (lastX + cx) * 0.5f;
                    float midY = (lastY + cy) * 0.5f;
                    activePath.quadTo(lastX, lastY, midX, midY);
                    expandDirty(Math.min(lastX, cx), Math.min(lastY, cy), Math.max(lastX, cx), Math.max(lastY, cy));
                    lastX = cx;
                    lastY = cy;
                } else if (tool == Tool.PIXEL) {
                    drawPixelSegmentToTemp(lastX, lastY, cx, cy);
                    lastX = cx;
                    lastY = cy;
                } else if (tool == Tool.ERASER) {
                    eraserPaint.setStrokeWidth(Math.max(10f, strokeWidth * 1.4f));
                    active.canvas.drawLine(lastX, lastY, cx, cy, eraserPaint);
                    expandDirty(Math.min(lastX, cx), Math.min(lastY, cy), Math.max(lastX, cx), Math.max(lastY, cy));
                    lastX = cx;
                    lastY = cy;
                } else {
                    expandDirty(Math.min(startX, cx), Math.min(startY, cy), Math.max(startX, cx), Math.max(startY, cy));
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!drawingActive) return true;
                drawingActive = false;
                if (action == MotionEvent.ACTION_CANCEL) {
                    if (tool == Tool.ERASER) restoreFromBeforeSnapshot(active);
                    if (usesTempStrokeLayer) strokeBitmap.eraseColor(0);
                    activePath.reset();
                    invalidate();
                    return true;
                }
                commitActiveStroke(active);
                invalidate();
                return true;
        }
        return super.onTouchEvent(ev);
    }

    private void commitActiveStroke(Layer active) {
        float pad = strokeWidth * 1.8f + 12f;
        if (usesTempStrokeLayer) {
            compositeAlphaPaint.setAlpha(effectiveStrokeAlpha());
            active.canvas.drawBitmap(strokeBitmap, 0, 0, compositeAlphaPaint);
            strokeBitmap.eraseColor(0);
            pad = Math.max(16f, strokeWidth * 1.5f);
        } else if (tool == Tool.PEN) {
            if (!strokeMoved) activePath.lineTo(startX + 0.2f, startY + 0.2f);
            else activePath.lineTo(curX, curY);
            if (brushStyle == BrushStyle.WATERCOLOR) {
                drawWatercolorPath(active.canvas, activePath, brushColor, strokeWidth, brushAlpha);
                pad = strokeWidth * 2.0f + 14f;
            } else {
                configPenPaint(drawPaint, withAlpha(brushColor, brushAlpha), strokeWidth);
                active.canvas.drawPath(activePath, drawPaint);
            }
        } else if (tool == Tool.GLOW) {
            if (!strokeMoved) activePath.lineTo(startX + 0.2f, startY + 0.2f);
            else activePath.lineTo(curX, curY);
            drawGlowPath(active.canvas, activePath, brushColor, strokeWidth, brushAlpha);
            pad = strokeWidth * 3.0f + 16f;
        } else if (tool == Tool.LINE) {
            configPenPaint(drawPaint, withAlpha(brushColor, brushAlpha), strokeWidth);
            active.canvas.drawLine(startX, startY, curX, curY, drawPaint);
        } else if (tool == Tool.RECT) {
            configPenPaint(drawPaint, withAlpha(brushColor, brushAlpha), strokeWidth);
            active.canvas.drawRect(Math.min(startX, curX), Math.min(startY, curY),
                    Math.max(startX, curX), Math.max(startY, curY), drawPaint);
        } else if (tool == Tool.CIRCLE) {
            configPenPaint(drawPaint, withAlpha(brushColor, brushAlpha), strokeWidth);
            active.canvas.drawOval(new RectF(Math.min(startX, curX), Math.min(startY, curY),
                    Math.max(startX, curX), Math.max(startY, curY)), drawPaint);
        } else if (tool == Tool.ERASER) {
            pad = strokeWidth * 2.0f + 14f;
        }
        activePath.reset();
        pushUndoPatchFromBounds(active, dirtyMinX - pad, dirtyMinY - pad, dirtyMaxX + pad, dirtyMaxY + pad);
        hasDrawnAnything = true;
        notifyState();
    }

    private void pickColorAt(float fx, float fy) {
        int x = Math.round(fx), y = Math.round(fy);
        if (x < 0 || y < 0 || x >= canvasW || y >= canvasH) return;
        int picked = paperMode.bgColor;
        for (int i = layers.size() - 1; i >= 0; i--) {
            Layer l = layers.get(i);
            if (!l.visible) continue;
            int px = l.bitmap.getPixel(x, y);
            if (Color.alpha(px) > 25) {
                picked = (0xFF000000 | px);
                break;
            }
        }
        brushColor = picked;
        if (listener != null) listener.onColorPicked(picked);
        notifyState();
    }

    private void performFloodFill(Layer active, int sx, int sy) {
        int w = canvasW, h = canvasH;
        if (sx < 0 || sy < 0 || sx >= w || sy >= h) return;

        int[] pixels = new int[w * h];
        active.bitmap.getPixels(pixels, 0, w, 0, 0, w, h);
        int target = pixels[sy * w + sx];
        int replacement = withAlpha(brushColor, brushAlpha);
        if (colorsClose(target, replacement, 6)) return;

        captureBeforeSnapshot(active);

        boolean[] visited = new boolean[w * h];
        int[] stack = new int[Math.min(w * h, 262144)];
        int sp = 0;
        stack[sp++] = sy * w + sx;
        visited[sy * w + sx] = true;

        int minX = sx, maxX = sx, minY = sy, maxY = sy;
        final int tol = 42;

        while (sp > 0) {
            int idx = stack[--sp];
            int y = idx / w;
            int x = idx - y * w;

            int lx = x;
            while (lx > 0 && !visited[y * w + lx - 1] && colorsClose(pixels[y * w + lx - 1], target, tol)) {
                lx--;
                visited[y * w + lx] = true;
            }
            int rx = x;
            while (rx < w - 1 && !visited[y * w + rx + 1] && colorsClose(pixels[y * w + rx + 1], target, tol)) {
                rx++;
                visited[y * w + rx] = true;
            }

            if (lx < minX) minX = lx;
            if (rx > maxX) maxX = rx;
            if (y < minY) minY = y;
            if (y > maxY) maxY = y;

            int rowOff = y * w;
            for (int px = lx; px <= rx; px++) pixels[rowOff + px] = replacement;

            for (int ny : new int[]{ y - 1, y + 1 }) {
                if (ny < 0 || ny >= h) continue;
                int nOff = ny * w;
                boolean inSpan = false;
                for (int px = lx; px <= rx; px++) {
                    int nIdx = nOff + px;
                    boolean match = !visited[nIdx] && colorsClose(pixels[nIdx], target, tol);
                    if (match && !inSpan) {
                        visited[nIdx] = true;
                        if (sp >= stack.length) {
                            int[] grown = new int[stack.length * 2];
                            System.arraycopy(stack, 0, grown, 0, stack.length);
                            stack = grown;
                        }
                        stack[sp++] = nIdx;
                        inSpan = true;
                    } else if (!match) {
                        inSpan = false;
                    }
                }
            }
        }

        active.bitmap.setPixels(pixels, 0, w, 0, 0, w, h);
        pushUndoPatchFromBounds(active, minX, minY, maxX + 1, maxY + 1);
        hasDrawnAnything = true;
        invalidate();
        notifyState();
    }

    private static boolean colorsClose(int c1, int c2, int tol) {
        int a1 = (c1 >>> 24) & 0xFF, a2 = (c2 >>> 24) & 0xFF;
        if (a1 < 18 && a2 < 18) return true;
        if (Math.abs(a1 - a2) > tol) return false;
        int dr = Math.abs(((c1 >> 16) & 0xFF) - ((c2 >> 16) & 0xFF));
        int dg = Math.abs(((c1 >> 8) & 0xFF) - ((c2 >> 8) & 0xFF));
        int db = Math.abs((c1 & 0xFF) - (c2 & 0xFF));
        return dr <= tol && dg <= tol && db <= tol;
    }

    public void clearActiveLayer() {
        Layer active = getActiveLayer();
        if (active == null) return;
        captureBeforeSnapshot(active);
        active.bitmap.eraseColor(0);
        pushUndoPatchFromBounds(active, 0, 0, canvasW, canvasH);
        invalidate();
        notifyState();
    }

    public void undo() {
        while (!undoStack.isEmpty()) {
            UndoPatch p = undoStack.pop();
            undoBytes -= p.byteSize();
            Layer target = findLayerById(p.layerId);
            if (target != null && p.x + p.w <= canvasW && p.y + p.h <= canvasH) {
                target.bitmap.setPixels(p.before, 0, p.w, p.x, p.y, p.w, p.h);
                redoStack.push(p);
                invalidate();
                notifyState();
                return;
            }
        }
        notifyState();
    }

    public void redo() {
        while (!redoStack.isEmpty()) {
            UndoPatch p = redoStack.pop();
            Layer target = findLayerById(p.layerId);
            if (target != null && p.x + p.w <= canvasW && p.y + p.h <= canvasH) {
                target.bitmap.setPixels(p.after, 0, p.w, p.x, p.y, p.w, p.h);
                undoStack.push(p);
                undoBytes += p.byteSize();
                invalidate();
                notifyState();
                return;
            }
        }
        notifyState();
    }

    private void pushUndoPatchFromBounds(Layer active, float left, float top, float right, float bottom) {
        if (active == null || beforeSnapshot == null) return;
        int x1 = Math.max(0, Math.min(canvasW - 1, (int) Math.floor(left)));
        int y1 = Math.max(0, Math.min(canvasH - 1, (int) Math.floor(top)));
        int x2 = Math.max(x1 + 1, Math.min(canvasW, (int) Math.ceil(right)));
        int y2 = Math.max(y1 + 1, Math.min(canvasH, (int) Math.ceil(bottom)));
        int pw = x2 - x1, ph = y2 - y1;
        if (pw <= 0 || ph <= 0) return;

        int[] before = new int[pw * ph];
        int[] after = new int[pw * ph];
        beforeSnapshot.getPixels(before, 0, pw, x1, y1, pw, ph);
        active.bitmap.getPixels(after, 0, pw, x1, y1, pw, ph);

        UndoPatch patch = new UndoPatch(active.id, x1, y1, pw, ph, before, after);
        redoStack.clear();
        undoStack.push(patch);
        undoBytes += patch.byteSize();

        while (undoStack.size() > MAX_UNDO_STEPS || (undoBytes > MAX_UNDO_BYTES && undoStack.size() > 3)) {
            UndoPatch dropped = undoStack.removeLast();
            undoBytes -= dropped.byteSize();
        }
    }

    public Bitmap exportCompositeBitmap() {
        Bitmap out = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(paperMode.bgColor);
        for (Layer l : layers) {
            if (l.visible) c.drawBitmap(l.bitmap, 0, 0, null);
        }
        return out;
    }

    private static float fingerDist(MotionEvent ev) {
        float dx = ev.getX(0) - ev.getX(1);
        float dy = ev.getY(0) - ev.getY(1);
        return (float) Math.hypot(dx, dy);
    }

    private void notifyState() {
        if (listener != null) listener.onStateChanged();
    }
}
