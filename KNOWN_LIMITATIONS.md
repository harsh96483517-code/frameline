# Known limitations and unverified risks

Status: **never compiled or run.** Everything below is a prediction, not a test result.

## Not built / not tested
- No debug APK was produced (no SDK/Gradle/network in the authoring environment). `gradle-wrapper.jar` is also missing.
- Library versions in `gradle/libs.versions.toml` (AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01, Room 2.6.1) were chosen from memory and not resolved; bump them if Android Studio suggests.

## Likely functional gaps
1. A/V sync is approximate: audio is recorded separately and shifted by the measured start offset, then remuxed. Expect small drift on long recordings.
2. Device rotation during recording is not handled; the video keeps the starting orientation and content is scaled.
3. Protected content (FLAG_SECURE, DRM) is black or silent. Apps that opt out of audio capture are silent.
4. "Show touches" writes the system setting `show_touches`; whether this succeeds with only "modify system settings" is unverified and may be rejected.
5. No pause/resume, no floating overlay button, no trim/edit.
6. Recordings are staged in the app cache (needs about 300 MB free); a killed process can leave temp files behind.
7. Library entries whose file was deleted elsewhere show a blank thumbnail and "no longer available" in the player.
8. Maximum length is a fixed 3 hours; MediaRecorder file-size limits on some devices may end recordings earlier.

## Code-review risks to check first on a real build
- `ServiceCompat.startForeground` with the microphone type throws if RECORD_AUDIO is not granted; the code only adds that type when granted.
- Android 14+ requires registering a `MediaProjection.Callback` before `createVirtualDisplay`; done, but untested.
- Share chooser launched from a notification `PendingIntent` relies on URI grant flags.
- Video size is rounded down to multiples of 16, slightly cropping/stretching the frame.
