package com.youssefsolh.personalwallet.domain.question.words

import com.youssefsolh.personalwallet.domain.question.NamedPeriod
import com.youssefsolh.personalwallet.domain.question.QuestionWords

/** Portuguese of Brazil, with the words of Portugal where they differ. */
internal val portugueseQuestions = QuestionWords(
    howMuch = "quanto está, quanto que está, quanto foi embora, quanto, quanto dinheiro, quanto é, quanto é que, qual é o total, quanto foi, quanto foram, quanto deu, quanto que, quanto eu, o que gastei, o que eu gastei, o que paguei, o que eu paguei, qual o total de, qual é o total de, qual foi o total de, qual o total, qual foi o total, total de, o total de, total, " +
        "soma de, a soma de, soma dos, soma das, valor total, valor total de, montante total, quanto me resta, quanto sobrou, quanto resta, quanto ainda, quanto sobra, quanto falta",
    howMany = "quantos, quantas, quantas vezes, com que frequência, número de, o número de, quantidade de, quantas compras, quantos gastos, quantas transações, quantos pagamentos, quantas despesas, quantos lançamentos",
    spending = "gasto, gastos, meus gastos, gasto total, gastos totais, despesa, despesas, minhas despesas, total gasto, dinheiro gasto, valor gasto, custos, saídas, o que gastei, quantos gastos, quantas despesas",
    spent = "quanto foi embora, a gente gastou, a gente pagou, gastei, gastamos, gastámos, gastar, eu gasto, tenho gasto, tenho gastado, já gastei, paguei, pagamos, pagámos, pagar, eu pago, custou, me custou, custaram, me custaram, foi gasto, foi embora, foi com, foi em, foi pago, desembolsei, o que eu gastei, o que paguei, o que eu paguei, costumo gastar, gastava, torrei",
    income = "receita, receitas, renda, rendimento, rendimentos, ganhos, entradas, minha renda, minhas receitas, total recebido, dinheiro recebido, total ganho",
    earned = "ganhei, ganhamos, ganho, eu ganho, recebi, recebemos, eu recebo, recebo, recebido, tenho recebido, entrou, me pagaram, faturei, caiu na conta, ganhar, receber",
    purchases = "compra, compras, minhas compras, quantas compras, compras fiz, compras eu fiz, pagamento, pagamentos, quantos pagamentos, pagamentos fiz, pagamentos eu fiz",
    entries = "transação, transações, lançamento, lançamentos, movimentação, movimentações, movimento, movimentos, registro, registros, operação, operações, quantas transações, quantos lançamentos",
    doing = "comprei, compramos, comprar, fui, fui ao, fui à, fui no, fui na, fomos, ir, vou, vou ao, vou à, visitei, pedi, pedimos, tomei, comi, bebi, usei, utilizei, jantei, almocei, andei, peguei",

    average = "média, em média, na média, a média, média de, a média de, médio, média dos, média das, normalmente, geralmente, costumo gastar",
    perDay = "por dia, ao dia, diário, diária, diários, diárias, diariamente, a cada dia, todo dia, todos os dias, cada dia",
    perWeek = "por semana, à semana, semanal, semanais, semanalmente, a cada semana, toda semana, todas as semanas, cada semana",
    perMonth = "por mês, ao mês, mensal, mensais, mensalmente, a cada mês, todo mês, todos os meses, cada mês",
    perYear = "por ano, ao ano, anual, anuais, anualmente, a cada ano, todo ano, todos os anos, cada ano",
    perEntry = "por compra, por transação, por pagamento, por visita, cada vez, por vez, a cada vez, por gasto, por lançamento, a cada compra, cada compra, compra média, por pedido, toda vez",
    biggest = "maior, mais caro, mais cara, mais alto, mais alta, maior compra, minha maior compra, a maior compra, compra mais cara, a compra mais cara, minha compra mais cara, o mais caro, a mais cara, mais elevado, mais elevada, máximo, máxima, o máximo que gastei, " +
        "o máximo que já gastei, o maior valor que gastei, maior valor, o mais alto, a mais alta, a maior, o maior, coisa mais cara que comprei, a coisa mais cara que comprei, a coisa mais cara que já comprei, mais caras",

    balance = "saldo, saldos, tenho, eu tenho, temos, há, tem, tem em, tem na, tem no, há em, há na, há no, meu saldo, saldo atual, saldo total, possuo, tenho ao todo, tenho no total, dinheiro tenho, dinheiro eu tenho, dinheiro tem, está em",
    left = "resta, restam, me resta, me restam, quanto me resta, quanto sobrou, quanto resta, quanto sobra, sobra, sobrou, sobraram, restante, falta para gastar, disponível, ainda posso gastar, posso gastar, posso ainda gastar, eu ainda posso gastar, eu posso gastar, ainda tenho, eu ainda tenho, ainda resta, ainda me resta, " +
        "tenho disponível, ainda dá para gastar, dá para gastar, dá pra gastar, ainda dá pra gastar, tenho para gastar, tenho pra gastar, sobrando, ainda sobra, quanto ainda, ainda podemos gastar, podemos gastar, para gastar, pra gastar, mais posso gastar",
    budget = "orçamento, orçamentos, orçado",
    owesMe = "me deve, me devem, me deve ainda, ainda me deve, está me devendo, tá me devendo, deve me pagar, deve a mim, deve-me, tem que me pagar, precisa me pagar, deve para mim, deve pra mim",
    iOwe = "devo, eu devo, devo a, devo ao, devo à, devo para, devo pra, eu devo a, eu devo ao, eu devo à, eu devo para, eu devo pra, estou devendo, estou devendo a, estou devendo para, estou devendo ao, tenho que pagar a, tenho que devolver a, ainda devo",

    compare = "comparar, compare, compara, comparação, comparado com, comparado a, comparado ao, comparada com, comparados com, em comparação com, em comparação ao, em comparação a, mais do que, menos do que, mais que, menos que, versus, vs, contra, do que, do que em, diferença entre, " +
        "a diferença entre, diferença, em relação a, em relação ao, em relação à, mais, menos, frente a, que em, que no",
    periodBefore = "que no passado, que na passada, do que no passado, do que na passada, o anterior, a anterior, o mês antes desse, o período anterior, o mês de antes, o ano de antes, a semana de antes",

    periods = mapOf(
        NamedPeriod.THIS_WEEK to "esta semana, essa semana, nesta semana, nessa semana, a semana atual, semana atual, na semana atual, desta semana, dessa semana",
        NamedPeriod.LAST_WEEK to "a semana passada, semana passada, na semana passada, da semana passada, a última semana, última semana, na última semana, da última semana, a semana anterior, semana anterior, na semana anterior, da semana anterior",
        NamedPeriod.WEEK_BEFORE_LAST to "a semana retrasada, semana retrasada, na semana retrasada, da semana retrasada",
        NamedPeriod.THIS_MONTH to "este mês, esse mês, neste mês, nesse mês, o mês atual, mês atual, no mês atual, deste mês, desse mês, do mês atual, mês corrente, até o fim do mês, até o final do mês, este mes",
        NamedPeriod.LAST_MONTH to "o mês passado, mês passado, no mês passado, do mês passado, o último mês, último mês, no último mês, do último mês, o mês anterior, mês anterior, no mês anterior, do mês anterior",
        NamedPeriod.MONTH_BEFORE_LAST to "o mês retrasado, mês retrasado, no mês retrasado, do mês retrasado, há dois meses",
        NamedPeriod.THIS_YEAR to "este ano, esse ano, neste ano, nesse ano, o ano atual, ano atual, no ano atual, deste ano, desse ano, do ano atual, ano corrente",
        NamedPeriod.LAST_YEAR to "o ano passado, ano passado, no ano passado, do ano passado, o último ano, último ano, no último ano, do último ano, o ano anterior, ano anterior, no ano anterior, do ano anterior",
        NamedPeriod.YEAR_BEFORE_LAST to "o ano retrasado, ano retrasado, no ano retrasado, do ano retrasado, há dois anos"
    ),
    periodsUntilToday = mapOf(
        NamedPeriod.THIS_MONTH to "desde o início do mês, desde o começo do mês",
        NamedPeriod.THIS_YEAR to "desde o início do ano, desde o começo do ano"
    ),
    allTime = "de todos os tempos, desde sempre, desde o início, desde o começo, desde que comecei, em toda a minha vida, na vida, de sempre",
    beforeLast = "últimos, últimas, os últimos, as últimas, nos últimos, nas últimas, dos últimos, das últimas, passados, nestes últimos",
    afterLast = "passados, passadas",
    dayUnits = "dia, dias",
    weekUnits = "semana, semanas",
    monthUnits = "mês, meses",
    yearUnits = "ano, anos",
    beforeSince = "desde, desde o, desde a, desde o início de, desde o começo de, a partir de, a partir do, desde o mês de, desde o dia",
    afterSince = "em diante, para cá, pra cá",
    untilNow = "até agora, até hoje, até o momento, até este momento, até aqui, até a data",
    beforeRange = "de, do, da, desde, entre, entre o, entre os, entre o dia",
    rangeJoins = "a, ao, até, até o, até ao, -, –, até o dia",
    rangeAnds = "e, e o",
    beforePeriod = "o mês de, mês de, no mês de, do mês de, o ano de, o ano, ano de, no ano de, em todo o ano de, ano, todo o mês de",

    beforeWallet = "com, com o, com a, com meu, com minha, com o meu, com a minha, com meu cartão, com o cartão, usando, usando o, usando a, no cartão, no meu cartão, do cartão, do meu cartão, cartão, meu cartão, o cartão, conta, a conta, minha conta, na conta, na minha conta, da conta, da minha conta, " +
        "carteira, minha carteira, na carteira, na minha carteira, da carteira, pelo, pela, no, na, no meu, na minha, através do, através da, via, em",
    labels = "categoria, a categoria, etiqueta, a etiqueta, tag, a tag, na categoria, com a etiqueta, com a tag, da categoria",
    others = "custa, custam, quanto custa, quanto custam, quanto vale, vale, custará, custaria, quanto é o, quanto é a, quanto é um, quanto é uma, quanto são",
    fillers = "eu, me, mim, meu, minha, meus, minhas, nós, nosso, nossa, nossos, nossas, a gente, o, a, os, as, um, uma, em, no, na, nos, nas, num, numa, de, do, da, dos, das, por, pelo, pela, para, pra, pro, com, ao, à, aos, às, que, qual, quais, qual é, qual é o, qual é a, quais é, é o meu, é a minha, foi, foram, são, era, eram, sido, " +
        "por favor, pfv, oi, olá, me diga, me diz, diga, me fala, me mostre, me mostra, mostre, mostra, quero saber, gostaria de saber, queria saber, pode me dizer, você pode me dizer, calcule, calcula, sabe, saber, ver, ao todo, no total, total, dinheiro, grana, agora, " +
        "neste momento, no momento, atualmente, atual, hoje em dia, por enquanto, já, mais ou menos, aproximadamente, exatamente, realmente, só, somente, apenas, tudo, todo, todos, toda, todas, todos os meus, todas as minhas, durante, dentro de, coisas, algo, fiz, eu fiz, fizemos, " +
        "tive, eu tive, ainda, sobre, em geral, em todas as contas, em todas as minhas contas, em todas as carteiras, em todas as minhas carteiras, todas as contas, todas as carteiras, valor, o valor, montante, realizei, efetuei, isso tudo, então, lá",
    ands = "e, ou, &, +, assim como, bem como, além de, nem",
    unsupported = "irmão, irmã, mãe, pai, filho, filha, filhos, pais, chefe, namorado, namorada, vizinho, aumentando, diminuindo, subindo, vou gastar, gastarei, pagarei, vou pagar, vou ganhar, gastaria, deveria, próximo, próxima, próximos, próximas, seguinte, que vem, por que, porque, por quê, quem, a quem, onde, aonde, quando, sem, sem contar, exceto, salvo, menos o, menos a, tirando, fora, excluindo, à exceção de, a não ser, " +
        "não, nunca, nenhum, nenhuma, fim de semana, fins de semana, final de semana, finais de semana, durante a semana, trimestre, trimestres, trimestral, semestre, quinzena, metade, década, às segundas, às sextas, aos sábados, aos domingos, segundas, terças, quartas, quintas, sextas, sábados, domingos, " +
        "manhãs, noites, cada, menor, mais barato, mais barata, mais baixo, mais baixa, mínimo, mínima, segundo maior, segunda maior, segundo, terceiro, terceira, top, categorias, qual categoria, em qual categoria, com o que, em que, no que, com que, com o que gasto, com o que gastei, porcentagem, percentual, por cento, %, proporção, " +
        "tendência, previsão, previsto, economizei, economizado, economia, economias, poupei, poupança, poupar, economizar, guardei, juros, imposto, impostos, taxa, taxa de câmbio, câmbio, cotação, preço, preços, patrimônio, limite, limite de crédito, " +
        "transferi, transferência, transferências, movi, emprestei, emprestado, peguei emprestado, dívida, dívidas, empréstimo, empréstimos, reembolso, reembolsos, antes de, antes do, antes da, depois de, depois do, após, até, natal, páscoa, férias, carnaval, ano novo, aniversário, verão, inverno, primavera, outono, feriado, ramadã, " +
        "dia, dias, semana, semanas, mês, meses, ano, anos, hora, horas, minutos, mesmo, mesma, mesmo mês, habitual, primeiro, primeira, começo, início, fim, final, meados, meio, " +
        "adicione, adicionar, adiciona, apague, apagar, exclua, excluir, crie, criar, coloque, mude, mudar, altere, alterar, edite, editar, novo, nova, lembre, me lembre, abra, abrir, exporte, exportar, importar, clima, tempo, alguém, pessoas, meta, metas, bancar, ações, bitcoin, " +
        "o que comprei, o que eu comprei, este, esta, estes, estas, esse, essa, isso, isto, aquele, último, última, últimos, últimas, última vez, recente, recentes, recentemente, ultimamente, quanto tempo, como, se, suficiente, demais, passei do, estourei, ultrapassei, cartão, cartões, conta, contas, carteira, carteiras, " +
        "vencido, vencida, pendente, pendentes, recorrente, ele, ela, eles, elas, dele, dela, seu, sua, você, vocês, amigo, amigos, esposa, marido, gorjeta, gorjetas, quilo, quilos, litro, litros, pessoa, por pessoa",
    nameEndings = "s, es"
)
