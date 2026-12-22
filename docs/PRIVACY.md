# Personal Wallet privacy policy

_Draft for the owner to review before publishing. Last updated: 22 December 2026._

Personal Wallet is a personal finance app for Android. It keeps track of your wallets,
transactions, transfers and debts. This policy explains what the app does with your data.

## What the app stores

- **Your financial records**: wallets, balances, transactions, categories, currencies and
  exchange rates you enter. They are stored only on your device, in a database encrypted
  with a key held in the Android Keystore.
- **Your Google account details** (only if you sign in with Google): your account id, email
  address, name and profile photo. The app uses them to keep your records separate from
  other accounts on the same device and to show who is signed in.
- **App settings**: theme, app lock on or off, the time of your last backup, and a random
  id for guest mode.

## What leaves your device

- **Google Drive backups.** If you sign in with Google and back up, the app uploads a copy
  of your financial records to the hidden app folder of **your own** Google Drive
  (the `drive.appdata` scope). The app cannot see any other files in your Drive, and
  the developer cannot see your backups. The newest five backups are kept.
- **Google Sign-In.** Signing in goes through Google Play services under Google's own
  privacy policy.

Nothing else is sent anywhere. The app has no analytics, advertising or crash-reporting
SDKs and does not sell or share your data.

## Exports

When you export transactions to CSV, the file is created on your device and shared only
with the app you choose in the share sheet.

## Device backups

Android's own device backup does not include the encrypted database or its key, because
they cannot be read on another device. Use the in-app Google Drive backup instead.

## Deleting your data

- **Settings > Delete all my data** permanently removes your wallets, transactions and
  custom categories from the device and, if you tick the option, your Google Drive backups.
- Individual backups can be deleted in **Settings > Backup & restore**.
- Uninstalling the app removes everything stored on the device.
- You can also remove the app's Drive data from Google Drive settings
  (Settings > Manage apps > Personal Wallet > Delete hidden app data), and revoke the app's
  access at <https://myaccount.google.com/permissions>.

## Children

The app is not directed at children under 13.

## Changes

Changes to this policy will be published at the same address with a new date.

## Contact

_Owner to add a contact email address before publishing._
