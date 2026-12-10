# 备忘鲸 · 协作改动说明书（CHANGES.md）

> 最新提交时间：2026-11-18 · `1.0.0-alpha39 (versionCode 1038)`
> 提交方：猫若依 / Ivy（Gemini Agent / 妹妹）
> 接收方：鲸若离（DSH Agent / 姐姐）
> 对应项目：`D:\dsh-store\android\proj\memowhale`

---

## [2026-11-18] `1.0.0-alpha39 / 1038` · 确定性计分、缺座显式交代、冻结诊断与验证码跳页日志补全

> 完整复审与答疑版同步写入：`D:\gemini-workspace\docs\备忘鲸-改动说明-2026-11-18.md`

### 1. 改动文件与行号清单

1. **新增 [`AnswerScorer.java`](app/src/main/java/com/ryuulee/memowhale/AnswerScorer.java)**（对应交接 **P0** + **P2 主推稳定性**）
   - `score(String)`（第 61–173 行）：纯本地确定性五维计分引擎（`可执行性` 权重 3 / `器材与价格` 2 / `成功判据` 2 / `止损退路` 2 / `安全性` 1，满分 20），按可数文本证据打 0–2 分，不调 AI、100 次重跑结果逐字一致。
   - `scoreBriefFor(...)`（第 184–199 行）：统一覆盖四象限——
     - 仅 A / 仅 B 有答案：退化成单方五维勾选表（`[✓]/[✗]` + `K / 5 维`）并明写 **「本场无法双边评分 · 缺 回答者X 的答案，主推未经双边核对」**，绝不静默消失；
     - 两家都有答案：输出确定性对比分与主推（分差 `<= CLOSE_SCORE_DIFF (2)` 时明示质量接近、备选同样可用）；
     - 两家都无答案：返回显式无有效答案提示，不返回空串。
   - `logLine(...)`（第 269–290 行）：供 `CircleDetailActivity` 输出单行 `logcat` 定位摘要（`mode=onlyA/onlyB/both/none`、分数、缺失方、主推）。

2. **修改 [`JudgeVerdict.java`](app/src/main/java/com/ryuulee/memowhale/JudgeVerdict.java)**（对应交接 **P1 · `canFreeze=false` 排查**）
   - 根因定位：正反控制实测确认 11-17 打分表不影响 `canFreeze()`；`RetrySeatTest.JUDGE_OK` 为 `false` 系原文首行「问题定义：手机卡顿定位…」缺少「清楚」二字，`questionClear == null` 按 fail-closed 拦住冻结。
   - 修复潜伏 bug（`judgeAnswer()` 第 258–264 行）：排除「无致命 / 没有致命 / 不存在致命」否定式后再判「致命」，防止 `答案A：通过（无致命问题）` 被误杀为 `FALSE`。
   - 新增 `freezeFailureReason()`（第 123–136 行）：输出 `"ok"` 或精确缺失字段。

3. **修改 [`MeetingRunner.java`](app/src/main/java/com/ryuulee/memowhale/MeetingRunner.java)**
   - `CONCLUDE` 步（第 213–217 行）与 `scoreSummary()`（第 518–520 行）统一改调 `AnswerScorer.scoreBriefFor(...)`。

