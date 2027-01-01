# 東黄剪辑

Android app for previewing local videos, checking audio, recognizing Chinese speech offline, finding promising segments, and exporting clips.

The first transcription run downloads the Chinese Vosk speech model and speaker model. Recognition then runs locally on the device; video/audio are not uploaded. The recognized transcript can be reviewed and corrected before segment selection. Exported clips include an SRT sidecar; subtitles are not added as narration or burned into the video.

The app also includes local audio inspection and silence gating, five-channel segment scoring, serialized MP4/SRT export, a dated clip library, playback, clip trimming, and saving clips into the system video library. The launcher icon is an orange cat on a cream background.

## Build

Run `./gradlew assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Every push to `main` also builds an APK in GitHub Actions. Download it from the run's **Artifacts** section.

The app uses Android's document picker for local video access. Exported clips are saved under the app-specific `DongHuang_Clips` directory.
