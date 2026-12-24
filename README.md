# Personal Wallet

An Android app for tracking personal money across several wallets and currencies.
Data stays on the device in an encrypted database; signed-in users can back up to the
private app folder of their own Google Drive.

Kotlin · Jetpack Compose (Material 3) · Hilt · Room + SQLCipher · DataStore · WorkManager ·
Google Sign-In · Drive API · minSdk 24, compileSdk 36.

## Features

- **Wallets** in any currency, with balances kept exact (`BigDecimal`, never `Double`).
  Editing a balance records a "Balance adjustment" transaction so history still adds up;
  a wallet's currency is locked once it has transactions. Deleting a wallet removes its
  own income and expenses and keeps transfers to other wallets.
- **Transactions**: income, expense and transfer, with categories, search and filters
  (type, period, category). Each row records the currency, the default currency, the
  rate and the converted amount at the time it was written. A deleted transaction can be
  brought back. One list shows the transactions of all wallets.
- **Recurring transactions**: rent, a salary or a subscription is added by itself on each due
  date, the next time the app is opened. A rule can be paused.
- **Budgets**: a monthly limit per category, with what is spent and what is left.
- **Transfers between currencies** convert at the stored rate; the amount actually
  received can be overridden. Edits and deletes reverse exactly what was credited.
- **Debts with people**: money you lent or borrowed, with part payments, a due date and
  totals of who owes whom. It can go through a wallet, and is never counted as income or
  spending. A **transfer between your own wallets** can be marked as a debt too, and settled
  later; a settled debt can't be deleted before its settlement.
