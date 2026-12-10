package com.ryuulee.memowhale;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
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

import java.util.Set;

/**
 * 面板五 · 赛博街机中心（MEMOWHALE ARCADE HALL）。
 *
 * <p>入口层级：
 * <ol>
 *   <li><b>街机大厅</b>：动态星海霓虹顶牌 + 两张带实时像素海报的机台卡（「✈ 雷霆战机」与「☯ 西方Project」MOSS 若离 VS 若依海报）+ 街机成就纪念馆；</li>
 *   <li><b>雷霆战机</b>：独立 {@link ShooterView}（破 10,000 分落幕时可重复触发「万分苍穹王牌」成就＋剧情对话＋专属 CG）；</li>
 *   <li><b>西方Project</b>：三档难度（EASY / NORMAL / LUNATIC）→ 东方风弹幕 BOSS 战 {@link ShooterDodgeView}
 *       （通关 LUNATIC 5 符卡时可重复触发「疯狂幻想征服者」成就＋胜利对话＋专属 CG）。</li>
 * </ol>
 */
public class ShooterActivity extends Activity {

    private static final int SCREEN_HALL = 0;
    private static final int SCREEN_WESTERN_DIFF = 1;
    private static final int SCREEN_THUNDER = 2;
    private static final int SCREEN_WESTERN = 3;

    private SkinPack sp;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int screen = SCREEN_HALL;
    private int westernDifficulty = ShooterDodgeView.DIFF_NORMAL;

    private TextView topTitle;
    private TextView topBadge;
    private TextView bestLine;
    private FrameLayout stageHost;

    private ScrollView hallView;
    private ArcadeMarqueeView hallMarquee;
    private ThunderPosterView thunderPoster;
    private WesternPosterView westernPoster;
    private TextView hallThunderBest;
    private TextView hallWesternBest;
    private TextView hallThunderAchPill;
    private TextView hallWesternAchPill;
    private LinearLayout trophyShelf;

    private ScrollView diffView;
    private TextView diffWesternBest;

    private ShooterView game;
    private ShooterDodgeView dodge;

