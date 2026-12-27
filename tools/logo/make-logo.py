#!/usr/bin/env python3
"""Draws Foyarr's logo, app icon and TV banner from one source, so they always match.

The letters are Albert Sans SemiBold (OFL-1.1, the font the app already contains) turned into
paths, with the font's own kerning and a letter-spacing of -0.03em. Run from the repository's root
after `pip install fonttools uharfbuzz resvg_py`:

    python3 tools/logo/make-logo.py [folder to write to, default: this repository]

It writes the adaptive icon, the icons for Android 7, the banner, the start screen's picture, the
paths the app draws (WordmarkPaths.kt) and the pictures in docs/design.
"""
import pathlib
import sys

import resvg_py
import uharfbuzz as hb
from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont

REPO = pathlib.Path(__file__).resolve().parents[2]
FONT = REPO / "core/designsystem/src/main/res/font/albert_sans_semibold.ttf"
BLACK, LIGHT, CHAMPAGNE = "#000000", "#F4ECDF", "#D6B98A"
SPACING = -0.03
DENSITIES = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}

font = TTFont(FONT)
glyphs = font.getGlyphSet()
shaper = hb.Font(hb.Face(hb.Blob.from_file_path(str(FONT))))


def shape(text):
    """Glyph names and where they start, in font units."""
    buffer = hb.Buffer()
    buffer.add_str(text)
    buffer.guess_segment_properties()
    hb.shape(shaper, buffer, {"kern": True, "liga": False})
    x, result = 0, []
    for info, position in zip(buffer.glyph_infos, buffer.glyph_positions):
        result.append((font.getGlyphName(info.codepoint), x + position.x_offset))
        x += position.x_advance + SPACING * font["head"].unitsPerEm
    return result


def bounds(letters):
    boxes = []
    for name, x in letters:
        pen = BoundsPen(glyphs)
        glyphs[name].draw(TransformPen(pen, (1, 0, 0, 1, x, 0)))
        boxes.append(pen.bounds)
    return min(b[0] for b in boxes), min(b[1] for b in boxes), max(b[2] for b in boxes), max(b[3] for b in boxes)


class Word:
    """[text], its first [light] letters light and the others champagne, scaled and placed."""

    def __init__(self, text, light):
        self.letters, self.light = shape(text), light
        self.left, self.bottom, self.right, self.top = bounds(self.letters)
        self.width, self.height = self.right - self.left, self.top - self.bottom

    def path(self, letters, scale, x, y):
        pen = SVGPathPen(glyphs, ntos=lambda v: f"{v:.2f}".rstrip("0").rstrip("."))
        for name, at in letters:
            glyphs[name].draw(TransformPen(pen, (scale, 0, 0, -scale, x + (at - self.left) * scale, y + self.top * scale)))
        return pen.getCommands()

    def centred(self, width, height, letter_height):
        """Both paths with the letters [letter_height] high in the middle of a width x height canvas."""
        scale = letter_height / self.height
        x, y = (width - self.width * scale) / 2, (height - self.height * scale) / 2
        return self.path(self.letters[:self.light], scale, x, y), self.path(self.letters[self.light:], scale, x, y)


def svg(width, height, paths, background=BLACK, shape="rect"):
    back = {
        "rect": f'<rect width="{width:g}" height="{height:g}" fill="{background}"/>',
        "circle": f'<circle cx="{width / 2:g}" cy="{height / 2:g}" r="{width / 2:g}" fill="{background}"/>',
        "none": "",
    }[shape]
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width:g} {height:g}" width="{width:g}" height="{height:g}">'
            f'{back}<path fill="{LIGHT}" d="{paths[0]}"/><path fill="{CHAMPAGNE}" d="{paths[1]}"/></svg>\n')


