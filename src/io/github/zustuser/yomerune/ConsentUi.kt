package io.github.zustuser.yomerune

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The accessibility disclosure and its pages (docs/PLAY_STORE.md sections 2, 4 and 9, docs/PLAY_UI_PROTOTYPE.md): the screen that comes before the
 * accessibility service can be switched on ([ConsentScreen]), the page under the basic app settings where the answer can be seen and withdrawn
 * ([PrivacyPage]) and the privacy policy ([PolicyPage]). The answer is kept in [Settings] ([Consent]); the service reads nothing without it.
 */
private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

@Composable
private fun DisclosureBlock(title: String, text: String) {
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).background(Ui.card, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 12.dp)) {
        TText(title, 14f, Ui.accent, bold = true)
        TText(text, 13.5f, modifier = Modifier.padding(top = 4.dp), lineHeight = 21f)
    }
}

/** A card with a title and short bullet points (the notice of the accessibility service). */
@Composable
private fun BulletBlock(title: String, items: List<String>) {
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).background(Ui.card, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 12.dp)) {
        TText(title, 14f, Ui.accent, bold = true, modifier = Modifier.padding(bottom = 6.dp))
        for (s in items) BulletLine(s)
    }
}

@Composable
private fun WideButton(label: String, primary: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().padding(top = 8.dp).background(if (primary) Ui.accent else Ui.soft, RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) { TText(label, 15f, if (primary) Ui.onAccent else Ui.ink, bold = true, align = TextAlign.Center) }
}

/** The disclosure at the first start, before the accessibility settings can be opened. [onDone] gets true when the user agreed. */
@Composable
fun ConsentScreen(settings: Settings, onPolicy: () -> Unit, onDone: (Boolean) -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 18.dp, top = 16.dp, end = 18.dp, bottom = 8.dp)) {
            TText("접근성 서비스 사용 안내", 21f, bold = true)
            TText("yomerune은 안드로이드 접근성 서비스로 채팅 화면의 글자를 읽습니다. LINE에서는 후리가나를 보여 주고, 설정에서 켜는 Discord · X · WeChat에서는 문장과 단어를 모아 단어장을 만들게 해 줍니다. 켜기 전에 아래 내용을 확인하고 동의해 주세요.", 14f, Ui.muted, modifier = Modifier.padding(top = 8.dp, bottom = 14.dp), lineHeight = 21f)
            BulletBlock(
                "이 앱의 권한",
                listOf(
                    "접근성 서비스: LINE 채팅방 화면에 보이는 말풍선의 글자와 그 위치를 읽습니다. 설정에서 Discord를 켜면 Discord 채팅 화면, X(트위터)를 켜면 X의 게시물과 DM 화면, WeChat을 켜면 WeChat 채팅 화면도 읽습니다.",
                    "화면 위에 덧그리기: LINE에서는 후리가나와 단어 뜻을 대상 앱 위의 별도 창에 표시하고, Discord · X · WeChat에서는 읽은 문장과 단어를 패널에 보여 줍니다. 읽은 글자는 이를 보여 주고 단어장을 만드는 데만 씁니다.",
                    "이 기기에 저장: ★로 저장한 단어와 문장, 복습 기록, 앱 설정만 이 기기에 저장됩니다.",
                    "인터넷: 사용자가 「받기」를 눌렀을 때 사전 파일을 받는 데만 쓰고, GitHub에만 연결합니다. 그때 보내는 것은 받을 파일의 주소뿐입니다."
                )
            )
            BulletBlock(
                "앱이 사용자에게 하지 않는 것",
                listOf(
                    "읽은 글자를 개발자나 제3자에게 보내지 않습니다.",
                    "메시지를 보내지 않습니다.",
                    "화면을 누르거나 조작하지 않습니다. 대상 앱의 화면을 바꾸지 않고 그 위에 덧그리기만 합니다.",
                    "대상이 아닌 앱의 화면은 읽지 않습니다. 지금 보이는 앱이 무엇인지만 확인합니다.",
                    "광고를 보여 주지 않고, 사용 기록을 모으지 않습니다."
                )
            )
            TText("안드로이드는 접근성 서비스를 켤 때 「화면의 내용을 볼 수 있음」이라고 경고합니다. 위 내용이 이 앱이 하는 전부입니다. 이 앱은 장애인 보조 도구가 아니라 일본어 학습 도구입니다.", 12.5f, Ui.muted, modifier = Modifier.padding(bottom = 10.dp), lineHeight = 19f)
            TText("LINE · LY Corporation · Discord · X · WeChat과 무관한 비공식 앱입니다.", 12.5f, Ui.muted, modifier = Modifier.padding(bottom = 6.dp), lineHeight = 19f)
            Box(Modifier.fillMaxWidth().clickable(onClick = onPolicy).padding(vertical = 10.dp), contentAlignment = Alignment.Center) { TText("개인정보처리방침 보기", 13.5f, Ui.accent) }
            TText("동의하지 않아도 됩니다. 접근성 서비스를 켜는 버튼만 막히고, 문장을 입력하거나 다른 앱에서 글자를 골라(선택 메뉴 · 공유) 단어장을 만들고 퀴즈·타자연습을 쓸 수 있습니다. 동의는 「기본 앱 설정 › 개인정보와 접근성」에서 언제든 철회할 수 있습니다.", 12f, Ui.muted, lineHeight = 18f)
        }
        Column(Modifier.fillMaxWidth().background(Ui.bg).padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 10.dp)) {
            WideButton("동의하고 계속", true) {
                settings.setConsent(Consent.AGREED, today())
                TrViews.toast(context, "동의했습니다", Toast.LENGTH_SHORT).show()
                onDone(true)
            }
            WideButton("동의하지 않음 (단어장만 사용)", false) {
                settings.setConsent(Consent.DECLINED, "")
                TrViews.toast(context, "동의하지 않았습니다. 단어장·퀴즈·타자연습만 사용합니다", Toast.LENGTH_LONG).show()
                onDone(false)
            }
        }
    }
}

