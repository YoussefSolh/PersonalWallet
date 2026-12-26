package com.youssefsolh.personalwallet.domain.question.words

import com.youssefsolh.personalwallet.domain.question.NamedPeriod
import com.youssefsolh.personalwallet.domain.question.QuestionWords

internal val frenchQuestions = QuestionWords(
    howMuch = "combien, combien d'argent, combien en tout, quel est le total de, quel est le total des, quel est le total, quel est le montant de, quel est le montant des, quel est le montant total de, quel est le montant total des, quel est le montant total, " +
        "total des, total de, total, le total des, le total de, la somme de, la somme des, somme des, montant total des, montant total de, montant des, montant de, qu'est-ce que j'ai dépensé, qu'est ce que j'ai dépensé, qu'ai-je dépensé, qu'ai je dépensé, ça fait combien, à combien s'élèvent, " +
        "à combien se montent, combien ça fait, combien il me reste, combien me reste-t-il, combien me reste t il, combien reste-t-il, combien est-ce que",
    howMany = "combien de fois, combien d'achats, combien de transactions, combien de dépenses, combien de paiements, combien d'opérations, combien de, combien d', à quelle fréquence, nombre de, nombre d', le nombre de, quel nombre de, le nombre d'",
    spending = "dépense, dépenses, mes dépenses, dépenses totales, total dépensé, argent dépensé, frais, coûts, combien de dépenses, sorties d'argent",
    spent = "dépensé, dépensés, dépensées, j'ai dépensé, ai-je dépensé, ai je dépensé, dépenser, je dépense, dépensais, est-ce que je dépense, dépense je, on a dépensé, avons-nous dépensé, nous avons dépensé, payé, payés, j'ai payé, ai-je payé, ai je payé, payer, je paie, je paye, on a payé, " +
        "m'a coûté, m'ont coûté, a coûté, ont coûté, avait coûté, qu'est-ce que j'ai dépensé, qu'est ce que j'ai dépensé, qu'ai-je dépensé, qu'ai je dépensé, passé en, claqué, déboursé, est-ce que je paie, réglé, me coûte, me coûtent",
    income = "revenu, revenus, mes revenus, rentrées d'argent, recettes, gains, argent reçu, revenus totaux, total gagné",
    earned = "gagné, gagnés, j'ai gagné, ai-je gagné, ai je gagné, gagner, je gagne, reçu, reçus, j'ai reçu, ai-je reçu, ai je reçu, touché, j'ai touché, ai-je touché, ai je touché, encaissé, perçu, on m'a versé, est entré, rentré, on a gagné",
    purchases = "achat, achats, mes achats, combien d'achats, paiement, paiements, mes paiements, combien de paiements",
    entries = "transaction, transactions, opération, opérations, mouvement, mouvements, écriture, écritures, combien de transactions, combien d'opérations",
    doing = "acheté, achetés, achetées, j'ai acheté, ai-je acheté, ai je acheté, je suis allé, je suis allée, suis-je allé, suis-je allée, suis je allé, suis je allée, allé, allée, allés, commandé, j'ai commandé, ai-je commandé, ai je commandé, pris, j'ai pris, ai-je pris, ai je pris, " +
        "mangé, j'ai mangé, ai-je mangé, bu, j'ai bu, ai-je bu, visité, utilisé, ai-je utilisé, je vais, est-ce que je vais, acheter",

    average = "moyenne, en moyenne, moyen, moyenne de, la moyenne de, la moyenne, dépense moyenne, d'habitude, moyennes, moyens, habituellement, généralement, en général",
    perDay = "par jour, quotidien, quotidienne, quotidiennes, quotidiens, quotidiennement, chaque jour, tous les jours, journalier, journalière, journalières, à la journée",
    perWeek = "par semaine, hebdomadaire, hebdomadaires, chaque semaine, toutes les semaines, à la semaine",
    perMonth = "par mois, mensuel, mensuelle, mensuelles, mensuels, mensuellement, chaque mois, tous les mois, au mois",
    perYear = "par an, annuel, annuelle, annuelles, annuels, annuellement, chaque année, tous les ans, par année, à l'année",
    perEntry = "par achat, par transaction, par paiement, par visite, à chaque fois, chaque fois, par fois, par dépense, par opération, achat moyen, à chaque achat, chaque achat, par commande",
    biggest = "plus grosse, plus gros, plus grande, plus grand, plus élevée, plus élevé, plus élevées, plus chère, plus cher, la plus grosse, le plus gros, la plus grande, le plus grand, la plus élevée, le plus élevé, la plus chère, le plus cher, plus importante, plus important, " +
        "la plus importante, le plus important, maximum, maximale, le maximum que j'ai dépensé, le plus que j'ai dépensé, le plus que j'aie dépensé, coûteux, coûteuse, plus coûteux, plus coûteuse, le plus coûteux, la plus coûteuse",

    balance = "solde, soldes, ai-je, ai je, j'ai, est-ce que j'ai, y a-t-il, y a t il, il y a, avons-nous, on a, nous avons, je possède, mon solde, solde actuel, solde total, ai-je d'argent, ai-je en tout, qu'y a-t-il, se trouve, d'argent ai-je, j'ai d'argent, j'ai comme argent, y a t-il",
    left = "que reste-t-il, que me reste-t-il, qu'est-ce qu'il me reste, qu'est-ce qu'il reste, reste, restent, il me reste, me reste-t-il, me reste t il, reste-t-il, reste t il, il reste, me reste, restant, restante, combien il me reste, combien me reste-t-il, combien me reste t il, combien reste-t-il, il nous reste, nous reste-t-il, encore dépenser, puis-je encore dépenser, puis je encore dépenser, " +
        "je peux encore dépenser, est-ce que je peux encore dépenser, est-ce que je peux dépenser, je peux dépenser, puis-je dépenser, disponible, disponibles, encore disponible, à dépenser, reste à dépenser, me reste-t-il à dépenser, il me reste à dépenser, on peut encore dépenser, ai-je encore, j'ai encore",
    budget = "budget, budgets, enveloppe",
    owesMe = "me doit, me doivent, me doit-il, me doit-elle, me doit il, me doit elle, me doit encore, doit me rendre, doit me rembourser, me doit-il encore, me devait",
    iOwe = "je dois, dois-je, dois je, je dois à, dois-je à, est-ce que je dois, est-ce que je dois à, je dois encore, dois-je encore, je dois rendre à, je dois rembourser à, on doit à, nous devons à",

    compare = "comparer, compare, comparez, compare-moi, comparaison, comparé à, comparé au, comparée à, comparées à, comparés à, par rapport à, par rapport au, par rapport aux, plus que, moins que, plus qu'en, moins qu'en, plus qu'au, moins qu'au, davantage que, " +
        "contre, versus, vs, différence entre, la différence entre, différence, que, qu', qu'en, plus, moins, davantage, à côté de, face à",
    periodBefore = "le précédent, la précédente, le mois d'avant, la semaine d'avant, l'année d'avant, celui d'avant, celle d'avant, la période précédente",

    periods = mapOf(
        NamedPeriod.THIS_WEEK to "cette semaine, la semaine en cours, semaine en cours, la semaine actuelle, cette semaine-ci",
        NamedPeriod.LAST_WEEK to "la semaine dernière, semaine dernière, la semaine passée, semaine passée, la dernière semaine, la semaine précédente, semaine précédente",
        NamedPeriod.WEEK_BEFORE_LAST to "la semaine d'avant la semaine dernière, l'avant-dernière semaine, il y a deux semaines",
        NamedPeriod.THIS_MONTH to "ce mois-ci, ce mois ci, ce mois, le mois en cours, mois en cours, le mois actuel, mois actuel, le mois courant, jusqu'à la fin du mois, d'ici la fin du mois",
        NamedPeriod.LAST_MONTH to "le mois dernier, mois dernier, le mois passé, mois passé, le dernier mois, le mois précédent, mois précédent, dernier mois",
        NamedPeriod.MONTH_BEFORE_LAST to "l'avant-dernier mois, avant-dernier mois, il y a deux mois",
        NamedPeriod.THIS_YEAR to "cette année, l'année en cours, année en cours, l'année actuelle, cette année-ci",
        NamedPeriod.LAST_YEAR to "l'année dernière, l'an dernier, année dernière, an dernier, l'année passée, l'an passé, la dernière année, l'année précédente, année précédente, année passée",
        NamedPeriod.YEAR_BEFORE_LAST to "il y a deux ans, l'avant-dernière année"
    ),
    periodsUntilToday = mapOf(
        NamedPeriod.THIS_MONTH to "depuis le début du mois, depuis début du mois",
        NamedPeriod.THIS_YEAR to "depuis le début de l'année, depuis le début de cette année"
    ),
    allTime = "de tous les temps, depuis toujours, depuis le début, au total depuis le début, jamais, de ma vie",
    beforeLast = "derniers, dernières, les derniers, les dernières, ces derniers, ces dernières, ces, au cours des",
    afterLast = "derniers, dernières, passés, passées, écoulés, écoulées",
    dayUnits = "jour, jours",
    weekUnits = "semaine, semaines",
    monthUnits = "mois",
    yearUnits = "an, ans, années",
    beforeSince = "depuis, depuis le, depuis début, depuis le début de, depuis le mois de, dès, à partir de, à partir du, à compter de, à compter du, depuis la",
    untilNow = "jusqu'à maintenant, jusqu'à aujourd'hui, jusqu'ici, à ce jour, jusqu'à présent, jusqu'à ce jour",
    beforeRange = "de, du, d', entre, entre le, entre la, depuis",
    rangeJoins = "à, au, jusqu'à, jusqu'au, jusqu'en, -, –",
    rangeAnds = "et, et le",
    beforePeriod = "le mois de, le mois d', mois de, mois d', l'année, année, toute l'année, tout le mois de, au mois de, au mois d', au cours de l'année, l'an",

    beforeWallet = "avec, avec ma, avec mon, avec la, avec le, avec ma carte, avec la carte, par, par carte, en utilisant, depuis mon, depuis ma, carte, ma carte, la carte, sur ma carte, sur la carte, sur mon compte, sur le compte, compte, mon compte, le compte, de mon compte, du compte, " +
        "portefeuille, mon portefeuille, le portefeuille, dans mon portefeuille, dans le portefeuille, dans mon compte, sur mon, sur ma, dans mon, dans ma, via, en",
    labels = "catégorie, la catégorie, étiquette, l'étiquette, dans la catégorie, avec l'étiquette, tag, le tag",
    others = "coûte, coûtent, combien coûte, combien coûtent, combien vaut, vaut, coûtera",
    fillers = "je, j', me, m', moi, mon, ma, mes, nous, notre, nos, on, le, la, l', les, un, une, des, du, de, d', en, au, aux, à, dans, sur, pour, chez, avec, par, ai, as, a, ont, avons, est, sont, était, étaient, été, a été, ont été, est-ce que, est ce que, qu'est-ce que, quel, quelle, quels, quelles, " +
        "quel est, quelle est, quels sont, quelles sont, quel était, quelle était, quel a été, quelle a été, quelles ont été, quels ont été, c'est quoi, quoi, dis-moi, dis moi, donne-moi, donne moi, montre-moi, montre moi, montre, affiche, je veux savoir, je voudrais savoir, j'aimerais savoir, peux-tu me dire, peux tu me dire, pouvez-vous me dire, " +
        "s'il te plaît, s'il te plait, s'il vous plaît, s'il vous plait, stp, svp, bonjour, salut, calcule, calculer, savoir, au total, en tout, total, argent, d'argent, l'argent, maintenant, actuellement, actuel, actuelle, en ce moment, pour l'instant, déjà, à peu près, environ, exactement, " +
        "seulement, uniquement, tout, toute, tous, toutes, toutes mes, tous mes, pendant, durant, au cours de, au cours du, lors de, choses, trucs, eue, eus, eues, fait, faits, faites, j'ai fait, ai-je fait, ai je fait, effectué, effectués, ai-je effectué, encore, que j'ai, que j'ai fait, il, t, y, " +
        "sur tous mes comptes, sur tous les comptes, dans tous mes portefeuilles, dans tous les portefeuilles, tous mes comptes, tous mes portefeuilles, montant, le montant, faite, eu, ai-je eu, j'ai eu, ce que, ce que j'ai, en ce qui concerne, personnellement",
    ands = "et, ou, &, +, ainsi que, ni",
    unsupported = "frère, sœur, soeur, mère, maman, père, papa, fils, fille, parents, patron, copain, copine, voisin, augmente, augmentent, diminue, diminuent, dépenserai, vais dépenser, je vais dépenser, vais-je dépenser, vais-je, payerai, paierai, devrais, devrai, prochain, prochaine, prochains, prochaines, suivant, suivante, pourquoi, qui, à qui, où, quand, sans, sans compter, sauf, excepté, hors, hormis, à part, " +
        "ne, n'ai, n'ai-je, n'a, n'est, n'avons, pas, week-end, weekend, week end, week-ends, weekends, en semaine, trimestre, trimestres, trimestriel, semestre, quinzaine, moitié, décennie, les lundis, lundis, mardis, mercredis, jeudis, vendredis, samedis, dimanches, matins, soirs, nuit, la nuit, chaque, " +
        "plus petite, plus petit, moins chère, moins cher, minimum, minimale, plus bas, plus basse, deuxième, seconde, second, troisième, top, catégories, quelle catégorie, dans quelle catégorie, le plus dépensé, dépensé le plus, je dépense le plus, le plus d'argent, pourcentage, pour cent, %, proportion, " +
        "tendance, prévision, prévisions, prévu, prévue, économisé, économies, économiser, épargne, épargné, mis de côté, intérêt, intérêts, impôt, impôts, taxe, taxes, taux, taux de change, prix, valeur, patrimoine, plafond, limite, transféré, transfert, transferts, virement, virements, viré, prêté, " +
        "emprunté, dette, dettes, prêt, prêts, emprunt, remboursé, remboursement, remboursements, avant, avant le, après, après le, jusqu'à, noël, pâques, vacances, nouvel an, anniversaire, été dernier, l'été, hiver, printemps, automne, ramadan, " +
        "jour, jours, semaine, semaines, mois, an, ans, année, années, heure, heures, minutes, même, mêmes, premier, première, début, fin, milieu, " +
        "ajoute, ajouter, supprime, supprimer, crée, créer, mets, change, changer, modifie, modifier, nouveau, nouvelle, rappelle, rappelle-moi, ouvre, ouvrir, exporte, exporter, importer, météo, temps, quelqu'un, gens, objectif, objectifs, me permettre, actions, bitcoin, " +
        "qu'est-ce que j'ai acheté, qu'ai-je acheté, ce, cet, cette, ces, dernier, dernière, derniers, dernières, dernière fois, récent, récents, récentes, récemment, combien de temps, comment, si, assez, trop, dépassé, dépasser, carte, cartes, compte, comptes, portefeuille, portefeuilles, " +
        "impayé, en retard, récurrent, abonnement, son, sa, ses, leur, leurs, elle, ils, elles, tu, vous, ton, ta, tes, votre, ami, amis, femme, mari, pourboire, pourboires, kilo, kilos, litre, litres, personne, par personne, sert",
    nameEndings = "s, x, es",
    elisions = "d', l', j', qu', m', s', c', t'",
    textPrefixes = "d', l'"
)
