package com.youssefsolh.personalwallet.domain.importing

/** What a column of a file can tell about a transaction. */
enum class ImportField {
    DATE,

    /** The time of day, when it is not in the column of the date. */
    TIME,
    AMOUNT,

    /** Two columns in place of one amount: what came in and what went out. */
    MONEY_IN,
    MONEY_OUT,

    /** Whether the row is income, an expense or a transfer. */
    TYPE,
    CATEGORY,
    SUBCATEGORY,
    WALLET,
    DESCRIPTION,

    /** Goes behind the description: a note next to a title, for example. */
    MORE_DESCRIPTION,
    CURRENCY,

    /** Of a transfer that is one row: where the money went, and how much of what arrived there. */
    OTHER_WALLET,
    OTHER_AMOUNT,
    OTHER_CURRENCY,

    /** Names that hold transactions together, other apps call them labels. Several in one column. */
    TAGS,

    /** What was in the wallet after the row. */
    BALANCE,

    /** What the bank has taken on top of the amount. */
    FEE,

    // Only in the files of some apps, see KnownFormats
    TRANSFER_AMOUNT,
    IS_TRANSFER,
    DUE_DATE,
    STATUS,
    SPLIT,
    ENTRY_ID,

    /** What was written about one part of a transaction in several categories. */
    PART_NOTE,

    /** What was paid for friends as well. The amount is only the user's own part. */
    PAID_FOR_ALL
}

/** Recognises columns by their names in the ten languages of the app. */
internal object ColumnNames {

