package com.youssefsolh.personalwallet.domain.importing

import com.google.common.truth.Truth.assertThat
import java.util.Locale
import org.junit.Test

/**
 * The columns, the signs and the words of files that banks and payment services in many countries offer. The names and the
 * amounts are made up. A line stands for its day, what it changed and its text; "?" in front of the lines says that the
 * user is asked what amounts without a sign are, and "? word" that a word has to be explained.
 */
class BankLayoutsTest {

    private fun open(text: String) = OpenedFile.open(text.trimIndent().toByteArray(), null, emptyList(), ImportSamples.NOW, ImportSamples.utc, Locale.UK)

    private fun look(content: FileContent): List<String> {
        val asked = content.unknownTypes.map { "? $it".trim() }
        val lines = content.entries.map { entry ->
            val sign = when (entry.kind) {
                EntryKind.INCOME, EntryKind.BALANCE_UP -> "+"
                EntryKind.EXPENSE, EntryKind.BALANCE_DOWN -> "-"
                EntryKind.TRANSFER -> "~"
            }
            val day = ImportSamples.line(entry).take(10).drop(5)
            "$day $sign${entry.amount.toPlainString()} ${entry.wallet.currency} ${entry.description}" + if (entry.isPending) " (pending)" else ""
        }
        val left = content.unreadable.filter { it.problem != RowProblem.UNKNOWN_TYPE }.map { "x ${it.problem}" }
        val balance = content.balances.values.map { "= ${it.toPlainString()}" }
        return asked + lines + left + balance
    }

    private fun read(text: String, answers: Map<String, RowKind> = emptyMap()): List<String> {
        val file = open(text)
        val found = file.findReading()
        return look(file.read(found.copy(typeWords = found.typeWords + answers)))
    }

    private class Layout(val name: String, val text: String, vararg val expected: String)

    private fun check(vararg layouts: Layout) {
        val wrong = layouts.mapNotNull { layout ->
            val seen = read(layout.text)
            if (seen == layout.expected.toList()) null else "${layout.name}\n  expected ${layout.expected.toList()}\n  but was  $seen\n  columns  ${open(layout.text).findReading().columns}"
        }
        assertThat(wrong.joinToString("\n")).isEmpty()
    }

    @Test
    fun `North America`() = check(
        Layout(
            "a card with a type", """
            Transaction Date,Post Date,Description,Category,Type,Amount,Memo
            03/14/2026,03/15/2026,CORNER SHOP,Groceries,Sale,-12.50,
            03/16/2026,03/16/2026,PAYMENT THANK YOU,,Payment,100.00,
            03/17/2026,03/18/2026,CORNER SHOP,Groceries,Return,2.00,
            03/18/2026,03/19/2026,CAFE,Food,Sale,-3.00,
            """, "03-14 -12.50 USD CORNER SHOP", "03-16 +100.00 USD PAYMENT THANK YOU", "03-17 +2.00 USD CORNER SHOP", "03-18 -3.00 USD CAFE"
        ),
        Layout(
            "sums above the table", """
            Description,,Summary Amt.
            Beginning balance as of 03/01/2026,,"1,000.00"
            Total credits,,"500.00"

            Date,Description,Amount,Running Bal.
            03/01/2026,Beginning balance as of 03/01/2026,,"1,000.00"
            03/14/2026,"SHOP 12","-12.50","987.50"
            03/16/2026,"PAY","500.00","1,487.50"
            """, "03-14 -12.50 USD SHOP 12", "03-16 +500.00 USD PAY", "x NO_AMOUNT", "= 1487.50"
        ),
        Layout(
            "no names", """
            "03/14/2026","-12.50","*","","SHOP 12"
            "03/16/2026","500.00","*","","PAY"
            """, "03-14 -12.50 USD SHOP 12", "03-16 +500.00 USD PAY"
        ),
        Layout(
            "credits with a minus in their own column", """
            Status,Date,Description,Debit,Credit
            Cleared,03/14/2026,SHOP,12.50,
            Cleared,03/16/2026,PAYMENT,,-100.00
            Cleared,03/17/2026,CAFE,3.00,
            """, "03-14 -12.50 USD SHOP", "03-16 +100.00 USD PAYMENT", "03-17 -3.00 USD CAFE"
        ),
        Layout(
            "a card with two columns", """
            Transaction Date,Posted Date,Card No.,Description,Category,Debit,Credit
            2026-03-14,2026-03-15,1234,SHOP,Merchandise,12.50,
            2026-03-16,2026-03-16,1234,PAYMENT,Payment/Credit,,100.00
            """, "03-14 -12.50 USD SHOP", "03-16 +100.00 USD PAYMENT"
        ),
        Layout(
            "a card without any sign", """
            Date,Description,Amount
            03/14/2026,SHOP,12.50
            03/17/2026,CAFE,3.00
            """, "?"
        ),
        Layout(
            "two amounts by currency", """
            "Account Type","Account Number","Transaction Date","Cheque Number","Description 1","Description 2","CAD$","USD$"
            Chequing,0001,3/14/2026,,"SHOP","TORONTO",-12.50,,
            Chequing,0001,3/16/2026,,"PAY","",500.00,,
            """, "03-14 -12.50 CAD SHOP – TORONTO", "03-16 +500.00 CAD PAY"
        )
    )

