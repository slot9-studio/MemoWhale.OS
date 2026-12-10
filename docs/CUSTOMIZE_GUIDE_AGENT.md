# MemoWhale (备忘鲸) Customization & Modding Spec — FOR AI AGENTS

> **Target Audience**: AI Coding Agents (Antigravity, Claude Code, Codex, Cursor, etc.).
> **Spec Version**: `v1.0.1` (aligned with `SkinPack v1.1`, `versionCode >= 4123`, `609` offline tests).

---

## 0. Canonical File Locations & Discovery Paths

| Location | Path | Purpose |
| :--- | :--- | :--- |
| **Source Repo (this doc)** | `docs/CUSTOMIZE_GUIDE_AGENT.md` | Agent spec in source tree |
| **Source Repo (human doc)** | `docs/CUSTOMIZE_GUIDE_HUMAN.md` | Human tutorial in source tree |
| **APK Asset (Agent doc)** | `app/src/main/assets/guides/CUSTOMIZE_GUIDE_AGENT.md` | Packaged inside APK |
| **APK Asset (Human doc)** | `app/src/main/assets/guides/CUSTOMIZE_GUIDE_HUMAN.md` | Packaged inside APK |
| **Android Device Export** | `/Android/data/com.ryuulee.memowhale/files/guides/CUSTOMIZE_GUIDE_AGENT.md` | Auto-exported on opening the in-app guide (readable via ADB/file manager) |
| **ADB Pull Shortcut** | `adb pull /sdcard/Android/data/com.ryuulee.memowhale/files/guides/CUSTOMIZE_GUIDE_AGENT.md .` | Pull directly from connected Android device |

### Hard Invariants (DO NOT VIOLATE)
1. **Never break persisted JSON schemas** in `MemoStore`, `MeetingStore`, `PresetStore`, `FolderStore`, `TrashStore`, `PaintStore`, `VaultStore`, `ShooterStore`, `DevCatStore` (backward-compatible fields only).
2. **Never add paid API key flows or `RECORD_AUDIO` permission** (voice input was permanently removed in `4118`; system IME handles dictation).
3. **Never touch `res/drawable-nodpi/cg_*.webp` back to `.png`** — CGs are lossless `426×240` Hi-Bit WebP (`~50 KB` each) rendered with `setFilterBitmap(false)`.
4. **Always run clean build after asset/res changes**: `gradle clean assembleDebug --no-daemon`, then run full offline tests `tools/run-tests.ps1` (must remain `FAIL=0`).

---

## 1. Zero-Compile Hot Modding: `.mwhskin` Skin Pack Contract (`v1.1`)

Implemented in:
- `app/src/main/java/com/ryuulee/memowhale/ui/SkinPack.java` (immutable theme value object + JSON parser + safe clamping)
- `app/src/main/java/com/ryuulee/memowhale/ui/SkinLoader.java` (ZIP validator, extractor to `files/skins/<id>/`, installer, switcher)
- `app/src/main/java/com/ryuulee/memowhale/ui/UiTheme.java` (singleton theme holder + meeting-lock guard `isMeetingLocked()`)
- `app/src/main/java/com/ryuulee/memowhale/MineActivity.java` (`SKIN_PACK.SYS` UI entry)

### 1.1 Archive Validation Rules (`SkinLoader.java`)
- Format: Standard ZIP renamed `.mwhskin` (or `.zip`). **Files must be at archive root** (no extra parent wrapper folder).
- Limits: `MAX_UNZIPPED_BYTES = 20 MB`, `MAX_ENTRIES = 256`.
- Allowed file extensions (entire pack rejected if any other extension exists): `^.*\.(json|png|jpe?g|webp|ttf|otf)$` (case-insensitive).
- Path traversal (`..`) rejected (zip-slip safe).
- Required root files: `manifest.json` AND `theme.json`.
- `manifest.json.id` regex: `^[a-zA-Z0-9._-]{1,64}$`.
- Version check: `minAppVersion` / `maxAppVersion` compared via `SkinPack.compareAppVersion(appVersion, bound)`.
- Optional custom font: exact path `fonts/main.ttf` (loaded via `Typeface.createFromFile`).
- Optional bitmaps: `drawable/<key>.(png|webp|jpg)` → mapped into `SkinPack.bitmaps` with key = filename **without extension**. Single corrupt image is skipped safely without rejecting the pack.

### 1.2 Complete `manifest.json` Schema
```json
{
  "id": "my-skin-id",
  "name": "Display Name",
  "author": "Author",
  "version": "1.0.0",
  "minAppVersion": "1.0.0",
  "maxAppVersion": "",
  "description": "Short description"
}
```