    /** The names of a field, the ones that fit best first. One line for each language. */
    val names: Map<ImportField, List<String>> = mapOf(
        ImportField.DATE to foldAll(
            "date, transaction date, booking date, posting date, posted date, started date, completed date, created, date created, " +
                "datetime, date time, timestamp, day, period, when",
            "日期, 交易日期, 交易时间, 记账日期, 日期时间",
            "दिनांक, तारीख, तिथि, लेनदेन की तारीख",
            "fecha, fecha operación, fecha de operación, fecha de la operación, fecha de transacción, fecha contable, fecha movimiento",
            "التاريخ, تاريخ, تاريخ العملية, تاريخ المعاملة, تاريخ الحركة, تاريخ التنفيذ, اليوم",
            "date opération, date de l'opération, date d'opération, date de transaction, date comptable, date de comptabilisation",
            "তারিখ, লেনদেনের তারিখ",
            "data, data lançamento, data do lançamento, data da transação, data movimento, data do movimento, data operação",
            "дата, дата операции, дата платежа, дата проводки, дата транзакции",
            "tanggal, tgl, tanggal transaksi, tanggal pembukuan",
            // The day the bank counts from. Only when there is no other
            "value date, effective date, 起息日, मूल्य तिथि, fecha valor, fecha de valor, تاريخ القيمة, تاريخ الحق, date valeur, " +
                "date de valeur, মূল্য তারিখ, data valor, data de valor, дата валютирования, tanggal valuta, tanggal efektif"
        ),
        ImportField.TIME to foldAll("time, set time, 时间, समय, hora, الوقت, وقت, الساعة, heure, সময়, horário, время, waktu, jam"),
        ImportField.AMOUNT to foldAll(
            "amount, transaction amount, sum, value, total, net amount, net, gross, price, cost, money",
            "金额, 交易金额, 数额, 总额",
            "राशि, रकम, मूल्य",
            "importe, monto, cantidad, importe de la operación",
            "المبلغ, مبلغ, مبلغ العملية, القيمة, قيمة, المجموع",
            "montant, somme, montant de l'opération",
            "পরিমাণ, টাকার পরিমাণ, টাকা, মূল্য",
            "valor, quantia, montante, valor da transação",
            // The operation can be in another currency, the payment is in that of the account
            "сумма, сумма платежа, сумма операции, сумма транзакции",
            "jumlah, nominal, nilai, mutasi"
        ),
        ImportField.MONEY_IN to foldAll(
            "income, credit, credits, credit amount, money in, paid in, deposit, deposits, inflow, received, incoming, receipts",
            "收入, 收入金额, 存入, 存入金额, 贷方, 贷方金额",
            "आय, आमदनी, जमा, क्रेडिट",
            "ingreso, ingresos, abono, abonos, haber, crédito, créditos, entrada, entradas",
            "الدخل, دخل, دائن, الدائن, إيداع, الإيداع, إيداعات, وارد, الوارد, له, قبض",
            "revenu, revenus, crédit, crédits, recette, recettes, entrée, entrées",
            "আয়, জমা, ক্রেডিট",
            "receita, receitas",
            "доход, доходы, приход, поступление, поступления, зачисление, кредит, прибыль",
            "pemasukan, kredit, masuk, uang masuk, pendapatan",
            // German, Dutch, Italian and Turkish
            "gutschrift, gutschriften, haben, bijschrijving, accrediti, avere, entrate, alacak"
        ),
        ImportField.MONEY_OUT to foldAll(
            "expense, expenses, debit, debits, debit amount, money out, paid out, withdrawal, withdrawals, withdraw, outflow, spent, outgoing",
            "支出, 支出金额, 取出, 借方, 借方金额",
            "व्यय, खर्च, खर्चा, निकासी, डेबिट",
            "gasto, gastos, cargo, cargos, debe, débito, débitos, salida, salidas, egreso, egresos",
            "المصروف, مصروف, المصروفات, مصروفات, مصاريف, مدين, المدين, سحب, السحب, سحوبات, صادر, الصادر, عليه, الصرف, صرف",
            "dépense, dépenses, débit, débits, sortie, sorties",
            "ব্যয়, খরচ, ডেবিট, উত্তোলন",
            "despesa, despesas, saída, saídas",
            "расход, расходы, списание, списания, дебет",
            "pengeluaran, debet, keluar, uang keluar",
            "belastung, belastungen, lastschrift, soll, afschrijving, addebiti, dare, uscite, borç"
        ),
        ImportField.TYPE to foldAll(
            "type, transaction type, income/expense, income or expense, kind, direction, debit/credit, credit/debit, dr/cr, cr/dr",
            // The kind of business comes last: it says nothing about in or out
            "收/支, 收支, 收支类型, 类型, 交易类型",
            "प्रकार, लेनदेन का प्रकार",
            "tipo, tipo de transacción, tipo de movimiento, tipo de operación",
            "النوع, نوع, نوع العملية, نوع المعاملة, نوع الحركة",
            "type de transaction, type d'opération, sens, nature",
            "ধরন, প্রকার, লেনদেনের ধরন",
            "tipo de transação, tipo de lançamento",
            "тип, тип операции, вид операции, тип транзакции",
            "tipe, jenis, jenis transaksi, tipe transaksi",
            "soll/haben, af bij, dare/avere, d/c, c/d, deb_cred"
        ),
        ImportField.CATEGORY to foldAll(
            "category, category name, categories",
            "类别, 分类, 类目, 交易分类",
            "श्रेणी, वर्ग, कैटेगरी",
            "categoría, rubro",
            "الفئة, فئة, التصنيف, تصنيف, القسم, البند, بند",
            "catégorie, poste",
            "বিভাগ, ক্যাটাগরি, শ্রেণি, শ্রেণী",
            "categoria",
            "категория, статья",
            "kategori"
        ),
        ImportField.SUBCATEGORY to foldAll(
            "subcategory, sub category, subcategory name",
            "子类别, 子分类, 二级分类",
            "उपश्रेणी, उप श्रेणी",
            "subcategoría",
            "الفئة الفرعية, فئة فرعية, التصنيف الفرعي, تصنيف فرعي, التصنيفات الفرعية",
            "sous-catégorie",
            "উপবিভাগ, সাব-ক্যাটাগরি, উপশ্রেণি",
            "подкатегория, субкатегория",
            "subkategori, sub kategori"
        ),
        ImportField.WALLET to foldAll(
            "wallet, account, wallet name, account name, accounts, from account, from wallet, bank account",
            "账户, 帐户, 钱包, 账户名称, 账号",
            "खाता, वॉलेट, बटुआ, खाते का नाम",
            "cuenta, cartera, billetera, monedero, nombre de la cuenta",
            "الحساب, حساب, المحفظة, محفظة, اسم الحساب, اسم المحفظة, من حساب",
            "compte, portefeuille, nom du compte",
            "অ্যাকাউন্ট, ওয়ালেট, হিসাব",
            "conta, carteira, nome da conta",
            "счёт, кошелёк, название счёта, со счёта",
            "akun, rekening, dompet, nama akun"
        ),
        ImportField.OTHER_WALLET to foldAll(
            "to account, to wallet, destination account, account to, target account, receiving account",
            "转入账户, 目标账户",
            "गंतव्य खाता",
            "cuenta destino, cuenta de destino, a cuenta",
            "إلى حساب, إلى الحساب, إلى محفظة, إلى المحفظة, الحساب المستلم",
            "compte destination, compte de destination, vers compte, vers le compte",
            "গন্তব্য অ্যাকাউন্ট",
            "conta destino, conta de destino, para conta",
            "на счёт, счёт назначения, счёт зачисления, на кошелёк",
            "ke akun, ke rekening, ke dompet, akun tujuan, rekening tujuan, dompet tujuan"
        ),
        ImportField.DESCRIPTION to foldAll(
            "description, title, payee, name, merchant, details, transaction details, narrative, narration, particulars, item, " +
                "item or payee, counterparty, purpose, payment reference, reference, note, notes, memo, remarks, comment, comments",
            "描述, 说明, 摘要, 商品, 商户, 交易对方, 交易对手, 备注, 附言",
            "विवरण, शीर्षक, टिप्पणी, नोट",
            "descripción, concepto, detalle, detalles, beneficiario, contraparte, comercio, referencia, nota, notas, observaciones, comentario",
            "الوصف, وصف, البيان, بيان, التفاصيل, تفاصيل, تفاصيل العملية, العنوان, المستفيد, الطرف الآخر, التاجر, شرح, ملاحظة, ملاحظات, " +
                "الملاحظات",
            "libellé, intitulé, détail, détails, bénéficiaire, tiers, commerçant, référence, commentaire, motif",
            "বিবরণ, বর্ণনা, শিরোনাম, প্রাপক, পাল্টা পক্ষ, নোট, মন্তব্য",
            "descrição, histórico, detalhe, detalhes, beneficiário, estabelecimento, título, observação, observações, comentário",
            "описание, название, получатель, контрагент, назначение платежа, детали операции, комментарий, заметка, заметки, примечание",
            "deskripsi, keterangan, uraian, rincian, judul, penerima, pihak lawan, catatan, berita",
            "verwendungszweck, beschreibung, naam omschrijving, omschrijving, mededelingen, descrizione, causale, açıklama"
        ),
        ImportField.CURRENCY to foldAll(
            "currency, currency code, ccy, 币种, 货币, मुद्रा, करेंसी, moneda, divisa, العملة, عملة, رمز العملة, devise, monnaie, মুদ্রা, " +
                "কারেন্সি, moeda, валюта, валюта платежа, валюта операции, mata uang, valuta"
        ),
        // Without "label": in the files of banks that is what the transaction was
        ImportField.TAGS to foldAll(
            "tags, tag, labels, hashtags, 标签, 标记, टैग, टैग्स, लेबल, etiquetas, etiqueta, الوسوم, وسوم, وسم, étiquettes, étiquette, " +
                "mots-clés, mot-clé, ট্যাগ, ট্যাগসমূহ, লেবেল, marcadores, rótulos, метки, метка, теги, тег, ярлыки, penanda"
        ),
        ImportField.FEE to foldAll(
            "fee, fees, fee amount, transaction fee, bank fee, commission, 手续费, 服务费, शुल्क, फीस, comisión, comisiones, الرسوم, رسوم, العمولة, عمولة, " +
                "frais, commissions, ফি, tarifa, comissão, комиссия, biaya, biaya admin, gebühr, gebühren, kosten"
        ),
        ImportField.BALANCE to foldAll(
            "balance, running balance, running bal, account balance, available balance, closing balance, balance after, 余额, 账户余额, शेष, " +
                "शेष राशि, बैलेंस, saldo, الرصيد, رصيد, الرصيد المتبقي, الرصيد بعد العملية, solde, ব্যালেন্স, স্থিতি, остаток, баланс"
        )
    )

