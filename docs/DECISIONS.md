# Decisions

How the app behaves where there was more than one reasonable way, and why. A change here is
fine, but it should be made on purpose.

## Money

- **Amounts are exact.** `BigDecimal` in the code, text in the database, never floating point.
- **Each currency has its own number of decimals**: none for the yen, three for the Kuwaiti dinar.
  The user can change it. What the app calculates is rounded to them once, at the end. An amount
  that has more, from before a change, is shown in full and never rounded silently.
- **Numbers are written the way the phone's country does**, also when another language is chosen
  for the app; the digits follow the language. What people type may have the separators of any
  country. A single one in front of three digits stands for thousands. Only in a currency with
  three decimals does it mean what it means in the phone's country.
- **Two currencies with the same symbol** are both shown with a longer one: US$ and CA$.
- **A balance and its transaction change together** in one database transaction, or not at all.
- **Editing a balance** writes a "Balance adjustment" transaction. Nothing changes a balance silently.
  Only a wallet without any transactions simply starts with what is entered.
- **Currencies and rates belong to the phone.** A backup contains them; restoring adds the
  missing ones and never overwrites a rate that is already there.
- **A currency can be used without an exchange rate.** Nothing is ever counted one to one: what is
  in it is left out of totals, reports and budgets, which say so, and a transfer asks for the
  amount that arrived.
- **A rate is only called an online rate when it was fetched**, and is shown with its date. One the
  user typed is never replaced, not even after another currency has become the default.
- **The default currency can be changed.** All rates move with it in one transaction. Reports
  convert at today's rates; each transaction keeps the rate and the converted amount of its day
  as a record.
- **Transfers** store what was credited, so that an edit or a deletion takes back exactly that.
  Between two currencies the form suggests what arrives at the saved rate, and the user can say what
  it really was, also later. Changing only the amount keeps the original rate. Overdrawing a wallet
  is allowed, with a warning.
- **The fee of a transfer** is an expense of its own in the wallet that pays, under "Other expense".
  It goes where its transfer goes: it is changed in the form of the transfer, and is deleted and put
  back with it. Deleted by itself it leaves the transfer, which is complete without a fee. A savings
  goal pays none, because nothing is spent from it. A search for "fee" finds all of them.
- **Deleting a wallet** deletes its own income and expenses. Transfers with other wallets stay,
  and the other wallets keep their balances.
- **Budgets** keep the currency they were set in.
- **A split transaction is one transaction.** Its parts are in its own row, so nothing can lose them
  when it is deleted, undone, copied or restored. Whoever adds up by category goes through
  `Transaction.shares`, whoever adds up wallets does not. A form can't save parts that do not make up
  the amount, and neither can a use case. A restore leaves such parts out and keeps the transaction.
- **The parts are converted together.** Each converted and rounded by itself, three thirds of a dollar
  would be 0.99. So a part is worth what the amount up to and with it is worth, less what the amount
  before it is worth. The categories of a report add up to its total this way.
- **A list of one category shows what counts there**: 15.00, and below it "of 55.00". Its sum is the
  number of the report that leads to it. A search for a word counts the whole transaction, because it
  is about finding and not about a category.
- **A suggestion takes over one category.** The last receipt from a shop says little about how the next
  one is split. Repeating a transaction keeps its parts.

## Debts

- A debt with a person is a record of its own, with part payments, and is never counted as
  income or spending. Its amount, wallet and date are fixed after saving: delete and add it again.
- **People are known by their names alone.** There is no list of them, and the app does not read the
  contacts. Spaces, upper and lower case, and characters nobody can see make no difference. Nothing
  else is guessed: accents and initials count, because two people must never be thrown together.
- **A name can be corrected in all debts at once.** That also puts two spellings together. The app
  asks before it does so with somebody who has debts already, because it can't be taken apart again.
- **The sum with a person** is the difference of both directions. Debts in one currency are added up
  as they are. Several are converted at the saved exchange rates, and what has no rate is left out and
  named.
- **One payment for several debts** goes to what is due first, then to what has no due date, the
  oldest first. Each currency and each direction is on its own. What goes to which debt is shown
  before it is saved, and more than what is open is refused.
- **Each debt gets a transaction of its own** for its part of such a payment, so the part can still be
  deleted alone. They are saved together or not at all, and "Undo" takes back all of them.
- **Settling up** sets off what both owe each other, only when the user asks for it and only within
  one currency. That part is recorded as paid without a wallet. Only the difference goes through
  one, because only that money has changed hands.
- **What is set off is recorded in pairs**, as much on each side, and both halves know each other. Deleting one of them, or its debt, opens as much
  on the other side, and undoing closes it again. An expense that was deleted doesn't come back once the other debt was paid in another way.
  What was set off before 0.8.0 has no such link, so the question before deleting says that the other debt stays paid.
- **The summary for the other person** says neither "you" nor "I", so it is right for whoever reads it,
  and no language has to choose between a polite and a familiar "you". Amounts stay in their own
  currency: which one the user counts in, and at which rates, is nobody else's business. It is short
  enough for a messenger: about thirty lines, with what is older summed up at the beginning.
- **The user sees the summary before it leaves**, and can leave out settled debts and descriptions. The
  picture of it is drawn the same way on every phone, on white.
- A transfer between one's own wallets can be marked as a debt. A settled one can't be deleted
  before its settlement.

## Splitting a bill with friends

- **Each amount stands where it belongs, so nothing has to be counted differently.** Whoever pays 60.00 for four has an expense
  of 15.00 and has lent 15.00 to each of the three others. These are four transactions in the same wallet, on the same day. The wallet has lost
  60.00, reports and budgets count 15.00, and every rule for balances, card bills and debts is the one that was there before.
- **What was paid for all is kept with the expense only to be shown**, and to fill in the form. No sum is made with it.
- **When somebody else has paid, no wallet is involved.** The user's part is an expense without a wallet, and a debt to whoever paid. It is
  the only kind of expense without a wallet. It counts in reports and budgets on its day, and paying it back later is no second expense.
  A report about some wallets leaves it out.
- **A debt names its expense** (`expenseId`), which is something else than the transaction the money was handed over with. They are made,
  changed, deleted and brought back together.
- **The user's part takes what rounding leaves**: 10.00 for three is 3.33 for each friend and 3.34 for the user. If somebody else has paid, that person has the
  rest. Parts are always rounded down, so nobody ever owes more than their part. All of them together are always the total.
- **Equally, by shares, or by amounts.** With amounts the user types what the others owe, and has the rest. A tip is part of what was paid.
- **The user has a part, and so has everybody else.** Who only pays for others lends money, and that has a form of its own. So the
  form does not save a part of zero, not even one that is zero only because it was rounded.
- **One name twice is one person**, with both parts in one debt.
- **Only the user's part is split into categories**, because only that is spent. Parts that made up the whole before are made smaller
  in proportion.
- **A credit card** has the whole price on its bill. **A debit card** is named by the expense and by what was lent with it.
- **Another currency**: the debts are in the currency of the wallet that paid. If somebody else has paid, the user chooses one.
- **Not in instalments**, because nobody could say whether the friends owe everything now or a part each month. Recurring transactions
  have no friends either; one that was added can be split afterwards.
- **Repeating takes the same people along**, on the form, where they can be taken out before anything is saved.
- **A friend pays back** as with any debt: less leaves the rest open, and more than is open is refused.
- **Changing the expense changes the debts**, also when somebody has paid back already, as long as the new part is not less than that.
  Otherwise the payment has to be deleted first: the app can't know what became of that money, and never changes a payment.
- **Whoever is taken out of a bill leaves a deleted debt behind** for 30 days, which nobody sees. The photos of the debt hang on it, so that
  undoing brings them back too. After that they go, and their files.
- **Deleting the expense deletes its debts**, and undoing brings all of it back, for 30 days. There is a question before it only when something was paid back,
  because those payments go too.
- **Deleting such a debt doesn't delete money that was spent.** What is still open goes to whoever has paid: a friend's
  part becomes the user's own, and what the user doesn't have to pay back any more was no expense. What has been paid back stays. The question before it says so.
- **Deleting the wallet leaves the debts**, because the friends still owe the money. They are ordinary debts from then on.
- **A bank has one line of 60.00.** So a tick on the expense is a tick on what was lent with it, and an import compares the whole amount.
- **An imported expense that is shared is no longer part of its import.** Undoing the import leaves it, because its debts would stay behind.
- **In a list a bill is one row**, as at the bank: all that has left the wallet, and next to it the user's own part. So the day's total is
  still what the rows add up to. Where a list is about one category, or finds only one of the transactions, each stands for itself.

## Records for circles, loans, belongings and shared bills

- **Every movement of the user's own money is an ordinary transaction**, whatever it is for. A savings circle, a loan and a debt
  only name theirs. So a balance is always what its transactions make of it, and nothing has to be kept in step.
- **What comes back is not spent, and what is owed is not earned.** Money paid into a circle and its pot, the money of a loan and
  paying it back have categories of their own, which reports and budgets leave out. The interest of a loan is spent.
- **These transactions change only where they were made.** The list doesn't change or delete them, or put them back, because the
  circle or the loan would then say something else. The interest has an ordinary category and is protected all the same.
- **Deleting a wallet leaves the payments.** Its transactions go, but what was paid was paid.
- **A deleted circle, loan or belonging is kept for 30 days** with all that is below it, and then goes for good. The debts of a
  shared bill go and come back with it. Once the bill is deleted for good, they are too.
- **A restore keeps a payment whose transaction is missing**, without the link. What belongs to a circle, a loan or a belonging that
  is not in the backup is left out. A recurring payment for a loan that is not there goes on as an ordinary expense.
- **Bills with friends and payments may be 200,000 in a backup**, not 10,000 as other records: a few every week come to that many
  in some years, and a backup must never fail because somebody uses the app a lot.
