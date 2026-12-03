# Contributing to StatusHD

Thank you for your interest in contributing to StatusHD! StatusHD is a privacy-focused Android application designed for on-device photo and video preparation.

Please review these guidelines before submitting pull requests or opening issues.

---

## Code of Conduct & Core Principles

When contributing to StatusHD, keep these principles in mind:

1. **Privacy First:** Never add features that transmit user media, telemetry, or analytics off the device.
2. **System Picker & SAF Authorization:** Do not request broad storage permissions (`READ_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`). Use system Photo Pickers and the Storage Access Framework (SAF).
3. **Synthetic Test Data Only:** Never attach personal photos, videos, account names, or real device Logcat traces in issues, pull requests, or test fixtures.
4. **No Unofficial Integrations:** Do not hardcode private package paths, internal IPC mechanisms, or unverified assumptions about third-party applications.

---

## Workflow & Feature Branches

1. **Branch Naming:** Create a focused feature or fix branch off `main` or the active feature development branch.
   - Example: `feature/video-segmentation-fix` or `docs/update-architecture`
2. **Clean Working Tree:** Keep commits atomic, well-described, and focused on a single topic.
3. **No Generated Artifacts:** Do not commit `.apk`, `.aab`, build outputs, IDE local settings (`.idea/workspace.xml`), or `local.properties`.

---

## Code Standards & Architecture

- **Language:** Kotlin 2.2+ with modern idioms (coroutines, `StateFlow`, immutable UI state).
- **UI Framework:** Jetpack Compose with Material 3. Follow the established Flow Deck design system.
- **Background Work:** Use WorkManager for heavy or asynchronous background tasks. Maintain compatibility with foreground service type requirements across Android 10 (API 29) through Android 15+ (API 35+).
- **Resource Management:** Stream content URIs; never read entire video files into memory via `readBytes()`.
- **API Hygiene:** Avoid deprecated APIs. Ensure targetSdk 35 compliance.

---

## Testing Requirements

Before submitting a pull request, ensure all unit and instrumentation tests pass cleanly on your environment.

### 1. JVM Unit Tests

Run local unit tests from the project root:

**Windows (PowerShell):**
```powershell
.\gradlew.bat :app:testDebugUnitTest
```

**Linux / macOS:**
```bash
./gradlew :app:testDebugUnitTest
```

### 2. Android Instrumentation Tests

Run connected instrumentation tests on an active device or emulator (min API 29):

**Windows (PowerShell):**
```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
```

**Linux / macOS:**
```bash
./gradlew :app:connectedDebugAndroidTest
```

---

## UI & Presentation Changes

If your pull request introduces visual or layout changes to the user interface:

1. **Include Screenshots:** Attach clean screenshots demonstrating both **Light** and **Dark** themes.
2. **Clean Screen Captures:** Ensure status bars are clean, no personal notification content is visible, and no emulator/IDE framing overlays obscure the visual review.
3. **Synthetic Content:** Use synthetic sample media in all screenshots.

---

## Security & Secrets Policy

- **No Key Files or Secrets:** Never commit `.jks`, `.keystore`, `keystore.properties`, `signing.properties`, API keys, or access tokens.
- **Reporting Vulnerabilities:** See [SECURITY.md](SECURITY.md) for instructions on reporting privacy or security vulnerabilities privately.

---

Thank you for helping keep StatusHD private, fast, and reliable!
