// [改动] 任务1：加了 maxInfoPauses
package com.ryuulee.memowhale;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 圆桌会议执行器：每次只向调用方要"下一步该问谁、问什么"。
 * 调用方拿到网页回答后，用 complete(text) 交回来。它本身不联网、不依赖 Android。
 *
 * 关键原则：
 * - 冻结由引擎判（JudgeVerdict.canFreeze），不交给优化者决定。
 * - 返修Prompt不依赖"网页还记得上一版"，每一步所需材料都显式给出。
 * - 每一次发言都保存 sent + text，满足透明可查。
 */
public final class MeetingRunner {

    public enum State {
        OPTIMIZE, ANSWER_A, ANSWER_B, JUDGE,
        /** 审判者说"需要用户补一句"，会议停在这里等用户填。暂停时间不计入时间墙。 */
        AWAIT_INFO,
    /** 到了标准轮次、出结论前先问一句「信息够不够」（2026-11-21） */
    INFO_PROBE,
        REWRITE, REVISE_A, REVISE_B,
        CONCLUDE, ACCEPT, DONE
    }

    public enum StopReason { RUNNING, PASSED, ROUND_LIMIT, TIME_LIMIT, STAGNANT, SEAT_FAILED }

    public interface Clock { long now(); }

    public static final class Config {
        // 用字符串而不是 Providers 常量：这个类必须能脱离 Android 编译测试。
        /**
         * 允许同一家兼多个位置（默认 false）。
         * ★ 2026-11-21 用户拍板：千问被行为风控拒答后撤掉，只剩三家凑不齐四个不同的人。
         *   打开后 MeetingRunner 会在日志里记「同源评审已允许」，因为这家可能审到自己写的内容。
         */
        /**
         * 允许同一家 AI 兼两个座位。★ 2026-11-23 起**默认 true**：
         *   ① 用户拍板 DS 兼优化者 + 审判者、豆包/GLM 当 A/B（三家凑四席必然重复）；
         *   ② App 侧 CircleDetailActivity:692 本来就把它置 true，默认值只是测试路径的差异，
         *      留着 false 会让『默认配置』和『真实运行』两套行为，害测试跑不到的失败（今晚就是）。
         * 显式置 false 时仍会拦（MeetingRunnerTest 的负控制已改成显式置 false）。
         */
        public boolean allowDuplicateSeats = false;   // App 侧 CircleDetailActivity:692 会置 true；默认保持 false 是安全阀

        /**
         * 出结论前先问一句「信息够不够」（2026-11-21 用户定的规则）。
         * 默认 **false**：单测走老路径；App 的 buildConfig 里打开。
         */
        public boolean infoProbe = false;

        public String optimizer = "yuanbao";   // 2026-11-24 与 SeatSelection.defaults() 对齐（四家齐全）
        // ⚠️ 这四个字段**运行时会被 meeting.seats 覆盖**（CircleDetailActivity:687 起），
        //    真正生效的排班在 SeatSelection.defaults()（新会议初值）。这里的值只给「没有配置时」
        //    与测试当固定装置用（MeetingRunnerTest.config() 直接吃它们）——别拿它们当产品现状。
        public String answererA = "doubao";
        public String answererB = "glm";
        public String judge = "deepseek";
        /**
         * 第一轮审判用谁。★ 2026-11-15 用户要求提速：GLM 一次审判约 90 秒，两轮就是 180 秒。
         * 第一轮只是判「能不能冻结 / 要不要补」，用 DeepSeek 直连（约 7 秒）就够；
         * **真正的终审仍然用 {@link #judge}（GLM）**。留空 = 不启用快判。
         */
        public String judgeFast = "deepseek";
        /**
         * 「追问探针」用谁（2026-11-25 用户拍板：**交给豆包**）。
         * 探针只把裁定里的信息缺口翻成一两个问题，跟"审判是谁"无关；
         * 交给豆包还顺手省掉 DeepSeek 在同一轮里的第二次请求（那正是封号的由来）。
         */
        public String probeWho = "doubao";
        public int maxRounds = 2;
        /** 一场会最多暂停几次让用户补充；超过就直接出结论。 */
        public int maxInfoPauses = 2;
        /**
         * 追问开关（2026-11-17 用户定的）：**要么开、要么关，不许随机。**
         *   true  = 审判者要补充时停下来问（≤ maxInfoPauses 轮）
         *   false = 全程不问，直接进结论
         * 同题两跑实测里一场停了 2 次、一场 0 次，内容都在但用户体验完全不同 —— 所以要能预设。
         */
        public boolean askInfo = true;
        public long timeLimitMs = 8 * 60 * 1000L;
        public boolean acceptance = false;
    }

    public static final class Step {
        public final State state;
        public final String role;
        public final String provider;
        public final String prompt;
        final long startedAt;

        Step(State state, String role, String provider, String prompt, long startedAt) {
            this.state = state; this.role = role; this.provider = provider;
            this.prompt = prompt; this.startedAt = startedAt;
        }
    }

    public static final class Turn {
        public final int round;
        public final String role;
        public final String provider;
        public final String sent;
        public final String text;
        public final long ms;

        Turn(int round, Step step, String text, long ms) {
            this.round = round; this.role = step.role; this.provider = step.provider;
            this.sent = step.prompt; this.text = text; this.ms = ms;
        }
    }

    private final Config config;
    private final Clock clock;
    private final String rawInput;
    private final String context;
    private final long startedAt;
    private final List<Turn> turns = new ArrayList<>();
    private final StringBuilder pitLedger = new StringBuilder();

