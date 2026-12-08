# Tabut automatic updates

Tabut updates itself from GitHub Releases of `masudibnbelat/tabut`.
No app store, no manual APK hunting.

## How it works on the phone

1. When Tabut opens, it checks GitHub Releases in the background
   (and again when the app returns to the front after 30 minutes).
2. If a newer version exists, the APK for the phone's CPU
   architecture (arm64-v8a on modern phones) downloads in the
   background. The download resumes where it stopped if the
   connection drops.
3. **Settings → App update** shows the live download percentage,
   the downloaded / total size, and a Cancel button.
4. When the download finishes, Tabut verifies it before offering
   anything: SHA-256 when GitHub provides a digest, the package
   name, a higher version code than the installed app, and the
   same signing key as the installed app.
5. An install sheet then appears over the app ("Update ready")
   with an **Install update** button. The first time, Android
   asks you to allow Tabut to install apps — the sheet guides
   you to that permission screen and back.
6. If the app is in the background when the download finishes, a
   notification says the update is ready; tapping it opens the
   install sheet.

Settings also has a **Download automatically** switch (on by
default). Turn it off to only be notified in Settings and start
downloads manually.

## One-time setup: signing secrets on GitHub

Android only accepts an update APK signed with the **same key**
as the installed app. The Release workflow therefore signs with
a keystore stored in GitHub repository secrets. Without this
setup the workflow stops with an error instead of publishing an
APK phones would refuse.

Your installed Tabut is signed with your local debug key
(`~/.android/debug.keystore`), so upload that same keystore:

```bash
base64 -w0 ~/.android/debug.keystore > tabut-keystore-base64.txt
```

Then on GitHub open the `tabut` repository →
**Settings → Secrets and variables → Actions → New repository
secret** and add these four secrets:

| Secret | Value |
| --- | --- |
| `TABUT_KEYSTORE_BASE64` | the contents of `tabut-keystore-base64.txt` |
| `TABUT_KEYSTORE_PASSWORD` | `android` |
| `TABUT_KEY_ALIAS` | `androiddebugkey` |
| `TABUT_KEY_PASSWORD` | `android` |

Delete `tabut-keystore-base64.txt` afterwards and never commit a
keystore or its base64 form to the repository.

## Publishing a new version

1. Bump `versionCode` and `versionName` in
   `app/build.gradle.kts` (patch rolls over at 9: 3.0.9 → 3.1.0).
2. Commit and push.
3. Run the publish script (or tag by hand):

   ```bash
   bash scripts/publish-release.sh
   ```

   This pushes the tag `v<versionName>`, which starts the
   **Release** workflow. The workflow verifies the tag matches
   `versionName`, builds the three release APKs (arm64-v8a,
   armeabi-v7a, universal), and publishes them as a GitHub
   Release.
4. Phones on Tabut 3.0.8+ download the new version the next
   time Tabut opens, and offer the install when it is ready.

### Manual release (no workflow)

Build locally and attach the APKs yourself:

```bash
./gradlew :app:assembleRelease
```

Then create a GitHub Release with tag `v<versionName>` and
upload the APKs from `app/build/outputs/apk/release/`. Keep
`arm64-v8a` / `armeabi-v7a` / `universal` in the file names so
each phone picks its own build.

## Testing the update flow end to end

Auto-update starts working from Tabut **3.0.8**, so test it with
the next version:

1. Install 3.0.8 manually once (build + `adb install -r`).
2. Add the signing secrets above, push this code, and publish
   the `v3.0.9` release (script above). Open Tabut → Settings →
   App update: it should say you are on the latest version.
   This proves the check works.
3. Bump to 3.0.9, publish again, wait for the workflow to
   finish, then open Tabut on the phone. The update downloads
   in the background, Settings shows the percentage, and the
   install sheet appears when it is ready. Tap **Install
   update** (allow the install permission the first time).

## Troubleshooting

| Symptom in Settings | Cause and fix |
| --- | --- |
| "No GitHub release found yet" | The repository has no published release. Publish one (above). |
| "Release … has no APK file attached" | The release exists but carries no `.apk` asset. Upload the release APKs to it. |
| "signed with a different key" | The release APK was signed with another keystore. Publish with the secrets setup above, or uninstall Tabut first (uninstalling deletes local data). |
| Install button opens a permission screen | First update on this phone: allow Tabut to install apps, come back, tap Install again. |
| "GitHub is rate-limiting" | Too many unauthenticated checks from this network. Wait a few minutes and tap Try again. |
| Download stopped at some % | Connection dropped. Tap Try again — the download resumes from the saved partial file. |
| Do not want downloads on mobile data | Settings → App update → turn off **Download automatically**. |

## Security notes

- Update checks and downloads use HTTPS to `api.github.com`
  and GitHub's asset hosts only.
- A downloaded APK is verified (SHA-256 digest when GitHub
  provides one, package name, newer version code, matching
  signing certificate) before the install is offered. A file
  that fails verification is deleted.
- Downloaded APKs live in Tabut's private app storage
  (`files/updates/`), not in shared storage.
