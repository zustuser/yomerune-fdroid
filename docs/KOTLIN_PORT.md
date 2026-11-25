# 코틀린 · Jetpack Compose 포팅 보고서

브랜치 `feat/kotlin-compose` (기준 `feat/v0.2` @ bf711b4, 프로토타입 Version 37까지 반영). 작성일 2026-11-11. 처음에는 가능성 보고서였고, 이제 **포팅을 마친 결과 보고서**다.

## 1. 결론

| 질문 | 답 | 근거 |
|---|---|---|
| 이 기기(Termux proot, aarch64)에서 코틀린 + Compose 앱을 빌드할 수 있나 | **된다** | Gradle 8.11.1 + AGP 8.7.3 + Kotlin 2.0.21 + Compose BOM 2024.12.01로 APK 생성. 3절 |
| 이전 버전의 데이터가 그대로 이어지나 | **이어진다** (기기 덮어 설치만 미확인) | 같은 DB 스키마·SQL·설정 키, 같은 서명 키. JVM 시험 500개 + 교차 시험 5개 통과. 4절 |
| 전부 포팅했나 | **했다** | `src/`에 자바 파일이 하나도 없다(코틀린 55개 파일). 5절 |
| 전부 Compose인가 | **앱 안 화면은 전부 Compose, 말풍선 위 오버레이는 뷰 기반 코틀린** | 6절. 의도한 구분이다 |
| 프로토타입 37의 기능이 들어갔나 | **들어갔다** | 홈, 타자연습(원문·읽기·로마자, 장음 선택, 스와이프, 오늘 N문장), 타자연습 설정 탭, 말풍선 패널의 내 말풍선 제외. 5절 |

가장 큰 위험은 두 가지다. ① 이 환경에는 기기·에뮬레이터가 없어서 화면(Compose)과 오버레이는 **컴파일과 논리 시험까지만** 했고 눈으로 본 확인은 못 했다. ② 기기에서의 덮어 설치(업그레이드)는 실측하지 못했다.

## 2. 이 브랜치에서 한 일

- 작업 폴더 `/root/yomerune-kotlin`(git worktree), 브랜치 `feat/kotlin-compose`. 원래 폴더(`/root/yomerune`, `feat/v0.2`)는 건드리지 않았다.
- Gradle 프로젝트 추가. 소스·리소스·에셋·매니페스트는 제자리에 두고 Gradle이 그 경로를 읽는다(`app/build.gradle.kts`의 sourceSets가 `../`를 가리킴).
- 단계마다 빌드와 검사를 돌려 깨지지 않는 상태를 유지했다: 순수 로직 → 인프라 → 오버레이 뷰 → 앱 화면(Compose) → 프로토타입 37 기능.
- 코드 구성(모두 `io.github.zustuser.yomerune`):
  - 순수 로직(안드로이드 없이 JVM에서 시험): `Furigana` `Scheduler` `SavedStore`(SQL 그대로) `CardFormat` `BubbleStyle` `Meaning` `RubyJson` `AnkiExport` `PanelState` `RubyLayout` `ColorSetting` `WordCard` `SheetState` `AnkiOptions` `BubbleItem` `Dictionary` `CsvExport` `Tr`/`TrData` 등, 새로 쓴 **`TypingEngine` `TypingOptions`**.
  - 인프라: `Services` `Engine` `AndroidSqlDb` `Licenses` `TrViews` `AppTheme` `Settings`.
  - 앱 화면(Compose): `MainActivity`(홈 + 경로 문자열 `home>settings:2>lang` 내비게이션) `WordsUi` `TypingUi` `SettingsScreens`(3탭과 하위 페이지) `BubbleStylePage` `ExportUi` `QuizActivity`, 공용 부품 `AppUi`.
  - 오버레이·사용자 지정 뷰(뷰 기반 코틀린): `YomeruneService` `PanelView` `ButtonController` `BubbleArt` `PreviewView` `RubyView` `StarView` `SwitchView` `OverlayView` `RubyDraw`.
