import math
import os
import struct
import zlib

OUT = os.path.join("mod", "src", "main", "resources", "assets", "ophone", "textures")

def write_png(path, width, height, rows):
    raw = b"".join(b"\x00" + r for r in rows)

    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(raw, 9))
    png += chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)

def lerp(a, b, t):
    return a + (b - a) * t

def dusk():
    w, h = 720, 1560
    stops = [(0.0, (22, 27, 64)), (0.55, (92, 58, 120)), (0.85, (140, 72, 100)), (1.0, (168, 88, 76))]
    rows = []
    for y in range(h):
        t = y / (h - 1)
        for i in range(len(stops) - 1):
            t0, c0 = stops[i]
            t1, c1 = stops[i + 1]
            if t <= t1:
                u = (t - t0) / (t1 - t0)
                u = u * u * (3 - 2 * u)
                c = [round(lerp(c0[k], c1[k], u)) for k in range(3)]
                break
        rows.append(bytes(c + [255]) * w)
    write_png(os.path.join(OUT, "dusk.png"), w, h, rows)
    return rows

def meadow():
    w, h = 720, 1560
    sky = [(0.0, (16, 66, 128)), (0.7, (46, 112, 146))]
    layers = [  # (base height fraction, amplitude, wavelength, phase, colour)
        (0.80, 0.030, 900.0, 0.4, (74, 126, 72)),
        (0.86, 0.035, 640.0, 2.1, (52, 104, 62)),
        (0.92, 0.030, 520.0, 4.0, (34, 82, 52)),
    ]
    rows = []
    for y in range(h):
        t = y / (h - 1)
        u = min(1.0, t / sky[1][0])
        u = u * u * (3 - 2 * u)
        base = [round(lerp(sky[0][1][k], sky[1][1][k], u)) for k in range(3)]
        row = bytearray()
        for x in range(w):
            c = base
            for top, amp, wave, phase, colour in layers:
                edge = (top + amp * math.sin(x * 2 * math.pi / wave + phase)
                        + amp * 0.5 * math.sin(x * 2 * math.pi / (wave * 0.37) + phase * 1.7)) * h
                if y >= edge:
                    shade = min(1.0, (y - edge) / 260.0)
                    c = [round(colour[k] * (1 - 0.18 * shade)) for k in range(3)]
            row += bytes(c + [255])
        rows.append(bytes(row))
    write_png(os.path.join(OUT, "meadow.png"), w, h, rows)
    return rows

def deep():
    w, h = 720, 1560
    rows = []
    for y in range(h):
        t = y / (h - 1)
        u = (1 - t) ** 1.6
        base = [lerp((4, 16, 34)[k], (14, 78, 98)[k], u) for k in range(3)]
        row = bytearray()
        for x in range(w):
            beam = 0.0
            for cx, spread, strength in ((140, 90, 1.0), (380, 140, 0.8), (600, 70, 0.9)):
                d = (x - (cx + (1 - t) * 160)) / (spread * (0.6 + 1.2 * (1 - t)))
                beam += strength * math.exp(-d * d)
            lift = 0.10 * beam * (1 - t) ** 1.3
            c = [round(min(255, base[k] + (255 - base[k]) * lift)) for k in range(3)]
            row += bytes(c + [255])
        rows.append(bytes(row))
    write_png(os.path.join(OUT, "deep.png"), w, h, rows)
    return rows

def pointer():
    size = 48
    c = (size - 1) / 2
    rows = []
    for y in range(size):
        row = bytearray()
        for x in range(size):
            d = math.hypot(x - c, y - c)
            ring = max(0.0, min(1.0, 22.5 - d))        # outer edge, antialiased
            fill = max(0.0, min(1.0, 19.5 - d))        # inner white disc
            a = ring
            if a <= 0:
                row += bytes((0, 0, 0, 0))
                continue
            r = g = b = round(lerp(30, 255, fill))
            alpha = round(255 * a * lerp(0.85, 0.75, fill))
            row += bytes((r, g, b, alpha))
        rows.append(bytes(row))
    write_png(os.path.join(OUT, "pointer.png"), size, size, rows)