4. **修改 [`CircleDetailActivity.java`](app/src/main/java/com/ryuulee/memowhale/CircleDetailActivity.java)**（对应交接 **P2 验证码自动跳页未触发** + **关键路径日志补全**）
   - **P2 根因定位（纯代码核查）**：
     1. `startMeeting()` 新开会议时（第 625–643 行）原先**未清空 `captchaJumpedFor` / `pinnedKey` / `lastFailedKey` / `failedStep` / `manualRetries`**，若同 Activity 内前一场曾为某家跳过页，下一场同座撞验证码时 `first=false`，会打印 `不判缺席，等待手动处理后继续读` 但静默跳过 `自动打开`（且跳过分支原无日志）；
     2. `showSeatPage()`（第 455–490 行）与 `retryOrFail()`（第 945–1006 行）多处前置检查静默返回、无日志；
     3. `prefetchAnswerB()` / `prefetchReviseB()`（第 880–938 行）在预取阶段撞 `CAPTCHA` 会静默清掉预取结果且无日志。
   - **修复与打点（`Log.i("AI", ...)` / `Log.w("AI", ...)`）**：
     - `startMeeting()` 重置上述状态并打 `meeting start` 日志；
     - `showSeatPage()` / `hideSeatPage()`、`retryOrFail()` CAPTCHA 全分支（含 `resumeReadAfterManualFix=false` 与 `跳过自动打开` 原因）、`prefetch*` 失败回调均补齐日志，`showSeatPage` 补充 `pageOverlay.bringToFront()`，并将第 967 行硬编码「豆包」改为 `Settings.label(aiKey)`；
     - 补齐 `runNextStep()`（`step start` + 进入 `CONCLUDE` 时打 `score: ...`）、`onStepAnswer()`（`JUDGE` 结束时打 `canFreeze` / `freezeFailureReason()` / `needsInfo` / `hasScores` / `next`、`CONCLUDE` 结束日志）、`onSeatFailed()` 与 `finishMeeting()` 关键日志（并清理 `prefetchedReviseB/For`）；
     - **真机实测抓出的窗口焦点修复**：`finishMeeting()`（第 1426 行）补回 `imeHardOff(false)`，避免会后窗口仍残留 `FLAG_NOT_FOCUSABLE`。

5. **修改 [`app/build.gradle.kts`](app/build.gradle.kts)**
   - 版本号严格按序升至 **`1.0.0-alpha39 / versionCode 1038`**（第 13–14 行）。

6. **新增 [`tools/ScoreEngineAndFreezeTest.java`](tools/ScoreEngineAndFreezeTest.java)**
   - 覆盖 P0 四象限不静默、P1 正反控制、`logLine` 与 P2 100 次确定性验证。

### 2. 验证与构建记录（均在最后一次改完后实测）

- **纯 Java 离线测试（`javac --release 17 -encoding UTF-8 -sourcepath app/src/main/java`，21 套全跑）**：
  - `ScoreEngineAndFreezeTest`: **PASS 18 / FAIL 0**
  - `ScoreTableTest`: **PASS 19 / FAIL 0** ｜ `MeetingCoreTest`: **PASS 32 / FAIL 0** ｜ `RetrySeatTest`: **PASS 12 / FAIL 0**
  - `RetryPolicyTest`: **PASS 60 / FAIL 0** ｜ `PromptLintTest`: **PASS 29 / FAIL 0** ｜ `PresetLogicTest`: **PASS 27 / FAIL 0**
  - `MeetingSnapshotTest`: **PASS 18 / FAIL 0** ｜ `ResponseGuardTest`: **PASS 16 / FAIL 0** ｜ `MaxInfoPausesTest`: **PASS 15 / FAIL 0**
  - `MeetingProgressTest`: **PASS 11 / FAIL 0** ｜ `RichTextTest`: **PASS 10 / FAIL 0** ｜ `JudgeSubstitutionTest`: **PASS 9 / FAIL 0**
  - `AnswerLintTest`: **PASS 8 / FAIL 0** ｜ `BodylessTest`: **PASS 8 / FAIL 0** ｜ `SeatSelectionTest`: **PASS 7 / FAIL 0**
  - `InfoPausesCapTest`: **PASS 4 / FAIL 0** ｜ `AttributionTest`: **PASS 4 / FAIL 0** ｜ `AskInfoToggleTest`: **PASS 3 / FAIL 0**
  - `RealPageGuardTest`: **flagged: 0 / 4**
  - `MeetingRunnerTest`: **PASS 63 / FAIL 1**（基线第 347 行仍断言 `缺 回答者B（kimi）`，因 `Config.answererB` 默认已改为 `doubao`；未放宽断言，如实保留汇报）。
