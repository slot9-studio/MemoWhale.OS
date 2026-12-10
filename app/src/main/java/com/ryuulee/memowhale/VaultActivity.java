package com.ryuulee.memowhale;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * P5 独立工具 · 密码保险箱（VAULT.SEC）。
 *
 * <p>专门存放重要私密条目（账号/证件/密钥/隐私备忘）：
 * <ul>
 *   <li>首次进入设置主密码（双次校验 + 可选提示语），全库 AES-256-GCM 密文落盘；</li>
 *   <li>每次切后台 / onPause 自动清空内存密钥并立即上锁；</li>
 *   <li>解锁后支持新建、编辑、删除、单条显隐遮罩（默认打码保护隐私）、一键复制与修改主密码。</li>
 * </ul>
 */
public class VaultActivity extends Activity {

    private static final String[] TAGS = { "账号", "密码", "证件", "隐私", "密钥" };

    private SkinPack sp;
    private String sessionPassword = null;
    private String currentHint = "";
    private final List<VaultStore.SecretItem> items = new ArrayList<>();
    private final Set<Long> revealedIds = new HashSet<>();

    private FrameLayout contentHost;
    private Button lockBtn;
    private Button chgPwdBtn;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);
        buildShell();
        renderCurrentState();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // 离开页面自动清空内存中的主密码和明文条目，保障安全
        if (sessionPassword != null) {
            lockNow(false);
        }
    }

    private void buildShell() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));
        if (sp.ambientGlow && sp.ambientGlowAlpha > 0) {
            root.addView(new PixelArt.AmbientNeonGlowView(this, sp), new FrameLayout.LayoutParams(-1, -1));
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // 顶栏
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(12), dp(12), dp(12), dp(12));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        Button back = new Button(this);
        back.setText("‹ 返回");
        back.setTextSize(sp.monoSize);
        UiComponents.styleBarButton(back, this, sp, sp.borderStrong(), sp.text);
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(dp(72), dp(36)));

        TextView title = new TextView(this);
        title.setText("保险箱");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 1);
        title.setPadding(dp(10), 0, dp(8), 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        chgPwdBtn = new Button(this);
        chgPwdBtn.setText("改密码");
        chgPwdBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        UiComponents.styleBarButton(chgPwdBtn, this, sp, sp.warn, sp.warn);
        chgPwdBtn.setOnClickListener(v -> showChangePasswordDialog());
        LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(-2, dp(34));
        cpLp.setMargins(0, 0, dp(6), 0);
        bar.addView(chgPwdBtn, cpLp);

        lockBtn = new Button(this);
        lockBtn.setText("上锁");
        lockBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        UiComponents.styleBarButton(lockBtn, this, sp, sp.err, sp.err);
        lockBtn.setOnClickListener(v -> lockNow(true));
        bar.addView(lockBtn, new LinearLayout.LayoutParams(-2, dp(34)));

        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        contentHost = new FrameLayout(this);
        col.addView(contentHost, new LinearLayout.LayoutParams(-1, 0, 1f));

        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        PixelTransition.playIfNeeded(this);
    }

    private void lockNow(boolean showToast) {
        sessionPassword = null;
        items.clear();
        revealedIds.clear();
        if (showToast) {
            Toast.makeText(this, "保险箱已上锁", Toast.LENGTH_SHORT).show();
        }
        renderCurrentState();
    }

    private void renderCurrentState() {
        contentHost.removeAllViews();
        boolean unlocked = (sessionPassword != null);
        chgPwdBtn.setVisibility(unlocked ? View.VISIBLE : View.GONE);
        lockBtn.setVisibility(unlocked ? View.VISIBLE : View.GONE);

        if (!VaultStore.isInitialized(this)) {
            renderSetupView();
        } else if (!unlocked) {
            renderUnlockView();
        } else {
            renderUnlockedList();
        }
    }

    private void renderSetupView() {
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(26), dp(18), dp(24));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.warn, sp.warn));
        card.setPadding(dp(16), dp(18), dp(16), dp(16));

        TextView badge = UiComponents.techBadge(this, sp, "AES-256-GCM // ZERO-PLAINTEXT",
                sp.warn, sp.softTint(sp.warn), sp.warn);
        card.addView(badge, new LinearLayout.LayoutParams(-2, -2));

        TextView head = new TextView(this);
        head.setText("初始化密码保险箱");
        head.setTextSize(sp.titleSize + 2);
        UiTheme.applyTypeface(head, sp, true);
        head.setTextColor(sp.text);
        head.setPadding(0, dp(10), 0, dp(4));
        card.addView(head);

        TextView desc = new TextView(this);
        desc.setText("请设置你的主密码（至少 4 位）。保险箱内的所有重要条目均在本地使用 AES-256-GCM 密文保存，切后台即自动上锁。");
        desc.setTextSize(Math.max(11f, sp.metaSize + 0.5f));
        UiTheme.applyTypeface(desc, sp, false);
        desc.setTextColor(sp.textMuted);
        desc.setLineSpacing(dp(2), 1.2f);
        desc.setPadding(0, 0, 0, dp(14));
        card.addView(desc);

        EditText pwd1 = makePasswordInput("输入主密码（至少 4 位）");
        card.addView(pwd1, marginBottom(10));

        EditText pwd2 = makePasswordInput("再次确认主密码");
        card.addView(pwd2, marginBottom(10));

        EditText hintEt = new EditText(this);
        hintEt.setHint("密码提示语（可选，不会存密码本身）");
        hintEt.setSingleLine(true);
        UiComponents.styleEditText(hintEt, this, sp, sp.accentAlt);
        card.addView(hintEt, marginBottom(14));

        Button createBtn = new Button(this);
        createBtn.setText("创建并进入保险箱");
        createBtn.setTextSize(sp.bodySize);
        UiComponents.styleAmberButton(createBtn, this, sp);
        createBtn.setOnClickListener(v -> {
            String p1 = pwd1.getText().toString();
            String p2 = pwd2.getText().toString();
            if (p1.length() < 4) {
                Toast.makeText(this, "主密码至少需要 4 位", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!p1.equals(p2)) {
                Toast.makeText(this, "两次输入的密码不一致", Toast.LENGTH_SHORT).show();
                return;
            }
            String h = hintEt.getText().toString().trim();
            if (VaultStore.initVault(this, p1, h)) {
                sessionPassword = p1;
                currentHint = h;
                items.clear();
                Toast.makeText(this, "保险箱已创建（AES-256 加密就绪）", Toast.LENGTH_SHORT).show();
                renderCurrentState();
            } else {
                Toast.makeText(this, "初始化失败，请重试", Toast.LENGTH_SHORT).show();
            }
        });
        card.addView(createBtn, new LinearLayout.LayoutParams(-1, dp(46)));

        box.addView(card);
        sv.addView(box, new ViewGroup.LayoutParams(-1, -2));
        contentHost.addView(sv, new FrameLayout.LayoutParams(-1, -1));
    }

    private void renderUnlockView() {
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(36), dp(18), dp(24));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.accentAlt, sp.warn));
        card.setPadding(dp(16), dp(18), dp(16), dp(16));

        TextView badge = UiComponents.techBadge(this, sp, "LOCKED // VAULT.SEC",
                sp.err, sp.softTint(sp.err), sp.err);
        card.addView(badge, new LinearLayout.LayoutParams(-2, -2));

        TextView head = new TextView(this);
        head.setText("输入主密码解锁保险箱");
        head.setTextSize(sp.titleSize + 2);
        UiTheme.applyTypeface(head, sp, true);
        head.setTextColor(sp.text);
        head.setPadding(0, dp(10), 0, dp(6));
        card.addView(head);

        String hint = VaultStore.readHint(this);
        if (!hint.isEmpty()) {
            TextView htv = new TextView(this);
            htv.setText("密码提示：" + hint);
            htv.setTextSize(Math.max(11f, sp.metaSize + 0.5f));
            UiTheme.applyTypeface(htv, sp, false);
            htv.setTextColor(sp.warn);
            htv.setPadding(0, 0, 0, dp(10));
            card.addView(htv);
        }

        EditText pwdEt = makePasswordInput("输入主密码…");
        card.addView(pwdEt, marginBottom(14));

        Button unlockBtn = new Button(this);
        unlockBtn.setText("解锁保险箱");
        unlockBtn.setTextSize(sp.bodySize);
        UiComponents.styleCyanButton(unlockBtn, this, sp);
        unlockBtn.setOnClickListener(v -> {
            String pwd = pwdEt.getText().toString();
            List<VaultStore.SecretItem> dec = VaultStore.unlock(this, pwd);
            if (dec == null) {
                Toast.makeText(this, "密码错误，无法解密", Toast.LENGTH_SHORT).show();
                pwdEt.setText("");
                return;
            }
            sessionPassword = pwd;
            currentHint = VaultStore.readHint(this);
            items.clear();
            items.addAll(dec);
            revealedIds.clear();
            Toast.makeText(this, "保险箱已解锁（共 " + items.size() + " 条）", Toast.LENGTH_SHORT).show();
            renderCurrentState();
        });
        card.addView(unlockBtn, new LinearLayout.LayoutParams(-1, dp(46)));

        Button resetBtn = new Button(this);
        resetBtn.setText("忘记密码？清空重置保险箱");
        resetBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        UiComponents.styleNeutralButton(resetBtn, this, sp);
        resetBtn.setOnClickListener(v -> confirmWipeVault());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, dp(38));
        rlp.setMargins(0, dp(12), 0, 0);
        card.addView(resetBtn, rlp);

        box.addView(card);
        sv.addView(box, new ViewGroup.LayoutParams(-1, -2));
        contentHost.addView(sv, new FrameLayout.LayoutParams(-1, -1));
    }

    private void renderUnlockedList() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), dp(12), dp(12), dp(16));

        if (items.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("保险箱里还是空的\n\n点下方「＋ 新建机密条目」存入你的重要信息");
            UiComponents.styleEmptyView(empty, this, sp);
            list.addView(empty);
        } else {
            for (VaultStore.SecretItem it : items) {
                list.addView(buildSecretCard(it));
            }
        }
        sv.addView(list, new ViewGroup.LayoutParams(-1, -2));
        wrap.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setBackground(UiDrawables.bottomBar(this, sp));
        bottom.setPadding(dp(14), dp(10), dp(14), dp(12));

        Button addBtn = new Button(this);
        addBtn.setText("＋ 新建机密条目");
        addBtn.setTextSize(sp.bodySize);
        UiComponents.styleMintButton(addBtn, this, sp);
        addBtn.setOnClickListener(v -> showEditItemDialog(null));
        bottom.addView(addBtn, new LinearLayout.LayoutParams(-1, dp(46)));

        wrap.addView(bottom, new LinearLayout.LayoutParams(-1, -2));
        contentHost.addView(wrap, new FrameLayout.LayoutParams(-1, -1));
    }

    private View buildSecretCard(final VaultStore.SecretItem it) {
        boolean revealed = revealedIds.contains(it.id);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(PixelArt.pixelCard(this, sp, sp.surface,
                revealed ? sp.warn : sp.borderStrong(), revealed ? sp.warn : sp.accentAlt));
        card.setPadding(dp(12), dp(10), dp(12), dp(10));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView tag = UiComponents.techBadge(this, sp, it.tag.isEmpty() ? "机密" : it.tag,
                sp.warn, sp.softTint(sp.warn), sp.warn);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.setMargins(0, 0, dp(8), 0);
        top.addView(tag, tlp);

        TextView title = new TextView(this);
        title.setText(it.title.isEmpty() ? "未命名条目" : it.title);
        title.setTextSize(sp.titleSize - 1);
        UiTheme.applyTypeface(title, sp, true);
        title.setTextColor(sp.text);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView when = new TextView(this);
        when.setText(new SimpleDateFormat("M/d HH:mm", Locale.CHINA).format(new Date(it.updatedAt)));
        when.setTextSize(Math.max(10f, sp.metaSize - 1f));
        UiTheme.applyTypeface(when, sp, false);
        when.setTextColor(sp.textMuted);
        top.addView(when);
        card.addView(top);

        TextView bodyTv = new TextView(this);
        bodyTv.setText(revealed ? it.body : "••••••••  （点击下方「显示」查看正文）");
        bodyTv.setTextSize(sp.bodySize);
        UiTheme.applyTypeface(bodyTv, sp, false);
        bodyTv.setTextColor(revealed ? sp.text : sp.textMuted);
        bodyTv.setLineSpacing(dp(2), 1.2f);
        bodyTv.setPadding(0, dp(10), 0, dp(10));
        bodyTv.setTextIsSelectable(revealed);
        card.addView(bodyTv);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);

        Button eyeBtn = makeSmallBtn(revealed ? "隐藏" : "显示", false, sp.accentAlt);
        eyeBtn.setOnClickListener(v -> {
            if (revealedIds.contains(it.id)) revealedIds.remove(it.id);
            else revealedIds.add(it.id);
            renderCurrentState();
        });
        btnRow.addView(eyeBtn, btnLp(true));

        Button copyBtn = makeSmallBtn("复制", false, sp.ok);
        copyBtn.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(it.title, it.body));
                Toast.makeText(this, "已复制机密正文", Toast.LENGTH_SHORT).show();
            }
        });
        btnRow.addView(copyBtn, btnLp(true));

        Button editBtn = makeSmallBtn("编辑", false, sp.borderStrong());
        editBtn.setOnClickListener(v -> showEditItemDialog(it));
        btnRow.addView(editBtn, btnLp(true));

        Button delBtn = makeSmallBtn("删除", true, sp.err);
        delBtn.setOnClickListener(v -> confirmDeleteItem(it));
        btnRow.addView(delBtn, btnLp(false));

        card.addView(btnRow);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(10));
        card.setLayoutParams(lp);
        return card;
    }

    private Button makeSmallBtn(String text, boolean danger, int stroke) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(Math.max(10.5f, sp.metaSize));
        b.setPadding(dp(4), 0, dp(4), 0);
        if (danger) UiComponents.styleDangerButton(b, this, sp);
        else UiComponents.styleBarButton(b, this, sp, stroke, stroke == sp.borderStrong() ? sp.text : stroke);
        return b;
    }

    private LinearLayout.LayoutParams btnLp(boolean rightGap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(34), 1f);
        if (rightGap) lp.setMargins(0, 0, dp(6), 0);
        return lp;
    }

    private void showEditItemDialog(final VaultStore.SecretItem existing) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        final String[] chosenTag = { existing != null ? existing.tag : TAGS[0] };
        LinearLayout tagRow = new LinearLayout(this);
        tagRow.setOrientation(LinearLayout.HORIZONTAL);
        final List<Button> tagBtns = new ArrayList<>();
        Runnable syncTags = () -> {
            for (int i = 0; i < TAGS.length; i++) {
                if (TAGS[i].equals(chosenTag[0])) UiComponents.styleAmberButton(tagBtns.get(i), this, sp);
                else UiComponents.styleNeutralButton(tagBtns.get(i), this, sp);
            }
        };
        for (int i = 0; i < TAGS.length; i++) {
            final String tg = TAGS[i];
            Button tb = new Button(this);
            tb.setText(tg);
            tb.setTextSize(10.5f);
            tb.setPadding(0, 0, 0, 0);
            tb.setOnClickListener(v -> { chosenTag[0] = tg; syncTags.run(); });
            tagBtns.add(tb);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(30), 1f);
            if (i > 0) lp.setMargins(dp(4), 0, 0, 0);
            tagRow.addView(tb, lp);
        }
        syncTags.run();
        box.addView(tagRow, marginBottom(10));

        EditText titleEt = new EditText(this);
        titleEt.setHint("条目标题（如：银行卡/重要账号/恢复码）");
        titleEt.setSingleLine(true);
        if (existing != null) titleEt.setText(existing.title);
        box.addView(titleEt, marginBottom(8));

        EditText bodyEt = new EditText(this);
        bodyEt.setHint("重要机密内容（将通过 AES-256-GCM 加密存盘）…");
        bodyEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        bodyEt.setMinLines(3);
        if (existing != null) bodyEt.setText(existing.body);
        box.addView(bodyEt, new LinearLayout.LayoutParams(-1, -2));

        UiComponents.dialog(this)
                .setTitle(existing == null ? "新建机密条目" : "编辑机密条目")
                .setView(box)
                .setPositiveButton("加密保存", (d, w) -> {
                    String t = titleEt.getText().toString().trim();
                    String bd = bodyEt.getText().toString().trim();
                    if (t.isEmpty() && bd.isEmpty()) {
                        Toast.makeText(this, "标题和内容不能同时为空", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (existing == null) {
                        VaultStore.SecretItem ni = new VaultStore.SecretItem();
                        ni.id = System.currentTimeMillis();
                        ni.title = t.isEmpty() ? "未命名条目" : t;
                        ni.body = bd;
                        ni.tag = chosenTag[0];
                        ni.updatedAt = ni.id;
                        items.add(0, ni);
                    } else {
                        existing.title = t.isEmpty() ? "未命名条目" : t;
                        existing.body = bd;
                        existing.tag = chosenTag[0];
                        existing.updatedAt = System.currentTimeMillis();
                    }
                    if (VaultStore.save(this, sessionPassword, currentHint, items)) {
                        Toast.makeText(this, "已加密落盘", Toast.LENGTH_SHORT).show();
                        renderCurrentState();
                    } else {
                        Toast.makeText(this, "加密保存失败", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmDeleteItem(VaultStore.SecretItem it) {
        UiComponents.dialog(this)
                .setTitle("删除机密条目？")
                .setMessage("确定永久删除「" + it.title + "」？此操作不进公开回收站，删除后无法恢复。")
                .setPositiveButton("确认删除", (d, w) -> {
                    items.remove(it);
                    revealedIds.remove(it.id);
                    VaultStore.save(this, sessionPassword, currentHint, items);
                    Toast.makeText(this, "已彻底删除", Toast.LENGTH_SHORT).show();
                    renderCurrentState();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showChangePasswordDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        EditText oldEt = makePasswordInput("当前主密码");
        EditText new1Et = makePasswordInput("新主密码（至少 4 位）");
        EditText new2Et = makePasswordInput("确认新主密码");
        EditText hintEt = new EditText(this);
        hintEt.setHint("新提示语（可选）");
        hintEt.setSingleLine(true);
        hintEt.setText(currentHint);

        box.addView(oldEt, marginBottom(8));
        box.addView(new1Et, marginBottom(8));
        box.addView(new2Et, marginBottom(8));
        box.addView(hintEt, new LinearLayout.LayoutParams(-1, -2));

        UiComponents.dialog(this)
                .setTitle("修改保险箱主密码")
                .setView(box)
                .setPositiveButton("更新密钥", (d, w) -> {
                    if (!oldEt.getText().toString().equals(sessionPassword)) {
                        Toast.makeText(this, "当前主密码不对", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String n1 = new1Et.getText().toString();
                    String n2 = new2Et.getText().toString();
                    if (n1.length() < 4 || !n1.equals(n2)) {
                        Toast.makeText(this, "新密码需至少 4 位且两次一致", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String nh = hintEt.getText().toString().trim();
                    if (VaultStore.save(this, n1, nh, items)) {
                        sessionPassword = n1;
                        currentHint = nh;
                        Toast.makeText(this, "主密码已更新并重新加密全库", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmWipeVault() {
        UiComponents.dialog(this)
                .setTitle("清空重置保险箱？")
                .setMessage("因为采用本地零知识 AES-256 加密，忘记主密码无法找回原密文。确认清空旧保险箱并重新设置主密码吗？")
                .setPositiveButton("确认清空", (d, w) -> {
                    VaultStore.wipe(this);
                    sessionPassword = null;
                    items.clear();
                    Toast.makeText(this, "已清空，请重新设置主密码", Toast.LENGTH_SHORT).show();
                    renderCurrentState();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private EditText makePasswordInput(String hint) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        UiComponents.styleEditText(et, this, sp, sp.accentAlt);
        return et;
    }

    private LinearLayout.LayoutParams marginBottom(int mbDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(mbDp));
        return lp;
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
}
