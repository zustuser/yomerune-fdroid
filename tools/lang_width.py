"""Estimates how much wider the Japanese and English texts are than the Korean ones (docs/PLAN.md 4.21).

Robolectric measures text as one pixel per character, so the JVM tests cannot say whether a translated text fits its box. This estimate is the
substitute: width in em, with the Helvetica advance widths for Latin letters (Roboto is within a few percent of them) and one em for every
Hangul, kana, kanji and full-width sign. It is a ratio, not pixels: use it to find texts that are much longer than their Korean original and
look at where they are shown (a segment of a switch, a chip, a button, a table cell, a chart label: places that do not wrap).

usage: python3 -I tools/lang_width.py                  list the texts whose ja or en width is more than 1.35 x the Korean one (short texts first)
       python3 -I tools/lang_width.py --max-ratio 1.5  --short 14   (a text of at most 14 em in Korean is "short": it sits in a small box)
       python3 -I tools/lang_width.py --budget         check tools/lang_budget.txt (exit code 1 when a text is over its budget)
tools/lang_budget.txt: `id  max_em` per line: the most em a text may take in ja and en, for the ids that sit in a box that does not wrap.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LANG = ROOT / "assets" / "lang"
BUDGET = ROOT / "tools" / "lang_budget.txt"

# Helvetica advance widths (per 1000 em) for ASCII 32..126
H = [278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
     556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
     1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
     667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
     333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
     556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584]
PLACEHOLDER = re.compile(r"\{([a-z][a-z0-9]*)\}")
SAMPLE = {"n": "88", "c": "88", "a": "▾", "s": "Sample"}


def em(text):
    """Width of the widest line of the text in em (a {placeholder} counts as a typical value)."""
    text = PLACEHOLDER.sub(lambda m: SAMPLE.get(m.group(1)[0], "Sample"), text)
    best = 0.0
    for line in text.split("\n"):
        w = 0.0
        for ch in line:
            o = ord(ch)
            if 32 <= o <= 126:
                w += H[o - 32] / 1000.0
            elif o in (0xB7, 0x2022, 0x2026, 0x2192, 0x2190, 0x203A, 0x25B4, 0x25BE):   # · • … → ← › ▴ ▾
                w += 0.5 if o in (0xB7, 0x2022) else 0.8 if o == 0x2026 else 0.9
            else:
                w += 1.0
        best = max(best, w)
    return best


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


def load(lang):
    d = {}
    for raw in (LANG / (lang + ".txt")).read_text(encoding="utf-8").split("\n"):
        if not raw or raw.startswith("#") or "=" not in raw:
            continue
        k, v = raw.split("=", 1)
        d[k.strip()] = unescape(v.strip())
    return d


def main():
    ko, ja, en = load("ko"), load("ja"), load("en")
    if "--budget" in sys.argv:
        bad = 0
        for line in BUDGET.read_text(encoding="utf-8").split("\n"):
            line = line.split("#")[0].strip()
            if not line:
                continue
            k, limit = line.split()
            for name, d in (("ja", ja), ("en", en)):
                if k not in d:
                    print("BUDGET: unknown id", k)
                    bad += 1
                elif em(d[k]) > float(limit):
                    print("BUDGET: %s %s is %.1f em, the budget is %s em: %s" % (name, k, em(d[k]), limit, d[k]))
                    bad += 1
        print("budget:", bad, "problems")
        return 1 if bad else 0
    ratio = float(sys.argv[sys.argv.index("--max-ratio") + 1]) if "--max-ratio" in sys.argv else 1.35
    short = float(sys.argv[sys.argv.index("--short") + 1]) if "--short" in sys.argv else 14.0
    rows = []
    for k, v in ko.items():
        w = em(v)
        if w == 0:
            continue
        for name, d in (("ja", ja), ("en", en)):
            r = em(d[k]) / w
            if r > ratio and w <= short:
                rows.append((w, k, name, r, v, d[k]))
    rows.sort()
    for w, k, name, r, v, t in rows:
        print("%-28s %s ko %4.1f em -> %4.1f em (x%.2f)  %s  ->  %s" % (k, name, w, w * r, r, v.replace("\n", "/")[:30], t.replace("\n", "/")[:44]))
    print(len(rows), "short texts are wider than x%.2f in ja or en" % ratio)
    return 0


sys.exit(main())
