# The form of a backup file

For whoever wants to open a backup without the app: with a tool of their own, or in many years.
[scripts/open_backup.py](../scripts/open_backup.py) is such a tool, and this page is all it takes to
write another.

There are three forms. The first bytes tell which one it is, not the name of the file.

| Begins with | Form |
|---|---|
| `{`, sometimes after a byte order mark or spaces | [the records](#the-records), as JSON |
| `PK` | [an archive](#with-photos): the records and the photos, as ZIP |
| `locked wallet backup` | [locked with a password](#locked-with-a-password). Inside is one of the other two |

## Locked with a password

All numbers are whole numbers, the highest byte first. Bytes are counted from 0.

| Byte | Length | What it is |
|---:|---:|---|
| 0 | 20 | `locked wallet backup`, in ASCII |
| 20 | 1 | Version of this form: 1 |
| 21 | 4 | Rounds, from 1 to 2,000,000 |
| 25 | 16 | Salt of the password key |
| 41 | 12 | Nonce of the content key |
| 53 | 32 | Content key, encrypted |
| 85 | 16 | Tag of the content key |
| 101 | 1 | 40, the length of this and the next two |
| 102 | 32 | Salt of the file key |
| 134 | 7 | Beginning of every nonce |
| 141 | | The pieces |

To open it:

1. **Password.** Bring what was typed into Unicode's form NFKC, take away spaces (U+0020) at both ends,
   and encode it as UTF-8. The app takes passwords of 8 to 256 characters.
2. **Password key**, 32 bytes: PBKDF2 ([RFC 8018](https://www.rfc-editor.org/rfc/rfc8018)) with
   HMAC-SHA-512, the salt from byte 25 and the number of rounds from byte 21.
3. **Content key**, 32 bytes: decrypt bytes 53 to 84 with AES-256-GCM, the password key, the nonce from
   byte 41 and the tag from byte 85. The additional data are bytes 0 to 40. When this fails, the password
   is wrong or one of these bytes is damaged. Nobody can tell which.
4. **File key**, 32 bytes: HKDF ([RFC 5869](https://www.rfc-editor.org/rfc/rfc5869)) with SHA-256 from the
   content key, with the salt from byte 102. The info are bytes 0 to 100.
5. **Pieces.** Cut everything from byte 141 on into pieces: the first has 65,496 bytes, the others have
   65,536, and the last has what is left. The last 16 bytes of each piece are its tag. Decrypt each one with
   AES-256-GCM and the file key, without additional data. The nonce has 12 bytes: the 7 from byte 134, the
   number of the piece in 4 bytes, counted from 0, and one byte that is 1 for the last piece and 0 for all
   others.
6. Put together, the pieces are the records or the archive.

Whoever writes a tool should look at these things:

- Check the version and the number of rounds before anything is calculated. A file can come from anywhere, and
  one that asks for 4 billion rounds would keep a computer busy for hours.
- A piece whose tag does not fit is damaged, moved, or from another file. A last piece that only opens as if
  it were not the last one means that the end of the file is missing. Say so, and don't take the rest for a
  whole backup.
- Steps 4 and 5 are what Google's library [Tink](https://developers.google.com/tink/streaming-aead/aes_gcm_hkdf_streaming)
  calls AES-GCM-HKDF streaming, with SHA-256, keys of 32 bytes, segments of 65,536 bytes and bytes 0 to 100 as
  the associated data. The app uses that library.

**Later versions** keep the text at the beginning and the version in byte 20. Everything else may be different
then, so a tool has to refuse a version that it does not know. The app goes on opening every version it has ever
written, and version 1 never changes: [files](../app/src/test/resources/locked) that the tests have kept since the
first day prove it.

### Why it is like this

- **NFKC**, because keyboards compose the same letter differently: é is one character or two. Unicode promises that
  this form of a text never changes. Spaces at the ends don't count, because nobody sees them.
- **PBKDF2 and not Argon2 or scrypt**, which are harder on those who guess with graphics cards: it is the only one
  of them that comes with Android.
- **SHA-512 and not SHA-256**: a round takes a phone hardly longer, but a graphics card about three times as long.
- **250,000 rounds** is what the app uses, a little more than
  [OWASP](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html) asks for with SHA-512.
  That takes one to two seconds on the emulators of the tests, with Android 7 as with Android 17, and
  several times as long on a slow phone. The number is in the file, so it can grow without a new version.
- **No more than 2,000,000**: eight times as many are room for some years, and a file from elsewhere can't keep a
  phone busy for longer than that takes.
- **The salt** has 16 random bytes and is new with every password. So nobody can work ahead, or try a password on
  the backups of two people at once.
- **Two keys**, one from the password and one for the content. So the app can lock a backup every night without
  asking for the password, and without keeping it. The content key is random and lives as long as the password: with
  a new password there is a new one, and the old password opens nothing that came after it.
- **Nothing in the file tells faster than step 3 whether a password is right**, so each guess costs all the rounds.
- **A file key for each file**, from 32 random bytes. The content key is the same for months, but no nonce is ever
  used twice with one key, and a piece of one backup does not fit into another. The password key encrypts nothing
  but one content key.
- **Pieces**, so that a phone with little memory can check a large backup before it uses any of it. Each costs 16
  bytes.
- **Every byte is protected**, those of the header too, because they are the additional data of what comes after
  them.

### What it does not do

- It does not hide that the file is a locked backup, how large it is, what it is called and when it was made. The
  content is 141 bytes shorter than the file, and 16 bytes for each piece.
- It does not hide which backups belong together. Those that one phone makes with one password all begin with the
  same 101 bytes.
- It does not tell an old backup from a new one. Whoever can write where the backups are can put an old one in the
  place of a new one, or delete them. The time in the records says when a backup was made, and that can't be
  changed.
- It does not save a password that is easy to guess. The rounds make each try slow, and nothing else stops whoever
  has the file.

- It does not say of a file without a lock whether there should be one. The app goes by what it knows: when it has a
  password itself, or when another backup in the same place is locked, it says that this one is not, and asks before it
  restores it. When no locked backup is left there and the phone is new, nothing tells it.

### What the phone keeps

Nobody needs this to open a backup. It is for those who want to check how the app locks them by itself. While there is
a password, the app has a file `backup_lock` of 178 bytes in its own folder, which is part of no backup of the system:

| Byte | Length | What it is |
|---:|---:|---|
| 0 | 1 | Version of this file: 1 |
| 1 | 16 | Random id of a key in the Android Keystore. Its name is `backup_lock_` and these bytes in hex |
| 17 | 101 | Bytes 0 to 100 of every backup, as above |
| 118 | 12 | Nonce, chosen by the Keystore |
| 130 | 32 | Content key, encrypted with AES-256-GCM and the key in the Keystore |
| 162 | 16 | Tag. The additional data are bytes 0 to 117 |

- The key in the Keystore has 256 bits, is for AES-GCM only and never leaves it. It also works while the phone is
  locked, because that is when backups are made.
- The password is not there, nor is the password key. Whoever gets hold of this file can try passwords on it, as on
  a backup.
- The lock is on as long as this file exists, even if nothing in it can be read. When the Keystore does not give the
  key, the app makes no backup, rather than a readable one, and asks for the password. The right one opens the
  content key in bytes 17 to 117, and the app writes the file anew.
- When a later version of the app asks for more rounds, it makes a new header with the next right password, for the
  same content key and with a new salt.

## With photos

A ZIP archive with `backup.json`, which holds the records, and a file `photos/NAME` for each photo. `attachments` in
the records names them: `fileName` is the NAME, `fileKey` its key, 32 bytes in base64, and `checksum` the SHA-256 of
the picture, in hex.

A photo file begins with a byte that is 1 and a nonce of 12 bytes. The rest is a JPEG picture, encrypted with
AES-256-GCM and its key, with the tag at the end. The first byte of the file is the additional data.

The photos are encrypted in an archive without a password as well. That is only how the app keeps them: their keys lie
next to them.

Backups that the app keeps in a folder or in Google Drive are never archives, only the records. Their photos lie next to
them as files of their own, each one once for all backups there, with the same names and the same inside as in an
archive: in the folder `wallet-backup-photos` in the folder that the user has chosen, and in `photos` in the app's hidden
folder in Google Drive. There can be a second folder with a number behind its name, when two phones have made the first
one at the same time.

The backups in a folder have names such as `wallet-backup-2026-12-24T083015Z-1a2b3c4d-48213.json`: the time in UTC, a mark
of the phone that made it, and the length of the file in bytes. A file of another length has not arrived as a whole. A
locked one ends in `.backup`, and `.unfinished` is what an interrupted backup has left.

## The records

One JSON object in UTF-8 with a list for each kind of record: `wallets`, `transactions`, `categories`, `currencies`,
`budgets`, `recurring`, `personDebts`, `debtPayments`, `attachments`, `debitCards`, `circles`, `circleMembers`, `circlePayments`,
`loans`, `loanPayments`, `belongings` and `belongingValues`, and one object, `reminders`. The seven from `circles` on are there since
version 8, and missing in older backups. `version` is the version of the records, which
has nothing to do with that of the lock, and `timestamp` the time of the backup.

- Amounts and rates are texts such as `"12.50"`, so that no program rounds them.
- Times are milliseconds since 1 January 1970, UTC.
- Records refer to each other by `id`. A transaction has its category in `categoryId` and its wallets in `fromWalletId`
  and `toWalletId`.
- With `isDeleted`, a record has been deleted and is only kept for a while.
- A transaction with `parts` belongs to several categories. The parts make up its `amount`, and its own `categoryId` is that
  of the first one. Add up categories by the parts, and wallets by the transaction.
- `tags` are the names a transaction was given: at most ten, of 30 characters each. Two that differ only in capitals or
  accents are the same tag.
- A debit card has no money of its own. A transaction with a `debitCardId` was paid with that card, from the wallet that is the
  `walletId` of the card. One in `recurring` with a `debitCardId` is going to be paid with that card, as long as it is not deleted
  and `isActive`. The `expiry` of a card is a year and a month: 202811 is November 2028.
- `interestRate` is percent a year. `interestMonth` is one of the months in which interest is paid, when that is not every month.
  `interestSettledUntil` is a day, counted from 1 January 1970. The app does not ask for interest up to it any more.
- `reminders` says what the user wants to be reminded of, since version 7. It is missing or `null` in older backups, and each of its
  settings can be missing or unreadable: then a phone keeps its own. The times are minutes since midnight by the clock on the wall.
  `cardReminders` is JSON in a text, for all credit cards. A wallet has a field of the same name when that card has a plan of
  its own.
- A transaction with a `sharedTotal` is a bill that was shared with friends. Its `amount` is only the user's own part, and `sharedTotal`
  what was paid for all. The debts that came from it name it in `expenseId`. One without a wallet was paid by somebody else, and its
  currency is in `originalCurrency`.
- Two `debtPayments` with the same `setOffId` were set off against each other: as much was owed in both directions, and no money
  changed hands. Without that field, or with `null`, a payment stands for itself.
- In `recurring`, `isSubscription` marks what the user calls a subscription, `trialEndsOn` is the last day that costs nothing, and
  `previousAmount` what it cost before `amountChangedOn`, the first day on which it costs its `amount`.
- `circles` are groups in which everybody pays `contribution` in each round, and one place gets all of it. `circleMembers` has one
  record for each share, with the round in which it gets the money as its `place`, and `isMe` for the user's own. `circlePayments`
  says what a share has paid or got.
- `loans` begin with `owedAtStart` on the day `startedOn`. What is left is that, less `principal` and `extra` of all its `loanPayments`.
- A record in `belongings` was worth `value` on the `day` of its `belongingValues`, and that much until the next one.
- A payment for a circle or a loan can name its transactions. The money is in the transactions, so don't count it twice.
- `checkedUntil` in a wallet, and every other field in this list that is about a day, is a number of days since 1 January 1970.
- A program should skip what it does not know. Newer versions of the app add to the records.