    /** In a longer name these say that the column holds something about the word next to them, not the thing itself. */
    private val strangers = setOf("rate", "type", "id", "number", "no", "code", "color", "colour", "icon", "status", "balance", "fee", "foreign", "original", "local")

    /** The account of somebody else, who was paid or has paid. */
    private val others = foldAll(
        "counterparty, payee, beneficiary, recipient, sender, 对方, 对手, प्राप्तकर्ता, contraparte, beneficiario, ordenante, المستفيد, الطرف الآخر, " +
            "bénéficiaire, tiers, émetteur, প্রাপক, beneficiário, favorecido, получателя, отправителя, контрагента, корреспондента, penerima, pengirim, lawan"
    )

    /** Whether the column tells about another currency than that of the account. */
    fun isForeign(name: String): Boolean = fold(name).split(' ').any { it == "foreign" || it == "original" || it == "local" }

    private val inBrackets = Regex("[(（\\[][^)）\\]]*[)）\\]]")

    private val spentNames = foldAll("price, cost, spent, spending").toSet()
    private val wholeNames = foldAll(
        "net amount, net, total, total amount, 总额, neto, importe neto, importe total, الصافي, المبلغ الصافي, المجموع, montant net, total ttc, " +
            "valor líquido, valor total, итого, total bersih, jumlah bersih"
    ).toSet()

