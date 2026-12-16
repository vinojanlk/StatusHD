# Saved Status Compatibility (HONOR / Android 14) and Refresh UX

## 1. Original HONOR Failure

On HONOR Android 14 (MagicOS 8.0), selecting a folder in the **Saved** tab via Storage Access Framework (`OpenDocumentTree`) frequently resulted in `"No status media found"` or broken/missing video thumbnails:

- Users could grant access to `Android/media` (or a WhatsApp parent folder) when the system document picker prevented or discouraged selecting the hidden `.Statuses` folder directly, yet the scanner returned 0 items.
- When `.Statuses` was accessible, valid photos and videos could still be silently skipped due to null SAF size columns, strict `MediaMetadataRetriever` checks, or missing MIME/extension classification.
- Video status tiles rendered blank or failed thumbnails in the grid and preview dialog.
- Once connected, the Saved Status screen rendered two separate Refresh controls (a small icon button in the connection row and a large primary button in the header card).

## 2. Root Causes

1. **Flat SAF traversal only**: [`StatusFolderRepository`](../../app/src/main/java/com/techwin/statushd/feature/status/StatusFolderRepository.kt) previously listed only direct children of the selected `treeUri` root, so choosing `Android/media`, `com.whatsapp`, or `com.whatsapp.w4b` missed nested `.Statuses` folders.
2. **Rigid SAF metadata assumptions**: Document providers on OEM builds (including MagicOS / Android 14) may return `null` for `COLUMN_SIZE`, empty/generic MIME types such as `application/octet-stream`, or fail `MediaMetadataRetriever` metadata extraction on certain SAF URIs; the previous code dropped files on `size <= 0L` (defaulting `null` to `0L`) and discarded videos if `durationMs <= 0L` or dimensions were `0`.
3. **HEIC and header-only classification gaps**: `ftyp` header detection only mapped to MP4 video without checking HEIC/HEIF brands (`heic`, `heix`, `hevc`, `hevx`, `mif1`, `msf1`), and classification did not check provider MIME types or filename extensions before opening a stream header.
4. **No initial SAF picker location hint**: `OpenDocumentTree` was launched with `null`, leaving users to navigate manually into `Android/media`.
5. **Missing Coil video decoder**: `io.coil-kt:coil-compose` was configured without `coil-video` / `VideoFrameDecoder.Factory()`, so Coil could not decode frames from `content://` video status URIs.
6. **Duplicate Refresh controls**: Both [`SavedConnectedBar`](../../app/src/main/java/com/techwin/statushd/ui/components/SavedFolderPortal.kt) and [`FlowDeckHeader`](../../app/src/main/java/com/techwin/statushd/ui/components/FlowDeckHeader.kt) exposed Refresh triggers in the `FolderLoaded` state.

## 3. Reference APK Investigation

Public Android SAF status-browser patterns reviewed during investigation confirmed standard compatibility practices on Android 11–14 OEM builds:

- Provide an `DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Android/media")` initial URI hint to `OpenDocumentTree` on Android 11+ (gracefully falling back when unsupported).
- Support both direct `.Statuses` selection and parent-directory selection (`Android/media`, `com.whatsapp`, `com.whatsapp.w4b`) via bounded recursive traversal into WhatsApp and WhatsApp Business `.Statuses` paths.
- Classify media via MIME type, filename extension fallback, and magic-byte header validation while tolerating `null` SAF `COLUMN_SIZE` values and non-fatal video metadata failures.
- Register Coil's `VideoFrameDecoder` at the `Application` `ImageLoaderFactory` level for video grid thumbnails.

## 4. SAF Architecture Improvements

