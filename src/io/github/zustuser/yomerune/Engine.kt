package io.github.zustuser.yomerune

import android.content.Context
import java.util.concurrent.Executors

/** Loads the reading engine (Kuromoji + kanji table) and the storage (dictionary, saved words) off the main thread. */
object Engine {
    @JvmField @Volatile var state = "idle" // idle | loading | ready | error
    @JvmField @Volatile var detail = ""
    @JvmField @Volatile var error = ""
    private val EX = Executors.newSingleThreadExecutor()

    /** Everything the service needs. Slow the first time (dictionary copy, Kuromoji load). */
    @JvmStatic
    fun ensure(ctx: Context, done: Runnable?) {
        val app = ctx.applicationContext
        EX.execute {
            if (!Furigana.isReady() || Services.dictionary == null || Services.saved == null) {
                state = "loading"
                try {
                    detail = "읽기 사전을 불러오는 중"
                    app.assets.open("kanji_readings.tsv").use { Furigana.init(it) }
                    app.assets.open("reading_rules.txt").use { Furigana.loadRules(it) } // problems in the file only skip those lines
                    detail = "단어·뜻 사전을 준비하는 중"
                    Services.initStorage(app)
                    state = "ready"
                    detail = ""
                    error = ""
                } catch (t: Throwable) {
                    state = "error"
                    error = t.toString()
                }
            } else {
                state = "ready"
            }
            done?.run()
        }
    }

    /** Only the saved-words database (and the dictionary file), without Kuromoji: enough for the word screen. */
    @JvmStatic
    fun ensureStorage(ctx: Context, done: Services.Done<Void>) {
        Services.IO.execute {
            var err: Exception? = null
            try {
                Services.initStorage(ctx)
            } catch (e: Exception) {
                err = e
                Services.storageError = e.toString()
            }
            Services.MAIN.post { done.done(null, err) }
        }
    }
}
