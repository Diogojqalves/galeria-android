"""Generates sample JPEGs into tools/sample-media/<group>/ for emulator testing.
Usage: python tools/gen-sample-media.py
File names encode the intended date: IMG_YYYYMMDD_HHMMSS.jpg (seed-media.sh uses it for touch -t and EXIF)."""
import os, random
from PIL import Image, ImageDraw, ImageFont
random.seed(7)
root = os.path.join(os.path.dirname(os.path.abspath(__file__)), "sample-media")
groups = {
  "internal_Camera":      ["20261215_093000","20261215_101500","20261210_183000","20261128_120000","20261102_080000","20260915_160000"],
  "internal_Screenshots": ["20261216_221000","20261201_140500","20260720_110000"],
  "internal_Viagens":     ["20260801_090000","20260802_123000","20260803_190000","20250614_100000","20250615_170000"],
  "sd_Camera":            ["20261212_150000","20261020_090000","20260505_130000","20250101_000500","20241224_200000","20240610_080000"],
}
try: font = ImageFont.truetype("arial.ttf", 90); small = ImageFont.truetype("arial.ttf", 50)
except Exception: font = small = ImageFont.load_default()
for g, dates in groups.items():
  d = os.path.join(root, g); os.makedirs(d, exist_ok=True)
  for i, dt in enumerate(dates):
    portrait = i % 3 != 2
    w, h = (1200, 1600) if portrait else (1600, 1200)
    c1 = tuple(random.randint(30, 220) for _ in range(3)); c2 = tuple(random.randint(30, 220) for _ in range(3))
    im = Image.new("RGB", (w, h)); dr = ImageDraw.Draw(im)
    for y in range(h):
      t = y / h; dr.line([(0, y), (w, y)], fill=tuple(int(a*(1-t)+b*t) for a, b in zip(c1, c2)))
    for _ in range(6):
      x, y, r = random.randint(0, w), random.randint(0, h), random.randint(60, 250)
      dr.ellipse([x-r, y-r, x+r, y+r], outline=(255, 255, 255), width=8)
    label = g.replace("internal_", "INT ").replace("sd_", "SD ")
    dr.text((60, 80), label, fill="white", font=font)
    dr.text((60, 200), f"{dt[:4]}-{dt[4:6]}-{dt[6:8]} {dt[9:11]}:{dt[11:13]}", fill="white", font=small)
    dr.text((60, h-140), f"#{i+1}", fill="white", font=font)
    exif = Image.Exif(); exif[0x0132] = f"{dt[:4]}:{dt[4:6]}:{dt[6:8]} {dt[9:11]}:{dt[11:13]}:{dt[13:15]}"
    ex = exif.get_ifd(0x8769); ex[0x9003] = exif[0x0132]
    prefix = "Screenshot_" if "Screenshots" in g else "IMG_"
    im.save(os.path.join(d, f"{prefix}{dt}.jpg"), "JPEG", quality=85, exif=exif)
print("ok", root)
