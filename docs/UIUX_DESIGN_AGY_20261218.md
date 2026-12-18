# KTV Android App — UI/UX Redesign Specification

> **Scope:** Complete product UI/UX redesign for `com.ggcktv.app` (`MainActivity.kt`, Jetpack Compose + Material3, `minSdk 35`, `targetSdk 36`). Grounded in the existing pipeline (`KtvPipeline.java`, `JobState.java`, `JobOrchestrator.java`, `WorkerService.java`, `ModelRepository.java`, `AudioAnalysis.java`) with zero new servers, no analytics, no ads in v1.0, and no heavy third-party UI dependencies.

---

## 1. Design Direction

### Vision Statement
KTV should feel like a **calm, studio-grade pocket media tool**—similar to a dark-room audio/video editor or mastering utility rather than a flashy social karaoke or kids app. Because processing runs 100% locally on-device for 5–20+ minutes, the interface must radiate reliability, clarity, and restraint: high-contrast dark surfaces that feel at home next to video thumbnails and gold karaoke subtitles, transparent stage-by-stage feedback during heavy compute, and tactile precision when fine-tuning lyric timing.

### Three Design Principles
1. **Calm Through Long Waits:** Never look frozen or anxious during CPU-heavy work. Translate technical pipeline stages into honest human progress, clear background-safe guidance, and graceful recovery for thermal pauses or OS interruptions.
2. **One-Tap Confidence, Pro Escape Hatches:** Default flows require minimal decisions (Pick media → Confirm lyrics → Start), while power features (`||` bilingual lines, Key shift, `±0.2s` / tap-to-sync, VAD cut points) remain tidy, discoverable, and never clutter the main path.
3. **Zero-Friction Bilingual Polish:** Every label, stage name, notification, and error reads natively in both **English** and **繁體中文 (zh-Hant, universal HK/TW phrasing)**—zero developer jargon (`jobId` raw timestamps, flavor tags, or stack traces) on consumer surfaces.

---

### Visual Identity & Design Tokens

#### Color Palette (Dark Studio Default + Light Theme Support)
The primary accent (**Stage Gold `#F5BD41`**) intentionally echoes the app's actual ASS karaoke lyric sweep highlight (`&H0000CCFF` / gold-yellow in `KtvPipeline.buildAss`), tying the brand directly to the product output.

| Token (`MaterialTheme.colorScheme`) | Dark Theme (Default) | Light Theme (Optional) | Usage |
|---|---|---|---|
| `background` | `#0D1017` | `#F6F7FA` | Screen canvas |
| `surface` | `#141822` | `#FFFFFF` | Top/bottom bars, base containers |
| `surfaceContainerLow` | `#181D29` | `#F0F2F7` | Grouped sections, secondary cards |
| `surfaceContainer` | `#1E2433` | `#FFFFFF` | Elevated cards, media cards, bottom sheets |
| `surfaceContainerHigh` | `#272E40` | `#E6E9F0` | Active lyric row, control decks, chips |
| `primary` | `#F5BD41` (Stage Gold) | `#9E5B00` (Deep Amber) | Primary CTAs, active stage, karaoke accent |
| `onPrimary` | `#1C1302` | `#FFFFFF` | Text/icons on primary buttons |
| `primaryContainer` | `#3B2D0D` | `#FFEAC2` | Selected filter chips, subtle highlights |
| `onPrimaryContainer` | `#FCE09B` | `#331B00` | Text on primaryContainer |
| `secondary` | `#56CCF2` (Studio Cyan) | `#006B94` | Audio playback, waveform/sync indicators, links |
| `onSecondary` | `#041E28` | `#FFFFFF` | Text/icons on secondary |
| `secondaryContainer` | `#11303E` | `#D4F0FC` | Active audio pill, LRC detected badge |
| `onSecondaryContainer` | `#B8EBFC` | `#00293B` | Text on secondaryContainer |
| `onBackground` / `onSurface` | `#F2F4F8` | `#141821` | Primary body & headings (≥14:1 dark) |
| `onSurfaceVariant` | `#A0AABF` | `#525C70` | Subtitles, metadata, helper copy (≥6.5:1) |
| `outline` | `#364055` | `#C7CEDB` | Input borders, segmented dividers |
| `outlineVariant` | `#242B3B` | `#E3E7EF` | Subtle hairline dividers |
| `error` / `onError` | `#F87171` / `#2A0707` | `#C62828` / `#FFFFFF` | Failed stages, destructive actions, >10m hard error |
| `errorContainer` / `onErrorContainer` | `#3B1518` / `#FECACA` | `#FDECEC` / `#7F1D1D` | Error banners, flagged lyric rows |
| **Custom Semantic: `success`** | `#34D399` (`#0E2E24` bg) | `#137A54` (`#E6F7F0` bg) | `RENDERED` badge, saved to gallery |
| **Custom Semantic: `warning`** | `#FB923C` (`#362010` bg) | `#B45309` (`#FEF3E2` bg) | Thermal pause, >10 min warning, low storage |

#### Typography Scale (Noto Sans CJK — Zero Extra APK Bloat)
On Android 15 (`minSdk 35`), `FontFamily.SansSerif` natively resolves to **Roboto + Noto Sans CJK** (TC/KR/JP), matching the embedded `NotoSansCJK-Regular.ttc` used by `libass` without bundling a second 19 MB font into `res/font/`. Use `fontFeatureSettings = "tnum"` (tabular numerals) on all timers, timecodes (`mm:ss.s`), file sizes, and Key counters so digits never jitter.

| Material3 Role | Size / Line Height | Weight | Tracking | Usage |
|---|---|---|---|---|
| `headlineMedium` | `26sp` / `32sp` | `SemiBold` | `-0.2sp` | App brand title, Result completion title |
| `titleLarge` | `20sp` / `26sp` | `SemiBold` | `0sp` | TopAppBar titles, Dialog headings |
| `titleMedium` | `16sp` / `22sp` | `Medium` | `0.1sp` | Card titles, Song names, Section headers |
| `titleSmall` | `14sp` / `20sp` | `SemiBold` | `0.1sp` | Overlines, Stage names, Tune lyric header |
| `bodyLarge` | `16sp` / `24sp` | `Normal` | `0.15sp` | Lyric editor input, Tune lyric lines |
| `bodyMedium` | `14sp` / `20sp` | `Normal` | `0.15sp` | Primary descriptions, guidance copy |
| `bodySmall` | `12sp` / `16sp` | `Normal` | `0.2sp` | Metadata chips, timestamps, helper text |
| `labelLarge` | `14sp` / `20sp` | `SemiBold` | `0.1sp` | Primary/secondary button text |
| `labelSmall` | `11sp` / `14sp` | `Medium` | `0.4sp` | Status pills, Bottom nav labels, tabular badges |

#### Spacing, Shape, Elevation, Icons & Motion
- **Spacing Grid (4dp base):** Screen horizontal margin `16dp` (`24dp` on tablets ≥600dp); vertical section gap `20dp`; card internal padding `16dp`; list item gap `10dp`; inline icon-to-text gap `8dp`. Minimum touch target everywhere: **`48dp × 48dp`**.
- **Corner Radius:** Cards `16dp`; Primary/Secondary Buttons & `OutlinedTextField` `12dp`; Chips / Status badges `8dp`; Bottom Sheets `24dp` top corners; Primary Hero CTA / Pill controls `14dp`.
- **Elevation:** Prefer **tonal surface steps** (`surfaceContainerLow` → `surfaceContainer` → `surfaceContainerHigh`) + `1dp` `outlineVariant` border in dark mode instead of heavy drop shadows (`0dp`–`2dp` tonal elevation).
- **Icons:** Material Rounded style (`24dp` standard, `20dp` inside chips/buttons, `18dp` inline metadata). **Implementation note:** Use ~25 lightweight vector XMLs in `res/drawable/ic_*.xml` (from Material Symbols Rounded) rather than adding `material-icons-extended` (~10 MB APK bloat).
- **Motion:** Calm and purposeful. Screen transitions: crossfade `180ms`. Active stage indicator: slow breathing alpha pulse (`1.0 → 0.45`, `1400ms EaseInOut`, respects system `ANIMATOR_DURATION_SCALE`). Haptic tick (`HapticFeedbackType.TextHandleMove`) on `唱到即按` ("Tap as Sung") and Key `±1` taps.

