# PersonalWallet development plan

Written 2026-12-22 against branch `claude/focused-babbage-olncfo` at `3d3bd02` (`dev/v0.1` plus 8 commits, not merged, no open PR).

**Basis.** Everything below comes from reading the code on that branch. Nothing was built or run locally, because the Android SDK cannot be downloaded in the environment this was written in. CI on the branch passes `assembleDebug` and `testDebugUnitTest` (174 unit tests). Items marked **(verify on device)** are defects I read out of the code and have not reproduced.

Effort: **S** is up to a day, **M** is 2 to 4 days, **L** is 1 to 2 weeks, for one developer.

---

## 1. Current state

### 1.1 What works

| Area | State | Where |
|---|---|---|
| Wallets | Create, edit, list, per-wallet detail. Dashboard total converts each wallet to the default currency. | `AddWalletScreen`, `DashboardScreen`, `WalletListViewModel` |
| Transactions | Add, edit, soft-delete for income, expense and transfer. Balance changes are atomic with the row change. | `AddTransactionScreen`, `Add/Update/DeleteTransactionUseCase`, `WalletBalanceUpdater`, `RoomTransactionRunner` |
| Cross-currency transfers | The credited amount is stored in `destination_amount`, so edit and delete reverse exactly what was credited. | `WalletBalanceUpdater`, `MIGRATION_6_7` |
| Search and filter | Description search (debounced) and type filter per wallet. | `WalletDetailViewModel`, `TransactionDao.getTransactionsByWalletFiltered` |
| Categories | 43 default categories shared under `userId = 'default'`, custom categories per user, create, edit, soft-delete. | `DefaultCategories`, `CategoryListScreen`, `AddCategoryScreen` |
| Currencies | List, add, edit rate, delete (blocked for default, system, or in-use). Manual rates only. | `ManageCurrenciesScreen`, `AddCurrencyScreen`, `CurrencyViewModel` |
| Debts | A transfer can be flagged as debt; settle creates the reverse transfer and marks it settled, in one DB transaction. | `TransferScreen`, `DebtListScreen`, `SettleDebtUseCase` |
| Reports | Week, month, year: income, expense, net, spending by category. Single-currency data only (see 1.3). | `ReportsScreen`, `ReportsViewModel` |
| Backup | Manual upload to Drive `appDataFolder`, list, restore. Restore is scoped to the current user and all-or-nothing. | `DriveService`, `BackupRepositoryImpl`, `SettingsScreen` |
| CSV export | Basic and detailed export of one wallet's visible transactions, shared through `FileProvider`. | `CsvExporter`, `WalletDetailScreen` |
| Encryption | SQLCipher with a random key in `EncryptedSharedPreferences`. An undecryptable database is moved aside and the user is told. | `DatabaseKeyStore`, `DatabaseRecovery`, `DatabaseModule`, `MainActivity` |
| Theme | Light, dark, system, persisted in DataStore. | `SettingsScreen`, `UserPreferences` |
| CI | Debug build and unit tests on push and PR. | `.github/workflows/android-ci.yml` |

### 1.2 Half-built

| Item | What is there | What is missing |
|---|---|---|
| Biometric lock | `BiometricHelper`, the manifest permissions, an unused `SettingsUiState.biometricEnabled`. | No toggle, no stored preference, no lock gate. `MainActivity` is a `ComponentActivity`, but `BiometricPrompt` needs a `FragmentActivity`. |
| Multi-currency on transactions | Columns `original_currency`, `default_currency`, `amount_in_default_currency`, `exchange_rate`. | Nothing writes them. Every new row gets `USD`, `USD`, `0`, `1`. |
| Default currency | `currencies.is_default` (seeded as USD) and a separate `UserPreferences.defaultCurrency` in DataStore. | Neither can be changed anywhere. Settings shows the DataStore value, the rest of the app uses the table. |
| Session | `AuthRepositoryImpl` picks up the last Google account at start-up. | `WalletNavigation` always starts at `login`, so the user signs in on every launch. Guest sessions are not remembered at all. |
| Guest to Google upgrade | `CurrentUserProvider.clearGuestUserId()` exists. | Never called. Guest data is not moved to the Google account. |
| Last backup time | Shown in Settings. | Held in memory in `BackupRepositoryImpl`, so it reads "No backup yet" after every restart. |
| Drive backup housekeeping | `DriveService.deleteBackup` exists. | Not reachable from the UI. Every backup adds a new file. |
| Orphan data migration | `DataMigrationHelper` runs at start-up. | Its body is commented out; it only sets a flag. Rows marked `ORPHANED_DATA` by `MIGRATION_1_2` are never claimed. |
| Instrumented tests | `WalletDatabaseMigrationTest` (4→5 only), `CreateWalletFlowTest`. | They cannot run as they stand: no `room-testing` dependency, `exportSchema = false` so `MigrationTestHelper` has no schema files, and no Hilt test runner. CI does not compile `androidTest`, so this is not visible there. |
| Release build | `isMinifyEnabled = true` and a long `proguard-rules.pro`. | No signing config. A release build has never been run in CI. The rules keep `net.sqlcipher.**`, while the code uses `net.zetetic.database.sqlcipher`. |

### 1.3 Defects found while reading the code

Ordered by how much they can hurt a user's data.

1. **Google sign-in does not set the current user for the session (verify on device).** `LoginScreen` calls `AuthViewModel.signInWithGoogleAccount`, which only updates UI state. `AuthRepositoryImpl._currentUser` stays `null`, so `CurrentUserProvider.getCurrentUserId()` returns the guest id. Everything created in that first session, including a restore accepted at the sign-in prompt, is stored under the guest id. After a restart the repository reads the Google account and uses its id, so that data is no longer shown. It is still in the database.
2. **Editing a transaction drops fields.** `AddTransactionEnhancedViewModel.updateTransaction` builds a new `Transaction` from the form, so `isDebt`, `debtSettled` and `relatedTransactionId` reset. Editing a debt transfer removes it from the debt list. The transfer category id changes from `"transfer"` to `"default"`.
3. **A transfer opened from the destination wallet cannot be edited correctly.** The edit screen uses the wallet it was opened from as the source. The save button then does nothing, because the destination picker excludes that wallet and the validation fails without a message. Picking another wallet turns the transfer around.
4. **Editing a wallet overwrites more than the name.** `AddWalletViewModel.updateWallet` sets `createdAt` to now (the comment says Room keeps it; `@Update` does not), which also reorders the dashboard. The currency can be changed on a wallet that has transactions, with no conversion. The balance is overwritten with no adjustment record.
5. **Reports and summaries add up different currencies** and use `CAST(amount AS REAL)` in `TransactionDao.getSpendingByCategory` and `getIncomeExpenseSummary`. Symbols are hardcoded to `$` in `ReportsScreen`, `DebtListScreen`, `TransactionWithCategory.displayAmount` and the amount field in `AddTransactionScreenEnhanced`. An incoming cross-currency transfer shows the source amount, not `destinationAmount`.
6. **Backups do not include currencies.** A restore on a new device leaves wallets in a currency that has no row. Those wallets show `$`, are added to the dashboard total unconverted, and transfer 1:1.
7. **Debt and settlement can drift apart.** Deleting a settlement transfer leaves the debt marked settled. Deleting a settled debt leaves the settlement in place.
8. **Amounts pass through `Double`** in `AddWalletScreen`, `AddTransactionScreenEnhanced`, `AddWalletViewModel` and `AddTransactionEnhancedViewModel`. `TransferViewModel` already parses straight to `BigDecimal`.
9. **Some writes are not scoped to the user.** `deleteTransaction`, `deleteWallet`, `deleteCategory` and `settleDebt` in the DAOs match on id only. Inserts use `REPLACE` on a primary key that is the id alone, so a restore into account B replaces a row with the same id owned by account A on the same device.
10. **The database is opened on the main thread.** `MainActivity` injects `WalletDatabase`, and the provider opens it eagerly, including SQLCipher key derivation and any migration.
11. **`WalletDetailViewModel.loadTransactions` starts a new collector on every search, filter or refresh** and never cancels the previous one.
12. **`MIGRATION_6_7` estimates old cross-currency transfers** with today's rates and SQLite floating point. If a rate changed since such a transfer was made, deleting it will not restore the destination wallet exactly.

