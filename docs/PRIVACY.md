# Personal Wallet privacy policy

_Draft for the owner to review before publishing. Last updated: 24 December 2026._

Personal Wallet is a personal finance app for Android. It keeps track of your wallets,
transactions, transfers and debts. It has no accounts and no server: you don't sign in, and
your data stays on your device unless you make a backup or an export yourself. This policy
explains what the app does with your data.

## What the app stores

- **Your financial records**: wallets, savings goals, balances, transactions, debts, categories,
  budgets, recurring transactions, currencies and exchange rates you enter. A debt holds the name
  you type for the other person; the app does not read your contacts. They are stored on your
  device, in an encrypted database. Its key is protected by the Android Keystore.
- **Photos** you add to transactions and debts. You take them with your phone's own camera app
  or choose them in Android's photo picker, so the app needs no permission and cannot see your
  other pictures. The app makes each photo smaller, removes everything a camera hides in the
  file, such as the place, and stores it on your device, encrypted with a key of its own. The
  unencrypted picture from the camera app is deleted as soon as the app has it. Some camera apps
  also keep a copy in your gallery; only you can delete that one.
- **The email address of your Google account** (only if you connect Google Drive): to show
  which account holds your backups, and to ask Google for the same one again. It is kept on
  your device only, and forgotten when you disconnect Google Drive. The app does not ask
  for your name, your photo or anything else about you.
- **App settings**: theme, language, app lock on or off, automatic backup choices, daily
  exchange rates on or off, when rates, backups and restores last happened, and a random id
  for this installation. After an import from a file: when it was, from which app, how many
  transactions it had, and which wallets, categories and currencies came with it, so that you
  can undo it. At the first start, and when you choose a currency, the app looks at the country
  of your SIM card, or of your device's language, to suggest one. It does not keep it.
- **The key for locked backups** (only if you set a password for backups): the app does not store
  the password. It keeps a random key that locks new backups and that the password opens, protected
  by the Android Keystore, so that it can make backups without asking you each time. It also
  remembers when to ask you next whether you still know the password.
- **Notes about crashes**: when the app closes unexpectedly, it writes a short note with its
  version, the version of Android, the phone model, the time, and the kind of the error and its
  place in the code. There is nothing about you or your records in it. The newest five notes are
  kept for 30 days. After that they are deleted the next time the app runs. "Delete all my data"
  deletes them too.
- **What you deleted**: a transaction with its photos, a wallet or a category is gone from your
  device for good after one to two months, when the app next checks its data. Only the name of a
  category stays as long as one of your records has it. A debt is gone at once.
- **Data replaced by a restore**: when you restore a backup, the records it replaced stay in
  the same encrypted database for 7 days so that you can undo the restore. After that they are
  deleted the next time the app is opened.
- **A database that can't be opened**: if the app can't open its database, for example because
  the key is lost, it does not delete the file. The file stays on your device, still encrypted,
  until you use "Delete all my data" or uninstall the app.
- **What an earlier version stored**: versions with a Google sign-in kept your name, the web
  address of your profile photo and your account's id number as well. The first start of this
  version deletes the name and the web address. The number stays on your device as the label of
  the records you already had, and is used for nothing else. Records of other accounts that were
  used on the device stay too, until you save or delete them in **Settings > Backup and restore**.

## What leaves your device

- **Google Drive backups.** Only if you connect Google Drive. When you back up, or if you turn
  on automatic backups, the app uploads a copy of all your financial records to a hidden folder
  in **your own** Google Drive. It asks Google for permission for that folder and nothing else
  (the `drive.appdata` scope), so it cannot see any other files in your Drive, and the developer
  cannot see your backups. Google stores them with your account. **Without a password of yours they
  are not encrypted**; the next section says what that means. The newest five backups of each device
  are kept; their file names hold a short code made from the random id, which tells your devices
  apart. Your photos are not part of these backups.
- **Permission from Google.** Google Play services on your device ask you which account to use
  and whether the app may use its folder, under Google's own privacy policy. They give the app a
  key that is good for about an hour. The app does not store it.
