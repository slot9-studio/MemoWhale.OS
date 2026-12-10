package com.ryuulee.memowhale;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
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

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * P5 独立工具 · 火星语翻译器（MARS.TXT）。
 *
 * <p>输入任意中文/英文/数字文本，实时生成 9 种经典与赛博风格火星文 / 花体字版本，
 * 每张卡片均配有一键复制按钮，直接拿去发朋友圈、改网名或整活。
 */
public class MartianTextActivity extends Activity {

    private static final Map<Character, String> CLASSIC_MARS = new HashMap<>();
    private static final Map<Character, String> SPLIT_GLYPH = new HashMap<>();
    private static final Map<Character, Character> UPSIDE_DOWN = new HashMap<>();

    static {
        // 1) 经典非主流火星文核心词表（部首/异体/谐音经典替换）
        String[][] cm = {
                {"我","莪"}, {"你","伱"}, {"他","怹"}, {"她","咜"}, {"的","旳"}, {"了","叻"},
                {"是","諟"}, {"不","吥"}, {"在","茬"}, {"有","囿"}, {"人","亽"}, {"这","這"},
                {"中","ф"}, {"大","夶"}, {"为","潙"}, {"上","丄"}, {"个","個"}, {"国","國"},
                {"以","姒"}, {"要","崾"}, {"和","禾"}, {"地","哋"}, {"到","菿"}, {"说","詤"},
                {"们","們"}, {"来","來"}, {"时","塒"}, {"生","泩"}, {"会","會"}, {"可","岢"},
                {"下","丅"}, {"对","對"}, {"也","乜"}, {"就","僦"}, {"能","螚"}, {"好","恏"},
                {"爱","薆"}, {"心","惢"}, {"小","尛"}, {"水","氺"}, {"天","兲"}, {"想","楿"},
                {"梦","莣"}, {"笑","笶"}, {"哭","耂"}, {"看","矻"}, {"听","厛"}, {"走","赱"},
                {"风","颩"}, {"雨","旟"}, {"花","埖"}, {"月","玥"}, {"星","煋"}, {"夜","亱"},
                {"光","咣"}, {"影","萯"}, {"海","泇"}, {"云","雲"}, {"雪","膤"}, {"火","焱"},
                {"山","屾"}, {"木","朩"}, {"林","梉"}, {"森","尛林"}, {"猫","緢"}, {"鲸","鯨"},
                {"鱼","漁"}, {"鸟","蔦"}, {"龙","龍"}, {"王","玊"}, {"宝","寳"}, {"贝","貝"},
                {"书","書"}, {"字","茡"}, {"画","畫"}, {"歌","謌"}, {"舞","儛"}, {"酒","逎"},
                {"茶","苶"}, {"饭","飯"}, {"吃","喫"}, {"喝","喢"}, {"睡","腄"}, {"玩","翫"},
                {"乐","樂"}, {"快","姇"}, {"慢","謾"}, {"高","傐"}, {"低","袛"}, {"长","長"},
                {"短","繥"}, {"新","噺"}, {"旧","舊"}, {"多","哆"}, {"少","尐"}, {"早","旪"},
                {"晚","睌"}, {"今","凣"}, {"明","朙"}, {"昨","胙"}, {"年","秊"}, {"日","ㄖ"},
                {"一","弌"}, {"二","弍"}, {"三","弎"}, {"四","亖"}, {"五","伍"}, {"六","陆"},
                {"七","柒"}, {"八","捌"}, {"九","玖"}, {"十","什"}, {"百","佰"}, {"千","仟"},
                {"万","萬"}, {"零","〇"}, {"很","狠"}, {"真","眞"}, {"太","冭"}, {"最","蕞"},
                {"都","嘟"}, {"还","還"}, {"又","叒"}, {"再","洅"}, {"只","呮"}, {"但","呾"},
                {"却","卻"}, {"因","铟"}, {"所","葰"}, {"如","洳"}, {"果","菓"}, {"没","莈"},
                {"无","無"}, {"空","悾"}, {"白","皛"}, {"黑","嫼"}, {"红","紅"}, {"蓝","藍"},
                {"紫","祡"}, {"绿","綠"}, {"黄","黃"}, {"粉","衯"}, {"金","鑫"}, {"银","銀"},
                {"美","羙"}, {"帅","帥"}, {"酷","酤"}, {"甜","憇"}, {"苦","芉"}, {"痛","痌"},
                {"伤","傷"}, {"忘","莣"}, {"记","記"}, {"念","唸"}, {"等","簦"}, {"谁","誰"},
                {"什","卙"}, {"么","庅"}, {"吗","嗎"}, {"呢","迡"}, {"啊","吖"}, {"吧","妑"},
                {"呀","孲"}, {"哦","喔"}, {"哈","咍"}, {"嘿","嫼"}, {"嗯","恩"}, {"哇","哇"},
                {"家","傢"}, {"朋","倗"}, {"友","伖"}, {"姐","媎"}, {"妹","妺"}, {"哥","謌"},
                {"弟","俤"}, {"宝","寳"}, {"神","神"}, {"鬼","鬽"}, {"仙","仚"}, {"魔","嫫"},
                {"情","綪"}, {"缘","緣"}, {"泪","涙"}, {"暖","煖"}, {"冷","唥"}, {"冰","氷"},
                {"电","電"}, {"机","機"}, {"网","網"}, {"游","遊"}, {"戏","戲"}, {"开","開"},
                {"关","關"}, {"门","門"}, {"窗","窓"}, {"路","蕗"}, {"桥","橋"}, {"城","峸"},
                {"世","丗"}, {"界","堺"}, {"间","間"}, {"生","泩"}, {"命","掵"}, {"运","運"},
                {"气","氣"}, {"力","仂"}, {"声","聲"}, {"音","喑"}, {"色","銫"}, {"香","楿"}
        };
        for (String[] pair : cm) CLASSIC_MARS.put(pair[0].charAt(0), pair[1]);

        // 2) 经典拆字火星体字典
        String[][] sg = {
                {"好","女子"}, {"明","日月"}, {"想","相心"}, {"您","你心"}, {"情","忄青"},
                {"海","氵每"}, {"看","手目"}, {"思","田心"}, {"忘","亡心"}, {"爱","爫友"},
                {"梦","林夕"}, {"星","日生"}, {"晴","日青"}, {"朋","月月"}, {"林","木木"},
                {"森","木木木"}, {"鲜","鱼羊"}, {"休","亻木"}, {"信","亻言"}, {"话","讠舌"},
                {"语","讠吾"}, {"猫","犭苗"}, {"鲸","鱼京"}, {"花","艹化"}, {"草","艹早"},
                {"泪","氵目"}, {"江","氵工"}, {"河","氵可"}, {"湖","氵胡"}, {"清","氵青"},
                {"活","氵舌"}, {"法","氵去"}, {"洋","氵羊"}, {"冰","冫水"}, {"冷","冫令"},
                {"笑","竹夭"}, {"笔","竹毛"}, {"算","竹目廾"}, {"等","竹寺"}, {"箱","竹相"},
                {"男","田力"}, {"界","田介"}, {"思","田心"}, {"累","田糸"}, {"细","纟田"},
                {"红","纟工"}, {"绿","纟录"}, {"纸","纟氏"}, {"给","纟合"}, {"约","纟勺"},
                {"你","亻尔"}, {"他","亻也"}, {"们","亻门"}, {"作","亻乍"}, {"做","亻故"},
                {"住","亻主"}, {"位","亻立"}, {"体","亻本"}, {"何","亻可"}, {"但","亻旦"},
                {"听","口斤"}, {"唱","口昌"}, {"喝","口曷"}, {"吃","口乞"}, {"吹","口欠"},
                {"呼","口乎"}, {"吸","口及"}, {"和","禾口"}, {"知","矢口"}, {"如","女口"},
                {"她","女也"}, {"姐","女且"}, {"妹","女未"}, {"妈","女马"}, {"妙","女少"},
                {"安","宀女"}, {"字","宀子"}, {"家","宀豕"}, {"宝","宀玉"}, {"定","宀疋"},
                {"空","穴工"}, {"问","门口"}, {"间","门日"}, {"闪","门人"}, {"闲","门木"},
                {"闹","门市"}, {"闻","门耳"}, {"看","手目"}, {"打","扌丁"}, {"拉","扌立"},
                {"找","扌戈"}, {"把","扌巴"}, {"抱","扌包"}, {"玩","王元"}, {"理","王里"},
                {"现","王见"}, {"球","王求"}, {"晚","日免"}, {"早","日十"}, {"时","日寸"},
                {"春","三日"}, {"秋","禾火"}, {"烧","火尧"}, {"灯","火丁"}, {"炎","火火"},
                {"热","执灬"}, {"点","占灬"}, {"照","昭灬"}, {"黑","里灬"}, {"心","忄"},
                {"快","忄夬"}, {"慢","忄曼"}, {"怕","忄白"}, {"怪","忄圣"}, {"忙","忄亡"},
                {"忘","亡心"}, {"念","今心"}, {"感","咸心"}, {"愿","原心"}, {"意","音心"},
                {"音","立日"}, {"暗","日音"}, {"甜","舌甘"}, {"香","禾日"}, {"动","云力"},
                {"加","力口"}, {"功","工力"}, {"助","且力"}, {"男","田力"}, {"众","人人人"},
                {"从","人人"}, {"品","口口口"}, {"晶","日日日"}, {"磊","石石石"}, {"鑫","金金金"}
        };
        for (String[] pair : sg) SPLIT_GLYPH.put(pair[0].charAt(0), pair[1]);

        String normal = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789?!.,";
        String flipped = "ɐqɔpǝɟƃɥᴉɾʞlɯuodbɹsʇnʌʍxʎz∀qƆpƎℲפHIſʞ˥WNOԀQɹS┴∩ΛMX⅄Z0ƖᄅƐㄣϛ9ㄥ86¿¡˙'";
        for (int i = 0; i < Math.min(normal.length(), flipped.length()); i++) {
            UPSIDE_DOWN.put(normal.charAt(i), flipped.charAt(i));
        }
    }