### 1.4 Missing

- Delete wallet. The DAO and repository method exist; there is no use case and no UI. The README lists it as done.
- Changing the default currency, and rates from any source other than manual entry.
- A transaction list across wallets, date-range and category filters in the UI (the DAO query supports them), charts.
- Budgets, recurring transactions, scheduled backup, CSV or backup import from a file.
- App lock, `FLAG_SECURE`, account and data deletion in the app.
- String resources. `strings.xml` has two entries; all UI text is hardcoded in Kotlin.
- Release signing, privacy policy, Play listing, crash reporting.
- Lint, detekt, coverage and any emulator job in CI.
- A truthful README. Its "Current Status" section claims biometric auth, wallet deletion and UI integration tests.

### 1.5 Dead code

`AddTransactionScreen.kt`, `AddTransactionViewModel`, `TransactionViewModel`, `IconMapper` (no callers; category icons are emoji strings), `BackupRepository.setCurrentUser`, the `signInWithGoogle(idToken)` path (`SignInWithGoogleUseCase`, `AuthService.verifyIdToken`), `DataMigrationHelper`'s commented block, `UserPreferences.defaultCurrency`, and `composeOptions.kotlinCompilerExtensionVersion` in `app/build.gradle.kts` (ignored with the Kotlin 2.0 Compose plugin).

---

## 2. Phases

Milestones are named M0 to M5. Each phase ends when its acceptance criteria hold on CI.

### Phase 0: stabilize and merge (M0, about 1 week)

**Goal.** Get the 8 commits reviewed and into `dev/v0.1` with the owner's originals reconciled, and make CI able to catch what the later phases change.

| # | Task | Files or area | Effort | Depends on |
|---|---|---|---|---|
| 0.1 | Owner diffs the rebuilt currency files against the local originals and says which version wins, file by file. | `Currency.kt`, `CurrencyEntity.kt`, `CurrencyDao.kt`, `CurrencyRepository*.kt`, `CurrencyViewModel.kt`, `CurrencyDropdown.kt`, `ManageCurrenciesScreen.kt`, `AddCurrencyScreen.kt` | S | owner |
| 0.2 | Check that the `currencies` schema in `CurrencyEntity` matches the table on the owner's device (column names, types, nullability). A mismatch fails Room's schema check at open. | `CurrencyEntity.kt`, `MIGRATION_5_6` | S | 0.1 |
| 0.3 | Turn on schema export and commit `app/schemas/.../7.json`. | `WalletDatabase.kt` (`exportSchema = true`), `app/build.gradle.kts` (kapt `room.schemaLocation`, schemas as `androidTest` assets) | S | none |
| 0.4 | Make `androidTest` compile and run: add `room-testing`, `androidx.test:runner`, a `HiltTestRunner`, and set it as `testInstrumentationRunner`. | `app/build.gradle.kts`, new `androidTest/.../HiltTestRunner.kt` | S | none |
| 0.5 | Write the 6→7 migration test. Create the v6 file by hand (DDL from the v6 entities and `MIGRATION_5_6`, `PRAGMA user_version = 6`), insert a same-currency transfer, a cross-currency transfer and a transfer whose wallet has no currency row, then `runMigrationsAndValidate(db, 7, true, MIGRATION_6_7)`. | `WalletDatabaseMigrationTest.kt` | M | 0.3, 0.4 |
| 0.6 | Add an emulator job to CI that runs `connectedDebugAndroidTest` (see 3.4). | `android-ci.yml` | S | 0.4 |
| 0.7 | Add `lintDebug` and `assembleRelease` (debug-signed) to CI. Fix what R8 reports, starting with the SQLCipher keep rules. | `android-ci.yml`, `proguard-rules.pro`, `app/build.gradle.kts` | M | none |
| 0.8 | Owner builds the branch locally and installs it over the real v6 data, after a Drive backup. Check balances, a cross-currency transfer delete, and the currency screens. A CI-built APK will not install over the existing app: it is signed with a different debug key, and uninstalling first would wipe the data. | owner's machine and device | S | 0.2 |
| 0.9 | Open the PR into `dev/v0.1`, merge, delete the branch. | GitHub | S | 0.1 to 0.8 |
| 0.10 | Correct the README status section and move the 22 root-level report files into `docs/archive/`. | `README.md`, root `*.md` | S | none |

**Acceptance.**
- PR merged into `dev/v0.1` with green CI: debug build, unit tests, lint, release build, instrumented tests.
- The 6→7 test passes and `7.json` is committed.
- The owner's device opens its existing database on the new build with unchanged balances.

### Phase 1: correctness and data integrity (M1, 2 to 3 weeks)

**Goal.** No path in the app can lose data, show it under the wrong user, or produce a wrong number.

