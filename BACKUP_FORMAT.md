# Backup Format — Current State and Design Constraints

## Current state
AutoVault currently has no backup archive format, backup engine, restore workflow or cross-device transfer. README warns that uninstalling/clearing app data destroys copies and that copies cannot be moved to another phone.

The current Android Keystore key is installation/device bound in practice; do not assume existing encrypted files can be restored on a second device.

## Future format requirements (not implemented)
A future design should define a versioned container header, authenticated manifest, per-entry integrity verification, encrypted payloads without plaintext staging, required metadata/key-wrapping records, reviewed password KDF and parameters, handling of wrong passwords/corruption/truncation/tampering, atomic and resumable import/export, cancellation/low-storage behavior, clean-install and second-device restore, and compatibility policy.

## Security constraints
- Never export the raw Android Keystore key.
- Never store an unprotected recovery secret beside the archive.
- Do not invent cross-device recoverability for ciphertext encrypted directly under an installation-bound key.
- Do not implement backup by copying the vault directory alone.
- Do not claim a backup is valid until manifest and every entry are authenticated.
- Do not delete source vault during export or before restore is fully verified.

## Ownership
Backup format requires joint approval from encryption/key and storage/database owners. This scaffold documents the gap only; it does not add backup code or define a final wire format.
