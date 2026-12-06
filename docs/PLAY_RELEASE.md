# First Google Play release — El-Muezzin

The step-by-step guide for the first upload. The store texts and the Play Console content answers are in
[PLAY_STORE.md](PLAY_STORE.md) and [store_listing.md](store_listing.md).

> **Update (after 1.3.0):** the `github`/`play` flavors were removed. There is one build; it updates **only through Google
> Play**, and the GitHub updater (`app/src/github`) no longer exists. GitHub Releases are dev-testing pre-releases only.
> Build with `bundleRelease` / `assembleRelease`. Mentions of the two flavors below describe the 1.2.0 setup.

**Goal:** the Play app is signed with the **same certificate** as the GitHub APKs, so people who installed from
GitHub can install from Play over it, with no uninstall and no lost data.

| | Value |
|---|---|
| applicationId (both flavors) | `com.yasseralnajjar.muezzin` |
| Release certificate | `CN=El Muezzin` |
| Certificate SHA-256 | `35:F7:D5:83:9F:C8:C3:2E:15:73:C7:01:5B:E8:2A:E2:4A:FD:1A:E2:3A:CC:E4:E5:B1:75:9C:1B:EC:16:CF:1A` |
| Certificate SHA-1 | `62:60:63:CB:0E:D1:07:3E:0B:AB:70:E2:D6:3D:41:98:9A:A2:0D:4C` |
| Keystore type / alias | PKCS12, alias `muezzin` (`~/muezzin-release.jks` on the release Mac) |
| First Play version | `1.2.0` → versionCode `10200` (newest GitHub release is `1.1.1` → `10101`) |
| Support email (public on the listing) | `yasseralnajjardev@gmail.com` |
| Privacy policy URL | https://elmuezzin.vercel.app/privacy |
| Promotional video | None. Store listing uses screenshots only. |

The local keystore's SHA-256 has been checked and matches the certificate of the GitHub release APKs. Whether Play's
**App signing key** uses that same certificate is only known after step 5: until the Play Console shows the fingerprint
in step 5.9, don't assume it.

---

## 1. Already done in code (nothing to change before the release)

| Item | Where |
|---|---|
| Two flavors, `github` (APK) and `play` (AAB), with the same `applicationId` and no suffix | `app/build.gradle.kts` |
| Both release variants use one `release` signing config, filled from `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` (CI decodes `KEYSTORE_BASE64`) | `app/build.gradle.kts`, `.github/workflows/build.yml` |
| The GitHub updater, unchanged, only in the `github` flavor | `app/src/github/` |
| Play flavor: no `REQUEST_INSTALL_PACKAGES`, no self-update code; updates through Google Play In-App Updates, or the Play listing as a fallback | `app/src/play/` |
| `targetSdk`/`compileSdk` 36, R8 minify and resource shrinking; the R8 mapping is packed into the AAB automatically | `app/build.gradle.kts` |
| CI builds `assembleRelease` + `bundleRelease` on every `vX.Y.Z` tag | `.github/workflows/build.yml` |
| Scripts: build + verify, verify only, export the key for Play | `tools/play/` |
| Keys, PEPK files and release binaries are git-ignored | `.gitignore` |
| Store graphics and texts | `docs/store/`, `docs/store_listing.md` |
| Privacy policy covering both builds | `docs/privacy.md` |

## 2. What you need before you start

- [x] The keystore file `~/muezzin-release.jks`, verified: its SHA-256 matches the GitHub release certificate.
- [ ] Its **keystore password** and **key password**. GitHub secrets can't be read back, so you need your own copy.
      The scripts ask for them locally (hidden input). Never paste them anywhere else.
- [x] Privacy policy URL: https://elmuezzin.vercel.app/privacy (public, matches `docs/privacy.md`).
- [x] Support email: `yasseralnajjardev@gmail.com`.
- [x] Version `1.2.0` (versionCode `10200`), higher than the newest GitHub release `1.1.1` (`10101`), so GitHub installs
      can update to it. A tag `v2.0.0` exists on an old commit with no release: don't reuse that version by mistake.
