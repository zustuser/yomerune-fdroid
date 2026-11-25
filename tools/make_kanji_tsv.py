"""KANJIDIC2 (EDRDG, CC BY-SA 4.0) -> compact TSV: <kanji>\t<hiragana readings, comma separated>.

On readings are converted to hiragana, kun readings keep only the stem before '.' (okurigana is matched
against the kana in the word itself), and '-' markers are dropped.
usage: python3 -I make_kanji_tsv.py kanjidic2.xml.gz out.tsv
"""
import gzip
import sys
import xml.etree.ElementTree as ET


def hira(s):
    return "".join(chr(ord(c) - 0x60) if "ァ" <= c <= "ヶ" else c for c in s)


src, dst = sys.argv[1], sys.argv[2]
n = 0
with gzip.open(src, "rb") as f, open(dst, "w", encoding="utf-8") as out:
    for _, el in ET.iterparse(f, events=("end",)):
        if el.tag != "character":
            continue
        lit = el.findtext("literal")
        rs = []
        for r in el.iter("reading"):
            t = r.get("r_type")
            if t == "ja_on":
                v = hira(r.text or "")
            elif t == "ja_kun":
                v = (r.text or "").split(".")[0].replace("-", "")
            else:
                continue
            v = v.strip()
            if v and v not in rs:
                rs.append(v)
        if lit and rs:
            out.write(lit + "\t" + ",".join(rs) + "\n")
            n += 1
        el.clear()
print("kanji:", n)
