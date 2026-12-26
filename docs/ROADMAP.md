# Roadmap

Where the app is going, and what has to be true before each step. The order is fixed, dates
are not. What has already happened is in [CHANGELOG.md](../CHANGELOG.md), and why things are
the way they are in [DECISIONS.md](DECISIONS.md).

## Stages up to the first public version

**0.1: safe ground.** The code is on `main`, and checks and automatic library updates run
there. The owner's own data runs in this version and lies in a backup file as well.

**0.2: what is stored is final.** How the app stores and protects data changes for the last
time while nobody else has data in it: no accounts, every currency with its own number of
decimals, a database key without detours, Google Drive only as a place for backups, a monthly
check that every balance matches its history, current libraries.

**0.3: ready for strangers.** Someone who has never seen the app understands it in the first
minute and can reach us: an expense in three taps, a Home screen that answers questions,
reminders, budgets from pay day, subcategories, savings goals, import from other apps, photos
of receipts, backups to a folder, a reminder to make backups, help, a contact, crash notes that
the user sends, and one look everywhere. Around it: tests on current Android versions,
website, store page, release plan.

**0.4: more exact, and further ahead.** A receipt can be split between categories, credit cards
have their bills and instalments, a month or a year can be printed as a PDF, a currency can have
two rates, tags hold together what belongs to a journey, and there are a look at the next twelve
months, more widgets and a layout for tablets. The database gets new columns, and nothing in it changes.

**0.5: in one sentence.** "Coffee 3.50 yesterday cash", typed or spoken through the keyboard, fills in the form
of a transaction. It is understood on the phone, in all ten languages. Russian came with 0.7,
after a fourth exam.

**0.8: money shared with others, loans and belongings.** A bill split with friends, savings groups, loans, and everything
somebody owns on one page. The app looks five weeks ahead and says when money may run short, shows what subscriptions
cost, matches a wallet with a file from the bank, and looks back at a year. Everything is still worked out on the phone.
The database gets new tables and columns, and nothing in it changes.

**0.9: closed test.** At least twelve people use the app for fourteen days. Large text, a
screen reader and every language are checked by people, not only by tests.

**1.0: public.** First in two countries, then in more.

From 0.3 on, later versions may add to what is stored but not change it, and every update
keeps all data.

## Not planned

Connecting to banks, reading bank messages, advertising, sharing wallets between phones, and services that need the user's
data to leave the phone.

## Gates

A stage ends when these hold, not on a date:

- Updating from every earlier version keeps every wallet, balance and setting.
- No open fault loses data, shows a wrong amount or closes the app.
- All checks pass, on the oldest and on the newest supported Android version.
- What the privacy text says is what the app does.
