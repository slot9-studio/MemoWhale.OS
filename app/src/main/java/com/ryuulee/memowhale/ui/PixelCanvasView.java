package com.ryuulee.memowhale.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * 备忘鲸专属像素画画布引擎（像素 ON 模式）。
 *
 * <p>基于整数像素网格（默认 {@code 32×32}，支持随时调整 {@code 8..128 × 8..128} 且无损保留已有画面），
 * 零双线性模糊最近邻渲染，内置 8 种像素画专属工具（点画 / 橡皮 / 精确填色 / 像素直线 / 像素矩形 / 像素椭圆 /
 * 棋盘格抖动 / 吸管）、4 档对称镜面（关 / 左右 / 上下 / 四向）、网格线开关、多图层（最多 5 层）与双指缩放平移。
 */
public class PixelCanvasView extends View {

    public enum Tool {
        PENCIL("点画", "✎"),
        ERASER("橡皮", "⌫"),
        FILL("填色", "▧"),
        DITHER("抖动", "▒"),
        LINE("直线", "╱"),
        RECT("矩形", "▭"),
        CIRCLE("椭圆", "◯"),
        EYEDROPPER("吸管", "◎");

        public final String label;
        public final String icon;
        Tool(String label, String icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    public enum Symmetry {
        NONE("对称:关"),
        HORIZONTAL("左右对称"),
        VERTICAL("上下对称"),
        QUAD("四向对称");

        public final String label;
        Symmetry(String label) { this.label = label; }
        public Symmetry next() {
            Symmetry[] a = values();
            return a[(ordinal() + 1) % a.length];
        }
    }

    public static final class PixelLayer {
        public final int id;
        public String name;
        public boolean visible = true;
        public Bitmap bitmap;

        PixelLayer(int id, String name, int w, int h) {
            this.id = id;
            this.name = name;
            this.bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        }
    }

    public interface Listener {
        void onStateChanged();
        void onColorPicked(int color);
    }

    private static final class UndoEntry {
        final int layerId;
        final int w, h;
        final int[] before;
        final int[] after;

        UndoEntry(int layerId, int w, int h, int[] before, int[] after) {
            this.layerId = layerId;
            this.w = w;
            this.h = h;
            this.before = before;
            this.after = after;
        }
    }

    public static final int MAX_LAYERS = 5;
    private static final int MAX_UNDO = 40;
    private static final float MIN_SCALE = 0.55f;
    private static final float MAX_SCALE = 10.0f;

    private int gridW = 128;
    private int gridH = 128;
    private int nextLayerId = 1;
    private final List<PixelLayer> layers = new ArrayList<>();
    private int activeLayerIndex = 0;

    private Tool tool = Tool.PENCIL;
    private Symmetry symmetry = Symmetry.NONE;
    private boolean showGrid = true;
    private int brushColor = 0xFF56E0FF;
    private int brushSize = 4; // 默认 4px（即 32×32 经典 Q 版方格手感），可选 1/2/3/4/8/16px 随时切粗细与格子！
    private boolean hasDrawnAnything = false;

    // 预览层（用于直线/矩形/椭圆实时像素级预览）
    private Bitmap previewBitmap;
    private int[] beforeStrokePixels;
    private boolean drawingActive = false;
    private int startGx, startGy, lastGx, lastGy, curGx, curGy;

    // 画布居中基准矩形 + 双指缩放矩阵
    private final RectF baseBoardRect = new RectF();
    private final Matrix viewMatrix = new Matrix();
    private final Matrix invMatrix = new Matrix();
    private float viewScale = 1f;
    private float panX = 0f, panY = 0f;
    private boolean gesturing = false;
    private float prevDist = 1f;
    private float prevMidX = 0f, prevMidY = 0f;

    private final Paint bmpPaint = new Paint(0);
    private final Paint checkerPaintA = new Paint(0);
    private final Paint checkerPaintB = new Paint(0);
    private final Paint gridLinePaint = new Paint(0);
    private final Paint symLinePaint = new Paint(0);
    private final Paint boardBorderPaint = new Paint(0);
    private final Rect srcRect = new Rect();

    private final Deque<UndoEntry> undoStack = new ArrayDeque<>();
    private final Deque<UndoEntry> redoStack = new ArrayDeque<>();

    private Listener listener;

    public PixelCanvasView(Context ctx) {
        super(ctx);
        bmpPaint.setFilterBitmap(false);
        bmpPaint.setAntiAlias(false);

        checkerPaintA.setColor(0xFF19162E);
        checkerPaintB.setColor(0xFF231F3E);

        gridLinePaint.setColor(0x38FFFFFF);
        gridLinePaint.setStrokeWidth(1f);

        symLinePaint.setColor(0xAAFF5CA8);
        symLinePaint.setStrokeWidth(2f);

        boardBorderPaint.setStyle(Paint.Style.STROKE);
        boardBorderPaint.setColor(0xCC56E0FF);
        boardBorderPaint.setStrokeWidth(3f);

        initDefaultLayers();
    }

    private void initDefaultLayers() {
        layers.clear();
        nextLayerId = 1;
        int id = nextLayerId++;
        layers.add(new PixelLayer(id, "像素层 " + id, gridW, gridH));
        activeLayerIndex = 0;
        previewBitmap = Bitmap.createBitmap(gridW, gridH, Bitmap.Config.ARGB_8888);
    }

    public void setListener(Listener l) { this.listener = l; }

    public int getGridWidth() { return gridW; }
    public int getGridHeight() { return gridH; }

    public Tool getTool() { return tool; }
    public void setTool(Tool t) {
        if (t != null && t != tool) {
            tool = t;
            notifyState();
        }
    }

    public Symmetry getSymmetry() { return symmetry; }
    public void cycleSymmetry() {
        symmetry = symmetry.next();
        invalidate();
        notifyState();
    }

    public boolean isShowGrid() { return showGrid; }
    public void toggleGrid() {
        showGrid = !showGrid;
        invalidate();
        notifyState();
    }

    public int getBrushColor() { return brushColor; }
    public void setBrushColor(int c) {
        brushColor = (c & 0x00FFFFFF) | 0xFF000000;
        notifyState();
    }

    public int getBrushSize() { return brushSize; }
    public void setBrushSize(int s) {
        int clamped = Math.max(1, Math.min(16, s));
        if (clamped != brushSize) {
            brushSize = clamped;
            invalidate(); // 切换 px 时画布显示的格子大小立即同步变化！
            notifyState();
        }
    }

    public List<PixelLayer> getLayers() { return layers; }
    public int getActiveLayerIndex() { return activeLayerIndex; }

    public PixelLayer getActiveLayer() {
        if (layers.isEmpty()) return null;
        if (activeLayerIndex < 0 || activeLayerIndex >= layers.size()) {
            activeLayerIndex = layers.size() - 1;
        }
        return layers.get(activeLayerIndex);
    }

    public boolean addLayer() {
        if (layers.size() >= MAX_LAYERS) return false;
        int id = nextLayerId++;
        PixelLayer l = new PixelLayer(id, "像素层 " + id, gridW, gridH);
        int insertAt = Math.min(layers.size(), activeLayerIndex + 1);
        layers.add(insertAt, l);
        activeLayerIndex = insertAt;
        invalidate();
        notifyState();
        return true;
    }

    public void selectLayer(int idx) {
        if (idx >= 0 && idx < layers.size()) {
            activeLayerIndex = idx;
            notifyState();
        }
    }

    public void toggleLayerVisible(int idx) {
        if (idx >= 0 && idx < layers.size()) {
            layers.get(idx).visible = !layers.get(idx).visible;
            invalidate();
            notifyState();
        }
    }

    public boolean moveLayer(int from, int to) {
        if (from < 0 || from >= layers.size() || to < 0 || to >= layers.size() || from == to) return false;
        PixelLayer m = layers.remove(from);
        layers.add(to, m);
        if (activeLayerIndex == from) activeLayerIndex = to;
        else if (from < activeLayerIndex && to >= activeLayerIndex) activeLayerIndex--;
        else if (from > activeLayerIndex && to <= activeLayerIndex) activeLayerIndex++;
        invalidate();
        notifyState();
        return true;
    }

    public boolean deleteLayer(int idx) {
        if (layers.size() <= 1 || idx < 0 || idx >= layers.size()) return false;
        PixelLayer rm = layers.remove(idx);
        if (rm.bitmap != null && !rm.bitmap.isRecycled()) rm.bitmap.recycle();
        if (activeLayerIndex >= layers.size()) activeLayerIndex = layers.size() - 1;
        else if (idx < activeLayerIndex) activeLayerIndex--;
        invalidate();
        notifyState();
        return true;
    }

    /**
     * 随时调整画布像素尺寸（居中无损保留已有像素画；若缩小则居中裁剪）。
     */
    public void resizeGrid(int newW, int newH) {
        int cw = Math.max(8, Math.min(128, newW));
        int ch = Math.max(8, Math.min(128, newH));
        if (cw == gridW && ch == gridH) return;

        int ox = (cw - gridW) / 2;
        int oy = (ch - gridH) / 2;

        for (PixelLayer l : layers) {
            Bitmap next = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(next);
            c.drawBitmap(l.bitmap, ox, oy, bmpPaint);
            l.bitmap.recycle();
            l.bitmap = next;
        }
        gridW = cw;
        gridH = ch;
        if (previewBitmap != null && !previewBitmap.isRecycled()) previewBitmap.recycle();
        previewBitmap = Bitmap.createBitmap(gridW, gridH, Bitmap.Config.ARGB_8888);

        // 尺寸变化后清空旧尺寸撤销栈，防止像素数组尺寸不一致
        undoStack.clear();
        redoStack.clear();

        recomputeBaseBoard();
        resetViewport();
        invalidate();
        notifyState();
    }

    public float getZoomScale() { return viewScale; }
    public boolean isTransformed() {
        return Math.abs(viewScale - 1f) > 0.02f || Math.abs(panX) > 2f || Math.abs(panY) > 2f;
    }

    public void resetViewport() {
        viewScale = 1f;
        panX = 0f;
        panY = 0f;
        rebuildMatrix();
        invalidate();
        notifyState();
    }

    public boolean canUndo() { return !undoStack.isEmpty(); }
    public boolean canRedo() { return !redoStack.isEmpty(); }
    public boolean hasContent() { return hasDrawnAnything; }
    public void markSaved() { hasDrawnAnything = false; }

    /** 从画篓子无损恢复像素画的全部透明图层（自动适配 128×128 整数底）。 */
    public void loadArtwork(int w, int h, List<PixelLayer> loaded, int activeIdx) {
        int cw = Math.max(16, Math.min(128, w));
        int ch = Math.max(16, Math.min(128, h));
        for (PixelLayer old : layers) {
            if (old.bitmap != null && !old.bitmap.isRecycled()) old.bitmap.recycle();
        }
        layers.clear();
        gridW = cw;
        gridH = ch;
        if (previewBitmap != null && !previewBitmap.isRecycled()) previewBitmap.recycle();
        previewBitmap = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888);

        int maxId = 0;
        if (loaded != null && !loaded.isEmpty()) {
            for (PixelLayer l : loaded) {
                layers.add(l);
                if (l.id > maxId) maxId = l.id;
            }
        } else {
            maxId = 1;
            layers.add(new PixelLayer(1, "像素层 1", cw, ch));
        }
        nextLayerId = maxId + 1;
        activeLayerIndex = Math.max(0, Math.min(layers.size() - 1, activeIdx));
        undoStack.clear();
        redoStack.clear();
        hasDrawnAnything = false;
        recomputeBaseBoard();
        resetViewport();
        invalidate();
        notifyState();
    }

