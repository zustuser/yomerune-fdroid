#!/bin/bash
# Downloads build dependencies into ../lib (git-ignored). Needs: curl, unzip, python3.
set -e
D="$(cd "$(dirname "$0")/.." && pwd)"
L="$D/lib"
mkdir -p "$L"
cd "$L"

MC=https://repo1.maven.org/maven2/com/atilika/kuromoji
[ -f kuromoji-core-0.9.0.jar ]   || curl -fsSL -o kuromoji-core-0.9.0.jar   $MC/kuromoji-core/0.9.0/kuromoji-core-0.9.0.jar
[ -f kuromoji-ipadic-0.9.0.jar ] || curl -fsSL -o kuromoji-ipadic-0.9.0.jar $MC/kuromoji-ipadic/0.9.0/kuromoji-ipadic-0.9.0.jar

if [ ! -f r8.jar ]; then
  V=$(curl -fsSL https://dl.google.com/dl/android/maven2/com/android/tools/r8/maven-metadata.xml | grep -o '<release>[^<]*' | head -1 | sed 's/<release>//')
  echo "r8 $V"
  curl -fsSL -o r8.jar "https://dl.google.com/dl/android/maven2/com/android/tools/r8/$V/r8-$V.jar"
fi

if [ ! -f android.jar ]; then
  curl -fsSL -o platform.zip https://dl.google.com/android/repository/platform-34-ext7_r02.zip
  unzip -q -o -j platform.zip '*/android.jar' -d .
  rm -f platform.zip
fi

if [ ! -f kanji_readings.tsv ]; then
  curl -fsSL -o kanjidic2.xml.gz http://www.edrdg.org/kanjidic/kanjidic2.xml.gz
  python3 -I "$D/tools/make_kanji_tsv.py" kanjidic2.xml.gz kanji_readings.tsv
fi
mkdir -p "$D/assets"
cp kanji_readings.tsv "$D/assets/kanji_readings.tsv"

# --- test-only libraries (JVM checks: tools/logiccheck.sh) ---
M=https://repo1.maven.org/maven2
[ -f sqlite-jdbc-3.46.1.3.jar ] || curl -fsSL -o sqlite-jdbc-3.46.1.3.jar $M/org/xerial/sqlite-jdbc/3.46.1.3/sqlite-jdbc-3.46.1.3.jar
[ -f slf4j-api-1.7.36.jar ] || curl -fsSL -o slf4j-api-1.7.36.jar $M/org/slf4j/slf4j-api/1.7.36/slf4j-api-1.7.36.jar

# --- English meanings: JMdict (jmdict-simplified 3.6.2) -> SQLite of every entry -> assets/jmdict_full.db.gz (the app); the common-words one is for the JVM checks ---
if [ ! -f jmdict_common.db ] || [ ! -f jmdict_full.db ]; then
  curl -fsSL -o jmdict-eng.zip "https://github.com/scriptin/jmdict-simplified/releases/download/3.6.2%2B20261102210542/jmdict-eng-3.6.2%2B20261102210542.json.zip"
  unzip -q -o jmdict-eng.zip
  python3 -I "$D/tools/make_jmdict_db.py" jmdict-eng-3.6.2.json jmdict_common.db --common
  python3 -I "$D/tools/make_jmdict_db.py" jmdict-eng-3.6.2.json jmdict_full.db --compact
  rm -f jmdict-eng.zip jmdict-eng-3.6.2.json
fi
rm -f "$D/assets/jmdict_common.db.gz"
python3 -I "$D/tools/gzip_asset.py" jmdict_full.db "$D/assets/jmdict_full.db.gz"
ls -la "$L" "$D/assets"
