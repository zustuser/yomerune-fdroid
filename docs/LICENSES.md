# 라이선스·약관 점검 (2026-11-10, 0.4.0)

> **0.18.0부터 앱에 `INTERNET` 권한이 있다**(사전 받기 전용, GitHub에만 연결: docs/DICT_AUTODOWNLOAD_PLAN.md §4). 아래의 「인터넷 권한 없음」은 0.17.x까지의 설명이다.

개인용 앱(비공개 저장소, 직접 설치)이고 법률 자문이 아니다. 원문을 직접 읽고 확인한 내용과, 확인하지 못한 것을 구분해 적는다.

## 결론

| 질문 | 결론 |
|---|---|
| 사전·분석기 제공자(EDRDG, Atilika, NAIST/ICOT)와 문제가 생기는가 | **생기지 않는다.** 세 곳 모두 영리·비영리 사용을 막지 않고 조건은 **표기와 고지**다. 이번에 빠져 있던 고지를 채웠다(아래 표). |
| LINE(LY Corporation)과 문제가 생기는가 | **라이선스 문제는 없지만 약관 위반으로 볼 여지가 두 군데 있다.** ① 앱 분석(역공학) ② 접근성으로 화면을 읽는 자동화. 개인 사용 범위에서 현실적인 위험은 **LINE의 이용 제한**이지 소송이 아니다. 배포하면 위험이 커진다. |
| 지금 고쳐야 할 것이 있었는가 | **있었다.** ① APK에 Kuromoji(Apache 2.0)·IPADIC 고지문이 없었다 ② JMdict 출처 표기 문구가 "확정 예정"이었다 ③ 앱 이름에 LINE 상표가 들어 있었다. 모두 0.4.0에서 고쳤다. |

## 1. APK에 들어가는 것

| 구성요소 | 라이선스 | 의무 | 상태 |
|---|---|---|---|
| **Kuromoji 0.9.0** (`kuromoji-core`, `kuromoji-ipadic`) | Apache License 2.0 | 배포할 때 **라이선스 사본과 NOTICE를 함께** 준다 | `assets/LICENSE-Apache-2.0.txt`, `assets/NOTICE.txt` 포함 ✅ |
| **IPADIC** (mecab-ipadic-2.7.0-20070801, Kuromoji에 포함) | NAIST/ICOT 고지: 자유 사용·수정·재배포, 단 **"NO WARRANTY" 조항을 함께 붙여야** 함 | 배포할 때 면책 문구를 동봉 | `assets/NOTICE.txt`에 원문 전체 ✅ |
| **JMdict에서 만든 DB** (`jmdict_full.db.gz`, 전체 219,040개 항목) | JMdict는 EDRDG 소유, **CC BY-SA 4.0**. 파생 데이터에도 적용 | ① 출처 표기를 **앱의 별도 화면(About)**에 둔다(시작 화면에만 적는 것은 불충분) ② 라이선스 링크 ③ 파생 데이터는 **같은 라이선스**로만 배포 ④ 그 자료에 **저작권을 주장하지 않는다** | 「정보 · 라이선스」 화면 + `assets/NOTICE.txt`에 EDRDG 권장 문구와 링크 ✅ |
| **KANJIDIC2에서 만든 표** (`kanji_readings.tsv`, 한자별 음·훈) | KANJIDIC2도 EDRDG, CC BY-SA 4.0 | 위와 같음. KANJIDIC2의 일부 항목(SKIP 코드 등)은 기여자의 별도 조건이 있으나 **이 앱은 읽기(음·훈)만** 쓴다 | 위와 같음 ✅ |
| **jmdict-simplified** 3.6.2 (데이터 변환 결과를 받아 쓴다) | 데이터는 EDRDG 라이선스를 따른다. 변환 코드는 CC BY-SA 4.0 | 데이터만 쓰고 그 프로젝트의 **코드는 쓰지 않는다**(우리 `make_jmdict_db.py`는 직접 작성) | 출처로 명시 ✅ |
| **우리 코드** | **Apache License 2.0** (2026-11-18 결정, 저장소의 `LICENSE`·`NOTICE`) | 라이선스 사본 동봉(`assets/LICENSE-Apache-2.0.txt`가 APK에 들어간다). 사전 데이터는 코드가 아니라서 CC BY-SA 4.0을 유지한다. EDRDG는 "이 파일을 쓰는 소프트웨어가 오픈소스일 필요는 없다"고 밝힌다 | ✅ |
| Android SDK jar, R8/D8, sqlite-jdbc, slf4j-api | Apache 2.0 / MIT | **APK에 들어가지 않는다**(빌드·시험 전용) | 해당 없음 |

