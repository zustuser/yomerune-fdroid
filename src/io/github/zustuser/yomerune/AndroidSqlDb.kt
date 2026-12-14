package io.github.zustuser.yomerune

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase

/** SqlDb on top of android.database.sqlite. */
/**
 * [typedQuery]: bind the arguments of a query by their type (numbers as numbers, null as NULL) instead of the TEXT rawQuery takes. On since 0.20.4: with TEXT,
 * an expression compared with ? (MIN(day)=?) was never true and null became "null" (docs/CLEANUP_PLAN.md 1; the DB self-check of the developer page passed
 * every probe the typed way on a phone). Off only for that self-check, which still shows both ways.
 */
class AndroidSqlDb @JvmOverloads constructor(private val db: SQLiteDatabase, private val typedQuery: Boolean = true) : SqlDb, AutoCloseable {
    override fun close() = db.close()

    override fun exec(sql: String, vararg args: Any?) {
        if (args.isEmpty()) {
            db.execSQL(sql) // execSQL(sql, Object[]) rejects an empty array
        } else {
            db.execSQL(sql, arrayOf<Any?>(*args))
        }
    }

    override fun query(sql: String, vararg args: Any?): List<Array<Any?>> {
        val out = ArrayList<Array<Any?>>()
        val cursor = if (typedQuery) {
            db.rawQueryWithFactory({ _, driver, table, q ->
                args.forEachIndexed { i, a ->
                    when (a) {
                        null -> q.bindNull(i + 1)
                        is Boolean -> q.bindLong(i + 1, if (a) 1 else 0)
                        is Double, is Float -> q.bindDouble(i + 1, (a as Number).toDouble())
                        is Number -> q.bindLong(i + 1, a.toLong())
                        is ByteArray -> q.bindBlob(i + 1, a)
                        else -> q.bindString(i + 1, a.toString())
                    }
                }
                android.database.sqlite.SQLiteCursor(driver, table, q)
            }, sql, null, null)
        } else {
            db.rawQuery(sql, Array(args.size) { i -> args[i].toString() }) // a null argument becomes "null", as String.valueOf did
        }
        cursor.use { c ->
            val n = c.columnCount
            while (c.moveToNext()) {
                val row = arrayOfNulls<Any?>(n)
                for (i in 0 until n) {
                    row[i] = when (c.getType(i)) {
                        Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                        Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i)
                        Cursor.FIELD_TYPE_STRING -> c.getString(i)
                        else -> null
                    }
                }
                out.add(row)
            }
        }
        return out
    }

    override fun begin() = db.beginTransaction()

    override fun commit() {
        db.setTransactionSuccessful()
        db.endTransaction()
    }

    override fun rollback() = db.endTransaction() // without setTransactionSuccessful: rolls back
}
