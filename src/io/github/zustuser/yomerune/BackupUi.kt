package io.github.zustuser.yomerune

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun appVersion(c: Context): String = try {
    c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: ""
} catch (e: Exception) {
    ""
}

private fun appCode(c: Context): Int = try {
    c.packageManager.getPackageInfo(c.packageName, 0).versionCode
} catch (e: Exception) {
    0
}

private fun sizeText(bytes: Int): String = if (bytes >= 1024 * 1024) String.format(Locale.US, "%.1f MB", bytes / 1048576.0) else (bytes / 1024 + 1).toString() + " KB"

/**
 * 「백업 · 복원」 (docs/PLAN.md 4.19), a page under the basic app settings: one compressed file with the saved words (the database: words,
 * sentences, examples, review progress) and every setting and study record of the app; and the way back. The file is written to and read from
 * a place the user chooses (the system file picker), so it can be kept anywhere.
 */
@Composable
fun BackupPage(settings: Settings, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Backup.Contents?>(null) }

    fun say(msg: String) = TrViews.toast(context, msg, Toast.LENGTH_LONG).show()

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val msg = withContext(Dispatchers.IO) {
                try {
                    val app = context.applicationContext
                    val db = Services.snapshotSaved(app)
                    val counts = Services.saved!!.counts()
                    val info = Backup.Info(Backup.FORMAT, SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date()), appVersion(context), counts[0], counts[1], counts[2],
                        SavedStore.VERSION, Backup.SCHEDULER_FSRS, Backup.ALGO_FSRS, appCode(context))
                    val bytes = Backup.build(info, db, settings.allValues())
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) }
                    "백업 파일을 저장했습니다 (" + sizeText(bytes.size) + ")"
                } catch (e: Exception) {
                    "백업하지 못했습니다: " + e.message
                }
            }
            busy = false
            say(msg)
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val read = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)!!.use { Backup.read(it) }
                } catch (e: Exception) {
                    e
                }
            }
            busy = false
            if (read is Backup.Contents) pending = read else say("복원하지 못했습니다: " + (read as Exception).message)
        }
    }

    SubPage("백업 · 복원", onBack) {
        Header("백업")
        Group {
            row { ActionRow(if (busy) "처리하는 중…" else "백업 파일 만들기") { if (!busy) save.launch("yomerune-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".zip") } }
        }
        Footer("저장한 단어·예문·복습 진도와 앱의 모든 설정(학습 기록, 하루 목표, 다시 보지 않는 단어 포함)을 파일 하나에 담습니다. 파일은 압축(zip)되어 작게 저장되고, 저장할 곳은 직접 고릅니다. 사전은 앱에 들어 있어서 담지 않습니다.")
        Footer("Google Play 버전은 서명이 달라 지금 쓰는 앱 위에 덮어쓰기 설치가 되지 않습니다. 옮기려면 먼저 이 앱에서 백업 파일을 만들고, 새 앱에서 「백업 파일에서 복원」을 하세요.")
        Header("복원")
        Group {
            row { ActionRow(if (busy) "처리하는 중…" else "백업 파일에서 복원", destructive = true) { if (!busy) pick.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) } }
        }
        Footer("복원하면 지금의 단어장과 설정이 백업 파일의 내용으로 바뀝니다. 파일을 고르면 내용을 먼저 보여 주고 한 번 더 묻습니다.")
    }

    val p = pending
    if (p != null) {
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { TText("이 백업으로 복원할까요?", 18f, bold = true) },
            text = {
                Column {
                    TText("만든 때 " + p.info.created + (if (p.info.app.isNotEmpty()) " · 앱 " + p.info.app else ""), 14f)
                    TText("단어 ${p.info.words}개 · 문장 ${p.info.sentences}개 · 예문 ${p.info.examples}개", 14f)
                    // the version of the file: its format, its database and the review scheme (a file of format 1 has no version of its own: it was read from its database)
                    TText(
                        Tr.k(
                            "backup.version", "n1", p.info.format.toString(), "n2", if (p.info.dbVersion > 0) p.info.dbVersion.toString() else "?",
                            "s", Tr.t(if (p.info.scheduler == Backup.SCHEDULER_FSRS) "FSRS-6 (Anki)" else if (p.info.scheduler == Backup.SCHEDULER_LEITNER) "이전 방식 (Leitner 상자)" else "알 수 없음")
                        ), 13f, Ui.muted
                    )
                    if (p.info.inferred) TText("버전 정보가 없는 옛 백업입니다. 파일 안의 단어장 데이터에서 버전을 확인했습니다", 13f, Ui.muted)
                    if (p.info.dbVersion in 1 until SavedStore.VERSION) {
                        TText(Tr.k("backup.upgrade", "n", SavedStore.VERSION.toString()), 13f, Ui.muted)
                    }
                    TText("\n지금의 단어장과 설정은 이 백업의 내용으로 바뀌고, 복원이 끝나면 앱이 다시 열립니다. 되돌릴 수 없으니 필요하면 먼저 지금의 백업을 만들어 두세요.", 13f)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val c = p
                    pending = null
                    busy = true
                    scope.launch {
                        val err = withContext(Dispatchers.IO) {
                            try {
                                Services.restoreSaved(context.applicationContext, c.db)
                                settings.replaceAll(c.prefs)
                                // the settings of the backup (the wanted retention ...) count: a database of the old scheme is worked out again with them
                                Services.saved?.let {
                                    it.fsrs = settings.fsrsConfig()
                                    if (c.info.dbVersion < 4) it.rescheduleAll()
                                }
                                null
                            } catch (e: Exception) {
                                e.message ?: e.toString()
                            }
                        }
                        busy = false
                        if (err == null) {
                            say("복원했습니다")
                            (context as? Activity)?.recreate() // the language, the theme and every screen read the restored settings
                        } else {
                            say("복원하지 못했습니다: $err")
                        }
                    }
                }) { Text(Tr.t("복원"), color = Ui.danger) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(Tr.t("취소")) } }
        )
    }
}
