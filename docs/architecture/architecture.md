# StatusHD Architecture

StatusHD follows modern Android architectural principles, utilizing Jetpack Compose for the declarative user interface, Unidirectional Data Flow (UDF) via `StateFlow` and `ViewModel`s, and Android system framework boundaries for storage and background execution.

---

## High-Level Data Flow

```mermaid
flowchart TD
    UI[Jetpack Compose UI]
    VM[ViewModels]
    PHOTO[PhotoProcessor]
    BATCH[BatchPhotoRunner]
    WORK[WorkManager / VideoWorker]
    MEDIA[MediaStore]
    PREFS[DataStore]
    SAF[Storage Access Framework]

    UI --> VM
    VM --> PHOTO
    VM --> BATCH
    VM --> WORK
    PHOTO --> MEDIA
    BATCH --> MEDIA
    WORK --> MEDIA
    VM --> PREFS
    UI --> SAF
```

---

## Core Architecture Components

### 1. Presentation Layer (Jetpack Compose UI)
- **`StatusHdApp` & Flow Deck Navigation:** Top-level composable managing screen transitions between **Video Preparation**, **Photo Preparation**, and **Saved Status Browser**.
- **`FlowDeckHeader` & Navigation Controls:** Adaptive top app bar displaying status indicators, theme controls (`ThemeModeOrb`), Recent Creations ribbon entry, and creator credit.
- **Theme System:** Adaptive Material 3 theme supporting System, Light, and Dark appearance modes with custom color palettes and typography (`ui/theme`).

### 2. View Models & UI State Management
- **`VideoViewModel`:** Manages video selection, quality mode selection (`FULL_HD`, `HD_LONGER`), storage preflight checks, WorkManager job enqueuing, progress tracking, and sharing intents.
- **`PhotoViewModel`:** Manages single photo preparation, output mode configuration (`STATUS_HD`, `SMALLER_FILE`), aspect-ratio preserving scaling, and MediaStore publishing.
- **`BatchPhotoViewModel`:** Manages multi-photo queue processing, concurrency controls, item state reduction, typed retry policies, and "Stop after current" execution controls.
- **`SavedStatusViewModel`:** Manages SAF folder permissions, status digest caching, and user-authorized folder media browsing.
- **`RecentCreationsViewModel`:** Manages bounded local history of prepared output media.

### 3. Processing Engine & Background Workers
- **`PhotoProcessor` & `AndroidPhotoPreparer`:** Performs in-memory and streaming bitmap transformations, quality compression, EXIF stripping for privacy, and MediaStore publication.
- **`BatchPhotoRunner`:** Handles sequential or bounded-concurrent queue execution for multi-photo jobs with progress reporting and cancellation safety.
- **`VideoWorker` & `VideoProcessor`:** Runs transcode and video segmentation tasks inside a foreground `CoroutineWorker` powered by FFmpeg. Operates under `FOREGROUND_SERVICE_TYPE_DATA_SYNC` (API 29–34) or `FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING` (API 35+).
- **`StoragePreflight`:** Estimates required internal temporary cache space and shared storage capacity before starting heavy processing jobs to avoid out-of-space failures.

### 4. Storage & System Framework Boundaries
- **MediaStore Publication:** App-prepared output files are safely published to `Movies/HDStatus` and `Pictures/HDStatus` using MediaStore `IS_PENDING` flags.
- **Storage Access Framework (SAF):** Used for user-selected folder authorization without requiring broad `READ_EXTERNAL_STORAGE` or `MANAGE_EXTERNAL_STORAGE` permissions.
- **DataStore Preferences:** Used for persistent user settings including theme preference, last-used options, and bounded Recent Creations metadata (capped at 75 entries).

---

## State Flow & Lifecycle Integration

1. **User Interaction:** The user selects media via system Photo Pickers or SAF folder trees.
2. **Preflight Check:** `StoragePreflight` evaluates available internal cache and shared storage against estimated output sizes.
3. **Execution:** Single photo jobs run asynchronously via Kotlin Coroutines on `Dispatchers.Default`/`Dispatchers.IO`. Heavy video jobs run inside WorkManager's `VideoWorker` with foreground notification support.
4. **Publication & Persistence:** Processed files are committed to MediaStore, temporary cache files are cleaned up, and metadata is indexed into `RecentCreationsRepository`.
5. **UI Update:** `StateFlow` emits updated state to Compose UI, displaying completion cards, part metadata, and share triggers.
