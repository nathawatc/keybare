# Keybare

Minimal, privacy-first Android keyboard for **English (QWERTY)** and **Thai (Kedmanee)** with
Material You dynamic colors and zero permissions.

## Features

- **English & Thai input**: One-tap in-app language toggle via the globe key, symbol layers, and
  context-aware numeric keypads (number, decimal, signed, phone, and date/time).
- **Material You rounded design**: Automatically adapts to your device wallpaper and system
  light/dark theme with pill-shaped functional/action keys, accent Enter and Shift states, and
  transient key-press preview popups.
- **Helpful gestures**:
    - **Space swipe**: Slide horizontally across the spacebar to move the cursor (or adjust an
      active selection).
    - **Delete swipe**: Swipe left from the Delete key to highlight text backward and release to
      delete; swipe right to shrink the highlight before releasing.
    - **Hold for alternates**: Long-press keys with top-right hints to pick digits, Thai signs, Thai
      numerals, or QWERTY special characters.
    - **Two-finger rollover typing**: Type rapidly with overlapping key presses.
- **Accessibility & Direct Boot**: Full TalkBack virtual-key exploration (including individual
  long-press popup items) and lock-screen Direct Boot settings support.
- **Privacy by design**: Completely offline with zero permissions (`INTERNET` and `VIBRATE` are not
  requested), no suggestions or autocorrect, no typing history, no telemetry, and
  `allowBackup="false"`.

## Layout Notes

Keybare's English QWERTY and Thai Kedmanee alphabet layouts follow conventional mobile mappings,
while symbol and numeric layers intentionally depart from AOSP LatinIME in a few places:

- **Context-strict numeric keypads**: Keys are limited to characters permitted by each field's
  Android `InputType` flags (number, decimal, signed, phone, date/time).
- **Phone symbols**: Duplicate outputs are removed while retaining full dial-string symbol coverage
  and keeping `0` in the same bottom-row position as the digits view.
- **Symbol pages & currencies**: Punctuation is balanced across rows to keep action-key positions
  consistent, shifted symbols are grouped by category (ASCII operators/brackets, currencies, math
  and typographic symbols), and `$` (base) / `฿` (shifted) stay fixed regardless of active language.
- **Force-ASCII fields**: `IME_FLAG_FORCE_ASCII` fields switch to English and an ASCII-only shifted
  symbol layer, keeping all printable ASCII reachable without emitting non-ASCII characters.

## Settings

Open **Keybare Settings** from Android's **Settings -> System -> Keyboard -> On-screen keyboard** to
adjust:

- **Keyboard height** (`20%–50%`, default `34%`)
- **Keyboard font scale** (`50%–100%`, default `100%`)
- **Side padding** (`0%–8%`, default `1%`)
- **Portrait bottom padding** (`0%–8%`, default `0%`)
- **Landscape bottom padding** (`0%–12%`, default `0%`)
- **Show separate number row** (off by default)
- **Show special characters** (on by default)
- **Space swipe cursor move** (on by default)
- **Delete swipe** (on by default)

## Requirements

- Android 14 (API 34) or newer.

## Build & Install

```bash
# Build debug & release APKs
./gradlew assembleDebug assembleRelease

# Install debug APK to a connected device/emulator
./gradlew installDebug
```

After installing, enable **Keybare** in **Settings -> System -> Keyboard -> On-screen keyboard** and
select it from the system keyboard switcher.
