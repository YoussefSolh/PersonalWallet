package com.youssefsolh.personalwallet.domain.importing

/**
 * The tables that this app writes itself, see domain/exporting/TransactionTable: the one with all
 * transactions, and those of a single wallet. Their columns have names in the language of the app,
 * so here are the names in all ten.
 *
 * A file can be older than the app that reads it. When a translation changes, the old name stays
 * here, and the new one goes in front of it: "purse/wallet". OwnTablesTest compares this list with
 * the texts of the app.
 */
internal object OwnTables {

    private val fields = listOf(
        ImportField.DATE, ImportField.TIME, ImportField.TYPE, ImportField.WALLET, ImportField.AMOUNT, ImportField.CURRENCY,
        ImportField.CATEGORY, ImportField.SUBCATEGORY, ImportField.DESCRIPTION, ImportField.OTHER_WALLET, ImportField.OTHER_AMOUNT,
        ImportField.OTHER_CURRENCY, ImportField.ENTRY_ID
    )

    /** Together, no other app has these in its files. */
    private val required = listOf(
        ImportField.DATE, ImportField.TYPE, ImportField.WALLET, ImportField.AMOUNT, ImportField.CURRENCY, ImportField.OTHER_WALLET,
        ImportField.OTHER_AMOUNT
    )

    /**
     * The short table of one wallet; since there are tags, these stand behind it. Others may have the same words in
     * their files, but not these alone.
     */
    private val basic = listOf(
        ImportField.DATE, ImportField.TYPE, ImportField.WALLET, ImportField.AMOUNT, ImportField.CURRENCY, ImportField.CATEGORY,
        ImportField.SUBCATEGORY, ImportField.DESCRIPTION
    )

    val formats: List<KnownFormat> = listOf(
        table(
            "date, time, type, wallet, amount, currency, category, subcategory, description, other wallet, amount in other wallet, " +
                "currency of other wallet, transaction code",
            debt = "Debt",
            partNote = "note on the part",
            tags = "tags",
            paidForAll = "paid for everyone"
        ),
        table(
            "日期, 时间, 类型, 钱包, 金额, 货币, 分类, 子分类, 说明, 另一个钱包, 另一个钱包的金额, 另一个钱包的货币, 交易代码",
            debt = "债务",
            partNote = "部分备注",
            tags = "标签",
            paidForAll = "为所有人支付"
        ),
        table(
            "तारीख, समय, प्रकार, वॉलेट, रकम, करेंसी, कैटेगरी, सब-कैटेगरी, विवरण, दूसरा वॉलेट, दूसरे वॉलेट में रकम, दूसरे वॉलेट की करेंसी, लेन-देन का कोड",
            debt = "उधार",
            partNote = "हिस्से का नोट",
            tags = "टैग",
            paidForAll = "सबके लिए चुकाया गया"
        ),
        table(
            "fecha, hora, tipo, billetera, importe, moneda, categoría, subcategoría, descripción, otra billetera, importe en la otra billetera, " +
                "moneda de la otra billetera, código de la transacción",
            debt = "Deuda",
            partNote = "nota de la parte",
            tags = "etiquetas",
            paidForAll = "pagado por todos"
        ),
        table(
            "التاريخ, الوقت, النوع, المحفظة, المبلغ, العملة, الفئة, الفئة الفرعية, الوصف, المحفظة الأخرى, المبلغ في المحفظة الأخرى, " +
                "عملة المحفظة الأخرى, رمز المعاملة",
            debt = "دين",
            partNote = "ملاحظة على الجزء",
            tags = "الوسوم",
            paidForAll = "المدفوع عن الجميع"
        ),
        table(
            "date, heure, type, portefeuille, montant, devise, catégorie, sous-catégorie, description, autre portefeuille, " +
                "montant dans l'autre portefeuille, devise de l'autre portefeuille, code de la transaction",
            debt = "Dette",
            partNote = "note sur la part",
            tags = "étiquettes",
            paidForAll = "payé pour tous"
        ),
        table(
            "তারিখ, সময়, ধরন, ওয়ালেট, পরিমাণ, মুদ্রা, ক্যাটাগরি, সাব-ক্যাটাগরি, বিবরণ, অন্য ওয়ালেট, অন্য ওয়ালেটে পরিমাণ, অন্য ওয়ালেটের মুদ্রা, লেনদেনের কোড",
            debt = "ধার",
            partNote = "অংশের নোট",
            tags = "ট্যাগ",
            paidForAll = "সবার জন্য দেওয়া হয়েছে"
        ),
        table(
            "data, hora, tipo, carteira, valor, moeda, categoria, subcategoria, descrição, outra carteira, valor na outra carteira, " +
                "moeda da outra carteira, código da transação",
            debt = "Dívida",
            partNote = "nota da parte",
            tags = "etiquetas",
            paidForAll = "pago por todos"
        ),
        table(
            "дата, время, тип, кошелёк, сумма, валюта, категория, подкатегория, описание, другой кошелёк, сумма в другом кошельке, " +
                "валюта другого кошелька, код операции",
            debt = "Долг",
            partNote = "заметка к части",
            tags = "метки",
            paidForAll = "заплачено за всех"
        ),
        table(
            "tanggal, jam, jenis, dompet, jumlah, mata uang, kategori, subkategori, keterangan, dompet lain, jumlah di dompet lain, " +
                "mata uang dompet lain, kode transaksi",
            debt = "Utang",
            partNote = "catatan bagian",
            tags = "tag",
            paidForAll = "dibayar untuk semua"
        )
    )

    /** Whether this is the file with one of these tables. Its first line tells. */
    fun isTransactions(file: ByteArray): Boolean {
        val end = file.indexOf('\n'.code.toByte())
        if (end !in 1..MAX_HEADER_BYTES) return false
        val line = String(file, 0, end, Charsets.UTF_8).removePrefix("\uFEFF")
        // None of the names has one of these signs in it, so none is in quotes
        return listOf(',', ';').any { separator ->
            KnownFormats.find(line.split(separator).map { ColumnNames.fold(it) })?.app == SourceApp.THIS_APP
        }
    }

    private const val MAX_HEADER_BYTES = 2_000

    /** [debt] is the word in the column of the type for money lent and borrowed. Without the debt it only changed a balance. */
    private fun table(columns: String, debt: String, partNote: String, tags: String, paidForAll: String): KnownFormat {
        val names = (fields + ImportField.PART_NOTE + ImportField.TAGS + ImportField.PAID_FOR_ALL).zip(columns.split(", ") + partNote + tags + paidForAll) { field, options ->
            field to options.split('/').map { ColumnNames.fold(it) }
        }.toMap()
        fun has(header: List<String>, field: ImportField) = names.getValue(field).any { it in header }
        return KnownFormat(
            app = SourceApp.THIS_APP,
            marks = emptyList(),
            names = names,
            typeWords = debt.split('/').associateWith { RowKind.BALANCE },
            matchesOtherwise = { header ->
                val basicSize = basic.size + if (has(header, ImportField.TAGS)) 1 else 0
                required.all { has(header, it) } || (header.size == basicSize && basic.all { has(header, it) })
            }
        )
    }
}