    @Test
    fun `Britain and Ireland`() = check(
        Layout(
            "subcategory and memo", """
            Number,Date,Account,Amount,Subcategory,Memo
            ,14/03/2026,20-00-00 0001,-12.50,Card Purchase,SHOP
            ,16/03/2026,20-00-00 0001,500.00,Counter Credit,PAY
            """, "03-14 -12.50 USD SHOP", "03-16 +500.00 USD PAY"
        ),
        Layout(
            "codes for the type", """
            Transaction Date,Transaction Type,Sort Code,Account Number,Transaction Description,Debit Amount,Credit Amount,Balance
            16/03/2026,FPI,'00-00-00,0001,PAY,,500.00,1487.50
            14/03/2026,DEB,'00-00-00,0001,SHOP,12.50,,987.50
            """, "03-16 +500.00 USD PAY", "03-14 -12.50 USD SHOP", "= 1487.50"
        ),
        Layout(
            "local amounts beside", """
            Transaction ID,Date,Time,Type,Name,Emoji,Category,Amount,Currency,Local amount,Local currency,Notes and #tags,Address,Receipt,Description,Category split,Money Out,Money In
            t1,14/03/2026,10:00:00,Card payment,Shop,,Groceries,-12.50,GBP,-15.00,EUR,,,,SHOP PARIS,,-12.50,
            t2,16/03/2026,11:00:00,Faster payment,Pay,,Income,500.00,GBP,500.00,GBP,,,,PAY,,,500.00
            """, "03-14 -12.50 GBP SHOP PARIS – Shop", "03-16 +500.00 GBP PAY"
        ),
        Layout(
            "the currency in the names", """
            Date,Counter Party,Reference,Type,Amount (GBP),Balance (GBP),Spending Category,Notes
            14/03/2026,Shop,CARD 1,CONTACTLESS,-12.50,987.50,GROCERIES,
            16/03/2026,Employer,PAY,FASTER PAYMENT,500.00,1487.50,INCOME,
            """, "03-14 -12.50 GBP CARD 1", "03-16 +500.00 GBP PAY", "= 1487.50"
        )
    )

