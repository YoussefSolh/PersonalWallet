package com.youssefsolh.personalwallet.domain.importing

/** The apps whose files are recognised by their column names. The names of the apps are the same in every language. */
enum class SourceApp(val title: String?) {
    /** This app itself. The screens have its name. */
    THIS_APP(null),
    MONEY_LOVER("Money Lover"),
    MONEFY("Monefy"),
    BLUECOINS("Bluecoins"),
    MONEY_MANAGER("Money Manager"),
    BUDGETBAKERS("Wallet by BudgetBakers"),
    SPENDEE("Spendee"),
    ONE_MONEY("1Money"),
    CASHEW("Cashew"),
    IVY_WALLET("Ivy Wallet"),
    MY_EXPENSES("My Expenses")
}

/**
 * How the files of an app are laid out. What the app means by its words, how it writes a transfer
 * for example, is in [EntryReader].
 */
internal class KnownFormat(
    val app: SourceApp,
    /** Column names that no other app writes together. One of these sets is enough. */
    private val marks: List<Set<String>>,
    /** Where each field is. The first of the names that the file has. */
    private val names: Map<ImportField, List<String>>,
    /** Whether the other columns are found by [ColumnNames], because the app translates them. */
    private val isTranslated: Boolean = false,
    /** What the app means by words that could mean anything elsewhere. */
    val typeWords: Map<String, RowKind> = emptyMap(),
    /** For an app that translates its column names but never changes their order. */
    private val positions: Map<ImportField, Int> = emptyMap(),
    private val matchesOtherwise: (List<String>) -> Boolean = { false }
) {
    fun matches(header: List<String>): Boolean = marks.any { header.containsAll(it) } || matchesOtherwise(header)

    fun columns(header: List<String>): Map<ImportField, Int> {
        val known = names.mapNotNull { (field, options) ->
            options.firstNotNullOfOrNull { name -> header.indexOf(name).takeIf { it >= 0 } }?.let { field to it }
        }.toMap()
        return if (isTranslated) ColumnNames.assign(header, known) else known + positions
    }
}

/**
 * The layouts were read from the source and the test files of open projects that write or read
 * them, named with each. Column names are as [ColumnNames.fold] writes them.
 */
internal object KnownFormats {

    fun find(header: List<String>): KnownFormat? = all.firstOrNull { it.matches(header) }

    private fun marks(vararg names: String) = names.map { it.split(", ").toSet() }

    private fun names(vararg columns: Pair<ImportField, String>) = columns.associate { (field, names) -> field to names.split(", ") }

    /**
     * The export of a wallet in the first versions of this app. Later ones are in [OwnTables]:
     * Date,Type,Amount,Category,Description,Wallet
     * Date,Time,Type,Amount,Currency,Category,Category Color,Description,Wallet,Transaction ID
     */
    private val thisAppBefore = KnownFormat(
        app = SourceApp.THIS_APP,
        marks = marks("category color, transaction id, wallet"),
        names = names(
            ImportField.DATE to "date", ImportField.TIME to "time", ImportField.TYPE to "type", ImportField.AMOUNT to "amount",
            ImportField.CURRENCY to "currency", ImportField.CATEGORY to "category", ImportField.DESCRIPTION to "description",
            ImportField.WALLET to "wallet", ImportField.ENTRY_ID to "transaction id"
        ),
        matchesOtherwise = { it == listOf("date", "type", "amount", "category", "description", "wallet") }
    )

    /**
     * ID;Note;Amount;Category;Account;Currency;Date;Event;Exclude Report
     *   (github.com/EftikharAzim/LedgerX, scripts/imports_check.cjs; github.com/phucx314/iomoney, src/data/csv.ts)
     * Id,Date,Category,Subcategory,Amount,Currency,Wallet,Note,With,Event,Exclude from report,Members
     *   (github.com/aBooDyy/financial-planner-frontend, money-lover.csv; github.com/at6pm/6pm, import-file.test.ts)
     * Id, Date, Category, Amount, Currency, Note, Wallet, separated by tabs, in UTF-16
     *   (github.com/panachainy/streamlit-pd-101, src/main.py)
     */
    private val moneyLover = KnownFormat(
        app = SourceApp.MONEY_LOVER,
        marks = marks("exclude report, category, amount, date", "exclude from report, category, amount, date"),
        names = names(
            ImportField.DATE to "date", ImportField.CATEGORY to "category", ImportField.SUBCATEGORY to "subcategory",
            ImportField.AMOUNT to "amount", ImportField.CURRENCY to "currency", ImportField.WALLET to "wallet, account",
            ImportField.DESCRIPTION to "display name, note", ImportField.MORE_DESCRIPTION to "note",
            // A journey for example, with all that was spent on it: the same as a tag here
            ImportField.TAGS to "event"
        ),
        matchesOtherwise = { it == listOf("id", "date", "category", "amount", "currency", "note", "wallet") }
    )

