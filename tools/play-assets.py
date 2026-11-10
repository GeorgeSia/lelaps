"""Draws the Play icon (512x512) and feature graphics (1024x500) from the app's shield shape.
Run: python tools/play-assets.py  (needs Pillow; uses Windows Segoe UI fonts for Greek)."""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

OUT = Path(__file__).resolve().parent.parent / "docs" / "play" / "assets"
GREEN = (27, 77, 62)
GREEN_LIGHT = (45, 110, 88)
WHITE = (255, 255, 255)
FONT_BOLD = "C:/Windows/Fonts/segoeuib.ttf"
FONT = "C:/Windows/Fonts/segoeui.ttf"


def bezier(p0, p1, p2, p3, n=24):
    pts = []
    for i in range(n + 1):
        t = i / n
        x = (1 - t) ** 3 * p0[0] + 3 * (1 - t) ** 2 * t * p1[0] + 3 * (1 - t) * t * t * p2[0] + t ** 3 * p3[0]
        y = (1 - t) ** 3 * p0[1] + 3 * (1 - t) ** 2 * t * p1[1] + 3 * (1 - t) * t * t * p2[1] + t ** 3 * p3[1]
        pts.append((x, y))
    return pts


def shield(scale, ox, oy):
    """Shield from drawable/ic_launcher_foreground.xml (108 viewport)."""
    pts = [(54, 30), (74, 38), (74, 54)]
    pts += bezier((74, 54), (74, 66), (65, 75), (54, 78))[1:]
    pts += bezier((54, 78), (43, 75), (34, 66), (34, 54))[1:]
    pts += [(34, 38)]
    return [(ox + (x - 54) * scale, oy + (y - 54) * scale) for x, y in pts]


def check(scale, ox, oy):
    pts = [(47, 54), (52, 59), (62, 47), (65, 50), (52, 64), (44, 57)]
    return [(ox + (x - 54) * scale, oy + (y - 54) * scale) for x, y in pts]


def vertical_gradient(w, h, top, bottom):
    img = Image.new("RGB", (w, h), top)
    d = ImageDraw.Draw(img)
    for y in range(h):
        t = y / max(1, h - 1)
        c = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
        d.line([(0, y), (w, y)], fill=c)
    return img


def icon():
    size = 512
    img = vertical_gradient(size, size, GREEN_LIGHT, GREEN)
    d = ImageDraw.Draw(img)
    s = 7.2
    d.polygon(shield(s, size / 2, size / 2 + 4), fill=WHITE)
    d.polygon(check(s, size / 2, size / 2 + 4), fill=GREEN)
    img.save(OUT / "icon-512.png")


def feature(lang, title, tagline, points):
    w, h = 1024, 500
    img = vertical_gradient(w, h, GREEN_LIGHT, GREEN)
    d = ImageDraw.Draw(img)
    s = 5.4
    d.polygon(shield(s, 200, 250), fill=WHITE)
    d.polygon(check(s, 200, 250), fill=GREEN)
    d.text((380, 120), title, font=ImageFont.truetype(FONT_BOLD, 88), fill=WHITE)
    d.text((384, 230), tagline, font=ImageFont.truetype(FONT_BOLD, 34), fill=WHITE)
    f = ImageFont.truetype(FONT, 28)
    for i, p in enumerate(points):
        d.text((384, 292 + i * 42), "•  " + p, font=f, fill=(220, 240, 232))
    img.save(OUT / f"feature-graphic-{lang}.png")


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    icon()
    feature(
        "el",
        "Lelaps",
        "Προστασία από απάτες στο κινητό",
        ["Κλήσεις και μηνύματα απάτης", "Επικίνδυνοι σύνδεσμοι και QR", "Όλα στο κινητό σας, χωρίς λογαριασμό"],
    )
    feature(
        "en",
        "Lelaps",
        "Scam protection for your phone",
        ["Scam calls and messages", "Dangerous links and QR codes", "All on your phone, no account"],
    )
    print("written to", OUT)
