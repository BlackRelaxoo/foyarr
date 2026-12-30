#!/usr/bin/env python3
"""Draws Foyarr's own profile pictures from plain shapes: no stock art, no characters of anyone.

Every picture lives in a square of 100 x 100 and inside its circle (the rail and Jellyfin's web
client show it round). It has three colours only: light, champagne and the ground, so the app can put
any calm ground colour behind it. Run from anywhere, after `pip install resvg_py`:

    python3 tools/avatars/make-avatars.py [folder to write to, default: this repository]

It writes the paths the app draws (AvatarPaths.kt), one SVG per picture and an overview in docs/design/avatars.
"""
import math
import pathlib
import re
import sys

LIGHT, CHAMPAGNE = "#F4ECDF", "#D6B98A"
L, C, G = "LIGHT", "CHAMPAGNE", "GROUND"
# The first one is Foyarr's own black; the others are as dark as text on them needs.
GROUNDS = [("BLACK", "#000000"), ("NIGHT", "#16233A"), ("FOREST", "#15291F"), ("PLUM", "#2C1A33"), ("EARTH", "#33201A")]
K = 0.5522847498


# --- Shapes: every one a path of absolute M, L, C, Q and Z, so that it can be moved and turned -----

def n(value):
    return f"{value:.2f}".rstrip("0").rstrip(".")


def ellipse(x, y, rx, ry=None):
    ry = rx if ry is None else ry
    a, b = rx * K, ry * K
    return (f"M{n(x - rx)} {n(y)}C{n(x - rx)} {n(y - b)} {n(x - a)} {n(y - ry)} {n(x)} {n(y - ry)}"
            f"C{n(x + a)} {n(y - ry)} {n(x + rx)} {n(y - b)} {n(x + rx)} {n(y)}"
            f"C{n(x + rx)} {n(y + b)} {n(x + a)} {n(y + ry)} {n(x)} {n(y + ry)}"
            f"C{n(x - a)} {n(y + ry)} {n(x - rx)} {n(y + b)} {n(x - rx)} {n(y)}Z")


def box(x, y, w, h, r=0.0):
    k = r * (1 - K)
    return (f"M{n(x + r)} {n(y)}L{n(x + w - r)} {n(y)}C{n(x + w - k)} {n(y)} {n(x + w)} {n(y + k)} {n(x + w)} {n(y + r)}"
            f"L{n(x + w)} {n(y + h - r)}C{n(x + w)} {n(y + h - k)} {n(x + w - k)} {n(y + h)} {n(x + w - r)} {n(y + h)}"
            f"L{n(x + r)} {n(y + h)}C{n(x + k)} {n(y + h)} {n(x)} {n(y + h - k)} {n(x)} {n(y + h - r)}"
            f"L{n(x)} {n(y + r)}C{n(x)} {n(y + k)} {n(x + k)} {n(y)} {n(x + r)} {n(y)}Z")


def poly(*points):
    return "M" + "L".join(f"{n(x)} {n(y)}" for x, y in points) + "Z"


def line(*points):
    return "M" + "L".join(f"{n(x)} {n(y)}" for x, y in points)


def rays(x, y, outer, inner, count, start=-90.0):
    step = 180 / count
    return poly(*[(x + (outer if i % 2 == 0 else inner) * math.cos(math.radians(start + i * step)),
                   y + (outer if i % 2 == 0 else inner) * math.sin(math.radians(start + i * step))) for i in range(2 * count)])


def sparkle(x, y, r):
    return f"M{n(x)} {n(y - r)}Q{n(x)} {n(y)} {n(x + r)} {n(y)}Q{n(x)} {n(y)} {n(x)} {n(y + r)}Q{n(x)} {n(y)} {n(x - r)} {n(y)}Q{n(x)} {n(y)} {n(x)} {n(y - r)}Z"


def change(d, how):
    def pairs(match):
        numbers = [float(v) for v in re.findall(r"-?\d+(?:\.\d+)?", match.group(2))]
        moved = [how(numbers[i], numbers[i + 1]) for i in range(0, len(numbers), 2)]
        return match.group(1) + " ".join(f"{n(x)} {n(y)}" for x, y in moved)
    return re.sub(r"([MLCQ])([^MLCQZ]*)", pairs, d)


