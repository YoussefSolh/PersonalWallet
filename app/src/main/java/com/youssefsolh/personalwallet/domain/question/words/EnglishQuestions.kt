package com.youssefsolh.personalwallet.domain.question.words

import com.youssefsolh.personalwallet.domain.question.NamedPeriod
import com.youssefsolh.personalwallet.domain.question.QuestionWords

internal val englishQuestions = QuestionWords(
    howMuch = "what did, what have, how much money went to, how much money went on, how much money went into, how much went to, how much went on, how much is left, how much is still left, how much is remaining, how much is still available, how much, how much money, how much in total, what did i spend, what have i spent, what did i pay, what have i paid, what do i spend, what do i pay, what was my total, " +
        "what is my total, what's my total, what was the total, what is the total, what's the total, what did i earn, what have i earned, what did i make, what did i receive, total, sum of, the sum of, total amount, " +
        "what does it all come to, what did it cost me, what were my total, what are my total",
    howMany = "how many, how many times, how often, how frequently, number of, the number of, count, count of, count my, how many of",
    spending = "spending, expense, expenses, expenditure, expenditures, costs, total spent, total spend, spent on, money spent, outgoings, money out, spendings, spend on",
    spent = "spend, spent, pay, paid, cost, cost me, paying, go on, went on, go to pay for, pay for, paid for, what did i spend, what have i spent, what did i pay, what have i paid, what do i spend, what do i pay, " +
        "what did it cost me, go out, went out, shell out, blow, blow on, how much money went to, how much money went on, how much money went into, how much went to, how much went on",
    income = "income, earnings, money in, revenue, incomes, total earned, takings",
    earned = "earn, earned, make, made, receive, received, get paid, got paid, come in, came in, brought in, bring in, get, got, gotten, take home, paid to me, been paid, " +
        "what did i earn, what have i earned, what did i make, what did i receive",
    purchases = "payment i made, payment i've made, purchase i made, purchase i've made, purchase, purchases, purchases did i make, purchases have i made, payments did i make, payments have i made, payments i made, purchases i made, buys",
    entries = "transaction i made, transaction, transactions, entry, entries, record, records, payment, payments, transactions did i make, transactions have i made, entries did i make, entries have i made",
    doing = "buy, bought, go, go to, went, went to, visit, visited, order, ordered, take, took, taken, eat, ate, eaten, drink, drank, use, used, been to, gone to, go for, shop, shopped, shop at, fill up, eat out, buying, going to",

    average = "average, on average, an average, averages, avg, typically, usually, normally, in an average, averaged",
    perDay = "per day, a day, daily, each day, every day, by day, day on average, in a day, average day, an average day",
    perWeek = "per week, a week, weekly, each week, every week, by week, in a week, average week, an average week",
    perMonth = "per month, a month, monthly, each month, every month, by month, in a month, average month, an average month",
    perYear = "per year, a year, yearly, annually, each year, every year, annual, per annum, in a year, average year, an average year",
    perEntry = "per purchase, per transaction, per payment, per visit, each time, every time, per entry, per time, per expense, a time, average purchase, average transaction, average payment, " +
        "an average purchase, an average transaction, an average payment, a visit, per trip, per order, average expense, average order",
    biggest = "biggest, largest, highest, most expensive, priciest, costliest, greatest, biggest single, largest single, the most i spent, the most i ever spent, the most i've spent, the most i have spent, " +
        "the most i paid, the most i ever paid, the most i've paid, the most i've ever spent, the most i've ever paid, the most i have ever spent, single biggest, single largest",

    balance = "balance, balances, do i have, have i got, is in, is there in, is on, how much is in, how much is on, how much money is in, how much money is on, how much is there in, do we have, my balance, " +
        "current balance, what's in, what is in, whats in, i have, i've got, total balance, account balance, do i currently have, do i own, how much is there on, how much have i got, how much money have i got, do i have altogether, do i have in total",
    left = "how much is left, how much is still left, how much is remaining, how much is still available, left, remaining, remain, remains, left over, still spend, can i still spend, can i spend, still have, do i still have, left to spend, do i have left, have i got left, is left, is still left, is remaining, " +
        "still available, available, how much more can i spend, more can i spend, am i still allowed to spend, may i still spend, can i still use, still left, do i still have left, still have left, can i still pay",
    budget = "budget, budgets, budgeted, allowance",
    owesMe = "owe me, owes me, owed me, owe us, owes us, still owe me, still owes me, have to pay me back, need to pay me back, has to pay me back, owe me back",
    iOwe = "do i owe, i owe, do i still owe, i still owe, have i to pay back to, do i have to pay back to, do i need to pay back to, do we owe, am i owing",

    compare = "compare, compared to, compared with, comparison, more than, less than, vs, versus, than, difference between, in comparison to, in comparison with, against, difference, higher than, lower than, " +
        "more, less, comparing, higher, lower, compare my, how does, how do, how did, differ from, change from, increase from, relative to",
    periodBefore = "than last, than the last, than the last one, than the previous, the month before, the week before, the year before, the day before, the previous one, the one before, the period before, the previous period, the month before that, the week before that, the year before that",

    periods = mapOf(
        NamedPeriod.THIS_WEEK to "this week, the current week, current week, this current week, the week so far, this week so far",
        NamedPeriod.LAST_WEEK to "last week, the last week, past week, the past week, previous week, the previous week, this past week",
        NamedPeriod.WEEK_BEFORE_LAST to "the week before last, week before last, two weeks ago",
        NamedPeriod.THIS_MONTH to "this month, the current month, current month, this current month, the month so far, this month so far, the rest of the month, the rest of this month, until the end of the month, till the end of the month",
        NamedPeriod.LAST_MONTH to "last month, the last month, past month, the past month, previous month, the previous month, this past month, a month ago",
        NamedPeriod.MONTH_BEFORE_LAST to "the month before last, month before last, two months ago",
        NamedPeriod.THIS_YEAR to "this year, the current year, current year, this current year, the year so far, this year so far",
        NamedPeriod.LAST_YEAR to "last year, the last year, past year, the past year, previous year, the previous year, this past year, a year ago",
        NamedPeriod.YEAR_BEFORE_LAST to "the year before last, year before last, two years ago"
    ),
    periodsUntilToday = mapOf(
        NamedPeriod.THIS_MONTH to "since the beginning of the month, since the start of the month, from the start of the month, from the beginning of the month, month to date, since the beginning of this month, since the start of this month",
        NamedPeriod.THIS_YEAR to "since the beginning of the year, since the start of the year, from the start of the year, from the beginning of the year, year to date, ytd, since the beginning of this year, since the start of this year"
    ),
    allTime = "ever, of all time, all time, in all time, since the beginning, since i started, overall so far, all the time",
    beforeLast = "last, the last, past, the past, previous, the previous, these last, these past",
    dayUnits = "day, days",
    weekUnits = "week, weeks",
    monthUnits = "month, months",
    yearUnits = "year, years",
    beforeSince = "since, ever since, since the beginning of, since the start of, from the beginning of, from the start of, starting from, starting in, starting, beginning in",
    afterSince = "onwards, onward",
    untilNow = "until now, until today, till now, till today, to date, up to now, up to today, to now, to today",
    beforeRange = "from, between, in between",
    rangeJoins = "to, until, till, through, up to, -, –, thru, up until, and up to",
    rangeAnds = "and",
    beforePeriod = "the month of, month of, the year, year, the whole of, all of, the whole month of, the entire month of",

    beforeWallet = "with, with my, with the, using, using my, using the, from my, from the, by, by my, in my, in the, out of, out of my, on my, on the, via, through my, with my card, with the card, my account, the account, " +
        "account, wallet, my wallet, the wallet, in my wallet, in my account, card, my card, with card, by card, with credit card, with my credit card, with my debit card, from my account, from my wallet, on my card, on my credit card, credit card, debit card",
    afterWallet = "wallet, account, card, credit card, debit card, wallets, accounts, bank account",
    labels = "category, the category, tag, the tag, tagged, tagged with, with the tag, in the category, in category, categories, under, labelled, labeled",
    others = "does, costs per, do they, do people, is the cost, would it cost",
    fillers = "i, me, my, mine, myself, we, our, us, the, a, an, on, for, at, in, from, with, by, of, to, is, was, were, are, am, be, been, being, did, do, have, has, had, i've, ive, i'm, please, pls, hey, hi, hello, ok, okay, so, just, " +
        "can you tell me, could you tell me, tell me, show me, show, see, view, give me, let me know, do you know, i want to know, i would like to know, i'd like to know, calculate, find, find out, work out, add up, look up, check, " +
        "what is, what's, whats, what was, what were, what are, what, so far, in total, altogether, all together, overall, in all, all in all, already, now, right now, currently, current, at the moment, at present, as of now, yet, until now, up to now, " +
        "actually, really, exactly, about, roughly, approximately, only, all, all my, any, some, there, it, money, that i, that i made, i had, did i have, during, over, within, throughout, into, towards, toward, stuff, things, thing, single, one, " +
        "total, amount, the amount of, things like, something for, or so, still, also, and how much, on my own, both, wallets, across all wallets, in all wallets, all wallets, all accounts, in all accounts, across all accounts, all my wallets, all my accounts, in all my wallets, in all my accounts, across all my accounts, across all my wallets, together",
    ands = "and, or, &, +, as well as, plus, and then",
    unsupported = "while, must, need to, have to, inflation, up, down, going up, going down, increasing, decreasing, rising, my brother, brother, my sister, sister, mother, mom, mum, father, dad, my son, my daughter, parents, boss, neighbour, neighbor, roommate, average cost of, average price, will, would, should, shall, could, might, gonna, am i going to, next, upcoming, coming, why, who, whom, whose, where, which, when, without, except, except for, excluding, exclude, not, no, don't, didn't, " +
        "haven't, never, other than, besides, apart from, aside from, everything but, all but, but, weekend, weekends, weekday, weekdays, quarter, quarters, quarterly, semester, half, decade, century, mondays, tuesdays, wednesdays, thursdays, " +
        "fridays, saturdays, sundays, morning, mornings, evening, evenings, afternoon, night, nights, at night, every, each, smallest, cheapest, least, lowest, fewest, minimum, maximum, most, second, second biggest, second largest, third, top, " +
        "biggest category, largest category, category, categories, tag, tags, percent, percentage, per cent, %, share, proportion, fraction, trend, trends, forecast, predict, prediction, expect, estimate, projected, save, saved, saving, savings, " +
        "interest, tax, taxes, exchange rate, rate, rates, price, prices, worth, net worth, profit, loss, credit limit, limit, limits, transfer, transferred, transfers, move, moved, lend, lent, borrow, borrowed, debt, debts, loan, loans, " +
        "refund, refunds, refunded, before, after, until, till, by the end of, christmas, xmas, easter, holiday, holidays, vacation, ramadan, eid, diwali, thanksgiving, new year, new year's, birthday, summer, winter, spring, autumn, fall, " +
        "day, days, week, weeks, month, months, year, years, hour, hours, minutes, today's, same, usual, normal, first, beginning, start, end, middle, half of, add, delete, remove, create, set, set up, change, edit, new, remind, reminder, open, close, export, " +
        "import, install, update, play, call, send, write, translate, convert, weather, someone, everybody, everyone, people, list, goal, goals, afford, invest, invested, stock, stocks, crypto, bitcoin, what did i buy, what have i bought, " +
        "this, that, these, those, last, latest, recent, recently, lately, most recent, last time, how long, how far, how old, how big, how do i, how can i, how to, if, because, unless, enough, too much, wrong, right, allowed, " +
        "did i earn or spend, income and expenses, expenses and income, reach, reached, exceed, exceeded, over budget, go over, gone over, used up, card, cards, account, accounts, wallet, bill due, due, unpaid, overdue, recurring, subscription cost of, " +
        "in cash or, him, her, them, their, his, you, your, he, she, they, somebody, anyone, friend, friends, my wife, my husband, wife, husband, tip, tips, kilos, kilo, litres, liters, percent of, per person, per kilo, per litre, per head, " +
        "is it, is the, how much is, how much are, how much is a, how much is the, how much will, how much would, how much should, spend the most, spent the most, spend most, spent most, the most on, spend my money on, spending the most, money go, does my money go, did my money go",
    nameEndings = "s, es, y, ies, ation",
    shortestStem = 3
)
