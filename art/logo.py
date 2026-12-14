"""AE Singularity logo: 64x64 pixel art, written as a PAM for ImageMagick to scale to PNG.

Regenerate the mod's logo (packages/ae-singularity/src/main/resources/ae_singularity_logo.png):

    python3 art/logo.py /tmp/logo.pam
    magick /tmp/logo.pam -filter point -resize 512x512 \
        packages/ae-singularity/src/main/resources/ae_singularity_logo.png
"""
import math, sys

N = 64
PALETTE = {
    'void': (6, 4, 12), 'bg0': (12, 9, 26), 'bg1': (20, 14, 42), 'bg2': (32, 20, 64),
    'neb': (52, 26, 96), 'neb2': (78, 36, 130),
    'ring0': (90, 40, 170), 'ring1': (140, 70, 235), 'ring2': (120, 160, 255),
    'ring3': (110, 230, 255), 'hot': (235, 250, 255),
    'rim0': (150, 80, 255), 'rim1': (215, 175, 255),
    'cyan': (80, 240, 255), 'mag': (255, 90, 220), 'white': (255, 255, 255),
    'edge': (60, 40, 110),
}

def mix(a, b, t):
    return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))

def nearest(c):
    return min(PALETTE.values(), key=lambda p: sum((p[i] - c[i]) ** 2 for i in range(3)))

# Bayer 4x4 for a little pixel-art dithering in the gradients
BAYER = [[0, 8, 2, 10], [12, 4, 14, 6], [3, 11, 1, 9], [15, 7, 13, 5]]

TILT = math.radians(-18)
A, B = 0.79, 0.25          # accretion disk ellipse semi-axes
CORE, RIM = 0.29, 0.355    # black core radius, photon ring outer radius

def ring_hit(u, v):
    """(distance-from-ring-centre-line, angle, in_front) in the disk's frame."""
    x = u * math.cos(TILT) - v * math.sin(TILT)
    y = u * math.sin(TILT) + v * math.cos(TILT)
    e = math.sqrt((x / A) ** 2 + (y / B) ** 2)
    return abs(e - 1.0), math.atan2(y / B, x / A), y > 0

STARS = {(9, 12), (52, 9), (12, 49), (55, 46), (20, 6), (44, 56), (6, 30), (58, 27), (31, 5)}

def pixel(px, py):
    u = (px + 0.5) / N * 2 - 1
    v = (py + 0.5) / N * 2 - 1
    # rounded-square tile
    q = 0.86
    cx, cy = max(abs(u) - q, 0), max(abs(v) - q, 0)
    corner = math.hypot(cx, cy)
    if corner > 0.12:
        return None
    if corner > 0.12 - 2.2 / N or max(abs(u), abs(v)) > 0.985 - 0.4 / N:
        return PALETTE['edge']

    r = math.hypot(u, v)
    d = BAYER[py % 4][px % 4] / 16 - 0.5

    # background: dark radial gradient with a violet nebula halo around the hole
    t = min(r / 1.25, 1)
    col = mix(PALETTE['bg2'], PALETTE['bg0'], t ** 0.8)
    halo = math.exp(-((r - 0.42) / 0.22) ** 2) * 0.85
    col = mix(col, PALETTE['neb2'], max(0, min(1, halo + d * 0.25)))
    if (px, py) in STARS:
        col = PALETTE['rim1'] if (px + py) % 3 else PALETTE['white']

    dist, ang, front = ring_hit(u, v)
    width = 0.16 + 0.06 * math.cos(ang)  # thicker on the near side
    on_ring = dist < width / ((A + B) / 2) * 0.5

    def ring_colour():
        # Doppler-ish: the left side approaches and glows hotter
        heat = 0.5 + 0.5 * math.cos(ang - math.pi * 0.95)
        core_t = 1 - dist / (width / ((A + B) / 2) * 0.5)
        h = heat * 0.7 + core_t * 0.45 + d * 0.15
        stops = ['ring0', 'ring1', 'ring2', 'ring3', 'hot']
        h = max(0, min(0.999, h))
        i = h * (len(stops) - 1)
        return mix(PALETTE[stops[int(i)]], PALETTE[stops[min(int(i) + 1, 4)]], i - int(i))

    # back half of the disk, behind the hole
    if on_ring and not front:
        col = ring_colour()
    # photon ring and core
    if r < RIM:
        if r < CORE:
            col = PALETTE['void']
        else:
            t = (r - CORE) / (RIM - CORE)
            col = mix(PALETTE['rim1'], PALETTE['rim0'], max(0, min(1, t + d * 0.3)))
            if t > 0.75:
                col = mix(col, PALETTE['neb2'], 0.5)
    # front half of the disk, over the hole
    if on_ring and front:
        col = ring_colour()

    # entangled pair: two sparks on opposite sides, each with a small cross glow
    for (sx, sy, name) in ((-0.64, -0.64, 'cyan'), (0.64, 0.64, 'mag')):
        du, dv = abs(u - sx) * N / 2, abs(v - sy) * N / 2
        if du < 1.5 and dv < 1.5:
            col = PALETTE['white']
        elif (du < 1 and dv < 5) or (dv < 1 and du < 5):
            col = PALETTE[name]
        elif du + dv < 4.2:
            col = mix(PALETTE[name], col, 0.55)
    return nearest(col)

out = bytearray()
for y in range(N):
    for x in range(N):
        c = pixel(x, y)
        out += bytes((0, 0, 0, 0)) if c is None else bytes((int(c[0]), int(c[1]), int(c[2]), 255))
hdr = f"P7\nWIDTH {N}\nHEIGHT {N}\nDEPTH 4\nMAXVAL 255\nTUPLTYPE RGB_ALPHA\nENDHDR\n".encode()
open(sys.argv[1], 'wb').write(hdr + out)
