package com.youssefsolh.personalwallet.domain.sentence.words

import com.youssefsolh.personalwallet.domain.sentence.SentenceWords

/** Portuguese of Brazil and of Portugal. */
internal val portugueseWords = SentenceWords(
    daysAgo = mapOf(
        0 to "hoje, esta manhã, hoje de manhã, hoje à tarde, hoje à noite, esta tarde, esta noite",
        1 to "ontem, ontem à noite, ontem de manhã, ontem à tarde, ontem de noite, ontem de tarde, noite passada",
        2 to "anteontem, antes de ontem"
    ),
    weekdays = listOf(
        "segunda-feira, segunda feira, 2a feira", "terça-feira, terça feira, terça", "quarta-feira, quarta feira", "quinta-feira, quinta feira", "sexta-feira, sexta feira, sexta",
        "sábado", "domingo"
    ),
    unclearWeekdays = listOf("segunda", "", "quarta", "quinta", "", "", ""),
    beforeDay = "na, no, na última, no último, nesta, neste, nessa, nesse, última, último, desta, da, do, dia, à, ao, aos, em",
    afterDay = "passada, passado, de manhã, à noite, à tarde, de noite, de tarde, última",
    tomorrow = "amanhã, depois de amanhã, amanhã de manhã",
    beforeNext = "próxima, próximo, na próxima, no próximo",
    afterNext = "que vem, próxima, próximo",
    months = listOf(
        "janeiro, jan", "fevereiro, fev", "março", "abril, abr", "maio", "junho, jun", "julho, jul", "agosto, ago",
        "setembro, set", "outubro, out", "novembro, nov", "dezembro, dez"
    ),
    beforeDayNumber = "dia, no dia, do dia",
    afterDayNumber = "º, °",
    betweenDayAndMonth = "de, do",
    beforeAgo = "há, faz, há uns",
    dayWords = "dia, dias",
    weekWords = "semana, semanas",

    numbers = "meio milhão=500000, um=1, uma=1, dois=2, duas=2, três=3, quatro=4, cinco=5, seis=6, sete=7, oito=8, nove=9, dez=10, onze=11, doze=12, treze=13, catorze=14, quatorze=14, " +
        "quinze=15, dezesseis=16, dezasseis=16, dezessete=17, dezassete=17, dezoito=18, dezenove=19, dezanove=19, vinte=20, trinta=30, quarenta=40, cinquenta=50, " +
        "sessenta=60, setenta=70, oitenta=80, noventa=90, cem=100, cento=100, duzentos=200, duzentas=200, trezentos=300, trezentas=300, quatrocentos=400, " +
        "quatrocentas=400, quinhentos=500, quinhentas=500, seiscentos=600, seiscentas=600, setecentos=700, setecentas=700, oitocentos=800, oitocentas=800, " +
        "novecentos=900, novecentas=900, mil=1000, k=1000, milhão=1000000, milhões=1000000",
    articles = "um, uma",
    numberJoins = "e",
    fractionsAfter = "e meio=0.5, e meia=0.5",
    pointWords = "vírgula, ponto",
    decimalJoins = "e, com",
    pairsAreDecimals = true,

    currencies = mapOf(
        "real" to "real, reais, conto, contos, pila, pilas, pau, paus",
        "euro" to "euro, euros",
        "dollar" to "dólar, dólares",
        "kwanza" to "kwanza, kwanzas",
        "metical" to "metical, meticais",
        "escudo" to "escudo, escudos",
        "pound" to "libra, libras",
        "peso" to "peso, pesos",
        "franc" to "franco, francos",
        "crown" to "coroas",
        "dirham" to "dirham, dirhams, dirrãs",
        "ringgit" to "ringgit, ringgits",
        "rupee" to "rupia, rupias, rúpias, rúpia",
        "yuan" to "yuan, yuans",
        "ruble" to "rublo, rublos",
        "lira" to "lira, liras",
        "dinar" to "dinar, dinares",
        "yen" to "iene, ienes"
    ),
    currenciesWithCountry = mapOf("crown" to "coroa", "won" to "won, wons"),
    countries = mapOf(
        "MYR" to "malaios, malaio",
        "THB" to "tailandeses, tailandês",
        "JPY" to "japoneses, japonês",
        "PLN" to "poloneses, polonês, polacos",
        "CNY" to "chineses, chinês",
        "KRW" to "coreanos, coreano",
        "RUB" to "russos, russo",
        "INR" to "indianas, indiana",
        "SGD" to "de singapura, de cingapura",
        "TRY" to "turcas",
        "HUF" to "húngaros",
        "HKD" to "de hong kong",
        "NZD" to "neozelandeses",
        "USD" to "americanos, americano, dos eua",
        "CAD" to "canadenses, canadense, canadianos, canadiano",
        "AUD" to "australianos, australiano",
        "GBP" to "esterlinas, esterlina",
        "ARS" to "argentinos, argentino",
        "CLP" to "chilenos, chileno",
        "MXN" to "mexicanos, mexicano",
        "UYU" to "uruguaios, uruguaio",
        "COP" to "colombianos, colombiano",
        "CHF" to "suíços, suíço",
        "CVE" to "cabo-verdianos, cabo verdianos",
        "SEK" to "suecas, sueca",
        "NOK" to "norueguesas, norueguesa",
        "DKK" to "dinamarquesas, dinamarquesa",
        "CZK" to "checas, checa, tchecas",
        "MAD" to "marroquinos"
    ),
    smallCoins = "centavo, centavos, cêntimo, cêntimos, cent, cents, cts",

    countedThings = "canetas, rosas, pratos, rolo, rolos, pote, potes, pilhas, velas, comprimidos, folhas, aulas, barras, kg, quilo, quilos, kilo, kilos, quilograma, quilogramas, g, gr, grama, gramas, l, litro, litros, ml, km, quilómetros, quilômetros, m, cm, metro, metros, " +
        "x, por cento, unidades, unidade, un, peça, peças, pacote, pacotes, caixa, caixas, garrafa, garrafas, lata, latas, xícara, xícaras, chávena, chávenas, sacola, sacolas, " +
        "saco, sacos, dúzia, dúzias, pessoas, pessoa, amigos, crianças, adultos, ingressos, ingresso, bilhetes, bilhete, passagens, noites, noite, hora, horas, h, hs, hrs, " +
        "minutos, minuto, min, dias, dia, semanas, semana, meses, mês, anos, ano, vezes, vez, parcelas, gb, mb, kwh, fatias, " +
        "cafés, cervejas, pastéis, ovos, maçãs, pizzas, livros, pães, camisetas",
    numberedThings = "número, nº, n°, capítulo, temporada, episódio, tamanho, nível, versão, volume, página",
    sometimesNumbered = "pedido, fatura, portão, andar, plataforma, classe, série, rodovia, semana, parte, saída, terminal, ônibus, autocarro, linha, rota, elétrico, bonde, trem, comboio, metrô, metro, quarto, assento, voo, mesa, apartamento, apto, sala, prédio, casa, zona, top",
    pluralEnding = "s",
    beforeTime = "às, até às, até as, pelas, as",
    afterTime = "am, pm, da manhã, da tarde, da noite, em ponto",
    totals = "total, no total, ao todo, total de, um total de, deu total de, =",

    beforeWallet = "com, com o, com a, com meu, com minha, com o meu, com a minha, pago com, pago em, pago no, pago pelo, paguei com, paguei no, paguei em, pagando com, de, do, da, " +
        "do meu, da minha, pelo, pela, por, no, na, em, usando, usando o, usando a, via, conta, da conta, com a conta, pela conta, para, ao, no meu, na minha",
    afterWallet = "",
    walletKinds = listOf(
        "dinheiro, dinheiro vivo, em espécie, espécie, numerário, cash", "cartão, cartão de crédito, cartão de débito, crédito, débito, card", "banco, conta bancária, conta corrente, bank", "pix"
    ),

    beforeAmount = "estava, estavam, estava por, por, por só, a, de, em, me custou, custou, custaram, custa, custam, paguei, gastei, pagamos, gastamos, foi, foram, deu, era, eram, são, saiu, saiu por, ficou, ficou em, " +
        "ficou por, uns, umas, cerca de, quase, só, apenas, preço, valor, quantia, e paguei, e gastei, que custou, um total de, total, no total, ao todo, total de, -, –, —, :, =, +, ~",
    afterAmount = "no total, ao todo, total, só, apenas, cada, mais ou menos, aproximadamente, /-",
    more = "mais gorjeta, mais a gorjeta, e gorjeta, e a gorjeta, mais entrega, mais a entrega, mais frete, mais o frete, mais taxa, mais iva, mais, e pouco, e picos, e tal",
    tips = "gorjeta, gorjetas, caixinha",
    beforeUnpaid = "em vez de, ao invés de, em lugar de, no lugar de",
    sharedBy = "para, pra",
    forOne = "cada, cada um, cada uma, por pessoa, por cabeça, por unidade, a unidade, o quilo, por quilo, a peça, por hora, a hora, o litro, o metro",
    beforePrice = "a",
    beforeForOne = "cada um a, cada uma a, cada um por, preço unitário, cada um, cada uma",
    handedOver = "dei, entreguei, paguei com, paguei com uma nota de, com uma nota de, com nota de, com uma de, pago com uma nota de",
    change = "troco, de troco, me devolveu, me devolveram",
    percent = "por cento",
    settling = "desconto, cupom, cupão, menos, abatimento, vale",
    between = "entre",
    or = "ou, talvez, ou talvez, a, até",
    nameJoins = "e, ou",
    spending = "paguei, gastei, comprei, pagamos, gastamos, compramos, pagar, comprar, gasto, compra, pedi, custou, custaram, encomendei",
    income = "outras receitas, ganhei, ganho, reembolso, restituição, devolução, renda, rendimento, rendimentos, receita, me pagaram, me pagou, " +
        "pagaram-me, pagou-me, me deram, me deu, deram-me, deu-me, vendi, venda de, me transferiu, caiu o salário, cashback, dividendos",
    severalWages = "salários, ordenados, pensões, aposentadorias, mesadas",
    besideWages = "mensal, semanal, anual, empresa, trabalho, escritório, primeiro, primeira, novo, mês, ano, natal, natalino, projeto, adiantamento, líquido, bruto, banco, caiu, fim, este, 13º, extra",
    wages = "trabalho autônomo, freela, salário, ordenado, bônus, bónus, décimo terceiro, aposentadoria, pensão, mesada, vencimento",
    received = "recebi, recebido, recebemos",
    transfer = "transferi, transferência, transferir, movi, saquei, saque, levantei, levantamento, depositei, depósito na, depósito em, passei para, guardei",
    sending = "enviei, mandei, pus, coloquei, botei, passei, transferi",
    toWallet = "para, para a, para o, para minha, para meu, pra, pro, na, no, à, ao, na minha, no meu, para a conta, na conta",
    payable = "taxa, taxa de, tarifa, tarifa de, comissão, comissão de, taxa da, custo da",
    debt = "emprestei, emprestado, peguei emprestado, pedi emprestado, me emprestou, emprestou-me, me deve, deve, devo, dívida, devolvi, me devolveu, deve-me",
    beginnings = "agora, agora mesmo, agora há pouco, eu, hoje, paguei, gastei, comprei, pagamos, gastamos, compramos, pedi, recebi, ganhei, e, por, em, no, na, nos, nas, a, à, ao, de, do, da, dos, das, para, pra, pro, com, " +
        "meu, minha, foi, foram, adicionar, adiciona, adicione, anota, anotar, registrar, gasto, gasto de, gasto com, gastos com, pago, pagamento, pagamento de, pagamento do, pagamento da, compra, compra de, " +
        "novo gasto, nova despesa, despesa, despesa de, por favor, também, depois, usando, pelo, pela, mais, é, ou",
    endings = "agora, agora mesmo, agora há pouco, por, em, no, na, nos, nas, a, à, ao, o, os, as, de, do, da, dos, das, para, pra, com, e, um, uma, uns, meu, minha, foi, foram, me custou, custou, custaram, custa, deu, saiu, ficou, ficou em, saiu por, " +
        "paguei, gastei, que custou, que me custou, só, quase, apenas, pelo, pela, usando, por favor, que, mais, pago, e paguei, e gastei, era, ou, cerca de"
)