---

## 2. Information Architecture & Navigation

### Top-Level Structure
Replace the flat Home button stack with a standard Material3 **`Scaffold` + 3-tab `NavigationBar`** visible only on top-level destinations:

| Tab | Icon | EN Label | 繁中 Label | Purpose |
|---|---|---|---|---|
| 1 | `ic_home` | Home | 首頁 | Import media, active job banner, 10s demo, recent 5 projects |
| 2 | `ic_library_music` | Library | 曲庫 | Full searchable/filterable history, CSV/HTML export |
| 3 | `ic_settings` | Settings | 設定 | Language, theme, storage stats & cleanup, about/licenses |

Focused task screens (`NewJob`, `Progress`, `Result`, `Tune`, `Onboarding`) hide the `NavigationBar` and use a `TopAppBar` with a clear back/close affordance.

### Flow & Navigation Map
```mermaid
flowchart LR
    FirstRun["First-Run Welcome<br/>(once only)"] --> Home["Home (Tab 1)"]
    ShareIntent["Android Share Intent<br/>(ACTION_SEND)"] --> NewJob["New Job<br/>(Lyrics / Lang / Key)"]
    Home -->|"Import video/audio"| NewJob
    Home -->|"Try 10-sec Demo"| Progress["Progress<br/>(5-stage FGS monitor)"]
    Home <--> Library["Library (Tab 2)"]
    Home <--> Settings["Settings (Tab 3)"]
    Home -->|"Tap active/interrupted job"| Progress
    Home -->|"Tap completed job"| Result["Result<br/>(Preview / Save / Share)"]
    Library -->|"Tap completed job"| Result
    Library -->|"Tap in-progress/failed"| Progress
    NewJob -->|"Start"| Progress
    Progress -->|"Auto on RENDERED"| Result
    Result -->|"Tune Subtitles & Key"| Tune["Tune<br/>(Audio sync / Key / VAD)"]
    Result -->|"Re-render (skip demucs)"| Progress
    Tune -->|"Save & Re-render / Re-align"| Progress
```

### First-Run / Onboarding Strategy
- Triggered only when `prefs.getBoolean("onboarding_done", false) == false` **AND** launch intent is normal `ACTION_MAIN` (bypassed immediately for `ACTION_SEND` share intents and debug `job` extra).
- Single clean screen (not a tedious 5-page carousel):
  1. Brand mark + concise 3-step visual summary (*Pick video/audio → Add lyrics → Auto KTV on-device*).
  2. Inline **Language toggle** (`English` | `繁體中文`) right at the top so users immediately read in their preferred language.
  3. Privacy reassurance pill: *"100% on-device. No account required."*
  4. Notification permission rationale card + **"Get Started"** button (requests `POST_NOTIFICATIONS` contextually when tapping Get Started or starting the first job—not blindly on millisecond 0 of app launch).

### Back Navigation Rules (`BackHandler`)
| Screen | Back Press Behavior |
|---|---|
| `Home` | Standard Android finish / exit app. |
| `Library` / `Settings` | Switch back to `Home` tab. |
| `NewJob` | If lyrics or key were modified → show **"Discard draft?"** confirmation (options: Keep editing / Discard & delete temp copy). If untouched → delete empty `jobDir` (or keep if user prefers) and return to `Home`. |
| `Progress` | **Non-destructive:** returns to `Home` while `JobOrchestrator` continues running in the background (shows brief snackbar *"Still running in background"* if active). Does **not** cancel the job. |
| `Result` | Returns to originating tab (`Home` or `Library`, tracked via lightweight `returnTab` state). |
| `Tune` | If `ver > 0` or `key` changed or `vb` modified → show **"Unsaved changes"** dialog (*Save & Re-render* / *Discard* / *Stay*). Otherwise return to `Result(jobId)`. |

### What Happens When a Job Finishes
1. **User is on `ProgressScreen`:** Auto-navigates to `Result(jobId)` with subtle haptic success confirmation.
2. **User is on `Home` / `Library` / `Settings`:** The persistent Active Job Banner on `Home` transitions to a green **"Ready — Tap to view"** state for that job; tapping opens `Result(jobId)`.
3. **App is in background / screen off:** `JobOrchestrator` replaces the ongoing foreground notification with a dismissible completion notification (*"KTV Ready — [Song Name]"*) whose `PendingIntent` deep-links `MainActivity` directly to `Scr.Result(jobId)`.

---

## 3. Screen-by-Screen Specification

### Critical Pipeline-to-UI Mapping Correction
In `KtvPipeline.java` / `WorkerService.java`, `state.json` records the **last completed checkpoint**, not the currently running operation. The current UI mislabels `AUDIO_EXTRACTED` as "Extracting audio" during the 15-minute Demucs step. The redesign fixes this mapping:

| `state.json` Value | What Just Finished | What Is Actively Running Now (when `JobOrchestrator` active) |
|---|---|---|
| `null` / `NEW` / `INIT` | Job created | Starting worker / unpacking models (`ModelRepository.root()`) |
| `IMPORTED` | Worker bound, input ready | **Step 1:** Extracting audio track (`stage0` → `mix44.wav`) + first-run model setup |
| `AUDIO_EXTRACTED` | Audio extracted | **Step 2:** Separating vocals & backing (`demucs.cpp`, longest phase) |
| `SEPARATED` | Stems ready (`accomp44`, `vocals16k`) | **Step 3:** Aligning lyrics (`Silero VAD` + `Qwen3-ForcedAligner`) |
| `ALIGNED` | `align_out.tsv` ready | **Step 4:** Generating subtitles, key/range analysis, pitch shift & rendering video |
| `RENDERED` | `out.mp4` complete | **Done** (auto-advance to `Result`) |
| `FAILED_NOMODELS` | Model check failed | **Error** (check available space `< 1.5 GB` vs missing assets) |
| `FAILED` | Pipeline exception | **Error** (parse tail of `pipe_log.txt` for specific user-friendly cause) |

---

### S0: First-Run Welcome (`Onboarding`)

```text
+------------------------------------------+
|                              [EN | 繁中] |  <- Segmented language pill
|                                          |
|              [ KTV App Icon ]            |
|           Studio KTV on Device           |
|     Turn any video or song into a        |
|     karaoke video — 100% offline.        |
|                                          |
|  (1) Pick a video or audio file          |
|  (2) Paste or search lyrics              |
|  (3) Auto vocal removal & sweep lyrics   |
|                                          |
|  +------------------------------------+  |
|  | [i] Processing takes 5–20 min      |  |
|  | Allow notifications so KTV can     |  |
|  | alert you when your video is ready.|  |
|  +------------------------------------+  |
|                                          |
|  [          Get Started              ]   |  <- Primary Gold FilledButton (52dp)
+------------------------------------------+
```
- **Actions:** Language pill applies immediately. "Get Started" triggers `POST_NOTIFICATIONS` (if API ≥ 33 and not granted), sets `onboarding_done = true`, navigates to `Home`.

---

### S1: Home (`Scr.Home`)

```text
+------------------------------------------+
| KTV                                      |  <- Headline brand header (NO flavor tag)
+------------------------------------------+
| [Active/Paused Job Banner - conditional] |  <- Shown only if a job is running OR
| | ● Separating vocals • 04:18       > |  |     interrupted (non-terminal state)
+------------------------------------------+
| +--------------------------------------+ |
| |        [ +  Import Video or Audio ]  | |  <- Hero Card (Primary Gold CTA, 56dp)
| |  MP4, MKV, MP3, M4A, WAV • ≤10 min   | |
| +--------------------------------------+ |
|                                          |
| +--------------------------------------+ |
| | [▶] Try 10-sec Demo                  | |  <- Outlined/Tonal card (dismissible? No,
| | Preview full workflow with sample    | |     keep compact for Play reviewers)
| +--------------------------------------+ |
|                                          |
| Recent Projects             See all >    |  <- "See all" switches to Library tab
| +--------------------------------------+ |
| | [Thumb] My Song.mp4          [Done]  | |  <- Name from name.txt (fallback: date)
| |         3:42 • Key E • +0 st    [⋮]  | |     Status chip + overflow (Delete)
| +--------------------------------------+ |
| | [Audio] VoiceMemo.m4a      [Paused]  | |  <- Resumable LMKD-interrupted job
| |         Separated • Tap to resume    | |
| +--------------------------------------+ |
+------------------------------------------+
|   [Home]       [Library]     [Settings]  |  <- Material3 NavigationBar
+------------------------------------------+
```

