package io.github.zustuser.yomerune

import java.sql.Connection
import java.sql.DriverManager
import java.sql.Types

/** SqlDb on sqlite-jdbc for the UI tests (Robolectric has no SQLite native library for this machine's CPU). Test code only. */
class TestSqlDb(url: String = "jdbc:sqlite::memory:") : SqlDb {
    private val c: Connection = DriverManager.getConnection(url, java.util.Properties().apply { setProperty("foreign_keys", "true") })

    override fun close() = c.close()

    private fun prepare(sql: String, args: Array<out Any?>) = c.prepareStatement(sql).also { ps ->
        for (i in args.indices) {
            if (args[i] == null) ps.setNull(i + 1, Types.NULL) else ps.setObject(i + 1, args[i])
        }
    }

    override fun exec(sql: String, vararg args: Any?) {
        prepare(sql, args).use { it.execute() }
    }

    override fun query(sql: String, vararg args: Any?): List<Array<Any?>> {
        prepare(sql, args).use { ps -> // typed, like AndroidSqlDb.query since 0.20.4
            ps.executeQuery().use { rs ->
                val n = rs.metaData.columnCount
                val out = ArrayList<Array<Any?>>()
                while (rs.next()) {
                    out.add(Array(n) { i -> rs.getObject(i + 1).let { if (it is Int) it.toLong() else it } })
                }
                return out
            }
        }
    }

    override fun begin() = c.setAutoCommit(false)

    override fun commit() {
        c.commit()
        c.setAutoCommit(true)
    }

    override fun rollback() {
        c.rollback()
        c.setAutoCommit(true)
    }
}