def body():
    write_png(os.path.join(OUT, "phone", "body.png"), 4, 4, [bytes((255, 255, 255, 255)) * 4] * 4)

def cover(d):
    return max(0.0, min(1.0, 0.5 - d))

def blend(dst, src, a):
    return [lerp(dst[k], src[k], a) for k in range(3)]

def rounded_box_sd(x, y, cx, cy, hw, hh, r):
    qx = abs(x - cx) - (hw - r)
    qy = abs(y - cy) - (hh - r)
    outside = math.hypot(max(qx, 0.0), max(qy, 0.0))
    return outside + min(max(qx, qy), 0.0) - r

def polygon_sd(x, y, pts):
    best = 1e9
    inside = False
    n = len(pts)
    for i in range(n):
        ax, ay = pts[i]
        bx, by = pts[(i + 1) % n]
        ex, ey = bx - ax, by - ay
        t = max(0.0, min(1.0, ((x - ax) * ex + (y - ay) * ey) / (ex * ex + ey * ey)))
        best = min(best, math.hypot(x - (ax + t * ex), y - (ay + t * ey)))
        if (ay > y) != (by > y) and x < ax + (y - ay) / (by - ay) * ex:
            inside = not inside
    return -best if inside else best

def regular_polygon(cx, cy, r, sides, rotation):
    return [(cx + r * math.cos(rotation + 2 * math.pi * i / sides),
             cy + r * math.sin(rotation + 2 * math.pi * i / sides)) for i in range(sides)]

def star(cx, cy, outer, inner, points):
    pts = []
    for i in range(points * 2):
        r = outer if i % 2 == 0 else inner
        a = -math.pi / 2 + math.pi * i / points
        pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    return pts

def ore_tile(name, sd, base, light, dark):
    size = 96
    rows = []
    for y in range(size):
        row = bytearray()
        for x in range(size):
            px, py = x + 0.5, y + 0.5
            d = sd(px, py)
            a = cover(d)
            if a <= 0:
                row += bytes((0, 0, 0, 0))
                continue
            lit = max(0.0, min(1.0, 0.5 - (px + py - 96) / 60.0))   # brighter towards the top-left
            c = blend(base, light, lit * 0.6)
            c = blend(c, dark, max(0.0, min(1.0, (d + 7.0) / 3.0)))  # rim
            c = blend(c, (255, 255, 255), 0.7 * cover(math.hypot(px - 36, py - 34) - 4.5))   # highlight
            row += bytes([round(v) for v in c] + [round(255 * a)])
        rows.append(bytes(row))
    write_png(os.path.join(OUT, "games", "orematch", name + ".png"), size, size, rows)

def ore_tiles():
    c = 48
    ore_tile("coal", lambda x, y: math.hypot(x - c, y - c) - 38, (74, 76, 86), (150, 154, 168), (20, 20, 26))
    ore_tile("iron", lambda x, y: rounded_box_sd(x, y, c, c, 36, 36, 9), (196, 202, 214), (244, 247, 252), (92, 98, 112))
    tri = [(48, 8), (90, 80), (6, 80)]
    ore_tile("copper", lambda x, y: polygon_sd(x, y, tri), (216, 116, 58), (255, 178, 110), (118, 54, 22))
    st = star(48, 51, 44, 20, 5)
    ore_tile("gold", lambda x, y: polygon_sd(x, y, st), (246, 196, 44), (255, 240, 140), (150, 104, 10))
    hexa = regular_polygon(48, 48, 41, 6, 0)
    ore_tile("redstone", lambda x, y: polygon_sd(x, y, hexa), (214, 38, 48), (255, 120, 120), (100, 10, 24))
    rh = [(48, 4), (84, 48), (48, 92), (12, 48)]
    ore_tile("diamond", lambda x, y: polygon_sd(x, y, rh), (70, 208, 228), (200, 250, 255), (16, 112, 140))