### 1.3 Complete `theme.json` Schema (with Defaults & Clamp Ranges)
All colors accept `#RRGGBB` or `#AARRGGBB`. Missing/invalid keys silently fall back to `neon-cat-8bit` defaults.

| Group | Key | Default (`neon-cat-8bit`) | Clamp / Allowed Values |
| :--- | :--- | :--- | :--- |
| **Base Colors** | `page`, `surface`, `surfaceAlt`, `border`, `divider`, `text`, `textMuted`, `textDim`, `accent`, `accentAlt`, `accentPink`, `onAccent` | Dark cyber-indigo palette (`#0B0A14` base, `#7B61FF` accent, `#5EEAD4` accentAlt, `#F472B6` accentPink) | `#RRGGBB` / `#AARRGGBB` |
| **Semantic** | `ok`, `warn`, `err`, `info` | Mint / Gold / Crimson / Sky | `#RRGGBB` / `#AARRGGBB` |
| **Roundtable** | `seat.optimizer`, `seat.answererA`, `seat.answererB`, `seat.judge` | Cyan / Pink / Violet / Gold | `#RRGGBB` / `#AARRGGBB` |
| **Shape** | `shape.radiusCard`, `shape.radiusButton`, `shape.stroke` | `0`, `0`, `2` (pixel mode) | `0..40`, `0..40`, `0..8` |
| **Spacing** | `space.xs`, `space.sm`, `space.md`, `space.lg`, `space.xl` | `4`, `8`, `12`, `16`, `22` | `0..48` |
| **Typography** | `typography.titleSize`, `bodySize`, `metaSize`, `monoSize`, `lineSpacing` | `18`, `14`, `11`, `12`, `4` | sizes `10..32`, lineSpacing `0..16` |
| **Font** | `font.main` | `""` (built-in `zpix.ttf`) | Relative path (actual loader reads `fonts/main.ttf`) |
| **Style** | `style.mode` | `"pixel"` | `"pixel"` (nearest-neighbor crisp) \| `"flat"` (anti-aliased smooth) |
| **Style** | `style.rainbowSelected` | `true` | `boolean` (animated rainbow border on selected AI slots) |
| **Style** | `style.scanlineAlpha` | `26` | `0..255` |
| **Style** | `style.ambientGlow`, `style.ambientGlowAlpha` | `true`, `34` | `boolean`, `0..140` |
| **Style** | `style.statusBarLight` | `null` (auto from `luminance(page)`) | `true` \| `false` \| `null` |
| **Motion** | `motion.enable` | `true` | `boolean` |
| **Motion** | `motion.pageTransition`, `motion.durationMs` | `"dissolve"`, `235` | `"dissolve"` \| `"fade"` \| `"slide"` \| `"none"`, `0..1000` |
| **Motion** | `motion.splash`, `motion.splashDurationMs` | `"pixel_burst"`, `320` | `"pixel_burst"` \| `"fade"` \| `"none"`, `0..1500` |

### 1.4 Complete Hot-Overridable `drawable/<key>` Asset Registry (`v1.0.1+`)
Drop any of these files into `drawable/<key>.png` (or `.webp`/`.jpg`) inside a `.mwhskin` ZIP to override live with ZERO Java compilation:

1. **Navigation & Chrome (`UiDrawables.java`)**:
   - `bar_top`, `bar_bottom`, `card_bg`
   - Bottom 5 tabs (paired with `_active` for selected state): `icon_memo`, `icon_preset`, `icon_circle`, `icon_mine`, `icon_tool` (+ `*_active`)
2. **AI Gate Banners & Roundtable (`UiDrawables.java` + `MineActivity.java` + `SectorView.java`)**:
   - Gate banners (`~4.29:1` wide): `banner_<p>` where `<p> ∈ {deepseek, doubao, glm, kimi, yuanbao, qwen}`
   - Seat 8-state sprites (`256×256` transparent PNG): `seat_<p>_<state>` (or `<p>_<state>`), `<state> ∈ {idle_opt, idle_a, idle_b, idle_judge, listen, think, await, done}`
   - Seat backgrounds: `seat_bg_<p>`
   - Archived card dango avatars (`128×128` transparent PNG): `dango_<p>`
3. **P5 Toolbox Desktop Icons (`UiDrawables.osDesktopIconDrawable`, `32×32`~`128×128` transparent PNG)**:
   - `os_icon_trash`, `os_icon_about`, `os_icon_selfcheck`, `os_icon_backup`, `os_icon_export`, `os_icon_remind`, `os_icon_bill`, `os_icon_search`, `os_icon_shooter`, `os_icon_decider`, `os_icon_maimai`, `os_icon_paint`, `os_icon_basket`, `os_icon_perler`, `os_icon_martian`, `os_icon_vault`, `os_icon_crypto`, `os_icon_devcat`, `os_icon_album`, `os_icon_app`, `os_icon_corrupt_mystery`
