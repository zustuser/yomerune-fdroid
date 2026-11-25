import io.github.zustuser.yomerune.Furigana;

import java.io.FileInputStream;
import java.util.List;

/** JVM-side check of the reading engine: java -cp ... Check kanji_readings.tsv */
public class Check {
    public static void main(String[] a) throws Exception {
        long t0 = System.currentTimeMillis();
        try (FileInputStream in = new FileInputStream(a[0])) {
            Furigana.init(in);
        }
        System.out.println("init ms: " + (System.currentTimeMillis() - t0));
        String[] samples = {
                "今日は学校に行きます。",
                "明日の予定を確認してください",
                "お願いします、食べました",
                "東京タワーに発表を聞きに行った",
                "人々の思い出と大人の事情",
                "日本語を勉強しています",
                "一緒に昼ご飯を食べない?",
                "2026年11月9日、午後3時に集合"
        };
        // ruby segments must concatenate back to the analyzed text (docs/PLAN.md 4.5.3); includes spaces/newlines/emoji
        String[] rubyCases = {"今日は 天気が\nいい", "学校ABC123です", "😀今日は晴れ", "ありがとう!", "一緒に昼ご飯を食べない?", "11月9日の午後3時"};
        for (String s : samples) {
            StringBuilder joined = new StringBuilder();
            for (String[] seg : Furigana.rubySegments(Furigana.analyze(s))) joined.append(seg[0]);
            if (!joined.toString().equals(s)) throw new AssertionError("ruby coverage broken: " + s + " -> " + joined);
        }
        for (String s : rubyCases) {
            StringBuilder joined = new StringBuilder();
            StringBuilder show = new StringBuilder();
            for (String[] seg : Furigana.rubySegments(Furigana.analyze(s))) {
                joined.append(seg[0]);
                show.append('[').append(seg[0]).append(seg[1].isEmpty() ? "" : "|" + seg[1]).append(']');
            }
            System.out.println("ruby " + (joined.toString().equals(s) ? "OK  " : "LOST") + " " + show.toString().replace("\n", "\\n"));
        }
        for (String s : samples) {
            List<Furigana.Word> ws = Furigana.analyze(s);
            System.out.println(s + "\n  -> " + Furigana.inline(ws));
            for (Furigana.Word w : ws) {
                if (!w.hasKanji) continue;
                StringBuilder sb = new StringBuilder("     " + w.surface + " = " + w.reading + "  ");
                if (w.parts == null) {
                    sb.append("[no per-kanji split]");
                } else {
                    for (Furigana.Part p : w.parts) sb.append(p.isKanji() ? p.text + "=" + p.reading + " " : "");
                }
                System.out.println(sb);
            }
        }
    }
}