    public static PixelLayer createLoadedLayer(int id, String name, boolean visible, Bitmap bmp, int w, int h) {
        PixelLayer l = new PixelLayer(id, name, w, h);
        l.visible = visible;
        if (bmp != null) {
            Canvas c = new Canvas(l.bitmap);
            Paint p = new Paint(0);
            p.setFilterBitmap(false);
            p.setAntiAlias(false);
            c.drawBitmap(bmp, 0, 0, p);
        }
        return l;
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        recomputeBaseBoard();
        rebuildMatrix();
    }

    /** 在屏幕右侧可用画布区居中铺开像素画板（自动避让左侧展开时的工具栏视觉中心）。 */
    private void recomputeBaseBoard() {
        int vw = getWidth(), vh = getHeight();
        if (vw <= 0 || vh <= 0) return;
        float d = getResources().getDisplayMetrics().density;
        float padLeft = 104f * d;
        float padRight = 18f * d;
        float padTop = 72f * d;
        float padBot = 68f * d;
        float availW = Math.max(120f, vw - padLeft - padRight);
        float availH = Math.max(120f, vh - padTop - padBot);

        float cell = Math.min(availW / gridW, availH / gridH);
        float bw = cell * gridW;
        float bh = cell * gridH;
        float left = padLeft + (availW - bw) * 0.5f;
        float top = padTop + (availH - bh) * 0.5f;
        baseBoardRect.set(left, top, left + bw, top + bh);
    }