    /**
     * date,account,category,amount,currency,converted amount,currency,description
     *   (github.com/antlko/moneyfly, docs/MONEFY-PARITY.md, checked there against two real files;
     *   github.com/khmelevartem/envelopes, MonefyDataColumnsTest.kt)
     */
    private val monefy = KnownFormat(
        app = SourceApp.MONEFY,
        marks = marks("date, account, category, amount, currency, converted amount, description"),
        names = names(
            ImportField.DATE to "date", ImportField.WALLET to "account", ImportField.CATEGORY to "category",
            ImportField.AMOUNT to "amount", ImportField.CURRENCY to "currency", ImportField.DESCRIPTION to "description"
        )
    )

    /**
     * Type,Date,Set Time,Name,Amount,Currency,Exchange Rate,Category Group,Category,Account,Notes,Labels,Status
     *   (github.com/usmankaraamat/Hisaab, src/import/bluecoins.js, from a real file; the same columns in
     *   github.com/Ivy-Apps/ivy-wallet, CSVMapper.kt)
     * (1)Type,(2)Date,(3)Item or Payee,(4)Amount,(5)Parent Category,(6)Category,(7)Account Type,(8)Account,(9)Notes,(10) Label,(11) Status,(12) Split,
     * the template for its own import, which many people keep their history in
     *   (github.com/HenriqBatista/App-Financas, importacao-csv.md; github.com/lyskouski/app-finance, app_import_parser_test.dart)
     */
    private val bluecoins = KnownFormat(
        app = SourceApp.BLUECOINS,
        marks = marks(
            "type, date, set time, amount, category, account",
            "type, date, amount, category group, category, account, exchange rate",
            "type, date, item or payee, amount, account type, account"
        ),
        names = names(
            ImportField.TYPE to "type", ImportField.DATE to "date", ImportField.TIME to "set time", ImportField.AMOUNT to "amount",
            ImportField.CURRENCY to "currency", ImportField.CATEGORY to "category group, parent category, category type, category group name",
            ImportField.SUBCATEGORY to "category", ImportField.WALLET to "account",
            ImportField.DESCRIPTION to "name, title, item or payee, item", ImportField.MORE_DESCRIPTION to "notes, note", ImportField.STATUS to "status",
            ImportField.TAGS to "labels, label"
        )
    )

    /**
     * Money Manager by Realbyte. The sixth column is named after the main currency:
     * Date,Account,Category,Subcategory,Note,INR,Income/Expense,Description,Amount,Currency,Account
     *   (github.com/gammaSpeck/expense-tracker, from-money-manager-realbyte.md)
     * The same with "Tag" in front of "Description"
     *   (github.com/windymv025/our-money-management, money-manager-export-format.md, from a real file)
     * Its own template has "Amount" for the sixth column (github.com/logickoder/danfo, import-targets.md)
     */
    private val moneyManager = KnownFormat(
        app = SourceApp.MONEY_MANAGER,
        marks = marks("income expense, subcategory, category, note, account", "income expense, subcategory, category, note, accounts"),
        names = names(
            ImportField.DATE to "date, period", ImportField.WALLET to "account, accounts", ImportField.CATEGORY to "category",
            ImportField.SUBCATEGORY to "subcategory", ImportField.DESCRIPTION to "note", ImportField.MORE_DESCRIPTION to "description",
            ImportField.TYPE to "income expense", ImportField.AMOUNT to "amount", ImportField.CURRENCY to "currency", ImportField.TAGS to "tag, tags"
        )
    )

    /**
     * account;category;currency;amount;ref_currency_amount;type;payment_type;payment_type_local;note;date;…;transfer;payee;labels;…
     *   (github.com/Prajwalsrinvas/wallet_to_cashew_converter, README.md; github.com/enrique-lozano/Monekin, csv_import_templates.dart)
     */
    private val budgetBakers = KnownFormat(
        app = SourceApp.BUDGETBAKERS,
        marks = marks("account, category, currency, amount, ref currency amount, type, date"),
        names = names(
            ImportField.WALLET to "account", ImportField.CATEGORY to "category", ImportField.CURRENCY to "currency",
            ImportField.AMOUNT to "amount", ImportField.TYPE to "type", ImportField.DATE to "date", ImportField.IS_TRANSFER to "transfer",
            ImportField.DESCRIPTION to "payee, note", ImportField.MORE_DESCRIPTION to "note", ImportField.TAGS to "labels"
        )
    )

    /**
     * Date,Wallet,Type,Category name,Amount,Currency,Note,Labels,Author
     *   (github.com/wendyliga/firefly-iii-spendee-import, compose.py; github.com/enrique-lozano/Monekin, csv_import_templates.dart)
     */
    private val spendee = KnownFormat(
        app = SourceApp.SPENDEE,
        marks = marks("date, wallet, type, category name, amount, currency, author", "date, wallet, type, category name, amount, currency, labels"),
        names = names(
            ImportField.DATE to "date", ImportField.WALLET to "wallet", ImportField.TYPE to "type", ImportField.CATEGORY to "category name",
            ImportField.AMOUNT to "amount", ImportField.CURRENCY to "currency", ImportField.DESCRIPTION to "note",
            ImportField.TAGS to "labels"
        )
    )