def turn(d, degrees, x=50, y=50):
    c, s = math.cos(math.radians(degrees)), math.sin(math.radians(degrees))
    return change(d, lambda a, b: (x + (a - x) * c - (b - y) * s, y + (a - x) * s + (b - y) * c))


def move(d, dx=0.0, dy=0.0, scale=1.0):
    return change(d, lambda a, b: (50 + (a - 50) * scale + dx, 50 + (b - 50) * scale + dy))


def mirror(d):
    return change(d, lambda a, b: (100 - a, b))


def both(role, d, *stroke):
    return [(role, d, *stroke), (role, mirror(d), *stroke)]


def turned(shapes, degrees, x=50, y=50):
    return [(s[0], turn(s[1], degrees, x, y), *s[2:]) for s in shapes]


def moved(shapes, dx=0.0, dy=0.0, scale=1.0):
    return [(s[0], move(s[1], dx, dy, scale), *([s[2] * scale] if len(s) > 2 else [])) for s in shapes]


# --- The pictures: (colour, path) is filled, (colour, path, width) is a line -----------------------

def reel():
    holes = [(G, ellipse(48 + 19 * math.cos(math.radians(a)), 47 + 19 * math.sin(math.radians(a)), 8)) for a in range(-90, 270, 72)]
    return [(C, "M48 77.3L85 77.3", 7), (L, ellipse(48, 47, 34))] + holes + [(G, ellipse(48, 47, 3.5))]


def popcorn():
    return [(L, ellipse(31, 38, 8)), (C, ellipse(42, 30, 9)), (L, ellipse(56, 27, 10)), (C, ellipse(68, 37, 8)), (L, ellipse(49, 39, 9)),
            (L, poly((25, 46), (75, 46), (68, 86), (32, 86))),
            (C, poly((35, 46), (45, 46), (46.4, 86), (39.2, 86))), (C, poly((55, 46), (65, 46), (60.8, 86), (53.6, 86))),
            (G, line((22, 46), (78, 46)), 2.2)]


def moon():
    return [(L, ellipse(46, 51, 32)), (G, ellipse(59, 43, 27)), (C, sparkle(66, 34, 10)), (C, sparkle(54, 53, 6)), (C, ellipse(78, 54, 2.2))]


def fox():
    return [(C, "M20 20L40 33C46 31 54 31 60 33L80 20C84 38 82 52 76 60L50 84L24 60C18 52 16 38 20 20Z")] + \
        both(G, poly((25, 29), (35, 36), (27, 43))) + both(L, "M22 56C36 52 47 62 50 84L24 60Z") + \
        both(G, "M33 51Q38 46 43 51", 3) + [(G, ellipse(50, 80, 5, 4))]


def mountain():
    return [(L, ellipse(71, 31, 8)), (L, poly((44, 78), (70, 46), (92, 78))), (G, poly((10, 78), (42, 24), (75, 78)), 4),
            (C, poly((10, 78), (42, 24), (75, 78))), (L, poly((42, 24), (55, 45.3), (48, 51), (42, 44), (36, 51), (29.4, 45.3)))]


def wave():
    return [(C, ellipse(66, 35, 12)),
            (L, "M10 76C10 46 28 26 52 26C68 26 77 37 75 48C70 41 60 40 55 46C47 55 58 70 92 70L92 82L10 82Z"),
            (G, "M20 72C22 50 34 38 50 35", 2.6), (G, "M32 74C32 58 38 49 46 45", 2.6), (G, "M45 74Q56 80 78 77", 2.6)]


def clapper():
    bar = [(C, box(18, 28, 64, 13, 2))] + [(G, poly((x, 41), (x + 8, 28), (x + 15, 28), (x + 7, 41))) for x in (22, 38, 54, 70)]
    bar[-1] = (G, poly((70, 41), (78, 28), (82, 28), (82, 34), (77, 41)))
    return turned(bar, -13, 20, 41) + [(L, box(18, 45, 64, 37, 5)), (G, poly((44, 54), (60, 63.5), (44, 73))), (G, ellipse(23, 38, 1.8))]


def planet():
    ring = turn(ellipse(50, 50, 42, 12), -20)
    top = turn("M27 50C27 37.3 37.3 27 50 27C62.7 27 73 37.3 73 50Q50 60 27 50Z", -20)
    return [(C, ellipse(50, 50, 23)), (G, ring, 9), (L, ring, 4.5), (C, top), (G, turn("M35 38Q48 43 63 38", -20), 2.4),
            (L, sparkle(24, 24, 7)), (L, ellipse(74, 80, 2.2))]


