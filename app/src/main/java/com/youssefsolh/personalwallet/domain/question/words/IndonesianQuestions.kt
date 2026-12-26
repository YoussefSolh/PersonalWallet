package com.youssefsolh.personalwallet.domain.question.words

import com.youssefsolh.personalwallet.domain.question.NamedPeriod
import com.youssefsolh.personalwallet.domain.question.QuestionWords

internal val indonesianQuestions = QuestionWords(
    howMuch = "berapa, brp, berapa banyak, berapa banyak uang, berapa total, berapa jumlah, berapa uang, total, jumlah, jumlah total, totalnya, berapa besar, seberapa banyak, berapakah, berapa duit, habis berapa, berapa sisa, berapa sih, berapa rupiah",
    howMany = "berapa kali, berapa sering, seberapa sering, berapa banyak transaksi, berapa transaksi, berapa jumlah transaksi, jumlah transaksi, berapa pembelian, berapa kali saya, berapa gelas, berapa pembayaran, banyaknya transaksi, berapa banyak pembelian",
    spending = "pengeluaran, pengeluaranku, pengeluaran saya, total pengeluaran, biaya, uang keluar, total belanja, belanja saya, belanjaku, total belanjaan, belanjaan, belanjaan saya, uang yang dihabiskan, uang yang keluar, yang saya habiskan, yang saya keluarkan",
    spent = "habis berapa, saya belanja, belanja di, habiskan, menghabiskan, dihabiskan, saya habiskan, saya menghabiskan, aku habiskan, kuhabiskan, habis, keluarkan, mengeluarkan, dikeluarkan, saya keluarkan, bayar, membayar, dibayar, saya bayar, saya membayar, kubayar, dibayarkan, belanjakan, saya belanjakan, membelanjakan, terpakai, keluar, kena, habis untuk, habis buat",
    income = "pemasukan, pemasukanku, pemasukan saya, total pemasukan, pendapatan, pendapatan saya, pendapatanku, penghasilan, penghasilan saya, penghasilanku, uang masuk",
    earned = "terima, menerima, diterima, saya terima, dapat, dapatkan, mendapatkan, mendapat, saya dapat, saya dapatkan, hasilkan, menghasilkan, saya hasilkan, masuk, kuterima, peroleh, memperoleh",
    purchases = "pembelian, pembayaran, berapa pembelian, berapa pembayaran, berapa banyak pembelian",
    entries = "transaksi, catatan transaksi, berapa banyak transaksi, berapa transaksi, berapa jumlah transaksi, jumlah transaksi, banyaknya transaksi, transaksi yang saya lakukan",
    doing = "beli, membeli, saya beli, kubeli, pergi, pergi ke, ke, makan, makan di, minum, pesan, memesan, naik, pakai jasa, belanja di, mengunjungi, jajan, jajan di, isi, mengisi, belanja",

    average = "rata-rata, rata rata, rerata, rata-ratanya, ratarata, biasanya, rata2",
    perDay = "per hari, sehari, setiap hari, tiap hari, harian, perhari, dalam sehari, seharinya",
    perWeek = "per minggu, seminggu, setiap minggu, tiap minggu, mingguan, perminggu, per pekan, dalam seminggu, tiap pekan, setiap pekan",
    perMonth = "per bulan, sebulan, setiap bulan, tiap bulan, bulanan, perbulan, dalam sebulan, sebulannya",
    perYear = "per tahun, setahun, setiap tahun, tiap tahun, tahunan, pertahun, dalam setahun",
    perEntry = "per transaksi, per pembelian, sekali beli, setiap kali, tiap kali, per kunjungan, sekali belanja, sekali transaksi, per kali, setiap transaksi, tiap transaksi, sekali makan, setiap pembelian, tiap pembelian, per pembayaran",
    biggest = "terbesar, paling besar, tertinggi, paling tinggi, termahal, paling mahal, paling gede, maksimal, terbanyak dalam sekali, barang termahal, barang termahal yang saya beli",

    balance = "saldo, saldoku, saldo saya, saldo total, total saldo, uang saya, uangku, duitku, duit saya, saya punya, punya saya, aku punya, saya miliki, yang saya punya, yang saya miliki, uang yang saya punya, uang yang saya miliki, ada di, ada berapa, isi rekening, uang di, isi, saldo sekarang, ada berapa di, berapa isi, " +
        "berapa uang saya, berapa uangku, berapa uang yang saya punya, berapa uang yang saya miliki, berapa uang di, berapa saldo, berapa duit saya, berapa duitku, berapa saldoku",
    left = "sisa, sisanya, tersisa, yang tersisa, masih ada, berapa sisa, sisa uang, masih bisa saya habiskan, bisa saya habiskan, masih bisa dipakai, bisa dipakai, masih bisa dihabiskan, bisa dihabiskan, masih bisa saya pakai, masih bisa saya belanjakan, masih boleh, boleh saya habiskan, " +
        "tinggal, tinggal berapa, sisa berapa, masih sisa, masih sisa berapa, masih tersisa, saya masih bisa, saya masih bisa belanja, masih bisa belanja, lagi yang bisa saya habiskan, bisa saya belanjakan",
    budget = "anggaran, anggaranku, anggaran saya, budget, bujet, jatah, budget saya",
    owesMe = "utang berapa ke saya, utang berapa sama saya, utang berapa kepada saya, hutang berapa ke saya, berutang kepada saya, berutang pada saya, berutang ke saya, utang ke saya, utang kepada saya, utang sama saya, hutang ke saya, hutang kepada saya, hutang sama saya, utang padaku, utang ke aku, utang sama aku, berhutang kepada saya, berhutang pada saya, " +
        "berhutang ke saya, berutang kepadaku, berutang padaku, utang kepadaku, hutang ke aku, hutang sama aku, ngutang ke saya, ngutang sama saya, hutang padaku, pinjam dari saya",
    iOwe = "saya utang berapa ke, saya hutang berapa ke, utang saya, utangku, hutang saya, hutangku, saya utang, saya berutang, saya berutang kepada, saya berutang pada, saya berutang ke, saya berhutang, saya berhutang kepada, saya berhutang pada, saya berhutang ke, saya hutang, aku utang, aku hutang, utang saya kepada, utang saya ke, hutang saya ke, hutang saya kepada, aku berutang, " +
        "utang saya sama, hutang saya sama, utang saya pada, hutang saya pada, utangku ke, utangku sama",

    owesMeAround = "utang=ke saya, utang=kepada saya, utang=sama saya, utang=pada saya, hutang=ke saya, hutang=kepada saya, hutang=sama saya, hutang=pada saya, utang=ke aku, utang=sama aku, hutang=ke aku, utang=padaku, utang=kepadaku",
    iOweAround = "utang ke=berapa, utang saya ke=berapa",

    compare = "bandingkan, dibandingkan, dibandingkan dengan, dibanding, perbandingan, banding, dibanding dengan, lebih banyak dari, lebih banyak daripada, lebih sedikit dari, lebih sedikit daripada, lebih besar dari, lebih besar daripada, lebih kecil dari, lebih boros dari, lebih boros daripada, lebih hemat dari, lebih hemat daripada, " +
        "daripada, versus, vs, lawan, selisih, selisih antara, perbedaan, perbedaan antara, beda, lebih banyak, lebih sedikit, lebih besar, lebih boros, lebih hemat, lebih kecil, perbandingan antara, lebih",
    periodBefore = "bulan sebelumnya, minggu sebelumnya, tahun sebelumnya, periode sebelumnya, sebelumnya, pekan sebelumnya",

    periods = mapOf(
        NamedPeriod.THIS_WEEK to "minggu ini, pekan ini, seminggu ini, sepanjang minggu ini",
        NamedPeriod.LAST_WEEK to "minggu lalu, pekan lalu, minggu kemarin, minggu yang lalu, pekan yang lalu, minggu kemaren, seminggu terakhir, minggu terakhir, pekan kemarin",
        NamedPeriod.WEEK_BEFORE_LAST to "dua minggu lalu, dua minggu yang lalu",
        NamedPeriod.THIS_MONTH to "bulan ini, sebulan ini, bulan berjalan, sepanjang bulan ini, bulan sekarang, sampai akhir bulan, sampai akhir bulan ini",
        NamedPeriod.LAST_MONTH to "bulan lalu, bulan kemarin, bulan yang lalu, bulan kemaren, bln lalu, sebulan terakhir, bulan terakhir",
        NamedPeriod.MONTH_BEFORE_LAST to "dua bulan lalu, dua bulan yang lalu",
        NamedPeriod.THIS_YEAR to "tahun ini, setahun ini, sepanjang tahun ini, tahun berjalan",
        NamedPeriod.LAST_YEAR to "tahun lalu, tahun kemarin, tahun yang lalu, tahun kemaren, setahun terakhir, tahun terakhir",
        NamedPeriod.YEAR_BEFORE_LAST to "dua tahun lalu, dua tahun yang lalu"
    ),
    periodsUntilToday = mapOf(
        NamedPeriod.THIS_MONTH to "sejak awal bulan, sejak awal bulan ini, dari awal bulan, dari awal bulan ini",
        NamedPeriod.THIS_YEAR to "sejak awal tahun, sejak awal tahun ini, dari awal tahun, dari awal tahun ini"
    ),
    allTime = "sepanjang masa, sejak awal, dari awal, selama ini, seumur hidup, sepanjang waktu, sepanjang waktu ini",
    afterLast = "terakhir, terakhir ini, belakangan, belakangan ini, ke belakang",
    dayUnits = "hari",
    weekUnits = "minggu, pekan",
    monthUnits = "bulan, bln",
    yearUnits = "tahun, thn",
    beforeSince = "sejak, sejak awal, mulai, mulai dari, semenjak, terhitung sejak, dari awal",
    afterSince = "ke sini",
    untilNow = "sampai sekarang, hingga sekarang, sampai hari ini, hingga hari ini, sampai saat ini, hingga saat ini, sejauh ini",
    beforeRange = "dari, antara, dr, mulai, dari tanggal, antara tanggal",
    rangeJoins = "sampai, hingga, s/d, sd, ke, sampai dengan, -, –, sampe",
    rangeAnds = "dan",
    beforePeriod = "bulan, tahun, pada bulan, pada tahun, di bulan, di tahun, sepanjang tahun, sepanjang bulan, selama bulan, selama tahun",

    beforeWallet = "pakai, pake, dengan, menggunakan, lewat, via, dari, melalui, dengan kartu, pakai kartu, kartu, kartu saya, rekening, di rekening, dari rekening, di dompet, dompet, dari dompet, di kartu, di, rekening saya, di rekening saya, saldo, isi, e-wallet, saldo di, dengan rekening, akun, di akun",
    afterWallet = "saya, ku, saya sekarang",
    labels = "kategori, tag, label, dalam kategori, di kategori, dengan tag, dengan label, untuk kategori",
    others = "harga, harganya, berapa harga, berapa harganya, biayanya berapa, ongkos",
    fillers = "saya, aku, ku, gue, gw, kami, kita, untuk, buat, di, ke, pada, dari, dalam, dengan, yang, itu, ada, adalah, apakah, apa, sudah, udah, telah, pernah, bisa, tolong, mohon, hai, halo, hi, coba, kasih tahu, beri tahu saya, beritahu saya, beri tahu, kasih tau, tunjukkan, tampilkan, lihat, lihatkan, hitung, hitungkan, cek, cari, " +
        "saya ingin tahu, saya mau tahu, ingin tahu, mau tahu, semua, seluruh, semuanya, secara keseluruhan, keseluruhan, total, totalnya, uang, duit, sekarang, saat ini, sekarang ini, kira-kira, kira kira, sekitar, tepatnya, hanya, cuma, saja, aja, selama, sepanjang, sih, ya, dong, nih, kah, lakukan, saya lakukan, dilakukan, melakukan, " +
        "nominal, jumlahnya, mana, sejauh ini, sampai sekarang, barang, hal, itu berapa, di semua dompet, di semua rekening, semua dompet, semua rekening, semua dompet saya, di semua dompet saya, sekali, milik saya, masih, si, punya, mempunyai, yg, utk, sdh, hasil, nilai, tersebut, membeli barang",
    ands = "dan, atau, &, +, serta, maupun, dan juga, sama",
    unsupported = "perlu, wajib, kakak, adik, ibu, ayah, bapak, anak saya, orang tua, bos, pacar, tetangga, naik terus, meningkat, menurun, akan, nanti, depan, minggu depan, bulan depan, tahun depan, mendatang, berikutnya, harus, sebaiknya, kenapa, mengapa, siapa, kepada siapa, dimana, di mana, ke mana, kemana, kapan, tanpa, kecuali, selain, di luar, tidak, nggak, gak, enggak, bukan, belum, jangan, tidak termasuk, " +
        "akhir pekan, weekend, hari kerja, kuartal, triwulan, semester, setengah, separuh, dekade, setiap senin, setiap jumat, pagi, malam hari, setiap, tiap, terkecil, termurah, paling murah, terendah, paling kecil, minimal, minimum, kedua, ketiga, top, kategori terbesar, kategori apa, kategori mana, kategori, tag, label, paling banyak, terbanyak, " +
        "untuk apa saja, buat apa saja, untuk apa, buat apa, apa saja, persen, persentase, %, proporsi, tren, prediksi, perkiraan, proyeksi, ditabung, tabung, menabung, tabungan, hemat, menghemat, bunga, pajak, kurs, nilai tukar, tarif, kekayaan, batas, limit, limit kredit, transfer, ditransfer, mentransfer, kirim, pindahkan, " +
        "pinjam, meminjam, meminjamkan, pinjaman, utang, hutang, cicilan, pengembalian dana, refund, sebelum, sesudah, setelah, sampai, hingga, natal, lebaran, ramadan, ramadhan, puasa, idul fitri, liburan, tahun baru, ulang tahun, musim, " +
        "hari, minggu, pekan, bulan, tahun, jam, menit, yang sama, sama seperti, pertama, awal, akhir, pertengahan, tambah, tambahkan, hapus, buat anggaran, ubah, ganti, edit, baru, ingatkan, buka, ekspor, impor, cuaca, seseorang, orang, target, mampu, saham, bitcoin, investasi, " +
        "beli apa, ini, terakhir, yang terakhir, baru-baru ini, akhir-akhir ini, berapa lama, bagaimana, gimana, kalau, jika, cukup, terlalu, melebihi, lewat batas, kelebihan, kartu, rekening, dompet, akun, jatuh tempo, belum dibayar, rutin, dia, mereka, nya, kamu, anda, teman, istri, suami, tip, kilo, liter, per orang, orang lain",
    nameEndings = "nya, ku"
)
