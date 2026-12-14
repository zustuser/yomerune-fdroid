package io.github.zustuser.yomerune

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.core.app.ApplicationProvider
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/**
 * The store screenshots (F-Droid fastlane, docs/store/screenshots/<locale>/): the real screens of the app drawn with sample data, in Korean,
 * Japanese and English. Skipped unless YOMERUNE_SCREENSHOTS names the folder to write to: drawing needs Robolectric's native graphics, which
 * exist for x86_64 Linux, macOS and Windows only (not for the arm64 phone the app is built on), so it runs on GitHub Actions
 * (.github/workflows/screenshots.yml).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class ScreenshotTest {
    private val out: File? = System.getenv("YOMERUNE_SCREENSHOTS")?.takeIf { it.isNotBlank() }?.let { File(it) }

    private class Sample(val text: String, val ruby: String, val words: List<Array<String>>)

    // sentence, its ruby, and its words: base form, reading, meaning, part of speech, the form in the sentence, its reading
    private val samples = listOf(
        Sample(
            "予定を確認してから、学校に行きます。",
            "[[\"予定\",\"よてい\"],[\"を\",\"\"],[\"確認\",\"かくにん\"],[\"してから、\",\"\"],[\"学校\",\"がっこう\"],[\"に行きます。\",\"\"]]",
            listOf(
                arrayOf("予定", "よてい", "plans, arrangement, schedule", "명사", "予定", "よてい"),
                arrayOf("確認", "かくにん", "affirmation, confirmation, check", "する동사", "確認", "かくにん"),
                arrayOf("学校", "がっこう", "school", "명사", "学校", "がっこう")
            )
        ),
        Sample(
            "明日の天気はどうですか？",
            "[[\"明日\",\"あした\"],[\"の\",\"\"],[\"天気\",\"てんき\"],[\"はどうですか？\",\"\"]]",
            listOf(arrayOf("明日", "あした", "tomorrow", "명사", "明日", "あした"), arrayOf("天気", "てんき", "weather", "명사", "天気", "てんき"))
        ),
        Sample(
            "駅前の本屋で新しい辞書を買いました。",
            "[[\"駅前\",\"えきまえ\"],[\"の\",\"\"],[\"本屋\",\"ほんや\"],[\"で\",\"\"],[\"新\",\"あたら\"],[\"しい\",\"\"],[\"辞書\",\"じしょ\"],[\"を\",\"\"],[\"買\",\"か\"],[\"いました。\",\"\"]]",
            listOf(
                arrayOf("駅前", "えきまえ", "in front of a station", "명사", "駅前", "えきまえ"),
                arrayOf("本屋", "ほんや", "bookstore", "명사", "本屋", "ほんや"),
                arrayOf("新しい", "あたらしい", "new, novel, fresh", "い형용사", "新しい", "あたらしい"),
                arrayOf("辞書", "じしょ", "dictionary", "명사", "辞書", "じしょ")
            )
        ),
        Sample(
            "週末は友達と映画を見に行く予定です。",
            "[[\"週末\",\"しゅうまつ\"],[\"は\",\"\"],[\"友達\",\"ともだち\"],[\"と\",\"\"],[\"映画\",\"えいが\"],[\"を\",\"\"],[\"見\",\"み\"],[\"に\",\"\"],[\"行\",\"い\"],[\"く\",\"\"],[\"予定\",\"よてい\"],[\"です。\",\"\"]]",
            listOf(
                arrayOf("週末", "しゅうまつ", "weekend", "명사", "週末", "しゅうまつ"),
                arrayOf("友達", "ともだち", "friend, companion", "명사", "友達", "ともだち"),
                arrayOf("映画", "えいが", "movie, film", "명사", "映画", "えいが"),
                arrayOf("予定", "よてい", "plans, arrangement, schedule", "명사", "予定", "よてい")
            )
        ),
        Sample(
            "漢字の読み方を覚えるのは大変です。",
            "[[\"漢字\",\"かんじ\"],[\"の\",\"\"],[\"読\",\"よ\"],[\"み\",\"\"],[\"方\",\"かた\"],[\"を\",\"\"],[\"覚\",\"おぼ\"],[\"えるのは\",\"\"],[\"大変\",\"たいへん\"],[\"です。\",\"\"]]",
            listOf(
                arrayOf("漢字", "かんじ", "kanji, Chinese characters", "명사", "漢字", "かんじ"),
                arrayOf("覚える", "おぼえる", "to memorize, to learn", "동사(1단)", "覚える", "おぼえる"),
                arrayOf("大変", "たいへん", "very, greatly; serious, hard", "명사", "大変", "たいへん")
            )
        )
    )

    private fun seed(): Settings {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        Services.appContext = ctx
        val st = SavedStore(TestSqlDb())
        var t = 1_765_000_000_000L
        for (s in samples) for (w in s.words) st.save(s.text, s.ruby, w[0], w[1], w[2], w[3], 0, w[4], w[5], "", s.text.indexOf(w[4]), t++)
        Services.saved = st
        Services.reloadIndex(st)
        val settings = Settings(ctx)
        val deck = settings.deckOptions()
        val today = Scheduler.today(deck)
        // a few weeks of study: reviews on most days, typing on some, so the study record and the word list have colours
        val rows = st.list("", false)
        for ((i, v) in rows.withIndex()) {
            var s = Scheduler.State()
            for (d in listOf(20, 12, 5, 1).filter { (it + i) % 3 != 0 }) s = Scheduler.grade(s, Scheduler.GOOD, today - d).also { st.saveReview(v.id, it, today - d, Scheduler.GOOD) }
        }
        for (d in listOf(1, 2, 4, 6, 9)) repeat(3 + d % 4) { settings.addTypingCount(today - d) }
        // 기초문자: the basic hiragana mostly learned, katakana started
        fun deckOf(long: Int, learning: Int): Kana.Progress {
            val p = Kana.Progress()
            for (id in 0 until long + learning) {
                val s = Scheduler.State()
                s.reps = 4; s.lastDay = today - 2; s.stability = 25.0; s.difficulty = 5.0
                if (id < long) { s.fstate = Fsrs.REVIEW; s.dueDay = today + 12 + id % 9 } else { s.fstate = Fsrs.REVIEW; s.dueDay = today + 3 }
                p.entries[id] = Kana.Entry(s, today - 30)
            }
            return p
        }
        settings.setKanaProgress(Kana.HIRA, deckOf(38, 8))
        settings.setKanaProgress(Kana.KATA, deckOf(9, 10))
        return settings
    }

    /** Runs the main looper in steps of 100 ms (frames, recompositions) while the pages read their data on the IO threads. */
    private fun pump(n: Int = 30) {
        repeat(n) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            Thread.sleep(60)
        }
    }

    /** Draws the activity's window into a PNG. */
    private fun save(activity: ComponentActivity, dir: File, name: String) {
        dir.mkdirs()
        val v = activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        FileOutputStream(File(dir, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("screenshot saved ${dir.name}/$name.png ${b.width}x${b.height}")
    }

    /** A real tap (down, up) at the bottom bar of the page: 「답 보기」 of the kana quiz is the whole width of it. */
    private fun tapBottomBar(activity: ComponentActivity) {
        val v = activity.window.decorView
        tap(activity, v.width / 2f, v.height - 32f * activity.resources.displayMetrics.density)
    }

    /** A real tap at a share of the window's width and height (the 「문장」 tab of the word list, measured on an earlier picture). */
    private fun tapAt(activity: ComponentActivity, fx: Float, fy: Float) {
        val v = activity.window.decorView
        tap(activity, v.width * fx, v.height * fy)
    }

    private fun tap(activity: ComponentActivity, x: Float, y: Float) {
        val v = activity.window.decorView
        val t = SystemClock.uptimeMillis()
        MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0).also { v.dispatchTouchEvent(it); it.recycle() }
        MotionEvent.obtain(t, t + 50, MotionEvent.ACTION_UP, x, y, 0).also { v.dispatchTouchEvent(it); it.recycle() }
    }

    /**
     * A real activity driven by hand, not the Compose test rule: that rule waits for an idle Compose before it draws or taps, which never came
     * here (the home page checks once a minute whether the day turned), and with its clock stopped the pictures came one page late.
     */
    @Test fun storeScreenshots() {
        val dir = out
        assumeTrue("set YOMERUNE_SCREENSHOTS to a folder to draw the store screenshots", dir != null)
        val settings = seed()
        settings.setConsent(Consent.DECLINED, "") // no accessibility banner at the top of the home page (a picture of the app, not of a first start)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java)
        controller.get().setTheme(android.R.style.Theme_DeviceDefault_Light_NoActionBar) // like MainActivity: no title bar
        controller.setup()
        val activity = controller.get()
        AppTheme.apply(activity)
        var lang by mutableStateOf("")
        var page by mutableStateOf("")
        val pages: List<Pair<String, @Composable () -> Unit>> = listOf(
            "1_home" to { HomeScreen(settings) { } },
            "2_words" to { WordsScreen(settings, { }, { }, { }, { }) },
            "3_sentences" to { WordsScreen(settings, { }, { }, { }, { }) },
            "4_kana" to { KanaHomeScreen(settings, { }) { } },
            "5_kana_deck" to { KanaDeckScreen(settings, Kana.HIRA, { }) { } },
            "6_kana_quiz" to { KanaQuizScreen(settings, Kana.KATA, { }) },
            "7_stats" to { StatsScreen(settings) { } }
        )
        activity.setContent { key(lang, page) { pages.firstOrNull { it.first == page }?.second?.invoke() } }
        pump(5)
        for ((l, locale) in listOf("ko" to "ko-KR", "ja" to "ja-JP", "en" to "en-US")) {
            settings.setLanguage(l)
            for ((name, _) in pages) {
                println("screenshot $locale $name")
                lang = l
                page = name
                pump()
                if (name == "3_sentences") {
                    tapAt(activity, 0.727f, 0.258f) // the 「문장」 tab: the saved sentences with furigana over their words
                    pump(15)
                }
                if (name == "6_kana_quiz") {
                    tapBottomBar(activity)
                    pump(10)
                }
                save(activity, File(dir, locale), name)
            }
        }
        settings.setLanguage("ko")
        controller.pause().stop().destroy()
    }
}
