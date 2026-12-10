package com.ryuulee.memowhale;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ryuulee.memowhale.ui.PixelArt;
import com.ryuulee.memowhale.ui.PixelTransition;
import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiComponents;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

import java.util.ArrayList;
import java.util.List;

/**
 * 面板五 · 终端 OS 桌面工作台（TOOLBOX / P5）。
 *
 * <p>采用赛博终端 OS 桌面图标排布：每个工具模块都是一枚带独立像素大图标 + 短标签的桌面快捷方式，
 * 直接排布在霓虹网格壁纸上；保留 {@link #addModule(String, String, View.OnClickListener)} 签名不变，
 * 后续若离或若依新增任何工具，一行挂载即可自动落位桌面下一格。
 */
public class ToolboxActivity extends Activity {

    private static final int DESKTOP_COLS = 3;

    private static final class ModuleEntry {
        final String name;
        final String shortTag;
        final String iconKey;
        final View.OnClickListener onClick;
        ModuleEntry(String name, String shortTag, String iconKey, View.OnClickListener onClick) {
            this.name = name;
            this.shortTag = shortTag;
            this.iconKey = iconKey;
            this.onClick = onClick;
        }
    }

    private SkinPack sp;
    private LinearLayout desktopGrid;
    private final List<ModuleEntry> modules = new ArrayList<>();
    private boolean renderedTakeover = false;

    /** 神秘入口将来直接调这个（页面不依赖入口形态）。 */
    public static void open(Activity from) {
        PixelTransition.switchTab(from, ToolboxActivity.class, false);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        buildUi();
    }

    @Override protected void onResume() {
        super.onResume();
        boolean curTakeover = RuoyiTakeover.isActive(this);
        if (!UiTheme.current().id.equals(sp.id) || curTakeover != renderedTakeover) {
            sp = UiTheme.current();
            buildUi();
        }
    }

