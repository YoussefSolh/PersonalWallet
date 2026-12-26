# Changelog

What each version means for the people who use the app. The form follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Added

- Split an expense with friends, equally, by shares or by amounts. Your wallet loses all that you paid, reports and budgets count
  only your part, and each friend's part becomes a debt. If someone else paid, your part is an expense and a debt to them, and no
  wallet changes. In the lists such an expense is one line with your part next to it, and its details say who has paid back what.
  If a friend never pays, you can take over what is open: it then counts as your own part.
- The app says when planned payments may take an account below zero, or below what you want to keep in it, within the next five
  weeks: what is missing, by when, and what is planned that day. You see it on Home and behind the bell, and are told once by a
  quiet notification that you can turn off.
- Subscriptions: mark recurring expenses and see what they cost per month and per year. New prices are noted, and you are told some
  days before a free trial ends.
- Match a wallet with a file from your bank, as CSV, OFX or QIF. The app finds what is in the wallet, also when the bank has booked it
  some days later, and lists what is missing on either side. Where more than one answer is possible, it asks. The missing ones are added
  after you have seen them, nothing is ever deleted, and "Undo" takes all of it back. The wallet remembers until which day it was checked.
- A line that is a planned payment, such as rent, a bill, a loan payment or a round of a savings group, is offered as that payment, also when it
  cost something else than planned, so it isn't booked a second time on its day. The payment of a credit card bill is offered as a transfer to
  the card, and what another wallet has as income or as an expense can become one transfer.
- The import reads OFX and QIF files as well.
- Loans: enter what is left today, and two of the payment, the number of payments and the interest rate. The app works out about when
  the loan is paid off, how much of each payment is interest, and what paying more would change. You can enter the figures of your
  bank at any time. Only the interest counts as spending.
- "Everything you own" in Planning: money, things such as a car or gold, what others owe you and what is in savings groups, less what you
  owe, with a line that shows how it has changed. You enter what things are worth, and the app marks a value that is old. It looks up
  no prices.
- Saving in a group: everybody pays in the same amount each week, every two weeks or each month, and each time one person gets all of
  it. You see when it is your turn and how much you get, and are reminded with your bills. Half shares, several shares, exchanged turns
  and an order that is decided later are possible. Whoever keeps the list for everybody sees who has not paid yet and can send that as a
  message. In reports this is neither spending nor income.
- Look back at a year in Reports, for every year that is over and from December on for the one that ends: income and expenses, the
  month with the most spending, the largest categories and how they changed, the largest expense, savings, subscriptions, and days
  without spending. It can be shared as a picture, with or without amounts.
- Backups and exports hold all of this, too.
- Ask a question about your money, in Reports and in the search of the transactions: what you spent or received, how often, on average, your
  largest expense, what is in a wallet, what is left of a budget, or two periods compared. The app shows what it has understood, every part can
  be changed, and the answer leads to the transactions behind it. If it does not understand, it says so. Languages: English, Portuguese,
  Indonesian, Bengali, Chinese and Russian.

### Changed

- When you compare a wallet with the bank, an expense that is split with friends is ticked with all that was paid, and an import
  recognizes it by that amount.
- "Left until pay day" and the next twelve months count the payments of loans and savings groups.
- A backup is made even if the app has stored an amount or a day that no backup has room for. The backup page then says what was changed
  or left out.
- The manual has a chapter about savings groups and explains the other new pages. The privacy texts name what is new.

### Fixed

- A daily or weekly transaction with many dates behind it can become a yearly one with a last day. Before, it was counted from
  centuries ago, and no backup could be made with it. Those that are stored like this keep their next date and go on.

## [0.7.0] - 2026-12-26

### Added

- A recurring transaction can name the debit card it is paid with, as any other transaction can. If the card is deleted or
  switched off later, the transaction goes on without it, and uses it again once it is back.
- The filters of the transactions have your debit cards, if you have any. The list says which card it is narrowed to.
- Backups hold the settings of your reminders: which ones, the plan for credit card bills, the times and the low balance. They
  come back with a restore. If a reminder is off after that, the app says which one, and it asks for notifications
  when the phone lets none through. Older backups change nothing about them.
