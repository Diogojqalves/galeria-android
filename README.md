# Galeria

Android photo & video gallery app (Kotlin, Jetpack Compose, Material 3), designed for the Motorola moto g77 (Android 16, microSD).

## Features
- Date-grouped grid (pinch / setting for columns), filters by storage (internal / SD card), date and type, search, sorting, hidden albums
- Albums: create, rename, move/copy (internal or SD), Favorites
- Recycle bin: 30-day retention, restore, permanent delete, auto-expiry
- Viewer: zoom, swipe-to-dismiss, slideshow, set as wallpaper/contact, details (EXIF, map)
- Videos: Media3 player, trim (Media3 Transformer)
- Editor: crop, rotate/straighten, adjust, draw + eraser, text, emoji; keeps EXIF
- Share sheet (Gmail, Outlook, WhatsApp, Slack first) with optional location removal
- Opens/picks media for other apps (VIEW, PICK, GET_CONTENT, EDIT); live updates on external changes

## Build
Requirements: JDK 17+ (tested with JDK 21), Android SDK 34.

```bash
cd Galeria
./gradlew testDebugUnitTest assembleDebug -Pkotlin.incremental=false
```

Release signing reads `Galeria/keystore.properties` (not committed). Without it, create your own keystore and properties file, or build debug only.

## Layout
- `Galeria/` – Android project
- `PLAN.md` – project plan and phase status
- `docs/` – research, feature gap analysis, icon previews
- `tests/` – emulator test reports
- `tools/` – emulator / sample-media / install scripts, icon generator
