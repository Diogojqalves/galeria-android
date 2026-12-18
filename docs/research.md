# Galeria — Research notes (phase 1a)

Practical findings for the developer agents. Stack: Kotlin 2.0.20, Compose, AGP 8.5.2, compileSdk/targetSdk 34, minSdk 29.

---

## 1. Target device: Motorola moto g77

**The model exists** (released Jan 2026, not to be confused with the *moto g77 power*, a different phone with a 7000 mAh battery and an IPS screen).

| Spec | Value | Notes |
|---|---|---|
| Display | 6.78" AMOLED ("Extreme AMOLED"), 120 Hz | |
| Resolution | ~1272 x 2772 px (about 450 ppi) | GSMArena says Motorola never confirmed it officially |
| Density bucket | xxhdpi (assets); real logical density is about 420–480 dpi | Motorola ships a non-standard default, and the user can change "Display size" |
| SoC / RAM | MediaTek Dimensity 6400, 8 GB | 128 / 256 GB storage |
| Android | Android 16 at launch (4 years of updates) | our targetSdk 34 still runs fine, via compat behaviours |
| microSD | **Sources disagree.** GSMArena, LDLC and DeviceSpecifications list a hybrid microSDXC slot (up to 2 TB). Notebookcheck's review says expansion is not possible | **Design for both cases**: the SD filter must hide or disable itself when there is no removable volume |

