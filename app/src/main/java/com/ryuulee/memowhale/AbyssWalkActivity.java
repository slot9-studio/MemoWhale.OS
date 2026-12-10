package com.ryuulee.memowhale;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.FrameLayout;

import com.ryuulee.memowhale.ui.UiTheme;

/**
 * 工具箱神秘乱码入口 · 纯黑背影独行空间。
 *
 * <p>极简压迫感演出：纯黑背景（#000000），除左上角一枚极简返回按钮外无任何 UI 元素，
 * 画面中央循环播放沾血的猫若依背影向前行走的多帧像素动画。</p>
 */
public class AbyssWalkActivity extends Activity {

    private AbyssWalkView walkView;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 记录已踏入纯黑背影空间：回到联系开发者后点击「...」才会逐步触发真结局线索
        RuoyiTakeover.markAbyssVisited(this);

        Window win = getWindow();
        if (win != null && Build.VERSION.SDK_INT >= 21) {
            win.setStatusBarColor(0xFF000000);
            win.setNavigationBarColor(0xFF000000);
            if (Build.VERSION.SDK_INT >= 23) {
                View decor = win.getDecorView();
                int flags = decor.getSystemUiVisibility();
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                decor.setSystemUiVisibility(flags);
            }
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        walkView = new AbyssWalkView(this);
        root.addView(walkView, new FrameLayout.LayoutParams(-1, -1));

        // 唯一 UI 元素：左上角极简返回按钮
        Button backBtn = new Button(this);
        backBtn.setText("‹ 返回");
        backBtn.setAllCaps(false);
        backBtn.setTextSize(12.5f);
        backBtn.setTextColor(0xFFA0A0A8);
        backBtn.setPadding(UiTheme.dp(this, 12), UiTheme.dp(this, 6),
                UiTheme.dp(this, 12), UiTheme.dp(this, 6));
        backBtn.setMinHeight(0);
        backBtn.setMinimumHeight(0);
        backBtn.setMinWidth(0);
        backBtn.setMinimumWidth(0);

        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(0xCC111115);
        btnBg.setStroke(Math.max(1, UiTheme.dp(this, 1)), 0xFF3A3A44);
        btnBg.setCornerRadius(0f);
        backBtn.setBackground(btnBg);
        backBtn.setOnClickListener(v -> finish());

        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        blp.setMargins(UiTheme.dp(this, 14), UiTheme.dp(this, 14), 0, 0);
        root.addView(backBtn, blp);

        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume();
        if (walkView != null) walkView.startAnim();
    }

    @Override protected void onPause() {
        super.onPause();
        if (walkView != null) walkView.stopAnim();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (walkView != null) walkView.release();
    }

    /** 纯黑空间中央 6 帧向前行走循环渲染 View（独立 SystemClock 计时，不受系统关动画影响）。 */
    private static final class AbyssWalkView extends View {
        private static final int FRAME_COUNT = 6;
        private static final long FRAME_MS = 155L;

        private final Bitmap[] frames = new Bitmap[FRAME_COUNT];
        private final Paint bmpPaint = new Paint(0);
        private final Paint shadowPaint = new Paint(0);
        private final Rect dstRect = new Rect();
        private boolean running = false;
        private long startMs = 0L;
        private int curFrame = 0;

        private final Runnable ticker = new Runnable() {
            @Override public void run() {
                if (!running) return;
                long elapsed = SystemClock.uptimeMillis() - startMs;
                int next = (int) ((elapsed / FRAME_MS) % FRAME_COUNT);
                if (next != curFrame) {
                    curFrame = next;
                    invalidate();
                }
                postOnAnimation(this);
            }
        };

        AbyssWalkView(Context ctx) {
            super(ctx);
            bmpPaint.setFilterBitmap(false);
            bmpPaint.setAntiAlias(false);
            shadowPaint.setAntiAlias(false);
            loadFrames(ctx);
        }

        private void loadFrames(Context ctx) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inScaled = false;
            for (int i = 0; i < FRAME_COUNT; i++) {
                String key = "ruoyi_abyss_walk_" + i;
                Bitmap ov = com.ryuulee.memowhale.ui.UiTheme.current().getBitmap(key);
                if (ov != null && !ov.isRecycled()) {
                    frames[i] = ov;
                    continue;
                }
                int id = ctx.getResources().getIdentifier(
                        key, "drawable", ctx.getPackageName());
                if (id != 0) {
                    frames[i] = BitmapFactory.decodeResource(ctx.getResources(), id, opts);
                }
            }
        }

        void startAnim() {
            if (running) return;
            running = true;
            startMs = SystemClock.uptimeMillis();
            removeCallbacks(ticker);
            postOnAnimation(ticker);
            invalidate();
        }

        void stopAnim() {
            running = false;
            removeCallbacks(ticker);
        }

        void release() {
            stopAnim();
            for (int i = 0; i < frames.length; i++) {
                if (frames[i] != null && !frames[i].isRecycled()) {
                    frames[i].recycle();
                }
                frames[i] = null;
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            canvas.drawColor(0xFF000000);

            Bitmap bmp = frames[curFrame];
            if (bmp == null || bmp.isRecycled()) bmp = frames[0];
            if (bmp == null || bmp.isRecycled()) return;

            // 居中略偏下，保留大片纯黑压迫感留白
            float targetH = h * 0.48f;
            float scale = Math.min((w * 0.72f) / bmp.getWidth(), targetH / bmp.getHeight());
            int dw = Math.max(1, Math.round(bmp.getWidth() * scale));
            int dh = Math.max(1, Math.round(bmp.getHeight() * scale));
            int left = (w - dw) / 2;
            int top  = (int) ((h - dh) * 0.54f);

            // 极微弱暗血色像素脚底投影，衬出向前迈步落地感
            int footY = top + dh - Math.max(6, dh / 48);
            int halfSw = (int) (dw * 0.24f);
            shadowPaint.setColor(0x3828040A);
            canvas.drawRect(w / 2 - halfSw, footY - 4, w / 2 + halfSw, footY + 6, shadowPaint);

            dstRect.set(left, top, left + dw, top + dh);
            canvas.drawBitmap(bmp, null, dstRect, bmpPaint);
        }
    }
}