- [ ] `release-notes/note-1-2-0v.md`: doesn't exist yet. The in-app release notes (both flavors) and the GitHub
      updater read these files, so write it before building/tagging 1.2.0.
- [ ] **Phone screenshots** captured from the real app (checklist in [store_listing.md](store_listing.md)). The current
      ones in `docs/store/screenshots/` have an alpha channel and show an old bottom bar, so they need to be retaken.
- [ ] A **screen recording** of the foreground service in use (adhan playing with its media notification), uploaded as
      an unlisted YouTube video (or another link Play accepts), for the foreground-service declaration. See §7.8.
      This is separate from the store screenshots and is not replaced by them.

## 3. Check the local keystore is the release key (read-only)

```bash
keytool -list -v -keystore ~/muezzin-release.jks -alias muezzin | grep SHA256
```

It must print `35:F7:D5:83:…:16:CF:1A`. If it doesn't, **stop**: this isn't the key the GitHub APKs are signed with.

## 4. Build the Play AAB and verify the certificate

```bash
cd ~/Workspace/El-Muezzin
export KEYSTORE_PATH=~/muezzin-release.jks KEY_ALIAS=muezzin
tools/play/build-play-release.sh 1.2.0        # versionCode 10200; asks for both passwords (hidden input)
```

The script builds `bundleRelease` and `assembleRelease` with the same `versionCode` rule as CI, then checks
that both are signed with the release certificate. It stops with an error on a mismatch. Output:

- `app/build/outputs/bundle/release/app-release.aab`: **upload this one**
- `app/build/outputs/apk/release/app-release.apk`: the matching GitHub APK

To check any file again by hand:

