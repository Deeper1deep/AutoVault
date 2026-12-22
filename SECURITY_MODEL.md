# AutoVault Security Model

## Scope
This describes the current repository implementation and limitations. It is not a certification, penetration-test report, or claim of equivalence to Samsung Knox/Secure Folder.

## Assets
- Plaintext photos/videos while read from MediaStore.
- Encrypted vault files under app-private files directory.
- Android Keystore master key.
- Room records and handled-media ledger.
- DataStore preferences/capture cursors.
- Transient plaintext buffers during authenticated chunk processing and preview.

## Current protections observed
- Manifest has no INTERNET permission; CI verifies the built APK remains without it.
- Ciphertext is stored in app-private internal storage.
- Current cipher uses AES-256-GCM in independent chunks.
- Master key is non-exportable through Android Keystore and uses alias `autovault_master`.
- GCM chunks authenticate ciphertext and bind chunks to filename/context, index and final-chunk state.
- Application sets `allowBackup=false`.
- Restore-to-gallery is an explicit operation that writes plaintext into a user-visible media collection.

## Current limitations and risks
- Master key is not configured to require biometric/device credential authentication; background capture depends on unattended key use.
- Room records include display name, MIME type, size, dates, relative path, MediaStore ID, ciphertext filename and IV. This metadata is not separately encrypted by current code.
- No in-app authentication/lock boundary is implemented.
- Uninstalling or clearing app data destroys the key and local copies; no backup/recovery path exists.
- Keystore hardware backing varies by device; do not assume StrongBox/hardware-backed storage without capability checks.
- App-private storage does not protect against a fully compromised/rooted OS.
- Plaintext exists in process memory during encryption/decryption.
- Debug APK signing key may vary between CI runs; in-place updates are not guaranteed.

## Threat assumptions
The app aims to protect copied media at rest from casual access by other ordinary apps and avoid network exposure. It does not currently claim protection against a rooted/compromised device, privileged forensic extraction, malicious OS, physical coercion or an attacker controlling an unlocked device.

## Controls required before expanding claims
Review metadata leakage, temporary files, logs, previews, screenshots and Android backup behavior. Define authentication and key lifecycle separately from UI navigation. Test key invalidation, app-data clearing, reinstall and device migration. Add tests for tampered chunks, wrong key, interrupted writes and database consistency. Verify device-specific Keystore security levels. Preserve offline behavior unless the product owner explicitly changes it.

## Ownership boundary
The encryption engineer owns `ChunkedCipher`, `VaultKey`, alias `autovault_master`, nonce/IV rules, AAD, ciphertext compatibility and key lifecycle. This scaffold makes no changes to those components.