- **One value never keeps a backup from being made.** The app stores no amount with more than 18 digits before the point, no day outside
  1900 to 2200 and nothing else that a backup has no room for. If something like that is there all the same, from an early version for example, it
  is brought to the nearest value there is room for, or its record is left out. The backup screen names what it was. The balances stay what they are.
- **What an earlier version has stored is never refused later.** A rule that 0.7.0 counted from before 1900, or let run beyond 2200, is put right
  whenever it is read: the next date stays, and the count starts anew. The checks at the door are only for what is new. A test fills every table with
  what the forms of 0.7.0 could make at their limits, and then does with it what people do every day.
- **In the export they are tables of their own**, only for those who have any. In the table of transactions their money counts as
  "Debt", because that is neither income nor spending either, and the category says what it was.
- **An export of some wallets has no belongings**, because they are in none.

## A clock that may be wrong

- **When the last daily work is more than 92 days ago**, nothing that recurs is added by itself
  (`DailyWorkTimes`). Either nobody has used the phone or its clock has jumped ahead, and only the user can
  tell which. All dates wait, with one answer for all of them: "Add all" or "Skip all". Bills that ask each
  time are not among them. When the clock is put right, the question goes away by itself.
- **On the day on which that is found out nothing is cleared away**: no deleted transactions, and nothing
  that a restore has replaced. It happens a day later at the earliest, by the clock of that day.
- When the app last did its work belongs to the phone and is in no backup.

## Savings goals

- **A goal is a wallet of its own kind** that money reaches and leaves only by transfers. So saving
  never counts as spending, and currencies, history and backups work as for any wallet. Goals are
  part of the total, but are not offered where it is about income, spending or debts with people;
  `domain/util/WalletRoles.kt` has the rule.
- **The plan** spreads what is missing evenly over the months that are left, and over the weeks in
  the last eight of them. They are the user's months, as in budgets and reports. A goal is on track
  when there is at least as much as an even pace would have brought by now. Another amount or date
  starts a new plan with what is there.
- **A goal never goes below zero**, unlike a wallet, which can be overdrawn. That holds for every way:
  taking money out, correcting or deleting an earlier transfer, and putting a deleted one back. A
  recurring transfer that finds too little waits like a bill, and is added by itself once there is enough.
- **Money for a goal is no debt** between one's own wallets. When the goal is reached and closed, nothing
  would be left to pay it back with.
- **Only the user closes a goal**, not the day it is reached. Finishing and deleting ask where the
  money goes. A finished goal keeps its history, and its recurring transfers are paused.

## Savings circles

- **Money that is paid in is still the user's, and so nothing is spent or earned.** A transaction of a circle has a category
  that reports and budgets leave out, as with debts. Before the turn it is money that comes back, after it money that is
  still owed: what was paid in less what was got (`CircleBook.worth`). Together with the wallets that sum never changes,
  whatever is paid in or handed over. The total on Home counts the wallets alone, as with debts.
- **The balance of a wallet is its history here too.** What goes through a wallet is an ordinary transaction there, and it is
  changed and deleted only from its circle. Deleting the circle takes all of them out again, and "Undo" puts them back.
- **Only the user's own money goes through wallets.** An organiser holds the money of the others for a day or two, but it is
  not theirs. The list notes that somebody has paid, when, and if wanted whether in cash or by transfer.
- **One row is one share.** Two shares are two of them, with a turn each, and two halves have one turn together. Half a share
  pays half and gets half. An amount that can't be halved in its currency is refused, so that nobody loses a rounded cent.
- **The days are counted from the first one**, so the 31st comes back after a shorter month. Moving the first day moves all
  rounds; the days on which something was paid stay.
- **Turns can be exchanged until the money of one of them was handed over.** A whole share changes with everybody who has
  the other turn, half a share only with a half. A turn may be open, because groups often draw the order later. Whoever
  keeps only their own payments knows nothing of the others, so there only the turns before today are gone.
- **Once something was paid the amount, the currency and how often it is paid stay.** Otherwise what is paid would no longer
  fit. Rounds and people can still be added. There can't be fewer rounds than somebody has got the money for. A circle is only over
  when nothing is open between the user and the group.
- **A circle that began earlier can start up to date**: earlier rounds count as paid without a wallet, because its balance
  has them in it already.
- **"My payment was taken off"** writes down both the whole pot and the payment, so that the list is right and the wallet
  gets what really arrived.
- **A group that stops early leaves open what is open.** It keeps its worth, what is paid later is written down, and only
  "Nothing more will be paid" makes it zero. Such a payment is written down for the rounds that are still missing, in their
  order, so that it counts for them if the group goes on after all. That is not recorded as spending: the app can't know what the user thinks of it.
- **Reminders go with the bills**, with their switch and their days in advance: a payment on its day and once more on the day
  after, the turn on its day, and for whoever keeps the list, on the day after, that somebody has not paid. A notification
  books nothing, because the form asks for the wallet.
- **What others have not handed over yet is not counted in the forecast** once its day has passed: nobody knows when it comes.
  Late payments of the user are, today.
- **The message for the group** says neither "you" nor "I". It is shown before it is sent. The user stands in it with the name
  that they have given themselves, or as the organiser.
- **Elsewhere than in Arabic it is called saving in a group**, with one sentence that explains it, because most people who
  read these languages do not know the custom by its name.

## Kinds of accounts

- **The kind of a wallet decides which questions its form asks, and nothing about its money.** Every wallet, whatever its
  kind, is what it began with and its transactions. A wallet from before has no kind and looks as it did, until the user says
  what it is. A credit card and a savings goal are something else and stay what they were.
- **A debit card has no money of its own.** It is no wallet: it belongs to an account, and a transaction of that account can
  name it. So nothing can be counted twice, and there is no second balance to keep right. A prepaid card has money
  of its own, so it is a wallet.
- **The account of a card is fixed after saving**, because its transactions are in that account. A card that pays from two
  accounts, in dollars and in pounds, is added to each.
- **A transaction that moves to another account loses its card.** One without a card is right, and one with a card that
  can't have paid it is not.
- **Deleting a card changes no transaction**, and they still name it. So there is no question before it, only a way back. A
  card that is only blocked can be switched off instead.
- **A recurring transaction keeps its card, and each date looks whether it can be used.** While the card is deleted, switched
  off or of another account, the date is added without it, because the money leaves the account all the same. So deleting a
  card needs no question here either, and one that comes back is used again. The form shows a
  card that is switched off as well, says so, and keeps it until the user chooses another way to pay. Only a deleted one is
  no longer shown, and goes when the form is saved.
- **Taking out cash is a transfer** that names the card, and so does its fee. What was spent with a card this month is
  its expenses, as in the reports.
- **A wallet that is a debit card in truth is not converted.** Moving its transactions into the account would change balances
  that somebody has compared with the bank. Later entries go to the account, and the old wallet stays as history.
- **The number of a card is never asked for**, not even its last digits.
- **"Everyday money"** is what "Left until pay day" counts and what is offered first. A savings account begins without it, a
  bank account with it. The total and the next twelve months count all of it.

## Interest

- **It is an estimate, and says so.** For each day the balance at its end, or zero when it is below, times the rate, divided by
  365, also in a leap year. It is rounded once, and nothing is earned on interest within one stretch of time. Banks differ in all of this.
- **The day interest is paid belongs to the next stretch.** Otherwise the interest itself would change what it is worked out from.
- **Nothing before the day the account was added counts**, because the app does not know it. So the first time is often too little.
- **Without a rate there is nothing**: no estimate and nothing to enter. How often and on which day is only asked once there is one.
- **The app never books interest by itself.** It offers the form, filled in, and the bank knows the right amount.
- **Only interest after the day the rate was entered is asked for.** What came before is in the account already, under whatever
  category, and nobody should enter it twice. The app stores until which day interest is settled.
- **Three things settle it**: saving the form that the app has filled in, whatever the user made of it; income in the category
  "Interest" in this account, from a week before its day until a week before the next one; and "Already entered". Home, the
  notifications and the page of the account all go by the same day, and undoing takes it back. Only the last time is offered:
  somebody who was away for months corrects the balance.
- **Deleting such an entry later does not bring the question back**, only "Undo" right after it was entered does. Whoever
  deletes it a week later knows of the interest, and can enter it without being asked.

## Credit cards and instalments

- **A credit card is a wallet of its own kind.** What is bought with it is an expense of that day, what is
  owed is a balance below zero, and paying the bill is a transfer. So nothing is ever spent twice. A
  wallet can become a card and a wallet again; its transactions are not touched, and the limit and the
  days are remembered.
- **Bills are not stored**, they follow from the transactions, the statement day and the due day. When the
  user corrects the statement day all of them are cut anew, and what is owed stays the same.
- **A purchase on the statement day belongs to the bill of that day.** The 29th to the 31st are the last day of
  a shorter month. A due day after the statement day is in the same month, any other in the next.
- **Whatever comes in counts against the oldest open bill**: a payment, a refund, a correction. What is paid
  too much is a credit for the next purchases.
- **What a card starts with** may be on the bill that was made already, which is due in a few days. Only the user knows, so the
  form asks: all of it, a part, or nothing. What is not on that bill, and all of it on a card from before this question, is on the
  first bill made after the day the card was added. A bill made on that very day counts as made already.
- **The total counts cards**, with what is owed taken off. "Left until pay day" does not count them among the
  money; bills that are due before pay day are planned payments, with what recurring transactions will still
  put on them, less the payments that are planned already. What is due later is named below them.
  Without a statement day and a due day all that is owed counts, because too little is safer than too much.
- **Instalments are a recurring expense** that runs a number of times and knows the whole price. The parts are
  rounded down, and the last one takes the rest, so that they add up to the cent. Each part is an
  expense of its month, as on the bill, but the whole rest is taken off what is available on the card.
- **The number of instalments is the same in every time zone.** Around the end of a month a date can be up to three days off
  elsewhere, so the last one is looked for near its moment and not on its day. The price adds up after any journey.
