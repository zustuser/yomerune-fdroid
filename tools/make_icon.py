"""The launcher icon (white, the letter よ) and the 512 px icon of the store listing: res/drawable/ic_launcher_*.xml, res/mipmap-anydpi/, docs/store/icon-512.png.
Needs the package fonttools (pip install --target <dir> fonttools; set the dir below), Pillow and the font Noto Sans CJK JP Bold (SIL Open Font License).
"""
import sys

sys.path.insert(0, "/tmp/fonttools")  # fonttools installed into a scratch folder (python -I ignores PYTHONPATH)

from pathlib import Path

from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTCollection

FONT = "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"
CH = "よ"
BLUE = "#1A56DB"
root = Path("/root/yomerune")

col = TTCollection(FONT)
font = None
for f in col.fonts:
    if "JP" in f["name"].getDebugName(1):
        font = f
        break
assert font is not None, [f["name"].getDebugName(1) for f in col.fonts]
gs = font.getGlyphSet()
gname = font.getBestCmap()[ord(CH)]
glyph = gs[gname]
bp = BoundsPen(gs)
glyph.draw(bp)
x0, y0, x1, y1 = bp.bounds
gw, gh = x1 - x0, y1 - y0
print("glyph", gname, "bounds", bp.bounds, "size", gw, gh)


def path_for(canvas, height):
    """The glyph as an SVG path in a square canvas, centred, `height` tall (the font's y axis goes up, the canvas's goes down)."""
    s = height / max(gw, gh)
    ox = canvas / 2 - (x0 + gw / 2) * s
    oy = canvas / 2 + (y0 + gh / 2) * s
    pen = SVGPathPen(gs, ntos=lambda v: ("%.2f" % v).rstrip("0").rstrip("."))
    glyph.draw(TransformPen(pen, (s, 0, 0, -s, ox, oy)))
    return pen.getCommands()


# ---- the adaptive icon (108 dp canvas, the safe zone is the 66 dp circle in the middle): the letter is 46 dp
d = path_for(108, 46)
res = root / "res"
(res / "drawable").mkdir(parents=True, exist_ok=True)
(res / "mipmap-anydpi").mkdir(parents=True, exist_ok=True)
vec = '''<?xml version="1.0" encoding="utf-8"?>
<!-- 「よ」 in the Noto Sans CJK JP Bold font (SIL Open Font License), as the outline of the glyph; made by tools/make_icon.py -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="%s"
        android:pathData="%s" />
</vector>
'''
(res / "drawable/ic_launcher_foreground.xml").write_text(vec % (BLUE, d), encoding="utf-8")
(res / "drawable/ic_launcher_monochrome.xml").write_text(vec % ("#000000", d), encoding="utf-8")
(res / "mipmap-anydpi/ic_launcher.xml").write_text('''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
''', encoding="utf-8")
(res / "mipmap-anydpi/ic_launcher_round.xml").write_text((res / "mipmap-anydpi/ic_launcher.xml").read_text(encoding="utf-8"), encoding="utf-8")
(res / "values/ic_launcher_background.xml").write_text('''<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="ic_launcher_background">#FFFFFF</color>
</resources>
''', encoding="utf-8")
print("vector path length", len(d))

# ---- the 512 px icon of the store listing (full square, white, the letter 58 percent of the height), and a preview with the round and squircle masks
from PIL import Image, ImageDraw, ImageFont

def render(size, frac):
    # a 4x canvas for smooth edges
    big = size * 4
    img = Image.new("RGB", (big, big), "white")
    dr = ImageDraw.Draw(img)
    # the same outline, as polygons: render the glyph with the font at a size that gives the wanted height
    fnt = ImageFont.truetype(FONT, int(big * frac * 1.3), index=[i for i, f in enumerate(col.fonts) if "JP" in f["name"].getDebugName(1)][0])
    bb = dr.textbbox((0, 0), CH, font=fnt)
    w, h = bb[2] - bb[0], bb[3] - bb[1]
    k = (big * frac) / max(w, h)
    fnt = ImageFont.truetype(FONT, int(fnt.size * k), index=[i for i, f in enumerate(col.fonts) if "JP" in f["name"].getDebugName(1)][0])
    bb = dr.textbbox((0, 0), CH, font=fnt)
    w, h = bb[2] - bb[0], bb[3] - bb[1]
    dr.text(((big - w) / 2 - bb[0], (big - h) / 2 - bb[1]), CH, font=fnt, fill=BLUE)
    return img.resize((size, size), Image.LANCZOS)

out = root / "docs" / "store"
out.mkdir(parents=True, exist_ok=True)
store = render(512, 0.56)
store.save(out / "icon-512.png")
# preview: how launchers mask it (a white icon needs an edge to be seen, so the preview sits on grey)
prev = Image.new("RGB", (3 * 220 + 40, 260), "#d9dde5")
for n, shape in enumerate(("circle", "squircle", "square")):
    ic = render(180, 0.46).convert("RGBA")  # adaptive: the letter is 46 of 108 = 43 percent of the canvas, which is cropped to 72 of 108 by the mask
    m = Image.new("L", (180, 180), 0)
    md = ImageDraw.Draw(m)
    if shape == "circle":
        md.ellipse((0, 0, 179, 179), fill=255)
    elif shape == "squircle":
        md.rounded_rectangle((0, 0, 179, 179), radius=56, fill=255)
    else:
        md.rounded_rectangle((0, 0, 179, 179), radius=20, fill=255)
    prev.paste(ic, (20 + n * 220, 40), m)
prev.save(out / "icon-preview.png")
print("png ok")