def vector(width, height, viewport, paths, colours, note):
    body = "".join(f'    <path\n        android:fillColor="{c}"\n        android:pathData="{p}" />\n' for p, c in zip(paths, colours))
    return (f'<?xml version="1.0" encoding="utf-8"?>\n<!-- {note} Made by tools/logo/make-logo.py. -->\n'
            f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="{width:g}dp"\n    android:height="{height:g}dp"\n'
            f'    android:viewportWidth="{viewport[0]:g}"\n    android:viewportHeight="{viewport[1]:g}">\n{body}</vector>\n')


def main(out):
    def write(path, text):
        file = out / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(text) if isinstance(text, str) else file.write_bytes(text)

    def png(path, source, width):
        write(path, bytes(resvg_py.svg_to_bytes(svg_string=source, width=round(width))))

    res = "app/src/main/res/"
    word, icon = Word("foyarr", 4), Word("fr", 1)

    # Adaptive icon: 108 dp, of which launchers show the inner 72 dp and promise only a 66 dp circle.
    letters = 40
    canvas = icon.centred(108, 108, letters)
    corner = ((icon.width / icon.height * letters) ** 2 + letters ** 2) ** 0.5
    assert corner <= 66, "outside the safe zone"
    write(res + "drawable/ic_launcher_foreground.xml", vector(108, 108, (108, 108), canvas, (LIGHT, CHAMPAGNE), "The icon's letters inside the 66 dp safe zone."))
    write(res + "drawable/ic_launcher_monochrome.xml", vector(108, 108, (108, 108), canvas, ("#FFFFFFFF", "#FFFFFFFF"), "For themed icons: the system colours it."))
    adaptive = ('<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
                '    <background android:drawable="@color/ic_launcher_background" />\n    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n'
                '    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n</adaptive-icon>\n')
    write(res + "mipmap-anydpi-v26/ic_launcher.xml", adaptive)
    write(res + "mipmap-anydpi-v26/ic_launcher_round.xml", adaptive)

    # Android 7 knows only pictures: what the adaptive icon shows, 48 dp large.
    small = icon.centred(48, 48, letters * 48 / 72)
    banner = word.centred(320, 180, 80)
    for name, factor in DENSITIES.items():
        png(f"{res}mipmap-{name}/ic_launcher.png", svg(48, 48, small), 48 * factor)
        png(f"{res}mipmap-{name}/ic_launcher_round.png", svg(48, 48, small, shape="circle"), 48 * factor)
        png(f"{res}drawable-{name}/banner.png", svg(320, 180, banner), 160 * factor)

    # The start screen, before the app can draw: the wordmark in the size the app shows it.
    height = 56
    tight = word.centred(word.width / word.height * height, height, height)
    size = (word.width / word.height * height, height)
    write(res + "drawable/wordmark.xml", vector(*size, size, tight, (LIGHT, CHAMPAGNE), "The wordmark, for the window before the app draws."))
    write("core/designsystem/src/main/kotlin/io/github/blackrelaxoo/foyarr/core/designsystem/WordmarkPaths.kt",
          "package io.github.blackrelaxoo.foyarr.core.designsystem\n\n"
          "/** The letters of the wordmark as paths, " + f"{size[0]:.2f} x {height} units. Made by tools/logo/make-logo.py. */\n"
          "internal object WordmarkPaths {\n"
          f"    const val WIDTH = {size[0]:.2f}f\n    const val HEIGHT = {height}f\n"
          f'    const val FOYA = "{tight[0]}"\n    const val RR = "{tight[1]}"\n}}\n')

    docs = "docs/design/"
    for name, source, width in (
        ("logo", svg(960, 360, word.centred(960, 360, 180)), 1920),
        ("icon", svg(108, 108, icon.centred(108, 108, letters * 1.5)), 1024),
        ("icon-round", svg(108, 108, icon.centred(108, 108, letters * 1.5), shape="circle"), 1024),
        ("banner", svg(320, 180, banner), 1280),
    ):
        write(f"{docs}{name}.svg", source)
        png(f"{docs}{name}.png", source, width)


if __name__ == "__main__":
    main(pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else REPO)