- 시험 도구: `tools/logiccheck-kt.sh`(기존 JVM 검사 500개 + 타자연습 54개를 코틀린 클래스에 실행), `tools/compat-check.sh` + `CompatCheck.java`(자바 원본 bf711b4와 코틀린 이식본을 같은 SQLite 파일로 교차 시험), `tools/jvmcheck.sh`·`tools/proto_dump.sh`(읽기 엔진 검사와 프로토타입 데이터, 코틀린 클래스 사용으로 갱신). `tools/i18n_table.py`는 `TrData.kt`를 내보낸다.

## 3. 빌드 환경 (실측)

| 항목 | 값 |
|---|---|
| JDK | 17 (`/usr/lib/jvm/java-17-openjdk-arm64`). 기본 JDK 25는 Gradle 8.11이 지원하지 않음 |
| 빌드 도구 | Gradle 8.11.1, AGP 8.7.3, Kotlin 2.0.21 (Compose 컴파일러는 Kotlin 플러그인 `org.jetbrains.kotlin.plugin.compose`) |
| Compose | BOM 2024.12.01 (ui, foundation, material3), activity-compose 1.9.3 |
| aapt2 | SDK의 aapt2는 x86-64용이라 배포판 `aapt2`(`/usr/bin/aapt2`, aarch64)를 `android.aapt2FromMavenOverride`로 지정 |
| SDK | cmdline-tools로 `platforms;android-34`, `build-tools;34.0.0` (436 MB, `/root/android-sdk`) |
| 메모리 | `org.gradle.jvmargs=-Xmx1400m`, `kotlin.compiler.execution.strategy=in-process`, `--no-daemon`. 여유 메모리 약 4 GB에서 완주 |
| 시간 | 전체 코틀린 + Compose 빌드 약 6분(처음 의존성 내려받기 포함 10분대) |
| 디스크 | Gradle 캐시 1.0 GB |
| 산출물 | `app/build/outputs/apk/debug/app-debug.apk` 39.4 MB (기존 수동 빌드 15.7 MB. 디버그 빌드이고 Compose·코틀린 표준 라이브러리가 늘었음. 릴리스 빌드에서 R8로 줄일 수 있음) |

빌드하면서 부딪힌 문제와 해결(코드에 반영됨):

1. kuromoji 두 jar에 같은 `META-INF/CONTRIBUTORS.md`가 있어 패키징 실패 → `packaging.resources.excludes`로 해결.
2. **Gradle(AGP)이 `.gz` 에셋을 풀어서 확장자를 뗀다.** `jmdict_common.db.gz`가 APK에는 `jmdict_common.db`로 들어가 앱이 사전을 못 열 뻔했다 → `Services.dictionaryAsset()`이 두 이름을 모두 열도록 수정.
3. 코틀린은 공개 함수가 자바 **패키지 전용** 클래스를 노출하면 컴파일 오류 → 전부 코틀린으로 옮겨 없어졌다.
4. `0xFFF4F6F9` 같은 색 상수는 코틀린에서 Long이라 `Int` 변환이 필요(`AppPalette` 등에 반영).
5. 자바 `String.split`은 끝의 빈 문자열을 버리고 코틀린은 남긴다 → `dropLastWhile { it.isEmpty() }`로 맞춤. 자바 `trim()`은 공백 이하 문자를 모두 자르므로 `trim { it <= ' ' }`.
6. 이 브랜치는 소스가 코틀린이라 `tools/build.sh`(javac만 사용)와 `tools/logiccheck.sh`는 맞지 않는다. 실행하면 Gradle / `logiccheck-kt.sh`를 쓰라는 안내를 보이고 멈춘다.

## 4. 이전 버전 데이터 호환

앱이 저장하는 것은 세 가지다. 모두 코틀린 이식본이 같은 방식으로 읽고 쓴다.

