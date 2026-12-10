package com.ryuulee.memowhale;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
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

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * P5 独立工具 · 密码学加密实验室（CIPHER.KEY · 套娃连环加密版）。
 *
 * <p>收录 24 种主流现代加密、哈希摘要、经典密码、编码与隐写算法，支持「点击输出卡片继续套娃加密」
 * 以及「自动连环套娃」模式：每点一次算法自动在前一层密文上叠加新一重加密，记录完整套娃配方栈，
 * 支持「撤销一层」与「一键逆向剥洋葱」按严格逆序逐层还原原始明文。
 */
public class CryptoLabActivity extends Activity {

    private static final String BASE32_ALPHA = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final Map<Character, String> TO_MORSE = new HashMap<>();
    private static final Map<String, Character> FROM_MORSE = new HashMap<>();

    static {
        String[][] m = {
                {"A",".-"}, {"B","-..."}, {"C","-.-."}, {"D","-.."}, {"E","."}, {"F","..-."},
                {"G","--."}, {"H","...."}, {"I",".."}, {"J",".---"}, {"K","-.-"}, {"L",".-.."},
                {"M","--"}, {"N","-."}, {"O","---"}, {"P",".--."}, {"Q","--.-"}, {"R",".-."},
                {"S","..."}, {"T","-"}, {"U","..-"}, {"V","...-"}, {"W",".--"}, {"X","-..-"},
                {"Y","-.--"}, {"Z","--.."},
                {"0","-----"}, {"1",".----"}, {"2","..---"}, {"3","...--"}, {"4","....-"},
                {"5","....."}, {"6","-...."}, {"7","--..."}, {"8","---.."}, {"9","----."},
                {".",".-.-.-"}, {",","--..--"}, {"?","..--.."}, {"!","-.-.--"}, {"/","-..-."},
                {"-","-....-"}, {"@",".--.-."}, {" ","/"}
        };
        for (String[] p : m) {
            TO_MORSE.put(p[0].charAt(0), p[1]);
            FROM_MORSE.put(p[1], p[0].charAt(0));
        }
    }

    /** 套娃加密栈里的单层记录（保存当时的算法、密钥、方向与前一层文本，支持精准撤销与一键逆向全解）。 */
    private static final class ChainStep {
        final String label;
        final String alg;
        final String key;
        final boolean wasEncrypt;
        final boolean reversible;
        final String inputBefore;
        final String outputAfter;

        ChainStep(String label, String alg, String key, boolean wasEncrypt,
                  boolean reversible, String inputBefore, String outputAfter) {
            this.label = label;
            this.alg = alg;
            this.key = key;
            this.wasEncrypt = wasEncrypt;
            this.reversible = reversible;
            this.inputBefore = inputBefore;
            this.outputAfter = outputAfter;
        }
    }

    private SkinPack sp;
    private boolean encryptMode = true;
    private boolean autoChainMode = false;
    /** 用户点击了结果卡片，准备就着当前结果直接叠加下一层加密。 */
    private boolean chainArmedFromCard = false;

    private EditText inputEt;
    private EditText keyEt;
    private Button encModeBtn;
    private Button decModeBtn;
    private Button autoChainBtn;

    private LinearLayout outCard;
    private TextView outputTitleTv;
    private TextView chainHintTv;
    private LinearLayout chainPillRow;
    private TextView outputTv;
    private LinearLayout chainActionRow;