def boat():
    return [(L, line((49, 16), (49, 66)), 3), (L, "M53 18C66 30 74 46 76 60L53 60Z"), (C, "M45 26C38 40 30 52 24 60L45 60Z"),
            (C, "M18 66L82 66C80 74 76 80 70 80L30 80C24 80 20 74 18 66Z"), (L, "M22 88Q29 83 36 88Q43 93 50 88Q57 83 64 88Q71 93 78 88", 3)]


def lighthouse():
    return both(C, poly((41, 28), (12, 18), (12, 38))) + \
        [(L, poly((41, 40), (59, 40), (66, 86), (34, 86))), (C, poly((39.3, 51), (60.7, 51), (62.4, 62), (37.6, 62))),
         (C, poly((36, 73), (64, 73), (65.5, 83), (34.5, 83))), (L, box(37, 36, 26, 5, 1.5)), (L, box(42, 22, 16, 13)), (G, box(46, 24, 8, 9, 1)), (C, ellipse(50, 28.5, 3)),
         (L, "M40 22Q50 10 60 22Z")]


def balloon():
    return [(L, line((39, 62), (44, 78)), 2), (L, line((61, 62), (56, 78)), 2),
            (L, "M50 12C72 12 82 30 75 46C71 55 62 60 59 67L41 67C38 60 29 55 25 46C18 30 28 12 50 12Z"),
            (C, "M50 12C63 24 62 50 55 67L45 67C38 50 37 24 50 12Z"), (G, "M30 24C28 40 34 54 43 66", 1.8), (G, "M70 24C72 40 66 54 57 66", 1.8),
            (C, box(42, 77, 16, 12, 3)), (G, line((42, 81.5), (58, 81.5)), 1.6)]


def pine():
    return [(C, ellipse(75, 30, 8)), (C, box(46, 74, 8, 14, 1)), (L, poly((50, 42), (77, 77), (23, 77))), (G, poly((50, 27), (72, 57), (28, 57)), 4),
            (L, poly((50, 27), (72, 57), (28, 57))), (G, poly((50, 12), (66, 37), (34, 37)), 4), (L, poly((50, 12), (66, 37), (34, 37)))]


def ticket():
    return turned([(L, box(13, 31, 74, 38, 5)), (C, "M64 31L82 31C84.8 31 87 33.2 87 36L87 64C87 66.8 84.8 69 82 69L64 69Z"),
                   (G, ellipse(13, 50, 6)), (G, ellipse(87, 50, 6)), (G, rays(40, 50.5, 12, 5.2, 5))] + [(G, line((64, y), (64, y + 3.5)), 2.4) for y in (34, 42, 50, 58, 65)], -14)


def cup():
    return [(L, ellipse(67, 60, 11, 12), 6), (L, "M24 42L66 42L66 66C66 76 60 82 52 82L38 82C30 82 24 76 24 66Z"), (C, box(24, 52, 42, 8)),
            (C, "M35 34C30 28 40 24 35 17", 4), (C, "M46 34C41 28 51 24 46 17", 4), (C, "M57 34C52 28 62 24 57 17", 4), (L, line((20, 88), (72, 88)), 3.4)]


def campfire():
    return [(C, "M52 12C54 28 74 40 71 58C69 70 60 75 50 75C40 75 30 69 29 57C28 45 38 40 39 28C44 32 46 36 47 41C52 34 54 24 52 12Z"),
            (L, "M50 44C58 52 63 58 60 66C58 73 42 73 40 66C38 59 47 55 50 44Z"),
            (G, line((26, 88), (74, 75)), 12), (L, line((26, 88), (74, 75)), 7), (G, line((26, 75), (74, 88)), 12), (L, line((26, 75), (74, 88)), 7)]


def whale():
    return moved([(L, "M10 56C10 38 26 30 42 32C58 34 60 47 70 47C75 47 77 43 77 37C70 37 65 32 65 25C72 25 77 28 79 33C81 28 86 25 93 25C93 32 88 37 82 37C85 58 70 78 42 78C22 78 10 71 10 56Z"),
                  (C, "M12 63C28 71 48 70 64 65C59 74 52 78 42 78C24 78 13 72 12 63Z"), (G, ellipse(27, 54, 3)), (G, "M14 63Q24 68 32 64", 2.2),
                  (C, "M36 25C36 18 30 14 25 18", 3.6), (C, "M36 25C36 18 42 14 47 18", 3.6)], -1, 0, 0.95)


