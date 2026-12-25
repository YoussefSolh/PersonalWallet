package com.youssefsolh.personalwallet.domain.sentence.words

import com.youssefsolh.personalwallet.domain.sentence.SentenceWords

internal val indonesianWords = SentenceWords(
    daysAgo = mapOf(
        0 to "hari ini, tadi pagi, td pagi, td siang, td sore, tadi siang, tadi sore, pagi ini, siang ini, sore ini, malam ini",
        1 to "kemarin, tadi malam, td malam, kemaren, kmrn, semalam, kemarin pagi, kemarin siang, kemarin sore, kemarin malam, hari kemarin",
        2 to "kemarin lusa, kemaren lusa",
        7 to "seminggu lalu, seminggu yang lalu"
    ),
    weekdays = listOf("senin", "selasa", "rabu", "kamis", "jumat, jum'at", "sabtu", "hari minggu, minggu kemarin, ahad"),
    // The word also means week
    unclearWeekdays = listOf("", "", "", "", "", "", "minggu"),
    beforeDay = "hari, pada hari, pada, di hari, malam, dari hari",
    afterDay = "lalu, yang lalu, kemarin, kemaren, pagi, siang, sore, malam, ini",
    tomorrow = "besok, besok pagi, lusa, besok lusa, bsk",
    afterNext = "depan, yang akan datang, mendatang, besok",
    months = listOf(
        "januari, jan", "februari, feb, pebruari", "maret, mar", "april, apr", "mei", "juni, jun", "juli, jul", "agustus, agu, agt, ags",
        "september, sep, sept", "oktober, okt", "november, nov, nopember", "desember, des"
    ),
    beforeDayNumber = "tanggal, tgl, pada tanggal, pada tgl, tgl.",
    afterAgo = "lalu, yang lalu, yg lalu, kemarin, sebelumnya",
    dayWords = "hari",
    weekWords = "minggu, pekan",

    numbers = "satu=1, dua=2, tiga=3, empat=4, lima=5, enam=6, tujuh=7, delapan=8, sembilan=9, sepuluh=10, sebelas=11, belas=+10, puluh=x10, seratus=100, ratus=100, " +
        "seribu=1000, ribu=1000, ribuan=1000, rb=1000, rban=1000, rebu=1000, rbu=1000, k=1000, setengah juta=500000, sejuta=1000000, juta=1000000, jt=1000000, jeti=1000000, " +
        "seceng=1000, goceng=5000, ceban=10000, goban=50000, cepek=100, gocap=50, miliar=1000000000",
    fractionsAfter = "setengah=0.5",
    pointWords = "koma",

    currencies = mapOf(
        "rupiah" to "rupiah, rp, rp., perak, idr",
        "dollar" to "dolar, dollar",
        "ringgit" to "ringgit, rm",
        "euro" to "euro",
        "riyal" to "riyal, real",
        "rupee" to "rupee",
        "yuan" to "yuan",
        "won" to "won",
        "dirham" to "dirham",
        "lira" to "lira",
        "yen" to "yen",
        "pound" to "pound, poundsterling"
    ),
    countries = mapOf(
        "MYR" to "malaysia",
        "THB" to "thailand",
        "CNY" to "cina, tiongkok, china",
        "KRW" to "korea",
        "PLN" to "polandia",
        "INR" to "india",
        "CHF" to "swiss",
        "NZD" to "selandia baru",
        "TWD" to "taiwan",
        "TRY" to "turki",
        "AED" to "uea",
        "USD" to "as, amerika, us",
        "SGD" to "singapura, singapur",
        "AUD" to "australia",
        "CAD" to "kanada",
        "HKD" to "hong kong, hongkong",
        "GBP" to "inggris",
        "SAR" to "saudi, arab saudi",
        "QAR" to "qatar",
        "JPY" to "jepang"
    ),
    smallCoins = "sen",

    countedThings = "strip, renceng, pulpen, mawar, gulung, rol, baterai, lilin, tablet, kapsul, pil, bolpen, buku, pasang sepatu, kg, kilo, kilogram, g, gr, gram, ons, l, liter, ml, km, kilometer, m, cm, meter, x, persen, buah, biji, butir, bungkus, bks, kotak, botol, kaleng, gelas, cangkir, " +
        "porsi, pcs, lembar, lusin, pasang, potong, ekor, ikat, sachet, dus, karton, galon, tabung, sak, orang, org, teman, anak, tiket, malam, jam, menit, mnt, hari, minggu, bulan, bln, " +
        "tahun, thn, kali, gb, mb, kwh, tusuk, slice, cup, box, pack, mangkok, piring, helai, unit, set",
    numberedThings = "ke, nomor, no, no., bab, musim, episode, eps, windows, iphone, galaxy, pixel, ipad, ps, playstation, xbox, ukuran, size, level, versi, " +
        "volume, halaman, seri, umur",
    sometimesNumbered = "pesanan, faktur, invoice, pintu, lantai, peron, kelas, gerbang, terminal, bagian, bus, bis, jalur, rute, busway, transjakarta, kereta, krl, mrt, angkot, kamar, kursi, penerbangan, meja, apartemen, gedung, rumah, zona, top, blok, km",
    beforeTime = "jam, pukul, pkl, sampai jam, sampai",
    afterTime = "wib, wita, wit, pagi, siang, sore",
    totals = "total, totalnya, total semua, semuanya, jumlah, jumlahnya, semua, =",

    beforeWallet = "pakai, pake, pk, dengan, dgn, via, lewat, dari, dr, bayar pakai, bayar pake, bayar dengan, dibayar pakai, dibayar dengan, bayar, menggunakan, melalui, " +
        "ke, di, dompet, dari dompet, pakai dompet, rekening, dari rekening, pakai rekening, secara",
    afterWallet = "saya, ku, gue",
    walletKinds = listOf("tunai, cash, uang tunai, kontan, kes", "kartu, kartu kredit, kartu debit, kredit, debit, card", "bank, rekening bank, rekening", "gopay, go-pay", "ovo", "dana", "shopeepay"),

    beforeAmount = "seharga, harga, harganya, sebesar, senilai, untuk, buat, bayar, dibayar, habis, abis, menghabiskan, keluar, kena, cuma, hanya, sekitar, kira-kira, kurang lebih, jadi, " +
        "total, totalnya, total semua, semuanya, jumlah, jumlahnya, semua, biaya, biayanya, ongkosnya, @, -, –, —, :, =, +, ~",
    afterAmount = "saja, aja, doang, totalnya, total, semuanya, per orang, an, -an, kurang lebih, /-, ,-",
    more = "plus tip, tambah tip, dan tip, plus ongkir, tambah ongkir, plus, tambah, belum termasuk, lebih, dan ongkir",
    tips = "tip, tips, uang tip",
    beforeUnpaid = "bukan, bukannya, daripada, alih-alih, ganti dari, sebagai ganti, instead of, harga asli, harga normal, biasanya, seharusnya, harusnya, harga awal, turun dari, diskon dari, dari harga",
    sharedBy = "untuk, buat, berdua",
    forOne = "per, masing-masing, satunya, sebiji, sebuah, sekilo, per orang, per biji, satuan, seorang, perbiji, perorang, /pcs",
    beforeForOne = "masing-masing, harga satuan, satunya, @, per orang, per biji",
    handedOver = "kasih, kasih uang, bayar pakai uang, bayar pake uang, pakai uang, pake uang, uangnya, uang pas, serahkan, dikasih uang, bayar dengan uang",
    change = "kembalian, kembali, kembaliannya, susuk, kembalinya",
    percent = "persen",
    settling = "diskon, potongan, potong, dipotong, potong kupon, kupon, pakai kupon, voucher, pakai voucher, dikurangi, minus, promo, hemat",
    oldPrice = "dari, tadinya, dulunya, sebelumnya, dari harga, turun dari, awalnya, semula",
    between = "antara",
    or = "atau, mungkin, sampai, sampe, hingga, s/d, sd, ke",
    nameJoins = "dan, atau",
    spending = "bayar, beli, belanja, habis, membeli, membayar, dibayar, keluar, pengeluaran, menghabiskan, jajan, pesan",
    income = "pemasukan, pendapatan, penghasilan, pengembalian dana, refund, dikembalikan, jual, menjual, terjual, hasil jual, penjualan, " +
        "dikasih, cashback, komisi dari, untung, dividen, uang masuk",
    wages = "kerja lepas, gaji, gajian, upah, bonus, thr, honor, pensiun",
    received = "masuk, terima, menerima, diterima, dapat, dapet, dpt",
    from = "dari",
    transfer = "transfer, tf, pindah, pindahkan, memindahkan, tarik tunai, tarik, setor, setor tunai, nabung, menabung, top up, topup, isi saldo",
    sending = "kirim, ngirim, mengirim, masukin, masukkan, memasukkan, taruh",
    toWallet = "ke, ke dalam, ke rekening, ke dompet, di",
    payable = "biaya, biaya admin, admin, ongkos, fee",
    debt = "pinjam, meminjam, meminjamkan, pinjamkan, pinjemin, minjem, minjemin, pinjami, utang, hutang, ngutang, berutang, bayar utang, bayar hutang",
    debtPairs = "balikin=uang, kembalikan=uang",
    beginnings = "tadi, barusan, baru saja, sekarang, saya, aku, gue, gw, bayar, beli, membeli, membayar, habis, menghabiskan, terima, menerima, dapat, dapet, untuk, buat, di, ke, dari, dengan, pakai, pake, dan, yang, " +
        "tambah, tambahkan, catat, pengeluaran, pengeluaran untuk, tolong, juga, lalu, via, adalah, itu, sudah, udah, abis, keluar, seharga, uang, pesan, atau, jajan",
    endings = "tadi, barusan, baru saja, sekarang, untuk, buat, di, ke, dari, dengan, pakai, pake, dan, yang, seharga, harga, harganya, sebesar, senilai, bayar, dibayar, habis, abis, cuma, hanya, sekitar, kira-kira, saja, aja, via, tolong, ya, " +
        "kena, jadi, atau, totalnya, plus, pada"
)