def cart_shape(px, py, ox, oy, k):
    x, y = (px - ox) / k, (py - oy) / k
    d_wheels = min(math.hypot(x - 46, y - 104) - 18, math.hypot(x - 122, y - 104) - 18)
    tub = [(8, 14), (160, 14), (140, 102), (28, 102)]
    d_tub = polygon_sd(x, y, tub)
    a_tub, a_wheels = cover(d_tub * k), cover(d_wheels * k)
    if a_tub <= 0 and a_wheels <= 0:
        return None
    wheel = blend((34, 32, 36), (90, 88, 96), cover((math.hypot(x - 46, y - 104) - 6) * k)
                  + cover((math.hypot(x - 122, y - 104) - 6) * k))
    body = blend((176, 70, 46), (214, 112, 70), max(0.0, min(1.0, (60 - y) / 50)))
    body = blend(body, (236, 214, 170), cover((abs(y - 52) - 7) * k))                 # band
    for rx, ry in ((24, 28), (144, 28), (36, 88), (132, 88)):
        body = blend(body, (92, 36, 24), cover((math.hypot(x - rx, y - ry) - 3.5) * k))  # rivets
    body = blend(body, (92, 36, 24), max(0.0, min(1.0, (d_tub + 6) / 2)))            # rim
    c = blend(wheel, body, a_tub)
    return c, max(a_tub, a_wheels)

def app_icon(name, top, bottom, paint):
    size = 128
    rows = []
    for y in range(size):
        row = bytearray()
        for x in range(size):
            px, py = x + 0.5, y + 0.5
            c = paint(px, py, blend(top, bottom, py / size))
            row += bytes([round(v) for v in c] + [255])
        rows.append(bytes(row))
    write_png(os.path.join(OUT, "app", name + ".png"), size, size, rows)

GLYPH = (232, 232, 236)

def icon_camera():
    def paint(px, py, c):
        c = blend(c, GLYPH, cover(rounded_box_sd(px, py, 64, 70, 42, 30, 9)))   # body
        c = blend(c, GLYPH, cover(rounded_box_sd(px, py, 50, 38, 14, 6, 3)))    # top bump
        d = math.hypot(px - 64, py - 70)
        c = blend(c, (36, 36, 40), cover(d - 21))                               # lens ring
        c = blend(c, (70, 110, 160), cover(d - 15))                             # glass
        c = blend(c, (150, 190, 230), cover(math.hypot(px - 58, py - 64) - 4))   # highlight
        return blend(c, (255, 196, 70), cover(math.hypot(px - 92, py - 52) - 4))  # indicator
    app_icon("camera", (62, 62, 68), (32, 32, 36), paint)

def icon_photos():
    def paint(px, py, bg):
        c = blend(bg, (170, 176, 184), cover(rounded_box_sd(px, py, 72, 54, 34, 26, 6)))  # back card
        c = blend(c, bg, cover(rounded_box_sd(px, py, 58, 72, 37, 29, 7)))                # gap round the front
        c = blend(c, GLYPH, cover(rounded_box_sd(px, py, 58, 72, 34, 26, 6)))             # front card
        c = blend(c, (255, 196, 70), cover(math.hypot(px - 76, py - 62) - 7))             # sun
        return blend(c, (72, 150, 96), cover(rounded_box_sd(px, py, 58, 88, 26, 4, 2)))  # ground strip
    app_icon("photos", (52, 122, 132), (24, 70, 80), paint)

def icon_settings():
    def paint(px, py, c):
        dx, dy = px - 64, py - 64
        d = math.hypot(dx, dy) - 32                                            # gear body
        for k in range(8):                                                     # teeth, each a rounded box
            a = 2 * math.pi * k / 8
            u = dx * math.cos(a) + dy * math.sin(a)
            v = -dx * math.sin(a) + dy * math.cos(a)
            d = min(d, rounded_box_sd(u, v, 38, 0, 8, 8, 3))
        d = max(d, 14 - math.hypot(dx, dy))                                    # centre hole
        c = blend(c, GLYPH, cover(d))
        return blend(c, (10, 132, 255), cover(abs(math.hypot(dx, dy) - 17) - 2.5))  # accent ring round the hole
    app_icon("settings", (88, 96, 112), (52, 58, 72), paint)