| 데이터 | 위치 / 규칙 | 호환 방법 | 확인 |
|---|---|---|---|
| 단어장 DB | `databases/saved.db`, `PRAGMA user_version = 3`, 테이블 sentence·vocab·example·review·review_log | `SavedStore.kt`의 DDL·SQL·마이그레이션 단계를 **한 문장도 바꾸지 않고** 옮김. v1→v2→v3 단계, 「더 새 버전이면 거부」, `saved-v{N}.db` 백업 이름 규칙 포함. 프로토타입 37 기능은 읽기 전용 `sentences()`만 추가(스키마 변경 없음) | 4.1 |
| 설정 | SharedPreferences 파일 `settings`, 기존 키 41개(타입과 기본값 포함) | `Settings.kt`가 키·타입·기본값을 그대로 유지. 타자연습용 키 5개만 **추가**(`typing_options` `typing_excluded` `typing_day` `typing_count` `typing_swiped`) | 4.2 |
| 사전 | `files/jmdict_full_3.6.2.db`(에셋에서 풀어낸 사본, 전체 JMdict. 예전 일반어 사본 `jmdict_common_3.6.2.db`는 첫 실행에 지운다) | 같은 추출 코드, 파일 이름만 새 사전으로 | 3절 문제 2, PLAN 4.16 |

그리고 앱 자체의 연속성 조건:

| 조건 | 상태 |
|---|---|
| `applicationId` | 자바 원본과 동일(포팅 당시. 지금의 패키지 이름은 `io.github.zustuser.yomerune`) |
| 서명 키 | 같은 키스토어(`~/.yomerune-debug.keystore`). 인증서 SHA-256 `80dc7cf17cf2c068f329320f70ea0690c1ac1ae6a8fb4a55a3a08822dfc5f304`가 기존 APK와 동일 |
| `versionCode` | 21 (기존 20). 덮어 설치(업그레이드) 가능 |
| `minSdk`/`targetSdk` | 31 / 34 동일, 매니페스트는 기존 파일을 그대로 사용 |

### 4.1 DB 시험 결과 (`tools/logiccheck-kt.sh`, `tools/compat-check.sh`)

1. **기존 JVM 검사 500개가 코틀린 클래스에서 수정 없이 전부 통과** (`ALL OK (500 checks)`). 여기에는 스키마 v1(0.2.x)·v2 고정 DB, 제자리 마이그레이션, 다른 버전 DB 가져오기·병합, 더 새 버전 거부, 되돌리기 시험이 들어 있다. 추가로 타자연습 엔진 시험 54개(`TYPING OK`).
2. 교차 시험(같은 SQLite 파일을 자바 원본과 코틀린 이식본으로 번갈아 열어 비교):

| # | 시험 | 결과 |
|---|---|---|
| 1 | 자바 원본이 쓴 파일을 코틀린이 읽는다 (목록·검색·예문·복습 상태·큐·CSV·통계 48줄) | 답이 모두 같음 |
| 2 | 코틀린과 자바가 각각 같은 수정을 한다 (저장·채점·되돌리기·예문 삭제·단어 삭제와 복원) | 두 파일이 모든 테이블·스키마 문장까지 같음 |
| 3 | 코틀린이 수정한 파일을 자바 원본이 연다 | 같은 답 (**이전 버전 코드로 돌아가도 데이터는 읽힘**) |
| 4 | 스키마 v1 파일을 각각 연다 (마이그레이션) | 결과 파일과 답이 같음, `user_version=3`, 모든 단어에 복습 행이 생김 |

### 4.2 설정 시험 결과

5. 자바 원본의 키 이름·타입·기본값 41개가 코틀린 `Settings`에 모두 그대로 있다(`compat-check.sh` 5번, 새 키는 허용하고 기존 키가 사라지거나 바뀌면 실패).

### 4.3 확인하지 못한 것