- Enter an income or an expense in one sentence in Russian, too. It now works in all ten languages of the app.

### Changed

- A backup that is not locked, although this phone or the place it comes from has locked ones, is only restored after a question.
- Before Android 12, "Add" in the notification of a bill opens the bill in the app. "Later" asks for the phone to be unlocked
  from Android 12 on.
- Hidden amounts stay hidden when the settings of the app can't be read.
- With drawn icons, the names of savings goals no longer begin with an emoji, on the screens and in notifications. If you
  have chosen emoji, they stay.
- If a sentence names a currency that several countries have, such as dinars or dollars, and it isn't clear which one you
  mean, the app leaves the amount empty and asks.
- Dialogs, sheets and menus take no tap while another app lies over the place, as the screens do.
- 30 days after you deleted a wallet, only an empty entry is left of it, with its currency and the dates it was made and deleted. Its
  limit, its days and its interest go too.
- "Delete all my data" goes on to its end when something can't be deleted, and tells you. It does so too when the app was closed
  meanwhile and does the rest at the next start.
- The privacy texts say what stays after 30 days, and which settings "Delete all my data" keeps.

## [0.6.0] - 2026-12-26

### Added

- A tour for the first start. It darkens the screen, shows the button it speaks of and goes on when you have
  tapped it: how much cash you have, where else you have money, a first expense, and what is left. Every
  step can be left out with "Not now", and nothing is saved that you did not save yourself.
- A manual in the settings, in place of the help page. It has short chapters with small drawings, a search,
  all the questions of the help page, and "Show me", which starts a tour on the real pages.
- Reports, Planning and the page for backups say once what they are good for, if the app is new to you.
- A new wallet begins with the question what it is: cash, a bank account, a savings account, a credit card, a debit card, a
  prepaid card, an e-wallet or something else. The form then asks only what belongs to it. Your wallets stay as they are, and
  you can say what they are at any time.
- Debit cards. A debit card belongs to an account and has no money of its own. When you enter an expense, it stands below its
  account; the money leaves the account, and the transaction remembers the card. The page of the account shows what was
  paid with each card this month. "Took out cash" is a transfer to your cash. The app never asks for the number of a card.
- If you once made a wallet for a debit card, its menu has "This card belongs to an account". From then on you enter new
  expenses with the card, and the old wallet stays with everything in it.
- Savings accounts with an interest rate show about how much interest to expect. On the day it is due, you can enter it with
  one tap, with the amount open to change. The app never enters it by itself.
- A wallet can be left out of the everyday money. It stays in the total, but "Left until pay day" does not count it. Savings
  accounts begin that way.
- For each account you can say below which balance you want to know. The page of the account and Home say so then.
- A sentence such as "lunch 12.50 with my Visa" finds a debit card, too.
- Exported tables have the kind of each wallet and the debit card of each transaction.
- A category "Interest" for income.
- You decide how you are reminded of credit card bills: 14, 7, 3 or 1 days before, on the due day, or several of
  these, and every day until the bill is paid if you like. A reminder can stay in the app, or come quietly, as usual or
  urgently. Each card can have its own settings.
- A reminder of a card bill has two buttons. "Already paid" opens the payment, filled in, and "Remind me tomorrow" brings
  it back the next day. It asks whether the amount matches your bank, and says when the due day is on a weekend.
- A bell on Home shows how many notifications are new. Behind it are card bills, bills, debts, budgets that are nearly
  used up, accounts with too little in them, interest to enter, debit cards that expire and backups that need a look, day
  by day. Each can be opened or cleared.
- After a part of a card bill was paid, what is left stays in the list, and you are reminded of it from the due day on: once,
  or every day until it is paid if you have chosen that.
- A quiet notification, once, when there is less in an account than you want to keep there. It has a switch of its own.
- "Send a test" in the settings of the reminders shows what a reminder looks and sounds like.

### Changed