- **Initial SAF navigation hint**: Added [`SavedStatusViewModel.buildInitialStatusFolderUri`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusViewModel.kt) returning `primary:Android/media` on Android 11+ (`primary:` on API 26–29, `null` below API 26), wired into [`SavedStatusScreenContent`](../../app/src/main/java/com/techwin/statushd/ui/saved/SavedStatusScreenContent.kt) and [`SavedStatusScreen`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusScreen.kt).
- **Bounded WhatsApp & WhatsApp Business discovery**: Added [`StatusTreeSource`](../../app/src/main/java/com/techwin/statushd/feature/status/StatusFolderRepository.kt) abstraction (`AndroidStatusTreeSource` in production) and recursive `.Statuses` discovery (`MAX_TRAVERSAL_DEPTH = 6`) restricted to known WhatsApp path segments (`android`, `media`, `com.whatsapp`, `com.whatsapp.w4b`, `whatsapp`, `whatsapp business`), skipping unrelated app directories and duplicate `documentId`s.
- **Preserved SAF access validation**: Persisted read URI permission checks (`takePersistablePermission` / `hasPersistedReadPermission`), safe display name sanitization (`isSafeFolderName`), and `PermissionLost` recovery flows remain intact.

## 5. Media Detection Improvements

- **Nullable file size handling**: [`TreeChildEntry`](../../app/src/main/java/com/techwin/statushd/feature/status/StatusFolderRepository.kt) preserves `size: Long?`; files are skipped only when `size != null && size <= 0L`, allowing entries with provider-omitted sizes (`null`) to load.
- **Layered classification**: [`StatusSignatureValidator.classifyByMimeOrExtension`](../../app/src/main/java/com/techwin/statushd/feature/status/StatusSignatureValidator.kt) inspects normalized `image/*` / `video/*` MIME types and filename extensions (`jpg`, `jpeg`, `png`, `webp`, `heic`, `heif`, `mp4`) before falling back to 32-byte header signature inspection.
- **HEIC/HEIF support**: Added [`StatusSignatureValidator.isHeic`](../../app/src/main/java/com/techwin/statushd/feature/status/StatusSignatureValidator.kt) for `ftyp` brands (`heic`, `heix`, `hevc`, `hevx`, `mif1`, `msf1`) so HEIC photos are classified as `StatusMediaType.PHOTO` (`image/heic`) instead of MP4 videos, and [`SavedStatusRepository`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusRepository.kt) maps `heic`/`heif` MIME types to `.heic` when exporting.
- **Resilient video metadata**: Video items are kept even if `MediaMetadataRetriever` returns `null` or `0` dimensions/duration, defaulting duration/dimensions to `0` instead of dropping playable items.

## 6. Video Thumbnail Support

- Added `io.coil-kt:coil-video:2.6.0` in [`app/build.gradle.kts`](../../app/build.gradle.kts).
- Added [`StatusHdApplication`](../../app/src/main/java/com/techwin/statushd/StatusHdApplication.kt) implementing Coil `ImageLoaderFactory` with `VideoFrameDecoder.Factory()`, registered via `android:name=".StatusHdApplication"` in [`AndroidManifest.xml`](../../app/src/main/AndroidManifest.xml).
- Added `onError` / `onSuccess` fallback icons (`Icons.Default.PlayCircle` / `Icons.Default.Image` in grid tiles and `Icons.Default.BrokenImage` in photo preview) in [`SavedStatusScreenContent`](../../app/src/main/java/com/techwin/statushd/ui/saved/SavedStatusScreenContent.kt).

## 7. Refresh UI Cleanup

- Removed the small green Refresh `IconButton` (`contentDescription = "Refresh folder"`) and inline spinner from [`SavedConnectedBar`](../../app/src/main/java/com/techwin/statushd/ui/components/SavedFolderPortal.kt), along with unused `isRefreshing` and `onRefresh` parameters.
- Retained the `Folder connected` status row, status item count, and right-aligned three-dot menu (`More options` -> `Change folder`, `Folder details`, `Disconnect folder`).
- Retained the single large white `Refresh` button inside [`FlowDeckHeader`](../../app/src/main/java/com/techwin/statushd/ui/components/FlowDeckHeader.kt) (and empty-state `Refresh` when 0 items are present), backed by `viewModel.refreshItems(isUserInitiated = true)` and guarded against duplicate taps while `state.isRefreshing` is `true` in [`SavedFolderLoadedContent`](../../app/src/main/java/com/techwin/statushd/ui/saved/SavedStatusScreenContent.kt).

## 8. Files Changed