    private State state = State.OPTIMIZE;
    private StopReason stopReason = StopReason.RUNNING;
    private Step pending;
    private int round = 1;

    private String prompt = "";
    private String answerA = "";
    private String answerB = "";
    private JudgeVerdict verdict;
    private String conclusion = "";
    private String acceptance = "";
    private String previousGaps = "";

    /** 哪些座位没拿到回答。有它就要在结论里说明"缺了谁的意见"，不许假装它答过。 */
    private final List<String> failures = new ArrayList<>();

    /**
     * ★ 2026-11-19 B4（外部评审若依定案）：**「哪几家收下的是残答」必须放在状态机里。**
     *
     * 原因：Activity 只是视图，转屏 / 内存挤压 / 切后台回来都会重建 ⇒ 原先放在 Activity 字段里的
     *      bodylessSeats 会被清零，于是「残答闸门」在结算时读到一个空集合 ——
     *      日志里 add 明明执行了，闸门却没拦住，就是这个原因。
     * 现在它是「这一场会议的客观事实」，跟会议同生命周期。
     */
    private final java.util.Set<State> degenerateSteps = new java.util.HashSet<>();

    /** 标记"这一步收下的是残答"。会议级事实，不随界面重建丢失。 */
    public void markDegenerate(State s) {
        if (s != null) degenerateSteps.add(s);
    }

    /** 这一步是不是收下的残答。 */
    public boolean isDegenerate(State s) {
        return degenerateSteps.contains(s);
    }

    /** 这一场有没有任何一步收下的是残答（结算闸门用）。 */
    /**
     * ★ 2026-11-20（B1）：从落盘数据恢复"残答"事实。
     * 会议恢复（Activity 重建 / 进程重启）时调用，避免闸门因内存清零而失效。
     */
    public void restoreDegenerate(java.util.Collection<String> names) {
        if (names == null) return;
        for (String n : names) {
            try { degenerateSteps.add(State.valueOf(n)); } catch (Exception ignored) { }
        }
    }

    public boolean hasDegenerateAnswer() {
        return !degenerateSteps.isEmpty();
    }

    /** 残答步骤的只读视图（打日志用）。 */
    public java.util.Set<State> degenerateSteps() {
        return java.util.Collections.unmodifiableSet(degenerateSteps);
    }
    /** 最近一次失败的那一步：用户点「再试一次」时把状态机倒回它（见 retryFailedStep）。 */
    private Step lastFailed = null;

    /** 用户补充的信息；一次会议里累积，每一轮都带上。 */
    private String supplement = "";
    /** A 返修**之前**那一版答案（B 的返修用它，好让 B 能提前发出去） */
    private String answerABeforeRevise = null;
    /** true = 这次停下是因为\"有座位挂了\"，不是审判者要问新问题 */
    private boolean pausedByFailure = false;
    /** 一场会已累计暂停让用户补充的次数。超过 config.maxInfoPauses 后不再暂停，直接进结论。 */
    private int infoPauses = 0;
    /** 探针只做一次；做过了就直接出结论。 */
    private boolean probeDone = false;
    /** 探针问出来的问题（askUser() 优先返回它）。 */
    private java.util.List<String> probeAsk = new java.util.ArrayList<>();
    /**
     * ★ 2026-11-11 重写计时：只累计**真正在干活**的时间。
     *
     * 原来的算法是「现在 - 开始时间 - 累计暂停」，它依赖每一段暂停都被准确记进 pausedMs。
     * 只要有一个入口忘了记（或者中间被恢复存档打断），整块暂停时间就悄悄算回墙里 ——
     * 当晚实测：两轮补充一共停了五六分钟，时间墙照样在 12 分钟处把它截断。
     * 事后从代码上找不出是哪一处漏了，所以干脆换一种**不依赖记账**的算法：
     * 只在真正推进（next）的时候把这段时间加进 activeMs；暂停期间只挪指针、不累加。
     */
    private long activeMs = 0;
    /** 上一次结算的时刻。暂停期间它照样跟着走，所以不会把暂停算进去。 */
    private long lastTickAt;
    /** 正停在 AWAIT_INFO 等用户 —— 这期间的时间一秒都不进 activeMs。 */
    private boolean clockPaused = false;

    /** 结算到此刻。暂停中就只挪指针。 */
    private void tick() {
        long now = clock.now();
        if (!clockPaused) activeMs += Math.max(0, now - lastTickAt);
        lastTickAt = now;
    }
    /** 这次"等用户补充"补完之后去哪：审判要补充 → REWRITE；座位挂了 → CONCLUDE。 */
    private State afterInfo = State.REWRITE;

    public MeetingRunner(Config config, String rawInput, String context, Clock clock) {
        this(config, rawInput, context, clock, clock.now());
    }

    /** 去重后的真实家数，写成中文数字（三家坐四个位置时说"三家"）。 */
    private String countWord() {
        java.util.Set<String> s = new java.util.HashSet<>(java.util.Arrays.asList(
                config.optimizer, config.answererA, config.answererB, config.judge));
        switch (s.size()) {
            case 1: return "一家";
            case 2: return "两家";
            case 3: return "三家";
            case 4: return "四家";
            default: return "多家";
        }
    }

    /**
     * 拿到活的配置对象（**座位替换**用）。
     * ★ 2026-11-21：某家失败后换人顶上时，必须同时改这里 ——
     *   否则这一轮换了，下一轮 runner 还会照着旧 provider 再去问一次，等于没换。
     */
    public Config config() { return config; }

