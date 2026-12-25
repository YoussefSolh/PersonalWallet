package com.youssefsolh.personalwallet.domain.importing

/** The names of the built-in categories in every language of the app, by the id of the category. */
fun interface BuiltInCategoryNames {
    fun get(): Map<String, Set<String>>
}

/**
 * What other apps and people call the built-in categories, besides the names these have here.
 *
 * Only names for the same thing. "Taxi" is no "Transportation": whoever kept the two apart wants
 * to go on doing so, and gets a category of that name.
 */
internal object CategoryAliases {

    /** Categories for everything that fits nowhere else. Below another category such a name says nothing at all. */
    val catchAll: Set<String> by lazy {
        foldAll(
            "general, misc, miscellaneous, various, uncategorized, missing, 杂项, 日常杂项, विविध, varios, sin clasificar, متفرقات, متنوع, divers, " +
                "বিবিধ, diversos, разное, остальное, serba serbi"
        ) + byId.getValue("income_other") + byId.getValue("expense_other")
    }

    private fun foldAll(names: String): Set<String> = names.split(", ").mapTo(HashSet()) { it.fold() }

    val byId: Map<String, Set<String>> by lazy { words.mapValues { foldAll(it.value) } }

    private val words = mapOf(
        "income_salary" to "wage, wages, wage invoices, paycheck, payroll, salary income, 薪水, 薪资, 工资收入, सैलरी, तनख्वाह, sueldo, nómina, " +
            "الراتب, مرتب, رواتب, salaires, paie, মাইনে, ordenado, holerite, оклад, заработная плата, gajian, upah",
        "income_freelance" to "freelancing, side job, side hustle, 兼职, 副业, trabajo extra, freelance, عمل إضافي, عمل مستقل, autônomo, " +
            "подработка, kerja sampingan",
        "income_investment" to "investments, dividend, dividends, interests dividends, investment income, " +
            "capital gains, 理财, 理财收益, 股息, inversión, dividendos, استثمارات, أرباح, investissements, " +
            "dividendes, investimento, rendimentos, дивиденды, инвестиция, dividen",
        "income_interest" to "interest, interests, interest money, interest income, bank interest, 利息, 利息收入, ब्याज, intereses, فوائد, فائدة, intérêts, " +
            "সুদ, juros, проценты, bunga, bunga bank",
        "income_gift" to "gifts, gift received, present, presents, 礼物, 红包, 收礼, तोहफ़ा, regalos, هدايا, cadeaux, presentes, подарки, kado",
        "income_bonus" to "bonuses, award, awards, prize, tip, tips, 奖励, bonificación, premio, premios, مكافآت, bonus, primes, bônus, prêmio, " +
            "премии, бонус, бонусы, THR",
        "income_rental" to "rent, rental, lending renting, 房租收入, 房租, किराया, alquiler, alquileres, إيجار, الإيجار, loyer, loyers, ভাড়া, aluguel, " +
            "aluguéis, аренда, сдача в аренду, sewa",
        "income_refund" to "refunds, refunds tax purchase, reimbursement, reimbursements, cashback, tax refund, 报销, 返现, 退税, वापसी, reembolsos, " +
            "devolución, devoluciones, reintegro, استرجاع, مبالغ مستردة, remboursements, ফেরত, reembolsos, estorno, возвраты, кэшбэк, кешбэк, " +
            "возврат средств, pengembalian",
        "income_other" to "other, others, other incomes, extra income, 其他, 其它, 其他收益, अन्य, otro, otros, otro ingreso, أخرى, دخل إضافي, autre, " +
            "autres, autre revenu, অন্যান্য, outro, outros, outras, другое, прочее, прочие доходы, другие доходы, lainnya, lain lain, pendapatan lain",
        "expense_rent" to "rent, mortgage, house rent, mortgage rent, 房租, 租金, 房贷, मकान किराया, किराया, alquiler, renta, arriendo, hipoteca, إيجار, " +
            "الإيجار, قرض عقاري, loyer, crédit immobilier, ভাড়া, aluguel, аренда, ипотека, аренда жилья, sewa, sewa rumah, kost",
        "expense_food" to "food, foods, food drink, food drinks, food beverage, food beverages, food dining, eating, meal, meals, dining, 食物, 饮食, " +
            "吃饭, 伙食, 食品, खाना, भोजन, alimentación, alimentos, comidas, comida y bebida, comida y bebidas, طعام, أكل, الأكل, مأكولات, طعام وشراب, " +
            "الطعام والشراب, alimentation, nourriture, repas, খাবার, খাওয়াদাওয়া, comida, refeições, comida e bebida, еда и напитки, питание, " +
            "makanan, makan, makanan minuman, makanan dan minuman",
        "expense_groceries" to "grocery, supermarket, supermarkets, food groceries, 买菜, 超市, 菜, किराना, राशन, supermercados, mercado, abarrotes, " +
            "despensa, víveres, بقالة, سوبرماركت, سوبر ماركت, supermarché, épicerie, courses alimentaires, মুদি, বাজার, mercearia, mantimentos, " +
            "супермаркет, супермаркеты, продукты питания, belanja bulanan, sembako",
        "expense_transport" to "transport, transit, public transport, public transportation, 交通出行, 出行, 公共交通, परिवहन, यातायात, transportes, " +
            "transporte público, مواصلات, نقل, النقل, transport en commun, transports en commun, পরিবহন, যানবাহন, проезд, общественный транспорт, " +
            "transport, angkutan",
        "expense_utilities" to "utility, energy utilities, water electricity, electricity water, 水电, 水电费, 水电煤, 水电煤气, बिजली पानी, servicios, " +
            "servicios públicos, luz y agua, agua y luz, كهرباء وماء, كهرباء ومياه, مرافق, eau et électricité, énergie, électricité et eau, " +
            "ইউটিলিটি বিল, água e luz, luz e água, коммуналка, жкх, коммунальные платежи, коммунальные, listrik dan air, listrik air, utilitas",
        "expense_entertainment" to "leisure, fun, life entertainment, leisure entertainment, entertainment leisure, recreation, free time, 休闲, 休闲娱乐, " +
            "ocio, diversión, ocio y entretenimiento, ترفيه, تسلية, loisir, divertissement, divertissements, diversão, entretenimento, " +
            "lazer e entretenimento, отдых, досуг, развлечение, отдых и развлечения, rekreasi",
        "expense_shopping" to "purchases, 购物消费, 网购, खरीदारी, تسوق, مشتريات, المشتريات, achats, achat, শপিং, শপিং ও কেনাকাটা, compra, шопинг, " +
            "покупка, shopping",
        "expense_health" to "health, healthcare, health care, health care doctor, medical, medicine, medical expenses, health fitness, 医疗, 健康, 医药, " +
            "看病, स्वास्थ्य, चिकित्सा, सेहत, salud, medicina, gastos médicos, صحة, الصحة, علاج, طبي, الرعاية الصحية, soins médicaux, frais médicaux, " +
            "স্বাস্থ্য, চিকিৎসা, saúde e medicina, despesas médicas, медицина, здоровье и медицина, medis, kesehatan dan medis",
        "expense_education" to "school, study, studies, education development, learning, 学习, 教育培训, 学费, पढ़ाई, estudios, estudio, escuela, colegio, تعليم, " +
            "دراسة, الدراسة, études, scolarité, école, পড়াশোনা, লেখাপড়া, escola, estudos, учёба, обучение, sekolah, pendidikan sekolah",
        "expense_travel" to "travels, traveling, travelling, trip, trips, vacation, vacations, holiday, holidays, holiday trips hotels, 旅游, 出游, viaje, " +
            "vacaciones, سفر, رحلات, سياحة, voyage, vacances, viagem, férias, путешествие, поездки, отпуск, туризм, liburan, wisata, jalan jalan",
        "expense_bills" to "bill, bills fees, bills utilities, monthly bills, 缴费, 生活缴费, factura, recibos, cuentas, facturas y recibos, فواتير, فاتورة, facture, " +
            "factures et charges, বিল পরিশোধ, conta, contas a pagar, contas e taxas, счёт, оплата счетов, tagihan bulanan, tagihan dan biaya",
        "expense_fitness" to "fitness, sport, sports, sports fitness, gym, active sport fitness, 健身, 运动, 体育, 运动健身, खेल, जिम, deporte, deportes, " +
            "gimnasio, رياضة, الرياضة, جيم, sport et loisirs, salle de sport, খেলাধুলা, ব্যায়াম, esporte, esportes, academia, спорт, фитнес, спортзал, " +
            "olahraga, gym dan olahraga",
        "expense_pets" to "pet, pets animals, animals, 宠物用品, mascota, animales, حيوانات, حيوانات أليفة, animal, animaux domestiques, animaux de compagnie, " +
            "পোষ্য, animais, animal de estimação, животные, домашние животные, питомец, peliharaan",
        "expense_home" to "home, house, household, housing, home garden, 家居, 居家, 家用, 住房, घर, hogar, casa, vivienda, منزل, المنزل, بيت, البيت, السكن, " +
            "maison, logement, foyer, habitation, ঘর, বাড়ি, গৃহস্থালি, moradia, lar, дом, жильё, хозяйство, домашнее хозяйство, rumah, rumah tangga",
        "expense_subscriptions" to "subscription, 会员, 订阅, 会员订阅, suscripción, اشتراكات, اشتراك, abonnement, assinatura, подписка, berlangganan",
        "expense_insurance" to "insurances, 保险费, seguro, تأمين, تأمينات, assurance, বীমা, страховка, страховки, premi asuransi",
        "expense_personal_care" to "beauty, health beauty, wellness beauty, beauty care, cosmetics, hygiene, toiletry, toiletries, 美容, 美妆, 护肤, 化妆品, " +
            "सौंदर्य, belleza, higiene, aseo personal, belleza y cuidado personal, جمال, تجميل, عناية شخصية, beauté, hygiène, beauté et soins, সৌন্দর্য, " +
            "beleza, higiene pessoal, красота, гигиена, косметика, красота и уход, kecantikan, perawatan",
        "expense_clothing" to "clothes, apparel, clothes shoes, clothing shoes, clothing footwear, fashion, 衣服, 服装, 衣物, 衣服鞋子, वस्त्र, vestimenta, " +
            "vestuario, ropa y calzado, ملابس, لباس, ثياب, ملابس وأحذية, vêtement, habits, vêtements et chaussures, পোশাক, কাপড়, roupa, vestuário, " +
            "roupas e calçados, вещи, одежда и обувь, baju, pakaian dan sepatu, busana",
        "expense_fuel" to "fuel, gasoline, petrol, 加油, 汽油, 油费, ईंधन, पेट्रोल, gasolina, وقود, بنزين, essence, পেট্রোল, জ্বালানি, бензин, заправка, " +
            "bensin, bbm, bahan bakar",
        "expense_internet" to "phone, internet, telephone, phone cell phone, mobile phone, communication, communications, communication pc, phone internet, 通讯, 话费, 网费, " +
            "手机, 通信, फ़ोन, मोबाइल, रिचार्ज, teléfono, celular, comunicación, comunicaciones, telefonía, هاتف, اتصالات, إنترنت, الهاتف, موبايل, جوال, " +
            "téléphone, télécom, téléphonie, internet téléphone, ফোন, মোবাইল, telefone, comunicação, comunicações, связь, телефон, интернет, " +
            "мобильная связь, связь и интернет, телефон и интернет, pulsa, telepon, komunikasi, pulsa dan internet",
        "expense_coffee" to "coffee, coffee shop, cafe, snacks, snack, 咖啡, 零食, 奶茶, कॉफ़ी, café, cafés, cafetería, قهوة, مقهى, কফি, cafeteria, lanche, lanches, " +
            "кофе, перекус, kopi, camilan, jajan",
        "expense_gifts" to "gift, gifts, presents, gifts joy, gifts donations, 礼物, 礼品, 人情, 人情往来, उपहार, regalo, regalos, هدايا, هدية, cadeau, cadeaux, উপহার, " +
            "presente, presentes, подарок, подарки, hadiah, kado",
        "expense_charity" to "charity, donation, donations, charity gifts, 捐赠, 慈善, 捐款, चंदा, donación, caridad, limosna, صدقة, صدقات, تبرعات, زكاة, الزكاة, " +
            "don, dons, charité, zakat, দান, যাকাত, doação, doações, caridade, пожертвования, donasi, sedekah, amal, zakat dan sedekah",
        "expense_car_maintenance" to "car repair, car repairs, car service, vehicle maintenance, auto repair, 修车, 养车, 汽车维修, mantenimiento del coche, " +
            "taller, mantenimiento del auto, صيانة سيارة, صيانة السيارات, entretien voiture, réparation auto, manutenção do veículo, manutenção de carro, " +
            "ремонт авто, ремонт машины, техобслуживание, servis mobil, servis kendaraan",
        "expense_restaurants" to "restaurant, restaurants, eating out, dining out, restaurant fast food, fast food, cafes restaurants, restaurants cafes, " +
            "bar cafe, bars, 餐厅, 外出就餐, 餐馆, 下馆子, रेस्टोरेंट, बाहर खाना, restaurante, restaurantes, comer fuera, مطعم, مطاعم, المطاعم, مطاعم ومقاهي, " +
            "resto, restos, restaurants et cafés, রেস্টুরেন্ট, comer fora, кафе, кафе и рестораны, ресторан, рестораны, restoran, makan di luar",
        "expense_loans" to "loan, loans, debt, debts, loan interests, loan repayment, repayment, installments, 贷款, 还款, 还贷, लोन, कर्ज, préstamo, préstamos, deudas, " +
            "deuda, créditos, قرض, قروض, ديون, أقساط, prêt, prêts, crédits, dettes, ঋণ, কিস্তি, empréstimo, empréstimos, dívidas, dívida, кредит, кредиты, " +
            "долги, займы, pinjaman, cicilan, utang, hutang",
        "expense_savings" to "saving, 存款, 存钱, ahorros, ادخار, توفير, économies, economias, накопления, сбережение, menabung",
        "expense_children" to "children, kids, child, baby, children babies, child support, childcare, 孩子, 小孩, 宝宝, 儿童, बच्चे, niños, hijos, bebé, أطفال, الأطفال, " +
            "أولاد, enfant, enfants, bébé, সন্তান, শিশু, crianças, filhos, bebê, дети и уход, ребёнок, anak, bayi, anak anak",
        "expense_business" to "business, work, job, office, 工作, 办公, व्यापार, काम, negocio, negocios, trabajo, empresa, عمل, العمل, تجارة, travail, professionnel, " +
            "ব্যবসা, কাজ, trabalho, negócios, negócio, работа, бизнес, pekerjaan, bisnis, usaha, kantor",
        "expense_parking" to "parking, parking fees, toll, tolls, 停车, 停车费, 过路费, पार्किंग, टोल, estacionamiento, aparcamiento, peaje, peajes, parqueo, موقف, مواقف, " +
            "مواقف سيارات, stationnement, péage, péages, পার্কিং, estacionamento, pedágio, pedágios, парковка, parkir, tol",
        "expense_laundry" to "laundry, cleaning, 洗衣, 清洁, 干洗, लॉन्ड्री, lavandería, limpieza, غسيل, مغسلة, تنظيف, lessive, ménage, pressing, লন্ড্রি, lavanderia, " +
            "limpeza, химчистка, стирка, уборка, cuci baju",
        "expense_books" to "book, books, books audio subscriptions, 书籍, 图书, 书, किताबें, libros, كتب, الكتب, livre, livres, বই, livros, книга, книги, buku",
        "expense_furniture" to "furniture, appliances, 家具, 家电, फ़र्नीचर, muebles, electrodomésticos, أثاث, الأثاث, أجهزة منزلية, meubles, électroménager, আসবাব, " +
            "আসবাবপত্র, móveis, eletrodomésticos, мебель, бытовая техника, техника, perabotan, furnitur",
        "expense_taxes" to "tax, 税, 税金, 个税, कर, impuesto, ضريبة, ضرائب, impôt, taxes, ট্যাক্স, imposto, налог, pajak penghasilan",
        "expense_other" to "other, others, other expenses, 其他, 其它, 其他消费, अन्य, otro, otros, otro gasto, أخرى, مصاريف أخرى, autre, autres, autre dépense, " +
            "অন্যান্য, outro, outros, outras, другое, прочее, прочие расходы, другие расходы, lainnya, lain lain"
    )
}