| # | Task | Files or area | Effort | Depends on |
|---|---|---|---|---|
| 1.1 | Fix the Google sign-in user (defect 1). Route sign-in through `AuthRepository` so `_currentUser` is set; remove the unused id-token path. Add a repository test that the user id after sign-in equals the id after restart. | `AuthViewModel.kt`, `AuthRepositoryImpl.kt`, `AuthService.kt`, `CurrentUserProvider.kt` | M | none |
| 1.2 | Repair data already written under the guest id by defect 1: on first Google sign-in, if the Google id has no rows and the device guest id has rows, ask the user whether to move them. This also gives the guest-to-Google upgrade. | new `ClaimGuestDataUseCase`, DAOs (`UPDATE ... SET userId`), `LoginScreen.kt` | M | 1.1, question Q3 |
| 1.3 | Persist the session. Start at `dashboard` when a Google account or a remembered guest session exists. | `WalletNavigation.kt`, `AuthRepositoryImpl.kt`, `UserPreferences.kt` | S | 1.1 |
| 1.4 | Parse amounts as `BigDecimal` end to end. One shared parser and validator (locale decimal separator, scale limit, positive). Remove every `Double` parameter. | `AddWalletScreen.kt`, `AddTransactionScreenEnhanced.kt`, `AddWalletViewModel.kt`, `AddTransactionEnhancedViewModel.kt`, new `domain/util/MoneyParser.kt` | M | none |
| 1.5 | Make transaction edit keep what the form does not show: start from the stored row and `copy()` the edited fields. Load the true `fromWalletId` and `toWalletId` for transfers whichever wallet the screen was opened from. Show the validation errors that are silent today. | `AddTransactionEnhancedViewModel.kt`, `AddTransactionScreenEnhanced.kt`, `UpdateTransactionUseCase.kt` | M | 1.4 |
| 1.6 | Make wallet edit safe: keep `createdAt`, lock the currency once the wallet has transactions, and turn a balance change into an "adjustment" transaction (or forbid it, per Q5). | `AddWalletViewModel.kt`, `UpdateWalletUseCase.kt`, `AddWalletScreen.kt` | M | Q5 |
| 1.7 | Fill the multi-currency columns on every write: `originalCurrency` from the wallet, `defaultCurrency`, `exchangeRate`, `amountInDefaultCurrency` at the rate of the moment. | `WalletBalanceUpdater.kt` or a new `TransactionCurrencyStamper`, `AddTransactionUseCase.kt`, `UpdateTransactionUseCase.kt` | M | none |
| 1.8 | Migration 7→8: backfill `original_currency` from the wallet and `amount_in_default_currency` where it is `0`, using current rates. Document that old rows are an estimate. Add the migration test. | `WalletDatabase.kt`, `WalletDatabaseMigrationTest.kt` | M | 1.7, 0.5 |
| 1.9 | Reports in the default currency: sum `amount_in_default_currency`, load rows and add in `BigDecimal` instead of `SUM(CAST(... AS REAL))`. Move the two queries behind `TransactionRepository`. Use the default currency symbol. | `TransactionDao.kt`, `TransactionRepository*.kt`, `GetSpendingByCategoryUseCase.kt`, `GetIncomeExpenseSummaryUseCase.kt`, `ReportsScreen.kt` | M | 1.7, 1.8 |
| 1.10 | Show the right amount and symbol everywhere: wallet symbol in the transaction list, `destinationAmount` for incoming transfers, wallet symbol in the amount field and the debt list, real currency in the CSV. | `WalletDetailViewModel.kt` (`TransactionWithCategory`), `AddTransactionScreenEnhanced.kt`, `DebtListScreen.kt`, `CsvExporter.kt` | S | none |
| 1.11 | Add currencies to the backup, bump `BackupData.version`, and on restore insert missing currencies without overwriting local rates. Reject a backup whose version is newer than the app understands. | `BackupData.kt`, `BackupRepositoryImpl.kt`, `BackupRepositoryImplTest.kt` | M | Q4 |
| 1.12 | Scope every write by user: add `userId` to the delete and settle queries, and change wallet and transaction inserts from `REPLACE` to `ABORT` outside restore. | `WalletDao.kt`, `TransactionDao.kt`, `CategoryDao.kt`, repositories | S | none |
| 1.13 | Keep debt and settlement consistent: deleting a settlement reopens the debt; deleting a settled debt is refused or deletes both. Replace the `"settlement"`, `"transfer"` and `"default"` literals with constants and seed matching system categories so the list never shows a missing category. | `DeleteTransactionUseCase.kt`, `SettleDebtUseCase.kt`, `TransferViewModel.kt`, `DefaultCategories.kt`, migration 7→8 | M | 1.8 |
| 1.14 | Open the database off the main thread, behind a splash state. | `DatabaseModule.kt`, `MainActivity.kt` | M | none |
| 1.15 | Cancel the previous collector in `WalletDetailViewModel` (`flatMapLatest` over query and filter) and observe the wallet as a flow so the balance updates without a manual reload. | `WalletDetailViewModel.kt`, `WalletDao.kt` | S | none |
| 1.16 | Persist the last backup time. | `BackupRepositoryImpl.kt`, `UserPreferences.kt` | S | none |

**Acceptance.**
- A two-user instrumented test (guest, then Google account) shows each user only their own rows, before and after a process restart.
- A property-style unit test applies random add, edit, delete and settle operations and ends with every wallet balance equal to opening balance plus the signed sum of its transactions.
- Reports for a data set with USD and EUR wallets equal a hand-computed total in the default currency, to the cent.
- No `Double` or `toDouble` remains outside test code (a lint or detekt rule enforces it).
- A backup taken with a non-default currency restores on a clean install with the same dashboard total.

### Phase 2: core feature completion (M2, 3 to 4 weeks)

**Goal.** Finish what the app already promises.

| # | Task | Files or area | Effort | Depends on |
|---|---|---|---|---|
| 2.1 | Delete wallet, with a confirmation that states what happens to its transactions and to transfers that touch another wallet. | new `DeleteWalletUseCase`, `WalletDetailScreen.kt`, `WalletDao.kt` | M | Q6 |
| 2.2 | Biometric app lock: preference, Settings toggle, lock screen on cold start and after a background timeout, device-credential fallback, `FLAG_SECURE` option. `MainActivity` becomes a `FragmentActivity`. | `BiometricHelper.kt`, `MainActivity.kt`, `SettingsScreen.kt`, `SettingsViewModel.kt`, `UserPreferences.kt` | M | 1.3 |
| 2.3 | One source for the default currency: delete `UserPreferences.defaultCurrency`, make the Settings row open the currency screen. Changing the default re-bases all rates in one transaction, if Q2 says it is allowed. | `SettingsScreen.kt`, `SettingsViewModel.kt`, `CurrencyDao.kt`, `CurrencyRepositoryImpl.kt` | M | Q2, 1.9 |
| 2.4 | Transfer screen: let the user override the converted amount (the real rate a bank gave), stored as `destinationAmount`. | `TransferScreen.kt`, `TransferViewModel.kt` | S | 1.5 |
| 2.5 | Filters in the UI for date range and category; an all-wallets transaction list. | `WalletDetailScreen.kt`, `WalletDetailViewModel.kt`, new screen | M | 1.15 |
| 2.6 | Backup management: delete old backups, keep the newest N, show size and date, confirm before a restore replaces local data. | `SettingsScreen.kt`, `SettingsViewModel.kt`, `BackupRepository*.kt` | M | 1.11 |
| 2.7 | Account and data deletion in the app: delete local rows for the user, delete Drive backups, `revokeAccess`. Play requires it (see task 4.5). | `SettingsScreen.kt`, new `DeleteAccountUseCase`, `AuthService.kt` | M | 1.12 |
| 2.8 | Debts: decide the model (Q1). If a debt is money owed to or by another person, add a counterparty name and partial settlement. | `Transaction.kt`, `TransferScreen.kt`, `DebtListScreen.kt`, migration | L | Q1 |
| 2.9 | Either claim `ORPHANED_DATA` rows properly or remove `DataMigrationHelper` and the flag. | `DataMigrationHelper.kt`, `WalletApplication.kt` | S | Q7 |
| 2.10 | Remove the dead code listed in 1.5. | as listed | S | 1.1 |