    private SkinPack sp;
    private EditText inputEt;
    private LinearLayout resultsBox;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);
        buildUi();
        renderVariants(inputEt.getText().toString());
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
        title.setText("火星语翻译器");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 1);
        title.setPadding(dp(10), 0, dp(8), 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView tag = UiComponents.techBadge(this, sp, "MARS // 9-STYLE",
                sp.accentPink, sp.softTint(sp.accentPink), sp.accentPink);
        bar.addView(tag);

        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        // 顶部输入区
        LinearLayout inputCard = new LinearLayout(this);
        inputCard.setOrientation(LinearLayout.VERTICAL);
        inputCard.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.accentAlt, sp.accentAlt));
        inputCard.setPadding(dp(12), dp(10), dp(12), dp(10));

        inputEt = new EditText(this);
        inputEt.setHint("输入任意中文或英文，下面立刻生成 9 版火星文与花体字…");
        inputEt.setText("你好指挥官，今天一起玩备忘鲸 MemoWhale!");
        inputEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        inputEt.setMinLines(2);
        inputEt.setMaxLines(4);
        UiComponents.styleEditText(inputEt, this, sp, sp.accentAlt);
        inputEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { renderVariants(s.toString()); }
        });
        inputCard.addView(inputEt, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arlp = new LinearLayout.LayoutParams(-1, -2);
        arlp.setMargins(0, dp(8), 0, 0);

        Button sampleBtn = new Button(this);
        sampleBtn.setText("换一句示例");
        sampleBtn.setTextSize(Math.max(11f, sp.metaSize));
        UiComponents.styleCyanButton(sampleBtn, this, sp);
        final String[] samples = {
                "你好指挥官，今天一起玩备忘鲸 MemoWhale!",
                "月光下的赛博猫猫，守护你的每一条灵感",
                "别问，问就是星际穿越来的火星信号 2026",
                "热爱可抵岁月漫长，冲鸭 Cyberpunk!"
        };
        final int[] sIdx = { 0 };
        sampleBtn.setOnClickListener(v -> {
            sIdx[0] = (sIdx[0] + 1) % samples.length;
            inputEt.setText(samples[sIdx[0]]);
            inputEt.setSelection(inputEt.getText().length());
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(34), 1f);
        slp.setMargins(0, 0, dp(8), 0);
        actRow.addView(sampleBtn, slp);

        Button clearBtn = new Button(this);
        clearBtn.setText("清空");
        clearBtn.setTextSize(Math.max(11f, sp.metaSize));
        UiComponents.styleNeutralButton(clearBtn, this, sp);
        clearBtn.setOnClickListener(v -> inputEt.setText(""));
        actRow.addView(clearBtn, new LinearLayout.LayoutParams(dp(80), dp(34)));

        inputCard.addView(actRow, arlp);
        LinearLayout.LayoutParams iclp = new LinearLayout.LayoutParams(-1, -2);
        iclp.setMargins(dp(12), dp(10), dp(12), dp(6));
        col.addView(inputCard, iclp);

        // 下方 9 种火星文结果滚动列表
        ScrollView sv = new ScrollView(this);
        resultsBox = new LinearLayout(this);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        resultsBox.setPadding(dp(12), dp(4), dp(12), dp(24));
        sv.addView(resultsBox, new ViewGroup.LayoutParams(-1, -2));
        col.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        PixelTransition.playIfNeeded(this);
    }

    private void renderVariants(String raw) {
        resultsBox.removeAllViews();
        String src = (raw == null) ? "" : raw.trim();
        if (src.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("在上面输入一段文字，立刻生成 9 种风格火星文与花体字");
            UiComponents.styleEmptyView(empty, this, sp);
            resultsBox.addView(empty);
            return;
        }

        Map<String, String> out = new LinkedHashMap<>();
        out.put("① 经典非主流火星文", toClassicMartian(src));
        out.put("② 汉字拆字火星体", toSplitGlyph(src));
        out.put("③ 华丽花框中二体", "꧁༺ " + toClassicMartian(src) + " ༻꧂");
        out.put("④ 赛博故障体 (Glitch)", toCyberGlitch(src));
        out.put("⑤ 暗黑哥特花体 (Fraktur)", toMathFancy(src, 0));
        out.put("⑥ 优雅手写花体 (Script)", toMathFancy(src, 1));
        out.put("⑦ 空心镂空双线体 (Double)", toMathFancy(src, 2));
        out.put("⑧ 方块星芒装饰体", toBoxedStars(src));
        out.put("⑨ 蒸汽波全角 / 镜像倒转体", toVaporMirror(src));

        int[] accents = { sp.accentPink, sp.accentAlt, sp.accent, sp.ok, sp.warn };
        int idx = 0;
        for (Map.Entry<String, String> e : out.entrySet()) {
            int ac = accents[idx % accents.length];
            resultsBox.addView(buildVariantCard(e.getKey(), e.getValue(), ac));
            idx++;
        }
    }

    private View buildVariantCard(String styleName, final String converted, int accent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.borderStrong(), accent));
        card.setPadding(dp(12), dp(10), dp(12), dp(10));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView label = new TextView(this);
        label.setText(styleName);
        label.setTextSize(Math.max(11f, sp.metaSize));
        UiTheme.applyTypeface(label, sp, true);
        label.setTextColor(accent);
        top.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));

        Button copyBtn = new Button(this);
        copyBtn.setText("复制");
        copyBtn.setTextSize(Math.max(10.5f, sp.metaSize));
        UiComponents.styleBarButton(copyBtn, this, sp, accent, accent);
        copyBtn.setOnClickListener(v -> copyText(styleName, converted));
        top.addView(copyBtn, new LinearLayout.LayoutParams(dp(58), dp(30)));
        card.addView(top);

        TextView body = new TextView(this);
        body.setText(converted);
        body.setTextSize(sp.bodySize + 0.5f);
        body.setTextColor(sp.text);
        body.setLineSpacing(dp(3), 1.25f);
        body.setTextIsSelectable(true);
        body.setPadding(0, dp(8), 0, dp(2));
        card.addView(body);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(10));
        card.setLayoutParams(lp);
        return card;
    }

    private void copyText(String label, String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
            Toast.makeText(this, "已复制：" + label, Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------- 9 种火星语 / 花体字转换引擎 ----------------

    private static String toClassicMartian(String s) {
        StringBuilder sb = new StringBuilder("╰→ ");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            String rep = CLASSIC_MARS.get(c);
            if (rep != null) {
                sb.append(rep);
            } else {
                sb.append(c);
            }
            if (c == '，' || c == ',') sb.append("丶");
        }
        sb.append(" 灬☆");
        return sb.toString();
    }

    private static String toSplitGlyph(String s) {
        StringBuilder sb = new StringBuilder("『");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            String rep = SPLIT_GLYPH.get(c);
            if (rep != null) sb.append(rep);
            else sb.append(c);
            if (i + 1 < s.length() && c != ' ') sb.append("·");
        }
        sb.append("』");
        return sb.toString();
    }

    private static String toCyberGlitch(String s) {
        char[] up = { '\u030d', '\u030e', '\u0304', '\u0305', '\u033f', '\u0311', '\u0306', '\u0310' };
        char[] down = { '\u0316', '\u0317', '\u0318', '\u0319', '\u031c', '\u031d', '\u0323', '\u0324' };
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            sb.append(c);
            if (!Character.isWhitespace(c)) {
                sb.append(up[(i * 3 + c) % up.length]);
                if (i % 2 == 0) sb.append(down[(i * 5 + c) % down.length]);
            }
        }
        return sb.toString();
    }

    /** mode: 0=Bold Fraktur (哥特), 1=Bold Script (手写), 2=Double-Struck (空心). 中文配复古符号点缀。 */
    private static String toMathFancy(String s, int mode) {
        StringBuilder sb = new StringBuilder();
        if (mode == 0) sb.append("† ");
        else if (mode == 1) sb.append("✧*｡ ");
        else sb.append("◈ ");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                int off = c - 'A';
                if (mode == 0) sb.append(Character.toChars(0x1D56C + off));
                else if (mode == 1) sb.append(Character.toChars(0x1D4D0 + off));
                else sb.append(doubleStruckUpper(c));
            } else if (c >= 'a' && c <= 'z') {
                int off = c - 'a';
                if (mode == 0) sb.append(Character.toChars(0x1D586 + off));
                else if (mode == 1) sb.append(Character.toChars(0x1D4EA + off));
                else sb.append(Character.toChars(0x1D552 + off));
            } else if (c >= '0' && c <= '9') {
                if (mode == 2) sb.append(Character.toChars(0x1D7D8 + (c - '0')));
                else sb.append(Character.toChars(0x1D7CE + (c - '0')));
            } else {
                String mars = (mode == 0) ? CLASSIC_MARS.get(c) : null;
                sb.append(mars != null ? mars : String.valueOf(c));
                if (mode == 1 && c >= 0x4E00 && c <= 0x9FFF && i % 3 == 1) sb.append("ﾟ");
            }
        }
        if (mode == 0) sb.append(" †");
        else if (mode == 1) sb.append(" ｡*✧");
        else sb.append(" ◈");
        return sb.toString();
    }

    private static String doubleStruckUpper(char c) {
        switch (c) {
            case 'C': return "\u2102";
            case 'H': return "\u210D";
            case 'N': return "\u2115";
            case 'P': return "\u2119";
            case 'Q': return "\u211A";
            case 'R': return "\u211D";
            case 'Z': return "\u2124";
            default: return new String(Character.toChars(0x1D538 + (c - 'A')));
        }
    }

    private static String toBoxedStars(String s) {
        StringBuilder sb = new StringBuilder("★·.");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) {
                sb.append(" ");
            } else if (c >= 'a' && c <= 'z') {
                sb.append((char) (0x24D0 + (c - 'a')));
            } else if (c >= 'A' && c <= 'Z') {
                sb.append((char) (0x24B6 + (c - 'A')));
            } else {
                sb.append("【").append(c).append("】");
            }
        }
        sb.append(".·★");
        return sb.toString();
    }

    private static String toVaporMirror(String s) {
        StringBuilder full = new StringBuilder("░▒▓ ");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x21 && c <= 0x7E) full.append((char) (c + 0xFEE0));
            else full.append(c);
            if (i + 1 < s.length()) full.append(' ');
        }
        full.append(" ▓▒░\n◄ ");
        for (int i = s.length() - 1; i >= 0; i--) {
            char c = s.charAt(i);
            Character fl = UPSIDE_DOWN.get(c);
            full.append(fl != null ? fl : c);
        }
        full.append(" ►");
        return full.toString();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
}