```bash
tools/play/verify-signing.sh app/build/outputs/bundle/release/app-release.aab
keytool -printcert -jarfile app/build/outputs/bundle/release/app-release.aab | grep SHA256
/opt/homebrew/share/android-commandlinetools/build-tools/36.0.0/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

*Alternative:* push the tag `v1.2.0`. CI builds the same files, signed from the secrets, and publishes the GitHub
Release, including `El-Muezzin-1.2.0.aab`, which is the Play bundle. Run `verify-signing.sh` on the downloaded AAB.

## 5. Play App Signing: upload the existing key (do this before the first AAB upload)

> ⚠️ This is the step that decides everything. By default Play **generates a new key**, and once the first release is
> published that can't be undone. Then GitHub and Play installs could never update each other.

1. Play Console → **Create app**: name `أُنْس`, default language Arabic, App, Free.
2. **Test and release → Testing → Internal testing → Create new release.**
3. Under *App integrity / Play App Signing*, click **Change app signing key** (not "Use Google-generated key").
4. Choose **Export and upload a key from Java keystore**.
5. Download the two files Play shows: **`pepk.jar`** and **`encryption_public_key.pem`**. Keep them outside the repo, e.g. `~/muezzin-play-signing/`.
6. Run the export. It reads the existing key, changes nothing, and refuses if the key isn't the release key:

   ```bash
   cd ~/Workspace/El-Muezzin
   export KEYSTORE_PATH=~/muezzin-release.jks KEY_ALIAS=muezzin
   tools/play/export-signing-key.sh ~/muezzin-play-signing/pepk.jar ~/muezzin-play-signing/encryption_public_key.pem
   ```

   This is equivalent to Play's own command:

   ```bash
   java -jar pepk.jar --keystore=$HOME/muezzin-release.jks --alias=muezzin \
     --output=$HOME/muezzin-play-signing/muezzin-pepk-output.zip \
     --include-cert --rsa-aes-encryption --encryption-key-path=$HOME/muezzin-play-signing/encryption_public_key.pem
   ```

7. Upload `~/muezzin-play-signing/muezzin-pepk-output.zip` in the same dialog and **Save**.
8. Upload key: leave it empty. The same key then also serves as the upload key, so the AAB from step 4 is accepted as is.
9. Check **App integrity → App signing**: the *App signing key certificate* SHA-256 must be
   `35:F7:D5:83:9F:C8:C3:2E:15:73:C7:01:5B:E8:2A:E2:4A:FD:1A:E2:3A:CC:E4:E5:B1:75:9C:1B:EC:16:CF:1A`.
   Only once you've seen this value there is it confirmed that Play signs with the GitHub certificate. If it differs,
   **stop**: don't roll out (not even to internal testing). The *Upload key certificate* on the same page should show
   this value too if you left the upload key empty in step 8.
10. Delete the export: `rm -P ~/muezzin-play-signing/muezzin-pepk-output.zip`.

## 6. Upload the AAB (Internal testing first)

Before the first upload, all of these must be true:

- [ ] Step 5.9 shows the expected App signing SHA-256 (`35:F7:…:16:CF:1A`).
- [ ] `tools/play/verify-signing.sh` printed `OK` for the AAB you're about to upload, built as `1.2.0` (versionCode `10200`).
- [ ] `release-notes/note-1-2-0v.md` exists and was in the tree when the AAB was built.

The store listing, screenshots, App content forms and the foreground-service video are required before Play lets you
roll out; Internal testing may let you upload and save first. Fill them in as Play asks.

1. In the same Internal testing release, upload `app-play-release.aab` and add release notes (Arabic, from `release-notes/`).
2. Add yourself (and anyone else) as testers, then **Save → Review release → Start rollout to Internal testing**.

## 7. App content (Policy → App content): fill in once

These answers come from the **Play build's merged manifest** (`processReleaseManifest`), `app/build.gradle.kts`
dependencies and the code. Each row says how sure it is:

- **Code-verified:** follows from the manifest/code as it is today.
- **Confirm in Console:** the answer depends on Play Console's current wording or Google's own guidance for a library; read the question and its help text before answering.
- **Check on device:** needs the real app's behavior to be watched.
- **Your decision:** a policy choice only you can make.

Play build facts this is based on (checked 2026-12-05):

| Fact | Source |
|---|---|
| Permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `POST_NOTIFICATIONS`, `SCHEDULE_EXACT_ALARM` (maxSdk 32), `USE_EXACT_ALARM`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK`, `ACCESS_NOTIFICATION_POLICY` | `app/src/main/AndroidManifest.xml`, merged Play manifest |
| No `REQUEST_INSTALL_PACKAGES`, no `AD_ID`, no `ACCESS_BACKGROUND_LOCATION`, no `USE_FULL_SCREEN_INTENT` | merged Play manifest |
| Foreground services: `AdhanService` = `mediaPlayback`; `QuietService` = `shortService` | `app/src/main/AndroidManifest.xml` |
| SDKs: AndroidX/Compose, `com.batoulapps.adhan` (offline calculation), `com.google.android.play:app-update` (Play only). No ads, analytics, crash-reporting or backend SDK | `app/build.gradle.kts` |
| No network calls in the shared or Play code (no `HttpURLConnection`/`URL` use); the GitHub network code lives only in `app/src/github/` | grep of `app/src/main`, `app/src/play` |
| `INTERNET` is still declared in **`src/main`**, so the Play build has it although its own code doesn't use it | `app/src/main/AndroidManifest.xml` |
| `android:allowBackup="true"` | `app/src/main/AndroidManifest.xml` |

