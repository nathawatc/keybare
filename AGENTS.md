# Keybare Agent Guide

Minimal Android 14+ (`minSdk 34`, `compileSdk`/`targetSdk 37`) IME supporting English QWERTY, Thai
Kedmanee, symbols, and numeric layouts only. Keep the release runtime strictly on Android SDK +
Kotlin stdlib, with zero permissions, `android:allowBackup="false"`, and
`android:directBootAware="true"`. Limit scope to direct typing, editing, and system-themed
rendering, omitting dictionaries, suggestions, autocorrect, spell check, gesture typing, clipboard
history, emoji UI, haptics, networking, NDK/JNI, and background worker threads.

## Component Ownership (`app/src/main/java/io/github/nathawatc/keybare/`)

- **`KeyboardImeService`**: Coordinates framework IME lifecycle (`VIEW_SHOWN`, insets, configuration
  changes), `EditorSession`, `KeyboardState`, `ConfigStore`, and one `KeyboardView` on the main
  thread.
- **`EditorSession` + `EditorFieldSpec`**: Wraps the current `InputConnection` (`EditorConnection`)
  with a monotonic `generation` counter and sanitized `EditorInfo` classification. Keeps no
  persistent text cache or background thread.
- **`KeyboardState`**: Tracks active language (`EN_US` / `TH_TH`), `KeyboardPage` (`ALPHABET`,
  `SYMBOLS`, `NUMERIC`), shift state (`OFF`, `ONE_SHOT`, `LOCKED`; always initializes to `OFF` on
  session start/restart with no automatic shift), `symbolsShifted`, phone symbols
  toggle, and monotonic `layoutEpoch`. Exposes one locale-agnostic ASCII-capable system subtype
  (`English / Thai`, `res/xml/method.xml`) and switches EN/TH internally so single-locale devices
  always have both layouts.
- **`Layouts` + `LayoutSpec` + `LayoutGeometry` + `LabelFitter`**: Compile-time immutable flat
  primitive/String layout arrays (24 variants), non-circular window-metrics geometry, and
  pre-measured text/hint fitting. Keep backing arrays private inside `LayoutSpec` so callers use
  read-only indexed accessors only.
- **`KeyboardView` + `TouchStateMachine` + `KeyboardTheme` + `KeyboardAccessibilityProvider`**:
  Single Canvas view with `allocation-free` rendering, two-finger rollover state machine, native
  system palette resolution, and `epoch-guarded` / `generation-guarded` platform virtual
  accessibility nodes (`AccessibilityNodeProvider`, `setChecked(int)` guarded for API 36+).
- **`Config` + `ConfigStore` + `SettingsActivity`**: Validates and persists nine layout/gesture
  settings and separate `active_language` in device-protected `SharedPreferences` (`keybare_config`)
  so `SettingsActivity` cannot clobber the active language. `SettingsActivity` uses native framework
  widgets (`Theme_DeviceDefault_DayNight`).

## Editor, Lifecycle & Privacy Invariants

- **Session & generation guards**: Execute editor calls only while lifecycle is `VIEW_SHOWN` with
  matching `generation`. Classify results distinctly as `ACCEPTED`, `REJECTED`,
  `SURROUNDING_UNAVAILABLE`, or `INVALIDATED`; a `null` text read is `SURROUNDING_UNAVAILABLE`, not
  invalidation. On `REJECTED`, stop the active repeat/gesture cleanly without retrying. Leave
  `InputConnection.closeConnection()` strictly to the editor/system.
- **UTF-16 offsets & selection**: Offsets may be `-1` (unknown); preserve `-1` as unknown rather
  than coercing to `0`. Ignore `onUpdateSelection` callbacks and read fresh `operation-local`
  `getSurroundingText()` snapshots before selection-dependent operations.
- **Tap/repeat backspace**: On normal editors, request an `operation-local`
  `getSurroundingText(0, 0, 0)` per tap/repeat tick: replace non-collapsed selection via
  `commitText("", 1)` or delete one code point via `deleteSurroundingTextInCodePoints(1, 0)`
  (removes Thai marks one code point at a time without splitting surrogates). On sensitive
  (`password`), `TYPE_NULL`, or unavailable snapshots, delegate one `KEYCODE_DEL` pair with zero
  surrounding-text reads on sensitive/legacy editors.
- **Space swipe & Delete swipe**: Use one `operation-local` `getSurroundingText(64, 64, 0)` snapshot
  with a reusable ICU `BreakIterator` cleared in `finally`.
    - Space swipe adjusts the active selection end when selection is non-collapsed, clamps smoothly
      at document bounds so reversing direction stays live, aborts if external cursor edits mismatch
      the expected target, and falls back to `KEYCODE_DPAD_LEFT`/`KEYCODE_DPAD_RIGHT` on sensitive,
      `TYPE_NULL`, or initial unavailable reads (never emitting U+0020 after crossing drag
      threshold).
    - Delete swipe cancels backspace repeat, shifts selection start backward/forward by ICU grapheme
      cluster from the initial selection end, deletes the highlighted range on `ACTION_UP`
      (`commit = true`), restores the collapsed cursor without deleting on rollover/cancel
      (`commit = false`), and delegates `KEYCODE_DEL` on sensitive/legacy/unavailable editors (with
      zero surrounding reads on passwords/`TYPE_NULL`).