    @Test
    fun `Germany, Austria, Switzerland and the Netherlands`() = check(
        Layout(
            "booked and not yet booked", """
            "Auftragskonto";"Buchungstag";"Valutadatum";"Buchungstext";"Verwendungszweck";"Beguenstigter/Zahlungspflichtiger";"Kontonummer/IBAN";"Betrag";"Waehrung";"Info"
            "DE01";"16.03.26";"16.03.26";"GUTSCHRIFT";"Lohn Maerz";"Arbeitgeber";"DE02";"500,00";"EUR";"Umsatz vorgemerkt"
            "DE01";"14.03.26";"14.03.26";"KARTENZAHLUNG";"Einkauf 4711 am Markt";"Laden";"DE03";"-12,50";"EUR";"Umsatz gebucht"
            """, "03-16 +500.00 EUR Lohn Maerz (pending)", "03-14 -12.50 EUR Einkauf 4711 am Markt"
        ),
        Layout(
            "one letter behind", """
            Buchungstag;Verwendungszweck;Umsatz
            14.03.2026;Einkauf am Markt;12,50 S
            16.03.2026;Lohn Maerz;500,00 H
            """, "03-14 -12.50 USD Einkauf am Markt", "03-16 +500.00 USD Lohn Maerz"
        ),
        Layout(
            "Belastung und Gutschrift", """
            Datum;Beschreibung;Belastung;Gutschrift;Saldo
            16.03.2026;Lohn;;500.00;1487.50
            14.03.2026;Laden;-12.50;;987.50
            """, "03-16 +500.00 USD Lohn", "03-14 -12.50 USD Laden", "= 1487.50"
        ),
        Layout(
            "Af en bij", """
            "Datum";"Naam / Omschrijving";"Rekening";"Tegenrekening";"Code";"Af Bij";"Bedrag (EUR)";"Mutatiesoort";"Mededelingen"
            "20260316";"Werkgever";"NL01";"NL02";"OV";"Bij";"500,00";"Overschrijving";"Salaris"
            "20260314";"Winkel";"NL01";"";"BA";"Af";"12,50";"Betaalautomaat";"Pas 1"
            """, "03-16 +500.00 EUR Werkgever", "03-14 -12.50 EUR Winkel"
        ),
        Layout(
            "a plus for what came in", """
            "IBAN/BBAN","Munt","Datum","Rentedatum","Bedrag","Saldo na trn","Naam tegenpartij"
            "NL01","EUR","2026-03-14","2026-03-14","-12,50","+987,50","Winkel"
            "NL01","EUR","2026-03-16","2026-03-16","+500,00","+1487,50","Werkgever"
            """, "03-14 -12.50 EUR Winkel", "03-16 +500.00 EUR Werkgever"
        )
    )

