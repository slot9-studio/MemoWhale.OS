package com.ryuulee.memowhale;

import android.app.Activity;
import android.content.Intent;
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

/** 备份与恢复（面板五）。→ BackupOps 负责干活，这里只做界面与结果提示。 */
public class BackupActivity extends Activity {

    private static final int REQ_PICK = 771;

    private SkinPack sp;
    private TextView status;
    private TextView sizeLine;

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
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, dp(36));
        blp.setMargins(0, 0, dp(10), 0);
        bar.addView(back, blp);

        TextView title = new TextView(this);
        title.setText("备份与恢复");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 2);
        bar.addView(title);
        TextView badge = UiComponents.techBadge(this, sp, "BACKUP // LOCAL",
                sp.accentAlt, sp.softTint(sp.accentAlt), sp.accentAlt);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.setMargins(dp(10), 0, 0, 0);
        bar.addView(badge, glp);
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sc = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(14), dp(14), dp(22));

        TextView intro = new TextView(this);
        intro.setText("数据只活在这台手机里：备忘、圆桌、文件夹、预设、画篓子。"
                + "\n备份会把它们打成一个 zip 放进「下载/MemoWhale」。"
                + "\n恢复会先把你现在的数据另存一份，再覆盖——不会因为恢复把东西弄没。");
        intro.setTextSize(sp.metaSize);
        intro.setLineSpacing(dp(3), 1.05f);
        UiTheme.applyTypeface(intro, sp, false);
        intro.setTextColor(sp.textMuted);
        box.addView(intro, new LinearLayout.LayoutParams(-1, -2));

        sizeLine = new TextView(this);
        sizeLine.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(sizeLine, sp, false);
        sizeLine.setTextColor(sp.textMuted);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.setMargins(0, dp(10), 0, dp(14));
        box.addView(sizeLine, slp);

        Button doBackup = new Button(this);
        doBackup.setText("[ 立即备份到「下载」 ]");
        doBackup.setAllCaps(false);
        doBackup.setStateListAnimator(null);
        doBackup.setTextSize(sp.metaSize + 1f);
        UiTheme.applyTypeface(doBackup, sp, true);
        doBackup.setTextColor(sp.text);
        doBackup.setBackground(PixelArt.pixelButton(this, sp, sp.softTint(sp.accent),
                sp.accent, SkinPack.withAlpha(sp.accent, 0x33), sp.neutralPressed(), true));
        doBackup.setOnClickListener(v -> doBackup());
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, dp(48));
        dlp.setMargins(0, 0, 0, dp(10));
        box.addView(doBackup, dlp);

        Button doRestore = new Button(this);
        doRestore.setText("[ 从文件恢复… ]");
        doRestore.setAllCaps(false);
        doRestore.setStateListAnimator(null);
        doRestore.setTextSize(sp.metaSize + 1f);
        UiTheme.applyTypeface(doRestore, sp, true);
        doRestore.setTextColor(sp.warn);
        doRestore.setBackground(PixelArt.pixelButton(this, sp, sp.softTint(sp.warn),
                sp.warn, SkinPack.withAlpha(sp.warn, 0x33), sp.neutralPressed(), true));
        doRestore.setOnClickListener(v -> pickRestoreFile());
        box.addView(doRestore, new LinearLayout.LayoutParams(-1, dp(48)));

        status = new TextView(this);
        status.setTextSize(sp.metaSize);
        status.setLineSpacing(dp(3), 1.05f);
        UiTheme.applyTypeface(status, sp, false);
        status.setTextColor(sp.text);
        status.setPadding(0, dp(14), 0, 0);
        box.addView(status, new LinearLayout.LayoutParams(-1, -2));

        sc.addView(box);
        col.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
        col.addView(BottomBar.build(this, BottomBar.TOOLBOX), new LinearLayout.LayoutParams(-1, -2));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        PixelTransition.playIfNeeded(this);
        refreshSize();
    }

    private void refreshSize() {
        if (sizeLine != null) {
            sizeLine.setText("当前数据：" + BackupOps.humanSize(BackupOps.currentDataSize(this)));
        }
    }

    private void doBackup() {
        String msg = BackupOps.backup(this);
        status.setText(msg);
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        refreshSize();
    }

    private void pickRestoreFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_PICK);
        } catch (Throwable t) {
            Toast.makeText(this, "这台设备没有文件选择器", Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        String msg = BackupOps.restore(this, data.getData());
        status.setText(msg);
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        refreshSize();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
