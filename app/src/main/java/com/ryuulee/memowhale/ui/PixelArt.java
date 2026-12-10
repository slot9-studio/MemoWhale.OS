package com.ryuulee.memowhale.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;

import com.ryuulee.memowhale.Providers;

import java.util.HashMap;
import java.util.Map;

/**
 * 银狼 LV.999 赛博像素艺术引擎（纯原生 Android Canvas，关闭抗锯齿、严格整数像素格）。
 * 包含：8-bit 像素精灵矩阵、5x7 故障重影点阵字、阶梯缺角像素弹窗、街机按压立体按键、
 * 像素警戒斜纹、CRT 扫描线故障背景与分格像素能量槽。
 */
public final class PixelArt {

    private PixelArt() { }

    // ---- 8-bit 像素精灵调色板字符映射（动态跟随机皮肤 SkinPack 色板）----
    // '.' 透明  'K' 深边  'P' 主强调  'D' 暗影  'L' 高光
    // 'C' 次强调青 'M' 点缀粉 'G' 状态绿  'Y' 状态黄  'W' 正文白  'S' 边框灰
    private static int charColor(char ch, SkinPack p) {
        SkinPack sp = (p != null) ? p : UiTheme.current();
        switch (ch) {
            case 'K': return sp.isDark() ? SkinPack.blend(sp.page, 0xFF000000, 0.35f) : sp.borderStrong();
            case 'P': return sp.accent;
            case 'D': return SkinPack.blend(sp.accent, sp.page, 0.45f);
            case 'L': return SkinPack.blend(sp.accent, sp.text, 0.45f);
            case 'C': return sp.accentAlt;
            case 'M': return sp.accentPink;
            case 'G': return sp.ok;
            case 'Y': return sp.warn;
            case 'R': return sp.err;
            case 'W': return sp.text;
            case 'S': return sp.borderStrong();
            default:  return 0;
        }
    }

    /** 银狼风赛博霓虹小鲸鱼（18x14）：头顶霓虹青数据喷泉 + 戴骇客品红像素护目镜 + 电光紫鲸身。 */
    public static final String[] SPRITE_NEON_WHALE = {
            "....C..C..........",
            "...C.CC.C.........",
            ".....CC...........",
            "....KKKKKK........",
            "..KKLLLLPPKK....K.",
            ".KLPPPPPPPPPK..KCK",
            "KLPPMMMMWPPPK.KPPK",
            "KLPPKKKKKPPPPKPPDK",
            "KPPPPPPPPPPPPPPDK.",
            "KPPDDPPPPPPPPDDK..",
            ".KKDDDDDDDDDDKK...",
            "...KKKKKKKKKK.....",
            ".G..........C..M..",
            "....C..........G.."
    };

    /** 银狼标志性游戏手柄小徽章（15x10）：十字键 D-Pad + 品红/霓虹青 A/B 键。 */
    public static final String[] SPRITE_GAMEPAD = {
            "..KKKKKKKKKKK..",
            ".KSSSSSSSSSSSK.",
            "KSSCSSSSSSSSMSK",
            "KSCWCSSSSSSMWSK",
            "KSSCSSSSCSMSMSK",
            "KSSSSSSCWCSSSSK",
            "KSSSSSSSCSSSSSK",
            ".KSSKSSSSSKSSK.",
            "..KK..KKK..KK..",
            "..............."
    };

    /** 8-bit 像素 AI 芯片图标（11x11）。 */
    public static final String[] SPRITE_CHIP = {
            "..C..C..C..",
            ".KKKKKKKKK.",
            "CKPPPPPPPKC",
            ".KPPLLLPPK.",
            "CKPLWWCLPKC",
            ".KPLCWWLPK.",
            "CKPLCCCLPKC",
            ".KPPDDDDPK.",
            "CKPPPPPPPKC",
            ".KKKKKKKKK.",
            "..C..C..C.."
    };

    /** 8-bit 像素警告三角图标（11x10）。 */
    public static final String[] SPRITE_WARNING = {
            ".....K.....",
            "....KYK....",
            "...KYYYK...",
            "...KYKYK...",
            "..KYYKYYK..",
            "..KYYKYYK..",
            ".KYYYKYYYK.",
            ".KYYYKYYYK.",
            "KYYYYKYYYYK",
            "KKKKKKKKKKK"
    };

    /** 8-bit 像素网页传送门/显示器图标（11x10）。 */
    public static final String[] SPRITE_PORTAL = {
            ".KKKKKKKKK.",
            "KCCCCCCCCCK",
            "KCKKKKKKKCK",
            "KCKM.W.GKCK",
            "KCK..C..KCK",
            "KCK.CCC.KCK",
            "KCKKKKKKKCK",
            ".KKKKKKKKK.",
            "....KKK....",
            "..KKKKKKK.."
    };

    /** 8-bit 像素星核菱形 / 闪电徽标（9x9）。 */
    public static final String[] SPRITE_SPARK = {
            "....C....",
            "...CCC...",
            "..CWWWC..",
            ".CWWMWWC.",
            "CCWMMMWCC",
            ".CWWMWWC.",
            "..CWWWC..",
            "...CCC...",
            "....C...."
    };

    /** 底栏 Tab 图标 · 备忘（9x9 像素记事卡/软盘）。 */
    public static final String[] SPRITE_TAB_MEMO = {
            ".KKKKKKK.",
            "KPPPPPPPK",
            "KPWWWWWPK",
            "KPWPPPWPK",
            "KPPPPPPPK",
            "KPCCCCCPK",
            "KPCWWWC.K",
            "KPPPPPPPK",
            ".KKKKKKK."
    };

    /** 底栏 Tab 图标 · 预设（9x9 像素闪电快捷标）。 */
    public static final String[] SPRITE_TAB_PRESET = {
            "....KKK..",
            "...KGGK..",
            "..KGGGK..",
            ".KGGWWKK.",
            "KGGGGGGGK",
            ".KKKGGGK.",
            "...KGGK..",
            "..KGGK...",
            "..KKK...."
    };

    /** 底栏 Tab 图标 · 圆桌（9x9 四色全息像素圆桌环）。 */
    public static final String[] SPRITE_TAB_CIRCLE = {
            "..PP.CC..",
            ".PPP.CCC.",
            "PP.....CC",
            "P..KCK..C",
            "...CWC...",
            "M..KCK..Y",
            "MM.....YY",
            ".MMM.YYY.",
            "..MM.YY.."
    };

    /** 底栏 Tab 图标 · 我的（9x9 像素小鲸鱼头像）。 */
    public static final String[] SPRITE_TAB_MINE = {
            "..C.C....",
            "...C.....",
            ".KKKKKK..",
            "KLLPPPK.K",
            "KPMWPPKKP",
            "KPPPPPPPK",
            ".KDDDDDK.",
            "..KKKKK..",
            "........."
    };

    /** 回收站图标（9x9 像素垃圾桶）。 */
    public static final String[] SPRITE_TRASH = {
            "...CCC...",
            ".CCCCCCC.",
            "..KWWWK..",
            ".CPKPKPC.",
            ".CPKPKPC.",
            ".CPKPKPC.",
            ".CPKPKPC.",
            "..CCCCC..",
            "........."
    };

    /** 底栏 Tab 图标 · 工具（9x9 像素终端 OS 桌面屏 >_，面板五的入口标记）。 */
    public static final String[] SPRITE_TAB_TOOL = {
            ".CCCCCCC.",
            "CWWWWWWWC",
            "CKKKKKKKC",
            "CKPKKKKKC",
            "CKKPKKKKC",
            "CKPKCCCKC",
            "CKKKKKKKC",
            ".CCCCCCC.",
            "..PPPPP.."
    };

    /** 存档条页签迷你 7x7 像素软盘图标（常规备忘）。 */
    public static final String[] SPRITE_MINI_DISK = {
            "KKKKKK.",
            "KPWWPKK",
            "KPWWPPK",
            "KPPPPPK",
            "KPCCCPK",
            "KPCWWPK",
            "KKKKKKK"
    };

    /** 存档条页签迷你 7x7 发光像素星（AI 已答存档）。 */
    public static final String[] SPRITE_MINI_STAR = {
            "...Y...",
            "..YWY..",
            "YYWWWYY",
            ".YWWWY.",
            "..YWY..",
            ".YY.YY.",
            "Y.....Y"
    };

    /** 通用 8-bit 像素精灵绘制控件（零抗锯齿，每格 pixelDp 整数渲染；支持可选单色染色与 SkinPack）。 */
    public static final class PixelSpriteView extends View {
        private final String[] rows;
        private final int cols;
        private final int pixelPx;
        private final int tintColor;
        private final SkinPack skin;
        private final Paint paint = new Paint();

        public PixelSpriteView(Context ctx, String[] rows, int pixelDp) {
            this(ctx, rows, pixelDp, 0, UiTheme.current());
        }

        public PixelSpriteView(Context ctx, String[] rows, int pixelDp, int tintColor) {
            this(ctx, rows, pixelDp, tintColor, UiTheme.current());
        }

        public PixelSpriteView(Context ctx, String[] rows, int pixelDp, int tintColor, SkinPack skin) {
            super(ctx);
            this.rows = rows;
            this.cols = rows.length == 0 ? 0 : rows[0].length();
            this.pixelPx = Math.max(2, UiTheme.dp(ctx, pixelDp));
            this.tintColor = tintColor;
            this.skin = (skin != null) ? skin : UiTheme.current();
            paint.setAntiAlias(false);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            setMeasuredDimension(cols * pixelPx, rows.length * pixelPx);
        }

        @Override protected void onDraw(Canvas c) {
            int ox = (getWidth() - cols * pixelPx) / 2;
            int oy = (getHeight() - rows.length * pixelPx) / 2;
            for (int r = 0; r < rows.length; r++) {
                String line = rows[r];
                for (int col = 0; col < line.length(); col++) {
                    char ch = line.charAt(col);
                    int colVal = charColor(ch, skin);
                    if (colVal == 0) continue;
                    if (tintColor != 0) {
                        colVal = (ch == 'K') ? skin.border : tintColor;
                    }
                    paint.setColor(colVal);
                    int x = ox + col * pixelPx;
                    int y = oy + r * pixelPx;
                    c.drawRect(x, y, x + pixelPx, y + pixelPx, paint);
                }
            }
        }
    }

    // ---- 5x7 复古点阵像素字体（专为 LV.999 / WARNING / DECK 等卖点标题打造）----
    private static final Map<Character, String[]> FONT_5X7 = new HashMap<>();
    static {
        FONT_5X7.put('L', new String[]{"10000","10000","10000","10000","10000","10000","11111"});
        FONT_5X7.put('V', new String[]{"10001","10001","10001","10001","10001","01010","00100"});
        FONT_5X7.put('9', new String[]{"01110","10001","10001","01111","00001","00010","11100"});
        FONT_5X7.put('0', new String[]{"01110","10011","10101","10101","11001","10001","01110"});
        FONT_5X7.put('1', new String[]{"00100","01100","00100","00100","00100","00100","01110"});
        FONT_5X7.put('2', new String[]{"01110","10001","00001","00110","01000","10000","11111"});
        FONT_5X7.put('3', new String[]{"11110","00001","00001","01110","00001","00001","11110"});
        FONT_5X7.put('4', new String[]{"00010","00110","01010","10010","11111","00010","00010"});
        FONT_5X7.put('5', new String[]{"11111","10000","11110","00001","00001","10001","01110"});
        FONT_5X7.put('6', new String[]{"00110","01000","10000","11110","10001","10001","01110"});
        FONT_5X7.put('7', new String[]{"11111","00001","00010","00100","01000","01000","01000"});
        FONT_5X7.put('8', new String[]{"01110","10001","10001","01110","10001","10001","01110"});
        FONT_5X7.put('.', new String[]{"000","000","000","000","000","110","110"});
        FONT_5X7.put(':', new String[]{"000","110","110","000","110","110","000"});
        FONT_5X7.put('/', new String[]{"00001","00010","00010","00100","01000","01000","10000"});
        FONT_5X7.put('-', new String[]{"0000","0000","0000","1111","0000","0000","0000"});
        FONT_5X7.put(' ', new String[]{"000","000","000","000","000","000","000"});
        FONT_5X7.put('A', new String[]{"01110","10001","10001","11111","10001","10001","10001"});
        FONT_5X7.put('B', new String[]{"11110","10001","10001","11110","10001","10001","11110"});
        FONT_5X7.put('C', new String[]{"01110","10001","10000","10000","10000","10001","01110"});
        FONT_5X7.put('D', new String[]{"11110","10001","10001","10001","10001","10001","11110"});
        FONT_5X7.put('E', new String[]{"11111","10000","10000","11110","10000","10000","11111"});
        FONT_5X7.put('F', new String[]{"11111","10000","10000","11110","10000","10000","10000"});
        FONT_5X7.put('G', new String[]{"01110","10001","10000","10111","10001","10001","01110"});
        FONT_5X7.put('H', new String[]{"10001","10001","10001","11111","10001","10001","10001"});
        FONT_5X7.put('I', new String[]{"01110","00100","00100","00100","00100","00100","01110"});
        FONT_5X7.put('K', new String[]{"10001","10010","10100","11000","10100","10010","10001"});
        FONT_5X7.put('M', new String[]{"10001","11011","10101","10101","10001","10001","10001"});
        FONT_5X7.put('N', new String[]{"10001","11001","10101","10011","10001","10001","10001"});
        FONT_5X7.put('O', new String[]{"01110","10001","10001","10001","10001","10001","01110"});
        FONT_5X7.put('P', new String[]{"11110","10001","10001","11110","10000","10000","10000"});
        FONT_5X7.put('R', new String[]{"11110","10001","10001","11110","10100","10010","10001"});
        FONT_5X7.put('S', new String[]{"01111","10000","10000","01110","00001","00001","11110"});
        FONT_5X7.put('T', new String[]{"11111","00100","00100","00100","00100","00100","00100"});
        FONT_5X7.put('U', new String[]{"10001","10001","10001","10001","10001","10001","01110"});
        FONT_5X7.put('W', new String[]{"10001","10001","10001","10101","10101","11011","10001"});
        FONT_5X7.put('X', new String[]{"10001","10001","01010","00100","01010","10001","10001"});
        FONT_5X7.put('Y', new String[]{"10001","10001","01010","00100","00100","00100","00100"});
    }

    /** 5x7 点阵像素字控件：支持银狼风格青/品红双色 Glitch 故障重影。 */
    public static final class PixelTextView extends View {
        private final String text;
        private final int cellPx;
        private final int mainColor;
        private final int glitchA;
        private final int glitchB;
        private final Paint paint = new Paint();

        public PixelTextView(Context ctx, String text, int cellDp, int mainColor, int glitchA, int glitchB) {
            super(ctx);
            this.text = text == null ? "" : text.toUpperCase();
            this.cellPx = Math.max(2, UiTheme.dp(ctx, cellDp));
            this.mainColor = mainColor;
            this.glitchA = glitchA;
            this.glitchB = glitchB;
            paint.setAntiAlias(false);
            paint.setStyle(Paint.Style.FILL);
        }

        private int totalCols() {
            int cols = 0;
            for (int i = 0; i < text.length(); i++) {
                String[] g = FONT_5X7.get(text.charAt(i));
                cols += (g == null ? 3 : g[0].length());
                if (i + 1 < text.length()) cols += 1;
            }
            return cols;
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int extra = (glitchA != 0 || glitchB != 0) ? cellPx * 2 : 0;
            setMeasuredDimension(totalCols() * cellPx + extra, 7 * cellPx + extra);
        }

        @Override protected void onDraw(Canvas c) {
            int pad = (glitchA != 0 || glitchB != 0) ? cellPx : 0;
            if (glitchA != 0) drawLayer(c, pad - cellPx, pad, glitchA);
            if (glitchB != 0) drawLayer(c, pad + cellPx, pad + (cellPx / 2), glitchB);
            drawLayer(c, pad, pad, mainColor);
        }

        private void drawLayer(Canvas c, int ox, int oy, int color) {
            paint.setColor(color);
            int curX = ox;
            for (int i = 0; i < text.length(); i++) {
                String[] g = FONT_5X7.get(text.charAt(i));
                if (g == null) { curX += 4 * cellPx; continue; }
                for (int r = 0; r < g.length; r++) {
                    String row = g[r];
                    for (int col = 0; col < row.length(); col++) {
                        if (row.charAt(col) == '1') {
                            int x = curX + col * cellPx;
                            int y = oy + r * cellPx;
                            c.drawRect(x, y, x + cellPx, y + cellPx, paint);
                        }
                    }
                }
                curX += (g[0].length() + 1) * cellPx;
            }
        }
    }

    /** 复古 RPG 分格像素能量槽（例如显示 4/6 家 AI 在线状态）。 */
    public static final class PixelGaugeView extends View {
        private int total = 6;
        private int active = 0;
        private final int px;
        private final SkinPack skin;
        private final Paint paint = new Paint();

        public PixelGaugeView(Context ctx) {
            this(ctx, UiTheme.current());
        }

        public PixelGaugeView(Context ctx, SkinPack skin) {
            super(ctx);
            this.px = Math.max(2, UiTheme.dp(ctx, 2));
            this.skin = (skin != null) ? skin : UiTheme.current();
            paint.setAntiAlias(false);
        }

        public void setValue(int active, int total) {
            this.active = Math.max(0, active);
            this.total = Math.max(1, total);
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= px * 4 || h <= px * 4) return;
            paint.setColor(skin.accentAlt);
            c.drawRect(px, 0, w - px, px, paint);
            c.drawRect(px, h - px, w - px, h, paint);
            c.drawRect(0, px, px, h - px, paint);
            c.drawRect(w - px, px, w, h - px, paint);

            paint.setColor(skin.inset());
            c.drawRect(px, px, w - px, h - px, paint);

            int innerL = px * 2, innerR = w - px * 2;
            int innerT = px * 2, innerB = h - px * 2;
            int gap = px * 2;
            int avail = Math.max(px, innerR - innerL - gap * (total - 1));
            int segW = Math.max(px * 2, avail / total);