# The funny ones.

def pig():
    cigar = [(G, box(60, 69, 30, 8, 3), 3), (L, box(60, 69, 25, 8, 2.5)), (C, box(82, 69, 7, 8, 2.5)), (G, box(68, 69, 3.5, 8))]
    return both(C, "M24 40L19 17L42 25Z") + both(G, poly((26, 31), (24, 22), (34, 26))) + \
        [(C, ellipse(48, 52, 31, 29)), (L, ellipse(48, 58, 14, 10)), (G, ellipse(43, 58, 2.4, 3.6)), (G, ellipse(53, 58, 2.4, 3.6)),
         (G, line((31, 44), (41, 44)), 3), (G, "M33 45Q36 51 39 45Z"), (G, ellipse(60, 45, 3)), (G, "M54 37Q60 32 67 37", 2.6),
         (G, "M38 72Q48 77 60 72", 2.8)] + turned(cigar, 10, 60, 73) + [(L, "M88 66C94 60 82 56 87 49C90 45 87 42 84 40", 3)]


def cat():
    return [(L, "M21 16L39 29C46 27 54 27 61 29L79 16C82 30 82 42 81 54C80 72 66 82 50 82C34 82 20 72 19 54C18 42 18 30 21 16Z")] + \
        both(C, poly((26, 25), (35, 31), (26, 38))) + \
        [(G, line((19, 44), (81, 44)), 3.4)] + both(G, "M24 43L48 43L47 53C46 60 41 62 36 62C30 62 26 59 25 53Z") + \
        [(C, line((30, 55), (36, 48)), 2.6), (C, line((36, 56), (40, 51)), 2.2), (C, line((58, 55), (64, 48)), 2.6), (C, line((64, 56), (68, 51)), 2.2),
         (C, "M45 65L55 65L50 70Z"), (G, "M41 73Q46 77 50 71Q54 77 59 73", 2.4)] + both(G, line((22, 66), (33, 67)), 1.6) + both(G, line((24, 73), (34, 71)), 1.6)


def sloth():
    remote = [(G, box(66, 54, 14, 34, 4), 4), (L, box(66, 54, 14, 34, 4)), (C, ellipse(73, 60, 2.8))] + \
             [(G, ellipse(x, y, 1.4)) for y in (68, 73, 78) for x in (70.5, 75.5)]
    return [(C, "M14 100C14 76 30 66 48 66C62 66 72 78 74 100Z"), (C, ellipse(46, 42, 31, 28)), (L, ellipse(46, 46, 24, 20)),
            (C, turn(ellipse(34, 46, 9, 6), -24, 34, 46)), (C, turn(ellipse(58, 46, 9, 6), 24, 58, 46)),
            (G, "M30 46Q34 49 38 46", 2.8), (G, "M54 46Q58 49 62 46", 2.8), (G, ellipse(46, 50, 4.6, 3.4)), (G, "M35 55Q46 65 57 55", 2.6),
            (G, "M38 17Q44 13 46 20", 2.4)] + turned(remote, 12, 73, 71) + \
        [(G, "M44 98C52 92 60 88 78 82", 14), (C, "M44 98C52 92 60 88 78 82", 10)] + [(L, line((74 + i * 3.6, 78.5 + i * 3), (81 + i * 1.4, 75 + i * 3.6)), 2.4) for i in range(3)]