**Acceptance.**
- Every feature in the README status list exists and has at least one test.
- With the lock on, the app shows no wallet data before authentication, including in the recents thumbnail.
- Deleting the account leaves no rows for that user id and no files in `appDataFolder`.

### Phase 3: UX polish (M3, 2 weeks)

**Goal.** The app reads and behaves like one product.

| # | Task | Files or area | Effort |
|---|---|---|---|
| 3.1 | Move all UI text into `strings.xml`; format money and dates with the device locale; honor each currency's decimal places (JPY 0, KWD 3) if Q8 says so. | all screens, `Wallet.formatAmountWithCurrency` | L |
| 3.2 | Replace inline message cards with snackbars; one error-to-message mapper so raw exception text is not shown. | all view models and screens | M |
| 3.3 | Bottom navigation or a clearer home: Debts and Reports are only reachable through Settings today. | `WalletNavigation.kt`, `DashboardScreen.kt` | M |
| 3.4 | Charts in Reports (category donut, income versus expense by period), custom date range. | `ReportsScreen.kt`, `ReportsViewModel.kt` | M |
| 3.5 | Empty, loading and error states for every list; pull-to-refresh only where it does something. | screens | S |
| 3.6 | Accessibility: content descriptions, touch target sizes, TalkBack pass, font scale 200%. Remove the forced portrait orientation or test landscape and large screens. | screens, `AndroidManifest.xml` | M |
| 3.7 | Typed navigation routes (Navigation 2.8 `@Serializable` routes) in place of string concatenation. | `WalletNavigation.kt` | S |

**Acceptance.**
- No hardcoded user-facing string in Kotlin (lint `HardcodedText` equivalent for Compose via detekt, or a grep check in CI).
- TalkBack can complete: sign in, create wallet, add expense, transfer, back up.
- Screenshot tests exist for the six main screens in light and dark.

### Phase 4: release readiness (M4, 2 weeks plus Play review time)

**Goal.** A signed build on the Play internal track, then closed testing, then production.

| # | Task | Files or area | Effort | Depends on |
|---|---|---|---|---|
| 4.1 | Signing: upload keystore kept outside the repo, `signingConfigs.release` reading from environment or `keystore.properties`, Play App Signing. | `app/build.gradle.kts`, GitHub secrets | S | owner |
| 4.2 | Register the SHA-1 of the upload key and of the Play signing key on the OAuth client. Without both, connecting Google Drive fails in release with status 10. Publish the OAuth consent screen and confirm how the `drive.appdata` scope is classified. | Google Cloud console | S | 4.1 |
| 4.3 | R8 review: replace the blanket keeps (`androidx.compose.**`, `androidx.lifecycle.**`, `com.google.android.gms.**`, `androidx.room.**`) with what the libraries' own consumer rules do not cover; fix the SQLCipher package; strip `Log.d` and `Log.v` in release (they print the account email today). Run the full manual test pass on the minified build. | `proguard-rules.pro` | M | 0.7 |
| 4.4 | Versioning: `versionName` is `1.0` while the branch is `v0.1`, and Settings shows a hardcoded "Version 1.0.0". Read it from `BuildConfig`; derive `versionCode` in CI. | `app/build.gradle.kts`, `SettingsScreen.kt` | S | none |
| 4.5 | Privacy policy (hosted URL), Play Data safety form, in-app link. State: data stays on the device and in the user's own Drive; what connecting Google Drive stores; how to delete. | new `docs/PRIVACY.md`, Play Console | M | 2.7, Q9 |
| 4.6 | Crash reporting, per Q9. Options: Android vitals only (no SDK), Sentry, or Firebase Crashlytics. Scrub amounts, descriptions and emails from anything sent. | `WalletApplication.kt`, build files | M | Q9 |
| 4.7 | Release workflow: tag builds a signed AAB, uploads the mapping file and attaches both to a GitHub release; optional upload to the internal track. | new `.github/workflows/release.yml` | M | 4.1 |
| 4.8 | Store listing: icon, feature graphic, screenshots, short and full description, content rating, finance-app declarations if Play asks for them. | Play Console | M | 3.x |
| 4.9 | Security pass: `android:allowBackup` and the extraction rules against the DataStore files, exported components, `FileProvider` paths, CSV files left in external app storage, dependency scan. | `AndroidManifest.xml`, `res/xml/*.xml`, `CsvExporter.kt` | M | none |
| 4.10 | Upgrade test: install the last build the owner used, add data, install the release candidate over it. | device, CI migration tests | S | 1.8 |

**Acceptance.**
- A tagged commit produces a signed, minified AAB from CI with no manual step.
- Connecting Google Drive, backup and restore work on the Play-signed build from the internal track.
- Play pre-launch report shows no crashes; the Data safety form and privacy policy are accepted.

### Phase 5: later features (after 1.0, unordered)

Each needs its own short design note before work starts.

| Feature | Notes | Effort |
|---|---|---|
| Scheduled backup | WorkManager, Wi-Fi only option, retention from 2.6. | M |
| Exchange rates from a provider | `isManualRate` and `lastRateUpdate` are already in the model. Needs a provider choice, a network client, and a rule that manual rates are never overwritten. | M |
| Budgets per category and period | New table, report integration, optional notifications. | L |
| Recurring transactions | Template table plus WorkManager; must go through `AddTransactionUseCase`. | L |
| Import | CSV import and restore from a local backup file. | M |
| Home-screen widget and quick-add shortcut | Glance. Must respect the app lock. | M |
| Opening balance as a transaction | Makes a "recompute balance from history" check and repair possible. | M |
| Multi-device sync | Today's backup is a full snapshot that replaces local data. Real sync needs change tracking and conflict rules. Large. | L+ |
| Languages and RTL | Depends on 3.1. | M per language |

---

## 3. Testing strategy

### 3.1 Unit tests (JVM, every push)

Current: 174 tests, mostly use cases, three view models, two repositories. Gaps to close, in order:

