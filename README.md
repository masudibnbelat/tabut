# tabut native Kotlin / Jetpack Compose

Native Android port of tabut, package `com.example.app`, version `2.8.0-kotlin` (code 178), min SDK 26, target/compile SDK 35.

## Included

- Native account/session handling and one-time import of the Flutter session and secure-storage E2EE keys.
- Native E2EE implementation retaining Flutter wire compatibility (`e2ee1.`, `e2ee2.`, `e2ee3.`, `e2eeg1.`), prekey APIs, ratchet/group messaging, and encrypted media keys.
- Chats, contacts, requests, note-to-self, voice recording, camera capture, media, replies, reactions, editing/deletion, disappearing messages, view-once metadata, and voice waveform transport.
- Photo / Video / Drawing / Document / Sticker attachment sheet, native drawing canvas with undo/redo/eraser/colors, and four bundled offline sticker packs.
- User Profile with QR sharing, Message/Mute actions, Add/Remove Buddy confirmation, nickname editing, disappearing-message timer, pinned-message list/jump, and Photos/Videos/Documents/Links tabs.
- Documents browser with search, All/PDF/Word/Sheets/Slides filters, file size/date, file opening, and Browse files.
- App lock, user QR display/scanning, group QR invites, and user/group deep links.
- Sectioned Settings with profile photo upload/removal, display-name and username editing, recovery words, linked-device records, account deletion, and logout.
- Story/Buddies tabs with text/photo/video posts, Friends/Specific contacts audiences, story settings, viewer counts, story viewers, deletion, expiry, and offline feed caching.
- Black Hole hidden-chat vault with a separate salted 4-digit PIN, lockout, PIN change, recovery-word reset, and unhide controls.
- Screen Share and Camera Share host/join flows with MediaProjection/Camera2/microphone capture, AES-256-GCM media frames over tabut's relay, optional two-way viewer camera/mic, and foreground capture notification.
- Group create/join/list/info screens, member management, rename, leave, encrypted group text and attachments.
- Supplied transparent `tabut` logo used for in-app branding, launcher icons, splash screen, and notification icon.

After building, the signed debug APK is available at `app/build/outputs/apk/debug/app-debug.apk`.

## Build

Use JDK 17 and Android SDK 35. Copy `local.properties.example` to `local.properties` and set your SDK path, then run:

```bash
bash gradlew :app:assembleDebug
```

The project uses a 2 GB Gradle heap, a 512 MB Metaspace cap, one worker, and in-process Kotlin compilation. On a memory-constrained Linux sandbox, enable swap before the first clean build; the delivered APK was built with JDK 17, Android SDK 35, and a 2 GB swap file. Close other heavy applications before building.

## Verification status

The debug APK assembled successfully, its APK v2 signature was verified, and the JVM QR parsing tests passed. Runtime testing on an Android device/emulator was not available in the build sandbox, so device testing is still required for Flutter migration/interoperability, prekeys, app lock, QR camera handling, groups, stories, Black Hole, profile uploads, and screen/camera sharing.

Known remaining gaps: voice/video calls, push/FCM, group-photo editing, and some Flutter-only control-message variants are not fully ported. Automatic update download/install was added in 3.0.8 (see AUTO_UPDATE.md). Group reactions/editing/deleting remain disabled in the UI; direct-chat controls are implemented.

## Calls (peer-to-peer WebRTC)

Audio/video calls are direct phone-to-phone WebRTC
(`io.github.webrtc-sdk:android`, `org.webrtc`). Signaling
(SDP offer/answer, ICE candidates) is sealed with the E2EE
message ratchet and relayed by the Tabut server, which
never sees readable signaling or media. STUN/TURN config
comes from `POST /calls/turn` on the Tabut server. Group
calls are a thin mesh: the callee answers the caller only.
Screen/camera share uses the Tabut relay, not WebRTC.

## Automatic updates (3.0.8)

Tabut checks this repository's GitHub Releases when the app opens,
downloads a newer version in the background (Settings → App update
shows the percentage), verifies it, and offers the install in a
sheet when it is ready. Publishing is one tag push: the Release
workflow builds the APKs and attaches them to the release. Full
setup, publishing and troubleshooting notes live in
[AUTO_UPDATE.md](AUTO_UPDATE.md).