    private void rebuildMatrix() {
        viewMatrix.reset();
        viewMatrix.postScale(viewScale, viewScale);
        viewMatrix.postTranslate(panX, panY);
        viewMatrix.invert(invMatrix);
    }

    private int[] screenToGrid(float sx, float sy) {
        float[] pt = new float[]{ sx, sy };
        invMatrix.mapPoints(pt);
        float bw = baseBoardRect.width();
        float bh = baseBoardRect.height();
        if (bw <= 0 || bh <= 0) return new int[]{ -1, -1 };
        int gx = (int) Math.floor((pt[0] - baseBoardRect.left) / bw * gridW);
        int gy = (int) Math.floor((pt[1] - baseBoardRect.top) / bh * gridH);
        return new int[]{ gx, gy };
    }

    @Override protected void onDraw(Canvas canvas) {
        // 像素工作室深空背景
        canvas.drawColor(0xFF0C0A18);
        if (baseBoardRect.width() <= 0 || layers.isEmpty()) return;

        canvas.save();
        canvas.concat(viewMatrix);

        // 1) 透明棋盘格底：随当前选中的 brushSize（1/2/3/4/8/16px）同步缩放格子大小！
        float cellW = baseBoardRect.width() / gridW;
        float cellH = baseBoardRect.height() / gridH;
        canvas.drawRect(baseBoardRect, checkerPaintA);
        int gridStep = Math.max(1, brushSize);
        // 当 1px 缩小视图下格距太密时，棋盘底色适度取 2px 防止摩尔纹闪烁，而网格线依然忠实按 gridStep 绘制
        int chkStep = (gridStep == 1 && cellW * viewScale < 8f) ? 2 : gridStep;
        for (int y = 0; y < gridH; y += chkStep) {
            for (int x = 0; x < gridW; x += chkStep) {
                if ((((x / chkStep) + (y / chkStep)) & 1) == 1) {
                    float l = baseBoardRect.left + x * cellW;
                    float t = baseBoardRect.top + y * cellH;
                    float r = Math.min(baseBoardRect.right, l + chkStep * cellW);
                    float b = Math.min(baseBoardRect.bottom, t + chkStep * cellH);
                    canvas.drawRect(l, t, r, b, checkerPaintB);
                }
            }
        }

        // 2) 自底向上最近邻无损合成所有可见像素图层
        srcRect.set(0, 0, gridW, gridH);
        for (int i = 0; i < layers.size(); i++) {
            PixelLayer l = layers.get(i);
            if (!l.visible) continue;
            canvas.drawBitmap(l.bitmap, srcRect, baseBoardRect, bmpPaint);
            if (drawingActive && i == activeLayerIndex && isShapeTool()) {
                canvas.drawBitmap(previewBitmap, srcRect, baseBoardRect, bmpPaint);
            }
        }

        // 3) 像素网格线：步长直接等于当前笔尖 px（选 16px 变 8×8 大格、8px 变 16×16 格、4px 变 32×32 格、2px 变 64×64、1px 变 128×128！）
        float stepScreenPx = cellW * gridStep * viewScale;
        if (showGrid && stepScreenPx >= 4.2f) {
            int lineAlpha = stepScreenPx < 9f ? 0x26 : (stepScreenPx < 18f ? 0x3C : 0x52);
            gridLinePaint.setColor((lineAlpha << 24) | 0x00FFFFFF);
            gridLinePaint.setStrokeWidth(1f / viewScale);
            for (int x = gridStep; x < gridW; x += gridStep) {
                float px = baseBoardRect.left + x * cellW;
                canvas.drawLine(px, baseBoardRect.top, px, baseBoardRect.bottom, gridLinePaint);
            }
            for (int y = gridStep; y < gridH; y += gridStep) {
                float py = baseBoardRect.top + y * cellH;
                canvas.drawLine(baseBoardRect.left, py, baseBoardRect.right, py, gridLinePaint);
            }
        }

        // 4) 对称中轴参考线
        if (symmetry != Symmetry.NONE) {
            symLinePaint.setStrokeWidth(Math.max(1f, 2f / viewScale));
            if (symmetry == Symmetry.HORIZONTAL || symmetry == Symmetry.QUAD) {
                float mx = baseBoardRect.centerX();
                canvas.drawLine(mx, baseBoardRect.top, mx, baseBoardRect.bottom, symLinePaint);
            }
            if (symmetry == Symmetry.VERTICAL || symmetry == Symmetry.QUAD) {
                float my = baseBoardRect.centerY();
                canvas.drawLine(baseBoardRect.left, my, baseBoardRect.right, my, symLinePaint);
            }
        }

        // 5) 像素画板青色高亮边框
        boardBorderPaint.setStrokeWidth(Math.max(1.5f, 2.5f / viewScale));
        canvas.drawRect(baseBoardRect, boardBorderPaint);

        canvas.restore();
    }