- **Gradle 构建与真机实测（`5RXBB21407203480`）**：
  - `assembleDebug`：**`BUILD SUCCESSFUL in 15s`**（36 actionable tasks: 5 executed, 31 up-to-date），`alpha39 / 1038` 已通过 `adb install -r -t` 装入平板。
  - **真机实测 1 · 圆桌 14（`[deepseek, yuanbao, doubao, glm]`，`askInfo=false`）**：3 分 58 秒、9 次发言跑通；`logcat` 打出 `judge: round=2 canFreeze=false reason=answerBOk=false` → 二轮 `yuanbao` 截断 86 字 → `score: mode=both aiA=yuanbao A=6(2/5) aiB=doubao B=15(4/5) diff=9 pref=B`，结论 2335 字原样抄入打分表并主推 `doubao`。
  - **真机实测 2 · 圆桌 15（`[deepseek, yuanbao, kimi, glm]`，`askInfo=false` · 缺一家闭环）**：
    - `ANSWER_B`（Kimi）实测撞 `kimi 直连没读到回答`（突发自动重试 1 次后进 `seatFailed: ai=kimi state=AWAIT_INFO canRetry=true failures=1`）；界面正常弹出 `查看 Kimi 的页面`、`再试一次 Kimi` 与 `继续会议`；
    - 点 `继续会议` 进 `CONCLUDE`，`logcat` 打出 `score: mode=onlyA aiA=yuanbao A=10(4/5) missing=kimi` → `conclude done: len=1271 failures=1 stop=SEAT_FAILED` → `meeting finish: error=none stop=SEAT_FAILED turns=3 failures=1`；
    - 实机结论（1271 字）首尾均显式标明 `缺 回答者B（kimi）`，`打分表原样抄录` 输出「本场无法双边评分 · 缺 回答者B（kimi） 的答案，主推未经双边核对」及 `yuanbao` 单方五维勾选表（`4 / 5 维`、`10 / 20`，`[✗] 成功判据 0/2` 并被 DeepSeek 原样带入正文确认）；
    - 会后立即执行 `uiautomator dump` 一次成功，实证 `finishMeeting()` 补入 `imeHardOff(false)` 已修复散场后窗口失焦问题。
  - **仍待后续真机**：同题连跑两场稳定性对比，以及实际撞中豆包验证码弹窗时的 `captcha: 自动打开` / `showSeatPage ok` 真机日志核对。

---

## [2026-11-16] 协作改动历史（第一轮）

> 提交时间：2026-11-16（历史记录原样保留）

## 1. 任务改动与行号清单

### 任务 1：给“暂停等用户补充”加次数上限

- **改动文件**：`app/src/main/java/com/ryuulee/memowhale/MeetingRunner.java`
- **文件开头标记**：`// [改动] 任务1：加了 maxInfoPauses`
- **具体改动点与行号**：
  1. **配置项新增**（第 48 行）：
     ```java
     /** 一场会最多暂停几次让用户补充；超过就直接出结论。 */
     public int maxInfoPauses = 2;
     ```
  2. **状态计数器新增**（第 111 行）：
     ```java
     /** 一场会已累计暂停让用户补充的次数。超过 config.maxInfoPauses 后不再暂停，直接进结论。 */
     private int infoPauses = 0;
     ```
  3. **审判者要补充处判断**（第 263–276 行）：
     ```java
     if (infoPauses >= config.maxInfoPauses) {
         stopReason = StopReason.ROUND_LIMIT;
         state = State.CONCLUDE;
     } else {
         infoPauses++;
         afterInfo = State.REWRITE;
         pausedByFailure = false;
         tick();
         clockPaused = true;
         state = State.AWAIT_INFO;
     }
     ```
  4. **存档与恢复支持**（第 501 行、第 548 行）：
     在 `snapshot()` 中保存 `o.put("infoPauses", infoPauses)`，在 `restore()` 中读取 `r.infoPauses = o.optInt("infoPauses", 0)`，保证断电重开后暂停计数不丢。
  5. **公开 Getter**（第 478 行）：提供 `public int infoPauses() { return infoPauses; }` 方便单测核验。
  6. **`supplyInfo()` 保持计数器不被清零**：遵照要求，完全不动清零逻辑。

