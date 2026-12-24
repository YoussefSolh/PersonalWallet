package com.youssefsolh.personalwallet.data.crash

import java.io.OutputStream

/**
 * Writes the kinds of the errors and their places in the code, in the usual form of a stack
 * trace, so that the tools that make a release's traces readable understand it.
 *
 * Never the text of an error: it can hold names and amounts.
 *
 * This runs while the app is crashing. So everything has a limit, however many errors there are
 * and however long their traces.
 */
internal class CrashTrace(private val out: OutputStream) {

    private val written = ArrayList<Throwable>(MAX_ERRORS)
    private var bytesLeft = MAX_BYTES

    fun write(error: Throwable) = write(error, label = "", enclosing = emptyArray())

    private fun write(error: Throwable, label: String, enclosing: Array<StackTraceElement>) {
        // Errors can be each other's cause
        if (written.size == MAX_ERRORS || written.any { it === error }) return text("$label...\n")
        written += error

        text(label)
        text(error.javaClass.name)
        text("\n")
        val frames = error.stackTrace
        val shared = countShared(frames, enclosing)
        writeFrames(frames, frames.size - shared)
        if (shared > 0) text("  ... $shared more\n")

        error.suppressed.forEach { write(it, "Suppressed: ", frames) }
        error.cause?.let { write(it, "Caused by: ", frames) }
    }

    /** The beginning says where it failed, the end how the app got there. */
    private fun writeFrames(frames: Array<StackTraceElement>, count: Int) {
        val omitted = count - FIRST_FRAMES - LAST_FRAMES
        for (i in 0 until count) {
            if (omitted > 0 && i in FIRST_FRAMES until FIRST_FRAMES + omitted) {
                if (i == FIRST_FRAMES) text("  ... $omitted left out\n")
            } else {
                writeFrame(frames[i])
            }
        }
    }

    private fun writeFrame(frame: StackTraceElement) {
        text("  at ")
        text(frame.className)
        text(".")
        text(frame.methodName)
        text("(")
        text(if (frame.isNativeMethod) "Native Method" else frame.fileName ?: "Unknown Source")
        if (frame.lineNumber >= 0) text(":${frame.lineNumber}")
        text(")\n")
    }

    /** A cause was usually thrown further inside the same calls. Those are written only once. */
    private fun countShared(frames: Array<StackTraceElement>, enclosing: Array<StackTraceElement>): Int {
        var shared = 0
        while (shared < minOf(frames.size, enclosing.size) &&
            frames[frames.size - 1 - shared] == enclosing[enclosing.size - 1 - shared]
        ) {
            shared++
        }
        return shared
    }

    /** Names in code are plain ASCII, as a rule. Anything else becomes a question mark. */
    private fun text(value: String) {
        for (i in 0 until minOf(value.length, MAX_NAME)) {
            if (bytesLeft == 0) return
            val c = value[i]
            out.write(if (c in ' '..'~' || c == '\n') c.code else '?'.code)
            bytesLeft--
        }
    }

    internal companion object {
        const val MAX_BYTES = 16 * 1024
        const val MAX_ERRORS = 8
        const val FIRST_FRAMES = 60
        const val LAST_FRAMES = 20
        const val MAX_NAME = 300
    }
}