1. `WalletBalanceUpdater`, `UpdateTransactionUseCase`, `SettleDebtUseCase`: cross-currency edit paths, type changes (expense to transfer), debt flags surviving an edit. Extend `TransactionBalanceUseCasesTest` and `InMemoryWalletStore`.
2. The balance invariant test from Phase 1 acceptance (random operation sequences).
3. `MoneyParser` (1.4): `"1,5"`, `"1.50"`, `".5"`, `"1e3"`, too many decimals, negative, empty.
4. `Currency.toDefault` and `fromDefault`: round-trip and rounding.
5. View models with no tests: `AuthViewModel`, `TransferViewModel`, `AddTransactionEnhancedViewModel`, `CurrencyViewModel`, `SettingsViewModel`, `ReportsViewModel`, `DebtViewModel`.
6. `BackupData` serialization: a committed JSON fixture per backup version, decoded by the current code.

Use one mocking library. The build has both Mockito and MockK; keep whichever the existing tests use most and remove the other.

### 3.2 Room and migration tests (instrumented)

- Export schemas from version 7 on (task 0.3). Every later version gets a `MigrationTestHelper` test in the same PR as the migration.
- 6→7 as described in task 0.5. Versions 1 to 5 only if Q7 says such installs exist.
- One full-chain test: oldest supported version to latest, then open with the real `WalletDatabase` so Room validates the final schema.
- DAO tests on an in-memory database: user scoping for every query, the filtered transaction query, currency delete rules.
- One test that opens the database through `SupportOpenHelperFactory` with a key, writes, closes, reopens, and one that reopens with a wrong key and expects `DatabaseRecovery.isUndecryptable` to be true. This pins the error-message matching in `DatabaseRecovery` to the SQLCipher version in use.
- `BackupRepositoryImpl.restoreBackup` against a real database: rollback on a failing row, other users untouched.

### 3.3 UI tests (instrumented)

- Hilt test runner plus a test module that replaces `GoogleAuthorization` and `DriveFiles` with fakes, so no test needs a Google account.
- Flows: first start, create wallet, add expense, edit it, delete it, transfer between currencies, settle a debt, change theme. Rewrite `CreateWalletFlowTest` on this base.
- Screenshot tests (Compose preview screenshot testing or Roborazzi on the JVM) for the main screens. Roborazzi runs without an emulator, which keeps most UI checks in the fast job.

### 3.4 CI changes (`.github/workflows/android-ci.yml`)

| Job | Runs | When |
|---|---|---|
| `build` (exists) | `assembleDebug`, `testDebugUnitTest` | every push and PR |
| add to `build` | `lintDebug` with a committed baseline, `detekt` with a baseline, upload reports always (not only on failure) | every push and PR |
| `release-build` | `assembleRelease` minified, debug-signed | every PR |
| `instrumented` | `reactivecircus/android-emulator-runner`, API 34 x86_64 with KVM enabled, `connectedDebugAndroidTest`; add API 24 (minSdk) nightly | PRs into `dev/**` and `main`, nightly |
| `coverage` | Kover or the existing `enableUnitTestCoverage` output, published as an artifact; set a floor for `domain/` once the number is known | every PR |
| `release` | signed AAB on tag (task 4.7) | tags |

Also: protect `dev/v0.1` and `main` with required checks, add Dependabot or Renovate for Gradle and Actions, and drop `claude/**` from the push trigger once PRs are the normal route.

### 3.5 Manual test pass before each release

Upgrade over real data, connecting Google Drive on a Play-signed build, backup on device A and restore on device B, airplane mode during backup, app lock after backgrounding, process death on the add-transaction screen, font scale 200%, dark mode.

---

## 4. Architecture and tech debt

Priority: **P0** blocks merge or risks data, **P1** before 1.0, **P2** when convenient.

| # | Item | Why it matters | Priority | Phase |
|---|---|---|---|---|
| A1 | Two places decide who the user is (`AuthViewModel` UI state and `AuthRepositoryImpl._currentUser`). | Cause of defect 1. Make the repository the only source; view models observe it. | P0 | 1 |
| A2 | `exportSchema = false`. | No migration can be tested properly. | P0 | 0 |
| A3 | `androidTest` does not compile or run. | Hides migration and UI regressions. | P0 | 0 |
| A4 | Domain imports the data layer: `GetSpendingByCategoryUseCase` and `GetIncomeExpenseSummaryUseCase` use `TransactionDao` and `CurrentUserProvider`; `SignOutUseCase` uses `UserPreferences`. | Breaks the layering the rest of the code keeps; makes these use cases harder to test. Move the queries to `TransactionRepository`, put an interface in front of the preferences. | P1 | 1 (1.9) |
| A5 | Presentation reaches past the domain: `AuthViewModel` uses `AuthService`; `WalletDetailViewModel` uses `CsvExporter` and repositories directly; `SettingsViewModel` uses `UserPreferences`; `CategoryListScreen.kt` contains its own view model. | Same reason. Fix each when its screen is touched. | P2 | 2, 3 |
| A6 | Magic category ids `"settlement"`, `"transfer"`, `"default"` with no matching rows. | Transfers and settlements show no category; easy to break. | P1 | 1 (1.13) |
| A7 | Currencies are global, not per user, and not in the backup. Rates are relative to a default that cannot change. | Two accounts on one device share and overwrite rates. Decide per Q4. | P1 | 1, 2 |
| A8 | Balances are stored, not derived, and the opening balance is not a transaction. | A wrong balance cannot be detected or repaired from history. | P2 | 5 |
| A9 | Repository methods that return a `Flow` are `suspend` and resolve the user id once. | The flow keeps the old user's data after an account switch in the same process. Use `flatMapLatest` on the current user. | P1 | 1 (with 1.1) |
| A10 | `MIGRATION_2_3` and `MIGRATION_3_4` carry two 45-line copies of the category list. | Noise only. Leave as is unless Q7 allows a new baseline. | P2 | none |
| A11 | `androidx.security:security-crypto` `1.1.0-alpha06`. The library is deprecated upstream. | The database key depends on it. Plan a move to a Keystore-wrapped key with a tested upgrade path; do not change it casually. | P1 | 4 |
| A12 | Done. The app has no sign-in any more. `AuthorizationClient` (`play-services-auth` 22) gives the permission for the Drive folder, and `DriveClient` makes the requests without Google's client libraries. | Google removed the old sign-in classes from version 22 on. | done | 4 |
| A13 | kapt for Hilt and Room. | Slower builds; KSP is supported by both. | P2 | any |
| A14 | Library versions from late 2024 (Compose BOM 2024.09.02, Navigation 2.8.0, Lifecycle 2.8.5, Hilt 2.52), `android.enableJetifier=true`, versions written inline in `app/build.gradle.kts` next to the catalog. | Routine. Update in one PR after Phase 0, with the instrumented job as the safety net. | P2 | after 0 |
| A15 | Timestamps and `UUID`s are generated inside models and use cases (`System.currentTimeMillis()` defaults). | Tests cannot control time. Inject a clock where a test needs it. | P2 | as needed |
| A16 | Soft delete everywhere, with no purge. | Deleted rows stay forever and travel in backups (currently filtered on read, so backups skip them; restore then hard-deletes). Decide whether soft delete is needed at all. | P2 | 2 |
| A17 | Single `:app` module. | Fine at this size. Do not split until build time or team size asks for it. | none | none |

