package com.youssefsolh.personalwallet.presentation.guide

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.R
import org.junit.Test
import java.io.File

class GuideProgressTest {

    private val nothingDue = GuideFacts()
    private val somethingDue = GuideFacts(hasDueDates = true)
    private val start = GuideProgress.start(GuideTour.FIRST_STEPS, nothingDue)!!

    private fun at(target: GuideTarget, tour: GuideTour = GuideTour.FIRST_STEPS): GuideProgress {
        tour.steps.forEachIndexed { step, it ->
            val move = it.moves.indexOfFirst { move -> move.target == target }
            if (move >= 0) return GuideProgress(tour, step, move, hasShown = true)
        }
        error("No $target in $tour")
    }

    private fun GuideProgress.go(place: GuidePlace, isSaved: Boolean = false, facts: GuideFacts = nothingDue) = arrivedAt(place, isSaved, facts)

    @Test
    fun `the first tour is five steps long, whatever the user has`() {
        listOf(nothingDue, somethingDue).forEach { assertThat(start.count(it)).isEqualTo(5) }
        assertThat(start.number(nothingDue)).isEqualTo(1)
    }

    @Test
    fun `it goes on with what the user does`() {
        val form = start.go(GuidePlace.HOME)!!.shown().go(GuidePlace.WALLET)!!
        assertThat(form.move.target).isEqualTo(GuideTarget.WALLET_BALANCE)
        val save = form.next(nothingDue)!!
        assertThat(save.move.target).isEqualTo(GuideTarget.SAVE_WALLET)

        val home = save.go(GuidePlace.HOME, isSaved = true)!!
        assertThat(home.move.target).isEqualTo(GuideTarget.ADD_WALLET)
        assertThat(home.opens).isFalse()
        assertThat(home.number(nothingDue)).isEqualTo(2)
    }

    @Test
    fun `a form that was saved with the keyboard counts, before the tour got to the button`() {
        val home = at(GuideTarget.AMOUNT).go(GuidePlace.HOME, isSaved = true)!!
        assertThat(home.move.target).isEqualTo(GuideTarget.LATEST)
    }

    @Test
    fun `a form that was left without saving leads back to the way in`() {
        listOf(GuideTarget.AMOUNT, GuideTarget.SAVE_ENTRY).forEach { target ->
            val home = at(target).go(GuidePlace.HOME)!!
            assertThat(home.move.target).isEqualTo(GuideTarget.ADD)
            assertThat(home.opens).isFalse()
        }
    }

    @Test
    fun `a page that has nothing to do with the tour changes nothing`() {
        val here = at(GuideTarget.AMOUNT)
        assertThat(here.arrivedAt(null, isSaved = false, nothingDue)).isEqualTo(here)
        assertThat(here.go(GuidePlace.BACKUP)).isEqualTo(here)
        // And the tour goes on when the user is back
        assertThat(here.go(GuidePlace.ENTRY)).isEqualTo(here)
    }

    @Test
    fun `not now leads from everywhere to the next step, and on to the end`() {
        GuideTour.entries.forEach { tour ->
            tour.steps.forEachIndexed { index, step ->
                step.moves.indices.forEach { move ->
                    var progress: GuideProgress? = GuideProgress(tour, index, move)
                    var before = -1
                    while (progress != null) {
                        assertThat(progress.stepIndex).isGreaterThan(before)
                        before = progress.stepIndex
                        progress = progress.nextStep(nothingDue)
                    }
                }
            }
        }
    }

    @Test
    fun `not now on a form opens the page of the next step`() {
        val next = at(GuideTarget.AMOUNT).nextStep(nothingDue)!!
        assertThat(next.move.place).isEqualTo(GuidePlace.HOME)
        assertThat(next.opens).isTrue()
        assertThat(next.go(GuidePlace.HOME)!!.opens).isFalse()
    }