def raccoon():
    return both(C, ellipse(27, 21, 9.5)) + both(G, ellipse(28, 22, 4.6)) + \
        [(C, "M50 16C72 16 84 32 84 46C76 58 62 66 50 66C38 66 24 58 16 46C16 32 28 16 50 16Z"), (L, "M50 24C56 26 60 30 66 30C74 30 78 36 81 44C70 34 58 36 50 44C42 36 30 34 19 44C22 36 26 30 34 30C40 30 44 26 50 24Z")] + \
        both(G, "M47 45C40 36 28 36 20 46C28 57 42 56 47 45Z") + both(L, ellipse(35, 46, 4.6)) + both(G, ellipse(36, 46.6, 2.2)) + \
        [(L, ellipse(50, 56, 9, 8)), (G, ellipse(50, 52, 4.4, 3.2)), (G, "M46 58.5Q50 61.5 54 58.5", 2),
         (G, poly((30, 72), (70, 72), (66, 98), (34, 98)), 5), (L, ellipse(38, 69, 5.5)), (C, ellipse(47, 67, 5.5)), (L, ellipse(56, 68, 5.5)), (C, ellipse(63, 70, 4.6)),
         (L, poly((30, 73), (70, 73), (66, 98), (34, 98))), (C, poly((38, 73), (46, 73), (47, 98), (40.6, 98))), (C, poly((54, 73), (62, 73), (59.4, 98), (53, 98)))] + \
        both(G, ellipse(29, 82, 6.5), 3) + both(C, ellipse(29, 82, 6.5))


def owl():
    return [(C, "M22 100C18 78 22 60 32 54L68 54C78 60 82 78 78 100Z"), (L, "M38 54L62 54L50 80Z"), (G, "M36 52L50 80L50 100", 2.4), (G, "M64 52L50 80", 2.4),
            (L, "M31 53L43 82L36 85L25 60Z"), (L, "M69 53L57 82L64 85L75 60Z"),
            (L, box(21, 83, 58, 7, 2)), (G, line((21, 82), (79, 82)), 1.6), (L, "M54 88L62 98", 5), (G, ellipse(50, 86.5, 5), 2), (L, ellipse(50, 86.5, 5)),
            (L, "M22 10C32 18 40 18 50 18C60 18 68 18 78 10C82 24 82 34 78 42C73 54 62 58 50 58C38 58 27 54 22 42C18 34 18 24 22 10Z")] + \
        both(C, ellipse(37, 35, 11.5)) + both(G, ellipse(37, 35, 8)) + both(L, ellipse(39, 33, 2.4)) + \
        both(L, "M27 29L47 29L47 25L27 24Z") + [(C, "M45 43L55 43L50 52Z"), (G, line((28, 29), (46, 31)), 2.2), (G, line((72, 29), (54, 31)), 2.2)]


def dog():
    return [(L, "M50 18C68 18 76 32 76 50C76 70 64 84 50 84C36 84 24 70 24 50C24 32 32 18 50 18Z")] + \
        both(G, "M32 20C18 18 10 32 12 52C13 62 22 64 26 54C28 44 26 32 32 20Z", 3) + both(C, "M32 20C18 18 10 32 12 52C13 62 22 64 26 54C28 44 26 32 32 20Z") + \
        [(G, line((20, 41), (80, 41)), 4), (G, box(25, 33, 50, 19, 4)), (C, box(28.5, 36.5, 18, 12, 2)), (L, box(53.5, 36.5, 18, 12, 2)), (G, "M46 53L50 46L54 53Z"),
         (G, "M42 59Q50 54 58 59Q56 66 50 66Q44 66 42 59Z"), (G, line((50, 65), (50, 70)), 2.4), (G, "M39 70Q45 75 50 70Q55 75 61 70", 2.6), (C, "M45.5 74L56 74L56 79C56 85 45.5 85 45.5 79Z")]


def duck():
    front = "M14 68C18 84 78 84 82 68"
    return [(C, ellipse(48, 67, 34, 10), 9), (L, "M16 52C24 58 30 54 38 52L62 52C72 56 73 66 70 76L26 76C20 70 14 62 16 52Z"), (L, ellipse(54, 34, 19)), (L, box(40, 42, 24, 20)),
            (C, "M68 34C76 33 86 35 88 39C84 45 74 46 68 44Z"), (G, line((71, 39.5), (85, 39.5)), 1.8),
            (G, "M35 29L73 29", 4.2), (G, ellipse(60, 30, 9.5)), (C, ellipse(60, 30, 6.6)), (G, ellipse(61.5, 30.5, 2.4)), (L, "M52 15C50 8 58 6 60 10", 3),
            (G, front, 18), (C, front, 13), (L, "M27 73L23 81", 7), (L, "M48 77L48 84", 7), (L, "M69 73L73 81", 7)]


