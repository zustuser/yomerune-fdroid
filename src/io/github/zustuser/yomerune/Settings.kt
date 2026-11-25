package io.github.zustuser.yomerune

import android.content.Context
import android.content.SharedPreferences

/**
 * Preferences (shared by the service and the activities; same process).
 *
 * The file name ("settings") and every key below are the data contract with all earlier versions of the app: the values a user has
 * stored are read from them. Never rename a key; tools/compat-check.sh compares the key list with the Java original's.
 */
class Settings(c: Context) {

    private val sp: SharedPreferences = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    init {
        // the language files (assets/lang) are read once per process; every screen and the service read the texts through Tr
        if (!Tr.installed()) {
            val assets = c.applicationContext.assets
            Tr.install { name ->
                try {
                    assets.open("lang/$name.txt").use { String(it.readBytes(), Charsets.UTF_8) }
                } catch (e: java.io.IOException) {
                    null
                }
            }
        }
        Tr.setLanguage(language())
    }

    /** The pinned preview of the bubble panel settings is folded to its title row. */
    fun previewFolded(): Boolean = sp.getBoolean("preview_folded", false)

    fun setPreviewFolded(v: Boolean) = sp.edit().putBoolean("preview_folded", v).apply()

    /** Opening the app from the launcher goes straight to the word list when the accessibility service is on (docs/PLAN.md 4.5.4). */
    fun openWordsFirst(): Boolean = sp.getBoolean("open_words_first", true)

    fun setOpenWordsFirst(v: Boolean) = sp.edit().putBoolean("open_words_first", v).apply()

    fun bubbleStyle(): BubbleStyle = BubbleStyle.decode(sp.getString("bubble_style", null))

    fun setBubbleStyle(s: BubbleStyle) = sp.edit().putString("bubble_style", s.encode()).apply()

    /** Result of the last character position check (docs/PLAN.md 4.9.4): bubbles checked, bubbles that gave positions, and when. */
    fun setProbe(total: Int, ok: Int, time: Long) = sp.edit().putInt("probe_total", total).putInt("probe_ok", ok).putLong("probe_time", time).apply()

    fun probeTotal(): Int = sp.getInt("probe_total", 0)

    fun probeOk(): Int = sp.getInt("probe_ok", 0)

    fun probeTime(): Long = sp.getLong("probe_time", 0L)

    /** What the user chose on the LANGUAGE page: "auto" (follow the language of the phone, the default), "ko", "ja" or "en" (docs/PLAN.md 4.12). */
    fun languageChoice(): String = sp.getString("language", Tr.AUTO) ?: Tr.AUTO

    /** The language of the screens: the choice, or the language of the phone for "auto" (see [Tr.resolve]). */
    fun language(): String = Tr.resolve(languageChoice(), java.util.Locale.getDefault().language)

    /** [l] is "auto", "ko", "ja" or "en". */
    fun setLanguage(l: String) {
        sp.edit().putString("language", l).apply()
        Tr.setLanguage(language())
    }

    /** The language of the meanings of the words: "eng" (the dictionary of the app) or the code of an installed pack (docs/JMDICT_LANGS_PLAN.md). */
    fun glossLang(): String = sp.getString("gloss_lang", "eng") ?: "eng"

    fun setGlossLang(code: String) = sp.edit().putString("gloss_lang", code).apply()

    /** The panel also works over Discord (docs/DISCORD_PLAN.md); the furigana under the bubbles never does. */
    fun discordOn(): Boolean = sp.getBoolean("discord_on", true)

    /** The posts and the DMs of X (docs/X_PLAN.md): off until the user switches it on; the service reads nothing of X before. */
    fun xOn(): Boolean = sp.getBoolean("x_on", false)

    fun setXOn(on: Boolean) = sp.edit().putBoolean("x_on", on).apply()

    /** The entry of the text selection and share menus (SelectTextActivity): on until the user switches it off. The setting is kept here; the component follows it. */
    fun selectMenuOn(): Boolean = sp.getBoolean("select_menu_on", true)

    fun setSelectMenuOn(on: Boolean) = sp.edit().putBoolean("select_menu_on", on).apply()

    fun setDiscordOn(on: Boolean) = sp.edit().putBoolean("discord_on", on).apply()

    fun prefs(): SharedPreferences = sp

    /** Furigana labels under the bubbles. Off hides the labels only; the panel keeps working (docs/PLAN.md 3.2). */
    fun labelsOn(): Boolean = sp.getBoolean("labels_on", true)

    fun setLabelsOn(on: Boolean) = sp.edit().putBoolean("labels_on", on).apply()

    fun exportOptions(): AnkiOptions = AnkiOptions.decode(sp.getString("export_options", null))

    fun setExportOptions(o: AnkiOptions) = sp.edit().putString("export_options", o.encode()).apply()

