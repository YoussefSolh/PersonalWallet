package com.youssefsolh.personalwallet.domain.sentence.words

import com.youssefsolh.personalwallet.domain.sentence.SentenceWords

internal val spanishWords = SentenceWords(
    daysAgo = mapOf(
        0 to "hoy, esta mañana, esta tarde, esta noche, hoy por la mañana, hoy por la tarde",
        1 to "ayer, anoche, ayer por la mañana, ayer por la tarde, ayer por la noche, ayer en la noche, ayer en la tarde, ayer en la mañana, ayer noche",
        2 to "anteayer, antier, antes de ayer, antenoche"
    ),
    weekdays = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo"),
    beforeDay = "el, del, el pasado, este, este pasado, el día, desde el, en",
    afterDay = "pasado, por la mañana, por la tarde, por la noche, en la noche, en la mañana, en la tarde",
    tomorrow = "mañana, pasado mañana",
    beforeNotTomorrow = "la, esta, cada, de",
    beforeNext = "próximo, próxima, el próximo, este próximo",
    afterNext = "próximo, próxima, que viene",
    months = listOf(
        "enero, ene", "febrero, feb", "marzo", "abril, abr", "mayo", "junio, jun", "julio, jul", "agosto, ago",
        "septiembre, setiembre, sept, sep", "octubre, oct", "noviembre, nov", "diciembre, dic"
    ),
    beforeDayNumber = "el, el día, día, del, del día",
    afterDayNumber = "º, °",
    betweenDayAndMonth = "de, del",
    beforeAgo = "hace, hace unos",
    dayWords = "día, días",
    weekWords = "semana, semanas",

    numbers = "medio millón=500000, un=1, uno=1, una=1, dos=2, tres=3, cuatro=4, cinco=5, seis=6, siete=7, ocho=8, nueve=9, diez=10, once=11, doce=12, trece=13, " +
        "catorce=14, quince=15, dieciséis=16, diecisiete=17, dieciocho=18, diecinueve=19, veinte=20, veintiuno=21, veintiún=21, veintiuna=21, " +
        "veintidós=22, veintitrés=23, veinticuatro=24, veinticinco=25, veintiséis=26, veintisiete=27, veintiocho=28, veintinueve=29, " +
        "treinta=30, cuarenta=40, cincuenta=50, sesenta=60, setenta=70, ochenta=80, noventa=90, cien=100, ciento=100, " +
        "doscientos=200, doscientas=200, trescientos=300, trescientas=300, cuatrocientos=400, cuatrocientas=400, quinientos=500, quinientas=500, " +
        "seiscientos=600, seiscientas=600, setecientos=700, setecientas=700, ochocientos=800, ochocientas=800, novecientos=900, novecientas=900, " +
        "mil=1000, k=1000, lucas=1000, luca=1000, millón=1000000, millones=1000000",
    articles = "un, una",
    numberJoins = "y",
    fractionsAfter = "y medio=0.5, y media=0.5, y cuarto=0.25",
    pointWords = "coma, punto",
    decimalJoins = "con",
    pairsAreDecimals = true,

    currencies = mapOf(
        "euro" to "euro, euros, eurillos, pavos",
        "dollar" to "dólar, dólares, usd",
        "peso" to "peso, pesos, mxn",
        "sol" to "soles",
        "bolivar" to "bolívar, bolívares, bs",
        "boliviano" to "boliviano, bolivianos",
        "guarani" to "guaraní, guaraníes, gs",
        "colon" to "colón, colones",
        "quetzal" to "quetzal, quetzales",
        "lempira" to "lempira, lempiras",
        "cordoba" to "córdoba, córdobas",
        "pound" to "libra, libras",
        "real" to "real, reales",
        "franc" to "franco, francos",
        "crown" to "coronas",
        "dirham" to "dirham, dirhams",
        "ringgit" to "ringgit, ringgits",
        "rupee" to "rupia, rupias",
        "yuan" to "yuan, yuanes",
        "ruble" to "rublo, rublos",
        "lira" to "lira, liras",
        "won" to "wones",
        "dinar" to "dinar, dinares",
        "yen" to "yen, yenes"
    ),
    currenciesWithCountry = mapOf("crown" to "corona", "sol" to "sol", "won" to "won"),
    countries = mapOf(
        "MYR" to "malasios, malayos, malasio",
        "THB" to "tailandeses, tailandés",
        "JPY" to "japoneses, japonés",
        "PLN" to "polacos, polaco",
        "CNY" to "chinos, chino",
        "KRW" to "coreanos, surcoreanos, coreano",
        "RUB" to "rusos, ruso",
        "INR" to "indias, india",
        "PEN" to "peruanos, peruano",
        "SGD" to "de singapur, singapurenses",
        "TRY" to "turcas, turca",
        "HUF" to "húngaros",
        "HKD" to "de hong kong",
        "NZD" to "neozelandeses",
        "BRL" to "brasileños",
        "USD" to "americanos, americano, estadounidenses, estadounidense",
        "CAD" to "canadienses, canadiense",
        "AUD" to "australianos, australiano",
        "MXN" to "mexicanos, mexicano",
        "ARS" to "argentinos, argentino",
        "COP" to "colombianos, colombiano",
        "CLP" to "chilenos, chileno",
        "UYU" to "uruguayos, uruguayo",
        "DOP" to "dominicanos, dominicano",
        "CUP" to "cubanos, cubano",
        "PHP" to "filipinos",
        "GBP" to "esterlinas, esterlina",
        "EGP" to "egipcias",
        "CHF" to "suizos, suizo",
        "SEK" to "suecas, sueca",
        "NOK" to "noruegas, noruega",
        "DKK" to "danesas, danesa",
        "CZK" to "checas, checa",
        "MAD" to "marroquíes, marroquí"
    ),
    smallCoins = "céntimo, céntimos, centavo, centavos, cts, ctvs, cent, cents, ¢",

    countedThings = "bolis, bolígrafos, rosas, platos, rollo, rollos, tarro, tarros, barra, pilas, velas, pastillas, hojas, clases, latas de, bote, botes, kg, kilo, kilos, kilogramo, kilogramos, g, gr, gramo, gramos, l, lt, litro, litros, ml, km, kilómetro, kilómetros, m, cm, metro, metros, " +
        "x, por ciento, unidades, unidad, uds, pieza, piezas, paquete, paquetes, caja, cajas, botella, botellas, lata, latas, taza, tazas, bolsa, bolsas, " +
        "docena, docenas, personas, persona, amigos, niños, adultos, entradas, entrada, boletos, boleto, billetes de, noches, noche, hora, horas, h, hs, hrs, " +
        "minutos, minuto, min, días, día, semanas, semana, meses, mes, años, año, veces, vez, gb, mb, kwh, libras de, barras, rebanadas, " +
        "cafés, cervezas, tacos, huevos, manzanas, pizzas, camisetas, libros, panes, cañas",
    numberedThings = "número, núm, no, nº, n°, capítulo, temporada, episodio, talla, tamaño, nivel, versión, volumen, página",
    sometimesNumbered = "pedido, factura, puerta, piso, planta, andén, clase, grado, autopista, semana, parte, salida, bus, autobús, camión, línea, ruta, tranvía, tren, metro, colectivo, micro, habitación, cuarto, asiento, vuelo, mesa, apartamento, departamento, " +
        "depto, local, edificio, casa, zona, top, taxi",
    pluralEnding = "s",
    beforeTime = "a las, a la, hasta las, desde las, sobre las",
    afterTime = "am, pm, a.m, p.m, de la mañana, de la tarde, de la noche, en punto",
    totals = "total, en total, total de, en total fueron, un total de, =",

    beforeWallet = "con, con mi, con la, con el, pagado con, pagado en, pagué con, pagué en, pagando con, de, de mi, de la, del, desde, desde mi, desde la, en, por, " +
        "a, al, usando, usando la, usando mi, vía, con la tarjeta, con tarjeta, cuenta, de la cuenta, con la cuenta, desde la cuenta",
    afterWallet = "",
    walletKinds = listOf("efectivo, cash, metálico, plata en mano", "tarjeta, tarjeta de crédito, tarjeta de débito, crédito, débito, card", "banco, cuenta bancaria, bank"),

    beforeAmount = "costaba, estaba, por, por solo, a, de, en, me costó, me costaron, costó, costaron, cuesta, cuestan, pagué, gasté, gastamos, pagamos, fueron, fue, eran, son, era, " +
        "me salió, salió, salió en, salió a, unos, unas, como, solo, sólo, casi, precio, importe, monto, valor, y pagué, y gasté, que costó, " +
        "un total de, total, en total, total de, -, –, —, :, =, +, ~",
    afterAmount = "en total, total, solo, nada más, cada uno, cada una, aprox, aproximadamente, más o menos, /-",
    more = "más propina, más la propina, y propina, y la propina, más iva, más envío, más el envío, más, y pico",
    tips = "propina, propinas",
    beforeUnpaid = "en vez de, en lugar de, en vez de los",
    sharedBy = "para",
    forOne = "cada uno, cada una, cada, por persona, por cabeza, por unidad, la unidad, el kilo, por kilo, la pieza, por pieza, la hora, por hora, el litro, el metro, c/u",
    beforePrice = "a",
    beforeForOne = "cada uno a, cada una a, precio unitario, cada uno, cada una",
    handedOver = "di, le di, entregué, pagué con, pagué con un billete de, con un billete de, pago con, pagado con, pagando con un billete de, he pagado con",
    change = "cambio, vuelto, de vuelta, de cambio, me devolvió, me devolvieron, devolvieron, vuelta",
    percent = "por ciento",
    settling = "descuento, rebaja, cupón, menos, de menos, vale",
    between = "entre",
    or = "o, u, ó, quizás, o quizás, a, hasta",
    nameJoins = "y, e, o",
    spending = "pagué, gasté, compré, pagamos, gastamos, compramos, pagar, comprar, gasto, pago, pedí, me costó, costó, costaron, he pagado, he gastado, he comprado",
    income = "ingresos por alquiler, ingreso por alquiler, cobré, cobrado, he cobrado, ingreso, ingresos, gané, ganado, reembolso, devolución, " +
        "me devolvieron, reintegro, me pagaron, me pagó, me dieron, me dio, vendí, venta de, propinas recibidas, me ingresaron, " +
        "me regalaron, me regaló, me han pagado, me depositaron, me transfirió, cashback, dividendos",
    severalWages = "salarios, sueldos, nóminas, bonos, aguinaldos, pensiones",
    besideWages = "mensual, semanal, anual, empresa, trabajo, oficina, primer, primera, primero, nuevo, nueva, mes, año, navidad, navideña, extra, proyecto, anticipo, neto, bruto, banco, llegó, este, fin, verano",
    wages = "trabajo independiente, salario, sueldo, nómina, quincena, bono, aguinaldo, paga extra, pensión",
    received = "recibí, recibido, he recibido",
    transfer = "transferí, transferencia, transferir, traspaso, traspasé, moví, retiré, retiro de, retiro, saqué, deposité, pasé a, ingresé en, envié a ahorros, he transferido",
    sending = "envié, mandé, puse, metí, pasé, transferí, he enviado",
    toWallet = "a, a mi, a la, al, en, en mi, en la, en el, a la cuenta",
    payable = "comisión, comisión por, comisión de, cargo, cargo por, tarifa de, comisión de la",
    debt = "presté, le presté, prestado, préstamo a, me prestó, me prestaron, pedí prestado, debe, me debe, debo, le debo, deuda, me devolvió, devolví, le devolví",
    beginnings = "ahora, ahora mismo, recién, yo, he, hoy, pagué, gasté, compré, pagamos, gastamos, compramos, pedí, cobré, recibí, gané, me, me costó, y, por, en, a, al, de, del, para, con, " +
        "mi, mis, fue, fueron, es, añadir, añade, agrega, agregar, apunta, anota, gasto, gasto de, gasto en, pago, pago de, pago del, pagado, gastado, comprado, compra de, compra, que, se, desde, " +
        "nuevo gasto, por favor, también, luego, ayer, usando, más, eh, o",
    endings = "ahora, ahora mismo, recién, por, en, a, al, de, del, para, con, y, el, la, los, las, un, una, unos, unas, mi, fue, fueron, me costó, me costaron, costó, costaron, cuesta, pagué, gasté, " +
        "que costó, que me costó, me salió, salió, son, solo, casi, como, desde, usando, por favor, que, me, más, pagado, y pagué, y gasté, era, o, eran"
)
