import com.atilika.kuromoji.ipadic.Token;
import com.atilika.kuromoji.ipadic.Tokenizer;
import io.github.zustuser.yomerune.Furigana;

import java.io.FileInputStream;
import java.io.PrintStream;
import java.util.List;

/**
 * Dumps the real reading-engine output for the prototype's sample sentences as JSON lines (one per bubble),
 * including the dictionary form and dictionary-form reading planned in docs/PLAN.md 4.3.
 * usage: java ... ProtoDump kanji_readings.tsv out.jsonl
 */
public class ProtoDump {
    static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }

    /** [["今日","きょう"],["は",""],…]; nipponReading != null pins the reading of the segment 日本 (prototype seed only). */
    static String rubyJson(List<String[]> segs, String nipponReading) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < segs.size(); i++) {
            String t = segs.get(i)[0], r = segs.get(i)[1];
            if (nipponReading != null && t.equals("日本")) r = nipponReading;
            if (i > 0) sb.append(',');
            sb.append("[\"").append(esc(t)).append("\",\"").append(esc(r)).append("\"]");
        }
        return sb.append(']').toString();
    }

    static boolean digits(String s) {
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) if (Character.digit(s.charAt(i), 10) < 0) return false;
        return true;
    }

    static String toHira(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) sb.append(c >= 0x30A1 && c <= 0x30F6 ? (char) (c - 0x60) : c);
        return sb.toString();
    }

    public static void main(String[] a) throws Exception {
        try (FileInputStream in = new FileInputStream(a[0])) {
            Furigana.init(in);
        }
        Tokenizer tk = new Tokenizer();
        String[][] bubbles = {
                {"0", "明日の予定を確認してください。"},
                {"1", "了解です。何時に集合しますか?"},
                {"0", "11月9日の午後3時に駅前でお願いします。"},
                {"0", "天気が悪いので、傘を持って行ってください。"},
                {"1", "ありがとう!楽しみにしています。"},
                {"0", "うん、わかった!"},
                {"0", "今日は学校で日本語を勉強しました。"},
                {"1", "明日の天気はどうですか?"}, // shares 明日 (bubble 1) and 天気 (bubble 4): shows a saved word getting a second example
        };
        try (PrintStream out = new PrintStream(a[1], "UTF-8")) {
            for (int bi = 0; bi < bubbles.length; bi++) {
                String text = bubbles[bi][1];
                List<Furigana.Word> ws = Furigana.analyze(text);
                StringBuilder sb = new StringBuilder();
                sb.append("{\"id\":").append(bi + 1).append(",\"mine\":").append(bubbles[bi][0].equals("1"))
                        .append(",\"text\":\"").append(esc(text)).append("\",\"label\":\"").append(esc(Furigana.inline(ws)))
                        .append("\",\"ruby\":").append(rubyJson(Furigana.rubySegments(ws), null))
                        .append(",\"words\":[");
                String prev = "";
                boolean first = true;
                for (Furigana.Word w : ws) {
                    if (w.hasKanji && w.reading != null) {
                        String base = w.surface;
                        if (!digits(w.surface.substring(0, 1))) {
                            List<Token> t = tk.tokenize(w.surface);
                            if (!t.isEmpty() && t.get(0).getBaseForm() != null && !"*".equals(t.get(0).getBaseForm())) base = t.get(0).getBaseForm();
                        }
                        String baseReading = w.reading;
                        if (!base.equals(w.surface) && w.parts != null) {
                            StringBuilder kr = new StringBuilder();
                            int kanjiChars = 0;
                            boolean seenKana = false;
                            for (Furigana.Part p : w.parts) {
                                if (p.isKanji() && !seenKana) { kr.append(p.reading); kanjiChars += p.text.length(); } else seenKana = true;
                            }
                            baseReading = kr + toHira(base.substring(Math.min(kanjiChars, base.length())));
                        }
                        boolean unit = (w.surface.length() >= 2 && digits(w.surface.substring(0, w.surface.length() - 1)))
                                || (digits(prev) && "年月日時分秒".contains(w.surface) && w.surface.length() == 1);
                        if (!first) sb.append(',');
                        first = false;
                        sb.append("{\"surface\":\"").append(esc(w.surface)).append("\",\"reading\":\"").append(esc(w.reading))
                                .append("\",\"base\":\"").append(esc(base)).append("\",\"baseReading\":\"").append(esc(baseReading))
                                .append("\",\"unit\":").append(unit).append(",\"parts\":");
                        if (w.parts == null) sb.append("null");
                        else {
                            sb.append('[');
                            for (int i = 0; i < w.parts.size(); i++) {
                                Furigana.Part p = w.parts.get(i);
                                if (i > 0) sb.append(',');
                                sb.append("[\"").append(esc(p.text)).append("\",\"").append(esc(p.reading)).append("\"]");
                            }
                            sb.append(']');
                        }
                        sb.append('}');
                    }
                    prev = w.surface;
                }
                sb.append("]}");
                out.println(sb);
            }
            // example sentences pre-saved in the prototype's word list (the 2nd one pins 日本 to its にっぽん reading
            // so the "same spelling, different reading = separate word" rule is visible)
            // NOTE: IPADIC's default reading of the word 日本 is にっぽん (ニッポン), so the engine alone would show にっぽん
            // for the first sentence too; it is pinned to にほん here (docs/PLAN.md 4.3: built-in reading corrections).
            // the last three have brackets, an emoji and a kaomoji: the sentences the typing practice has to cope with
            String[][] seeds = {{"日本に住んでいます。", "にほん"}, {"日本放送協会のニュースです。", "にっぽん"}, {"今日は楽しかったです(笑)😊", ""},
                    {"【お知らせ】明日の会議は10時からです(^_^)", ""}, {"「いただきます」と言いました。", ""},
                    {"コーヒーとビールをお願いします。", ""}};   // katakana words with the long vowel mark ー
            for (String[] sd : seeds) {
                List<Furigana.Word> ws = Furigana.analyze(sd[0]);
                out.println("{\"seed\":true,\"text\":\"" + esc(sd[0]) + "\",\"ruby\":" + rubyJson(Furigana.rubySegments(ws), sd[1].isEmpty() ? null : sd[1]) + "}");
            }
        }
        System.out.println("wrote " + a[1]);
    }
}