    private boolean isShapeTool() {
        return tool == Tool.LINE || tool == Tool.RECT || tool == Tool.CIRCLE;
    }

    @Override public boolean onTouchEvent(MotionEvent ev) {
        PixelLayer active = getActiveLayer();
        if (active == null) return false;
        int action = ev.getActionMasked();

        if (action == MotionEvent.ACTION_POINTER_DOWN && ev.getPointerCount() == 2) {
            if (drawingActive) {
                if (beforeStrokePixels != null) {
                    active.bitmap.setPixels(beforeStrokePixels, 0, gridW, 0, 0, gridW, gridH);
                }
                previewBitmap.eraseColor(0);
                drawingActive = false;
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
                    float newScale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, viewScale * factor));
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

        int[] cell = screenToGrid(ev.getX(), ev.getY());
        int gx = cell[0], gy = cell[1];

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                if (gx < 0 || gy < 0 || gx >= gridW || gy >= gridH) return true;
                if (tool == Tool.EYEDROPPER) {
                    pickPixelColor(gx, gy);
                    return true;
                }
                if (!active.visible) return true;
                if (tool == Tool.FILL) {
                    performPixelFill(active, gx, gy);
                    return true;
                }
                beforeStrokePixels = new int[gridW * gridH];
                active.bitmap.getPixels(beforeStrokePixels, 0, gridW, 0, 0, gridW, gridH);
                drawingActive = true;
                startGx = lastGx = curGx = gx;
                startGy = lastGy = curGy = gy;
                if (isShapeTool()) {
                    renderShapePreview();
                } else {
                    plotLineOnBitmap(active.bitmap, gx, gy, gx, gy);
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (!drawingActive) return true;
                int cgx = Math.max(0, Math.min(gridW - 1, gx));
                int cgy = Math.max(0, Math.min(gridH - 1, gy));
                curGx = cgx;
                curGy = cgy;
                if (isShapeTool()) {
                    renderShapePreview();
                } else {
                    plotLineOnBitmap(active.bitmap, lastGx, lastGy, cgx, cgy);
                    lastGx = cgx;
                    lastGy = cgy;
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!drawingActive) return true;
                drawingActive = false;
                if (action == MotionEvent.ACTION_CANCEL) {
                    if (beforeStrokePixels != null) {
                        active.bitmap.setPixels(beforeStrokePixels, 0, gridW, 0, 0, gridW, gridH);
                    }
                    previewBitmap.eraseColor(0);
                    invalidate();
                    return true;
                }
                if (isShapeTool()) {
                    Canvas c = new Canvas(active.bitmap);
                    c.drawBitmap(previewBitmap, 0, 0, bmpPaint);
                    previewBitmap.eraseColor(0);
                }
                pushUndo(active, beforeStrokePixels);
                beforeStrokePixels = null;
                hasDrawnAnything = true;
                invalidate();
                notifyState();
                return true;
        }
        return super.onTouchEvent(ev);
    }