    /** Whether amounts in a column of this name can only have been spent. */
    fun isSpent(name: String): Boolean = fold(name) in spentNames

    /** Whether amounts in a column of this name have the fee in them already. */
    fun isWhole(name: String): Boolean = fold(name) in wholeNames

    private fun foldAll(vararg languages: String): List<String> =
        languages.flatMap { it.split(", ") }.map { it.fold() }.distinct()

    /** The name without what is in brackets behind it, as in "Amount (EUR)". Nothing is left of a long text, which is no name. */
    fun fold(name: String): String = if (name.length > MAX_LENGTH) "" else name.replace(inBrackets, " ").fold().ifEmpty { name.fold() }

    /**
     * How well a column name fits a field: the lower the better, and null when it does not. The
     * very words come first, longer names that contain one of them after those.
     */
    fun rank(field: ImportField, name: String): Int? {
        val folded = fold(name)
        if (folded.isEmpty()) return null
        // "Category 1" and "Category 2" are a category and the one below it
        if (field == ImportField.CATEGORY && folded.endsWith(" 1")) return rank(field, folded.dropLast(2))
        if (field == ImportField.SUBCATEGORY && folded.endsWith(" 2")) return rank(ImportField.CATEGORY, folded.dropLast(2))
        val words = names[field] ?: return null
        words.indexOf(folded).let { if (it >= 0) return it }
        // "Account type" and "payment type" are something else, and so is "fee currency"
        if (field == ImportField.TYPE || field == ImportField.FEE) return null
        val parts = folded.split(' ')
        if (field == ImportField.WALLET && others.any { if (it.any { char -> Character.isIdeographic(char.code) }) it in folded else it in parts }) return null
        // "Withdrawal (Dr) / Deposit (Cr)" is one column for both
        val isBoth = listOf(ImportField.MONEY_IN, ImportField.MONEY_OUT).all { side -> names.getValue(side).any { contains(folded, parts, it) } }
        if (isBoth) when (field) {
            ImportField.AMOUNT -> return CONTAINED
            ImportField.MONEY_IN, ImportField.MONEY_OUT -> return null
            else -> Unit
        }
        val best = words.indices.filter { contains(folded, parts, words[it]) }.maxByOrNull { words[it].length } ?: return null
        return CONTAINED + (100 - words[best].length) * 1_000 + best
    }

    /**
     * Gives each field the column whose name fits it best, next to the ones that are [known].
     * [fits] can object to a column because of what is in it.
     */
    fun assign(
        header: List<String>,
        known: Map<ImportField, Int> = emptyMap(),
        fits: (ImportField, Int) -> Boolean = { _, _ -> true }
    ): Map<ImportField, Int> {
        class Option(val field: ImportField, val column: Int, val rank: Int)
        val options = names.keys.flatMap { field ->
            header.indices.mapNotNull { column ->
                rank(field, header[column])?.takeIf { fits(field, column) }?.let { Option(field, column, it) }
            }
        }.sortedBy { it.rank }
            // "Value date" is the very name of one field and only contains the name of another
            .let { all -> all.filter { option -> option.rank < CONTAINED || all.none { it.column == option.column && it.rank < CONTAINED } } }
        val columns = known.toMutableMap()
        val taken = known.values.toMutableSet()
        for (option in options) {
            if (option.field !in columns && taken.add(option.column)) columns[option.field] = option.column
        }
        // Many files have a payee and a note, or a title and details
        options.firstOrNull { it.field == ImportField.DESCRIPTION && it.column !in taken }
            ?.let { columns.putIfAbsent(ImportField.MORE_DESCRIPTION, it.column) }
        return columns
    }

    private fun contains(name: String, parts: List<String>, word: String): Boolean = when {
        // Chinese is written without spaces
        word.any { Character.isIdeographic(it.code) } -> word in name
        parts.any { it in strangers && it !in word } -> false
        else -> " $word " in " $name "
    }

    /** Ranks from here on are for names that only contain a word. */
    private const val CONTAINED = 1_000
    private const val MAX_LENGTH = 80
}
