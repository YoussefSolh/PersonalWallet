# Privacy policy

_Last updated: 26 December 2026._

The privacy policy that counts is the one on the website: <https://webhostlb.net/pennyjot/privacy.html>. This page
says the same in more detail, for those who also read the source code.

This is a personal finance app for Android. It keeps track of your wallets,
transactions, transfers, debts, loans and the things you own. It has no accounts and no server: you don't sign in, and
your data stays on your device unless you make or turn on backups, or make an export. This policy
explains what the app does with your data.

## What the app stores

- **Your financial records**: wallets and what kind of account each is, savings goals, credit cards with their
  limit and the days of their bills, debit cards with the name you give them and the month they expire, interest rates,
  balances, transactions, debts, categories, tags, budgets, recurring transactions and which of them are subscriptions, loans
  with the name of the lender if you enter it, savings groups with the names of their members and who has paid, things you own with what they are worth,
  currencies and exchange rates you enter. The app never asks for the number of a card, not even for a part of it. A debt holds the name
  you type for the other person, and so does an expense that you split with friends; the app does not read your contacts. They are stored on your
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
- **App settings**, in a file of the app next to the database, which other apps can't open: theme, wallpaper colors,
  icons, language, the day your month starts on, the pay day you chose, app lock on or off, amounts hidden or not, whether the look at the
  next twelve months counts everyday spending, whether photos of receipts are read, automatic backup choices, daily exchange rates on or off, when rates, backups and restores last
  happened, and a random id for this installation. If you choose a folder for backups: its
  address and its name. About the backups in each place: the name of the newest and a checksum
  of what is in it, to notice when something has changed, how many photos still have to be
  copied, and why the last one did not work, if so. After an import from a file: when it was,
  from which app, how many transactions it had, which wallets, categories and currencies came
  with it, and by how much it changed the start of a wallet, so that you can undo it. That
  note is encrypted. After you have matched a wallet with a file from your bank: which column of the file is which, and
  checksums to know the same kind of file and the same account again, but nothing of what was in the file. At the first start, and when you choose a currency,
  the app looks at the country of your SIM card, or of your device's language, to suggest one.
  It does not keep it.
- **The key for locked backups** (only if you set a password for backups): the app does not store
  the password. It keeps a random key that locks new backups and that the password opens, protected
  by the Android Keystore, so that it can make backups without asking you each time. It also
  remembers when to ask you next whether you still know the password.
- **Notes about crashes**: when the app closes unexpectedly, it writes a short note with its
  version, the version of Android, the phone model, the time, and the kind of the error and its
  place in the code. There is nothing about you or your records in it. The newest five notes are
  kept for 30 days. After that they are deleted the next time the app runs. "Delete all my data"
  deletes them too.
- **What you deleted**: a transaction with its photos, a wallet or a category stays in the same
  encrypted database for 30 days. After that it is gone from your device for good the next time
  the app is opened. A category stays as long as a transaction, a recurring transaction, a budget or a
  subcategory uses it, and a debit card as long as a transaction or a recurring one does. Of a wallet an empty
  entry stays, with its currency and the dates it was made and deleted: undoing an import, exports and the reminder to make
  a backup need them.
  For those 30 days you can put a transaction back under "Recently deleted", or delete it for good right
  away. A loan, a savings group, a thing you own, and the debts of an expense that was split and deleted, are kept for these 30 days
  as well, although you can bring them back only right after deleting them, or with the expense. Any other debt is gone at once, and so is
  a single payment or value that you delete.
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

- **Backups in a folder.** Only if you choose a folder for them. The app then saves a copy of all your
  financial records there, every day, week or month when something has changed, and your photos in a
  folder of their own next to it. You choose the folder in Android's own picker, and the app can use
  that one and no other. It looks at the names of the files in it to find its own. It opens, changes
  and deletes nothing else. The newest five backups of each device are kept, and a photo as long as one
  of them needs it. If the folder belongs to another app, such as that of a cloud service, or is copied
  by one, the backups go where that app takes them, under its own privacy policy.
- **Google Drive backups.** Only if you connect Google Drive. When you back up, or if you turn
  on automatic backups, the app uploads a copy of all your financial records, and of your photos, to a
  hidden folder in **your own** Google Drive. It asks Google for permission for that folder and nothing else
  (the `drive.appdata` scope), so it cannot see any other files in your Drive, and the developer
  cannot see your backups. Google stores them with your account. **Without a password of yours they
  are not encrypted**; the next section says what that means. The newest five backups of each device
  are kept, and a photo as long as one of them needs it. The file names of backups, there and in a
  folder, hold a short code made from the random id, which tells your devices apart.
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

This is the same for a backup in a folder, for one in Google Drive and for one that you save to a file.

- **Without a password, anyone who has a backup can read all of it.** A backup in Google Drive can
  be read by anyone who can use your Google account, for example by restoring it with this app.
- **If you set a password for backups**, the app encrypts each new one on your device before it goes
  anywhere: all records with their names and amounts, and the photos. Nobody can read it without the
  password, neither Google nor the developer. What can still be seen is that the file is a locked
  backup, what it is called, how large it is and when it was made.
- **In a folder**, anyone who can open the folder has the backup, and so has every other app that you let
  use it.
- **The photos next to a backup**, in a folder and in Google Drive, are always encrypted, each with a key
  of its own. The keys are in the backup, so whoever can read the backup can look at them too. Their
  number and size can be seen in any case.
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
keeps the transactions you add, but no copy of the file, and sends nothing of it anywhere. The same goes for a file
from your bank that you match with a wallet. The wallet then keeps until which day you have checked it.

## Exports and backup files

