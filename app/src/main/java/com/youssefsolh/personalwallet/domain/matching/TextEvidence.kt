package com.youssefsolh.personalwallet.domain.matching

import com.youssefsolh.personalwallet.domain.importing.fold

/**
 * Whether the text of a bank and what the user wrote speak of the same: "LIDL SAGT DANKE 4711" and "Lidl". What the texts
 * don't say proves nothing, because most people write something else than their bank.
 */
internal class TextEvidence(lines: List<BankLine>) {

    /** Words that stand in many lines, "card payment" for example, say nothing about one of them. */
    private val common: Set<String>

    init {
        val counts = HashMap<String, Int>()
        for (line in lines) words(line.text.fold()).distinct().forEach { counts.merge(it, 1, Int::plus) }
        val many = maxOf(2, lines.size / 10)
        common = counts.filterValues { it > many }.keys
    }

    /** The words that [own] is known by, or null when it has none. */
    inner class Own(written: List<String>) {
        constructor(own: OwnUnit) : this(own.entries.map { it.text })
        constructor(text: String) : this(listOf(text))

        private val texts = written.map { it.fold() }.filter { it.isNotEmpty() }.distinct()
        private val words = texts.map { text -> words(text).filter { it !in common && it !in GENERAL } }.filter { it.isNotEmpty() }

        fun isIn(line: Bank): Boolean = texts.any { it == line.text && it.any(Char::isLetter) && line.words.any { word -> word !in common } } ||
            words.any { wanted -> wanted.all { word -> line.has(word) } }
    }

    class Bank(line: BankLine) {
        val text = line.text.fold()
        val words = words(text).toSet()

        fun has(word: String): Boolean = word in words || if (isWithoutSpaces(word)) word in text else word.length >= 5 && words.any { it.startsWith(word) }
    }

    private companion object {
        fun words(text: String): List<String> =
            text.split(' ').filter { word -> word.any { it.isLetter() } && (word.length >= 3 || isWithoutSpaces(word) && word.length >= 2) }

        /** Chinese is written without spaces. */
        fun isWithoutSpaces(word: String): Boolean = word.any { Character.isIdeographic(it.code) }

        /** What a statement of three lines can't show to be common. */
        val GENERAL: Set<String> = listOf(
            "card payment purchase transfer debit credit bank visa mastercard maestro atm pos cash withdrawal fee shop store market online",
            "支付 消费 转账 银行 刷卡 取款", "कार्ड भुगतान ट्रांसफ़र बैंक नकद", "pago tarjeta compra transferencia banco efectivo tienda",
            "بطاقة دفع شراء تحويل بنك نقد سحب", "carte paiement achat virement banque retrait magasin", "কার্ড পেমেন্ট ট্রান্সফার ব্যাংক নগদ",
            "pagamento cartão compra transferência banco dinheiro loja", "карта оплата покупка перевод банк наличные магазин",
            "kartu pembayaran pembelian transfer bank tunai toko"
        ).flatMap { it.split(' ') }.map { it.fold() }.toSet()
    }
}