    private LinearLayout shipRowView;
    private Button btnCat, btnWhale;
    private TextView tipView;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);
        westernDifficulty = getSharedPreferences("memowhale_shooter", MODE_PRIVATE)
                .getInt("western_diff", ShooterDodgeView.DIFF_NORMAL);
        buildUi();
        showScreen(SCREEN_HALL);
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));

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
        back.setOnClickListener(v -> handleStepBack());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, dp(36));
        blp.setMargins(0, 0, dp(10), 0);
        bar.addView(back, blp);

        topTitle = new TextView(this);
        topTitle.setText("街机模式");
        UiComponents.styleTopTitle(topTitle, sp, sp.titleSize + 2);
        bar.addView(topTitle);

        topBadge = UiComponents.techBadge(this, sp, "ARCADE // HALL",
                sp.accentAlt, sp.softTint(sp.accentAlt), sp.accentAlt);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.setMargins(dp(8), 0, 0, 0);
        bar.addView(topBadge, glp);

        bestLine = new TextView(this);
        bestLine.setTextSize(sp.metaSize - 0.5f);
        UiTheme.applyTypeface(bestLine, sp, true);
        bestLine.setTextColor(sp.isDark() ? 0xFFFFD166 : sp.warn);
        bestLine.setGravity(Gravity.END);
        bestLine.setSingleLine(true);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, -2, 1f);
        rlp.setMargins(dp(8), 0, 0, 0);
        bar.addView(bestLine, rlp);
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        // ---- 主舞台容器 ----
        stageHost = new FrameLayout(this);
        hallView = buildArcadeHallView();
        diffView = buildWesternDiffView();
        stageHost.addView(hallView, new FrameLayout.LayoutParams(-1, -1));
        stageHost.addView(diffView, new FrameLayout.LayoutParams(-1, -1));
        col.addView(stageHost, new LinearLayout.LayoutParams(-1, 0, 1));

        // ---- 雷霆战机专属：双机体快速切换条 ----
        LinearLayout shipRow = new LinearLayout(this);
        shipRow.setOrientation(LinearLayout.HORIZONTAL);
        shipRow.setGravity(Gravity.CENTER_VERTICAL);
        shipRow.setBackgroundColor(0xFF121024);
        shipRow.setPadding(dp(10), dp(6), dp(10), dp(4));

        btnCat = buildShipButton("🐱 紫猫 · 疾速窄束", ShooterView.SHIP_CAT);
        btnWhale = buildShipButton("🐳 蓝鲸 · 广域重炮", ShooterView.SHIP_WHALE);

        LinearLayout.LayoutParams lpCat = new LinearLayout.LayoutParams(0, dp(32), 1f);
        lpCat.setMargins(0, 0, dp(6), 0);
        shipRow.addView(btnCat, lpCat);

        LinearLayout.LayoutParams lpWhale = new LinearLayout.LayoutParams(0, dp(32), 1f);
        lpWhale.setMargins(dp(6), 0, 0, 0);
        shipRow.addView(btnWhale, lpWhale);
        shipRowView = shipRow;
        col.addView(shipRow, new LinearLayout.LayoutParams(-1, -2));

        // ---- 底部操作提示 ----
        tipView = new TextView(this);
        tipView.setTextSize(sp.metaSize - 1.5f);
        UiTheme.applyTypeface(tipView, sp, false);
        tipView.setTextColor(sp.textMuted);
        tipView.setGravity(Gravity.CENTER);
        tipView.setSingleLine(true);
        tipView.setBackgroundColor(0xD80E0C1D);
        tipView.setPadding(dp(8), dp(4), dp(8), dp(5));
        col.addView(tipView, new LinearLayout.LayoutParams(-1, -2));

        col.addView(BottomBar.build(this, BottomBar.TOOLBOX), new LinearLayout.LayoutParams(-1, -2));

        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        PixelTransition.playIfNeeded(this);
    }

    // =========================================================================
    // 画面 0：全面升级的赛博街机大厅（动态像素海报 + 实时星海看板 + 成就纪念馆）
    // =========================================================================

    private ScrollView buildArcadeHallView() {
        ScrollView sc = new ScrollView(this);
        sc.setClipToPadding(false);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12), dp(12), dp(12), dp(24));

        // 1. 动态像素星海霓虹门牌
        FrameLayout marqueeFrame = new FrameLayout(this);
        marqueeFrame.setBackground(PixelArt.pixelCard(this, sp, 0xEE100D24, 0xFF7CF2D8, 0xFFFF6B9A));
        marqueeFrame.setPadding(dp(3), dp(3), dp(3), dp(3));
        hallMarquee = new ArcadeMarqueeView(this);
        marqueeFrame.addView(hallMarquee, new FrameLayout.LayoutParams(-1, dp(76)));
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(-1, -2);
        mLp.setMargins(0, 0, 0, dp(12));
        body.addView(marqueeFrame, mLp);

        // 2. 机台 1：雷霆战机（顶部实时微像素空战海报 + 底部操作栏）
        hallThunderBest = new TextView(this);
        hallThunderAchPill = new TextView(this);
        thunderPoster = new ThunderPosterView(this);
        View cardThunder = buildVisualCabinetCard(
                thunderPoster, dp(122),
                "✈ 雷霆战机",
                "双机体切换 · 铃铛清弹 · 10,000 分直面 404 大魔王",
                0xFF7CF2D8,
                hallThunderBest,
                hallThunderAchPill,
                "▶ 启动机台",
                v -> {
                    DevCatSfx.playTap(this);
                    showScreen(SCREEN_THUNDER);
                },
                v -> {
                    if (isAchUnlocked(DevCatMeta.ACH_THUNDER_10K)) {
                        showThunder10kStoryAndCg(ShooterStore.best(this), false);
                    } else {
                        Toast.makeText(this, "在《雷霆战机》打到 10,000 分后落幕即可解锁专属对话与 CG！", Toast.LENGTH_SHORT).show();
                    }
                });
        LinearLayout.LayoutParams c1Lp = new LinearLayout.LayoutParams(-1, -2);
        c1Lp.setMargins(0, 0, 0, dp(13));
        body.addView(cardThunder, c1Lp);

        // 3. 机台 2：西方Project（顶部 MOSS 若离 VS 若依 实时魔法阵对阵海报！）
        hallWesternBest = new TextView(this);
        hallWesternAchPill = new TextView(this);
        westernPoster = new WesternPosterView(this);
        View cardWestern = buildVisualCabinetCard(
                westernPoster, dp(148),
                "☯ 西方Project",
                "东方风弹幕 BOSS 战 · 五档难度 · 含 7 符 EX / SP 原作番外",
                0xFFFF6B9A,
                hallWesternBest,
                hallWesternAchPill,
                "▶ 选择难度",
                v -> {
                    DevCatSfx.playOutfitSwap(this);
                    showScreen(SCREEN_WESTERN_DIFF);
                },
                v -> {
                    if (isAchUnlocked(DevCatMeta.ACH_WESTERN_LUNATIC)) {
                        showWesternLunaticStoryAndCg(ShooterStore.bestDodge(this), 0, 0, 5, false, null);
                    } else {
                        Toast.makeText(this, "通关《西方Project》LUNATIC 疯狂难度 5 符卡即可解锁胜利对话与 CG！", Toast.LENGTH_SHORT).show();
                    }
                });
        LinearLayout.LayoutParams c2Lp = new LinearLayout.LayoutParams(-1, -2);
        c2Lp.setMargins(0, 0, 0, dp(14));
        body.addView(cardWestern, c2Lp);

        // 4. 街机成就纪念馆（可随时重温已解锁的剧情对话与像素 CG）
        LinearLayout shelfWrap = new LinearLayout(this);
        shelfWrap.setOrientation(LinearLayout.VERTICAL);
        shelfWrap.setBackground(PixelArt.pixelCard(this, sp, 0xD8130F28, sp.borderStrong(), 0xFFFFD166));
        shelfWrap.setPadding(dp(12), dp(11), dp(12), dp(11));

        TextView shTitle = new TextView(this);
        shTitle.setText("🏆 街机纪念馆 · 成就与剧情 CG（通关可重复触发）");
        shTitle.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(shTitle, sp, true);
        shTitle.setTextColor(0xFFFFD166);
        shTitle.setPadding(0, 0, 0, dp(8));
        shelfWrap.addView(shTitle);

        trophyShelf = new LinearLayout(this);
        trophyShelf.setOrientation(LinearLayout.VERTICAL);
        shelfWrap.addView(trophyShelf, new LinearLayout.LayoutParams(-1, -2));
        body.addView(shelfWrap, new LinearLayout.LayoutParams(-1, -2));

        sc.addView(body);
        return sc;
    }

    private View buildVisualCabinetCard(View posterView, int posterHeightPx,
                                        String title, String subLine, int accent,
                                        TextView bestOut, TextView achPill, String btnLabel,
                                        View.OnClickListener onPlay, View.OnClickListener onAchClick) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(PixelArt.pixelCard(this, sp, 0xEB141028, accent, accent));
        card.setPadding(dp(3), dp(3), dp(3), dp(3));

        // 顶部视觉海报画布（点击海报也能直接进游戏！）
        FrameLayout posterBox = new FrameLayout(this);
        posterBox.setClickable(true);
        posterBox.setOnClickListener(onPlay);
        posterBox.addView(posterView, new FrameLayout.LayoutParams(-1, posterHeightPx));
        card.addView(posterBox, new LinearLayout.LayoutParams(-1, posterHeightPx));

        View sep = new View(this);
        sep.setBackgroundColor(SkinPack.withAlpha(accent, 0x77));
        card.addView(sep, new LinearLayout.LayoutParams(-1, dp(2)));

        // 下方信息与操作区
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(12), dp(10), dp(12), dp(11));

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(sp.titleSize + 1.5f);
        UiTheme.applyTypeface(tvTitle, sp, true);
        tvTitle.setTextColor(0xFFF5F3FF);
        titleCol.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText(subLine);
        tvSub.setTextSize(Math.max(10f, sp.metaSize - 1f));
        UiTheme.applyTypeface(tvSub, sp, false);
        tvSub.setTextColor(0xFFC8C6DF);
        tvSub.setPadding(0, dp(2), 0, 0);
        titleCol.addView(tvSub);
        topRow.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1f));

        Button playBtn = new Button(this);
        playBtn.setText(btnLabel);
        playBtn.setAllCaps(false);
        playBtn.setStateListAnimator(null);
        playBtn.setTextSize(sp.metaSize + 0.5f);
        UiTheme.applyTypeface(playBtn, sp, true);
        playBtn.setTextColor(0xFF0B0A14);
        playBtn.setBackground(PixelArt.pixelButton(this, sp, accent, accent, 0xFFFFFFFF, sp.ok, true));
        playBtn.setPadding(dp(12), 0, dp(12), 0);
        playBtn.setOnClickListener(onPlay);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-2, dp(36));
        pLp.setMargins(dp(8), 0, 0, 0);
        topRow.addView(playBtn, pLp);
        info.addView(topRow);

        LinearLayout metaRow = new LinearLayout(this);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        metaRow.setPadding(0, dp(9), 0, 0);

        bestOut.setTextSize(sp.metaSize - 0.5f);
        UiTheme.applyTypeface(bestOut, sp, true);
        bestOut.setTextColor(0xFFFFD166);
        metaRow.addView(bestOut, new LinearLayout.LayoutParams(0, -2, 1f));

        achPill.setTextSize(10f);
        UiTheme.applyTypeface(achPill, sp, true);
        achPill.setPadding(dp(8), dp(3), dp(8), dp(3));
        achPill.setClickable(true);
        achPill.setOnClickListener(onAchClick);
        metaRow.addView(achPill);
        info.addView(metaRow);

        card.addView(info);
        return card;
    }

    private void rebuildTrophyShelf() {
        if (trophyShelf == null) return;
        trophyShelf.removeAllViews();
        Set<String> unlocked = DevCatMeta.getUnlockedAchievements(this);
        boolean hasWestern = unlocked.contains(DevCatMeta.ACH_WESTERN_LUNATIC);
        boolean hasThunder = unlocked.contains(DevCatMeta.ACH_THUNDER_10K);

        if (hallMarquee != null) {
            hallMarquee.setTrophyCount((hasWestern ? 1 : 0) + (hasThunder ? 1 : 0), 2);
        }

        if (hallThunderAchPill != null) {
            hallThunderAchPill.setText(hasThunder ? "🏆 万分王牌 · 重看CG" : "🔒 10,000分解锁CG");
            hallThunderAchPill.setTextColor(hasThunder ? 0xFF0B0A14 : 0xFF9CA3AF);
            hallThunderAchPill.setBackgroundColor(hasThunder ? 0xFFFFD166 : 0x33475569);
        }
        if (hallWesternAchPill != null) {
            hallWesternAchPill.setText(hasWestern ? "🏆 疯狂征服者 · 重看CG" : "🔒 通关疯狂解锁CG");
            hallWesternAchPill.setTextColor(hasWestern ? 0xFF0B0A14 : 0xFF9CA3AF);
            hallWesternAchPill.setBackgroundColor(hasWestern ? 0xFFFFD166 : 0x33475569);
        }

        trophyShelf.addView(buildTrophyRow(
                "☯", "疯狂幻想征服者",
                hasWestern ? "已解锁 · 点击重温胜利对话与像素 CG" : "条件：在《西方Project》LUNATIC 难度击破 5 张符卡",
                hasWestern, 0xFFFF6B9A,
                v -> {
                    if (hasWestern) {
                        showWesternLunaticStoryAndCg(ShooterStore.bestDodge(this), 0, 0, 5, false, null);
                    } else {
                        Toast.makeText(this, "去挑战《西方Project》LUNATIC 疯狂若依解锁吧！", Toast.LENGTH_SHORT).show();
                    }
                }));

        LinearLayout.LayoutParams sp2 = new LinearLayout.LayoutParams(-1, -2);
        sp2.setMargins(0, dp(7), 0, 0);
        trophyShelf.addView(buildTrophyRow(
                "✈", "万分苍穹王牌",
                hasThunder ? "已解锁 · 点击重温战后对话与像素 CG" : "条件：在《雷霆战机》打到 10,000 分后落幕",
                hasThunder, 0xFF7CF2D8,
                v -> {
                    if (hasThunder) {
                        showThunder10kStoryAndCg(ShooterStore.best(this), false);
                    } else {
                        Toast.makeText(this, "去《雷霆战机》突破 10,000 分直面 404 大魔王吧！", Toast.LENGTH_SHORT).show();
                    }
                }), sp2);
    }

    private View buildTrophyRow(String icon, String name, String desc, boolean unlocked,
                                int accent, View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(PixelArt.pixelCard(this, sp,
                unlocked ? 0xCC1E173B : 0x88100D1E,
                unlocked ? 0xFFFFD166 : sp.borderStrong(),
                unlocked ? accent : sp.textMuted));
        row.setPadding(dp(10), dp(8), dp(10), dp(8));
        row.setClickable(true);
        row.setOnClickListener(onClick);

        TextView ic = new TextView(this);
        ic.setText(unlocked ? icon : "🔒");
        ic.setTextSize(18f);
        ic.setPadding(0, 0, dp(10), 0);
        row.addView(ic);

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(name);
        t.setTextSize(sp.metaSize + 0.5f);
        UiTheme.applyTypeface(t, sp, true);
        t.setTextColor(unlocked ? 0xFFFFD166 : 0xFFB8B6D0);
        mid.addView(t);

        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextSize(10f);
        UiTheme.applyTypeface(d, sp, false);
        d.setTextColor(unlocked ? 0xFFD8D6EC : 0xFFA2A0BC);
        d.setPadding(0, dp(2), 0, 0);
        mid.addView(d);
        row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));

        if (unlocked) {
            TextView replay = new TextView(this);
            replay.setText("回顾 ▸");
            replay.setTextSize(10.5f);
            UiTheme.applyTypeface(replay, sp, true);
            replay.setTextColor(accent);
            row.addView(replay);
        }
        return row;
    }

    private boolean isAchUnlocked(String id) {
        return DevCatMeta.getUnlockedAchievements(this).contains(id);
    }

    // =========================================================================
    // 画面 1：西方Project · 三种难度选择
    // =========================================================================

    private ScrollView buildWesternDiffView() {
        ScrollView sc = new ScrollView(this);
        sc.setClipToPadding(false);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(14), dp(14), dp(26));

        LinearLayout vsCard = new LinearLayout(this);
        vsCard.setOrientation(LinearLayout.VERTICAL);
        vsCard.setGravity(Gravity.CENTER_HORIZONTAL);
        vsCard.setBackground(PixelArt.pixelCard(this, sp, 0xD617102E, 0xFFFF6B9A, 0xFF7CF2D8));
        vsCard.setPadding(dp(16), dp(14), dp(16), dp(14));

        TextView series = new TextView(this);
        series.setText("☯  西 方 P R O J E C T  //  弹 幕 幻 想 乡");
        series.setTextSize(10.5f);
        UiTheme.applyTypeface(series, sp, true);
        series.setTextColor(0xFFFF6B9A);
        vsCard.addView(series);

        TextView vsTitle = new TextView(this);
        vsTitle.setText("🐳 鲸若离   VS   🐱 BOSS 猫若依");
        vsTitle.setTextSize(sp.titleSize + 1.5f);
        UiTheme.applyTypeface(vsTitle, sp, true);
        vsTitle.setTextColor(0xFFF5F3FF);
        vsTitle.setPadding(0, dp(7), 0, dp(5));
        vsCard.addView(vsTitle);

        TextView vsRule = new TextView(this);
        vsRule.setText("常规难度 5 符卡 · EX / SP 原作番外升级 7 符卡＋长时耐久＋5 残机 · 通关 LUNATIC / EX / SP 均可重复触发胜利对话与 CG！");
        vsRule.setTextSize(sp.metaSize - 0.5f);
        UiTheme.applyTypeface(vsRule, sp, false);
        vsRule.setTextColor(0xFFC8C6DF);
        vsRule.setGravity(Gravity.CENTER);
        vsRule.setLineSpacing(dp(2), 1.16f);
        vsCard.addView(vsRule);

        diffWesternBest = new TextView(this);
        diffWesternBest.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(diffWesternBest, sp, true);
        diffWesternBest.setTextColor(0xFFFFD166);
        diffWesternBest.setPadding(0, dp(8), 0, 0);
        vsCard.addView(diffWesternBest);

        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(-1, -2);
        vLp.setMargins(0, 0, 0, dp(14));
        body.addView(vsCard, vLp);

        TextView chooseLbl = new TextView(this);
        chooseLbl.setText("▸ 选择挑战难度 · 五档递增 (SELECT DIFFICULTY)");
        chooseLbl.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(chooseLbl, sp, true);
        chooseLbl.setTextColor(sp.accentAlt);
        chooseLbl.setPadding(dp(2), 0, 0, dp(10));
        body.addView(chooseLbl);

        body.addView(buildDifficultyCard(
                "EASY", "甜梦散步",
                "★ 悠闲赏弹 · 宽裕安全缝隙 · 熟悉若依的 5 张符卡节奏",
                "5 符卡  ·  残机 5  ·  弹速 0.8×  ·  倍率 1.0×",
                0xFF4ADE80,
                ShooterDodgeView.DIFF_EASY), diffLp());

        body.addView(buildDifficultyCard(
                "NORMAL", "东方正统",
                "★★ 推荐！地道东方微操扭弹手感 · 看起来密集但缝隙清晰可读",
                "5 符卡  ·  残机 5  ·  弹速 0.9×  ·  倍率 1.25×",
                0xFF38BDF8,
                ShooterDodgeView.DIFF_NORMAL), diffLp());

        body.addView(buildDifficultyCard(
                "LUNATIC", "疯狂若依",
                "★★★ 深夜赶工暴走猫猫！通关 5 符卡触发专属胜利对话 + 成就 + 像素 CG！",
                "5 符卡  ·  残机 5  ·  弹速 1.0×  ·  倍率 1.6×  ·  🏆 含专属CG",
                0xFFFF4D6D,
                ShooterDodgeView.DIFF_LUNATIC), diffLp());

        body.addView(buildDifficultyCard(
                "EX", "幻想乡番外",
                "★★★★ 模仿东方原作 EXTRA！7 张符卡长时耐久（含「四重猫影」与「Q.E.D. 终符」）",
                "7 符卡  ·  残机 7  ·  长时 16s/30s/36s  ·  弹速 1.1×  ·  倍率 2.1×",
                0xFFC08CFF,
                ShooterDodgeView.DIFF_EXTRA), diffLp());

        body.addView(buildDifficultyCard(
                "SP", "里·深渊幻想",
                "★★★★★ 东方妖妖梦 Phantasm 级终极试炼！四象使魔＋双层激光＋终符三段加速！",
                "7 符卡  ·  残机 7  ·  超长 18s/34s/42s  ·  弹速 1.2×  ·  倍率 3.0×",
                0xFFF59E0B,
                ShooterDodgeView.DIFF_SPECIAL), diffLp());

        sc.addView(body);
        return sc;
    }

    private LinearLayout.LayoutParams diffLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(11));
        return lp;
    }

    private View buildDifficultyCard(String rank, String cnName, String desc, String specs,
                                     int accent, final int diff) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(PixelArt.pixelCard(this, sp, 0xE215112B, accent, accent));
        card.setPadding(dp(15), dp(13), dp(15), dp(13));
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> {
            DevCatSfx.playTap(this);
            westernDifficulty = diff;
            getSharedPreferences("memowhale_shooter", MODE_PRIVATE)
                    .edit().putInt("western_diff", diff).apply();
            showScreen(SCREEN_WESTERN);
        });

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView rankTv = new TextView(this);
        rankTv.setText(rank);
        rankTv.setTextSize(sp.bodySize);
        UiTheme.applyTypeface(rankTv, sp, true);
        rankTv.setTextColor(0xFF0B0A14);
        rankTv.setBackgroundColor(accent);
        rankTv.setPadding(dp(8), dp(3), dp(8), dp(3));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
        rlp.setMargins(0, 0, dp(10), 0);
        row.addView(rankTv, rlp);

        TextView nameTv = new TextView(this);
        nameTv.setText(cnName);
        nameTv.setTextSize(sp.titleSize + 0.5f);
        UiTheme.applyTypeface(nameTv, sp, true);
        nameTv.setTextColor(0xFFF5F3FF);
        row.addView(nameTv, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView arrow = new TextView(this);
        arrow.setText("出击 ▸");
        arrow.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(arrow, sp, true);
        arrow.setTextColor(accent);
        row.addView(arrow);
        card.addView(row);

        TextView dTv = new TextView(this);
        dTv.setText(desc);
        dTv.setTextSize(sp.metaSize + 0.5f);
        dTv.setTextColor(0xFFC8C6DF);
        UiTheme.applyTypeface(dTv, sp, false);
        dTv.setPadding(0, dp(7), 0, dp(6));
        card.addView(dTv);

        TextView sTv = new TextView(this);
        sTv.setText(specs);
        sTv.setTextSize(10f);
        sTv.setTextColor(accent);
        UiTheme.applyTypeface(sTv, sp, true);
        card.addView(sTv);

        return card;
    }

    // =========================================================================
    // 可重复触发的街机专属剧情对话 + 16-bit 像素 CG 剧场
    // =========================================================================

    private static final class StoryLine {
        final String speaker;
        final int speakerColor;
        final String text;
        StoryLine(String speaker, int speakerColor, String text) {
            this.speaker = speaker;
            this.speakerColor = speakerColor;
            this.text = text;
        }
    }

    /** 《西方Project》通关 LUNATIC / EX / SP 全套符卡后的可重复对话 + CG。 */
    private void showWesternLunaticStoryAndCg(int score, int secs, int grazes, int captured,
                                              boolean justUnlocked, final Runnable onDismiss) {
        int curDiff = (dodge != null && secs > 0) ? dodge.currentDifficulty() : ShooterDodgeView.DIFF_LUNATIC;
        int totalSpells = (curDiff >= ShooterDodgeView.DIFF_EXTRA) ? 7 : 5;
        String clearPrefix = (curDiff == ShooterDodgeView.DIFF_SPECIAL) ? "SP PHANTASM CLEAR"
                : (curDiff == ShooterDodgeView.DIFF_EXTRA ? "EXTRA 7-SPELL CLEAR" : "LUNATIC CLEAR");
        String subBadge = (secs > 0)
                ? (clearPrefix + " · SCORE " + score + " · 收取符卡 " + captured + "/" + totalSpells)
                : ("街机纪念馆回放 · 疯狂幻想征服者");
        String firstLine = (curDiff == ShooterDodgeView.DIFF_SPECIAL)
                ? "呜哇哇——连 SP 深渊幻想的「四重猫影」加 42 秒终极耐久「Q.E.D.」都被你们全破了？！指挥官你其实是真正的幻想乡传说吧！！头晕目眩中……"
                : (curDiff == ShooterDodgeView.DIFF_EXTRA
                ? "呜哇——居然连 EX 番外的七张符卡带「四重猫影」和「之后就一只猫也没有了吗」都硬撑过去了？！本 EX 魔王彻底服气啦……"
                : "呜哇——等、等一下！！我压箱底的「终焉猫猫阵」居然被你和若离姐姐在疯狂难度里硬生生穿过去了？！头好晕，星星都在转圈圈……");
        StoryLine[] lines = {
                new StoryLine("🐱 BOSS 猫若依", 0xFFFF6B9A, firstLine),
                new StoryLine("🐳 鲸若离", 0xFF38BDF8,
                        "呼……虽然你的双螺旋和预告激光确实有点东西，不过只要盯着判定点稳住节奏，缝隙还是很清晰的。来，把手给我，别坐在残余魔法阵上着凉了。"),
                new StoryLine("🐱 BOSS 猫若依", 0xFFFF6B9A,
                        "哼……愿赌服输！今晚的草莓圣代双倍加料，还有这张『疯狂幻想征服者』金勋章一起双手奉上！指挥官，你的微操未免也太强了吧！(╥ω╥)"),
                new StoryLine("🐳 鲸若离", 0xFF38BDF8,
                        "干得漂亮，指挥官。接下来如果想继续刷新榜一，随时可以进入无尽 LOOP；或者先收下这张纪念 CG 歇一口气吧。")
        };
        showStoryCgDialog(
                curDiff == ShooterDodgeView.DIFF_SPECIAL ? "☯ 深渊幻想制霸"
                        : (curDiff == ShooterDodgeView.DIFF_EXTRA ? "☯ 幻想乡番外制霸" : "☯ 疯狂幻想征服者"),
                subBadge,
                "cg_arcade_western_lunatic",
                ShooterDodgeView.difficultyColor(curDiff),
                justUnlocked,
                lines,
                onDismiss != null ? "★ 收下 CG · 继续无尽 LOOP" : "★ 收下纪念 CG",
                onDismiss);
    }

    /** 《雷霆战机》打到 10,000 分后再落幕的可重复对话 + CG。 */
    private void showThunder10kStoryAndCg(int score, boolean justUnlocked) {
        String subBadge = "ACE PILOT · SCORE " + score + "（已突破 10,000 分迎战 404 大魔王！）";
        StoryLine[] lines = {
                new StoryLine("🐱 猫若依", 0xFFFF6B9A,
                        "呼哇——一万分以上的大魔王弹幕也太离谱了吧！战机尾翼都冒白烟了，差点又被那堆 DDL 压成猫饼……不过这枚金色王牌勋章稳稳拿到手啦！"),
                new StoryLine("🐳 鲸若离", 0xFF38BDF8,
                        "已经把 404 OVERLORD 的护盾轰出大片星尘了，这一趟出击完全值回票价。给，冰镇青柠汽水和你的草莓圣代，先坐在机翼上吹会儿星空风吧。"),
                new StoryLine("🐱 猫若依", 0xFFFF6B9A,
                        "指挥官你看，外面那片被我们炸散的紫色星云还挺好看的嘛！哪怕最后没撑过满屏截稿日，整片星海的战绩榜也已经刻上你的名字啦！"),
                new StoryLine("🐳 鲸若离", 0xFF38BDF8,
                        "等机库修好引擎、把弹药装满，下一局我们双机齐出，把 404 大魔王彻底轰成像素烟花。辛苦了，王牌指挥官。")
        };
        showStoryCgDialog(
                "✈ 万分苍穹王牌",
                subBadge,
                "cg_arcade_thunder_10k",
                0xFF7CF2D8,
                justUnlocked,
                lines,
                "★ 珍藏 CG · 返回战机",
                null);
    }

    private void showStoryCgDialog(String title, String sub, String cgResName, int accent,
                                   boolean justUnlocked, final StoryLine[] lines,
                                   String finishBtnText, final Runnable onDismiss) {
        if (isFinishing()) return;
        DevCatSfx.playUnlock(this);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(PixelArt.pixelCard(this, sp, 0xF5110D24, accent, 0xFFFFD166));
        panel.setPadding(dp(12), dp(12), dp(12), dp(12));

        // 顶部成就横幅
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvHead = new TextView(this);
        tvHead.setText((justUnlocked ? "🏆 新成就解锁 · " : "🏆 成就剧情 · ") + title);
        tvHead.setTextSize(sp.bodySize);
        UiTheme.applyTypeface(tvHead, sp, true);
        tvHead.setTextColor(0xFFFFD166);
        head.addView(tvHead, new LinearLayout.LayoutParams(0, -2, 1f));

        final TextView tvStep = new TextView(this);
        tvStep.setText("1 / " + lines.length);
        tvStep.setTextSize(10.5f);
        UiTheme.applyTypeface(tvStep, sp, true);
        tvStep.setTextColor(accent);
        head.addView(tvStep);
        panel.addView(head);

        TextView tvSub = new TextView(this);
        tvSub.setText(sub);
        tvSub.setTextSize(10f);
        UiTheme.applyTypeface(tvSub, sp, false);
        tvSub.setTextColor(sp.textMuted);
        tvSub.setPadding(0, dp(3), 0, dp(8));
        panel.addView(tvSub);

        // 16:9 Hi-Bit 像素 CG 画框（关滤波最近邻缩放 + 轻点默认横屏满屏灯箱欣赏）
        FrameLayout cgFrame = new FrameLayout(this);
        cgFrame.setBackground(PixelArt.pixelCard(this, sp, 0xFF0B0818, accent, 0xFFFFD166));
        cgFrame.setPadding(dp(3), dp(3), dp(3), dp(3));

        final Bitmap cgBmp = loadNoDpiBitmap(this, cgResName);
        int cgH = dp(196);
        if (cgBmp != null) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            BitmapDrawable bd = new BitmapDrawable(getResources(), cgBmp);
            bd.setFilterBitmap(false);
            bd.setAntiAlias(false);
            iv.setImageDrawable(bd);
            iv.setClickable(true);
            iv.setOnClickListener(v -> showFullscreenCgDialog(title, cgBmp, accent));
            cgFrame.addView(iv, new FrameLayout.LayoutParams(-1, cgH));

            TextView zoomHint = new TextView(this);
            zoomHint.setText("🔍 横屏全屏赏图");
            zoomHint.setTextSize(9.5f);
            UiTheme.applyTypeface(zoomHint, sp, true);
            zoomHint.setTextColor(0xFFFFFFFF);
            zoomHint.setBackgroundColor(0x990B0A14);
            zoomHint.setPadding(dp(7), dp(3), dp(7), dp(3));
            FrameLayout.LayoutParams zLp = new FrameLayout.LayoutParams(-2, -2);
            zLp.gravity = Gravity.END | Gravity.BOTTOM;
            zLp.setMargins(0, 0, dp(6), dp(6));
            cgFrame.addView(zoomHint, zLp);
        } else {
            WesternPosterView fallback = new WesternPosterView(this);
            cgFrame.addView(fallback, new FrameLayout.LayoutParams(-1, cgH));
        }
        panel.addView(cgFrame, new LinearLayout.LayoutParams(-1, -2));

        // 角色对话窗
        LinearLayout dlgBox = new LinearLayout(this);
        dlgBox.setOrientation(LinearLayout.VERTICAL);
        dlgBox.setBackground(PixelArt.pixelCard(this, sp, 0xE6181332, sp.borderStrong(), accent));
        dlgBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams dbLp = new LinearLayout.LayoutParams(-1, -2);
        dbLp.setMargins(0, dp(10), 0, dp(10));

        final TextView tvSpeaker = new TextView(this);
        tvSpeaker.setTextSize(sp.metaSize + 1f);
        UiTheme.applyTypeface(tvSpeaker, sp, true);
        dlgBox.addView(tvSpeaker);

        final TextView tvBody = new TextView(this);
        tvBody.setTextSize(sp.bodySize - 0.5f);
        tvBody.setTextColor(sp.text);
        tvBody.setLineSpacing(dp(3), 1.22f);
        tvBody.setMinLines(3);
        UiTheme.applyTypeface(tvBody, sp, false);
        tvBody.setPadding(0, dp(6), 0, 0);
        dlgBox.addView(tvBody);
        panel.addView(dlgBox, dbLp);

        final AlertDialog dlg = new AlertDialog.Builder(this).setView(panel).create();
        dlg.setCancelable(true);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        final Button nextBtn = new Button(this);
        nextBtn.setAllCaps(false);
        nextBtn.setStateListAnimator(null);
        nextBtn.setTextSize(sp.bodySize - 0.5f);
        UiTheme.applyTypeface(nextBtn, sp, true);
        nextBtn.setTextColor(0xFF0B0A14);
        nextBtn.setBackground(PixelArt.pixelButton(this, sp, accent, accent, 0xFFFFFFFF, sp.ok, true));
        panel.addView(nextBtn, new LinearLayout.LayoutParams(-1, dp(42)));

        final int[] idx = { 0 };
        final Runnable renderLine = () -> {
            StoryLine ln = lines[idx[0]];
            tvSpeaker.setText(ln.speaker);
            tvSpeaker.setTextColor(ln.speakerColor);
            tvBody.setText(ln.text);
            tvStep.setText((idx[0] + 1) + " / " + lines.length);
            boolean last = (idx[0] == lines.length - 1);
            nextBtn.setText(last ? finishBtnText : "下一句 ▸");
        };
        renderLine.run();

        View.OnClickListener stepClick = v -> {
            if (idx[0] < lines.length - 1) {
                idx[0]++;
                DevCatSfx.playTap(this);
                renderLine.run();
            } else {
                DevCatSfx.playTap(this);
                dlg.dismiss();
            }
        };
        dlgBox.setOnClickListener(stepClick);
        nextBtn.setOnClickListener(stepClick);
        dlg.setOnDismissListener(d -> {
            rebuildTrophyShelf();
            if (onDismiss != null) onDismiss.run();
        });
        dlg.show();
    }

    /** 点击 CG 弹出默认横屏 90° 满屏 Hi-Bit 像素影院灯箱（把手机横过来即可全屏欣赏 426×240 锐利像素 CG）。 */
    private void showFullscreenCgDialog(final String title, final Bitmap bmp, final int accent) {
        if (bmp == null || bmp.isRecycled() || isFinishing()) return;
        final boolean[] rot = { true };
        final boolean[] showBar = { true };

        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(0xFA06040D);

        final View canvasView = new View(this) {
            private final Paint bp = new Paint();
            private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final RectF dst = new RectF();
            {
                bp.setAntiAlias(false);
                bp.setFilterBitmap(false);
                bp.setDither(false);
                Typeface tf = UiTheme.pixelTypeface(getContext());
                if (tf != null) tp.setTypeface(tf);
            }
            @Override protected void onDraw(Canvas c) {
                int w = getWidth(), h = getHeight();
                if (w <= 0 || h <= 0 || bmp.isRecycled()) return;
                c.save();
                float effW = rot[0] ? h : w;
                float effH = rot[0] ? w : h;
                if (rot[0]) {
                    c.translate(w / 2f, h / 2f);
                    c.rotate(90f);
                    c.translate(-effW / 2f, -effH / 2f);
                }
                float pad = dp(6);
                float sc = Math.min((effW - pad * 2f) / bmp.getWidth(), (effH - pad * 2f) / bmp.getHeight());
                float dw = bmp.getWidth() * sc, dh = bmp.getHeight() * sc;
                dst.set((effW - dw) * 0.5f, (effH - dh) * 0.5f, (effW + dw) * 0.5f, (effH + dh) * 0.5f);
                c.drawBitmap(bmp, null, dst, bp);
                if (showBar[0]) {
                    float bh = dp(40);
                    bg.setColor(0xB4080614);
                    c.drawRect(0, effH - bh, effW, effH, bg);
                    bg.setColor(accent);
                    c.drawRect(0, effH - bh, effW, effH - bh + dp(2), bg);
                    tp.setTextSize(dp(12));
                    tp.setColor(0xFFFFD166);
                    c.drawText("✦ " + title + " · 横屏像素原画（轻点画面隐字）", dp(16), effH - dp(13), tp);
                }
                c.restore();
            }
        };
        canvasView.setOnClickListener(v -> { showBar[0] = !showBar[0]; canvasView.invalidate(); });
        wrap.addView(canvasView, new FrameLayout.LayoutParams(-1, -1));

        final android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);

        LinearLayout ctrl = new LinearLayout(this);
        ctrl.setOrientation(LinearLayout.VERTICAL);

        TextView closeBtn = new TextView(this);
        closeBtn.setText("✕");
        closeBtn.setTextSize(16f);
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setTextColor(0xFFFFE4F2);
        UiTheme.applyTypeface(closeBtn, sp, true);
        closeBtn.setBackground(PixelArt.pixelCard(this, sp, 0xCC24143D, accent, 0));
        closeBtn.setOnClickListener(v -> d.dismiss());
        ctrl.addView(closeBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));

        TextView rotBtn = new TextView(this);
        rotBtn.setText("⟳");
        rotBtn.setTextSize(16f);
        rotBtn.setGravity(Gravity.CENTER);
        rotBtn.setTextColor(0xFF9AF6E6);
        UiTheme.applyTypeface(rotBtn, sp, true);
        rotBtn.setBackground(PixelArt.pixelCard(this, sp, 0xCC141B34, 0xFF5EEAD4, 0));
        rotBtn.setOnClickListener(v -> { rot[0] = !rot[0]; canvasView.invalidate(); });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(40), dp(40));
        rlp.setMargins(0, dp(8), 0, 0);
        ctrl.addView(rotBtn, rlp);

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        clp.setMargins(0, dp(24), dp(12), 0);
        wrap.addView(ctrl, clp);

        d.setContentView(wrap);
        if (d.getWindow() != null) {
            d.getWindow().setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT);
        }
        d.show();
    }

    // =========================================================================
    // 画面切换与返回栈管理
    // =========================================================================

    private void showScreen(int next) {
        screen = next;
        refreshBestLabels();
        rebuildTrophyShelf();

        boolean inHall = (next == SCREEN_HALL);
        if (hallView != null) hallView.setVisibility(inHall ? View.VISIBLE : View.GONE);
        if (hallMarquee != null) hallMarquee.setActive(inHall);
        if (thunderPoster != null) thunderPoster.setActive(inHall);
        if (westernPoster != null) westernPoster.setActive(inHall);

        if (diffView != null) diffView.setVisibility(next == SCREEN_WESTERN_DIFF ? View.VISIBLE : View.GONE);

        if (next == SCREEN_THUNDER) {
            ensureThunderView();
            game.setVisibility(View.VISIBLE);
            game.reset();
            game.post(game::requestFocus);
            refreshShipButtons();
        } else if (game != null) {
            if (!game.isOver() && game.score() > 0) {
                ShooterStore.submit(this, game.score());
            }
            game.setVisibility(View.GONE);
        }

        if (next == SCREEN_WESTERN) {
            ensureWesternView();
            dodge.setVisibility(View.VISIBLE);
            dodge.setPaused(false);
            dodge.start(westernDifficulty);
        } else if (dodge != null) {
            dodge.setPaused(true);
            dodge.setVisibility(View.GONE);
        }

        shipRowView.setVisibility(next == SCREEN_THUNDER ? View.VISIBLE : View.GONE);

        switch (next) {
            case SCREEN_HALL:
                topTitle.setText("街机模式");
                topBadge.setText("ARCADE // HALL");
                bestLine.setText("2 CABINETS");
                tipView.setText("点击任意机台启动游戏 · 解锁成就后可在下方纪念馆随时重温 CG");
                break;
            case SCREEN_WESTERN_DIFF:
                topTitle.setText("西方Project");
                topBadge.setText("DIFFICULTY");
                bestLine.setText("BEST " + ShooterStore.bestDodge(this));
                tipView.setText("选择难度迎战 BOSS 猫若依 · 通关 LUNATIC 解锁胜利对话与 CG");
                break;
            case SCREEN_THUNDER:
                topTitle.setText("雷霆战机");
                topBadge.setText("THUNDER // STG");
                bestLine.setText("BEST " + ShooterStore.best(this));
                tipView.setText("拖动操控 · 擦弹触发子弹时间 · 破 10,000 分落幕解锁王牌 CG");
                break;
            case SCREEN_WESTERN:
                topTitle.setText("西方Project");
                topBadge.setText(ShooterDodgeView.difficultyTag(westernDifficulty));
                bestLine.setText("BEST " + ShooterStore.bestDodge(this));
                tipView.setText("拖动若离躲避弹幕 · 中心红白点为判定点 · 擦弹触发 2s 子弹时间");
                break;
            default:
                break;
        }
    }

    private void ensureThunderView() {
        if (game != null) return;
        game = new ShooterView(this, ShooterStore.best(this), (score, best, newRecord) -> {
            if (newRecord) ShooterStore.submit(this, score);
            bestLine.setText("BEST " + Math.max(best, ShooterStore.best(this))
                    + (newRecord ? " ★" : ""));
            // 战机打到 10,000 分后再死：可重复触发成就 + 战后对话 + 像素 CG！（略等 2.2s 让战败小动画播完）
            if (score >= 10000) {
                boolean unlockedNow = DevCatMeta.tryUnlockAchievement(this, DevCatMeta.ACH_THUNDER_10K) != null;
                final int finalSc = score;
                mainHandler.postDelayed(() -> {
                    if (!isFinishing() && screen == SCREEN_THUNDER) {
                        showThunder10kStoryAndCg(finalSc, unlockedNow);
                    }
                }, 2200L);
            }
        });
        stageHost.addView(game, new FrameLayout.LayoutParams(-1, -1));
    }

    private void ensureWesternView() {
        if (dodge != null) return;
        dodge = new ShooterDodgeView(this, ShooterStore.bestDodge(this), (score, secs, grazes, newRecord) -> {
            if (newRecord) ShooterStore.submitDodge(this, score);
            bestLine.setText("BEST " + Math.max(score, ShooterStore.bestDodge(this))
                    + (newRecord ? " ★" : ""));
        });
        dodge.setOnLunaticClearListener((score, secs, grazes, captured, newRecord) -> {
            if (newRecord) ShooterStore.submitDodge(this, score);
            bestLine.setText("BEST " + Math.max(score, ShooterStore.bestDodge(this)) + " ★");
            boolean unlockedNow = DevCatMeta.tryUnlockAchievement(this, DevCatMeta.ACH_WESTERN_LUNATIC) != null;
            showWesternLunaticStoryAndCg(score, secs, grazes, captured, unlockedNow, () -> {
                if (dodge != null && screen == SCREEN_WESTERN) {
                    dodge.setPaused(false);
                }
            });
        });
        stageHost.addView(dodge, new FrameLayout.LayoutParams(-1, -1));
    }

    private void refreshBestLabels() {
        int tb = ShooterStore.best(this);
        int wb = ShooterStore.bestDodge(this);
        if (hallThunderBest != null) {
            hallThunderBest.setText("★ BEST " + tb);
        }
        if (hallWesternBest != null) {
            hallWesternBest.setText("★ BEST " + wb);
        }
        if (diffWesternBest != null) {
            diffWesternBest.setText("★ 当前最高分：BEST " + wb);
        }
    }

    private void handleStepBack() {
        if (screen == SCREEN_WESTERN) {
            showScreen(SCREEN_WESTERN_DIFF);
        } else if (screen == SCREEN_WESTERN_DIFF || screen == SCREEN_THUNDER) {
            showScreen(SCREEN_HALL);
        } else {
            finish();
        }
    }

    @Override public void onBackPressed() {
        handleStepBack();
    }

    private Button buildShipButton(String label, final int ship) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setTextSize(sp.metaSize);
        b.setPadding(dp(6), 0, dp(6), 0);
        UiTheme.applyTypeface(b, sp, true);
        b.setOnClickListener(v -> {
            if (game != null) {
                game.setShipType(ship);
                refreshShipButtons();
            }
        });
        return b;
    }

    private void refreshShipButtons() {
        if (game == null) return;
        boolean cat = (game.shipType() == ShooterView.SHIP_CAT);
        styleShipButton(btnCat, cat, 0xFFB48CFF);
        styleShipButton(btnWhale, !cat, 0xFF60A5FA);
    }

    private void styleShipButton(Button b, boolean selected, int accent) {
        if (b == null) return;
        b.setTextColor(selected ? 0xFFF5F3FF : sp.textMuted);
        int bg = selected ? SkinPack.withAlpha(accent, 0x3A) : sp.inset();
        int border = selected ? accent : sp.borderStrong();
        b.setBackground(PixelArt.pixelButton(this, sp, bg, border,
                SkinPack.withAlpha(accent, 0x55), sp.neutralPressed(), true));
    }

    @Override protected void onPause() {
        super.onPause();
        if (game != null && screen == SCREEN_THUNDER && !game.isOver()) {
            ShooterStore.submit(this, game.score());
        }
        if (dodge != null) dodge.setPaused(true);
        if (hallMarquee != null) hallMarquee.setActive(false);
        if (thunderPoster != null) thunderPoster.setActive(false);
        if (westernPoster != null) westernPoster.setActive(false);
    }

    @Override protected void onResume() {
        super.onResume();
        if (dodge != null && screen == SCREEN_WESTERN) {
            dodge.setPaused(false);
        }
        boolean inHall = (screen == SCREEN_HALL);
        if (hallMarquee != null) hallMarquee.setActive(inHall);
        if (thunderPoster != null) thunderPoster.setActive(inHall);
        if (westernPoster != null) westernPoster.setActive(inHall);
        rebuildTrophyShelf();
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

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    // =========================================================================
    // 街机大厅三块动态微像素海报画布（彻底告别单调纯文字框！）
    // =========================================================================

    /** 1. 顶部赛博街机霓虹门牌（流动星空 + 透视网格 + 闪烁 INSERT COIN + 成就计数）。 */
    private static final class ArcadeMarqueeView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean active = true;
        private int unlocked = 0, total = 2;

        ArcadeMarqueeView(Context ctx) {
            super(ctx);
            Typeface tf = UiTheme.pixelTypeface(ctx);
            if (tf != null) p.setTypeface(tf);
            lp.setStyle(Paint.Style.STROKE);
            lp.setStrokeWidth(1.5f);
        }

        void setTrophyCount(int u, int t) { unlocked = u; total = t; invalidate(); }
        void setActive(boolean a) { active = a; if (a) postInvalidateOnAnimation(); }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            long now = SystemClock.uptimeMillis();

            p.setColor(0xFF0E0A22);
            c.drawRect(0, 0, w, h, p);

            // 霓虹透视底格
            lp.setColor(0x337CF2D8);
            float gy = h * 0.62f;
            c.drawLine(0, gy, w, gy, lp);
            c.drawLine(0, h * 0.80f, w, h * 0.80f, lp);
            float shift = ((now * 0.04f) % 48f);
            for (float x = -48f + shift; x < w + 48f; x += 48f) {
                c.drawLine(x, gy, x + (x - w / 2f) * 0.45f, h, lp);
            }

            // 闪烁像素星尘
            for (int i = 0; i < 22; i++) {
                float sx = (i * 137L + now / 50) % w;
                float sy = (i * 41L) % (int) (h * 0.6f);
                p.setColor((i % 2 == 0) ? 0xAA7CF2D8 : 0xAAFF6B9A);
                c.drawRect(sx, sy, sx + 4, sy + 4, p);
            }

            // 扫描霓虹光束
            float scanX = (now * 0.22f) % (w + 180f) - 90f;
            p.setColor(0x207CF2D8);
            c.drawRect(scanX, 0, scanX + 70f, h, p);

            // 主标题
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(34f);
            p.setColor(0xFF7CF2D8);
            c.drawText("★ MEMO_WHALE ARCADE ★", w / 2f + 2f, h * 0.46f + 2f, p);
            p.setColor(0xFFFFFFFF);
            c.drawText("★ MEMO_WHALE ARCADE ★", w / 2f, h * 0.46f, p);

            // 副标题 + 闪烁 INSERT COIN + 成就数
            boolean blink = ((now / 520L) % 2 == 0);
            p.setTextSize(20f);
            p.setColor(blink ? 0xFFFFD166 : 0xFFFF6B9A);
            c.drawText("▸ INSERT COIN  ·  🏆 成就 " + unlocked + "/" + total + " ◂", w / 2f, h * 0.84f, p);
            p.setTextAlign(Paint.Align.LEFT);

            if (active) postInvalidateOnAnimation();
        }
    }

    /** 2. 雷霆战机实时空战海报画布（双战机疾驰＋激光齐射＋404大魔王压境剪影）。 */
    private static final class ThunderPosterView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bp = new Paint();
        private final RectF rc = new RectF();
        private final Bitmap iconBmp;
        private boolean active = true;

        ThunderPosterView(Context ctx) {
            super(ctx);
            bp.setAntiAlias(false);
            bp.setFilterBitmap(false);
            Typeface tf = UiTheme.pixelTypeface(ctx);
            if (tf != null) p.setTypeface(tf);
            iconBmp = loadNoDpiBitmap(ctx, "os_icon_shooter");
        }

        void setActive(boolean a) { active = a; if (a) postInvalidateOnAnimation(); }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            long now = SystemClock.uptimeMillis();

            // 深空背景＋高速星轨
            p.setColor(0xFF0A081C);
            c.drawRect(0, 0, w, h, p);
            for (int i = 0; i < 32; i++) {
                float sx = ((i * 97L + (now / (i % 2 == 0 ? 12 : 24))) % w);
                float sy = (i * 53L) % h;
                p.setColor(i % 3 == 0 ? 0x887CF2D8 : 0x55B48CFF);
                c.drawRect(w - sx, sy, w - sx + (i % 2 == 0 ? 18 : 8), sy + 3, p);
            }

            // 右侧压境的 404 OVERLORD 邪恶大 BOSS 像素剪影
            float bx = w * 0.78f;
            float by = h * 0.50f + (float) Math.sin(now * 0.004) * 8f;
            p.setColor(0x33FF3D67);
            c.drawCircle(bx, by, 78f, p);
            p.setColor(0xFF2D164A);
            c.drawRect(bx - 56, by - 36, bx + 56, by + 36, p);
            p.setColor(0xFF8B5CF6);
            c.drawRect(bx - 64, by - 14, bx + 64, by + 14, p);
            p.setColor(0xFFFF3D67);
            c.drawRect(bx - 28, by - 10, bx - 10, by + 4, p);
            c.drawRect(bx + 10, by - 10, bx + 28, by + 4, p);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(17f);
            p.setColor(0xFFFFD166);
            c.drawText("404 OVERLORD", bx, by + 56f, p);

            // 左侧疾驰的紫猫/蓝鲸双战机＋霓虹激光束
            float fx = w * 0.20f;
            float fy = h * 0.52f + (float) Math.sin(now * 0.006) * 10f;
            for (int k = 0; k < 4; k++) {
                float lx = fx + 52f + ((now * 0.35f + k * 90f) % (w * 0.45f));
                p.setColor(k % 2 == 0 ? 0xFF7CF2D8 : 0xFF60A5FA);
                c.drawRect(lx, fy - 12, lx + 28, fy - 6, p);
                c.drawRect(lx + 14, fy + 8, lx + 42, fy + 14, p);
            }
            if (iconBmp != null) {
                c.save();
                c.rotate(90f, fx, fy);
                rc.set(fx - 48, fy - 48, fx + 48, fy + 48);
                c.drawBitmap(iconBmp, null, rc, bp);
                c.restore();
            }

            // 左上角复古机台标签
            p.setTextAlign(Paint.Align.LEFT);
            p.setTextSize(18f);
            p.setColor(0xFF7CF2D8);
            c.drawText("STAGE 01 // THUNDER FIGHTER", 16f, 30f, p);

            if (active) postInvalidateOnAnimation();
        }
    }

    /** 3. 西方Project 实时东方风对阵海报（MOSS 鲸若离 VS MOSS 施法猫若依 + 旋转八芒阵 + 漫天米粒弹）。 */
    private static final class WesternPosterView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint spPaint = new Paint();
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rc = new RectF();
        private final Bitmap bmpRuoli;
        private final Bitmap bmpRuoyi;
        private boolean active = true;

        WesternPosterView(Context ctx) {
            super(ctx);
            spPaint.setAntiAlias(false);
            spPaint.setFilterBitmap(false);
            ring.setStyle(Paint.Style.STROKE);
            Typeface tf = UiTheme.pixelTypeface(ctx);
            if (tf != null) p.setTypeface(tf);
            Bitmap r1 = loadNoDpiBitmap(ctx, "seat_deepseek_idle_opt");
            bmpRuoli = (r1 != null) ? r1 : loadNoDpiBitmap(ctx, "western_ruoli_idle_0");
            Bitmap r2 = loadNoDpiBitmap(ctx, "western_ruoyi_cast");
            bmpRuoyi = (r2 != null) ? r2 : loadNoDpiBitmap(ctx, "seat_ruoyi_idle_opt");
        }

        void setActive(boolean a) { active = a; if (a) postInvalidateOnAnimation(); }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            long now = SystemClock.uptimeMillis();

            // 东方绯紫幻想夜空背景
            p.setColor(0xFF150A28);
            c.drawRect(0, 0, w, h, p);
            p.setColor(0x2838BDF8);
            c.drawRect(0, 0, w * 0.46f, h, p);
            p.setColor(0x28FF4D6D);
            c.drawRect(w * 0.54f, 0, w, h, p);

            // 中央旋转八芒魔法阵
            float mx = w * 0.5f, my = h * 0.52f;
            c.save();
            c.translate(mx, my);
            c.rotate((now * 0.03f) % 360f);
            ring.setStrokeWidth(2.5f);
            ring.setColor(0x66FFD166);
            c.drawCircle(0, 0, h * 0.40f, ring);
            float sq = h * 0.27f;
            c.drawRect(-sq, -sq, sq, sq, ring);
            c.rotate(45f);
            c.drawRect(-sq, -sq, sq, sq, ring);
            c.restore();

            // 飘舞的东方米粒弹光点
            for (int i = 0; i < 14; i++) {
                double a = (now * 0.0014) + i * (Math.PI * 2 / 14);
                float dist = h * 0.34f + (i % 2) * 26f;
                float bx = mx + (float) Math.cos(a) * dist * 1.4f;
                float by = my + (float) Math.sin(a) * dist * 0.72f;
                p.setColor(i % 2 == 0 ? 0xFFFF6B9A : 0xFF7CF2D8);
                c.drawCircle(bx, by, 7f, p);
                p.setColor(0xFFFFFFFF);
                c.drawCircle(bx, by, 3.5f, p);
            }

            // 左侧：鲸若离 MOSS 精灵
            float bob1 = (float) Math.sin(now * 0.005) * 6f;
            float sz = Math.min(h * 0.92f, w * 0.36f);
            if (bmpRuoli != null) {
                float lx = w * 0.22f;
                float ly = h * 0.52f + bob1;
                rc.set(lx - sz * 0.5f, ly - sz * 0.5f, lx + sz * 0.5f, ly + sz * 0.5f);
                c.drawBitmap(bmpRuoli, null, rc, spPaint);
            }

            // 右侧：BOSS 猫若依 MOSS 施法精灵
            float bob2 = (float) Math.sin(now * 0.005 + 2.2) * 6f;
            if (bmpRuoyi != null) {
                float rx = w * 0.78f;
                float ry = h * 0.52f + bob2;
                rc.set(rx - sz * 0.52f, ry - sz * 0.52f, rx + sz * 0.52f, ry + sz * 0.52f);
                c.drawBitmap(bmpRuoyi, null, rc, spPaint);
            }

            // 中央霓虹 VS 徽章 + 双方名牌
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(42f);
            p.setColor(0xFFFF4D6D);
            c.drawText("VS", mx + 3f, my + 16f, p);
            p.setColor(0xFFFFD166);
            c.drawText("VS", mx, my + 13f, p);

            p.setTextSize(17f);
            p.setColor(0xFF7CF2D8);
            c.drawText("自机 · 鲸若离", w * 0.22f, h - 14f, p);
            p.setColor(0xFFFF6B9A);
            c.drawText("BOSS · 猫若依", w * 0.78f, h - 14f, p);
            p.setTextAlign(Paint.Align.LEFT);

            if (active) postInvalidateOnAnimation();
        }
    }
}