def icon_orematch():
    outline = [(28, 48), (46, 30), (82, 30), (100, 48), (64, 102)]
    crown_l = [(28, 48), (46, 30), (56, 48)]
    crown_r = [(100, 48), (82, 30), (72, 48)]
    pav_r = [(64, 48), (100, 48), (64, 102)]

    def paint(px, py, c):
        a = cover(polygon_sd(px, py, outline))
        if a <= 0:
            return c
        g = (176, 236, 248)                                                    # table and left pavilion
        g = blend(g, (120, 214, 236), cover(polygon_sd(px, py, crown_l)))
        g = blend(g, (92, 186, 220), cover(polygon_sd(px, py, crown_r)))
        g = blend(g, (70, 160, 204), cover(polygon_sd(px, py, pav_r)))
        g = blend(g, GLYPH, cover(abs(py - 48) - 0.8) * cover(polygon_sd(px, py, outline) + 1))  # girdle line
        return blend(c, g, a)
    app_icon("orematch", (78, 52, 132), (40, 26, 78), paint)

def icon_dash():
    def paint(px, py, c):
        for sx in range(14, 118, 18):                                          # sleepers
            c = blend(c, (122, 82, 48), cover(rounded_box_sd(px, py, sx + 6, 106, 6, 5, 1.5)))
        c = blend(c, (201, 206, 214), cover(rounded_box_sd(px, py, 64, 98, 54, 3, 1.5)))  # rail
        hit = cart_shape(px, py, 22, 34, 0.5)
        return c if hit is None else blend(c, hit[0], hit[1])
    app_icon("dash", (48, 66, 116), (26, 34, 68), paint)

def icon_contacts():
    def paint(px, py, c):
        card = rounded_box_sd(px, py, 64, 64, 40, 46, 10)
        c = blend(c, GLYPH, cover(abs(card + 3) - 3))                          # card outline, 6 px
        c = blend(c, GLYPH, cover(math.hypot(px - 64, py - 52) - 15))           # head
        shoulders = max(math.hypot(px - 64, py - 98) - 27, 77 - py)             # half disc, flat top cut
        return blend(c, GLYPH, cover(max(shoulders, card + 9)))                 # kept inside the card
    app_icon("contacts", (236, 132, 52), (184, 78, 30), paint)

def icon_messages():
    tail = [(34, 78), (54, 84), (28, 100)]

    def paint(px, py, c):
        d = min(rounded_box_sd(px, py, 64, 58, 42, 32, 24), polygon_sd(px, py, tail))
        c = blend(c, GLYPH, cover(d))                                           # bubble and tail
        for dx in (-18, 0, 18):                                                 # dots
            c = blend(c, (40, 150, 72), cover(math.hypot(px - 64 - dx, py - 58) - 6))
        return c
    app_icon("messages", (88, 204, 108), (32, 140, 64), paint)

def arc_band_sd(x, y, cx, cy, r, a0, a1, half):
    a = math.atan2(y - cy, x - cx)
    off = (a - (a0 + a1) / 2 + math.pi) % (2 * math.pi) - math.pi
    if abs(off) <= (a1 - a0) / 2:
        return abs(math.hypot(x - cx, y - cy) - r) - half
    ends = [(cx + r * math.cos(t), cy + r * math.sin(t)) for t in (a0, a1)]
    return min(math.hypot(x - ex, y - ey) for ex, ey in ends) - half

def icon_ocall():
    cx, cy, r = 84, 44, 44
    a0, a1 = math.radians(98), math.radians(172)

    def paint(px, py, c):
        d = arc_band_sd(px, py, cx, cy, r, a0, a1, 8)                           # grip
        for t in (a0 - math.radians(6), a1 + math.radians(6)):                  # ear and mouth pads
            dx, dy = px - (cx + (r - 3) * math.cos(t)), py - (cy + (r - 3) * math.sin(t))
            u = dx * math.cos(t) + dy * math.sin(t)
            v = -dx * math.sin(t) + dy * math.cos(t)
            d = min(d, rounded_box_sd(u, v, 0, 0, 13, 15, 8))
        return blend(c, (255, 255, 255), cover(d))
    app_icon("ocall", (76, 214, 100), (22, 150, 62), paint)

