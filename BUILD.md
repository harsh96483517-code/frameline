# Building Frameline

Requirements: Android Studio Ladybug (2024.2) or newer, or JDK 17+ with Gradle 8.9+ and the Android SDK (platform 35, build-tools).
The project has never been compiled by its author (the authoring sandbox had no SDK/network), so expect to fix small issues on first build.

## Android Studio
1. File > Open > select this folder. Let Gradle sync (it creates the wrapper).
2. Choose a device/emulator with Android 10 (API 29) or newer.
3. Run `app`, or Build > Build APK(s).

## Command line
```
gradle wrapper --gradle-version 8.9     # once; creates gradlew
./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Manual smoke test
1. First launch shows the notice; tap "I understand".
2. Record tab > Start recording, accept the system dialog, wait for the 3-2-1 countdown, use another app for ~10 s, stop from the notification.
3. Library tab: item appears; play, share, delete.
4. Repeat with each sound mode (grant the microphone for "System sound and microphone") and each quality.
5. Add the "Record screen" Quick Settings tile and start/stop from it.
6. Settings: "Show touches" > grant "modify system settings" and re-record.
