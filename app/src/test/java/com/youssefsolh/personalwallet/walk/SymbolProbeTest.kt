package com.youssefsolh.personalwallet.walk

import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Throwaway: under which conditions does the text field of the library show a symbol? */
@RunWith(RobolectricTestRunner::class)
class SymbolProbeTest {
    @get:Rule val rule = createComposeRule()
    private var symbol by mutableStateOf<String?>(null)
    private var value by mutableStateOf("")

    private fun probe(first: String?, text: String, focus: Boolean, later: String?, always: Boolean) {
        symbol = first; value = text
        rule.setContent {
            OutlinedTextField(value, { value = it }, label = { Text("Amount") }, singleLine = true,
                prefix = if (always) ({ Text(symbol.orEmpty()) }) else symbol?.let { { Text(it) } })
        }
        if (focus) rule.onNode(hasSetTextAction()).performClick()
        rule.waitForIdle()
        symbol = later
        rule.waitForIdle()
        val seen = runCatching { rule.onNodeWithText("$", useUnmergedTree = true).isDisplayed() }.getOrElse { it.javaClass.simpleName }
        println("PROBE first=$first text='$text' focus=$focus later=$later always=$always -> shown=$seen")
    }

    @Test fun a() = probe("$", "45", focus = false, later = "$", always = false)
    @Test fun b() = probe("$", "", focus = true, later = "$", always = false)
    @Test fun c() = probe(null, "45", focus = false, later = "$", always = false)
    @Test fun d() = probe(null, "", focus = true, later = "$", always = false)
    @Test fun e() = probe(null, "45", focus = true, later = "$", always = false)
    @Test fun f() = probe(null, "", focus = true, later = "$", always = true)
    @Test fun g() = probe(null, "45", focus = false, later = "$", always = true)
    @Test fun h() = probe("€", "45", focus = true, later = "$", always = false)
}
