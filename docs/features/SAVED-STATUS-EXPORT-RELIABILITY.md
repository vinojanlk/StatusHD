# Saved Status Gallery Export Reliability

## 1. Original Export Reliability Concerns

Saving discovered WhatsApp statuses from the **Saved** tab (`Save to Gallery`) previously lacked automated unit and instrumentation coverage and exhibited reliability gaps around MediaStore publishing, duplicate prevention, partial-output cleanup, ViewModel state concurrency, and failure UI feedback:

- Unknown or non-canonical photo MIME types could receive a `.mp4` filename extension while targeting the `MediaStore.Images` collection.
- Zero-byte status inputs were not rejected prior to inserting pending `MediaStore` rows.
- Deleted Gallery exports left dead URIs first in the persisted SHA-256 digest ledger, breaking subsequent duplicate detection and creating duplicate Gallery files on every repeated tap.
- Concurrent `SavedStatusViewModel` state transitions could race between background folder refreshes and active export state, or allow rapid duplicate Save triggers before `isSaving` became `true`.
- Export failure messages rendered using primary (success) styling without distinguishing error state in [`StatusDetailDialog`](../../app/src/main/java/com/techwin/statushd/ui/saved/SavedStatusScreenContent.kt).

## 2. Confirmed Code Defects

1. **MIME/extension fallback bug in [`SavedStatusRepository`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusRepository.kt)**:
   - Extension selection previously fell back to `"mp4"` for any MIME type other than `image/jpeg`, `image/png`, `image/webp`, or `image/heic`/`image/heif`, mislabeling generic or alias photo MIMEs (`image/jpg`, `image/gif`, `application/octet-stream`) when exporting `StatusMediaType.PHOTO` items.
2. **Missing zero-byte guard & incomplete size readability check**:
   - Empty `0`-byte streams were not rejected before creating a `MediaStore` pending row.
   - `isExistingOutputReadable` checked only `AssetFileDescriptor.length`, which can return `AssetFileDescriptor.UNKNOWN_LENGTH` (`-1`), without falling back to `parcelFileDescriptor.statSize`.
3. **Append-only ledger shadowing in [`SavedStatusDigestStore`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusDigestStore.kt)**:
   - `saveDigestRecord` appended `;entry` without removing prior entries for the same `sha256`, while `getDigestRecord` returned the first match. Once a previously exported Gallery file was deleted externally and re-exported, the stale URI remained first forever, causing every subsequent Save tap to fail readability and create another duplicate file.
4. **Pending-row cleanup & cancellation gaps**:
   - Pending `MediaStore` row deletion on error or coroutine cancellation was not isolated inside `withContext(NonCancellable)`, and no `Mutex` serialized concurrent export requests.
5. **ViewModel `_uiState` race & double-trigger window in [`SavedStatusViewModel`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusViewModel.kt)**:
   - Non-atomic `_uiState.value = state.copy(...)` updates allowed `refreshItems()` (`onDestinationActivated()` / `onForegroundReturned()`) to clobber `selectedItem`, `savedUri`, or `savedMessage`.
   - `isSaving = true` was written inside `viewModelScope.launch(Dispatchers.IO)` rather than atomically under a lock before launching, and `saveSelectedItem()` lacked a `savedUri != null` guard.
6. **Misleading error presentation in [`SavedStatusUiState`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusUiState.kt) & [`SavedStatusScreenContent`](../../app/src/main/java/com/techwin/statushd/ui/saved/SavedStatusScreenContent.kt)**:
   - Export failures rendered in `MaterialTheme.colorScheme.primary` alongside a generic message without `isSaveError` differentiation.

## 3. MediaStore Export Architecture

- Extracted a pure-Kotlin export engine [`SavedStatusExportEngine`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusRepository.kt) backed by [`SavedExportGateway`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusRepository.kt) (`AndroidSavedExportGateway` in production) and [`SavedDigestLedger`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusDigestStore.kt), while preserving the public `SavedStatusRepository.saveStatusItem(item)` contract.
- [`SavedStatusExportEngine.resolveExportTarget`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusRepository.kt) normalizes MIME types and filename extensions strictly per `StatusMediaType`:
  - **Photos** -> `MediaStore.Images.Media.EXTERNAL_CONTENT_URI`, `RELATIVE_PATH = Pictures/StatusHD/Saved Status`, supporting `image/jpeg` (`image/jpg` normalized to `image/jpeg`, `.jpg`), `image/png` (`.png`), `image/webp` (`.webp`), `image/heic` (`image/heif` normalized to `image/heic`, `.heic`), `image/gif` (`.gif`), with safe fallback `image/jpeg` / `.jpg`.
  - **Videos** -> `MediaStore.Video.Media.EXTERNAL_CONTENT_URI`, `RELATIVE_PATH = Movies/StatusHD/Saved Status`, supporting `video/mp4` (`.mp4`), `video/3gpp` (`.3gp`), `video/webm` (`.webm`), `video/x-matroska` (`.mkv`), `video/quicktime` (`.mov`), with safe fallback `video/mp4` / `.mp4`.
- Export flow opens read-only streams (`openInputStream`) from the SAF source URI, computes SHA-256 and `sourceByteCount`, inserts a `MediaStore` row with `IS_PENDING = 1`, copies bytes to the `MediaStore` output stream, verifies `copiedBytes == sourceByteCount`, updates `IS_PENDING = 0` (`publishPending`, verifying `updated == 1`), and leaves original SAF media completely untouched.

## 4. SHA-256 Duplicate Detection & Digest Ledger Corrections

