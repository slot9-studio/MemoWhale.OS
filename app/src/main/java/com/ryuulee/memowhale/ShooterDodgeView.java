package com.ryuulee.memowhale;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import com.ryuulee.memowhale.ui.UiTheme;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Random;

/**
 * 西方Project · 东方官方风弹幕 BOSS 战引擎（鲸若离 [自机] VS 猫若依 [BOSS]）。
 *
 * <p>基于若离搭好的生存/擦弹/子弹时间骨架深度重铸：
 * <ul>
 *   <li><b>双动态微像素角色</b>：操控「鲸若离」（左右倾斜摆尾＋阴阳鲸灵僚机＋东方旋转判定点），
 *       迎战「BOSS 猫若依」（猫耳猫尾＋背后旋转八芒魔法阵＋位移残影＋环形阶段血条）；</li>
 *   <li><b>东方官方关卡结构</b>：非符（通常弹幕 12s）与 5 张若依专属命名符卡（22s）交替演出，
 *       每张符卡自带切入立绘宣言、符卡背景空间、NO-MISS 符卡收取奖励与全屏消弹星雨，
 *       通关 5 张符卡后无缝进入 EX LOOP 继续冲分；</li>
 *   <li><b>五种经典东方弹型</b>：米粒弹 / 大玉 / 旋转星弹 / 符札 / 预告激光，全弹白芯高对比，
 *       "视觉密集但路线清晰可读"；</li>
 *   <li><b>三档难度</b>：EASY（甜梦散步）/ NORMAL（东方正统）/ LUNATIC（疯狂若依）；</li>
 *   <li><b>生存为主计分</b>：生存时间×10 + 擦弹×3 + 消弹×1 + 符卡收取奖，乘以难度倍率，
 *       提交至独立 {@link ShooterStore#submitDodge} 榜单，零破坏既有存储。</li>
 * </ul>
 */
public class ShooterDodgeView extends View {

    public interface Listener {
        void onGameOver(int score, int seconds, int grazes, boolean newRecord);
    }

    /** 通关 LUNATIC（疯狂难度）全部 5 张符卡时的可重复剧情回调。 */
    public interface LunaticClearListener {
        void onLunaticClear(int score, int seconds, int grazes, int spellsCaptured, boolean newRecord);
    }

    /** 五档难度常量（递增挑战：EASY → NORMAL → LUNATIC → EX [7符5命] → SP [7符5命极难]）。 */
    public static final int DIFF_EASY = 0;
    public static final int DIFF_NORMAL = 1;
    public static final int DIFF_LUNATIC = 2;
    public static final int DIFF_EXTRA = 3;
    public static final int DIFF_SPECIAL = 4;

    /** 五种东方经典弹型。 */
    private static final int B_RICE = 0;
    private static final int B_ORB = 1;
    private static final int B_STAR = 2;
    private static final int B_TALISMAN = 3;
    private static final int B_LASER = 4;

    private static final int PX = 6;
    private static final float HIT_R = 1.6f;          // 东方宽容核心判定半径（像素块）
    private static final float GRAZE_R = 7.4f;        // 擦弹半径

    private static final long SLOW_MS = 2000L;        // 子弹时间持续 2 秒
    private static final long SLOW_COOLDOWN_MS = 5000L;
    private static final float SLOW_SCALE = 0.20f;    // 敌弹 20% 速，自己不受影响

    private static final long NONSPELL_MS = 12000L;   // 常规非符 12 秒
    private static final long SPELL_MS = 22000L;      // 常规符卡 22 秒
    private static final long WEAK_FIRE_MS = 480L;    // 弱火力：单弹道应急清弹（4120 射速加快 50%，720ms -> 480ms，适配新密弹）
    private static final float WEAK_BULLET_SPEED = 14.5f;
    private static final int MAX_SHOTS = 1200;
    private static final int MAX_PARTICLES = 220;
    private static final long RETRY_GUARD_MS = 650L;

    private static final String[] SPELL_NAMES = {
            "猫符「深夜加班的双螺旋」",
            "鲸梦「九重扇羽·月下折纸」",
            "星符「星尘猫爪·三连星环」",
            "境符「像素结界·霓虹织网」",
            "终符「西方幻想·若依的终焉猫猫阵」",
            "禁忌「四重猫影·红魔分身阵」",
            "秘弹「之后就一只猫也没有了吗？」"
    };
    private static final String[] SPELL_SUBS = {
            "CAT SIGN // MIDNIGHT TWIN HELIX",
            "WHALE DREAM // NINEFOLD ORIGAMI FAN",
            "STAR SIGN // STARDUST PAW RINGS",
            "BOUNDARY // PIXEL NEON LATTICE",
            "FINAL SPELL // WESTERN PHANTASM",
            "TABOO // FOUR OF A KIND (EXTRA)",
            "Q.E.D. // RIPPLES OF 4112 YEARS"
    };
    private static final int[] PHASE_COLORS = {
            0xFFFF6B9A, 0xFF7CF2D8, 0xFFFFD166, 0xFFC08CFF, 0xFFFF4D6D, 0xFFFB7185, 0xFFF59E0B
    };

    /** 单发敌弹实体（支持曲线漂移 omega、加减速变速、悬停蓄力绽放与边墙一次反射）。 */
    private static final class Bullet {
        float x, y, vx, vy;
        float omega;       // 每帧角度微偏转（实现东方弯弹/星环）
        float speedMul;    // 每帧速度倍率（1.0=匀速, >1=加速针弹, <1=减速绽放弹）
        float minSpd, maxSpd;
        float freezeMs;    // >0 时悬停蓄力发亮，倒计时归零后瞬间射出（东方悬停绽放弹）
        int bounces;       // >0 时触碰左右屏边弹性反射一次（东方折返结界弹）
        float r;
        int color;
        int type;
        float spin;
        boolean grazed;
        boolean cancelable;

        Bullet(float x, float y, float vx, float vy, float r, int color, int type, float omega, boolean cancelable) {
            this(x, y, vx, vy, r, color, type, omega, cancelable, 1f, 0f, 0f, 0f, 0);
        }

