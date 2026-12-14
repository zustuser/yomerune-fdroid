package io.github.zustuser.yomerune;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Data compatibility between two implementations of the saved-words store (the Java original and the Kotlin port), on real SQLite files.
 * tools/compat-check.sh builds this twice (once against each implementation) and compares what comes out:
 * <pre>
 *   write F    creates a database with the implementation under test (the "app writes" side) and prints its raw dump
 *   modify F   opens an existing file and changes it (save, grade, undo, unsave, restore) and prints the raw dump
 *   api F      opens an existing file and prints everything the app reads through the store's methods
 *   dump F     prints the raw tables and the schema text without going through the store
 *   v1 F       writes an old (schema version 1) file by hand, opens it with the store (migration) and prints the raw dump
 * </pre>
 */
public final class CompatCheck {
    private static final long T = 1_700_000_000_000L;

    public static void main(String[] a) {
        String mode = a[0], file = a[1];
        if (mode.equals("v1")) {
            v1(file);
            return;
        }
        JdbcSqlDb db = JdbcSqlDb.open("jdbc:sqlite:" + file, true);
        if (mode.equals("dump")) {
            System.out.print(dump(db));
            return;
        }
        SavedStore s = new SavedStore(db);
        if (mode.equals("write")) {
            write(s);
            System.out.print(dump(db));
        } else if (mode.equals("modify")) {
            modify(s);
            System.out.print(dump(db));
        } else if (mode.equals("api")) {
            System.out.print(api(s));
        } else {
            throw new IllegalArgumentException(mode);
        }
    }

    private static Scheduler.State state(int box, int due, int reps, int lapses, int last) {
        Scheduler.State st = new Scheduler.State();
        st.box = box;
        st.dueDay = due;
        st.reps = reps;
        st.lapses = lapses;
        st.lastDay = last;
        return st;
    }

    private static void write(SavedStore s) {
        String s1 = "日本に住んでいます。", r1 = "[[\"日本\",\"にほん\"],[\"に\",\"\"],[\"住\",\"す\"],[\"んでいます。\",\"\"]]";
        String s2 = "日本放送協会のニュースです。", r2 = "[[\"日本\",\"にっぽん\"],[\"放送\",\"ほうそう\"],[\"協会\",\"きょうかい\"],[\"のニュースです。\",\"\"]]";
        s.save(s1, r1, "日本", "にほん", "Japan", "名詞", 1234L, "日本", "にほん", "日本:にほん", 0, T);
        s.save(s1, r1, "住む", "すむ", "to live", "動詞", 5678L, "住んで", "すんで", "住:す", 2, T + 1);
        s.save(s2, r2, "日本", "にっぽん", "Japan", "名詞", 0L, "日本", "にっぽん", null, -1, T + 2);   // no JMdict id, no position, no kanji parts
        s.save(s2, r2, "ニュース", "ニュース", "news", "名詞", 0L, "ニュース", "ニュース", "", 9, T + 3);
        s.save(s2, r2, "協会", "きょうかい", "association", null, 77L, "協会", "きょうかい", "協会:きょうかい", 5, T + 4);   // pos NULL (the last signature, without a position, too)
        s.saveReview(1, state(2, 20000, 3, 1, 19990), 19990, 2);
        s.saveReview(1, state(3, 20003, 4, 1, 19991), 19991, 2);
        s.saveReview(2, state(0, 19991, 1, 1, 19991), 19991, 0);
        s.saveReview(4, state(1, 19993, 1, 0, 19992), 19992, 1);
    }

    private static void modify(SavedStore s) {
        s.save("新しい文です。", "[[\"新\",\"あたら\"],[\"しい文です。\",\"\"]]", "新しい", "あたらしい", "new", "形容詞", 42L, "新しい", "あたらしい", "新:あたら", 0, T + 10);
        s.save("日本に住んでいます。", "[]", "新しい", "あたらしい", "new", "形容詞", 42L, "新しい", "あたらしい", "新:あたら", 4, T + 11);   // a second example for a known word
        s.saveReview(2, state(1, 19994, 2, 1, 19992), 19992, 1);
        s.undoReview(2, state(0, 19991, 1, 1, 19991), 19992);
        s.unsaveExample(1, "日本に住んでいます。");
        SavedStore.Snapshot snap = s.unsave(3);   // a whole word goes away ...
        s.restore(snap);                          // ... and comes back (undo of the delete)
        SavedStore.Snapshot snap2 = s.unsave(4);
        s.restore(snap2);
        s.unsave(5);                              // and one that stays deleted
    }