- **The price and the dates of a purchase in instalments can't be edited**, only its name, category and wallet.
  It has one category, because every instalment is one recurring expense; the form says so where splitting would be.
  Paying the rest at once adds one expense of today. Someone who made a mistake deletes it and enters it again.

## Loans

- **A loan starts from what is left today**, because most people know that and not how it began. What was borrowed once is only
  there for the bar.
- **Two of payment, number of payments and rate are enough**, and the app works out the third. A rate that it has worked out
  says so. With all three the last payment takes the rest, however large: some cars are paid off that way.
- **It is an estimate, and says "about".** The interest of a month is a twelfth of the yearly rate on what is owed, rounded to the
  currency, however many days the month has. Coins that rounding leaves over go into the last payment and are never one of their own.
- **A payment that does not cover the interest is refused** when a loan is saved, because such a plan never ends. When it comes to that
  later, the page says that there is no end in sight.
- **Paying back is no spending, the interest is.** So a payment from a wallet is two transactions: one that reports and budgets
  leave out, and an ordinary expense under "Loans & debt". Together they are what the wallet has lost. A single one in two parts would need
  every sum in the app to look at parts. At the bank it is one line, and `paymentsInTwo` says which two belong together.
- **The money of a new loan is no income.** The form asks whether it arrives now.
- **The bank's figures win.** Each payment can have the interest that the bank names, and "Correct what is left" sets what is owed
  without moving money. The plan goes on from there, and a zero ends the loan.
- **A payment smaller than the interest leaves the debt as it is**, because only the bank knows what it does about the rest.
- **An extra payment makes the loan shorter** and leaves the payments as they are. What it would change is shown for what the user types,
  without advice, and says that a fee of the bank is not counted.
- **A recurring transaction asks for the payments** and never adds one by itself. So reminders, the bills on Home, "Left until pay day" and
  the next twelve months know them. It is hidden behind the loan: wherever its line is tapped, the pages of the loan open.
- **Looking ahead goes by the plan of the loan**, payment by payment (`RuleOwner.withPlans`), because they are not all the same. The
  recurring transaction itself only holds the next one.
- **In the details of its transactions there is only a way to the loan**, also for the interest. Edit and Delete would leave the loan and the
  wallet with different stories.
- **A budget for the interest counts it once.** In "Left until pay day" the whole payment is planned, and its interest is set aside in the
  budget it falls into, as with any bill in a category with a budget.
- **A date that is left out moves the end by a month.** What is owed stays the same until the bank's figure is entered.
- **A loan whose wallet was deleted goes on**, and its payments can come from another wallet or from none. The dates are counted all the same.
- **The form of a loan changes only what the user has changed.** A payment can be answered from a notification while it is open. How many
  payments are left was counted when it was opened, and those made since then are taken off. The form for a payment pays only the date it was opened for, which it names. Both also
  hold for a form that Android puts back after it had closed the app.
- **Without a wallet** a loan books nothing and reminds of nothing. Its payments are only written down. They also count the dates,
  so a date that was left out before the wallet went is written down too, as a correction of nothing. A new first date in its place would
  move a loan from the 31st to the 28th for good.
- **Deleting a loan deletes its transactions**, as with a debt between people, so there is a question before it. One that is paid off stays as a memory.
- **Monthly payments only.** That is what almost every loan has, and a form with one question less.

## Everything you own

- **It is a page in Planning and not the total of Home.** Home says what there is to spend. What is owed on loans, and what a
  car is worth, would make that number useless.
- **Everything is there once.** Savings goals and cards are wallets already. A loan is only what is left of it, while its money is
  wherever it went. A wallet that the user leaves out of the total is left out here too, and is named.
- **Each thing stands on the side it is on.** An overdrawn account is owed, and a card that was paid too much is not.
- **Values come only from the user**, with their day. The app looks up no prices, because that would tell somebody what the user owns.
  A value is marked as old after three months for gold and investments, and after a year for the rest.
- **What is sold gets the value zero** and keeps its past. Deleting takes it out of the past as well.
- **The line begins where the app knows something**: a wallet with the day it was added or its first transaction, a debt with its date, a
  thing with its first value. It has the ends of the months, at today's exchange rates, so that it shows what the user did and not what currencies did.
- **A new loan asks for what was bought with it**, on its page and only until the first payment. Without the car a loan for a car looks like
  a loss of all that money. The line is not smoothed for it: nobody knows what the user has bought.
- **Interest that is still to come is not owed yet**, so it is not taken off.

## Notifications

- **A card bill is told of three days before, on the due day and once more on the day after.** That is what the app
  suggests, at nine in the morning. Whoever has ever changed a reminder in an earlier version keeps exactly what was chosen.
- **There is one plan for all cards, and a card can have its own**, kept with the card and so in backups. The time of the
  day is one for all reminders: with several, the app would have to be woken several times a day.
- **Never before the bill is made**, because until then nobody knows how much it will be. "14 days before" falls on the
  first day of the bill when there are only ten.
- **Every day until it is paid begins on the due day**, not with the first reminder. Otherwise the days chosen before it
  would mean nothing.
- **A paid bill is told of no more.** "Already paid" opens the transfer, filled in. If less was paid than
  the bill asks for, the rest stays in the list. The phone says nothing about it before the due day, because the user has just
  dealt with it. From that day on it is like any bill, because it can cost a fee: told of on that day, and every day until it
  is paid if the user wants that. A part that is paid on the due day or later is followed by one more reminder on the day
  after it was written down. All that holds as long as the transfer is there. If it is deleted or undone, the bill is as
  open as before.
- **"Add" in the notification of a bill needs an unlocked phone.** From Android 12 on the button asks for that, before that
  it opens the bill in the app. The app itself looks as well, before it books anything. Android passes the tap on a moment
  before the phone counts as unlocked, so the app waits up to five seconds for that. If the phone stays locked, the
  notification gives way to one that says that nothing was added and opens the bill.
- **What names something doesn't stay when it must not.** At every start the app replaces notifications that app lock would
  not let through, and those with amounts while these are hidden.
- **Nothing is booked from the notification of a card.** The app can't know when and from where it was paid.
- **"Remind me tomorrow"** brings the bill back with the other reminders of that day. It adds one and takes none away.
- **Only in the app, quiet, normal, urgent** are groups of their own, because Android lets the app decide only once how
  loud a group is. "Normal" is the group there was before. Whoever has silenced that one in the phone's settings hears of
  no card bill through another. Urgent comes up over other apps, but never fills the screen.
- **No exact alarm.** A reminder may come late, and much later when the app has not been opened for days, because Android
  saves the battery. The settings say so, and that a widget helps.
- **With app lock on there is one notification for all card bills**, and it stays until the last of them is dealt with. It
  notes the ids of the bills, which name nothing. When app lock is switched on, or the amounts are hidden, such ones take the
  place of those that name something: a bill that is due must not fall silent because of that.
- **What the phone does not allow is not counted as told.** When notifications are allowed later, what was missed since then is
  told of once, on the same day if its time has passed.
- **A silenced group takes the sound from nobody.** Several reminders at once make one sound, and one that can't be heard is
  left out when the app decides which of them makes it.
- **The days are counted by the calendar of the phone.** What was missed while it was off is told once, with what holds
  now, and nothing is told twice on one day, whatever the clock or the time zone does.
- **A weekend moves no date.** The notification only says that banks may be closed. Which days are the weekend depends on
  the region of the phone.
- **The amount is only as right as what was written down**, so before the due day the notification asks whether it
  matches the bank.
- **The app asks for the permission** when the first due day was entered or the bell is tapped, once, and never at the first
  start. If it was refused, the page of the card says that reminders are only in the app.
- **The list behind the bell is worked out from the data.** Only what was seen, cleared, put off or answered is kept, as ids
  and days. So nothing in it can be out of date, and what is dealt with is gone by itself. Something that was cleared
  comes back for a new reason: the next day of the plan, or a budget that is now over its limit.
- **A low balance is told of quietly and once**, and again only after there was enough in the account. The app looks once a
  day, with the other reminders, so a balance that is low for some hours goes unmentioned.
- **Interest to enter and a debit card that expires are only in the app.** They can wait until the app is
  opened, and notifications that can wait make people silence those that can't.
- **An empty list does not say that nothing is due** when a card has no due day. It names the card.
- **Home still has one notice at a time.** The bill of a card is one from seven days before it is due.
  Interest comes after everything that is due.

## Left until pay day

- **The number** is the money in the wallets that count towards the total, without savings goals and cards, less
  everything that is planned before pay day, less what the budgets still have for the days until then.
  `domain/left` has the rule, and the page behind the card shows every line of it.
- **Money that should come in counts when it is there.** A bill is sure to come. Money may come later
  or not at all, and then too much would have been spent. The page names what is expected.
- **What is due on pay day itself** is paid from the new money. If the pay is a recurring income that
  waits for an answer, the time before it goes on until it is added. When its next date has come as
  well, nobody waits for it any more.
- **A planned payment in a category with a budget counts once**, as a payment. It is set aside in the
  budget first, also when it is due after pay day. What the budget has left after that is spread evenly
  over its days, as in the budget itself, and the days before pay day count. So do those of the periods
  that begin before pay day. An overspent budget has nothing left and gives nothing back.
- **Budgets inside each other**, a subcategory in its main category or all of them in "All spending":
  the larger one counts, the budget itself or those inside it together.
- **What is written down for a later day** is in the balance already, but has not happened yet. Here it
  counts as planned, or as expected.
- **Debts count with a due date**, and savings goals with a recurring transfer. What a goal's plan
  suggests is not a promise.
- **The amount for a day** is rounded down to something that is easy to remember. More digits would
  promise more than anyone knows.
- **Pay day is asked for, never guessed.** The day the month starts on is taken only if the user has
  chosen it. Home asks once. Whoever sends the question away finds the page in the settings.
- **There is no card** when it would only repeat the balance: nothing is planned before pay day, and
  there are no budgets.

