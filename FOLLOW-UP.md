# Follow-up: console setup

Steps to do outside the code, in the Firebase, AdMob and Play consoles. They use the application ID
`ca.kallistesoft.hunt`, the one registered in Play Console (it can never change); debug builds are
`ca.kallistesoft.hunt.debug`.

- [1. Firebase project (feature flags, force update)](#1-firebase-project-feature-flags-force-update)
- [2. AdMob (ads)](#2-admob-ads)
- [3. Play Console](#3-play-console)
- [4. Possible next step: questions from an online API](#4-possible-next-step-questions-from-an-online-api)
- [5. Hunter: skill check and look-alikes (mockup, not built)](#5-hunter-skill-check-and-look-alikes-mockup-not-built)
- [6. Store screenshots: retake the exam ones](#6-store-screenshots-retake-the-exam-ones)
- [7. Remove ads: products in Play (P15)](#7-remove-ads-products-in-play-p15)
- [8. Age signals: California and Brazil (by January 2027)](#8-age-signals-california-and-brazil-by-january-2027)

---

## 1. Firebase project (feature flags, force update)

The app reads its feature flags and its force-update minimum from Firebase Remote Config. Until these steps are done
it runs with every flag at its default (on) and can't force an update.

**Done 2026-10-23** (steps 1–15): project **BetterHunter**, ID `betterhunter-12e8e` (number 27363509675), in the
KallisteSoft account (contact@kallistesoft.ca, organization kallistesoft.ca). Both Android apps are registered
(`ca.kallistesoft.hunt`, `ca.kallistesoft.hunt.debug`). This repo is public, so `app/google-services.json` is
gitignored: CI writes it from the `GOOGLE_SERVICES_JSON` secret (set), and a local build needs a copy of the file
(Project settings → Your apps → google-services.json). Remote Config template version 1 is published with the five
parameters below. Left: step 16, the check on a device.

Remote Config moves to pay-as-you-go beyond the free tier on 2026-09-01; Firebase asks projects to switch to the Blaze
plan by 2026-11-15 to keep scaling past the free limits. At this app's size the free tier should be enough.

### Create the project

1. Open the [Firebase console](https://console.firebase.google.com/) with the KallisteSoft Google account
   (contact@kallistesoft.ca) and click **Create a project**.
2. Name it **BetterHunter**. Accept the project ID Firebase proposes (or set `betterhunter-kallistesoft`); it can't be
   changed later.
3. **Google Analytics:** turn it off. The app doesn't use it, and leaving it off keeps the Play data safety form as
   it is. (It can be enabled later if Remote Config conditions on audiences are ever needed.)
4. Click **Create project**, then **Continue**.

### Register the two Android apps

5. On the project overview, click the **Android** icon (**Add app**).
6. **Android package name:** `ca.kallistesoft.hunt`. **App nickname:** `BetterHunter`. Leave the SHA-1 empty (Remote
   Config doesn't need it). Click **Register app**.
7. Skip the download and the SDK steps for now (the SDK is already in the code): click **Next** until **Continue to
   console**.
8. Add a second Android app the same way: package `ca.kallistesoft.hunt.debug`, nickname `BetterHunter Dev`.
9. Open **Project settings** (gear icon) → **General** → **Your apps**, select either app and click
   **google-services.json**. This file now describes both apps.

### Give the file to the build

10. Put the file at `app/google-services.json`. It holds identifiers, not secrets (access is restricted to the
    registered package names), but this repo is public: keep it local (it is gitignored) and rely on
    the CI secret below.
11. For CI: on GitHub, **kallistesoft/betterHunter-android** → **Settings** → **Secrets and variables** → **Actions**
    → **New repository secret**. Name `GOOGLE_SERVICES_JSON`, value: the whole content of the file.
12. Build once (`./gradlew assembleDebug`, or push and let CI run). With the file present the Google Services plugin is
    applied; if this first build fails on that plugin, tell me: its version (in `gradle/libs.versions.toml`) may need
    a bump for AGP 9.

### Create the flags

13. In the console: **Run** (left menu) → **Remote Config** → **Create configuration**.
14. Add one parameter per flag, **Data type: Boolean**, **Default value: true**, then **Save**:

    | Parameter name | Description |
    |---|---|
    | `photo_of_the_day` | Photo of the day on the dashboard |
    | `recognition_games` | "Can you recognise them?" hub and games |
    | `report_question` | "Report a problem" on each question |
    | `ads_enabled` | Interstitial after a finished test (off: no ads) |

    Then the force-update minimum (see the README, "Force update"): two parameters, **Data type: Number**,
    **Default value: 0**:

    | Parameter name | Description |
    |---|---|
    | `min_version_code` | Oldest versionCode release builds may run; raise it to force an update |
    | `min_version_code_debug` | The same for debug builds, to try the "Update required" screen |

15. Click **Publish changes**.

### Check it works

16. Install the debug build, open the app, then in Remote Config set `photo_of_the_day` to `false` and publish. The
    photo of the day disappears within seconds (real-time updates), or at the latest when the app comes back to the
    foreground. Set it back to `true`.

### Using flags later

- **Turn a feature off for everyone:** set its parameter to `false` and publish. No release needed.
- **Debug only:** **Add new** → **Conditional value** → condition *App* is `ca.kallistesoft.hunt.debug`.
- **Gradual rollout:** conditional value with *User in random percentile* ≤ 10 %, then raise it.
- **New flag:** ask for it in code (one line in `FeatureFlag.kt`), then create the parameter here with the same name.
  Parameters the app doesn't know are ignored, and flags missing in the console keep their in-app default.

---

## 2. AdMob (ads)

Play Console already declares that the app contains ads (AdMob) and uses the advertising ID: the first release will
include them. The placement, as in the Flutter prototype, is one **interstitial between a finished test and its
results**, never during a question.

### Status (2026-10-23)

Done:

- **Account:** publisher `pub-7557144664039757`, Canada, CAD. Payment profile complete. Account approval by AdMob
  pending (up to 24 h).
- **Android app** **BetterHunter**, App ID `ca-app-pub-7557144664039757~4450187296`, and its interstitial ad unit
  **Quiz finished**, `ca-app-pub-7557144664039757/7902432864`, frequency cap 1 impression per 3 minutes per user.
- **Code:** in the app (step 20). The real IDs are in `app/build.gradle.kts` (`admobRelease`), used by release builds
  only; debug and qa use Google's test IDs.
- **Blocking controls:** maximum ad content rating left at **MA** (the user's choice, instead of PG in step 16);
  **Get rich quick** and **Dating** blocked; alcohol and gambling are blocked by default.
- **Consent messages:** European regulations message published in **English and French**, with a **Do not consent**
  button; US state regulations message published in **English only** (AdMob doesn't offer French for it).
- **app-ads.txt** live at https://kallistesoft.ca/app-ads.txt (`google.com, pub-7557144664039757, DIRECT,
  f08c47fec0942fa0`).
- **Privacy policy** pages (FR and EN) updated for AdMob, the advertising ID and consent (kallistesoft-site commit
  `e3f93ec`).

To do:

- [ ] **Link the app to Play, once the app is published on Play:** AdMob → **Apps** → **BetterHunter** → **App
      settings** → **Add app store details** → search `ca.kallistesoft.hunt` → **Add**. AdMob then reviews the app
      (a few days) and verifies app-ads.txt; **real ads only serve after that.** (Also in section 3, step 3.)
- [x] **Test device:** the user's Pixel 10 is registered as an AdMob test device (2026-10-23, step 18). It gets test
      ads even from release builds with the real IDs, so testing a release build on it is safe. Register any other
      phone the same way before testing a release build on it.
- [ ] **`ads_enabled`** parameter in Firebase Remote Config (step 21).
- [x] **Rewarded ad unit "Mock retake" (P14), created 2026-10-25:** `ca-app-pub-7557144664039757/8107883780`,
      rewarded, reward `1` × `retake`, no frequency cap (the user chooses to watch), eCPM floor optimized by Google.
      In `app/build.gradle.kts` (`admobRelease["rewarded"]`); debug and qa use Google's rewarded test unit.
- [ ] **iOS:** add the iOS app and its interstitial ad unit in AdMob once the iOS app exists (and its app-ads.txt
      line stays the same publisher).

The steps below are the full procedure, kept for reference and for the iOS app.

### Create the account

1. Go to [AdMob](https://admob.google.com/) with the KallisteSoft Google account and sign up: country **Canada**,
   time zone, currency **CAD**, accept the terms.
2. **Payments** (left menu): add the business name and address, then the bank account once AdMob asks for it (payments
   start when earnings reach the threshold). Fill in the **tax information** AdMob asks for (as a Canadian company,
   usually the W-8BEN-E form).

### Add the app

3. **Apps** → **Add app** → platform **Android**.
4. *Is the app listed on a supported app store?*
   - Not published yet: **No**. Name it **BetterHunter**. Once the app is live on Play, open **App settings** →
     **Add app store details** and link `ca.kallistesoft.hunt`. AdMob only serves real ads once the app is linked
     and reviewed.
   - Already published: **Yes**, search `ca.kallistesoft.hunt`.
5. Leave **user metrics** off (it needs Firebase Analytics, which we don't use).
6. Note the **App ID**: `ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY`.

### Create the ad unit

7. In the app: **Ad units** → **Add ad unit** → **Interstitial**.
8. Name: `Quiz finished`. Open **Advanced settings** → **Frequency capping** → **1 impression per 3 minutes per user**
   (so a user doing short practice runs isn't shown an ad after each one).
9. **Create ad unit** and note the **ad unit ID**: `ca-app-pub-XXXXXXXXXXXXXXXX/ZZZZZZZZZZ`.

### app-ads.txt

10. **Apps** → **View all apps** → **app-ads.txt** column → **How to set up app-ads.txt**: copy the line. For
    KallisteSoft it is `google.com, pub-7557144664039757, DIRECT, f08c47fec0942fa0`.
11. Publish it at **https://kallistesoft.ca/app-ads.txt** (the root of the developer website given in the Play
    listing; not on a subdomain). Plain text, one line per ad network.
12. AdMob checks the file after the app is linked to Play; verification can take a few days. Without it, ads are
    limited.

### Privacy and consent

13. **Privacy & messaging** → **European regulations** → **Create message**: choose the app, the languages
    **English** and **French**, the privacy policy URL `https://kallistesoft.ca/en/privacy/`, then **Publish**. It is
    shown only to users in the EEA, the UK and Switzerland. It's needed even for a Canadian app if Play distribution
    includes those countries.
14. **US state regulations** → create and publish a message the same way (shown only in the relevant US states).
15. Update the privacy policy pages (FR and EN) to mention AdMob, the advertising ID and the consent choice.

### Ad content

16. **Blocking controls** → **Content** → **Maximum ad content rating**: **PG** (the app's IARC rating is 3+/10+).
17. **Sensitive categories**: block at least **Gambling & betting**, **Dating** and **Get rich quick**.

### Test without risking the account

18. **Settings** → **Test devices** → **Add test device**: your phone, with its advertising ID (Android settings →
    Google → Ads). Never tap real ads in your own app.
19. Debug (and qa) builds use Google's sample IDs, which always serve test ads:
    App ID `ca-app-pub-3940256099942544~3347511713`, interstitial `ca-app-pub-3940256099942544/1033173712`.

### Hand over (done)

20. ~~Send the App ID and the interstitial ad unit ID.~~ Done 2026-10-23, and the code work is in the app: the Google
    Mobile Ads SDK and the UMP consent SDK, the App ID in the manifest and the ad unit per build type (test IDs in
    debug and qa), the consent form at launch (and "Privacy options" in Settings where required), the interstitial
    after a finished test, and the `ads_enabled` Remote Config flag. How it works: README, "Ads (AdMob)".
21. In Firebase → Remote Config, add the Boolean parameter `ads_enabled` (default **true**, description "Interstitial
    after a finished test"), next to the other flags (section 1, step 14), and publish. Set it to false to stop ads
    without a release.
22. If the IDs ever change, they are two lines in `app/build.gradle.kts` (`admobRelease`). Debug and qa keep the
    sample IDs.

---

## 3. Play Console

The app **BetterHunter: Species & Rules** (`ca.kallistesoft.hunt`) already has its listing, content rating and
declarations (see [store/play-console.md](store/play-console.md); listing texts and images in [store/](store/)).
Left to do:

1. **Upload key:** create the keystore (`keytool -genkeypair -v -keystore release.jks -alias upload -keyalg RSA
   -keysize 4096 -validity 10000`), keep it and its passwords safe (password manager plus an offline copy), then set
   `keystore.properties` locally and the CI secrets `BH_KEYSTORE_BASE64`, `BH_KEYSTORE_PASSWORD`, `BH_KEY_ALIAS`,
   `BH_KEY_PASSWORD` (see the README).
2. **First release:** **Test and release** → **Testing** → **Internal testing** → create a release and upload the AAB
   from CI (`app-release.aab`, signed). Add testers by email, then promote to closed testing and production.
3. - [ ] **Link AdMob, once the app is published on Play:** AdMob → **Apps** → **BetterHunter** → **App settings** →
   **Add app store details** → search `ca.kallistesoft.hunt` → **Add**. AdMob reviews the app (a few days) and
   verifies https://kallistesoft.ca/app-ads.txt; real ads only serve after that (section 2, "To do"). The user's Pixel
   10 is already an AdMob test device; register any other phone (section 2, step 18) before testing a release build
   on it.
4. **Force update:** the `min_version_code` parameters exist in Remote Config with 0 (section 1, step 14), so a
   release can be forced out later.
5. **Before releasing:** check the Play Console declarations against what the release really does (below).
6. **Refresh the listing:** new icon (`store/icon-512.png`), screenshots of this app instead of the Flutter
   prototype, feature graphics with the new logo, and descriptions without the RPAL exam (`store/listing.md`).
7. **Privacy policy:** the pages on kallistesoft.ca (`en/privacy/` and `confidentialite/`, in the kallistesoft-site
   repo) don't name Firebase Remote Config yet. Add a BetterHunter section: at launch and when it comes back to the
   foreground, the app asks Google's Firebase Remote Config for its settings (features on or off, the minimum version);
   the request carries a Firebase installation ID, a random ID for this install of the app (not the advertising ID,
   not linked to the user), and the IP address, and is used only to run the app. AdMob, the advertising ID and the
   consent choice were added on 2026-10-23 (kallistesoft-site `e3f93ec`, section 2).

### Before releasing: Play Console vs. the app

The declarations were entered on 2026-10-21, before the native app existed. When the release candidate is ready,
compare them with what that build really does, and fix whichever side is wrong.

1. **List what the release does:**
   - Upload the AAB to internal testing, then **Test and release** → **App bundle explorer**: note its permissions
     (look for `AD_ID`, `INTERNET`, location) and the SDKs Play detects (AdMob, Firebase…).
   - Note what leaves the device: servers contacted, identifiers sent, anything typed by the user. Today: the update
     Firebase Remote Config (feature flags and the force-update minimum; installation ID) and, once added, AdMob.
2. **Compare with Play Console**, **Policy and programs** → **App content**:
   - **Ads** and **Advertising ID**: Yes only if the AdMob SDK and `AD_ID` are in the bundle.
   - **Data safety**: every data type sent off the device is declared, with the right *collected / shared*,
     *required / optional* and purposes (Remote Config's installation ID: app functionality; AdMob: Google's AdMob
     guidance); nothing is declared that the app doesn't do.
   - **Target audience**, **Content rating**, **App access**: still true for this version.
3. **Privacy policy** (FR and EN on kallistesoft.ca) describes the same things: data kept on the device, the servers
   contacted and why, ads and consent if present, contact address.
4. **Fix and record:** update the declarations or the app, save, and note the answers given (date and version) in
   `store/play-console.md` so the next release starts from them.

---

## 4. Possible next step: questions from an online API

Not started; to decide. Today the questions ship inside the app, so a corrected question or a new season's rules need
a release. Serving them online lets the app update its content by itself.

### Recommended: a static API on the GoDaddy site

Publish this repo's questions as files on `hunt.kallistesoft.ca` (GoDaddy), which the app reads like an API. No
database, no server code, nothing to secure or back up, and the review stays the same (questions change by pull
request in this repo).

```
https://hunt.kallistesoft.ca/api/v1/manifest.json      {"version": 12, "format": 1, "minAppVersion": 3, "sha256": "…"}
https://hunt.kallistesoft.ca/api/v1/content-12.json    exam recipes and questions
https://hunt.kallistesoft.ca/api/v1/wildlife/<id>.jpg  photos
```

**This repo (publishing):**

1. A workflow builds the content pack from `core/data/src/main/assets/` (exams and questions) and the manifest:
   content version, format version, oldest app versionCode that can read it, SHA-256 of the pack.
2. It uploads `api/v1/` to the GoDaddy site. Packs are never overwritten: a change is a new version, so an app never
   reads a half-uploaded file.

**App (reading):**

1. Questions move to **Room** (`core:data`): exams, questions and their texts, replaced in one transaction per
   content version.
2. A **WorkManager** job (daily, and at launch) reads the manifest. If its version is newer and its format is one the
   app knows, it downloads the pack, checks the SHA-256 and installs it. On any failure the app keeps its questions.
3. A **pack still ships in the APK**, so the app works on first launch and with no network (hunters study offline).
4. **Photos** are downloaded with Coil and kept in its disk cache; the bundled ones stay as a fallback.
5. **Progress** is unchanged: it's keyed by question ID, so a corrected question keeps its history and a removed one
   simply leaves the readiness count.
6. **Emergency:** a Remote Config parameter `content_min_version` (Firebase, section 1) makes the app sync at once
   when a wrong rule must be corrected quickly.

Only `ContentRepository` gets a new implementation; screens and ViewModels don't change.

### Later, if needed: a database and a small backend

Worth it only for features a static API can't offer:

- an admin page to edit questions in a browser,
- accounts, with progress synced across devices or shared with an instructor,
- question reports and statistics stored on a server (most missed questions),
- content chosen by the server for each user.

Options, with what each means to run:

| Option | Fits | Cost and care |
|---|---|---|
| GoDaddy shared hosting: PHP + MySQL | Admin page, simple API | Included in the plan; you own security (protected admin, prepared SQL), updates and backups |
| Firebase: Firestore + Cloud Functions + Auth | Accounts and sync, already in the project | No server to maintain; billed per read and write beyond the free quota |

Keep the API versioned (`/api/v1/…`) and the content format stable: a backend can later serve the same manifest and
pack from a database, and the app won't need to change.

### Store and privacy impact

- Static API: the app downloads public files and sends nothing about the user. The Play data safety form doesn't
  change.
- Accounts or server-side reports: declare the collected data (email, user IDs, app activity) in data safety and in
  the privacy policy before releasing.

## 5. Hunter: skill check and look-alikes (mockup, not built)

Two parts of the Hunter flow (DECISIONS.md, P12) are designed on the mockup canvas (page "2 · Hunter", screens 4–7b)
but not in the app yet:

- [ ] **Skill check on the first Home.** An optional, dismissible card above today's questions: "Already hunt? Skip
  what you know". 15 questions across the field skills; the skills answered right start as mastered (and fade after 3
  months like any other), the rest become practice. Screens: `HomeHunterFirst`, `SkillCheckQuestion`,
  `SkillCheckResults`.
- [ ] **Look-alikes in today's species questions.** Questions such as white-tailed or mule deer, sex and age, with the
  tells and a source (species fact sheet). Needs look-alike questions in the photo bank first. Screen:
  `LookalikeQuestion`.

## 6. Store screenshots: retake the exam ones

The Play screenshots `store/screens/*-4-exams.png` (and `*-1-dashboard.png`, whose Today card names the exam) still show the old exam card ("Hunter education with firearms
(Québec)"). Retake them from the current build: the app no longer names provincial courses (DECISIONS.md, P13).

## 7. Remove ads: products in Play (P15)

The app sells two one-time products through Google Play Billing (`:core:billing`). Debug builds don't use Play (their
application id has no products): "Buy" gives the entitlement at once, nothing is charged. Real purchases need a
release build on a Play testing track.

1. **Upload a build with billing** to internal testing (the BILLING permission comes with the library): Play Console
   only lets you create products once such a build exists.
2. **Create the products:** Play Console → **BetterHunter** → **Monetize with Play** → **Products** → **One-time
   products** → **Create one-time product**. Prices in **CAD**; Play converts for other countries.
   - `remove_ads_forever` · name **No ads, forever** / **Sans pub, pour toujours** · **CA$14.99** · description:
     "No ads in BetterHunter, forever. Restored by Google Play on your other devices with the same account." /
     « Plus aucune pub dans BetterHunter, pour toujours. Restauré par Google Play sur vos autres appareils avec le même
     compte. »
   - `remove_ads_week` · name **7 days without ads** / **7 jours sans pub** · **CA$1.99** · description (the limit must
     be clear here too): "7 days without ads in BetterHunter. Kept on this phone only: if you delete the app or change
     phones, the days left are lost. Not restored by Google Play." / « 7 jours sans pub dans BetterHunter. Gardé sur ce
     téléphone seulement : si vous supprimez l'appli ou changez de téléphone, les jours qui restent sont perdus. Google
     Play ne le restaure pas. » The app consumes it after counting it, so it can be bought again.
   - Activate both.
3. **License testers:** **Settings** (Play Console home) → **License testing** → add the Google accounts that test
   (yours): they buy with test cards and are never charged. Install the build from the internal testing link.
4. **Test on the phone:** Settings → Remove ads → buy the week (the warning, then Play's sheet), then forever; delete
   and reinstall the app: forever comes back (Restore purchases, or at launch), the week doesn't.
5. **Declarations:** the listing shows "In-app purchases" by itself once products exist. **Data safety:** add
   "Purchase history" (collected by Google Play, used for app functionality), and check the answers. **Privacy policy**
   (kallistesoft.ca): purchases are made through Google Play; the app keeps on the device which products were bought
   and when a 7-day pass ends.
6. **Pro later:** a future Pro (features, about CA$9.99/year) also gives `Entitlement.NO_ADS`; "Remove ads forever" stays
   honoured as sold (DECISIONS.md, P15).

## 8. Age signals: California and Brazil (by January 2027)

Google's email of 2026-11-19: from January 2027, Google Play shares an age signal for **every** user in California
(AB 1043) and Brazil (Digital ECA) through the Play Age Signals API. A new global version can also show a Play prompt
asking any user to share their age, and can say whether sharing is mandatory for that user. Under AB 1043 the
developer requests the signal when the app is downloaded and launched, and the answer then counts as knowing the user's
age. Brazil's Digital ECA covers apps that minors are likely to use. With ads that matters: a known under-13 user must
not get personalised ads (COPPA too). Not legal advice: check Google's docs, including "Regional age-related
protections on Play" for Alabama HB 161, and the law texts before building.

Built 2026-12-17 (PR "Age signals", `core/ads` `AgeSignals.kt` + `PlayAgeSignals.kt`, decisions in DECISIONS.md):

- [x] At launch, ask the Play Age Signals API (`com.google.android.play:age-signals:0.0.6`) for the user's age range
      and keep the answer. Asked only where Play makes sharing mandatory (no Play prompt there). No answer, an error or
      more than 3 s = the last answer kept, else today's behaviour.
- [x] Under 13: AdMob child treatment (`AgeRestrictedTreatment.CHILD`, which replaces the deprecated
      `tagForChildDirectedTreatment`), non-personalised ads only (`npa=1`), ad content rating G, UMP under-age tag.
- [x] 13 to 17: teen treatment (`AgeRestrictedTreatment.TEEN`), ad content rating at most T, non-personalised ads,
      UMP under-age tag.
- [x] Adult or unknown: unchanged (consent flow as today).
- [x] Kotlin: the library called directly, then `MobileAds.setRequestConfiguration(...)` before `MobileAds.initialize`
      and the consent request.
- [ ] Check the Data safety form and the privacy page still match (nothing new leaves the phone: only the age group
      is stored on it). *Owner*
- [ ] Release before January 2027 (owner's decision), after the R8 smoke test (`tools/build_release.sh`). Test first
      with a Play license tester (FakeAgeSignalsManager is not wired in: the real API answers only for installs from
      Play).