    private void buildUi() {
        renderedTakeover = RuoyiTakeover.isActive(this);
        if (renderedTakeover) {
            OtherworldFakePages.applyCrimsonSystemBars(this);
        } else {
            UiTheme.applySystemBars(this, sp);
        }
        modules.clear();
        FrameLayout root = new FrameLayout(this);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));
        if (renderedTakeover) {
            root.addView(new OtherworldFakePages.CrimsonRuinBgView(this, true),
                    new FrameLayout.LayoutParams(-1, -1));
        } else if (sp.ambientGlow && sp.ambientGlowAlpha > 0) {
            root.addView(new PixelArt.AmbientNeonGlowView(this, sp), new FrameLayout.LayoutParams(-1, -1));
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // ---- 顶栏 ----
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(sp.spaceLg), dp(14), dp(14), dp(sp.spaceLg));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        PixelArt.PixelSpriteView tool = new PixelArt.PixelSpriteView(this, PixelArt.SPRITE_TAB_TOOL, 2, 0, sp);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.setMargins(0, 0, dp(sp.spaceSm), 0);
        bar.addView(tool, tl);

        TextView liteToggle = new TextView(this);
        liteToggle.setText(Settings.liteMode(this) ? "极简 ✦" : "全部");
        liteToggle.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(liteToggle, sp, true);
        liteToggle.setTextColor(Settings.liteMode(this) ? sp.accent : sp.textMuted);
        liteToggle.setPadding(dp(8), dp(4), dp(8), dp(4));
        liteToggle.setOnClickListener(v -> {
            Settings.setLiteMode(ToolboxActivity.this, !Settings.liteMode(ToolboxActivity.this));
            buildUi();
        });

        TextView title = new TextView(this);
        title.setText("工具");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 4);
        bar.addView(title);
        LinearLayout.LayoutParams liteLp = new LinearLayout.LayoutParams(-2, -2);
        liteLp.setMargins(dp(10), 0, 0, 0);
        bar.addView(liteToggle, liteLp);

        TextView badge = UiComponents.tutorialBadge(this, sp, TutorialActivity.PAGE_TOOLBOX, sp.accentAlt);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.setMargins(dp(8), 0, 0, 0);
        bar.addView(badge, blp);

        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        if (sp.isPixelMode()) {
            bar.addView(new PixelArt.PixelSpriteView(this, PixelArt.SPRITE_GAMEPAD, 2, 0, sp));
        }
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        // ---- 极简一行 OS 桌面状态栏（替代旧版冗长说明窗与重复 SYSINFO 窗） ----
        LinearLayout statusStrip = new LinearLayout(this);
        statusStrip.setOrientation(LinearLayout.HORIZONTAL);
        statusStrip.setGravity(Gravity.CENTER_VERTICAL);
        statusStrip.setBackgroundColor(sp.isDark()
                ? SkinPack.withAlpha(sp.chrome(), 0xCC)
                : SkinPack.withAlpha(sp.surfaceAlt, 0xEC));
        statusStrip.setPadding(dp(14), dp(7), dp(14), dp(7));

        TextView osPrompt = new TextView(this);
        osPrompt.setText("▸ DESKTOP://TOOLS");
        osPrompt.setTextSize(10.5f);
        UiTheme.applyTypeface(osPrompt, sp, true);
        osPrompt.setTextColor(sp.accentAlt);
        statusStrip.addView(osPrompt, new LinearLayout.LayoutParams(0, -2, 1));

        TextView envTag = new TextView(this);
        envTag.setText(buildCompactEnv());
        envTag.setTextSize(10f);
        UiTheme.applyTypeface(envTag, sp, false);
        envTag.setTextColor(sp.textMuted);
        envTag.setSingleLine(true);
        statusStrip.addView(envTag);

        col.addView(statusStrip, new LinearLayout.LayoutParams(-1, -2));

        View stripLine = new View(this);
        stripLine.setBackgroundColor(SkinPack.withAlpha(sp.accentAlt, 0x44));
        col.addView(stripLine, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));

        // ---- 终端 OS 桌面图标区（3 列大图标网格，支持顺滑向下滚动不裁切底行） ----
        ScrollView sc = new ScrollView(this);
        sc.setClipToPadding(false);
        desktopGrid = new LinearLayout(this);
        desktopGrid.setOrientation(LinearLayout.VERTICAL);
        desktopGrid.setPadding(dp(12), dp(14), dp(12), dp(36));

        // ---- 工具模块（显式挂载 5 个新工具专属图标+短标签 + 独立「回忆册」入口）----
        addModule("回收站", "24 小时内删掉的备忘 / 轮次 / 回答，可以从这里捞回来。",
                v -> startActivity(new Intent(ToolboxActivity.this, TrashActivity.class)));

        addModule("软件信息", "版本 / 包名 / 设备 / 屏幕 / 皮肤 / 数据文件大小与最后修改时间。",
                v -> startActivity(new Intent(ToolboxActivity.this, AboutActivity.class)));

        addModule("自检", "health.exe", "selfcheck",
                v -> startActivity(new Intent(ToolboxActivity.this, HealthActivity.class)));

        addModule("备份与恢复", "backup.zip", "backup",
                v -> startActivity(new Intent(ToolboxActivity.this, BackupActivity.class)));

        addModule("导出文本", "export.md", "export",
                v -> startActivity(new Intent(ToolboxActivity.this, ExportActivity.class)));

        addModule("提醒", "remind.bell", "remind",
                v -> startActivity(new Intent(ToolboxActivity.this, ReminderActivity.class)));

        addModule("钱包", "wallet.ledger", "wallet",
                v -> startActivity(new Intent(ToolboxActivity.this, WalletActivity.class)));

        addModule("圆桌账单", "bill.log", "bill",
                v -> startActivity(new Intent(ToolboxActivity.this, BillActivity.class)));

        addModule("搜索", "find.exe", "search",
                v -> startActivity(new Intent(ToolboxActivity.this, SearchActivity.class)));

        addModule("街机模式", "arcade.exe", "shooter",
                v -> startActivity(new Intent(ToolboxActivity.this, ShooterActivity.class)));

        addModule("随机决定器", "luck.exe", "decider",
                v -> startActivity(new Intent(ToolboxActivity.this, DeciderActivity.class)));

        addModule("舞萌小助手", "maimai.exe", "maimai",
                v -> startActivity(new Intent(ToolboxActivity.this, MaimaiActivity.class)));

        addModule("画板", "全屏赛博手绘与像素画板：支持画笔、像素、荧光、图形、填色、吸管、橡皮与双指缩放。",
                v -> startActivity(new Intent(ToolboxActivity.this, PaintActivity.class)));

        addModule("画篓子", "存放你的草稿与成品画作，点击编辑无损续画，长按在草稿与成品之间互移。",
                v -> startActivity(new Intent(ToolboxActivity.this, PaintGalleryActivity.class)));

        addModule("拼豆图纸", "导入任意图片自动生成纯色块像素拼豆图纸，支持格数、用色上限、色号统计与导出相册。",
                v -> startActivity(new Intent(ToolboxActivity.this, PerlerBeadActivity.class)));

        addModule("火星语", "输入一段文字自动生成 9 版火星文与奇怪花体字，一键复制直接拿去用。",
                v -> startActivity(new Intent(ToolboxActivity.this, MartianTextActivity.class)));

        addModule("保险箱", "密码解锁的本地 AES-256-GCM 密文保险箱，专放重要机密条目，离页自动上锁。",
                v -> startActivity(new Intent(ToolboxActivity.this, VaultActivity.class)));

        addModule("加密室", "收录 AES-256-GCM/CBC、RC4、XOR、SHA/HMAC、凯撒/维吉尼亚/摩斯/Base64/盲文/零宽隐写等 24 种主流密码学工具与连环套娃加密。",
                v -> startActivity(new Intent(ToolboxActivity.this, CryptoLabActivity.class)));

        addModule("联系开发者", "狂点叫醒熟睡中的像素猫若依，开启专属离线对话伙伴与隐藏彩蛋！",
                v -> startActivity(new Intent(ToolboxActivity.this, ContactDevActivity.class)));

        addModule("回忆册", "album.cat", "album",
                v -> startActivity(new Intent(ToolboxActivity.this, DevCatAlbumActivity.class)));

        if (renderedTakeover) {
            addModule(RuoyiTakeover.MYSTERY_NAME, RuoyiTakeover.MYSTERY_TAG, RuoyiTakeover.MYSTERY_ICON,
                    v -> startActivity(new Intent(ToolboxActivity.this, AbyssWalkActivity.class)));
        }

        sc.addView(desktopGrid);
        col.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));

        col.addView(BottomBar.build(this, BottomBar.TOOLBOX), new LinearLayout.LayoutParams(-1, -2));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        PixelTransition.playIfNeeded(this);
    }

    private String buildCompactEnv() {
        String code = "?";
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            code = pi.versionName + " (" + pi.versionCode + ")";
        } catch (Throwable ignored) { }
        return code + " · " + (sp.isPixelMode() ? "8-BIT" : "FLAT");
    }

    /**
     * 往桌面挂一枚工具图标（与若离约定的签名完全兼容，自动匹配专属像素桌面图标）。
     */
    public void addModule(String name, String desc, View.OnClickListener onClick) {
        String iconKey = inferIconKey(name);
        String shortTag = inferShortTag(name);
        addModule(name, shortTag, iconKey, onClick);
    }

    /** 显式指定图标键与副标签的挂载重载。 */
    public void addModule(String name, String shortTag, String iconKey, View.OnClickListener onClick) {
        modules.add(new ModuleEntry(name, shortTag, iconKey, onClick));
        renderDesktopGrid();
    }

    private static String inferIconKey(String name) {
        if (name == null) return "app";
        if (name.contains("回收")) return "trash";
        if (name.contains("信息") || name.contains("关于")) return "about";
        if (name.contains("篓")) return "basket";
        if (name.contains("拼豆")) return "perler";
        if (name.contains("火星")) return "martian";
        if (name.contains("保险")) return "vault";
        if (name.contains("加密") || name.contains("密码")) return "crypto";
        if (name.contains("开发者") || name.contains("联系")) return "devcat";
        if (name.contains("绘") || name.contains("画")) return "paint";
        if (name.contains("自检")) return "selfcheck";
        if (name.contains("备份")) return "backup";
        if (name.contains("搜索")) return "search";
        if (name.contains("账单")) return "bill";
        if (name.contains("导出")) return "export";
        if (name.contains("提醒")) return "remind";
        if (name.contains("回忆")) return "album";
        if (name.contains("雷霆") || name.contains("战机") || name.contains("街机")) return "shooter";
        if (name.contains("决定") || name.contains("转盘") || name.contains("随机")) return "decider";
        if (name.contains("舞萌") || name.contains("maimai")) return "maimai";
        return "app";
    }

    private static String inferShortTag(String name) {
        if (name == null) return "app.exe";
        if (name.contains("回收")) return "trash.bin";
        if (name.contains("信息") || name.contains("关于")) return "sys.info";
        if (name.contains("篓")) return "gallery.box";
        if (name.contains("拼豆")) return "perler.px";
        if (name.contains("火星")) return "mars.txt";
        if (name.contains("保险")) return "vault.sec";
        if (name.contains("加密") || name.contains("密码")) return "cipher.key";
        if (name.contains("开发者") || name.contains("联系")) return "dev.cat";
        if (name.contains("回忆")) return "album.cat";
        if (name.contains("雷霆") || name.contains("战机") || name.contains("街机")) return "arcade.exe";
        if (name.contains("决定") || name.contains("转盘") || name.contains("随机")) return "luck.exe";
        if (name.contains("舞萌") || name.contains("maimai")) return "maimai.exe";
        if (name.contains("自检")) return "health.exe";
        if (name.contains("备份")) return "backup.zip";
        if (name.contains("导出")) return "export.md";
        if (name.contains("提醒")) return "remind.bell";
        if (name.contains("账单")) return "bill.log";
        if (name.contains("搜索")) return "find.exe";
        if (name.contains("绘") || name.contains("画")) return "paint.exe";
        return "tool.exe";
    }

    private void renderDesktopGrid() {
        if (desktopGrid == null) return;
        desktopGrid.removeAllViews();

        if (modules.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("DESKTOP EMPTY");
            empty.setTextSize(sp.metaSize);
            UiTheme.applyTypeface(empty, sp, false);
            empty.setTextColor(sp.textMuted);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(40), 0, dp(40));
            desktopGrid.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            return;
        }

        // 极简模式：只留最前面 8 个（藏掉街机/画板/拼豆/火星语这类华丽功能）
        final int total = Settings.liteMode(this) ? Math.min(8, modules.size()) : modules.size();
        LinearLayout row = null;
        for (int i = 0; i < total; i++) {
            if (i % DESKTOP_COLS == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.TOP);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                rlp.setMargins(0, 0, 0, dp(14));
                desktopGrid.addView(row, rlp);
            }
            row.addView(buildDesktopIconTile(modules.get(i), i),
                    new LinearLayout.LayoutParams(0, -2, 1f));
        }
        // 补足末行空占位，保证图标像 PC 桌面一样左对齐网格排布
        int rem = total % DESKTOP_COLS;
        if (rem != 0 && row != null) {
            for (int j = rem; j < DESKTOP_COLS; j++) {
                row.addView(new View(this), new LinearLayout.LayoutParams(0, dp(1), 1f));
            }
        }
    }

    private View buildDesktopIconTile(final ModuleEntry mod, int index) {
        boolean isMystery = RuoyiTakeover.MYSTERY_ICON.equals(mod.iconKey);
        int[] accents = { sp.accentAlt, sp.accent, sp.accentPink, sp.ok };
        int accent = isMystery ? 0xFF3B82F6 : accents[index % accents.length];

        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(dp(4), dp(6), dp(4), dp(6));
        tile.setClickable(true);
        tile.setFocusable(true);
        tile.setContentDescription(mod.name);
        tile.setOnClickListener(mod.onClick);

        // 桌面图标玻璃底托（68x68dp 像素/扁平自适应方框，深浅皮肤都清晰）
        FrameLayout iconBox = new FrameLayout(this);
        int tileFill = isMystery
                ? 0xEE08060E
                : (sp.isDark() ? SkinPack.withAlpha(sp.surface, 0xD8) : SkinPack.withAlpha(sp.surface, 0xF5));
        int tileBorder = isMystery
                ? 0xFFDC2626
                : (sp.isDark() ? SkinPack.withAlpha(accent, 0xCC) : sp.borderStrong());
        iconBox.setBackground(PixelArt.pixelCard(this, sp,
                tileFill,
                tileBorder,
                isMystery ? 0xFF3B82F6 : accent));
        iconBox.setPadding(dp(isMystery ? 6 : 10), dp(isMystery ? 6 : 10), dp(isMystery ? 6 : 10), dp(isMystery ? 6 : 10));

        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Drawable d = UiDrawables.osDesktopIconDrawable(this, mod.iconKey, sp);
        if (d != null) iv.setImageDrawable(d);
        int iconSz = dp(isMystery ? 52 : 44);
        FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams(iconSz, iconSz);
        ivLp.gravity = Gravity.CENTER;
        iconBox.addView(iv, ivLp);

        tile.addView(iconBox, new LinearLayout.LayoutParams(dp(68), dp(68)));

        // 桌面图标主名称（暗底配柔和暗影，亮底清净无糊边）
        TextView lbl = new TextView(this);
        lbl.setText(mod.name);
        lbl.setTextSize(sp.metaSize + 1f);
        lbl.setTextColor(isMystery ? 0xFF93C5FD : sp.text);
        UiTheme.applyTypeface(lbl, sp, true);
        lbl.setGravity(Gravity.CENTER);
        lbl.setSingleLine(true);
        if (sp.isDark()) {
            lbl.setShadowLayer(2f, 0f, dp(1), 0xEE080714);
        }
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-2, -2);
        llp.setMargins(0, dp(7), 0, 0);
        tile.addView(lbl, llp);

        // 桌面终端风小扩展名（trash.bin / sys.info）
        TextView sub = new TextView(this);
        sub.setText(mod.shortTag);
        sub.setTextSize(9.5f);
        sub.setTextColor(sp.isDark()
                ? SkinPack.withAlpha(accent, 0xCC)
                : SkinPack.blend(accent, sp.textMuted, 0.35f));
        UiTheme.applyTypeface(sub, sp, false);
        sub.setGravity(Gravity.CENTER);
        sub.setSingleLine(true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, -2);
        slp.setMargins(0, dp(2), 0, 0);
        tile.addView(sub, slp);

        return tile;
    }

    /**
     * 2026-11-27：P5 的返回键回「备忘」，不像以前那样一路 finish 到系统桌面。
     * 用户问过"退到桌面是手机桌面吗"——是 launcher；这里改成回 App 内首页。
     */
    @Override public void onBackPressed() {
        startActivity(new Intent(ToolboxActivity.this, MainActivity.class));
        finish();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