    private void renderShapePreview() {
        previewBitmap.eraseColor(0);
        if (tool == Tool.LINE) {
            drawBresenham(previewBitmap, startGx, startGy, curGx, curGy, brushColor, false);
        } else if (tool == Tool.RECT) {
            drawPixelRect(previewBitmap, startGx, startGy, curGx, curGy, brushColor);
        } else if (tool == Tool.CIRCLE) {
            drawPixelEllipse(previewBitmap, startGx, startGy, curGx, curGy, brushColor);
        }
    }

    private void plotLineOnBitmap(Bitmap bmp, int x0, int y0, int x1, int y1) {
        int col = tool == Tool.ERASER ? 0 : brushColor;
        boolean dither = tool == Tool.DITHER;
        drawBresenham(bmp, x0, y0, x1, y1, col, dither);
    }

    private void drawBresenham(Bitmap bmp, int x0, int y0, int x1, int y1, int col, boolean dither) {
        int s = Math.max(1, brushSize);
        int cx0 = x0 / s, cy0 = y0 / s;
        int cx1 = x1 / s, cy1 = y1 / s;
        int dx = Math.abs(cx1 - cx0);
        int dy = Math.abs(cy1 - cy0);
        int sx = cx0 < cx1 ? 1 : -1;
        int sy = cy0 < cy1 ? 1 : -1;
        int err = dx - dy;
        while (true) {
            stampCellWithSymmetry(bmp, cx0, cy0, col, dither);
            if (cx0 == cx1 && cy0 == cy1) break;
            int e2 = err * 2;
            if (e2 > -dy) { err -= dy; cx0 += sx; }
            if (e2 < dx) { err += dx; cy0 += sy; }
        }
    }

