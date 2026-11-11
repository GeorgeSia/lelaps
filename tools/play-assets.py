"""Play icon (512x512) and feature graphics (1024x500) from the Lelaps brand files in docs/brand.
Run: python tools/play-assets.py  (needs Pillow; uses Windows Segoe UI fonts for Greek)."""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
BRAND = ROOT / "docs" / "brand"
OUT = ROOT / "docs" / "play" / "assets"
NAVY = (15, 27, 42)  # #0F1B2A, same as the icon background
BRONZE = (192, 138, 74)  # #C08A4A
WHITE = (255, 255, 255)
LIGHT = (214, 222, 232)
FONT_BOLD = "C:/Windows/Fonts/segoeuib.ttf"
FONT = "C:/Windows/Fonts/segoeui.ttf"


def logo(size):
    """The square brand icon (navy background), resized."""
    return Image.open(BRAND / "lelaps_icon_512.png").convert("RGB").resize((size, size), Image.LANCZOS)


def icon():
    """Play applies its own mask, so the square icon is used as is."""
    logo(512).save(OUT / "icon-512.png")


def feature(lang, title, tagline, points):
    w, h = 1024, 500
    img = Image.new("RGB", (w, h), NAVY)
    img.paste(logo(360), (30, 70))
    d = ImageDraw.Draw(img)
    d.text((400, 110), title, font=ImageFont.truetype(FONT_BOLD, 88), fill=WHITE)
    d.text((404, 222), tagline, font=ImageFont.truetype(FONT_BOLD, 34), fill=BRONZE)
    f = ImageFont.truetype(FONT, 28)
    for i, p in enumerate(points):
        d.text((404, 286 + i * 42), "•  " + p, font=f, fill=LIGHT)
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
