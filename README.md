<p align="center">
  <img
    src="docs/images/statushd-hero.png"
    width="100%"
    alt="StatusHD private on-device media preparation for Android"
  >
</p>

<h1 align="center">StatusHD</h1>

<p align="center">
  <strong>Private, on-device photo and video preparation for Android.</strong>
</p>

<p align="center">
  Prepare cleaner, correctly sized, share-ready media while keeping processing
  on the device.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android">
  <img src="https://img.shields.io/badge/Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose">
  <img src="https://img.shields.io/badge/Material%203-6750A4?style=flat-square&logo=materialdesign&logoColor=white" alt="Material 3">
  <img src="https://img.shields.io/badge/minSdk-29-1F6FEB?style=flat-square" alt="Minimum SDK 29">
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-Apache%202.0-0A7EA4?style=flat-square" alt="Apache License 2.0">
  </a>
  <img src="https://img.shields.io/badge/JVM%20Tests-198%20passed-2E7D32?style=flat-square" alt="198 JVM tests passed">
  <img src="https://img.shields.io/badge/Instrumentation-134%20passed-2E7D32?style=flat-square" alt="134 Android instrumentation tests passed">
  <a href="https://github.com/vinojanlk/StatusHD/releases/tag/v0.1.0-alpha.1">
    <img src="https://img.shields.io/badge/Release-v0.1.0--alpha.1-B26A00?style=flat-square" alt="StatusHD v0.1.0 alpha release">
  </a>
</p>

<p align="center">
  <a href="https://github.com/vinojanlk/StatusHD/releases/download/v0.1.0-alpha.1/StatusHD-v0.1.0-alpha.1.apk"><strong>Download alpha APK</strong></a>
  &nbsp;&middot;&nbsp;
  <a href="https://github.com/vinojanlk/StatusHD/releases/tag/v0.1.0-alpha.1">Release notes</a>
  &nbsp;&middot;&nbsp;
  <a href="docs/architecture/architecture.md">Architecture</a>
  &nbsp;&middot;&nbsp;
  <a href="https://github.com/vinojanlk/StatusHD/issues">Report an issue</a>
</p>

> **Alpha release:** StatusHD v0.1.0-alpha.1 is an early public build.
> Physical-device validation across Android OEM implementations remains in
> progress.

---

## Why StatusHD?

Messaging platforms can re-encode oversized photos and long videos in
unpredictable ways. StatusHD gives users control over media preparation before
sharing.

- **Dimensions and aspect ratio:** Scales oversized media to status-friendly
  targets while preserving the original proportions.
- **No-upscale policy:** Smaller images are not artificially enlarged.
- **Quality modes:** Offers explicit choices for preserving detail or reducing
  file size.
- **Video segmentation:** Prepares longer videos as ordered 30-second or
  60-second parts.
- **Storage readiness:** Checks internal temporary storage and shared-media
  capacity before demanding jobs begin.
- **Organized outputs:** Publishes shareable copies through Android MediaStore
  while leaving source files untouched.
- **Private execution:** Photo and video preparation happens locally on the
  device.

StatusHD prepares a cleaner and more predictable source before the receiving
platform applies its own delivery rules.

---

## Product showcase

<p align="center">
  <img src="docs/images/flow-deck-video.png" width="31%" alt="StatusHD Video Flow Deck with Full HD Detail and HD Longer modes">
  <img src="docs/images/flow-deck-photo.png" width="31%" alt="StatusHD Photo Flow Deck with quality modes and Batch Photo entry">
  <img src="docs/images/saved-folder-connection.png" width="31%" alt="StatusHD Saved screen with user-authorized folder connection">
</p>

<p align="center">
  <em>Flow Deck workspaces for Video, Photo, and user-authorized Saved-folder access.</em>
</p>

<p align="center">
  <img src="docs/images/pixel-laundry.png" width="31%" alt="Pixel Laundry video-processing artwork">
  <img src="docs/images/recent-creations.png" width="31%" alt="Recent Creations showing locally prepared outputs">
  <img src="docs/images/dark-theme.png" width="31%" alt="StatusHD Flow Deck in Dark appearance">
</p>

<p align="center">
  <em>Real processing progress, bounded local history, and adaptive appearance.</em>
</p>

---

## No account required

StatusHD works locally on your Android device.

- No login or verification code
- No cloud account
- No analytics
- No media upload to a StatusHD server
- No broad storage permission

Android system pickers control access to selected photos, videos, and folders.
The Saved workflow requires a one-time folder selection through Android's
Storage Access Framework.

## What StatusHD prepares

### Video

- **Full HD Detail:** 1080p output with up to 30-second parts.
- **HD Longer:** 720p output with up to 60-second parts.
- Ordered multi-part preparation for longer videos.
- Android Sharesheet support for individual parts and groups.
- Foreground WorkManager processing with real progress updates.
- **Pixel Laundry** processing artwork driven by actual progress.
- Storage preflight before processing starts.
- Background continuation with explicit navigation confirmation.

### Photo

- **Status HD:** JPEG quality 90 for stronger detail retention.
- **Smaller File:** JPEG quality 80 for reduced output size.
- Aspect-ratio preservation.
- Strict no-upscale behavior.
- Single-photo preparation.
- **Batch Photo** queue for 2–10 photos.
- Stop-after-current control.
- Typed failure and retry handling.
- Direct publication through Android MediaStore.

### Private workflow

- Local, on-device processing.
- Android system
