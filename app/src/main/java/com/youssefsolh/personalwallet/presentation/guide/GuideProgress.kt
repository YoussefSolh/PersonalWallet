package com.youssefsolh.personalwallet.presentation.guide

/**
 * How far somebody has got in a tour. Every way on is a function that returns where it leads, or null when
 * the tour is over. Nothing here knows a screen, so that all ways can be tested.
 */
data class GuideProgress(
    val tour: GuideTour,
    val stepIndex: Int = 0,
    val moveIndex: Int = 0,
    /** Steps that were left out because there was nothing to show. They are not counted for the user. */
    val leftOut: Int = 0,
    /** Something of this step has been on the screen. */
    val hasShown: Boolean = false,
    /** The tour itself has to open the page of the move, because the user has not gone there. */
    val opens: Boolean = false
) {
    val step: GuideStep get() = tour.steps[stepIndex]
    val move: GuideMove get() = step.moves[moveIndex]

    /** The number of this step and how many there are, as the user counts them. */
    fun number(facts: GuideFacts): Int = tour.steps.take(stepIndex + 1).count { it.isFor(facts) } - leftOut
    fun count(facts: GuideFacts): Int = tour.steps.count { it.isFor(facts) } - leftOut

    fun isLastMove(): Boolean = moveIndex == step.moves.lastIndex
    fun isEnd(facts: GuideFacts): Boolean = isLastMove() && nextStep(facts) == null

    fun shown(): GuideProgress = if (hasShown) this else copy(hasShown = true)

    /** The move is done, or was read. */
    fun next(facts: GuideFacts): GuideProgress? = if (isLastMove()) nextStep(facts) else at(moveIndex + 1)

    /** "Not now", and also what follows the last move of a step. */
    fun nextStep(facts: GuideFacts): GuideProgress? = nextStep(facts, leftOut)

    private fun nextStep(facts: GuideFacts, leftOut: Int): GuideProgress? {
        val next = (stepIndex + 1..tour.steps.lastIndex).firstOrNull { tour.steps[it].isFor(facts) } ?: return null
        val step = tour.steps[next]
        return GuideProgress(tour, stepIndex = next, leftOut = leftOut, opens = step.moves.first().place != move.place)
    }

    /** What the move points at is not there. Without a way in, the rest of the step makes no sense either. */
    fun withoutTarget(facts: GuideFacts): GuideProgress? = when {
        move.action != GuideAction.OPEN && !isLastMove() -> at(moveIndex + 1)
        else -> nextStep(facts, if (hasShown) leftOut else leftOut + 1)
    }

    /** Goes on after the user was somewhere else. Where the tour can't go by itself, it begins with the way there. */
    fun again(): GuideProgress = copy(moveIndex = (moveIndex downTo 0).first { step.moves[it].place.route != null }, opens = true)

    /**
     * Another page is open, by whatever way. Null as [place] is a page that no tour knows.
     * [isSaved] tells whether the form that was open before has been saved.
     */
    fun arrivedAt(place: GuidePlace?, isSaved: Boolean, facts: GuideFacts): GuideProgress? {
        if (place == move.place) return if (opens) copy(opens = false) else this
        if (opens) return this
        val moves = step.moves
        // What belongs to one page is one after the other
        val lastHere = (moveIndex..moves.lastIndex).last { index -> (moveIndex..index).all { moves[it].place == move.place } }
        val following = moves.getOrNull(lastHere + 1)
        return when {
            // The user may have saved before the tour got to the button, with the keyboard
            moves[lastHere].action == GuideAction.SAVE && isSaved ->
                (if (following == null) nextStep(facts) else at(lastHere + 1))?.let { it.copy(opens = it.move.place != place) }
            move.action == GuideAction.OPEN && following?.place == place -> at(lastHere + 1).copy(opens = false)
            else -> {
                // Left without having done it: the way in is shown again
                val before = moves.take(moveIndex).indexOfLast { it.place == place }
                if (before >= 0) at(before).copy(opens = false) else this
            }
        }
    }

    private fun at(index: Int) = copy(moveIndex = index, opens = step.moves[index].place != move.place)

    /** For the memory of the phone, by names: the order of the tours may change with an update. */
    fun asText(): String = listOf(tour.name, stepIndex, moveIndex, leftOut, hasShown, opens).joinToString("/")

    companion object {
        /** The first step that fits the user, or null when a tour has none. */
        fun start(tour: GuideTour, facts: GuideFacts): GuideProgress? {
            val first = tour.steps.indexOfFirst { it.isFor(facts) }
            return if (first < 0) null else GuideProgress(tour, stepIndex = first, opens = true)
        }

        /** Null for what does not lead anywhere, such as a step that no longer exists after an update. */
        fun ofText(text: String?): GuideProgress? {
            val parts = text?.split("/")?.takeIf { it.size == 6 } ?: return null
            val tour = GuideTour.entries.find { it.name == parts[0] } ?: return null
            val (step, move, leftOut) = parts.subList(1, 4).map { it.toIntOrNull() ?: return null }
            if (tour.steps.getOrNull(step)?.moves?.getOrNull(move) == null) return null
            return GuideProgress(tour, step, move, leftOut, parts[4].toBoolean(), parts[5].toBoolean())
        }
    }
}
