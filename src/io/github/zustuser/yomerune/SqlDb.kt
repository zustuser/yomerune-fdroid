package io.github.zustuser.yomerune

/**
 * Minimal SQL access used by the Android-free logic (SavedStore, Dictionary) so the same code runs on the device
 * (android.database.sqlite) and on the JVM tests (sqlite-jdbc). Row values are Long, Double, String or null.
 */
interface SqlDb {
    fun exec(sql: String, vararg args: Any?)

    fun query(sql: String, vararg args: Any?): List<Array<Any?>>

    fun begin()

    fun commit()

    fun rollback()

    /** Releases the database (a pack opened for one search, for instance). */
    fun close() {}
}

/** A LIKE pattern that finds [text] anywhere; `\\`, `%` and `_` are escaped with `\\` (use it with ESCAPE '\\'). */
fun likeContains(text: String): String = "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
