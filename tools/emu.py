#!/usr/bin/env python3
"""Drive the Android emulator from the command line (screenshots, UI dump, input, rotation).

Usage: python tools/emu.py <command> [args]

  shot <file.png>          full-resolution screenshot (adb exec-out screencap -p)
  dump [file.xml]          UI hierarchy (uiautomator); prints a compact list when no file is given
  find <text>              list nodes whose text / content-desc / resource-id contains <text>
  tap <x> <y>              tap at device pixels
  tapt <text>              tap the centre of the first node matching <text>
  swipe <x1> <y1> <x2> <y2> [ms]
  key <KEYCODE>            e.g. BACK, HOME, CAMERA, VOLUME_UP
  rot <0|1|2|3>            fixed rotation (0 portrait, 1 landscape left, 2 upside down, 3 landscape right)
  turn [n] [keep]          physically turn the virtual phone 90 degrees n times (emulator console);
                           auto-rotate is switched on unless 'keep' (1.2.2: to pose it with auto-rotate off)
  autorot <on|off>         enable / disable the accelerometer rotation
  start <pkg/activity>     am start -W (prints the launch times)
  stop <pkg>               am force-stop
  top                      the resumed activity
  sh <cmd...>              raw adb shell

The device defaults to emulator-5554; override with EMU_SERIAL. adb is found in this order:
$ADB, $ANDROID_HOME/platform-tools, $ANDROID_SDK_ROOT/platform-tools, F:/Android/Sdk/platform-tools,
then adb on PATH.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

def _find_adb():
    """$ADB, else $ANDROID_HOME/platform-tools, else this workspace's SDK, else adb on PATH (#74)."""
    if os.environ.get("ADB"):
        return os.environ["ADB"]
    home = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    for base in ([home] if home else []) + ["F:/Android/Sdk"]:
        for exe in ("adb.exe", "adb"):
            p = os.path.join(base, "platform-tools", exe)
            if os.path.exists(p):
                return p
    return "adb"


ADB = _find_adb()
SERIAL = os.environ.get("EMU_SERIAL", "emulator-5554")


def adb(*args, binary=False, check=True):
    r = subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True)
    if check and r.returncode != 0:
        sys.stderr.write(r.stderr.decode(errors="replace"))
        sys.exit(r.returncode)
    return r.stdout if binary else r.stdout.decode(errors="replace")


def shell(cmd):
    return adb("shell", cmd)


def shot(path):
    data = adb("exec-out", "screencap", "-p", binary=True)
    os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
    with open(path, "wb") as f:
        f.write(data)
    print(path, len(data), "bytes")


def dump_xml():
    """The current screen's UI tree. The old dump is deleted first and the dump's own message
    checked, so an earlier screen is never read by mistake; one retry, then a loud failure (#73)."""
    for _ in range(2):
        adb("shell", "rm -f /sdcard/ui.xml", check=False)
        out = adb("shell", "uiautomator dump /sdcard/ui.xml 2>&1", check=False)
        if "dumped to" in out:
            return adb("exec-out", "cat", "/sdcard/ui.xml")
        time.sleep(0.5)
    sys.exit("uiautomator dump failed: " + out.strip())


BOUNDS = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")


def nodes(xml):
    root = ET.fromstring(xml)
    for n in root.iter("node"):
        b = BOUNDS.match(n.get("bounds", ""))
        if not b:
            continue
        x1, y1, x2, y2 = map(int, b.groups())
        yield {
            "text": n.get("text", ""),
            "desc": n.get("content-desc", ""),
            "id": n.get("resource-id", "").split("/")[-1],
            "cls": n.get("class", "").split(".")[-1],
            "click": n.get("clickable") == "true",
            "checked": n.get("checked") == "true",
            "b": (x1, y1, x2, y2),
        }


def fmt(n):
    x1, y1, x2, y2 = n["b"]
    flags = ("C" if n["click"] else "-") + ("x" if n["checked"] else "-")
    label = " | ".join(s for s in (n["text"], n["desc"], n["id"]) if s)
    return f"{flags} {n['cls']:<18} [{x1},{y1}][{x2},{y2}] {label}"


def match(n, t):
    t = t.lower()
    return t in n["text"].lower() or t in n["desc"].lower() or t in n["id"].lower()


def main(argv):
    if not argv:
        print(__doc__)
        return
    c, a = argv[0], argv[1:]
    if c == "shot":
        shot(a[0])
    elif c == "dump":
        xml = dump_xml()
        if a:
            with open(a[0], "w", encoding="utf-8") as f:
                f.write(xml)
        for n in nodes(xml):
            if n["text"] or n["desc"] or n["click"]:
                print(fmt(n))
    elif c == "find":
        for n in nodes(dump_xml()):
            if match(n, a[0]):
                print(fmt(n))
    elif c == "tap":
        shell(f"input tap {a[0]} {a[1]}")
    elif c == "tapt":
        for n in nodes(dump_xml()):
            if match(n, a[0]):
                x1, y1, x2, y2 = n["b"]
                shell(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
                print("tapped", fmt(n))
                return
        sys.exit(f"no node matches {a[0]!r}")
    elif c == "swipe":
        ms = a[4] if len(a) > 4 else "300"
        shell(f"input swipe {a[0]} {a[1]} {a[2]} {a[3]} {ms}")
    elif c == "key":
        k = a[0].upper()
        shell(f"input keyevent {k if k.isdigit() else 'KEYCODE_' + k}")
    elif c == "rot":
        shell("settings put system accelerometer_rotation 0")
        shell(f"settings put system user_rotation {a[0]}")
    elif c == "turn":
        # physically turn the virtual phone 90 degrees (sensors and the camera scene turn too);
        # auto-rotate must be on for the screen to follow
        if "keep" not in a[1:]:
            shell("settings put system accelerometer_rotation 1")
        for _ in range(int(a[0]) if a else 1):
            r = subprocess.run([ADB, "-s", SERIAL, "emu", "rotate"], capture_output=True)
            print(r.stdout.decode(errors="replace").strip())
    elif c == "autorot":
        shell(f"settings put system accelerometer_rotation {1 if a[0] == 'on' else 0}")
    elif c == "start":
        print(shell(f"am start -W -n {a[0]}"))
    elif c == "stop":
        shell(f"am force-stop {a[0]}")
    elif c == "top":
        out = shell("dumpsys activity activities | grep -E 'topResumedActivity|ResumedActivity'")
        print(out.strip())
    elif c == "sh":
        print(shell(" ".join(a)))
    else:
        print(__doc__)


if __name__ == "__main__":
    main(sys.argv[1:])
