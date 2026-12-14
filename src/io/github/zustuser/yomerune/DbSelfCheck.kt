package io.github.zustuser.yomerune

/**
 * The DB self-check of the developer page (docs/CLEANUP_PLAN.md 1). On the phone a query argument is bound as TEXT (AndroidSqlDb.query uses rawQuery), and
 * that makes an expression compared with ? (MIN(day)=?) never true and a null argument the text "null". Before the app binds typed values, these probes are
 * run on the phone's own SQLite both ways (a temporary in-memory database: the saved words are not touched) and the result is shown. Android-free: the JVM
 * checks run the same probes on sqlite-jdbc.
 */
object DbSelfCheck {
    /** One probe: what it asks, whether the answer was the right one, and what came back. */
    class Probe(@JvmField val name: String, @JvmField val sql: String, @JvmField val ok: Boolean, @JvmField val got: String)

    private class Spec(val name: String, val sql: String, val want: String, val run: (SqlDb) -> String)

    private fun one(db: SqlDb, sql: String, vararg args: Any?): String = db.query(sql, *args).firstOrNull()?.get(0).let { v ->
        when (v) {
            null -> "null"
            is Double -> if (v == Math.floor(v)) v.toLong().toString() + ".0" else v.toString()
            else -> v.toString()
        }
    }

    private const val BIG = 1099511627776L // 2^40

    private val SPECS = listOf(
        Spec("열과 숫자 비교", "x = ?", "1") { one(it, "SELECT COUNT(*) FROM selfcheck WHERE x=?", 5L) },
        Spec("식과 숫자 비교", "MIN(x) = ?", "1") { one(it, "SELECT COUNT(*) FROM (SELECT MIN(x) AS m FROM selfcheck) WHERE m=?", 1L) },
        Spec("개수 제한", "LIMIT ?", "2") { it.query("SELECT x FROM selfcheck ORDER BY x LIMIT ?", 2L).size.toString() },
        Spec("빈 값", "s IS ? (null)", "1") { one(it, "SELECT COUNT(*) FROM selfcheck WHERE s IS ?", null) },
        Spec("일본어 글자", "s = '学校'", "1") { one(it, "SELECT COUNT(*) FROM selfcheck WHERE s=?", "学校") },
        Spec("큰 정수", "x = 2⁴⁰", "1") { one(it, "SELECT COUNT(*) FROM selfcheck WHERE x=?", BIG) },
        Spec("LIKE 이스케이프", "'100%' 찾기", "1") { one(it, "SELECT COUNT(*) FROM selfcheck WHERE s LIKE ? ESCAPE '\\'", likeContains("100%")) },
        Spec("실수 계산", "? + 0.5", "1.5") { one(it, "SELECT ? + 0.5", 1.0) }
    )

    /** Runs every probe through [db] (an empty database: a table `selfcheck` is made in it). A probe that throws fails with the message as its answer. */
    @JvmStatic
    fun run(db: SqlDb): List<Probe> {
        db.exec("CREATE TABLE IF NOT EXISTS selfcheck(x INTEGER, s TEXT)")
        db.exec("DELETE FROM selfcheck")
        db.exec("INSERT INTO selfcheck(x, s) VALUES(?,?)", 1L, "学校")
        db.exec("INSERT INTO selfcheck(x, s) VALUES(?,?)", 5L, "100% 確実")
        db.exec("INSERT INTO selfcheck(x, s) VALUES(?,?)", BIG, null)
        return SPECS.map { s ->
            val got = try {
                s.run(db)
            } catch (e: RuntimeException) {
                "error: " + (e.message ?: e.javaClass.simpleName)
            }
            Probe(s.name, s.sql, got == s.want, got)
        }
    }

    /** The text the page copies: the device, then each probe with both answers. */
    @JvmStatic
    fun report(device: String, now: List<Probe>, typed: List<Probe>): String = buildString {
        append("yomerune DB self-check · ").append(device).append('\n')
        for (i in now.indices) {
            val a = now[i]
            val b = typed.getOrNull(i)
            append(a.name).append(" (").append(a.sql).append(")  text: ").append(if (a.ok) "OK" else "FAIL ").append(if (a.ok) "" else a.got)
            if (b != null) append("  typed: ").append(if (b.ok) "OK" else "FAIL ").append(if (b.ok) "" else b.got)
            append('\n')
        }
    }
}
