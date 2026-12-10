package com.ryuulee.memowhale;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.ryuulee.memowhale.ui.PixelArt;
import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiComponents;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * P5 终端桌面 · 画篓子（gallery.box）。
 *
 * <p>交互遵循指挥官约定：
 * <ul>
 *   <li>页面下方切换「草稿」与「成品」（数据结构完全相同，仅分组存放）；</li>
 *   <li>卡片点「编辑」（或直接点卡片）跳回 {@link PaintActivity} 无损续画全部图层；</li>
 *   <li>长按任意画作可弹窗一键「移入成品」或「移回草稿」；</li>
 *   <li>右上角「删除」键逻辑与备忘页完全一致：卡片右侧露出独立像素红 ✕ 单删，点卡片去色变灰 + 铺满对角大红 ✕ 多选批量删。</li>
 * </ul>
 */
public class PaintGalleryActivity extends Activity {

    private SkinPack sp;
    private String currentBucket = PaintStore.BUCKET_DRAFT;
    private boolean deleteMode = false;
    private final Set<String> selectedIds = new HashSet<>();

    private Button deleteToggleBtn;
    private LinearLayout listBox;
    private LinearLayout deleteActionBar;
    private Button batchDeleteBtn;
    private LinearLayout bottomTabBar;
    private LinearLayout tabDraft;
    private LinearLayout tabFinal;
    private TextView tabDraftTv;
    private TextView tabFinalTv;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        buildUi();
    }

    @Override protected void onResume() {
        super.onResume();
        if (!UiTheme.current().id.equals(sp.id)) {
            sp = UiTheme.current();
            buildUi();
        } else {
            refreshList();
        }
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));
        if (sp.ambientGlow && sp.ambientGlowAlpha > 0) {
            root.addView(new PixelArt.AmbientNeonGlowView(this, sp), new FrameLayout.LayoutParams(-1, -1));
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // ---- 顶栏（左返回 + 画篓子标题 + 右上角删除键，逻辑同备忘页） ----
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(12), dp(12), dp(12), dp(12));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        Button back = new Button(this);
        back.setAllCaps(false);
        back.setStateListAnimator(null);
        back.setText("< 返回");
        back.setTextSize(12f);
        UiTheme.applyTypeface(back, sp, true);
        back.setTextColor(sp.text);
        back.setPadding(dp(10), 0, dp(10), 0);
        back.setBackground(PixelArt.pixelButton(this, sp, sp.inset(), sp.borderStrong(),
                0x22FFFFFF, sp.neutralPressed(), true));
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams bklp = new LinearLayout.LayoutParams(-2, dp(34));
        bklp.setMargins(0, 0, dp(10), 0);
        bar.addView(back, bklp);

        ImageView icon = new ImageView(this);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Drawable bd = UiDrawables.osDesktopIconDrawable(this, "basket", sp);
        if (bd != null) icon.setImageDrawable(bd);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(22), dp(22));
        ilp.setMargins(0, 0, dp(6), 0);
        bar.addView(icon, ilp);

        TextView title = new TextView(this);
        title.setText("画篓子");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 2);
        bar.addView(title);

        TextView badge = UiComponents.techBadge(this, sp, "BASKET",
                sp.ok, sp.softTint(sp.ok), sp.ok);
        LinearLayout.LayoutParams bglp = new LinearLayout.LayoutParams(-2, -2);
        bglp.setMargins(dp(8), 0, 0, 0);
        bar.addView(badge, bglp);

        View spc = new View(this);
        bar.addView(spc, new LinearLayout.LayoutParams(0, 1, 1));

        // 右上角删除键（同备忘页逻辑）
        deleteToggleBtn = new Button(this);
        deleteToggleBtn.setAllCaps(false);
        deleteToggleBtn.setStateListAnimator(null);
        deleteToggleBtn.setTextSize(11.5f);
        UiTheme.applyTypeface(deleteToggleBtn, sp, true);
        deleteToggleBtn.setPadding(dp(12), 0, dp(12), 0);
        deleteToggleBtn.setOnClickListener(v -> toggleDeleteMode());
        bar.addView(deleteToggleBtn, new LinearLayout.LayoutParams(-2, dp(34)));

        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        // ---- 提示细条 ----
        TextView tip = new TextView(this);
        tip.setText("点卡片或「编辑」无损续画 · 长按可在草稿与成品之间互移");
        tip.setTextSize(10.5f);
        UiTheme.applyTypeface(tip, sp, false);
        tip.setTextColor(sp.textMuted);
        tip.setBackgroundColor(0x99121024);
        tip.setPadding(dp(14), dp(6), dp(14), dp(6));
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        // ---- 画作列表滚动区 ----
        ScrollView sc = new ScrollView(this);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(dp(14), dp(12), dp(14), dp(20));
        sc.addView(listBox);
        col.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));

        // ---- 删除模式底部批量删条（默认隐藏） ----
        deleteActionBar = new LinearLayout(this);
        deleteActionBar.setOrientation(LinearLayout.HORIZONTAL);
        deleteActionBar.setGravity(Gravity.CENTER_VERTICAL);
        deleteActionBar.setBackgroundColor(0xEE220D1A);
        deleteActionBar.setPadding(dp(14), dp(10), dp(14), dp(10));
        deleteActionBar.setVisibility(View.GONE);

        TextView delTip = new TextView(this);
        delTip.setText("DELETE // 点卡片多选，或点右侧 ✕ 单删");
        delTip.setTextSize(10.5f);
        delTip.setTextColor(0xFFFFB4C4);
        UiTheme.applyTypeface(delTip, sp, true);
        deleteActionBar.addView(delTip, new LinearLayout.LayoutParams(0, -2, 1));

        batchDeleteBtn = new Button(this);
        batchDeleteBtn.setAllCaps(false);
        batchDeleteBtn.setStateListAnimator(null);
        batchDeleteBtn.setTextSize(11.5f);
        UiTheme.applyTypeface(batchDeleteBtn, sp, true);
        batchDeleteBtn.setTextColor(0xFFFFFFFF);
        batchDeleteBtn.setPadding(dp(12), 0, dp(12), 0);
        batchDeleteBtn.setBackground(PixelArt.pixelButton(this, sp, 0xFFCC2848, 0xFFFF6E8A,
                0x33FFFFFF, sp.neutralPressed(), true));
        batchDeleteBtn.setOnClickListener(v -> confirmBatchDelete());
        deleteActionBar.addView(batchDeleteBtn, new LinearLayout.LayoutParams(-2, dp(34)));
        col.addView(deleteActionBar, new LinearLayout.LayoutParams(-1, -2));

        // ---- 页面下方切换栏：草稿 ⇄ 成品 ----
        bottomTabBar = new LinearLayout(this);
        bottomTabBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomTabBar.setBackground(PixelArt.pixelBottomBar(this, sp));
        bottomTabBar.setPadding(dp(12), dp(10), dp(12), dp(10));

        tabDraft = buildBottomSwitchTab("✎ 草稿", PaintStore.BUCKET_DRAFT);
        tabDraftTv = (TextView) tabDraft.getChildAt(0);
        LinearLayout.LayoutParams t1lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        t1lp.setMargins(0, 0, dp(8), 0);
        bottomTabBar.addView(tabDraft, t1lp);

        tabFinal = buildBottomSwitchTab("★ 成品", PaintStore.BUCKET_FINAL);
        tabFinalTv = (TextView) tabFinal.getChildAt(0);
        bottomTabBar.addView(tabFinal, new LinearLayout.LayoutParams(0, dp(42), 1f));

        col.addView(bottomTabBar, new LinearLayout.LayoutParams(-1, -2));

        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        refreshList();
    }

    private LinearLayout buildBottomSwitchTab(String label, final String bucket) {
        LinearLayout tab = new LinearLayout(this);
        tab.setOrientation(LinearLayout.HORIZONTAL);
        tab.setGravity(Gravity.CENTER);
        tab.setClickable(true);
        tab.setFocusable(true);
        tab.setOnClickListener(v -> {
            if (!bucket.equals(currentBucket)) {
                currentBucket = bucket;
                selectedIds.clear();
                refreshList();
            }
        });
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(13f);
        UiTheme.applyTypeface(tv, sp, true);
        tab.addView(tv);
        return tab;
    }

    private void toggleDeleteMode() {
        deleteMode = !deleteMode;
        selectedIds.clear();
        refreshList();
    }

    private void refreshList() {
        List<PaintStore.ArtEntry> all = PaintStore.listAll(this);
        int draftCnt = 0, finalCnt = 0;
        List<PaintStore.ArtEntry> showing = new ArrayList<>();
        for (PaintStore.ArtEntry e : all) {
            if (PaintStore.BUCKET_FINAL.equals(e.bucket)) finalCnt++;
            else draftCnt++;
            if (currentBucket.equals(e.bucket)) showing.add(e);
        }

        // 同步右上角删除按钮
        if (deleteMode) {
            deleteToggleBtn.setText("完成");
            deleteToggleBtn.setTextColor(0xFF0A1418);
            deleteToggleBtn.setBackground(PixelArt.pixelButton(this, sp,
                    sp.accentAlt, 0xFFFFFFFF, 0x33FFFFFF, sp.neutralPressed(), true));
            deleteActionBar.setVisibility(View.VISIBLE);
            batchDeleteBtn.setText("删除选中 (" + selectedIds.size() + ")");
            batchDeleteBtn.setEnabled(!selectedIds.isEmpty());
            batchDeleteBtn.setAlpha(selectedIds.isEmpty() ? 0.45f : 1f);
        } else {
            deleteToggleBtn.setText("删除");
            deleteToggleBtn.setTextColor(sp.err);
            deleteToggleBtn.setBackground(PixelArt.pixelButton(this, sp,
                    sp.softTint(sp.err), sp.err, 0x26FF4D6D, sp.neutralPressed(), true));
            deleteActionBar.setVisibility(View.GONE);
        }

        // 同步底栏草稿/成品高亮态
        boolean inDraft = PaintStore.BUCKET_DRAFT.equals(currentBucket);
        tabDraftTv.setText("✎ 草稿 (" + draftCnt + ")");
        tabFinalTv.setText("★ 成品 (" + finalCnt + ")");
        tabDraft.setBackground(inDraft
                ? PixelArt.pixelBottomTabSelected(this, sp)
                : PixelArt.pixelCard(this, sp, 0xCC16142A, sp.borderStrong(), sp.borderStrong()));
        tabFinal.setBackground(!inDraft
                ? PixelArt.pixelBottomTabSelected(this, sp)
                : PixelArt.pixelCard(this, sp, 0xCC16142A, sp.borderStrong(), sp.borderStrong()));
        tabDraftTv.setTextColor(inDraft ? sp.accentAlt : sp.textMuted);
        tabFinalTv.setTextColor(!inDraft ? 0xFFFFE066 : sp.textMuted);

        listBox.removeAllViews();
        if (showing.isEmpty()) {
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.borderStrong(),
                    inDraft ? sp.accentAlt : 0xFFFFE066));
            empty.setPadding(dp(20), dp(28), dp(20), dp(28));

            TextView et = new TextView(this);
            et.setText(inDraft
                    ? "草稿篓还是空的～\n去 P5 打开「画板」画两笔点「保存」，就会自动存到这里！"
                    : "成品篓还没有作品～\n在「草稿」里长按喜欢的画作，可以一键移入成品！");
            et.setGravity(Gravity.CENTER);
            et.setTextSize(sp.bodySize);
            et.setLineSpacing(dp(4), 1.15f);
            et.setTextColor(sp.textSecondary());
            UiTheme.applyTypeface(et, sp, false);
            empty.addView(et);
            listBox.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            return;
        }

        SimpleDateFormat fmt = new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA);
        for (final PaintStore.ArtEntry entry : showing) {
            listBox.addView(buildArtCard(entry, fmt));
        }
    }

    private View buildArtCard(final PaintStore.ArtEntry entry, SimpleDateFormat fmt) {
        final boolean isSelected = deleteMode && selectedIds.contains(entry.id);
        int accent = entry.pixelMode ? sp.ok : sp.accentAlt;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(PixelArt.pixelCard(this, sp,
                isSelected ? 0xFF222228 : sp.surface,
                isSelected ? 0xFF666874 : sp.borderStrong(),
                isSelected ? 0xFF666874 : accent));
        card.setPadding(dp(12), dp(10), dp(12), dp(10));

        // 左侧画作缩略图（像素画关双线性滤波保真）
        FrameLayout thumbFrame = new FrameLayout(this);
        thumbFrame.setBackgroundColor(0xFF100E1E);
        thumbFrame.setPadding(dp(2), dp(2), dp(2), dp(2));
        ImageView thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Bitmap tb = PaintStore.loadThumbBitmap(this, entry.id);
        if (tb != null) {
            if (entry.pixelMode) {
                BitmapDrawable bd = new BitmapDrawable(getResources(), tb);
                bd.setFilterBitmap(false);
                bd.setAntiAlias(false);
                thumb.setImageDrawable(bd);
            } else {
                thumb.setImageBitmap(tb);
            }
        }
        if (isSelected) {
            ColorMatrix cm = new ColorMatrix();
            cm.setSaturation(0f);
            thumb.setColorFilter(new ColorMatrixColorFilter(cm));
            thumb.setAlpha(0.55f);
        }
        thumbFrame.addView(thumb, new FrameLayout.LayoutParams(dp(72), dp(72)));
        LinearLayout.LayoutParams tflp = new LinearLayout.LayoutParams(dp(76), dp(76));
        tflp.setMargins(0, 0, dp(12), 0);
        card.addView(thumbFrame, tflp);

        // 中间元信息区
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(this);
        titleTv.setText(entry.title);
        titleTv.setTextSize(sp.bodySize + 0.5f);
        titleTv.setTextColor(isSelected ? 0xFF9EA2AE : sp.text);
        UiTheme.applyTypeface(titleTv, sp, true);
        info.addView(titleTv);

        LinearLayout tags = new LinearLayout(this);
        tags.setOrientation(LinearLayout.HORIZONTAL);
        tags.setGravity(Gravity.CENTER_VERTICAL);
        String modeLabel = (entry.pixelMode ? "像素 " : "手绘 ") + entry.width + "×" + entry.height;
        TextView modeBadge = UiComponents.techBadge(this, sp, modeLabel,
                isSelected ? 0xFF8C909E : accent,
                isSelected ? 0x33666677 : sp.softTint(accent),
                isSelected ? 0xFF777A88 : accent);
        modeBadge.setPadding(dp(6), dp(1), dp(6), dp(1));
        tags.addView(modeBadge);

        TextView layerTv = new TextView(this);
        layerTv.setText("  ·  " + Math.max(1, entry.layers.size()) + " 层");
        layerTv.setTextSize(10.5f);
        layerTv.setTextColor(sp.textMuted);
        UiTheme.applyTypeface(layerTv, sp, false);
        tags.addView(layerTv);

        LinearLayout.LayoutParams tagLp = new LinearLayout.LayoutParams(-2, -2);
        tagLp.setMargins(0, dp(6), 0, dp(6));
        info.addView(tags, tagLp);

        TextView timeTv = new TextView(this);
        timeTv.setText("更新于 " + fmt.format(new Date(entry.updatedAt)));
        timeTv.setTextSize(10f);
        timeTv.setTextColor(sp.textMuted);
        UiTheme.applyTypeface(timeTv, sp, false);
        info.addView(timeTv);

        card.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

        // 正常模式右侧独立「编辑」按钮
        if (!deleteMode) {
            Button editBtn = new Button(this);
            editBtn.setAllCaps(false);
            editBtn.setStateListAnimator(null);
            editBtn.setText(entry.auto ? "👁 观看" : "✎ 编辑");
            editBtn.setTextSize(11.5f);
            UiTheme.applyTypeface(editBtn, sp, true);
            editBtn.setTextColor(accent);
            editBtn.setPadding(dp(10), 0, dp(10), 0);
            editBtn.setBackground(PixelArt.pixelButton(this, sp,
                    sp.softTint(accent), accent, SkinPack.withAlpha(accent, 0x26), sp.neutralPressed(), true));
            editBtn.setOnClickListener(v -> openForEdit(entry.id));
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-2, dp(34));
            elp.setMargins(dp(8), 0, 0, 0);
            card.addView(editBtn, elp);

            card.setOnClickListener(v -> openForEdit(entry.id));
            card.setOnLongClickListener(v -> {
                showEntryMenu(entry);
                return true;
            });

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.setMargins(0, 0, 0, dp(10));
            card.setLayoutParams(clp);
            return card;
        }

        // ---- 删除模式（完全复刻备忘页交互）：左缩短卡片 + 选中大红 ✕ 叠层 + 右侧独立像素红 ✕ 单删 ----
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout cardFrame = new FrameLayout(this);
        cardFrame.addView(card, new FrameLayout.LayoutParams(-1, -2));

        if (isSelected) {
            View xOverlay = new BigDiagonalPixelXView(this);
            cardFrame.addView(xOverlay, new FrameLayout.LayoutParams(-1, -1));
        }
        cardFrame.setOnClickListener(v -> {
            if (selectedIds.contains(entry.id)) selectedIds.remove(entry.id);
            else selectedIds.add(entry.id);
            refreshList();
        });
        row.addView(cardFrame, new LinearLayout.LayoutParams(0, -2, 1f));

        // 右侧独立 8-bit 像素红 ✕ 单删键
        FrameLayout singleDel = new FrameLayout(this);
        singleDel.setBackground(PixelArt.pixelButton(this, sp,
                0xDD32101E, 0xFFFF4D6D, 0x33FF4D6D, sp.neutralPressed(), true));
        singleDel.setContentDescription("单删画作");
        singleDel.setOnClickListener(v -> {
            List<String> one = new ArrayList<>();
            one.add(entry.id);
            PaintStore.deleteByIds(this, one);
            selectedIds.remove(entry.id);
            Toast.makeText(this, "已删除「" + entry.title + "」", Toast.LENGTH_SHORT).show();
            refreshList();
        });
        PixelCrossIconView cross = new PixelCrossIconView(this);
        FrameLayout.LayoutParams crLp = new FrameLayout.LayoutParams(dp(20), dp(20));
        crLp.gravity = Gravity.CENTER;
        singleDel.addView(cross, crLp);

        LinearLayout.LayoutParams sdl = new LinearLayout.LayoutParams(dp(42), dp(42));
        sdl.setMargins(dp(8), 0, 0, 0);
        row.addView(singleDel, sdl);

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.setMargins(0, 0, 0, dp(10));
        row.setLayoutParams(rlp);
        return row;
    }

    private void openForEdit(String artId) {
        Intent it = new Intent(this, PaintActivity.class);
        it.putExtra(PaintActivity.EXTRA_ART_ID, artId);
        startActivity(it);
    }

    /**
     * 长按卡片菜单：**改名** / 移入移出成品。
     *
     * <p>2026-11-27 用户定的规矩：画画时按保存**不提示改名**，改名只在画篓子长按里做。
     */
    private void showEntryMenu(final PaintStore.ArtEntry entry) {
        if (entry.auto) {
            // AUTO 临时存档只读：不给改名、不给移分组，只能删
            UiComponents.dialog(this)
                    .setTitle("「" + entry.title + "」")
                    .setItems(new CharSequence[] { "保存到相册", "删除" }, (d, which) -> {
                        if (which == 0) { saveToAlbum(entry); return; }
                        List<String> one = new ArrayList<>();
                        one.add(entry.id);
                        PaintStore.deleteByIds(this, one);
                        Toast.makeText(this, "已删除 AUTO 临时存档", Toast.LENGTH_SHORT).show();
                        refreshList();
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        final boolean isDraft = PaintStore.BUCKET_DRAFT.equals(entry.bucket);
        String moveLabel = isDraft ? "移入成品" : "移回草稿";
        UiComponents.dialog(this)
                .setTitle("「" + entry.title + "」")
                .setItems(new CharSequence[] { "改名", moveLabel, "保存到相册" }, (d, which) -> {
                    if (which == 0) showRenameDialog(entry);
                    else if (which == 1) showMoveBucketDialog(entry);
                    else saveToAlbum(entry);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 改名（画篓子长按 → 改名）。AUTO 快照也能改名，名字由用户定，不影响存储。 */
    /** 保存到相册（Pictures/备忘鲸）。Android 10+ 不需要权限；10 以下先要 WRITE_EXTERNAL_STORAGE。 */
    private void saveToAlbum(final PaintStore.ArtEntry entry) {
        if (android.os.Build.VERSION.SDK_INT < 29
                && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingExportId = entry.id;
            requestPermissions(new String[]{ android.Manifest.permission.WRITE_EXTERNAL_STORAGE }, 421);
            return;
        }
        doSaveToAlbum(entry);
    }

    private void doSaveToAlbum(final PaintStore.ArtEntry entry) {
        android.graphics.Bitmap bmp = PaintStore.renderComposite(this, entry);
        String msg = PaintStore.saveToGallery(this, bmp, entry.title);
        if (bmp != null && !bmp.isRecycled()) bmp.recycle();
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    private String pendingExportId = null;

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == 421) {
            String id = pendingExportId;
            pendingExportId = null;
            if (res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                if (id != null) {
                    PaintStore.ArtEntry e = PaintStore.findById(this, id);
                    if (e != null) doSaveToAlbum(e);
                }
            } else {
                Toast.makeText(this, "没有存储权限，存不进相册。可以先给它授权再点一次。",
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    private void showRenameDialog(final PaintStore.ArtEntry entry) {
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setText(entry.title);
        et.setSelection(et.getText().length());
        et.setSingleLine(true);
        UiComponents.styleEditText(et, this, sp.accent);
        int pad = dp(14);
        et.setPadding(pad, dp(8), pad, dp(8));
        UiComponents.dialog(this)
                .setTitle("给这幅画改个名字")
                .setView(et)
                .setPositiveButton("改名", (d, w) -> {
                    String t = et.getText() == null ? "" : et.getText().toString().trim();
                    if (t.isEmpty()) {
                        Toast.makeText(this, "名字不能为空", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (PaintStore.rename(this, entry.id, t)) {
                        Toast.makeText(this, "已改名为「" + t + "」", Toast.LENGTH_SHORT).show();
                        refreshList();
                    } else {
                        Toast.makeText(this, "改名失败：写盘没成功", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 长按弹窗：草稿 ⇄ 成品一键互转（复用画板无缝 Bayer 涂鸦彩块拼布弹窗框）。 */
    private void showMoveBucketDialog(final PaintStore.ArtEntry entry) {
        final boolean isDraft = PaintStore.BUCKET_DRAFT.equals(entry.bucket);
        final String targetBucket = isDraft ? PaintStore.BUCKET_FINAL : PaintStore.BUCKET_DRAFT;
        String titleTxt = isDraft ? "移入成品？" : "移回草稿？";
        String bodyTxt = isDraft
                ? ("将「" + entry.title + "」从草稿移入成品展示篓？（移入后仍可随时编辑或移回草稿）")
                : ("将「" + entry.title + "」从成品移回草稿继续打磨？");
        String okTxt = isDraft ? "移入成品" : "移回草稿";
        int okAccent = isDraft ? 0xFFFFE066 : sp.accentAlt;

        showDoodleConfirmDialog(titleTxt, bodyTxt, okTxt, okAccent, () -> {
            PaintStore.moveBucket(this, entry.id, targetBucket);
            Toast.makeText(this, isDraft ? "已移入成品篓！" : "已移回草稿篓！", Toast.LENGTH_SHORT).show();
            refreshList();
        });
    }

    private void confirmBatchDelete() {
        if (selectedIds.isEmpty()) return;
        final List<String> toDelete = new ArrayList<>(selectedIds);
        showDoodleConfirmDialog(
                "删除选中的 " + toDelete.size() + " 幅画作？",
                "删除后会直接清空这 " + toDelete.size() + " 幅画作的本地存档文件。",
                "确认删除", sp.err, () -> {
                    PaintStore.deleteByIds(this, toDelete);
                    selectedIds.clear();
                    deleteMode = false;
                    Toast.makeText(this, "已删除 " + toDelete.size() + " 幅画作", Toast.LENGTH_SHORT).show();
                    refreshList();
                });
    }

    private void showDoodleConfirmDialog(String titleTxt, String bodyTxt,
                                         String okTxt, int okAccent, final Runnable onOk) {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout frame = new LinearLayout(this);
        frame.setOrientation(LinearLayout.VERTICAL);
        frame.setBackground(PixelArt.paintDoodleDialogFrame(this, sp));
        frame.setPadding(dp(20), dp(18), dp(20), dp(18));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        for (int dc : new int[]{ 0xFFFF6CB2, 0xFFFFE066, 0xFF4CE8FF }) {
            View sq = new View(this);
            sq.setBackgroundColor(dc);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(7), dp(7));
            slp.setMargins(0, 0, dp(4), 0);
            header.addView(sq, slp);
        }
        TextView title = new TextView(this);
        title.setText(titleTxt);
        title.setTextSize(14.5f);
        title.setTextColor(0xFFF6F7FF);
        UiTheme.applyTypeface(title, sp, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
        tlp.setMargins(dp(4), 0, 0, 0);
        header.addView(title, tlp);
        frame.addView(header);

        View dash = new View(this);
        dash.setBackground(PixelArt.pixelDashedLine(this, sp, 0x6656E0FF));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, dp(4));
        dlp.setMargins(0, dp(10), 0, dp(10));
        frame.addView(dash, dlp);

        TextView msg = new TextView(this);
        msg.setText(bodyTxt);
        msg.setTextSize(13f);
        msg.setLineSpacing(dp(3), 1.15f);
        msg.setTextColor(sp.textSecondary());
        UiTheme.applyTypeface(msg, sp, false);
        frame.addView(msg);

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(-1, -2);
        flp.setMargins(0, dp(14), 0, 0);

        Button cancel = new Button(this);
        cancel.setAllCaps(false);
        cancel.setStateListAnimator(null);
        cancel.setText("取消");
        cancel.setTextSize(11.5f);
        cancel.setTextColor(sp.textSecondary());
        UiTheme.applyTypeface(cancel, sp, true);
        cancel.setPadding(dp(16), 0, dp(16), 0);
        cancel.setBackground(PixelArt.pixelButton(this, sp, 0xEE1E1A38, sp.borderStrong(),
                0x22FFFFFF, sp.neutralPressed(), true));
        cancel.setOnClickListener(v -> dlg.dismiss());
        footer.addView(cancel, new LinearLayout.LayoutParams(-2, dp(34)));

        Button ok = new Button(this);
        ok.setAllCaps(false);
        ok.setStateListAnimator(null);
        ok.setText(okTxt);
        ok.setTextSize(11.5f);
        ok.setTextColor(okAccent);
        UiTheme.applyTypeface(ok, sp, true);
        ok.setPadding(dp(16), 0, dp(16), 0);
        ok.setBackground(PixelArt.pixelButton(this, sp, sp.softTint(okAccent), okAccent,
                SkinPack.withAlpha(okAccent, 0x26), sp.neutralPressed(), true));
        ok.setOnClickListener(v -> {
            onOk.run();
            dlg.dismiss();
        });
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-2, dp(34));
        olp.setMargins(dp(10), 0, 0, 0);
        footer.addView(ok, olp);

        frame.addView(footer, flp);
        dlg.setContentView(frame);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.86f);
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = 0.62f;
            w.setAttributes(lp);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        dlg.show();
    }

    /** 独立右侧 8-bit 阶梯像素红 ✕ 图标（与备忘页同款）。 */
    private static final class PixelCrossIconView extends View {
        private final Paint p = new Paint(0);
        PixelCrossIconView(Activity ctx) { super(ctx); p.setAntiAlias(false); }
        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            int n = 10;
            float cell = Math.min(w, h) / (float) n;
            float ox = (w - cell * n) * 0.5f, oy = (h - cell * n) * 0.5f;
            for (int i = 1; i <= 8; i++) {
                drawCell(c, ox, oy, cell, i, i);
                drawCell(c, ox, oy, cell, i, 9 - i);
                if (i < 8) {
                    drawCell(c, ox, oy, cell, i + 1, i);
                    drawCell(c, ox, oy, cell, i, i + 1);
                    drawCell(c, ox, oy, cell, i + 1, 9 - i);
                    drawCell(c, ox, oy, cell, i, 8 - i);
                }
            }
        }
        private void drawCell(Canvas c, float ox, float oy, float cell, int x, int y) {
            p.setColor(0xFFFF4D6D);
            c.drawRect(ox + x * cell, oy + y * cell, ox + (x + 1) * cell, oy + (y + 1) * cell, p);
        }
    }

    /** 多选选中态：铺满卡片对角的巨大阶梯像素深红 ✕ 叠层（与备忘页同款）。 */
    private static final class BigDiagonalPixelXView extends View {
        private final Paint p = new Paint(0);
        BigDiagonalPixelXView(Activity ctx) { super(ctx); p.setAntiAlias(false); }
        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            p.setColor(0x3808060E);
            c.drawRect(0, 0, w, h, p);
            int step = Math.max(8, Math.min(w, h) / 14);
            int steps = Math.max(8, Math.max(w, h) / step);
            p.setColor(0xD8FF2A55);
            for (int i = 0; i <= steps; i++) {
                float t = i / (float) steps;
                int x1 = Math.round(t * (w - step));
                int y1 = Math.round(t * (h - step));
                c.drawRect(x1, y1, x1 + step, y1 + step, p);
                int x2 = Math.round((1f - t) * (w - step));
                c.drawRect(x2, y1, x2 + step, y1 + step, p);
            }
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
