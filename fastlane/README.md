# Publishing on Google Play

Checklist and ready-to-paste answers for Play Console, same flow as Shusher. Store texts and graphics live in
`fastlane/metadata/android/<locale>/` (en-US, es-419, pt-BR, fr-FR).

## 1. Before you start

- [ ] Google Play developer account (personal: gu.quinteros@gmail.com).
- [ ] **New personal accounts** must run a **closed test with at least 12 testers opted in for 14 consecutive
      days** before applying for production access.
- [ ] Back up the signing key: `~/keystores/none-release.jks` and the `NONE_*` entries in
      `~/.gradle/gradle.properties`. Without them no update can ever be published.

## 2. Build

```sh
./gradlew bundleRelease assembleRelease   # app/build/outputs/bundle/release/app-release.aab (+ APK for GitHub)
```

- `targetSdk 36` meets the requirement for new apps.
- Bump `versionCode`/`versionName` in `app/build.gradle` and add `changelogs/<versionCode>.txt` in every locale
  for each upload.

### App signing

Choose **"Use existing app signing key from Java keystore"** and upload the current key with the PEPK tool
(Play Console shows the exact command). This keeps the Play build and the GitHub release APK signed with the same
certificate, so users can switch between them and updates keep working.

Certificate SHA-256: `8B:99:23:72:AF:01:B5:5B:B0:31:94:F2:64:BF:B1:50:24:42:B0:89:EF:89:9D:43:21:16:8B:F5:37:74:EB:FD`

The old `v0.1` APK on GitHub was signed with a retired key: it cannot be updated in place. Users of that build
must uninstall it and install the new one (that version has no backup, so its buttons can't be carried over).

## 3. Store listing

| Field | Value |
|---|---|
| App name | `title.txt` (≤ 30 chars) |
| Short description | `short_description.txt` (≤ 80 chars) |
| Full description | `full_description.txt` (≤ 4000 chars) |
| App icon | `images/icon.png` (512 × 512) |
| Feature graphic | `images/featureGraphic.jpg` (1024 × 500, `python3 tools/build_site.py --play`) |
| Phone screenshots | `images/phoneScreenshots/` |
| 10-inch tablet screenshots | `images/tenInchScreenshots/` (≥ 1080 px per side) |
| Category | Education (alternative: Parenting) |
| Website | https://noneapp.org/ |
| Privacy policy | https://noneapp.org/privacy/ |
| Contact email | gu.quinteros@gmail.com (shown publicly) |

Upload texts and graphics with the API (after inviting the service account, see 5):

```sh
PLAY_CONTACT_EMAIL=gu.quinteros@gmail.com \
  uvx --with google-api-python-client --with google-auth python tools/play_publish.py listing
```

Avoid medical claims ("treats", "therapy", "improves speech"). The texts describe a communication board.

## 4. App content (Policy → App content)

**Privacy policy:** https://noneapp.org/privacy/

**App access:** All functionality is available without special access (no login). Settings open by tapping the
bottom-right corner of the board three times; mention it in the notes for reviewers.

**Ads:** The app does not contain ads.

**Content rating (IARC questionnaire):** Category "Utility, Productivity, Communication or Other". Answer *No*
to violence, sexuality, language, controlled substances, gambling, user-generated content sharing and user
interaction (recordings stay on the device; nothing is shared). Expected result: Everyone / PEGI 3.

**Target audience and content:** unlike Shusher, the child uses None directly (taps the buttons), so declare the
ages honestly: include the children's age groups (e.g. 5 and under, 6–8, 9–12) plus adults. This puts the app
under the **Families policy**, which None already meets: no ads, no data collection, no internet, no external
links inside the board (the only link is on the website). The app may get a stricter review.

**News app:** No. **Government app / Financial features:** No.

**Health apps declaration:** None is not a medical device and offers no health features; complete the form
saying so.

**Data safety:**
- Does the app collect or share any required user data types? **No.**
- Reason: photos and voice recordings are stored only in the app's private storage on the device. The app has no
  `INTERNET` permission and Android backup is disabled (`allowBackup="false"`, `data_extraction_rules.xml`).
  The optional .zip backup is written only where the user chooses, through the system file picker.
- Is data encrypted in transit? Not applicable (no data is transmitted).
- Can users request deletion? Uninstalling the app removes all its data.

**Permissions:** only `RECORD_AUDIO` (recording button sounds, requested when the user taps Record). No camera
permission (the system camera app takes the photo), no storage permission (Photo Picker), no foreground
service, no overlay.

## 5. Testing and release

1. Create the app in Play Console: name "None", default language English (US), app, free.
2. Users and permissions → invite the service account in `~/keystores/play-publisher.json` with access to
   None (release to testing tracks, manage store listing).
3. Upload the first `app-release.aab` by hand to **Closed testing** (the API can't create the app).
   Later uploads:
   ```sh
   uvx --with google-api-python-client --with google-auth python tools/play_publish.py bundle \
     app/build/outputs/bundle/release/app-release.aab --track alpha
   ```
4. Add the testers (a Google Group, e.g. a new none-testers@googlegroups.com, or reuse Shusher's) and keep at
   least 12 opted in for 14 consecutive days. Progress: Dashboard → "Apply for production access".
5. Apply for production access and answer the questions about the test, then promote to Production.

## 6. Every release

1. Bump `versionCode`/`versionName`, write `changelogs/<versionCode>.txt` in the 4 locales.
2. `./gradlew bundleRelease assembleRelease`
3. `tools/play_publish.py bundle … --track alpha` (or production once approved).
4. Commit `chore(release): x.y.z`, tag `vx.y.z`, push, and `gh release create` with the signed APK
   (`none-x.y.z.apk`) and the certificate SHA-256 in the notes.
5. `python3 tools/build_site.py` so the website shows the new version.