- **Key Improvements & States:**
  - **Importing (`copying = true`):** Hero button shows inline circular spinner + *"Copying file…"* and disables double-taps.
  - **Active Job Banner:** Detects `JobOrchestrator.activeJobId != null`. Shows live stage name + pulsing gold dot + tap to open `Progress(activeJobId)`. If an active job exists and user taps "Import", show a friendly notice (*"A song is currently processing. Wait for it to finish or cancel it first."* — prevents concurrent `:worker` collisions!).
  - **Interrupted Job Banner (LMKD/Timeout):** If no active job is running, but the most recent job has `state in [IMPORTED, AUDIO_EXTRACTED, SEPARATED, ALIGNED]`, show an amber resumable banner: *"Unfinished song — Tap to resume from [Stage]"*.
  - **Recent Projects (top 5):** Displays human-readable title from `name.txt` (stripped of extension; fallback `"Untitled · Dec 18 14:20"` instead of raw `j1797469333036`). Clicking `RENDERED` → `Result`; clicking non-terminal/failed → `Progress`.
  - **Delete Confirmation:** Tapping `[⋮]` → Delete opens a confirm dialog (never deletes on accidental single tap like the current `"刪除"` text!).
  - **Empty State:** Compact calm illustration/icon + *"No projects yet. Import a video or try the 10-second demo above."*

---

### S2: New Job (`Scr.NewJob`)

```text
+------------------------------------------+
| <-  New KTV Project                      |  <- TopAppBar
+------------------------------------------+
| +--------------------------------------+ |
| | [Film/Audio Icon] Song_Title.mp4     | |  <- Media metadata card
| | 03:47 • 1920×1080  (or Audio → 720p) | |     (Loading shimmer while share copies)
| +--------------------------------------+ |
| [! Warning banner if dur > 10 min]       |  <- Soft warning >10m; hard block >11m (660s)
|                                          |
| Lyrics                                   |  <- Section header + line count pill "32 lines"
| [ Search LRCLIB ]  [ Import .txt ]       |  <- Tonal action chips / buttons
|                                          |
| +--------------------------------------+ |  <- Expandable LRCLIB search box (or inline)
| | [🔍 Song title & artist        ] [Go]| |     Pre-filled from cleaned filename
| | • Track A — Artist [03:47] [LRC]     | |     Selectable result cards (max 5)
| | • Track B — Artist [03:51] [LRC]     | |
| +--------------------------------------+ |
|                                          |
| +--------------------------------------+ |
| | Paste or edit lyrics here...         | |  <- OutlinedTextField (min 180dp, resizable)
| | Line 1 || Optional translation       | |     Badge: "Synced LRC detected" or "Plain text"
| |                                      | |
| +--------------------------------------+ |
| Tip: Use "||" on a line to add bilingual |
| translation below the karaoke line.      |
|                                          |
| Vocal Language (for lyric alignment)     |
| [ Korean ]   [ Chinese ]   [ English ]   |  <- Localized labels; writes EN key to lang.txt
|                                          |
| Key Shift (Pitch)                        |
| +--------------------------------------+ |
| |  [ -1 ]      Original (0)     [ +1 ] | |  <- Range -12..+12; "Reset" chip if != 0
| +--------------------------------------+ |
+------------------------------------------+
| [        Start Creating KTV           ]  |  <- Sticky bottom bar (imePadding aware)
+------------------------------------------+
```

- **States:**
  - **Share-copy loading:** While `source.mp4` is still being copied from `ACTION_SEND`, media card displays *"Preparing file…"* with progress indicator and disables "Start" until `source.mp4` > 0 bytes.
  - **Audio-only input (`w == 0 || h == 0`):** Metadata subtitle clearly states *"Audio only • Will render as 720p dark lyrics video"*.
  - **Duration > 10 min (`> 600s`):** Amber warning banner (*"Longer than 10 minutes — processing may take over 40 minutes."*). If `> 660s` (pipeline hard limit in `KtvPipeline.java:156`), show error banner and disable Start (*"Maximum supported length is 10 minutes."*).
  - **LRCLIB search:** Loading spinner inside button; empty state (*"No synced lyrics found. Try shorter keywords or paste lyrics manually."* — polite, no Cantonese slang); network error state (*"Could not reach LRCLIB. Check your connection or paste lyrics below."*).
  - **LRC vs Plain text detection:** Automatic pill above editor (`"Synced LRC • Faster & tighter alignment"` vs `"Plain text • Auto-segmented with VAD"`).
  - **Validation:** Start button disabled when `lyrics.isBlank()` or file copy incomplete; helper caption beneath disabled button explains why (*"Add lyrics to continue"*).
  - **Language persistence rule:** Display chips in current UI language (`韓語 / 中文 / 英語` in zh-Hant), but **always** write `"Korean"`, `"Chinese"`, or `"English"` to `lang.txt`.

---

### S3: Progress (`Scr.Progress`)

```text
+------------------------------------------+
| <-  Creating KTV                  [✕]    |  <- Back = minimize to Home; ✕ = Cancel dialog
+------------------------------------------+
|  My Song Title                           |  <- Song name from name.txt
|  03:47 • Key +0 • Korean                 |
|                                          |
|  +------------------------------------+  |
|  |         Elapsed  06:42             |  |  <- Large tabular numeral timer (28sp)
|  |  Separating vocals & backing...    |  |  <- Active task headline
|  |  [========>......................] |  |  <- Determinate stage bar + gentle pulse
|  |  Typical wait: 5–20 min on device  |  |  <- Honest phase-based ETA guidance
|  +------------------------------------+  |
|                                          |
|  [Conditional: Thermal Pause Banner]     |  <- Amber card if thermalPaused / SEVERE
|  | 🔥 Phone is warm — briefly paused  |  |
|  | Processing will resume once cool.  |  |
|  +------------------------------------+  |
|                                          |
|  Pipeline Progress                       |  <- 5-step vertical stepper
|   ✓  1. Preparing media & AI models      |  <- Green check (completed)
|   ✓  2. Extracting audio track           |  <- Green check (completed)
|   ◉  3. Separating vocals & backing      |  <- Gold pulsing dot + "Longest step"
|   ○  4. Aligning lyrics & subtitles      |  <- Muted circle (pending)
|   ○  5. Rendering KTV video              |  <- Muted circle (pending)
|                                          |
|  +------------------------------------+  |
|  | 🌙 Safe to lock screen or switch   |  |  <- Long-wait calm guidance card
|  | apps. KTV keeps working locally    |  |
|  | and notifies you when finished.    |  |
|  +------------------------------------+  |
|                                          |
|  Keep screen awake             [  ○  ]   |  <- Switch (default OFF; FLAG_KEEP_SCREEN_ON)
|  Prevent screen sleep while watching     |
|                                          |
|  [ Back to Home (Run in Background) ]    |  <- Tonal full-width button
|  [          Cancel Job              ]    |  <- Outlined error-tinted text button
+------------------------------------------+
```

