<p align="center">
  <img src="docs/images/statushd-hero.png"
       width="100%"
       alt="StatusHD private on-device media preparation for Android">
</p>

<h1 align="center">StatusHD</h1>

<p align="center">
  <strong>Private, on-device photo and video preparation for Android.</strong>
</p>

<p align="center">
  Prepare cleaner, correctly sized, share-ready media while keeping processing on the device.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android">
  <img src="https://img.shields.io/badge/Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose">
  <img src="https://img.shields.io/badge/Material%203-6750A4?style=flat-square&logo=materialdesign&logoColor=white" alt="Material 3">
  <img src="https://img.shields.io/badge/minSdk-29-1F6FEB?style=flat-square" alt="minSdk 29">
  <a href="LICENSE-REVIEW.md">
    <img src="https://img.shields.io/badge/License-under%20review-B26A00?style=flat-square"
         alt="Native dependency licensing under review">
  </a>
  
  <img src="https://img.shields.io/badge/JVM%20Tests-198%20passed-2E7D32?style=flat-square" alt="198 JVM tests passed">
  <img src="https://img.shields.io/badge/Instrumentation-134%20passed-2E7D32?style=flat-square" alt="134 instrumentation tests passed">
  <a href="https://github.com/vinojanlk/StatusHD/releases/tag/v0.1.0-alpha.1"><img src="https://img.shields.io/badge/Release-v0.1.0--alpha.1%20(Alpha)-B26A00?style=flat-square" alt="Alpha release v0.1.0-alpha.1"></a>
</p>

<p align="center">
  <a href="https://github.com/vinojanlk/StatusHD/releases/download/v0.1.0-alpha.1/StatusHD-v0.1.0-alpha.1.apk"><strong>Download alpha APK</strong></a>
  &nbsp;&middot;&nbsp;
  <a href="https://github.com/vinojanlk/StatusHD/releases/tag/v0.1.0-alpha.1">View release notes</a>
  &nbsp;&middot;&nbsp;
  <a href="docs/architecture/architecture.md">Explore architecture</a>
  &nbsp;&middot;&nbsp;
  <a href="https://github.com/vinojanlk/StatusHD/issues">Report an issue</a>
</p>

> StatusHD v0.1.0-alpha.1 is an early public build. Physical-device validation across Android OEMs remains in progress.

---

## Why StatusHD

Messaging platforms often re-encode oversized photos and long videos unpredictably. StatusHD gives you control over preparation before sharing:

- **Dimensions & aspect ratio:** Scales oversized media to status-friendly targets while preserving original proportions.
- **No-upscale policy:** Smaller images and clips are never artificially enlarged.
- **Quality modes:** Explicit choices for detail preservation or smaller file sizes for both video and JPEG photos.
- **Video segmentation:** Splits longer videos into ordered 30-second or 60-second parts ready for manual sharing.
- **Storage readiness:** Evaluates internal cache and shared storage space before heavy jobs start.
- **Organized MediaStore outputs:** Publishes shareable copies to `Movies/HDStatus` and `Pictures/HDStatus` while leaving source files untouched.

StatusHD prepares a cleaner and more predictable source before the receiving platform applies its own delivery rules. Receiving platforms may still apply their own processing.

---

## Product showcase

<p align="center">
  <img src="docs/images/flow-deck-video.png" width="31%" alt="StatusHD Video Flow Deck screen showing Full HD Detail and HD Longer output modes">
  <img src="docs/images/flow-deck-photo.png" width="31%" alt="StatusHD Photo Flow Deck screen showing quality options and multi-photo batch entry">
  <img src="docs/images/saved-folder-connection.png" width="31%" alt="StatusHD Saved folder screen illustrating Storage Access Framework folder authorization">
</p>

<p align="center">
  <em>Flow Deck workspaces for Video, Photo, and user-authorized Saved folder access.</em>
</p>

<p align="center">
  <img src="docs/images/pixel-laundry.png" width="31%" alt="Pixel Laundry video preparation progress artwork in StatusHD">
  <img src="docs/images/recent-creations.png" width="31%" alt="Recent Creations history showing locally prepared media outputs">
  <img src="docs/images/dark-theme.png" width="31%" alt="StatusHD Dark theme appearance across Flow Deck components">
</p>