def hedgehog():
    return [(C, rays(50, 47, 39, 30, 23))] + \
        [(L, "M50 42C58 34 73 38 75 54C77 68 62 74 57 82C54 87 46 87 43 82C38 74 23 68 25 54C27 38 42 34 50 42Z")] + \
        both(G, "M33 55Q38 50 43 55", 2.8) + [(G, ellipse(50, 82, 5.6, 4.8)), (G, "M43 69Q50 75 57 69", 2.4),
         (G, "M18 54C16 16 84 16 82 54", 11), (L, "M18 54C16 16 84 16 82 54", 6)] + both(G, box(10, 45, 14, 24, 6), 4) + both(L, box(10, 45, 14, 24, 6)) + both(C, box(20, 48, 6, 18, 3))


# For kids' profiles.

def bear():
    return both(C, ellipse(27, 28, 12)) + both(L, ellipse(28, 29, 6)) + [(C, ellipse(50, 54, 31, 29)), (L, ellipse(50, 64, 14, 11)), (G, ellipse(50, 59, 5, 3.8)), (G, "M43 66Q50 73 57 66", 2.6)] + \
        both(G, ellipse(38, 47, 3.4)) + both(L, ellipse(39.2, 45.8, 1.1))


def bunny():
    return [(L, turn(ellipse(38, 26, 8.5, 20), -8, 38, 44)), (C, turn(ellipse(38, 27, 4, 14), -8, 38, 44)),
            (L, "M56 44C54 28 58 12 68 10C78 8 88 20 88 32C84 36 78 32 74 26C72 32 70 38 68 44Z"), (C, "M74 25C76 16 84 22 86 31C81 33 77 30 74 25Z"),
            (L, ellipse(50, 60, 28, 25))] + both(G, ellipse(39, 56, 3.4)) + both(L, ellipse(40.2, 54.8, 1.1)) + both(C, ellipse(31, 66, 4.6)) + \
        [(C, "M46 62L54 62L50 66.5Z"), (G, "M42 69Q46 73 50 68Q54 73 58 69", 2.4), (G, box(46.4, 71.5, 7.2, 7, 1), 1.4), (L, box(46.4, 71.5, 7.2, 7, 1))]


def rocket():
    ship = [(C, "M42 74C42 84 46 88 50 96C54 88 58 84 58 74Z"), (L, "M46 74C46 80 48 83 50 88C52 83 54 80 54 74Z")] + both(C, "M35 48C24 54 21 64 23 76L37 68Z") + \
        [(L, "M50 6C66 20 68 46 62 72L38 72C32 46 34 20 50 6Z"), (C, "M50 6C56 11 60 18 62 25L38 25C40 18 44 11 50 6Z"), (G, ellipse(50, 40, 9)), (C, ellipse(50, 40, 6)), (G, line((39, 64), (61, 64)), 2.4)]
    return moved(turned(ship, 38), 2, 0, 0.9) + [(C, sparkle(24, 30, 7)), (L, sparkle(76, 72, 6)), (L, ellipse(40, 18, 2))]


def octopus():
    legs = [(L, "M30 60C28 74 14 70 14 82", 8), (L, "M38 62C38 78 28 78 28 90", 8), (L, "M46 64C46 80 43 82 43 92", 8)]
    return legs + [(s[0], mirror(s[1]), *s[2:]) for s in legs] + [(L, "M50 12C72 12 82 28 80 44C79 56 74 66 70 68L30 68C26 66 21 56 20 44C18 28 28 12 50 12Z")] + \
        both(G, ellipse(40, 44, 4.4)) + both(L, ellipse(41.4, 42.4, 1.5)) + both(C, ellipse(30, 53, 4.6)) + [(G, "M42 53Q50 62 58 53", 2.8), (C, ellipse(38, 24, 4)), (C, ellipse(49, 19, 2.6)), (C, ellipse(62, 26, 5))]


def dino():
    return moved([(C, "M8 60C16 74 24 72 34 58L60 56L60 78L30 78C16 78 10 70 8 60Z"), (C, ellipse(46, 66, 23, 15)), (C, "M60 62C68 56 68 46 68 36", 13), (C, ellipse(74, 33, 13, 9.5)),
            (C, box(30, 70, 10, 18, 3)), (C, box(52, 70, 10, 18, 3)), (G, ellipse(76, 31, 2.4)), (G, "M76 38Q82 39 85 35", 2.2), (L, ellipse(38, 62, 4)), (L, ellipse(50, 59, 3)), (L, ellipse(47, 69, 3.4))] + \
        turned([(L, poly((61, 24), (77, 24), (69, 6))), (G, line((64.5, 19), (74, 15)), 2.2), (C, ellipse(69, 6, 3.4))], 4, 69, 24) + [(L, sparkle(30, 32, 8)), (L, ellipse(46, 24, 2)), (L, ellipse(20, 46, 1.8))], 0, 2, 0.93)


