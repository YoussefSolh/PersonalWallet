package com.youssefsolh.personalwallet.widget

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Android has two descriptions of the widget to choose from: one for every version, and one from Android 16 on. */
class BalanceWidgetInfoTest {

    private fun attributes(folder: String): Map<String, String> {
        val file = File("src/main/res/$folder/balance_widget.xml")
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        return (0 until root.attributes.length).map(root.attributes::item)
            .filter { it.nodeName.startsWith("android:") }
            .associate { it.nodeName to it.nodeValue }
    }

    @Test
    fun `the widget is for the home screen, and where Android knows the difference not for the lock screen`() {
        assertThat(attributes("xml")[CATEGORY]).isEqualTo("home_screen")
        assertThat(attributes("xml-v36")[CATEGORY]).isEqualTo("home_screen|not_keyguard")
    }

    @Test
    fun `apart from that the two descriptions are the same`() {
        assertThat(attributes("xml-v36") - CATEGORY).isEqualTo(attributes("xml") - CATEGORY)
    }

    private companion object {
        const val CATEGORY = "android:widgetCategory"
    }
}
