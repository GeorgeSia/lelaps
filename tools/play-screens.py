"""Makes raw 1080x2400 emulator screenshots fit Google Play (long side <= 2x short side):
pads them to 1200x2400 with the app background color, blanks the status bar, and orders them (8 max).
Run: python tools/play-screens.py <raw dir> <out dir>"""
import os
import sys

from PIL import Image

ORDER = {
    "02-check-scam": "01-check-scam",
    "03-suspicious": "02-suspicious-messages",
    "06-calls": "03-calls",
    "01-home": "04-home",
    "08-who-can-see": "05-who-can-see",
    "05-phone-check": "06-phone-check",
    "04-privacy": "07-privacy",
    "07-scammed": "08-i-got-scammed",
}
BG = (251, 250, 248)  # app background (theme, #FBFAF8)
STATUS_BAR = 128  # px at 1080x2400; painted with the app background (demo-mode icons are unreadable)


def main(raw, out):
    os.makedirs(out, exist_ok=True)
    for old, new in ORDER.items():
        im = Image.open(os.path.join(raw, old + ".png")).convert("RGB")
        w, h = im.size
        im.paste(BG, (0, 0, w, STATUS_BAR))
        target_w = max(w, (h + 1) // 2)
        canvas = Image.new("RGB", (target_w, h), BG)
        canvas.paste(im, ((target_w - w) // 2, 0))
        canvas.save(os.path.join(out, new + ".png"), optimize=True)
    print(out, sorted(os.listdir(out)))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