4. **Arcade Mini-Game Sprites & CGs (`ShooterDodgeView.java` + `ShooterActivity.java`)**:
   - Player Whale Ruoli (`256×256` transparent PNG, back-view; right-bank mirrors `left`): `western_ruoli_idle_0`, `western_ruoli_idle_1`, `western_ruoli_left`
   - Boss Cat Ruoyi (`256×256` transparent PNG, front-view; right-dash mirrors `dash`): `western_ruoyi_idle`, `western_ruoyi_cast`, `western_ruoyi_dash`
   - Arcade ending CGs (`426×240` lossless WebP recommended, 16:9): `cg_arcade_western_lunatic`, `cg_arcade_thunder_10k`
5. **Contact Developer (`dev.cat`) & Memory Album (`ContactDevActivity.java` + `DevCatAlbumActivity.java` + `AbyssWalkActivity.java`)**:
   - Backgrounds (`4` time-of-day windows): `bg_devcat_morning`, `bg_devcat_afternoon`, `bg_devcat_sunset`, `bg_devcat_night`
   - Ruoyi sprites: `ruoyi_dev_sleep`, `ruoyi_dev_wake`, `ruoyi_dev_happy`, `ruoyi_dev_shy`, `ruoyi_dev_proud`, `ruoyi_dev_pout`, `ruoyi_dev_shock`, `ruoyi_dev_think`, `ruoyi_dev_coding`, `ruoyi_dev_gamer`, `ruoyi_dev_parfait`, `ruoyi_dev_lantern`, `ruoyi_dev_cocoon`, `ruoyi_dev_yandere`, `ruoyi_dev_shadow_99`, `ruoyi_dev_cry_scolded`, `ruoyi_dev_aff_lv5`, `ruoyi_dev_aff_lv10`, `ruoyi_dev_aff_lv15_behind`, `ruoyi_dev_aff_lv15_knife`
   - Outfits: `ruoyi_outfit_maid`, `ruoyi_outfit_sailor`, `ruoyi_outfit_street`
   - Sister Ruoli sprites: `ruoli_ending_sleep`, `ruoli_ending_think`, `ruoli_glare`, `ruoli_impatient`
   - Abyss walk sequence (`6` frames): `ruoyi_abyss_walk_0` .. `ruoyi_abyss_walk_5`
   - Daily fortunes (`6` vertical cards): `fortune_berry_parfait`, `fortune_chill_whale`, `fortune_code_mage`, `fortune_gold_bell`, `fortune_ketchup_warn`, `fortune_star_cat`
   - Album CGs (`426×240` lossless WebP, 16:9): `cg_letter_lv02`, `cg_letter_lv05`, `cg_letter_lv08`, `cg_letter_lv12`, `cg_letter_lv15`, `cg_sister_lv20`

---

## 2. Animation & Rendering Engine Internals

| Component | Source File | Implementation Mechanism | How to Customize |
| :--- | :--- | :--- | :--- |
| **Tab Transitions & Cold Splash** | `ui/PixelTransition.java` | Captures fast bitmap snapshot of outgoing Activity into a non-blocking overlay on incoming Activity; drives frame-by-frame VSync (`postInvalidateOnAnimation`) immune to system `animator_duration_scale=0`. Respects `Settings.reduceMotion(ctx)` and `SkinPack.effectiveTransition()`. | Via `theme.json` `motion.*`, or add a new mode branch inside `TransitionOverlay.onDraw` / `SplashOverlay.onDraw`. |
| **Pixel Chrome & Neon Ambient Wave** | `ui/PixelArt.java` | `hackerCanvasBg` draws grid + scanlines (`sp.scanlineAlpha`); `AmbientNeonGlowView` renders diagonal bright-cyan 56dp triangle wave; `pixelCard` / `pixelWindow` / `pixelButton` draw 3D stepped 8-bit borders when `sp.isPixelMode()` else rounded `GradientDrawable`. | Adjust `style.*` & `shape.*` in `theme.json`, or edit drawables in `PixelArt.java`. |
| **Direct Status 4-Color Data Stream** | `MineActivity.java` + `ui/PixelArt.java` | Persistent `DirectRowHolder` updates in-place without resetting animation phase; flow intensity decays exponentially (`τ = 1.35s`) from burst back to `0.22` idle stream. | Edit palette/decay constants in `MineActivity.java` / `PixelArt.java`. |
| **Pixel Crispness Policy** | `UiDrawables.java`, `DevCatAlbumActivity.java`, `ShooterActivity.java` | `inScaled = false` on `BitmapFactory.Options`; `setFilterBitmap(false)` + `setAntiAlias(false)` for pixel art and `426×240` Hi-Bit CGs. | Set `style.mode = "flat"` in `theme.json` for smooth UI chrome; keep `false` for pixel sprites/CGs. |

