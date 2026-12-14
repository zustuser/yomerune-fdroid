# F-Droid 병합 요청 본문 (fdroiddata, 2026-12-14 초안)

GitLab의 fdroiddata 병합 요청 템플릿(App inclusion)에 붙여 넣을 글. 제목은 `New app: yomerune`.
메타데이터 파일은 `python3 -I tools/fdroid_mr_yml.py /root/yomerune-fdroid`가 출력하는 내용(태그의 전체 해시가 들어감)을 쓴다.
스크린샷은 공개 레포의 `fastlane/metadata/android/en-US/images/phoneScreenshots/`에 있는 그림을 본문에 끌어다 붙인다.

---

## Abstract for new app inclusion

**yomerune** is an offline Japanese reading and vocabulary app. It shows furigana and meanings for Japanese text, and turns the words you look up into a review deck, with their sentences as examples.

**Functions and usage**
- **Sentence input**: type or paste a Japanese sentence; every word with kanji gets its reading (furigana) and its meaning from JMdict. Tap the star to save a word; the sentence is kept as its example.
- **Text selection**: select Japanese text in any app and pick "yomerune" in the selection menu (or Share). Only the selected text is received.
- **Word list and quiz**: saved words are reviewed with the FSRS scheduler (flash cards, or typing the word), with daily limits like Anki's. CSV and Anki export, backup and restore.
- **Typing practice** with the saved sentences (kana or romaji input).
- **Basic characters**: a hiragana and a katakana deck of 104 characters each, with their own quiz and a learned rate (characters at a review interval of 14 days or more).
- **Meanings in other languages**: English is built in; packs for other languages can be downloaded from GitHub when the user taps "Download".
- **Optional accessibility service**: if the user turns it on (after an in-app disclosure and consent), furigana are drawn over the speech bubbles of LINE chats, and the Japanese sentences of Discord, X and WeChat (each switched on separately) are gathered in a panel to look words up and save them. The service only reads the text on screen; it does not send, tap or change anything in other apps.
- UI in Korean, Japanese and English.

**Why I wrote it**
I read Japanese mostly in chats, where a dictionary app means copying every unknown word into another app. I wanted the reading and meaning where the text already is, and the words I look up to become my study deck without retyping them.

**What is different from similar apps in F-Droid**
Dictionary and flash card apps (for example AnkiDroid) are separate steps: look the word up, then make a card. yomerune does both in one step from the text the user is reading, keeps the sentence as the example, and reads the furigana from a morphological analyser (Kuromoji) aligned with KANJIDIC2, with context rules for words like 間 (あいだ/ま) and 後 (あと/のち/ご). To my knowledge no app in F-Droid shows furigana over a chat app. Everything works offline; there are no ads, trackers or analytics.

**Screenshots**
(attach the images from fastlane/metadata/android/en-US/images/phoneScreenshots/)

## Notes on the checklist
- **I am the author** of the app (zustuser).
- **Public maintenance**: the app has been developed since 2026-11-09; the public source repository (https://github.com/zustuser/yomerune-fdroid) exists since 2026-11-25, so it has not been public for 6 months yet. Development is active: the public tree is updated from the development repository at each release (0.19.7 on 2026-11-25, 0.21.4 on 2026-12-14). If this is a blocker, I am happy to come back when the 6 months have passed.
- **Reproducible builds**: not enabled. The app is built on an arm64 Android phone (proot), whose toolchain cannot match the F-Droid build server byte for byte. I understand that the F-Droid builds will be signed with the F-Droid key and this cannot be changed later.
- **ABI split**: not needed. Most of the APK (about 27 MB) is the JMdict dictionary and the Kuromoji dictionary; the native libraries are about 10 KB per ABI.
- **Binaries**: none in the repository. `tools/fdroid_prebuild.sh` builds the dictionary asset from the JMdict release at build time and checks it against a fixed SHA-256.
- **Network**: the INTERNET permission is used only when the user taps "Download" for a dictionary pack (GitHub, https).
- **Licenses**: code Apache-2.0; JMdict and KANJIDIC2 data CC BY-SA 4.0 (EDRDG), credited in the app and in docs/LICENSES.md.
- **Related issues**: none (no RFP).
