package com.youssefsolh.personalwallet.receipts

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random

/** A made-up receipt with what is on it, drawn as a photo of a piece of paper that lies on a table. [day] is counted from 1970. */
class DrawnReceipt(val language: String, val currency: String, val decimals: Int, val total: BigDecimal?, val day: Long, val lines: List<Pair<String, String?>>) {

    /** [scale] 1 is a receipt that fills a photo of 1100 by 1500 pixels. Every [seed] is another photo: turned, darker, paler, in other letters. */
    fun photo(seed: Int, scale: Float = 1f): ByteArray {
        val random = Random(seed)
        val width = (1100 * scale).toInt()
        val height = (1500 * scale).toInt()
        val photo = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val shade = random.nextInt(200, 250)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = grey(random.nextInt(20, 90))
            typeface = Typeface.create(listOf(Typeface.MONOSPACE, Typeface.SANS_SERIF, Typeface.SERIF)[random.nextInt(3)], if (random.nextInt(4) == 0) Typeface.BOLD else Typeface.NORMAL)
            textSize = random.nextInt(34, 44) * scale
        }
        Canvas(photo).apply {
            drawColor(grey(random.nextInt(40, 130)))
            rotate(random.nextInt(-50, 51) / 10f, width / 2f, height / 2f)
            val left = 90 * scale
            val right = width - left
            drawRect(left, 60 * scale, right, height - 60 * scale, Paint().apply { color = grey(shade) })
            lines.forEachIndexed { place, (name, amount) ->
                val y = (160 + place * 72) * scale
                val (atName, atAmount) = if (language == "ar") right - 40 * scale to left + 40 * scale else left + 40 * scale to right - 40 * scale
                ink.textAlign = if (amount == null) Paint.Align.CENTER else if (language == "ar") Paint.Align.RIGHT else Paint.Align.LEFT
                drawText(name, if (amount == null) width / 2f else atName, y, ink)
                ink.textAlign = if (language == "ar") Paint.Align.LEFT else Paint.Align.RIGHT
                if (amount != null) drawText(amount, atAmount, y, ink)
            }
        }
        return ByteArrayOutputStream().also { photo.compress(Bitmap.CompressFormat.JPEG, 70, it) }.toByteArray().also { photo.recycle() }
    }

    private fun grey(value: Int) = Color.rgb(value, value, value)

    /** What a kind of shop in one country writes. */
    private class Shop(
        val language: String, val currency: String, val decimals: Int, val name: String, val things: List<String>, val subtotal: String, val tax: String,
        val total: String, val cash: String, val change: String, val card: String, val date: String, val amount: (BigDecimal) -> String
    )

    companion object {
        private fun two(number: Int) = number.toString().padStart(2, '0')
        private fun comma(amount: BigDecimal) = String.format(Locale.GERMANY, "%,.2f", amount)
        private fun point(amount: BigDecimal) = String.format(Locale.US, "%,.2f", amount)

        private val shops = listOf(
            Shop("en", "GBP", 2, "HILLSIDE STORES", listOf("Tea", "Butter", "Pasta", "Eggs", "Rice"), "Net amount", "VAT 20%", "BALANCE DUE", "Cash tendered", "Change", "Mastercard", "dd/MM/yyyy", ::point),
            Shop("es", "EUR", 2, "ALIMENTACIÓN RUIZ", listOf("Aceite", "Huevos", "Arroz", "Tomate", "Yogur"), "Base imponible", "IVA 21%", "TOTAL", "Entregado", "Cambio", "Tarjeta", "dd-MM-yyyy", ::comma),
            Shop("fr", "EUR", 2, "MARCHÉ DES HALLES", listOf("Beurre", "Riz", "Œufs", "Tomates", "Yaourt"), "Sous-total", "TVA 20%", "TOTAL À PAYER", "Espèces", "Rendu", "Carte bancaire", "dd/MM/yyyy", ::comma),
            Shop("pt", "BRL", 2, "EMPÓRIO DO BAIRRO", listOf("Arroz", "Ovos", "Tomate", "Iogurte", "Óleo"), "Subtotal", "Tributos", "TOTAL", "Dinheiro", "Troco", "Cartão de débito", "dd/MM/yyyy", ::comma),
            Shop("id", "IDR", 0, "TOKO SUMBER REJEKI", listOf("Beras", "Telur", "Minyak", "Tomat", "Teh"), "Subtotal", "PPN 11%", "TOTAL", "Tunai", "Kembali", "Kartu Debit", "dd-MM-yyyy", { String.format(Locale.GERMANY, "%,d", it.toInt()) }),
            Shop("ar", "SAR", 2, "أسواق الريف", listOf("أرز", "بيض", "زيت", "طماطم", "شاي"), "المجموع الفرعي", "ضريبة القيمة المضافة", "الإجمالي", "نقدا", "الباقي", "بطاقة مدى", "dd/MM/yyyy", ::point)
        )

        /** Always the same one for a [number]. One of ten has no total. */
        fun of(number: Int, today: Long): DrawnReceipt {
            val random = Random(number * 7_919 + 13)
            val shop = shops[number % shops.size]
            val step = if (shop.decimals == 0) BigDecimal(500) else BigDecimal("0.01")
            val things = shop.things.shuffled(random).take(random.nextInt(2, 6)).map { it to step * BigDecimal(random.nextInt(3, if (shop.decimals == 0) 120 else 4_800)) }
            val sum = things.fold(BigDecimal.ZERO) { all, (_, price) -> all + price }
            val day = today - random.nextLong(0, 90)
            val date = SimpleDateFormat(shop.date, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(day * 24 * 60 * 60 * 1000))
            val lines = mutableListOf<Pair<String, String?>>(shop.name to null, date + "  " + two(random.nextInt(8, 21)) + ":" + two(random.nextInt(60)) to null)
            things.forEach { (name, price) -> lines += name to shop.amount(price) }
            val hasTax = random.nextBoolean()
            val tax = if (hasTax) step * (sum / step / BigDecimal(10)).toBigInteger().toBigDecimal() else BigDecimal.ZERO
            if (hasTax) lines += listOf(shop.subtotal to shop.amount(sum), shop.tax to shop.amount(tax))
            val total = (sum + tax).takeIf { random.nextInt(10) > 0 }
            if (total != null) {
                lines += shop.total to shop.amount(total)
                val note = if (shop.decimals == 0) BigDecimal(100_000) else BigDecimal(50)
                if (random.nextBoolean()) {
                    val given = note * ((total / note).toBigInteger().toBigDecimal() + BigDecimal.ONE)
                    lines += listOf(shop.cash to shop.amount(given), shop.change to shop.amount(given - total))
                } else {
                    lines += shop.card to shop.amount(total)
                }
            }
            return DrawnReceipt(shop.language, shop.currency, shop.decimals, total, day, lines)
        }
    }
}