---

## 3. Toolbar & P5 Desktop Modding (`BottomBar.java` & `ToolboxActivity.java`)

### 3.1 Adding a New Tool Tile to P5 Desktop
1. Create `com.ryuulee.memowhale.MyToolActivity` (extend `Activity`, apply `UiTheme.current()` + `BottomBar.build(this, BottomBar.TOOLBOX)`).
2. Register `<activity android:name=".MyToolActivity" android:exported="false" />` in `app/src/main/AndroidManifest.xml`.
3. Add `app/src/main/res/drawable-nodpi/os_icon_mytool.png` (transparent `64×64` or `128×128` pixel PNG).
4. In `ToolboxActivity.buildUi()`, append:
   ```java
   addModule("工具名", "my.exe", "mytool",
           v -> startActivity(new Intent(ToolboxActivity.this, MyToolActivity.class)));
   ```
   `DESKTOP_COLS = 3` handles automatic multi-row wrapping and left-aligned padding.

### 3.2 Customizing Bottom Navigation Bar (`BottomBar.java`)
- Fixed 5 tabs: `MEMOS`, `PRESET`, `CIRCLE`, `MINE`, `TOOLBOX`.
- Each tab calls `UiDrawables.createTabIconView(act, iconKey, fallbackSprite, on, sp)` and switches via `PixelTransition.switchTab(act, target, shouldFinish)`.
- When `RuoyiTakeover.isActive(act)` is true, `BottomBar` automatically switches to crimson otherworld styling.

---

## 4. Arcade Mini-Games Modding Map

### 4.1 Arcade Hall & Ending Dialogues (`ShooterActivity.java`)
- Manages Arcade Hall posters (`ThunderPosterView`, `WesternPosterView`), Trophy Shelf, and two repeatable achievement + 4-line story + CG callbacks:
  - `ACH_WESTERN_LUNATIC`: triggered on clearing all spells in `DIFF_LUNATIC` / `DIFF_EXTRA` / `DIFF_SPECIAL`.
  - `ACH_THUNDER_10K`: triggered on game-over with `score >= 10000` in Thunder Fighter.
- Landscape full-screen CG theater: `showFullscreenCgDialog(title, bmp, accent)` (defaults to 90° clockwise rotation, tap to hide caption bar, `⟳` toggle).

### 4.2 Thunder Fighter (`ShooterView.java` + `ShooterStore.java`)
- **Boundary**: Pure Canvas procedural rendering (dual-mode fighter, bell bullet-clear, sister wingmen, 10,000-pt `404 OVERLORD` boss, DDL-crushed cat defeat CG).
- Keep `ShooterStore` JSON format backward-compatible (`bestThunder`, `bestDodge`).

### 4.3 Western Project Touhou Boss Engine (`ShooterDodgeView.java`)
- **Core Constants**: `MAX_SHOTS = 1200`, `WEAK_FIRE_MS = 480L`, `HIT_R = 1.6f`, `GRAZE_R = 7.4f`, `SLOW_MS = 2000L`, `SLOW_SCALE = 0.20f`.
- **5 Difficulty Tiers** (`applyDifficultyTuning()`):
  - `DIFF_EASY (0)` 4 lives · 5 spells
  - `DIFF_NORMAL (1)` 3 lives · 5 spells
  - `DIFF_LUNATIC (2)` 3 lives · 5 spells
  - `DIFF_EXTRA (3)` 5 lives · 7 spells (`16s` non-spell, `30s`/`36s` spell)
  - `DIFF_SPECIAL (4)` 5 lives · 7 spells (`18s` non-spell, `34s`/`42s` spell)
- **Bullet Physics Primitives** (`addShotEx(...)`):
  - `omega`: angular turn per frame (curving petals/stars)
  - `speedMul`, `minSpd`, `maxSpd`: per-frame speed acceleration/deceleration
  - `freezeMs`: suspended charging bloom (non-lethal with shrinking halo ring until `freezeMs <= 0`)
  - `bounces`: wall-ricochet count off left/right screen borders
  - `lasers.add(new LaserWarn(x, y, ang, warnMs, color))`: dashed telegraph beam → laser volley