    /** 数一下每家占了几个位置（"兼两职"留痕用）。 */
    private static java.util.Map<String, Integer> count(String[] four) {
        java.util.Map<String, Integer> m = new java.util.LinkedHashMap<>();
        for (String s : four) {
            m.put(s, m.containsKey(s) ? m.get(s) + 1 : 1);
        }
        return m;
    }

    /** 恢复存档用：startedAt 要能被"倒推"，否则时间墙会从 0 重算。 */
    private MeetingRunner(Config config, String rawInput, String context, Clock clock, long startedAt) {
        this.config = config == null ? new Config() : config;
        // 完整圆桌默认必须四个不同座位，否则独立评审会退化成自审。
        // ★ 2026-11-21 用户拍板：允许"同一家兼两职"（千问被撤后只剩三家，凑不齐四个人）。
        //   但**必须显式打开 {@link Config#allowDuplicateSeats}**，绝不在这里悄悄放行 ——
        //   兼两职意味着这家可能审自己写的东西，这个风险要在日志里留痕、也要让用户知道。
        String[] four = new String[]{
                this.config.optimizer, this.config.answererA, this.config.answererB, this.config.judge};
        java.util.Set<String> seats = new java.util.HashSet<>(java.util.Arrays.asList(four));
        for (String s : four) {
            if (s == null || s.isEmpty()) {
                throw new IllegalArgumentException("圆桌的四个位置都要选满");
            }
        }
        if (seats.size() < 4 && !this.config.allowDuplicateSeats) {
            throw new IllegalArgumentException("圆桌的优化者 / 回答者A / 回答者B / 审判者必须是四个不同 AI");
        }
        if (seats.size() < 4) {
            StringBuilder dup = new StringBuilder();
            for (java.util.Map.Entry<String, Integer> e : count(four).entrySet()) {
                if (e.getValue() > 1) {
                    if (dup.length() > 0) dup.append("、");
                    dup.append(e.getKey()).append(" 兼 ").append(e.getValue()).append(" 个位置");
                }
            }
            try {
                android.util.Log.i("AI", "meeting: 同源评审已允许 — " + dup
                        + "（每次 ask 都会新开会话，但同一家可能审到自己写的内容）");
            } catch (Throwable ignored) {
                // 纯 JVM 测试里 android.jar 的 Log 是抛 Stub! 的桩；日志失败不许影响会议（2026-11-23 踩过）
            }
        }
        this.rawInput = rawInput == null ? "" : rawInput;
        this.context = context == null ? "" : context;
        this.clock = clock;
        this.startedAt = startedAt;
        this.lastTickAt = clock.now();
    }

    /** 取下一步。DONE 后返回 null；连续调用而不 complete 会抛错，防止重复发言。 */
    public Step next() {
        if (pending != null) throw new IllegalStateException("上一步还没有 complete: " + pending.state);
        if (state == State.DONE) return null;
        if (state == State.AWAIT_INFO) throw new IllegalStateException("还在等用户补充信息");

        // 等用户的那段时间不算时间墙 —— 他在想，凭什么扣它的时间。
        tick();
        if (state != State.CONCLUDE && state != State.ACCEPT
                && activeMs > config.timeLimitMs) {
            stopReason = StopReason.TIME_LIMIT;
            state = State.CONCLUDE;
        }

        switch (state) {
            case OPTIMIZE:
                pending = step("优化者", config.optimizer, MeetingPrompts.optimize(rawInput, context)); break;
            case REWRITE: {
                int minActions = ActionList.minValidCount(answerA, answerB);
                String lint = PromptLint.check(prompt, rawInput).report();
                pending = step("优化者", config.optimizer,
                        MeetingPrompts.rewrite(verdict == null ? "" : verdict.raw, prompt, lint, minActions, supplement));
                break;
            }
            case ANSWER_A:
                pending = step("回答者A", config.answererA, MeetingPrompts.answer(prompt) + MeetingPrompts.providerPatch(config.answererA)); break;
            case ANSWER_B:
                pending = step("回答者B", config.answererB, MeetingPrompts.answer(prompt) + MeetingPrompts.providerPatch(config.answererB)); break;
            case REVISE_A:
                // 先把 A 的旧版记下来：B 的返修要用它，这样 B 才能在 A 还没返修完时就发出去（并发）。
                answerABeforeRevise = answerA;
                pending = step("回答者A", config.answererA, MeetingPrompts.revise(prompt,
                        join(verdict.fatalA), join(verdict.gaps), answerB, config.answererA)); break;
            case REVISE_B:
                pending = step("回答者B", config.answererB, MeetingPrompts.revise(prompt,
                        join(verdict.fatalB), join(verdict.gaps),
                        answerABeforeRevise == null ? answerA : answerABeforeRevise, config.answererB)); break;
            case JUDGE:
                // 第一轮走快判（DS 直连约 7s），终审仍用 config.judge（GLM）。
                String judgeWho = (round <= 1 && config.judgeFast != null && !config.judgeFast.isEmpty())
                        ? config.judgeFast : config.judge;
                pending = step("审判者", judgeWho, MeetingPrompts.judge(
                        prompt, answerA, answerB, config.answererA, config.answererB,
                        disagreements(), mechReport(), supplement, config.askInfo)); break;
        case INFO_PROBE:
            // 2026-11-25：探针固定交给豆包（见 Config.probeWho）；留空才退回审判那家。
            String probeWho = (config.probeWho == null || config.probeWho.isEmpty())
                    ? config.judge : config.probeWho;
            pending = step("追问探针", probeWho,
                    MeetingPrompts.infoProbe(prompt, answerA, answerB, config.answererA, config.answererB));
            break;
        case CONCLUDE:
                // 一条答案都没有：别让 AI 现编，直接交给界面说明"这次没跑到"。
                if (!canConclude()) return null;
                pending = step("优化者", config.optimizer, MeetingPrompts.conclusion(
                        verdict == null ? "" : verdict.raw, answerA, answerB,
                        config.answererA, config.answererB, supplement, join(failures),
                        // P0 + P2：由确定性引擎统一生成计分或单方五维勾选表，缺一家时绝不静默
                        scoreSummary())); break;
            case ACCEPT:
                pending = step("审判者", config.judge, MeetingPrompts.acceptance(
                        conclusion, actionLists(), pitLedger.toString())); break;
            default:
                return null;
        }
        return pending;
    }