    @Test
    fun `France, Spain, Italy and Latin America`() = check(
        Layout(
            "débit et crédit", """
            Date;Date valeur;Libellé;Débit euros;Crédit euros
            16/03/2026;16/03/2026;VIR SALAIRE;;1 500,00
            14/03/2026;14/03/2026;CB MAGASIN;12,50;
            """, "03-16 +1500.00 USD VIR SALAIRE", "03-14 -12.50 USD CB MAGASIN"
        ),
        Layout(
            "titres au-dessus", """
            Compte courant;0001;14/03/2026;;987,50
            Date operation;Libelle operation;Montant operation en euro
            14/03/2026;CB MAGASIN;-12,50
            16/03/2026;SALAIRE;1500,00
            """, "03-14 -12.50 USD CB MAGASIN", "03-16 +1500.00 USD SALAIRE"
        ),
        Layout(
            "movimiento y disponible", """
            F. Valor;Fecha;Concepto;Movimiento;Importe;Divisa;Disponible;Divisa;Observaciones
            14/03/2026;14/03/2026;Tienda;Pago con tarjeta;-12,50;EUR;987,50;EUR;4711
            16/03/2026;16/03/2026;Nomina;Abono;1.500,00;EUR;2.487,50;EUR;
            """, "03-14 -12.50 EUR Tienda – 4711", "03-16 +1500.00 EUR Nomina"
        ),
        Layout(
            "cargo y abono", """
            Fecha,Concepto,Cargo,Abono,Saldo
            16/03/2026,NOMINA,,"1,500.00","2,487.50"
            14/03/2026,TIENDA,12.50,,987.50
            """, "03-16 +1500.00 USD NOMINA", "03-14 -12.50 USD TIENDA", "= 2487.50"
        ),
        Layout(
            "dare e avere", """
            Data contabile;Data valuta;Descrizione;Dare;Avere
            14/03/2026;14/03/2026;Negozio;12,50;
            16/03/2026;16/03/2026;Stipendio;;1.500,00
            """, "03-14 -12.50 USD Negozio", "03-16 +1500.00 USD Stipendio"
        ),
        Layout(
            "Deb_Cred", """
            "Conta";"Data_Mov";"Nr_Doc";"Historico";"Valor";"Deb_Cred"
            "0001";"20260314";"000001";"COMPRA CARTAO";"12.50";"D"
            "0001";"20260316";"000002";"CRED SALARIO";"1500.00";"C"
            """, "03-14 -12.50 USD COMPRA CARTAO", "03-16 +1500.00 USD CRED SALARIO"
        ),
        Layout(
            "D e C atrás do valor", """
            Data;Histórico;Documento;Valor R$
            14/03/2026;Compra com cartão;1;12,50 D
            16/03/2026;Salário;2;1.500,00 C
            """, "03-14 -12.50 BRL Compra com cartão", "03-16 +1500.00 BRL Salário"
        ),
        Layout(
            "crédito e débito", """
            Data;Histórico;Docto.;Crédito (R$);Débito (R$);Saldo (R$)
            14/03/2026;COMPRA CARTAO;1;;-12,50;987,50
            16/03/2026;SALARIO;2;1.500,00;;2.487,50
            """, "03-14 -12.50 BRL COMPRA CARTAO", "03-16 +1500.00 BRL SALARIO", "= 2487.50"
        ),
        Layout(
            "a card that is paid", """
            date,title,amount
            2026-03-14,Loja,12.50
            2026-03-15,Loja,8.00
            2026-03-16,Cafe,3.00
            """, "?"
        )
    )

    @Test
    fun `Russia and Turkey`() = check(
        Layout(
            "an amount in another currency beside that of the account", """
            "Дата операции";"Дата платежа";"Номер карты";"Статус";"Сумма операции";"Валюта операции";"Сумма платежа";"Валюта платежа";"Кэшбэк";"Категория";"MCC";"Описание"
            "16.03.2026 10:00:00";"16.03.2026";"*0001";"OK";"-10,00";"USD";"-900,00";"RUB";"";"Кафе";"5812";"Кофейня"
            "15.03.2026 10:00:00";"";"*0001";"FAILED";"-700,00";"RUB";"-700,00";"RUB";"";"Кафе";"5812";"Отказ"
            "14.03.2026 10:00:00";"14.03.2026";"*0001";"OK";"5000,00";"RUB";"5000,00";"RUB";"";"Доход";"";"Зарплата"
            """, "03-16 -900.00 RUB Кофейня", "03-14 +5000.00 RUB Зарплата", "x DECLINED"
        ),
        Layout(
            "borç ve alacak", """
            Tarih;Açıklama;Borç;Alacak;Bakiye
            14/03/2026;Market;12,50;;987,50
            16/03/2026;Maaş;;1.500,00;2.487,50
            """, "03-14 -12.50 USD Market", "03-16 +1500.00 USD Maaş"
        )
    )

