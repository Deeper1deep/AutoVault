# AutoVault Roadmap

> Repository snapshot: `74cafa38f105dbad18ad249d5edc3c56cdc2f617` on `main`. This records observed behavior separately from future work.

## Current baseline
- One Android application module, `:app`; Kotlin 2.1.21, AGP 8.11.1, Gradle 8.13, compile/target SDK 36, min SDK 29, Java 17.
- Compose + Material 3 UI, Room (`vault.db`, schema version 1), DataStore Preferences, WorkManager, JobScheduler content-URI job, ContentObserver and Android Keystore.
- Automatic capture stores encrypted copies in app-private `filesDir/vault`; existing media is not initially imported.
- CI runs unit tests, assembles a debug APK, checks that the APK has no INTERNET permission, and uploads `AutoVault-debug-apk`.
- Existing unit tests cover `ChunkedCipher` and `CopyRules`; `PROJECT_STATUS.md` says real-device/emulator behavior is not verified.
- No backup/restore or cross-device transfer is implemented. Uninstalling/clearing app data destroys local copies.
- Video preview currently uses an encrypted `MediaDataSource` with `MediaMetadataRetriever`; Media3 is not currently declared as a dependency.

## Scaffold scope
1. Add the requested Gradle module graph while keeping `:app` as the launchable application.
2. Add a reusable Compose design system with existing teal/brass palette, typography and spacing tokens, light/dark schemes, and English/Arabic resources.
3. Add repository-specific architecture, security, format, migration, backup, testing and development documentation.
4. Extend CI to test/build, upload the debug APK, and reject committed secret/key material.
5. Do not modify encryption, key management, database schema, migration behavior, or encrypted-file format.

## Product roadmap
| Phase | Scope | Exit criteria |
|---|---|---|
| 0 — Foundation | Module boundaries, design system, docs, CI guardrails | Existing app and empty modules compile; CI green; no vault-format changes |
| 1 — Security review | Threat model and review of Keystore/metadata exposure | Reviewed decisions and tests; no key/format changes without owner approval |
| 2 — Authentication | Optional app lock, biometric/PIN UX and lifecycle handling | Tests and device verification; no Knox-equivalence claims |
| 3 — Backup/recovery | Versioned, authenticated backup and restore | Clean-install and second-device restore tested; format owner approves |
| 4 — Media experience | Gallery, albums, viewers and navigation | Real data-backed screens, accessibility and performance checks |
| 5 — Capture reliability | Retry/queue observability, permission and process-death tests | Capture tests across supported Android versions |
| 6 — Private workspace | Documents, notes, trash and activity history | Features use approved storage/security boundaries |
| 7 — Release readiness | Device matrix, signing, upgrade and recovery verification | Signed build verified; release only after explicit owner approval |

## Guardrails
- The existing app remains the installable application during scaffolding.
- Empty feature modules stay genuinely empty; no fake screens or pretend services.
- The encryption engineer owns `ChunkedCipher.kt`, `VaultKey.kt`, key alias, ciphertext bytes, IV/AAD rules and compatibility decisions.
- Do not change Room entities, schema version, database name or persisted preferences in the scaffold.
- No release is published by this work.