    /** The 단어장 settings. Before they had a screen, the two limits were stored on their own: they are the start of the new settings. */
    fun deckOptions(): DeckOptions {
        val s = sp.getString("deck_options", null)
        val o = DeckOptions.decode(s)
        o.applyExtra(sp.getString("deck_extra", null))
        if (s == null) {
            o.newPerDay = sp.getInt("quiz_new", o.newPerDay)
            o.cap = sp.getInt("quiz_cap", o.cap)
        }
        // the old default of the session size was 30: until the settings are saved once with the new screen, a stored 30 is not a choice but the old default
        if (!sp.getBoolean("deck_cap_chosen", false) && o.cap == OLD_CAP_DEFAULT) o.cap = 0
        return o
    }

    /** The FSRS settings of the quiz: the parameters (the defaults of Anki's FSRS-6 unless 21 numbers are stored), the wanted retention, the limits. */
    fun fsrsConfig(): Fsrs.Config {
        val o = deckOptions()
        return Fsrs.Config(Fsrs.parseParams(sp.getString("fsrs_params", null)) ?: Fsrs.DEFAULT_PARAMS, o.retention, o.maxInterval, o.fuzz)
    }

    fun setDeckOptions(o: DeckOptions) =
        sp.edit().putString("deck_options", o.encode()).putString("deck_extra", o.encodeExtra()).putBoolean("deck_cap_chosen", true).apply()

    /** Dark colours for the screens of the app (the overlay over LINE is not affected). Unset: like the phone. */
    fun darkTheme(systemDark: Boolean): Boolean = sp.getBoolean("dark_theme", systemDark)

    fun setDarkTheme(on: Boolean) = sp.edit().putBoolean("dark_theme", on).apply()

    fun showMine(): Boolean = sp.getBoolean("show_mine", true)

    fun setShowMine(on: Boolean) = sp.edit().putBoolean("show_mine", on).apply()

    fun buttonSide(): String = sp.getString("btn_side", ButtonGeometry.RIGHT) ?: ButtonGeometry.RIGHT

    fun buttonY(): Float = sp.getFloat("btn_y", 0.42f)

    fun setButton(side: String, yRatio: Float) = sp.edit().putString("btn_side", side).putFloat("btn_y", yRatio).apply()

    fun resetButton() = sp.edit().remove("btn_side").remove("btn_y").apply()

    fun panelTall(): Boolean = sp.getBoolean("panel_tall", false)

    fun setPanelTall(tall: Boolean) = sp.edit().putBoolean("panel_tall", tall).apply()

    fun rubyOn(): Boolean = sp.getBoolean("ruby_on", true)

    fun setRubyOn(on: Boolean) = sp.edit().putBoolean("ruby_on", on).apply()

    fun idView(): Boolean = sp.getBoolean("id_view", false)

    fun setIdView(on: Boolean) = sp.edit().putBoolean("id_view", on).apply()

    fun kanaOrder(): Boolean = sp.getBoolean("kana_order", false)

    fun setKanaOrder(on: Boolean) = sp.edit().putBoolean("kana_order", on).apply()

    // ---------------------------------------------------------------- 타자연습 (prototype v28-v37)
    fun typingOptions(): TypingOptions = TypingOptions.decode(sp.getString("typing_options", null))

    fun setTypingOptions(o: TypingOptions) = sp.edit().putString("typing_options", o.encode()).apply()

    /** The sentences the user does not want to practise (swiped away or removed in the list), by text. */
    fun typingExcluded(): Set<String> = HashSet(sp.getStringSet("typing_excluded", emptySet()) ?: emptySet())

    fun setTypingExcluded(s: Set<String>) = sp.edit().putStringSet("typing_excluded", HashSet(s)).apply()

    // ---------------------------------------------------------------- 백업과 복원 (docs/PLAN.md 4.19)
    /** Every stored preference (the settings, the study records, the quiz words left out ...) for a backup file. */
    fun allValues(): Map<String, Any?> = HashMap(sp.all).also { it.remove(Consent.KEY); it.remove(Consent.KEY_AT) } // the answer to the disclosure belongs to this installation

