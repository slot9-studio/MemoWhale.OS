<div align="center">

# 🐳 memowhale.os · 备忘鲸

**By SlotNine Lab · 第九格**

*A pure-local, zero-cost Android memo & multi-AI roundtable workspace wrapped in a retro 16-bit cyber OS.*

![Platform](https://img.shields.io/badge/Platform-Android-5EEAD4?style=flat-square)
![Architecture](https://img.shields.io/badge/Data-100%25_Local_&_Offline-A78BFA?style=flat-square)
![API Cost](https://img.shields.io/badge/Paid_API_Keys-Zero-F472B6?style=flat-square)
![Footprint](https://img.shields.io/badge/Lite_APK-~21_MB-FDE047?style=flat-square)

</div>

---

## 🆕 What's New in v1.2.1 | 本版新增

- **图文备忘**: photos can be attached to a memo round (auto-compressed to <=1280 px, EXIF-corrected). The DeepSeek direct channel reads them as **vision input** and answers about the picture itself. Presets support image records too, and 「修改」 can add or remove images.
- **Wallet ledger**: a one-field spend log (amount only, no categories) with **daily / weekly / monthly quota modes**, a natural-week strip and a month calendar you can flip — tap any day to see that day's entries.
- **Persistence & backup**: images live under files/memo_images/ and are included in backup/restore; orphaned image files are swept automatically.

---

## 💡 Philosophy | 设计理念

**memowhale.os** is built around one uncompromising rule: **no paid API keys, no cloud servers, and zero telemetry**.

Every memo, multi-AI roundtable transcript, encrypted note, pixel sketch, and local reminder lives strictly on your own device.

> **零付费 API · 零云端上传 · 100% 本机掌控**  
> 一款披着 16-bit 复古赛博系统外衣的 Android 离线备忘与多 AI 圆桌工作台。你的每一条灵感、会议推演记录、加密日记与像素涂鸦，永远只保存在你自己的手机里。

---

## ✨ Core Features | 核心功能

### 1. 📝 Memos & Multi-AI Roundtable (`备忘 · 预设 · 圆桌`)
- **Multi-Round AI Roundtable**: Orchestrate structured discussions, cross-examinations, and synthesized verdicts across multiple mainstream AI web sessions directly on-device—zero API billing required.
- **Custom Presets (`预设`)**: One-tap reusable prompt templates and roundtable role configurations.
- **Image Memos (图文备忘)**: Attach photos to a round; the DeepSeek direct channel answers about the picture, not just the text.
- **Quota Bill (`bill.log`)**: Clear per-session tracking of model calls and fallback substitutions.

### 2. 🖥️ `MEMO_OS // P5` Retro Pixel Toolbox (20 Local Utilities)
A crisp, `NEAREST`-filtered 16-bit desktop packed with self-contained offline tools:

| Category | Tools |
| :--- | :--- |
| **Productivity** | **Wallet Ledger (wallet.ledger: daily/weekly/monthly quotas + calendar)**, Local Reminders (`remind.bell` via non-exact alarms), Markdown Export (`export.md`), Full-Text Search (`find.exe`), JSON Backup & Restore (`backup.zip`), Recycle Bin (`trash.bin`), System Self-Check (`health.exe`) |
| **Security** | AES-256-GCM Encrypted Vault (`vault.sec` with auto-lock), 24-Algorithm Crypto Lab (`cipher.key`) |
| **Creation & Fun** | Fullscreen Pixel Sketchpad & Draft Gallery, Perler-Bead Pattern Generator (`perler.px`), Martian Text Converter (`mars.txt`), Classic Vertical STG Mini-Game |

### 3. 🐾 What's Inside Slot #9? (`dev.cat` & `album.cat`)
Tucked quietly inside the 9th slot of the toolbox lies an entire offline visual novel & desktop-companion experience—requiring zero network and zero extra quota:
- **240+ Handcrafted Solo & Dual-Character Dialogues** with multi-gesture interactions (tap, headpat, rapid-tap catch, pinch-to-swap outfits).
- **Real-Time Day/Night Studio Backdrops** that shift naturally with your local clock.
- **Pure-Code 8-Bit Chiptune SFX** synthesized at runtime via Android `AudioTrack` (+0 KB audio assets).
- **Daily Pixel Tarot & Collectible CGs** (`album.cat`), plus a secret, fully reversible *Otherworld* storyline waiting for curious explorers who push things a little too far...

---

## 🛡️ Privacy & Technical Notes | 隐私与工程原则

- **No External Backend**: All storage uses local JSON & `SharedPreferences` files (wallet.json plus memo images, `memos.json`, `meetings.json`, `reminders.json`, `shooter.json`).
- **Crisp Micro-Pixel Pipeline**: Bitmap filtering is explicitly disabled (`inScaled = false`, `setFilterBitmap(false)`) to preserve authentic 16-bit pixel clusters.
- **609 Regression Tests**: Core data, scoring, retry policies, and skin-pack loaders are covered by local automated unit tests.

---

<div align="center">

Made with 💜 by **SlotNine Lab (第九格)** · *Where anything can be pushed a little too far.*

</div>
