# 東黄剪辑

Android app for previewing local videos, checking audio, recognizing Chinese speech offline, finding promising segments, and exporting clips.

The first transcription run downloads the Chinese Vosk speech model and speaker model. Recognition then runs locally on the device; video/audio are not uploaded. The recognized transcript can be reviewed and corrected before segment selection. Transcript subtitles remain an SRT sidecar and are not spoken narration.

The app also includes local audio inspection and silence gating, five-channel segment scoring, serialized MP4/SRT export, a dated clip library, playback, clip trimming, and saving clips into the system video library. The launcher icon is an orange cat on a cream background.

The home screen can check GitHub for a newer release, verify the downloaded APK against its published SHA-256 checksum, and hand installation to Android. Installing an update over the existing app preserves the private speech-model files; uninstalling the app removes them.

The clip editor can scrub to a frame, split at the playhead, select a keep range, and export each resulting segment separately. Reframing supports adjustable zoom and horizontal/vertical focus; timed explanatory text can be suggested from the saved transcript using basic local rules (not AI-generated), then edited, and is burned into the MP4 with a companion SRT. Full-screen playback hides controls automatically and supports pinch zoom. Original clips are kept.

This editor change adds no AI model download or bundled model data (0 bytes of additional model storage). The pre-existing Vosk speech and speaker models remain the only downloaded models; their storage footprint depends on the existing model archives and is not changed here.

## Build

Run `./gradlew assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Every push to `main` also builds an APK in GitHub Actions. Download it from the run's **Artifacts** section.

The app uses Android's document picker for local video access. Exported clips are saved under the app-specific `DongHuang_Clips` directory.