def segment_sd(x, y, ax, ay, bx, by, half):
    ex, ey = bx - ax, by - ay
    t = max(0.0, min(1.0, ((x - ax) * ex + (y - ay) * ey) / (ex * ex + ey * ey)))
    return math.hypot(x - (ax + t * ex), y - (ay + t * ey)) - half

def icon_games():
    def paint(px, py, c):
        d = rounded_box_sd(px, py, 64, 60, 46, 22, 20)                          # body
        d = min(d, math.hypot(px - 32, py - 78) - 17, math.hypot(px - 96, py - 78) - 17)  # grips
        c = blend(c, GLYPH, cover(d))
        pad = min(rounded_box_sd(px, py, 42, 60, 13, 4.5, 2), rounded_box_sd(px, py, 42, 60, 4.5, 13, 2))
        c = blend(c, (62, 40, 112), cover(pad))                                 # d-pad
        c = blend(c, (255, 176, 60), cover(math.hypot(px - 80, py - 67) - 6.5))  # buttons
        return blend(c, (10, 132, 255), cover(math.hypot(px - 95, py - 54) - 6.5))
    app_icon("games", (136, 96, 220), (74, 46, 146), paint)

def icon_maps():
    panels = [([(20, 38), (48, 28), (48, 92), (20, 102)], GLYPH),
              ([(48, 28), (80, 38), (80, 102), (48, 92)], (186, 192, 202)),
              ([(80, 38), (108, 28), (108, 92), (80, 102)], GLYPH)]
    route = [((30, 86), (42, 74)), ((50, 70), (62, 78)), ((70, 76), (80, 64))]

    def paint(px, py, c):
        for pts, colour in panels:
            c = blend(c, colour, cover(polygon_sd(px, py, pts)))
        for (ax, ay), (bx, by) in route:
            c = blend(c, (44, 110, 170), cover(segment_sd(px, py, ax, ay, bx, by, 2.5)))
        c = blend(c, (226, 68, 56), cover(math.hypot(px - 90, py - 52) - 11))    # marker
        return blend(c, (255, 255, 255), cover(math.hypot(px - 90, py - 52) - 4.5))
    app_icon("maps", (46, 138, 200), (20, 78, 140), paint)

def icon_clock():
    def paint(px, py, c):
        dx, dy = px - 64, py - 64
        c = blend(c, GLYPH, cover(math.hypot(dx, dy) - 44))
        ink = (52, 34, 58)
        for k in range(4):                                                      # marks at 12, 3, 6, 9
            a = math.pi / 2 * k
            u = dx * math.cos(a) + dy * math.sin(a)
            v = -dx * math.sin(a) + dy * math.cos(a)
            c = blend(c, ink, cover(rounded_box_sd(u, v, 35, 0, 4, 2, 1)))
        c = blend(c, ink, cover(segment_sd(px, py, 64, 64, 47, 52, 3.5)))        # hour hand
        c = blend(c, ink, cover(segment_sd(px, py, 64, 64, 80, 38, 2.5)))        # minute hand
        return blend(c, (255, 176, 60), cover(math.hypot(dx, dy) - 5.5))
    app_icon("clock", (150, 62, 122), (84, 28, 72), paint)

def icon_music():
    def paint(px, py, c):
        d = math.hypot(px - 64, py - 64)
        c = blend(c, GLYPH, cover(d - 45))
        for r in (27, 36):                                                      # grooves
            c = blend(c, (120, 110, 130), cover(abs(d - r) - 1.2))
        c = blend(c, (255, 176, 60), cover(d - 17))                              # label
        c = blend(c, (96, 22, 48), cover(d - 4.5))                               # hole
        gleam = arc_band_sd(px, py, 64, 64, 41, math.radians(200), math.radians(250), 1.6)
        return blend(c, (255, 255, 255), cover(gleam))
    app_icon("music", (216, 70, 104), (132, 28, 62), paint)