    @Test
    fun `a step without a way in is left out and not counted`() {
        // After a restore there is no question for the purse
        val next = start.withoutTarget(nothingDue)!!
        assertThat(next.move.target).isEqualTo(GuideTarget.ADD_WALLET)
        assertThat(next.number(nothingDue)).isEqualTo(1)
        assertThat(next.count(nothingDue)).isEqualTo(4)
    }

    @Test
    fun `a field that is not there is passed over, and the step still counts`() {
        val next = at(GuideTarget.WALLET_CURRENCY).withoutTarget(nothingDue)!!
        assertThat(next.move.target).isEqualTo(GuideTarget.SAVE_WALLET)
        // Without any expense, Home still shows what there is
        val total = at(GuideTarget.LATEST).copy(hasShown = false).withoutTarget(nothingDue)!!
        assertThat(total.move.target).isEqualTo(GuideTarget.TOTAL)
        assertThat(total.count(nothingDue)).isEqualTo(5)
    }

    @Test
    fun `the last step asks about reminders only when something is due on a day`() {
        val total = at(GuideTarget.TOTAL)
        assertThat(total.next(somethingDue)!!.move.action).isEqualTo(GuideAction.ASK)
        val manual = total.next(nothingDue)!!
        assertThat(manual.move.target).isEqualTo(GuideTarget.SETTINGS)
        assertThat(manual.number(nothingDue)).isEqualTo(5)
        assertThat(manual.isEnd(nothingDue)).isTrue()
        assertThat(manual.next(nothingDue)).isNull()
    }

    @Test
    fun `every tour ends when nothing at all is there`() {
        GuideTour.entries.forEach { tour ->
            var progress = GuideProgress.start(tour, nothingDue)
            var times = 0
            while (progress != null) {
                assertWithMessage("$tour").that(times++).isLessThan(50)
                progress = progress.withoutTarget(nothingDue)
            }
        }
    }

    @Test
    fun `what the tour can't open by itself begins with the way there`() {
        val again = at(GuideTarget.WALLET_BALANCE).again()
        assertThat(again.move.target).isEqualTo(GuideTarget.FIRST_BALANCE)
        assertThat(again.opens).isTrue()
        assertThat(at(GuideTarget.AMOUNT).again().move.target).isEqualTo(GuideTarget.AMOUNT)
    }

    /** Nothing happens there while the tour speaks of it, so its words may not ask for a tap. */
    @Test
    fun `what is only to be read asks for nothing`() {
        val texts = File("src/main/res/values/strings_guide.xml").readText()
        val byId = Regex("<string name=\"(\\w+)\">(.*?)</string>").findAll(texts).associate { it.groupValues[1] to it.groupValues[2] }
        val moves = GuideTour.entries.flatMap { it.steps }.flatMap { it.moves }.filter { it.action == GuideAction.LOOK }
        assertThat(moves).isNotEmpty()
        val names = R.string::class.java.fields.associate { it.getInt(null) to it.name }
        val wrong = moves.map { byId.getValue(names.getValue(it.text)) }.distinct()
            .filter { Regex("\\b(tap|choose|select|pick|type|enter|change|open (?:the|your))\\b", RegexOption.IGNORE_CASE).containsMatchIn(it) }
        assertThat(wrong).isEmpty()
    }

    @Test
    fun `it is the same after the phone has closed the app`() {
        listOf(start, at(GuideTarget.SAVE_ENTRY), at(GuideTarget.BACKUP_DRIVE, GuideTour.BACKUP).copy(leftOut = 1)).forEach {
            assertThat(GuideProgress.ofText(it.asText())).isEqualTo(it)
        }
    }

    @Test
    fun `what another version of the app has kept is not trusted`() {
        listOf(null, "", "FIRST_STEPS", "GONE/0/0/0/true/false", "FIRST_STEPS/99/0/0/true/false", "FIRST_STEPS/0/x/0/true/false")
            .forEach { assertThat(GuideProgress.ofText(it)).isNull() }
    }
}
