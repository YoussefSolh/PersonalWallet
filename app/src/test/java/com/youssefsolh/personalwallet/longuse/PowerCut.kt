package com.youssefsolh.personalwallet.longuse

import com.youssefsolh.personalwallet.testutil.AppWithoutScreens

/**
 * Ends whatever the app does after it has written some rows, as when the battery is empty. Triggers
 * in the database count the rows, so it can happen between any two of them.
 */
class PowerCut(private val app: AppWithoutScreens) {

    init {
        app.sql("CREATE TABLE rows_left (count INTEGER NOT NULL)")
        app.sql("INSERT INTO rows_left VALUES (0)")
        for (table in Books.TABLES) {
            for (change in listOf("INSERT", "UPDATE", "DELETE")) {
                app.sql(
                    """
                    CREATE TRIGGER end_at_${change}_$table BEFORE $change ON $table WHEN (SELECT count FROM rows_left) > 0 BEGIN
                        UPDATE rows_left SET count = count - 1;
                        SELECT RAISE(ABORT, '$REASON') WHERE (SELECT count FROM rows_left) = 0;
                    END
                    """
                )
            }
        }
    }

    /** Returns what [work] has come to, or null when it was ended before writing row number [rows]. */
    suspend fun <T> endingAt(rows: Int, work: suspend () -> Result<T>): Result<T>? {
        app.sql("UPDATE rows_left SET count = $rows")
        val result = runCatching { work().getOrThrow() }
        app.sql("UPDATE rows_left SET count = 0")
        val reasons = generateSequence(result.exceptionOrNull()) { it.cause }.map { it.message.orEmpty() }
        return result.takeUnless { reasons.any { REASON in it } }
    }

    private companion object {
        const val REASON = "The battery is empty"
    }
}
