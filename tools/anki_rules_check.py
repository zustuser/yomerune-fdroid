"""Checks the planned Anki export rules (docs/PLAN.md 4.7) against a simulation of Anki's documented furigana filters.

Anki manual (docs.ankiweb.net/templates/fields.html): `Text[Ruby]` syntax; {{furigana:F}} puts the ruby over the text,
{{kanji:F}} removes the ruby entirely, {{kana:F}} shows only the ruby; a space before the kanji run limits what the ruby covers.
The regex below mirrors the rule described there (optional leading space, base = non-space chars before the bracket).
"""
import html
import re

RUBY = re.compile(r" ?([^ >]+?)\[(.+?)\]")


def to_anki(segs):
    """ruby segments -> Anki bracket syntax; '[' and ']' of the sentence itself become HTML entities."""
    out = []
    for text, reading in segs:
        if reading:
            if out and not out[-1].endswith(" "):
                out.append(" ")                      # space before the kanji run
            out.append(text + "[" + reading + "]")
        else:
            out.append(text.replace("[", "&#91;").replace("]", "&#93;"))
    return "".join(out)


def to_html_ruby(segs):
    return "".join(f"<ruby>{html.escape(t)}<rt>{html.escape(r)}</rt></ruby>" if r else html.escape(t) for t, r in segs)


def kanji_filter(s):
    return RUBY.sub(lambda m: m.group(1), s)


def kana_filter(s):
    return "".join(m.group(2) for m in RUBY.finditer(s))


def pairs(s):
    return [(m.group(1), m.group(2)) for m in RUBY.finditer(s)]


S = "天気が悪いので、傘を持って行ってください。"
SEGS = [["天気", "てんき"], ["が", ""], ["悪", "わる"], ["いので、", ""], ["傘", "かさ"], ["を", ""], ["持", "も"], ["って", ""], ["行", "い"], ["ってください。", ""]]
a = to_anki(SEGS)
print("anki :", a)
assert pairs(a) == [("天気", "てんき"), ("悪", "わる"), ("傘", "かさ"), ("持", "も"), ("行", "い")], pairs(a)
assert kanji_filter(a) == S, kanji_filter(a)                     # front side: kanji only, original text restored exactly
assert kana_filter(a) == "てんきわるかさもい"                      # {{kana:}} would show readings only
print("html :", to_html_ruby(SEGS))

# word field: 食べる with the reading of the kanji run only
w = to_anki([["食", "た"], ["べる", ""]])
assert w == "食[た]べる" and kanji_filter(w) == "食べる" and pairs(w) == [("食", "た")], w

# a kanji run right after plain kana needs the space; without it the ruby would spread over the kana (documented pitfall)
no_space = "世[よ]の中[なか]"
assert pairs(no_space) == [("世", "よ"), ("の中", "なか")], pairs(no_space)
assert pairs(to_anki([["世", "よ"], ["の", ""], ["中", "なか"]])) == [("世", "よ"), ("中", "なか")]

# brackets that are part of the chat text must not look like ruby
chat = [["[画像]を送ります", ""], ["今日", "きょう"]]
c = to_anki(chat)
assert "&#91;画像&#93;" in c and pairs(c) == [("今日", "きょう")], (c, pairs(c))
# html mode: markup characters in the sentence are escaped
assert to_html_ruby([["a<b>&", ""]]) == "a&lt;b&gt;&amp;"

# first field collision: two readings of the same word share the same Front ("日本") unless a GUID column is used
fronts = {("日本", "にほん"): "日本", ("日本", "にっぽん"): "日本"}
assert len(set(fronts.values())) == 1
print("OK: front (kanji filter) restores the original text; back (furigana filter) covers exactly the kanji runs;")
print("    the first-field collision of 日本 にほん / にっぽん is real, so a GUID column is needed")


