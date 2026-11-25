#!/bin/bash
# The JVM checks of tools/test, run against the Kotlin ports: the classes that have been ported are taken from the Gradle build
# (run `gradle :app:compileDebugKotlin` first), the rest are still compiled from the Java sources. The checks themselves are
# unchanged: that is the proof that a port behaves like the Java class it replaces, including the old-schema fixtures
# (v1 and v2 databases, migration in place, import, "database from a newer app").
set -e
D="$(cd "$(dirname "$0")/.." && pwd)"
L="$D/lib"
KT="$D/app/build/tmp/kotlin-classes/debug"
STD="$(find "$HOME/.gradle/caches/modules-2" -name 'kotlin-stdlib-2.0.21.jar' | head -1)"
CP="$KT:$STD:$L/kuromoji-core-0.9.0.jar:$L/kuromoji-ipadic-0.9.0.jar:$L/sqlite-jdbc-3.46.1.3.jar:$L/slf4j-api-1.7.36.jar"
P="$D/src/io/github/zustuser/yomerune"
OUT="$D/build/logic-kt"
rm -rf "$OUT"
mkdir -p "$OUT"
# every Android-free class of tools/logiccheck.sh whose Java source is still there (a ported class has no .java any more)
SRC=""
for f in Furigana RubyJson CsvExport Meaning WordCard Dictionary RubyLayout ButtonGeometry BubbleItem PanelState SheetState LabelVisibility CardFormat AnkiOptions AnkiExport Tr TrData ColorSetting BubbleStyle CharMarks ReadingFit AppPalette; do
  [ -f "$P/$f.java" ] && SRC="$SRC $P/$f.java"
done
javac --release 11 -encoding UTF-8 -Xlint:-options -cp "$CP" -d "$OUT" $SRC \
  "$D/tools/test/io/github/zustuser/yomerune/JdbcSqlDb.java" "$D/tools/test/io/github/zustuser/yomerune/LogicCheck.java"
javac --release 11 -encoding UTF-8 -Xlint:-options -cp "$OUT:$CP" -d "$OUT" "$D/tools/test/io/github/zustuser/yomerune/TypingCheck.java" "$D/tools/test/io/github/zustuser/yomerune/StatsCheck.java" "$D/tools/test/io/github/zustuser/yomerune/CompoundCheck.java"
java -Xmx512m -Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8 -Dlang.dir="$D/assets/lang" -Dcatalog.file="$D/assets/dict_catalog.json" -Dwty.pack="${WTY_PACK:-}" -Dlang.samples="$D/tools/lang_samples.txt" -Dfsrs.reference="$D/tools/fsrs_reference.tsv" -Drules.file="$D/assets/reading_rules.txt" -cp "$OUT:$CP" io.github.zustuser.yomerune.LogicCheck "$L/kanji_readings.tsv" "$L/jmdict_common.db"
java -Xmx512m -Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8 -cp "$OUT:$CP" io.github.zustuser.yomerune.TypingCheck
java -Xmx512m -Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8 -cp "$OUT:$CP" io.github.zustuser.yomerune.StatsCheck
java -Xmx512m -Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8 -Drules.file="$D/assets/reading_rules.txt" -cp "$OUT:$CP" io.github.zustuser.yomerune.CompoundCheck "$L/kanji_readings.tsv" "$L/jmdict_full.db" "$L/jmdict_common.db"

# the network audit: one class talks to the network, only to the hosts of the app (docs/DICT_AUTODOWNLOAD_PLAN.md)
python3 -I "$D/tools/net_check.py"