    private static String api(SavedStore s) {
        StringBuilder b = new StringBuilder();
        b.append("counts=").append(Arrays.toString(s.counts())).append('\n');
        for (boolean kana : new boolean[]{false, true}) {
            // the reading, the meaning and the escaped wildcards: since 0.20.0 the word list no longer finds a word by the text of its sentences (the
            // sentences have a tab of their own), so a word of a sentence ("日本" in 日本放送協会…) is not asked here: that part was a change on purpose
            for (String q : new String[]{null, "", "にほん", "to live", "news", "%", "_", "no such"}) {
                b.append("list(").append(q).append(",").append(kana).append(")=");
                for (SavedStore.Vocab v : s.list(q, kana)) {
                    b.append(v.id).append(":").append(v.baseForm).append("/").append(v.reading).append("/").append(v.meaning).append("/").append(v.pos).append("/").append(v.createdAt).append("/").append(v.exampleCount).append(" ");
                }
                b.append('\n');
            }
        }
        for (long id = 0; id <= 7; id++) {
            SavedStore.Vocab v = s.vocab(id);
            b.append("vocab(").append(id).append(")=").append(v == null ? "null" : v.baseForm + "/" + v.reading + "/" + v.pos + "/" + v.exampleCount).append('\n');
            for (SavedStore.Example e : s.examples(id)) {
                b.append("  ex ").append(e.sentenceId).append("|").append(e.sentence).append("|").append(e.rubyJson).append("|").append(e.surface).append("|")
                        .append(e.surfaceReading).append("|").append(e.kanjiParts).append("|").append(e.createdAt).append("|").append(e.surfaceStart).append('\n');
            }
        }
        for (Scheduler.Card c : s.reviews()) {
            Scheduler.State st = c.state;
            b.append("review ").append(c.vocabId).append(" ").append(st.box).append(",").append(st.dueDay).append(",").append(st.reps).append(",").append(st.lapses).append(",").append(st.lastDay).append('\n');
        }
        for (int day : new int[]{19990, 19991, 19992, 19993, 20000}) {
            List<Scheduler.Card> q = Scheduler.queue(s.reviews(), day, new DeckOptions(), 0, s.newCardsStartedOn(day), s.reviewedCardsOn(day));
            StringBuilder ids = new StringBuilder();
            for (Scheduler.Card c : q) {
                ids.append(c.vocabId).append(' ');
            }
            b.append("day ").append(day).append(": reviewedOn=").append(Arrays.toString(s.reviewedOn(day))).append(" newStarted=").append(s.newCardsStartedOn(day))
                    .append(" reviewedCards=").append(s.reviewedCardsOn(day)).append(" queue=").append(ids).append('\n');
        }
        for (String[] r : s.csvRows()) {
            b.append("csv ").append(Arrays.toString(r)).append('\n');
        }
        Map<String, Long> idx = new TreeMap<>(s.index());
        b.append("index=").append(idx).append('\n');
        List<String> pairs = new ArrayList<>();
        for (Object[] r : s.exampleRows()) {
            pairs.add(Arrays.toString(r));
        }
        java.util.Collections.sort(pairs);
        b.append("exampleRows=").append(pairs).append('\n');
        b.append("num(null)=").append(SavedStore.num(null)).append(" key=").append(SavedStore.key("a", "b")).append(" backup=").append(SavedStore.backupName(2)).append('\n');
        return b.toString();
    }

    /** The raw tables and the schema text; no store involved. */
    static String dump(JdbcSqlDb db) {
        StringBuilder b = new StringBuilder();
        b.append("user_version=").append(db.query("PRAGMA user_version").get(0)[0]).append('\n');
        for (Object[] r : db.query("SELECT type, name, sql FROM sqlite_master WHERE name NOT LIKE 'sqlite_%' ORDER BY type, name")) {
            b.append("schema ").append(Arrays.toString(r)).append('\n');
        }
        for (String t : new String[]{"sentence", "vocab", "example", "review", "review_log"}) {
            if (db.query("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?", t).isEmpty()) {
                b.append(t).append(": (no such table)\n");
                continue;
            }
            b.append('[').append(t).append("]\n");
            for (Object[] r : db.query("SELECT * FROM " + t + " ORDER BY rowid")) {
                b.append(Arrays.toString(r)).append('\n');
            }
        }
        return b.toString();
    }

    /** A schema version 1 file as the first releases left it (docs/PLAN.md 4.13), then opened by the store: the migration steps run. */
    private static void v1(String file) {
        JdbcSqlDb old = JdbcSqlDb.open("jdbc:sqlite:" + file, true);
        old.exec("CREATE TABLE sentence(id INTEGER PRIMARY KEY, text TEXT NOT NULL UNIQUE, ruby TEXT NOT NULL, created_at INTEGER NOT NULL)");
        old.exec("CREATE TABLE vocab(id INTEGER PRIMARY KEY, base_form TEXT NOT NULL, reading TEXT NOT NULL, meaning_en TEXT NOT NULL,"
                + " pos TEXT, jmdict_id INTEGER, created_at INTEGER NOT NULL, UNIQUE(base_form, reading))");
        old.exec("CREATE TABLE example(sentence_id INTEGER NOT NULL REFERENCES sentence(id) ON DELETE CASCADE,"
                + " vocab_id INTEGER NOT NULL REFERENCES vocab(id) ON DELETE CASCADE, surface TEXT NOT NULL, surface_reading TEXT NOT NULL,"
                + " kanji_parts TEXT, created_at INTEGER NOT NULL, PRIMARY KEY(sentence_id, vocab_id))");
        old.exec("INSERT INTO sentence VALUES(1, '学校へ行く。', '[]', 1000)");
        old.exec("INSERT INTO sentence VALUES(2, '学校は楽しい。', '[]', 1001)");
        old.exec("INSERT INTO vocab VALUES(1, '学校', 'がっこう', 'school', '名詞', 99, 1000)");
        old.exec("INSERT INTO vocab VALUES(2, '行く', 'いく', 'to go', NULL, NULL, 1000)");
        old.exec("INSERT INTO example VALUES(1, 1, '学校', 'がっこう', '学:がっ', 1000)");
        old.exec("INSERT INTO example VALUES(2, 1, '学校', 'がっこう', NULL, 1001)");
        old.exec("INSERT INTO example VALUES(1, 2, '行く', 'いく', '行:い', 1000)");
        old.exec("PRAGMA user_version = 1");
        SavedStore s = new SavedStore(old);   // migrates 1 -> 2 -> 3
        System.out.print(dump(old));
        System.out.print(api(s));
    }
}