        Bullet(float x, float y, float vx, float vy, float r, int color, int type, float omega, boolean cancelable,
               float speedMul, float minSpd, float maxSpd, float freezeMs, int bounces) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy;
            this.r = r; this.color = color; this.type = type;
            this.omega = omega; this.cancelable = cancelable;
            this.speedMul = speedMul; this.minSpd = minSpd; this.maxSpd = maxSpd;
            this.freezeMs = freezeMs; this.bounces = bounces;
        }
    }

    /** 预告激光线（公平可读：先闪虚线 0.85s 再发射激光弹束）。 */
    private static final class LaserWarn {
        float x1, y1, ang;
        float warnMs, maxWarnMs;
        int color;
        boolean fired;

        LaserWarn(float x1, float y1, float ang, float maxWarnMs, int color) {
            this.x1 = x1; this.y1 = y1; this.ang = ang;
            this.warnMs = maxWarnMs; this.maxWarnMs = maxWarnMs;
            this.color = color;
        }
    }

    /** 粒子（消弹星屑 / 擦弹火花 / 符卡爆发星雨）。 */
    private static final class Particle {
        float x, y, vx, vy, size;
        int color;
        float life, maxLife;

        Particle(float x, float y, float vx, float vy, float size, int color, float maxLife) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy;
            this.size = size; this.color = color;
            this.life = maxLife; this.maxLife = maxLife;
        }
    }

    /** BOSS 位移残影。 */
    private static final class AfterImage {
        float x, y, alpha;
        AfterImage(float x, float y, float alpha) {
            this.x = x; this.y = y; this.alpha = alpha;
        }
    }

    /** 浮动文字（GRAZE! / SPELL BONUS! / CANCEL）。 */
    private static final class FloatText {
        float x, y, vy;
        String text;
        int color;
        float life, maxLife;
        FloatText(float x, float y, String text, int color, float maxLife) {
            this.x = x; this.y = y; this.vy = -1.2f;
            this.text = text; this.color = color;
            this.life = maxLife; this.maxLife = maxLife;
        }
    }

    private final Paint paint = new Paint();
    private final Paint spritePaint = new Paint();
    private final Paint strokePaint = new Paint();
    private final Paint dashPaint = new Paint();
    private final Path tmpPath = new Path();
    private final RectF tmpRect = new RectF();
    private final Random rnd = new Random();

    // MOSS 16-bit 东方原版风格人物动作差分精灵（res/drawable-nodpi，关滤波零发虚）
    private Bitmap bmpRuoliIdle0, bmpRuoliIdle1, bmpRuoliLeft;
    private Bitmap bmpRuoyiIdle, bmpRuoyiCast, bmpRuoyiDash;

    private final ArrayList<Bullet> shots = new ArrayList<>();
    private final ArrayList<float[]> ours = new ArrayList<>();
    private final ArrayList<LaserWarn> lasers = new ArrayList<>();
    private final ArrayList<Particle> particles = new ArrayList<>();
    private final ArrayList<AfterImage> bossTrails = new ArrayList<>();
    private final ArrayList<FloatText> floatTexts = new ArrayList<>();

    private final Listener listener;
    private LunaticClearListener lunaticClearListener;
    private int best;
    private int difficulty = DIFF_NORMAL;
    private boolean paused = false;

    // 难度参数
    private float diffSpeedMul = 1.0f;
    private float diffFireMul = 1.0f;
    private int diffWaysDelta = 0;
    private float diffScoreMul = 1.25f;
    private int startLives = 3;

    // 自机：鲸若离状态
    private float playerX, playerY;
    private float playerTilt;            // -1..+1 左右移动倾角
    private int playerBankState = 0;     // -1=左倾, 0=正中稳态, +1=右倾（带迟滞防抖，绝不抽搐）
    private long playerBankSwitchAt = 0;
    private float famOrbit;              // 阴阳鲸灵僚机旋转角
    private int lives = 3;
    private long invulnUntil;

    // BOSS：猫若依状态
    private float bossX, bossY;
    private float bossVelX;              // 横向瞬时速度（驱动冲刺差分与左右朝向）
    private int bossDashState = 0;       // -1=左冲, 0=稳态/施法, +1=右冲（带迟滞防抖）
    private long bossDashSwitchAt = 0;
    private float bossTargetX, bossTargetY;
    private float bossMoveTimer;
    private float bossMagicAngle;
    private float bossCastAnim;          // 0..1 施法抬手强度
    private float bossFlinch;            // 阶段击破白闪
    private float bossTrailAcc;
    private float famBossAngle;          // 若依猫铃使魔旋转角

    // 关卡阶段（非符 / 符卡交替）
    private int phaseIdx = 0;            // 0..4
    private boolean inSpell = false;     // false=非符, true=符卡
    private int loopCount = 0;           // 通关 5 符卡后进入 EX LOOP
    private long phaseStartAt;
    private boolean spellNoMiss = true;
    private int spellsCaptured = 0;
    private int spellBonusTotal = 0;

    // 符卡切入演出 / 阶段横幅
    private long cutinUntil;
    private String cutinTitle = "";
    private String cutinSub = "";
    private int cutinColor = 0xFFFF6B9A;
    private long bannerUntil;
    private String bannerMain = "";
    private String bannerSub = "";
    private int bannerColor = 0xFFFFD166;

    // 计分、计时、擦弹、子弹时间
    private int cancels;
    private int grazes;
    private long activePlayMs;
    private long lastFrame;
    private long fireAcc, patternAcc;
    private float patternAngle, patternAngle2;
    private int patternStep;
    private long slowUntil, slowReadyAt;
    private float slowWaveR;
    private long slowWaveUntil;
    private float screenShake;
    private long lastSfxAt;

    private boolean over;
    private long overAt;
    private int finalScore;
    private boolean finalNewRecord;
    private boolean dragging;
    private float lastTouchX, lastTouchY;

    public ShooterDodgeView(Context ctx, int best, Listener listener) {
        super(ctx);
        this.best = best;
        this.listener = listener;
        paint.setAntiAlias(true);
        spritePaint.setAntiAlias(false);
        spritePaint.setFilterBitmap(false);
        spritePaint.setDither(false);
        strokePaint.setAntiAlias(true);
        strokePaint.setStyle(Paint.Style.STROKE);
        dashPaint.setAntiAlias(true);
        dashPaint.setStyle(Paint.Style.STROKE);
        dashPaint.setPathEffect(new DashPathEffect(new float[]{ 18f, 12f }, 0f));

        Typeface pf = UiTheme.pixelTypeface(ctx);
        if (pf != null) paint.setTypeface(pf);
        loadMossSprites(ctx);

        setBackgroundColor(Color.parseColor("#0B0A14"));
        start(DIFF_NORMAL);
    }

    private void loadMossSprites(Context ctx) {
        bmpRuoliIdle0 = loadNoDpiBitmap(ctx, "western_ruoli_idle_0");
        bmpRuoliIdle1 = loadNoDpiBitmap(ctx, "western_ruoli_idle_1");
        bmpRuoliLeft  = loadNoDpiBitmap(ctx, "western_ruoli_left");
        bmpRuoyiIdle  = loadNoDpiBitmap(ctx, "western_ruoyi_idle");
        bmpRuoyiCast  = loadNoDpiBitmap(ctx, "western_ruoyi_cast");
        bmpRuoyiDash  = loadNoDpiBitmap(ctx, "western_ruoyi_dash");
    }

    private static Bitmap loadNoDpiBitmap(Context ctx, String name) {
        try {
            Bitmap ov = UiTheme.current().getBitmap(name);
            if (ov != null && !ov.isRecycled()) return ov;
            int id = ctx.getResources().getIdentifier(name, "drawable", ctx.getPackageName());
            if (id == 0) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inScaled = false;
            return BitmapFactory.decodeResource(ctx.getResources(), id, opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static String difficultyTag(int diff) {
        if (diff == DIFF_EASY) return "EASY // 甜梦";
        if (diff == DIFF_LUNATIC) return "LUNATIC // 疯狂";
        if (diff == DIFF_EXTRA) return "EXTRA // 7符番外";
        if (diff == DIFF_SPECIAL) return "SPECIAL // 深渊幻想";
        return "NORMAL // 正统";
    }

    public static int difficultyColor(int diff) {
        if (diff == DIFF_EASY) return 0xFF4ADE80;
        if (diff == DIFF_LUNATIC) return 0xFFFF4D6D;
        if (diff == DIFF_EXTRA) return 0xFFC08CFF;
        if (diff == DIFF_SPECIAL) return 0xFFF59E0B;
        return 0xFF38BDF8;
    }

    public int currentDifficulty() {
        return difficulty;
    }

    private int activeSpellCount() {
        return (difficulty >= DIFF_EXTRA) ? 7 : 5;
    }

    public void setOnLunaticClearListener(LunaticClearListener l) {
        this.lunaticClearListener = l;
    }

    public void setPaused(boolean p) {
        this.paused = p;
        if (!p) {
            lastFrame = SystemClock.uptimeMillis();
            invalidate();
        }
    }

    public void start() {
        start(this.difficulty);
    }

    public void start(int diff) {
        this.difficulty = Math.max(DIFF_EASY, Math.min(DIFF_SPECIAL, diff));
        applyDifficultyTuning();

        shots.clear();
        ours.clear();
        lasers.clear();
        particles.clear();
        bossTrails.clear();
        floatTexts.clear();

        lives = startLives;
        grazes = 0;
        cancels = 0;
        spellsCaptured = 0;
        spellBonusTotal = 0;
        activePlayMs = 0;
        over = false;
        overAt = 0;
        finalScore = 0;
        finalNewRecord = false;
        invulnUntil = 0;
        slowUntil = 0;
        slowReadyAt = 0;
        slowWaveUntil = 0;
        screenShake = 0;

        fireAcc = 0;
        patternAcc = 0;
        patternAngle = 0;
        patternAngle2 = 0;
        patternStep = 0;

        phaseIdx = 0;
        inSpell = false;
        loopCount = 0;
        spellNoMiss = true;

        long now = SystemClock.uptimeMillis();
        phaseStartAt = now;
        lastFrame = now;
        dragging = false;
        playerTilt = 0f;
        playerBankState = 0;
        playerBankSwitchAt = 0;
        bossVelX = 0f;
        bossDashState = 0;
        bossDashSwitchAt = 0;
        bossCastAnim = 0f;
        bossFlinch = 0f;

        if (getWidth() > 0 && getHeight() > 0) {
            resetPositions(getWidth(), getHeight());
        }

        String introMain = (difficulty == DIFF_SPECIAL) ? "PHANTASM // SP STAGE"
                : (difficulty == DIFF_EXTRA ? "EXTRA STAGE // 7 SPELLS" : "BOSS APPROACHING");
        String introSub = (difficulty == DIFF_SPECIAL)
                ? "极·猫若依 降临！7 符卡 · 5 残机 · 深渊耐久试炼！"
                : (difficulty == DIFF_EXTRA
                ? "EX 猫若依 参上！7 符卡 · 5 残机 · 原作番外耐久战！"
                : "像素猫娘魔王 · 猫若依 参上！");
        showBanner(introMain, introSub, difficultyColor(difficulty), 2300L, now);
        invalidate();
    }

    private void applyDifficultyTuning() {
        /*
         * ★ 2026-12-02 23:35 指挥官最终拍板数值（4137）：
         *   弹速五档 = 0.80 / 0.90 / 1.00 / 1.10 / 1.20（EASY→SP）。
         *   密度（若依射速）= 相对 4136 再降为 0.9 倍（发弹间隔 diffFireMul ÷ 0.9）。
         *   星星弹（B_STAR）= 统一 ×0.70 速（见 addShotEx）。
         *   残机保持：EASY/NORMAL/LUNATIC = 5，EX/SP = 7；分数倍率不动。
         */
        if (difficulty == DIFF_EASY) {
            startLives = 5;
            diffSpeedMul = 0.80f;
            diffFireMul = 1.491f;      // 4136: 1.342 / 0.9
            diffWaysDelta = -1;
            diffScoreMul = 1.0f;
        } else if (difficulty == DIFF_LUNATIC) {
            startLives = 5;
            diffSpeedMul = 1.00f;
            diffFireMul = 0.807f;      // 4136: 0.726 / 0.9
            diffWaysDelta = 1;
            diffScoreMul = 1.60f;
        } else if (difficulty == DIFF_EXTRA) {
            startLives = 7;
            diffSpeedMul = 1.10f;
            diffFireMul = 0.733f;      // 4136: 0.660 / 0.9
            diffWaysDelta = 2;
            diffScoreMul = 2.10f;
        } else if (difficulty == DIFF_SPECIAL) {
            startLives = 7;
            diffSpeedMul = 1.20f;
            diffFireMul = 0.636f;      // 4136: 0.572 / 0.9
            diffWaysDelta = 3;
            diffScoreMul = 3.00f;
        } else {
            startLives = 5;
            diffSpeedMul = 0.90f;
            diffFireMul = 1.100f;      // 4136: 0.990 / 0.9
            diffWaysDelta = 0;
            diffScoreMul = 1.25f;
        }
    }

    private void resetPositions(int w, int h) {
        playerX = w / 2f;
        playerY = h - 32 * PX;
        bossX = w / 2f;
        bossY = Math.max(210f, h * 0.21f);
        bossTargetX = bossX;
        bossTargetY = bossY;
        bossMoveTimer = 2600f;
    }

    public int seconds() {
        return (int) (activePlayMs / 1000L);
    }

    private int computeScore() {
        long raw = seconds() * 10L + grazes * 3L + cancels + spellBonusTotal;
        return (int) Math.round(raw * diffScoreMul);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w > 0 && h > 0 && (playerX == 0 || bossX == 0)) {
            resetPositions(w, h);
        }
        lastFrame = SystemClock.uptimeMillis();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (paused) return false;
        long now = SystemClock.uptimeMillis();
        if (over) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN && now - overAt >= RETRY_GUARD_MS) {
                playSfxTap(now);
                start(difficulty);
            }
            return true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                lastTouchX = e.getX();
                lastTouchY = e.getY();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    float dx = e.getX() - lastTouchX;
                    float dy = e.getY() - lastTouchY;
                    playerX += dx;
                    playerY += dy;
                    lastTouchX = e.getX();
                    lastTouchY = e.getY();
                    // 平滑驱动若离左右倾斜摆尾动画
                    float targetTilt = Math.max(-1f, Math.min(1f, dx / 18f));
                    playerTilt = playerTilt * 0.65f + targetTilt * 0.35f;
                    clampPlayer();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                return true;
            default:
                return true;
        }
    }

    private void clampPlayer() {
        float margin = 4.5f * PX;
        if (playerX < margin) playerX = margin;
        if (playerX > getWidth() - margin) playerX = getWidth() - margin;
        float topLim = Math.max(240f, getHeight() * 0.27f);
        if (playerY < topLim) playerY = topLim;
        if (playerY > getHeight() - 10 * PX) playerY = getHeight() - 10 * PX;
    }

    private boolean slowActive(long now) {
        return now < slowUntil;
    }

    private long currentPhaseDuration() {
        if (difficulty == DIFF_EXTRA) {
            if (!inSpell) return 16000L;
            return (phaseIdx == 6) ? 36000L : 30000L;
        }
        if (difficulty == DIFF_SPECIAL) {
            if (!inSpell) return 18000L;
            return (phaseIdx == 6) ? 42000L : 34000L;
        }
        return inSpell ? SPELL_MS : NONSPELL_MS;
    }

    private void showBanner(String main, String sub, int color, long dur, long now) {
        bannerMain = main;
        bannerSub = sub;
        bannerColor = color;
        bannerUntil = now + dur;
    }

    // =========================================================================
    // 核心主循环：阶段调度 / BOSS 位移 / 弹幕生成 / 擦弹 / 碰撞
    // =========================================================================

    private void tick(long dt, long now) {
        if (over || paused) return;
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        activePlayMs += dt;
        float k = dt / 16f;
        boolean slow = slowActive(now);
        float kShot = slow ? k * SLOW_SCALE : k;
        float loopBoost = 1.0f + Math.min(0.45f, loopCount * 0.14f);

        // 角色动画状态衰减
        if (!dragging) playerTilt *= (float) Math.pow(0.84, k);
        famOrbit += 0.065f * k;
        bossMagicAngle += (inSpell ? 0.032f : 0.015f) * k;
        famBossAngle += 0.045f * k;
        float targetCast = inSpell ? 1f : 0.15f;
        bossCastAnim += (targetCast - bossCastAnim) * Math.min(1f, 0.08f * k);
        if (bossFlinch > 0f) bossFlinch = Math.max(0f, bossFlinch - 0.045f * k);
        if (screenShake > 0f) screenShake = Math.max(0f, screenShake - 0.85f * k);

        // 1. 阶段切换（非符 -> 符卡 -> 下一阶段）
        long phaseElapsed = now - phaseStartAt;
        if (phaseElapsed >= currentPhaseDuration()) {
            advancePhase(now, w, h);
        }

        // 2. BOSS 若依平滑巡航与位移残影
        tickBossMovement(dt, k, w, h);

        // 3. 若离弱火力发射（单弹道 + 射速削减 33%，仅应急消去零星小弹 +1 分，避免超模）
        fireAcc += dt;
        while (fireAcc >= WEAK_FIRE_MS) {
            fireAcc -= WEAK_FIRE_MS;
            ours.add(new float[]{ playerX, playerY - 6.5f * PX });
        }
        for (int i = ours.size() - 1; i >= 0; i--) {
            float[] p = ours.get(i);
            p[1] -= WEAK_BULLET_SPEED * k;
            // 击中 BOSS 仅触发轻微受击星屑（保持生存计分定位，不靠火力秒 BOSS）
            if (Math.hypot(p[0] - bossX, p[1] - bossY) < 6.5f * PX) {
                spawnBurst(p[0], p[1], 2, 0xFF7CF2D8, 2.2f);
                ours.remove(i);
                continue;
            }
            if (p[1] < -20) ours.remove(i);
        }

        // 4. 弹幕发射（符卡切入动画前 650ms 短暂呼吸停火，东方经典仪式感！）
        boolean inCutinGrace = (now < cutinUntil - 1350L);
        if (!inCutinGrace) {
            patternAcc += (long) (dt * (slow ? 0.35f : 1.0f));
            emitCurrentPattern(now, w, h, loopBoost);
        }

        // 5. 预告激光倒计时
        for (int i = lasers.size() - 1; i >= 0; i--) {
            LaserWarn lw = lasers.get(i);
            lw.warnMs -= dt * (slow ? 0.35f : 1.0f);
            if (lw.warnMs <= 0f) {
                // 发射一串高速可读的激光弹束
                float spd = 8.4f * diffSpeedMul * loopBoost;
                float cos = (float) Math.cos(lw.ang);
                float sin = (float) Math.sin(lw.ang);
                for (int b = 0; b < 7; b++) {
                    addShot(lw.x1 + cos * (b * 26f), lw.y1 + sin * (b * 26f),
                            cos * spd, sin * spd,
                            2.1f * PX, lw.color, B_LASER, 0f, false);
                }
                lasers.remove(i);
            }
        }

        // 6. 弹幕推进 + 悬停蓄力 + 变速 + 边墙反射 + 消弹 + 判定点碰撞 + 擦弹触发子弹时间
        float hitBase = HIT_R * PX;
        float grazeBase = GRAZE_R * PX;
        for (int i = shots.size() - 1; i >= 0; i--) {
            Bullet s = shots.get(i);
            if (s.freezeMs > 0f) {
                s.freezeMs -= dt * (slow ? SLOW_SCALE : 1.0f);
                s.spin += 0.24f * kShot;
                continue;
            }
            if (s.omega != 0f) {
                float a = s.omega * kShot;
                float ca = (float) Math.cos(a);
                float sa = (float) Math.sin(a);
                float nvx = s.vx * ca - s.vy * sa;
                float nvy = s.vx * sa + s.vy * ca;
                s.vx = nvx;
                s.vy = nvy;
            }
            if (s.speedMul != 1f) {
                float curSpd = (float) Math.hypot(s.vx, s.vy);
                if (curSpd > 0.01f) {
                    float nextSpd = curSpd * (float) Math.pow(s.speedMul, kShot);
                    if (s.minSpd > 0f && nextSpd < s.minSpd) nextSpd = s.minSpd;
                    if (s.maxSpd > 0f && nextSpd > s.maxSpd) nextSpd = s.maxSpd;
                    float ratio = nextSpd / curSpd;
                    s.vx *= ratio;
                    s.vy *= ratio;
                }
            }
            s.x += s.vx * kShot;
            s.y += s.vy * kShot;
            s.spin += 0.14f * kShot;

            if (s.bounces > 0) {
                if (s.x < 14f && s.vx < 0f) {
                    s.x = 14f;
                    s.vx = -s.vx;
                    s.omega = -s.omega;
                    s.bounces--;
                    spawnBurst(s.x, s.y, 2, s.color, 2.0f);
                } else if (s.x > w - 14f && s.vx > 0f) {
                    s.x = w - 14f;
                    s.vx = -s.vx;
                    s.omega = -s.omega;
                    s.bounces--;
                    spawnBurst(s.x, s.y, 2, s.color, 2.0f);
                }
            }

            if (s.y > h + 80 || s.y < -100 || s.x < -100 || s.x > w + 100) {
                shots.remove(i);
                continue;
            }

            // 若离弱火力消弹（单弹道克制判定：仅消小弹米粒/星弹/符札）
            if (s.cancelable) {
                boolean cancelled = false;
                for (int j = ours.size() - 1; j >= 0; j--) {
                    float[] p = ours.get(j);
                    if (Math.abs(p[0] - s.x) < 2.3f * PX && Math.abs(p[1] - s.y) < 2.3f * PX) {
                        ours.remove(j);
                        shots.remove(i);
                        cancels++;
                        spawnBurst(s.x, s.y, 4, s.color, 2.8f);
                        cancelled = true;
                        break;
                    }
                }
                if (cancelled) continue;
            }

            // 判定点检测（东方传统：大玉判定半径略缩以示仁慈）
            float dx = s.x - playerX;
            float dy = s.y - playerY;
            float d = (float) Math.hypot(dx, dy);
            float bulletHitR = (s.type == B_ORB) ? (s.r * 0.62f) : (s.r * 0.72f);

            if (d < hitBase + bulletHitR) {
                if (now >= invulnUntil) {
                    shots.remove(i);
                    onPlayerHit(now);
                    if (over) return;
                }
            } else if (!s.grazed && d < grazeBase + s.r * 0.65f) {
                s.grazed = true;
                grazes++;
                spawnBurst((playerX + s.x) * 0.5f, (playerY + s.y) * 0.5f, 3, 0xFF9BF5D6, 3.0f);
                if (grazes % 3 == 1) {
                    floatTexts.add(new FloatText(playerX + (rnd.nextFloat() - 0.5f) * 32f,
                            playerY - 26f, "GRAZE!", 0xFF9BF5D6, 480f));
                }
                if (now >= slowReadyAt) {
                    slowUntil = now + SLOW_MS;
                    slowReadyAt = now + SLOW_COOLDOWN_MS;
                    slowWaveR = 20f;
                    slowWaveUntil = now + 520L;
                    floatTexts.add(new FloatText(playerX, playerY - 46f,
                            "✦ BULLET TIME ✦", 0xFF7CF2D8, 850f));
                    playSfxImportant(now, 1);
                }
            }
        }

        // 7. 粒子 / 残影 / 浮字更新
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle p = particles.get(i);
            p.x += p.vx * k;
            p.y += p.vy * k;
            p.vx *= 0.96f;
            p.vy *= 0.96f;
            p.life -= dt;
            if (p.life <= 0f) particles.remove(i);
        }
        for (int i = bossTrails.size() - 1; i >= 0; i--) {
            AfterImage ai = bossTrails.get(i);
            ai.alpha -= 0.045f * k;
            if (ai.alpha <= 0.02f) bossTrails.remove(i);
        }
        for (int i = floatTexts.size() - 1; i >= 0; i--) {
            FloatText ft = floatTexts.get(i);
            ft.y += ft.vy * k;
            ft.life -= dt;
            if (ft.life <= 0f) floatTexts.remove(i);
        }
        if (now < slowWaveUntil) {
            slowWaveR += 24f * k;
        }
    }

    /** 切换非符 ↔ 符卡 / 下一 BOSS 阶段，附带东方经典消弹星雨与符卡收取奖。 */
    private void advancePhase(long now, int w, int h) {
        // 全屏消弹转化为星屑（东方切阶段爽感核心！）
        convertAllBulletsToStars();
        bossFlinch = 1f;
        patternAcc = 0;
        patternStep = 0;
        phaseStartAt = now;

        if (!inSpell) {
            // 非符结束 → 宣言本阶段专属符卡！
            inSpell = true;
            spellNoMiss = true;
            bossTargetX = w / 2f;
            bossTargetY = Math.max(210f, h * 0.21f);
            cutinTitle = SPELL_NAMES[phaseIdx];
            cutinSub = SPELL_SUBS[phaseIdx];
            cutinColor = PHASE_COLORS[phaseIdx];
            cutinUntil = now + 2200L;
            screenShake = 8f;
            playSfxImportant(now, 2);
        } else {
            // 符卡结束 → 结算符卡收取奖励，进入下一阶段非符！
            if (spellNoMiss) {
                spellsCaptured++;
                int bonus = 200 + phaseIdx * 60 + loopCount * 120;
                spellBonusTotal += bonus;
                floatTexts.add(new FloatText(w / 2f, h * 0.36f,
                        "★ GET SPELL BONUS +" + bonus + " ★", 0xFFFFD166, 1500f));
                playSfxImportant(now, 3);
            } else {
                floatTexts.add(new FloatText(w / 2f, h * 0.36f,
                        "SPELL PASSED", 0xFFC08CFF, 1100f));
            }
            inSpell = false;
            phaseIdx++;
            int totalSpells = activeSpellCount();
            if (phaseIdx >= totalSpells) {
                phaseIdx = 0;
                loopCount++;
                int clearBonus = (difficulty == DIFF_SPECIAL) ? 2000 : (difficulty == DIFF_EXTRA ? 1200 : 500);
                spellBonusTotal += clearBonus;
                showBanner("★ ALL " + totalSpells + " SPELLS CLEARED! ★",
                        "进入 EX LOOP " + loopCount + " · 通关奖励 +" + clearBonus,
                        0xFFFFD166, 2800L, now);
                // 击败 LUNATIC / EX / SP 全套符卡：均可重复触发成就 + 胜利对话 + 专属 CG！
                if (difficulty >= DIFF_LUNATIC && loopCount == 1 && lunaticClearListener != null) {
                    int curScore = computeScore();
                    boolean rec = curScore > best;
                    if (rec) best = curScore;
                    paused = true;
                    final int sScore = curScore;
                    final int sSec = seconds();
                    final int sGr = grazes;
                    final int sCap = spellsCaptured;
                    final boolean sRec = rec;
                    post(() -> lunaticClearListener.onLunaticClear(sScore, sSec, sGr, sCap, sRec));
                }
            } else {
                String pTag = (phaseIdx >= 5) ? ("EXTRA PHASE 0" + (phaseIdx + 1)) : ("PHASE 0" + (phaseIdx + 1));
                showBanner(pTag,
                        (difficulty == DIFF_SPECIAL ? "极·猫若依 · 深渊通常弹幕" : "猫若依 · 通常弹幕来袭"),
                        PHASE_COLORS[phaseIdx], 1500L, now);
            }
        }
    }

    private void onPlayerHit(long now) {
        lives--;
        spellNoMiss = false;
        invulnUntil = now + 1800L;
        screenShake = 14f;
        spawnBurst(playerX, playerY, 22, 0xFFFF4D6D, 5.5f);
        // 东方经典中弹保护：清除自机周边一小圈弹幕，防止连续无解连撞
        for (int i = shots.size() - 1; i >= 0; i--) {
            Bullet s = shots.get(i);
            if (Math.hypot(s.x - playerX, s.y - playerY) < 175f) {
                spawnBurst(s.x, s.y, 3, s.color, 2.5f);
                shots.remove(i);
            }
        }
        playSfxImportant(now, 4);
        if (lives <= 0) {
            over = true;
            overAt = now;
            finalScore = computeScore();
            finalNewRecord = finalScore > best;
            if (finalNewRecord) best = finalScore;
            if (listener != null) {
                listener.onGameOver(finalScore, seconds(), grazes, finalNewRecord);
            }
        }
    }

    private void convertAllBulletsToStars() {
        for (Bullet s : shots) {
            if (particles.size() < MAX_PARTICLES) {
                particles.add(new Particle(s.x, s.y,
                        (rnd.nextFloat() - 0.5f) * 3.5f,
                        -1.5f - rnd.nextFloat() * 3f,
                        5f, 0xFFFFD166, 480f + rnd.nextFloat() * 240f));
            }
        }
        shots.clear();
        lasers.clear();
    }

    private void tickBossMovement(long dt, float k, int w, int h) {
        float baseY = Math.max(210f, h * 0.21f);
        bossMoveTimer -= dt;
        if (bossMoveTimer <= 0f) {
            if (inSpell && (phaseIdx == 0 || phaseIdx == 4 || phaseIdx == 5 || phaseIdx == 6)) {
                // 螺旋 / 猫猫阵 / 四重分身 / 终极耐久阵居中稳守，让对称阵型与分身最宏伟
                bossTargetX = w * (0.44f + rnd.nextFloat() * 0.12f);
                bossTargetY = baseY + (rnd.nextFloat() - 0.5f) * 24f;
                bossMoveTimer = 2800f;
            } else {
                // 其他阶段在左/中/右三点间东方招牌巡航
                float[] xs = { w * 0.25f, w * 0.50f, w * 0.75f };
                bossTargetX = xs[rnd.nextInt(xs.length)];
                bossTargetY = baseY + (rnd.nextFloat() - 0.5f) * 44f;
                bossMoveTimer = inSpell ? 2400f : 2900f;
            }
        }
        float dx = bossTargetX - bossX;
        float dy = bossTargetY - bossY;
        float dist = (float) Math.hypot(dx, dy);
        float stepX = dx * Math.min(1f, 0.055f * k);
        float stepY = dy * Math.min(1f, 0.055f * k);
        bossVelX = bossVelX * 0.65f + (stepX / Math.max(0.25f, k)) * 0.35f;
        bossX += stepX;
        bossY += stepY;

        // 位移速度较快时留下紫色残影
        bossTrailAcc += dt;
        if (dist > 36f && bossTrailAcc >= 55f) {
            bossTrailAcc = 0f;
            bossTrails.add(new AfterImage(bossX, bossY, 0.45f));
            if (bossTrails.size() > 6) bossTrails.remove(0);
        }
    }

    // =========================================================================
    // 东方官方味弹幕设计：5 组非符 + 5 张若依专属符卡（密集好看但缝隙清晰可读）
    // =========================================================================

    private void emitCurrentPattern(long now, int w, int h, float loopBoost) {
        float spd = diffSpeedMul * loopBoost;
        float fireScale = diffFireMul / loopBoost;

        if (!inSpell) {
            emitNonSpell(phaseIdx, w, h, spd, fireScale);
        } else {
            emitSpellCard(phaseIdx, w, h, spd, fireScale);
        }
    }

    private void emitNonSpell(int idx, int w, int h, float spd, float fireScale) {
        switch (idx) {
            case 0: {
                // 非符 1：
                // EASY: 5/6路奇偶自机狙
                // NORMAL: 7/8路双速错位自机狙 + 周期星环
                // LUNATIC: 9/10路三速针扇 + 左右翼使魔斜弧 + 旋转星环
                // EXTRA: 额外加入边墙一次反射粉红折返帘
                // SPECIAL: 13路加速针扇 + 双向反射符札 + 反旋星环 + 自机大玉
                long interval = Math.max(250L, (long) (620 * fireScale));
                if (patternAcc >= interval) {
                    patternAcc = 0;
                    patternStep++;
                    boolean odd = (patternStep % 2 == 1);
                    int ways = (difficulty == DIFF_EASY) ? (odd ? 5 : 6)
                            : (difficulty == DIFF_NORMAL ? (odd ? 7 : 8)
                            : (difficulty == DIFF_LUNATIC ? (odd ? 9 : 10)
                            : (difficulty == DIFF_EXTRA ? (odd ? 11 : 12) : (odd ? 13 : 14))));
                    float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                    float stepAng = (difficulty >= DIFF_LUNATIC) ? 0.125f : 0.155f;
                    int col = odd ? 0xFFFF6B9A : 0xFF7CF2D8;
                    int layers = (difficulty == DIFF_EASY) ? 1 : (difficulty == DIFF_NORMAL ? 2 : 3);
                    for (int lv = 0; lv < layers; lv++) {
                        float vBase = (4.7f - lv * 0.85f) * spd;
                        float sMul = (difficulty == DIFF_SPECIAL && lv == 0) ? 1.014f : 1.0f;
                        for (int i = 0; i < ways; i++) {
                            float ang = aim + (i - (ways - 1) / 2f) * stepAng + (lv == 1 ? 0.03f : 0f);
                            addShotEx(bossX, bossY, (float) Math.cos(ang) * vBase,
                                    (float) Math.sin(ang) * vBase,
                                    1.95f * PX, col, B_RICE, 0f, true,
                                    sMul, 2.2f, 9.5f * spd, 0f, 0);
                        }
                    }
                    // NORMAL+: 周期旋转星环，打破单调左右扭
                    if (difficulty >= DIFF_NORMAL && patternStep % (difficulty >= DIFF_EXTRA ? 2 : 3) == 0) {
                        patternAngle += 0.31f;
                        int ring = 10 + Math.max(0, diffWaysDelta) * 2;
                        float dir = (patternStep % 2 == 0) ? 1f : -1f;
                        for (int i = 0; i < ring; i++) {
                            float a = patternAngle + (float) (Math.PI * 2 * i / ring);
                            addShot(bossX, bossY, (float) Math.cos(a) * 3.1f * spd,
                                    (float) Math.sin(a) * 3.1f * spd,
                                    2.05f * PX, 0xFFFFD166, B_STAR,
                                    difficulty >= DIFF_LUNATIC ? 0.0045f * dir : 0f, true);
                        }
                    }
                    // LUNATIC+: 左右侧翼猫铃使魔向内收束符札弧
                    if (difficulty >= DIFF_LUNATIC) {
                        float fx1 = Math.max(48f, bossX - 135f);
                        float fx2 = Math.min(w - 48f, bossX + 135f);
                        int sideWays = (difficulty == DIFF_SPECIAL) ? 4 : 3;
                        for (int k = 0; k < sideWays; k++) {
                            float aL = (float) (Math.PI * 0.36) + k * 0.16f;
                            float aR = (float) (Math.PI * 0.64) - k * 0.16f;
                            addShotEx(fx1, bossY + 14f, (float) Math.cos(aL) * 3.6f * spd,
                                    (float) Math.sin(aL) * 3.6f * spd,
                                    1.95f * PX, 0xFFC08CFF, B_TALISMAN, 0.0032f, true,
                                    1f, 0f, 0f, 0f, difficulty >= DIFF_EXTRA ? 1 : 0);
                            addShotEx(fx2, bossY + 14f, (float) Math.cos(aR) * 3.6f * spd,
                                    (float) Math.sin(aR) * 3.6f * spd,
                                    1.95f * PX, 0xFF60A5FA, B_TALISMAN, -0.0032f, true,
                                    1f, 0f, 0f, 0f, difficulty >= DIFF_EXTRA ? 1 : 0);
                        }
                    }
                    // SPECIAL: 每 3 拍加一发高速不可消金玉压迫走位
                    if (difficulty == DIFF_SPECIAL && patternStep % 3 == 0) {
                        addShot(bossX, bossY, (float) Math.cos(aim) * 5.2f * spd,
                                (float) Math.sin(aim) * 5.2f * spd,
                                3.0f * PX, 0xFFFFD166, B_ORB, 0f, false);
                    }
                }
                break;
            }
            case 1: {
                // 非符 2：
                // EASY: 单层旋转星环 + 3路自机中玉
                // NORMAL: 双层正反曲率星环 + 5路自机中玉
                // LUNATIC: 三层曼陀罗星轮 + 加速7路米粒针狙 + 边墙折返符札
                // EXTRA/SPECIAL: 四层交错星涡 + 悬停蓄力自机金玉 + 高密扇狙
                long interval = Math.max(155L, (long) (380 * fireScale));
                if (patternAcc >= interval) {
                    patternAcc = 0;
                    patternStep++;
                    patternAngle += 0.25f;
                    patternAngle2 -= 0.21f;
                    int ring = (difficulty == DIFF_EASY) ? 10 : (12 + Math.max(0, diffWaysDelta) * 2);
                    for (int i = 0; i < ring; i++) {
                        float ang = patternAngle + (float) (Math.PI * 2 * i / ring);
                        addShot(bossX, bossY, (float) Math.cos(ang) * 3.4f * spd,
                                (float) Math.sin(ang) * 3.4f * spd,
                                2.05f * PX, 0xFF7CF2D8, B_STAR,
                                difficulty >= DIFF_NORMAL ? 0.0042f : 0f, true);
                    }
                    // NORMAL+: 内层反旋弯曲紫星环
                    if (difficulty >= DIFF_NORMAL) {
                        int inner = Math.max(8, ring - 2);
                        for (int i = 0; i < inner; i++) {
                            float ang = patternAngle2 + (float) (Math.PI * 2 * i / inner);
                            addShot(bossX, bossY, (float) Math.cos(ang) * 2.55f * spd,
                                    (float) Math.sin(ang) * 2.55f * spd,
                                    1.95f * PX, 0xFFC08CFF, B_RICE, -0.0048f, true);
                        }
                    }
                    // LUNATIC+: 每 2 拍加速自机米粒针扇 + 边墙反射弯札
                    if (difficulty >= DIFF_LUNATIC && patternStep % 2 == 0) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        int fan = (difficulty == DIFF_SPECIAL) ? 9 : 7;
                        for (int k = 0; k < fan; k++) {
                            float a = aim + (k - (fan - 1) / 2f) * 0.135f;
                            addShotEx(bossX, bossY, (float) Math.cos(a) * 2.8f * spd,
                                    (float) Math.sin(a) * 2.8f * spd,
                                    1.9f * PX, 0xFFFF6B9A, B_RICE, 0f, true,
                                    1.018f, 2.5f, 8.6f * spd, 0f, 0);
                        }
                        if (difficulty >= DIFF_EXTRA) {
                            // 悬停蓄力绽放的 5 颗金星玉环
                            for (int m = -2; m <= 2; m++) {
                                float a = aim + m * 0.24f;
                                float sx = bossX + (float) Math.cos(a) * 76f;
                                float sy = bossY + (float) Math.sin(a) * 76f;
                                addShotEx(sx, sy, (float) Math.cos(a) * 4.4f * spd,
                                        (float) Math.sin(a) * 4.4f * spd,
                                        2.5f * PX, 0xFFFFD166, B_ORB, 0f, false,
                                        1.012f, 2.5f, 8.0f * spd, 380f, 0);
                            }
                        }
                    } else if (patternStep % 3 == 0) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        int half = (difficulty >= DIFF_NORMAL) ? 2 : 1;
                        for (int k = -half; k <= half; k++) {
                            float ang = aim + k * 0.20f;
                            addShot(bossX, bossY, (float) Math.cos(ang) * 4.6f * spd,
                                    (float) Math.sin(ang) * 4.6f * spd,
                                    2.5f * PX, 0xFFFFD166, B_ORB, 0f, false);
                        }
                    }
                }
                break;
            }
            case 2: {
                // 非符 3：
                // EASY: 2只使魔4向直飞符札
                // NORMAL: 2只使魔6向曲线符札 + 本体5路自机星狙
                // LUNATIC: 4只环绕猫铃使魔高密交错弧 + 加速金星狙
                // EXTRA/SPECIAL: 4使魔反射星帘 + 预告交叉封边激光
                long interval = Math.max(135L, (long) (320 * fireScale));
                if (patternAcc >= interval) {
                    patternAcc = 0;
                    patternStep++;
                    patternAngle += 0.31f;
                    int famCount = (difficulty >= DIFF_LUNATIC) ? 4 : 2;
                    int arms = (difficulty == DIFF_EASY) ? 4
                            : (difficulty == DIFF_NORMAL ? 6
                            : (difficulty == DIFF_LUNATIC ? 6 : (difficulty == DIFF_EXTRA ? 7 : 8)));
                    for (int f = 0; f < famCount; f++) {
                        float fx, fy;
                        if (famCount == 2) {
                            fx = bossX + (f == 0 ? -115f : 115f);
                            fy = bossY + 18f;
                        } else {
                            float fa = famBossAngle + (float) (Math.PI * 2 * f / famCount);
                            fx = bossX + (float) Math.cos(fa) * 128f;
                            fy = bossY + (float) Math.sin(fa) * 56f;
                        }
                        float dir = (f % 2 == 0) ? 1f : -1f;
                        int col = (f % 2 == 0) ? 0xFFFFD166 : 0xFFC08CFF;
                        float curve = (difficulty >= DIFF_NORMAL) ? (0.0042f * dir) : 0f;
                        int bounce = (difficulty >= DIFF_EXTRA && f < 2 && patternStep % 2 == 0) ? 1 : 0;
                        for (int a = 0; a < arms; a++) {
                            float ang = patternAngle * dir + (float) (Math.PI * 2 * a / arms);
                            addShotEx(fx, fy, (float) Math.cos(ang) * 3.5f * spd,
                                    (float) Math.sin(ang) * 3.5f * spd,
                                    1.95f * PX, col, B_TALISMAN, curve, true,
                                    1f, 0f, 0f, 0f, bounce);
                        }
                    }
                    // NORMAL+: 本体加放自机加速星簇
                    if (difficulty >= DIFF_NORMAL && patternStep % 3 == 0) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        int sWays = (difficulty >= DIFF_LUNATIC) ? 7 : 5;
                        for (int k = 0; k < sWays; k++) {
                            float a = aim + (k - (sWays - 1) / 2f) * 0.16f;
                            addShotEx(bossX, bossY, (float) Math.cos(a) * 3.0f * spd,
                                    (float) Math.sin(a) * 3.0f * spd,
                                    2.1f * PX, 0xFF7CF2D8, B_STAR, 0f, true,
                                    difficulty >= DIFF_LUNATIC ? 1.016f : 1f, 2.5f, 8.5f * spd, 0f, 0);
                        }
                    }
                    // EXTRA/SPECIAL: 周期预告双/三束交叉激光
                    if (difficulty >= DIFF_EXTRA && patternStep % 9 == 0) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        lasers.add(new LaserWarn(bossX, bossY, aim - 0.22f, 840f, 0xFFFFD166));
                        lasers.add(new LaserWarn(bossX, bossY, aim + 0.22f, 840f, 0xFF7CF2D8));
                        if (difficulty == DIFF_SPECIAL) {
                            lasers.add(new LaserWarn(bossX, bossY, aim, 900f, 0xFFFF6B9A));
                        }
                    }
                }
                break;
            }
            case 3: {
                // 非符 4：
                // EASY: 单向摇摆斜阵
                // NORMAL: 正反双摆交叉菱格结界
                // LUNATIC: 三层高密交叉格 + 左右屏边反射结界针 + 自机符札刺
                // EXTRA/SPECIAL: 顶角对角斜网 + 周期交叉预告激光
                long interval = Math.max(125L, (long) (270 * fireScale));
                if (patternAcc >= interval) {
                    patternAcc = 0;
                    patternStep++;
                    float sway = (float) Math.sin(patternStep * 0.34f) * 0.48f;
                    int ways = (difficulty == DIFF_EASY) ? 6
                            : (difficulty == DIFF_NORMAL ? 8
                            : (difficulty == DIFF_LUNATIC ? 10 : (difficulty == DIFF_EXTRA ? 12 : 14)));
                    float spread = (difficulty >= DIFF_LUNATIC) ? 0.19f : 0.23f;
                    for (int i = 0; i < ways; i++) {
                        float ang1 = (float) (Math.PI * 0.5) + sway + (i - (ways - 1) / 2f) * spread;
                        addShot(bossX, bossY, (float) Math.cos(ang1) * 4.2f * spd,
                                (float) Math.sin(ang1) * 4.2f * spd,
                                1.95f * PX, 0xFFC08CFF, B_RICE, 0f, true);
                        // NORMAL+: 同时反向摇摆交织成菱格网
                        if (difficulty >= DIFF_NORMAL) {
                            float ang2 = (float) (Math.PI * 0.5) - sway + (i - (ways - 1) / 2f) * spread;
                            addShot(bossX, bossY, (float) Math.cos(ang2) * 3.4f * spd,
                                    (float) Math.sin(ang2) * 3.4f * spd,
                                    1.95f * PX, 0xFF60A5FA, B_RICE, 0f, true);
                        }
                    }
                    // LUNATIC+: 从左右上角射出对角反射符札网 + 自机 5 路突刺
                    if (difficulty >= DIFF_LUNATIC && patternStep % 3 == 0) {
                        for (int side = 0; side < 2; side++) {
                            float ex = (side == 0) ? 24f : (w - 24f);
                            float baseA = (side == 0) ? 0.62f : (float) (Math.PI - 0.62f);
                            int cWays = (difficulty == DIFF_SPECIAL) ? 5 : 3;
                            for (int k = 0; k < cWays; k++) {
                                float a = baseA + (k - (cWays - 1) / 2f) * 0.18f;
                                addShotEx(ex, 140f, (float) Math.cos(a) * 3.8f * spd,
                                        (float) Math.sin(a) * 3.8f * spd,
                                        1.95f * PX, side == 0 ? 0xFF7CF2D8 : 0xFFFF6B9A,
                                        B_TALISMAN, 0f, true, 1f, 0f, 0f, 0f, 1);
                            }
                        }
                    }
                    if (difficulty >= DIFF_EXTRA && patternStep % 8 == 0) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        lasers.add(new LaserWarn(bossX, bossY, aim - 0.18f, 820f, 0xFFC08CFF));
                        lasers.add(new LaserWarn(bossX, bossY, aim + 0.18f, 820f, 0xFF60A5FA));
                    }
                }
                break;
            }
            case 4: {
                // 非符 5：终战前奏
                // EASY: 4臂双螺旋
                // NORMAL: 6臂曲率双螺旋 + 12路星环脉冲
                // LUNATIC: 7臂三层反旋涡流（加速红米+曲率金星+紫札）+ 双使魔自机玉
                // EXTRA/SPECIAL: 8/9臂极密星涡 + 反射星波 + 预告夹击激光
                long interval = Math.max(92L, (long) (195 * fireScale));
                if (patternAcc >= interval) {
                    patternAcc = 0;
                    patternStep++;
                    patternAngle += 0.25f;
                    patternAngle2 -= 0.21f;
                    int arms = (difficulty == DIFF_EASY) ? 4
                            : (difficulty == DIFF_NORMAL ? 6
                            : (difficulty == DIFF_LUNATIC ? 7 : (difficulty == DIFF_EXTRA ? 8 : 9)));
                    for (int i = 0; i < arms; i++) {
                        float a1 = patternAngle + (float) (Math.PI * 2 * i / arms);
                        float a2 = patternAngle2 + (float) (Math.PI * 2 * i / arms);
                        addShotEx(bossX, bossY, (float) Math.cos(a1) * 4.0f * spd,
                                (float) Math.sin(a1) * 4.0f * spd,
                                1.9f * PX, 0xFFFF4D6D, B_RICE,
                                difficulty >= DIFF_NORMAL ? 0.0032f : 0f, true,
                                difficulty >= DIFF_LUNATIC ? 1.012f : 1f, 2.5f, 8.8f * spd, 0f, 0);
                        addShot(bossX, bossY, (float) Math.cos(a2) * 3.1f * spd,
                                (float) Math.sin(a2) * 3.1f * spd,
                                2.05f * PX, 0xFFFFD166, B_STAR,
                                difficulty >= DIFF_NORMAL ? -0.0038f : 0f, true);
                        // LUNATIC+: 第三层慢速紫符札内旋
                        if (difficulty >= DIFF_LUNATIC && patternStep % 2 == 0) {
                            float a3 = (patternAngle + patternAngle2) * 0.5f + (float) (Math.PI * 2 * i / arms);
                            addShotEx(bossX, bossY, (float) Math.cos(a3) * 2.65f * spd,
                                    (float) Math.sin(a3) * 2.65f * spd,
                                    1.95f * PX, 0xFFC08CFF, B_TALISMAN, 0.0052f, true,
                                    1f, 0f, 0f, 0f, difficulty >= DIFF_EXTRA ? 1 : 0);
                        }
                    }
                    if (difficulty >= DIFF_NORMAL && patternStep % 6 == 0) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        int burst = (difficulty >= DIFF_LUNATIC) ? 5 : 3;
                        for (int k = 0; k < burst; k++) {
                            float a = aim + (k - (burst - 1) / 2f) * 0.19f;
                            addShot(bossX, bossY, (float) Math.cos(a) * 4.3f * spd,
                                    (float) Math.sin(a) * 4.3f * spd,
                                    2.7f * PX, 0xFF7CF2D8, B_ORB, 0f, false);
                        }
                    }
                    if (difficulty >= DIFF_EXTRA && patternStep % 14 == 0) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        lasers.add(new LaserWarn(bossX, bossY, aim - 0.25f, 840f, 0xFFFF4D6D));
                        lasers.add(new LaserWarn(bossX, bossY, aim + 0.25f, 840f, 0xFFFFD166));
                    }
                }
                break;
            }
            case 5: {
                // 非符 6（EX/SP 专属）：东方番外高密双层旋转星轮 + 加速 7/9 路米粒狙 + 悬停花环
                long interval = Math.max(130L, (long) (255 * fireScale));
                if (patternAcc >= interval) {
                    patternAcc = 0;
                    patternStep++;
                    patternAngle += 0.25f;
                    patternAngle2 -= 0.19f;
                    int ring = (difficulty == DIFF_SPECIAL) ? 18 : 14;
                    for (int i = 0; i < ring; i++) {
                        float a = patternAngle + (float) (Math.PI * 2 * i / ring);
                        int col = (i % 2 == 0) ? 0xFFFB7185 : 0xFFC08CFF;
                        addShot(bossX, bossY, (float) Math.cos(a) * 3.7f * spd,
                                (float) Math.sin(a) * 3.7f * spd,
                                2.05f * PX, col, B_STAR, 0.004f, true);
                        if (patternStep % 2 == 0) {
                            float a2 = patternAngle2 + (float) (Math.PI * 2 * i / ring);
                            addShot(bossX, bossY, (float) Math.cos(a2) * 2.8f * spd,
                                    (float) Math.sin(a2) * 2.8f * spd,
                                    1.9f * PX, 0xFFFFD166, B_RICE, -0.0045f, true);
                        }
                    }
                    if (patternStep % 2 == 0) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        int half = (difficulty == DIFF_SPECIAL) ? 4 : 3;
                        for (int k = -half; k <= half; k++) {
                            float a = aim + k * 0.125f;
                            addShotEx(bossX, bossY, (float) Math.cos(a) * 3.4f * spd,
                                    (float) Math.sin(a) * 3.4f * spd,
                                    1.9f * PX, 0xFF7CF2D8, B_RICE, 0f, true,
                                    1.016f, 2.8f, 9.2f * spd, 0f, 0);
                        }
                    }
                }
                break;
            }
            default: {
                // 非符 7（EX/SP 终章前奏）：双层折返结界符札帘 + 悬停爆裂星环 + 预告激光
                long interval = Math.max(115L, (long) (220 * fireScale));
                if (patternAcc >= interval) {
                    patternAcc = 0;
                    patternStep++;
                    patternAngle += 0.24f;
                    patternAngle2 -= 0.24f;
                    int arms = (difficulty == DIFF_SPECIAL) ? 10 : 8;
                    for (int i = 0; i < arms; i++) {
                        float a1 = patternAngle + (float) (Math.PI * 2 * i / arms);
                        float a2 = patternAngle2 + (float) (Math.PI * 2 * i / arms);
                        addShotEx(bossX, bossY, (float) Math.cos(a1) * 4.1f * spd,
                                (float) Math.sin(a1) * 4.1f * spd,
                                2.0f * PX, 0xFFF59E0B, B_TALISMAN, 0.0045f, true,
                                1f, 0f, 0f, 0f, (i % 2 == 0) ? 1 : 0);
                        addShot(bossX, bossY, (float) Math.cos(a2) * 3.2f * spd,
                                (float) Math.sin(a2) * 3.2f * spd,
                                2.0f * PX, 0xFF7CF2D8, B_RICE, -0.0045f, true);
                    }
                    if (patternStep % 8 == 0) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        lasers.add(new LaserWarn(bossX, bossY, aim - 0.20f, 800f, 0xFFF59E0B));
                        lasers.add(new LaserWarn(bossX, bossY, aim + 0.20f, 800f, 0xFF7CF2D8));
                    }
                }
                break;
            }
        }
    }

    private void emitSpellCard(int idx, int w, int h, float spd, float fireScale) {
        switch (idx) {
            case 0: {
                // 符卡 1：猫符「深夜加班的双螺旋」
                // EASY: 3臂正反呼吸双螺旋 + 单发金玉
                // NORMAL: 5臂呼吸双螺旋 + 外层曲率星瓣 + 3连金玉
                // LUNATIC: 6臂三重螺旋（粉+青+加速紫内旋）+ 悬停绽放猫爪星弧 + 5连金玉
                // EXTRA: 7臂高密双旋 + 边墙反射霓虹札流 + 双束预告激光
                // SPECIAL: 8臂极密三螺旋 + 双使魔辅旋 + 悬停爆裂星环 + 3束扇形激光
                long interval = Math.max(76L, (long) (145 * fireScale));
                if (patternAcc >= interval) {
                    patternAcc = 0;
                    patternStep++;
                    float breathe = (float) Math.sin(patternStep * 0.09f);
                    patternAngle += 0.21f + 0.15f * breathe;
                    patternAngle2 -= 0.21f - 0.15f * breathe;
                    int arms = (difficulty == DIFF_EASY) ? 3
                            : (difficulty == DIFF_NORMAL ? 5
                            : (difficulty == DIFF_LUNATIC ? 6 : (difficulty == DIFF_EXTRA ? 7 : 8)));
                    for (int a = 0; a < arms; a++) {
                        float a1 = patternAngle + (float) (Math.PI * 2 * a / arms);
                        float a2 = patternAngle2 + (float) (Math.PI * 2 * a / arms);
                        addShot(bossX, bossY, (float) Math.cos(a1) * 3.8f * spd,
                                (float) Math.sin(a1) * 3.8f * spd,
                                1.9f * PX, 0xFFFF6B9A, B_RICE,
                                difficulty >= DIFF_NORMAL ? 0.0028f : 0f, true);
                        addShot(bossX, bossY, (float) Math.cos(a2) * 3.1f * spd,
                                (float) Math.sin(a2) * 3.1f * spd,
                                1.9f * PX, 0xFF7CF2D8, B_RICE,
                                difficulty >= DIFF_NORMAL ? -0.0028f : 0f, true);
                        // LUNATIC+: 第三层加速紫星螺旋
                        if (difficulty >= DIFF_LUNATIC && patternStep % 2 == 0) {
                            float a3 = (a1 + a2) * 0.5f + breathe * 0.35f;
                            addShotEx(bossX, bossY, (float) Math.cos(a3) * 2.4f * spd,
                                    (float) Math.sin(a3) * 2.4f * spd,
                                    2.0f * PX, 0xFFC08CFF, B_STAR, 0.0042f, true,
                                    1.015f, 2.2f, 8.2f * spd, 0f, 0);
                        }
                    }
                    // NORMAL+: 外层曲率金星瓣 / 悬停绽放猫爪弧
                    if (difficulty >= DIFF_NORMAL && patternStep % 7 == 0) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        int half = (difficulty >= DIFF_LUNATIC) ? 2 : 1;
                        for (int k = -half; k <= half; k++) {
                            float ang = aim + k * 0.22f;
                            addShot(bossX, bossY, (float) Math.cos(ang) * 3.8f * spd,
                                    (float) Math.sin(ang) * 3.8f * spd,
                                    3.1f * PX, 0xFFFFD166, B_ORB, 0f, false);
                        }
                    } else if (difficulty == DIFF_EASY && patternStep % 10 == 0) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        addShot(bossX, bossY, (float) Math.cos(aim) * 3.4f * spd,
                                (float) Math.sin(aim) * 3.4f * spd,
                                3.3f * PX, 0xFFFFD166, B_ORB, 0f, false);
                    }
                    // LUNATIC+: 悬停蓄力绽放星弧（东方经典停顿弹！）
                    if (difficulty >= DIFF_LUNATIC && patternStep % 11 == 0) {
                        int bloom = (difficulty == DIFF_SPECIAL) ? 14 : 10;
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        for (int b = 0; b < bloom; b++) {
                            float a = aim + (b - (bloom - 1) / 2f) * 0.20f;
                            float bx = bossX + (float) Math.cos(a) * 105f;
                            float by = bossY + (float) Math.sin(a) * 105f;
                            addShotEx(bx, by, (float) Math.cos(a) * 4.5f * spd,
                                    (float) Math.sin(a) * 4.5f * spd,
                                    2.15f * PX, 0xFFFFD166, B_STAR, 0f, true,
                                    1.014f, 3.0f, 8.8f * spd, 420f, 0);
                        }
                    }
                    // EXTRA+: 左右边墙折返符札 + 预告激光
                    if (difficulty >= DIFF_EXTRA && patternStep % 14 == 0) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        lasers.add(new LaserWarn(bossX, bossY, aim - 0.24f, 840f, 0xFFFF6B9A));
                        lasers.add(new LaserWarn(bossX, bossY, aim + 0.24f, 840f, 0xFF7CF2D8));
                        if (difficulty == DIFF_SPECIAL) {
                            lasers.add(new LaserWarn(bossX, bossY, aim, 900f, 0xFFFFD166));
                        }
                        for (int s = 0; s < 2; s++) {
                            float sx = (s == 0) ? bossX - 130f : bossX + 130f;
                            float aBase = (s == 0) ? 0.55f : (float) (Math.PI - 0.55f);
                            for (int k = -1; k <= 1; k++) {
                                float ang = aBase + k * 0.16f;
                                addShotEx(sx, bossY + 12f, (float) Math.cos(ang) * 3.9f * spd,
                                        (float) Math.sin(ang) * 3.9f * spd,
                                        2.0f * PX, 0xFF7CF2D8, B_TALISMAN, 0f, true,
                                        1f, 0f, 0f, 0f, 1);
                            }
                        }
                    }
                }
                break;
            }
            case 1: {
                // 符卡 2：鲸梦「九重扇羽·月下折纸」— 真·多层妖妖梦蝶羽折扇！
                // EASY: 3层 7路直扇
                // NORMAL: 4层 11路变速扇 + 交替曲率蓝波
                // LUNATIC: 5层 13路蝶翼渐变扇 + 双侧翼内收弯弧 + 加速金星矛
                // EXTRA: 6层 15路密扇 + 边墙折返银青幕 + 悬停金玉花环
                // SPECIAL: 7层 17路真·九重曲率剃刀扇 + 双边折射交叉扇 + 双束锁位激光
                long interval = Math.max(360L, (long) (780 * fireScale));
                if (patternAcc >= interval) {
                    patternAcc = 0;
                    patternStep++;
                    float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                    int tiers = (difficulty == DIFF_EASY) ? 3
                            : (difficulty == DIFF_NORMAL ? 4
                            : (difficulty == DIFF_LUNATIC ? 5 : (difficulty == DIFF_EXTRA ? 6 : 7)));
                    int ways = (difficulty == DIFF_EASY) ? 7
                            : (difficulty == DIFF_NORMAL ? 11
                            : (difficulty == DIFF_LUNATIC ? 13 : (difficulty == DIFF_EXTRA ? 15 : 17)));
                    float offset = (patternStep % 2 == 0) ? 0f : 0.068f;
                    int[] palette = { 0xFF7CF2D8, 0xFF60A5FA, 0xFFC08CFF, 0xFFFF6B9A, 0xFFFFD166, 0xFF38BDF8, 0xFFF472B6 };
                    for (int tier = 0; tier < tiers; tier++) {
                        float v = (5.4f - tier * 0.44f) * spd;
                        float spread = 0.145f - tier * 0.008f;
                        float curve = (difficulty >= DIFF_SPECIAL) ? (tier % 2 == 0 ? 0.0024f : -0.0024f)
                                : (difficulty >= DIFF_NORMAL && tier == tiers - 1
                                ? ((patternStep % 2 == 0 ? 1f : -1f) * 0.0038f) : 0f);
                        int col = palette[tier % palette.length];
                        for (int i = 0; i < ways; i++) {
                            float ang = aim + offset + (i - (ways - 1) / 2f) * spread;
                            addShot(bossX, bossY, (float) Math.cos(ang) * v,
                                    (float) Math.sin(ang) * v,
                                    1.95f * PX, col, B_TALISMAN, curve, tier % 2 == 0);
                        }
                    }
                    // LUNATIC+: 左右蝶翼双侧副扇向内弯曲交织
                    if (difficulty >= DIFF_LUNATIC) {
                        int wingWays = (difficulty == DIFF_SPECIAL) ? 7 : 5;
                        for (int side = -1; side <= 1; side += 2) {
                            float wx = Math.max(40f, Math.min(w - 40f, bossX + side * 145f));
                            float baseA = (float) (Math.PI * 0.5) - side * 0.34f;
                            for (int k = 0; k < wingWays; k++) {
                                float a = baseA + (k - (wingWays - 1) / 2f) * 0.14f;
                                addShotEx(wx, bossY + 24f, (float) Math.cos(a) * 3.7f * spd,
                                        (float) Math.sin(a) * 3.7f * spd,
                                        1.9f * PX, side < 0 ? 0xFF7CF2D8 : 0xFFC08CFF,
                                        B_RICE, side * 0.0046f, true,
                                        1f, 0f, 0f, 0f, difficulty >= DIFF_EXTRA ? 1 : 0);
                            }
                        }
                    }
                    // EXTRA+: 悬停蓄力月光金玉环
                    if (difficulty >= DIFF_EXTRA && patternStep % 2 == 0) {
                        int orbs = (difficulty == DIFF_SPECIAL) ? 10 : 8;
                        for (int o = 0; o < orbs; o++) {
                            float a = aim + (float) (Math.PI * 2 * o / orbs);
                            float ox = bossX + (float) Math.cos(a) * 92f;
                            float oy = bossY + (float) Math.sin(a) * 92f;
                            addShotEx(ox, oy, (float) Math.cos(a) * 3.6f * spd,
                                    (float) Math.sin(a) * 3.6f * spd,
                                    2.7f * PX, 0xFFFFD166, B_ORB, 0f, false,
                                    1.012f, 2.5f, 7.6f * spd, 460f, 0);
                        }
                    }
                    // SPECIAL: 双束夹击预告激光
                    if (difficulty == DIFF_SPECIAL && patternStep % 3 == 0) {
                        lasers.add(new LaserWarn(bossX, bossY, aim - 0.28f, 860f, 0xFF7CF2D8));
                        lasers.add(new LaserWarn(bossX, bossY, aim + 0.28f, 860f, 0xFFFF6B9A));
                    }
                }
                break;
            }
            case 2: {
                // 符卡 3：星符「星尘猫爪·三连星环」— 真·三连同心弯星环 + 立体猫爪大玉阵！
                // EASY: 单层 10 星弧环 + 3 路金玉
                // NORMAL: 双层正反同心星环（14星×2）+ 5 路星玉簇
                // LUNATIC: 真·三连同心星环（外直+中顺弯+内逆弯）+ 5点猫爪玉（1掌心+4爪趾）+ 顶部飘落星尘
                // EXTRA: 三连 18 星环 + 悬停爆裂星簇 + 双束扫射预告激光
                // SPECIAL: 四连极密星环 + 三连猫爪玉 + 反射流星雨 + 三束星光十字激光
                long interval = Math.max(255L, (long) (540 * fireScale));
                if (patternAcc >= interval) {
                    patternAcc = 0;
                    patternStep++;
                    int ring = (difficulty == DIFF_EASY) ? 10
                            : (difficulty == DIFF_NORMAL ? 14
                            : (difficulty == DIFF_LUNATIC ? 16 : (difficulty == DIFF_EXTRA ? 18 : 20)));
                    float dir = (patternStep % 2 == 0) ? 1f : -1f;
                    int col1 = (patternStep % 3 == 0) ? 0xFFFFD166 : (patternStep % 3 == 1 ? 0xFF7CF2D8 : 0xFFFF6B9A);
                    int col2 = (patternStep % 3 == 0) ? 0xFFC08CFF : (patternStep % 3 == 1 ? 0xFFFFD166 : 0xFF60A5FA);
                    patternAngle += 0.21f * dir;
                    // 第 1 环：主弧线星环
                    for (int i = 0; i < ring; i++) {
                        float ang = patternAngle + (float) (Math.PI * 2 * i / ring);
                        addShot(bossX, bossY,
                                (float) Math.cos(ang) * 3.8f * spd,
                                (float) Math.sin(ang) * 3.8f * spd,
                                2.15f * PX, col1, B_STAR, 0.0072f * dir, true);
                    }
                    // NORMAL+: 第 2 环反旋同心星环
                    if (difficulty >= DIFF_NORMAL) {
                        for (int i = 0; i < ring; i++) {
                            float ang = -patternAngle + (float) (Math.PI * 2 * i / ring) + 0.12f;
                            addShot(bossX, bossY,
                                    (float) Math.cos(ang) * 3.0f * spd,
                                    (float) Math.sin(ang) * 3.0f * spd,
                                    2.0f * PX, col2, B_STAR, -0.0064f * dir, true);
                        }
                    }
                    // LUNATIC+: 第 3 环高速直线星矛（构成真·三连星环！）+ 顶部流星雨
                    if (difficulty >= DIFF_LUNATIC) {
                        int fastRing = (difficulty == DIFF_SPECIAL) ? 16 : 12;
                        for (int i = 0; i < fastRing; i++) {
                            float ang = patternAngle * 1.4f + (float) (Math.PI * 2 * i / fastRing);
                            addShotEx(bossX, bossY,
                                    (float) Math.cos(ang) * 2.5f * spd,
                                    (float) Math.sin(ang) * 2.5f * spd,
                                    1.95f * PX, 0xFFFFF0A6, B_RICE, 0f, true,
                                    1.016f, 2.4f, 8.6f * spd, 0f, 0);
                        }
                        // 顶部飘落星尘（SP 可边墙反射）
                        int rain = (difficulty == DIFF_SPECIAL) ? 5 : 3;
                        for (int r = 0; r < rain; r++) {
                            float rx = 36f + rnd.nextFloat() * Math.max(40f, w - 72f);
                            float rvx = (rnd.nextFloat() - 0.5f) * 2.4f * spd;
                            addShotEx(rx, 96f, rvx, (2.6f + rnd.nextFloat() * 1.4f) * spd,
                                    2.05f * PX, 0xFFFFD166, B_STAR, 0f, true,
                                    1f, 0f, 0f, 0f, difficulty == DIFF_SPECIAL ? 1 : 0);
                        }
                    }
                    // 猫爪自机大玉阵：EASY 3连 / NORMAL 5连 / LUNATIC+ 立体猫爪（1大掌心+4爪趾）
                    if (patternStep % (difficulty >= DIFF_LUNATIC ? 2 : 3) == 0) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        if (difficulty >= DIFF_LUNATIC) {
                            // 掌心大玉
                            addShot(bossX, bossY, (float) Math.cos(aim) * 4.2f * spd,
                                    (float) Math.sin(aim) * 4.2f * spd,
                                    3.4f * PX, 0xFFFF6B9A, B_ORB, 0f, false);
                            // 4 枚前伸猫爪趾玉
                            float[] toeOff = { -0.24f, -0.09f, 0.09f, 0.24f };
                            float[] toeSpd = { 4.8f, 5.3f, 5.3f, 4.8f };
                            for (int t = 0; t < 4; t++) {
                                float a = aim + toeOff[t];
                                addShot(bossX, bossY, (float) Math.cos(a) * toeSpd[t] * spd,
                                        (float) Math.sin(a) * toeSpd[t] * spd,
                                        2.55f * PX, 0xFFFFD166, B_ORB, 0f, false);
                            }
                        } else {
                            int half = (difficulty >= DIFF_NORMAL) ? 2 : 1;
                            for (int k = -half; k <= half; k++) {
                                float a = aim + k * 0.17f;
                                addShot(bossX, bossY, (float) Math.cos(a) * 4.9f * spd,
                                        (float) Math.sin(a) * 4.9f * spd,
                                        2.8f * PX, 0xFFFFD166, B_ORB, 0f, false);
                            }
                        }
                    }
                    // EXTRA+: 悬停绽放星花 + 预告激光
                    if (difficulty >= DIFF_EXTRA && patternStep % 4 == 0) {
                        float fx = w * (0.22f + rnd.nextFloat() * 0.56f);
                        float fy = bossY + 110f + rnd.nextFloat() * 140f;
                        int petals = (difficulty == DIFF_SPECIAL) ? 10 : 8;
                        for (int p = 0; p < petals; p++) {
                            float a = (float) (Math.PI * 2 * p / petals);
                            addShotEx(fx, fy, (float) Math.cos(a) * 3.4f * spd,
                                    (float) Math.sin(a) * 3.4f * spd,
                                    2.05f * PX, 0xFF7CF2D8, B_STAR, 0.003f, true,
                                    1f, 0f, 0f, 480f, 0);
                        }
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        lasers.add(new LaserWarn(bossX, bossY, aim - 0.25f, 840f, 0xFFFFD166));
                        lasers.add(new LaserWarn(bossX, bossY, aim + 0.25f, 840f, 0xFFFF6B9A));
                        if (difficulty == DIFF_SPECIAL) {
                            lasers.add(new LaserWarn(bossX, bossY, aim, 900f, 0xFF7CF2D8));
                        }
                    }
                }
                break;
            }
            case 3: {
                // 符卡 4：境符「像素结界·霓虹织网」— 真·紫妈动与静之境界！
                // EASY: 单层2格宽缝幕墙 + 双束激光
                // NORMAL: 双层错缝下降幕墙 + 单侧横飞结界米粒 + 双束激光
                // LUNATIC: 双层高密幕墙 + 左右双边相向横飞结界网 + 3束激光 + 守缝金玉
                // EXTRA: 纵横双向结界 + 悬停霓虹牢笼弹 + 4束交叉激光
                // SPECIAL: 双层斜切幕墙 + 双向横飞网 + 边墙折返斜札 + 5束扇激光+水平扫激光
                long interval = Math.max(440L, (long) (940 * fireScale));
                if (patternAcc >= interval) {
                    patternAcc = 0;
                    patternStep++;
                    int cols = (difficulty == DIFF_EASY) ? 10
                            : (difficulty == DIFF_NORMAL ? 13
                            : (difficulty == DIFF_LUNATIC ? 16 : (difficulty == DIFF_EXTRA ? 18 : 20)));
                    int gapWidth = (difficulty >= DIFF_LUNATIC) ? 2 : 2;
                    int gap = 1 + rnd.nextInt(Math.max(2, cols - gapWidth - 1));
                    float stepX = w / (float) cols;
                    int wallCol = (patternStep % 2 == 0) ? 0xFFC08CFF : 0xFF60A5FA;
                    float drift = (patternStep % 2 == 0 ? 0.35f : -0.35f) * spd;
                    for (int i = 0; i < cols; i++) {
                        if (i >= gap && i < gap + gapWidth) continue;
                        addShot(stepX * (i + 0.5f), 108f, drift, 3.2f * spd,
                                2.0f * PX, wallCol, B_TALISMAN, 0f, true);
                    }
                    // NORMAL+: 第二层错位慢速幕墙（不同安全通道，必须蛇形穿插！）
                    if (difficulty >= DIFF_NORMAL) {
                        int gap2 = (gap + cols / 2) % Math.max(3, cols - 2);
                        for (int i = 0; i < cols; i++) {
                            if (i >= gap2 && i < gap2 + 2) continue;
                            addShot(stepX * (i + 0.5f), 108f, -drift * 0.8f, 2.35f * spd,
                                    1.9f * PX, 0xFF7CF2D8, B_RICE, 0f, true);
                        }
                        // 横向边墙穿梭结界（NORMAL 单侧 / LUNATIC+ 左右双向对穿！）
                        int rows = (difficulty >= DIFF_EXTRA) ? 5 : (difficulty >= DIFF_LUNATIC ? 4 : 3);
                        float topY = Math.max(240f, h * 0.30f);
                        float spanY = Math.max(260f, h * 0.56f);
                        boolean fromLeft = (patternStep % 2 == 0);
                        for (int r = 0; r < rows; r++) {
                            float ry = topY + spanY * (r + 0.5f) / rows;
                            if (fromLeft || difficulty >= DIFF_LUNATIC) {
                                addShot(18f, ry, 2.75f * spd, 0.25f * spd,
                                        1.95f * PX, 0xFFFF6B9A, B_RICE, 0f, true);
                            }
                            if (!fromLeft || difficulty >= DIFF_LUNATIC) {
                                addShot(w - 18f, ry + 32f, -2.75f * spd, 0.25f * spd,
                                        1.95f * PX, 0xFF7CF2D8, B_RICE, 0f, true);
                            }
                        }
                    }
                    // LUNATIC+: 守缝金玉（防一直呆在缝隙里不动）
                    if (difficulty >= DIFF_LUNATIC) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        for (int k = -1; k <= 1; k++) {
                            float a = aim + k * 0.25f;
                            addShot(bossX, bossY, (float) Math.cos(a) * 3.8f * spd,
                                    (float) Math.sin(a) * 3.8f * spd,
                                    2.7f * PX, 0xFFFFD166, B_ORB, 0f, false);
                        }
                    }
                    // EXTRA+: 悬停中场霓虹结界晶簇
                    if (difficulty >= DIFF_EXTRA && patternStep % 2 == 0) {
                        float cx = w * (0.25f + (patternStep % 3) * 0.25f);
                        float cy = h * 0.44f;
                        int cage = (difficulty == DIFF_SPECIAL) ? 12 : 8;
                        for (int c = 0; c < cage; c++) {
                            float a = (float) (Math.PI * 2 * c / cage);
                            addShotEx(cx + (float) Math.cos(a) * 56f, cy + (float) Math.sin(a) * 56f,
                                    (float) Math.cos(a) * 3.2f * spd, (float) Math.sin(a) * 3.2f * spd,
                                    2.0f * PX, 0xFFFFD166, B_TALISMAN, 0f, true,
                                    1f, 0f, 0f, 520f, difficulty == DIFF_SPECIAL ? 1 : 0);
                        }
                    }
                    // 预告激光（随难度逐级升级为激光牢笼）
                    if (patternStep % 2 == 0 || difficulty == DIFF_SPECIAL) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        lasers.add(new LaserWarn(bossX, bossY, aim - 0.20f, 840f, 0xFFFF6B9A));
                        lasers.add(new LaserWarn(bossX, bossY, aim + 0.20f, 840f, 0xFF7CF2D8));
                        if (difficulty >= DIFF_LUNATIC) {
                            lasers.add(new LaserWarn(bossX, bossY, aim, 900f, 0xFFFFD166));
                        }
                        if (difficulty >= DIFF_EXTRA) {
                            // 横向水平封位激光（高可读预告）
                            float ly = Math.max(h * 0.36f, Math.min(h * 0.82f, playerY));
                            boolean leftSide = (patternStep % 2 == 0);
                            lasers.add(new LaserWarn(leftSide ? 12f : w - 12f, ly,
                                    leftSide ? 0f : (float) Math.PI, 950f, 0xFFC08CFF));
                        }
                        if (difficulty == DIFF_SPECIAL) {
                            lasers.add(new LaserWarn(bossX, bossY, aim - 0.38f, 940f, 0xFFC08CFF));
                            lasers.add(new LaserWarn(bossX, bossY, aim + 0.38f, 940f, 0xFFC08CFF));
                        }
                    }
                }
                break;
            }
            case 4: {
                // 符卡 5：终符「西方幻想·若依的终焉猫猫阵」— 万花筒终幕！
                // EASY: 5瓣单层花瓣 + 2使魔慢玉
                // NORMAL: 7瓣双层反旋万花筒 + 2使魔7玉环 + 16向星爆
                // LUNATIC: 8瓣加速红米+反曲紫札 + 3使魔9玉阵 + 悬停金星环 + 双束激光
                // EXTRA: 10瓣彩阵 + 4使魔交替玉/弯星 + 边墙折返流 + 3束激光
                // SPECIAL: 12瓣极密猫猫幻想阵 + 4使魔 + 悬停满圆绽放 + 4束十字激光 + 自机加速核心矛
                long interval = Math.max(80L, (long) (160 * fireScale));
                if (patternAcc >= interval) {
                    patternAcc = 0;
                    patternStep++;
                    patternAngle += 0.19f;
                    patternAngle2 -= 0.15f;
                    int petals = (difficulty == DIFF_EASY) ? 5
                            : (difficulty == DIFF_NORMAL ? 7
                            : (difficulty == DIFF_LUNATIC ? 8 : (difficulty == DIFF_EXTRA ? 10 : 12)));
                    float wave = (float) Math.sin(patternStep * 0.16f) * 0.44f;
                    for (int p = 0; p < petals; p++) {
                        float a = patternAngle + (float) (Math.PI * 2 * p / petals) + wave;
                        int c = (p % 2 == 0) ? 0xFFFF4D6D : 0xFFC08CFF;
                        addShotEx(bossX, bossY, (float) Math.cos(a) * 3.85f * spd,
                                (float) Math.sin(a) * 3.85f * spd,
                                1.9f * PX, c, B_RICE, 0.0048f * (p % 2 == 0 ? 1 : -1), true,
                                difficulty >= DIFF_LUNATIC ? 1.010f : 1f, 2.6f, 8.6f * spd, 0f, 0);
                        // NORMAL+: 第二层反向缓慢紫青符札花瓣
                        if (difficulty >= DIFF_NORMAL && patternStep % 2 == 0) {
                            float a2 = patternAngle2 + (float) (Math.PI * 2 * p / petals) - wave * 0.7f;
                            addShotEx(bossX, bossY, (float) Math.cos(a2) * 2.85f * spd,
                                    (float) Math.sin(a2) * 2.85f * spd,
                                    1.95f * PX, (p % 2 == 0) ? 0xFF7CF2D8 : 0xFFFFD166,
                                    B_TALISMAN, -0.0042f * (p % 2 == 0 ? 1 : -1), true,
                                    1f, 0f, 0f, 0f, (difficulty >= DIFF_EXTRA && p % 3 == 0) ? 1 : 0);
                        }
                    }
                    // 环绕猫铃使魔释放发光大玉/星环阵（EASY/NORMAL 2只, LUNATIC 3只, EX/SP 4只）
                    if (patternStep % (difficulty >= DIFF_EXTRA ? 5 : 6) == 0) {
                        int famN = (difficulty >= DIFF_EXTRA) ? 4 : (difficulty == DIFF_LUNATIC ? 3 : 2);
                        int sub = (difficulty == DIFF_EASY) ? 4
                                : (difficulty == DIFF_NORMAL ? 6
                                : (difficulty == DIFF_LUNATIC ? 8 : (difficulty == DIFF_EXTRA ? 9 : 10)));
                        for (int f = 0; f < famN; f++) {
                            float fa = famBossAngle + (float) (Math.PI * 2 * f / famN);
                            float fx = bossX + (float) Math.cos(fa) * 124f;
                            float fy = bossY + (float) Math.sin(fa) * 56f;
                            boolean starWave = (difficulty >= DIFF_EXTRA && f % 2 == 1);
                            for (int j = 0; j < sub; j++) {
                                float ang = fa + (float) (Math.PI * 2 * j / sub);
                                addShot(fx, fy, (float) Math.cos(ang) * (starWave ? 3.2f : 2.65f) * spd,
                                        (float) Math.sin(ang) * (starWave ? 3.2f : 2.65f) * spd,
                                        (starWave ? 2.1f : 2.9f) * PX,
                                        f % 2 == 0 ? 0xFFFFD166 : 0xFF7CF2D8,
                                        starWave ? B_STAR : B_ORB,
                                        starWave ? 0.004f : 0f, starWave);
                            }
                        }
                    }
                    // LUNATIC+: 悬停蓄力满圆星光绽放 + 预告激光
                    if (difficulty >= DIFF_LUNATIC && patternStep % 14 == 0) {
                        int bloom = (difficulty == DIFF_SPECIAL) ? 18 : 12;
                        for (int b = 0; b < bloom; b++) {
                            float a = patternAngle + (float) (Math.PI * 2 * b / bloom);
                            float bx = bossX + (float) Math.cos(a) * 110f;
                            float by = bossY + (float) Math.sin(a) * 110f;
                            addShotEx(bx, by, (float) Math.cos(a) * 4.2f * spd,
                                    (float) Math.sin(a) * 4.2f * spd,
                                    2.1f * PX, 0xFFFFD166, B_STAR, 0f, true,
                                    1.012f, 2.5f, 8.6f * spd, 460f, 0);
                        }
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        lasers.add(new LaserWarn(bossX, bossY, aim - 0.24f, 860f, 0xFFFF4D6D));
                        lasers.add(new LaserWarn(bossX, bossY, aim + 0.24f, 860f, 0xFF7CF2D8));
                        if (difficulty >= DIFF_EXTRA) {
                            lasers.add(new LaserWarn(bossX, bossY, aim, 920f, 0xFFFFD166));
                        }
                        if (difficulty == DIFF_SPECIAL) {
                            lasers.add(new LaserWarn(bossX, bossY, aim - 0.44f, 940f, 0xFFC08CFF));
                            lasers.add(new LaserWarn(bossX, bossY, aim + 0.44f, 940f, 0xFFC08CFF));
                        }
                    }
                }
                break;
            }
            case 5: {
                // 符卡 6（EX/SP 专属）：禁忌「四重猫影·红魔分身阵」— 四分身多弹型交错齐射 + 反射红刃！
                long interval = Math.max(290L, (long) (540 * fireScale));
                if (patternAcc >= interval) {
                    patternAcc = 0;
                    patternStep++;
                    float[] cloneXs = { w * 0.16f, w * 0.38f, w * 0.62f, w * 0.84f };
                    float cloneY = bossY + 26f;
                    int mode = patternStep % 3;
                    int ways = (difficulty == DIFF_SPECIAL) ? 7 : 5;
                    for (int ci = 0; ci < 4; ci++) {
                        boolean active = (mode == 2) || (mode == 0 && (ci == 0 || ci == 3))
                                || (mode == 1 && (ci == 1 || ci == 2));
                        if (!active) continue;
                        float cx = cloneXs[ci];
                        float aim = (float) Math.atan2(playerY - cloneY, playerX - cx);
                        int col = (ci % 2 == 0) ? 0xFFFB7185 : 0xFF7CF2D8;
                        int bType = (mode == 2) ? B_TALISMAN : B_RICE;
                        for (int k = 0; k < ways; k++) {
                            float ang = aim + (k - (ways - 1) / 2f) * 0.17f;
                            addShotEx(cx, cloneY,
                                    (float) Math.cos(ang) * 3.85f * spd,
                                    (float) Math.sin(ang) * 3.85f * spd,
                                    1.95f * PX, col, bType,
                                    mode == 2 ? (ci < 2 ? 0.0028f : -0.0028f) : 0f, true,
                                    difficulty == DIFF_SPECIAL ? 1.010f : 1f, 2.5f, 9.0f * spd, 0f,
                                    (mode == 0 && (k == 0 || k == ways - 1)) ? 1 : 0);
                        }
                    }
                    // 本体每 2 拍发射 3 路（SP 5 路）悬停蓄力红魔金玉
                    if (patternStep % 2 == 0) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        int half = (difficulty == DIFF_SPECIAL) ? 2 : 1;
                        for (int k = -half; k <= half; k++) {
                            float a = aim + k * 0.22f;
                            addShotEx(bossX, bossY, (float) Math.cos(a) * 3.4f * spd,
                                    (float) Math.sin(a) * 3.4f * spd,
                                    3.0f * PX, 0xFFFFD166, B_ORB, 0f, false,
                                    1f, 0f, 0f, 340f, 0);
                        }
                    }
                    if (difficulty == DIFF_SPECIAL && patternStep % 6 == 0) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        lasers.add(new LaserWarn(cloneXs[0], cloneY, aim, 860f, 0xFFFB7185));
                        lasers.add(new LaserWarn(cloneXs[3], cloneY, aim, 860f, 0xFF7CF2D8));
                    }
                }
                break;
            }
            default: {
                // 符卡 7（EX/SP 压轴耐久终符）：秘弹「之后就一只猫也没有了吗？」— Q.E.D. 三段狂暴 + 四象使魔 + 悬停金波！
                long elapsed = SystemClock.uptimeMillis() - phaseStartAt;
                long dur = currentPhaseDuration();
                float remSec = Math.max(0f, (dur - elapsed) / 1000f);
                float stageRage = (remSec < 12f) ? 1.25f : (remSec < 24f ? 1.12f : 1.0f);
                long interval = Math.max(78L, (long) (150 * fireScale / stageRage));
                if (patternAcc >= interval) {
                    patternAcc = 0;
                    patternStep++;
                    float ripple = (float) Math.sin(patternStep * 0.14f) * 0.58f;
                    patternAngle += 0.17f * stageRage;
                    int arms = (difficulty == DIFF_SPECIAL) ? 8 : 6;
                    for (int p = 0; p < arms; p++) {
                        float a1 = patternAngle + (float) (Math.PI * 2 * p / arms) + ripple;
                        float a2 = -patternAngle + (float) (Math.PI * 2 * p / arms) - ripple;
                        addShotEx(bossX, bossY,
                                (float) Math.cos(a1) * 3.6f * spd * stageRage,
                                (float) Math.sin(a1) * 3.6f * spd * stageRage,
                                1.9f * PX, 0xFFF59E0B, B_RICE, 0.0054f, true,
                                1.008f, 2.5f, 9.2f * spd, 0f, 0);
                        addShot(bossX, bossY,
                                (float) Math.cos(a2) * 3.0f * spd * stageRage,
                                (float) Math.sin(a2) * 3.0f * spd * stageRage,
                                1.95f * PX, 0xFFFF4D6D, B_STAR, -0.0048f, true);
                    }
                    // 每 6 拍四象猫铃使魔齐放双发晶玉 + 折返符札
                    if (patternStep % 6 == 0) {
                        int famN = 4;
                        for (int f = 0; f < famN; f++) {
                            float fa = famBossAngle + (float) (Math.PI * 2 * f / famN);
                            float fx = bossX + (float) Math.cos(fa) * 132f;
                            float fy = bossY + (float) Math.sin(fa) * 60f;
                            float aim = (float) Math.atan2(playerY - fy, playerX - fx);
                            addShot(fx, fy, (float) Math.cos(aim) * 2.95f * spd,
                                    (float) Math.sin(aim) * 2.95f * spd,
                                    2.9f * PX, (f % 2 == 0) ? 0xFF7CF2D8 : 0xFFC08CFF,
                                    B_ORB, 0f, false);
                            if (difficulty == DIFF_SPECIAL) {
                                addShotEx(fx, fy, (float) Math.cos(aim + 0.24f) * 3.6f * spd,
                                        (float) Math.sin(aim + 0.24f) * 3.6f * spd,
                                        1.9f * PX, 0xFFF59E0B, B_TALISMAN, 0f, true,
                                        1f, 0f, 0f, 0f, 1);
                            }
                        }
                    }
                    // 最后 16 秒（或 SP 全程每 14 拍）：对称斜向激光封边 + 悬停波纹环！
                    if ((remSec < 16f || difficulty == DIFF_SPECIAL) && patternStep % 14 == 0) {
                        float aim = (float) Math.atan2(playerY - bossY, playerX - bossX);
                        lasers.add(new LaserWarn(bossX, bossY, aim - 0.26f, 880f, 0xFFF59E0B));
                        lasers.add(new LaserWarn(bossX, bossY, aim + 0.26f, 880f, 0xFFFF4D6D));
                        if (difficulty == DIFF_SPECIAL) {
                            lasers.add(new LaserWarn(bossX, bossY, aim, 920f, 0xFF7CF2D8));
                        }
                    }
                }
                break;
            }
        }
    }

    private void addShot(float x, float y, float vx, float vy, float r, int color,
                         int type, float omega, boolean cancelable) {
        addShotEx(x, y, vx, vy, r, color, type, omega, cancelable, 1f, 0f, 0f, 0f, 0);
    }

    private void addShotEx(float x, float y, float vx, float vy, float r, int color,
                           int type, float omega, boolean cancelable,
                           float speedMul, float minSpd, float maxSpd, float freezeMs, int bounces) {
        if (type == B_STAR) {
            vx *= 0.70f;
            vy *= 0.70f;
            if (minSpd > 0f) minSpd *= 0.70f;
            if (maxSpd > 0f) maxSpd *= 0.70f;
        }
        if (shots.size() >= MAX_SHOTS) shots.remove(0);
        shots.add(new Bullet(x, y, vx, vy, r, color, type, omega, cancelable,
                speedMul, minSpd, maxSpd, freezeMs, bounces));
    }

    private void spawnBurst(float x, float y, int count, int color, float spd) {
        for (int i = 0; i < count; i++) {
            if (particles.size() >= MAX_PARTICLES) particles.remove(0);
            float a = rnd.nextFloat() * (float) (Math.PI * 2);
            float v = (0.4f + rnd.nextFloat() * 0.9f) * spd;
            particles.add(new Particle(x, y,
                    (float) Math.cos(a) * v, (float) Math.sin(a) * v,
                    3.5f + rnd.nextFloat() * 3.5f, color, 260f + rnd.nextFloat() * 200f));
        }
    }

    /** 节流音效（保护 DevCatSfx 单线程播放队列绝不积压）。 */
    private void playSfxTap(long now) {
        if (now - lastSfxAt < 180L) return;
        lastSfxAt = now;
        DevCatSfx.playTap(getContext());
    }

    private void playSfxImportant(long now, int kind) {
        if (now - lastSfxAt < 160L) return;
        lastSfxAt = now;
        if (kind == 1) DevCatSfx.playTap(getContext());
        else if (kind == 2) DevCatSfx.playOutfitSwap(getContext());
        else if (kind == 3) DevCatSfx.playUnlock(getContext());
        else if (kind == 4) DevCatSfx.playCaught(getContext());
    }

    // =========================================================================
    // 画面渲染：符卡空间 / 魔法阵 / BOSS猫若依 / 弹幕 / 自机鲸若离 / HUD / 结算
    // =========================================================================

    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        long dt = Math.min(48L, Math.max(0L, now - lastFrame));
        lastFrame = now;
        if (!paused) {
            tick(dt, now);
            if (!over) postInvalidateOnAnimation();
        }

        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        boolean slow = slowActive(now);

        c.save();
        if (screenShake > 0.4f) {
            c.translate((rnd.nextFloat() - 0.5f) * screenShake,
                    (rnd.nextFloat() - 0.5f) * screenShake);
        }

        // 1. 背景（普通星空网格 / 符卡幻想空间）
        drawStageBackground(c, w, h, now, slow);

        // 2. BOSS 背后旋转魔法阵 + 阶段环形血条 + 位移残影 + 猫铃使魔 + BOSS猫若依
        drawBossMagicCircle(c, now);
        drawBossFamiliars(c, now);
        for (AfterImage ai : bossTrails) {
            drawBossRuoyiSprite(c, ai.x, ai.y, now, (int) (ai.alpha * 165), false);
        }
        drawBossRuoyiSprite(c, bossX, bossY, now, 255, true);
        drawBossPhaseRing(c, now);

        // 3. 预告激光虚线
        drawLaserWarnings(c, w, h, now);

        // 4. 我方弱火力（鲸星弹）
        drawPlayerShots(c);

        // 5. 粒子星屑
        drawParticles(c);

        // 6. 自机：鲸若离（动态倾斜＋阴阳鲸灵＋东方旋转判定点）
        drawPlayerRuoli(c, now);

        // 7. 东方多弹型弹幕（画在人物之上确保判定清晰可读！）
        drawBullets(c);

        // 7.5 在 BOSS 本体正前方微透叠加一层猫耳剪影高光，确保高密符卡下也能看清若依小人！
        if (inSpell) {
            drawBossRuoyiSprite(c, bossX, bossY, now, 185, false);
        }

        // 8. 判定点最顶层重绘（东方铁律：即使弹海糊脸，判定红白点也永远清晰可见！）
        drawHitboxDot(c, now);

        // 9. 子弹时间边缘青光波纹
        if (slow || now < slowWaveUntil) {
            drawBulletTimeFx(c, w, h, now, slow);
        }

        // 10. 浮字（GRAZE! / SPELL BONUS）
        drawFloatTexts(c);

        c.restore();

        // 11. 顶层 HUD + 符卡宣言切入 + 横幅 + 结算
        drawHud(c, w, h, now, slow);
        if (now < cutinUntil) drawSpellCutin(c, w, h, now);
        if (now < bannerUntil) drawBanner(c, w, h, now);
        if (over) drawGameOverOverlay(c, w, h);
    }

    private void drawStageBackground(Canvas c, int w, int h, long now, boolean slow) {
        int baseBg = inSpell ? 0xFF150A28 : 0xFF0E0B1E;
        paint.setColor(baseBg);
        c.drawRect(0, 0, w, h, paint);

        // 符卡空间：柔和主题渐变叠加与斜向像素光带
        int pCol = PHASE_COLORS[phaseIdx];
        if (inSpell) {
            paint.setColor((pCol & 0x00FFFFFF) | 0x16000000);
            c.drawRect(0, 0, w, h, paint);
            paint.setColor((pCol & 0x00FFFFFF) | 0x1A000000);
            float shift = (now * 0.08f) % 140f;
            for (int y = -140; y < h + 140; y += 140) {
                c.drawRect(0, y + shift, w, y + shift + 24f, paint);
            }
        }

        // 纵向赛博星轨网格（东方卷轴感）
        strokePaint.setStrokeWidth(1.5f);
        strokePaint.setColor(inSpell ? ((pCol & 0x00FFFFFF) | 0x22000000) : 0x202A2352);
        float scrollY = (now * (slow ? 0.03f : 0.09f)) % 84f;
        for (float y = scrollY; y < h; y += 84f) {
            c.drawLine(0, y, w, y, strokePaint);
        }
        for (float x = 0; x < w; x += 96f) {
            c.drawLine(x, 0, x, h, strokePaint);
        }

        // 飘落像素星尘 / 符卡花瓣
        for (int i = 0; i < 36; i++) {
            float sx = ((i * 157L + (inSpell ? now / 35 : 0)) % w);
            float sy = ((i * 103L + (now / (slow ? 45 : 14))) % h);
            paint.setColor(inSpell ? ((pCol & 0x00FFFFFF) | 0x55000000) : 0x445C50A0);
            float sz = (i % 3 == 0) ? PX : PX * 0.65f;
            c.drawRect(sx, sy, sx + sz, sy + sz, paint);
        }
    }

    /** 东方招牌：BOSS 猫若依背后缓慢旋转的八芒魔法阵。 */
    private void drawBossMagicCircle(Canvas c, long now) {
        int col = PHASE_COLORS[phaseIdx];
        float baseR = inSpell ? 136f : 104f;
        float pulse = 1f + 0.05f * (float) Math.sin(now * 0.006);
        float r = baseR * pulse;

        c.save();
        c.translate(bossX, bossY);
        c.rotate((float) Math.toDegrees(bossMagicAngle));

        strokePaint.setStrokeWidth(inSpell ? 3.5f : 2.2f);
        strokePaint.setColor((col & 0x00FFFFFF) | (inSpell ? 0x78000000 : 0x42000000));
        c.drawCircle(0, 0, r, strokePaint);
        c.drawCircle(0, 0, r * 0.78f, strokePaint);

        // 两个错位 45° 的像素魔方框形成八芒星阵
        float sq = r * 0.68f;
        c.drawRect(-sq, -sq, sq, sq, strokePaint);
        c.rotate(45f);
        c.drawRect(-sq, -sq, sq, sq, strokePaint);

        // 外圈 8 枚符文刻度点
        paint.setColor((col & 0x00FFFFFF) | (inSpell ? 0xAA000000 : 0x55000000));
        for (int i = 0; i < 8; i++) {
            float a = (float) (Math.PI * 2 * i / 8);
            float tx = (float) Math.cos(a) * r * 0.89f;
            float ty = (float) Math.sin(a) * r * 0.89f;
            c.drawRect(tx - 4, ty - 4, tx + 4, ty + 4, paint);
        }
        c.restore();

        // EX / SP 终符或 SP 全程：叠加第二层反向旋转的金红大结界环，原作 Extra 压迫感拉满！
        if (inSpell && (phaseIdx == 6 || difficulty == DIFF_SPECIAL)) {
            c.save();
            c.translate(bossX, bossY);
            c.rotate((float) -Math.toDegrees(bossMagicAngle * 1.35f));
            strokePaint.setStrokeWidth(2.8f);
            strokePaint.setColor(0x66FFD166);
            float r2 = r * 1.24f;
            c.drawCircle(0, 0, r2, strokePaint);
            float sq2 = r2 * 0.68f;
            c.drawRect(-sq2, -sq2, sq2, sq2, strokePaint);
            c.restore();
        }
    }

    /** 东方招牌：环绕 BOSS 本体的圆形阶段进度/血条。 */
    private void drawBossPhaseRing(Canvas c, long now) {
        float prog = 1f - Math.min(1f, (now - phaseStartAt) / (float) currentPhaseDuration());
        float rr = 96f;
        tmpRect.set(bossX - rr, bossY - rr, bossX + rr, bossY + rr);

        strokePaint.setStrokeWidth(5f);
        strokePaint.setColor(0x44FFFFFF);
        c.drawArc(tmpRect, -90f, 360f, false, strokePaint);

        strokePaint.setStrokeWidth(6f);
        strokePaint.setColor(inSpell ? PHASE_COLORS[phaseIdx] : 0xFFE8E4FF);
        c.drawArc(tmpRect, -90f, 360f * prog, false, strokePaint);
    }

    /** 若依的环绕猫铃使魔（第 3 / 5 / 7 阶段）与第 6 符「四重猫影」半透分身阵。 */
    private void drawBossFamiliars(Canvas c, long now) {
        int w = getWidth();
        // 符卡 6（禁忌·四重猫影）：渲染 4 个半透发光红魔猫猫分身！
        if (inSpell && phaseIdx == 5 && w > 0) {
            float[] cloneXs = { w * 0.18f, w * 0.39f, w * 0.61f, w * 0.82f };
            float cloneY = bossY + 26f;
            for (int ci = 0; ci < 4; ci++) {
                float cx = cloneXs[ci];
                float cy = cloneY + (float) Math.sin(now * 0.007 + ci * 1.6f) * 8f;
                strokePaint.setStrokeWidth(2.4f);
                strokePaint.setColor(ci % 2 == 0 ? 0x88FB7185 : 0x887CF2D8);
                c.drawCircle(cx, cy, 52f, strokePaint);
                drawBossRuoyiSprite(c, cx, cy, now, 138, false);
            }
            return;
        }

        boolean show = (phaseIdx == 0 && !inSpell && difficulty >= DIFF_LUNATIC)
                || (phaseIdx == 0 && inSpell && difficulty >= DIFF_EXTRA)
                || (phaseIdx == 1 && inSpell && difficulty >= DIFF_LUNATIC)
                || (phaseIdx == 2 && !inSpell)
                || (phaseIdx == 4 && inSpell)
                || (phaseIdx == 6 && inSpell);
        if (!show) return;

        int count = 2;
        if (phaseIdx == 2 && !inSpell && difficulty >= DIFF_LUNATIC) count = 4;
        else if (phaseIdx == 4 && inSpell) count = (difficulty >= DIFF_EXTRA) ? 4 : (difficulty == DIFF_LUNATIC ? 3 : 2);
        else if (phaseIdx == 6 && inSpell) count = 4;

        for (int f = 0; f < count; f++) {
            float fx, fy;
            if ((phaseIdx == 0) || (phaseIdx == 1) || (phaseIdx == 2 && count == 2)) {
                float offX = (phaseIdx == 1) ? 145f : (phaseIdx == 0 ? 135f : 115f);
                fx = Math.max(40f, Math.min(w - 40f, bossX + (f == 0 ? -offX : offX)));
                fy = bossY + 18f + (float) Math.sin(now * 0.008 + f * 3) * 8f;
            } else {
                float fa = famBossAngle + (float) (Math.PI * 2 * f / count);
                float rx = (phaseIdx == 6) ? 132f : 124f;
                float ry = (phaseIdx == 6) ? 60f : 56f;
                fx = bossX + (float) Math.cos(fa) * rx;
                fy = bossY + (float) Math.sin(fa) * ry;
            }
            paint.setColor(0x44FFD166);
            c.drawCircle(fx, fy, 18f, paint);
            paint.setColor(0xFFFFD166);
            c.drawCircle(fx, fy, 11f, paint);
            paint.setColor(0xFF2B1C4A);
            c.drawRect(fx - 6, fy + 2, fx + 6, fy + 5, paint);
            paint.setColor(0xFFFFFFFF);
            c.drawRect(fx - 4, fy - 6, fx - 1, fy - 3, paint);
        }
    }

    /**
     * 东方原版风格 BOSS 猫若依（优先渲染 MOSS 16-bit 动作差分：待机 / 举袖施法 / 左右冲刺，关滤波零发虚）。
     */
    private void drawBossRuoyiSprite(Canvas c, float cx, float cy, long now, int alpha, boolean mainBody) {
        float bob = (float) Math.sin(now * 0.0055) * 7f;
        float y0 = cy + bob;

        // 优先使用本地 MOSS 生成的 3 态动作差分精灵（带迟滞防抖，绝不抽搐）
        if (mainBody) {
            int wantDash = bossDashState;
            if (bossDashState == 0) {
                if (bossVelX < -3.2f) wantDash = -1;
                else if (bossVelX > 3.2f) wantDash = 1;
            } else if (Math.abs(bossVelX) < 1.3f) {
                wantDash = 0;
            }
            if (wantDash != bossDashState && now - bossDashSwitchAt >= 180L) {
                bossDashState = wantDash;
                bossDashSwitchAt = now;
            }
        }
        Bitmap bmp = null;
        boolean flipX = false;
        if (bossDashState != 0 && bmpRuoyiDash != null) {
            bmp = bmpRuoyiDash;
            flipX = (bossDashState > 0); // 原图向左冲刺，向右时水平镜像
        } else if ((inSpell || bossCastAnim > 0.55f) && bmpRuoyiCast != null) {
            bmp = bmpRuoyiCast;
        } else if (bmpRuoyiIdle != null) {
            bmp = bmpRuoyiIdle;
        }

        if (bmp != null && !bmp.isRecycled()) {
            float half = (inSpell ? 104f : 96f) * (mainBody && bossFlinch > 0.25f ? 1.06f : 1.0f);
            spritePaint.setAlpha(Math.max(0, Math.min(255, alpha)));
            c.save();
            if (flipX) c.scale(-1f, 1f, cx, y0);
            tmpRect.set(cx - half, y0 - half, cx + half, y0 + half);
            c.drawBitmap(bmp, null, tmpRect, spritePaint);
            c.restore();
            spritePaint.setAlpha(255);
            return;
        }

        float earTwitch = ((now / 1900) % 4 == 0 && (now % 1900) < 160) ? 2.5f : 0f;
        float tailWag = (float) Math.sin(now * 0.0085) * 9f;
        float p = 5.0f; // 兜底微像素格

        int hairDark = argb(alpha, 0x3B1D6A);
        int hairMain = argb(alpha, 0x8B5CF6);
        int hairPink = argb(alpha, 0xFF6B9A);
        int skin = argb(alpha, 0xFFE6D5);
        int cloak = argb(alpha, 0x241645);
        int cloakTrim = argb(alpha, PHASE_COLORS[phaseIdx]);
        int gold = argb(alpha, 0xFFD166);
        int eyeCol = argb(alpha, inSpell ? 0x7CF2D8 : 0xFF4D8D);

        if (mainBody && bossFlinch > 0.25f) {
            hairMain = 0xFFFFFFFF;
            cloak = 0xFFFFFFFF;
        }

        // 1. 灵动摆动的猫尾巴（在身体后方）
        paint.setColor(hairDark);
        c.drawRect(cx + 3 * p, y0 + 2 * p, cx + 6 * p + tailWag * 0.4f, y0 + 3.5f * p, paint);
        paint.setColor(hairPink);
        c.drawRect(cx + 5.2f * p + tailWag * 0.4f, y0 + 0.5f * p - Math.abs(tailWag) * 0.2f,
                cx + 7.5f * p + tailWag * 0.7f, y0 + 2.8f * p, paint);

        // 2. 飘动紫粉双马尾
        float twinSway = (float) Math.sin(now * 0.007) * 4f;
        paint.setColor(hairMain);
        c.drawRect(cx - 7.5f * p + twinSway, y0 - 3 * p, cx - 4.5f * p, y0 + 4.5f * p, paint);
        c.drawRect(cx + 4.5f * p, y0 - 3 * p, cx + 7.5f * p + twinSway, y0 + 4.5f * p, paint);
        paint.setColor(hairPink);
        c.drawRect(cx - 7.5f * p + twinSway, y0 + 2.5f * p, cx - 5f * p, y0 + 5.2f * p, paint);
        c.drawRect(cx + 5f * p, y0 + 2.5f * p, cx + 7.5f * p + twinSway, y0 + 5.2f * p, paint);

        // 3. 赛博巫女猫斗篷裙身
        paint.setColor(cloak);
        c.drawRect(cx - 4.5f * p, y0 + 0.5f * p, cx + 4.5f * p, y0 + 5.5f * p, paint);
        c.drawRect(cx - 5.5f * p, y0 + 3.2f * p, cx + 5.5f * p, y0 + 6.4f * p, paint);
        // 斗篷霓虹滚边 + 胸前金色猫铃铛
        paint.setColor(cloakTrim);
        c.drawRect(cx - 5.5f * p, y0 + 5.5f * p, cx + 5.5f * p, y0 + 6.4f * p, paint);
        paint.setColor(gold);
        c.drawRect(cx - 1.1f * p, y0 + 1.2f * p, cx + 1.1f * p, y0 + 2.8f * p, paint);

        // 4. 双臂（非符自然下垂，宣言符卡时优雅高举施法！）
        float lift = bossCastAnim * 3.8f * p;
        paint.setColor(cloak);
        c.drawRect(cx - 6.8f * p, y0 + 1.2f * p - lift, cx - 4.2f * p, y0 + 3.4f * p - lift * 0.7f, paint);
        c.drawRect(cx + 4.2f * p, y0 + 1.2f * p - lift, cx + 6.8f * p, y0 + 3.4f * p - lift * 0.7f, paint);
        paint.setColor(skin);
        c.drawRect(cx - 7.2f * p, y0 + 1.4f * p - lift, cx - 6.0f * p, y0 + 2.6f * p - lift, paint);
        c.drawRect(cx + 6.0f * p, y0 + 1.4f * p - lift, cx + 7.2f * p, y0 + 2.6f * p - lift, paint);

        // 5. 头部与刘海
        paint.setColor(hairMain);
        c.drawRect(cx - 4.5f * p, y0 - 6.2f * p, cx + 4.5f * p, y0 - 1.0f * p, paint);
        paint.setColor(skin);
        c.drawRect(cx - 3.6f * p, y0 - 4.2f * p, cx + 3.6f * p, y0 + 0.4f * p, paint);
        // 齐刘海投影
        paint.setColor(hairMain);
        c.drawRect(cx - 3.8f * p, y0 - 4.6f * p, cx + 3.8f * p, y0 - 3.0f * p, paint);

        // 6. 动态猫耳（紫底＋粉内耳，偶尔俏皮抖动）
        paint.setColor(hairDark);
        c.drawRect(cx - 4.8f * p, y0 - 8.2f * p + earTwitch, cx - 2.0f * p, y0 - 5.6f * p, paint);
        c.drawRect(cx + 2.0f * p, y0 - 8.2f * p, cx + 4.8f * p, y0 - 5.6f * p, paint);
        paint.setColor(hairPink);
        c.drawRect(cx - 4.0f * p, y0 - 7.4f * p + earTwitch, cx - 2.6f * p, y0 - 6.0f * p, paint);
        c.drawRect(cx + 2.6f * p, y0 - 7.4f * p, cx + 4.0f * p, y0 - 6.0f * p, paint);

        // 7. 发光像素大眼 + 腮红 + 坏笑猫嘴 (w)
        paint.setColor(eyeCol);
        c.drawRect(cx - 2.6f * p, y0 - 2.6f * p, cx - 1.0f * p, y0 - 0.8f * p, paint);
        c.drawRect(cx + 1.0f * p, y0 - 2.6f * p, cx + 2.6f * p, y0 - 0.8f * p, paint);
        paint.setColor(argb(alpha, 0xFFFFFF));
        c.drawRect(cx - 2.4f * p, y0 - 2.5f * p, cx - 1.7f * p, y0 - 1.8f * p, paint);
        c.drawRect(cx + 1.2f * p, y0 - 2.5f * p, cx + 1.9f * p, y0 - 1.8f * p, paint);
        paint.setColor(argb(alpha, 0xFF8FAB));
        c.drawRect(cx - 3.2f * p, y0 - 0.8f * p, cx - 2.2f * p, y0 - 0.2f * p, paint);
        c.drawRect(cx + 2.2f * p, y0 - 0.8f * p, cx + 3.2f * p, y0 - 0.2f * p, paint);
    }

    /**
     * 东方原版风格自机：鲸若离（背影视角 MOSS 动作差分：双帧浮空待机 + 左/右倾位移差分 + 阴阳鲸灵僚机）。
     */
    private void drawPlayerRuoli(Canvas c, long now) {
        // 阴阳鲸灵僚机（东方招牌：环绕自机两侧的发光小鲸灵）
        float famYOff = (float) Math.sin(famOrbit * 1.4f) * 6f;
        for (int side = -1; side <= 1; side += 2) {
            float fx = playerX + side * (9.2f * PX) - playerTilt * 6f;
            float fy = playerY - 1.2f * PX + side * famYOff;
            paint.setColor(0x447CF2D8);
            c.drawCircle(fx, fy, 14f, paint);
            paint.setColor(0xFF38BDF8);
            c.drawCircle(fx, fy, 8f, paint);
            paint.setColor(0xFFFFFFFF);
            c.drawCircle(fx - 2f, fy - 2f, 2.8f, paint);
        }

        boolean blink = now < invulnUntil && ((now / 95) % 2 == 0);
        if (blink) return;

        float bob = (float) Math.sin(now * 0.0045) * 3.2f;
        float breath = 1f + 0.014f * (float) Math.sin(now * 0.006);
        float cx = playerX;
        float y0 = playerY + bob;

        // 优先渲染本地 MOSS 16-bit 东方原版背影动作差分：
        // 稳态固定使用 idle_0（平滑呼吸浮空，不再每 280ms 强切不同外框的 idle_1 导致抽搐！）；
        // 左右拖动达到迟滞阈值才切入左/右倾飞翔差分，防指尖微抖闪烁。
        int wantBank = playerBankState;
        if (playerBankState == 0) {
            if (playerTilt < -0.34f) wantBank = -1;
            else if (playerTilt > 0.34f) wantBank = 1;
        } else {
            if (playerBankState < 0 && playerTilt > -0.14f) wantBank = 0;
            else if (playerBankState > 0 && playerTilt < 0.14f) wantBank = 0;
        }
        if (wantBank != playerBankState && now - playerBankSwitchAt >= 150L) {
            playerBankState = wantBank;
            playerBankSwitchAt = now;
        }

        Bitmap bmp = null;
        boolean flipX = false;
        if (playerBankState != 0 && bmpRuoliLeft != null) {
            bmp = bmpRuoliLeft;
            flipX = (playerBankState > 0); // 右倾水平镜像，与东方原版完全对称
        } else if (bmpRuoliIdle0 != null) {
            bmp = bmpRuoliIdle0;
        } else if (bmpRuoliIdle1 != null) {
            bmp = bmpRuoliIdle1;
        }

        if (bmp != null && !bmp.isRecycled()) {
            float half = 76f * breath; // 152x152 清晰原版东方自机比例，判定点稳居中心腰部蝴蝶结处
            spritePaint.setAlpha(255);
            c.save();
            if (flipX) c.scale(-1f, 1f, cx, y0);
            tmpRect.set(cx - half, y0 - half + 4f, cx + half, y0 + half + 4f);
            c.drawBitmap(bmp, null, tmpRect, spritePaint);
            c.restore();
            return;
        }

        float p = 5.0f; // 兜底微像素格
        float trail = -playerTilt * 9.0f; // 头发与裙摆随移动反向飘动！

        c.save();
        c.rotate(playerTilt * 12f, cx, y0);

        // 1. 灵动半透明蓝鲸尾光翼（后背，左右晃动）
        float wingWave = (float) Math.sin(now * 0.012) * 2.5f;
        paint.setColor(0xAA38BDF8);
        c.drawRect(cx - 6.2f * p + trail * 0.5f, y0 + 2.0f * p + wingWave, cx - 2.2f * p, y0 + 4.0f * p, paint);
        c.drawRect(cx + 2.2f * p, y0 + 2.0f * p - wingWave, cx + 6.2f * p + trail * 0.5f, y0 + 4.0f * p, paint);

        // 2. 深海蓝长发（背影视角＋飘动双侧长发）
        paint.setColor(0xFF1E3A8A);
        c.drawRect(cx - 4.4f * p, y0 - 5.4f * p, cx + 4.4f * p, y0 + 1.8f * p, paint);
        paint.setColor(0xFF38BDF8);
        c.drawRect(cx - 5.0f * p + trail * 0.65f, y0 - 1.2f * p, cx - 2.6f * p + trail * 0.3f, y0 + 4.2f * p, paint);
        c.drawRect(cx + 2.6f * p + trail * 0.3f, y0 - 1.2f * p, cx + 5.0f * p + trail * 0.65f, y0 + 4.2f * p, paint);

        // 3. 白色/海蓝水手巫女裙身＋青色大蝴蝶结腰带
        paint.setColor(0xFFF0F9FF);
        c.drawRect(cx - 3.6f * p, y0 + 0.2f * p, cx + 3.6f * p, y0 + 4.8f * p, paint);
        paint.setColor(0xFF0EA5E9);
        c.drawRect(cx - 4.6f * p + trail * 0.35f, y0 + 3.4f * p, cx + 4.6f * p + trail * 0.35f, y0 + 5.6f * p, paint);
        paint.setColor(0xFF7CF2D8);
        c.drawRect(cx - 3.8f * p, y0 + 1.3f * p, cx + 3.8f * p, y0 + 2.3f * p, paint);
        // 背后的蝴蝶结双飘带
        c.drawRect(cx - 2.2f * p + trail * 0.45f, y0 + 2.3f * p, cx - 0.8f * p + trail * 0.45f, y0 + 4.5f * p, paint);
        c.drawRect(cx + 0.8f * p + trail * 0.45f, y0 + 2.3f * p, cx + 2.2f * p + trail * 0.45f, y0 + 4.5f * p, paint);

        // 4. 头部与可爱水青色小鲸鳍发饰
        paint.setColor(0xFF2563EB);
        c.drawRect(cx - 3.8f * p, y0 - 6.0f * p, cx + 3.8f * p, y0 - 1.0f * p, paint);
        paint.setColor(0xFF7CF2D8);
        c.drawRect(cx - 4.8f * p, y0 - 6.9f * p, cx - 2.4f * p, y0 - 5.3f * p, paint);
        c.drawRect(cx + 2.4f * p, y0 - 6.9f * p, cx + 4.8f * p, y0 - 5.3f * p, paint);
        paint.setColor(0xFFBAE6FD);
        c.drawRect(cx - 2.6f * p, y0 - 4.7f * p, cx + 2.6f * p, y0 - 3.8f * p, paint);

        c.restore();
    }

    /** 东方铁律判定点：永远清晰锐利，带旋转符文菱环。 */
    private void drawHitboxDot(Canvas c, long now) {
        c.save();
        c.translate(playerX, playerY);
        c.rotate((now * 0.14f) % 360f);
        strokePaint.setStrokeWidth(2.2f);
        strokePaint.setColor(0xAA7CF2D8);
        float d = 3.4f * PX;
        c.drawRect(-d * 0.72f, -d * 0.72f, d * 0.72f, d * 0.72f, strokePaint);
        c.restore();

        // 外绯红判定圈 + 内部纯白核心点
        paint.setColor(0xFFFF2E63);
        c.drawCircle(playerX, playerY, 2.35f * PX, paint);
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(playerX, playerY, 1.25f * PX, paint);
    }

    private void drawPlayerShots(Canvas c) {
        for (float[] p : ours) {
            paint.setColor(0x557CF2D8);
            c.drawRect(p[0] - PX * 1.1f, p[1] - 3.6f * PX, p[0] + PX * 1.1f, p[1] + PX * 0.6f, paint);
            paint.setColor(0xFFE0F2FE);
            c.drawRect(p[0] - PX * 0.55f, p[1] - 3.2f * PX, p[0] + PX * 0.55f, p[1], paint);
        }
    }

    private void drawLaserWarnings(Canvas c, int w, int h, long now) {
        float diag = (float) Math.hypot(w, h);
        for (LaserWarn lw : lasers) {
            float prog = 1f - Math.max(0f, lw.warnMs / lw.maxWarnMs);
            boolean flash = ((now / 60) % 2 == 0);
            dashPaint.setStrokeWidth(3f + prog * 4f);
            dashPaint.setColor((lw.color & 0x00FFFFFF) | (flash ? 0xCC000000 : 0x55000000));
            float x2 = lw.x1 + (float) Math.cos(lw.ang) * diag;
            float y2 = lw.y1 + (float) Math.sin(lw.ang) * diag;
            c.drawLine(lw.x1, lw.y1, x2, y2, dashPaint);
        }
    }

    /** 五种经典东方弹型绘制（全白芯高对比 + 悬停蓄力弹收束光环，一眼看清真实判定）。 */
    private void drawBullets(Canvas c) {
        for (Bullet s : shots) {
            if (s.freezeMs > 0f) {
                float p = Math.min(1f, s.freezeMs / 500f);
                strokePaint.setStrokeWidth(2.6f);
                strokePaint.setColor((s.color & 0x00FFFFFF) | 0xBB000000);
                c.drawCircle(s.x, s.y, s.r * (1.35f + p * 1.45f), strokePaint);
            }
            switch (s.type) {
                case B_RICE: {
                    float deg = (float) Math.toDegrees(Math.atan2(s.vy, s.vx));
                    c.save();
                    c.translate(s.x, s.y);
                    c.rotate(deg);
                    paint.setColor(s.color);
                    tmpRect.set(-s.r * 1.45f, -s.r * 0.78f, s.r * 1.45f, s.r * 0.78f);
                    c.drawOval(tmpRect, paint);
                    paint.setColor(0xFFFFFFFF);
                    tmpRect.set(-s.r * 0.92f, -s.r * 0.42f, s.r * 0.92f, s.r * 0.42f);
                    c.drawOval(tmpRect, paint);
                    c.restore();
                    break;
                }
                case B_ORB: {
                    paint.setColor((s.color & 0x00FFFFFF) | 0x44000000);
                    c.drawCircle(s.x, s.y, s.r * 1.38f, paint);
                    paint.setColor(s.color);
                    c.drawCircle(s.x, s.y, s.r, paint);
                    paint.setColor(0xFFFFFFFF);
                    c.drawCircle(s.x, s.y, s.r * 0.56f, paint);
                    break;
                }
                case B_STAR: {
                    c.save();
                    c.translate(s.x, s.y);
                    c.rotate((float) Math.toDegrees(s.spin));
                    buildStarPath(tmpPath, s.r * 1.25f, s.r * 0.55f);
                    paint.setColor(s.color);
                    c.drawPath(tmpPath, paint);
                    buildStarPath(tmpPath, s.r * 0.68f, s.r * 0.30f);
                    paint.setColor(0xFFFFFFFF);
                    c.drawPath(tmpPath, paint);
                    c.restore();
                    break;
                }
                case B_TALISMAN: {
                    float deg = (float) Math.toDegrees(Math.atan2(s.vy, s.vx));
                    c.save();
                    c.translate(s.x, s.y);
                    c.rotate(deg);
                    paint.setColor(s.color);
                    c.drawRect(-s.r * 1.15f, -s.r * 0.85f, s.r * 1.15f, s.r * 0.85f, paint);
                    paint.setColor(0xFFFFFFFF);
                    c.drawRect(-s.r * 0.80f, -s.r * 0.52f, s.r * 0.80f, s.r * 0.52f, paint);
                    paint.setColor(s.color);
                    c.drawRect(-s.r * 0.45f, -s.r * 0.16f, s.r * 0.45f, s.r * 0.16f, paint);
                    c.restore();
                    break;
                }
                case B_LASER:
                default: {
                    float deg = (float) Math.toDegrees(Math.atan2(s.vy, s.vx));
                    c.save();
                    c.translate(s.x, s.y);
                    c.rotate(deg);
                    paint.setColor((s.color & 0x00FFFFFF) | 0x66000000);
                    c.drawRect(-s.r * 2.1f, -s.r * 0.95f, s.r * 2.1f, s.r * 0.95f, paint);
                    paint.setColor(s.color);
                    c.drawRect(-s.r * 1.9f, -s.r * 0.65f, s.r * 1.9f, s.r * 0.65f, paint);
                    paint.setColor(0xFFFFFFFF);
                    c.drawRect(-s.r * 1.6f, -s.r * 0.32f, s.r * 1.6f, s.r * 0.32f, paint);
                    c.restore();
                    break;
                }
            }
        }
    }

    private void buildStarPath(Path path, float outerR, float innerR) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double ang = -Math.PI / 2.0 + i * Math.PI / 5.0;
            float r = (i % 2 == 0) ? outerR : innerR;
            float x = (float) Math.cos(ang) * r;
            float y = (float) Math.sin(ang) * r;
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
    }

    private void drawParticles(Canvas c) {
        for (Particle p : particles) {
            float a = Math.max(0f, Math.min(1f, p.life / p.maxLife));
            paint.setColor(argb((int) (a * 235), p.color));
            float hs = p.size * 0.5f;
            c.drawRect(p.x - hs, p.y - hs, p.x + hs, p.y + hs, paint);
        }
    }

    private void drawBulletTimeFx(Canvas c, int w, int h, long now, boolean slow) {
        if (slow) {
            paint.setColor(0x1C7CF2D8);
            c.drawRect(0, 0, w, h, paint);
            strokePaint.setStrokeWidth(10f);
            strokePaint.setColor(0xAA7CF2D8);
            c.drawRect(5, 5, w - 5, h - 5, strokePaint);
        }
        if (now < slowWaveUntil) {
            float p = 1f - (slowWaveUntil - now) / 520f;
            strokePaint.setStrokeWidth(6f * (1f - p));
            strokePaint.setColor(argb((int) ((1f - p) * 200), 0x7CF2D8));
            c.drawCircle(playerX, playerY, slowWaveR, strokePaint);
        }
    }

    private void drawFloatTexts(Canvas c) {
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(28f);
        for (FloatText ft : floatTexts) {
            float a = Math.max(0f, Math.min(1f, ft.life / ft.maxLife));
            paint.setColor(argb((int) (a * 255), ft.color));
            c.drawText(ft.text, ft.x, ft.y, paint);
        }
        paint.setTextAlign(Paint.Align.LEFT);
    }

    /** 东方风战斗 HUD：顶部 BOSS 血条与符卡名、左上生存/擦弹/分数、右上残机与子弹时间槽。 */
    private void drawHud(Canvas c, int w, int h, long now, boolean slow) {
        // ---- 1. 顶部 BOSS 阶段条 ----
        float barX = 24f, barY = 18f, barW = w - 48f, barH = 12f;
        float prog = 1f - Math.min(1f, (now - phaseStartAt) / (float) currentPhaseDuration());
        paint.setColor(0xAA16122B);
        c.drawRect(barX, barY, barX + barW, barY + barH, paint);
        paint.setColor(inSpell ? PHASE_COLORS[phaseIdx] : 0xFFE8E4FF);
        c.drawRect(barX, barY, barX + barW * prog, barY + barH, paint);

        // BOSS 名称 + 剩余符卡星数（常规 5 星 / EX 与 SP 为 7 星！）
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(24f);
        paint.setColor(difficulty == DIFF_SPECIAL ? 0xFFF59E0B : (difficulty == DIFF_EXTRA ? 0xFFC08CFF : 0xFFFF6B9A));
        String bossTitle = (difficulty == DIFF_SPECIAL) ? "SP BOSS 极·猫若依"
                : (difficulty == DIFF_EXTRA ? "EX BOSS 猫若依" : "BOSS 猫若依");
        String loopStr = loopCount > 0 ? (" [LOOP+" + loopCount + "]") : "";
        c.drawText(bossTitle + loopStr, 24f, 56f, paint);

        int totalStars = activeSpellCount();
        float starStart = 24f;
        float starGap = (totalStars > 5) ? 21f : 24f;
        for (int i = 0; i < totalStars; i++) {
            paint.setColor(i >= phaseIdx ? PHASE_COLORS[i] : 0x44FFFFFF);
            c.drawText("★", starStart + i * starGap, 84f, paint);
        }

        // 右上角：阶段剩余秒数（东方标志性倒计时！）
        float remSec = Math.max(0f, (currentPhaseDuration() - (now - phaseStartAt)) / 1000f);
        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setTextSize(34f);
        paint.setColor(remSec < 5f ? 0xFFFF4D6D : 0xFFFFD166);
        c.drawText(String.format(Locale.US, "%.1f", remSec), w - 24f, 62f, paint);

        // 符卡激活时右上角显示符卡全称（东方正统排版！）
        if (inSpell) {
            paint.setTextSize(22f);
            paint.setColor(PHASE_COLORS[phaseIdx]);
            c.drawText(SPELL_NAMES[phaseIdx], w - 24f, 92f, paint);
        } else {
            paint.setTextSize(20f);
            paint.setColor(0xFFB6AECB);
            c.drawText("通常弹幕 · 准备迎接符卡", w - 24f, 92f, paint);
        }

        // 左上数据区：TIME / GRAZE / SCORE
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(26f);
        paint.setColor(0xFFE8E4FF);
        c.drawText("TIME " + seconds() + "s", 24f, 124f, paint);
        paint.setColor(0xFF9BF5D6);
        c.drawText("GRAZE " + grazes, 24f, 154f, paint);
        paint.setColor(0xFFFFD166);
        c.drawText("SCORE " + computeScore(), 24f, 184f, paint);

        // 右上残机心心（若离的残机）+ 子弹时间槽
        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setTextSize(26f);
        paint.setColor(0xFFFF6B9A);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lives; i++) sb.append("♥ ");
        c.drawText(sb.toString().trim(), w - 24f, 126f, paint);

        // 子弹时间冷却/激活条
        float btW = 160f, btH = 10f;
        float btX = w - 24f - btW, btY = 142f;
        paint.setColor(0x8816122B);
        c.drawRect(btX, btY, btX + btW, btY + btH, paint);
        if (slow) {
            float spProg = Math.max(0f, (slowUntil - now) / (float) SLOW_MS);
            paint.setColor(0xFF7CF2D8);
            c.drawRect(btX, btY, btX + btW * spProg, btY + btH, paint);
            paint.setTextSize(20f);
            c.drawText("BULLET TIME!", w - 24f, 174f, paint);
        } else if (now < slowReadyAt) {
            float cdProg = 1f - Math.max(0f, (slowReadyAt - now) / (float) SLOW_COOLDOWN_MS);
            paint.setColor(0xFF60A5FA);
            c.drawRect(btX, btY, btX + btW * cdProg, btY + btH, paint);
            paint.setTextSize(18f);
            paint.setColor(0xFF8E86C9);
            c.drawText("TIME CHARGE", w - 24f, 174f, paint);
        } else {
            paint.setColor(0xFF4ADE80);
            c.drawRect(btX, btY, btX + btW, btY + btH, paint);
            paint.setTextSize(18f);
            c.drawText("GRAZE READY", w - 24f, 174f, paint);
        }
        paint.setTextAlign(Paint.Align.LEFT);
    }

    /** 东方招牌：符卡宣言斜条切入演出（含若依施法 MOSS 立绘切入！） */
    private void drawSpellCutin(Canvas c, int w, int h, long now) {
        float rem = (cutinUntil - now) / 2200f;
        float alpha = (rem > 0.85f) ? ((1f - rem) / 0.15f) : (rem < 0.25f ? (rem / 0.25f) : 1f);
        int a = Math.max(0, Math.min(255, (int) (alpha * 255)));

        float cy = h * 0.42f;
        paint.setColor(argb((int) (a * 0.82f), 0x0E091E));
        c.drawRect(0, cy - 72f, w, cy + 72f, paint);

        paint.setColor(argb(a, cutinColor));
        c.drawRect(0, cy - 72f, w, cy - 66f, paint);
        c.drawRect(0, cy + 66f, w, cy + 72f, paint);

        // 东方原版风格：右侧/左侧滑入 BOSS 施法半身像素立绘！
        Bitmap portrait = (bmpRuoyiCast != null) ? bmpRuoyiCast : bmpRuoyiIdle;
        float textCenterX = w / 2f;
        if (portrait != null && !portrait.isRecycled()) {
            float slide = (1f - rem) * 36f;
            float px = 124f + slide;
            float ph = 112f;
            spritePaint.setAlpha(a);
            tmpRect.set(px - ph, cy - ph, px + ph, cy + ph);
            c.drawBitmap(portrait, null, tmpRect, spritePaint);
            spritePaint.setAlpha(255);
            textCenterX = w * 0.58f;
        }

        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(22f);
        paint.setColor(argb(a, 0xFFFFD166));
        c.drawText("✦ SPELL CARD DECLARATION ✦", textCenterX, cy - 26f, paint);

        paint.setTextSize(32f);
        paint.setColor(argb(a, 0xFFFFFFFF));
        c.drawText(cutinTitle, textCenterX, cy + 14f, paint);

        paint.setTextSize(18f);
        paint.setColor(argb(a, cutinColor));
        c.drawText(cutinSub, textCenterX, cy + 46f, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawBanner(Canvas c, int w, int h, long now) {
        float rem = (bannerUntil - now) / 2000f;
        float alpha = Math.min(1f, rem * 3f);
        int a = Math.max(0, Math.min(255, (int) (alpha * 255)));
        float cy = h * 0.44f;

        paint.setColor(argb((int) (a * 0.75f), 0x100B22));
        c.drawRect(0, cy - 48f, w, cy + 48f, paint);
        paint.setColor(argb(a, bannerColor));
        c.drawRect(0, cy - 48f, w, cy - 43f, paint);
        c.drawRect(0, cy + 43f, w, cy + 48f, paint);

        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(32f);
        paint.setColor(argb(a, bannerColor));
        c.drawText(bannerMain, w / 2f, cy - 4f, paint);

        paint.setTextSize(22f);
        paint.setColor(argb(a, 0xFFF0EEFF));
        c.drawText(bannerSub, w / 2f, cy + 30f, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawGameOverOverlay(Canvas c, int w, int h) {
        paint.setColor(0xCC090714);
        c.drawRect(0, 0, w, h, paint);

        float cx = w / 2f;
        float cy = h / 2f;
        float bw = Math.min(w - 72f, 760f);
        float bh = 420f;
        paint.setColor(0xEE16122E);
        c.drawRect(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f, paint);
        strokePaint.setStrokeWidth(5f);
        strokePaint.setColor(difficultyColor(difficulty));
        c.drawRect(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f, strokePaint);

        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(24f);
        paint.setColor(difficultyColor(difficulty));
        c.drawText("西方Project · " + difficultyTag(difficulty), cx, cy - 140f, paint);

        paint.setTextSize(46f);
        paint.setColor(0xFFFF6B9A);
        c.drawText("满身疮痍 · STAGE OVER", cx, cy - 84f, paint);

        paint.setTextSize(28f);
        paint.setColor(0xFFE8E4FF);
        c.drawText("生存 " + seconds() + "s   ·   擦弹 " + grazes + "   ·   消弹 " + cancels, cx, cy - 22f, paint);

        paint.setColor(0xFF7CF2D8);
        c.drawText("收取符卡 " + spellsCaptured + " 张"
                + (loopCount > 0 ? ("   ·   EX LOOP " + loopCount) : ""), cx, cy + 24f, paint);

        paint.setTextSize(38f);
        paint.setColor(0xFFFFD166);
        c.drawText("SCORE  " + finalScore + (finalNewRecord ? "  ★ NEW!" : ""), cx, cy + 84f, paint);

        paint.setTextSize(24f);
        paint.setColor(0xFFB6AECB);
        c.drawText("点击屏幕立即再战 · 点左上角切换难度", cx, cy + 150f, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private static int argb(int alpha, int rgb) {
        return ((Math.max(0, Math.min(255, alpha)) & 0xFF) << 24) | (rgb & 0x00FFFFFF);
    }
}