- If you have never changed the reminders, card bills are now announced three days before as well.
- New icons. Categories and savings goals have drawn icons in quiet colors instead of emoji, which looked
  different on every phone, and the icons of the whole app have one style. Nothing in your data changes. If
  you prefer emoji, choose them in the settings under "Icons of categories".
- Choosing an icon has a page of its own with about 100 icons in groups and a search. An emoji of your own
  works as before.
- A category has one of nine colors. One with another color from before is shown in the nearest of them.

### Fixed

- With app lock on, or after hiding the amounts, a reminder of something that is due no longer disappears before it is dealt
  with.
- When you allow notifications later on a day, the reminders of that day still come.
- The app no longer tries its daily work again and again on a phone where it is not set up yet.
- When you add a credit card on which you already owe something, the app asks how much of it is on the bill that has been
  made. Before, all of it was on the next bill, and the first due day was missed.

## [0.5.0] - 2026-12-25

### Added

- An income or an expense in one sentence. Tap "In one sentence" on the form of a new transaction and
  write, for example, "coffee 3.50 yesterday cash". The app fills in the amount, the day, the wallet, the
  category, the description and tags such as #holiday, says what it has understood, and saves nothing
  by itself. What is not clear stays empty. "Undo" brings back the form and the sentence.
- You can also say the sentence: the microphone on your keyboard types into the same field. The app itself
  never hears your voice and needs no permission.
- It works in nine of the ten languages of the app; Russian is still missing. It understands digits and
  number words, on the phone and without the internet. The sentence is not kept.

### Changed

- The app is now called Pennyjot. For Android it is a new app, so it is installed next to the old one and
  starts empty. Save a backup to a file in the old app, and choose "I have a backup" on the first screen of
  the new one.

### Fixed

- In "Recently deleted", a second tap on "Put back" at the wrong moment did the same again and could show a
  message that did not fit.

## [0.4.0] - 2026-12-25

### Added

- A report as a PDF, for a month, a year or any dates: income, expenses and what is left, compared with
  the period before, a chart, income and spending by category, and each wallet with its balance before
  and after. If you want, it lists every transaction. "Report as PDF" is in the menu of the reports. You
  can save it, print it, or send it to a partner or the tax office.
- Reports show income by category as well, below spending.
- Credit cards. A wallet can be a credit card, with a limit, a statement day and a due day if you like. Its
  page shows what you owe, what is still available, the last bill with the day it is due and the next
  one. "Pay the bill" fills in the amount. A wallet you have can become a card, and a wallet again.
- Reminders of card bills, on the day they are due and, if you like, some days before.
- "Left until pay day" plans the card bills that are due before that day.
- An expense with a credit card can be paid in instalments. Each month one part is added, and the parts add
  up to the price to the last cent. The rest can be paid at once from the page of the card.
- A currency can have a second exchange rate, for countries with an official rate and another one that
  people really get. You type it, no update changes it, and a switch decides which of the two counts.
  A transfer between currencies offers what arrives at either rate.
- The next twelve months: from Planning, a line and a table show what your balance may be at the end of
  each month. They count recurring transactions and bills, debts with a due date and, if you like, an
  average of your everyday spending. What is owed on credit cards and instalments still to come are in it.
- A transaction can be split into several categories, such as one receipt with groceries and things
  for the household. You say how much goes where, and the last category gets what is left over.
  Reports, budgets, the search and "Left until pay day" count each part in its own category, while
  your wallet and the list have one transaction. Each part can have a note, and the search finds it.
- Exported tables have one line for each part of a split transaction, with the same code. The import
  of this app puts them together again.
- Tags such as "Holiday 2027" hold together transactions of any category and wallet, up to ten for each.
  A tap on a tag shows everything that has it and what it adds up to. The search and the filters know
  tags too, and under Settings > Tags they are renamed, joined and deleted. A purchase in instalments passes
  its tags on to each instalment.
- Tags are in the exported tables, and come along when transactions are imported: labels, tags or
  events of Money Lover, Bluecoins, Money Manager, Wallet by BudgetBakers, Spendee, 1Money and My
  Expenses, or a column with tags in any other file.