## The next twelve months

- **It starts from the total of Home**, savings goals and credit cards included, and not from the wallets of
  "Left until pay day". So saving and paying the bill of a card change nothing, and nothing can count twice: what is
  owed on a card is a balance below zero, and instalments still to come are dates of a recurring expense.
- **Everyday spending is an average of the last three full months**, without what recurring transactions have booked.
  Those entries are not marked, so they are told by category and description, or by standing exactly on a date of the
  rule. In doubt something is left out of the average: the rule counts by itself.
- **The month somebody began in is not a full one.** Until there is one, there is no estimate, and the page says so.
- **Overdue money from others is not counted.** Overdue debts of the user are, today.
- **The lowest point is that of the ends of months.** A low between two of them is what "Left until pay day" is for.
- **It never sounds certain:** amounts are "about", the line is dashed, and there is no advice.

## Before money runs short

- **Only plans count**, never an estimate: recurring transactions, salaries and transfers included, bills of cards, debts the
  user has to pay back by a day, entries for a later day, and what other parts of the app have planned. A warning that
  turns out wrong is worse than none, because the next one is not believed. The page says that everyday spending is not in it.
- **A day is looked at when it is over.** Salary and rent on one day are no shortfall. It looks 35 days ahead, from one salary to
  the one after the next.
- **It is about falling below zero, or below what the user wants to keep in the account**, after there was enough. An account that is below zero
  already is not told of again. Below zero is worse: when both come, that is what is told.
- **What waits for an answer counts for a week**, in both directions, and of a bill only its last date. After that it was most likely paid and
  not entered, and it must not warn for ever. The same holds for the bill of a card and for a debt.
- **What others owe the user does not count.** The page names it.
- **All everyday money together is only told of when the accounts don't say it already**, on the same days and with no less.
- **Which account pays a card or a debt is not known**, so they count against all everyday money of their currency together. With a
  single account it is that one. A currency without everyday money is paid from that of the default currency, about.
- **A card without a due day does not count**, because no day could be named.
- **Cash is not looked at by itself**, unless it is all there is: it is filled up without a plan. It is part of the everyday money.
- **Nothing is said about a wallet that has never held anything**: nobody has entered what is in it.
- **Income that is not planned makes it doubtful.** When enough money that is in no plan came in at this time in both of the last two months, the
  app can't know that anything is missing. Then it is only behind the bell and on the page, which say why, and neither on Home nor in a notification.
- **Told once.** Everyday spending moves the day, so up to seven days earlier or later is the same event. It is another one when it moves further, when an account that should only
  get low falls below zero, or when it comes back after more than a week. Somebody who has cleared it in the app is not told on the phone.
- **What the app has added this morning still counts as to come**, so that the rent that empties the account is told of on that day at the latest.
- **After three months without the app nothing is said**, as nothing is booked then either.
- **Good news is only given when it is true.** The page names accounts that are below zero already, those without a balance that something planned would
  empty, alone or together, cash and savings with less in them than is planned to come out, and what is not counted: what is long overdue, a card without a due
  day, a currency without a rate. A debt without a day is not planned and is not named. After three months without the app it says that it can't tell, and
  leads to what is open. An empty list of notifications names these accounts, too.
- **Its switch begins like the one for low balances**: whoever has turned that off wants to hear of neither. So does a backup from before the warning. It is for the phone; the app shows it anyway.
- **It never says what to do.**
- **One place for all plans:** a part of the app that plans payments of its own adds a `PlannedSource`. From then on they count in
  the twelve months, in what is left until pay day and here. What a recurring transaction books must not be named there again.

## Subscriptions

- **A mark on a recurring expense, and nothing else.** Only the user sets it. The app suggests by category and by words, asks once for
  each, and remembers a no on this phone. Purchases in instalments and paying back a loan can't be one.
- **The cost is what the repetition adds up to**: 365 days, 52 or 26 weeks, 12 months. A month is a twelfth of the year. During a free trial the price
  after it counts, because that is what it will cost. Paused and ended ones cost nothing.
- **Another amount is a new price.** A bill that is no subscription costs something else every time, and its usual amount stays. The form says so
  before it is saved, and undoing takes the price back as well.
- **What the app has added by itself, and the user has corrected**, is offered as the new price. The entry does not know its rule, so this
  needs a description and only one entry that fits.
- **Only a price that was paid is noted as the old one.** Correcting a slip is no change, going back to the old price removes the note, and an
  account in another currency starts without one.
- **"Cancelled" ends the rule and keeps it**, with all that was booked. Its form takes that back at any time.
- **The end of a free trial is told of once, from three days before**, also when it was entered late. It goes with the switch for bills.
- **The Planning tab shows the line only to whoever has one** or something that looks like one. The switch is in the form of every recurring expense.

## Two exchange rates

- **The first rate is the one that updates replace, the second belongs to the user.** Everything converts with the one
  that is switched on (`Currency.rateInUse`), so there is no choice to make anywhere else but in a transfer.
- **Changing the default currency keeps what everything is worth.** When the new default uses its second rate, the other
  currencies get a second one as well, because their first ones have to stay comparable with online rates
  (`countedFrom`). Those second rates are not updated online. Going back takes them away again.
- **An online rate next to second ones says so.** When the others are counted with a second rate of the default currency,
  a currency with only its online rate makes totals wrong. Its form and the list say it, and the form offers the rate that fits,
  if all come from the internet and from one day. It is nowhere stored which of two currencies a second rate is about, so it is told by
  the numbers (`missingSecondRate`): at that rate the default currency is worth less. A rate the user has typed is taken at its word.
- **A tap on a rate in a transfer is about the rate.** When the amount changes afterwards, what arrives follows at that
  rate. What somebody has typed as arrived stays as it is.
- **Restoring a backup never changes what counts.** A second rate that is missing here is added, but not switched on.

## Home and lists

- **Home answers questions**, and a part that has nothing to say is not there. There is one notice
  at a time; one that was closed comes back only for a new reason.
- **The total** says which wallets are not in it: those the user leaves out, and those in a
  currency without an exchange rate.
- **"This month"** runs from the day the user's month starts on. It is compared with the same whole
  days of the month before, today included, on Home and in Reports alike.
- **A day's total** is what the lines with a sign in front add up to. A transfer only moves money,
  so it has no sign and is not in it, except in the list of one wallet. There is no total where it
  could be wrong: when some of the day is not loaded yet, or an amount has no exchange rate.
- **The list behind a number** in a report or a budget shows just what the number counts, without
  balance adjustments and debts. It is a screen of its own, so Back leads to the number.
- **A tap on a budget** opens what was spent from it, wherever the budget is shown. Its form is one
  tap further, or behind the pencil in the list of budgets.
- **Recently deleted** keeps transactions for 30 days, with their photos. Two kinds can't be put
  back: those whose wallet is gone, because they would count nowhere, and those of a debt with a
  person, because the debt books them itself. A transfer needs one of its two wallets, and what
  settled a debt only comes back while the debt is open.
- **Comparing with the bank** puts a mark on what was found there. A transfer has one mark for both
  of its wallets: found on one side, it has taken place. The mark goes when the amount, the wallet or
  the day is changed, because that is what was found. A difference that is left is never booked by
  itself: the user adds what is missing, or adjusts the balance.
- **A number of times** for a recurring transaction is kept as its last day. One that is skipped was
  one of them; the dates of a pause were not, and are made up for at the end. With another next date
  it goes on counting. A last day that the user has picked stays that day.
- **The balance check** runs about once a month. It never changes a balance: the user says which of
  the two numbers is right. If the data file is damaged, nothing is cleared away in it, and the
  app looks again every week.

## Tags

- **A tag exists as long as a transaction has it.** There is no list of tags next to the transactions,
  so there are none that nobody uses, and backups, undoing and deleting need nothing of their own.
- **Capitals and accents make no other tag**, as in the search. A tag is written the way it was written
  before, in the form and in an import. Data from elsewhere can hold several spellings; they count as one.
- **At most ten for a transaction, thirty characters each**, wherever they come from. A comma ends a tag, in
  the form as in a file, so no tag has one in it.
- **Renaming a tag to the name of another one joins the two.** The form says so before, and undoing parts
  them again, because it goes by the transactions and not by the name.
- **Deleting a tag never deletes a transaction**, so there is no question before it, only a way back. Deleted
  transactions change along, and are not kept any longer for it.
- **A line in a list names a tag only where there is room**: not next to a category and a wallet, or to two wallets. The details
  have all of them, each as a way to its page.
- **The page of a tag is the list of all transactions, narrowed to it**, with debts and corrections, which reports
  leave out: whoever gave them the tag wants to see them.
- **The fee of a transfer and recurring transactions have none.** A purchase in instalments is one purchase, though:
  each instalment gets the tags of the one before, so a tag adds up to the whole price in the end.

## An entry as a sentence

- **An empty field is better than a wrong amount.** The number with a currency is the amount, else the one with decimals.
  But as soon as another number could be a price too, before or behind it, none is taken: "lunch 12 coffee 3.20" and
  "coffee 3 cake 4" stay empty. A number is no price when it says how many share a much larger amount over 12 ("45 for 4"),
  when it counts something ("2 kg", "2 shirts"), and when it is a name or a time right before the price ("bus 42 3").
  That goes for small numbers in words as well: in "bread two milk three" both are prices, in "two coffees 7" one is not.
  Nothing is added up. Change, coupons, banknotes, old prices, tips, ranges and the price of one piece leave the amount
  empty, and the form asks for it. Rules for paying with a note and for old and new prices existed for a day; they made
  "gave 20 for 4" a 4.
- **The rules are the same for all languages, and the words are data** (`domain/sentence/words`), one file for
  each. A language is offered only when it reaches the goal on sentences that the author of the rules has not
  seen: at least 95 percent of the amounts right and no more than 1 percent wrong. `SentenceWords.offered` is
  that list; in any other language the button is not there.
