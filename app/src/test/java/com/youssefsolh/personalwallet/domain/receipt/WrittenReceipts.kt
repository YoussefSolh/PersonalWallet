package com.youssefsolh.personalwallet.domain.receipt

/** Made-up receipts in ten languages, written after the rules by the same author. */
internal val writtenReceipts: List<TestReceipt> = listOf(
    TestReceipt(
        "23.87", "2026-12-14", "USD", """
        GREEN LEAF GROCERS
        Store #0412 Reg 3
        12/14/26 5:42 PM
        ORG BANANAS 1.29 F
        2 @ 3.99
        YOGURT 7.98 F
        DETERGENT 12.49 T
        SUBTOTAL 21.76
        TAX 1 9.70% 2.11
        TOTAL 23.87
        MASTERCARD TEND 23.87
        CHANGE DUE 0.00
        # ITEMS SOLD 4
        """
    ),
    TestReceipt(
        "58.30", "2026-11-28", "USD", """
        THE OLD MILL DINER
        Nov 28, 2026 8:15 PM
        Server: Kim Table 12
        2 Burger 27.00
        1 Salad 11.50
        3 Soda 9.75
        Subtotal 48.25
        Tax 4.05
        Total 52.30
        Tip 6.00
        Total 58.30
        Visa ************4410
        """
    ),
    TestReceipt(
        "14.35", "2026-12-03", "GBP", """
        RIVERSIDE CHEMIST
        VAT No GB 000 0000 00
        03/12/2026 11:08
        Plasters 2.85
        Shampoo 4.50
        Vitamins 7.00
        BALANCE DUE 14.35
        CASH 20.00
        CHANGE 5.65
        You have earned 14 points
        """
    ),
    TestReceipt(
        null, "2026-12-20", "USD", """
        CITY PARKING
        Ticket 004418
        Entry 20-12-2026 09:12
        Rate 3.50 per hour
        Please pay at the machine
        """
    ),
    TestReceipt(
        "31.45", "2026-12-05", "EUR", """
        BAR LA PLAZA
        NIF B00000000
        05/12/2026 14:31
        2 Menú del día 25,00
        1 Vino 4,20
        1 Café 2,25
        TOTAL (IVA INCLUIDO) 31,45 €
        Base 28,59 IVA 10% 2,86
        Entregado 50,00
        Cambio 18,55
        """
    ),
    TestReceipt(
        "12.10", "2026-12-19", "EUR", """
        FERRETERÍA LÓPEZ
        Factura simplificada T-00291
        19-12-2026
        Tornillos 3,50
        Cinta 6,50
        Base Imp. 10,00
        Cuota IVA 21% 2,10
        TOTAL 12,10
        Pagado con tarjeta 12,10
        """
    ),
    TestReceipt(
        "845.50", "2026-12-11", "MXN", """
        ABARROTES DOÑA ROSA
        RFC XXXX000000XX0
        11/12/2026 18:20
        Arroz 5kg ${'$'} 245.50
        Aceite ${'$'} 600.00
        TOTAL ${'$'} 845.50
        EFECTIVO ${'$'} 1,000.00
        SU CAMBIO ${'$'} 154.50
        ARTICULOS 2
        """
    ),
    TestReceipt(
        "7.80", "2026-12-01", "EUR", """
        CAFETERÍA NORTE
        1 dic 2026 09:05
        Tostada 3,20
        Zumo 4,60
        A PAGAR 7,80
        Propina no incluida
        """
    ),
    TestReceipt(
        "42.17", "2026-12-12", "EUR", """
        SUPER U VILLAGE
        12/12/2026 17:55
        JAMBON 4,85
        FROMAGE BLANC 2,32
        VIN ROUGE 35,00
        3 ARTICLES
        TOTAL A PAYER 42,17 EUR
        CB SANS CONTACT 42,17 EUR
        TVA 20% HT 35,14 TVA 7,03 TTC 42,17
        """
    ),
    TestReceipt(
        "27.50", "2026-12-06", "EUR", """
        LE BISTROT
        Table 4 2 couverts
        06/12/26 13:10
        2 Plat du jour 25,00
        1 Café 2,50
        Total 27,50
        dont TVA 10% 2,50
        Merci
        """
    ),
    TestReceipt(
        "9.90", "2026-12-22", "EUR", """
        PHARMACIE DU PARC
        Le 22/12/2026
        SIROP 9,90
        Montant total 9,90
        Part assurance 0,00
        Règlement espèces 10,00
        Rendu 0,10
        """
    ),
    TestReceipt(
        "65.00", "2026-12-18", "EUR", """
        GARAGE MARTIN
        Date : 18/12/2026
        Main d oeuvre 40,00
        Filtre 14,17
        Total H.T. 54,17
        T.V.A. 20% 10,83
        Total T.T.C. 65,00
        """
    ),
    TestReceipt(
        "37.40", "2026-12-10", "BRL", """
        PADARIA BOA VISTA
        CNPJ 00.000.000/0001-00
        10/12/2026 07:48:12
        001 PAO FRANCES 0,520 KG X 18,90 9,83
        002 CAFE 27,57
        QTD. TOTAL DE ITENS 2
        VALOR TOTAL R${'$'} 37,40
        FORMA DE PAGAMENTO VALOR PAGO
        Cartão de Débito 37,40
        Tributos Totais Incidentes 5,61
        """
    ),
    TestReceipt(
        "18.95", "2026-12-08", "EUR", """
        CAFÉ DO CAIS
        Contribuinte 000000000
        2026-12-08 10:22
        Tosta mista 4,50
        Bitoque 14,45
        TOTAL 18,95
        IVA 13% 2,18
        Multibanco 18,95
        ATCUD:ABC-123
        """
    ),
    TestReceipt(
        "112.00", "2026-12-23", "BRL", """
        FARMÁCIA VIDA
        23/12/2026
        Antitérmico 32,00
        Vitamina D 90,00
        Total bruto 122,00
        Descontos 10,00
        Total líquido 112,00
        Dinheiro 150,00
        Troco 38,00
        """
    ),
    TestReceipt(
        null, "2026-12-15", "BRL", """
        OFICINA SILVA
        15/12/2026
        ORÇAMENTO
        Pneu 320,00
        Alinhamento 80,00
        Validade: 30/01/2027
        """
    ),
    TestReceipt(
        "87500", "2026-12-17", "IDR", """
        WARUNG SEDERHANA
        17/12/2026 12:30
        2 Nasi goreng 50.000
        1 Ayam bakar 27.500
        2 Es teh 10.000
        Total Rp 87.500
        Bayar 100.000
        Kembalian 12.500
        """
    ),
    TestReceipt(
        "143190", "2026-12-09", "IDR", """
        MINIMARKET CERIA
        09.12.26-19:44
        DETERJEN 1 45.900
        SUSU UHT 2 39.800
        BERAS 1 58.500
        HARGA JUAL 144.200
        ANDA HEMAT 1.010
        TOTAL BELANJA 143.190
        TUNAI 150.000
        KEMBALI 6.810
        """
    ),
    TestReceipt(
        "231000", "2026-12-21", "IDR", """
        KEDAI KOPI SENJA
        21 Desember 2026
        Latte x4 160.000
        Croissant x2 50.000
        Subtotal 210.000
        PB1 10% 21.000
        Grand Total 231.000
        QRIS 231.000
        """
    ),
    TestReceipt(
        null, "2026-12-02", "IDR", """
        BENGKEL JAYA
        02/12/2026
        Oli mesin 85.000
        Uang muka 50.000
        Sisa 35.000
        """
    ),
    TestReceipt(
        "1284.60", "2026-12-13", "RUB", """
        ООО РОМАШКА
        КАССОВЫЙ ЧЕК ПРИХОД
        13.12.2026 18:07
        1. Сыр российский 1 x 684.60 =684.60
        2. Масло 2 x 300.00 =600.00
        ИТОГ =1284.60
        БЕЗНАЛИЧНЫМИ =1284.60
        СУММА НДС 10% =116.78
        ФН 0000000000000000
        """
    ),
    TestReceipt(
        "560.00", "2026-12-24", "RUB", """
        КАФЕ УЮТ
        24.12.26 13:20
        Борщ 210.00
        Пельмени 350.00
        Всего: 560.00
        НАЛИЧНЫМИ 1000.00
        СДАЧА 440.00
        """
    ),
    TestReceipt(
        "950.00", "2026-12-07", "RUB", """
        АПТЕКА
        07.12.2026
        Витамин С 1 100,00
        Скидка 150,00
        Итого к оплате 950,00
        Картой 950,00
        """
    ),
    TestReceipt(
        "89.90", "2026-12-16", "RUB", """
        ТАБАК ПРЕССА
        16 декабря 2026 08:11
        Газета 89.90
        ИТОГО 89.90
        Получено 100.00
        Сдача 10.10
        """
    ),
    TestReceipt(
        "57.50", "2026-12-11", "SAR", """
        مطعم الواحة
        فاتورة ضريبية مبسطة
        التاريخ 11/12/2026 20:14
        شاورما 30.00
        عصير 20.00
        الإجمالي غير شامل الضريبة 50.00
        ضريبة القيمة المضافة 15% 7.50
        الإجمالي شامل الضريبة 57.50
        مدى 57.50
        """
    ),
    TestReceipt(
        "185.25", "2026-12-04", "SAR", """
        سوبر ماركت المدينة
        ٠٤/١٢/٢٠٢٦
        أرز ١٢٠٫٢٥
        زيت ٦٥٫٠٠
        الاجمالى ١٨٥٫٢٥
        المدفوع ٢٠٠٫٠٠
        الباقى ١٤٫٧٥
        """
    ),
    TestReceipt(
        "4.750", "2026-12-20", "KWD", """
        مقهى البحر
        2026-12-20 09:30
        قهوة تركية 1.500
        كعك 3.250
        المبلغ الإجمالي 4.750 د.ك
        كي نت 4.750
        """
    ),
    TestReceipt(
        null, "2026-12-18", "SAR", """
        مغسلة النظافة
        18-12-2026
        ثوب 5.00
        بشت 15.00
        موعد الاستلام 21-12-2026
        """
    ),
    TestReceipt(
        "472.50", "2026-12-09", "INR", """
        गुप्ता जनरल स्टोर
        दिनांक 09-12-2026
        चावल 250.00
        दाल 200.00
        कर योग्य राशि 450.00
        CGST 2.5% 11.25
        SGST 2.5% 11.25
        कुल राशि ₹472.50
        नकद 500.00
        वापस 27.50
        """
    ),
    TestReceipt(
        "1250.00", "2026-12-15", "INR", """
        अन्नपूर्णा भोजनालय
        15/12/2026
        थाली 5 x 250.00 1,250.00
        कुल योग 1,250.00
        यूपीआई 1,250.00
        """
    ),
    TestReceipt(
        "340.00", "2026-12-03", "INR", """
        FRESH MART
        Date 03/12/2026
        Atta 5kg 210.00
        Ghee 130.00
        Net Payable 340.00
        UPI 340.00
        """
    ),
    TestReceipt(
        null, "2026-12-22", "INR", """
        मेडिकल स्टोर
        22/12/2026
        दवा 85.00
        एडवांस 50.00
        """
    ),
    TestReceipt(
        "615.00", "2026-12-12", "BDT", """
        মায়ের দোয়া স্টোর
        তারিখ ১২/১২/২০২৬
        চাল ৪৫০.০০
        ডাল ১৬৫.০০
        মোট টাকা ৬১৫.০০
        জমা ১০০০.০০
        ফেরত ৩৮৫.০০
        """
    ),
    TestReceipt(
        "294.00", "2026-12-06", "BDT", """
        SHOPNO BAZAR
        06/12/2026
        দুধ 90.00
        ডিম 190.00
        সাবটোটাল 280.00
        ভ্যাট 5% 14.00
        নেট পরিশোধযোগ্য 294.00
        নগদ 300.00
        ফেরত 6.00
        """
    ),
    TestReceipt(
        "780.00", "2026-12-21", "BDT", """
        ঢাকা রেস্তোরাঁ
        ২১-১২-২০২৬
        বিরিয়ানি ৭৮০.০০
        সর্বমোট ৭৮০.০০
        বিকাশ ৭৮০.০০
        """
    ),
    TestReceipt(
        null, "2026-12-19", "BDT", """
        লন্ড্রি
        ১৯/১২/২০২৬
        শার্ট ৪০.০০
        প্যান্ট ৫০.০০
        """
    ),
    TestReceipt(
        "86.40", "2026-12-14", "CNY", """
        好邻居超市
        2026年12月14日 18:22
        牛奶 2 25.60
        大米 1 60.80
        总数量 3
        合计金额 86.40
        微信支付 86.40
        会员积分 86
        """
    ),
    TestReceipt(
        "158.00", "2026-12-10", "CNY", """
        老街火锅
        2026-12-10 19:40
        锅底 48.00
        肥牛 130.00
        消费合计 178.00
        优惠 20.00
        实付 158.00
        支付宝 158.00
        """
    ),
    TestReceipt(
        "35.00", "2026-12-25", "CNY", """
        出租车发票
        日期 2026/12/25
        里程 8.2
        金额 35.00元
        """
    ),
    TestReceipt(
        null, "2026-12-05", "CNY", """
        干洗店
        2026-12-05
        大衣 45.00
        押金 100.00
        """
    )
)