    @Test
    fun `India, Bangladesh and Indonesia`() = check(
        Layout(
            "withdrawals and deposits", """
            Date,Narration,Chq./Ref.No.,Value Dt,Withdrawal Amt.,Deposit Amt.,Closing Balance
            14/03/26,UPI SHOP,000001,14/03/26,"1,250.00",,"98,750.00"
            16/03/26,SALARY,000002,16/03/26,,"1,00,000.00","1,98,750.00"
            """, "03-14 -1250.00 USD UPI SHOP", "03-16 +100000.00 USD SALARY", "= 198750.00"
        ),
        Layout(
            "Dr / Cr for the amount and for the balance", """
            Sl. No.,Date,Description,Chq / Ref number,Amount,Dr / Cr,Balance,Dr / Cr
            1,14/03/2026,UPI SHOP,U1,"1,250.00",DR,"98,750.00",CR
            2,16/03/2026,SALARY,U2,"5,000.00",CR,"1,03,750.00",CR
            """, "03-14 -1250.00 USD UPI SHOP", "03-16 +5000.00 USD SALARY", "= 103750.00"
        ),
        Layout(
            "in brackets", """
            Date,Narration,Withdrawal (Dr)/Deposit (Cr),Balance
            14/03/2026,UPI SHOP,"1,250.00(Dr)","98,750.00(Cr)"
            16/03/2026,SALARY,"5,000.00(Cr)","1,03,750.00(Cr)"
            """, "03-14 -1250.00 USD UPI SHOP", "03-16 +5000.00 USD SALARY", "= 103750.00"
        ),
        Layout(
            "a card that only marks what came in", """
            Date,Transaction Description,Amount (in Rs.)
            14/03/2026,SHOP,"1,250.00"
            15/03/2026,PAYMENT RECEIVED,"5,000.00 Cr"
            16/03/2026,CAFE,80.00
            """, "03-14 -1250.00 INR SHOP", "03-15 +5000.00 INR PAYMENT RECEIVED", "03-16 -80.00 INR CAFE"
        ),
        Layout(
            "withdraw", """
            Date,Particulars,Withdraw,Deposit,Balance
            14/03/2026,SHOP,1250.00,0.00,98750.00
            16/03/2026,SALARY,0.00,5000.00,103750.00
            """, "03-14 -1250.00 USD SHOP", "03-16 +5000.00 USD SALARY", "= 103750.00"
        ),
        Layout(
            "DB behind the amount", """
            Tanggal Transaksi,Keterangan,Cabang,Jumlah,Saldo
            14/03/2026,TOKO,0000,"150,000.00 DB","850,000.00"
            16/03/2026,GAJI,0000,"5,000,000.00 CR","5,850,000.00"
            """, "03-14 -150000.00 USD TOKO", "03-16 +5000000.00 USD GAJI", "= 5850000.00"
        )
    )

    @Test
    fun `China and Japan`() = check(
        Layout(
            "a payment service with a word for the direction", """
            导出信息：
            姓名：某某
            ----------------------
            交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号
            2026-03-16 10:00:00,餐饮美食,咖啡店,k***,咖啡,支出,12.50,余额,交易成功,1
            2026-03-15 10:00:00,日用百货,商店,s***,杂货,支出,99.00,余额,交易关闭,2
            2026-03-14 10:00:00,收入,朋友,p***,转账,收入,500.00,余额,交易成功,3
            """, "03-16 -12.50 USD 咖啡 – 咖啡店", "03-14 +500.00 USD 转账 – 朋友", "x DECLINED"
        ),
        Layout(
            "a kind of business and a word for the direction", """
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号
            2026-03-16 10:00:00,商户消费,咖啡店,咖啡,支出,¥12.50,零钱,支付成功,1
            2026-03-14 10:00:00,转账,朋友,转账备注,收入,¥500.00,/,已存入零钱,2
            """, "03-16 -12.50 CNY 咖啡 – 咖啡店", "03-14 +500.00 CNY 转账备注 – 朋友"
        ),
        Layout(
            "收入 and 支出", """
            交易日期,摘要,支出,收入,余额
            20260314,购物,12.50,,987.50
            20260316,工资,,500.00,1487.50
            """, "03-14 -12.50 USD 购物", "03-16 +500.00 USD 工资", "= 1487.50"
        )
    )

