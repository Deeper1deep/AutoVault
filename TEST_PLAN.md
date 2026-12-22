# Test Plan

## Existing baseline
Current unit tests: `ChunkedCipherTest` and `CopyRulesTest`. Existing CI runs `testDebugUnitTest`, `assembleDebug`, verifies the APK has no INTERNET permission and uploads `AutoVault-debug-apk`. `PROJECT_STATUS.md` says real-device/emulator behavior has not been verified.

## Foundation acceptance tests
- All included Gradle modules configure and compile.
- Existing app unit tests pass.
- Existing debug APK builds.
- App ID remains `com.deeper.autovault`; min SDK remains 29.
- Existing manifest permissions and no-INTERNET property remain unchanged.
- App launches through existing main activity.
- Light/dark design-system themes render.
- Arabic resources resolve and layout follows RTL locale; English remains LTR.
- Secret scan fails for committed keystore/key files and high-confidence credential patterns.
- CI uploads `AutoVault-debug-apk`.

## Regression checks (must remain unchanged)
- Cipher round-trip and tamper detection.
- CopyRules baseline/cursor behavior.
- Capture writes temporary encrypted output and commits Room record transactionally.
- Restore-to-gallery still publishes a completed MediaStore item.
- No-INTERNET CI assertion remains active.

## Future security and reliability coverage
Wrong key, tampered/truncated/reordered chunks, incorrect AAD, invalid IV, Keystore key missing/invalidated, reinstall/app-data clear, Room migration from populated v1 database, permission revocation, Android 14+ selected-media behavior, process death, reboot, low storage, large videos, duplicate events, partially written source media, backup corruption, wrong recovery password, interrupted import/export, clean-install restore, sensitive metadata/screenshots/logs/notifications/recent-app preview.

## Device matrix
At minimum Android 10–12, 13, 14, 15, 16 and 17 where available; Samsung Galaxy A35 as one representative device; low-memory devices and clean emulator install. Record device model, OS build, test date and result. Do not label emulator-only testing as physical-device verification.