### EDRDG에서 확인한 요구와 우리 상태

(출처: [EDRDG 라이선스 페이지](https://www.edrdg.org/edrdg/licence.html), [표기 예시](https://www.edrdg.org/edrdg/sample.html))
- **표기 문구**(소프트웨어용 예시): "This package uses the JMdict/EDICT and KANJIDIC dictionary files. These files are the property of the Electronic Dictionary Research and Development Group and are used in conformance with the Group's licence." (단체 이름과 `licence` 링크 포함). 이 문구를 그대로 넣었다.
- **스마트폰 앱은 별도 화면**이 필요하다. 「정보 · 라이선스」 화면이 그 역할이다.
- **정기 갱신 절차**가 있어야 한다("regular updating"). 개인용에서는 해당이 약하지만 배포하면 필요하다. 절차: `bash tools/fetch.sh`(최신 jmdict-simplified를 받음) → `python3 tools/make_jmdict_db.py`(앱용 전체) → 빌드. 시험용 일반어 DB는 `--common`. 현재 데이터는 jmdict-simplified 3.6.2(2026-11-02) 기준이다.
- **상업 사용 제한 없음**, 대가로 기부를 권장할 뿐이다.
- 우리 쪽 **미확인**: 위 페이지가 말하는 JMdict의 비영어 번역 저작권은 이 앱이 비영어 번역을 앱 안에 담지 않으므로 해당이 없다(0.11.0부터 사용자가 직접 받은 사전을 기기 안에서 변환해 쓰는 기능이 있다: docs/JMDICT_LANGS_PLAN.md).
- **비공식(커뮤니티) 사전**(0.14.0): 사용자가 직접 받아 가져오는 Yomitan 사전(예: `kongchu2/jmdict-ko`, 데이터 CC BY-SA 4.0, JMdict 파생, 한국어 뜻은 LLM 기계번역)(0.14.1: 중국어 `Jitendex 日中辞典` — Jitendex CC BY-SA 4.0, JMdict EDRDG, 예문 Tatoeba CC BY 2.0 FR, 중국어 뜻은 모델 번역·교정)도 앱이 **포함·재배포하지 않는다**. 가져온 팩에는 출처와 attribution(`meta`)을 그대로 보관하고, 사전 페이지에 라이선스를 보이며, AI가 쓴 뜻에는 [AI]를 붙인다.

### Kuromoji/IPADIC에서 확인한 것

(출처: 앱에 들어가는 `kuromoji-ipadic-0.9.0.jar`의 `META-INF/NOTICE.md`, `META-INF/LICENSE.md`, [Kuromoji 저장소](https://github.com/atilika/kuromoji))
- Kuromoji: Apache License 2.0, "Copyright 2010-2015 Atilika Inc. and contributors".
- IPADIC: NAIST가 저작권자이며 ICOT 자유 소프트웨어 조건을 따른다. **면책 조항(NO WARRANTY)이 배포물에 함께 있어야 한다.**

## 2. LINE(LY Corporation) 이용약관

(출처: [LY Corporation 공통 이용약관](https://terms.line.me/line_terms)을 읽고 확인. **LINE 앱 전용 약관(별도 PDF)은 읽지 못했다**)

| 조항 | 내용 | 이 앱·작업과의 관계 | 판단 |
|---|---|---|---|
| 제1장 제15조 (6) | 역공학, 디스어셈블, 소스 코드 해독을 **하지 않는다** | LINE 26.17.1 APK를 apktool/jadx로 **정적 분석**해 말풍선 텍스트의 뷰 ID(`chat_ui_message_text`)를 알아냈다. 개인 학습 목적의 일회성이지만 문구상 **해당될 수 있는 행위**다 | **주의**. 저장소와 앱에는 LINE 코드·리소스가 **없다**(확인: 디컴파일 산출물 0개, 앱이 쓰는 것은 뷰 ID 문자열 하나). 분석 산출물을 다른 곳에 보관했다면 지우고, 다시 분석하거나 공유하지 않는다 |
| 제1장 제15조 (5) | BOT, 치트 도구 등 기술적 수단으로 서비스를 **부당하게 조작**하지 않는다 | 이 앱은 LINE 서버와 통신하지 않고(INTERNET 권한 없음) 메시지를 보내지도, 자동 응답하지도, 모으지도 않는다. 화면에 보이는 글자를 접근성 서비스로 읽어 **기기 안에서 위에 덧그릴** 뿐이다 | 해당 가능성 **낮음**. 다만 "기타 기술적 수단"이라는 넓은 문구라 LINE이 접근성 서비스 사용을 문제 삼을 여지는 남는다 |
| 제1장 제15조 (2), (13) | 상표권 등 침해, 자신 또는 제3자를 **오인하게 하는 행위** | 앱 이름이 "LINE 후리가나"였다 | **고쳤다**: 앱 이름을 「yomerune」로 바꿨고 로고·아이콘은 쓰지 않으며, 「정보」 화면에 "LINE과 무관한 비공식 도구"라고 적었다. 「LINE」은 **대상 앱을 가리키는 설명**에만 쓴다 |
| (없음) | LINE Pay는 접근성 서비스를 **탐지**하는 화면이 있다(앱 분석에서 확인) | 이 앱은 탐지를 **우회하지 않는다**. 서비스를 켜면 LINE Pay를 쓸 수 없을 수 있다고 안내한다 | 문제 없음. 우회 기능을 넣지 않는 것이 중요하다 |

**실질적인 위험**: 개인 기기에서 개인이 쓰는 한 법적 분쟁 가능성은 낮고, 일어날 수 있는 일은 LINE이 접근성 서비스를 탐지해 **일부 기능이나 계정을 제한**하는 정도다. **공유·배포하면** 위험이 커진다(약관, 상표, Google Play의 접근성 서비스 정책 심사).

## 3. 다른 곳

- **Google**: Play에 올리지 않고 직접 설치하는 개인용은 Play 정책 대상이 아니다. 올리게 되면 접근성 서비스 사용 목적 심사가 필요하다.
- **개인정보**: INTERNET 권한이 없고 채팅 내용은 기기 안에서만 처리된다(`aapt2 dump permissions`로 확인).

## 4. 배포(공유)하기 전에 할 일

1. ~~우리 코드의 라이선스를 정한다~~ → Apache License 2.0으로 정했다(2026-11-18). 데이터 파일은 CC BY-SA 4.0.
2. 최신 JMdict로 DB를 다시 만든다(갱신 절차 기록).
3. 앱 이름·아이콘에 LINE 상표가 들어가지 않았는지 다시 본다. LINE 전용 약관을 읽는다.
4. NOTICE와 라이선스 사본이 APK에 들어갔는지 확인한다(`unzip -l yomerune.apk | grep -i notice`).
5. Play에 올릴 계획이면 접근성 서비스 정책을 따로 검토한다.

## 5. 2026-11-18 재점검 (0.18.5, Play 제출 준비)

- **상업 이용**: 앱에 들어가거나 앱이 받는 모든 데이터·라이브러리(JMdict·KANJIDIC2, 다운로드 사전 12종, Kuromoji·IPADIC, Compose·AndroidX·Kotlin)에 비상업(NC) 조건이 없다. 의무는 출처 표기(CC BY-SA, Apache 2.0, IPADIC의 NO WARRANTY)와, 사전 **데이터**에 한한 같은 조건 공유다. 실제 제약은 라이선스가 아니라 LINE · X · Discord의 약관·상표와 스토어 정책이다.
- **고친 것**: `assets/NOTICE.txt`의 「INTERNET 권한 없음」(0.18.0부터 사실이 아님), 「일반어 일부」(지금은 전체), 빠져 있던 다운로드 사전과 실행용 Apache 2.0 라이브러리 고지, 앱 안 「정보 · 라이선스」 요약, 접근성 서비스 설명(`service_desc`).
- **LINE · X · Discord 약관**: LINE은 2장에서 분석했다. X와 Discord 약관은 이번에도 읽지 않았다(미확인).
