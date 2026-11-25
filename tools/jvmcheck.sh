#!/bin/bash
# Runs tools/Check.java (JVM check of the reading engine) against the Kotlin Furigana of the Gradle build (run `gradle :app:compileDebugKotlin` first).
set -e
D="$(cd "$(dirname "$0")/.." && pwd)"
KT="$D/app/build/tmp/kotlin-classes/debug"
STD="$(find "$HOME/.gradle/caches/modules-2" -name 'kotlin-stdlib-2.0.21.jar' | head -1)"
CP="$KT:$STD:$D/lib/kuromoji-core-0.9.0.jar:$D/lib/kuromoji-ipadic-0.9.0.jar"
mkdir -p "$D/build/jvm"
javac --release 11 -encoding UTF-8 -Xlint:-options -cp "$CP" -d "$D/build/jvm" "$D/tools/Check.java"
java -Xmx512m -Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8 -cp "$D/build/jvm:$CP" Check "$D/lib/kanji_readings.tsv"
