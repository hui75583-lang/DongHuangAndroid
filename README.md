# 东皇剪辑

Android app for previewing a video, checking its audio track, loading an SRT subtitle file, finding keyword-matched segments, and exporting clips.

P0 includes local audio inspection and silence gating, five-channel segment scoring with talent and white-black priority, serialized MP4/SRT export, a dated clip library, playback, re-cutting, and saving clips into the system video library. The current brand mark is a white-line duo with gold scissors, a clapperboard, film reel, and play symbol; it can be refined further if final character artwork is supplied.

## Build

Run `./gradlew assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Every push to `main` also builds an APK in GitHub Actions. Download it from the run's **Artifacts** section.

The app uses Android's document picker for video and subtitle access. Exported clips are saved under the app-specific `DongHuang_Clips` directory.
