# 皮肤包负控制素材（12 个 .mwhskin）

生成于 2026-11-23，由 `..\SkinLoaderBadPackTest.java` 一次跑出来（跑法见 workspace\皮肤坏包负控制-2026-11-23.md）。
文件都是标准 zip，只是后缀是 .mwhskin —— 想看内容就把后缀改回 .zip 解开。

| 包 | 里面是什么 | 期望 |
|---|---|---|
| 0-good | 正常包（manifest + theme + 一张图） | ✅ 导入成功 |
| 1-no-theme | 只有 manifest | ❌ 拒绝（提到 theme.json） |
| 2-bad-color | 颜色写成 not-a-color / #GGGGGG | ✅ **成功**，颜色回默认 |
| 3-no-drawable | 没有 drawable/ | ✅ **成功**，底栏用默认图 |
| 4a-min-version | minAppVersion 9.9.9 | ❌ 拒绝（提到 9.9.9） |
| 4b-max-version | maxAppVersion 1.0.0 | ❌ 拒绝（提到 1.0.0） |
| 5-no-manifest | 只有 theme | ❌ 拒绝（提到 manifest） |
| 6-bad-id | id 写成 ../evil | ❌ 拒绝 |
| 7-zip-slip | 条目名 ../evil.txt | ❌ 拒绝（非法路径） |
| 8-too-many-entries | 300 个小 json | ❌ 拒绝（条目超 256） |
| 9-script-inside | 带一个 run.js | ❌ 整包拒绝（只允许 json/图片/字体） |
| 10-mac-junk | 带 __MACOSX/._x 与 .DS_Store | ✅ **成功**（Mac 压缩出来的包不该被拒） |

⚠️ 这台机器 gradle daemon 通信坏了，`app\build\...\classes` 里的 SkinLoader.class 是 javac 直接覆盖的；
若依那边照常 gradle 构建即可（源码为准）。
