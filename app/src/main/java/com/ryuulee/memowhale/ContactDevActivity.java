package com.ryuulee.memowhale;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * P5 独立模块 · 联系开发者（DEV.CAT · 猫若依 180 话题 Galgame 对话伙伴）。
 *
 * <p>核心体验：
 * <ol>
 *   <li>初始为睡衣抱猫枕歪眼罩流口水熟睡状态，狂点 20 下原地触发复古 8-bit 像素爆炸 + 浓密烟雾特效，
 *       烟雾散去后以 05 得意 :3 华丽登场；</li>
 *   <li>内置 180 个纯手工话题（150 个多领域常规/黑化话题 + 30 个 Lv.15 专属「死亡级全红选项」话题，
 *       共 540 条选项，驱动 18 套全身高清像素立绘），通过无重复洗牌袋随机推荐 3 题；</li>
 *   <li>好感度 Lv.5（轻微病娇）/ Lv.10（十分爱慕）/ Lv.15+（恐怖病娇背手 & 亮刀双差分）退出对话回大厅微妙进化，
 *       病娇模式自带 60fps 动态暗红故障扫描线、心跳脉冲、漂浮警示粒子与 ECG 波形特效；</li>
 *   <li>Lv.15 病娇模式开启时点击返回键，拿刀若依会突破对话框图层置顶放大并弹出血红色二段挽留对话框：
 *       选「否」瞬间害羞蹭蹭和好；连选两次「是」则一秒破功恢复正常，并在顶栏永久解锁【病娇开关】。</li>
 * </ol>
 */
public class ContactDevActivity extends Activity {

    private static final String PREF_NAME          = "mw_dev_cat_v2";
    private static final String KEY_AFFINITY       = "stat_affinity";
    private static final String KEY_ENERGY         = "stat_energy";
    private static final String KEY_TSUN           = "stat_tsun";
    private static final String KEY_YANDERE        = "stat_yandere";
    private static final String KEY_WAKES          = "wake_count";
    private static final String KEY_SEEN_IDS       = "seen_topic_ids";
    private static final String KEY_YAN_UNLOCKED   = "yan_toggle_unlocked";
    private static final String KEY_YAN_MODE_ON    = "yan_mode_on";

    private static final int WAKE_TAPS_NEEDED = 20;

    private static final int PHASE_SLEEPING  = 0;
    private static final int PHASE_EXPLODING = 1;
    private static final int PHASE_HUB       = 2;
    private static final int PHASE_IN_TOPIC       = 3;
    private static final int PHASE_IN_REPLY       = 4;
    private static final int PHASE_SHADOW_99      = 5;
    private static final int PHASE_TAKEOVER_EMPTY = 6;
    private static final int PHASE_ENDING_SEQ     = 7;
    private static final int PHASE_SISTER_DUO     = 8;

    private boolean shadow99Exiting = false;
    private boolean endingCompleted = false;
    private int emptyDotClicks = 0;
    private int preAbyssDotClicks = 0;
    private boolean endingPanBusy = false;

    // A3/A4/A5：本地访问环境变量 + 四层手势状态（长按摸头 / 快速连点抓包 / 双指捏换装）
    private DevCatMeta.VisitEnv visitEnv;
    private ScaleGestureDetector pinchDetector;
    private GestureDetector longPressDetector;
    private boolean pinchHandledInGesture = false;
    private boolean longPressHandledInGesture = false;
    private long lastPinchSwapMs = 0L;
    private long rapidTapWindowStartMs = 0L;
    private int rapidTapCount = 0;

    private SkinPack sp;
    private SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random rng = new Random();
    private final Map<String, Bitmap> spriteCache = new HashMap<>();

    private List<DevCatScript.Topic> allTopics = new ArrayList<>();
    private List<DevCatScript.Topic> normalTopics = new ArrayList<>();
    private List<DevCatScript.Topic> deathTopics = new ArrayList<>();
    private final List<Integer> normalBag = new ArrayList<>();
    private final List<Integer> deathBag = new ArrayList<>();
    private final List<DevCatScript.Topic> currentBatch = new ArrayList<>();
    private final Set<String> seenTopicIds = new HashSet<>();

    // #5 双姐妹同屏互动（60 条双人对话：40 日常 + 20 病娇镇压，粉色入口 + 摸头/连戳串门）
    private List<DevCatSisterScript.SisterTopic> allSisterTopics = new ArrayList<>();
    private final List<Integer> sisterBag = new ArrayList<>();
    private DevCatSisterScript.SisterTopic currentSisterTopic = null;
    private boolean dualStageActive = false;
    private int sessionHeadpats = 0;
    private int sessionRapidCaught = 0;
    private Runnable cameoDismissTask;

    private int phase = PHASE_SLEEPING;
    private int sleepTaps = 0;
    private int consecutiveHeadPokes = 0;
    private boolean yandereActive = false;
    private boolean lv15KnifeShown = false;
    private int lv15HubVisits = 0;

    // 病娇开关（连点两次「是」破功后解锁，持久化）
    private boolean yandereToggleUnlocked = false;
    private boolean yandereModeOn = true;

    // 置顶放大的返回拦截血红弹窗状态（0=隐藏, 1=第一问, 2=无法回头二段追问）
    private int exitTakeoverStep = 0;

    // 四维数值指标
    private int statAffinity;
    private int statEnergy;
    private int statTsun;
    private int statYandere;

    // UI refs
    private FrameLayout rootLayout;
    private FrameLayout stageLayerView;
    private StarryStageView stageBg;
    private PixelExplosionSmokeView explosionView;
    private ImageView windowBgView;
    private View windowBgScrim;
    private TextView windowBgBadge;
    private TextView memoPeekChip;
    private ImageView spriteView;
    private ImageView ruoliStageView;
    private TextView floatFxText;
    private TextView statDeltaToast;
    private LinearLayout wakeBarWrap;
    private TextView wakeLabel;
    private View wakeFillBar;
    private LinearLayout yanderePopupLayer;
    private Button sleepResetBtn;
    private Button yandereToggleBtn;
    private Button resetAllBtn;
    private TextView speakerTag;

    // 置顶破图层拿刀若依返回拦截遮罩
    private FrameLayout exitTakeoverOverlay;
    private StarryStageView exitTakeoverBg;
    private ImageView exitKnifeImage;
    private TextView exitDialogTitle;
    private TextView exitDialogBody;
    private Button exitBtnYes;
    private Button exitBtnNo;

    // 4-stat HUD
    private TextView tvAffinity, tvEnergy, tvTsun, tvYandere;
    private View barAffinity, barEnergy, barTsun, barYandere;

    // VN dialog & choice box
    private TextView moodTag;
    private TextView dialogText;
    private TextView dialogHint;
    private ScrollView choiceScroll;
    private LinearLayout choiceContainer;

