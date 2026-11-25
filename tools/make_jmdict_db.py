"""jmdict-simplified (English) JSON -> compact SQLite for the app and the prototype.

usage: python3 -I tools/make_jmdict_db.py <jmdict-eng.json> <out.db> [--common] [--compact]
  --common   keep only entries flagged common in JMdict (~22.6k entries, ~4.4 MB)
  --compact  the layout of the app (docs/PLAN.md 4.16): the form table is its own index (WITHOUT ROWID) and a form that is its own reading
             stores '' as the reading. Same answers (Dictionary reads both layouts), about 40% smaller: 27 MB instead of 45 MB for every entry,
             11 MB instead of 18 MB in the APK.

Tables
  entry(id, pos, gloss, common)   gloss = "1. a, b | 2. c" (up to 4 senses, 4 glosses each); pos = POS tags of the first sense
  form(text, reading, id)         every kanji spelling -> first kana reading, every kana spelling -> itself ('' with --compact)
Source data (c) EDRDG, CC BY-SA 4.0 -- see assets/NOTICE once the app bundles it.
"""
import json
import os
import sqlite3
import sys

src, dst = sys.argv[1], sys.argv[2]
common_only = "--common" in sys.argv[3:]
compact = "--compact" in sys.argv[3:]
if os.path.exists(dst):
    os.remove(dst)
words = json.load(open(src, encoding="utf-8"))["words"]
db = sqlite3.connect(dst)
if compact:
    db.executescript("""
CREATE TABLE entry(id INTEGER PRIMARY KEY, pos TEXT, gloss TEXT, common INTEGER);
CREATE TABLE form(text TEXT NOT NULL, id INTEGER NOT NULL, reading TEXT NOT NULL DEFAULT '', PRIMARY KEY(text, id, reading)) WITHOUT ROWID;
""")
else:
    db.executescript("""
CREATE TABLE entry(id INTEGER PRIMARY KEY, pos TEXT, gloss TEXT, common INTEGER);
CREATE TABLE form(text TEXT, reading TEXT, id INTEGER);
CREATE INDEX form_text ON form(text);
""")


def add_form(text, reading, eid):
    if compact:
        db.execute("INSERT OR IGNORE INTO form VALUES(?,?,?)", (text, eid, "" if reading == text else reading))
    else:
        db.execute("INSERT INTO form VALUES(?,?,?)", (text, reading, eid))

n = 0
for w in words:
    common = int(any(k.get("common") for k in w["kanji"]) or any(k.get("common") for k in w["kana"]))
    if common_only and not common:
        continue
    senses, pos_prev = [], []
    for s in w["sense"]:
        g = [x["text"] for x in s["gloss"] if x.get("lang", "eng") == "eng"]
        if s.get("partOfSpeech"):
            pos_prev = s["partOfSpeech"]
        if g:
            senses.append((", ".join(g[:4]), pos_prev))
    if not senses:
        continue
    eid = int(w["id"])
    gloss = " | ".join(f"{i + 1}. {g}" for i, (g, _) in enumerate(senses[:4]))
    db.execute("INSERT INTO entry VALUES(?,?,?,?)", (eid, ",".join(senses[0][1]), gloss, common))
    first_kana = w["kana"][0]["text"] if w["kana"] else ""
    for k in w["kanji"]:
        add_form(k["text"], first_kana, eid)
    for r in w["kana"]:
        add_form(r["text"], r["text"], eid)
    n += 1
db.commit()
db.execute("VACUUM")
db.close()
print(f"entries {n}{' (common only)' if common_only else ''}{' (compact)' if compact else ''}, db {os.path.getsize(dst) / 1048576:.1f} MB")