- **Exact State Treatments:**
  1. **Normal Running:**
     - **Determinate milestone progress** (avoids misleading fake percentages, yet feels much more reassuring than a raw indeterminate bar): base progress per completed stage (`IMPORTED` 5%, `AUDIO_EXTRACTED` 15% + animated indeterminate shimmer during Demucs, `SEPARATED` 65%, `ALIGNED` 85%, `RENDERED` 100%).
     - **First-run Model Unpack (`IMPORTED` & `!ready_v1`):** Sub-label reads *"First-time setup: preparing offline AI models (~10 sec)…"*.
     - **Elapsed Time:** Computed from `state.json` or job start timestamp (persisted so returning from Home doesn't reset the timer to `0s` like the current `val t0 = remember { System.currentTimeMillis() }` bug!).
  2. **Fast Re-render / `ALIGNED` Resume (from `Result` or `Tune`):**
     - Steps 1, 2, 3 show a muted check icon with tag **`Cached`** (`已快取`), Step 5 (Rendering) is immediately active, and ETA guidance updates to *"Fast re-render: usually 15–60 seconds"*.
     - When `realign.txt` was triggered from Tune VAD edit: Steps 1–2 show **`Cached`**, Step 4 (Aligning) is active, guidance updates to *"Re-aligning lyrics & rendering: usually 1–3 minutes"*.
  3. **Thermal Pause (`PowerManager.currentThermalStatus >= THERMAL_STATUS_SEVERE` or `SIGSTOP` in `pipe_log.txt`):**
     - Pulsing gold indicator pauses to a steady amber icon.
     - Displays the **Thermal Pause Banner**: *"Phone is warm — paused to protect your device. Processing will resume automatically when it cools down."*
     - Never implies an error or crash; user doesn't need to tap anything.
  4. **Interrupted / LMKD-Restart / FGS `onTimeout`:**
     - Triggered when `state` is non-terminal (`IMPORTED`..`ALIGNED`) **and** `JobOrchestrator.activeJobId != jobId` (after a 2-second grace period on screen entry).
     - Top card switches to calm amber recovery state:
       - Title: *"Processing was paused by the system"*
       - Body: *"Android stopped the background task (low memory or time limit). Your progress up to [Last Completed Stage] is saved."*
       - Primary CTA: **`Resume Processing`** (restarts `JobOrchestrator` for `jobId`, automatically skipping completed Demucs/Align!).
       - Secondary CTA: **`Delete Project`**.
  5. **Error (`FAILED` / `FAILED_NOMODELS`):**
     - Top card switches to `errorContainer` with friendly title + cause parsed from `pipe_log.txt` (see Section 7 Microcopy Catalogue).
     - Actions tailored to failure:
       - `FAILED_NOMODELS` (low space): **`Open Storage Settings`** + **`Retry`**
       - Align / LRC error: **`Edit Lyrics`** (opens `NewJob(jobId)`) + **`Retry`**
       - Render / generic error: **`Retry`** (resumes from checkpoint!) + **`Back to Home`**
     - Collapsible **"Technical details"** accordion showing raw `stage` code and last 6 lines of `pipe_log.txt` with a Copy button.
  6. **Cancel Confirmation Dialog:**
     - Title: *"Stop processing?"*
     - Body: *"Work completed so far is saved on your phone. You can resume later from Home, or discard this project to free up space."*
     - Buttons: **`Keep Running`** (primary) | **`Stop & Keep Progress`** | **`Stop & Delete`** (destructive).

---

### S4: Result (`Scr.Result`)

```text
+------------------------------------------+
| <-  KTV Ready                            |  <- TopAppBar
+------------------------------------------+
| +--------------------------------------+ |
| |                                      | |
| |       [ 16:9 Video Thumbnail ]       | |  <- MediaMetadataRetriever frame @ 15%
| |              (  ▶  )                 | |     Tap plays via FileProvider ACTION_VIEW
| |   1920×1080 • 03:47 • 142.5 MB       | |     Overlay pill at bottom-right
| +--------------------------------------+ |
|                                          |
|  Song Title                              |  <- titleLarge (from name.txt)
|  Created Dec 18, 14:32                   |
|                                          |
|  +------------------------------------+  |  <- Vocal Analysis card (from analysis.txt)
|  | Original Key     Vocal Range  Pitch|  |     (Hidden gracefully if analysis.txt missing)
|  |    G#m            F#3 – D#4    +0  |  |
|  +------------------------------------+  |
|                                          |
|  [      Save to Gallery (Movies/KTV)  ]  |  <- Primary Gold FilledButton (52dp)
|  Saved as: Song_0_F#3-D#4.mp4            |  <- Shown after saving (green check)
|                                          |
|  [  Share Video  ]  [ Tune Lyrics/Key ]  |  <- Side-by-side Tonal buttons
|                                          |
|  +------------------------------------+  |
|  | Re-render video (skip vocal split) |  |  <- Subtle list row (secondary utility)
|  | Fast rebuild using cached stems  > |  |
|  +------------------------------------+  |
+------------------------------------------+
```

- **States:**
  - **Saving to Gallery:** Button shows spinner (`"Saving…"`), then switches to emerald tonal confirmation `"Saved to Movies/KTV ✓"` with exact generated filename (`{stem}_{pitch}_{range}.mp4`). Tapping again allows saving another copy if needed.
  - **Missing `out.mp4` (corrupt/deleted externally):** Friendly fallback card *"Output video is missing. Re-render to rebuild it from cached audio."* + **`Re-render`** button.
  - **No vocal analysis (`analysis.txt` absent or `range=?`):** Hide the Vocal Range value or show `—` cleanly (e.g., instrumental tracks).

---

### S5: Tune (`Scr.Tune`)

The current `TuneScreen` puts transport controls inside the scrolling list so buttons scroll away. The redesign uses a **3-zone studio layout**: Sticky Top Bar + Audio Scrubber → Scrollable `LazyColumn` of Lyric Lines → Sticky Bottom Control Deck.

```text
+------------------------------------------+
| <-  Tune Subtitles     [⚠ 2 to check]    |  <- TopAppBar; pill jumps to next flagged line
+------------------------------------------+
| [▶]  01:12.4 ────●──────────── 03:47.0   |  <- Sticky Audio Bar (mix44.wav + Slider)
|      [ ⏮ Line start ]   [ Follow play ]  |  <- Quick seek to selected line (-0.8s lead)
+------------------------------------------+
|  ┌────────────────────────────────────┐  |
|  │ 01  00:14.2 – 00:18.6              │  |  <- Normal lyric row
|  │ Twinkle twinkle little star        │  |
|  └────────────────────────────────────┘  |
|  ┏━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━┓  |  <- Selected row (Gold border + high surface)
|  ┃ 02  00:18.8 – 00:22.1        [NOW] ┃  |     Auto-scrolls or tap to select
|  ┃ How I wonder what you are          ┃  |
|  ┗━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━┛  |
|  ┌────────────────────────────────────┐  |
|  │ 03  00:22.1 – 00:22.4   [⚠ Short]  │  |  <- Flagged row (dur<400ms or cps>10)
|  │ Up above the world so high         │  |     Coral tint + concise reason tag
|  └────────────────────────────────────┘  |
|                                          |
|  [▸ Instrumental Cut Points (VAD) (3) ]  |  <- Collapsible card (only if vb.size >= 2)
|  (Expanded: Cut 1: 45.0s [-0.5][+0.5]    |
|   + "Apply & Re-align" button)           |
+------------------------------------------+
|  ┌────────────────────────────────────┐  |  <- STICKY BOTTOM CONTROL DECK
|  │  [      🎯 Tap as Sung (Line 2)  ] │  |     Large 52dp thumb target (posMs - 150ms)
|  │  [ -0.2s ]  [ +0.2s ]  [✓ Ripple ] │  |     Ripple chip: shifts selected + later lines
|  │  Key:  [-1]    +0 st    [+1] [Rst] │  |     Compact pitch row (-12..+12)
|  │  [       Save & Re-render        ] │  |     Primary Gold CTA (fast rebuild)
|  └────────────────────────────────────┘  |
+------------------------------------------+
```

- **Key UX Upgrades (Zero Pipeline Changes):**
  - **Tap-to-seek convenience:** Tapping a line selects it; tapping `⏮ Line start` seeks `MediaPlayer` to `(L.s - 800).coerceAtLeast(0)` and plays so users can instantly audit line #28 without scrubbing manually.
  - **Readable timestamps:** Format `ms` as `01:12.4` (`mm:ss.d`) instead of raw `[72400–76800]`.
  - **Clear `⚠` Warning Jump:** Chip in TopAppBar counts lines matching `dur < 400 || cps > 10.0` (exact existing formula). Tapping cycles to the next flagged line.
  - **Collapsible VAD Section:** Keeps `±0.5s` cut-point steppers tucked at the end of the list (or in a bottom sheet) so novice users aren't confused by "VAD". Tapping **"Apply & Re-align"** confirms *"Re-align lyrics with updated cut points? (Skips vocal separation, takes ~1–3 min)"*.
  - **Empty/Missing Audio State:** If `mix44.wav` or `lines.tsv` is missing, show clear message *"Original audio cache is no longer available for tuning."* with Back button.

---

### S6: Library (`Scr.Library`)

```text
+------------------------------------------+
| Library                      [ Export ]  |  <- TopAppBar; Export opens CSV/HTML sheet
+------------------------------------------+
| [ 🔍 Search by song name...         ✕ ]  |  <- OutlinedTextField (singleLine)
| [ All (12) ] [ Done (9) ] [ Active (1) ] |  <- Horizontal FilterChip row (+ Failed)
+------------------------------------------+
| +--------------------------------------+ |
| | [Thumb]  Song Name A         [Done]  | |  <- Card row
| |          Dec 18 • 142 MB • Key Em    | |     Tap -> Result (if RENDERED) / Progress
| |                                 [⋮]  | |     Menu: Open / Tune / Delete
| +--------------------------------------+ |
| +--------------------------------------+ |
| | [Audio]  Song Name B        [Failed] | |
| |          Dec 17 • Tap for details    | |
| +--------------------------------------+ |
+------------------------------------------+
|   [Home]      [Library]     [Settings]   |
+------------------------------------------+
```

- **Export Menu (`ModalBottomSheet` or `DropdownMenu`):**
  - **Export as CSV** — *"Spreadsheet-friendly song list"* → generates via `exportLibrary(ctx, "csv")` + opens Android Share Sheet.
  - **Export as HTML** — *"Searchable web catalog"* → generates via `exportLibrary(ctx, "html")` + opens Android Share Sheet.
- **States:**
  - **Empty Library:** Centered icon + *"Your karaoke library is empty"* + *"Import a song from Home to build your collection."* + Button **`Go to Home`**.
  - **No Search Matches:** *"No songs match \"[query]\""* + **`Clear Search`** text button.

---

## 4. Settings Screen Specification (`Scr.Settings`)

```text
+------------------------------------------+
| Settings                                 |
+------------------------------------------+
| GENERAL                                  |
| +--------------------------------------+ |
| | 🌐 Language            繁體中文    > | |  <- Opens Language selector sheet
| | ──────────────────────────────────── | |
| | 🎨 Appearance      Dark (Studio)   > | |  <- Dark / System / Light
| | ──────────────────────────────────── | |
| | ☀ Keep screen awake          [ ○ ]  | |  <- Default OFF; synced with Progress
| | ──────────────────────────────────── | |
| | 🔔 Notifications        Allowed    > | |  <- Opens system notification settings
| +--------------------------------------+ |
|                                          |
| STORAGE                                  |
| +--------------------------------------+ |
| | App Storage Overview                 | |
| | [███████████░░░░░░░]  1.8 GB free    | |  <- Segmented bar (Jobs / Models / Free)
| |                                      | |
| | • Projects (6)              482 MB   | |
| | • AI Models (offline)       982 MB   | |  <- Read-only info ("Required offline")
| | • Exported Lists            1.2 MB   | |
| | • Device Free Space         1.8 GB   | |  <- Amber warning if < 1.5 GB
| |                                      | |
| | [ Clear Exported Files (1.2 MB) ]    | |  <- Disabled if 0 B
| | [ Delete Finished Projects (4)  ]    | |  <- Confirm dialog; excludes active job
| +--------------------------------------+ |
|                                          |
| ABOUT                                    |
| +--------------------------------------+ |
| | ⓘ Version              0.1.0 (play)  | |
| | ──────────────────────────────────── | |
| | 📄 Open-Source Licenses            > | |  <- Full-screen dialog / sheet
| | ──────────────────────────────────── | |
| | 🔒 Privacy Policy                  > | |  <- On-device summary + external link
| +--------------------------------------+ |
+------------------------------------------+
|   [Home]      [Library]     [Settings]   |
+------------------------------------------+
```

### Complete Settings Item List
1. **Language (`English` / `繁體中文` / `Follow System`):**
   - **UX for Language Switch:** Tapping opens a clean `ModalBottomSheet` with 3 radio rows:
     - `Follow System` / `跟隨系統`
     - `English` (native script label, always shown in English)
     - `繁體中文` (native script label, always shown in Traditional Chinese)
   - Selecting an option applies **immediately** via `LocaleManager.setApplicationLocales(...)` (API 35+ built-in per-app language). Because `MainActivity` preserves the current screen (`Scr.Settings`) via `rememberSaveable`, the UI refreshes in-place in ~100ms without restarting the app process, without losing background jobs, and without dumping the user back to Home.
2. **Appearance (`Dark (Recommended)` / `System Default` / `Light`):**
   - Stored in `SharedPreferences("ktv_prefs")`; updates Compose `KtvTheme` state instantaneously without even recreating the Activity.
3. **Keep Screen Awake During Processing (`Switch`, default `false`):**
   - Shared with `ProgressScreen` via `SharedPreferences`. Helper subtitle: *"Optional. Processing continues safely with the screen off."*
4. **Notifications:**
   - Displays live permission state (`Allowed` / `Blocked`). Tapping launches `Settings.ACTION_APP_NOTIFICATION_SETTINGS` (or requests permission if not yet permanently denied).
5. **Storage Stats & Cleanup:**
   - Reuses `dirSize()` and `fmtSize()` for `jobs/`, `exports/`, `models/`, and `ctx.filesDir.usableSpace`—executed on `Dispatchers.IO` inside `LaunchedEffect(refresh)` (fixing the current main-thread `dirSize()` traversal in `MainActivity.kt:867`!).
   - **Clear exported files:** Deletes `exports/*` immediately and displays a snackbar (*"Cleared 3 exported files"*).
   - **Delete finished projects:** Opens a confirmation dialog showing count and size to be freed (*"Delete 4 finished or failed projects (482 MB)? Videos already saved to Movies/KTV will not be removed."*). Never deletes an active or resumable in-progress job.
   - **AI Models row:** Displays size (`~982 MB`) with calm caption *"On-device vocal & alignment models (required)"* so users understand why the app uses ~1 GB of internal storage.
6. **About & Legal:**
   - **Version:** `0.1.0` + build distribution (`FlavorInfo.DIST`) moved here from the Home header.
   - **Open-Source Licenses:** Scrollable modal containing all 11 components from `LICENSES` (including clickable `https://github.com/arthenica/ffmpeg-kit-next` LGPL-2.1 source link).
   - **Privacy Policy:** Summary sheet highlighting *"100% local processing; network only used when you tap Search LRC (lrclib.net)"* + button to open hosted Privacy Policy URL.
7. **Future Items (Architecture Note — NOT Rendered in v1.0):**
   - *Plan / Subscription / Ad Preferences* (per `docs/KTV_MONETIZATION_NOTES.md`, reserved for v1.1): Insert as a top **"Plan"** card above **General** when implemented. **Do not** render placeholder or "Coming Soon" rows in v1.0 (Google Play reviewers flag non-functional monetization stubs).

---

## 5. Internationalization (i18n) Plan

### Resource Structure & Locale Fallback
- **`res/values/strings.xml`** — English (default / fallback).
- **`res/values-b+zh+Hant/strings.xml`** (or `res/values-zh-rTW/strings.xml`) — Traditional Chinese covering **both** Hong Kong (`zh-Hant-HK`) and Taiwan (`zh-Hant-TW`). Using `values-b+zh+Hant/` is the cleanest Android 15 (BCP-47) choice because both `zh-TW` and `zh-HK` resolve directly to it without duplicating files.
- **`res/xml/locales_config.xml`** — Declare supported locales and register via `android:localeConfig="@xml/locales_config"` in `AndroidManifest.xml` so Android 15 **System Settings → Apps → KTV → Language** stays 100% synced with the in-app switcher:
  ```xml
  <?xml version="1.0" encoding="utf-8"?>
  <locale-config xmlns:android="http://schemas.android.com/apk/res/android">
      <locale android:name="en" />
      <locale android:name="zh-Hant" />
  </locale-config>
  ```

### Per-App Language Switch Implementation (`minSdk 35`)
Since `minSdk` is 35, use the native framework **`android.app.LocaleManager`** directly—**no `AppCompatActivity` migration needed** (keeps `MainActivity : ComponentActivity()`):
```kotlin
fun applyAppLanguage(ctx: Context, tag: String?) {
    val lm = ctx.getSystemService(android.app.LocaleManager::class.java)
    lm.applicationLocales = if (tag.isNullOrEmpty()) {
        android.os.LocaleList.getEmptyLocaleList() // Follow system
    } else {
        android.os.LocaleList.forLanguageTags(tag) // "en" or "zh-Hant"
    }
}
```
- **Preserve Screen State:** Store `scr` using `rememberSaveable(stateSaver = ScrSaver)` so Activity configuration update re-opens `Scr.Settings` smoothly.
- **Service Notifications:** Update `JobOrchestrator.java` to fetch notification title/channel/stage text via `getString(R.string.*)` instead of hardcoded `"KTV job"` / `"running"` (the OS automatically supplies the app's configured per-app locale to Services in the same app).
- **Pipeline Contract Safety:** Never localize internal file values (`"Korean"`, `"Chinese"`, `"English"` in `lang.txt`, or stage tokens `"IMPORTED"`..`"RENDERED"` in `state.json`). Map them to `R.string.*` at display time only.

### Key Naming Convention
`<screen_or_domain>_<component>_<meaning>` (lowercase snake_case).

### Starter String Table (55 Keys — EN & 繁體中文)

| Resource Key | English (`values/strings.xml`) | 繁體中文 (`values-b+zh+Hant/strings.xml`) |
|---|---|---|
| `app_name` | KTV | KTV |
| `nav_home` | Home | 首頁 |
| `nav_library` | Library | 曲庫 |
| `nav_settings` | Settings | 設定 |
| `common_back` | Back | 返回 |
| `common_cancel` | Cancel | 取消 |
| `common_delete` | Delete | 刪除 |
| `common_retry` | Retry | 重試 |
| `common_close` | Close | 關閉 |
| `common_reset` | Reset | 重設 |
| `common_save` | Save | 儲存 |
| `onboard_title` | Studio KTV on Your Phone | 手機上的本地 KTV 工作站 |
| `onboard_subtitle` | Turn any video or audio file into a karaoke video—100% on-device. | 將任何影片或音檔製成卡拉 OK 影片，全程離線於本機處理。 |
| `onboard_notif_note` | Processing takes 5–20 minutes. Allow notifications so KTV can alert you when your video is ready. | 製作需時約 5–20 分鐘。允許通知後，完成時會立即提醒您。 |
| `onboard_cta_start` | Get Started | 開始使用 |
| `home_btn_import` | Import Video or Audio | 匯入影片或音檔 |
| `home_btn_importing` | Copying file… | 正在匯入檔案… |
| `home_import_formats` | MP4, MKV, MP3, M4A, WAV • Up to 10 min | 支援 MP4、MKV、MP3、M4A、WAV・最長 10 分鐘 |
| `home_demo_title` | Try 10-Second Demo | 10 秒範例試玩 |
| `home_demo_subtitle` | Preview the full KTV workflow with a built-in clip | 用內建範例短片體驗完整製作流程 |
| `home_section_recent` | Recent Projects | 最近專案 |
| `home_see_all` | See all | 查看全部 |
| `home_empty` | No projects yet. Import a file or try the 10-second demo. | 尚無專案。匯入影片或音檔，或先試玩 10 秒範例。 |
| `newjob_title` | New KTV Project | 建立新專案 |
| `newjob_audio_only_badge` | Audio only • 720p dark lyrics video | 純音檔・將輸出 720p 黑底字幕影片 |
| `newjob_lyrics_label` | Lyrics | 歌詞 |
| `newjob_lyrics_hint` | Paste lyrics here (one line per sentence). Use "||" to add a translation. | 在此貼上歌詞（每行一句），可用「\|\|」加上雙語翻譯。 |
| `newjob_btn_import_txt` | Import .txt | 匯入 .txt |
| `newjob_lrc_query_label` | Song title & artist (LRCLIB) | 歌名與歌手（LRCLIB 搜尋） |
| `newjob_btn_search_lrc` | Search LRC | 搜尋歌詞 |
| `newjob_lrc_detected` | Synced LRC detected | 已偵測時間軸 LRC |
| `newjob_lang_section` | Vocal Language | 歌曲語言（用於歌詞對齊） |
| `lang_korean` | Korean | 韓語 |
| `lang_chinese` | Chinese | 中文 |
| `lang_english` | English | 英語 |
| `newjob_key_label` | Key Shift | 升降調（Key） |
| `newjob_key_original` | Original (0) | 原調 (0) |
| `newjob_btn_start` | Start Creating KTV | 開始製作 KTV |
| `stage_preparing` | Preparing media & AI models | 準備媒體與 AI 模型 |
| `stage_extracting` | Extracting audio track | 擷取音軌 |
| `stage_separating` | Separating vocals & backing | 分離人聲與伴奏 |
| `stage_aligning` | Aligning lyrics & subtitles | 對齊歌詞與建立字幕 |
| `stage_rendering` | Rendering KTV video | 燒錄 KTV 影片 |
| `stage_done` | Completed | 已完成 |
| `stage_cached` | Cached | 已快取 |
| `progress_title` | Creating KTV | 正在製作 KTV |
| `progress_eta_full` | Usually 5–20 min depending on song length and phone CPU | 視歌曲長度與手機效能，通常需時 5–20 分鐘 |
| `progress_eta_fast` | Fast rebuild: usually 15–60 seconds | 快速重燒：通常只需 15–60 秒 |
| `progress_bg_guidance` | Safe to lock your screen or switch apps. KTV keeps working in the background. | 您可放心鎖定螢幕或切換其他 App，KTV 會在背景繼續完成。 |
| `progress_keep_screen_on` | Keep screen awake | 處理時保持螢幕常亮 |
| `progress_btn_bg` | Back to Home (Keep Running) | 返回首頁（背景繼續） |
| `progress_btn_resume` | Resume Processing | 繼續處理 |
| `result_title` | KTV Ready | 製作完成 |
| `result_btn_save_gallery` | Save to Gallery | 儲存至相簿 |
| `result_btn_share` | Share Video | 分享影片 |
| `result_btn_tune` | Tune Lyrics & Key | 微調字幕與調性 |
| `result_btn_rerender` | Re-render (Skip Vocal Split) | 重新燒錄（跳過分離） |
| `tune_title` | Tune Subtitles | 字幕與調性微調 |
| `tune_btn_tap_sync` | Tap as Sung | 唱到即按 |
| `tune_ripple` | Ripple | 連動後續 |
| `tune_vad_title` | Instrumental Cut Points (VAD) | 間奏切點（VAD 邊界） |
| `tune_btn_realign` | Apply & Re-align | 套用並重新對齊 |
| `tune_btn_save_render` | Save & Re-render | 儲存並重新燒錄 |
| `library_search_hint` | Search by song title or ID | 搜尋歌名或專案編號 |
| `library_export_csv` | Export CSV | 匯出 CSV |
| `library_export_html` | Export HTML | 匯出 HTML |
| `settings_language` | Language | 語言 |
| `settings_lang_system` | Follow System | 跟隨系統 |
| `settings_appearance` | Appearance | 外觀主題 |
| `settings_clear_exports` | Clear Exported Files | 清除匯出檔案 |
| `settings_delete_finished` | Delete Finished Projects | 刪除已完成與失敗專案 |
| `settings_licenses` | Open-Source Licenses | 開源元件與授權 |
| `settings_privacy` | Privacy Policy | 隱私權政策 |
| `notif_channel_name` | KTV Processing | KTV 影片製作進度 |
| `notif_running_title` | Creating KTV video | 正在製作 KTV 影片 |
| `notif_done_title` | KTV video ready | KTV 影片製作完成 |

---

## 6. Implementation Plan for This Existing Codebase

Keep the **single-Activity Compose architecture** (`MainActivity.kt`)—no Navigation-Compose library, no Hilt, no Room migration required. Refactor cleanly into small, focused Kotlin files under `android_app/app/src/main/java/com/ktv/app/ui/`.

### Suggested File Structure
```text
java/com/ktv/app/
  MainActivity.kt               # Slimmed down: Activity lifecycle, intent handling, App() shell
  ui/
    theme/
      Color.kt                  # Dark & Light ColorSchemes + KtvSemanticColors CompositionLocal
      Type.kt                   # Noto Sans CJK Typography + tnum helper styles
      Theme.kt                  # KtvTheme(themeMode) + edge-to-edge system bar styling
    components/
      KtvComponents.kt          # StatusBadge, StageStepper, KeyStepper, MediaMetaCard, ConfirmDialog
    state/
      AppPrefs.kt               # SharedPreferences helper (onboarding, theme, keepScreenOn) + LocaleManager
      JobRepository.kt          # Read-only helpers: JobSummary, AnalysisInfo, parseFailureReason(), thumbnail loader
    screens/
      OnboardingScreen.kt
      HomeScreen.kt
      NewJobScreen.kt
      ProgressScreen.kt
      ResultScreen.kt
      TuneScreen.kt
      LibraryScreen.kt
      SettingsScreen.kt
res/
  drawable/ic_*.xml             # ~25 lean Material Symbols Rounded vector icons
  values/strings.xml            # English strings
  values-b+zh+Hant/strings.xml  # Traditional Chinese strings
  xml/locales_config.xml        # Per-app locale config for Android 15
```

### Ordered Implementation Phases
1. **Phase 1 — i18n & Prefs Foundation**
   - Add `values/strings.xml`, `values-b+zh+Hant/strings.xml`, `xml/locales_config.xml`, and `android:localeConfig` in `AndroidManifest.xml`.
   - Add `AppPrefs.kt` (theme mode, onboarding flag, keepScreenOn, `LocaleManager` wrapper) and localize `JobOrchestrator.java` notifications + add `public static volatile String activeJobId` and a `PendingIntent` opening `MainActivity` with `"open_job"` extra.
2. **Phase 2 — Theme, Icons & Shared Components**
   - Create `Color.kt`, `Type.kt`, `Theme.kt` (`enableEdgeToEdge()`), lean vector drawables, and `KtvComponents.kt` (`StatusBadge`, `KeyStepper`, `StageStepper`, `ConfirmDialog`).
3. **Phase 3 — App Shell, Navigation & Metadata Readers**
   - Create `JobRepository.kt` (reads `name.txt`, `analysis.txt`, `key.txt`, `state.json`, `pipe_log.txt` tail on `Dispatchers.IO`).
   - Implement `ScrSaver` (`rememberSaveable`), `Scaffold` with 3-tab `NavigationBar`, and `BackHandler` rules in `MainActivity.kt`.
4. **Phase 4 — Core Flow Screens (`Onboarding`, `Home`, `NewJob`, `Progress`)**
   - Extract and redesign `HomeScreen`, `NewJobScreen`, and `ProgressScreen` (accurate checkpoint-vs-active stage mapping, thermal banner via `PowerManager.currentThermalStatus` + log check, LMKD-interrupted resume state, `FLAG_KEEP_SCREEN_ON` effect, cancel dialog).
5. **Phase 5 — Output & Editing Screens (`Result`, `Tune`)**
   - Redesign `ResultScreen` (thumbnail + play via `FileProvider` `ACTION_VIEW`, vocal key/range card, save feedback).
   - Redesign `TuneScreen` (sticky audio scrubber, `LazyColumn` with warning jump, collapsible VAD accordion, sticky bottom control deck with `唱到即按` haptic feedback).
6. **Phase 6 — Archive, Settings & Polish**
   - Redesign `LibraryScreen` (filter chips, export sheet, empty/search states) and `SettingsScreen` (immediate Language switch, Theme switch, IO-threaded storage bar, confirm dialogs, Licenses & Privacy sheets).
   - Run accessibility, font-scale (200%), landscape/foldable, and edge-to-edge inset passes.

### Unchanged Behavior (Strict Non-Regression List)
- **Zero changes** to `KtvPipeline.java`, `WorkerService.java`, `ModelRepository.java`, `OnnxAligner.java`, `SileroVad.java`, `AudioAnalysis.java`, `PitchShift.java`, `AlignerTokenizer.java`, `NativeMem.java`, and all native `.so` libraries (`libdemucs_main.so`, `libpitch.so`, etc.).
- **Zero changes** to `JobState.java` atomic `state.json` schema (`IMPORTED`, `AUDIO_EXTRACTED`, `SEPARATED`, `ALIGNED`, `RENDERED`, `FAILED`, `FAILED_NOMODELS`).
- **Zero changes** to job directory file contracts (`source.mp4`, `lyrics.txt`, `lrc.txt`, `trans.txt`, `lang.txt` English keys, `key.txt`, `name.txt`, `analysis.txt`, `vad_blocks.txt`, `realign.txt`, `align_out.tsv`, `lines.tsv`, `out.mp4`).
- **Zero changes** to MediaStore output location (`Movies/KTV`), filename pattern (`{stem}_{pitch}_{range}.mp4`), `FileProvider` paths (`jobs/`, `exports/`), or Android Manifest permissions.
- **Zero changes** to debug intent extras (`job`, `input`, `lyrics`, `lang`, `trans`) and `ACTION_SEND` share ingestion (keep automated FTL/emulator tests passing untouched).

### Brief Verification & Test Checklist
- [ ] **Language switch:** Switch `System → 繁體中文 → English` inside Settings; verify immediate in-place update without returning to Home, verify notification text matches chosen language, verify `lang.txt` still writes `"Korean"`/`"Chinese"`/`"English"`.
- [ ] **Theme & Insets:** Toggle Dark/Light; verify edge-to-edge status/nav bars and `imePadding()` when keyboard opens on `NewJob` and `Library`.
- [ ] **First-run & Permissions:** Fresh install shows Onboarding once; `POST_NOTIFICATIONS` requested contextually; `ACTION_SEND` bypasses Onboarding directly to `NewJob`.
- [ ] **10-sec Demo E2E:** Tap Demo on Home → Progress shows all 5 stages accurately → auto-opens `Result` → Play video → Save to `Movies/KTV` → Share.
- [ ] **Progress Edge States:** Verify (a) active background return to Home + banner tap back, (b) thermal override (`adb shell cmd thermalservice override-status 3`) shows amber pause banner, (c) killed `:worker` / stopped service with `state=SEPARATED` shows Interrupted + **Resume Processing**, (d) `ALIGNED` re-burn from `Tune` marks steps 1–3 as `Cached`, (e) `FAILED_NOMODELS` and `FAILED` show friendly copy + expandable details.
- [ ] **Tune Usability:** Play/pause `mix44.wav`, scrub slider, tap line + `⏮ Line start`, test `唱到即按`, `±0.2s`, `Ripple`, `Key ±1`, VAD accordion (on plain-text >45s job), and back-press unsaved-changes guard.
- [ ] **Storage & Library:** Search/filter Library, export CSV & HTML, clear exports, delete finished projects (verify in-progress job untouched).

---

## 7. Microcopy & Error Catalogue

Tone: **calm, direct, helpful, zero blame** (never blame the user, never expose raw Java exception strings as primary text).

| Scenario | English | 繁體中文 | Primary Action |
|---|---|---|---|
| **No models — Low space** (`FAILED_NOMODELS` & free `< 1.5 GB`) | **Not enough storage for AI models**<br>KTV needs at least 1.5 GB of free space to unpack its offline models once. Free up space and try again. | **儲存空間不足，無法準備 AI 模型**<br>首次使用需至少 1.5 GB 可用空間以建立離線模型。請清理空間後重試。 | `Open Settings` / `Retry` |
| **No models — Missing assets** (`FAILED_NOMODELS` & space OK) | **Offline AI models unavailable**<br>Required audio models could not be loaded. Reinstall the app from Google Play or check device storage. | **找不到離線 AI 模型**<br>無法載入必要音訊模型。請確認儲存空間或從 Google Play 重新安裝 App。 | `Retry` / `Back to Home` |
| **Low space warning** (Settings / pre-start `< 1.5 GB`) | **Storage is running low (820 MB free)**<br>Video rendering needs temporary workspace. Clear finished projects to avoid failures. | **手機可用空間偏低（剩餘 820 MB）**<br>燒錄影片需要暫存空間，建議先刪除已完成專案以免失敗。 | `Manage Storage` |
| **File > 10 min (Soft warning in NewJob, 10–11 min)** | **Long file detected (10:25)**<br>Songs over 10 minutes take significantly longer and use more battery. Plugging in your charger is recommended. | **檔案超過 10 分鐘（10:25）**<br>較長歌曲會大幅增加處理時間與耗電，建議接上充電器。 | *(Banner only)* |
| **File > 11 min (Hard limit / `input too long`)** | **File exceeds 10-minute limit**<br>KTV currently supports videos and songs up to 10 minutes to keep on-device processing reliable. | **檔案超過 10 分鐘上限**<br>為確保本機穩定處理，目前僅支援 10 分鐘以內的影片或音檔。 | `Choose Another File` |
| **Align failed / LRC parse empty** | **Could not align lyrics to audio**<br>Check that the lyrics match the song language and contain readable lines, or try plain text without timestamps. | **歌詞對齊失敗**<br>請確認歌詞與所選語言相符且格式正確，或改以純文字歌詞再試。 | `Edit Lyrics` / `Retry` |
| **No vocals / instrumental warning** (`vad: no speech`) | **No vocals detected in this track**<br>This file appears to be instrumental. Lyrics alignment works best with tracks that contain singing. | **未偵測到人聲**<br>此音檔似乎為純音樂。自動歌詞對齊需包含歌聲才能準確定位。 | `Edit Lyrics` |
| **Render failed** (`render failed` / `render audio-only failed`) | **Video rendering failed**<br>Your separated audio and lyrics are still saved. Check free storage and tap Retry to rebuild the video quickly. | **影片燒錄失敗**<br>已完成的伴奏與歌詞均已保留。請確認剩餘空間後點擊「重試」，無須重新分離人聲。 | `Retry` |
| **Cancel job confirm** | **Stop processing?**<br>Completed steps are saved so you can resume later, or you can delete this project now. | **確定停止處理？**<br>已完成的步驟會保留供日後繼續，您也可以直接刪除此專案釋放空間。 | `Keep Running` / `Stop & Keep` / `Stop & Delete` |
| **Delete single job confirm** | **Delete "[Song Name]"?**<br>This removes temporary project files from KTV. Videos already saved to your Gallery will stay intact. | **刪除「[Song Name]」？**<br>這會移除 App 內的專案暫存檔，已儲存至相簿的影片不會受影響。 | `Cancel` / `Delete` |
| **Delete finished jobs confirm (Settings)** | **Delete 4 finished projects?**<br>Frees 482 MB inside the app. Active jobs and videos saved to Movies/KTV will not be affected. | **刪除 4 個已完成／失敗專案？**<br>將釋放 482 MB 空間。進行中的任務及已存至相簿的影片均不會受影響。 | `Cancel` / `Delete` |
| **Timeout / LMKD interrupted guidance** | **Processing paused by system**<br>Android stopped the background task to save memory or time. Progress up to [Stage] is safely cached. | **系統暫停了背景處理**<br>Android 因記憶體或時間限制中止了任務。截至「[階段]」的進度皆已保留。 | `Resume Processing` |
| **Thermal pause banner** | **Phone is warm — briefly paused**<br>KTV slowed down to let your device cool safely. Processing resumes automatically. | **裝置溫度偏高，已暫停冷卻**<br>為保護手機，處理已自動暫停，降溫後將自動繼續。 | *(Auto-resumes)* |
| **LRCLIB empty / offline** | **No synced lyrics found.** Try searching with just the song title, or paste lyrics manually. | **找不到同步歌詞。** 請嘗試簡化歌名關鍵字，或直接貼上歌詞。 | *(Inline message)* |
| **Toast: Saved to Gallery** | Saved to Movies/KTV | 已儲存至相簿（Movies/KTV） | — |
| **Toast: Exported library** | Exported CSV list | 已匯出曲庫清單 | — |
| **Toast: Cleared exports** | Cleared 3 exported files | 已清除 3 個匯出檔案 | — |
| **Toast: Job already active** | Finish or cancel the current song before starting another. | 請先等待目前歌曲完成或取消後，再開始新專案。 | — |

---

## 8. Play Store Readiness Notes

### 1. Notification Permission (`POST_NOTIFICATIONS`) Rationale
- **Current issue:** `HomeScreen` immediately fires `permLauncher.launch(POST_NOTIFICATIONS)` inside `LaunchedEffect(Unit)` on cold start without explanation—leading to high denial rates and poor review impression.
- **Redesign:** Present a concise rationale on **Onboarding** (*"Processing takes 5–20 minutes. Allow notifications so KTV can alert you when your video is ready."*) and request permission on user tap (`Get Started`), or right before starting the first job if skipped. If denied, never nag on every launch; show a quiet inline link in Settings → Notifications.

### 2. Foreground Service (`FOREGROUND_SERVICE_MEDIA_PROCESSING`) Clarity
- Google Play strictly reviews `mediaProcessing` FGS declarations (matching the 20–30s screen recording in `PLAY_CONSOLE_CHECKLIST.md`).
- Upgrade `JobOrchestrator.buildNotification()` from generic `"KTV job / running"` to:
  - **Title:** Localized `"Creating KTV video"` / `"正在製作 KTV 影片"`
  - **Content:** Song name + current human stage (e.g., `"Twinkle Star • Separating vocals & backing"`)
  - **Tap Action (`PendingIntent`):** Re-opens `MainActivity` directly to `Scr.Progress(jobId)`
  - **Custom monochrome small icon (`ic_stat_ktv`)** instead of `android.R.drawable.stat_sys_download` (a download arrow contradicts the Play Store "no downloading" positioning!).

### 3. Accessibility & Contrast
- **Touch targets:** Enforce `minHeight = 48.dp` on all buttons, list rows, icon buttons, and Tune `-0.2s`/`+0.2s`/`Key ±1` controls.
- **Content descriptions:** Every icon-only button (`Back`, `Close`, `Play/Pause`, `Overflow menu`, `Delete`, `Search clear`) must provide localized `contentDescription`. Decorative icons pass `contentDescription = null`.
- **Semantic headings & live regions:** Apply `Modifier.semantics { heading() }` to section headers (`Recent Projects`, `Pipeline Progress`, `Storage`) and `liveRegion = LiveRegionMode.Polite` on the active stage headline and thermal pause banner so TalkBack announces transitions without spamming every elapsed second.
- **Font scaling (up to 200%):** Avoid fixed `height(...)` on cards/rows containing text; use `heightIn(min = ...)` and allow action rows (`Share` / `Tune`) to wrap or stack cleanly on narrow screens at 200% font scale.
- **Contrast:** All dark & light token pairings in Section 1 meet or exceed **WCAG 2.1 AA (≥4.5:1 text, ≥3:1 UI controls)**.

### 4. Edge-to-Edge, Orientation & Large Screens / Foldables
- **`targetSdk 36` Edge-to-Edge:** Call `enableEdgeToEdge()` in `MainActivity.onCreate()`, consume `Scaffold` `innerPadding` on every screen, apply `imePadding()` on `NewJob` and `Library`, and `navigationBarsPadding()` on sticky bottom bars (`NewJob` CTA, `Tune` control deck).
- **No portrait lock:** Allow rotation cleanly (`rememberSaveable` preserves screen + state across rotation and foldable posture changes).
- **Tablet / Foldable (`width >= 600dp`):**
  - Constrain single-column forms (`Home`, `NewJob`, `Progress`, `Settings`) to `Modifier.widthIn(max = 640.dp)` centered horizontally so inputs and buttons don't stretch awkwardly across 10-inch screens.
  - On `Result` and `Tune` in wide/landscape layouts (`width >= 720dp`), optionally place the video preview / audio controls on the left pane (`weight(0.45f)`) and metadata / lyric list on the right (`weight(0.55f)`).

### 5. Play Store Listing & Review Hygiene
- **Zero copyrighted artist/song names or "YouTube" references** anywhere in `strings.xml`, placeholders, empty states, or screenshots (use generic placeholders like `"Song title & artist"` and capture Play Store screenshots with the built-in CC0 **Twinkle Twinkle** demo).
- **1-Tap Reviewer Path:** Keep **"Try 10-Second Demo"** prominently visible on `Home` so Play reviewers can verify the full pipeline + `mediaProcessing` FGS notification in under 30 seconds without hunting for test media.
- **No dead UI stubs:** Keep future v1.1 ads/subscription slots strictly out of the shipped v1.0 UI.
