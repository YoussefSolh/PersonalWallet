package com.youssefsolh.personalwallet.bankyear

import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import com.youssefsolh.personalwallet.testutil.FixedTime
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Many households, a part of them in each class. */
@RunWith(RobolectricTestRunner::class)
abstract class BankYears(private val seeds: IntRange, private val style: BankYear.Style) {

    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val time = FixedTime("Europe/Berlin")

    @Test
    fun `years`() {
        val all = LinkedHashMap<String, MutableList<String>>()
        var statements = 0
        var lines = 0
        var undone = 0
        var questions = 0
        var lives = 0
        val began = System.nanoTime()
        for (seed in seeds) {
            if (System.nanoTime() - began > 11 * 60_000_000_000L) break
            lives++
            val report = AppWithoutScreens(folder.newFolder(), "bank$seed").use { app ->
                runBlocking {
                    val year = BankYear(app, seed, style)
                    try { year.live() } catch (e: Throwable) { year.report.apply { add("CRASH ${e::class.simpleName}", "seed $seed: ${e.stackTraceToString().take(2500)}") } }
                }
            }
            statements += report.statements
            lines += report.lines
            undone += report.undone
            questions += report.questions
            report.found.forEach { (kind, texts) -> all.getOrPut(kind) { ArrayList() } += texts }
        }
        val summary = "SUM $lives lives, $statements statements, $lines lines, $questions questions, $undone undone\n" +
            all.entries.sortedByDescending { it.value.size }.joinToString("\n") { "KIND ${it.value.size} x ${it.key}" } + "\n" +
            all.entries.joinToString("\n") { (kind, texts) -> texts.take(4).joinToString("\n") { "EXAMPLE $kind: $it" } }
        throw AssertionError(summary)
    }
}

class BankYearA : BankYears(5001..5400, BankYear.Style(careful = true, cash = false, tips = false))
class BankYearB : BankYears(6001..6400, BankYear.Style(careful = true, cash = false))
class BankYearC : BankYears(7001..7400, BankYear.Style(careful = true, tips = false, overlap = false, knowsWhich = false))
class BankYearD : BankYears(8001..8300, BankYear.Style(careful = true, cash = false, tips = false, joins = 12, months = 3, backdates = false))
