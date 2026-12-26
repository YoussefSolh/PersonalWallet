# Pennyjot

An Android app for keeping track of your own money: wallets in several currencies, income and
expenses, budgets, reports and debts. It works without an account, has no ads and no tracking,
and keeps your data in an encrypted database on your phone.

<p>
  <img src="app/src/test/screenshots/home_light.png" width="24%" alt="Home: the total balance, what was spent this month, and the latest transactions">
  <img src="app/src/test/screenshots/wallet_detail_light.png" width="24%" alt="A wallet: its balance and its latest income, expenses and transfers">
  <img src="app/src/test/screenshots/reports_light.png" width="24%" alt="Reports: the income and expenses of a month as numbers and as a chart">
  <img src="app/src/test/screenshots/budgets_light.png" width="24%" alt="Budgets: what is spent and what is left in three categories">
</p>

The app is not in a store yet. [CHANGELOG.md](CHANGELOG.md) says what each version brings,
[docs/ROADMAP.md](docs/ROADMAP.md) what comes next, and [docs/DECISIONS.md](docs/DECISIONS.md) why
the app behaves the way it does.

## What it does

- **Home** answers what you open the app for: how much there is, how much of it is left until pay day,
  what you spent this month compared with the last one, which budgets are nearly used up, what is due,
  and what you entered last.
- **Wallets** in any currency, and their total in the currency you choose. One can be compared with
  the balance at the bank or with the cash you counted.
- **Kinds of accounts**: cash, bank and savings accounts, prepaid cards, e-wallets. Debit cards belong to their account, and
  a savings account shows about how much interest to expect.
- **Credit cards** with a limit, a statement day and a due day: what you owe, what is still available, each
  bill, and a reminder before it is due. A purchase can be paid in instalments.
- **Income, expenses and transfers** with categories and subcategories, search and filters. An
  expense takes an amount, a tap on a category and Save, and what you enter often is suggested.
  A transfer can have a fee. Saving and deleting can be undone, and what was deleted can be put back
  for 30 days. One receipt can be split into several categories, and tags hold together what belongs
  to a holiday, for example, with what it cost in all.
- **Recurring transactions**, such as rent or a salary, are added by themselves when they are due,
  for good, until a day or a number of times. A bill can ask first, and reminders come if you want
  them.
- **Budgets** for a category or for everything you spend, for a month, a week or two weeks, with what
  is left for each day.
- **Savings goals** with an amount and, if you like, a date. The app says what to put aside each month
  and whether you are on track. The money stays part of your total, apart from your everyday wallets.
- **The next twelve months**: a line and a table of what your balance may be, from bills, instalments, debts and
  your average spending. It is an estimate, and says so. For the next five weeks, the app says when planned payments
  may take an account below zero.
- **Subscriptions** among your recurring expenses, with what they cost per month and per year.
- **Loans**: what is left, about when the last payment is due, how much of each one is interest, and what paying more would
  change.
- **Everything you own** on one page: money, things such as a car or gold with the value you enter, and what others owe
  you, less what you owe.
- **Reports** for a week, a month, a year or any dates, compared with the period before. A category
  opens up into its subcategories, and each number leads to its transactions. A look back at a year can be shared as a
  picture.
- **Debts** with other people, with part payments and due dates. Each person has a page. One payment
  can go to several debts, and a summary can be sent to them as text or as a picture. An expense can be split with
  friends: only your part counts as spent, and theirs become debts.
- **Saving in a group** in which everybody pays in the same amount and one person at a time gets all of it: whose turn it is,
  and who has not paid yet.
- **Photos** of receipts on transactions and debts. They are encrypted on the phone and part of
  the backups.
- **Exchange rates** you enter yourself, or updated once a day if you turn that on. A currency can have a
  second rate, for countries with an official one and another that people get.
- **Backups** to a folder of your choice or to your Google Drive, automatically or by hand, or to a
  file. The app says when your data isn't safe, and why. A restore can be undone for 7 days. Google is
  involved only if you use Drive. A password that only you know can lock them;
  [docs/BACKUP_FORMAT.md](docs/BACKUP_FORMAT.md) says how, and how to open them without the app.
- **Import** of transactions from CSV, OFX and QIF files of other apps and of banks. The last one can be undone. A wallet can
  also be matched with such a file, to find what is missing on either side.
- **Export** of everything into one file, as tables for a spreadsheet, or of the transactions of one
  wallet.
- **Reports as PDF** of a month, a year or any dates, with every transaction if you want.
- **Privacy**: app lock with fingerprint, face or the phone's PIN, an eye that hides all amounts, and
  a button that deletes all your data. [docs/PRIVACY.md](docs/PRIVACY.md) says what leaves the phone,
  and when.
- **Home-screen widgets**: the total balance, what is left until pay day, and budgets. Two of them have
  a button for a new expense. They show no amount while app lock is on or amounts are hidden. A long
  press on the app's icon adds an expense or income, too.
