# yomerune

A Japanese study app for Android. Save the words you do not know while you read, and review them later with quizzes.
(한국어 설명은 아래에 있습니다.)

- **Sentence input**: type a Japanese sentence to see furigana and word meanings (JMdict), and tap the star to save a word.
- **Text selection**: select Japanese text in another app and choose "yomerune" in the selection menu (or Share).
- **Vocabulary list and quizzes**: saved words are reviewed with the FSRS scheduler (don't know / unsure / know).
- **Typing practice** with your saved sentences, a daily **study record**, CSV and Anki export, backup and restore.
- **Basic characters**: a hiragana and a katakana deck of 104 characters each, with their own quiz and learned rate.
- **Meanings in other languages**: English is built in; Korean, Chinese, Japanese, French, German, Spanish and more can be downloaded.
- The app is shown in Korean, Japanese or English, following the device language.
- **Optional accessibility service**: if you turn it on yourself (after reading the in-app notice and agreeing), yomerune shows furigana and word
  meanings on the speech bubbles of LINE chats. It only reads text on the screen; it does not send messages, tap, or change other apps.

**Privacy**: text that is read and words that are saved never leave the device. No ads, no tracking, no analytics. The app connects to GitHub
only when you tap "Download" to get a dictionary file. See [docs/PRIVACY_POLICY.md](docs/PRIVACY_POLICY.md).

This is an unofficial app, not related to LINE, LY Corporation, Discord, X or WeChat.

## Build

Needs JDK 17, the Android SDK (platform 34) and python3, curl, unzip.

```
bash tools/fdroid_prebuild.sh                    # makes assets/jmdict_full.db.gz from JMdict (checked against a fixed SHA-256)
gradle -p . :app:assembleRelease                 # the signing key is not in the repository: without YOMERUNE_STORE_* the debug key signs
```

`tools/fetch.sh` fetches everything for the other tools (JVM checks in `tools/logiccheck-kt.sh`, the screen tests under `tools/uitest`).
This repository is the public source tree for F-Droid; releases are tagged `v<versionName>`. The F-Droid metadata is in
[docs/fdroid/io.github.zustuser.yomerune.yml](docs/fdroid/io.github.zustuser.yomerune.yml) and the store texts in `fastlane/metadata/android/`.

## License

The code of this app: **Apache License 2.0** ([LICENSE](LICENSE), [NOTICE](NOTICE)). The dictionary data is not covered by it:
JMdict and KANJIDIC2 (Electronic Dictionary Research and Development Group, EDRDG) are CC BY-SA 4.0 — see [docs/LICENSES.md](docs/LICENSES.md)
for every component and its license.

Contact: zustuser · zustuser@proton.me

---

## 한국어

일본어를 읽다가 모르는 단어를 저장하고, 단어장 퀴즈로 복습하는 안드로이드 학습 앱입니다. 문장을 입력하면 후리가나와 뜻(JMdict)이 붙고, 별을 눌러 단어를
저장합니다. 저장한 단어는 FSRS로 복습하고, 저장한 문장으로 타자연습도 할 수 있습니다. 「기초문자」에서 히라가나 · 가타카나도 외울 수 있습니다. 읽은 글자와 저장한 단어는 기기 밖으로 나가지 않고, 광고·추적이 없으며,
사전 파일을 받을 때만 GitHub에 접속합니다. 접근성 서비스는 선택 사항이며, 직접 켜고 앱 안의 안내에 동의한 뒤에만 LINE 채팅 말풍선에 후리가나를 붙입니다.
빌드 방법은 위 *Build* 를 보세요. 코드는 Apache-2.0, 사전 데이터는 CC BY-SA 4.0입니다.