    private void drawPixelRect(Bitmap bmp, int x0, int y0, int x1, int y1, int col) {
        int s = Math.max(1, brushSize);
        int l = Math.min(x0 / s, x1 / s), r = Math.max(x0 / s, x1 / s);
        int t = Math.min(y0 / s, y1 / s), b = Math.max(y0 / s, y1 / s);
        for (int cx = l; cx <= r; cx++) {
            stampCellWithSymmetry(bmp, cx, t, col, false);
            stampCellWithSymmetry(bmp, cx, b, col, false);
        }
        for (int cy = t; cy <= b; cy++) {
            stampCellWithSymmetry(bmp, l, cy, col, false);
            stampCellWithSymmetry(bmp, r, cy, col, false);
        }
    }

    private void drawPixelEllipse(Bitmap bmp, int x0, int y0, int x1, int y1, int col) {
        int s = Math.max(1, brushSize);
        int l = Math.min(x0 / s, x1 / s), r = Math.max(x0 / s, x1 / s);
        int t = Math.min(y0 / s, y1 / s), b = Math.max(y0 / s, y1 / s);
        double mcx = (l + r) * 0.5;
        double mcy = (t + b) * 0.5;
        double rx = Math.max(0.5, (r - l) * 0.5);
        double ry = Math.max(0.5, (b - t) * 0.5);
        int steps = Math.max(16, (int) Math.ceil(2.0 * Math.PI * Math.max(rx, ry) * 1.5));
        for (int i = 0; i < steps; i++) {
            double ang = (2.0 * Math.PI * i) / steps;
            int cx = (int) Math.round(mcx + Math.cos(ang) * rx);
            int cy = (int) Math.round(mcy + Math.sin(ang) * ry);
            stampCellWithSymmetry(bmp, cx, cy, col, false);
        }
    }