def penguin():
    return [(C, "M44 14C62 14 68 28 68 46C70 66 66 88 44 88C22 88 18 66 20 46C20 28 26 14 44 14Z"), (L, "M44 40C48 26 62 28 62 40C62 46 60 50 60 56C62 72 58 82 44 82C30 82 26 72 28 56C28 50 26 46 26 40C26 28 40 26 44 40Z"),
            (G, ellipse(36, 39, 3)), (G, ellipse(52, 39, 3)), (C, "M38 45L50 45L44 53Z"), (L, ellipse(34, 89, 8, 4)), (L, ellipse(54, 89, 8, 4)),
            (C, "M66 52C74 58 76 62 78 64", 8), (C, "M22 50C16 58 14 64 14 70", 7),
            (G, poly((70, 50), (86, 50), (79, 74)), 3), (C, poly((70, 50), (86, 50), (79, 74))), (G, line((74, 52), (81, 66)), 1.4), (G, line((82, 52), (77, 66)), 1.4),
            (L, ellipse(78, 44, 9.5)), (L, "M70 46L70 54Q72 57 74 54L74 48Z"), (C, ellipse(78, 33.5, 2.6)), (G, "M40 57Q44 60 48 57", 2)]


def snail():
    hat = [(C, poly((-6, 0), (6, 0), (0, -10))), (L, ellipse(0, -11, 2.8)), (L, line((-6, 0), (6, 0)), 3)]
    def on(x, y):
        return [(s[0], change(s[1], lambda a, b: (a + x, b + y)), *s[2:]) for s in hat]
    return [(L, line((69, 58), (65, 34)), 3.6), (L, line((77, 58), (83, 36)), 3.6), (L, "M10 82C18 84 24 78 30 70L58 70C60 60 62 52 72 52C84 52 88 62 85 70C82 80 74 84 62 84L16 84C12 84 10 83 10 82Z"),
            (G, ellipse(42, 54, 27)), (C, ellipse(42, 54, 25)), (G, "M42 54C42 50 48 50 48 55C48 62 36 62 35 54C34 44 50 42 54 52C58 64 46 72 36 69", 3.4),
            (L, ellipse(65, 32, 4.6)), (L, ellipse(83, 34, 4.6)), (G, ellipse(66, 32.4, 1.8)), (G, ellipse(82, 34.4, 1.8)), (G, "M72 69Q77 74 81 68", 2.4)] + on(65, 26) + on(83, 28)


def chick():
    return [(C, "M46 20C42 12 48 8 50 14C52 8 58 12 54 20Z"), (C, ellipse(50, 46, 27))] + both(G, ellipse(40, 45, 3.4)) + both(L, ellipse(41.2, 43.8, 1.1)) + both(L, ellipse(32, 53, 3.8)) + \
        [(G, "M44 51L56 51L50 59Z"), (G, "M19 62L28 54L36 63L44 55L52 64L60 55L68 63L74 55L81 62C82 78 68 90 50 90C32 90 18 78 19 62Z", 4),
         (L, "M19 62L28 54L36 63L44 55L52 64L60 55L68 63L74 55L81 62C82 78 68 90 50 90C32 90 18 78 19 62Z"), (G, "M36 78L42 72L46 79", 2)] + \
        turned([(G, "M32 27L39 32L45 26L51 32L57 26L63 31L68 26C66 14 58 9 50 9C42 9 34 15 32 27Z", 3), (L, "M32 27L39 32L45 26L51 32L57 26L63 31L68 26C66 14 58 9 50 9C42 9 34 15 32 27Z")], 12, 50, 30)


CALM = [reel, popcorn, moon, fox, mountain, wave, clapper, planet, boat, lighthouse, balloon, pine, ticket, cup, campfire, whale]
FUNNY = [pig, cat, sloth, raccoon, owl, dog, duck, hedgehog]
KIDS = [bear, bunny, rocket, octopus, dino, penguin, snail, chick]