/** 「개인정보와 접근성」 under the basic app settings: the answer, what the app reads and stores, the privacy policy, Advanced Protection. */
@Composable
fun PrivacyPage(settings: Settings, onBack: () -> Unit, nav: (String) -> Unit) {
    val context = LocalContext.current
    var ask by remember { mutableStateOf(false) }
    var rev by remember { mutableStateOf(0) }
    rev.let { }
    val consent = settings.consent()
    val label = when (consent) { Consent.AGREED -> "동의함"; Consent.DECLINED -> "동의 안 함"; else -> "확인 전" }
    SubPage("개인정보와 접근성", onBack) {
        Header("접근성 서비스 사용 동의")
        Group {
            row {
                RowItem(
                    "동의 상태", if (consent == Consent.AGREED && settings.consentAt().isNotEmpty()) Tr.k("consent.at", "s", settings.consentAt()) else null,
                    trailing = { TText(label, 14f, if (consent == Consent.AGREED) Ui.accent else Ui.muted, bold = true) }
                )
            }
            row { ActionRow("안내 다시 보기") { nav("consent") } }
            if (consent == Consent.AGREED) {
                row {
                    ActionRow(if (ask) "정말 철회" else "동의 철회", destructive = true) {
                        if (!ask) {
                            ask = true
                        } else {
                            ask = false
                            settings.setConsent(Consent.DECLINED, "")
                            rev++
                            TrViews.toast(context, "동의를 철회했습니다. 접근성 서비스는 아무것도 읽지 않습니다", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
        Footer("동의를 철회하면 접근성 서비스는 아무 글자도 읽지 않고 후리가나도 뜨지 않습니다. 완전히 끄려면 안드로이드 설정의 접근성에서 yomerune을 끄세요. 이 앱의 권한과 하지 않는 것은 「안내 다시 보기」에서 볼 수 있습니다.")
        Header("개인정보처리방침")
        Group {
            row { LinkRow("개인정보처리방침 보기", "앱 안에서 전문을 읽을 수 있습니다") { nav("policy") } }
            row {
                LinkRow("웹 페이지에서 보기", Consent.POLICY_URL) {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Consent.POLICY_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (e: RuntimeException) {
                        TrViews.toast(context, "브라우저를 열지 못했습니다", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        Header("고급 보호 모드 (Android 17)")
        val on = remember { AdvancedProtection.isOn(context) }
        Group {
            row { RowItem("지금 상태", null, trailing = { TText(if (on) "켜짐" else "꺼짐", 14f, if (on) Ui.danger else Ui.accent, bold = true) }) }
        }
        Footer("고급 보호 모드가 켜져 있으면 안드로이드가 접근성 서비스를 막아 후리가나를 표시할 수 없습니다. 이 앱의 문제가 아니라 안드로이드의 제한입니다.")
        Header("비공식 앱")
        Footer("LINE · LY Corporation · Discord · X · WeChat과 무관한 비공식 도구입니다. 대상 앱을 바꾸거나 조작하지 않고, 별도의 창으로 그 위에 덧그립니다.")
    }
}

/** The privacy policy, readable in the app (the same text is in docs/PRIVACY_POLICY.md for a public page). */
@Composable
fun PolicyPage(onBack: () -> Unit) {
    SubPage("개인정보처리방침", onBack) {
        TText("yomerune(이하 「이 앱」)은 개인이 만든 일본어 학습 도구입니다. 이 방침은 이 앱이 어떤 정보를 다루는지 설명합니다. 시행일 2026-11-18.", 13.5f, Ui.muted, modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 14.dp), lineHeight = 21f)
        DisclosureBlock("다루는 정보", "접근성 서비스로 LINE 채팅방(설정에서 켜면 Discord 채팅 화면, X의 게시물과 DM 화면, WeChat 채팅 화면)에 보이는 글자와 위치를 읽습니다. 다른 앱에서 글자를 골라 「yomerune」 메뉴나 공유를 누르면 그 고른 글자만 받아 이 기기 안에서 분석하며, ★로 저장하지 않는 한 저장하지 않고 보내지도 않습니다. 사용자가 ★로 저장한 단어와 문장, 복습 기록, 앱 설정은 이 기기 안에 저장됩니다.")
        DisclosureBlock("하지 않는 것", "읽은 글자와 저장한 내용을 개발자나 제3자에게 보내지 않습니다. 인터넷 권한은 사전을 받는 데만 쓰입니다. 사용자가 「받기」나 「목록 새로고침」을 누를 때만 GitHub에 연결해 사전 파일과 목록을 받고, 그때 GitHub는 요청한 기기의 IP 주소와 받는 파일의 주소를 알 수 있습니다. 읽은 글자나 저장한 단어는 그 연결로 보내지 않습니다. 광고, 사용 기록 수집, 분석 도구가 없습니다. 메시지를 보내거나 화면을 조작하지 않습니다.")
        DisclosureBlock("사용자가 직접 내보내는 것", "CSV, Anki, 백업 파일은 사용자가 직접 만들고 저장 위치를 고릅니다. 그 파일은 사용자가 관리합니다.")
        DisclosureBlock("보관과 삭제", "저장한 내용은 앱 안에서 삭제하거나 앱을 지우면 사라집니다. 자동 클라우드 백업은 꺼져 있습니다.")
        DisclosureBlock("동의와 철회", "접근성 서비스를 쓰려면 첫 실행 때 안내에 동의해야 하고, 「설정 › 개인정보와 접근성」에서 언제든 철회할 수 있습니다. 동의하지 않거나 철회하면 이 앱은 화면의 글자를 읽지 않습니다.")
        DisclosureBlock("Google Play 데이터 보안 요약", "수집하는 데이터: 없음. 공유하는 데이터: 없음. 읽은 글자와 저장한 내용은 이 기기 밖으로 나가지 않습니다. 사전 받기는 사용자가 「받기」를 눌렀을 때만 GitHub에 연결하며, 그 연결은 암호화(https)됩니다. 사용자가 직접 내보내는 CSV · 백업 파일은 전송이 아닙니다.")
        DisclosureBlock("문의", "개발자: zustuser · 문의: zustuser@proton.me")
    }
}
