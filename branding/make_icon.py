#!/usr/bin/env python3
"""Draws the Onyx icon from one shape list and writes:
  - a PNG preview and the Windows .ico,
  - Android vector drawables for the adaptive icon,
  - an SVG for the PC app's window.
Pure Python + Pillow, so it runs anywhere. Run:  python3 make_icon.py
"""
import math, os, re, sys
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)

# ---------------------------------------------------------------- shapes (108 x 108 viewport)
def lin(x1, y1, x2, y2, *stops): return ("lin", (x1, y1, x2, y2), stops)
def rad(cx, cy, r, *stops):      return ("rad", (cx, cy, r), stops)

def circle(cx, cy, r):
    k = .5523 * r
    return (f"M{cx+r:.2f},{cy:.2f} C{cx+r:.2f},{cy+k:.2f} {cx+k:.2f},{cy+r:.2f} {cx:.2f},{cy+r:.2f} "
            f"C{cx-k:.2f},{cy+r:.2f} {cx-r:.2f},{cy+k:.2f} {cx-r:.2f},{cy:.2f} "
            f"C{cx-r:.2f},{cy-k:.2f} {cx-k:.2f},{cy-r:.2f} {cx:.2f},{cy-r:.2f} "
            f"C{cx+k:.2f},{cy-r:.2f} {cx+r:.2f},{cy-k:.2f} {cx+r:.2f},{cy:.2f} Z")

def ring(cx, cy, r0, r1, n=72):
    """A thin full ring as one polygon (outer edge out, inner edge back), so it needs no cut-out."""
    outer = [(cx + r1 * math.cos(2 * math.pi * i / n), cy + r1 * math.sin(2 * math.pi * i / n)) for i in range(n + 1)]
    inner = [(cx + r0 * math.cos(2 * math.pi * (n - i) / n), cy + r0 * math.sin(2 * math.pi * (n - i) / n)) for i in range(n + 1)]
    return "M" + " L".join(f"{x:.2f},{y:.2f}" for x, y in outer + inner) + " Z"

def xf(d, s, tx, ty, cx=54, cy=56):
    """Scale a path (absolute M/L/C/Z only) about (cx, cy) by s, then move it by (tx, ty)."""
    toks = re.findall(r"[A-Za-z]|-?\d*\.?\d+", d)
    out, nums = [], []
    for t in toks:
        if re.match(r"[A-Za-z]", t):
            out.append(t)
        else:
            nums.append(float(t))
            if len(nums) == 2:
                x, y = nums; nums = []
                out.append("%.2f,%.2f" % (cx + (x - cx) * s + tx, cy + (y - cy) * s + ty))
    return " ".join(out)

def parse(d):
    """Absolute M, L, C, A (small arcs only), m and Z. Returns a list of polylines (flattened curves)."""
    toks = re.findall(r"[MLCAmZz]|-?\d*\.?\d+(?:e-?\d+)?", d)
    polys, cur, i, pt, start = [], [], 0, (0, 0), (0, 0)
    def num():
        nonlocal i
        v = float(toks[i]); i += 1; return v
    cmd = None
    while i < len(toks):
        if re.match(r"[A-Za-z]", toks[i]): cmd = toks[i]; i += 1
        if cmd == "M":
            if cur: polys.append(cur)
            pt = (num(), num()); start = pt; cur = [pt]
        elif cmd == "m":
            pt = (pt[0] + num(), pt[1] + num()); cur.append(pt)
        elif cmd == "L":
            pt = (num(), num()); cur.append(pt)
        elif cmd == "C":
            x1, y1, x2, y2, x, y = num(), num(), num(), num(), num(), num()
            for k in range(1, 17):
                t = k / 16; u = 1 - t
                cur.append((u**3*pt[0] + 3*u*u*t*x1 + 3*u*t*t*x2 + t**3*x, u**3*pt[1] + 3*u*u*t*y1 + 3*u*t*t*y2 + t**3*y))
            pt = (x, y)
        elif cmd == "A":
            rx, ry, rot, large, sweep, x, y = num(), num(), num(), num(), num(), num(), num()
            # circle only: centre is on the chord's perpendicular; good enough for the eye highlights
            cx, cy = (pt[0] + x) / 2, (pt[1] + y) / 2
            r = rx
            a0 = math.atan2(pt[1] - cy, pt[0] - cx)
            for k in range(1, 25):
                a = a0 + (math.pi * k / 24) * (1 if sweep else -1)
                cur.append((cx + r * math.cos(a) * (1 if True else 1), cy + r * math.sin(a)))
            pt = (x, y)
        elif cmd in ("Z", "z"):
            if cur: polys.append(cur); cur = []
            pt = start
    if cur: polys.append(cur)
    return polys

