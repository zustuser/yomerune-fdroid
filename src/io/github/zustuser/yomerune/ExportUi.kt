package io.github.zustuser.yomerune

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The text of an export file and what it contains (for the message after saving). */
class ExportFile(val content: String, val what: String)

/** Builds the export of the saved words (docs/PLAN.md 4.7): plain CSV, or an Anki import file. Pure text work on the stored data. */
object ExportWriter {
    @JvmStatic
    fun build(store: SavedStore, o: AnkiOptions): ExportFile {
        if (o.isAnki()) {
            val vs = store.list(null, false).reversed() // oldest first
            val entries = vs.map { AnkiExport.Entry(it, store.examples(it.id)) }
            return ExportFile(AnkiExport.build(entries, o), "Anki 노트 " + AnkiExport.noteCount(entries, o) + "개")
        }
        val rows = store.csvRows()
        return ExportFile(CsvExport.build(rows), "CSV " + rows.size + "행")
    }

    @JvmStatic
    fun fileName(o: AnkiOptions): String =
        "yomerune-" + (if (o.isAnki()) "anki" else "words") + "-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + "." + o.extension()
}

@Composable
private fun RadioGroupBlock(title: String, labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
    TText(title, 12.5f, Ui.muted, bold = true, modifier = Modifier.padding(top = 12.dp))
    labels.forEachIndexed { i, l -> RadioRow(l, i == selected) { onPick(i) } }
}

@Composable
private fun CheckLine(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        TickBox(on, 20.dp)
        TText(label, 13.5f, modifier = Modifier.padding(start = 10.dp))
    }
}

/** The export dialog: format, front, brackets, back, separator, file type; then the file is chosen and written. */
@Composable
fun ExportDialog(settings: Settings, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var o by remember { mutableStateOf(settings.exportOptions()) }
    var pending by remember { mutableStateOf<AnkiOptions?>(null) }
    // the dialog is hidden once the file is being chosen, but it stays in the composition until the result is back (the launcher lives in it)
    var show by remember { mutableStateOf(true) }
    fun upd(f: (AnkiOptions) -> Unit) {
        val n = o.copy()
        f(n)
        o = n
    }

    fun write(uri: Uri?) {
        val opts = pending
        pending = null
        if (uri == null || opts == null) {
            onDismiss()
            return
        }
        scope.launch {
            val msg = withContext(Dispatchers.IO) {
                try {
                    Services.ensureSaved()
                    val f = ExportWriter.build(Services.saved!!, opts)
                    context.contentResolver.openOutputStream(uri)!!.use { it.write(f.content.toByteArray(Charsets.UTF_8)) }
                    f.what + (if (opts.isAnki()) "를" else "을") + " 저장했습니다."
                } catch (e: Exception) {
                    "내보내지 못했습니다: " + e.message
                }
            }
            TrViews.toast(context, msg, Toast.LENGTH_LONG).show()
            onDismiss()
        }
    }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { write(it) }
    val txtLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { write(it) }

    if (show) AlertDialog(
        onDismissRequest = onDismiss,
        title = { TText("내보내기", 18f, bold = true) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                RadioGroupBlock(
                    "형식", listOf("기본 CSV (문장, 단어, 후리가나, 영어 뜻)", "Anki 기본 노트 (Basic, 카드 템플릿 수정 불필요)", "Anki yomerune 노트 (필드 분리, 템플릿 필요)"), o.format
                ) { i -> upd { it.format = i } }
                if (o.isAnki()) {
                    if (o.format == AnkiOptions.BASIC) {
                        RadioGroupBlock("앞면", listOf("예문 (단어를 괄호로 표시)", "단어만", "단어 + 예문"), o.front) { i -> upd { it.front = i } }
                    }
                    RadioGroupBlock("괄호 모양 (문장에서 단어를 표시)", CardFormat.BRACKET_NAMES.toList(), o.bracket) { i -> upd { it.bracket = i } }
                    RadioGroupBlock("노트 단위", listOf("단어당 1장 (앞면 = 가장 최근 예문)", "예문당 1장"), if (o.perExample) 1 else 0) { i -> upd { it.perExample = i == 1 } }
                    if (!o.perExample) {
                        RadioGroupBlock("뒷면의 다른 예문", listOf("모두", "최대 3개", "끔"), if (o.others < 0) 0 else if (o.others == 0) 2 else 1) { i ->
                            upd { it.others = if (i == 0) -1 else if (i == 1) 3 else 0 }
                        }
                    }
                    if (o.format == AnkiOptions.BASIC) {
                        TText("뒷면 구성", 12.5f, Ui.muted, bold = true, modifier = Modifier.padding(top = 12.dp))
                        CheckLine("읽기", o.backReading) { v -> upd { it.backReading = v } }
                        CheckLine("영어 뜻", o.backMeaning) { v -> upd { it.backMeaning = v } }
                        CheckLine("예문 (후리가나)", o.backSentence) { v -> upd { it.backSentence = v } }
                        CheckLine("문장 속 형태 (활용형일 때)", o.backForm) { v -> upd { it.backForm = v } }
                    }
                    CheckLine("뒷면 예문에도 같은 괄호 표시", o.backMark) { v -> upd { it.backMark = v } }
                    RadioGroupBlock("구분자", listOf("쉼표", "탭"), if (o.tab) 1 else 0) { i -> upd { it.tab = i == 1 } }
                    CheckLine("머리글 줄 포함 (#separator, #html, #guid …)", o.header) { v -> upd { it.header = v } }
                    if (o.format == AnkiOptions.YOMERUNE) {
                        TText("yomerune 노트는 Anki에서 노트 타입을 한 번 만들어야 합니다.\n필드: Sentence, WordFurigana, Meaning, OtherExamples", 12f, Ui.muted, modifier = Modifier.padding(top = 10.dp))
                        Chip("카드 템플릿 복사", modifier = Modifier.padding(top = 8.dp)) {
                            val text = Tr.t("필드") + ": " + AnkiExport.YOMERUNE_FIELDS.joinToString(", ") + "\n\n" + Tr.t("앞면") + ":\n" + AnkiExport.TEMPLATE_FRONT + "\n\n" + Tr.t("뒷면") + ":\n" + AnkiExport.TEMPLATE_BACK
                            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("yomerune template", text))
                            TrViews.toast(context, "앞면·뒷면 템플릿을 복사했습니다.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                RadioGroupBlock("파일 확장자", listOf(".csv", ".txt (내용은 같음)"), if (o.txt) 1 else 0) { i -> upd { it.txt = i == 1 } }
            }
        },
        confirmButton = {
            Column(Modifier.clickable {
                settings.setExportOptions(o)
                pending = o
                val name = ExportWriter.fileName(o)
                show = false
                if (o.txt) txtLauncher.launch(name) else csvLauncher.launch(name)
            }.padding(12.dp)) { TText("내보내기", 15f, Ui.accent, bold = true) }
        },
        dismissButton = { Column(Modifier.clickable(onClick = onDismiss).padding(12.dp)) { TText("취소", 15f, Ui.muted) } }
    )
}