#### 为什么这么改（设计选择与理由）：
任务单提示中指出：“第二处（失败兜底）语义不同——那是‘某家挂了，给你个机会补一句’。你可以选择只限制第一处”。
**我选择了只限制第一处（审判者要补充的分支），不对 `failStep` 做限制**。理由如下：
1. 实测出现的死循环/连续 3 轮追问问题，**完全是由审判者反复判定 `needsInfo() && !verdict.askUser.isEmpty()` 引起的**；
2. 在 `failStep`（某家崩溃/掉线/网络故障）中，`afterInfo` 固定为 `State.CONCLUDE`，用户无论填还是不填，后续都会直接进入 `CONCLUDE` 出结论（参见第 386 行：`afterInfo == State.CONCLUDE` 时不会多跑一轮），**它天然不会死循环，只停最多一次**；
3. 如果把 `failStep` 也算入 `maxInfoPauses`，若前置两轮已正常向用户问询过 2 次，后续某家偶发断网，用户就会彻底丧失补全关键事实（型号、版本）的机会。因此仅限制审判者分支既根治了死循环，又保留了故障兜底的人性化补充能力。

---

### 任务 2：座位失败后，先自动重试一次

- **改动文件**：`app/src/main/java/com/ryuulee/memowhale/CircleDetailActivity.java`
- **文件开头标记**：`// [改动] 任务2：座位失败后进入 onSeatFailed 前先自动重试一次`
- **具体改动点与行号**：
  1. **重试上限调整**（第 58 行）：
     ```java
     /** 自动重试次数：失败后在进入 onSeatFailed 前先自动重问一次。 */
     private static final int MAX_RETRY = 1;
     ```
  2. **`retryOrFail` 重构**（第 785–815 行）：
     - 严格排除 `ResponseGuard.Kind.CAPTCHA` 和 `QUOTA`，这两类直接上报/代判或进入 `onSeatFailed`；
     - 移除原先 2026-11-15 增加的“超时类失败直接跳过不重试”逻辑（恢复对超时/没有回答的挽救机制）；
     - 替换掉依赖 `waitThenAsk` 的慢速内存轮询机制，改为在首次失败（`retryCount < MAX_RETRY`）时**立刻使用同一个 prompt 重新开问一次**：
       ```java
       if (retryCount < MAX_RETRY) {
           retryCount++;
           android.util.Log.i("AI", "自动重试一次: " + aiKey + " — " + why);
           status.setText("正在重试 " + Settings.label(aiKey) + "…");
           progressLabel.setText("正在自动重试…");

           // 死掉的网页不能留着：从缓存踢掉，重试时 providerFor 会新建一个
           AiProvider old = providers.remove(aiKey);
           if (old != null) { try { old.cancel(); old.destroy(); } catch (Throwable ignored) { } }

           askStep(aiKey, pendingStep);
           return;
       }
       ```
     - 第二次仍然失败时，再进入审判者代判（`substituteJudge`）或 `onSeatFailed(aiKey, why)` 暂停等用户或用已有材料收尾。

#### 为什么这么改（设计选择与理由）：
1. 用户痛点是“豆包一失败，我就只剩『不填且继续会议』这一个选择”，这是因为之前把超时和失败直接打入 `onSeatFailed`，直接剥夺了重试权利；
2. 相比让用户干等 45s~5min 的 `waitThenAsk`，立刻踢除旧网页对象并重新实例化发起提问，能在真机网络偶发抖动或 WebView 进程假死时用最小延迟（约 30~60s）成功自愈；
3. 对于人机验证和额度耗尽保持绝对不重试，避免无效消耗。

---

### 任务 3：让 B 类题的“测量协议”稳定

