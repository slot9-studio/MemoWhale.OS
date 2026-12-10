package com.ryuulee.memowhale;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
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

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 面板五独立入口 · 回忆册（ALBUM.CAT · 集 A1 已聊回忆 / A2 猫猫亲笔信存备忘 / A5 成就独白 / A6 彩蛋总开关 于一体）。
 *
 * <p>独立于「联系开发者」，即使在黑化 99% 里世界接管期间也可直接从工具箱点进本页，
 * 随时通过顶部的【彩蛋总开关 / 一键撤退】安全恢复备忘鲸原状。</p>
 */
public class DevCatAlbumActivity extends Activity {

    private static final int TAB_TOPICS   = 0;
    private static final int TAB_LETTERS  = 1;
    private static final int TAB_FORTUNE  = 2;
    private static final int TAB_ACHIEVE  = 3;
    private static final int TAB_SWITCHES = 4;

    private SkinPack sp;
    private int currentTab = TAB_TOPICS;
    private int topicFilter = 0; // 0=全部, 1=已解锁, 2=死亡领域

    private List<DevCatScript.Topic> allTopics;
    private LinearLayout tabStrip;
    private LinearLayout bodyList;
    private TextView summaryBanner;

    // 全屏 CG 插画预览浮层
    private FrameLayout cgOverlay;
    private LandscapeCgCanvas cgCanvasView;
    private boolean cgRotateLandscape = true;
    private boolean cgShowCaption = true;
    private TextView cgRotateBtn;
    private boolean animateFortuneReveal = false;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);
        allTopics = DevCatScript.loadTopics(this);
        buildUi();
        renderCurrentTab();
    }

    @Override public void onBackPressed() {
        if (cgOverlay != null && cgOverlay.getVisibility() == View.VISIBLE) {
            closeCgViewer();
            return;
        }
        super.onBackPressed();
    }

    @Override protected void onResume() {
        super.onResume();
        renderCurrentTab();
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));
        if (sp.ambientGlow && sp.ambientGlowAlpha > 0) {
            root.addView(new PixelArt.AmbientNeonGlowView(this, sp), new FrameLayout.LayoutParams(-1, -1));
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // ---- 顶栏 ----
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(10), dp(10), dp(10), dp(10));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        Button backBtn = new Button(this);
        backBtn.setText("‹ 返回");
        backBtn.setTextSize(sp.monoSize);
        backBtn.setSingleLine(true);
        UiComponents.styleBarButton(backBtn, this, sp, sp.borderStrong(), sp.text);
        backBtn.setPadding(dp(4), 0, dp(4), 0);
        backBtn.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams bkp = new LinearLayout.LayoutParams(dp(66), dp(34));
        bkp.setMargins(0, 0, dp(8), 0);
        bar.addView(backBtn, bkp);

        TextView title = new TextView(this);
        title.setText("回忆册");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 2);
        bar.addView(title);

        TextView badge = UiComponents.techBadge(this, sp, "ALBUM.CAT",
                0xFFF472B6, 0x33F472B6, 0xFFF472B6);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.setMargins(dp(8), 0, 0, 0);
        bar.addView(badge, blp);

        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        // ---- 顶部摘要条 ----
        summaryBanner = new TextView(this);
        summaryBanner.setTextSize(11f);
        summaryBanner.setTextColor(0xFF9AF6E6);
        summaryBanner.setBackgroundColor(0xB8141028);
        summaryBanner.setPadding(dp(14), dp(8), dp(14), dp(8));
        UiTheme.applyTypeface(summaryBanner, sp, true);
        col.addView(summaryBanner, new LinearLayout.LayoutParams(-1, -2));

        // ---- 4 分栏切换条：回忆 / 来信 / 成就 / 开关 ----
        tabStrip = new LinearLayout(this);
        tabStrip.setOrientation(LinearLayout.HORIZONTAL);
        tabStrip.setPadding(dp(10), dp(8), dp(10), dp(6));
        tabStrip.setBackgroundColor(0xCC120F24);
        col.addView(tabStrip, new LinearLayout.LayoutParams(-1, -2));

        // ---- 内容滚动区 ----
        ScrollView sc = new ScrollView(this);
        bodyList = new LinearLayout(this);
        bodyList.setOrientation(LinearLayout.VERTICAL);
        bodyList.setPadding(dp(12), dp(10), dp(12), dp(26));
        sc.addView(bodyList, new FrameLayout.LayoutParams(-1, -2));
        col.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f));

        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // ---- 全屏 CG 插画预览层（默认隐藏） ----
        cgOverlay = buildCgViewerOverlay();
        cgOverlay.setVisibility(View.GONE);
        root.addView(cgOverlay, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
        PixelTransition.playIfNeeded(this);
    }

    private FrameLayout buildCgViewerOverlay() {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(0xFA06040D);
        wrap.setClickable(true);

        // 全屏自适应画布：宽画幅 CG 默认顺时针横置 90° 铺满整屏，手机横过来即享电影级满屏观感！
        cgCanvasView = new LandscapeCgCanvas(this);
        cgCanvasView.setOnClickListener(v -> {
            cgShowCaption = !cgShowCaption;
            cgCanvasView.setShowCaption(cgShowCaption);
        });
        wrap.addView(cgCanvasView, new FrameLayout.LayoutParams(-1, -1));

        // 右上角悬浮极简双控条（横置角度下正好在横屏右上角，绝不挡主体）
        LinearLayout ctrl = new LinearLayout(this);
        ctrl.setOrientation(LinearLayout.VERTICAL);
        ctrl.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView closeBtn = new TextView(this);
        closeBtn.setText("✕");
        closeBtn.setTextSize(16f);
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setTextColor(0xFFFFE4F2);
        UiTheme.applyTypeface(closeBtn, sp, true);
        closeBtn.setBackground(PixelArt.pixelCard(this, sp, 0xCC24143D, 0xFFF472B6, 0));
        closeBtn.setOnClickListener(v -> closeCgViewer());
        ctrl.addView(closeBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));

        cgRotateBtn = new TextView(this);
        cgRotateBtn.setText("⟳");
        cgRotateBtn.setTextSize(16f);
        cgRotateBtn.setGravity(Gravity.CENTER);
        cgRotateBtn.setTextColor(0xFF9AF6E6);
        UiTheme.applyTypeface(cgRotateBtn, sp, true);
        cgRotateBtn.setBackground(PixelArt.pixelCard(this, sp, 0xCC141B34, 0xFF5EEAD4, 0));
        cgRotateBtn.setOnClickListener(v -> {
            cgRotateLandscape = !cgRotateLandscape;
            cgCanvasView.setRotateLandscape(cgRotateLandscape);
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(40), dp(40));
        rlp.setMargins(0, dp(8), 0, 0);
        ctrl.addView(cgRotateBtn, rlp);

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        clp.setMargins(0, dp(34), dp(12), 0);
        wrap.addView(ctrl, clp);
        return wrap;
    }

    private void openCgViewer(DevCatMeta.RuoyiLetter letter) {
        openImageLightbox(letter.cgRes, letter.title, letter.cgCaption);
    }

    private void openImageLightbox(String resName, String title, String caption) {
        Bitmap bmp = loadSpriteNoDpi(resName);
        if (bmp == null) {
            Toast.makeText(this, "插画资源加载中，请稍后再试", Toast.LENGTH_SHORT).show();
            return;
        }
        DevCatSfx.playTap(this);
        // 宽画幅 CG（426×240 无损 Hi-Bit 像素画）打开默认横着铺满展示；竖版签卡保持竖屏展示，关闭滤波确保像素刀切锐利
        boolean isWide = bmp.getWidth() > bmp.getHeight();
        cgRotateLandscape = isWide;
        cgShowCaption = true;
        cgCanvasView.setContent(bmp, title, caption, false, cgRotateLandscape, cgShowCaption);
        cgOverlay.setVisibility(View.VISIBLE);
        cgOverlay.bringToFront();
        cgOverlay.setAlpha(0f);
        cgOverlay.animate().alpha(1f).setDuration(200).start();
    }

    private void closeCgViewer() {
        if (cgOverlay != null) {
            cgOverlay.setVisibility(View.GONE);
        }
    }

    /** 横屏满屏 CG 影院画布（支持默认 90° 横置满屏展示 + 平滑高精缩放 + 轻点隐藏字幕）。 */
    private final class LandscapeCgCanvas extends View {
        private final Paint bmpPaint = new Paint();
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint txtPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF dst = new RectF();
        private Bitmap bmp;
        private String title = "";
        private String caption = "";
        private boolean smoothHd = true;
        private boolean rotate90 = true;
        private boolean showCap = true;

        LandscapeCgCanvas(Context ctx) {
            super(ctx);
            if (UiTheme.pixelTypeface(ctx) != null) {
                txtPaint.setTypeface(UiTheme.pixelTypeface(ctx));
            }
        }

        void setContent(Bitmap b, String t, String c, boolean hd, boolean rot, boolean cap) {
            bmp = b;
            title = (t == null) ? "" : t;
            caption = (c == null) ? "" : c;
            smoothHd = hd;
            rotate90 = rot;
            showCap = cap;
            bmpPaint.setFilterBitmap(hd);
            bmpPaint.setAntiAlias(hd);
            bmpPaint.setDither(hd);
            invalidate();
        }

        void setRotateLandscape(boolean rot) { rotate90 = rot; invalidate(); }
        void setShowCaption(boolean s) { showCap = s; invalidate(); }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0 || bmp == null || bmp.isRecycled()) return;

            c.save();
            float effW = rotate90 ? h : w;
            float effH = rotate90 ? w : h;
            if (rotate90) {
                c.translate(w / 2f, h / 2f);
                c.rotate(90f);
                c.translate(-effW / 2f, -effH / 2f);
            }

            float bw = bmp.getWidth();
            float bh = bmp.getHeight();
            float pad = dp(8);
            float scale = Math.min((effW - pad * 2f) / bw, (effH - pad * 2f) / bh);
            float dw = bw * scale;
            float dh = bh * scale;
            float left = (effW - dw) * 0.5f;
            float top = (effH - dh) * 0.5f;
            dst.set(left, top, left + dw, top + dh);
            c.drawBitmap(bmp, null, dst, bmpPaint);

            if (showCap) {
                float barH = dp(58);
                bgPaint.setColor(0xB8080614);
                c.drawRect(0, effH - barH, effW, effH, bgPaint);
                bgPaint.setColor(0x99F472B6);
                c.drawRect(0, effH - barH, effW, effH - barH + dp(2), bgPaint);

                txtPaint.setTextSize(dp(13));
                txtPaint.setColor(0xFFFFE4F2);
                c.drawText(title, dp(16), effH - barH + dp(22), txtPaint);

                txtPaint.setTextSize(dp(10));
                txtPaint.setColor(0xFFC4B5FD);
                String capLine = caption.length() > 54 ? (caption.substring(0, 53) + "…") : caption;
                c.drawText(capLine + "  （轻点画面隐字）", dp(16), effH - dp(12), txtPaint);
            }
            c.restore();
        }
    }

    private void renderTabs() {
        tabStrip.removeAllViews();
        String[] labels = {"📖 回忆", "💌 来信", "🔮 签文", "🏆 成就", "⚙ 开关"};
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean on = (i == currentTab);
            TextView tv = new TextView(this);
            tv.setText(labels[i]);
            tv.setTextSize(10.5f);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            UiTheme.applyTypeface(tv, sp, on);
            tv.setTextColor(on ? 0xFFFFF4D6 : 0xFF94A3B8);
            tv.setPadding(dp(2), dp(7), dp(2), dp(7));
            tv.setBackground(PixelArt.pixelCard(this, sp,
                    on ? 0xEE2B1B4E : 0xBB16132B,
                    on ? 0xFF5EEAD4 : 0xFF3E3568,
                    on ? 0xFFF472B6 : 0));
            tv.setClickable(true);
            tv.setOnClickListener(v -> {
                DevCatSfx.playTap(this);
                currentTab = idx;
                renderCurrentTab();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.setMargins(dp(2), 0, dp(2), 0);
            tabStrip.addView(tv, lp);
        }
    }

    private void renderCurrentTab() {
        renderTabs();
        Set<String> seen = DevCatMeta.getSeenTopicIds(this);
        Set<String> achs = DevCatMeta.getUnlockedAchievements(this);
        int lv = DevCatMeta.getAffinityLevel(this);
        int streak = DevCatMeta.getStreakDays(this);
        String eggState = RuoyiTakeover.isActive(this) ? "⚠ 里世界进行中"
                : (DevCatMeta.isEggMasterEnabled(this) ? "彩蛋:开" : "彩蛋:关");
        summaryBanner.setText("♥ Lv." + lv + "  ·  已聊 " + seen.size() + "/" + allTopics.size()
                + "  ·  双人 " + DevCatMeta.getSeenSisterIds(this).size() + "/60"
                + "  ·  成就 " + achs.size() + "/" + DevCatMeta.allAchievements().size() + "  ·  " + eggState);

        bodyList.removeAllViews();

        // 若正处于里世界接管，在任意子页顶部都提供醒目一键撤退保底横幅（A6 安全网！）
        if (RuoyiTakeover.isActive(this)) {
            addEmergencyEscapeBanner();
        }

        if (currentTab == TAB_TOPICS)       renderTopicsTab(seen);
        else if (currentTab == TAB_LETTERS) renderLettersTab(lv);
        else if (currentTab == TAB_FORTUNE) renderFortuneTab();
        else if (currentTab == TAB_ACHIEVE) renderAchievementsTab(achs, seen.size(), streak);
        else                                renderSwitchesTab();
    }

    private void addEmergencyEscapeBanner() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(10), dp(12), dp(10));
        box.setBackground(PixelArt.pixelCard(this, sp, 0xEE2D0814, 0xFFFF2A4B, 0xFFFDE047));

        TextView t = new TextView(this);
        t.setText("🛡 彩蛋保底通道：当前正处于「黑化 99% 里世界」");
        t.setTextSize(12f);
        t.setTextColor(0xFFFFD6E0);
        UiTheme.applyTypeface(t, sp, true);
        box.addView(t);

        Button esc = new Button(this);
        esc.setText("✨ 一键撤退并立刻恢复备忘鲸原状");
        esc.setTextSize(12f);
        esc.setAllCaps(false);
        UiTheme.applyTypeface(esc, sp, true);
        esc.setTextColor(0xFF0E172A);
        esc.setBackground(PixelArt.pixelCard(this, sp, 0xFF5EEAD4, 0xFFFFFFFF, 0));
        esc.setOnClickListener(v -> {
            RuoyiTakeover.setActive(this, false);
            getSharedPreferences(DevCatMeta.PREF_NAME, Context.MODE_PRIVATE)
                    .edit().putInt("stat_yandere", 0).apply();
            Toast.makeText(this, "已一键退出里世界，备忘鲸全部页面已恢复原状 ✨", Toast.LENGTH_LONG).show();
            renderCurrentTab();
        });
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-1, dp(38));
        elp.setMargins(0, dp(8), 0, 0);
        box.addView(esc, elp);

        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.setMargins(0, 0, 0, dp(10));
        bodyList.addView(box, blp);
    }

    // ---- A1 回忆册：已聊话题永久落盘回顾 ----
    private void renderTopicsTab(Set<String> seen) {
        Map<String, DevCatMeta.TopicRecord> hist = DevCatMeta.loadTopicHistory(this);

        LinearLayout filterRow = new LinearLayout(this);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] fNames = {"全部 (" + allTopics.size() + ")", "已聊 (" + seen.size() + ")", "死亡库 (30)"};
        for (int i = 0; i < fNames.length; i++) {
            final int fi = i;
            boolean on = (topicFilter == i);
            TextView pill = new TextView(this);
            pill.setText(fNames[i]);
            pill.setTextSize(10.5f);
            pill.setGravity(Gravity.CENTER);
            UiTheme.applyTypeface(pill, sp, on);
            pill.setTextColor(on ? 0xFF0F172A : 0xFFC4B5FD);
            pill.setPadding(dp(8), dp(5), dp(8), dp(5));
            pill.setBackground(PixelArt.pixelCard(this, sp,
                    on ? 0xFF5EEAD4 : 0xCC1A1634,
                    on ? 0xFFFFFFFF : 0xFF5B4C96, 0));
            pill.setOnClickListener(v -> {
                topicFilter = fi;
                renderCurrentTab();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            filterRow.addView(pill, lp);
        }
        LinearLayout.LayoutParams frlp = new LinearLayout.LayoutParams(-1, -2);
        frlp.setMargins(0, 0, 0, dp(10));
        bodyList.addView(filterRow, frlp);

        int shown = 0;
        for (final DevCatScript.Topic t : allTopics) {
            boolean unlocked = seen.contains(t.id) || hist.containsKey(t.id);
            if (topicFilter == 1 && !unlocked) continue;
            if (topicFilter == 2 && !t.death) continue;
            shown++;

            final DevCatMeta.TopicRecord rec = hist.get(t.id);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(11), dp(9), dp(11), dp(9));
            int border = unlocked ? (t.death ? 0xFFFF2A4B : 0xFF7B61FF) : 0xFF312A52;
            int fill   = unlocked ? (t.death ? 0xDD2B0A16 : 0xDD1C1736) : 0xAA131024;
            card.setBackground(PixelArt.pixelCard(this, sp, fill, border, unlocked ? (t.death ? 0xFFFF4D6D : 0xFF5EEAD4) : 0));

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            TextView tvTitle = new TextView(this);
            tvTitle.setText(unlocked ? (t.id + " · " + t.title) : (t.id + " · ？？？［尚未聊过］"));
            tvTitle.setTextSize(12.5f);
            tvTitle.setTextColor(unlocked ? (t.death ? 0xFFFFD0DE : 0xFFF5F2FF) : 0xFF64748B);
            UiTheme.applyTypeface(tvTitle, sp, unlocked);
            top.addView(tvTitle, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView tag = new TextView(this);
            tag.setText(t.death ? "死亡" : t.cat);
            tag.setTextSize(9.5f);
            tag.setTextColor(t.death ? 0xFFFF4D6D : 0xFF5EEAD4);
            UiTheme.applyTypeface(tag, sp, true);
            top.addView(tag);
            card.addView(top);

            if (unlocked) {
                TextView sub = new TextView(this);
                String preview = (rec != null && !rec.choiceLabel.isEmpty())
                        ? ("上次选择：" + rec.choiceLabel)
                        : "已探索 · 点击查看完整对话回顾 ▸";
                sub.setText(preview);
                sub.setTextSize(10.5f);
                sub.setTextColor(0xFFA5B4FC);
                sub.setPadding(0, dp(4), 0, 0);
                UiTheme.applyTypeface(sub, sp, false);
                card.addView(sub);

                card.setClickable(true);
                card.setOnClickListener(v -> showTopicReplayDialog(t, rec));
            }

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.setMargins(0, 0, 0, dp(7));
            bodyList.addView(card, clp);
        }

        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("还没有聊过这类话题～去「联系开发者」找猫若依多聊几轮就会自动收录到这里啦 :3");
            empty.setTextSize(12f);
            empty.setTextColor(0xFF94A3B8);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(36), dp(16), dp(36));
            bodyList.addView(empty);
        }
    }

    private void showTopicReplayDialog(DevCatScript.Topic t, DevCatMeta.TopicRecord rec) {
        DevCatSfx.playTap(this);
        int borderCol = t.death ? 0xFFFF2A4B : 0xFF5EEAD4;
        int glowCol   = t.death ? 0xFFFDE047 : 0xFFF472B6;

        LinearLayout modal = new LinearLayout(this);
        modal.setOrientation(LinearLayout.VERTICAL);
        modal.setBackground(PixelArt.pixelCard(this, sp, 0xF5151029, borderCol, glowCol));
        modal.setPadding(dp(14), dp(14), dp(14), dp(12));

        // 标题栏：ID + 标题 + 分类徽章
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView hTitle = new TextView(this);
        hTitle.setText(t.id + " · " + t.title);
        hTitle.setTextSize(14f);
        hTitle.setTextColor(t.death ? 0xFFFFB4DC : 0xFFFDE047);
        UiTheme.applyTypeface(hTitle, sp, true);
        head.addView(hTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        String catStr = t.death ? "死亡库" : (t.cat == null || t.cat.isEmpty() ? "回忆" : t.cat);
        TextView badge = UiComponents.techBadge(this, sp, catStr,
                borderCol, SkinPack.withAlpha(borderCol, 0x33), borderCol);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.setMargins(dp(8), 0, 0, 0);
        head.addView(badge, blp);
        modal.addView(head, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sc = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(10), 0, dp(6));

        addReplayBlock(body, "🐱 猫若依开场", t.text, 0xFF5EEAD4, 0xCC1B1638);
        if (rec != null && !rec.choiceLabel.isEmpty()) {
            addReplayBlock(body, "👉 指挥官上次选了", rec.choiceLabel, 0xFFFDE047, 0xCC241C42);
            if (!rec.replyText.isEmpty()) {
                addReplayBlock(body, "💬 猫若依回应", rec.replyText, 0xFFF472B6, 0xCC1B1638);
            }
            if (rec.atMs > 0) {
                String dt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date(rec.atMs));
                TextView timeTv = new TextView(this);
                timeTv.setText("🕒 记录时间：" + dt);
                timeTv.setTextSize(10.5f);
                timeTv.setGravity(Gravity.END);
                timeTv.setTextColor(0xFF94A3B8);
                timeTv.setPadding(0, dp(2), dp(2), dp(4));
                UiTheme.applyTypeface(timeTv, sp, false);
                body.addView(timeTv, new LinearLayout.LayoutParams(-1, -2));
            }
        } else {
            addReplayBlock(body, "ℹ 提示",
                    "该话题在回忆册实装前已解锁，再去「联系开发者」聊一次即可记录你选的分支与猫猫回应～",
                    0xFF94A3B8, 0xBB16132B);
        }

        sc.addView(body, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(-1, -2);
        sclp.weight = 1f;
        modal.addView(sc, sclp);

        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(12), dp(12), dp(12), dp(12));
        wrap.addView(modal, new FrameLayout.LayoutParams(-1, -2));
        final AlertDialog dlg = new AlertDialog.Builder(this).setView(wrap).create();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        }

        Button close = new Button(this);
        close.setText("✕ 收起回忆");
        close.setAllCaps(false);
        close.setStateListAnimator(null);
        close.setTextSize(12f);
        UiTheme.applyTypeface(close, sp, true);
        close.setTextColor(0xFF0B1120);
        close.setBackground(PixelArt.pixelCard(this, sp, borderCol, 0xFFF5F2FF, 0));
        close.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, dp(38));
        clp.setMargins(0, dp(8), 0, 0);
        modal.addView(close, clp);

        dlg.show();
    }

    private void addReplayBlock(LinearLayout parent, String label, String content, int accentCol, int fillCol) {
        LinearLayout blk = new LinearLayout(this);
        blk.setOrientation(LinearLayout.VERTICAL);
        blk.setPadding(dp(10), dp(8), dp(10), dp(9));
        blk.setBackground(PixelArt.pixelCard(this, sp, fillCol, SkinPack.withAlpha(accentCol, 0xAA), 0));

        TextView k = new TextView(this);
        k.setText(label);
        k.setTextSize(11f);
        k.setTextColor(accentCol);
        UiTheme.applyTypeface(k, sp, true);
        blk.addView(k);

        TextView v = new TextView(this);
        v.setText(content);
        v.setTextSize(12.2f);
        v.setLineSpacing(dp(3), 1f);
        v.setTextColor(0xFFF5F2FF);
        v.setPadding(0, dp(4), 0, 0);
        UiTheme.applyTypeface(v, sp, false);
        blk.addView(v);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(8));
        parent.addView(blk, lp);
    }

    // ---- A2 反哺主线：好感等级解锁猫猫亲笔信 → 一键存入真实备忘！ ----
    private void renderLettersTab(int curLv) {
        Set<String> savedIds = DevCatMeta.getSavedLetterIds(this);

        TextView intro = new TextView(this);
        intro.setText("💌 提升「联系开发者」的好感等级，会解锁猫若依写给你的专属便签；点击按钮即可一键存成「备忘」页里的一条真实收藏备忘！");
        intro.setTextSize(11.5f);
        intro.setTextColor(0xFFC4B5FD);
        intro.setPadding(dp(4), 0, dp(4), dp(10));
        UiTheme.applyTypeface(intro, sp, false);
        bodyList.addView(intro);

        for (final DevCatMeta.RuoyiLetter letter : DevCatMeta.allLetters()) {
            boolean unlocked = curLv >= letter.unlockLv;
            boolean saved = savedIds.contains(letter.id);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(12), dp(11), dp(12), dp(11));
            card.setBackground(PixelArt.pixelCard(this, sp,
                    unlocked ? 0xEE1D1638 : 0xAA131024,
                    unlocked ? 0xFFF472B6 : 0xFF3E3568,
                    unlocked ? 0xFF5EEAD4 : 0));

            LinearLayout hdr = new LinearLayout(this);
            hdr.setOrientation(LinearLayout.HORIZONTAL);
            TextView tvTitle = new TextView(this);
            tvTitle.setText(unlocked ? letter.title : ("🔒 Lv." + letter.unlockLv + " 解锁 · 未拆封的猫猫信件"));
            tvTitle.setTextSize(13f);
            tvTitle.setTextColor(unlocked ? 0xFFFFE4F2 : 0xFF64748B);
            UiTheme.applyTypeface(tvTitle, sp, true);
            hdr.addView(tvTitle, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView badge = new TextView(this);
            badge.setText(unlocked ? (saved ? "✓ 已存备忘" : "Lv." + letter.unlockLv + " 已解锁") : "需 Lv." + letter.unlockLv);
            badge.setTextSize(9.5f);
            badge.setTextColor(unlocked ? (saved ? 0xFF5EEAD4 : 0xFFFDE047) : 0xFF64748B);
            UiTheme.applyTypeface(badge, sp, true);
            hdr.addView(badge);
            card.addView(hdr);

            if (unlocked) {
                TextView body = new TextView(this);
                body.setText(letter.body);
                body.setTextSize(12f);
                body.setLineSpacing(dp(3), 1f);
                body.setTextColor(0xFFE2E8F0);
                body.setPadding(0, dp(7), 0, dp(9));
                UiTheme.applyTypeface(body, sp, false);
                card.addView(body);

                // 附赠全场景 CG 小预览图（点图或下方「查看插画 CG」按钮均可全屏放大欣赏）
                Bitmap cgThumb = loadSpriteNoDpi(letter.cgRes);
                if (cgThumb != null) {
                    FrameLayout thumbFrame = new FrameLayout(this);
                    thumbFrame.setPadding(dp(2), dp(2), dp(2), dp(2));
                    thumbFrame.setBackground(PixelArt.pixelCard(this, sp, 0xFF0B0818, 0xFF7B61FF, 0xFFF472B6));
                    ImageView tiv = new ImageView(this);
                    tiv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    BitmapDrawable tbd = new BitmapDrawable(getResources(), cgThumb);
                    tbd.setFilterBitmap(false);
                    tbd.setAntiAlias(false);
                    tiv.setImageDrawable(tbd);
                    thumbFrame.addView(tiv, new FrameLayout.LayoutParams(-1, dp(138)));

                    TextView capPill = new TextView(this);
                    capPill.setText("🖼 点击横屏全屏赏图");
                    capPill.setTextSize(10f);
                    capPill.setTextColor(0xFFFFF4D6);
                    capPill.setBackgroundColor(0xBB100B22);
                    capPill.setPadding(dp(8), dp(3), dp(8), dp(3));
                    UiTheme.applyTypeface(capPill, sp, true);
                    thumbFrame.addView(capPill, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END));

                    thumbFrame.setClickable(true);
                    thumbFrame.setOnClickListener(v -> openCgViewer(letter));
                    LinearLayout.LayoutParams tflp = new LinearLayout.LayoutParams(-1, -2);
                    tflp.setMargins(0, 0, 0, dp(9));
                    card.addView(thumbFrame, tflp);
                }

                // 双操作按钮：左「🖼 查看插画 CG」 + 右「📝 一键存成备忘」
                LinearLayout btnRow = new LinearLayout(this);
                btnRow.setOrientation(LinearLayout.HORIZONTAL);

                Button cgBtn = new Button(this);
                cgBtn.setText("🖼 查看图片");
                cgBtn.setTextSize(11.5f);
                cgBtn.setAllCaps(false);
                UiTheme.applyTypeface(cgBtn, sp, true);
                cgBtn.setTextColor(0xFFFFF4F9);
                cgBtn.setBackground(PixelArt.pixelCard(this, sp, 0xEE5B2168, 0xFFF472B6, 0xFFFDE047));
                cgBtn.setOnClickListener(v -> openCgViewer(letter));
                LinearLayout.LayoutParams cglp = new LinearLayout.LayoutParams(0, dp(36), 1f);
                cglp.setMargins(0, 0, dp(6), 0);
                btnRow.addView(cgBtn, cglp);

                Button saveBtn = new Button(this);
                saveBtn.setText(saved ? "📝 再存一份备忘" : "📝 存成真实备忘");
                saveBtn.setTextSize(11.5f);
                saveBtn.setAllCaps(false);
                UiTheme.applyTypeface(saveBtn, sp, true);
                saveBtn.setTextColor(0xFF0F172A);
                saveBtn.setBackground(PixelArt.pixelCard(this, sp,
                        saved ? 0xFFA5F3FC : 0xFF5EEAD4, 0xFFFFFFFF, 0));
                saveBtn.setOnClickListener(v -> {
                    boolean ok = DevCatMeta.saveLetterAsRealMemo(this, letter);
                    Toast.makeText(this, ok
                            ? "已把「" + letter.title + "」存入「备忘」页啦 ✨"
                            : "保存失败，请重试", Toast.LENGTH_SHORT).show();
                    if (ok) renderCurrentTab();
                });
                LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(0, dp(36), 1f);
                svlp.setMargins(dp(4), 0, 0, 0);
                btnRow.addView(saveBtn, svlp);

                card.addView(btnRow, new LinearLayout.LayoutParams(-1, -2));
            }

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.setMargins(0, 0, 0, dp(10));
            bodyList.addView(card, clp);
        }
    }

    // ---- A5 成就与隐藏独白分级 ----
    private void renderAchievementsTab(Set<String> unlockedSet, int seenCount, int streakDays) {
        TextView intro = new TextView(this);
        intro.setText("🏆 纯本地离线判定：达成深夜来访、连续 3 天、聊满 50 题、双指捏换装或通关真结局，分别解锁猫若依专属立绘与隐藏独白！");
        intro.setTextSize(11.5f);
        intro.setTextColor(0xFFC4B5FD);
        intro.setPadding(dp(4), 0, dp(4), dp(10));
        UiTheme.applyTypeface(intro, sp, false);
        bodyList.addView(intro);

        for (final DevCatMeta.Achievement a : DevCatMeta.allAchievements()) {
            boolean ok = unlockedSet.contains(a.id);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(11), dp(10), dp(11), dp(10));
            card.setBackground(PixelArt.pixelCard(this, sp,
                    ok ? 0xEE1D173A : 0xAA131024,
                    ok ? 0xFFFDE047 : 0xFF3E3568,
                    ok ? 0xFF5EEAD4 : 0));

            // 左侧小立绘预览
            FrameLayout thumbBox = new FrameLayout(this);
            thumbBox.setBackground(PixelArt.pixelCard(this, sp, 0xFF0E0B1D, ok ? 0xFF7B61FF : 0xFF2D264A, 0));
            if (ok) {
                boolean isCg = a.spriteRes != null && a.spriteRes.startsWith("cg_");
                ImageView iv = new ImageView(this);
                iv.setScaleType(isCg ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
                Bitmap bmp = loadSpriteNoDpi(a.spriteRes);
                if (bmp != null) {
                    BitmapDrawable bd = new BitmapDrawable(getResources(), bmp);
                    bd.setFilterBitmap(false);
                    bd.setAntiAlias(false);
                    iv.setImageDrawable(bd);
                }
                thumbBox.addView(iv, new FrameLayout.LayoutParams(dp(58), dp(74), Gravity.CENTER));
                if (isCg) {
                    card.setClickable(true);
                    card.setOnClickListener(v -> openImageLightbox(a.spriteRes, a.icon + " " + a.title, a.condition));
                }
            } else {
                TextView lock = new TextView(this);
                lock.setText("🔒");
                lock.setTextSize(22f);
                lock.setGravity(Gravity.CENTER);
                thumbBox.addView(lock, new FrameLayout.LayoutParams(-1, -1));
            }
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(64), dp(80));
            tlp.setMargins(0, 0, dp(10), 0);
            card.addView(thumbBox, tlp);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);

            TextView tvTitle = new TextView(this);
            tvTitle.setText(a.icon + " " + a.title + (ok ? "  [已解锁 ★]" : "  [未解锁]"));
            tvTitle.setTextSize(13f);
            tvTitle.setTextColor(ok ? 0xFFFDE047 : 0xFF94A3B8);
            UiTheme.applyTypeface(tvTitle, sp, true);
            info.addView(tvTitle);

            TextView tvCond = new TextView(this);
            String prog = a.condition;
            if (!ok && DevCatMeta.ACH_STREAK_3.equals(a.id)) prog += "（当前 " + streakDays + "/3 天）";
            if (!ok && DevCatMeta.ACH_TOPICS_50.equals(a.id)) prog += "（当前 " + seenCount + "/50 题）";
            tvCond.setText(prog);
            tvCond.setTextSize(10.5f);
            tvCond.setTextColor(0xFF94A3B8);
            tvCond.setPadding(0, dp(3), 0, dp(4));
            UiTheme.applyTypeface(tvCond, sp, false);
            info.addView(tvCond);

            if (ok) {
                TextView tvMono = new TextView(this);
                tvMono.setText(a.monologue);
                tvMono.setTextSize(11.5f);
                tvMono.setLineSpacing(dp(2), 1f);
                tvMono.setTextColor(0xFFF5F2FF);
                UiTheme.applyTypeface(tvMono, sp, false);
                info.addView(tvMono);
            }

            card.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.setMargins(0, 0, 0, dp(10));
            bodyList.addView(card, clp);
        }
    }

    // ---- 每日像素猫猫签文 / 像素塔罗（6 张全场景像素签卡 + 一键存今日备忘） ----
    private void renderFortuneTab() {
        TextView tip = new TextView(this);
        tip.setText("🔮 每天抽一张猫若依手绘的像素塔罗签文！抽中后可一键存进今日备忘，也可免费重摇集齐全部 6 张签卡。");
        tip.setTextSize(11.5f);
        tip.setTextColor(0xFFA5B4FC);
        tip.setPadding(dp(2), 0, dp(2), dp(10));
        UiTheme.applyTypeface(tip, sp, false);
        bodyList.addView(tip);

        final DevCatMeta.FortuneCard today = DevCatMeta.getTodayFortune(this);
        if (today == null) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(dp(16), dp(22), dp(16), dp(20));
            card.setBackground(PixelArt.pixelCard(this, sp, 0xEE1A1536, 0xFFFDE047, 0xFFF472B6));

            TextView ico = new TextView(this);
            ico.setText("🔮✨🐾");
            ico.setTextSize(28f);
            card.addView(ico);

            TextView h = new TextView(this);
            h.setText("今日猫猫像素签 · 尚未抽取");
            h.setTextSize(15f);
            h.setTextColor(0xFFFDE047);
            h.setPadding(0, dp(8), 0, dp(6));
            UiTheme.applyTypeface(h, sp, true);
            card.addView(h);

            TextView sub = new TextView(this);
            sub.setText("日期：" + DevCatMeta.todayYmd() + "  ·  卡池：6 张全场景 16-bit 像素签卡");
            sub.setTextSize(11f);
            sub.setTextColor(0xFF9AF6E6);
            sub.setPadding(0, 0, 0, dp(16));
            UiTheme.applyTypeface(sub, sp, false);
            card.addView(sub);

            Button drawBtn = new Button(this);
            drawBtn.setText("🔮 抽取今日猫猫签文");
            drawBtn.setAllCaps(false);
            drawBtn.setStateListAnimator(null);
            drawBtn.setTextSize(13f);
            UiTheme.applyTypeface(drawBtn, sp, true);
            drawBtn.setTextColor(0xFF0B1120);
            drawBtn.setBackground(PixelArt.pixelCard(this, sp, 0xFFFDE047, 0xFFF5F2FF, 0xFFF472B6));
            drawBtn.setOnClickListener(v -> {
                DevCatMeta.drawFortune(this, false);
                DevCatSfx.playUnlock(this);
                animateFortuneReveal = true;
                renderCurrentTab();
            });
            card.addView(drawBtn, new LinearLayout.LayoutParams(-1, dp(42)));

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.setMargins(0, 0, 0, dp(14));
            bodyList.addView(card, clp);
        } else {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(dp(12), dp(12), dp(12), dp(12));
            card.setBackground(PixelArt.pixelCard(this, sp, 0xEE1B1538, today.accentColor, 0xFF5EEAD4));

            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView gradeBadge = UiComponents.techBadge(this, sp,
                    "【" + today.grade + "】 " + today.stars,
                    today.accentColor, SkinPack.withAlpha(today.accentColor, 0x33), today.accentColor);
            head.addView(gradeBadge);

            TextView ymd = new TextView(this);
            ymd.setText(DevCatMeta.todayYmd());
            ymd.setTextSize(10.5f);
            ymd.setGravity(Gravity.END);
            ymd.setTextColor(0xFF94A3B8);
            UiTheme.applyTypeface(ymd, sp, false);
            head.addView(ymd, new LinearLayout.LayoutParams(0, -2, 1f));
            card.addView(head, new LinearLayout.LayoutParams(-1, -2));

            TextView titleTv = new TextView(this);
            titleTv.setText("🔮 " + today.title);
            titleTv.setTextSize(15f);
            titleTv.setTextColor(0xFFF5F2FF);
            titleTv.setPadding(0, dp(8), 0, dp(10));
            UiTheme.applyTypeface(titleTv, sp, true);
            card.addView(titleTv);

            Bitmap bmp = loadSpriteNoDpi(today.resName);
            FrameLayout fortuneFrame = null;
            if (bmp != null) {
                FrameLayout frame = new FrameLayout(this);
                frame.setBackground(PixelArt.pixelCard(this, sp, 0xFF0E0B1E, today.accentColor, 0));
                frame.setPadding(dp(4), dp(4), dp(4), dp(4));
                ImageView iv = new ImageView(this);
                BitmapDrawable bd = new BitmapDrawable(getResources(), bmp);
                bd.setFilterBitmap(false);
                bd.setAntiAlias(false);
                iv.setImageDrawable(bd);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                frame.addView(iv, new FrameLayout.LayoutParams(dp(220), dp(294)));
                frame.setClickable(true);
                frame.setOnClickListener(v -> openImageLightbox(
                        today.resName,
                        "🔮 【" + today.grade + "】" + today.title,
                        today.stars + "  " + today.advice));
                card.addView(frame, new LinearLayout.LayoutParams(-2, -2));
                fortuneFrame = frame;
            }
            if (animateFortuneReveal && fortuneFrame != null) {
                animateFortuneReveal = false;
                float density = getResources().getDisplayMetrics().density;
                fortuneFrame.setCameraDistance(10000f * density);
                fortuneFrame.setRotationY(-540f);
                fortuneFrame.setScaleX(0.32f);
                fortuneFrame.setScaleY(0.32f);
                fortuneFrame.setTranslationY(-dp(26));
                fortuneFrame.setAlpha(0f);
                fortuneFrame.animate()
                        .rotationY(0f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .translationY(0f)
                        .alpha(1f)
                        .setDuration(720L)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.05f))
                        .start();
                gradeBadge.setAlpha(0f);
                gradeBadge.setScaleX(0.8f);
                gradeBadge.setScaleY(0.8f);
                gradeBadge.animate()
                        .alpha(1f).scaleX(1f).scaleY(1f)
                        .setStartDelay(320L).setDuration(320L).start();
            } else {
                animateFortuneReveal = false;
            }

            TextView adv = new TextView(this);
            adv.setText(today.advice);
            adv.setTextSize(12f);
            adv.setLineSpacing(dp(3), 1f);
            adv.setTextColor(0xFFE2E8F0);
            adv.setPadding(dp(4), dp(10), dp(4), dp(12));
            UiTheme.applyTypeface(adv, sp, false);
            card.addView(adv, new LinearLayout.LayoutParams(-1, -2));

            LinearLayout btns = new LinearLayout(this);
            btns.setOrientation(LinearLayout.HORIZONTAL);

            boolean saved = DevCatMeta.isTodayFortuneSaved(this);
            Button saveBtn = new Button(this);
            saveBtn.setText(saved ? "✓ 已存今日备忘" : "📝 存成今日备忘");
            saveBtn.setAllCaps(false);
            saveBtn.setStateListAnimator(null);
            saveBtn.setTextSize(11.5f);
            UiTheme.applyTypeface(saveBtn, sp, true);
            saveBtn.setTextColor(saved ? 0xFF9AF6E6 : 0xFF0B1120);
            saveBtn.setBackground(PixelArt.pixelCard(this, sp,
                    saved ? 0xCC1B2B2D : 0xFF5EEAD4,
                    saved ? 0xFF5EEAD4 : 0xFFF5F2FF, 0));
            saveBtn.setOnClickListener(v -> {
                DevCatMeta.saveFortuneToMemo(this, today);
                DevCatSfx.playUnlock(this);
                Toast.makeText(this, "已把今日猫猫签存进「备忘」页 ✨", Toast.LENGTH_LONG).show();
                renderCurrentTab();
            });
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(38), 1.15f);
            slp.setMargins(0, 0, dp(8), 0);
            btns.addView(saveBtn, slp);

            Button rerollBtn = new Button(this);
            rerollBtn.setText("✨ 再摇一签");
            rerollBtn.setAllCaps(false);
            rerollBtn.setStateListAnimator(null);
            rerollBtn.setTextSize(11.5f);
            UiTheme.applyTypeface(rerollBtn, sp, true);
            rerollBtn.setTextColor(0xFFF5F2FF);
            rerollBtn.setBackground(PixelArt.pixelCard(this, sp, 0xCC3B1D5E, 0xFFF472B6, 0));
            rerollBtn.setOnClickListener(v -> {
                DevCatMeta.drawFortune(this, true);
                DevCatSfx.playOutfitSwap(this);
                animateFortuneReveal = true;
                renderCurrentTab();
            });
            btns.addView(rerollBtn, new LinearLayout.LayoutParams(0, dp(38), 0.9f));
            card.addView(btns, new LinearLayout.LayoutParams(-1, -2));

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.setMargins(0, 0, 0, dp(14));
            bodyList.addView(card, clp);
        }

        // 底部 6 张全套像素签卡图鉴（3x2 缩略画廊，点击均可全屏放大欣赏）
        TextView galHead = new TextView(this);
        galHead.setText("🃏 像素签卡图鉴（6 张 · 点击任意签卡放大查看）");
        galHead.setTextSize(11.5f);
        galHead.setTextColor(0xFF9AF6E6);
        galHead.setPadding(dp(2), dp(2), dp(2), dp(8));
        UiTheme.applyTypeface(galHead, sp, true);
        bodyList.addView(galHead);

        List<DevCatMeta.FortuneCard> all = DevCatMeta.allFortunes();
        LinearLayout row = null;
        for (int i = 0; i < all.size(); i++) {
            final DevCatMeta.FortuneCard fc = all.get(i);
            if (i % 3 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                rlp.setMargins(0, 0, 0, dp(8));
                bodyList.addView(row, rlp);
            }
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(dp(4), dp(4), dp(4), dp(6));
            cell.setBackground(PixelArt.pixelCard(this, sp, 0xDD17132E, fc.accentColor, 0));
            cell.setClickable(true);
            cell.setOnClickListener(v -> openImageLightbox(
                    fc.resName,
                    "🔮 【" + fc.grade + "】" + fc.title,
                    fc.stars + "  " + fc.advice));

            Bitmap tb = loadSpriteNoDpi(fc.resName);
            if (tb != null) {
                ImageView iv = new ImageView(this);
                BitmapDrawable bd = new BitmapDrawable(getResources(), tb);
                bd.setFilterBitmap(false);
                bd.setAntiAlias(false);
                iv.setImageDrawable(bd);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                cell.addView(iv, new LinearLayout.LayoutParams(-1, dp(112)));
            }
            TextView lbl = new TextView(this);
            lbl.setText(fc.grade);
            lbl.setTextSize(10.5f);
            lbl.setGravity(Gravity.CENTER);
            lbl.setTextColor(fc.accentColor);
            lbl.setPadding(0, dp(4), 0, 0);
            UiTheme.applyTypeface(lbl, sp, true);
            cell.addView(lbl);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i % 3 != 2) clp.setMargins(0, 0, dp(6), 0);
            row.addView(cell, clp);
        }
    }

    // ---- A6 彩蛋总开关 & 8-bit 音效 & 昼夜窗景 & 换装衣橱 & 重置控制中心 ----
    private void renderSwitchesTab() {
        final SharedPreferences p = getSharedPreferences(DevCatMeta.PREF_NAME, Context.MODE_PRIVATE);
        final boolean eggOn = DevCatMeta.isEggMasterEnabled(this);
        final boolean sfxOn = DevCatMeta.isSfxEnabled(this);
        final int bgMode = DevCatMeta.getBgMode(this);
        final boolean yanUnlocked = p.getBoolean("yan_toggle_unlocked", false);
        final boolean yanOn = p.getBoolean("yan_mode_on", true);
        final int curOutfit = DevCatMeta.getOutfitIndex(this);

        // 0A. 8-bit 芯片音效总开关 + 试听
        addDualButtonSwitchCard(
                "🎧 8-bit 复古芯片音效（纯代码合成 · +0 KB 包体）",
                sfxOn ? "当前：已开启（摸头呼噜、换装变身、打字机哒哒声、黑化低频心跳全生效）"
                      : "当前：已静音（完全安静模式，不影响任何画面与互动）",
                sfxOn ? "切换为静音" : "开启 8-bit 音效",
                "🔊 试听音效",
                sfxOn ? 0xFF5EEAD4 : 0xFF94A3B8,
                v -> {
                    boolean next = !sfxOn;
                    DevCatMeta.setSfxEnabled(this, next);
                    if (next) DevCatSfx.playUnlock(this);
                    Toast.makeText(this, next ? "已开启 8-bit 芯片音效 🎧" : "已静音 8-bit 音效 🔇", Toast.LENGTH_SHORT).show();
                    renderCurrentTab();
                },
                v -> {
                    if (!DevCatMeta.isSfxEnabled(this)) {
                        DevCatMeta.setSfxEnabled(this, true);
                    }
                    DevCatSfx.playUnlock(this);
                    Toast.makeText(this, "叮咚～8-bit 小号角试听成功 ♪", Toast.LENGTH_SHORT).show();
                    renderCurrentTab();
                });

        // 0B. 聊天室窗景昼夜切换
        addSwitchCard(
                "🌆 聊天室窗景模式（随现实昼夜流转）",
                "当前模式：【" + DevCatMeta.BG_MODE_LABELS[bgMode] + "】 · 生效画面：" + DevCatMeta.resolveBgShortBadge(this),
                "切换窗景 (" + (bgMode + 1) + "/" + DevCatMeta.BG_MODE_LABELS.length + ")",
                0xFFA78BFA,
                v -> {
                    int next = DevCatMeta.cycleBgMode(this);
                    DevCatSfx.playTap(this);
                    Toast.makeText(this, "窗景已切换为：" + DevCatMeta.BG_MODE_LABELS[next], Toast.LENGTH_SHORT).show();
                    renderCurrentTab();
                });

        // 1. 彩蛋总开关（血腥里世界模式 · 默认开启）
        addSwitchCard(
                "🛡 彩蛋总开关（血腥里世界模式 · 默认开启）",
                eggOn ? "当前：已开启（默认开启 · Lv.15+ 黑化 ≥99% 时触发全站血红假页面与真结局流程）"
                      : "当前：已关闭（纯治愈日常模式，绝不触发全站血红假页面）",
                eggOn ? "点击关闭彩蛋" : "点击开启彩蛋",
                eggOn ? 0xFF5EEAD4 : 0xFF94A3B8,
                v -> {
                    DevCatMeta.setEggMasterEnabled(this, !eggOn);
                    Toast.makeText(this, !eggOn ? "已开启彩蛋演出开关 ✨" : "已关闭彩蛋演出，回到纯日常模式 🌸", Toast.LENGTH_SHORT).show();
                    renderCurrentTab();
                });

        // 2. 病娇模式快捷开关
        addSwitchCard(
                "🔪 病娇模式开关（Lv.15 破功后解锁）",
                yanUnlocked
                        ? (yanOn ? "当前：开启（Lv.15 死亡全红话题 & 亮刀拦截生效）" : "当前：关闭（乖猫猫日常模式）")
                        : "尚未解锁（好感升至 Lv.15 后按返回键选两次「是」即可破功解锁）",
                yanUnlocked ? (yanOn ? "切换为乖猫模式" : "开启病娇模式") : "未解锁",
                yanUnlocked ? (yanOn ? 0xFFFF2A4B : 0xFF5EEAD4) : 0xFF475569,
                v -> {
                    if (!yanUnlocked) {
                        Toast.makeText(this, "好感达到 Lv.15 并在返回弹窗破功后即可解锁哦～", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    p.edit().putBoolean("yan_mode_on", !yanOn).apply();
                    renderCurrentTab();
                });

        // 3. A4 换装衣橱快捷切换（也可在联系开发者页双指捏合切换）
        addSwitchCard(
                "👗 猫若依换装衣橱（联系开发者页支持双指捏合切换！）",
                "当前穿着：【" + DevCatMeta.OUTFIT_NAMES[curOutfit] + "】",
                "切换下一套服装 (" + (curOutfit + 1) + "/4)",
                0xFFC084FC,
                v -> {
                    int next = DevCatMeta.cycleOutfit(this);
                    DevCatMeta.tryUnlockAchievement(this, DevCatMeta.ACH_PINCH_OUTFIT);
                    Toast.makeText(this, "已换装为：" + DevCatMeta.OUTFIT_NAMES[next] + " ✨", Toast.LENGTH_SHORT).show();
                    renderCurrentTab();
                });

        // 4. 一键重置联系开发者进度
        addSwitchCard(
                "↺ 重置「联系开发者」全部进度",
                "清空好感度、四维数值、回忆册、成就与真结局记录重新游玩（绝不影响你的备忘录与圆桌数据）。",
                "↺ 重置全部进度",
                0xFFFDE047,
                v -> new AlertDialog.Builder(this)
                        .setTitle("↺ 确定重置？")
                        .setMessage("将清空联系开发者模块的全部好感、回忆册、成就与结局状态从头重玩，不会动你的备忘录与圆桌数据。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("确定重置", (d, w) -> {
                            RuoyiTakeover.resetAll(this);
                            Toast.makeText(this, "已全部重置，回到最初状态 ✨", Toast.LENGTH_SHORT).show();
                            renderCurrentTab();
                        })
                        .show());
    }

    private void addSwitchCard(String title, String desc, String btnLabel, int accentColor,
                               View.OnClickListener onClick) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(11), dp(12), dp(11));
        card.setBackground(PixelArt.pixelCard(this, sp, 0xEE1B1636, accentColor, accentColor));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(12.8f);
        t.setTextColor(0xFFF5F2FF);
        UiTheme.applyTypeface(t, sp, true);
        card.addView(t);

        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextSize(11f);
        d.setTextColor(0xFFA5B4FC);
        d.setPadding(0, dp(4), 0, dp(8));
        UiTheme.applyTypeface(d, sp, false);
        card.addView(d);

        Button btn = new Button(this);
        btn.setText(btnLabel);
        btn.setTextSize(11.5f);
        btn.setAllCaps(false);
        UiTheme.applyTypeface(btn, sp, true);
        btn.setTextColor(0xFFF5F2FF);
        btn.setBackground(PixelArt.pixelCard(this, sp,
                SkinPack.withAlpha(accentColor, 0x33), accentColor, 0));
        btn.setOnClickListener(onClick);
        card.addView(btn, new LinearLayout.LayoutParams(-1, dp(36)));

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.setMargins(0, 0, 0, dp(10));
        bodyList.addView(card, clp);
    }

    private void addDualButtonSwitchCard(String title, String desc, String leftLabel, String rightLabel,
                                         int accentColor, View.OnClickListener onLeft, View.OnClickListener onRight) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(11), dp(12), dp(11));
        card.setBackground(PixelArt.pixelCard(this, sp, 0xEE1B1636, accentColor, accentColor));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(12.8f);
        t.setTextColor(0xFFF5F2FF);
        UiTheme.applyTypeface(t, sp, true);
        card.addView(t);

        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextSize(11f);
        d.setTextColor(0xFFA5B4FC);
        d.setPadding(0, dp(4), 0, dp(8));
        UiTheme.applyTypeface(d, sp, false);
        card.addView(d);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        Button b1 = new Button(this);
        b1.setText(leftLabel);
        b1.setTextSize(11.5f);
        b1.setAllCaps(false);
        UiTheme.applyTypeface(b1, sp, true);
        b1.setTextColor(0xFFF5F2FF);
        b1.setBackground(PixelArt.pixelCard(this, sp, SkinPack.withAlpha(accentColor, 0x33), accentColor, 0));
        b1.setOnClickListener(onLeft);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, dp(36), 1.2f);
        lp1.setMargins(0, 0, dp(8), 0);
        row.addView(b1, lp1);

        Button b2 = new Button(this);
        b2.setText(rightLabel);
        b2.setTextSize(11.5f);
        b2.setAllCaps(false);
        UiTheme.applyTypeface(b2, sp, true);
        b2.setTextColor(0xFFFDE047);
        b2.setBackground(PixelArt.pixelCard(this, sp, 0xCC2A1F52, 0xFFFDE047, 0));
        b2.setOnClickListener(onRight);
        row.addView(b2, new LinearLayout.LayoutParams(0, dp(36), 0.9f));

        card.addView(row, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.setMargins(0, 0, 0, dp(10));
        bodyList.addView(card, clp);
    }

    private Bitmap loadSpriteNoDpi(String resName) {
        Bitmap ov = UiTheme.current().getBitmap(resName);
        if (ov != null && !ov.isRecycled()) return ov;
        int id = getResources().getIdentifier(resName, "drawable", getPackageName());
        if (id == 0) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false;
        return BitmapFactory.decodeResource(getResources(), id, opts);
    }

    private int dp(int v) {
        return UiTheme.dp(this, v);
    }
}