- Two more widgets for the home screen: what is left until pay day, and up to three budgets with what is
  left of them. They hide their amounts like the one with the balance, and change at midnight too.
- On tablets and large unfolded phones, transactions, debts, plans and settings stay on the screen
  while what you open from them is shown beside them. What you are typing stays when you turn, fold or
  unfold the device.

### Fixed

- A second, very quick tap on "Adjust balance" while comparing with the bank no longer books the
  difference twice.

## [0.3.0] - 2026-12-24

### Added

- Home shows what you spent this month compared with the same days of last month, budgets that are
  nearly used up, what is due in the next seven days, and your latest transactions.
- Home shows how much is left until pay day: the money in your wallets, less what is planned before
  that day and what your budgets still have. A tap explains it line by line, and pay day can be a day
  of the month, every week or two, or the day a recurring income comes.
- A tab for all transactions. Search and filters also find categories and wallets, and show what the
  transactions found add up to. You can search without accents ("cafe" finds "Café"), and spell
  Arabic words either way.
- A transaction can be repeated.
- In reports a category opens up into its subcategories, and each number leads to its transactions.
- A wallet can be left out of the total. Wallets without an exchange rate are named under it.
- About once a month the app checks the balances and its data file, and says so if something is wrong.
- Transactions can be imported from a CSV file of another app or of a bank. The app recognises the
  files of ten other apps, and shows everything before it is added. The last import can be undone.
- "Export everything" puts your data into one file, as tables that every spreadsheet app opens:
  transactions, wallets, savings goals, budgets, recurring transactions, debts with their payments,
  categories and currencies. You choose the time and the wallets, and whether photos come along. The
  app can import the transactions from this file again.
- An expense takes an amount, a tap on a category and Save. The form opens with today's date, the
  wallet you used last and the categories you use most.
- What you enter often is offered as a suggestion, and descriptions are completed from earlier ones.
  Your phone works this out by itself.
- After saving, the app says what was saved and offers to undo it.
- Subcategories, also below the categories that come with the app. When you delete a category, its
  subcategories become main ones.
- Categories can be searched, and stand in the order of your language with the most used ones first.
- "Add expense" and "Add income" after a long press on the app's icon, and a "+" on the widget.
- A first screen that suggests the currency of your country. "Start" creates a first wallet, or
  you restore a backup right there.
- Home leads a new user on: to the first expense, to entering what is there already, or to importing
  from another app. A wallet that slips below zero because its balance was never entered says so.
- Backups to a folder, every day, week or month when something has changed. It can be on a memory card,
  or be one that a cloud app copies, and needs no account. The newest five stay there.
- The backup screen says first whether your data is safe. Home tells you when there is no backup, when
  the last one is old, and when automatic backups have stopped, with the reason.
- A backup can be restored from a folder, also on a new phone. The app lists those it finds, and the
  photos come along.
- Photos are part of backups in Google Drive too. Each one is copied only once.
- Google Drive is connected when you want backups there, and can be disconnected again.
- Backups can be locked with a password that only you know. Then neither Google nor anyone who finds
  the file can read them. If you forget it, nobody can open them, so the app asks now and then whether
  you still know it.
- Savings goals: what you save for, how much is there, and what to put aside each month to have it
  in time. Money goes in and out by transfers with your wallets, also regularly, and never counts
  as spent. A goal can't fall below zero: a regular transfer waits until there is enough.
- Any currency of the world, from a list that finds it by name, code, symbol or country. It gets
  its exchange rate from the internet, from you, or none for now.
- The symbol and the number of decimals of a currency can be changed.
- Your month can start on any day, on your pay day for example.
- Budgets for everything you spend, for a week or for two weeks, and budgets that carry over what
  is left. Each says how much there is for every day that is left.
- Bills: a recurring transaction can ask you first. When it is due you add it, with another
  amount if need be, or skip it. It can also have a last day.
- Reminders of bills and debts, and a question in the evening if you want one. While app lock is
  on, they show no names and no amounts.
- Photos of receipts on transactions and debts, up to five each. They are encrypted on the phone, and
  part of your backups.
