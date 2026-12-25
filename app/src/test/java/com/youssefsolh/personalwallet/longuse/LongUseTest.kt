package com.youssefsolh.personalwallet.longuse

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import com.youssefsolh.personalwallet.testutil.FixedTime
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

/**
 * Lives through months with the app, on a real database, doing everything it offers in an order that
 * nobody has planned. After every single step all numbers are compared with ones that are worked out
 * a second time, in a simpler way: see [Person], [Books] and [Audit].
 *
 * The order is random but always the same, so a failure comes back. It is reported as the shortest
 * list of steps that still fails.
 *
 * Usually this takes some seconds. For 300 lives of 150 steps each, from the thousandth on:
 *
 *     ./gradlew testDebugUnitTest --tests '*LongUseTest' -PlongUse=300x150 -PlongUse.first=1000
 */
@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.youssefsolh.personalwallet.domain", "com.youssefsolh.personalwallet.data"])
class LongUseTest {

    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val time = FixedTime("Asia/Beirut")

    /** So many lives, each with so many steps. */
    private val size = (System.getProperty("longUse") ?: "8x50").split('x').map { it.toInt() }
    private val firstLife = System.getProperty("longUse.first")?.toInt() ?: 1

    private class Failure(val at: Int, val diary: List<String>, val cause: Throwable)

    @Test
    fun `whatever somebody does, all numbers stay right and nothing gets lost`() {
        val (lives, steps) = size
        for (life in firstLife until firstLife + lives) {
            val planned = plan(Random(life), steps)
            val failure = live(planned) ?: continue
            val (shortest, reason) = shorten(planned.take(failure.at + 1), failure)
            throw AssertionError(
                "Life $life went wrong. The shortest way there has ${shortest.size} steps:\n" +
                    reason.diary.joinToString("\n") { "  $it" } + "\n" + reason.cause.message,
                reason.cause
            )
        }
    }

    private fun plan(random: Random, length: Int): List<Step> {
        val deeds = Deed.entries.flatMap { deed -> List(deed.weight) { deed } }
        return List(length) { Step(deeds[random.nextInt(deeds.size)], random.nextInt()) }
    }

    private var lives = 0

    /** Returns what went wrong, or null. */
    private fun live(steps: List<Step>): Failure? = runBlocking {
        time.moveTo("Asia/Beirut")
        val clock = PhoneClock(time.at("2027-01-29T18:30"))
        AppWithoutScreens(folder.newFolder(), "life${++lives}").use { app ->
            val person = Person(app, clock)
            val audit = Audit(app, clock)
            person.start()
            steps.forEachIndexed { index, step ->
                try {
                    person.take(step)
                    audit.check(Random(step.seed))
                    if (index % STEPS_BETWEEN_PHONES == 0 || index == steps.lastIndex) {
                        moveToAnotherPhone(app)
                        exportEverything(ExportCheck(app, clock), Random(step.seed))
                        AppWithoutScreens(folder.newFolder(), "year${++lives}").use { ForecastCheck(app, clock).check(it) }
                    }
                } catch (e: Throwable) {
                    return@runBlocking Failure(index, person.diary.toList(), e)
                }
            }
        }
        null
    }

    /** A backup that is restored into an empty app brings everything, and nothing is different there. */
    private suspend fun moveToAnotherPhone(app: AppWithoutScreens) {
        val data = app.backups.createBackup().getOrThrow()
        AppWithoutScreens(folder.newFolder(), "phone${++lives}").use { other ->
            other.backups.restoreBackup(BackupFormat.decode(BackupFormat.encode(data))).getOrThrow()
            val arrived = other.backups.createBackup().getOrThrow()
            assertWithMessage("On another phone").that(arrived.withoutIds()).containsExactlyElementsIn(data.withoutIds()).inOrder()
            assertThat(arrived.currenciesAsText()).containsExactlyElementsIn(data.currenciesAsText()).inOrder()
            Books.of(other).requireSound()
        }
    }

    private suspend fun exportEverything(export: ExportCheck, random: Random) {
        export.check(random)
        export.checkPdf(random)
        AppWithoutScreens(folder.newFolder(), "export${++lives}").use { export.importInto(it) }
    }

    /** Leaves out one part after the other, as long as something still goes wrong without it. */
    private fun shorten(steps: List<Step>, failure: Failure): Pair<List<Step>, Failure> {
        var shortest = steps
        var reason = failure
        var part = steps.size / 2
        while (part >= 1) {
            var from = 0
            while (from < shortest.size) {
                val fewer = shortest.filterIndexed { index, _ -> index !in from until from + part }
                val still = if (fewer.isEmpty()) null else live(fewer)
                if (still == null) {
                    from += part
                } else {
                    shortest = fewer.take(still.at + 1)
                    reason = still
                }
            }
            part /= 2
        }
        return shortest to reason
    }

    private companion object {
        const val STEPS_BETWEEN_PHONES = 20
    }
}
