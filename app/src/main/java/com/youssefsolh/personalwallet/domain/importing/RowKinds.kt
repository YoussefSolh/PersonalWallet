package com.youssefsolh.personalwallet.domain.importing

/** What a word in the type column says about its row. */
enum class RowKind {
    INCOME,
    EXPENSE,

    /** One half of a transfer, or a whole one. The minus or a second wallet says which way the money went. */
    TRANSFER,
    TRANSFER_OUT,
    TRANSFER_IN,

    /** The balance was set or corrected: nothing was earned or spent. */
    BALANCE,
    LEFT_OUT
}

/** Understands the words of the type column in the ten languages of the app. */
internal object RowKinds {

    private val words: Map<String, RowKind> = buildMap {
        fun add(kind: RowKind, vararg languages: String) =
            languages.flatMap { it.split(", ") }.forEach { put(it.fold(), kind) }
        add(
            RowKind.INCOME,
            "income, incomes, credit, credits, cr, c, i, in, money in, paid in, deposit, received",
            "收入, 收, 贷, 贷方, 存入", "आय, आमदनी, जमा, क्रेडिट", "ingreso, ingresos, abono, haber, crédito, entrada",
            "دخل, الدخل, إيراد, إيرادات, إيداع, دائن, وارد", "revenu, revenus, crédit, recette, entrée", "আয়, জমা, ক্রেডিট",
            "receita, receitas", "доход, доходы, приход, поступление, зачисление, пополнение, кредит, прибыль",
            "pemasukan, pendapatan, kredit, masuk"
        )
        add(
            RowKind.EXPENSE,
            "expense, expenses, exp, debit, debits, dr, d, e, out, money out, paid out, withdrawal, spent, spending",
            "支出, 支, 借, 借方, 取出", "व्यय, खर्च, खर्चा, निकासी, डेबिट", "gasto, gastos, cargo, débito, debe, salida, egreso",
            "مصروف, المصروف, مصروفات, مصاريف, نفقة, سحب, مدين, صادر, صرف", "dépense, dépenses, débit, sortie", "ব্যয়, খরচ, ডেবিট, উত্তোলন",
            "despesa, despesas, saída", "расход, расходы, списание, дебет", "pengeluaran, debet, keluar"
        )
        add(
            RowKind.TRANSFER,
            "transfer, transfers, internal transfer, account transfer, t", "转账, 转帐", "ट्रांसफ़र, अंतरण, स्थानांतरण",
            "transferencia, traspaso", "تحويل, تحويل بين الحسابات", "transfert, virement, virement interne", "ট্রান্সফার, স্থানান্তর",
            "transferência", "перевод, переводы"
        )
        add(RowKind.TRANSFER_OUT, "transfer out, transfer-out, outgoing transfer")
        add(RowKind.TRANSFER_IN, "transfer in, transfer-in, incoming transfer")
        add(
            RowKind.BALANCE,
            // The category of such entries in this app and in others, and Bluecoins' type for the balance an account starts with
            "balance adjustment, balance correction, adjust balance, updated total balance, modified bal, initial balance, opening balance, " +
                "starting balance, new account",
            "余额调整, 余额修正, 调整余额", "बैलेंस में सुधार, शेष समायोजन, संतुलन सुधार", "ajuste de saldo, corrección de saldo",
            "تعديل الرصيد, تسوية الرصيد, تصحيح الرصيد", "ajustement du solde, correction de l'équilibre", "ব্যালেন্স সমন্বয়, ভারসাম্য সংশোধন",
            "ajuste de saldo, correção de saldo", "корректировка баланса, коррекция баланса", "penyesuaian saldo, koreksi keseimbangan"
        )
    }

    /** Null when the word is not known. */
    fun of(word: String): RowKind? = words[word.fold()]
}