def icon_forge():
    horn = [(34, 44), (12, 48), (34, 62)]
    foot = [(36, 102), (44, 84), (88, 84), (96, 102)]

    def paint(px, py, c):
        d = min(rounded_box_sd(px, py, 68, 53, 38, 10, 3), polygon_sd(px, py, horn),
                rounded_box_sd(px, py, 66, 74, 14, 12, 1), polygon_sd(px, py, foot) - 2)
        c = blend(c, GLYPH, cover(d))
        for sx, sy, r in ((84, 24, 5), (100, 34, 3), (68, 20, 3)):               # sparks
            c = blend(c, (255, 196, 70), cover(math.hypot(px - sx, py - sy) - r))
        return c
    app_icon("forge", (150, 74, 44), (74, 30, 22), paint)

def icon_sweep():
    dim = {(0, 0), (1, 0), (0, 1)}
    flag = [(62, 50), (78, 57), (62, 64)]

    def paint(px, py, bg):
        c = bg
        for gy in range(3):
            for gx in range(3):
                a = cover(rounded_box_sd(px, py, 34 + gx * 30, 34 + gy * 30, 13, 13, 4))
                c = blend(c, blend(bg, GLYPH, 0.4) if (gx, gy) in dim else GLYPH, a)
        c = blend(c, (40, 60, 44), cover(rounded_box_sd(px, py, 61, 64, 1.6, 14, 1)))   # pole
        return blend(c, (226, 68, 56), cover(polygon_sd(px, py, flag)))
    app_icon("sweep", (84, 150, 84), (36, 88, 48), paint)

def icon_glide():
    left = [(61, 36), (30, 34), (8, 52), (6, 74), (24, 66), (34, 84), (48, 74), (61, 92)]
    right = [(128 - x, y) for x, y in reversed(left)]

    def paint(px, py, c):
        c = blend(c, GLYPH, cover(polygon_sd(px, py, left) - 2))
        c = blend(c, (196, 204, 220), cover(polygon_sd(px, py, right) - 2))
        return blend(c, (255, 196, 70), cover(math.hypot(px - 64, py - 108) - 5))
    app_icon("glide", (96, 176, 236), (40, 104, 190), paint)

def icon_bounce():
    def paint(px, py, bg):
        c = blend(bg, (132, 216, 120), cover(rounded_box_sd(px, py, 64, 50, 27, 27, 7)))
        c = blend(c, (72, 164, 84), cover(rounded_box_sd(px, py, 64, 50, 13, 13, 4)))
        c = blend(c, (236, 255, 236), 0.8 * cover(rounded_box_sd(px, py, 49, 34, 6, 3, 2)))  # shine
        for sx in (48, 80):
            c = blend(c, blend(bg, GLYPH, 0.6), cover(rounded_box_sd(px, py, sx, 90, 2, 5, 2)))
        return blend(c, GLYPH, cover(rounded_box_sd(px, py, 64, 106, 38, 5, 3)))
    app_icon("bounce", (58, 66, 128), (26, 30, 70), paint)

def icon_slice():
    blade = [(12, 116), (61.5, 61.5), (116, 12), (66.5, 66.5)]

    def paint(px, py, bg):
        cut = abs(px + py - 128) / math.sqrt(2) - 5
        c = blend(bg, GLYPH, cover(max(math.hypot(px - 64, py - 64) - 34, -cut)))
        return blend(c, (255, 255, 255), cover(polygon_sd(px, py, blade)))
    app_icon("slice", (206, 62, 62), (118, 22, 36), paint)