- **Tablets and unfolded phones** show a list and what you open from it beside each other.
- **Ten languages**: Arabic, Bengali, Chinese, English, French, Hindi, Indonesian, Portuguese,
  Russian and Spanish. Light and dark theme, labels for screen readers, right-to-left layout.

## Build it

You need JDK 21 or later and the Android SDK; a current Android Studio brings both. The app runs
on Android 7 (API 24) and later.

```bash
./gradlew assembleDebug                  # the app, for your phone or an emulator
./gradlew testDebugUnitTest              # unit tests, which also draw the screens
./gradlew lintDebug                      # lint; app/lint.xml says what it need not mind
./gradlew connectedDebugAndroidTest      # database upgrades and the main flow, on an emulator
python3 scripts/check_hardcoded_text.py  # text for people belongs in the string resources
```

**How quick it is** after ten years of use, with 20,000 transactions, shows a build that fills itself with
them. It replaces the app on the connected phone or emulator and deletes its data:

```bash
./gradlew :app:assembleBenchmarkRelease :baselineprofile:assembleBenchmarkRelease
python3 scripts/measure.py app/build/outputs/apk/benchmarkRelease/app-benchmarkRelease.apk \
  baselineprofile/build/outputs/apk/benchmarkRelease/baselineprofile-benchmarkRelease.apk
```

**Pictures of the screens.** The unit tests draw the main screens in light and dark and compare
them with the images in `app/src/test/screenshots`. When you change a screen on purpose, look at
the new image in `app/build/outputs/roborazzi` (or in the `screenshots` artifact of the CI run) and
copy `NAME_actual.png` over `NAME.png`. The images come from Linux; another system may draw text
slightly differently.

**Ways through the app.** `FirstDayTest` and `FirstMonthTest` use the whole app like a person who
has just installed it, from screen to screen and by what stands on them. They run without a phone,
where a dialog with a text field never comes to rest, so they go round those.

**Google Drive.** Backups to Drive only work in a build that Google knows: a Google Cloud project
with the Drive API turned on needs an Android OAuth client with the package name and the SHA-1 of
the signing key (`./gradlew signingReport` shows it). Debug and release builds have different keys.
Everything else works without it.

## Work on it

Kotlin, Jetpack Compose (Material 3), Hilt, Room with SQLCipher, DataStore and WorkManager.

```
app/src/main/java/com/youssefsolh/personalwallet/
  data/          database, backups, Drive, exchange rates, repositories
  domain/        models, business rules and repository interfaces, without Android classes
  presentation/  screens, view models, navigation, app lock
  ui/            colours, type and the start screen
  widget/        the home-screen widgets
  di/            Hilt modules
app/src/testShared/  the data of ten years, for tests and for measuring
app/schemas/     the layout of each database version
baselineprofile/ measures the app from outside and makes its baseline profile
scripts/         checks that CI runs, a tool that opens locked backups, and one that renames the app
docs/            roadmap, decisions, privacy policy, how to release, what Google asks for
design/          the icon, and the script that draws it
store/           texts and pictures for the store
website/         the pages for the people who use the app, and the script that builds them
```

What the code relies on:

- **Amounts** are `BigDecimal`, stored as text, never `Double`. How one is written depends on its
  currency's `MoneyUnit`, the symbol and the decimals. Forms keep an amount as plain text such as
  `1234.5`, which means the same in every language; `AmountField` shows it the way the user writes it.
- **Balances** change in the same database transaction as the entry behind them. Changing a balance
  by hand adds a "Balance adjustment" entry, so the history still adds up.
- **Transfers** store the amount that arrived, so that editing or deleting one takes back exactly that.
- **Totals and reports** convert at today's rates. Each entry also keeps the rate of its own day.
- **The database**: a changed table needs a higher version, a `Migration`, its schema in
  `app/schemas/` and a test in `WalletDatabaseMigrationTest`.
- **Texts** are in `app/src/main/res/values`, and in a `values-xx` folder for every other language;
  lint fails when one is missing. The translations were machine-made and still need a native
  speaker's review. A new language also needs a value in `AppLanguage`, its own name as
  `language_xx`, a line in `res/xml/locales_config.xml` and one in `localeFilters` in
  `app/build.gradle.kts`.

Every pull request is checked by [Android CI](.github/workflows/android-ci.yml): the commands above,
the images, the schemas, and the shrunk release version in use on emulators with Android 7, 14, 16
and 17. [docs/RELEASING.md](docs/RELEASING.md) describes how a release is made.

Found a security problem? Please report it privately: [SECURITY.md](SECURITY.md).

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

The name and the icon of the app are not covered by the license. A changed version
needs a name and an icon of its own.

The app uses Google's client library for Play services, which is not free software. So that the app
can still be shared together with it, this applies as well:

> **Additional permission under GNU GPL version 3 section 7**
>
> If you modify this Program, or any covered work, by linking or combining it with the Google Play
> services client library (or a modified version of that library), containing parts covered by the
> terms of the Android Software Development Kit License Agreement, the licensors of this Program
> grant you additional permission to convey the resulting work.
