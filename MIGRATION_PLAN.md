# Migration Plan

## Baseline
- Room database file: `vault.db`; schema version 1; schema export currently disabled (`exportSchema = false`).
- Entities: `items` and `handled`.
- Vault files use generated UUID-like filenames under app-private `filesDir/vault`.
- Master key alias: `autovault_master`.
- Current cipher format: see [ENCRYPTION_FORMAT.md](ENCRYPTION_FORMAT.md).
- No backup/restore or cross-device migration mechanism is currently implemented.

## Scaffold rule
This branch must not change Room entities, indexes, database filename, schema version, DAO behavior, DataStore keys/preferences, key alias/Keystore parameters, ciphertext files, filenames, IV storage or AAD.

## Future database migration procedure
1. Inspect exact current schema and persisted preference keys.
2. Enable Room schema export in a separately reviewed change and commit the version-1 schema snapshot only after confirming it matches production.
3. Design additive, versioned migrations; avoid destructive fallback.
4. Create migration tests from the real version-1 schema and populated fixtures.
5. Preserve old vault files and key references until migrated records pass integrity checks.
6. Provide rollback/recovery before irreversible operations.
7. Test upgrade from an installed prior APK on physical devices.

## Future encrypted-file migration procedure
The encryption/key owner must specify version detection, source/destination format, key handling, interruption recovery, free-space requirements, verification, rollback and user messaging. Migration must be resumable and must never delete the old file before the new file is fully verified and durably recorded.

## Release gate
No schema or encrypted-file migration is included here. Any future migration requires explicit review from database and encryption owners, passing tests, and a tested backup/recovery path.