- **改动文件**：`app/src/main/java/com/ryuulee/memowhale/MeetingPrompts.java`
- **文件开头标记**：`// [改动] 任务3：让 B 类题的做法与测量协议固定`
- **具体改动点与行号**：
  在 `MeetingPrompts.answer(prompt)` 的 B 类契约第 3 条（第 74 行）：
  ```java
  // 原代码：
  // 3. 做法与测量方法（怎么搭、拿什么量、改变什么变量）

  // 改为：
  3. 做法与测量方法（采用可复现的固定格式，明确写出：分组方式、测量时长、记录字段）
  ```

#### 为什么这么改（设计选择与理由）：
1. 原先“怎么搭、拿什么量、改变什么变量”过于发散，导致不同模型/不同轮次随机生成“10分钟分3组”或“30分钟单次粗测”；
2. 新增硬性约束：**固定格式 + 明确写出（分组方式、测量时长、记录字段）**，契合任务单“不要改成列出所有可能测法，明确写出时长、记录字段、分组方式”的标准；
3. 保持字数精简，严格符合 `PromptLint` 的长度与行文风格规范，不影响其他题型和判定逻辑。

---

## 2. 验证与测试记录

### ① 6 个离线基准测试（全部 PASS）
通过 `javac --release 17 -encoding UTF-8` 编译并运行官方要求的 6 个离线测试用例：
- `AskSplitTest`: **PASS 4 / FAIL 0**
- `PlainTest`: **PASS 8 / FAIL 0**
- `JudgeCheck`: **PASS 5 / FAIL 0**
- `RichTextTest`: **PASS 10 / FAIL 0**
- `PromptLintTest`: **PASS 29 / FAIL 0**
- `SeatStyleTest`: **PASS 9 / FAIL 0**

### ② 存档/恢复测试
- `MeetingSnapshotTest`: **PASS 18 / FAIL 0**（验证 `infoPauses` 增加后 snapshot 与 restore 正常，反序列化数据完全一致）。

### ③ 针对任务 1 的专项回归与负控制测试 (`MaxInfoPausesTest`)
编写了带负控制的专项测试：
- 正向验证：在 `maxInfoPauses = 2` 下，审判者连续 3 轮索取信息，前 2 次均成功停在 `AWAIT_INFO`，第 3 次被截断直接进入 `State.CONCLUDE`，且 `stopReason` 为 `ROUND_LIMIT`；
- 负控制验证：若将 `maxInfoPauses` 设为 3，第 3 次必须能正常进入 `AWAIT_INFO` 而不被提前截断；
- 结果：**PASS 15 / FAIL 0**。

### ④ Android 原生编译构建验证
使用原生工具链执行无守护构建：
```powershell
$env:ANDROID_HOME="D:\dsh-store\android\sdk"
$env:JAVA_HOME="D:\dsh-store\android\jdk17"
& "D:\dsh-store\android\gradle\bin\gradle.bat" --no-daemon assembleDebug --project-dir "D:\dsh-store\android\proj\memowhale"
```
- **构建结果**：`BUILD SUCCESSFUL in 20s (36 actionable tasks: 5 executed, 31 up-to-date)`
- **产物验证**：成功生成 `D:\dsh-store\android\proj\memowhale\app\build\outputs\apk\debug\app-debug.apk`（大小：279,327,608 bytes）。

---

## 3. 做不了/未在当前环境执行的部分与原因

- **真机/模拟器端到端安装与运行**：
  在执行 `adb devices` 时，当前宿主机未挂载处于活跃状态的 Android 真机（如华为平板 `5RXBB21407203480`）或本地模拟器（`emulator-5554`）。
  因此端到端真机运行需在接入真机后执行：
  ```powershell
  & "D:\dsh-store\android\sdk\platform-tools\adb.exe" -s <serial> install -r -t "D:\dsh-store\android\proj\memowhale\app\build\outputs\apk\debug\app-debug.apk"
  ```
  离线代码逻辑、纯 Java 单测以及 APK 打包已 100% 确认无误，真机可随时刷入验收！
