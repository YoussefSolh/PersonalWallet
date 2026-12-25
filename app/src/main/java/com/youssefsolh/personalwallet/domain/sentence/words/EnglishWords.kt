package com.youssefsolh.personalwallet.domain.sentence.words

import com.youssefsolh.personalwallet.domain.sentence.SentenceWords

internal val englishWords = SentenceWords(
    daysAgo = mapOf(
        0 to "today, this morning, this afternoon, this evening, tonight",
        1 to "yesterday, yesterday morning, yesterday afternoon, yesterday evening, last night, yday",
        2 to "the day before yesterday, day before yesterday, two days ago"
    ),
    weekdays = listOf(
        "monday, mon", "tuesday, tue, tues", "wednesday, weds", "thursday, thu, thur, thurs", "friday, fri", "saturday", "sunday"
    ),
    unclearWeekdays = listOf("", "", "wed", "", "", "sat", "sun"),
    beforeDay = "on, last, this last, this past, past, this, on last, from last, from",
    afterDay = "morning, afternoon, evening, night",
    tomorrow = "the day after tomorrow, tomorrow, tmrw, tomorrow morning, day after tomorrow",
    beforeNext = "next, coming, this coming",
    months = listOf(
        "january, jan", "february, feb", "march, mar", "april, apr", "may", "june, jun", "july, jul", "august, aug",
        "september, sep, sept", "october, oct", "november, nov", "december, dec"
    ),
    beforeDayNumber = "on the, the, on",
    afterDayNumber = "st, nd, rd, th",
    dayNumbers = "first=1, second=2, third=3, fourth=4, fifth=5, sixth=6, seventh=7, eighth=8, ninth=9, tenth=10, eleventh=11, twelfth=12, " +
        "thirteenth=13, fourteenth=14, fifteenth=15, sixteenth=16, seventeenth=17, eighteenth=18, nineteenth=19, twentieth=20, " +
        "twenty first=21, twenty second=22, twenty third=23, twenty fourth=24, twenty fifth=25, twenty sixth=26, twenty seventh=27, " +
        "twenty eighth=28, twenty ninth=29, thirtieth=30, thirty first=31",
    plainDayNumbers = false,
    betweenDayAndMonth = "of",
    dayAfterMonth = true,
    monthFirst = null,
    afterAgo = "ago",
    dayWords = "day, days",
    weekWords = "week, weeks",

    numbers = "half a million=500000, half million=500000, half a thousand=500, one=1, two=2, three=3, four=4, five=5, six=6, seven=7, eight=8, nine=9, ten=10, eleven=11, twelve=12, thirteen=13, fourteen=14, " +
        "fifteen=15, sixteen=16, seventeen=17, eighteen=18, nineteen=19, twenty=20, thirty=30, forty=40, fourty=40, fifty=50, sixty=60, " +
        "seventy=70, eighty=80, ninety=90, hundred=100, thousand=1000, k=1000, grand=1000, million=1000000, lakh=100000, lakhs=100000, " +
        "crore=10000000, crores=10000000",
    numberJoins = "and, -",
    fractionsAfter = "and a half=0.5, and half=0.5, and a quarter=0.25",
    pointWords = "point, dot",
    pairsAreDecimals = true,

    currencies = mapOf(
        "dollar" to "dollar, dollars, buck, bucks",
        "shekel" to "shekel, shekels",
        "euro" to "euro, euros",
        "pound" to "pound, pounds, quid, le, l.e",
        "rupee" to "rupee, rupees",
        "peso" to "peso, pesos",
        "dinar" to "dinar, dinars",
        "dirham" to "dirham, dirhams, dhs, dh",
        "riyal" to "riyal, riyals, rial, rials",
        "ruble" to "ruble, rubles, rouble, roubles",
        "rupiah" to "rupiah",
        "taka" to "taka",
        "yuan" to "yuan, rmb, renminbi",
        "yen" to "yen",
        "real" to "reais",
        "franc" to "franc, francs",
        "crown" to "crowns, krona, kronor, kroner, krone, koruna, kr",
        "lira" to "lira, liras",
        "ringgit" to "ringgit"
    ),
    currenciesWithCountry = mapOf("crown" to "crown"),
    countries = mapOf(
        "MYR" to "malaysian",
        "THB" to "thai",
        "JPY" to "japanese",
        "PLN" to "polish",
        "CNY" to "chinese",
        "KRW" to "korean",
        "RUB" to "russian",
        "BRL" to "brazilian",
        "ILS" to "israeli",
        "HUF" to "hungarian",
        "IDR" to "indonesian",
        "BDT" to "bangladeshi",
        "NGN" to "nigerian",
        "TWD" to "taiwan, new taiwan",
        "JMD" to "jamaican",
        "USD" to "us, american",
        "CAD" to "canadian",
        "AUD" to "australian, aussie",
        "NZD" to "new zealand",
        "SGD" to "singapore",
        "HKD" to "hong kong",
        "GBP" to "british, sterling",
        "EGP" to "egyptian",
        "LBP" to "lebanese",
        "SYP" to "syrian",
        "SDG" to "sudanese",
        "MXN" to "mexican",
        "ARS" to "argentine",
        "COP" to "colombian",
        "CLP" to "chilean",
        "PHP" to "philippine",
        "INR" to "indian",
        "PKR" to "pakistani",
        "LKR" to "sri lankan",
        "NPR" to "nepalese",
        "KWD" to "kuwaiti",
        "JOD" to "jordanian",
        "BHD" to "bahraini",
        "IQD" to "iraqi",
        "LYD" to "libyan",
        "TND" to "tunisian",
        "DZD" to "algerian",
        "RSD" to "serbian",
        "AED" to "emirati, uae",
        "MAD" to "moroccan",
        "SAR" to "saudi",
        "QAR" to "qatari",
        "OMR" to "omani",
        "YER" to "yemeni",
        "CHF" to "swiss",
        "XOF" to "cfa, west african",
        "SEK" to "swedish",
        "NOK" to "norwegian",
        "DKK" to "danish",
        "CZK" to "czech",
        "ISK" to "icelandic",
        "TRY" to "turkish"
    ),
    smallCoins = "cent, cents, penny, pence, pennies, p, ¢, c, piaster, piasters, piastre, piastres, fils, paise, paisa",

    countedThings = "jar, jars, roll, rolls, tin, tins, bunch, bar, bars, tablets, capsules, pills, sheets, pint, pints, tube, tubes, crate, crates, tray, trays, batteries, bulbs, pens, candles, plates, roses, dl, watt, watts, inches, stops, laps, lessons, kg, kgs, kilo, kilos, kilogram, kilograms, g, gram, grams, gr, mg, lb, lbs, oz, ounce, ounces, l, litre, litres, liter, liters, " +
        "ml, cl, gallon, gallons, km, kms, m, cm, mm, inch, inches, mile, miles, meter, meters, metre, metres, w, kwh, gb, mb, tb, " +
        "x, pcs, pc, piece, pieces, pack, packs, packet, packets, box, boxes, bottle, bottles, can, cans, cup, cups, bag, bags, dozen, " +
        "people, persons, person, guests, friends, kids, adults, children, ticket, tickets, nights, night, hour, hours, hr, hrs, h, " +
        "minute, minutes, min, mins, day, days, week, weeks, month, months, year, years, times, items, slices, pairs, pair, " +
        "year old, percent, off, st, nd, rd, th, inch, stops, players, rides, seater, bedroom, ply, up, " +
        "eggs, beers, coffees, teas, burgers, pizzas, donuts, apples, books, shirts, pounds of, loaves",
    numberedThings = "number, no, nr, chapter, season, episode, size, type, level, version, volume, vol, page",
    sometimesNumbered = "order, invoice, ticket number, channel, terminal, class, exit, day, week, part, highway, motorway, gate, platform, floor, grade, bus, line, route, tram, train, metro, room, seat, flight, table, apartment, apt, flat, unit, building, house, area, bay, lot, top",
    pluralEnding = "s",
    beforeTime = "at around, until, till, by",
    unclearBeforeTime = "at",
    afterTime = "am, pm, a.m, p.m, o'clock, oclock",
    totals = "total, in total, altogether, total of, total was, all together, =",

    beforeWallet = "paid with, paid by, paid using, paid from, paid in, paying with, with my, from my, using my, on my, by my, with, by, from, using, in, on, " +
        "via, out of, out of my, to my, into my, into, to, wallet, account, charged to",
    afterWallet = "wallet, account, please",
    walletKinds = listOf("cash", "card, credit card, debit card, credit, debit", "bank, bank account"),

    beforeAmount = "for only, for about, for just, for, cost me, costs me, cost, costs, costing, paid, i paid, spent, i spent, spend, pay, was, it was, " +
        "which was, came to, at, @, of, about, around, only, just, worth, worth of, price, amount, is, a, -, –, —, :, =, +, ~, total, in total, total of, " +
        "total was, altogether",
    afterAmount = "worth of, worth, in total, total, altogether, only, each, /-, /=",
    more = "plus, and tip, and a tip, and tax, and change",
    times = "times",
    tips = "tip, tips, gratuity",
    beforeUnpaid = "instead of, instead of the, instead of the usual, rather than",
    sharedBy = "for",
    forOne = "a night, a person, a head, a ticket, an hour, a day, each, apiece, a piece, a pop, per, pp, a kilo, the kilo, a pound weight, every one",
    beforePrice = "at, @",
    beforeForOne = "each, each for, each cost, unit price",
    handedOver = "gave, i gave, gave a, gave the cashier, paid with, paid with a, paid with the, handed over, handed over a, handed, tendered, out of, out of a",
    notes = "note, banknote, dollar bill, dollar note, pound note, euro note",
    change = "change, got back, back, in change",
    percent = "percent, per cent, pct",
    settling = "discount, less, minus, rebate, coupon, voucher, off, saved, deduction, cashback",
    between = "between",
    or = "or, maybe, to, till, or maybe, or so",
    nameJoins = "and, or",
    spending = "paid, spent, bought, pay, spend, buy, purchased, cost, costs, ordered",
    income = "earned, earn, got paid, paid me, pays me, refund, refunded, got back, income, sold, tips received, cashback, reimbursement, " +
        "reimbursed, freelance income, dividend, dividends, gave me, sent me, was paid, been paid",
    severalWages = "salaries, bonuses, pensions, paychecks, stipends",
    besideWages = "monthly, weekly, annual, yearly, year, end, year end, first, second, last, new, christmas, holiday, company, employer, work, office, job, project, advance, payment, net, gross, bank, deposit, month, extra, raise, arrived, came, transfer, full, half, part time",
    wages = "freelance, salary, wage, wages, paycheck, paycheque, payday, bonus, pension, stipend",
    received = "received, receive, won",
    from = "from",
    incomeBeforeAmount = "got, i got, made, i made",
    transfer = "transfer, transferred, transfer to, moved, withdrew, withdraw, withdrawal, withdrawn, took out, cash out, deposited, " +
        "sent to savings, topped up my, put into savings, put in savings",
    sending = "sent, send, sending, put, moved, transferred, paid into, added",
    toWallet = "to, to my, into, into my, in, in my, onto",
    payable = "fee, fees, charge, charges, commission, cost, ticket",
    debt = "lent, lend, loaned, borrowed, borrow, owe, owes, owed, paid me back, pay me back, paid back, pay back, repaid",
    debtPairs = "paid=back, pay=back, gave=back, paying=back, pays=back",
    beginnings = "just now, right now, i, i've, ive, have, just, paid, spent, bought, purchased, ordered, got, received, earned, made, add, added, expense, and, for, on, at, of, " +
        "to, in, from, with, by, my, some, was, is, it, it was, new expense, buy, pay, spend, please, then, also, about, using, via, " +
        "had, we, we had, went, cost, costs, i got, i bought, i paid, i spent, i had, i received, me, am, um, uh, so, plus",
    endings = "just now, right now, for, on, at, of, to, in, from, with, by, and, the, a, an, was, is, it, i, my, cost, costs, costed, using, via, only, about, around, paid, " +
        "spent, just, it cost, that was, it was, which was, came to, please, then, that, cost me, costing, plus, i paid, i spent, wallet, account, " +
        "and paid, and spent, per, me, for me"
)
