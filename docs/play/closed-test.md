# The closed test: 12 people, 14 days

Google asks new personal accounts for a closed test before an app may be public:
[at least 12 testers who stay in the test for 14 days without a break](https://support.google.com/googleplay/android-developer/answer/14151465).
Then you apply and answer questions about the test. Google looks at whether the testers really used the app; if not,
the test goes on. This file has everything to send and to write down.

Checked against Google's pages on 24 December 2026. In the texts below, replace what is in [brackets].

1. [Setting it up](#1-setting-it-up)
2. [The invitation](#2-the-invitation)
3. [The plan for 14 days](#3-the-plan-for-14-days)
4. [The messages](#4-the-messages)
5. [Applying for the public release](#5-applying-for-the-public-release)
6. [For native readers](#6-for-native-readers)

## 1. Setting it up

- [ ] All declarations in [forms.md](forms.md) are done. Without them a closed test cannot start.
- [ ] Google's permission screen is [in production](google-cloud.md). Otherwise the backups in Drive stop after seven days,
      in the middle of the test.
- [ ] Twenty people are invited and at least fifteen have said yes. Some will leave. A mix helps: people who speak Arabic and
      people who speak English, old and new phones, somebody who is paid in cash, somebody with two currencies, somebody
      who uses large text or a screen reader.
- [ ] *Testing > Closed testing > Manage track > Testers > Create email list*: enter the addresses that the testers use in the
      Play Store. As address for feedback enter the one on your domain.
- [ ] Nobody is in the internal test as well. Who is in it
      [does not get the closed test](https://support.google.com/googleplay/android-developer/answer/9845334) and does not count.
      That includes you.
- [ ] The countries of all testers are chosen for the track. What counts is
      [where their Google Play account is registered](https://support.google.com/googleplay/android-developer/answer/7550024), not where they live.
- [ ] The first version is with Google for its check. That can take
      [seven days, rarely longer](https://support.google.com/googleplay/android-developer/answer/9859751). After it is published,
      the link for testers can [take some hours](https://support.google.com/googleplay/android-developer/answer/9845334) to work.
- [ ] The first mail goes out as soon as the link works. For Google, the 14 days of each tester begin when that tester joins.
      So you can apply 14 days after the twelfth person has joined. Note both days: ____________ and ____________

**No money and no gifts for feedback, and no public reviews on request.** Google counts both as
[manipulation](https://support.google.com/googleplay/android-developer/answer/9898684).

## 2. The invitation

### English

> Subject: Would you try an app for me?
>
> Hello [name],
>
> I am making an app for Android phones called [app]. You write down what you spend and earn, and who owes whom. It has no
> account and no advertising, and the data stays on your phone.
>
> Before Google Play shows it to everyone, at least 12 people have to use it for 14 days in a row. Would you be one of them?
>
> What I ask of you:
>
> - an Android phone and a Google account (it does not work on an iPhone)
> - about five minutes every other day, from [first day] to [last day]. Twice a week I send you a small task.
> - that you stay in the test the whole time. If somebody leaves and comes back, their 14 days start again.
> - that you tell me what you do not like. That helps me more than praise.
>
> How to join:
>
> 1. Send me the address of the Google account you use in the Play Store on your phone, and the country of this account.
> 2. You will get a link from me. Open it on the phone, agree to take part, and install the app.
>
> About your data: what you enter in the app never reaches me. I use your mail address only for this test and delete it
> afterwards. You can use real or invented numbers. What you enter stays yours when the app comes out.
>
> Thank you very much
>
> [your name]

### العربية

<div dir="rtl">

> الموضوع: هل تجرّب تطبيقًا من أجلي؟
>
> مرحبًا [الاسم]،
>
> أطوّر تطبيقًا لهواتف أندرويد اسمه [app]. تسجّل فيه مصاريفك ودخلك، وما لك وما عليك من ديون. لا حساب فيه ولا إعلانات، وتبقى
> البيانات على هاتفك.
>
> قبل أن يعرضه Google Play على الجميع، يجب أن يستخدمه ١٢ شخصًا على الأقل مدة ١٤ يومًا متواصلة. هل تكون واحدًا منهم؟
>
> ما أطلبه منك:
>
> - هاتف أندرويد وحساب Google (لا يعمل التطبيق على iPhone)
> - نحو خمس دقائق كل يومين، من [أول يوم] إلى [آخر يوم]. أرسل إليك مهمة صغيرة مرتين في الأسبوع.
> - أن تبقى مشتركًا في الاختبار طوال المدة. إذا غادر أحد ثم عاد، بدأت أيامه الأربعة عشر من جديد.
> - أن تخبرني بما لا يعجبك. هذا يفيدني أكثر من المديح.
>
> كيف تشارك:
>
> ١. أرسل إليّ عنوان حساب Google الذي تستخدمه في متجر Play على هاتفك، والبلد المسجّل فيه هذا الحساب.
>
> ٢. يصلك مني رابط. افتحه على الهاتف، ووافق على المشاركة، ثم ثبّت التطبيق.
>
> عن بياناتك: ما تدخله في التطبيق لا يصل إليّ أبدًا. أستخدم عنوان بريدك لهذا الاختبار فقط، ثم أحذفه. يمكنك استخدام أرقام حقيقية أو من
> خيالك. وما تسجّله يبقى لك عند صدور التطبيق.
>
> شكرًا جزيلًا لك
>
> [اسمك]

</div>

## 3. The plan for 14 days

One small task every other day. Together they touch every part of the app, because Google asks whether the testers used all of it.

| Day | Task, about five minutes | Tests | Ask |
|---|---|---|---|
| 1 | Install the app, choose a currency, write down one thing paid for today | first screen, quick entry | What was not clear? |
| 3 | Enter what was spent since. Use a suggestion, add a photo of a receipt, find an old entry with the search | suggestions, photos, search | Where did it take too long? |
| 5 | Turn on the app lock. Make a backup with a password: in a folder, a file or Google Drive | lock, backups | Did you know where the backup went? |
| 7 | Make a category of one's own and set a budget for it that starts on the pay day. Enter a bill that is due in two days, with a reminder | categories, budgets, bills, reminders | Did the reminder come at the right time? |
| 9 | Add a second wallet in another currency and move money into it. Note a debt, real or invented, and a part payment | currencies, transfers, debts | Do all sums look right? |
| 11 | Put the widget on the home screen, set a savings goal, open the reports. Who has a CSV file from another app or a bank imports it | widget, goals, reports, import | Can you see where your money went? |
| 13 | Export everything and open the file. Make a new backup, restore the one from day 5, look at it, then undo it | export, restoring, undo | Would you trust it with your real numbers? |

**What you do meanwhile**

- [ ] Look at the number of testers in the Play Console every other day. Below 14? Invite more people right away. Their 14 days
      start when they join.
- [ ] Answer every message within a day.
- [ ] Publish at least one better version during the test, and say what changed because of whom. Google asks about it.
- [ ] Keep a list from the first day, without names of testers:

  | Day | What was said | How often | What you did, in which version |
  |---|---|---|---|
  | | | | |

## 4. The messages

Two a week. Send them so that nobody sees the other addresses (put them in *Bcc*).

### Day 1

> Subject: [app]: it starts today
>
> Hello,
>
> thank you for taking part. This is your link: [link]
>
> 1. Open it on your phone with the Google account whose address you sent me, and tap "Become a tester".
> 2. On the same page, open the link to Google Play and install the app.
>
> If the page says that the app is not available, check the account first. If it is the right one, try again in a few hours.
>
> **Today:** choose your currency and write down one thing you paid for today. Then answer this mail: what was not clear?
>
> **The day after tomorrow:** enter what you have spent since. Use a suggestion, add a photo of a receipt, and find an old entry with
> the search. Where did it take too long?
>
> You can also write to me on the page of the app in Google Play. Only I can read that. Please leave out names and real amounts.
>
> And please stay in the test until I write that it is over, even on days without the app.
>
> [your name]

<div dir="rtl">

> الموضوع: [app]: نبدأ اليوم
>
> مرحبًا،
>
> شكرًا لمشاركتك. هذا هو الرابط: [link]
>
> ١. افتحه على هاتفك بحساب Google الذي أرسلت إليّ عنوانه، ثم اضغط على الزر الذي يجعلك مختبِرًا.
>
> ٢. في الصفحة نفسها افتح رابط Google Play وثبّت التطبيق.
>
> إن قالت الصفحة إن التطبيق غير متاح، فتأكد من الحساب أولًا. وإن كان صحيحًا، فحاول مرة أخرى بعد بضع ساعات.
>
> **اليوم:** اختر عملتك وسجّل شيئًا واحدًا دفعت ثمنه اليوم. ثم ردّ على هذه الرسالة: ما الذي لم يكن واضحًا؟
>
> **بعد غد:** سجّل ما أنفقته منذ ذلك الحين. استخدم اقتراحًا، وأضف صورة إيصال، وابحث عن معاملة قديمة. أين استغرق الأمر وقتًا طويلًا؟
>
> يمكنك أيضًا أن تكتب إليّ من صفحة التطبيق في Google Play، ولا يقرأ ذلك أحد غيري. من فضلك لا تذكر أسماء أو مبالغ حقيقية.
>
> وأرجو أن تبقى في الاختبار حتى أكتب إليك أنه انتهى، حتى في الأيام التي لا تستخدم فيها التطبيق.
>
> [اسمك]

</div>

### Day 4

> Subject: [app]: your money under lock and key
>
> Hello,
>
> thank you for your answers. Most of you said: [one sentence]. I am working on it.
>
> **Tomorrow:** turn on the app lock in the settings. Then make a backup with a password: in a folder, in a file or in your own
> Google Drive. Did you know where it went?
>
> **On [date of day 7]:** make a category of your own and set a budget for it that starts on your pay day. Enter a bill that is due in two days,
> with a reminder. Did the reminder come at the right time?
>
> [your name]

<div dir="rtl">

> الموضوع: [app]: أموالك في أمان
>
> مرحبًا،
>
> شكرًا على إجاباتكم. قال معظمكم: [جملة واحدة]. أعمل على ذلك الآن.
>
> **غدًا:** شغّل قفل التطبيق في الإعدادات. ثم أنشئ نسخة احتياطية من بياناتك بكلمة مرور: في مجلد أو في ملف أو على Google Drive الخاص بك. هل
> عرفت أين ذهبت النسخة؟
>
> **في [تاريخ اليوم السابع]:** أنشئ فئة خاصة بك وضع لها ميزانية تبدأ يوم راتبك. وسجّل فاتورة موعدها بعد يومين مع تذكير. هل جاء التذكير في وقته؟
>
> [اسمك]

</div>

### Day 8

> Subject: [app]: two currencies and a debt
>
> Hello,
>
> half of the time is over. There is a new version: [what changed]. Google Play installs it by itself, or you open the page of the app and
> tap "Update".
>
> **Tomorrow:** add a second wallet in another currency and move some money into it. Then note a debt, real or invented, and a part
> payment. Do all sums look right?
>
> **On [date of day 11]:** put the widget on your home screen, set a savings goal and open the reports. If you have a CSV file from another app or
> from your bank, import it. Can you see where your money went?
>
> [your name]

<div dir="rtl">

> الموضوع: [app]: عملتان ودين
>
> مرحبًا،
>
> مضى نصف المدة. هناك إصدار جديد: [ما الذي تغيّر]. يثبّته Google Play من تلقاء نفسه، أو افتح صفحة التطبيق واضغط على «تحديث».
>
> **غدًا:** أضف محفظة ثانية بعملة أخرى وحوّل إليها بعض المال. ثم سجّل دينًا، حقيقيًا أو من خيالك، ودفعة جزئية منه. هل تبدو كل المجاميع
> صحيحة؟
>
> **في [تاريخ اليوم الحادي عشر]:** ضع الأداة على شاشتك الرئيسية، وحدّد هدف ادخار، وافتح التقارير. وإن كان لديك ملف CSV من تطبيق آخر أو من بنكك،
> فاستورده. هل ترى أين ذهب مالك؟
>
> [اسمك]

</div>

### Day 11

> Subject: [app]: the last task
>
> Hello,
>
> these things have changed because of you: [two or three points].
>
> **On [date of day 13]:** export everything and open the file on a computer or on your phone. Then make a new backup, restore the older one
> from last week, look at it, and undo it in the same place. Would you trust the app with your real numbers?
>
> If anything about this worries you, just skip the part with the older backup.
>
> [your name]

<div dir="rtl">

> الموضوع: [app]: المهمة الأخيرة
>
> مرحبًا،
>
> تغيّرت هذه الأمور بفضلكم: [نقطتان أو ثلاث].
>
> **في [تاريخ اليوم الثالث عشر]:** صدّر كل شيء وافتح الملف على كمبيوتر أو على هاتفك. ثم أنشئ نسخة جديدة، واستعد النسخة القديمة من الأسبوع الماضي، وانظر
> إليها، ثم تراجع عن الاستعادة من المكان نفسه. هل تأتمن التطبيق على أرقامك الحقيقية؟
>
> إن أقلقك شيء في ذلك، فاترك الجزء الخاص بالنسخة القديمة.
>
> [اسمك]

</div>

### Day 15

> Subject: [app]: thank you, and five questions
>
> Hello,
>
> the 14 days are over. Now I ask Google for permission to publish the app. Please stay in the test until I write again, that takes about a
> week.
>
> Five short questions, one line each is enough:
>
> 1. On how many days did you open the app? (never, 1 to 3, 4 to 8, more)
> 2. Which part did you not use, and why?
> 3. Was an amount ever wrong?
> 4. What is the one thing I should change first?
> 5. Will you go on using it?
>
> If you like, I will name you in the list of thanks. Tell me which name to use.
>
> [your name]

<div dir="rtl">

> الموضوع: [app]: شكرًا لك، وخمسة أسئلة
>
> مرحبًا،
>
> انتهت الأيام الأربعة عشر. أطلب الآن من Google السماح بنشر التطبيق. أرجو أن تبقى في الاختبار حتى أكتب إليك مرة أخرى، ويستغرق ذلك نحو أسبوع.
>
> خمسة أسئلة قصيرة، ويكفي سطر واحد لكل منها:
>
> ١. في كم يومًا فتحت التطبيق؟ (لم أفتحه، من ١ إلى ٣، من ٤ إلى ٨، أكثر)
>
> ٢. أي جزء لم تستخدمه، ولماذا؟
>
> ٣. هل ظهر مبلغ خاطئ في أي وقت؟
>
> ٤. ما أول شيء ينبغي أن أغيّره؟
>
> ٥. هل ستستمر في استخدامه؟
>
> إن أحببت، ذكرت اسمك في قائمة الشكر. أخبرني بالاسم الذي تريده.
>
> [اسمك]

</div>

After Google has decided: a last thank-you, then delete the list of addresses in the Play Console and the mails you no longer need.

## 5. Applying for the public release

*Dashboard > Apply for production*. The questions are
[on this page of Google's](https://support.google.com/googleplay/android-developer/answer/14151465). Prepare the answers in a file:
[leaving the page loses them](https://support.google.com/googleplay/android-developer/answer/14151465). Write short and concrete, with numbers, and only what is
true. The right column shows what a good answer holds.

| Google asks | Notes for the answer |
|---|---|
| **The closed test** | |
| How easy was it to find testers? | Choose what fits. Any answer is fine |
| Did the testers use all functions? | "[14] people for [16] days. Every other day they got a task; together the tasks cover every function. [12] wrote back. Everybody used entry and backups, [9] budgets, [7] debts, [4] the import." Name what was used least, and why |
| Did they use it as real users would? What was different? | "They entered their own spending, on [8] days on average. Different: they got tasks, so they opened reports and export earlier than a normal user would" |
| What did they say, and how did you collect it? | "By mail, by private feedback in Google Play, and with five questions at the end. Most often: [first], [second], [third]" |
| **The app** | |
| Who is it for? As exact as possible | "Adults who want to keep track of their own spending without opening an account. Many are paid in cash or use more than one currency. First in Egypt and Jordan, in Arabic and English" |
| What is it good for? | "You see where your money goes and who owes whom. An expense takes a few seconds to write down. The data stays on the phone, nobody else gets it" |
| How many installs in the first year? | The lowest range that you believe in |
| **Ready for the public** | |
| What did you change because of the test? | Three things with the version, taken from your list. "[0.9.2]: the reminder came an hour late on some phones. It is on time now" |
| How did you decide that it is ready? | "No open fault loses data, shows a wrong amount or closes the app. Google's automatic report shows no crash. The app was tested on Android [7 to 17]. Backups were restored on a second phone" |

The answer comes by mail, [usually within seven days](https://support.google.com/googleplay/android-developer/answer/14151465). If Google wants more testing,
look at which of the two reasons applies: fewer than 12 people for the whole 14 days, or too little use. Then invite more people, or give
new tasks, and apply again after another 14 days.

## 6. For native readers

*One page to send to somebody who reads the app in their own language. It takes one to two hours.*

Thank you for reading the app in your language. The texts were translated by a machine. You are the first person who can tell whether they
sound right. You do not have to know anything about computers or accounting.

**Before you start,** write down the word that you yourself would use for these twelve things, without looking into the app:

> wallet (cash, a bank account) · entry or transaction · income · expense · budget · debt · "owes you" · "you owe" · backup · to restore a
> backup · app lock · exchange rate

Then set the app to your language (*Settings > Language*) and use it for half an hour as if it were yours. Compare the words.

**What to look at**

1. **Words about money.** One wrong word here costs the most trust. Would people in your country say it this way? Is it clear who owes whom?
2. **Tone.** Short and polite, as a helpful person would speak. Not too formal, not too familiar, the same form of address everywhere.
3. **Meaning.** Does a message tell you what happened and what you can do? Look closely at texts about deleting, backups, passwords and the
   app lock. A misunderstanding there costs people their data.
4. **One word for one thing.** The same thing must not have two names.
5. **Numbers, dates and currencies.** Are they written as in your country?
6. **Cut off or too long.** Is a word cut, does a line look broken? Try it once with the largest text size of the phone.
7. **Right to left** (Arabic): do arrows, lists and numbers run in the right direction?
8. **The page in the store:** the title, the short sentence below it, the description and the headlines of the six pictures.

**What you can ignore:** names of people and shops in the pictures, and anything that is only a matter of taste.

**How to report.** One line for each point is enough. A picture of the screen helps; please use invented amounts.

| Where | It says now | Better | Why (optional) |
|---|---|---|---|
| Reports, at the top | Net | Left over | nobody here says "net" |

Please write "must" in front of a line if something is wrong, insulting or could make people lose data. Everything else is a suggestion.

At the end, one question: **would you recommend the app to a friend in this language as it is now?** Yes, or only after the "must" points?

We are glad to name you in the list of thanks, if you want that.

*For the owner: a language goes into the store only after somebody has answered this last question with yes. Until then the app and the store
page should not offer it.*
