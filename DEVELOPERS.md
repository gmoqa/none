# Developer Documentation

Technical documentation for building and contributing to None.

## Tech Stack

- **Android**: Kotlin, Views + Material 3, compileSdk/targetSdk 36, minSdk 26 (Android 8.0+)
- **Shared module**: Kotlin Multiplatform (models, constants, local storage, audio)
- **iOS**: SwiftUI app in `iosApp/` — paused; Android comes first
- Fully offline: no network permission, no analytics, no accounts

## Architecture

```
shared/
├── commonMain/      # Models, constants, storage/audio interfaces
├── androidMain/     # LocalStorageImpl, audio recorder/player, file helpers
└── iosMain/         # iOS implementations (paused)
app/src/main/java/org/none/android/
├── MainActivity               # The board (immersive, ViewPager2 of buttons)
├── ConfigureButtonActivity    # Photo/gallery image, label, audio recording
├── SettingsActivity           # Edit mode, backup, language
├── LanguageSelectionActivity  # First launch
├── LauncherActivity           # Routes to language selection or the board
├── Backup                     # Export/import filesDir as a .zip (Storage Access Framework)
├── Images                     # Downscale + EXIF-rotate images once, on save
└── SystemBars                 # Edge-to-edge insets / immersive mode
```

All data lives in the app's private `filesDir`: `button_configs.json`, `images/`, `audio/`.
Android backup is disabled (`allowBackup=false`, `data_extraction_rules.xml`); users move their
data with **Settings → Backup**.

## Building from Source

Prerequisites: JDK 21+, Android SDK with platform 36.

```bash
git clone https://github.com/gmoqa/none.git
cd none
./gradlew assembleDebug        # debug APK
./gradlew installDebug         # install on a connected device
./gradlew test lint            # unit tests and lint (lint errors fail the build)
```

### Release signing

Signing credentials never live in the repo. Add them to `~/.gradle/gradle.properties`:

```properties
NONE_STORE_FILE=/path/to/none-release.jks
NONE_STORE_PASSWORD=...
NONE_KEY_ALIAS=none-release
NONE_KEY_PASSWORD=...
```

Without them, `assembleRelease` produces an unsigned APK.

### iOS (paused)

`iosApp/TeaBoard.xcodeproj` — not maintained right now. The shared module's iOS targets are
skipped automatically on non-macOS hosts.

## Project Structure

```
none/
├── app/       # Android app
├── shared/    # Kotlin Multiplatform shared code
├── iosApp/    # iOS app (SwiftUI, paused)
├── art/       # Icon exports (store/web assets)
├── site/      # Landing source: template, strings (en/es/pt/fr), privacy policy
├── tools/     # build_site.py
└── docs/      # Generated landing, served by GitHub Pages at noneapp.org
```

### Website

`docs/` is generated; edit `site/` and run (same system as [Shusher](https://github.com/gmoqa/shusher)):

```bash
python3 tools/build_site.py          # pages + sitemap
python3 tools/build_site.py --og     # also share images (needs google-chrome and ImageMagick)
python3 tools/build_site.py --play   # also the Google Play feature graphic
```

## Contributing

1. Fork the repository and create a feature branch
2. Keep it simple: no new dependencies for what a few lines can do
3. Run `./gradlew test lint` and test on a real device
4. Submit a pull request

## License

GNU GPL v3 - See LICENSE file for details.

## Contact

- Email: gu.quinteros@gmail.com
- GitHub: [@gmoqa](https://github.com/gmoqa)
