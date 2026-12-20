# StatusHD (FrameForge)

An offline-first Android media studio built with **Kotlin**, **Jetpack Compose (Material 3)**, **WorkManager**, and **FFmpeg** for preparing WhatsApp Status photos, batches, and videos—with an **Obsidian Studio** UI, scoped `MediaStore` exports, and metadata-safe sharing.

## Highlights

- **Create Studio (`Photo` · `Batch` · `Video`)**: Segmented mode switcher, full-height hero stage, and tabular output specs (`Pictures/HDStatus` and `Movies/HDStatus`).
- **Video Trim Studio & Audio Muxing**: Video range trimming, playback speed (`0.5x–2x`), original audio mute, volume balance, audio start offset, trim range, loop-to-fit, fade in/out, and `amix` / direct-route FFmpeg export.
- **Waveform Music Picker & Extraction**: Offline local-audio picker with inline waveform trim handles (`MusicPickerSheet`) and AAC `.m4a` extraction from videos (`ExtractMusicDialog`).
- **Tools & Library**: Smart crop, sequence deck ordering, privacy-safe metadata-stripped sharing, `Recent Creations`, and inline `Saved Statuses` playback.
- **Privacy & Storage First**: No cloud accounts or tracking; uses SAF/URI persistence, DataStore onboarding state, and `MediaStore` output paths.

## Project Structure

- `app/` — Compose UI (`FrameForgeCreateScreen`, `FrameForgeToolsScreen`, `VideoTrimStudio`, `MusicPickerSheet`), ViewModels, `VideoProcessor`, `VideoWorker`, and unit tests.
- `docs/` — Architecture notes, feature docs, screenshots, `ENGINEERING_NOTES.md`, and `TESTING.md`.
- `design-assets/` — Visual tokens and studio assets.

## Build & Test

```bash
./gradlew :app:compileDebugKotlin --warning-mode all
./gradlew :app:testDebugUnitTest