- `app/build.gradle.kts` — add `coil-video:2.6.0` dependency (temporary test `applicationIdSuffix` removed for production `com.techwin.statushd`).
- `app/src/main/AndroidManifest.xml` — register `.StatusHdApplication`.
- `app/src/main/java/com/techwin/statushd/StatusHdApplication.kt` — configure Coil `ImageLoader` with `VideoFrameDecoder.Factory()`.
- `app/src/main/java/com/techwin/statushd/feature/status/StatusFolderRepository.kt` — `StatusTreeSource` seam, bounded recursive `.Statuses` discovery (WhatsApp & WhatsApp Business), nullable `size`, MIME/extension/header classification, resilient video metadata.
- `app/src/main/java/com/techwin/statushd/feature/status/StatusSignatureValidator.kt` — HEIC brand detection and `classifyByMimeOrExtension`.
- `app/src/main/java/com/techwin/statushd/feature/status/SavedStatusRepository.kt` — `.heic` output extension support for Gallery export.
- `app/src/main/java/com/techwin/statushd/feature/status/SavedStatusViewModel.kt` — `buildInitialStatusFolderUri()` SAF location hint.
- `app/src/main/java/com/techwin/statushd/feature/status/SavedStatusScreen.kt` — pass `buildInitialStatusFolderUri()` to document tree launcher.
- `app/src/main/java/com/techwin/statushd/ui/components/SavedFolderPortal.kt` — remove duplicate small Refresh icon from `SavedConnectedBar`.
- `app/src/main/java/com/techwin/statushd/ui/saved/SavedStatusScreenContent.kt` — `buildInitialStatusFolderUri()`, extracted `SavedFolderLoadedContent` with duplicate-tap refresh guard, thumbnail/preview error fallbacks.
- `app/src/test/java/com/techwin/statushd/StatusFolderRepositoryTest.kt` — JVM unit tests for direct/recursive discovery, WhatsApp Business, nullable sizes, HEIC detection, metadata fallback, and SAF hint.
- `app/src/androidTest/java/com/techwin/statushd/SavedFolderConnectionInstrumentedTest.kt` — updated compact row assertion and added tests for single Refresh action, refresh-in-progress disabling, count updates, overflow menu/grid, and Light/Dark + fontScale 1.3 + portrait/landscape bounds.
- `app/src/androidTest/java/com/techwin/statushd/FlowDeckInstrumentedTest.kt` — updated `test18_savedConnected_showsCompactBarHeaderAndEmptyState` to verify absence of `"Refresh folder"` icon.
- `docs/features/STATUS-SAVER-HONOR-COMPATIBILITY.md` — this feature note.

## 9. Automated Test Evidence

- **Kotlin compilation**: `:app:compileDebugKotlin --warning-mode all` passed with 0 warnings.
- **Status Saver JVM unit tests**: 17/17 passed (`StatusFolderRepositoryTest`, `StatusSignatureValidatorTest`, `SavedStatusLogicTest`), plus `FlowDeckPolicyTest` (8/8 passed).
- **Saved Folder instrumentation tests** (`Medium_Phone_API_37.0` emulator): 18/18 passed in `SavedFolderConnectionInstrumentedTest`.
- **FlowDeck Saved instrumentation tests** (`Medium_Phone_API_37.0` emulator): 4/4 passed (`test03`, `test18`, `test19`, `test20` in `FlowDeckInstrumentedTest`).

## 10. HONOR Verification

Verified manually on physical device:

- **Device**: HONOR ALT-LX2
- **OS**: Android 14 (API 34) / MagicOS 8.0
- **Observed results**:
  - 37 WhatsApp statuses successfully discovered.
  - Both photo and video thumbnails displayed in the Saved Status grid.

## 11. Remaining Limitations

- **Save to Gallery on HONOR ALT-LX2**: Manual end-to-end Save to Gallery export verification on HONOR ALT-LX2 has not yet been confirmed after these changes.
- **Persisted URI permission across reboot/relaunch on HONOR ALT-LX2**: Real-device SAF permission persistence across app restart/process death on MagicOS 8.0 has not yet been confirmed.
- **WhatsApp Business real-device verification**: WhatsApp Business (`com.whatsapp.w4b`) discovery is verified by unit tests (`StatusFolderRepositoryTest`); real-device verification with an active WhatsApp Business installation remains pending.
- **OEM document provider edge cases**: SAF visibility under `Android/media` still depends on user folder selection and OEM `ExternalStorageProvider` behavior.
