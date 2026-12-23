#!/usr/bin/env python3
"""Run one exploration step: an action, a pause, a full-resolution screenshot and a compact UI dump.

Usage: python tools/step.py <out-dir> <name> <action...>
  action: tap X Y | tapt TEXT | swipe X1 Y1 X2 Y2 [ms] | key NAME | rot N | none
Writes <out-dir>/<name>.png and <out-dir>/<name>.txt and prints the dump.
"""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import emu  # noqa: E402


def main():
    out, name, *act = sys.argv[1:]
    if act and act[0] != "none":
        emu.main(act)
    time.sleep(float(os.environ.get("STEP_WAIT", "1.2")))
    os.makedirs(out, exist_ok=True)
    emu.shot(os.path.join(out, name + ".png"))
    lines = [emu.fmt(n) for n in emu.nodes(emu.dump_xml()) if n["text"] or n["desc"] or n["click"]]
    with open(os.path.join(out, name + ".txt"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines))
    print("\n".join(lines))


if __name__ == "__main__":
    main()