SQUARE = "M0,0 L108,0 L108,108 L0,108 Z"

def plus(cx, cy, arm, th):
    a, t = arm, th / 2
    pts = [(cx-t, cy-a), (cx+t, cy-a), (cx+t, cy-t), (cx+a, cy-t), (cx+a, cy+t), (cx+t, cy+t),
           (cx+t, cy+a), (cx-t, cy+a), (cx-t, cy+t), (cx-a, cy+t), (cx-a, cy-t), (cx-t, cy-t)]
    return "M" + " L".join(f"{x:.2f},{y:.2f}" for x, y in pts) + " Z"

# "Night": a flat coral pad on deep navy. A rounded bean with soft grips, a d-pad and four buttons.
NAVY, CORAL = "#101830", "#FF5C6C"
BODY = ("M32,36 L76,36 C82,36 86,38.500 90,43 L98,56 C102,63 102,70 98,76 C94,82 86,84 80,80 L72,72 "
        "C70,70 68,69 65,69 L43,69 C40,69 38,70 36,72 L28,80 C22,84 14,82 10,76 C6,70 6,63 10,56 L18,43 "
        "C22,38.500 26,36 32,36 Z")
S, TY = .62, -3.5
def T(d): return xf(d, S, 0, TY, 54, 60)

BG = [(SQUARE, NAVY, 1)]
DOTS = [(77 + dx, 54 + dy) for dx, dy in ((0, -6.6), (0, 6.6), (-6.6, 0), (6.6, 0))]
FG = [(T(BODY), CORAL, 1), (T(plus(32, 54, 9, 5.6)), NAVY, 1)] + [(T(circle(x, y, 3.5)), NAVY, 1) for x, y in DOTS]

# one colour, with the d-pad and buttons as holes, for Android 13 themed icons
MONO = " ".join([T(BODY), T(plus(32, 54, 9, 5.6))] + [T(circle(x, y, 3.5)) for x, y in DOTS])

# ---------------------------------------------------------------- path handling
def color_at(fill, x, y, bbox):
    if isinstance(fill, str):
        return (int(fill[1:3], 16), int(fill[3:5], 16), int(fill[5:7], 16), 1.0)
    kind, p, stops = fill
    if kind == "lin":
        x1, y1, x2, y2 = p
        if (x1, y1, x2, y2) in ((0, 1, 0, 0), (0, 0, 0, 1), (0, 0, 1, 1)):  # unit-box gradients
            bx0, by0, bx1, by1 = bbox
            x1, x2 = bx0 + x1 * (bx1 - bx0), bx0 + x2 * (bx1 - bx0)
            y1, y2 = by0 + y1 * (by1 - by0), by0 + y2 * (by1 - by0)
        dx, dy = x2 - x1, y2 - y1
        t = ((x - x1) * dx + (y - y1) * dy) / (dx * dx + dy * dy)
    else:
        cx, cy, r = p
        t = math.hypot(x - cx, y - cy) / r
    t = max(0.0, min(1.0, t))
    for a, b in zip(stops, stops[1:]):
        if t <= b[0]:
            u = (t - a[0]) / (b[0] - a[0]) if b[0] > a[0] else 0
            ca = [int(a[1][k:k+2], 16) for k in (1, 3, 5)]
            cb = [int(b[1][k:k+2], 16) for k in (1, 3, 5)]
            return (*[ca[i] + (cb[i] - ca[i]) * u for i in range(3)], a[2] + (b[2] - a[2]) * u)
    s = stops[-1]
    return (int(s[1][1:3], 16), int(s[1][3:5], 16), int(s[1][5:7], 16), s[2])