- `SavedStatusExportEngine` serializes exports with `saveMutex: Mutex` and computes the SHA-256 digest of the source bytes before creating any `MediaStore` row.
- If a digest record exists:
  - [`AndroidSavedExportGateway.isExistingOutputReadable`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusRepository.kt) opens the recorded output URI and verifies `actualSize == expectedSize` (using `afd.length` with fallback to `afd.parcelFileDescriptor.statSize` when `length < 0`).
  - If readable, export throws `AlreadySavedRecordException` -> `AlreadySavedException(savedUri)`, surfacing `"Already saved to Gallery"` without creating a duplicate file.
  - If no longer readable (e.g., deleted externally by the user), [`SavedStatusDigestStore.removeDigestRecord`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusDigestStore.kt) prunes the stale record so a clean re-export succeeds.
- [`SavedStatusDigestStore.saveDigestRecord`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusDigestStore.kt) now **upserts** by `sha256` (filtering out prior entries for the same hash before appending) and strips `;` / `|` delimiters from persisted fields.

## 5. Failure Cleanup Behavior

- Empty `0`-byte sources and missing initial source streams fail before any `MediaStore` insert occurs.
- Any failure or `CancellationException` after `insertPending` (missing/unopenable reopen stream, `openOutputStream` returning `null`, interrupted copy, copied byte count mismatch, or `publishPending` returning `updated != 1`) executes `gateway.deletePending(orphanUri)` inside `withContext(NonCancellable)` so partial `IS_PENDING = 1` rows are never orphaned and no digest record is written.
- `CancellationException` is rethrown cleanly after cleanup without being swallowed or logged as an application error.

## 6. ViewModel Synchronization & Error Feedback

- [`SavedStatusViewModel`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusViewModel.kt) now updates `FolderLoaded` atomically via `_uiState.update { ... }` across `refreshItems`, `selectItem`, `saveSelectedItem`, `confirmConsent`, `dismissConsentDialog`, and `clearSavedMessage`.
- `saveSelectedItem()` synchronizes on `saveTriggerLock`, enforces `currentSaveJob?.isActive == true || state.isSaving` and `state.savedUri != null`, and sets `isSaving = true` atomically prior to launching on `Dispatchers.IO`.
- Added `isSaveError: Boolean = false` to [`SavedStatusUiState.FolderLoaded`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusUiState.kt). Export failures populate a descriptive error message (`"Failed to save media item: ..."`) and render in `MaterialTheme.colorScheme.error` inside [`StatusDetailDialog`](../../app/src/main/java/com/techwin/statushd/ui/saved/SavedStatusScreenContent.kt).

## 7. Automated Tests

- **JVM unit tests ([`SavedStatusExportTest`](../../app/src/test/java/com/techwin/statushd/SavedStatusExportTest.kt) — 9 tests)**:
  - Complete JPEG, MP4, and HEIC / generic-MIME target resolution and byte-for-byte export with original source preservation.
  - Missing input stream and failed reopen pending-row cleanup.
  - Zero-byte input rejection before `MediaStore` insert.
  - Copy interruption and byte-count mismatch pending-row cleanup.
  - `MediaStore` insert `null`, `openOutputStream` `null`, and `IS_PENDING` publish (`updated == 0`) cleanup.
  - Repeated save duplicate prevention and deleted-output re-export ledger upsert.
- **Emulator instrumentation tests ([`SavedStatusExportInstrumentedTest`](../../app/src/androidTest/java/com/techwin/statushd/SavedStatusExportInstrumentedTest.kt) — 6 tests)**:
  - Real `MediaStore` JPEG, MP4, and HEIC exports (`IS_PENDING = 0`, `Pictures/StatusHD/Saved Status/`, `Movies/StatusHD/Saved Status/`, byte verification, original synthetic file preservation).
  - Duplicate-save prevention and clean re-export after Gallery deletion in real `MediaStore`.
  - Missing source stream failure without orphaned rows.
  - Compose `StatusDetailDialog` privacy consent -> Gallery save -> `"Saved to Gallery!"` + `"Share"` + repeated trigger deduplication.
  - Compose `StatusDetailDialog` failed export setting `isSaveError = true` and showing failure feedback.
  - Activity restart persistence verifying DataStore consent and SHA-256 digest ledger prevent duplicate export after `MainActivity` relaunch.

## 8. Emulator Verification

Verified on Android Virtual Device **`Medium_Phone_API_37.0`** (`emulator-5554`, API 37) using synthetic JPEG, MP4, and HEIC fixtures served via `FileProvider`:

- **418 / 418** JVM unit tests passed (`:app:testDebugUnitTest`) and `:app:assembleDebug` built cleanly with 0 Kotlin warnings.
- **24 / 24** focused emulator instrumentation tests passed on `Medium_Phone_API_37.0`:
  - `SavedStatusExportInstrumentedTest`: **6 / 6 passed**
  - `SavedFolderConnectionInstrumentedTest`: **18 / 18 passed**

## 9. Remaining Limitations

- **Physical HONOR-specific export verification is outside the scope of this release.** Emulator tests verify standard Android `MediaStore`, `DataStore`, and Jetpack Compose behavior on `Medium_Phone_API_37.0` and do **not** establish HONOR MagicOS-specific compatibility.
- Exporting hashes the source stream before copying (two sequential `openInputStream` reads), which requires the backing SAF document provider to allow opening the source URI twice.
- In [`SavedStatusViewModel`](../../app/src/main/java/com/techwin/statushd/feature/status/SavedStatusViewModel.kt), if a user dismisses the detail dialog mid-export and opens a different item before the prior background write completes, the finishing coroutine updates `savedUri` on the current `FolderLoaded` state regardless of item change (an edge case avoided in normal UX while `isSaving` is active).
