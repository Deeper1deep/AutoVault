# Project status

- Deliverable: signed release APK as the CI artifact `AutoVault-release-apk`, plus a **draft** GitHub release from main. Nothing is published without the owner's explicit approval.
- Stack: Kotlin 2.1.21, AGP 8.11.1, Gradle 8.13, SDK 36 (min 29), Compose, Room, WorkManager, DataStore.
- Version: 1.2.0 (versionCode 3), not published yet; 1.1.0 is the published release. applicationId `com.deeper.autovault`.
- Signing: fixed release key from repository secrets. The 1.0 debug build cannot be updated in place; uninstalling it deletes its vault, and 1.0 has no export.
- Verified: see the latest CI run (unit tests, debug and release build, lint, permission allowlist, APK signature).
- Not verified: behaviour of this version on any device.
- Database: schema version 5, migrations from 1, exported to `app/schemas/`. A missing vault key is never replaced while copies exist. Rows are written as pending first and reconciled on start.
- Vault files: format version per row (1 = builds before versions, 2 = current).
- Constraints: content-URI jobs cannot be persisted (re-armed by BootReceiver); Keystore buffers GCM plaintext, hence the 1 MiB chunked format; `dataSync` services are time-limited from Android 15, hence `specialUse` on 14+. Changing the vault format or key alias would orphan existing copies.

## Device test checklist

1. Close the app (swipe it away), take a photo and a video: two copies, two notifications that vanish after 5 s.
2. Record a video for over a minute with the app closed: one complete, playable copy appears after recording stops.
3. Reboot, do not open the app, take a photo.
4. Leave the phone idle overnight, then take a photo.
5. Turn off "Keep watching in the background": the permanent notification goes and the warning shows.
6. Set a PIN, enable fingerprint, leave for 30 s, return.
7. Export a backup, delete one copy, import it again.
8. Switch a folder off and save something into it.
9. Delete an original in the gallery; restore it from AutoVault; confirm it is not copied again.
