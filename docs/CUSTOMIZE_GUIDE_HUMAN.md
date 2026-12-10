# 备忘鲸（MemoWhale）自制教程 · 给人类看的版本

欢迎来到备忘鲸的 DIY 工坊！不管你是想给软件换一套专属配色和表情包，还是想给「工具箱」「小游戏」「联系开发者」大改人设与剧情，这篇指南会按 **从简单到进阶** 的顺序一步步讲清。

> 💡 **懒人捷径**：如果你手头有 AI 编程助手（Antigravity / Claude Code / Cursor / Codex 等），直接切到本页顶部的 **「🤖 给 Agent 看」** 标签，点一下 **「复制全文」** 丢给它，告诉它你想做成什么风格，它就能照着工程规范自动帮你生成完整皮肤包或改好源码！

---

## 一、零代码热换皮：制作 `.mwhskin` 皮肤包

不需要装开发工具，也不用重新打包 APK！只要准备一个文件夹，打成 `.zip` 压缩包再把后缀改成 **`.mwhskin`**，放进手机里即可热切换。

### 1. 皮肤包目录结构

```text
my-theme.mwhskin（本质是标准 ZIP，不要多套一层外层文件夹！）
├── manifest.json          ← 必填：皮肤名称、ID、作者与版本
├── theme.json             ← 必填：颜色、圆角、字号、渲染模式、动效开关
├── fonts/
│   └── main.ttf           ← 可选：自定义全局字体（.ttf 或 .otf）
└── drawable/              ← 可选：想换哪张图就放哪张，没放的自动用默认图！
    ├── icon_memo.png      ← 底栏「备忘」图标（激活态加 _active）
    ├── icon_preset.png
    ├── icon_circle.png
    ├── icon_mine.png
    ├── icon_tool.png
    ├── bar_top.png        ← 顶栏背景贴图
    ├── bar_bottom.png     ← 底栏背景贴图
    ├── card_bg.png        ← 卡片通用背景贴图
    ├── banner_deepseek.png ← 「我的」页 AI 入口门卡（支持 6 家）
    ├── seat_deepseek_idle_opt.png ← 圆桌 AI 8 态表情包
    ├── seat_bg_deepseek.png       ← 圆桌 AI 席位背景板
    ├── dango_deepseek.png         ← 归档卡片右下角团子头像
    ├── os_icon_shooter.png        ← 「工具」页 20 枚桌面图标任意替换！
    ├── western_ruoli_idle_0.png   ← 《西方Project》角色精灵图也能热换！
    ├── ruoyi_dev_happy.png        ← 「联系开发者」角色立绘也能热换！
    └── cg_arcade_western_lunatic.webp ← 街机 / 回忆册 CG 也能热换！
```

### 2. 硬性安全规矩（违反会被自动拒收，保留旧皮肤不崩溃）
- 解压后总大小 **≤ 20 MB**，文件总数 **≤ 256 个**。
- 只允许 `.json` / `.png` / `.jpg` / `.jpeg` / `.webp` / `.ttf` / `.otf` 文件，禁止夹带任何脚本或可执行文件。
- `manifest.json` 里的 `id` 只能用英文字母、数字、`.`、`_`、`-`（1～64 字符），不能写中文或空格。
- `manifest.json` 和 `theme.json` 必须直接放在压缩包**根目录**下。

### 3. 最小可用 `manifest.json` 示例

```json
{
  "id": "sakura-milk-tea",
  "name": "樱花奶茶日间皮",
  "author": "你的名字",
  "version": "1.0.0",
  "minAppVersion": "1.0.0",
  "description": "柔和奶油粉白扁平风主题"
}
```

### 4. `theme.json` 配色与动效怎么写（漏写的项会自动回退默认值）

```json
{
  "page": "#FFF7FA",
  "surface": "#FFFFFF",
  "surfaceAlt": "#FCEEF4",
  "border": "#F2CFE0",
  "divider": "#F5DCE8",
  "text": "#2A1F2D",
  "textMuted": "#7A647B",
  "textDim": "#A893A9",
  "accent": "#E85D9E",
  "accentAlt": "#47B5B8",
  "accentPink": "#FF7BB0",
  "onAccent": "#FFFFFF",

  "ok": "#2EAD74",
  "warn": "#E69C24",
  "err": "#E54865",
  "info": "#3B82F6",

  "seat": {
    "optimizer": "#47B5B8",
    "answererA": "#E85D9E",
    "answererB": "#8B5CF6",
    "judge": "#E69C24"
  },

  "shape": {
    "radiusCard": 14,
    "radiusButton": 12,
    "stroke": 2
  },

  "space": { "xs": 4, "sm": 8, "md": 12, "lg": 16, "xl": 22 },

  "typography": {
    "titleSize": 18,
    "bodySize": 14,
    "metaSize": 11,
    "monoSize": 12,
    "lineSpacing": 4
  },

  "style": {
    "mode": "flat",
    "rainbowSelected": false,
    "scanlineAlpha": 0,
    "ambientGlow": false,
    "ambientGlowAlpha": 0,
    "statusBarLight": true
  },

  "motion": {
    "enable": true,
    "pageTransition": "fade",
    "durationMs": 200,
    "splash": "fade",
    "splashDurationMs": 260
  }
}
```