- **기기에서 실제 덮어 설치**: 이 환경에는 기기가 없다. 위 조건(같은 id·같은 서명·더 높은 versionCode·같은 DB와 설정)이 모두 맞으므로 이어질 것으로 보지만 실측은 아니다. 권장 절차: ① 현재 앱에서 단어장 CSV 내보내기, ② 같은 키로 서명된 새 APK를 `adb install -r`(또는 파일로 설치), ③ 단어장·복습 기록·설정 확인. 앱 삭제는 하지 않는다(`allowBackup=false`라 삭제하면 데이터가 사라진다).
- **다운그레이드**: 안드로이드가 versionCode가 낮은 APK의 덮어 설치를 막는다. 이전 코드로 돌아가려면 versionCode를 더 높여 다시 빌드해야 한다(DB 자체는 이전 코드가 읽을 수 있음, 시험 3).
- 옛 버전에서 쓰던 설정 중 타자연습 키는 이전 코드가 모른다(무시할 뿐 오류는 없음).

## 5. 포팅 범위와 현황

| 구분 | 상태 | 비고 |
|---|---|---|
| 순수 로직 | **완료** | JVM 검사 500개 + 타자연습 54개 + 교차 시험 5개 통과 |
| 안드로이드 데이터·인프라 | **완료** | `Services` `Engine` `AndroidSqlDb` 등. DB 열기 경로·사전 추출은 그대로 |
| 앱 화면 → Compose | **완료** | 홈, 단어장, 퀴즈, 설정 3탭 + 하위 페이지(언어·괄호·말풍선 패널 방식·정보), 내보내기 대화상자, 타자연습 |
| 오버레이·사용자 지정 뷰 | **코틀린으로 완료(뷰 기반 유지)** | 접근성 서비스 창은 뷰로 둔다. 말풍선 패널은 「내 말풍선」을 제외한 목록만 그린다 |
| 프로토타입 37 기능 | **구현 완료** | 홈 카드와 「오늘 N문장」 배지, 타자연습(원문·읽기·로마자 모드, 모든 철자 인정, 장음 ー 표시·허용 선택, 괄호·이모지·기호 제외, 단위별 노랑·파랑·빨강 배경, 정답이면 자동으로 다음 문장, 회색 입력 글자 눌러 가리기, 좌우 스와이프로 「다시 보지 않기」·「건너뛰기」), 타자연습 설정 탭, 설정 열기는 현재 페이지에 맞는 탭으로 |
| **코틀린 파일 / 자바 파일** | **55 / 0** | |

