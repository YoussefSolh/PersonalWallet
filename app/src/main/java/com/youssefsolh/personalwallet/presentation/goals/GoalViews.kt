package com.youssefsolh.personalwallet.presentation.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.GoalPlan
import com.youssefsolh.personalwallet.domain.model.GoalStep
import com.youssefsolh.personalwallet.domain.model.SavingsGoal
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.common.asButton
import com.youssefsolh.personalwallet.presentation.ui.common.formatPercent
import java.math.BigDecimal

/** One goal in a list: how far it is, and what gets it there. */
@Composable
fun GoalCard(goal: SavingsGoal, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(onClick = onClick, modifier = modifier.fillMaxWidth().asButton()) {
        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CategoryAvatar(icon = goal.symbol, colorHex = null, size = 40.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = goal.name,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!goal.isFinished) {
                        Text(
                            text = percentText(goal),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                if (goal.isFinished) {
                    Text(
                        text = stringResource(R.string.goal_finished),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    GoalBar(goal)
                    Text(
                        text = savedText(goal),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    GoalStatus(goal)
                }
            }
        }
    }
}

/** What to do for the goal, and whether that is on track. */
@Composable
internal fun GoalStatus(goal: SavingsGoal) {
    if (goal.isReached) {
        IconLine(Icons.Default.CheckCircle, stringResource(R.string.goal_reached))
        return
    }
    Text(text = wayText(goal), style = MaterialTheme.typography.bodyMedium)
    goal.wallet.goalDate?.takeIf { goal.isOverdue }?.let { date ->
        AttentionLabel(stringResource(R.string.goal_overdue, dateInText(date)))
    }
    goal.plan?.let { PaceLine(it, goal.wallet) }
}

@Composable
private fun PaceLine(plan: GoalPlan, wallet: Wallet) {
    if (plan.isOnTrack) {
        IconLine(Icons.Default.CheckCircle, stringResource(R.string.goal_on_track))
    } else {
        AttentionLabel(stringResource(R.string.goal_behind, wallet.money(plan.behind)))
    }
}

@Composable
private fun IconLine(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Text(text = text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Something that wants attention and is no error. */
@Composable
private fun AttentionLabel(text: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(text = text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun GoalBar(goal: SavingsGoal, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { goal.fraction },
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            // The texts next to it say the same in words
            .clearAndSetSemantics { },
        drawStopIndicator = {}
    )
}

internal fun percentText(goal: SavingsGoal): String = formatPercent(goal.percent / 100.0)

/** "$340.00 of $1,200.00" */
@Composable
internal fun savedText(goal: SavingsGoal): String =
    stringResource(R.string.goal_saved_of, goal.wallet.money(goal.saved), goal.wallet.money(goal.target))

/** "$143.34 per month until Jul 1, 2027", or without a plan what is missing. */
@Composable
private fun wayText(goal: SavingsGoal): String {
    val plan = goal.plan ?: return stringResource(R.string.goal_to_go, goal.wallet.money(goal.missing))
    return planText(plan, goal.missing, goal.wallet.goalDate ?: 0L) { goal.wallet.money(it) }
}

@Composable
internal fun planText(plan: GoalPlan, missing: BigDecimal, date: Long, money: (BigDecimal) -> String): String {
    val day = dateInText(date)
    return when {
        plan.stepsLeft == 1 -> stringResource(R.string.goal_rest_by, money(missing), day)
        plan.step == GoalStep.MONTH -> stringResource(R.string.goal_month_until, money(plan.part), day)
        else -> stringResource(R.string.goal_week_until, money(plan.part), day)
    }
}

/** What is left to do in this month or week. Null while the first one is still to come. */
@Composable
internal fun partText(plan: GoalPlan, wallet: Wallet): String? {
    val left = plan.leftNow ?: return null
    val isMonth = plan.step == GoalStep.MONTH
    return if (plan.isDoneForNow) {
        stringResource(if (isMonth) R.string.goal_month_done else R.string.goal_week_done)
    } else {
        stringResource(if (isMonth) R.string.goal_month_left else R.string.goal_week_left, wallet.money(left))
    }
}