- **Four exams have judged the rules**, each with new sentences that their author had not seen. They are tests since
  then (`SentenceExamTest`), so they only show that nothing gets worse. A later version takes new ones.
  - The first at commit 89eb9aa, 200 sentences in each of ten languages: 1,983 amounts right, 11 empty, 6 wrong. All passed.
  - The second at c34aeac, 60 in each, most of them with several numbers, because two bare numbers now leave the
    amount empty: 539 right, 50 empty, 11 wrong. Russian and Indonesian missed it with 2 wrong each.
  - The third at 46fb7d4, 60 more for these two: Indonesian passed without a wrong one, Russian missed it with 2 wrong.
  - Since then two bare numbers stay empty more often, by decision. Of the 60 amounts for each language of the second exam 51
    to 56 are right (56 to 59 before), and of the third 55 for Indonesian (56 before). None is wrong. The limits for right
    amounts in the tests went down with that, those for wrong ones and for ordinary sentences did not.
  - The fourth at 4c3897f, for Russian alone: 300 ordinary sentences and 60 with several numbers. Two authors wrote it who had seen
    neither the rules nor the practice sentences. What counts was fixed before: of the ordinary ones at least 95 percent right
    and at most 1 percent wrong, of the others at most 2 wrong. An amount in a currency the user has no wallet for may be read or
    left empty. Result: 292 right, 8 empty, none wrong; without those 23 in another currency 269 of 277, 97 percent. Of the 60
    with several numbers 27 right, 32 empty, 1 wrong. Four of the ordinary ones happen to be practice sentences as well.
  - About 40 fresh sentences in each of five languages came from a review of commit 19edb9d. They are in the tests too.
- **Russian took four exams, and is offered since the last one.** What is special about it:
  - The form of a Russian word says how many there are. "Свечи" goes with 2, 3 and 4, so in "цветы 500 свечи 200" the 500
    counts nothing and there are two prices, while "пирожков" can only be counted. Words that merely end like that are listed.
  - "Вт" is a watt behind something electrical, right behind the digits, or with another number behind it. Else it is a Tuesday.
  - A space separates thousands wherever a Russian speaker lives. "Каждый" in front of a number makes it the price of one.
  - Nothing costs up to 4 roubles, so beside a price fifty times as large such a number is how many (`withoutSmallPrices`).
  - Left empty on purpose: "полторы" and "две с половиной" without "тысячи", "пару тысяч", "больше 500", old and new prices,
    and what was handed over. In the fourth exam that and "на руки 78 300", "с меня 1200" or a first instalment were most of the
    empty ones. Of the ordinary ones it was a number that is a name: "автобус 77, проезд 45", "чехол на айфон 15" behind the price.
  - Known to be wrong: "обои 6 рулонов по 1390 плюс клей 450 всего на кассе 8790" gives 450, because words stand between the total
    and its amount. The rules for amounts stay as they were judged; whoever changes them needs a new exam.
  - `sentences/practice/ru.txt` is practice by the author of the rules (`RussianPracticeTest`). It is no exam.
- **The sentence fills in the form and saves nothing.** The app says what it has understood, and one tap brings
  back the form and the sentence, until something else is changed.
- **A transfer or a debt is named, not guessed.** Both need two sides, and a form of their own asks for them.
  Because the app can be wrong about that, a second tap fills in the form all the same.
- **A currency that is not in the app is recognised too**, by its code or its sign. Its number must not pass for
  one in another currency. Codes that are words as well, such as TRY and ALL, count only in capitals.
- **Pay is income only when the sentence is about nothing else** but usual words such as "monthly" or "Christmas".
  "Maid salary 200" stays an expense, and the form asks for a look at the type.
- **A day to come is named, not taken.** What was paid was paid already, so the form says that the date needs a look.
- **A name that several currencies share names none of them by itself**: dinars, dollars, pounds, pesos, "$". It is the currency of
  the wallet that was named or is on the form, else the only one of them that the user has, else what a word such as "Kuwaiti"
  says. Otherwise the amount stays empty, and the app says that the currency is not clear. This is the same for all languages.
- **"5 euros" chooses a wallet in euros** when the sentence names none. Without one the amount stays empty: the
  same number in another currency is another amount.
- **The app does not listen.** The speech key of the keyboard types into the field like any other. A recogniser
  of our own would need the microphone, and on many phones it would send the voice away.
- **A general word for a card is not one of the user's cards.** "Card" chooses the wallet called "Card", but not
  "Visa Gold", because the next purchase may be with another one.
- **A weekday is the last one before today**, and a date without a year is the last time it came round.
- **The category** comes from the names of the categories first, then from earlier entries with the same or a
  similar description, if these agree.

## Asking a question

- **Never the answer to another question.** A question becomes a small, fixed form: what is asked for (in all, how many, on
  average, the largest, a balance, what is left of a budget, two periods compared), about what (a category, a wallet or card, a
  tag, a person, words in the description) and when. The user sees it in their language and can change every part. Every word of
  the question has to have a meaning. As soon as one is left over, or two things don't fit together, the app says that it has
  not understood, and offers examples.
- **The rules are the same for all languages, and the words are data** (`domain/question/words`), as for sentences. Days, months,
  numbers and currencies come from the reader of sentences. Its rules for amounts are not touched.
- **An exam decides about each language**: at least 90 percent right, at most 2 percent wrong, the rest not understood. The
  questions are written by others who have not seen the rules. `QuestionWords.offered` is the list:
  in any other language there is no way to the page. `resources/questions/FORM.txt` says how an exam is written. What lies in
  `resources/questions/practice` was written by the author of the rules and is no exam.
- **No language passed the first exam.** Between 62 and 87 of 100 questions were read rightly, and up to 20 wrongly. The worst were words
  that nobody had listed ("um", "finally"): the app looked for them in the descriptions and answered 0. The questions are practice
  now (`resources/questions/first`).
- **Six languages passed the second exam** (`resources/questions/second`) and offer the page in 0.8.0. Of 100 questions, right / not
  understood / wrong: English 90/9/1, Portuguese 96/3/1, Indonesian 92/6/2, Bengali 93/6/1, Chinese 91/8/1, Russian 92/8/0. Not yet:
  Spanish 89/10/1, French 88/9/3, Arabic 87/10/3, Hindi 86/9/5. The mark was set before, so 89 is not enough either. There the page
  has no way in, and neither What's new nor the manual nor the privacy page speaks of it. A language needs a new exam, with new
  questions by others, before it is offered.
- **What these four lack**, as the second exam shows. *Spanish*: words of Argentina and Uruguay ("nafta", "guita", "decime", "sale" for costs),
  "de los chicos" behind a category, "how many dollars do I have". *French*: "j'avais" (it must not become a word to look for), "touché
  combien de salaire", the largest sum received, "depuis que". *Arabic*: the Gulf's "شريته" and "ورني" as verbs, the weekend, "كم باقي
  علي", feminine and possessive forms beside a category. *Hindi*: English words ("total", "Paytm" in Hindi letters), "कैसा रहा",
  "entries" as एंट्री, "का कितना उधार", "सब्जी कितने की आई".
- **A word that is no name is looked for in the descriptions only where a thing can stand**: behind "on", "for" or "at", beside
  "expenses", as the object of "bought" or "paid", or when a description has it. Anywhere else the question is not understood. The
  names of categories are not searched for such a word: "car" would find "Personal care". Next to the name of a category it leaves the
  question unanswered, unless the user has written both like that ("dog food"). A word that is only a part of a tag or of a
  category is not looked for either, because the answer would be too small.
- **An ending makes no difference**, neither for names nor for what is looked for: a word is searched for without the endings of its
  language when no description has it as it was written.
- **One typing error is corrected** when only one known word is that close. Behind "on" only names are, because anything can stand there.
- **"Show me my expenses" is no question about a sum.** The list with its filters is there for that.
- **The numbers are those of the reports and lists.** Spending and income leave out what reports leave out: debts, corrections,
  circles, loans paid back. Of a shared bill the user's own part counts. "Transactions" means every entry, transfers as well.
  The way behind an answer leads to a list that is narrowed to just what was counted.
- **"March" is the month of the calendar, "this month" the user's**, which can begin on another day. The answer shows the days.
- **"The last 3 months" end today**, and "last month" is the month before this one. Without a period all time is meant.
- **An average divides by the days until today**, and not by days before the first entry in the app. Half a month is half a month.
  The app says "about".
- **A month that goes on is compared in the same days** of both, as in the reports. The whole sums stand below.
- **A balance is that of now.** The app does not say what it was, or what will be spent.
- **Names of people count only for what is open with them.** For spending a name is a word in the description.

## Year in review

- **The numbers are those of the report of the year**, a year of the calendar. It can be opened in Reports for every year that is
  over, and from December on for the one that ends, in January also from the month.
- **It says nothing where it knows little.** The month with the most spending needs a second month with spending. Days without
  spending count from the first entry in the app, and only when there are 31 days or more. Categories are compared only with a
  year that was noted from its first month, and in December with the same days of it.
- **No judging.** More and less are said in percent, without colours, and nobody is compared with others.
- **Savings are what went into savings goals**, less what was taken out. Money that is left over at the end is a line of its own.
- **Subscriptions are "about"**: an entry does not say which rule it came from, so they are found by what both share. Only rules
  the user has marked as a subscription count.
- **The picture shows what the page shows.** One switch takes the amounts out of both. While amounts are hidden in the app, none
  are in the picture.

## The guide

- **The tour runs on the real pages.** It darkens everything but the button it speaks of, and that button
  is the real one: what the user enters on the way is their own data. The tour never saves, changes or
  deletes anything, and it goes on when the user has done what it asked for.
- **The first tour leads to something true about one's own money**, not past the features. A new app has
  one wallet with nothing in it, so the first question is how much cash there is. An expense before that
  would take it below zero. Reports, planning and backups have a short tip on their own page instead, once.