타자연습 판정은 `TypingEngine`(순수 코틀린, 시험 54개)에 있고, 화면은 그 결과를 그리기만 한다. 로마자는 철자 후보를 모두 받는다(shi/si, tsu/tu, 촉음은 자음 겹침·xtu·ltu, ん은 n/nn/n', ー는 하이픈·모음 반복·생략 중 설정한 것).

## 6. Compose를 쓴 곳, 쓰지 않은 곳

- **쓴 곳**: 앱 안의 화면 전부(홈, 설정 3탭, 단어장, 퀴즈, 내보내기 대화상자, 타자연습).
- **쓰지 않은 곳**: LINE 위에 뜨는 오버레이(글자 위 후리가나, 말풍선 패널). 접근성 서비스의 창에 Compose를 올리려면 `ViewTreeLifecycleOwner`·`SavedStateRegistryOwner` 등을 직접 달아야 하고, 글자 단위 좌표에 그려야 해서 `Canvas`를 직접 쓰는 현재 방식이 맞다.
- 루비 문장(`RubyView`)은 Compose에서 `AndroidView`로 감싸 쓴다(단어장·퀴즈).
- 오버레이에서 여는 뷰 기반 단어장 시트(`SavedWordsActivity`, `SheetLayout`)는 **제거했다**. 패널의 「앱 열기」는 앱의 단어장 페이지(Compose)를 연다. 앱 화면이 앞에 있는 동안 오버레이 창은 숨긴다(`MainActivity`·`QuizActivity`가 `setWordListOpen` 신호를 보냄).

## 7. 위험과 대응

| 위험 | 대응 |
|---|---|
| 화면·오버레이를 눈으로 확인할 수 없음 | 컴파일과 논리 시험까지만 했다. 아래 8절 확인 목록을 기기에서 확인한다 |
| 자바 ↔ 코틀린 규칙 차이로 조용히 달라짐 | 기존 검사 500개를 수정 없이 통과시켜 이식 전후 동작이 같음을 확인(split·trim·Long 리터럴 등 실제로 걸린 차이는 3절) |
| DB·설정 호환이 조용히 깨짐 | `compat-check.sh`를 계속 돌린다. 키·SQL은 이식 시 바꾸지 않는다. 새 설정 키만 추가 |
| 빌드가 느리고 메모리를 많이 씀 | `--no-daemon`, 코틀린 in-process. 다른 JVM(newpipe-mcp 등)이 떠 있으면 메모리가 모자라 SIGSEGV가 난 적이 있어(작업 폴더의 `hs_err_pid*.log`) 큰 빌드 전에 확인 |
| APK가 커짐(39.4 MB) | 릴리스 빌드에서 R8 축소와 에셋 압축 설정 |

코드 정리(`/simplify`)에서 알게 됐지만 손대지 않은 구조적 개선 후보: 설정 객체를 변경 불가 데이터 클래스와 관찰 가능한 상태로 바꾸기(지금은 객체를 고치고 `rev` 카운터를 올려 다시 그림), 내보내기 대화상자를 시작기 한 곳에 모으기, `Services.saved!!` 대신 비동기 저장소 접근자, 타자연습 상태를 `ViewModel`/`rememberSaveable`로 올려 회전·언어 변경에도 유지하기, 접근성 서비스 켜짐 확인을 `ON_RESUME`에서 하기, 두 화면이 각각 문장 전체를 읽는 것을 캐시하기. 동작을 바꾸는 큰 수정이라 별도 작업으로 남긴다.

## 8. 기기에서 확인할 목록

1. 이전 버전 위에 덮어 설치 → 단어장·복습 기록·설정이 그대로인지.
2. 홈 → 단어장·타자연습 카드, 「오늘 N문장」 배지가 정답마다 늘어나는지.
3. 타자연습: 세 모드, 로마자 철자(shi/si, tsu/tu, 촉음, ん, ー 선택), 단위별 색(노랑·파랑·빨강), 회색 줄 눌러 가리기, 좌우 스와이프 안내 문구·그라데이션과 실행 시점.
4. 설정: 기본 앱 설정 / 단어장 설정 / 타자연습 설정 탭, 각 화면의 ⚙가 맞는 탭으로 가는지, 다크 테마·언어 변경 시 화면 재생성.
5. LINE 위 오버레이: 글자 위·아래 줄·덮어쓰기·하이브리드 방식, 내 말풍선 제외, 패널의 「앱 열기」가 앱의 단어장 페이지를 여는지, 앱이 앞에 있는 동안 오버레이가 숨는지.
6. 내보내기(CSV/Anki)와 삭제 후 실행 취소.

## 9. 재현 방법

```bash
# 한 번만: Gradle 8.11.1, Android cmdline-tools + platform 34 + build-tools 34.0.0를 /root 아래에 설치 (이 브랜치의 설정이 기대하는 위치)
# 빌드
cd /root/yomerune-kotlin
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64 ./gradlew :app:assembleDebug --no-daemon
# 이식한 클래스에 기존 JVM 검사 500개 + 타자연습 54개 실행
bash tools/logiccheck-kt.sh
# 자바 원본과 데이터 호환 교차 시험 (OLD_REF 기본값 bf711b4)
bash tools/compat-check.sh
```
`local.properties`(git 제외)에 `sdk.dir=/root/android-sdk`가 필요하고, `gradle.properties`에 aapt2 오버라이드(`/usr/bin/aapt2`)가 들어 있다.