def draw(layers, size, ss=3):
    """Composite shapes (each: path, fill, opacity) onto a transparent size x size image."""
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    k = size / 108.0
    for d, fill, op in layers:
        polys = parse(d)
        xs = [p[0] for poly in polys for p in poly]; ys = [p[1] for poly in polys for p in poly]
        bbox = (min(xs), min(ys), max(xs), max(ys))
        big = Image.new("L", (size * ss, size * ss), 0)
        dr = ImageDraw.Draw(big)
        for poly in polys:
            dr.polygon([(x * k * ss, y * k * ss) for x, y in poly], fill=255)
        mask = big.resize((size, size), Image.LANCZOS)
        px0, py0 = max(0, int(bbox[0] * k) - 2), max(0, int(bbox[1] * k) - 2)
        px1, py1 = min(size, int(bbox[2] * k) + 3), min(size, int(bbox[3] * k) + 3)
        layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        lp, mp = layer.load(), mask.load()
        for y in range(py0, py1):
            for x in range(px0, px1):
                m = mp[x, y]
                if m == 0: continue
                r, g, b, a = color_at(fill, (x + .5) / k, (y + .5) / k, bbox)
                lp[x, y] = (int(r), int(g), int(b), int(255 * a * op * m / 255))
        img = Image.alpha_composite(img, layer)
    return img

# ---------------------------------------------------------------- writers
def hexa(c, a):  # #AARRGGBB for Android
    return "#%02X%s" % (int(round(a * 255)), c[1:])

def android_path(d, fill, op, ind="    "):
    if isinstance(fill, str):
        extra = f' android:fillAlpha="{op}"' if op != 1 else ""
        return f'{ind}<path android:fillColor="{fill}"{extra}\n{ind}    android:pathData="{d}" />\n'
    kind, p, stops = fill
    xs = [float(v) for v in re.findall(r"-?\d*\.?\d+", d)]
    px, py = xs[0::2], xs[1::2]
    bb = (min(px), min(py), max(px), max(py))
    out = f'{ind}<path android:pathData="{d}"'
    out += f' android:fillAlpha="{op}">\n' if op != 1 else ">\n"
    out += f'{ind}    <aapt:attr name="android:fillColor">\n'
    if kind == "lin":
        x1, y1, x2, y2 = p
        if (x1, y1, x2, y2) == (0, 1, 0, 0):
            x1, y1, x2, y2 = (bb[0] + bb[2]) / 2, bb[3], (bb[0] + bb[2]) / 2, bb[1]
        out += f'{ind}        <gradient android:type="linear" android:startX="{x1:.2f}" android:startY="{y1:.2f}" android:endX="{x2:.2f}" android:endY="{y2:.2f}">\n'
    else:
        out += f'{ind}        <gradient android:type="radial" android:centerX="{p[0]}" android:centerY="{p[1]}" android:gradientRadius="{p[2]}">\n'
    for o, c, a in stops:
        out += f'{ind}            <item android:offset="{o}" android:color="{hexa(c, a)}" />\n'
    out += f'{ind}        </gradient>\n{ind}    </aapt:attr>\n{ind}</path>\n'
    return out

VEC_HEAD = ('<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    xmlns:aapt="http://schemas.android.com/aapt"\n    android:width="108dp" android:height="108dp"\n'
            '    android:viewportWidth="108" android:viewportHeight="108">\n')

