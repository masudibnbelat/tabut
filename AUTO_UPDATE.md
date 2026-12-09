# Tabut automatic updates

Tabut updates itself from GitHub Releases of `masudibnbelat/tabut`.
No app store, no manual APK hunting.

## How it works on the phone

1. When Tabut opens, it checks GitHub Releases in the background
   (again when the app returns to the front after 30 minutes,
   and every 30 minutes while the app stays open). An
   interrupted download resumes immediately on open.
   Since 3.1.0 the check reads the ordinary github.com release
   pages instead of the GitHub API: the unauthenticated API
   allows only 60 requests an hour per network address, which
   phones on shared carrier addresses exhaust quickly (the old
   "rate-limiting" error). The web pages carry the same facts —
   newest tag, APK files, SHA-256 digests — with no hourly cap.
   The API remains only as a fallback.
2. If a newer version exists, the APK for the phone's CPU
   architecture (arm64-v8a on modern phones) downloads in the
   background. The download resumes where it stopped if the
   connection drops.
3. **Settings → About (Tabut card)** shows the download percentage under the version,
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

Downloads are automatic: the About card in Settings shows only
the logo, name, version and whether it is the latest. Tap the
card to check right away; a ready update installs from the same
tap.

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

Auto-update starts working from Tabut **3.0.8**. The v3.0.8
release is published and the phone runs 3.0.8, so this 3.1.0
build is the end-to-end test — and it also carries the
rate-limit-free update check, so it is the last version that
can ever show the old API rate-limit error:

1. Push this 3.1.0 code and publish with
   `bash scripts/publish-release.sh`. Wait for the Release
   workflow to finish with a green tick.
2. Open Tabut on the phone. The phone still runs the old
   3.0.8 checker for this one transition: if it shows the
   rate-limit error, wait for the minutes it names (or switch
   between Wi-Fi and mobile data, which changes the network
   address) and tap **Try again** — or install 3.1.0 once by
   hand (`./gradlew :app:assembleRelease`, then
   `adb install -r app/build/outputs/apk/release/app-arm64-v8a-release.apk`).
3. Once 3.1.0 is installed, open Tabut → Settings → App
   update: it should say you are on the latest version, with
   no rate-limit error on any network. That proves the new
   check works. Future versions then download in the
   background as described above; Settings → About showing
   the new version after tapping **Install update** is the
   proof the whole flow works.

## Troubleshooting

| Symptom in Settings | Cause and fix |
| --- | --- |
| "No GitHub release found yet" | The repository has no published release. Publish one (above). |
| "Release … has no APK file attached" | The release exists but carries no `.apk` asset. Upload the release APKs to it. |
| "signed with a different key" | The release APK was signed with another keystore. Publish with the secrets setup above, or uninstall Tabut first (uninstalling deletes local data). |
| Install button opens a permission screen | First update on this phone: allow Tabut to install apps, come back, tap Install again. |
| "GitHub is rate-limiting" | Only Tabut 3.0.8–3.0.9 can show this (they used the hourly-capped GitHub API). Wait the minutes named, or switch Wi-Fi / mobile data, then tap Try again. From 3.1.0 the check uses github.com pages and this error no longer occurs. |
| Download stopped at some % | Connection dropped. Tap Try again — the download resumes from the saved partial file. |
| Downloads on mobile data | New versions download automatically in the background; the APK is about 18 MB. |

### Workflow failures (GitHub Actions tab)

| Failing step | Cause and fix |
| --- | --- |
| "Decode the signing keystore" — length is not a multiple of 4 | The `TABUT_KEYSTORE_BASE64` paste was cut off. Run `bash scripts/check-keystore-secret.sh`, paste the file it writes (select all, no quotes), update the secret, re-run. The step prints the character count — it must match the script's count. |
| "Decode the signing keystore" — characters that are not base64 | The paste picked up extra text (quotes, a prompt line). Same fix as above. |
| "Decode the signing keystore" — password or alias does not match | `TABUT_KEYSTORE_PASSWORD` / `TABUT_KEY_PASSWORD` must be `android` and `TABUT_KEY_ALIAS` must be `androiddebugkey` for the debug keystore. |
| "Verify the tag matches versionName" | The tag and `versionName` in `app/build.gradle.kts` differ. Bump the version, commit, delete the tag, publish again. |

## Security notes

- Update checks and downloads use HTTPS to `github.com`
  (release pages and asset downloads), GitHub's asset hosts,
  and — only as a fallback — `api.github.com`.
- A downloaded APK is verified (SHA-256 digest when GitHub
  provides one, package name, newer version code, matching
  signing certificate) before the install is offered. A file
  that fails verification is deleted.
- Downloaded APKs live in Tabut's private app storage
  (`files/updates/`), not in shared storage.
