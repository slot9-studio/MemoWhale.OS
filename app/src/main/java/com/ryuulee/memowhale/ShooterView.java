package com.ryuulee.memowhale;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import com.ryuulee.memowhale.ui.UiTheme;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 雷霆战机（竖版 STG · 进阶版）。
 *
 * <p>严格遵守指挥官与若离约定的核心契约：
 * <ul>
 *   <li>我方子弹（含僚机）统一单色 {@link #BULLET_COLOR}，不随效果变色；</li>
 *   <li>核心玩家数值不变：射速 ×0.94/级（下限 55ms）、每 10 级随机抽效果（穿透/追踪/反弹≤5/爆破）、
 *       擦弹子弹时间（敌 20% 速、2 秒、冷却 5 秒）、击杀 +10 / 擦弹 +3 能量；</li>
 *   <li>子弹时间仅作用于敌方与敌弹，我方、我方子弹、僚机与掉落道具完全不受减速影响；</li>
 *   <li>保留 debug 包左上「LV n」点击升级后门（正式包无效）。</li>
 * </ul>
 *
 * <p>本次扩展：
 * <ul>
 *   <li>8 类轮廓鲜明的敌方（黄蜂直冲 / 紫蝶摆动 / 猩红炮艇 / 圣盾重装 / 裂变水母+子体 / 炽红自爆 / 侧翼扫射 / DDL 母舰）；</li>
 *   <li>随分数与等级平滑递增的敌方强度曲线（HP/编队/火力），杜绝后期秒清与子弹溢屏；</li>
 *   <li>10,000 分（及后续每 +10,000 分）登场的 3 阶段「深渊截稿魔王 // 404 OVERLORD」邪恶大 BOSS；</li>
 *   <li>双机体切换（紫猫·若依 疾速窄束 / 蓝鲸·若离 广域重炮）与「星光铃铛消弹 / 姐妹伴飞僚机」掉落。</li>
 * </ul>
 */
public class ShooterView extends View {

    public interface Listener {
        void onGameOver(int score, int best, boolean newRecord);
    }

    /** 双机体类型：0 = 紫猫（疾速窄束），1 = 蓝鲸（广域重炮）。 */
    public static final int SHIP_CAT = 0;
    public static final int SHIP_WHALE = 1;

    private static final int PX = 6;
    private static final float HIT_R = 1.6f;
    private static final float GRAZE_R = 6.5f;

    private static final float BULLET_SPEED = 16f;
    private static final long FIRE_INTERVAL_BASE = 110;   // 每级 ×0.94，下限 55ms
    private static final float ENEMY_BULLET_SPEED = 7.5f;

    private static final long SLOW_MS = 2000;
    private static final long SLOW_COOLDOWN_MS = 5000;
    private static final float SLOW_SCALE = 0.2f;

    private static final int MAX_PLAYER_BULLETS = 220;
    private static final int MAX_ENEMY_SHOTS = 160;
    private static final int MAX_PARTICLES = 140;
    private static final int MAX_ENEMIES = 26;
    private static final int MAX_LIVES = 5;

    /** 效果池。 */
    private static final int FX_PIERCE = 0, FX_HOMING = 1, FX_BOUNCE = 2, FX_BOMB = 3;
    private static final String[] FX_NAMES = { "穿透", "追踪", "反弹", "爆破" };
    private static final int[] FX_COLORS = { 0xFF7CF2D8, 0xFFFFD166, 0xFFFF6B9A, 0xFFFF9A3C };

    /** 敌方类型（全部避开我方青色 #7CF2D8，靠清晰轮廓与配色一眼分辨）。 */
    private static final int TYPE_SCOUT = 0;     // 黄金箭头侦察机（直冲 / V 编队）
    private static final int TYPE_WEAVER = 1;    // 紫蝶织网机（左右正弦摆动）
    private static final int TYPE_GUNNER = 2;    // 猩红双管炮艇（直射 / 多向扇形）
    private static final int TYPE_SHIELD = 3;    // 圣盾重装舰（前护盾吸收 + 双发炮）
    private static final int TYPE_SPLITTER = 4;  // 裂变水母（击破分裂为 2 个快速子体）
    private static final int TYPE_MINI = 5;      // 裂变子体
    private static final int TYPE_KAMIKAZE = 6;  // 炽红自爆蜂（短暂锁定后高速冲锋）
    private static final int TYPE_SWEEPER = 7;   // 侧翼扫射机（横向横扫并洒弹）
    private static final int TYPE_DDL = 8;       // DDL 督工母舰（每 500 分精英中 Boss）

    /** 掉落道具类型。 */
    private static final int PICKUP_BELL = 0;     // 星光铃铛：全屏清弹 + 冲击波 + 短暂无敌
    private static final int PICKUP_WINGMAN = 1;  // 姐妹僚机：伴飞自动协助火力（最多 2 架）

    /**
     * 我方子弹统一一个颜色（含僚机子弹）。
     * 效果差异由 HUD 标记表达，绝不按效果变色。
     */
    private static final int BULLET_COLOR = 0xFF7CF2D8;

    private final Paint paint = new Paint();
    private final Path tmpPath = new Path();
    private final Random rnd = new Random();
    private final ArrayList<Bullet> bullets = new ArrayList<>();
    private final ArrayList<EnemyShot> enemyShots = new ArrayList<>();
    private final ArrayList<Enemy> enemies = new ArrayList<>();
    private final ArrayList<Pickup> pickups = new ArrayList<>();
    private final ArrayList<Particle> particles = new ArrayList<>();
    private final Listener listener;

    private final int best;
    private int shipType = SHIP_CAT;
    private int score;
    private int lives = 3;
    private boolean over;
    private long overAt;
    private boolean newRecord;

    private static final long DEFEAT_GRAY_MS = 720L;
    private static final long DEFEAT_RETRY_DELAY_MS = 2550L;
    private final Paint grayLayerPaint = new Paint();
    private final ColorMatrix grayMatrix = new ColorMatrix();

    private float playerX, playerY, playerW;
    private long lastFrame;
    private long fireAcc, wingFireAcc, spawnAcc, bigAcc;
    private long invulnUntil;
    private long slowUntil, slowReadyAt;
    private long shakeUntil;
    private float shakeAmp;

    // 铃铛清弹冲击波视觉
    private float bellWaveX, bellWaveY, bellWaveR;
    private long bellWaveUntil;

    // 姐妹僚机状态
    private int wingmanCount = 0;
    private long wingmanUntil = 0;

    // 升级与能量
    private float energy;
    private float energyMax = 100f;
    private int level = 1;
    private long levelFlashUntil;

    private boolean dragging;
    private float lastTouchX, lastTouchY;

    /** 已获得的效果 → 层数（每 10 级随机抽一个）。 */
    private final int[] fxLevel = new int[4];
    /** 中央/左上浮动提示。 */
    private String fxToast = "";
    private long fxToastUntil;
    private String bannerText = "";
    private String bannerSub = "";
    private int bannerColor = 0xFFFFD166;
    private long bannerUntil;

    private int ddlSpawnedAt = 0;

    // ---- 10,000 分邪恶大 BOSS（深渊截稿魔王 // 404 OVERLORD） ----
    private int nextBossScore = 10000;
    private int bossCycle = 0;
    private boolean bossWarning = false;
    private long bossWarnUntil = 0;
    private Boss boss = null;

    private static final class Bullet {
        float x, y, vx, vy;
        float halfW, halfH;
        float speed;
        int pierceLeft;
        int bounceLeft;
        boolean homing;
        float bombR;
        Object lastVictim; // Enemy 或 Boss
        Bullet(float x, float y, float vx, float vy, float halfW, float halfH) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy;
            this.halfW = halfW; this.halfH = halfH;
            this.speed = (float) Math.hypot(vx, vy);
            if (this.speed < 1f) this.speed = BULLET_SPEED;
        }
    }

    private static final class EnemyShot {
        float x, y, vx, vy, r;
        boolean grazed;
        int color;
        EnemyShot(float x, float y, float vx, float vy, float r, int color) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy;
            this.r = r; this.color = color;
        }
    }

    private static final class Enemy {
        float x, y, vx, vy;
        float age;
        int hp, maxHp;
        int shieldHp, maxShieldHp;
        int type, r, score;
        long fireAcc;
        long hitFlashUntil;
        // 自爆机锁定状态
        int phase; // 0=入场, 1=锁定蓄力, 2=冲锋
        float lockTimer;
        float lockX, lockY;
        Enemy(float x, float y, float vx, float vy, int hp, int type, int r, int score) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy;
            this.hp = hp; this.maxHp = hp;
            this.type = type; this.r = r; this.score = score;
        }
    }

    private static final class Boss {
        float x, y, targetY;
        float halfW = 122f, halfH = 56f;
        int hp, maxHp;
        int cycle;
        float age;
        float spiralAngle;
        long patternAcc;
        long escortAcc;
        long hitFlashUntil;
        // 阶段 3 激光状态：0=无, 1=蓄力瞄准, 2=发射
        int laserState;
        float laserTimer;
        float laserX;
        int patternStep;
    }

    private static final class Pickup {
        float x, y, vy;
        int type;
        float age;
        Pickup(float x, float y, int type) {
            this.x = x; this.y = y; this.vy = 2.8f; this.type = type;
        }
    }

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

    public ShooterView(Context ctx, int best, Listener listener) {
        super(ctx);
        this.best = best;
        this.listener = listener;
        paint.setAntiAlias(false);
        paint.setSubpixelText(false);
        Typeface pf = UiTheme.pixelTypeface(ctx);
        if (pf != null) paint.setTypeface(pf);
        setBackgroundColor(Color.parseColor("#0B0A14"));
    }

    public void setShipType(int type) {
        this.shipType = (type == SHIP_WHALE) ? SHIP_WHALE : SHIP_CAT;
        long now = SystemClock.uptimeMillis();
        fxToast = (shipType == SHIP_WHALE) ? "机体切换：蓝鲸 · 广域重炮" : "机体切换：紫猫 · 疾速窄束";
        fxToastUntil = now + 1600;
        invalidate();
    }

    public int shipType() { return shipType; }

    public void reset() {
        bullets.clear();
        enemyShots.clear();
        enemies.clear();
        pickups.clear();
        particles.clear();
        score = 0;
        lives = 3;
        over = false;
        overAt = 0;
        newRecord = false;
        invulnUntil = 0;
        fireAcc = 0;
        wingFireAcc = 0;
        spawnAcc = 520;
        bigAcc = 0;
        ddlSpawnedAt = 0;
        nextBossScore = 10000;
        bossCycle = 0;
        bossWarning = false;
        bossWarnUntil = 0;
        boss = null;
        wingmanCount = 0;
        wingmanUntil = 0;
        bellWaveUntil = 0;
        shakeUntil = 0;
        energy = 0;
        energyMax = 100f;
        level = 1;
        for (int i = 0; i < fxLevel.length; i++) fxLevel[i] = 0;
        fxToast = "";
        fxToastUntil = 0;
        bannerText = "";
        bannerSub = "";
        bannerUntil = 0;
        slowUntil = 0;
        slowReadyAt = 0;
        levelFlashUntil = 0;
        dragging = false;
        lastFrame = SystemClock.uptimeMillis();
        if (getWidth() > 0) {
            playerW = 12 * PX;
            playerX = getWidth() / 2f;
            playerY = getHeight() - 26 * PX;
        }
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        playerW = 12 * PX;
        if (playerX == 0) playerX = w / 2f;
        playerY = h - 26 * PX;
        lastFrame = SystemClock.uptimeMillis();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (over) {
            if (e.getAction() == MotionEvent.ACTION_DOWN
                    && (SystemClock.uptimeMillis() - overAt) >= DEFEAT_RETRY_DELAY_MS) {
                reset();
            }
            return true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // 调试后门（仅 debuggable 包生效，正式包完全无效）：
                // ① 点左上 LV 区域 → 灌满当前级能量，走正常升级路径（若离约定的保留项）
                // ② 点 SCORE 区域 → +2500 分，便于测试高难波次与 10000 分邪恶大 BOSS
                // ③ 点右上爱心区域 → 扣 1 血，便于快速预览战败 DDL 压扁 CG 演出
                if (isDebugBuild() && e.getX() < 380 && e.getY() < 125) {
                    addEnergy(energyMax, SystemClock.uptimeMillis());
                    invalidate();
                    return true;
                }
                if (isDebugBuild() && e.getX() < 380 && e.getY() >= 125 && e.getY() < 185) {
                    score += 2500;
                    fxToast = "DEBUG +2500 SCORE";
                    fxToastUntil = SystemClock.uptimeMillis() + 1200;
                    invalidate();
                    return true;
                }
                if (isDebugBuild() && e.getX() > getWidth() - 220 && e.getY() < 90) {
                    invulnUntil = 0;
                    hurt(SystemClock.uptimeMillis());
                    invalidate();
                    return true;
                }
                dragging = true;
                lastTouchX = e.getX();
                lastTouchY = e.getY();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    playerX += e.getX() - lastTouchX;
                    playerY += e.getY() - lastTouchY;
                    lastTouchX = e.getX();
                    lastTouchY = e.getY();
                    clampPlayer();
                    invalidate();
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

    private boolean isDebugBuild() {
        try {
            return (getContext().getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        } catch (Throwable t) {
            return false;
        }
    }

    private void clampPlayer() {
        float half = playerW / 2f + 2 * PX;
        if (playerX < half) playerX = half;
        if (playerX > getWidth() - half) playerX = getWidth() - half;
        float top = getHeight() * 0.28f;
        if (playerY < top) playerY = top;
        if (playerY > getHeight() - 14 * PX) playerY = getHeight() - 14 * PX;
    }

    private boolean slowActive(long now) { return now < slowUntil; }

    /** 当前综合威胁系数（0.0 起步，10000 分 ≈ 10.0）。 */
    private float threatFactor() {
        return score / 1000f;
    }

    /** 敌方血量平滑倍率：前期保持友好，中后期同步玩家成长，不会秒清溢弹。 */
    private float enemyHpScale() {
        float t = threatFactor();
        float lvBoost = (level > 8) ? (level - 8) * 0.085f : 0f;
        return 1f + t * 0.65f + lvBoost;
    }

    /** 加能量；升级时加攻速，每 10 级抽一个效果（数值契约不可擅改）。 */
    private void addEnergy(float v, long now) {
        energy += v;
        while (energy >= energyMax) {
            energy -= energyMax;
            level++;
            energyMax += 25f;
            levelFlashUntil = now + 900;
            if (level % 10 == 0) rollEffect(now);
        }
    }

    private void rollEffect(long now) {
        List<Integer> pool = new ArrayList<>();
        for (int i = 0; i < fxLevel.length; i++) if (fxLevel[i] == 0) pool.add(i);
        int pick;
        if (pool.isEmpty()) {
            pick = rnd.nextInt(fxLevel.length);
        } else {
            pick = pool.get(rnd.nextInt(pool.size()));
        }
        fxLevel[pick]++;
        fxToast = "GET: " + FX_NAMES[pick] + (fxLevel[pick] > 1 ? " Lv" + fxLevel[pick] : "");
        fxToastUntil = now + 2200;
    }

    private long fireInterval() {
        return (long) Math.max(55, FIRE_INTERVAL_BASE * Math.pow(0.94, level - 1));
    }

    private void fire() {
        int lanes = 1 + level / 10;
        if (lanes > 6) lanes = 6; // 防止超高 lv 弹道过宽
        boolean whale = (shipType == SHIP_WHALE);
        float speed = whale ? BULLET_SPEED * 0.92f : BULLET_SPEED * 1.14f;
        float spacing = (whale ? 3.5f : 2.3f) * PX;
        float bw = whale ? 1.55f * PX : 1.0f * PX;
        float bh = whale ? 2.4f * PX : 2.8f * PX;

        for (int i = 0; i < lanes; i++) {
            float idxOff = i - (lanes - 1) / 2f;
            float off = idxOff * spacing;
            float vx = whale ? idxOff * 0.58f : 0f;
            float vy = (float) -Math.sqrt(Math.max(16f, speed * speed - vx * vx));
            Bullet b = new Bullet(playerX + off, playerY - 8 * PX, vx, vy, bw, bh);
            applyBulletPerks(b);
            addPlayerBullet(b);
        }
    }

    private void fireWingmen() {
        if (wingmanCount <= 0) return;
        float speed = BULLET_SPEED * 1.05f;
        for (int s = 0; s < wingmanCount; s++) {
            float side = (wingmanCount == 1) ? -1f : (s == 0 ? -1f : 1f);
            float wx = playerX + side * (playerW * 0.95f + 4 * PX);
            float wy = playerY + 2 * PX;
            Bullet b = new Bullet(wx, wy - 4 * PX, 0f, -speed, 0.85f * PX, 2.2f * PX);
            if (fxLevel[FX_PIERCE] > 0) b.pierceLeft = Math.max(1, fxLevel[FX_PIERCE] / 2);
            if (fxLevel[FX_HOMING] > 0) b.homing = true;
            addPlayerBullet(b);
        }
    }

    private void applyBulletPerks(Bullet b) {
        if (fxLevel[FX_PIERCE] > 0) b.pierceLeft = fxLevel[FX_PIERCE];
        if (fxLevel[FX_BOUNCE] > 0) b.bounceLeft = Math.min(5, fxLevel[FX_BOUNCE] * 2 + 1);
        if (fxLevel[FX_HOMING] > 0) b.homing = true;
        if (fxLevel[FX_BOMB] > 0) b.bombR = (3.2f + fxLevel[FX_BOMB] * 0.8f) * PX * 2f;
    }

    private void addPlayerBullet(Bullet b) {
        if (bullets.size() >= MAX_PLAYER_BULLETS) {
            bullets.remove(0);
        }
        bullets.add(b);
    }

    private void addEnemyShot(float x, float y, float vx, float vy, float r, int color) {
        if (enemyShots.size() >= MAX_ENEMY_SHOTS) {
            enemyShots.remove(0);
        }
        enemyShots.add(new EnemyShot(x, y, vx, vy, r, color));
    }

    private void spawnParticles(float x, float y, int color, int count, float speed) {
        for (int i = 0; i < count; i++) {
            if (particles.size() >= MAX_PARTICLES) particles.remove(0);
            double ang = rnd.nextDouble() * Math.PI * 2.0;
            float sp = speed * (0.35f + rnd.nextFloat() * 0.85f);
            float sz = PX * (0.7f + rnd.nextFloat() * 0.9f);
            particles.add(new Particle(x, y, (float) Math.cos(ang) * sp, (float) Math.sin(ang) * sp,
                    sz, color, 260f + rnd.nextFloat() * 240f));
        }
    }

    private void triggerShake(long now, long durationMs, float amp) {
        shakeUntil = Math.max(shakeUntil, now + durationMs);
        shakeAmp = Math.max(shakeAmp, amp);
    }

    private void showBanner(String title, String sub, int color, long now, long durationMs) {
        bannerText = title;
        bannerSub = sub;
        bannerColor = color;
        bannerUntil = now + durationMs;
    }

    private void tick(long dt, long now) {
        if (over || getWidth() <= 0 || getHeight() <= 0) return;
        float k = dt / 16f;
        boolean slow = slowActive(now);
        float kEnemy = slow ? k * SLOW_SCALE : k;
        long dtEnemy = slow ? Math.max(1L, (long) (dt * SLOW_SCALE)) : dt;

        // 僚机倒计时
        if (wingmanCount > 0 && now >= wingmanUntil) {
            wingmanCount = 0;
        }

        // 铃铛清弹冲击波动画
        if (now < bellWaveUntil) {
            bellWaveR += 28f * k;
        }

        // ---- 我方自动开火 + 僚机开火（不受子弹时间影响）----
        fireAcc += dt;
        long fi = fireInterval();
        while (fireAcc >= fi) {
            fireAcc -= fi;
            fire();
        }
        if (wingmanCount > 0) {
            wingFireAcc += dt;
            if (wingFireAcc >= 250) {
                wingFireAcc -= 250;
                fireWingmen();
            }
        }

        // ---- 10,000 分邪恶大 BOSS 触发与警告 ----
        if (boss == null && !bossWarning && score >= nextBossScore) {
            bossWarning = true;
            bossWarnUntil = now + 2200;
            bossCycle++;
            showBanner("⚠ WARNING // EVIL BOSS ⚠",
                    "深渊截稿魔王 · 404 OVERLORD" + (bossCycle > 1 ? " MK-" + bossCycle : ""),
                    0xFFFF3B6B, now, 2200);
            triggerShake(now, 450, 7f);
        }
        if (bossWarning && now >= bossWarnUntil) {
            bossWarning = false;
            spawnEvilBoss();
        }

        // ---- 常规敌机与 DDL 母舰刷新（Boss 警告与 Boss 战期间暂停常规刷新）----
        if (boss == null && !bossWarning) {
            spawnAcc += dtEnemy;
            long gap = (long) Math.max(210, 520 - score / 14);
            if (spawnAcc >= gap) {
                spawnAcc = 0;
                if (enemies.size() < MAX_ENEMIES) {
                    spawnWave();
                }
            }

            bigAcc += dtEnemy;
            if (score >= 500 && bigAcc > 2400 && score / 500 > ddlSpawnedAt / 500) {
                bigAcc = 0;
                ddlSpawnedAt = score;
                spawnDdl();
            }
        }

        // ---- Boss 更新 ----
        if (boss != null) {
            updateBoss(boss, dtEnemy, kEnemy, now);
        }

        // ---- 我方子弹（不受子弹时间影响）----
        int w = getWidth(), h = getHeight();
        for (int i = bullets.size() - 1; i >= 0; i--) {
            Bullet b = bullets.get(i);
            if (b.homing) steerTowardTarget(b, k);
            b.x += b.vx * k;
            b.y += b.vy * k;

            // 反弹：左右墙 + 顶；最多 bounceLeft 次
            if (b.x < 0 || b.x > w) {
                if (b.bounceLeft > 0) {
                    b.bounceLeft--;
                    b.vx = -b.vx;
                    b.x = Math.max(2, Math.min(w - 2, b.x));
                    b.lastVictim = null;
                } else {
                    bullets.remove(i);
                    continue;
                }
            }
            if (b.y < 0) {
                if (b.bounceLeft > 0) {
                    b.bounceLeft--;
                    b.vy = -b.vy;
                    b.y = 2;
                    b.lastVictim = null;
                } else {
                    bullets.remove(i);
                    continue;
                }
            }
            if (b.y > h + 40) { bullets.remove(i); continue; }

            boolean removed = false;

            // 1) 命中大 BOSS
            if (boss != null && b.lastVictim != boss) {
                if (Math.abs(b.x - boss.x) < boss.halfW + b.halfW
                        && Math.abs(b.y - boss.y) < boss.halfH + b.halfH) {
                    damageBoss(1, b.x, b.y, now);
                    b.lastVictim = boss;
                    if (b.bombR > 0) explode(b, now);
                    if (b.pierceLeft > 0) {
                        b.pierceLeft--;
                    } else {
                        bullets.remove(i);
                        removed = true;
                    }
                }
            }
            if (removed) continue;

            // 2) 命中普通 / 精英敌机
            for (int j = enemies.size() - 1; j >= 0; j--) {
                Enemy en = enemies.get(j);
                if (b.lastVictim == en) continue;
                if (Math.abs(b.x - en.x) < en.r + b.halfW + PX
                        && Math.abs(b.y - en.y) < en.r + b.halfH + PX) {
                    damageEnemy(j, 1, b.x, b.y, now);
                    b.lastVictim = en;
                    if (b.bombR > 0) explode(b, now);
                    if (b.pierceLeft > 0) {
                        b.pierceLeft--;
                    } else {
                        bullets.remove(i);
                        removed = true;
                    }
                    break;
                }
            }
            if (removed) continue;
        }

        // ---- 敌机更新 ----
        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy en = enemies.get(i);
            en.age += dtEnemy;
            updateEnemy(en, dtEnemy, kEnemy, w, h);

            if (en.y - en.r > h + 40 || en.x < -en.r * 3 || en.x > w + en.r * 3) {
                enemies.remove(i);
                continue;
            }
            if (hitPlayer(en.x, en.y, en.r * 0.85f)) {
                if (en.type != TYPE_DDL) {
                    spawnParticles(en.x, en.y, enemyMainColor(en.type), 8, 5f);
                    enemies.remove(i);
                }
                hurt(now);
            }
        }

        // ---- 敌弹更新 ----
        for (int i = enemyShots.size() - 1; i >= 0; i--) {
            EnemyShot s = enemyShots.get(i);
            s.x += s.vx * kEnemy;
            s.y += s.vy * kEnemy;
            if (s.y > h + 30 || s.y < -40 || s.x < -30 || s.x > w + 30) {
                enemyShots.remove(i);
                continue;
            }
            if (hitPlayer(s.x, s.y, s.r)) {
                enemyShots.remove(i);
                hurt(now);
                continue;
            }
            if (!s.grazed && graze(s.x, s.y, s.r)) {
                s.grazed = true;
                addEnergy(3f, now);
                spawnParticles(playerX, playerY, 0xFF9BF5D6, 3, 3.2f);
                if (now >= slowReadyAt) {
                    slowUntil = now + SLOW_MS;
                    slowReadyAt = now + SLOW_COOLDOWN_MS;
                }
            }
        }

        // ---- 掉落道具（不受子弹时间减速影响）----
        for (int i = pickups.size() - 1; i >= 0; i--) {
            Pickup p = pickups.get(i);
            p.age += dt;
            p.y += p.vy * k;
            if (p.y > h + 40) {
                pickups.remove(i);
                continue;
            }
            float dist = (float) Math.hypot(p.x - playerX, p.y - playerY);
            if (dist < playerW * 0.8f + 4 * PX) {
                collectPickup(p, now);
                pickups.remove(i);
            }
        }

        // ---- 粒子特效 ----
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle pt = particles.get(i);
            pt.life -= dt;
            if (pt.life <= 0) {
                particles.remove(i);
                continue;
            }
            pt.x += pt.vx * k;
            pt.y += pt.vy * k;
            pt.vx *= 0.96f;
            pt.vy *= 0.96f;
        }
    }

    private void updateEnemy(Enemy en, long dtEnemy, float kEnemy, int w, int h) {
        float shotSpd = Math.min(10.4f, ENEMY_BULLET_SPEED + threatFactor() * 0.25f);
        switch (en.type) {
            case TYPE_SCOUT:
            case TYPE_MINI:
                en.x += en.vx * kEnemy;
                en.y += en.vy * kEnemy;
                break;

            case TYPE_WEAVER:
                en.y += en.vy * kEnemy;
                en.x += (float) Math.sin(en.age / 260f) * 3.8f * kEnemy + en.vx * kEnemy;
                if (en.x < en.r || en.x > w - en.r) {
                    en.vx = -en.vx;
                    en.x = Math.max(en.r, Math.min(w - en.r, en.x));
                }
                break;

            case TYPE_GUNNER:
                en.y += en.vy * kEnemy;
                en.x += en.vx * kEnemy;
                if (en.x < en.r || en.x > w - en.r) en.vx = -en.vx;
                en.fireAcc += dtEnemy;
                long gunGap = Math.max(760, 1150 - (long) (threatFactor() * 45));
                if (en.fireAcc >= gunGap && en.y > 0 && en.y < h * 0.72f) {
                    en.fireAcc = 0;
                    if (score >= 4000) {
                        // 3 向扇形弹
                        addEnemyShot(en.x, en.y + en.r, -2.0f, shotSpd * 0.92f, 2.2f * PX, 0xFFFF5C7A);
                        addEnemyShot(en.x, en.y + en.r, 0f, shotSpd, 2.2f * PX, 0xFFFF5C7A);
                        addEnemyShot(en.x, en.y + en.r, 2.0f, shotSpd * 0.92f, 2.2f * PX, 0xFFFF5C7A);
                    } else if (score >= 1500) {
                        // 双发平行弹
                        addEnemyShot(en.x - 14, en.y + en.r, 0f, shotSpd, 2.1f * PX, 0xFFFF5C7A);
                        addEnemyShot(en.x + 14, en.y + en.r, 0f, shotSpd, 2.1f * PX, 0xFFFF5C7A);
                    } else {
                        addEnemyShot(en.x, en.y + en.r, 0f, shotSpd, 2.2f * PX, 0xFFFF6B9A);
                    }
                }
                break;

            case TYPE_SHIELD:
                en.y += en.vy * kEnemy;
                en.x += en.vx * kEnemy;
                if (en.x < en.r || en.x > w - en.r) en.vx = -en.vx;
                en.fireAcc += dtEnemy;
                if (en.fireAcc >= 1350 && en.y > 0 && en.y < h * 0.70f) {
                    en.fireAcc = 0;
                    addEnemyShot(en.x - en.r * 0.55f, en.y + en.r, -0.7f, shotSpd * 0.88f, 2.4f * PX, 0xFFFFB020);
                    addEnemyShot(en.x + en.r * 0.55f, en.y + en.r, 0.7f, shotSpd * 0.88f, 2.4f * PX, 0xFFFFB020);
                }
                break;

            case TYPE_SPLITTER:
                en.y += en.vy * kEnemy;
                en.x += en.vx * kEnemy;
                if (en.x < en.r || en.x > w - en.r) en.vx = -en.vx;
                break;

            case TYPE_KAMIKAZE:
                if (en.phase == 0) {
                    en.y += en.vy * kEnemy;
                    if (en.y >= h * 0.16f + (en.r * 1.2f)) {
                        en.phase = 1;
                        en.lockTimer = 460f;
                        en.lockX = playerX;
                        en.lockY = playerY;
                    }
                } else if (en.phase == 1) {
                    en.lockTimer -= dtEnemy;
                    en.lockX += (playerX - en.lockX) * 0.12f * kEnemy;
                    en.lockY += (playerY - en.lockY) * 0.12f * kEnemy;
                    if (en.lockTimer <= 0) {
                        en.phase = 2;
                        float dx = en.lockX - en.x;
                        float dy = en.lockY - en.y;
                        float d = (float) Math.hypot(dx, dy);
                        if (d < 1f) d = 1f;
                        float dash = Math.min(13.5f, 10.2f + threatFactor() * 0.35f);
                        en.vx = dx / d * dash;
                        en.vy = dy / d * dash;
                    }
                } else {
                    en.x += en.vx * kEnemy;
                    en.y += en.vy * kEnemy;
                }
                break;

            case TYPE_SWEEPER:
                en.x += en.vx * kEnemy;
                en.y += (float) Math.sin(en.age / 240f) * 1.1f * kEnemy + en.vy * kEnemy;
                en.fireAcc += dtEnemy;
                if (en.fireAcc >= 560 && en.x > 20 && en.x < w - 20) {
                    en.fireAcc = 0;
                    addEnemyShot(en.x, en.y + en.r, 0f, shotSpd * 0.95f, 2.0f * PX, 0xFFFF85A1);
                }
                break;

            case TYPE_DDL:
                if (en.y < h * 0.18f) {
                    en.y += en.vy * kEnemy;
                } else {
                    en.y += en.vy * 0.18f * kEnemy;
                    en.x += en.vx * kEnemy;
                    if (en.x < en.r + 12 || en.x > w - en.r - 12) {
                        en.vx = -en.vx;
                        en.x = Math.max(en.r + 12, Math.min(w - en.r - 12, en.x));
                    }
                }
                en.fireAcc += dtEnemy;
                if (en.fireAcc >= 760) {
                    en.fireAcc = 0;
                    // 3 向扇形 + 瞄准中心弹
                    addEnemyShot(en.x, en.y + en.r, -2.4f, shotSpd * 0.9f, 2.4f * PX, 0xFFFF6B9A);
                    addEnemyShot(en.x, en.y + en.r, 0f, shotSpd, 2.5f * PX, 0xFFFF9A3C);
                    addEnemyShot(en.x, en.y + en.r, 2.4f, shotSpd * 0.9f, 2.4f * PX, 0xFFFF6B9A);
                }
                break;
        }
    }

    private void damageEnemy(int index, int dmg, float hitX, float hitY, long now) {
        if (index < 0 || index >= enemies.size()) return;
        Enemy en = enemies.get(index);
        en.hitFlashUntil = now + 65;

        // 圣盾重装先吃盾
        if (en.shieldHp > 0) {
            int absorb = Math.min(en.shieldHp, dmg);
            en.shieldHp -= absorb;
            dmg -= absorb;
            spawnParticles(hitX, hitY, 0xFFFFF3B0, 4, 3.8f);
            if (en.shieldHp == 0) {
                spawnParticles(en.x, en.y, 0xFFFFD166, 12, 6.2f);
            }
            if (dmg <= 0) return;
        }

        en.hp -= dmg;
        if (en.hp <= 0) {
            killEnemy(index, now);
        }
    }

    private void killEnemy(int index, long now) {
        if (index < 0 || index >= enemies.size()) return;
        Enemy en = enemies.remove(index);
        score += en.score;
        addEnergy(10f, now);
        int mainColor = enemyMainColor(en.type);
        spawnParticles(en.x, en.y, mainColor, en.type == TYPE_DDL ? 24 : 9, en.type == TYPE_DDL ? 7.5f : 5.0f);

        // 裂变水母死后分裂 2 个高速子体
        if (en.type == TYPE_SPLITTER) {
            int miniHp = Math.max(1, Math.round(1.3f * enemyHpScale()));
            Enemy m1 = new Enemy(en.x - 16, en.y, -2.4f, en.vy + 1.8f, miniHp, TYPE_MINI, 3 * PX, 12);
            Enemy m2 = new Enemy(en.x + 16, en.y, 2.4f, en.vy + 1.8f, miniHp, TYPE_MINI, 3 * PX, 12);
            enemies.add(m1);
            enemies.add(m2);
        }

        // 掉落道具：DDL 母舰必掉 1 枚；护盾/裂变/扫射精英 18% 概率掉落
        if (en.type == TYPE_DDL) {
            triggerShake(now, 240, 6f);
            int dropType = (wingmanCount < 2 && rnd.nextFloat() < 0.55f) ? PICKUP_WINGMAN : PICKUP_BELL;
            pickups.add(new Pickup(en.x, en.y, dropType));
        } else if ((en.type == TYPE_SHIELD || en.type == TYPE_SPLITTER || en.type == TYPE_SWEEPER)
                && rnd.nextFloat() < 0.18f) {
            int dropType = rnd.nextBoolean() ? PICKUP_BELL : PICKUP_WINGMAN;
            pickups.add(new Pickup(en.x, en.y, dropType));
        }
    }

    private void collectPickup(Pickup p, long now) {
        if (p.type == PICKUP_BELL) {
            // 🔔 星光铃铛：全屏清弹 + 冲击波伤害 + 1 秒短暂护盾
            int cleared = enemyShots.size();
            for (EnemyShot s : enemyShots) {
                spawnParticles(s.x, s.y, 0xFFFFD166, 2, 3.0f);
            }
            enemyShots.clear();
            score += cleared * 15;
            if (cleared > 0) addEnergy(cleared * 1.5f, now);

            int waveDmg = 10 + level;
            for (int j = enemies.size() - 1; j >= 0; j--) {
                damageEnemy(j, waveDmg, enemies.get(j).x, enemies.get(j).y, now);
            }
            if (boss != null) {
                damageBoss(28, boss.x, boss.y, now);
            }
            invulnUntil = Math.max(invulnUntil, now + 1000);
            bellWaveX = playerX;
            bellWaveY = playerY;
            bellWaveR = 24f;
            bellWaveUntil = now + 520;
            triggerShake(now, 220, 5.5f);
            fxToast = "🔔 星光铃铛！消弹 +" + cleared;
            fxToastUntil = now + 1800;
        } else {
            // 🛸 姐妹僚机：升级至 1→2 架，续航 16 秒
            wingmanCount = Math.min(2, wingmanCount + 1);
            wingmanUntil = now + 16000;
            spawnParticles(playerX, playerY, 0xFF7CF2D8, 12, 4.5f);
            String partner = (shipType == SHIP_CAT) ? "蓝鲸僚机" : "紫猫僚机";
            fxToast = "✦ " + partner + " x" + wingmanCount + " 护航！";
            fxToastUntil = now + 1800;
        }
    }

    // =========================================================================
    // 10,000 分 邪恶大 BOSS（深渊截稿魔王 // 404 OVERLORD）
    // =========================================================================

    private void spawnEvilBoss() {
        Boss b = new Boss();
        b.cycle = bossCycle;
        b.x = getWidth() / 2f;
        b.y = -90f;
        b.targetY = Math.max(320f, getHeight() * 0.25f);
        b.maxHp = 440 + (bossCycle - 1) * 300 + level * 14;
        b.hp = b.maxHp;
        b.laserState = 0;
        boss = b;
    }

    private void updateBoss(Boss b, long dtEnemy, float kEnemy, long now) {
        int w = getWidth(), h = getHeight();
        b.age += dtEnemy;

        // 入场下降
        if (b.y < b.targetY) {
            b.y += 3.2f * kEnemy;
            if (b.y > b.targetY) b.y = b.targetY;
            return;
        }

        float hpRatio = b.hp / (float) Math.max(1, b.maxHp);
        int phase = (hpRatio > 0.65f) ? 1 : (hpRatio > 0.30f ? 2 : 3);

        // 横向巡航（阶段 3 发射激光期间微稳）
        float cruiseSpeed = (phase == 3 && b.laserState == 2) ? 0.35f : (phase == 2 ? 1.35f : 1.0f);
        float margin = b.halfW + 18f;
        float span = Math.max(20f, w / 2f - margin);
        b.x = w / 2f + (float) Math.sin(b.age / 1350f * cruiseSpeed) * span;

        float shotSpd = Math.min(10.8f, ENEMY_BULLET_SPEED + 1.0f + b.cycle * 0.4f);

        // ---- 阶段 3 终焉激光状态机 ----
        if (phase == 3) {
            if (b.laserState == 0) {
                b.laserTimer += dtEnemy;
                if (b.laserTimer >= 3600f) {
                    b.laserState = 1;
                    b.laserTimer = 1050f;
                    b.laserX = playerX;
                }
            } else if (b.laserState == 1) {
                b.laserTimer -= dtEnemy;
                // 前 0.55 秒缓慢追踪，后 0.50 秒锁定位置确保可干净闪避
                if (b.laserTimer > 500f) {
                    b.laserX += (playerX - b.laserX) * 0.08f * kEnemy;
                }
                if (b.laserTimer <= 0) {
                    b.laserState = 2;
                    b.laserTimer = 900f;
                    triggerShake(now, 320, 6.5f);
                }
            } else if (b.laserState == 2) {
                b.laserTimer -= dtEnemy;
                // 激光命中判定（宽度 ±22px）
                if (playerY > b.y + b.halfH * 0.5f && Math.abs(playerX - b.laserX) < 22f + HIT_R * PX) {
                    hurt(now);
                }
                if (b.laserTimer <= 0) {
                    b.laserState = 0;
                    b.laserTimer = 0;
                }
            }
        } else {
            b.laserState = 0;
        }

        // ---- 阶段弹幕模式 ----
        b.patternAcc += dtEnemy;
        long pGap = (phase == 1) ? 920 : (phase == 2 ? 620 : 760);
        if (b.patternAcc >= pGap) {
            b.patternAcc = 0;
            b.patternStep++;
            if (phase == 1) {
                if (b.patternStep % 2 == 0) {
                    // 5 向绯红扇形齐射
                    for (int k = -2; k <= 2; k++) {
                        float ang = (float) Math.toRadians(90 + k * 15);
                        addEnemyShot(b.x, b.y + b.halfH * 0.7f,
                                (float) Math.cos(ang) * shotSpd,
                                (float) Math.sin(ang) * shotSpd,
                                2.4f * PX, 0xFFFF3B6B);
                    }
                } else {
                    // 双肩瞄准弹
                    fireAimed(b.x - b.halfW * 0.72f, b.y + b.halfH * 0.4f, shotSpd * 1.05f, 0xFFFF9A3C);
                    fireAimed(b.x + b.halfW * 0.72f, b.y + b.halfH * 0.4f, shotSpd * 1.05f, 0xFFFF9A3C);
                }
            } else if (phase == 2) {
                // 旋转 8 弹螺旋星环（极佳的擦弹子弹时间舞台！）
                b.spiralAngle += 0.34f;
                int spokes = 8;
                for (int s = 0; s < spokes; s++) {
                    float ang = b.spiralAngle + (float) (s * Math.PI * 2.0 / spokes);
                    addEnemyShot(b.x, b.y + 12,
                            (float) Math.cos(ang) * shotSpd * 0.78f,
                            (float) Math.sin(ang) * shotSpd * 0.78f,
                            2.2f * PX, (s % 2 == 0) ? 0xFFFF3B6B : 0xFFC08CFF);
                }
            } else {
                // 阶段 3 暴走双翼交叉弹雨
                for (int k = -1; k <= 1; k++) {
                    float angL = (float) Math.toRadians(82 + k * 16);
                    float angR = (float) Math.toRadians(98 + k * 16);
                    addEnemyShot(b.x - b.halfW * 0.7f, b.y + b.halfH * 0.5f,
                            (float) Math.cos(angL) * shotSpd * 0.95f,
                            (float) Math.sin(angL) * shotSpd * 0.95f, 2.3f * PX, 0xFFFF5C7A);
                    addEnemyShot(b.x + b.halfW * 0.7f, b.y + b.halfH * 0.5f,
                            (float) Math.cos(angR) * shotSpd * 0.95f,
                            (float) Math.sin(angR) * shotSpd * 0.95f, 2.3f * PX, 0xFFFFB020);
                }
            }
        }

        // 阶段 2/3 周期性召唤护卫小机
        if (phase >= 2) {
            b.escortAcc += dtEnemy;
            if (b.escortAcc >= 4800 && enemies.size() < 6) {
                b.escortAcc = 0;
                int eHp = Math.max(4, Math.round(2.4f * enemyHpScale()));
                enemies.add(new Enemy(Math.max(50, b.x - b.halfW), b.y + 20, -1.2f, 4.4f, eHp, TYPE_SCOUT, 5 * PX, 20));
                enemies.add(new Enemy(Math.min(w - 50, b.x + b.halfW), b.y + 20, 1.2f, 4.4f, eHp, TYPE_SCOUT, 5 * PX, 20));
            }
        }
    }

    private void fireAimed(float sx, float sy, float speed, int color) {
        float dx = playerX - sx;
        float dy = playerY - sy;
        float d = (float) Math.hypot(dx, dy);
        if (d < 1f) d = 1f;
        addEnemyShot(sx, sy, dx / d * speed, dy / d * speed, 2.3f * PX, color);
    }

    private void damageBoss(int dmg, float hitX, float hitY, long now) {
        if (boss == null) return;
        boss.hp -= dmg;
        boss.hitFlashUntil = now + 55;
        spawnParticles(hitX, hitY, 0xFFFF9A3C, 2, 3.2f);
        if (boss.hp <= 0) {
            float bx = boss.x, by = boss.y;
            boss = null;
            nextBossScore = Math.max(nextBossScore + 10000, ((score / 10000) + 1) * 10000);
            ddlSpawnedAt = score;

            // 清场敌弹转化为得分火花
            int cleared = enemyShots.size();
            for (EnemyShot s : enemyShots) {
                spawnParticles(s.x, s.y, 0xFFFFD166, 2, 4.2f);
            }
            enemyShots.clear();
            int bonus = 1500 + cleared * 15;
            score += bonus;
            addEnergy(60f, now);
            if (lives < MAX_LIVES) lives++;

            spawnParticles(bx, by, 0xFFFF3B6B, 36, 9.5f);
            spawnParticles(bx, by, 0xFFFFD166, 28, 7.5f);
            triggerShake(now, 520, 9f);
            pickups.add(new Pickup(bx - 36, by, PICKUP_WINGMAN));
            pickups.add(new Pickup(bx + 36, by, PICKUP_BELL));
            showBanner("★ EVIL BOSS DEFEATED! ★",
                    "深渊魔王击破！奖励 +" + bonus + " 分 · 生命 +1",
                    0xFFFFD166, now, 2800);
        }
    }

    /** 爆破：对命中点周围造成范围伤害。 */
    private void explode(Bullet b, long now) {
        spawnParticles(b.x, b.y, 0xFFFF9A3C, 6, 4.8f);
        if (boss != null) {
            float db = (float) Math.hypot(boss.x - b.x, boss.y - b.y);
            if (db <= b.bombR + boss.halfW * 0.7f) {
                damageBoss(2, b.x, b.y, now);
            }
        }
        for (int j = enemies.size() - 1; j >= 0; j--) {
            Enemy en = enemies.get(j);
            float d = (float) Math.hypot(en.x - b.x, en.y - b.y);
            if (d <= b.bombR + en.r) {
                damageEnemy(j, 2, en.x, en.y, now);
            }
        }
    }

    /** 追踪：把速度方向缓慢转向最近的敌机或 Boss（转向率 0.10 契约不变）。 */
    private void steerTowardTarget(Bullet b, float k) {
        float tx = 0, ty = 0;
        boolean hasTarget = false;
        float bestD = Float.MAX_VALUE;
        if (boss != null && boss.y > 0) {
            float d = (float) Math.hypot(boss.x - b.x, boss.y - b.y);
            bestD = d;
            tx = boss.x; ty = boss.y;
            hasTarget = true;
        }
        for (Enemy en : enemies) {
            if (en.y < -en.r) continue;
            float d = (float) Math.hypot(en.x - b.x, en.y - b.y);
            if (d < bestD) {
                bestD = d;
                tx = en.x; ty = en.y;
                hasTarget = true;
            }
        }
        if (!hasTarget) return;
        float dx = tx - b.x, dy = ty - b.y;
        float len = (float) Math.hypot(dx, dy);
        if (len < 0.001f) return;
        float wantX = dx / len * b.speed;
        float wantY = dy / len * b.speed;
        float turn = 0.10f * k;
        b.vx += (wantX - b.vx) * turn;
        b.vy += (wantY - b.vy) * turn;
        float cur = (float) Math.hypot(b.vx, b.vy);
        if (cur > 0.001f) {
            b.vx = b.vx / cur * b.speed;
            b.vy = b.vy / cur * b.speed;
        }
    }

    private boolean graze(float x, float y, float r) {
        float hit = HIT_R * PX;
        float d = (float) Math.hypot(x - playerX, y - playerY);
        return d > hit + r * 0.6f && d < (GRAZE_R * PX + r);
    }

    private boolean hitPlayer(float x, float y, float r) {
        if (SystemClock.uptimeMillis() < invulnUntil) return false;
        float hit = HIT_R * PX;
        return Math.abs(x - playerX) < hit + r * 0.6f && Math.abs(y - playerY) < hit + r * 0.6f;
    }

    private void hurt(long now) {
        lives--;
        invulnUntil = now + 1600;
        triggerShake(now, 260, 7f);
        spawnParticles(playerX, playerY, 0xFFFF6B9A, 14, 6f);
        if (lives <= 0) {
            over = true;
            overAt = now;
            dragging = false;
            newRecord = score > best;
            if (listener != null) listener.onGameOver(score, Math.max(best, score), newRecord);
        }
    }

    // =========================================================================
    // 敌机波次生成（随分数逐步解锁新兵种 + 编队突进）
    // =========================================================================

    private void spawnWave() {
        int w = getWidth();
        float hpScale = enemyHpScale();
        float vyBase = Math.min(8.8f, 4.1f + rnd.nextFloat() * 1.2f + threatFactor() * 0.42f);

        // ≥ 600 分偶尔刷 3 机 V 字编队突进
        if (score >= 600 && rnd.nextFloat() < 0.14f && enemies.size() <= MAX_ENEMIES - 3) {
            float cx = 110 + rnd.nextFloat() * Math.max(1, w - 220);
            int hp = Math.max(2, Math.round(2.0f * hpScale));
            enemies.add(new Enemy(cx, -40, 0f, vyBase + 0.6f, hp, TYPE_SCOUT, 5 * PX, 15));
            enemies.add(new Enemy(cx - 64, -84, 0f, vyBase + 0.6f, hp, TYPE_SCOUT, 5 * PX, 15));
            enemies.add(new Enemy(cx + 64, -84, 0f, vyBase + 0.6f, hp, TYPE_SCOUT, 5 * PX, 15));
            return;
        }

        // 按当前分数池动态抽兵种
        int roll = rnd.nextInt(100);
        int type;
        if (score >= 1800 && roll < 11) {
            type = TYPE_SWEEPER;
        } else if (score >= 1200 && roll < 23) {
            type = TYPE_KAMIKAZE;
        } else if (score >= 800 && roll < 36) {
            type = TYPE_SPLITTER;
        } else if (score >= 400 && roll < 49) {
            type = TYPE_SHIELD;
        } else if (roll < 66) {
            type = TYPE_GUNNER;
        } else if (roll < 83) {
            type = TYPE_WEAVER;
        } else {
            type = TYPE_SCOUT;
        }

        float sx = 52 + rnd.nextFloat() * Math.max(1, w - 104);
        switch (type) {
            case TYPE_SCOUT: {
                int hp = Math.max(2, Math.round(2.0f * hpScale));
                enemies.add(new Enemy(sx, -46, 0f, vyBase + 0.5f, hp, TYPE_SCOUT, 5 * PX, 12));
                break;
            }
            case TYPE_WEAVER: {
                int hp = Math.max(2, Math.round(2.2f * hpScale));
                enemies.add(new Enemy(sx, -50, rnd.nextBoolean() ? 1.5f : -1.5f, vyBase * 0.9f,
                        hp, TYPE_WEAVER, 5 * PX, 18));
                break;
            }
            case TYPE_GUNNER: {
                int hp = Math.max(3, Math.round(3.4f * hpScale));
                enemies.add(new Enemy(sx, -62, rnd.nextBoolean() ? 1.4f : -1.4f, vyBase * 0.78f,
                        hp, TYPE_GUNNER, 7 * PX, 35));
                break;
            }
            case TYPE_SHIELD: {
                int hp = Math.max(5, Math.round(4.6f * hpScale));
                int sh = Math.max(4, Math.round(3.8f * hpScale));
                Enemy e = new Enemy(sx, -72, rnd.nextBoolean() ? 1.0f : -1.0f, vyBase * 0.55f,
                        hp, TYPE_SHIELD, 8 * PX, 65);
                e.shieldHp = sh;
                e.maxShieldHp = sh;
                enemies.add(e);
                break;
            }
            case TYPE_SPLITTER: {
                int hp = Math.max(4, Math.round(3.8f * hpScale));
                enemies.add(new Enemy(sx, -60, rnd.nextBoolean() ? 1.3f : -1.3f, vyBase * 0.74f,
                        hp, TYPE_SPLITTER, 7 * PX, 50));
                break;
            }
            case TYPE_KAMIKAZE: {
                int hp = Math.max(2, Math.round(2.3f * hpScale));
                enemies.add(new Enemy(sx, -50, 0f, vyBase * 0.9f, hp, TYPE_KAMIKAZE, 5 * PX, 45));
                break;
            }
            case TYPE_SWEEPER: {
                boolean fromLeft = rnd.nextBoolean();
                float startX = fromLeft ? -44f : (w + 44f);
                float startY = Math.max(150f, getHeight() * (0.16f + rnd.nextFloat() * 0.16f));
                float hSpeed = (fromLeft ? 1f : -1f) * (5.2f + Math.min(2.6f, threatFactor() * 0.25f));
                int hp = Math.max(4, Math.round(3.6f * hpScale));
                enemies.add(new Enemy(startX, startY, hSpeed, 0.35f, hp, TYPE_SWEEPER, 6 * PX, 55));
                break;
            }
        }
    }

    private void spawnDdl() {
        int hp = Math.round(40 + threatFactor() * 22f + Math.max(0, level - 8) * 2.5f);
        Enemy e = new Enemy(getWidth() / 2f, -26 * PX, 1.9f, 2.2f, hp, TYPE_DDL, 20 * PX, 200);
        enemies.add(e);
    }

    private int enemyMainColor(int type) {
        switch (type) {
            case TYPE_SCOUT: return 0xFFFFD166;
            case TYPE_WEAVER: return 0xFFC08CFF;
            case TYPE_GUNNER: return 0xFFFF5C7A;
            case TYPE_SHIELD: return 0xFFF59E0B;
            case TYPE_SPLITTER: return 0xFFF43F5E;
            case TYPE_MINI: return 0xFFFB7185;
            case TYPE_KAMIKAZE: return 0xFFFF6B2B;
            case TYPE_SWEEPER: return 0xFFFBBF24;
            case TYPE_DDL: return 0xFFE11D48;
            default: return 0xFFFFD166;
        }
    }

    // =========================================================================
    // 渲染（像素战机轮廓 + 双层星海 + BOSS + 僚机/铃铛 + 清晰 HUD）
    // =========================================================================

    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        long dt = Math.min(48, Math.max(1, now - lastFrame));
        lastFrame = now;
        if (!over) {
            tick(dt, now);
        }
        // 战败后继续刷新，驱动：静止变灰 → 小若依被 DDL 压扁微像素 CG → 弹出 RETRY
        postInvalidateOnAnimation();

        int w = getWidth(), h = getHeight();
        long sceneNow = over ? overAt : now;
        boolean slow = slowActive(sceneNow);

        // 战败阶段 1：画面静止并渐进褪色成黑白灰阶
        int graySave = -1;
        if (over) {
            float grayT = Math.min(1f, Math.max(0f, (now - overAt) / (float) DEFEAT_GRAY_MS));
            grayMatrix.setSaturation(1f - grayT);
            grayLayerPaint.setColorFilter(new ColorMatrixColorFilter(grayMatrix));
            graySave = c.saveLayer(0, 0, w, h, grayLayerPaint);
        }

        c.save();
        if (!over && sceneNow < shakeUntil) {
            float sx = (rnd.nextFloat() * 2f - 1f) * shakeAmp;
            float sy = (rnd.nextFloat() * 2f - 1f) * shakeAmp;
            c.translate(sx, sy);
        }

        // ---- 1. 双层视差星海背景 ----
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF100E20);
        c.drawRect(0, 0, w, h, paint);

        // 远景微星
        paint.setColor(0xFF28224A);
        for (int i = 0; i < 36; i++) {
            int sx = (int) ((i * 173L + 31) % Math.max(1, w));
            int sy = (int) ((i * 97L + (sceneNow / 16)) % Math.max(1, h));
            c.drawRect(sx, sy, sx + PX * 0.7f, sy + PX * 0.7f, paint);
        }
        // 近景星尘
        paint.setColor(boss != null ? 0xFF472044 : 0xFF3A316B);
        for (int i = 0; i < 24; i++) {
            int sx = (int) ((i * 227L + 71) % Math.max(1, w));
            int sy = (int) ((i * 131L + (sceneNow / 6)) % Math.max(1, h));
            c.drawRect(sx, sy, sx + PX, sy + PX * 1.6f, paint);
        }

        // 铃铛全屏清弹冲击波光环
        if (sceneNow < bellWaveUntil) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8f);
            paint.setColor(0xCCFFD166);
            c.drawCircle(bellWaveX, bellWaveY, bellWaveR, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        // ---- 2. 我方子弹（严格统一 BULLET_COLOR）----
        paint.setColor(BULLET_COLOR);
        for (Bullet b : bullets) {
            c.drawRect(b.x - b.halfW, b.y - b.halfH * 2f, b.x + b.halfW, b.y + b.halfH * 0.4f, paint);
        }

        // ---- 3. 掉落道具（星光铃铛 / 姐妹僚机）----
        for (Pickup p : pickups) {
            drawPickup(c, p, sceneNow);
        }

        // ---- 4. 敌机（每种独特像素轮廓）----
        for (Enemy en : enemies) {
            drawEnemy(c, en, sceneNow);
        }

        // ---- 5. 邪恶大 BOSS ----
        if (boss != null) {
            drawBoss(c, boss, sceneNow, h);
        }

        // ---- 6. 敌弹（高对比外框 + 亮芯，绝不与我方青色混）----
        for (EnemyShot s : enemyShots) {
            paint.setColor(s.color);
            c.drawRect(s.x - s.r, s.y - s.r, s.x + s.r, s.y + s.r, paint);
            paint.setColor(0xFFFFF4F6);
            float ir = s.r * 0.45f;
            c.drawRect(s.x - ir, s.y - ir, s.x + ir, s.y + ir, paint);
        }

        // ---- 7. 粒子特效 ----
        for (Particle pt : particles) {
            int alpha = Math.max(0, Math.min(255, (int) (255 * (pt.life / pt.maxLife))));
            paint.setColor((alpha << 24) | (pt.color & 0x00FFFFFF));
            c.drawRect(pt.x - pt.size / 2f, pt.y - pt.size / 2f,
                    pt.x + pt.size / 2f, pt.y + pt.size / 2f, paint);
        }

        // ---- 8. 僚机 + 玩家机体 ----
        drawWingmen(c, sceneNow);
        boolean blink = !over && sceneNow < invulnUntil && ((sceneNow / 110) % 2 == 0);
        if (!blink) {
            drawPlayerShip(c, playerX, playerY, shipType, sceneNow);
        }

        c.restore();

        // 子弹时间屏幕青蓝滤镜
        if (slow) {
            paint.setColor(0x1836E0A8);
            c.drawRect(0, 0, w, h, paint);
        }

        // ---- 9. HUD & 横幅 ----
        drawHud(c, w, h, sceneNow, slow);

        if (graySave != -1) {
            c.restoreToCount(graySave);
        }

        // ---- 10. 战败三段演出：静止变灰 → 微像素「小若依被 DDL 压扁」CG → 弹出 RETRY ----
        if (over) {
            drawDefeatSequence(c, w, h, now);
        }
    }

    // =========================================================================
    // 战败 CG 演出：静止变灰 → 小若依被巨大 DDL 压扁（微像素动画）→ 弹出 RETRY
    // =========================================================================

    private void drawDefeatSequence(Canvas c, int w, int h, long now) {
        long elapsed = Math.max(0L, now - overAt);
        float grayT = Math.min(1f, elapsed / (float) DEFEAT_GRAY_MS);

        // 渐进冷灰暗幕，烘托静止变灰的战败氛围
        int dimAlpha = (int) (grayT * 150);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor((dimAlpha << 24) | 0x0C0B16);
        c.drawRect(0, 0, w, h, paint);

        if (elapsed < DEFEAT_GRAY_MS) {
            // 第一拍：纯静止 + 变灰，给足 0.72 秒定格停顿
            return;
        }

        long cgMs = elapsed - DEFEAT_GRAY_MS; // CG 内部计时（0ms 起）
        float cgW = Math.min(w - 64f, 860f);
        float cgH = Math.min(h * 0.34f, 470f);
        float left = (w - cgW) / 2f;
        float top = h * 0.22f;

        // 开窗小动画（前 140ms 弹性展开）
        float openT = Math.min(1f, cgMs / 140f);
        // 压扁撞击时刻（cgMs = 850ms）剧烈微震动
        float shakeX = 0f, shakeY = 0f;
        if (cgMs >= 850 && cgMs < 1180) {
            float decay = 1f - (cgMs - 850) / 330f;
            float amp = 14f * decay;
            shakeX = (float) Math.sin(cgMs * 0.14) * amp;
            shakeY = (float) Math.cos(cgMs * 0.19) * amp * 0.7f;
        }

        c.save();
        c.translate(shakeX, shakeY);
        if (openT < 1f) {
            c.scale(1f, Math.max(0.08f, openT), w / 2f, top + cgH / 2f);
        }

        // ---- CG 8-bit 赛博画框 ----
        paint.setColor(0xFF0E0B1D);
        c.drawRect(left - 6, top - 6, left + cgW + 6, top + cgH + 6, paint);
        paint.setColor(0xFFB48CFF);
        c.drawRect(left - 4, top - 4, left + cgW + 4, top + cgH + 4, paint);
        paint.setColor(0xFF17122D);
        c.drawRect(left, top, left + cgW, top + cgH, paint);

        // 顶部 CG 小标题栏
        paint.setColor(0xFF231A42);
        c.drawRect(left, top, left + cgW, top + 40, paint);
        paint.setColor(0xFFFF6B9A);
        c.drawRect(left + 14, top + 13, left + 26, top + 27, paint);
        paint.setColor(0xFFE8E4FF);
        paint.setTextSize(22);
        paint.setTextAlign(Paint.Align.LEFT);
        c.drawText("CG // DEADLINE IMPACT", left + 36, top + 28, paint);

        // 裁剪到 CG 舞台可视区，让下砸的 DDL 巨石干净从标题栏下方切入，不遮挡标题
        c.save();
        c.clipRect(left, top + 40, left + cgW, top + cgH);

        // 像素星空与地面
        float groundY = top + cgH - 86f;
        float u = Math.max(5f, (float) Math.floor(cgW / 92f)); // 微像素块边长
        paint.setColor(0xFF2E2656);
        for (int i = 0; i < 16; i++) {
            float sx = left + 24 + ((i * 97) % (int) Math.max(1, cgW - 48));
            float sy = top + 52 + ((i * 53) % (int) Math.max(1, groundY - top - 80));
            c.drawRect(sx, sy, sx + u * 0.8f, sy + u * 0.8f, paint);
        }
        // 像素地板 + 网格砖纹
        paint.setColor(0xFF2B224C);
        c.drawRect(left, groundY, left + cgW, top + cgH, paint);
        paint.setColor(0xFF4C3D7A);
        c.drawRect(left, groundY, left + cgW, groundY + u * 0.8f, paint);

        float cx = left + cgW / 2f;

        if (cgMs < 550) {
            // ---- 子阶段 A（0~550ms）：小若依惊慌小碎步抬头张望，脚下 DDL 黑影急速扩大 ----
            float p = cgMs / 550f;
            float shadowHalf = u * (5f + 15f * p);
            paint.setColor(0x99070510);
            c.drawRect(cx - shadowHalf, groundY + u * 0.8f, cx + shadowHalf, groundY + u * 2.4f, paint);

            float runX = cx + (float) Math.sin(cgMs * 0.028) * u * 3.2f;
            float hopY = groundY - Math.abs((float) Math.sin(cgMs * 0.032)) * u * 2.2f;
            drawMicroRuoyiStanding(c, runX, hopY, u, false, cgMs);

            // 头顶红色「!」惊叹号与小汗滴
            drawMicroAlert(c, runX + u * 9f, hopY - u * 16f, u);
        } else if (cgMs < 850) {
            // ---- 子阶段 B（550~850ms）：巨型 DDL 铁块带着速度线轰然砸落！----
            float p = (cgMs - 550f) / 300f;
            float ease = p * p * p; // 重力加速砸下
            float shadowHalf = u * 20f;
            paint.setColor(0xCC070510);
            c.drawRect(cx - shadowHalf, groundY + u * 0.8f, cx + shadowHalf, groundY + u * 2.6f, paint);

            // 垂直白色速度线
            paint.setColor(0x66E8E4FF);
            for (int i = -3; i <= 3; i++) {
                float lx = cx + i * u * 5.2f;
                c.drawRect(lx, top + 44, lx + u * 0.6f, groundY - u * 4f, paint);
            }

            // 吓得原地举手抱头 `> <` 的小若依
            float shiverX = cx + (((cgMs / 35) % 2 == 0) ? -u * 0.6f : u * 0.6f);
            drawMicroRuoyiStanding(c, shiverX, groundY, u, true, cgMs);

            // 呼啸砸下的巨型 DDL 铁块
            float startBottom = top + 46f;
            float endBottom = groundY - u * 2.2f;
            float ddlBottom = startBottom + (endBottom - startBottom) * ease;
            drawDdlMonolith(c, cx, ddlBottom, u);
        } else {
            // ---- 子阶段 C/D（850ms+）：轰隆压扁！地面裂纹 + 猫猫饼 + 晕眩星星 + 飘出猫魂 ----
            long afterImpact = cgMs - 850;

            // 地面受压裂纹
            paint.setColor(0xFF140D26);
            c.drawRect(cx - u * 22f, groundY + u * 1.4f, cx + u * 22f, groundY + u * 2.2f, paint);
            c.drawRect(cx - u * 17f, groundY + u * 2.2f, cx - u * 12f, groundY + u * 3.0f, paint);
            c.drawRect(cx + u * 11f, groundY + u * 2.2f, cx + u * 16f, groundY + u * 3.0f, paint);

            // 被压扁在小若依猫猫饼（先画两侧露出猫耳、扁脸、小爪子，再盖上 DDL 巨块！）
            float ddlBottom = groundY - u * 1.8f;
            drawDdlMonolith(c, cx, ddlBottom, u);
            drawMicroRuoyiSquashed(c, cx, groundY + u * 1.0f, u, afterImpact);

            // 撞击瞬间（前 320ms）：白金闪光 + 左右喷射像素尘土烟雾 + 「啪叽!!」
            if (afterImpact < 320) {
                float p = afterImpact / 320f;
                if (afterImpact < 95) {
                    paint.setColor(0xAAFFF7CC);
                    c.drawRect(left, top + 40, left + cgW, top + cgH, paint);
                }
                float puffSpread = u * (14f + 16f * p);
                int puffA = (int) ((1f - p) * 230);
                paint.setColor((puffA << 24) | 0xE2DCF5);
                // 左侧尘土
                c.drawRect(cx - puffSpread - u * 4f, groundY - u * 4f, cx - puffSpread, groundY, paint);
                c.drawRect(cx - puffSpread - u * 2f, groundY - u * 7f, cx - puffSpread + u * 2f, groundY - u * 3f, paint);
                // 右侧尘土
                c.drawRect(cx + puffSpread, groundY - u * 4f, cx + puffSpread + u * 4f, groundY, paint);
                c.drawRect(cx + puffSpread - u * 2f, groundY - u * 7f, cx + puffSpread + u * 2f, groundY - u * 3f, paint);

                paint.setColor(0xFFFFD166);
                paint.setTextSize(34);
                paint.setTextAlign(Paint.Align.CENTER);
                c.drawText("啪叽!!", cx, top + 96 - p * 18f, paint);
                paint.setTextAlign(Paint.Align.LEFT);
            } else {
                // 压扁后持续循环：金色晕眩转圈星星 + 飘出的透明小猫魂
                float orbitT = afterImpact / 420f;
                for (int s = 0; s < 3; s++) {
                    double ang = orbitT + s * (Math.PI * 2.0 / 3.0);
                    float sx = cx + (float) Math.cos(ang) * u * 11f;
                    float sy = ddlBottom - u * 21.5f + (float) Math.sin(ang) * u * 2.2f;
                    paint.setColor(s == 0 ? 0xFFFFD166 : (s == 1 ? 0xFF7CF2D8 : 0xFFFF9EB5));
                    c.drawRect(sx - u, sy - u * 0.4f, sx + u, sy + u * 0.4f, paint);
                    c.drawRect(sx - u * 0.4f, sy - u, sx + u * 0.4f, sy + u, paint);
                }

                // 缓缓漂浮上升的小猫幽灵（循环飘起）
                float soulPhase = ((afterImpact - 320) % 2400L) / 2400f;
                float soulX = cx + u * 16f + (float) Math.sin(soulPhase * Math.PI * 4.0) * u * 2.4f;
                float soulY = ddlBottom - u * 4f - soulPhase * u * 17f;
                int soulAlpha = (int) (Math.sin(soulPhase * Math.PI) * 195);
                drawMicroCatSoul(c, soulX, soulY, u, soulAlpha);
            }

            // 底部台词字幕
            paint.setColor(0xFFFFD6E0);
            paint.setTextSize(26);
            paint.setTextAlign(Paint.Align.CENTER);
            c.drawText("「呜哇……小若依被 DDL 压扁了喵…」", cx, top + cgH - 22f, paint);
            paint.setTextAlign(Paint.Align.LEFT);
        }

        c.restore(); // 结束舞台裁剪
        c.restore();

        // ---- 第三拍（2.55s 后）：弹出像素风 GAME OVER + SCORE + RETRY 卡片 ----
        if (elapsed >= DEFEAT_RETRY_DELAY_MS) {
            long rMs = elapsed - DEFEAT_RETRY_DELAY_MS;
            float popT = Math.min(1f, rMs / 180f);
            float cardW = cgW;
            float cardH = 228f;
            float cardTop = top + cgH + 28f + (1f - popT) * 26f;

            paint.setColor(0xEE120E24);
            c.drawRect(left - 4, cardTop - 4, left + cardW + 4, cardTop + cardH + 4, paint);
            paint.setColor(newRecord ? 0xFFFFD166 : 0xFF7CF2D8);
            c.drawRect(left - 2, cardTop - 2, left + cardW + 2, cardTop + cardH + 2, paint);
            paint.setColor(0xFF16122B);
            c.drawRect(left, cardTop, left + cardW, cardTop + cardH, paint);

            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(newRecord ? 0xFFFFD166 : 0xFFE8E4FF);
            paint.setTextSize(42);
            c.drawText(newRecord ? "★ NEW RECORD! ★" : "GAME OVER", cx, cardTop + 60, paint);

            paint.setColor(0xFF7CF2D8);
            paint.setTextSize(30);
            c.drawText("SCORE " + score + "   BEST " + Math.max(best, score), cx, cardTop + 112, paint);

            // 脉冲像素风 RETRY 按钮框
            boolean pulse = ((now / 360) % 2 == 0);
            float btnW = 360f, btnH = 56f;
            float btnL = cx - btnW / 2f, btnT = cardTop + 142f;
            paint.setColor(pulse ? 0xFFB48CFF : 0xFF7CF2D8);
            c.drawRect(btnL - 3, btnT - 3, btnL + btnW + 3, btnT + btnH + 3, paint);
            paint.setColor(0xFF231A44);
            c.drawRect(btnL, btnT, btnL + btnW, btnT + btnH, paint);
            paint.setColor(pulse ? 0xFFFFD166 : 0xFFFFFFFF);
            paint.setTextSize(28);
            c.drawText("▸ TAP TO RETRY", cx, btnT + 38, paint);
            paint.setTextAlign(Paint.Align.LEFT);
        }
    }

    /** 辅助：按微像素坐标绘制一个像素块（基于锚点 ox, oy 与单位格 u）。 */
    private void pxRect(Canvas c, float ox, float oy, float u, float gx, float gy, float gw, float gh, int color) {
        paint.setColor(color);
        c.drawRect(ox + gx * u, oy + gy * u, ox + (gx + gw) * u, oy + (gy + gh) * u, paint);
    }

    /** 微像素站立/惊慌小若依（紫发双猫耳 + 异瞳 + 星空小斗篷）。 */
    private void drawMicroRuoyiStanding(Canvas c, float cx, float groundY, float u, boolean panic, long cgMs) {
        float ox = cx - 8f * u;
        float oy = groundY - 18f * u;
        int outline = 0xFF150E26;
        int hair = 0xFFB48CFF;
        int hairHi = 0xFFDAC6FF;
        int earPink = 0xFFF472B6;
        int skin = 0xFFFFE5DC;
        int cloak = 0xFF2D1F54;
        int mint = 0xFF7CF2D8;
        int purpleEye = 0xFF9F7AEA;

        // 尖猫耳（惊慌时压平一点）
        float earDrop = panic ? 1f : 0f;
        pxRect(c, ox, oy, u, 2, 0 + earDrop, 3, 4, outline);
        pxRect(c, ox, oy, u, 11, 0 + earDrop, 3, 4, outline);
        pxRect(c, ox, oy, u, 2.5f, 1 + earDrop, 2, 3, hair);
        pxRect(c, ox, oy, u, 11.5f, 1 + earDrop, 2, 3, hair);
        pxRect(c, ox, oy, u, 3, 2 + earDrop, 1, 2, earPink);
        pxRect(c, ox, oy, u, 12, 2 + earDrop, 1, 2, earPink);

        // 脑袋与紫发轮廓
        pxRect(c, ox, oy, u, 2, 3, 12, 9, outline);
        pxRect(c, ox, oy, u, 3, 4, 10, 8, hair);
        pxRect(c, ox, oy, u, 5, 4, 6, 1, hairHi); // 头顶高光

        // 脸蛋
        pxRect(c, ox, oy, u, 4, 7, 8, 5, skin);
        // 刘海碎发
        pxRect(c, ox, oy, u, 4, 6, 2, 2, hair);
        pxRect(c, ox, oy, u, 7, 6, 2, 1.5f, hair);
        pxRect(c, ox, oy, u, 10, 6, 2, 2, hair);

        // 眼睛：常规为异瞳惊恐大眼，砸落瞬间为 > < 闭眼尖叫
        if (panic) {
            pxRect(c, ox, oy, u, 5, 8, 2, 1, outline);
            pxRect(c, ox, oy, u, 9, 8, 2, 1, outline);
            pxRect(c, ox, oy, u, 7, 10, 2, 1.5f, 0xFFFF6B9A); // 尖叫小嘴
        } else {
            pxRect(c, ox, oy, u, 5, 8, 2, 2, purpleEye); // 左紫瞳
            pxRect(c, ox, oy, u, 5, 8, 1, 1, 0xFFFFFFFF);
            pxRect(c, ox, oy, u, 9, 8, 2, 2, mint);      // 右薄荷瞳
            pxRect(c, ox, oy, u, 9, 8, 1, 1, 0xFFFFFFFF);
            pxRect(c, ox, oy, u, 7, 10, 2, 1, outline);  // 小嘴
        }
        // 腮红
        pxRect(c, ox, oy, u, 4, 10, 1, 1, 0xFFFF9EB5);
        pxRect(c, ox, oy, u, 11, 10, 1, 1, 0xFFFF9EB5);

        // 星空小斗篷 + 金月扣 + 挥舞的小手
        pxRect(c, ox, oy, u, 3, 12, 10, 5, outline);
        pxRect(c, ox, oy, u, 4, 12, 8, 4, cloak);
        pxRect(c, ox, oy, u, 5, 12, 6, 1, mint);
        pxRect(c, ox, oy, u, 7, 12, 2, 2, 0xFFFFD166); // 金色弯月扣

        // 高举惊慌挥动的小白爪
        float wave = panic ? -2f : (((cgMs / 100) % 2 == 0) ? -1.5f : 0.5f);
        pxRect(c, ox, oy, u, 1, 11 + wave, 2, 2, skin);
        pxRect(c, ox, oy, u, 13, 11 + wave, 2, 2, skin);

        // 交替迈动的小短腿
        float leg = ((cgMs / 90) % 2 == 0) ? 0f : 0.8f;
        pxRect(c, ox, oy, u, 5, 16 + leg * 0.4f, 2, 2, outline);
        pxRect(c, ox, oy, u, 9, 16 + (0.8f - leg) * 0.4f, 2, 2, outline);
    }

    /** 惊叹号「!」与小汗滴微像素。 */
    private void drawMicroAlert(Canvas c, float x, float y, float u) {
        pxRect(c, x, y, u, 0, 0, 2, 5, 0xFFFF3B6B);
        pxRect(c, x, y, u, 0, 6, 2, 2, 0xFFFF3B6B);
        pxRect(c, x, y, u, 3, 2, 1.5f, 2.5f, 0xFF7CF2D8);
    }

    /** 从天而降的巨型暗红黑铁「DDL」巨石块。 */
    private void drawDdlMonolith(Canvas c, float cx, float bottomY, float u) {
        float w = 34f * u;
        float h = 20f * u;
        float left = cx - w / 2f;
        float top = bottomY - h;

        // 暗铁外框与厚重主体
        paint.setColor(0xFF140812);
        c.drawRect(left - u, top - u, left + w + u, bottomY + u, paint);
        paint.setColor(0xFF4A1228);
        c.drawRect(left, top, left + w, bottomY, paint);
        // 顶部受光高光边
        paint.setColor(0xFF881D46);
        c.drawRect(left, top, left + w, top + 2f * u, paint);
        // 四角铆钉
        paint.setColor(0xFFFF9A3C);
        c.drawRect(left + u, top + u, left + 2.4f * u, top + 2.4f * u, paint);
        c.drawRect(left + w - 2.4f * u, top + u, left + w - u, top + 2.4f * u, paint);
        c.drawRect(left + u, bottomY - 4.4f * u, left + 2.4f * u, bottomY - 3f * u, paint);
        c.drawRect(left + w - 2.4f * u, bottomY - 4.4f * u, left + w - u, bottomY - 3f * u, paint);

        // 底部红黄警戒条纹
        for (int i = 0; i < 8; i++) {
            paint.setColor((i % 2 == 0) ? 0xFFFFD166 : 0xFF1C0C18);
            c.drawRect(left + i * (w / 8f), bottomY - 2.2f * u, left + (i + 1) * (w / 8f), bottomY, paint);
        }

        // 巨块正中大号像素「DDL」
        paint.setColor(0xFF1A0712);
        c.drawRect(left + 4f * u, top + 4.5f * u, left + w - 4f * u, bottomY - 5f * u, paint);
        paint.setColor(0xFFFFD166);
        paint.setTextSize(Math.max(44f, 8.2f * u));
        paint.setTextAlign(Paint.Align.CENTER);
        c.drawText("DDL", cx, top + h * 0.62f, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    /** 被 DDL 巨石压成扁扁一张猫猫饼的小若依（两侧耷拉猫耳 + 晕眩眼 + 吐舌 + 抽搐小爪）。 */
    private void drawMicroRuoyiSquashed(Canvas c, float cx, float groundY, float u, long afterImpact) {
        float twitch = ((afterImpact / 280) % 2 == 0) ? 0f : 0.6f * u;

        // 扁扁摊开的紫发与两侧耷拉猫耳（从 DDL 巨石左右下方挤出来！）
        paint.setColor(0xFF150E26);
        c.drawRect(cx - 21f * u, groundY - 3.6f * u, cx + 21f * u, groundY + 0.6f * u, paint);
        paint.setColor(0xFFB48CFF);
        c.drawRect(cx - 20f * u, groundY - 3.0f * u, cx + 20f * u, groundY, paint);
        // 左右耷拉出来的粉色内耳
        paint.setColor(0xFFF472B6);
        c.drawRect(cx - 19f * u, groundY - 2.2f * u, cx - 16.5f * u, groundY - 0.8f * u, paint);
        c.drawRect(cx + 16.5f * u, groundY - 2.2f * u, cx + 19f * u, groundY - 0.8f * u, paint);

        // 中间压扁的小脸蛋（紧贴巨石下沿挤出来）
        paint.setColor(0xFFFFE5DC);
        c.drawRect(cx - 8f * u, groundY - 3.0f * u, cx + 8f * u, groundY + 0.4f * u, paint);

        // 晕眩异瞳（左紫右薄荷闪烁转圈）
        boolean spin = ((afterImpact / 160) % 2 == 0);
        paint.setColor(0xFF9F7AEA);
        c.drawRect(cx - 5.5f * u, groundY - 2.4f * u, cx - 2.5f * u, groundY - 0.6f * u, paint);
        paint.setColor(spin ? 0xFFFFFFFF : 0xFF150E26);
        c.drawRect(cx - 4.5f * u, groundY - 1.9f * u, cx - 3.5f * u, groundY - 1.1f * u, paint);

        paint.setColor(0xFF7CF2D8);
        c.drawRect(cx + 2.5f * u, groundY - 2.4f * u, cx + 5.5f * u, groundY - 0.6f * u, paint);
        paint.setColor(spin ? 0xFF150E26 : 0xFFFFFFFF);
        c.drawRect(cx + 3.5f * u, groundY - 1.9f * u, cx + 4.5f * u, groundY - 1.1f * u, paint);

        // 晕乎乎吐出来的一小截粉色小舌头
        paint.setColor(0xFFFF6B9A);
        c.drawRect(cx - 1.0f * u, groundY - 0.4f * u, cx + 1.2f * u, groundY + 1.2f * u, paint);

        // 左右无力伸出来微微抽搐的小白爪
        paint.setColor(0xFFFFE5DC);
        c.drawRect(cx - 14.5f * u, groundY - 1.2f * u - twitch, cx - 11.5f * u, groundY + 0.8f * u - twitch, paint);
        c.drawRect(cx + 11.5f * u, groundY - 1.2f * u + twitch, cx + 14.5f * u, groundY + 0.8f * u + twitch, paint);
    }

    /** 飘出的透明微像素小猫魂。 */
    private void drawMicroCatSoul(Canvas c, float x, float y, float u, int alpha) {
        if (alpha <= 5) return;
        int body = (alpha << 24) | 0xE8F6FF;
        int eye = (alpha << 24) | 0x6B46C1;
        paint.setColor(body);
        // 猫耳 + 漂浮小魂体
        c.drawRect(x - 2.5f * u, y - 4f * u, x - 1f * u, y - 2.5f * u, paint);
        c.drawRect(x + 1f * u, y - 4f * u, x + 2.5f * u, y - 2.5f * u, paint);
        c.drawRect(x - 3f * u, y - 2.5f * u, x + 3f * u, y + 1.8f * u, paint);
        c.drawRect(x - 1.5f * u, y + 1.8f * u, x + 1.5f * u, y + 3.2f * u, paint);
        // 豆豆眼
        paint.setColor(eye);
        c.drawRect(x - 1.8f * u, y - 1.2f * u, x - 0.8f * u, y - 0.2f * u, paint);
        c.drawRect(x + 0.8f * u, y - 1.2f * u, x + 1.8f * u, y - 0.2f * u, paint);
    }

    private void drawPlayerShip(Canvas c, float cx, float cy, int type, long now) {
        float hw = playerW / 2f;
        boolean flicker = ((now / 70) % 2 == 0);

        if (type == SHIP_CAT) {
            // 🐱 紫猫 · 若依（尖猫耳 + 紫罗兰机体 + 异瞳驾驶舱 + 薄荷尾焰）
            // 尾焰
            paint.setColor(flicker ? 0xFF7CF2D8 : 0xFFFFD166);
            c.drawRect(cx - hw * 0.55f, cy + 5 * PX, cx - hw * 0.25f, cy + (flicker ? 9 : 7) * PX, paint);
            c.drawRect(cx + hw * 0.25f, cy + 5 * PX, cx + hw * 0.55f, cy + (flicker ? 9 : 7) * PX, paint);

            // 主翼与机身
            paint.setColor(0xFF9F7AEA);
            c.drawRect(cx - hw, cy - 4 * PX, cx + hw, cy + 5 * PX, paint);
            paint.setColor(0xFFB48CFF);
            c.drawRect(cx - hw * 0.72f, cy - 8 * PX, cx + hw * 0.72f, cy + 4 * PX, paint);

            // 尖尖猫耳（外紫内粉）
            paint.setColor(0xFFB48CFF);
            c.drawRect(cx - hw * 0.78f, cy - 11.5f * PX, cx - hw * 0.28f, cy - 7 * PX, paint);
            c.drawRect(cx + hw * 0.28f, cy - 11.5f * PX, cx + hw * 0.78f, cy - 7 * PX, paint);
            paint.setColor(0xFFF472B6);
            c.drawRect(cx - hw * 0.62f, cy - 10 * PX, cx - hw * 0.38f, cy - 7.8f * PX, paint);
            c.drawRect(cx + hw * 0.38f, cy - 10 * PX, cx + hw * 0.62f, cy - 7.8f * PX, paint);

            // 机鼻与翼尖高光
            paint.setColor(0xFF7CF2D8);
            c.drawRect(cx - PX, cy - 10.5f * PX, cx + PX, cy - 7.5f * PX, paint);
            c.drawRect(cx - hw - 2 * PX, cy - PX, cx - hw, cy + 5 * PX, paint);
            c.drawRect(cx + hw, cy - PX, cx + hw + 2 * PX, cy + 5 * PX, paint);

            // 异瞳驾驶舱（左紫右薄荷）+ 核心判定点
            paint.setColor(0xFF151029);
            c.drawRect(cx - 3.2f * PX, cy - 3.5f * PX, cx + 3.2f * PX, cy + 1.5f * PX, paint);
            paint.setColor(0xFFC08CFF);
            c.drawRect(cx - 2.3f * PX, cy - 2.2f * PX, cx - 0.5f * PX, cy - 0.2f * PX, paint);
            paint.setColor(0xFF7CF2D8);
            c.drawRect(cx + 0.5f * PX, cy - 2.2f * PX, cx + 2.3f * PX, cy - 0.2f * PX, paint);
        } else {
            // 🐳 蓝鲸 · 若离（流线鲸身 + 宽大胸鳍翼 + 尾鳍 + 暖金星冠）
            // 双重主推进焰
            paint.setColor(flicker ? 0xFF7CF2D8 : 0xFF60A5FA);
            c.drawRect(cx - hw * 0.45f, cy + 6 * PX, cx + hw * 0.45f, cy + (flicker ? 10 : 8) * PX, paint);

            // 宽大鲸鳍机翼
            paint.setColor(0xFF2563EB);
            c.drawRect(cx - hw - 3 * PX, cy - 2 * PX, cx + hw + 3 * PX, cy + 4 * PX, paint);
            paint.setColor(0xFF3B82F6);
            c.drawRect(cx - hw * 0.85f, cy - 7 * PX, cx + hw * 0.85f, cy + 5 * PX, paint);
            paint.setColor(0xFF60A5FA);
            c.drawRect(cx - hw * 0.55f, cy - 11 * PX, cx + hw * 0.55f, cy - 4 * PX, paint);

            // 翼尖青白能源槽
            paint.setColor(0xFF93C5FD);
            c.drawRect(cx - hw - 3 * PX, cy - 2 * PX, cx - hw - PX, cy + 4 * PX, paint);
            c.drawRect(cx + hw + PX, cy - 2 * PX, cx + hw + 3 * PX, cy + 4 * PX, paint);

            // 金色鲸徽与驾驶舱
            paint.setColor(0xFF0F172A);
            c.drawRect(cx - 2.6f * PX, cy - 4 * PX, cx + 2.6f * PX, cy + 1.5f * PX, paint);
            paint.setColor(0xFFFFD166);
            c.drawRect(cx - 1.2f * PX, cy - 8.5f * PX, cx + 1.2f * PX, cy - 6.2f * PX, paint);
            c.drawRect(cx - 1.2f * PX, cy - 2.2f * PX, cx + 1.2f * PX, cy - 0.2f * PX, paint);
        }

        // 擦弹期高亮显示核心判定点（STG 玩家最爱）
        if (slowActive(now)) {
            paint.setColor(0xFFFFFFFF);
            c.drawRect(cx - PX * 0.8f, cy - PX * 0.8f, cx + PX * 0.8f, cy + PX * 0.8f, paint);
        }
    }

    private void drawWingmen(Canvas c, long now) {
        if (wingmanCount <= 0) return;
        float bob = (float) Math.sin(now / 150.0) * 5f;
        boolean partnerIsWhale = (shipType == SHIP_CAT);
        for (int s = 0; s < wingmanCount; s++) {
            float side = (wingmanCount == 1) ? -1f : (s == 0 ? -1f : 1f);
            float wx = playerX + side * (playerW * 0.95f + 4 * PX);
            float wy = playerY + 2 * PX + bob;
            paint.setColor(partnerIsWhale ? 0xFF3B82F6 : 0xFFB48CFF);
            c.drawRect(wx - 3 * PX, wy - 2.5f * PX, wx + 3 * PX, wy + 2.5f * PX, paint);
            paint.setColor(0xFF7CF2D8);
            c.drawRect(wx - PX, wy - 4.2f * PX, wx + PX, wy - 2.2f * PX, paint);
            paint.setColor(0xFFFFD166);
            c.drawRect(wx - PX, wy - PX, wx + PX, wy + PX, paint);
        }
    }

    private void drawPickup(Canvas c, Pickup p, long now) {
        float pulse = 1f + 0.14f * (float) Math.sin(now / 110.0);
        float r = 3.6f * PX * pulse;
        if (p.type == PICKUP_BELL) {
            // 星光铃铛
            paint.setColor(0x44FFD166);
            c.drawCircle(p.x, p.y, r * 1.45f, paint);
            paint.setColor(0xFFFFD166);
            c.drawRect(p.x - r * 0.65f, p.y - r * 0.75f, p.x + r * 0.65f, p.y + r * 0.35f, paint);
            c.drawRect(p.x - r * 0.9f, p.y + r * 0.2f, p.x + r * 0.9f, p.y + r * 0.65f, paint);
            paint.setColor(0xFFFFF7CC);
            c.drawRect(p.x - r * 0.25f, p.y + r * 0.65f, p.x + r * 0.25f, p.y + r * 0.95f, paint);
            paint.setColor(0xFF2B1B00);
            paint.setTextSize(22);
            c.drawText("铃", p.x - 11, p.y + 6, paint);
        } else {
            // 姐妹僚机
            paint.setColor(0x447CF2D8);
            c.drawCircle(p.x, p.y, r * 1.45f, paint);
            paint.setColor(0xFF8B5CF6);
            c.drawRect(p.x - r * 0.85f, p.y - r * 0.55f, p.x + r * 0.85f, p.y + r * 0.55f, paint);
            paint.setColor(0xFF7CF2D8);
            c.drawRect(p.x - r * 0.3f, p.y - r * 0.95f, p.x + r * 0.3f, p.y - r * 0.5f, paint);
            paint.setColor(0xFFFFFFFF);
            paint.setTextSize(20);
            c.drawText("僚", p.x - 10, p.y + 7, paint);
        }
    }

    private void drawEnemy(Canvas c, Enemy en, long now) {
        boolean flash = now < en.hitFlashUntil;
        float x = en.x, y = en.y, r = en.r;

        switch (en.type) {
            case TYPE_SCOUT: {
                // 向下尖箭头黄金侦察机
                tmpPath.reset();
                tmpPath.moveTo(x, y + r);
                tmpPath.lineTo(x - r, y - r * 0.65f);
                tmpPath.lineTo(x, y - r * 0.2f);
                tmpPath.lineTo(x + r, y - r * 0.65f);
                tmpPath.close();
                paint.setColor(flash ? 0xFFFFFFFF : 0xFFFFD166);
                c.drawPath(tmpPath, paint);
                paint.setColor(0xFF2A1805);
                c.drawRect(x - r * 0.22f, y - r * 0.15f, x + r * 0.22f, y + r * 0.35f, paint);
                break;
            }
            case TYPE_WEAVER: {
                // 紫蝶展翼机
                paint.setColor(flash ? 0xFFFFFFFF : 0xFFC08CFF);
                c.drawRect(x - r * 1.15f, y - r * 0.45f, x + r * 1.15f, y + r * 0.3f, paint);
                paint.setColor(flash ? 0xFFFFFFFF : 0xFFE056FD);
                c.drawRect(x - r * 1.15f, y - r * 0.7f, x - r * 0.55f, y + r * 0.5f, paint);
                c.drawRect(x + r * 0.55f, y - r * 0.7f, x + r * 1.15f, y + r * 0.5f, paint);
                paint.setColor(0xFF1A0F2E);
                c.drawRect(x - r * 0.3f, y - r * 0.3f, x + r * 0.3f, y + r * 0.4f, paint);
                break;
            }
            case TYPE_GUNNER: {
                // 猩红双管重炮艇
                paint.setColor(flash ? 0xFFFFFFFF : 0xFFFF5C7A);
                c.drawRect(x - r, y - r * 0.75f, x + r, y + r * 0.55f, paint);
                paint.setColor(0xFFFFD6E0);
                c.drawRect(x - r * 0.7f, y + r * 0.5f, x - r * 0.35f, y + r * 1.05f, paint);
                c.drawRect(x + r * 0.35f, y + r * 0.5f, x + r * 0.7f, y + r * 1.05f, paint);
                paint.setColor(0xFF2B0A16);
                c.drawRect(x - r * 0.38f, y - r * 0.3f, x + r * 0.38f, y + r * 0.25f, paint);
                break;
            }
            case TYPE_SHIELD: {
                // 圣盾铁壁重装舰
                paint.setColor(flash ? 0xFFFFFFFF : 0xFFF59E0B);
                c.drawRect(x - r * 1.1f, y - r * 0.7f, x + r * 1.1f, y + r * 0.55f, paint);
                paint.setColor(0xFF78350F);
                c.drawRect(x - r * 0.6f, y - r * 0.45f, x + r * 0.6f, y + r * 0.25f, paint);
                paint.setColor(0xFFFFE4A0);
                c.drawRect(x - r * 0.25f, y - r * 0.2f, x + r * 0.25f, y + r * 0.15f, paint);
                // 前置发光护盾条
                if (en.shieldHp > 0) {
                    paint.setColor(0xFFFFF3B0);
                    c.drawRect(x - r * 1.25f, y + r * 0.7f, x + r * 1.25f, y + r * 1.02f, paint);
                    paint.setColor(0x66FFD166);
                    c.drawRect(x - r * 1.32f, y + r * 0.55f, x + r * 1.32f, y + r * 1.15f, paint);
                }
                break;
            }
            case TYPE_SPLITTER: {
                // 裂变水母（带中缝的菱形双核）
                tmpPath.reset();
                tmpPath.moveTo(x, y - r);
                tmpPath.lineTo(x + r * 1.05f, y);
                tmpPath.lineTo(x, y + r);
                tmpPath.lineTo(x - r * 1.05f, y);
                tmpPath.close();
                paint.setColor(flash ? 0xFFFFFFFF : 0xFFF43F5E);
                c.drawPath(tmpPath, paint);
                paint.setColor(0xFFFDA4AF);
                c.drawRect(x - 3, y - r * 0.85f, x + 3, y + r * 0.85f, paint);
                break;
            }
            case TYPE_MINI: {
                // 裂变小菱形子体
                tmpPath.reset();
                tmpPath.moveTo(x, y - r);
                tmpPath.lineTo(x + r, y);
                tmpPath.lineTo(x, y + r);
                tmpPath.lineTo(x - r, y);
                tmpPath.close();
                paint.setColor(flash ? 0xFFFFFFFF : 0xFFFB7185);
                c.drawPath(tmpPath, paint);
                break;
            }
            case TYPE_KAMIKAZE: {
                // 炽红尖刺自爆蜂（蓄力时闪烁警示瞄准线）
                boolean warnBlink = (en.phase == 1 && ((now / 80) % 2 == 0));
                if (en.phase == 1) {
                    paint.setColor(0x66FF3B30);
                    paint.setStrokeWidth(3f);
                    c.drawLine(x, y, en.lockX, en.lockY, paint);
                    paint.setStyle(Paint.Style.STROKE);
                    c.drawCircle(x, y, r * 1.45f, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                paint.setColor(flash || warnBlink ? 0xFFFFF3B0 : 0xFFFF6B2B);
                c.drawRect(x - r * 0.85f, y - r * 0.85f, x + r * 0.85f, y + r * 0.85f, paint);
                // 四向尖刺
                c.drawRect(x - r * 1.25f, y - r * 0.25f, x + r * 1.25f, y + r * 0.25f, paint);
                c.drawRect(x - r * 0.25f, y - r * 1.25f, x + r * 0.25f, y + r * 1.25f, paint);
                paint.setColor(0xFF450A0A);
                c.drawRect(x - r * 0.35f, y - r * 0.35f, x + r * 0.35f, y + r * 0.35f, paint);
                break;
            }
            case TYPE_SWEEPER: {
                // 侧翼高速扫射机
                paint.setColor(flash ? 0xFFFFFFFF : 0xFFFBBF24);
                c.drawRect(x - r * 1.3f, y - r * 0.4f, x + r * 1.3f, y + r * 0.4f, paint);
                paint.setColor(0xFFFB7185);
                c.drawRect(x - r * 0.65f, y - r * 0.75f, x + r * 0.65f, y + r * 0.75f, paint);
                paint.setColor(0xFF1F1226);
                c.drawRect(x - r * 0.25f, y - r * 0.25f, x + r * 0.25f, y + r * 0.25f, paint);
                break;
            }
            case TYPE_DDL: {
                // DDL 督工母舰（琥珀红装甲舰，不再与我方青色撞色）
                paint.setColor(flash ? 0xFFFFFFFF : 0xFFE11D48);
                c.drawRect(x - r, y - r * 0.72f, x + r, y + r * 0.68f, paint);
                paint.setColor(0xFFFB923C);
                c.drawRect(x - r * 1.12f, y - r * 0.35f, x - r * 0.82f, y + r * 0.55f, paint);
                c.drawRect(x + r * 0.82f, y - r * 0.35f, x + r * 1.12f, y + r * 0.55f, paint);
                paint.setColor(0xFF1A0914);
                c.drawRect(x - r * 0.68f, y - r * 0.42f, x + r * 0.68f, y + r * 0.38f, paint);
                paint.setColor(0xFFFFF3B0);
                paint.setTextSize(34);
                c.drawText("DDL", x - 34, y + 12, paint);
                break;
            }
        }

        // 多血敌机受伤后显示小血条（DDL 始终显示）
        if (en.type == TYPE_DDL || (en.maxHp > 2 && en.hp < en.maxHp)) {
            float bw = r * 1.8f;
            float bh = (en.type == TYPE_DDL) ? 8f : 5f;
            float bx = x - bw / 2f;
            float by = y - r - bh - 6f;
            paint.setColor(0xCC1E1633);
            c.drawRect(bx, by, bx + bw, by + bh, paint);
            paint.setColor(en.type == TYPE_DDL ? 0xFFFF9A3C : 0xFFFF5C7A);
            c.drawRect(bx, by, bx + bw * Math.max(0f, en.hp / (float) en.maxHp), by + bh, paint);
        }
    }

    private void drawBoss(Canvas c, Boss b, long now, int h) {
        boolean flash = now < b.hitFlashUntil;
        float hpRatio = b.hp / (float) Math.max(1, b.maxHp);
        boolean rage = hpRatio <= 0.30f;

        // 阶段 3 激光预警线 / 发射射线
        if (b.laserState == 1) {
            boolean blink = ((now / 65) % 2 == 0);
            paint.setColor(blink ? 0xBBFF3B6B : 0x55FFD166);
            paint.setStrokeWidth(blink ? 6f : 3f);
            c.drawLine(b.laserX, b.y + b.halfH * 0.4f, b.laserX, h, paint);
            paint.setTextSize(26);
            paint.setColor(0xFFFFD166);
            c.drawText("LOCK!", b.laserX - 34, b.y + b.halfH + 34, paint);
        } else if (b.laserState == 2) {
            paint.setColor(0x66FF1E56);
            c.drawRect(b.laserX - 32, b.y + b.halfH * 0.3f, b.laserX + 32, h, paint);
            paint.setColor(0xEEFF3B6B);
            c.drawRect(b.laserX - 18, b.y + b.halfH * 0.3f, b.laserX + 18, h, paint);
            paint.setColor(0xFFFFF3B0);
            c.drawRect(b.laserX - 7, b.y + b.halfH * 0.3f, b.laserX + 7, h, paint);
        }

        // 邪恶魔王双翼装甲
        paint.setColor(flash ? 0xFFFFFFFF : (rage ? 0xFF9F1239 : 0xFF3B0A2A));
        c.drawRect(b.x - b.halfW, b.y - b.halfH * 0.55f, b.x + b.halfW, b.y + b.halfH * 0.65f, paint);

        // 顶部魔王犄角
        paint.setColor(flash ? 0xFFFFFFFF : 0xFFE11D48);
        c.drawRect(b.x - b.halfW * 0.85f, b.y - b.halfH * 1.12f, b.x - b.halfW * 0.52f, b.y - b.halfH * 0.4f, paint);
        c.drawRect(b.x + b.halfW * 0.52f, b.y - b.halfH * 1.12f, b.x + b.halfW * 0.85f, b.y - b.halfH * 0.4f, paint);

        // 主躯干与肩炮
        paint.setColor(flash ? 0xFFFFFFFF : 0xFF6B103A);
        c.drawRect(b.x - b.halfW * 0.72f, b.y - b.halfH * 0.82f, b.x + b.halfW * 0.72f, b.y + b.halfH * 0.82f, paint);
        paint.setColor(0xFFFF9A3C);
        c.drawRect(b.x - b.halfW * 0.92f, b.y + b.halfH * 0.3f, b.x - b.halfW * 0.62f, b.y + b.halfH * 0.98f, paint);
        c.drawRect(b.x + b.halfW * 0.62f, b.y + b.halfH * 0.3f, b.x + b.halfW * 0.92f, b.y + b.halfH * 0.98f, paint);

        // 邪恶双瞳（猩红发光 + 暴走期金瞳闪烁）
        int eyeColor = rage && ((now / 100) % 2 == 0) ? 0xFFFFD166 : 0xFFFF2E63;
        paint.setColor(0xFF14050F);
        c.drawRect(b.x - b.halfW * 0.52f, b.y - b.halfH * 0.45f, b.x + b.halfW * 0.52f, b.y + b.halfH * 0.2f, paint);
        paint.setColor(eyeColor);
        c.drawRect(b.x - b.halfW * 0.4f, b.y - b.halfH * 0.32f, b.x - b.halfW * 0.14f, b.y - b.halfH * 0.02f, paint);
        c.drawRect(b.x + b.halfW * 0.14f, b.y - b.halfH * 0.32f, b.x + b.halfW * 0.4f, b.y - b.halfH * 0.02f, paint);

        // 中央核心炮口 + 404 标签
        paint.setColor(rage ? 0xFFFFD166 : 0xFFFF5C7A);
        c.drawRect(b.x - 18, b.y + b.halfH * 0.32f, b.x + 18, b.y + b.halfH * 0.9f, paint);
        paint.setColor(0xFFFFE4EC);
        paint.setTextSize(24);
        c.drawText("404", b.x - 22, b.y + 12, paint);
    }

    private void drawHud(Canvas c, int w, int h, long now, boolean slow) {
        // ---- 左上：LV + 能量条 + 擦弹冷却 + 效果标记 + SCORE ----
        paint.setTextSize(38);
        paint.setColor(now < levelFlashUntil ? 0xFFFFD166 : 0xFFE8E4FF);
        c.drawText("LV " + level, 24, 56, paint);

        float barX = 24, barY = 70, barW = 290, barH = 15;
        paint.setColor(0xFF2A2450);
        c.drawRect(barX, barY, barX + barW, barY + barH, paint);
        paint.setColor(slow ? 0xFF9BF5D6 : 0xFF7CF2D8);
        c.drawRect(barX, barY, barX + barW * Math.min(1f, energy / energyMax), barY + barH, paint);
        paint.setColor(0xFFE8E4FF);
        c.drawRect(barX, barY, barX + 2, barY + barH, paint);
        c.drawRect(barX + barW - 2, barY, barX + barW, barY + barH, paint);

        float cool = (now < slowReadyAt) ? (1f - (slowReadyAt - now) / (float) SLOW_COOLDOWN_MS) : 1f;
        paint.setColor(0xFF3A336A);
        c.drawRect(barX, barY + barH + 5, barX + barW, barY + barH + 11, paint);
        paint.setColor(slow ? 0xFFFFD166 : 0xFF8E86C9);
        c.drawRect(barX, barY + barH + 5, barX + barW * Math.max(0f, Math.min(1f, cool)), barY + barH + 11, paint);

        // 已获得的效果（小方块 + 名字）
        float fxY = barY + barH + 22;
        int drawnFx = 0;
        for (int i = 0; i < fxLevel.length; i++) {
            if (fxLevel[i] == 0) continue;
            float ox = barX + drawnFx * 108;
            paint.setColor(FX_COLORS[i]);
            c.drawRect(ox, fxY, ox + 10, fxY + 10, paint);
            paint.setTextSize(22);
            c.drawText(FX_NAMES[i] + (fxLevel[i] > 1 ? "x" + fxLevel[i] : ""), ox + 15, fxY + 11, paint);
            drawnFx++;
        }

        // SCORE & 距 10,000 分 BOSS 进度 / 慢动作标记
        paint.setTextSize(38);
        paint.setColor(0xFFE8E4FF);
        c.drawText("SCORE " + score, 24, 158, paint);

        if (slow) {
            paint.setTextSize(28);
            paint.setColor(0xFF9BF5D6);
            c.drawText("SLOW x5", 330, 158, paint);
        } else if (boss == null && !bossWarning) {
            int rem = Math.max(0, nextBossScore - score);
            paint.setTextSize(22);
            paint.setColor(rem <= 2000 ? 0xFFFF6B9A : 0xFF9E96CE);
            c.drawText("BOSS 距 " + rem, 330, 155, paint);
        }

        if (now < fxToastUntil && !fxToast.isEmpty()) {
            paint.setTextSize(28);
            paint.setColor(0xFFFFD166);
            c.drawText(fxToast, 24, boss != null ? 248 : 196, paint);
        }

        // ---- 右上：生命爱心 + 僚机倒计时 ----
        paint.setColor(0xFFFF6B9A);
        for (int i = 0; i < lives; i++) {
            float hx = w - 28 - i * 48;
            c.drawRect(hx - 16, 36, hx, 52, paint);
            c.drawRect(hx - 23, 42, hx + 7, 52, paint);
        }
        if (wingmanCount > 0) {
            long secLeft = Math.max(1, (wingmanUntil - now + 999) / 1000);
            paint.setTextSize(24);
            paint.setColor(0xFF7CF2D8);
            c.drawText("僚机x" + wingmanCount + " " + secLeft + "s", w - 186, 86, paint);
        }

        // ---- Boss 顶部大血条（在 SCORE 下方，绝不遮挡左上 HUD）----
        if (boss != null) {
            float bx = 28, by = 198, bw = w - 56, bh = 18;
            paint.setColor(0xDD1C0C24);
            c.drawRect(bx - 3, by - 3, bx + bw + 3, by + bh + 3, paint);
            float ratio = Math.max(0f, boss.hp / (float) Math.max(1, boss.maxHp));
            paint.setColor(ratio <= 0.30f ? 0xFFFF2E63 : (ratio <= 0.65f ? 0xFFFF9A3C : 0xFFE11D48));
            c.drawRect(bx, by, bx + bw * ratio, by + bh, paint);
            // 阶段刻度线（30% / 65%）
            paint.setColor(0xFFFFFFFF);
            c.drawRect(bx + bw * 0.30f, by, bx + bw * 0.30f + 2, by + bh, paint);
            c.drawRect(bx + bw * 0.65f, by, bx + bw * 0.65f + 2, by + bh, paint);
            paint.setTextSize(21);
            paint.setColor(0xFFFFD6E0);
            c.drawText("EVIL BOSS · 404 OVERLORD  " + boss.hp + "/" + boss.maxHp, bx, by - 7, paint);
        }

        // ---- 中央横幅（BOSS 警告 / 击破祝贺）----
        if (now < bannerUntil && !bannerText.isEmpty()) {
            float cy = h * 0.42f;
            paint.setColor(0xD0140A1E);
            c.drawRect(0, cy - 66, w, cy + 56, paint);
            paint.setColor(bannerColor);
            c.drawRect(0, cy - 66, w, cy - 60, paint);
            c.drawRect(0, cy + 50, w, cy + 56, paint);
            paint.setTextSize(38);
            paint.setTextAlign(Paint.Align.CENTER);
            c.drawText(bannerText, w / 2f, cy - 12, paint);
            paint.setTextSize(26);
            paint.setColor(0xFFE8E4FF);
            c.drawText(bannerSub, w / 2f, cy + 28, paint);
            paint.setTextAlign(Paint.Align.LEFT);
        }
    }

    public boolean isOver() { return over; }
    public int score() { return score; }
    public int lives() { return lives; }
}