    /** Replaces every preference with the ones of a backup file (what is not in it is removed); written at once. */
    fun replaceAll(values: Map<String, Any?>) {
        val keepConsent = consent()
        val keepConsentAt = consentAt()
        val e = sp.edit().clear()
        for ((k, v) in values) {
            if (k == Consent.KEY || k == Consent.KEY_AT) continue // a backup never brings the consent of another installation
            when (v) {
                is String -> e.putString(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is Float -> e.putFloat(k, v)
                is Boolean -> e.putBoolean(k, v)
                is Set<*> -> e.putStringSet(k, v.filterIsInstance<String>().toHashSet())
                else -> {}
            }
        }
        e.putString(Consent.KEY, keepConsent).putString(Consent.KEY_AT, keepConsentAt)
        e.commit()
    }

    // ---------------------------------------------------------------- the accessibility disclosure (docs/PLAY_UI_PROTOTYPE.md)
    /** The answer of the user to the disclosure: [Consent.NONE] (not asked yet), [Consent.AGREED] or [Consent.DECLINED]. */
    fun consent(): String = Consent.normalize(sp.getString(Consent.KEY, ""))

    /** The day the user agreed (yyyy-MM-dd), "" when there was no agreement. */
    fun consentAt(): String = sp.getString(Consent.KEY_AT, "") ?: ""

    fun setConsent(answer: String, day: String) {
        sp.edit().putString(Consent.KEY, Consent.normalize(answer)).putString(Consent.KEY_AT, day).commit()
    }

    // ---------------------------------------------------------------- 퀴즈: 다시 보지 않는 단어, 방식 (prototype v66)
    /** The saved words (by vocab id) left out of the flash cards and the typing quiz; the words themselves stay in the 단어장. */
    fun quizExcluded(): Set<Long> = (sp.getStringSet("quiz_excluded", emptySet()) ?: emptySet()).mapNotNull { it.toLongOrNull() }.toSet()

    fun setQuizExcluded(s: Set<Long>) = sp.edit().putStringSet("quiz_excluded", s.map { it.toString() }.toHashSet()).apply()

    /** The way the quiz was taken last: 0 = flash cards, 1 = typing the word. */
    fun quizMode(): Int = if (sp.getInt("quiz_mode", 0) == 1) 1 else 0

    fun setQuizMode(m: Int) = sp.edit().putInt("quiz_mode", if (m == 1) 1 else 0).apply()

    /** The one-time hint under the quiz card (swipe left / right) is shown until the first swipe. */
    fun quizSwiped(): Boolean = sp.getBoolean("quiz_swiped", false)

    fun setQuizSwiped(v: Boolean) = sp.edit().putBoolean("quiz_swiped", v).apply()

    /**
     * Sentences typed right per study day, kept for [StudyStats.KEEP_DAYS] days ("day:count,…"). The single day of the first practice builds
     * (typing_day / typing_count) is merged in and replaced by the log the next time a sentence is counted.
     */
    fun typingLog(): Map<Int, Int> {
        val m = HashMap<Int, Int>()
        for (e in (sp.getString("typing_log", "") ?: "").split(",")) {
            val i = e.indexOf(':')
            if (i < 1) continue
            val d = e.substring(0, i).toIntOrNull() ?: continue
            val c = e.substring(i + 1).toIntOrNull() ?: continue
            m[d] = c
        }
        val oldDay = sp.getInt("typing_day", -1)
        if (oldDay >= 0) m[oldDay] = maxOf(m[oldDay] ?: 0, sp.getInt("typing_count", 0))
        return m
    }

    /** Sentences typed right on the study day `day` (a new day starts at 0). */
    fun typingCount(day: Int): Int = typingLog()[day] ?: 0

    fun addTypingCount(day: Int) {
        val m = HashMap(typingLog())
        m[day] = (m[day] ?: 0) + 1
        val s = m.entries.filter { it.key >= day - StudyStats.KEEP_DAYS }.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" }
        sp.edit().putString("typing_log", s).remove("typing_day").remove("typing_count").apply()
    }

    // ---------------------------------------------------------------- 학습 기록 위젯 (prototype v38)
    /** How far back the home widget looks: StudyStats.RANGE_WEEK (7 days), RANGE_MONTH (5 weeks) or RANGE_YEAR. */
    fun statsRange(): String = sp.getString("stats_range", StudyStats.RANGE_WEEK) ?: StudyStats.RANGE_WEEK

    fun setStatsRange(v: String) = sp.edit().putString("stats_range", v).apply()

    /** The line chart of the study page: CHART_MONTH, CHART_WEEK or CHART_WEEKDAY. */
    fun statsChart(): String = sp.getString("stats_chart", StudyStats.CHART_WEEK) ?: StudyStats.CHART_WEEK

    fun setStatsChart(v: String) = sp.edit().putString("stats_chart", v).apply()

    /** The daily goals that set how dark a day of the widget is: reviews of the 단어장 and sentences typed. */
    fun statsGoalVocab(): Int = sp.getInt("stats_goal_vocab", 20)

    fun setStatsGoalVocab(v: Int) = sp.edit().putInt("stats_goal_vocab", v).apply()

    fun statsGoalTyping(): Int = sp.getInt("stats_goal_typing", 10)

    fun setStatsGoalTyping(v: Int) = sp.edit().putInt("stats_goal_typing", v).apply()

    /** The one-time hint under the practice card (swipe left / right) is shown until the first swipe. */
    fun typingSwiped(): Boolean = sp.getBoolean("typing_swiped", false)

    fun setTypingSwiped(v: Boolean) = sp.edit().putBoolean("typing_swiped", v).apply()

    /** The sentence the practice stopped at (saved order only), so the next visit goes on from it; null = start from the first. */
    fun typingResume(): String? = sp.getString("typing_resume", null)

    fun setTypingResume(text: String?) = sp.edit().apply { if (text == null) remove("typing_resume") else putString("typing_resume", text) }.apply()

    private companion object {
        const val OLD_CAP_DEFAULT = 30
        const val FILE = "settings"
    }
}