- **Enter resolution**: `IME_FLAG_NO_ENTER_ACTION` -> `"\n"`; custom `actionLabel` ->
  `performEditorAction(actionId)`; explicit action (`DONE`/`GO`/`SEARCH`/`SEND`/`NEXT`/
  `PREVIOUS`) -> `performEditorAction`; `NONE`/`UNSPECIFIED` -> `"\n"`; `TYPE_NULL` -> Enter
  key-event pair.
- **Paste**: Long-pressing `KEY_LANGUAGE` exposes `KEY_PASTE` in the secondary panel (clipboard
  icon, `"Paste"` accessibility label) and invokes
  `InputConnection.performContextMenuAction(android.R.id.paste)` under the standard session and
  generation guards, with zero direct clipboard access or permissions.
- **Privacy**: Keep entered text, selection text, password flags, and surrounding snapshots out of
  logs, preferences, files, caches, and exception messages. Discard `operation-local` snapshots
  immediately after the call.

## Layouts & Typography Invariants

- **Layout conventions**: Thai is conventional mobile Kedmanee (aligned with AOSP LatinIME, Simple
  Keyboard, and LeanType: `_` U+005F on row 0 with `-` U+002D secondary, and single `ฃ`/`ฅ` on
  row 3). English QWERTY includes Simple Keyboard's long-press special characters when
  `Config.showSpecialChars` is enabled (`EN_*` vs `EN_*_PLAIN`).
- **Intentional layout deviations from AOSP LatinIME**: Preserve these design choices rather than
  "fixing" them to match AOSP:
    - **Numeric layouts (`NUM_*`)**: Expose only characters permitted by the editor's Android
      `InputType` class, flags, and variation (`PLAIN`, `DECIMAL`, `SIGNED`, `DECIMAL_SIGNED`,
      `PHONE`, `DATE`, `TIME`, `DATETIME`) instead of a single permissive numeric pad, restricting
      numeric fields from alphabetic/Thai digits and disallowed punctuation.
    - **Phone symbols (`NUM_PHONE_SYMBOLS`)**: Omit duplicate character outputs while preserving
      full dial-string coverage (`( / ) - N , * . # ; + 0` and space) and keeping `0` in the same
      bottom-row slot as `NUM_PHONE`.
    - **Symbols Base (`SYM_BASE`)**: Redistribute punctuation across rows 1–2 (`/` on row 1, `_` on
      row 2) to balance row density and keep the bottom action row (`ABC`, language, `,`, `Space`,
      `.`, `Enter`) in consistent positions across pages.
    - **Symbols Shift (`SYM_SHIFT`)**: Group related characters by category—ASCII operators and
      paired brackets on row 0, currencies/legal/degree/angle brackets on row 1, and mathematical
      and typographic symbols on row 2—rather than mirroring AOSP's mixed rows.
    - **Currency placement**: Keep `$` on `SYM_BASE` and `฿` on `SYM_SHIFT` (alongside `€`, `£`,
      `¥`) regardless of active language so symbol pages stay positionally invariant across EN/TH.
    - **Force ASCII (`IME_FLAG_FORCE_ASCII`)**: Resolve alphabet to English and shifted symbols to
      `SYM_SHIFT_ASCII`, preserving complete printable ASCII (`0x20`–`0x7E`) reachability while
      preventing any non-ASCII output.
- **Contextual punctuation**: Flag only the bottom-row comma slot in alphabet layouts
  (`FLAG_CONTEXTUAL_PUNCTUATION`, zero layout duplication) and classify `EditorInfo.inputType` via
  `TYPE_MASK_CLASS` (`TYPE_CLASS_TEXT`) + `TYPE_MASK_VARIATION`: URI → `/`, Email / Web Email → `@`,
  all others → `,`. Propagate to fitted labels, committed output, key-press preview, and
  accessibility descriptions while keeping non-alphabet layouts and Thai Shift's row-1 `,` fixed.
- **Thai combining marks**: Keep committed `primaryOutput`/`secondaryOutput` as bare single
  combining code points; render standalone marks with a display-only leading space (`" " + mark`)
  centered horizontally on rendered ink bounds in `LabelFitter` so combining marks stay legible
  without dotted-circle (`◌`) placeholders.
