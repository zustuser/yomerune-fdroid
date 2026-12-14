package io.github.zustuser.yomerune

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 「다른 언어 사전」 (docs/JMDICT_LANGS_PLAN.md), a page under the basic app settings: choose the language of the meanings, download the dictionary
 * of a language with one tap (docs/DICT_AUTODOWNLOAD_PLAN.md: the list is the catalog of the app, or the newer one of the repository on GitHub; the file is
 * checked against its SHA-256 and imported) and import a zip file by hand (also the `jmdict-all` file, which has every language at once). The network is used
 * only for these taps. Under it the unofficial dictionaries (community dictionaries made from JMdict, in the Yomitan format, docs/JMDICT_LANGS_PLAN.md
 * section 9) with an "AI" label where an AI wrote the meanings.
 */
@Composable
fun DictLangPage(settings: Settings, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rev by remember { mutableIntStateOf(0) }
    rev.let { }
    var busy by remember { mutableStateOf("") } // "zip" while a file is imported, "" when nothing runs
    var status by remember { mutableStateOf("") }
    var askDelete by remember { mutableStateOf("") }
    var catalog by remember { mutableStateOf(DictLangs.catalog(context)) }
    var downloading by remember { mutableStateOf("") } // the id of the dictionary that is being downloaded
    var percent by remember { mutableIntStateOf(0) }
    var search by remember { mutableIntStateOf(settings.meaningSearch()) }
    val cancel = remember { AtomicBoolean(false) }
    val installed by produceState(emptyList<GlossPack.Info>(), rev) { value = withContext(Dispatchers.IO) { DictLangs.installed(context) } }
    val active = settings.glossLang().let { a -> if (a == "eng" || installed.any { it.lang == a } || installed.isEmpty()) a else "eng" }

    fun say(msg: String) = TrViews.toast(context, msg, Toast.LENGTH_LONG).show()

    fun choose(code: String) {
        settings.setGlossLang(code)
        scope.launch {
            withContext(Dispatchers.IO) { DictLangs.apply(context.applicationContext, code) }
            rev++
        }
    }

    /** Whether no import, download or refresh runs (one at a time). */
    fun idle() = busy.isEmpty() && downloading.isEmpty()

    /** Makes the packs of a dictionary file ([open] gives its bytes), telling the progress; the result is the dictionaries that came in, or why it failed. */
    fun importFrom(open: () -> java.io.InputStream): Result<List<GlossPack.Info>> {
        busy = "zip"
        status = Tr.k("dict.parsing", "n", "0")
        return runCatching {
            open().use { input -> DictLangs.importPacks(context.applicationContext, input, null, settings.glossLang()) { n -> status = Tr.k("dict.parsing", "n", n.toString()) } }
        }
    }

    /** Says what came of an import or a download (the dictionaries that came in, or [failed] and the reason) and draws the page again. */
    fun finish(result: Result<List<GlossPack.Info>>, failed: String) {
        downloading = ""
        busy = ""
        status = ""
        result.onSuccess { infos ->
            say(Tr.k("dict.imported", "n", infos.size.toString(), "s", infos.joinToString(", ") { GlossPack.nameOf(it.lang) }))
        }.onFailure { x ->
            val why = x.message ?: x.toString()
            say(if (why == "취소했습니다") Tr.t(why) else Tr.t(failed) + ": " + Tr.t(why))
        }
        rev++
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) { importFrom { context.contentResolver.openInputStream(uri)!! } }
            finish(result, "사전을 가져오지 못했습니다")
        }
    }

    /**
     * 「받기」: downloads the file of a catalog entry (https, GitHub only, SHA-256 checked: [DictDownloader]) into the cache, imports it like a file the user
     * picked, and deletes it. The only thing the network is used for besides the catalog.
     */
    fun download(e: DictEntry) {
        if (!idle()) return
        downloading = e.id
        percent = 0
        cancel.set(false)
        scope.launch {
            val file = File(context.applicationContext.cacheDir, "dict-download/" + e.id + ".zip")
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    DictDownloader.download(DictDownloader.real, e, file, { cancel.get() }) { n, len -> percent = (n * 100 / (if (len > 0) len else e.size)).toInt().coerceIn(0, 100) }
                    importFrom { file.inputStream() }.getOrThrow()
                }.also { file.delete() }
            }
            finish(result, "사전을 받지 못했습니다")
        }
    }

    /** 「목록 새로고침」: gets catalog.json of the repository on GitHub, and keeps it when it reads as a catalog and is not older than the one of the app. */
    fun refreshCatalog() {
        if (!idle()) return
        busy = "catalog"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    DictLangs.saveCatalog(context.applicationContext, DictDownloader.fetchCatalog(DictDownloader.real).first)
                    DictLangs.catalog(context.applicationContext)
                }
            }
            busy = ""
            result.onSuccess {
                catalog = it
                say(Tr.k("dict.catalog.ok", "n", it.entries.size.toString(), "s", it.updated))
            }.onFailure { say(Tr.t("목록을 받지 못했습니다") + ": " + Tr.t(it.message ?: it.toString())) }
        }
    }

    fun deletePack(code: String) {
        scope.launch {
            withContext(Dispatchers.IO) { DictLangs.delete(context.applicationContext, code, settings.glossLang()) }
            if (settings.glossLang() == code) settings.setGlossLang("eng")
            rev++
        }
    }

    /** The right end of a dictionary row: 「받기」, the percent with 「취소」 while it downloads, 「삭제」 (two taps) once it is installed. */
    @Composable
    fun downloadButton(e: DictEntry, have: Boolean) {
        if (downloading == e.id) {
            Row {
                TText(if (percent in 1..99) "$percent%" else "…", 14f, Ui.muted)
                Spacer(Modifier.width(8.dp))
                Chip("취소") { cancel.set(true) }
            }
        } else if (askDelete == e.code) {
            Chip("정말 삭제", danger = true) {
                askDelete = ""
                deletePack(e.code)
            }
        } else if (have) {
            Chip("삭제", danger = true) { askDelete = e.code }
        } else {
            Chip("받기") { download(e) }
        }
    }

    /** The rows of the dictionaries of the catalog: the official ones of JMdict, or the community ones (made by somebody else from JMdict). */
    fun dictRows(community: Boolean): GroupScope.() -> Unit = {
        for (e in catalog.entries.filter { it.community() == community }) {
            val have = installed.firstOrNull { it.lang == e.code && it.unofficial == community }
            row {
                val content: @Composable () -> Unit = {
                    RowItem(
                        e.name,
                        if (have != null) (if (community) e.project + " · " else "") + packInfo(have)
                        else listOfNotNull(
                            e.project.takeIf { community }, Tr.t("AI 번역").takeIf { e.ai }, e.license.takeIf { community && it.isNotEmpty() },
                            Tr.k("dict.size", "s", String.format(Locale.US, "%.1f", e.size / 1048576.0))
                        ).joinToString(" · "),
                        trailing = {
                            Row {
                                if (e.ai) {
                                    TText("AI", 13f, Ui.ink, bold = true)
                                    Spacer(Modifier.width(10.dp))
                                }
                                downloadButton(e, have != null)
                            }
                        }
                    )
                }
                // a dictionary that is installed is deleted by swiping its row to the left, like a word in the word list
                if (have != null) {
                    SwipeCard(leftLabel = "삭제", onLeft = { deletePack(e.code) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(0.dp)) { content() }
                } else {
                    content()
                }
            }
        }
    }

    SubPage("다른 언어 사전", onBack) {
        Header("뜻 표시 언어")
        Group {
            row { RowItem("English", "앱에 들어 있는 기본 사전", onClick = { choose("eng") }, trailing = { if (active == "eng") TText("사용 중", 14f, Ui.accent, bold = true) }) }
            for (i in installed) {
                row {
                    RowItem(
                        GlossPack.nameOf(i.lang), packInfo(i), onClick = { choose(i.lang) },
                        trailing = {
                            Row {
                                if (i.ai) TText("AI", 13f, Ui.ink, bold = true)
                                if (i.ai && active == i.lang) Spacer(Modifier.width(10.dp))
                                if (active == i.lang) TText("사용 중", 14f, Ui.accent, bold = true)
                            }
                        }
                    )
                }
            }
        }
        Footer("고른 언어의 뜻이 없는 단어는 영어 뜻으로 보입니다. 오버레이 패널, 단어장, 퀴즈에 적용됩니다. 단어를 저장할 때 적히는 뜻과 내보내기(CSV · Anki)는 늘 영어입니다")

        Header("뜻 검색")
        Group {
            row {
                ChoiceRow(
                    "단어장에서 뜻으로 찾을 때", "단어는 영어 뜻으로 저장되지만, 받아 둔 사전의 뜻으로도 찾을 수 있습니다. 다른 언어로 찾은 단어에는 그 언어 이름이 붙습니다",
                    listOf("설치한 모든 사전", "뜻 표시 언어만", "영어만"), search
                ) {
                    search = it
                    settings.setMeaningSearch(it)
                }
            }
        }
        Footer("예: 한국어 사전을 받았다면 단어장에서 「계획」을 검색해 「予定」을 찾습니다. 영어 뜻은 어느 쪽을 골라도 늘 함께 찾습니다")

        Header("사전 받기")
        Group(dictRows(false))
        Header("비공식 사전")
        Group(dictRows(true))
        Footer("커뮤니티가 JMdict로 만든 사전입니다. 공식 사전이 아니라서 내용을 보증하지 않습니다. AI가 번역한 사전은 목록에 「AI」 표시가 붙습니다. 같은 언어의 공식 사전이 있으면 새로 가져온 사전으로 바뀝니다")
        if (busy.isNotEmpty() && status.isNotEmpty()) Footer(status)
        Group {
            row { ActionRow(if (busy == "catalog") "목록을 받는 중…" else "목록 새로고침") { refreshCatalog() } }
            row { ActionRow(if (busy == "zip") "처리하는 중…" else "zip 파일에서 가져오기") { if (idle()) pick.launch(arrayOf("application/zip", "application/octet-stream", "application/json", "*/*")) } }
        }
        Footer("「받기」를 누르면 GitHub에서 그 사전 파일을 받고, 크기와 SHA-256이 목록과 같을 때만 가져옵니다. 인터넷은 「받기」와 「목록 새로고침」을 눌렀을 때만 쓰고, 연결하는 곳은 GitHub뿐이며, 채팅이나 화면에서 읽은 글자는 보내지 않습니다. 「목록 새로고침」은 사전 목록(zustuser/yomerune-dicts)을 새로 받습니다. 직접 받은 파일은 「zip 파일에서 가져오기」로 가져오고, jmdict-all 파일을 가져오면 모든 언어가 한 번에 들어옵니다. 공식 사전은 JMdict(EDRDG, CC BY-SA 4.0)입니다")

        // how the data is applied and what a dictionary file has to look like (the rules of GlossPack and Dictionary)
        Header("적용 기준")
        BulletList(
            listOf(
                "찾는 방법: 단어의 JMdict 항목 번호(id)로만 찾습니다. 글자나 읽기로는 맞추지 않습니다.",
                "뜻이 없으면: 고른 언어의 사전에 그 항목이 없으면 영어 뜻을 보입니다.",
                "보이는 양: 항목마다 뜻을 최대 4개까지 담고 화면에는 3개까지 보입니다. 같은 풀이는 한 번만 담습니다.",
                "그대로인 것: 품사 이름은 앱 언어로 나오고, 저장되는 뜻과 내보내기(CSV · Anki)는 늘 영어입니다."
            )
        )
        Header("사전 파일 형식")
        CardBox {
            Column(Modifier.padding(vertical = 4.dp)) {
                BulletLine("파일: jmdict-simplified의 jmdict-언어-….json.zip(zip 안에 .json 하나) 또는 압축하지 않은 .json입니다. jmdict-all을 가져오면 모든 언어가 한 번에 들어옵니다.")
                Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    TText("꼭 있어야 하는 구조", 13.5f, bold = true)
                    Text(
                        "{\"words\": [\n  {\"id\": \"1000010\",\n   \"sense\": [\n     {\"gloss\": [\n       {\"lang\": \"fre\", \"text\": \"plan\"}\n     ]}\n   ]}\n]}",
                        Modifier.padding(top = 6.dp), fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Ui.muted, lineHeight = 16.sp
                    )
                }
                for (s in listOf(
                    "언어 코드: gloss의 lang은 3글자 코드(fre, ger, spa …)입니다. eng이거나 없으면 영어라서 가져오지 않습니다.",
                    "Yomitan 형식(비공식): index.json 다음에 term_bank_….json이 있는 Yomitan 사전도 가져옵니다. JMdict로 만든 일본어 → 다른 언어 사전이어야 하고, 항목의 sequence(7번째 값)가 JMdict 항목 번호와 같아야 합니다.",
                    "AI 표시: 설명(description)에 AI·LLM·기계 번역이라고 적혀 있거나 앱이 아는 AI 번역 사전이면 목록에 「AI」가 붙고, 아무 말도 없는 비공식 사전은 「비공식」으로 보입니다. AI 번역은 틀릴 수 있습니다.",
                    "가져오지 않는 파일: words가 없는 파일(한자 사전 등), 영어 풀이뿐인 파일, 깨졌거나 중간에 끝난 JSON입니다. 이유를 보여 주고, 이미 깔린 사전은 그대로입니다.",
                    "앱 안의 저장 모양: 언어마다 작은 데이터베이스 파일 하나(항목 번호 → 풀이)로 바꿔 저장하고, 원본 zip은 보관하지 않습니다."
                )) BulletLine(s)
            }
        }
    }
}

/** The line under a pack: how many meanings and when, and for an unofficial one what it is (AI made or not) and its license. */
private fun packInfo(i: GlossPack.Info): String {
    val base = Tr.k("dict.pack.info", "n", i.entries.toString(), "s", i.dictDate.ifEmpty { "-" })
    if (!i.unofficial) return base
    return listOfNotNull(base, if (i.ai) Tr.t("AI 번역") else Tr.t("비공식"), i.license.takeIf { it.isNotEmpty() }?.let { it.substringBefore(',').take(24) }).joinToString(" · ")
}