- **"Not now" goes on to the next step**, so that someone without an expense today sees the rest. The cross
  and Back end the tour. A form with something in it asks before it is closed, as it always does.
- **It is offered once**, after the first start or after a backup was restored into a new app. Whoever
  updates knows the app already and finds the tours in the manual. "Delete all my data" makes the app new
  again, and that includes the offer.
- **What is not there is scrolled to or left out.** A step without a way in is not counted, so nobody
  wonders where it has gone.
- **A field goes on when it is left, or with "Next"**, never after some time. Somebody may still be thinking.
- **When there is no room for the words and the button**, with large text or a keyboard on a phone held
  sideways, the words come first and the button after them. The words never lie on the button.
- **While the tour asks for one thing, nothing else can be reached**, neither by touch nor by a screen reader.
- **The question about reminders** is only asked of someone who has a card or a bill, and only opens the
  page. Android's question for the permission, which comes with the first due day, waits until the tour is over,
  also when the app was closed meanwhile, and does not come at all for whoever has just said no. It counts as asked
  only when Android was really asked or the user has said no.
- **What the tour only explains does not ask for a tap**, because nothing but the button of the step reacts. Where the words
  say that something can be changed, it can be.
- **A step is left out only when its page has its data** and still does not have what the step speaks of. A slow phone
  loses no step, and while it loads nothing dark lies over the page.
- **"Next" is there only when the form could be saved without more.** If it can't be saved all the same, the tour
  steps aside, so that every field can be reached, and goes on when the form is closed.
- **The manual** has the questions that were on the help page, each in one chapter. Its texts take the names
  of buttons and pages from the app, so they can't differ. The small drawings are made of the app's own
  parts and have no words, so they need no translation.

## Icons and colors

- **Icons are Google's Material Symbols**, rounded, in one weight and one size, as drawable resources.
  `scripts/import_symbols.py` fetches them. A filled one stands only for what is chosen, such as the tab that is open.
- **Categories and goals have drawn icons**, because emoji look different on every phone and next to each other
  like a rainbow. Every icon stands in the same shape, on a quiet ground.
- **What is saved is still an emoji.** `CategoryIcon` says which icon is drawn for it. So old backups, exported
  tables and older versions of the app work as before, and nobody loses anything by going back to emoji.
- **An emoji without a drawn icon stays an emoji.** It was chosen for what it shows, and the nearest icon would
  be a guess.
- **Nine tones instead of any color.** A category keeps the color it is saved with and is shown in the nearest
  tone. All tones are equally strong, and an icon has a contrast of at least 4.5 to its ground in both themes.
  They don't follow the wallpaper, so a category always looks the same. Goals have no color and do follow it.
- **The name of a goal's wallet is stored with its emoji**, "🏖️ Holiday". Where icons are drawn no text shows it, neither on
  a screen nor in a notification (`Wallet.displayName`): the drawn icon stands where a goal has a picture. Where icons are
  emoji, the name begins with it.
- **Exported tables and PDF reports keep the name as it is stored.** They are for other programs and other people, and two
  files must not differ because of a setting for the look.

## Forms and deleting

- **There is one form for income, expenses and transfers**, wherever it is opened from, so that
  nothing can be entered in one place and not be put right in another. Only putting money into a
  savings goal and taking it out has a form of its own, because the goal says how much.
- **A form asks before it is closed** only when something the user has entered would be lost. What
  the app has filled in is no change, and neither is something that is as it was again. A dialog
  with something typed in it asks the same after Back, and a tap beside it does nothing; its button
  "Cancel" is an answer already.
- **While a form is being saved** Back waits, because the form closes by itself in a moment. A
  setting is stored even if its page closes right after the tap.
- **After a break** in which Android closed the app, a form puts back only what the user had
  changed. For everything else it shows what holds now.
- **What a notification opens** comes on top of an open form, which is there again after Back.
- **Where deleting can be undone, nobody is asked first**: transactions, photos, categories,
  currencies, budgets, recurring transactions and the payments of a debt. The message with "Undo"
  stays for ten seconds, on whatever screen the user goes to, and for two minutes while a screen
  reader is on. There is a question before anything that can't be brought back or that takes other
  things along: wallets, savings goals, debts, backups and all data.
- **Undo gives way** to what was done since: a budget does not come back when its category has got
  another one, nor a currency when there is another default currency, because its rate would be wrong.
- **The button that saves** stands below the last field. Where less than 480 dp of height are there,
  it is in the top bar, because the keyboard leaves room for one field.
- **Wide windows**: fields are at most 560 dp wide, lists, cards and texts 640 dp, in the middle.
  Reports and Planning have two columns from 840 dp on. There is no list with its details beside it:
  the details of a transaction are a sheet that covers little of a wide window anyway.
- **Saving and deleting can be felt**, through Android's own feedback, so whoever has switched that
  off feels nothing.
- **With a keyboard** Enter goes to the next field and saves in the last one, and Esc goes back. On
  Home it does nothing: no key press closes the app.

## Data and copies

- **The database is encrypted**, with a random key that Android's key store protects. Android's
  own backup is switched off, because the key can't leave the phone. That is why the app has
  copies of its own.
- **If the key can't be read or doesn't fit, the app changes nothing and asks.** Only the user
  can start with an empty app. The old data is kept, and it comes back if it can be opened while
  the app is still empty.
- **Backup files can be read by anyone who has them, unless the user sets a password.** The app
  says so where they are made.
- **A restore replaces everything, or nothing.** What it replaced is kept for seven days, so
  that it can be undone. Several restores are undone one after the other, the last one first, so
  the way back to one's own data stays open after trying two wrong backups.
- **Google Drive is only a place for copies.** The app asks for permission when "Connect Google
  Drive" is tapped and never before, for its own hidden folder and nothing else, and remembers
  only the address of the account. Its requests are its own (`DriveClient`), without Google's
  client libraries.
- **Disconnecting Google Drive leaves the permission**, because Google may delete the copies of an
  app that has none. Only "Delete all my data" gives it back, and only after deleting the copies.
- **"Delete all my data"** keeps the look of the app, its language and the app lock, and ends on the
  first screen, as if the app had just been installed. Backups in a folder stay, and the question before
  it says so. Each step is done on its own: what can't be deleted keeps nothing else from going, and the first
  failure is told at the end. If the records themselves are what is left, the app goes on showing them.
- **A deletion that the app was closed in** is finished at the next start. If that fails too, the app says so and
  asks to do it again. It doesn't try by itself a third time, because there may be new entries by then.
- **An upload goes only to Google**: the address that Drive names for the content has to be one of
  `googleapis.com`, over https.

## Backups

- **The app says whether the data is safe**, before anything else on the backup screen. Home speaks of
  it when there is no backup after ten entries or a week, when the newest is older than 30 days and
  something has changed since, and when automatic ones have been missing for two of their periods. The
  clock decides, and not whether something has failed: a phone that never lets the app work in the
  background reports nothing. A notice that was closed comes back after a week, a different one at once.
- **A backup on the phone itself is not called safe.** Such a folder is allowed, and the app says at the
  top that the backups would be lost with the phone, unless another app copies them or there are others.
- **A folder and Google Drive follow the same rules** (`BackupKeeper`), and both can be on. The newest
  five of each phone stay, and each phone clears away only its own. Automatic backups never run for an
  empty app, and wait after data was lost, so that they can't push out the good ones.
- **A backup is only made when something has changed**, also by hand. Rates from the internet don't
  count, or there would be a new one every day and five days of history.
- **A folder needs no account and no permission for the storage.** The user picks it, and the app gets
  that one and nothing else. Choosing it turns on a daily backup and makes the first one at once, so
  that everybody sees that it works.
- **A backup in a folder counts when it was read back.** On the phone and on a memory card it is written
  under another name, and gets its own when it is known to be right. The app of a cloud service may send
  a file on before that, so there it has its name from the beginning. The length is in the name: a file
  that is shorter is no backup. If the last one has not arrived as a whole after half a day, the next one
  doesn't count before it was seen there, and the user hears of it.
- **The app deletes only what it has named itself** on this phone. The times in the names are UTC, so
  that they stay in order on a journey.
- **It looks every day whether a backup is due**, for weekly and monthly ones too. One that did not work,
  because the memory card was out, is made up for on the next day, and one that the phone did not let run
  when the app is opened. A month has 28 days here, so that the reminder after 30 days is never a false
  alarm.
- **Records come first, their photos after them**, one by one and in the background: there can be hundreds.
  A photo goes when no backup needs it any more. While another phone has backups in the same place, all
  photos stay, because only that phone knows what its backups need.
- **A backup without its photos holds at most 30 MB**, which is a little over 60,000 transactions: 20,000 of
  them came to 9.7 MB. A phone has to have it in its memory as a whole. Beyond that the app says that the
  backup is too large.
- **When the data file is damaged, backups go on**, but they are kept besides the five good ones and never
  push one out.
- **"Delete all my data" waits for a backup that is on its way**, and none begins before it is done
  (`BackupTraffic`). It doesn't break one off, because nobody can say whether a file still arrives that was
  sent already. Backups in a folder stay, because only the user can see everything in it, and the app says
  so before.
- **A restore asks only where there is something to lose**, and after it has read the backup, so that it
  can say what is in it. The data is back at once, and the photos follow. On a new phone the app asks
  whether it should go on in the place that the backup came from.
- **The settings of the reminders come with the data**: which kinds, the plan for all cards, the times and the low balance.
  They are about what is due, and on a new phone nobody would notice that a reminder is missing. A restore takes the
  place of what is set here, as with the data. The question before it says so, and afterwards the app names which reminders
  are off since then, on a new phone too, and where data was replaced also what else is set differently. The plan for all
  cards is left out when each card has its own. Undoing it brings the earlier ones back. All other settings belong to the phone.
- **One setting of the reminders that can't be read is left out**, not the whole backup.
- **After a restore the app asks for notifications** when a reminder is on and the phone lets none through. That is with a
  button in its last message, because on a new phone nothing else would ever ask.
