<p align="center">
  <img src="docs/images/statushd-hero.png" width="100%" alt="StatusHD Hero Banner">
</p>

# StatusHD

Private, on-device media preparation for Android.

StatusHD prepares photos and videos for cleaner sharing while keeping processing on the device. It combines media preparation, Batch Photo workflows, video segmentation, storage-aware execution, Saved-folder access, and local creation history in one privacy-focused Android experience.

![Android](https://img.shields.io/badge/Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack_Compose-4285F4?style=for-the-badge&logo=android&logoColor=white)
![Material 3](https://img.shields.io/badge/Material_3-EADDFF?style=for-the-badge)
![License: Apache 2.0](https://img.shields.io/badge/License-Apache_2.0-blue.svg?style=for-the-badge)
![Tests: 332](https://img.shields.io/badge/Tests-332_Passed-success.svg?style=for-the-badge)

---

## 📸 Screenshots

<p align="center">
  <img src="docs/images/flow-deck-video.png" width="30%" alt="StatusHD Video Flow Deck">
  <img src="docs/images/flow-deck-photo.png" width="30%" alt="StatusHD Photo Flow Deck">
  <img src="docs/images/recent-creations.png" width="30%" alt="StatusHD Recent Creations">
</p>

---

## ✨ Feature Highlights

### Video preparation
- **Full HD Detail** and **HD Longer** quality modes.
- 30-second and 60-second video segmentation.
- Ordered output parts.
- Foreground processing via WorkManager.
- Android Sharesheet support.
- Storage space preflight checks.

### Photo preparation
- **Status HD** and **Smaller File** quality modes.
- Aspect-ratio preservation (no-upscale policy).
- Metadata-conscious output (strips EXIF data for privacy).
- Batch Photo queue processing.
- Stop and retry behavior for batch jobs.

### Private workflow
- 100% on-device processing.
- Android SAF (Storage Access Framework) folder authorization.
- No cloud account required.
- No analytics or telemetry.
- No broad storage permissions needed.
- Local Recent Creations history (bounded).
- Gallery-safe history removal.

### Interface
- **Flow Deck** navigation.
- System, Light, and Dark themes.
- Pixel Laundry processing artwork.
- Adaptive Material You launcher icon.
- Accessibility and large-font support.

---

## 🔒 Privacy by Design
- **On-Device Only:** All photo and video preparation occurs strictly on your device.
- **System Pickers:** Source media is accessed using secure Android system pickers.
- **SAF Authorization:** Saved-folder access uses the Storage Access Framework, limited only to the user-selected tree.
- **MediaStore Publishing:** Output files are published through standard MediaStore APIs.
- **Bounded History:** Recent Creations stores only local output history. Source URIs are not stored.
- **Zero Cloud:** No accounts, no analytics, no broad storage permissions.

> **Note:** StatusHD is an independent project and is not affiliated with, endorsed by, or sponsored by WhatsApp or Meta.

---

## ⚙️ Architecture & Technology Stack
- **Architecture:** MVVM, Unidirectional Data Flow (UDF), Jetpack Compose.
- **Background Work:** WorkManager (`VideoWorker`), Coroutines.
- **Media Processing:** FFmpegKit, internal `PhotoProcessor`.
- **Storage:** DataStore Preferences, MediaStore, Storage Access Framework.

See the detailed [Architecture Document](docs/architecture/architecture.md) for more information and component diagrams.

---

## 🏗️ Build Instructions

### Requirements
- Android Studio compatible with AGP 9.5.0
- JDK 17
- Android SDK 35
- Emulator/Device running API 29+

### Commands

**Windows:**
```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:connectedDebugAndroidTest
```

**Unix-like (macOS/Linux):**
```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest
```

---

## 🧪 Quality and Testing
The current baseline is verified with:
- 198 JVM tests
- 134 Android instrumentation tests
- Zero failures at the Flow Deck checkpoint

Testing encompasses single/batch photo processing, MediaStore publication, stop/retry flows, adaptive themes, storage preflight, Pixel Laundry artwork, SAF access, Recent Creations, and accessibility variants.

> **Note:** Emulator verification performed on Medium Phone API 37 emulator. Physical-device OEM validation remains planned.

---

## 📊 Project Status
- Active development
- Student portfolio project
- Emulator-verified (Physical-device validation pending)
- No Play Store release yet

---

## 🗺️ Roadmap
- [x] Single Photo
- [x] Batch Photo
- [x] Video preparation and segmentation
- [x] Saved-folder SAF access
- [x] Storage preflight
- [x] Recent Creations
- [x] Flow Deck UI
- [ ] Physical-device validation
- [ ] Baseline profile / Macrobenchmark
- [ ] Release signing and reproducible release workflow
- [ ] Accessibility audit with TalkBack hardware testing
- [ ] Play Store readiness review

---

## 🤝 Contributing
Contributions are welcome! Please read our [Contributing Guidelines](CONTRIBUTING.md) before submitting pull requests.

## 🛡️ Security
For information on reporting vulnerabilities securely, please refer to our [Security Policy](SECURITY.md).

## 📄 License
This project is licensed under the [Apache License 2.0](LICENSE) - Copyright 2026 Vinojan.

## 👤 Creator
Animated creator signature by Vinojan.

## ⚖️ Independence Disclaimer
StatusHD is an independent open-source project and is not affiliated with, endorsed by, or sponsored by WhatsApp or Meta.