def element(shape, ground):
    colour = {L: LIGHT, C: CHAMPAGNE, G: ground}[shape[0]]
    if len(shape) == 2:
        return f'<path d="{shape[1]}" fill="{colour}"/>'
    return f'<path d="{shape[1]}" fill="none" stroke="{colour}" stroke-width="{n(shape[2])}" stroke-linecap="round" stroke-linejoin="round"/>'


def svg(shapes, ground=GROUNDS[0][1]):
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100"><path d="M0 0H100V100H0Z" fill="{ground}"/>' + "".join(element(s, ground) for s in shapes) + "</svg>\n"


def overview():
    """All pictures round, as in the rail, and below them the grounds."""
    parts, y = [], 20
    for group in (CALM, FUNNY, KIDS):
        for i, draw in enumerate(group):
            x, top = 20 + i % 8 * 120, y + i // 8 * 120
            parts.append(f'<g transform="translate({x} {top})" clip-path="url(#round)"><path d="M0 0H100V100H0Z" fill="#000000"/>{"".join(element(s, "#000000") for s in draw())}</g>')
        y += (len(group) + 7) // 8 * 120 + 20
    for i, (_, ground) in enumerate(GROUNDS):
        for j, draw in enumerate((fox, cat)):
            x = 20 + i * 192 + j * 88
            parts.append(f'<g transform="translate({x} {y}) scale(.8)" clip-path="url(#round)"><path d="M0 0H100V100H0Z" fill="{ground}"/>{"".join(element(s, ground) for s in draw())}</g>')
    height = y + 100
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 980 {height}" width="1960" height="{height * 2}"><defs><clipPath id="round"><circle cx="50" cy="50" r="50"/></clipPath></defs>'
            f'<path d="M0 0H980V{height}H0Z" fill="#1C1C1C"/>' + "".join(parts) + "</svg>\n")


def kotlin():
    out = ["package io.github.blackrelaxoo.foyarr.profiles", "", "// Written by tools/avatars/make-avatars.py. Change the pictures there.", "",
           "/** One shape in a square of 100 x 100: filled, or a line when [line] is above 0. */",
           "class AvatarShape(val colour: AvatarColour, val path: String, val line: Float = 0f)", "",
           "enum class AvatarColour { LIGHT, CHAMPAGNE, GROUND }", "", "enum class AvatarGroup { CALM, FUNNY, KIDS }", "",
           "/** Foyarr's own profile pictures. The names are stored, so they stay. */", "enum class Avatar(val group: AvatarGroup) {"]
    names = [(draw, group) for group, draws in (("CALM", CALM), ("FUNNY", FUNNY), ("KIDS", KIDS)) for draw in draws]
    for draw, group in names:
        out.append(f"    {draw.__name__.upper()}(AvatarGroup.{group}),")
    out += ["}", "", "/** What lies behind the picture; the first is Foyarr's black. */", "enum class AvatarGround(val argb: Long) {"]
    out += [f"    {name}(0xFF{colour[1:]})," for name, colour in GROUNDS]
    out += ["}", "", "fun shapesOf(avatar: Avatar): List<AvatarShape> = when (avatar) {"]
    for draw, _ in names:
        out.append(f"    Avatar.{draw.__name__.upper()} -> listOf(")
        for s in draw():
            out.append(f'        AvatarShape(AvatarColour.{s[0]}, "{s[1]}"' + (f", {n(s[2])}f" if len(s) > 2 else "") + "),")
        out.append("    )")
    return "\n".join(out + ["}", ""])


def main():
    import resvg_py
    root = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else pathlib.Path(__file__).resolve().parents[2]
    design = root / "docs/design/avatars"
    design.mkdir(parents=True, exist_ok=True)
    code = root / "app/src/main/kotlin/io/github/blackrelaxoo/foyarr/profiles/AvatarPaths.kt"
    code.parent.mkdir(parents=True, exist_ok=True)
    code.write_text(kotlin())
    for draw in CALM + FUNNY + KIDS:
        (design / f"{draw.__name__}.svg").write_text(svg(draw()))
    (design / "overview.png").write_bytes(bytes(resvg_py.svg_to_bytes(svg_string=overview())))


if __name__ == "__main__":
    main()
