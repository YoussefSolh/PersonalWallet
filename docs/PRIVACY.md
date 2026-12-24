# Personal Wallet privacy policy

_Draft for the owner to review before publishing. Last updated: 24 December 2026._

Personal Wallet is a personal finance app for Android. It keeps track of your wallets,
transactions, transfers and debts. This policy explains what the app does with your data.

## What the app stores

- **Your financial records**: wallets, balances, transactions, debts, categories, budgets,
  recurring transactions, currencies and exchange rates you enter. A debt holds the name you
  type for the other person; the app does not read your contacts. They are stored on your
  device, in an encrypted database. Its key is protected by the Android Keystore.
- **Photos** you add to transactions and debts. You take them with your phone's own camera app
  or choose them in Android's photo picker, so the app needs no permission and cannot see your
  other pictures. The app makes each photo smaller, removes everything a camera hides in the
  file, such as the place, and stores it on your device, encrypted with a key of its own. The
  unencrypted picture from the camera app is deleted as soon as the app has it. Some camera apps
  also keep a copy in your gallery; only you can delete that one.
- **Your Google account details** (only if you sign in with Google): your account id, email
  address and name. The app uses them to keep your records separate from other accounts on
  the same device and to show who is signed in. Google's sign-in component inside the app
  keeps them too, with the web address of your profile photo. The app does not use that
  address and does not load the photo.
- **App settings**: theme, language, app lock on or off, automatic backup choices, daily
  exchange rates on or off, when rates, backups and restores last happened, and a random id
  for this installation, under which guest data is kept. After an import from a file: when it
  was, from which app, how many transactions it had, and which wallets, categories and
  currencies came with it, so that you can undo it.
- **Data replaced by a restore**: when you restore a backup, the records it replaced stay in
  the same encrypted database for 7 days so that you can undo the restore. After that they are
  deleted the next time the app is opened, whether or not anyone is signed in.
- **A database that can't be opened**: if the app can't open its database, for example because
  the key is lost, it does not delete the file. The file stays on your device, still encrypted,
  until you use "Delete all my data" or uninstall the app.

## What leaves your device

- **Google Drive backups.** If you sign in with Google and back up, the app uploads a copy
  of your financial records to the hidden app folder of **your own** Google Drive
  (the `drive.appdata` scope). The app cannot see any other files in your Drive, and
  the developer cannot see your backups. **The app does not encrypt the backups.** They are
  readable files that Google stores with your account, so anyone who can use your Google
  account can read them, for example by restoring them with this app. The newest five backups
  of each device are kept; their file names hold a short code made from the random id, which
  tells your devices apart. Automatic backups are off until you turn them on. Your photos are
  not part of these backups.
- **Google Sign-In.** Signing in goes through Google Play services under Google's own
  privacy policy.
- **Exchange rates.** If you turn on daily updates or tap "Update now", the app downloads a
  public list of rates from exchangerate-api.com. The request is the same for everyone and
  contains nothing about you, your currencies or your records. As with any website, the
  service can see your internet address. This is off until you use it.

Nothing else is sent anywhere. The app has no analytics, advertising or crash-reporting
SDKs and does not sell or share your data.

## Imports

When you import transactions from a file, the app reads the file you choose, on your device. It
keeps the transactions you add, but no copy of the file, and sends nothing of it anywhere.

## Exports and backup files

When you export transactions to CSV, the file is created on your device and shared only
with the app you choose in the share sheet. The copy inside the app is kept for a day. After
that it is deleted the next time the app is opened, whether or not anyone is signed in. A
backup file is written only to the place you choose, and holds your photos as well. Neither is
encrypted, so keep them somewhere safe: whoever has a backup file can read your records and
look at your photos.

## Sharing a photo

When you share a photo, it goes to the app you choose in the share sheet, and to nobody else.
The app does not store a readable copy of it for that.

## Home-screen widget

If you place the widget, your total balance is visible on the home screen to anyone who holds
the unlocked phone. While app lock is on the widget shows no amount. On Android 16 and later
the widget can't be placed on the lock screen. Some tablets with an older version allow that;
there anyone can see the balance without unlocking the tablet, unless app lock is on.

## Notifications

Reminders name bills and debts with their amounts, for anyone who holds the unlocked phone. On
the lock screen they follow your phone's settings: where those hide sensitive content, only
that something is due is shown. While app lock is on, no notification holds a name or an
amount. Reminders are made on your device, without a server. Android 13 and later ask for your
permission when you turn one on, and each kind can be turned off. Which reminders you want, at
what time, and the day your month starts on are kept with the app's settings.

## Device backups

The app takes no part in Android's own device backup or in the transfer to a new phone. The
encrypted database could not be read there. Use the in-app Google Drive backup instead.

## Deleting your data

- **Settings > Delete all my data** permanently removes your wallets, transactions, debts,
  photos, budgets, recurring transactions and custom categories from the device, with data replaced by
  a restore, exported files, databases that could not be opened and the settings kept for your
  account, and, if you tick the option, your Google Drive backups.
- Individual backups can be deleted in **Settings > Backup and restore**.
- Uninstalling the app removes everything the app keeps on the device. Google Drive backups
  and files you saved elsewhere are not deleted.
- You can also remove the app's Drive data from Google Drive settings
  (Settings > Manage apps > Personal Wallet > Delete hidden app data), and revoke the app's
  access at <https://myaccount.google.com/permissions>.

## Children

The app is not directed at children under 13.

## Changes

Changes to this policy will be published at the same address with a new date.

## Contact

_Owner to add a contact email address before publishing._
