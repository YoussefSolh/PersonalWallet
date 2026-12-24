package com.youssefsolh.personalwallet.domain.util

/** The app's own files go three levels deep. The rest is room for later versions. */
private const val MAX_NESTING = 20

/**
 * Fails with an IllegalArgumentException when [json] has more brackets inside each other than
 * any file or answer the app works with.
 *
 * Reading JSON takes some of the thread's stack for every level, and there is only so much of
 * it. Looking through the text first takes none.
 */
fun requireShallow(json: String) {
    var depth = 0
    var inText = false
    var index = 0
    while (index < json.length) {
        when (json[index]) {
            '"' -> inText = !inText
            // Whatever follows belongs to the text, a quotation mark too
            '\\' -> if (inText) index++
            '[', '{' -> if (!inText) {
                depth++
                require(depth <= MAX_NESTING) { "Too many levels" }
            }
            ']', '}' -> if (!inText && depth > 0) depth--
        }
        index++
    }
}
