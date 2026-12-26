package com.youssefsolh.personalwallet.domain.question.words

import com.youssefsolh.personalwallet.domain.question.NamedPeriod
import com.youssefsolh.personalwallet.domain.question.QuestionWords

/** Portuguese of Brazil, with the words of Portugal where they differ. */
internal val portugueseQuestions = QuestionWords(
    howMuch = "qto, qnto, qt, qnt, qual foi o valor, qual o valor, qual valor, de quanto, em quanto, quanto que eu, quanta grana, deu quanto, foi quanto, valor, " +
        "qto eu, cuanto, quanto dá, quanto já, quanto é que, somando quanto, valor de, quanto está, quanto que está, quanto foi embora, quanto, " +
        "quanto dinheiro, quanto é, qual é o total, quanto foi, quanto foram, quanto deu, quanto que, quanto eu, o que eu gastei, o que paguei, " +
        "o que eu paguei, qual o total de, qual é o total de, qual foi o total de, qual o total, qual foi o total, total de, o total de, total, soma de, " +
        "a soma de, soma dos, soma das, valor total, valor total de, montante total, quanto me resta, quanto sobrou, quanto resta, quanto ainda, quanto sobra, " +
        "quanto falta",
    howMany = "quantos, quantas, quantas vezes, com que frequência, número de, o número de, quantidade de, quantas compras, quantos gastos, quantas transações, " +
        "quantos pagamentos, quantas despesas, quantos lançamentos",
    spending = "gasto, gastos, meus gastos, gasto total, gastos totais, despesa, despesas, minhas despesas, total gasto, dinheiro gasto, valor gasto, custos, saídas, " +
        "o que gastei, quantos gastos, quantas despesas",
    spent = "pago, paga, pagamos, pagando, a gente paga, deixei, já deixei, deixei em, torrei, larguei, meti, botei, coloquei em, passei no, passei, saiu, " +
        "saiu do, saiu da, saiu de, saíram, foi embora com, foi embora em, foi com, foi de, foi pro, foi para, ficou, me ficou, me saiu, me custou, " +
        "nos custou, nos custaram, custou, gastou-se, foi gasto, gastado, investi, desembolsamos, consumi, dei em, a gente gasta, a gente gastou em, " +
        "tenho gastado, eu gastei, gastando, tô gastando, quanto foi embora, a gente gastou, a gente pagou, gastei, gastamos, gastámos, gastar, eu gasto, " +
        "tenho gasto, já gastei, paguei, pagámos, pagar, eu pago, custaram, me custaram, foi embora, foi em, foi pago, desembolsei, o que eu gastei, " +
        "o que paguei, o que eu paguei, costumo gastar, gastava",
    income = "receita, receitas, renda, rendimento, rendimentos, ganhos, entradas, minha renda, minhas receitas, total recebido, dinheiro recebido, total ganho",
    earned = "caiu, caiu no, caiu na, caiu de, caiu em, caíram, entrou de, entraram, pingou, pingou de, tirei de, tirei com, faturei com, me depositaram, " +
        "depositaram, recebi de, ganhei com, ganhei de, rendeu, me rendeu, me pagaram de, ganhei, ganhamos, ganho, eu ganho, recebi, recebemos, eu recebo, " +
        "recebo, recebido, tenho recebido, entrou, me pagaram, faturei, caiu na conta, ganhar, receber",
    purchases = "uma compra, uma compra de, cada compra, compra, compras, minhas compras, quantas compras, compras fiz, compras eu fiz, pagamento, pagamentos, " +
        "quantos pagamentos, pagamentos fiz, pagamentos eu fiz",
    entries = "lançamentos tem, transações tem, lançamentos fiz, transação, transações, lançamento, lançamentos, movimentação, movimentações, movimento, movimentos, " +
        "registro, registros, operação, operações, quantas transações, quantos lançamentos",
    doing = "fui em, abasteci, cortei, andei de, peguei um, passei em, estive, estive no, estive na, voltei, comprei em, comprei na, comprei no, saí, saí pra, " +
        "comprei, compramos, comprar, fui, fui ao, fui à, fui no, fui na, fomos, ir, vou, vou ao, vou à, visitei, pedi, pedimos, tomei, comi, bebi, usei, " +
        "utilizei, jantei, almocei, andei, peguei",

    average = "preço médio, preço médio de, valor médio, valor médio de, custo médio, custo médio de, costumo, em geral gasto, geralmente gasto, a média que gasto, " +
        "tirando a média, média, em média, na média, a média, média de, a média de, médio, média dos, média das, normalmente, geralmente, costumo gastar",
    perDay = "por dia, ao dia, diário, diária, diários, diárias, diariamente, a cada dia, todo dia, todos os dias, cada dia",
    perWeek = "numa semana, em uma semana, por semana, à semana, semanal, semanais, semanalmente, a cada semana, toda semana, todas as semanas, cada semana",
    perMonth = "todo santo mês, num mês, em um mês, mês a mês, por mês, ao mês, mensal, mensais, mensalmente, a cada mês, todo mês, todos os meses, cada mês",
    perYear = "por ano, ao ano, anual, anuais, anualmente, a cada ano, todo ano, todos os anos, cada ano",
    perEntry = "preço médio, preço médio de, custo médio, custo médio de, cada vez que vou, cada vez que vou no, cada vez que vou na, cada ida, por ida, cada pedido, " +
        "de uma vez, de uma vez só, de uma só vez, em cada, cada saída, por saída, cada visita, toda vez que, cada corrida, por compra, por transação, " +
        "por pagamento, por visita, cada vez, por vez, a cada vez, por gasto, por lançamento, a cada compra, cada compra, compra média, por pedido, toda vez",
    biggest = "coisa mais cara, a coisa mais cara, a coisa mais cara que paguei, coisa mais cara que paguei, maior valor que paguei, mais pesado, o maior valor, " +
        "mais salgado, mais caro que já paguei, maiores, maior, mais caro, mais cara, mais alto, mais alta, maior compra, minha maior compra, a maior compra, " +
        "compra mais cara, a compra mais cara, minha compra mais cara, o mais caro, a mais cara, mais elevado, mais elevada, máximo, máxima, " +
        "o máximo que gastei, o máximo que já gastei, o maior valor que gastei, maior valor, o mais alto, a mais alta, a maior, o maior, " +
        "coisa mais cara que comprei, a coisa mais cara que comprei, a coisa mais cara que já comprei, mais caras",

    balance = "tem de, tem quanto, tem quanto de, está no, está na, tá no, tá na, tenho de, tenho em, tenho guardado, tenho no banco, saldo do, saldo da, saldo de, " +
        "tem guardado, somando todas as contas, somando tudo, ficou no, ficou na, tenho agora, saldo, saldos, tenho, eu tenho, temos, há, tem, tem em, tem na, " +
        "tem no, há em, há na, há no, meu saldo, saldo atual, saldo total, possuo, tenho ao todo, tenho no total, dinheiro tenho, dinheiro eu tenho, " +
        "dinheiro tem, está em",
    left = "sobrou alguma coisa, sobrou algo, sobra algo, resta algo, ainda tem, dá pra gastar, ainda dá, posso gastar mais, ainda posso, me sobra, " +
        "ainda me sobra, folga, tenho ainda, sobrou, resta, restam, me resta, me restam, quanto me resta, quanto sobrou, quanto resta, quanto sobra, sobra, " +
        "sobraram, restante, falta para gastar, disponível, ainda posso gastar, posso gastar, posso ainda gastar, eu ainda posso gastar, eu posso gastar, " +
        "ainda tenho, eu ainda tenho, ainda resta, ainda me resta, tenho disponível, ainda dá para gastar, dá para gastar, ainda dá pra gastar, " +
        "tenho para gastar, tenho pra gastar, sobrando, ainda sobra, quanto ainda, ainda podemos gastar, podemos gastar, para gastar, pra gastar, " +
        "mais posso gastar",
    budget = "sem estourar o orçamento, sem passar do orçamento, sem estourar, dentro do orçamento, pelo orçamento, segundo o orçamento, do orçamento, " +
        "no orçamento, antes de estourar o orçamento, orçamento, orçamentos, orçado",
    owesMe = "ainda me deve, ainda me deve alguma coisa, me deve alguma coisa, me deve dinheiro, tá me devendo, ainda está me devendo, ainda tá me devendo, " +
        "ficou me devendo, tem que me devolver, me deve, me devem, me deve ainda, está me devendo, deve me pagar, deve a mim, deve-me, tem que me pagar, " +
        "precisa me pagar, deve para mim, deve pra mim",
    iOwe = "tô devendo quanto pro, tô devendo quanto pra, tô devendo quanto para, tô devendo quanto a, estou devendo quanto a, estou devendo quanto para, " +
        "estou devendo quanto pro, devo quanto pro, devo quanto pra, devo quanto para, devo quanto a, devo quanto ao, tô devendo pra, tô devendo para, " +
        "tô devendo a, tô devendo pro, estou devendo pra, estou devendo pro, ainda devo pra, ainda devo para, ainda devo a, ainda devo ao, fiquei devendo pra, " +
        "fiquei devendo a, tenho que pagar pra, devo pro, devo, eu devo, devo a, devo ao, devo à, devo para, devo pra, eu devo a, eu devo ao, eu devo à, " +
        "eu devo para, eu devo pra, estou devendo, estou devendo a, estou devendo para, estou devendo ao, tenho que pagar a, tenho que devolver a, ainda devo",

    compare = "gastei mais, gastei menos, gastando mais, gastando menos, foram maiores que os de, foram maiores que, foram menores que, foram menores que os de, " +
        "foi maior que, foi menor que, maiores que, menores que, maior que o, que os de, do que os de, fazendo a comparação, comparar com, comparando com, " +
        "em comparação, contra o, mais grana que, comparar, compare, compara, comparação, comparado com, comparado a, comparado ao, comparada com, " +
        "comparados com, em comparação com, em comparação ao, em comparação a, mais do que, menos do que, mais que, menos que, versus, vs, contra, do que, " +
        "do que em, diferença entre, a diferença entre, diferença, em relação a, em relação ao, em relação à, mais, menos, frente a, que em, que no",
    periodBefore = "que o mês anterior a esse, que no passado, que na passada, do que no passado, do que na passada, o anterior, a anterior, o mês antes desse, " +
        "o período anterior, o mês de antes, o ano de antes, a semana de antes",

    periods = mapOf(
        NamedPeriod.THIS_WEEK to "da semana, esta semana, essa semana, nesta semana, nessa semana, a semana atual, semana atual, na semana atual, desta semana, dessa semana",
        NamedPeriod.LAST_WEEK to "a semana passada, semana passada, na semana passada, da semana passada, a última semana, última semana, na última semana, da última semana, " +
        "a semana anterior, semana anterior, na semana anterior, da semana anterior",
        NamedPeriod.WEEK_BEFORE_LAST to "a semana retrasada, semana retrasada, na semana retrasada, da semana retrasada",
        NamedPeriod.THIS_MONTH to "do mês, este mês, esse mês, neste mês, nesse mês, o mês atual, mês atual, no mês atual, deste mês, desse mês, do mês atual, mês corrente, " +
        "até o fim do mês, até o final do mês, este mes",
        NamedPeriod.LAST_MONTH to "o mês passado, mês passado, no mês passado, do mês passado, o último mês, último mês, no último mês, do último mês, o mês anterior, mês anterior, " +
        "no mês anterior, do mês anterior",
        NamedPeriod.MONTH_BEFORE_LAST to "o mês retrasado, mês retrasado, no mês retrasado, do mês retrasado, há dois meses",
        NamedPeriod.THIS_YEAR to "do ano, este ano, esse ano, neste ano, nesse ano, o ano atual, ano atual, no ano atual, deste ano, desse ano, do ano atual, ano corrente",
        NamedPeriod.LAST_YEAR to "o ano passado, ano passado, no ano passado, do ano passado, o último ano, último ano, no último ano, do último ano, o ano anterior, ano anterior, " +
        "no ano anterior, do ano anterior",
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
    untilNow = "até este instante, até o dia de hoje, até agora, até hoje, até o momento, até este momento, até aqui, até a data",
    beforeRange = "de, do, da, desde, entre, entre o, entre os, entre o dia",
    rangeJoins = "a, ao, até, até o, até ao, -, –, até o dia",
    rangeAnds = "e, e o",
    beforePeriod = "do mês de, no mês de, do ano de, o mês de, mês de, o ano de, o ano, ano de, no ano de, em todo o ano de, ano, todo o mês de",

    beforeWallet = "c/, com, com o, com a, com meu, com minha, com o meu, com a minha, com meu cartão, com o cartão, usando, usando o, usando a, no cartão, " +
        "no meu cartão, do cartão, do meu cartão, cartão, meu cartão, o cartão, conta, a conta, minha conta, na conta, na minha conta, da conta, " +
        "da minha conta, carteira, minha carteira, na carteira, na minha carteira, da carteira, pelo, pela, no, na, no meu, na minha, através do, através da, " +
        "via, em",
    labels = "conta de, a conta de, conta do, conta da, fatura de, a fatura de, boleto de, o boleto de, boleto do, contas de, as contas de, categoria, a categoria, " +
        "etiqueta, a etiqueta, tag, a tag, na categoria, com a etiqueta, com a tag, da categoria",
    others = "custa, custam, quanto custa, quanto custam, quanto vale, vale, custará, custaria, quanto é o, quanto é a, quanto é um, quanto é uma, quanto são",
    beforeThing = "c/, p/, em, no, na, nos, nas, com, com o, com a, de, do, da, dos, das, para, pra, pro, por, pelo, pela, num, numa, à, ao, c",
    articles = "o, a, os, as, meu, minha, meus, minhas, um, uma, uns, umas, comprar",
    takesThing = "paguei, comprei, pedi, tomei, comi, bebi, usei, peguei, pago, comprado, custou, visitei",
    itCosts = "foi pro, foi para, deu, custou, me custou, nos custou, custaram, me custaram, saiu, me saiu, foi, foram, foi com, foi de, dá, ficou, ficou em, " +
        "me ficou, somou, vai",
    adverbEndings = "mente",
    showing = "me mostra, me mostre, mostra, mostre, mostrar, lista, liste, listar, me dá a lista, quero ver, ver, exibe, exiba, me lista, lista tudo, relação de",
    afterLastMonth = "passado",
    beforeMonthNumber = "mês",
    lastUnits = "último semestre=6 month",
    insideThing = "de, da, do, para, para o, pro, pra",
    beforeVerb = "eu, a gente, nós, me",
    oneThing = "corte de cabelo, cortes de cabelo, passagem de ônibus, passagem de trem, passagem aérea, ração de cachorro, ração de gato, lavagem do carro, " +
        "troca de óleo, café da manhã, pão de queijo",
    stepsOfAverage = "em uma semana=week, numa semana=week, num mês=month, em um mês=month, num dia=day, em um dia=day",
    sameWords = "mercado=supermercado=supermercados=mercados, farmácia=farmácias, animal=animais, aluguel=aluguéis, presente=presentes, criança=crianças, " +
        "viagem=viagens, celular=celulares, restaurante=restaurantes, bar=bares, academia=academias, fatura=faturas, roupa=roupas, internet=net, " +
        "cartão=cartões, lanche=lanches, pão=pães, refeição=refeições",
    otherNames = "escola das crianças=escola, escola dos filhos=escola, escola dos meninos=escola, escola do filho=escola, escola da filha=escola",
    fillers = "c/, p/, deu, então, bom, olha, escuta, ei, hum, eh, ah, kkk, kkkk, kk, rs, rsrs, haha, bom dia, boa tarde, boa noite, obrigado, obrigada, valeu, " +
        "por gentileza, poderia me dizer, você poderia me dizer, pode me falar, me ajuda, me ajuda a saber, será que, queria, gostaria, tipo, assim, no fim, " +
        "no fim das contas, no final das contas, ao final, ao total, somando, tudo junto, no geral, aí, registrei, registrados, registradas, registrado, " +
        "anotei, anotados, anotadas, lancei, houve, teve, que paguei, que gastei, que fiz, que tive, eu já, viu, né, esse ano todo, compra de, compras de, " +
        "coisa, coisas de, a gente, nós, c, uns, tá, está sendo, mês todo, algum, alguma, alguma coisa, eu, me, mim, meu, minha, meus, minhas, nosso, nossa, " +
        "nossos, nossas, o, a, os, as, um, uma, em, no, na, nos, nas, num, numa, de, do, da, dos, das, por, pelo, pela, para, pra, pro, com, ao, à, aos, às, " +
        "que, qual, quais, qual é, qual é o, qual é a, quais é, é o meu, é a minha, foi, foram, são, era, eram, sido, por favor, pfv, oi, olá, me diga, " +
        "me diz, diga, me fala, quero saber, gostaria de saber, queria saber, pode me dizer, você pode me dizer, calcule, calcula, sabe, saber, ao todo, " +
        "no total, total, dinheiro, grana, agora, neste momento, no momento, atualmente, atual, hoje em dia, por enquanto, já, mais ou menos, aproximadamente, " +
        "exatamente, realmente, só, somente, apenas, tudo, todo, todos, toda, todas, todos os meus, todas as minhas, durante, dentro de, coisas, algo, fiz, " +
        "eu fiz, fizemos, tive, eu tive, ainda, sobre, em geral, em todas as contas, em todas as minhas contas, em todas as carteiras, " +
        "em todas as minhas carteiras, todas as contas, todas as carteiras, valor, o valor, montante, realizei, efetuei, isso tudo, lá",
    ands = "e, ou, &, +, assim como, bem como, além de, nem",
    unsupported = "noite, tarde, manhã, madrugada, de manhã, à noite, à tarde, vou receber, vou ganhar, vou pagar, vou gastar, vai custar, tenho que pagar, tenho que, " +
        "tem que pagar, preciso pagar, devo guardar, deveria guardar, por categoria, cada categoria, detalhado, subiu, aumentou, quanto tá a, quanto tá o, " +
        "quanto está a gasolina, irmão, irmã, mãe, pai, filho, filha, filhos, pais, chefe, namorado, namorada, vizinho, aumentando, diminuindo, subindo, " +
        "gastarei, pagarei, gastaria, deveria, próximo, próxima, próximos, próximas, seguinte, que vem, por que, porque, por quê, quem, a quem, onde, aonde, " +
        "quando, sem, sem contar, exceto, salvo, menos o, menos a, tirando, fora, excluindo, à exceção de, a não ser, não, nunca, nenhum, nenhuma, " +
        "fim de semana, fins de semana, final de semana, finais de semana, durante a semana, trimestre, trimestres, trimestral, semestre, quinzena, metade, " +
        "década, às segundas, às sextas, aos sábados, aos domingos, segundas, terças, quartas, quintas, sextas, sábados, domingos, manhãs, noites, cada, " +
        "menor, mais barato, mais barata, mais baixo, mais baixa, mínimo, mínima, segundo maior, segunda maior, segundo, terceiro, terceira, top, categorias, " +
        "qual categoria, em qual categoria, com o que, em que, no que, com que, com o que gasto, com o que gastei, porcentagem, percentual, por cento, %, " +
        "proporção, tendência, previsão, previsto, economizei, economizado, economia, economias, poupei, poupança, poupar, economizar, guardei, juros, " +
        "imposto, impostos, taxa, taxa de câmbio, câmbio, cotação, preço, preços, patrimônio, limite, limite de crédito, transferi, transferência, " +
        "transferências, movi, emprestei, emprestado, peguei emprestado, dívida, dívidas, empréstimo, empréstimos, reembolso, reembolsos, antes de, antes do, " +
        "antes da, depois de, depois do, após, até, natal, páscoa, férias, carnaval, ano novo, aniversário, verão, inverno, primavera, outono, feriado, " +
        "ramadã, dia, dias, semana, semanas, mês, meses, ano, anos, hora, horas, minutos, mesmo, mesma, mesmo mês, habitual, primeiro, primeira, começo, " +
        "início, fim, final, meados, meio, adicione, adicionar, adiciona, apague, apagar, exclua, excluir, crie, criar, coloque, mude, mudar, altere, alterar, " +
        "edite, editar, novo, nova, lembre, me lembre, abra, abrir, exporte, exportar, importar, clima, tempo, alguém, pessoas, meta, metas, bancar, ações, " +
        "bitcoin, o que comprei, o que eu comprei, este, esta, estes, estas, esse, essa, isso, isto, aquele, último, última, últimos, últimas, última vez, " +
        "recente, recentes, recentemente, ultimamente, quanto tempo, como, se, suficiente, demais, passei do, estourei, ultrapassei, cartão, cartões, conta, " +
        "contas, carteira, carteiras, vencido, vencida, pendente, pendentes, recorrente, ele, ela, eles, elas, dele, dela, seu, sua, você, vocês, amigo, " +
        "amigos, esposa, marido, gorjeta, gorjetas, quilo, quilos, litro, litros, pessoa, por pessoa",
    nameEndings = "s, es"
)
