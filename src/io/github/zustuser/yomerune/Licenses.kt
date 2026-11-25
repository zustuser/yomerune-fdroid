package io.github.zustuser.yomerune

import android.content.Context
import java.io.IOException

/**
 * The "정보 · 라이선스" page. The EDRDG licence wants the acknowledgement of JMdict/KANJIDIC on its own screen of an app, with links
 * to the licence; Kuromoji (Apache 2.0) and the IPADIC notice must travel with the app. The full texts are in assets/NOTICE.txt and
 * assets/LICENSE-Apache-2.0.txt; docs/LICENSES.md has the review. Keep the three in step.
 */
object Licenses {
    /** The materials the app uses, one short line each (the full notice of the third parties is [thirdParty]). */
    @JvmField
    val CREDITS: List<String> = listOf(
        "JMdict · KANJIDIC2: Electronic Dictionary Research and Development Group(EDRDG), CC BY-SA 4.0. 앱 안의 영어 뜻과 한자 읽기 표는 이 파일에서 만든 파생물입니다.",
        "Kuromoji와 IPADIC 사전: Atilika · NAIST, Apache License 2.0과 IPADIC 고지문.",
        "화면은 Jetpack Compose 같은 Apache License 2.0 라이브러리로 만들었습니다.",
        "받을 수 있는 사전: JMdict 번역(EDRDG), JMdict-ko(kongchu2), Jitendex 日中辞典(greyindex), WTY(Wiktionary). 모두 CC BY-SA 4.0이며 각 제작자의 것입니다."
    )

    /** assets/NOTICE.txt, or a short fallback if the asset cannot be read. */
    @JvmStatic
    fun thirdParty(c: Context): String = try {
        c.assets.open("NOTICE.txt").use { String(it.readBytes(), Charsets.UTF_8) }
    } catch (e: IOException) {
        "JMdict/EDICT and KANJIDIC: https://www.edrdg.org/edrdg/licence.html (CC BY-SA 4.0). Kuromoji: Apache License 2.0."
    }
}