    /**
     * 进审判前算好两家的「机械体检」。
     *
     * ★ 2026-11-12 实测：同一份材料连判四次，A 侧四次一致，B 侧 2:2 摇摆 ——
     *   那一条正好是边缘项（有没有给退路）。模型对边缘项会掷硬币，规则不会。
     *   所以把规则结论写进 prompt，让审判者照着看，而不是靠它自己注意到。
     */
    private String mechReport() {
        StringBuilder sb = new StringBuilder();
        String ra = AnswerLint.report(AnswerLint.check(answerA, prompt));
        String rb = AnswerLint.report(AnswerLint.check(answerB, prompt));
        if (ra != null) sb.append("— 答案 A（").append(config.answererA).append("）—\n").append(ra).append('\n');
        if (rb != null) sb.append("— 答案 B（").append(config.answererB).append("）—\n").append(rb).append('\n');
        return sb.toString().trim();
    }

    /** 把这一位的回答交回来，推进状态机。 */
    public void complete(String text) {
        if (pending == null) throw new IllegalStateException("没有等待完成的步骤");
        if (text == null) text = "";
        turns.add(new Turn(round, pending, text, Math.max(0, clock.now() - pending.startedAt)));
        /*
         * ★ 2026-11-23 观测缺口：每一家的原文只存在内存里，会议一结束就查不到了
         *   （只能靠各家 SDK 的 len 日志间接判断）。这里落一条**紧凑预览**：
         *   role/provider/长度/前 120 字，够判断"有没有铺垫、有没有客套、是不是空话"。
         */
        try {
            String prev = text.length() > 120 ? text.substring(0, 120).replace('\n', ' ') : text.replace('\n', ' ');
            android.util.Log.i("AI", "turn: " + pending.role + "/" + pending.provider
                    + " round=" + round + " len=" + text.length() + " preview=" + prev);
        } catch (Throwable ignored) { }

        switch (pending.state) {
            case OPTIMIZE:
            case REWRITE:
                prompt = text;
                state = pending.state == State.OPTIMIZE ? State.ANSWER_A : State.REVISE_A;
                break;
            case ANSWER_A:
                answerA = text; state = State.ANSWER_B; break;
            case ANSWER_B:
                answerB = text; state = State.JUDGE; break;
            case REVISE_A:
                answerA = text; state = State.REVISE_B; break;
            case REVISE_B:
                answerB = text; state = State.JUDGE; break;
            case JUDGE:
                verdict = JudgeVerdict.parse(text);
                pitLedger.append("\n--- 第 ").append(round).append(" 轮 ---\n").append(text);
                if (verdict.canFreeze()) {
                    stopReason = StopReason.PASSED;
                    state = shouldProbe() ? State.INFO_PROBE : State.CONCLUDE;
                } else if (config.askInfo && verdict.needsInfo() && !verdict.askUser.isEmpty()) {
                    // 审判者要用户补一句 —— 停在这里等，暂停时间不计入时间墙。
                    // ★ 2026-11-15：必须**同时**有具体问题才停。曾经出现过「需要补充信息：是」
                    //   但「要问用户」是空的 —— 于是会议白停一次，用户面对一个空白输入框，
                    //   不知道该补什么。没有具体问题就当"不需要补充"，继续走。
                    if (infoPauses >= config.maxInfoPauses) {
                        stopReason = StopReason.ROUND_LIMIT;
                        state = State.CONCLUDE;
                    } else {
                        infoPauses++;
                        afterInfo = State.REWRITE;
                        pausedByFailure = false;
                        tick();              // 先把干活的时间结清
                        clockPaused = true;  // 从这里到 supplyInfo 之间的时间，一秒都不进墙
                        state = State.AWAIT_INFO;
                    }
                } else {
                    advanceAfterJudge();
                }
                break;
            case INFO_PROBE:
                /*
                 * 探针回来是两行：NEED: 是/否 + ASK: 问题…
                 * 需要补充且拿得到具体问题 ⇒ 停下来问用户；补完 afterInfo=REWRITE ⇒ 跑一个追加轮次。
                 */
                probeDone = true;
                probeAsk = parseProbeAsk(text);
                boolean need = parseProbeNeed(text);
                if (need && !probeAsk.isEmpty() && infoPauses < config.maxInfoPauses) {
                    infoPauses++;
                    afterInfo = State.REWRITE;
                    pausedByFailure = false;
                    tick();
                    clockPaused = true;
                    state = State.AWAIT_INFO;
                } else {
                    if (stopReason == StopReason.RUNNING) stopReason = StopReason.ROUND_LIMIT;
                    state = State.CONCLUDE;
                }
                break;
            case CONCLUDE:
                conclusion = text;
                state = config.acceptance ? State.ACCEPT : State.DONE;
                break;
            case ACCEPT:
                acceptance = text;
                state = State.DONE;
                break;
            default:
                throw new IllegalStateException("不能在 " + pending.state + " 完成");
        }
        pending = null;
    }

