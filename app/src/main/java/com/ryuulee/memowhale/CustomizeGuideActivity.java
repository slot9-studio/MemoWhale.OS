package com.ryuulee.memowhale;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 皮肤、工具栏、小游戏与联系开发者自制教程页（双入口统一落地页）。
 *
 * <p>入口：
 * <ul>
 *   <li>工具 → 软件信息（{@link AboutActivity}）</li>
 *   <li>我的 → 皮肤管理（{@link MineActivity}）</li>
 * </ul>
 * 进入后先选择阅读对象（给人类看 / 给 AI Agent 看），并自动把两份 Markdown 同步导出到
 * 本机可访问路径 {@code getExternalFilesDir("guides")/CUSTOMIZE_GUIDE_*.md}，方便 Agent 直接读取或 ADB 拉取。
 */
public class CustomizeGuideActivity extends Activity {

    private static final String ASSET_HUMAN = "guides/CUSTOMIZE_GUIDE_HUMAN.md";
    private static final String ASSET_AGENT = "guides/CUSTOMIZE_GUIDE_AGENT.md";
    private static final String FILE_HUMAN  = "CUSTOMIZE_GUIDE_HUMAN.md";
    private static final String FILE_AGENT  = "CUSTOMIZE_GUIDE_AGENT.md";

    private static final int MODE_CHOOSER = 0;
    private static final int MODE_HUMAN   = 1;
    private static final int MODE_AGENT   = 2;

    private SkinPack sp;
    private int currentMode = MODE_CHOOSER;
    private String humanText = "";
    private String agentText = "";
    private String exportedHumanPath = "";
    private String exportedAgentPath = "";

