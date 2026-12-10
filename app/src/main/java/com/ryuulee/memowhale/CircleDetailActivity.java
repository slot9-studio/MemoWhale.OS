// [改动] 任务2：座位失败后进入 onSeatFailed 前先自动重试一次
package com.ryuulee.memowhale;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.FrameLayout;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.ryuulee.memowhale.ui.PixelArt;
import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiComponents;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 圆桌座位页：四个角色，每个上面选择 AI、下面是同一圆的一瓣。 */
public class CircleDetailActivity extends Activity {

    public static final String EXTRA_ID = "meeting_id";

    private final String[] roles = { "优化者", "回答者 A", "回答者 B", "审判者" };
    /** 本页一次性读取的不可变皮肤快照（§7：会议进行中绝不重读，避免中途换肤）。 */
    private SkinPack theme = UiTheme.snapshot();
    private int[] colors = theme.roleColors();
    private final int[] angles = { 180, 270, 90, 0 };
    private final Spinner[] spinners = new Spinner[4];
    private final SeatAdapter[] adapters = new SeatAdapter[4];
    private final SectorView[] seatViews = new SectorView[4];
    private final LinearLayout[] seatCells = new LinearLayout[4];
    private final List<String> keys = new ArrayList<>();

    private MeetingStore store;
    private MeetingStore.Meeting meeting;
    private TextView status;

    // ---- 会议执行 ----
    private FrameLayout providerHost;
    private final Map<String, AiProvider> providers = new HashMap<>();
    private final Handler ui = new Handler(Looper.getMainLooper());

    /** 正在等的那一步。重试要用回同一个 prompt —— 状态机没动，不能重新 next()。 */
    private MeetingRunner.Step pendingStep;
    private int retryCount = 0;
    /**
     * 这一步是否已经因为「答案过短」重读过一次。
     * 防止无限等待：真短就是短，重读一次后照原样收下，绝不判缺席。
     */
    private boolean bodylessRetried = false;
    /** 这一家"重读几次后仍是残答"的次数（上限 3）。用计数而不是布尔，是因为只重读一次不够。 */
    private int bodylessRetries = 0;
    /** 结论里要追加的一句"谁代判了谁"。空 = 没发生代判。 */
    private String substituteWho = "";
    /** 代判只做一次，别在代判失败后又代判一次自己。 */
    private boolean judgeSubstituted = false;
    /** 本场已换过几次人（上限 2，避免无限换人把一场会拖成马拉松）。 */
    private int seatSubstitutions = 0;
    /**
     * 本场已经**实际失败过**的家（2026-11-21 真机 bug）：
     * 原来只按 Settings.isReady 判断可用，它只看"配置对不对"，不知道这家刚挂过。
     * 于是 DS token 过期 → 换 GLM → GLM 也挂了 → 又把 DS 选回来 → 名额烧光、整场失败。
     * ⇒ 记住判死的家，补位时排除。
     */
    private final java.util.Set<String> deadSeats = new java.util.HashSet<>();
    private static final int MAX_SEAT_SUBSTITUTIONS = 2;
    /** 自动重试次数：失败后在进入 onSeatFailed 前先自动重问一次。 */
    private static final int MAX_RETRY = 1;

    private MeetingRunner runner;
    private boolean running = false;
    private android.widget.ProgressBar progressBar;
    private TextView progressLabel;
    private Button startBtn;
    /** 结论区的外壳：里面有文字段和表格段（表格用真表格渲染，不再是一堆竖线） */
    private LinearLayout outputBox;
    // 补充信息：审判者说"需要用户补一句"时出现；出现后整场会议不再隐藏
    // ★ 2026-11-11 用户要求：谁出问题就当场能看那一页，不用跑去「我的」重开
    private Button peekBtn;
    private String lastFailedKey = "";
    /**
     * ★ 2026-11-18 用户指出："我总觉得这功能以前做过呀？"
     *   —— 他说对了：**自动重试**已经做了（{@link #MAX_RETRY}，失败时先自己重问一次），
     *   真机也验过（`doubao web died` → `自动重试一次` → 重建页面）。
     *   缺的是**手动重试**：自动重试用完、停下来问你「继续会议」的那一刻，
     *   你没法说"这家再试一次"，只能带着缺失的那一家往下走。
     *
     *   下面三样就是补这一半：记住失败的那一步 → 给你一个按钮 → 最多点一次。
     */
    private Button retrySeatBtn;
    /** 运行中随时可点的「重试读一次」（**只重新读，不重发问题**）。用户 2026-11-18："我不太相信自动挡"。 */
    private Button retryReadBtn;
    /** 失败前的最后一步（`retryOrFail` 会把 pendingStep 清空，所以先留一份）。 */
    private MeetingRunner.Step failedStep = null;
    /** 手动重试次数：**上限 1 次**，不然会变成用户手点它二十次。 */
    private static final int MAX_MANUAL_RETRY = 1;
    private int manualRetries = 0;
    /** 这一场已经为哪一家自动跳转过验证码页（同一家只跳一次，别反复抢屏幕）。 */
    /**
     * ★ 2026-11-19 B3-②：原来只有一个 captchaJumpedFor，一设就『本场不再打开这家页面』，
     *   结果用户过了验证码、答案都出来了，我们既不打开也不读，每 8 秒空喊一次。
     *   现在按家计数：每家允许自动打开 2 次。
     */
    private final java.util.Map<String, Integer> captchaOpens = new java.util.HashMap<>();
    private static final int MAX_CAPTCHA_OPENS = 2;
    /** 因验证码/额度没过的这一家：网页要留着给用户进去处理，会议结束也不销毁。 */
    private String pinnedKey = null;
    private FrameLayout pageOverlay;
    private FrameLayout pageSlot;
    private android.webkit.WebView shownWeb;

    private LinearLayout infoBlock;
    /**
     * ★ 2026-11-12 用户要求："多次补充应该有多个窗口，不是堆在一起"。
     * 所以这里放**历史记录**（每轮一条，只读），当前这一轮的题目 + 输入框在下面。
     * 发出去只发当前这一格 —— 旧答案不再被反复塞进 prompt。
     */
    private LinearLayout infoHistory;
    /** 这一轮审判者问的是什么（写进历史用） */
    private String lastQuestions = "";
    /** 输入框里的草稿（只活在本页，不覆盖历史） */
    private String draftSupplement = "";
    private TextView infoQuestions;
    private android.widget.EditText infoBox;
    private TextView infoHint;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        theme = UiTheme.snapshot();
        colors = theme.roleColors();
        UiTheme.applySystemBars(this, theme);
        // 会议页里塞着 360×480 的隐藏 WebView，它一聚焦系统就可能顶键盘 ——
        // 整个界面默认不弹软键盘（只有用户主动点输入框时才由他自己弹）。
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        store = new MeetingStore(this);
        long id = getIntent().getLongExtra(EXTRA_ID, 0);
        for (MeetingStore.Meeting m : store.load()) if (m.id == id) meeting = m;
        if (meeting == null) { finish(); return; }