- Everybody you have debts with has a page: what is open all in all, the debts with their payments, and
  a new debt with one tap. The name can be corrected in all debts at once.
- One payment can go to several debts. You see which ones it pays back before you save it, and you can
  undo it. "Settle up" sets off what you owe each other, so that only the difference is paid.
- A summary of the debts with somebody can be sent to them, as text or as a picture. You see it first,
  and nothing else about you is in it.
- Names you have used before are suggested for a new debt. The app does not read your contacts.
- Help in the settings: answers to common questions, from a wrong entry to a new phone, what is new
  in each version, and a way to write to the maker of the app.
- If the app closes unexpectedly, you can send a report. You read it first, and nothing is sent by
  itself.
- The app asks before it throws away what you have typed, and still has it when Android has closed
  the app in the meantime.
- A light tick when something was saved or deleted, unless your phone's vibration is off.
- Made for every size of screen: a tablet, an unfolded phone, half of a split screen, and a phone
  held sideways, where the button that saves stays above the keyboard.
- With a keyboard, Enter goes on to the next field, Esc goes back, and a ring shows where you are.
- The licenses of all open-source software in the app.
- "Wallpaper colors" in the settings, for Android 12 and later: the app and its widget take their
  colors from your wallpaper.
- An eye next to the total on Home hides all amounts, in the whole app, in the widget and in
  notifications, until you tap it again.
- "Compare with the bank" in the menu of a wallet: enter the balance of your bank or count your cash,
  mark the transactions you find there, and see what is left over. The list of the wallet shows what
  you have compared, and a filter what you haven't.
- A transfer can have a fee. It counts as an expense, and stays with its transfer.
- "Recently deleted", in the menu of the Transactions tab and in the settings: put transactions back
  for 30 days, with their photos, or delete them for good.
- A recurring transaction can end after a number of times. The list shows how many are done and what
  is left to pay, for instalments for example.

### Changed

- Lists of transactions have one block for each day, with the day's total, and look the same everywhere.
- A transaction opens with a tap and offers to edit, repeat or delete it.
- Deleting a transaction, a category, a currency, a budget or a recurring transaction doesn't ask
  first any more; it can be undone. So can a bill that was added or skipped, and a transfer.
- A transfer has the same form everywhere, also from the menu of a wallet. Between two currencies it
  says what arrives. If the bank had another rate, you can put that right, also later.
- The back gesture shows where it leads.
- Settings are behind the gear on Home. Budgets, recurring transactions and debts are in the new
  Planning tab. When the phone is turned, the tabs are at the side.
- Debts with people are kept apart from transfers between your own wallets, and the list has one line
  for each person.
- Deleting the payment of a debt can be undone, so the app doesn't ask first any more. So can
  recording one.
- The CSV file of a wallet has its column names in your language and fits the spreadsheets of your
  region. Main category and subcategory have a column each, and the detailed file also names the
  other wallet of a transfer. The app can import these files again, too.
- Screens change faster.
- Automatic backups to Google Drive are only made when something has changed, and can be monthly.
- Before a restore the app shows when the backup was made and how much is in it.
- A transaction without a category goes under "Other", and so does a recurring one. It used to be
  refused.
- The app stays quick after years of use. With 20,000 transactions, Home, a wallet with few entries
  and a report of several years open many times as fast, and nothing stands still meanwhile.
- The app opens faster, above all if you have used it from the first version on. The download is
  smaller.
- Amounts have the decimals of their currency, and are written the way your country does, also
  when you choose another language for the app.
- Thousands are separated while you type an amount, and "1,500" is understood.
- Recurring transactions are also added while the app is closed, in the morning of their day.
- A budget for a main category includes its subcategories.
- A tap on a budget shows what was spent from it. From there, or with the pencil next to it, you
  change the budget.
- A wallet whose currency has no exchange rate is left out of the total, and the app says so. It
  used to count one to one.
- "Online rate" is only said about a rate that was really fetched, with its date.
- A look of its own: a new icon, one green, and a card with your balance that is the same in the
  app and in the widget. The colors no longer come from the wallpaper unless you ask for it.