    private LinearLayout chooserWrap;
    private LinearLayout readerWrap;
    private LinearLayout mdContainer;
    private ScrollView readerScroll;
    private TextView pathBanner;
    private Button tabHumanBtn;
    private Button tabAgentBtn;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);

        humanText = readAssetUtf8(ASSET_HUMAN);
        agentText = readAssetUtf8(ASSET_AGENT);
        exportGuidesToExternal();

        buildUi();
        switchMode(MODE_CHOOSER);
        PixelTransition.playIfNeeded(this);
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
        back.setPadding(dp(10), 0, dp(10), 0);
        back.setOnClickListener(v -> handleBack());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, dp(36));
        blp.setMargins(0, 0, dp(10), 0);
        bar.addView(back, blp);

        bar.addView(new PixelArt.PixelSpriteView(this, PixelArt.SPRITE_SPARK, 2, 0, sp));
        TextView title = new TextView(this);
        title.setText("自制教程");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 2);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.setMargins(dp(6), 0, 0, 0);
        bar.addView(title, tlp);

        TextView badge = UiComponents.techBadge(this, sp, "DIY // GUIDE",
                sp.accentAlt, sp.softTint(sp.accentAlt), sp.accentAlt);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.setMargins(dp(10), 0, 0, 0);
        bar.addView(badge, glp);

        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        // ---- 主内容舞台：模式选择页 + 阅读页互斥显示 ----
        FrameLayout stage = new FrameLayout(this);
        chooserWrap = buildChooserView();
        readerWrap = buildReaderView();
        stage.addView(chooserWrap, new FrameLayout.LayoutParams(-1, -1));
        stage.addView(readerWrap, new FrameLayout.LayoutParams(-1, -1));
        col.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));

        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
    }

    private LinearLayout buildChooserView() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);

        ScrollView sc = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(18), dp(16), dp(26));

        TextView heading = new TextView(this);
        heading.setText("请选择这份自制教程的阅读对象");
        heading.setTextSize(sp.titleSize + 1f);
        heading.setTextColor(sp.text);
        UiTheme.applyTypeface(heading, sp, true);
        box.addView(heading);

        TextView sub = new TextView(this);
        sub.setText("覆盖：.mwhskin 皮肤包 · 动效原理 · P5 工具栏 · 街机小游戏 · 联系开发者（dev.cat）全链路自制指南。");
        sub.setTextSize(sp.metaSize + 0.5f);
        sub.setLineSpacing(dp(3), 1.15f);
        sub.setTextColor(sp.textMuted);
        UiTheme.applyTypeface(sub, sp, false);
        sub.setPadding(0, dp(6), 0, dp(16));
        box.addView(sub);

        // 卡片 1：给人类看
        LinearLayout humanCard = buildModeCard(
                "👤  我是人类 · 看自制教程",
                "HUMAN // 图文步骤版",
                "通俗易懂，手把手教你打包 .mwhskin 皮肤包、配色与动效开关、工具栏图标热换、改 JSON 剧本，以及小游戏与联系开发者的三层魔改方式。",
                sp.accentAlt,
                () -> switchMode(MODE_HUMAN));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.setMargins(0, 0, 0, dp(14));
        box.addView(humanCard, hlp);

        // 卡片 2：给 AI Agent 看
        LinearLayout agentCard = buildModeCard(
                "🤖  我是 AI Agent · 看工程规范",
                "AGENT // 机器规范版",
                "精准源码路径、完整 theme.json v1.1 与题库 JSON Schema、全量可热覆写素材键名表、动效/弹幕/联系开发者源码改造地图与校验清单，支持一键复制全文与路径。",
                0xFFFFD166,
                () -> switchMode(MODE_AGENT));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
        alp.setMargins(0, 0, 0, dp(16));
        box.addView(agentCard, alp);

        // 底部 Agent 快速寻路卡片
        LinearLayout pathCard = new LinearLayout(this);
        pathCard.setOrientation(LinearLayout.VERTICAL);
        pathCard.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.borderStrong(), sp.accent));
        pathCard.setPadding(dp(12), dp(12), dp(12), dp(12));

        TextView pt = new TextView(this);
        pt.setText("📂 Agent 快速定位文件路径");
        pt.setTextSize(sp.metaSize + 1f);
        pt.setTextColor(sp.accentAlt);
        UiTheme.applyTypeface(pt, sp, true);
        pathCard.addView(pt);

        TextView pb = new TextView(this);
        pb.setText(buildPathSummary());
        pb.setTextSize(Math.max(10f, sp.monoSize - 1f));
        pb.setLineSpacing(dp(3), 1.12f);
        pb.setTextColor(sp.textMuted);
        pb.setTextIsSelectable(true);
        UiTheme.applyTypeface(pb, sp, false);
        pb.setPadding(0, dp(6), 0, dp(10));
        pathCard.addView(pb);

        LinearLayout pathBtns = new LinearLayout(this);
        pathBtns.setOrientation(LinearLayout.HORIZONTAL);

        Button cpPath = makeMiniBtn("[ 复制 Agent 路径 ]", sp.accentAlt, sp.softTint(sp.accentAlt), v -> {
            copyClip("备忘鲸 Agent 规范路径", buildPathSummary());
            Toast.makeText(this, "已复制 Agent 文件路径 📋", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, dp(38), 1f);
        p1.setMargins(0, 0, dp(6), 0);
        pathBtns.addView(cpPath, p1);

        Button cpAgent = makeMiniBtn("[ 直接复制 Agent 全文 ]", 0xFFFFD166, SkinPack.withAlpha(0xFFFFD166, 0x24), v -> {
            copyClip("备忘鲸 Agent 自制规范", agentText);
            Toast.makeText(this, "已复制完整 Agent 规范，可直接发给 AI 🤖", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, dp(38), 1f);
        p2.setMargins(dp(6), 0, 0, 0);
        pathBtns.addView(cpAgent, p2);

        pathCard.addView(pathBtns, new LinearLayout.LayoutParams(-1, -2));
        box.addView(pathCard, new LinearLayout.LayoutParams(-1, -2));

        sc.addView(box);
        outer.addView(sc, new LinearLayout.LayoutParams(-1, -1));
        return outer;
    }

    private LinearLayout buildModeCard(String title, String tag, String desc, int accent, Runnable onTap) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(PixelArt.pixelCard(this, sp, sp.surface, accent, accent));
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> onTap.run());

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(sp.bodySize + 1f);
        tvTitle.setTextColor(sp.text);
        UiTheme.applyTypeface(tvTitle, sp, true);
        head.addView(tvTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView pill = UiComponents.techBadge(this, sp, tag, accent, SkinPack.withAlpha(accent, 0x24), accent);
        head.addView(pill);
        card.addView(head, new LinearLayout.LayoutParams(-1, -2));

        TextView tvDesc = new TextView(this);
        tvDesc.setText(desc);
        tvDesc.setTextSize(sp.metaSize + 0.5f);
        tvDesc.setLineSpacing(dp(3), 1.18f);
        tvDesc.setTextColor(sp.textMuted);
        UiTheme.applyTypeface(tvDesc, sp, false);
        tvDesc.setPadding(0, dp(8), 0, dp(10));
        card.addView(tvDesc);

        TextView go = new TextView(this);
        go.setText("▸ 点击进入阅读");
        go.setTextSize(sp.metaSize + 0.5f);
        go.setTextColor(accent);
        UiTheme.applyTypeface(go, sp, true);
        card.addView(go);

        return card;
    }

    private LinearLayout buildReaderView() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        // 顶部快捷切换条
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setPadding(dp(12), dp(8), dp(12), dp(8));
        tabRow.setBackgroundColor(SkinPack.withAlpha(sp.surface, 0xDD));

        Button rechoose = makeMiniBtn("↩ 重选", sp.textMuted, sp.inset(), v -> switchMode(MODE_CHOOSER));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, dp(34));
        rlp.setMargins(0, 0, dp(6), 0);
        rechoose.setPadding(dp(10), 0, dp(10), 0);
        tabRow.addView(rechoose, rlp);

        tabHumanBtn = makeMiniBtn("👤 人类版", sp.accentAlt, sp.inset(), v -> switchMode(MODE_HUMAN));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(0, dp(34), 1f);
        hlp.setMargins(0, 0, dp(6), 0);
        tabRow.addView(tabHumanBtn, hlp);

        tabAgentBtn = makeMiniBtn("🤖 Agent 版", 0xFFFFD166, sp.inset(), v -> switchMode(MODE_AGENT));
        tabRow.addView(tabAgentBtn, new LinearLayout.LayoutParams(0, dp(34), 1f));
        wrap.addView(tabRow, new LinearLayout.LayoutParams(-1, -2));

        // 路径与一键复制条
        LinearLayout actionStrip = new LinearLayout(this);
        actionStrip.setOrientation(LinearLayout.VERTICAL);
        actionStrip.setPadding(dp(12), dp(6), dp(12), dp(8));
        actionStrip.setBackgroundColor(SkinPack.withAlpha(sp.page, 0xEE));

        pathBanner = new TextView(this);
        pathBanner.setTextSize(Math.max(9.5f, sp.monoSize - 1.5f));
        pathBanner.setTextColor(sp.textMuted);
        pathBanner.setLineSpacing(dp(2), 1.1f);
        pathBanner.setTextIsSelectable(true);
        UiTheme.applyTypeface(pathBanner, sp, false);
        actionStrip.addView(pathBanner, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout copyRow = new LinearLayout(this);
        copyRow.setOrientation(LinearLayout.HORIZONTAL);
        copyRow.setPadding(0, dp(6), 0, 0);

        Button cpPath = makeMiniBtn("[ 📂 复制文件路径 ]", sp.accentAlt, sp.softTint(sp.accentAlt), v -> {
            String p = (currentMode == MODE_AGENT) ? buildPathSummary() : buildHumanPathSummary();
            copyClip("自制教程路径", p);
            Toast.makeText(this, "已复制文件路径 📂", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(0, dp(34), 1f);
        c1.setMargins(0, 0, dp(6), 0);
        copyRow.addView(cpPath, c1);

        Button cpAll = makeMiniBtn("[ 📋 复制整篇教程 ]", sp.accentPink, sp.softTint(sp.accentPink), v -> {
            String txt = (currentMode == MODE_AGENT) ? agentText : humanText;
            copyClip(currentMode == MODE_AGENT ? "备忘鲸 Agent 规范" : "备忘鲸人类自制教程", txt);
            Toast.makeText(this, "已复制整篇 Markdown 📋", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(0, dp(34), 1f);
        c2.setMargins(dp(6), 0, 0, 0);
        copyRow.addView(cpAll, c2);

        actionStrip.addView(copyRow, new LinearLayout.LayoutParams(-1, -2));
        wrap.addView(actionStrip, new LinearLayout.LayoutParams(-1, -2));

        View div = new View(this);
        div.setBackgroundColor(SkinPack.withAlpha(sp.accentAlt, 0x44));
        wrap.addView(div, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));

        readerScroll = new ScrollView(this);
        mdContainer = new LinearLayout(this);
        mdContainer.setOrientation(LinearLayout.VERTICAL);
        mdContainer.setPadding(dp(14), dp(12), dp(14), dp(36));
        readerScroll.addView(mdContainer, new FrameLayout.LayoutParams(-1, -2));
        wrap.addView(readerScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        return wrap;
    }

    private void switchMode(int mode) {
        currentMode = mode;
        boolean inChooser = (mode == MODE_CHOOSER);
        chooserWrap.setVisibility(inChooser ? View.VISIBLE : View.GONE);
        readerWrap.setVisibility(inChooser ? View.GONE : View.VISIBLE);
        if (inChooser) return;

        boolean isAgent = (mode == MODE_AGENT);
        styleTabButton(tabHumanBtn, !isAgent, sp.accentAlt);
        styleTabButton(tabAgentBtn, isAgent, 0xFFFFD166);
        pathBanner.setText(isAgent ? buildPathSummary() : buildHumanPathSummary());
        renderMarkdown(isAgent ? agentText : humanText);
        if (readerScroll != null) readerScroll.post(() -> readerScroll.scrollTo(0, 0));
    }

    private void styleTabButton(Button btn, boolean active, int accent) {
        btn.setTextColor(active ? 0xFF0B1120 : sp.textMuted);
        btn.setBackground(PixelArt.pixelCard(this, sp,
                active ? accent : sp.inset(),
                active ? 0xFFFFFFFF : sp.border, 0));
    }

    /** 轻量 Markdown 渲染器：高亮标题、代码块、表格、引用与列表，全文支持长按划词复制。 */
    private void renderMarkdown(String md) {
        mdContainer.removeAllViews();
        if (md == null || md.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setText("文档加载失败");
            tv.setTextColor(sp.err);
            mdContainer.addView(tv);
            return;
        }
        String[] lines = md.replace("\r\n", "\n").split("\n", -1);
        boolean inCode = false;
        StringBuilder codeBuf = new StringBuilder();
        StringBuilder paraBuf = new StringBuilder();

        for (String raw : lines) {
            if (raw.trim().startsWith("```")) {
                flushParagraph(paraBuf);
                if (!inCode) {
                    inCode = true;
                    codeBuf.setLength(0);
                } else {
                    inCode = false;
                    addCodeBlock(codeBuf.toString());
                    codeBuf.setLength(0);
                }
                continue;
            }
            if (inCode) {
                if (codeBuf.length() > 0) codeBuf.append('\n');
                codeBuf.append(raw);
                continue;
            }
            String trimmed = raw.trim();
            if (trimmed.isEmpty()) {
                flushParagraph(paraBuf);
                continue;
            }
            if (trimmed.equals("---")) {
                flushParagraph(paraBuf);
                View hr = new View(this);
                hr.setBackgroundColor(SkinPack.withAlpha(sp.accentAlt, 0x44));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
                lp.setMargins(0, dp(10), 0, dp(10));
                mdContainer.addView(hr, lp);
                continue;
            }
            if (trimmed.startsWith("# ")) {
                flushParagraph(paraBuf);
                addHeading(trimmed.substring(2).trim(), sp.titleSize + 1f, 0xFFFFD166, 12);
                continue;
            }
            if (trimmed.startsWith("## ")) {
                flushParagraph(paraBuf);
                addHeading(trimmed.substring(3).trim(), sp.bodySize + 1.5f, sp.accentAlt, 14);
                continue;
            }
            if (trimmed.startsWith("### ") || trimmed.startsWith("#### ")) {
                flushParagraph(paraBuf);
                int cut = trimmed.indexOf(' ') + 1;
                addHeading(trimmed.substring(cut).trim(), sp.bodySize, sp.accentPink, 10);
                continue;
            }
            if (trimmed.startsWith("> ")) {
                flushParagraph(paraBuf);
                addQuote(trimmed.substring(2).trim());
                continue;
            }
            if (paraBuf.length() > 0) paraBuf.append('\n');
            paraBuf.append(raw);
        }
        if (inCode && codeBuf.length() > 0) addCodeBlock(codeBuf.toString());
        flushParagraph(paraBuf);
    }

    private void addHeading(String text, float sizeSp, int color, int topPadDp) {
        TextView tv = new TextView(this);
        tv.setText(cleanInlineMd(text));
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        tv.setTextIsSelectable(true);
        UiTheme.applyTypeface(tv, sp, true);
        tv.setPadding(0, dp(topPadDp), 0, dp(4));
        mdContainer.addView(tv, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addQuote(String text) {
        TextView tv = new TextView(this);
        tv.setText(cleanInlineMd(text));
        tv.setTextSize(sp.metaSize + 0.5f);
        tv.setLineSpacing(dp(3), 1.18f);
        tv.setTextColor(sp.text);
        tv.setTextIsSelectable(true);
        UiTheme.applyTypeface(tv, sp, false);
        tv.setBackground(PixelArt.pixelCard(this, sp, sp.softTint(sp.accent), sp.accent, 0));
        tv.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(4), 0, dp(6));
        mdContainer.addView(tv, lp);
    }

    private void addCodeBlock(String code) {
        TextView tv = new TextView(this);
        tv.setText(code);
        tv.setTextSize(Math.max(10f, sp.monoSize - 1f));
        tv.setLineSpacing(dp(2), 1.14f);
        tv.setTextColor(0xFF9BF5D6);
        tv.setTextIsSelectable(true);
        UiTheme.applyTypeface(tv, sp, false);
        tv.setBackground(PixelArt.pixelCard(this, sp, sp.inset(), sp.borderStrong(), 0));
        tv.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(4), 0, dp(8));
        mdContainer.addView(tv, lp);
    }

    private void flushParagraph(StringBuilder buf) {
        if (buf.length() == 0) return;
        TextView tv = new TextView(this);
        tv.setText(cleanInlineMd(buf.toString()));
        tv.setTextSize(sp.metaSize + 1f);
        tv.setLineSpacing(dp(3), 1.22f);
        tv.setTextColor(sp.textBody());
        tv.setTextIsSelectable(true);
        UiTheme.applyTypeface(tv, sp, false);
        tv.setPadding(0, dp(2), 0, dp(6));
        mdContainer.addView(tv, new LinearLayout.LayoutParams(-1, -2));
        buf.setLength(0);
    }

    private static String cleanInlineMd(String s) {
        return s.replace("**", "");
    }

    private Button makeMiniBtn(String text, int fg, int bg, View.OnClickListener onClick) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setTextSize(Math.max(10.5f, sp.metaSize));
        b.setTextColor(fg);
        UiTheme.applyTypeface(b, sp, true);
        b.setBackground(PixelArt.pixelCard(this, sp, bg, fg, 0));
        b.setOnClickListener(onClick);
        return b;
    }

    private String buildPathSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("源码仓：docs/").append(FILE_AGENT).append('\n');
        sb.append("APK 内：app/src/main/assets/").append(ASSET_AGENT).append('\n');
        if (!exportedAgentPath.isEmpty()) {
            sb.append("手机本机：").append(exportedAgentPath);
        }
        return sb.toString();
    }

    private String buildHumanPathSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("源码仓：docs/").append(FILE_HUMAN).append('\n');
        sb.append("APK 内：app/src/main/assets/").append(ASSET_HUMAN).append('\n');
        if (!exportedHumanPath.isEmpty()) {
            sb.append("手机本机：").append(exportedHumanPath);
        }
        return sb.toString();
    }

    private void exportGuidesToExternal() {
        try {
            File dir = getExternalFilesDir("guides");
            if (dir == null) dir = new File(getFilesDir(), "guides");
            if (!dir.exists()) dir.mkdirs();
            File fh = new File(dir, FILE_HUMAN);
            File fa = new File(dir, FILE_AGENT);
            writeUtf8(fh, humanText);
            writeUtf8(fa, agentText);
            exportedHumanPath = fh.getAbsolutePath();
            exportedAgentPath = fa.getAbsolutePath();
        } catch (Throwable ignored) { }
    }

    private static void writeUtf8(File f, String content) {
        if (content == null || content.isEmpty()) return;
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) { }
    }

    private String readAssetUtf8(String assetPath) {
        try (InputStream is = getAssets().open(assetPath);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }

    private void copyClip(String label, String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(label, text));
    }

    private void handleBack() {
        if (currentMode != MODE_CHOOSER) {
            switchMode(MODE_CHOOSER);
        } else {
            finish();
        }
    }

    @Override public void onBackPressed() {
        handleBack();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
