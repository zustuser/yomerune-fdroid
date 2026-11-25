#!/bin/bash
# Compiles the Android-free classes plus tools/test/** and runs them against real SQLite (sqlite-jdbc) and the real
# common-words JMdict DB. Needs lib/ from tools/fetch.sh and lib/jmdict_common.db.
set -e
D="$(cd "$(dirname "$0")/.." && pwd)"
if ls "$D"/src/io/github/zustuser/yomerune/*.kt > /dev/null 2>&1; then
  echo "This branch has Kotlin sources: run tools/logiccheck-kt.sh (after ./gradlew :app:compileDebugKotlin)." >&2
  exit 1
fi
L="$D/lib"
CP="$L/kuromoji-core-0.9.0.jar:$L/kuromoji-ipadic-0.9.0.jar:$L/sqlite-jdbc-3.46.1.3.jar:$L/slf4j-api-1.7.36.jar"
P="$D/src/io/github/zustuser/yomerune"
OUT="$D/build/logic"
rm -rf "$OUT"
mkdir -p "$OUT"
javac --release 11 -encoding UTF-8 -Xlint:-options -cp "$CP" -d "$OUT" \
  "$P/Furigana.java" "$P/SqlDb.java" "$P/RubyJson.java" "$P/CsvExport.java" "$P/SavedStore.java" "$P/Meaning.java" \
  "$P/WordCard.java" "$P/Dictionary.java" "$P/RubyLayout.java" "$P/ButtonGeometry.java" "$P/BubbleItem.java" "$P/PanelState.java" "$P/SheetState.java" "$P/LabelVisibility.java" "$P/CardFormat.java" "$P/AnkiOptions.java" "$P/AnkiExport.java" "$P/Scheduler.java" "$P/Tr.java" "$P/TrData.java" "$P/ColorSetting.java" "$P/BubbleStyle.java" "$P/CharMarks.java" "$P/ReadingFit.java" "$P/SectionPin.java" "$P/DeckOptions.java" "$P/AppPalette.java" \
  "$D/tools/test/io/github/zustuser/yomerune/JdbcSqlDb.java" "$D/tools/test/io/github/zustuser/yomerune/LogicCheck.java"
java -Xmx512m -Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8 -cp "$OUT:$CP" io.github.zustuser.yomerune.LogicCheck "$L/kanji_readings.tsv" "$L/jmdict_common.db"