- **Adding/Editing Patterns**:
  - Update `SPELL_NAMES`, `SPELL_SUBS`, `PHASE_COLORS`, `emitNonSpell(idx, w, h, spd, fireScale)`, `emitSpellCard(idx, w, h, spd, fireScale)`, and `drawBossFamiliars(c, now)`.
  - Keep player/boss sprite hysteresis (`150ms` bank / `180ms` dash) so MOSS sprites never twitch.

---

## 5. Contact Developer (`dev.cat`) & Memory Album Modding Map

### 5.1 Zero-Java Script Modding (JSON Assets)

#### A. Solo Topic Bank — `app/src/main/assets/devcat_topics.json`
```json
{
  "version": 3,
  "count": 180,
  "death_count": 30,
  "topics": [
    {
      "id": "T001",
      "cat": "开发",
      "title": "Topic Title",
      "sprite": "coding",
      "mood": "DEV LOG",
      "text": "Opening dialogue line...",
      "choices": [
        {
          "label": "Choice button text",
          "sprite": "shy",
          "mood": "SHY ♥",
          "reply": "Character response...",
          "delta": [6, 4, 4, -6],
          "fx": "♥♥ 暴击",
          "yandere": false
        }
      ]
    }
  ]
}
```
- `delta` order: `[affection, energy, tsundere, yandere]`.
- `sprite` short keys map via `DevCatScript.java` to `ruoyi_dev_<key>` (e.g., `happy`, `shy`, `proud`, `pout`, `shock`, `think`, `coding`, `gamer`, `parfait`, `lantern`, `yandere`, `aff_lv5`, `aff_lv10`, `aff_lv15_behind`, `aff_lv15_knife`).
- Validate strict UTF-8 JSON before packaging!

#### B. Dual-Sister Topic Bank — `app/src/main/assets/dev_cat_sister_topics.json`
```json
[
  {
    "id": "S001",
    "title": "Topic Title",
    "cat": "幕后",
    "yandere": false,
    "ruoyiSprite": "ruoyi_dev_proud",
    "ruoliSprite": "ruoli_ending_think",
    "openSpeaker": "ruoyi",
    "openLine": "...",
    "choices": [
      {
        "label": "...",
        "ruoyiSprite": "ruoyi_dev_happy",
        "ruoliSprite": "ruoli_ending_think",
        "beat1Speaker": "ruoli",
        "beat1Line": "...",
        "beat2Speaker": "ruoyi",
        "beat2Line": "...",
        "dAff": 5, "dEng": 4, "dTsun": 0, "dYan": -2
      }
    ]
  }
]
```

### 5.2 Core Java Files for Deep `dev.cat` Modding
- `ContactDevActivity.java`: main VN stage, 20-tap wake sequence, pinch-zoom outfit swap, 4-period day/night background, yandere overlay, dual-sister mode switcher.
- `DevCatMeta.java`: level curve, 5 letters + Lv.20 sister CG metadata (`RuoyiLetter`), achievements (`ACH_*`), daily fortunes, `saveLetterAsRealMemo`.
- `DevCatAlbumActivity.java`: 4-tab album (Letters / Achievements / Outfits / Endings & Reset) + `LandscapeCgCanvas` (default 90° clockwise widescreen display).
- `RuoyiTakeover.java` + `OtherworldFakePages.java` + `AbyssWalkActivity.java`: 99% yandere world takeover state machine, non-destructive fake crimson pages, 6-frame walk sequence, Sister Ruoli rescue ending.
- `DevCatSfx.java`: pure Java `AudioTrack` 8-bit chiptune synthesizer (zero `.mp3`/`.wav` bloat).

---

## 6. Agent Verification Checklist

1. **Skin Pack (`.mwhskin`) QA**:
   - Confirm `manifest.json` + `theme.json` parse as valid UTF-8 JSON and sit at ZIP root.
   - Confirm no disallowed extensions, total unzipped size ≤ 20 MB, entry count ≤ 256, `id` matches `^[a-zA-Z0-9._-]{1,64}$`.
2. **Source Mod QA**:
   - Validate any modified `assets/*.json` via JSON parser.
   - Run `gradle clean assembleDebug --no-daemon` (must exit 0).
   - Run `powershell -ExecutionPolicy Bypass -File tools/run-tests.ps1` (must report `FAIL=0`, `609 PASS`).
   - Verify with `aapt2 dump badging app/build/outputs/apk/debug/app-debug.apk` that `versionCode`, `versionName`, and permissions remain intact (no `RECORD_AUDIO`).
