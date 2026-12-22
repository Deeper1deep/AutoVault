# Project status

- Deliverable: debug APK from the **Android CI** workflow, artifact `AutoVault-debug-apk`. No releases, no LICENSE.
- Stack: Kotlin 2.1.21, AGP 8.11.1, Gradle 8.13, SDK 36 (min 29), Compose, Room, WorkManager, DataStore.
- Verified: unit tests, debug build and "no INTERNET permission" check in CI.
- Not verified: behaviour on a real device or emulator.
- Signing: CI debug key is not stable, so in-place updates are not guaranteed. Set up a fixed signing key (as a repository secret, never committed) before relying on the vault long term.
- Constraints: content-URI jobs cannot be persisted (re-armed by BootReceiver); Keystore buffers GCM plaintext, hence the 1 MiB chunked format. Changing the format or key alias would orphan existing copies.

## Device test checklist

1. Allow all access, take a photo and a video: two copies and two notifications that vanish after 5 s.
2. Close the app, take a photo, wait a minute, reopen.
3. Delete an original in the gallery; restore it from AutoVault; confirm it is not copied again.
4. Reboot, take a photo without opening the app.
5. Pause, take a photo, resume.
6. Android 14+: choose "Select photos" and check the "Allow all" prompt.
7. Record a large video (1 GB or more) and preview and restore it.