<p align="center">
  <em>Pixel Laundry progress view, bounded Recent Creations history, and adaptive Dark theme.</em>
</p>

---

## What StatusHD prepares

### Video

- **Full HD Detail** (1080p, up to 30-second parts) and **HD Longer** (720p, up to 60-second parts) modes
- Ordered multi-part video segmentation for longer clips
- Android Sharesheet support for single or multiple prepared parts
- Foreground `WorkManager` processing with real progress updates
- **Pixel Laundry** processing artwork tied directly to actual completion state
- Storage preflight checks before encoding begins

### Photo

- **Status HD** (quality 90) and **Smaller File** (quality 80) JPEG output modes
- Aspect-ratio preservation with a strict no-upscale policy
- Single-photo preparation with a persistent ready summary
- **Batch Photo** queue (2 to 10 photos) with live per-item progress
- **Stop after current** graceful cancellation and typed retry handling for failed items

### Private workflow

- Local, on-device processing only
- Android system photo and video pickers for source selection
- Saved-folder authorization through the Storage Access Framework (SAF)
- No cloud account, no analytics, and no broad storage permissions
- Clean `MediaStore` publication under `Pictures/StatusHD` and `Movies/HDStatus`

### Interface

- **Flow Deck** motion-led navigation across Video, Photo, and Saved destinations
- **Ready Media Dock** displaying live estimates, file summary, and primary preparation action
- **System, Light, and Dark** theme switching
- **Recent Creations** ribbon and history list
- Accessibility-focused 48dp+ touch targets and font scale `1.3` layout support
- Portrait and landscape layouts across phone and expanded widths
- Adaptive launcher icon and themed monochrome icon

---

## Privacy by design

StatusHD is built around minimal data access:

- **Local execution:** Selected photos and videos are processed strictly on your device.
- **No cloud or tracking:** StatusHD has no cloud backend, no user accounts, no telemetry, and no analytics SDKs.
- **System pickers:** Source photos and videos are read through Android system media pickers without requesting broad storage access (`READ_EXTERNAL_STORAGE` or `MANAGE_EXTERNAL_STORAGE`).
- **Scoped Saved folder access:** Browsing a status folder uses Android's Storage Access Framework (SAF), granting read access only to the folder you explicitly choose.
- **Output-only history:** Recent Creations stores bounded local metadata for published outputs only—source URIs are never persisted, and EXIF location/camera metadata is omitted from prepared photo copies.
- **Non-destructive history controls:** Removing an item or clearing Recent Creations never deletes your saved Gallery files.

For reporting privacy or security concerns, see [SECURITY.md](SECURITY.md).

---

## Recent Creations

Recent Creations gives quick access to media you have prepared with StatusHD:

- Records **successful published outputs only**
- Capped at **75 entries**, ordered **newest first**
- Automatically **deduplicates** by output URI across retries
- Supports **Open** and **Share** actions directly from the list
- Reconciles availability and clearly flags items that were moved or deleted externally
- Lets you **Remove from history** or **Clear list** while keeping all Gallery files intact

---

## Technology and architecture

| Area | Stack |
| --- | --- |
| Language | Kotlin (`2.2.10`) |
| UI | Jetpack Compose + Material 3 |
| State management | `ViewModel` + `StateFlow` (UDF) |
| Background work | `WorkManager` (`VideoWorker` foreground `CoroutineWorker`) |
| Storage | `MediaStore`, `DataStore` Preferences, Storage Access Framework (SAF) |
| Media processing | Android media APIs & FFmpeg integration (`ffmpeg-kit-min-gpl`) |
| Build system | Gradle Kotlin DSL (AGP `9.5.0`, Gradle `9.6.0`) |
| Java toolchain | JDK 17 |
| Minimum Android | API 29 (Android 10) |

For component boundaries, foreground service types, and state-flow diagrams, read [docs/architecture/architecture.md](docs/architecture/architecture.md).

---

## Quality assurance

Verified at the Flow Deck UI checkpoint:

- **198 JVM unit tests passed**
- **134 Android instrumentation tests passed**
- **0 failures, 0 errors, 0 skipped tests**
- **0 compiler warnings** (`--warning-mode all`)
- Tested on the **Medium Phone API 37 emulator**

