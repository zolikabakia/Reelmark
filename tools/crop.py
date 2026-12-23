#!/usr/bin/env python3
"""Stack the same region of several screenshots into one image, for side-by-side reading.

Usage: python tools/crop.py <out.png> <x1> <y1> <x2> <y2> <scale> <in1.png> [in2.png ...]
"""
import sys

from PIL import Image


def main():
    out, x1, y1, x2, y2, scale, *ins = sys.argv[1:]
    box = tuple(int(v) for v in (x1, y1, x2, y2))
    s = float(scale)
    parts = [Image.open(p).convert("RGB").crop(box) for p in ins]
    parts = [p.resize((int(p.width * s), int(p.height * s))) for p in parts]
    sheet = Image.new("RGB", (max(p.width for p in parts), sum(p.height + 6 for p in parts)), "red")
    y = 0
    for p in parts:
        sheet.paste(p, (0, y))
        y += p.height + 6
    sheet.save(out)
    print(out, sheet.size)


if __name__ == "__main__":
    main()