- Expenses are orange instead of red. Together with the green of income, people who can't tell red
  from green see the difference, too.
- The app opens with one start screen and then shows your data, without spinners in between.
- Amounts line up under each other in Arabic, too.
- A small widget writes a long amount in smaller digits, or ends it in "…". Its last digits used to
  be missing.
- There is no signing in any more, and no guest mode. Your data belongs to your phone. If you used
  a Google account, the app goes on with its data and its backups.
- Data of another account that was used on the phone can be saved to a file or deleted.
- After "Delete all my data" the app starts from the beginning. If the backups in Google Drive are
  deleted too, Google gets its permission back.

### Fixed

- A phone whose clock is far ahead for a while no longer fills the history with years of recurring
  transactions. After more than three months without the app it asks first, once for all of them.
- What you switch on or off is kept, also when you leave the page right after the tap on a phone that
  is busy.
- On a phone set to a language that the app doesn't speak, it uses the next of your languages that it
  knows. It used to be English.
- Backups made with the first version of the app get their currencies and starting balances.
- Settling a debt with a wallet that was deleted names the amount that really comes back.
- After restoring several backups, all of it can be undone, back to what was there before the first.
- When the amount of a transfer between two currencies is corrected, what arrives is converted at the
  whole exchange rate, also if the first amount was worth only a few cents.
- A budget whose currency has no exchange rate is left out, and the app says so.
- Very large amounts from the first versions can be corrected and deleted.

## [0.1.2] - 2026-12-24

### Fixed

- The update from the very first version also works when its database looks a little different from
  the one in this repository.

## [0.1.1] - 2026-12-24

A safer version for the phone that already has the app. It keeps all data.

### Changed

- New versions are under the GNU General Public License, version 3, instead of the MIT license.
- If the app can't open its data, it changes nothing and offers to try again. Starting with an
  empty app is your choice, and your data comes back if it can be opened later.
- Backup files and exchange rates are checked more strictly before they are used. A rate that
  has jumped is only used after you have looked at it.
- App lock is stricter, and taps through another app's window don't count.
- On Android 16 and later the widget can't be placed on the lock screen.
- The privacy page says exactly what is kept, where, and for how long.

## [0.1.0] - 2026-12-24

The first complete version. It was not published in a store.

### Added

- Wallets in any currency, and their total in the currency you choose.
- Income, expenses and transfers with categories, search and filters, for one wallet or all of them.
- Transfers between currencies, with the amount that really arrived.
- Undo after deleting a transaction.
- Recurring transactions, such as rent or a salary.
- A monthly budget for each category.
- Reports for a week, a month, a year or any dates, compared with the period before.
- Debts with other people, with part payments and due dates, and between your own wallets.
- Categories and currencies of your own. Exchange rates can be updated once a day.
- Backups to your own Google Drive, by hand or automatically, and to a file.
- Undo for 7 days after restoring a backup.
- Export of transactions to CSV.
- App lock with fingerprint, face or the phone's PIN.
- "Delete all my data" in the settings.
- A home-screen widget with the total balance.
- Ten languages, light and dark theme, and labels for screen readers.

[Unreleased]: https://github.com/YoussefSolh/PersonalWallet/commits/main
[0.7.0]: https://github.com/YoussefSolh/PersonalWallet/commits/main
[0.6.0]: https://github.com/YoussefSolh/PersonalWallet/commits/main
[0.5.0]: https://github.com/YoussefSolh/PersonalWallet/commits/main
[0.4.0]: https://github.com/YoussefSolh/PersonalWallet/commits/main
[0.3.0]: https://github.com/YoussefSolh/PersonalWallet/commits/main
[0.1.2]: https://github.com/YoussefSolh/PersonalWallet/commits/main
[0.1.1]: https://github.com/YoussefSolh/PersonalWallet/pull/2
[0.1.0]: https://github.com/YoussefSolh/PersonalWallet/tree/22aa9d044362d12c2929556f4626ea729f40a3db