- **Currencies**: add your own with manual rates, and change the default currency
  (all rates are re-based so cross rates don't move). A rate is shown in both directions
  while you type it.
  Rates can be updated online, once a day or on request (off by default, no account needed);
  rates you set yourself are never changed.
- **Reports** for a week, month, year or any date range: income against expenses as a
  chart or a table, and spending ranked by category, converted to the default currency at
  current rates, and compared with the period before.
- **Accounts**: guest mode, or Google sign-in. On first Google sign-in the app offers to
  move guest data to the account, and to restore a backup if that can't replace anything
  without saying so. The session is remembered across restarts.
- **Backups** to Google Drive (`drive.appdata` scope): the newest 5 are kept, each can be
  restored (after confirmation) or deleted. They can be made automatically every day or
  week. A backup can also be saved to, and restored from, a file. What a restore replaced is
  kept for 7 days, so a restore can be undone.
- **Privacy and security**: encrypted database (key in the Android Keystore), optional
  app lock with fingerprint, face or device PIN, screenshots blocked while the lock is on,
  CSV export via the share sheet, and "Delete all my data" in Settings.
  See [docs/PRIVACY.md](docs/PRIVACY.md).

- **Home-screen widget** with the total balance. While app lock is on it shows no amount.
- **Ten languages**: English, Chinese (simplified), Hindi, Spanish, Arabic (right to left),
  French, Bengali, Portuguese, Russian and Indonesian. The app follows the device or a choice
  in Settings.
- **Accessibility**: labels and headings for screen readers, 48dp touch targets, amounts
  never told apart by color alone, light and dark themes, any orientation.

## Status

Version 0.1.0, in development. The plan, current state and open questions are in
[docs/DEVELOPMENT_PLAN.md](docs/DEVELOPMENT_PLAN.md). Not yet released on Google Play.

## Build

Requirements: JDK 17 and the Android SDK (Android Studio Narwhal 3 Feature Drop, 2025.1.3, or later).

```bash
./gradlew assembleDebug            # debug APK
./gradlew testDebugUnitTest        # JVM unit tests and screenshots
./gradlew lintDebug                # lint against app/lint-baseline.xml
./gradlew connectedDebugAndroidTest  # migrations and the main flow, on a device or emulator
python3 scripts/check_hardcoded_text.py  # UI text belongs in res/values/strings.xml
```

The unit tests draw the main screens in light and dark and compare them with the images in
`app/src/test/screenshots`. When you change a screen on purpose, take the new image from
the `screenshots` artifact of the CI run (or `app/build/outputs/roborazzi`), check it, and
copy `NAME_actual.png` over `NAME.png`. The images are recorded on CI's Linux machines;
another system may draw text slightly differently.

Google sign-in needs an OAuth client in Google Cloud with this app's package name and the
SHA-1 of the signing key (debug and release are different keys).

### Release signing

Release builds are signed when these are set, either as environment variables or as keys
in an untracked `keystore.properties` at the project root:

| Environment variable | `keystore.properties` key |
|---|---|
| `RELEASE_STORE_FILE` | `storeFile` |
| `RELEASE_STORE_PASSWORD` | `storePassword` |
| `RELEASE_KEY_ALIAS` | `keyAlias` |
| `RELEASE_KEY_PASSWORD` | `keyPassword` |

Without them, `assembleRelease` falls back to the debug key (useful for CI checks only).
`VERSION_CODE` sets the version code (default 1).

## Translations

English is in `app/src/main/res/values/strings.xml`. Every other language has a `values-xx`
folder with the same names; lint fails the build when one is missing. To add a language, add
its folder, a value in `AppLanguage`, its own name as `language_xx`, and a line in
`res/xml/locales_config.xml`. The translations were machine-made and still need a native
speaker's review.

## CI

`.github/workflows/android-ci.yml` runs on pull requests, and on pushes to `main` and
`dev/**`: a check for UI text outside the string resources, debug build, unit tests, lint,
minified release build, instrumented test compile, checks that Room schemas, the lint
baseline and the screenshots are up to date. On emulators with the oldest supported Android
(API 24) and with API 34 it runs the instrumented tests, and then uses the minified release
build for a moment (`scripts/smoke_release.py`).

`.github/workflows/release.yml` runs on a `v*` tag, which has to match
`versionName`: it builds a signed AAB and APK and attaches them to a draft GitHub release.
Started by hand from the Actions tab, it only builds them and keeps them with the run. It needs the `RELEASE_KEYSTORE_BASE64`,
`RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD` secrets.

## Database

Room schemas are exported to `app/schemas/` and committed. Every schema change needs a
version bump, a `Migration`, and a test in `WalletDatabaseMigrationTest`. Versions 4 to 6
were rebuilt from the migrations, since they were never exported at the time.

## Project layout

```
app/src/main/java/com/youssefsolh/personalwallet/
  data/          Room entities, DAOs, repositories, Drive and auth services
  domain/        models, repository interfaces, use cases, MoneyParser
  presentation/  Compose screens, view models, navigation, app lock
  di/            Hilt modules
scripts/         checks that CI runs
docs/            development plan, privacy policy
```

## License

Copyright (C) 2025-2026 Youssef Solh

Versions up to commit
[22aa9d0](https://github.com/YoussefSolh/PersonalWallet/tree/22aa9d044362d12c2929556f4626ea729f40a3db)
(24 December 2026) were published under the
[MIT license](https://github.com/YoussefSolh/PersonalWallet/blob/22aa9d044362d12c2929556f4626ea729f40a3db/LICENSE)
and stay available under it. Newer versions are under the
[GNU General Public License, version 3](LICENSE): you may use, study, change and share the app, and
whoever passes it on, changed or not, has to pass on the source code under the same license. There
is no warranty.

The name "Personal Wallet" and the app's icon are not covered by the license. A changed version
needs a name and an icon of its own.

The app uses Google's client library for Play services, which is not free software. So that the app
can still be shared together with it, this applies as well:

> **Additional permission under GNU GPL version 3 section 7**
>
> If you modify this Program, or any covered work, by linking or combining it with the Google Play
> services client library (or a modified version of that library), containing parts covered by the
> terms of the Android Software Development Kit License Agreement, the licensors of this Program
> grant you additional permission to convey the resulting work.