**几个关键视觉开关说明：**
- `style.mode`：填 `"pixel"` 是 8-bit 赛博微像素硬边风（所有贴图关双线性滤波、边缘锐利）；填 `"flat"` 是现代平滑圆角风（圆角生效、贴图平滑抗锯齿）。
- `style.scanlineAlpha`（`0~255`）：暗夜 CRT 扫描线网格透明度；日间浅色皮建议写 `0`。
- `style.ambientGlow` & `ambientGlowAlpha`（`0~140`）：背景流动的大正三角霓虹浪潮开关与浓度。
- `style.rainbowSelected`：选中卡槽是否开启「无敌星」流动彩虹边。
- `style.statusBarLight`：浅色皮肤填 `true`（状态栏黑字），深色皮肤填 `false`（状态栏白字）。

### 5. 如何在手机上导入与切换
1. 打开备忘鲸 → 底部点 **「我的」** → 滑到 **`SKIN_PACK.SYS // 皮肤`** 窗口。
2. 点 **`[ 导入皮肤包 ]`**，选中你的 `.mwhskin`（或 `.zip`）文件。
3. 导入成功后，在下方列表点对应皮肤的 **「应用」** 立即换肤；随时可点 **`[ 恢复默认皮肤 ]`** 一键还原。
> 注意：AI 圆桌会议正在发言时，为保护画布会暂时锁定换肤，等本场结束即可切换。

---

## 二、全站动效是怎么做出来的？

备忘鲸所有动效都不靠笨重的第三方动画库，而是用**纯代码轻量自绘 + 自主 VSync 刷新**实现的，既省体积又不会被系统「关闭动画缩放」搞坏：

1. **底部切页转场（`motion.pageTransition`）**：
   - `"dissolve"`：把旧页面快速截成轻量缩略图，叠加在顶层用 8-bit 像素方块溶解 + 双色光刀扫过揭开新页（默认 `235ms`）。
   - `"fade"`：丝滑淡出切换。
   - `"slide"`：横向滑入揭幕。
   - `"none"` 或 `motion.enable = false`：零延迟瞬间硬切。
2. **冷启动开屏动画（`motion.splash`）**：
   - `"pixel_burst"`：8-bit 彩色像素块瞬间迸发铺满后溶解进入首页；也可改为 `"fade"` 或 `"none"`。
3. **赛博流光与微动效**：
   - 主页/工具页背景由 `AmbientNeonGlowView` 绘制缓慢流动的亮青大三角浪潮；
   - 「我的」页直连状态台内置 4 色微像素数据流（常态细流 → 单测爆发 → 全体放流 → 测完 2.8 秒指数缓衰）；
   - 如需彻底省电，在 **软件信息 / 我的** 里打开 **「⚡ 省电模式 · 减少动效」** 即可一键跳过所有切页与坐席动画。

---

## 三、工具栏 & P5 终端桌面怎么自制？

### 1. 只换工具图标与风格（免编译，用 `.mwhskin`）
把 `64×64` 或 `128×128` 透明背景 PNG 放进皮肤包的 `drawable/` 下，用下面对应的名字就能直接替换「工具」桌面的图标：
- `os_icon_trash`（回收站）、`os_icon_about`（软件信息）、`os_icon_selfcheck`（自检）、`os_icon_backup`（备份）
- `os_icon_export`（导出）、`os_icon_remind`（提醒）、`os_icon_bill`（账单）、`os_icon_search`（搜索）
- `os_icon_shooter`（街机模式）、`os_icon_decider`（随机决定器）、`os_icon_maimai`（舞萌小助手）
- `os_icon_paint`（画板）、`os_icon_basket`（画篓子）、`os_icon_perler`（拼豆）、`os_icon_martian`（火星语）
- `os_icon_vault`（保险箱）、`os_icon_crypto`（加密室）、`os_icon_devcat`（联系开发者）、`os_icon_album`（回忆册）
- 底部 5 个导航图标：`icon_memo` / `icon_preset` / `icon_circle` / `icon_mine` / `icon_tool`（各自再加 `_active` 即选中态图标）。

### 2. 想往「工具」桌面加一个全新工具（需要改源码）
工具桌面（`ToolboxActivity.java`）已经封装成了插件式网格，新增工具只需 3 步：
1. 写好你的新页面 `MyToolActivity.java`，并在 `AndroidManifest.xml` 里注册 `<activity android:name=".MyToolActivity" />`；
2. 放一张 `res/drawable-nodpi/os_icon_mytool.png`；
3. 在 `ToolboxActivity.java` 的 `buildUi()` 里加一行：
   `addModule("我的工具", "my.exe", "mytool", v -> startActivity(new Intent(ToolboxActivity.this, MyToolActivity.class)));`
   它就会自动排进 3 列赛博桌面网格！

