package io.github.zustuser.yomerune

/**
 * Meaning of a dictionary entry (JMdict): short part-of-speech label and up to three senses. [senses] are shown (in the language chosen under
 * "other language dictionaries" when its pack has the entry, else English); [english] are always the English ones.
 */
class Meaning @JvmOverloads constructor(
    @JvmField val jmdictId: Long, @JvmField val pos: String?, @JvmField val senses: List<String>, @JvmField val english: List<String> = senses
) {
    /** What is stored with a saved word: the first two English senses (docs/PLAN.md 4.5.2), whatever language is shown. */
    fun snapshot(): String = english.take(2).joinToString("; ")

    companion object {
        /** Parses the "1. a, b | 2. c" text stored by tools/make_jmdict_db.py. */
        @JvmStatic
        fun parseSenses(gloss: String): List<String> {
            val out = ArrayList<String>()
            for (s in gloss.split(" | ")) {
                val t = s.replaceFirst(Regex("^\\d+\\.\\s*"), "").trim { it <= ' ' } // like Java's trim(): characters up to the space
                if (t.isNotEmpty() && out.size < 3) out.add(t)
            }
            return out
        }

        /**
         * Short Korean label for JMdict part-of-speech tags (comma separated codes of the first sense). Every JMdict tag has a label here and
         * in the language files (assets/lang), so the part of speech is shown in the chosen language; a tag nobody mapped becomes "기타", never the raw code.
         */
        @JvmStatic
        fun posLabel(codes: String?): String {
            if (codes == null || codes.isEmpty()) return ""
            val cs = codes.split(",")
            for (c in cs) if (c.startsWith("v5")) return "동사(5단)"
            var fallback = ""
            for (c in cs) {
                val label = label(c)
                if (label != null) {
                    if (c != "vt" && c != "vi") return label
                    if (fallback.isEmpty()) fallback = label
                }
            }
            return fallback.ifEmpty { "기타" }
        }

        /** The label for one tag, or null when it is not a known JMdict tag. */
        @JvmStatic
        fun label(c: String): String? {
            if (c.startsWith("v5")) return "동사(5단)"
            if (c.startsWith("vs-")) return "する동사"
            if (c.startsWith("v2") || c.startsWith("v4")) return "동사(고어)"
            return when (c) {
                "n" -> "명사"
                "n-adv" -> "명사(부사적)"
                "n-t" -> "명사(시간)"
                "n-pr" -> "고유명사"
                "n-pref" -> "명사(접두)"
                "n-suf" -> "명사(접미)"
                "pn" -> "대명사"
                "num" -> "수사"
                "ctr" -> "조수사"
                "pref" -> "접두사"
                "suf" -> "접미사"
                "prt" -> "조사"
                "conj" -> "접속사"
                "int" -> "감탄사"
                "exp" -> "관용구"
                "adv" -> "부사"
                "adv-to" -> "부사(と)"
                "aux", "aux-v" -> "조동사"
                "aux-adj" -> "조동사(형용사형)"
                "cop" -> "연결사(だ)"
                "adj-i" -> "い형용사"
                "adj-ix" -> "い형용사(いい)"
                "adj-na" -> "な형용사"
                "adj-no" -> "の형용사"
                "adj-pn" -> "연체사"
                "adj-t" -> "たる형용사"
                "adj-f" -> "명사 수식어"
                "adj-ku", "adj-shiku", "adj-kari", "adj-nari" -> "형용사(고어)"
                "v1", "v1-s" -> "동사(1단)"
                "vs" -> "する동사"
                "vk" -> "동사(来る)"
                "vz" -> "ずる동사"
                "vn" -> "동사(ぬ)"
                "vr" -> "동사(る)"
                "v-unspec" -> "동사"
                "vt" -> "타동사"
                "vi" -> "자동사"
                "unc" -> "분류 없음"
                else -> null
            }
        }
    }
}