    /** 裁定没通过、也没有要用户补充时：决定"再改一轮"还是"收尾出结论"。 */
    /**
     * 等用户补充信息的**超时出口**（2026-11-22 凌晨）。
     *
     * ★ 实测 bug：探针停下来问用户后，如果人不在（无人值守跑批、或者他走开了），
     *   会议会**永久挂着**——跑批那 4 场里有 2 场就是这么变成 0 字的。
     *   ⇒ 超时就当"不补了"，直接收尾出结论（少跑一轮，但不会卡死）。
     */
    public boolean skipInfoPause() {
        if (state != State.AWAIT_INFO) return false;
        clockPaused = false;
        tick();
        stopReason = StopReason.ROUND_LIMIT;
        state = State.CONCLUDE;
        probeAsk = new java.util.ArrayList<>();
        android.util.Log.i("AI", "info-wait: 超时，不等补充了，直接出结论");
        return true;
    }

    /** 该不该做「信息够不够」的探针：到标准轮次、只做一次、开关打开。 */
    private boolean shouldProbe() {
        return config.infoProbe && !probeDone && round >= config.maxRounds;
    }

    /** 探针回来那两行的解析：NEED: 是/否。 */
    private static boolean parseProbeNeed(String text) {
        if (text == null) return false;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("NEED\\s*[:：]\\s*(是|否|yes|no|true|false)",
                        java.util.regex.Pattern.CASE_INSENSITIVE).matcher(text);
        if (!m.find()) return false;
        String v = m.group(1).toLowerCase();
        return v.equals("是") || v.equals("yes") || v.equals("true");
    }