- **Exchange rates.** If you turn on daily updates, or tap one of the buttons for online rates,
  the app downloads a public list of rates from open.er-api.com, a service of
  exchangerate-api.com. The request is the same for everyone and contains nothing about you,
  your currencies or your records. As with any website, the service can see your internet
  address. This is off until you use it.
- **Reports about crashes.** After a crash the app asks whether you want to send such a note. You
  see all of it before you decide, and it goes through your own mail app or the app you choose
  in the share sheet. The app never sends it by itself.

Nothing else is sent anywhere. The app has no analytics, advertising or crash-reporting
SDKs and does not sell or share your data.

## Who can read your backups

This is the same for a backup in Google Drive and for one that you save to a file.

- **Without a password, anyone who has a backup can read all of it.** A backup in Google Drive can
  be read by anyone who can use your Google account, for example by restoring it with this app.
- **If you set a password for backups**, the app encrypts each new one on your device before it goes
  anywhere: all records with their names and amounts, and the photos. Nobody can read it without the
  password, neither Google nor the developer. What can still be seen is that the file is a locked
  backup, what it is called, how large it is and when it was made.
- Backups from before you set the password stay readable. Delete them once there is a new one, also
  from the trash of a cloud service.
- **Nobody can reset the password.** If you forget it, the backups that were made with it can't be
  opened any more. The data in the app is not affected.
- If you let your phone's password manager save the password, whoever runs that service holds it.
  With Google's, both your backups in Google Drive and their password are at Google.

## What Google Play tells the developer

If you installed the app from Google Play, Google handles data about that under its own privacy
policy. The developer sees numbers there, such as how many people in a country have installed the
app, and your public name if you write a review. If you agreed in your phone's settings to share
usage and diagnostics with Google, Google also shows technical reports about crashes, without
your name.

## Imports

When you import transactions from a file, the app reads the file you choose, on your device. It
keeps the transactions you add, but no copy of the file, and sends nothing of it anywhere.

## Exports and backup files

When you export transactions to CSV, the file is created on your device and shared only
with the app you choose in the share sheet. The copy inside the app is kept for a day. After
that it is deleted the next time the app is opened. A backup file is written only to the place
you choose, and holds your photos as well. An export is never encrypted, and a backup file only if
you set a password for backups. So keep them somewhere safe: whoever has a backup file without a
password can read your records and look at your photos.

## Sharing a photo

When you share a photo, it goes to the app you choose in the share sheet, and to nobody else.
The app does not store a readable copy of it for that.

## Sending a summary of debts

When you send somebody a summary of the debts between you, it goes to the app you choose in the
share sheet, and to nobody else. You see all of it before. It holds the name you typed for that
person and the debts with their dates, amounts and payments, and also your descriptions and the
settled debts unless you leave them out. Nothing about your wallets, your categories or your debts
with other people is in it. A text is handed over directly. For a picture the app makes a file in its
own storage, which is kept for a day. After that it is deleted the next time the app is opened.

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
encrypted database could not be read there. Use the app's own backups instead, in Google Drive
or in a file.

## Deleting your data

- **Settings > Delete all my data** permanently removes everything the app has on the device:
  wallets, savings goals, transactions, debts, photos, budgets, recurring transactions, custom
  categories, currencies, data replaced by a restore, data of other accounts, exported files and
  pictures of summaries, databases that could not be opened, the key for locked backups, and the
  settings except for theme, language and app lock.
  If you tick the option, it first deletes your Google Drive backups, those of your other devices
  included, and then gives the app's permission back to Google.
- Individual backups can be deleted in **Settings > Backup and restore**.
- **Disconnecting Google Drive** there makes the app forget your address. The backups and the
  permission stay, because Google may delete the backups of an app that has no permission.
- You can take the permission back yourself at <https://myaccount.google.com/permissions>, and
  delete the backups in the settings of Google Drive
  (Settings > Manage apps > Personal Wallet > Delete hidden app data).
- Uninstalling the app removes everything the app keeps on the device. Google Drive backups
  and files you saved elsewhere are not deleted.

## Children

The app is not directed at children under 13.

## Changes

Changes to this policy will be published at the same address with a new date.

## Contact

_Owner to add a contact email address before publishing._