    /**
     * "DATE","TYPE","FROM ACCOUNT","TO ACCOUNT / TO CATEGORY","AMOUNT","CURRENCY","AMOUNT 2","CURRENCY 2","TAGS","NOTES", and
     * below the transactions a second table with the balance of each account.
     *   (github.com/bladeours/budget-project, onemoney.csv; github.com/geserdugarov/6Money, legacy-ledger.csv)
     * The names are translated but the order is not (github.com/navi705/MyBudget, import_utils_onemoney_csv_test.dart), so the
     * file is known by its seventh and eighth column, which repeat the two before with a 2.
     */
    private val oneMoney = KnownFormat(
        app = SourceApp.ONE_MONEY,
        marks = emptyList(),
        names = emptyMap(),
        positions = mapOf(
            ImportField.DATE to 0, ImportField.TYPE to 1, ImportField.WALLET to 2, ImportField.OTHER_WALLET to 3, ImportField.AMOUNT to 4,
            ImportField.CURRENCY to 5, ImportField.OTHER_AMOUNT to 6, ImportField.OTHER_CURRENCY to 7, ImportField.TAGS to 8,
            ImportField.DESCRIPTION to 9
        ),
        matchesOtherwise = { it.size == 10 && it[6] == it[4] + " 2" && it[7] == it[5] + " 2" }
    )

    /**
     * account,amount,currency,title,note,date,income,type,category name,subcategory name,color,icon,emoji,budget,objective
     *   (github.com/jameskokoska/Cashew, budget/lib/widgets/exportCSV.dart)
     */
    private val cashew = KnownFormat(
        app = SourceApp.CASHEW,
        marks = marks("account, amount, currency, title, note, date, income, category name, subcategory name"),
        names = names(
            ImportField.WALLET to "account", ImportField.AMOUNT to "amount", ImportField.CURRENCY to "currency",
            ImportField.DESCRIPTION to "title", ImportField.MORE_DESCRIPTION to "note", ImportField.DATE to "date",
            ImportField.TYPE to "income", ImportField.CATEGORY to "category name", ImportField.SUBCATEGORY to "subcategory name"
        ),
        typeWords = mapOf("true" to RowKind.INCOME, "false" to RowKind.EXPENSE)
    )

    /**
     * Date,Title,Category,Account,Amount,Currency,Type,Transfer Amount,Transfer Currency,To Account,Receive Amount,Receive Currency,
     * Description,Due Date,ID, in UTF-16
     *   (github.com/Ivy-Apps/ivy-wallet, IvyCsvRow.kt and ExportCsvUseCase.kt; without the currencies in older versions, CSVMapper.kt)
     */
    private val ivyWallet = KnownFormat(
        app = SourceApp.IVY_WALLET,
        marks = marks("date, title, category, account, amount, type, transfer amount, to account, due date"),
        names = names(
            ImportField.DATE to "date", ImportField.DESCRIPTION to "title", ImportField.MORE_DESCRIPTION to "description",
            ImportField.CATEGORY to "category", ImportField.WALLET to "account", ImportField.AMOUNT to "amount",
            ImportField.CURRENCY to "currency", ImportField.TYPE to "type", ImportField.OTHER_WALLET to "to account",
            ImportField.TRANSFER_AMOUNT to "transfer amount", ImportField.OTHER_AMOUNT to "receive amount",
            ImportField.OTHER_CURRENCY to "receive currency", ImportField.DUE_DATE to "due date"
        )
    )

    /**
     * "Split transaction";"Date";"Counterparty";"Income";"Expense";"Category";"Notes";"Payment method";"Status";…, in the language
     * of the app, with more or fewer columns depending on what the user has chosen there.
     *   (github.com/mtotschnig/MyExpenses, CsvExporter.kt, ExportTest.kt and the strings.xml of each language)
     */
    private val splitNames = listOf(
        "split transaction", "款项拆分交易", "分割交易", "भाजित लेनदेन", "transacción dividida", "تقسيم العمليات", "opération ventilée",
        "স্প্লিট লেনদেন", "transação dividida", "разделённая операция", "bagi transaksi"
    ).map { it.fold() }

    private val myExpenses = KnownFormat(
        app = SourceApp.MY_EXPENSES,
        marks = splitNames.map { setOf(it) },
        names = mapOf(
            ImportField.SPLIT to splitNames,
            ImportField.STATUS to listOf("status", "状态", "स्थिति", "estado", "الحالات", "état", "অবস্থা", "статус").map { it.fold() }
        ),
        isTranslated = true
    )

    // The narrow ones first: some of the others would fit their files too
    private val all = listOf(thisAppBefore) + OwnTables.formats +
        listOf(ivyWallet, cashew, monefy, moneyManager, budgetBakers, spendee, bluecoins, moneyLover, oneMoney, myExpenses)
}