---

## 四、最复杂的两大模块：小游戏 &「联系开发者」能怎么改？

很多人以为小游戏和「联系开发者」写死了改不动，其实备忘鲸已经把**美术素材、剧本 JSON、游戏逻辑**分成了三层，按你的动手能力选一层改就行：

### 层级 A：只换皮换脸（免编译！直接塞进 `.mwhskin` 的 `drawable/`）
- **《西方Project》换主角 & 换 BOSS**：
  - 自机（鲸若离）3 张透明 PNG（推荐 `256×256`）：`western_ruoli_idle_0`、`western_ruoli_idle_1`、`western_ruoli_left`（右移会自动水平镜像，只需画左倾一张！）
  - BOSS（猫若依）3 张透明 PNG：`western_ruoyi_idle`（待机）、`western_ruoyi_cast`（施法）、`western_ruoyi_dash`（左冲，右冲自动镜像）
- **街机双结局 CG**：`cg_arcade_western_lunatic`、`cg_arcade_thunder_10k`（推荐 `426×240` 无损像素 WebP 或 `1280×720` 宽图）
- **「联系开发者」换角色 / 换房间 / 换回忆册**：
  - 换角色表情立绘：`ruoyi_dev_sleep`（熟睡）、`ruoyi_dev_happy`（开心）、`ruoyi_dev_shy`（害羞）、`ruoyi_dev_proud`（得意）、`ruoyi_dev_coding`（敲代码）、`ruoyi_dev_shock`（惊吓）、`ruoyi_dev_pout`（鼓嘴）、`ruoyi_dev_think`（思考）、`ruoyi_dev_yandere`（病娇）、`ruoyi_dev_shadow_99`（99% 黑化）等；
  - 换 3 套换装：`ruoyi_outfit_maid` / `ruoyi_outfit_sailor` / `ruoyi_outfit_street`；
  - 换昼夜 4 时段背景：`bg_devcat_morning` / `bg_devcat_afternoon` / `bg_devcat_sunset` / `bg_devcat_night`；
  - 换 6 张每日运势签（`fortune_*`）与 6 张信件/周年 CG（`cg_letter_lv02/05/08/12/15`、`cg_sister_lv20`）！

### 层级 B：改纯文本 JSON 剧本（不用懂 Java，改完重打包即可换掉整个角色灵魂！）
- **`app/src/main/assets/devcat_topics.json`**：单人 180 题库 / 540 选项全在这个 JSON 里！直接改里面的 `text`（开场白）、`choices[].label`（选项）、`reply`（回复）和 `delta`（好感/活力/傲娇/黑化四维增减），就能把猫若依彻底改造成你自己的 OC 或虚拟搭档。
- **`app/src/main/assets/dev_cat_sister_topics.json`**：双人 60 条同台相声剧本，直接改 `openLine` / `beat1Line` / `beat2Line` 就能写新双人互动。

### 层级 C：深度魔改玩法与数值（改源码，推荐直接交给 AI Agent！）
- **魔改《西方Project》弹幕与符卡**（`ShooterDodgeView.java`）：
  - 顶部常量区直接改自机射速 `WEAK_FIRE_MS`（当前 `480ms`）、同屏上限 `MAX_SHOTS`（`1200`）、7 张符卡名 `SPELL_NAMES`；
  - `emitNonSpell()` 和 `emitSpellCard()` 里内置了「曲线偏转 `omega`」「加减速 `speedMul`」「悬停蓄力绽放 `freezeMs`」「左右屏边反射 `bounces`」四大弹幕积木，任意组合就能发明全新符卡！
- **魔改《雷霆战机》**（`ShooterView.java`）：纯 Canvas 绘制，改敌机波次、弹幕速度、10,000 分 `404 OVERLORD` 魔王血量与 DDL 战败小剧场。
- **魔改街机结局剧情与成就**（`ShooterActivity.java` + `DevCatMeta.java`）：可改通关触发条件、4 句可重复剧情台词和成就文案。
- **魔改 8-bit 芯片音效**（`DevCatSfx.java`）：纯代码合成方波/三角波/白噪声，改频率数组就能自己谱曲！

---

## 五、给 AI Agent 下单的一句话模板

把 **「🤖 给 Agent 看」** 页面的全文复制给你的 AI，再附上一句你的想法，例如：
> 「请先完整阅读上面这份备忘鲸 Agent 自制规范。帮我制作一套叫『深海薄荷』的 `.mwhskin` 皮肤包，包含 `manifest.json`、`theme.json` 和 5 个底栏像素图标，按规范打包校验后输出到桌面。」
> 或：
> 「请按备忘鲸 Agent 规范，帮我把《西方Project》第 1 张符卡改成樱花瓣螺旋弹幕，并把『联系开发者』的前 10 道题改成我的自定义人设，改完跑通 609 项单测并打包。」
