package io.github.zustuser.yomerune

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase

/** SqlDb on top of android.database.sqlite. */
class AndroidSqlDb(private val db: SQLiteDatabase) : SqlDb, AutoCloseable {
    override fun close() = db.close()

    override fun exec(sql: String, vararg args: Any?) {
        if (args.isEmpty()) {
            db.execSQL(sql) // execSQL(sql, Object[]) rejects an empty array
        } else {
            db.execSQL(sql, arrayOf<Any?>(*args))
        }
    }

    override fun query(sql: String, vararg args: Any?): List<Array<Any?>> {
        val a = Array(args.size) { i -> args[i].toString() } // a null argument becomes "null", as String.valueOf did
        val out = ArrayList<Array<Any?>>()
        db.rawQuery(sql, a).use { c ->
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
