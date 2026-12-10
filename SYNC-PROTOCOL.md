# 备忘鲸 / NEXUS · 两份工作区交替同步协议（2026-11-25 起）

## 唯一事实来源

```
我的工作区   D:\dsh-store\android\proj\memowhale        ← 正线（NEXUS 4001 起）
她的工作区   D:\gemini-workspace\memowhale-gamma        ← 镜像（同步后同版）
备份         …\memowhale.bak-beta21-20261125 / …\memowhale-gamma.bak-gamma13-20261125
```

**没有 git**，所以"谁是正线"不靠分支，靠：① 版本号 ② SYNC-MANIFEST.txt 里的源码指纹。

## 交替规则（每次都要走完）

```
1. 改动的人：改完 → 升 versionCode（+1，或按语义）+ 改 versionName
2. 改动的人：自己跑通  gradle assembleDebug  与  tools\run-tests.ps1（必须 FAIL=0、无 CRASHED）
3. 改动的人：本地 robocopy 备份一份（*.bak-<版本>-<日期>）
4. 同步：powershell -ExecutionPolicy Bypass -File D:\dsh-store\tools\memowhale-sync.ps1 -To ruoyi
         （她改完则是 -To ruoli，即她的仓 → 我的正线）
5. 接收方：读两边 SYNC-MANIFEST.txt，比 versionCode 与 javaAggSha256；一致 = 同步成功
```

## 硬规矩

```
· 同步前必须看 manifest：两边 versionCode 不同、且你不知道谁新 ⇒ 先问，别覆盖。
· 双方同时改了同一文件 ⇒ **版本号小的让位**；小的一方先把差异贴出来（不要盲烤）。
· 同步脚本只覆盖源码/资源/测试，不动 build / .gradle / .kotlin / 备份目录。
· assets\model-cn.zip 239MB 两边都有：不要重复拷、不要删（脚本已按整目录同步，只拷一次）。
· 不跳过测试就同步 —— 一次红测试会同时污染两个工作区。
· 大改前一律先备份（robocopy 源 → *.bak-<版本>-<日期>，排除 build/.gradle/.kotlin）。
```

## 现在的状态

```
2026-11-25 21:30  正线已提为 NEXUS 4001；两份工作区已同版（java 61 个，7 个逻辑文件哈希一致）。
```