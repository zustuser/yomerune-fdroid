package io.github.zustuser.yomerune;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * JVM checks of the compound joining (docs/PLAN.md 4.16): Kuromoji's runs of nouns that are one word of the full JMdict become one word, and
 * a word with kanji is not looked up by its reading alone.
 * usage: java -cp ... CompoundCheck <kanji_readings.tsv> <jmdict_full.db> <jmdict_common.db>
 */
public class CompoundCheck {
    static int n = 0;

    static void check(boolean ok, String what) {
        n++;
        if (!ok) throw new AssertionError("FAILED: " + what);
    }

    static List<String> surfaces(String text) {
        List<String> out = new ArrayList<>();
        for (Furigana.Word w : Furigana.analyze(text)) out.add(w.surface);
        return out;
    }

    static Furigana.Word word(String text, String surface) {
        for (Furigana.Word w : Furigana.analyze(text)) if (w.surface.equals(surface)) return w;
        return null;
    }

    public static void main(String[] a) throws Exception {
        try (FileInputStream in = new FileInputStream(a[0])) {
            Furigana.init(in);
        }
        try (FileInputStream in = new FileInputStream(System.getProperty("rules.file", "assets/reading_rules.txt"))) {
            check(Furigana.loadRules(in).isEmpty(), "reading_rules.txt loads without problems");
        }
        Dictionary full = new Dictionary(JdbcSqlDb.open("jdbc:sqlite:" + a[1], false));
        Dictionary common = new Dictionary(JdbcSqlDb.open("jdbc:sqlite:" + a[2], false));

        // without the dictionary Kuromoji's own cut stays
        Furigana.compounds = null;
        check(surfaces("加湿器とか使うの？").subList(0, 2).equals(List.of("加湿", "器")), "without the hook 加湿器 is cut as before");

        Furigana.compounds = full::readingsOf;

        // what is one word of the dictionary is joined, with the reading of the whole
        List<String> s1 = surfaces("加湿器とか使うの？");
        check(s1.subList(0, 2).equals(List.of("加湿器", "とか")), "加湿 + 器 = 加湿器: " + s1);
        Furigana.Word kashitsuki = word("加湿器とか使うの？", "加湿器");
        check(kashitsuki != null && "かしつき".equals(kashitsuki.reading) && "加湿器".equals(kashitsuki.baseForm) && "かしつき".equals(kashitsuki.baseReading), "the reading is かしつき");
        check(Furigana.isFuriganaWord(kashitsuki) && kashitsuki.parts != null, "the joined word gets furigana, per kanji where it can");
        check(surfaces("充電器を持ってくるのを忘れた").contains("充電器"), "充電 + 器 = 充電器");
        check(surfaces("空気清浄機とか買おうかな").contains("空気清浄機"), "three nouns: 空気 + 清浄 + 機");
        check(surfaces("一緒に昼ご飯を食べない？").contains("昼ご飯"), "昼 + ご飯 = 昼ご飯");
        check(surfaces("生物学の授業が好きだ").contains("生物学"), "生物 + 学 = 生物学");
        check(surfaces("言葉遣いに気をつけて").contains("言葉遣い"), "言葉 + 遣い = 言葉遣い");
        Furigana.Word kc = word("言葉遣いに気をつけて", "言葉遣い");
        check(kc != null && "ことばづかい".equals(kc.reading), "the reading keeps the voiced づ");
        Furigana.Word dk = word("空気清浄機とか買おうかな", "空気清浄機");
        check(dk != null && "くうきせいじょうき".equals(dk.reading), "空気清浄機 reads くうきせいじょうき");

        // a reading rule can make the readings of the pieces agree with the dictionary, so the word is joined (assets/reading_rules.txt)
        check(surfaces("一日中寝ていた").contains("一日中"), "一日中: 中 reads じゅう after 日, so 一 + 日 + 中 is the word of the dictionary: " + surfaces("一日中寝ていた"));
        Furigana.Word ninki = word("人気者になった", "人気者");
        check(ninki != null && "にんきもの".equals(ninki.reading), "人気者: 者 reads もの after 人気, so the two are one word");

        // what must NOT be joined
        List<String> s2 = surfaces("今日は学校に行きます");
        check(s2.subList(0, 2).equals(List.of("今日", "は")) && !s2.contains("今日は"), "今日 + は stays two words (今日は = こんにちは has another reading)");
        List<String> s3 = surfaces("充電器を持ってくるのを忘れた");
        boolean noVerbPhrase = true;
        for (String s : s3) noVerbPhrase &= !s.startsWith("持って");
        check(noVerbPhrase && s3.contains("くる"), "a run with a verb or a particle is not joined (持っ て くる)");
        check(!surfaces("最近の若者は言葉遣いが変わった").contains("変わった"), "変わっ + た stays apart (the word card must stay 変わる)");
        check(surfaces("東京都知事選挙の結果").equals(surfaces("東京都知事選挙の結果")) && surfaces("東京都知事選挙の結果").contains("都知事"), "words Kuromoji already has whole are not touched");
        List<String> s4 = surfaces("除湿器と加湿器");
        check(s4.get(s4.size() - 1).equals("加湿器") && !s4.contains("除湿器"), "only what the dictionary and the readings agree on: 除湿器 is cut wrongly by Kuromoji (湿 is read しめ) and stays");
        check(Furigana.analyze("11月9日の午後3時").size() == 6 && surfaces("11月9日の午後3時").contains("11月"), "dates and times are handled as before");

        // the dictionary: no lookup of a word with kanji by its reading
        List<WordCard> kashitsu = common.resolve(WordCard.build(analyzeWithout("加湿")));
        check(kashitsu.size() == 1 && kashitsu.get(0).meaning == null, "加湿 is not in the common words: no meaning, not the meaning of 過失 (かしつ)");
        List<WordCard> full1 = full.resolve(WordCard.build(Furigana.analyze("加湿")));
        check(full1.size() == 1 && full1.get(0).meaning != null && full1.get(0).meaning.senses.get(0).contains("humidification"), "in the full dictionary 加湿 = humidification");
        List<WordCard> full2 = full.resolve(WordCard.build(Furigana.analyze("加湿器")));
        check(full2.size() == 1 && full2.get(0).baseForm.equals("加湿器") && full2.get(0).meaning != null && full2.get(0).meaning.senses.get(0).contains("humidifier"), "加湿器 = humidifier");
        List<WordCard> kana = full.resolve(WordCard.build(Furigana.analyze("ゲームをする")));
        check(kana.isEmpty(), "words without kanji get no card (as before)");

        // the readings of a form
        check(full.readingsOf("今日は").contains("こんにちは") && !full.readingsOf("今日は").contains("きょうは"), "readingsOf: 今日は is only こんにちは");
        check(full.readingsOf("かしつ-no-such-form") == null && full.readingsOf("人気者").contains("にんきもの"), "readingsOf: unknown form = null, katakana readings are normalised to hiragana");
        check(full.readingsOf("加湿器") == full.readingsOf("加湿器"), "readingsOf is cached");

        System.out.println("COMPOUND OK (" + n + " checks)");
    }

    /** The analysis as Kuromoji cuts it (the hook off for this one call). */
    static List<Furigana.Word> analyzeWithout(String text) {
        Furigana.Compounds keep = Furigana.compounds;
        Furigana.compounds = null;
        try {
            return Furigana.analyze(text);
        } finally {
            Furigana.compounds = keep;
        }
    }
}