- **Symmetry, hints & geometry**: Center primary key labels symmetrically inside padded visual
  bounds regardless of top-right corner hints. Every key with text secondaries
  (`secondaryCount > 0 && secondaryKind(0) == KEY_TEXT`) must expose
  `hintLabel == secondaryLabel(0)`; action secondaries (`KEY_LANGUAGE` -> `KEY_PASTE`) omit corner
  text hints. Derive reference screen bounds non-circularly from
  `WindowManager.maximumWindowMetrics` minus system bars and display cutouts; expand hit rects only
  into declared inter-key gaps.

## Rendering, Dynamic Colors, Popups & Touch

- **Single Canvas & Rounded styling (`allocation-free` `onDraw()`)**: Reuse `Paint`, `Rect`/`RectF`,
  `MeasuredLabel`, and cached 24dp pure-white `VectorDrawable`s tinted with cached
  `BlendModeColorFilter`s. Normal/space keys use `6dp` corners; functional and action (`KEY_ENTER`)
  keys use `25dp` pill corners in standard full-keyboard layouts (`LayoutFamily.ALPHABET`, covering
  alphabet and symbols pages) and `6dp` corners in compact specialized `InputType` layouts
  (`LayoutFamily.NUMERIC`) to preserve a uniform grid while retaining functional/action fill
  colors. Enter uses dynamic accent fill (`keyActionFill`) + accent content (`keyActionContent`);
  active/locked Alphabet Shift keeps `keyFunctionalFill` with an accent icon
  (`keyShiftActiveContent`), while Symbols-page Shift retains text. Reuse `FittedLabels` across
  `enterAction` and `isShiftLocked` changes whenever the corresponding icon drawable is loaded.
- **Dynamic system colors**: `KeyboardTheme` maps all 20 roles directly to native
  `android.R.color.system_*` tokens (API 31/34+) with zero hardcoded palettes. Refresh `palette` and
  icon filters outside `onDraw()` in init, `bindState`, and `onConfigurationChanged`.
- **Popups & insets**: Both overlays share a transparent row-0 headroom strip without resizing
  `KeyboardView` or shifting `contentTopInsets`/`visibleTopInsets` (`touchableRegion` unions only
  the interactive `panelRect`):
    - **Secondary panel**: `14dp` rounded surface container with `1dp` border and concentric `10dp`
      accent selection highlight; long press pre-selects item `0` directly above the anchor key.
      Preserved on all layouts with secondaries (including numeric layouts).
    - **Key-press preview**: Transient `10dp` rounded stem-and-bubble (width capped at `1:1.5` of
      height) enabled across standard full-keyboard layouts (`LayoutFamily.ALPHABET`, covering
      alphabet and symbols pages) for preview-eligible keys (`!noPreview`, mutually exclusive with
      the secondary panel) and disabled in compact specialized `InputType` layouts
      (`LayoutFamily.NUMERIC`), strictly synchronized with active touch state (showing on press,
      updating on active-key change, and dismissing immediately on release, panel open, cancel, or
      lifecycle reset).
- **Two-finger rollover**: `ACTION_POINTER_DOWN` commits a `PRESSED` key in press order before
  tracking the new pointer and cancels open panels, space drags, or delete swipes without
  committing.

## Build Gotchas & Verification Gates

- **Gradle / Kotlin setup**: Retain AGP built-in Kotlin and align
  `org.jetbrains.kotlin:kotlin-gradle-plugin` on the root `buildscript` classpath
  (`gradle/libs.versions.toml`), leaving `org.jetbrains.kotlin.android` unapplied. Set `JAVA_HOME`
  to Android Studio's `jbr` (or JDK 17+) when `java` is absent from `$PATH`.
- **Required checks after code or resource edits (all must pass with 0 failures and 0 skipped
  tests)**:
    1. `./gradlew testDebugUnitTest assembleDebug assembleRelease lintDebug` -> all JVM unit suites
       pass; `app/build/reports/lint-results-debug.sarif` reports 0 errors/warnings (informational
       `None`-level notes only).

    2. Dump release permissions -> zero `uses-permission`:

       ```bash
       $ANDROID_HOME/build-tools/<version>/aapt2 dump permissions \
         app/build/outputs/apk/release/app-release-unsigned.apk
       ```

    3. `./gradlew connectedDebugAndroidTest` on an API 34+ emulator/device
       (`AccessibilityInstrumentedTest`, `BenchmarkInstrumentedTest`,
       `EditorAndImeInstrumentedTest`, `KeyboardPopupAndPreviewInstrumentedTest`,
       `KeyboardViewInstrumentedTest`, `RenderedBoundsInstrumentedTest`). To inspect Light/Dark
       rendered PNGs, install debug/test APKs and run:

       ```bash
       am instrument -w -e dumpVisuals true \
         io.github.nathawatc.keybare.test/androidx.test.runner.AndroidJUnitRunner
       ```

       Shut down any launched emulator cleanly afterward.

- **Optimization & open environment gaps**: Measure with `BenchmarkInstrumentedTest` before adding
  caches, pools, or worker threads. Remaining manual release checks are API-34 pre-unlock Direct
  Boot verification and physical-device Thai typing checks.
