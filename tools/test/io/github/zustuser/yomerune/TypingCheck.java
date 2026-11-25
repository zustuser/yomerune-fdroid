package io.github.zustuser.yomerune;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * JVM checks of the typing engine (TypingEngine, TypingOptions): the cases are the ones the prototype was tried with in the browser
 * (docs/prototype, versions 28-37): what is left out, the three modes, the romaji spellings, the long vowel mark, the state of a unit.
 */
public final class TypingCheck {
    private static int n = 0;
    private static int failed = 0;

    private static void check(boolean ok, String what) {
        n++;
        if (!ok) {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }

    private static void eq(Object got, Object want, String what) {
        check(String.valueOf(got).equals(String.valueOf(want)), what + " (got " + got + ", want " + want + ")");
    }

    private static List<String[]> ruby(String... flat) {
        List<String[]> out = new ArrayList<>();
        for (int i = 0; i < flat.length; i += 2) {
            out.add(new String[]{flat[i], flat[i + 1]});
        }
        return out;
    }

    private static TypingOptions opt(int mode) {
        TypingOptions o = new TypingOptions();
        o.mode = mode;
        return o;
    }

    private static boolean done(TypingEngine.Build b, String input, TypingOptions o) {
        return TypingEngine.judge(b, input, o).done;
    }

    private static final String S1 = "日本に住んでいます。";
    private static final List<String[]> R1 = ruby("日本", "にほん", "に", "", "住", "す", "んでいます。", "");
    private static final String S2 = "今日は楽しかったです(笑)😊";
    private static final List<String[]> R2 = ruby("今日", "きょう", "は", "", "楽", "たの", "しかったです(笑)😊", "");
    private static final String S3 = "コーヒーとビールをお願いします。";
    private static final List<String[]> R3 = ruby("コーヒーとビールをお", "", "願", "ねが", "いします。", "");

    public static void main(String[] args) {
        // ---- what is left out
        TypingOptions t = opt(TypingOptions.MODE_TEXT);
        eq(TypingEngine.build(S1, R1, t).targetString(), "日本に住んでいます。", "text mode types the sentence");
        eq(TypingEngine.build(S2, R2, t).targetString(), "今日は楽しかったです", "a bracket with its content and an emoji are left out");
        TypingOptions noBr = opt(TypingOptions.MODE_TEXT);
        noBr.brackets = false;
        eq(TypingEngine.build(S2, R2, noBr).targetString(), "今日は楽しかったです(笑)", "brackets off: they are typed, the emoji still is not");
        TypingOptions punct = opt(TypingOptions.MODE_TEXT);
        punct.punct = true;
        eq(TypingEngine.build(S1, R1, punct).targetString(), "日本に住んでいます", "punctuation off the list");
        eq(TypingEngine.build("「いただきます」と言いました。", ruby("「いただきます」と", "", "言", "い", "いました。", ""), t).targetString(),
                "「いただきます」と言いました。", "the quotation marks of a quote are not in the default bracket list");
        TypingOptions all = opt(TypingOptions.MODE_TEXT);
        all.open.add("「");
        eq(TypingEngine.build("「いただきます」と言いました。", ruby("「いただきます」と", "", "言", "い", "いました。", ""), all).targetString(),
                "と言いました。", "with 「 chosen the quotation goes");
        eq(TypingEngine.build("(a(b)c)d", ruby("(a(b)c)d", ""), t).targetString(), "d", "nested brackets count once");
        eq(TypingEngine.build("a)b(c", ruby("a)b(c", ""), t).targetString(), "a)b(c", "unmatched brackets stay");
        eq(TypingEngine.build("【お知らせ】明日の会議は10時からです(^_^)", ruby("【お知らせ】", "", "明日", "あした", "の", "", "会議", "かいぎ", "は10", "", "時", "じ", "からです(^_^)", ""), t).targetString(),
                "明日の会議は10時からです", "an announcement tag and a kaomoji");
        // ---- text mode and the typo
        TypingEngine.Build b1 = TypingEngine.build(S1, R1, t);
        check(done(b1, S1, t), "the sentence typed right");
        check(!done(b1, "日本に住んでいます", t), "one character short is not done");
        TypingEngine.Judge j = TypingEngine.judge(b1, "日本に住んどいます。", t);
        check(!j.done && j.bad == 1 && j.st[5] == TypingEngine.BAD, "a wrong character is marked");
        eq(TypingEngine.judge(b1, "日", t).st[1], TypingEngine.CUR, "the next character is the cursor");
        // ---- width folding
        TypingEngine.Build b10 = TypingEngine.build("10時", ruby("10", "", "時", "じ"), t);
        check(done(b10, "１０時", t), "full-width digits count as half-width");
        TypingOptions nofold = opt(TypingOptions.MODE_TEXT);
        nofold.fold = false;
        check(!done(TypingEngine.build("10時", ruby("10", "", "時", "じ"), nofold), "１０時", nofold), "no folding: they differ");
        // ---- reading mode
        TypingOptions rd = opt(TypingOptions.MODE_READING);
        TypingEngine.Build br = TypingEngine.build(S1, R1, rd);
        eq(br.targetString(), "にほんにすんでいます。", "reading mode types the hiragana reading");
        check(done(br, "にほんにすんでいます。", rd), "reading typed right");
        eq(br.disp.size(), 9, "a word with furigana is one unit (日本, 住), kana and signs are one each (に + んでいます。)");
        // ---- romaji
        TypingOptions rm = opt(TypingOptions.MODE_ROMAJI);
        TypingEngine.Build bm = TypingEngine.build(S1, R1, rm);
        eq(bm.targetString(), "nihonnni sundeimasu.", "romaji shown with a gap between word groups (ん before に needs nn)");
        check(done(bm, "nihonnnisundeimasu.", rm), "romaji exact");
        check(done(bm, "NIHONNNISUNDEIMASU.", rm), "upper case is the same");
        check(done(bm, "nihonnni sundeimasu.", rm), "typed spaces are ignored");
        check(done(bm, "nihon'nisundeimasu.", rm), "n' for ん");
        check(!done(bm, "nihonnisundeimasu.", rm), "a single n before に is IME-wise not ん");
        check(!done(bm, "nihonnnisundeimasu", rm), "the final sign is needed");
        check(!done(bm, "nihonnnisundeimasux", rm), "an extra letter is wrong");
        TypingEngine.Judge jm = TypingEngine.judge(bm, "nihonnnisuxdeimasu.", rm);
        check(!jm.done && jm.bad == 1, "a wrong letter in the middle");
        check(done(bm, "nihonnnisunndeimasu.", rm), "ん before a consonant may be n or nn");
        // Kunrei display, every spelling is still accepted
        TypingOptions kun = opt(TypingOptions.MODE_ROMAJI);
        kun.kunrei = true;
        TypingEngine.Build bk = TypingEngine.build(S2, R2, kun);
        eq(bk.targetString(), "kyouha tanosikattadesu", "kunrei display (si)");
        check(done(bk, "kyouhatanoshikattadesu", kun), "hepburn spelling is accepted under kunrei");
        check(done(bk, "kyouhatanosikattadesu", kun), "kunrei spelling");
        check(done(bk, "kyouhatanoshikaxtutadesu", kun), "xtu for the small tsu");
        check(done(bk, "kyouhatanoshikaltutadesu", kun), "ltu for the small tsu");
        check(done(bk, "kyouhatanoshikattadesu", rm), "default style accepts the same");
        // sokuon before ch: tchi / cchi
        TypingEngine.Build bs = TypingEngine.build("まっちゃ", ruby("まっちゃ", ""), rm);
        check(done(bs, "maccha", rm) && done(bs, "mattya", rm) && done(bs, "matcha", rm) && done(bs, "maxtucha", rm), "sokuon spellings before ちゃ");
        // kana spellings
        TypingEngine.Build bt = TypingEngine.build("しちじゅう", ruby("しちじゅう", ""), rm);
        check(done(bt, "shichijuu", rm) && done(bt, "sitizyuu", rm) && done(bt, "sichijuu", rm), "じゅ + う: shi/si, chi/ti, ju/zyu all accepted");
        check(!done(bt, "shichiju", rm), "the final う is needed");
        // ---- the long vowel mark
        TypingEngine.Build bl = TypingEngine.build(S3, R3, rm);
        check(bl.targetString().startsWith("ko-hi-"), "the hyphen is shown by default");
        check(done(bl, "ko-hi-tobi-ruwoonegaishimasu.", rm), "hyphen");
        check(done(bl, "koohiitobiiruwoonegaishimasu.", rm), "vowel repeated");
        check(done(bl, "ko-hiitobi-ruwoonegaishimasu.", rm), "mixed");
        check(!done(bl, "kohitobiruwoonegaishimasu.", rm), "left out is not accepted by default");
        TypingOptions skip = opt(TypingOptions.MODE_ROMAJI);
        skip.lvSkip = true;
        check(done(TypingEngine.build(S3, R3, skip), "kohitobiruwoonegaishimasu.", skip), "left out accepted when chosen");
        TypingOptions rep = opt(TypingOptions.MODE_ROMAJI);
        rep.lvShowRepeat = true;
        rep.lvHyphen = false;
        TypingEngine.Build brp = TypingEngine.build(S3, R3, rep);
        check(brp.targetString().startsWith("koohii"), "the repeated vowel is shown when chosen");
        check(!done(brp, "ko-hi-tobi-ruwoonegaishimasu.", rep), "the hyphen is off");
        check(done(brp, "koohiitobiiruwoonegaishimasu.", rep), "repeat typed");
        // ---- the state of a unit of the sentence
        TypingEngine.Build bu = TypingEngine.build(S2, R2, rm);
        int[] st = TypingEngine.judge(bu, "kyou", rm).st;
        TypingEngine.Unit u0 = bu.disp.get(0);
        eq(TypingEngine.unitState(st, u0.a, u0.b), 2, "今日 is done after kyou");
        eq(TypingEngine.unitState(TypingEngine.judge(bu, "kyo", rm).st, u0.a, u0.b), 1, "今日 is busy after kyo");
        eq(TypingEngine.unitState(TypingEngine.judge(bu, "kyx", rm).st, u0.a, u0.b), 3, "今日 is bad after kyx");
        eq(TypingEngine.unitState(TypingEngine.judge(bu, "", rm).st, bu.disp.get(2).a, bu.disp.get(2).b), 0, "a unit not reached has no state");
        // ---- options round trip
        TypingOptions o = opt(TypingOptions.MODE_ROMAJI);
        o.kunrei = true;
        o.lvSkip = true;
        o.auto = false;
        o.open = new ArrayList<>(Arrays.asList("(", "「"));
        o.rtColor = "#123456";
        o.rtBg = "#ABCDEF";
        o.rtAlpha = 40;
        TypingOptions back = TypingOptions.decode(o.encode());
        eq(back.encode(), o.encode(), "options survive encode/decode");
        eq(back.open, Arrays.asList("(", "「"), "the chosen brackets survive");
        eq(TypingOptions.decode(null).encode(), new TypingOptions().encode(), "no stored value = defaults");
        eq(TypingOptions.decode("mode=nonsense\nrtColor=red\nrtAlpha=999").encode(), new TypingOptions().encode().replace("rtAlpha=85", "rtAlpha=100"), "bad values fall back or are clamped");
        // ---- 히라가나만 (reading mode): a katakana is typed as the hiragana, the long vowel mark stays
        TypingOptions hk = opt(TypingOptions.MODE_READING);
        eq(hk.hiraOnly, false, "the option is off by default");
        TypingEngine.Build asWritten = TypingEngine.build(S3, R3, hk);
        eq(asWritten.targetString(), "コーヒーとビールをおねがいします。", "off (가나가키): katakana is typed as written");
        check(done(asWritten, "コーヒーとビールをおねがいします。", hk), "off: typing the katakana is right");
        check(!done(asWritten, "こーひーとびーるをおねがいします。", hk), "off: hiragana for a katakana is wrong");
        hk.hiraOnly = true;
        TypingEngine.Build hira = TypingEngine.build(S3, R3, hk);
        eq(hira.targetString(), "こーひーとびーるをおねがいします。", "on (히라가나가키): katakana is typed as hiragana, ー stays");
        check(done(hira, "こーひーとびーるをおねがいします。", hk), "on: typing hiragana is right");
        check(!done(hira, "コーヒーとビールをおねがいします。", hk), "on: the katakana itself is not the target any more");
        eq(hira.disp.get(0).text, "コ", "the sentence is still shown as it is (katakana)");
        eq(TypingEngine.build("ｺｰﾋｰ", null, hk).targetString(), "こｰひｰ", "half width katakana becomes hiragana too, the half width mark stays");
        eq(TypingEngine.build("コーヒー", ruby("コーヒー", ""), hk).targetString(), "こーひー", "a word without kanji (the quiz) is typed in hiragana");
        eq(TypingEngine.build("ヴァイオリン", null, hk).targetString(), "ゔぁいおりん", "ヴ and the small kana follow");
        TypingOptions tx = opt(TypingOptions.MODE_TEXT);
        tx.hiraOnly = true;
        eq(TypingEngine.build(S3, R3, tx).targetString(), S3, "text mode: the option does nothing");
        TypingOptions ro1 = opt(TypingOptions.MODE_ROMAJI);
        TypingOptions ro2 = opt(TypingOptions.MODE_ROMAJI);
        ro2.hiraOnly = true;
        eq(TypingEngine.build(S3, R3, ro2).targetString(), TypingEngine.build(S3, R3, ro1).targetString(), "romaji mode: the option does nothing");
        TypingOptions hb = TypingOptions.decode(hk.encode());
        eq(hb.hiraOnly, true, "the option survives encode/decode");
        eq(hb.encode(), hk.encode(), "the encoded options are the same");
        System.out.println(failed == 0 ? "TYPING OK (" + n + " checks)" : failed + " FAILED of " + n);
        if (failed != 0) {
            System.exit(1);
        }
    }
}
