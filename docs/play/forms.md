# Google Play: every form, with the answer for this app

For version 1.0: no account, no advertising, no server of ours, backups to a folder, a file or the user's own
Google Drive, exchange rates from the internet if switched on, notes about crashes through the user's mail app.
**If the app changes, the answers change.** Section 6 is the check list for that.

Checked against Google's pages on 24 December 2026. The Play Console itself could not be opened, so the names of
some buttons come from Google's help pages. Where an answer rests on a reading of the rule that Google has not
confirmed, it says so.

The texts for the store page come from `python3 website/build.py --release` and are then in
`store/build/metadata/android/`. The addresses are those of [the website](../../website/README.md).

1. [Two questions to Google first](#1-two-questions-to-google-first)
2. [The developer account](#2-the-developer-account)
3. [Creating the app](#3-creating-the-app)
4. [App content: all declarations](#4-app-content-all-declarations)
5. [The store page](#5-the-store-page)
6. [Check list for every later version](#6-check-list-for-every-later-version)
7. [What the privacy policy promises](#7-what-the-privacy-policy-promises)

## 1. Two questions to Google first

Two answers below depend on how Google reads its own words. Ask before you pay for the account and before the
closed test. Without an account, use the
[contact form](https://support.google.com/googleplay/android-developer/contact/general_contact). Google names it
[for people who have no Play Console](https://support.google.com/googleplay/android-developer/answer/13628312), but the form
itself could not be opened for this check. With an account, use the
[Help page of the Play Console](https://play.google.com/console/developers/help-and-support). Send each question once:
[repeating it delays the answer](https://support.google.com/googleplay/android-developer/answer/10357403).
Keep the replies. If Google later decides otherwise, they are your best argument.

**Message A: may a personal account publish this app?**

> Subject: Account type for a budgeting app that only records what the user types
>
> Hello,
>
> before I create my developer account, I would like to choose the right type.
>
> I am a single developer and want to publish a free budgeting app for Android. The user types in what they
> earn and spend, or imports it from a file. The app adds it up and shows budgets and reports. The data stays on
> the phone. Users can save backups to a folder, to a file or to their own Google Drive.
>
> The app does not hold, send, receive, lend or invest money. It is not connected to banks, cards or payment
> services, it sells no financial products, and it gives no personal advice. People can also write down who owes
> them money, and what they owe on a credit card, which debit card they paid with, and what interest
> their savings account should bring, as in a notebook. The app never asks for the number of a card, and
> does not arrange or offer loans.
>
> My questions:
>
> 1. May I publish this app from a personal developer account? Your help page on account types asks for an
>    organization account for "financial products and services". I read this as not covering a notebook for
>    one's own spending. Is that right?
> 2. In the Financial features declaration, is "My app doesn't provide any financial features" the right answer
>    for this app? If not, which feature should I select?
> 3. Would the answers change if I later offered extra functions, for example extra colour themes, for a one-time
>    payment?
>
> Thank you very much for your help.
>
> Kind regards
>
> [your name]

**Message B: do backups in the user's own Google Drive have to be declared?**

> Subject: Data safety form: backups in the user's own Google Drive
>
> Hello,
>
> I am filling in the Data safety form for my app [name], package name [application id], and would like to be sure
> about one point.
>
> The app keeps its data on the phone. I have no server, and the app contains no analytics, advertising or crash
> reporting libraries. If users choose to, they can connect their own Google Drive. The app then uploads backups
> directly from the phone to the hidden app folder of that Drive (scope drive.appdata). When a user restores a
> backup, the app downloads it from there to the user's phone. I have no access to these files. Users can protect
> the backups with a password that only they know; then the files are encrypted before the upload.
>
> Your help page says that data does not have to be declared if users upload it directly to their own cloud
> storage and "your app never collects or accesses the data in question".
>
> My questions:
>
> 1. The app itself reads the backup on the user's phone when the user restores it. Does that count as "accesses"?
>    Or can I declare that no user data is collected or shared?
> 2. After a crash, the app can open the user's own mail app with a short technical text that the user may read,
>    change, send or discard. The app itself sends nothing. Does this have to be declared as "Crash logs"?
>
> Thank you very much for your help.
>
> Kind regards
>
> [your name]

## 2. The developer account

| Asked | Answer | Why |
|---|---|---|
| Type of account | **Personal**, once message A is answered | Organisations are required for ["financial products and services, including banking, loans, stock trading, investment funds"](https://support.google.com/googleplay/android-developer/answer/13634885). A notebook is none of these. But the policy also speaks of products ["related to the management or investment of money"](https://support.google.com/googleplay/android-developer/answer/9876821), which is wide. Hence the question |
| Developer name | the same as `developer` in `website/site.json` | It may differ from your legal name |
| Developer mail address | the address on your domain | Everybody can see it |
| Trader | **Not a trader** | Every new account has to say this [at once](https://support.google.com/googleplay/android-developer/answer/17594752). Who does not publish in the European Economic Area or the UK may answer this way. Look at it again before you add France or start to sell; that is a question for a lawyer or tax adviser |

**What everybody will see** with a personal account: your
[legal name, your country and the developer mail address](https://support.google.com/googleplay/android-developer/answer/13628312).
Once you sell something, also your full address; as a trader, a phone number too. No setting hides this. If you do not
want it, only an organisation account helps.

## 3. Creating the app

*Home > Create app* asks for [the following](https://support.google.com/googleplay/android-developer/answer/9859152).

| Asked | Answer | Why |
|---|---|---|
| App name | `en-US/title.txt` | At most 30 characters |
| Package name | the final application id | It can [never be changed or used again](https://support.google.com/googleplay/android-developer/answer/9859152) |
| Default language | English (United States) | The other nine are added as translations |
| App or game | App | |
| Free or paid | **Free** | A free app [can never become a paid one](https://support.google.com/googleplay/android-developer/answer/6334373). Selling something inside the app later stays possible |
| Contact address | the address on your domain | It is on the store page |
| Developer Program Policies | read, then agree | |
| US export laws | agree | The app uses only common encryption (AES, HTTPS), and its source code is public. It is your own legal statement; Google's page [gives no advice](https://support.google.com/googleplay/android-developer/answer/113770) but names where to ask |
| Play App Signing | agree | Google then holds the key that signs the app for users. Write down [all three fingerprints](google-cloud.md) |

**After the first upload**, look above the list of apps on the home page of the Play Console: is the package name
[registered](https://support.google.com/googleplay/android-developer/answer/16984799) for Android's developer verification?
Google does this by itself for nearly all apps. If it did not, follow the instructions there: apps without it are removed.

## 4. App content: all declarations

*Monitor and improve > Policy and programs > App content*. The closed test needs all of them; only the
[internal test](https://support.google.com/googleplay/android-developer/answer/10787469) does without data safety.

| Declaration | Answer | Why | Google's page |
|---|---|---|---|
| Privacy policy | `https://<domain>/privacy.html` | Public, no PDF, names the app and a contact. It also has to be linked in the app | [User data](https://support.google.com/googleplay/android-developer/answer/10144311) |
| Ads | **No, my app does not contain ads** | There are none, not even for other apps of ours | [Prepare for review](https://support.google.com/googleplay/android-developer/answer/9859455) |
| Sign-in details (formerly "App access") | **No sign-in needed**, with the note below | Everything works without an account | [Sign-in details](https://support.google.com/googleplay/android-developer/answer/15748846) |
| Content rating | see below: all questions **No** | No violence, no contact between users, nothing to buy | [Content rating](https://support.google.com/googleplay/android-developer/answer/9859655) |
| Target audience | **18 and over** only. Leave "restrict minors" **off** | The app is made for adults with money of their own. Younger groups bring [the rules for families](https://support.google.com/googleplay/android-developer/answer/9867159). With the restriction off, a 17-year-old can still install it | [Target audience](https://support.google.com/googleplay/android-developer/answer/9867159) |
| Appeals to children, if asked | **No** | Keep cartoon figures out of the pictures | the same |
| Data safety | **No data collected, no data shared**, see below | Nothing reaches us. Open point: message B | [Data safety](https://support.google.com/googleplay/android-developer/answer/10787469) |
| Financial features | **My app doesn't provide any financial features** | It moves, lends and invests no money and gives no advice. Not confirmed yet: message A asks. If Google says otherwise, choose *Other* and describe it as a notebook for one's own spending | [Financial features](https://support.google.com/googleplay/android-developer/answer/13849271) |
| Health | **My app doesn't provide any health features** | A category called "Health" is not a health feature | [Health apps](https://support.google.com/googleplay/android-developer/answer/14738291) |
| Government apps | **No** | Not made for an authority, and it shows no official information | [Government apps](https://support.google.com/googleplay/android-developer/answer/9514050) |
| News | **No** | | [News](https://support.google.com/googleplay/android-developer/answer/9935326) |
| Advertising ID | **No, my app does not use it** | No library brings the permission `AD_ID`. Check it, see section 7 | [Advertising ID](https://support.google.com/googleplay/android-developer/answer/6048248) |
| Trader status of the app | as for the account | Asked for each app [if you are a trader](https://support.google.com/googleplay/android-developer/answer/17594752) | the same |

These forms appear only if the uploaded app asks for certain permissions. **None of them should appear.** If one
does, a library has brought in something new: find out which before you answer.

| Form | Appears with | Why not here |
|---|---|---|
| [Photos and videos](https://support.google.com/googleplay/android-developer/answer/16935362) | `READ_MEDIA_IMAGES` | Receipts are chosen in the phone's own picker or taken with its camera app |
| [Contacts](https://support.google.com/googleplay/android-developer/answer/16935362) (from 27 January 2027) | `READ_CONTACTS` | Names of people are typed |
| [Foreground services](https://support.google.com/googleplay/android-developer/answer/13392821) | `FOREGROUND_SERVICE_...` with a type | Backups and reminders are short jobs in the background |
| [Full-screen messages](https://support.google.com/googleplay/android-developer/answer/13392821) | `USE_FULL_SCREEN_INTENT` | Reminders are ordinary notifications |
| [Exact alarms](https://developer.android.com/develop/background-work/services/alarms) | `USE_EXACT_ALARM` | Meant for alarm clocks and calendars. A reminder about a bill may come a few minutes late |
| [Permissions declaration](https://support.google.com/googleplay/android-developer/answer/9214102) | SMS, call log and others | The app has nothing to do with them |

### Note for the reviewers (sign-in details)

> No account and no sign-in are needed. On the first screen, choose a currency. After that every function can be used.
>
> App lock is off until the user turns it on in Settings. It uses the screen lock of the phone.
>
> Connecting Google Drive is optional. It only stores backups in the reviewer's own Google Drive (Settings > Backup
> and restore). Backups can be tested without it with "Save to a file".

### Content rating

Google passes the questions on to an [independent body](https://support.google.com/googleplay/android-developer/answer/9898843);
it sends a certificate to the address you enter. Take the address on your domain. Choose the category for apps that are
neither games nor social networks. The answers are **No** throughout: no violence, sexuality, strong language, drugs or
gambling; users cannot meet or write to each other; the app shares no location; nothing can be bought; it is no browser
and no news app. Expect "Everyone" or "3+". The questionnaire is only in the console, so read each question there.

When the app starts to sell something, the answer about buying digital goods changes. Fill in the questionnaire again.

### Data safety

**1. "Does your app collect or share any of the required user data types?"** Answer: **No.**

For Google, *collect* means [to send data off the phone](https://support.google.com/googleplay/android-developer/answer/10787469),
and *share* means to pass it on to somebody else. This is everything that leaves the phone:

| What | Why it need not be declared |
|---|---|
| Backups in the user's own Google Drive | Google names this case: nothing to declare if the user chooses the upload, Google Drive's own terms apply, and the app "never collects or accesses the data in question" |
| The address of the connected Google account | It comes from Google and stays on the phone |
| The request for exchange rates | It holds nothing about the user. The service sees the internet address, but nobody uses it to find out where someone is, and only [such a use](https://support.google.com/googleplay/android-developer/answer/10787469) would count |
| Notes about crashes | The app sends nothing. It hands a text to the user's own mail app, and the user decides. Google exempts what a user starts and expects |
| Exports, reports as PDF and backups in a folder | The same: the user starts it and chooses where |
| Entries, photos, names of people | They stay on the phone |
| What is on the photo of a receipt, or in its text | The app reads it on the phone with files that are part of it, without the internet, and keeps none of it |
| A sentence that fills in the form, typed or spoken | It is read on the phone and not kept. The keyboard app hears the voice; this app has no permission for the microphone and gets text only |

**The open word is "accesses".** When a user restores a backup, the app reads it. Two readings are possible:

- *For "No":* the reading happens on the user's phone. Google says that data "only processed locally on the user's
  device" is out of scope. Nobody but the user gets it. "Accesses" then means access by us, which does not exist.
- *Against:* the sentence says "your app", not "you". Read word for word, the app does access the file.

The answer above follows the first reading, but only Google can settle it. A backup with a password is safe either way:
files that [nobody in between can read](https://support.google.com/googleplay/android-developer/answer/10787469) are
exempt. That does not cover backups without one. A wrong answer can block updates or remove the app, so wait for the
reply to message B.

**If Google wants it declared**, enter this instead:

| Question | Answer |
|---|---|
| Collect or share? | Yes |
| Encrypted in transit? | Yes |
| Can users ask for deletion? | Yes. The app deletes the backups, and `https://<domain>/support.html#delete` explains it without the app |
| Data type | Financial info > *Other financial info*. Photos and videos > *Photos*, if receipts are part of the backups |
| Collected or shared | Collected, not shared |
| Processed ephemerally? | No |
| Required or optional? | Users can choose |
| Purpose | App functionality |

If crash notes have to be declared as well: App info and performance > *Crash logs*, collected, optional, App functionality.

**2. Accounts and deletion.** The form [asks every developer](https://support.google.com/googleplay/android-developer/answer/13327111)
how people create an account. Answer that the app has none. Data kept only on the phone is
[not an app account](https://support.google.com/googleplay/android-developer/answer/13327111). If the form offers a link for
deleting data, enter `https://<domain>/support.html#delete`.

**3. Libraries** count as if they were our own code. Google says of its basic parts that they
[collect nothing](https://developers.google.com/android/guides/play-data-disclosure). For the part that asks for the Drive
permission (`play-services-auth`) no such page was found.

**4. The preview** at the end has to say "No data shared with third parties" and "No data collected".

## 5. The store page

| Asked | Answer | Why |
|---|---|---|
| Name, short and full description | the files in `store/build/metadata/android/<language>/` | The script checks the length and Google's [rules for texts](https://support.google.com/googleplay/android-developer/answer/9898842): no superlatives, no names of other apps, no lists of keywords |
| Pictures | see `store/pictures.json` | Icon 512 x 512, banner 1024 x 500, six pictures of 1080 x 1920. [At least four](https://support.google.com/googleplay/android-developer/answer/9866151) of that size are needed to be recommended by Google |
| Description of each picture | `alt` in `store/pictures.json` | For people who use a screen reader |
| Category | **Finance** | People look for such apps there. *Productivity* would also fit |
| Tags | up to five, about budgets and spending | [Only what the app is](https://support.google.com/googleplay/android-developer/answer/9859673). Nothing about banking, loans, payments or crypto: that would invite the questions of message A |
| Website | `https://<domain>/` | |
| Mail address | the address on your domain | [Required](https://support.google.com/googleplay/android-developer/answer/9859152) |
| Phone number | leave empty | Only traders have to give one |
| Countries | Egypt and Jordan first | A few countries whose users you can answer. For the closed test also every country in which a tester's [Play account is registered](https://support.google.com/googleplay/android-developer/answer/7550024) |
| Automatic translation of the app's texts | leave **off** for our ten languages | It would [replace our own translations](https://support.google.com/googleplay/android-developer/answer/9844778) |

**More countries later.** Google lists [extra rules for some countries](https://support.google.com/googleplay/android-developer/answer/6223646), none of them for Egypt or Jordan.
Two of them matter for our plans:

- *European Union:* open it as a whole. Google asks developers not to shut out single EU countries without a good reason, because
  EU law forbids it. So "France first" means the whole EU, with the question about the trader (section 2) settled before.
- *Brazil:* a law of its own protects children and teenagers online. Read Google's summary before you open the app there.

Spanish is entered as *Spanish (Latin America)*, `es-419`, because the app says "billetera" and "app" as people do there.
For Spain, add `es-ES` once somebody from Spain has read the text.

## 6. Check list for every later version

[RELEASING.md](../RELEASING.md) has the steps of a release. This is what the forms add to them.

**Before the upload**

- [ ] What is new for the user's data? A new permission, a new library, a new address on the internet, a new kind of data,
      something new in the crash note? If yes: data safety, privacy policy with a new date, the privacy screen in the app.
- [ ] Compare the permissions with the last version: `apkanalyzer manifest permissions app-release.apk`. Explain every new line.
- [ ] Go through section 7.
- [ ] "What's new" in every language, at most
      [500 characters](https://support.google.com/googleplay/android-developer/answer/9859348), no advertising and no requests
      to the reader. New pictures if the screens changed. Then `python3 website/build.py --release`.
- [ ] No [deadline](https://support.google.com/googleplay/android-developer/table/12921780) of Google's passes before the
      next version. Known today: 27 January 2027 contacts and foreground services, 1 February 2027
      [16 KB pages](https://developer.android.com/guide/practices/page-sizes) and trader status, 15 February 2027
      [memory](https://support.google.com/googleplay/android-developer/answer/18852573), around 31 August each year a
      [newer Android version](https://support.google.com/googleplay/android-developer/answer/11926878) as target.

**In the Play Console**

- [ ] The [automatic report](https://support.google.com/googleplay/android-developer/answer/9844487) shows no crash and
      nothing new under accessibility.
- [ ] *App content > Needs attention* is empty. The table in section 4 still fits.
- [ ] [*Managed publishing*](https://support.google.com/googleplay/android-developer/answer/9859751) is on. An approved version
      then waits until you have time to watch it go out.

**Afterwards**

- [ ] Once a week: Android vitals, reviews, mailbox. Google's limits are
      [1.09% crashes and 0.47% freezes](https://developer.android.com/google/play/vitals).
- [ ] A language is only offered after
      [a native speaker has read it](closed-test.md#6-for-native-readers).

## 7. What the privacy policy promises

Each line is a sentence in the policy. The code has to keep it. Before a release, somebody looks at both.

| The policy says | In the code |
|---|---|
| The app talks only to `open.er-api.com` and, if connected, to Google Drive | Search for `https://` in `app/src/main/java`. Any other address is a link for the user or a mistake |
| The country of the SIM card or the language only serves to suggest a currency | `PhoneRegion`: nothing of it is stored or sent |
| The request for rates is the same for everyone | `OpenExchangeRateSource`: one fixed address, no name of the phone or its Android version |
| Google Drive: only the hidden folder, and only the address of the account | One permission, `drive.appdata`. The question about the account asks for the address and nothing else |
| Replaced data 7 days, what was deleted 30 days, exports one day, five backups in Drive | `KEEP_REPLACED_DATA_DAYS`, `KEEP_DELETED_DAYS`, `KEEP_EXPORTS_MILLIS`, `KEEP_BACKUPS`. The app clears away what is due each time it starts |
| Of what was deleted, only categories and debit cards that are still used stay, and of a wallet an empty entry with its currency and two dates | `deleteForGood` in `CategoryDao` and `DebitCardDao`. `WalletDao.emptyDeleted` empties a wallet; `RoomDataTest` goes by the columns of the table, so a new one can't be forgotten |
| Photos of receipts are encrypted on the phone | the files next to the database, not only the database |
| Exports are not encrypted; backups only with a password | Everything that writes a backup does it through `BackupLock.seal`. The texts on the screens say the same |
| The app does not store that password | `BackupLockFile` keeps a random key that the password opens, and nothing of the password |
| The crash note holds the time, the versions of the app and of Android, the phone and the place in the code | No error text: it can quote names and amounts |
| Crash notes are deleted after 30 days | Cleared each time the app starts, not only when somebody opens the note |
| "Delete all my data" leaves only the look of the app, its language and the app lock | `DeviceDataCleaner` also removes photos, crash notes, exports and data that could not be opened. `UserPreferences.forgetEverything` lists the settings that stay. A step that fails keeps no other from being done |
| Google may delete the backups when its permission is taken back | The app keeps the permission after "Disconnect", says what may happen when it is taken back, and gives it back itself only after deleting the backups. [The list of tests](google-cloud.md) covers it |
| The widgets show no amount while the app lock is on | `BalanceWidgetState.Locked`, and `WidgetGuard` for the other two |
| The app reads no contacts and no other photos | No such permission in the finished manifest |
| The app does not hear the user's voice | No `RECORD_AUDIO` in the finished manifest. Speech comes from the keyboard as text |
| No advertising ID | No `com.google.android.gms.permission.AD_ID` in the finished manifest |
| Data stays out of Android's own backup | `allowBackup="false"` and the rules for the transfer to a new phone |
| Mails are deleted after one year at the latest | Not code: a yearly reminder in your calendar |
| Changes are announced in the app before data is used in a new way | "What's new" and the privacy screen |
