package com.ryuulee.memowhale;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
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

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 软件信息（面板五的第二个工具）。
 *
 * <p>把「这个包到底是什么」一次说清：版本、包名、设备、屏幕、皮肤、渲染模式，
 * 以及本机四个数据文件的大小与最后修改时间 —— 排查「数据丢了 / 装的还是旧包」时第一眼看这里。
 */
public class AboutActivity extends Activity {

    private SkinPack sp;
    private String fullText = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        buildUi();
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));
        if (sp.ambientGlow && sp.ambientGlowAlpha > 0) {
            root.addView(new PixelArt.AmbientNeonGlowView(this, sp), new FrameLayout.LayoutParams(-1, -1));
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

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
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, dp(36));
        blp.setMargins(0, 0, dp(10), 0);
        bar.addView(back, blp);

        bar.addView(new PixelArt.PixelSpriteView(this, PixelArt.SPRITE_CHIP, 2, 0, sp));
        TextView title = new TextView(this);
        title.setText("软件信息");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 2);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.setMargins(dp(6), 0, 0, 0);
        bar.addView(title, tlp);

        TextView badge = UiComponents.techBadge(this, sp, "SYSINFO // APP",
                sp.accentAlt, sp.softTint(sp.accentAlt), sp.accentAlt);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.setMargins(dp(10), 0, 0, 0);
        bar.addView(badge, glp);

        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sc = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(22));

        fullText = buildInfo();

        LinearLayout win = createWindow("APP.INFO // 本机", fullText);
        box.addView(win, new LinearLayout.LayoutParams(-1, -2));

        // ---- C3 省电模式像素双态开关卡（默认关闭 false，仅控制动效，不关任何功能）----
        final LinearLayout powerCard = new LinearLayout(this);
        powerCard.setOrientation(LinearLayout.VERTICAL);
        powerCard.setPadding(dp(12), dp(11), dp(12), dp(11));
        powerCard.setClickable(true);

        LinearLayout powerTop = new LinearLayout(this);
        powerTop.setOrientation(LinearLayout.HORIZONTAL);
        powerTop.setGravity(Gravity.CENTER_VERTICAL);

        TextView powerTitle = new TextView(this);
        powerTitle.setText("⚡ 省电模式 · 减少动效");
        powerTitle.setTextSize(13f);
        powerTitle.setTextColor(sp.text);
        UiTheme.applyTypeface(powerTitle, sp, true);
        powerTop.addView(powerTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        final TextView powerPill = new TextView(this);
        powerPill.setTextSize(11.5f);
        powerPill.setGravity(Gravity.CENTER);
        powerPill.setSingleLine(true);
        powerPill.setPadding(dp(10), dp(4), dp(10), dp(4));
        UiTheme.applyTypeface(powerPill, sp, true);
        powerTop.addView(powerPill, new LinearLayout.LayoutParams(-2, -2));
        powerCard.addView(powerTop, new LinearLayout.LayoutParams(-1, -2));

        final TextView powerDesc = new TextView(this);
        powerDesc.setTextSize(11f);
        powerDesc.setLineSpacing(dp(2), 1f);
        powerDesc.setPadding(0, dp(6), 0, 0);
        UiTheme.applyTypeface(powerDesc, sp, false);
        powerCard.addView(powerDesc, new LinearLayout.LayoutParams(-1, -2));

        final Runnable renderPowerState = () -> {
            boolean on = Settings.reduceMotion(AboutActivity.this);
            powerCard.setBackground(PixelArt.pixelCard(AboutActivity.this, sp,
                    on ? 0xEE182634 : 0xEE181430,
                    on ? 0xFF5EEAD4 : 0xFF475569,
                    on ? 0xFFFDE047 : 0));
            powerPill.setText(on ? "● 已开启" : "○ 已关闭");
            powerPill.setTextColor(on ? 0xFF0B1120 : 0xFFCBD5E1);
            powerPill.setBackground(PixelArt.pixelCard(AboutActivity.this, sp,
                    on ? 0xFF5EEAD4 : 0xCC242042,
                    on ? 0xFFF5F2FF : 0xFF64748B, 0));
            powerDesc.setText(on
                    ? "当前已开启省电：切页转场与坐席动画已跳过，所有核心功能保持完整。"
                    : "默认关闭。点此开启后将跳过切页转场与坐席动画以省电流畅，绝不关闭任何功能。");
            powerDesc.setTextColor(on ? 0xFF9AF6E6 : 0xFF94A3B8);
        };
        renderPowerState.run();

        powerCard.setOnClickListener(v -> {
            boolean next = !Settings.reduceMotion(AboutActivity.this);
            Settings.setReduceMotion(AboutActivity.this, next);
            renderPowerState.run();
            Toast.makeText(AboutActivity.this,
                    next ? "已开启省电模式：切页与坐席不再播动效 ⚡" : "已关闭省电模式：恢复像素动效 ✨", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
        mlp.setMargins(0, dp(10), 0, dp(10));
        box.addView(powerCard, mlp);

        // ---- 皮肤 / 工具 / 小游戏 / 联系开发者 自制教程入口（与「我的」页皮肤区指向同一界面）----
        Button guideBtn = new Button(this);
        guideBtn.setText("[ 📘 查看自制教程 · 皮肤 / 工具 / 小游戏 ]");
        guideBtn.setAllCaps(false);
        guideBtn.setStateListAnimator(null);
        guideBtn.setTextSize(sp.metaSize + 0.5f);
        UiTheme.applyTypeface(guideBtn, sp, true);
        guideBtn.setTextColor(0xFF0B1120);
        guideBtn.setBackground(PixelArt.pixelButton(this, sp, sp.accentAlt,
                0xFFFFFFFF, SkinPack.withAlpha(sp.accentAlt, 0x44), sp.buttonPressed(sp.accentAlt), true));
        guideBtn.setOnClickListener(v -> startActivity(new android.content.Intent(AboutActivity.this, CustomizeGuideActivity.class)));
        LinearLayout.LayoutParams glp2 = new LinearLayout.LayoutParams(-1, dp(44));
        glp2.setMargins(0, dp(2), 0, dp(2));
        box.addView(guideBtn, glp2);

        Button copy = new Button(this);
        copy.setText("[ 复制全部 ]");
        copy.setAllCaps(false);
        copy.setStateListAnimator(null);
        copy.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(copy, sp, true);
        copy.setTextColor(sp.text);
        copy.setBackground(PixelArt.pixelButton(this, sp, sp.softTint(sp.accentAlt),
                sp.accentAlt, SkinPack.withAlpha(sp.accentAlt, 0x33), sp.neutralPressed(), true));
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("备忘鲸软件信息", fullText));
            Toast.makeText(this, "已复制，发给若离看就行", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, dp(42));
        clp.setMargins(0, dp(12), 0, 0);
        box.addView(copy, clp);

        sc.addView(box);
        col.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
        col.addView(BottomBar.build(this, BottomBar.TOOLBOX), new LinearLayout.LayoutParams(-1, -2));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        PixelTransition.playIfNeeded(this);
    }

    private String buildInfo() {
        String ver = "?";
        String codeName = "?";
        long installed = 0;
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            ver = pi.versionName;
            codeName = String.valueOf(pi.versionCode);
            installed = pi.lastUpdateTime;
        } catch (Throwable ignored) { }

        int w = getResources().getDisplayMetrics().widthPixels;
        int h = getResources().getDisplayMetrics().heightPixels;

        StringBuilder sb = new StringBuilder();
        sb.append("应用     备忘鲸 NEXUS\n");
        sb.append("版本     ").append(ver).append("  (").append(codeName).append(")\n");
        if (installed > 0) sb.append("安装于   ").append(fmt(installed)).append("\n");
        sb.append("包名     ").append(getPackageName()).append("\n");
        sb.append("\n");
        sb.append("设备     ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL).append("\n");
        sb.append("系统     Android ").append(Build.VERSION.RELEASE)
                .append("  (API ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("屏幕     ").append(w).append(" x ").append(h).append("\n");
        sb.append("\n");
        sb.append("皮肤     ").append(sp.id).append("\n");
        sb.append("渲染     ").append(sp.isPixelMode() ? "pixel（关双线性）" : "flat（平滑）").append("\n");
        sb.append("\n数据文件\n");
        File dir = getFilesDir();
        sb.append("目录     ").append(dir.getAbsolutePath()).append("\n");
        for (String name : new String[]{ "memos.json", "meetings.json", "trash.json", "presets.json" }) {
            File f = new File(dir, name);
            if (f.exists()) {
                sb.append("  ").append(name).append("  ")
                        .append(f.length()).append(" B  ").append(fmt(f.lastModified())).append("\n");
            } else {
                sb.append("  ").append(name).append("  (还没有)\n");
            }
        }
        return sb.toString();
    }

    private String fmt(long ms) {
        return new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(ms));
    }

    private LinearLayout createWindow(String headerTitle, String body) {
        LinearLayout win = new LinearLayout(this);
        win.setOrientation(LinearLayout.VERTICAL);
        win.setBackground(PixelArt.pixelWindow(this, sp, sp.surface, sp.accent,
                sp.pixelShadow(), sp.softTint(sp.accent), false));
        win.setPadding(dp(2), dp(2), dp(6), dp(6));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(sp.spaceSm), 0, dp(52), 0);
        PixelArt.PixelSpriteView iv = new PixelArt.PixelSpriteView(this, PixelArt.SPRITE_CHIP, 2, 0, sp);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-2, -2);
        ilp.setMargins(0, 0, dp(7), 0);
        header.addView(iv, ilp);
        TextView tv = new TextView(this);
        tv.setText(headerTitle);
        tv.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(tv, sp, true);
        tv.setTextColor(sp.text);
        tv.setSingleLine(true);
        header.addView(tv, new LinearLayout.LayoutParams(0, -2, 1));
        win.addView(header, new LinearLayout.LayoutParams(-1, dp(28)));

        TextView text = new TextView(this);
        text.setText(body);
        text.setTextSize(sp.metaSize);
        text.setLineSpacing(dp(3), 1.05f);
        UiTheme.applyTypeface(text, sp, false);
        text.setTextColor(sp.textMuted);
        text.setPadding(dp(sp.spaceMd), dp(8), dp(sp.spaceMd), dp(10));
        win.addView(text, new LinearLayout.LayoutParams(-1, -2));
        return win;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
