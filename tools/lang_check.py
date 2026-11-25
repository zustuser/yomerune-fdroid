"""Checks and lists the language files assets/lang/{ko,ja,en}.txt (docs/PLAN.md 4.20).

usage: python3 -I tools/lang_check.py                 check the files (exit code 1 when something is wrong)
       python3 -I tools/lang_check.py --table ja      print `id | Korean | translation` (for translators; `--table en` likewise)
       python3 -I tools/lang_check.py --missing       also list the Korean string literals of the sources that have no entry
       python3 -I tools/lang_check.py --add ja        print the ids that ja.txt still lacks, ready to be pasted into it
The format: `id = text`, `#` comment lines, `{name}` placeholders, `\\n` `\\s` `\\t` `\\\\` escapes. The templates (texts with placeholders) are
tried in file order by the app, so the order of ko.txt matters for them.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LANG = ROOT / "assets" / "lang"
SRC = ROOT / "src" / "io" / "github" / "zustuser" / "yomerune"
LANGS = ["ko", "ja", "en"]
PLACEHOLDER = re.compile(r"\{([a-z][a-z0-9]*)\}")
ID = re.compile(r"^@?[A-Za-z0-9][A-Za-z0-9._-]*$")   # an id with @ is reachable by id only (Tr.k)


def unescape(s):
    out, i = [], 0
    while i < len(s):
        c = s[i]
        if c == "\\" and i + 1 < len(s):
            n = s[i + 1]
            out.append({"n": "\n", "s": " ", "t": "\t"}.get(n, n))
            i += 2
        else:
            out.append(c)
            i += 1
    return "".join(out)


def load(lang, problems):
    path = LANG / (lang + ".txt")
    data = {}
    for no, raw in enumerate(path.read_text(encoding="utf-8").split("\n"), 1):
        line = raw.rstrip("\r")
        if not line or line.startswith("#"):
            continue
        eq = line.find("=")
        if eq <= 0:
            problems.append("%s.txt:%d: not `id = text`: %r" % (lang, no, line[:50]))
            continue
        key = line[:eq].strip(" \t")
        if not ID.match(key):
            problems.append("%s.txt:%d: bad id %r" % (lang, no, key))
        if key in data:
            problems.append("%s.txt:%d: id %s appears twice" % (lang, no, key))
        data[key] = unescape(line[eq + 1:].strip(" \t"))
    return data


def literal_free(s):
    return PLACEHOLDER.sub("", s)


def main():
    problems = []
    files = {l: load(l, problems) for l in LANGS}
    ko = files["ko"]
    for lang in ("ja", "en"):
        d = files[lang]
        for k in ko:
            if k not in d:
                problems.append("%s.txt: missing id %s (%s)" % (lang, k, ko[k][:30]))
            elif not d[k].strip():
                problems.append("%s.txt: empty text for %s" % (lang, k))
            elif sorted(PLACEHOLDER.findall(d[k])) != sorted(PLACEHOLDER.findall(ko[k])):
                problems.append("%s.txt: %s has the placeholders %s, ko.txt has %s" % (lang, k, PLACEHOLDER.findall(d[k]), PLACEHOLDER.findall(ko[k])))
        for k in d:
            if k not in ko:
                problems.append("%s.txt: id %s is not in ko.txt" % (lang, k))
    seen = {}
    for k, v in ko.items():
        if k.startswith("@"):
            continue    # a text that another text shares (\"월\" = Monday or month) is told apart by its id
        if v in seen:
            problems.append("ko.txt: the same Korean text is under two ids: %s and %s" % (seen[v], k))
        seen[v] = k
    for k, v in ko.items():
        names = PLACEHOLDER.findall(v)
        if len(set(names)) != len(names):
            problems.append("ko.txt: %s repeats a placeholder name" % k)
        if re.search(r"[{}]", PLACEHOLDER.sub("", v)):
            problems.append("ko.txt: %s has a stray brace" % k)

    if "--table" in sys.argv:
        lang = sys.argv[sys.argv.index("--table") + 1]
        for k, v in ko.items():
            print("%s | %s | %s" % (k, v.replace("\n", "\\n"), files[lang].get(k, "").replace("\n", "\\n")))
        return 0
    if "--add" in sys.argv:
        lang = sys.argv[sys.argv.index("--add") + 1]
        for k, v in ko.items():
            if k not in files[lang]:
                print("# %s" % v.replace("\n", "\\n"))
                print("%s = " % k)
        return 0

    if "--missing" in sys.argv:
        known = set(ko.values())
        skip = {"Tr.kt", "LangFile.kt", "AnkiExport.kt", "CsvExport.kt", "CardFormat.kt"}
        absent = []
        for f in sorted(SRC.glob("*.kt")):
            if f.name in skip:
                continue
            t = f.read_text(encoding="utf-8")
            t = re.sub(r"/\*.*?\*/", "", t, flags=re.S)
            t = re.sub(r"(?m)(^|\s)//.*$", "", t)
            for m in re.finditer(r'"((?:[^"\\\n]|\\.)*[가-힣](?:[^"\\\n]|\\.)*)"', t):
                s = m.group(1).replace("\\n", "\n")
                parts = [p.strip() for p in s.split("\n")]
                if not all((p in known or not re.search(r"[가-힣]", p)) for p in parts):
                    absent.append((f.name, s))
        print("Korean string literals without an exact entry (pieces of composed texts are fine; the templates match at run time):")
        for fn, s in absent:
            print("  ", fn, repr(s))

    for p in problems:
        print("PROBLEM", p)
    print("ko %d, ja %d, en %d texts; %d problems" % (len(ko), len(files["ja"]), len(files["en"]), len(problems)))
    return 1 if problems else 0


sys.exit(main())