Sources: [GSMArena](https://www.gsmarena.com/motorola_moto_g77-14433.php), [Notebookcheck review](https://www.notebookcheck.net/Motorola-Moto-G77-Smartphone-Review-The-brightest-mid-range-AMOLED-phone-is-elegant-and-slim.1239294.0.html), [Notebookcheck launch](https://www.notebookcheck.net/Moto-G77-launches-with-a-108MP-camera-with-3x-lossless-zoom-120Hz-AMOLED-display-and-an-IP64-rating.1212586.0.html), [Motorola UK specs](https://www.motorola.com/gb/en/moto/knowledgebase/moto-g77-battery-camera-and-core-specs-overview), [Gizmochina](https://www.gizmochina.com/?p=751046), [LDLC](https://www.ldlc.com/en/product/PB00731044.html).

### UI guidance derived from the device
- **Width in dp**: 1272 px at 420–480 dpi gives about **424–485 dp**, depending on the "Display size" setting. Design for a **compact width class (< 600 dp)**, test at 393, 412 and 432 dp, and never hardcode the width. Compute the cell size as `(maxWidth - gaps) / columns` inside `BoxWithConstraints` or `LazyVerticalGrid(GridCells.Fixed(n))`.
- **Photo grid columns**: **default 4**, with a pinch range of **2 – 3 – 4 – 6 – 8** (discrete steps like Samsung; at 8 columns, show month headers only). Use 1–2 dp gaps and square cells with `ContentScale.Crop`.
- **Album grid**: **2 columns** by default (3 optional), with a rounded-corner cover (12–16 dp), name, and count below.
- **Touch targets**: at least 48 dp. Bottom nav height is about 64–80 dp (M3 `NavigationBar`). Selection checkboxes should be 24 dp visual inside a 48 dp hit area.
- **Edge-to-edge**: call `enableEdgeToEdge()` in `MainActivity` (it is mandatory on Android 15+ only when targeting 35, but we should do it anyway, because the device runs Android 16). Use `Scaffold` insets, `WindowInsets.systemBars` / `navigationBars` padding, and gesture navigation (Motorola's default). Keep the grid under a transparent status bar and pad the bottom nav with `navigationBarsPadding()`. Avoid horizontal swipe gestures at screen edges in the editor (they conflict with the back gesture). Use `systemGestureExclusion()` only for crop handles near the edges.
- **Viewer**: use a black background and hide system bars with `WindowInsetsControllerCompat.hide(systemBars())` with `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`. Tapping toggles the chrome.
- **Dark mode**: follow the system via `isSystemInDarkTheme()`, with Material 3 `dynamicColor` (Android 12+) and an optional fixed palette. AMOLED makes a true-black (#000000) viewer worthwhile.
- **120 Hz**: Compose handles it. Avoid heavy work in `drawWithContent` during pinch, and use `key = { it.id }` and `contentType` in lazy grids.

---

## 2. Samsung Gallery (One UI) UX patterns to emulate (patterns only, original visuals)
- **Bottom navigation**: 3–4 tabs, **Pictures** (all items, date grouped), **Albums**, optionally **Stories/Favourites** and a **Menu** (settings, trash). For us: *Imagens / Álbuns / Mais*.
- **Large title header (One UI "reachability")**: a big title that collapses as you scroll (`LargeTopAppBar` + `exitUntilCollapsedScrollBehavior`). Actions sit at the top right: search, filter, overflow.
- **Date-grouped grid**: sticky headers per day ("Today", "Yesterday", "Mon, 3 Mar"), switching to per-month headers at dense zoom. Use `LazyVerticalGrid` with `item(span = { GridItemSpan(maxLineSpan) })` for headers. A fast-scroll thumb shows a date bubble while dragging.
- **Pinch-to-zoom grid**: two-finger pinch changes the column count with an animated transition, and the anchor item stays under the fingers. Detect it with `pointerInput { detectTransformGestures }` and a cumulative scale threshold (for example >1.25 → fewer columns, <0.8 → more). Persist the choice in DataStore or SharedPreferences.
- **Selection mode**: long-press enters selection, and dragging after the long-press selects a range. A checkbox circle appears on each cell, and each date header gets a "select all" checkbox. The top bar shows "N selected", with a "Select all" toggle. The bottom action bar replaces the nav: **Share, Move/Copy to album, Delete, More**. Back exits selection.
- **Albums tab**: a grid of cover tiles (latest photo), name, and count. A "+" in the top bar creates an album: name dialog, then a picker to choose photos, then a move/copy choice. The default albums (Camera, Screenshots, Downloads) sort first, then the rest by most recent.
- **Viewer**: horizontal pager, double-tap zoom (2.5x), pinch zoom, swipe down to close. The top bar holds back and info or overflow. The bottom bar holds **Favourite, Edit, Share, Delete**. Swiping up (or an "Info" action) shows details: date, size, resolution, path, storage volume.
- **Filter sheet**: a bottom sheet with chips: *Storage: All / Internal / SD card*; *Date: All / Year / Month / Custom range* (M3 `DateRangePicker`).
- **Editor**: bottom tool tabs (Crop/Rotate, Draw), with Cancel / Save (as copy) at the top.

---

## 3. MediaStore querying (Android 10–14)
Useful `MediaStore.Images.Media` columns: `_ID`, `DISPLAY_NAME`, `BUCKET_ID`, `BUCKET_DISPLAY_NAME`, `DATE_TAKEN` (ms, can be 0 or null, so fall back to `DATE_MODIFIED*1000` or `DATE_ADDED*1000`), `DATE_ADDED`/`DATE_MODIFIED` (seconds), `VOLUME_NAME` (API 29+), `RELATIVE_PATH` (API 29+, e.g. `DCIM/Camera/`), `SIZE`, `WIDTH`, `HEIGHT`, `ORIENTATION`, `MIME_TYPE`, `IS_FAVORITE`/`IS_TRASHED` (API 30+).
- Build the item URI with `ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(volumeName), id)`.
- Sort with `"${DATE_TAKEN} DESC"` and run queries on `Dispatchers.IO`. Observe changes with `contentResolver.registerContentObserver(uri, true, observer)`, wrapped in `callbackFlow`.
- `DATE_TAKEN` filters: `selection = "${DATE_TAKEN} BETWEEN ? AND ?"`. Rows with null dates need the fallback, so either use `COALESCE(datetaken, date_modified*1000)` in the selection or filter in memory (simpler and safe for under 50k items).
- **Paging**: on API 30+ use the `Bundle` query args (`QUERY_ARG_LIMIT/OFFSET`). For 10k–30k photos a single cursor read into a list of slim data classes is fine (about 100 bytes per item). Load thumbnails lazily with Coil (it uses `loadThumbnail` for `content://` URIs through its decoder when sized).

### Internal vs microSD
- `MediaStore.getExternalVolumeNames(context)` returns a set like `{"external_primary", "1a2b-3c4d"}`. **`MediaStore.VOLUME_EXTERNAL_PRIMARY` (`"external_primary"`) = internal storage**. Any other name is a secondary volume, in practice the SD card (or USB OTG), named after its lowercase FS UUID.
- Query **`MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)`** (`"external"`) for *all* volumes and read the `VOLUME_NAME` column per row to tag the storage. Alternatively, query `getContentUri(volumeName)` per volume.
- Confirm removability and get a label with `StorageManager.storageVolumes`. `StorageVolume.isRemovable`, `isPrimary`, `getDescription(ctx)` (for example "SD card") and `mediaStoreVolumeName` (API 30+; on API 29 compare `uuid?.lowercase()` with the volume name). Map volume name to `Internal | SdCard(label)`.
- Re-check volumes on `Intent.ACTION_MEDIA_MOUNTED/UNMOUNTED/REMOVED`, or simply on resume. Hide the SD filter chip when no removable volume is mounted.

---

## 4. Albums: create / move / copy / delete
- **There is no album entity.** An "album" is a `BUCKET_ID` (a hash of the parent directory path). Group the query results by `BUCKET_ID`. Two folders with the same name on different volumes are different buckets, so show both (the storage icon tells them apart).
- **Create album** = choose a folder `Pictures/<Name>/` (sanitise `/\:*?"<>|`). Empty folders are invisible to MediaStore, so **persist "pending empty albums" locally** (DataStore or a JSON list of `{name, relativePath, volume, createdAt}`). Show them in the Albums tab with a placeholder cover until a photo lands there, then drop them from the local list once the MediaStore has a matching `RELATIVE_PATH`.
- **Copy into album** (no extra consent needed): `insert` into `getContentUri(targetVolume)` with `DISPLAY_NAME`, `MIME_TYPE`, `RELATIVE_PATH="Pictures/<Name>/"`, `IS_PENDING=1`. Then stream-copy `openInputStream(src)` to `openOutputStream(dst)`, and finally `update IS_PENDING=0`. Also copy `DATE_TAKEN` so the copy sorts correctly.
- **Move into album** = `update(itemUri, ContentValues{RELATIVE_PATH=...}, null, null)`. MediaStore moves the file on disk. This needs **write access to files the app doesn't own**:
  - **API 30+**: `MediaStore.createWriteRequest(resolver, uris)` returns a `PendingIntent`. Launch it with `ActivityResultContracts.StartIntentSenderForResult` (one system dialog per batch), then perform the updates on `RESULT_OK`.
  - **API 29**: `update` throws `RecoverableSecurityException`, and it only works per file. Launch `e.userAction.actionIntent.intentSender` and retry. Simpler: on API 29 implement "move" as copy plus delete-request, or require one confirmation per item.
  - Moves across volumes (internal to SD) via `RELATIVE_PATH` are not supported. Implement them as copy to the target volume plus delete of the original.
- **Delete**: API 30+ uses `MediaStore.createTrashRequest(resolver, uris, true)` (recoverable, about 30-day trash) or `createDeleteRequest` (permanent). API 29 uses `resolver.delete` and catches `RecoverableSecurityException`. Offer "Move to trash" by default. Query trashed items with `QUERY_ARG_MATCH_TRASHED` (API 30+) for a Trash screen (optional).
- **Writing to the SD card**: allowed via MediaStore. `insert` into `getContentUri("<sd volume name>")` with a standard top-level dir (`Pictures/`, `DCIM/`) works on API 29+ with no special permission. Limits: only standard collections and dirs (no arbitrary root folders), the volume must be mounted, and some OEMs are slow to scan. Raw `File` writes to the SD card are not possible.
- **`MANAGE_MEDIA`** (API 31+, a special app access the user toggles in Settings > Apps > Special app access > Media management): when granted, `createWriteRequest`/`createTrashRequest`/`createDeleteRequest` **complete without showing the dialog**. Check it with `MediaStore.canManageMedia(context)` and open `Settings.ACTION_REQUEST_MANAGE_MEDIA`. Recommended as an optional "Skip confirmations" toggle in settings. Never require it, and do not request `MANAGE_EXTERNAL_STORAGE` (Play policy, and not needed).

---

## 5. Permissions
Manifest:
```xml
<uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" android:maxSdkVersion="32" />
<uses-permission android:name="android.permission.READ_MEDIA_IMAGES" />
<uses-permission android:name="android.permission.READ_MEDIA_VISUAL_USER_SELECTED" />
<uses-permission android:name="android.permission.MANAGE_MEDIA" tools:ignore="ProtectedPermissions" />
```
(No `WRITE_EXTERNAL_STORAGE`: on API 29+ MediaStore inserts need no permission, and edits of others' files go through the consent requests.)

Runtime flow (with `ActivityResultContracts.RequestMultiplePermissions`):
- API 34+: request `[READ_MEDIA_IMAGES, READ_MEDIA_VISUAL_USER_SELECTED]`. If `READ_MEDIA_IMAGES` is granted, the app has full access. If only `..._USER_SELECTED` is granted, the app has **partial access**: show a banner "Acesso limitado — Gerir" that re-requests the permissions to pick more. Query MediaStore normally; it returns only the selected items. The partial grant is re-evaluated on each launch, so check on `ON_RESUME`.
- API 33: `[READ_MEDIA_IMAGES]`. API 29–32: `[READ_EXTERNAL_STORAGE]`.
- Denied: show a rationale screen with a button to `Settings.ACTION_APPLICATION_DETAILS_SETTINGS`.
- Accompanist permissions is not needed; plain Activity Result APIs suffice.

---

## 6. Loading and saving edited images
**Loading for the editor (memory-safe):**
- Use `ImageDecoder.createSource(resolver, uri)` + `decodeBitmap(src) { decoder, info, _ -> setTargetSampleSize(...)` or `setTargetSize(w,h)`; `allocator = ALLOCATOR_SOFTWARE` (needed for drawing on a `Canvas` or `getPixels`); `isMutableRequired = true` }`.
- **ImageDecoder applies EXIF orientation automatically.** `BitmapFactory` does not. If you use `BitmapFactory`, read `ExifInterface(resolver.openInputStream(uri)).rotationDegrees` (androidx exifinterface) and rotate with a `Matrix`.
- Cap the working bitmap at about **4096 px on the long edge** (or about 12 MP). A 108 MP camera produces 12000x9000 images, and 108M x 4 B is about 430 MB, which runs out of memory. Compute the sample size from `info.size`. Note the trade-off: the saved output is then at the downsampled resolution. That is acceptable (WhatsApp does the same), but the developer should document it.
- **Crop**: build a custom Compose crop overlay (a rect with 8 handles plus pan/zoom of the image, aspect presets Free/1:1/4:3/16:9, rotate 90°). Map screen rect to bitmap coordinates, then use `Bitmap.createBitmap(src, x, y, w, h, matrix, true)`. This needs no library. (Alternatives: `com.vanniktech:android-image-cropper` 4.6.0 or CanHub cropper are View-based activities, heavier and less customisable, so avoid them.)
- **Draw (WhatsApp style)**: keep a list of strokes `{Path points, color, widthPx}` in *bitmap* coordinates. Render them on a Compose `Canvas` over the image, scaled to view. Undo pops the last stroke. On save, replay the strokes onto `Canvas(mutableBitmap)` with `Paint(ANTI_ALIAS, strokeCap ROUND, strokeJoin ROUND)`. A palette of about 8 colours plus a vertical size slider. Store stroke widths relative to the bitmap so the output matches the preview.

**Saving as a copy:**
1. Read the original's `RELATIVE_PATH` and `VOLUME_NAME` so the copy stays in the same album and volume. Fall back to `Pictures/Galeria/` if the insert fails (for example, a non-standard dir).
2. `insert(getContentUri(volume), values{DISPLAY_NAME="<orig>_edit_<ts>.jpg", MIME_TYPE="image/jpeg", RELATIVE_PATH=orig, DATE_TAKEN=now (or orig), IS_PENDING=1})`.
3. `openOutputStream(uri).use { bmp.compress(JPEG, 95, it) }`. Use PNG or WebP only when the source was PNG.
4. `update(uri, IS_PENDING=0)`. On failure, `delete(uri)`.
5. Optionally copy selected EXIF tags (DateTimeOriginal, GPS) via `ExifInterface(resolver.openFileDescriptor(uri,"rw"))` and set `ORIENTATION_NORMAL`, because the pixels are already rotated.

---

## 7. Dependencies (compatible with AGP 8.5.2 / Kotlin 2.0.20 / compileSdk 34)
Newer AndroidX lines (activity 1.10, lifecycle 2.9, core 1.15+, navigation 2.9) **require compileSdk 35**. Stay on these:

| Artifact | Version |
|---|---|
| Kotlin + `org.jetbrains.kotlin.plugin.compose` | 2.0.20 (the Compose compiler plugin is required with Kotlin 2.x; drop `composeOptions.kotlinCompilerExtensionVersion`) |
| `androidx.compose:compose-bom` | **2024.09.03** (Compose 1.7.x, Material3 1.3.0) |
| `androidx.compose.material:material-icons-extended` | (from BOM). Large, so enable R8 minify in release |
| `androidx.activity:activity-compose` | 1.9.2 |
| `androidx.navigation:navigation-compose` | 2.8.1 (type-safe routes available, but string routes match the plan contract) |
| `androidx.lifecycle:lifecycle-runtime-compose` / `lifecycle-viewmodel-compose` | 2.8.6 |
| `androidx.core:core-ktx` | 1.13.1 |
| `io.coil-kt:coil-compose` | 2.7.0 (plus `io.coil-kt:coil-gif` only if GIFs are needed) |
| `androidx.exifinterface:exifinterface` | 1.3.7 |
| `androidx.datastore:datastore-preferences` | 1.1.1 (column count, pending albums, settings) |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | 1.8.1 |
| Zoomable viewer (optional) | `net.engawapg.lib:zoomable` 1.6.x (pure Compose), or write `detectTransformGestures` by hand |
| Testing | `junit:junit` 4.13.2, `androidx.test.ext:junit` 1.2.1, `kotlinx-coroutines-test` 1.8.1 |

Accompanist is **not needed**: system UI and permissions are covered by `enableEdgeToEdge`, `WindowInsetsControllerCompat` and the Activity Result APIs, and the pager is `HorizontalPager` in Compose foundation. No native libraries are needed.

Coil notes: use `AsyncImage(model = ImageRequest.Builder(ctx).data(uri).size(cellPx).crossfade(false).build())` in grids, and set a memory cache of about 25% plus a disk cache in a custom `ImageLoader` (`ImageLoaderFactory` on the Application). Passing an explicit size keeps 108 MP files from decoding at full size.

---

## Key decisions (summary)
- Device: **moto g77** (real, 2026). 6.78" 1272x2772 AMOLED, 120 Hz, Android 16, 8 GB RAM. microSD support is uncertain, so SD handling must be dynamic.
- Layout: compact width, about **412–485 dp**. Grid default **4 cols**, pinch steps **2/3/4/6/8**. Albums use **2 cols**. Edge-to-edge and dark mode follow the system.
- SD detection: `MediaStore.getExternalVolumeNames` + the `VOLUME_NAME` column (≠ `external_primary` means SD), confirmed by `StorageManager.storageVolumes[].isRemovable`.
- Albums: `RELATIVE_PATH = Pictures/<Name>/`. Empty albums are kept locally in DataStore. Move uses `createWriteRequest` (API 30+) or `RecoverableSecurityException` (API 29). Delete goes to trash via `createTrashRequest`. `MANAGE_MEDIA` is an optional way to skip the dialogs.