            for (int i = 0; i < total; i++) {
                int sx = innerL + i * (segW + gap);
                int ex = Math.min(innerR, sx + segW);
                if (i < active) {
                    int fill = (i % 2 == 0) ? skin.ok : skin.accentAlt;
                    paint.setColor(fill);
                    c.drawRect(sx, innerT, ex, innerB, paint);
                    paint.setColor(0x88FFFFFF);
                    c.drawRect(sx, innerT, ex, Math.min(innerB, innerT + px), paint);
                } else {
                    paint.setColor(skin.surfaceAlt);
                    c.drawRect(sx, innerT, ex, innerB, paint);
                }
            }
        }
    }

    // ---- 像素阶梯弹窗 / 街机立体按钮 / 故障背景 Drawables（自动响应 SkinPack 与 pixel/flat 模式）----

    public static Drawable hackerCanvasBg(Context ctx) {
        return hackerCanvasBg(ctx, UiTheme.current());
    }

    public static Drawable hackerCanvasBg(Context ctx, SkinPack sp) {
        return new HackerCanvasDrawable(ctx, sp != null ? sp : UiTheme.current());
    }

    public static Drawable pixelWindow(Context ctx, int fillColor, int borderColor,
                                       int shadowColor, int titleBarColor, boolean hazardHeader) {
        return pixelWindow(ctx, UiTheme.current(), fillColor, borderColor, shadowColor, titleBarColor, hazardHeader);
    }

    public static Drawable pixelWindow(Context ctx, SkinPack sp, int fillColor, int borderColor,
                                       int shadowColor, int titleBarColor, boolean hazardHeader) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (!p.isPixelMode()) {
            return UiDrawables.accentTopCard(ctx, p, fillColor, borderColor, borderColor, false);
        }
        return new PixelWindowDrawable(ctx, p, fillColor, borderColor, shadowColor, titleBarColor, hazardHeader);
    }

    public static Drawable pixelButton(Context ctx, int fill, int border, int highlight,
                                       int pressedFill, boolean ditherPattern) {
        return pixelButton(ctx, UiTheme.current(), fill, border, highlight, pressedFill, ditherPattern);
    }

    public static Drawable pixelButton(Context ctx, SkinPack sp, int fill, int border, int highlight,
                                       int pressedFill, boolean ditherPattern) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (!p.isPixelMode()) {
            return UiDrawables.neonButton(ctx, p, fill, pressedFill, border, p.radiusButton);
        }
        StateListDrawable st = new StateListDrawable();
        st.addState(new int[]{ android.R.attr.state_pressed },
                new PixelButtonDrawable(ctx, p, pressedFill, border, highlight, true, ditherPattern));
        st.addState(new int[]{ },
                new PixelButtonDrawable(ctx, p, fill, border, highlight, false, ditherPattern));
        return st;
    }

    public static Drawable pixelInput(Context ctx, int focusBorderColor) {
        return pixelInput(ctx, UiTheme.current(), focusBorderColor);
    }

    public static Drawable pixelInput(Context ctx, SkinPack sp, int focusBorderColor) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        StateListDrawable st = new StateListDrawable();
        st.addState(new int[]{ android.R.attr.state_focused },
                new PixelBoxDrawable(ctx, p.inset(), focusBorderColor, p.pixelShadow()));
        st.addState(new int[]{ },
                new PixelBoxDrawable(ctx, p.inset(), p.borderInput(), p.pixelShadow()));
        return st;
    }

    public static Drawable hackerInput(Context ctx) {
        return hackerInput(ctx, UiTheme.current());
    }

    public static Drawable hackerInput(Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (!p.isPixelMode()) {
            return UiDrawables.inputField(ctx, p, p.ok);
        }
        int baseBg = SkinPack.blend(p.page, p.ok, 0.06f);
        int idleBorder = SkinPack.blend(p.border, p.ok, 0.40f);
        StateListDrawable st = new StateListDrawable();
        st.addState(new int[]{ android.R.attr.state_focused },
                new PixelBoxDrawable(ctx, baseBg, p.ok, p.pixelShadow()));
        st.addState(new int[]{ },
                new PixelBoxDrawable(ctx, baseBg, idleBorder, p.pixelShadow()));
        return st;
    }

    public static Drawable hackerTerminalWindow(Context ctx) {
        return hackerTerminalWindow(ctx, UiTheme.current());
    }

    public static Drawable hackerTerminalWindow(Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (!p.isPixelMode()) {
            return UiDrawables.accentTopCard(ctx, p, p.surface, p.ok, p.ok, false);
        }
        return new HackerTerminalWindowDrawable(ctx, p);
    }

    public static Drawable bannerOverlay(Context ctx, int accentColor) {
        return bannerOverlay(ctx, UiTheme.current(), accentColor);
    }

    public static Drawable bannerOverlay(Context ctx, SkinPack sp, int accentColor) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (!p.isPixelMode()) {
            return UiDrawables.neonButton(ctx, p, 0x00000000, 0x33FFFFFF, accentColor, p.radiusButton);
        }
        StateListDrawable st = new StateListDrawable();
        st.addState(new int[]{ android.R.attr.state_pressed },
                new PixelBannerFrameDrawable(ctx, accentColor, true));
        st.addState(new int[]{ },
                new PixelBannerFrameDrawable(ctx, accentColor, false));
        return st;
    }

    /**
     * 吃无敌星/开挂满级彩虹流动像素按钮！
     * 使用原生 Background Drawable 绘制（彻底规避 singleLine TextView mScrollX 偏移坑），
     * 选中态时外围阶梯像素边框 + 内部斜向无敌星流光扫带 + 闪烁十字星尘按 12 色街机彩虹实时跑马流动；
     * 页面不可见或销毁时自动停帧，零耗电零内存泄漏。
     */
    public static final class RainbowPixelButton extends android.widget.Button {
        private static final int[] RAINBOW = {
                0xFFFF2E97, // 骇客品红
                0xFFFF4D4D, // 街机红
                0xFFFF9E2C, // 霓虹橙
                0xFFFFE53B, // 无敌金黄
                0xFF8CFF32, // 酸橙绿
                0xFF2BFFB4, // 荧光薄荷
                0xFF00E5FF, // 霓虹青
                0xFF2E9BFF, // 赛博天蓝
                0xFF5D6BFF, // 电光蓝
                0xFF9E52FF, // 银狼电光紫
                0xFFE048FF, // 极光紫红
                0xFFFF3CAC  // 樱桃霓虹粉
        };

        private final RainbowPixelDrawable rainbowBg;
        private final SkinPack skin;
        private boolean rainbowOn = false;
        private int phase = 0;
        private boolean running = false;

        private final Runnable ticker = new Runnable() {
            @Override public void run() {
                if (!running || !rainbowOn) return;
                phase = (phase + 1) % RAINBOW.length;
                rainbowBg.setState(phase, isPressed());
                invalidate();
                postDelayed(this, 75L);
            }
        };

        public RainbowPixelButton(Context ctx) {
            this(ctx, UiTheme.current());
        }

        public RainbowPixelButton(Context ctx, SkinPack skin) {
            super(ctx);
            this.skin = (skin != null) ? skin : UiTheme.current();
            this.rainbowBg = new RainbowPixelDrawable(ctx, this.skin);
            setAllCaps(false);
            setStateListAnimator(null);
        }

        public void setPhaseOffset(int offset) {
            this.phase = Math.abs(offset) % RAINBOW.length;
            rainbowBg.setState(phase, isPressed());
        }

        public void setRainbowActive(boolean on) {
            boolean useRainbow = on && skin.rainbowSelected && skin.isPixelMode();
            this.rainbowOn = useRainbow;
            if (useRainbow) {
                rainbowBg.setState(phase, isPressed());
                setBackground(rainbowBg);
                startAnim();
            } else {
                stopAnim();
                if (on) {
                    setBackground(UiDrawables.neonButton(getContext(), skin,
                            skin.buttonFill(skin.accent), skin.buttonPressed(skin.accent),
                            skin.accentAlt, skin.radiusButton));
                }
            }
            invalidate();
        }

        @Override protected void drawableStateChanged() {
            super.drawableStateChanged();
            if (rainbowOn) {
                rainbowBg.setState(phase, isPressed());
                invalidate();
            }
        }

        private void startAnim() {
            if (running || !rainbowOn) return;
            if (!isAttachedToWindow() || getWindowVisibility() != VISIBLE) return;
            running = true;
            removeCallbacks(ticker);
            postDelayed(ticker, 75L);
        }

        private void stopAnim() {
            running = false;
            removeCallbacks(ticker);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (rainbowOn) startAnim();
        }

        @Override protected void onDetachedFromWindow() {
            stopAnim();
            super.onDetachedFromWindow();
        }

        @Override protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility == VISIBLE && rainbowOn) startAnim();
            else stopAnim();
        }

        private static final class RainbowPixelDrawable extends Drawable {
            private final Paint p = new Paint();
            private final int px;
            private final SkinPack skin;
            private int phase = 0;
            private boolean pressed = false;

            RainbowPixelDrawable(Context ctx, SkinPack skin) {
                p.setAntiAlias(false);
                this.px = Math.max(2, UiTheme.dp(ctx, 2));
                this.skin = skin;
            }

            void setState(int phase, boolean pressed) {
                this.phase = phase;
                this.pressed = pressed;
                invalidateSelf();
            }

            @Override public void draw(Canvas c) {
                Rect b = getBounds();
                int w = b.width(), h = b.height();
                int sh = px;
                int ox = pressed ? sh : 0;
                int oy = pressed ? sh : 0;
                int l = b.left + ox, t = b.top + oy;
                int r = b.right - sh + ox, bt = b.bottom - sh + oy;
                if (w < px * 8 || h < px * 8) return;

                if (!pressed) {
                    p.setColor(skin.pixelShadow());
                    c.drawRect(l + sh + px, t + sh, r + sh - px, bt + sh, p);
                    c.drawRect(l + sh, t + sh + px, r + sh, bt + sh - px, p);
                }

                int innerL = l + px * 2, innerR = r - px * 2;
                int innerT = t + px * 2, innerB = bt - px * 2;
                p.setColor(pressed ? skin.buttonPressed(skin.accent) : skin.softTint(skin.accent));
                c.drawRect(innerL, innerT, innerR, innerB, p);

                // 3. 内部像素斜向无敌星彩虹扫光带（复古 8-bit 血条吃无敌道具既视感！）
                int tile = px * 2;
                for (int y = innerT; y < innerB; y += tile) {
                    int row = (y - innerT) / tile;
                    for (int x = innerL; x < innerR; x += tile) {
                        int col = (x - innerL) / tile;
                        int idx = (col + row + phase * 2) % RAINBOW.length;
                        // 顶部与底部更亮，中间克制透亮，文字像浮在虹光能量槽上
                        boolean edgeRow = (y == innerT) || (y + tile >= innerB);
                        int alpha = edgeRow ? 92 : 42;
                        p.setColor(UiDrawables.withAlpha(RAINBOW[idx], alpha));
                        c.drawRect(x, y, Math.min(innerR, x + tile), Math.min(innerB, y + tile), p);
                    }
                }

                // 4. 外圈 2 格粗 8-bit 逐格顺时针流动彩虹阶梯边框
                int seg = px * 3;
                int btW = px * 2;
                int stepIdx = 0;
                // 顶边（左 → 右）
                for (int x = l + px; x < r - px; x += seg) {
                    p.setColor(RAINBOW[(stepIdx + phase) % RAINBOW.length]);
                    c.drawRect(x, t, Math.min(r - px, x + seg), t + btW, p);
                    stepIdx++;
                }
                // 右边（上 → 下）
                for (int y = t + px; y < bt - px; y += seg) {
                    p.setColor(RAINBOW[(stepIdx + phase) % RAINBOW.length]);
                    c.drawRect(r - btW, y, r, Math.min(bt - px, y + seg), p);
                    stepIdx++;
                }
                // 底边（右 → 左）
                for (int x = r - px; x > l + px; x -= seg) {
                    p.setColor(RAINBOW[(stepIdx + phase) % RAINBOW.length]);
                    c.drawRect(Math.max(l + px, x - seg), bt - btW, x, bt, p);
                    stepIdx++;
                }
                // 左边（下 → 上）
                for (int y = bt - px; y > t + px; y -= seg) {
                    p.setColor(RAINBOW[(stepIdx + phase) % RAINBOW.length]);
                    c.drawRect(l, Math.max(t + px, y - seg), l + btW, y, p);
                    stepIdx++;
                }

                // 5. 闪烁白金像素无敌星小火花
                p.setColor(0xF5FFFFFF);
                int sx = innerL + px + ((phase * 3) % Math.max(1, (innerR - innerL - px * 4) / px)) * px;
                c.drawRect(sx, innerT + px, sx + px, innerT + px * 2, p);
                int sx2 = innerR - px * 2 - ((phase * 2) % Math.max(1, (innerR - innerL - px * 4) / px)) * px;
                c.drawRect(sx2, innerB - px * 2, sx2 + px, innerB - px, p);
            }

            @Override public void setAlpha(int alpha) { }
            @Override public void setColorFilter(ColorFilter cf) { }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        }
    }

    /** 8-bit 阶梯像素小方块胶囊（flat 模式下自动切为圆角胶囊）。 */
    public static Drawable pixelTag(Context ctx, int fill, int border) {
        return pixelTag(ctx, UiTheme.current(), fill, border);
    }

    public static Drawable pixelTag(Context ctx, SkinPack sp, int fill, int border) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (!p.isPixelMode()) {
            return UiDrawables.pill(ctx, p, fill, border);
        }
        return new PixelBoxDrawable(ctx, fill, border, p.pixelShadow());
    }

    /** 像素风顶栏：皮肤底色 + 底部交错强调像素方块流光边（若皮肤包提供 bar_top.png 则在 UiDrawables 优先覆写）。 */
    public static Drawable pixelTopBar(Context ctx) {
        return pixelTopBar(ctx, UiTheme.current());
    }

    public static Drawable pixelTopBar(Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (p.hasBitmap(SkinPack.RES_BAR_TOP) || !p.isPixelMode()) {
            return UiDrawables.topBar(ctx, p);
        }
        return new PixelEdgeBarDrawable(ctx, p, true);
    }

    /** 像素风底栏：皮肤底色 + 顶部交错强调像素方块流光边。 */
    public static Drawable pixelBottomBar(Context ctx) {
        return pixelBottomBar(ctx, UiTheme.current());
    }

    public static Drawable pixelBottomBar(Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (p.hasBitmap(SkinPack.RES_BAR_BOTTOM) || !p.isPixelMode()) {
            return UiDrawables.bottomBar(ctx, p);
        }
        return new PixelEdgeBarDrawable(ctx, p, false);
    }

    /** 8-bit 阶梯像素卡片（flat 模式下自动切为圆角卡片；支持 card_bg.png 覆写）。 */
    public static Drawable pixelCard(Context ctx, int fill, int border, int leftAccent) {
        return pixelCard(ctx, UiTheme.current(), fill, border, leftAccent);
    }

    public static Drawable pixelCard(Context ctx, SkinPack sp, int fill, int border, int leftAccent) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (!p.isPixelMode()) {
            return UiDrawables.cyberCard(ctx, p, fill, border, 0, leftAccent, 0);
        }
        return new PixelCardDrawable(ctx, p, fill, border, leftAccent);
    }

    /**
     * 主备忘页专属 · 异形 8-bit RPG 像素存档条（4 套伪随机异形轮廓 + 凸起页签耳朵 + 悬浮像素气泡/碎片/信号条）。
     * flat 模式下自动优雅降级为圆角左侧色条卡；按下态提供街机下沉亮边反馈。
     *
     * @param variantSeed 用于确定性选择 4 套异形变体与气泡微偏移（建议由 memo.id 推导，滚动不闪烁）
     */
    public static Drawable pixelSaveSlot(Context ctx, SkinPack sp, int accent, int variant, int jitterSeed) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (!p.isPixelMode()) {
            return UiDrawables.accentLeftCard(ctx, p, p.surface, accent);
        }
        int v = ((variant % 4) + 4) % 4;
        StateListDrawable st = new StateListDrawable();
        st.addState(new int[]{ android.R.attr.state_pressed },
                new PixelSaveSlotDrawable(ctx, p, accent, v, jitterSeed, true));
        st.addState(new int[]{ },
                new PixelSaveSlotDrawable(ctx, p, accent, v, jitterSeed, false));
        return st;
    }

    /** 8-bit 像素虚线分隔条（RPG 存档条内部正文字区与时间元信息区的分割线）。 */
    public static Drawable pixelDashedLine(Context ctx, SkinPack sp, int color) {
        return new PixelDashedLineDrawable(ctx, sp != null ? sp : UiTheme.current(), color);
    }

    /** 8-bit 阶梯像素 Spinner 选择槽（flat 模式下自动切为圆角选择框）。 */
    public static Drawable pixelSpinnerBox(Context ctx, int accentColor) {
        return pixelSpinnerBox(ctx, UiTheme.current(), accentColor);
    }

    public static Drawable pixelSpinnerBox(Context ctx, SkinPack sp, int accentColor) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (!p.isPixelMode()) {
            return UiDrawables.spinnerBox(ctx, p, accentColor);
        }
        return new PixelSpinnerDrawable(ctx, p, accentColor);
    }

    /** 选中态底栏 Tab 背景：深紫阶梯像素槽 + 顶部无敌星像素彩虹条（flat/非彩虹自动降级）。 */
    public static Drawable pixelBottomTabSelected(Context ctx) {
        return pixelBottomTabSelected(ctx, UiTheme.current());
    }

    public static Drawable pixelBottomTabSelected(Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (!p.isPixelMode()) {
            return UiDrawables.bottomTab(ctx, p, true);
        }
        return new PixelSelectedTabDrawable(ctx, p);
    }

    /** 8-bit 分格阶梯像素水平进度条。 */
    public static Drawable pixelProgressDrawable(Context ctx) {
        return pixelProgressDrawable(ctx, UiTheme.current());
    }

    public static Drawable pixelProgressDrawable(Context ctx, SkinPack sp) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (!p.isPixelMode()) {
            return UiDrawables.arcadeProgress(ctx, p);
        }
        Drawable bar = new PixelProgressBarDrawable(ctx, p);
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new Drawable[]{ bar });
        ld.setId(0, android.R.id.progress);
        return ld;
    }

    // ---------- 内部 Drawable 实现 ----------

    private static final class HackerCanvasDrawable extends Drawable {
        private final Paint p = new Paint();
        private final Paint bgBmpP = new Paint();
        private final int step;
        private final int blk;
        private final SkinPack skin;
        private final android.graphics.Bitmap pageBg;
        private final Rect srcRect = new Rect();

        HackerCanvasDrawable(Context ctx, SkinPack skin) {
            p.setAntiAlias(false);
            step = Math.max(3, UiTheme.dp(ctx, 3));
            blk = Math.max(6, UiTheme.dp(ctx, 7));
            this.skin = skin;
            this.pageBg = skin.getBitmap(SkinPack.RES_PAGE_BG);
            bgBmpP.setAntiAlias(!skin.isPixelMode());
            bgBmpP.setFilterBitmap(!skin.isPixelMode());
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            p.setColor(skin.page);
            c.drawRect(b, p);
            if (pageBg != null && !pageBg.isRecycled()) {
                int bw = pageBg.getWidth(), bh = pageBg.getHeight();
                if (bw > 0 && bh > 0) {
                    float scale = Math.max((float) b.width() / bw, (float) b.height() / bh);
                    int cw = Math.max(1, Math.round(b.width() / scale));
                    int ch = Math.max(1, Math.round(b.height() / scale));
                    int sx = Math.max(0, (bw - cw) / 2);
                    int sy = Math.max(0, (bh - ch) / 2);
                    srcRect.set(sx, sy, Math.min(bw, sx + cw), Math.min(bh, sy + ch));
                    c.drawBitmap(pageBg, srcRect, b, bgBmpP);
                }
            }
            if (!skin.isPixelMode() || skin.scanlineAlpha <= 0) return;

            int lineAlpha = Math.max(4, skin.scanlineAlpha * 3 / 4);
            p.setColor(SkinPack.withAlpha(skin.accent, lineAlpha));
            for (int y = b.top; y < b.bottom; y += step * 2) {
                c.drawRect(b.left, y, b.right, y + 1, p);
            }

            int blkAlpha = Math.min(80, skin.scanlineAlpha + 12);
            int[] cols = {
                    SkinPack.withAlpha(skin.accentAlt, blkAlpha),
                    SkinPack.withAlpha(skin.accent, blkAlpha),
                    SkinPack.withAlpha(skin.accentPink, blkAlpha),
                    SkinPack.withAlpha(skin.ok, blkAlpha)
            };
            int seed = 1337;
            for (int row = 0; row < b.height() / blk; row += 3) {
                seed = (seed * 1103515245 + 12345) & 0x7fffffff;
                int y = b.top + row * blk;
                p.setColor(cols[seed % cols.length]);
                int leftOff = (seed % 3) * blk;
                c.drawRect(b.left + leftOff, y, b.left + leftOff + blk, y + blk, p);

                seed = (seed * 1103515245 + 12345) & 0x7fffffff;
                p.setColor(cols[seed % cols.length]);
                int rightOff = ((seed % 3) + 1) * blk;
                c.drawRect(b.right - rightOff, y + blk, b.right - rightOff + blk, y + blk * 2, p);
            }
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    private static final class PixelWindowDrawable extends Drawable {
        private final Paint p = new Paint();
        private final int px;
        private final int headerH;
        private final SkinPack skin;
        private final int fillColor, borderColor, shadowColor, titleBarColor;
        private final boolean hazardHeader;

        PixelWindowDrawable(Context ctx, SkinPack skin, int fillColor, int borderColor, int shadowColor,
                            int titleBarColor, boolean hazardHeader) {
            p.setAntiAlias(false);
            this.px = Math.max(2, UiTheme.dp(ctx, 2));
            this.headerH = UiTheme.dp(ctx, 30);
            this.skin = skin;
            this.fillColor = fillColor;
            this.borderColor = borderColor;
            this.shadowColor = shadowColor;
            this.titleBarColor = titleBarColor;
            this.hazardHeader = hazardHeader;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int sh = px * 2;
            int l = b.left, t = b.top, r = b.right - sh, bt = b.bottom - sh;
            if (r - l < px * 8 || bt - t < headerH + px * 4) return;

            p.setColor(shadowColor);
            c.drawRect(l + sh + px, t + sh, r + sh - px, bt + sh, p);
            c.drawRect(l + sh, t + sh + px, r + sh, bt + sh - px, p);

            p.setColor(fillColor);
            c.drawRect(l + px, t + px, r - px, bt - px, p);

            int hb = Math.min(bt - px, t + headerH);
            p.setColor(titleBarColor);
            c.drawRect(l + px, t + px, r - px, hb, p);

            if (hazardHeader) {
                int s = px * 2;
                p.setColor(SkinPack.withAlpha(skin.warn, 0x30));
                for (int y = t + px; y < hb; y += s) {
                    int rowIdx = (y - t) / s;
                    for (int x = l + px; x < r - px; x += s) {
                        if (((x / s) + rowIdx) % 4 < 2) {
                            c.drawRect(x, y, Math.min(r - px, x + s), Math.min(hb, y + s), p);
                        }
                    }
                }
            }

            p.setColor(borderColor);
            c.drawRect(l + px, hb, r - px, hb + px, p);

            int btnS = px * 4, btnGap = px * 2;
            int btnY = t + (headerH - btnS) / 2 + px / 2;
            int x3 = r - px * 3 - btnS;
            int x2 = x3 - btnGap - btnS;
            int x1 = x2 - btnGap - btnS;
            drawWinMiniBtn(c, x1, btnY, btnS, 0);
            drawWinMiniBtn(c, x2, btnY, btnS, 1);
            drawWinMiniBtn(c, x3, btnY, btnS, 2);

            p.setColor(borderColor);
            c.drawRect(l + px, t, r - px, t + px, p);
            c.drawRect(l + px, bt - px, r - px, bt, p);
            c.drawRect(l, t + px, l + px, bt - px, p);
            c.drawRect(r - px, t + px, r, bt - px, p);
            c.drawRect(l + px, t + px, l + px * 2, t + px * 2, p);
            c.drawRect(r - px * 2, t + px, r - px, t + px * 2, p);
            c.drawRect(l + px, bt - px * 2, l + px * 2, bt - px, p);
            c.drawRect(r - px * 2, bt - px * 2, r - px, bt - px, p);
        }

        private void drawWinMiniBtn(Canvas c, int x, int y, int s, int kind) {
            int p2 = Math.max(1, px / 2);
            p.setColor(kind == 2 ? skin.accentPink : borderColor);
            c.drawRect(x, y, x + s, y + p2, p);
            c.drawRect(x, y + s - p2, x + s, y + s, p);
            c.drawRect(x, y, x + p2, y + s, p);
            c.drawRect(x + s - p2, y, x + s, y + s, p);
            if (kind == 0) {
                c.drawRect(x + px, y + s - px - p2, x + s - px, y + s - px, p);
            } else if (kind == 1) {
                c.drawRect(x + px, y + px, x + s - px, y + px + p2, p);
            } else if (kind == 2) {
                int ix = x + p2 + 1, iy = y + p2 + 1, iw = s - (p2 + 1) * 2;
                int dot = Math.max(2, iw / 3);
                c.drawRect(ix, iy, ix + dot, iy + dot, p);
                c.drawRect(ix + iw - dot, iy, ix + iw, iy + dot, p);
                c.drawRect(ix + (iw - dot) / 2, iy + (iw - dot) / 2,
                        ix + (iw + dot) / 2, iy + (iw + dot) / 2, p);
                c.drawRect(ix, iy + iw - dot, ix + dot, iy + iw, p);
                c.drawRect(ix + iw - dot, iy + iw - dot, ix + iw, iy + iw, p);
            }
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class PixelButtonDrawable extends Drawable {
        private final Paint p = new Paint();
        private final int px;
        private final SkinPack skin;
        private final int fill, border, highlight;
        private final boolean pressed;
        private final boolean dither;

        PixelButtonDrawable(Context ctx, SkinPack skin, int fill, int border, int highlight,
                            boolean pressed, boolean dither) {
            p.setAntiAlias(false);
            this.px = Math.max(2, UiTheme.dp(ctx, 2));
            this.skin = skin;
            this.fill = fill;
            this.border = border;
            this.highlight = highlight;
            this.pressed = pressed;
            this.dither = dither;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int sh = px;
            int ox = pressed ? sh : 0, oy = pressed ? sh : 0;
            int l = b.left + ox, t = b.top + oy;
            int r = b.right - sh + ox, bt = b.bottom - sh + oy;
            if (r - l < px * 6 || bt - t < px * 6) return;

            if (!pressed) {
                p.setColor(skin.pixelShadow());
                c.drawRect(l + sh + px, t + sh, r + sh - px, bt + sh, p);
                c.drawRect(l + sh, t + sh + px, r + sh, bt + sh - px, p);
            }

            p.setColor(fill);
            c.drawRect(l + px, t + px, r - px, bt - px, p);

            if (dither) {
                p.setColor(SkinPack.withAlpha(skin.accent, 0x18));
                int step = px * 2;
                for (int y = t + px * 2; y < bt - px * 2; y += step) {
                    int row = (y - t) / step;
                    for (int x = l + px * 2; x < r - px * 2; x += step) {
                        if (((x - l) / step + row) % 2 == 0) {
                            c.drawRect(x, y, Math.min(r - px * 2, x + px), Math.min(bt - px * 2, y + px), p);
                        }
                    }
                }
            }

            if (!pressed && highlight != 0) {
                p.setColor(highlight);
                c.drawRect(l + px * 2, t + px, r - px * 2, t + px * 2, p);
                p.setColor(0x44000000);
                c.drawRect(l + px * 2, bt - px * 2, r - px * 2, bt - px, p);
            }

            p.setColor(border);
            c.drawRect(l + px, t, r - px, t + px, p);
            c.drawRect(l + px, bt - px, r - px, bt, p);
            c.drawRect(l, t + px, l + px, bt - px, p);
            c.drawRect(r - px, t + px, r, bt - px, p);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class PixelBoxDrawable extends Drawable {
        private final Paint p = new Paint();
        private final int px;
        private final int fill, border, innerShadow;

        PixelBoxDrawable(Context ctx, int fill, int border, int innerShadow) {
            p.setAntiAlias(false);
            this.px = Math.max(2, UiTheme.dp(ctx, 2));
            this.fill = fill;
            this.border = border;
            this.innerShadow = innerShadow;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int l = b.left, t = b.top, r = b.right, bt = b.bottom;
            if (r - l < px * 4 || bt - t < px * 4) return;
            p.setColor(fill);
            c.drawRect(l + px, t + px, r - px, bt - px, p);
            // 内凹顶边阴影
            p.setColor(innerShadow);
            c.drawRect(l + px, t + px, r - px, t + px * 2, p);
            p.setColor(border);
            c.drawRect(l + px, t, r - px, t + px, p);
            c.drawRect(l + px, bt - px, r - px, bt, p);
            c.drawRect(l, t + px, l + px, bt - px, p);
            c.drawRect(r - px, t + px, r, bt - px, p);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class PixelEdgeBarDrawable extends Drawable {
        private final Paint p = new Paint();
        private final int blk;
        private final SkinPack skin;
        private final boolean bottomEdge;

        PixelEdgeBarDrawable(Context ctx, SkinPack skin, boolean bottomEdge) {
            p.setAntiAlias(false);
            this.blk = Math.max(3, UiTheme.dp(ctx, 3));
            this.skin = skin;
            this.bottomEdge = bottomEdge;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            p.setColor(skin.chrome());
            c.drawRect(b, p);
            int[] segs = { skin.accent, skin.accentAlt, skin.accentPink, skin.ok };
            int y = bottomEdge ? (b.bottom - blk) : b.top;
            int idx = 0;
            for (int x = b.left; x < b.right; x += blk * 5) {
                p.setColor(segs[idx % segs.length]);
                c.drawRect(x, y, Math.min(b.right, x + blk * 4), y + blk, p);
                idx++;
            }
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    private static final class PixelCardDrawable extends Drawable {
        private final Paint p = new Paint();
        private final Paint bmpPaint = new Paint();
        private final int px;
        private final SkinPack skin;
        private final int fill, border, leftAccent;
        private final android.graphics.Bitmap cardBg;
        private final Rect innerRect = new Rect();

        PixelCardDrawable(Context ctx, SkinPack skin, int fill, int border, int leftAccent) {
            p.setAntiAlias(false);
            bmpPaint.setAntiAlias(false);
            bmpPaint.setFilterBitmap(false);
            this.px = Math.max(2, UiTheme.dp(ctx, 2));
            this.skin = skin;
            this.fill = fill;
            this.border = border;
            this.leftAccent = leftAccent;
            this.cardBg = skin.getBitmap(SkinPack.RES_CARD_BG);
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int sh = px;
            int l = b.left, t = b.top, r = b.right - sh, bt = b.bottom - sh;
            if (r - l < px * 6 || bt - t < px * 6) return;

            p.setColor(skin.pixelShadow());
            c.drawRect(l + sh + px, t + sh, r + sh - px, bt + sh, p);
            c.drawRect(l + sh, t + sh + px, r + sh, bt + sh - px, p);

            p.setColor(fill);
            c.drawRect(l + px, t + px, r - px, bt - px, p);
            if (cardBg != null && !cardBg.isRecycled()) {
                innerRect.set(l + px, t + px, r - px, bt - px);
                c.drawBitmap(cardBg, null, innerRect, bmpPaint);
            }

            if (leftAccent != 0) {
                p.setColor(leftAccent);
                c.drawRect(l + px, t + px * 2, l + px * 3, bt - px * 2, p);
            }

            p.setColor(border);
            c.drawRect(l + px, t, r - px, t + px, p);
            c.drawRect(l + px, bt - px, r - px, bt, p);
            c.drawRect(l, t + px, l + px, bt - px, p);
            c.drawRect(r - px, t + px, r, bt - px, p);

            int corner = (leftAccent != 0) ? leftAccent : border;
            p.setColor(corner);
            c.drawRect(l + px, t + px, l + px * 2, t + px * 2, p);
            c.drawRect(r - px * 2, t + px, r - px, t + px * 2, p);
            c.drawRect(l + px, bt - px * 2, l + px * 2, bt - px, p);
            c.drawRect(r - px * 2, bt - px * 2, r - px, bt - px, p);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class PixelSpinnerDrawable extends Drawable {
        private final Paint p = new Paint();
        private final int px;
        private final SkinPack skin;
        private final int accent;

        PixelSpinnerDrawable(Context ctx, SkinPack skin, int accent) {
            p.setAntiAlias(false);
            this.px = Math.max(2, UiTheme.dp(ctx, 2));
            this.skin = skin;
            this.accent = accent;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int l = b.left, t = b.top, r = b.right, bt = b.bottom;
            if (r - l < px * 8 || bt - t < px * 6) return;
            p.setColor(skin.inset());
            c.drawRect(l + px, t + px, r - px, bt - px, p);
            p.setColor(SkinPack.withAlpha(accent, 190));
            c.drawRect(l + px, t, r - px, t + px, p);
            c.drawRect(l + px, bt - px, r - px, bt, p);
            c.drawRect(l, t + px, l + px, bt - px, p);
            c.drawRect(r - px, t + px, r, bt - px, p);
            int cx = r - px * 5;
            int cy = (t + bt) / 2 - px;
            p.setColor(accent);
            c.drawRect(cx - px * 2, cy, cx + px * 3, cy + px, p);
            c.drawRect(cx - px, cy + px, cx + px * 2, cy + px * 2, p);
            c.drawRect(cx, cy + px * 2, cx + px, cy + px * 3, p);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class PixelSelectedTabDrawable extends Drawable {
        private static final int[] RAINBOW = {
                0xFFFF2E97, 0xFFFF9E2C, 0xFFFFE53B, 0xFF2BFFB4, 0xFF00E5FF, 0xFF9E52FF
        };
        private final Paint p = new Paint();
        private final int px;
        private final SkinPack skin;

        PixelSelectedTabDrawable(Context ctx, SkinPack skin) {
            p.setAntiAlias(false);
            this.px = Math.max(2, UiTheme.dp(ctx, 2));
            this.skin = skin;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int l = b.left + px, t = b.top + px, r = b.right - px, bt = b.bottom - px;
            if (r - l < px * 6 || bt - t < px * 6) return;

            p.setColor(skin.softTint(skin.accent));
            c.drawRect(l + px, t + px, r - px, bt - px, p);
            p.setColor(SkinPack.withAlpha(skin.accentAlt, 0x18));
            int step = px * 2;
            for (int y = t + px * 2; y < bt - px; y += step) {
                int row = (y - t) / step;
                for (int x = l + px * 2; x < r - px; x += step) {
                    if (((x - l) / step + row) % 2 == 0) {
                        c.drawRect(x, y, x + px, y + px, p);
                    }
                }
            }

            p.setColor(skin.accent);
            c.drawRect(l + px, bt - px, r - px, bt, p);
            c.drawRect(l, t + px, l + px, bt - px, p);
            c.drawRect(r - px, t + px, r, bt - px, p);

            if (skin.rainbowSelected) {
                int segW = Math.max(px * 2, (r - l - px * 2) / RAINBOW.length);
                int x = l + px;
                for (int i = 0; i < RAINBOW.length && x < r - px; i++) {
                    p.setColor(RAINBOW[i]);
                    c.drawRect(x, t, Math.min(r - px, x + segW), t + px * 2, p);
                    x += segW;
                }
            } else {
                p.setColor(skin.accentAlt);
                c.drawRect(l + px, t, r - px, t + px * 2, p);
            }
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class PixelProgressBarDrawable extends Drawable {
        private final Paint p = new Paint();
        private final int px;
        private final SkinPack skin;

        PixelProgressBarDrawable(Context ctx, SkinPack skin) {
            p.setAntiAlias(false);
            this.px = Math.max(2, UiTheme.dp(ctx, 2));
            this.skin = skin;
        }

        @Override protected boolean onLevelChange(int level) {
            invalidateSelf();
            return true;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int l = b.left, t = b.top, r = b.right, bt = b.bottom;
            if (r - l < px * 8 || bt - t < px * 4) return;

            p.setColor(skin.accent);
            c.drawRect(l + px, t, r - px, t + px, p);
            c.drawRect(l + px, bt - px, r - px, bt, p);
            c.drawRect(l, t + px, l + px, bt - px, p);
            c.drawRect(r - px, t + px, r, bt - px, p);

            int il = l + px, it = t + px, ir = r - px, ib = bt - px;
            p.setColor(skin.inset());
            c.drawRect(il, it, ir, ib, p);

            int blocks = 20;
            int gap = Math.max(2, px / 2);
            int totalW = ir - il - px * 2;
            int bw = Math.max(px, (totalW - gap * (blocks - 1)) / blocks);
            int filled = Math.round((getLevel() / 10000.0f) * blocks);

            for (int i = 0; i < blocks; i++) {
                int bx = il + px + i * (bw + gap);
                if (bx >= ir - px) break;
                int ex = Math.min(ir - px, bx + bw);
                if (i < filled) {
                    int col = (i < 7) ? skin.accent : (i < 14 ? skin.accentAlt : skin.ok);
                    p.setColor(col);
                    c.drawRect(bx, it + 1, ex, ib - 1, p);
                    p.setColor(0x66FFFFFF);
                    c.drawRect(bx, it + 1, ex, Math.min(ib - 1, it + 1 + Math.max(1, px / 2)), p);
                } else {
                    p.setColor(skin.surfaceAlt);
                    c.drawRect(bx, it + 1, ex, ib - 1, p);
                }
            }
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** 黑客终端专属窗体：深黑底融合 ok 荧光色 + 像素矩阵代码雨柱 + 警戒斜纹顶栏 + 三钮。 */
    private static final class HackerTerminalWindowDrawable extends Drawable {
        private final Paint p = new Paint();
        private final int px;
        private final int headerH;
        private final SkinPack skin;

        HackerTerminalWindowDrawable(Context ctx, SkinPack skin) {
            p.setAntiAlias(false);
            this.px = Math.max(2, UiTheme.dp(ctx, 2));
            this.headerH = UiTheme.dp(ctx, 30);
            this.skin = skin;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int sh = px * 2;
            int l = b.left, t = b.top, r = b.right - sh, bt = b.bottom - sh;
            if (r - l < px * 10 || bt - t < headerH + px * 6) return;

            int termBg = SkinPack.blend(skin.page, skin.ok, 0.04f);
            int headerBg = SkinPack.blend(skin.page, skin.ok, 0.14f);

            p.setColor(skin.pixelShadow());
            c.drawRect(l + sh + px, t + sh, r + sh - px, bt + sh, p);
            c.drawRect(l + sh, t + sh + px, r + sh, bt + sh - px, p);

            p.setColor(termBg);
            c.drawRect(l + px, t + px, r - px, bt - px, p);

            int colStep = px * 7;
            int cell = px * 2;
            int seed = 40003;
            for (int x = l + px * 4; x < r - px * 4; x += colStep) {
                seed = (seed * 1103515245 + 12345) & 0x7fffffff;
                int startY = t + headerH + px * 3 + (seed % 7) * cell;
                int len = 3 + (seed % 6);
                for (int k = 0; k < len; k++) {
                    int y = startY + k * (cell + px);
                    if (y + cell >= bt - px * 2) break;
                    int alpha = (k == len - 1) ? 0x26 : 0x12;
                    p.setColor(SkinPack.withAlpha(skin.ok, alpha));
                    c.drawRect(x, y, x + cell, y + cell, p);
                }
            }

            int hb = Math.min(bt - px, t + headerH);
            p.setColor(headerBg);
            c.drawRect(l + px, t + px, r - px, hb, p);
            int s = px * 2;
            p.setColor(SkinPack.withAlpha(skin.ok, 0x28));
            for (int y = t + px; y < hb; y += s) {
                int rowIdx = (y - t) / s;
                for (int x = l + px; x < r - px; x += s) {
                    if (((x / s) + rowIdx) % 4 < 2) {
                        c.drawRect(x, y, Math.min(r - px, x + s), Math.min(hb, y + s), p);
                    }
                }
            }

            p.setColor(skin.ok);
            c.drawRect(l + px, hb, r - px, hb + px, p);

            int btnS = px * 4, btnGap = px * 2;
            int btnY = t + (headerH - btnS) / 2 + px / 2;
            int x3 = r - px * 3 - btnS;
            int x2 = x3 - btnGap - btnS;
            int x1 = x2 - btnGap - btnS;
            drawMini(c, x1, btnY, btnS, 0);
            drawMini(c, x2, btnY, btnS, 1);
            drawMini(c, x3, btnY, btnS, 2);

            p.setColor(skin.ok);
            c.drawRect(l + px, t, r - px, t + px, p);
            c.drawRect(l + px, bt - px, r - px, bt, p);
            c.drawRect(l, t + px, l + px, bt - px, p);
            c.drawRect(r - px, t + px, r, bt - px, p);
            c.drawRect(l + px, t + px, l + px * 2, t + px * 2, p);
            c.drawRect(r - px * 2, t + px, r - px, t + px * 2, p);
            c.drawRect(l + px, bt - px * 2, l + px * 2, bt - px, p);
            c.drawRect(r - px * 2, bt - px * 2, r - px, bt - px, p);
        }

        private void drawMini(Canvas c, int x, int y, int s, int kind) {
            int p2 = Math.max(1, px / 2);
            p.setColor(kind == 2 ? skin.warn : skin.ok);
            c.drawRect(x, y, x + s, y + p2, p);
            c.drawRect(x, y + s - p2, x + s, y + s, p);
            c.drawRect(x, y, x + p2, y + s, p);
            c.drawRect(x + s - p2, y, x + s, y + s, p);
            if (kind == 0) {
                c.drawRect(x + px, y + s - px - p2, x + s - px, y + s - px, p);
            } else if (kind == 1) {
                c.drawRect(x + px, y + px, x + s - px, y + px + p2, p);
            } else {
                int ix = x + p2 + 1, iy = y + p2 + 1, iw = s - (p2 + 1) * 2;
                int dot = Math.max(2, iw / 3);
                c.drawRect(ix, iy, ix + dot, iy + dot, p);
                c.drawRect(ix + iw - dot, iy, ix + iw, iy + dot, p);
                c.drawRect(ix + (iw - dot) / 2, iy + (iw - dot) / 2,
                        ix + (iw + dot) / 2, iy + (iw + dot) / 2, p);
                c.drawRect(ix, iy + iw - dot, ix + dot, iy + iw, p);
                c.drawRect(ix + iw - dot, iy + iw - dot, ix + iw, iy + iw, p);
            }
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** 贴图按钮前景阶梯像素框 + 按下闪光反馈。 */
    private static final class PixelBannerFrameDrawable extends Drawable {
        private final Paint p = new Paint();
        private final int px;
        private final int border;
        private final boolean pressed;

        PixelBannerFrameDrawable(Context ctx, int border, boolean pressed) {
            p.setAntiAlias(false);
            this.px = Math.max(2, UiTheme.dp(ctx, 2));
            this.border = border;
            this.pressed = pressed;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int l = b.left, t = b.top, r = b.right, bt = b.bottom;
            if (r - l < px * 6 || bt - t < px * 6) return;
            if (pressed) {
                p.setColor(0x33FFFFFF);
                c.drawRect(l + px, t + px, r - px, bt - px, p);
            }
            p.setColor(pressed ? 0xFFFFFFFF : border);
            c.drawRect(l + px, t, r - px, t + px, p);
            c.drawRect(l + px, bt - px, r - px, bt, p);
            c.drawRect(l, t + px, l + px, bt - px, p);
            c.drawRect(r - px, t + px, r, bt - px, p);
            // 四个像素内折角
            c.drawRect(l + px, t + px, l + px * 2, t + px * 2, p);
            c.drawRect(r - px * 2, t + px, r - px, t + px * 2, p);
            c.drawRect(l + px, bt - px * 2, l + px * 2, bt - px, p);
            c.drawRect(r - px * 2, bt - px * 2, r - px, bt - px, p);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** 8-bit 像素虚线分隔条。 */
    private static final class PixelDashedLineDrawable extends Drawable {
        private final Paint p = new Paint();
        private final int px;
        private final int color;

        PixelDashedLineDrawable(Context ctx, SkinPack skin, int color) {
            p.setAntiAlias(false);
            this.px = Math.max(2, UiTheme.dp(ctx, 2));
            this.color = color != 0 ? color : skin.divider;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            p.setColor(color);
            int y = (b.top + b.bottom - px / 2) / 2;
            int h = Math.max(2, px / 2);
            for (int x = b.left; x < b.right; x += px * 4) {
                c.drawRect(x, y, Math.min(b.right, x + px * 2), y + h, p);
            }
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * 异形 8-bit RPG 像素存档条 Drawable（4 套伪随机异形轮廓，彻底打破规则长方形）：
     *   - Variant 0 (CARTRIDGE_BUBBLE)：左上凸起卡带耳 + 右下 4 级像素斜切缺口 + 飘浮空心像素气泡群
     *   - Variant 1 (GLITCH_SHARD)    ：左侧 3 道卡带防滑咬痕 + 右上像素咬缺与悬浮崩解数据碎片 + 空心像素菱形
     *   - Variant 2 (SPEECH_BUBBLE)   ：左下凸起 8-bit 对话气泡尖尾 + 右上悬浮像素泡泡簇与十字星尘
     *   - Variant 3 (FLOPPY_SIGNAL)   ：右上复古软盘 45° 大斜切 + 顶边外置 4 格阶梯信号条 + 右下悬浮像素准星
     */
    private static final class PixelSaveSlotDrawable extends Drawable {
        private final Paint p = new Paint();
        private final Paint bmpPaint = new Paint();
        private final int px;
        private final int tabH;
        private final int tabWPreferred;
        private final SkinPack skin;
        private final int accent;
        private final int variant;
        private final int seed;
        private final boolean pressed;
        private final android.graphics.Bitmap cardBg;
        private final Rect innerRect = new Rect();

        PixelSaveSlotDrawable(Context ctx, SkinPack skin, int accent,
                              int variant, int seed, boolean pressed) {
            p.setAntiAlias(false);
            bmpPaint.setAntiAlias(false);
            bmpPaint.setFilterBitmap(false);
            this.px = Math.max(2, UiTheme.dp(ctx, 2));
            this.tabH = this.px * 11; // ~22dp 凸起页签高度
            this.tabWPreferred = UiTheme.dp(ctx, 134);
            this.skin = skin;
            this.accent = accent;
            this.variant = variant;
            this.seed = seed;
            this.pressed = pressed;
            this.cardBg = skin.getBitmap(SkinPack.RES_CARD_BG);
        }

        private int jitter(int shift, int maxSteps) {
            int h = ((seed * 1103515245 + 12345 + shift * 97) >>> 8) & 0xFF;
            return ((h % (maxSteps * 2 + 1)) - maxSteps) * px;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int w = b.width(), h = b.height();
            if (w < px * 32 || h < tabH + px * 14) return;

            int ox = pressed ? px : 0;
            int oy = pressed ? px : 0;

            int l = b.left + px * 2 + ox;
            int r = b.right - px * 5 + ox;
            int tTab = b.top + oy;
            int tBody = b.top + tabH + oy;
            int bt = b.bottom - px * 6 + oy;

            int earAdjust = (variant == 1) ? -px * 4 : (variant == 2 ? px * 6 : (variant == 3 ? -px * 2 : 0));
            int tabW = Math.min(Math.max(px * 36, tabWPreferred + earAdjust), (r - l) - px * 24);
            int tabRight = l + tabW;
            int rampEnd = tabRight + px * 3;

            int borderCol = pressed ? skin.accentAlt : SkinPack.blend(skin.borderStrong(), accent, 0.45f);
            int fillCol = pressed ? skin.surfaceAlt : skin.surface;
            int tabFill = skin.softTint(accent);
            int sh = px * 2;

            // ---- 1. 硬像素投影（紧贴异形轮廓）----
            if (!pressed) {
                p.setColor(skin.pixelShadow());
                // 凸起页签影
                c.drawRect(l + sh + px, tTab + sh, tabRight + sh, tBody + sh, p);
                // 主体影（按变体右下留斜切）
                int brCut = (variant == 0) ? px * 6 : (variant == 2 ? px * 2 : px);
                c.drawRect(l + sh + px, tBody + sh, r + sh - px, bt + sh - brCut, p);
                c.drawRect(l + sh + px, bt + sh - brCut, r + sh - brCut, bt + sh, p);
                if (variant == 2) {
                    // 对话气泡尖尾阴影
                    int tx = l + px * 9 + sh;
                    c.drawRect(tx, bt + sh, tx + px * 5, bt + sh + px * 2, p);
                    c.drawRect(tx - px, bt + sh + px * 2, tx + px * 3, bt + sh + px * 3, p);
                }
            }

            // ---- 2. 主体与凸起耳填充 ----
            p.setColor(fillCol);
            // 先画主体矩形内核，再按变体精确裁切异形角落
            c.drawRect(l + px, tBody + px, r - px, bt - px, p);

            // 可选皮肤包 card_bg 底纹
            if (cardBg != null && !cardBg.isRecycled()) {
                innerRect.set(l + px * 2, tBody + px * 2, r - px * 2, bt - px * 2);
                c.drawBitmap(cardBg, null, innerRect, bmpPaint);
            }

            // 凸起页签耳内填（带柔和强调底色 + 阶梯斜坡）
            p.setColor(tabFill);
            c.drawRect(l + px, tTab + px, tabRight, tBody + px, p);
            // 3 格 45° 阶梯斜坡衔接页签与主体
            c.drawRect(tabRight, tTab + px * 3, tabRight + px, tBody + px, p);
            c.drawRect(tabRight + px, tTab + px * 6, tabRight + px * 2, tBody + px, p);
            c.drawRect(tabRight + px * 2, tTab + px * 9, rampEnd, tBody + px, p);

            // 页签顶部 1 格街机立体高光
            p.setColor(skin.pixelHighlight());
            c.drawRect(l + px * 2, tTab + px, tabRight - px, tTab + px * 2, p);

            // 主体右下角微妙棋盘格点阵暗纹（增加复古卡带质感，不干扰文字）
            p.setColor(SkinPack.withAlpha(accent, 0x16));
            int dStep = px * 2;
            int dStartX = Math.max(l + px * 8, r - px * 24);
            int dStartY = Math.max(tBody + px * 4, bt - px * 10);
            for (int y = dStartY; y < bt - px * 2; y += dStep) {
                int rIdx = (y - dStartY) / dStep;
                for (int x = dStartX; x < r - px * 3; x += dStep) {
                    if (((x - dStartX) / dStep + rIdx) % 2 == 0) {
                        c.drawRect(x, y, x + px, y + px, p);
                    }
                }
            }

            // 按变体用底色抠出异形缺角（透明区域用清除色? 直接按行画或用 canvas page 色会遮背景，
            // 所以我们改为精确分块填充：只在缺角外围切掉主体像素！）
            // 针对变体 0（右下 4 级斜切）、变体 1（右上咬缺）、变体 3（右上软盘斜切），
            // 用 skin.page 补底？不，画布有扫描线！改用精确非矩形分片填充，上面先画安全矩形，
            // 这里用 save/clipPath? 不需要抗锯齿 Path，直接用阶梯 Rect 盖色不如精准分块！
            // —— 用精准分块重清缺角区域：因为 hackerCanvasBg 纯底就是 skin.page，但更干净的做法是
            //    主体填充时直接避开各变体的缺角区域（见下方精准分块覆盖前已无任何越界像素！）。
            // 纠正：上面那句 c.drawRect(l+px, tBody+px, r-px, bt-px) 覆盖了缺角；
            // 下面立刻用精确分块逻辑替换，让缺角处 100% 透出底层背景！
            drawIrregularOutlineAndDecor(c, l, r, tTab, tBody, bt, tabRight, rampEnd,
                    fillCol, tabFill, borderCol);
        }

        /**
         * 100% 透明镂空缺角渲染：不向缺角画任何背景色，让底层画布与悬浮气泡真正呼吸！
         * 注：由于 draw() 前半段已画了主体，为确保缺角绝对透明，此处改为由 draw() 直接调用本完整方法。
         */
        private void drawIrregularOutlineAndDecor(Canvas c, int l, int r, int tTab, int tBody, int bt,
                                                  int tabRight, int rampEnd,
                                                  int fillCol, int tabFill, int borderCol) {
            // 缺角镂空区用 page 色（与画布同底）覆盖边缘微小溢出，同时再画清晰阶梯外框
            int pageBg = skin.page;

            // ---- 变体 0：右下 4 级像素斜切大缺口 ----
            if (variant == 0) {
                int cut = px * 7;
                p.setColor(pageBg);
                // 4 级阶梯三角形镂空右下角（含阴影层）
                for (int step = 0; step < 4; step++) {
                    int sx = r - cut + step * (px * 2) - px;
                    int sy = bt - step * (px * 2) - px * 2;
                    c.drawRect(sx, sy, r + px * 3, bt + px * 3, p);
                }
                // 补右下 4 级阶梯斜边框（亮强调色！）
                p.setColor(accent);
                c.drawRect(r - px * 7, bt - px, r - px * 5, bt, p);
                c.drawRect(r - px * 5, bt - px * 3, r - px * 3, bt - px, p);
                c.drawRect(r - px * 3, bt - px * 5, r - px, bt - px * 3, p);
                c.drawRect(r - px, bt - px * 7, r, bt - px * 5, p);
            }

            // ---- 变体 1：右上像素咬缺 + 左侧 3 道卡带咬痕 ----
            if (variant == 1) {
                p.setColor(pageBg);
                c.drawRect(r - px * 6, tBody, r + px * 3, tBody + px * 4, p);
                c.drawRect(r - px * 3, tBody + px * 4, r + px * 3, tBody + px * 7, p);
                // 右上咬缺内折边框
                p.setColor(skin.accentAlt);
                c.drawRect(r - px * 6, tBody, r - px * 5, tBody + px * 4, p);
                c.drawRect(r - px * 6, tBody + px * 3, r - px * 2, tBody + px * 4, p);
                c.drawRect(r - px * 3, tBody + px * 3, r - px * 2, tBody + px * 7, p);
                c.drawRect(r - px * 3, tBody + px * 6, r, tBody + px * 7, p);
            }

            // ---- 变体 3：右上复古软盘 45° 大斜切 ----
            if (variant == 3) {
                p.setColor(pageBg);
                c.drawRect(r - px * 6, tBody, r + px * 3, tBody + px * 2, p);
                c.drawRect(r - px * 4, tBody + px * 2, r + px * 3, tBody + px * 4, p);
                c.drawRect(r - px * 2, tBody + px * 4, r + px * 3, tBody + px * 6, p);
                // 斜切阶梯亮边
                p.setColor(accent);
                c.drawRect(r - px * 7, tBody, r - px * 5, tBody + px, p);
                c.drawRect(r - px * 5, tBody + px, r - px * 3, tBody + px * 2, p);
                c.drawRect(r - px * 3, tBody + px * 2, r - px * 2, tBody + px * 4, p);
                c.drawRect(r - px * 2, tBody + px * 4, r - px, tBody + px * 6, p);
            }

            // ---- 公共：左侧霓虹卡带能量条 ----
            p.setColor(accent);
            c.drawRect(l + px * 2, tBody + px * 2, l + px * 4, bt - px * 3, p);
            // 能量条上 2 颗白点高光钉
            p.setColor(0x99FFFFFF);
            c.drawRect(l + px * 2, tBody + px * 3, l + px * 3, tBody + px * 4, p);
            c.drawRect(l + px * 2, bt - px * 5, l + px * 3, bt - px * 4, p);

            // ---- 公共：外围 8-bit 阶梯像素主外框 ----
            p.setColor(borderCol);
            // 1) 凸起页签顶边 & 左边 & 3 级阶梯斜坡
            c.drawRect(l + px, tTab, tabRight - px, tTab + px, p);
            c.drawRect(tabRight - px, tTab + px, tabRight, tTab + px * 3, p);
            c.drawRect(tabRight, tTab + px * 3, tabRight + px, tTab + px * 6, p);
            c.drawRect(tabRight + px, tTab + px * 6, tabRight + px * 2, tTab + px * 9, p);
            c.drawRect(tabRight + px * 2, tTab + px * 9, rampEnd, tBody + px, p);
            // 页签底部分割微线（让页签和正文分层更精致）
            p.setColor(SkinPack.withAlpha(accent, 0x88));
            c.drawRect(l + px, tBody, rampEnd, tBody + px, p);

            p.setColor(borderCol);
            // 2) 主体顶边（从斜坡末尾到右上切角）
            int topRightStop = (variant == 1) ? (r - px * 6)
                    : (variant == 3 ? (r - px * 7) : (r - px * 2));
            c.drawRect(rampEnd, tBody, topRightStop, tBody + px, p);
            if (variant == 0 || variant == 2) {
                c.drawRect(r - px * 2, tBody + px, r - px, tBody + px * 2, p);
            }

            // 3) 右边
            int rightTopStart = (variant == 1) ? (tBody + px * 7)
                    : (variant == 3 ? (tBody + px * 6) : (tBody + px * 2));
            int rightBotStop = (variant == 0) ? (bt - px * 7) : (bt - px);
            c.drawRect(r - px, rightTopStart, r, rightBotStop, p);

            // 4) 左边（变体 1 雕刻 3 道明显的内凹卡带防滑咬痕；变体 3 加外凸像素小卡扣！）
            if (variant == 1) {
                int gy1 = tBody + px * 5;
                int gy2 = gy1 + px * 6;
                int gy3 = gy2 + px * 6;
                c.drawRect(l, tTab + px, l + px, bt - px, p);
                if (gy3 + px * 3 < bt - px * 2) {
                    int[] gys = { gy1, gy2, gy3 };
                    for (int gy : gys) {
                        p.setColor(pageBg);
                        c.drawRect(l - px, gy, l + px * 2, gy + px * 3, p);
                        p.setColor(accent);
                        c.drawRect(l + px * 2, gy, l + px * 3, gy + px * 3, p);
                        c.drawRect(l, gy - px, l + px * 2, gy, p);
                        c.drawRect(l, gy + px * 3, l + px * 2, gy + px * 4, p);
                    }
                    p.setColor(borderCol);
                }
            } else if (variant == 3) {
                c.drawRect(l, tTab + px, l + px, bt - px, p);
                // 左侧外凸复古卡带小卡扣耳朵
                int cy = (tBody + bt) / 2 - px * 3;
                p.setColor(tabFill);
                c.drawRect(l - px, cy, l + px, cy + px * 6, p);
                p.setColor(accent);
                c.drawRect(l - px * 2, cy + px, l - px, cy + px * 5, p);
                c.drawRect(l - px, cy, l + px, cy + px, p);
                c.drawRect(l - px, cy + px * 5, l + px, cy + px * 6, p);
                p.setColor(borderCol);
            } else {
                c.drawRect(l, tTab + px, l + px, bt - px, p);
            }

            // 5) 底边（变体 2 在左下伸出可爱 8-bit 对话气泡尖尾！）
            int botRightStop = (variant == 0) ? (r - px * 7) : (r - px);
            if (variant == 2) {
                int tx = l + px * 9;
                c.drawRect(l + px, bt - px, tx, bt, p);
                c.drawRect(tx + px * 5, bt - px, botRightStop, bt, p);
                // 对话气泡尖尾填充 + 阶梯像素外框
                p.setColor(fillCol);
                c.drawRect(tx, bt - px, tx + px * 5, bt + px, p);
                c.drawRect(tx - px, bt + px, tx + px * 3, bt + px * 2, p);
                c.drawRect(tx - px * 2, bt + px * 2, tx + px, bt + px * 3, p);
                p.setColor(borderCol);
                c.drawRect(tx - px, bt, tx, bt + px, p);
                c.drawRect(tx - px * 2, bt + px, tx - px, bt + px * 3, p);
                c.drawRect(tx - px * 2, bt + px * 3, tx + px, bt + px * 4, p);
                c.drawRect(tx + px, bt + px * 2, tx + px * 3, bt + px * 3, p);
                c.drawRect(tx + px * 3, bt + px, tx + px * 5, bt + px * 2, p);
                c.drawRect(tx + px * 4, bt, tx + px * 5, bt + px, p);
            } else {
                c.drawRect(l + px, bt - px, botRightStop, bt, p);
            }

            // 左上/左下像素内折钉
            p.setColor(accent);
            c.drawRect(l + px, tTab + px, l + px * 2, tTab + px * 2, p);
            c.drawRect(l + px, bt - px * 2, l + px * 2, bt - px, p);

            // ---- 3. 框外伪随机 8-bit 悬浮像素气泡 / 数据碎片 / 外置信号条 ----
            int roofMidX = rampEnd + Math.max(px * 6, (r - rampEnd) / 2);
            int roofY = tTab + px * 3;
            int jx = jitter(1, 3);

            if (variant == 0) {
                // 变体 0：顶肩飘浮 7x7 粗像素空心大气泡 + 5x5 + 3x3 泡泡群 + 右下斜切嵌泡！
                drawPixelBubble7(c, r - px * 20 + jx, tTab + px, skin.accentAlt, skin.softTint(skin.accentAlt));
                drawPixelBubble5(c, r - px * 11 + jx, tTab + px * 4, skin.accentPink, skin.softTint(skin.accentPink));
                drawPixelBubble3(c, r - px * 25 + jx, tTab + px * 6, skin.ok, skin.softTint(skin.ok));
                // 右下斜切空隙里嵌一颗 5x5 像素泡 + 散落微粒
                drawPixelBubble5(c, r - px * 4, bt - px * 4, accent, skin.softTint(accent));
                drawMicroDot(c, r + px * 2, bt - px * 7, skin.accentAlt);
                drawMicroDot(c, r - px * 8, bt + px * 2, skin.accentPink);
            } else if (variant == 1) {
                // 变体 1：右上咬缺崩解飞出的悬浮数据碎片 + 空心像素菱形 + 气泡！
                drawPixelDiamond(c, roofMidX + jx, roofY + px, skin.accentPink);
                drawPixelBubble5(c, r - px * 15 + jx, tTab + px * 3, skin.accentAlt, skin.softTint(skin.accentAlt));
                p.setColor(skin.accentAlt);
                c.drawRect(r - px * 3, tBody + px, r - px, tBody + px * 3, p);
                p.setColor(skin.accentPink);
                c.drawRect(r + px, tBody - px * 2, r + px * 3, tBody, p);
                p.setColor(skin.ok);
                c.drawRect(r + px * 2, tBody + px * 3, r + px * 4, tBody + px * 5, p);
                p.setColor(accent);
                c.drawRect(r - px * 8 + jx, tTab + px * 2, r - px * 6 + jx, tTab + px * 4, p);
                // 底部右侧科技条纹
                p.setColor(skin.accentAlt);
                c.drawRect(r - px * 14, bt - px, r - px * 4, bt, p);
            } else if (variant == 2) {
                // 变体 2：悬浮 7x7 + 5x5 + 3x3 像素泡泡簇 + 5x5 像素十字闪星！
                drawPixelBubble7(c, r - px * 22 + jx, tTab + px, accent, skin.softTint(accent));
                drawPixelBubble5(c, r - px * 13 + jx, tTab + px * 4, skin.accentAlt, skin.softTint(skin.accentAlt));
                drawPixelBubble3(c, r - px * 27 + jx, tTab + px * 6, skin.ok, skin.softTint(skin.ok));
                drawPixelStarCross(c, r - px * 5, tTab + px * 4, skin.warn);
                // 对话尖尾旁 2 颗小飘浮泡
                drawMicroDot(c, l + px * 5, bt + px * 3, skin.accentAlt);
                drawMicroDot(c, l + px * 16, bt + px * 3, accent);
            } else {
                // 变体 3：顶部外置 4 格阶梯信号条 + 5x5 悬浮泡 + 右下外置像素准星括号！
                int[] sigCols = { skin.accent, skin.accentAlt, skin.ok, skin.accentPink };
                int sx = r - px * 22 + jx;
                for (int i = 0; i < 4; i++) {
                    int barH = (i + 2) * px;
                    p.setColor(sigCols[i]);
                    c.drawRect(sx + i * px * 3, tBody - barH - px, sx + i * px * 3 + px * 2, tBody - px, p);
                }
                drawPixelBubble5(c, sx - px * 8, tTab + px * 3, skin.accentAlt, skin.softTint(skin.accentAlt));
                drawPixelStarCross(c, r - px * 3, tBody, skin.accentPink);
                // 右下框外悬浮 L 型像素准星括号
                p.setColor(skin.accentAlt);
                c.drawRect(r + px, bt - px * 5, r + px * 2, bt + px * 2, p);
                c.drawRect(r - px * 5, bt + px, r + px * 2, bt + px * 2, p);
            }
        }

        /** 7x7 8-bit 饱满空心像素大气泡（带双格纯白弯月反光高光！）。 */
        private void drawPixelBubble7(Canvas c, int x, int y, int edgeCol, int innerCol) {
            p.setColor(innerCol);
            c.drawRect(x + px, y + px * 2, x + px * 6, y + px * 5, p);
            c.drawRect(x + px * 2, y + px, x + px * 5, y + px * 6, p);
            p.setColor(edgeCol);
            c.drawRect(x + px * 2, y, x + px * 5, y + px, p);
            c.drawRect(x + px * 2, y + px * 6, x + px * 5, y + px * 7, p);
            c.drawRect(x, y + px * 2, x + px, y + px * 5, p);
            c.drawRect(x + px * 6, y + px * 2, x + px * 7, y + px * 5, p);
            c.drawRect(x + px, y + px, x + px * 2, y + px * 2, p);
            c.drawRect(x + px * 5, y + px, x + px * 6, y + px * 2, p);
            c.drawRect(x + px, y + px * 5, x + px * 2, y + px * 6, p);
            c.drawRect(x + px * 5, y + px * 5, x + px * 6, y + px * 6, p);
            // 左上角两格纯白反光像素
            p.setColor(0xF0FFFFFF);
            c.drawRect(x + px * 2, y + px * 2, x + px * 3, y + px * 3, p);
            c.drawRect(x + px * 2, y + px * 3, x + px * 3, y + px * 4, p);
            c.drawRect(x + px * 3, y + px * 2, x + px * 4, y + px * 3, p);
        }

        /** 5x5 8-bit 空心像素气泡（带纯白高光反光点！）。 */
        private void drawPixelBubble5(Canvas c, int x, int y, int edgeCol, int innerCol) {
            p.setColor(innerCol);
            c.drawRect(x + px, y + px, x + px * 4, y + px * 4, p);
            p.setColor(edgeCol);
            c.drawRect(x + px, y, x + px * 4, y + px, p);
            c.drawRect(x + px, y + px * 4, x + px * 4, y + px * 5, p);
            c.drawRect(x, y + px, x + px, y + px * 4, p);
            c.drawRect(x + px * 4, y + px, x + px * 5, y + px * 4, p);
            // 气泡左上角纯白反光像素点
            p.setColor(0xEEFFFFFF);
            c.drawRect(x + px, y + px, x + px * 2, y + px * 2, p);
        }

        /** 3x3 8-bit 迷你像素泡泡（带中心亮光）。 */
        private void drawPixelBubble3(Canvas c, int x, int y, int edgeCol, int innerCol) {
            p.setColor(edgeCol);
            c.drawRect(x + px, y, x + px * 2, y + px, p);
            c.drawRect(x + px, y + px * 2, x + px * 2, y + px * 3, p);
            c.drawRect(x, y + px, x + px, y + px * 2, p);
            c.drawRect(x + px * 2, y + px, x + px * 3, y + px * 2, p);
            p.setColor(0xCCFFFFFF);
            c.drawRect(x + px, y + px, x + px * 2, y + px * 2, p);
        }

        /** 5x5 像素十字闪星（+）。 */
        private void drawPixelStarCross(Canvas c, int cx, int cy, int col) {
            p.setColor(col);
            c.drawRect(cx, cy - px * 2, cx + px, cy + px * 3, p);
            c.drawRect(cx - px * 2, cy, cx + px * 3, cy + px, p);
            p.setColor(0xF0FFFFFF);
            c.drawRect(cx, cy, cx + px, cy + px, p);
        }

        /** 5x5 空心像素菱形。 */
        private void drawPixelDiamond(Canvas c, int cx, int cy, int col) {
            p.setColor(col);
            c.drawRect(cx, cy - px * 2, cx + px, cy - px, p);
            c.drawRect(cx, cy + px * 2, cx + px, cy + px * 3, p);
            c.drawRect(cx - px * 2, cy, cx - px, cy + px, p);
            c.drawRect(cx + px * 2, cy, cx + px * 3, cy + px, p);
            c.drawRect(cx - px, cy - px, cx, cy, p);
            c.drawRect(cx + px, cy - px, cx + px * 2, cy, p);
            c.drawRect(cx - px, cy + px, cx, cy + px * 2, p);
            c.drawRect(cx + px, cy + px, cx + px * 2, cy + px * 2, p);
        }

        private void drawMicroDot(Canvas c, int x, int y, int col) {
            p.setColor(col);
            c.drawRect(x, y, x + px, y + px, p);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * 通透赛博大正三角形阵 + 左上到右下亮青色霓虹浪潮呼吸背景层（可插拔：受 sp.ambientGlow / sp.ambientGlowAlpha / sp.motionEnable 控制）。
     * 3 团错相高亮径向霓虹光晕 + 大尺寸等边三角形密铺网格（每次呼吸从左上到右下如浪潮般依次点亮/暗下亮青色边框）+ 左右霓虹光刃，
     * 线段坐标按宽高预缓存、onDraw 零 GC，30fps 节流、退后台自动停帧省电。
     */
    public static final class AmbientNeonGlowView extends View {
        private final SkinPack skin;
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint triBasePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint triWavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint triHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private long startMs = -1L;
        private boolean running = false;

        // 预缓存的正三角形阵去重边：[x1, y1, x2, y2, diag(0..1)] * edgeCount
        private float[] triEdges;
        private int triEdgeCount = 0;
        private int cachedW = -1;
        private int cachedH = -1;

        private final Runnable tick = new Runnable() {
            @Override public void run() {
                if (!running) return;
                invalidate();
                postDelayed(this, 33L); // ~30fps，流畅且低耗电
            }
        };

        public AmbientNeonGlowView(Context ctx, SkinPack sp) {
            super(ctx);
            this.skin = (sp != null) ? sp : UiTheme.current();
            float d = ctx.getResources().getDisplayMetrics().density;
            triBasePaint.setStyle(Paint.Style.STROKE);
            triBasePaint.setStrokeWidth(Math.max(1f, 0.9f * d));
            triWavePaint.setStyle(Paint.Style.STROKE);
            triWavePaint.setStrokeWidth(Math.max(1.2f, 1.25f * d));
            triWavePaint.setStrokeCap(Paint.Cap.ROUND);
            triHaloPaint.setStyle(Paint.Style.STROKE);
            triHaloPaint.setStrokeWidth(Math.max(2.6f, 3.6f * d));
            triHaloPaint.setStrokeCap(Paint.Cap.ROUND);

            setClickable(false);
            setFocusable(false);
            setFocusableInTouchMode(false);
        }

        private void ensureTriangleGrid(int w, int h) {
            if (w == cachedW && h == cachedH && triEdges != null) return;
            cachedW = w;
            cachedH = h;
            float side = Math.max(48f, UiTheme.dp(getContext(), 56));
            float triH = side * 0.8660254f; // sqrt(3)/2
            int rows = (int) Math.ceil(h / triH) + 2;
            int cols = (int) Math.ceil(w / side) + 3;
            int maxEdges = rows * cols * 3;
            float[] buf = new float[maxEdges * 5];
            int idx = 0;
            float diagSpan = Math.max(1f, (float) (w + h));

            for (int r = -1; r <= rows; r++) {
                float y = r * triH;
                float xOff = ((r & 1) != 0) ? (side * 0.5f) : 0f;
                for (int c = -1; c <= cols; c++) {
                    float x = c * side + xOff;
                    // 1) 水平右连边
                    idx = addEdge(buf, idx, x, y, x + side, y, diagSpan);
                    // 2) 右下斜边
                    idx = addEdge(buf, idx, x, y, x + side * 0.5f, y + triH, diagSpan);
                    // 3) 左下斜边
                    idx = addEdge(buf, idx, x, y, x - side * 0.5f, y + triH, diagSpan);
                }
            }
            triEdges = buf;
            triEdgeCount = idx / 5;
        }

        private static int addEdge(float[] buf, int idx, float x1, float y1, float x2, float y2, float diagSpan) {
            if (idx + 5 > buf.length) return idx;
            float mx = (x1 + x2) * 0.5f;
            float my = (y1 + y2) * 0.5f;
            buf[idx] = x1;
            buf[idx + 1] = y1;
            buf[idx + 2] = x2;
            buf[idx + 3] = y2;
            buf[idx + 4] = (mx + my) / diagSpan;
            return idx + 5;
        }

        private void startLoop() {
            if (!skin.ambientGlow || skin.ambientGlowAlpha <= 0 || !skin.motionEnable) return;
            if (running) return;
            running = true;
            if (startMs < 0L) startMs = android.os.SystemClock.uptimeMillis();
            removeCallbacks(tick);
            post(tick);
        }

        private void stopLoop() {
            running = false;
            removeCallbacks(tick);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            startLoop();
        }

        @Override protected void onDetachedFromWindow() {
            stopLoop();
            super.onDetachedFromWindow();
        }

        @Override protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility == View.VISIBLE) startLoop();
            else stopLoop();
        }

        @Override protected void onDraw(Canvas canvas) {
            if (!skin.ambientGlow || skin.ambientGlowAlpha <= 0) return;
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;

            long now = android.os.SystemClock.uptimeMillis();
            if (startMs < 0L) startMs = now;
            double sec = skin.motionEnable ? ((now - startMs) / 1000.0) : 0.65;

            int maxA = skin.ambientGlowAlpha; // 默认 78，通透霓虹不刺眼
            // 三团错相正弦呼吸（0.55 ~ 1.0 倍平滑起伏）
            float p1 = (float) (0.58 + 0.42 * (0.5 + 0.5 * Math.sin(sec * 1.15)));
            float p2 = (float) (0.54 + 0.46 * (0.5 + 0.5 * Math.sin(sec * 0.92 + 2.1)));
            float p3 = (float) (0.50 + 0.50 * (0.5 + 0.5 * Math.sin(sec * 0.78 + 4.2)));

            // 1) 三团高亮通透径向霓虹光晕（电光紫 / 冰青 / 骇客粉）
            drawRadialOrb(canvas, w * 0.12f, h * 0.14f, w * 0.80f, skin.accent, Math.round(maxA * p1));
            drawRadialOrb(canvas, w * 0.90f, h * 0.48f, w * 0.84f, skin.accentAlt, Math.round(maxA * 0.92f * p2));
            drawRadialOrb(canvas, w * 0.18f, h * 0.86f, w * 0.72f, skin.accentPink, Math.round(maxA * 0.78f * p3));

            // 2) 大正三角形阵 + 左上到右下亮青色霓虹浪潮（收暗至沉稳内敛、不抢卡片主体）
            ensureTriangleGrid(w, h);
            int cyan = skin.accentAlt;
            int cyanPeak = SkinPack.blend(cyan, 0xFFFFFFFF, 0.22f);
            int baseAlpha = Math.max(8, Math.min(16, maxA / 4));
            triBasePaint.setColor(SkinPack.withAlpha(cyan, baseAlpha));

            // 浪潮波前从左上(-0.22)平缓涌向右下(1.28)，每轮 ~4.4 秒
            float wavePos = (float) (((sec * 0.34) % 1.52) - 0.22);
            float inv2Sigma2 = 1f / (2f * 0.145f * 0.145f);
            int peakLineA = Math.min(112, Math.round(maxA * 1.95f));
            int peakHaloA = Math.min(42, Math.round(maxA * 0.72f));

            float[] edges = triEdges;
            int count = triEdgeCount;
            for (int i = 0; i < count; i++) {
                int o = i * 5;
                float x1 = edges[o];
                float y1 = edges[o + 1];
                float x2 = edges[o + 2];
                float y2 = edges[o + 3];
                float diag = edges[o + 4];

                float dist = diag - wavePos;
                float wave = (float) Math.exp(-(dist * dist) * inv2Sigma2);
                if (wave < 0.06f) {
                    canvas.drawLine(x1, y1, x2, y2, triBasePaint);
                } else {
                    if (wave > 0.24f) {
                        triHaloPaint.setColor(SkinPack.withAlpha(cyan, Math.round(peakHaloA * wave)));
                        canvas.drawLine(x1, y1, x2, y2, triHaloPaint);
                    }
                    int lineCol = (wave > 0.70f) ? SkinPack.blend(cyan, cyanPeak, (wave - 0.70f) / 0.30f) : cyan;
                    int lineA = baseAlpha + Math.round((peakLineA - baseAlpha) * wave);
                    triWavePaint.setColor(SkinPack.withAlpha(lineCol, Math.min(255, lineA)));
                    canvas.drawLine(x1, y1, x2, y2, triWavePaint);
                }
            }

            // 3) 屏幕左右垂直霓虹光刃侧晕（柔和收暗）
            int edgeW = Math.max(10, UiTheme.dp(getContext(), 9));
            int leftA = Math.min(95, Math.round(maxA * 0.85f * p1));
            int rightA = Math.min(95, Math.round(maxA * 0.82f * p2));
            edgePaint.setShader(new android.graphics.LinearGradient(
                    0, 0, edgeW, 0,
                    SkinPack.withAlpha(skin.accent, leftA), 0x00000000,
                    android.graphics.Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, edgeW, h, edgePaint);

            edgePaint.setShader(new android.graphics.LinearGradient(
                    w, 0, w - edgeW, 0,
                    SkinPack.withAlpha(skin.accentAlt, rightA), 0x00000000,
                    android.graphics.Shader.TileMode.CLAMP));
            canvas.drawRect(w - edgeW, 0, w, h, edgePaint);
        }

        private void drawRadialOrb(Canvas canvas, float cx, float cy, float radius, int color, int centerAlpha) {
            if (radius <= 1f || centerAlpha <= 0) return;
            int a0 = Math.min(255, centerAlpha);
            int c0 = SkinPack.withAlpha(color, a0);
            int c1 = SkinPack.withAlpha(color, Math.round(a0 * 0.38f));
            glowPaint.setShader(new android.graphics.RadialGradient(
                    cx, cy, radius,
                    new int[]{ c0, c1, 0x00000000 },
                    new float[]{ 0f, 0.48f, 1f },
                    android.graphics.Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, radius, glowPaint);
        }
    }

    /**
     * 主界面 · 微像素高精圆角异形存档卡（与圆桌 CyberCatShardDrawable 同源微像素美学）。
     * 一体闭合平滑圆角卡带耳 + 4 套微异形轮廓（机甲斜角/微翼/微尾/信号柱）+ 半透玻璃底色 + 晶莹水珠与发光能量脊。
     */
    public static final class MicroPixelSaveSlotDrawable extends Drawable {
        private final float d;
        private final SkinPack skin;
        private final int accent;
        private final int variant;
        private final int seed;

        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path bodyPath = new android.graphics.Path();

        public MicroPixelSaveSlotDrawable(Context ctx, SkinPack sp, int accent, int variant, int seed) {
            this.d = ctx.getResources().getDisplayMetrics().density;
            this.skin = (sp != null) ? sp : UiTheme.current();
            this.accent = accent;
            this.variant = variant & 3;
            this.seed = seed;

            fillPaint.setStyle(Paint.Style.FILL);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(Math.max(1.4f, 1.45f * d));
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
        }

        private float dp(float v) { return v * d; }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            float w = b.width();
            float h = b.height();
            if (w < dp(80) || h < dp(56)) return;

            float pad = dp(2.5f);
            float l = b.left + pad;
            float r = b.right - pad;
            float t = b.top + pad;
            float bt = b.bottom - pad;
            float tabH = dp(22);
            float bodyTop = t + tabH;
            float cr = dp(11); // 圆润精致微圆角
            float tabW = Math.min(dp(118), (r - l) * 0.38f);
            float chamfer = dp(12);

            // 1) 一体成型闭合路径（平滑圆角卡带耳 + 4 套精致微异形轮廓）
            bodyPath.reset();
            // 从左上卡带耳左侧圆角起笔
            bodyPath.moveTo(l, t + dp(8));
            bodyPath.quadTo(l, t, l + dp(8), t);
            // 卡带耳顶边
            bodyPath.lineTo(l + tabW - dp(10), t);
            // 卡带耳右侧平滑斜坡汇入卡片顶边
            bodyPath.cubicTo(l + tabW - dp(2), t, l + tabW + dp(4), bodyTop, l + tabW + dp(14), bodyTop);

            if (variant == 1) {
                // 变体 1：右上微挑机甲小耳翼
                bodyPath.lineTo(r - dp(42), bodyTop);
                bodyPath.cubicTo(r - dp(32), bodyTop, r - dp(26), t + dp(6), r - dp(14), t + dp(6));
                bodyPath.quadTo(r, t + dp(6), r, t + dp(18));
            } else {
                // 标准平滑右上微圆角
                bodyPath.lineTo(r - cr, bodyTop);
                bodyPath.quadTo(r, bodyTop, r, bodyTop + cr);
            }

            // 右下角：变体 0 / 3 走精致 45° 机甲斜切角，变体 1 / 2 走圆润微圆角
            if (variant == 0 || variant == 3) {
                bodyPath.lineTo(r, bt - chamfer);
                bodyPath.lineTo(r - chamfer, bt);
            } else {
                bodyPath.lineTo(r, bt - cr);
                bodyPath.quadTo(r, bt, r - cr, bt);
            }

            // 底边与左下角
            if (variant == 2) {
                // 变体 2：左下精致微对话折角
                bodyPath.lineTo(l + dp(26), bt);
                bodyPath.lineTo(l + dp(14), bt - dp(6));
                bodyPath.lineTo(l + dp(6), bt - dp(6));
                bodyPath.quadTo(l, bt - dp(6), l, bt - dp(13));
            } else {
                bodyPath.lineTo(l + cr, bt);
                bodyPath.quadTo(l, bt, l, bt - cr);
            }
            bodyPath.close();

            // 半透深海玻璃底色渐变
            int g0 = SkinPack.withAlpha(SkinPack.blend(skin.surface, accent, 0.14f), 224);
            int g1 = SkinPack.withAlpha(skin.surface, 210);
            int g2 = SkinPack.withAlpha(SkinPack.blend(skin.surfaceAlt, accent, 0.08f), 226);
            fillPaint.setShader(new android.graphics.LinearGradient(
                    l, t, r, bt,
                    new int[]{ g0, g1, g2 },
                    new float[]{ 0f, 0.55f, 1f },
                    android.graphics.Shader.TileMode.CLAMP));
            canvas.drawPath(bodyPath, fillPaint);

            // 顶边玻璃受光高光线
            fxPaint.setShader(null);
            fxPaint.setStyle(Paint.Style.STROKE);
            fxPaint.setStrokeWidth(Math.max(1f, 0.9f * d));
            fxPaint.setColor(0x42FFFFFF);
            float hlRight = (variant == 1) ? (r - dp(44)) : (r - cr - dp(2));
            canvas.drawLine(l + tabW + dp(14), bodyTop + dp(1.2f), hlRight, bodyTop + dp(1.2f), fxPaint);

            // 左侧圆头霓虹能量脊
            fxPaint.setStyle(Paint.Style.FILL);
            float spineX = l + dp(6);
            float spineT = bodyTop + dp(12);
            float spineB = bt - dp(16);
            if (spineB > spineT + dp(10)) {
                fxPaint.setShader(new android.graphics.LinearGradient(
                        spineX, spineT, spineX, spineB,
                        new int[]{ accent, SkinPack.withAlpha(accent, 90) },
                        null, android.graphics.Shader.TileMode.CLAMP));
                canvas.drawRoundRect(spineX, spineT, spineX + dp(2.8f), spineB, dp(1.4f), dp(1.4f), fxPaint);
                fxPaint.setShader(null);
            }

            // 顶部右侧精致「微像素」赛博小饰件（按 4 种变体错落点缀）
            drawMicroDecor(canvas, r, t, bodyTop, bt);

            // 晶莹雨夜微水珠
            float dropX = r - dp(16 + (Math.abs(seed) % 3) * 5);
            float dropY = bodyTop + dp(22 + (Math.abs(seed >> 2) % 2) * 8);
            drawMicroDroplet(canvas, dropX, dropY, dp(2.8f));

            // 柔和彩色渐变外描边
            int s0 = accent;
            int s1 = SkinPack.blend(skin.accent, skin.accentAlt, 0.5f);
            int s2 = SkinPack.withAlpha(accent, 210);
            strokePaint.setShader(new android.graphics.LinearGradient(
                    l, t, r, bt,
                    new int[]{ SkinPack.withAlpha(s0, 230), SkinPack.withAlpha(s1, 185), s2 },
                    new float[]{ 0f, 0.52f, 1f },
                    android.graphics.Shader.TileMode.CLAMP));
            canvas.drawPath(bodyPath, strokePaint);
        }

        private void drawMicroDecor(Canvas c, float r, float t, float bodyTop, float bt) {
            fxPaint.setShader(null);
            fxPaint.setStyle(Paint.Style.FILL);
            float y = t + dp(11);
            if (variant == 0) {
                // 3 颗精致渐变发光状态点
                int[] cols = { accent, skin.accentAlt, skin.ok };
                for (int i = 0; i < 3; i++) {
                    float cx = r - dp(36) + i * dp(10);
                    fxPaint.setColor(SkinPack.withAlpha(cols[i], 90));
                    c.drawCircle(cx, y, dp(4f), fxPaint);
                    fxPaint.setColor(cols[i]);
                    c.drawCircle(cx, y, dp(2f), fxPaint);
                }
            } else if (variant == 1) {
                // 右上翼内一颗绿色雷达微光点
                float bx = r - dp(14);
                float by = t + dp(14);
                fxPaint.setShader(new android.graphics.RadialGradient(
                        bx, by, dp(6.5f),
                        new int[]{ 0xFFFFFFFF, SkinPack.withAlpha(skin.ok, 210), 0x00000000 },
                        new float[]{ 0f, 0.36f, 1f },
                        android.graphics.Shader.TileMode.CLAMP));
                c.drawCircle(bx, by, dp(6.5f), fxPaint);
                fxPaint.setShader(null);
            } else if (variant == 2) {
                // 两颗小巧全息菱形微星
                drawMiniDiamond(c, r - dp(26), y, dp(3.5f), accent);
                drawMiniDiamond(c, r - dp(14), y - dp(2), dp(2.4f), skin.accentAlt);
            } else {
                // 4 格递增微光信号能量柱
                int[] cols = { skin.accent, skin.accentAlt, skin.ok, skin.accentPink };
                for (int i = 0; i < 4; i++) {
                    float bx = r - dp(36) + i * dp(6.5f);
                    float bh = dp(4.5f + i * 2.2f);
                    fxPaint.setColor(cols[i]);
                    c.drawRoundRect(bx, bodyTop - dp(4) - bh, bx + dp(3.8f), bodyTop - dp(4), dp(1.5f), dp(1.5f), fxPaint);
                }
            }
        }

        private void drawMiniDiamond(Canvas c, float cx, float cy, float r, int col) {
            fxPaint.setColor(SkinPack.withAlpha(col, 90));
            c.drawCircle(cx, cy, r * 1.4f, fxPaint);
            c.save();
            c.rotate(45f, cx, cy);
            fxPaint.setColor(col);
            c.drawRoundRect(cx - r * 0.7f, cy - r * 0.7f, cx + r * 0.7f, cy + r * 0.7f, r * 0.2f, r * 0.2f, fxPaint);
            c.restore();
        }

        private void drawMicroDroplet(Canvas c, float cx, float cy, float r) {
            fxPaint.setStyle(Paint.Style.FILL);
            fxPaint.setShader(new android.graphics.RadialGradient(
                    cx - r * 0.25f, cy - r * 0.25f, r * 1.15f,
                    new int[]{ 0xEEFFFFFF, SkinPack.withAlpha(skin.accentAlt, 100), SkinPack.withAlpha(skin.page, 60), SkinPack.withAlpha(skin.accentAlt, 150) },
                    new float[]{ 0f, 0.30f, 0.72f, 1f },
                    android.graphics.Shader.TileMode.CLAMP));
            c.drawOval(cx - r * 0.9f, cy - r * 1.05f, cx + r * 0.9f, cy + r * 1.05f, fxPaint);
            fxPaint.setShader(null);
            fxPaint.setColor(0xF0FFFFFF);
            c.drawCircle(cx - r * 0.25f, cy - r * 0.32f, Math.max(0.8f, r * 0.28f), fxPaint);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * 真·微像素（Hi-Bit 中等分辨率精细像素画）一体成型赛博猫耳水珠晶片卡背景（CircleActivity 圆桌列表专属）。
     * 关闭抗锯齿、严格按细密像素格（px ≈ 1.65dp）扫描阶梯绘制：
     * 立体双猫耳 + 半透内耳廓 + 左右 3 根机甲散热胡须 + 头顶中央 6 款随机微像素头饰（呆毛/小花/爱心/皇冠/闪电/蝴蝶结）+ 像素雷达灯与雨滴。
     */
    public static final class CyberCatShardDrawable extends Drawable {
        private final float d;
        private final int px;
        private final SkinPack skin;
        private final int accentColor;
        private final boolean showBeacon;
        private final int seed;
        private final int ornamentType; // 0=呆毛, 1=小花, 2=爱心, 3=皇冠, 4=闪电, 5=蝴蝶结

        private final Paint p = new Paint();

        public CyberCatShardDrawable(Context ctx, SkinPack sp, int accentColor, boolean showBeacon, int seed) {
            this(ctx, sp, accentColor, showBeacon, seed, Math.abs(seed) % 6);
        }

        public CyberCatShardDrawable(Context ctx, SkinPack sp, int accentColor, boolean showBeacon,
                                     int seed, int ornamentType) {
            this.d = ctx.getResources().getDisplayMetrics().density;
            this.px = Math.max(3, Math.round(1.65f * d)); // 精细微像素格
            this.skin = (sp != null) ? sp : UiTheme.current();
            this.accentColor = accentColor;
            this.showBeacon = showBeacon;
            this.seed = seed;
            this.ornamentType = Math.abs(ornamentType) % 6;
            p.setAntiAlias(false);
            p.setStyle(Paint.Style.FILL);
        }

        private float dp(float v) { return v * d; }

        @Override public boolean getPadding(Rect padding) {
            // 左右各多留 6dp 给散热胡须，顶部留 33dp 给猫耳与头顶饰品
            padding.set(Math.round(dp(20)), Math.round(dp(33)), Math.round(dp(20)), Math.round(dp(14)));
            return true;
        }

        /** 计算第 col 列的顶部像素格行号（earBaseRow = 猫头中间平顶行号）。 */
        private static int topRowForCol(int col, int cols, int earCols, int earRows) {
            int mirrorCol = Math.min(col, cols - 1 - col);
            if (mirrorCol >= earCols) return earRows;
            float u = (float) mirrorCol / (float) Math.max(1, earCols);
            float hNorm;
            if (u < 0.28f) {
                float t = u / 0.28f;
                hNorm = 0.22f + 0.78f * (float) Math.sin(t * Math.PI * 0.5);
            } else {
                float t = (u - 0.28f) / 0.72f;
                hNorm = (float) Math.pow(1.0 - t, 1.35);
            }
            return Math.max(0, Math.min(earRows, earRows - Math.round(hNorm * earRows)));
        }

        private static int bottomRowForCol(int col, int cols, int rows, int chamferCols) {
            int edgeDist = Math.min(col, cols - 1 - col);
            if (edgeDist < chamferCols) {
                return rows - 1 - (chamferCols - edgeDist);
            }
            return rows - 1;
        }

        private int borderColorAt(float frac) {
            int s0 = (accentColor == skin.ok) ? skin.ok : skin.accentAlt;
            int s1 = (accentColor == skin.ok) ? skin.accentAlt : skin.accent;
            int s2 = accentColor;
            if (frac <= 0.5f) return SkinPack.blend(s0, s1, frac * 2f);
            return SkinPack.blend(s1, s2, (frac - 0.5f) * 2f);
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w < px * 30 || h < px * 20) return;

            int sideMargin = px * 5; // 左右外侧留出 5 格给舒展的骑跨式机甲散热夹
            int topMargin = px * 3;  // 顶部留出 3 格给呆毛/小花/爱心等头饰伸展
            int ox = b.left + sideMargin;
            int oy = b.top + topMargin;
            int cols = Math.max(20, (w - sideMargin * 2) / px);
            int rows = Math.max(16, (h - topMargin - px) / px);
            int earRows = Math.max(9, Math.min(13, Math.round(dp(19) / px)));
            int earCols = Math.max(14, Math.min(Math.round(cols * 0.22f), Math.round(dp(64) / px)));
            int chamfer = Math.max(4, Math.min(7, Math.round(dp(10) / px)));

            int[] topR = new int[cols];
            int[] botR = new int[cols];
            for (int c = 0; c < cols; c++) {
                topR[c] = topRowForCol(c, cols, earCols, earRows);
                botR[c] = bottomRowForCol(c, cols, rows, chamfer);
            }

            // 1) 微像素深海玻璃半透底色
            int gTop = SkinPack.withAlpha(SkinPack.blend(skin.surface, accentColor, 0.16f), 226);
            int gMid = SkinPack.withAlpha(skin.surface, 214);
            int gBot = SkinPack.withAlpha(SkinPack.blend(skin.surfaceAlt, accentColor, 0.11f), 228);
            p.setShader(new android.graphics.LinearGradient(
                    ox, oy, ox + cols * px, oy + rows * px,
                    new int[]{ gTop, gMid, gBot },
                    new float[]{ 0f, 0.52f, 1f },
                    android.graphics.Shader.TileMode.CLAMP));
            for (int c = 0; c < cols; c++) {
                int x = ox + c * px;
                int y0 = oy + topR[c] * px;
                int y1 = oy + (botR[c] + 1) * px;
                if (y1 > y0) canvas.drawRect(x, y0, x + px, y1, p);
            }
            p.setShader(null);

            // 2) 顶部平顶内侧 1 格微像素玻璃高光线
            p.setColor(0x40FFFFFF);
            canvas.drawRect(ox + earCols * px, oy + (earRows + 1) * px,
                    ox + (cols - earCols) * px, oy + (earRows + 2) * px, p);

            // 3) 左右立体微像素内耳廓
            int leftEarCol = (accentColor == skin.ok) ? skin.ok : skin.accentAlt;
            int rightEarCol = (accentColor == skin.ok) ? skin.accentAlt : skin.accentPink;
            drawPixelInnerEar(canvas, ox, oy, cols, earCols, earRows, true, leftEarCol);
            drawPixelInnerEar(canvas, ox, oy, cols, earCols, earRows, false, rightEarCol);

            // 4) 左耳尖微像素十字发光雷达呼吸灯
            if (showBeacon) {
                int bx = ox + Math.max(3, Math.round(earCols * 0.28f)) * px;
                int by = oy + Math.max(3, earRows / 2 - 1) * px;
                p.setColor(SkinPack.withAlpha(skin.ok, 75));
                canvas.drawRect(bx - px * 2, by - px, bx + px * 3, by + px * 2, p);
                canvas.drawRect(bx - px, by - px * 2, bx + px * 2, by + px * 3, p);
                p.setColor(SkinPack.withAlpha(skin.ok, 235));
                canvas.drawRect(bx - px, by, bx + px * 2, by + px, p);
                canvas.drawRect(bx, by - px, bx + px, by + px * 2, p);
                p.setColor(0xFFFFFFFF);
                canvas.drawRect(bx, by, bx + px, by + px, p);
            }

            // 5) 微像素晶莹雨滴 + 1 格像素雨痕
            int dropCol1 = cols - 8 - (Math.abs(seed) % 3) * 2;
            int dropRow1 = earRows + 14 + (Math.abs(seed) % 2) * 3;
            drawPixelDroplet(canvas, ox + dropCol1 * px, oy + dropRow1 * px, true);
            drawPixelDroplet(canvas, ox + (cols - 13 - (Math.abs(seed) % 2) * 2) * px, oy + (earRows + 8) * px, false);

            // 6) 整圈锐利微像素阶梯外描边
            for (int c = 0; c < cols; c++) {
                float frac = (float) c / (float) Math.max(1, cols - 1);
                p.setColor(SkinPack.withAlpha(borderColorAt(frac), 235));
                int x = ox + c * px;

                int tr = topR[c];
                int trMin = tr, trMax = tr;
                if (c > 0) {
                    trMin = Math.min(trMin, topR[c - 1]);
                    trMax = Math.max(trMax, topR[c - 1]);
                }
                canvas.drawRect(x, oy + trMin * px, x + px, oy + (trMax + 1) * px, p);

                int br = botR[c];
                int brMin = br, brMax = br;
                if (c > 0) {
                    brMin = Math.min(brMin, botR[c - 1]);
                    brMax = Math.max(brMax, botR[c - 1]);
                }
                canvas.drawRect(x, oy + brMin * px, x + px, oy + (brMax + 1) * px, p);
            }

            // 左右垂直侧边
            int leftEdgeCol = SkinPack.withAlpha(borderColorAt(0f), 235);
            int rightEdgeCol = SkinPack.withAlpha(borderColorAt(1f), 235);
            p.setColor(leftEdgeCol);
            canvas.drawRect(ox, oy + topR[0] * px, ox + px, oy + (botR[0] + 1) * px, p);
            p.setColor(rightEdgeCol);
            canvas.drawRect(ox + (cols - 1) * px, oy + topR[cols - 1] * px,
                    ox + cols * px, oy + (botR[cols - 1] + 1) * px, p);

            // 7) 左右各 3 枚舒展骑跨式「机甲散热夹 / 猫猫胡须夹」
            int bodyMidY = oy + (earRows + (rows - earRows) / 2 - 2) * px;
            int bodySpan = Math.max(px * 18, (rows - earRows) * px);
            drawWhiskerFins(canvas, ox, bodyMidY, bodySpan, true, borderColorAt(0f));
            drawWhiskerFins(canvas, ox + (cols - 1) * px, bodyMidY, bodySpan, false, borderColorAt(1f));

            // 8) 猫猫头顶中央随机微像素饰品（骑跨在平顶凹槽中央）
            int centerX = ox + (cols / 2) * px;
            int flatTopY = oy + earRows * px;
            drawHeadOrnament(canvas, centerX, flatTopY);
        }

        /**
         * 左右各 3 枚舒展骑跨式「机甲散热夹 / 猫猫胡须夹」。
         * 拉开宽间距，稳稳骑跨夹住卡片左右边框（外伸 4 格 + 骑入框内 3 格），厚实有立体高光，绝不密集杂乱。
         */
        private void drawWhiskerFins(Canvas c, int edgeColX, int midY, int bodySpan, boolean isLeft, int col) {
            int gap = Math.max(px * 9, (bodySpan / 4 / px) * px); // 宽舒间距（约 9~11 格）
            int[] yOffsets = { -gap, 0, gap };
            int[] outerLens = { 4, 5, 4 }; // 中间略长一点，呼应猫胡须弧度
            int innerLen = 3;              // 骑跨夹入卡片边框内侧 3 格

            int fillCol = SkinPack.withAlpha(SkinPack.blend(skin.surfaceAlt, col, 0.28f), 245);
            int edgeHi = SkinPack.withAlpha(col, 240);
            int edgeShadow = SkinPack.withAlpha(skin.page, 235);
            int coreLight = SkinPack.withAlpha(SkinPack.blend(col, 0xFFFFFFFF, 0.45f), 235);

            for (int i = 0; i < 3; i++) {
                int cy = midY + yOffsets[i];
                int outL = outerLens[i];
                int xLeft = isLeft ? (edgeColX - outL * px) : (edgeColX - (innerLen - 1) * px);
                int xRight = isLeft ? (edgeColX + innerLen * px) : (edgeColX + (outL + 1) * px);

                // 1) 暗色底影（微像素立体轮廓）
                p.setColor(edgeShadow);
                c.drawRect(xLeft - px, cy - px, xRight + px, cy + px * 3, p);

                // 2) 夹子厚实金属本体（2 格高）
                p.setColor(fillCol);
                c.drawRect(xLeft, cy, xRight, cy + px * 2, p);

                // 3) 上沿亮色霓虹描边（外端斜切 1 格收尖，更有夹片锐度）
                p.setColor(edgeHi);
                if (isLeft) {
                    c.drawRect(xLeft + px, cy - px, xRight, cy, p);      // 顶亮边
                    c.drawRect(xLeft, cy, xLeft + px, cy + px, p);       // 外尖端
                    c.drawRect(xRight - px, cy, xRight, cy + px * 2, p); // 内侧卡扣竖边
                } else {
                    c.drawRect(xLeft, cy - px, xRight - px, cy, p);      // 顶亮边
                    c.drawRect(xRight - px, cy, xRight, cy + px, p);     // 外尖端
                    c.drawRect(xLeft, cy, xLeft + px, cy + px * 2, p);   // 内侧卡扣竖边
                }

                // 4) 夹子内部 1 格高发光刻度条
                p.setColor(coreLight);
                c.drawRect(xLeft + px * 2, cy, xRight - px * 2, cy + px, p);

                // 5) 下沿细暗色收边
                p.setColor(SkinPack.withAlpha(col, 140));
                c.drawRect(xLeft + px, cy + px * 2, xRight - px, cy + px * 3, p);
            }
        }

        /**
         * 猫猫头顶中央 6 款随机微像素饰品（呆毛 / 小花 / 爱心 / 迷你皇冠 / 闪电天线 / 蝴蝶结）。
         * 全部使用锐利微像素矩阵绘制，骑跨在 flatTopY 上。
         */
        private void drawHeadOrnament(Canvas c, int cx, int topY) {
            switch (ornamentType) {
                case 0: // 呆毛 (Ahoge) —— 俏皮双色翘呆毛
                    drawSpriteCentered(c, new String[]{
                            "...111....",
                            "..12211...",
                            ".12..111..",
                            ".1....11..",
                            "......11.1",
                            ".....1111.",
                            ".....111.."
                    }, cx, topY + px, skin.accentAlt, 0xFFFFFFFF, skin.accent);
                    break;
                case 1: // 小花 (Pixel Flower) —— 粉白花瓣 + 亮黄花蕊 + 嫩绿小叶
                    drawSpriteCentered(c, new String[]{
                            "...111....",
                            "..12221...",
                            ".1233321..",
                            "123333321.",
                            ".1233321..",
                            "..12221...",
                            ".4411144.."
                    }, cx, topY + px, skin.accentPink, 0xFFFFE6F5, skin.warn, skin.ok);
                    break;
                case 2: // 像素爱心 (Pixel Heart) —— 霓虹粉立体爱心 + 白色高光
                    drawSpriteCentered(c, new String[]{
                            ".111..111.",
                            "1221111111",
                            "1211111111",
                            "1111111111",
                            ".11111111.",
                            "..111111..",
                            "...1111...",
                            "....11...."
                    }, cx, topY + px, skin.accentPink, 0xFFFFFFFF, skin.accent);
                    break;
                case 3: // 迷你像素皇冠 (Mini Crown) —— 金色三尖皇冠 + 红蓝宝石
                    drawSpriteCentered(c, new String[]{
                            "1...11...1",
                            "11.1221.11",
                            "1111221111",
                            "1311441131",
                            "1111111111",
                            ".11111111."
                    }, cx, topY + px, skin.warn, 0xFFFFF5B8, skin.accentPink, skin.accentAlt);
                    break;
                case 4: // 像素闪电天线 (Cyber Bolt) —— 亮黄赛博小闪电
                    drawSpriteCentered(c, new String[]{
                            "....111...",
                            "...121....",
                            "..121.....",
                            ".122111...",
                            "...1221...",
                            "..121.....",
                            ".11......."
                    }, cx, topY + px, skin.warn, 0xFFFFFFFF, skin.accentAlt);
                    break;
                default: // 蝴蝶结 (Pixel Bow) —— 大肥鱼同款蓝粉双色蝴蝶结
                    drawSpriteCentered(c, new String[]{
                            "111....111",
                            "1221..1221",
                            "1221331221",
                            "1113443111",
                            ".11.33.11.",
                            "..1....1.."
                    }, cx, topY + px, skin.accentAlt, 0xFFD9FCFF, skin.accentPink, 0xFFFFFFFF);
                    break;
            }
        }

        private void drawSpriteCentered(Canvas c, String[] grid, int cx, int bottomY, int... palette) {
            int rows = grid.length;
            int cols = grid[0].length();
            int startX = cx - (cols * px) / 2;
            int startY = bottomY - rows * px;
            // 先画 1 格暗色像素描边阴影让头饰在任意背景上都超级清晰
            p.setColor(SkinPack.withAlpha(skin.page, 210));
            for (int r = 0; r < rows; r++) {
                String row = grid[r];
                for (int col = 0; col < row.length(); col++) {
                    if (row.charAt(col) != '.') {
                        int x = startX + col * px;
                        int y = startY + r * px;
                        c.drawRect(x - px, y, x + px * 2, y + px, p);
                        c.drawRect(x, y - px, x + px, y + px * 2, p);
                    }
                }
            }
            for (int r = 0; r < rows; r++) {
                String row = grid[r];
                for (int col = 0; col < row.length(); col++) {
                    char ch = row.charAt(col);
                    if (ch >= '1' && ch <= '9') {
                        int idx = ch - '1';
                        if (idx < palette.length) {
                            p.setColor(palette[idx]);
                            c.drawRect(startX + col * px, startY + r * px,
                                    startX + (col + 1) * px, startY + (r + 1) * px, p);
                        }
                    }
                }
            }
        }

        private void drawPixelInnerEar(Canvas c, int ox, int oy, int cols, int earCols, int earRows,
                                       boolean isLeft, int col) {
            int innerStart = 2;
            int innerEnd = Math.max(innerStart + 4, earCols - 3);
            int baseRow = earRows + 1;
            for (int ic = innerStart; ic < innerEnd; ic++) {
                float u = (float) (ic - innerStart) / (float) Math.max(1, innerEnd - innerStart);
                float hNorm = (u < 0.25f) ? (0.35f + 0.65f * (u / 0.25f)) : (float) Math.pow(1.0 - (u - 0.25f) / 0.75f, 1.3);
                int rTop = Math.max(2, baseRow - Math.round(hNorm * (earRows - 3)));
                int gridCol = isLeft ? ic : (cols - 1 - ic);
                int x = ox + gridCol * px;
                p.setColor(SkinPack.withAlpha(col, 42));
                if (baseRow > rTop) {
                    c.drawRect(x, oy + rTop * px, x + px, oy + baseRow * px, p);
                }
                p.setColor(SkinPack.withAlpha(col, 175));
                c.drawRect(x, oy + rTop * px, x + px, oy + (rTop + 1) * px, p);
            }
            int x0 = isLeft ? (ox + innerStart * px) : (ox + (cols - innerEnd) * px);
            int x1 = isLeft ? (ox + innerEnd * px) : (ox + (cols - innerStart) * px);
            p.setColor(SkinPack.withAlpha(col, 110));
            c.drawRect(x0, oy + baseRow * px, x1, oy + (baseRow + 1) * px, p);
        }

        private void drawPixelDroplet(Canvas c, int x, int y, boolean withStreak) {
            if (withStreak) {
                p.setColor(SkinPack.withAlpha(skin.accentAlt, 45));
                c.drawRect(x + px, y - px * 7, x + px * 2, y - px, p);
            }
            p.setColor(SkinPack.withAlpha(skin.accentAlt, 140));
            c.drawRect(x + px, y, x + px * 2, y + px, p);
            c.drawRect(x, y + px, x + px * 3, y + px * 3, p);
            c.drawRect(x + px, y + px * 3, x + px * 2, y + px * 4, p);
            p.setColor(0xF2FFFFFF);
            c.drawRect(x + px, y + px, x + px * 2, y + px * 2, p);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * 圆桌状态更新提醒 · 微微晃动的红色微像素「NEW!」徽章。
     * 以中心为支点做 ±6.5° 俏皮正弦晃动 + 轻微上下弹跳，30fps 节流、离屏自动停帧。
     */
    public static final class PixelNewBadgeView extends View {
        private static final String[] GLYPH_NEW = {
                "1...1.1111.1...1.11",
                "11..1.1....1...1.11",
                "1.1.1.111..1.1.1.11",
                "1..11.1....11.11.11",
                "1...1.1111.1...1...",
                ".................11"
        };

        private final SkinPack skin;
        private final int px;
        private final Paint paint = new Paint();
        private long startMs = -1L;
        private boolean running = false;

        private final Runnable tick = new Runnable() {
            @Override public void run() {
                if (!running) return;
                invalidate();
                postDelayed(this, 33L);
            }
        };

        public PixelNewBadgeView(Context ctx, SkinPack sp) {
            super(ctx);
            this.skin = (sp != null) ? sp : UiTheme.current();
            float d = ctx.getResources().getDisplayMetrics().density;
            this.px = Math.max(3, Math.round(1.9f * d));
            paint.setAntiAlias(false);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int cols = GLYPH_NEW[0].length();
            int rows = GLYPH_NEW.length;
            setMeasuredDimension((cols + 6) * px, (rows + 6) * px);
        }

        private void startLoop() {
            if (!skin.motionEnable || running) return;
            running = true;
            if (startMs < 0L) startMs = android.os.SystemClock.uptimeMillis();
            removeCallbacks(tick);
            post(tick);
        }

        private void stopLoop() {
            running = false;
            removeCallbacks(tick);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            startLoop();
        }

        @Override protected void onDetachedFromWindow() {
            stopLoop();
            super.onDetachedFromWindow();
        }

        @Override protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility == View.VISIBLE) startLoop();
            else stopLoop();
        }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;

            long now = android.os.SystemClock.uptimeMillis();
            if (startMs < 0L) startMs = now;
            double sec = skin.motionEnable ? ((now - startMs) / 1000.0) : 0.25;

            // 微微晃动（±6.5° 旋转 + 轻微上下浮跳）
            float angle = (float) (Math.sin(sec * 5.2) * 6.5);
            float bobY = (float) (Math.sin(sec * 5.2 * 2.0) * px * 0.45);

            int cols = GLYPH_NEW[0].length();
            int rows = GLYPH_NEW.length;
            int ox = (w - cols * px) / 2;
            int oy = (h - rows * px) / 2;

            canvas.save();
            canvas.translate(0f, bobY);
            canvas.rotate(angle, w * 0.5f, h * 0.5f);

            // 深色像素外描边阴影（保证红色字样极度醒目清晰）
            paint.setColor(0xEE18040A);
            for (int r = 0; r < rows; r++) {
                String line = GLYPH_NEW[r];
                for (int c = 0; c < cols; c++) {
                    if (line.charAt(c) == '1') {
                        int x = ox + c * px;
                        int y = oy + r * px;
                        canvas.drawRect(x - px, y, x + px * 2, y + px, paint);
                        canvas.drawRect(x, y - px, x + px, y + px * 2, paint);
                    }
                }
            }

            // 鲜亮霓虹红主体 + 顶部 1 格微高亮
            int redMain = 0xFFFF3355;
            int redHi = 0xFFFF889C;
            for (int r = 0; r < rows; r++) {
                String line = GLYPH_NEW[r];
                for (int c = 0; c < cols; c++) {
                    if (line.charAt(c) == '1') {
                        paint.setColor(r == 0 ? redHi : redMain);
                        canvas.drawRect(ox + c * px, oy + r * px,
                                ox + (c + 1) * px, oy + (r + 1) * px, paint);
                    }
                }
            }
            canvas.restore();
        }
    }

    // ==================== 手绘微像素弹窗图标（彻底替代土味系统彩色 Emoji） ====================
    public static final String[] SPRITE_DLG_KEY = {
            ".........",
            ".PPPPPPP.",
            "PWWWWWWWP",
            "PW.W.W.WP",
            "PWWWWWWWP",
            "PW.WWW.WP",
            ".PPPPPPP.",
            ".........",
            "........."
    };

    public static final String[] SPRITE_DLG_TRASH = {
            "...RRR...",
            ".RRRRRRR.",
            "..R...R..",
            "..RWRWR..",
            "..RWRWR..",
            "..RWRWR..",
            "..RWRWR..",
            "..RRRRR..",
            "........."
    };

    public static final String[] SPRITE_DLG_RESTORE = {
            "...GGG...",
            ".GG...GG.",
            "GG.....GG",
            "G..G.....",
            "GGGG....G",
            "...G...GG",
            ".GG...GG.",
            "...GGG...",
            "........."
    };

    /**
     * 手绘真·微像素异形赛博终端弹窗卡片底框（彻底告别呆板直角灰框）。
     * 顶部左上凸起微像素卡带芯片耳 + 右上 6 级微像素阶梯斜切角 + 3 颗像素状态灯 + 左右骑跨式机甲小卡扣 + 底部双 5 级微像素切角 + 微像素雨滴。
     */
    public static final class PixelDialogCardDrawable extends Drawable {
        private final float d;
        private final int px;
        private final SkinPack skin;
        private final int accent;
        private final Paint p = new Paint();

        public PixelDialogCardDrawable(Context ctx, SkinPack sp, int accent) {
            this.d = ctx.getResources().getDisplayMetrics().density;
            this.px = Math.max(3, Math.round(1.65f * d));
            this.skin = (sp != null) ? sp : UiTheme.current();
            this.accent = accent;
            p.setAntiAlias(false);
            p.setStyle(Paint.Style.FILL);
        }

        private float dp(float v) { return v * d; }

        @Override public boolean getPadding(Rect padding) {
            padding.set(Math.round(dp(18)), Math.round(dp(5)), Math.round(dp(18)), Math.round(dp(16)));
            return true;
        }

        private static int topRow(int c, int cols, int tabCols, int tabRows, int rtChamfer) {
            if (c < tabCols) {
                if (c < 2) return 2 - c; // 卡带耳左上微切角
                return 0;
            }
            int slope = c - tabCols;
            if (slope < tabRows) return slope; // 卡带耳右侧 45° 微像素斜坡
            int rDist = cols - 1 - c;
            if (rDist < rtChamfer) return tabRows + (rtChamfer - rDist); // 右上机甲斜切角
            return tabRows;
        }

        private static int botRow(int c, int cols, int rows, int chamfer) {
            int dist = Math.min(c, cols - 1 - c);
            if (dist < chamfer) return rows - 1 - (chamfer - dist);
            return rows - 1;
        }

        private int edgeColor(float frac) {
            if (frac <= 0.5f) return SkinPack.blend(skin.accentAlt, skin.accent, frac * 2f);
            return SkinPack.blend(skin.accent, accent, (frac - 0.5f) * 2f);
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width(), h = b.height();
            if (w < px * 28 || h < px * 24) return;

            int sideM = px * 3;
            int ox = b.left + sideM;
            int oy = b.top + px;
            int cols = Math.max(24, (w - sideM * 2) / px);
            int rows = Math.max(20, (h - px * 2) / px);
            int tabRows = Math.max(7, Math.min(10, Math.round(dp(15) / px)));
            int tabCols = Math.max(24, Math.min(Math.round(cols * 0.54f), Math.round(dp(150) / px)));
            int rtChamfer = 6;
            int btChamfer = 5;

            int[] topR = new int[cols];
            int[] botR = new int[cols];
            for (int c = 0; c < cols; c++) {
                topR[c] = topRow(c, cols, tabCols, tabRows, rtChamfer);
                botR[c] = botRow(c, cols, rows, btChamfer);
            }

            // 1) 半透深海紫黑微像素玻璃底
            int g0 = SkinPack.withAlpha(SkinPack.blend(skin.surface, skin.accentAlt, 0.14f), 244);
            int g1 = SkinPack.withAlpha(skin.surface, 240);
            int g2 = SkinPack.withAlpha(SkinPack.blend(skin.surfaceAlt, skin.accent, 0.14f), 246);
            p.setShader(new android.graphics.LinearGradient(
                    ox, oy, ox + cols * px, oy + rows * px,
                    new int[]{ g0, g1, g2 }, new float[]{ 0f, 0.5f, 1f },
                    android.graphics.Shader.TileMode.CLAMP));
            for (int c = 0; c < cols; c++) {
                int x = ox + c * px;
                int y0 = oy + topR[c] * px;
                int y1 = oy + (botR[c] + 1) * px;
                if (y1 > y0) canvas.drawRect(x, y0, x + px, y1, p);
            }
            p.setShader(null);

            // 2) 顶边玻璃微像素高光线 + 卡带耳左侧状态呼吸点
            p.setColor(0x40FFFFFF);
            int hlStart = Math.min(cols - rtChamfer - 2, tabCols + tabRows + 1);
            int hlEnd = cols - rtChamfer - 1;
            if (hlEnd > hlStart) {
                canvas.drawRect(ox + hlStart * px, oy + (tabRows + 1) * px,
                        ox + hlEnd * px, oy + (tabRows + 2) * px, p);
            }

            // 右上斜切上方 3 颗微像素状态指示灯（绿/青/粉）
            int[] dotCols = { skin.ok, skin.accentAlt, skin.accentPink };
            int dotY = oy + Math.max(1, tabRows - 4) * px;
            int dotBaseX = ox + (cols - rtChamfer - 12) * px;
            for (int i = 0; i < 3; i++) {
                int dx = dotBaseX + i * px * 3;
                p.setColor(SkinPack.withAlpha(dotCols[i], 90));
                canvas.drawRect(dx - px, dotY, dx + px * 2, dotY + px * 2, p);
                p.setColor(dotCols[i]);
                canvas.drawRect(dx, dotY, dx + px * 2, dotY + px * 2, p);
            }

            // 3) 整圈锐利微像素阶梯外描边
            for (int c = 0; c < cols; c++) {
                float frac = (float) c / (float) Math.max(1, cols - 1);
                p.setColor(SkinPack.withAlpha(edgeColor(frac), 240));
                int x = ox + c * px;
                int tr = topR[c];
                int trMin = c > 0 ? Math.min(tr, topR[c - 1]) : tr;
                int trMax = c > 0 ? Math.max(tr, topR[c - 1]) : tr;
                canvas.drawRect(x, oy + trMin * px, x + px, oy + (trMax + 1) * px, p);

                int br = botR[c];
                int brMin = c > 0 ? Math.min(br, botR[c - 1]) : br;
                int brMax = c > 0 ? Math.max(br, botR[c - 1]) : br;
                canvas.drawRect(x, oy + brMin * px, x + px, oy + (brMax + 1) * px, p);
            }
            p.setColor(SkinPack.withAlpha(edgeColor(0f), 240));
            canvas.drawRect(ox, oy + topR[0] * px, ox + px, oy + (botR[0] + 1) * px, p);
            p.setColor(SkinPack.withAlpha(edgeColor(1f), 240));
            canvas.drawRect(ox + (cols - 1) * px, oy + topR[cols - 1] * px,
                    ox + cols * px, oy + (botR[cols - 1] + 1) * px, p);

            // 4) 左右两侧对称 2 枚骑跨式微像素机甲小卡扣（呼应圆桌猫猫夹子语言）
            int clampY1 = oy + (tabRows + (rows - tabRows) / 3) * px;
            int clampY2 = oy + (tabRows + ((rows - tabRows) * 2) / 3) * px;
            drawSideClamp(canvas, ox, clampY1, true, skin.accentAlt);
            drawSideClamp(canvas, ox, clampY2, true, skin.accent);
            drawSideClamp(canvas, ox + (cols - 1) * px, clampY1, false, skin.accent);
            drawSideClamp(canvas, ox + (cols - 1) * px, clampY2, false, accent);
        }

        private void drawSideClamp(Canvas c, int edgeX, int cy, boolean isLeft, int col) {
            int xL = isLeft ? (edgeX - px * 2) : (edgeX - px);
            int xR = isLeft ? (edgeX + px * 2) : (edgeX + px * 3);
            p.setColor(SkinPack.withAlpha(skin.page, 230));
            c.drawRect(xL - px, cy - px, xR + px, cy + px * 3, p);
            p.setColor(SkinPack.blend(skin.surfaceAlt, col, 0.30f));
            c.drawRect(xL, cy, xR, cy + px * 2, p);
            p.setColor(col);
            c.drawRect(xL, cy, xR, cy + px, p);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * 弹窗内手绘微像素斜切异形选项卡背景（支持正常态与按压高亮态，彻底告别呆板直角横条）。
     */
    public static Drawable pixelOptionCard(Context ctx, SkinPack sp, int accent) {
        StateListDrawable st = new StateListDrawable();
        st.addState(new int[]{ android.R.attr.state_pressed }, new PixelOptionCardDrawable(ctx, sp, accent, true));
        st.addState(new int[]{ }, new PixelOptionCardDrawable(ctx, sp, accent, false));
        return st;
    }

    private static final class PixelOptionCardDrawable extends Drawable {
        private final int px;
        private final SkinPack skin;
        private final int accent;
        private final boolean pressed;
        private final Paint p = new Paint();

        PixelOptionCardDrawable(Context ctx, SkinPack sp, int accent, boolean pressed) {
            float d = ctx.getResources().getDisplayMetrics().density;
            this.px = Math.max(3, Math.round(1.6f * d));
            this.skin = (sp != null) ? sp : UiTheme.current();
            this.accent = accent;
            this.pressed = pressed;
            p.setAntiAlias(false);
            p.setStyle(Paint.Style.FILL);
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            int cols = b.width() / px;
            int rows = b.height() / px;
            if (cols < 10 || rows < 6) return;
            int ox = b.left, oy = b.top;
            int ch = 3; // 右上 & 左下 3 级微像素切角

            int fill = pressed
                    ? SkinPack.blend(skin.surfaceAlt, accent, 0.34f)
                    : SkinPack.blend(skin.surfaceAlt, accent, 0.13f);
            int border = SkinPack.withAlpha(accent, pressed ? 255 : 195);

            // 按列填充微像素斜切底色
            p.setColor(fill);
            for (int c = 0; c < cols; c++) {
                int y0 = (cols - 1 - c < ch) ? (ch - (cols - 1 - c)) : 0;
                int y1 = (c < ch) ? (rows - 1 - (ch - c)) : (rows - 1);
                canvas.drawRect(ox + c * px, oy + y0 * px, ox + (c + 1) * px, oy + (y1 + 1) * px, p);
            }

            // 左侧 2 格宽发光微像素能量条
            p.setColor(accent);
            canvas.drawRect(ox + px, oy + px * 2, ox + px * 3, oy + Math.max(px * 3, (rows - ch - 1) * px), p);

            // 锐利微像素斜切外描边
            p.setColor(border);
            for (int c = 0; c < cols; c++) {
                int y0 = (cols - 1 - c < ch) ? (ch - (cols - 1 - c)) : 0;
                int y1 = (c < ch) ? (rows - 1 - (ch - c)) : (rows - 1);
                canvas.drawRect(ox + c * px, oy + y0 * px, ox + (c + 1) * px, oy + (y0 + 1) * px, p);
                canvas.drawRect(ox + c * px, oy + y1 * px, ox + (c + 1) * px, oy + (y1 + 1) * px, p);
            }
            canvas.drawRect(ox, oy, ox + px, oy + (rows - ch) * px, p);
            canvas.drawRect(ox + (cols - 1) * px, oy + ch * px, ox + cols * px, oy + rows * px, p);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * 微像素 · 全息四席反应堆（100% 还原图二比例）。
     * 清晰发光虚线旋转外环 + 四颗带优雅间距与圆角的 45° 菱形（DS/豆包/GLM/Kimi）+ 柔和呼吸中心聚变圆核。
     */
    public static final class ArcReactorView extends View {
        private final SkinPack skin;
        private final int ringColor;
        private final int coreColor;
        private final boolean activeMotion;

        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint petalPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF petalRect = new RectF();
        private long startMs = -1L;
        private boolean running = false;

        private final Runnable tick = new Runnable() {
            @Override public void run() {
                if (!running) return;
                invalidate();
                postDelayed(this, 33L);
            }
        };

        public ArcReactorView(Context ctx, SkinPack sp, int ringColor, int coreColor, boolean activeMotion) {
            super(ctx);
            this.skin = (sp != null) ? sp : UiTheme.current();
            this.ringColor = ringColor;
            this.coreColor = coreColor;
            this.activeMotion = activeMotion;

            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeCap(Paint.Cap.ROUND);
            petalPaint.setStyle(Paint.Style.FILL);
            corePaint.setStyle(Paint.Style.FILL);
        }

        private void startLoop() {
            if (!activeMotion || !skin.motionEnable || running) return;
            running = true;
            if (startMs < 0L) startMs = android.os.SystemClock.uptimeMillis();
            removeCallbacks(tick);
            post(tick);
        }

        private void stopLoop() {
            running = false;
            removeCallbacks(tick);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            startLoop();
        }

        @Override protected void onDetachedFromWindow() {
            stopLoop();
            super.onDetachedFromWindow();
        }

        @Override protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility == View.VISIBLE) startLoop();
            else stopLoop();
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float size = Math.min(w, h);
            if (size <= 8f) return;

            long now = android.os.SystemClock.uptimeMillis();
            if (startMs < 0L) startMs = now;
            double sec = (activeMotion && skin.motionEnable) ? ((now - startMs) / 1000.0) : 0.0;

            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float ringR = size * 0.355f;
            float petalDist = size * 0.285f;
            float petalSide = size * 0.232f;
            float petalCorner = petalSide * 0.24f;

            // 1) 清晰发光的虚线旋转外环（穿过四瓣肩部，间隙中清晰露出）
            float strokeW = Math.max(2f, size * 0.036f);
            ringPaint.setStrokeWidth(strokeW);
            ringPaint.setPathEffect(new android.graphics.DashPathEffect(
                    new float[]{ size * 0.070f, size * 0.056f }, 0f));

            float rotDeg = (float) ((sec * 25.0) % 360.0);
            canvas.save();
            canvas.rotate(rotDeg, cx, cy);
            // 外环柔光底衬
            ringPaint.setColor(SkinPack.withAlpha(ringColor, 75));
            ringPaint.setStrokeWidth(strokeW * 2.1f);
            canvas.drawCircle(cx, cy, ringR, ringPaint);
            // 外环高亮本体
            ringPaint.setColor(SkinPack.withAlpha(ringColor, activeMotion ? 235 : 175));
            ringPaint.setStrokeWidth(strokeW);
            canvas.drawCircle(cx, cy, ringR, ringPaint);
            canvas.restore();

            // 2) 四颗带饱满圆角与优雅间距的 45° 菱形花瓣（北/东/南/西）
            int[] cols = skin.roleColors();
            // 顺序对齐：北=冰青(roleColors[0])，东=玫粉(roleColors[1])，南=翡翠绿(roleColors[2])，西=金黄(roleColors[3])
            float[][] dirs = { { 0f, -1f }, { 1f, 0f }, { 0f, 1f }, { -1f, 0f } };
            for (int i = 0; i < 4; i++) {
                float px = cx + dirs[i][0] * petalDist;
                float py = cy + dirs[i][1] * petalDist;
                int col = cols[i % cols.length];

                // 柔和彩色外发光
                float gr = petalSide * 0.92f;
                glowPaint.setShader(new android.graphics.RadialGradient(
                        px, py, gr,
                        new int[]{ SkinPack.withAlpha(col, activeMotion ? 115 : 65), 0x00000000 },
                        new float[]{ 0.2f, 1f },
                        android.graphics.Shader.TileMode.CLAMP));
                canvas.drawCircle(px, py, gr, glowPaint);

                // 圆角菱形花瓣本体
                canvas.save();
                canvas.rotate(45f, px, py);
                petalRect.set(px - petalSide * 0.5f, py - petalSide * 0.5f,
                        px + petalSide * 0.5f, py + petalSide * 0.5f);
                petalPaint.setColor(SkinPack.withAlpha(col, activeMotion ? 250 : 195));
                canvas.drawRoundRect(petalRect, petalCorner, petalCorner, petalPaint);
                canvas.restore();
            }

            // 3) 饱满柔和的中心聚变圆核（微微呼吸脉冲）
            float pulse = activeMotion ? (float) (0.94 + 0.12 * (0.5 + 0.5 * Math.sin(sec * 2.8))) : 1f;
            float coreR = size * 0.116f * pulse;
            glowPaint.setShader(new android.graphics.RadialGradient(
                    cx, cy, coreR * 2.1f,
                    new int[]{ SkinPack.withAlpha(coreColor, 185), SkinPack.withAlpha(coreColor, 50), 0x00000000 },
                    new float[]{ 0f, 0.5f, 1f },
                    android.graphics.Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, coreR * 2.1f, glowPaint);

            corePaint.setColor(coreColor);
            canvas.drawCircle(cx, cy, coreR, corePaint);
            corePaint.setColor(SkinPack.withAlpha(0xFFFFFFFF, 215));
            canvas.drawCircle(cx, cy, coreR * 0.48f, corePaint);
        }
    }

    /**
     * 微像素 · 发光且微微流动的 8 格刻度液态能量管。
     * LinearGradient + Matrix 驱动流光波纹从左向右微微流动，表面叠加玻璃高光条与 8 格精密物理刻度线。
     */
    public static final class LiquidFlowGaugeView extends View {
        private final SkinPack skin;
        private final float progress; // 0f..1f
        private final int colorStart;
        private final int colorMid;
        private final int colorEnd;
        private final boolean flowing;

        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint liquidPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tickPaint = new Paint();
        private final RectF trackRect = new RectF();
        private final RectF fillRect = new RectF();
        private final android.graphics.Matrix shaderMatrix = new android.graphics.Matrix();
        private android.graphics.LinearGradient cachedGrad;
        private float cachedW = -1f;
        private long startMs = -1L;
        private boolean running = false;

        private final Runnable tick = new Runnable() {
            @Override public void run() {
                if (!running) return;
                invalidate();
                postDelayed(this, 33L);
            }
        };

        public LiquidFlowGaugeView(Context ctx, SkinPack sp, float progress,
                                   int colorStart, int colorMid, int colorEnd, boolean flowing) {
            super(ctx);
            this.skin = (sp != null) ? sp : UiTheme.current();
            this.progress = Math.max(0.06f, Math.min(1f, progress));
            this.colorStart = colorStart;
            this.colorMid = colorMid;
            this.colorEnd = colorEnd;
            this.flowing = flowing;

            trackPaint.setStyle(Paint.Style.FILL);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(Math.max(1f, UiTheme.dp(ctx, 1) * 0.85f));
            glossPaint.setStyle(Paint.Style.FILL);
            tickPaint.setAntiAlias(false);
            tickPaint.setStrokeWidth(Math.max(1.5f, UiTheme.dp(ctx, 1) * 1.15f));
        }

        private void startLoop() {
            if (!flowing || !skin.motionEnable || running) return;
            running = true;
            if (startMs < 0L) startMs = android.os.SystemClock.uptimeMillis();
            removeCallbacks(tick);
            post(tick);
        }

        private void stopLoop() {
            running = false;
            removeCallbacks(tick);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            startLoop();
        }

        @Override protected void onDetachedFromWindow() {
            stopLoop();
            super.onDetachedFromWindow();
        }

        @Override protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility == View.VISIBLE) startLoop();
            else stopLoop();
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 8f || h <= 4f) return;

            float padV = Math.max(2f, h * 0.20f);
            float tubeH = Math.max(4f, h - padV * 2f);
            float radius = tubeH * 0.5f;
            trackRect.set(1f, padV, w - 1f, padV + tubeH);

            // 1) 深邃玻璃凹槽底 + 细边框
            trackPaint.setColor(SkinPack.withAlpha(skin.inset(), 230));
            canvas.drawRoundRect(trackRect, radius, radius, trackPaint);
            borderPaint.setColor(SkinPack.withAlpha(skin.borderStrong(), 130));
            canvas.drawRoundRect(trackRect, radius, radius, borderPaint);

            float fillW = Math.max(tubeH, (trackRect.width() - 2f) * progress);
            fillRect.set(trackRect.left + 1f, trackRect.top + 1f,
                    Math.min(trackRect.right - 1f, trackRect.left + 1f + fillW), trackRect.bottom - 1f);
            float fr = fillRect.height() * 0.5f;

            // 2) 能量液柔和外发光漫反射
            glowPaint.setColor(SkinPack.withAlpha(colorMid, 62));
            canvas.drawRoundRect(fillRect.left, Math.max(0f, fillRect.top - padV * 0.85f),
                    fillRect.right, Math.min(h, fillRect.bottom + padV * 0.85f),
                    radius + padV, radius + padV, glowPaint);

            // 3) 微微流动的液态能量渐变
            float gradSpan = Math.max(w * 0.85f, 120f);
            if (cachedGrad == null || Math.abs(cachedW - gradSpan) > 1f) {
                cachedW = gradSpan;
                int highlight = SkinPack.blend(colorEnd, 0xFFFFFFFF, 0.55f);
                cachedGrad = new android.graphics.LinearGradient(
                        0f, 0f, gradSpan, 0f,
                        new int[]{ colorStart, colorMid, colorEnd, highlight, colorEnd, colorMid, colorStart },
                        new float[]{ 0f, 0.24f, 0.44f, 0.54f, 0.64f, 0.82f, 1f },
                        android.graphics.Shader.TileMode.REPEAT);
            }
            long now = android.os.SystemClock.uptimeMillis();
            if (startMs < 0L) startMs = now;
            float shift = (flowing && skin.motionEnable)
                    ? (float) (((now - startMs) * 0.055) % gradSpan)
                    : 0f;
            shaderMatrix.setTranslate(shift, 0f);
            cachedGrad.setLocalMatrix(shaderMatrix);
            liquidPaint.setShader(cachedGrad);
            canvas.drawRoundRect(fillRect, fr, fr, liquidPaint);

            // 4) 液面顶部玻璃反光条
            glossPaint.setColor(0x66FFFFFF);
            canvas.drawRoundRect(fillRect.left + fr * 0.4f, fillRect.top + 1f,
                    fillRect.right - fr * 0.4f, fillRect.top + Math.max(1.5f, fillRect.height() * 0.32f),
                    fr, fr, glossPaint);

            // 5) 未满格时前沿亮白聚变微核
            if (progress < 0.98f) {
                float tipX = fillRect.right - fr * 0.55f;
                float tipY = fillRect.centerY();
                glowPaint.setShader(new android.graphics.RadialGradient(
                        tipX, tipY, fr * 1.9f,
                        new int[]{ 0xEEFFFFFF, SkinPack.withAlpha(colorEnd, 140), 0x00000000 },
                        new float[]{ 0f, 0.45f, 1f },
                        android.graphics.Shader.TileMode.CLAMP));
                canvas.drawCircle(tipX, tipY, fr * 1.9f, glowPaint);
                glowPaint.setShader(null);
            }

            // 6) 叠加 8 格精密物理充能刻度切线
            tickPaint.setColor(SkinPack.withAlpha(skin.page, 165));
            float step = trackRect.width() / 8f;
            for (int i = 1; i < 8; i++) {
                float tx = trackRect.left + step * i;
                canvas.drawLine(tx, trackRect.top + 1f, tx, trackRect.bottom - 1f, tickPaint);
            }
        }
    }

    // ==================== 直连状态台 · 微像素四色渐衰数据流 & 频谱仪 ====================

    /** 从当前皮肤派生蓝 / 青 / 绿 / 桃四色赛博数据流调色板（避免单色视觉疲劳）。 */
    public static int[] directStreamPalette(SkinPack sp) {
        SkinPack s = (sp != null) ? sp : UiTheme.current();
        int blue  = SkinPack.blend(s.info, 0xFF3B82F6, 0.55f);
        int cyan  = s.accentAlt;
        int green = s.ok;
        int peach = s.accentPink;
        return new int[]{ blue, cyan, green, peach };
    }

    /**
     * 单行直连通道背景数据流视图（30fps 零 GC 自绘，离屏自动停表）：
     * - 常态（intensity ≈ 0.22）：稀疏微弱的水平电路光丝 + 偶发垂直细雨 + 发光像素节点，不抢正文；
     * - 放流（setStreaming(true, peak)）：瞬间拉升至高密度高速蓝/青/绿/桃四色数据洪流；
     * - 测完（setStreaming(false, 0)）：指数平滑慢衰（τ ≈ 1.35s，约 2.8s 优雅退潮回常态细流，绝不骤停）。
     */
    public static final class DirectRowStreamView extends View {
        public static final float IDLE_INTENSITY = 0.22f;
        private static final int H_COUNT = 26;
        private static final int V_COUNT = 12;

        private final float d;
        private final SkinPack skin;
        private final int[] palette;
        private final int rowAccent;
        private final int seed;

        private final float[] hPos = new float[H_COUNT];
        private final float[] hY = new float[H_COUNT];
        private final float[] hSpeed = new float[H_COUNT];
        private final float[] hLen = new float[H_COUNT];
        private final float[] hThresh = new float[H_COUNT];
        private final int[] hColorIdx = new int[H_COUNT];

        private final float[] vX = new float[V_COUNT];
        private final float[] vPos = new float[V_COUNT];
        private final float[] vSpeed = new float[V_COUNT];
        private final float[] vLen = new float[V_COUNT];
        private final float[] vThresh = new float[V_COUNT];
        private final int[] vColorIdx = new int[V_COUNT];

        private final Paint bgPaint = new Paint();
        private final Paint borderPaint = new Paint();
        private final Paint linePaint = new Paint();
        private final Paint pxPaint = new Paint();

        private float intensity = IDLE_INTENSITY;
        private float targetIntensity = IDLE_INTENSITY;
        private boolean locked;
        private long lastMs = -1L;
        private boolean running;

        private final Runnable tick = new Runnable() {
            @Override public void run() {
                if (!running) return;
                stepPhysics();
                invalidate();
                postDelayed(this, 33L);
            }
        };

        public DirectRowStreamView(Context ctx, SkinPack sp, int rowAccent, int seed) {
            super(ctx);
            this.d = ctx.getResources().getDisplayMetrics().density;
            this.skin = (sp != null) ? sp : UiTheme.current();
            this.palette = directStreamPalette(this.skin);
            this.rowAccent = rowAccent;
            this.seed = seed;

            bgPaint.setStyle(Paint.Style.FILL);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(Math.max(1.2f, 1.35f * d));
            linePaint.setStyle(Paint.Style.STROKE);
            linePaint.setStrokeWidth(Math.max(1f, 1.0f * d));
            pxPaint.setStyle(Paint.Style.FILL);

            int rng = seed * 7919 + 1337;
            for (int i = 0; i < H_COUNT; i++) {
                rng = nextRng(rng);
                hPos[i] = (rng & 0xFFFF) / 65535f;
                rng = nextRng(rng);
                hY[i] = 0.14f + 0.74f * ((rng & 0xFFFF) / 65535f);
                rng = nextRng(rng);
                hSpeed[i] = 0.08f + 0.24f * ((rng & 0xFFFF) / 65535f);
                rng = nextRng(rng);
                hLen[i] = 0.05f + 0.14f * ((rng & 0xFFFF) / 65535f);
                // 前 5 条常态常亮，其余随强度 0.25..0.95 逐级唤醒与退潮
                hThresh[i] = (i < 5) ? 0f : (0.24f + ((i - 5) / (float) (H_COUNT - 5)) * 0.72f);
                hColorIdx[i] = (i + Math.abs(seed)) & 3;
            }
            for (int i = 0; i < V_COUNT; i++) {
                rng = nextRng(rng);
                vX[i] = 0.10f + 0.80f * ((rng & 0xFFFF) / 65535f);
                rng = nextRng(rng);
                vPos[i] = (rng & 0xFFFF) / 65535f;
                rng = nextRng(rng);
                vSpeed[i] = 0.16f + 0.34f * ((rng & 0xFFFF) / 65535f);
                rng = nextRng(rng);
                vLen[i] = 0.18f + 0.36f * ((rng & 0xFFFF) / 65535f);
                vThresh[i] = (i < 3) ? 0f : (0.28f + ((i - 3) / (float) (V_COUNT - 3)) * 0.68f);
                vColorIdx[i] = (i + Math.abs(seed) + 1) & 3;
            }
            setWillNotDraw(false);
        }

        private static int nextRng(int x) {
            return (x * 1103515245 + 12345) & 0x7fffffff;
        }

        public void setStreaming(boolean active, float peak) {
            targetIntensity = active ? Math.max(IDLE_INTENSITY, peak) : IDLE_INTENSITY;
            if (active && intensity < targetIntensity * 0.55f) {
                intensity = Math.max(intensity, Math.min(targetIntensity, 0.55f));
            }
            invalidate();
        }

        public void pulseOnce(float peak) {
            intensity = Math.max(intensity, peak);
            targetIntensity = IDLE_INTENSITY;
            invalidate();
        }

        public void setLocked(boolean locked) {
            this.locked = locked;
            invalidate();
        }

        public float getIntensity() {
            return intensity;
        }

        private void stepPhysics() {
            long now = android.os.SystemClock.uptimeMillis();
            if (lastMs < 0L) { lastMs = now; return; }
            float dt = Math.max(0.01f, Math.min(0.08f, (now - lastMs) / 1000f));
            lastMs = now;

            if (!skin.motionEnable) {
                intensity = targetIntensity;
                return;
            }
            if (targetIntensity > intensity) {
                intensity += (targetIntensity - intensity) * Math.min(1f, dt * 8.5f);
            } else if (intensity > targetIntensity) {
                // 指数温柔衰减：测完后约 2.8 秒才平滑回落回常态细流
                intensity = targetIntensity + (intensity - targetIntensity) * (float) Math.exp(-dt / 1.35f);
                if (intensity - targetIntensity < 0.004f) intensity = targetIntensity;
            }

            float speedScale = locked ? 0.25f : (0.75f + intensity * 2.85f);
            for (int i = 0; i < H_COUNT; i++) {
                hPos[i] += hSpeed[i] * speedScale * dt;
                if (hPos[i] > 1.25f) hPos[i] -= 1.45f;
            }
            for (int i = 0; i < V_COUNT; i++) {
                vPos[i] += vSpeed[i] * (0.65f + intensity * 1.9f) * dt;
                if (vPos[i] > 1.35f) vPos[i] -= 1.65f;
            }
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (skin.motionEnable && !running) {
                running = true;
                lastMs = -1L;
                post(tick);
            }
        }

        @Override protected void onDetachedFromWindow() {
            running = false;
            removeCallbacks(tick);
            super.onDetachedFromWindow();
        }

        @Override protected void onVisibilityChanged(View changedView, int visibility) {
            super.onVisibilityChanged(changedView, visibility);
            if (visibility == VISIBLE && isAttachedToWindow() && skin.motionEnable) {
                if (!running) { running = true; lastMs = -1L; post(tick); }
            } else {
                running = false;
                removeCallbacks(tick);
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 4 || h <= 4) return;
            float u = Math.max(1.5f, 1.8f * d);
            float surge = Math.max(0f, Math.min(1f, (intensity - IDLE_INTENSITY) / 0.85f));

            // 1) 终端深暗底板（放流时透出淡淡四色混光）
            int baseBg = SkinPack.blend(skin.page, skin.ok, 0.055f);
            if (surge > 0.01f) {
                baseBg = SkinPack.blend(baseBg, rowAccent, surge * 0.14f);
            }
            bgPaint.setColor(SkinPack.withAlpha(baseBg, 226));
            canvas.drawRect(0, 0, w, h, bgPaint);

            // 2) 底部细电路走线 + 像素节点小光点（还原参考图里的微电路线条）
            float railY = h - 5.5f * d;
            int railColor = SkinPack.blend(skin.border, rowAccent, 0.35f + surge * 0.45f);
            linePaint.setColor(SkinPack.withAlpha(railColor, Math.round(70 + surge * 90)));
            canvas.drawLine(14f * d, railY, w - 14f * d, railY, linePaint);

            int nodeCol = palette[(Math.abs(seed) + 1) & 3];
            float n1x = w * (0.28f + (Math.abs(seed) % 3) * 0.08f);
            float n2x = w * (0.62f + (Math.abs(seed) % 2) * 0.09f);
            pxPaint.setColor(SkinPack.withAlpha(nodeCol, Math.round(115 + surge * 115)));
            canvas.drawRect(n1x - u * 0.8f, railY - u * 0.8f, n1x + u * 0.8f, railY + u * 0.8f, pxPaint);
            pxPaint.setColor(SkinPack.withAlpha(0xFFFFFFFF, Math.round(95 + surge * 135)));
            canvas.drawRect(n2x - u * 0.7f, railY - u * 0.7f, n2x + u * 0.7f, railY + u * 0.7f, pxPaint);

            // 3) 垂直微像素细雨（蓝/青/绿/桃交错）
            for (int i = 0; i < V_COUNT; i++) {
                float vis = Math.min(1f, (intensity - vThresh[i]) / 0.24f);
                if (vis <= 0f) continue;
                int col = palette[vColorIdx[i]];
                float x = Math.round((vX[i] * w) / u) * u;
                float headY = vPos[i] * h;
                float lenPx = vLen[i] * h * (0.65f + 0.55f * surge);
                int aTail = Math.round(vis * (24f + 56f * surge));
                pxPaint.setColor(SkinPack.withAlpha(col, aTail));
                canvas.drawRect(x, headY - lenPx, x + u * 0.85f, headY, pxPaint);
                pxPaint.setColor(SkinPack.withAlpha(col, Math.min(220, aTail * 2 + 28)));
                canvas.drawRect(x, headY - u, x + u * 0.95f, headY, pxPaint);
            }

            // 4) 水平微像素高速数据流（蓝/青/绿/桃四色，带分段拖尾 + 明亮像素车头）
            for (int i = 0; i < H_COUNT; i++) {
                float vis = Math.min(1f, (intensity - hThresh[i]) / 0.22f);
                if (vis <= 0f) continue;
                int col = palette[hColorIdx[i]];
                float y = Math.round((hY[i] * h) / u) * u;
                float headX = hPos[i] * w;
                float segLen = hLen[i] * w * (0.6f + 0.85f * surge);
                float thick = (i % 3 == 0 && surge > 0.2f) ? (u * 1.15f) : (u * 0.75f);

                int aFar  = Math.round(vis * (26f + 62f * surge));
                int aMid  = Math.round(vis * (48f + 98f * surge));
                int aHead = Math.round(vis * (88f + 135f * surge));

                // 远尾段
                pxPaint.setColor(SkinPack.withAlpha(col, aFar));
                canvas.drawRect(headX - segLen, y, headX - segLen * 0.45f, y + thick, pxPaint);
                // 中段（微像素虚线感：留 1 个像素缝隙）
                pxPaint.setColor(SkinPack.withAlpha(col, aMid));
                canvas.drawRect(headX - segLen * 0.40f, y, headX - u * 1.5f, y + thick, pxPaint);
                // 车头微像素亮核
                int headCol = SkinPack.blend(col, 0xFFFFFFFF, 0.35f + 0.30f * surge);
                pxPaint.setColor(SkinPack.withAlpha(headCol, Math.min(245, aHead)));
                canvas.drawRect(headX - u * 1.3f, y - 0.3f * d, headX + u * 0.6f, y + thick + 0.3f * d, pxPaint);
            }

            // 5) 锐利微像素边框（放流时边沿微微提亮）
            int bCol = locked ? skin.border : SkinPack.blend(
                    SkinPack.blend(skin.border, skin.ok, 0.36f),
                    rowAccent, 0.22f + surge * 0.65f);
            borderPaint.setColor(bCol);
            float half = borderPaint.getStrokeWidth() * 0.5f;
            canvas.drawRect(half, half, w - half, h - half, borderPaint);
        }
    }

    /**
     * 直连状态台大底板背景（极淡微像素网格 + 垂直四色细雨丝，与 6 行流量联动渐衰）。
     */
    public static final class DirectPanelBackdropView extends View {
        private static final int COLS = 22;
        private final float d;
        private final SkinPack skin;
        private final int[] palette;
        private final float[] colPos = new float[COLS];
        private final float[] colSpeed = new float[COLS];
        private final float[] colLen = new float[COLS];
        private final int[] colHue = new int[COLS];
        private final Paint gridPaint = new Paint();
        private final Paint rainPaint = new Paint();

        private float intensity = 0.22f;
        private float targetIntensity = 0.22f;
        private long lastMs = -1L;
        private boolean running;

        private final Runnable tick = new Runnable() {
            @Override public void run() {
                if (!running) return;
                long now = android.os.SystemClock.uptimeMillis();
                if (lastMs > 0L) {
                    float dt = Math.max(0.01f, Math.min(0.08f, (now - lastMs) / 1000f));
                    if (targetIntensity > intensity) {
                        intensity += (targetIntensity - intensity) * Math.min(1f, dt * 7f);
                    } else if (intensity > targetIntensity) {
                        intensity = targetIntensity + (intensity - targetIntensity) * (float) Math.exp(-dt / 1.45f);
                    }
                    float spScale = 0.55f + intensity * 1.9f;
                    for (int i = 0; i < COLS; i++) {
                        colPos[i] += colSpeed[i] * spScale * dt;
                        if (colPos[i] > 1.3f) colPos[i] -= 1.5f;
                    }
                }
                lastMs = now;
                invalidate();
                postDelayed(this, 42L);
            }
        };

        public DirectPanelBackdropView(Context ctx, SkinPack sp) {
            super(ctx);
            this.d = ctx.getResources().getDisplayMetrics().density;
            this.skin = (sp != null) ? sp : UiTheme.current();
            this.palette = directStreamPalette(this.skin);
            gridPaint.setColor(SkinPack.withAlpha(this.skin.ok, 16));
            gridPaint.setStrokeWidth(Math.max(1f, 0.8f * d));
            rainPaint.setStyle(Paint.Style.FILL);
            int rng = 4008;
            for (int i = 0; i < COLS; i++) {
                rng = (rng * 1103515245 + 12345) & 0x7fffffff;
                colPos[i] = (rng & 0xFFFF) / 65535f;
                rng = (rng * 1103515245 + 12345) & 0x7fffffff;
                colSpeed[i] = 0.06f + 0.14f * ((rng & 0xFFFF) / 65535f);
                rng = (rng * 1103515245 + 12345) & 0x7fffffff;
                colLen[i] = 0.10f + 0.18f * ((rng & 0xFFFF) / 65535f);
                colHue[i] = i & 3;
            }
            setWillNotDraw(false);
        }

        public void setFlowLevel(float target) {
            targetIntensity = Math.max(0.22f, target);
            invalidate();
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (skin.motionEnable && !running) { running = true; lastMs = -1L; post(tick); }
        }

        @Override protected void onDetachedFromWindow() {
            running = false; removeCallbacks(tick); super.onDetachedFromWindow();
        }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float step = 18f * d;
            for (float x = step; x < w; x += step) canvas.drawLine(x, 0, x, h, gridPaint);
            for (float y = step; y < h; y += step) canvas.drawLine(0, y, w, y, gridPaint);

            float surge = Math.max(0f, Math.min(1f, (intensity - 0.22f) / 0.85f));
            float u = Math.max(1.5f, 1.8f * d);
            for (int i = 0; i < COLS; i++) {
                float x = ((i + 0.5f) / COLS) * w;
                float yHead = colPos[i] * h;
                float l = colLen[i] * h * (0.7f + 0.6f * surge);
                int c = palette[colHue[i]];
                rainPaint.setColor(SkinPack.withAlpha(c, Math.round(16 + 44 * surge)));
                canvas.drawRect(x, yHead - l, x + u * 0.8f, yHead, rainPaint);
                rainPaint.setColor(SkinPack.withAlpha(c, Math.round(38 + 86 * surge)));
                canvas.drawRect(x, yHead - u, x + u, yHead, rainPaint);
            }
        }
    }

    /**
     * 底部右侧微像素四色频谱均衡器 + 圆形小锁徽章（还原参考图右下角点睛装饰）。
     */
    public static final class DirectFooterMeterView extends View {
        private static final int BARS = 12;
        private static final int MAX_CELLS = 7;
        private final float d;
        private final SkinPack skin;
        private final int[] palette;
        private final Paint paint = new Paint();
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private float energy = 0.22f;
        private float targetEnergy = 0.22f;
        private boolean locked;
        private long startMs = -1L;
        private long lastMs = -1L;
        private boolean running;

        private final Runnable tick = new Runnable() {
            @Override public void run() {
                if (!running) return;
                long now = android.os.SystemClock.uptimeMillis();
                if (lastMs > 0L) {
                    float dt = Math.max(0.01f, Math.min(0.08f, (now - lastMs) / 1000f));
                    if (targetEnergy > energy) {
                        energy += (targetEnergy - energy) * Math.min(1f, dt * 8f);
                    } else if (energy > targetEnergy) {
                        energy = targetEnergy + (energy - targetEnergy) * (float) Math.exp(-dt / 1.35f);
                    }
                }
                lastMs = now;
                invalidate();
                postDelayed(this, 45L);
            }
        };

        public DirectFooterMeterView(Context ctx, SkinPack sp) {
            super(ctx);
            this.d = ctx.getResources().getDisplayMetrics().density;
            this.skin = (sp != null) ? sp : UiTheme.current();
            this.palette = directStreamPalette(this.skin);
            paint.setStyle(Paint.Style.FILL);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(Math.max(1.3f, 1.5f * d));
            setWillNotDraw(false);
        }

        public void setEnergyTarget(float target) {
            targetEnergy = Math.max(0.22f, target);
            invalidate();
        }

        public void setLocked(boolean locked) {
            this.locked = locked;
            invalidate();
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            setMeasuredDimension(Math.round(108f * d), Math.round(30f * d));
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (skin.motionEnable && !running) { running = true; startMs = -1L; lastMs = -1L; post(tick); }
        }

        @Override protected void onDetachedFromWindow() {
            running = false; removeCallbacks(tick); super.onDetachedFromWindow();
        }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            long now = android.os.SystemClock.uptimeMillis();
            if (startMs < 0L) startMs = now;
            float t = (now - startMs) / 1000f;
            float surge = Math.max(0f, Math.min(1f, (energy - 0.22f) / 0.85f));

            // 1) 左侧 12 根微像素彩色频谱柱（绿 → 桃 → 青 → 蓝）
            float cellW = 4.2f * d;
            float gapX = 1.6f * d;
            float cellH = 2.4f * d;
            float gapY = 1.2f * d;
            float baseBottom = h - 3f * d;
            int[] barColors = {
                    palette[2], palette[2], palette[2],
                    palette[3], palette[3], palette[3],
                    palette[1], palette[1], palette[1],
                    palette[0], palette[0], palette[0]
            };

            for (int b = 0; b < BARS; b++) {
                float x = 2f * d + b * (cellW + gapX);
                float wave = 0.5f + 0.5f * (float) Math.sin(t * (2.6f + surge * 5.2f) + b * 0.65f);
                float shape = (b < 3) ? 0.55f : (b < 8 ? 0.85f : 1.0f);
                float level = (0.18f + 0.22f * wave) * shape + surge * (0.45f + 0.55f * wave);
                int lit = Math.max(1, Math.min(MAX_CELLS, Math.round(level * MAX_CELLS)));
                int col = locked ? skin.textMuted : barColors[b];
                for (int c = 0; c < MAX_CELLS; c++) {
                    float y1 = baseBottom - c * (cellH + gapY);
                    float y0 = y1 - cellH;
                    if (c < lit) {
                        paint.setColor(SkinPack.withAlpha(col, c == lit - 1 ? 235 : 175));
                    } else {
                        paint.setColor(SkinPack.withAlpha(skin.border, 55));
                    }
                    canvas.drawRect(x, y0, x + cellW, y1, paint);
                }
            }

            // 2) 右侧圆形微像素小锁徽章
            float cx = w - 13f * d;
            float cy = h * 0.5f;
            float r = 10.5f * d;
            int lockCol = locked ? skin.warn : SkinPack.blend(palette[2], palette[1], 0.5f);
            paint.setColor(SkinPack.withAlpha(lockCol, locked ? 52 : 28));
            canvas.drawCircle(cx, cy, r, paint);
            ringPaint.setColor(SkinPack.withAlpha(lockCol, locked ? 235 : 165));
            canvas.drawCircle(cx, cy, r, ringPaint);

            // 锁身 + 锁梁（纯像素块）
            float u = Math.max(1.5f, 1.6f * d);
            paint.setColor(locked ? skin.warn : skin.text);
            canvas.drawRect(cx - 3f * u, cy - 0.5f * u, cx + 3f * u, cy + 3.5f * u, paint);
            // 锁梁（解锁态右半微抬，锁定态闭合）
            canvas.drawRect(cx - 2f * u, cy - 3.2f * u, cx - 1f * u, cy - 0.5f * u, paint);
            canvas.drawRect(cx - 2f * u, cy - 3.5f * u, cx + 2f * u, cy - 2.4f * u, paint);
            if (locked) {
                canvas.drawRect(cx + 1f * u, cy - 3.2f * u, cx + 2f * u, cy - 0.5f * u, paint);
            } else {
                canvas.drawRect(cx + 1f * u, cy - 3.2f * u, cx + 2f * u, cy - 1.6f * u, paint);
            }
            // 锁孔小暗点
            paint.setColor(skin.page);
            canvas.drawRect(cx - 0.6f * u, cy + 0.8f * u, cx + 0.6f * u, cy + 2.2f * u, paint);
        }
    }

    /** 终端顶部 banner 右侧小彩灯条（蓝/青/绿/桃微像素状态指示灯）。 */
    public static final class DirectBannerDecorView extends View {
        private final float d;
        private final int[] palette;
        private final Paint paint = new Paint();

        public DirectBannerDecorView(Context ctx, SkinPack sp) {
            super(ctx);
            this.d = ctx.getResources().getDisplayMetrics().density;
            this.palette = directStreamPalette(sp);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            setMeasuredDimension(Math.round(58f * d), Math.round(14f * d));
        }

        @Override protected void onDraw(Canvas canvas) {
            float u = 2.6f * d;
            float x = 0f;
            int[] segs = { 2, 1, 0, 3, 2, 1, 3, 0 };
            for (int i = 0; i < segs.length; i++) {
                float w = (i % 3 == 0 ? 2.4f : 1.5f) * u;
                paint.setColor(SkinPack.withAlpha(palette[segs[i]], i % 2 == 0 ? 210 : 145));
                canvas.drawRect(x, 4f * d, x + w, 4f * d + 3.2f * d, paint);
                x += w + 1.8f * d;
            }
        }
    }

    // ==================== DLC #1 增强：圆桌席位 AI 专属高透微像素大背景图腾 ====================

    /**
     * 6 家 AI 专属席位卡片背景板（高通透微像素巨幅图腾 + 柔和主题光晕 + 氛围微粒）：
     * - deepseek : 跃海发光大蓝鲸（微像素剪影 + 亮腹纹 + 深海气泡）
     * - glm      : 智谱多面发光晶体棱镜 + 折射星芒
     * - kimi     : 月之暗面弯月 + 斜向行星微像素光环 + 星尘
     * - doubao   : 元气耳机声浪波纹 + 赛博星光
     * - yuanbao  : 翡翠能量元宝 + 像素祥云微粒
     * - qwen     : 通义三叶螺旋风车 + 光尘星点
     * 未选 AI 时优雅回退干净的默认像素卡底板；思考中（highlighted）微微提亮图腾亮度。
     */
    public static Drawable seatCardBackground(Context ctx, SkinPack sp, int seatColor,
                                              String providerKey, boolean highlighted) {
        SkinPack p = (sp != null) ? sp : UiTheme.current();
        if (!p.isPixelMode()) {
            return UiDrawables.pill(ctx, p, p.surface, UiDrawables.withAlpha(seatColor, highlighted ? 235 : 175));
        }
        return new SeatCardTotemDrawable(ctx, p, seatColor, providerKey, highlighted);
    }

    private static final String[] TOTEM_DEEPSEEK_WHALE = {
            "........................................",
            ".............................OO.........",
            "............................OOOO........",
            "...........................OOOOOO.......",
            "............OOOOOOOOO.....OOOOO.........",
            ".........OOOOOOOOOOOOOO..OOOOO..........",
            ".......OOOOOOOOOOOOOOOOOOOOOO...........",
            ".....OOOOOOOOO##OOOOOOOOOOOO............",
            "....OOOOOOOOO####OOOOOOOOOO.............",
            "...OOOOOOOOOOOOOOOOOOOOOOO..............",
            "..OOOOO*OOOOOOOOOOOOOOOOO...............",
            "..OOOOOOOOOOOOOOOOOOOOOO................",
            "..OOOOOO++++++OOOOOOOOO.................",
            "...OOOO++++++++++OOOOOO.................",
            "....OOO++++++++++++OOO....OOOO..........",
            "......O++++++++++++OO...OOOOOO..........",
            "........+++++++++++.....OOOO............",
            "..........+++++++........OO.............",
            "........................................"
    };

    private static final String[] TOTEM_GLM_PRISM = {
            "........................",
            "...........OO...........",
            "..........OOOO..........",
            ".........OO##OO.........",
            "........OO####OO........",
            ".......OO##**##OO.......",
            "......OO###**###OO......",
            ".....OO####++####OO.....",
            "....OO####++++####OO....",
            "....OO###++++++###OO....",
            ".....OO##++++++##OO.....",
            "......OO#++++++#OO......",
            ".......OO++++++OO.......",
            "........OO++++OO........",
            ".........OO++OO.........",
            "..........OOOO..........",
            "...........OO...........",
            "........................"
    };

    private static final String[] TOTEM_KIMI_MOON = {
            "............................",
            "...........OOOOOO...........",
            "........OOOOOOOOOOO.........",
            "......OOOOOOOO#OOOOO........",
            ".....OOOOOOO....OOOO........",
            "....OOOOOO.................. ",
            "....OOOOO............**.....",
            "...OOOOOO..........*****....",
            "...OOOOOO....++++....**.....",
            "...OOOOOO..++++++++.........",
            "....OOOOO++++++++++++.......",
            "....OOOOOO..++++++++++......",
            ".....OOOOOOO..OOOO+++++.....",
            "......OOOOOOOOOOOOO+++......",
            "........OOOOOOOOOOO.........",
            "...........OOOOOO...........",
            "............................"
    };

    private static final String[] TOTEM_DOUBAO_WAVE = {
            "............................",
            ".........OOOOOOOOOO.........",
            ".......OOOOOOOOOOOOOO.......",
            "......OOO..........OOO......",
            ".....OO..............OO.....",
            "....OO....##....##....OO....",
            "...OOO...####..####...OOO...",
            "...OOO....##....##....OOO...",
            "..OOOO................OOOO..",
            "..OOOO..++..++++..++..OOOO..",
            "..OOOO..++..++++..++..OOOO..",
            "..OOOO....++....++....OOOO..",
            "...OO..................OO...",
            ".......**........**.........",
            "......****......****........",
            ".......**........**.........",
            "............................"
    };

    private static final String[] TOTEM_YUANBAO = {
            "............................",
            "...........OOOOOO...........",
            ".........OO######OO.........",
            "........O###****###O........",
            ".......O###******###O.......",
            "......OO############OO......",
            "..OOOOOO############OOOOOO..",
            ".OOOOOOOO##########OOOOOOOO.",
            ".OOOOOOOOO++++++++OOOOOOOOO.",
            "..OOOOOOOO++++++++OOOOOOOO..",
            "...OOOOOOO++++++++OOOOOOO...",
            ".....OOOOOOOOOOOOOOOOOO.....",
            ".......OOOOOOOOOOOOOO.......",
            ".........++++++++++.........",
            "............................"
    };

    private static final String[] TOTEM_QWEN_STAR = {
            "........................",
            "..........OOOO..........",
            ".........OOOOOO.........",
            ".........OO##OO.........",
            "..........O##O..........",
            "..........O##O..........",
            "...OOOO....**....OOOO...",
            "..OOOOOO..****..OOOOOO..",
            "..OO##OO..****..OO##OO..",
            "...OOOO....**....OOOO...",
            "..........O++O..........",
            "..........O++O..........",
            ".........OO++OO.........",
            ".........OOOOOO.........",
            "..........OOOO..........",
            "........................"
    };

    public static final class SeatCardTotemDrawable extends Drawable {
        private final float d;
        private final SkinPack skin;
        private final int seatColor;
        private final String providerKey;
        private final boolean highlighted;
        private final android.graphics.Bitmap hiResBg;
        private final Paint paint = new Paint();
        private final Paint bmpPaint = new Paint();
        private final Paint strokePaint = new Paint();
        private final Rect dstRect = new Rect();

        public SeatCardTotemDrawable(Context ctx, SkinPack sp, int seatColor,
                                     String providerKey, boolean highlighted) {
            this.d = ctx.getResources().getDisplayMetrics().density;
            this.skin = (sp != null) ? sp : UiTheme.current();
            this.seatColor = seatColor;
            this.providerKey = providerKey == null ? "" : providerKey;
            this.highlighted = highlighted;
            this.hiResBg = UiDrawables.seatBgBitmap(ctx, this.providerKey, this.skin);
            paint.setStyle(Paint.Style.FILL);
            bmpPaint.setFilterBitmap(false);
            bmpPaint.setAntiAlias(false);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(Math.max(1.5f, (highlighted ? 2.2f : 1.5f) * d));
        }

        private int totemPrimaryColor() {
            if (Providers.DEEPSEEK.equals(providerKey)) return SkinPack.blend(skin.info, 0xFF2B8CFF, 0.55f);
            if (Providers.GLM.equals(providerKey))      return skin.accent;
            if (Providers.KIMI.equals(providerKey))     return skin.accentAlt;
            if (Providers.DOUBAO.equals(providerKey))   return skin.accentPink;
            if (Providers.YUANBAO.equals(providerKey))  return skin.ok;
            if (Providers.QWEN.equals(providerKey))     return skin.warn;
            return seatColor;
        }

        private int totemSecondaryColor() {
            if (Providers.DEEPSEEK.equals(providerKey)) return skin.accentAlt;
            if (Providers.GLM.equals(providerKey))      return skin.info;
            if (Providers.KIMI.equals(providerKey))     return skin.accent;
            if (Providers.DOUBAO.equals(providerKey))   return skin.accentAlt;
            if (Providers.YUANBAO.equals(providerKey))  return skin.accentAlt;
            if (Providers.QWEN.equals(providerKey))     return skin.info;
            return skin.accentAlt;
        }

        private String[] totemGrid() {
            if (Providers.DEEPSEEK.equals(providerKey)) return TOTEM_DEEPSEEK_WHALE;
            if (Providers.GLM.equals(providerKey))      return TOTEM_GLM_PRISM;
            if (Providers.KIMI.equals(providerKey))     return TOTEM_KIMI_MOON;
            if (Providers.DOUBAO.equals(providerKey))   return TOTEM_DOUBAO_WAVE;
            if (Providers.YUANBAO.equals(providerKey))  return TOTEM_YUANBAO;
            if (Providers.QWEN.equals(providerKey))     return TOTEM_QWEN_STAR;
            return null;
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width(), h = b.height();
            if (w <= 8 || h <= 8) return;

            int primary = totemPrimaryColor();
            int secondary = totemSecondaryColor();

            // 1) 卡片深暗底色 + 微弱 AI 主题径向氛围光（饱满不抢前景）
            paint.setShader(null);
            paint.setColor(skin.surface);
            canvas.drawRect(b, paint);

            if (!providerKey.isEmpty()) {
                float gx = b.left + w * 0.55f;
                float gy = b.top + h * 0.62f;
                float gr = Math.max(w, h) * 0.72f;
                int aCore = highlighted ? 58 : 38;
                paint.setShader(new android.graphics.RadialGradient(
                        gx, gy, gr,
                        new int[]{ SkinPack.withAlpha(primary, aCore),
                                SkinPack.withAlpha(secondary, aCore / 2), 0x00000000 },
                        new float[]{ 0f, 0.52f, 1f },
                        android.graphics.Shader.TileMode.CLAMP));
                canvas.drawRect(b, paint);
                paint.setShader(null);
            }

            // 2) 极淡微像素网格底纹（增强卡片机械/赛博质感）
            float gridStep = 14f * d;
            paint.setColor(SkinPack.withAlpha(primary, highlighted ? 18 : 11));
            for (float x = b.left + gridStep; x < b.right; x += gridStep) {
                canvas.drawRect(x, b.top + 2f * d, x + 1f, b.bottom - 2f * d, paint);
            }
            for (float y = b.top + gridStep; y < b.bottom; y += gridStep) {
                canvas.drawRect(b.left + 2f * d, y, b.right - 2f * d, y + 1f, paint);
            }

            // 3) 高透巨幅微像素 AI 图腾水印：优先绘制高分 PNG（seat_bg_<provider>.png），无图时回退内置微像素阵
            if (hiResBg != null && !hiResBg.isRecycled()) {
                float bw = hiResBg.getWidth();
                float bh = hiResBg.getHeight();
                // 按不同机器屏幕/卡片实际宽高做 1:1 自适应：避开顶部标题与下拉框区（上方 ~30%），在下半视觉区完整排布
                float areaTop = b.top + h * 0.28f;
                float areaH = Math.max(1f, b.bottom - areaTop - 3f * d);
                float areaW = Math.max(1f, w - 4f * d);
                float scale;
                if (Providers.DEEPSEEK.equals(providerKey)) {
                    // 深海大蓝鲸：保持 1.66x 霸气铺满并严格裁切在卡片内
                    scale = Math.min(areaW / bw, areaH / bh) * 1.66f;
                } else {
                    // 其余高分梗图背景（GLM/Kimi/豆包/千问）：严格 fitCenter 1:1 适配当前屏幕卡片比例，
                    // 无论窄屏手机还是宽屏平板，左右两侧彩蛋（金蛋/.git/200W/宫灯/奶茶/声浪）100% 完整落框零裁切！
                    scale = Math.min((areaW * 0.96f) / bw, (areaH * 0.94f) / bh);
                }
                int dw = Math.max(1, Math.round(bw * scale));
                int dh = Math.max(1, Math.round(bh * scale));
                int dl = b.left + (w - dw) / 2;
                int dt = Math.round(areaTop + (areaH - dh) * 0.54f);
                dstRect.set(dl, dt, dl + dw, dt + dh);
                bmpPaint.setAlpha(highlighted ? 142 : 98);
                canvas.save();
                canvas.clipRect(b);
                canvas.drawBitmap(hiResBg, null, dstRect, bmpPaint);
                canvas.restore();
            } else {
            String[] grid = totemGrid();
            if (grid != null && grid.length > 0) {
                int rows = grid.length;
                int cols = 0;
                for (String r : grid) cols = Math.max(cols, r.trim().length());
                if (cols > 0) {
                    float availW = w * 0.88f;
                    float availH = h * 0.58f;
                    float cell = Math.max(2f * d, Math.min(availW / cols, availH / rows));
                    float totW = cols * cell;
                    float totH = rows * cell;
                    float ox = b.left + (w - totW) * 0.5f;
                    float oy = b.top + h * 0.44f + (h * 0.52f - totH) * 0.5f;

                    int aMain   = highlighted ? 76 : 54;
                    int aHi     = highlighted ? 104 : 78;
                    int aSub    = highlighted ? 84 : 60;
                    int aSpark  = highlighted ? 132 : 98;

                    float gap = Math.max(0.6f, cell * 0.10f);
                    for (int r = 0; r < rows; r++) {
                        String line = grid[r];
                        for (int c = 0; c < line.length(); c++) {
                            char ch = line.charAt(c);
                            if (ch == '.' || ch == ' ') continue;
                            int col;
                            if (ch == 'O') col = SkinPack.withAlpha(primary, aMain);
                            else if (ch == '#') col = SkinPack.withAlpha(SkinPack.blend(primary, 0xFFFFFFFF, 0.35f), aHi);
                            else if (ch == '+') col = SkinPack.withAlpha(secondary, aSub);
                            else if (ch == '*') col = SkinPack.withAlpha(0xFFFFFFFF, aSpark);
                            else continue;
                            paint.setColor(col);
                            float px = ox + c * cell;
                            float py = oy + r * cell;
                            canvas.drawRect(px, py, px + cell - gap, py + cell - gap, paint);
                        }
                    }

                    // 氛围漂浮微像素气泡/星尘点缀（四角散落，避免死板）
                    float u = Math.max(2f, 2.4f * d);
                    float[][] dots = {
                            { 0.12f, 0.52f, 1.0f }, { 0.86f, 0.48f, 1.4f },
                            { 0.16f, 0.82f, 1.2f }, { 0.84f, 0.78f, 1.0f },
                            { 0.24f, 0.44f, 0.8f }, { 0.76f, 0.88f, 1.1f },
                            { 0.08f, 0.68f, 0.9f }, { 0.91f, 0.64f, 0.9f }
                    };
                    for (int i = 0; i < dots.length; i++) {
                        int dc = (i % 2 == 0) ? primary : secondary;
                        paint.setColor(SkinPack.withAlpha(dc, highlighted ? 135 : 92));
                        float dx = b.left + w * dots[i][0];
                        float dy = b.top + h * dots[i][1];
                        float s = u * dots[i][2];
                        canvas.drawRect(dx, dy, dx + s, dy + s, paint);
                    }
                }
            }
            }

            // 4) 外框微像素霓虹描边 + 顶部细微像素角标
            int borderCol = UiDrawables.withAlpha(seatColor, highlighted ? 245 : 180);
            strokePaint.setColor(borderCol);
            float half = strokePaint.getStrokeWidth() * 0.5f;
            canvas.drawRect(b.left + half, b.top + half, b.right - half, b.bottom - half, strokePaint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * 收藏尊享卡背景：「五彩斑斓的黑」纯静态像素卡（无杂乱小装饰、不流动、高可读）：
     * - 底层铺入 Python 4x4 Bayer 微像素抖动生成的 card_starred_rainbow.png（关双线性滤波保清晰像素织纹）；
     * - 外框采用整数像素块逐格绘制静态对角彩虹边框与 2 级像素切角，任何卡片高度均不变形不发虚。
     */
    public static Drawable pixelStarredRainbowCard(Context ctx, SkinPack sp, boolean actionSelected) {
        return new StarredRainbowPixelCardDrawable(ctx, sp, actionSelected);
    }

    private static final class StarredRainbowPixelCardDrawable extends Drawable {
        private static final int[] RAINBOW_STOPS = {
                0xFF3EE0FF, // 高对比冰川电青
                0xFF7880FF, // 皇家电光紫蓝
                0xFFD860FF, // 璀璨紫水晶
                0xFFFF58A6, // 高饱和玫瑰玫红
                0xFFFFCA58, // 炽烈香槟金
                0xFF48F5C2  // 翡翠薄荷青
        };

        private final android.graphics.Bitmap bgBmp;
        private final float d;
        private final boolean actionSelected;
        private final Paint pxPaint = new Paint();
        private final Paint bmpPaint = new Paint();
        private final android.graphics.Path clipPath = new android.graphics.Path();
        private final Rect dstRect = new Rect();

        StarredRainbowPixelCardDrawable(Context ctx, SkinPack sp, boolean actionSelected) {
            this.bgBmp = UiDrawables.starredRainbowBgBitmap(ctx);
            this.d = ctx.getResources().getDisplayMetrics().density;
            this.actionSelected = actionSelected;
            pxPaint.setAntiAlias(false);
            pxPaint.setStyle(Paint.Style.FILL);
            bmpPaint.setAntiAlias(false);
            bmpPaint.setFilterBitmap(false);
            bmpPaint.setDither(false);
        }

        private static int sampleRainbow(float t) {
            float u = Math.max(0f, Math.min(1f, t)) * (RAINBOW_STOPS.length - 1);
            int idx = Math.min(RAINBOW_STOPS.length - 2, (int) u);
            float f = u - idx;
            return SkinPack.blend(RAINBOW_STOPS[idx], RAINBOW_STOPS[idx + 1], f);
        }

        private int rainbowAt(float x, float y, float w, float h) {
            float t = (x / Math.max(1f, w)) * 0.78f + (y / Math.max(1f, h)) * 0.22f;
            return sampleRainbow(t);
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 16 || h <= 16) return;

            // 加粗像素边框：单格 p≈2.2dp，双层饱和像素彩虹边框总厚 2p(≈4.5dp) + 内暗槽 p，对比度拉满！
            int p = Math.max(3, Math.round(2.3f * d));
            int bw = p * 2; // 粗像素彩虹边框厚（~4.6dp）
            int c = p * 3;  // 清晰 8-bit 像素切角

            // 1) 切角区域内铺入 Python 生成的微像素「五彩斑斓的黑」底纹
            clipPath.reset();
            clipPath.moveTo(b.left + c, b.top);
            clipPath.lineTo(b.right - c, b.top);
            clipPath.lineTo(b.right - c, b.top + p);
            clipPath.lineTo(b.right - bw, b.top + p);
            clipPath.lineTo(b.right - bw, b.top + bw);
            clipPath.lineTo(b.right - p, b.top + bw);
            clipPath.lineTo(b.right - p, b.top + c);
            clipPath.lineTo(b.right, b.top + c);
            clipPath.lineTo(b.right, b.bottom - c);
            clipPath.lineTo(b.right - p, b.bottom - c);
            clipPath.lineTo(b.right - p, b.bottom - bw);
            clipPath.lineTo(b.right - bw, b.bottom - bw);
            clipPath.lineTo(b.right - bw, b.bottom - p);
            clipPath.lineTo(b.right - c, b.bottom - p);
            clipPath.lineTo(b.right - c, b.bottom);
            clipPath.lineTo(b.left + c, b.bottom);
            clipPath.lineTo(b.left + c, b.bottom - p);
            clipPath.lineTo(b.left + bw, b.bottom - p);
            clipPath.lineTo(b.left + bw, b.bottom - bw);
            clipPath.lineTo(b.left + p, b.bottom - bw);
            clipPath.lineTo(b.left + p, b.bottom - c);
            clipPath.lineTo(b.left, b.bottom - c);
            clipPath.lineTo(b.left, b.top + c);
            clipPath.lineTo(b.left + p, b.top + c);
            clipPath.lineTo(b.left + p, b.top + bw);
            clipPath.lineTo(b.left + bw, b.top + bw);
            clipPath.lineTo(b.left + bw, b.top + p);
            clipPath.lineTo(b.left + c, b.top + p);
            clipPath.close();

            canvas.save();
            canvas.clipPath(clipPath);
            if (bgBmp != null && !bgBmp.isRecycled()) {
                dstRect.set(b.left, b.top, b.right, b.bottom);
                canvas.drawBitmap(bgBmp, null, dstRect, bmpPaint);
            } else {
                pxPaint.setColor(0xFF0A0A14);
                canvas.drawRect(b, pxPaint);
            }
            canvas.restore();

            // 2) 加粗高对比静态像素彩虹外框（外层亮棱光 p + 主体高饱和彩虹 p + 暗黑内槽 p）
            int step = p * 2;
            for (int x = c; x < w - c; x += step) {
                int segW = Math.min(step, w - c - x);
                int topCol = rainbowAt(x, 0, w, h);
                int topHi = SkinPack.blend(topCol, 0xFFFFFFFF, 0.30f);
                // 上边：亮彩外沿 + 饱和彩虹主带 + 黑曜暗槽
                pxPaint.setColor(topHi);
                canvas.drawRect(b.left + x, b.top, b.left + x + segW, b.top + p, pxPaint);
                pxPaint.setColor(topCol);
                canvas.drawRect(b.left + x, b.top + p, b.left + x + segW, b.top + bw, pxPaint);
                pxPaint.setColor(0xFF090812);
                canvas.drawRect(b.left + x, b.top + bw, b.left + x + segW, b.top + bw + p, pxPaint);

                int botCol = rainbowAt(x, h, w, h);
                int botDeep = SkinPack.blend(botCol, 0xFF1A1428, 0.16f);
                // 下边：黑曜暗槽 + 饱和彩虹主带 + 稳重底沿
                pxPaint.setColor(0xFF090812);
                canvas.drawRect(b.left + x, b.bottom - bw - p, b.left + x + segW, b.bottom - bw, pxPaint);
                pxPaint.setColor(botCol);
                canvas.drawRect(b.left + x, b.bottom - bw, b.left + x + segW, b.bottom - p, pxPaint);
                pxPaint.setColor(botDeep);
                canvas.drawRect(b.left + x, b.bottom - p, b.left + x + segW, b.bottom, pxPaint);
            }
            for (int y = c; y < h - c; y += step) {
                int segH = Math.min(step, h - c - y);
                int leftCol = rainbowAt(0, y, w, h);
                int leftHi = SkinPack.blend(leftCol, 0xFFFFFFFF, 0.26f);
                pxPaint.setColor(leftHi);
                canvas.drawRect(b.left, b.top + y, b.left + p, b.top + y + segH, pxPaint);
                pxPaint.setColor(leftCol);
                canvas.drawRect(b.left + p, b.top + y, b.left + bw, b.top + y + segH, pxPaint);
                pxPaint.setColor(0xFF090812);
                canvas.drawRect(b.left + bw, b.top + y, b.left + bw + p, b.top + y + segH, pxPaint);

                int rightCol = rainbowAt(w, y, w, h);
                int rightDeep = SkinPack.blend(rightCol, 0xFF1A1428, 0.16f);
                pxPaint.setColor(0xFF090812);
                canvas.drawRect(b.right - bw - p, b.top + y, b.right - bw, b.top + y + segH, pxPaint);
                pxPaint.setColor(rightCol);
                canvas.drawRect(b.right - bw, b.top + y, b.right - p, b.top + y + segH, pxPaint);
                pxPaint.setColor(rightDeep);
                canvas.drawRect(b.right - p, b.top + y, b.right, b.top + y + segH, pxPaint);
            }

            // 四角粗像素阶梯切角转折块（厚实利落、无断裂）
            // 左上
            pxPaint.setColor(rainbowAt(p, p, w, h));
            canvas.drawRect(b.left + p, b.top + bw, b.left + c, b.top + c, pxPaint);
            canvas.drawRect(b.left + bw, b.top + p, b.left + c, b.top + c, pxPaint);
            // 右上
            pxPaint.setColor(rainbowAt(w - p, p, w, h));
            canvas.drawRect(b.right - c, b.top + p, b.right - bw, b.top + c, pxPaint);
            canvas.drawRect(b.right - c, b.top + bw, b.right - p, b.top + c, pxPaint);
            // 左下
            pxPaint.setColor(rainbowAt(p, h - p, w, h));
            canvas.drawRect(b.left + p, b.bottom - c, b.left + c, b.bottom - bw, pxPaint);
            canvas.drawRect(b.left + bw, b.bottom - c, b.left + c, b.bottom - p, pxPaint);
            // 右下
            pxPaint.setColor(rainbowAt(w - p, h - p, w, h));
            canvas.drawRect(b.right - c, b.bottom - c, b.right - bw, b.bottom - p, pxPaint);
            canvas.drawRect(b.right - c, b.bottom - c, b.right - p, b.bottom - bw, pxPaint);

            // 3) 若正处于长按选中态，在内暗槽内侧加一圈亮白金框提示当前操作对象
            if (actionSelected) {
                pxPaint.setColor(0xF0FFF4C8);
                int in = bw + p;
                canvas.drawRect(b.left + in, b.top + in, b.right - in, b.top + in + p, pxPaint);
                canvas.drawRect(b.left + in, b.bottom - in - p, b.right - in, b.bottom - in, pxPaint);
                canvas.drawRect(b.left + in, b.top + in, b.left + in + p, b.bottom - in, pxPaint);
                canvas.drawRect(b.right - in - p, b.top + in, b.right - in, b.bottom - in, pxPaint);
            }
        }

        @Override public void setAlpha(int alpha) { pxPaint.setAlpha(alpha); bmpPaint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { pxPaint.setColorFilter(cf); bmpPaint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ---------- 画板专属 · 彩色涂鸦色块像素弹窗底框（无缝平铺 Bayer 色块底 + 9-Slice 彩块边） ----------

    private static android.graphics.Bitmap cachedPaintDoodleBmp;
    private static android.graphics.Bitmap cachedPaintDoodleBgBmp;

    private static android.graphics.Bitmap loadPaintDoodleRes(Context ctx, String name) {
        try {
            int resId = ctx.getResources().getIdentifier(name, "drawable", ctx.getPackageName());
            if (resId != 0) {
                android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
                opts.inScaled = false;
                return android.graphics.BitmapFactory.decodeResource(ctx.getResources(), resId, opts);
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private static android.graphics.Bitmap loadPaintDoodleBmp(Context ctx) {
        if (cachedPaintDoodleBmp == null || cachedPaintDoodleBmp.isRecycled()) {
            cachedPaintDoodleBmp = loadPaintDoodleRes(ctx, "dialog_paint_doodle");
        }
        return cachedPaintDoodleBmp;
    }

    private static android.graphics.Bitmap loadPaintDoodleBgBmp(Context ctx) {
        if (cachedPaintDoodleBgBmp == null || cachedPaintDoodleBgBmp.isRecycled()) {
            cachedPaintDoodleBgBmp = loadPaintDoodleRes(ctx, "dialog_paint_doodle_bg");
        }
        return cachedPaintDoodleBgBmp;
    }

    /** 画板所有弹窗专属：铺满全框的低透明 Bayer 彩色涂鸦色块底纹 + 错落彩块像素外框（零拉伸、零接缝）。 */
    public static Drawable paintDoodleDialogFrame(Context ctx, SkinPack sp) {
        return new PaintDoodleDialogDrawable(ctx, sp != null ? sp : UiTheme.current());
    }

    private static final class PaintDoodleDialogDrawable extends Drawable {
        private static final int SLICE_PX = 34;
        private final android.graphics.Bitmap frameBmp;
        private final android.graphics.Bitmap bgTileBmp;
        private final int cornerDst;
        private final int bgInset;
        private final int tileDstSize;
        private final Paint bmpPaint = new Paint(0);
        private final Paint fallbackPaint = new Paint(0);
        private final Rect srcR = new Rect();
        private final Rect dstR = new Rect();

        PaintDoodleDialogDrawable(Context ctx, SkinPack sp) {
            this.frameBmp = loadPaintDoodleBmp(ctx);
            this.bgTileBmp = loadPaintDoodleBgBmp(ctx);
            this.cornerDst = Math.max(48, UiTheme.dp(ctx, 36));
            this.bgInset = Math.max(10, UiTheme.dp(ctx, 7));
            int pxScale = Math.max(2, Math.round(ctx.getResources().getDisplayMetrics().density));
            this.tileDstSize = (bgTileBmp != null ? bgTileBmp.getWidth() : 128) * pxScale;
            bmpPaint.setFilterBitmap(false);
            bmpPaint.setAntiAlias(false);
            fallbackPaint.setColor(0xF8151226);
        }

        private void blitFrame(Canvas c, int sx1, int sy1, int sx2, int sy2, int dx1, int dy1, int dx2, int dy2) {
            if (dx2 <= dx1 || dy2 <= dy1 || sx2 <= sx1 || sy2 <= sy1) return;
            srcR.set(sx1, sy1, sx2, sy2);
            dstR.set(dx1, dy1, dx2, dy2);
            c.drawBitmap(frameBmp, srcR, dstR, bmpPaint);
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;

            int l = b.left, t = b.top, r = b.right, bt = b.bottom;
            int il = l + bgInset, it = t + bgInset, ir = r - bgInset, ib = bt - bgInset;

            // 1) 全屏无缝平铺低透明 Bayer 彩色涂鸦色块底纹（等比正方像素、绝不变形）
            if (bgTileBmp != null && !bgTileBmp.isRecycled() && ir > il && ib > it) {
                int tw = bgTileBmp.getWidth(), th = bgTileBmp.getHeight();
                int step = Math.max(64, tileDstSize);
                c.save();
                c.clipRect(il, it, ir, ib);
                for (int yy = it; yy < ib; yy += step) {
                    for (int xx = il; xx < ir; xx += step) {
                        srcR.set(0, 0, tw, th);
                        dstR.set(xx, yy, xx + step, yy + step);
                        c.drawBitmap(bgTileBmp, srcR, dstR, bmpPaint);
                    }
                }
                c.restore();
            } else {
                c.drawRect(b, fallbackPaint);
            }

            if (frameBmp == null || frameBmp.isRecycled()) return;

            // 2) 上层叠加 9-Slice 彩色涂鸦色块像素边框与四角叠砖
            int sw = frameBmp.getWidth(), sh = frameBmp.getHeight();
            int s = Math.min(SLICE_PX, Math.min(sw / 3, sh / 3));
            int cs = Math.min(cornerDst, Math.min(w / 2, h / 2));

            blitFrame(c, s, 0, sw - s, s, l + cs, t, r - cs, t + cs);
            blitFrame(c, s, sh - s, sw - s, sh, l + cs, bt - cs, r - cs, bt);
            blitFrame(c, 0, s, s, sh - s, l, t + cs, l + cs, bt - cs);
            blitFrame(c, sw - s, s, sw, sh - s, r - cs, t + cs, r, bt - cs);
            blitFrame(c, 0, 0, s, s, l, t, l + cs, t + cs);
            blitFrame(c, sw - s, 0, sw, s, r - cs, t, r, t + cs);
            blitFrame(c, 0, sh - s, s, sh, l, bt - cs, l + cs, bt);
            blitFrame(c, sw - s, sh - s, sw, sh, r - cs, bt - cs, r, bt);
        }

        @Override public void setAlpha(int alpha) { bmpPaint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { bmpPaint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