    private final List<ChainStep> chainSteps = new ArrayList<>();
    private String lastOutput = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);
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
        title.setText("密码加密室");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 1);
        title.setPadding(dp(10), 0, dp(8), 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView badge = UiComponents.techBadge(this, sp, "CHAIN // 24-ALG",
                sp.accentPink, sp.softTint(sp.accentPink), sp.accentPink);
        bar.addView(badge);
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12), dp(10), dp(12), dp(26));

        // 1) 输入与密钥区
        LinearLayout inCard = new LinearLayout(this);
        inCard.setOrientation(LinearLayout.VERTICAL);
        inCard.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.accentAlt, sp.accentAlt));
        inCard.setPadding(dp(12), dp(10), dp(12), dp(12));

        inputEt = new EditText(this);
        inputEt.setHint("输入待加密 / 待解密的文本或密文…");
        inputEt.setText("MemoWhale Cyber 2026");
        inputEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        inputEt.setMinLines(2);
        inputEt.setMaxLines(4);
        UiComponents.styleEditText(inputEt, this, sp, sp.accentAlt);
        inCard.addView(inputEt, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout keyRow = new LinearLayout(this);
        keyRow.setOrientation(LinearLayout.HORIZONTAL);
        keyRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams krlp = new LinearLayout.LayoutParams(-1, -2);
        krlp.setMargins(0, dp(8), 0, dp(8));

        TextView kl = new TextView(this);
        kl.setText("密钥/参数：");
        kl.setTextSize(Math.max(11f, sp.metaSize));
        UiTheme.applyTypeface(kl, sp, true);
        kl.setTextColor(sp.warn);
        keyRow.addView(kl);

        keyEt = new EditText(this);
        keyEt.setText("whale2026");
        keyEt.setHint("密钥（凯撒/栅栏填数字如 3）");
        keyEt.setSingleLine(true);
        UiComponents.styleEditText(keyEt, this, sp, sp.warn);
        keyRow.addView(keyEt, new LinearLayout.LayoutParams(0, -2, 1f));
        inCard.addView(keyRow, krlp);

        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);

        encModeBtn = new Button(this);
        encModeBtn.setText("加密 / 编码");
        encModeBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        encModeBtn.setOnClickListener(v -> { encryptMode = true; syncModeBtns(); });
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        elp.setMargins(0, 0, dp(6), 0);
        modeRow.addView(encModeBtn, elp);

        decModeBtn = new Button(this);
        decModeBtn.setText("解密 / 解码");
        decModeBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        decModeBtn.setOnClickListener(v -> { encryptMode = false; syncModeBtns(); });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        dlp.setMargins(0, 0, dp(6), 0);
        modeRow.addView(decModeBtn, dlp);

        autoChainBtn = new Button(this);
        autoChainBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        autoChainBtn.setOnClickListener(v -> {
            autoChainMode = !autoChainMode;
            if (autoChainMode && !lastOutput.isEmpty()) {
                chainArmedFromCard = true;
            }
            syncModeBtns();
            updateOutputCardChrome();
            Toast.makeText(this,
                    autoChainMode ? "已开启连环套娃：每次点算法自动在上层密文继续叠加密！"
                            : "已关闭自动连环（仍可点击结果卡片手动套娃）",
                    Toast.LENGTH_SHORT).show();
        });
        modeRow.addView(autoChainBtn, new LinearLayout.LayoutParams(0, dp(36), 1.05f));
        inCard.addView(modeRow);
        body.addView(inCard, new LinearLayout.LayoutParams(-1, -2));

        // 2) 可点击「套娃续加」结果卡片（点卡片本体即锁定当前密文作为下一层输入！）
        outCard = new LinearLayout(this);
        outCard.setOrientation(LinearLayout.VERTICAL);
        outCard.setClickable(true);
        outCard.setFocusable(true);
        outCard.setContentDescription("加密结果卡片");
        outCard.setPadding(dp(12), dp(10), dp(12), dp(12));
        outCard.setOnClickListener(v -> armChainFromOutputCard());
        LinearLayout.LayoutParams oclp = new LinearLayout.LayoutParams(-1, -2);
        oclp.setMargins(0, dp(10), 0, dp(10));

        LinearLayout outTop = new LinearLayout(this);
        outTop.setOrientation(LinearLayout.HORIZONTAL);
        outTop.setGravity(Gravity.CENTER_VERTICAL);

        outputTitleTv = new TextView(this);
        outputTitleTv.setText("输出结果（点下方任意算法即刻计算）");
        outputTitleTv.setTextSize(Math.max(11f, sp.metaSize));
        UiTheme.applyTypeface(outputTitleTv, sp, true);
        outputTitleTv.setTextColor(sp.ok);
        outTop.addView(outputTitleTv, new LinearLayout.LayoutParams(0, -2, 1f));

        Button copyOutBtn = new Button(this);
        copyOutBtn.setText("复制结果");
        copyOutBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        UiComponents.styleBarButton(copyOutBtn, this, sp, sp.ok, sp.ok);
        copyOutBtn.setOnClickListener(v -> {
            if (lastOutput.isEmpty()) {
                Toast.makeText(this, "还没有输出结果", Toast.LENGTH_SHORT).show();
                return;
            }
            copyToClipboard("CipherResult", lastOutput, "已复制密文结果");
        });
        outTop.addView(copyOutBtn, new LinearLayout.LayoutParams(-2, dp(30)));
        outCard.addView(outTop);

        // 套娃配方进度条（横向可滚：1.凯撒 → 2.Base64 → 3.AES-256-GCM ...）
        HorizontalScrollView pillScroll = new HorizontalScrollView(this);
        pillScroll.setHorizontalScrollBarEnabled(false);
        chainPillRow = new LinearLayout(this);
        chainPillRow.setOrientation(LinearLayout.HORIZONTAL);
        chainPillRow.setGravity(Gravity.CENTER_VERTICAL);
        pillScroll.addView(chainPillRow, new ViewGroup.LayoutParams(-2, -2));
        LinearLayout.LayoutParams pslp = new LinearLayout.LayoutParams(-1, -2);
        pslp.setMargins(0, dp(6), 0, 0);
        outCard.addView(pillScroll, pslp);

        outputTv = new TextView(this);
        outputTv.setText("— 等待选择加密方式 —");
        outputTv.setTextSize(sp.monoSize + 0.5f);
        UiTheme.applyTypeface(outputTv, sp, false);
        outputTv.setTextColor(sp.text);
        outputTv.setLineSpacing(dp(2), 1.2f);
        outputTv.setPadding(0, dp(8), 0, dp(6));
        outputTv.setOnClickListener(v -> armChainFromOutputCard());
        outCard.addView(outputTv);

        chainHintTv = new TextView(this);
        chainHintTv.setText("提示：加密完成后点击本卡片，即可就着密文继续叠加下一层加密！");
        chainHintTv.setTextSize(Math.max(10f, sp.metaSize - 1f));
        UiTheme.applyTypeface(chainHintTv, sp, true);
        chainHintTv.setTextColor(sp.textMuted);
        outCard.addView(chainHintTv);

        // 套娃控制行：继续叠一层 / 撤销一层 / 一键剥洋葱 / 清空栈
        chainActionRow = new LinearLayout(this);
        chainActionRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams carLp = new LinearLayout.LayoutParams(-1, -2);
        carLp.setMargins(0, dp(8), 0, 0);

        Button unwrapBtn = new Button(this);
        unwrapBtn.setText("一键剥洋葱");
        unwrapBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        UiComponents.styleAmberButton(unwrapBtn, this, sp);
        unwrapBtn.setPadding(dp(6), 0, dp(6), 0);
        unwrapBtn.setOnClickListener(v -> unwrapAllLayers());
        LinearLayout.LayoutParams uwLp = new LinearLayout.LayoutParams(0, dp(34), 1.25f);
        uwLp.setMargins(0, 0, dp(5), 0);
        chainActionRow.addView(unwrapBtn, uwLp);

        Button undoBtn = new Button(this);
        undoBtn.setText("撤销一层");
        undoBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        UiComponents.styleNeutralButton(undoBtn, this, sp);
        undoBtn.setPadding(dp(4), 0, dp(4), 0);
        undoBtn.setOnClickListener(v -> undoOneLayer());
        LinearLayout.LayoutParams unLp = new LinearLayout.LayoutParams(0, dp(34), 1f);
        unLp.setMargins(0, 0, dp(5), 0);
        chainActionRow.addView(undoBtn, unLp);

        Button copyRecipeBtn = new Button(this);
        copyRecipeBtn.setText("复制配方");
        copyRecipeBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        UiComponents.styleCyanButton(copyRecipeBtn, this, sp);
        copyRecipeBtn.setPadding(dp(4), 0, dp(4), 0);
        copyRecipeBtn.setOnClickListener(v -> copyRecipeAndCipher());
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(0, dp(34), 1f);
        crLp.setMargins(0, 0, dp(5), 0);
        chainActionRow.addView(copyRecipeBtn, crLp);

        Button clearChainBtn = new Button(this);
        clearChainBtn.setText("清空链");
        clearChainBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        UiComponents.styleDangerButton(clearChainBtn, this, sp);
        clearChainBtn.setPadding(dp(4), 0, dp(4), 0);
        clearChainBtn.setOnClickListener(v -> resetChain());
        chainActionRow.addView(clearChainBtn, new LinearLayout.LayoutParams(0, dp(34), 0.85f));

        chainActionRow.setVisibility(View.GONE);
        outCard.addView(chainActionRow, carLp);
        body.addView(outCard, oclp);

        // 3) 4 大类共 24 种主流 + 硬核密码学方法按钮网格
        addAlgorithmSection(body, "现代对称加密（可逆 · 需密钥）", sp.accentAlt, new String[][]{
                {"AES-256-GCM", "aes_gcm"}, {"AES-128-CBC", "aes_cbc"},
                {"RC4 流加密", "rc4"}, {"XOR 异或", "xor"}
        });

        addAlgorithmSection(body, "单向哈希摘要（不可逆指纹）", sp.accentPink, new String[][]{
                {"MD5", "md5"}, {"SHA-1", "sha1"}, {"SHA-256", "sha256"},
                {"SHA-512", "sha512"}, {"HMAC-SHA256", "hmac256"}
        });

        addAlgorithmSection(body, "经典密码与硬核隐写（可逆）", sp.warn, new String[][]{
                {"凯撒 Caesar", "caesar"}, {"ROT13", "rot13"}, {"维吉尼亚", "vigenere"},
                {"栅栏密码", "railfence"}, {"埃特巴什", "atbash"}, {"摩斯电码", "morse"},
                {"盲文点阵", "braille"}, {"零宽隐形密文", "zerowidth"}, {"镜像倒序", "reverse"}
        });

        addAlgorithmSection(body, "通用编码与表示（可逆）", sp.accent, new String[][]{
                {"Base64", "base64"}, {"Base32", "base32"}, {"Hex 十六进制", "hex"},
                {"Binary 二进制", "binary"}, {"URL 编码", "url"}, {"Unicode \\u", "unicode"}
        });

        sv.addView(body, new ViewGroup.LayoutParams(-1, -2));
        col.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        syncModeBtns();
        updateOutputCardChrome();
        PixelTransition.playIfNeeded(this);
    }

    /** 点击输出卡片：将当前加密结果锁定为下一层输入，点下方任意算法即在原密文上继续叠套娃！ */
    private void armChainFromOutputCard() {
        if (lastOutput.isEmpty()) {
            Toast.makeText(this, "先点下方任意加密方式生成第一层结果吧", Toast.LENGTH_SHORT).show();
            return;
        }
        chainArmedFromCard = true;
        inputEt.setText(lastOutput);
        inputEt.setSelection(lastOutput.length());
        updateOutputCardChrome();
        Toast.makeText(this,
                "已锁定第 " + chainSteps.size() + " 层密文！现在点下方任意算法继续套娃加密",
                Toast.LENGTH_SHORT).show();
    }

    private void undoOneLayer() {
        if (chainSteps.isEmpty()) return;
        ChainStep removed = chainSteps.remove(chainSteps.size() - 1);
        lastOutput = removed.inputBefore;
        inputEt.setText(lastOutput);
        outputTv.setText(lastOutput.isEmpty() ? "— 已回到起点 —" : lastOutput);
        outputTitleTv.setText(chainSteps.isEmpty()
                ? "已回到原始明文"
                : ("已撤销「" + removed.label + "」· 剩余 " + chainSteps.size() + " 层"));
        chainArmedFromCard = !chainSteps.isEmpty();
        updateOutputCardChrome();
    }

    /** 按严格逆序（第 N 层 → 第 1 层）逐层用当时的算法和密钥反向解套，还原最初明文！ */
    private void unwrapAllLayers() {
        if (chainSteps.isEmpty()) return;
        String cur = lastOutput;
        int unwrapped = 0;
        for (int i = chainSteps.size() - 1; i >= 0; i--) {
            ChainStep step = chainSteps.get(i);
            if (!step.reversible) {
                Toast.makeText(this,
                        "第 " + (i + 1) + " 层「" + step.label + "」是单向不可逆哈希，已止步！",
                        Toast.LENGTH_LONG).show();
                break;
            }
            try {
                cur = compute(step.alg, cur, step.key, !step.wasEncrypt);
                unwrapped++;
            } catch (Throwable t) {
                Toast.makeText(this,
                        "第 " + (i + 1) + " 层「" + step.label + "」解套失败：" + t.getMessage(),
                        Toast.LENGTH_LONG).show();
                break;
            }
        }
        if (unwrapped > 0) {
            String finalPlain = cur;
            lastOutput = finalPlain;
            inputEt.setText(finalPlain);
            outputTv.setText(finalPlain);
            outputTitleTv.setText("逆向剥洋葱完成！已连续解开 " + unwrapped + " 层");
            chainSteps.clear();
            chainArmedFromCard = false;
            updateOutputCardChrome();
            Toast.makeText(this, "已反向剥开 " + unwrapped + " 层套娃，还原明文！", Toast.LENGTH_SHORT).show();
        }
    }

    private void copyRecipeAndCipher() {
        if (chainSteps.isEmpty() || lastOutput.isEmpty()) return;
        StringBuilder sb = new StringBuilder("【备忘鲸 · ");
        sb.append(chainSteps.size()).append(" 层套娃配方】\n");
        for (int i = 0; i < chainSteps.size(); i++) {
            ChainStep st = chainSteps.get(i);
            if (i > 0) sb.append(" → ");
            sb.append(i + 1).append(".").append(st.label);
        }
        sb.append("\n\n【最终密文】\n").append(lastOutput);
        copyToClipboard("CipherChain", sb.toString(), "已复制整条套娃配方 + 最终密文");
    }

    private void resetChain() {
        chainSteps.clear();
        chainArmedFromCard = false;
        lastOutput = "";
        outputTitleTv.setText("输出结果（点下方任意算法即刻计算）");
        outputTv.setText("— 套娃链已清空 —");
        updateOutputCardChrome();
    }

    private void syncModeBtns() {
        if (encryptMode) {
            UiComponents.styleCyanButton(encModeBtn, this, sp);
            UiComponents.styleNeutralButton(decModeBtn, this, sp);
        } else {
            UiComponents.styleNeutralButton(encModeBtn, this, sp);
            UiComponents.styleAmberButton(decModeBtn, this, sp);
        }
        autoChainBtn.setText(autoChainMode ? "连环套娃 ON" : "连环套娃 OFF");
        if (autoChainMode) {
            UiComponents.stylePrimaryButton(autoChainBtn, this, sp);
        } else {
            UiComponents.styleNeutralButton(autoChainBtn, this, sp);
        }
    }

    private void updateOutputCardChrome() {
        boolean armed = (chainArmedFromCard || autoChainMode) && !lastOutput.isEmpty();
        int border = armed ? sp.accentPink : sp.ok;
        outCard.setBackground(PixelArt.pixelCard(this, sp,
                armed ? SkinPack.blend(sp.surface, sp.accentPink, 0.12f) : sp.surface,
                border, border));

        chainPillRow.removeAllViews();
        if (!chainSteps.isEmpty()) {
            int[] cols = { sp.accentAlt, sp.accentPink, sp.warn, sp.ok, sp.accent };
            for (int i = 0; i < chainSteps.size(); i++) {
                ChainStep st = chainSteps.get(i);
                int c = cols[i % cols.length];
                TextView pill = UiComponents.techBadge(this, sp,
                        (i + 1) + "." + st.label, c, sp.softTint(c), c);
                chainPillRow.addView(pill);
                if (i + 1 < chainSteps.size()) {
                    TextView arr = new TextView(this);
                    arr.setText(" → ");
                    arr.setTextSize(10f);
                    UiTheme.applyTypeface(arr, sp, true);
                    arr.setTextColor(sp.textMuted);
                    chainPillRow.addView(arr);
                }
            }
            chainActionRow.setVisibility(View.VISIBLE);
        } else {
            chainActionRow.setVisibility(View.GONE);
        }

        if (lastOutput.isEmpty()) {
            chainHintTv.setText("提示：加密完成后点击本卡片，即可就着密文继续叠加下一层加密！");
            chainHintTv.setTextColor(sp.textMuted);
        } else if (armed) {
            chainHintTv.setText("▶ 套娃已就绪（当前 " + chainSteps.size()
                    + " 层）：直接点下方任意算法，立即叠加上第 " + (chainSteps.size() + 1) + " 层！");
            chainHintTv.setTextColor(sp.accentPink);
        } else {
            chainHintTv.setText("▶ 点击本卡片可锁定当前密文，继续叠加第 " + (chainSteps.size() + 1) + " 层加密");
            chainHintTv.setTextColor(sp.accentAlt);
        }
    }

    private void addAlgorithmSection(LinearLayout parent, String title, int accent, String[][] algs) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.borderStrong(), accent));
        card.setPadding(dp(10), dp(10), dp(10), dp(8));

        card.addView(UiComponents.sectionHeader(this, sp, title, "", accent));

        int cols = 2;
        for (int i = 0; i < algs.length; i += cols) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.setMargins(0, dp(8), 0, 0);

            for (int c = 0; c < cols; c++) {
                int idx = i + c;
                if (idx < algs.length) {
                    final String label = algs[idx][0];
                    final String key = algs[idx][1];
                    Button b = new Button(this);
                    b.setText(label);
                    b.setTextSize(Math.max(11f, sp.metaSize + 0.5f));
                    UiComponents.styleBarButton(b, this, sp, accent, sp.text);
                    b.setOnClickListener(v -> runAlgorithm(label, key));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(38), 1f);
                    if (c > 0) lp.setMargins(dp(8), 0, 0, 0);
                    row.addView(b, lp);
                } else {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1f);
                    lp.setMargins(dp(8), 0, 0, 0);
                    row.addView(new View(this), lp);
                }
            }
            card.addView(row, rlp);
        }

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.setMargins(0, 0, 0, dp(10));
        parent.addView(card, clp);
    }

    private void runAlgorithm(String label, String alg) {
        boolean continueChain = (chainArmedFromCard || autoChainMode) && !lastOutput.isEmpty();
        String source = continueChain ? lastOutput : inputEt.getText().toString();
        String key = keyEt.getText().toString();
        if (source.isEmpty()) {
            Toast.makeText(this, "请先输入字符", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            boolean isHash = isOneWayHash(alg);
            if (isHash && !encryptMode) {
                Toast.makeText(this, label + " 是单向哈希指纹，自动计算摘要", Toast.LENGTH_SHORT).show();
            }
            String res = compute(alg, source, key, encryptMode);

            if (!continueChain) {
                chainSteps.clear();
            }
            if (chainSteps.size() >= 32) {
                chainSteps.remove(0);
            }
            chainSteps.add(new ChainStep(label, alg, key, encryptMode, !isHash, source, res));
            lastOutput = res;
            chainArmedFromCard = autoChainMode;
            if (continueChain) {
                inputEt.setText(source);
            }

            String op = isHash ? "摘要" : (encryptMode ? "加密" : "解密");
            outputTitleTv.setText("第 " + chainSteps.size() + " 层 · " + label + " " + op
                    + "（" + res.length() + " 字符）");
            outputTv.setText(res);
            updateOutputCardChrome();
        } catch (Throwable t) {
            outputTitleTv.setText(label + " · 处理失败");
            outputTv.setText("出错：" + (t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName())
                    + "\n（解密时请确认密文格式与密钥正确）");
        }
    }

    private static boolean isOneWayHash(String alg) {
        return "md5".equals(alg) || "sha1".equals(alg)
                || "sha256".equals(alg) || "sha512".equals(alg) || "hmac256".equals(alg);
    }

    private static String compute(String alg, String text, String key, boolean enc) throws Exception {
        switch (alg) {
            case "aes_gcm": return enc ? aesGcmEncrypt(text, key) : aesGcmDecrypt(text, key);
            case "aes_cbc": return enc ? aesCbcEncrypt(text, key) : aesCbcDecrypt(text, key);
            case "rc4": return rc4Run(text, key, enc);
            case "xor": return xorRun(text, key, enc);
            case "md5": return hashHex("MD5", text);
            case "sha1": return hashHex("SHA-1", text);
            case "sha256": return hashHex("SHA-256", text);
            case "sha512": return hashHex("SHA-512", text);
            case "hmac256": return hmacSha256(text, key);
            case "caesar": return caesar(text, parseShift(key, 3), enc);
            case "rot13": return caesar(text, 13, true);
            case "vigenere": return vigenere(text, key, enc);
            case "railfence": return railFence(text, Math.max(2, Math.min(12, parseShift(key, 3))), enc);
            case "atbash": return atbash(text);
            case "morse": return enc ? toMorse(text) : fromMorse(text);
            case "braille": return enc ? toBraille(text) : fromBraille(text);
            case "zerowidth": return enc ? toZeroWidth(text) : fromZeroWidth(text);
            case "reverse": return new StringBuilder(text).reverse().toString();
            case "base64": return enc
                    ? Base64.encodeToString(text.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP)
                    : new String(Base64.decode(text.trim(), Base64.DEFAULT), StandardCharsets.UTF_8);
            case "base32": return enc ? base32Encode(text.getBytes(StandardCharsets.UTF_8))
                    : new String(base32Decode(text.trim()), StandardCharsets.UTF_8);
            case "hex": return enc ? bytesToHex(text.getBytes(StandardCharsets.UTF_8))
                    : new String(hexToBytes(text.trim()), StandardCharsets.UTF_8);
            case "binary": return enc ? toBinary(text) : fromBinary(text);
            case "url": return enc ? URLEncoder.encode(text, "UTF-8")
                    : URLDecoder.decode(text, "UTF-8");
            case "unicode": return enc ? toUnicodeEscape(text) : fromUnicodeEscape(text);
            default: return text;
        }
    }

    private void copyToClipboard(String label, String text, String toast) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
            Toast.makeText(this, toast, Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------- 现代加密与哈希实现 ----------------

    private static SecretKeySpec deriveAesKey(String password, byte[] salt, int bits) throws Exception {
        String pwd = (password == null || password.isEmpty()) ? "memowhale" : password;
        PBEKeySpec spec = new PBEKeySpec(pwd.toCharArray(), salt, 16384, bits);
        try {
            byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return new SecretKeySpec(k, "AES");
        } finally {
            spec.clearPassword();
        }
    }

    private static String aesGcmEncrypt(String plain, String pwd) throws Exception {
        SecureRandom rng = new SecureRandom();
        byte[] salt = new byte[12], iv = new byte[12];
        rng.nextBytes(salt);
        rng.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, deriveAesKey(pwd, salt, 256), new GCMParameterSpec(128, iv));
        byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        byte[] pack = new byte[salt.length + iv.length + ct.length];
        System.arraycopy(salt, 0, pack, 0, salt.length);
        System.arraycopy(iv, 0, pack, salt.length, iv.length);
        System.arraycopy(ct, 0, pack, salt.length + iv.length, ct.length);
        return Base64.encodeToString(pack, Base64.NO_WRAP);
    }

    private static String aesGcmDecrypt(String b64, String pwd) throws Exception {
        byte[] pack = Base64.decode(b64.trim(), Base64.DEFAULT);
        if (pack.length < 28) throw new IllegalArgumentException("密文过短");
        byte[] salt = new byte[12], iv = new byte[12], ct = new byte[pack.length - 24];
        System.arraycopy(pack, 0, salt, 0, 12);
        System.arraycopy(pack, 12, iv, 0, 12);
        System.arraycopy(pack, 24, ct, 0, ct.length);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, deriveAesKey(pwd, salt, 256), new GCMParameterSpec(128, iv));
        return new String(c.doFinal(ct), StandardCharsets.UTF_8);
    }

    private static String aesCbcEncrypt(String plain, String pwd) throws Exception {
        SecureRandom rng = new SecureRandom();
        byte[] salt = new byte[12], iv = new byte[16];
        rng.nextBytes(salt);
        rng.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(Cipher.ENCRYPT_MODE, deriveAesKey(pwd, salt, 128), new IvParameterSpec(iv));
        byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        byte[] pack = new byte[salt.length + iv.length + ct.length];
        System.arraycopy(salt, 0, pack, 0, salt.length);
        System.arraycopy(iv, 0, pack, salt.length, iv.length);
        System.arraycopy(ct, 0, pack, salt.length + iv.length, ct.length);
        return Base64.encodeToString(pack, Base64.NO_WRAP);
    }

    private static String aesCbcDecrypt(String b64, String pwd) throws Exception {
        byte[] pack = Base64.decode(b64.trim(), Base64.DEFAULT);
        if (pack.length < 32) throw new IllegalArgumentException("密文过短");
        byte[] salt = new byte[12], iv = new byte[16], ct = new byte[pack.length - 28];
        System.arraycopy(pack, 0, salt, 0, 12);
        System.arraycopy(pack, 12, iv, 0, 16);
        System.arraycopy(pack, 28, ct, 0, ct.length);
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(Cipher.DECRYPT_MODE, deriveAesKey(pwd, salt, 128), new IvParameterSpec(iv));
        return new String(c.doFinal(ct), StandardCharsets.UTF_8);
    }

    private static String rc4Run(String input, String keyStr, boolean enc) {
        byte[] key = ((keyStr == null || keyStr.isEmpty()) ? "memowhale" : keyStr).getBytes(StandardCharsets.UTF_8);
        byte[] data = enc ? input.getBytes(StandardCharsets.UTF_8) : Base64.decode(input.trim(), Base64.DEFAULT);
        int[] s = new int[256];
        for (int i = 0; i < 256; i++) s[i] = i;
        int j = 0;
        for (int i = 0; i < 256; i++) {
            j = (j + s[i] + (key[i % key.length] & 0xFF)) & 0xFF;
            int t = s[i]; s[i] = s[j]; s[j] = t;
        }
        byte[] out = new byte[data.length];
        int i = 0; j = 0;
        for (int k = 0; k < data.length; k++) {
            i = (i + 1) & 0xFF;
            j = (j + s[i]) & 0xFF;
            int t = s[i]; s[i] = s[j]; s[j] = t;
            int rnd = s[(s[i] + s[j]) & 0xFF];
            out[k] = (byte) (data[k] ^ rnd);
        }
        return enc ? Base64.encodeToString(out, Base64.NO_WRAP) : new String(out, StandardCharsets.UTF_8);
    }

    private static String xorRun(String input, String keyStr, boolean enc) {
        byte[] key = ((keyStr == null || keyStr.isEmpty()) ? "memowhale" : keyStr).getBytes(StandardCharsets.UTF_8);
        byte[] data = enc ? input.getBytes(StandardCharsets.UTF_8) : hexToBytes(input.trim());
        byte[] out = new byte[data.length];
        for (int i = 0; i < data.length; i++) out[i] = (byte) (data[i] ^ key[i % key.length]);
        return enc ? bytesToHex(out) : new String(out, StandardCharsets.UTF_8);
    }

    private static String hashHex(String alg, String text) throws Exception {
        MessageDigest md = MessageDigest.getInstance(alg);
        return bytesToHex(md.digest(text.getBytes(StandardCharsets.UTF_8)));
    }

    private static String hmacSha256(String text, String keyStr) throws Exception {
        byte[] key = ((keyStr == null || keyStr.isEmpty()) ? "memowhale" : keyStr).getBytes(StandardCharsets.UTF_8);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return bytesToHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
    }

    // ---------------- 经典密码、盲文点阵、零宽隐写与编码 ----------------

    private static int parseShift(String s, int def) {
        if (s == null) return def;
        String d = s.replaceAll("[^0-9-]", "");
        if (d.isEmpty() || "-".equals(d)) return def;
        try { return Integer.parseInt(d); } catch (Exception e) { return def; }
    }

    private static String caesar(String text, int shift, boolean enc) {
        int s = enc ? shift : -shift;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 'A' && c <= 'Z') sb.append((char) ('A' + Math.floorMod(c - 'A' + s, 26)));
            else if (c >= 'a' && c <= 'z') sb.append((char) ('a' + Math.floorMod(c - 'a' + s, 26)));
            else if (c >= '0' && c <= '9') sb.append((char) ('0' + Math.floorMod(c - '0' + s, 10)));
            else sb.append(c);
        }
        return sb.toString();
    }

    private static String vigenere(String text, String keyStr, boolean enc) {
        String letters = (keyStr == null ? "" : keyStr).replaceAll("[^A-Za-z]", "").toUpperCase(Locale.US);
        if (letters.isEmpty()) letters = "WHALE";
        StringBuilder sb = new StringBuilder();
        int ki = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            int k = letters.charAt(ki % letters.length()) - 'A';
            if (!enc) k = -k;
            if (c >= 'A' && c <= 'Z') {
                sb.append((char) ('A' + Math.floorMod(c - 'A' + k, 26)));
                ki++;
            } else if (c >= 'a' && c <= 'z') {
                sb.append((char) ('a' + Math.floorMod(c - 'a' + k, 26)));
                ki++;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String railFence(String text, int rails, boolean enc) {
        int n = text.length();
        if (rails <= 1 || n <= rails) return text;
        if (enc) {
            StringBuilder[] rows = new StringBuilder[rails];
            for (int r = 0; r < rails; r++) rows[r] = new StringBuilder();
            int r = 0, dir = 1;
            for (int i = 0; i < n; i++) {
                rows[r].append(text.charAt(i));
                if (r == 0) dir = 1;
                else if (r == rails - 1) dir = -1;
                r += dir;
            }
            StringBuilder out = new StringBuilder();
            for (StringBuilder row : rows) out.append(row);
            return out.toString();
        } else {
            int[] railOf = new int[n];
            int[] counts = new int[rails];
            int r = 0, dir = 1;
            for (int i = 0; i < n; i++) {
                railOf[i] = r;
                counts[r]++;
                if (r == 0) dir = 1;
                else if (r == rails - 1) dir = -1;
                r += dir;
            }
            int[] pos = new int[rails];
            int off = 0;
            for (int k = 0; k < rails; k++) { pos[k] = off; off += counts[k]; }
            char[] out = new char[n];
            for (int i = 0; i < n; i++) {
                int rr = railOf[i];
                out[i] = text.charAt(pos[rr]++);
            }
            return new String(out);
        }
    }

    private static String atbash(String text) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 'A' && c <= 'Z') sb.append((char) ('Z' - (c - 'A')));
            else if (c >= 'a' && c <= 'z') sb.append((char) ('z' - (c - 'a')));
            else if (c >= '0' && c <= '9') sb.append((char) ('9' - (c - '0')));
            else sb.append(c);
        }
        return sb.toString();
    }

    private static String toMorse(String text) {
        String up = text.toUpperCase(Locale.US);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < up.length(); i++) {
            char c = up.charAt(i);
            String m = TO_MORSE.get(c);
            if (i > 0) sb.append(' ');
            if (m != null) sb.append(m);
            else sb.append(String.format(Locale.US, "[U+%04X]", (int) c));
        }
        return sb.toString();
    }

    private static String fromMorse(String morse) {
        String[] parts = morse.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.startsWith("[U+") && p.endsWith("]")) {
                sb.append((char) Integer.parseInt(p.substring(3, p.length() - 1), 16));
            } else {
                Character c = FROM_MORSE.get(p);
                sb.append(c != null ? c : '?');
            }
        }
        return sb.toString();
    }

    /** 盲文点阵密码：UTF-8 单字节 1-to-1 映射到 Unicode Braille 256 个点阵符（\u2800–\u28FF），完全无损可逆。 */
    private static String toBraille(String text) {
        byte[] bs = text.getBytes(StandardCharsets.UTF_8);
        StringBuilder sb = new StringBuilder(bs.length);
        for (byte b : bs) sb.append((char) (0x2800 + (b & 0xFF)));
        return sb.toString();
    }

    private static String fromBraille(String br) {
        String clean = br.trim();
        byte[] out = new byte[clean.length()];
        for (int i = 0; i < clean.length(); i++) {
            int code = clean.charAt(i) - 0x2800;
            if (code < 0 || code > 255) throw new IllegalArgumentException("包含非盲文点阵字符");
            out[i] = (byte) code;
        }
        return new String(out, StandardCharsets.UTF_8);
    }

    /** 零宽隐形密文：把 UTF-8 比特藏进不可见零宽字符，肉眼只看到一对「」括号。 */
    private static String toZeroWidth(String text) {
        byte[] bs = text.getBytes(StandardCharsets.UTF_8);
        StringBuilder sb = new StringBuilder("「");
        for (byte b : bs) {
            int v = b & 0xFF;
            for (int bit = 7; bit >= 0; bit--) {
                sb.append(((v >> bit) & 1) == 1 ? '\u200C' : '\u200B');
            }
        }
        sb.append("」");
        return sb.toString();
    }

    private static String fromZeroWidth(String s) {
        StringBuilder bits = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\u200B') bits.append('0');
            else if (c == '\u200C') bits.append('1');
        }
        if (bits.length() == 0 || bits.length() % 8 != 0) {
            throw new IllegalArgumentException("未检测到完整零宽隐形密文");
        }
        byte[] out = new byte[bits.length() / 8];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(bits.substring(i * 8, i * 8 + 8), 2);
        }
        return new String(out, StandardCharsets.UTF_8);
    }

    private static String base32Encode(byte[] data) {
        StringBuilder sb = new StringBuilder();
        int buf = 0, bits = 0;
        for (byte b : data) {
            buf = (buf << 8) | (b & 0xFF);
            bits += 8;
            while (bits >= 5) {
                bits -= 5;
                sb.append(BASE32_ALPHA.charAt((buf >> bits) & 31));
            }
        }
        if (bits > 0) sb.append(BASE32_ALPHA.charAt((buf << (5 - bits)) & 31));
        while (sb.length() % 8 != 0) sb.append('=');
        return sb.toString();
    }

    private static byte[] base32Decode(String s) {
        String clean = s.toUpperCase(Locale.US).replaceAll("[=\\s]", "");
        byte[] out = new byte[clean.length() * 5 / 8];
        int buf = 0, bits = 0, oi = 0;
        for (int i = 0; i < clean.length(); i++) {
            int val = BASE32_ALPHA.indexOf(clean.charAt(i));
            if (val < 0) throw new IllegalArgumentException("非法 Base32 字符");
            buf = (buf << 5) | val;
            bits += 5;
            if (bits >= 8) {
                bits -= 8;
                out[oi++] = (byte) ((buf >> bits) & 0xFF);
            }
        }
        return out;
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format(Locale.US, "%02x", b & 0xFF));
        return sb.toString();
    }

    private static byte[] hexToBytes(String hex) {
        String clean = hex.replaceAll("\\s+", "");
        if (clean.length() % 2 != 0) throw new IllegalArgumentException("Hex 长度必须为偶数");
        byte[] out = new byte[clean.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(clean.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static String toBinary(String text) {
        byte[] bs = text.getBytes(StandardCharsets.UTF_8);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < bs.length; i++) {
            if (i > 0) sb.append(' ');
            int v = bs[i] & 0xFF;
            for (int b = 7; b >= 0; b--) sb.append(((v >> b) & 1) == 1 ? '1' : '0');
        }
        return sb.toString();
    }

    private static String fromBinary(String bin) {
        String[] toks = bin.trim().split("\\s+");
        byte[] out = new byte[toks.length];
        for (int i = 0; i < toks.length; i++) out[i] = (byte) Integer.parseInt(toks[i], 2);
        return new String(out, StandardCharsets.UTF_8);
    }

    private static String toUnicodeEscape(String text) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            sb.append(String.format(Locale.US, "\\u%04x", (int) text.charAt(i)));
        }
        return sb.toString();
    }

    private static String fromUnicodeEscape(String s) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            if (i + 5 < s.length() && s.charAt(i) == '\\' && (s.charAt(i + 1) == 'u' || s.charAt(i + 1) == 'U')) {
                sb.append((char) Integer.parseInt(s.substring(i + 2, i + 6), 16));
                i += 6;
            } else {
                sb.append(s.charAt(i++));
            }
        }
        return sb.toString();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
}