def svg(layers, extra=""):
    defs, body, n = "", "", 0
    for d, fill, op in layers:
        if isinstance(fill, str):
            f = f'fill="{fill}"'
        else:
            n += 1; gid = f"g{n}"; kind, p, stops = fill
            st = "".join(f'<stop offset="{o}" stop-color="{c}" stop-opacity="{a}"/>' for o, c, a in stops)
            if kind == "lin":
                x1, y1, x2, y2 = p
                if (x1, y1, x2, y2) == (0, 1, 0, 0):
                    defs += f'<linearGradient id="{gid}" x1="0" y1="1" x2="0" y2="0">{st}</linearGradient>'
                else:
                    defs += f'<linearGradient id="{gid}" gradientUnits="userSpaceOnUse" x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}">{st}</linearGradient>'
            else:
                defs += f'<radialGradient id="{gid}" gradientUnits="userSpaceOnUse" cx="{p[0]}" cy="{p[1]}" r="{p[2]}">{st}</radialGradient>'
            f = f'fill="url(#{gid})"'
        body += f'<path d="{d}" {f}' + (f' fill-opacity="{op}"' if op != 1 else "") + "/>"
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108"{extra}><defs>{defs}</defs>{body}</svg>'

def mask_preview(img, shape):
    s = img.size[0]
    m = Image.new("L", (s * 3, s * 3), 0)
    d = ImageDraw.Draw(m)
    if shape == "circle": d.ellipse((0, 0, s * 3 - 1, s * 3 - 1), fill=255)
    else: d.rounded_rectangle((0, 0, s * 3 - 1, s * 3 - 1), radius=int(s * 3 * .22), fill=255)
    m = m.resize((s, s), Image.LANCZOS)
    out = Image.new("RGBA", (s, s), (0, 0, 0, 0)); out.paste(img, (0, 0), m)
    return out

def main():
    both = BG + FG
    full = draw(both, 512)
    full.save(os.path.join(HERE, "icon-full-512.png"))
    # launcher-style preview: adaptive icons show a ~72/108 window, here a rounded square
    prev = Image.new("RGBA", (1100, 560), (24, 26, 33, 255))
    for i, shape in enumerate(("squircle", "circle")):
        crop = full.crop((18 * 512 // 108, 18 * 512 // 108, 90 * 512 // 108, 90 * 512 // 108)).resize((512, 512), Image.LANCZOS)
        prev.paste(mask_preview(crop, shape), (24 + i * 540, 24), mask_preview(crop, shape))
    prev.save(os.path.join(HERE, "preview.png"))
    # Windows icon
    ico = [draw(both, s, ss=4 if s < 100 else 2) for s in (256, 128, 64, 48, 32, 24, 16)]
    ico[0].save(os.path.join(HERE, "padlink.ico"), format="ICO", sizes=[(s, s) for s in (256, 128, 64, 48, 32, 24, 16)])
    ico[0].save(os.path.join(HERE, "padlink-256.png"))
    # SVG for the PC window
    open(os.path.join(HERE, "icon.svg"), "w").write(svg(both))
    open(os.path.join(ROOT, "receiver", "icon.svg"), "w").write(svg(both))  # embedded in the PC app
    # Android
    res = os.path.join(ROOT, "android", "res", "drawable")
    open(os.path.join(res, "ic_background.xml"), "w").write(VEC_HEAD + "".join(android_path(*s) for s in BG) + "</vector>\n")
    open(os.path.join(res, "ic_foreground_art.xml"), "w").write(VEC_HEAD + "".join(android_path(*s) for s in FG) + "</vector>\n")
    open(os.path.join(res, "ic_monochrome.xml"), "w").write(VEC_HEAD +
        f'    <path android:fillColor="#FFFFFFFF" android:fillType="evenOdd"\n        android:pathData="{MONO}" />\n</vector>\n')
    print("done")

if __name__ == "__main__":
    main()
