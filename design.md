# Minimal Kotlin Android Keyboard — Architecture and Design

**Status:** Implemented V1 baseline — core implementation, unit tests, and API-37 emulator instrumentation verified (`§13`, `§16`). API-34 runtime verification and physical-device manual typing remain open host gaps.

**Date:** 2026-12-07

**Scope:** Android 14/API 34 and newer; English QWERTY and Thai Kedmanee only

## 0. Decisions at a glance

The proposed implementation is deliberately small:

- One application module and one `InputMethodService`.
- One custom keyboard `View` that draws all keys on a `Canvas`.
- One immutable, compile-time keyboard data set; no XML keyboard parser or generic layout engine.
- One main-thread editor session around the current `InputConnection`; no background text worker.
- One native, programmatically built settings `Activity`; no AndroidX preference framework.
- Device-protected `SharedPreferences` for nine appearance/layout/gesture settings and the active language enum (`EN_US` / `TH_TH`); no database and no user-text storage. Always follows system DayNight theme (`Configuration.UI_MODE_NIGHT_MASK`) mapped directly to native `android.R.color.system_*` dynamic colors without hardcoded palettes.
- Android framework `InputConnection`, `EditorInfo`, ICU `BreakIterator` for cursor/delete swipes, single-Canvas text shaping + transient key-press previews + platform `VectorDrawable` functional icons, and accessibility APIs.
- No dictionaries, composing language model, suggestions, autocorrection, spell checking, gesture typing, emoji/GIF UI, clipboard history, networking, telemetry, analytics, NDK, JNI, or background service.
- No haptic feedback and no `VIBRATE` permission.
- Release R8/resource shrinking enabled; regression tests remain in test source sets and are not packaged in the release APK.

The key correctness rule is more important than a micro-optimization: all editor offsets are UTF-16 offsets. Tap/repeat backspace uses a fresh editor selection snapshot when available and requests one Unicode code point for a collapsed selection. When the selection cannot be established safely, or the editor is sensitive or legacy, delegate one logical delete to the editor. Never deliberately issue a surrogate-splitting deletion. Spacebar cursor movement and Delete-swipe word/grapheme range selection are separate policies that may use ICU grapheme boundaries only when surrounding text is available. On sensitive, legacy, or unavailable editors, Space swipe falls back to `KEYCODE_DPAD_LEFT`/`KEYCODE_DPAD_RIGHT` and leftward Delete swipe falls back to `KEYCODE_DEL` without requesting surrounding text.

---

## 1. Reference implementation audit

### 1.1 Audited revisions

The requested projects were cloned and inspected before this design was written.

