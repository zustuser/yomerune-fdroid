"""Prototype data step 2: add JMdict (common-only) meanings to build/proto_bubbles.jsonl and inject into the HTML template.

usage: python3 -I tools/proto_build.py <jmdict_common.db> <bubbles.jsonl> <template.html> <out.html>
"""
import json
import re
import sqlite3
import sys

db_path, jsonl, template, out = sys.argv[1:5]
db = sqlite3.connect(db_path)

POS = {"n": "명사", "n-adv": "명사(부사적)", "n-t": "명사(시간)", "n-pr": "고유명사", "n-pref": "명사(접두)", "n-suf": "명사(접미)",
       "pn": "대명사", "num": "수사", "ctr": "조수사", "pref": "접두사", "suf": "접미사", "prt": "조사", "conj": "접속사", "int": "감탄사",
       "exp": "관용구", "adv": "부사", "adv-to": "부사(と)", "aux": "조동사", "aux-v": "조동사", "aux-adj": "조동사(형용사형)", "cop": "연결사(だ)",
       "adj-i": "い형용사", "adj-ix": "い형용사(いい)", "adj-na": "な형용사", "adj-no": "の형용사", "adj-pn": "연체사", "adj-t": "たる형용사",
       "adj-f": "명사 수식어", "adj-ku": "형용사(고어)", "adj-shiku": "형용사(고어)", "adj-kari": "형용사(고어)", "adj-nari": "형용사(고어)",
       "v1": "동사(1단)", "v1-s": "동사(1단)", "vs": "する동사", "vk": "동사(来る)", "vz": "ずる동사", "vn": "동사(ぬ)", "vr": "동사(る)",
       "v-unspec": "동사", "vt": "타동사", "vi": "자동사", "unc": "분류 없음"}


def code_label(c):
    # same rules as Meaning.java
    if c.startswith("v5"):
        return "동사(5단)"
    if c.startswith("vs-"):
        return "する동사"
    if c.startswith(("v2", "v4")):
        return "동사(고어)"
    return POS.get(c)


def pos_label(codes):
    codes = [c for c in codes.split(",") if c]
    if not codes:
        return ""
    if any(c.startswith("v5") for c in codes):
        return "동사(5단)"
    fallback = ""
    for c in codes:
        label = code_label(c)
        if label:
            if c not in ("vt", "vi"):
                return label
            fallback = fallback or label
    return fallback or "기타"


def lookup(base, reading):
    rows = db.execute("SELECT e.id, e.pos, e.gloss, f.reading FROM form f JOIN entry e ON e.id=f.id WHERE f.text=?", (base,)).fetchall()
    if not rows:
        return None
    rows.sort(key=lambda r: (r[3] != reading, r[0]))
    eid, pos, gloss, _ = rows[0]
    senses = [re.sub(r"^\d+\.\s*", "", s).strip() for s in gloss.split(" | ")]
    return {"id": eid, "pos": pos_label(pos), "senses": senses[:3]}


bubbles, seeds = [], []
for line in open(jsonl, encoding="utf-8"):
    b = json.loads(line)
    if b.get("seed"):
        seeds.append(b)
        continue
    for w in b["words"]:
        w["meaning"] = None if w["unit"] else lookup(w["base"], w["baseReading"])
    bubbles.append(b)

stats = {"entries": db.execute("SELECT COUNT(*) FROM entry").fetchone()[0]}
html = open(template, encoding="utf-8").read()
payload = json.dumps({"bubbles": bubbles, "seeds": seeds, "dict": stats}, ensure_ascii=False)
assert "/*@DATA@*/null" in html
open(out, "w", encoding="utf-8").write(html.replace("/*@DATA@*/null", payload))
missing = [(w["base"], w["baseReading"]) for b in bubbles for w in b["words"] if not w["unit"] and not w["meaning"]]
print("wrote", out, "| bubbles", len(bubbles), "| words without meaning:", missing or "none")
