package com.youssefsolh.personalwallet.domain.question.words

import com.youssefsolh.personalwallet.domain.question.NamedPeriod
import com.youssefsolh.personalwallet.domain.question.QuestionWords

/** Spanish of Spain and of Latin America. */
internal val spanishQuestions = QuestionWords(
    howMuch = "cuánto, cuánto dinero, cuánta plata, cuánto en total, cuánto es, cuánto fue, cuánto fueron, cuánto suman, qué gasté, qué he gastado, qué pagué, qué he pagado, a cuánto ascienden, a cuánto asciende, total de, el total de, " +
        "suma de, la suma de, total, monto total, importe total, cuánto me queda, cuánto queda, cuánto nos queda, cuánto me quedan, cuánto va, cuánto llevo, cuánto me he",
    howMany = "cuántos, cuántas, cuántas veces, cuántos pagos, con qué frecuencia, cada cuánto, número de, el número de, cantidad de, cuántas compras, cuántos gastos, cuántas transacciones, cuántos movimientos",
    spending = "gasto, gastos, gasto total, gastos totales, mis gastos, mi gasto, total gastado, dinero gastado, lo gastado, lo que gasté, lo que he gastado, egresos, consumo, cuántos gastos",
    spent = "gasté, gastado, gastamos, gastar, gasto yo, he gastado, hemos gastado, se me fue, se me han ido, se me ha ido, se fue, pagué, pagado, pagamos, he pagado, hemos pagado, pagar, pago yo, me costó, me costaron, costó, costaron, " +
        "me ha costado, me han costado, invertí en comida, qué gasté, qué he gastado, qué pagué, qué he pagado, gastaba, desembolsé, gasté yo, suelo gastar, suelo pagar, llevo gastado, llevo gastados, llevo pagado, me gasté, me he gastado, he gastado yo, solté, eché",
    income = "ingreso, ingresos, ganancias, mis ingresos, ingresos totales, entradas de dinero, dinero recibido, total ingresado, total ganado",
    earned = "gané, ganado, ganamos, he ganado, gano, cobré, cobrado, he cobrado, cobro, recibí, recibido, he recibido, me pagaron, me han pagado, me ingresaron, me entró, entró, ingresé, ingresado, percibí, recibo yo, me llegó",
    purchases = "compra, compras, cuántas compras, mis compras, compras hice, compras he hecho, pago, pagos, pagos hice, pagos he hecho, cuántos pagos",
    entries = "transacción, transacciones, movimiento, movimientos, operación, operaciones, registro, registros, cuántas transacciones, cuántos movimientos",
    doing = "compré, he comprado, comprado, compramos, comprar, fui, fui a, he ido, he ido a, fuimos, ir, ido, visité, pedí, he pedido, pedido, tomé, he tomado, tomado, comí, he comido, comido, usé, he usado, usado, cené, bebí, voy a, voy, tomo",

    average = "promedio, en promedio, de promedio, el promedio, media, de media, en media, la media, como promedio, normalmente, por término medio, usualmente, medio, promedio de",
    perDay = "por día, al día, diario, diarios, diaria, diariamente, cada día, a diario, todos los días, día promedio, el día",
    perWeek = "por semana, a la semana, semanal, semanales, semanalmente, cada semana, todas las semanas",
    perMonth = "por mes, al mes, mensual, mensuales, mensualmente, cada mes, todos los meses",
    perYear = "por año, al año, anual, anuales, anualmente, cada año, todos los años",
    perEntry = "por compra, por transacción, por pago, por visita, cada vez, por vez, por gasto, por movimiento, en cada compra, cada compra, compra promedio, por operación, compra media, por pedido",
    biggest = "mayor, más grande, más alto, más alta, más caro, más cara, máximo, máxima, lo más caro, lo más que gasté, la compra más cara, la compra más grande, mi compra más grande, mi compra más cara, mayor compra, mi mayor compra, " +
        "la mayor compra, el gasto más grande, el más grande, el más caro, el más alto, lo máximo que gasté, lo máximo que he gastado, lo más caro que compré, lo más caro que he comprado, más elevado, más elevada, más costoso, más costosa, lo más costoso",

    balance = "saldo, saldos, balance, tengo, tenemos, hay, hay en, dispongo, mi saldo, saldo actual, saldo total, tengo en total, qué hay en, dinero tengo, dinero hay, plata tengo, plata hay, tengo yo, tengo ahora",
    left = "queda, quedan, me queda, me quedan, nos queda, nos quedan, cuánto me queda, cuánto queda, cuánto nos queda, cuánto me quedan, quedó, restante, resta, me resta, sobra, me sobra, disponible, puedo gastar, puedo gastar todavía, puedo gastar aún, todavía puedo gastar, " +
        "aún puedo gastar, puedo seguir gastando, me falta por gastar, queda por gastar, me queda por gastar, más puedo gastar, por gastar, podemos gastar, tengo disponible, tengo para gastar",
    budget = "presupuesto, presupuestos, presupuestado",
    owesMe = "me debe, me deben, me está debiendo, me sigue debiendo, me adeuda, tiene que devolverme, me tiene que devolver, me debe todavía, me debe aún",
    iOwe = "le debo, debo, debo yo, le debo yo, debo a, le debo a, le adeudo, le debemos, tengo que devolverle, le tengo que devolver, le estoy debiendo, le sigo debiendo",

    compare = "comparar, compara, compárame, comparame, comparación, comparado con, comparada con, comparados con, en comparación con, más que, menos que, más que en, menos que en, versus, vs, frente a, contra, que en, que, diferencia entre, la diferencia entre, " +
        "diferencia, respecto a, respecto al, con respecto a, con respecto al, más, menos, comparativa, comparativo",
    periodBefore = "que el pasado, que la pasada, que en el pasado, que en la pasada, que en el anterior, el mes anterior a ese, el anterior, la anterior, el periodo anterior, el período anterior, el de antes, el mes de antes, la semana de antes, el año de antes",

    periods = mapOf(
        NamedPeriod.THIS_WEEK to "esta semana, la semana actual, semana actual, la presente semana, en lo que va de semana, lo que va de semana, lo que va de la semana, en lo que va de la semana, la semana en curso",
        NamedPeriod.LAST_WEEK to "la semana pasada, semana pasada, la última semana, última semana, la semana anterior, semana anterior, la pasada semana",
        NamedPeriod.WEEK_BEFORE_LAST to "la semana antepasada, semana antepasada, la semana trasanterior",
        NamedPeriod.THIS_MONTH to "este mes, el mes actual, mes actual, el presente mes, en lo que va de mes, lo que va de mes, lo que va del mes, en lo que va del mes, el mes en curso, hasta fin de mes, hasta final de mes, hasta finales de mes",
        NamedPeriod.LAST_MONTH to "el mes pasado, mes pasado, el último mes, último mes, el mes anterior, mes anterior, el pasado mes",
        NamedPeriod.MONTH_BEFORE_LAST to "el mes antepasado, mes antepasado, hace dos meses",
        NamedPeriod.THIS_YEAR to "este año, el año actual, año actual, el presente año, en lo que va de año, lo que va de año, lo que va del año, en lo que va del año, el año en curso",
        NamedPeriod.LAST_YEAR to "el año pasado, año pasado, el último año, último año, el año anterior, año anterior, el pasado año",
        NamedPeriod.YEAR_BEFORE_LAST to "el año antepasado, año antepasado, hace dos años"
    ),
    periodsUntilToday = mapOf(
        NamedPeriod.THIS_MONTH to "desde principios de mes, desde principio de mes, desde el inicio del mes, desde el principio del mes, desde comienzos de mes, desde el comienzo del mes",
        NamedPeriod.THIS_YEAR to "desde principios de año, desde principio de año, desde el inicio del año, desde el principio del año, desde comienzos de año, desde el comienzo del año"
    ),
    allTime = "de todos los tiempos, desde siempre, en toda mi vida, desde el principio, desde que empecé, históricamente, alguna vez, de siempre",
    beforeLast = "últimos, últimas, los últimos, las últimas, pasados, pasadas, los pasados, las pasadas, estos últimos, estas últimas",
    afterLast = "pasados, pasadas, últimos, últimas",
    dayUnits = "día, días",
    weekUnits = "semana, semanas",
    monthUnits = "mes, meses",
    yearUnits = "año, años",
    beforeSince = "desde, desde el, desde la, desde principios de, desde comienzos de, desde inicios de, desde el inicio de, a partir de, a partir del, desde el mes de, desde primeros de",
    afterSince = "en adelante",
    untilNow = "hasta ahora, hasta hoy, hasta la fecha, hasta el momento, hasta el día de hoy, a la fecha",
    beforeRange = "de, del, desde, desde el, entre, entre el, desde la",
    rangeJoins = "a, al, hasta, hasta el, hasta la, hasta fines de, -, –",
    rangeAnds = "y, y el, e",
    beforePeriod = "el mes de, mes de, el año, año, del año, todo el año, todo el mes de, en todo, del mes de, todo",

    beforeWallet = "con, con mi, con la, con el, con mi tarjeta, con la tarjeta, usando, usando mi, desde mi, desde la, de mi cuenta, en mi cuenta, en la cuenta, en mi billetera, en la billetera, en la cartera, en mi cartera, tarjeta, mi tarjeta, la tarjeta, cuenta, " +
        "la cuenta, mi cuenta, de la cuenta, billetera, cartera, con tarjeta, en la tarjeta, en mi tarjeta, de la tarjeta, de mi tarjeta, mediante, a través de, por, con mi cuenta, en, en mi, en el",
    afterWallet = "",
    labels = "categoría, la categoría, etiqueta, la etiqueta, con la etiqueta, en la categoría, etiquetados con, en la etiqueta",
    others = "cuesta, cuestan, cuánto cuesta, cuánto vale, vale, valen, costará, cuánto es el, cuánto es la, cuánto es un, cuánto es una, cuánto son, qué cuesta",
    fillers = "nos, yo, me, mi, mis, mí, nosotros, nuestro, nuestra, nuestros, nuestras, el, la, los, las, lo, un, una, unos, unas, en, de, del, a, al, por, para, con, desde, qué, cuál, cuáles, es, fue, fueron, son, ha, he, han, hemos, sido, ha sido, había, " +
        "por favor, porfa, porfavor, hola, oye, dime, dígame, dame, muéstrame, enséñame, muestra, quiero saber, quisiera saber, me gustaría saber, puedes decirme, me puedes decir, podrías decirme, calcula, calcúlame, sabes, saber, cuánto fue mi, ver, " +
        "en total, total, dinero, plata, ahora, ahora mismo, actualmente, actual, hoy en día, de momento, por ahora, hasta ahora, ya, más o menos, aproximadamente, exactamente, realmente, sólo, solo, solamente, todo, todos, toda, todas, todos mis, " +
        "durante, dentro de, cosas, algo, que gasté, que he gastado, que hice, hice, he hecho, hecho, tuve, he tenido, todavía, aún, sobre, se, haber, yo en, realicé, hicimos, únicamente, conmigo, en general, entre todas mis cuentas, en todas mis cuentas, en todas las cuentas, " +
        "todas mis cuentas, en todas mis billeteras, en todas las billeteras, juntas, juntos, sumando todo, monto, importe, concepto de, en concepto de, llevo",
    ands = "y, e, o, u, &, +, así como, además de, ni",
    unsupported = "hermano, hermana, madre, mamá, padre, papá, hijo, hija, hijos, padres, jefe, novio, novia, vecino, subiendo, aumentando, bajando, gastaré, pagaré, ganaré, voy a gastar, voy a pagar, vamos a, gastaría, debería, próximo, próxima, próximos, próximas, siguiente, que viene, por qué, quién, quiénes, a quién, dónde, adónde, cuándo, sin, sin contar, excepto, salvo, menos el, menos la, " +
        "excluyendo, a excepción de, fuera de, aparte de, no, nunca, ningún, ninguna, fin de semana, fines de semana, los fines de semana, entre semana, trimestre, trimestres, trimestral, semestre, quincena, mitad, primera mitad, década, " +
        "los lunes, los martes, los miércoles, los jueves, los viernes, los sábados, los domingos, mañanas, noches, cada, menor, más pequeño, más barato, más barata, más bajo, mínimo, segundo, segunda, tercero, top, " +
        "categorías, qué categoría, en qué categoría, en qué, en qué gasté más, en qué gasto más, porcentaje, por ciento, %, proporción, tendencia, pronóstico, previsión, previsto, ahorré, ahorrado, ahorro, ahorros, ahorrar, interés, intereses, impuesto, impuestos, " +
        "tipo de cambio, tasa, tasa de cambio, precio, precios, valor, patrimonio, límite, límite de crédito, transferí, transferido, transferencia, transferencias, moví, presté, prestado, prestó, pedí prestado, deuda, deudas, préstamo, préstamos, " +
        "reembolso, reembolsos, antes de, antes del, después de, después del, hasta, navidad, navidades, semana santa, vacaciones, año nuevo, cumpleaños, verano, invierno, primavera, otoño, ramadán, puente, " +
        "día, días, semana, semanas, mes, meses, año, años, hora, horas, minutos, mismo, misma, mismo mes, usual, habitual, primer, primero, primera, principio, principios, comienzo, inicio, final, finales, mediados, " +
        "añade, añadir, agrega, agregar, borra, borrar, elimina, eliminar, crea, crear, pon, cambia, cambiar, edita, editar, nuevo, nueva, recuérdame, recordar, abre, abrir, exporta, exportar, importar, clima, tiempo, alguien, todos los demás, gente, meta, metas, " +
        "permitirme, acciones, bitcoin, qué compré, qué he comprado, este, esta, estos, estas, ese, esa, eso, esto, aquel, último, última, últimos, últimas, última vez, reciente, recientes, recientemente, últimamente, cuánto tiempo, cómo, si, suficiente, demasiado, " +
        "me pasé, pasado de, superé, excedí, tarjeta, tarjetas, cuenta, cuentas, billetera, cartera, billeteras, vencido, pendiente, pendientes, recurrente, ella, ellos, su, sus, tú, tu, amigo, amigos, esposa, esposo, marido, mujer, propina, propinas, kilo, kilos, litro, litros, persona, por persona",
    nameEndings = "s, es",
    textSuffixes = ""
)