- **After a restore or its undo the reminders of the day start over**, because what is due today in the other data was not
  told of. What had made its sound that day is shown again without one. It is known by a checksum, because a restore gives
  everything other ids. The checksums are encrypted with a key in the Keystore and go when the day is over.

## The password for backups

- **Nobody can reset it**, not even the maker of the app. The app says so in one sentence where the
  password is set. After 60 days, and then every half year, Home asks whether the user still knows
  it, and there is a field to try it. So people notice while they can still choose another.
- **What is refused** is what anyone would try first: fewer than eight characters, rows and
  repetitions, and a short list of common passwords. There are no rules about capitals or digits. A
  number alone needs twelve digits, because eight are found within hours, and the app says that words
  are safer.
- **Letters count as the user sees them.** The same letters, composed in another way by another
  keyboard, are the same password (Unicode NFKC). Spaces at both ends don't count.
- **A backup without a lock is not restored without a question** when this phone has a password, or when other backups in
  the same place are locked. It can be from before the password, so the user decides. In Google Drive the names don't tell,
  so the app reads the first few bytes of the three backups that are nearest in time. One that can't be looked at
  doesn't count as locked, because a restore must not depend on it.
- **Automatic backups don't ask for it.** The app keeps a random key, protected by Android's key
  store, and puts it into each backup, locked with the password. When the key store loses it, the
  app makes no backup at all rather than a readable one. It says so on Home and asks for the password.
- **The phone is tried first.** Its encryption comes from its maker, and a mistake in it would only
  show when a backup is needed on another phone. So before a password is accepted, the app opens a
  small backup that was locked elsewhere, and locks and opens one of its own.
- **A new password comes with a new key**, so whoever knows the old one can't open what is made
  later. Older backups keep theirs. The old password is not needed to change it or to turn the lock
  off: who holds the unlocked app sees everything anyway, and who has forgotten the password needs
  this way out.
- **After a change there is a new backup by the next day**, also when backups are weekly or monthly and
  nothing else has changed: whoever has forgotten the old password has no other that opens.
- **Restoring a locked backup on another phone** offers to lock new backups there with the same
  password. Otherwise they would be readable, and nobody would notice.
- **A wrong password and a damaged beginning of the file look the same**, so the app says both.
  Damage further on is told apart.
- **The phone's password manager** may offer to save the password. The app says no more about it
  than that this is possible. What was only typed or tried is not offered to it.
- **Files are kept for years.** [BACKUP_FORMAT.md](BACKUP_FORMAT.md) describes them byte by byte, and
  [a script](../scripts/open_backup.py) opens them without the app. The app goes on reading every
  version there was. It uses Tink and what comes with Android, and no encryption of its own.

## Exports

- **Tables are for people and their spreadsheets**, backups are for the app. So tables have names
  instead of ids, words in the user's language and no password. The app says so before it makes them.
- **One row for each transaction**, also for a transfer, so that nothing is counted twice. It is seen
  from the wallet the money left, and has the other wallet and what arrived there next to it.
- **The tables add up.** What a wallet started with, plus its amounts in both columns, is its balance.
  Corrected balances and money lent to people are kinds of their own, so that a sum over "Expense"
  is the number the reports have.
- **The signs in the file follow the region of the phone**: a comma between the columns and a point
  before the decimals, or a semicolon and a comma. With the wrong ones a spreadsheet puts the whole
  table into one column, or takes 1.50 for a date. Digits are Western and dates look like 2026-12-24
  in every language.
- **A split transaction has a row for each part**, so that sums by category are right in a spreadsheet.
  The rows have the same code and stand together; the import joins those that still do. The short table
  of a wallet has no code, so there each part comes back as a transaction, and is known when the app
  has it already.
- **An expense without a wallet in the app's own table was paid by somebody else**, and comes back without one. What the user has paid for friends
  comes back as the own part and corrections of the balance, so every wallet has the balance it had. The debts are not in that table,
  and the app says so after the import.
- **The import knows the names of the columns in all ten languages** and reads the transactions back
  as they were. A new name goes into `OwnTables.kt` next to the old one: there are files with that.
- **What was deleted is not in the file.** Only the names of deleted wallets and categories are, where
  the history has them. The app forgets the name of a wallet 30 days after it was deleted, and all else but its currency, which a
  transfer to it needs here, and its dates, which tell since when the app is used and what changed last. Then
  "Deleted wallet" stands there.
- **Two wallets with the same name** are told apart by their currency or a number, "Cash (EUR)".
- **A choice of wallets makes a file about them and nothing else**: their transactions and recurring
  entries, the debts whose money went through them, and the categories and currencies used there.
  Budgets count for all wallets together and stay out.
- **A choice of time is only about the transactions.** Everything else goes into the file as it is
  now, and the wallets have their balance before and after that time.

## Reports as PDF

- **Made with Android's own `PdfDocument`**, without a library. It writes text as text, in every script
  the phone has letters for. How well another app finds Arabic, Hindi or Bengali words in it depends on
  that app: the file knows the shapes of the letters, and joined ones have no letter of their own.
- **One piece of code draws the pages** (`ReportPainter`, `Sheet`), into the file and into the pictures of
  the tests, because the tests on a computer can't write a PDF.
- **The numbers are those of the reports page**, from `GetReportUseCase`. The balances are counted back
  from today's, as in the tables of the export. So opening, money in, money out and closing always add up.
- **Transfers are part of money in and money out** of a wallet, and never of income and expenses. The page says so.
- **Credit cards have a table of their own**, with what is owed as a number above zero. Paying one is a transfer.
- **A report about some wallets names no others**, not even as the other side of a transfer.
- **Amounts are there also while they are hidden in the app**, because somebody else has to read them.
- **It says what it is**: made from what the user has noted, and not by a bank. It has no name in it that
  the user has not written.
- **A page is kept as what is drawn on it**, not as a picture, until all are there. Only then each one can say
  how many there are, so whoever gets a print sees whether a page is missing.
- **A4, or Letter in the countries that print on it.** Names wrap and are cut after some lines. Amounts are
  never cut or broken: they get smaller.
- **What an amount was worth in the default currency** is what was recorded on its day. Without a rate
  on that day the cell is empty; today's rate would only pretend to know.
- **The app keeps no copy.** The file waits in its private folder until the page is closed, or for a day
  if it was sent to another app.

## Imports

- **Nothing is added before the user has seen it**: how many transactions, which wallets and
  categories are new, and every balance afterwards. Then all of it is added, or nothing.
- **A wallet the user has keeps its balance.** It is taken to be right, so the wallet must have
  started with another one. The user can say that the transactions are missing in it. When the
  file has the bank's balance and the transactions lead there, the app suggests that by itself.
- **What the app seems to have already is left out**, and so is what is dated after today. A
  switch adds it anyway.
- **What the app can't be sure of, it asks**: which wallet a nameless file is about, whether
  03/04 is in March or in April, whether 1,500 is a lot or a little.
- **Where nothing in a file says which way the money went, the app asks.** "Cr" and "Dr" next to an amount count more than its sign. Then come a word for
  the type, a minus or a plus, and the balance from line to line. If there is none of these, it asks once what amounts without
  a minus are, and the statements of that wallet remember the answer. "Transfer" says nothing about the direction.
- **What the bank has declined is not added**, and is named among the lines that were left out.
- **A fee in a column of its own is part of what left the wallet**, unless the balances show that the amount has it already. The
  description names it. Next to a transfer it is an expense of its own.
- **A category of another app becomes a built-in one only if it means the same thing.** A
  narrower one, "Taxi" for example, stays a category of its own.
- **Half a transfer changes the balance** and is neither income nor spending, when the other
  half is not in the file.
- **Labels and events of other apps become tags.** An event in Money Lover is what a tag is here.
- **Undoing an import removes its transactions for good**, those the user has changed as well.
  What came with them goes too, unless something else uses it by now. A wallet the user had before
  gets its start back exactly, whatever has become of the transactions in the meantime. For that
  the app notes how much the import has changed it, encrypted.

## Matching with a file from the bank

- **Strict in the amount, tolerant in the date.** To the cent, and from two days before to five days after: banks book later, and
  people write things down later. Less than a week, so that what is paid every week stays apart. Between five days before and ten
  after it is a question.
- **"Found" holds in every way the two can be put together.** If there are three coffees at the bank and two here, nobody
  can say which is missing, so the app asks. A name that only one line and one transaction share decides it; words
  that many lines have decide nothing. Different words prove nothing, because people don't write what their bank writes.
- **A few that only come out even with a long wait are a question too.** More than four of the same price are taken for a habit.
- **Nothing is added up by guessing.** Which transactions are one line at the bank is known from the data: a bill shared with
  friends, a loan payment with its interest, a transfer with its fee. The fee can also have a line of its own.
- **Another exchange rate is always asked about**, never assumed, and only where another currency is involved and the amounts are
  within five percent. "The same" takes over the amount of the bank.
- **What is planned is answered where it is planned.** A line with the amount of an open date of a recurring transaction, a bill, a loan or a savings
  group, up to five days before that date or ten after it, is offered as that payment. Saying yes, or only marking the line, answers the
  date as the app does elsewhere, so nothing is booked again on its day. An unanswered date before it is answered first,
  because a bill only knows how many were paid. "Undo" opens the dates again.
- **A bill may cost something else than planned.** Then the text has to agree: the name of the payment, its category, or the line of the month before in the
  same file. The date is answered with the amount of the bank. By the amount or the date alone nothing is suggested. With more than
  twice or less than half of the amount, or when two fit, the app asks and marking the line means nothing by itself. If the app had booked the
  payment on its day already, it asks whether it is the same, and "The same" takes over the amount.
- **The bill of a credit card is a transfer to the card.** A line is offered as that when it is what is due, or the only one around that
  time with the name of the card.