---

## 5. Risks and open questions

### 5.1 Risks

| Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|
| The rebuilt currency entity differs from the table on the owner's device, and Room refuses to open the database. | Medium | High for the owner's data | Tasks 0.1, 0.2, 0.8. Back up to Drive first. `DatabaseRecovery` does not cover this case: a schema mismatch is not a decryption error, so the app would crash at start rather than quarantine. |
| Defect 1 has already put real data under a guest id. | Medium, if Google sign-in was ever used | Medium: data is hidden, not lost | Task 1.2. Do not ship a fix for 1.1 without it. |
| `MIGRATION_6_7` estimates for old cross-currency transfers are wrong by more than rounding. | Low to medium | Low: only on delete or edit of those rows | Covered in the 0.5 test; mention in release notes; A8 gives a real repair later. |
| Losing the Keystore key (device restore, some OEM updates) makes the database unreadable. | Low | High without a Drive backup | Already quarantined, not deleted. Add a backup reminder and scheduled backup (Phase 5). |
| First minified build breaks at run time (Hilt, serialization, SQLCipher JNI, Drive client reflection). | Medium | Medium | Task 0.7 early, 4.3 before release. |
| Connecting Google Drive fails on the Play-signed build. | High if 4.2 is skipped | High | Task 4.2. |
| Play review asks for account deletion, a privacy policy, or OAuth verification. | High | Schedule | Tasks 2.7, 4.5, 4.2. Start the consent-screen step early; it can take weeks. |
| No Android SDK in the agent environment. | Certain | Slower feedback | Everything is validated in CI. Keep CI fast, and keep the emulator job reliable (cache the AVD, one API level per PR). |

### 5.2 Questions for the owner

- **Q1. What is a "debt"?** In the code it is a transfer between two of the user's own wallets with a flag. If it should mean money owed to or by another person, the model needs a counterparty and partial payments (task 2.8, L). If the current meaning is intended, 2.8 disappears.
- **Q2. Can the default currency change after first use?** Allowing it means re-basing every rate and deciding what historical `amount_in_default_currency` values mean. Fixing it at first launch (chosen in onboarding) is much simpler.
- **Q3. What should happen to guest data when the user signs in with Google?** Move it to the account, keep it separate, or ask each time. This also decides how task 1.2 repairs existing data.
- **Q4. Are currencies and rates per user or per device?** This decides whether they go into the backup as data to restore or only as a list to fill gaps (task 1.11).
- **Q5. May a wallet balance be edited directly?** If yes, as an adjustment transaction or a silent overwrite.
- **Q6. What does deleting a wallet do to its transactions,** especially transfers whose other side is a wallet that stays?
- **Q7. Does any install exist with real data at a database version below 7,** other than your own device? If none, tests for versions 1 to 5 can be skipped and `DataMigrationHelper` can go.
- **Q8. Do you need currencies with 0 or 3 decimal places?** The code rounds everything to 2.
- **Q9. Is a third-party crash-reporting SDK acceptable in a finance app that otherwise sends nothing off the device?** The answer shapes the privacy policy.
- **Q10. Branching.** `main` holds only a README. Proposal: PR this branch into `dev/v0.1` now, merge `dev/v0.1` into `main` at M1, protect both, tag releases from `main`.
- **Q11. Which currency files win,** yours or the rebuilt ones (task 0.1)?
- **Q12. Target for 1.0:** personal use and sideloading, or a public Play listing? If the first, Phase 4 shrinks to signing, R8 and versioning.
- **Q13. Is the OAuth client id in `strings.xml` (`372990766518-...`) on a Google Cloud project you still control,** with the debug SHA-1 registered? CI and other machines sign debug builds with a different key, so Google sign-in only works on builds from your machine today.

- **Q14. May the app fetch exchange rates from the internet?** Answered: yes. It uses the open access endpoint of ExchangeRate-API (no key, daily rates, a credit link is required). Daily updates are off until turned on.
- **Q15. Should there be a home-screen widget?** Answered: yes. It shows the total balance, and no amount while app lock is on.
- **Q16. Which languages should the app speak?** Answered: English and the nine others with the most speakers (Chinese, Hindi, Spanish, Arabic, French, Bengali, Portuguese, Russian, Indonesian).

### 5.3 Assumptions used while the questions are open

Work on this branch went ahead using the defaults below. Each one is the safer or smaller option. If your answer is different, the item listed is what has to change.

| Q | Default used | Affects |
|---|---|---|
| Q1 | Answered: debts also cover other people. They are records of their own, with part payments. The flagged transfer between two of your own wallets stays as it was. | 2.8 |
| Q2 | The default currency **can** be changed. Every rate is re-based in one transaction. Reports and the dashboard convert at **current** rates from each transaction's own currency. The stored `amount_in_default_currency` is a record of the value at the time the transaction was written. | 1.9, 2.3 |
| Q3 | No longer applies: there are no accounts. The data belongs to the phone and has one owner (`DataOwner`). An update goes on with the data that was shown before, and rows left as `ORPHANED_DATA` by migration 1→2 join it. Data of another account stays and can be saved or deleted on the backup screen. | 1.2, 2.9 |
| Q4 | Currencies and rates are per device. Backups include currencies. A restore adds the ones that are missing and never overwrites a local rate. | 1.11 |
| Q5 | Changing a wallet's balance on the edit screen writes an **adjustment** transaction (income or expense, category "Balance adjustment"). It never overwrites the balance silently. | 1.6 |
| Q6 | Deleting a wallet soft-deletes the wallet and its own income and expense rows. Transfers to or from wallets that remain are kept, and the remaining wallet's balance is unchanged. The confirmation dialog says this. | 2.1 |
| Q7 | Only the owner's device has data below version 7. Migrations 1 to 5 stay but get no new tests. | 3.2 |
| Q8 | Everything stays at 2 decimal places. | 3.1 |
| Q9 | No third-party crash SDK. Android vitals only. | 4.6 |
| Q10 | Nothing is merged on this branch's behalf. The owner opens or approves the PR. | 0.9 |
| Q11 | The rebuilt currency files stay until the owner says otherwise. | 0.1 |
| Q12 | Aim for a public Play listing. Steps that need the owner's accounts are listed in section 7 and not done. | 4.x |
| Q13 | Owner to confirm. | 4.2 |

Smaller decisions made during Phase 3 and the review that followed it. Say so if any of
them is not what you want.

- **Home and tabs.** Home, Reports, Debts and Settings are tabs. The portrait lock is gone.
- **Charts.** Spending by category is a ranked list of bars, not a donut: thirty categories
  can't be told apart by color. The period chart has at most 14 steps. Category totals
  and the chart convert at today's rates.
- **Amounts.** "1,500" and "1.500" are refused, because they mean different things in
  different countries. A transfer that overdraws a wallet shows a warning but is allowed.
