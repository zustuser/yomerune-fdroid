"""Makes the public source tree for F-Droid from this (private) repository.

usage: python3 -I tools/export_fdroid.py <empty output dir>

What goes out: every tracked file except the Google Play papers (every docs/PLAY_*.md, docs/store/) and the old README, plus
  - a new README.md for the public repository,
  - fastlane/metadata/android/{en-US,ja-JP,ko-KR}: title, descriptions, the changelog of this versionCode, icon, feature graphic (from docs/store/LISTING_*.md),
  - docs/fdroid/io.github.zustuser.yomerune.yml: the metadata for the F-Droid data repository (fdroiddata),
  - one change in app/build.gradle.kts: no dependency info block in the APK (F-Droid rejects it; the build for Google Play keeps it).
No git history is exported: the history carries the old account name and the Play work, and F-Droid builds a tag, not the history.
"""
import re
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = Path(sys.argv[1]).resolve()
REPO = "https://github.com/zustuser/yomerune-fdroid"
APP_ID = "io.github.zustuser.yomerune"

SKIP_PREFIX = ("docs/PLAY_", "docs/store/", "README.md")   # docs/PLAY_*.md: every Google Play paper (store, UI, the Play build plan)

assert not OUT.exists() or not any(OUT.iterdir()), f"{OUT} is not empty"
OUT.mkdir(parents=True, exist_ok=True)

files = subprocess.run(["git", "ls-files", "-z"], cwd=ROOT, check=True, capture_output=True).stdout.decode().split("\0")
n = 0
for f in files:
    if not f or f.startswith(SKIP_PREFIX):
        continue
    dst = OUT / f
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(ROOT / f, dst)
    n += 1

# ---- app/build.gradle.kts: the version, and the dependency info block off
g = (OUT / "app/build.gradle.kts").read_text(encoding="utf-8")
code = int(re.search(r"versionCode = (\d+)", g).group(1))
name = re.search(r'versionName = "([^"]+)"', g).group(1)
anchor = "    compileSdk = 34\n"
assert g.count(anchor) == 1
g = g.replace(anchor, anchor + "\n    // F-Droid: no encrypted dependency block in the APK (it is a blob of the Google build tools); the build for Google Play keeps it\n"
              "    dependenciesInfo {\n        includeInApk = false\n        includeInBundle = false\n    }\n")
(OUT / "app/build.gradle.kts").write_text(g, encoding="utf-8")

# ---- gradle.properties: the private one is tuned for a phone (small heap, this machine's own aapt2 path); a normal build machine needs neither
(OUT / "gradle.properties").write_text(
    "org.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=512m -Dfile.encoding=UTF-8\n"
    "kotlin.incremental=true\n"
    "android.useAndroidX=true\n"
    "android.nonTransitiveRClass=true\n", encoding="utf-8")

# ---- fastlane metadata from the Play listing texts
SECTIONS = {
    "ko-KR": ("LISTING_ko.md", ("앱 이름", "짧은 설명", "자세한 설명")),
    "ja-JP": ("LISTING_ja.md", ("アプリ名", "短い説明", "詳細な説明")),
    "en-US": ("LISTING_en.md", ("App name", "Short description", "Full description")),
}


def sections(text):
    parts = re.split(r"(?m)^## ", text)
    return {p.split("\n", 1)[0]: p.split("\n", 1)[1] if "\n" in p else "" for p in parts[1:]}


def pick(secs, key):
    for h, body in secs.items():
        if h.startswith(key):
            return body.strip()
    raise SystemExit(f"no section {key}")


notes = (ROOT / "docs/store/RELEASE_NOTES.md").read_text(encoding="utf-8")
m = re.search(r"### " + re.escape(name.split("-")[0]) + r" \(versionCode " + str(code) + r"\)(.*?)(?=\n### |\n## )", notes, re.S)
assert m, f"no release note for {name} ({code})"
block = m.group(1)

for loc, (fn, keys) in SECTIONS.items():
    secs = sections((ROOT / "docs/store" / fn).read_text(encoding="utf-8"))
    title = re.search(r"`([^`]+)`", pick(secs, keys[0])).group(1)
    short = re.search(r"`([^`]+)`", pick(secs, keys[1])).group(1)
    full = pick(secs, keys[2])
    assert len(title) <= 30 and len(short) <= 80 and len(full) <= 4000, (loc, len(title), len(short), len(full))
    d = OUT / "fastlane/metadata/android" / loc
    (d / "changelogs").mkdir(parents=True, exist_ok=True)
    (d / "images").mkdir(exist_ok=True)
    (d / "title.txt").write_text(title + "\n", encoding="utf-8")
    (d / "short_description.txt").write_text(short + "\n", encoding="utf-8")
    (d / "full_description.txt").write_text(full + "\n", encoding="utf-8")
    cl = re.search(r"<" + loc + r">\n(.*?)\n</" + loc + r">", block, re.S).group(1).strip()
    assert len(cl) <= 500, (loc, len(cl))
    (d / "changelogs" / f"{code}.txt").write_text(cl + "\n", encoding="utf-8")
    shutil.copy2(ROOT / "docs/store/icon-512.png", d / "images/icon.png")
    shutil.copy2(ROOT / "docs/store/feature-graphic-1024x500.png", d / "images/featureGraphic.png")
    shots = ROOT / "docs/store/screenshots" / loc   # drawn by tools/uitest/.../ScreenshotTest.kt (.github/workflows/screenshots.yml)
    if shots.is_dir():
        (d / "images/phoneScreenshots").mkdir(exist_ok=True)
        for png in sorted(shots.glob("*.png")):
            shutil.copy2(png, d / "images/phoneScreenshots" / png.name)

# ---- the metadata for the F-Droid data repository
fd = OUT / "docs/fdroid"
fd.mkdir(parents=True, exist_ok=True)
(fd / f"{APP_ID}.yml").write_text(f"""# Metadata for https://gitlab.com/fdroid/fdroiddata (metadata/{APP_ID}.yml). The texts, icon, screenshots and changelogs come from
# fastlane/ in this repository. fdroiddata wants the full commit hash, not the tag: tools/fdroid_mr_yml.py prints this file that way.
Categories:
  - Translation & Dictionary
License: Apache-2.0
AuthorName: zustuser
WebSite: {REPO}
SourceCode: {REPO}
IssueTracker: {REPO}/issues

AutoName: yomerune

RepoType: git
Repo: {REPO}.git

Builds:
  - versionName: {name}
    versionCode: {code}
    commit: v{name}
    subdir: app
    sudo:
      - apt-get update || apt-get update
      - apt-get install -y python3
    gradle:
      - yes
    prebuild: bash ../tools/fdroid_prebuild.sh

AutoUpdateMode: Version
UpdateCheckMode: Tags
CurrentVersion: {name}
CurrentVersionCode: {code}
""", encoding="utf-8")

# ---- the README of the public repository
(OUT / "README.md").write_text(f"""# yomerune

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
[docs/fdroid/{APP_ID}.yml](docs/fdroid/{APP_ID}.yml) and the store texts in `fastlane/metadata/android/`.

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
""", encoding="utf-8")

print(f"exported {n} files to {OUT}; {name} (versionCode {code})")