    /** 按当前笔尖格数（1/2/3/4/8/16px）精确对齐画布网格格落色，并自动支持四档对称镜面。 */
    private void stampCellWithSymmetry(Bitmap bmp, int cellX, int cellY, int col, boolean dither) {
        int s = Math.max(1, brushSize);
        int cols = Math.max(1, gridW / s);
        int rows = Math.max(1, gridH / s);
        int mx = cols - 1 - cellX;
        int my = rows - 1 - cellY;
        fillGridCell(bmp, cellX, cellY, s, col, dither);
        if (symmetry == Symmetry.HORIZONTAL || symmetry == Symmetry.QUAD) {
            fillGridCell(bmp, mx, cellY, s, col, dither);
        }
        if (symmetry == Symmetry.VERTICAL || symmetry == Symmetry.QUAD) {
            fillGridCell(bmp, cellX, my, s, col, dither);
        }
        if (symmetry == Symmetry.QUAD) {
            fillGridCell(bmp, mx, my, s, col, dither);
        }
    }

    private void fillGridCell(Bitmap bmp, int cellX, int cellY, int s, int col, boolean dither) {
        if (dither && ((cellX + cellY) & 1) != 0) return;
        int x0 = cellX * s;
        int y0 = cellY * s;
        for (int dy = 0; dy < s; dy++) {
            int y = y0 + dy;
            if (y < 0 || y >= gridH) continue;
            for (int dx = 0; dx < s; dx++) {
                int x = x0 + dx;
                if (x < 0 || x >= gridW) continue;
                bmp.setPixel(x, y, col);
            }
        }
    }

    private void pickPixelColor(int gx, int gy) {
        for (int i = layers.size() - 1; i >= 0; i--) {
            PixelLayer l = layers.get(i);
            if (!l.visible) continue;
            int px = l.bitmap.getPixel(gx, gy);
            if (Color.alpha(px) > 10) {
                brushColor = (0xFF000000 | px);
                if (listener != null) listener.onColorPicked(brushColor);
                notifyState();
                return;
            }
        }
    }

