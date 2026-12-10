package com.ryuulee.memowhale;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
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
import com.ryuulee.memowhale.ui.SkinLoader;
import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiComponents;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** 我的：银狼 LV.999 赛博像素控制台 · 选开哪几个 AI。全部存在本机，不上传。 */
public class MineActivity extends Activity {

    private static final int REQ_SKIN_PICK = 301;
    private static final String TAG_SKIN = "SkinQA";
    private static final String ACTION_SKIN_QA = "com.ryuulee.memowhale.ACTION_SKIN_QA";

    private final BroadcastReceiver skinQaReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            handleSkinIntent(intent);
        }
    };
    private boolean skinQaRegistered;

    private LinearLayout aiRow;
    private LinearLayout directRowsBox;
    private PixelArt.DirectPanelBackdropView directBackdrop;
    private PixelArt.DirectFooterMeterView directMeter;
    private TextView directSummary;
    private Button testAllBtn;
    private FrameLayout probeHost;
    private boolean probeBusy;
    private boolean probeAllActive;
    private String probeActiveKey;
    private final java.util.Map<String, DirectRowHolder> directHolders = new java.util.LinkedHashMap<>();
    private final java.util.Map<String, String> probeMsg = new java.util.HashMap<>();
    private final java.util.Map<String, Integer> probeTone = new java.util.HashMap<>();
    private String lastSummaryText = "上次结果：尚未测试";
    private LinearLayout webRow;

    private static final class DirectRowHolder {
        final String key;
        final PixelArt.DirectRowStreamView stream;
        final TextView badgeTv;
        final TextView msgTv;
        final Button testBtn;
        DirectRowHolder(String key, PixelArt.DirectRowStreamView stream,
                        TextView badgeTv, TextView msgTv, Button testBtn) {
            this.key = key;
            this.stream = stream;
            this.badgeTv = badgeTv;
            this.msgTv = msgTv;
            this.testBtn = testBtn;
        }
    }
    private LinearLayout builtInSkinRow;
    private LinearLayout skinListBox;
    private TextView hint;
    private TextView skinCurrent;
    private TextView skinStatus;
    private PixelArt.PixelGaugeView onlineGauge;
    private TextView onlineStat;
    private LinearLayout powerSaveCard;
    private TextView powerSavePill;
    private TextView powerSaveDesc;
    private boolean inFakeOtherworld = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (RuoyiTakeover.isActive(this)) {
            inFakeOtherworld = true;
            setContentView(OtherworldFakePages.buildFakeMine(this));
            PixelTransition.playIfNeeded(this);
            return;
        }
        SkinPack sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);

        FrameLayout root = new FrameLayout(this);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));
        if (sp.ambientGlow && sp.ambientGlowAlpha > 0) {
            root.addView(new PixelArt.AmbientNeonGlowView(this, sp),
                    new FrameLayout.LayoutParams(-1, -1));
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // ---- 顶栏（走 UiDrawables 工厂，支持 bar_top.png 覆写与 pixel/flat 双模式）----
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(sp.spaceLg), dp(14), dp(14), dp(sp.spaceLg));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        PixelArt.PixelSpriteView spark = new PixelArt.PixelSpriteView(this, PixelArt.SPRITE_SPARK, 2, 0, sp);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(-2, -2);
        spLp.setMargins(0, 0, dp(sp.spaceSm), 0);
        bar.addView(spark, spLp);

        TextView title = new TextView(this);
        title.setText("我的");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 4);
        bar.addView(title);

        TextView badge = UiComponents.tutorialBadge(this, sp, TutorialActivity.PAGE_MINE, sp.accentAlt);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.setMargins(dp(8), 0, 0, 0);
        bar.addView(badge, blp);

        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));

        if (sp.isPixelMode()) {
            PixelArt.PixelSpriteView padIcon = new PixelArt.PixelSpriteView(this, PixelArt.SPRITE_GAMEPAD, 2, 0, sp);
            bar.addView(padIcon);
        }

        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sc = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(14), dp(14), dp(22));

        // ---- Hero 玩家像素状态窗（随皮肤切换专属徽标与名称）----
        boolean isHydroponic = SkinLoader.BUILTIN_HYDROPONIC.equals(sp.id);
        boolean isWildLotus = SkinLoader.BUILTIN_WILD_LOTUS.equals(sp.id);
        String heroHeader = isHydroponic ? "HYDROPONIC // 旭日清雅"
                : (isWildLotus ? "WILD_LOTUS // 圣马克野荷" : "PLAYER_DECK.EXE");
        LinearLayout heroWin = createPixelWindow(sp,
                PixelArt.SPRITE_SPARK, heroHeader,
                sp.surface, sp.accent, sp.pixelShadow(), sp.softTint(sp.accent), false);
        LinearLayout heroBody = new LinearLayout(this);
        heroBody.setOrientation(LinearLayout.HORIZONTAL);
        heroBody.setGravity(Gravity.CENTER_VERTICAL);
        heroBody.setPadding(dp(sp.spaceMd), dp(sp.spaceMd), dp(sp.spaceMd), dp(sp.spaceMd));

        // 左侧头像框：皮肤提供 avatar_deck.png（如水栽竹竹枝 / 野荷莲花）时优先显示，否则默认 8-bit 像素鲸鱼
        FrameLayout avatarBox = new FrameLayout(this);
        avatarBox.setBackground(PixelArt.pixelTag(this, sp, sp.inset(), sp.accentAlt));
        avatarBox.setPadding(dp(sp.spaceSm), dp(sp.spaceSm), dp(sp.spaceSm), dp(sp.spaceSm));
        android.graphics.Bitmap deckAvatar = sp.getBitmap("avatar_deck");
        if (deckAvatar != null) {
            ImageView avIv = new ImageView(this);
            avIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            avIv.setImageBitmap(deckAvatar);
            avatarBox.addView(avIv, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER));
        } else {
            PixelArt.PixelSpriteView whale = new PixelArt.PixelSpriteView(this, PixelArt.SPRITE_NEON_WHALE, 3, 0, sp);
            avatarBox.addView(whale, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        }
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(-2, -2);
        avLp.setMargins(0, 0, dp(14), 0);
        heroBody.addView(avatarBox, avLp);

        // 右侧：标题与系列徽章 + 分格能量槽 + 状态读数
        LinearLayout heroInfo = new LinearLayout(this);
        heroInfo.setOrientation(LinearLayout.VERTICAL);

        LinearLayout lvRow = new LinearLayout(this);
        lvRow.setOrientation(LinearLayout.HORIZONTAL);
        lvRow.setGravity(Gravity.CENTER_VERTICAL);
        if (isHydroponic || isWildLotus) {
            TextView deckTitle = new TextView(this);
            deckTitle.setText(isHydroponic ? "水栽竹" : "野荷");
            deckTitle.setTextSize(sp.titleSize + 5f);
            UiTheme.applyTypeface(deckTitle, sp, true);
            deckTitle.setTextColor(sp.text);
            lvRow.addView(deckTitle);

            int tagCol = isHydroponic ? sp.accent : sp.accentAlt;
            TextView roleTag = UiComponents.techBadge(this, sp, isHydroponic ? "旭日收藏" : "圣马克",
                    tagCol, sp.softTint(tagCol), tagCol);
            LinearLayout.LayoutParams rtLp = new LinearLayout.LayoutParams(-2, -2);
            rtLp.setMargins(dp(10), 0, 0, 0);
            lvRow.addView(roleTag, rtLp);
        } else {
            PixelArt.PixelTextView lvPixel = new PixelArt.PixelTextView(
                    this, "LV.999", 3, sp.text, sp.accentAlt, sp.accentPink);
            lvRow.addView(lvPixel);

            TextView roleTag = UiComponents.techBadge(this, sp, "NEON",
                    sp.accentPink, sp.softTint(sp.accentPink), sp.accentPink);
            LinearLayout.LayoutParams rtLp = new LinearLayout.LayoutParams(-2, -2);
            rtLp.setMargins(dp(10), 0, 0, 0);
            lvRow.addView(roleTag, rtLp);
        }
        heroInfo.addView(lvRow);

        onlineStat = new TextView(this);
        onlineStat.setText("AI_ONLINE // 0/6");
        onlineStat.setTextSize(Math.max(10f, sp.metaSize - 1f));
        UiTheme.applyTypeface(onlineStat, UiTheme.current(), true);
        onlineStat.setTextColor(sp.ok);
        onlineStat.setPadding(0, dp(sp.spaceSm), 0, dp(sp.spaceXs));
        heroInfo.addView(onlineStat);

        onlineGauge = new PixelArt.PixelGaugeView(this, sp);
        heroInfo.addView(onlineGauge, new LinearLayout.LayoutParams(-1, dp(16)));

        heroBody.addView(heroInfo, new LinearLayout.LayoutParams(0, -2, 1));
        heroWin.addView(heroBody, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(-1, -2);
        heroLp.setMargins(0, 0, 0, dp(14));
        box.addView(heroWin, heroLp);

        // ---- 窗口 1：AI 卡带插槽（选中态 = 像素游戏无敌星彩虹流动边框！）----
        LinearLayout aiWin = createPixelWindow(sp,
                PixelArt.SPRITE_CHIP, "AI_SLOTS.SYS // 用哪几个 AI",
                sp.surface, sp.accentAlt, sp.pixelShadow(), sp.softTint(sp.accentAlt), false);
        LinearLayout aiContent = new LinearLayout(this);
        aiContent.setOrientation(LinearLayout.VERTICAL);
        aiContent.setPadding(dp(sp.spaceMd), dp(10), dp(sp.spaceMd), dp(sp.spaceMd));

        TextView sub = new TextView(this);
        sub.setText("点一下插拔卡带，长按重登。至少留一个，条目页用开着的第一个。");
        sub.setTextSize(sp.metaSize);
        sub.setLineSpacing(dp(2), 1.15f);
        sub.setTextColor(sp.textSecondary());
        UiTheme.applyTypeface(sub, sp, false);
        sub.setPadding(0, 0, 0, dp(10));
        aiContent.addView(sub);

        aiRow = new LinearLayout(this);
        aiRow.setOrientation(LinearLayout.VERTICAL);
        aiContent.addView(aiRow);

        hint = new TextView(this);
        hint.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(hint, UiTheme.current(), false);
        hint.setLineSpacing(dp(2), 1.18f);
        hint.setTextColor(sp.ok);
        hint.setPadding(0, dp(10), 0, 0);
        aiContent.addView(hint);

        aiWin.addView(aiContent, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams aiWinLp = new LinearLayout.LayoutParams(-1, -2);
        aiWinLp.setMargins(0, 0, 0, dp(14));
        box.addView(aiWin, aiWinLp);

        // ---- 窗口 2：六家直连状态台（保留黑客终端风外框，数据全部委托 DirectStatus / DirectProbe）----
        int termInk = SkinPack.blend(sp.ok, sp.text, 0.25f);
        int termDim = SkinPack.blend(sp.ok, sp.textMuted, 0.55f);
        int termBoxBg = SkinPack.blend(sp.page, sp.ok, 0.08f);
        int termBoxBorder = SkinPack.blend(sp.border, sp.ok, 0.40f);

        LinearLayout dirWin = new LinearLayout(this);
        dirWin.setOrientation(LinearLayout.VERTICAL);
        dirWin.setBackground(PixelArt.hackerTerminalWindow(this, sp));
        dirWin.setPadding(dp(2), dp(2), dp(6), dp(6));

        LinearLayout dirHeader = new LinearLayout(this);
        dirHeader.setOrientation(LinearLayout.HORIZONTAL);
        dirHeader.setGravity(Gravity.CENTER_VERTICAL);
        dirHeader.setPadding(dp(sp.spaceSm), 0, dp(52), 0);
        PixelArt.PixelSpriteView chipIcon = new PixelArt.PixelSpriteView(this, PixelArt.SPRITE_CHIP, 2, 0, sp);
        LinearLayout.LayoutParams wiLp = new LinearLayout.LayoutParams(-2, -2);
        wiLp.setMargins(0, 0, dp(7), 0);
        dirHeader.addView(chipIcon, wiLp);
        TextView dirTitle = new TextView(this);
        dirTitle.setText("DIRECT.STATUS // 直连状态");
        dirTitle.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(dirTitle, UiTheme.current(), true);
        dirTitle.setTextColor(sp.ok);
        dirTitle.setShadowLayer(0.5f, dp(1), dp(1), sp.pixelShadow());
        dirTitle.setSingleLine(true);
        dirHeader.addView(dirTitle, new LinearLayout.LayoutParams(0, -2, 1));
        dirWin.addView(dirHeader, new LinearLayout.LayoutParams(-1, dp(28)));

        FrameLayout dirBodyWrap = new FrameLayout(this);
        directBackdrop = new PixelArt.DirectPanelBackdropView(this, sp);
        dirBodyWrap.addView(directBackdrop, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout dirContent = new LinearLayout(this);
        dirContent.setOrientation(LinearLayout.VERTICAL);
        dirContent.setPadding(dp(sp.spaceMd), dp(10), dp(sp.spaceMd), dp(sp.spaceMd));

        FrameLayout cmdBannerWrap = new FrameLayout(this);
        cmdBannerWrap.setBackground(PixelArt.pixelTag(this, sp, termBoxBg, termBoxBorder));
        cmdBannerWrap.setPadding(dp(10), dp(sp.spaceSm), dp(10), dp(sp.spaceSm));

        TextView cmdBanner = new TextView(this);
        cmdBanner.setText("root@punklorde:~# ./direct --status\n"
                + "[+] 轻量通道自检 · 仅验登录态与连接，不发消息不烧额度\n"
                + "[i] 会议进行中将锁定测试，避免抢占同一家实例");
        cmdBanner.setTextSize(Math.max(10f, sp.metaSize - 0.5f));
        UiTheme.applyTypeface(cmdBanner, UiTheme.current(), false);
        cmdBanner.setLineSpacing(dp(2), 1.22f);
        cmdBanner.setTextColor(termInk);
        cmdBannerWrap.addView(cmdBanner, new FrameLayout.LayoutParams(-1, -2));

        PixelArt.DirectBannerDecorView bannerDecor = new PixelArt.DirectBannerDecorView(this, sp);
        FrameLayout.LayoutParams bdLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        cmdBannerWrap.addView(bannerDecor, bdLp);

        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(-1, -2);
        cbLp.setMargins(0, 0, 0, dp(10));
        dirContent.addView(cmdBannerWrap, cbLp);

        directRowsBox = new LinearLayout(this);
        directRowsBox.setOrientation(LinearLayout.VERTICAL);
        dirContent.addView(directRowsBox, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout dirFoot = new LinearLayout(this);
        dirFoot.setOrientation(LinearLayout.HORIZONTAL);
        dirFoot.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams dfLp = new LinearLayout.LayoutParams(-1, -2);
        dfLp.setMargins(0, dp(8), 0, 0);

        testAllBtn = new Button(this);
        testAllBtn.setAllCaps(false);
        testAllBtn.setStateListAnimator(null);
        testAllBtn.setText("[ TEST ALL ]");
        testAllBtn.setTextSize(Math.max(10f, sp.metaSize - 0.5f));
        UiTheme.applyTypeface(testAllBtn, sp, true);
        testAllBtn.setPadding(dp(10), 0, dp(10), 0);
        testAllBtn.setOnClickListener(v -> runAllDirectProbes());
        LinearLayout.LayoutParams taLp = new LinearLayout.LayoutParams(-2, dp(36));
        taLp.setMargins(0, 0, dp(10), 0);
        dirFoot.addView(testAllBtn, taLp);

        directSummary = new TextView(this);
        directSummary.setText(lastSummaryText);
        directSummary.setTextSize(Math.max(10f, sp.metaSize - 1f));
        UiTheme.applyTypeface(directSummary, sp, false);
        directSummary.setTextColor(termDim);
        directSummary.setMaxLines(2);
        dirFoot.addView(directSummary, new LinearLayout.LayoutParams(0, -2, 1));

        directMeter = new PixelArt.DirectFooterMeterView(this, sp);
        LinearLayout.LayoutParams dmLp = new LinearLayout.LayoutParams(-2, -2);
        dmLp.setMargins(dp(8), 0, 0, 0);
        dirFoot.addView(directMeter, dmLp);
        dirContent.addView(dirFoot, dfLp);

        // 专供 DirectProbe 挂载临时 WebView 的极小不可见宿主（绝不挂在 root 上，防闪屏）
        probeHost = new FrameLayout(this);
        probeHost.setAlpha(0.01f);
        dirContent.addView(probeHost, new LinearLayout.LayoutParams(dp(1), dp(1)));

        dirBodyWrap.addView(dirContent, new FrameLayout.LayoutParams(-1, -2));
        dirWin.addView(dirBodyWrap, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams dirWinLp = new LinearLayout.LayoutParams(-1, -2);
        dirWinLp.setMargins(0, 0, 0, dp(14));
        box.addView(dirWin, dirWinLp);

        // ---- 窗口 3：街机传送门（每家 AI 专属 16-bit 像素横幅贴图按钮，全部经 UiDrawables 工厂加载）----
        LinearLayout webWin = createPixelWindow(sp,
                PixelArt.SPRITE_PORTAL, "WARP_GATE.EXE // 打开对话页",
                sp.surface, sp.accentPink, sp.pixelShadow(), sp.softTint(sp.accentPink), false);
        LinearLayout webContent = new LinearLayout(this);
        webContent.setOrientation(LinearLayout.VERTICAL);
        webContent.setPadding(dp(sp.spaceMd), dp(10), dp(sp.spaceMd), dp(sp.spaceMd));

        TextView webSub = new TextView(this);
        webSub.setText("点击任意 AI 像素卡带进入对话页 —— 人机验证、登录、直接聊天都在里面。");
        webSub.setTextSize(sp.metaSize);
        webSub.setTextColor(sp.textSecondary());
        UiTheme.applyTypeface(webSub, sp, false);
        webSub.setPadding(0, 0, 0, dp(10));
        webContent.addView(webSub);

        webRow = new LinearLayout(this);
        webRow.setOrientation(LinearLayout.VERTICAL);
        webContent.addView(webRow);

        webWin.addView(webContent, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams webWinLp = new LinearLayout.LayoutParams(-1, -2);
        webWinLp.setMargins(0, 0, 0, dp(14));
        box.addView(webWin, webWinLp);

        // ---- 窗口 4：皮肤管理（按最小契约接 SkinLoader，不自解 zip / 不自动应用导入包）----
        LinearLayout skinWin = createPixelWindow(sp,
                PixelArt.SPRITE_SPARK, "SKIN_PACK.SYS // 皮肤",
                sp.surface, sp.accent, sp.pixelShadow(), sp.softTint(sp.accent), false);
        LinearLayout skinContent = new LinearLayout(this);
        skinContent.setOrientation(LinearLayout.VERTICAL);
        skinContent.setPadding(dp(sp.spaceMd), dp(10), dp(sp.spaceMd), dp(sp.spaceMd));

        skinCurrent = new TextView(this);
        skinCurrent.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(skinCurrent, UiTheme.current(), true);
        skinCurrent.setTextColor(sp.accentAlt);
        skinCurrent.setPadding(0, 0, 0, dp(4));
        skinContent.addView(skinCurrent);

        skinStatus = new TextView(this);
        skinStatus.setText("支持 .mwhskin 皮肤包 · 先导入，再点「应用」切换");
        skinStatus.setTextSize(sp.metaSize);
        skinStatus.setLineSpacing(dp(2), 1.18f);
        skinStatus.setTextColor(sp.textSecondary());
        UiTheme.applyTypeface(skinStatus, sp, false);
        skinStatus.setBackground(PixelArt.pixelTag(this, sp, sp.inset(), sp.border));
        skinStatus.setPadding(dp(10), dp(sp.spaceSm), dp(10), dp(sp.spaceSm));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(-1, -2);
        stLp.setMargins(0, dp(4), 0, dp(10));
        skinContent.addView(skinStatus, stLp);

        TextView builtInHdr = new TextView(this);
        builtInHdr.setText("内置精选皮肤（点卡片一键切换）");
        builtInHdr.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(builtInHdr, sp, true);
        builtInHdr.setTextColor(sp.text);
        builtInHdr.setPadding(0, 0, 0, dp(6));
        skinContent.addView(builtInHdr);

        builtInSkinRow = new LinearLayout(this);
        builtInSkinRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams biLp = new LinearLayout.LayoutParams(-1, -2);
        biLp.setMargins(0, 0, 0, dp(12));
        skinContent.addView(builtInSkinRow, biLp);

        Button pickSkinBtn = new Button(this);
        pickSkinBtn.setAllCaps(false);
        pickSkinBtn.setStateListAnimator(null);
        pickSkinBtn.setTextSize(sp.bodySize - 1f);
        UiTheme.applyTypeface(pickSkinBtn, UiTheme.current(), true);
        pickSkinBtn.setText("[ 导入皮肤包 ]");
        pickSkinBtn.setTextColor(sp.onAccent);
        pickSkinBtn.setBackground(PixelArt.pixelButton(this, sp,
                sp.accent, sp.accentAlt, SkinPack.withAlpha(sp.accentAlt, 0x44),
                sp.buttonPressed(sp.accent), true));
        pickSkinBtn.setOnClickListener(v -> openSkinPicker());
        LinearLayout.LayoutParams psLp = new LinearLayout.LayoutParams(-1, dp(46));
        psLp.setMargins(0, 0, 0, dp(sp.spaceSm));
        skinContent.addView(pickSkinBtn, psLp);

        Button resetSkinBtn = new Button(this);
        resetSkinBtn.setAllCaps(false);
        resetSkinBtn.setStateListAnimator(null);
        resetSkinBtn.setTextSize(sp.bodySize - 1f);
        UiTheme.applyTypeface(resetSkinBtn, UiTheme.current(), true);
        resetSkinBtn.setText("[ 恢复默认皮肤 ]");
        resetSkinBtn.setTextColor(sp.text);
        resetSkinBtn.setBackground(PixelArt.pixelButton(this, sp,
                sp.inset(), sp.borderStrong(), SkinPack.withAlpha(sp.accent, 0x22),
                sp.neutralPressed(), true));
        resetSkinBtn.setOnClickListener(v -> {
            SkinLoader.Result r = SkinLoader.resetToDefault(MineActivity.this);
            showSkinMessage(r.message);
            Log.i(TAG_SKIN, "reset ok=" + r.ok + " msg=" + r.message + " cur=" + UiTheme.current().id);
            if (r.ok) recreate();
        });
        LinearLayout.LayoutParams rsLp = new LinearLayout.LayoutParams(-1, dp(44));
        rsLp.setMargins(0, 0, 0, dp(sp.spaceSm));
        skinContent.addView(resetSkinBtn, rsLp);

        Button guideSkinBtn = new Button(this);
        guideSkinBtn.setAllCaps(false);
        guideSkinBtn.setStateListAnimator(null);
        guideSkinBtn.setTextSize(sp.bodySize - 1f);
        UiTheme.applyTypeface(guideSkinBtn, UiTheme.current(), true);
        guideSkinBtn.setText("[ 📘 查看自制教程 ]");
        guideSkinBtn.setTextColor(sp.accentAlt);
        guideSkinBtn.setBackground(PixelArt.pixelButton(this, sp,
                sp.softTint(sp.accentAlt), sp.accentAlt, SkinPack.withAlpha(sp.accentAlt, 0x33),
                sp.neutralPressed(), true));
        guideSkinBtn.setOnClickListener(v -> startActivity(new Intent(MineActivity.this, CustomizeGuideActivity.class)));
        LinearLayout.LayoutParams gsLp = new LinearLayout.LayoutParams(-1, dp(44));
        gsLp.setMargins(0, 0, 0, dp(10));
        skinContent.addView(guideSkinBtn, gsLp);

        skinListBox = new LinearLayout(this);
        skinListBox.setOrientation(LinearLayout.VERTICAL);
        skinContent.addView(skinListBox, new LinearLayout.LayoutParams(-1, -2));

        skinWin.addView(skinContent, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(-1, -2);
        swLp.setMargins(0, 0, 0, dp(14));
        box.addView(skinWin, swLp);

        // ---- 窗口 5：C3 省电模式快捷双态开关（默认关闭 false，与软件信息页实时同步）----
        LinearLayout powerWin = createPixelWindow(sp,
                PixelArt.SPRITE_SPARK, "POWER_SAVE.SYS // 省电模式",
                sp.surface, sp.accentAlt, sp.pixelShadow(), sp.softTint(sp.accentAlt), false);
        powerSaveCard = new LinearLayout(this);
        powerSaveCard.setOrientation(LinearLayout.VERTICAL);
        powerSaveCard.setPadding(dp(sp.spaceMd), dp(10), dp(sp.spaceMd), dp(11));
        powerSaveCard.setClickable(true);

        LinearLayout pRow = new LinearLayout(this);
        pRow.setOrientation(LinearLayout.HORIZONTAL);
        pRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView pTitle = new TextView(this);
        pTitle.setText("⚡ 省电模式 · 减少动效");
        pTitle.setTextSize(13f);
        pTitle.setTextColor(sp.text);
        UiTheme.applyTypeface(pTitle, sp, true);
        pRow.addView(pTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        powerSavePill = new TextView(this);
        powerSavePill.setTextSize(11.5f);
        powerSavePill.setGravity(Gravity.CENTER);
        powerSavePill.setSingleLine(true);
        powerSavePill.setPadding(dp(10), dp(4), dp(10), dp(4));
        UiTheme.applyTypeface(powerSavePill, sp, true);
        pRow.addView(powerSavePill, new LinearLayout.LayoutParams(-2, -2));
        powerSaveCard.addView(pRow, new LinearLayout.LayoutParams(-1, -2));

        powerSaveDesc = new TextView(this);
        powerSaveDesc.setTextSize(11f);
        powerSaveDesc.setLineSpacing(dp(2), 1f);
        powerSaveDesc.setPadding(0, dp(6), 0, 0);
        UiTheme.applyTypeface(powerSaveDesc, sp, false);
        powerSaveCard.addView(powerSaveDesc, new LinearLayout.LayoutParams(-1, -2));

        powerSaveCard.setOnClickListener(v -> {
            boolean next = !Settings.reduceMotion(MineActivity.this);
            Settings.setReduceMotion(MineActivity.this, next);
            refreshPowerSaveUi();
            Toast.makeText(MineActivity.this,
                    next ? "已开启省电模式：切页与坐席不再播动效 ⚡" : "已关闭省电模式：恢复像素动效 ✨", Toast.LENGTH_SHORT).show();
        });
        powerWin.addView(powerSaveCard, new LinearLayout.LayoutParams(-1, -2));
        box.addView(powerWin, new LinearLayout.LayoutParams(-1, -2));

        sc.addView(box);
        col.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));

        col.addView(BottomBar.build(this, BottomBar.MINE),
                new LinearLayout.LayoutParams(-1, -2));

        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        render();
        handleSkinIntent(getIntent());
        PixelTransition.playIfNeeded(this);
    }

    /** 创建带 8-bit 像素图标与复古弹窗标题栏的窗口容器（flat 模式自动平滑降级）。 */
    private LinearLayout createPixelWindow(SkinPack sp, String[] iconSprite, String headerTitle,
                                           int fillColor, int borderColor, int shadowColor,
                                           int titleBarColor, boolean hazardHeader) {
        LinearLayout win = new LinearLayout(this);
        win.setOrientation(LinearLayout.VERTICAL);
        win.setBackground(PixelArt.pixelWindow(this, sp, fillColor, borderColor,
                shadowColor, titleBarColor, hazardHeader));
        win.setPadding(dp(2), dp(2), dp(6), dp(6));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(sp.spaceSm), 0, dp(52), 0);

        if (iconSprite != null) {
            PixelArt.PixelSpriteView iv = new PixelArt.PixelSpriteView(this, iconSprite, 2, 0, sp);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-2, -2);
            ilp.setMargins(0, 0, dp(7), 0);
            header.addView(iv, ilp);
        }

        TextView tv = new TextView(this);
        tv.setText(headerTitle);
        tv.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(tv, UiTheme.current(), true);
        tv.setTextColor(hazardHeader ? sp.warn : sp.text);
        if (hazardHeader) tv.setShadowLayer(0.5f, dp(1), dp(1), sp.pixelShadow());
        tv.setSingleLine(true);
        header.addView(tv, new LinearLayout.LayoutParams(0, -2, 1));

        win.addView(header, new LinearLayout.LayoutParams(-1, dp(28)));
        return win;
    }

    private void render() {
        SkinPack sp = UiTheme.current();
        refreshPowerSaveUi();
        aiRow.removeAllViews();
        Set<String> on = Settings.enabled(this);
        LinearLayout curRow = null;
        int col = 0;
        for (final String key : Settings.ORDER) {
            if (col % 3 == 0) {
                curRow = new LinearLayout(this);
                curRow.setOrientation(LinearLayout.HORIZONTAL);
                curRow.setBaselineAligned(false);
                curRow.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                if (col > 0) rlp.setMargins(0, dp(sp.spaceSm), 0, 0);
                aiRow.addView(curRow, rlp);
            }
            boolean active = on.contains(key);
            boolean ready = Settings.isReady(this, key);

            PixelArt.RainbowPixelButton b = new PixelArt.RainbowPixelButton(this, sp);
            b.setGravity(Gravity.CENTER);
            b.setSingleLine(true);
            String labelText = Settings.label(key);
            b.setTextSize(labelText.length() > 6 ? Math.max(9.5f, sp.monoSize - 2.5f) : (sp.monoSize - 0.5f));
            UiTheme.applyTypeface(b, UiTheme.current(), active);
            b.setText(active ? ("★ " + labelText) : ("□ " + labelText));
            if (!ready) {
                b.setRainbowActive(false);
                b.setSingleLine(false);
                b.setText(Settings.label(key) + "\n"
                        + (Settings.isWired(key) ? "[未登录]" : "[未接入]"));
                b.setTextSize(Math.max(10f, sp.metaSize - 1f));
                b.setTextColor(sp.textMuted);
                b.setBackground(PixelArt.pixelButton(this, sp,
                        sp.disabledFill(), sp.border, 0, sp.surfaceAlt, true));
            } else if (active) {
                b.setTextColor(sp.onAccent);
                b.setShadowLayer(1.5f, dp(1), dp(1), sp.pixelShadow());
                b.setPhaseOffset(col * 3);
                b.setRainbowActive(true);
            } else {
                b.setRainbowActive(false);
                b.setTextColor(sp.textSecondary());
                b.setBackground(PixelArt.pixelButton(this, sp,
                        sp.inset(), sp.borderStrong(), SkinPack.withAlpha(sp.accent, 0x22),
                        sp.neutralPressed(), true));
            }
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setPadding(dp(sp.spaceXs), 0, dp(sp.spaceXs), 0);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (!Settings.isWired(key)) {
                        Toast.makeText(MineActivity.this,
                                Settings.label(key) + " 还没接进来，下一版再说", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (Settings.needsLogin(key) && !Settings.isLoggedIn(MineActivity.this, key)) {
                        openLogin(key);            // 没登录 → 直接弹登录窗口
                        return;
                    }
                    boolean now = Settings.enabled(MineActivity.this).contains(key);
                    if (now && Settings.usable(MineActivity.this).size() == 1) {
                        Toast.makeText(MineActivity.this, "至少留一个", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Settings.toggle(MineActivity.this, key, !now);
                    render();
                }
            });
            // 长按：重新登录（登出、换号、登录态过期都走这里）
            b.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    if (!Settings.isWired(key)) return false;
                    openLogin(key);
                    return true;
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(52), 1);
            lp.setMargins(dp(3), 0, dp(3), 0);
            curRow.addView(b, lp);
            col++;
        }

        // 打开对话页：每家 AI 专属横幅贴图按钮（全部经 UiDrawables.providerBannerDrawable 加载）
        // 按原图 960x224 (4.29:1) 随屏幕宽度自适应高度，平板宽屏不压扁、手机保持紧凑
        int screenDpW = getResources().getConfiguration().screenWidthDp;
        int bannerH = Math.max(74, Math.min(124, Math.round((screenDpW - 60) / 4.29f)));
        webRow.removeAllViews();
        for (final String key : Settings.ORDER) {
            if (!Settings.isWired(key)) continue;
            View bannerBtn = buildGateBannerButton(key, sp);
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, dp(bannerH));
            wlp.setMargins(0, dp(5), 0, dp(5));
            webRow.addView(bannerBtn, wlp);
        }

        List<String> use = new ArrayList<>(Settings.usable(this));
        if (onlineGauge != null) onlineGauge.setValue(use.size(), Settings.ORDER.length);
        if (onlineStat != null) {
            onlineStat.setText("ONLINE " + use.size() + "/" + Settings.ORDER.length
                    + " · MAIN: " + Settings.label(Settings.primary(this)));
        }
        StringBuilder sb = new StringBuilder(">_ 条目页主用：").append(Settings.label(Settings.primary(this)));
        if (use.size() > 1) {
            sb.append("\n>_ 已插槽 ").append(use.size()).append(" 家，圆桌可直接调度");
        }
        hint.setText(sb.toString());
        renderDirectPanel(sp);
        renderSkins(sp);
    }

    // ---------- 窗口 2：六家直连状态台（全部逻辑委托 DirectStatus / DirectProbe，行内持久化保留数据流渐衰） ----------

    private void ensureDirectRows(SkinPack sp) {
        if (directRowsBox == null || !directHolders.isEmpty()) return;
        int[] pal = PixelArt.directStreamPalette(sp);
        String[] families = DirectStatus.families();
        for (int i = 0; i < families.length; i++) {
            final String key = families[i];
            int rowAccent = pal[i & 3];

            FrameLayout rowCard = new FrameLayout(this);
            PixelArt.DirectRowStreamView stream = new PixelArt.DirectRowStreamView(
                    this, sp, rowAccent, i * 17 + key.hashCode());
            rowCard.addView(stream, new FrameLayout.LayoutParams(-1, -1));

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(8), dp(10));

            TextView nameTv = new TextView(this);
            nameTv.setText(Settings.label(key));
            nameTv.setTextSize(sp.metaSize + 0.5f);
            nameTv.setTextColor(sp.text);
            nameTv.setSingleLine(true);
            UiTheme.applyTypeface(nameTv, sp, true);
            row.addView(nameTv, new LinearLayout.LayoutParams(dp(78), -2));

            TextView badgeTv = UiComponents.techBadge(this, sp, "直连",
                    sp.ok, sp.softTint(sp.ok), sp.ok);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-2, -2);
            bLp.setMargins(0, 0, dp(8), 0);
            row.addView(badgeTv, bLp);

            TextView msgTv = new TextView(this);
            msgTv.setTextSize(Math.max(10f, sp.metaSize - 1f));
            msgTv.setMaxLines(2);
            msgTv.setLineSpacing(dp(1), 1.12f);
            UiTheme.applyTypeface(msgTv, sp, false);
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(0, -2, 1);
            mLp.setMargins(0, 0, dp(8), 0);
            row.addView(msgTv, mLp);

            Button testBtn = new Button(this);
            testBtn.setAllCaps(false);
            testBtn.setStateListAnimator(null);
            testBtn.setText("TEST");
            testBtn.setTextSize(Math.max(10f, sp.metaSize - 1f));
            testBtn.setPadding(dp(6), 0, dp(6), 0);
            UiTheme.applyTypeface(testBtn, sp, true);
            testBtn.setContentDescription("测试 " + Settings.label(key) + " 直连");
            testBtn.setOnClickListener(v -> onDirectTestClick(key));
            row.addView(testBtn, new LinearLayout.LayoutParams(dp(66), dp(34)));

            rowCard.addView(row, new FrameLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
            rLp.setMargins(0, 0, 0, dp(7));
            directRowsBox.addView(rowCard, rLp);

            directHolders.put(key, new DirectRowHolder(key, stream, badgeTv, msgTv, testBtn));
        }
    }

    private void renderDirectPanel(SkinPack sp) {
        if (directRowsBox == null) return;
        ensureDirectRows(sp);

        final boolean locked = UiTheme.isMeetingLocked();
        final boolean disabled = locked || probeBusy;
        int[] pal = PixelArt.directStreamPalette(sp);

        for (final String key : DirectStatus.families()) {
            DirectRowHolder h = directHolders.get(key);
            if (h == null) continue;

            boolean directActive = DirectProbe.blockReason(key) == null && Settings.isDirect(this, key);
            final int st = DirectStatus.state(key, directActive);
            final boolean testingThis = probeBusy && key.equals(probeActiveKey);

            final String badgeText;
            final int badgeColor;
            if (testingThis) {
                badgeText = "测试中…";
                badgeColor = pal[1];
            } else if (st == DirectStatus.READY) {
                badgeText = "直连";
                badgeColor = pal[2];
            } else if (st == DirectStatus.WEB_ONLY) {
                badgeText = "网页";
                badgeColor = sp.warn;
            } else {
                badgeText = "未开通";
                badgeColor = pal[3];
            }

            h.badgeTv.setText(badgeText);
            h.badgeTv.setTextColor(badgeColor);
            h.badgeTv.setBackground(UiDrawables.pill(this, sp, sp.softTint(badgeColor), badgeColor));

            String msg = probeMsg.get(key);
            Integer tone = probeTone.get(key);
            if (testingThis) {
                h.msgTv.setText("放流探测中…");
                h.msgTv.setTextColor(pal[1]);
            } else if (msg != null && !msg.isEmpty()) {
                h.msgTv.setText(msg);
                int t = tone == null ? 0 : tone;
                h.msgTv.setTextColor(t == 1 ? pal[2] : (t == 2 ? sp.warn : (t == 3 ? sp.err : sp.textSecondary())));
            } else {
                h.msgTv.setText(st == DirectStatus.READY ? "待测"
                        : (st == DirectStatus.WEB_ONLY ? "当前走网页" : "—"));
                h.msgTv.setTextColor(sp.textMuted);
            }

            h.testBtn.setText(testingThis ? "…" : "TEST");
            int btnAccent = disabled ? sp.border : (st == DirectStatus.READY ? pal[2]
                    : (st == DirectStatus.WEB_ONLY ? sp.warn : pal[0]));
            h.testBtn.setTextColor(disabled ? sp.textMuted : btnAccent);
            h.testBtn.setBackground(PixelArt.pixelButton(this, sp,
                    disabled ? sp.inset() : sp.softTint(btnAccent),
                    disabled ? sp.border : btnAccent,
                    SkinPack.withAlpha(btnAccent, disabled ? 0x18 : 0x44),
                    sp.buttonPressed(btnAccent), !disabled));
            h.testBtn.setAlpha(disabled ? 0.45f : 1.0f);
            // 正在跑其他自检时硬禁用；会议锁定时保留点击以弹出说明 Toast
            h.testBtn.setEnabled(!probeBusy);

            // 更新每行数据流强度目标（测完自动指数慢衰，不瞬间消失）
            h.stream.setLocked(locked);
            if (!locked && probeBusy) {
                if (probeAllActive) {
                    float peak = testingThis ? 1.24f : (st == DirectStatus.READY ? 1.02f : 0.78f);
                    h.stream.setStreaming(true, peak);
                } else if (testingThis) {
                    h.stream.setStreaming(true, 1.18f);
                } else {
                    h.stream.setStreaming(false, 0f);
                }
            } else {
                h.stream.setStreaming(false, 0f);
            }
        }

        if (directBackdrop != null) {
            directBackdrop.setFlowLevel((!locked && probeBusy) ? (probeAllActive ? 1.15f : 0.85f) : 0.22f);
        }
        if (directMeter != null) {
            directMeter.setLocked(locked);
            directMeter.setEnergyTarget((!locked && probeBusy) ? (probeAllActive ? 1.15f : 0.90f) : 0.22f);
        }

        if (testAllBtn != null) {
            int allColor = disabled ? sp.border : pal[2];
            testAllBtn.setText(probeBusy ? "[ STREAMING… ]" : "[ TEST ALL ]");
            testAllBtn.setTextColor(disabled ? sp.textMuted : SkinPack.blend(pal[2], sp.text, 0.2f));
            testAllBtn.setBackground(PixelArt.pixelButton(this, sp,
                    disabled ? sp.inset() : sp.softTint(allColor),
                    allColor, SkinPack.withAlpha(allColor, disabled ? 0x18 : 0x44),
                    sp.buttonPressed(allColor), !disabled));
            testAllBtn.setAlpha(disabled ? 0.45f : 1.0f);
            testAllBtn.setEnabled(!probeBusy);
        }
        if (directSummary != null) {
            directSummary.setText(locked ? "会议进行中：直连测试已锁定" : lastSummaryText);
            directSummary.setTextColor(locked ? sp.warn : SkinPack.blend(sp.ok, sp.textMuted, 0.50f));
        }
    }

    private void onDirectTestClick(final String key) {
        if (UiTheme.isMeetingLocked()) {
            Toast.makeText(this, "会议进行中，测试会抢同一家实例", Toast.LENGTH_SHORT).show();
            return;
        }
        if (probeBusy) return;

        String blocked = DirectProbe.blockReason(key);
        if (blocked != null) {
            DirectRowHolder h = directHolders.get(key);
            if (h != null) h.stream.pulseOnce(0.65f);
            UiComponents.dialog(this)
                    .setTitle("DIRECT // " + Settings.label(key))
                    .setMessage(blocked)
                    .setPositiveButton("知道了", null)
                    .show();
            return;
        }

        probeBusy = true;
        probeAllActive = false;
        probeActiveKey = key;
        renderDirectPanel(UiTheme.current());

        DirectProbe.run(this, probeHost, key, (k, fail, ms) -> {
            if (isFinishing() || isDestroyed()) return;
            recordProbeResult(k, fail, ms);
            String stamp = nowHm();
            if (fail == null) {
                lastSummaryText = String.format(java.util.Locale.US,
                        "上次结果：%s %s 成功 %.1fs", stamp, Settings.label(k), ms / 1000.0);
            } else {
                lastSummaryText = "上次结果：" + stamp + " " + Settings.label(k) + " " + fail;
            }
            probeBusy = false;
            probeAllActive = false;
            probeActiveKey = null;
            renderDirectPanel(UiTheme.current());
        });
    }

    private void runAllDirectProbes() {
        if (UiTheme.isMeetingLocked()) {
            Toast.makeText(this, "会议进行中，测试会抢同一家实例", Toast.LENGTH_SHORT).show();
            return;
        }
        if (probeBusy) return;

        final List<String> queue = new ArrayList<>();
        for (String key : DirectStatus.families()) {
            if (DirectProbe.blockReason(key) == null) queue.add(key);
        }
        if (queue.isEmpty()) return;

        probeBusy = true;
        probeAllActive = true;
        runNextInQueue(queue, 0, 0);
    }

    private void runNextInQueue(final List<String> queue, final int idx, final int okCount) {
        if (isFinishing() || isDestroyed()) return;
        if (idx >= queue.size()) {
            probeBusy = false;
            probeAllActive = false;
            probeActiveKey = null;
            lastSummaryText = "上次结果：" + nowHm() + " " + okCount + "/" + queue.size()
                    + (okCount == queue.size() ? " 全绿" : " 通过");
            renderDirectPanel(UiTheme.current());
            return;
        }
        final String key = queue.get(idx);
        probeActiveKey = key;
        renderDirectPanel(UiTheme.current());
        DirectProbe.run(this, probeHost, key, (k, fail, ms) -> {
            if (isFinishing() || isDestroyed()) return;
            recordProbeResult(k, fail, ms);
            runNextInQueue(queue, idx + 1, okCount + (fail == null ? 1 : 0));
        });
    }

    private void recordProbeResult(String key, String fail, long ms) {
        if (fail == null) {
            probeMsg.put(key, String.format(java.util.Locale.US, "成功 %.1fs", ms / 1000.0));
            probeTone.put(key, 1);
        } else if (fail.contains("超时")) {
            probeMsg.put(key, fail);
            probeTone.put(key, 2);
        } else {
            probeMsg.put(key, "失败：" + fail);
            probeTone.put(key, 3);
        }
    }

    private static String nowHm() {
        return new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(new java.util.Date());
    }

    private void openSkinPicker() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/zip", "application/octet-stream", "*/*"
        });
        try {
            startActivityForResult(i, REQ_SKIN_PICK);
        } catch (Throwable t) {
            showSkinMessage("打不开系统文件选择器：" + t.getMessage());
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_SKIN_PICK || res != RESULT_OK || data == null) return;
        final Uri uri = data.getData();
        if (uri == null) return;
        final String ver = appVersionName(this);
        showSkinMessage("正在导入皮肤包…");
        new Thread(() -> {
            final SkinLoader.Result r = SkinLoader.importFromUri(getApplicationContext(), uri, ver);
            runOnUiThread(() -> {
                showSkinMessage(r.message);
                Log.i(TAG_SKIN, "importUri ok=" + r.ok + " msg=" + r.message
                        + " cur=" + UiTheme.current().id);
                renderSkins(UiTheme.current());
            });
        }, "skin-import").start();
    }

    private void handleSkinIntent(Intent intent) {
        if (intent == null) return;
        if (intent.hasExtra("qa_meeting_lock")) {
            boolean lock = intent.getBooleanExtra("qa_meeting_lock", false);
            UiTheme.setMeetingLocked(lock);
            renderDirectPanel(UiTheme.current());
            Log.i(TAG_SKIN, "qaMeetingLock=" + lock);
            return;
        }
        final String path = intent.getStringExtra("skin_import_path");
        final String applyId = intent.getStringExtra("skin_apply_id");
        final boolean doReset = intent.getBooleanExtra("skin_reset", false);
        if (doReset) {
            SkinLoader.Result r = SkinLoader.resetToDefault(this);
            showSkinMessage(r.message);
            Log.i(TAG_SKIN, "intentReset ok=" + r.ok + " msg=" + r.message + " cur=" + UiTheme.current().id);
            if (r.ok) {
                intent.removeExtra("skin_reset");
                recreate();
            }
            return;
        }
        if (path != null && !path.isEmpty()) {
            intent.removeExtra("skin_import_path");
            final String ver = appVersionName(this);
            new Thread(() -> {
                final SkinLoader.Result r = SkinLoader.importFromZipFile(
                        getApplicationContext(), new File(path), ver);
                runOnUiThread(() -> {
                    showSkinMessage(r.message);
                    Log.i(TAG_SKIN, "importFile file=" + new File(path).getName()
                            + " ok=" + r.ok + " msg=" + r.message
                            + " cur=" + UiTheme.current().id);
                    renderSkins(UiTheme.current());
                });
            }, "skin-import-file").start();
        } else if (applyId != null && !applyId.isEmpty()) {
            intent.removeExtra("skin_apply_id");
            applyInstalledSkin(applyId);
        }
    }

    private void applyInstalledSkin(final String id) {
        final String ver = appVersionName(this);
        new Thread(() -> {
            final SkinLoader.Result lr = SkinLoader.loadAny(getApplicationContext(), id, ver);
            runOnUiThread(() -> {
                if (!lr.ok || lr.pack == null) {
                    showSkinMessage(lr.message);
                    Log.i(TAG_SKIN, "applyLoadFail id=" + id + " msg=" + lr.message
                            + " cur=" + UiTheme.current().id);
                    return;
                }
                SkinLoader.Result ar = SkinLoader.applySkin(MineActivity.this, lr.pack);
                showSkinMessage(ar.message);
                Log.i(TAG_SKIN, "apply id=" + id + " ok=" + ar.ok + " msg=" + ar.message
                        + " cur=" + UiTheme.current().id
                        + " page=" + String.format("#%08X", UiTheme.current().page)
                        + " mode=" + UiTheme.current().styleMode);
                if (ar.ok) recreate();
            });
        }, "skin-apply").start();
    }

    private void renderBuiltInSkins(SkinPack sp) {
        if (builtInSkinRow == null) return;
        builtInSkinRow.removeAllViews();
        List<SkinLoader.BuiltInSkin> list = SkinLoader.builtIns();
        for (int i = 0; i < list.size(); i++) {
            final SkinLoader.BuiltInSkin item = list.get(i);
            final boolean isCur = item.id.equals(sp.id);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setClickable(true);
            card.setFocusable(true);
            card.setPadding(dp(7), dp(9), dp(7), dp(9));
            int borderCol = isCur ? item.swatchAccent : sp.borderStrong();
            card.setBackground(PixelArt.pixelCard(this, sp,
                    isCur ? sp.softTint(item.swatchAccent) : sp.inset(),
                    borderCol,
                    isCur ? item.swatchAccent : 0));

            // 预览色板条（底色 + 主色 + 次色 + 点睛印章色）
            LinearLayout swatches = new LinearLayout(this);
            swatches.setOrientation(LinearLayout.HORIZONTAL);
            swatches.setGravity(Gravity.CENTER);
            int[] cols = { item.swatchBg, item.swatchAccent, item.swatchAlt, item.swatchSeal };
            for (int cIdx = 0; cIdx < cols.length; cIdx++) {
                View dot = new View(this);
                android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
                gd.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                gd.setColor(cols[cIdx]);
                gd.setStroke(dp(1), SkinPack.luminance(cols[cIdx]) > 0.65f ? 0x66475569 : 0x55FFFFFF);
                dot.setBackground(gd);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(13), dp(13));
                if (cIdx > 0) dlp.setMargins(dp(3), 0, 0, 0);
                swatches.addView(dot, dlp);
            }
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(-2, -2);
            swLp.setMargins(0, 0, 0, dp(6));
            card.addView(swatches, swLp);

            TextView tName = new TextView(this);
            tName.setText((isCur ? "★ " : "") + item.title);
            tName.setTextSize(Math.max(11f, sp.metaSize));
            tName.setTextColor(isCur ? sp.accent : sp.text);
            tName.setSingleLine(true);
            tName.setGravity(Gravity.CENTER);
            UiTheme.applyTypeface(tName, sp, true);
            card.addView(tName);

            TextView tSub = new TextView(this);
            tSub.setText(isCur ? "当前生效" : item.subtitle);
            tSub.setTextSize(Math.max(9.5f, sp.metaSize - 2f));
            tSub.setTextColor(isCur ? sp.ok : sp.textMuted);
            tSub.setSingleLine(true);
            tSub.setGravity(Gravity.CENTER);
            UiTheme.applyTypeface(tSub, sp, false);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-2, -2);
            subLp.setMargins(0, dp(2), 0, 0);
            card.addView(tSub, subLp);

            card.setOnClickListener(v -> {
                if (isCur) {
                    showSkinMessage("当前正在使用「" + item.title + "」");
                    return;
                }
                if (SkinPack.DEFAULT_ID.equals(item.id)) {
                    SkinLoader.Result r = SkinLoader.resetToDefault(MineActivity.this);
                    showSkinMessage(r.message);
                    if (r.ok) recreate();
                } else {
                    applyInstalledSkin(item.id);
                }
            });

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) clp.setMargins(dp(6), 0, 0, 0);
            builtInSkinRow.addView(card, clp);
        }
    }

    private void renderSkins(SkinPack sp) {
        if (skinCurrent != null) {
            String curName = sp.name == null ? sp.id : sp.name;
            skinCurrent.setText("当前皮肤：" + curName + " (" + sp.id + ")");
        }
        renderBuiltInSkins(sp);
        if (skinListBox == null) return;
        skinListBox.removeAllViews();
        List<String> ids = SkinLoader.installed(this);
        Collections.sort(ids);
        if (ids.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("暂无已导入的外部皮肤包");
            empty.setTextSize(sp.metaSize);
            empty.setTextColor(sp.textMuted);
            UiTheme.applyTypeface(empty, sp, false);
            skinListBox.addView(empty);
            return;
        }
        for (final String id : ids) {
            boolean isCur = id.equals(sp.id);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(PixelArt.pixelTag(this, sp, sp.inset(),
                    isCur ? sp.accentAlt : sp.border));
            row.setPadding(dp(10), dp(sp.spaceXs), dp(sp.spaceSm), dp(sp.spaceXs));

            TextView tv = new TextView(this);
            tv.setText((isCur ? "★ " : "• ") + id);
            tv.setTextSize(sp.metaSize);
            UiTheme.applyTypeface(tv, UiTheme.current(), isCur);
            tv.setTextColor(isCur ? sp.accentAlt : sp.text);
            tv.setSingleLine(true);
            row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1));

            Button applyBtn = new Button(this);
            applyBtn.setAllCaps(false);
            applyBtn.setStateListAnimator(null);
            applyBtn.setMinWidth(0);
            applyBtn.setMinimumWidth(0);
            applyBtn.setTextSize(Math.max(10f, sp.metaSize - 0.5f));
            UiTheme.applyTypeface(applyBtn, UiTheme.current(), true);
            applyBtn.setText(isCur ? "生效中" : "应用");
            applyBtn.setTextColor(isCur ? sp.textMuted : sp.onAccent);
            applyBtn.setBackground(PixelArt.pixelButton(this, sp,
                    isCur ? sp.disabledFill() : sp.accentAlt,
                    isCur ? sp.border : sp.accentAlt, 0,
                    sp.buttonPressed(sp.accentAlt), true));
            applyBtn.setPadding(dp(10), 0, dp(10), 0);
            applyBtn.setOnClickListener(v -> applyInstalledSkin(id));
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-2, dp(34));
            alp.setMargins(dp(6), 0, dp(4), 0);
            row.addView(applyBtn, alp);

            Button delBtn = new Button(this);
            delBtn.setAllCaps(false);
            delBtn.setStateListAnimator(null);
            delBtn.setMinWidth(0);
            delBtn.setMinimumWidth(0);
            delBtn.setTextSize(Math.max(10f, sp.metaSize - 0.5f));
            UiTheme.applyTypeface(delBtn, UiTheme.current(), true);
            delBtn.setText("删");
            delBtn.setTextColor(sp.err);
            delBtn.setBackground(PixelArt.pixelButton(this, sp,
                    sp.inset(), sp.err, 0, sp.neutralPressed(), true));
            delBtn.setPadding(dp(8), 0, dp(8), 0);
            delBtn.setOnClickListener(v -> {
                SkinLoader.delete(MineActivity.this, id);
                showSkinMessage("已删除皮肤：" + id);
                renderSkins(UiTheme.current());
            });
            row.addView(delBtn, new LinearLayout.LayoutParams(-2, dp(34)));

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.setMargins(0, 0, 0, dp(6));
            skinListBox.addView(row, rlp);
        }
    }

    private void showSkinMessage(String msg) {
        if (msg == null) return;
        if (skinStatus != null) skinStatus.setText(msg);
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    private static String appVersionName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "0.0.0";
        }
    }

    /** 构造专属 16-bit 像素贴图按钮：经 UiDrawables 工厂加载（支持皮肤包 banner_<provider>.png 覆写）。 */
    private View buildGateBannerButton(final String key, SkinPack sp) {
        int border = gateBorderColor(key, sp);

        FrameLayout holder = new FrameLayout(this);
        holder.setClickable(true);
        holder.setFocusable(true);
        holder.setContentDescription("打开 " + Settings.label(key) + " 对话页");
        holder.setBackgroundColor(sp.page);

        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_XY);
        iv.setImageDrawable(UiDrawables.providerBannerDrawable(this, key, sp));
        holder.addView(iv, new FrameLayout.LayoutParams(-1, -1));

        holder.setForeground(PixelArt.bannerOverlay(this, sp, border));
        holder.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openLogin(key); }
        });
        return holder;
    }

    private int gateBorderColor(String key, SkinPack sp) {
        if (Providers.DEEPSEEK.equals(key)) return sp.accentAlt;
        if (Providers.GLM.equals(key))      return sp.accent;
        if (Providers.KIMI.equals(key))     return sp.info;
        if (Providers.DOUBAO.equals(key))   return sp.accentPink;
        if (Providers.YUANBAO.equals(key))  return sp.ok;
        if (Providers.QWEN.equals(key))     return sp.warn;
        return sp.accentAlt;
    }

    private void openLogin(String key) {
        android.content.Intent i = new android.content.Intent(this, LoginActivity.class);
        i.putExtra(LoginActivity.EXTRA_KEY, key);
        startActivity(i);
    }

    private void refreshPowerSaveUi() {
        if (powerSavePill == null || powerSaveDesc == null) return;
        SkinPack sp = UiTheme.current();
        boolean on = Settings.reduceMotion(this);
        powerSavePill.setText(on ? "● 已开启" : "○ 已关闭");
        int pillFill = on ? sp.ok : (sp.isDark() ? 0xCC242042 : sp.inset());
        int pillBorder = on ? sp.ok : sp.borderStrong();
        powerSavePill.setTextColor(on ? SkinPack.contrastInk(pillFill) : sp.textMuted);
        powerSavePill.setBackground(PixelArt.pixelCard(this, sp, pillFill, pillBorder, 0));
        powerSaveDesc.setText(on
                ? "当前已开启省电：切页转场与坐席动画已跳过，所有功能保持完整（与软件信息页同步）。"
                : "默认关闭。开启后跳过切页转场与坐席动画以省电流畅，绝不关闭任何功能。");
        powerSaveDesc.setTextColor(on ? sp.ok : sp.textSecondary());
    }

    @Override protected void onResume() {
        super.onResume();
        if (inFakeOtherworld != RuoyiTakeover.isActive(this)) {
            recreate();
            return;
        }
        if (inFakeOtherworld) return;
        render();      // 从登录窗口回来要刷新（可能刚从"未登录"变"可点"）
        if (!skinQaRegistered) {
            IntentFilter f = new IntentFilter(ACTION_SKIN_QA);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(skinQaReceiver, f, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(skinQaReceiver, f);
            }
            skinQaRegistered = true;
        }
    }

    @Override protected void onPause() {
        if (skinQaRegistered) {
            try { unregisterReceiver(skinQaReceiver); } catch (Throwable ignored) { }
            skinQaRegistered = false;
        }
        super.onPause();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
}