Test coverage spans MediaStore photo publication, Batch Photo queue execution, stop and typed retry flows, Activity recreation and orientation changes, storage preflight checks, Light/Dark theme tokens, Pixel Laundry progress artwork, Saved-folder SAF states, Recent Creations history reconciliation, Flow Deck navigation/motion rules, and `1.3` font-scale accessibility checks.

Physical-device OEM validation remains planned.

---

## Install the alpha

**Requirements:** Android 10 or later (`minSdk 29`).

1. Download [`StatusHD-v0.1.0-alpha.1.apk`](https://github.com/vinojanlk/StatusHD/releases/download/v0.1.0-alpha.1/StatusHD-v0.1.0-alpha.1.apk) from the [v0.1.0-alpha.1 GitHub Release](https://github.com/vinojanlk/StatusHD/releases/tag/v0.1.0-alpha.1).
2. *(Optional, recommended)* Verify the APK SHA-256 checksum against [`StatusHD-v0.1.0-alpha.1.apk.sha256`](https://github.com/vinojanlk/StatusHD/releases/download/v0.1.0-alpha.1/StatusHD-v0.1.0-alpha.1.apk.sha256):
   ```powershell
   # Windows PowerShell
   Get-FileHash .\StatusHD-v0.1.0-alpha.1.apk -Algorithm SHA256
   ```
   ```bash
   # Linux / macOS
   sha256sum -c StatusHD-v0.1.0-alpha.1.apk.sha256
   ```
   Expected digest: `552438bac7803643d9f849a600db4234fcf5f0145aaa183eae0ca2fdf533751a`
3. Open the downloaded APK on your device.
4. Allow installation from your browser or file manager only when Android prompts you.
5. Complete the StatusHD installation.
6. Disable that **"Allow from this source"** permission afterward in Android Settings.

---

## Build from source

**Prerequisites:**

- Android Studio compatible with **AGP 9.5.0**
- **JDK 17**
- **Android SDK 35**

**Windows (PowerShell):**

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:connectedDebugAndroidTest
```

**macOS / Linux:**

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest
```

---

## Project status

- **Current release:** [`v0.1.0-alpha.1`](https://github.com/vinojanlk/StatusHD/releases/tag/v0.1.0-alpha.1) distributed exclusively via GitHub Releases
- **Distribution:** No Google Play Store release
- **Verification:** Verified on the Medium Phone API 37 emulator; physical-device OEM validation is pending
- **Nature:** Independent student engineering and portfolio project

---

## Roadmap

- [x] Single-photo optimization and EXIF omission
- [x] Batch Photo queue with stop-after-current and typed retry
- [x] Video Full HD Detail / HD Longer segmentation via foreground WorkManager
- [x] Storage-space preflight checks
- [x] User-authorized Saved-folder browser via Android SAF
- [x] Bounded Recent Creations local history (75-entry cap)
- [x] Flow Deck UI, Pixel Laundry artwork, adaptive icon, and Light/Dark/System themes
- [x] Public alpha release (`v0.1.0-alpha.1`)
- [ ] Physical-device validation across Android OEMs
- [ ] TalkBack hardware accessibility audit
- [ ] Baseline Profile and Macrobenchmark optimization
- [ ] Play Store readiness review

---

## Contributing and security

- **Contributing:** Read [CONTRIBUTING.md](CONTRIBUTING.md) before opening pull requests, and use the [GitHub issue tracker](https://github.com/vinojanlk/StatusHD/issues) for bugs or feature discussions.
- **Security & privacy disclosures:** Review [SECURITY.md](SECURITY.md) before reporting a vulnerability. Never attach personal media, signing keys, or unredacted device logs.

---

## License status

StatusHD includes native media components whose redistribution obligations are
under review.

Before redistributing the application, its binaries, or modified builds, read:

- [License review](LICENSE-REVIEW.md)
- [Third-party notices](THIRD_PARTY_NOTICES.md)
- [Current repository license text](LICENSE)

The public alpha is provided for evaluation while the native dependency license
inventory and corresponding-source requirements are being finalized.

---

## Creator and independence notice

Designed and built by **Vinojan** (featured in the **About StatusHD** sheet with an animated creator signature).

StatusHD is an independent project and is not affiliated with, endorsed by, or sponsored by WhatsApp or Meta.
