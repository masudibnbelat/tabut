# Tabut Kotlin v2.9.4 — design system + call/share fixes

## Before you run

Unzip into a **new folder** (not over the old one), then check:

```
grep -n versionCode app/build.gradle.kts        # must show 182
grep -n "AppColors" app/src/main/kotlin/com/example/app/ui/theme/Tokens.kt
```

Then build:

```
./gradlew :app:assembleDebug
```

## Design system (one place controls everything)

- `ui/theme/Tokens.kt` — **AppColors** (every colour) and **AppDimens**
  (spacing, radii, icon/avatar sizes, button heights, text sizes).
  Change a value there and the whole app follows: `Theme.kt` builds the
  Material schemes from AppColors, and shared components read AppDimens.
  `screenWidthPercent(50)` / `screenHeightPercent(25)` give sizes as a
  percentage of the screen.
- `ui/components/Common.kt` — reusable building blocks used everywhere:
  `AppCard`, `ListRowCard`, `SettingRowCard`, `ActionCircleButton`,
  `PillButton`, `SearchPill`, `FilterPill`, `IconTile`, `AvatarImage`,
  plus `Modifier.clickableScale` / `pressScale` (the press animation
  every button, card and row uses).
- Icons are the modern **Rounded** Material set everywhere.
- Sizes are bigger across the app (34sp home title, 64dp avatars,
  28dp icons, 56dp buttons, 64dp FAB).
- Animation: screen transitions slide+fade, list items animate in,
  bottom-nav label expands, chat send/+ button morphs, voice-record
  dot pulses, call ringing rings pulse, share LIVE dot pulses, PIN
  dots pop, filter pills cross-fade.

## Fixes in this build

- **Top blank strip gone** — the outer Scaffold no longer double-counts
  the status-bar inset.
- **Back button works** — system back now walks back screen by screen
  (chat panels close first, then the chat, then home).
- **Black Hole eye works** — the share menu now waits 450ms, so three
  quick taps on the eye open Black Hole instead of being swallowed by
  the menu.
- **Screen/camera share starts** — the start wait no longer blocks the
  main thread (it deadlocked for 20s and failed), permissions are asked
  one at a time, the eye menu starts sharing immediately, the host now
  sees their own preview, and a viewer's camera publishes too.
- **Calls** — speaker routing is applied on connect, the audio sheet
  sets Earpiece/Speaker explicitly, outgoing calls time out after 30s
  with "No answer", an offline peer fails fast, "Connected" only shows
  once the peer is really in the room, controls appear when connected,
  and an incoming call draws above the app lock so it can be answered.
- **Server 1.3.2** (`tabut-server-1.3.2-full.zip`, cargo check passes):
  Kotlin `livekit-invite/ended/decline/busy` signals are normalised to
  offer/hangup/decline, so calls to offline phones are held, pushed
  and converted to missed calls. **Redeploy the server** for this.

## Calls need a LiveKit server — check Render

Call media runs on LiveKit. The Tabut server only mints tokens; it
returns 503 unless these env vars are set on Render **and** a
`livekit-server` is reachable at that URL:

```
LIVEKIT_API_KEY=<key from your livekit-server>
LIVEKIT_API_SECRET=<secret from your livekit-server>
LIVEKIT_URL=wss://<your livekit host>
```

LiveKit Cloud works too: use the project's `wss://…livekit.cloud` URL
with its API key/secret. Without this, no app build can connect calls.
Note: the Kotlin app has no FCM yet, so incoming calls ring while the
app process is alive; a fully closed app gets the missed-call push
from the server instead.

## Please test on the phone

1. Top of every page: no blank strip. Back button: chat → home,
   profile → chat, drawing → chat.
2. Eye icon: single tap = share menu; three quick taps = Black Hole.
3. Screen share from the eye menu: consent → LIVE with your own
   preview; open the link on PC; host line counts the browser viewer.
4. Camera share: preview shows; second phone joins and turns camera
   on — host sees it as a small preview.
5. Call: audio + video between two phones, speaker/earpiece switch,
   call an offline phone (expect "User is offline" or "No answer").
6. Design: press buttons/cards (scale animation), switch tabs, open
   Settings/Story/Profile.

This build was verified by code reading and static checks (the server
passed `cargo check`). There is no Android SDK on the build VM, so the
first Gradle compile happens on your machine — send the first error
line if it stops.