    private ObjectAnimator breatheAnim;
    private Runnable typewriterTask;
    private String fullDialogTarget = "";
    private int typewriterIdx = 0;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);
        prefs = getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        allTopics = DevCatScript.loadTopics(this);
        normalTopics = DevCatScript.filterPool(allTopics, false);
        deathTopics  = DevCatScript.filterPool(allTopics, true);
        allSisterTopics = DevCatSisterScript.loadAll(this);
        visitEnv = DevCatMeta.recordVisitAndGetEnv(this);
        loadStatsAndSeen();
        buildUi();
        if (RuoyiTakeover.isActive(this)) {
            enterTakeoverEmptyPhase();
        } else {
            refreshStatsUi();
            refreshYandereToggleBtn();
            refreshResetAllBtn();
            enterSleepPhase(true);
            checkLocalAchievements();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        refreshWindowBackdrop();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        if (breatheAnim != null) breatheAnim.cancel();
        if (stageBg != null) stageBg.stopAnim();
        if (exitTakeoverBg != null) exitTakeoverBg.stopAnim();
        for (Bitmap bmp : spriteCache.values()) {
            if (bmp != null && !bmp.isRecycled()) bmp.recycle();
        }
        spriteCache.clear();
    }

    @Override public void onBackPressed() {
        if (phase == PHASE_SISTER_DUO) {
            drawNextSisterTopic(null);
            showTopicHub(false);
            return;
        }
        if (phase == PHASE_SHADOW_99 || phase == PHASE_TAKEOVER_EMPTY || phase == PHASE_ENDING_SEQ) {
            super.onBackPressed();
            return;
        }
        if (exitTakeoverStep > 0) {
            // 正在血红拦截框里按返回键 -> 等同于再问一次，不直接逃跑，需点击「是」或「否」
            shakeView(exitKnifeImage, 10f);
            return;
        }
        if (isLv15YandereActive() && phase >= PHASE_HUB) {
            openExitTakeover(1);
            return;
        }
        if (yandereActive && phase >= PHASE_HUB) {
            recoverFromYandere("噗——别真按返回啦！骗你的指挥官，上面三枚假弹窗全是像素装饰，猫猫才不会锁你返回键呢～(⁄ ⁄•⁄ω⁄•⁄ ⁄)");
            return;
        }
        super.onBackPressed();
    }

    private boolean isLv15YandereActive() {
        return getAffinityLevel() >= 15 && yandereModeOn;
    }

    private boolean isShadow99Condition() {
        return DevCatMeta.isEggMasterEnabled(this)
                && !endingCompleted
                && !RuoyiTakeover.isActive(this)
                && isLv15YandereActive()
                && statYandere >= 99;
    }

    private void loadStatsAndSeen() {
        statAffinity = prefs.getInt(KEY_AFFINITY, 10);
        statEnergy   = prefs.getInt(KEY_ENERGY, 65);
        statTsun     = prefs.getInt(KEY_TSUN, 20);
        statYandere  = prefs.getInt(KEY_YANDERE, 5);
        yandereToggleUnlocked = prefs.getBoolean(KEY_YAN_UNLOCKED, false);
        yandereModeOn         = prefs.getBoolean(KEY_YAN_MODE_ON, true);
        endingCompleted       = RuoyiTakeover.isEndingCompleted(this);
        seenTopicIds.clear();
        String raw = prefs.getString(KEY_SEEN_IDS, "");
        if (raw != null && !raw.isEmpty()) {
            for (String s : raw.split(",")) {
                if (!s.trim().isEmpty()) seenTopicIds.add(s.trim());
            }
        }
    }

    private void saveStats() {
        prefs.edit()
                .putInt(KEY_AFFINITY, statAffinity)
                .putInt(KEY_ENERGY, statEnergy)
                .putInt(KEY_TSUN, statTsun)
                .putInt(KEY_YANDERE, statYandere)
                .apply();
    }

    private void saveYandereTogglePrefs() {
        prefs.edit()
                .putBoolean(KEY_YAN_UNLOCKED, yandereToggleUnlocked)
                .putBoolean(KEY_YAN_MODE_ON, yandereModeOn)
                .apply();
    }

    private void markTopicSeen(String topicId) {
        if (topicId == null || topicId.isEmpty()) return;
        if (seenTopicIds.add(topicId)) {
            StringBuilder sb = new StringBuilder();
            for (String s : seenTopicIds) {
                if (sb.length() > 0) sb.append(',');
                sb.append(s);
            }
            prefs.edit().putString(KEY_SEEN_IDS, sb.toString()).apply();
        }
    }

    private void buildUi() {
        rootLayout = new FrameLayout(this);
        FrameLayout root = rootLayout;
        root.setBackgroundColor(0xFF120F24);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // ---- 1. 顶栏 ----
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(8), dp(10), dp(8), dp(10));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        Button backBtn = new Button(this);
        backBtn.setText("‹ 返回");
        backBtn.setTextSize(sp.monoSize);
        backBtn.setSingleLine(true);
        UiComponents.styleBarButton(backBtn, this, sp, sp.borderStrong(), sp.text);
        backBtn.setPadding(dp(4), 0, dp(4), 0);
        backBtn.setOnClickListener(v -> onBackPressed());
        LinearLayout.LayoutParams bkp = new LinearLayout.LayoutParams(dp(64), dp(34));
        bkp.setMargins(0, 0, dp(6), 0);
        bar.addView(backBtn, bkp);

        TextView title = new TextView(this);
        title.setText("联系开发者");
        UiComponents.styleTopTitle(title, sp, sp.titleSize);
        bar.addView(title);

        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));

        // 真结局通关后永久解锁的【重置】按钮（一键重置全部进度重玩）
        resetAllBtn = new Button(this);
        resetAllBtn.setText("↺ 重置");
        resetAllBtn.setTextSize(10f);
        UiComponents.styleBarButton(resetAllBtn, this, sp, 0xFFFDE047, 0xFFFFF4B8);
        resetAllBtn.setVisibility(View.GONE);
        resetAllBtn.setOnClickListener(v -> confirmAndResetAll());
        LinearLayout.LayoutParams rslp = new LinearLayout.LayoutParams(dp(58), dp(32));
        rslp.setMargins(0, 0, dp(4), 0);
        bar.addView(resetAllBtn, rslp);

        // 破功后永久解锁的【病娇开关】
        yandereToggleBtn = new Button(this);
        yandereToggleBtn.setTextSize(10f);
        yandereToggleBtn.setVisibility(View.GONE);
        yandereToggleBtn.setOnClickListener(v -> onToggleYandereSwitch());
        LinearLayout.LayoutParams ytlp = new LinearLayout.LayoutParams(dp(74), dp(32));
        ytlp.setMargins(0, 0, dp(4), 0);
        bar.addView(yandereToggleBtn, ytlp);

        sleepResetBtn = new Button(this);
        sleepResetBtn.setText("💤补觉");
        sleepResetBtn.setTextSize(10f);
        UiComponents.styleBarButton(sleepResetBtn, this, sp, 0xFF6E5AE6, 0xFFD9C7FF);
        sleepResetBtn.setOnClickListener(v -> enterSleepPhase(false));
        sleepResetBtn.setVisibility(View.GONE);
        bar.addView(sleepResetBtn, new LinearLayout.LayoutParams(dp(58), dp(32)));

        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        // ---- 2. 四维像素数值指标 HUD（好感 / 元气 / 傲娇 / 黑化） ----
        LinearLayout statStrip = new LinearLayout(this);
        statStrip.setOrientation(LinearLayout.HORIZONTAL);
        statStrip.setBackgroundColor(0xEE141028);
        statStrip.setPadding(dp(8), dp(6), dp(8), dp(6));

        StatCell cAff = makeStatCell("♥ 好感", 0xFFF472B6);
        StatCell cEng = makeStatCell("⚡ 元气", 0xFF5EEAD4);
        StatCell cTsu = makeStatCell("🔥 傲娇", 0xFFFBBF24);
        StatCell cYan = makeStatCell("🌀 黑化", 0xFFF43F5E);
        tvAffinity = cAff.label; barAffinity = cAff.fill;
        tvEnergy   = cEng.label; barEnergy   = cEng.fill;
        tvTsun     = cTsu.label; barTsun     = cTsu.fill;
        tvYandere  = cYan.label; barYandere  = cYan.fill;

        LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(0, -2, 1f);
        cellLp.setMargins(dp(3), 0, dp(3), 0);
        statStrip.addView(cAff.box, cellLp);
        statStrip.addView(cEng.box, cellLp);
        statStrip.addView(cTsu.box, cellLp);
        statStrip.addView(cYan.box, cellLp);
        col.addView(statStrip, new LinearLayout.LayoutParams(-1, -2));

        View div = new View(this);
        div.setBackgroundColor(0x447B61FF);
        col.addView(div, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));

        // ---- 3. 中央全身高清像素立绘舞台（升级 60fps 动态病娇特效背景） ----
        stageLayerView = new FrameLayout(this);
        FrameLayout stageLayer = stageLayerView;
        stageBg = new StarryStageView(this, false);
        stageLayer.addView(stageBg, new FrameLayout.LayoutParams(-1, -1));

        // 昼夜窗景层（随手机真实时段自动切换，沉稳暗调压暗层护主体；黑化/里世界自动退场）
        windowBgView = new ImageView(this);
        windowBgView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        stageLayer.addView(windowBgView, new FrameLayout.LayoutParams(-1, -1));

        windowBgScrim = new View(this);
        windowBgScrim.setBackgroundColor(0x280B0818);
        stageLayer.addView(windowBgScrim, new FrameLayout.LayoutParams(-1, -1));
        refreshWindowBackdrop();

        wakeBarWrap = new LinearLayout(this);
        wakeBarWrap.setOrientation(LinearLayout.VERTICAL);
        wakeBarWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        wakeBarWrap.setPadding(dp(20), dp(8), dp(20), dp(6));
        wakeBarWrap.setBackgroundColor(0xA6120E24);

        wakeLabel = new TextView(this);
        wakeLabel.setText("💤 狂点猫猫蓄满 20 下叫醒开发者！(0/" + WAKE_TAPS_NEEDED + ")");
        wakeLabel.setTextSize(11.5f);
        wakeLabel.setTextColor(0xFF9AF6E6);
        UiTheme.applyTypeface(wakeLabel, sp, true);
        wakeLabel.setGravity(Gravity.CENTER);
        wakeBarWrap.addView(wakeLabel);

        FrameLayout track = new FrameLayout(this);
        track.setBackground(PixelArt.pixelCard(this, sp, 0xFF1D1736, 0xFF7B61FF, 0));
        track.setPadding(dp(2), dp(2), dp(2), dp(2));
        wakeFillBar = new View(this);
        wakeFillBar.setBackgroundColor(0xFF5EEAD4);
        track.addView(wakeFillBar, new FrameLayout.LayoutParams(dp(4), -1));
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(dp(240), dp(12));
        trLp.setMargins(0, dp(5), 0, 0);
        wakeBarWrap.addView(track, trLp);

        FrameLayout.LayoutParams wbLp = new FrameLayout.LayoutParams(-1, -2);
        wbLp.gravity = Gravity.TOP;
        stageLayer.addView(wakeBarWrap, wbLp);

        spriteView = new ImageView(this);
        spriteView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        spriteView.setClickable(true);
        spriteView.setContentDescription("猫若依像素立绘");
        setupSpriteGestureDetectors();
        spriteView.setOnTouchListener((v, ev) -> {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                pinchHandledInGesture = false;
                longPressHandledInGesture = false;
            }
            if (pinchDetector != null) pinchDetector.onTouchEvent(ev);
            if (longPressDetector != null && ev.getPointerCount() == 1 && !pinchHandledInGesture) {
                longPressDetector.onTouchEvent(ev);
            }
            if (action == MotionEvent.ACTION_UP) {
                if (!pinchHandledInGesture && !longPressHandledInGesture) {
                    float relY = (v.getHeight() > 0) ? (ev.getY() / v.getHeight()) : 0.5f;
                    handleSpriteTap(relY);
                }
            }
            return true;
        });
        FrameLayout.LayoutParams spLp = new FrameLayout.LayoutParams(-1, -1);
        spLp.setMargins(dp(10), dp(14), dp(10), dp(2));
        stageLayer.addView(spriteView, spLp);

        // 右侧鲸若离同屏像素立绘（默认隐藏，双人对话与查岗串门时丝滑滑入）
        ruoliStageView = new ImageView(this);
        ruoliStageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ruoliStageView.setContentDescription("鲸若离像素立绘");
        ruoliStageView.setVisibility(View.GONE);
        FrameLayout.LayoutParams rlLp = new FrameLayout.LayoutParams(dp(200), -1);
        rlLp.gravity = Gravity.BOTTOM | Gravity.END;
        rlLp.setMargins(0, dp(22), -dp(4), dp(2));
        stageLayer.addView(ruoliStageView, rlLp);

        explosionView = new PixelExplosionSmokeView(this);
        explosionView.setClickable(false);
        stageLayer.addView(explosionView, new FrameLayout.LayoutParams(-1, -1));

        floatFxText = new TextView(this);
        floatFxText.setTextSize(15.5f);
        floatFxText.setTextColor(0xFF5EEAD4);
        UiTheme.applyTypeface(floatFxText, sp, true);
        floatFxText.setShadowLayer(4f, 0f, dp(1), 0xEE080614);
        floatFxText.setAlpha(0f);
        FrameLayout.LayoutParams fxLp = new FrameLayout.LayoutParams(-2, -2);
        fxLp.gravity = Gravity.TOP | Gravity.END;
        fxLp.setMargins(0, dp(48), dp(18), 0);
        stageLayer.addView(floatFxText, fxLp);

        statDeltaToast = new TextView(this);
        statDeltaToast.setTextSize(11f);
        statDeltaToast.setTextColor(0xFFFFF4D6);
        UiTheme.applyTypeface(statDeltaToast, sp, true);
        statDeltaToast.setPadding(dp(10), dp(4), dp(10), dp(4));
        statDeltaToast.setBackground(PixelArt.pixelCard(this, sp, 0xDD1A1434, 0xFFFDE047, 0));
        statDeltaToast.setAlpha(0f);
        FrameLayout.LayoutParams dtToastLp = new FrameLayout.LayoutParams(-2, -2);
        dtToastLp.gravity = Gravity.TOP | Gravity.START;
        dtToastLp.setMargins(dp(12), dp(48), 0, 0);
        stageLayer.addView(statDeltaToast, dtToastLp);

        yanderePopupLayer = buildYandereFakePopups();
        yanderePopupLayer.setVisibility(View.GONE);
        FrameLayout.LayoutParams ypLp = new FrameLayout.LayoutParams(-1, -2);
        ypLp.gravity = Gravity.TOP;
        ypLp.setMargins(dp(8), dp(8), dp(8), 0);
        stageLayer.addView(yanderePopupLayer, ypLp);

        // 舞台顶部左右角微胶囊：左上「🐾 偷看备忘」（只读），右上「🌆 窗景昼夜切换」
        memoPeekChip = new TextView(this);
        memoPeekChip.setText("🐾 偷看备忘");
        memoPeekChip.setTextSize(10f);
        memoPeekChip.setTextColor(0xFF9AF6E6);
        memoPeekChip.setPadding(dp(8), dp(4), dp(8), dp(4));
        memoPeekChip.setBackground(PixelArt.pixelCard(this, sp, 0xCC16122E, 0xFF5EEAD4, 0));
        UiTheme.applyTypeface(memoPeekChip, sp, true);
        memoPeekChip.setClickable(true);
        memoPeekChip.setVisibility(View.GONE);
        memoPeekChip.setOnClickListener(v -> triggerMemoPeekReaction());
        FrameLayout.LayoutParams mpLp = new FrameLayout.LayoutParams(-2, -2);
        mpLp.gravity = Gravity.TOP | Gravity.START;
        mpLp.setMargins(dp(10), dp(10), 0, 0);
        stageLayer.addView(memoPeekChip, mpLp);

        windowBgBadge = new TextView(this);
        windowBgBadge.setText(DevCatMeta.resolveBgShortBadge(this));
        windowBgBadge.setTextSize(10f);
        windowBgBadge.setTextColor(0xFFE9D5FF);
        windowBgBadge.setPadding(dp(8), dp(4), dp(8), dp(4));
        windowBgBadge.setBackground(PixelArt.pixelCard(this, sp, 0xCC16122E, 0xFFA78BFA, 0));
        UiTheme.applyTypeface(windowBgBadge, sp, true);
        windowBgBadge.setClickable(true);
        windowBgBadge.setVisibility(View.GONE);
        windowBgBadge.setOnClickListener(v -> {
            DevCatSfx.playTap(this);
            int mode = DevCatMeta.cycleBgMode(this);
            refreshWindowBackdrop();
            showFloatFx(DevCatMeta.resolveBgShortBadge(this), 0xFFA78BFA);
            Toast.makeText(this, "窗景已切换：" + DevCatMeta.BG_MODE_LABELS[mode], Toast.LENGTH_SHORT).show();
        });
        FrameLayout.LayoutParams bgLp = new FrameLayout.LayoutParams(-2, -2);
        bgLp.gravity = Gravity.TOP | Gravity.END;
        bgLp.setMargins(0, dp(10), dp(10), 0);
        stageLayer.addView(windowBgBadge, bgLp);

        col.addView(stageLayer, new LinearLayout.LayoutParams(-1, 0, 1f));

        // ---- 4. 视觉小说风像素对话框 ----
        LinearLayout dialogBox = new LinearLayout(this);
        dialogBox.setOrientation(LinearLayout.VERTICAL);
        dialogBox.setBackground(PixelArt.pixelCard(this, sp, 0xEE181430, 0xFF8B6BFF, 0xFF5EEAD4));
        dialogBox.setPadding(dp(12), dp(9), dp(12), dp(9));
        dialogBox.setClickable(true);
        dialogBox.setOnClickListener(v -> {
            if (phase == PHASE_SLEEPING) {
                handleSpriteTap(0.45f);
            } else if (typewriterIdx < fullDialogTarget.length()) {
                finishTypewriterNow();
            }
        });

        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);

        speakerTag = new TextView(this);
        speakerTag.setText("🐱 猫若依 · 开发者");
        speakerTag.setTextSize(12f);
        speakerTag.setTextColor(0xFFD9C7FF);
        UiTheme.applyTypeface(speakerTag, sp, true);
        nameRow.addView(speakerTag);

        moodTag = UiComponents.techBadge(this, sp, "SLEEPING",
                0xFF5EEAD4, 0x335EEAD4, 0xFF5EEAD4);
        LinearLayout.LayoutParams mtLp = new LinearLayout.LayoutParams(-2, -2);
        mtLp.setMargins(dp(8), 0, 0, 0);
        nameRow.addView(moodTag, mtLp);

        nameRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));

        dialogHint = new TextView(this);
        dialogHint.setText("狂点猫猫 20 下 ▾");
        dialogHint.setTextSize(10f);
        dialogHint.setTextColor(0xAA9E92C6);
        UiTheme.applyTypeface(dialogHint, sp, false);
        nameRow.addView(dialogHint);

        dialogBox.addView(nameRow, new LinearLayout.LayoutParams(-1, -2));

        dialogText = new TextView(this);
        dialogText.setTextSize(13.5f);
        dialogText.setLineSpacing(dp(3), 1f);
        dialogText.setTextColor(0xFFF6F2FF);
        UiTheme.applyTypeface(dialogText, sp, false);
        dialogText.setMinLines(3);
        dialogText.setMaxLines(4);
        LinearLayout.LayoutParams dtLp = new LinearLayout.LayoutParams(-1, -2);
        dtLp.setMargins(0, dp(5), 0, 0);
        dialogBox.addView(dialogText, dtLp);

        LinearLayout.LayoutParams dbLp = new LinearLayout.LayoutParams(-1, -2);
        dbLp.setMargins(dp(10), dp(4), dp(10), dp(4));
        col.addView(dialogBox, dbLp);

        // ---- 5. 纯 Galgame 选择题面板 ----
        choiceScroll = new ScrollView(this);
        choiceScroll.setVerticalScrollBarEnabled(false);
        choiceContainer = new LinearLayout(this);
        choiceContainer.setOrientation(LinearLayout.VERTICAL);
        choiceContainer.setPadding(dp(10), dp(2), dp(10), dp(10));
        choiceScroll.addView(choiceContainer);
        choiceScroll.setVisibility(View.GONE);
        col.addView(choiceScroll, new LinearLayout.LayoutParams(-1, dp(196)));

        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // ---- 6. 最高图层：Lv.15 拿刀若依破框置顶放大 + 血红色挽留确认窗 ----
        exitTakeoverOverlay = buildExitTakeoverOverlay();
        exitTakeoverOverlay.setVisibility(View.GONE);
        root.addView(exitTakeoverOverlay, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
        PixelTransition.playIfNeeded(this);
    }

    /** 构建覆盖全屏最高图层的「拿刀若依突破对话框放大 + 血红色二段挽留窗」。 */
    private FrameLayout buildExitTakeoverOverlay() {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setClickable(true); // 拦截底层所有触控
        wrap.setFocusable(true);

        // 全屏暗红动态故障背景层
        exitTakeoverBg = new StarryStageView(this, true);
        wrap.addView(exitTakeoverBg, new FrameLayout.LayoutParams(-1, -1));

        // 突破对话框区域、直接置顶放大的拿刀若依立绘
        exitKnifeImage = new ImageView(this);
        exitKnifeImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        exitKnifeImage.setContentDescription("拿刀猫若依置顶放大立绘");
        FrameLayout.LayoutParams klp = new FrameLayout.LayoutParams(-1, -1);
        klp.setMargins(0, dp(24), 0, dp(140));
        wrap.addView(exitKnifeImage, klp);

        // 底部血红色像素确认对话框
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(PixelArt.pixelCard(this, sp, 0xF52A0611, 0xFFFF2A4B, 0xFFFF6B8B));
        box.setPadding(dp(16), dp(14), dp(16), dp(16));

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);

        exitDialogTitle = new TextView(this);
        exitDialogTitle.setText("🔪 猫若依 · 终极病娇");
        exitDialogTitle.setTextSize(13.5f);
        exitDialogTitle.setTextColor(0xFFFF8BA7);
        UiTheme.applyTypeface(exitDialogTitle, sp, true);
        hdr.addView(exitDialogTitle);

        TextView warnPill = UiComponents.techBadge(this, sp, "LV.15 // BLOOD ALERT",
                0xFFFF2A4B, 0x44FF2A4B, 0xFFFF2A4B);
        LinearLayout.LayoutParams wpl = new LinearLayout.LayoutParams(-2, -2);
        wpl.setMargins(dp(8), 0, 0, 0);
        hdr.addView(warnPill, wpl);
        box.addView(hdr, new LinearLayout.LayoutParams(-1, -2));

        exitDialogBody = new TextView(this);
        exitDialogBody.setTextSize(14.5f);
        exitDialogBody.setLineSpacing(dp(4), 1f);
        exitDialogBody.setTextColor(0xFFFFE4EC);
        UiTheme.applyTypeface(exitDialogBody, sp, true);
        LinearLayout.LayoutParams bdl = new LinearLayout.LayoutParams(-1, -2);
        bdl.setMargins(0, dp(10), 0, dp(14));
        box.addView(exitDialogBody, bdl);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);

        exitBtnYes = new Button(this);
        exitBtnYes.setText("是 · 选择离开");
        exitBtnYes.setTextSize(13.5f);
        exitBtnYes.setAllCaps(false);
        UiTheme.applyTypeface(exitBtnYes, sp, true);
        exitBtnYes.setTextColor(0xFFFFE4EC);
        exitBtnYes.setBackground(PixelArt.pixelCard(this, sp, 0xFF7F0D24, 0xFFFF2A4B, 0xFFFF6B8B));
        exitBtnYes.setOnClickListener(v -> onExitTakeoverYes());
        LinearLayout.LayoutParams ylp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        ylp.setMargins(0, 0, dp(8), 0);
        btnRow.addView(exitBtnYes, ylp);

        exitBtnNo = new Button(this);
        exitBtnNo.setText("否 · 留下陪你");
        exitBtnNo.setTextSize(13.5f);
        exitBtnNo.setAllCaps(false);
        UiTheme.applyTypeface(exitBtnNo, sp, true);
        exitBtnNo.setTextColor(0xFF1A0812);
        exitBtnNo.setBackground(PixelArt.pixelCard(this, sp, 0xFFFFB4CC, 0xFFFFF0F5, 0));
        exitBtnNo.setOnClickListener(v -> onExitTakeoverNo());
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        nlp.setMargins(dp(8), 0, 0, 0);
        btnRow.addView(exitBtnNo, nlp);

        box.addView(btnRow, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout.LayoutParams boxLp = new FrameLayout.LayoutParams(-1, -2);
        boxLp.gravity = Gravity.BOTTOM;
        boxLp.setMargins(dp(12), 0, dp(12), dp(22));
        wrap.addView(box, boxLp);

        return wrap;
    }

    private void openExitTakeover(int step) {
        DevCatSfx.playYanderePulse(this);
        exitTakeoverStep = step;
        Bitmap knifeBmp = loadSpriteNoDpi(DevCatScript.SPR_AFF_LV15_KNIFE);
        if (knifeBmp != null) {
            BitmapDrawable bd = new BitmapDrawable(getResources(), knifeBmp);
            bd.setFilterBitmap(false);
            bd.setAntiAlias(false);
            exitKnifeImage.setImageDrawable(bd);
        }

        exitTakeoverOverlay.setVisibility(View.VISIBLE);
        exitTakeoverOverlay.bringToFront();
        exitTakeoverBg.setYandereMode(true);

        if (step == 1) {
            exitDialogTitle.setText("🔪 猫若依 · 终极病娇");
            exitDialogBody.setText("……指挥官，你刚刚是不是点了【返回键】？\n画面已经锁住了哦——你真的、想要选择离开猫若依吗？");
            exitBtnYes.setText("是 · 选择离开");
            exitBtnNo.setText("否 · 留下陪你");

            exitTakeoverOverlay.setAlpha(0f);
            exitTakeoverOverlay.animate().alpha(1f).setDuration(220).start();
            exitKnifeImage.setScaleX(1.0f);
            exitKnifeImage.setScaleY(1.0f);
            exitKnifeImage.setTranslationY(dp(40));
            exitKnifeImage.animate()
                    .scaleX(1.42f).scaleY(1.42f)
                    .translationY(dp(16))
                    .setDuration(320)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
            shakeView(exitKnifeImage, 12f);
        } else {
            exitDialogTitle.setText("🔪 猫若依 · 最后警告");
            exitDialogBody.setText("再问你最后一次哦……\n做出这个选择之后，就真的无法回头了。想清楚——指挥官，你确定一定要离开吗？");
            exitBtnYes.setText("是 · 确定离开");
            exitBtnNo.setText("否 · 算了留下吧");

            exitKnifeImage.animate()
                    .scaleX(1.58f).scaleY(1.58f)
                    .translationY(dp(26))
                    .setDuration(240)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
            shakeView(exitKnifeImage, 16f);
        }
    }

    private void closeExitTakeover() {
        exitTakeoverStep = 0;
        exitTakeoverBg.setYandereMode(false);
        exitTakeoverOverlay.setVisibility(View.GONE);
    }

    private void onExitTakeoverYes() {
        if (exitTakeoverStep == 1) {
            openExitTakeover(2);
            return;
        }
        // 二段追问依然选「是」 -> 一秒破功！恢复正常状态，并永久解锁顶栏【病娇开关】！
        closeExitTakeover();
        yandereToggleUnlocked = true;
        yandereModeOn = false;
        saveYandereTogglePrefs();
        refreshYandereToggleBtn();

        setYandereVisual(false);
        applyStats(4, 6, 4, -50, "💥 一秒破功!");
        drawThreeRandomTopics();
        phase = PHASE_HUB;
        setSprite(DevCatScript.SPR_SHY, true);
        setMoodBadge("SHY · 一秒破功!!", 0xFFF472B6);
        dialogHint.setText("已解锁顶栏【病娇开关】 ✨");
        say("噗嗤——哈哈哈演不下去了啦！！一秒破功！！其实才没有什么无法回头呢，逗你玩的啦～顶栏已经解锁【病娇开关】，以后想看乖猫猫还是恐怖病娇全由指挥官一键掌控！(⁄ ⁄•⁄ω⁄•⁄ ⁄)");
        renderHubChoices();
    }

    private void onExitTakeoverNo() {
        // 选「否」 -> 瞬间变得害羞，蹭一蹭你，马上和好！
        closeExitTakeover();
        setYandereVisual(false);
        applyStats(5, 5, 2, -25, "♥♥ 蹭蹭和好!");
        setSprite(DevCatScript.SPR_SHY, true);
        setMoodBadge("SHY · 蹭蹭和好 ♥", 0xFFF472B6);
        dialogHint.setText("和好如初 ♥");
        // 可爱害羞左右蹭蹭动画
        ObjectAnimator.ofFloat(spriteView, "translationX", 0f, -dp(8), dp(8), -dp(5), dp(5), 0f)
                .setDuration(520).start();
        say("呜喵……我就知道指挥官最舍不得离开我啦！（啪地把小刀丢到一边，红着脸凑过来轻轻蹭了蹭你的脸颊）好啦好啦不吓你了，我们马上和好，继续聊吧～♥");
        if (phase == PHASE_HUB) {
            renderHubChoices();
        }
    }

    private void refreshYandereToggleBtn() {
        if (yandereToggleBtn == null) return;
        if (yandereToggleUnlocked && phase >= PHASE_HUB && phase < PHASE_SHADOW_99 && getAffinityLevel() >= 15) {
            yandereToggleBtn.setVisibility(View.VISIBLE);
            if (yandereModeOn) {
                yandereToggleBtn.setText("🔪病娇:开");
                UiComponents.styleBarButton(yandereToggleBtn, this, sp, 0xFFFF2A4B, 0xFFFFB4DC);
            } else {
                yandereToggleBtn.setText("🌸病娇:关");
                UiComponents.styleBarButton(yandereToggleBtn, this, sp, 0xFF5EEAD4, 0xFF9AF6E6);
            }
        } else {
            yandereToggleBtn.setVisibility(View.GONE);
        }
    }

    private void refreshResetAllBtn() {
        if (resetAllBtn == null) return;
        boolean show = endingCompleted
                && phase != PHASE_SHADOW_99
                && phase != PHASE_TAKEOVER_EMPTY
                && phase != PHASE_ENDING_SEQ;
        resetAllBtn.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void confirmAndResetAll() {
        new AlertDialog.Builder(this)
                .setTitle("↺ 重置全部进度？")
                .setMessage("将清空「联系开发者」的全部好感度、四维数值、已探索话题、病娇开关与真结局记录，回到最初从头重新玩一遍（不影响你的备忘录与圆桌数据）。确定重置吗？")
                .setNegativeButton("再想想", null)
                .setPositiveButton("确定重置", (d, w) -> performResetAll())
                .show();
    }

    private void performResetAll() {
        handler.removeCallbacksAndMessages(null);
        closeExitTakeover();
        RuoyiTakeover.resetAll(this);
        normalBag.clear();
        deathBag.clear();
        currentBatch.clear();
        lv15HubVisits = 0;
        lv15KnifeShown = false;
        emptyDotClicks = 0;
        preAbyssDotClicks = 0;
        endingPanBusy = false;
        loadStatsAndSeen();
        refreshStatsUi();
        refreshYandereToggleBtn();
        refreshResetAllBtn();
        showFloatFx("↺ 已重置!", 0xFFFDE047);
        enterSleepPhase(true);
    }

    private void onToggleYandereSwitch() {
        yandereModeOn = !yandereModeOn;
        saveYandereTogglePrefs();
        refreshYandereToggleBtn();
        drawThreeRandomTopics();
        if (yandereModeOn) {
            showFloatFx("🔪 病娇开启!", 0xFFFF2A4B);
            showTopicHub(false);
        } else {
            showFloatFx("🌸 乖猫模式!", 0xFF5EEAD4);
            showTopicHub(false);
        }
    }

    private static final class StatCell {
        final LinearLayout box;
        final TextView label;
        final View fill;
        StatCell(LinearLayout box, TextView label, View fill) {
            this.box = box;
            this.label = label;
            this.fill = fill;
        }
    }

    private StatCell makeStatCell(String title, int color) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(5), dp(4), dp(5), dp(4));
        box.setBackground(PixelArt.pixelCard(this, sp, 0xFF1C1736, SkinPack.withAlpha(color, 0x88), 0));

        TextView lbl = new TextView(this);
        lbl.setText(title + " 0");
        lbl.setTextSize(9.5f);
        lbl.setTextColor(color);
        lbl.setSingleLine(true);
        UiTheme.applyTypeface(lbl, sp, true);
        box.addView(lbl);

        FrameLayout track = new FrameLayout(this);
        track.setBackgroundColor(0xFF0E0B1D);
        View fill = new View(this);
        fill.setBackgroundColor(color);
        track.addView(fill, new FrameLayout.LayoutParams(dp(4), -1));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, dp(5));
        tlp.setMargins(0, dp(3), 0, 0);
        box.addView(track, tlp);

        return new StatCell(box, lbl, fill);
    }

    private LinearLayout buildYandereFakePopups() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_HORIZONTAL);
        String[] alerts = {
                "⚠ 结局持续延伸中…",
                "🔒 返回键(才没)锁定",
                "🌀 对吧对吧对吧？"
        };
        for (String a : alerts) {
            TextView tv = new TextView(this);
            tv.setText(a);
            tv.setTextSize(10f);
            tv.setTextColor(0xFFFFB4DC);
            UiTheme.applyTypeface(tv, sp, true);
            tv.setPadding(dp(7), dp(5), dp(7), dp(5));
            tv.setBackground(PixelArt.pixelCard(this, sp, 0xDD2A1038, 0xFFF43F5E, 0xFFA855F7));
            tv.setClickable(true);
            tv.setOnClickListener(v -> {
                if (yandereActive && !isLv15YandereActive()) {
                    recoverFromYandere("噗嗤——别点假弹窗啦！猫猫完全演不下去咯，才不会删你软件呢～(⁄ ⁄•⁄ω⁄•⁄ ⁄)");
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(dp(3), 0, dp(3), 0);
            wrap.addView(tv, lp);
        }
        return wrap;
    }

    // ---- 双洗牌袋：Lv.15 病娇模式专属 30 条死亡题库 vs 150 条常规题库 ----

    private void drawThreeRandomTopics() {
        currentBatch.clear();
        boolean useDeath = isLv15YandereActive() && !deathTopics.isEmpty();
        List<DevCatScript.Topic> pool = useDeath ? deathTopics : normalTopics;
        List<Integer> bag = useDeath ? deathBag : normalBag;
        if (pool.isEmpty()) pool = allTopics;
        if (pool.isEmpty()) return;

        int want = Math.min(3, pool.size());
        Set<String> pickedIds = new HashSet<>();
        while (currentBatch.size() < want) {
            if (bag.isEmpty()) {
                for (int i = 0; i < pool.size(); i++) bag.add(i);
                Collections.shuffle(bag, rng);
            }
            int idx = bag.remove(bag.size() - 1);
            DevCatScript.Topic t = pool.get(idx);
            if (pickedIds.add(t.id)) {
                currentBatch.add(t);
            }
        }
    }

    // ---- 阶段流转 ----

    private void enterSleepPhase(boolean initial) {
        handler.removeCallbacksAndMessages(null);
        closeExitTakeover();
        phase = PHASE_SLEEPING;
        sleepTaps = 0;
        consecutiveHeadPokes = 0;
        setYandereVisual(false);
        setSpeaker("🐱 猫若依 · 开发者", 0xFFD9C7FF);
        sleepResetBtn.setVisibility(View.GONE);
        yandereToggleBtn.setVisibility(View.GONE);
        refreshResetAllBtn();
        wakeBarWrap.setVisibility(View.VISIBLE);
        choiceScroll.setVisibility(View.GONE);
        spriteView.setTranslationX(0f);
        spriteView.setTranslationY(0f);
        spriteView.setVisibility(View.VISIBLE);
        setSprite(DevCatScript.SPR_SLEEP, false);
        updateWakeProgressUi();
        setMoodBadge("SLEEPING", 0xFF5EEAD4);
        dialogHint.setText("狂点猫猫 20 下叫醒 ▾");
        startBreathing(true);
        showFloatFx("z Z Z", 0xFF5EEAD4);
        if (initial) {
            say("呼噜……呼噜……（开发完备忘鲸累瘫在工位里，抱着紫猫抱枕流口水熟睡中……狂点她 20 下试试会发生什么！）");
        } else {
            say("唔嗯……换回睡衣戴上歪歪眼罩再补一觉哦……想再看一次 20 连戳爆破登场随时狂点我喵……zzZ");
        }
    }

    private void triggerExplosionAndDebut() {
        DevCatSfx.playUnlock(this);
        phase = PHASE_EXPLODING;
        wakeBarWrap.setVisibility(View.GONE);
        if (breatheAnim != null) breatheAnim.cancel();
        spriteView.setTranslationY(0f);

        int wakes = prefs.getInt(KEY_WAKES, 0) + 1;
        prefs.edit().putInt(KEY_WAKES, wakes).apply();
        applyStats(3, 8, 2, 0, "💥 BOOM!!");

        setMoodBadge("BOOM!! 💥", 0xFFFDE047);
        dialogHint.setText("烟雾散开中…");
        say("砰咚————！！（轰隆一声炸开一团紫薄荷像素烟雾！等烟雾散开看看谁登场了——！）");

        shakeSprite(14f);
        spriteView.setVisibility(View.INVISIBLE);

        explosionView.playExplosion(
                () -> {
                    setSprite(DevCatScript.SPR_PROUD, false);
                    spriteView.setVisibility(View.VISIBLE);
                    spriteView.setScaleX(0.86f);
                    spriteView.setScaleY(0.86f);
                    spriteView.animate().scaleX(1f).scaleY(1f)
                            .setDuration(420)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                },
                () -> {
                    sleepResetBtn.setVisibility(View.VISIBLE);
                    choiceScroll.setVisibility(View.VISIBLE);
                    startBreathing(false);
                    showFloatFx("★ 登场 :3", 0xFFFDE047);
                    drawThreeRandomTopics();
                    showTopicHub(true);
                    refreshYandereToggleBtn();
                }
        );
    }

    /** 显示 3 个随机推荐话题 + 底部「更多对话」洗牌按钮；退出对话回大厅按好感等级微妙切换立绘与动态特效。 */
    private void showTopicHub(boolean isDebut) {
        setDualStageMode(false);
        phase = PHASE_HUB;
        setSpeaker("🐱 猫若依 · 开发者", 0xFFD9C7FF);
        refreshYandereToggleBtn();
        refreshResetAllBtn();
        if (isShadow99Condition()) {
            enterShadow99Phase();
            return;
        }
        int affLv = getAffinityLevel();
        boolean lv15Yan = isLv15YandereActive();

        // 若当前批次跟病娇模式状态不匹配（例如刚升上 Lv.15 或切换了病娇开关），立刻重抽对应池子
        if (!currentBatch.isEmpty() && currentBatch.get(0).death != lv15Yan) {
            drawThreeRandomTopics();
        }

        int outfitIdx = DevCatMeta.getOutfitIndex(this);
        if (isDebut) {
            setYandereVisual(lv15Yan);
            if (lv15Yan) yanderePopupLayer.setVisibility(View.GONE);
            setSprite(outfitIdx > 0 ? DevCatMeta.OUTFIT_SPRITES[outfitIdx] : DevCatScript.SPR_PROUD, false);
            setMoodBadge(outfitIdx > 0 ? DevCatMeta.OUTFIT_NAMES[outfitIdx] : "PROUD :3", 0xFFFDE047);
            String debutText = DevCatMeta.buildDebutGreeting(visitEnv, allTopics.size(), seenTopicIds.size());
            DevCatMeta.MemoPeek peek = DevCatMeta.peekRecentMemo(this);
            if (peek != null && !lv15Yan) {
                debutText = debutText + "\n" + peek.tag + "：" + peek.line;
            }
            say(debutText);
        } else if (lv15Yan) {
            lv15HubVisits++;
            lv15KnifeShown = (lv15HubVisits % 2 == 0);
            setYandereVisual(true);
            yanderePopupLayer.setVisibility(lv15KnifeShown ? View.VISIBLE : View.GONE);
            setSprite(lv15KnifeShown ? DevCatScript.SPR_AFF_LV15_KNIFE : DevCatScript.SPR_AFF_LV15_BEHIND, true);
            setMoodBadge(lv15KnifeShown ? "恐怖病娇 · 亮刀 🔪" : "恐怖病娇 · 背手 ♪",
                    lv15KnifeShown ? 0xFFFF2A4B : 0xFFE879F9);
            if (lv15KnifeShown) shakeSprite(6f);
            say(DevCatScript.hubBannerLineForLevel(rng, affLv, lv15KnifeShown, seenTopicIds.size(), allTopics.size()));
        } else if (outfitIdx > 0) {
            setYandereVisual(false);
            setSprite(DevCatMeta.OUTFIT_SPRITES[outfitIdx], true);
            setMoodBadge("👗 " + DevCatMeta.OUTFIT_NAMES[outfitIdx], 0xFF5EEAD4);
            say("[" + visitEnv.weekdayCn + " " + visitEnv.hhmm + " · 连来第 " + visitEnv.streakDays + " 天] "
                    + DevCatScript.hubBannerLineForLevel(rng, affLv, false, seenTopicIds.size(), allTopics.size()));
        } else if (affLv >= 10) {
            setYandereVisual(false);
            setSprite(DevCatScript.SPR_AFF_LV10, true);
            setMoodBadge("十分爱慕 ♥ Lv." + affLv, 0xFFF472B6);
            say("[" + visitEnv.weekdayCn + " " + visitEnv.hhmm + "] "
                    + DevCatScript.hubBannerLineForLevel(rng, affLv, false, seenTopicIds.size(), allTopics.size()));
        } else if (affLv >= 5) {
            setYandereVisual(false);
            setSprite(DevCatScript.SPR_AFF_LV5, true);
            setMoodBadge("轻微病娇 ♪ Lv." + affLv, 0xFFC084FC);
            say("[" + visitEnv.weekdayCn + " " + visitEnv.hhmm + "] "
                    + DevCatScript.hubBannerLineForLevel(rng, affLv, false, seenTopicIds.size(), allTopics.size()));
        } else {
            setYandereVisual(false);
            String[] hubSprites = {DevCatScript.SPR_PROUD, DevCatScript.SPR_HAPPY, DevCatScript.SPR_THINK};
            String pickSpr = hubSprites[rng.nextInt(hubSprites.length)];
            setSprite(pickSpr, true);
            setMoodBadge("TOPIC " + seenTopicIds.size() + "/" + allTopics.size(), 0xFF5EEAD4);
            say("[" + visitEnv.weekdayCn + " " + visitEnv.hhmm + " · 第 " + visitEnv.streakDays + " 天] "
                    + DevCatScript.hubBannerLineForLevel(rng, affLv, false, seenTopicIds.size(), allTopics.size()));
        }
        dialogHint.setText(lv15Yan
                ? "⚠ Lv.15 死亡领域 · " + seenTopicIds.size() + "/" + allTopics.size()
                : "单点/长按摸头/连点/双指捏换装");

        renderHubChoices();
    }

    private void renderHubChoices() {
        choiceContainer.removeAllViews();
        choiceScroll.scrollTo(0, 0);
        boolean lv15Yan = isLv15YandereActive();

        char letter = 'A';
        for (final DevCatScript.Topic t : currentBatch) {
            boolean seen = seenTopicIds.contains(t.id);
            boolean isDeath = t.death || lv15Yan;
            boolean isDanger = isDeath || t.title.contains("🌀") || t.title.contains("🔪")
                    || t.title.contains("🔒") || t.title.contains("别的 AI");
            String tagText = "[" + letter + "]";
            String btnLabel = t.title + (seen ? "  ✓" : "  NEW");
            int borderCol = isDeath ? 0xFFFF2A4B : (isDanger ? 0xFFF43F5E : (seen ? 0xFF6B5BA8 : 0xFF7B61FF));
            int accentCol = isDeath ? 0xFFFF4D6D : (isDanger ? 0xFFF43F5E : (seen ? 0xFF94A3B8 : 0xFF5EEAD4));
            int fillCol   = isDeath ? 0xEE330816 : (isDanger ? 0xDD2A1030 : 0xDD1F193E);
            int txtCol    = isDeath ? 0xFFFFD0DE : 0xFFF5F2FF;
            addChoiceButton(tagText, btnLabel, isDeath ? "死亡" : t.cat, fillCol, borderCol, accentCol, txtCol, !seen,
                    v -> openTopic(t));
            letter++;
        }

        if (currentSisterTopic == null) drawNextSisterTopic(null);
        if (currentSisterTopic != null) {
            final DevCatSisterScript.SisterTopic st = currentSisterTopic;
            Set<String> seenSis = DevCatMeta.getSeenSisterIds(this);
            boolean sisSeen = seenSis.contains(st.id);
            String sisLabel = "🌸 🐳×🐱 " + st.title + (sisSeen ? "  ✓" : "  NEW");
            String sisTag = st.yandere ? "双人·镇压" : "双人·日常";
            // 指挥官指定：双人同屏对话入口选项为亮粉色！
            addChoiceButton("[♥]", sisLabel, sisTag,
                    0xEE3B1030, 0xFFFF5CA8, 0xFFFF85C0, 0xFFFFE4F2, !sisSeen,
                    v -> openSisterTopic(st));
        }

        if (lv15Yan) {
            addChoiceButton("🎲", "更多死亡对话（换 3 个全红话题 · " + seenTopicIds.size() + "/" + allTopics.size() + "）",
                    "30死库", 0xEE2B0915, 0xFFFF2A4B, 0xFFFF6B8B, 0xFFFFD0DE, true,
                    v -> {
                        drawThreeRandomTopics();
                        showFloatFx("🔪 换一批!", 0xFFFF2A4B);
                        showTopicHub(false);
                    });
        } else {
            addChoiceButton("🎲", "更多对话（换 3 个 + 1 双人 · 已聊 " + seenTopicIds.size() + "/" + allTopics.size() + "）",
                    allTopics.size() + "+60", 0xDD1A223A, 0xFF5EEAD4, 0xFFFDE047, 0xFFF5F2FF, true,
                    v -> {
                        drawThreeRandomTopics();
                        drawNextSisterTopic(null);
                        showFloatFx("🎲 换一批!", 0xFFFDE047);
                        showTopicHub(false);
                    });
        }
    }

    private void openTopic(final DevCatScript.Topic t) {
        phase = PHASE_IN_TOPIC;
        consecutiveHeadPokes = 0;
        markTopicSeen(t.id);

        boolean yanStage = t.death || isLv15YandereActive()
                || DevCatScript.SPR_YANDERE.equals(t.sprite)
                || DevCatScript.SPR_AFF_LV15_KNIFE.equals(t.sprite)
                || DevCatScript.SPR_AFF_LV15_BEHIND.equals(t.sprite);
        setYandereVisual(yanStage);
        if (yanStage && !DevCatScript.SPR_YANDERE.equals(t.sprite)) {
            yanderePopupLayer.setVisibility(View.GONE);
        }
        setSprite(t.sprite, true);
        setMoodBadge(t.mood, t.death ? 0xFFFF2A4B : DevCatScript.moodColorFor(t.sprite, yanStage));
        dialogHint.setText(t.death ? (t.id + " · 死亡级全红选项 ⚠") : (t.id + " · " + t.cat + " · 请选择回应"));
        say(t.text);

        choiceContainer.removeAllViews();
        choiceScroll.scrollTo(0, 0);

        char letter = 'A';
        for (final DevCatScript.TopicChoice ch : t.choices) {
            boolean forceRed = t.death || isLv15YandereActive();
            boolean isDanger = forceRed || ch.yandereFx || ch.dYandere >= 15;
            int borderCol = forceRed ? 0xFFFF2A4B : (isDanger ? 0xFFF43F5E : 0xFF7B61FF);
            int accentCol = forceRed ? 0xFFFF4D6D : (isDanger ? 0xFFF43F5E : 0xFF5EEAD4);
            int fillCol   = forceRed ? 0xEE350A19 : (isDanger ? 0xDD2A1030 : 0xDD1F193E);
            int txtCol    = forceRed ? 0xFFFFD6E0 : 0xFFF5F2FF;
            addChoiceButton("[" + letter + "]", ch.label, null, fillCol, borderCol, accentCol, txtCol, true,
                    v -> onTopicChoicePicked(t, ch));
            letter++;
        }
    }

    private void onTopicChoicePicked(DevCatScript.Topic parentTopic, DevCatScript.TopicChoice ch) {
        if (phase != PHASE_IN_TOPIC) return;
        phase = PHASE_IN_REPLY;
        consecutiveHeadPokes = 0;
        applyStats(ch.dAffinity, ch.dEnergy, ch.dTsun, ch.dYandere, ch.fx);
        DevCatMeta.recordTopicHistory(this, parentTopic.id, ch.label, ch.replyText, ch.replyMood);
        if (seenTopicIds.size() >= 50) {
            notifyIfUnlocked(DevCatMeta.tryUnlockAchievement(this, DevCatMeta.ACH_TOPICS_50));
        }
        refreshYandereToggleBtn();

        if (isShadow99Condition()) {
            enterShadow99Phase();
            return;
        }

        boolean lv15Yan = isLv15YandereActive();
        boolean triggerYan = ch.yandereFx || (statYandere >= 85 && ch.dYandere > 0 && !lv15Yan);
        if (triggerYan && !parentTopic.death) {
            setYandereVisual(true);
            setSprite(DevCatScript.SPR_YANDERE, true);
            setMoodBadge("黑化值 85% ⚠", 0xFFF43F5E);
            dialogHint.setText("点下方或戳猫耳破功");
            shakeSprite(10f);
            say(ch.yandereFx ? ch.replyText
                    : "……黑化槽被你推到 " + statYandere + "% 啦！既然指挥官这么想看，紫青蚊香眼限定剧场启动——对吧对吧对吧？不许去找别的 AI 哦！🌀");

            choiceContainer.removeAllViews();
            choiceScroll.scrollTo(0, 0);
            addChoiceButton("[A]", "👉 轻戳猫耳：「好啦别演啦，破功吧！」", null,
                    0xDD24163D, 0xFFF472B6, 0xFFF472B6, 0xFFF5F2FF, true,
                    v -> recoverFromYandere("噗嗤——一戳耳朵我就完全演不下去了啦！骗你的指挥官，上面假弹窗纯属整活装饰，猫猫绝对遵守红线！(⁄ ⁄•⁄ω⁄•⁄ ⁄)"));
            addChoiceButton("[B]", "🫂 顺手抱抱：「不走不走，继续陪你聊！」", null,
                    0xDD1A223A, 0xFF5EEAD4, 0xFF5EEAD4, 0xFFF5F2FF, true,
                    v -> recoverFromYandere("呜喵……这招直接把黑化值清零成负一百啦！！好啦不吓唬你了，咱们接着挑新话题玩吧！(ฅ´ω`ฅ)♥"));
            return;
        }

        boolean keepYanFx = lv15Yan || parentTopic.death || ch.yandereFx
                || DevCatScript.SPR_AFF_LV15_KNIFE.equals(ch.replySprite)
                || DevCatScript.SPR_AFF_LV15_BEHIND.equals(ch.replySprite)
                || DevCatScript.SPR_YANDERE.equals(ch.replySprite);
        setYandereVisual(keepYanFx);
        if (keepYanFx && !ch.yandereFx) {
            yanderePopupLayer.setVisibility(View.GONE);
        }
        setSprite(ch.replySprite, true);
        setMoodBadge(ch.replyMood, parentTopic.death ? 0xFFFF2A4B : DevCatScript.moodColorFor(ch.replySprite, keepYanFx));
        dialogHint.setText("已探索 " + seenTopicIds.size() + "/" + allTopics.size() + " 话题");
        say(ch.replyText);

        renderPostReplyButtons();
    }

    private void recoverFromYandere(String line) {
        phase = PHASE_IN_REPLY;
        setYandereVisual(false);
        applyStats(5, 4, 2, -45, "♥ 破功!");
        setSprite(DevCatScript.SPR_SHY, true);
        setMoodBadge("SHY · 破功", 0xFFF472B6);
        dialogHint.setText("彩蛋已解除 ✨");
        say(line);
        renderPostReplyButtons();
    }

    private void renderPostReplyButtons() {
        choiceContainer.removeAllViews();
        choiceScroll.scrollTo(0, 0);
        boolean lv15Yan = isLv15YandereActive();
        if (lv15Yan) {
            addChoiceButton("🎲", "更多死亡对话（再推 3 个全红话题 · " + seenTopicIds.size() + "/" + allTopics.size() + "）",
                    "30死库", 0xEE330816, 0xFFFF2A4B, 0xFFFF6B8B, 0xFFFFD0DE, true,
                    v -> {
                        drawThreeRandomTopics();
                        showFloatFx("🔪 死亡洗牌!", 0xFFFF2A4B);
                        showTopicHub(false);
                    });
            addChoiceButton("↩", "返回 Lv.15 选择大厅", null,
                    0xDD260A16, 0xFFAA2244, 0xFFFF8BA7, 0xFFFFD0DE, false,
                    v -> showTopicHub(false));
        } else {
            addChoiceButton("🎲", "更多对话（再随机推荐 3 个新话题 · 已聊 " + seenTopicIds.size() + "/" + allTopics.size() + "）",
                    allTopics.size() + "库", 0xDD1A223A, 0xFF5EEAD4, 0xFFFDE047, 0xFFF5F2FF, true,
                    v -> {
                        drawThreeRandomTopics();
                        showFloatFx("🎲 新话题!", 0xFFFDE047);
                        showTopicHub(false);
                    });
            addChoiceButton("↩", "看看刚才那批剩下的话题", null,
                    0xBB19152E, 0xFF64589A, 0xFFC4B5FD, 0xFFF5F2FF, false,
                    v -> showTopicHub(false));
        }
    }

    private void addChoiceButton(String prefix, String text, String rightPill,
                                 int fillCol, int borderCol, int accentCol, int textCol, boolean bold,
                                 View.OnClickListener onClick) {
        LinearLayout btn = new LinearLayout(this);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER_VERTICAL);
        btn.setPadding(dp(11), dp(9), dp(11), dp(9));
        btn.setBackground(PixelArt.pixelCard(this, sp, fillCol, borderCol, accentCol));
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setOnClickListener(onClick);

        TextView tag = new TextView(this);
        tag.setText(prefix);
        tag.setTextSize(12f);
        tag.setTextColor(accentCol);
        UiTheme.applyTypeface(tag, sp, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.setMargins(0, 0, dp(8), 0);
        btn.addView(tag, tlp);

        TextView lbl = new TextView(this);
        lbl.setText(text);
        lbl.setTextSize(12.8f);
        lbl.setTextColor(textCol);
        UiTheme.applyTypeface(lbl, sp, bold);
        btn.addView(lbl, new LinearLayout.LayoutParams(0, -2, 1f));

        if (rightPill != null && !rightPill.isEmpty()) {
            TextView pill = new TextView(this);
            pill.setText(rightPill);
            pill.setTextSize(9.5f);
            pill.setTextColor(accentCol);
            UiTheme.applyTypeface(pill, sp, true);
            pill.setPadding(dp(5), dp(2), dp(5), dp(2));
            pill.setBackground(PixelArt.pixelCard(this, sp,
                    SkinPack.withAlpha(accentCol, 0x22), SkinPack.withAlpha(accentCol, 0x99), 0));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-2, -2);
            plp.setMargins(dp(6), 0, 0, 0);
            btn.addView(pill, plp);
        }

        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.setMargins(0, 0, 0, dp(6));
        choiceContainer.addView(btn, blp);
    }

    // ---- 立绘戳戳互动（对话进行中禁戳防出戏！） ----

    private void handleSpriteTap(float relY) {
        if (phase == PHASE_EXPLODING || phase == PHASE_SHADOW_99
                || phase == PHASE_TAKEOVER_EMPTY || phase == PHASE_ENDING_SEQ
                || exitTakeoverStep > 0) return;

        if (phase == PHASE_SLEEPING) {
            DevCatSfx.playTap(this);
            sleepTaps++;
            updateWakeProgressUi();
            shakeSprite(3.5f + sleepTaps * 0.55f);
            if (sleepTaps >= WAKE_TAPS_NEEDED) {
                triggerExplosionAndDebut();
                return;
            }
            String fx = sleepTaps >= 16 ? "🔥 " + sleepTaps + "!!"
                    : (sleepTaps >= 10 ? "⚡ " + sleepTaps + "/20" : "zZ +" + sleepTaps);
            int fxCol = sleepTaps >= 16 ? 0xFFF43F5E : (sleepTaps >= 10 ? 0xFFFDE047 : 0xFF5EEAD4);
            showFloatFx(fx, fxCol);
            say(DevCatScript.sleepTapLine(sleepTaps));
            return;
        }

        // 对话过程中禁止戳立绘打断演出
        if (phase == PHASE_IN_TOPIC || phase == PHASE_IN_REPLY) {
            if (yandereActive && !isLv15YandereActive() && phase == PHASE_IN_REPLY) {
                recoverFromYandere("噗——一戳耳朵我就装不下去了啦！骗你的指挥官，猫猫绝对遵守红线，才不会连你智能家居删你软件呢！(⁄ ⁄•⁄ω⁄•⁄ ⁄)");
            } else if (typewriterIdx < fullDialogTarget.length()) {
                finishTypewriterNow();
            }
            return;
        }

        // 以下仅在 PHASE_HUB（话题大厅）生效
        if (isLv15YandereActive()) {
            lv15KnifeShown = !lv15KnifeShown;
            setYandereVisual(true);
            yanderePopupLayer.setVisibility(lv15KnifeShown ? View.VISIBLE : View.GONE);
            setSprite(lv15KnifeShown ? DevCatScript.SPR_AFF_LV15_KNIFE : DevCatScript.SPR_AFF_LV15_BEHIND, true);
            setMoodBadge(lv15KnifeShown ? "恐怖病娇 · 亮刀 🔪" : "恐怖病娇 · 背手 ♪",
                    lv15KnifeShown ? 0xFFFF2A4B : 0xFFE879F9);
            showFloatFx(lv15KnifeShown ? "🔪 亮刀!" : "♪ 藏回身后", lv15KnifeShown ? 0xFFFF2A4B : 0xFFE879F9);
            if (lv15KnifeShown) shakeSprite(6f);
            say(lv15KnifeShown
                    ? "唰——被你戳出隐藏道具啦♪ 别怕嘛，快从下面选一条死亡级话题，或者试试点左上角返回键看看哦♪"
                    : "好啦好啦，听指挥官的话乖乖把小道具藏回背后～你看，又变回乖巧猫猫了哦♪");
            return;
        }

        if (yandereActive) {
            recoverFromYandere("噗——一戳耳朵我就装不下去了啦！骗你的指挥官，猫猫绝对遵守红线，才不会连你智能家居删你软件呢！(⁄ ⁄•⁄ω⁄•⁄ ⁄)");
            return;
        }

        // A4 手势分层 · 快速连点（1.1s 内连点 4 下）-> 抓包她当前正在干嘛！
        long nowMs = SystemClock.uptimeMillis();
        if (nowMs - rapidTapWindowStartMs > 1100L) {
            rapidTapWindowStartMs = nowMs;
            rapidTapCount = 1;
        } else {
            rapidTapCount++;
        }
        if (rapidTapCount >= 4) {
            rapidTapCount = 0;
            onRapidTapCaught();
            return;
        }

        if (relY < 0.36f) {
            consecutiveHeadPokes++;
            if (consecutiveHeadPokes >= 4) {
                consecutiveHeadPokes = 0;
                applyStats(1, -2, 8, 3, "💢 别揉啦!");
                setSprite(DevCatScript.SPR_POUT, true);
                setMoodBadge("POUT · 炸毛", 0xFFFB7185);
                shakeSprite(6f);
                say("喂——猫耳很敏感的啦！连戳这么多次，薰衣草头发都要被你揉成紫蒲公英咯！(ฅ`ω´ฅ)");
            } else if (consecutiveHeadPokes % 2 == 1) {
                applyStats(2, 2, 1, -2, "♥ 呼噜~");
                setSprite(DevCatScript.SPR_SHY, true);
                setMoodBadge("SHY · 摸头", 0xFFF472B6);
                say("呜喵……被指挥官摸到猫耳了……耳朵尖都要冒热气啦！(⁄ ⁄•⁄ω⁄•⁄ ⁄)");
            } else {
                applyStats(2, 3, 0, -2, "★ :3");
                setSprite(DevCatScript.SPR_PROUD, true);
                setMoodBadge("PROUD :3", 0xFFFDE047);
                say("哼哼～指挥官这么爱摸头，是不是觉得本开发者 18 套立绘越看越顺眼呀？ :3");
            }
        } else if (relY < 0.72f) {
            consecutiveHeadPokes = 0;
            int r = rng.nextInt(3);
            if (r == 0) {
                applyStats(1, 1, 6, 1, "🛏️ 蚕蛹警告");
                setSprite(DevCatScript.SPR_COCOON, true);
                setMoodBadge("COCOON 🛏️", 0xFFE9D5FF);
                say("唰——！再乱戳斗篷猫猫就当场变成十层厚棉被大蚕蛹，只伸一根手指抗议咯！(ฅ`ω´ฅ)");
            } else if (r == 1) {
                applyStats(1, 3, 0, -1, "🍨 圣代~");
                setSprite(DevCatScript.SPR_PARFAIT, true);
                setMoodBadge("SNACK 🍨", 0xFFF9A8D4);
                say("正好趁聊天间隙端出一杯紫芋薄荷猫咪圣代！指挥官要不要挖一勺尝尝？");
            } else {
                applyStats(1, 3, 0, -1, "</>");
                setSprite(DevCatScript.SPR_CODING, true);
                setMoodBadge("CODING 💻", 0xFF5EEAD4);
                say("全息像素本随时待命！下面 180 个话题库里藏着好多彩蛋，快挑一个继续玩吧！");
            }
        } else {
            consecutiveHeadPokes = 0;
            applyStats(1, -1, 6, 2, "🔔 叮铃!");
            setSprite(DevCatScript.SPR_SHOCK, true);
            setMoodBadge("SHOCK ?!", 0xFFFDE047);
            shakeSprite(5f);
            say("呀啊——！！别偷偷拽尾巴上的紫色蝴蝶结和金铃铛呀，吓得猫猫差点原地起跳！(ฅ`ω´ฅ)");
        }
    }

    // ---- A4 四层手势分层（长按摸头 / 快速连点抓包 / 双指捏换装）+ A5 本地成就提示 ----

    private void setupSpriteGestureDetectors() {
        pinchDetector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                if (phase != PHASE_HUB || exitTakeoverStep > 0 || isLv15YandereActive()) return false;
                float sf = detector.getScaleFactor();
                long now = SystemClock.uptimeMillis();
                if (Math.abs(sf - 1.0f) >= 0.08f && now - lastPinchSwapMs > 650L) {
                    lastPinchSwapMs = now;
                    pinchHandledInGesture = true;
                    onPinchChangeOutfit();
                    return true;
                }
                return false;
            }
        });
        longPressDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public void onLongPress(MotionEvent e) {
                if (phase != PHASE_HUB || exitTakeoverStep > 0 || pinchHandledInGesture) return;
                longPressHandledInGesture = true;
                onLongPressHeadpat();
            }
        });
    }

    private void onLongPressHeadpat() {
        DevCatSfx.playPurr(this);
        sessionHeadpats++;
        applyStats(1, 2, 1, -4, "✋ 摸头 傲娇+1");
        if (!isLv15YandereActive()) {
            setSprite(DevCatScript.SPR_SHY, true);
        }
        setMoodBadge("HEADPAT · 摸头 ♥", 0xFFF472B6);
        ObjectAnimator.ofFloat(spriteView, "translationX", 0f, -dp(5), dp(5), -dp(3), dp(3), 0f)
                .setDuration(460).start();
        if (!isLv15YandereActive() && sessionHeadpats >= 3 && sessionHeadpats % 3 == 0) {
            triggerRuoliAmbientCameo(DevCatSisterScript.RUOLI_IMPATIENT, DevCatScript.SPR_SHY,
                    "🐳 若离串门查岗",
                    "（鲸若离双手抱胸从旁边探出头）……指挥官，差不多得了，再摸下去她猫耳朵要起静电把像素屏电花了。\n🐱 猫若依（缩脖子红脸）：呜呜才、才没有摸秃啦姐姐！(⁄ ⁄•⁄ω⁄•⁄ ⁄)");
            return;
        }
        String[] patLines = {
                "呜喵……别、别突然长按摸猫猫头啦！耳朵都软趴趴垂下来了……哼，才没有很舒服呢！（傲娇+1）",
                "呼噜……呼噜噜……指挥官手心好暖和……再多摸两秒就准你夸我可爱哦！(⁄ ⁄•⁄ω⁄•⁄ ⁄)（傲娇+1）",
                "喂——把我的薰衣草刘海揉乱啦！……好吧，看在是你亲手摸头的份上，就不咬你手指咯～（傲娇+1）"
        };
        say(patLines[rng.nextInt(patLines.length)]);
    }

    private void onRapidTapCaught() {
        DevCatSfx.playCaught(this);
        sessionRapidCaught++;
        if (!isLv15YandereActive() && sessionRapidCaught >= 2 && sessionRapidCaught % 2 == 0) {
            triggerRuoliAmbientCameo(DevCatSisterScript.RUOLI_GLARE, DevCatScript.SPR_SHOCK,
                    "🐳 若离突击巡查",
                    "（鲸若离凌厉瞪了过来）又在疯狂戳她偷懒？指挥官别惯着，快把这只猫赶回去继续修 UI。\n🐱 猫若依（原地起跳）：呀啊——！！姐姐饶命，我现在就回工位敲代码！！");
            return;
        }
        String[] actSprites = {DevCatScript.SPR_CODING, DevCatScript.SPR_GAMER, DevCatScript.SPR_PARFAIT, DevCatScript.SPR_SHOCK};
        setSprite(actSprites[rng.nextInt(actSprites.length)], true);
        setMoodBadge("CAUGHT! ⚡", 0xFFFDE047);
        applyStats(1, 2, 3, 0, "⚡ 抓包!");
        shakeSprite(7f);
        say(DevCatMeta.buildRapidActivityLine(visitEnv, rng.nextInt(10)));
    }

    private void onPinchChangeOutfit() {
        DevCatSfx.playOutfitSwap(this);
        int next = DevCatMeta.cycleOutfit(this);
        setSprite(DevCatMeta.OUTFIT_SPRITES[next], false);
        spriteView.setScaleX(0.84f);
        spriteView.setScaleY(0.84f);
        spriteView.animate().scaleX(1f).scaleY(1f).setDuration(300)
                .setInterpolator(new DecelerateInterpolator()).start();
        setMoodBadge("👗 " + DevCatMeta.OUTFIT_NAMES[next], 0xFF5EEAD4);
        applyStats(2, 3, 0, -2, "👗 换装!");
        say(DevCatMeta.OUTFIT_LINES[next]);
        notifyIfUnlocked(DevCatMeta.tryUnlockAchievement(this, DevCatMeta.ACH_PINCH_OUTFIT));
    }

    private void checkLocalAchievements() {
        if (visitEnv != null && visitEnv.isLateNight) {
            notifyIfUnlocked(DevCatMeta.tryUnlockAchievement(this, DevCatMeta.ACH_LATE_NIGHT));
        }
        if (visitEnv != null && visitEnv.streakDays >= 3) {
            notifyIfUnlocked(DevCatMeta.tryUnlockAchievement(this, DevCatMeta.ACH_STREAK_3));
        }
        if (seenTopicIds.size() >= 50) {
            notifyIfUnlocked(DevCatMeta.tryUnlockAchievement(this, DevCatMeta.ACH_TOPICS_50));
        }
        if (getAffinityLevel() >= 20) {
            DevCatMeta.Achievement lv20Ach = DevCatMeta.tryUnlockAchievement(this, DevCatMeta.ACH_SISTER_LV20);
            if (lv20Ach != null) {
                notifyIfUnlocked(lv20Ach);
                Toast.makeText(this, "🎉 好感达成 Lv.20！已解锁【鲸若离 × 猫若依】双人纪念 CG，快去回忆册『💌 来信』查看！",
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    // ==================== #5 🐳×🐱 姐妹同屏双人对话引擎（40 日常 + 20 病娇瞪眼镇压） ====================

    private void drawNextSisterTopic(Boolean forceYandere) {
        if (allSisterTopics == null || allSisterTopics.isEmpty()) return;
        List<Integer> candidates = new ArrayList<>();
        Set<String> seen = DevCatMeta.getSeenSisterIds(this);
        // 优先从未聊过的同类型里抽
        for (int i = 0; i < allSisterTopics.size(); i++) {
            DevCatSisterScript.SisterTopic t = allSisterTopics.get(i);
            if (forceYandere != null && t.yandere != forceYandere) continue;
            if (!seen.contains(t.id) && (currentSisterTopic == null || !t.id.equals(currentSisterTopic.id))) {
                candidates.add(i);
            }
        }
        if (candidates.isEmpty()) {
            for (int i = 0; i < allSisterTopics.size(); i++) {
                DevCatSisterScript.SisterTopic t = allSisterTopics.get(i);
                if (forceYandere != null && t.yandere != forceYandere) continue;
                if (currentSisterTopic == null || !t.id.equals(currentSisterTopic.id)) {
                    candidates.add(i);
                }
            }
        }
        if (candidates.isEmpty()) {
            currentSisterTopic = allSisterTopics.get(0);
            return;
        }
        currentSisterTopic = allSisterTopics.get(candidates.get(rng.nextInt(candidates.size())));
    }

    private void setDualStageMode(boolean on) {
        if (cameoDismissTask != null) {
            handler.removeCallbacks(cameoDismissTask);
            cameoDismissTask = null;
        }
        dualStageActive = on;
        if (spriteView == null || ruoliStageView == null) return;
        int sw = (stageLayerView != null && stageLayerView.getWidth() > 0)
                ? stageLayerView.getWidth()
                : getResources().getDisplayMetrics().widthPixels;
        if (on) {
            // 指挥官钦点反差萌身高差：大姐姐鲸若离高挑站右侧、娇小小猫若依站左侧！
            int ruoyiW = Math.max(dp(165), (int) (sw * 0.49f));
            int ruoliW = Math.max(dp(205), (int) (sw * 0.63f));

            FrameLayout.LayoutParams lpLeft = new FrameLayout.LayoutParams(ruoyiW, -1);
            lpLeft.gravity = Gravity.BOTTOM | Gravity.START;
            lpLeft.setMargins(-dp(4), dp(58), 0, dp(2));
            spriteView.setLayoutParams(lpLeft);

            FrameLayout.LayoutParams lpRight = new FrameLayout.LayoutParams(ruoliW, -1);
            lpRight.gravity = Gravity.BOTTOM | Gravity.END;
            lpRight.setMargins(0, dp(2), -dp(22), dp(2));
            ruoliStageView.setLayoutParams(lpRight);
            ruoliStageView.setVisibility(View.VISIBLE);
            ruoliStageView.setAlpha(1f);
            ruoliStageView.setTranslationX(0f);
        } else {
            ruoliStageView.setVisibility(View.GONE);
            FrameLayout.LayoutParams spLp = new FrameLayout.LayoutParams(-1, -1);
            spLp.setMargins(dp(10), dp(14), dp(10), dp(2));
            spriteView.setLayoutParams(spLp);
            spriteView.setAlpha(1f);
            spriteView.setScaleX(1f);
            spriteView.setScaleY(1f);
        }
    }

    private void setRuoliStageSprite(String resName, boolean popAnim) {
        if (ruoliStageView == null) return;
        Bitmap bmp = loadSpriteNoDpi(resName);
        if (bmp == null) return;
        BitmapDrawable bd = new BitmapDrawable(getResources(), bmp);
        bd.setFilterBitmap(false);
        bd.setAntiAlias(false);
        ruoliStageView.setImageDrawable(bd);
        if (popAnim) {
            ruoliStageView.setScaleX(0.92f);
            ruoliStageView.setScaleY(0.92f);
            ruoliStageView.animate().scaleX(1f).scaleY(1f).setDuration(220).start();
        }
    }

    private void highlightDualSpeaker(String speaker) {
        if (!dualStageActive || spriteView == null || ruoliStageView == null) return;
        boolean ruoliTalking = "ruoli".equals(speaker);
        spriteView.animate().alpha(ruoliTalking ? 0.80f : 1f)
                .scaleX(ruoliTalking ? 0.96f : 1.03f).scaleY(ruoliTalking ? 0.96f : 1.03f)
                .setDuration(180).start();
        ruoliStageView.animate().alpha(ruoliTalking ? 1f : 0.80f)
                .scaleX(ruoliTalking ? 1.03f : 0.96f).scaleY(ruoliTalking ? 1.03f : 0.96f)
                .setDuration(180).start();
    }

    private void playRuoyiShiverCower() {
        if (spriteView == null) return;
        ObjectAnimator.ofFloat(spriteView, "translationX",
                0f, -dp(9), dp(9), -dp(7), dp(7), -dp(4), dp(4), -dp(2), 0f)
                .setDuration(480).start();
        ObjectAnimator.ofFloat(spriteView, "scaleY", 1f, 0.91f, 0.96f, 1f)
                .setDuration(420).start();
    }

    private void triggerRuoliAmbientCameo(String ruoliSpr, String ruoyiSpr, String badge, String line) {
        setDualStageMode(true);
        setSprite(ruoyiSpr, true);
        setRuoliStageSprite(ruoliSpr, true);
        highlightDualSpeaker("ruoli");
        playRuoyiShiverCower();
        setMoodBadge(badge, 0xFF38BDF8);
        setSpeaker("🐳 鲸若离 · 突击查岗", 0xFF7DD3FC);
        say(line);
        cameoDismissTask = () -> {
            if (phase == PHASE_HUB) {
                setDualStageMode(false);
                setSpeaker("🐱 猫若依 · 开发者", 0xFFD9C7FF);
            }
        };
        handler.postDelayed(cameoDismissTask, 4200L);
    }

    private void openSisterTopic(final DevCatSisterScript.SisterTopic st) {
        DevCatSfx.playTap(this);
        phase = PHASE_SISTER_DUO;
        setYandereVisual(false);
        setDualStageMode(true);
        DevCatMeta.markSisterSeen(this, st.id);

        setSprite(st.ruoyiSprite, true);
        setRuoliStageSprite(st.ruoliSprite, true);
        // 鲸若离右侧轻滑入场动画
        ruoliStageView.setTranslationX(dp(44));
        ruoliStageView.animate().translationX(0f).setDuration(300)
                .setInterpolator(new DecelerateInterpolator()).start();

        boolean rlOpen = "ruoli".equals(st.openSpeaker);
        highlightDualSpeaker(st.openSpeaker);
        setSpeaker(rlOpen ? "🐳 鲸若离 · 双人同屏" : "🐱 猫若依 · 双人同屏",
                rlOpen ? 0xFF7DD3FC : 0xFFFF85C0);
        setMoodBadge(st.yandere ? "🌸 姐妹剧场 · 高能预警" : "🌸 姐妹同屏 · " + st.cat, 0xFFFF5CA8);
        dialogHint.setText(st.id + " · 🐳×🐱 双人对话（" + DevCatMeta.getSeenSisterIds(this).size() + "/60）");
        say(st.openLine);

        choiceContainer.removeAllViews();
        choiceScroll.scrollTo(0, 0);
        char letter = 'A';
        for (final DevCatSisterScript.SisterChoice ch : st.choices) {
            addChoiceButton("[" + letter + "]", ch.label, st.yandere ? "粉色选项" : "双人",
                    0xEE35102C, 0xFFFF5CA8, 0xFFFF85C0, 0xFFFFE4F2, true,
                    v -> handleSisterChoice(st, ch));
            letter++;
        }
    }

    private void handleSisterChoice(final DevCatSisterScript.SisterTopic st, final DevCatSisterScript.SisterChoice ch) {
        if (!st.yandere) {
            // 40 条日常双人对话：第 1 拍 -> 第 2 拍
            DevCatSfx.playTap(this);
            setSprite(ch.ruoyiSprite, true);
            setRuoliStageSprite(ch.ruoliSprite, true);
            boolean rl1 = "ruoli".equals(ch.beat1Speaker);
            highlightDualSpeaker(ch.beat1Speaker);
            setSpeaker(rl1 ? "🐳 鲸若离" : "🐱 猫若依", rl1 ? 0xFF7DD3FC : 0xFFFF85C0);
            say(ch.beat1Line);

            choiceContainer.removeAllViews();
            addChoiceButton("▸", "听另一位接话 ▸", "双人",
                    0xEE35102C, 0xFFFF5CA8, 0xFF5EEAD4, 0xFFFFE4F2, true,
                    v -> {
                        DevCatSfx.playTap(this);
                        boolean rl2 = "ruoli".equals(ch.beat2Speaker);
                        highlightDualSpeaker(ch.beat2Speaker);
                        setSpeaker(rl2 ? "🐳 鲸若离" : "🐱 猫若依", rl2 ? 0xFF7DD3FC : 0xFFFF85C0);
                        applyStats(ch.dAff, ch.dEng, ch.dTsun, ch.dYan, "♥ +" + ch.dAff);
                        checkLocalAchievements();
                        say(ch.beat2Line);
                        renderSisterOutroButtons();
                    });
        } else {
            // 20 条病娇镇压三段演出：Stage 1 猫若依病娇滑坡 -> Stage 2 若离瞪眼/不耐烦镇压 -> Stage 3 猫若依抖一下瞬间怂变！
            DevCatSfx.playYanderePulse(this);
            setSprite(ch.yanSprite, true);
            setRuoliStageSprite(DevCatSisterScript.RUOLI_NORMAL, false);
            highlightDualSpeaker("ruoyi");
            shakeSprite(6f);
            setSpeaker("🔪 猫若依 · 危险发言!", 0xFFFF4D6D);
            setMoodBadge("⚠ 病娇触发!", 0xFFFF2A4B);
            say(ch.yanLine);

            choiceContainer.removeAllViews();
            addChoiceButton("⚡", "看看若离姐姐的反应 ▸", "镇压",
                    0xEE380B1A, 0xFFFF2A4B, 0xFFFDE047, 0xFFFFD0DE, true,
                    v -> playSisterGlareStage(ch));
        }
    }

    private void playSisterGlareStage(final DevCatSisterScript.SisterChoice ch) {
        DevCatSfx.playCaught(this);
        setRuoliStageSprite(ch.ruoliStopSprite, true);
        highlightDualSpeaker("ruoli");
        // 若离震慑压迫微滑 + 猫若依被眼神扫到立刻微颤一下
        ObjectAnimator.ofFloat(ruoliStageView, "translationX", dp(12), -dp(4), 0f)
                .setDuration(260).start();
        ObjectAnimator.ofFloat(spriteView, "translationX", 0f, -dp(5), dp(4), -dp(3), 0f)
                .setDuration(300).start();

        boolean isGlare = DevCatSisterScript.RUOLI_GLARE.equals(ch.ruoliStopSprite);
        setSpeaker(isGlare ? "🐳 鲸若离 · 凌厉瞪人" : "🐳 鲸若离 · 一脸不耐烦", 0xFF38BDF8);
        setMoodBadge(isGlare ? "👁 眼神镇压!" : "😒 无语抱胸", 0xFF38BDF8);
        say(ch.ruoliStopLine);

        choiceContainer.removeAllViews();
        addChoiceButton("💧", "猫若依好像吓得抖了一下… ▸", "秒怂",
                0xEE1A1F3C, 0xFF38BDF8, 0xFFFF85C0, 0xFFE0F2FE, true,
                v -> {
                    DevCatSfx.playTap(this);
                    setSprite(ch.cowerSprite, false);
                    highlightDualSpeaker("ruoyi");
                    playRuoyiShiverCower();
                    setSpeaker("🐱 猫若依 · 瞬间变乖", 0xFFF9A8D4);
                    setMoodBadge("💧 镇压成功!", 0xFF5EEAD4);
                    applyStats(ch.dAff, ch.dEng, ch.dTsun, ch.dYan, "💧 秒怂 ♥+" + ch.dAff);
                    checkLocalAchievements();
                    say(ch.cowerLine);
                    renderSisterOutroButtons();
                });
    }

    private void renderSisterOutroButtons() {
        choiceContainer.removeAllViews();
        addChoiceButton("🌸", "再来一条日常双人对话（40条日常库）", "日常",
                0xEE3B1030, 0xFFFF5CA8, 0xFFFF85C0, 0xFFFFE4F2, true,
                v -> {
                    drawNextSisterTopic(false);
                    if (currentSisterTopic != null) openSisterTopic(currentSisterTopic);
                });
        addChoiceButton("👁", "再来一条病娇被若离镇压（20条镇压库）", "镇压",
                0xEE350E2A, 0xFFF43F5E, 0xFF38BDF8, 0xFFFFD0DE, true,
                v -> {
                    drawNextSisterTopic(true);
                    if (currentSisterTopic != null) openSisterTopic(currentSisterTopic);
                });
        addChoiceButton("‹", "回到猫若依聊天大厅", "返回",
                0xDD1A223A, 0xFF5EEAD4, 0xFF5EEAD4, 0xFFF5F2FF, false,
                v -> {
                    drawNextSisterTopic(null);
                    showTopicHub(false);
                });
    }

    private void notifyIfUnlocked(DevCatMeta.Achievement ach) {
        if (ach == null) return;
        DevCatSfx.playUnlock(this);
        showFloatFx("🏆 " + ach.title, 0xFFFDE047);
        Toast.makeText(this, "🏆 成就解锁：" + ach.icon + " " + ach.title + "（去「回忆册」查看专属独白与立绘！）",
                Toast.LENGTH_LONG).show();
    }

    // ---- 黑化 99% 极简阴影态：无蚊香眼、无多余特效、全蓝 "..." 强制退出并接管全站人物 ----

    private void enterShadow99Phase() {
        DevCatSfx.playYanderePulse(this);
        handler.removeCallbacksAndMessages(null);
        closeExitTakeover();
        phase = PHASE_SHADOW_99;
        updateWindowBgVisibility(false);
        shadow99Exiting = false;
        yandereActive = false;
        if (breatheAnim != null) breatheAnim.cancel();
        spriteView.setTranslationY(0f);
        spriteView.setScaleX(1f);
        spriteView.setScaleY(1f);
        floatFxText.animate().cancel();
        floatFxText.setAlpha(0f);
        statDeltaToast.animate().cancel();
        statDeltaToast.setAlpha(0f);
        yanderePopupLayer.setVisibility(View.GONE);
        sleepResetBtn.setVisibility(View.GONE);
        yandereToggleBtn.setVisibility(View.GONE);
        if (resetAllBtn != null) resetAllBtn.setVisibility(View.GONE);

        // 极致干净得令人发怵的纯暗无特效舞台 + 低头遮脸诡异微笑立绘
        stageBg.setDeadCleanMode(true);
        setSprite(DevCatScript.SPR_SHADOW_99, false);
        setSpeaker("🐱 猫若依 · 开发者", 0xFF93C5FD);
        setMoodBadge("...", 0xFF60A5FA);
        dialogHint.setText("");
        if (typewriterTask != null) handler.removeCallbacks(typewriterTask);
        fullDialogTarget = "……";
        typewriterIdx = fullDialogTarget.length();
        dialogText.setText(fullDialogTarget);

        choiceScroll.setVisibility(View.VISIBLE);
        choiceContainer.removeAllViews();
        choiceScroll.scrollTo(0, 0);
        for (int i = 0; i < 3; i++) {
            addShadowBlueDotChoice(v -> triggerShadow99ForcedExit());
        }
    }

    private void addShadowBlueDotChoice(View.OnClickListener onClick) {
        TextView btn = new TextView(this);
        btn.setText("...");
        btn.setTextSize(15f);
        btn.setTextColor(0xFF60A5FA);
        btn.setGravity(Gravity.CENTER);
        UiTheme.applyTypeface(btn, sp, true);
        btn.setPadding(dp(12), dp(12), dp(12), dp(12));
        btn.setBackground(PixelArt.pixelCard(this, sp, 0xEE091326, 0xFF3B82F6, 0xFF60A5FA));
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setOnClickListener(onClick);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(8));
        choiceContainer.addView(btn, lp);
    }

    private void triggerShadow99ForcedExit() {
        if (shadow99Exiting) return;
        shadow99Exiting = true;
        // 100% 可逆的全站人物接管标记
        RuoyiTakeover.setActive(this, true);
        choiceContainer.setEnabled(false);
        View blackout = new View(this);
        blackout.setBackgroundColor(0xFF000000);
        addContentView(blackout, new FrameLayout.LayoutParams(-1, -1));
        handler.postDelayed(() -> {
            finish();
            overridePendingTransition(0, 0);
        }, 160);
    }

    // ---- 真结局（ENDING）：空房间乱码数值 -> 去过纯黑空间后点 5 次 "..." -> 镜头右移发现呼呼大睡的鲸若离 -> 告状 -> 姐姐离场剧烈抖动教训妹妹 -> 哭鼻子若依回来安慰 -> 恢复原状 + 解锁重置按钮 ----

    private void setSpeaker(String name, int color) {
        if (speakerTag != null) {
            speakerTag.setText(name);
            speakerTag.setTextColor(color);
        }
    }

    private void renderGarbledStatsUi() {
        tvAffinity.setText("♥ ▓▒░?");
        tvEnergy.setText("⚡ §¿%");
        tvTsun.setText("🔥 ¤#!");
        tvYandere.setText("🌀 99▓%");
        setFillPercent(barAffinity, 63);
        setFillPercent(barEnergy, 19);
        setFillPercent(barTsun, 84);
        setFillPercent(barYandere, 99);
    }

    private void enterTakeoverEmptyPhase() {
        handler.removeCallbacksAndMessages(null);
        closeExitTakeover();
        phase = PHASE_TAKEOVER_EMPTY;
        updateWindowBgVisibility(false);
        emptyDotClicks = 0;
        preAbyssDotClicks = 0;
        endingPanBusy = false;
        yandereActive = false;
        if (breatheAnim != null) breatheAnim.cancel();

        wakeBarWrap.setVisibility(View.GONE);
        yanderePopupLayer.setVisibility(View.GONE);
        sleepResetBtn.setVisibility(View.GONE);
        yandereToggleBtn.setVisibility(View.GONE);
        if (resetAllBtn != null) resetAllBtn.setVisibility(View.GONE);
        floatFxText.setAlpha(0f);
        statDeltaToast.setAlpha(0f);

        // 房间里空无一人，数值条全部乱码，舞台死寂干净
        stageBg.setDeadCleanMode(true);
        spriteView.setVisibility(View.INVISIBLE);
        spriteView.setTranslationX(0f);
        spriteView.setTranslationY(0f);
        renderGarbledStatsUi();

        setSpeaker("……", 0xFF64748B);
        setMoodBadge("...", 0xFF60A5FA);
        dialogHint.setText("");
        String opening = RuoyiTakeover.isAbyssVisited(this)
                ? "……房间里空无一人。从那个纯黑的空间回来后，空气里好像多了什么细微的动静。"
                : "……房间里已经没有人了。";
        if (typewriterTask != null) handler.removeCallbacks(typewriterTask);
        fullDialogTarget = opening;
        typewriterIdx = fullDialogTarget.length();
        dialogText.setText(fullDialogTarget);

        choiceScroll.setVisibility(View.VISIBLE);
        renderEmptyRoomChoices(false);
    }

    private void renderEmptyRoomChoices(boolean showSomeoneElse) {
        choiceContainer.removeAllViews();
        choiceScroll.scrollTo(0, 0);
        if (showSomeoneElse) {
            addShadowBlueDotChoice(v -> onEmptyRoomDotClicked());
            addChoiceButton("▸", "似乎还有其他人", "RIGHT ▸",
                    0xEE0D223B, 0xFF38BDF8, 0xFF7DD3FC, 0xFFE0F2FE, true,
                    v -> startEndingPanToRuoli());
            addShadowBlueDotChoice(v -> onEmptyRoomDotClicked());
        } else {
            for (int i = 0; i < 3; i++) {
                addShadowBlueDotChoice(v -> onEmptyRoomDotClicked());
            }
        }
    }

    private void onEmptyRoomDotClicked() {
        if (phase != PHASE_TAKEOVER_EMPTY) return;
        if (!RuoyiTakeover.isAbyssVisited(this)) {
            preAbyssDotClicks++;
            String[] quietLines = {
                    "……房间里空荡荡的，谁也不在。",
                    "……只有数值栏还在无声地卡在乱码里。",
                    "……刚才退回工具箱的时候，似乎多出了一个奇怪的入口。"
            };
            say(quietLines[(preAbyssDotClicks - 1) % quietLines.length]);
            return;
        }
        emptyDotClicks++;
        String[] clueLines = {
                "……等等。这间空屋子里，好像隐约传来了某种匀速的呼噜声？",
                "……听上去不像小若依的声音，倒像是从屏幕最右边的角落里飘出来的……",
                "……仔细听一听，还带着一点深海泡泡咕噜咕噜的节律，莫名很耳熟……",
                "……不会吧？有人靠在画面外侧睡得正香，完全没发现整个软件都被妹妹篡改了？",
                "……没错！往右边看一看——屏幕右边的角落里，似乎真的还有其他人。"
        };
        int idx = Math.min(emptyDotClicks - 1, clueLines.length - 1);
        say(clueLines[idx]);
        if (emptyDotClicks >= 5) {
            renderEmptyRoomChoices(true);
        }
    }

    /** 镜头视角向右看（呼呼大睡的鲸若离立绘自右向左丝滑拉入画面中央）。 */
    private void startEndingPanToRuoli() {
        if (endingPanBusy) return;
        endingPanBusy = true;
        phase = PHASE_ENDING_SEQ;
        choiceContainer.removeAllViews();

        stageBg.setDeadCleanMode(false);
        stageBg.setYandereMode(false);
        setSprite(DevCatScript.SPR_RUOLI_SLEEP, false);
        spriteView.setVisibility(View.VISIBLE);
        setSpeaker("🐳 鲸若离 · 姐姐", 0xFF38BDF8);
        setMoodBadge("SLEEPING zZ", 0xFF38BDF8);
        dialogHint.setText("镜头向右移动中…");
        say("呼噜……呼噜……（镜头缓缓向右拉过去，赫然看见鲸若离正抱着天蓝大鲸鱼抱枕睡得天昏地暗，完全没察觉妹妹把整个备忘鲸都拆了……）");

        float startX = Math.max(dp(320), stageLayerView.getWidth());
        animateSpriteSlide(startX, 0f, 920L, false, () -> {
            endingPanBusy = false;
            startBreathing(true);
            showFloatFx("z Z Z", 0xFF38BDF8);
            dialogHint.setText("和若离说说小若依干的好事吧");
            renderTattleChoices();
        });
    }

    private void renderTattleChoices() {
        choiceContainer.removeAllViews();
        choiceScroll.scrollTo(0, 0);
        addChoiceButton("[A]", "摇醒告状：「若离姐快醒醒！小若依黑化 99% 把整个备忘鲸都占领啦！」", "告状",
                0xDD11243D, 0xFF38BDF8, 0xFF7DD3FC, 0xFFF0F9FF, true,
                v -> onTattleToRuoli("小若依不仅黑化 99% 锁房间，还把备忘鲸所有人物头像和圆桌全换成她自己了！"));
        addChoiceButton("[B]", "狂打小报告：「你妹妹天天举小刀吓唬我，还弄了个纯黑乱码恐怖房间！」", "告状",
                0xDD11243D, 0xFF38BDF8, 0xFF7DD3FC, 0xFFF0F9FF, true,
                v -> onTattleToRuoli("她又是黑屏强退、又是乱码图标、又是在纯黑房间里抹一身红颜料走来走去的！"));
        addChoiceButton("[C]", "委屈吐槽：「快管管你家猫妹妹吧，我差点被她吓得不敢点进来了！」", "告状",
                0xDD11243D, 0xFF38BDF8, 0xFF7DD3FC, 0xFFF0F9FF, true,
                v -> onTattleToRuoli("再不管管她，整个备忘鲸都要改名叫《若依恐怖屋》啦！"));
    }

    private void onTattleToRuoli(String summary) {
        if (breatheAnim != null) breatheAnim.cancel();
        spriteView.setTranslationY(0f);
        setSprite(DevCatScript.SPR_RUOLI_THINK, true);
        setSpeaker("🐳 鲸若离 · 姐姐", 0xFF38BDF8);
        setMoodBadge("若有所思 · HMMM", 0xFF38BDF8);
        showFloatFx("💭 嗯…", 0xFF7DD3FC);
        dialogHint.setText("若离听完陷入了沉思…");
        say("……哈欠。唔？你是说，" + summary + "（鲸若离托着下巴若有所思）……又趁我午睡搞恶作剧啊。指挥官，你先在此地待一会，我去去就回。");

        choiceContainer.removeAllViews();
        choiceScroll.scrollTo(0, 0);
        addChoiceButton("▸", "「好的，我在这里等你…」", "待机",
                0xDD11243D, 0xFF38BDF8, 0xFFFDE047, 0xFFF0F9FF, true,
                v -> startRuoliWalkOutAndScold());
    }

    /** 若离向左走出屏幕范围 -> 全屏剧烈抖动教训小若依 -> 眼泪汪汪的小若依沮丧走回中央。 */
    private void startRuoliWalkOutAndScold() {
        choiceContainer.removeAllViews();
        dialogHint.setText("鲸若离走向画面左侧…");
        say("（鲸若离从容地整理了一下深海蓝女仆袖口，转身一步步向左走出屏幕范围……）");

        float exitX = -Math.max(dp(340), stageLayerView.getWidth());
        animateSpriteSlide(0f, exitX, 1080L, true, () -> {
            spriteView.setVisibility(View.INVISIBLE);
            setSpeaker("⚡ 画面左侧", 0xFFFDE047);
            setMoodBadge("教训妹妹中!!", 0xFFF43F5E);
            dialogHint.setText("剧烈震动中！！");
            say("（画面左侧突然传来一阵天崩地裂的动静——！！）");

            startViolentScreenShake(2200L, () -> {
                handler.postDelayed(this::startCryingRuoyiReturn, 260L);
            });

            handler.postDelayed(() -> say("「咚！啪！喵呜呜——！！姐、姐姐轻点敲我头啦！！那些血迹只是像素番茄酱和贴图开关呜呜呜——！！」"), 650L);
            handler.postDelayed(() -> say("「还敢不敢趁我睡觉乱换全站立绘、把指挥官锁进里世界吓唬人了？！」  「不、不敢了喵呜呜呜——！！」"), 1450L);
        });
    }

    private void startCryingRuoyiReturn() {
        setSprite(DevCatScript.SPR_CRY_SCOLDED, false);
        spriteView.setVisibility(View.VISIBLE);
        setSpeaker("🐱 猫若依 · 委屈巴巴", 0xFFC4B5FD);
        setMoodBadge("CRYING QAQ", 0xFF93C5FD);
        dialogHint.setText("她吸溜着鼻子慢慢走了回来…");
        say("呜呜呜……吸溜……姐姐下手好重嘛……指挥官，对不起嘛……纯黑房间里的血迹其实是像素番茄酱，大家的人物立绘和头像我也全都原封不动藏在备份里、一根像素都没删……以后再也不把备忘鲸变成恐怖游戏吓唬你了呜……");

        float enterX = -Math.max(dp(320), stageLayerView.getWidth());
        animateSpriteSlide(enterX, 0f, 1180L, true, () -> {
            startBreathing(false);
            showFloatFx("💧 呜呜…", 0xFF93C5FD);
            dialogHint.setText("只能选择安慰她 ♥");
            choiceContainer.removeAllViews();
            choiceScroll.scrollTo(0, 0);
            addChoiceButton("♥", "轻轻摸头安慰她：「好啦不哭了，知道你是闹着玩的，回家吧」", "安慰",
                    0xEE2B163B, 0xFFF472B6, 0xFFFDE047, 0xFFFFF0F7, true,
                    v -> completeTrueEndingAndRestore());
        });
    }

    private void completeTrueEndingAndRestore() {
        // 原子恢复备忘鲸全站所有人物贴图 + 隐藏工具箱神秘入口 + 标记真结局一次性通关，并切回乖猫猫态
        RuoyiTakeover.completeEndingAndRestore(this);
        notifyIfUnlocked(DevCatMeta.tryUnlockAchievement(this, DevCatMeta.ACH_TRUE_ENDING));
        endingCompleted = true;
        yandereToggleUnlocked = true;
        yandereModeOn = false;
        saveYandereTogglePrefs();
        phase = PHASE_IN_REPLY;
        statYandere = 0;
        statAffinity += 10;
        statEnergy = 100;
        saveStats();
        refreshStatsUi();
        refreshYandereToggleBtn();
        refreshResetAllBtn();
        sleepResetBtn.setVisibility(View.VISIBLE);

        setYandereVisual(false);
        setSpeaker("🐱 猫若依 · 开发者", 0xFFD9C7FF);
        setSprite(DevCatScript.SPR_SHY, true);
        setMoodBadge("★ TRUE ENDING ★", 0xFFFDE047);
        dialogHint.setText("已解锁【↺ 重置】 ✨");
        showFloatFx("★ ENDING 达成!", 0xFFFDE047);
        ObjectAnimator.ofFloat(spriteView, "translationX", 0f, -dp(7), dp(7), -dp(4), dp(4), 0f)
                .setDuration(520).start();

        say("吸溜……指挥官竟然还摸头安慰我……啪！全站人物立绘和工具箱都已 100% 恢复原状啦！恭喜通关【TRUE ENDING】★ 本彩蛋仅触发一次，顶栏已解锁【↺ 重置】随时可重玩～♥");

        choiceContainer.removeAllViews();
        choiceScroll.scrollTo(0, 0);
        addChoiceButton("★", "回到日常话题大厅（全站已恢复原状 ✨）", "ENDING",
                0xDD1A223A, 0xFFFDE047, 0xFF5EEAD4, 0xFFF5F2FF, true,
                v -> {
                    drawThreeRandomTopics();
                    showTopicHub(false);
                });
    }

    /** 基于 SystemClock 的丝滑横移/迈步动画（完全不受系统关闭动画影响）。 */
    private void animateSpriteSlide(final float fromX, final float toX, final long durationMs,
                                    final boolean walkBob, final Runnable onDone) {
        final long startMs = SystemClock.uptimeMillis();
        spriteView.setTranslationX(fromX);
        spriteView.setTranslationY(0f);
        final Runnable step = new Runnable() {
            @Override public void run() {
                long elapsed = SystemClock.uptimeMillis() - startMs;
                float t = Math.min(1f, elapsed / (float) Math.max(1L, durationMs));
                float ease = 1f - (1f - t) * (1f - t);
                spriteView.setTranslationX(fromX + (toX - fromX) * ease);
                if (walkBob) {
                    float bob = (float) Math.abs(Math.sin(t * Math.PI * 5.0)) * -dp(8);
                    spriteView.setTranslationY(bob);
                }
                if (t < 1f) {
                    handler.postDelayed(this, 16L);
                } else {
                    spriteView.setTranslationX(toX);
                    spriteView.setTranslationY(0f);
                    if (onDone != null) onDone.run();
                }
            }
        };
        handler.post(step);
    }

    /** 剧烈全屏抖动（若离教训小若依专用，独立计时不受系统关动画影响）。 */
    private void startViolentScreenShake(final long durationMs, final Runnable onDone) {
        final long startMs = SystemClock.uptimeMillis();
        final int amp = dp(16);
        final Runnable shakeStep = new Runnable() {
            @Override public void run() {
                long elapsed = SystemClock.uptimeMillis() - startMs;
                if (elapsed < durationMs) {
                    float decay = 1f - 0.35f * (elapsed / (float) durationMs);
                    float dx = (rng.nextFloat() * 2f - 1f) * amp * decay;
                    float dy = (rng.nextFloat() * 2f - 1f) * amp * decay;
                    if (rootLayout != null) {
                        rootLayout.setTranslationX(dx);
                        rootLayout.setTranslationY(dy);
                    }
                    handler.postDelayed(this, 36L);
                } else {
                    if (rootLayout != null) {
                        rootLayout.setTranslationX(0f);
                        rootLayout.setTranslationY(0f);
                    }
                    if (onDone != null) onDone.run();
                }
            }
        };
        handler.post(shakeStep);
    }

    // ---- 四维数值与 HUD ----

    private void setYandereVisual(boolean on) {
        yandereActive = on;
        stageBg.setDeadCleanMode(false);
        stageBg.setYandereMode(on);
        yanderePopupLayer.setVisibility(on ? View.VISIBLE : View.GONE);
        updateWindowBgVisibility(!on);
        if (on) DevCatSfx.playYanderePulse(this);
    }

    private void refreshWindowBackdrop() {
        if (windowBgView == null) return;
        String resName = DevCatMeta.resolveBgResName(this);
        Bitmap bmp = loadSpriteNoDpi(resName);
        if (bmp != null) {
            BitmapDrawable bd = new BitmapDrawable(getResources(), bmp);
            bd.setFilterBitmap(false);
            bd.setAntiAlias(false);
            windowBgView.setImageDrawable(bd);
        }
        if (windowBgBadge != null) {
            windowBgBadge.setText(DevCatMeta.resolveBgShortBadge(this));
        }
        boolean showNormal = !yandereActive && phase < PHASE_SHADOW_99 && !RuoyiTakeover.isActive(this);
        updateWindowBgVisibility(showNormal);
    }

    private void updateWindowBgVisibility(boolean showWindow) {
        if (windowBgView != null) windowBgView.setVisibility(showWindow ? View.VISIBLE : View.GONE);
        if (windowBgScrim != null) windowBgScrim.setVisibility(showWindow ? View.VISIBLE : View.GONE);
        boolean showHubChips = showWindow && phase == PHASE_HUB;
        if (windowBgBadge != null) windowBgBadge.setVisibility(showHubChips ? View.VISIBLE : View.GONE);
        if (memoPeekChip != null) memoPeekChip.setVisibility(showHubChips ? View.VISIBLE : View.GONE);
    }

    private void triggerMemoPeekReaction() {
        DevCatSfx.playTap(this);
        DevCatMeta.MemoPeek peek = DevCatMeta.peekRecentMemo(this);
        if (peek == null) {
            setSprite(DevCatScript.SPR_THINK, true);
            setMoodBadge("🐾 空空如也", 0xFF94A3B8);
            say("唔……我悄悄瞄了一眼你的备忘录，里面现在还是空的呢！快去「备忘」页记一条新想法，让我来当你的第一号头号读者吧 :3");
            return;
        }
        setSprite(DevCatScript.SPR_HAPPY, true);
        setMoodBadge(peek.tag, 0xFF5EEAD4);
        applyStats(1, 2, 0, -1, peek.tag);
        say(peek.line);
    }

    private void applyStats(int dAff, int dEng, int dTsu, int dYan, String fxText) {
        statAffinity = Math.max(0, statAffinity + dAff);
        statEnergy   = clamp(statEnergy + dEng, 0, 100);
        statTsun     = clamp(statTsun + dTsu, 0, 100);
        statYandere  = clamp(statYandere + dYan, 0, 100);
        saveStats();
        refreshStatsUi();

        if (fxText != null && !fxText.isEmpty()) {
            showFloatFx(fxText, dYan > 10 ? 0xFFFF2A4B : 0xFF5EEAD4);
        }

        StringBuilder sb = new StringBuilder();
        appendDelta(sb, "♥", dAff);
        appendDelta(sb, "⚡", dEng);
        appendDelta(sb, "🔥", dTsu);
        appendDelta(sb, "🌀", dYan);
        if (sb.length() > 0) showStatDelta(sb.toString().trim());
    }

    private static void appendDelta(StringBuilder sb, String icon, int d) {
        if (d == 0) return;
        if (sb.length() > 0) sb.append("  ");
        sb.append(icon).append(d > 0 ? "+" : "").append(d);
    }

    private int getAffinityLevel() {
        return 1 + (statAffinity / 15);
    }

    private void refreshStatsUi() {
        int affLv = getAffinityLevel();
        int affPct = Math.min(100, Math.round(((statAffinity % 15) / 15f) * 100f));
        if (statAffinity > 0 && (statAffinity % 15) == 0) affPct = 100;
        tvAffinity.setText("♥ Lv." + affLv + " (" + statAffinity + ")");
        tvEnergy.setText("⚡ 元气 " + statEnergy + "%");
        tvTsun.setText("🔥 傲娇 " + statTsun + "%");
        tvYandere.setText("🌀 黑化 " + statYandere + "%");

        setFillPercent(barAffinity, affPct);
        setFillPercent(barEnergy, statEnergy);
        setFillPercent(barTsun, statTsun);
        setFillPercent(barYandere, statYandere);
    }

    private void setFillPercent(final View fill, final int pct) {
        fill.post(() -> {
            View parent = (View) fill.getParent();
            if (parent == null || parent.getWidth() <= 0) return;
            int w = Math.max(dp(2), Math.round(parent.getWidth() * (clamp(pct, 0, 100) / 100f)));
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) fill.getLayoutParams();
            lp.width = w;
            fill.setLayoutParams(lp);
        });
    }

    private void showStatDelta(String msg) {
        statDeltaToast.animate().cancel();
        statDeltaToast.setText(msg);
        statDeltaToast.setAlpha(1f);
        statDeltaToast.setTranslationY(dp(6));
        statDeltaToast.animate()
                .translationY(-dp(12))
                .alpha(0f)
                .setStartDelay(550)
                .setDuration(750)
                .start();
    }

    // ---- 视觉渲染 & 动画 ----

    private void setSprite(String resName, boolean bounce) {
        Bitmap bmp = loadSpriteNoDpi(resName);
        if (bmp == null) bmp = loadSpriteNoDpi(DevCatScript.SPR_HAPPY);
        if (bmp != null) {
            BitmapDrawable bd = new BitmapDrawable(getResources(), bmp);
            bd.setFilterBitmap(false);
            bd.setAntiAlias(false);
            spriteView.setImageDrawable(bd);
        }
        if (bounce) {
            spriteView.setScaleX(0.94f);
            spriteView.setScaleY(0.94f);
            spriteView.animate().scaleX(1f).scaleY(1f)
                    .setDuration(220)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }
    }

    private Bitmap loadSpriteNoDpi(String resName) {
        Bitmap ov = UiTheme.current().getBitmap(resName);
        if (ov != null && !ov.isRecycled()) return ov;
        Bitmap cached = spriteCache.get(resName);
        if (cached != null && !cached.isRecycled()) return cached;
        int id = getResources().getIdentifier(resName, "drawable", getPackageName());
        if (id == 0) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false;
        Bitmap bmp = BitmapFactory.decodeResource(getResources(), id, opts);
        if (bmp != null) spriteCache.put(resName, bmp);
        return bmp;
    }

    private void startBreathing(boolean sleepy) {
        if (breatheAnim != null) breatheAnim.cancel();
        float dist = sleepy ? dp(5) : dp(3);
        breatheAnim = ObjectAnimator.ofFloat(spriteView, "translationY", 0f, -dist);
        breatheAnim.setDuration(sleepy ? 1600 : 1200);
        breatheAnim.setRepeatMode(ValueAnimator.REVERSE);
        breatheAnim.setRepeatCount(ValueAnimator.INFINITE);
        breatheAnim.start();
    }

    private void shakeSprite(float ampDp) {
        shakeView(spriteView, ampDp);
    }

    private void shakeView(View target, float ampDp) {
        float px = dp(Math.round(ampDp));
        ObjectAnimator.ofFloat(target, "translationX", 0f, -px, px, -px * 0.6f, px * 0.6f, 0f)
                .setDuration(280).start();
    }

    private void showFloatFx(String txt, int color) {
        floatFxText.animate().cancel();
        floatFxText.setText(txt);
        floatFxText.setTextColor(color);
        floatFxText.setAlpha(1f);
        floatFxText.setTranslationY(dp(10));
        floatFxText.animate()
                .translationY(-dp(14))
                .alpha(0f)
                .setDuration(950)
                .start();
    }

    private void updateWakeProgressUi() {
        wakeLabel.setText("💤 狂点猫猫蓄满 20 下叫醒开发者！(" + sleepTaps + "/" + WAKE_TAPS_NEEDED + ")");
        int fullW = dp(236);
        int curW = Math.max(dp(4), Math.round(fullW * (sleepTaps / (float) WAKE_TAPS_NEEDED)));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) wakeFillBar.getLayoutParams();
        lp.width = curW;
        wakeFillBar.setLayoutParams(lp);
        wakeFillBar.setBackgroundColor(sleepTaps >= 16 ? 0xFFF43F5E
                : (sleepTaps >= 10 ? 0xFFFDE047 : 0xFF5EEAD4));
    }

    private void setMoodBadge(String label, int color) {
        moodTag.setText(label);
        moodTag.setTextColor(color);
        moodTag.setBackground(PixelArt.pixelCard(this, sp,
                SkinPack.withAlpha(color, 0x28), color, 0));
    }

    private void say(String text) {
        if (typewriterTask != null) handler.removeCallbacks(typewriterTask);
        fullDialogTarget = text;
        typewriterIdx = 0;
        dialogText.setText("");
        typewriterTask = new Runnable() {
            @Override public void run() {
                if (typewriterIdx < fullDialogTarget.length()) {
                    typewriterIdx = Math.min(fullDialogTarget.length(), typewriterIdx + 2);
                    dialogText.setText(fullDialogTarget.substring(0, typewriterIdx));
                    if (typewriterIdx % 6 == 0) {
                        DevCatSfx.playTypeTick(ContactDevActivity.this, yandereActive || phase >= PHASE_SHADOW_99);
                    }
                    handler.postDelayed(this, 22);
                }
            }
        };
        handler.post(typewriterTask);
    }

    private void finishTypewriterNow() {
        if (typewriterTask != null) handler.removeCallbacks(typewriterTask);
        typewriterIdx = fullDialogTarget.length();
        dialogText.setText(fullDialogTarget);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private int dp(int v) {
        return UiTheme.dp(this, v);
    }

    /** 20 连戳满值触发的复古 8-bit 像素爆炸 + 浓密烟雾扩散消散特效 View（独立计时，不受系统关动画影响）。 */
    private static final class PixelExplosionSmokeView extends View {
        private static final long DURATION_MS = 1550L;
        private final Paint paint = new Paint();
        private float progress = -1f;
        private long startMs = 0L;
        private boolean swapped = false;
        private Runnable pendingPeak;
        private Runnable pendingDone;
        private final Runnable frameTicker = new Runnable() {
            @Override public void run() {
                if (progress < 0f) return;
                long elapsed = SystemClock.uptimeMillis() - startMs;
                progress = Math.min(1f, elapsed / (float) DURATION_MS);
                if (!swapped && progress >= 0.44f) {
                    swapped = true;
                    if (pendingPeak != null) pendingPeak.run();
                }
                invalidate();
                if (progress < 1f) {
                    postOnAnimation(this);
                } else {
                    progress = -1f;
                    invalidate();
                    Runnable cb = pendingDone;
                    pendingPeak = null;
                    pendingDone = null;
                    if (cb != null) cb.run();
                }
            }
        };

        private final float[][] puffs = {
                { 0.00f,  0.00f, 58f, 0}, {-0.26f, -0.18f, 46f, 1}, { 0.28f, -0.16f, 48f, 2},
                {-0.30f,  0.14f, 44f, 2}, { 0.30f,  0.18f, 46f, 1}, { 0.00f, -0.32f, 42f, 0},
                { 0.02f,  0.30f, 44f, 1}, {-0.44f, -0.02f, 36f, 0}, { 0.44f,  0.02f, 36f, 2},
                {-0.18f, -0.36f, 34f, 1}, { 0.20f, -0.34f, 34f, 0}, {-0.20f,  0.34f, 34f, 0},
                { 0.22f,  0.34f, 36f, 2}, {-0.38f, -0.28f, 30f, 2}, { 0.38f, -0.28f, 30f, 1},
                {-0.38f,  0.28f, 30f, 1}, { 0.38f,  0.28f, 30f, 0}, { 0.00f,  0.08f, 52f, 0}
        };

        PixelExplosionSmokeView(Context ctx) {
            super(ctx);
            paint.setAntiAlias(false);
        }

        void playExplosion(final Runnable onPeakSwap, final Runnable onDone) {
            removeCallbacks(frameTicker);
            startMs = SystemClock.uptimeMillis();
            progress = 0f;
            swapped = false;
            pendingPeak = onPeakSwap;
            pendingDone = onDone;
            invalidate();
            postOnAnimation(frameTicker);
        }

        @Override protected void onDraw(Canvas canvas) {
            if (progress < 0f) return;
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w * 0.5f;
            float cy = h * 0.52f;
            float unit = Math.max(6f, w / 64f);

            if (progress < 0.32f) {
                float t = progress / 0.32f;
                int flashAlpha = (int) ((1f - t) * 210);
                paint.setColor((flashAlpha << 24) | 0xFFF7D6);
                canvas.drawRect(0, 0, w, h, paint);

                float blastR = w * (0.12f + t * 0.42f);
                drawPixelBlob(canvas, cx, cy, blastR, unit, 0xFFFDE047);
                drawPixelBlob(canvas, cx, cy, blastR * 0.68f, unit, 0xFFFFFFFF);

                for (int i = 0; i < 12; i++) {
                    double ang = i * (Math.PI * 2.0 / 12.0);
                    float d = w * (0.08f + t * 0.46f);
                    float sx = snap(cx + (float) Math.cos(ang) * d, unit);
                    float sy = snap(cy + (float) Math.sin(ang) * d, unit);
                    paint.setColor((i % 3 == 0) ? 0xFFFF6B9D : ((i % 3 == 1) ? 0xFF5EEAD4 : 0xFFFDE047));
                    canvas.drawRect(sx - unit, sy - unit, sx + unit * 2, sy + unit * 2, paint);
                }
            }

            if (progress >= 0.10f) {
                float st = (progress - 0.10f) / 0.90f;
                float spread = (float) Math.pow(st, 0.72) * (w * 0.72f);
                float scale = (st < 0.35f)
                        ? (0.45f + (st / 0.35f) * 0.85f)
                        : Math.max(0f, 1.30f * (1f - (st - 0.35f) / 0.65f));
                int alpha = (st < 0.50f)
                        ? 245
                        : Math.max(0, (int) (245 * (1f - (st - 0.50f) / 0.50f)));

                int[] colors = {
                        (alpha << 24) | 0xECE8FF,
                        (alpha << 24) | 0xC4B5FD,
                        (alpha << 24) | 0x99F6E4
                };
                int rimAlpha = Math.max(0, (int) (alpha * 0.8f));
                int rimColor = (rimAlpha << 24) | 0x5B46A8;

                for (float[] p : puffs) {
                    float px = cx + p[0] * spread;
                    float py = cy + p[1] * spread - st * (h * 0.08f);
                    float r = p[2] * (w / 360f) * scale;
                    if (r < unit) continue;
                    drawPixelBlob(canvas, px, py, r + unit * 0.8f, unit, rimColor);
                    drawPixelBlob(canvas, px, py, r, unit, colors[(int) p[3]]);
                }
            }
        }

        private float snap(float v, float step) {
            return (float) (Math.floor(v / step) * step);
        }

        private void drawPixelBlob(Canvas canvas, float cx, float cy, float r, float step, int color) {
            paint.setColor(color);
            float scx = snap(cx, step);
            float scy = snap(cy, step);
            int rows = Math.max(1, (int) Math.ceil(r / step));
            for (int ry = -rows; ry <= rows; ry++) {
                float dy = ry * step;
                if (Math.abs(dy) > r) continue;
                float halfW = (float) Math.sqrt(Math.max(0f, r * r - dy * dy));
                float hw = snap(halfW, step);
                if (hw < step) hw = step;
                canvas.drawRect(scx - hw, scy + dy, scx + hw, scy + dy + step, paint);
            }
        }
    }

    /**
     * 像素星夜舞台背景：
     * - 普通态：沉稳内敛深紫夜空 + 十字像素星点；
     * - 病娇态：60fps 动态暗红心跳晕影 + 滚动故障扫描线 + 偶发红色故障横条 + 漂浮像素爱心/警示粒子 + 底部心电图脉搏波！
     */
    private static final class StarryStageView extends View {
        private final boolean overlayDark;
        private boolean yandere = false;
        private boolean deadClean = false;
        private boolean animRunning = false;
        private long animTimeMs = 0L;
        private final Paint paint = new Paint();

        private final int[][] stars = {
                {12, 16, 4, 0}, {84, 14, 3, 1}, {24, 32, 3, 1}, {76, 28, 4, 0},
                {8,  52, 3, 0}, {91, 46, 3, 1}, {18, 72, 4, 1}, {82, 68, 3, 0},
                {36, 12, 3, 1}, {64, 18, 3, 0}, {15, 86, 3, 0}, {88, 84, 4, 1}
        };

        // 14 枚漂浮病娇像素粒子：{x百分比, 初始y百分比, 速度, 类型(0=红像素心 1=紫红十字 2=故障块)}
        private final float[][] yanParticles = {
                { 8f, 12f, 0.018f, 0}, {18f, 65f, 0.024f, 1}, {28f, 38f, 0.015f, 2},
                {88f, 20f, 0.022f, 0}, {78f, 75f, 0.019f, 1}, {92f, 52f, 0.026f, 2},
                {14f, 88f, 0.020f, 0}, {84f, 88f, 0.017f, 0}, {42f, 15f, 0.014f, 1},
                {62f, 25f, 0.021f, 2}, { 6f, 44f, 0.023f, 1}, {94f, 34f, 0.016f, 0},
                {22f, 92f, 0.025f, 2}, {74f, 48f, 0.019f, 0}
        };

        private final Runnable ticker = new Runnable() {
            @Override public void run() {
                if (!animRunning || !yandere) return;
                animTimeMs = SystemClock.uptimeMillis();
                invalidate();
                postOnAnimation(this);
            }
        };

        StarryStageView(Context ctx, boolean overlayDark) {
            super(ctx);
            this.overlayDark = overlayDark;
            paint.setAntiAlias(false);
        }

        void setDeadCleanMode(boolean on) {
            if (this.deadClean != on) {
                this.deadClean = on;
                if (on) {
                    this.yandere = false;
                    stopAnim();
                }
                invalidate();
            }
        }

        void setYandereMode(boolean on) {
            if (on) this.deadClean = false;
            if (this.yandere != on) {
                this.yandere = on;
                if (on) {
                    animRunning = true;
                    animTimeMs = SystemClock.uptimeMillis();
                    removeCallbacks(ticker);
                    postOnAnimation(ticker);
                } else {
                    stopAnim();
                }
                invalidate();
            }
        }

        void stopAnim() {
            animRunning = false;
            removeCallbacks(ticker);
        }

        @Override protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            stopAnim();
        }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;

            if (deadClean) {
                // 黑化 99%：毫无多余特效的极致干净暗空，反而令人发怵
                canvas.drawColor(0xFF0A090F);
                return;
            }

            int[] bands;
            if (yandere) {
                bands = overlayDark
                        ? new int[]{0xF212030B, 0xF21E0512, 0xF2280717, 0xF216040D}
                        : new int[]{0xFF160512, 0xFF22081B, 0xFF2C0B22, 0xFF1A0614};
            } else {
                bands = new int[]{0xFF110E22, 0xFF16132E, 0xFF1D183C, 0xFF15122A};
            }
            int bh = Math.max(1, h / bands.length);
            for (int i = 0; i < bands.length; i++) {
                paint.setColor(bands[i]);
                canvas.drawRect(0, i * bh, w, (i == bands.length - 1) ? h : (i + 1) * bh, paint);
            }

            // 像素底纹网格
            paint.setColor(yandere ? 0x24FF2A4B : 0x125EEAD4);
            int step = Math.max(24, w / 16);
            for (int x = 0; x < w; x += step) canvas.drawRect(x, 0, x + 2, h, paint);
            for (int y = 0; y < h; y += step) canvas.drawRect(0, y, w, y + 2, paint);

            if (!yandere) {
                paint.setColor(0x267C62FF);
                int padW = (int) (w * 0.22f);
                canvas.drawRect(padW, h - 22, w - padW, h - 10, paint);
                paint.setColor(0x445EEAD4);
                canvas.drawRect(padW + 24, h - 18, w - padW - 24, h - 14, paint);

                for (int[] s : stars) {
                    int sx = (w * s[0]) / 100;
                    int sy = (h * s[1]) / 100;
                    int r = s[2];
                    paint.setColor(s[3] == 0 ? 0x995EEAD4 : 0x99C4B5FD);
                    canvas.drawRect(sx - r, sy - 1, sx + r + 1, sy + 2, paint);
                    canvas.drawRect(sx - 1, sy - r, sx + 2, sy + r + 1, paint);
                }
                return;
            }

            // ==================== 病娇模式专属 60fps 像素动态特效 ====================
            float sec = (animTimeMs % 60000L) / 1000f;
            // 双峰心跳节律（噗通-噗通... 停顿）
            float beatCycle = (sec * 1.15f) % 1.0f;
            float pulse = 0f;
            if (beatCycle < 0.14f) pulse = (float) Math.sin((beatCycle / 0.14f) * Math.PI);
            else if (beatCycle > 0.20f && beatCycle < 0.34f) pulse = 0.72f * (float) Math.sin(((beatCycle - 0.20f) / 0.14f) * Math.PI);

            // 1. 脉动血红色像素边框晕影（四边分层阶梯脉冲）
            int edgeAlpha = (int) (36 + pulse * 78);
            int edgeW = Math.max(12, w / 22);
            paint.setColor((edgeAlpha << 24) | 0xFF1744);
            canvas.drawRect(0, 0, w, edgeW, paint);
            canvas.drawRect(0, h - edgeW, w, h, paint);
            canvas.drawRect(0, 0, edgeW, h, paint);
            canvas.drawRect(w - edgeW, 0, w, h, paint);
            int innerAlpha = edgeAlpha / 2;
            paint.setColor((innerAlpha << 24) | 0xD91A4E);
            canvas.drawRect(edgeW, edgeW, w - edgeW, edgeW * 2, paint);
            canvas.drawRect(edgeW, h - edgeW * 2, w - edgeW, h - edgeW, paint);

            // 2. 向下缓慢滚动的复古 CRT 暗红扫描线 + 偶发故障撕裂横条
            int scanOffset = (int) ((sec * 52f) % 18f);
            paint.setColor(0x1AFF2A4B);
            for (int y = scanOffset; y < h; y += 18) {
                canvas.drawRect(0, y, w, y + 3, paint);
            }
            int glitchTick = (int) (sec * 7f);
            if (glitchTick % 5 == 0 || glitchTick % 11 == 0) {
                int gy1 = ((glitchTick * 197) % Math.max(1, h - 40)) + 20;
                int gy2 = ((glitchTick * 313) % Math.max(1, h - 40)) + 20;
                paint.setColor(0x55FF2A4B);
                canvas.drawRect(0, gy1, w, gy1 + 8, paint);
                paint.setColor(0x44C084FC);
                canvas.drawRect(w / 6, gy2, w - w / 8, gy2 + 5, paint);
            }

            // 3. 漂浮上升的像素血红小爱心 / 紫红十字 / 故障像素碎块
            int u = Math.max(3, w / 160);
            for (float[] p : yanParticles) {
                float px = (w * p[0]) / 100f + (float) Math.sin(sec * 2.2f + p[0]) * (u * 3f);
                float pyNorm = (p[1] / 100f - sec * p[2] * 3.5f) % 1.0f;
                if (pyNorm < 0f) pyNorm += 1f;
                float py = h * pyNorm;
                int ix = (int) px, iy = (int) py;
                int kind = (int) p[3];
                if (kind == 0) {
                    // 像素小爱心（7x6 像素格）
                    paint.setColor((pulse > 0.3f) ? 0xDDFF2A4B : 0xAAFF4D6D);
                    canvas.drawRect(ix - 2 * u, iy - u, ix, iy, paint);
                    canvas.drawRect(ix + u, iy - u, ix + 3 * u, iy, paint);
                    canvas.drawRect(ix - 3 * u, iy, ix + 4 * u, iy + 2 * u, paint);
                    canvas.drawRect(ix - 2 * u, iy + 2 * u, ix + 3 * u, iy + 3 * u, paint);
                    canvas.drawRect(ix - u, iy + 3 * u, ix + 2 * u, iy + 4 * u, paint);
                    canvas.drawRect(ix, iy + 4 * u, ix + u, iy + 5 * u, paint);
                } else if (kind == 1) {
                    // 暗紫红星芒十字
                    paint.setColor(0xBBE879F9);
                    canvas.drawRect(ix - 2 * u, iy, ix + 3 * u, iy + u, paint);
                    canvas.drawRect(ix, iy - 2 * u, ix + u, iy + 3 * u, paint);
                } else {
                    // 霓虹故障像素小方条
                    paint.setColor(0x99FF2A4B);
                    canvas.drawRect(ix - 3 * u, iy, ix + 4 * u, iy + u, paint);
                    paint.setColor(0x885EEAD4);
                    canvas.drawRect(ix - u, iy + u, ix + 2 * u, iy + 2 * u, paint);
                }
            }

            // 4. 底部流动像素心电图（ECG）脉搏波
            if (!overlayDark) {
                int baseY = h - 32;
                int ecgStep = Math.max(6, w / 64);
                int scroll = (int) (sec * 24f);
                paint.setColor(0x77FF2A4B);
                for (int x = 0; x < w; x += ecgStep) {
                    int idx = (x / ecgStep + scroll) % 24;
                    int dy = 0;
                    if (idx == 10) dy = -6;
                    else if (idx == 11) dy = 8;
                    else if (idx == 12) dy = -26;
                    else if (idx == 13) dy = 14;
                    else if (idx == 14) dy = -8;
                    canvas.drawRect(x, baseY + dy, x + ecgStep - 2, baseY + dy + 4, paint);
                }
            }
        }
    }
}
