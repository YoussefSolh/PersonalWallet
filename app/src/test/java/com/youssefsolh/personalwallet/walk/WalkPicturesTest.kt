package com.youssefsolh.personalwallet.walk

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.WalletApplication
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = WalletApplication::class, qualifiers = "w360dp-h1100dp-xhdpi")
class WalkPicturesTest(private val tag: String) {

    @get:Rule(order = 0)
    val rule = createEmptyComposeRule()

    @get:Rule(order = 1)
    val app = WholeApp(rule, timeoutMs = 20_000L)

    private val notes = StringBuilder()
    private var step = 0
    private val began = System.nanoTime()
    private val seconds get() = (System.nanoTime() - began) / 1_000_000_000

    private fun shot(name: String) {
        rule.waitForIdle()
        step++
        val number = step.toString().padStart(2, '0')
        notes.append("\n===== $number $name   at $seconds s\n")
        runCatching {
            rule.onAllNodes(isRoot()).fetchSemanticsNodes().forEach { root -> say(root, 0) }
        }.onFailure { notes.append("FAILED $it\n") }
        runCatching {
            captureScreenRoboImage(
                "src/test/screenshots/walk_${tag}_${number}_$name.png",
                RoborazziOptions(recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.6))
            )
        }.onFailure { notes.append("NO PICTURE $it\n") }
    }

    private fun say(node: SemanticsNode, depth: Int) {
        val c = node.config
        val parts = mutableListOf<String>()
        c.getOrNull(SemanticsProperties.PaneTitle)?.let { parts += "PANE<$it>" }
        c.getOrNull(SemanticsProperties.ContentDescription)?.let { parts += "desc=" + it.joinToString("; ") }
        c.getOrNull(SemanticsProperties.EditableText)?.let { parts += "edit=" + it.text }
        c.getOrNull(SemanticsProperties.Text)?.let { parts += it.joinToString(" | ") { t -> t.text } }
        c.getOrNull(SemanticsProperties.StateDescription)?.let { parts += "state=$it" }
        c.getOrNull(SemanticsProperties.ToggleableState)?.let { parts += "[$it]" }
        c.getOrNull(SemanticsProperties.Selected)?.let { parts += if (it) "[selected]" else "[not selected]" }
        c.getOrNull(SemanticsProperties.Error)?.let { parts += "error=$it" }
        c.getOrNull(SemanticsProperties.Role)?.let { parts += "($it)" }
        if (SemanticsProperties.Heading in c) parts += "(heading)"
        if (SemanticsProperties.Disabled in c) parts += "(disabled)"
        c.getOrNull(SemanticsProperties.LiveRegion)?.let { parts += "(live)" }
        c.getOrNull(SemanticsActions.OnClick)?.let { parts += if (it.label != null) "{tap: ${it.label}}" else "{tap}" }
        if (SemanticsActions.Expand in c) parts += "{expand}"
        if (SemanticsActions.Collapse in c) parts += "{collapse}"
        if (parts.isNotEmpty()) {
            val b = node.boundsInRoot
            notes.append("  ".repeat(depth)).append(parts.joinToString(" "))
                .append("   <${b.left.toInt()},${b.top.toInt()} ${b.width.toInt() / 2}x${b.height.toInt() / 2}dp>\n")
        }
        node.children.forEach { say(it, depth + 1) }
    }

    private fun save() {
        File("build/outputs/roborazzi").mkdirs()
        File("build/outputs/roborazzi/walktext_${tag}_actual.png").writeText(notes.toString())
    }

    private fun part(name: String, act: () -> Unit) {
        runCatching(act).onFailure {
            notes.append("\n!!!!! $name stopped at $seconds s: ${it.message?.take(1500)}\n")
            runCatching { shot("stopped_" + name) }.onFailure { e -> notes.append("still not idle at $seconds s: ${e.message?.take(300)}\n") }
            save()
            runCatching { home() }
        }
    }

    private val isHome get() = hasText(app.text(R.string.nav_home)) and isSelected()

    private fun home() {
        repeat(6) {
            if (app.isShown(isHome)) return
            if (app.isShown(hasText(app.text(R.string.nav_home)) and hasClickAction())) {
                app.tap(R.string.nav_home)
                return
            }
            app.pressBack()
        }
    }

    @Test
    fun walk() {
        // The usual minute is too long to find out where it gets stuck
        androidx.test.espresso.IdlingPolicies.setMasterPolicyTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
        try {
            app.open(tag)
            app.waitFor(app.button(R.string.first_start_begin))
            shot("first_start")
            app.tap(R.string.first_start_begin)
            app.waitFor(isHome)
            shot("home_new")

            part("balance") {
                app.tap(R.string.home_first_balance)
                shot("balance_form")
                app.type(R.string.wallet_current_balance_label, "500")
                app.tap(R.string.action_save_changes)
                app.waitFor(isHome)
                shot("home_with_balance")
            }
            part("expense") {
                app.tap(R.string.shortcut_add_expense)
                app.type(R.string.transaction_amount_label, "45")
                app.tap(R.string.category_expense_groceries)
                shot("expense")
                app.tap(R.string.action_save)
                app.waitFor(isHome)
                shot("expense_saved")
                app.tap(hasContentDescription(app.text(R.string.category_expense_groceries), substring = true) and hasClickAction())
                app.waitFor(app.button(R.string.action_edit))
                shot("details")
                app.tap(R.string.action_edit)
                app.type(R.string.transaction_amount_label, "54")
                shot("edit")
                app.tap(R.string.action_save)
                app.waitFor(isHome)
            }
            part("income") {
                app.tap(R.string.action_add)
                app.tap(hasContentDescription(app.text(R.string.transaction_type_label)) and hasClickAction())
                shot("types")
                app.tap(R.string.type_income)
                app.type(R.string.transaction_amount_label, "3200")
                app.tap(R.string.category_income_salary)
                shot("income")
                app.tap(R.string.action_save)
                app.waitFor(isHome)
            }
            part("wallet") {
                app.tap(R.string.dashboard_add_wallet)
                app.type(R.string.wallet_name_label, "Trip")
                app.type(R.string.wallet_starting_balance_label, "150")
                app.tap(hasText(app.text(R.string.wallet_currency_label)) and hasClickAction())
                app.waitFor(hasText(app.text(R.string.currency_list_search)))
                shot("currencies")
                rule.onNode(hasSetTextAction()).performTextInput("KWD")
                shot("currency_found")
                app.tap(hasText("KWD", substring = true) and hasClickAction())
                shot("wallet_form")
                app.tap(R.string.add_wallet_submit)
                app.waitFor(isHome)
                shot("home_without_rate")
            }
            part("transfer") {
                app.tap(app.line("Trip"))
                app.waitFor(app.button(R.string.action_more))
                shot("wallet_page")
                app.tap(R.string.action_more)
                shot("wallet_menu")
                app.tap(R.string.wallet_menu_transfer)
                app.waitFor(app.button(R.string.transfer_submit))
                app.tap(hasText(app.text(R.string.transfer_to_label)) and hasClickAction())
                app.tap(hasText(app.text(R.string.first_wallet_name)) and hasClickAction())
                app.type(R.string.transaction_amount_label, "200")
                shot("transfer")
                app.tap(R.string.transfer_submit)
                shot("transfer_errors")
                app.type(R.string.transfer_received_label, "650")
                app.tap(R.string.transfer_submit)
                app.waitFor(app.button(R.string.action_more))
                shot("transfer_done")
                home()
            }
            part("transfer in the form") {
                app.tap(R.string.action_add)
                app.tap(hasContentDescription(app.text(R.string.transaction_type_label)) and hasClickAction())
                app.tap(R.string.type_transfer)
                app.type(R.string.transaction_amount_label, "20")
                app.tap(R.string.action_save)
                shot("transfer_in_form")
                app.pressBack()
                home()
            }
            part("report") {
                app.tap(R.string.nav_reports)
                app.see(R.string.reports_categories_title)
                shot("report")
                app.tap(R.string.cd_reports_show_table)
                shot("report_table")
            }
            part("transactions") {
                app.tap(R.string.wallet_transactions)
                shot("transactions")
                app.tap(R.string.action_filter)
                shot("filters")
                app.tap(R.string.action_done)
                app.tap(R.string.nav_home)
            }
            part("settings") {
                app.tap(R.string.nav_settings)
                shot("settings")
                app.tap(R.string.settings_currencies)
                shot("settings_currencies")
                app.pressBack()
                app.tap(R.string.month_start_title)
                shot("month_start")
                app.tap(R.string.action_cancel)
                app.tap(R.string.reminders_title)
                shot("reminders")
                app.pressBack()
                app.tap(R.string.settings_backup)
                shot("backup")
                app.pressBack()
                app.tap(R.string.settings_import)
                shot("import")
                app.pressBack()
                app.tap(R.string.help_title)
                shot("help")
                app.pressBack()
                app.tap(R.string.settings_privacy)
                shot("privacy")
                app.pressBack()
                app.tap(R.string.settings_categories)
                shot("categories")
                app.pressBack()
                app.tap(R.string.settings_delete_data)
                shot("delete")
                app.pressBack()
                home()
            }
            part("bill") {
                home()
                app.tap(R.string.planning_title)
                shot("planning_empty")
                app.tap(R.string.planning_start_bill)
                app.type(R.string.transaction_amount_label, "30")
                app.tap(hasText(app.text(R.string.transaction_category_label)) and hasClickAction())
                app.tap(R.string.category_expense_bills)
                shot("bill_form")
                app.tap(hasText(app.text(R.string.recurring_asks_title)) and hasClickAction())
                shot("bill_asks")
                app.tap(R.string.recurring_submit)
                app.waitFor(app.button(R.string.nav_home))
                shot("planning_bill")
                app.tap(R.string.nav_home)
                shot("home_bill")
                app.tap(R.string.notice_bill_action)
                shot("bill")
                app.tap(R.string.bill_add)
                app.waitFor(isHome)
                shot("bill_added")
            }
            part("debt") {
                app.tap(R.string.planning_title)
                app.tap(R.string.planning_start_debt)
                app.tap(R.string.debt_submit)
                shot("debt_errors")
                app.type(R.string.debt_person_label, "Sam")
                app.type(R.string.transaction_amount_label, "100")
                shot("debt_form")
                app.tap(R.string.debt_submit)
                app.waitFor(app.button(R.string.nav_home))
                app.tap(app.line("Sam"))
                shot("debt")
                app.tap(R.string.debt_payment_add)
                app.type(R.string.transaction_amount_label, "40")
                shot("payment")
                app.tap(R.string.action_save)
                app.see(R.string.debt_payment_saved)
                shot("debt_part")
                app.tap(R.string.action_edit)
                shot("debt_edit")
                app.pressBack()
                app.tap(R.string.debt_payment_add)
                app.tap(R.string.action_save)
                app.see(R.string.debt_settled)
                shot("debt_settled")
                app.pressBack()
                app.tap(hasContentDescription(app.text(R.string.cd_planning_show_all, app.text(R.string.debts_title))) and hasClickAction())
                shot("debts")
                app.pressBack()
            }
            part("goal") {
                app.tap(R.string.planning_title)
                app.tap(R.string.goal_add)
                app.type(R.string.goal_name_label, "Bike")
                app.type(R.string.goal_target_label, "60")
                shot("goal_form")
                app.tap(R.string.goal_submit)
                app.waitFor(app.button(R.string.goal_put_aside))
                shot("goal")
                app.tap(R.string.goal_put_aside)
                app.type(R.string.transaction_amount_label, "60")
                shot("goal_money")
                app.tap(R.string.goal_put_aside)
                app.see(R.string.goal_reached_title)
                shot("goal_reached")
                app.tap(R.string.goal_finish)
                shot("goal_finish")
                app.tap(R.string.action_cancel)
                home()
                shot("home_goal")
            }
            part("budget") {
                home()
                app.tap(R.string.planning_title)
                shot("planning_before_budget")
                app.tap(R.string.planning_start_budget)
                shot("budget_form_empty")
                app.tap(hasText(app.text(R.string.transaction_category_label)) and hasClickAction())
                shot("budget_category")
                app.tap(R.string.category_expense_groceries)
                app.type(R.string.budget_amount_label, "50")
                shot("budget")
                app.tap(R.string.budget_add)
                app.waitFor(app.button(R.string.nav_home))
                shot("planning_budget")
                app.tap(app.line(app.text(R.string.category_expense_groceries)))
                shot("budget_edit")
                app.pressBack()
            }
        } finally {
            save()
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun tags(): List<Array<Any>> =
            listOf("en-US").map { arrayOf(it) }
    }
}
