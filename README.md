<div align="center">

# Tabut

**End-to-end encrypted messaging for Android — chats, calls, stories, and screen sharing, with your keys on your phone.**

Kotlin + Jetpack Compose · multi-device E2EE · LiveKit calls · blind-auth share links

![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack_Compose-purple?logo=kotlin)
![Android](https://img.shields.io/badge/Android-min_SDK_26-green?logo=android)
![E2EE](https://img.shields.io/badge/E2EE-X3DH_%2B_Double_Ratchet-green)
![Version](https://img.shields.io/badge/version-3.14.4-blue)

</div>

---

## What Tabut does

| Area | Details |
|---|---|
| **Chats** | 1-1 and group chat with replies (swipe), double-tap reactions, edit/delete, forwarding, pins with a tap-to-walk pinned bar, disappearing-message timers, and per-chat **screen protect** (no screenshots, saves, or forwards while it's on — enforced on every phone in the chat). |
| **Composer** | Markdown lists as you type (`1.` numbers, `*` bullets, `[]` checklists), a text repeater, stickers, GIFs, and copied-image paste. |
| **Media** | Voice notes with a draggable waveform, photos/videos that auto-download and open full-screen with Save, plus built-in managers for photos, videos, documents, and contacts. Every photo flow goes through the in-app editor (crop, markup, rotate). |
| **Stories & Buddies** | Story feed with view counts and viewers; Buddies with Request / Active / Buddies filters you can swipe between. |
| **Calls** | 1-1 audio/video over LiveKit with TURN relay — calls keep running in the background and with the screen off, adapt quality to the network, and show a link-health dot (green HD · yellow slow · red very bad). |
| **Screen & camera share** | Share your screen or camera through a link anyone can open in a browser. The password never reaches the server (blind-auth: only its hash does), shares auto-reconnect on weak networks, and there is no time limit. |
| **Black Hole** | A hidden vault behind the eye button (triple-tap + PIN): private chats that stay out of the main list. |
| **Idea** | Your note-to-self space, pinned at the top of Chats. |
| **Devices** | Link Tabut Web by scanning its QR — the browser becomes a full second device with its own keys, and your messages sync to it as sent-by-you. |
| **Updates** | The app checks for a new release every minute while open and downloads it automatically; install when you're ready. |

## Encryption — the honest summary

- Messages, group messages, stories, sync copies, calls, and shares
  are **end-to-end encrypted** (X3DH + Double Ratchet per device).
  Encryption **fails closed**: if a peer's keys can't be fetched,
  the message is not sent — never silently downgraded to plaintext.
  A small lock marks encrypted chats and voice notes.
- The server is blind: it relays sealed envelopes, stores media
  encrypted, and for share links only ever sees a password hash.
- Not E2EE by design: profile/group photos, message metadata
  (who/when), and the copies stored on your own devices.
- Server accounts with **30 days of inactivity are auto-deleted**
  (any real use resets the clock) — the username then becomes free.

## Which APK?

| Download | For |
|---|---|
| **New phone** (`arm64-v8a`, ~19.7 MB) | Most phones from the last several years |
| **Old phone** (`armeabi-v7a`, ~15.1 MB) | Older and low-RAM phones (including new budget/Go phones) |
| **All phones** (`universal`, ~49.9 MB) | Installs everywhere — pick this if unsure |

The [Tabut Web](https://tabut-web.vercel.app) download page picks
the right one for your phone automatically and tags it
**Recommended**.

## Build

Requirements: **JDK 17**, Android SDK 35 (min SDK 26).

```bash
cp local.properties.example local.properties   # set your SDK path
./gradlew :app:assembleRelease
```

Release builds produce ABI splits (`arm64-v8a`, `armeabi-v7a`) plus
a universal APK under `app/build/outputs/apk/release/`, signed with
the debug key, minified with R8 (keep rules cover Tink, BouncyCastle,
LiveKit/WebRTC).

**Publishing:** `apprelease vX.Y.Z` tags the release; the GitHub
workflow builds and attaches the APKs. Versioning: patch rolls over
at 9 (3.14.9 → 3.15.0), and every fix rebuild bumps the version.
In-app updates read these releases, so the tag is the update.

## Design system

One place controls the look:

- `ui/theme/Tokens.kt` — **AppColors** (every colour) and
  **AppDimens** (spacing, radii, sizes). Components read tokens,
  never hardcoded values; sizes scale from a 400dp baseline.
- Outlined icons everywhere (filled only for the selected
  bottom-nav tab), top toasts instead of snackbars, bottom sheets
  that read clearly as modals, and plain words for anything a
  person must understand.

## Project layout

```
app/src/main/kotlin/com/example/app/
├── MainActivity.kt        # entry point
├── TabutRoot.kt           # navigation shell (Chats · Buddies · Story · Settings)
├── ui/
│   ├── theme/             # Tokens.kt (AppColors/AppDimens), Theme.kt
│   ├── components/        # shared cards, rows, sheets, bubbles
│   └── screens/           # chat, profile, settings, share, Black Hole…
├── data/                  # E2EE service, API client, local stores
├── call/                  # LiveKit calls + background call service
├── share/                 # screen/camera share host + relay client
├── notify/                # FCM push + notifications
└── update/                # GitHub-release auto-update
```

## Versions

| Piece | Version |
|---|---|
| Tabut app | **v3.14.4** (versionCode 352) · GitHub release **v3.8.3** |
| Tabut server | 1.5.7 |
| Tabut Web | v1.4.30 |

Package: `com.example.app` · min SDK 26 · target/compile SDK 35.