    private void performPixelFill(PixelLayer active, int sx, int sy) {
        int[] before = new int[gridW * gridH];
        active.bitmap.getPixels(before, 0, gridW, 0, 0, gridW, gridH);
        int[] pixels = before.clone();

        List<int[]> seeds = new ArrayList<>();
        seeds.add(new int[]{ sx, sy });
        if (symmetry == Symmetry.HORIZONTAL || symmetry == Symmetry.QUAD) seeds.add(new int[]{ gridW - 1 - sx, sy });
        if (symmetry == Symmetry.VERTICAL || symmetry == Symmetry.QUAD) seeds.add(new int[]{ sx, gridH - 1 - sy });
        if (symmetry == Symmetry.QUAD) seeds.add(new int[]{ gridW - 1 - sx, gridH - 1 - sy });

        boolean changed = false;
        int[] stack = new int[gridW * gridH + 16];
        for (int[] seed : seeds) {
            int fx = seed[0], fy = seed[1];
            if (fx < 0 || fy < 0 || fx >= gridW || fy >= gridH) continue;
            int target = pixels[fy * gridW + fx];
            if (target == brushColor) continue;

            int sp = 0;
            stack[sp++] = fy * gridW + fx;
            while (sp > 0) {
                int idx = stack[--sp];
                if (pixels[idx] != target) continue;
                pixels[idx] = brushColor;
                changed = true;
                int y = idx / gridW, x = idx - y * gridW;
                if (x > 0 && pixels[idx - 1] == target) stack[sp++] = idx - 1;
                if (x < gridW - 1 && pixels[idx + 1] == target) stack[sp++] = idx + 1;
                if (y > 0 && pixels[idx - gridW] == target) stack[sp++] = idx - gridW;
                if (y < gridH - 1 && pixels[idx + gridW] == target) stack[sp++] = idx + gridW;
            }
        }

        if (!changed) return;
        active.bitmap.setPixels(pixels, 0, gridW, 0, 0, gridW, gridH);
        pushUndo(active, before);
        hasDrawnAnything = true;
        invalidate();
        notifyState();
    }

    public void clearActiveLayer() {
        PixelLayer active = getActiveLayer();
        if (active == null) return;
        int[] before = new int[gridW * gridH];
        active.bitmap.getPixels(before, 0, gridW, 0, 0, gridW, gridH);
        active.bitmap.eraseColor(0);
        pushUndo(active, before);
        invalidate();
        notifyState();
    }

    private void pushUndo(PixelLayer active, int[] before) {
        if (active == null || before == null) return;
        int[] after = new int[gridW * gridH];
        active.bitmap.getPixels(after, 0, gridW, 0, 0, gridW, gridH);
        redoStack.clear();
        undoStack.push(new UndoEntry(active.id, gridW, gridH, before, after));
        while (undoStack.size() > MAX_UNDO) undoStack.removeLast();
    }

    private PixelLayer findLayerById(int id) {
        for (PixelLayer l : layers) {
            if (l.id == id) return l;
        }
        return null;
    }

    public void undo() {
        while (!undoStack.isEmpty()) {
            UndoEntry e = undoStack.pop();
            PixelLayer t = findLayerById(e.layerId);
            if (t != null && e.w == gridW && e.h == gridH) {
                t.bitmap.setPixels(e.before, 0, gridW, 0, 0, gridW, gridH);
                redoStack.push(e);
                invalidate();
                notifyState();
                return;
            }
        }
        notifyState();
    }

    public void redo() {
        while (!redoStack.isEmpty()) {
            UndoEntry e = redoStack.pop();
            PixelLayer t = findLayerById(e.layerId);
            if (t != null && e.w == gridW && e.h == gridH) {
                t.bitmap.setPixels(e.after, 0, gridW, 0, 0, gridW, gridH);
                undoStack.push(e);
                invalidate();
                notifyState();
                return;
            }
        }
        notifyState();
    }

    /** 预留给后续保存功能的整数倍高清像素导出。 */
    public Bitmap exportCompositeBitmap(int scale) {
        int s = Math.max(1, scale);
        Bitmap out = Bitmap.createBitmap(gridW * s, gridH * s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Rect src = new Rect(0, 0, gridW, gridH);
        Rect dst = new Rect(0, 0, gridW * s, gridH * s);
        for (PixelLayer l : layers) {
            if (l.visible) c.drawBitmap(l.bitmap, src, dst, bmpPaint);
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
