package io.github.zustuser.yomerune;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * JVM checks of the Android-free logic against real SQLite (sqlite-jdbc) and the real common-words JMdict DB.
 * usage: java -cp ... io.github.zustuser.yomerune.LogicCheck <kanji_readings.tsv> <jmdict_common.db>
 */
public class LogicCheck {
    static int fails = 0, total = 0;

    static void check(boolean ok, String what) {
        total++;
        if (!ok) {
            fails++;
            System.out.println("FAIL: " + what);
        }
    }

    static void eq(Object a, Object b, String what) {
        check(a == null ? b == null : a.equals(b), what + " (expected " + b + ", got " + a + ")");
    }

    static List<String[]> rb(String... pairs) {
        List<String[]> l = new ArrayList<>();
        for (int i = 0; i < pairs.length; i += 2) {
            l.add(new String[]{pairs[i], pairs[i + 1]});
        }
        return l;
    }

    /** A language file of assets/lang (the folder comes from -Dlang.dir). */
    static String langFile(String name) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(System.getProperty("lang.dir", "assets/lang"), name + ".txt")),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** assets/reading_rules.txt: the context rules and the loader (docs/READING_RULES.md). */
    static void readingRules() {
        String[][] cases = {
            // sentence, surface, expected reading
            {"少し辛い食べ物はあまり得意ではないが、辛いものが好きな感じかもしれない", "辛い", "からい"},
            {"彼は辛い思いをした", "辛い", "つらい"},
            {"角を曲がる", "角", "かど"},
            {"三角形の角度", "角度", "かくど"},
            {"表に出る", "表", "おもて"},
            {"表を作成する", "表", "ひょう"},
            {"人気のない道", "人気", "ひとけ"},
            {"このゲームは人気がある", "人気", "にんき"},
            {"市場に行く", "市場", "いちば"},
            {"市場規模が拡大する", "市場", "しじょう"},
            {"あの方が来た", "方", "かた"},
            {"私の方が好き", "方", "ほう"},
            {"二人の間", "間", "あいだ"},
            // 間 after a verb or an auxiliary is あいだ (user report 2026-12-08: 間 was always ま); set phrases keep ま
            {"待っている間に本を読んだ", "間", "あいだ"},
            {"知らない間に終わっていた", "間", "あいだ"},
            {"日本にいる間に富士山に登りたい", "間", "あいだ"},
            {"食べる間に話そう", "間", "あいだ"},
            {"寝ている間も考えていた", "間", "あいだ"},
            {"この間はありがとう", "この間", "このあいだ"},
            {"その間、何をしていたの", "その間", "そのあいだ"},
            {"少し間を置いてから話した", "間", "ま"},
            {"間が悪いね", "間", "ま"},
            {"瞬く間に広がった", "間", "ま"},
            {"知らぬ間に寝ていた", "間", "ま"},
            {"休む間もない", "間", "ま"},
            {"あっという間に終わった", "あっという間に", "あっというまに"},
            // 後: あと after a verb or の and at the start, のち in the weather and in a story, ご after a number (user request 2026-12-11)
            {"食べた後で歯を磨く", "後", "あと"},
            {"仕事の後に飲みに行こう", "後", "あと"},
            {"宿題をした後、ゲームをした", "後", "あと"},
            {"後から行くね", "後", "あと"},
            {"後は任せた", "後", "あと"},
            {"後3日で休みだ", "後", "あと"},
            {"一番後に並ぶ", "後", "あと"},
            {"明日は晴れ後曇りです", "後", "のち"},
            {"彼は後に有名な作家になった", "後", "のち"},
            {"後の世に伝える", "後", "のち"},
            {"三年後に会おう", "後", "ご"},
            {"一週間後、また会おう", "後", "ご"},
            {"その後どうなったの？", "その後", "そのあと"},
            // 他: ほか before a particle (user report 2026-12-13: 他には食べないの？ read た); た after a name before a number, and in words of their own
            {"他には食べないの？", "他", "ほか"},
            {"他の人に聞いて", "他", "ほか"},
            {"他に何かある？", "他", "ほか"},
            {"他はどう？", "他", "ほか"},
            {"他だけど、これも", "他", "ほか"},
            {"この他にもある", "他", "ほか"},
            {"山田他3名が参加した", "他", "た"},
            {"他人のこと", "他人", "たにん"},
            {"その他の質問", "その他", "そのた"},
            {"出口", "出口", "でぐち"},
            {"日本に行く", "日本", "にほん"},
        };
        for (String[] c : cases) {
            eq(word(Furigana.analyze(c[0]), c[1]).reading, c[2], "reading rule: " + c[0] + " / " + c[1]);
        }
        // the three pieces of 一日中 are read いち+にち+じゅう and so become the one word of the dictionary
        List<Furigana.Word> day = Furigana.analyze("一日中寝ていた");
        check(day.stream().anyMatch(w -> w.surface.equals("中") && "じゅう".equals(w.reading)) || day.stream().anyMatch(w -> w.surface.equals("一日中")), "一日中 reads じゅう");
        eq(word(Furigana.analyze("人気者になった"), "者").reading, "もの", "者 after 人気 reads もの");
        // 行った needs no rule: IPADIC itself reads the object-before-it case as おこなう (を行った) and the going as いく (に行った)
        Furigana.Word did = word(Furigana.analyze("会議を行った"), "行っ");
        eq(did.reading, "おこなっ", "会議を行った reads おこなっ");
        eq(did.baseForm, "行う", "会議を行った: dictionary form 行う");
        Furigana.Word went = word(Furigana.analyze("学校に行った"), "行っ");
        eq(went.reading, "いっ", "学校に行った reads いっ");
        eq(went.baseForm, "行く", "学校に行った: dictionary form 行く");
        // the loader reports bad lines and keeps the good ones
        String bad = "word 日本 にほん\nctx 辛い つら>から\nctx 辛い つら>つら near+:味\nfoo x y\nctx 角 かく>かど near+:道 min=0\nword 犬 いぬ\nctx 犬 いぬ>わん near+:鳴く\n";
        List<String> problems = Furigana.loadRules(new java.io.ByteArrayInputStream(bad.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        eq(problems.size(), 4, "four bad lines found: " + problems);
        check(problems.get(0).startsWith("line 2:"), "problem names the line: " + problems.get(0));
        eq(word(Furigana.analyze("犬が鳴く"), "犬").reading, "いぬ", "犬 with a ctx rule whose clue is missing stays いぬ");
        // back to the real file
        try (FileInputStream in = new FileInputStream(System.getProperty("rules.file", "assets/reading_rules.txt"))) {
            check(Furigana.loadRules(in).isEmpty(), "rules reloaded");
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** The accessibility disclosure: what the service may read and what the home page says (docs/PLAY_UI_PROTOTYPE.md). */
    static void consentRules() {
        check(!Consent.mayRead(Consent.NONE) && !Consent.mayRead(Consent.DECLINED) && Consent.mayRead(Consent.AGREED), "the service reads only after the user agreed");
        eq(Consent.normalize(null), Consent.NONE, "no value is not asked yet");
        eq(Consent.normalize("maybe"), Consent.NONE, "an unknown value is not asked yet");
        eq(Consent.normalize("agreed"), Consent.AGREED, "agreed stays");
        eq(Consent.normalize("declined"), Consent.DECLINED, "declined stays");
        eq(Consent.notice(Consent.NONE, false, false), Consent.Notice.ASK, "not asked: the notice asks first, even with the service off");
        eq(Consent.notice(Consent.NONE, true, false), Consent.Notice.ASK, "the service is on but the user did not agree: ask");
        eq(Consent.notice(Consent.AGREED, false, false), Consent.Notice.OPEN_SETTINGS, "agreed and the service off: the way to the system settings");
        eq(Consent.notice(Consent.AGREED, true, false), Consent.Notice.NONE, "agreed and on: nothing to say");
        eq(Consent.notice(Consent.DECLINED, false, false), Consent.Notice.DECLINED, "declined: the word list only, no nagging");
        eq(Consent.notice(Consent.DECLINED, true, false), Consent.Notice.DECLINED, "declined but the service is on (it reads nothing)");
        eq(Consent.notice(Consent.AGREED, false, true), Consent.Notice.ADVANCED_PROTECTION, "Advanced Protection comes before everything");
        eq(Consent.notice(Consent.NONE, false, true), Consent.Notice.ADVANCED_PROTECTION, "also before the question");
    }

    // ---------------------------------------------------------------- the developer page: DB self-check probes, screen measurement
    static void devTools() {
        java.util.List<DbSelfCheck.Probe> now = DbSelfCheck.run(JdbcSqlDb.openText("jdbc:sqlite::memory:"));
        java.util.List<DbSelfCheck.Probe> typed = DbSelfCheck.run(JdbcSqlDb.open("jdbc:sqlite::memory:", true));
        StringBuilder nowBad = new StringBuilder(), typedBad = new StringBuilder();
        for (DbSelfCheck.Probe p : now) if (!p.ok) nowBad.append(p.name).append(' ');
        for (DbSelfCheck.Probe p : typed) if (!p.ok) typedBad.append(p.name).append(' ');
        eq(now.size(), 8, "eight probes");
        eq(nowBad.toString(), "식과 숫자 비교 빈 값 ", "TEXT arguments (the phone today): an expression and a null fail, the rest works");
        eq(typedBad.toString(), "", "typed arguments: every probe works");
        check(DbSelfCheck.report("test", now, typed).contains("식과 숫자 비교 (MIN(x) = ?)  text: FAIL 0  typed: OK"), "the report has both answers of a probe");
        // a measurement of a screen
        java.util.List<ChatNodes.Node> nodes = new java.util.ArrayList<>();
        nodes.add(new ChatNodes.Node(null, null, "FrameLayout", false, false, 0, 0, 0, 1080, 2000, null, null, null));
        nodes.add(new ChatNodes.Node("明日は学校です", null, "TextView", false, true, 3, 10, 100, 900, 160, "RecyclerView", "RelativeLayout", "com.tencent.mm:id/bkl"));
        nodes.add(new ChatNodes.Node("了解", null, "TextView", false, true, 3, 10, 200, 900, 260, "RecyclerView", "RelativeLayout", "com.tencent.mm:id/bkl"));
        nodes.add(new ChatNodes.Node("OK", null, "TextView", false, true, 2, 10, 300, 900, 360, null, null, null));
        ChatNodes.Measure m = ChatNodes.measure("com.tencent.mm", nodes, 18, 2, 1, false, false);
        eq(m.nodes, 4, "measure: the nodes");
        eq(m.depth, 4, "measure: the depth (levels)");
        eq(m.japanese, 2, "measure: the nodes with Japanese (了解 is CJK too)");
        eq(m.topIds.get(0).getFirst() + " x" + m.topIds.get(0).getSecond(), "(no id) x2", "measure: nodes without an id are counted together (a tie goes by name)");
        eq(m.topIds.get(1).getFirst() + " x" + m.topIds.get(1).getSecond(), "bkl x2", "measure: a view id without its package");
        check(m.report("now").startsWith("yomerune screen measurement · com.tencent.mm · now\nread 18 ms · pick 2 ms · nodes 4 · depth 4"), "measure: the report starts with the numbers");
    }

    /** 기초문자 (docs/KANA_PLAN.md): the two decks, today's cards, the 학습률 and the text the progress is kept in. */
    static void kana() {
        eq(Kana.HIRAGANA.size(), 104, "kana: 104 characters");
        eq(Kana.KATAKANA.size(), 104, "kana: the same in katakana");
        int places = 0;
        for (Kana.Row r : Kana.ROWS) for (Integer id : r.cells) if (id != null) places++;
        eq(places, 104, "kana: the table holds every character once");
        eq(Kana.HIRAGANA.stream().filter(c -> c.group == 0).count(), 46L, "kana: 46 basic");
        eq(Kana.HIRAGANA.stream().filter(c -> c.group == 1).count(), 25L, "kana: 25 voiced");
        eq(Kana.HIRAGANA.stream().filter(c -> c.group == 2).count(), 33L, "kana: 33 combined");
        eq(Kana.katakana("きゃを"), "キャヲ", "kana: hiragana to katakana, small ゃ too");
        Kana.Char shi = Kana.KATAKANA.get(11);
        eq(shi.ch + " " + shi.other + " " + shi.romaji, "シ し shi", "kana: a katakana card knows its hiragana and romaji");
        int today = 20000;
        Kana.Progress p = new Kana.Progress();
        List<Integer> q = Kana.queue(p, today);
        eq(q.size(), Kana.NEW_PER_DAY, "kana: a new deck gives the new characters of a day");
        eq(q.get(0), 0, "kana: in the order of the table (あ first)");
        Scheduler.State s = Kana.answer(p, Kana.HIRA, 0, Scheduler.GOOD, today);
        check(s.dueDay > today, "kana: known on the first sight goes to review");
        eq(Kana.stateOf(p.entries.get(0)), Kana.REVIEW, "kana: in review under 14 days");
        eq(Kana.newDoneOn(p, today), 1, "kana: one new character used today");
        eq(Kana.queue(p, today).size(), Kana.NEW_PER_DAY - 1, "kana: the day allows one new character less");
        Kana.answer(p, Kana.HIRA, 1, Scheduler.AGAIN, today);
        eq(Kana.stateOf(p.entries.get(1)), Kana.LEARNING, "kana: not known is still being learned");
        check(Kana.queue(p, today).contains(1), "kana: a character not known is due again today");
        eq(Kana.ratePercent(p), 0, "kana: nothing at 14 days yet");
        eq(Kana.more(p).size(), Kana.MORE, "kana: five more new characters at a time");
        eq(Kana.more(p).get(0), 2, "kana: the next characters never answered (1 was answered, even if not known)");
        // 46 characters at an interval of 14 days or more: 46 / 104 = 44 %
        for (int id = 0; id < 46; id++) {
            Scheduler.State l = new Scheduler.State();
            l.reps = 4; l.fstate = Fsrs.REVIEW; l.lastDay = today; l.dueDay = today + 14 + (id % 3); l.stability = 20; l.difficulty = 5;
            p.entries.put(id, new Kana.Entry(l, today - 30));
        }
        eq(Kana.learned(p), 46, "kana: 46 learned");
        eq(Kana.ratePercent(p), 44, "kana: the 학습률 is 44 %");
        eq(Kana.stateOf(p.entries.get(5)), Kana.LONG, "kana: 14 days or more");
        // the text the progress is kept in
        Kana.Progress back = Kana.Progress.decode(p.encode());
        eq(back.entries.size(), p.entries.size(), "kana: the text keeps every character");
        eq(back.encode(), p.encode(), "kana: the text reads back the same");
        eq(Kana.Progress.decode("x\ty\n999\t1\t1\t0\t1\t2\t1\t2\t1.0\t5.0\n").entries.size(), 0, "kana: a broken line and an unknown id are skipped");
        eq(Kana.Progress.decode(null).entries.size(), 0, "kana: no text is an empty deck");
        // the texts of the pages in the three languages
        Tr.setLanguage("ja");
        eq(Tr.t("기초문자").toString(), "基礎文字", "kana: the name in Japanese");
        eq(Tr.t("학습률 44%").toString(), "習得率 44%", "kana: the badge in Japanese");
        eq(Tr.t("104자 · 오늘 10장").toString(), "104文字 · 今日 10枚", "kana: the card line in Japanese");
        eq(Tr.t("히라가나 단어장").toString(), "ひらがな単語帳", "kana: the deck title in Japanese");
        Tr.setLanguage("en");
        eq(Tr.t("히라가나 44% · 가타카나 0%").toString(), "Hiragana 44% · Katakana 0%", "kana: the home card in English");
        eq(Tr.t("퀴즈 시작 (5장)").toString(), "Start the quiz (5)", "kana: the quiz button in English");
        eq(Tr.t("새 글자 더 하기 (5장)").toString(), "5 more new characters", "kana: five more in English");
        eq(Tr.t("복습 간격 16일").toString(), "Review interval 16 days", "kana: the interval in English");
        Tr.setLanguage("ko");
    }

    public static void main(String[] a) throws Exception {
        Tr.install(LogicCheck::langFile);
        try (FileInputStream in = new FileInputStream(a[0])) {
            Furigana.init(in);
        }
        try (FileInputStream in = new FileInputStream(System.getProperty("rules.file", "assets/reading_rules.txt"))) {
            List<String> problems = Furigana.loadRules(in);
            check(problems.isEmpty(), "reading_rules.txt has no problems: " + problems);
        }
        readingRules();
        kana();
        consentRules();
        rubyJson();
        csv();
        saved();
        engineAndCards();
        dictionary(a[1]);
        jmdictLangs(a[1]);
        yomitanPacks(a[1]);
        chatNodes();
        sentenceAdd();
        dictDownload();
        wtyPack();
        rubyLayout();
        buttonGeometry();
        panelState();
        sheetAndVisibility();
        phase9();
        phase10();
        fsrs();
        translation();
        partsOfSpeech();
        panelTexts();
        deckSettings();
        appPalette();
        bubbleStyle();
        dbCompat();
        devTools();
        System.out.println((fails == 0 ? "ALL OK" : "FAILURES: " + fails) + " (" + total + " checks)");
        if (fails > 0) {
            System.exit(1);
        }
    }

    // ---------------------------------------------------------------- ruby json + csv
    static void rubyJson() {
        List<String[]> segs = rb("今日", "きょう", "は\"x\\y\n", "", "😀", "");
        String json = RubyJson.encode(segs);
        List<String[]> back = RubyJson.decode(json, "FALLBACK");
        eq(back.size(), 3, "ruby json round trip size");
        eq(back.get(1)[0], "は\"x\\y\n", "ruby json escapes");
        eq(back.get(2)[0], "😀", "ruby json astral char");
        eq(RubyJson.decode("not json", "FB").get(0)[0], "FB", "ruby json fallback");
        eq(RubyJson.decode("[]", "FB").get(0)[0], "FB", "ruby json empty -> fallback");
    }

    static void csv() {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"He said \"今日\", ok\n二行目", "今日", "きょう", "today, this day", "1", "1"});
        String s = CsvExport.build(rows);
        check(s.charAt(0) == '﻿', "csv starts with BOM");
        check(s.contains("\"He said \"\"今日\"\", ok\n二行目\""), "csv escapes quotes and keeps newline");
        eq(s.split("\r\n").length, 2, "csv header + 1 row, each ending with CRLF");
        check(s.endsWith("\"6\"\r\n") || s.endsWith("\"1\"\r\n"), "csv ends with a CRLF");
        check(s.startsWith("﻿\"문장\",\"단어\",\"후리가나\",\"영어 뜻\",\"단어ID\",\"문장ID\""), "csv header columns");
    }

    // ---------------------------------------------------------------- saved store (real SQLite)
    static SavedStore store(JdbcSqlDb db) {
        return new SavedStore(db);
    }

    static long[] save(SavedStore s, String sentence, String base, String reading, String meaning, String surface, String sr) {
        return s.save(sentence, RubyJson.encode(rb(sentence, "")), base, reading, meaning, "명사", 0, surface, sr, "", System.nanoTime());
    }

    static void saved() {
        // 11. a connection without foreign keys must be refused (CASCADE would silently do nothing)
        boolean refused = false;
        try {
            new SavedStore(JdbcSqlDb.open("jdbc:sqlite::memory:", false));
        } catch (IllegalStateException e) {
            refused = true;
        }
        check(refused, "SavedStore refuses a connection with foreign_keys off");

        JdbcSqlDb db = JdbcSqlDb.open("jdbc:sqlite::memory:", true);
        SavedStore s = store(db);
        eq(SavedStore.num(db.query("PRAGMA user_version").get(0)[0]), 4L, "user_version set");

        String S1 = "今日は学校に行きます。", S2 = "明日の学校は休みです";
        long[] a1 = save(s, S1, "学校", "がっこう", "school", "学校", "がっこう");
        long[] a2 = save(s, S2, "学校", "がっこう", "school (second snapshot must be ignored)", "学校", "がっこう");
        eq(a1[1], a2[1], "same word+reading -> same vocab id");
        eq(Arrays.toString(s.counts()), "[1, 2, 2]", "1 word, 2 sentences, 2 examples");
        eq(s.list(null, false).get(0).meaning, "school", "first meaning snapshot is kept");

        long[] n1 = save(s, "日本に行く", "日本", "にほん", "Japan", "日本", "にほん");
        long[] n2 = save(s, "日本放送協会", "日本", "にっぽん", "Japan", "日本", "にっぽん");
        check(n1[1] != n2[1], "same spelling, different reading -> separate vocab");
        eq(s.counts()[0], 3, "3 words so far");

        String S3 = "予定を確認してください";
        save(s, S3, "予定", "よてい", "plans", "予定", "よてい");
        save(s, S3, "確認", "かくにん", "confirmation", "確認", "かくにん");
        eq(s.counts()[1], 5, "two words from one sentence share one sentence row");
        int[] before = s.counts();
        save(s, S3, "予定", "よてい", "plans", "予定", "よてい");
        eq(Arrays.toString(s.counts()), Arrays.toString(before), "re-saving the same word from the same sentence changes nothing");

        // index mirrors the table
        Map<String, Long> idx = s.index();
        eq(idx.get(SavedStore.key("学校", "がっこう")), a1[1], "index maps word key -> vocab id");
        check(idx.containsKey(SavedStore.key("日本", "にっぽん")) && idx.containsKey(SavedStore.key("日本", "にほん")), "index has both readings");

        // unsave: cascade + orphan sentence cleanup, shared sentence kept
        eq(Arrays.toString(s.counts()), "[5, 5, 6]", "state before unsave");
        SavedStore.Snapshot snap = s.unsave(n1[1]);
        eq(Arrays.toString(s.counts()), "[4, 4, 5]", "unsave removes the word, its example and the orphan sentence");
        s.restore(snap);
        eq(Arrays.toString(s.counts()), "[5, 5, 6]", "restore (undo) brings everything back");
        eq(s.index().get(SavedStore.key("日本", "にほん")), n1[1], "restore keeps the original ids");
        s.unsave(SavedStore.num(db.query("SELECT id FROM vocab WHERE base_form='予定'").get(0)[0]));
        eq(Arrays.toString(s.counts()), "[4, 5, 5]", "sentence still used by another word is kept");
        s.unsave(SavedStore.num(db.query("SELECT id FROM vocab WHERE base_form='確認'").get(0)[0]));
        eq(s.counts()[1], 4, "last word of a sentence removes the sentence");

        // list / search / sort
        eq(s.list("がっこう", false).size(), 1, "search by reading");
        eq(s.list("school", false).size(), 1, "search by meaning");
        eq(s.list("明日の", false).size(), 0, "a word is not found by its sentence any more (the sentence tab finds sentences)");
        eq(s.sentences("明日の", false).size(), 1, "the sentence tab finds it");
        eq(s.list("100%", false).size(), 0, "LIKE wildcard is escaped");
        // ---- the search finds the saved sentences too, also by a word of the sentence that is not saved (0.19.6)
        {
            java.util.List<SavedStore.SentenceRow> h = s.sentences("明日", false);
            eq(h.size(), 1, "a word of a saved sentence that is not a saved word finds the sentence");
            eq(h.get(0).text, S2, "and it is the sentence");
            eq(s.sentences("学校", false).size(), 2, "a word that is in two sentences finds both");
            eq(s.sentences("学校", false).get(0).text, S2, "the newest sentence first");
            eq(s.sentences("  ", false).size(), s.counts()[1], "a blank search gives every sentence (the sentence tab)");
            eq(s.sentences("100%", false).size(), 0, "a % is a plain character");
            eq(s.sentences("存在しない語", false).size(), 0, "a word that is in no sentence finds none");
            eq(s.sentenceText(h.get(0).id), S2, "the text of a sentence by its id");
            eq(s.sentenceText(999999L), null, "no sentence with an id that does not exist");
        }
        eq(s.list(null, true).get(0).reading, "がっこう", "kana order");
        eq(s.list(null, false).size(), 3, "recent order lists all words");

        // csv rows: one per example, grouped by word
        List<String[]> rows = s.csvRows();
        eq(rows.size(), s.counts()[2], "one csv row per example");
        eq(rows.get(0)[1], "学校", "csv rows ordered by word id");
        eq(rows.get(0)[4], String.valueOf(a1[1]), "csv carries the word id");

        // delete all
        s.deleteAll();
        eq(Arrays.toString(s.counts()), "[0, 0, 0]", "deleteAll empties every table");
    }

    // ---------------------------------------------------------------- engine, cards
    static Furigana.Word word(List<Furigana.Word> ws, String surface) {
        for (Furigana.Word w : ws) {
            if (w.surface.equals(surface)) {
                return w;
            }
        }
        return null;
    }

    static List<String> cardKeys(String text) {
        List<String> k = new ArrayList<>();
        for (WordCard c : WordCard.build(Furigana.analyze(text))) {
            k.add(c.key());
        }
        return k;
    }

    static void engineAndCards() {
        // IPADIC reads 日本 as にっぽん; the built-in correction makes it にほん, but 日本語 is untouched
        eq(word(Furigana.analyze("日本に住んでいます。"), "日本").reading, "にほん", "built-in reading correction for 日本");
        eq(word(Furigana.analyze("日本語を勉強する"), "日本語").reading, "にほんご", "日本語 unaffected by the correction");
        // 辛い: IPADIC always says つらい; the sentence decides between からい (food, taste) and つらい (feeling, hardship)
        String karai = "少し辛い食べ物はあまり得意ではないが、辛いものが好きな感じかもしれない";
        int seen = 0;
        for (Furigana.Word w : Furigana.analyze(karai)) {
            if (w.surface.equals("辛い")) {
                seen++;
                eq(w.reading, "からい", "辛い in a food sentence reads からい");
                eq(w.baseReading, "からい", "辛い base reading からい");
            }
        }
        eq(seen, 2, "both 辛い of the sentence found");
        eq(word(Furigana.analyze("このカレーは辛い"), "辛い").reading, "からい", "辛い after カレー");
        eq(word(Furigana.analyze("辛い物が好き"), "辛い").reading, "からい", "辛い right before 物");
        eq(word(Furigana.analyze("このキムチ、辛かった"), "辛かっ").reading, "からかっ", "inflected 辛かった keeps the からい stem");
        eq(word(Furigana.analyze("彼は辛い思いをした"), "辛い").reading, "つらい", "辛い思い stays つらい");
        eq(word(Furigana.analyze("仕事が辛い"), "辛い").reading, "つらい", "仕事が辛い stays つらい");
        eq(word(Furigana.analyze("辛い"), "辛い").reading, "つらい", "no clue stays つらい");
        eq(word(Furigana.analyze("別れが辛い。カレーは好き"), "辛い").reading, "つらい", "the next sentence does not count");

        // dictionary form and its reading
        List<Furigana.Word> w = Furigana.analyze("天気が悪いので、傘を持って行ってください。");
        eq(word(w, "持っ").baseForm, "持つ", "dictionary form 持っ -> 持つ");
        eq(word(w, "持っ").baseReading, "もつ", "dictionary-form reading もつ");
        eq(word(w, "行っ").baseReading, "いく", "dictionary-form reading いく");
        eq(word(w, "悪い").baseReading, "わるい", "not inflected keeps its reading");
        eq(word(Furigana.analyze("昨日学校で食べました"), "食べ").baseReading, "たべる", "食べ -> たべる");

        // units after numbers are labelled but get no card
        String d = "2026年11月9日の午後3時に集合";
        eq(cardKeys(d).toString(), "[午後|ごご, 集合|しゅうごう]", "no cards for 年/月/日/時 after numbers");
        check(Furigana.inline(Furigana.analyze(d)).contains("11月(じゅういちがつ)"), "units still appear in the label");
        check(cardKeys("何時に集合しますか").contains("時|じ"), "時 in 何時 (not after a number) keeps its card");
        eq(cardKeys("学校と学校").size(), 1, "one card per word key");

        // furigana-word predicate is the single rule
        List<Furigana.Word> k = Furigana.analyze("ありがとう!楽しみ");
        check(!Furigana.isFuriganaWord(word(k, "ありがとう")) && Furigana.isFuriganaWord(word(k, "楽しみ")), "isFuriganaWord");
    }

    // ---------------------------------------------------------------- dictionary (real JMdict common DB)
    static void dictionary(String dbPath) {
        Dictionary dict = new Dictionary(JdbcSqlDb.open("jdbc:sqlite:" + dbPath, true));
        List<WordCard> cards = dict.resolve(WordCard.build(Furigana.analyze("天気が悪いので、傘を持って行ってください。")));
        eq(cards.size(), 5, "five cards");
        for (WordCard c : cards) {
            check(c.meaning != null && !c.meaning.senses.isEmpty(), "meaning for " + c.baseForm);
        }
        WordCard mochi = null;
        for (WordCard c : cards) {
            if (c.baseForm.equals("持つ")) {
                mochi = c;
            }
        }
        check(mochi != null && mochi.meaning.senses.get(0).startsWith("to hold"), "持つ -> to hold ...");
        check(mochi != null && mochi.meaning.pos.startsWith("동사"), "持つ pos label");
        check(mochi != null && mochi.meaning.snapshot().split("; ").length <= 2, "snapshot has at most two senses");

        // stem change: 来 -> 来る (assembled reading きる is corrected by JMdict to くる)
        List<WordCard> ku = dict.resolve(WordCard.build(Furigana.analyze("明日来ます")));
        WordCard kuru = null;
        for (WordCard c : ku) {
            if (c.baseForm.equals("来る")) {
                kuru = c;
            }
        }
        check(kuru != null, "来る card exists");
        if (kuru != null) {
            eq(kuru.baseReading, "くる", "来る reading corrected from JMdict");
            check(kuru.meaning != null, "来る has a meaning");
        }

        // same spelling, two readings: the reading decides (人々 ひとびと)
        List<WordCard> hito = dict.resolve(WordCard.build(Furigana.analyze("人々の思い出")));
        eq(hito.get(0).baseReading, "ひとびと", "人々 reading");
        check(hito.get(0).meaning.senses.get(0).contains("people"), "人々 -> people (not the にんにん entry)");
    }

    // ---------------------------------------------------------------- ruby layout
    static final RubyLayout.Measurer M = new RubyLayout.Measurer() {
        public float base(String s) {
            return 10f * s.length();
        }

        public float ruby(String s) {
            return 6f * s.length();
        }
    };

    static void rubyLayout() {
        // ruby wider than its base widens the unit (きょうかい 6*5=30 > 協会 20)
        RubyLayout.Result r = RubyLayout.layout(rb("協会", "きょうかい", "の", ""), -1, -1, M, 1000);
        eq(r.units.get(0).width, 30f, "unit width = max(base, ruby)");
        eq(r.units.get(1).x, 30f, "next unit starts after the wide unit");
        eq(r.lines, 1, "one line");

        // wrapping: 10 plain chars of width 10 in a 45-wide box -> 4 per line -> 3 lines
        RubyLayout.Result w = RubyLayout.layout(rb("あいうえおかきくけこ", ""), -1, -1, M, 45);
        eq(w.lines, 3, "plain text wraps between characters");
        eq(w.units.get(4).line, 1, "5th char on the 2nd line");

        // a ruby unit is never split, even if it forces a new line
        RubyLayout.Result u = RubyLayout.layout(rb("ああああ", "", "確認", "かくにん"), -1, -1, M, 60);
        eq(u.units.get(4).line, 1, "ruby unit moves to the next line as a whole");

        // punctuation that must not start a line hangs on the previous line
        RubyLayout.Result p = RubyLayout.layout(rb("ああああ。", ""), -1, -1, M, 40);
        eq(p.units.get(4).line, 0, "。 hangs instead of starting a line");
        eq(p.lines, 1, "no extra line for the hanging mark");

        // highlight range maps to units
        RubyLayout.Result h = RubyLayout.layout(rb("ab", "", "持", "も", "って", ""), 2, 3, M, 1000);
        check(!h.units.get(1).highlight && h.units.get(2).highlight && !h.units.get(3).highlight, "highlight covers only the saved word");

        // a real sentence keeps every character exactly once
        List<String[]> segs = Furigana.rubySegments(Furigana.analyze("天気が悪いので、傘を持って行ってください。"));
        RubyLayout.Result real = RubyLayout.layout(segs, -1, -1, M, 120);
        StringBuilder joined = new StringBuilder();
        for (RubyLayout.Unit un : real.units) {
            joined.append(un.text);
        }
        eq(joined.toString(), "天気が悪いので、傘を持って行ってください。", "layout keeps the text intact");
    }

    // ---------------------------------------------------------------- floating button geometry
    static void buttonGeometry() {
        ButtonGeometry.Area a = new ButtonGeometry.Area(0, 80, 1000, 2000);
        eq(ButtonGeometry.nearestSide(300, a), "left", "nearest side left");
        eq(ButtonGeometry.nearestSide(700, a), "right", "nearest side right");
        eq(ButtonGeometry.xFor("left", a, 100, 20), 20, "left x");
        eq(ButtonGeometry.xFor("right", a, 100, 20), 880, "right x");
        eq(ButtonGeometry.yFor(0f, a, 100), 80, "top of range");
        eq(ButtonGeometry.yFor(1f, a, 100), 1900, "bottom of range");
        eq(ButtonGeometry.yFor(5f, a, 100), 1900, "ratio is clamped");
        float r = ButtonGeometry.ratioFor(990, a, 100);
        check(Math.abs(ButtonGeometry.yFor(r, a, 100) - 990) <= 1, "ratio round trip");
        eq(ButtonGeometry.clampX(-50, a, 100), 0, "clamp x low");
        eq(ButtonGeometry.clampX(5000, a, 100), 900, "clamp x high");
        eq(ButtonGeometry.clampY(0, a, 100), 80, "clamp y low");
        ButtonGeometry.Area land = new ButtonGeometry.Area(0, 60, 2000, 900);
        int y = ButtonGeometry.yFor(r, land, 100);
        check(y >= 60 && y <= 800, "position stays on screen after rotation");
    }

    // ---------------------------------------------------------------- panel state
    static BubbleItem item(String key, String text) {
        return new BubbleItem(key, text, false, 0, 0, 100, 40, Furigana.analyze(text));
    }

    static void panelState() {
        eq(BubbleItem.keys(Arrays.asList("はい", "今日", "はい", "はい")).toString(), "[はい, 今日, はい#1, はい#2]", "stable keys for repeated texts");

        // the panel lists exactly the bubbles that have furigana written; bubbles without any furigana are left out
        List<BubbleItem> all = new ArrayList<>(Arrays.asList(item("a", "ありがとう!"), item("b", "天気が悪い"), item("c", "11月9日"),
                item("d", "うん、わかった!"), item("e", "今日は学校"), item("f", "3時")));
        List<BubbleItem> shown = BubbleItem.listable(all);
        StringBuilder ks = new StringBuilder();
        for (BubbleItem b : shown) {
            ks.append(b.key);
        }
        eq(ks.toString(), "bcef", "bubbles without furigana are not listed, order is kept");
        check(all.get(2).hasFurigana() && all.get(2).cardCount == 0 && all.get(2).listable(),
                "a date-only bubble has furigana written, so it is listed even though it has no word card");
        check(!all.get(0).listable() && !all.get(3).listable(), "kana-only bubbles have no furigana and are not listed");
        eq(BubbleItem.listable(new ArrayList<BubbleItem>()).size(), 0, "empty input");

        PanelState st = new PanelState();
        eq(st.tab(), PanelState.Tab.WORDS, "the word tab is the first tab and opens first");
        st.update(new ArrayList<>(Arrays.asList(item("天気", "天気が悪い"), item("うん", "うん、わかった!"), item("今日", "今日は学校"))));
        check(!st.select("うん"), "a bubble without furigana words cannot be selected");
        check(st.framed() == null, "nothing is framed before a bubble is current");
        st.setCurrent("天気");
        eq(st.framed().text, "天気が悪い", "the pinned bubble of the word tab gets the frame");
        st.showTab(PanelState.Tab.LIST);
        check(st.framed() == null, "no frame in the bubble tab");
        check(st.select("今日"), "tapping a listed bubble in the bubble tab");
        eq(st.tab(), PanelState.Tab.WORDS, "opens the word tab");
        check(st.hasFocus(), "and asks to scroll to its section");
        eq(st.takeFocus(), "今日", "the scroll target");
        check(!st.hasFocus() && st.takeFocus() == null, "the scroll target is given only once");
        eq(st.currentKey(), "今日", "the tapped bubble is current");
        String sig = st.signature();

        st.update(new ArrayList<>(Arrays.asList(item("天気", "天気が悪い"), item("今日", "今日は学校"))));
        eq(st.signature().equals(sig), false, "signature changes when the list changes");
        st.update(new ArrayList<>(Arrays.asList(item("天気", "天気が悪い"))));
        check(st.current() == null && st.framed() == null, "the current bubble scrolled out of LINE: no frame");
        st.update(new ArrayList<>(Arrays.asList(item("今日", "今日は学校"))));
        check(st.current() != null, "and it is framed again when it is back on screen");

        st.clearSelection();
        eq(st.tab(), PanelState.Tab.WORDS, "closing the panel resets to the word tab");
        check(st.currentKey() == null, "current cleared");

        // the word tab while it scrolls: the pinned bubble and where its sentence is drawn
        float[] tops = {0f, 300f, 700f};
        eq(SectionPin.current(tops, 0f, 6f), 0, "at the top: the first bubble");
        eq(SectionPin.current(tops, 100f, 6f), 0, "still the first");
        eq(SectionPin.current(tops, 295f, 6f), 1, "the next section reaches the top edge (within the slop): its sentence is pinned");
        eq(SectionPin.current(tops, 293f, 6f), 0, "just before it (more than the slop away)");
        eq(SectionPin.current(tops, 5000f, 6f), 2, "after the last section: the last");
        eq(SectionPin.current(new float[0], 0f, 6f), -1, "no sections");
        eq(SectionPin.current(new float[]{50f, 300f}, 0f, 6f), 0, "before any section reaches the top: the first");
        // a section from 300 to 700 whose last word starts at 560 and whose sentence is 40 px high: it may move down by 560 - 300 - 40 = 220 at most
        eq(SectionPin.offset(250f, 300f, 560f, 40f), 0f, "the section has not reached the top: the sentence is where it is");
        eq(SectionPin.offset(300f, 300f, 560f, 40f), 0f, "its top is at the edge: not moved");
        eq(SectionPin.offset(400f, 300f, 560f, 40f), 100f, "scrolled 100 into the section: moved 100 down, so it stays at the top edge");
        eq(SectionPin.offset(520f, 300f, 560f, 40f), 220f, "its bottom touches the last word");
        eq(SectionPin.offset(650f, 300f, 560f, 40f), 220f, "it stops right above the last word and scrolls away with it");
        eq(SectionPin.offset(400f, 300f, 340f, 40f), 0f, "one word (or none): the last word starts right under the sentence, nothing to pin");
        eq(SectionPin.offset(400f, 300f, 320f, 40f), 0f, "never negative");
    }

    static void sheetAndVisibility() {
        float half = 600, full = 1000;
        SheetState.Level H = SheetState.Level.HALF, F = SheetState.Level.FULL, C = SheetState.Level.CLOSED;
        // slow drags go to the nearest level
        eq(SheetState.settle(H, 640, half, full, 0), H, "small upward drag from half stays half");
        eq(SheetState.settle(H, 850, half, full, 0), F, "drag past the middle expands to full");
        eq(SheetState.settle(H, 280, half, full, 0), C, "drag well below half closes");
        eq(SheetState.settle(F, 700, half, full, 0), H, "full dragged down to near half settles at half");
        eq(SheetState.settle(F, 950, half, full, 0), F, "tiny drag keeps full");
        // flings move one step in their direction, whatever the distance
        eq(SheetState.settle(H, 590, half, full, -1500), F, "fast upward fling from half expands");
        eq(SheetState.settle(F, 990, half, full, 1500), H, "fast downward fling from full shrinks only to half");
        eq(SheetState.settle(H, 590, half, full, 1500), C, "fast downward fling from half closes");
        eq(SheetState.settle(F, 990, half, full, -1500), F, "fast upward fling at full stays full");
        eq(SheetState.settle(H, 590, half, full, 300), H, "slow velocity is ignored");
        // back key
        eq(SheetState.back(F), H, "back from full");
        eq(SheetState.back(H), C, "back from half closes");
        eq(SheetState.back(C), C, "back when closed");
        // dragging follows the finger and is clamped
        eq(SheetState.dragHeight(600, -100, full), 700f, "drag up grows the sheet");
        eq(SheetState.dragHeight(600, 800, full), 0f, "drag cannot go below zero");
        eq(SheetState.dragHeight(900, -500, full), 1000f, "drag cannot go above full");
        eq(SheetState.heightOf(C, half, full), 0f, "closed height");
        eq(SheetState.heightOf(H, half, full), 600f, "half height");
        // who takes a drag that starts on scrolling content
        check(SheetState.sheetTakesDrag(F, 30, true), "down at the top of the list moves the sheet");
        check(!SheetState.sheetTakesDrag(F, 30, false), "down inside the list scrolls the list");
        check(SheetState.sheetTakesDrag(H, -30, false), "up while half expands the sheet first");
        check(!SheetState.sheetTakesDrag(F, -30, true), "up at full scrolls the list");
        check(!SheetState.sheetTakesDrag(H, 0, true), "no movement, no takeover");

        // visibility of the service's windows
        check(LabelVisibility.overlayVisible(true, false), "over LINE the overlay button shows");
        check(!LabelVisibility.overlayVisible(true, true), "word list open hides the overlay button and the 말풍선 패널");
        check(!LabelVisibility.overlayVisible(false, false), "outside LINE nothing shows");
        check(LabelVisibility.labelsVisible(true, true, false), "labels visible");
        check(!LabelVisibility.labelsVisible(true, false, false), "labels off hides only the 말풍선 패널");
        check(!LabelVisibility.labelsVisible(true, true, true), "word list hides the labels even when on");
        check(LabelVisibility.needsScan(true, false, true, false), "panel open needs scans even with labels off");
        check(!LabelVisibility.needsScan(true, false, false, false), "labels off and panel closed: no scanning");
        check(!LabelVisibility.needsScan(true, true, true, true), "word list open: no scanning");
    }

    // ---------------------------------------------------------------- Phase 9: positions, card format, Anki export
    static long clock;

    /** Saves the card of {@code surface} that starts at {@code offset} in {@code text}, at a chosen time. */
    static long[] saveAt(SavedStore s, String text, String surface, int offset, long time) {
        List<Furigana.Word> words = Furigana.analyze(text);
        for (Furigana.Word w : words) {
            if (w.surface.equals(surface) && w.offset == offset) {
                WordCard c = new WordCard(w);
                return s.save(text, RubyJson.encode(Furigana.rubySegments(words)), c.baseForm, c.baseReading, "meaning of " + c.baseForm, "", 0,
                        c.surface, c.reading, c.partsText(), c.offset, time);
            }
        }
        throw new IllegalStateException("no word " + surface + "@" + offset + " in " + text);
    }

    static List<AnkiExport.Entry> entries(SavedStore s) {
        List<AnkiExport.Entry> out = new ArrayList<>();
        List<SavedStore.Vocab> vs = s.list(null, false);
        java.util.Collections.reverse(vs); // ascending id
        for (SavedStore.Vocab v : vs) {
            out.add(new AnkiExport.Entry(v, s.examples(v.id)));
        }
        return out;
    }

    static void phase9() {
        // Furigana.Word.offset: every word starts where the previous one ended, also with dates, spaces and emoji
        for (String text : new String[]{"天気が悪いので、傘を持って行ってください。", "2026年11月9日の午後3時に集合", "今日は今日の天気", "ありがとう! 楽しみ😀です"}) {
            boolean ok = true;
            int pos = 0;
            for (Furigana.Word w : Furigana.analyze(text)) {
                ok &= w.offset == pos && text.startsWith(w.surface, w.offset);
                pos += w.surface.length();
            }
            check(ok && pos == text.length(), "word offsets cover the text exactly: " + text);
        }

        JdbcSqlDb db = JdbcSqlDb.open("jdbc:sqlite::memory:", true);
        SavedStore s = store(db);
        long[] a = saveAt(s, "今日は今日の天気", "今日", 3, 100);
        SavedStore.Example e0 = s.examples(a[1]).get(0);
        eq(e0.surfaceStart, 3, "the saved position of the second 今日 is stored");
        eq(CardFormat.markedSentence(e0, 0), "今日は(今日)の天気", "only the saved occurrence gets the brackets");
        eq(CardFormat.markedSentence(e0, 2), "今日は「今日」の天気", "bracket shape option");

        String SA = "天気が悪いので、傘を持って行ってください。", SB = "傘を持つのは大変", SC = "彼は傘を持って学校へ行った";
        long[] k1 = saveAt(s, SA, "持っ", 10, 200);
        saveAt(s, SC, "持っ", 4, 250);
        long[] k3 = saveAt(s, SB, "持つ", 2, 300);
        eq(k1[1], k3[1], "持っ and 持つ are one word (持つ|もつ)");
        List<SavedStore.Example> ex = s.examples(k1[1]);
        eq(ex.size(), 3, "three examples for 持つ");
        eq(CardFormat.latest(ex).sentence, SB, "the latest example is the front");
        StringBuilder order = new StringBuilder();
        for (SavedStore.Example o : CardFormat.others(ex, CardFormat.latest(ex), -1)) {
            order.append(o.sentence.charAt(0));
        }
        eq(order.toString(), "彼天", "other examples are newest first");
        eq(CardFormat.others(ex, CardFormat.latest(ex), 1).size(), 1, "limit of 1");
        eq(CardFormat.others(ex, CardFormat.latest(ex), 0).size(), 0, "other examples off");

        SavedStore.Example ea = null;
        for (SavedStore.Example o : ex) {
            if (o.sentence.equals(SA)) {
                ea = o;
            }
        }
        eq(CardFormat.markedSentence(ea, 0), "天気が悪いので、傘を(持っ)て行ってください。", "marked front sentence has no readings");
        eq(CardFormat.ankiSyntax(CardFormat.marked(ea, "(", ")")),
                "天気[てんき]が 悪[わる]いので、 傘[かさ]を( 持[も]っ)て 行[い]ってください。", "bracket syntax: space inside the opening mark");
        check(CardFormat.htmlRuby(CardFormat.marked(ea, "(", ")")).contains("(<ruby>持<rt>も</rt></ruby>っ)"), "html ruby with the same marks");
        // a boundary inside a ruby run snaps outward: the run is never split
        List<String[]> segs = RubyJson.decode(RubyJson.encode(Furigana.rubySegments(Furigana.analyze("天気が悪い"))), "天気が悪い");
        eq(CardFormat.plain(CardFormat.mark(segs, 1, 3, "(", ")")), "(天気が)悪い", "a start inside 天気 snaps to the start of the run");

        eq(CardFormat.wordSyntax("持つ", "もつ"), "持[も]つ", "word syntax with okurigana");
        eq(CardFormat.wordSyntax("食べる", "たべる"), "食[た]べる", "word syntax 食べる");
        eq(CardFormat.wordSyntax("大きい", "おおきい"), "大[おお]きい", "word syntax 大きい");
        eq(CardFormat.wordSyntax("日本", "にほん"), "日本[にほん]", "word syntax without okurigana");

        // old data: a version 1 database without the position column is migrated and keeps working
        JdbcSqlDb old = JdbcSqlDb.open("jdbc:sqlite::memory:", true);
        old.exec("CREATE TABLE sentence(id INTEGER PRIMARY KEY, text TEXT NOT NULL UNIQUE, ruby TEXT NOT NULL, created_at INTEGER NOT NULL)");
        old.exec("CREATE TABLE vocab(id INTEGER PRIMARY KEY, base_form TEXT NOT NULL, reading TEXT NOT NULL, meaning_en TEXT NOT NULL,"
                + " pos TEXT, jmdict_id INTEGER, created_at INTEGER NOT NULL, UNIQUE(base_form, reading))");
        old.exec("CREATE TABLE example(sentence_id INTEGER NOT NULL REFERENCES sentence(id) ON DELETE CASCADE,"
                + " vocab_id INTEGER NOT NULL REFERENCES vocab(id) ON DELETE CASCADE, surface TEXT NOT NULL, surface_reading TEXT NOT NULL,"
                + " kanji_parts TEXT, created_at INTEGER NOT NULL, PRIMARY KEY(sentence_id, vocab_id))");
        old.exec("PRAGMA user_version = 1");
        old.exec("INSERT INTO sentence VALUES(1, '明日の学校', '[[\"明日\",\"あした\"],[\"の\",\"\"],[\"学校\",\"がっこう\"]]', 5)");
        old.exec("INSERT INTO vocab VALUES(1, '学校', 'がっこう', 'school', '', NULL, 5)");
        old.exec("INSERT INTO example VALUES(1, 1, '学校', 'がっこう', '', 5)");
        SavedStore migrated = new SavedStore(old);
        eq(SavedStore.num(old.query("PRAGMA user_version").get(0)[0]), 4L, "migration reaches the current version");
        eq(migrated.reviews().size(), 1, "migration gives every old word a review row");
        check(Scheduler.isNew(migrated.reviews().get(0).state), "migrated words start as new cards");
        SavedStore.Example oe = migrated.examples(1).get(0);
        eq(oe.surfaceStart, -1, "rows saved before version 2 have no position");
        eq(CardFormat.start(oe), 3, "falls back to the first match");
        eq(CardFormat.markedSentence(oe, 0), "明日の(学校)", "old example still gets its brackets");
        new SavedStore(old); // opening twice must not fail
        check(true, "migration is idempotent");

        // undo keeps the position
        SavedStore.Snapshot snap = s.unsave(a[1]);
        eq(s.examples(a[1]).size(), 0, "word removed");
        s.restore(snap);
        eq(s.examples(a[1]).get(0).surfaceStart, 3, "restore brings the position back");

        // ---- Anki Basic
        AnkiOptions o = new AnkiOptions();
        eq(o.bracket, 4, "the default marker is 『 』");
        o.bracket = 0; // the checks below read the brackets as ( )
        String basic = AnkiExport.build(entries(s), o);
        check(basic.startsWith("#separator:Comma\r\n#html:true\r\n#guid column:1\r\n#tags column:4\r\n"), "Basic header lines");
        check(!basic.startsWith("﻿"), "no BOM before the Anki header lines");
        String guid = "\"yomerune-v" + k1[1] + "\",";
        int at = basic.indexOf(guid);
        check(at > 0, "GUID per word");
        String row = basic.substring(at, basic.indexOf("\r\n", at));
        check(row.startsWith(guid + "\"傘を(持つ)のは大変\","), "front is the latest example with the word in brackets, no readings");
        check(row.contains("<div>もつ</div><div>meaning of 持つ</div>"), "back starts with the reading and the meaning");
        check(row.contains("<ruby>彼<rt>かれ</rt></ruby>は") && row.contains("(<ruby>持<rt>も</rt></ruby>っ)"), "back carries the other examples with ruby and brackets");
        check(row.endsWith(",\"yomerune\""), "tag column");
        eq(AnkiExport.noteCount(entries(s), o), 2, "one note per word: 今日 and 持つ");
        o.others = 1;
        o.others = 0;
        String none = AnkiExport.build(entries(s), o);
        check(!none.substring(none.indexOf(guid)).split("\r\n")[0].contains("かれ"), "other examples off");
        o.others = -1;
        o.perExample = true;
        String per = AnkiExport.build(entries(s), o);
        check(per.contains("\"yomerune-v" + k1[1] + "-s"), "per-example GUIDs");
        eq(AnkiExport.noteCount(entries(s), o), 4, "one note per example");
        o.perExample = false;
        o.front = CardFormat.FRONT_WORD;
        check(AnkiExport.build(entries(s), o).contains(guid + "\"持つ\","), "front with the word only");
        o.front = CardFormat.FRONT_BOTH;
        check(AnkiExport.build(entries(s), o).contains(guid + "\"持つ<br>傘を(持つ)のは大変\","), "front with word and sentence");
        o.front = 0;
        o.tab = true;
        o.header = false;
        String tab = AnkiExport.build(entries(s), o);
        check(!tab.startsWith("#") && tab.contains("\"\t\""), "tab separator without header lines");

        // ---- Anki yomerune note
        AnkiOptions y = new AnkiOptions();
        y.format = AnkiOptions.YOMERUNE;
        y.bracket = 0;
        String ys = AnkiExport.build(entries(s), y);
        check(ys.contains("#tags column:6\r\n"), "yomerune header");
        String yrow = ys.substring(ys.indexOf(guid), ys.indexOf("\r\n", ys.indexOf(guid)));
        check(yrow.contains("\"傘[かさ]を( 持[も]つ)のは 大変[たいへん]\""), "Sentence field uses the bracket syntax with the marked word");
        check(yrow.contains(",\"持[も]つ\","), "WordFurigana field");
        check(yrow.contains("( 持[も]っ)") && yrow.contains("<br>"), "OtherExamples joined with <br>, same marks");
        eq(AnkiExport.TEMPLATE_FRONT, "{{kanji:Sentence}}", "template front");

        // ---- escaping
        JdbcSqlDb db2 = JdbcSqlDb.open("jdbc:sqlite::memory:", true);
        SavedStore s2 = store(db2);
        String odd = "彼は\"学校\"で[笑]&<b>だ";
        saveAt(s2, odd, "学校", 3, 10);
        AnkiOptions escOpts = new AnkiOptions();
        escOpts.bracket = 0;
        String esc = AnkiExport.build(entries(s2), escOpts);
        check(esc.contains("彼は\"\"(学校)\"\"で[笑]&amp;&lt;b&gt;だ") || esc.contains("\"\"(学校)\"\"") , "quotes doubled and HTML escaped in the front");
        check(esc.contains("&amp;&lt;b&gt;"), "ampersand and angle brackets are escaped for #html:true");
        AnkiOptions y2 = new AnkiOptions();
        y2.format = AnkiOptions.YOMERUNE;
        String ys2 = AnkiExport.build(entries(s2), y2);
        check(ys2.contains("&#91;") && ys2.contains("&#93;") && !ys2.contains("[笑]"), "[ ] in the sentence cannot be taken for ruby");

        // ---- options
        AnkiOptions r = new AnkiOptions();
        r.format = 2;
        r.front = 2;
        r.bracket = 3;
        r.others = 3;
        r.tab = true;
        r.txt = true;
        eq(AnkiOptions.decode(r.encode()).encode(), r.encode(), "options round trip");
        eq(AnkiOptions.decode("garbage").encode(), new AnkiOptions().encode(), "garbage gives the defaults");
        eq(AnkiOptions.decode(null).format, 1, "default format is Basic");
        eq(AnkiOptions.decode("1,0,99,0,-1,1,1,1,0,1,0,0,1").bracket, 4, "an unknown marker index falls back to 『 』");

        // the new marker shapes: 『 』 and [ ]
        SavedStore.Example ma = null;
        for (SavedStore.Example o2 : ex) {
            if (o2.sentence.equals(SA)) {
                ma = o2;
            }
        }
        eq(CardFormat.markedSentence(ma, 4), "天気が悪いので、傘を『持っ』て行ってください。", "double corner brackets");
        eq(CardFormat.markedSentence(ma, 5), "天気が悪いので、傘を[持っ]て行ってください。", "square brackets");
        String sq = CardFormat.ankiSyntax(CardFormat.marked(ma, "[", "]"));
        check(sq.contains("&#91; 持[も]っ&#93;") && !sq.contains("[持"), "a [ ] marker is escaped so Anki cannot take it for a reading: " + sq);
        eq(CardFormat.BRACKETS.length, CardFormat.BRACKET_NAMES.length, "every marker has a name");
        eq(r.extension() + r.mime(), "txttext/plain", "extension and mime");
    }

    // ---------------------------------------------------------------- Phase 10: quiz scheduler and progress
    static Scheduler.Card card(long id, int box, int due, int reps) {
        Scheduler.State s = new Scheduler.State();
        s.box = box;
        s.dueDay = due;
        s.reps = reps;
        return new Scheduler.Card(id, s);
    }

    static int newOf(List<Scheduler.Card> q) {
        int n = 0;
        for (Scheduler.Card c : q) if (Scheduler.isNew(c.state)) n++;
        return n;
    }

    static String ids(List<Scheduler.Card> cs) {
        StringBuilder sb = new StringBuilder();
        for (Scheduler.Card c : cs) {
            sb.append(c.vocabId).append(' ');
        }
        return sb.toString().trim();
    }

    static void phase10() {
        int D = 20000;
        // FSRS: the state after each grade (docs/FSRS_PLAN.md 2); no fuzz here, so the days are the plain intervals
        Fsrs.Config nf = new Fsrs.Config(Fsrs.DEFAULT_PARAMS, 90, Fsrs.MAX_INTERVAL, false);
        Scheduler.State s = Scheduler.grade(new Scheduler.State(), Scheduler.GOOD, D, nf, 1L);
        eq(s.dueDay - D, 2, "known on a new card: 2 days (stability 2.3065 days)");
        check(s.fstate == Fsrs.REVIEW && s.reps == 1 && s.lastDay == D && s.box == 1 && s.lapses == 0, "known: a review card in box 1");
        // unsure on a card that is still being learned repeats the step (Anki's Hard on a learning step): the card stays in learning, due today
        Scheduler.State h0 = Scheduler.grade(new Scheduler.State(), Scheduler.HARD, D, nf, 1L);
        check(h0.fstate == Fsrs.LEARNING && h0.dueDay == D && h0.lapses == 0 && h0.reps == 1 && Math.abs(h0.stability - 1.2931) < 1e-12, "unsure on a new card: learning, due today, stability 1.2931");
        Scheduler.State h1 = Scheduler.grade(h0, Scheduler.HARD, D, nf, 1L);
        check(h1.fstate == Fsrs.LEARNING && h1.dueDay == D && h1.lapses == 0, "unsure again while learning: still learning");
        Scheduler.State h2 = Scheduler.grade(h0, Scheduler.GOOD, D, nf, 1L);
        check(h2.fstate == Fsrs.REVIEW && h2.dueDay - D >= 1, "known after unsure: a review card, at least tomorrow");
        Scheduler.State reviewHard = Scheduler.grade(s, Scheduler.HARD, D + 2, nf, 1L);
        check(reviewHard.fstate == Fsrs.REVIEW && reviewHard.dueDay - (D + 2) >= 1 && reviewHard.lapses == 0, "unsure on a review card: the FSRS hard interval, still a review card");
        Scheduler.State n0 = Scheduler.grade(new Scheduler.State(), Scheduler.AGAIN, D, nf, 1L);
        check(n0.fstate == Fsrs.LEARNING && n0.dueDay == D && n0.lapses == 0 && n0.box == 0 && n0.reps == 1, "not known on a new card: learning, due today, no lapse yet");
        Scheduler.State n1 = Scheduler.grade(n0, Scheduler.GOOD, D, nf, 1L);
        check(n1.fstate == Fsrs.REVIEW && n1.dueDay - D >= 1, "known again the same day: a review card (short-term stability), at least tomorrow");
        check(Math.abs(n1.stability - Fsrs.shortTermStability(nf, n0.stability, Fsrs.GOOD)) < 1e-12, "the same day uses the short-term stability");
        Scheduler.State lapsed = Scheduler.grade(s, Scheduler.AGAIN, D + 2, nf, 1L);
        check(lapsed.fstate == Fsrs.RELEARNING && lapsed.lapses == 1 && lapsed.dueDay == D + 2 && lapsed.box == 0, "not known on a review card: relearning, lapse counted, due today");
        check(lapsed.stability < s.stability, "forgetting lowers the stability");
        Scheduler.State relearned = Scheduler.grade(lapsed, Scheduler.AGAIN, D + 2, nf, 1L);
        check(relearned.fstate == Fsrs.RELEARNING && relearned.lapses == 1, "failing again while relearning is not a second lapse");
        Scheduler.State relearnHard = Scheduler.grade(lapsed, Scheduler.HARD, D + 2, nf, 1L);
        check(relearnHard.fstate == Fsrs.RELEARNING && relearnHard.dueDay == D + 2 && relearnHard.lapses == 1, "unsure while relearning: still relearning, no second lapse");
        // a card an older version reviewed (no stability stored): the box says how well it is remembered
        Scheduler.State b3 = new Scheduler.State();
        b3.box = 3;
        b3.reps = 5;
        b3.lastDay = D - 7;
        b3.dueDay = D;
        eq(Fsrs.legacyStability(3), 7.0, "box 3 stands for 7 days");
        Scheduler.State b3g = Scheduler.grade(b3, Scheduler.GOOD, D, nf, 1L);
        check(b3g.fstate == Fsrs.REVIEW && b3g.stability > 7.0 && b3g.dueDay - D > 7, "known on a card of box 3 (due now): it is remembered for longer than 7 days");
        Scheduler.State b3a = Scheduler.grade(b3, Scheduler.AGAIN, D, nf, 1L);
        check(b3a.lapses == 1 && b3a.fstate == Fsrs.RELEARNING && b3a.dueDay == D, "not known on a card of box 3: a lapse");
        eq(Scheduler.daysAfter(s, Scheduler.GOOD, D + 2, nf, 1L), Scheduler.grade(s, Scheduler.GOOD, D + 2, nf, 1L).dueDay - (D + 2), "button days are the stored days");
        eq(Fsrs.boxOf(2.9, Fsrs.REVIEW), 1, "box of stability 2.9");
        eq(Fsrs.boxOf(3.0, Fsrs.REVIEW), 2, "box of stability 3");
        eq(Fsrs.boxOf(7.0, Fsrs.REVIEW), 3, "box of stability 7");
        eq(Fsrs.boxOf(14.0, Fsrs.REVIEW), 4, "box of stability 14");
        eq(Fsrs.boxOf(400.0, Fsrs.REVIEW), 5, "box stops at 5");
        eq(Fsrs.boxOf(400.0, Fsrs.RELEARNING), 0, "a card in relearning is in box 0");
        // the longest interval and the wanted retention
        Fsrs.Config capped = new Fsrs.Config(Fsrs.DEFAULT_PARAMS, 90, 100, false);
        eq(Fsrs.nextInterval(capped, 5000.0), 100, "the interval stops at the maximum");
        check(Fsrs.nextInterval(new Fsrs.Config(Fsrs.DEFAULT_PARAMS, 95, 36500, false), 30.0) < Fsrs.nextInterval(new Fsrs.Config(Fsrs.DEFAULT_PARAMS, 80, 36500, false), 30.0),
                "a higher wanted retention means shorter intervals");
        eq(Fsrs.nextInterval(nf, 30.0), 30, "at 90% the interval is the stability");
        // fuzz: inside Anki's range, the same card always gets the same day, and the cards are spread
        Fsrs.Config fz = new Fsrs.Config(Fsrs.DEFAULT_PARAMS, 90, Fsrs.MAX_INTERVAL, true);
        java.util.Set<Integer> days = new java.util.TreeSet<>();
        boolean inside = true;
        boolean same = true;
        for (long v = 1; v <= 300; v++) {
            int a30 = Fsrs.fuzzed(fz, 30, v * 31 + 7);
            days.add(a30);
            inside &= a30 >= 27 && a30 <= 33;
            same &= a30 == Fsrs.fuzzed(fz, 30, v * 31 + 7);
        }
        check(inside, "fuzz of 30 days stays within 27..33 (Anki: 1 + 15% of 2.5..7 + 10% of 7..20 + 5% of 20..30 = 3.475 days each way)");
        check(same, "the same seed gives the same day");
        check(days.size() == 7, "300 cards are spread over all 7 days: " + days);
        eq(Fsrs.fuzzed(fz, 2, 5L), 2, "no fuzz under 3 days");
        eq(Fsrs.fuzzed(nf, 30, 5L), 30, "fuzz off");
        check(Fsrs.fuzzed(new Fsrs.Config(Fsrs.DEFAULT_PARAMS, 90, 29, true), 30, 5L) <= 29, "fuzz never passes the maximum interval");
        // the parameters of a text
        check(Fsrs.parseParams(Fsrs.encodeParams(Fsrs.DEFAULT_PARAMS)) != null, "the default parameters are read back");
        check(Fsrs.parseParams("1,2,3") == null, "a wrong count is refused");
        check(Fsrs.parseParams(Fsrs.encodeParams(Fsrs.DEFAULT_PARAMS).replace("0.212,", "500,")) == null, "a value outside its bounds is refused");
        check(Fsrs.parseParams(Fsrs.encodeParams(Fsrs.DEFAULT_PARAMS).replace("0.212,", "x,")) == null, "a text that is no number is refused");
        eq(s.reps, 1, "reps counted");
        eq(Scheduler.dayLabel(0), "지금 다시", "label for again");
        eq(Scheduler.dayLabel(3), "3일 뒤", "label days");
        eq(Scheduler.dayLabel(30), "1개월 뒤", "label month");
        eq(Scheduler.intervalLabel(0, 3, true), "<10분", "again: within 10 minutes");
        eq(Scheduler.intervalLabel(0, 10, true), "10분", "again after 10 cards: exactly 10 minutes");
        eq(Scheduler.intervalLabel(0, 13, true), "<20분", "again: rounded up to the next 10 minutes");
        eq(Scheduler.intervalLabel(0, 0, true), "<10분", "again: at least one minute");
        eq(Scheduler.intervalLabel(0, 70, true), "<2시간", "again: hours round up");
        eq(Scheduler.intervalLabel(0, 60, true), "1시간", "again: exactly an hour");
        eq(Scheduler.intervalLabel(1, 3, true), "1일", "one day");
        eq(Scheduler.intervalLabel(7, 3, true), "7일", "days");
        eq(Scheduler.intervalLabel(29, 3, true), "29일", "up to 29 days");
        eq(Scheduler.intervalLabel(30, 3, true), "1개월", "30 days is a month");
        eq(Scheduler.intervalLabel(45, 3, true), "<2개월", "months round up");
        eq(Scheduler.intervalLabel(0, 3, false), "지금 다시", "off: the old label for again");
        eq(Scheduler.intervalLabel(3, 3, false), "3일 뒤", "off: the old label for days");
        {
            java.util.TimeZone utc = java.util.TimeZone.getTimeZone("UTC");
            long t = 4 * 3600000L + 29 * 60000L;   // 04:29 UTC on day 0
            eq(Scheduler.today(t, utc, 4, 30), -1, "before 04:30 it is still yesterday");
            eq(Scheduler.today(t + 60000L, utc, 4, 30), 0, "at 04:30 the new day starts");
            eq(Scheduler.today(t, utc, 4), 0, "the old two-argument form: 04:29 is after 04:00");
        }

        // the day number follows local midnight
        java.util.TimeZone kst = java.util.TimeZone.getTimeZone("Asia/Seoul");
        long nov10 = java.time.LocalDate.of(2026, 11, 10).toEpochDay();
        long lateNov10 = java.time.ZonedDateTime.of(2026, 11, 10, 23, 59, 59, 0, java.time.ZoneId.of("Asia/Seoul")).toInstant().toEpochMilli();
        eq((long) Scheduler.today(lateNov10, kst), nov10, "23:59:59 local is still Nov 10");
        eq((long) Scheduler.today(lateNov10 + 1000, kst), nov10 + 1, "00:00:00 local is Nov 11");
        eq((long) Scheduler.today(0, java.util.TimeZone.getTimeZone("UTC")), 0L, "epoch day 0");

        // queue: due cards oldest first, then new cards within the allowance, all within the cap
        List<Scheduler.Card> all = new ArrayList<>();
        all.add(card(1, 2, D + 5, 3));   // not due yet
        all.add(card(2, 1, D - 1, 2));   // due yesterday
        all.add(card(3, 3, D, 4));       // due today
        all.add(card(4, 0, D - 3, 1));   // due three days ago
        for (int i = 10; i < 25; i++) {
            all.add(card(i, 0, 0, 0));   // 15 new cards
        }
        List<Scheduler.Card> q = Scheduler.queue(all, D, 10, 0, 30);
        eq(ids(q.subList(0, 3)), "4 2 3", "due cards come first, oldest due date first");
        eq(q.size(), 13, "3 due + 10 new; the not-yet-due card is left out");
        eq(Scheduler.queue(all, D, 10, 4, 30).size(), 9, "4 new cards already started today leave room for 6");
        eq(Scheduler.queue(all, D, 10, 10, 30).size(), 3, "daily allowance used up: only due cards");
        eq(Scheduler.queue(all, D, 10, 0, 5).size(), 5, "session cap");
        eq(ids(Scheduler.queue(all, D, 10, 0, 5)), "4 2 3 10 11", "the cap keeps the front of the queue");

        // session: failed cards return after a few others, undo restores everything
        List<Scheduler.Card> five = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            five.add(card(i, 0, 0, 0));
        }
        Scheduler.Session se = new Scheduler.Session(five);
        eq(se.current().vocabId, 1L, "first card");
        se.answer(Scheduler.AGAIN, D);
        eq(se.current().vocabId, 2L, "next card after a failure");
        se.answer(Scheduler.GOOD, D);
        se.answer(Scheduler.GOOD, D);
        se.answer(Scheduler.GOOD, D);
        eq(se.current().vocabId, 1L, "the failed card comes back after 3 other cards");
        eq(se.graduated(), 3, "three cards graduated");
        eq(se.knownCount(), 3, "three known");
        Scheduler.Card undone = se.undo();
        eq(undone.vocabId, 4L, "undo returns the card that was just graded");
        check(Scheduler.isNew(undone.state), "its state is back to before the grade");
        eq(se.current().vocabId, 4L, "and it is the current card again");
        eq(se.graduated(), 2, "graduation count reverted");
        se.answer(Scheduler.GOOD, D);
        se.answer(Scheduler.GOOD, D);
        se.answer(Scheduler.GOOD, D);
        check(se.finished(), "session ends when every card is done");
        eq(se.total(), 5, "total stays at the initial count");
        // the counter of the quiz: the new cards still to come / the reviews still to come
        List<Scheduler.Card> mix = new ArrayList<>();
        mix.add(card(21, 0, 0, 0));
        mix.add(card(22, 2, D, 3));
        mix.add(card(23, 0, 0, 0));
        mix.add(card(24, 3, D, 5));
        Scheduler.Session ms = new Scheduler.Session(mix);
        eq(ms.remainingNew() + "/" + ms.remainingReview(), "2/2", "two new cards and two reviews at the start");
        ms.answer(Scheduler.GOOD, D);
        eq(ms.remainingNew() + "/" + ms.remainingReview(), "1/2", "a new card that is known is not to come any more");
        ms.answer(Scheduler.AGAIN, D);
        eq(ms.remainingNew() + "/" + ms.remainingReview(), "1/2", "a review that is failed comes back: it is still a review to do");
        ms.answer(Scheduler.GOOD, D);
        eq(ms.remainingNew() + "/" + ms.remainingReview(), "0/2", "the second new card is done");
        ms.undo();
        eq(ms.remainingNew() + "/" + ms.remainingReview(), "1/2", "undo brings it back");
        ms.drop();
        eq(ms.remainingNew() + "/" + ms.remainingReview(), "0/2", "a card that is left out of the quiz is not counted");
        ms.undo();
        eq(ms.remainingNew() + "/" + ms.remainingReview(), "1/2", "and is counted again when that is taken back");
        Scheduler.Session oneNew = new Scheduler.Session(java.util.Arrays.asList(card(31, 0, 0, 0)));
        oneNew.answer(Scheduler.AGAIN, D);
        eq(oneNew.remainingNew() + "/" + oneNew.remainingReview(), "1/0", "a new card that was failed is still one to learn");
        oneNew.answer(Scheduler.GOOD, D);
        eq(oneNew.remainingNew() + "/" + oneNew.remainingReview(), "0/0", "nothing left at the end");
        Scheduler.Session two = new Scheduler.Session(five.subList(0, 2));
        two.answer(Scheduler.AGAIN, D);
        eq(two.remaining(), 2, "a failure with fewer than 3 cards left goes to the end");
        eq(two.current().vocabId, 2L, "the other card is next");
        // unsure on a new card keeps it in the session (twice as far as "not known"), and the next known graduates it
        List<Scheduler.Card> eight = new ArrayList<>();
        List<Scheduler.Card> eightB = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            eight.add(card(40 + i, 0, 0, 0));
            eightB.add(card(40 + i, 0, 0, 0));
        }
        Scheduler.Session hs = new Scheduler.Session(eight);
        hs.answer(Scheduler.HARD, D);
        eq(hs.graduated(), 0, "unsure on a new card does not graduate it");
        eq(hs.remaining(), 8, "the unsure card is still in the session");
        eq(hs.remainingNew(), 8, "and is still a new card to learn");
        for (int i = 0; i < 5; i++) {
            hs.answer(Scheduler.GOOD, D);
        }
        check(hs.current().vocabId != 41L, "after 5 other cards the unsure card is not back yet (it waits 6)");
        hs.answer(Scheduler.GOOD, D);
        eq(hs.current().vocabId, 41L, "the unsure card comes back after 6 other cards");
        Scheduler.Session as = new Scheduler.Session(eightB);
        as.answer(Scheduler.AGAIN, D);
        as.answer(Scheduler.GOOD, D);
        as.answer(Scheduler.GOOD, D);
        as.answer(Scheduler.GOOD, D);
        eq(as.current().vocabId, 41L, "a card that is not known comes back after 3 other cards");
        hs.answer(Scheduler.GOOD, D);
        eq(hs.graduated(), 7, "the unsure card graduates when it is known");
        Scheduler.Card backFromHard = hs.undo();
        eq(backFromHard.vocabId, 41L, "undo takes the grade back");
        eq(hs.graduated(), 6, "and the count with it");

        // the backup file: preferences as text, the compressed zip, a real database copy, and the files that are refused
        try {
            java.util.Map<String, Object> prefs = new java.util.LinkedHashMap<>();
            prefs.put("language", "ja");
            prefs.put("weird", "a\tb\nc\\d\u0001e \u65e5\u672c\u8a9e");
            prefs.put("n", 7);
            prefs.put("big", 123456789012L);
            prefs.put("f", 0.5f);
            prefs.put("on", true);
            prefs.put("off", false);
            java.util.Set<String> items = new java.util.HashSet<>();
            items.add("x");
            items.add("y\tz");
            prefs.put("items", items);
            prefs.put("none", new java.util.HashSet<String>());
            java.util.Map<String, Object> back = Backup.decodePrefs(Backup.encodePrefs(prefs));
            eq(back.size(), prefs.size(), "every preference comes back");
            for (String k : prefs.keySet()) {
                check(prefs.get(k).equals(back.get(k)), "preference " + k + " is the same after a round trip");
            }
            check(Backup.decodePrefs("garbage\ni\tbroken\tnot-a-number\ns\tok\tfine\n").size() == 1, "damaged lines are left out, a good one stays");

            JdbcSqlDb bkDb = JdbcSqlDb.open("jdbc:sqlite::memory:", true);
            SavedStore bkSt = store(bkDb);
            save(bkSt, "\u65e5\u672c\u306b\u4f4f\u3093\u3067\u3044\u307e\u3059\u3002", "\u65e5\u672c", "\u306b\u307b\u3093", "Japan", "\u65e5\u672c", "\u306b\u307b\u3093");
            save(bkSt, "\u660e\u65e5\u306e\u4e88\u5b9a\u3067\u3059\u3002", "\u4e88\u5b9a", "\u3088\u3066\u3044", "plan", "\u4e88\u5b9a", "\u3088\u3066\u3044");
            java.io.File bkOne = java.io.File.createTempFile("bkup", ".db");
            bkOne.delete();
            bkSt.snapshotTo(bkOne.getPath());
            byte[] dbBytes = java.nio.file.Files.readAllBytes(bkOne.toPath());
            bkOne.delete();
            Backup.Info info = new Backup.Info(Backup.FORMAT, "2026-11-14 10:00", "0.9.2-kt", 2, 2, 2);
            byte[] file = Backup.build(info, dbBytes, prefs);
            Backup.Contents c = Backup.read(file);
            eq(c.info.words, 2, "the info comes back");
            eq(c.info.app, "0.9.2-kt", "with the app version");
            check(java.util.Arrays.equals(c.db, dbBytes), "the database bytes are the same");
            eq(c.prefs.size(), prefs.size(), "and the preferences");
            java.io.File bkTwo = java.io.File.createTempFile("bkup2", ".db");
            java.nio.file.Files.write(bkTwo.toPath(), c.db);
            SavedStore bkSt2 = store(JdbcSqlDb.open("jdbc:sqlite:" + bkTwo.getPath(), true));
            eq(bkSt2.counts()[0], 2, "the copy opens as a database with the two words");
            eq(bkSt2.counts()[2], 2, "and the two examples");
            bkTwo.delete();

            byte[] big = new byte[400000];
            byte[] magic = "SQLite format 3\u0000".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
            System.arraycopy(magic, 0, big, 0, magic.length);
            check(Backup.build(info, big, prefs).length < big.length / 20, "the file is compressed (400 KB of a database that is mostly empty pages)");

            String[] bad = new String[4];
            try {
                Backup.read(new byte[]{1, 2, 3, 4, 5});
            } catch (Backup.BadBackupException e) {
                bad[0] = e.getMessage();
            }
            check(bad[0] != null, "bytes that are no zip are refused");
            try {
                Backup.read(Backup.build(new Backup.Info(99, "x", "y", 0, 0, 0), dbBytes, prefs));
            } catch (Backup.BadBackupException e) {
                bad[1] = e.getMessage();
            }
            check(bad[1] != null && bad[1].contains("99"), "a format of a newer app is refused with its number");
            try {
                Backup.read(Backup.build(info, "not a database at all, just text".getBytes(), prefs));
            } catch (Backup.BadBackupException e) {
                bad[2] = e.getMessage();
            }
            check(bad[2] != null, "a file whose database is not SQLite is refused");
            java.io.ByteArrayOutputStream only = new java.io.ByteArrayOutputStream();
            java.util.zip.ZipOutputStream zz = new java.util.zip.ZipOutputStream(only);
            zz.putNextEntry(new java.util.zip.ZipEntry("something.txt"));
            zz.write(1);
            zz.closeEntry();
            zz.finish();
            try {
                Backup.read(only.toByteArray());
            } catch (Backup.BadBackupException e) {
                bad[3] = e.getMessage();
            }
            check(bad[3] != null, "a zip without the backup entries is refused");
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }

        // a word left out of the quiz ("다시 보지 않기"): the card leaves the session, the session is one shorter, undo brings it back
        {
            List<Scheduler.Card> four = new ArrayList<>();
            for (int i = 1; i <= 4; i++) {
                four.add(card(i, 0, 0, 0));
            }
            Scheduler.Session dr = new Scheduler.Session(four);
            dr.answer(Scheduler.GOOD, D);
            Scheduler.Card gone = dr.drop();
            eq(gone.vocabId, 2L, "drop takes the current card");
            eq(dr.total(), 3, "the session is one card shorter");
            eq(dr.remaining(), 2, "two cards are left");
            eq(dr.current().vocabId, 3L, "the next card is shown");
            eq(dr.graduated(), 1, "a dropped card is not a graduate");
            check(dr.nextUndoIsDrop(), "the last step is the drop");
            dr.undo();
            eq(dr.total(), 4, "undo of the drop gives the card back");
            eq(dr.current().vocabId, 2L, "and it is the current card again");
            check(!dr.nextUndoIsDrop(), "the step before was a grade");
            dr.undo();
            eq(dr.graduated(), 0, "the grade before it can still be taken back");
            eq(dr.current().vocabId, 1L, "back at the first card");
            // dropping every card ends the session
            Scheduler.Session alone = new Scheduler.Session(four.subList(0, 1));
            alone.drop();
            check(alone.finished() && alone.total() == 0, "dropping the last card ends the session");
            // the queue leaves out the excluded words, and they are not counted
            List<Scheduler.Card> pool = new ArrayList<>();
            for (int i = 1; i <= 5; i++) {
                pool.add(card(i, 0, 0, 0));
            }
            java.util.Set<Long> out = new java.util.HashSet<>();
            out.add(2L);
            out.add(4L);
            DeckOptions plain = new DeckOptions();
            plain.newPerDay = 10;
            eq(ids(Scheduler.queue(pool, D, plain, 0, 0, 0)), "1 2 3 4 5", "without exclusions every card is in the queue");
            eq(ids(Scheduler.queue(pool, D, plain, 0, 0, 0, out)), "1 3 5", "excluded words are left out of the queue");
            List<Scheduler.Card> dueOne = new ArrayList<>();
            dueOne.add(card(7, 2, D - 1, 3));
            java.util.Set<Long> seven = new java.util.HashSet<>();
            seven.add(7L);
            eq(ids(Scheduler.queue(dueOne, D, plain, 0, 0, 0, seven)), "", "a due review card that is excluded does not come either");
        }

        // progress in the store
        JdbcSqlDb db = JdbcSqlDb.open("jdbc:sqlite::memory:", true);
        SavedStore st = store(db);
        long[] w1 = saveAt(st, "今日は学校に行きます。", "学校", 3, 100);
        long[] w2 = saveAt(st, "明日の天気は悪い", "天気", 3, 200);
        eq(st.reviews().size(), 2, "every saved word has a review row");
        check(Scheduler.isNew(st.reviews().get(0).state), "saved words start as new cards");
        saveAt(st, "明日の学校は休み", "学校", 3, 300);
        eq(st.reviews().size(), 2, "saving another example of the same word adds no review row");

        Scheduler.State before = st.reviews().get(0).state.copy();
        Scheduler.State after = Scheduler.grade(before, Scheduler.GOOD, D);
        st.saveReview(w1[1], after, D, Scheduler.GOOD);
        Scheduler.State read = null;
        for (Scheduler.Card c : st.reviews()) {
            if (c.vocabId == w1[1]) {
                read = c.state;
            }
        }
        check(read != null && read.box == 1 && read.reps == 1 && read.dueDay == D + 2 && read.lastDay == D && read.fstate == Fsrs.REVIEW && Math.abs(read.stability - 2.3065) < 1e-9, "graded state is stored (FSRS memory too)");
        eq(st.newCardsStartedOn(D), 1, "one new card started today");
        Scheduler.State again = Scheduler.grade(after, Scheduler.AGAIN, D);
        st.saveReview(w1[1], again, D, Scheduler.AGAIN);
        eq(st.newCardsStartedOn(D), 1, "a second review of the same card does not count as another new card");
        eq(st.reviewedOn(D)[0], 2, "two reviews today");
        eq(st.reviewedOn(D)[1], 1, "one of them known");
        st.undoReview(w1[1], after, D);
        eq(st.reviewedOn(D)[0], 1, "undo removes the newest log row");
        for (Scheduler.Card c : st.reviews()) {
            if (c.vocabId == w1[1]) {
                eq(c.state.box, 1, "undo restored the previous state");
            }
        }
        eq(st.newCardsStartedOn(D + 1), 0, "nothing started tomorrow");

        // deleting a word deletes its progress; undo brings it back
        SavedStore.Snapshot snap = st.unsave(w1[1]);
        eq(st.reviews().size(), 1, "the review row went with the word");
        eq(st.reviewedOn(D)[0], 0, "and its log rows");
        st.restore(snap);
        eq(st.reviews().size(), 2, "undo restores the review row");
        eq(st.reviewedOn(D)[0], 1, "and the log");
        for (Scheduler.Card c : st.reviews()) {
            if (c.vocabId == w1[1]) {
                check(c.state.box == 1 && c.state.reps == 1, "with the progress it had");
            }
        }
        check(st.vocab(w2[1]) != null && st.vocab(999) == null, "vocab lookup by id");
        st.deleteAll();
        eq(st.reviews().size(), 0, "delete all clears the progress");
    }

    // ---------------------------------------------------------------- FSRS: reference values, migration of a v3 database, the backup version
    static double dbl(String s) {
        return Double.parseDouble(s);
    }

    static boolean near(double got, double want) {
        return Math.abs(got - want) <= 1e-9 * Math.max(1.0, Math.abs(want));
    }

    static boolean sameState(Scheduler.State a, Scheduler.State b) {
        return a.box == b.box && a.dueDay == b.dueDay && a.reps == b.reps && a.lapses == b.lapses && a.lastDay == b.lastDay && a.fstate == b.fstate
                && near(a.stability, b.stability) && near(a.difficulty, b.difficulty);
    }

    /** An empty database of schema version 3, written the way the app before FSRS wrote it (the review table has the six old columns). */
    static JdbcSqlDb pureV3() {
        JdbcSqlDb d = JdbcSqlDb.open("jdbc:sqlite::memory:", true);
        d.exec("CREATE TABLE sentence(id INTEGER PRIMARY KEY, text TEXT NOT NULL UNIQUE, ruby TEXT NOT NULL, created_at INTEGER NOT NULL)");
        d.exec("CREATE TABLE vocab(id INTEGER PRIMARY KEY, base_form TEXT NOT NULL, reading TEXT NOT NULL, meaning_en TEXT NOT NULL,"
                + " pos TEXT, jmdict_id INTEGER, created_at INTEGER NOT NULL, UNIQUE(base_form, reading))");
        d.exec("CREATE TABLE example(sentence_id INTEGER NOT NULL REFERENCES sentence(id) ON DELETE CASCADE,"
                + " vocab_id INTEGER NOT NULL REFERENCES vocab(id) ON DELETE CASCADE, surface TEXT NOT NULL, surface_reading TEXT NOT NULL,"
                + " kanji_parts TEXT, created_at INTEGER NOT NULL, surface_start INTEGER, PRIMARY KEY(sentence_id, vocab_id))");
        d.exec("CREATE INDEX example_vocab ON example(vocab_id)");
        d.exec("CREATE TABLE review(vocab_id INTEGER PRIMARY KEY REFERENCES vocab(id) ON DELETE CASCADE, box INTEGER NOT NULL DEFAULT 0,"
                + " due_day INTEGER NOT NULL DEFAULT 0, reps INTEGER NOT NULL DEFAULT 0, lapses INTEGER NOT NULL DEFAULT 0, last_day INTEGER)");
        d.exec("CREATE TABLE review_log(vocab_id INTEGER NOT NULL REFERENCES vocab(id) ON DELETE CASCADE, day INTEGER NOT NULL, grade INTEGER NOT NULL)");
        return d;
    }

    static void fsrs() throws Exception {
        // ---- the reference values of tools/fsrs_reference.tsv (docs/FSRS_PLAN.md 1)
        java.util.Map<String, double[]> params = new java.util.HashMap<>();
        java.util.Map<String, Scheduler.State> seqState = new java.util.HashMap<>();
        java.util.Map<String, double[]> seqMemory = new java.util.HashMap<>();
        java.util.Map<String, Integer> seqLast = new java.util.HashMap<>();
        java.util.Set<String> noScheduler = new java.util.HashSet<>();
        int rows = 0;
        StringBuilder wrong = new StringBuilder();
        int wrongCount = 0;
        for (String line : java.nio.file.Files.readAllLines(java.nio.file.Paths.get(System.getProperty("fsrs.reference", "tools/fsrs_reference.tsv")),
                java.nio.charset.StandardCharsets.UTF_8)) {
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] f = line.split("\t");
            if (f[0].equals("P")) {
                String[] w = f[2].split(",");
                double[] pv = new double[w.length];
                for (int i = 0; i < w.length; i++) {
                    pv[i] = dbl(w[i]);
                }
                params.put(f[1], pv);
                continue;
            }
            double[] pv = params.get(f[1]);
            Fsrs.Config c = new Fsrs.Config(pv, 90, 36500, false);
            boolean ok;
            switch (f[0]) {
                case "init_s":
                    ok = near(Fsrs.initialStability(c, Integer.parseInt(f[2])), dbl(f[3]));
                    break;
                case "init_d":
                    ok = near(Fsrs.initialDifficulty(c, Integer.parseInt(f[2])), dbl(f[3]));
                    break;
                case "next_d":
                    ok = near(Fsrs.nextDifficulty(c, dbl(f[2]), Integer.parseInt(f[3])), dbl(f[4]));
                    break;
                case "short_s":
                    ok = near(Fsrs.shortTermStability(c, dbl(f[2]), Integer.parseInt(f[3])), dbl(f[4]));
                    break;
                case "next_s":
                    ok = near(Fsrs.nextStability(c, dbl(f[2]), dbl(f[3]), dbl(f[4]), Integer.parseInt(f[5])), dbl(f[6]));
                    break;
                case "retr":
                    ok = near(Fsrs.retrievability(c, Integer.parseInt(f[2]), dbl(f[3])), dbl(f[4]));
                    break;
                case "interval": {
                    Fsrs.Config ci = new Fsrs.Config(pv, (int) Math.round(dbl(f[2]) * 100), Integer.parseInt(f[3]), false);
                    ok = Fsrs.nextInterval(ci, dbl(f[4])) == Integer.parseInt(f[5]);
                    break;
                }
                case "seq": {
                    // f: seq, set, retention, name, step, day, rating, S, D, interval
                    String key = f[1] + "|" + f[2] + "|" + f[3];
                    Fsrs.Config cs = new Fsrs.Config(pv, (int) Math.round(dbl(f[2]) * 100), 36500, false);
                    int day = Integer.parseInt(f[5]);
                    int rating = Integer.parseInt(f[6]);
                    double wantS = dbl(f[7]);
                    double wantD = dbl(f[8]);
                    int wantInterval = Integer.parseInt(f[9]);
                    double[] mem = seqMemory.get(key);
                    double[] out = new double[2];
                    Fsrs.review(cs, mem == null, mem == null ? 0 : mem[0], mem == null ? 0 : mem[1], mem == null ? 0 : day - seqLast.get(key), rating, out);
                    ok = near(out[0], wantS) && near(out[1], wantD) && Fsrs.nextInterval(cs, out[0]) == wantInterval;
                    seqMemory.put(key, out);
                    // the same sequence through the scheduler (the three grades of the app)
                    if (rating == 4) {
                        noScheduler.add(key); // an easy answer: the app has no button for it, only the formulas are compared from here on
                    }
                    if (rating <= 3 && !noScheduler.contains(key)) {
                        Scheduler.State st = seqState.containsKey(key) ? seqState.get(key) : new Scheduler.State();
                        Scheduler.State ns = Scheduler.grade(st, rating - 1, day, cs, 77L);
                        ok &= near(ns.stability, wantS) && near(ns.difficulty, wantD);
                        boolean stays = rating == 1 || (rating == 2 && (st.reps == 0 || st.fstate == Fsrs.LEARNING || st.fstate == Fsrs.RELEARNING));
                        ok &= stays ? ns.dueDay == day : ns.dueDay - day == wantInterval;
                        seqState.put(key, ns);
                    }
                    seqLast.put(key, day);
                    break;
                }
                default:
                    ok = false;
            }
            rows++;
            if (!ok) {
                wrongCount++;
                if (wrong.length() < 600) {
                    wrong.append(line).append(" | ");
                }
            }
        }
        check(rows > 700, "the FSRS reference rows are loaded: " + rows);
        eq(wrongCount, 0, "rows that differ from the reference values: " + wrong);

        // ---- migration of a real version 3 database (the one the app before FSRS wrote), with a review log
        int d0 = 20000;
        JdbcSqlDb v3 = pureV3();
        v3.exec("INSERT INTO sentence VALUES(1, 'a', '[[\"a\",\"\"]]', 5)");
        String[][] words = {{"1", "予定", "よてい"}, {"2", "学校", "がっこう"}, {"3", "新規", "しんき"}, {"4", "食べる", "たべる"}};
        for (String[] w : words) {
            v3.exec("INSERT INTO vocab VALUES(" + w[0] + ", '" + w[1] + "', '" + w[2] + "', 'm', '', NULL, 5)");
            v3.exec("INSERT INTO example VALUES(1, " + w[0] + ", '" + w[1] + "', '" + w[2] + "', '', 5, NULL)");
        }
        // 予定: four reviews (known, known, not known + known on the same day); 学校: reps but no log; 新規: new; 食べる: unsure after two answers on a day
        int[][] logs = {{1, d0, 2}, {1, d0 + 2, 2}, {1, d0 + 9, 0}, {1, d0 + 9, 2}, {4, d0, 0}, {4, d0, 2}, {4, d0 + 1, 1}};
        for (int[] l : logs) {
            v3.exec("INSERT INTO review_log VALUES(" + l[0] + "," + l[1] + "," + l[2] + ")");
        }
        v3.exec("INSERT INTO review VALUES(1, 3, " + (d0 + 16) + ", 4, 1, " + (d0 + 9) + ")");
        v3.exec("INSERT INTO review VALUES(2, 2, " + (d0 + 50) + ", 3, 0, " + (d0 + 40) + ")");
        v3.exec("INSERT INTO review VALUES(3, 0, 0, 0, 0, NULL)");
        v3.exec("INSERT INTO review VALUES(4, 1, " + (d0 + 2) + ", 3, 1, " + (d0 + 1) + ")");
        v3.exec("PRAGMA user_version = 3");
        SavedStore migratedStore = new SavedStore(v3);
        eq(SavedStore.num(v3.query("PRAGMA user_version").get(0)[0]), 4L, "a v3 database is raised to v4");
        java.util.Map<Long, Scheduler.State> after = new java.util.HashMap<>();
        for (Scheduler.Card c : migratedStore.reviews()) {
            after.put(c.vocabId, c.state);
        }
        // the log played through FSRS (the same function the app uses for every answer)
        Scheduler.State expect1 = new Scheduler.State();
        int[][] lg1 = {{d0, 2}, {d0 + 2, 2}, {d0 + 9, 0}, {d0 + 9, 2}};
        for (int[] l : lg1) {
            expect1 = Scheduler.grade(expect1, l[1], l[0], Fsrs.Config.DEFAULT, 1L);
        }
        check(sameState(after.get(1L), expect1), "予定: the state is its review log played through FSRS");
        check(after.get(1L).reps == 4 && after.get(1L).lastDay == d0 + 9 && after.get(1L).lapses == 1 && after.get(1L).fstate == Fsrs.REVIEW, "予定: 4 reviews, the last on day 9, one lapse, a review card");
        check(after.get(1L).dueDay > d0 + 9, "予定: due after the last review");
        Scheduler.State k2 = after.get(2L);
        check(k2.reps == 3 && k2.dueDay == d0 + 50 && k2.lastDay == d0 + 40, "学校 (no log): reps, date and last day stay as they were");
        check(near(k2.stability, 3.0) && k2.fstate == Fsrs.REVIEW && k2.box == 2, "学校 (no log): the stability comes from its box (box 2 = 3 days)");
        check(Scheduler.isNew(after.get(3L)) && after.get(3L).stability == 0.0, "a new card stays new");
        Scheduler.State expect4 = new Scheduler.State();
        int[][] lg4 = {{d0, 0}, {d0, 2}, {d0 + 1, 1}};
        for (int[] l : lg4) {
            expect4 = Scheduler.grade(expect4, l[1], l[0], Fsrs.Config.DEFAULT, 4L);
        }
        check(sameState(after.get(4L), expect4), "食べる: answers on the same day use the short-term formula, as when it was reviewed");
        // opening the database again changes nothing
        SavedStore again = new SavedStore(v3);
        boolean unchanged = true;
        for (Scheduler.Card c : again.reviews()) {
            unchanged &= sameState(c.state, after.get(c.vocabId));
        }
        check(unchanged, "opening a v4 database again leaves the cards as they are");
        // the wanted retention changes the dates when all cards are scheduled again
        again.setFsrs(new Fsrs.Config(Fsrs.DEFAULT_PARAMS, 80, 36500, true));
        eq(again.rescheduleAll(), 3, "three cards have reviews");
        Scheduler.State at80 = null;
        for (Scheduler.Card c : again.reviews()) {
            if (c.vocabId == 1L) {
                at80 = c.state;
            }
        }
        check(at80 != null && at80.dueDay > after.get(1L).dueDay && near(at80.stability, after.get(1L).stability), "at 80% the same memory is shown again later");
        // a newer database is refused and not touched
        JdbcSqlDb newer = JdbcSqlDb.open("jdbc:sqlite::memory:", true);
        new SavedStore(newer);
        newer.exec("PRAGMA user_version = 9");
        boolean refused = false;
        try {
            new SavedStore(newer);
        } catch (SavedStore.TooNewException e) {
            refused = true;
        }
        check(refused, "a database of a newer version is refused");
        // import of a v3 file brings its progress over and works the memory out
        SavedStore dst = store(JdbcSqlDb.open("jdbc:sqlite::memory:", true));
        save(dst, "a", "予定", "よてい", "m", "予定", "よてい");
        JdbcSqlDb v3b = pureV3();
        v3b.exec("INSERT INTO sentence VALUES(1, 'a', '[[\"a\",\"\"]]', 5)");
        v3b.exec("INSERT INTO vocab VALUES(1, '予定', 'よてい', 'm', '', NULL, 5)");
        v3b.exec("INSERT INTO example VALUES(1, 1, '予定', 'よてい', '', 5, NULL)");
        for (int[] l : lg1) {
            v3b.exec("INSERT INTO review_log VALUES(1," + l[0] + "," + l[1] + ")");
        }
        v3b.exec("INSERT INTO review VALUES(1, 3, " + (d0 + 16) + ", 4, 1, " + (d0 + 9) + ")");
        v3b.exec("PRAGMA user_version = 3");
        SavedStore.ImportResult imp = dst.importFrom(v3b);
        eq(imp.sourceVersion, 3, "the file to import is a v3 file");
        eq(imp.reviewsTaken, 1, "its progress comes over");
        Scheduler.State imported = null;
        for (Scheduler.Card c : dst.reviews()) {
            imported = c.state;
        }
        check(imported != null && imported.reps == 4 && imported.stability > 0 && imported.fstate == Fsrs.REVIEW, "the imported card has its FSRS memory worked out from the log");

        // ---- the backup file says which version it is (docs/FSRS_PLAN.md 5)
        java.io.File tmp = java.io.File.createTempFile("v3snap", ".db");
        tmp.delete();
        v3b.exec("VACUUM INTO '" + tmp.getPath().replace("'", "''") + "'");
        byte[] v3Bytes = java.nio.file.Files.readAllBytes(tmp.toPath());
        tmp.delete();
        eq(Backup.dbVersionOf(v3Bytes), 3, "the version of a database file is read from its header");
        eq(Backup.dbVersionOf(new byte[]{1, 2, 3}), -1, "bytes that are no database have no version");
        java.util.Map<String, Object> noPrefs = new java.util.HashMap<>();
        // a file of format 1: no version in backup.txt
        java.io.ByteArrayOutputStream f1 = new java.io.ByteArrayOutputStream();
        java.util.zip.ZipOutputStream z1 = new java.util.zip.ZipOutputStream(f1);
        z1.putNextEntry(new java.util.zip.ZipEntry("backup.txt"));
        z1.write("format=1\ncreated=2026-11-01 09:00\napp=0.9.2-kt\nwords=1\nsentences=1\nexamples=1\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        z1.closeEntry();
        z1.putNextEntry(new java.util.zip.ZipEntry("settings.txt"));
        z1.write("s\tlanguage\tja\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        z1.closeEntry();
        z1.putNextEntry(new java.util.zip.ZipEntry("saved.db"));
        z1.write(v3Bytes);
        z1.closeEntry();
        z1.finish();
        Backup.Contents old1 = Backup.read(f1.toByteArray());
        check(old1.info.format == 1 && old1.info.inferred && old1.info.dbVersion == 3, "a format 1 backup: the version of its database is found in the file");
        eq(old1.info.scheduler, Backup.SCHEDULER_LEITNER, "and it says it is the Leitner scheme");
        eq(old1.info.app, "0.9.2-kt", "the app version it had stays");
        // restoring it: the database is opened by the store, which raises it
        java.io.File restored = java.io.File.createTempFile("restore", ".db");
        java.nio.file.Files.write(restored.toPath(), old1.db);
        JdbcSqlDb rdb = JdbcSqlDb.open("jdbc:sqlite:" + restored.getPath(), true);
        SavedStore rst = new SavedStore(rdb);
        eq(SavedStore.num(rdb.query("PRAGMA user_version").get(0)[0]), 4L, "restoring a v3 backup ends in a v4 database");
        eq(rst.reviews().get(0).state.fstate, Fsrs.REVIEW, "with the FSRS memory of its cards");
        restored.delete();
        // a format 2 file carries the version itself
        Backup.Info i2 = new Backup.Info(Backup.FORMAT, "2026-11-14 10:00", "0.10.0-kt", 2, 2, 2, SavedStore.VERSION, Backup.SCHEDULER_FSRS, Backup.ALGO_FSRS, 32, false);
        java.io.File snap = java.io.File.createTempFile("v4snap", ".db");
        snap.delete();
        dst.snapshotTo(snap.getPath());
        byte[] v4Bytes = java.nio.file.Files.readAllBytes(snap.toPath());
        snap.delete();
        eq(Backup.dbVersionOf(v4Bytes), 4, "the new database says v4 in its header");
        Backup.Contents c2 = Backup.read(Backup.build(i2, v4Bytes, noPrefs));
        check(c2.info.format == 2 && !c2.info.inferred && c2.info.dbVersion == 4 && c2.info.appCode == 32, "a format 2 backup keeps what it says about itself");
        eq(c2.info.scheduler + "/" + c2.info.algo, "fsrs/FSRS-6", "the review scheme and algorithm");
        // a format 2 file without the version lines (damaged info): found in the database
        Backup.Contents c3 = Backup.read(Backup.build(new Backup.Info(2, "x", "y", 0, 0, 0), v4Bytes, noPrefs));
        check(c3.info.inferred && c3.info.dbVersion == 4 && c3.info.scheduler.equals(Backup.SCHEDULER_FSRS), "no version in backup.txt: read from the database");
        // a database of a newer version is refused with its number
        newer.exec("PRAGMA user_version = 9");
        java.io.File nf9 = java.io.File.createTempFile("v9snap", ".db");
        nf9.delete();
        newer.exec("VACUUM INTO '" + nf9.getPath().replace("'", "''") + "'");
        byte[] v9 = java.nio.file.Files.readAllBytes(nf9.toPath());
        nf9.delete();
        String refusedText = null;
        try {
            Backup.read(Backup.build(new Backup.Info(2, "x", "y", 0, 0, 0), v9, noPrefs));
        } catch (Backup.BadBackupException e) {
            refusedText = e.getMessage();
        }
        check(refusedText != null && refusedText.contains("v9"), "a backup whose database is newer is refused with the number: " + refusedText);
    }

    // ---------------------------------------------------------------- JMdict in other languages (docs/JMDICT_LANGS_PLAN.md)
    static byte[] zipOf(String entryName, String text) throws java.io.IOException {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(o);
        z.putNextEntry(new java.util.zip.ZipEntry(entryName));
        z.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        z.closeEntry();
        z.finish();
        return o.toByteArray();
    }

    static byte[] zipOfMany(String... nameAndText) throws java.io.IOException {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(o);
        for (int i = 0; i < nameAndText.length; i += 2) {
            z.putNextEntry(new java.util.zip.ZipEntry(nameAndText[i]));
            z.write(nameAndText[i + 1].getBytes(java.nio.charset.StandardCharsets.UTF_8));
            z.closeEntry();
        }
        z.finish();
        return o.toByteArray();
    }

    static String yomitanIndex(String target, String description, String source) {
        return "{\"title\":\"JMdict-test\",\"revision\":\"2026.11.10.1451\",\"format\":3,\"sequenced\":true,\"author\":\"someone\",\"url\":\"https://example.org/x\","
                + "\"description\":\"" + description + "\",\"attribution\":\"JMdict (c) EDRDG, CC BY-SA 4.0\",\"sourceLanguage\":\"" + source + "\",\"targetLanguage\":\"" + target + "\"}";
    }

    /** Unofficial dictionaries in the Yomitan format, and the AI label (docs/JMDICT_LANGS_PLAN.md section 9). */
    static void yomitanPacks(String dbPath) throws Exception {
        String bank = "[[\"予定\",\"よてい\",\"\",\"\",0,[{\"type\":\"structured-content\",\"content\":[{\"tag\":\"div\",\"content\":["
                + "{\"tag\":\"span\",\"data\":{\"jako\":\"tag\"},\"title\":\"명사\",\"content\":\"명사\"},"
                + "{\"tag\":\"span\",\"lang\":\"ko\",\"content\":\"예정; 계획; 예정; 일정; 스케줄\"},{\"tag\":\"span\",\"lang\":\"ko\",\"content\":\"스케줄 | 표\"}]},"
                + "{\"tag\":\"details\",\"data\":{\"jako\":\"en\"},\"content\":[{\"tag\":\"ol\",\"lang\":\"en\",\"content\":[{\"tag\":\"li\",\"content\":\"plans\"}]}]}]}],1000010,\"\"],"
                + "[\"予定\",\"よてー\",\"\",\"\",0,[{\"type\":\"structured-content\",\"content\":[{\"tag\":\"span\",\"lang\":\"ko\",\"content\":\"다른 표기의 뜻\"}]}],1000010,\"\"],"
                + "[\"傘\",\"かさ\",\"\",\"\",0,[{\"type\":\"structured-content\",\"content\":[{\"tag\":\"div\",\"content\":[{\"tag\":\"span\",\"lang\":\"ko\",\"content\":\"우산\"}]},"
                + "{\"tag\":\"div\",\"data\":{\"jako\":\"note\"},\"content\":\"※ 자동 번역 신뢰도 낮음\"}]}],1000020,\"\"],"
                + "[\"英\",\"えい\",\"\",\"\",0,[{\"type\":\"structured-content\",\"content\":[{\"tag\":\"ol\",\"lang\":\"en\",\"content\":[{\"tag\":\"li\",\"content\":\"only English\"}]}]}],1000030,\"\"],"
                + "[\"旧\",\"きゅう\",\"\",\"\",0,[\"옛날; 오래된\"],1000040,\"\"],"
                + "[\"無\",\"む\",\"\",\"\",0,[{\"type\":\"structured-content\",\"content\":[{\"tag\":\"span\",\"lang\":\"ko\",\"content\":\"번호 없음\"}]}],0,\"\"]]";
        byte[] good = zipOfMany("index.json", yomitanIndex("ko", "JMdict 기반 일한사전. 한국어 뜻은 LLM 번역", "ja"), "term_bank_1.json", bank, "styles.css", "x{}");
        check(YomitanPack.isYomitanZip(java.util.Arrays.copyOf(good, 64), 64), "a zip that starts with index.json is a Yomitan dictionary");
        byte[] simplified = zipOf("jmdict-fre.json", "{}");
        check(!YomitanPack.isYomitanZip(java.util.Arrays.copyOf(simplified, Math.min(64, simplified.length)), Math.min(64, simplified.length)), "a jmdict-simplified zip is not");
        final java.util.Map<String, JdbcSqlDb> dbs = new java.util.TreeMap<>();
        java.util.Map<String, GlossPack.Info> infos = GlossPack.build(new java.io.ByteArrayInputStream(good), lang -> {
            JdbcSqlDb d = JdbcSqlDb.open("jdbc:sqlite::memory:", false);
            dbs.put(lang, d);
            return d;
        }, null, null);
        eq(infos.keySet().toString(), "[kor]", "targetLanguage ko is the pack of kor");
        GlossPack.Info info = infos.get("kor");
        eq(info.entries, 3, "three entries have a Korean meaning (English only, no sequence and a second spelling of an entry do not count)");
        check(info.unofficial && info.ai, "the pack is unofficial and says it is AI made (its description says LLM)");
        eq(info.lowConfidence, 1, "one entry is flagged as not sure");
        eq(info.version, "2026.11.10.1451", "the revision is the version");
        GlossPack.Reader kor = new GlossPack.Reader(dbs.get("kor"));
        GlossPack.Info read = kor.info();
        check(read != null && read.unofficial && read.ai && read.lowConfidence == 1 && read.source.equals("JMdict-test · someone") && read.license.contains("CC BY-SA 4.0"),
                "the pack tells its origin, AI flag, source and license when it is read again");
        eq(kor.senses(1000010L).size(), 2, "two spans are two senses");
        eq(kor.senses(1000010L).get(0), "예정, 계획, 일정, 스케줄", "a gloss twice is kept once, glosses are separated with commas");
        eq(kor.senses(1000010L).get(1), "스케줄 / 표", "a | in a gloss becomes /");
        eq(kor.senses(1000020L).toString(), "[우산]", "a plain sense");
        eq(kor.senses(1000040L).toString(), "[옛날, 오래된]", "plain text definitions are one sense with its glosses");
        check(kor.senses(1000030L) == null, "an entry with English text only is not in the pack");
        eq(kor.snapshot(1000010L), "예정, 계획, 일정, 스케줄; 스케줄 / 표", "the snapshot has two senses, a | in a gloss does not break the format");

        // an unofficial pack that does not say it is AI made is marked as unofficial
        final java.util.Map<String, JdbcSqlDb> dbs2 = new java.util.TreeMap<>();
        java.util.Map<String, GlossPack.Info> plain = GlossPack.build(new java.io.ByteArrayInputStream(zipOfMany("index.json", yomitanIndex("fr", "Dictionnaire JMdict", "ja"), "term_bank_1.json",
                "[[\"傘\",\"かさ\",\"\",\"\",0,[{\"type\":\"structured-content\",\"content\":[{\"tag\":\"span\",\"lang\":\"fr\",\"content\":\"parapluie\"}]}],1000020,\"\"]]")), lang -> {
            JdbcSqlDb d = JdbcSqlDb.open("jdbc:sqlite::memory:", false);
            dbs2.put(lang, d);
            return d;
        }, null, null);
        eq(plain.keySet().toString(), "[fre]", "fr becomes fre");
        check(plain.get("fre").unofficial && !plain.get("fre").ai, "no word about AI: unofficial but not marked as AI");
        eq(new GlossPack.Reader(dbs2.get("fre")).senses(1000020L).toString(), "[parapluie]", "the meaning is read from the spans of the target language");

        // what is refused
        GlossPack.Sink none = lang -> JdbcSqlDb.open("jdbc:sqlite::memory:", false);
        String[][] bad = {
            {yomitanIndex("en", "JMdict English", "ja"), "영어"},
            {yomitanIndex("ko", "JMdict", "ko"), "일본어 사전이 아닙니다"},
            {yomitanIndex("ja", "JMdict", "ja"), "일본어 풀이"},
            {yomitanIndex("ko", "Some other dictionary", "ja").replace("JMdict (c) EDRDG", "x").replace("JMdict-test", "T"), "JMdict"},
        };
        for (String[] b : bad) {
            String msg = null;
            try {
                GlossPack.build(new java.io.ByteArrayInputStream(zipOfMany("index.json", b[0], "term_bank_1.json", "[]")), none, null, null);
            } catch (GlossPack.BadPackException e) {
                msg = e.getMessage();
            }
            check(msg != null && msg.contains(b[1]), "refused with a reason about " + b[1] + ": " + msg);
        }
        String empty = null;
        try {
            GlossPack.build(new java.io.ByteArrayInputStream(zipOfMany("index.json", yomitanIndex("ko", "JMdict", "ja"), "term_bank_1.json", "[]")), none, null, null);
        } catch (GlossPack.BadPackException e) {
            empty = e.getMessage();
        }
        check(empty != null && empty.contains("뜻이 없습니다"), "a dictionary without a meaning to import is refused: " + empty);
        String cut = null;
        try {
            GlossPack.build(new java.io.ByteArrayInputStream(zipOfMany("index.json", yomitanIndex("ko", "JMdict", "ja"), "term_bank_1.json", "[[\"a\",\"b\",\"\",\"\",0,[],1,")), none, null, null);
        } catch (GlossPack.BadPackException e) {
            cut = e.getMessage();
        }
        check(cut != null, "a term bank that ends in the middle is refused");
        eq(GlossPack.nameOf("kor"), "한국어", "the name of the Korean pack");
        eq(GlossPack.nameOf("chi"), "中文", "other known languages");
        check(GlossPack.SOURCES.size() == 2 && GlossPack.SOURCES.get(0).ai && GlossPack.SOURCES.get(0).code.equals("kor") && GlossPack.SOURCES.get(1).ai && GlossPack.SOURCES.get(1).code.equals("chi"), "the unofficial dictionaries the app knows are Korean and Chinese, both AI made");
        eq(YomitanPack.langCode("ko"), "kor", "ko -> kor");
        eq(YomitanPack.langCode("xx"), "xx", "an unknown code stays");

        // ---- Jitendex style (the Chinese Jitendex): meanings in <ul data-content="glossary">, lang only on the example sentences
        String ex = "{\"tag\":\"div\",\"data\":{\"content\":\"extra-info\"},\"content\":{\"tag\":\"div\",\"data\":{\"class\":\"extra-box\",\"content\":\"example-sentence\"},\"content\":["
                + "{\"tag\":\"div\",\"data\":{\"content\":\"example-sentence-a\"},\"content\":{\"tag\":\"span\",\"lang\":\"ja\",\"content\":\"例文\"}},"
                + "{\"tag\":\"div\",\"data\":{\"content\":\"example-sentence-b\"},\"content\":{\"tag\":\"span\",\"lang\":\"zh\",\"content\":\"这是例句，不是释义。\"}}]}}";
        String jbank = "[[\"イブニングドレス\",\"イブニングドレス\",\"\",\"\",0,[{\"type\":\"structured-content\",\"content\":[{\"tag\":\"div\",\"data\":{\"content\":\"sense-group\"},\"content\":["
                + "{\"tag\":\"span\",\"data\":{\"class\":\"tag\",\"content\":\"part-of-speech-info\"},\"content\":\"noun\"},"
                + "{\"tag\":\"div\",\"data\":{\"content\":\"sense\"},\"content\":[{\"tag\":\"ul\",\"data\":{\"content\":\"glossary\"},\"content\":{\"tag\":\"li\",\"content\":\"晚礼服\"}}," + ex + "]},"
                + "{\"tag\":\"div\",\"data\":{\"content\":\"sense\"},\"content\":[{\"tag\":\"ul\",\"data\":{\"content\":\"glossary\"},\"content\":[{\"tag\":\"li\",\"content\":\"甲；乙\"},{\"tag\":\"li\",\"content\":\"丙\"}]}]}]}]}],1000010,\"\"],"
                + "[\"イブニング・ドレス\",\"イブニング・ドレス\",\"\",\"\",-1,[{\"type\":\"structured-content\",\"content\":{\"tag\":\"ul\",\"data\":{\"content\":\"glossary\"},\"content\":{\"tag\":\"li\",\"content\":\"重定向\"}}}],-1000010,\"\"],"
                + "[\"例\",\"れい\",\"\",\"\",0,[{\"type\":\"structured-content\",\"content\":[{\"tag\":\"div\",\"data\":{\"content\":\"sense\"},\"content\":[" + ex + "]}]}],1000020,\"\"],"
                + "[\"字\",\"じ\",\"\",\"\",0,[{\"type\":\"structured-content\",\"content\":{\"tag\":\"ul\",\"data\":{\"content\":\"glossary\"},\"content\":{\"tag\":\"li\",\"content\":[{\"tag\":\"a\",\"content\":\"文字\"},\"后缀\"]}}}],1000030,\"\"]]";
        String jindex = yomitanIndex("zh", "非官方 Jitendex 日文→简体中文词典，基于模型校订", "ja");
        final java.util.Map<String, JdbcSqlDb> jdbs = new java.util.TreeMap<>();
        java.util.Map<String, GlossPack.Info> jinfos = GlossPack.build(new java.io.ByteArrayInputStream(zipOfMany("index.json", jindex, "term_bank_1.json", jbank)), lang -> {
            JdbcSqlDb d = JdbcSqlDb.open("jdbc:sqlite::memory:", false);
            jdbs.put(lang, d);
            return d;
        }, null, null);
        eq(jinfos.keySet().toString(), "[chi]", "targetLanguage zh is the pack of chi");
        eq(jinfos.get("chi").entries, 2, "two entries: the example only entry and the negative (redirect) number do not count");
        check(jinfos.get("chi").ai, "the description says it was revised by models: AI made");
        GlossPack.Reader chi = new GlossPack.Reader(jdbs.get("chi"));
        eq(chi.senses(1000010L).toString(), "[晚礼服, 甲, 乙, 丙]", "one sense per glossary list, the example sentence is not a meaning");
        eq(chi.senses(1000010L).get(1), "甲, 乙, 丙", "glosses of a list are separated by commas, ； splits too");
        check(chi.senses(1000020L) == null, "an entry that has an example sentence but no glossary has no meaning (the lang=zh of the example is not read)");
        check(chi.senses(-1000010L) == null && chi.senses(1L) == null, "a redirect entry with a negative number is not in the pack");
        eq(chi.senses(1000030L).get(0), "文字后缀", "the text of a gloss with a link inside");
        // a Jitendex style term in an English dictionary is refused as before, and a model word in the title marks AI too
        check(YomitanPack.langCode("zh").equals("chi"), "zh -> chi");

        // the dictionary gives the mark with the meaning
        JdbcSqlDb mainDb = JdbcSqlDb.open("jdbc:sqlite:" + dbPath, true);
        Dictionary dict = new Dictionary(mainDb);
        WordCard umbrella = null;
        for (WordCard c : dict.resolve(WordCard.build(Furigana.analyze("傘を持って行く")))) {
            if (c.baseForm.equals("傘")) {
                umbrella = c;
            }
        }
        check(umbrella != null, "the test word is in the dictionary");
        long id = umbrella.meaning.jmdictId;
        JdbcSqlDb markDb = JdbcSqlDb.open("jdbc:sqlite::memory:", false);
        markDb.exec("CREATE TABLE gloss(id INTEGER PRIMARY KEY, gloss TEXT NOT NULL)");
        markDb.exec("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)");
        markDb.exec("INSERT INTO gloss VALUES(" + id + ", '1. 우산')");
        for (String[] kv : new String[][]{{"lang", "kor"}, {"origin", "unofficial"}, {"ai", "1"}, {"entries", "1"}}) {
            markDb.exec("INSERT INTO meta VALUES(?, ?)", kv[0], kv[1]);
        }
        dict.setPack(new GlossPack.Reader(markDb));
        for (WordCard c : dict.resolve(WordCard.build(Furigana.analyze("傘を持って行く")))) {
            if (c.baseForm.equals("傘")) {
                umbrella = c;
            }
        }
        eq(umbrella.meaning.senses.toString(), "[우산]", "the meaning comes from the pack");
        dict.setPack(null);
    }

    static void jmdictLangs(String dbPath) throws Exception {
        // ---- the JSON reader
        Object v = new JsonStream(new java.io.StringReader("{\"a\":[1,2.5,-3e2,\"x\\u00e9\\n\\\"q\\\"\\ud83d\\ude00\",true,false,null,{\"b\":[]}], \"c\" : {} }")).readValue();
        eq(v.toString(), "{a=[1, 2.5, -300.0, xé\n\"q\"😀, true, false, null, {b=[]}], c={}}", "a JSON value is read completely (numbers, escapes, nesting)");
        boolean broke = false;
        try {
            new JsonStream(new java.io.StringReader("{\"a\":[1,2")).readValue();
        } catch (JsonStream.JsonException e) {
            broke = true;
        }
        check(broke, "a JSON file that ends in the middle is refused");
        broke = false;
        try {
            new JsonStream(new java.io.StringReader("{\"a\" 1}")).readValue();
        } catch (JsonStream.JsonException e) {
            broke = true;
        }
        check(broke, "a missing colon is refused");

        // ---- building packs from a jmdict-simplified file that has several languages
        String json = "{\"version\":\"3.6.2\",\"languages\":[\"eng\",\"fre\",\"ger\"],\"dictDate\":\"2026-11-09\",\"tags\":{\"n\":\"noun\"},\"words\":["
                + "{\"id\":\"1000010\",\"kanji\":[{\"text\":\"予定\"}],\"kana\":[{\"text\":\"よてい\"}],\"sense\":["
                + "{\"partOfSpeech\":[\"n\"],\"gloss\":[{\"lang\":\"eng\",\"text\":\"plans\"},{\"lang\":\"fre\",\"text\":\"plan\"},{\"lang\":\"fre\",\"text\":\"projet\"},{\"lang\":\"fre\",\"text\":\"plan\"},{\"lang\":\"ger\",\"text\":\"Plan\"}]},"
                + "{\"gloss\":[{\"lang\":\"eng\",\"text\":\"schedule\"},{\"lang\":\"fre\",\"text\":\"programme\"}]}]},"
                + "{\"id\":\"1000020\",\"sense\":[{\"gloss\":[{\"lang\":\"eng\",\"text\":\"school\"},{\"lang\":\"ger\",\"text\":\"Schule\"}]}]},"
                + "{\"id\":\"1000030\",\"sense\":[{\"gloss\":[{\"lang\":\"eng\",\"text\":\"only English\"}]}]},"
                + "{\"id\":\"1000040\",\"sense\":[{\"gloss\":[{\"lang\":\"fre\",\"text\":\"a\"},{\"lang\":\"fre\",\"text\":\"b\"},{\"lang\":\"fre\",\"text\":\"c\"},{\"lang\":\"fre\",\"text\":\"d\"},{\"lang\":\"fre\",\"text\":\"e\"}]}]}]}";
        for (int variant = 0; variant < 2; variant++) {
            final java.util.Map<String, JdbcSqlDb> dbs = new java.util.TreeMap<>();
            byte[] input = variant == 0 ? zipOf("jmdict-all-3.6.2.json", json) : json.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            java.util.Map<String, GlossPack.Info> infos = GlossPack.build(new java.io.ByteArrayInputStream(input), lang -> {
                JdbcSqlDb d = JdbcSqlDb.open("jdbc:sqlite::memory:", false);
                dbs.put(lang, d);
                return d;
            }, null, null);
            String how = variant == 0 ? "zip" : "bare JSON";
            eq(infos.keySet().toString(), "[fre, ger]", "a jmdict-all file (" + how + ") gives a pack for every language but English");
            eq(infos.get("fre").entries, 2, "fre: two entries have French glosses");
            eq(infos.get("ger").entries, 2, "ger: two entries have German glosses");
            eq(infos.get("fre").version + "/" + infos.get("fre").dictDate, "3.6.2/2026-11-09", "the version and the date of the file are kept");
            GlossPack.Reader fre = new GlossPack.Reader(dbs.get("fre"));
            eq(fre.info().lang, "fre", "the pack says which language it is");
            eq(fre.senses(1000010L).toString(), "[plan, projet, programme]", "senses of a word in French (a repeated gloss once)");
            eq(fre.snapshot(1000010L), "plan, projet; programme", "the snapshot has two senses");
            check(fre.senses(1000020L) == null, "a word without a French gloss is not in the French pack");
            eq(fre.senses(1000040L).toString(), "[a, b, c, d]", "at most four glosses of a sense");
            check(fre.senses(0L) == null && fre.senses(99L) == null, "unknown ids have no gloss");
            eq(new GlossPack.Reader(dbs.get("ger")).senses(1000020L).toString(), "[Schule]", "German pack");
        }
        final java.util.Map<String, JdbcSqlDb> one = new java.util.TreeMap<>();
        java.util.Set<String> onlyFre = new java.util.HashSet<>(java.util.Arrays.asList("fre"));
        java.util.Map<String, GlossPack.Info> onlyInfo = GlossPack.build(new java.io.ByteArrayInputStream(zipOf("x.json", json)), lang -> {
            JdbcSqlDb d = JdbcSqlDb.open("jdbc:sqlite::memory:", false);
            one.put(lang, d);
            return d;
        }, onlyFre, null);
        eq(onlyInfo.keySet().toString(), "[fre]", "only the languages asked for are made");
        GlossPack.Sink none = lang -> JdbcSqlDb.open("jdbc:sqlite::memory:", false);
        String[] refused = new String[5];
        try {
            GlossPack.build(new java.io.ByteArrayInputStream(zipOf("readme.txt", "hello")), none, null, null);
        } catch (GlossPack.BadPackException e) {
            refused[0] = e.getMessage();
        }
        check(refused[0] != null && refused[0].contains("json"), "a zip without a json file is refused");
        try {
            GlossPack.build(new java.io.ByteArrayInputStream(zipOf("kanjidic.json", "{\"version\":\"1\",\"characters\":[]}")), none, null, null);
        } catch (GlossPack.BadPackException e) {
            refused[1] = e.getMessage();
        }
        check(refused[1] != null, "a JSON file that is no JMdict (no words) is refused");
        try {
            GlossPack.build(new java.io.ByteArrayInputStream("{\"words\":[{\"id\":\"1\",\"sense\":[".getBytes()), none, null, null);
        } catch (GlossPack.BadPackException e) {
            refused[2] = e.getMessage();
        }
        check(refused[2] != null, "a file that ends in the middle is refused");
        try {
            GlossPack.build(new java.io.ByteArrayInputStream("{\"words\":[{\"id\":\"1\",\"sense\":[{\"gloss\":[{\"lang\":\"eng\",\"text\":\"x\"}]}]}]}".getBytes()), none, null, null);
        } catch (GlossPack.BadPackException e) {
            refused[3] = e.getMessage();
        }
        check(refused[3] != null, "a file that has English glosses only has nothing to import");
        try {
            GlossPack.build(new java.io.ByteArrayInputStream(new byte[]{1, 2, 3}), none, null, null);
        } catch (GlossPack.BadPackException e) {
            refused[4] = e.getMessage();
        }
        check(refused[4] != null, "bytes that are neither a zip nor JSON are refused");
        eq(GlossPack.nameOf("fre"), "Français", "language names are in the language itself");
        eq(GlossPack.nameOf("xyz"), "xyz", "an unknown code is shown as it is");
        eq(GlossPack.LANGS.size(), 8, "the eight languages of jmdict-simplified");

        // ---- the meaning: shown in the language of the pack, saved in English
        Meaning m = new Meaning(5L, "n", java.util.Arrays.asList("plan"), java.util.Arrays.asList("plans", "schedule", "x"));
        eq(m.snapshot(), "plans; schedule", "the snapshot is English whatever language is shown");
        eq(new Meaning(5L, "n", java.util.Arrays.asList("a", "b", "c")).snapshot(), "a; b", "without another language the senses are the English ones");

        // ---- the dictionary takes the pack when it has the word, English when it has not
        JdbcSqlDb mainDb = JdbcSqlDb.open("jdbc:sqlite:" + dbPath, true);
        Dictionary dict = new Dictionary(mainDb);
        WordCard mochi = null;
        for (WordCard c : dict.resolve(WordCard.build(Furigana.analyze("傘を持って行く")))) {
            if (c.baseForm.equals("持つ")) {
                mochi = c;
            }
        }
        check(mochi != null, "the test word is in the dictionary");
        long mochiId = mochi.meaning.jmdictId;
        String englishFirst = mochi.meaning.senses.get(0);
        JdbcSqlDb packDb = JdbcSqlDb.open("jdbc:sqlite::memory:", false);
        packDb.exec("CREATE TABLE gloss(id INTEGER PRIMARY KEY, gloss TEXT NOT NULL)");
        packDb.exec("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)");
        packDb.exec("INSERT INTO gloss VALUES(" + mochiId + ", '1. tenir, avoir | 2. porter')");
        dict.setPack(new GlossPack.Reader(packDb));
        WordCard shown = null;
        WordCard other = null;
        for (WordCard c : dict.resolve(WordCard.build(Furigana.analyze("傘を持って行く")))) {
            if (c.baseForm.equals("持つ")) {
                shown = c;
            }
            if (c.baseForm.equals("傘")) {
                other = c;
            }
        }
        eq(shown.meaning.senses.toString(), "[tenir, avoir, porter]", "with a French pack the meaning of 持つ is French");
        eq(shown.meaning.english.get(0), englishFirst, "the English meaning is still there");
        check(!shown.meaning.snapshot().contains("tenir"), "a word saved while French is shown keeps its English meaning");
        check(other != null && other.meaning.senses.get(0).equals(other.meaning.english.get(0)), "a word the pack has no gloss for shows the English one");
        dict.setPack(null);
        check(dict.resolve(WordCard.build(Furigana.analyze("持って"))).get(0).meaning.senses.get(0).equals(englishFirst), "without a pack the meaning is English again");
    }

    // ---------------------------------------------------------------- Discord: the Japanese texts of a screen without view ids (docs/DISCORD_PLAN.md)
    static ChatNodes.Node cn(String text, String desc, String cls, boolean editable, boolean leaf, int l, int top, int r, int b) {
        return new ChatNodes.Node(text, desc, cls, editable, leaf, 0, l, top, r, b);
    }

    /** A pack of the jmdict-simplified shape with the optional `yomerune` header (what the dictionary repository makes from WTY): unofficial, with its source and license. */
    static void wtyPack() throws Exception {
        String json = "{\"version\":\"wty-2026.10.22+jmdict-3.6.2\",\"dictDate\":\"2026-10-22\",\"yomerune\":{\"unofficial\":true,\"ai\":false,\"source\":\"Wiktionary (WTY)\",\"license\":\"CC BY-SA 4.0\"},"
                + "\"words\":[{\"id\":\"1467640\",\"sense\":[{\"gloss\":[{\"lang\":\"jpn\",\"text\":\"ネコ科の動物。\"}]},{\"gloss\":[{\"lang\":\"jpn\",\"text\":\"三味線の俗称。\"}]}]},"
                + "{\"id\":\"1206730\",\"sense\":[{\"gloss\":[{\"lang\":\"jpn\",\"text\":\"教育を行う組織。\"}]}]}]}";
        final java.util.Map<String, JdbcSqlDb> dbs = new java.util.TreeMap<>();
        GlossPack.Sink sink = lang -> {
            JdbcSqlDb d = JdbcSqlDb.open("jdbc:sqlite::memory:", false);
            dbs.put(lang, d);
            return d;
        };
        java.util.Map<String, GlossPack.Info> infos = GlossPack.build(new java.io.ByteArrayInputStream(zipOf("wty-jpn.json", json)), sink, null, null);
        eq(infos.keySet().toString(), "[jpn]", "the language of the glosses is the pack");
        GlossPack.Info i = infos.get("jpn");
        check(i.unofficial && !i.ai, "a pack with the yomerune header is unofficial, and not AI made when it says so");
        eq(i.source, "Wiktionary (WTY)", "its source is kept");
        eq(i.license, "CC BY-SA 4.0", "its license is kept");
        eq(i.entries, 2, "two entries");
        eq(GlossPack.nameOf("jpn"), "日本語", "the pack of jpn is called 日本語");
        GlossPack.Reader r = new GlossPack.Reader(dbs.get("jpn"));
        check(r.info() != null && r.info().unofficial && r.info().source.equals("Wiktionary (WTY)"), "the meta of the pack says it again when it is read back");
        eq(r.senses(1467640L).toString(), "[ネコ科の動物。, 三味線の俗称。]", "the meanings are found by the JMdict number");
        // a file without the header is an official pack, as before
        final java.util.Map<String, JdbcSqlDb> dbs2 = new java.util.TreeMap<>();
        java.util.Map<String, GlossPack.Info> plain = GlossPack.build(new java.io.ByteArrayInputStream(zipOf("jmdict-fre.json", json.replace(",\"yomerune\":{\"unofficial\":true,\"ai\":false,\"source\":\"Wiktionary (WTY)\",\"license\":\"CC BY-SA 4.0\"}", ""))), lang -> {
            JdbcSqlDb d = JdbcSqlDb.open("jdbc:sqlite::memory:", false);
            dbs2.put(lang, d);
            return d;
        }, null, null);
        check(!plain.get("jpn").unofficial, "without the header the pack is official");

        // the real pack of the dictionary repository, when its path is given (-Dwty.pack=...): it is read in one pass and found by number
        String real = System.getProperty("wty.pack");
        if (real != null && !real.isEmpty()) {
            final java.util.Map<String, JdbcSqlDb> dbs3 = new java.util.TreeMap<>();
            java.util.Map<String, GlossPack.Info> ri;
            try (java.io.InputStream in = new java.io.FileInputStream(real)) {
                ri = GlossPack.build(in, lang -> {
                    JdbcSqlDb d = JdbcSqlDb.open("jdbc:sqlite::memory:", false);
                    dbs3.put(lang, d);
                    return d;
                }, null, null);
            }
            GlossPack.Info rp = ri.get("jpn");
            check(rp != null && rp.unofficial && rp.entries > 50000, "the real pack: " + (rp == null ? "none" : rp.entries + " entries"));
            GlossPack.Reader rr = new GlossPack.Reader(dbs3.get("jpn"));
            check(rr.senses(1467640L) != null && !rr.senses(1467640L).isEmpty(), "the real pack has a meaning for 猫 (1467640)");
            check(rr.senses(1206730L) != null && !rr.senses(1206730L).isEmpty(), "the real pack has a meaning for 学校 (1206730)");
            System.out.println("  real pack: " + rp.entries + " entries, version " + rp.version + ", 猫: " + rr.senses(1467640L).get(0).substring(0, 20));
        }
    }

    // ---------------------------------------------------------------- dictionary download (docs/DICT_AUTODOWNLOAD_PLAN.md, way B)
    static DictDownloader.Response resp(int code, String location, long length, byte[] body) {
        return new DictDownloader.Response(code, location, length, body == null ? null : new java.io.ByteArrayInputStream(body), () -> kotlin.Unit.INSTANCE);
    }

    static String sha(byte[] b) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (byte x : java.security.MessageDigest.getInstance("SHA-256").digest(b)) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    static boolean fetchFails(DictDownloader.Http h, String url, long max) {
        try {
            DictDownloader.fetch(h, url, max, new java.io.ByteArrayOutputStream(), () -> false, (a, b) -> kotlin.Unit.INSTANCE);
            return false;
        } catch (java.io.IOException e) {
            return true;
        }
    }

    static void dictDownload() throws Exception {
        // the addresses the app may connect to
        check(DictCatalog.allowedUrl("https://github.com/scriptin/jmdict-simplified/releases/download/x/y.zip"), "a GitHub release address is allowed");
        check(DictCatalog.allowedUrl("https://raw.githubusercontent.com/zustuser/yomerune-dicts/main/catalog.json"), "the catalog address is allowed");
        check(DictCatalog.allowedUrl("https://objects.githubusercontent.com/github-production-release-asset/1/2?x=y"), "the file host of the releases is allowed");
        check(!DictCatalog.allowedUrl("http://github.com/x"), "http is not allowed");
        check(!DictCatalog.allowedUrl("https://github.com.evil.example/x"), "a host that only starts like GitHub is not allowed");
        check(!DictCatalog.allowedUrl("https://evil.example/github.com"), "GitHub in the path is not GitHub");
        check(!DictCatalog.allowedUrl("https://user@github.com/x"), "an address with a user name is not allowed");
        check(!DictCatalog.allowedUrl("https://github.com:8443/x"), "an unusual port is not allowed");
        check(!DictCatalog.allowedUrl("https://huggingface.co/x") && !DictCatalog.allowedUrl("file:///sdcard/x") && !DictCatalog.allowedUrl("not a url"), "other hosts and schemes are not allowed");

        // the catalog that comes with the app
        String file = System.getProperty("catalog.file");
        if (file != null) {
            String text = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(file)), java.nio.charset.StandardCharsets.UTF_8);
            DictCatalog c = DictCatalog.parse(text);
            eq(c.skipped, 0, "every entry of the catalog of the app is valid");
            check(c.entries.size() >= 10, "the catalog of the app lists the official languages and the community dictionaries: " + c.entries.size());
            boolean ko = false;
            for (DictEntry e : c.entries) {
                check(DictCatalog.allowedUrl(e.url) && e.size > 0 && e.size <= DictCatalog.MAX_BYTES && e.sha256.length() == 64, "entry " + e.id + " is within the rules");
                if (e.id.equals("jmdict-ko")) ko = e.ai && e.community() && e.code.equals("kor");
            }
            check(ko, "jmdict-ko is a community dictionary with AI meanings");
        }

        // a catalog from the network is not trusted
        String good = "{\"id\":\"a\",\"kind\":\"official\",\"code\":\"fre\",\"name\":\"Français\",\"project\":\"p\",\"url\":\"https://github.com/x/y.zip\",\"sha256\":\"" + "0".repeat(64) + "\",\"size\":10}";
        DictCatalog ok = DictCatalog.parse("{\"format\":1,\"updated\":\"2026-11-17\",\"dictionaries\":[" + good + "]}");
        eq(ok.entries.size(), 1, "a valid catalog is read");
        // two dictionaries of one language: the code of the second has a suffix
        DictCatalog suffixed = DictCatalog.parse("{\"format\":1,\"dictionaries\":[" + good.replace("\"code\":\"fre\"", "\"code\":\"kor-wty\"").replace("\"id\":\"a\"", "\"id\":\"wty-kor\"") + "]}");
        eq(suffixed.entries.size(), 1, "a code with a suffix is accepted");
        eq(suffixed.entries.get(0).code, "kor-wty", "and kept");
        eq(GlossPack.nameOf("kor-wty"), "한국어 (WTY)", "the name of a second dictionary of a language says which one");
        eq(GlossPack.nameOf("kor"), "한국어", "the first one keeps the name of the language");
        eq(DictCatalog.parse("{\"format\":1,\"dictionaries\":[" + good + "," + good.replace("\"code\":\"fre\"", "\"code\":\"fr_x\"").replace("\"id\":\"a\"", "\"id\":\"z\"") + "]}").skipped, 1, "a code with other characters is left out");

        String bad1 = good.replace("https://github.com", "http://github.com");
        String bad2 = good.replace("\"id\":\"a\"", "\"id\":\"b\"").replace("0".repeat(64), "zz");
        String bad3 = good.replace("\"id\":\"a\"", "\"id\":\"c\"").replace("\"size\":10", "\"size\":999999999999");
        String bad4 = good.replace("\"id\":\"a\"", "\"id\":\"d\"").replace("github.com/x", "evil.example/x");
        DictCatalog mixed = DictCatalog.parse("{\"format\":1,\"dictionaries\":[" + good + "," + bad1 + "," + bad2 + "," + bad3 + "," + bad4 + "," + good + "]}");
        eq(mixed.entries.size(), 1, "the entries with an http address, a bad hash, a size over the limit, another host and a repeated id are left out");
        eq(mixed.skipped, 5, "and counted");
        for (String body : new String[]{"{\"format\":2,\"dictionaries\":[" + good + "]}", "{\"format\":1,\"dictionaries\":[" + bad1 + "]}", "[]", "{", "{\"format\":1}"}) {
            boolean failed = false;
            try {
                DictCatalog.parse(body);
            } catch (java.io.IOException e) {
                failed = true;
            }
            check(failed, "a catalog that cannot be used is refused: " + body.substring(0, Math.min(30, body.length())));
        }

        // the download: redirects, limits, hash
        byte[] data = new byte[300000];
        for (int i = 0; i < data.length; i++) data[i] = (byte) (i * 31);
        DictDownloader.Http chain = u -> {
            if (u.startsWith("https://github.com/")) return resp(302, "https://release-assets.githubusercontent.com/f/1", -1, null);
            if (u.startsWith("https://release-assets.githubusercontent.com/")) return resp(200, null, data.length, data);
            return resp(404, null, -1, null);
        };
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        kotlin.Pair<Long, String> got = DictDownloader.fetch(chain, "https://github.com/a/b.zip", 1 << 20, out, () -> false, (x, y) -> kotlin.Unit.INSTANCE);
        eq(got.getFirst().longValue(), (long) data.length, "the file comes through a redirect to the file host");
        eq(got.getSecond(), sha(data), "and its SHA-256 is computed on the way");
        check(java.util.Arrays.equals(out.toByteArray(), data), "the bytes are the bytes of the file");
        check(fetchFails(u -> resp(302, "https://evil.example/f", -1, null), "https://github.com/a", 1 << 20), "a redirect to another host is refused");
        check(fetchFails(u -> resp(302, "http://github.com/f", -1, null), "https://github.com/a", 1 << 20), "a redirect to http is refused");
        check(fetchFails(u -> resp(302, u, -1, null), "https://github.com/a", 1 << 20), "a redirect that goes round is stopped");
        check(fetchFails(u -> resp(404, null, -1, null), "https://github.com/a", 1 << 20), "a 404 is a failure");
        check(fetchFails(u -> resp(200, null, data.length, data), "https://github.com/a", 1000), "a file longer than expected by its Content-Length is refused");
        check(fetchFails(u -> resp(200, null, -1, data), "https://github.com/a", 1000), "a file longer than expected by what arrives is refused");
        check(fetchFails(u -> resp(200, null, 5, new byte[5]), "http://github.com/a", 100), "an http address is refused before any connection");
        boolean[] cancel = {false};
        int[] seen = {0};
        boolean cancelled = false;
        try {
            DictDownloader.fetch(u -> resp(200, null, data.length, data), "https://github.com/a", 1 << 20, new java.io.ByteArrayOutputStream(), () -> cancel[0], (x, y) -> {
                seen[0]++;
                cancel[0] = true;
                return kotlin.Unit.INSTANCE;
            });
        } catch (java.io.IOException e) {
            cancelled = true;
        }
        check(cancelled && seen[0] == 1, "a cancel stops the download at the next block");

        // download(): size and hash of the catalog, no file left behind
        java.io.File dir = java.nio.file.Files.createTempDirectory("dl").toFile();
        DictEntry okE = new DictEntry("a", "official", "fre", "F", "p", "https://github.com/a/b.zip", sha(data), data.length, "", false);
        java.io.File dest = new java.io.File(dir, "a.zip");
        DictDownloader.download(u -> resp(200, null, data.length, data), okE, dest, () -> false, (x, y) -> kotlin.Unit.INSTANCE);
        check(dest.exists() && dest.length() == data.length && !new java.io.File(dir, "a.zip.part").exists(), "a file with the right size and hash is kept, the temporary one is gone");
        java.io.File dest2 = new java.io.File(dir, "b.zip");
        DictEntry wrongHash = new DictEntry("b", "official", "fre", "F", "p", "https://github.com/a/b.zip", "1".repeat(64), data.length, "", false);
        boolean mismatch = false;
        try {
            DictDownloader.download(u -> resp(200, null, data.length, data), wrongHash, dest2, () -> false, (x, y) -> kotlin.Unit.INSTANCE);
        } catch (java.io.IOException e) {
            mismatch = true;
        }
        check(mismatch && !dest2.exists() && !new java.io.File(dir, "b.zip.part").exists(), "a file with another SHA-256 is refused and nothing stays");
        DictEntry wrongSize = new DictEntry("c", "official", "fre", "F", "p", "https://github.com/a/b.zip", sha(data), data.length - 10, "", false);
        boolean sizeBad = false;
        try {
            DictDownloader.download(u -> resp(200, null, data.length, data), wrongSize, new java.io.File(dir, "c.zip"), () -> false, (x, y) -> kotlin.Unit.INSTANCE);
        } catch (java.io.IOException e) {
            sizeBad = true;
        }
        check(sizeBad && !new java.io.File(dir, "c.zip").exists(), "a file of another size is refused");
    }

    /** 「문장으로 단어 추가」: a typed sentence is analysed like a bubble (SentenceAnalyzer.analyze): the same cards, keys and ruby. */
    static void sentenceAdd() {
        SentenceAnalysis a = SentenceAnalyzer.analyze("  予定を確認してから、学校に行きます。 ", null);
        eq(a.text, "予定を確認してから、学校に行きます。", "the sentence is trimmed and is the key of its bubble");
        eq(a.item.text, a.text, "the bubble item holds the sentence as its text (the star saves this sentence as the example)");
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (WordCard c : a.cards) keys.add(c.baseForm);
        check(keys.contains("予定") && keys.contains("確認") && keys.contains("学校") && keys.contains("行く"), "the cards are the words with kanji, in their dictionary form: " + keys);
        eq(a.cards.size(), keys.size(), "one card per word");
        check(!Furigana.rubySegments(a.item.words).isEmpty(), "the sentence has ruby segments to draw");
        eq(SentenceAnalyzer.analyze("ありがとう", null).cards.size(), 0, "a sentence of kana only has no word to save");
        eq(SentenceAnalyzer.analyze("   ", null).cards.size(), 0, "an empty sentence has no cards");
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 300; i++) many.append("日本語を勉強します。");
        eq(SentenceAnalyzer.analyze(many.toString(), null).text.length(), SentenceAnalyzer.MAX, "a very long text is cut at the limit");
    }

    static void chatNodes() {
        check(ChatNodes.hasJapanese("漢字") && ChatNodes.hasJapanese("ひらがな") && ChatNodes.hasJapanese("ｶﾀｶﾅ") && ChatNodes.hasJapanese("abc あ"),
                "kanji, hiragana, katakana (also half width) are Japanese");
        check(!ChatNodes.hasJapanese("hello 123") && !ChatNodes.hasJapanese("한국어"), "Latin text and Hangul are not");
        java.util.List<ChatNodes.Node> n = new java.util.ArrayList<>();
        n.add(cn("今日は学校に行きます", null, "com.facebook.react.views.text.ReactTextView", false, true, 40, 300, 900, 360));   // a message
        n.add(cn("taro", null, "android.widget.TextView", false, true, 40, 260, 200, 290));                                                                              // a name: no Japanese
        n.add(cn("明日会いましょう", null, "android.widget.EditText", true, true, 40, 2000, 900, 2100));                                  // the input field: never
        n.add(cn(null, "太郎, 今日は学校に行きます", "android.view.ViewGroup", false, false, 0, 250, 1000, 370));             // a row with children: its text nodes count, not the row
        n.add(cn(null, "明日会いましょう", "android.view.ViewGroup", false, true, 40, 100, 900, 160));                                      // a leaf with only a description: read (above the others)
        n.add(cn(null, "日本のアバター", "android.widget.ImageView", false, true, 0, 0, 40, 40));                                            // an image: not read
        n.add(cn("地図で見る", null, "android.widget.Button", false, true, 0, 500, 300, 560));                                                        // a button with text: its text is read (it is Japanese text on screen)
        n.add(cn("共通の文", null, "android.view.View", false, false, 0, 600, 1000, 800));                                                                // the same text, a parent ...
        n.add(cn("共通の文", null, "android.widget.TextView", false, true, 40, 620, 900, 700));                                                          // ... and its child: the child stays
        n.add(cn("繰り返し", null, "android.widget.TextView", false, true, 40, 900, 900, 940));                                                          // the same message twice in different places: twice
        n.add(cn("繰り返し", null, "android.widget.TextView", false, true, 40, 1000, 900, 1040));
        n.add(cn("空の箱", null, "android.widget.TextView", false, true, 10, 10, 10, 10));                                                                   // empty bounds: not on screen
        java.util.List<ChatNodes.Picked> got = ChatNodes.select(n);
        StringBuilder sb = new StringBuilder();
        for (ChatNodes.Picked pk : got) {
            sb.append(pk.text).append('@').append(pk.top).append(' ');
        }
        eq(sb.toString().trim(), "明日会いましょう@100 今日は学校に行きます@300 地図で見る@500 共通の文@620 繰り返し@900 繰り返し@1000",
                "the messages of the screen from top to bottom: input field, names, images, empty boxes and a parent of the same text are left out");
        String dump = ChatNodes.dump("com.discord", n, 400);
        check(dump.startsWith("package=com.discord nodes=12 message-bodies=0 japanese-messages=6\n") && dump.contains("ReactTextView") && dump.contains("[editable]") && dump.contains("[leaf]"),
                "the diagnostic names the package, the counts and marks input fields and leaves");
        check(ChatNodes.dump("x", n, 3).contains("... 9 more"), "the diagnostic is cut at the line limit");
        eq(ChatNodes.select(new java.util.ArrayList<ChatNodes.Node>()).size(), 0, "an empty screen has no messages");

        // the list of servers and channels: Japanese channel names, but not one message on the screen (docs/DISCORD_PLAN.md)
        java.util.List<ChatNodes.Node> cl = new java.util.ArrayList<>();
        String rv = "androidx.recyclerview.widget.RecyclerView";
        cl.add(new ChatNodes.Node("雑談", "雑談, テキストチャンネル", "android.widget.TextView", false, true, 7, 120, 300, 600, 360, "android.view.ViewGroup", rv));
        cl.add(new ChatNodes.Node("お知らせ", null, "android.widget.TextView", false, true, 7, 120, 380, 600, 440, "android.view.ViewGroup", rv));
        cl.add(new ChatNodes.Node("日本語勉強会", null, "android.widget.TextView", false, true, 6, 120, 120, 600, 180, "android.view.ViewGroup", "android.view.ViewGroup"));  // the name of the server
        cl.add(new ChatNodes.Node("ボイスチャンネル", null, "android.widget.TextView", false, true, 7, 120, 460, 600, 520, "android.view.ViewGroup", rv));
        eq(ChatNodes.select(cl).size(), 4, "without strict the second rule picks every Japanese leaf of a screen with no messages (how it was before)");
        eq(ChatNodes.select(cl, true).size(), 0, "strict (Discord): no message on the screen, so a channel name is not read as one");
        check(ChatNodes.dump("com.discord", cl, 400, true).startsWith("package=com.discord nodes=4 message-bodies=0 japanese-messages=0\n"), "the diagnostic counts what the service reads");

        // X 12.43 (docs/X_PLAN.md): one ComposeView, every container a plain View. A post row: the author (Japanese display name) with the handle and the time
        // on its line, "Translated from Japanese" / "Show original", the body, the counts. The post is read in English (translated): nothing Japanese but the name.
        java.util.List<ChatNodes.Node> x = new java.util.ArrayList<>();
        x.add(new ChatNodes.Node(null, "桜伊", "android.widget.ImageView", false, true, 16, 22, 1577, 148, 1703, "android.view.View", "android.view.View"));          // the avatar: only a description
        x.add(new ChatNodes.Node("桜伊", null, "android.widget.TextView", false, true, 17, 168, 1576, 236, 1630, "android.view.View", "android.view.View"));       // the display name
        x.add(new ChatNodes.Node("@aoyagisutera", null, "android.widget.TextView", false, true, 17, 244, 1583, 508, 1628, "android.view.View", "android.view.View"));
        x.add(new ChatNodes.Node("· 12h", null, "android.widget.TextView", false, true, 17, 516, 1583, 598, 1628, "android.view.View", "android.view.View"));
        x.add(new ChatNodes.Node("Translated from Japanese", null, "android.widget.TextView", false, true, 16, 217, 1647, 624, 1686, "android.view.View", "android.view.View"));
        x.add(new ChatNodes.Node("Show original", null, "android.widget.TextView", false, true, 16, 635, 1604, 860, 1703, "android.view.View", "android.view.View"));
        x.add(new ChatNodes.Node("Today's recap\nI try not to point at the viewpoint with my finger", null, "android.widget.TextView", false, true, 16, 168, 1703, 1048, 1848, "android.view.View", "android.view.View"));
        x.add(new ChatNodes.Node("3.4万", null, "android.widget.TextView", false, true, 18, 597, 1472, 672, 1511, "android.view.View", "android.view.View"));          // a count in a Japanese interface
        x.add(new ChatNodes.Node(null, "動画", "android.view.View", false, true, 17, 168, 1869, 1048, 2340, "android.view.View", "android.view.View"));                  // an image or a video: a description only
        eq(ChatNodes.select(x, false, true).size(), 0, "X: a translated post, the author's name, the handle, the time, the counts and a description are not sentences");
        eq(ChatNodes.select(x).size() >= 3, true, "the general rule (before) did pick the Japanese name, the count and the description");
        // after "Show original" the body is the Japanese original
        x.set(6, new ChatNodes.Node("今日のまとめ\n指で視点を指さないようにしています", null, "android.widget.TextView", false, true, 16, 168, 1703, 1048, 1848, "android.view.View", "android.view.View"));
        x.set(4, new ChatNodes.Node("Translated from Japanese", null, "android.widget.TextView", false, true, 16, 217, 1647, 624, 1686, "android.view.View", "android.view.View"));
        java.util.List<ChatNodes.Picked> xp = ChatNodes.select(x, false, true);
        eq(xp.size(), 1, "X: the original after Show original is read, the name and the rest still are not");
        check(xp.size() == 1 && xp.get(0).text.startsWith("今日のまとめ") && xp.get(0).top == 1703, "X: the body is the sentence, on its own rectangle");
        check(ChatNodes.dump("com.twitter.android", x, 400, false, true).startsWith("package=com.twitter.android nodes=9 message-bodies=0 japanese-messages=1\n"), "the diagnostic counts what the service reads of X");

        // a screen as the diagnostic of Discord 353.11 showed it: rows are RelativeLayouts, the body of a message is a leaf TextView in a RecyclerView in the row
        java.util.List<ChatNodes.Node> d = new java.util.ArrayList<>();
        d.add(new ChatNodes.Node("椰名 凪", "椰名 凪 (channel)", "android.view.View", false, true, 9, 263, 127, 391, 179, "android.view.ViewGroup", "android.view.ViewGroup"));      // the header name: Japanese, not a message
        d.add(new ChatNodes.Node("アイコン罰ゲーム", null, "android.widget.TextView", false, true, 9, 324, 179, 531, 217, "android.view.ViewGroup", "android.view.ViewGroup")); // a status
        d.add(new ChatNodes.Node("椰名 凪, 05/04/2026 5:11 AM", null, "android.widget.RelativeLayout", false, false, 9, 0, 298, 1080, 413, "androidx.recyclerview.widget.RecyclerView", "android.view.ViewGroup")); // the row label
        d.add(new ChatNodes.Node("椰名 凪", null, "android.widget.TextView", false, true, 11, 168, 303, 311, 353, "android.view.ViewGroup", "android.widget.LinearLayout"));   // the author
        d.add(new ChatNodes.Node("sad I couldn't talk to you more", null, "android.widget.TextView", false, true, 11, 168, 353, 1048, 397, "androidx.recyclerview.widget.RecyclerView", "android.widget.RelativeLayout"));
        d.add(new ChatNodes.Node("今日は学校に行きます", null, "android.widget.TextView", false, true, 11, 168, 569, 1048, 613, "androidx.recyclerview.widget.RecyclerView", "android.widget.RelativeLayout"));  // a Japanese message
        d.add(new ChatNodes.Node("Is it possible to understand \"私…\"", null, "android.widget.TextView", false, true, 11, 168, 1656, 1048, 1746, "androidx.recyclerview.widget.RecyclerView", "android.widget.RelativeLayout")); // English with a Japanese quote
        d.add(new ChatNodes.Node("Message @椰名 凪", null, "android.widget.EditText", true, true, 9, 168, 2097, 678, 2181, "android.widget.RelativeLayout", "android.view.ViewGroup"));      // the input field
        java.util.List<ChatNodes.Picked> dp = ChatNodes.select(d);
        StringBuilder ds = new StringBuilder();
        for (ChatNodes.Picked pk : dp) {
            ds.append(pk.text.substring(0, 2)).append('@').append(pk.top).append(' ');
        }
        eq(ds.toString().trim(), "今日@569 Is@1656", "Discord: only the message bodies with Japanese in them; names, status, row labels and the input field are not messages");
        check(ChatNodes.dump("com.discord", d, 400).startsWith("package=com.discord nodes=8 message-bodies=3 japanese-messages=2\n"), "the diagnostic counts the message bodies");
        // only English messages on the screen: the Japanese names must not take their place
        java.util.List<ChatNodes.Node> e = new java.util.ArrayList<>();
        e.add(d.get(0));
        e.add(d.get(3));
        e.add(d.get(4));
        eq(ChatNodes.select(e).size(), 0, "Discord: an English message does not make the Japanese names count");
        // a body of another kind of screen (the parent is not a RecyclerView) is not taken for a message
        check(!new ChatNodes.Node("x", null, "android.widget.TextView", false, true, 1, 0, 0, 10, 10, "android.view.ViewGroup", "android.widget.RelativeLayout").isMessageBody(), "the place in the tree decides");
    }

    // ---------------------------------------------------------------- LANGUAGE: Tr
    static void translation() {
        eq(Tr.translate("단어장", "ko"), "단어장", "Korean stays Korean");
        eq(Tr.translate("단어장", "ja"), "単語帳", "phrase -> Japanese");
        eq(Tr.translate("단어장", "en"), "Word list", "phrase -> English");
        eq(Tr.translate("今日は学校に行きます。", "en"), "今日は学校に行きます。", "Japanese sample sentences are never touched");
        eq(Tr.translate("plans, arrangement, schedule", "ja"), "plans, arrangement, schedule", "English meanings are never touched");
        eq(Tr.translate("  단어장 ", "en"), "  Word list ", "surrounding spaces are kept");
        eq(Tr.translate("퀴즈 (오늘 6장)", "en"), "Quiz (today: 6 cards)", "number rule");
        eq(Tr.translate("퀴즈 (오늘 6장)", "ja"), "クイズ (今日 6枚)", "number rule (ja)");
        eq(Tr.translate("단어 6 · 문장 8 · 예문 9", "en"), "Words 6 · Sentences 8 · Examples 9", "stats line");
        eq(Tr.translate("저장한 단어 12개 ›", "en"), "Saved words: 12 ›", "link with arrow");
        eq(Tr.translate("말풍선 4", "ja"), "吹き出し 4", "tab with count");
        eq(Tr.translate("★2 단어 3", "en"), "★2 Words 3", "starred count");
        eq(Tr.translate("‘日本’ 저장 해제됨", "en"), "‘日本’ removed", "name inside quotes");
        eq(Tr.translate("저장했습니다 · 学校(がっこう)", "ja"), "保存しました · 学校(がっこう)", "name after a bullet");
        eq(Tr.translate("문장 속 형태 持っ(もっ) · 持=も", "en"), "Form in sentence 持っ(もっ) · 持=も", "form line");
        eq(Tr.translate("말풍선 5개 중 4개에서 글자 위치를 받았습니다 · 11/10/26, 3:12 PM", "en"), "Got character positions from 4 of 5 bubbles · 11/10/26, 3:12 PM", "probe result line");
        eq(Tr.translate("1일 뒤", "en"), "In 1 day", "singular");
        eq(Tr.translate("3일 뒤", "en"), "In 3 days", "plural");
        eq(Tr.translate("2개월 뒤", "ja"), "2か月後", "months");
        eq(Tr.translate("저장하지 못했습니다: disk full", "en"), "Could not save: disk full", "error prefix keeps the detail");
        eq(Tr.translate("접근성 서비스: 켜짐", "en"), "Accessibility service: On", "prefix and value both translated");
        eq(Tr.translate("수고하셨습니다!\n\n오늘 복습 7번 · 알았음 6번\n내일 복습 예정 6장 · 아직 안 본 새 카드 0장", "en"),
                "Well done!\n\nReviewed 7× today · Knew it 6×\nDue tomorrow: 6 cards · Unseen new cards: 0", "multi-line text is translated line by line");
        eq(Tr.translate("후리가나가 붙는 말풍선이 화면에 없습니다.\n한자가 있는 말풍선이 보이면 여기에 나타납니다. 한자가 있는데도 말풍선 패널까지 안 보인다면 LINE 업데이트로 말풍선 식별자가 바뀌었을 수 있습니다.", "en"),
                "No bubbles with furigana on screen.\nBubbles with kanji appear here when visible. If kanji are visible but no bubble panel shows either, a LINE update may have changed the bubble identifiers.",
                "several sentences on one line are translated one by one");
        eq(Tr.translate("이 번역은 없는 문구입니다", "en"), "이 번역은 없는 문구입니다", "unknown Korean stays Korean");
        eq(Tr.translate("명사", "ja"), "名詞", "part of speech");
        eq(Tr.translate("English", "ja"), "English", "language names are not translated");
        eq(Tr.translate("한국어", "en"), "한국어", "the Korean language name stays as it is");
        Tr.setLanguage("en");
        eq(Tr.t("닫기"), "Close", "Tr.t uses the current language");
        int v = Tr.version();
        Tr.setLanguage("en");
        eq(Tr.version(), v, "same language does not change the version");
        Tr.setLanguage("ja");
        check(Tr.version() == v + 1, "changing the language bumps the version");
        Tr.setLanguage("ko");
        eq(Tr.t("닫기").toString(), "닫기", "back to Korean");
        // the language that follows from the choice and the language of the phone
        eq(Tr.resolve("auto", "ko"), "ko", "a Korean phone: Korean");
        eq(Tr.resolve("auto", "ja"), "ja", "a Japanese phone: Japanese");
        eq(Tr.resolve("auto", "en"), "en", "an English phone: English");
        eq(Tr.resolve("auto", "fr"), "en", "any other language of the phone: English");
        eq(Tr.resolve(null, null), "en", "no choice and no language: English");
        eq(Tr.resolve("ko", "ja"), "ko", "a chosen language wins over the phone (Korean)");
        eq(Tr.resolve("en", "ko"), "en", "a chosen language wins over the phone (English)");
        eq(Tr.resolve("ja", "fr"), "ja", "a chosen language wins over the phone (Japanese)");
        // the language files are complete: every id of ko.txt has a Japanese and an English text with the same placeholders
        java.util.Map<String, String> ko = LangFile.parse(langFile("ko"));
        java.util.Map<String, String> ja = LangFile.parse(langFile("ja"));
        java.util.Map<String, String> en = LangFile.parse(langFile("en"));
        check(ko.size() > 500, "the language files are loaded: " + ko.size());
        eq(ja.keySet(), ko.keySet(), "ja.txt has the ids of ko.txt");
        eq(en.keySet(), ko.keySet(), "en.txt has the ids of ko.txt");
        int empty = 0;
        int mismatch = 0;
        for (java.util.Map.Entry<String, String> e : ko.entrySet()) {
            for (java.util.Map<String, String> other : java.util.Arrays.asList(ja, en)) {
                String o = other.get(e.getKey());
                if (o == null || o.trim().isEmpty()) {
                    empty++;
                } else if (!new java.util.TreeSet<>(LangFile.placeholders(o)).equals(new java.util.TreeSet<>(LangFile.placeholders(e.getValue())))) {
                    mismatch++;
                }
            }
        }
        eq(empty, 0, "no empty translation");
        eq(mismatch, 0, "every translation has the placeholders of the Korean text");

        // every text the code composes at run time (tools/lang_samples.txt) is translated completely: no Hangul is left
        try {
            java.util.List<String> samples = java.nio.file.Files.readAllLines(java.nio.file.Paths.get(System.getProperty("lang.samples", "tools/lang_samples.txt")),
                    java.nio.charset.StandardCharsets.UTF_8);
            int count = 0;
            StringBuilder left = new StringBuilder();
            for (String line : samples) {
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                String s = line.replace("\\n", "\n");
                count++;
                for (String l : new String[]{"ja", "en"}) {
                    if (java.util.regex.Pattern.compile("[가-힣]").matcher(Tr.translate(s, l)).find()) {
                        left.append(l).append(':').append(line).append(" | ");
                    }
                }
            }
            check(count > 60, "the samples are loaded: " + count);
            eq(left.toString(), "", "composed texts that are not translated completely");
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }

        // the file format
        eq(LangFile.unescape("a\\nb\\s\\\\"), "a\nb \\", "escapes: line break, space, backslash");
        eq(LangFile.escape(" x\ty\n "), "\\sx\\ty\\n\\s", "a space at the ends is written as \\s");
        eq(LangFile.unescape(LangFile.escape("  a = b\\c  ")), "  a = b\\c  ", "escape and unescape are inverse");
        java.util.Map<String, String> small = LangFile.parse("# comment\n\nx.a = one = two\n  x.b=\\sB \r\nbad line\nx.a = again\n");
        eq(small.toString(), "{x.a=again, x.b= B}", "parse: comments, '=' inside the text, spaces, a later line replaces an earlier one");
        eq(LangFile.placeholders("{s}의 {n1}개 {n2}"), java.util.Arrays.asList("s", "n1", "n2"), "placeholders in order");

        // texts by id: placeholders, a missing translation falls back to English and then to Korean, templates may reorder
        final java.util.Map<String, String> files = new java.util.HashMap<>();
        files.put("ko", "a.b = {n}개의 {s}\nonly.ko = 한국어만\nen.only = 영어만 있음\n");
        files.put("ja", "a.b = {s}を{n}個\n");
        files.put("en", "a.b = {n} of {s}\nen.only = English only\n");
        Tr.install(name -> files.get(name));
        eq(Tr.get("a.b", "ja", "n", "3", "s", "りんご"), "りんごを3個", "id with placeholders (ja)");
        eq(Tr.get("a.b", "en", "n", "3", "s", "apples"), "3 of apples", "id with placeholders (en)");
        eq(Tr.get("a.b", "ko", "n", "3", "s", "사과"), "3개의 사과", "id with placeholders (ko)");
        eq(Tr.get("en.only", "ja"), "English only", "no Japanese text: English");
        eq(Tr.get("only.ko", "en"), "한국어만", "no translation at all: Korean");
        eq(Tr.get("no.such.id", "ja"), "no.such.id", "an unknown id is returned as it is");
        eq(Tr.get("a.b", "ja"), "{s}を{n}個", "placeholders stay when no value is given");
        eq(Tr.translate("3개의 사과", "ja"), "사과を3個", "a Korean text with numbers matches its template and the translation reorders it");
        eq(Tr.translate("3개의 사과", "en"), "3 of 사과", "template (en)");
        eq(Tr.translate("한국어만", "en"), "한국어만", "a text without any translation stays Korean");
        eq(Tr.translate("영어만 있음", "ja"), "English only", "a text with an English translation only is shown in English");
        Tr.install(LogicCheck::langFile);
    }

    // ---------------------------------------------------------------- bubble panel styles: colours, storage, character marks
    static void bubbleStyle() {
        eq(ColorSetting.parse("#1B3F8F"), 0xFF1B3F8F, "hex with #");
        eq(ColorSetting.parse("1b3f8f"), 0xFF1B3F8F, "hex without #, lower case");
        check(ColorSetting.parse("#12345") == null && ColorSetting.parse("#GGGGGG") == null && ColorSetting.parse(null) == null && ColorSetting.parse("") == null, "invalid colours are refused");
        eq(ColorSetting.hex(0x80336699), "#336699", "hex() drops the alpha");
        eq(ColorSetting.withAlpha(0xFFFFFF, 85) >>> 24, 217, "85% -> alpha 217");
        eq(ColorSetting.withAlpha(0x123456, 100) >>> 24, 255, "100% -> opaque");
        eq(ColorSetting.withAlpha(0x123456, 0) >>> 24, 0, "0% -> transparent");
        eq(ColorSetting.withAlpha(0x123456, 140) >>> 24, 255, "percent is clamped");
        check(Math.abs(ColorSetting.contrast(0xFF000000, 0xFFFFFFFF) - 21.0) < 0.01, "black on white = 21:1");
        check(ColorSetting.contrast(0xFF777777, 0xFF777777) == 1.0, "same colour = 1:1");
        eq(ColorSetting.check(0xFF1B3F8F, true, 0xFFFFFF, 85), ColorSetting.OK, "default colours are readable");
        eq(ColorSetting.check(0xFFFFFFFF, true, 0xFFFFFF, 85), ColorSetting.LOW_CONTRAST, "white on white warns");
        eq(ColorSetting.check(0xFF000000, false, 0, 85), ColorSetting.NO_BACKGROUND, "no background warns");
        eq(ColorSetting.check(0xFF000000, true, 0xFFFFFF, 20), ColorSetting.NO_BACKGROUND, "an almost transparent background counts as none");
        check(ColorSetting.message(ColorSetting.OK) == null && ColorSetting.message(ColorSetting.LOW_CONTRAST) != null, "messages");

        BubbleStyle d = new BubbleStyle();
        eq(d.mode, BubbleStyle.UNDER, "default mode is the line under the bubble");
        eq(d.readingBg(false) >>> 24, 217, "default reading background is white 85%");
        d.aboveNone = true;
        d.aboveFollow = false;
        eq(d.readingBg(false), 0, "no background");
        check(!d.copy().aboveHasBg(), "no background survives storage");
        BubbleStyle s = new BubbleStyle();
        s.mode = BubbleStyle.COVER;
        s.presetCover(true);
        s.presetAbove(true);
        s.presetUnder(true);
        BubbleStyle back = BubbleStyle.decode(s.encode());
        eq(back.encode(), s.encode(), "style round trip");
        eq(back.coverRt, 0xFF8AB4F8, "dark card preset");
        eq(BubbleStyle.decode("garbage").encode(), new BubbleStyle().encode(), "garbage gives defaults");
        eq(BubbleStyle.decode(null).mode, BubbleStyle.UNDER, "null gives defaults");
        eq(BubbleStyle.decode("9,1,2,3,4,0,5,6,7,8,9,10").mode, BubbleStyle.UNDER, "unknown mode falls back");
        eq(BubbleStyle.decode("0,1,2,3,4,0,5,6,7,5,9,10").coverPercent, 40, "card opacity has a lower limit");
        check(s.coverBgArgb(true) != s.coverBgArgb(false), "received and my cards have their own colours");

        // character marks: 20 px wide characters on one line, taken from the real reading engine
        String text = "明日の予定を確認してください。";
        List<Furigana.Word> ws = Furigana.analyze(text);
        float[][] rects = new float[text.length()][];
        for (int i = 0; i < rects.length; i++) {
            rects[i] = new float[]{100 + i * 20, 400, 120 + i * 20, 420};
        }
        check(CharMarks.usable(rects, text.length()), "all rectangles present");
        List<CharMarks.Mark> marks = CharMarks.build(ws, rects);
        eq(marks.size(), 3, "明日, 予定, 確認 get a reading");
        eq(marks.get(0).reading, "あした", "first reading");
        eq(marks.get(0).left, 100f, "明日 starts at the first character");
        eq(marks.get(0).right, 140f, "明日 covers two characters");
        eq(marks.get(1).left, 160f, "予定 starts after の");
        eq(marks.get(2).reading, "かくにん", "third reading");
        // a word wrapping onto the next line keeps only its first line
        float[][] wrapped = new float[text.length()][];
        for (int i = 0; i < wrapped.length; i++) {
            boolean second = i >= 7; // 確認 = chars 6..7: 確 on the first line, 認 on the second
            wrapped[i] = second ? new float[]{100 + (i - 7) * 20, 430, 120 + (i - 7) * 20, 450} : new float[]{100 + i * 20, 400, 120 + i * 20, 420};
        }
        List<CharMarks.Mark> wm = CharMarks.build(ws, wrapped);
        CharMarks.Mark last = wm.get(wm.size() - 1);
        check(last.reading.equals("かくにん") && last.right - last.left == 20f && last.top == 400f, "a wrapped word gets only the part on its first line");
        // a missing rectangle leaves that word out
        float[][] holes = new float[text.length()][];
        System.arraycopy(rects, 0, holes, 0, rects.length);
        holes[3] = null;
        eq(CharMarks.build(ws, holes).size(), 2, "a word with a missing rectangle is skipped");
        check(!CharMarks.usable(new float[text.length()][], text.length()), "no rectangles at all: not usable");
        check(!CharMarks.usable(null, text.length()), "null: not usable");
        eq(CharMarks.build(ws, null).size(), 0, "no rectangles: no marks");
        float[][] half = new float[text.length()][];
        for (int i = 0; i < text.length() / 2 - 1; i++) {
            half[i] = rects[i];
        }
        check(!CharMarks.usable(half, text.length()), "less than half: not usable");

        // the ghost-label bug: a bubble half cut off by the screen edge must not turn into the line under the bubble
        float[][] cut = new float[text.length()][];
        for (int i = 0; i < 5; i++) {
            cut[i] = rects[i]; // only the first 5 of 15 characters are visible (明日, の, 予定)
        }
        List<CharMarks.Mark> visible = CharMarks.build(ws, cut);
        eq(visible.size(), 2, "a cut-off bubble keeps readings for the words that are fully visible (明日, 予定) and drops 確認");
        hybrid(rects, text);
    }

    // ---------------------------------------------------------------- hybrid: one line = reading above the text, two lines or more = the chosen mode
    static void hybrid(float[][] rects, String text) {
        BubbleStyle k = new BubbleStyle();
        eq(k.kindFor(true, 1), BubbleStyle.UNDER, "hybrid off: always the chosen mode (under the bubble)");
        k.hybrid = true;
        eq(k.kindFor(true, 1), BubbleStyle.ABOVE, "hybrid, one line with positions: the reading above the text");
        eq(k.kindFor(true, 2), BubbleStyle.UNDER, "hybrid, two lines: the chosen mode");
        eq(k.kindFor(true, 5), BubbleStyle.UNDER, "hybrid, many lines: the chosen mode");
        eq(k.kindFor(false, 1), BubbleStyle.UNDER, "hybrid, one line without positions: the chosen mode, never a blank bubble");
        k.mode = BubbleStyle.COVER;
        eq(k.kindFor(true, 1), BubbleStyle.ABOVE, "hybrid with the card mode: one line still gets the reading above the text");
        eq(k.kindFor(true, 3), BubbleStyle.COVER, "hybrid with the card mode: three lines get the card");
        eq(k.kindFor(false, 1), BubbleStyle.COVER, "no positions: the card");
        k.hybrid = false;
        eq(k.kindFor(true, 1), BubbleStyle.COVER, "hybrid off with the card mode");
        // hybrid off: 글자 위 표시 is a mode of its own again, as before the hybrid
        BubbleStyle m = new BubbleStyle();
        m.mode = BubbleStyle.ABOVE;
        eq(m.kindFor(true, 1), BubbleStyle.ABOVE, "mode ABOVE, positions available: readings above the words");
        eq(m.kindFor(true, 3), BubbleStyle.ABOVE, "mode ABOVE does not look at the number of lines");
        eq(m.kindFor(false, 1), BubbleStyle.NONE, "mode ABOVE, no positions: nothing is drawn, not the line under the bubble");
        m.aboveFallback = true;
        eq(m.kindFor(false, 1), BubbleStyle.UNDER, "mode ABOVE, no positions, fallback on: the line under the bubble");
        check(BubbleStyle.decode(m.encode()).aboveFallback && BubbleStyle.decode(m.encode()).mode == BubbleStyle.ABOVE, "mode ABOVE and its fallback survive storage");
        m.aboveFollow = true;
        eq(m.readingInk(), m.aboveInk, "mode ABOVE always uses its own colours (following is only for the hybrid)");
        m.setHybrid(true);
        check(m.hybrid && m.mode == BubbleStyle.UNDER && !m.aboveFollow, "turning the hybrid on while the mode is ABOVE: the under-line becomes the mode, the colours stay its own");
        BubbleStyle fixed = BubbleStyle.decode("1,1,2,3,4,0,5,6,7,100,9,10,0,1,1,1,60");
        check(fixed.hybrid && fixed.mode == BubbleStyle.UNDER, "a stored hybrid style never has the mode ABOVE");

        // the colours of the reading follow the panel mode
        BubbleStyle c = new BubbleStyle();
        c.hybrid = true;
        check(c.aboveFollow, "the reading follows the panel mode by default");
        eq(c.readingInk(), c.underInk, "under mode: the reading has the colour of the line under the bubble");
        eq(c.readingBg(false), c.underBg | 0xFF000000, "under mode: and its background");
        c.mode = BubbleStyle.COVER;
        c.coverRt = 0xFF123456;
        eq(c.readingInk(), 0xFF123456, "card mode: the reading has the reading colour of the card");
        check(c.readingBg(true) != c.readingBg(false), "card mode: received and my bubbles keep their own background");
        eq(c.readingBg(true), c.coverBgArgb(true), "card mode: my bubble background");
        c.aboveFollow = false;
        c.aboveInk = 0xFF00FF00;
        eq(c.readingInk(), 0xFF00FF00, "not following: its own colour");
        c.aboveNone = true;
        eq(c.readingBg(false), 0, "not following: no background");

        // storage: 17 fields; a style from before the hybrid (the reading above the text was a mode) becomes the hybrid
        BubbleStyle h = new BubbleStyle();
        h.hybrid = true;
        h.aboveFollow = false;
        h.aboveFit = false;
        h.aboveFitMin = 45;
        h.mode = BubbleStyle.COVER;
        BubbleStyle back = BubbleStyle.decode(h.encode());
        check(back.hybrid && !back.aboveFollow && !back.aboveFit && back.aboveFitMin == 45 && back.mode == BubbleStyle.COVER, "hybrid fields survive storage");
        eq(h.encode().split(",").length, 17, "17 fields");
        BubbleStyle old = BubbleStyle.decode("1,-2,-3,-4,-5,0,85,-6,-7,100,-8,-9,1");
        check(old.mode == BubbleStyle.ABOVE && !old.hybrid && old.aboveFallback, "the old 글자 위 표시 mode stays a mode, hybrid off, with its fallback option");
        eq(old.aboveInk, -4, "and keeps the reading colour it had");
        BubbleStyle oldUnder = BubbleStyle.decode("0,-2,-3,-4,-5,0,85,-6,-7,100,-8,-9");
        check(oldUnder.mode == BubbleStyle.UNDER && !oldUnder.hybrid && !oldUnder.aboveFallback, "the old under mode stays as it was, hybrid off");
        check(BubbleStyle.decode("2,1,2,3,4,0,5,6,7,100,9,10,0").mode == BubbleStyle.COVER, "the old card mode stays");
        eq(BubbleStyle.decode("0,1,2,3,4,0,5,6,7,100,9,10,0,1,1,1,5").aboveFitMin, 40, "the smallest size has a lower limit");
        check(!new BubbleStyle().hybrid, "the hybrid is off by default");

        // number of lines from the character rectangles
        eq(CharMarks.lineCount(rects, text.length()), 1, "one line of characters");
        float[][] two = new float[text.length()][];
        for (int i = 0; i < two.length; i++) {
            two[i] = i < 8 ? new float[]{100 + i * 20, 400, 120 + i * 20, 420} : new float[]{100 + (i - 8) * 20, 430, 120 + (i - 8) * 20, 450};
        }
        eq(CharMarks.lineCount(two, text.length()), 2, "two lines");
        float[][] slight = new float[text.length()][];
        for (int i = 0; i < slight.length; i++) {
            float j = (i % 2) * 4f; // kanji and kana boxes differ by a few pixels: still one line
            slight[i] = new float[]{100 + i * 20, 400 + j, 120 + i * 20, 420 + j};
        }
        eq(CharMarks.lineCount(slight, text.length()), 1, "small differences in height stay one line");
        float[][] holes = new float[text.length()][];
        System.arraycopy(two, 8, holes, 8, text.length() - 8);
        eq(CharMarks.lineCount(holes, text.length()), 1, "characters without a rectangle are ignored (only the visible line counts)");
        eq(CharMarks.lineCount(null, 5), 1, "no rectangles: counted as one line");

        // fitting: neighbours on a line may not overlap
        List<CharMarks.Mark> ms = new ArrayList<>();
        ms.add(new CharMarks.Mark(100, 400, 140, 420, "にっぽん")); // centre 120
        ms.add(new CharMarks.Mark(140, 400, 180, 420, "ほうそう")); // centre 160
        ms.add(new CharMarks.Mark(180, 400, 220, 420, "きょうかい")); // centre 200
        float[] k1 = ReadingFit.scales(ms, new float[]{44, 44, 54}, 4f, 1f, 0.6f);
        // pair 1: room = 40 - 1 - 4 = 35, need = (40 + 40) / 2 = 40 -> 0.875; pair 2: room 35, need (40 + 50) / 2 = 45 -> 0.778
        check(Math.abs(k1[0] - 0.875f) < 0.001f, "the first reading takes the factor of its tighter... neighbour (0.875)");
        check(Math.abs(k1[1] - 0.7777778f) < 0.001f && Math.abs(k1[2] - 0.7777778f) < 0.001f, "a reading between two tight neighbours takes the smaller factor");
        float[] k2 = ReadingFit.scales(ms, new float[]{44, 44, 54}, 4f, 1f, 0.85f);
        check(k2[1] == 0.85f && k2[2] == 0.85f, "never below the smallest size");
        List<CharMarks.Mark> far = new ArrayList<>();
        far.add(new CharMarks.Mark(100, 400, 140, 420, "にほん"));
        far.add(new CharMarks.Mark(300, 400, 340, 420, "ほうそう"));
        float[] k3 = ReadingFit.scales(far, new float[]{30, 40}, 4f, 1f, 0.6f);
        check(k3[0] == 1f && k3[1] == 1f, "readings that do not overlap stay at full size");
        List<CharMarks.Mark> lines = new ArrayList<>();
        lines.add(new CharMarks.Mark(100, 400, 140, 420, "にっぽん"));
        lines.add(new CharMarks.Mark(110, 440, 150, 460, "ほうそう")); // below: another line, never a neighbour
        float[] k4 = ReadingFit.scales(lines, new float[]{44, 44}, 4f, 1f, 0.6f);
        check(k4[0] == 1f && k4[1] == 1f, "readings on different lines do not squeeze each other");
        // after fitting no neighbours overlap (unless the smallest size stops it)
        float[] w = {44, 44, 54};
        float[] kk = ReadingFit.scales(ms, w, 4f, 1f, 0.3f);
        for (int i = 0; i + 1 < ms.size(); i++) {
            float half = ((w[i] - 4) * kk[i] + 4) / 2f + ((w[i + 1] - 4) * kk[i + 1] + 4) / 2f;
            float dist = (ms.get(i + 1).left + ms.get(i + 1).right) / 2f - (ms.get(i).left + ms.get(i).right) / 2f;
            check(half <= dist - 1f + 0.01f, "after fitting, the readings " + i + " and " + (i + 1) + " do not overlap");
        }
    }

    // ---------------------------------------------------------------- database compatibility: old schemas, newer files, importing (docs/PLAN.md 4.13)
    static final String V1_SENTENCE = "CREATE TABLE sentence(id INTEGER PRIMARY KEY, text TEXT NOT NULL UNIQUE, ruby TEXT NOT NULL, created_at INTEGER NOT NULL)";
    static final String V1_VOCAB = "CREATE TABLE vocab(id INTEGER PRIMARY KEY, base_form TEXT NOT NULL, reading TEXT NOT NULL, meaning_en TEXT NOT NULL,"
            + " pos TEXT, jmdict_id INTEGER, created_at INTEGER NOT NULL, UNIQUE(base_form, reading))";
    static final String V1_EXAMPLE = "CREATE TABLE example(sentence_id INTEGER NOT NULL REFERENCES sentence(id) ON DELETE CASCADE,"
            + " vocab_id INTEGER NOT NULL REFERENCES vocab(id) ON DELETE CASCADE, surface TEXT NOT NULL, surface_reading TEXT NOT NULL,"
            + " kanji_parts TEXT, created_at INTEGER NOT NULL, PRIMARY KEY(sentence_id, vocab_id))";

    /** A database exactly as the app of schema version 1 (0.2.x) left it: school (2 examples) and plans (1 example). */
    static JdbcSqlDb fixtureV1() {
        JdbcSqlDb d = JdbcSqlDb.open("jdbc:sqlite::memory:", true);
        d.exec(V1_SENTENCE);
        d.exec(V1_VOCAB);
        d.exec(V1_EXAMPLE);
        d.exec("INSERT INTO sentence VALUES(1, '今日は学校に行きます。', '[[\"今日\",\"きょう\"],[\"は\",\"\"],[\"学校\",\"がっこう\"],[\"に行きます。\",\"\"]]', 100)");
        d.exec("INSERT INTO sentence VALUES(2, '明日の学校は休みです', '[[\"明日\",\"あした\"],[\"の\",\"\"],[\"学校\",\"がっこう\"],[\"は\",\"\"],[\"休\",\"やす\"],[\"みです\",\"\"]]', 200)");
        d.exec("INSERT INTO sentence VALUES(3, '予定を確認', '[[\"予定\",\"よてい\"],[\"を\",\"\"],[\"確認\",\"かくにん\"]]', 300)");
        d.exec("INSERT INTO vocab VALUES(1, '学校', 'がっこう', 'school', '명사', 1, 100)");
        d.exec("INSERT INTO vocab VALUES(2, '予定', 'よてい', 'plans', '명사', NULL, 300)");
        d.exec("INSERT INTO example VALUES(1, 1, '学校', 'がっこう', '学=がっ 校=こう', 100)");
        d.exec("INSERT INTO example VALUES(2, 1, '学校', 'がっこう', '学=がっ 校=こう', 200)");
        d.exec("INSERT INTO example VALUES(3, 2, '予定', 'よてい', '予=よ 定=てい', 300)");
        d.exec("PRAGMA user_version = 1");
        return d;
    }

    /** Version 2 adds example.surface_start. */
    static JdbcSqlDb fixtureV2() {
        JdbcSqlDb d = fixtureV1();
        d.exec("ALTER TABLE example ADD COLUMN surface_start INTEGER");
        d.exec("UPDATE example SET surface_start=3 WHERE sentence_id=2");
        d.exec("PRAGMA user_version = 2");
        return d;
    }

    static Object review(SavedStore s, long vocabId, int column) {
        for (Scheduler.Card c : s.reviews()) {
            if (c.vocabId == vocabId) {
                return column == 0 ? (Object) c.state.reps : column == 1 ? (Object) c.state.box : (Object) c.state.lastDay;
            }
        }
        return null;
    }

    static void dbCompat() {
        eq(SavedStore.backupName(2), "saved-v2.db", "backup file name");
        eq(SavedStore.VERSION, 4, "current schema version");

        // version 1 file -> empty current database
        SavedStore s = store(JdbcSqlDb.open("jdbc:sqlite::memory:", true));
        SavedStore.ImportResult r1 = s.importFrom(fixtureV1());
        eq(r1.sourceVersion, 1, "source version is read from the file");
        eq(r1.vocabAdded + "/" + r1.vocabKnown + "/" + r1.sentencesAdded + "/" + r1.examplesAdded, "2/0/3/3", "v1: 2 words, 3 sentences, 3 examples arrive");
        eq(s.counts()[0] + "," + s.counts()[1] + "," + s.counts()[2], "2,3,3", "the current database holds them");
        List<SavedStore.Example> ex = s.examples(s.list("学校", false).get(0).id);
        eq(ex.size(), 2, "both examples of 学校");
        eq(ex.get(0).surfaceStart, -1, "a v1 example has no stored position");
        eq(s.reviews().size(), 2, "every imported word is a new quiz card");
        check(Scheduler.isNew(s.reviews().get(0).state), "imported v1 words start as new cards");

        // importing the same file again changes nothing
        SavedStore.ImportResult again = s.importFrom(fixtureV1());
        eq(again.vocabAdded + again.sentencesAdded + again.examplesAdded, 0, "a second import adds nothing");
        eq(s.counts()[0] + "," + s.counts()[1] + "," + s.counts()[2], "2,3,3", "and the counts stay the same");

        // version 2 file: positions fill in where the current database had none
        SavedStore.ImportResult r2 = s.importFrom(fixtureV2());
        eq(r2.sourceVersion, 2, "v2 file");
        boolean got = false;
        for (SavedStore.Example e : s.examples(s.list("学校", false).get(0).id)) {
            got |= e.surfaceStart == 3;
        }
        check(got, "the stored position of a v2 example is filled in");
        eq(s.counts()[2], 3, "no duplicate examples");

        // version 3 file with quiz progress
        JdbcSqlDb v3 = JdbcSqlDb.open("jdbc:sqlite::memory:", true);
        SavedStore src = store(v3);
        long[] a = saveAt(src, "明日の予定を確認してください。", "予定", 3, 500);
        long[] b = saveAt(src, "今日は学校に行きます。", "学校", 3, 600);
        Scheduler.State good = Scheduler.grade(new Scheduler.State(), Scheduler.GOOD, 20000);
        src.saveReview(a[1], good, 20000, Scheduler.GOOD);
        good = Scheduler.grade(good, Scheduler.GOOD, 20001);
        src.saveReview(a[1], good, 20001, Scheduler.GOOD); // 予定: 2 reviews there
        SavedStore dest = store(JdbcSqlDb.open("jdbc:sqlite::memory:", true));
        long[] dp = saveAt(dest, "明日の予定を確認してください。", "予定", 3, 100);
        SavedStore.ImportResult r3 = dest.importFrom(v3);
        eq(r3.sourceVersion, 4, "a store made now is a v4 file");
        eq(r3.vocabKnown, 1, "予定 already exists here (same dictionary form and reading)");
        eq(r3.vocabAdded, 1, "学校 is new");
        eq(r3.reviewsTaken, 1, "progress of 予定 comes over because it was reviewed more there");
        eq(review(dest, dp[1], 0), 2, "reps taken from the file");
        eq(dest.reviewedOn(20000)[0], 1, "its log came over too (day 20000)");
        eq(dest.reviewedOn(20001)[0], 1, "and day 20001");
        dest.importFrom(v3);
        eq(dest.reviewedOn(20000)[0], 1, "importing again does not duplicate the log");

        // progress here that is further along is kept
        SavedStore ahead = store(JdbcSqlDb.open("jdbc:sqlite::memory:", true));
        long[] ap = saveAt(ahead, "明日の予定を確認してください。", "予定", 3, 100);
        Scheduler.State far = new Scheduler.State();
        for (int i = 0; i < 5; i++) {
            far = Scheduler.grade(far, Scheduler.GOOD, 20010 + i);
            ahead.saveReview(ap[1], far, 20010 + i, Scheduler.GOOD);
        }
        SavedStore.ImportResult r4 = ahead.importFrom(v3);
        eq(r4.reviewsTaken, 0, "progress that is further along here is kept");
        eq(review(ahead, ap[1], 0), 5, "reps unchanged");

        // a meaning missing here is taken from the file
        SavedStore blank = store(JdbcSqlDb.open("jdbc:sqlite::memory:", true));
        blank.save("予定を確認", "[[\"予定\",\"よてい\"],[\"を\",\"\"],[\"確認\",\"かくにん\"]]", "予定", "よてい", "(뜻 없음)", "", 0, "予定", "よてい", "", 100);
        blank.importFrom(fixtureV1());
        eq(blank.list("予定", false).get(0).meaning, "plans", "a missing meaning is filled from the file");

        // a newer file is refused, everywhere
        JdbcSqlDb newer = fixtureV1();
        newer.exec("PRAGMA user_version = 99");
        boolean refused = false;
        try {
            store(JdbcSqlDb.open("jdbc:sqlite::memory:", true)).importFrom(newer);
        } catch (SavedStore.TooNewException e) {
            refused = e.found == 99 && e.getMessage().contains("v99");
        }
        check(refused, "importing a file from a newer app is refused with its version");
        boolean opened = true;
        try {
            new SavedStore(newer);
        } catch (SavedStore.TooNewException e) {
            opened = false;
        }
        check(!opened, "an older app refuses to open a newer database");
        eq(SavedStore.num(newer.query("PRAGMA user_version").get(0)[0]), 99L, "and leaves it untouched");

        // not a Yomerune database
        boolean notOurs = false;
        try {
            store(JdbcSqlDb.open("jdbc:sqlite::memory:", true)).importFrom(JdbcSqlDb.open("jdbc:sqlite::memory:", true));
        } catch (IllegalArgumentException e) {
            notOurs = true;
        }
        check(notOurs, "a database without our tables is refused");
        eq(Tr.translate(new SavedStore.TooNewException(4).getMessage(), "en"),
                "This database was created by a newer version of the app (database v4). Update the app to the latest version.", "the refusal is translated");
    }

    // ---------------------------------------------------------------- 단어장 settings (deck options), one example per star, cards reviewed today
    static void deckSettings() {
        final int D = 20000; // a day number
        DeckOptions d = new DeckOptions();
        check(d.newPerDay == 10 && d.maxReviews == 0 && d.cap == 0 && d.retryGap == 3 && d.newOrder == DeckOptions.NEW_SAVED
                && d.reviewOrder == DeckOptions.REVIEW_DUE && d.dayStart == 4, "defaults: 10 new, no review limit, no limit per session, retry gap 3, saved/due order, day starts at 4");
        d.newPerDay = 25;
        d.maxReviews = 100;
        d.cap = 60;
        d.retryGap = 5;
        d.newOrder = DeckOptions.NEW_RANDOM;
        d.reviewOrder = DeckOptions.REVIEW_RANDOM;
        d.dayStart = 0;
        eq(DeckOptions.decode(d.encode()).encode(), d.encode(), "deck options round trip");
        {
            DeckOptions x = new DeckOptions();
            check(x.dayStartMin == 0 && !x.ampm && x.detail, "extras default: minute 0, 24 hours, detailed labels");
            x.dayStartMin = 45; x.ampm = true; x.detail = false;
            DeckOptions y = x.copy();
            check(y.dayStartMin == 45 && y.ampm && !y.detail, "copy keeps the extras");
            eq(y.encode(), x.encode(), "the seven old fields stay as an older version reads them");
            DeckOptions z = new DeckOptions(); z.applyExtra("99,1,0");
            check(z.dayStartMin == 59 && z.ampm && !z.detail, "the minute is brought into 0-59");
            z.applyExtra("garbage");
            check(z.dayStartMin == 59, "unreadable extras change nothing");
        }
        {
            DeckOptions old = DeckOptions.decode("10,0,30,3,0,0,4");   // written by 0.7.0 or older: seven fields, no extras
            old.applyExtra(null);
            check(old.dayStart == 4 && old.dayStartMin == 0 && !old.ampm && old.detail, "an older settings string keeps the extras at their defaults");
            check(DeckOptions.decode("10,0,30,3,0,0,23").dayStart == 23, "the hour goes up to 23 now");
            DeckOptions w = DeckOptions.decode("10,0,30,3,0,0,16"); w.applyExtra("30,1,1");
            check(w.dayStart == 16 && w.dayStartMin == 30 && w.ampm && w.detail, "hour, minute and AM/PM come together");
            eq(w.encodeExtra(), "30,1,1,90,36500,1", "the extras round trip (with the FSRS settings at their defaults)");
            DeckOptions f6 = DeckOptions.decode("10,0,30,3,0,0,16"); f6.applyExtra("0,0,1,85,365,0");
            check(f6.retention == 85 && f6.maxInterval == 365 && !f6.fuzz, "the FSRS extras are read");
            eq(f6.copy().encodeExtra(), "0,0,1,85,365,0", "and copied");
            DeckOptions f9 = DeckOptions.decode("10,0,30,3,0,0,16"); f9.applyExtra("0,0,1,12,0,1");
            check(f9.retention == 70 && f9.maxInterval == 1, "out of range numbers are brought into range");
            DeckOptions f3 = DeckOptions.decode("10,0,30,3,0,0,16"); f3.applyExtra("15,0,0");
            check(f3.retention == 90 && f3.maxInterval == 36500 && f3.fuzz && f3.dayStartMin == 15, "extras of the version before FSRS (three numbers) keep the FSRS defaults");
            eq(Scheduler.today(0L, java.util.TimeZone.getTimeZone("UTC"), w.dayStart, w.dayStartMin), -1, "00:00 UTC is still yesterday when the day starts at 16:30");
            eq(Scheduler.today(16 * 3600000L + 30 * 60000L, java.util.TimeZone.getTimeZone("UTC"), w.dayStart, w.dayStartMin), 0, "16:30 UTC starts the new day");
        }
        eq(DeckOptions.decode("garbage").encode(), new DeckOptions().encode(), "garbage gives the defaults");
        eq(DeckOptions.decode("999,99999,1,99,0,0,23").encode(), "200,1000,1,10,0,0,23", "every number is brought into its range");
        eq(DeckOptions.stepped(10, 1, DeckOptions.R_NEW), 15, "new cards step by 5");
        eq(DeckOptions.stepped(0, -1, DeckOptions.R_NEW), 0, "not below the minimum");
        eq(DeckOptions.stepped(1000, 1, DeckOptions.R_REVIEWS), 1000, "not above the maximum");
        eq(DeckOptions.stepped(5, -1, DeckOptions.R_CAP), 0, "one step down from 5 is 0: no limit");
        eq(DeckOptions.stepped(0, -1, DeckOptions.R_CAP), 0, "not below 0");
        eq(DeckOptions.stepped(0, 1, DeckOptions.R_CAP), 5, "one step up from no limit is a limit of 5");

        // where the new cards stand among the reviews (DeckOptions.newPlace)
        {
            java.util.List<Scheduler.Card> rv = new java.util.ArrayList<>(), nw = new java.util.ArrayList<>();
            for (int i = 1; i <= 40; i++) rv.add(new Scheduler.Card(i, new Scheduler.State()));
            for (int i = 101; i <= 110; i++) nw.add(new Scheduler.Card(i, new Scheduler.State()));
            java.util.List<Scheduler.Card> after = Scheduler.place(rv, nw, DeckOptions.NEW_AFTER), before = Scheduler.place(rv, nw, DeckOptions.NEW_BEFORE);
            java.util.List<Scheduler.Card> mixed = Scheduler.place(rv, nw, DeckOptions.NEW_MIXED);
            eq(after.get(40).vocabId, 101L, "after: the first new card follows the 40 reviews");
            eq(before.get(0).vocabId, 101L, "before: the new cards come first");
            eq(before.get(10).vocabId, 1L, "and then the reviews");
            eq(mixed.size(), 50, "mixed: nothing lost");
            int firstNew = -1, lastNew = -1;
            StringBuilder ro = new StringBuilder(), no = new StringBuilder();
            for (int k = 0; k < mixed.size(); k++) {
                long id = mixed.get(k).vocabId;
                if (id > 100) { if (firstNew < 0) firstNew = k; lastNew = k; no.append(id).append(' '); } else ro.append(id).append(' ');
            }
            eq(firstNew, 2, "mixed: the first new card is the 3rd card");
            eq(lastNew, 47, "mixed: the last new card is the 48th");
            StringBuilder want = new StringBuilder();
            for (int i = 1; i <= 40; i++) want.append(i).append(' ');
            eq(ro.toString(), want.toString(), "mixed: the reviews keep their order");
            eq(no.toString(), "101 102 103 104 105 106 107 108 109 110 ", "mixed: the new cards keep their order");
            eq(Scheduler.place(rv.subList(0, 0), nw, DeckOptions.NEW_MIXED).size(), 10, "no reviews: only the new cards");
            DeckOptions po = new DeckOptions();
            eq(po.newPlace, DeckOptions.NEW_AFTER, "the default: after the reviews, as before");
            po.newPlace = DeckOptions.NEW_MIXED;
            eq(po.copy().newPlace, DeckOptions.NEW_MIXED, "a copy keeps it");
            // the queue of the day follows it: 6 reviews due and 2 new cards
            java.util.List<Scheduler.Card> day2 = new java.util.ArrayList<>();
            for (int i = 1; i <= 6; i++) { Scheduler.State ds = new Scheduler.State(); ds.reps = 3; ds.dueDay = D - 1; day2.add(new Scheduler.Card(i, ds)); }
            for (int i = 201; i <= 202; i++) day2.add(new Scheduler.Card(i, new Scheduler.State()));
            DeckOptions qp = new DeckOptions();
            eq(Scheduler.queue(day2, D, qp, 0, 0, 0).get(6).vocabId, 201L, "the queue: new cards after the reviews by default");
            qp.newPlace = DeckOptions.NEW_BEFORE;
            eq(Scheduler.queue(day2, D, qp, 0, 0, 0).get(0).vocabId, 201L, "the queue: new cards first when asked");
            qp.newPlace = DeckOptions.NEW_MIXED;
            StringBuilder qs = new StringBuilder();
            for (Scheduler.Card c : Scheduler.queue(day2, D, qp, 0, 0, 0)) qs.append(c.vocabId).append(' ');
            eq(qs.toString(), "1 2 201 3 4 5 202 6 ", "the queue: new cards between the reviews when asked");
        }

        // a study day starts at the chosen hour
        java.util.TimeZone kst = java.util.TimeZone.getTimeZone("Asia/Seoul");
        long nov11 = java.time.LocalDate.of(2026, 11, 11).toEpochDay();
        long at0330 = java.time.ZonedDateTime.of(2026, 11, 11, 3, 30, 0, 0, java.time.ZoneId.of("Asia/Seoul")).toInstant().toEpochMilli();
        long at0400 = java.time.ZonedDateTime.of(2026, 11, 11, 4, 0, 0, 0, java.time.ZoneId.of("Asia/Seoul")).toInstant().toEpochMilli();
        eq((long) Scheduler.today(at0330, kst, 4), nov11 - 1, "03:30 with the day starting at 4 is still yesterday");
        eq((long) Scheduler.today(at0400, kst, 4), nov11, "04:00 starts the new day");
        eq((long) Scheduler.today(at0330, kst, 0), nov11, "a day starting at midnight");
        eq((long) Scheduler.today(at0330, kst), nov11, "the two-argument form is midnight");

        // the queue with options
        List<Scheduler.Card> all = new ArrayList<>();
        all.add(card(2, 1, D - 1, 2));
        all.add(card(3, 3, D, 4));
        all.add(card(4, 0, D - 3, 1));
        for (int i = 10; i < 25; i++) {
            all.add(card(i, 0, 0, 0));
        }
        DeckOptions o = new DeckOptions();
        eq(Scheduler.queue(all, D, o, 0, 0, 0).size(), 13, "3 due + 10 new with the defaults");
        o.maxReviews = 2;
        eq(ids(Scheduler.queue(all, D, o, 0, 0, 0).subList(0, 2)), "4 2", "at most 2 reviews, the most overdue first");
        eq(Scheduler.queue(all, D, o, 0, 0, 0).size(), 12, "2 reviews + 10 new");
        eq(Scheduler.queue(all, D, o, 0, 0, 1).size(), 11, "one review already done today: 1 review + 10 new");
        eq(Scheduler.queue(all, D, o, 0, 0, 5).size(), 10, "the review allowance is used up: only new cards");
        o.maxReviews = 0;
        o.newPerDay = 3;
        o.cap = 5;
        eq(Scheduler.queue(all, D, o, 0, 0, 0).size(), 5, "the session cap of the options");
        eq(Scheduler.queue(all, D, o, 10, 0, 0).size(), 15, "\"more\" adds 10 new cards and 10 to the cap: 3 due + 13 new = 16, cut at 5 + 10 = 15");

        // many reviews due: the new cards keep a third of the session (the quiz counter said 0 new while enough reviews were due to fill it)
        java.util.List<Scheduler.Card> big = new java.util.ArrayList<>();
        for (int i = 1; i <= 100; i++) {
            Scheduler.State dueState = new Scheduler.State();
            dueState.reps = 3;
            dueState.dueDay = D - 1;
            big.add(new Scheduler.Card(i, dueState));
        }
        for (int i = 101; i <= 115; i++) big.add(new Scheduler.Card(i, new Scheduler.State()));
        DeckOptions bo = new DeckOptions();           // 10 new cards a day, a limit of 30 cards a session that is set
        bo.cap = 30;
        java.util.List<Scheduler.Card> bq = Scheduler.queue(big, D, bo, 0, 0, 0);
        eq(bq.size(), 30, "the session is full");
        int newIn = 0;
        for (Scheduler.Card c : bq) if (c.vocabId > 100) newIn++;
        eq(newIn, 10, "100 reviews due and 10 new cards allowed: the 10 new cards are in the session (a third of 30)");
        eq(ids(bq.subList(0, 2)), "1 2", "the reviews are the oldest ones, first");
        Scheduler.Session bs = new Scheduler.Session(bq);
        eq(bs.remainingNew(), 10, "the counter says 10 new");
        eq(bs.remainingReview(), 20, "and 20 reviews");
        bo.newPerDay = 20;
        eq(newOf(Scheduler.queue(big, D, bo, 0, 0, 0)), 10, "20 new cards allowed: a third of the session is for them, no more");
        bo.newPerDay = 10;
        eq(newOf(Scheduler.queue(big, D, bo, 0, 7, 0)), 3, "7 of the 10 new cards were done today: 3 are left for the session");
        eq(newOf(Scheduler.queue(big, D, bo, 0, 10, 0)), 0, "the allowance is used up: only reviews");
        eq(Scheduler.queue(big, D, bo, 0, 10, 0).size(), 30, "and they fill the session");
        bo.newPerDay = 0;
        eq(newOf(Scheduler.queue(big, D, bo, 0, 0, 0)), 0, "0 new cards a day: none");
        bo.newPerDay = 10;
        bo.cap = 2;
        eq(newOf(Scheduler.queue(big, D, bo, 0, 0, 0)), 0, "a session of 2 cards is for reviews");
        bo.cap = 30;
        java.util.List<Scheduler.Card> few = new java.util.ArrayList<>(big.subList(0, 100));
        few.add(big.get(100));
        few.add(big.get(101));
        eq(newOf(Scheduler.queue(few, D, bo, 0, 0, 0)), 2, "2 new cards only: both are in, the reviews fill the rest");
        eq(Scheduler.queue(few, D, bo, 0, 0, 0).size(), 30, "30 cards");
        eq(Scheduler.queue(big.subList(0, 100), D, bo, 0, 0, 0).size(), 30, "without new cards 30 reviews");
        // what is left for today beyond one session (the end of the quiz, the quiz button, the home)
        bo.newPerDay = 10;
        bo.cap = 30;
        bo.maxReviews = 0;
        eq(Scheduler.leftToday(big, D, bo, 0, 0, 0), 110, "100 reviews due and 10 new cards allowed: 110 are left for today, though one session holds 30");
        eq(Scheduler.leftToday(big, D, bo, 0, 10, 0), 100, "the 10 new cards of the day are done: the 100 reviews are left");
        bo.maxReviews = 60;
        eq(Scheduler.leftToday(big, D, bo, 0, 10, 20), 40, "a limit of 60 reviews a day with 20 done: 40 are left");
        bo.maxReviews = 0;
        eq(Scheduler.leftToday(big, D, bo, 10, 10, 0), 110, "10 more new cards asked for: they are left again");
        java.util.Set<Long> leftOut = new java.util.HashSet<>();
        leftOut.add(1L);
        eq(Scheduler.leftToday(big, D, bo, 0, 0, 0, leftOut), 109, "a card that is left out of the quiz is not counted");
        eq(Scheduler.leftToday(java.util.Collections.<Scheduler.Card>emptyList(), D, bo, 0, 0, 0), 0, "nothing saved: nothing is left");
        eq(Scheduler.leftToday(big.subList(0, 20), D, bo, 0, 0, 0), 20, "fewer reviews than a session: all are left");
        // ---- a session is all that is left for today (0.19.7): the app uses a cap of 0 = no cut
        {
            List<Scheduler.Card> day = new ArrayList<>();
            for (int i = 1; i <= 40; i++) {
                day.add(card(i, 2, D - 1, 3)); // 40 reviews that are due
            }
            for (int i = 101; i <= 125; i++) {
                day.add(card(i, 0, 0, 0)); // 25 new cards
            }
            DeckOptions un = new DeckOptions();
            eq(un.cap, 0, "the default of the session size is no limit");
            eq(Scheduler.queue(day, D, un, 0, 0, 0).size(), 50, "no cut: the 40 reviews and the 10 new cards of the day come in one session");
            eq(Scheduler.leftToday(day, D, un, 0, 0, 0), 50, "and the number that is left is the same number");
            eq(Scheduler.queue(day, D, un, 0, 0, 0).size(), Scheduler.leftToday(day, D, un, 0, 0, 0), "the session is as big as what is left: there is no second part");
            DeckOptions old = new DeckOptions();
            old.cap = 30; // a limit that is set
            eq(Scheduler.queue(day, D, old, 0, 0, 0).size(), 30, "a limit that is set cuts the session");
            un.maxReviews = 25;
            eq(Scheduler.queue(day, D, un, 0, 0, 0).size(), 35, "the day's limit of reviews still counts: 25 reviews and 10 new cards");
            un.maxReviews = 0;
            un.newPerDay = 0;
            eq(Scheduler.queue(day, D, un, 0, 0, 0).size(), 40, "no new card allowed: the reviews only, all 40");
            eq(ids(Scheduler.queue(day, D, un, 0, 0, 0).subList(0, 3)), "1 2 3", "the reviews come first, the oldest due first");
        }
        // ---- 새 카드 더 하기 / 복습 미리 더 하기 (0.19.3): a bonus session does not depend on what today allows
        {
            List<Scheduler.Card> bonus = new ArrayList<>();
            for (int i = 1; i <= 25; i++) {
                bonus.add(card(i, 0, 0, 0)); // 25 cards nobody started
            }
            for (int i = 0; i < 12; i++) {
                bonus.add(card(100 + i, 2, D + 1 + i, 3)); // 12 reviews that come due later, the soonest has the lowest id
            }
            Scheduler.Card answeredToday = card(200, 2, D + 1, 3);
            answeredToday.state.lastDay = D; // answered today (maybe ahead already): it is not offered again
            bonus.add(answeredToday);
            bonus.add(card(300, 2, D, 3)); // due today: a review of today, not "ahead"
            bonus.add(card(301, 2, D - 2, 3)); // overdue
            DeckOptions bd = new DeckOptions();
            eq(Scheduler.MORE_CARDS, 10, "a bonus session has 10 cards");
            eq(Scheduler.freshOrdered(bonus, D, bd).size(), 25, "every new card is a candidate of 「새 카드 더 하기」");
            eq(ids(Scheduler.freshOrdered(bonus, D, bd).subList(0, 3)), "1 2 3", "the next new cards first (the chosen order)");
            eq(ids(Scheduler.freshOrdered(bonus, D, bd)), ids(Scheduler.freshOrdered(bonus, D, bd)), "the order does not change between two calls");
            eq(ids(Scheduler.freshOrdered(bonus, D, bd, java.util.Collections.singleton(1L)).subList(0, 2)), "2 3", "a word left out of the quiz is not a candidate");
            DeckOptions rnd = new DeckOptions();
            rnd.newOrder = DeckOptions.NEW_RANDOM;
            eq(Scheduler.freshOrdered(bonus, D, rnd).size(), 25, "the random order has the same cards");
            eq(ids(Scheduler.freshOrdered(bonus, D, rnd)), ids(Scheduler.freshOrdered(bonus, D, rnd)), "and the same order all day");
            List<Scheduler.Card> onlyNew = bonus.subList(0, 25);
            eq(Scheduler.queue(onlyNew, D, bd, 0, bd.newPerDay, 0).size(), 0, "today's allowance is used up: the day has no new card for a session");
            eq(Scheduler.freshOrdered(onlyNew, D, bd).size(), 25, "but 「새 카드 더 하기」 still has them (it does not depend on the allowance)");
            List<Scheduler.Card> ahead = Scheduler.aheadOrdered(bonus, D);
            eq(ahead.size(), 12, "only reviews that are not due yet (not new, not due today, not overdue, not answered today)");
            eq(ids(ahead.subList(0, 3)), "100 101 102", "the review that comes due soonest first");
            eq(ids(Scheduler.aheadOrdered(bonus, D, java.util.Collections.singleton(100L)).subList(0, 2)), "101 102", "a word left out of the quiz is not reviewed ahead");
            // a card reviewed ahead is answered with the usual schedule: an early good answer gives a later due day, an early "not known" brings the card back today
            Scheduler.State early = bonus.get(25).state; // card 100: due D + 1
            early.stability = 5.0;
            early.difficulty = 5.0;
            early.fstate = Fsrs.REVIEW;
            early.lastDay = D - 4;
            Scheduler.State good = Scheduler.grade(early, Scheduler.GOOD, D, Fsrs.Config.DEFAULT, 100L);
            check(good.dueDay > D && good.lastDay == D, "a review ahead that is known gets a later due day and counts as reviewed today");
            Scheduler.State again = Scheduler.grade(early, Scheduler.AGAIN, D, Fsrs.Config.DEFAULT, 100L);
            eq(again.dueDay, D, "a review ahead that is not known comes back today (the session shows it again)");
        }
        o = new DeckOptions();
        o.newOrder = DeckOptions.NEW_RANDOM;
        o.reviewOrder = DeckOptions.REVIEW_RANDOM;
        List<Scheduler.Card> r1 = Scheduler.queue(all, D, o, 0, 0, 0), r2 = Scheduler.queue(all, D, o, 0, 0, 0);
        eq(ids(r1), ids(r2), "a random order is the same all day");
        java.util.List<Long> inR1 = new ArrayList<>();
        for (Scheduler.Card c : r1) {
            inR1.add(c.vocabId);
        }
        check(inR1.containsAll(java.util.Arrays.asList(2L, 3L, 4L)) && r1.size() == 13, "random order: still the 3 due cards and 10 new ones");
        boolean differs = false;
        for (int day = D + 1; day < D + 40 && !differs; day++) {
            differs = !ids(Scheduler.queue(all, day, o, 0, 0, 0)).equals(ids(r1));
        }
        check(differs, "a random order changes from one day to another");

        // the retry gap of a session
        List<Scheduler.Card> six = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            six.add(card(i, 0, 0, 0));
        }
        Scheduler.Session s1 = new Scheduler.Session(six, 1);
        s1.answer(Scheduler.AGAIN, D);
        eq(s1.current().vocabId, 2L, "a missed card comes back after 1 other card: the next card first");
        s1.answer(Scheduler.GOOD, D);
        eq(s1.current().vocabId, 1L, "and then it is back");
        Scheduler.Session s0 = new Scheduler.Session(six, 0);
        s0.answer(Scheduler.AGAIN, D);
        eq(s0.current().vocabId, 1L, "retry gap 0: it comes back at once");

        // one example of a word (the star of a sentence), and the cards reviewed today
        SavedStore st = store(JdbcSqlDb.open("jdbc:sqlite::memory:", true));
        long[] a = save(st, "明日の予定です。", "明日", "あした", "tomorrow", "明日", "あした");
        long[] b = save(st, "明日は休みです。", "明日", "あした", "tomorrow", "明日", "あした");
        eq(a[1], b[1], "the same word keeps one vocab id");
        eq(st.exampleRows().size(), 2, "two sentences are examples of the word");
        SavedStore.Snapshot one = st.unsaveExample(a[1], "明日の予定です。");
        eq(one.examples.size(), 1, "the snapshot holds the removed example");
        eq(one.sentences.size(), 1, "and its sentence, which no other word used");
        eq(st.exampleRows().size(), 1, "one example is left");
        check(st.vocab(a[1]) != null, "the word stays");
        st.restore(one);
        eq(st.exampleRows().size(), 2, "undo brings the example back");
        eq(st.unsaveExample(a[1], "no such sentence").examples.size(), 0, "a sentence that is not an example: nothing is removed");
        long[] c1 = save(st, "予定を確認する。", "予定", "よてい", "plans", "予定", "よてい");
        long[] c2 = save(st, "予定を確認する。", "確認", "かくにん", "check", "確認", "かくにん");
        SavedStore.Snapshot shared = st.unsaveExample(c1[1], "予定を確認する。");
        eq(shared.sentences.size(), 0, "a sentence another word still uses is kept");
        eq(st.exampleRows().size(), 3, "the other word keeps its example");

        int day = 20000;
        st.saveReview(c2[1], Scheduler.grade(new Scheduler.State(), Scheduler.GOOD, day), day, Scheduler.GOOD);
        eq(st.newCardsStartedOn(day), 1, "first review today: a new card");
        eq(st.reviewedCardsOn(day), 0, "and not a review card");
        st.saveReview(c2[1], Scheduler.grade(new Scheduler.State(), Scheduler.GOOD, day + 1), day + 1, Scheduler.GOOD);
        eq(st.newCardsStartedOn(day + 1), 0, "the second day it is not new");
        eq(st.reviewedCardsOn(day + 1), 1, "it counts as a reviewed card");
        st.saveReview(c2[1], Scheduler.grade(new Scheduler.State(), Scheduler.GOOD, day + 1), day + 1, Scheduler.GOOD);
        eq(st.reviewedCardsOn(day + 1), 1, "reviewed twice the same day still counts once");
    }

    // ---------------------------------------------------------------- the colours of the app screens in both themes
    static void appPalette() {
        for (int i = 0; i < 2; i++) {
            AppPalette p = AppPalette.of(i == 1);
            String name = i == 1 ? "dark" : "light";
            check(ColorSetting.contrast(p.ink, p.bg) >= 7, name + ": text on the page");
            check(ColorSetting.contrast(p.ink, p.card) >= 7, name + ": text on a card");
            check(ColorSetting.contrast(p.muted, p.card) >= 4.5, name + ": hints on a card");
            check(ColorSetting.contrast(p.accent, p.card) >= 4.5, name + ": links and the accent on a card");
            check(ColorSetting.contrast(p.onAccent, p.accent) >= 4.5, name + ": the text of a button in the accent colour");
            check(ColorSetting.contrast(p.warn, p.card) >= 3, name + ": warnings on a card");
            check(ColorSetting.contrast(p.danger, p.card) >= 3, name + ": the delete button on a card");
            check(ColorSetting.contrast(p.ink, p.mark) >= 4.5, name + ": text on the marked word");
            check(ColorSetting.contrast(p.grade0, p.card) >= 3 && ColorSetting.contrast(p.grade1, p.card) >= 3 && ColorSetting.contrast(p.grade2, p.card) >= 3,
                    name + ": the three grade colours of the quiz");
            check(p.bg != p.card && p.line != p.card, name + ": cards stand out from the page");
            check(ColorSetting.contrast(p.segOn, p.seg) >= 1.15, name + ": the selected segment stands out from the track of a segmented control");
            check(ColorSetting.contrast(p.ink, p.segOn) >= 7 && ColorSetting.contrast(p.accent, p.seg) >= 3, name + ": text on the selected segment, the stepper signs on the track");
        }
        check(AppPalette.of(true).bg != AppPalette.of(false).bg, "the two themes differ");
        check(ColorSetting.contrast(AppPalette.DARK.bg, 0xFF000000) < 3, "the dark page is dark grey, not pure black (easier on the eyes)");
    }

    // ---------------------------------------------------------------- every text the overlay panel shows is translated
    static void panelTexts() {
        String[] ko = {"단어 20", "단어 …", "말풍선 6", "저장한 단어 3개 ›", "문장 속 형태 行って(いって)", "한자별 읽기  予=よ  定=てい", "한자별 분해 불가 · 단어 단위 읽기",
                "★1 단어 3", "단어 카드 없음", "뜻 없음 (일반어 사전에 없음)", "뜻을 찾는 중…", "… 더 보기", "동사(5단)", "명사", "접미사", "기타", "상대", "나", "(한자별 분해 불가: 단어 단위 읽기)", "예문 2개", "예문을 추가했습니다 · 明日 (예문 2개)", "‘明日’ 이 예문을 뺐습니다", "10장", "오전 4시", "오늘의 학습일: 11월 11일", "제한 없음", "기본 앱 설정", "단어장 설정",
                "다크 테마 (설정·단어장·퀴즈 화면, LINE 위 오버레이는 그대로)", "앱을 열면 단어장부터 보기 (접근성이 켜져 있거나 저장한 단어가 있을 때)", "하루 새 카드 수", "하루 복습 최대", "한 번에 풀 카드 수",
                "다시 나오기까지 건너뛸 카드 수", "저장한 순서", "무작위", "기한 지난 순", "하루 시작 시각", "자정", "내보내기", "기본값으로 되돌리기"};
        StringBuilder bad = new StringBuilder();
        for (String s : ko) {
            for (String l : new String[]{"ja", "en"}) {
                if (Tr.translate(s, l).equals(s)) {
                    bad.append(l).append(':').append(s).append(" | ");
                }
            }
        }
        eq(bad.toString(), "", "panel texts without a translation");
    }

    // ---------------------------------------------------------------- parts of speech: every JMdict tag is labelled and translated
    static void partsOfSpeech() {
        eq(Meaning.posLabel("n"), "명사", "noun");
        eq(Meaning.posLabel("n,vs"), "명사", "the first mapped tag wins");
        eq(Meaning.posLabel("suf"), "접미사", "suffix (was shown as the raw code 'suf')");
        eq(Meaning.posLabel("n-suf"), "명사(접미)", "noun suffix");
        eq(Meaning.posLabel("vs-i"), "する동사", "suru variants");
        eq(Meaning.posLabel("v5k-s"), "동사(5단)", "godan variants");
        eq(Meaning.posLabel("v4r"), "동사(고어)", "archaic verbs");
        eq(Meaning.posLabel("adj-pn"), "연체사", "pre-noun adjectival");
        eq(Meaning.posLabel("vt,vi"), "타동사", "transitive/intransitive only: the first of them");
        eq(Meaning.posLabel("vt,n"), "명사", "a real part of speech beats vt/vi");
        eq(Meaning.posLabel("zzz-unknown"), "기타", "an unknown tag is never shown as a raw code");
        eq(Meaning.posLabel(""), "", "empty");
        eq(Meaning.posLabel(null), "", "null");
        String[] tags = {"n", "n-adv", "n-t", "n-pr", "n-pref", "n-suf", "pn", "num", "ctr", "pref", "suf", "prt", "conj", "int", "exp", "adv", "adv-to", "aux", "aux-v",
                "aux-adj", "cop", "adj-i", "adj-ix", "adj-na", "adj-no", "adj-pn", "adj-t", "adj-f", "adj-ku", "adj-shiku", "adj-kari", "adj-nari", "v1", "v1-s", "v5r",
                "v5r-i", "vs", "vs-i", "vs-s", "vs-c", "vk", "vz", "vn", "vr", "v-unspec", "v2a-s", "v4h", "vt", "vi", "unc"};
        int untranslated = 0;
        StringBuilder bad = new StringBuilder();
        for (String tag : tags) {
            String label = Meaning.label(tag);
            if (label == null) {
                untranslated++;
                bad.append(tag).append(" (no label) ");
                continue;
            }
            if (Tr.translate(label, "ja").equals(label) || Tr.translate(label, "en").equals(label)) {
                untranslated++;
                bad.append(tag).append("→").append(label).append(" ");
            }
        }
        eq(untranslated, 0, "every JMdict tag has a label that Tr translates into Japanese and English: " + bad);
        eq(Tr.translate("기타", "en"), "other", "the fallback label is translated");
    }
}
