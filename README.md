# 东皇剪辑

Android app for previewing a video, loading an SRT subtitle file, finding keyword-matched segments, and exporting clips.

## Build

Run `./gradlew assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Every push to `main` also builds an APK in GitHub Actions. Download it from the run's **Artifacts** section.

The app uses Android's document picker for video and subtitle access. Exported clips are saved under the app-specific `DongHuang_Clips` directory.
