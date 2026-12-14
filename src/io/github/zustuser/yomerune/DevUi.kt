package io.github.zustuser.yomerune

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The apps the screen measurement knows: key, name, package. */
private val DEV_APPS = listOf(
    Triple("line", "LINE", YomeruneService.MAIN_CHAT_PKG), Triple("discord", "Discord", YomeruneService.DISCORD_PKG),
    Triple("x", "X", YomeruneService.X_PKG), Triple("wechat", "WeChat", YomeruneService.WECHAT_PKG)
)

/** One measured step of a search: what, how long on average, what it went through. */
private class Timed(val what: String, val ms: Long, val size: String)

/**
 * The developer page (held version row of 「정보 · 라이선스」): the DB self-check, the time of a word list search, and a measurement of the screen of a chat
 * app. Nothing here changes the saved words; results leave the phone only when they are copied or saved.
 */
@Composable
fun DevPage(settings: Settings, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dbNow by remember { mutableStateOf<List<DbSelfCheck.Probe>?>(null) }
    var dbTyped by remember { mutableStateOf<List<DbSelfCheck.Probe>?>(null) }
    var dbRunning by remember { mutableStateOf(false) }
    var timing by remember { mutableStateOf<List<Timed>?>(null) }
    var timingRunning by remember { mutableStateOf(false) }
    var app by remember { mutableStateOf(DEV_APPS[0]) }
    var waiting by remember { mutableStateOf(false) }
    var measure by remember { mutableStateOf(YomeruneService.lastMeasure) }
    var measuredAt by remember { mutableStateOf("") }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val m = measure ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { it.write(m.report(measuredAt).toByteArray(Charsets.UTF_8)) }
                TrViews.toast(context, "저장했습니다", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                TrViews.toast(context, "저장하지 못했습니다: " + e.message, Toast.LENGTH_LONG).show()
            }
        }
    }
    // coming back from the app that was measured: the service has left its result
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                val m = YomeruneService.lastMeasure
                if (m != null && m !== measure) {
                    measure = m
                    measuredAt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
                    waiting = false
                }
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    fun copy(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        TrViews.toast(context, "복사했습니다", Toast.LENGTH_SHORT).show()
    }

    fun on(key: String): Boolean = when (key) {
        "discord" -> settings.discordOn()
        "x" -> settings.xOn()
        "wechat" -> settings.wechatOn()
        else -> true
    }

    SubPage("개발자", onBack) {
        // ---- DB self-check
        Header("DB 자가 진단")
        Group {
            row {
                ActionRow(if (dbRunning) "진단 중…" else "진단 실행") {
                    if (dbRunning) return@ActionRow
                    dbRunning = true
                    scope.launch {
                        val r = withContext(Dispatchers.IO) {
                            fun probes(typed: Boolean): List<DbSelfCheck.Probe> {
                                val db = SQLiteDatabase.create(null) // in memory: the saved words are not touched
                                return try {
                                    DbSelfCheck.run(AndroidSqlDb(db, typed))
                                } finally {
                                    db.close()
                                }
                            }
                            probes(false) to probes(true)
                        }
                        dbNow = r.first
                        dbTyped = r.second
                        dbRunning = false
                    }
                }
            }
            val now = dbNow
            val typed = dbTyped
            if (now != null && typed != null) {
                for (i in now.indices) {
                    val a = now[i]
                    val b = typed[i]
                    row {
                        RowItem(a.name, a.sql, trailing = {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Tag(if (a.ok) "글자 방식 OK" else "글자 방식 실패", a.ok)
                                Tag(if (b.ok) "타입 방식 OK" else "타입 방식 실패", b.ok)
                            }
                        })
                    }
                }
                val bad = typed.any { !it.ok }
                row {
                    RowItem(
                        if (bad) "타입 방식에 실패가 있습니다" else "타입 방식은 모두 OK입니다",
                        if (bad) "앱이 쓰는 방식입니다. 이 결과를 복사해 보내 주세요" else "앱은 타입 방식을 씁니다",
                        onClick = { copy("db-selfcheck", DbSelfCheck.report(Build.MANUFACTURER + " " + Build.MODEL + " · Android " + Build.VERSION.RELEASE, now, typed)) },
                        trailing = { TText("결과 복사", 14f, Ui.accent, bold = true) }
                    )
                }
            }
        }
        Footer("휴대폰의 SQLite에서 조회 값을 넘기는 두 방식(글자 방식: 모두 글자로, 타입 방식: 숫자는 숫자로)을 시험합니다. 앱은 0.20.4부터 타입 방식을 씁니다. 임시 메모리 DB만 쓰고 저장한 단어는 건드리지 않습니다")

        // ---- the time of a search of the word list
        Header("검색 시간 측정")
        Group {
            row {
                ActionRow(if (timingRunning) "측정 중…" else "측정 (검색어 「の」, 5번 평균)") {
                    if (timingRunning) return@ActionRow
                    timingRunning = true
                    scope.launch {
                        timing = withContext(Dispatchers.IO) {
                            try {
                                Services.ensureSaved()
                                timeSearch(context.applicationContext, settings, Services.saved!!)
                            } catch (e: Exception) {
                                null
                            }
                        }
                        timingRunning = false
                    }
                }
            }
            timing?.let { list ->
                for (t in list) row { RowItem(t.what, t.size, trailing = { TText("${t.ms} ms", 15f, bold = true) }) }
            }
        }
        Footer("단어장에서 글자를 칠 때마다 하는 일(단어·문장·받은 사전의 뜻)을 지금 저장된 단어로 재어 봅니다. 합계가 50 ms보다 길면 다음 버전에서 미리 읽어 두는 방식으로 바꿉니다")

        // ---- the screen of a chat app
        Header("앱 화면 측정")
        Group {
            row {
                ChoiceRow(
                    "측정할 앱", "설정에서 켜 둔 앱만 잴 수 있습니다", DEV_APPS.map { if (on(it.first)) it.second else it.second + " (꺼짐)" }, DEV_APPS.indexOf(app)
                ) { i ->
                    val pick = DEV_APPS[i]
                    if (!on(pick.first)) {
                        TrViews.toast(context, "이 앱은 설정의 「다른 채팅 앱」에서 먼저 켜 주세요", Toast.LENGTH_LONG).show()
                    } else {
                        app = pick
                        waiting = false
                    }
                }
            }
            row {
                ActionRow(if (waiting) "측정 대기 중… 앱을 열어 보세요" else "측정 시작") {
                    YomeruneService.lastMeasure = null
                    YomeruneService.measureTarget = app.third
                    measure = null
                    waiting = true
                    YomeruneService.scanSoon()
                    TrViews.toast(context, "고른 앱을 열어 읽을 화면을 잠깐 보여 준 뒤 돌아오세요", Toast.LENGTH_LONG).show()
                }
            }
            val m = measure
            if (m != null) {
                row { RowItem("앱", m.pkg + " · " + measuredAt) }
                row { RowItem("화면 읽기", "${m.readMs} ms · 노드 ${m.nodes}개 · 깊이 ${m.depth}") }
                row { RowItem("일본어 글자", "노드 ${m.japanese}개 · 고른 문장 ${m.picked}개") }
                row { RowItem("자주 나온 view id", m.topIds.joinToString(" · ") { it.first + " ×" + it.second }) }
                row {
                    RowItem("결과", "위 숫자와 화면 구조(글자 일부 포함)", trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            TextLink("복사") { copy("screen-measure", m.report(measuredAt)) }
                            TextLink("파일로 저장") { saver.launch("yomerune-measure-" + m.pkg + ".txt") }
                        }
                    })
                }
            }
        }
        Footer("「측정 시작」을 누른 뒤 고른 앱에서 읽을 화면(채팅, 게시물)을 잠깐 보여 주고 돌아오면, 접근성 서비스가 그 화면을 한 번 읽는 데 걸린 시간과 구조를 보여 줍니다. 결과에는 그 화면의 글자 일부가 들어 있어서 보내기 전에 한 번 읽어 보세요. 휴대폰 밖으로는 직접 복사하거나 저장할 때만 나갑니다. 새 앱(WeChat 등)의 읽는 규칙을 맞출 때 씁니다")
    }
}