    @Test
    fun `Arab countries`() = check(
        Layout(
            "مدين ودائن", """
            التاريخ,الوصف,مدين,دائن,الرصيد
            14/03/2026,بقالة,12.500,,987.500
            16/03/2026,راتب,,500.000,1487.500
            """, "03-14 -12.500 KWD بقالة", "03-16 +500.000 KWD راتب"
        ),
        Layout(
            "a word behind the amount", """
            التاريخ,البيان,المبلغ
            ١٤/٠٣/٢٠٢٦,بقالة,١٬٢٥٠٫٥٠ مدين
            ١٦/٠٣/٢٠٢٦,راتب,٥٬٠٠٠٫٠٠ دائن
            """, "03-14 -1250.50 USD بقالة", "03-16 +5000.00 USD راتب"
        ),
        Layout(
            "only the balance says it", """
            Date,Details,Amount,Balance
            14/03/2026,OPENING,1000.00,1000.00
            14/03/2026,SHOP,12.50,987.50
            15/03/2026,CAFE,7.50,980.00
            16/03/2026,SALARY,500.00,1480.00
            """, "?", "03-14 -12.50 USD SHOP", "03-15 -7.50 USD CAFE", "03-16 +500.00 USD SALARY", "= 1480.00"
        )
    )

    @Test
    fun `services that work in many countries`() = check(
        Layout(
            "with a fee and a state", """
            Type,Product,Started Date,Completed Date,Description,Amount,Fee,Currency,State,Balance
            CARD_PAYMENT,Current,2026-03-02 10:00:00,2026-03-03 09:00:00,Shop,-10.00,0.00,EUR,COMPLETED,90.00
            CARD_PAYMENT,Current,2026-03-04 10:00:00,,Hotel,-50.00,0.00,EUR,REVERTED,
            ATM,Current,2026-03-06 10:00:00,2026-03-06 10:00:00,Cash,-20.00,1.50,EUR,COMPLETED,68.50
            FEE,Current,2026-03-07 10:00:00,2026-03-07 10:00:00,Plan,0.00,8.00,EUR,COMPLETED,60.50
            TOPUP,Current,2026-03-08 10:00:00,2026-03-08 10:00:00,Top-up,100.00,1.00,EUR,COMPLETED,159.50
            CARD_PAYMENT,Current,2026-03-09 10:00:00,,Kiosk,-3.00,0.00,EUR,PENDING,
            """, "03-02 -10.00 EUR Shop", "03-06 -21.50 EUR Cash – Fee 1.50", "03-07 -8.00 EUR Plan – Fee 8.00", "03-08 +99.00 EUR Top-up – Fee 1.00",
            "03-09 -3.00 EUR Kiosk (pending)", "x DECLINED", "= 159.50"
        ),
        Layout(
            "gross, fee and net", """
            "Date","Time","TimeZone","Name","Type","Status","Currency","Gross","Fee","Net","Balance"
            "14/03/2026","10:00:00","UTC","Shop","Express Checkout Payment","Completed","EUR","-12,50","0,00","-12,50","87,50"
            "16/03/2026","11:00:00","UTC","Customer","Mobile Payment","Completed","EUR","100,00","-3,00","97,00","184,50"
            """, "03-14 -12.50 EUR Shop", "03-16 +97.00 EUR Customer", "= 184.50"
        ),
        Layout(
            "the fee is in the amount", """
            TransferWise ID,Date,Amount,Currency,Description,Payment Reference,Running Balance,Exchange From,Exchange To,Total fees
            T1,16-03-2026,-101.00,EUR,Sent money,,899.00,,,1.00
            T2,14-03-2026,1000.00,EUR,Received money,,1000.00,,,0.00
            """, "03-16 -101.00 EUR Sent money", "03-14 +1000.00 EUR Received money", "= 899.00"
        ),
        Layout(
            "an account on the phone", """
            "Date","Payee","Account number","Transaction type","Payment reference","Amount (EUR)","Amount (Foreign Currency)","Type Foreign Currency","Exchange Rate"
            "2026-03-14","Shop","","MasterCard Payment","","-12.5","-15.0","USD","1.2"
            "2026-03-16","Employer","DE01","Income","PAY","500.0","","",""
            """, "03-14 -12.5 EUR Shop", "03-16 +500.0 EUR Employer – PAY"
        )
    )
}
