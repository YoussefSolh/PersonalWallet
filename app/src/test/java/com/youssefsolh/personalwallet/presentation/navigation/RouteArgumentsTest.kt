package com.youssefsolh.personalwallet.presentation.navigation

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * The navigation finds the class of any other argument by its name while the app starts. The release build gives classes
 * other names, so such an app would not open, and no test of a debug build would notice.
 */
class RouteArgumentsTest {

    @Test
    fun `routes have only texts, numbers and yes or no as arguments`() {
        val route = Regex("@Serializable\\s+(?:internal |private )?data class (\\w+Route)\\((.*?)\\n?\\)", RegexOption.DOT_MATCHES_ALL)
        val argument = Regex("val (\\w+): (\\w+)")
        val types = File("src/main/java").walk().filter { it.extension == "kt" }.flatMap { file ->
            route.findAll(file.readText()).flatMap { (it.groupValues[2] + "\n").let(argument::findAll).map { found -> it.groupValues[1] to found.groupValues[2] } }
        }.toList()
        assertThat(types.map { it.first }.distinct().size).isGreaterThan(15)
        assertThat(types.filter { it.second !in setOf("String", "Long", "Int", "Boolean", "Float") }).isEmpty()
    }
}
