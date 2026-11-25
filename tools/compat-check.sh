#!/bin/bash
# Data compatibility of the Kotlin port with the Java original, on real SQLite files (see tools/test/.../CompatCheck.java).
# Needs lib/ (tools/fetch.sh), the original Java sources of the store (taken from git: $OLD_REF, default the commit before the port)
# and the Gradle build's Kotlin classes (`gradle :app:compileDebugKotlin`).
#
# Since version 0.10 the review schedule is FSRS (docs/FSRS_PLAN.md), so the Kotlin store no longer schedules like the Java original, and a database
# is v4. What must still be identical is everything that is not the schedule: the words, sentences, examples, the review LOG and every answer of the
# store about them. The lines that depend on the schedule (the review table, the review rows, the daily queue, the schema version) are left out
# of the comparisons.
#
#   1. the Java original writes a v3 file;   the Kotlin port reads it:   everything the app reads through the store is identical
#   2. the Kotlin port modifies a copy;      the Java original does the same to another copy:   the two files hold the same data and review log
#   3. the Java original is given the Kotlin-modified file (v4): it refuses it with the TooNewException ("update the app") and leaves it alone
#   4. a schema v1 file is opened by each: the migrated files and the answers are identical (apart from the schedule)
set -e
D="$(cd "$(dirname "$0")/.." && pwd)"
L="$D/lib"
OLD_REF="${OLD_REF:-bf711b4}"
W="$D/build/compat"
rm -rf "$W"
mkdir -p "$W/oldsrc" "$W/old" "$W/kt" "$W/files"
P=src/io/github/zustuser/yomerune
# the Java original lived in another package folder at $OLD_REF: a file of it is looked up there by its name, and its package line
# is given the package of this tree, so that the check code of this tree sees it
oldsrc() { git -C "$D" show "$OLD_REF:$(git -C "$D" ls-tree -r --name-only "$OLD_REF" | grep "/$1\.java$" | grep -v "/test/" | head -1)" | sed 's/^package .*;/package io.github.zustuser.yomerune;/'; }
for f in SqlDb SavedStore Scheduler DeckOptions; do
  # the package line of the original is the old one: it is given the new package so that the check code of this tree sees it
  oldsrc "$f" > "$W/oldsrc/$f.java"
done
JDBC="$L/sqlite-jdbc-3.46.1.3.jar:$L/slf4j-api-1.7.36.jar"
STD="$(find "$HOME/.gradle/caches/modules-2" -name 'kotlin-stdlib-2.0.21.jar' | head -1)"
KT="$D/app/build/tmp/kotlin-classes/debug"
T="$D/tools/test/io/github/zustuser/yomerune"
javac --release 11 -encoding UTF-8 -Xlint:-options -cp "$JDBC" -d "$W/old" "$W"/oldsrc/*.java "$T/JdbcSqlDb.java" "$T/CompatCheck.java"
javac --release 11 -encoding UTF-8 -Xlint:-options -cp "$KT:$STD:$JDBC" -d "$W/kt" "$T/JdbcSqlDb.java" "$T/CompatCheck.java"
OLD="java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp $W/old:$JDBC io.github.zustuser.yomerune.CompatCheck"
NEW="java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp $W/kt:$KT:$STD:$JDBC io.github.zustuser.yomerune.CompatCheck"
F="$W/files"
ok() { echo "OK    $1"; }
bad() { echo "FAIL  $1"; FAILED=1; }
FAILED=0
# the output without the lines that depend on the schedule: the review table (schema and rows), the review rows, the daily queues, the schema version
norm() { awk '/^\[review\]$/ {skip=1; next} /^\[[a-z_]+\]$/ {skip=0} skip {next} /^(review |day |user_version=)/ {next} /^schema \[table, review,/ {next} {print}' "$1"; }

$OLD write "$F/a.db" > "$W/a.write.old" 2>/dev/null
cp "$F/a.db" "$F/a.kt.db"; cp "$F/a.db" "$F/a.old.db"
$OLD api "$F/a.db" > "$W/a.api.old" 2>/dev/null
$NEW api "$F/a.kt.db" > "$W/a.api.kt" 2>/dev/null
cmp -s <(norm "$W/a.api.old") <(norm "$W/a.api.kt") && ok "1. the Kotlin store reads a file the Java store wrote: $(wc -l < "$W/a.api.old") lines of answers identical" || bad "1. reading"

$NEW modify "$F/a.kt.db" > "$W/b.mod.kt" 2>/dev/null
$OLD modify "$F/a.old.db" > "$W/b.mod.old" 2>/dev/null
cmp -s <(norm "$W/b.mod.old") <(norm "$W/b.mod.kt") && ok "2. save/grade/undo/unsave/restore leave the same words, sentences, examples and review log behind (raw dump, without the schedule)" || bad "2. writing"

BEFORE="$(cksum < "$F/a.kt.db")"
if $OLD api "$F/a.kt.db" 2>&1 | grep -q "TooNewException"; then
  [ "$BEFORE" = "$(cksum < "$F/a.kt.db")" ] && ok "3. the app before FSRS refuses the v4 file with the update message and does not touch it" || bad "3. the old app changed the v4 file"
else
  bad "3. the old app did not refuse the v4 file"
fi

$OLD v1 "$F/v1.old.db" > "$W/v1.old" 2>/dev/null
$NEW v1 "$F/v1.kt.db" > "$W/v1.kt" 2>/dev/null
cmp -s <(norm "$W/v1.old") <(norm "$W/v1.kt") && ok "4. a schema v1 file is migrated to v4 with the same data (columns, tables, answers; the schedule left out)" || bad "4. migration"

# 5. the preferences: the file name, every key, the type it is read and written with, and the default of every read
keys() { grep -oE 'getSharedPreferences\(([A-Za-z"]+)|\b(get|put)(Boolean|String|Int|Long|Float)\("[a-z_]+"(, [^)]*)?\)|remove\("[a-z_]+"\)|FILE = "[a-z]+"' | sed -E 's/ +/ /g' | sort -u; }
oldsrc Settings | keys > "$W/keys.old"
# 0.18.6: the default of "language" is "auto" now (follow the language of the phone, Settings.languageChoice); the values ko / ja / en that a user stored are read as before
sed -i '/getString("language", Tr.KO)/d' "$W/keys.old"
keys < "$D/$P/Settings.kt" > "$W/keys.kt"
MISSING="$(comm -23 "$W/keys.old" "$W/keys.kt")"
if [ -z "$MISSING" ]; then ok "5. SharedPreferences: file name and all $(grep -c '"' "$W/keys.old") key/default entries of the Java original are unchanged ($(comm -13 "$W/keys.old" "$W/keys.kt" | grep -c '"') new entries for the typing practice)"; else bad "5. preferences keys changed or removed"; echo "$MISSING" | head; fi

grep -c "" "$W/a.write.old" > /dev/null
echo "user_version after write: $(grep '^user_version' "$W/b.mod.kt")  |  after v1 migration: $(grep -m1 '^user_version' "$W/v1.kt")"
exit $FAILED
