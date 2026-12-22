# AutoVault Architecture

## Observed architecture
The current application is a single Android module, `:app`, with package root `com.deeper.autovault`.

| Area | Current implementation |
|---|---|
| Startup | `AutoVaultApp` creates notification channel and arms capture scheduling |
| UI | `MainActivity`, `HomeScreen`, `PreviewScreen`, `MainViewModel`, Compose Material 3 |
| Capture | `CaptureEngine`, `MediaStoreSource`, `MediaAccess`, `CaptureWorker`, `MediaTriggerJobService`, `BootReceiver` |
| Persistence | Room `VaultDatabase`/`VaultDao` and DataStore-backed `Settings` |
| Cipher/key | `ChunkedCipher` and `VaultKey` |
| Repository | `VaultRepository`, app-private `filesDir/vault` |
| Preview | `EncryptedMediaDataSource` and `MediaMetadataRetriever` |

### Capture flow
1. MediaStore changes can trigger the observer while the app is active or a JobScheduler content-URI job.
2. WorkManager runs a periodic 15-minute safety-net pass; the boot receiver re-arms scheduling after boot/package replacement.
3. `CaptureEngine` serializes passes with a mutex, queries new media and checks the handled ledger and vault records.
4. Source bytes are encrypted into a temporary file, synced, checked against MediaStore metadata and renamed.
5. A Room transaction writes the item and handled ledger record. Temporary leftovers are cleaned on a later pass.

This is a summary; source code remains authoritative.

## Target module graph
```text
:app
:core:common
:core:security
:core:crypto
:core:storage
:core:database
:core:designsystem
:feature:authentication
:feature:dashboard
:feature:gallery
:feature:albums
:feature:player
:feature:filemanager
:feature:backup
:feature:recovery
:feature:documents
:feature:notes
:feature:security
:feature:activity
:feature:settings
```

All new modules are Android libraries initially. They are intentionally empty and are not wired into runtime flows except `:app -> :core:designsystem`. This avoids moving existing vault code or creating fake feature implementations.

## Intended dependency direction
- `:core:common`: platform-independent shared primitives.
- `:core:security`: security-facing contracts after reviewed design.
- `:core:crypto`: encryption owner; no implementation moved in this scaffold.
- `:core:storage` and `:core:database`: persistence boundaries after migration planning.
- `:core:designsystem`: Compose theme, colors, typography, spacing and resources.
- Feature modules depend on core abstractions, not other feature implementation details.
- `:app` composes features and platform startup. Existing implementation stays in place until separately reviewed migrations.

## Build configuration
AGP 8.11.1; Kotlin 2.1.21; Gradle 8.13; Java 17; compileSdk/targetSdk 36; minSdk 29. Existing Compose BOM is 2025.06.01, Room 2.7.2, WorkManager 2.10.2 and DataStore 1.1.7. No new runtime libraries are required for the scaffold beyond the existing Compose UI/Material 3 stack.

## Platform constraints
- Manifest declares media read permissions, optional notifications and boot completed; no INTERNET permission.
- Foreground service permission and WorkManager foreground service component are explicitly removed.
- Android 14 selected-photo access is detected; current automatic capture asks for full media access.
- A normal app cannot write into Samsung Secure Folder/Knox.
- Current video preview is not an AndroidX Media3 player; do not document Media3 as implemented until a real integration exists.
