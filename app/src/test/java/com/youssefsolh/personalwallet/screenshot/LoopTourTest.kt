package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.presentation.entry.CategoryChooser
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryDialog
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w640dp-h360dp-normal-long-notround-land-mdpi-keyshidden-nonav")
class LoopTourTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(content: @Composable () -> Unit) {
        rule.setContent(content)
        rule.waitForIdle()
    }

    @Composable
    private fun Items(height: Dp, padding: PaddingValues) = LazyColumn(Modifier.height(height), contentPadding = padding) {
        items(40) { Text("Item $it", Modifier.fillMaxWidth().heightIn(min = 56.dp)) }
    }

    private val both = PaddingValues(top = 8.dp, bottom = 24.dp)

    @Test fun list00() = show { Items(0.dp, both) }
    @Test fun list10() = show { Items(10.dp, both) }
    @Test fun list31() = show { Items(31.dp, both) }
    @Test fun list40() = show { Items(40.dp, both) }
    @Test fun list10plain() = show { Items(10.dp, PaddingValues()) }
    @Test fun list00plain() = show { Items(0.dp, PaddingValues()) }
    @Test fun list10top() = show { Items(10.dp, PaddingValues(top = 12.dp)) }
    @Test fun list10bottom() = show { Items(10.dp, PaddingValues(bottom = 12.dp)) }
    @Test fun dialogPlainList() = show {
        AlertDialog({}, { TextButton({}) { Text("OK") } }, title = { Text("Title") }, text = {
            Column { OutlinedTextField("", {}, label = { Text("Search") }); LazyColumn { items(40) { Text("Item $it", Modifier.heightIn(min = 56.dp)) } } }
        })
    }
    @Test fun dialogPaddedList() = show {
        AlertDialog({}, { TextButton({}) { Text("OK") } }, title = { Text("Title") }, text = {
            Column { OutlinedTextField("", {}, label = { Text("Search") }); LazyColumn(contentPadding = both) { items(40) { Text("Item $it", Modifier.heightIn(min = 56.dp)) } } }
        })
    }
    @Test fun chooser80() = show { CategoryChooser(HomeSamples.categories, null, {}, Modifier.height(80.dp)) }
    @Test fun chooser200() = show { CategoryChooser(HomeSamples.categories, null, {}, Modifier.height(200.dp)) }
    @Test fun dialogWithoutAdd() = show { CategoryDialog(HomeSamples.categories, null, {}, {}) }
    @Test fun dialogWithAdd() = show { CategoryDialog(HomeSamples.categories, null, {}, {}, onAddCategory = {}) }
}