    /** 探针回来那两行的解析：ASK: 问题1·问题2（最多 2 条）。 */
    private static java.util.List<String> parseProbeAsk(String text) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (text == null) return out;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("ASK\\s*[:：]\\s*(.+)").matcher(text);
        if (!m.find()) return out;
        String line = m.group(1).trim();
        if (line.isEmpty() || line.startsWith("无")) return out;
        for (String part : line.split("[·•；;]")) {
            String q = part.trim();
            if (q.isEmpty() || q.startsWith("无")) continue;
            if (q.length() > 60) q = q.substring(0, 60) + "…";
            out.add(q);
            if (out.size() >= 2) break;
        }
        return out;
    }

    private void advanceAfterJudge() {
        String gaps = join(verdict == null ? null : verdict.gaps);
        if (!gaps.isEmpty() && gaps.equals(previousGaps)) {
            stopReason = StopReason.STAGNANT;
            state = shouldProbe() ? State.INFO_PROBE : State.CONCLUDE;
        } else if (round >= config.maxRounds) {
            stopReason = StopReason.ROUND_LIMIT;
            state = shouldProbe() ? State.INFO_PROBE : State.CONCLUDE;
        } else {
            previousGaps = gaps;
            round++;
            state = State.REWRITE;
        }
    }

    /**
     * 某一步拿不到回答（超时 / 没登录 / 发不出去）。
     * ★ 2026-11-10 用户拍板：**一个座位失败不再毁掉整场会** ——
     *   记下缺了谁，用已有材料直接出结论。之前是整场中止，前面几步全废（实测废过两场）。
     */
    public void failStep(String reason) {
        if (pending == null) throw new IllegalStateException("没有等待完成的步骤");
        lastFailed = pending;          // 留一份：用户可能要"再试一次这一家"
        failures.add(pending.role + "（" + pending.provider + "）："
                + (reason == null || reason.trim().isEmpty() ? "没有回答" : reason));
        boolean wasConclude = pending.state == State.CONCLUDE || pending.state == State.ACCEPT;
        pending = null;
        stopReason = StopReason.SEAT_FAILED;
        // ★ 2026-11-10 实测：结论步自己失败时不能再回 CONCLUDE，否则会**反复重试同一个结论**，
        //   而且时间墙对 CONCLUDE 不生效 ⇒ 死循环。直接结束，界面用已有材料兜底。
        if (wasConclude || !canConclude()) { state = State.DONE; return; }
        // ★ 有材料时先停一下：某家挂了往往正缺用户才知道的事（型号、版本）。
        //   补了就带进结论；不补就直接出结论。用户 2026-11-10 指出这一格原本是空的。
        afterInfo = State.CONCLUDE;
        pausedByFailure = true;   // 失败暂停：不要再把上一轮的旧问题扔给用户
        tick();
        clockPaused = true;
        state = State.AWAIT_INFO;
    }

    public List<String> failures() { return Collections.unmodifiableList(failures); }

    /**
     * ★ 2026-11-18 用户指出："我总觉得这功能以前做过呀？" —— 他说对了。
     *   **自动重试**早就有了（失败时先自己重问一次，真机验过）；
     *   缺的是**手动重试**：自动重试用完、会议停下来问你「继续会议」时，
     *   你没法说"这家再试一次"，只能带着缺失的那一家出结论。
     *
     * 下面两个方法补这一半。做法是**把状态机倒回失败的那一步**：
     *   · 撤掉那条失败记录（否则结论里还会写"缺 doubao"，即使它后来答上了）
     *   · 重新挂上 pending（`complete()` 只看 `pending.state`，不看当前 state，
     *     所以这里不需要伪造状态机，也不会碰暂停逻辑）
     *   · 用一个新的 startedAt，免得把"等你的那 3 分钟"算进这一轮的耗时
     *
     * 只允许在**失败暂停**里调用（`pausedByFailure`）；否则返回 null，界面按"不能重试"处理。
     */
    public boolean canRetryFailedStep() {
        return state == State.AWAIT_INFO && pausedByFailure && lastFailed != null;
    }

    public Step retryFailedStep() {
        if (!canRetryFailedStep()) return null;
        Step s = lastFailed;
        lastFailed = null;
        if (!failures.isEmpty()) failures.remove(failures.size() - 1);
        pausedByFailure = false;
        clockPaused = false;
        Step retry = new Step(s.state, s.role, s.provider, s.prompt, clock.now());
        pending = retry;
        state = s.state;          // 回到那一步，等 complete() 正常推进
        return retry;
    }

    /** 一条回答都没拿到时，就别再让 AI 写结论了（它只能现编）。 */
    public boolean canConclude() { return !answerA.isEmpty() || !answerB.isEmpty(); }

    /**
     * 有座位没答上时，"两家 AI 的判断"这句话就不成立了 —— 由引擎改，不交给模型
     * （模型会照样抄，因为它不知道谁没答上；实测 2026-11-10 就抄了）。
     */
    /**
     * 结论的**引擎装饰层**（2026-11-21 用户要求：计分表做成表格、免责句统一由引擎加）。
     * 顺序：正文 → 计分表（markdown）→ 免责句。模型写没写都不影响。
     */
    public String decorateConclusion(String text) {
        String out = fixAttribution(text == null ? "" : text).trim();
        if (out.isEmpty()) return out;
        /*
         * ★ 2026-11-21 用户要求：免责句**统一由引擎放在最后一行**。
         *   所以先把模型自己写的那句删掉（否则会出现"两句免责"、且位置在计分表之前）。
         */
        out = out.replaceAll("(?m)^.*这是(?:两家|三家|四家|多家)? ?AI 的判断[，,]?[^\n]*$\n?", "").trim();
        /*
         * ★ 2026-11-24 用户拍板：阈值标注**由引擎自动加，不依赖 AI**。
         *   提示词里要求过，实测不执行（B3 0/4、11-24 那场 0/8）。
         *   放在这里 = 和免责句、计分表同一层，模型写不写都不影响结果。
         */
        out = ThresholdNote.annotate(out);
        StringBuilder sb = new StringBuilder(out);
        // ① 计分表：只有在有分数、且正文里还没有表的时候才附
        if (out.indexOf("| 维度（权重） |") < 0) {
            String table = AnswerScorer.markdownTable(
                    config.answererA, answerA, config.answererB, answerB);
            if (table != null && !table.isEmpty()) {
                sb.append("\n\n**计分表 · 可自行核对（引擎按同一把尺子量两份答案）**\n\n")
                  .append(table).append("\n");
                String p = AnswerScorer.preferred(answerA, answerB);
                if ("A".equals(p)) sb.append("\n主推：A 的方案（").append(config.answererA).append("）。");
                else if ("B".equals(p)) sb.append("\n主推：B 的方案（").append(config.answererB).append("）。");
                else sb.append("\n两家同分，默认按更省钱的那条执行。");
            }
        }
        // ② 免责句：缺了就补（模型不是每次都写）
        if (sb.indexOf("AI 的判断") < 0) {
            sb.append("\n\n这是").append(countWord()).append(" AI 的判断，不是查证过的事实。");
        }
        return sb.toString();
    }

    public String fixAttribution(String text) {
        if (text == null || text.trim().isEmpty()) return "";
        if (failures.isEmpty()) {
            /*
             * ★ 2026-11-11：模型会照抄提示词里的"两家 AI"，由引擎改成真实家数。
             * ★ 2026-11-21 修正：现在允许"同一家兼两职"（三家坐四个位置），
             *   所以不能再写死"四家"——按去重后的实际家数说，否则就是假信息。
             */
            StringBuilder out = new StringBuilder(text);
            String said = countWord();
            String target = "这是" + said + " AI 的判断";
            for (String wrong : new String[]{"这是两家 AI 的判断", "这是三家 AI 的判断",
                    "这是四家 AI 的判断", "这是多家 AI 的判断"}) {
                // ★ 2026-11-21 血案：这里原来是 while + replace，当"替换目标"等于"要被替换的词"
                //   （四家齐时 said 就是"四家"）时，indexOf 永远找得到自己 ⇒ 死循环，
                //   整个离线测试串因此 hang 了 17 分钟。现在是 if，且跳过自我替换。
                if (wrong.equals(target)) continue;
                int i = out.indexOf(wrong);
                while (i >= 0) {
                    out.replace(i, i + wrong.length(), target);
                    i = out.indexOf(wrong, i + target.length());
                }
            }
            return out.toString();
        }
        // 只取「角色（谁）」这一段：把整句原因塞进 "缺 X 的意见" 里，读起来很难受（实测）。
        StringBuilder who = new StringBuilder();
        for (String f : failures) {
            int cut = f.indexOf('：');
            String name = cut > 0 ? f.substring(0, cut) : f;
            if (who.length() > 0) who.append("、");
            who.append(name);
        }
        String missing = who.toString();
        String line = "这不是完整的圆桌：缺 " + missing + " 的意见；上面是其余 AI 的判断，不是查证过的事实。";
        String old1 = "这是两家 AI 的判断，不是查证过的事实。";
        String old2 = "这是多家 AI 的判断，不是查证过的事实。";
        if (!text.contains(old1) && !text.contains(old2)) return text + "\n\n" + line;
        String old = text.contains(old1) ? old1 : old2;
        return text.replace(old, line);
    }

    /** 会议是不是停在"等用户补充"。调用方据此显示输入框。 */
    public boolean awaitingInfo() { return state == State.AWAIT_INFO; }

    /** 审判者要问用户的问题（1～2 条，空表示它没说清）。 */
    public List<String> askUser() {
        // ★ 2026-11-15 用户实测："豆包一故障，它又问了一遍第一轮的问法"。
        //   根因：这次暂停是**座位挂了**，不是审判者要问新东西；但这里仍然把
        //   上一轮 verdict 里的旧问题交出去了。失败暂停一律返回空。
        if (pausedByFailure) return Collections.<String>emptyList();
        // ★ 2026-11-21：探针问出来的问题优先（追问发生在标准轮次之后，和审判者的缺口不是一回事）。
        if (probeAsk != null && !probeAsk.isEmpty()) return probeAsk;
        return verdict == null ? Collections.<String>emptyList() : verdict.questions();
    }

    /** 用户到目前为止补充过的全部内容。 */
    public String supplement() { return supplement; }

    /**
     * 用户点"继续"时调用。
     * - 填了内容：并进材料，**并强制再开一轮**（即使已到轮数上限）——用户说的"出更多方案"靠这个。
     * - 什么都没填：按"没有补充"继续原流程，不白多跑一轮。
     */
    public void supplyInfo(String text) {
        if (state != State.AWAIT_INFO) throw new IllegalStateException("现在没有在等用户补充");
        String t = text == null ? "" : text.trim();
        // 暂停结束：先关掉暂停标志，再把指针挪到此刻 —— 中间那段时间不会被补算进来。
        clockPaused = false;
        lastTickAt = clock.now();
        if (!t.isEmpty()) {
            supplement = supplement.isEmpty() ? t : supplement + "\n" + t;
        }
        if (afterInfo == State.CONCLUDE) {
            // 座位挂了：补充内容直接进结论，**不再多跑一轮**（缺的那家还在，跑也白跑）。
            state = State.CONCLUDE;
            return;
        }
        if (t.isEmpty()) { advanceAfterJudge(); return; }
        previousGaps = "";          // 有了新材料，僵局判据重新计
        round++;
        stopReason = StopReason.RUNNING;
        state = State.REWRITE;
    }

    /**
     * 造一步。★ 2026-11-15：在这里统一挂**每家专属的补丁提示词**（{@link SeatStyle}）——
     * 一处接入，所有角色都覆盖；没有对应条目时补丁为空，不影响别的家。
     */
    /**
     * 给界面预取用：**REVISE_B 的那份 prompt**。
     * 用 `answerABeforeRevise` 拼，所以和在 A 返修期间就能算出来并提前发出去；
     * 到 REVISE_B 时 prompt 与它逐字相同，界面就能直接复用结果。
     */
    public String reviseBPrompt() {
        if (verdict == null) return null;
        return MeetingPrompts.revise(prompt, join(verdict.fatalB), join(verdict.gaps), config.answererB,
                answerABeforeRevise == null ? answerA : answerABeforeRevise)
                + SeatStyle.extra(config.answererB, SeatStyle.ANSWER);
    }
    private Step step(String role, String provider, String promptText) {
        String style = SeatStyle.extra(provider, roleOf(state));
        return new Step(state, role, provider,
                style.isEmpty() ? promptText : promptText + style, clock.now());
    }

    /** 状态 → 角色（给 SeatStyle 选补丁用）。 */
    private static String roleOf(State s) {
        switch (s) {
            case OPTIMIZE: case REWRITE: return SeatStyle.OPTIMIZE;
            case ANSWER_A: case ANSWER_B:
            case REVISE_A: case REVISE_B: return SeatStyle.ANSWER;
            case JUDGE: return SeatStyle.JUDGE;
            case CONCLUDE: case ACCEPT: return SeatStyle.CONCLUDE;
            default: return SeatStyle.ANSWER;
        }
    }

    private String disagreements() {
        StringBuilder sb = new StringBuilder();
        collectDisagreements(answerA, "A", sb);
        collectDisagreements(answerB, "B", sb);
        return sb.length() == 0 ? "无" : sb.toString();
    }

    private static void collectDisagreements(String answer, String who, StringBuilder sb) {
        if (answer == null) return;
        for (String line : answer.split("\n")) {
            if (line.trim().startsWith("不认同")) sb.append(who).append(": ").append(line.trim()).append('\n');
        }
    }

    private String actionLists() {
        return "A：\n" + ActionList.parse(answerA).toString()
                + "\nB：\n" + ActionList.parse(answerB).toString();
    }

    private static String join(List<String> values) {
        if (values == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String v : values) if (v != null && !v.trim().isEmpty()) sb.append(v.trim()).append('\n');
        return sb.toString().trim();
    }

    public State state() { return state; }
    public int round() { return round; }
    public StopReason stopReason() { return stopReason; }
    public String prompt() { return prompt; }
    public String answerA() { return answerA; }
    public String answerB() { return answerB; }
    public JudgeVerdict verdict() { return verdict; }
    public String conclusion() { return conclusion; }
    public String acceptance() { return acceptance; }
    public String scoreSummary() {
        return AnswerScorer.scoreBriefFor(config.answererA, answerA, config.answererB, answerB, failures, verdict);
    }
    public List<Turn> turns() { return Collections.unmodifiableList(turns); }
    public int infoPauses() { return infoPauses; }

    // ---------- 存档 / 恢复（第二刀：关机重进也能接着跑） ----------

    /** 有没有正在进行、还没交回来的那一步。 */
    public boolean hasPending() { return pending != null; }

    /**
     * 把进度拍成 JSON。
     * 只在 pending == null 的稳定点调用 —— 正在等某家回答的那一刻存下来，
     * 恢复后那一步会重新问一遍（prompt 自带上下文，所以效果一样）。
     */
    public String snapshot() {
        try {
            JSONObject o = new JSONObject();
            o.put("v", 1);
            o.put("raw", rawInput);
            o.put("ctx", context);
            // 存"真正用掉的时间"。恢复后直接接着这个数走，不需要倒推，也不会把暂停补算回来。
            tick();
            o.put("activeMs", activeMs);
            o.put("elapsed", activeMs);   // 老读法仍能用（值同一份）
            o.put("round", round);
            o.put("infoPauses", infoPauses);
        /*
         * ★ 2026-11-22 用户报的 bug：退出会议界面再进来，暂停状态还在，但「要补什么」没了。
         *   根因：probeAsk（探针问出来的两条问题）从来没被存档，restore 后是空列表，
         *   UI 只能显示"审判者觉得还缺一点信息"这种泛泛的话。
         */
        try {
            org.json.JSONArray pa = new org.json.JSONArray();
            for (String q : probeAsk) pa.put(q);
            o.put("probeAsk", pa);
        } catch (Throwable ignored) { }
            o.put("state", state.name());
            o.put("stop", stopReason.name());
            o.put("prompt", prompt);
            o.put("a", answerA);
            o.put("b", answerB);
            o.put("concl", conclusion);
            o.put("acc", acceptance);
            o.put("gaps", previousGaps);
            o.put("sup", supplement);
            o.put("pausedMs", 0L);            // 旧字段：新算法不再用，写 0 免得老读者误减
            o.put("after", afterInfo == null ? State.REWRITE.name() : afterInfo.name());
            o.put("verdict", verdict == null ? "" : verdict.raw);
            JSONArray fa = new JSONArray();
            for (String x : failures) fa.put(x);
            o.put("failures", fa);
            o.put("pit", pitLedger.toString());
            JSONArray ta = new JSONArray();
            for (Turn t : turns) {
                JSONObject x = new JSONObject();
                x.put("r", t.round);
                x.put("role", t.role);
                x.put("p", t.provider);
                x.put("sent", t.sent);
                x.put("text", t.text);
                x.put("ms", t.ms);
                ta.put(x);
            }
            o.put("turns", ta);
            return o.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** 从 snapshot() 的字符串恢复。解析不了返回 null，调用方当"没存档"处理。 */
    public static MeetingRunner restore(Config cfg, String json, Clock clock) {
        if (json == null || json.trim().isEmpty()) return null;
        try {
            JSONObject o = new JSONObject(json);
            // 新存档直接给 activeMs；老存档只有 elapsed（当时是"净时间"），按同一份值接上。
            long active = o.optLong("activeMs", o.optLong("elapsed", 0L));
            MeetingRunner r = new MeetingRunner(cfg, o.optString("raw", ""),
                    o.optString("ctx", ""), clock, clock.now() - active);
            r.activeMs = Math.max(0L, active);
            r.round = o.optInt("round", 1);
            r.infoPauses = o.optInt("infoPauses", 0);
            r.state = State.valueOf(o.optString("state", State.OPTIMIZE.name()));
            r.stopReason = StopReason.valueOf(o.optString("stop", StopReason.RUNNING.name()));
            r.prompt = o.optString("prompt", "");
            r.answerA = o.optString("a", "");
            r.answerB = o.optString("b", "");
            r.conclusion = o.optString("concl", "");
            r.acceptance = o.optString("acc", "");
            r.previousGaps = o.optString("gaps", "");
            r.supplement = o.optString("sup", "");
            // 旧字段 pausedMs 不再读取：新算法里暂停根本不会进 activeMs。
            r.afterInfo = State.valueOf(o.optString("after", State.REWRITE.name()));
        // 同上：把"要补什么"恢复出来，否则退出再进来问题就没了
        org.json.JSONArray pa = o.optJSONArray("probeAsk");
        if (pa != null) {
            for (int i = 0; i < pa.length(); i++) {
                String q = pa.optString(i, "");
                if (q != null && !q.isEmpty()) r.probeAsk.add(q);
            }
        }
            String v = o.optString("verdict", "");
            if (!v.isEmpty()) r.verdict = JudgeVerdict.parse(v);
            JSONArray fa = o.optJSONArray("failures");
            if (fa != null) for (int i = 0; i < fa.length(); i++) r.failures.add(fa.getString(i));
            r.pitLedger.append(o.optString("pit", ""));
            // 存档正好停在"等用户"：恢复后依旧是暂停状态，用户想多久都不进墙。
            r.clockPaused = (r.state == State.AWAIT_INFO);
            r.lastTickAt = clock.now();
            JSONArray ta = o.optJSONArray("turns");
            if (ta != null) {
                for (int i = 0; i < ta.length(); i++) {
                    JSONObject x = ta.getJSONObject(i);
                    Step fake = new Step(State.OPTIMIZE, x.optString("role", ""),
                            x.optString("p", ""), x.optString("sent", ""), 0L);
                    r.turns.add(new Turn(x.optInt("r", 1), fake, x.optString("text", ""), x.optLong("ms", 0L)));
                }
            }
            return r;
        } catch (Exception e) {
            return null;
        }
    }
}
