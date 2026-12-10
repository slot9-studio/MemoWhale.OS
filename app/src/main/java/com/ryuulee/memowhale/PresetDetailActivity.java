package com.ryuulee.memowhale;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.ryuulee.memowhale.ui.PixelArt;
import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiComponents;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

import java.util.ArrayList;
import java.util.List;

/**
 * 单个预设内部 —— **只有一个输入框 + 记录列表**。
 *
 * <p>2026-12-01（4101）终版手感与视觉打磨：
 * <ul>
 *   <li>真·1:1 跟手左滑抽屉（RawX 跟踪 + VelocityTracker 惯性 + 橡皮筋阻尼 + 弹性回弹）；</li>
 *   <li>采用「行宽自右侧平滑收缩（rightMargin）」而非整体平移出界：抽屉拉开时记录文字与时间戳
 *       全部保留在可视区内（长文字自动 ellipsize），绝不把文字推到屏幕外面；</li>
 *   <li>右侧抽屉按钮为纯符号像素键（✓ / ✕，不带汉字），打标印章为自绘 8-bit 像素绿勾/红叉；</li>
 *   <li>单击记录弹像素风全文卡片，左下角提供「＋ 编辑」像素键，右下角「知道了」。</li>
 * </ul>
 */
public class PresetDetailActivity extends Activity {

    public static final String EXTRA_ID = "presetId";

    private long pid;
    private PresetStore store;
    private PresetStore.Preset preset;
    private final List<PresetStore.Record> records = new ArrayList<>();
    private RecordAdapter adapter;
    private ListView listView;
    private EditText input;
    private TextView empty;
    private TextView titleView;

    /** 当前左滑展开的记录 id 与对应前景卡片/抽屉视图（同屏只允许开一行）。 */
    private long revealedRecordId = -1L;
    private View openCardView = null;
    private View openDrawerView = null;
    private int openDrawerWidth = 0;