- **Transfers.** Editing only the amount keeps the rate the transfer was made at. The
  description is optional, except for a debt.
- **First start.** The currency of the phone's region is suggested. "Start" makes it the default
  and creates a wallet with the name "Cash". A new database has no currency of its own, and that
  is how the app knows that it was not set up yet.
- **Restore.** The first screen offers it for an app without data, without a warning because
  nothing can be replaced. The currencies then come from the backup. Later the backup screen
  offers it, with a warning.
- **Google Drive.** The app asks for permission when "Connect Google Drive" is tapped, and never
  before. Disconnecting makes it forget the account and leaves the permission, because Google may
  delete the backups of an app that has none. Only "Delete all my data" gives the permission
  back, and only after deleting the backups there.
- **Delete all my data** keeps the theme, the language and the app lock, and ends on the first
  screen.
- **Categories.** The type of a category can't be changed after it is created. A deleted
  category keeps its name in history and in backups.
- **Currencies.** A currency with no usable rate is left unconverted in totals.
- **Encryption key.** If the key can't be read, it is tried again, and the unreadable file is
  kept before a new one is made.
- **Automatic backups** are off until turned on, use Wi-Fi only unless changed, and never run
  for an app without wallets, so they can't push out good backups.
- **Backup files** are not encrypted. The screen says so.
- **Undoing a restore** is possible for 7 days. The replaced data stays in the encrypted database.
- **Recurring transactions** are added when the app is opened, not in the background, at the
  exchange rate of that moment. A rule whose wallet was deleted is paused. Dates that pass
  during a pause are skipped.
- **Debts with people.** The amount, wallet and date can't be changed after saving; delete the debt and
  add it again. Payments are in the debt's currency and go through a wallet in that currency, or none.
  Their transactions can only be changed from the debt. There are no reminders.
- **Budgets** are per category and calendar month. A budget keeps the currency it was set in.
- **Reports** compare a period that is still going on with the same part of the one before.
- **Widget.** One size-adjustable widget with the total, updated whenever the app is left. It has no
  button for adding a transaction.
- **Languages.** The app follows the device unless a language is chosen in Settings. Portuguese is
  Brazilian and Chinese is simplified. Names the user typed are not translated, and the name of
  a currency stays in the language it was added in. The translations need a native speaker's
  review (O12).
- **App lock.** Leaving the app locks it at once. Only the screens the app itself opens (Google's
  permission, sharing, a file picker) leave 30 seconds to come back.
- **Backups of several phones.** Each phone clears away only its own old backups on Drive.
- **After lost data.** When the database could not be read and a new one was started, automatic
  backups wait until a backup is restored or made by hand.
- **Recurring transactions from the past.** A first date that makes more than one transaction due
  asks before it adds them.
- **CSV export** uses English headers and ISO dates in every language, so files stay
  readable by other programs.

---

## 6. Next two weeks

In order. Items 1 to 3 need the owner; the rest can be done by anyone with CI access.

1. **Owner:** back up to Drive from the current installed build, then diff the eight rebuilt currency files against the local originals and answer Q11.
2. **Owner:** answer Q1, Q3 and Q7. They gate the largest items in Phases 1 and 2.
3. **Owner:** build the branch on your own machine and install it over the real data; confirm it opens with correct balances (task 0.8). Do not use a CI-built APK for this: its signing key differs, so it cannot update the installed app.
4. Turn on schema export, commit `7.json`, fix the `androidTest` dependencies and runner (tasks 0.3, 0.4).
5. Write the 6→7 migration test and add the emulator job (tasks 0.5, 0.6).
6. Add `lintDebug` and a minified `assembleRelease` to CI; fix what breaks (task 0.7).
7. Open the PR into `dev/v0.1` and merge once 1 to 6 are green (task 0.9).
8. Reproduce defect 1 on a device, then fix it together with session persistence (tasks 1.1, 1.3). Hold the release of that fix until the repair in 1.2 is decided (Q3).
9. `BigDecimal` amount entry with the shared parser and tests (task 1.4).
10. Fix transaction edit so it keeps debt flags and transfer direction (task 1.5).
11. Correct the README status list and archive the root-level report files (task 0.10).

---

## 7. Steps only the owner can do

These need your accounts, keys or device. Nothing here was attempted on the branch.

| # | Step | Why | Plan task |
|---|---|---|---|
| O1 | Back up to Drive from the build you use today. | Safety net before installing anything new over real data. | 0.8 |
| O2 | Diff the eight rebuilt currency files against your local originals; say which version wins. | They were rebuilt because the originals were never pushed. | 0.1, Q11 |
| O3 | Build the branch on your machine and install it over your real data. Check balances, a cross-currency transfer, a debt and its settlement. | A CI-built APK has a different signing key and can't update the installed app. Migrations 6→7 and 7→8 run on first open. | 0.8, 4.10 |
| O4 | Answer the questions in 5.2, or confirm the defaults in 5.3. | Q1 and Q14 are answered. | 5.2 |
| O5 | Create an upload keystore, keep it outside the repo, and add the four release secrets to GitHub (`RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`). | `release.yml` refuses to build without them. | 4.1, 4.7 |
| O6 | In Google Cloud, add the SHA-1 of the upload key and (after the first Play upload) of the Play app-signing key to the Android OAuth client. Publish the OAuth consent screen. | Without both, connecting Google Drive fails in release builds with status 10. | 4.2 |
| O7 | Create the Play Console listing: icon, screenshots, descriptions, content rating, Data safety form (answers follow `docs/PRIVACY.md`). | Play requirement. | 4.8, 4.5 |
| O8 | Review `docs/PRIVACY.md`, add a contact email, and host it at a public URL. | Play needs a privacy policy URL. | 4.5 |
| O9 | Merge: open the PR from `claude/focused-babbage-olncfo` into `dev/v0.1` when you're happy. | Nothing is merged on your behalf (Q10). | 0.9 |
| O11 | With TalkBack on, and again with the largest font size: start for the first time, create a wallet, add an expense, transfer, back up. | The labels are in the code, but nobody has listened to them on a device. | 3.6 |
| O12 | Have a native speaker read each translation you publish. | They were machine-made; a wrong word in a finance app costs trust. | none |
| O13 | Try Google Drive on a phone, step by step as described below. | It needs Google Play services, a Google account and a registered signing key, so neither CI nor the tests can do it. | 4.2, A12 |
| O10 | Choose a license. | README says "not yet chosen". | none |

### Trying Google Drive on a phone (O13)

Use a build that is signed with a key registered in Google Cloud (O6), first a debug build and
then the minified one, because the shrinker could remove something that is only missed here.

1. **Update.** Install the new version over the one you use today, signed in with Google there. It
   opens with the same wallets. Settings, Backup and restore shows your address and your backups,
   and Google asks nothing.