        for (String key : Settings.ORDER) if (Settings.isReady(this, key)) keys.add(key);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(PixelArt.hackerCanvasBg(this, theme));

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(UiDrawables.topBar(this, theme));
        bar.setPadding(dp(theme.spaceMd), dp(theme.spaceMd), dp(theme.spaceMd), dp(14));
        Button back = new Button(this);
        back.setText("‹ 返回");
        back.setTextSize(theme.monoSize);
        UiComponents.styleBarButton(back, this, theme, theme.borderStrong(), theme.text);
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(dp(74), dp(38));
        backLp.setMargins(0, 0, dp(10), 0);
        bar.addView(back, backLp);
        TextView title = new TextView(this);
        title.setText(meeting.title);
        UiComponents.styleTopTitle(title, theme, theme.titleSize + 2);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView modeBadge = UiComponents.techBadge(this, theme, "ROUNDTABLE // 8-BIT",
                theme.accent, theme.softTint(theme.accent), theme.accent);
        bar.addView(modeBadge);
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(14), dp(14), dp(22));

        TextView tip = new TextView(this);
        tip.setText("每个位置选一家 AI。同一家可以坐两个位置——每次提问都会新开会话，两份任务互不影响。");
        tip.setTextSize(theme.metaSize + 0.5f);
        tip.setLineSpacing(dp(2), 1.15f);
        tip.setTextColor(theme.textMuted);
        UiTheme.applyTypeface(tip, theme, false);
        tip.setPadding(0, 0, 0, dp(theme.spaceMd));
        body.addView(tip);

        LinearLayout topicHead = UiComponents.sectionHeader(this, theme, "会议主题", "TOPIC", theme.accent);
        body.addView(topicHead, new LinearLayout.LayoutParams(-1, -2));

        android.widget.EditText topic = new android.widget.EditText(this);
        topic.setHint("比如：手机用了两年，最近很卡，该怎么排查");
        topic.setText(meeting.topic);
        topic.setTextSize(theme.bodySize);
        topic.setMinLines(2);
        topic.setMaxLines(4);
        topic.setGravity(Gravity.TOP);
        UiComponents.styleEditText(topic, this, theme, theme.accentAlt);
        LinearLayout.LayoutParams topicLp = new LinearLayout.LayoutParams(-1, -2);
        topicLp.setMargins(0, dp(theme.spaceSm), 0, dp(14));
        body.addView(topic, topicLp);

        // 输入停半秒再保存，避免每敲一个字都重写整份 JSON；退出再进主题仍在。
        final Handler saveHandler = new Handler(Looper.getMainLooper());
        final Runnable saveTopic = () -> store.updateTopic(meeting.id, meeting.topic);
        topic.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                meeting.topic = s == null ? "" : s.toString();
                saveHandler.removeCallbacks(saveTopic);
                saveHandler.postDelayed(saveTopic, 500);
            }
        });

        LinearLayout seatHead = UiComponents.sectionHeader(this, theme, "四席作战台", "4 SEATS", theme.accentAlt);
        LinearLayout.LayoutParams seatHeadLp = new LinearLayout.LayoutParams(-1, -2);
        seatHeadLp.setMargins(0, 0, 0, dp(theme.spaceSm));
        body.addView(seatHead, seatHeadLp);

        body.addView(row(0, 1));
        body.addView(row(2, 3));

        status = new TextView(this);
        status.setTextSize(theme.monoSize + 0.5f);
        UiTheme.applyTypeface(status, theme, true);
        status.setGravity(Gravity.CENTER);
        status.setBackground(UiDrawables.pill(this, theme, theme.surface, theme.border));
        status.setPadding(dp(theme.spaceMd), dp(10), dp(theme.spaceMd), dp(10));
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(-1, -2);
        statusLp.setMargins(0, dp(10), 0, dp(theme.spaceMd));
        body.addView(status, statusLp);

        // 谁出问题（验证码 / 报错）就出现：点开直接看那一家**正在跑的**网页
        peekBtn = new Button(this);
        peekBtn.setText("查看出问题的那一页");
        peekBtn.setTextSize(theme.monoSize + 0.5f);
        UiComponents.styleAmberButton(peekBtn, this, theme);
        peekBtn.setVisibility(View.GONE);
        peekBtn.setOnClickListener(v -> {
            if (lastFailedKey != null && !lastFailedKey.isEmpty()) showSeatPage(lastFailedKey);
        });
        LinearLayout.LayoutParams peekLp = new LinearLayout.LayoutParams(-1, dp(42));
        peekLp.setMargins(0, 0, 0, dp(10));
        body.addView(peekBtn, peekLp);

        // 「再试一次 豆包」——只在"某一家失败、自动重试用完、会议停在等你"时出现
        retrySeatBtn = new Button(this);
        retrySeatBtn.setText("再试一次");
        retrySeatBtn.setTextSize(theme.monoSize + 0.5f);
        UiComponents.styleCyanButton(retrySeatBtn, this, theme);
        retrySeatBtn.setVisibility(View.GONE);
        retrySeatBtn.setOnClickListener(v -> retryFailedSeat());
        LinearLayout.LayoutParams retryLp = new LinearLayout.LayoutParams(-1, dp(42));
        retryLp.setMargins(0, 0, 0, dp(10));
        body.addView(retrySeatBtn, retryLp);


        // ---- 补充信息（放在结论上面；默认藏起来，审判者要补充时出现）----
        infoBlock = new LinearLayout(this);
        infoBlock.setOrientation(LinearLayout.VERTICAL);
        infoBlock.setBackground(PixelArt.pixelCard(this, theme, theme.surface,
                theme.borderStrong(), theme.warn));
        infoBlock.setPadding(dp(14), dp(theme.spaceMd), dp(14), dp(theme.spaceMd));

        LinearLayout infoHead = UiComponents.sectionHeader(this, theme, "补充信息", "AWAIT_INFO", theme.warn);
        LinearLayout.LayoutParams infoHeadLp = new LinearLayout.LayoutParams(-1, -2);
        infoHeadLp.setMargins(0, 0, 0, dp(6));
        infoBlock.addView(infoHead, infoHeadLp);

        // 历史补充（每轮一条，只读）
        infoHistory = new LinearLayout(this);
        infoHistory.setOrientation(LinearLayout.VERTICAL);
        infoBlock.addView(infoHistory, new LinearLayout.LayoutParams(-1, -2));

        infoQuestions = new TextView(this);
        infoQuestions.setTextSize(theme.bodySize - 1);
        infoQuestions.setLineSpacing(dp(3), 1.18f);
        infoQuestions.setTextColor(theme.text);
        UiTheme.applyTypeface(infoQuestions, theme, false);
        infoQuestions.setPadding(0, dp(6), 0, dp(10));
        infoBlock.addView(infoQuestions);

        infoBox = new android.widget.EditText(this);
        infoBox.setHint("跟这道题有关的、只有你知道的事（型号、用了几年、具体现象）");
        // ★ 不再把历史灌进输入框：历史在 infoHistory 里，这一格永远从空开始。
        infoBox.setText("");
        infoBox.setTextSize(theme.bodySize);
        // ★ 2026-11-14 用户要求："补充信息的输入框常态要封起来，禁止打字"。
        //   默认不可编辑、不可聚焦；只有审判者真的要问（pauseForInfo）时才打开。
        infoBox.setEnabled(false);
        infoBox.setFocusable(false);
        infoBox.setMinLines(2);
        infoBox.setMaxLines(5);
        infoBox.setGravity(Gravity.TOP);
        UiComponents.styleEditText(infoBox, this, theme, theme.warn);
        infoBlock.addView(infoBox, new LinearLayout.LayoutParams(-1, -2));

        infoHint = new TextView(this);
        infoHint.setTextSize(theme.metaSize);
        infoHint.setLineSpacing(dp(2), 1.15f);
        infoHint.setTextColor(theme.warn);
        UiTheme.applyTypeface(infoHint, theme, false);
        infoHint.setPadding(0, dp(theme.spaceSm), 0, 0);
        infoHint.setText("审判者说要补充时，这里会亮起来；填完点下面的「继续会议」。");
        infoBlock.addView(infoHint);

        // 之前填过的：重进页面还看得见（用户要求的"方框不消失"）
        infoBlock.setVisibility(meeting.supplement == null || meeting.supplement.isEmpty()
                ? View.GONE : View.VISIBLE);
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(-1, -2);
        infoLp.setMargins(0, dp(6), 0, dp(theme.spaceMd));
        body.addView(infoBlock, infoLp);
        rebuildHistory();   // 上次进来之前补过的，按条重建出来

        final Runnable saveSupplement = () -> store.updateSupplement(meeting.id, meeting.supplement);
        infoBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                // ★ 2026-11-12 改：这里**不再**把输入框内容写成 meeting.supplement。
                //   那个字段现在存的是"历史记录"（每轮一条）。草稿只活在内存里，
                //   否则用户每敲一个字就把历史覆盖掉，下一轮又会把旧答案整段重发。
                draftSupplement = s == null ? "" : s.toString();
            }
        });

        LinearLayout outputHead = UiComponents.sectionHeader(this, theme, "会议输出", "LOG // VERDICT", theme.ok);
        LinearLayout.LayoutParams outputHeadLp = new LinearLayout.LayoutParams(-1, -2);
        outputHeadLp.setMargins(0, dp(6), 0, dp(theme.spaceSm));
        body.addView(outputHead, outputHeadLp);
        /*
         * ★ 2026-11-19 清理：这里原来还有一条「旧 TextView 直出原文」的路径（outputView.setText(...)），
         *   紧接着就被下面的 showRich() → outputBox.removeAllViews() 删掉 —— **永不生效的死代码**。
         *   留着它的唯一后果是：以后有人改错了地方，会以为改了却没用。
         *   现在结论只有一条渲染路径：showRich()（内部走 RichText.parse/plain，会剥掉 ** 记号）。
         */
        outputBox = new LinearLayout(this);
        outputBox.setOrientation(LinearLayout.VERTICAL);
        outputBox.setBackground(PixelArt.pixelCard(this, theme, theme.reader(), theme.borderStrong(), 0));
        outputBox.setPadding(dp(theme.spaceLg), dp(14), dp(theme.spaceLg), dp(theme.spaceLg));
        body.addView(outputBox, new LinearLayout.LayoutParams(-1, -2));
        showRich(meeting.result.isEmpty() ? "会议结论会显示在这里。" : meeting.result,
                meeting.result.isEmpty() ? SkinPack.toHex(theme.textMuted) : SkinPack.toHex(theme.textBody()));


        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        // ---- 控制区固定在最下面：不随页面滚走，长结论也不会把它挤掉 ----
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setBackground(UiDrawables.bottomBar(this, theme));
        controls.setPadding(dp(14), dp(theme.spaceMd), dp(14), dp(theme.spaceMd));
        // ---- 开始按钮 + 真实进度条 ----
        TextView runLabel = new TextView(this);
        runLabel.setText("▸ 控制台 // 开始会议");
        runLabel.setTextSize(theme.metaSize);
        UiTheme.applyTypeface(runLabel, UiTheme.current(), true);
        runLabel.setTextColor(theme.accentAlt);
        runLabel.setPadding(0, 0, 0, dp(2));
        controls.addView(runLabel);

        // ---- 追问开关（2026-11-17 用户定：要么开、要么关，不许随机）----
        // 为什么放在开始按钮上面：这是**开始前要做的决定**，不是跑起来以后才想起来的事。
        android.widget.CheckBox askBox = new android.widget.CheckBox(this);
        askBox.setText("追问我（缺关键信息时停下来让我补）");
        askBox.setTextSize(theme.monoSize);
        askBox.setTextColor(theme.textSecondary());
        UiTheme.applyTypeface(askBox, theme, false);
        askBox.setButtonTintList(android.content.res.ColorStateList.valueOf(theme.accentAlt));
        askBox.setChecked(meeting.askInfo);
        askBox.setPadding(dp(theme.spaceXs), dp(2), 0, dp(2));
        askBox.setOnCheckedChangeListener((v, on) -> {
            meeting.askInfo = on;
            store.updateAskInfo(meeting.id, on);
            android.util.Log.i("MEETING", "askInfo=" + on + " meeting=" + meeting.id);
        });
        controls.addView(askBox, new LinearLayout.LayoutParams(-1, -2));

        startBtn = new Button(this);
        startBtn.setText("开始会议");
        startBtn.setTextSize(theme.bodySize + 1);
        UiComponents.stylePrimaryButton(startBtn, this, theme);
        // 会议暂停等补充时，这颗按钮变成「继续会议」
        startBtn.setOnClickListener(v -> {
            if (runner != null && runner.awaitingInfo()) { resumeMeeting(); return; }
            /**
             * ★ 2026-11-17 用户现场踩到的陷阱（原话："我验证完了，却不知道怎么继续会议"）：
             *
             * 会议**正在跑、只是暂时没动静**（比如刚过完验证码、正在等某一家出答案）时，
             * 这颗按钮还写着「开始会议」/「继续会议」，一点就 startMeeting() —— **重开一场，进度全丢**。
             * 而且屏幕上没有任何"它还在跑"的提示，用户只能靠猜。
             *
             * 现在：正在跑的时候不许它重开，只提示；等它真跑完/暂停了再当按钮用。
             */
            if (runner != null && runner.state() != MeetingRunner.State.DONE
                    && runner.state() != MeetingRunner.State.CONCLUDE
                    && runner.hasPending()) {
                Toast.makeText(this, "会议正在跑，别点它 —— 等它出结果就行", Toast.LENGTH_SHORT).show();
                return;
            }
            startMeeting();
        });
        LinearLayout.LayoutParams startLp = new LinearLayout.LayoutParams(-1, dp(50));
        startLp.setMargins(0, dp(4), 0, 0);
        controls.addView(startBtn, startLp);

        /**
         * ★ 2026-11-18 用户原话："就不能来一个手动让人类点击「重试这一家」的按钮吗？
         *   我现在不是很相信自动挡。"
         *
         * 对。原来的「再试一次 X」只在**失败暂停**时出现；可"卡在等验证码"那种状态根本没有手动入口，
         * 用户只能干等自动重试（而那套逻辑今天晚上已经误判过一次）。
         *
         * 这颗按钮的语义是**只重新读一次，不重发问题**（避免把同一个问题在页面上问两遍）：
         *   · 会议进行中且有待办的某一家时才出现
         *   · 点了就调 `resumeReadAfterManualFix()`，重新开始轮询读答案
         *   · 成功/失败都照常走原来的收尾路径
         */
        retryReadBtn = new Button(this);
        retryReadBtn.setText("重试读一次");
        retryReadBtn.setTextSize(theme.bodySize - 1);
        UiComponents.styleAmberButton(retryReadBtn, this, theme);
        retryReadBtn.setVisibility(View.GONE);
        retryReadBtn.setOnClickListener(v -> manualReread());
        LinearLayout.LayoutParams retryReadLp = new LinearLayout.LayoutParams(-1, dp(42));
        retryReadLp.setMargins(0, dp(theme.spaceSm), 0, 0);
        controls.addView(retryReadBtn, retryReadLp);

        progressBar = new android.widget.ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        UiComponents.styleProgressBar(progressBar, this, theme);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(-1, dp(14));
        pblp.setMargins(0, dp(10), 0, dp(5));
        controls.addView(progressBar, pblp);

        progressLabel = new TextView(this);
        progressLabel.setText("还没开始");
        progressLabel.setTextSize(theme.metaSize);
        UiTheme.applyTypeface(progressLabel, UiTheme.current(), false);
        progressLabel.setTextColor(theme.textMuted);
        controls.addView(progressLabel);
        root.addView(controls, new LinearLayout.LayoutParams(-1, -2));

        /**
         * ★ 2026-11-19 修（模拟器上验出来的真问题）：
         *   打开一场**已经出过结论**的会，界面显示的是「还没开始」+「开始会议」，
         *   结论埋在下方要手动往下滚才看得到 —— 用户会以为这场根本没跑过。
         *   根因：`progressLabel` 创建时硬编码「还没开始」，之后只在"跑起来"时才更新，
         *   而且整个过程没有任何自动滚动（全文件搜不到 scrollTo / fullScroll）。
         *
         * 现在：有 result 就把状态写成「已出结论」，并**滚到结论区**。
         *   用 post 是因为此刻子 View 还没测量完，直接滚会拿到 0。
         *   （外部评审 Gemini 建议的 fullScroll(FOCUS_DOWN) 也能用，但结论很长时
         *     会停在末尾而不是开头，所以这里滚到 outputBox.getTop()。）
         */
        if (!meeting.result.isEmpty()) {
            progressBar.setProgress(100);
            progressLabel.setText("已出结论 · 共 " + meeting.result.length() + " 字");
            progressLabel.setTextColor(theme.ok);
            final android.widget.ScrollView sc = scroll;
            // 第一次 post 时子 View 还没测量完，getTop() 会是 0（实测滚不动）；
            // 用 postDelayed 等布局稳定后再滚，并在里面重新取一次坐标。
            scroll.postDelayed(() -> {
                int y = outputBox.getTop();
                android.util.Log.i("UI", "restore-scroll: outputBox.top=" + y
                        + " height=" + outputBox.getHeight() + " scrollH=" + sc.getHeight());
                if (y > 0) sc.smoothScrollTo(0, y);
            }, 400);
        }

        // provider 需要一个宿主；放最底层、0 尺寸，不占用户的界面
        providerHost = new android.widget.FrameLayout(this);
        FrameLayout.LayoutParams hostLp = new FrameLayout.LayoutParams(1, 1);
        root.addView(providerHost, hostLp);

        setContentView(root);
        ui.postDelayed(imeGuard, 400);      // 会议页常驻：定时压软键盘（用户打字时不压）
        buildPageOverlay();
        refreshStatus();
        restoreSavedMeeting();   // 有存档就挂起来，等用户点「继续上次的会」
        refreshSeatAvatars(pendingStep);
    }

    /**
     * 盖在本页之上的一层：用来把某一家**正在跑的**隐藏网页临时提上来给用户看。
     * 用 addContentView 而不是改布局 —— 它能直接盖在整个 Activity 内容之上。
     */
    private void buildPageOverlay() {
        pageOverlay = new FrameLayout(this);
        pageOverlay.setBackgroundColor(theme.overlay());
        pageOverlay.setVisibility(View.GONE);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(UiDrawables.topBar(this, theme));
        bar.setPadding(dp(theme.spaceMd), dp(theme.spaceMd), dp(theme.spaceMd), dp(theme.spaceMd));
        Button close = new Button(this);
        close.setText("关闭");
        close.setTextSize(theme.monoSize);
        UiComponents.styleBarButton(close, this, theme, theme.accentPink, theme.text);
        close.setOnClickListener(v -> hideSeatPage());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(74), dp(36));
        clp.setMargins(0, 0, dp(10), 0);
        bar.addView(close, clp);
        TextView tip = new TextView(this);
        tip.setText("这是 App 内部正在跑的那一页——人机验证、登录都在这过");
        tip.setTextColor(theme.textSecondary());
        tip.setTextSize(theme.metaSize);
        UiTheme.applyTypeface(tip, theme, false);
        bar.addView(tip, new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        pageSlot = new FrameLayout(this);
        col.addView(pageSlot, new LinearLayout.LayoutParams(-1, 0, 1));

        pageOverlay.addView(col, new FrameLayout.LayoutParams(-1, -1));
        addContentView(pageOverlay, new ViewGroup.LayoutParams(-1, -1));
    }

    /** 把某家的网页从隐藏宿主里"提"到全屏层。直连模式没有网页，会提示一句。 */
    private void showSeatPage(String aiKey) {
        if (pageOverlay == null) {
            android.util.Log.w("AI", "showSeatPage abort: pageOverlay=null ai=" + aiKey);
            return;
        }
        AiProvider p = providers.get(aiKey);
        // ★ 2026-11-11 复核：代判那条路会把审判者的 provider 销毁。
        //   这时点「查看」拿到的是一张**刚打开的新页面**，用户在等的验证码不在这里。
        //   所以不能默默新建——新建了要明说，别让人对着空白页找验证码。
        boolean fresh = (p == null || !p.alive());
        if (fresh) p = providerFor(aiKey);
        android.view.View v = p == null ? null : p.page();
        android.util.Log.i("AI", "showSeatPage check: ai=" + aiKey + " pNull=" + (p == null)
                + " fresh=" + fresh + " hasView=" + (v != null) + " running=" + running);
        if (v == null) {
            android.util.Log.i("AI", "showSeatPage abort: page=null (direct) ai=" + aiKey);
            Toast.makeText(this, Settings.label(aiKey) + " 走的是直连接口，没有网页可看", Toast.LENGTH_SHORT).show();
            return;
        }
        if (shownWeb != null) hideSeatPage();
        shownWeb = (android.webkit.WebView) v;
        android.view.ViewParent parent = v.getParent();
        if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(v);
        v.setAlpha(1f);
        v.setFocusable(true);
        v.setFocusableInTouchMode(true);
        pageSlot.addView(v, new FrameLayout.LayoutParams(-1, -1));
        pageOverlay.setVisibility(View.VISIBLE);
        pageOverlay.bringToFront();
        android.util.Log.i("AI", "showSeatPage ok: ai=" + aiKey + " fresh=" + fresh
                + " overlayVis=" + pageOverlay.getVisibility());
        if (fresh) {
            Toast.makeText(this, "这家原来的页面已经关掉了，这是刚重新打开的一页",
                    Toast.LENGTH_LONG).show();
        }
    }

    /** 看完塞回去，恢复隐藏参数（小尺寸 + 几乎透明）。 */
    private void hideSeatPage() {
        android.util.Log.i("AI", "hideSeatPage: hadWeb=" + (shownWeb != null));
        if (shownWeb != null) {
            android.view.ViewParent parent = shownWeb.getParent();
            if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(shownWeb);
            shownWeb.setAlpha(0.01f);
            int w = (int) (360 * getResources().getDisplayMetrics().density);
            int h = (int) (480 * getResources().getDisplayMetrics().density);
            providerHost.addView(shownWeb, 0, new FrameLayout.LayoutParams(w, h));
            shownWeb = null;
        }
        if (pageOverlay != null) pageOverlay.setVisibility(View.GONE);
    }

    private LinearLayout row(int first, int second) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setWeightSum(2);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, -2, 1);
        lp1.setMargins(0, 0, dp(4), dp(8));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, -2, 1);
        lp2.setMargins(dp(4), 0, 0, dp(8));
        row.addView(cell(first), lp1);
        row.addView(cell(second), lp2);
        return row;
    }

    private LinearLayout cell(final int seat) {
        LinearLayout cell = new LinearLayout(this);
        seatCells[seat] = cell;
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setBackground(PixelArt.seatCardBackground(this, theme, colors[seat], meeting.seats[seat], false));
        cell.setPadding(dp(10), dp(10), dp(10), dp(10));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView role = new TextView(this);
        role.setText(roles[seat]);
        role.setTextSize(theme.bodySize - 1);
        UiTheme.applyTypeface(role, theme, true);
        role.setTextColor(colors[seat]);
        head.addView(role, new LinearLayout.LayoutParams(0, -2, 1));

        TextView code = new TextView(this);
        code.setText(UiTheme.ROLE_CODES[seat]);
        code.setTextSize(9.5f);
        UiTheme.applyTypeface(code, UiTheme.current(), true);
        code.setTextColor(theme.textMuted);
        head.addView(code);
        cell.addView(head, new LinearLayout.LayoutParams(-1, -2));

        Spinner sp = new Spinner(this);
        sp.setBackground(PixelArt.pixelSpinnerBox(this, theme, colors[seat]));
        SeatAdapter adapter = new SeatAdapter(seat);
        adapters[seat] = adapter;
        spinners[seat] = sp;
        sp.setAdapter(adapter);
        sp.setSelection(adapter.indexOf(meeting.seats[seat]), false);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String key = position == 0 ? "" : keys.get(position - 1);
                if (key.equals(meeting.seats[seat])) return;
                if (!SeatSelection.available(key, seat, meeting.seats)) {
                    Toast.makeText(CircleDetailActivity.this,
                            Settings.label(key) + " 已经在别的位置了（现在允许重复，这条提示已过期）", Toast.LENGTH_SHORT).show();
                    spinners[seat].setSelection(adapters[seat].indexOf(meeting.seats[seat]), false);
                    return;
                }
                meeting.seats[seat] = key;
                store.updateSeats(meeting.id, meeting.seats);
                refreshAdapters();
                refreshStatus();
                refreshSeatAvatars(pendingStep);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(-1, dp(42));
        spLp.setMargins(0, dp(theme.spaceSm), 0, dp(theme.spaceSm));
        cell.addView(sp, spLp);

        SectorView sector = new SectorView(this, angles[seat], colors[seat], theme);
        seatViews[seat] = sector;
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(164));
        cell.addView(sector, slp);
        return cell;
    }

    /** DLC #1：按当前会议生命周期为四席同步 8 态微像素表情（无表情包的家自动回退扇形圆盘）。 */
    private void refreshSeatAvatars(MeetingRunner.Step activeStep) {
        if (meeting == null) return;
        boolean awaiting = runner != null && runner.awaitingInfo();
        boolean hasResult = meeting.result != null && !meeting.result.trim().isEmpty();
        boolean hasProgress = meeting.progress != null && !meeting.progress.trim().isEmpty();
        int activeSeat = seatIndexForStep(activeStep);

        for (int i = 0; i < 4; i++) {
            SectorView sv = seatViews[i];
            if (sv == null) continue;
            String stateKey;
            if (awaiting) {
                stateKey = UiDrawables.SEAT_AWAIT;
            } else if (running) {
                stateKey = (i == activeSeat) ? UiDrawables.SEAT_THINK : UiDrawables.SEAT_LISTEN;
            } else if (hasResult && !hasProgress) {
                stateKey = UiDrawables.SEAT_DONE;
            } else {
                stateKey = UiDrawables.seatIdleStateFor(i);
            }
            sv.setAvatar(meeting.seats[i], stateKey);
            LinearLayout sc = seatCells[i];
            if (sc != null) {
                boolean hl = (running && i == activeSeat) || awaiting;
                sc.setBackground(PixelArt.seatCardBackground(this, theme, colors[i], meeting.seats[i], hl));
            }
        }
    }

    private static int seatIndexForStep(MeetingRunner.Step step) {
        if (step == null || step.state == null) return -1;
        switch (step.state) {
            case OPTIMIZE:
            case REWRITE:
            case CONCLUDE:
                return 0;
            case ANSWER_A:
            case REVISE_A:
                return 1;
            case ANSWER_B:
            case REVISE_B:
                return 2;
            case JUDGE:
            case INFO_PROBE:
                return 3;
            default:
                return -1;
        }
    }

    private void refreshAdapters() {
        for (SeatAdapter a : adapters) if (a != null) a.notifyDataSetChanged();
    }

    // ---------- 会议执行 ----------

    /** 同一家 AI 只建一个 provider，避免每步都重新加载网页。 */
    private AiProvider providerFor(String key) {
        AiProvider p = providers.get(key);
        // ★ 渲染进程被系统回收后这家必须重建：继续用死掉的 WebView 只会静默超时。
        if (p != null && !p.alive()) {
            try { p.cancel(); p.destroy(); } catch (Throwable ignored) { }
            providers.remove(key);
            p = null;
        }
        if (p == null) {
            p = Providers.create(key, this, providerHost);
            providers.put(key, p);
        }
        return p;
    }

    private MeetingRunner.Config buildConfig() {
        MeetingRunner.Config cfg = new MeetingRunner.Config();
        cfg.optimizer = meeting.seats[0];
        cfg.answererA = meeting.seats[1];
        cfg.answererB = meeting.seats[2];
        cfg.judge = meeting.seats[3];
        cfg.acceptance = false;
        // ★ 2026-11-21 用户拍板：三家也能开局 —— 允许同一家兼两职（每次 ask 新开会话）。
        cfg.allowDuplicateSeats = true;
        // ★ 2026-11-21 追问规则：到标准轮次、出结论前先问「信息够不够」，不够就停下来问用户，补完跑一个追加轮次。
        cfg.infoProbe = true;
        // 追问开关：**由这一场的会议设置决定，不由审判者临场发挥**（2026-11-17 用户定的）。
        cfg.askInfo = meeting.askInfo;
        // ★ 2026-11-10：两轮会实测要 11～13 分钟（GLM 两次裁定各 2～3 分钟）。
        //   原来 8 分钟会在第 2 轮中途触发时间墙，结论建在只返修了一半的材料上。
        cfg.timeLimitMs = 12 * 60 * 1000L;
        return cfg;
    }

    private void startMeeting() {
        if (running) return;

        // ★ 有没跑完的存档就直接接着跑，不重开（用户 2026-11-11 选的 C 档）。
        if (runner != null && runner.state() != MeetingRunner.State.DONE) {
            running = true;
            UiTheme.setMeetingLocked(true);
        imeHardOff(true);   // 会议进行中：窗口不要输入法
            retryCount = 0;
            startBtn.setEnabled(false);
            startBtn.setText("会议进行中…");
            if (runner.awaitingInfo()) { pauseForInfo(); return; }
            runNextStep();
            return;
        }

        String topic = meeting.topic == null ? "" : meeting.topic.trim();
        if (topic.isEmpty()) {
            Toast.makeText(this, "先写会议主题", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!SeatSelection.complete(meeting.seats)) {
            Toast.makeText(this, "四个座位都要选满", Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            runner = new MeetingRunner(buildConfig(), topic, "", System::currentTimeMillis);
        if (meeting != null) runner.restoreDegenerate(meeting.degenerate);   // ★ B1：把落盘的残答事实读回来
        } catch (IllegalArgumentException e) {
            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }

        running = true;
        UiTheme.setMeetingLocked(true);
        imeHardOff(true);   // 会议进行中：窗口不要输入法
        retryCount = 0;
        substituteWho = "";
        judgeSubstituted = false;
        seatSubstitutions = 0;
        deadSeats.clear();
        // 新开一场会：清掉上一场残留的跳页/钉住/手动重试标记，避免第二场撞验证码被静默跳过自动跳页
        captchaOpens.clear();
        pinnedKey = null;
        lastFailedKey = "";
        failedStep = null;
        manualRetries = 0;
        if (peekBtn != null) peekBtn.setVisibility(View.GONE);
        if (retrySeatBtn != null) retrySeatBtn.setVisibility(View.GONE);
        android.util.Log.i("AI", "meeting start: id=" + meeting.id + " askInfo=" + meeting.askInfo
                + " seats=" + java.util.Arrays.toString(meeting.seats));
        store.updateProgress(meeting.id, "");   // 新开的会，旧存档作废
        startBtn.setEnabled(false);
        startBtn.setText("会议进行中…");
        showRich("会议进行中，结论出来后显示在这里。", SkinPack.toHex(theme.textMuted));
        runNextStep();
    }

    /**
     * 进页面先找存档。有未跑完的会就把它拉起来，但**不自动开跑** ——
     * 用户可能只是点进来看一眼，别擅自烧 4 个网页。
     */
    private void restoreSavedMeeting() {
        if (meeting == null) return;
        String saved = meeting.progress == null ? "" : meeting.progress.trim();
        if (saved.isEmpty()) return;

        MeetingRunner restored = MeetingRunner.restore(buildConfig(), saved, System::currentTimeMillis);
        if (restored == null || restored.state() == MeetingRunner.State.DONE) {
            // 存档坏了或其实已经跑完：清掉，别让它一直挂着
            meeting.progress = "";
            store.updateProgress(meeting.id, "");
            return;
        }
        runner = restored;
        int done = restored.turns().size();
        if (restored.awaitingInfo()) {
            pauseForInfo();
            progressBar.setProgress(MeetingProgress.percent(done, 2, false));
            status.setText("上次停在等你补充，补完点「继续会议」");
            status.setTextColor(theme.warn);
            status.setBackground(UiDrawables.pill(this, theme, theme.softTint(theme.warn), theme.warn));
            return;
        }
        startBtn.setText("继续上次的会");
        UiComponents.styleCyanButton(startBtn, this, theme);
        progressBar.setProgress(MeetingProgress.percent(done, 2, false));
        status.setText("上次停在「" + MeetingProgress.label(done, restored.state()) + "」，"
                + done + " 次发言已存，点按钮接着跑");
        status.setTextColor(theme.warn);
        status.setBackground(UiDrawables.pill(this, theme, theme.softTint(theme.warn), theme.warn));
        progressLabel.setText("已有进度 " + done + " 步 · " + MeetingProgress.percent(done, 2, false) + "%，等你继续");
    }

    /** 每走完一步就把进度落盘 —— 关机重进能接着跑。 */
    private void saveProgress() {
        if (runner == null || meeting == null || runner.hasPending()) return;
        try {
            String json = runner.snapshot();
            if (json == null || json.isEmpty()) return;
            meeting.progress = json;
            store.updateProgress(meeting.id, json);
        } catch (Throwable ignored) { }
    }

    private void runNextStep() {
        if (!running || runner == null) return;

        MeetingRunner.Step step;
        try {
            step = runner.next();
        } catch (IllegalStateException e) {
            finishMeeting("状态机异常：" + e.getMessage());
            return;
        }
        if (step == null) { finishMeeting(null); return; }

        android.util.Log.i("AI", "step start: " + step.state + " provider=" + step.provider
                + " round=" + runner.round());
        if (step.state == MeetingRunner.State.CONCLUDE) {
            android.util.Log.i("AI", "score: " + AnswerScorer.logLine(
                    meeting.seats[1], runner.answerA(), meeting.seats[2], runner.answerB()));
        }
        updateProgress(step);
        pendingStep = step;
        refreshSeatAvatars(step);
        retryCount = 0;
        bodylessRetried = false;
        bodylessRetries = 0;
        askStep(step.provider, step);
    }

    /**
     * 问一步。重试时用**同一个 prompt** 再问一次 ——
     * 状态机还停在原位（没调 complete / failStep），所以这里绝不能重新 next()。
     */
    /**
     * 每轮提问计数（2026-11-25 用户定的硬规矩：DS 一轮只许问 1 次）。
     * 放在 askStep 里是因为它是**唯一发问入口**：正常步、重试、补位、手动重试全走它。
     */
    private final java.util.HashMap<String, Integer> roundUse = new java.util.HashMap<>();

    private void noteAsked(String key) {
        if (key == null) return;
        roundUse.put(key, roundUse.containsKey(key) ? roundUse.get(key) + 1 : 1);
    }

    /**
     * 把"想用谁"过一遍预算：超了就按 Settings.ORDER 找一家还可用、并且本轮没超预算的顶上。
     * 找不到替代就原样返回（宁可失败，也不偷偷多问 DS 一遍）。
     */
    private String budgeted(String key) {
        if (key == null) return null;
        if (AskBudget.canAsk(key, roundUse.containsKey(key) ? roundUse.get(key) : 0)) return key;
        for (String alt : Settings.ORDER) {
            if (alt.equals(key)) continue;
            if (!Settings.isReady(this, alt)) continue;
            if (!AskBudget.canAsk(alt, roundUse.containsKey(alt) ? roundUse.get(alt) : 0)) continue;
            android.util.Log.i("AI", "budget: " + key + " 本轮已问过，改由 " + alt + " 顶上");
            return alt;
        }
        android.util.Log.i("AI", "budget: " + key + " 超预算且没有替代家，只能硬上（有被封风险）");
        return key;
    }

    private void askStep(final String aiKey, final MeetingRunner.Step step) {
        // 新一轮开始：OPTIMIZE 是第一轮第一步，REWRITE 是后续轮次的第一步（只在 OPTIMIZE 清会跨轮累计）
        if (step != null && (step.state == MeetingRunner.State.OPTIMIZE
                || step.state == MeetingRunner.State.REWRITE)) roundUse.clear();
        final String askKey = budgeted(aiKey);
        noteAsked(askKey);
        AiProvider p = providerFor(askKey);
        // 一开问就把手动出口亮出来：用户随时可以自己按一次"重读"，不用等自动挡
        if (retryReadBtn != null) {
            retryReadBtn.setText("重试读一次 " + Settings.label(askKey));
            retryReadBtn.setVisibility(View.VISIBLE);
        }
        // ★ 2026-11-11 真机：重试成功之后，中间那行还挂着"正在重试 豆包…"，
        //   而会议其实已经推进到下一步了 —— 一行停在过去的字，比不显示更让人困惑。
        //   每问一步都刷新一次，它是"当前在干什么"的唯一出口。
        status.setText(!askKey.equals(aiKey)
                ? Settings.label(aiKey) + " 本轮已问过一次，改由 " + Settings.label(askKey) + " 顶上…"
                : "正在问 " + Settings.label(askKey) + "…");

        // ★ 并发 A/B：问 A 的时候顺手把 B 也问出去（同一份题，B 不依赖 A）。
        if (step.state == MeetingRunner.State.ANSWER_A) {
            prefetchAnswerB(step.prompt);
        }
        // ★ 2026-11-15 用户要求提速：A 和 B 的**返修**也互不依赖（两者拿的是同一份裁定），
        //   所以问 A 返修的同时把 B 的返修也发出去。代价写清楚：B 看到的是 A **返修前**那一版。
        if (step.state == MeetingRunner.State.REVISE_A) {
            prefetchReviseB();
        }
        // 轮到 B 时，如果预取已经回来，直接用，不再等一轮。
        if (step.state == MeetingRunner.State.REVISE_B
                && prefetchedReviseB != null && step.prompt.equals(prefetchedReviseFor)) {
            final String fastR = prefetchedReviseB;
            prefetchedReviseB = null;
            android.util.Log.i("AI", "parallel: B 用预取的返修结果，跳过本轮等待");
            status.setText(Settings.label(aiKey) + " 返修已并行完成，直接用");
            ui.postDelayed(() -> { if (running) onStepAnswer(fastR); }, 150);
            return;
        }
        if (step.state == MeetingRunner.State.ANSWER_B
                && prefetchedB != null && step.prompt.equals(prefetchedFor)) {
            final String fast = prefetchedB;
            prefetchedB = null;
            android.util.Log.i("AI", "parallel: B 用预取结果，跳过本轮等待");
            status.setText(Settings.label(aiKey) + " 已并行完成，直接用");
            ui.postDelayed(() -> { if (running) onStepAnswer(fast); }, 150);
            return;
        }

        p.ask(step.prompt, new AiProvider.Cb() {
            @Override public void onProgress(String s) {
                progressLabel.setText(MeetingProgress.label(runner.turns().size(), step.state) + " · " + s);
            }
            @Override public void onStage(int stage) { }
            @Override public void onAnswer(String answer) {
                if (!running) return;
                onStepAnswer(answer);
            }
            @Override public void onNeedLogin() {
                /*
                 * ★ 2026-11-21：登录失效（典型：Kimi token 过期）也算"这家用不了"，
                 *   先试着换一家顶上；补不上才把会议停下等用户去登录。
                 *   实测：kimi token 过期时走的就是这条，原来会直接停掉整场。
                 */
                String why = "还没登录（token 失效），去「我的 → 打开对话页」登录后再来";
                if (substituteSeat(aiKey, why)) return;
                pendingStep = null;
                onSeatFailed(aiKey, why);
            }
            @Override public void onFail(String why) {
                retryOrFail(aiKey, ResponseGuard.Kind.NONE, why);
            }
            @Override public void onFail(ResponseGuard.Kind kind, String why) {
                retryOrFail(aiKey, kind, why);
            }
        });
    }

    /**
     * 一步的答案回来了（正常回调与"并行预取"共用这一条路，避免两套收尾逻辑走偏）。
     */
    private void onStepAnswer(String answer) {
        if (!running || runner == null) return;

        // ★ 2026-11-16 真机现场：豆包返回 93 字 / 0.2 秒，只是标题没有正文，
        //   却被当成有效答案收下，结论里只能写"B 没有可执行内容，没法照做"。
        //   这里在**收下之前**拦一道：只有"作答/返修"这一步才查，审判者与结论不查
        //   （它们的输出形态不同，用同一把尺子会误伤）。
        MeetingRunner.Step cur = pendingStep;
        if (cur != null && (cur.state == MeetingRunner.State.ANSWER_A
                || cur.state == MeetingRunner.State.ANSWER_B
                || cur.state == MeetingRunner.State.REVISE_A
                || cur.state == MeetingRunner.State.REVISE_B)
                && AnswerLint.isBodyless(answer)) {
            int chars = answer == null ? 0 : answer.replaceAll("\\s", "").length();

            // ★ 2026-11-16 真机纠错（用户："豆包没毛病，怎么判定的有毛病"）：
            //   第一次我把"过短"直接当失败 —— 结果豆包页面被回收后重建、答案**还没写完**
            //   只有 18 字就被判死。这是**把"没写完"误当成"没内容"**。
            //   正确做法：不判失败，也先不收下 —— 让它**继续读**，等写完。
            if (bodylessRetries < 3) {
                AiProvider p = providerFor(cur.provider);
                if (p != null && p.resumeReadAfterManualFix()) {
                    bodylessRetries++;
                    bodylessRetried = true;
                    android.util.Log.i("AI", "bodyless: " + cur.provider + " 只回 " + chars
                            + " 字，第 " + bodylessRetries + "/3 次继续读（不判失败）");
                    status.setText("答案还没写完 · 再等一会儿…");
                    progressLabel.setText("继续读 " + Settings.label(cur.provider) + " 的回答…");
                    return;
                }
            }
            // 已经重读过一次还是短：**照原样收下**，绝不判缺席（宁可让结论里写"B 内容偏少"）
            String raw = answer == null ? "" : answer.replaceAll("\\s+", " ").trim();
            android.util.Log.i("AI", "bodyless: " + cur.provider + " 重读 3 次后仍只有 " + chars
                    + " 字，收下 state=" + cur.state + " 原文=[" + raw.substring(0, Math.min(40, raw.length()))
                    + "]（这份不参与分数对比）");
            if (runner != null) runner.markDegenerate(cur.state);   // B4：会议级事实
            if (runner != null && meeting != null) {
                store.markDegenerate(meeting.id, cur.state.name());  // ★ B1：落盘，进程被杀也不丢
            }
        }

        pendingStep = null;
        retryCount = 0;
        // 这一家答上了（可能是手动重试成功）：重试配额回到满，后面别家出事还能再救一次
        manualRetries = 0;
        if (retrySeatBtn != null) retrySeatBtn.setVisibility(View.GONE);
        if (peekBtn != null) peekBtn.setVisibility(View.GONE);
        try {
            runner.complete(answer);
        } catch (IllegalStateException e) {
            finishMeeting("状态机异常：" + e.getMessage());
            return;
        }
        if (cur != null && cur.state == MeetingRunner.State.JUDGE && runner.verdict() != null) {
            JudgeVerdict v = runner.verdict();
            android.util.Log.i("AI", "judge: round=" + runner.round()
                    + " canFreeze=" + v.canFreeze()
                    + " reason=" + v.freezeFailureReason()
                    + " needsInfo=" + v.needsInfo()
                    + " askCount=" + v.questions().size()
                    + " hasScores=" + v.hasScores
                    + (v.hasScores ? (" judgeA=" + v.totalA() + " judgeB=" + v.totalB()) : "")
                    + " next=" + runner.state() + " stop=" + runner.stopReason());
        } else if (cur != null && cur.state == MeetingRunner.State.CONCLUDE) {
            android.util.Log.i("AI", "conclude done: len=" + (answer == null ? 0 : answer.length())
                    + " failures=" + runner.failures().size() + " stop=" + runner.stopReason());
            /**
             * ★ 2026-11-18 夜：**只测不改**的一致性信号（见 {@link ScoreConsistency}）。
             *
             * 起因：alpha40 两场同题实测，引擎两场都判 pref=B，
             *   但 B 场的结论写「主推 yuanbao」（低 2 分那家），且整张打分表没抄进结论。
             * ⇒ 「主推不稳」的真身是**模型不听话**，不是打分器漂。
             *
             * 这里只打日志：一致 `score-consistency: ok`，相反 `score-mismatch: ...`，
             * 认不出来**不报警**（unknown ≠ mismatch）。**结论一个字都不改。**
             */
            try {
                AnswerScorer.ScoreResult sa = AnswerScorer.score(runner.answerA());
                AnswerScorer.ScoreResult sb = AnswerScorer.score(runner.answerB());
                String claimed = ScoreConsistency.claimedSide(answer, meeting.seats[1], meeting.seats[2]);
                String bad = ScoreConsistency.check(sa.total(), sb.total(), claimed);
                if (bad != null) {
                    android.util.Log.i("AI", "score-mismatch: " + bad);
                } else {
                    android.util.Log.i("AI", "score-consistency: ok claimed=" + claimed
                            + " A=" + sa.total() + " B=" + sb.total());
                }
            } catch (Throwable t) {
                android.util.Log.i("AI", "score-consistency: 检测本身出错（不影响会议）: " + t);
            }
        }
        updateProgress(null);
        saveProgress();
        if (runner.awaitingInfo()) {
            // ★ 2026-11-11 真机：审判者要补充信息时没设 status，
            //   屏幕上还留着上一次那句"正在重试 XX…"，看起来像还在重试。
            status.setText("审判者要你补充信息，填完点「继续会议」");
            pauseForInfo();
            return;
        }
        runNextStep();
    }

    // ---------- 并发 A/B ----------

    /**
     * ★ 2026-11-12 用户要求："先做并发"。
     *
     * 为什么能并发：两个回答者拿的是**同一份题、同一段 prompt**（`MeetingPrompts.answer`），
     *   B 不看 A 的答案，所以谁先谁后无所谓。串行只是历史写法。
     * 只并发这一步：REVISE_A/REVISE_B 互相要对方的答案，**不能**并发。
     *
     * ⚠️ 风险：两个隐藏网页同时跑，低配平板内存更吃紧（今晚已见过一次渲染进程被系统回收）。
     *   所以留了开关，出问题直接改 false，不必回滚代码。
     */
    private static final boolean PARALLEL_AB = true;

    /** 预取到的 B 答案，以及它是针对哪份题答的（题变了就作废）。 */
    private String prefetchedB = null;
    private String prefetchedFor = null;

    /** 预取到的 B 返修结果，以及它对应的 prompt（换题/换裁定就作废）。 */
    private String prefetchedReviseB = null;
    private String prefetchedReviseFor = null;

    /** 在问 A 返修的同时，把 B 的返修也问出去（B 看到的是 A 返修前那一版）。 */
    private void prefetchReviseB() {
        // 同 prefetchAnswerB：直连家共用同一个 provider 实例，预取会和主路径抢 conn
        if (Settings.isDirect(this, meeting.seats[2])) {
            android.util.Log.i("AI", "parallel: " + meeting.seats[2] + " 是直连，跳过预取返修");
            return;
        }
        if (SeatSelection.sameAnswerFamily(meeting.seats)) {   // ★ 2026-11-24 用户拍板：禁止同家并行
            android.util.Log.i("AI", "parallel: A/B 同为 " + meeting.seats[1] + "，禁止同家并行，返修也串行");
            return;
        }
        if (!PARALLEL_AB || !running || runner == null) return;
        final String keyB = meeting.seats[2];
        if (keyB == null || keyB.isEmpty()) return;
        final String p = runner.reviseBPrompt();
        if (p == null || p.isEmpty()) return;
        prefetchedReviseB = null;
        prefetchedReviseFor = p;
        android.util.Log.i("AI", "parallel: 同时开问返修 " + keyB);
        providerFor(keyB).ask(p, new AiProvider.Cb() {
            @Override public void onProgress(String s) { }
            @Override public void onStage(int stage) { }
            @Override public void onAnswer(String answer) {
                if (!p.equals(prefetchedReviseFor)) return;
                prefetchedReviseB = answer;
                android.util.Log.i("AI", "parallel: 返修 " + keyB + " 已回来 " + answer.length() + " 字");
            }
            @Override public void onNeedLogin() {
                prefetchedReviseB = null;
                android.util.Log.i("AI", "parallel: 预取返修 " + keyB + " 需要登录");
            }
            @Override public void onFail(String why) {
                prefetchedReviseB = null;
                android.util.Log.i("AI", "parallel: 预取返修 " + keyB + " 失败 — " + why);
            }
            @Override public void onFail(ResponseGuard.Kind kind, String why) {
                prefetchedReviseB = null;
                android.util.Log.i("AI", "parallel: 预取返修 " + keyB + " 失败 kind=" + kind + " — " + why);
            }
        });
    }
    /** 在问 A 的同时，把 B 也问出去。同一个 prompt 才复用。 */
    private void prefetchAnswerB(final String promptText) {
        /*
         * ★ 2026-11-21 直连家不做预取。
         *   病根（2026-11-20 23:27 那场静默卡死 334 秒）：providerFor(key) 返回的是**同一个实例**，
         *   而 Direct*Provider 里只有一份 running 标志 + 一个 conn 字段 ——
         *   预取和主路径同时 ask，第二次会把第一次的连接覆盖掉，两边的结果互相搅乱，
         *   结果就是"重试明明拿到 1142 字，会议却什么都没收到"。
         *   直连本来就没有"页面热身"的收益，预取只带来并发风险 ⇒ 直连家一律不预取。
         */
        if (Settings.isDirect(this, meeting.seats[2])) {
            android.util.Log.i("AI", "parallel: " + meeting.seats[2] + " 是直连，跳过预取（避免共用实例并发）");
            return;
        }
        if (SeatSelection.sameAnswerFamily(meeting.seats)) {   // ★ 2026-11-24 用户拍板：禁止同家并行
            android.util.Log.i("AI", "parallel: A/B 同为 " + meeting.seats[1] + "，禁止同家并行，改串行");
            return;
        }
        if (!PARALLEL_AB || running == false || runner == null) return;
        final String keyB = meeting.seats[2];
        if (keyB == null || keyB.isEmpty()) return;
        prefetchedB = null;
        prefetchedFor = promptText;
        android.util.Log.i("AI", "parallel: 同时开问 " + keyB);
        providerFor(keyB).ask(promptText, new AiProvider.Cb() {
            @Override public void onProgress(String s) { }
            @Override public void onStage(int stage) { }
            @Override public void onAnswer(String answer) {
                if (!promptText.equals(prefetchedFor)) return;   // 题已经换了，作废
                prefetchedB = answer;
                android.util.Log.i("AI", "parallel: " + keyB + " 已回来 " + answer.length() + " 字");
            }
            @Override public void onNeedLogin() {
                prefetchedB = null;
                android.util.Log.i("AI", "parallel: 预取 " + keyB + " 需要登录");
            }
            @Override public void onFail(String why) {
                prefetchedB = null;
                android.util.Log.i("AI", "parallel: 预取 " + keyB + " 失败 — " + why);
            }
            @Override public void onFail(ResponseGuard.Kind kind, String why) {
                prefetchedB = null;
                android.util.Log.i("AI", "parallel: 预取 " + keyB + " 失败 kind=" + kind + " — " + why);
            }
        });
    }

    /**
     * 掉线/超时失败先自动重试一次。
     * 在进入 onSeatFailed 之前，用同一个 prompt 立刻重问一次（排除验证码/额度）。
     * 第二次仍然失败才进 onSeatFailed 暂停等用户或用已有材料收尾。
     */
    private void retryOrFail(final String aiKey, ResponseGuard.Kind kind, final String why) {
        if (!running || runner == null || pendingStep == null) {
            android.util.Log.i("AI", "retryOrFail ignored: ai=" + aiKey + " kind=" + kind
                    + " running=" + running + " hasRunner=" + (runner != null)
                    + " hasPending=" + (pendingStep != null));
            return;
        }

        // ① 要用户本人去处理的：验证码与额度不重试、不代判，直接报上去。
        if (kind == ResponseGuard.Kind.CAPTCHA || kind == ResponseGuard.Kind.QUOTA) {
            pinnedKey = aiKey;

            // ★ 2026-11-16 用户要求：验证码处理完要**接着读这一轮的输出**（他解得很快，内容已经生成了）。
            //   所以验证码这一类**不立刻判缺席**，而是把页面留着、超时预算重置，回到"继续读"。
            //   如果用户一直不处理，下一次超时仍会走正常失败流程，不会永久卡住。
            if (kind == ResponseGuard.Kind.CAPTCHA) {
                AiProvider p = providerFor(aiKey);
                boolean resumed = p != null && p.resumeReadAfterManualFix();
                if (resumed) {
                    int opens = captchaOpens.containsKey(aiKey) ? captchaOpens.get(aiKey) : 0;
                boolean first = opens == 0;
                boolean canOpen = opens < MAX_CAPTCHA_OPENS;
                    String label = Settings.label(aiKey);
                    // 两段话，别让用户对着"等你过完验证码"发呆 —— 他要知道现在该做什么、要不要点东西
                    status.setText(first
                            ? label + "要验证码 · 页面已经给你打开了，划完它会自己接着读（不用点按钮）"
                            : "还在等你划完 " + label + " 验证码 · 划完它自己接着读；3 分钟没划完才会跳过这一家");
                    progressLabel.setText(first ? "等你处理 " + label + " 的验证码…"
                            : "等待 " + label + " 的验证码（会自动重试）");
                    android.util.Log.i("AI", "captcha: " + aiKey + " 不判缺席，等待手动处理后继续读"
                            + " opens=" + opens + "/" + MAX_CAPTCHA_OPENS + " first=" + first
                            + " step=" + pendingStep.state);

                    /**
                     * ★ 2026-11-17 用户指出来的（原话："有验证码，为什么不给我跳那个验证入口？"）：
                     *
                     * 原来撞了验证码只把状态字改成"等你过完验证码"就干等 —— 用户既看不到验证码在哪，
                     * 也没有可点的地方；退避到 90 秒后还**默默放弃**这一家。
                     * 等于把一个"只有人能做"的动作，藏成了一件"看起来在自动处理"的事。
                     *
                     * 现在：一撞上就把人送过去 —— 直接打开那一家正在跑的网页（验证码就在上面），
                     * 同时把「查看页面」按钮亮出来，事后还能再点回来看。
                     */
                    lastFailedKey = aiKey;
                    if (peekBtn != null) {
                        peekBtn.setText("🔓 去处理 " + label + " 的验证码（点这里再打开那一页）");
                        peekBtn.setVisibility(View.VISIBLE);
                    }
                    // ★ 2026-11-19 B3-②：允许打开 2 次（第 1 次『来这里过验证码』；第 2 次『你划完了？我再看一眼』）
                    if (canOpen) {
                        captchaOpens.put(aiKey, opens + 1);
                        android.util.Log.i("AI", "captcha: 打开 " + aiKey + " 的页面（第 " + (opens + 1)
                                + "/" + MAX_CAPTCHA_OPENS + " 次）让用户处理 / 复核");
                        showSeatPage(aiKey);
                    } else {
                        android.util.Log.i("AI", "captcha: 不再自动打开 " + aiKey
                                + "（本场已打开 " + opens + " 次，上限 " + MAX_CAPTCHA_OPENS + "）");
                    }
                    return;
                } else {
                    android.util.Log.w("AI", "captcha: " + aiKey
                            + " resumeReadAfterManualFix=false (pNull=" + (p == null) + ")，转入失败处理");
                }
            }

            if (substituteSeat(aiKey, why)) return;
            pendingStep = null;
            onSeatFailed(aiKey, why);
            return;
        }

        // ★ 2026-11-16 用户 + 协作者共同确认的规则：**只救助突发异常，不救助真卡死**。
        //
        //   突发异常（渲染进程被回收 / 掉线 / 断网 / 发送失败）：立刻重试成功率很高，值得救一次；
        //   而"已经死扛了 100–120 秒没吐字"的，说明它真的卡住了 —— 再等一轮 120 秒只会更糟，
        //   那是把用户晾在 240 秒里（2026-11-15 实测过 186 秒，就是这个问题）。
        //
        //   判据见 RetryPolicy（抽成纯逻辑，可离线测：tools/RetryPolicyTest.java 27/27）。
        boolean worthRetry = RetryPolicy.worthRetrying(why);

        // ② 在进入 onSeatFailed 之前，先自动立刻重试一次（同一个 prompt）
        if (worthRetry && retryCount < MAX_RETRY) {
            retryCount++;
            android.util.Log.i("AI", "自动重试一次（突发）: " + aiKey + " — " + why);
            status.setText("正在重试 " + Settings.label(aiKey) + "…");
            progressLabel.setText("正在自动重试…");

            // 死掉的网页不能留着：从缓存踢掉，重试时 providerFor 会新建一个
            AiProvider old = providers.remove(aiKey);
            if (old != null) { try { old.cancel(); old.destroy(); } catch (Throwable ignored) { } }

            askStep(aiKey, pendingStep);
            return;
        }
        if (!worthRetry) {
            android.util.Log.i("AI", "不重试（" + (RetryPolicy.isHardTimeout(why) ? "真卡死，已耗满超时" : "非突发")
                    + "）: " + aiKey + " — " + why);
        }

        // ③ 重试用尽：审判者代判或进入 onSeatFailed 暂停
        if (substituteSeat(aiKey, why)) return;
        pendingStep = null;
        onSeatFailed(aiKey, why);
    }


    /**
     * 审判者重试用尽 → 交给 DeepSeek 代判。
     * 用户 2026-11-11 定的规矩：脏活累活让 ds 做，因为它是唯一能直连的，
     * 不依赖隐藏网页，也就不会被系统回收。"代判"会写进结论，不假装是原审判者。
     */
    /**
     * 某一家失败（拒答/掉线/超时）后**换一家顶上**，让会议继续。
     *
     * ★ 2026-11-21 用户要求：先做"停摆补位"再升 beta。
     *   现状：重试用尽就 onSeatFailed ⇒ 整场停在 SEAT_FAILED，用户体验很差
     *   （千问被行为风控拒答那次，一场会就废在第一站）。
     * 规则：
     *   · 最多换 {@link #MAX_SEAT_SUBSTITUTIONS} 次，防止无限换人；
     *   · 候选来自 Settings.ORDER 里 isReady 的家，且不能是刚失败那家；
     *   · **同时**改 meeting.seats 与 runner.config()，这样后续轮次也用新的人；
     *   · 换人后重问**同一步**（不推进状态机、不重发整场）。
     */
    private boolean substituteSeat(final String failedKey, final String why) {
        deadSeats.add(failedKey);          // 这家本场判死，别再选它
        if (seatSubstitutions >= MAX_SEAT_SUBSTITUTIONS) {
            android.util.Log.i("AI", "substitute: 已换过 " + seatSubstitutions + " 次，不再换");
            return false;
        }
        if (pendingStep == null) return false;

        java.util.Set<String> ready = new java.util.HashSet<>();
        for (String k : Settings.ORDER) {
            if (Settings.isReady(this, k) && !deadSeats.contains(k)) ready.add(k);
        }
        String sub = JudgeSubstitution.pick(failedKey, meeting.seats, ready);
        if (sub == null || sub.equals(failedKey)) return false;

        int seat = seatOf(pendingStep.state);
        seatSubstitutions++;
        meeting.seats[seat] = sub;
        store.updateSeats(meeting.id, meeting.seats);
        if (runner != null) {
            MeetingRunner.Config cfg = runner.config();
            switch (seat) {
                case 1: cfg.answererA = sub; break;
                case 2: cfg.answererB = sub; break;
                case 3: cfg.judge = sub; break;
                default: cfg.optimizer = sub; break;
            }
        }
        substituteWho = Settings.label(failedKey) + " 失败（" + why + "），由 "
                + Settings.label(sub) + " 顶上" + (seat == 3 ? "代判" : "");
        android.util.Log.i("AI", "substitute: " + failedKey + " → " + sub
                + " 座位=" + seat + " 第 " + seatSubstitutions + " 次");
        status.setText(substituteWho);
        progressLabel.setText(Settings.label(sub) + " 顶上中…");
        retryCount = 0;
        try { refreshAdapters(); } catch (Throwable ignored) { }

        AiProvider dead = providers.remove(failedKey);
        if (dead != null) { try { dead.cancel(); dead.destroy(); } catch (Throwable ignored) { } }
        askStep(sub, pendingStep);
        return true;
    }

    /** 某一状态该落回哪个座位索引（0 优化者 / 1 A / 2 B / 3 审判者）。 */
    private int seatOf(MeetingRunner.State s) {
        switch (s) {
            case ANSWER_A:
            case REVISE_A:
                return 1;
            case ANSWER_B:
            case REVISE_B:
                return 2;
            case JUDGE:
                return 3;
            default:
                return 0;
        }
    }

    private boolean substituteJudge(final String judgeKey, final String why) {
        if (judgeSubstituted) return false;

        java.util.Set<String> ready = new java.util.HashSet<>();
        for (String k : Settings.ORDER) if (Settings.isReady(this, k)) ready.add(k);
        String sub = JudgeSubstitution.pick(judgeKey, meeting.seats, ready);
        if (sub == null) return false;

        judgeSubstituted = true;
        substituteWho = Settings.label(judgeKey) + " 掉线（" + why + "），由 "
                + Settings.label(sub) + " 代判";
        status.setText(substituteWho);
        progressLabel.setText("审判者代判中…");
        retryCount = 0;                       // 代判自己也允许重试
        AiProvider dead = providers.remove(judgeKey);
        if (dead != null) { try { dead.cancel(); dead.destroy(); } catch (Throwable ignored) { } }
        askStep(sub, pendingStep);
        return true;
    }

    /**
     * 手动「重试读一次」：**只重新读，不重发问题**。
     *
     * 用户 2026-11-18："就不能来一个手动让人类点击『重试这一家』的按钮吗？我现在不是很相信自动挡。"
     * ⇒ 自动重试今晚确实误判过（验证码过了还一直判 CAPTCHA），必须给人类一个能自己按的出口。
     *
     * 语义边界（别把它做成"重发"）：
     *   · 重发会把同一个问题在页面上**问第二遍**，还可能触发新验证码 —— 帮倒忙。
     *   · 这里调 `resumeReadAfterManualFix()`：**从当前页重新开始轮询读答案**。
     *   · 真要重发（确实没发出去）用失败暂停时那颗「再试一次 X」，两者分工不同。
     */
    private void manualReread() {
        if (pendingStep == null || pendingStep.provider == null) {
            Toast.makeText(this, "现在没有正在等的那一家", Toast.LENGTH_SHORT).show();
            return;
        }
        String who = pendingStep.provider;
        AiProvider p = providerFor(who);
        boolean ok = p != null && p.resumeReadAfterManualFix();
        android.util.Log.i("AI", "manual-reread: " + who + " ok=" + ok);
        if (ok) {
            status.setText("手动重读 " + Settings.label(who) + " 的页面…");
            progressLabel.setText("重新读一次…");
            Toast.makeText(this, "已让它重新读一次（没有重发问题）", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "这一家现在无法重读（页面可能已失效，试试「查看页面」）", Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * 用户点「再试一次 X」：把状态机倒回失败的那一步，重新问一次。
     *
     * 三个"不许"：
     *   · **不许重新 next()** —— 状态机是靠 `retryFailedStep()` 倒回去的，走 next 会抛"还在等用户补充信息"
     *   · **不许超过 1 次** —— 否则会变成用户手点它二十次（{@link #MAX_MANUAL_RETRY}）
     *   · **不许留着旧的 provider** —— 失败那家往往页面已经死了，必须销毁重建，否则问出去也是空的
     */
    private void retryFailedSeat() {
        if (!running || runner == null) return;
        if (manualRetries >= MAX_MANUAL_RETRY) {
            Toast.makeText(this, "这一场已经手动重试过一次了", Toast.LENGTH_SHORT).show();
            if (retrySeatBtn != null) retrySeatBtn.setVisibility(View.GONE);
            return;
        }
        MeetingRunner.Step step = runner.retryFailedStep();
        if (step == null) {
            Toast.makeText(this, "现在没有可以重试的那一步", Toast.LENGTH_SHORT).show();
            if (retrySeatBtn != null) retrySeatBtn.setVisibility(View.GONE);
            return;
        }
        manualRetries++;
        if (retrySeatBtn != null) retrySeatBtn.setVisibility(View.GONE);
        if (infoBlock != null) infoBlock.setVisibility(View.GONE);

        String who = step.provider;
        android.util.Log.i("AI", "手动重试一次: " + who + " step=" + step.state);
        status.setText("再问一次 " + Settings.label(who) + "…");
        progressLabel.setText("重新问一次…");

        AiProvider dead = providers.remove(who);
        if (dead != null) { try { dead.cancel(); dead.destroy(); } catch (Throwable ignored) { } }

        pendingStep = step;
        retryCount = 0;
        askStep(who, step);
    }

    /**
     * ★ 2026-11-10 用户拍板：**一个座位失败不再毁掉整场会**。
     *   记下缺了谁，用已有材料继续出结论；一条答案都没有时才真的结束。
     */
    private void onSeatFailed(String aiKey, String why) {
        if (!running || runner == null) return;
        lastFailedKey = aiKey;
        if (peekBtn != null) {
            peekBtn.setText("查看 " + Settings.label(aiKey) + " 的页面（验证码 / 登录 / 报错都在这）");
            peekBtn.setVisibility(View.VISIBLE);
        }
        runner.failStep(why);
        android.util.Log.i("AI", "seatFailed: ai=" + aiKey + " state=" + runner.state()
                + " canRetry=" + runner.canRetryFailedStep()
                + " failures=" + runner.failures().size() + " why=" + why);
        saveProgress();
        // 「再试一次 豆包」：只有失败暂停、且状态机还能倒回那一步时才出现
        if (retrySeatBtn != null) {
            boolean can = runner.canRetryFailedStep() && manualRetries < MAX_MANUAL_RETRY;
            retrySeatBtn.setText("再试一次 " + Settings.label(aiKey) + "（不成就用其余材料收尾）");
            retrySeatBtn.setVisibility(can ? View.VISIBLE : View.GONE);
        }
        if (runner.awaitingInfo()) {
            // ★ 失败后有材料：先停一下问一句（用户 2026-11-10：这一格原本是空的）。
            //   ⚠️ 这里不能再调 runNextStep()：状态机正停在 AWAIT_INFO，next() 会抛异常
            //   ⇒ 会议被"状态机异常"中止（实测 15:37 就撞了）。
            status.setText("有一家没答上（" + Settings.label(aiKey) + "），补一句或直接继续");
            pauseForInfo();
            return;
        }
        if (runner.canConclude()) {
            status.setText("有一家没答上（" + Settings.label(aiKey) + "），用已有材料继续");
            runNextStep();
        } else {
            finishMeeting(null);
        }
    }

    /**
     * 会议进行中定时压软键盘。
     * 2026-11-14 用户报："问豆包的时候输入法键盘还是会突然弹出来几下"。
     * 隐藏 WebView 是可聚焦的（不聚焦的话 document.hasFocus() 为假、页面同步会降级），
     * 页面里的 input 一拿到焦点，个别 ROM 就会顶一下键盘；KeyboardlessWebView 挡住了大部分，
     * 但豆包的 tiptap 还是会漏。
     * ⇒ 会议跑着的时候每 400ms 压一次；**用户自己在补充框里打字时不压**。
     */
    private final Runnable imeGuard = new Runnable() {
        @Override public void run() {
            try {
                if (running && (infoBox == null || !infoBox.isFocused())) {
                    android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager)
                            getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        View root = getWindow().getDecorView();
                        if (root != null) imm.hideSoftInputFromWindow(root.getWindowToken(), 0);
                    }
                }
            } catch (Throwable ignored) { }
            // ★ 2026-11-16：400ms 的间隔会让键盘"闪一下"被看见；压到 120ms。
            ui.postDelayed(this, 120);
        }
    };
    /** 立刻收键盘（守卫之外的一次主动调用）。 */
    private void hideSoftInput() {
        try {
            android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager)
                    getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            View root = getWindow().getDecorView();
            if (imm != null && root != null) imm.hideSoftInputFromWindow(root.getWindowToken(), 0);
        } catch (Throwable ignored) { }
    }
    /** 会议停下等用户补充：亮出方框，底部按钮变「继续会议」。 */
    /**
     * 会议进行中：让这个窗口**根本不要输入法**。
     *
     * 2026-11-15 用户："就算这样，他也是先弹出来才能收掉的吧，这咋办" ——
     * 定时压键盘只能把"弹"压成"闪"，消不掉。FLAG_ALT_FOCUSABLE_IM 是系统给的开关：
     * 带上它，这个窗口里的任何 View（包括隐藏 WebView 里被 JS 聚焦的输入框）都拉不起软键盘。
     * 用户要打字时（pauseForInfo）必须去掉，否则连他也不给弹。
     */
    /**
     * 会议期间把窗口的软输入模式钉死（与 FLAG_ALT_FOCUSABLE_IM 双保险）。
     * 2026-11-16：用户在"回答者A"那步又看到键盘 —— 只靠 flag 在华为上不够。
     */
    private void pinSoftInputHidden(boolean on) {
        try {
            getWindow().setSoftInputMode(on
                    ? android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                    : android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        } catch (Throwable ignored) { }
    }
    private void imeHardOff(boolean on) {
        try {
            pinSoftInputHidden(on);
            // ★ 2026-11-16 第三次尝试：用户在"回答者A 答到 1400 字时狂跳三下"。
            //   只加 ALT_FOCUSABLE_IM + 断输入连接 + View 不可聚焦，华为仍然弹 —— 它认的是**窗口**。
            //   所以连 FLAG_NOT_FOCUSABLE 一起上：这个窗口在会议期间不接受输入焦点，
            //   Chromium 替页面请求显示输入法时就没有可依附的焦点窗口。
            //   停止时一起清掉，否则用户自己打字也弹不出来。
            int f = on
                    ? (android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
                       | android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
                    : android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
            if (on) getWindow().addFlags(f);
            else {
                getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
                        | android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            }
        } catch (Throwable ignored) { }
    }
    /** 追问/暂停等补充的超时定时器（2026-11-22：人不在就让会议自己往下走，别永久挂着）。 */
    private final Runnable infoWaitRunnable = new Runnable() {
        @Override public void run() {
            if (runner == null || !runner.awaitingInfo()) return;
            String typed = infoBox == null ? "" : infoBox.getText().toString().trim();
            android.util.Log.i("AI", "info-wait: 3 分钟没填（typed=" + typed.length() + " 字）");
            if (runner.skipInfoPause()) {
                lastQuestions = "";                 // 这轮没答，不写历史
                infoBox.setText("");
                runNextStep();
            }
        }
    };

    private void pauseForInfo() {
        UiTheme.setMeetingLocked(true);
        imeHardOff(false);   // 要用户打字了：把输入法还给他
        infoBlock.setVisibility(View.VISIBLE);
        infoBlock.setBackground(PixelArt.pixelCard(this, theme, theme.softTint(theme.warn),
                theme.warn, theme.warn));
        infoQuestions.setVisibility(View.VISIBLE);   // 新一轮又把输入区亮出来（历史行不动）
        infoBox.setVisibility(View.VISIBLE);
        infoHint.setVisibility(View.VISIBLE);
        infoBox.setEnabled(true);          // 只有这一轮真的需要你填，才允许打字
        infoBox.setFocusable(true);
        infoBox.setFocusableInTouchMode(true);
        java.util.List<String> qs = runner.askUser();
        if (qs.isEmpty() && !runner.failures().isEmpty()) {
            // 座位挂了：不是审判者要问，而是"缺了一家，你补一句也许能补上关键事实"
            String f = runner.failures().get(0);
            int cut = f.indexOf('：');
            String who = cut > 0 ? f.substring(0, cut) : f;
            infoQuestions.setText("有一家没答上（" + who + "）。"
                    + "跟这道题有关的、只有你知道的事实（型号、用了几年、具体什么现象），写在这里，我会把它带进结论；不写就直接出结论。");
        } else if (qs.isEmpty()) {
            infoQuestions.setText("审判者觉得还缺一点信息，你知道就补一句。");
        } else {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < qs.size(); i++) sb.append(i + 1).append(". ").append(qs.get(i)).append('\n');
            infoQuestions.setText(sb.toString().trim());
        }
        infoHint.setText("填完点下面的「继续会议」。不填也能继续，但补了会多跑一轮、方案更具体。");
        lastQuestions = infoQuestions.getText().toString();   // 这一轮的问题，答完写进历史
        startBtn.setEnabled(true);
        startBtn.setText("继续会议");
        UiComponents.styleAmberButton(startBtn, this, theme);
        progressLabel.setText("已暂停 · 等你补充信息（3 分钟不填就自行收尾）");
        progressLabel.setTextColor(theme.warn);
        ui.removeCallbacks(infoWaitRunnable);
        ui.postDelayed(infoWaitRunnable, 3 * 60 * 1000L);
        refreshSeatAvatars(null);
    }

    /** 用户点了「继续会议」：只把**当前这一格**交给状态机，历史留在界面上。 */
    private void resumeMeeting() {
        if (runner == null || !runner.awaitingInfo()) return;
        String t = infoBox.getText().toString().trim();
        if (!t.isEmpty()) {
            addHistoryRow(lastQuestions, t);
            String entry = "【第 " + (infoHistory.getChildCount()) + " 次补充】\n"
                    + (lastQuestions.isEmpty() ? "" : "问：" + lastQuestions.replace('\n', ' ') + "\n")
                    + "答：" + t;
            meeting.supplement = meeting.supplement == null || meeting.supplement.isEmpty()
                    ? entry : meeting.supplement + "\n\n" + entry;
            store.updateSupplement(meeting.id, meeting.supplement);
        }
        ui.removeCallbacks(infoWaitRunnable);   // 用户回来了，撤掉超时
        runner.supplyInfo(t);          // ★ 只发本轮，历史不再重发
        infoBox.setText("");           // 清空，下一轮从空框开始
        // ★ 2026-11-14 用户反馈："把历史补充信息也给删掉了"。
        //   所以只收"当前这一轮的输入区"，**历史记录行必须留着** —— 那是他答过什么的凭据。
        infoBlock.setBackground(PixelArt.pixelCard(this, theme, theme.surface,
                theme.borderStrong(), theme.warn));
        infoQuestions.setVisibility(View.GONE);
        infoBox.setVisibility(View.GONE);
        infoHint.setVisibility(View.GONE);
        infoBox.setEnabled(false);         // 交完立刻重新封上
        infoBox.setFocusable(false);
        // ★ 2026-11-25 4003：没填过任何补充时，把整块 AWAIT_INFO 外框一起收起，不留空壳
        if (infoHistory == null || infoHistory.getChildCount() == 0) {
            infoBlock.setVisibility(View.GONE);
        }
        draftSupplement = "";
        saveProgress();
        infoHint.setText(t.isEmpty() ? "没补充，会议按原规则继续。" : "已记下，会议继续。");
        startBtn.setEnabled(false);
        startBtn.setText("会议进行中…");
        UiComponents.stylePrimaryButton(startBtn, this, theme);
        progressLabel.setTextColor(theme.textMuted);
        running = true;
        UiTheme.setMeetingLocked(true);
        imeHardOff(true);   // 会议进行中：窗口不要输入法
        refreshSeatAvatars(pendingStep);
        runNextStep();
    }

    /** 从 meeting.supplement 里把历史逐条重建（格式见 resumeMeeting 里写的 "【第 N 次补充】"）。 */
    private void rebuildHistory() {
        if (infoHistory == null || meeting.supplement == null || meeting.supplement.trim().isEmpty()) return;
        boolean any = false;
        for (String chunk : meeting.supplement.split("【第 ")) {
            if (chunk.trim().isEmpty()) continue;
            String q = "", ans = "";
            for (String line : chunk.split("\n")) {
                String s = line.trim();
                if (s.startsWith("问：")) q = s.substring(2).trim();
                else if (s.startsWith("答：")) ans = s.substring(2).trim();
            }
            if (!ans.isEmpty()) { addHistoryRow(q, ans); any = true; }
        }
        // 兼容 1.00 之前的存档：那时 supplement 就是一整坨（没有轮次标记），
        // 原样当成"第 1 次补充"，别让它凭空消失。
        if (!any) addHistoryRow("（旧格式存档，未分轮）", meeting.supplement.trim());
    }

    /** 往历史区加一条只读记录：问 + 答。 */
    private void addHistoryRow(String question, String answer) {
        if (infoHistory == null) return;
        TextView tv = new TextView(this);
        StringBuilder sb = new StringBuilder();
        int n = infoHistory.getChildCount() + 1;
        sb.append("▸ 第 ").append(n).append(" 次补充\n");
        if (question != null && !question.trim().isEmpty()) {
            sb.append("问：").append(question.trim().replace('\n', '；')).append('\n');
        }
        sb.append("答：").append(answer.trim());
        tv.setText(sb.toString());
        tv.setTextSize(theme.metaSize + 0.5f);
        tv.setLineSpacing(dp(2), 1.18f);
        tv.setTextColor(theme.textSecondary());
        UiTheme.applyTypeface(tv, theme, false);
        tv.setBackground(UiDrawables.accentLeftCard(this, theme, theme.inset(), theme.accentAlt));
        tv.setPadding(dp(10), dp(theme.spaceSm), dp(10), dp(theme.spaceSm));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(theme.spaceSm));
        infoHistory.addView(tv, lp);
    }

    /**
     * 把 AI 的输出渲染出来：**表格用真正的表格控件**，不再是一堆竖线。
     * 依据 RichText.parse 切出的片段：文字段 → TextView，表格段 → TableLayout。
     */
    private void showRich(String text, String colorHex) {
        if (outputBox == null) return;
        outputBox.removeAllViews();
        int color = UiTheme.resolveSafeColor(colorHex, theme);
        java.util.List<RichText.Segment> segs = RichText.parse(text == null ? "" : text);
        if (segs.isEmpty()) segs = java.util.Collections.singletonList(RichText.parse(" ").get(0));
        for (RichText.Segment s : segs) {
            if (!s.table) {
                TextView tv = new TextView(this);
                tv.setText(RichText.plain(s.text));
                tv.setTextSize(theme.bodySize);
                tv.setTextColor(color);
                UiTheme.applyTypeface(tv, theme, false);
                tv.setTextIsSelectable(true);          // 结论可以直接复制
                tv.setLineSpacing(dp(Math.max(2, theme.lineSpacing)), 1.24f);
                outputBox.addView(tv, new LinearLayout.LayoutParams(-1, -2));
            } else {
                outputBox.addView(buildTable(s), new LinearLayout.LayoutParams(-1, -2));
            }
        }
    }

    /** 用 TableLayout 画一张跟随当前皮肤快照的高可读表格。 */
    private android.view.View buildTable(RichText.Segment s) {
        return UiComponents.buildRichTable(this, theme, s);
    }

    private void updateProgress(MeetingRunner.Step step) {
        if (runner == null) return;
        int finished = runner.turns().size();
        boolean done = runner.state() == MeetingRunner.State.DONE;
        int pct = MeetingProgress.percent(finished, 2, done);
        progressBar.setProgress(pct);
        if (step != null) {
            progressLabel.setText(MeetingProgress.label(finished, step.state) + " · " + pct + "%");
        } else {
            progressLabel.setText("已完成 " + finished + " 步 · " + pct + "%");
        }
        // 「重试读一次」：有在等的那一家时给人一个手动出口；跑完/没在等就收起来
        if (retryReadBtn != null) {
            boolean waiting = running && pendingStep != null
                    && runner.state() != MeetingRunner.State.DONE
                    && runner.state() != MeetingRunner.State.CONCLUDE;
            retryReadBtn.setVisibility(waiting ? View.VISIBLE : View.GONE);
            if (waiting) retryReadBtn.setText("重试读一次 " + Settings.label(pendingStep.provider));
        }
    }

    /**
     * 会结束了就把隐藏网页全部销毁。
     * 四个 WebView 是内存大头，跑完还留着只会被系统回收 —— 那正是第一刀要防的事故。
     * 下次再开（或点「重新开始」）时 providerFor 会重新建。
     */
    private void releaseWebViews() {
        // ★ 2026-11-11 复核：会结束时如果「查看」那层还亮着，下面的 WebView 会被 destroy，
        //   用户眼前那页变空白；再点「关闭」还会把已销毁的 WebView 塞回宿主里。
        //   先收层、丢掉引用，再销毁。
        if (shownWeb != null) {
            android.view.ViewParent parent = shownWeb.getParent();
            if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(shownWeb);
            shownWeb = null;
        }
        if (pageOverlay != null) pageOverlay.setVisibility(View.GONE);
        for (java.util.Map.Entry<String, AiProvider> e : new java.util.ArrayList<>(providers.entrySet())) {
            // ★ 2026-11-12：钉住的那家（验证码/额度没过的）**不销毁** ——
            //   它的网页就是用户要进去过验证的那一页，销毁等于把界面抹掉。
            if (pinnedKey != null && pinnedKey.equals(e.getKey())) {
                android.util.Log.i("AI", "keep " + pinnedKey + " alive（等用户过验证）");
                continue;
            }
            try { e.getValue().cancel(); e.getValue().destroy(); } catch (Throwable ignored) { }
            providers.remove(e.getKey());
        }
    }

    /** error 为空 = 正常结束 */
    private void finishMeeting(String error) {
        running = false;
        UiTheme.setMeetingLocked(false);
        imeHardOff(false);   // 会议结束：把窗口焦点和输入法还给用户
        ui.removeCallbacks(infoWaitRunnable);
        // ★ 2026-11-25 4003：会议结束收起补充信息输入区；若无历史补充则隐藏整块 AWAIT_INFO，避免残留在已结束页面
        if (infoBlock != null) {
            infoBlock.setBackground(PixelArt.pixelCard(this, theme, theme.surface,
                    theme.borderStrong(), theme.warn));
            if (infoQuestions != null) infoQuestions.setVisibility(View.GONE);
            if (infoBox != null) {
                infoBox.setVisibility(View.GONE);
                infoBox.setEnabled(false);
                infoBox.setFocusable(false);
            }
            if (infoHint != null) infoHint.setVisibility(View.GONE);
            boolean hasHistory = (meeting != null && meeting.supplement != null
                    && !meeting.supplement.trim().isEmpty())
                    || (infoHistory != null && infoHistory.getChildCount() > 0);
            infoBlock.setVisibility(hasHistory ? View.VISIBLE : View.GONE);
        }
        prefetchedB = null;
        prefetchedFor = null;
        prefetchedReviseB = null;
        prefetchedReviseFor = null;
        android.util.Log.i("AI", "meeting finish: error=" + (error == null ? "none" : error)
                + " stop=" + (runner == null ? "null" : runner.stopReason())
                + " turns=" + (runner == null ? 0 : runner.turns().size())
                + " failures=" + (runner == null ? 0 : runner.failures().size()));
        releaseWebViews();
        startBtn.setEnabled(true);
        startBtn.setText("重新开始");
        UiComponents.stylePrimaryButton(startBtn, this, theme);
        progressBar.setProgress(error == null ? 100 : progressBar.getProgress());

        if (error != null) {
            progressLabel.setText("已中止");
            progressLabel.setTextColor(theme.err);
            status.setText("✕ 会议已中止");
            status.setTextColor(theme.err);
            status.setBackground(UiDrawables.pill(this, theme, theme.softTint(theme.err),
                    UiDrawables.withAlpha(theme.err, 150)));
            showRich("会议中止：" + error, SkinPack.toHex(theme.err));
            refreshSeatAvatars(null);
            return;
        }

        String conclusion = runner == null ? "" : runner.conclusion();
        String why = runner == null ? "" : MeetingProgress.stopText(runner.stopReason());
        if (conclusion == null || conclusion.trim().isEmpty()) {
            // ★ 2026-11-11 真机：一条答案都没有时，界面出现
            //   「会议结束了，但没拿到结论」+「用已有材料出结论」自相矛盾 —— 其实没材料。
            why = "材料不够，这次没有出结论";
            StringBuilder sb = new StringBuilder("会议结束了，但没拿到结论。");
            if (runner != null && !runner.failures().isEmpty()) {
                sb.append("\n\n没拿到回答的座位：");
                for (String f : runner.failures()) sb.append("\n· ").append(f);
            }
            conclusion = sb.toString();
        } else {
            // 归属订正只对"确实有结论"的文本做 —— 空结论时它会塞一句没头没脑的话，
            // 把上面「没拿到结论」的兜底盖掉（实测 2026-11-10 15:18）。
            conclusion = runner == null ? conclusion : runner.decorateConclusion(conclusion);
        }
        // ★ 2026-11-13：缺座位要在**第一行**就喊出来。
        //   之前只在末尾第 ⑤ 条提一句"缺 XX 的意见"，用户差点没看见，
        //   而缺人时结论的可靠性是实打实下降的 —— 这属于必须前置的信息。
        if (runner != null && !runner.failures().isEmpty()) {
            StringBuilder who = new StringBuilder();
            for (String f : runner.failures()) {
                int cut = f.indexOf('：');
                if (who.length() > 0) who.append("、");
                who.append(cut > 0 ? f.substring(0, cut) : f);
            }
            int seated = Math.max(0, 4 - runner.failures().size());
            conclusion = "⚠️ 本场只有 " + seated + " 家参与（缺 " + who + "），可靠性低于四家齐全。\n\n" + conclusion;
        }
        /**
         * ★ 2026-11-18 夜 · 第 2 步：**引擎把裁定写进正文**（不经模型的手）。
         *
         * 依据（三场同题同座实测，alpha40/41）：分差全是 1–2 分，方向还会翻
         * （A 场豆包高 1、B 场豆包高 2、C 场元宝高 1），而且 B 场结论写的主推
         * **低于引擎判定 2 分**。⇒ 结论靠模型抄不可靠，必须由引擎钉一句。
         *
         * 两级规则（用户 2026-11-18 拍板"就这样，别钻牛角尖"）：
         *   · 分差 ≥ 3：强裁——「主推 X，若下文与此不符，以本行为准」
         *   · 分差 ≤ 2：**明说两套都能用**——别再假装有唯一正解
         *   · 有一家没答上：不评（单方分数没有比较意义）
         */
        try {
            AnswerScorer.ScoreResult sa = AnswerScorer.score(runner.answerA());
            AnswerScorer.ScoreResult sb = AnswerScorer.score(runner.answerB());
            boolean bothHaveAnswer = !runner.answerA().trim().isEmpty() && !runner.answerB().trim().isEmpty();
            if (bothHaveAnswer) {
                int ta = sa.total(), tb = sb.total();
                int diff = Math.abs(ta - tb);
                /*
                 * ★ 2026-11-19 真机撞出来的（圆桌 13 冲刺场）：
                 *   元宝页面还没写完就被读成 21 字，收下 → 打分 0/20，
                 *   引擎于是给出「主推豆包（多 16 分）」的**强裁** ——
                 *   拿坏数据下硬结论，这比显示错误严重得多。
                 *   所以：**有一家收下的是残答，就不比分数、不写裁定头**，
                 *   并在结论里写清是谁、为什么。宁可说"这场比不出高下"。
                 */
                android.util.Log.i("AI", "gate: degenerate=" + (runner == null ? "null" : runner.degenerateSteps()));
                boolean answerDegenerate = runner != null && runner.hasDegenerateAnswer();
                if (answerDegenerate) {
                    android.util.Log.i("AI", "engine-verdict: skipped（有残答=" + (runner == null ? "" : runner.degenerateSteps())
                            + "），不写裁定头 A=" + ta + " B=" + tb);
                    conclusion = "【说明】这一场有一家（或两家）的回答没读完整，**分数不可比**，"
                            + "所以不给「主推」。打分仅作参考：A=" + ta + "、B=" + tb + "（满分 20）。\n\n"
                            + conclusion;
                } else {
                String headText = EngineVerdict.head(
                        Settings.label(meeting.seats[1]), Settings.label(meeting.seats[2]), ta, tb, true);
                if (headText != null) conclusion = headText + "\n\n" + conclusion;
                android.util.Log.i("AI", "engine-verdict: diff=" + diff + " A=" + ta + " B=" + tb
                        + " tier=" + (diff >= EngineVerdict.STRONG_DIFF ? "strong" : (diff == 0 ? "tie" : "close")));
                }            }
        } catch (Throwable t) {
            android.util.Log.i("AI", "engine-verdict: 生成失败（不影响会议）: " + t);
        }

        String shown = conclusion + "\n\n—— " + why
                + "\n共 " + (runner == null ? 0 : runner.turns().size()) + " 次发言";
        if (!substituteWho.isEmpty()) shown += "\n（" + substituteWho + "）";
        progressLabel.setText(why + " · 100%");
        progressLabel.setTextColor(theme.ok);
        boolean gotVerdict = runner != null && runner.conclusion() != null
                && !runner.conclusion().trim().isEmpty();
        status.setText(gotVerdict ? "● 会议已完成 · 已出结论" : "○ 会议已结束 · 未拿到结论");
        status.setTextColor(gotVerdict ? theme.ok : theme.warn);
        status.setBackground(UiDrawables.pill(this, theme,
                theme.softTint(gotVerdict ? theme.ok : theme.warn),
                UiDrawables.withAlpha(gotVerdict ? theme.ok : theme.warn, 150)));
        showRich(shown, SkinPack.toHex(theme.textBody()));
        store.updateResult(meeting.id, shown);
        meeting.result = shown;
        // 2026-11-29（B4 圆桌账单）：把本场各家的被问次数记下来——用户关心 DS 额度与补位
        try {
            if (runner != null) {
                java.util.Map<String, Integer> cnt = new java.util.LinkedHashMap<>();
                for (MeetingRunner.Turn t : runner.turns()) {
                    String k = t.provider == null ? "?" : t.provider;
                    cnt.put(k, cnt.containsKey(k) ? cnt.get(k) + 1 : 1);
                }
                StringBuilder bill = new StringBuilder();
                for (java.util.Map.Entry<String, Integer> e2 : cnt.entrySet()) {
                    if (bill.length() > 0) bill.append(';');
                    bill.append(e2.getKey()).append('=').append(e2.getValue());
                }
                if (seatSubstitutions > 0) {
                    if (bill.length() > 0) bill.append(';');
                    bill.append("sub=").append(seatSubstitutions);
                }
                store.updateBill(meeting.id, bill.toString());
                meeting.bill = bill.toString();
            }
        } catch (Throwable ignored) { }
        // 会跑完了：存档作废，下次进来是「开始会议」不是「继续上次的会」
        meeting.progress = "";
        store.updateProgress(meeting.id, "");
        // 补充信息也落盘：下次进来还看得见（用户要求"方框不消失"）
        // ★ 2026-11-12：不再用输入框覆盖 supplement —— 它现在存的是逐轮历史。
        //   输入框里若还有没交上去的草稿，也不该顶掉已经记下的内容。
        store.updateSupplement(meeting.id, meeting.supplement);
        refreshSeatAvatars(null);
    }

    private void refreshStatus() {
        int chosen = 0;
        for (String s : meeting.seats) if (s != null && !s.isEmpty()) chosen++;
        if (SeatSelection.complete(meeting.seats)) {
            status.setText("● 四个座位已选好，可以开始了");
            status.setTextColor(theme.ok);
            status.setBackground(UiDrawables.pill(this, theme, theme.softTint(theme.ok),
                    UiDrawables.withAlpha(theme.ok, 150)));
        } else {
            status.setText("○ 还差 " + (4 - chosen) + " 个座位");
            status.setTextColor(theme.textMuted);
            status.setBackground(UiDrawables.pill(this, theme, theme.surface, theme.border));
        }
    }

    /**
     * ★ 2026-11-11 复核：查看层全屏盖在上面，用户过完验证码习惯性按返回 ——
     *   默认行为会把整个会议页关掉（数据不丢，但观感像"一按返回全没了"）。
     *   层开着时，返回键先收层。
     */
    @Override public void onBackPressed() {
        if (pageOverlay != null && pageOverlay.getVisibility() == View.VISIBLE) {
            hideSeatPage();
            return;
        }
        super.onBackPressed();
    }

    @Override protected void onDestroy() {
        running = false;
        UiTheme.setMeetingLocked(false);
        pendingStep = null;
        if (shownWeb != null) {
            android.view.ViewParent parent = shownWeb.getParent();
            if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(shownWeb);
            shownWeb = null;
        }
        ui.removeCallbacksAndMessages(null);   // 别让 20 秒后的重试打到已销毁的页面上
        for (AiProvider p : providers.values()) {
            try { p.cancel(); p.destroy(); } catch (Throwable ignored) { }
        }
        providers.clear();
        try { ui.removeCallbacks(imeGuard); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private class SeatAdapter extends BaseAdapter {
        private final int seat;
        SeatAdapter(int seat) { this.seat = seat; }

        @Override public int getCount() { return keys.size() + 1; }
        @Override public Object getItem(int position) { return position == 0 ? "请选择" : keys.get(position - 1); }
        @Override public long getItemId(int position) { return position; }

        int indexOf(String key) {
            if (key == null || key.isEmpty()) return 0;
            int i = keys.indexOf(key);
            return i < 0 ? 0 : i + 1;
        }

        @Override public boolean isEnabled(int position) {
            if (position == 0) return true;
            String key = keys.get(position - 1);
            return key.equals(meeting.seats[seat]) || SeatSelection.available(key, seat, meeting.seats);
        }

        @Override public View getView(int position, View convert, ViewGroup parent) {
            return text(position, theme.monoSize + 0.5f, false);
        }

        @Override public View getDropDownView(int position, View convert, ViewGroup parent) {
            return text(position, theme.bodySize, true);
        }

        private View text(int position, float size, boolean dropdown) {
            TextView t = new TextView(CircleDetailActivity.this);
            boolean enabled = isEnabled(position);
            String label = position == 0 ? "请选择" : Settings.label(keys.get(position - 1));
            t.setText(label);
            boolean compactLong = !dropdown && label.length() > 6;
            t.setTextSize(compactLong ? Math.max(9.5f, size - 2.5f) : size);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setPadding(dp(compactLong ? 6 : 10), dp(dropdown ? 12 : 8),
                    dp(dropdown ? 12 : (compactLong ? 18 : 24)), dp(dropdown ? 12 : 8));
            if (dropdown) {
                t.setBackgroundColor(theme.surfaceAlt);
            }
            if (!enabled) {
                t.setTextColor(theme.textDim);
            } else if (position == 0) {
                t.setTextColor(theme.textMuted);
            } else {
                t.setTextColor(theme.text);
                UiTheme.applyTypeface(t, theme, true);
            }
            t.setEnabled(enabled);
            return t;
        }
    }
}
