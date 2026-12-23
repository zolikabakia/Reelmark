#!/usr/bin/env python3
"""Open each listed row of a settings screen, print the choices it shows, then go back.

Usage: python tools/options.py <out-dir> <prefix> <x> <y> [<x> <y> ...]
Taps (x, y), saves <prefix>-<i>.png/.txt, prints new text nodes, then sends BACK.
"""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import emu  # noqa: E402


def texts():
    return [n for n in emu.nodes(emu.dump_xml()) if n["text"] or n["desc"]]


def main():
    args = sys.argv[1:]
    if args[0] == "--back":  # --back X,Y: tap an in-app back arrow instead of the BACK key
        os.environ["BACK_TAP"] = args[1].replace(",", " ")
        args = args[2:]
    out, prefix, *xy = args
    before = {(n["text"], n["desc"]) for n in texts()}
    for i in range(0, len(xy), 2):
        emu.shell(f"input tap {xy[i]} {xy[i + 1]}")
        time.sleep(1.0)
        name = f"{prefix}-{i // 2}"
        emu.shot(os.path.join(out, name + ".png"))
        now = texts()
        new = [emu.fmt(n) for n in now if (n["text"], n["desc"]) not in before]
        with open(os.path.join(out, name + ".txt"), "w", encoding="utf-8") as f:
            f.write("\n".join(emu.fmt(n) for n in now))
        print(f"== {name} ({xy[i]},{xy[i + 1]})")
        print("\n".join(new) or "(nothing new)")
        back = os.environ.get("BACK_TAP")  # "x y" of an in-app back arrow; else the BACK key
        emu.shell(f"input tap {back}" if back else "input keyevent KEYCODE_BACK")
        time.sleep(0.8)


if __name__ == "__main__":
    main()
