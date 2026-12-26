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
            "pemasukan, pendapatan, kredit, masuk",
            // German, Dutch and Italian
            "haben, gutschrift, bij, avere, entrata"
        )
        add(
            RowKind.EXPENSE,
            "expense, expenses, exp, debit, debits, dr, d, e, out, money out, paid out, withdrawal, spent, spending",
            "支出, 支, 借, 借方, 取出", "व्यय, खर्च, खर्चा, निकासी, डेबिट", "gasto, gastos, cargo, débito, debe, salida, egreso",
            "مصروف, المصروف, مصروفات, مصاريف, نفقة, سحب, مدين, صادر, صرف", "dépense, dépenses, débit, sortie", "ব্যয়, খরচ, ডেবিট, উত্তোলন",
            "despesa, despesas, saída", "расход, расходы, списание, дебет", "pengeluaran, debet, keluar",
            "soll, lastschrift, belastung, af, dare, uscita"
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

/** The words with which banks mark a line that they have not booked yet, in the ten languages of the app and some others. */
internal object PendingWords {

    private val words: Set<String> = (
        "pending, not posted, unposted, authorized, authorised, authorization, authorisation, processing, in process, uncleared, not booked, " +
            "待处理, 处理中, 未入账, 待入账, लंबित, प्रक्रियाधीन, pendiente, en proceso, en trámite, retenido, " +
            "معلق, معلقة, قيد الانتظار, قيد التنفيذ, قيد المعالجة, تحت التنفيذ, محجوز, en attente, en cours, à venir, autorisation, " +
            "অপেক্ষমাণ, প্রক্রিয়াধীন, পেন্ডিং, pendente, em processamento, a confirmar, " +
            "в обработке, ожидает, ожидается, в ожидании, холд, не проведено, tertunda, tertahan, dalam proses, menunggu, " +
            "vorgemerkt, vormerkung, umsatz vorgemerkt, in attesa, in behandeling, bekliyor, oczekująca"
        ).split(", ").map { it.fold() }.toSet()
    private val longest = words.maxOf { it.length } + 6

    // The same few words come again and again, and folding a hundred thousand of them takes a while
    private val first: Set<Char> = words.map { it.first() }.toSet()

    fun isOne(text: String): Boolean =
        text.length in 2..longest && text.first().isLetter() && (text.first().lowercaseChar() in first || text.first().code > 0x7F) && text.fold() in words

    /** "PENDING - LIDL" */
    fun begins(text: String): Boolean {
        val end = text.indexOfFirst { it == '-' || it == ':' || it == '*' || it == '(' }
        return end > 0 && isOne(text.substring(0, end).trim())
    }
}

/** The words with which banks mark a line that never happened: a card that was refused, a payment that did not go through. */
internal object DeclinedWords {

    // Nothing that stands for money that came back: then it has gone out before, and has a line of its own
    private val words: Set<String> = (
        "declined, reverted, failed, rejected, denied, refused, cancelled, canceled, void, voided, unsuccessful, not completed, expired, " +
            "交易关闭, 交易失败, 支付失败, 已关闭, 已取消, 已撤销, 已拒绝, 失败, अस्वीकृत, अस्वीकार, रद्द, विफल, असफल, " +
            "rechazado, rechazada, cancelado, cancelada, anulado, anulada, denegado, denegada, fallido, fallida, " +
            "مرفوض, مرفوضة, ملغى, ملغي, ملغاة, فشل, فاشل, فاشلة, refusé, refusée, annulé, annulée, rejeté, rejetée, échoué, échouée, échec, " +
            "বাতিল, প্রত্যাখ্যাত, ব্যর্থ, recusado, recusada, negado, negada, falhou, não autorizado, não autorizada, " +
            "отклонено, отклонена, отклонен, отменено, отменена, отменен, неуспешно, не выполнено, не выполнена, ошибка, " +
            "gagal, ditolak, dibatalkan, batal, abgelehnt, fehlgeschlagen, geweigerd, mislukt, rifiutato, rifiutata, reddedildi, odrzucona"
        ).split(", ").map { it.fold() }.toSet()
    private val longest = words.maxOf { it.length } + 6
    private val first: Set<Char> = words.map { it.first() }.toSet()

    fun isOne(text: String): Boolean =
        text.length in 2..longest && (text.first().lowercaseChar() in first || text.first().code > 0x7F) && text.fold() in words
}