/** A small result label: green-ish (the accent) when it passed, red when it did not. */
@Composable
private fun Tag(text: String, ok: Boolean) =
    TText(text, 12f, if (ok) Ui.accent else Ui.danger, bold = true, modifier = Modifier.background(Ui.soft, RoundedCornerShape(9.dp)).padding(horizontal = 7.dp, vertical = 2.dp))

@Composable
private fun TextLink(text: String, onClick: () -> Unit) =
    TText(text, 14f, Ui.accent, bold = true, modifier = Modifier.clickable(onClick = onClick).padding(vertical = 4.dp))

/** What a search of the word list does, timed with the saved words: the words, the sentences and the meanings of the downloaded dictionaries (average of 5). */
private fun timeSearch(app: Context, settings: Settings, s: SavedStore, q: String = "の", rounds: Int = 5): List<Timed> {
    fun avg(block: () -> Unit): Long {
        block() // once to warm up
        var total = 0L
        repeat(rounds) {
            val a = System.nanoTime()
            block()
            total += System.nanoTime() - a
        }
        return total / rounds / 1_000_000
    }
    var words = 0
    var sentences = 0
    val langs = DictLangs.searchLangs(app, settings.meaningSearch(), settings.glossLang())
    val ids = s.jmdictIds()
    val kana = settings.kanaOrder()
    val w = avg { words = s.list(q, kana).size }
    val se = avg { sentences = s.sentences(q, kana).size }
    val me = avg { DictLangs.searchMeanings(app, q, langs, ids) }
    val total = w + se + me
    return listOf(
        Timed("단어 검색", w, "단어 ${s.counts()[0]}개"), Timed("문장 검색", se, "문장 ${s.counts()[1]}개"), Timed("사전 뜻 검색", me, "사전 ${langs.size}개"),
        Timed("합계", total, if (total > 50) "50 ms보다 깁니다" else "50 ms보다 짧습니다")
    )
}
