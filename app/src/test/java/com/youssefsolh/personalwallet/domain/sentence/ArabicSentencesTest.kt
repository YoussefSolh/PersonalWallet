package com.youssefsolh.personalwallet.domain.sentence

import com.youssefsolh.personalwallet.domain.model.TransactionType.EXPENSE
import com.youssefsolh.personalwallet.domain.model.TransactionType.INCOME
import org.junit.After
import org.junit.Test

class ArabicSentencesTest {

    private val context = SentenceCheck.context(
        NamedWallet("cash", "الكاش", "EGP"), NamedWallet("visa", "فيزا البنك الأهلي", "EGP"), NamedWallet("dollars", "حساب الدولار", "USD"),
        categories = SentenceCheck.expenses(
            "food" to "الطعام", "coffee" to "القهوة والوجبات الخفيفة", "transport" to "المواصلات", "bills" to "الفواتير", "groceries" to "البقالة"
        ) + SentenceCheck.income("income_salary" to "راتب", "income_gift" to "هدية"),
        currencies = listOf(NamedCurrency("EGP", "ج.م"), NamedCurrency("USD", "US$"))
    )
    private val check = SentenceCheck("ar", context)
    private val kuwait = SentenceCheck(
        "ar",
        SentenceCheck.context(NamedWallet("w", "محفظتي", "KWD"), currencies = listOf(NamedCurrency("KWD", "د.ك", 3)), decimalSeparator = '٫', groupingSeparator = '٬')
    )

    @After
    fun showProblems() {
        check.done()
        kuwait.done()
    }

    @Test
    fun `a whole sentence fills in every field`() {
        check.expect("قهوة ٣٫٥٠ امبارح كاش", "3.50", "قهوة", 1, "cash", category = "coffee")
        check.expect("دفعت 50 جنيه بنزين امبارح بالكاش", "50.00", "بنزين", 1, "cash", "EGP", EXPENSE)
        check.expect("غداء بخمسين جنيه يوم الجمعة #عمل", "50.00", "غداء", 5, currency = "EGP", tags = listOf("عمل"))
        check.expect("اشتريت خبز وحليب ب 35", "35.00", "خبز وحليب", type = EXPENSE)
        check.expect("تاكسي 40 من حساب الدولار", "40.00", "تاكسي", wallet = "dollars")
        check.expect("غداء 5 دنانير كويتية", "5.000", "غداء", currency = "KWD")
        check.expect("غداء 5 دينار أردني بالبطاقة", "5.000", "غداء بالبطاقة", currency = "JOD")
        check.expect("راتب 5000", "5000.00", "راتب", type = INCOME, category = "income_salary")
        check.expect("مواصلات 20 أول امبارح", "20.00", "مواصلات", 2, category = "transport")
    }

    @Test
    fun `one amount is taken, and none when it is not clear`() = check.amounts(
        "قهوة ٣٥" to "35.00", "شاي 5ج" to "5.00", "شاي ب5" to "5.00", "شاي بـ 5" to "5.00", "باص 42 7" to "7.00", "2 قهوة 70" to "70.00",
        "غداء 1,250.50" to "1250.50", "إيجار ٣٬٥٠٠" to "3500.00", "مشتريات ٣٥٫٧٥ ج.م" to "35.75", "50 قرش لبان" to "0.50", "خمسين قرش" to "0.50",
        "غداء لـ 3 أشخاص 240" to "240.00", "2 كيلو تفاح 80" to "80.00", "2 كيلو تفاح" to null, "حذاء مقاس 42 ب 600" to "600.00", "عشاء الساعة 8 120" to "120.00",
        "حذاء 60 بدل 80" to "60.00", "هدية 200 من الكاش يوم 12" to "200.00", "هدية ب 200 كاش يوم 12" to "200.00", "غداء 100 و 10 بقشيش" to null, "غداء 100 أو 120" to null, "غداء بين 100 و 120" to null, "غداء بين 100 و120" to null, "قهوة 35 يوم الجمعة" to "35.00", "قهوة 35 اليوم" to "35.00",
        "قهوة 35 يوم 5 ديسمبر" to "35.00", "غداء 100 والبقشيش" to null, "خبز 20 بالمئة خصم 5" to "5.00", "قهوة 3 جنيه ونص" to "3.50", "تاكسي 50" to "50.00",
        "مية معدنية 10" to "10.00", "عصير" to null, "المجموع 300 خضار 100" to "300.00", "100 جنيه كهرباء" to "100.00", "$20 كتاب" to "20.00",
        "20 دولار كتاب" to "20.00"
    )

    @Test
    fun `numbers are understood as words`() = check.amounts(
        "غداء خمسة وعشرين جنيه" to "25.00", "غداء خمسة وعشرين" to "25.00", "بنزين مئتين وخمسين" to "250.00", "بنزين ميتين وخمسين جنيه" to "250.00",
        "إيجار ثلاثة آلاف وخمسمئة" to "3500.00", "إيجار تلات تلاف جنيه" to "3000.00", "قهوة تلاتة ونص" to "3.50", "قهوة خمسة وربع" to "5.25",
        "ألف جنيه كهرباء" to "1000.00", "ألف ومئتين جنيه" to "1200.00", "ألفين جنيه" to "2000.00", "مية وعشرين جنيه" to "120.00", "شاي بعشرة" to "10.00",
        "ثلاثمائة وخمسة وأربعون جنيها" to "345.00", "خمستاشر جنيه" to "15.00", "عشرة آلاف" to "10000.00", "اتنين قهوة بستين" to "60.00", "واحد شاي" to null,
        "نص كيلو لحمة ب 200" to "200.00", "مليون ونص" to "1500000.00"
    )

    @Test
    fun `days are in the past`() = check.days(
        "قهوة 5 اليوم" to 0, "قهوة 5 النهاردة" to 0, "قهوة 5 أمس" to 1, "قهوة 5 إمبارح" to 1, "قهوة 5 أول أمس" to 2, "قهوة 5 يوم الاثنين" to 2,
        "قهوة 5 الخميس اللي فات" to 6, "قهوة 5 قبل 3 أيام" to 3, "قهوة 5 منذ أسبوع" to 7, "قهوة 5 يوم 5" to 11, "قهوة 5 5 ديسمبر" to 11,
        "قهوة 5 بكرة" to null, "قهوة 5 25/12/2025" to 356, "قهوة 20 يوم ٢٨" to 18, "قهوة 7" to null
    )

    @Test
    fun `income only when it is said`() = check.types(
        "استلمت 500 من احمد" to INCOME, "قبضت المرتب 8000" to INCOME, "دفعت 50" to null, "هدية 50" to null, "+200" to INCOME, "جالي 300" to INCOME
    )

    @Test
    fun `what the form cannot do is said`() = check.others(
        "حولت 500 للتوفير" to OtherKind.TRANSFER, "سلفت احمد 200" to OtherKind.DEBT, "رسوم تحويل 5" to null, "سحبت 1000 من البنك" to OtherKind.TRANSFER
    )

    @Test
    fun `a dinar has three decimals`() = kuwait.amounts(
        "قهوة ١٫٥٠٠" to "1.500", "قهوة 1.500" to "1.500", "قهوة 1,500" to null, "شاي 250 فلس" to "0.250", "غداء دينار ونص" to null, "غداء 3 دنانير" to "3.000",
        "إيجار 1,250.500" to "1250.500"
    )
}
