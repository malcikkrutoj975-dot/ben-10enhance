#!/usr/bin/env python3
"""
Generates the starter 3D assets of the mod:

  assets/ben10/geo/<alien>.geo.json          (GeckoLib / Bedrock geometry)
  assets/ben10/textures/entity/<alien>.png
  assets/ben10/animations/alien.animation.json   (shared by all aliens)
  assets/ben10/models/item/omnitrix.json         (vanilla 3D item model)
  assets/ben10/textures/item/omnitrix.png
  assets/ben10/icon.png

These are *starter* models built from cubes so the mod works right away.
Open the .geo.json files in Blockbench (plugin "GeckoLib Animation Utils") to refine them,
or replace them with your own models - just keep the file names and the bone names
(body, head, right_arm, left_arm, right_leg, left_leg) so the shared animations keep working.

Run:  python3 tools/generate_assets.py          (needs: pip install pillow)
"""
import json
import math
import os
import random
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "ben10")


def out(*parts):
    path = os.path.join(ASSETS, *parts)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    return path


# --------------------------------------------------------------------------- colours

def hexc(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def mul(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c)


def mix(a, b, t):
    return tuple(int(a[i] * (1 - t) + b[i] * t) for i in range(3))


FACE_SHADE = {"up": 1.14, "down": 0.62, "north": 1.0, "south": 0.84, "east": 0.92, "west": 0.92}


# --------------------------------------------------------------------------- cubes / packing

class Cube:
    def __init__(self, origin, size, style="solid", base="#888888", accent=None,
                 rotation=None, pivot=None, deco=None, noise=10, emit=False):
        self.origin = list(map(float, origin))
        self.size = list(map(int, size))
        self.style = style
        self.base = hexc(base)
        self.accent = hexc(accent) if accent else None
        self.rotation = rotation
        self.pivot = pivot
        self.deco = deco          # callable(painter, cube) for eyes, emblems, ...
        self.noise = noise
        self.emit = emit
        self.uv = None

    @property
    def region(self):
        w, h, d = self.size
        return 2 * (d + w), d + h

    def faces(self):
        """Face rectangles in the texture: name -> (x, y, w, h)."""
        u, v = self.uv
        w, h, d = self.size
        return {
            "up": (u + d, v, w, d),
            "down": (u + d + w, v, w, d),
            "east": (u, v + d, d, h),
            "north": (u + d, v + d, w, h),
            "west": (u + d + w, v + d, d, h),
            "south": (u + 2 * d + w, v + d, w, h),
        }


class Bone:
    def __init__(self, name, pivot, cubes, parent=None):
        self.name = name
        self.pivot = list(map(float, pivot))
        self.cubes = cubes
        self.parent = parent


def pack(cubes, tex):
    """Simple shelf packer. Returns True when everything fits into tex x tex pixels."""
    x = y = shelf = 0
    for cube in sorted(cubes, key=lambda c: -c.region[1]):
        rw, rh = cube.region
        if x + rw > tex:
            x = 0
            y += shelf
            shelf = 0
        if y + rh > tex:
            return False
        cube.uv = (x, y)
        x += rw
        shelf = max(shelf, rh)
    return True


# --------------------------------------------------------------------------- painting

class Painter:
    def __init__(self, tex, seed):
        self.tex = tex
        self.img = Image.new("RGBA", (tex, tex), (0, 0, 0, 0))
        self.px = self.img.load()
        self.glow = Image.new("RGBA", (tex, tex), (0, 0, 0, 0))   # emissive pixels (lava, eyes, visor ...)
        self.gpx = self.glow.load()
        self.rng = random.Random(seed)

    def put(self, x, y, color, glow=False):
        if 0 <= x < self.tex and 0 <= y < self.tex:
            self.px[x, y] = tuple(color) + (255,)
            if glow:
                self.gpx[x, y] = tuple(color) + (255,)

    def face_put(self, cube, face, i, j, color, shade=True, glow=True):
        """Put a pixel at (i, j) of a face. Used by eye / emblem decorations (they glow)."""
        fx, fy, fw, fh = cube.faces()[face]
        if 0 <= i < fw and 0 <= j < fh:
            self.put(fx + i, fy + j, mul(color, FACE_SHADE[face]) if shade else color, glow)

    def paint_cube(self, cube):
        for face, (fx, fy, fw, fh) in cube.faces().items():
            cracks = self._cracks(fw, fh) if cube.style == "lava" else None
            for j in range(fh):
                for i in range(fw):
                    c = self._texel(cube, face, i, j, fw, fh, cracks)
                    n = self.rng.randint(-cube.noise, cube.noise)
                    c = tuple(max(0, min(255, v + n)) for v in c)
                    edge = i == 0 or j == 0 or i == fw - 1 or j == fh - 1
                    emits = (cube.style in ("ember", "glow") or cube.emit
                             or (cube.style == "lava" and (i, j) in cracks))
                    if edge and cube.style not in ("glow", "ember"):
                        c = mul(c, 0.86)
                    self.put(fx + i, fy + j, mul(c, FACE_SHADE[face]) if not emits else c, emits)
        if cube.deco:
            cube.deco(self, cube)

    def _cracks(self, w, h):
        mask = set()
        for _ in range(max(1, (w * h) // 14)):
            x, y = self.rng.randrange(w), self.rng.randrange(h)
            for _ in range(self.rng.randint(2, 5)):
                mask.add((x, y))
                x = max(0, min(w - 1, x + self.rng.choice((-1, 0, 1))))
                y = max(0, min(h - 1, y + self.rng.choice((0, 1))))
        return mask

    def _texel(self, cube, face, i, j, w, h, cracks):
        base, acc, style = cube.base, cube.accent, cube.style
        if style == "solid":
            return base
        if style == "lava":      # dark rock with glowing cracks
            return acc if (i, j) in cracks else base
        if style == "ember":     # bright gradient yellow -> orange
            t = j / max(1, h - 1)
            return mix(acc or hexc("#fff3a0"), base, t)
        if style == "glow":
            t = abs(i - w / 2) / max(1, w / 2)
            return mix(acc or base, base, t * 0.6)
        if style == "crystal":   # facets
            k = ((i + j) // 3 + (i // 4)) % 3
            c = [mul(base, 0.85), base, mul(base, 1.2)][k]
            if self.rng.random() < 0.05:
                c = hexc("#e8fff0")
            return c
        if style == "muscle":    # skin with darker lines
            c = base
            if (i * 3 + j) % 7 == 0:
                c = mul(base, 0.82)
            return c
        if style == "stripe":    # horizontal accent stripe in the middle
            if h >= 3 and abs(j - h // 2) <= max(0, h // 6):
                return acc or base
            return base
        if style == "vstripe":
            if w >= 3 and abs(i - w // 2) <= max(0, w // 6):
                return acc or base
            return base
        return base


# --------------------------------------------------------------------------- decorations

def eyes(color, pupil=None, rows=None, spots=None):
    """Draw eyes on the north (front) face of a cube. spots = [(i, j, w, h), ...]"""
    def deco(p, cube):
        for (i, j, w, h) in spots:
            for dj in range(h):
                for di in range(w):
                    p.face_put(cube, "north", i + di, j + dj, color, shade=False)
            if pupil:
                p.face_put(cube, "north", i + w // 2, j + h // 2, pupil, shade=False)
    return deco


def emblem(color, rows):
    """Draw a small ASCII emblem centred on the north face. rows: list of strings, '#' = pixel."""
    def deco(p, cube):
        fx, fy, fw, fh = cube.faces()["north"]
        ew, eh = max(len(r) for r in rows), len(rows)
        ox, oy = (fw - ew) // 2, (fh - eh) // 2
        for j, row in enumerate(rows):
            for i, ch in enumerate(row):
                if ch == "#":
                    p.face_put(cube, "north", ox + i, oy + j, color, shade=False)
    return deco


HOURGLASS = [
    "#####",
    ".###.",
    "..#..",
    ".###.",
    "#####",
]


def both(*fns):
    def deco(p, cube):
        for f in fns:
            f(p, cube)
    return deco


# --------------------------------------------------------------------------- alien designs

def limb_pair(name_r, name_l, parent, pivot_r, pivot_l, cubes_r, cubes_l):
    return [Bone(name_r, pivot_r, cubes_r, parent), Bone(name_l, pivot_l, cubes_l, parent)]


def mirror(cubes):
    """Mirror a list of cubes from the right side (x < 0) to the left side (x > 0)."""
    out_cubes = []
    for c in cubes:
        ox, oy, oz = c.origin
        w, h, d = c.size
        n = Cube([-ox - w, oy, oz], [w, h, d], c.style, "#%02x%02x%02x" % c.base,
                 ("#%02x%02x%02x" % c.accent) if c.accent else None,
                 None, None, c.deco, c.noise, c.emit)
        if c.rotation:
            n.rotation = [c.rotation[0], -c.rotation[1], -c.rotation[2]]
            n.pivot = [-c.pivot[0], c.pivot[1], c.pivot[2]]
            n.origin = [-c.origin[0] - c.size[0], c.origin[1], c.origin[2]]
        out_cubes.append(n)
    return out_cubes


def heatblast():
    rock, crack, ember, glow = "#2a1f1d", "#ff7a1a", "#ff5a0a", "#ffe066"
    bones = [
        Bone("body", [0, 12, 0], [
            Cube([-4, 14, -2], [8, 10, 4], "lava", rock, crack),
            Cube([-4, 12, -2], [8, 2, 4], "ember", "#ff6a10", "#ffd34d", noise=12),            # belt
            Cube([-2, 16, -3], [4, 6, 1], "ember", ember, glow, noise=14,                       # chest core
                 deco=emblem(hexc("#fff4c4"), HOURGLASS)),
            Cube([-1, 19, 2], [2, 6, 2], "ember", "#ff7a1a", "#ffd34d", noise=14),              # back flames
            Cube([-3, 17, 2], [2, 5, 2], "ember", "#ff6a10", "#ffd34d", noise=14),
            Cube([1, 17, 2], [2, 5, 2], "ember", "#ff6a10", "#ffd34d", noise=14),
        ]),
        Bone("head", [0, 24, 0], [
            Cube([-3, 24, -3], [6, 7, 6], "ember", "#ff8a1f", glow, noise=14,
                 deco=eyes(hexc("#ffffff"), hexc("#ff3b00"), spots=[(1, 3, 1, 1), (4, 3, 1, 1)])),
            Cube([-3, 28, -4], [6, 1, 1], "lava", rock, crack),                                  # brow
            Cube([-2, 23, -2], [4, 1, 4], "lava", rock, crack),                                  # neck
        ], "body"),
        Bone("flame", [0, 31, 0], [
            Cube([-3, 31, -3], [6, 3, 6], "ember", "#ff6a10", "#ffd34d", noise=16),
            Cube([-2, 34, -2], [4, 4, 4], "ember", "#ff8a1f", "#ffe680", noise=16),
            Cube([-1, 38, -1], [2, 5, 2], "ember", "#ffb347", "#fff2b0", noise=12),
            Cube([-5, 28, -1], [2, 5, 2], "ember", "#ff6a10", "#ffd34d", noise=16),
            Cube([3, 28, -1], [2, 5, 2], "ember", "#ff6a10", "#ffd34d", noise=16),
            Cube([-4, 31, 1], [2, 4, 2], "ember", "#ff7a1a", "#ffd34d", noise=16),
            Cube([2, 31, 1], [2, 4, 2], "ember", "#ff7a1a", "#ffd34d", noise=16),
        ], "head"),
    ]
    arm_r = [Cube([-8, 15, -2], [4, 9, 4], "lava", rock, crack),
             Cube([-8, 12, -2], [4, 3, 4], "ember", ember, glow),
             Cube([-9, 23, -1], [2, 4, 2], "ember", "#ff6a10", "#ffd34d", noise=14),
             Cube([-7, 11, -1], [2, 2, 2], "ember", "#ffb347", "#fff2b0", noise=10)]
    bones += limb_pair("right_arm", "left_arm", "body", [-5, 22, 0], [5, 22, 0], arm_r, mirror(arm_r))
    leg_r = [Cube([-4, 5, -2], [4, 7, 4], "lava", rock, crack),
             Cube([-4, 0, -2], [4, 5, 4], "ember", ember, glow),
             Cube([-5, 6, -1], [1, 3, 2], "ember", "#ff6a10", "#ffd34d", noise=14)]
    bones += limb_pair("right_leg", "left_leg", None, [-2, 12, 0], [2, 12, 0], leg_r, mirror(leg_r))
    return bones


def four_arms():
    red, dark, black, stripe = "#c4302b", "#8e1f1c", "#16161a", "#d9d9d9"
    bones = [
        Bone("body", [0, 12, 0], [
            Cube([-5, 17, -3], [10, 8, 6], "muscle", red, noise=8,
                 deco=emblem(hexc("#23c34a"), HOURGLASS)),
            Cube([-5, 12, -3], [10, 5, 6], "stripe", black, stripe, noise=4),
            Cube([-4, 18, -4], [2, 6, 1], "solid", black, noise=3),                              # harness straps
            Cube([2, 18, -4], [2, 6, 1], "solid", black, noise=3),
            Cube([-4, 22, -4], [8, 2, 1], "solid", black, noise=3),
            Cube([-3, 25, -2], [6, 1, 4], "muscle", dark, noise=6),                              # traps
            Cube([-4, 19, 3], [8, 5, 1], "muscle", dark, noise=8),                               # back muscles
        ]),
        Bone("head", [0, 25, 0], [
            Cube([-3, 25, -3], [6, 6, 6], "muscle", red, noise=8,
                 deco=eyes(hexc("#fff6a8"), hexc("#7a0000"),
                           spots=[(0, 2, 2, 1), (4, 2, 2, 1), (1, 4, 1, 1), (4, 4, 1, 1)])),
            Cube([-3, 31, -3], [6, 1, 6], "solid", dark, noise=4),
            Cube([-3, 29, -4], [6, 2, 1], "solid", dark, noise=6),
            Cube([-2, 25, -4], [4, 1, 1], "solid", dark, noise=6),                               # chin
            Cube([-1, 32, -1], [2, 2, 2], "solid", dark, noise=6),                               # crest
        ], "body"),
    ]
    arm_r = [Cube([-11, 17, -2], [6, 7, 5], "muscle", red, noise=8),
             Cube([-11, 14, -2], [6, 3, 5], "solid", black, noise=4),
             Cube([-11, 9, -2], [6, 5, 5], "muscle", red, noise=8),
             Cube([-11, 6, -3], [6, 3, 7], "muscle", dark, noise=8),
             Cube([-12, 22, -1], [1, 4, 3], "solid", dark, noise=6),                              # shoulder spikes
             Cube([-12, 19, -1], [1, 3, 3], "solid", dark, noise=6),
             Cube([-11, 4, -3], [1, 2, 1], "solid", dark, noise=6),                               # knuckle spikes
             Cube([-8, 4, -3], [1, 2, 1], "solid", dark, noise=6)]
    bones += limb_pair("right_arm", "left_arm", "body", [-5, 23, 0], [5, 23, 0], arm_r, mirror(arm_r))
    arm2_r = [Cube([-10, 12, -7], [5, 6, 4], "muscle", red, noise=8),
              Cube([-10, 9, -7], [5, 3, 4], "solid", black, noise=4),
              Cube([-10, 5, -8], [5, 4, 5], "muscle", dark, noise=8)]
    bones += limb_pair("right_arm2", "left_arm2", "body", [-5, 18, 0], [5, 18, 0], arm2_r, mirror(arm2_r))
    leg_r = [Cube([-6, 6, -3], [6, 6, 6], "stripe", black, stripe, noise=4),
             Cube([-6, 2, -3], [6, 4, 6], "muscle", red, noise=8),
             Cube([-6, 0, -4], [6, 2, 7], "solid", black, noise=4)]
    bones += limb_pair("right_leg", "left_leg", None, [-3, 12, 0], [3, 12, 0], leg_r, mirror(leg_r))
    return bones


def xlr8():
    blue, black, visor, light = "#2f7de1", "#14171f", "#38ff7a", "#c7d6ee"
    bones = [
        Bone("body", [0, 12, 0], [
            Cube([-3, 17, -2], [6, 7, 4], "vstripe", blue, black, noise=6,
                 deco=emblem(hexc("#38ff7a"), HOURGLASS)),
            Cube([-3, 12, -2], [6, 5, 4], "solid", black, noise=4),
            Cube([-2, 17, 2], [4, 5, 2], "solid", blue, noise=6),                                # exhaust
            Cube([-3, 20, 2], [1, 5, 3], "solid", black, noise=4),                               # back fins
            Cube([2, 20, 2], [1, 5, 3], "solid", black, noise=4),
            Cube([-2, 12, -3], [4, 2, 1], "glow", visor, "#d6ffe3", noise=3),                    # belt light
        ]),
        Bone("head", [0, 24, 0], [
            Cube([-3, 24, -5], [6, 6, 9], "solid", black, noise=5),
            Cube([-3, 25, -6], [6, 3, 1], "glow", visor, "#d6ffe3", noise=4),                    # visor
            Cube([-1, 30, -4], [2, 3, 8], "solid", blue, noise=6),                               # crest
            Cube([-4, 25, -3], [1, 4, 4], "solid", blue, noise=6),                               # side fins
            Cube([3, 25, -3], [1, 4, 4], "solid", blue, noise=6),
            Cube([-2, 24, -6], [4, 1, 1], "solid", light, noise=6),                              # chin
        ], "body"),
        Bone("tail", [0, 14, 2], [Cube([-1, 12, 2], [2, 2, 6], "solid", black, noise=4)], "body"),
        Bone("tail2", [0, 13, 8], [Cube([-1, 11, 8], [2, 2, 6], "solid", blue, noise=6)], "tail"),
        Bone("tail3", [0, 12, 14], [Cube([-1, 10, 14], [2, 2, 5], "solid", black, noise=4),
                                    Cube([-1, 9, 18], [2, 4, 2], "glow", visor, "#d6ffe3", noise=3)], "tail2"),
    ]
    arm_r = [Cube([-7, 22, -2], [4, 2, 3], "solid", black, noise=4),                             # shoulder pad
             Cube([-6, 18, -2], [3, 5, 3], "solid", blue, noise=6),
             Cube([-6, 13, -2], [3, 5, 3], "solid", black, noise=4),
             Cube([-6, 11, -2], [3, 2, 3], "solid", light, noise=6),
             Cube([-6, 9, -3], [1, 2, 1], "solid", light, noise=6),                              # claws
             Cube([-4, 9, -3], [1, 2, 1], "solid", light, noise=6)]
    bones += limb_pair("right_arm", "left_arm", "body", [-4, 23, 0], [4, 23, 0], arm_r, mirror(arm_r))
    leg_r = [Cube([-4, 6, -2], [3, 6, 4], "solid", blue, noise=6),
             Cube([-4, 2, -2], [3, 4, 4], "solid", black, noise=4),
             Cube([-4, 0, -5], [3, 2, 7], "solid", light, noise=6),                              # long foot
             Cube([-4, 12, -2], [3, 1, 4], "glow", visor, "#d6ffe3", noise=3)]
    bones += limb_pair("right_leg", "left_leg", None, [-2, 12, 0], [2, 12, 0], leg_r, mirror(leg_r))
    return bones


def diamondhead():
    green, deep, black, white = "#2fbf7a", "#1d7d52", "#101418", "#e8fff3"
    bright = "#4be39a"
    bones = [
        Bone("body", [0, 12, 0], [
            Cube([-5, 15, -3], [10, 9, 6], "crystal", green, noise=6,
                 deco=emblem(hexc("#e8fff3"), HOURGLASS)),
            Cube([-4, 12, -2], [8, 3, 4], "solid", black, noise=4),
            Cube([-1, 24, -2], [2, 3, 4], "crystal", bright, noise=4),                           # chest crest
            Cube([-2, 22, 3], [4, 6, 3], "crystal", bright, rotation=[-18, 0, 0], pivot=[0, 22, 3], noise=4),
            Cube([-5, 19, 3], [3, 7, 3], "crystal", "#3bd68c", rotation=[-14, 0, 14], pivot=[-4, 19, 3], noise=4),
            Cube([2, 19, 3], [3, 7, 3], "crystal", "#3bd68c", rotation=[-14, 0, -14], pivot=[4, 19, 3], noise=4),
        ]),
        Bone("head", [0, 24, 0], [
            Cube([-3, 24, -3], [6, 7, 6], "crystal", green, noise=6,
                 deco=eyes(hexc("#ffffff"), None, spots=[(1, 3, 1, 2), (4, 3, 1, 2)])),
            Cube([-1, 31, -1], [2, 6, 2], "crystal", bright, noise=4),
            Cube([-4, 29, -1], [2, 6, 2], "crystal", "#3bd68c", rotation=[0, 0, 28], pivot=[-3, 29, 0], noise=4),
            Cube([2, 29, -1], [2, 6, 2], "crystal", "#3bd68c", rotation=[0, 0, -28], pivot=[3, 29, 0], noise=4),
            Cube([-3, 31, 1], [2, 5, 2], "crystal", "#3bd68c", rotation=[-20, 0, 0], pivot=[-2, 31, 1], noise=4),
            Cube([1, 31, 1], [2, 5, 2], "crystal", "#3bd68c", rotation=[-20, 0, 0], pivot=[2, 31, 1], noise=4),
        ], "body"),
    ]
    arm_r = [Cube([-9, 13, -2], [4, 11, 4], "crystal", green, noise=6),
             Cube([-9, 10, -2], [4, 3, 4], "crystal", deep, noise=6),
             Cube([-11, 23, -2], [3, 5, 4], "crystal", bright, rotation=[0, 0, 22], pivot=[-9, 23, 0], noise=4),
             Cube([-9, 24, -1], [3, 4, 2], "crystal", bright, noise=4),
             Cube([-8, 3, -1], [2, 7, 2], "crystal", bright, noise=4),                           # forearm blade
             Cube([-10, 12, 1], [1, 5, 2], "crystal", bright, noise=4)]
    bones += limb_pair("right_arm", "left_arm", "body", [-6, 23, 0], [6, 23, 0], arm_r, mirror(arm_r))
    leg_r = [Cube([-4, 4, -2], [4, 8, 4], "crystal", green, noise=6),
             Cube([-4, 0, -2], [4, 4, 4], "solid", black, noise=4),
             Cube([-3, 6, -4], [2, 3, 2], "crystal", bright, rotation=[-25, 0, 0], pivot=[-2, 7, -3], noise=4),  # knee
             Cube([-4, 0, -4], [4, 2, 2], "solid", black, noise=4)]
    bones += limb_pair("right_leg", "left_leg", None, [-2, 12, 0], [2, 12, 0], leg_r, mirror(leg_r))
    return bones


ALIENS = {
    "heatblast": heatblast,
    "four_arms": four_arms,
    "xlr8": xlr8,
    "diamondhead": diamondhead,
}


# --------------------------------------------------------------------------- geo json + texture

def build_alien(name, factory, seed):
    bones = factory()
    cubes = [c for b in bones for c in b.cubes]
    tex = None
    for size in (64, 128, 256):
        if pack(cubes, size):
            tex = size
            break
    if tex is None:
        raise RuntimeError("textures do not fit: " + name)

    painter = Painter(tex, seed)
    for c in cubes:
        painter.paint_cube(c)
    painter.img.save(out("textures", "entity", name + ".png"))
    painter.glow.save(out("textures", "entity", name + "_glowmask.png"))

    bone_json = []
    for b in bones:
        entry = {"name": b.name, "pivot": b.pivot}
        if b.parent:
            entry["parent"] = b.parent
        entry["cubes"] = []
        for c in b.cubes:
            cj = {"origin": c.origin, "size": c.size, "uv": list(c.uv)}
            if c.rotation:
                cj["rotation"] = c.rotation
                cj["pivot"] = c.pivot
            entry["cubes"].append(cj)
        bone_json.append(entry)

    geo = {
        "format_version": "1.12.0",
        "minecraft:geometry": [{
            "description": {
                "identifier": "geometry.ben10_" + name,
                "texture_width": tex,
                "texture_height": tex,
                "visible_bounds_width": 4,
                "visible_bounds_height": 4,
                "visible_bounds_offset": [0, 1, 0],
            },
            "bones": bone_json,
        }],
    }
    with open(out("geo", name + ".geo.json"), "w") as f:
        json.dump(geo, f, indent=2)
    return bones, tex


# --------------------------------------------------------------------------- animations

def kf(times, values):
    return {("%.3f" % t).rstrip("0").rstrip("."): v for t, v in zip(times, values)} if False else \
        {fmt(t): list(v) for t, v in zip(times, values)}


def fmt(t):
    s = ("%.3f" % t).rstrip("0")
    return s + "0" if s.endswith(".") else s


def anim(length, loop, bones):
    a = {"animation_length": length, "bones": bones}
    if loop:
        a["loop"] = True
    return a


def swing(length, amp, arm_amp=None, leg_phase=1):
    """Arms and legs swinging in opposite phase."""
    arm_amp = amp if arm_amp is None else arm_amp
    t = [0, length * 0.25, length * 0.5, length * 0.75, length]
    return {
        "right_leg": {"rotation": kf(t, [(0, 0, 0), (amp, 0, 0), (0, 0, 0), (-amp, 0, 0), (0, 0, 0)])},
        "left_leg": {"rotation": kf(t, [(0, 0, 0), (-amp, 0, 0), (0, 0, 0), (amp, 0, 0), (0, 0, 0)])},
        "right_arm": {"rotation": kf(t, [(0, 0, 0), (-arm_amp, 0, 0), (0, 0, 0), (arm_amp, 0, 0), (0, 0, 0)])},
        "left_arm": {"rotation": kf(t, [(0, 0, 0), (arm_amp, 0, 0), (0, 0, 0), (-arm_amp, 0, 0), (0, 0, 0)])},
        "right_arm2": {"rotation": kf(t, [(0, 0, 0), (arm_amp * .5, 0, 0), (0, 0, 0), (-arm_amp * .5, 0, 0), (0, 0, 0)])},
        "left_arm2": {"rotation": kf(t, [(0, 0, 0), (-arm_amp * .5, 0, 0), (0, 0, 0), (arm_amp * .5, 0, 0), (0, 0, 0)])},
    }


def build_animations():
    a = {}

    # idle: breathing, tiny sway, flickering flame, swishing tail
    t = [0, 1, 2, 3, 4]
    a["animation.alien.idle"] = anim(4.0, True, {
        "body": {"position": kf(t, [(0, 0, 0), (0, -0.25, 0), (0, 0, 0), (0, -0.25, 0), (0, 0, 0)])},
        "head": {"rotation": kf(t, [(0, 0, 0), (1.5, 2, 0), (0, 0, 0), (1.5, -2, 0), (0, 0, 0)])},
        "right_arm": {"rotation": kf(t, [(0, 0, 2), (0, 0, 4), (0, 0, 2), (0, 0, 4), (0, 0, 2)])},
        "left_arm": {"rotation": kf(t, [(0, 0, -2), (0, 0, -4), (0, 0, -2), (0, 0, -4), (0, 0, -2)])},
        "right_arm2": {"rotation": kf(t, [(0, 0, 1), (0, 0, 3), (0, 0, 1), (0, 0, 3), (0, 0, 1)])},
        "left_arm2": {"rotation": kf(t, [(0, 0, -1), (0, 0, -3), (0, 0, -1), (0, 0, -3), (0, 0, -1)])},
        "flame": {"scale": kf(t, [(1, 1, 1), (1.06, 1.12, 1.06), (0.97, 1.02, 0.97), (1.05, 1.1, 1.05), (1, 1, 1)])},
        "tail": {"rotation": kf(t, [(0, 0, 0), (0, 8, 0), (0, 0, 0), (0, -8, 0), (0, 0, 0)])},
        "tail2": {"rotation": kf(t, [(0, 0, 0), (0, 10, 0), (0, 0, 0), (0, -10, 0), (0, 0, 0)])},
    })

    # walk
    t = [0, 0.25, 0.5, 0.75, 1.0]
    walk = swing(1.0, 32)
    walk["body"] = {"position": kf(t, [(0, 0, 0), (0, 0.4, 0), (0, 0, 0), (0, 0.4, 0), (0, 0, 0)])}
    walk["tail"] = {"rotation": kf(t, [(0, 0, 0), (0, 10, 0), (0, 0, 0), (0, -10, 0), (0, 0, 0)])}
    walk["tail2"] = {"rotation": kf(t, [(0, 10, 0), (0, 0, 0), (0, -10, 0), (0, 0, 0), (0, 10, 0)])}
    walk["flame"] = {"scale": kf(t, [(1, 1, 1), (1.05, 1.1, 1.05), (1, 1, 1), (1.05, 1.1, 1.05), (1, 1, 1)])}
    a["animation.alien.walk"] = anim(1.0, True, walk)

    # run
    t = [0, 0.125, 0.25, 0.375, 0.5]
    run = swing(0.5, 55, 60)
    run["body"] = {"position": kf(t, [(0, 0, 0), (0, 0.8, 0), (0, 0, 0), (0, 0.8, 0), (0, 0, 0)]),
                   "rotation": kf(t, [(12, 0, 0)] * 5)}
    run["head"] = {"rotation": kf(t, [(-8, 0, 0)] * 5)}
    run["tail"] = {"rotation": kf(t, [(-10, 0, 0)] * 5)}
    run["tail2"] = {"rotation": kf(t, [(-6, 0, 0)] * 5)}
    run["flame"] = {"scale": kf(t, [(1, 1.15, 1), (1.05, 1.3, 1.05), (1, 1.15, 1), (1.05, 1.3, 1.05), (1, 1.15, 1)])}
    a["animation.alien.run"] = anim(0.5, True, run)

    # fall / jump
    t = [0, 0.5, 1.0]
    a["animation.alien.fall"] = anim(1.0, True, {
        "right_arm": {"rotation": kf(t, [(-35, 0, 8), (-45, 0, 12), (-35, 0, 8)])},
        "left_arm": {"rotation": kf(t, [(-35, 0, -8), (-45, 0, -12), (-35, 0, -8)])},
        "right_arm2": {"rotation": kf(t, [(-20, 0, 6), (-28, 0, 10), (-20, 0, 6)])},
        "left_arm2": {"rotation": kf(t, [(-20, 0, -6), (-28, 0, -10), (-20, 0, -6)])},
        "right_leg": {"rotation": kf(t, [(14, 0, 4), (18, 0, 6), (14, 0, 4)])},
        "left_leg": {"rotation": kf(t, [(-12, 0, -4), (-16, 0, -6), (-12, 0, -4)])},
        "tail": {"rotation": kf(t, [(-12, 0, 0)] * 3)},
        "flame": {"scale": kf(t, [(1, 1.2, 1), (1.05, 1.35, 1.05), (1, 1.2, 1)])},
    })

    # attack (one punch)
    t = [0, 0.12, 0.25, 0.4]
    a["animation.alien.attack"] = anim(0.4, False, {
        "right_arm": {"rotation": kf(t, [(0, 0, 0), (-110, 0, 0), (-20, 0, 0), (0, 0, 0)])},
        "left_arm": {"rotation": kf(t, [(0, 0, 0), (25, 0, 0), (10, 0, 0), (0, 0, 0)])},
        "right_arm2": {"rotation": kf(t, [(0, 0, 0), (25, 0, 0), (10, 0, 0), (0, 0, 0)])},
        "left_arm2": {"rotation": kf(t, [(0, 0, 0), (-100, 0, 0), (-15, 0, 0), (0, 0, 0)])},
        "body": {"rotation": kf(t, [(0, 0, 0), (6, -18, 0), (3, 8, 0), (0, 0, 0)])},
    })

    # special ability: both arms thrust forward
    t = [0, 0.15, 0.45, 0.65]
    a["animation.alien.ability"] = anim(0.65, False, {
        "right_arm": {"rotation": kf(t, [(0, 0, 0), (-90, 0, 6), (-90, 0, 6), (0, 0, 0)])},
        "left_arm": {"rotation": kf(t, [(0, 0, 0), (-90, 0, -6), (-90, 0, -6), (0, 0, 0)])},
        "right_arm2": {"rotation": kf(t, [(0, 0, 0), (-85, 0, 4), (-85, 0, 4), (0, 0, 0)])},
        "left_arm2": {"rotation": kf(t, [(0, 0, 0), (-85, 0, -4), (-85, 0, -4), (0, 0, 0)])},
        "body": {"rotation": kf(t, [(0, 0, 0), (-6, 0, 0), (4, 0, 0), (0, 0, 0)]),
                 "position": kf(t, [(0, 0, 0), (0, 0, 1), (0, 0, -0.5), (0, 0, 0)])},
        "head": {"rotation": kf(t, [(0, 0, 0), (-8, 0, 0), (-4, 0, 0), (0, 0, 0)])},
        "flame": {"scale": kf(t, [(1, 1, 1), (1.4, 1.8, 1.4), (1.3, 1.6, 1.3), (1, 1, 1)])},
    })

    # slam: both arms up, then smash down
    t = [0, 0.35, 0.6, 0.75, 1.1]
    a["animation.alien.slam"] = anim(1.1, False, {
        "right_arm": {"rotation": kf(t, [(0, 0, 0), (-160, 0, 8), (30, 0, 0), (20, 0, 0), (0, 0, 0)])},
        "left_arm": {"rotation": kf(t, [(0, 0, 0), (-160, 0, -8), (30, 0, 0), (20, 0, 0), (0, 0, 0)])},
        "right_arm2": {"rotation": kf(t, [(0, 0, 0), (-120, 0, 6), (28, 0, 0), (18, 0, 0), (0, 0, 0)])},
        "left_arm2": {"rotation": kf(t, [(0, 0, 0), (-120, 0, -6), (28, 0, 0), (18, 0, 0), (0, 0, 0)])},
        "body": {"rotation": kf(t, [(0, 0, 0), (-12, 0, 0), (24, 0, 0), (14, 0, 0), (0, 0, 0)]),
                 "position": kf(t, [(0, 0, 0), (0, 1.5, 0), (0, -2.5, 0), (0, -1.5, 0), (0, 0, 0)])},
        "head": {"rotation": kf(t, [(0, 0, 0), (-15, 0, 0), (12, 0, 0), (6, 0, 0), (0, 0, 0)])},
        "right_leg": {"rotation": kf(t, [(0, 0, 0), (-6, 0, 0), (14, 0, 0), (8, 0, 0), (0, 0, 0)])},
        "left_leg": {"rotation": kf(t, [(0, 0, 0), (-6, 0, 0), (14, 0, 0), (8, 0, 0), (0, 0, 0)])},
        "flame": {"scale": kf(t, [(1, 1, 1), (1.3, 1.6, 1.3), (1.7, 2.0, 1.7), (1.2, 1.4, 1.2), (1, 1, 1)])},
    })

    # spin: whole body turns around once with arms out
    t = [0, 0.2, 0.4, 0.6, 0.8]
    a["animation.alien.spin"] = anim(0.8, False, {
        "body": {"rotation": kf(t, [(0, 0, 0), (0, 90, 0), (0, 180, 0), (0, 270, 0), (0, 360, 0)])},
        "right_arm": {"rotation": kf(t, [(0, 0, 0), (-50, 0, 50), (-50, 0, 50), (-50, 0, 50), (0, 0, 0)])},
        "left_arm": {"rotation": kf(t, [(0, 0, 0), (-50, 0, -50), (-50, 0, -50), (-50, 0, -50), (0, 0, 0)])},
        "right_arm2": {"rotation": kf(t, [(0, 0, 0), (-30, 0, 40), (-30, 0, 40), (-30, 0, 40), (0, 0, 0)])},
        "left_arm2": {"rotation": kf(t, [(0, 0, 0), (-30, 0, -40), (-30, 0, -40), (-30, 0, -40), (0, 0, 0)])},
        "tail": {"rotation": kf(t, [(0, 0, 0), (0, 30, 0), (0, -30, 0), (0, 30, 0), (0, 0, 0)])},
    })

    # pose: dramatic "stop!" pose, used by Time Stop and Diamond Armor
    t = [0, 0.2, 1.0, 1.4]
    a["animation.alien.pose"] = anim(1.4, False, {
        "right_arm": {"rotation": kf(t, [(0, 0, 0), (-95, 0, 0), (-95, 0, 0), (0, 0, 0)])},
        "left_arm": {"rotation": kf(t, [(0, 0, 0), (-40, 0, -30), (-40, 0, -30), (0, 0, 0)])},
        "right_arm2": {"rotation": kf(t, [(0, 0, 0), (-70, 0, 6), (-70, 0, 6), (0, 0, 0)])},
        "left_arm2": {"rotation": kf(t, [(0, 0, 0), (-30, 0, -20), (-30, 0, -20), (0, 0, 0)])},
        "body": {"rotation": kf(t, [(0, 0, 0), (-6, 0, 0), (-6, 0, 0), (0, 0, 0)])},
        "head": {"rotation": kf(t, [(0, 0, 0), (8, 0, 0), (8, 0, 0), (0, 0, 0)])},
    })

    doc = {"format_version": "1.8.0", "animations": a}
    with open(out("animations", "alien.animation.json"), "w") as f:
        json.dump(doc, f, indent=2)


# --------------------------------------------------------------------------- Omnitrix item model

SWATCH = {  # name -> (column, row) in a 4x4 grid of 4x4 pixel swatches (16x16 texture)
    "black": (0, 0), "charcoal": (1, 0), "white": (2, 0), "glow": (3, 0),
    "deepgreen": (0, 1), "lime": (1, 1), "silver": (2, 1), "paper": (3, 1),
}
SWATCH_COLORS = {
    "black": "#15181c", "charcoal": "#2c3138", "white": "#dfe3e6", "glow": "#4dff2e",
    "deepgreen": "#1c8f1c", "lime": "#a6ff80", "silver": "#9aa4ad", "paper": "#f4f6f7",
}


def build_omnitrix():
    rng = random.Random(10)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    for name, (cx, cy) in SWATCH.items():
        base = hexc(SWATCH_COLORS[name])
        for j in range(4):
            for i in range(4):
                n = rng.randint(-6, 6) if name not in ("glow", "lime") else rng.randint(-10, 0)
                px[cx * 4 + i, cy * 4 + j] = tuple(max(0, min(255, v + n)) for v in base) + (255,)
    img.save(out("textures", "item", "omnitrix.png"))

    elements = []

    def el(frm, to, swatch, rotation=None):
        cx, cy = SWATCH[swatch]
        uv = [cx * 4 + 1, cy * 4 + 1, cx * 4 + 3, cy * 4 + 3]
        faces = {f: {"uv": uv, "texture": "#0"} for f in ("north", "east", "south", "west", "up", "down")}
        e = {"from": frm, "to": to, "faces": faces}
        if rotation:
            e["rotation"] = rotation
        elements.append(e)

    rot45 = {"angle": 45, "axis": "z", "origin": [8, 8, 11]}
    # wrist strap: a hollow square ring around a 4x4 px arm
    el([5.5, 5, 5.5], [10.5, 10, 6], "charcoal")
    el([5.5, 5, 10], [10.5, 10, 10.5], "charcoal")
    el([5.5, 5, 6], [6, 10, 10], "charcoal")
    el([10, 5, 6], [10.5, 10, 10], "charcoal")
    # light rims at the top and the bottom of the strap
    el([5.4, 9.6, 5.4], [10.6, 10, 10.6], "silver")
    el([5.4, 5, 5.4], [10.6, 5.4, 10.6], "silver")
    # side wings
    el([4, 6.5, 8], [5.6, 8.5, 11], "white")
    el([10.4, 6.5, 8], [12, 8.5, 11], "white")
    # dial body (octagon = square + the same square turned by 45 degrees)
    el([5.2, 5.2, 10.5], [10.8, 10.8, 12], "black")
    el([5.2, 5.2, 10.5], [10.8, 10.8, 12], "black", rot45)
    # glowing green ring
    el([6, 6, 12], [10, 10, 12.4], "glow")
    el([6, 6, 12], [10, 10, 12.4], "glow", rot45)
    # dark centre
    el([6.7, 6.7, 12.4], [9.3, 9.3, 12.7], "black")
    el([6.7, 6.7, 12.4], [9.3, 9.3, 12.7], "black", rot45)
    # hourglass symbol
    slabs = [(9.0, 9.4, 7.0, 9.0), (8.65, 9.0, 7.3, 8.7), (8.3, 8.65, 7.6, 8.4), (7.95, 8.3, 7.85, 8.15),
             (7.6, 7.95, 7.6, 8.4), (7.25, 7.6, 7.3, 8.7), (6.9, 7.25, 7.0, 9.0)]
    for y0, y1, x0, x1 in slabs:
        el([x0, y0, 12.7], [x1, y1, 13.0], "lime")
    # buttons
    el([4.7, 8.6, 10.4], [5.3, 9.6, 11.4], "silver")
    el([10.7, 8.6, 10.4], [11.3, 9.6, 11.4], "silver")

    model = {
        "credit": "Generated by tools/generate_assets.py - edit freely in Blockbench",
        "textures": {"0": "ben10:item/omnitrix", "particle": "ben10:item/omnitrix"},
        "elements": elements,
        "display": {
            "gui": {"rotation": [26, 200, 0], "translation": [0, -0.5, 0], "scale": [2.6, 2.6, 2.6]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [1.6, 1.6, 1.6]},
            "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [2.6, 2.6, 2.6]},
            "thirdperson_righthand": {"rotation": [60, 30, 0], "translation": [0, 3, 1], "scale": [1.4, 1.4, 1.4]},
            "thirdperson_lefthand": {"rotation": [60, -30, 0], "translation": [0, 3, 1], "scale": [1.4, 1.4, 1.4]},
            "firstperson_righthand": {"rotation": [10, 200, 0], "translation": [1, 3, 2], "scale": [1.6, 1.6, 1.6]},
            "firstperson_lefthand": {"rotation": [10, 160, 0], "translation": [-1, 3, 2], "scale": [1.6, 1.6, 1.6]},
        },
    }
    with open(out("models", "item", "omnitrix.json"), "w") as f:
        json.dump(model, f, indent=2)

    # mod icon
    icon = Image.new("RGBA", (128, 128), (14, 18, 22, 255))
    ip = icon.load()
    cx = cy = 64
    for y in range(128):
        for x in range(128):
            dx, dy = abs(x - cx), abs(y - cy)
            d = max(dx, dy, (dx + dy) * 0.7071)
            if d < 54:
                ip[x, y] = (28, 33, 39, 255)
            if d < 46:
                ip[x, y] = (77, 255, 46, 255)
            if d < 38:
                ip[x, y] = (12, 16, 18, 255)
    for k in range(0, 24):
        w = int(24 - k * 0.85)
        for x in range(cx - w, cx + w + 1):
            ip[x, cy - 26 + k] = (166, 255, 128, 255)
            ip[x, cy + 26 - k] = (166, 255, 128, 255)
    icon.save(out("icon.png"))


# --------------------------------------------------------------------------- preview (sanity check)

def preview(all_bones, path):
    """Very small point-splat renderer. Shows what the models look like with their textures."""
    import numpy as np

    def render(bones, tex, yaw, pitch, size=360, scale=5.0):
        zbuf = np.full((size, size), -1e9)
        col = np.zeros((size, size, 4), dtype=np.uint8)
        tpx = tex.load()
        cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
        cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))

        def project(x, y, z):
            # yaw around Y, then pitch around X; camera looks along -Z after rotation
            x1, z1 = x * cy + z * sy, -x * sy + z * cy
            y1, z2 = y * cp - z1 * sp, y * sp + z1 * cp
            return x1, y1, z2

        for b in bones:
            for c in b.cubes:
                ox, oy, oz = c.origin
                w, h, d = c.size
                fr = c.faces()
                for face, (fx, fy, fw, fh) in fr.items():
                    for j in range(fh):
                        for i in range(fw):
                            color = tpx[fx + i, fy + j]
                            for sj in (0.15, 0.5, 0.85):
                                for si in (0.15, 0.5, 0.85):
                                    a, bb = i + si, j + sj
                                    if face == "north":
                                        p = (ox + w - a, oy + h - bb, oz)
                                    elif face == "south":
                                        p = (ox + a, oy + h - bb, oz + d)
                                    elif face == "east":
                                        p = (ox + w, oy + h - bb, oz + d - a)
                                    elif face == "west":
                                        p = (ox, oy + h - bb, oz + a)
                                    elif face == "up":
                                        p = (ox + w - a, oy + h, oz + d - bb)
                                    else:
                                        p = (ox + w - a, oy, oz + bb)
                                    if c.rotation:
                                        px_, py_, pz_ = c.pivot
                                        rx, ry, rz = [math.radians(v) for v in c.rotation]
                                        x, y, z = p[0] - px_, p[1] - py_, p[2] - pz_
                                        x, y = x * math.cos(rz) - y * math.sin(rz), x * math.sin(rz) + y * math.cos(rz)
                                        p = (x + px_, y + py_, z + pz_)
                                    X, Y, Z = project(p[0] - 0, p[1] - 20, p[2])
                                    sx = int(size / 2 + X * scale)
                                    sy_ = int(size * 0.55 - Y * scale)
                                    for ddx in (0, 1):
                                        for ddy in (0, 1):
                                            xx, yy = sx + ddx, sy_ + ddy
                                            if 0 <= xx < size and 0 <= yy < size and Z > zbuf[yy, xx]:
                                                zbuf[yy, xx] = Z
                                                col[yy, xx] = color
        return Image.fromarray(col, "RGBA")

    names = list(all_bones.keys())
    sheet = Image.new("RGBA", (360 * len(names), 720), (34, 38, 46, 255))
    for n, name in enumerate(names):
        bones, tex = all_bones[name]
        # "yaw 180" shows the front (-Z side) of the model to the camera
        for r, (yaw, pitch) in enumerate(((180, 10), (145, 18))):
            img = render(bones, tex, yaw, pitch)
            sheet.alpha_composite(img, (360 * n, 360 * r))
    sheet.save(path)


def build_veins():
    """White branching veins on a transparent background; the game tints them red / orange / green / blue."""
    from PIL import ImageDraw, ImageFilter
    size = 512
    rng = random.Random(77)
    layer = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(layer)
    cx = cy = size / 2

    def grow(x, y, ang, width, length, depth):
        for _ in range(length):
            ang += rng.uniform(-0.45, 0.45)
            nx, ny = x + math.cos(ang) * 6, y + math.sin(ang) * 6
            d.line([(x, y), (nx, ny)], fill=255, width=max(1, int(width)))
            x, y = nx, ny
            width = max(1.0, width * 0.985)
            if depth < 4 and rng.random() < 0.06:
                grow(x, y, ang + rng.choice((-1, 1)) * rng.uniform(0.5, 1.1), width * 0.65,
                     rng.randint(8, 22), depth + 1)
            if not (-20 < x < size + 20 and -20 < y < size + 20):
                break

    roots = 48
    for i in range(roots):
        ang = math.tau * i / roots + rng.uniform(-0.06, 0.06)
        sx, sy = cx + math.cos(ang) * 330, cy + math.sin(ang) * 330
        grow(sx, sy, ang + math.pi + rng.uniform(-0.25, 0.25), rng.uniform(5, 9), rng.randint(34, 60), 0)

    glow = layer.filter(ImageFilter.GaussianBlur(5))
    core = layer.filter(ImageFilter.GaussianBlur(0.8))
    alpha = Image.new("L", (size, size), 0)
    ap, gp, cp = alpha.load(), glow.load(), core.load()
    for y in range(size):
        for x in range(size):
            r = math.hypot(x - cx, y - cy) / (size * 0.5)
            k = max(0.0, min(1.0, (r - 0.28) / 0.45))      # keep the middle of the screen clear
            v = min(255, int(cp[x, y] + gp[x, y] * 0.9))
            ap[x, y] = int(v * k)
    img = Image.new("RGBA", (size, size), (255, 255, 255, 0))
    img.putalpha(alpha)
    img.save(out("textures", "gui", "veins.png"))


def build_shader():
    """Grey-scale post effect for Time Stop (uses the vanilla colour-convolve program)."""
    doc = {
        "targets": ["swap"],
        "passes": [
            {"name": "color_convolve", "intarget": "minecraft:main", "outtarget": "swap",
             "uniforms": [{"name": "Saturation", "values": [0.0]},
                          {"name": "ColorScale", "values": [1.18, 1.18, 1.18]}]},
            {"name": "blit", "intarget": "swap", "outtarget": "minecraft:main"},
        ],
    }
    with open(out("shaders", "post", "timestop.json"), "w") as f:
        json.dump(doc, f, indent=2)


def main():
    all_bones = {}
    for seed, (name, factory) in enumerate(ALIENS.items(), start=1):
        bones, tex = build_alien(name, factory, seed)
        all_bones[name] = (bones, Image.open(out("textures", "entity", name + ".png")).convert("RGBA"))
        print("alien", name, "texture", tex)
    build_animations()
    build_omnitrix()
    build_veins()
    build_shader()
    if "--preview" in sys.argv:
        preview(all_bones, sys.argv[sys.argv.index("--preview") + 1])
    print("assets written to", ASSETS)


if __name__ == "__main__":
    main()