### 7.1 Privacy policy — code-verified
https://elmuezzin.vercel.app/privacy. It loads publicly and matches `docs/privacy.md`. Its only contact is a GitHub
link; consider adding the support email `yasseralnajjardev@gmail.com` to the hosted page (Play doesn't require it there).

### 7.2 Ads — code-verified
**No, my app does not contain ads.** No ad SDK in the dependencies.
(The in-app «ادعم المطوّر» InstaPay page is not an ad, but see the Payments risk in §7.12.)

### 7.3 Advertising ID — code-verified
**No.** The app doesn't use the advertising ID, and the merged Play manifest has no `com.google.android.gms.permission.AD_ID`.

### 7.4 App access — code-verified
**All functionality is available without special access.** No login or account.

### 7.5 Data safety — mostly code-verified, two items to confirm in Console

| Question | Proposed answer | Status |
|---|---|---|
| Does your app collect or share any of the required user data types? | **No** | see the notes below |
| Location (precise/approximate) | Not collected: read and used only on the device to compute prayer times and Qibla; never sent off the device. Play's definition of "collected" is data transmitted off the device, so on-device-only processing isn't declared. | Code-verified (no network code in the Play build) |
| Prayer log, settings, user-added adhan files, azkar counters | Stored only on the device (DataStore and local files). Not collected. | Code-verified |
| Sharing an ayah/zikr via the share sheet | User-initiated, to an app the user picks. Not counted as "sharing" by the developer. | Code-verified |
| Google Play In-App Updates library (`app-update`) | It asks the Play Store app on the device whether an update exists. Check Google's data-safety guidance for this library (Play Core / Play SDK Index entry) before answering **No** overall. | **Confirm in Console** |
| Android Auto Backup (`allowBackup="true"`) | Settings may be included in the user's own Android/Google backup. Check Play's Data safety help on system backups before answering. | **Confirm in Console** |
| Is all user data encrypted in transit? / deletion request | Not asked if you answer **No** to collection. No accounts, so no account-deletion URL. | Code-verified |

Keep the listing and the privacy policy consistent with this: say the app "works without internet"; **don't** say it has
"no internet permission". The Play build still declares `INTERNET` (from `src/main`). Moving `INTERNET`/`ACCESS_NETWORK_STATE`
into `src/github` would remove it from the Play build, but that's a manifest change and isn't done here.

### 7.6 Content rating (IARC questionnaire) — your answers, confirm in Console
Category: choose the closest offered (likely "Reference, News, or Educational", or "All other app types"; read the
category descriptions). Answers based on the app:

| Topic | Answer |
|---|---|
| Violence, fear, sexuality, profanity, drugs/alcohol/tobacco, crude humor | No |
| Gambling / simulated gambling | No |
| Users can interact or exchange content with each other | No (no accounts, chat or user-generated content shared with others) |
| Shares the user's current physical location with other users | No |
| Allows purchase of digital goods | No (no in-app purchases; the InstaPay support page opens an external app, see §7.12) |
| Unrestricted internet / web browser | No (links in «حول» open the user's browser) |

The rating is assigned by IARC from these answers; don't assume a specific rating in advance.

### 7.7 Target audience and content — your decision
Recommended: **13–15, 16–17, 18+** (not 12 and under). The app isn't designed for children; choosing any age group
under 13 brings it under the Families policy and its extra requirements. Answer
"Appeal to children": **No**, unless you believe the listing visuals appeal mainly to children.

### 7.8 Foreground service: `mediaPlayback` — needs a video
Play Console → App content → **Foreground service permissions**:

- Type: **Media playback** (`FOREGROUND_SERVICE_MEDIA_PLAYBACK`, service `AdhanService`).
- Feature: playing the adhan audio at prayer time (also from «تجربة الأذان الآن»), with a media notification that has a «إيقاف» (Stop) action.
- Why it has to be a foreground service: the adhan starts from an exact alarm while the app is usually closed, and it
  must keep playing for the length of the recording until the user stops it or it ends.
- User impact if deferred or interrupted: the adhan wouldn't sound at the prayer time, which is the app's main purpose.
- **Video link:** Play's form asks for a video showing the feature that uses the foreground service. Record it on a
  real phone running the Play build: open the app → Settings → «تجربة الأذان الآن» (or let a real prayer-time alarm fire)
  → show the adhan playing and the notification in the shade → tap «إيقاف». Upload it (e.g. unlisted YouTube) and paste the link.
  **The store screenshots don't replace this video**, and there is no promotional video, so this one must be made specifically for the declaration.
- `shortService` (`QuietService`, a few seconds to change the ringer for «صامت») has no special permission and isn't on this form. **Confirm in Console** that the form doesn't list it.

### 7.9 Exact alarm: `USE_EXACT_ALARM` — policy risk, unchanged
The manifest declares `USE_EXACT_ALARM` (and `SCHEDULE_EXACT_ALARM` only up to API 32). This is **not changed** without your explicit authorization.

- Play limits `USE_EXACT_ALARM` to apps whose **core function** is an alarm clock/timer or a calendar with event
  notifications. Proposed declaration text: "Prayer-time alarm app. Its core function is to sound the adhan exactly at
  each of the five daily prayer times, computed from the user's location and settings, like an alarm clock. Missing or
  delaying the alarm defeats the app's purpose."
- **Risk:** reviewers may decide a prayer-times app doesn't qualify and reject it or ask for `SCHEDULE_EXACT_ALARM`
  (which the user has to grant). If that happens, the code change would be a separate, explicitly approved task. The
  app's «فحص التشغيل» screen already checks whether exact alarms are allowed.
- **Confirm in Console** whether the form appears for this build and what wording it asks for.

### 7.10 Location — code-verified
Foreground only (no `ACCESS_BACKGROUND_LOCATION`), for prayer times and Qibla; a manual city can be used instead.
No location declaration form is needed for foreground-only use.

### 7.11 Other App content forms — code-verified unless noted
| Form | Answer |
|---|---|
| News app | No |
| Government app | No |
| Health app | No / not a health app |
| Financial features | "My app doesn't provide any financial features". **Confirm in Console**: the InstaPay page only opens an external link. |
| Photo and video permissions | Not applicable (none declared; user-added adhan files come through the system file picker) |
| Data deletion | Not applicable (no accounts) |

### 7.12 Policy risks to resolve before production (not blockers for Internal testing)
1. **Payments policy: «ادعم المطوّر» (InstaPay).** The Play build has a page that opens an InstaPay transfer to the
   developer (`ui/About.kt`, `INSTAPAY_LINK`). Read Play's Payments policy on donations/tips before production; it may
   require Play Billing for in-app tips or limit external donation links. **Your decision.** Nothing is changed here.
2. **Adhan recordings copyright.** The five built-in MP3s (المنشاوي، عبد الباسط، محمد رفعت، مكة، ناصر القطامي) need a license
   or permission; Play removes apps on a valid IP complaint.
3. **Quran text source.** `app/src/main/assets/quran/` holds the full Uthmani text; its source and license (and any
   attribution it requires) aren't recorded in the repo. Confirm and credit it, e.g. on «حول».
4. **`USE_EXACT_ALARM`** (§7.9).

**Store listing** (Grow → Store presence → Main store listing): texts, contact email, privacy URL and the screenshot
checklist are in [store_listing.md](store_listing.md); icon `docs/store/icon_512.png`, feature graphic
`docs/store/feature_graphic_1024x500.png`. Screenshots: retake from the real app (the current ones are rejected for
transparency). No promotional video. Category: Lifestyle (or Books & Reference).

## 8. Test on a real phone before production

1. **Install from Play:** open the internal-testing opt-in link on a test phone and install. Check that the adhan, reminders, widgets and Qibla all work.
2. **GitHub → Play migration** (the main goal): on a phone with the **GitHub** APK installed and some settings and prayer log, open the Play internal-testing link and install. It must install **over** the app (Update, not Install), and the settings and log must still be there. If Play says the app conflicts, the signing key in step 5 is wrong. Don't go to production.
3. **In-App Updates:** build a second AAB with a higher version (e.g. `1.2.1`), upload it to Internal testing, wait until Play shows it, then on the phone open Settings → التحديثات. It must show the new version, and «حدّث من Google Play» must open Play's update screen. Play may take a few hours to offer an update to a newly uploaded build.
4. **Not from Play:** a sideloaded `play` build shows «تعذّر التحقق من Google Play» and a button that opens the store listing. That is expected.

## 9. Production

Test and release → **Production → Create new release** → promote the tested release (or upload the same AAB) →
countries → **Send for review**. Use a staged rollout (e.g. 20%) if you like.

## Never commit

The keystore (`*.jks`), passwords, `pepk.jar`, `encryption_public_key.pem`, the PEPK output zip, APK/AAB files.
All of them are git-ignored, and the scripts refuse to read the keystore from, or write the export into, the repository.