| Reference | Revision audited | Upstream source | Audit result |
| --- | --- | --- | --- |
| AOSP LatinIME | `127336e9f29d69607eab55982324b210279ae8c5` (`2025-02-26`) | [android.googlesource.com/platform/packages/inputmethods/LatinIME](https://android.googlesource.com/platform/packages/inputmethods/LatinIME/) | Correct, production-oriented baseline with a very broad feature and compatibility surface. |
| Simple Keyboard | `d07976a6768db390a8fc2b834349ae7cf1009860` (`2026-12-06`) | [github.com/rkkr/simple-keyboard](https://github.com/rkkr/simple-keyboard) | Useful reduced fork and source of practical fixes, but still much larger and more abstract than this project needs. |
| LeanType | `ab77c24312b45bc7364d73d70e8c22d1b4ac6429` (`2026-12-07`) | [github.com/LeanBitLab/LeanType](https://github.com/LeanBitLab/LeanType) | Reference for Rounded visual style (`10dp`/`25dp` radii patterns, accent Enter & active Shift, dynamic `android.R.color.system_*` tokens, rounded secondary panels, and key-press previews). |

The audit examined the service manifests, lifecycle code, `RichInputConnection`, input logic, keyboard data/model classes, Canvas renderer, pointer handling, timers, settings, build configuration, and English/Thai resources.

### 1.2 What is essential from AOSP

The following AOSP concepts are retained as behavior, not copied mechanically:

1. **IME service integration**
   - An exported IME service protected by `android.permission.BIND_INPUT_METHOD`.
   - `android.view.InputMethod` intent filter and `android.view.im` metadata.
   - Subtypes for the supported languages.
   - A settings activity referenced from the input-method metadata.

2. **Framework lifecycle**
   - `onCreate`, `onCreateInputView`, `onStartInput`, `onStartInputView`, `onUpdateSelection`, `onFinishInputView`, `onFinishInput`, `onDestroy`.
   - `onComputeInsets` so only the keyboard's actual region is touchable.
   - `onConfigurationChanged` for orientation/theme/geometry invalidation.

3. **Editor protocol**
   - `EditorInfo.inputType` and `imeOptions` classification.
   - Audited `InputConnection` operations include `commitText`, `deleteSurroundingTextInCodePoints`, `getSurroundingText`, `getTextBeforeCursor`, `setSelection`, `performEditorAction`, and the narrowly scoped `sendKeyEvent` fallback. V1 uses only the operations required by its feature paths; `replaceText`, legacy `deleteSurroundingText`, and batch-edit wrappers are reference points, not V1 operations.
   - Explicit handling of mutation rejection, unavailable text reads (`null`), and actual lifecycle/transport invalidation; these outcomes are not interchangeable.

4. **Key interaction behavior**
   - Separate visual key geometry and touch hit boxes.
   - Key repeat for backspace.
   - Long-press secondary-key selection.
   - A stateful alphabet/symbol/shift model.
   - Cancellation of all pointer/timer state when the input view closes.

5. **Accessibility principle**
   - A keyboard surface must expose individual keys, labels, actions, and state even when rendered by a single view.

6. **License hygiene**
   - AOSP files carry Apache-2.0 notices and the AOSP `NOTICE` attribution.
   - Simple Keyboard is an Apache-2.0 derivative and retains AOSP and contributor notices.
   - No source file will be mechanically translated into Kotlin. If a future implementation reuses a data table or algorithm, the relevant copyright/Apache notice and a source attribution will be retained in the project `NOTICE` file.

### 1.3 Important practical fixes visible in Simple Keyboard

Simple Keyboard provides several useful compatibility/correctness observations:

- It uses `EditorInfo.getInitialSurroundingText` on newer Android releases to avoid an unnecessary initial IPC when the editor supplies the initial snapshot.
- It uses `InputConnection.getSurroundingText` for a coherent before/selection/after snapshot instead of independently querying three pieces that can race.
- It uses API-34 `InputConnection.replaceText` when replacing a known range, with a fallback in its older-version code path. This is an audited reference behavior only; V1 uses `commitText` for selection replacement and does not add `replaceText`.
- It explicitly handles custom `EditorInfo.actionLabel`/`actionId`, `IME_ACTION_*`, `IME_FLAG_NO_ENTER_ACTION`, and multiline input.
- It distinguishes password, numeric-password, visible-password, email, URI, and general text fields when choosing behavior.
- It deletes supplementary code points without splitting UTF-16 surrogate pairs.
- It has a more compact input path than current AOSP because dictionary, suggestion, gesture, emoji, spell-check, and personalization systems were removed.
- Its `onComputeInsets` and input-view cleanup illustrate that the IME window, visible keyboard, touch region, and pointer cancellation are separate concerns.
- Its Thai resources provide a conventional mobile Kedmanee mapping, including `ฃ`/`ฅ` and secondary numeric/symbol keys. They are not identical to the physical TIS 820-2538 layout; see §4.4.

These are behavior references, not an endorsement of the entire fork.

### 1.4 What is not being reused

#### AOSP-only or AOSP-dominated overhead

The audited AOSP checkout contains approximately 307 Java files, 2,149 resource files, 28.6 MB of resources, and 28.8 MB of dictionary data before building. The following are outside this project's scope:

- Native `libjni_latinime`, NDK build, and JNI dictionary code.
- Binary dictionaries, dictionary packs, network download/update code, and dictionary providers.
- Prediction, suggestion strips, autocorrection, personalization, user history, contacts dictionaries, spell checking, and corrections.
- Emoji keyboard and emoji category UI.
- Gesture typing, batch input, gesture trail/preview, and gesture consumers.
- Hardware-keyboard decoders and physical-keyboard-specific behavior.
- Setup wizard, permissions activity, account receivers, boot/locale/dictionary receivers, backup agent, and content providers.
- AOSP's API-21-to-current compatibility wrappers and deprecated platform workarounds.
- Multiple display/old-window workarounds that are not needed for an API-34 minimum.
- Large locale/resource matrices, density-specific bitmap key skins, old Holo/ICS/KLP themes, and multiple visual themes.
- Suggestions/candidate view and its touch-forwarding machinery.

#### Simple Keyboard overhead that is still unnecessary here

Simple Keyboard is much smaller, but its current tree still contains 95 Java files and about 600 resource files, including 366 XML keyboard/layout files and 85 localized resource directories. The proposed implementation does not retain:

- XML parsing and `KeyboardBuilder`/`KeyboardParams`/`KeyboardRow`/`KeySpecParser` abstractions.
- Generic support for dozens of languages and downloadable layouts.
- Compatibility classes whose purpose is API levels below 34.
- Audio/haptic feedback code and its remaining `VIBRATE` permission.
- Key-preview `View`/animation infrastructure and separate more-keys window hierarchy.
- Delete-swipe and other gesture-like pointer modes not requested here.
- Clipboard paste UI and clipboard-related behavior; Android's editor remains responsible for its normal clipboard operations.
- Global singleton managers, event buses, broad `InputTransaction` plumbing, and unused action types.
- The `ExecutorService` used to reload surrounding text asynchronously. It adds a thread, lifetime/shutdown behavior, stale-snapshot races, and allocation without a measured benefit for this small API-34-only IME.
- The Simple Keyboard `getUnicodeSteps` heuristic. It recognizes surrogates and some ZWJ cases but is not a substitute for ICU grapheme segmentation and is not sufficient as the Thai combining-mark policy.

### 1.5 Components worth reimplementing from first principles

| Concern | Decision | Reason |
| --- | --- | --- |
| Service and metadata | Reimplement directly with platform APIs | The integration surface is small and compatibility code is unnecessary at minSdk 34. |
| Editor session | Reimplement as one small session object | AOSP's `RichInputConnection` contains suggestion/composition/history hooks that are out of scope. |
| Layout data | Reimplement as flat immutable Kotlin constants | Three required layout families do not justify XML parsing or a general layout engine. |
| Rendering | Reimplement one Canvas view | One view minimizes hierarchy and per-key allocations; accessibility is added deliberately. |
| Touch handling | Reimplement a fixed-size rollover touch state machine | Long press, backspace repeat, backspace delete-swipe selection, space cursor movement, and two-finger rollover typing are required; open popups, space drags, and delete swipes cancel on a second finger. |
| Settings | Reimplement with native framework widgets | A small settings screen does not justify AndroidX Preferences or fragments. |
| Unicode boundaries | Use `android.icu.text.BreakIterator` only for space cursor and delete swipes | Tap/repeat backspace remains code-point based for natural Thai behavior; ICU is not placed in the tap-deletion hot path. |
| Text shaping | Use `Canvas.drawText`/`Paint` | Android's shaping stack is safer and more complete than a custom Thai renderer. |

---

## 2. Minimal feature specification

### 2.1 Supported input modes

Keybare exposes a single universal ASCII-capable system IME subtype (`English / Thai`, `imeSubtypeMode="keyboard"`, `isAsciiCapable="true"`, without `supportsSwitchingToNextInputMethod="true"`) and manages its two languages internally:

- `en-US` (`EN_US`), English QWERTY.
- `th-TH` (`TH_TH`), Thai Kedmanee.

**Superseding system multi-subtype switching:** Declaring separate `en-US` and `th-TH` `<subtype>` entries with `InputMethodService.switchToNextInputMethod(true)` causes Android to implicitly enable only the subtype matching the device's system locale (leaving single-locale devices stuck on either English or Thai), while system settings routes directly to `SettingsActivity` and OEMs fragment or restrict `ACTION_INPUT_METHOD_SUBTYPE_SETTINGS`. Using one locale-agnostic ASCII-capable system subtype guarantees both QWERTY and Kedmanee are always available out of the box with 1-tap switching, persists the active language (`EN_US` / `TH_TH`, defaulting from the primary configuration locale when unset) in device-protected `ConfigStore`, and leaves cross-IME switching to Android's system IME switcher.

### 2.2 Layouts

The runtime layout state has these pages:

- `ALPHABET`: current language's base alphabet layout.
- `ALPHABET_SHIFTED`: current language's shifted layer.
- `SYMBOLS`: punctuation/symbol layer.
- `SYMBOLS_SHIFTED`: alternate symbol layer.
- `NUMERIC`: context-specific numeric layout for number, phone, and date/time fields.

`ALPHABET_SHIFTED` is a state of the alphabet page rather than a separately parsed keyboard. The same applies to symbol shift. The numeric page is selected from `EditorInfo.inputType` and is never used to infer a language.

### 2.3 Required key behavior

- Primary text keys commit exactly their immutable output string.
- Shift changes the alphabet/symbol page and is consumed after one alphabetic character unless locked by the explicit shift-lock transition.
- Language switch toggles directly in-app between `EN_US` and `TH_TH` via `KeyboardState.onToggleLanguage()`, persists the active language in device-protected `ConfigStore`, updates `EditorSession` locale, and refreshes `KeyboardView` (returning from Symbols to Alphabet and clearing shift state). Toggling is ignored on `IME_FLAG_FORCE_ASCII` and `NUMERIC` fields; cross-IME switching remains handled by Android's system IME switcher.
- Symbol and numeric keys never invoke a dictionary or autocorrection path.
- Long press opens a drawn secondary-key panel for keys with secondary outputs. The panel is part of the same keyboard view, not a `PopupWindow`.
- Releasing a selected secondary key commits only that key's output.
- Backspace replaces a freshly confirmed selection or deletes one Unicode code point before a freshly confirmed collapsed cursor, and supports leftward Delete swipe (selecting backward/forward by ICU grapheme cluster with release-to-delete and cancel-to-restore, or `KEYCODE_DEL` fallback on sensitive/legacy editors). For sensitive, legacy, or selection-unknown editors on tap/repeat, delegate one logical delete to the editor (§6.3). Repeat stops on rejection; never deliberately split a surrogate pair. Thai combining marks are removed one code point at a time on the direct tap/repeat path.
- Space commits U+0020 on a stationary tap. Once horizontal dragging crosses the threshold (when enabled), the gesture never commits a space, even if movement is unavailable. Cursor steps move/resize selection using transient surrounding text and verified absolute offsets with smooth boundary clamping, or `KEYCODE_DPAD_LEFT`/`KEYCODE_DPAD_RIGHT` fallback on sensitive/legacy/unavailable editors (§6.4).
- Enter either performs the editor action or commits U+000A according to the editor classification below.
- No haptic or audio feedback is generated.

### 2.4 Editor-field behavior

The input classifier is a compact immutable value derived from `EditorInfo`:

- `TYPE_CLASS_TEXT`: alphabet layout for the current subtype.
- Text password/visible-password/web-password: no suggestions because suggestions do not exist; no user text is stored or logged; punctuation and symbols remain available.
- `TYPE_TEXT_FLAG_MULTI_LINE`: show a newline Enter key unless the editor explicitly supplies a usable action and `IME_FLAG_NO_ENTER_ACTION` is not set.
- `TYPE_CLASS_NUMBER`: numeric layout; honor decimal and signed flags; send text through `commitText`, not synthetic key events.
- `TYPE_CLASS_PHONE`: phone/numeric layout with the required phone punctuation.
- `TYPE_CLASS_DATETIME`: numeric layout with the minimum date/time punctuation needed by the field.
- `TYPE_NULL`: use the smallest safe legacy `KeyEvent` fallback only when direct text editing is not possible; this is not the normal path.
- `IME_FLAG_FORCE_ASCII`: select ASCII-capable output where the current field requests it; when Thai is active, temporarily show the English alphabet for that field without changing the stored active language. Keep symbol/numeric pages ASCII-capable while this flag is set.

Enter resolution is deterministic:

1. If `IME_FLAG_NO_ENTER_ACTION` is set, commit `"\n"`.
2. Otherwise, if a custom `actionLabel` is supplied, call `performEditorAction(actionId)`.
3. Otherwise, if the masked action is an explicit usable action (e.g. DONE, GO, SEARCH, SEND, NEXT, PREVIOUS), call `performEditorAction` with that action. For NONE/UNSPECIFIED, commit `"\n"`; do not invent a default action.
4. For `TYPE_NULL`, use the editor-owned Enter key-event pair instead of assuming `commitText` is supported. Do not retry a rejected action as newline.

This deliberately follows the Android editor contract rather than guessing from the visual label.

### 2.5 Explicit exclusions

The APK will contain no dictionary or language model, no prediction/suggestions/autocorrect, no spell-check service, no gesture typing, no emoji/GIF surface, no clipboard history, no network permission, no telemetry, no analytics, no additional languages, and no background worker.

---

## 3. Architecture and component boundaries

### 3.1 Component graph

```mermaid
flowchart TD
    S[KeyboardImeService] --> E[EditorSession]
    S --> K[KeyboardState]
    S --> V[KeyboardView]
    S --> C[ConfigStore]
    V --> K
    V --> G[Geometry/Layout]
    V --> E
    A[SettingsActivity] --> C
    E --> IC[Current InputConnection]
    E --> U[ICU BreakIterator]
```

### 3.2 Components

#### `KeyboardImeService`

Owns only Android lifecycle integration and coordinates the three runtime objects. It does not draw keys and does not contain text-editing algorithms.

Responsibilities:

- Create/reuse the keyboard view.
- Forward lifecycle/editor callbacks to `EditorSession`.
- Apply `KeyboardState` and `Config` to the view.
- Set input-window insets and cancel active touch state at the correct lifecycle points.
- Launch settings.
- Toggle and persist the active language (`EN_US` / `TH_TH`).

Resource cost: one service object, one view, one main-thread `Handler` for touch timers. No service thread.

Simpler alternative: putting all code in the service. Rejected because lifecycle, editor failures, and rendering state become entangled and difficult to test.

#### `EditorSession`

Owns the current `InputConnection`, a monotonically increasing session generation, sanitized `EditorInfo` classification, and possibly-unknown UTF-16 selection offsets. It does not retain a persistent surrounding-text cache.

Responsibilities:

- Begin/end a session on `onStartInput`/`onFinishInput`.
- Accept `onUpdateSelection` without assuming that an absolute document length is known.
- Commit text, delete selections/code points, move selection when an absolute target is known, and perform editor actions.
- Distinguish mutation acceptance, unavailable text reads, operation rejection, and lifecycle/transport invalidation.
- Never log text, `EditorInfo` package-private data, password content, or selection contents.

Resource cost: selection integers, a connection reference, and operation-local text snapshots for selection-dependent deletion or cursor movement. No persistent text cache is allocated. A drag retains only its expected absolute cursor position and gesture state, not text.

Simpler alternative: call `getCurrentInputConnection()` in every key handler. Rejected because it makes lifecycle races and connection-result handling harder to enforce.

#### `KeyboardState`

A small mutable state holder for the active subtype, page, shift mode, numeric variant, and epoch. Layout definitions remain immutable.

Resource cost: a handful of primitives and one enum-like byte. No observer list or reactive framework.

#### `KeyboardView`

A final custom `View` that owns `Paint` objects, cached `KeyboardPalette` + `BlendModeColorFilter`s resolved from `KeyboardTheme`, the current `LayoutGeometry`, pressed/selected key state, transient key-press preview state, accessibility provider, and the long-press/repeat/preview-dismiss callbacks.

Resource cost: one view and a few reusable `Paint`, `Rect`, `BlendModeColorFilter`, and primitive-array objects. No child key views, bitmap cache, animation objects, or popup window.

#### `ConfigStore`

Reads/writes the nine validated settings (`Config` snapshot) and the separate `active_language` enum (`EN_US` / `TH_TH`) from one named device-protected `SharedPreferences` file so `SettingsActivity` cannot clobber the active language. It does not observe or store input text.

#### `SettingsActivity`

A normal Android `Activity` with native framework `LinearLayout`, `TextView`, `SeekBar`, and `Switch` controls. It always uses `Theme_DeviceDefault_DayNight` (matching the system light/dark theme) and writes `Config` values. It does not share the keyboard view or editor session.

---

## 4. Layout data representation

### 4.1 Flat immutable definitions

Definitions are Kotlin `object` constants, not runtime XML. Each layout is represented by parallel immutable arrays:

- `keyCount: Int`
- `primaryOutput: Array<String?>`
- `displayLabel: Array<String?>`
- `secondaryOutputs: Array<Array<String>?>`
- `kind: ByteArray` (`TEXT`, `SHIFT`, `DELETE`, `SPACE`, `ENTER`, `LANGUAGE`, `SYMBOLS`, `NUMERIC`, `NOOP`)
- `row: ByteArray`
- `widthUnits: ShortArray`
- `flags: ByteArray` (`REPEATABLE`, `HAS_SECONDARIES`, `NO_PREVIEW`, `SHIFT_DEPENDENT`)

The output string and display label are separate. For example, a Thai combining mark is committed as its actual code point while its label is independently chosen for legibility and accessibility. No artificial leading space is inserted into committed Thai text.

A `LayoutSpec` owns its arrays privately and never exposes mutable arrays to callers; Kotlin `val` alone does not make an array immutable. Start with the simplest static representation that meets the contract; parallel primitive arrays are an implementation option, not a required optimization. It is valid for all display sizes. Geometry is calculated from it only after the view has a measured width/height.

### 4.2 Geometry calculation

Before measuring the keyboard itself, derive a non-circular reference rectangle from the display/window metrics:

1. Obtain the reference display/window bounds for the IME's actual display independently of the IME view height, using the display-associated `WindowManager.maximumWindowMetrics` as the reference. Do not use the IME's potentially already-sized current window as the reference height.
2. Subtract stable system-bar and display-cutout insets (not IME insets), producing `referenceScreenWidthPx` and `referenceScreenHeightPx`. Respect the measured width and the framework's available height constraints, including multi-window.
3. Compute keyboard height as the configured fraction of `referenceScreenHeightPx`, then use the actual input-window height delivered by the framework only as an upper bound. The keyboard height is never a fraction of its own already-sized window.
4. Convert proportional side/bottom padding from the reference width/height; do not use device-specific offsets.
5. Calculate available row width after proportional side padding.
6. Sum each row's integer width units and distribute remaining pixel rounding error deterministically from left to right.
7. Treat configured height as the total keyboard view budget, including bottom padding. Reserve bottom padding and gaps, then distribute the remaining height among rows. Clamp padding to preserve positive key areas; if the available geometry cannot support a usable layout, show a non-interactive empty surface until valid constraints arrive. Do not add padding twice or expand hit targets into the bottom padding.
8. Calculate a separate hit rectangle by expanding the visual rectangle only into adjacent gaps and clamping to the keyboard bounds.
9. Store all rectangles in primitive `IntArray`s.

Invariants:

- Visual rectangles never overlap.
- Hit rectangles may overlap only in a declared gap, and hit selection resolves to the key whose visual center is closest to the touch point, with a stable left-to-right tie break.
- All rectangles are inside the measured view except the explicitly clipped hit expansion.
- The same `LayoutSpec + Config + measured size` produces identical geometry.
- Geometry contains no device model, density bucket, or locale-specific offset.
- Reference screen geometry is established before keyboard height is computed; no height/padding circularity is possible.

### 4.3 English QWERTY

The English definition derives from conventional English QWERTY plus Simple Keyboard's long-press special characters (`rowkeys_qwerty{0,1,2,3}.xml`). It contains the normal three alphabet rows plus the bottom action row (`EN_BASE` / `EN_SHIFT` and `EN_BASE_PLAIN` / `EN_SHIFT_PLAIN`), or a dedicated `1..0` row on top (`EN_BASE_NUM` / `EN_SHIFT_NUM` and plain variants, 5 rows) when "Show separate number row" is enabled. When the separate number row is enabled, digit hints and digit secondaries on `q..p` are omitted, and when QWERTY special characters are enabled (`Config.showSpecialChars`), `a..l` (`@ # $ % & - + ( )`), `z..m` (`* " ' : ; ! ?`), and — in separate-number-row mode — `q..p` (`_ \ | = [ ] < > { }`) provide long-press secondary characters and top-right hints (with `,` -> `;` on the bottom row). Alphabet output is ASCII lower/upper case; numeric layouts use ASCII digits.

### 4.4 Thai Kedmanee mapping and verification gate

**Source of record and layout decision.** TIS 820-2538 (1995), [official catalogue](https://a.tisi.go.th/t/?n=820-2538) and [NECTEC reproduction, §4.1 Table 1 / Figure 2](https://www.nectec.or.th/it-standards/std820/std820.html), is the physical-keyboard standard. It is not identical to conventional Windows Kedmanee or the Android mobile adaptation. The NECTEC reproduction explicitly places ฿ on E01 base and ๅ on E01 shift, and ฅ on D13 base / ฃ on shift (B00 alternative). It includes ๏/๛ on E00 and ๎ on shifted E07; some combining marks in the online transcription are garbled. The publisher recommends checking the hard copy. Do not claim an exact full TIS transcription or certification from that page alone.

For daily mobile use, V1 deliberately chooses **conventional Kedmanee mobile**, based on the [Unicode CLDR Windows Kedmanee chart](https://www.unicode.org/cldr/charts/43/keyboards/layouts/th.html) and the audited [Simple Keyboard Thai rows](https://github.com/rkkr/simple-keyboard/tree/d07976a6768db390a8fc2b834349ae7cf1009860/app/src/main/res/xml). Preserve the familiar mobile arrangement, not the different physical TIS key positions. Use the following explicit V1 vector as the product contract:

| Mobile row | Base | Shift |
| --- | --- | --- |
| 1 | `ๅ / - ภ ถ ุ ึ ค ต จ ข ช` | `+ ๑ ๒ ๓ ๔ ู ฿ ๕ ๖ ๗ ๘ ๙` |
| 2 | `ๆ ไ ำ พ ะ ั ี ร น ย บ ล` | `๐ " ฎ ฑ ธ ํ ๊ ณ ฯ ญ ฐ ,` |
| 3 | `ฟ ห ก ด เ ้ ่ า ส ว ง ฃ` | `ฤ ฆ ฏ โ ฌ ็ ๋ ษ ศ ซ . ฅ` |
| 4 | `ผ ป แ อ ิ ื ท ม ใ ฝ` | `( ) ฉ ฮ ฺ ์ ? ฒ ฬ ฦ` |

The mobile vector follows conventional CLDR Kedmanee with a single ฃ/ฅ key at the end of row 3, rather than both desktop alternatives. It intentionally uses `-` (U+002D, CLDR) instead of `_` (U+005F, AOSP/Simple Keyboard row 1). `_` and `%` remain available in symbols. This is an explicit mobile design choice, not a claim of physical TIS compliance. The base and shift outputs for ฃ/ฅ are conventional Kedmanee, not the reversed TIS-2538 pair.

- Add a separate action row (language, symbols, space, punctuation and Enter); put shift/delete where the four Thai rows remain usable, following the existing mobile arrangement.
- Provide the ASCII digits 1–9 on long press of `/ - ภ ถ ค ต จ ข ช`, respectively, and `0` on `ๆ`, without changing primary/shift mappings. When "Show separate number row" is enabled (`TH_BASE_NUM` / `TH_SHIFT_NUM`, 6 rows), prepend an ASCII `1..0` row with Thai digits `๑..๐` (including top-right hints) on long press and omit those redundant digit hints/secondaries on `/ - ภ ถ ค ต จ ข ช ๆ` (retaining `_` on `-` with its corner hint). Thai digits remain available on the shifted layer. Every key with secondary outputs exposes its first secondary label as its top-right corner hint (`ฯ`/`ๅ` -> `๏`, `,` -> `;`, etc.), and other secondary symbols are explicit mobile mappings rather than inferred from the physical standard.
- Ensure optional Thai signs `๎` (U+0E4E), `๏` (U+0E4F), `๚` (U+0E5A), `๛` (U+0E5B) are reachable through explicit secondary or symbol outputs. Keep Thai text outputs separate from visual labels: standalone combining marks use a display-only leading space (`" " + mark`, matching AOSP LatinIME) without a dotted circle (`◌`), horizontally centered on the glyph's rendered ink bounds.
- Verify the product vector row by row against CLDR and the audited mobile XML, including the documented differences. Unit tests pin the exact code points of the primary/shift and secondary vectors; no separate runtime layout parser or source verification framework.

The physical-standard hard-copy verification is necessary only if claiming TIS compliance or adding a strict TIS layout later. Neither is in V1. The existing source references establish the conventional mobile mapping; the final mobile character inventory and manual typing check remain release gates.

### 4.5 Typography and label fitting

Use width- and height-aware base sizing, then apply the independent 50–100% user font scale. System font scaling applies to Settings UI, not keyboard labels. Typography is computed on layout, config, or theme change, not inside the per-frame draw loop.

1. Center every key's primary rectangle symmetrically inside its padded visual bounds regardless of whether an optional hint exists, so primary glyphs align identically across hinted and unhinted keys. When the layout requests a visible hint, place it in a compact top-right corner rectangle inside the key bounds.
2. At a role's nominal size `min(rowHeight * heightRatio, usableWidth * widthRatio)`, apply `fontScalePercent / 100f`. Measure with the actual typeface and `Paint`: text advance, glyph bounds including left/right overhang, and ascent/descent (include glyph excursions beyond the metrics). Use these measurements to calculate both width and height fit factors.
3. Set `size = nominalScaledSize * min(1, widthFit, heightFit)`. Re-measure at the final size to account for rounding, shaping and hinting. Derive the baseline and x-position from the actual final bounds/metrics so the ink fits its reserved rectangle. Include any outline/shadow in the padding or omit those effects. No horizontal distortion and no iterative collision solver.
4. Never let a minimum readability threshold override the available space. If the final measured bounds still cannot fit, use a predeclared short label or icon for functional keys, with the full accessible label; omit a nonessential hint. For character keys, use a valid smaller label of the same output, or report unusable geometry and adjust the layout height/padding rather than silently replace the character. Clip drawing to the assigned region as a last safety guard, not as a passing layout test. A supported layout must pass the measured bounds check without clipping its primary labels.
5. Apply the same policy to secondary panel labels. The secondary output remains accessible/selectable even if its inline hint is omitted.

Use Android shaping and a display-only leading-space label (`" " + mark`) for standalone combining marks, horizontally centered on glyph ink bounds rather than showing a dotted circle (`◌`). Never insert the leading space into committed text. Cache only the final geometry-dependent draw parameters, not user text.

### 4.6 Numeric layout

Numeric definitions are separate compact tables so that number fields do not accidentally receive Thai digits or alphabetic output. Variants are selected from:

- decimal allowed,
- signed allowed,
- phone punctuation,
- date/time punctuation,
- password (same numeric characters, no extra display behavior).

---

## 5. IME lifecycle and state model

### 5.1 Lifecycle states

`KeyboardImeService` and `EditorSession` use these conceptual states:

- `CREATED`: service exists, no editor attached.
- `INPUT_STARTED`: `EditorInfo` accepted, connection may still be unavailable during a framework transition.
- `VIEW_SHOWN`: keyboard view is attached and may receive input.
- `INPUT_FINISHING`: callbacks/touches are being cancelled; no new editor operation is accepted.
- `DESTROYED`: all references and callbacks are cleared.

Every editor operation checks both `state == VIEW_SHOWN` where a visible view is required and `connectionGeneration == activeGeneration`. A stale delayed callback is a no-op.

### 5.2 Start sequence

`onStartInput(editorInfo, restarting)`:

1. Increment the session generation.
2. Cancel long press/repeat callbacks from the previous editor.
3. Clear the old connection and any one-operation text context.
4. Classify `EditorInfo` without logging text or sensitive fields.
5. Record initial selection only if both offsets are non-negative; otherwise mark the absolute selection as unknown.
6. Do not request or retain surrounding text during startup.

`onStartInputView(editorInfo, restarting)`:

1. Call the framework superclass first.
2. Load the current configuration snapshot from the device-protected store.
3. Apply active language, editor classification, orientation, theme, and geometry.
4. Bind `getCurrentInputConnection()` to the active generation.
5. Reset the page to alphabet or numeric as appropriate and derive initial shift from `initialCapsMode`.

The view may be created before or after `onStartInputView`; both orders are valid. Startup does not perform speculative editor reads.

### 5.3 Selection updates

`onUpdateSelection` updates the last reported selection for the active editor. Unknown offsets remain unknown, and no callback is assumed to describe the result of the most recent queued mutation. Callback positions are advisory; never use them alone to decide a destructive operation or an absolute cursor step.

After an accepted mutation, mark the reported selection unconfirmed until a later callback or read supplies new information. A callback is useful for visual state, not a transactional acknowledgment. Deletion and space dragging obtain operation-local editor snapshots as specified in §6.3–6.4. Do not query text on every selection callback. Never derive document length from a substring.

During a space drag, keep only the expected absolute cursor from the last accepted step. A delayed callback reporting an old position does not cancel the gesture or certify a new position; the next fresh snapshot is compared to the expected cursor before another move. Lifecycle changes always cancel the gesture.

V1 does not implement autocapitalization beyond the initial caps hint unless an explicit later framework caps-mode read is required and justified. Shift state never rewrites existing text.

### 5.4 Finish sequence

`onFinishInputView`:

- Cancel long press, repeat, popup, and pointer state.
- Clear the keyboard view's pressed state.
- Clear transient surrounding text and accessibility focus.

`onFinishInput`:

- Do not start editor cleanup operations during finish; an operation either completes its direct framework call or has already been cancelled.
- Clear the connection and editor classification.
- Clear any one-operation text context.
- Increment the generation so delayed callbacks cannot edit a new field.
- Never call `InputConnection.closeConnection()`; that callback belongs to the system/editor side of the protocol.

The code must tolerate finish callbacks arriving after a failed start, and start callbacks arriving during orientation changes.

### 5.5 No text persistence/logging invariant

No user-entered text, selected text, password text, surrounding text, or generated output is written to preferences, files, crash messages, metrics, or logs. Debug builds may log event names and integer state identifiers only, never text or package-private editor content.

---

## 6. InputConnection and text-editing design

### 6.1 Commit path

Normal keys use:

```text
if active connection exists:
    inputConnection.commitText(output, 1)
else:
    do nothing; classify the absent connection from the lifecycle state rather than as a rejected mutation
```

`output` is an immutable `String` from the layout table. No per-key `StringBuilder`, event object, or `Spannable` is created in the hot path.

All operation return values are checked, but they are not collapsed into one meaning. A successful mutation (`true`) means the request was accepted; it does not prove that the editor has already reported the resulting selection. A rejected mutation (`false`) stops the current operation/gesture and marks reported selection unconfirmed; it does not authorize the IME to call `closeConnection()`, retry a potentially applied edit, or assume that the entire document is invalid. A lifecycle generation change, a `null` current connection, or a transport/runtime failure marks the session `INVALIDATED`. A text-read `null` is `SURROUNDING_UNAVAILABLE`, not an invalidation.

### 6.2 Selection replacement

A selection is replaced with `commitText`, which follows the editor contract and removes the selected range. The V1 path does not call `replaceText`: it has no suggestion/replacement feature that needs it, and avoiding that extra operation keeps the editor contract small. No V1 action requires a batch-edit wrapper; each editor operation is sent directly and its return value is classified.

### 6.3 Backspace and supplementary Unicode

Backspace is character/code-point based on the direct path; it is not unconditional grapheme deletion. Selection offsets are UTF-16 units. `deleteSurroundingTextInCodePoints(1, 0)` excludes selected text, so it must not be used just because an old callback said the selection was collapsed.

For each tap/repeat tick, while the editor generation and connection are current:

1. For normal non-sensitive editors, request `getSurroundingText(0, 0, 0)` to obtain an operation-local selection snapshot. Validate its selection indices against the returned text. The absolute document offset is not needed to distinguish a collapsed selection from a range. Do not retain the returned text after this operation.
2. For a valid nonempty range, send `commitText("", 1)` once. For a valid collapsed selection, send `deleteSurroundingTextInCodePoints(1, 0)` once. Neither branch uses a previous callback to infer current selection.
3. For a null/invalid snapshot, password field or `TYPE_NULL`, skip selection-dependent operations and delegate one logical delete through `sendKeyEvent(KEYCODE_DEL)` with a matching down/up pair. Do not read password surrounding text. The editor controls deletion semantics on this fallback; it may delete a grapheme rather than a single Thai mark. Do not claim code-point behavior on that path.
4. A rejected mutation, including a rejected key-event pair, stops repeat and marks selection unconfirmed. Do not follow a failed or ambiguous destructive mutation with another deletion in the same tick. Reacquire the active editor on the next user gesture/lifecycle as needed; never replay the previous command.

The direct path never asks to split a surrogate pair. An Android editor can change selection between a read and a subsequent mutation; the public IME API provides no atomic compare-and-delete primitive. This design removes reliance on stale cached selection, not all possible external editor races. Test this limitation and keep the editor-owned fallback for unknown state rather than guessing.

The fresh selection read costs an IPC per direct backspace. Measure this explicitly during repeat; do not build a persistent text cache or optimistic selection-prediction protocol to save it before a demonstrated bottleneck. No ICU is needed for tap/repeat deletion.

Horizontal leftward swipe from the Delete key transitions into `DELETE_SWIPE`, cancelling repeat and selecting backward (and shrinking forward on rightward movement) by ICU grapheme cluster within an operation-local surrounding-text snapshot anchored at the initial selection end. Releasing after a swipe commits the deletion of the highlighted selection (when non-collapsed) rather than firing an extra tap delete; cancelling or second-finger rollover restores the original collapsed cursor without deleting. On sensitive, legacy, or selection-unavailable editors, leftward swipe steps dispatch one `KEYCODE_DEL` pair per step without requesting surrounding text.

### 6.4 Cursor movement on space

Use one bounded, operation-local `getSurroundingText(64, 64, 0)` read per requested movement step, only after a horizontal gesture crosses the threshold (when `spaceSwipeEnabled` is true). No text snapshot is stored between steps. Sensitive, legacy (`TYPE_NULL`), or missing/invalid surrounding-text editors fall back to `KEYCODE_DPAD_LEFT`/`KEYCODE_DPAD_RIGHT` pairs without requesting surrounding text. Crossing the threshold always consumes the space gesture, even when movement fails.

Validate `SurroundingText` selection indices and `offset >= 0`; use checked arithmetic to obtain absolute positions. When movement begins on a non-collapsed selection, record the stationary anchor and adjust only the active selection end (mirroring Simple Keyboard); otherwise record the initial cursor. On subsequent steps, continue only if the fresh snapshot matches the previous accepted cursor/end position. When a target reaches the start or end of available context/document, clamp cleanly at that boundary while keeping the drag alive so reversing direction continues smoothly. Delayed `onUpdateSelection` notifications alone do not terminate an otherwise valid drag.

Use one reusable `android.icu.text.BreakIterator.getCharacterInstance(currentLocale)` to find the neighboring grapheme boundary in the supplied snapshot. Move only to a valid internal boundary or confirmed document edge whose context is present; do not assume a truncated window edge is a document boundary, or use an incomplete edge cluster. Check that no target bisects a surrogate pair.

Call `setSelection(anchor, activeTarget)` (or `(target, target)` when collapsed) once for the verified absolute target. On success retain only the expected end/anchor integers; on rejection cancel movement. Clear gesture state on up/cancel, view hide, layout change or generation change. Clear the iterator's text after the operation so it cannot retain editor content. A stationary release before the threshold commits one space.

### 6.5 Editor actions and newline

The Enter algorithm is defined in section 2.4. `performEditorAction` is used only for an action selected from current `EditorInfo`; a stale action is never sent after a new editor generation starts.

### 6.6 Composing text

This project does not use language composition or prediction. It calls `commitText`, not `setComposingText`, for ordinary keys. It does not call `finishComposingText` speculatively before every destructive action: that is an extra editor operation and may be expensive. No local composition or surrounding-text cache is maintained.

### 6.7 Failure handling

An invalid or unusual editor is normal during rotation, app replacement, focus changes, process death, and custom-editor implementations. The session uses explicit outcomes:

- `Accepted`: a mutating API returned `true`; the request was accepted, but reported selection is now unconfirmed. Do not predict editor text or assume the mutation is already visible.
- `Rejected`: a mutating API returned `false`; stop the current operation/gesture, mark reported selection unconfirmed, and do not infer document contents or length. The API often uses false for an invalid connection; it does not justify replaying a mutation or closing the connection.
- `SurroundingUnavailable`: a read API returned `null`, invalid data, or is unsupported; use editor-owned delete for unknown selection, and stop absolute cursor dragging. Normal commits need no text read.
- `Invalidated`: the lifecycle generation changed, the current connection is `null`, or a transport/runtime failure made the reference unusable; discard it and wait for the next lifecycle callback.

The session must also:

- cancel only the current operation, never retry indefinitely;
- never show a dialog or log input contents;
- never send an operation to a connection belonging to a previous generation;
- never call `InputConnection.closeConnection()` from the IME.

---

## 7. Rendering, touch, and accessibility

### 7.1 Why Canvas is preferred here

A lightweight native child view per key would get accessibility and click semantics for free, but it would add roughly forty view objects, layout traversal, drawable/state-list resources, per-view listeners, and more complicated orientation/theme updates. It also makes visual geometry and touch geometry harder to keep independent.

A single Canvas view has:

- one measure/layout pass;
- one `Paint` set and one draw traversal;
- no per-key view allocation or listener dispatch;
- deterministic geometry and direct hit testing;
- straightforward invalidation of only the old/new pressed key rectangles.

The cost is an accessibility provider and explicit touch state machine. That cost is accepted because basic accessibility is a requirement and can be implemented with platform `AccessibilityNodeProvider`/virtual descendants without AndroidX.

A native-view fallback should be reconsidered only if accessibility testing shows the provider is materially less usable than native controls. It is not the default implementation.

### 7.2 Draw pipeline

`onDraw` does the following, with reusable objects:

1. Draw the keyboard background color.
2. Iterate the current layout's flat key arrays.
3. Draw each visual key rectangle with a simple `Paint` round-rect shape (`6dp` normal & space keys; `25dp` functional & action keys). Enter/action keys use the dynamic accent fill and content color; active Shift keeps functional-key background while tinting its icon in the accent color.
4. Draw the label with `Canvas.drawText` (horizontally centering spaced combining marks on ink bounds) or a cached pure-white 24dp `VectorDrawable` tinted via cached `BlendModeColorFilter` (`SRC_IN`) for functional keys (alphabet Shift off/active/locked, Delete, Language globe, and Enter variants `return`, `search`, `done`, `go`, `send`, `next`, `previous`; Symbols-page Shift retains text). Android performs shaping and bidi handling for text labels.
5. Draw secondary hint text only when the layout definition supplies one.
6. Draw pressed state for active keys.
7. Draw the redesigned rounded secondary panel (`14dp` surface container with `1dp` outline border and concentric `10dp` accent selection highlight) when active, or the transient key-press preview (`10dp` rounded stem-and-bubble overlay) when a preview-eligible key is active and no secondary panel is open.

No bitmap keyboard cache is used initially. The keyboard is small, hardware-accelerated, and mostly static; a bitmap cache would increase memory and complicate invalidation. It may be measured later, but it is not allowed as a speculative optimization.

The view triggers `View.invalidate()` on pressed-key, preview, or panel changes rather than deprecated dirty-rect `invalidate(Rect)` (deprecated in API 28; HWUI batches display-list redraws). Layout, config, or theme configuration changes refresh geometry, typography, and `KeyboardTheme` dynamic colors outside `onDraw()`.

### 7.3 Touch state machine

Touch state tracks one active foreground pointer at a time on the main thread while supporting two-finger rollover typing:

- `IDLE`
- `PRESSED(key, pointerId)`
- `LONG_PRESS_PANEL(key, pointerId, selectedSecondary)`
- `SPACE_CURSOR_DRAG(pointerId, lastX)`
- `DELETE_SWIPE(pointerId, lastX)`
- `CANCELLED`

Rules:

- `ACTION_DOWN` selects the key from hit geometry and schedules one long-press or repeat callback if applicable.
- Pointer movement within hysteresis keeps the original key; horizontal movement on enabled Space or leftward movement on enabled Delete transitions into `SPACE_CURSOR_DRAG` or `DELETE_SWIPE` (cancelling Delete repeat); movement outside hysteresis on other keys before long press may select a neighbor.
- `ACTION_DOWN` on a preview-eligible primary key shows the transient key-press preview above the anchor key within view/inset bounds (functional keys and spacebar have `FLAG_NO_PREVIEW`). Moving outside hysteresis onto another preview-eligible key transfers the preview; entering `CANCELLED` or opening the secondary panel clears it immediately.
- Long press cancels normal commit, dismisses any transient key-press preview immediately, and draws the rounded secondary panel above the anchor key (using the transparent top headroom strip when opened on row 0). The first secondary item (`index 0`) is positioned directly above the anchor key and pre-selected, with remaining items fanned outward, so immediate release commits item `0`.
- `ACTION_MOVE` in the secondary panel changes only the highlighted secondary index.
- `ACTION_UP` / `ACTION_POINTER_UP` for the active pointer commits once for an eligible primary tap or selected secondary key, commits a Delete-swipe selection deletion (`commit = true`), and returns the active state to `IDLE` immediately so fast overlapping lifts do not block subsequent taps. If a preview-eligible tap completed on the same layout epoch/generation without opening a panel, the preview remains briefly visible (`60ms`) and dismisses via `mainHandler`. If a repeat tick already dispatched a delete or a Delete swipe deleted/started, release never dispatches another tap delete. If a space drag crossed its threshold or the gesture was cancelled, release commits nothing. Always clear timers cleanly.
- `ACTION_CANCEL`, window close, layout/generation change, or language change dispatches no further editor operation (cancelling any active Delete swipe with `commit = false` to restore the cursor), dismisses any active preview/panel immediately, and clears all state. Already dispatched repeat deletions cannot be rolled back.
- Backspace repeat uses one main-thread callback with a generation, layout epoch and pointer check. A short release before the first tick deletes once; the first tick and later ticks each delete once while held. A rejected operation stops the timer. No `Timer`, executor, or thread is created.
- Two-finger rollover typing (`ACTION_POINTER_DOWN`): if a primary key is currently `PRESSED` and the new pointer hits a key, `prepareForRollover` commits the first key cleanly in press order (respecting `alreadyRepeated` on Delete) and begins tracking the new pointer on the updated layout/epoch (transferring the key preview if the new key is preview-eligible or clearing it if `FLAG_NO_PREVIEW`); otherwise, if a long-press secondary panel, spacebar cursor drag, or delete swipe is active, the additional pointer cancels it without committing (`CANCELLED`, restoring any delete-swipe cursor).

### 7.4 Accessibility

The view exposes one virtual accessibility node per enabled primary key and one virtual accessibility node per **secondary output** while its long-press panel is open. Every secondary output is individually focusable and clickable; the panel is not represented as one aggregate node. Each node has:

- bounds in view coordinates;
- localized role/content description (`space`, `delete`, `shift`, `English letter`, Thai character name where available);
- clickable action;
- selected/checked state for shift, language, and active secondary item;
- enabled state;
- `ACTION_CLICK` for each enabled key. A primary key with secondary outputs also exposes `ACTION_LONG_CLICK`, which opens the same secondary panel without a pointer gesture or primary commit. Every secondary node exposes its output label and bounds translated into host and screen coordinates. Implement accessibility focus, clear-focus, hover enter/exit, and virtual-node traversal using the platform provider; close/cancel the panel accessibly and restore focus to its parent key. Virtual IDs remain stable for a layout epoch, and old IDs cannot dispatch actions after layout changes.

The provider constructs `AccessibilityNodeInfo(view, virtualId)` and `AccessibilityEvent(eventType)` directly (avoiding deprecated `obtain()`/`recycle()`), populates `setBoundsInWindow` and `setBoundsInScreen`, guards tri-state `setChecked(int)` behind `Build.VERSION_CODES.BAKLAVA` (API 36+), sends appropriate focus/content/click accessibility events, and invalidates virtual nodes on layout/language changes. Do not emit entered text or private editor contents; key labels are static layout metadata. Accessibility actions use the same generation-checked dispatch path as touch. Touch exploration follows the same virtual-key hit testing but does not trigger a key until the accessibility action is performed.

The keyboard has no haptic feedback, including under accessibility mode.

### 7.5 Insets and window geometry

`KeyboardView` reserves a transparent popup headroom strip above row 0 when screen height permits, keeping the headroom outside the opaque keyboard background except when a secondary panel or key-press preview opens into it. `onComputeInsets` places `contentTopInsets` and `visibleTopInsets` at the interactive keyboard top (below the transparent headroom) so opening a secondary panel or key-press preview above row 0 never shifts or resizes host content, and sets `touchableRegion` to the interactive keyboard unioned with any currently open interactive secondary panel (excluding non-interactive transient key-press previews). Exclude non-interactive padding and system navigation areas from the touchable region. Recompute after measure/layout or inset changes. The keyboard view requests/applies window insets and uses the actual available size; it does not add navigation-bar/device-model offsets.

---

## 8. Configuration model

### 8.1 Persisted values

Use one device-protected `SharedPreferences` file (`keybare_config`) storing these nine validated settings (plus the separate `active_language` enum key `EN_US` / `TH_TH`, falling back to the primary configuration locale when unset):

| Setting | Stored form | Range/default | Applied to |
| --- | --- | --- | --- |
| Keyboard height | integer percentage | `20..50`, default `34` | Fraction of the precomputed usable display height, before the IME view is sized. |
| Keyboard font scale | integer percentage | `50..100`, default `100` | Independent width/height-aware label sizing. |
| Side padding | integer percentage | `0..8`, default `1` | Fraction of reference screen width; hit expansion remains separate. |
| Portrait bottom padding | integer percentage | `0..8`, default `0` | Fraction of reference screen height in portrait. |
| Landscape bottom padding | integer percentage | `0..12`, default `0` | Fraction of reference screen height in landscape. |
| Show separate number row | boolean | `false` | Adds a dedicated `1..0` row on English and Thai alphabet layouts and hides redundant digit hints on letter keys. |
| QWERTY special characters | boolean | `true` | Adds Simple Keyboard's long-press special characters on English QWERTY letter rows. |
| Space swipe cursor move | boolean | `true` | Enables horizontal cursor movement by swiping on the Space key. |
| Delete swipe | boolean | `true` | Enables leftward swipe-to-select and release-to-delete on the Delete key. |

All invalid or missing values resolve to defaults without logging the user's environment. Proportional values avoid density-specific tuning and keep spacing consistent across displays.

### 8.2 Configuration application

The service loads a `Config` snapshot at `onStartInputView`, orientation changes, and when returning from settings. A changed snapshot increments the layout epoch and rebuilds geometry; it does not recreate the service or editor connection.

The settings activity writes preferences using `apply()` to the device-protected store. The next visible keyboard lifecycle reads the values. No broadcast receiver is needed.

### 8.3 Theme and typography

- Color palette always follows the system DayNight theme (`Configuration.UI_MODE_NIGHT_MASK` in the keyboard, `Theme_DeviceDefault_DayNight` in Settings) via `KeyboardTheme`'s lightweight mapping to native `android.R.color.system_*` dynamic color resources (`system_surface*`, `system_primary*`, `system_secondary_container*`, `system_on_*`, `system_outline_variant*`, `system_accent*`), resolved outside `onDraw()` on creation, bind, and configuration changes with zero hardcoded palettes or external dependencies.
- Key corner radii use `6dp` for normal keys and `25dp` for functional/action keys (LeanType Rounded style reference), with dynamic accent fill (`system_primary_*`) on Enter/action keys and accent tint on active Shift icons over functional-key fill.
- The same typeface and baseline policy are used in all layouts, but text size is constrained by both key width and row height.
- `fontScalePercent` is independent of keyboard height and is applied before the bounded width/height fit in §4.5.
- Supported layouts must pass final glyph and font-metric bounds checks. A compact functional label, tinted vector icon, or omission of an optional hint is allowed; clipping primary text is not a passing result.
- Standalone Thai combining marks use a display-only leading space (`" " + mark`) horizontally centered on glyph ink bounds rather than a dotted circle (`◌`). No leading space is ever committed to the editor.

### 8.4 Settings UI

The settings screen contains only:

1. Height slider with a value label.
2. Font-scale slider with a value label.
3. Side-padding slider with a value label.
4. Portrait bottom-padding slider.
5. Landscape bottom-padding slider.
6. Separate number-row switch.
7. QWERTY special-characters switch.
8. Space-swipe cursor-move switch.
9. Delete-swipe switch.
10. A short privacy/feature scope text: no network, no learning, no history, no suggestions.

The screen is a normal accessible native view hierarchy. It uses no fragments, AndroidX, custom preference classes, or third-party widgets.

---

## 9. Manifest, permissions, and privacy

### 9.1 Manifest surface

The final manifest will contain:

- application label/icon; disable backup of IME configuration and data (`android:allowBackup="false"`) and define no text storage;
- one `InputMethodService` with `android.permission.BIND_INPUT_METHOD`, `android:exported="true"`, and the IME intent filter;
- one `android.view.im` metadata resource;
- one exported settings activity with a launcher entry point;
- `android:directBootAware="true"` with configuration stored in a device-protected `SharedPreferences` file; the service stores no credential-protected user data and is tested before unlock;
- no receivers, providers, spell-check services, content services, or background services.

`BIND_INPUT_METHOD` is a framework signature permission on the service, not a user-granted runtime permission.

### 9.2 Permissions

The application requests no `uses-permission`, including no `INTERNET`, `VIBRATE`, contacts, storage, accounts, notification, or network-state permission.

### 9.3 Privacy invariants

- No input text is persisted.
- No input text is logged.
- No text is sent to another process except the required `InputConnection` operation selected by the user.
- No network-capable code or dependency is included.
- Password fields do not request surrounding text for deletion or cursor dragging. They delegate delete to the editor and retain no text. Non-sensitive operation-local snapshots are discarded immediately.
- Release diagnostics contain only build/version/state data.

---

## 10. Dependency and toolchain inventory

**Latest-stable-first, verified on 2026-12-07 against release documentation.** Do not confuse minimum versions with current releases. The owner requires up-to-date dependencies, but the documentation does not certify every combination of newly released tools. Pin the following initial build candidate, then validate it in milestone 2 before implementing features:

| Tool | Initial candidate | Evidence / constraint |
| --- | --- | --- |
| Minimum Android platform | API 34 | Android 14 runtime floor; no older-version compatibility code. |
| Compile / target SDK | API 37 | Android 17; install the final stable platform package, not a preview codename. Confirm SDK Manager's package revision and record it before building. |
| Android Build Tools | `36.0.0` | AGP 9.5 documented default; let AGP choose unless a newer stable revision is verified with the selected AGP. |
| Android Gradle Plugin | `9.5.3` | Latest stable release on Android Developers; 9.6 is preview. |
| Kotlin / effective KGP / stdlib | `2.5.0` | Latest stable, released 2026-12-02. AGP built-in Kotlin enabled, explicitly align KGP and stdlib. |
| Gradle wrapper | `9.9.3` | Latest stable, security fixes in 9.9.x; verify compatibility in build. |
| Gradle JVM | OpenJDK 27 candidate | Gradle 9.8+ documents support for Java 27. Confirm an available GA distribution and exact patch/build on the host; no EA build. If unavailable, use the newest verified GA JDK supported by Gradle, record the exact version and reason. |
| App bytecode | Java/Kotlin 17 | Separate from build JVM version. Set matching compile options/JVM target; runtime APIs restricted to API 34+ or explicitly guarded. |
| Runtime libraries | Android SDK + Kotlin stdlib only | No third-party runtime dependencies. |
| Test libraries | Minimal test-only runner / JUnit if needed | Pin current stable versions if introduced; no dependencies in release runtime. |

The Kotlin 2.5.0 published fully supported range ends at AGP 9.4.1 and Gradle 9.8.1. Thus the latest-stable candidate above is **outside that fully tested range**. JetBrains permits trying newer versions, but does not guarantee compatibility. Do not describe this combination as already tested. AGP 9.5 defaults to KGP 2.2.10, not the latest Kotlin. Use its documented version-selection mechanism: declare `org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0` on the root buildscript classpath (with the appropriate repositories), retain built-in Kotlin, and do not apply `org.jetbrains.kotlin.android`. Verify effective KGP and runtime stdlib versions rather than assuming dependency resolution did what was intended.

**Build gate:** confirm the stable API 37 package is available, the chosen GA JDK and wrapper checksum are pinned, and the candidate resolves and completes clean debug/release builds, lint, unit tests and an API-34 install/start smoke test with R8 enabled. Record versions, checksums and warnings. If the latest combination fails, isolate the incompatible tool, consult official support and security notes, and record the newest working stable combination with an explicit reason. Do not silently fall back to old KGP or an unsupported/insecure Gradle release simply to pass a build; if no safe combination is available, report the blocker. AGP 9.4.1 / KGP 2.5.0 / Gradle 9.8.1 is the published compatibility reference, not an automatically authorized downgrade (review Gradle security fixes first).

Build constraints:

- One `app` module; Kotlin-only production source, no separate Kotlin Android plugin.
- No AndroidX, Compose, AppCompat, Material Components, NDK, JNI, Kotlin coroutines, serialization, networking, or runtime support library.
- `optimization { enable = true }` (AGP 9.5 unified R8 full mode `9.5.29` + optimized resource shrinking, without `packageScope`) and packaging exclusions for unused `kotlin/*.kotlin_builtins`, `kotlin/**/*.kotlin_builtins`, and `META-INF/*.kotlin_module`.

**Verified host toolchain record:**

- **Gradle wrapper:** `9.9.3` (`distributionSha256Sum=4f2135b741f272acc88c168a52202a0a63fceee0cd61ee753da79694cd2b1e4b`).
- **AGP / R8:** `9.5.3` / R8 `9.5.29` (`min_api: 34`).
- **Effective KGP & runtime stdlib:** `org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0` and `org.jetbrains.kotlin:kotlin-stdlib:2.5.0` (only runtime dependency; `annotations:13.0` transitive).
- **Gradle JVM:** JetBrains Runtime OpenJDK `25.0.4.1+-16960414-b635.79` GA (host fallback from OpenJDK 27 candidate, which was not installed on this host).
- **Android SDK / Build Tools:** `android-37.0` (`Platform.Version=17`, `Pkg.Revision=2`) and Build Tools `37.0.0`.
- **Host gap:** No API 34 system image or physical device is installed on this host; runtime checks executed on `Medium_Phone_API_37.0` (API 37).
- Restrict app-owned UI translations to English/Thai; no unnecessary resources or dynamic resource-name lookup.
- No test source set dependency is reachable from the release runtime classpath.
- Gradle wrapper distribution URL: `https://services.gradle.org/distributions/gradle-9.9.3-bin.zip`; `distributionSha256Sum=4f2135b741f272acc88c168a52202a0a63fceee0cd61ee753da79694cd2b1e4b`. Validate wrapper JAR too; never disable checksum verification.

Official sources consulted:

- [AGP current stable and preview versions](https://developer.android.com/reference/tools/gradle-api)
- [AGP 9.5 compatibility](https://developer.android.com/build/releases/agp-9-5-0-release-notes)
- [Kotlin releases](https://kotlinlang.org/docs/releases.html) and [Kotlin compatibility table](https://kotlinlang.org/docs/gradle-configure-project.html)
- [Built-in Kotlin and choosing a KGP version](https://developer.android.com/build/migrate-to-built-in-kotlin)
- [Gradle releases](https://gradle.org/releases/), [compatibility](https://docs.gradle.org/current/userguide/compatibility.html), [checksums](https://gradle.org/release-checksums/), [9.9.3 security/release notes](https://docs.gradle.org/9.9.3/release-notes.html)
- [OpenJDK builds](https://jdk.java.net/) (exact GA build must be checked on the implementation host)
- [Android 17 SDK setup](https://developer.android.com/about/versions/17/setup-sdk)
- [Create an input method](https://developer.android.com/develop/ui/views/touch-and-input/creating-input-method), [`InputMethodService`](https://developer.android.com/reference/android/inputmethodservice/InputMethodService), [`InputConnection`](https://developer.android.com/reference/android/view/inputmethod/InputConnection), [`SurroundingText`](https://developer.android.com/reference/android/view/inputmethod/SurroundingText), [`EditorInfo`](https://developer.android.com/reference/android/view/inputmethod/EditorInfo)
- [`AccessibilityNodeInfo`](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo), [`android.icu.text.BreakIterator`](https://developer.android.com/reference/android/icu/text/BreakIterator), [Unicode UAX #29](https://unicode.org/reports/tr29/)

---

## 11. Correctness invariants

### 11.1 Lifecycle invariants

1. At most one editor generation is active.
2. A delayed touch callback can mutate the editor only when its generation, layout epoch and pointer ID match the active state. Accessibility actions must match the active layout epoch and editor generation.
3. V1 sends no batch-edit wrapper; every editor operation is a direct, independently classified framework call.
4. No operation is sent after `onFinishInput` invalidates the generation.
5. The keyboard view can be measured/drawn before a connection exists.

### 11.2 Layout/geometry invariants

1. Every enabled key has exactly one output/action and one accessibility description.
2. Visual rectangles never overlap.
3. Hit rectangles are separate from visual rectangles and remain bounded.
4. Geometry is a pure function of layout definition, config, orientation, and measured size.
5. No layout contains an output not listed in its test vector.
6. Final primary text ink and metrics fit their reserved symmetrically centered rectangles; optional top-right corner hints remain strictly inside key bounds. A clip guard is not evidence of a passing render.

### 11.3 Touch invariants

1. A primary press commits at most once (on release or rollover to a second pressed key); backspace is the explicit exception and may delete once per repeat tick while held, or once on release after a Delete swipe selection.
2. `ACTION_CANCEL`, window close, layout change, or a second-pointer down during an open popup, spacebar drag, or delete swipe dispatches no further edit from the cancelled gesture (delete swipe restores the cursor cleanly without deleting). Previously dispatched repeat ticks are not reversible.
3. Backspace repeat stops on up/cancel/rollover/window close/layout change/leftward delete-swipe entry, and also stops after the first rejected mutation. Release or rollover does not delete again after repeat started.
4. A long-press panel cannot commit both a primary and secondary output, and every secondary output has its own accessibility action.
5. Space cursor movement suppresses the space commit after crossing the movement threshold.
6. A stale pointer cannot operate a new layout.

### 11.4 Text invariants

1. All editor offsets are UTF-16 offsets and may be unknown (`-1`); unknown offsets are never converted into document position zero.
2. Direct tap/repeat backspace uses fresh selection classification and code-point deletion for a collapsed cursor; Thai combining marks may be removed one code point at a time. Delete swipe highlights backward/forward by ICU grapheme cluster from a local snapshot and deletes only on release. Unknown/sensitive editors receive one editor-owned `KEYCODE_DEL` pair, with editor-defined semantics, and zero surrounding-text reads. No destructive retry after rejection.
3. Space cursor movement and delete-swipe grapheme stepping use ICU grapheme boundaries only when a transient surrounding-text read is available; sensitive/legacy/unavailable editors fall back to `KEYCODE_DPAD_LEFT`/`KEYCODE_DPAD_RIGHT` (Space swipe) or `KEYCODE_DEL` (leftward Delete swipe) with zero text reads.
4. No operation uses an action from a previous editor generation or treats cached selection as current. Public API reads and mutations are not atomic; external editor changes between them cannot be ruled out.
5. Text is never logged or persisted.
6. Mutation `false`, text-read `null`, and lifecycle/transport invalidation are handled as distinct outcomes; none causes the IME to call `closeConnection()`.
7. Numeric fields receive only the outputs allowed by their numeric layout.
8. Password fields receive no suggestion/candidate UI and retain no surrounding-text cache after the current operation/session.

---

## 12. Regression testing strategy

Tests are kept outside the release artifact in `src/test` and `src/androidTest`.

### 12.1 Pure unit tests

Keep the unit suite small and deterministic:

- English and Thai primary/shift vectors, including the chosen conventional mobile Kedmanee positions, `ฃ`/`ฅ`, documented TIS differences, and separate mobile secondary vectors.
- Numeric variants for decimal/signed/phone/date-time flags.
- Geometry at portrait/landscape sizes, odd pixel widths, height/font/padding endpoints, and narrow labels; instrumented glyph/metric bounds for Thai marks and hints using the actual platform font.
- Visual/hit rectangle non-overlap and deterministic rounding.
- `KeyboardState` transitions, one-shot shift consumption, two-finger rollover + popup/space-drag cancellation, and backspace repeat stopping on rejection.
- Enter/action classification for the supported field matrix.
- A fake `InputConnection` covering accepted mutation, rejected mutation, `null` surrounding reads, unknown offsets, selection replacement, direct-operation classification, and generation invalidation. Assert that the IME never calls `closeConnection()`.
- Code-point deletion for ASCII, Thai combining/spacing marks, and supplementary characters; selected-range deletion; consecutive backspaces before delayed callbacks; nonempty selection after a stale collapsed callback; unavailable/sensitive snapshots use only one delete pair; rejected mutation never retries. Do not assert code-point semantics for the editor-owned fallback.
- Space-movement tests for consecutive steps with delayed callbacks, selection-end adjustment when noncollapsed, document-edge clamping with direction reversal, fresh snapshot mismatch, unknown/truncated offsets, and DPAD key fallback on sensitive/legacy/unavailable editors; Delete-swipe tests for ICU grapheme selection, rightward shrink, release commit, cancel restoration, and `KEYCODE_DEL` fallback on sensitive/legacy/unavailable editors. A threshold-crossing Space gesture never inserts a space, even when movement fails.

### 12.2 Focused instrumented tests

Use one small test activity with representative fields rather than a test framework or fixture hierarchy:

- single-line, multiline, password, decimal/signed-number, phone, and date/time fields;
- one custom editor that returns `null` surrounding text and `false` mutation results;
- supplementary text and Thai combining sequences.

Install/select the IME and assert text/selection for typing, backspace, Enter/action, and stationary/dragged space. Add only the lifecycle races that protect correctness: rotation, focus switch, second pointer, long-press cancellation, repeat cancellation, and configuration change.

### 12.3 Accessibility and Direct Boot checks

- Enumerate virtual nodes and assert every primary and secondary output has its own bounds, label, and click action. Verify ACTION_LONG_CLICK opens the panel, focus and cancellation work, and stale node IDs cannot dispatch.
- Verify touch exploration does not commit on hover and that a secondary node commits exactly once.
- Start the service before unlock in an emulator/device test, read/write only device-protected configuration, and confirm no user text or credential-protected dependency is required.

### 12.4 Privacy/build checks

- Inspect the manifest for absence of `INTERNET` and `VIBRATE`.
- Scan release resources/classes for excluded services and dictionary assets.
- Run an input session, finish it, and assert no text exists in the session or config store.
- Capture logcat during password and Thai tests and assert no entered text appears.

---

## 13. Reproducible benchmarking and optimization plan

No optimization is accepted based only on intuition.

### 13.1 Fixed benchmark environment

Record:

- device/emulator model, API level 34 and latest stable API 37;
- resolution, density, orientation, font scale, theme;
- build commit, Gradle/AGP/Kotlin/JDK versions;
- debug/release variant and R8/resource-shrink state;
- whether the keyboard process was cold, warm, or reclaimed.

### 13.2 Metrics

1. **APK size:** download APK bytes, installed APK bytes, uncompressed dex/resources, and per-file resource contribution.
2. **Startup:** elapsed time from `onStartInputView` to first rendered keyboard frame, median and p95 over at least 30 cold and 30 warm runs.
3. **Input latency:** time from touch-up/key dispatch to the fake editor receiving `commitText`/delete/action, p50, p95 and p99 over 1,000 events; include ACTION_DOWN for repeat onset, rather than timing repeated deletes from an unrelated touch-up. Report snapshot IPC cost separately.
4. **Frame cost:** frame time and missed frames during 100 key presses, long press, repeat, layout switch, and settings change.
5. **Memory:** PSS after service creation, after first view, after 1,000 events, and after finish; report median/p95 and reclaimed-process behavior.
6. **Allocation/GC:** allocation count and GC pauses during a 1,000-key run using profiling/debug counters in a test-only build.
7. **IPC count:** trace only editor calls for cold start, typing, backspace repeat, space cursor movement, and action key; compare against the expected minimal sequence.

### 13.3 Optimization gates

- First establish the simplest correct baseline: one Canvas view, flat definitions, no persistent surrounding-text cache, no bitmap cache, no worker thread, and no object pool.
- Change one implementation detail at a time only after a trace identifies a concrete cost.
- Repeat the same benchmark on the same device/build and compare confidence intervals or stable median/p95 results.
- Keep a change only if the improvement is repeatable and material, or if it reduces memory without hurting correctness/accessibility.
- Never remove Unicode checks, accessibility behavior, lifecycle guards, or error handling for a small benchmark gain.
- A cache, bitmap, pool, alternate editor operation, or background task is not a candidate merely because it might be faster; it requires a captured bottleneck and an explicit before/after result.

There are no pre-approved micro-optimizations. The benchmark report must record the baseline first and may conclude that no optimization is justified.

### 13.4 Measured V1 baseline (`Medium_Phone_API_37.0`, API 37, 1080×2400, 420 dpi)

No speculative optimization was added; current build and footprint measurements (`Medium_Phone_API_37.0`, API 37, 1080×2400, 420 dpi, Gradle `9.9.3`, AGP `9.5.3`, KGP `2.5.0`):

- **Release APK size:** `109,220` bytes unsigned; `classes.dex` = `93,988` bytes; `resources.arsc` = `4,412` bytes; `AndroidManifest.xml` = `3,036` bytes; `18` compiled binary XML resources = `17,936` bytes uncompressed; zero permissions (`aapt2 dump permissions`); zero test classes or `closeConnection` calls in release DEX.
- **Process PSS & latency (recorded on initial pre-icon/swipe V1 release APK, `JBR 25.0.4.1`):** `19,691` KB total PSS (`Native Heap` `9,744` KB, `Dalvik Heap` `1,586` KB); touch-up to `commitText` (`1,000` events) `p50 = 7 µs`, `p95 = 17 µs`, `p99 = 39 µs`; real `EditText` backspace (`200` calls) `p50 = 126 µs`, `p95 = 306 µs`; Canvas `KeyboardView.draw` (`100` draws) `p50 = 661 µs`, `p95 = 1,252 µs`.
- **IPC counts:** cold start `0` reads, commit `1` IPC, direct backspace `2` IPCs, password backspace `1` key-event pair (`0` reads), space cursor step `2` IPCs (`1` key-event pair / `0` reads on password/legacy editors), delete swipe step `2` IPCs (`1` key-event pair / `0` reads on password/legacy editors).
- **Code footprint:** `5,540` production Kotlin lines across `15` files (`app/src/main/java/io/github/nathawatc/keybare/*.kt`).

---

## 14. Incremental implementation milestones

The architecture is settled for V1. Begin the build skeleton now; do not require another general design approval. Verification gates are technical acceptance checks, not permission to add features or redesign components.

1. **Design baseline**
   - Use the accepted V1 scope, manifest policy, conventional mobile Kedmanee mapping and Canvas accessibility approach. Record this revision as the design baseline.

2. **Build skeleton**
   - Create one Kotlin app module, pinned candidate toolchain, manifest, empty service, settings activity, release shrinking, and no third-party runtime dependencies. Complete the §10 clean-build and API-34 smoke-test gate before implementing features.
   - Validate APK has no network/haptic permissions.

3. **Data and pure logic**
   - Add immutable English/Thai/numeric definitions, field classifier, state transitions, geometry calculator, and unit tests.
   - Verify the conventional mobile vector and documented differences against §4.4 before UI wiring.

4. **Rendering and touch**
   - Add Canvas view, geometry, pressed state, long press, backspace repeat, space cursor drag, and cancellation tests.

5. **Editor session**
   - Add lifecycle generation model, accepted/rejected/unavailable/invalidated outcomes, fresh selection classification, editor-owned fallback, operation-local cursor reads, focused fake editor tests, and no-text diagnostics.

6. **IME integration**
   - Wire real lifecycle callbacks, subtypes, insets, configuration/orientation, and settings launch.

7. **Accessibility**
   - Add virtual key nodes and instrumentation tests before considering the keyboard feature-complete.

8. **Settings/theme**
   - Add the nine validated settings, device-protected persistence, system-only DayNight theme, and configuration reload.

9. **Release hardening**
   - R8/resource shrinking, manifest/resource audit, device-protected Direct Boot test, APK size and PSS measurement, and clean-device installation tests.

10. **Performance review**
    - Run the fixed benchmark plan, document measurements, remove any unmeasured optimization, and approve release criteria.

---

## 15. Resolved review findings

- Selection-dependent backspace now uses an operation-local editor snapshot rather than callback-only offsets. Unknown/sensitive selection delegates one logical delete; a rejected mutation is not retried. Direct Thai deletion remains code-point based. The public API does not provide atomic selection-check-and-mutate semantics.
- Space dragging compares each fresh snapshot with the prior accepted target, tolerating delayed callbacks without retaining editor text. Unknown offsets, external changes, insufficient boundary context and rejection stop movement.
- Typography now centers primary glyphs symmetrically regardless of hints, places optional hints neatly in the top-right corner (`hintLabel == secondaryLabel(0)` when `secondaryCount > 0`), centers spaced Thai combining marks (`" " + mark`) on ink bounds without a dotted circle, fits with advance/ink/font-metric bounds, renders functional keys with tinted `VectorDrawable` icons, adopts LeanType Rounded key/panel styling (`6dp` normal / `25dp` functional & action radii, native `android.R.color.system_*` dynamic colors, accent Enter background, accent active-Shift icon, `14dp`/`10dp` rounded secondary panel with accent selection pill), adds single-Canvas transient key-press previews (`10dp` rounded bubble), and anchors popup item `0` directly above the key inside transparent headroom above row 0. Font scale remains 50–100%.
- Each primary with secondary outputs exposes `ACTION_LONG_CLICK`; virtual descendants remain individually accessible and use the same generation/epoch guard.
- The Thai layout is explicitly conventional mobile Kedmanee, not a falsely labeled TIS-2538 physical chart; English QWERTY derives from conventional QWERTY plus Simple Keyboard long-press special characters. The NECTEC standard reproduction and CLDR/mobile/Simple Keyboard sources are recorded with the concrete differences.
- The latest stable toolchain candidate is explicit. Its unsupported-by-the-fully-tested-matrix combination is disclosed and must pass the build gate, rather than reverting to AGP defaults without justification.
- No persistent surrounding-text cache, batch-edit framework, worker thread, new runtime dependency, or unmeasured optimization was added. The nine validated settings, system-only theme, Direct Boot, rollover typing, and feature exclusions remain clean.

## 16. Implementation acceptance and remaining verification

Proceed with the incremental milestones. The design decisions are made: one Canvas with platform accessibility (using pure-white tinted `VectorDrawable` icons for functional keys, LeanType Rounded `6dp`/`25dp` corner radii, native `android.R.color.system_*` dynamic palettes, rounded secondary panels, and transient key-press previews), conventional EN/TH mobile layouts (with optional separate number row and QWERTY special characters), two-finger rollover typing, space/delete swipes, code-point direct deletion with an editor-owned unknown-selection fallback, nine validated settings, system-only DayNight theme, and Direct Boot. No further architecture approval round is required unless implementation evidence shows a genuine blocker.

Completed verification on this host:

- Toolchain gate (§10) passed: Gradle `9.9.3`, AGP `9.5.3`, KGP/stdlib `2.5.0`, JBR OpenJDK `25.0.4.1` GA, SDK `android-37.0` rev 2, R8 `9.5.29`, zero permissions, and clean release DEX audit.
- 59 pure JVM unit tests across 11 test suites (`KeyboardThemeTest` added) and 12 instrumented tests across 4 suites on `Medium_Phone_API_37.0` (including Light/Dark dynamic color & corner-radius/accent-Shift/accent-Enter/panel pixel checks, visual PNG verification across Light & Dark renders, transient key-press preview & rollover/cancel lifecycle checks, real font/metric bounds across all 24 layouts with spaced Thai combining marks and hold hints, popup headroom & anchor-aligned first secondary selection, two-finger rollover typing, 5/6-row number row, QWERTY special characters, Space/Delete swipes on `EditText` and DPAD/delete fallback on password `EditText`, language-toggle touch events, accessibility virtual nodes, failing editor behavior, Direct Boot 9-setting storage, zero leaked user text in logcat, and `KeybareBench` latency/IPC checks) passed with 0 failures and 0 skipped tests.

Remaining open verification tasks (host environment gaps):

- Install and run the smoke, Direct Boot pre-unlock, and compatibility suite on an actual API 34 emulator or physical device (not present on this host).
- Perform physical-device manual Thai typing verification and full 30-run cold/warm IME startup, allocation/GC profiling, and Simple Keyboard side-by-side comparison on target hardware before public release. Do not claim full TIS-2538 physical-standard conformance; the official hard copy was not available for full transcription verification.

No speculative optimization, scope expansion or additional architectural component is authorized. If a gate fails, address the demonstrated issue with the smallest correct change and record the evidence.
