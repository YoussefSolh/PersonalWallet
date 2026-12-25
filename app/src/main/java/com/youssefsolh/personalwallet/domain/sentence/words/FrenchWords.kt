package com.youssefsolh.personalwallet.domain.sentence.words

import com.youssefsolh.personalwallet.domain.sentence.SentenceWords

internal val frenchWords = SentenceWords(
    daysAgo = mapOf(
        0 to "aujourd'hui, aujourd hui, ce matin, cet après-midi, ce soir, ce midi",
        1 to "hier, hier soir, hier matin, hier après-midi, hier midi, la veille, cette nuit",
        2 to "avant-hier, avant hier, avant-hier soir"
    ),
    weekdays = listOf("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche"),
    beforeDay = "le, ce, de, du, depuis, dès, pour",
    afterDay = "dernier, passé, matin, soir, midi, après-midi",
    tomorrow = "demain, après-demain, après demain, demain matin, demain soir",
    beforeNext = "prochain",
    afterNext = "prochain, prochaine, qui vient",
    months = listOf(
        "janvier, janv", "février, févr, fév", "mars", "avril, avr", "mai", "juin", "juillet, juil", "août",
        "septembre, sept", "octobre, oct", "novembre, nov", "décembre, déc"
    ),
    beforeDayNumber = "le, du, le jour",
    afterDayNumber = "er, ier",
    dayNumbers = "premier=1, 1er=1",
    betweenDayAndMonth = "de",
    beforeAgo = "il y a, y a, ya",
    dayWords = "jour, jours",
    weekWords = "semaine, semaines",

    numbers = "demi-million=500000, demi million=500000, un=1, une=1, deux=2, trois=3, quatre=4, cinq=5, six=6, sept=7, huit=8, neuf=9, dix=10, onze=11, douze=12, treize=13, quatorze=14, " +
        "quinze=15, seize=16, dix-sept=17, dix-huit=18, dix-neuf=19, dix sept=17, dix huit=18, dix neuf=19, vingt=20, trente=30, quarante=40, " +
        "cinquante=50, soixante=60, septante=70, huitante=80, octante=80, nonante=90, quatre-vingt=80, quatre-vingts=80, quatre vingt=80, " +
        "quatre vingts=80, cent=100, cents=100, mille=1000, k=1000, million=1000000, millions=1000000",
    articles = "un, une",
    numberJoins = "et, -",
    fractionsAfter = "et demi=0.5, et demie=0.5, et quart=0.25",
    pointWords = "virgule, point",
    pairsAreDecimals = true,
    sixtyGoesOn = true,

    currencies = mapOf(
        "euro" to "euro, euros, balles, eur",
        "dollar" to "dollar, dollars, piastres",
        "franc" to "franc, francs, francs cfa, franc cfa, fcfa, f cfa, cfa, f",
        "CHF" to "francs suisses, franc suisse, chf",
        "dirham" to "dirham, dirhams, dh, dhs",
        "dinar" to "dinar, dinars, dt, da",
        "pound" to "livre sterling, livres sterling",
        "crown" to "couronnes",
        "ringgit" to "ringgit, ringgits",
        "rupee" to "roupie, roupies",
        "yuan" to "yuan, yuans",
        "ruble" to "rouble, roubles",
        "lira" to "lires",
        "real" to "réals, réaux",
        "won" to "won, wons",
        "yen" to "yen, yens"
    ),
    currenciesWithCountry = mapOf("crown" to "couronne", "pound" to "livre, livres"),
    countries = mapOf(
        "MYR" to "malaisiens, malaisien",
        "THB" to "thaïlandais, thaï, thaïs",
        "JPY" to "japonais",
        "PLN" to "polonais",
        "CNY" to "chinois",
        "KRW" to "coréens, coréen, sud-coréens",
        "RUB" to "russes, russe",
        "INR" to "indiennes, indienne",
        "SGD" to "de singapour, singapouriens, singapour",
        "HUF" to "hongrois",
        "HKD" to "de hong kong",
        "NZD" to "néo-zélandais",
        "TRY" to "turques",
        "USD" to "américains, américain",
        "CAD" to "canadiens, canadien",
        "AUD" to "australiens, australien",
        "CHF" to "suisses, suisse",
        "XOF" to "cfa",
        "GBP" to "sterling",
        "TND" to "tunisiens, tunisien",
        "DZD" to "algériens, algérien",
        "LYD" to "libyens",
        "KWD" to "koweïtiens, koweïtien",
        "JOD" to "jordaniens",
        "MAD" to "marocains, marocain",
        "AED" to "émiratis, des émirats",
        "EGP" to "égyptiennes, égyptienne",
        "LBP" to "libanaises, libanaise",
        "SEK" to "suédoises, suédoise",
        "NOK" to "norvégiennes, norvégienne",
        "DKK" to "danoises, danoise",
        "CZK" to "tchèques, tchèque",
        "XPF" to "pacifique"
    ),
    smallCoins = "centime, centimes, cts, ct, cent, cents, millimes, millime, sous",

    countedThings = "stylos, roses, assiettes, rouleau, rouleaux, pot, pots, piles, bougies, comprimés, feuilles, cours, barres, dl, kg, kilo, kilos, kilogramme, kilogrammes, g, gr, gramme, grammes, l, litre, litres, ml, cl, km, kilomètre, kilomètres, m, cm, mètre, mètres, " +
        "x, pour cent, pièces, pièce, paquet, paquets, boîte, boîtes, bouteille, bouteilles, canette, canettes, tasse, tasses, sac, sacs, douzaine, douzaines, " +
        "personnes, personne, amis, enfants, adultes, places, place, billets de, billets, tickets, ticket, nuits, nuit, heure, heures, h, minutes, minute, min, " +
        "jours, jour, semaines, semaine, mois, ans, an, années, année, fois, go, mo, kwh, tranches, " +
        "cafés, bières, croissants, baguettes, pizzas, œufs, oeufs, pommes, livres de, pains",
    numberedThings = "numéro, no, nº, n°, chapitre, saison, épisode, taille, pointure, niveau, version, volume, tome, page",
    sometimesNumbered = "commande, facture, porte, étage, quai, classe, autoroute, sortie, semaine, partie, terminal, bus, ligne, tram, tramway, train, métro, chambre, siège, vol, table, appartement, appart, bâtiment, maison, zone, top, route",
    pluralEnding = "s",
    beforeTime = "à partir de, jusqu'à, vers",
    unclearBeforeTime = "à",
    afterTime = "heures, heure, h",
    totals = "total, au total, en tout, total de, un total de, pour un total de, =",

    beforeWallet = "avec, avec ma, avec mon, avec la, avec le, avec les, payé avec, payé par, payé en, payée en, payé, réglé par, réglé en, réglé avec, par, par la, en, de, du, " +
        "de la, de mon, de ma, depuis, depuis le, depuis la, depuis mon, sur, sur la, sur le, sur mon, sur ma, dans, via, compte, du compte, avec le compte, depuis le compte, à, " +
        "au, en utilisant",
    afterWallet = "",
    walletKinds = listOf(
        "espèces, espèce, liquide, cash, en liquide", "carte, carte bancaire, carte bleue, carte de crédit, cb, carte de débit, card", "banque, compte bancaire, compte courant, bank"
    ),

    beforeAmount = "étaient, pour, pour seulement, à, de, coûte, coûtent, m'a coûté, a coûté, ont coûté, coûté, j'ai payé, payé, j'ai dépensé, dépensé, était, c'était, ça fait, " +
        "ça m'a coûté, environ, seulement, juste, prix, montant, valeur, soit, un total de, total, au total, en tout, total de, pour un total de, -, –, —, :, =, +, ~",
    afterAmount = "au total, en tout, total, seulement, environ, chacun, chacune, pièce, /-",
    more = "plus pourboire, plus le pourboire, plus un pourboire, et pourboire, et le pourboire, plus tva, plus livraison, plus la livraison, plus frais, plus, hors taxes, et quelques",
    tips = "pourboire, pourboires",
    beforeUnpaid = "au lieu de, au lieu des, à la place de",
    sharedBy = "pour",
    forOne = "chacun, chacune, pièce, la pièce, l'unité, par personne, par tête, le kilo, au kilo, par kilo, l'heure, de l'heure, le litre, le mètre, l'un, unité",
    beforePrice = "à",
    beforeForOne = "chacun à, chacune à, prix unitaire, chaque",
    handedOver = "donné, j'ai donné, payé avec, payé avec un billet de, avec un billet de, j'ai payé avec, réglé avec un billet de, billet de",
    change = "monnaie, rendu, m'a rendu, on m'a rendu, de monnaie",
    percent = "pour cent",
    settling = "remise, réduction, rabais, bon, moins, coupon, bon d'achat",
    between = "entre",
    or = "ou, peut-être, ou peut-être, à, a, jusqu'à",
    nameJoins = "et, ou",
    spending = "payé, dépensé, acheté, j'ai payé, j'ai acheté, j'ai dépensé, payer, acheter, dépense, achat, commandé, réglé, coûté, coûte, on a payé",
    income = "gagné, j'ai gagné, touché, j'ai touché, encaissé, revenu, revenus, remboursement, remboursé, on m'a payé, m'a payé, m'a donné, " +
        "on m'a donné, vendu, j'ai vendu, vente de, allocation, allocations, allocs, m'a envoyé, m'a offert, cashback, dividendes",
    severalWages = "salaires, primes, pensions, bourses",
    besideWages = "mensuel, mensuelle, annuel, annuelle, hebdomadaire, entreprise, société, travail, bureau, premier, première, nouveau, mois, année, noël, projet, avance, acompte, net, brut, banque, fin, ce, arrivé, treizième",
    wages = "salaire, travail indépendant, prime, pension, retraite, bourse",
    received = "reçu, j'ai reçu, on a reçu",
    transfer = "transféré, transfert, transférer, virement, viré, retiré, retrait, déposé, versé sur, mis de côté",
    sending = "envoyé, mis, versé, transféré, j'ai envoyé, j'ai mis, viré",
    toWallet = "à, à mon, à ma, sur, sur mon, sur ma, sur le, sur la, vers, vers mon, vers le, dans, dans mon, au, au compte",
    payable = "frais, frais de, commission, frais du, commission de",
    debt = "prêté, j'ai prêté, emprunté, j'ai emprunté, me doit, doit, je dois, dois, dette, m'a remboursé, j'ai remboursé, m'a prêté, remboursé à",
    beginnings = "à l'instant, maintenant, tout à l'heure, je, j'ai, on a, ai, payé, dépensé, acheté, j'ai payé, j'ai dépensé, j'ai acheté, reçu, j'ai reçu, gagné, touché, réglé, et, pour, en, à, au, aux, de, du, des, d', " +
        "mon, ma, mes, avec, par, sur, c'était, était, ajoute, ajouter, note, noter, dépense, dépense de, dépense pour, achat, achat de, achat d', nouvelle dépense, " +
        "s'il te plaît, aussi, puis, depuis, via, plus, euh, ou, j'ai touché, j'ai gagné, paiement, paiement de, chez, dans",
    endings = "à l'instant, maintenant, tout à l'heure, pour, en, à, au, aux, de, du, des, d', la, le, les, un, une, mon, ma, avec, par, sur, et, était, c'était, coûte, a coûté, m'a coûté, coûté, payé, réglé, dépensé, ça fait, soit, environ, " +
        "seulement, juste, depuis, via, s'il te plaît, qui a coûté, qui m'a coûté, plus, ou, ça m'a coûté, j'ai payé, dans"
)