# ---------------------------------------------------------------- v0.10: sentence as the front, the chosen word wrapped in ( )
def split_at(segs, start, end):
    """Units (text, reading, marked); plain text is split at the marked range, ruby units stay whole."""
    out, pos = [], 0
    for text, reading in segs:
        if reading:
            out.append((text, reading, pos < end and pos + len(text) > start))
            pos += len(text)
        else:
            for ch in text:
                out.append((ch, "", start <= pos < end))
                pos += 1
    return out


def front_marked(segs, start, end, o="(", c=")"):
    """Front side: the sentence without any reading, the chosen occurrence wrapped in parentheses (plain text, HTML-escaped)."""
    out, inside = [], False
    for text, _, mk in split_at(segs, start, end):
        if mk and not inside:
            out.append(o)
        if not mk and inside:
            out.append(c)
        inside = mk
        out.append(html.escape(text))
    if inside:
        out.append(c)
    return "".join(out)


def anki_marked(segs, start, end, o="(", c=")"):
    """Bracket syntax with the marked word in parentheses. The space that starts a kanji run goes right before the run,
    i.e. INSIDE the opening parenthesis: 'を( 持[も]っ)て' (a space before the parenthesis would make the ruby cover the '(')."""
    out, inside, prev = [], False, ""
    for text, reading, mk in split_at(segs, start, end):
        if mk and not inside:
            out.append(o)
            prev = o[-1]
        if not mk and inside:
            out.append(c)
            prev = c[-1]
        inside = mk
        if reading:
            if prev and prev != " ":
                out.append(" ")
            out.append(text + "[" + reading + "]")
            prev = "]"
        else:
            out.append(html.escape(text).replace("[", "&#91;").replace("]", "&#93;"))
            prev = text[-1]
    if inside:
        out.append(c)
    return "".join(out)


T = "今日は今日の天気"
TS = [["今日", "きょう"], ["は", ""], ["今日", "きょう"], ["の", ""], ["天気", "てんき"]]
assert front_marked(TS, 3, 5) == "今日は(今日)の天気"                       # only the SECOND 今日 is marked
assert front_marked(TS, 0, 2) == "(今日)は今日の天気"
assert front_marked(TS, 3, 5).replace("(", "").replace(")", "") == T

# the long sentence: 持っ = ruby unit 持 + the first kana of "って"
S2 = "天気が悪いので、傘を持って行ってください。"
start = S2.index("持っ")
f = front_marked(SEGS, start, start + 2)
assert f == "天気が悪いので、傘を(持っ)て行ってください。", f
g = anki_marked(SEGS, start, start + 2)
print("front:", f)
print("anki :", g)
assert g == "天気[てんき]が 悪[わる]いので、 傘[かさ]を( 持[も]っ)て 行[い]ってください。", g
assert pairs(g) == [("天気", "てんき"), ("悪", "わる"), ("傘", "かさ"), ("持", "も"), ("行", "い")], pairs(g)
assert kanji_filter(g) == f, kanji_filter(g)                              # {{kanji:}} gives exactly the front, no stray space
assert "  " not in g and "( " in g and " (" not in g

# the pitfall that fixes the space rule: a space BEFORE the parenthesis lets the ruby cover the '('
wrong = "傘[かさ]を (持[も]っ)て"
assert pairs(wrong) == [("傘", "かさ"), ("(持", "も")], pairs(wrong)

# other bracket shapes and parentheses that already belong to the chat text
for o, c in [("（", "）"), ("「", "」"), ("【", "】")]:
    assert kanji_filter(anki_marked(SEGS, start, start + 2, o, c)) == front_marked(SEGS, start, start + 2, o, c)
chat = [["(笑)", ""], ["今日", "きょう"], ["は", ""]]
assert front_marked(chat, 3, 5) == "(笑)(今日)は"
assert pairs(anki_marked(chat, 3, 5)) == [("今日", "きょう")]
print("OK: the front is the sentence with the chosen word in ( ); the kanji filter reproduces it exactly; the furigana filter still covers exact kanji runs")
