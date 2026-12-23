# EmojiPulse

An Android app built with **Expo Development Build (React Native)** and a **custom native Kotlin engine** that reads emojis visible in your chat apps and plays smooth, touch-passthrough floating animations over your screen.

## Features

- **Quick Permission Setup with Direct Deep-Links ("Hyperlinks")**
  - **Display over other apps** → jumps straight to `EmojiPulse`'s overlay toggle (`ACTION_MANAGE_OVERLAY_PERMISSION`).
  - **Allow restricted settings** *(Android 13+ sideloaded APKs)* → jumps directly to **App Info** (`ACTION_APPLICATION_DETAILS_SETTINGS`) so you can tap **⋮ → Allow restricted settings**.
  - **EmojiPulse Screen Reader (Accessibility)** → opens Accessibility Settings with the service highlight shortcut (`:settings:fragment_args_key`) where supported.
  - **Unrestricted battery** *(optional)* → jumps straight to battery optimization exemption.
  - Status badges automatically refresh when you return from Settings.
- **Native Kotlin Overlay Engine (`EmojiOverlayManager` + `EmojiAnimationView`)**
  - Transparent, 100% **touch-passthrough** `TYPE_APPLICATION_OVERLAY` view — keep typing and scrolling while animations play.
  - 4 animation styles: **Rain** (❤️/😢/❄️), **Burst** (🎉/🥳/✨), **Bounce** (😂/👏/👍), and **Rise** (🔥/🚀/💯).
  - Auto-detaches from `WindowManager` as soon as particles finish (zero idle CPU/GPU overhead).
- **Smart On-Device Emoji Reader (`EmojiAccessibilityService`)**
  - Reads Unicode emojis (including skin tones, flags, keycaps, and ZWJ sequences) directly as text — no screenshots, no OCR, no network uploads.
  - Deduplication prevents re-triggering old messages while scrolling.
  - Optional "Skip typing box" guard so animations don't fire while you're composing a message.
- **Customizable UI**
  - Quick test buttons to preview live native animations instantly.
  - Custom emoji → animation style rules, intensity (`light` / `normal` / `party`), size, and cooldown.
  - Per-app toggles (WhatsApp, WhatsApp Business, Telegram, Instagram, Messenger, Snapchat, Discord, Signal, Google Messages, Slack, Teams, X) or **Watch All Apps**.

## Project Structure

```text
EmojiPulse/
├── App.tsx                         # Main UI (Setup, Animations, Apps tabs)
├── app.json                        # Expo config + ./plugins/withEmojiPulse
├── eas.json                        # EAS APK build profiles
├── plugins/
│   └── withEmojiPulse.js           # Expo Config Plugin injecting manifest, XML & Kotlin
├── native/android/emojipulse/      # Native Kotlin Android engine
│   ├── EmojiAccessibilityService.kt
│   ├── EmojiAnimationView.kt
│   ├── EmojiExtractor.kt
│   ├── EmojiOverlayManager.kt
│   ├── EmojiPulseConfig.kt
│   ├── EmojiPulseModule.kt
│   └── EmojiPulsePackage.kt
└── src/
    ├── components/
    │   ├── AnimationsTab.tsx
    │   ├── AppsTab.tsx
    │   └── PermissionChecklist.tsx
    ├── native/
    │   └── emojiPulse.ts           # Typed bridge to NativeModules.EmojiPulseModule
    ├── theme.ts
    └── types.ts
```

> **Note:** EmojiPulse uses custom Android `AccessibilityService` and `SYSTEM_ALERT_WINDOW` APIs, so it **must** be built as a native **Expo Development Build / APK** (it will not run inside Expo Go).

## Build the APK with EAS

1. Install dependencies:
   ```bash
   npm install
   ```
2. Log in to Expo / EAS (if not already):
   ```bash
   eas login
   ```
3. Build a sideloadable Android APK:
   ```bash
   eas build --platform android --profile preview
   ```
   *(Or use `--profile development` for a dev client APK with live JS reload.)*

## Local Prebuild Verification

To inspect the generated Android project locally:

```bash
npx expo prebuild --platform android --clean
```

## Privacy

- All screen reading runs **100% locally on your device**.
- No messages, text, or emojis ever leave your phone.
- Only the last 20 emoji event labels (emoji + app name + style + timestamp) are kept locally in `SharedPreferences` for the optional Activity list, and can be cleared anytime.