    /** 打完标记后把卡片底色去色，让像素勾勾/叉叉印章干净醒目。 */
    private Paint markGrayPaint;
    private int touchSlop;
    private final DecelerateInterpolator snapInterpolator = new DecelerateInterpolator(2.2f);

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        SkinPack sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);
        pid = getIntent().getLongExtra(EXTRA_ID, -1);
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();

        ColorMatrix sat = new ColorMatrix();
        sat.setSaturation(0f);
        markGrayPaint = new Paint();
        markGrayPaint.setColorFilter(new ColorMatrixColorFilter(sat));
        store = new PresetStore(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));
        if (sp.ambientGlow && sp.ambientGlowAlpha > 0) {
            root.addView(new PixelArt.AmbientNeonGlowView(this, sp),
                    new FrameLayout.LayoutParams(-1, -1));
        }

        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // 顶栏：‹ 返回 + 当前预设名
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(sp.spaceMd), dp(sp.spaceMd), dp(14), dp(14));
        bar.setGravity(Gravity.CENTER_VERTICAL);
        Button back = new Button(this);
        back.setText("‹ 返回");
        back.setTextSize(sp.monoSize);
        UiComponents.styleBarButton(back, this, sp, sp.borderStrong(), sp.text);
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(74), dp(36));
        blp.setMargins(0, 0, dp(10), 0);
        bar.addView(back, blp);

        TextView title = new TextView(this);
        title.setText("");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 2);
        title.setPadding(dp(2), dp(6), dp(6), dp(6));
        title.setClickable(true);
        title.setOnClickListener(v -> showRenamePresetDialog());
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        // 输入区：一个输入框 + 记下（保持不自动聚焦原则）
        LinearLayout editor = new LinearLayout(this);
        editor.setOrientation(LinearLayout.HORIZONTAL);
        editor.setPadding(dp(sp.spaceMd), dp(sp.spaceMd), dp(sp.spaceMd), dp(sp.spaceSm));
        editor.setGravity(Gravity.CENTER_VERTICAL);

        input = new EditText(this);
        input.setHint("今天带了什么？");
        input.setTextSize(sp.bodySize);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        UiComponents.styleEditText(input, this, sp, sp.ok);
        editor.addView(input, new LinearLayout.LayoutParams(0, dp(46), 1));

        Button pickImg = new Button(this);
        pickImg.setText("＋图");
        pickImg.setTextSize(sp.metaSize);
        pickImg.setAllCaps(false);
        pickImg.setStateListAnimator(null);
        UiComponents.styleBarButton(pickImg, this, sp, sp.accent, sp.text);
        pickImg.setOnClickListener(v -> pickImageForRecord());
        LinearLayout.LayoutParams pilp = new LinearLayout.LayoutParams(dp(56), dp(46));
        pilp.setMargins(dp(8), 0, 0, 0);
        editor.addView(pickImg, pilp);

        Button save = new Button(this);
        save.setText("记下");
        save.setTextSize(sp.bodySize);
        UiComponents.styleCyanButton(save, this, sp);
        save.setPadding(dp(18), 0, dp(18), 0);
        save.setOnClickListener(v -> submit());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, dp(46));
        slp.setMargins(dp(10), 0, 0, 0);
        editor.addView(save, slp);
        col.addView(editor, new LinearLayout.LayoutParams(-1, -2));

        // 轻提示行：一眼知道支持点标题改名、左滑打标与长按删除
        TextView hint = new TextView(this);
        hint.setText("点标题改名 · 轻触看全文/编辑 · 左滑标记 ✓/✕ · 长按删除");
        hint.setTextSize(Math.max(10f, sp.metaSize - 1.5f));
        UiTheme.applyTypeface(hint, sp, false);
        hint.setTextColor(sp.textMuted);
        hint.setPadding(dp(sp.spaceMd + 2), 0, dp(sp.spaceMd), dp(4));
        col.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        listView = new ListView(this);
        listView.setDivider(new ColorDrawable(Color.TRANSPARENT));
        listView.setDividerHeight(dp(sp.spaceSm));
        listView.setPadding(dp(sp.spaceMd), dp(4), dp(sp.spaceMd), dp(24));
        listView.setClipToPadding(false);
        listView.setSelector(android.R.color.transparent);
        listView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int scrollState) {
                if (scrollState == SCROLL_STATE_TOUCH_SCROLL) {
                    closeOpenDrawer(true);
                }
            }
            @Override public void onScroll(AbsListView v, int first, int vis, int total) { }
        });
        adapter = new RecordAdapter();
        listView.setAdapter(adapter);
        col.addView(listView, new LinearLayout.LayoutParams(-1, 0, 1));

        empty = new TextView(this);
        empty.setText("还没记过。\n\n下次出门前想起「耳机」，回来就能看见。");
        UiComponents.styleEmptyView(empty, this, sp);
        col.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));

        col.addView(BottomBar.build(this, BottomBar.PRESET),
                new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);

        this.titleView = title;
        refresh();
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    /** 取消挂在某张卡片上的旧吸附动画。 */
    private void cancelSwipeAnim(View cardLayer) {
        Object tag = cardLayer.getTag();
        if (tag instanceof ValueAnimator) {
            ((ValueAnimator) tag).cancel();
            cardLayer.setTag(null);
        }
    }

    /** 按 openPx（0 = 关闭，drawerW = 完全展开）即时收缩卡片右侧边界，左端文字永远保留在可视区内。 */
    private void applySwipeOpen(View cardLayer, View drawer, float openPx, int drawerW) {
        int clamped = Math.max(0, Math.round(openPx));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) cardLayer.getLayoutParams();
        if (lp != null && lp.rightMargin != clamped) {
            lp.rightMargin = clamped;
            cardLayer.setLayoutParams(lp);
        }
        float prog = (drawerW <= 0) ? 0f : Math.max(0f, Math.min(1f, openPx / (float) drawerW));
        drawer.setVisibility(prog > 0.02f ? View.VISIBLE : View.INVISIBLE);
        drawer.setAlpha(prog);
    }

    /** 以弹性缓动把卡片右侧边界平滑吸附到目标开度。 */
    private void animateSwipeOpen(final View cardLayer, final View drawer, float toOpenPx, final int drawerW) {
        cancelSwipeAnim(cardLayer);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) cardLayer.getLayoutParams();
        float from = (lp != null) ? lp.rightMargin : 0f;
        if (Math.abs(from - toOpenPx) < 1f) {
            applySwipeOpen(cardLayer, drawer, toOpenPx, drawerW);
            return;
        }
        ValueAnimator va = ValueAnimator.ofFloat(from, toOpenPx);
        va.setDuration(180L);
        va.setInterpolator(snapInterpolator);
        va.addUpdateListener(anim -> {
            float val = (Float) anim.getAnimatedValue();
            applySwipeOpen(cardLayer, drawer, val, drawerW);
        });
        cardLayer.setTag(va);
        va.start();
    }

    private void closeOpenDrawer(boolean animate) {
        revealedRecordId = -1L;
        if (openCardView != null) {
            View cv = openCardView;
            View dv = openDrawerView;
            int dw = openDrawerWidth;
            openCardView = null;
            openDrawerView = null;
            if (animate) {
                animateSwipeOpen(cv, dv, 0f, dw);
            } else {
                cancelSwipeAnim(cv);
                applySwipeOpen(cv, dv, 0f, dw);
            }
        }
    }

    private void refresh() {
        closeOpenDrawer(false);
        PresetStore.Data d = store.load();
        preset = null;
        for (PresetStore.Preset p : d.presets) if (p.id == pid) preset = p;

        if (preset == null) {
            finish();
            return;
        }
        if (titleView != null) titleView.setText(preset.name);

        records.clear();
        records.addAll(PresetStore.recordsOf(d, pid));
        adapter.notifyDataSetChanged();
        empty.setVisibility(records.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void submit() {
        String t = input.getText() == null ? "" : input.getText().toString().trim();
        if (t.isEmpty() && pendingImages.isEmpty()) return;
        store.addRecord(pid, t, new ArrayList<>(pendingImages));
        pendingImages.clear();
        input.setText("");
        refreshPendingStrip();
        refresh();
    }

    // ---- v1.2：预设记录也能带图（2026-12-03 指挥官要求）----
    private final java.util.List<String> pendingImages = new ArrayList<>();
    private LinearLayout presetPendingStrip;
    private LinearLayout col;
    private static final int REQ_PICK_PRESET_IMG = 7801;
    /** 2026-12-10：编辑已有记录时加图（与"新建"用的 7801 分开，避免串台）。 */
    private static final int REQ_PICK_EDIT_IMG = 7802;
    private java.util.List<String> editImages = new ArrayList<>();
    private long editRecordId = 0;
    private LinearLayout editStrip;
    private View editDialogView;

    private void pickImageForRecord() {
        try {
            android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(android.content.Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            i.putExtra(android.content.Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(i, REQ_PICK_PRESET_IMG);
        } catch (Throwable t) {
            android.widget.Toast.makeText(this, "打不开相册：" + t.getMessage(), android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;
        if (req == REQ_PICK_EDIT_IMG) {
            final java.util.List<android.net.Uri> uris2 = new ArrayList<>();
            android.content.ClipData clip2 = data.getClipData();
            if (clip2 != null) {
                for (int k = 0; k < clip2.getItemCount(); k++) uris2.add(clip2.getItemAt(k).getUri());
            } else if (data.getData() != null) uris2.add(data.getData());
            if (uris2.isEmpty()) return;
            new Thread(() -> {
                final java.util.List<String> saved2 = new ArrayList<>();
                for (android.net.Uri u : uris2) {
                    String n = MemoImageStore.save(this, u);
                    if (n != null) saved2.add(n);
                }
                runOnUiThread(() -> {
                    editImages.addAll(saved2);
                    refreshEditStrip();
                });
            }).start();
            return;
        }
        if (req != REQ_PICK_PRESET_IMG) return;
        final java.util.List<android.net.Uri> uris = new ArrayList<>();
        android.content.ClipData clip = data.getClipData();
        if (clip != null) {
            for (int k = 0; k < clip.getItemCount(); k++) uris.add(clip.getItemAt(k).getUri());
        } else if (data.getData() != null) uris.add(data.getData());
        if (uris.isEmpty()) return;
        new Thread(() -> {
            final java.util.List<String> saved = new ArrayList<>();
            for (android.net.Uri u : uris) {
                String n = MemoImageStore.save(this, u);
                if (n != null) saved.add(n);
            }
            runOnUiThread(() -> {
                pendingImages.addAll(saved);
                refreshPendingStrip();
            });
        }).start();
    }

    private void refreshPendingStrip() {
        SkinPack th = UiTheme.current();
        if (presetPendingStrip == null) {
            presetPendingStrip = new LinearLayout(this);
            presetPendingStrip.setOrientation(LinearLayout.HORIZONTAL);
            presetPendingStrip.setPadding(dp(th.spaceMd), 0, dp(th.spaceMd), dp(4));
            col.addView(presetPendingStrip, new LinearLayout.LayoutParams(-1, -2));
        }
        presetPendingStrip.removeAllViews();
        presetPendingStrip.setVisibility(pendingImages.isEmpty() ? View.GONE : View.VISIBLE);
        for (final String n : new ArrayList<>(pendingImages)) {
            android.widget.ImageView iv = new android.widget.ImageView(this);
            android.graphics.Bitmap bmp = MemoImageStore.load(this, n, dp(160));
            if (bmp != null) { iv.setImageBitmap(bmp); iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER); }
            iv.setOnClickListener(v -> {
                pendingImages.remove(n);
                MemoImageStore.delete(this, n);
                refreshPendingStrip();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(48));
            lp.setMargins(0, 0, dp(6), 0);
            presetPendingStrip.addView(iv, lp);
        }
    }

    /** 点击顶部标题字直接修改当前预设名称，原子写回 presets.json 并即时刷新顶栏。 */
    private void showRenamePresetDialog() {
        if (preset == null) return;
        SkinPack sp = UiTheme.current();
        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setHint("输入新标题…");
        et.setText(preset.name == null ? "" : preset.name);
        et.setSelection(et.getText().length());
        UiComponents.styleEditText(et, this, sp, sp.accentAlt);
        UiComponents.dialog(this)
                .setTitle("修改预设标题")
                .setView(et)
                .setPositiveButton("保存", (d, w) -> {
                    String next = et.getText() == null ? "" : et.getText().toString().trim();
                    if (next.isEmpty()) {
                        Toast.makeText(this, "标题不能为空", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    PresetStore.Data data = store.load();
                    boolean hit = false;
                    for (PresetStore.Preset p : data.presets) {
                        if (p.id == pid) {
                            p.name = next;
                            hit = true;
                            break;
                        }
                    }
                    if (hit && store.save(data)) {
                        refresh();
                        Toast.makeText(this, "已更新标题", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 像素风全文弹窗：左下角「＋ 编辑」可直接改这条，右下角「知道了」。 */
    private void showRecordDialog(final PresetStore.Record r) {
        SkinPack sp = UiTheme.current();
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.accentAlt, sp.accentAlt));
        panel.setPadding(dp(18), dp(16), dp(18), dp(16));

        // 头部：时间 + 标记徽章
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView meta = new TextView(this);
        meta.setText("LOG // " + PresetStore.humanTime(r.at, System.currentTimeMillis()));
        meta.setTextSize(Math.max(10.5f, sp.metaSize));
        UiTheme.applyTypeface(meta, sp, true);
        meta.setTextColor(sp.textMuted);
        head.addView(meta, new LinearLayout.LayoutParams(0, -2, 1f));

        if (r.mark == 1 || r.mark == 2) {
            int mc = (r.mark == 1) ? 0xFF6EF0C2 : 0xFFFF6B7A;
            TextView pill = UiComponents.techBadge(this, sp,
                    r.mark == 1 ? "✓ 已标对" : "✕ 已标不对",
                    mc, SkinPack.withAlpha(mc, 0x24), mc);
            head.addView(pill);
        }
        panel.addView(head);

        View div = new View(this);
        div.setBackgroundColor(SkinPack.withAlpha(sp.accentAlt, 0x44));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
        dlp.setMargins(0, dp(10), 0, dp(12));
        panel.addView(div, dlp);

        ScrollView bodyScroll = new ScrollView(this);
        TextView body = new TextView(this);
        body.setText(r.text == null ? "" : r.text);
        body.setTextSize(sp.bodySize + 0.5f);
        body.setTextColor(sp.text);
        body.setLineSpacing(dp(4), 1.25f);
        body.setTextIsSelectable(true);
        UiTheme.applyTypeface(body, sp, false);
        bodyScroll.addView(body);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.setMargins(0, 0, 0, dp(16));
        panel.addView(bodyScroll, slp);

        // 底部按钮行：左下角「＋ 编辑」像素键，右下角「知道了」像素键
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setView(panel)
                .create();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        Button editBtn = new Button(this);
        editBtn.setText("＋ 编辑");
        editBtn.setAllCaps(false);
        editBtn.setStateListAnimator(null);
        editBtn.setTextSize(sp.bodySize - 1f);
        UiTheme.applyTypeface(editBtn, sp, true);
        editBtn.setTextColor(0xFF0B0A14);
        editBtn.setBackground(PixelArt.pixelButton(this, sp, sp.accentAlt, sp.accentAlt,
                0xFFFFFFFF, sp.accent, true));
        editBtn.setPadding(dp(14), 0, dp(14), 0);
        editBtn.setOnClickListener(v -> {
            dlg.dismiss();
            askEditRecord(r);
        });
        btnRow.addView(editBtn, new LinearLayout.LayoutParams(-2, dp(40)));

        btnRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        Button okBtn = new Button(this);
        okBtn.setText("知道了");
        okBtn.setAllCaps(false);
        okBtn.setStateListAnimator(null);
        okBtn.setTextSize(sp.bodySize - 1f);
        UiTheme.applyTypeface(okBtn, sp, true);
        okBtn.setTextColor(sp.text);
        okBtn.setBackground(PixelArt.pixelButton(this, sp, sp.inset(), sp.borderStrong(),
                SkinPack.withAlpha(sp.accent, 0x33), sp.neutralPressed(), true));
        okBtn.setPadding(dp(18), 0, dp(18), 0);
        okBtn.setOnClickListener(v -> dlg.dismiss());
        btnRow.addView(okBtn, new LinearLayout.LayoutParams(-2, dp(40)));

        panel.addView(btnRow, new LinearLayout.LayoutParams(-1, -2));
        dlg.show();
    }

    /**
     * 编辑这条记录（2026-12-10 指挥官要求：<b>文字和图片一起改</b>）。
     *
     * <p>弹窗里：文字框 + 已有图的缩略图（每张右上角一个 ✕）+「＋ 加一张图」。
     * 保存时：文字可以为空（只要还有图）；被移除的图文件若没有别的记录在用，就删掉。
     */
    private void askEditRecord(final PresetStore.Record r) {
        final SkinPack sp0 = UiTheme.current();
        editRecordId = r.id;
        editImages = new ArrayList<>(r.images);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(4), dp(4), dp(4), dp(4));

        final EditText et = new EditText(this);
        et.setText(r.text);
        et.setSelection(r.text == null ? 0 : r.text.length());
        et.setHint("这条写了什么？");
        et.setTextSize(sp0.bodySize);
        UiTheme.applyTypeface(et, sp0, false);
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        box.addView(et, new LinearLayout.LayoutParams(-1, -2));

        editStrip = new LinearLayout(this);
        editStrip.setOrientation(LinearLayout.HORIZONTAL);
        editStrip.setPadding(0, dp(8), 0, dp(4));
        box.addView(editStrip, new LinearLayout.LayoutParams(-1, -2));

        Button addImg = new Button(this);
        addImg.setText("＋ 加一张图");
        addImg.setAllCaps(false);
        addImg.setStateListAnimator(null);
        addImg.setTextSize(sp0.metaSize);
        UiTheme.applyTypeface(addImg, sp0, true);
        addImg.setTextColor(sp0.text);
        addImg.setBackground(PixelArt.pixelButton(this, sp0, sp0.inset(), sp0.borderStrong(),
                SkinPack.withAlpha(sp0.accent, 0x22), sp0.neutralPressed(), true));
        addImg.setOnClickListener(v -> pickImageForEdit());
        LinearLayout.LayoutParams ailp = new LinearLayout.LayoutParams(-2, dp(38));
        ailp.setMargins(0, dp(4), 0, 0);
        box.addView(addImg, ailp);

        editDialogView = box;
        refreshEditStrip();

        UiComponents.dialog(this)
                .setTitle("编辑这条记录")
                .setView(box)
                .setNegativeButton("不改", null)
                .setPositiveButton("保存", (dlg, w) -> {
                    String t = et.getText() == null ? "" : et.getText().toString().trim();
                    java.util.List<String> keep = new ArrayList<>(editImages);
                    if (t.isEmpty() && keep.isEmpty()) {
                        android.widget.Toast.makeText(this, "文字和图至少留一个", android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    // 先记下"被移除的图"，存盘成功后再清文件
                    java.util.List<String> removed = new ArrayList<>();
                    for (String old : r.images) if (!keep.contains(old)) removed.add(old);
                    boolean ok = store.updateRecord(r.id, t, keep);
                    if (!ok) {
                        android.widget.Toast.makeText(this, "没存上，再试一次", android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    for (String n : removed) {
                        if (!isImageUsedByOthers(n, r.id)) MemoImageStore.delete(this, n);
                    }
                    refresh();
                })
                .show();
    }

    /** 刷新编辑弹窗里的缩略图条（每张带 ✕）。 */
    private void refreshEditStrip() {
        if (editStrip == null) return;
        SkinPack sp0 = UiTheme.current();
        editStrip.removeAllViews();
        for (final String n : new ArrayList<>(editImages)) {
            FrameLayout cell = new FrameLayout(this);
            android.widget.ImageView iv = new android.widget.ImageView(this);
            android.graphics.Bitmap bmp = MemoImageStore.load(this, n, dp(200));
            if (bmp != null) {
                iv.setImageBitmap(bmp);
                iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            }
            cell.addView(iv, new FrameLayout.LayoutParams(dp(84), dp(64)));

            TextView x = new TextView(this);
            x.setText("✕");
            x.setTextSize(11f);
            x.setGravity(android.view.Gravity.CENTER);
            x.setTextColor(0xFFFFFFFF);
            x.setBackgroundColor(0xCC000000);
            FrameLayout.LayoutParams xlp = new FrameLayout.LayoutParams(dp(18), dp(18));
            xlp.gravity = android.view.Gravity.END | android.view.Gravity.TOP;
            x.setClickable(true);
            x.setOnClickListener(v -> {
                editImages.remove(n);
                refreshEditStrip();
            });
            cell.addView(x, xlp);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(84), dp(64));
            clp.setMargins(0, 0, dp(8), 0);
            editStrip.addView(cell, clp);
        }
        editStrip.setVisibility(editImages.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void pickImageForEdit() {
        try {
            android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(android.content.Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            i.putExtra(android.content.Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(i, REQ_PICK_EDIT_IMG);
        } catch (Throwable t) {
            android.widget.Toast.makeText(this, "打不开相册：" + t.getMessage(), android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    /** 有没有"别的记录"还在用这张图（含正在编辑的这条之外的所有记录）。 */
    private boolean isImageUsedByOthers(String name, long exceptId) {
        PresetStore.Data d = store.load();
        for (PresetStore.Record r : d.records) {
            if (r.id == exceptId) continue;
            if (r.images != null && r.images.contains(name)) return true;
        }
        return false;
    }

    private void askDeleteRecord(final PresetStore.Record r) {
        UiComponents.dialog(this)
                .setTitle("删掉这条？")
                .setMessage(r.text)
                .setNegativeButton("不删", null)
                .setPositiveButton("删掉", (d, w) -> {
                    store.removeRecord(r.id);
                    refresh();
                })
                .show();
    }

    /** 盖在记录上的 8-bit 像素印章：锐利绿勾（✓ 对）或红叉（✕ 不对），严丝合缝贴合像素风且不顶出边框。 */
    private static class MarkView extends View {
        private static final String[] CHECK_GRID = {
            "...........oo.",
            "..........oHHo",
            ".........oHHMo",
            "........oHMMo.",
            ".oo....oHMMo..",
            "oHHo..oHMMo...",
            "oHMMooHMMo....",
            ".oHMMMMMo.....",
            "..oMMMMo......",
            "...oMMo.......",
            "....oo........"
        };
        private static final String[] CROSS_GRID = {
            ".oo.......oo.",
            "oHHo.....oHHo",
            "oHMMo...oHMMo",
            ".oHMMo.oHMMo.",
            "..oHMMMMMMo..",
            "...oMMMMMo...",
            "..oHMMMMMMo..",
            ".oHMMo.oHMMo.",
            "oHMMo...oHMMo",
            "oMMo.....oMMo",
            ".oo.......oo."
        };

        private final boolean check;
        private final Paint p = new Paint();

        MarkView(Context c, boolean check) {
            super(c);
            this.check = check;
            p.setAntiAlias(false);
            p.setStyle(Paint.Style.FILL);
        }

        @Override protected void onDraw(android.graphics.Canvas c) {
            String[] grid = check ? CHECK_GRID : CROSS_GRID;
            int rows = grid.length;
            int cols = grid[0].length();
            float cell = Math.max(2f, (float) Math.floor(Math.min(getWidth() / (float) cols, getHeight() / (float) rows)));
            float ox = (getWidth() - cols * cell) / 2f;
            float oy = (getHeight() - rows * cell) / 2f;

            int colOutline = 0xEE090714;
            int colMain = check ? 0xFF6EF0C2 : 0xFFFF6B7A;
            int colHi = check ? 0xFFD8FFF0 : 0xFFFFD6DC;

            for (int r = 0; r < rows; r++) {
                String line = grid[r];
                for (int col = 0; col < cols; col++) {
                    char ch = line.charAt(col);
                    if (ch == '.') continue;
                    p.setColor(ch == 'o' ? colOutline : (ch == 'H' ? colHi : colMain));
                    float x = ox + col * cell;
                    float y = oy + r * cell;
                    c.drawRect(x, y, x + cell, y + cell, p);
                }
            }
        }
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private class RecordAdapter extends BaseAdapter {
        @Override public int getCount() { return records.size(); }
        @Override public Object getItem(int i) { return records.get(i); }
        @Override public long getItemId(int i) { return records.get(i).id; }

        @Override public View getView(int pos, View convert, ViewGroup parent) {
            SkinPack sp = UiTheme.current();
            final PresetStore.Record r = records.get(pos);
            // 纯符号双键抽屉：两枚 48dp 方正像素图标键 + 间距 = 108dp，给卡片留足文字展示宽度
            final int drawerW = dp(108);

            FrameLayout holder = new FrameLayout(PresetDetailActivity.this);
            AbsListView.LayoutParams hlp = new AbsListView.LayoutParams(-1, -2);
            holder.setLayoutParams(hlp);
            holder.setClipChildren(false);
            holder.setClipToPadding(false);

            // ---- 1. 底层右侧纯符号像素抽屉（「✓」/「✕」，无任何多余汉字）----
            final LinearLayout drawer = new LinearLayout(PresetDetailActivity.this);
            drawer.setOrientation(LinearLayout.HORIZONTAL);
            drawer.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
            drawer.setPadding(dp(6), dp(2), 0, dp(2));

            Button okBtn = buildDrawerSymbolBtn("✓", "标记对",
                    0xFF0B0A14, 0xFF6EF0C2, 0xFF9BF5D6, 0xFF4FD9A6, sp);
            okBtn.setOnClickListener(v -> {
                store.markRecord(r.id, r.mark == 1 ? 0 : 1);
                refresh();
            });
            drawer.addView(okBtn, new LinearLayout.LayoutParams(dp(48), dp(42)));

            Button ngBtn = buildDrawerSymbolBtn("✕", "标记不对",
                    0xFFFFFFFF, 0xFFFF6B7A, 0xFFFF9AA6, 0xFFD9546A, sp);
            ngBtn.setOnClickListener(v -> {
                store.markRecord(r.id, r.mark == 2 ? 0 : 2);
                refresh();
            });
            LinearLayout.LayoutParams ngLp = new LinearLayout.LayoutParams(dp(48), dp(42));
            ngLp.setMargins(dp(6), 0, 0, 0);
            drawer.addView(ngBtn, ngLp);

            FrameLayout.LayoutParams dLp = new FrameLayout.LayoutParams(drawerW, -1);
            dLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
            holder.addView(drawer, dLp);

            // ---- 2. 前景卡片层（左边界固定 x=0，左滑时平滑收缩 rightMargin，文字永不出界！）----
            final FrameLayout cardLayer = new FrameLayout(PresetDetailActivity.this);
            cardLayer.setClickable(true);
            cardLayer.setLongClickable(true);

            LinearLayout row = new LinearLayout(PresetDetailActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int accent = (r.mark == 1) ? 0xFF6EF0C2 : (r.mark == 2 ? 0xFFFF6B7A : sp.accentAlt);
            row.setBackground(PixelArt.pixelCard(PresetDetailActivity.this, sp,
                    sp.surface, sp.borderStrong(), accent));
            row.setPadding(dp(sp.spaceLg), dp(14), dp(14), dp(14));

            // v1.2：有图的记录，缩略图排在文字上面（72dp，点开全屏）
            if (r.images != null && !r.images.isEmpty()) {
                LinearLayout imgRow = new LinearLayout(PresetDetailActivity.this);
                imgRow.setOrientation(LinearLayout.HORIZONTAL);
                imgRow.setPadding(0, dp(2), 0, dp(4));
                for (final String n : r.images) {
                    android.widget.ImageView iv = new android.widget.ImageView(PresetDetailActivity.this);
                    android.graphics.Bitmap bmp = MemoImageStore.load(PresetDetailActivity.this, n, dp(160));
                    if (bmp != null) { iv.setImageBitmap(bmp); iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER); }
                    iv.setOnClickListener(v -> {
                        android.content.Intent it = new android.content.Intent(PresetDetailActivity.this, ImageViewActivity.class);
                        it.putExtra(ImageViewActivity.EXTRA_NAME, n);
                        startActivity(it);
                    });
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-2, dp(72));
                    ilp.setMargins(0, 0, dp(8), 0);
                    imgRow.addView(iv, ilp);
                }
                row.setOrientation(LinearLayout.VERTICAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.addView(imgRow, new LinearLayout.LayoutParams(-1, -2));
            }

            TextView text = new TextView(PresetDetailActivity.this);
            text.setText(r.text);
            text.setTextSize(sp.bodySize);
            text.setTextColor(sp.text);
            UiTheme.applyTypeface(text, sp, false);
            text.setSingleLine(true);
            text.setEllipsize(TextUtils.TruncateAt.END);

            TextView time = new TextView(PresetDetailActivity.this);
            time.setText(PresetStore.humanTime(r.at, System.currentTimeMillis()));
            time.setTextSize(Math.max(10f, sp.metaSize - 1f));
            UiTheme.applyTypeface(time, sp, false);
            time.setTextColor(sp.textMuted);
            time.setPadding(dp(10), 0, 0, 0);

            // 2026-12-10 修：带图时 row 是竖排，文字不能再给"宽度 0 + 权重 1"
            // （竖排里权重作用在高度上，宽度会变成 0，文字整条看不见）。
            if (r.images != null && !r.images.isEmpty()) {
                LinearLayout line = new LinearLayout(PresetDetailActivity.this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                line.setGravity(Gravity.CENTER_VERTICAL);
                line.addView(text, new LinearLayout.LayoutParams(0, -2, 1f));
                line.addView(time);
                row.addView(line, new LinearLayout.LayoutParams(-1, -2));
            } else {
                row.addView(text, new LinearLayout.LayoutParams(0, -2, 1f));
                row.addView(time);
            }

            cardLayer.addView(row, new FrameLayout.LayoutParams(-1, -2));

            // 标记视觉：卡片柔和去色压暗 + 锐利 8-bit 像素 ✓/✕ 印章稳稳落在卡片中央（不顶破上下边）
            if (r.mark != 0) {
                row.setLayerType(View.LAYER_TYPE_HARDWARE, markGrayPaint);
                row.setAlpha(0.58f);
                MarkView mark = new MarkView(PresetDetailActivity.this, r.mark == 1);
                FrameLayout.LayoutParams mkLp = new FrameLayout.LayoutParams(dp(44), dp(34));
                mkLp.gravity = Gravity.CENTER;
                cardLayer.addView(mark, mkLp);
            }

            FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(-1, -2);
            holder.addView(cardLayer, cardLp);

            // 还原已展开状态（收起时彻底隐藏底层抽屉，避免半透明打标卡片透底）
            boolean isOpen = (revealedRecordId == r.id);
            applySwipeOpen(cardLayer, drawer, isOpen ? drawerW : 0f, drawerW);
            if (isOpen) {
                openCardView = cardLayer;
                openDrawerView = drawer;
                openDrawerWidth = drawerW;
            }

            // ---- 3. 丝滑 1:1 跟手左滑物理手势（与竖向滚动、单击、长按零冲突）----
            cardLayer.setOnClickListener(v -> {
                if (revealedRecordId != -1L) {
                    closeOpenDrawer(true);
                } else {
                    showRecordDialog(r);
                }
            });
            cardLayer.setOnLongClickListener(v -> {
                if (revealedRecordId != -1L) {
                    closeOpenDrawer(true);
                    return true;
                }
                askDeleteRecord(r);
                return true;
            });

            final float[] downRaw = { 0f, 0f };
            final float[] startOpen = { 0f };
            final boolean[] lockedHoriz = { false };
            final boolean[] lockedVert = { false };
            final VelocityTracker[] vt = { null };

            cardLayer.setOnTouchListener((v, ev) -> {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        cancelSwipeAnim(v);
                        downRaw[0] = ev.getRawX();
                        downRaw[1] = ev.getRawY();
                        FrameLayout.LayoutParams lpDown = (FrameLayout.LayoutParams) v.getLayoutParams();
                        startOpen[0] = (lpDown != null) ? lpDown.rightMargin : 0f;
                        lockedHoriz[0] = false;
                        lockedVert[0] = false;
                        if (vt[0] != null) vt[0].recycle();
                        vt[0] = VelocityTracker.obtain();
                        vt[0].addMovement(ev);
                        return false;

                    case MotionEvent.ACTION_MOVE: {
                        if (vt[0] != null) vt[0].addMovement(ev);
                        float dx = ev.getRawX() - downRaw[0];
                        float dy = ev.getRawY() - downRaw[1];

                        if (!lockedHoriz[0] && !lockedVert[0]) {
                            if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                                // 本来是关着的且往右滑 → 不抢占
                                if (startOpen[0] <= 1f && dx > 0) {
                                    lockedVert[0] = true;
                                    return false;
                                }
                                lockedHoriz[0] = true;
                                v.cancelLongPress();
                                v.setPressed(false);
                                if (v.getParent() != null) {
                                    v.getParent().requestDisallowInterceptTouchEvent(true);
                                }
                                if (listView != null) {
                                    listView.requestDisallowInterceptTouchEvent(true);
                                }
                                if (openCardView != null && openCardView != v) {
                                    closeOpenDrawer(true);
                                }
                            } else if (Math.abs(dy) > touchSlop) {
                                lockedVert[0] = true;
                                return false;
                            }
                        }

                        if (lockedHoriz[0]) {
                            // 左滑 dx < 0 ⇒ openPx 增大
                            float rawOpen = startOpen[0] - dx;
                            float clamped;
                            if (rawOpen < 0f) {
                                clamped = 0f;
                            } else if (rawOpen > drawerW) {
                                clamped = drawerW + Math.min(dp(18), (rawOpen - drawerW) * 0.22f);
                            } else {
                                clamped = rawOpen;
                            }
                            applySwipeOpen(v, drawer, clamped, drawerW);
                            return true;
                        }
                        return false;
                    }

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(false);
                        }
                        if (listView != null) {
                            listView.requestDisallowInterceptTouchEvent(false);
                        }
                        float vx = 0f;
                        if (vt[0] != null) {
                            vt[0].addMovement(ev);
                            vt[0].computeCurrentVelocity(1000);
                            vx = vt[0].getXVelocity();
                            vt[0].recycle();
                            vt[0] = null;
                        }
                        if (!lockedHoriz[0]) {
                            return false;
                        }
                        FrameLayout.LayoutParams lpUp = (FrameLayout.LayoutParams) v.getLayoutParams();
                        float curOpen = (lpUp != null) ? lpUp.rightMargin : 0f;
                        boolean shouldOpen;
                        if (vx < -420f) {
                            shouldOpen = true;
                        } else if (vx > 420f) {
                            shouldOpen = false;
                        } else {
                            shouldOpen = (curOpen > drawerW * 0.36f);
                        }

                        animateSwipeOpen(v, drawer, shouldOpen ? drawerW : 0f, drawerW);

                        if (shouldOpen) {
                            revealedRecordId = r.id;
                            openCardView = v;
                            openDrawerView = drawer;
                            openDrawerWidth = drawerW;
                        } else if (revealedRecordId == r.id) {
                            revealedRecordId = -1L;
                            openCardView = null;
                            openDrawerView = null;
                        }
                        lockedHoriz[0] = false;
                        return true;
                    }
                    default:
                        return lockedHoriz[0];
                }
            });

            return holder;
        }

        private Button buildDrawerSymbolBtn(String symbol, String desc, int textColor,
                                            int bg, int hi, int press, SkinPack sp) {
            Button b = new Button(PresetDetailActivity.this);
            b.setText(symbol);
            b.setContentDescription(desc);
            b.setAllCaps(false);
            b.setStateListAnimator(null);
            b.setSingleLine(true);
            b.setTextSize(18f);
            b.setPadding(0, 0, 0, 0);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setGravity(Gravity.CENTER);
            UiTheme.applyTypeface(b, sp, true);
            b.setTextColor(textColor);
            b.setBackground(PixelArt.pixelButton(PresetDetailActivity.this, bg, bg, hi, press, true));
            return b;
        }
    }
}