def icon_crossing():
    tail = [(40, 70), (20, 48), (48, 56)]
    beak = [(96, 44), (110, 50), (96, 56)]

    def paint(px, py, c):
        for sx in range(10, 128, 28):                                           # lane dashes
            c = blend(c, (255, 236, 180), cover(rounded_box_sd(px, py, sx + 6, 110, 8, 2.5, 1.5)))
        for sx in (54, 68):                                                     # legs
            c = blend(c, (132, 70, 24), cover(rounded_box_sd(px, py, sx, 100, 2, 8, 1)))
        for sx in (79, 88):                                                     # comb
            c = blend(c, (214, 52, 44), cover(math.hypot(px - sx, py - 35) - 6))
        c = blend(c, (214, 52, 44), cover(polygon_sd(px, py, beak)))
        d = min(rounded_box_sd(px, py, 60, 74, 28, 21, 20), math.hypot(px - 84, py - 50) - 14,
                polygon_sd(px, py, tail) - 2)
        c = blend(c, (255, 255, 255), cover(d))
        c = blend(c, (224, 226, 232), cover(rounded_box_sd(px, py, 56, 78, 14, 8, 8)))  # wing
        return blend(c, (40, 30, 24), cover(math.hypot(px - 87, py - 48) - 2.8))  # eye
    app_icon("crossing", (244, 184, 62), (200, 122, 28), paint)

def icon_burrow():
    path = [(28, 38), (98, 38), (98, 64), (32, 64), (32, 92), (70, 92)]
    crumb = regular_polygon(100, 92, 9, 6, 0)

    def paint(px, py, c):
        d = min(segment_sd(px, py, *path[i], *path[i + 1], 8.5) for i in range(len(path) - 1))
        c = blend(c, GLYPH, cover(d))
        c = blend(c, (50, 52, 60), cover(math.hypot(px - 71, py - 89) - 2.6))    # eye
        return blend(c, (255, 176, 60), cover(polygon_sd(px, py, crumb)))
    app_icon("burrow", (124, 128, 138), (66, 68, 78), paint)

DOCK_TOP, DOCK_BOTTOM = 648, 740
DOCK_BG = (0, 0, 0, 0x66 / 255)

TEXT_BANDS = [("status bar", 0, 44, 0, 360, None), ("lock clock", 140, 230, 0, 360, None)] + [
    ("home labels row %d" % r, 70 + r * 104 + 60, 70 + r * 104 + 88, 0, 360, None) for r in range(5)
] + [
    ("lock tap to unlock", 680, 708, 0, 360, None),  # LockScreen: 16 units at y 780 - 34 - 60 = 686
    ("dock labels", 722, 746, 12, 348, DOCK_BG),     # IconTile labels at DOCK_TILE_Y 654 + 88 - 16 = 726, dock width
]
MIN_CONTRAST = 4.5

def _lin(v):
    v /= 255
    return v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4

def check_text_contrast(name, rows):
    for band, top, bottom, left, right, overlay in TEXT_BANDS:
        worst = 0.0
        for y in range(top * 2, bottom * 2):
            row = rows[y]
            covered = overlay is not None and DOCK_TOP * 2 <= y < DOCK_BOTTOM * 2
            for i in range(left * 2 * 4, right * 2 * 4, 4):
                c = [row[i], row[i + 1], row[i + 2]]
                if covered:
                    c = blend(c, overlay[:3], overlay[3])
                lum = 0.2126 * _lin(c[0]) + 0.7152 * _lin(c[1]) + 0.0722 * _lin(c[2])
                worst = max(worst, lum)
        ratio = 1.05 / (worst + 0.05)
        print("%s %-20s white-text contrast %.2f:1" % (name, band, ratio))
        if ratio < MIN_CONTRAST:
            raise SystemExit("FAIL: %s %s contrast %.2f:1 is below %.1f:1" % (name, band, ratio, MIN_CONTRAST))

if __name__ == "__main__":
    check_text_contrast("dusk", dusk())
    check_text_contrast("meadow", meadow())
    check_text_contrast("deep", deep())
    pointer()
    body()
    icon_camera()
    icon_photos()
    ore_tiles()
    icon_settings()
    icon_orematch()
    icon_dash()
    icon_contacts()
    icon_messages()
    icon_ocall()
    icon_games()
    icon_maps()
    icon_clock()
    icon_music()
    icon_forge()
    icon_sweep()
    icon_glide()
    icon_bounce()
    icon_slice()
    icon_crossing()
    icon_burrow()