An export is a copy of your records as tables that every spreadsheet app can open, or a report as a
PDF. You make it yourself: of everything, of some wallets or some time, or of one wallet from its
menu. A report has no name in it, unless you write one at its top or in your entries. It shows all
amounts, also while you hide them in the app, because it is there to be read. The file is
created on your device and goes only to the place or the app you choose. Photos are only in it if
you turn that on, and then as normal pictures. The app deletes its own copy when you close the page
on which you made it. A file that you sent to another app stays for a day, so that the other app can
read it, and is deleted the next time this app is opened after that.

A backup file is written only to the place you choose, and holds your photos as well. An export is
never encrypted, and a backup file only if you set a password for backups. So keep them somewhere
safe: whoever has such a file, and the password if there is one, can read your records and look at
the photos in it.

## An entry as a sentence

The app lets you write an income or an expense as a sentence, such as "coffee 3.50 yesterday cash". The app reads
it on your device, fills in the form with it and does not keep it: only what you save in the form is
stored. While you are still writing, Android may hold the unfinished form, as it does with every form, so
that it is there again after a break. The sentence is written into no log and sent nowhere.

If you speak instead, you use the microphone of your keyboard. The keyboard app hears your voice and turns
it into text, under its own privacy policy, and may use the internet for that; its settings say so. This
app gets the text only. It never hears your voice and has no permission for the microphone.

## What a receipt says

When you add a photo to an expense, the app looks for the total and the day on it: in a QR code, because some countries
want them there, and in what is printed. You can turn that off in the settings. You can also share the text of a receipt with the app from another one, or paste it. The app looks for
the total and the day in it. All of this happens on your device. The text is not kept, no address in a code is
opened, and nothing is sent anywhere. Nothing is saved before you save the form. If you use another app to
get the text out of a picture, that app works under its own privacy policy, and may use the internet for it.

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

## Sending the list of a savings group

If you keep the list of a savings group, you can send the group a message. It holds the names you typed, who has paid in the round
and who has not, who gets the money, and the amounts. You see all of it before, and it goes as text to the app you choose, and to
nobody else.

## Sharing a year as a picture

The look back at a year can be shared as a picture. It shows what you see on that page: your categories, the description and the day of
your largest expense, and your amounts unless you turn them off. It goes to the app you choose, and to nobody else. The app makes a file
in its own storage for it, which is kept for a day and then deleted the next time the app is opened.

## Home-screen widgets

There are three widgets. One shows your total balance, one what is left until pay day, and one up
to three of your budgets with their names and what is left of them. What you place is visible on the
home screen to anyone who holds the unlocked phone. While app lock is on, or while you hide the
amounts in the app, the widgets show no amount and no name of a budget. On Android 16 and later they
can't be placed on the lock screen. Some tablets with an older version allow that; there anyone can
see them without unlocking the tablet, unless app lock is on.

## Notifications

Reminders name bills, credit cards, debts and savings groups with their amounts, an account whose balance is low with that balance, an account
in which money will run short with what is missing and what is planned that day, and a free trial that ends with its price, for
anyone who holds the unlocked phone. On
the lock screen they follow your phone's settings: where those hide sensitive content, only
that something is due, low or about to run short is shown. While you hide the amounts in the app, reminders leave them out
as well. While app lock is on, no notification holds a name or an amount. Reminders are made on
your device, without a server. Android 13 and later ask for your permission when you turn one on, enter
the first due day of a credit card or open the list of notifications in the app. Each kind can be turned
off. Which reminders you want, at what time, and the day your month starts on are kept with the app's
settings. So is what you have seen, cleared, put off or answered in that list, what is only told of once, and which recurring
expenses you have said to be no subscriptions, without names and amounts.
What you were reminded of on a day is noted as checksums, encrypted with a key in the Android Keystore, and
removed when the app next plans its reminders on another day, usually the next morning. The note is only
there so that a restore on the same day does not make the same sounds again.
Your backups hold which reminders you want, for all credit cards and for single ones, and at what time.

## Device backups

The app takes no part in Android's own device backup or in the transfer to a new phone. The
encrypted database could not be read there. Use the app's own backups instead, in a folder, in
Google Drive or in a file.

## Deleting your data

- **Settings > Delete all my data** permanently removes everything the app has on the device:
  wallets, credit cards, debit cards, savings goals, transactions with their tags, debts, loans, savings groups, things you own, photos, budgets, recurring
  transactions, custom categories, currencies, data replaced by a restore, data of other accounts, exported files and
  pictures of summaries, databases that could not be opened, the key for locked backups, and the
  settings. Only these stay: theme, wallpaper colors, icons, language and app lock. If something can't be deleted, all
  the rest is deleted nevertheless, and the app tells you.
  If you tick the option, it first deletes your Google Drive backups and the photos there, those of
  your other devices included, and then gives the app's permission back to Google.
- **Backups in a folder stay**, because only you can tell what else needs them. The app forgets the
  folder and gives its permission back. You can delete the backups with any app for files: their names
  begin with `wallet-backup-`, and the photos are in the folder `wallet-backup-photos`.
- Individual backups in Google Drive can be deleted in **Settings > Backup and restore > Choose a
  backup**. The photos there are deleted with the last of them.
- **Disconnecting Google Drive** there makes the app forget your address. The backups and the
  permission stay, because Google may delete the backups of an app that has no permission.
- You can take the permission back yourself at <https://myaccount.google.com/permissions>, and
  delete the backups in the settings of Google Drive
  (Settings > Manage apps > the name of the app > Delete hidden app data).
- Uninstalling the app removes everything the app keeps on the device. Backups in a folder or in
  Google Drive and files you saved are not deleted.

## Children

The app is not directed at children under 13.

## Changes

Changes to this policy will be published at the same address with a new date.

## Contact

<support@webhostlb.net>