2. **Automatic backup.** Leave "Every day" on and look a day later: "Last backup" has a new time.
3. **First connection.** On a phone without the app's data, start, open Backup and restore and tap
   "Connect Google Drive". With several accounts on the phone, Google asks which one. It asks for
   permission for the app's own data in Drive and nothing else. The right address is shown
   afterwards. It comes from Drive itself, and Google does not promise it in every case: if the app
   says that Google Drive didn't respond as expected, that is the place to look.
4. **Saying no.** Close Google's question once, and once leave the box for the permission empty.
   The app goes on working, and in the second case says what is missing.
5. **The daily things.** Back up, restore a backup and undo it, delete a backup.
6. **Disconnect and connect the same account.** The backups are still in the list.
7. **Take the permission away** at <https://myaccount.google.com/permissions> while the app is
   connected. The backup screen then offers "Allow access", and that repairs it. Look whether the
   backups are still there: Google's help says that an app's hidden folder is deleted when the app
   is removed in the settings of Drive, but not what happens here.
8. **`revokeAccess`.** The app calls it only after deleting the backups. To learn whether they
   would survive it, make a test build in which "Disconnect" calls `giveBackPermission()` instead
   of `disconnect()`, back up, disconnect and connect again.
9. **Airplane mode.** "Back up now" says that there is no connection, and nothing is lost.
10. **A full Drive**, with a test account: the app says so.
11. **Delete all my data**, once without the box for the Drive backups and once with it. Without
    it, connecting again finds the backups. With it they are gone, and the app is no longer listed
    at <https://myaccount.google.com/permissions>. Both times the app ends on its first screen.
12. **A new phone.** "I have a backup" restores from Google Drive and from a file. Use a backup of
    the version you have today too: it is of the oldest format.

## 8. Progress on this branch

Done on `claude/focused-babbage-olncfo` and checked by CI (debug build, unit tests, lint,
minified release build, schema check, instrumented tests on an API 34 emulator).
Nothing has been tried on a physical device.

| Phase | Done | Not done, and why |
|---|---|---|
| 0 | 0.3 schemas (4 to 8 committed; 4 to 6 rebuilt from the migrations), 0.4 instrumented setup, 0.5 migration tests (5→8, 6→7, 7→8, open with Room), 0.6 emulator job, 0.7 lint and minified release in CI, 0.10 README and archive | 0.1, 0.2, 0.8, 0.9 need the owner (section 7). The old `CreateWalletFlowTest` was removed: it drove the real app and could not pass on CI. A new UI test should use fakes. |
| 1 | 1.1 to 1.16 | The two-user instrumented test from the acceptance list is not written yet; the unit tests cover the identity logic. A Double-ban lint rule is not added. |
| 2 | 2.1 delete wallet, 2.2 app lock, 2.3 default currency change, 2.4 received amount on transfers, 2.5 filters (type, period, category), 2.6 backup management, 2.7 delete all data, 2.8 debts with people, 2.9 and 2.10 dead code | 2.7 gives the permission back (`revokeAccess`) only together with deleting the Drive backups. |
| 3 | 3.1 all text in string resources, checked by CI; dates and amounts in the device's format. 3.2 one place turns errors into messages; exception text is never shown. 3.3 bottom navigation. 3.4 charts and custom date range. 3.5 loading, empty and error states. 3.6 labels, headings, touch targets, landscape. 3.7 typed routes. Screenshot tests in light and dark; one emulator test of the main flow | Decimal places per currency (Q8 default). The TalkBack pass and font scale 200% need a person with a device (section 7, O11). |
| 4 | 4.3 shrinker rules reduced to what the libraries do not cover, and the minified app is used on an emulator in CI (the first start, a wallet, a restart). 4.4 version from `BuildConfig` and `VERSION_CODE`. 4.5 draft privacy policy and a short version inside the app. 4.6 no SDK (Q9). 4.7 release workflow. 4.9 security pass, see below. Actions are pinned to commits; Dependabot is set up | 4.1, 4.2, 4.8 need the owner. 4.10 needs the owner's phone. Google Drive in a minified build can't be tested in CI. |
| 5 | Scheduled backup, backup files (save and restore), budgets, recurring transactions, all-wallet transaction list, comparison with the period before, online exchange rates, ten languages with right-to-left layout, balance widget | Import from other apps' CSV files: which format. Opening balance as a transaction and multi-device sync: not started. |

### Review after Phase 3

A second review of the whole app found 21 problems. Fixed: silent replacement of data by a
restore after sign-in, ambiguous amounts, double saves, lost screens after unlocking, missing
received amounts and id clashes in old backups, rate rounding, transfers from deleted
wallets, key-store resets, last-backup time shared between accounts, sign-out that came back,
silent lock errors, and missing tests for signing in and out.

The follow-ups from that review are done as well: undo for restores and deletes, Drive
permission from the backup screen, indices, long lists read in steps, backup files, the
comparison with the period before, pinned actions, and cancellation in use cases.

### Review of the finished app

Four reviewers read the whole app: money and data, screens and state, wording and
accessibility, security and release. The more serious findings, all fixed:

- A debt between wallets could be settled twice, and saving a recurring transaction could add one again.
- Changing a wallet's name could undo a transaction that was booked while the form was open.
- A second tap on Back while a screen was closing could leave the app blank.
- A currency could be deleted while a budget or a debt used it.
- Android's device backup brought a Google sign-in back without its data.
- Backups of a new or repaired phone could push out the good ones of another.
- "Delete all my data" left exported files and set-aside databases behind.
- Data that a restore replaced could stay longer than 7 days.

The smaller ones are fixed too: search for %, _ and letters beyond A to Z, forms that forgot
what was typed when Android closed the app, the undo message that vanished on rotation, a
minus for keyboards without one, marks besides colour in charts and chips, and wording in all
ten languages. The repositories are now tested on a real database, and screenshots are
compared pixel by pixel.

### Security pass (4.9)

| Checked | Result |
|---|---|
| Exported components | Of the app's own, only `MainActivity`. Libraries add a few more (WorkManager, Google Play services, profile installer), each limited by a permission. The `FileProvider` is not exported and shares only the export folder in the cache. |
| Android device backup | Off, and so is the transfer to a new phone. Settings without their data only did harm. |
| Logs | Release builds have no debug logs. What is left names no accounts, amounts or descriptions, and no address of a request to Google Drive. |
| Google Drive | The permission covers the app's own hidden folder only. The tokens are neither stored nor logged. Requests follow no redirects, and what is read has a size limit. |
| Files | CSV exports live in the private cache and are deleted after a day, or with all data. Backup files are written only where the user says. |
| Screens | Screenshots and the recent-apps preview are blocked while app lock is on. |
| Workflows | The CI workflow has no secrets and may only read the repository. The release workflow needs four secrets and creates the release with GitHub's own tool. |
| Still open | `security-crypto`, which protects the database key, is no longer developed (A11). Replacing it needs a tested way to carry existing keys over, and a test on a real phone. |