- **What was found on an earlier statement is no later line.** That goes for what is dated up to the day until which the wallet was checked, and
  not for transfers, whose mark may come from the other wallet. If the wallet was never called checked, the app asks.
- **What another wallet has in the other direction becomes one transfer**, if the user says so. The entry there is changed
  and no second one added, so the other wallet keeps its balance and nothing counts as income or spending.
- **What is missing is marked to be added, unless there is a doubt**: it is planned, another wallet has the amount around that day, it is here in the
  other direction, it is still pending, it names another wallet of the user, or it is from the day the wallet began. Then the user
  marks it.
- **Lines from before the wallet began are not offered.** They are in the balance it began with, and would count twice. No answer
  to a question changes that.
- **What only the app has is shown and never touched.** Only what lies within the days of the file is listed, and close to
  its first and last day the app says that it may be on another statement.
- **The file is not kept**, and neither are its lines. How the columns are to be read is remembered for each wallet, encrypted like the
  note about the last import, because the words that the user has explained and a checksum of the account belong to it.
- **"Checked up to" only moves forward**, and only with every question answered. The app suggests it when the
  balances agree, or differ by just what the bank doesn't have. Otherwise the user can still say so.
- **What the bank has before the last checked day is not added again by itself.** A file that reaches back shows such lines unmarked. A
  transaction that is ticked and dated right after that day is taken for one of those lines, and a later line has to ask for it.
- **The day until which a wallet is checked is never in the future**, and it is not suggested while lines in another currency were left out.
- **A file of another account than last time is asked about**, and so is a file in which most amounts have no minus as long as fewer than three
  transactions were found: a card can have its purchases without a sign.
- **A category is never added by a statement.** It is the one of the file if the app has it, else the one that was used for
  that name before.
- **One "Undo" takes back all of it**: what was added, the marks, the amounts and the day. It is not among the imports, so the last
  import can still be undone.
- **In OFX and QIF a minus is money that went out**, always. A file with nothing but deposits is one of income.
- **OFX and QIF are read as tables.** The app looks for the marks it knows, one after the other, without a reader for XML. A file with
  definitions of its own is refused. Of the number of an account only the last four characters are read, to tell two apart.

## Photos

- **A photo is made for reading a receipt**: 3000 by 2250 pixels at JPEG quality 70, about half a
  megabyte. With less, prices on long receipts could no longer be read in our test. The picture is
  drawn anew, so nothing that a camera hides in the file comes along.
- **Each photo has a key of its own** in the encrypted database, and its file is never changed. So
  the files can be copied as they are, each one only once.
- **Adding and deleting take effect at once**, not when the form is saved. Photos of an entry that
  is not saved are deleted with the form. If Android closed the app meanwhile, they wait a week.
- **Photos are part of every backup**: inside a file that was saved by hand, next to the records in a
  folder and in Google Drive. A photo that is missing after a restore keeps its place and is shown as
  missing.
- **Up to five** for each entry or debt, so that all of them fit next to each other.

## App

- **The first screen** asks one thing, the currency, and suggests that of the country the SIM card
  or the phone's language is from. "Start" also creates a wallet called "Cash". A new database has
  no currency, and that is how the app knows that it was not set up yet; a restored backup brings
  its own. As long as nothing was entered, the first wallet does not count as data.
- **App lock is a curtain, not a safe.** It uses the phone's own lock, is off until switched on,
  and closes as soon as the app is left. It does not protect against someone who knows the
  phone's PIN.
- **Taps count only where nothing of another app lies over the place.** Android looks at each window separately, so
  the screens, the dialogs, the sheets and the menus all ask for it (`presentation/ui/window`), and `WindowsTest`
  fails for a window from anywhere else. Menus are part of it because they hold "Delete". The screens say why a tap did not
  count. Something that lies only next to the finger does not matter: bubbles and small videos do so all the time,
  and what is tapped can be seen.
- **Hidden amounts** read "•••", also in the widget and in notifications, and without a sign: a
  minus would tell of a debt. Percentages, bars and exchange rates stay, because they don't say how
  much there is, and so does what is being typed. It is meant against looks from the side, not as a
  lock: one tap on the eye shows everything again. Where the user has to compare two amounts, the
  eye is on that page as well.
- **The widget** shows no amount while app lock is on. Its "+" opens the form for an expense, after
  unlocking. A very narrow widget has no "+".
- **The widgets for pay day and budgets** read nothing at all while app lock is on or amounts are
  hidden, not even the names of budgets. The one with budgets shows those that are used up most, so
  whatever is close to its limit comes first; how many fit depends on its height. Both change at
  midnight, because their numbers depend on the day. The phone is not woken for it: the change waits
  until somebody wakes it, and no permission for exact alarms is needed.
- **Two panes** begin at a width of 840 dp, where both have about as much room as on a phone. The list
  stands at the side where reading begins. There is still one back stack: the pages above the list are drawn
  beside it instead of over it. So nothing has to be moved when the window becomes narrower or wider, and
  Back closes the pages beside the list first and then the list. A form with something in it is asked before
  another line of the list takes its place. The debts have the window for themselves, also when they were
  opened from Planning. Home and Reports have no list, so they stay as they are.
- **No crash-reporting, analytics or advertising library.**
- **A deleted category** keeps its name in the history. A category's type is fixed.
- **Subcategories** go one level deep. A category that has some can't belong to another one.
  Deleting a main category makes its subcategories main ones.
- **Without a category** a transaction goes under "Other", and so does a recurring one or a bill.
  Writing it down matters more.
- **Suggestions** come from what was written down before, and are worked out on the phone. What a
  recurring transaction books is left out. It is told by its type, category and description,
  because it is not marked.
- **Undo** after saving puts back exactly what was stored before, rather than changing it again.
  Once the wallet was deleted, or has another currency, it is too late, and the app says so.
- **Charts** use ranked bars and not a pie: thirty categories can't be told apart by colour.
- **Reports** compare a period that is still running with the same part of the one before.
- **Languages** were translated by machine. Each one needs a native reader before it is offered
  in the store. Portuguese is Brazilian, Chinese is simplified.

## Name and application id

- **One command changes the name**, `scripts/rename_app.py`. The name stands in `app_name`, in
  `gradle.properties`, in `website/site.json` and as the heading of the README, and nowhere else. CI gives a
  copy another name each time and fails where the old one is still written out.
- **Sentences take the name from `app_name`**, and speak of "the app" with it where a language would have to
  bend the name or give it a gender. A sentence that does without the name is better still.
- **The name is the same in every language** once it is chosen, so people find in the store what a friend has
  told them. Until then each language has its own.
- **Exported files begin with the name** in small letters (`app.plainName`). Nothing in the app reads these
  names: a backup is known by what is in it, so files from before a new name open as ever.
- **Backups in a folder and in Google Drive are called `wallet-backup` and `wallet_backup`** and never change.
  The app looks for its backups by these names, and clears away nothing that is called otherwise.
- **The application id is not the package of the code.** Android and Google Play know the app by the first, and
  only `app.applicationId` changes. The namespace stays `com.youssefsolh.personalwallet`: nobody sees it, and it is
  in the names of the classes that WorkManager, the widgets on people's home screens, the folder of the database
  schemas and the baseline profile remember. For the same reason the names of themes and of the Gradle project stay.
- **What the app has stored keeps its name**: the database, the preference files and their keys, the keys in the
  Android Keystore, the action for a new day and the marks inside backups. They are private to the app or part of
  its files. With another name, an update would find nothing any more.
- **The addresses of the content providers follow the application id** by themselves. Two apps on one phone can't
  have the same.
- **With another id it is another app.** Android installs it beside the old one, empty, and lets neither see
  the data of the other. The way over is a backup, as a file or in a folder; `BackupOfAnotherAppIdTest` restores one
  that version 0.4.0 has written. Settings are not part of it, except for the reminders. Both apps can keep backups in the same folder, because
  each clears away only its own. In Google Drive the hidden folder belongs to the project in Google Cloud and not to
  the id, so the new app sees the old backups only if it belongs to the same project.
- **The update from the first version is still tested under the first id**, because Android only installs an
  update over an app with the same one.

## Speed

- **The measure is ten years of use**: 20,000 transactions in 8 wallets, 60 categories, budgets, debts
  and photos (`TenYears`), always the same. Tests fill the app with it and look at how SQLite goes
  about every query, at how many questions a screen asks the database, and at files that are read on
  the main thread. None of them uses a stopwatch, because such a test fails at random. The stopwatch
  is `scripts/measure.py`, for comparing two builds on the same phone.
- **Queries name the index they need.** All transactions have one owner, but SQLite believes that a
  condition on the owner leaves only a few. What it learns about the data makes this worse for
  columns that are mostly empty. `QueryPlansTest` fails for a query that goes through everything
  without a reason.
- **What nobody waits for comes after the first screen** (`FirstContent`): clearing away, planning
  backups and reminders, checking the data. Only what is due is added before, because Home shows it.
- **The password of an old database is used once.** The first versions encrypted the database with a
  password, and SQLCipher takes a good part of a second to make the key of it at every start. The
  app keeps that key after the first one. The password stays in its old file as the second copy, and
  only as long as it can be read there does the key take its place in the other.
- **The baseline profile is made by hand** before a release and is part of the source, so that
  ordinary builds need no emulator. [RELEASING.md](RELEASING.md) says how.
- **The size of the app has a limit** in the workflow. Whoever has a good reason raises it there.

## Project

- **Licence:** GPL-3.0 since 24 December 2026; versions before that were published under MIT.
- **No accounts** (decided 24 December 2026, from version 0.2): there is no server, so the data
  belongs to the phone and has one owner (`DataOwner`). An update goes on with the data that was
  shown before. Data of another account that was used on the phone is not mixed with it; it can be
  saved to a file or deleted on the backup screen.
- **One module for the app.** It stays that way until build time or a second developer asks for more.
  `baselineprofile` is not part of the app: it uses the app from outside, to measure it and to make
  its baseline profile.
